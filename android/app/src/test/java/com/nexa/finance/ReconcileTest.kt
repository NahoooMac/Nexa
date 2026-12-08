package com.nexa.finance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReconcileTest {
    private val t0 = 1_765_000_000_000L
    private fun sms(id: String, account: String, kind: String, amount: Long, at: Long, balance: Long? = null, ref: String? = null, who: String? = null) =
        Record(id, account, kind, amount, balance = balance, date = at, source = "SMS", reference = ref, counterparty = who)

    @Test fun oneBankStaysOneAccount() {
        assertEquals("Bank of Abyssinia", Reconcile.resolveAccount("Bank of Abyssinia", "", listOf("Bank of Abyssinia")))
        assertEquals("Bank of Abyssinia", Reconcile.resolveAccount("Bank of Abyssinia", "1234", listOf("Bank of Abyssinia")))
        assertEquals("CBE (1234)", Reconcile.resolveAccount("CBE", "", listOf("CBE (1234)")))
        assertEquals("CBE (1234)", Reconcile.resolveAccount("CBE", "**34", listOf("CBE (1234)")))
        // A genuinely different account number gets its own card
        assertEquals("CBE (9876)", Reconcile.resolveAccount("CBE", "9876", listOf("CBE (1234)")))
        assertEquals("telebirr", Reconcile.resolveAccount("telebirr", "", emptyList()))
    }

    @Test fun splitAccountsAreMerged() {
        val plan = Reconcile.mergePlan(listOf("Bank of Abyssinia", "Bank of Abyssinia (**79)", "Bank of Abyssinia (1279)", "telebirr", "CBE (1234)", "CBE (9876)"))
        assertEquals("Bank of Abyssinia (1279)", plan["Bank of Abyssinia"])
        assertEquals("Bank of Abyssinia (1279)", plan["Bank of Abyssinia (**79)"])
        assertFalse("telebirr" in plan); assertFalse("CBE (1234)" in plan); assertFalse("CBE (9876)" in plan)
    }

    @Test fun otherPersonsAccountNumberIsNotYours() {
        val p = SmsParser.parse("CBE", "Dear Nahom your Account 1*****5531 has been debited with ETB 500.00 transferred to account 1000987654321 of Abebe. Your Current Balance is ETB 1,200.00")!!
        assertEquals("5531", p.account)
        val q = SmsParser.parse("CBE", "Your account has been debited with ETB 500.00 to account 1000987654321 of Abebe. Your current balance is ETB 1,200.00")!!
        assertEquals("", q.account)
    }

    @Test fun sameSmsSavedTwiceIsDropped() {
        // Live receiver uses the network time, inbox import the phone's time: a few seconds apart.
        val a = sms("a", "Awash Bank", "EXPENSE", 1_000_00, t0, balance = 17_379_00)
        val b = sms("b", "Awash Bank", "EXPENSE", 1_000_00, t0 + 4_000, balance = 17_379_00)
        assertTrue(Reconcile.isDuplicate(a, b))
        assertEquals(setOf("b"), Reconcile.duplicates(listOf(a, b)))
    }

    @Test fun twoRealPaymentsOfTheSameAmountAreKept() {
        val a = sms("a", "telebirr", "EXPENSE", 250_00, t0, balance = 718_16, ref = "DL1")
        val b = sms("b", "telebirr", "EXPENSE", 250_00, t0 + 60_000, balance = 468_16, ref = "DL2")
        assertFalse(Reconcile.isDuplicate(a, b))
        // No balance and no reference: only treated as a copy when seconds apart
        val c = sms("c", "CBE", "EXPENSE", 100_00, t0); val d = sms("d", "CBE", "EXPENSE", 100_00, t0 + 10 * 60_000)
        assertFalse(Reconcile.isDuplicate(c, d))
        assertTrue(Reconcile.duplicates(listOf(a, b, c, d)).isEmpty())
    }

    @Test fun sameMovementFromWalletAndBankIsCountedOnce() {
        val bank = sms("bank", "Dashen Bank", "EXPENSE", 500_00, t0, balance = 9_500_00)
        val wallet = sms("wallet", "Amole", "EXPENSE", 500_00, t0 + 30_000, balance = 9_500_00)
        assertEquals(setOf("wallet"), Reconcile.duplicates(listOf(bank, wallet)))
    }

    @Test fun moneyBetweenYourOwnAccountsIsATransfer() {
        // telebirr -> Bank of Abyssinia (BoA says "from Telebirr")
        val out = sms("out", "telebirr", "EXPENSE", 3_000_00, t0, balance = 468_16)
        val inc = sms("in", "Bank of Abyssinia", "INCOME", 3_000_00, t0 + 40_000, balance = 3_177_23, who = "Telebirr")
        assertEquals(listOf("out" to "in"), Reconcile.ownTransfers(listOf(out, inc)))
        // Awash -> Bank of Abyssinia (Awash says "In Bank of Abyssinia")
        val aw = sms("aw", "Awash Bank", "EXPENSE", 1_000_00, t0, who = "Nahom Mekonnen Debebe · Bank of Abyssinia")
        val boa = sms("boa", "Bank of Abyssinia", "INCOME", 1_000_00, t0 + 5 * 60_000)
        assertEquals(listOf("aw" to "boa"), Reconcile.ownTransfers(listOf(aw, boa)))
    }

    @Test fun paymentsToOtherPeopleAreNotTransfers() {
        val out = sms("out", "telebirr", "EXPENSE", 250_00, t0, who = "Akalnesh Alemu")
        val inc = sms("in", "CBE (1234)", "INCOME", 250_00, t0 + 60_000, who = "Abebe Kebede")
        assertTrue(Reconcile.ownTransfers(listOf(out, inc)).isEmpty())
    }

    @Test fun pairedTransferNoLongerCountsAsIncomeOrSpending() {
        val rows = listOf(
            Record("o", "telebirr", "TRANSFER", 3_000_00, fee = 0, date = t0, transferDirection = "OUT", pairedId = "i"),
            Record("i", "Bank of Abyssinia", "TRANSFER", 3_000_00, date = t0, transferDirection = "IN", pairedId = "o"),
            Record("e", "telebirr", "EXPENSE", 250_00, fee = 1_74, vat = 26, date = t0))
        val s = summary(rows)
        assertEquals(0L, s.income); assertEquals(252_00L, s.spending)
    }
}
