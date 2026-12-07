package com.nexa.finance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Synthetic messages only; wording modelled on common Ethiopian bank SMS styles. */
class SmsRulesTest {
    @Test fun balanceWordingVariants() {
        assertEquals(1_234_56L, balanceOf("Your current balance is ETB 1,234.56. Thank you."))
        assertEquals(500_000L, balanceOf("Acct 1320***00 debited ETB 200.00. Avail. Bal: ETB 5,000.00"))
        assertEquals(987_600L, balanceOf("Your account balance as of 05/12/2026 10:31 AM is ETB 9,876.00"))
        assertEquals(12_000_00L, balanceOf("Bal ETB12,000.00 on 2026-12-05"))
        assertEquals(43_210L, balanceOf("Available Balance: 432.10 Birr"))
        assertEquals(2_500_00L, balanceOf("ቀሪ ሂሳብዎ 2,500.00 ብር ነው"))
        assertNull(balanceOf("Keep a healthy balance with our savings plan!"))
    }

    @Test fun awashStyleDebitKeepsBalance() {
        val p = SmsParser.parse("Awash Bank", "Dear Customer, your account 01320****00 has been debited with ETB 1,000.00 on 05/12/2026. Your current balance is ETB 12,345.67. Awash Bank")!!
        assertEquals(Kind.EXPENSE, p.kind); assertEquals(1_000_00L, p.amount); assertEquals(12_345_67L, p.balance)
        val q = SmsParser.parse("AwashBank", "Acct 01320****00 credited with ETB 3,000.00 by transfer. Avail Bal: ETB 15,345.67")!!
        assertEquals(Kind.INCOME, q.kind); assertEquals(15_345_67L, q.balance)
    }

    @Test fun bankAdvertsAreIgnored() {
        assertNull(SmsParser.parse("CBE", "Congratulations! Win up to ETB 100,000 when you use CBE Birr. Dial *847# today."))
        assertNull(SmsParser.parse("telebirr", "Get 20% cashback on airtime. Download the telebirr SuperApp: https://example.et"))
        assertNull(SmsParser.parse("Dashen Bank", "Dashen Bank: Our branches will be closed on Monday for the holiday."))
        assertNull(SmsParser.parse("Awash Bank", "Apply for a loan with low interest today. Visit any Awash branch."))
    }

    @Test fun unreadableTransactionsStillGoToReview() {
        val p = SmsParser.parse("Awash Bank", "Your a/c ****00 ETB 750.00 was debited and credited to merchant 12345 ref FT2612")!!
        assertEquals(Kind.REVIEW, p.kind)
    }
}
