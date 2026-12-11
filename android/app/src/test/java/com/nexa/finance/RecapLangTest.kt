package com.nexa.finance

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class RecapLangTest {
    private val mon = LocalDate.of(2026, 12, 7)          // a Monday
    private fun ms(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    @After fun english() { Lang.code = "en" }

    @Test fun recapAppearsSundayEveningAndHides24hAfterReading() {
        val sat = LocalDateTime.of(2026, 12, 12, 20, 0)
        val sunBefore = LocalDateTime.of(2026, 12, 13, 17, 59)
        val sunAfter = LocalDateTime.of(2026, 12, 13, 18, 0)
        assertEquals(mon.minusWeeks(1), WeeklyRecap.dueWeek(sat))              // during the week: last week's recap
        assertEquals(mon.minusWeeks(1), WeeklyRecap.dueWeek(sunBefore))
        assertEquals(mon, WeeklyRecap.dueWeek(sunAfter))                         // Sunday 6 PM: this week's recap
        // unread: shows; read 23 h ago: still shows; read 25 h ago: hidden
        assertEquals(mon, WeeklyRecap.visibleWeek(sunAfter, ms(sunAfter), null, 0, null))
        val readAt = ms(sunAfter)
        assertEquals(mon, WeeklyRecap.visibleWeek(sunAfter.plusHours(23), ms(sunAfter.plusHours(23)), mon, readAt, null))
        assertNull(WeeklyRecap.visibleWeek(sunAfter.plusHours(25), ms(sunAfter.plusHours(25)), mon, readAt, null))
        // next Sunday the new week's recap appears
        val nextSun = sunAfter.plusWeeks(1)
        assertEquals(mon.plusWeeks(1), WeeklyRecap.visibleWeek(nextSun, ms(nextSun), mon, readAt, null))
        // no recap for a week before NEXA was first used
        assertNull(WeeklyRecap.visibleWeek(sunBefore, ms(sunBefore), null, 0, mon))
    }

    @Test fun recapTotalsGoalsAndTips() {
        fun at(d: Int) = LocalDate.of(2026, 12, d).atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val rows = listOf(
            Record(account = "Bank of Abyssinia", kind = "INCOME", amount = 10_000_00, date = at(8), source = "SMS"),
            Record(account = "CBE", kind = "EXPENSE", amount = 2_000_00, date = at(9), category = "Cash withdrawal", source = "SMS"),
            Record(account = "telebirr", kind = "EXPENSE", amount = 3_000_00, fee = 10_00, date = at(10), category = "Food & drink", source = "SMS"),
            Record(account = "telebirr", kind = "EXPENSE", amount = 1_000_00, date = at(3), category = "Food & drink", source = "SMS"))  // last week
        val goal = Goal("g1", "Laptop", "", "savings", "#fff", "medium", null, 40_000.0, 10_000.0, emptyList(), 0, "active", null, "")
        val d = WeeklyRecap.build(mon, rows, listOf(goal), emptyMap(), mapOf("g1" to 8_000.0))
        assertEquals(10_000_00L, d.income); assertEquals(1, d.deposits)
        assertEquals(5_010_00L, d.spending); assertEquals(2_000_00L, d.cash); assertEquals(10_00L, d.fees)
        assertEquals(1_000_00L, d.lastWeekSpending)
        assertEquals(25, d.goals.single().percent); assertEquals(2_000.0, d.goals.single().addedThisWeek!!, 0.01)
        assertTrue(d.tips.isNotEmpty())
    }

    @Test fun amharicSwitch() {
        assertEquals("Total balance", tr("Total balance"))
        Lang.code = "am"
        assertEquals("ጠቅላላ ቀሪ ሂሳብ", tr("Total balance"))
        assertEquals("ETB 250.00 ልከዋል", tr("You sent %s").format("ETB 250.00"))
        assertEquals("ከገቢዎ 12% አስቀምጠዋል", tr("You kept %1\$s%% of your income").format(12))
        assertEquals("Some new text", tr("Some new text"))           // untranslated falls back to English
        // every tip still formats in Amharic
        val tips = Insights.of(listOf(Record(account = "telebirr", kind = "EXPENSE", amount = 900_00, fee = 60_00, date = 0, category = "Food & drink", source = "SMS"),
            Record(account = "x", kind = "INCOME", amount = 500_00, date = 0, source = "SMS")), emptyList(), 10, 30)
        assertTrue(tips.isNotEmpty()); assertTrue(tips.joinToString { it.title + it.body }, tips.all { t -> listOf(t.title, t.body).none { Regex("%[0-9]*\\\$?[sd]").containsMatchIn(it) } })
    }
}
