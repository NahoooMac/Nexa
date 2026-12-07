package com.nexa.finance

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

// ─── Models: same Firestore shapes as Nexa web (src/lib/db.ts) ────────────────
data class Task(val id: String, val title: String, val priority: Boolean, val dueDate: String?, val completed: Boolean, val createdAt: String)
data class Milestone(val raw: Map<String, Any?>) {
    val id get() = raw["id"] as? String ?: ""
    val title get() = raw["title"] as? String ?: ""
    val completed get() = raw["completed"] == true
}
data class Goal(
    val id: String, val title: String, val description: String, val category: String, val color: String, val priority: String,
    val targetDate: String?, val targetBudget: Double?, val currentSavings: Double, val milestones: List<Milestone>,
    val progress: Int, val status: String, val linkedAccount: String?, val createdAt: String,
) { val isSavings get() = (targetBudget ?: 0.0) > 0 }
data class Reminder(val id: String, val title: String, val description: String, val dueDate: String, val dueTime: String?, val repeat: String, val dismissed: Boolean)
/** A transaction typed on the web (not from this phone). */
data class WebTx(val id: String, val title: String, val amount: Double, val type: String, val category: String, val date: String)

val GOAL_CATEGORIES = listOf("savings" to "Savings", "purchase" to "Purchase", "travel" to "Travel", "education" to "Education", "fitness" to "Fitness", "personal" to "Personal", "other" to "Other")
val GOAL_COLORS = listOf("#6366f1", "#a855f7", "#10b981", "#f59e0b", "#f43f5e", "#3b82f6", "#14b8a6", "#f97316")

private fun DocumentSnapshot.str(k: String) = getString(k)
private fun DocumentSnapshot.num(k: String) = (get(k) as? Number)?.toDouble()
private fun now() = Instant.now().toString()

object Cloud {
    /** Firebase is set up in code from the web app's public config, so no google-services.json is needed. */
    fun app(context: Context): FirebaseApp = FirebaseApp.getApps(context).firstOrNull() ?: FirebaseApp.initializeApp(
        context.applicationContext,
        FirebaseOptions.Builder().setApiKey(BuildConfig.FIREBASE_API_KEY).setApplicationId(BuildConfig.FIREBASE_APP_ID)
            .setProjectId(BuildConfig.FIREBASE_PROJECT_ID).build()
    )
    fun auth(context: Context): FirebaseAuth = FirebaseAuth.getInstance(app(context))
    fun db(context: Context): FirebaseFirestore = FirebaseFirestore.getInstance(app(context))

    fun userFlow(context: Context): Flow<FirebaseUser?> = callbackFlow {
        val a = auth(context)
        val l = FirebaseAuth.AuthStateListener { trySend(it.currentUser) }
        a.addAuthStateListener(l)
        awaitClose { a.removeAuthStateListener(l) }
    }

    suspend fun signIn(context: Context, email: String, password: String) { auth(context).signInWithEmailAndPassword(email.trim(), password).await() }
    suspend fun register(context: Context, name: String, email: String, password: String) {
        val r = auth(context).createUserWithEmailAndPassword(email.trim(), password).await()
        if (name.isNotBlank()) r.user?.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name.trim()).build())?.await()
    }
    suspend fun signInWithGoogleToken(context: Context, idToken: String) { auth(context).signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await() }
    fun signOut(context: Context) = auth(context).signOut()

    /** Turns Firebase error codes into plain sentences. */
    fun message(e: Throwable): String {
        val m = e.message.orEmpty()
        return when {
            "INVALID_LOGIN_CREDENTIALS" in m || "password is invalid" in m || "no user record" in m || "credential is incorrect" in m -> "Wrong email or password."
            "email address is already in use" in m -> "An account with this email already exists. Sign in instead."
            "badly formatted" in m -> "That email address doesn't look right."
            "at least 6 characters" in m || "WEAK_PASSWORD" in m -> "Use a password with at least 6 characters."
            "network error" in m || "Unable to resolve host" in m -> "No internet connection."
            "blocked all requests" in m || "TOO_MANY_ATTEMPTS" in m -> "Too many attempts. Wait a moment and try again."
            else -> m.ifBlank { "Something went wrong." }
        }
    }
}

/** Live goals, tasks, reminders and web transactions for one signed-in user. Firestore keeps an offline copy. */
class CloudStore(private val context: Context, val uid: String) {
    private val db = Cloud.db(context)
    val tasks = MutableStateFlow<List<Task>>(emptyList())
    val goals = MutableStateFlow<List<Goal>>(emptyList())
    val reminders = MutableStateFlow<List<Reminder>>(emptyList())
    val webTransactions = MutableStateFlow<List<WebTx>>(emptyList())
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val regs = mutableListOf<ListenerRegistration>()

    fun start() {
        stop()
        val mine = { c: String -> db.collection(c).whereEqualTo("userId", uid) }
        regs += mine("tasks").orderBy("createdAt", Query.Direction.DESCENDING).addSnapshotListener { s, e ->
            if (e != null) { _error.value = e.message; return@addSnapshotListener }
            tasks.value = s?.documents?.map { d -> Task(d.id, d.str("title").orEmpty(), d.getBoolean("priority") == true, d.str("dueDate") ?: d.str("date"), d.getBoolean("completed") == true, d.str("createdAt").orEmpty()) }.orEmpty()
        }
        regs += mine("goals").orderBy("createdAt", Query.Direction.DESCENDING).addSnapshotListener { s, e ->
            if (e != null) { _error.value = e.message; return@addSnapshotListener }
            goals.value = s?.documents?.map { d ->
                @Suppress("UNCHECKED_CAST") val ms = (d.get("milestoneItems") as? List<Map<String, Any?>>).orEmpty().map(::Milestone)
                Goal(d.id, d.str("title").orEmpty(), d.str("description").orEmpty(), d.str("category") ?: "other", d.str("color") ?: GOAL_COLORS[0],
                    d.str("priority") ?: "medium", d.str("targetDate"), d.num("targetBudget"), d.num("currentSavings") ?: 0.0, ms,
                    (d.num("progress") ?: 0.0).toInt(), d.str("status") ?: "in_progress", d.str("linkedAccount"), d.str("createdAt").orEmpty())
            }.orEmpty()
        }
        regs += mine("reminders").addSnapshotListener { s, e ->
            if (e != null) { _error.value = e.message; return@addSnapshotListener }
            reminders.value = s?.documents?.mapNotNull { d ->
                val due = d.str("dueDate") ?: return@mapNotNull null
                Reminder(d.id, d.str("title").orEmpty(), d.str("description").orEmpty(), due.take(10), d.str("dueTime"), d.str("repeat") ?: "none", d.getBoolean("dismissed") == true)
            }.orEmpty().sortedWith(compareBy({ it.dueDate }, { it.dueTime ?: "99:99" }))
        }
        regs += mine("transactions").addSnapshotListener { s, e ->
            if (e != null) return@addSnapshotListener
            webTransactions.value = s?.documents?.filter { it.str("source") != PHONE_SOURCE }?.mapNotNull { d ->
                val type = d.str("type") ?: return@mapNotNull null
                WebTx(d.id, d.str("title").orEmpty(), d.num("amount") ?: 0.0, type, d.str("category") ?: "Other", d.str("date") ?: return@mapNotNull null)
            }.orEmpty()
        }
    }
    fun stop() { regs.forEach { it.remove() }; regs.clear() }

    // ─── Tasks ────────────────────────────────────────────────────────────────
    fun addTask(title: String, priority: Boolean, dueDate: LocalDate?) {
        db.collection("tasks").add(buildMap {
            put("title", title.trim()); put("priority", priority); put("type", "general")
            dueDate?.let { put("dueDate", it.toString()) }
            put("completed", false); put("userId", uid); put("createdAt", now())
        })
    }
    fun toggleTask(t: Task) { db.collection("tasks").document(t.id).update(mapOf("completed" to !t.completed, "completedAt" to if (!t.completed) now() else null)) }
    fun deleteTask(t: Task) { db.collection("tasks").document(t.id).delete() }

    // ─── Goals ────────────────────────────────────────────────────────────────
    fun addGoal(title: String, description: String, category: String, color: String, targetDate: LocalDate?, targetBudget: Double?,
                currentSavings: Double, milestones: List<String>, linkedAccount: String?) {
        val items = milestones.filter { it.isNotBlank() }.map { mapOf("id" to UUID.randomUUID().toString(), "title" to it.trim(), "completed" to false) }
        val progress = if ((targetBudget ?: 0.0) > 0) minOf(100, (currentSavings / targetBudget!! * 100).toInt()) else 0
        db.collection("goals").add(mapOf(
            "title" to title.trim(), "description" to description.trim(), "category" to category, "color" to color, "priority" to "medium",
            "targetDate" to targetDate?.toString(), "targetBudget" to targetBudget, "currentSavings" to currentSavings,
            "destination" to null, "mapUrl" to null, "imageUrl" to null,
            "milestoneItems" to items, "milestones" to items.size, "completedMilestones" to 0,
            "progress" to progress, "status" to if (progress >= 100) "completed" else "in_progress",
            "linkedAccount" to linkedAccount, "userId" to uid, "createdAt" to now(),
        ))
    }
    fun setSavings(g: Goal, amount: Double) {
        val target = g.targetBudget ?: 0.0
        val progress = if (target > 0) minOf(100, (amount / target * 100).toInt()) else 0
        db.collection("goals").document(g.id).update(mapOf("currentSavings" to amount, "progress" to progress, "status" to if (progress >= 100) "completed" else "in_progress"))
    }
    fun toggleMilestone(g: Goal, index: Int) {
        val items = g.milestones.mapIndexed { i, m ->
            if (i != index) m.raw else m.raw.toMutableMap().apply { put("completed", !m.completed); put("completedAt", if (!m.completed) now() else null) }
        }
        val done = items.count { it["completed"] == true }
        val update = mutableMapOf<String, Any?>("milestoneItems" to items, "completedMilestones" to done, "milestones" to items.size)
        if (!g.isSavings) {
            val p = if (items.isEmpty()) 0 else done * 100 / items.size
            update["progress"] = p; update["status"] = if (p >= 100) "completed" else "in_progress"
        }
        db.collection("goals").document(g.id).update(update)
    }
    fun deleteGoal(g: Goal) { db.collection("goals").document(g.id).delete() }

    // ─── Reminders ────────────────────────────────────────────────────────────
    fun addReminder(title: String, description: String, dueDate: LocalDate, dueTime: String?, repeat: String) {
        db.collection("reminders").add(buildMap {
            put("title", title.trim()); put("description", description.trim()); put("dueDate", dueDate.toString())
            dueTime?.let { put("dueTime", it) }
            put("repeat", repeat); put("dismissed", false); put("lastCompletedDate", null); put("userId", uid); put("createdAt", now())
        })
    }
    fun dismissReminder(r: Reminder) = dismissReminder(context, r.id, r.repeat)
    fun deleteReminder(r: Reminder) { db.collection("reminders").document(r.id).delete() }

    companion object {
        const val PHONE_SOURCE = "phone"

        /** Same rules as the web: one-off reminders are dismissed; repeating ones move to the next day or week. */
        fun dismissReminder(context: Context, id: String, repeat: String) {
            val ref = Cloud.db(context).collection("reminders").document(id)
            val today = LocalDate.now()
            if (repeat != "daily" && repeat != "weekly") ref.update(mapOf("dismissed" to true, "lastCompletedDate" to today.toString()))
            else ref.update(mapOf("dismissed" to false, "lastCompletedDate" to today.toString(), "dueDate" to today.plusDays(if (repeat == "daily") 1 else 7).toString()))
        }
    }

    // ─── Bank transactions → Nexa web ─────────────────────────────────────────
    /**
     * Mirrors this phone's transactions into `transactions` (source "phone") and balances into
     * `financeAccounts`. Fixed document ids, so re-syncing never duplicates; records deleted on
     * this phone are removed, but an empty phone (fresh install) never wipes the cloud.
     */
    suspend fun syncFinance(records: List<Record>, accounts: List<Account>, deviceId: String) {
        val col = db.collection("transactions")
        val existing = col.whereEqualTo("userId", uid).whereEqualTo("source", PHONE_SOURCE).get().await()
        val current = existing.documents.associateBy { it.id }
        val wanted = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            records.filter { it.kind != "REVIEW" }.associate { r -> docId(r) to phoneDoc(r, deviceId) }
        }
        val ops = mutableListOf<(com.google.firebase.firestore.WriteBatch) -> Unit>()
        wanted.forEach { (id, body) ->
            val hash = JSONObject(body).toString()
            if (current[id]?.getString("syncHash") != hash) ops += { b -> b.set(col.document(id), body + mapOf("syncHash" to hash, "syncedAt" to now())) }
        }
        if (wanted.isNotEmpty()) current.forEach { (id, d) -> if (id !in wanted && d.getString("deviceId") == deviceId) ops += { b -> b.delete(col.document(id)) } }
        ops.chunked(400).forEach { chunk -> db.batch().also { b -> chunk.forEach { it(b) } }.commit().await() }
        runCatching {
            val acol = db.collection("financeAccounts")
            val old = acol.whereEqualTo("userId", uid).get().await()
            val keep = mutableSetOf<String>()
            accounts.forEach { a ->
                val own = records.filter { it.account == a.name && it.kind != "REVIEW" }
                val id = "${safe(uid).take(12)}_${safe(a.name)}"; keep += id
                acol.document(id).set(mapOf("name" to a.name, "balance" to money(balance(a, records)), "countInTotal" to a.countInTotal, "checkpoint" to own.any { it.balance != null },
                    "lastActivity" to own.maxOfOrNull { it.date }?.let { Instant.ofEpochMilli(it).toString() }, "currency" to "ETB", "userId" to uid, "updatedAt" to now())).await()
            }
            old.documents.filter { it.id !in keep }.forEach { it.reference.delete().await() }
        }
    }

    private fun safe(s: String) = s.replace(Regex("[^A-Za-z0-9_-]"), "_").take(120)
    private fun docId(r: Record) = "ph_${safe(uid).take(12)}_${safe(r.id)}"
    private fun money(centimes: Long) = BigDecimal.valueOf(centimes, 2).toDouble()

    /** Expense amounts include their fees, so web totals match the phone. Own transfers are type "transfer". */
    private fun phoneDoc(r: Record, deviceId: String): Map<String, Any?> {
        val type = when (r.kind) { "INCOME", "LOAN" -> "income"; "EXPENSE", "REPAYMENT" -> "expense"; else -> "transfer" }
        val fee = money(r.fee + r.vat); val principal = money(r.amount)
        val who = r.counterparty?.substringBefore(" · ")
        val title = when { r.kind == "TRANSFER" -> "Own-account transfer"
            who != null && r.kind == "INCOME" -> "Received from $who"; who != null && r.kind == "EXPENSE" -> "Sent to $who"
            r.category != "Other" -> r.category; r.kind == "INCOME" -> "Money received"
            r.kind == "LOAN" -> "Loan received"; r.kind == "REPAYMENT" -> "Loan repayment"; else -> "Money sent" }
        return linkedMapOf(
            "title" to title, "amount" to if (type == "expense") BigDecimal.valueOf(r.amount + r.fee + r.vat, 2).toDouble() else principal,
            "principal" to principal, "fee" to fee, "type" to type, "kind" to r.kind.lowercase(),
            "category" to if (r.kind == "LOAN" || r.kind == "REPAYMENT") "Loans" else r.category, "account" to r.account,
            "date" to Instant.ofEpochMilli(r.date).toString(), "note" to if (r.source == "Manual") r.note else "",
            "origin" to if (r.source == "SMS") "sms" else "manual", "balanceAfter" to r.balance?.let(::money), "transferDirection" to r.transferDirection, "counterparty" to r.counterparty,
            "currency" to "ETB", "source" to PHONE_SOURCE, "nativeId" to r.id, "deviceId" to deviceId, "userId" to uid,
        )
    }
}

@Suppress("unused") private val keepFieldValue = FieldValue::class
