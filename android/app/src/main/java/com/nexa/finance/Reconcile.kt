package com.nexa.finance

import kotlin.math.abs

/**
 * Rules that keep the money counted once:
 *  - one bank or wallet = one account (not one card per number seen in a message),
 *  - the same SMS saved twice is dropped,
 *  - the same movement reported by two senders (same balance after) is dropped,
 *  - money moved between your own accounts is a transfer, not income plus spending.
 * Pure functions, so they are unit-tested without a phone.
 */
object Reconcile {
    const val SAME_SMS_WINDOW = 15 * 60_000L
    const val NO_DETAIL_WINDOW = 2 * 60_000L
    const val TWO_SENDERS_WINDOW = 10 * 60_000L
    const val OWN_TRANSFER_WINDOW = 30 * 60_000L

    fun providerOf(name: String) = name.substringBefore(" (").trim()
    fun numberOf(name: String) = name.substringAfter(" (", "").removeSuffix(")").takeIf { it.any(Char::isDigit) }

    /** "**79" and "1279" are the same account; "1279" and "5531" are not. */
    fun sameNumber(a: String, b: String): Boolean {
        val x = a.filter(Char::isDigit); val y = b.filter(Char::isDigit)
        if (x.length < 2 || y.length < 2) return false
        return if (x.length <= y.length) y.endsWith(x) else x.endsWith(y)
    }

    /** Which existing account a new message belongs to. A second card is made only for a genuinely different number. */
    fun resolveAccount(provider: String, number: String, existing: Collection<String>): String {
        val same = existing.filter { providerOf(it).equals(provider, true) }
        val numbered = same.filter { numberOf(it) != null }
        if (number.isBlank()) return same.singleOrNull() ?: numbered.firstOrNull() ?: same.firstOrNull() ?: provider
        numbered.firstOrNull { sameNumber(numberOf(it)!!, number) }?.let { return it }
        if (numbered.isEmpty() && same.isNotEmpty()) return same.first()
        return "$provider ($number)"
    }

    /** Accounts to fold into another (from → to): per bank, when at most one real account number was ever seen. */
    fun mergePlan(names: Collection<String>): Map<String, String> {
        val plan = LinkedHashMap<String, String>()
        names.groupBy { providerOf(it).lowercase() }.values.forEach { group ->
            if (group.size < 2) return@forEach
            val numbered = group.filter { numberOf(it) != null }
            // Cluster numbers that are the same account written differently ("**79" vs "1279").
            val clusters = mutableListOf<MutableList<String>>()
            numbered.forEach { n -> clusters.firstOrNull { c -> c.any { sameNumber(numberOf(it)!!, numberOf(n)!!) } }?.add(n) ?: clusters.add(mutableListOf(n)) }
            when {
                clusters.size > 1 -> clusters.forEach { c ->
                    val target = c.maxBy { numberOf(it)!!.count(Char::isDigit) }
                    c.filter { it != target }.forEach { plan[it] = target }
                }
                else -> {
                    val target = clusters.firstOrNull()?.maxBy { numberOf(it)!!.count(Char::isDigit) }
                        ?: group.firstOrNull { it == providerOf(it) } ?: group.first()
                    group.filter { it != target }.forEach { plan[it] = target }
                }
            }
        }
        return plan
    }

    /** What the record was before it was paired as a transfer. */
    fun originalKind(r: Record) = if (r.kind == "TRANSFER") (if (r.transferDirection == "IN") "INCOME" else "EXPENSE") else r.kind

    /** True when [b] is the same bank message / movement as [a]. */
    fun isDuplicate(a: Record, b: Record): Boolean {
        if (a.id == b.id || a.source != "SMS" || b.source != "SMS") return false
        if (originalKind(a) != originalKind(b) || a.amount != b.amount || originalKind(a) == "REVIEW") return false
        val dt = abs(a.date - b.date)
        return if (a.account == b.account) when {
            dt > SAME_SMS_WINDOW -> false
            a.balance != null && b.balance != null -> a.balance == b.balance
            a.reference != null && b.reference != null -> a.reference == b.reference
            else -> dt <= NO_DETAIL_WINDOW && a.balance == b.balance && a.reference == b.reference
        } else a.balance != null && a.balance == b.balance && dt <= TWO_SENDERS_WINDOW
    }

    /** Records to delete so each movement is kept once (the paired/edited/earliest copy wins). */
    fun duplicates(rows: List<Record>): Set<String> {
        val drop = HashSet<String>()
        val keepFirst = compareBy<Record>({ if (it.pairedId != null) 0 else 1 }, { if (it.note.isNotBlank() && it.kind != "REVIEW") 0 else 1 }, { it.date })
        rows.filter { it.source == "SMS" && it.kind != "REVIEW" }.groupBy { it.amount to originalKind(it) }.values.forEach { same ->
            val sorted = same.sortedWith(keepFirst)
            val kept = ArrayList<Record>()
            for (r in sorted) if (kept.any { isDuplicate(it, r) }) drop += r.id else kept += r
        }
        return drop
    }

    /** Does the from/to text name this bank or wallet? ("Telebirr", "… · Bank of Abyssinia") */
    fun mentions(text: String?, provider: String): Boolean {
        if (text.isNullOrBlank()) return false
        val aliases = (BankDirectory.find(provider)?.aliases ?: emptySet()) + BankDirectory.normalize(provider)
        val words = text.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }.map(BankDirectory::normalize)
        for (i in words.indices) for (n in 1..4) {
            if (i + n > words.size) break
            if (words.subList(i, i + n).joinToString("") in aliases) return true
        }
        return false
    }

    /** Money out of one of your accounts and the same amount into another, where a message names the other side. */
    fun ownTransfers(rows: List<Record>): List<Pair<String, String>> {
        val open = rows.filter { it.pairedId == null }
        val out = open.filter { it.kind == "EXPENSE" }; val inc = open.filter { it.kind == "INCOME" }
        fun match(o: Record, i: Record) = o.account != i.account && o.amount == i.amount && abs(o.date - i.date) <= OWN_TRANSFER_WINDOW &&
            (mentions(o.counterparty, providerOf(i.account)) || mentions(i.counterparty, providerOf(o.account)))
        val result = ArrayList<Pair<String, String>>()
        val incByAmount = inc.groupBy { it.amount }
        for (o in out) {
            val i = incByAmount[o.amount].orEmpty().filter { match(o, it) }.singleOrNull() ?: continue
            if (out.count { match(it, i) } == 1) result += o.id to i.id
        }
        return result
    }
}
