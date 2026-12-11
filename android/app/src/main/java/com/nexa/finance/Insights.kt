package com.nexa.finance

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/**
 * "Where can I save?" — reads the period's spending and turns it into a few plain tips.
 * Each tip says what is happening, by how much, and what cutting it would save.
 */
data class Insight(val kind: Kind, val title: String, val body: String, val saving: Long = 0) {
    enum class Kind { TOP, RISING, PERSON, FEES, PACE, RATE, GOOD }
}

object Insights {
    private fun money(c: Long) = "ETB " + String.format(java.util.Locale.US, "%,.0f", BigDecimal.valueOf(c, 2).setScale(0, RoundingMode.HALF_UP))
    private fun pct(part: Long, whole: Long) = if (whole <= 0) 0 else ((part * 100.0) / whole).toInt()

    /** What a spending record is "for": its category, or who it went to when it has no category. */
    fun bucket(r: Record): String = when {
        r.category != "Other" && r.category != "People" && r.category.isNotBlank() -> r.category
        r.counterparty != null -> r.counterparty.substringBefore(" · ")
        r.category == "People" -> "Sending to people"
        else -> "Other payments"
    }

    /**
     * @param now records in the chosen period, @param before the same length of time just before it,
     * @param daysElapsed / @param daysInPeriod for the month-end projection (equal when the period is over).
     */
    fun of(now: List<Record>, before: List<Record>, daysElapsed: Int, daysInPeriod: Int): List<Insight> {
        val out = mutableListOf<Insight>()
        val spend = now.filter { it.kind == "EXPENSE" }
        val spendTotal = spend.sumOf { it.amount }
        val income = now.filter { it.kind == "INCOME" }.sumOf { it.amount }
        val fees = now.filter { it.kind != "REVIEW" }.sumOf { it.fee + it.vat }
        val feeCount = now.count { it.kind != "REVIEW" && it.fee + it.vat > 0 }
        if (spendTotal == 0L && fees == 0L) return emptyList()

        // 1. Where most of the money goes
        val buckets = spend.groupBy(::bucket).mapValues { e -> e.value.sumOf { it.amount } }.entries.sortedByDescending { it.value }
        buckets.firstOrNull()?.let { (name, amt) ->
            val share = pct(amt, spendTotal)
            if (share >= 25 && buckets.size > 1 || buckets.size == 1) {
                val cut = amt / 5   // a 20% cut
                val n = tr(name)
                out += Insight(Insight.Kind.TOP, tr("Most of your money goes to %1\$s").format(n),
                    tr("%1\$s%% of your spending (%2\$s) went to %3\$s. Cutting it by a fifth would save about %4\$s.").format(share, money(amt), n, money(cut)), cut)
            }
        }

        // 2. What grew compared with the period before
        val prev = before.filter { it.kind == "EXPENSE" }.groupBy(::bucket).mapValues { e -> e.value.sumOf { it.amount } }
        buckets.map { (name, amt) -> Triple(name, amt, prev[name] ?: 0L) }
            .filter { (_, amt, old) -> old > 0 && amt - old >= 50_000 && amt >= old * 13 / 10 }   // +30% and at least ETB 500 more
            .maxByOrNull { (_, amt, old) -> amt - old }
            ?.let { (name, amt, old) ->
                val n = tr(name)
                out += Insight(Insight.Kind.RISING, tr("%1\$s is up %2\$s%%").format(n, pct(amt - old, old)),
                    tr("You spent %1\$s on %2\$s, %3\$s more than the period before. Going back to your usual would save %3\$s.").format(money(amt), n, money(amt - old)), amt - old)
            }

        // 3. Who you send to most often (many small payments add up)
        spend.filter { it.counterparty != null }.groupBy { it.counterparty!!.substringBefore(" · ") }
            .filter { it.value.size >= 3 }.maxByOrNull { e -> e.value.sumOf { it.amount } }
            ?.let { (who, list) ->
                val amt = list.sumOf { it.amount }
                out += Insight(Insight.Kind.PERSON, tr("%1\$s payments to %2\$s").format(list.size, who),
                    tr("Together that's %1\$s. If these are planned, one monthly transfer is easier to track and costs fewer fees.").format(money(amt)))
            }

        // 4. Fees and VAT
        if (fees >= 5_000) {
            out += Insight(Insight.Kind.FEES, tr("%1\$s lost to fees & VAT").format(money(fees)),
                tr("%1\$s transactions had charges. Fewer, larger transfers, or same-bank transfers (usually free), would cut most of this.").format(feeCount), fees / 2)
        }

        // 5. Month-end projection while the period is still running
        if (daysElapsed in 3 until daysInPeriod && spendTotal > 0) {
            val projected = (spendTotal + fees) * daysInPeriod / daysElapsed
            val lastTotal = before.filter { it.kind == "EXPENSE" }.sumOf { it.amount } + before.filter { it.kind != "REVIEW" }.sumOf { it.fee + it.vat }
            val vs = if (lastTotal > 0) tr(" (last period: %1\$s)").format(money(lastTotal)) else ""
            val daily = if (lastTotal > spendTotal + fees) tr("%1\$s a day.").format(money((lastTotal - spendTotal - fees) / (daysInPeriod - daysElapsed))) else tr("you're already past it.")
            out += Insight(Insight.Kind.PACE, tr("On track to spend %1\$s").format(money(projected)),
                tr("At your pace so far, this period ends at about %1\$s%2\$s. Daily budget to stay at last period's level: %3\$s").format(money(projected), vs, daily))
        }

        // 6. How much of what came in was kept
        if (income > 0) {
            val kept = income - spendTotal - fees
            val rate = pct(kept, income)
            out += if (kept <= 0) Insight(Insight.Kind.RATE, tr("You spent more than you received"),
                tr("Spending was %1\$s more than money in. Aim to keep at least 10%% (%2\$s) of what comes in.").format(money(-kept), money(income / 10)), -kept + income / 10)
            else if (rate < 20) Insight(Insight.Kind.RATE, tr("You kept %1\$s%% of your income").format(rate),
                tr("You saved %1\$s. Reaching 20%% would mean %2\$s more set aside; try moving it to a goal when money arrives.").format(money(kept), money(income / 5 - kept)), income / 5 - kept)
            else Insight(Insight.Kind.GOOD, tr("Nice: you kept %1\$s%% of your income").format(rate),
                tr("You saved %1\$s this period. Put it in a goal so it stays saved.").format(money(kept)))
        }
        return out
    }

    /** The same number of days just before [start, end). */
    fun previous(start: LocalDate, endExclusive: LocalDate): Pair<LocalDate, LocalDate> {
        val days = java.time.temporal.ChronoUnit.DAYS.between(start, endExclusive)
        return start.minusDays(days) to start
    }
}
