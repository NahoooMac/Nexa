package com.nexa.finance

import java.math.BigDecimal
import java.security.MessageDigest

enum class Kind { INCOME, EXPENSE, LOAN, REPAYMENT, TRANSFER, REVIEW }
data class Parsed(val provider: String, val kind: Kind, val amount: Long, val fee: Long = 0, val vat: Long = 0,
                  val balance: Long? = null, val account: String = "", val reference: String? = null, val category: String = "Other",
                  val counterparty: String? = null)
interface BankParser {
    val provider: String
    fun accepts(sender: String): Boolean
    fun parse(body: String): Parsed?
}
private const val number = "([0-9]+(?:,[0-9]{3})*(?:\\.[0-9]{1,2})?)(?![0-9]|[.,][0-9])"
private const val currency = "(?:ETB|Birr|Br)"
private fun money(s: String?): Long? = runCatching { BigDecimal(s!!.replace(",", "")).movePointRight(2).longValueExact() }.getOrNull()
private fun value(body: String, label: String): Long? {
    // "VAT: 0.98", "charge of 6.50", "service fee is ETB 1.74", "VAT on the service fee is ETB 0.26"
    val r = Regex("(?i)\\b(?:$label)\\b(?:[^0-9\\n.]{0,30}?\\b(?:is|of))?\\s*(?:is|of|:|=)?\\s*(?:$currency\\s*)?$number(?:\\s*$currency)?")
    return money(r.find(body)?.groupValues?.get(1))
}
private fun principal(body: String, label: String): Long? {
    // Allows a few words between the verb and the amount: "transferred to other bank ETB 1,000".
    val r = Regex("(?i)\\b(?:$label)\\b[^0-9\\n.]{0,30}?(?:$currency\\s*$number|$number\\s*$currency)")
    val m = r.find(body) ?: return null
    return money(m.groupValues.drop(1).firstOrNull { it.isNotEmpty() })
}
private val balanceLabel = Regex("(?i)\\b(available\\s+balance|avail(?:able)?\\.?\\s*bal(?:ance)?\\.?|current\\s+balance|ledger\\s+balance|remaining\\s+balance|" +
    "account\\s+balance|new\\s+balance|closing\\s+balance|balance|bal\\.?)(?![a-z])")
private val dateLike = Regex("\\d{1,4}[-/.]\\d{1,2}[-/.]\\d{1,4}(?:[ T]+\\d{1,2}:\\d{2}(?::\\d{2})?(?:\\s*[AaPp][Mm])?)?")
private val withCurrency = Regex("(?i)$currency\\.?\\s*$number|$number\\s*$currency")
/**
 * The balance a bank reports after the transaction. Handles wording like "Avail. Bal: ETB 5,000",
 * "current balance is ETB 1,234.56" and "balance as of 05/12/2026 10:31 is ETB 9,876.00".
 */
internal fun balanceOf(body: String): Long? {
    for (m in balanceLabel.findAll(body)) {
        val tail = dateLike.replace(body.substring(m.range.last + 1).take(80), " ")
        val amount = withCurrency.find(tail)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }
            ?: Regex("^[^0-9]{0,25}$number").find(tail)?.groupValues?.get(1)
        money(amount)?.let { return it }
    }
    return Regex("ቀሪ\\s*(?:ሂሳብ(?:ዎ)?)?[^0-9]{0,24}$number").find(body)?.groupValues?.get(1)?.let(::money)
}

private val referenceRx = Regex("(?i)\\b(?:ref(?:erence)?|transaction\\s+(?:id|number|no\\.?)|txn\\s*id|trx)\\s*(?:number|no\\.?)?\\s*(?:is)?\\s*[:#=]?\\s*([A-Z0-9-]*[0-9][A-Z0-9-]*)")
/** "by Reference DKS1RJLJ5P", "Your transaction number is DL464241GO", "Ref: FT2612…". */
internal fun referenceOf(body: String): String? = referenceRx.find(body)?.groupValues?.get(1)?.takeIf { it.length >= 5 }

private fun tidyName(raw: String): String {
    val t = raw.trim().trim('.', ',', '-').replace(Regex("\\s+"), " ")
    // Banks often send names in capitals: "NAHOM MEKONNEN DEBEBE" -> "Nahom Mekonnen Debebe"
    return if (t.any { it.isLetter() } && t == t.uppercase() && t.length > 4)
        t.lowercase().split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } } else t
}
private val stopWords = "on|at|by|via|with|ref|reference|in|for|from|to|and|your|is|was"
/**
 * Who the money went to or came from, e.g. "to Akalnesh Alemu (2519****8436)",
 * "To 136532979 (NAHOM MEKONNEN DEBEBE) In Bank of Abyssinia", "from Telebirr by Reference …".
 * Returns null when the message doesn't say.
 */
internal fun counterpartyOf(body: String, kind: Kind): String? {
    val name = "([A-Za-z][A-Za-z.'&-]*(?:\\s+(?!(?:$stopWords)\\b)[A-Za-z][A-Za-z.'&-]*){0,4})"
    val bankTail = "(?:\\s+in\\s+((?:[A-Z][A-Za-z&]*\\s*){1,5}?)(?=\\s+with\\b|[.,]|\\s*$))?"
    val outgoing = kind != Kind.INCOME && kind != Kind.LOAN
    val dir = if (outgoing) "to" else "from"
    // Account number then name in brackets (Awash style), optionally "In <Bank>"
    Regex("(?i)\\b$dir\\s+[0-9*xX]{4,}\\s*\\(([^)]{2,60})\\)" + bankTail).find(body)?.let { m ->
        val bank = m.groupValues[2].trim()
        return tidyName(m.groupValues[1]) + if (bank.isNotEmpty()) " · " + tidyName(bank) else ""
    }
    // Name then phone/account in brackets (telebirr style)
    Regex("(?i)\\b$dir\\s+$name\\s*\\([0-9*xX+ ]{4,}\\)").find(body)?.let { return tidyName(it.groupValues[1]) }
    // Plain name followed by a stop word: "from Telebirr by Reference", "to Abebe Kebede on 04/12"
    Regex("(?i)\\b$dir\\s+$name(?=\\s+(?:on|at|by|via|with|ref|reference|for)\\b|\\s*[.,(])").find(body)?.let { m ->
        val n = m.groupValues[1]
        if (!Regex("(?i)^(?:your|the|other|another|my|account|a/c|wallet|bank|merchant)\\b").containsMatchIn(n)) return tidyName(n)
    }
    return null
}

private val cashDebit = Regex("(?i)\\b(?:was|has\\s+been|is)\\s+debited\\s+with\\b")
private val notCash = Regex("(?i)\\b(?:transferr?ed|transfer|sent|paid|payment|purchase[ds]?|merchant|bill|airtime|top\\s*-?up|to\\s+(?:account|a/c|acc))\\b")

abstract class ExplicitTemplate(override val provider: String, private val aliases: Set<String>) : BankParser {
    override fun accepts(sender: String) = BankDirectory.normalize(sender) in aliases
    override fun parse(body: String): Parsed? {
        val rules = listOf(
            Kind.REPAYMENT to "repaid|loan repayment|repayment",
            Kind.LOAN to "loan disbursed|borrowed|loan received|credit loan",
            Kind.EXPENSE to "debited|sent|paid|withdrawn|transferred|payment",
            Kind.INCOME to "credited|received|deposited"
        )
        val candidates = rules.mapNotNull { (k, label) -> principal(body, label)?.let { k to it } }
        val first = candidates.firstOrNull() ?: return null
        if (first.second <= 0 || (candidates.size > 1 && first.first !in setOf(Kind.LOAN, Kind.REPAYMENT))) return null
        // Your own account number only: "to account 1000…" / "from A/c …" belongs to the other person.
        val account = Regex("(?i)(\\b(?:to|from|into|beneficiary|receiver|of)\\s+(?:the\\s+)?)?\\b(?:account|wallet|a/c)\\s*(?:no\\.?|number|:)?\\s*([0-9]*[*xX]*[0-9]{2,})")
            .findAll(body).firstOrNull { it.groupValues[1].isEmpty() }?.groupValues?.get(2)?.takeLast(4).orEmpty()
        val ref = referenceOf(body)
        val who = counterpartyOf(body, first.first)
        val category = when {
            body.contains("withdraw", true) -> "Cash withdrawal"
            // "was debited with ETB …" with no receiver, transfer or payment named = cash taken out at an ATM or branch.
            first.first == Kind.EXPENSE && who == null && cashDebit.containsMatchIn(body) && !notCash.containsMatchIn(body) -> "Cash withdrawal"
            body.contains("airtime", true) -> "Airtime & data"
            body.contains("utility", true) -> "Utilities"
            first.first == Kind.EXPENSE || first.first == Kind.INCOME -> "People"
            else -> "Loans"
        }
        val fee = (value(body, "service fee|transaction fee|fee|charge") ?: 0) + (value(body, "EDRRF") ?: 0)
        return Parsed(provider, first.first, first.second, fee, value(body, "VAT") ?: 0, balanceOf(body), account, ref, category, who)
    }
}
class CbeParser : ExplicitTemplate("CBE", setOf("cbe","commercialbankofethiopia"))
class TelebirrParser : ExplicitTemplate("telebirr", setOf("telebirr","127","telebirr127"))
class CbeBirrParser : ExplicitTemplate("CBE Birr", setOf("cbebirr"))
class DirectoryParser(bank: Bank) : ExplicitTemplate(bank.name, bank.aliases)

object SmsParser {
    private val parsers = listOf(CbeParser(), TelebirrParser(), CbeBirrParser())
    private val otp = Regex("(?i)\\b(otp|one[- ]time|verification code|authentication code|security code|passcode|password|pin|do not share)\\b|የማረጋገጫ ኮድ|የይለፍ ቃል")
    // A message needs an amount AND a money movement to be treated as a transaction; bank ads and notices are ignored.
    private val amountSignal = Regex("(?i)\\b(?:ETB|Birr|Br)\\.?\\s*[0-9][0-9,]*(?:\\.[0-9]{1,2})?|[0-9][0-9,]*(?:\\.[0-9]{1,2})?\\s*(?:ETB|Birr|Br)\\b|[0-9][0-9,]*(?:\\.[0-9]{1,2})?\\s*ብር")
    private val movementSignal = Regex("(?i)\\b(debited|credited|received|sent|paid|withdrawn|withdrew|transferred|deposited|repaid|purchased|charged)\\b|ተቀንሷል|ተቀናሽ|ገቢ\\s*ተደርጓል|ተልኳል|ተላልፏል|ተከፍሏል")
    private val promoSignal = Regex("(?i)\\b(win|winner|offer|promo(?:tion)?|discount|cashback|congratulations|download|install|click|visit|dial|subscribe|lottery|prize)\\b|https?://|www\\.")
    private val accountSignal = Regex("(?i)\\b(your\\s+(?:account|a/c|acct|wallet)|a/c|acct)\\b")
    /** Promotional text with no reference to the user's own account. */
    // Real messages also carry receipt and survey links, so a link or promo word only counts when nothing
    // in the message points to the user's own money (their account, a balance, or a transaction reference).
    fun isAdvert(body: String): Boolean = promoSignal.containsMatchIn(body) &&
        !accountSignal.containsMatchIn(body) && balanceOf(body) == null && referenceOf(body) == null
    /** True only for messages that look like a real transaction: an amount, a movement verb, and not an advert. */
    fun looksLikeTransaction(body: String): Boolean =
        amountSignal.containsMatchIn(body) && movementSignal.containsMatchIn(body) && !isAdvert(body)
    fun parse(sender: String, body: String, customAliases: Map<String, String> = emptyMap()): Parsed? {
        if (otp.containsMatchIn(body)) return null
        val alias = BankDirectory.normalize(sender)
        val custom = customAliases[alias]
        val parser = if (custom != null) DirectoryParser(Bank(custom, setOf(alias))) else
            parsers.firstOrNull { it.accepts(sender) } ?: BankDirectory.find(sender)?.let { DirectoryParser(it) }
        if (parser != null) return parser.parse(body)?.takeIf { !isAdvert(body) } ?: if (looksLikeTransaction(body))
            Parsed(parser.provider, Kind.REVIEW, 0) else null
        // Only retain review metadata for explicitly financial-looking messages, never the text.
        if (looksLikeTransaction(body)) return Parsed("Unrecognized", Kind.REVIEW, 0)
        return null
    }
    fun fingerprint(sender: String, body: String, timestamp: Long): String =
        MessageDigest.getInstance("SHA-256").digest("$sender\u0000$timestamp\u0000$body".toByteArray()).joinToString("") { "%02x".format(it) }
}

data class TransferCandidate(val id: String, val account: String, val kind: Kind, val amount: Long, val date: Long)
fun transferPairs(items: List<TransferCandidate>): List<Pair<String, String>> {
    // Only unique, cross-account, equal-amount matches within 5 minutes. User confirms in UI.
    // Grouped by amount so large histories stay fast (was every-outgoing × every-incoming).
    fun match(o: TransferCandidate, i: TransferCandidate) =
        o.account != i.account && o.amount == i.amount && kotlin.math.abs(o.date-i.date) <= 300_000
    val result = ArrayList<Pair<String, String>>()
    items.filter { it.kind == Kind.EXPENSE || it.kind == Kind.INCOME }.groupBy { it.amount }.values.forEach { same ->
        val outgoing = same.filter { it.kind == Kind.EXPENSE }
        val incoming = same.filter { it.kind == Kind.INCOME }
        if (outgoing.isEmpty() || incoming.isEmpty()) return@forEach
        for (o in outgoing) {
            val i = incoming.filter { match(o, it) }.singleOrNull() ?: continue
            if (outgoing.count { match(it, i) } == 1) result += o.id to i.id
        }
    }
    return result
}
