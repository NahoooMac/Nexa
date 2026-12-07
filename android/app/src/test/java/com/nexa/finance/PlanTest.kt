package com.nexa.finance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class PlanTest {
    private fun goal(target: Double? = null, saved: Double = 0.0, steps: List<Boolean> = emptyList(), linked: String? = null) =
        Goal("g", "Laptop", "", "savings", "#10b981", "medium", null, target, saved, steps.mapIndexed { i, d -> Milestone(mapOf("id" to "$i", "title" to "s$i", "completed" to d)) },
            0, "in_progress", linked, "")

    @Test fun savingsGoalProgress() {
        assertEquals(25, goalProgress(goal(target = 60000.0, saved = 15000.0), emptyMap()))
        assertEquals(100, goalProgress(goal(target = 1000.0, saved = 5000.0), emptyMap()))
    }

    @Test fun linkedGoalFollowsAccountBalance() {
        val g = goal(target = 10000.0, saved = 0.0, linked = "CBE (4321)")
        val balances = mapOf("CBE (4321)" to 250_000L) // ETB 2,500.00 in centimes
        assertEquals(2500.0, goalSaved(g, balances), 0.001)
        assertEquals(25, goalProgress(g, balances))
        assertEquals(0.0, goalSaved(g, emptyMap()), 0.001) // account missing: falls back to stored amount
    }

    @Test fun lifeGoalProgressFromSteps() {
        assertEquals(50, goalProgress(goal(steps = listOf(true, false, true, false)), emptyMap()))
        assertEquals(0, goalProgress(goal(), emptyMap()))
    }

    @Test fun reminderTimes() {
        val at = ReminderAlarms.dueAt("2026-12-08", "18:30")!!
        assertEquals(LocalDate.of(2026, 12, 8).atTime(18, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), at)
        val morning = ReminderAlarms.dueAt("2026-12-08", null)!! // no time → 9:00
        assertEquals(LocalDate.of(2026, 12, 8).atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), morning)
        assertNull(ReminderAlarms.dueAt("not a date", "10:00"))
    }

    @Test fun friendlyDays() {
        val today = LocalDate.of(2026, 12, 7)
        assertEquals("Today", dayLabel(today, today)); assertEquals("Tomorrow", dayLabel(today.plusDays(1), today))
        assertEquals("Wed, Dec 9", dayLabel(today.plusDays(2), today))
    }
}
