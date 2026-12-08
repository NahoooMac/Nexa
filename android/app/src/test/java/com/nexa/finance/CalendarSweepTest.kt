package com.nexa.finance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Every day header shows an Ethiopian date, so the converter must work for every day. */
class CalendarSweepTest {
    @Test fun everyDayConvertsAndRoundTrips() {
        var d = LocalDate.of(2000, 1, 1)
        val bad = mutableListOf<String>()
        while (d.isBefore(LocalDate.of(2040, 1, 1))) {
            val e = Ethiopic.of(d)
            if (e.month !in 1..13 || e.day !in 1..30 || (e.month == 13 && e.day > 6) || Ethiopic.toLocal(e) != d) bad += "$d -> $e"
            else runCatching { ethText(d) }.onFailure { bad += "$d text: $it" }
            d = d.plusDays(1)
        }
        assertTrue(bad.take(10).joinToString("\n"), bad.isEmpty())
        assertEquals(EthDate(2019, 1, 1), Ethiopic.of(LocalDate.of(2026, 9, 11)))
    }
}
