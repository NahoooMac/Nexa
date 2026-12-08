package com.nexa.finance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InsightsTest {
    private fun ex(amount: Long, cat: String = "Other", who: String? = null, fee: Long = 0) =
        Record(account = "telebirr", kind = "EXPENSE", amount = amount, fee = fee, date = 0, category = cat, counterparty = who, source = "SMS")
    private fun inc(amount: Long) = Record(account = "Bank of Abyssinia", kind = "INCOME", amount = amount, date = 0, source = "SMS")

    @Test fun findsBiggestSpendingAndSaving() {
        val now = listOf(ex(6_000_00, "Food"), ex(1_000_00, "Transport"), ex(1_000_00, "Airtime"), inc(10_000_00))
        val tips = Insights.of(now, emptyList(), 30, 30)
        val top = tips.first { it.kind == Insight.Kind.TOP }
        assertTrue(top.title.contains("Food")); assertTrue(top.body.contains("75%"))
        assertEquals(1_200_00L, top.saving)
        assertTrue(tips.any { it.kind == Insight.Kind.GOOD && it.title == "Nice: you kept 20% of your income" })
    }

    @Test fun spotsRisingCategory() {
        val tips = Insights.of(listOf(ex(3_000_00, "Food"), ex(500_00, "Transport")), listOf(ex(1_000_00, "Food")), 30, 30)
        val r = tips.first { it.kind == Insight.Kind.RISING }
        assertTrue(r.title, r.title.startsWith("Food is up 200%")); assertEquals(2_000_00L, r.saving)
    }

    @Test fun repeatedPaymentsToOnePersonAndFees() {
        val now = List(4) { ex(250_00, who = "Akalnesh Alemu", fee = 2_00) } + ex(1_000_00, "Rent", fee = 50_00)
        val tips = Insights.of(now, emptyList(), 30, 30)
        assertTrue(tips.any { it.kind == Insight.Kind.PERSON && it.title == "4 payments to Akalnesh Alemu" })
        assertTrue(tips.any { it.kind == Insight.Kind.FEES })
    }

    @Test fun projectsMonthEndAndWarnsOverspending() {
        val tips = Insights.of(listOf(ex(1_000_00, "Food"), inc(500_00)), listOf(ex(2_000_00, "Food")), 10, 30)
        assertTrue(tips.any { it.kind == Insight.Kind.PACE && it.title.contains("3,000") })
        assertTrue(tips.any { it.title == "You spent more than you received" })
    }

    @Test fun nothingToSayWithoutSpending() = assertTrue(Insights.of(listOf(inc(100_00)), emptyList(), 30, 30).isEmpty())
}
