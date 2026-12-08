package com.nexa.finance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

/** Wording follows real Ethiopian bank SMS formats (the user's own samples, used as fixtures). */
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

    private val boa = "Dear Nahom, your account 1*****79 was credited with ETB 3,000.00 from Telebirr by Reference DKS1RJLJ5P. " +
        "Available Balance: ETB 3,177.23. Receipt: https://cs.bankofabyssinia.com/slip/?trx=FT263321M8WN10104 Feedback: https://example.et " +
        "Link your Fayda: https://example.et For help, call 8397 (24/7 Toll-Free). Bank of Abyssinia."
    private val awash = "Dear Customer , You have transferred to other bank ETB  1,000  To 136532979 (NAHOM MEKONNEN DEBEBE) In Bank of Abyssinia " +
        "with charge of 6.50 VAT: 0.98  EDRRF 0.33 ETB. Your available Balance is  ETB 17,379.00. Receipt Link: " +
        "https://awashpay.awashbank.com:8225/-2KL7JN9AX4-6QSD7B. Contact Center  8980. Help us do better – Please take our mini survey: https://shorturl.at/WISQB"
    private val telebirr = "Dear Nahom You have transferred ETB 250.00 to Akalnesh Alemu (2519****8436) on 04/12/2026 14:41:07. " +
        "Your transaction number is DL464241GO. The service fee is  ETB 1.74 and  15% VAT on the service fee is ETB 0.26. " +
        "Your current E-Money Account  balance is ETB 468.16. To download your payment information please click this link: " +
        "https://transactioninfo.ethiotelecom.et/receipt/DL464241GO. Thank you for using telebirr Ethio telecom"

    @Test fun bankOfAbyssiniaCredit() {
        val p = SmsParser.parse("BOA", boa)
        assertNotNull(p); p!!
        assertEquals(Kind.INCOME, p.kind); assertEquals(3_000_00L, p.amount); assertEquals(3_177_23L, p.balance)
        assertEquals("DKS1RJLJ5P", p.reference); assertEquals("Telebirr", p.counterparty)
    }

    @Test fun awashTransferToOtherBank() {
        val p = SmsParser.parse("Awash Bank", awash)
        assertNotNull(p); p!!
        assertEquals(Kind.EXPENSE, p.kind); assertEquals(1_000_00L, p.amount)
        assertEquals(6_83L, p.fee); assertEquals(98L, p.vat); assertEquals(17_379_00L, p.balance)
        assertEquals("Nahom Mekonnen Debebe · Bank of Abyssinia", p.counterparty)
    }

    @Test fun telebirrTransfer() {
        val p = SmsParser.parse("127", telebirr)
        assertNotNull(p); p!!
        assertEquals(Kind.EXPENSE, p.kind); assertEquals(250_00L, p.amount)
        assertEquals(1_74L, p.fee); assertEquals(26L, p.vat); assertEquals(468_16L, p.balance)
        assertEquals("DL464241GO", p.reference); assertEquals("Akalnesh Alemu", p.counterparty)
    }

    @Test fun debitedWithMeansCashWithdrawal() {
        val p = SmsParser.parse("CBE", "Dear Nahom your Account 1*****5531 was debited with ETB 2,000.00. Your Current Balance is ETB 4,350.00. Thank you for Banking with CBE!")!!
        assertEquals(Kind.EXPENSE, p.kind); assertEquals(2_000_00L, p.amount); assertEquals("Cash withdrawal", p.category)
        val q = SmsParser.parse("BOA", "Dear Nahom, your account 1*****79 has been debited with ETB 500.00. Available Balance: ETB 2,677.23. Bank of Abyssinia.")!!
        assertEquals("Cash withdrawal", q.category)
    }

    @Test fun debitWithReceiverStaysAPayment() {
        val p = SmsParser.parse("CBE", "Dear Nahom your Account 1*****5531 has been debited with ETB 500.00 transferred to Abebe Kebede on 08-Dec-2026. Your Current Balance is ETB 1,200.00")!!
        assertEquals("People", p.category)
        val q = SmsParser.parse("CBE", "Dear Nahom your Account 1*****5531 has been debited with ETB 300.00 for payment to Ethio telecom. Your Current Balance is ETB 900.00")!!
        assertEquals("People", q.category)
    }
}
