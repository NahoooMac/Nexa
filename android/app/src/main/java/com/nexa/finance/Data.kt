package com.nexa.finance

import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.provider.Telephony
import androidx.room.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import java.util.UUID

@Entity(tableName = "records")
data class Record(@PrimaryKey val id: String = UUID.randomUUID().toString(), val account: String,
    val kind: String, val amount: Long, val fee: Long = 0, val vat: Long = 0,
    val balance: Long? = null, val date: Long = System.currentTimeMillis(),
    val category: String = "Other", val note: String = "", val source: String = "Manual",
    val reference: String? = null, val pairedId: String? = null, val due: Long? = null,
    val transferDirection: String? = null, val counterparty: String? = null)

@Entity(tableName = "accounts")
data class Account(@PrimaryKey val name: String, val opening: Long = 0, val opened: Long = 0,
    /** Off for a wallet or channel that shows money already counted in another account. */
    @androidx.room.ColumnInfo(defaultValue = "1") val countInTotal: Boolean = true)

@Dao interface FinanceDao {
    @Query("SELECT * FROM records ORDER BY date DESC") fun records(): Flow<List<Record>>
    @Query("SELECT * FROM records ORDER BY date DESC") suspend fun snapshot(): List<Record>
    @Query("SELECT * FROM accounts ORDER BY name") fun accounts(): Flow<List<Account>>
    @Query("SELECT * FROM accounts ORDER BY name") suspend fun accountList(): List<Account>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(record: Record): Long
    @Upsert suspend fun save(record: Record)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun add(account: Account)
    @Upsert suspend fun save(account: Account)
    @Query("DELETE FROM records WHERE id = :id") suspend fun remove(id: String)
    @Query("DELETE FROM records WHERE kind = 'REVIEW'") suspend fun deleteReviews(): Int
    @Query("SELECT * FROM records WHERE id = :id") suspend fun find(id: String): Record?
    @Query("SELECT COUNT(*) FROM records WHERE account = :account AND reference = :reference AND kind = :kind")
    suspend fun referenceExists(account: String, reference: String, kind: String): Int
    @Query("SELECT * FROM records WHERE amount = :amount AND date BETWEEN :from AND :to") suspend fun near(amount: Long, from: Long, to: Long): List<Record>
    @Query("SELECT * FROM records WHERE date BETWEEN :from AND :to") suspend fun between(from: Long, to: Long): List<Record>
    @Query("UPDATE records SET account = :to WHERE account = :from") suspend fun moveRecords(from: String, to: String)
    @Query("DELETE FROM accounts WHERE name = :name") suspend fun deleteAccount(name: String)
    @Query("SELECT COUNT(*) FROM records WHERE account = :name") suspend fun countFor(name: String): Int
}
@Database(entities = [Record::class, Account::class], version = 3, exportSchema = false)
abstract class FinanceDb : RoomDatabase() {
    abstract fun dao(): FinanceDao
    companion object {
        @Volatile private var instance: FinanceDb? = null
        /** 1.3: adds who the money went to / came from. Existing rows are kept. */
        private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE records ADD COLUMN counterparty TEXT")
            }
        }
        /** 1.4: an account can be left out of the total balance. */
        private val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE accounts ADD COLUMN countInTotal INTEGER NOT NULL DEFAULT 1")
            }
        }
        fun get(context: Context): FinanceDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, FinanceDb::class.java, "nexa-local.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { instance = it }
        }
    }
}
class Store(private val context: Context) {
    private val db = FinanceDb.get(context)
    val dao = db.dao()
    private val banks = context.getSharedPreferences("custom_banks", Context.MODE_PRIVATE)
    fun customAliases(): Map<String, String> = banks.all.mapNotNull { (key,value) ->
        if (key.startsWith("sender:") && value is String) key.removePrefix("sender:") to value else null
    }.toMap()
    fun customBankNames(): Set<String> = banks.all.filterKeys { it.startsWith("name:") }.values.filterIsInstance<String>().toSet()
    fun registerBank(name: String, sender: String = ""): Boolean {
        val trimmed = name.trim()
        val alias = BankDirectory.normalize(sender)
        if (trimmed.isBlank() || (sender.isNotBlank() && alias.isBlank())) return false
        val canonical = BankDirectory.find(trimmed)?.name ?: customBankNames().firstOrNull { it.equals(trimmed,true) } ?: trimmed
        val normalizedName = BankDirectory.normalize(canonical)
        if (normalizedName.isBlank()) return false
        val namedAliasOwner = customAliases()[normalizedName]
        if (namedAliasOwner != null && !namedAliasOwner.equals(canonical,true)) return false
        if (alias.isNotBlank()) {
            val existing = BankDirectory.find(sender)?.name ?: customAliases()[alias]
            if (existing != null && !existing.equals(canonical,true)) return false
        }
        val edit = banks.edit().putString("name:$normalizedName",canonical)
        // A manually registered institution can be recognized by its exact name even without an extra sender ID.
        if (BankDirectory.find(canonical)==null && customAliases()[normalizedName]==null)
            edit.putString("sender:$normalizedName",canonical)
        if (alias.isNotBlank()) edit.putString("sender:$alias",canonical)
        return edit.commit()
    }
    suspend fun ingest(sender: String, body: String, date: Long): Boolean {
        val p = SmsParser.parse(sender, body, customAliases()) ?: return false
        return db.withTransaction {
            // One bank or wallet = one account, unless a genuinely different account number shows up.
            val account = if (p.provider == "Unrecognized") p.provider
                else Reconcile.resolveAccount(p.provider, p.account, dao.accountList().map { it.name })
            val safeSender = sender.trim().takeIf { it.length in 1..32 && (it.any { c -> c.isLetter() } || it.length <= 6) }
            val reviewNote = if (p.kind == Kind.REVIEW) "Unmatched SMS template; review original in messaging app." +
                (safeSender?.let { " Sender: $it" } ?: "") else ""
            val row = Record(SmsParser.fingerprint(sender, body, date), account, p.kind.name, p.amount, p.fee, p.vat,
                p.balance, date, p.category, reviewNote,
                "SMS", p.reference, counterparty = p.counterparty)
            val previous = dao.find(row.id)
            if (previous != null && previous.kind != Kind.REVIEW.name) {
                // Same message seen before: fill in details newer rules can read, never overwrite the user's edits.
                if (previous.source == "SMS" && previous.kind == row.kind && previous.amount == row.amount) {
                    val filled = previous.copy(counterparty = previous.counterparty ?: row.counterparty,
                        balance = previous.balance ?: row.balance, reference = previous.reference ?: row.reference,
                        fee = if (previous.fee == 0L) row.fee else previous.fee, vat = if (previous.vat == 0L) row.vat else previous.vat,
                        // Older versions filed "was debited with" cash withdrawals as payments to people.
                        category = if (previous.category == "People" && row.category == "Cash withdrawal") row.category else previous.category)
                    if (filled != previous) dao.save(filled)
                }
                return@withTransaction false
            }
            if (p.reference != null && dao.referenceExists(account, p.reference, p.kind.name) > 0) return@withTransaction false
            // Same message saved earlier with another timestamp, or the same movement from a second sender.
            if (p.kind != Kind.REVIEW && dao.near(row.amount, date - Reconcile.SAME_SMS_WINDOW, date + Reconcile.SAME_SMS_WINDOW)
                    .any { Reconcile.isDuplicate(it, row.copy(account = account)) }) return@withTransaction false
            val inserted = if (previous != null && previous.kind == Kind.REVIEW.name &&
                (p.kind != Kind.REVIEW || previous.account != account)) {
                dao.save(row); true
            } else if(previous == null) dao.insert(row) != -1L else false
            if (inserted && p.provider != "Unrecognized") dao.add(Account(account))
            if (inserted && (p.kind == Kind.EXPENSE || p.kind == Kind.INCOME)) {
                val around = dao.between(date - Reconcile.OWN_TRANSFER_WINDOW, date + Reconcile.OWN_TRANSFER_WINDOW)
                Reconcile.ownTransfers(around).filter { (o, i) -> o == row.id || i == row.id }.forEach { (o, i) -> pairInside(o, i) }
            }
            inserted
        }
    }
    /** One-time repair of data saved by older versions: merge split accounts, drop duplicates, pair own transfers. */
    suspend fun reconcileOnce(key: String): Int = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences("privacy", Context.MODE_PRIVATE)
        if (prefs.getBoolean(key, false)) return@withContext 0
        val n = reconcile(); prefs.edit().putBoolean(key, true).apply(); n
    }
    /** Returns how many things it fixed (accounts merged + copies removed + transfers paired). */
    suspend fun reconcile(): Int = db.withTransaction {
        val accounts = dao.accountList()
        val plan = Reconcile.mergePlan(accounts.map { it.name })
        plan.forEach { (from, to) ->
            dao.moveRecords(from, to)
            val a = accounts.first { it.name == from }; val t = dao.accountList().firstOrNull { it.name == to }
            // Keep the most recent manual balance correction of the two.
            if (t != null && a.opened > t.opened) dao.save(t.copy(opening = a.opening, opened = a.opened))
            dao.deleteAccount(from)
        }
        val rows = dao.snapshot()
        val drop = Reconcile.duplicates(rows)
        drop.forEach { id -> rows.firstOrNull { it.id == id }?.pairedId?.let { p -> dao.find(p)?.let { other ->
            dao.save(other.copy(kind = Reconcile.originalKind(other), pairedId = null, transferDirection = null)) } }; dao.remove(id) }
        val pairs = Reconcile.ownTransfers(dao.snapshot())
        pairs.forEach { (o, i) -> pairInside(o, i) }
        plan.size + drop.size + pairs.size
    }
    /** Clears the review list so a fresh import re-checks every message with the current rules (drops bank adverts). */
    suspend fun recheckReviews(): Int = withContext(Dispatchers.IO) { dao.deleteReviews() }
    /** Sets the account's balance as of now; later SMS balances and movements continue from it. */
    suspend fun correctBalance(account: Account, amount: Long) = dao.save(account.copy(opening = amount, opened = System.currentTimeMillis()))
    /** Re-reads the inbox once after an update so older messages pick up from/to, fees and balances. */
    suspend fun refreshOnce(key: String): Int {
        val prefs = context.getSharedPreferences("privacy", Context.MODE_PRIVATE)
        if (prefs.getBoolean(key, false) || !prefs.getBoolean("smsEnabled", false)) return 0
        val n = runCatching { importSms() }.getOrDefault(0)
        prefs.edit().putBoolean(key, true).apply(); return n
    }
    /**
     * Fast check on every open: reads only messages newer than the last check (with a 10-minute overlap;
     * copies are dropped by the duplicate rules), so balances are current before they're shown.
     */
    suspend fun importNew(): Int = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences("privacy", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("smsEnabled", false) ||
            context.checkSelfPermission(android.Manifest.permission.READ_SMS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return@withContext 0
        val since = prefs.getLong("lastSmsScan", System.currentTimeMillis() - 3 * 86_400_000L) - 10 * 60_000L
        var newest = since; var count = 0
        context.contentResolver.query(Telephony.Sms.Inbox.CONTENT_URI, arrayOf("address", "body", "date"), "date > ?", arrayOf(since.toString()), "date ASC")?.use { c ->
            while (c.moveToNext()) {
                ensureActive()
                if (ingest(c.getString(0).orEmpty(), c.getString(1).orEmpty(), c.getLong(2))) count++
                newest = maxOf(newest, c.getLong(2))
            }
        }
        prefs.edit().putLong("lastSmsScan", maxOf(newest, System.currentTimeMillis() - 60_000L)).apply()
        count
    }

    suspend fun importSms(): Int = withContext(Dispatchers.IO) {
        context.getSharedPreferences("privacy", Context.MODE_PRIVATE).edit().putLong("lastSmsScan", System.currentTimeMillis()).apply()
        var count = 0
        context.contentResolver.query(Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf("address", "body", "date"), null, null, "date ASC")?.use { c ->
            while (c.moveToNext()) {
                ensureActive()
                if (ingest(c.getString(0).orEmpty(), c.getString(1).orEmpty(), c.getLong(2))) count++
            }
        }
        count
    }
    suspend fun pair(a: String, b: String) = db.withTransaction { pairInside(a, b) }
    private suspend fun pairInside(a: String, b: String) {
        val o = dao.find(a) ?: return
        val i = dao.find(b) ?: return
        if (o.kind != Kind.EXPENSE.name || i.kind != Kind.INCOME.name || o.account == i.account || o.amount != i.amount) return
        dao.save(o.copy(kind = Kind.TRANSFER.name, pairedId = b, transferDirection = "OUT", category = "Transfer"))
        dao.save(i.copy(kind = Kind.TRANSFER.name, pairedId = a, transferDirection = "IN", category = "Transfer"))
    }
    suspend fun setCountInTotal(a: Account, on: Boolean) = dao.save(a.copy(countInTotal = on))
    suspend fun unpair(r: Record) = db.withTransaction {
        val current = dao.find(r.id) ?: return@withTransaction
        val other = current.pairedId?.let { dao.find(it) }
        for (entry in listOfNotNull(current, other)) {
            dao.save(entry.copy(kind = if (entry.transferDirection == "OUT") Kind.EXPENSE.name else Kind.INCOME.name,
                pairedId = null, transferDirection = null, category = if (entry.category == "Transfer") "People" else entry.category))
        }
    }
}
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (!context.getSharedPreferences("privacy", Context.MODE_PRIVATE).getBoolean("smsEnabled", false)) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isEmpty()) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                messages.groupBy { it.originatingAddress.orEmpty() }.forEach { (sender, parts) ->
                    Store(context).ingest(sender, parts.joinToString("") { it.messageBody.orEmpty() }, parts.first().timestampMillis)
                }
                NexaWidget.refreshNow(context)   // new balance on the home screen right away
            } finally { pending.finish() }
        }
    }
}
fun Record.delta(): Long = when (kind) {
    "INCOME", "LOAN" -> amount - fee - vat
    "EXPENSE", "REPAYMENT" -> -amount - fee - vat
    "TRANSFER" -> (if (transferDirection == "IN") amount else -amount) - fee - vat
    else -> 0
}
data class Summary(val income: Long, val spending: Long, val fees: Long, val borrowed: Long, val repaid: Long)
fun summary(rows: List<Record>) = Summary(rows.filter { it.kind == "INCOME" }.sumOf { it.amount },
    rows.filter { it.kind == "EXPENSE" }.sumOf { it.amount } + rows.filter { it.kind != "REVIEW" }.sumOf { it.fee + it.vat },
    rows.filter { it.kind != "REVIEW" }.sumOf { it.fee + it.vat },
    rows.filter { it.kind == "LOAN" }.sumOf { it.amount }, rows.filter { it.kind == "REPAYMENT" }.sumOf { it.amount })
fun balance(account: Account, records: List<Record>): Long {
    val rows = records.filter { it.account == account.name && it.kind != "REVIEW" }.sortedBy { it.date }
    val latest = rows.lastOrNull { it.balance != null && it.date >= account.opened }
    return if (latest != null) latest.balance!! + rows.filter { it.date > latest.date }.sumOf { it.delta() }
    else account.opening + rows.filter { it.date >= account.opened }.sumOf { it.delta() }
}
/** All account balances in one pass over the records (instead of one full scan per account). */
fun balancesOf(accounts: List<Account>, records: List<Record>): Map<String, Long> {
    val byAccount = records.groupBy { it.account }
    return accounts.associate { a -> a.name to balance(a, byAccount[a.name].orEmpty()) }
}
fun csv(records: List<Record>): String {
    fun safe(s: String): String {
        val escaped = if (s.trimStart().startsWith("=") || s.trimStart().startsWith("+") || s.trimStart().startsWith("-") || s.trimStart().startsWith("@")) "'$s" else s
        return "\"" + escaped.replace("\"", "\"\"") + "\""
    }
    return "Date,Account,Type,Amount ETB,Fee ETB,VAT ETB,Category,Note,Source,Transfer pair\r\n" +
        records.joinToString("\r\n") { listOf(java.time.Instant.ofEpochMilli(it.date).toString(), it.account, it.kind,
            java.math.BigDecimal.valueOf(it.amount, 2).toPlainString(), java.math.BigDecimal.valueOf(it.fee, 2).toPlainString(),
            java.math.BigDecimal.valueOf(it.vat, 2).toPlainString(), it.category, it.note, it.source, it.pairedId.orEmpty()).joinToString(",") { s -> safe(s) } }
}
