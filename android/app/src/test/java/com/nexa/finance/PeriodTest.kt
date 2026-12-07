package com.nexa.finance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PeriodTest {
    private val today = LocalDate.of(2026, 12, 4)

    @Test fun ethiopianNewYearAndPagume() {
        assertEquals(EthDate(2019, 1, 1), Ethiopic.of(LocalDate.of(2026, 9, 11)))
        assertEquals(EthDate(2018, 13, 5), Ethiopic.of(LocalDate.of(2026, 9, 10)))
        // 2019 E.C. is a leap year: Pagume has 6 days, so the next new year falls on Sep 12, 2027.
        assertEquals(EthDate(2019, 13, 6), Ethiopic.of(LocalDate.of(2027, 9, 11)))
        assertEquals(EthDate(2020, 1, 1), Ethiopic.of(LocalDate.of(2027, 9, 12)))
        assertEquals(EthDate(2019, 3, 25), Ethiopic.of(today))
        for (offset in -800..800) {
            val d = today.plusDays(offset.toLong())
            assertEquals(d, Ethiopic.toLocal(Ethiopic.of(d)))
        }
    }

    @Test fun gregorianMonthsStartOnDayOne() {
        assertEquals(DateRange(LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 1)), Period.Month(0).range(today, Cal.GREGORIAN))
        assertEquals(DateRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1)), Period.Month(-1).range(today, Cal.GREGORIAN))
        assertEquals(DateRange(LocalDate.of(2025, 12, 1), LocalDate.of(2026, 1, 1)), Period.Month(-12).range(today, Cal.GREGORIAN))
        val last = Period.Month(-1).range(today, Cal.GREGORIAN)
        assertTrue(LocalDate.of(2026, 11, 30) in last)
        assertFalse(LocalDate.of(2026, 12, 1) in last)
        assertEquals(DateRange(LocalDate.of(2026, 10, 1), LocalDate.of(2027, 1, 1)), Period.ThreeMonths.range(today, Cal.GREGORIAN))
    }

    @Test fun ethiopianMonthsStartOnDayOne() {
        // 1 Hidar 2019 = Nov 10, 2026; 1 Tahsas 2019 = Dec 10, 2026.
        assertEquals(DateRange(LocalDate.of(2026, 11, 10), LocalDate.of(2026, 12, 10)), Period.Month(0).range(today, Cal.ETHIOPIAN))
        assertEquals(DateRange(LocalDate.of(2026, 10, 11), LocalDate.of(2026, 11, 10)), Period.Month(-1).range(today, Cal.ETHIOPIAN))
        // Going back from Meskerem crosses Pagume into the previous year.
        val meskerem = LocalDate.of(2026, 9, 20)
        assertEquals(DateRange(LocalDate.of(2026, 9, 6), LocalDate.of(2026, 9, 11)), Period.Month(-1).range(meskerem, Cal.ETHIOPIAN))
        assertEquals("Hidar 2019", Period.Month(0).title(today, Cal.ETHIOPIAN))
    }

    @Test fun labelsAndAverages() {
        assertEquals("November 2026", Period.Month(-1).title(today, Cal.GREGORIAN))
        assertEquals("Nov 1 – 30, 2026", Period.Month(-1).range(today, Cal.GREGORIAN).describe(Cal.GREGORIAN))
        assertEquals("Nov 30 – Dec 6, 2026", Period.Week.range(today, Cal.GREGORIAN).describe(Cal.GREGORIAN))
        assertEquals(4, Period.Month(0).range(today, Cal.GREGORIAN).daysElapsed(today, null))
        assertEquals(30, Period.Month(-1).range(today, Cal.GREGORIAN).daysElapsed(today, null))
        val custom = Period.Custom(LocalDate.of(2026, 11, 5), LocalDate.of(2026, 11, 3)).range(today, Cal.GREGORIAN)
        assertEquals(DateRange(LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 6)), custom)
    }
}
