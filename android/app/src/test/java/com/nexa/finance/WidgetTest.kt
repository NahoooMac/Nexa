package com.nexa.finance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class WidgetTest {
    private val today = LocalDate.of(2026, 12, 8)
    private fun at(day: Int, hour: Int) = LocalDate.of(2026, 12, day).atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test fun showsTotalMonthAndLatest() {
        val accounts = listOf(Account("telebirr"), Account("Bank of Abyssinia"), Account("Amole", countInTotal = false))
        val rows = listOf(
            Record(account = "telebirr", kind = "EXPENSE", amount = 250_00, fee = 1_74, vat = 26, balance = 468_16, date = at(8, 14), counterparty = "Akalnesh Alemu", source = "SMS"),
            Record(account = "Bank of Abyssinia", kind = "INCOME", amount = 3_000_00, balance = 3_177_23, date = at(2, 9), source = "SMS"),
            Record(account = "Amole", kind = "INCOME", amount = 500_00, balance = 9_000_00, date = at(3, 9), source = "SMS"),
            Record(account = "telebirr", kind = "EXPENSE", amount = 100_00, date = LocalDate.of(2026, 11, 20).atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), source = "SMS"))
        val d = widgetData(accounts, rows, today, Cal.GREGORIAN, hide = false)
        assertEquals(468_16L + 3_177_23L, d.total)          // Amole switched off: not in the total
        assertEquals(3_500_00L, d.monthIn)                    // November spending is not this month
        assertEquals(252_00L, d.monthOut)
        assertTrue(d.latestTitle!!, d.latestTitle!!.startsWith("To Akalnesh Alemu · "))
        assertEquals("−ETB 250.00", d.latestAmount)
    }

    @Test fun masksAmounts() {
        val d = widgetData(listOf(Account("telebirr")), listOf(Record(account = "telebirr", kind = "EXPENSE", amount = 250_00, date = at(8, 10), source = "SMS")), today, Cal.GREGORIAN, hide = true)
        assertEquals("−ETB ••••", d.latestAmount)
    }
}
