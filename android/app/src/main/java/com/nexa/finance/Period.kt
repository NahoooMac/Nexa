package com.nexa.finance

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** Which calendar defines "a month". Months always begin on day 1 of that calendar. */
enum class Cal { GREGORIAN, ETHIOPIAN }

data class EthDate(val year: Int, val month: Int, val day: Int)

/** Pure Ethiopian (Amete Mihret) calendar arithmetic, so it can be unit tested on the JVM. */
object Ethiopic {
    private const val EPOCH = 1724221L          // Julian Day Number of 1 Meskerem 1
    private const val UNIX_JDN = 2440588L       // Julian Day Number of 1970-01-01
    val months = listOf("Meskerem","Tikimt","Hidar","Tahsas","Tir","Yekatit","Megabit","Miyazia","Ginbot","Sene","Hamle","Nehase","Pagume")

    fun toJdn(e: EthDate): Long = EPOCH + 365L * (e.year - 1) + Math.floorDiv(e.year, 4) + 30L * (e.month - 1) + e.day - 1
    fun fromJdn(jdn: Long): EthDate {
        val year = Math.floorDiv(4 * (jdn - EPOCH) + 1463, 1461L).toInt()
        val month = ((jdn - toJdn(EthDate(year, 1, 1))) / 30 + 1).toInt()
        val day = (jdn - toJdn(EthDate(year, month, 1)) + 1).toInt()
        return EthDate(year, month, day)
    }
    fun of(date: LocalDate): EthDate = fromJdn(date.toEpochDay() + UNIX_JDN)
    fun toLocal(e: EthDate): LocalDate = LocalDate.ofEpochDay(toJdn(e) - UNIX_JDN)
    /** First day of the Ethiopian month [offset] months away from the month containing [e]. */
    fun monthStart(e: EthDate, offset: Int): EthDate {
        val idx = e.year * 13 + (e.month - 1) + offset
        return EthDate(Math.floorDiv(idx, 13), Math.floorMod(idx, 13) + 1, 1)
    }
    fun monthName(month: Int) = months[month - 1]
}

/** A half-open date range [start, endExclusive). Null bounds mean unbounded (All time). */
data class DateRange(val start: LocalDate?, val endExclusive: LocalDate?) {
    operator fun contains(d: LocalDate) = (start == null || !d.isBefore(start)) && (endExclusive == null || d.isBefore(endExclusive))
    /** Days used for "per day" averages: from start up to today (never counting future days). */
    fun daysElapsed(today: LocalDate, earliest: LocalDate?): Int {
        val s = start ?: earliest ?: today
        val e = listOfNotNull(endExclusive, today.plusDays(1)).minOrNull()!!
        return ChronoUnit.DAYS.between(s, e).toInt().coerceAtLeast(1)
    }
}

sealed interface Period {
    /** A whole calendar month: 0 = this month, -1 = last month, and so on. */
    data class Month(val offset: Int) : Period
    data object Today : Period
    data object Week : Period
    /** The current month and the two whole months before it. */
    data object ThreeMonths : Period
    data object Year : Period
    data object All : Period
    data class Custom(val start: LocalDate, val end: LocalDate) : Period
}

fun Period.range(today: LocalDate, cal: Cal): DateRange = when (this) {
    is Period.Month -> monthRange(today, cal, offset)
    Period.Today -> DateRange(today, today.plusDays(1))
    Period.Week -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let { DateRange(it, it.plusDays(7)) }
    Period.ThreeMonths -> DateRange(monthRange(today, cal, -2).start, monthRange(today, cal, 0).endExclusive)
    Period.Year -> when (cal) {
        Cal.GREGORIAN -> DateRange(today.withDayOfYear(1), today.withDayOfYear(1).plusYears(1))
        Cal.ETHIOPIAN -> Ethiopic.of(today).year.let { y -> DateRange(Ethiopic.toLocal(EthDate(y, 1, 1)), Ethiopic.toLocal(EthDate(y + 1, 1, 1))) }
    }
    Period.All -> DateRange(null, null)
    is Period.Custom -> if (end.isBefore(start)) DateRange(end, start.plusDays(1)) else DateRange(start, end.plusDays(1))
}

private fun monthRange(today: LocalDate, cal: Cal, offset: Int): DateRange = when (cal) {
    Cal.GREGORIAN -> today.withDayOfMonth(1).plusMonths(offset.toLong()).let { DateRange(it, it.plusMonths(1)) }
    Cal.ETHIOPIAN -> {
        val first = Ethiopic.monthStart(Ethiopic.of(today), offset)
        DateRange(Ethiopic.toLocal(first), Ethiopic.toLocal(Ethiopic.monthStart(first, 1)))
    }
}

private fun fmt(d: LocalDate, pattern: String) = d.format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH))

/** Name of a month period, e.g. "November 2026" or "Hidar 2019". */
fun monthTitle(today: LocalDate, cal: Cal, offset: Int, short: Boolean = false): String {
    val start = monthRange(today, cal, offset).start!!
    return when (cal) {
        Cal.GREGORIAN -> if (short) fmt(start, "MMM") else fmt(start, "MMMM yyyy")
        Cal.ETHIOPIAN -> Ethiopic.of(start).let { if (short) Ethiopic.monthName(it.month).take(3) else "${Ethiopic.monthName(it.month)} ${it.year}" }
    }
}

fun Period.title(today: LocalDate, cal: Cal): String = when (this) {
    is Period.Month -> monthTitle(today, cal, offset)
    Period.Today -> "Today"
    Period.Week -> "This week"
    Period.ThreeMonths -> "Last 3 months"
    Period.Year -> if (cal == Cal.GREGORIAN) today.year.toString() else "${Ethiopic.of(today).year} E.C."
    Period.All -> "All time"
    is Period.Custom -> "Custom range"
}

/** Gregorian range text, e.g. "Dec 1 – 31, 2026" or "Nov 10 – Dec 9, 2026". */
fun gregorianSpan(start: LocalDate, endInclusive: LocalDate): String = when {
    start == endInclusive -> fmt(start, "EEE, MMM d, yyyy")
    start.year != endInclusive.year -> "${fmt(start, "MMM d, yyyy")} – ${fmt(endInclusive, "MMM d, yyyy")}"
    start.month == endInclusive.month -> "${fmt(start, "MMM d")} – ${endInclusive.dayOfMonth}, ${start.year}"
    else -> "${fmt(start, "MMM d")} – ${fmt(endInclusive, "MMM d, yyyy")}"
}

fun ethiopianSpan(start: LocalDate, endInclusive: LocalDate): String {
    val s = Ethiopic.of(start); val e = Ethiopic.of(endInclusive)
    return if (start == endInclusive) "${s.day} ${Ethiopic.monthName(s.month)} ${s.year}"
    else if (s.year == e.year) "${s.day} ${Ethiopic.monthName(s.month)} – ${e.day} ${Ethiopic.monthName(e.month)} ${e.year}"
    else "${s.day} ${Ethiopic.monthName(s.month)} ${s.year} – ${e.day} ${Ethiopic.monthName(e.month)} ${e.year}"
}

/** Human description of the dates a range covers, in the chosen calendar first. */
fun DateRange.describe(cal: Cal): String {
    if (start == null || endExclusive == null) return "Everything recorded"
    val last = endExclusive.minusDays(1)
    return when (cal) {
        Cal.GREGORIAN -> gregorianSpan(start, last)
        Cal.ETHIOPIAN -> "${ethiopianSpan(start, last)}\n${gregorianSpan(start, last)}"
    }
}
