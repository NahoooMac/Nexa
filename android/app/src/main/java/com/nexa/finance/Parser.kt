package com.nexa.finance

import java.math.BigDecimal
import java.security.MessageDigest

enum class Kind { INCOME, EXPENSE, LOAN, REPAYMENT, TRANSFER, REVIEW }
data class Parsed(val provider: String, val kind: Kind, val amount: Long, val fee: Long = 0, val vat: Long = 0,
                  val balance: Long? = null, val account: String = "", val reference: String? = null, val category: String = "Other")
interface BankParser {
    val provider: String
    fun accepts(sender: String): Boolean
    fun parse(body: String): Parsed?
}
private const val number = "([0-9]+(?:,[0-9]{3})*(?:\\.[0-9]{1,2})?)(?![0-9]|[.,][0-9])"
private const val currency = "(?:ETB|Birr|Br)"
private fun money(s: String?): Long? = runCatching { BigDecimal(s!!.replace(",", "")).movePointRight(2).longValueExact() }.getOrNull()
private fun value(body: String, label: String): Long? {
    val r = Regex("(?i)\\b(?:$label)\\b\\s*(?:is|of|:|=)?\\s*(?:$currency\\s*)?$number(?:\\s*$currency)?")
    return money(r.find(body)?.groupValues?.get(1))
}
private fun principal(body: String, label: String): Long? {
    val r = Regex("(?i)\\b(?:$label)\\b\\s*(?:with|of|amount|successfully|is|:)?\\s*(?:$currency\\s*$number|$number\\s*$currency)")
    val m = r.find(body) ?: return null
    return money(m.groupValues.drop(1).firstOrNull { it.isNotEmpty() })
}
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
        val account = Regex("(?i)\\b(?:account|wallet|a/c)\\s*(?:no\\.?|number|:)?\\s*([*xX]*[0-9]{3,})").find(body)?.groupValues?.get(1)?.takeLast(4).orEmpty()
        val ref = Regex("(?i)\\b(?:ref(?:erence)?|transaction id|txn id)\\s*[:#]?\\s*([A-Z0-9-]{5,})").find(body)?.groupValues?.get(1)
        val category = when {
            body.contains("withdraw", true) -> "Cash withdrawal"
            body.contains("airtime", true) -> "Airtime & data"
            body.contains("utility", true) -> "Utilities"
            first.first == Kind.EXPENSE || first.first == Kind.INCOME -> "People"
            else -> "Loans"
        }
        return Parsed(provider, first.first, first.second, value(body, "service fee|transaction fee|fee|charge") ?: 0,
            value(body, "VAT") ?: 0, value(body, "available balance|remaining balance|balance"), account, ref, category)
    }
}
class CbeParser : ExplicitTemplate("CBE", setOf("cbe","commercialbankofethiopia"))
class TelebirrParser : ExplicitTemplate("telebirr", setOf("telebirr","127","telebirr127"))
class CbeBirrParser : ExplicitTemplate("CBE Birr", setOf("cbebirr"))
class DirectoryParser(bank: Bank) : ExplicitTemplate(bank.name, bank.aliases)

object SmsParser {
    private val parsers = listOf(CbeParser(), TelebirrParser(), CbeBirrParser())
    private val otp = Regex("(?i)\\b(otp|one[- ]time|verification code|authentication code|security code|passcode|password|pin|do not share)\\b|የማረጋገጫ ኮድ|የይለፍ ቃል")
    private val financialSignal = Regex("(?i)\\b(ETB|Birr|Br)\\b|ብር")
    private val transactionSignal = Regex("(?i)\\b(debited|credited|received|sent|paid|transaction|balance|withdrawn|transferred|repayment|loan)\\b|ተቀናሽ|ገቢ|ቀሪ|ተላልፏል")
    fun parse(sender: String, body: String, customAliases: Map<String, String> = emptyMap()): Parsed? {
        if (otp.containsMatchIn(body)) return null
        val alias = BankDirectory.normalize(sender)
        val custom = customAliases[alias]
        val parser = if (custom != null) DirectoryParser(Bank(custom, setOf(alias))) else
            parsers.firstOrNull { it.accepts(sender) } ?: BankDirectory.find(sender)?.let { DirectoryParser(it) }
        if (parser != null) return parser.parse(body) ?: if (financialSignal.containsMatchIn(body) || transactionSignal.containsMatchIn(body))
            Parsed(parser.provider, Kind.REVIEW, 0) else null
        // Only retain review metadata for explicitly financial-looking messages, never the text.
        if (financialSignal.containsMatchIn(body) && transactionSignal.containsMatchIn(body))
            return Parsed("Unrecognized", Kind.REVIEW, 0)
        return null
    }
    fun fingerprint(sender: String, body: String, timestamp: Long): String =
        MessageDigest.getInstance("SHA-256").digest("$sender\u0000$timestamp\u0000$body".toByteArray()).joinToString("") { "%02x".format(it) }
}

data class TransferCandidate(val id: String, val account: String, val kind: Kind, val amount: Long, val date: Long)
fun transferPairs(items: List<TransferCandidate>): List<Pair<String, String>> {
    // Only unique, cross-account, equal-amount matches within 5 minutes. User confirms in UI.
    val outgoing = items.filter { it.kind == Kind.EXPENSE }
    val incoming = items.filter { it.kind == Kind.INCOME }
    fun match(o: TransferCandidate, i: TransferCandidate) =
        o.account != i.account && o.amount == i.amount && kotlin.math.abs(o.date-i.date) <= 300_000
    return outgoing.mapNotNull { o ->
        val i = incoming.filter { match(o,it) }.singleOrNull() ?: return@mapNotNull null
        if (outgoing.count { match(it,i) } == 1) o.id to i.id else null
    }
}
