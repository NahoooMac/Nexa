package com.nexa.finance

import org.junit.Assert.*
import org.junit.Test

class FinanceTest {
    @Test fun allBankAccountsHaveLogoKeys() {
        BankDirectory.all.forEach { bank ->
            assertNotNull(bankLogoKey(bank.name))
            assertEquals(bankLogoKey(bank.name),bankLogoKey("${bank.name} (1234)"))
        }
        assertNull(bankLogoKey("Custom local account"))
    }
    @Test fun all32EthiopianBanksRecognized() {
        assertEquals(32,BankDirectory.banks.size)
        assertEquals(32,BankDirectory.banks.map{it.name}.distinct().size)
        BankDirectory.banks.forEach { bank ->
            assertEquals(bank.name,BankDirectory.find(bank.name)?.name)
            assertEquals(bank.name,SmsParser.parse(bank.name,"Account ***1234 credited ETB 100.00")?.provider)
        }
    }
    @Test fun directoryVariantsAndWallets() {
        assertEquals("Bank of Abyssinia",SmsParser.parse("BOA","Account 1234 credited 20 Birr")?.provider)
        assertEquals("Hibret Bank",SmsParser.parse("United Bank","Paid ETB 20")?.provider)
        assertEquals("Siinqee Bank",SmsParser.parse("Sinqee","Received ETB 20")?.provider)
        assertEquals("M-PESA",SmsParser.parse("MPESA","Sent ETB 20")?.provider)
    }
    @Test fun newCustomBankAndUnknownSender() {
        val body="Account ***4321 debited ETB 75.50"
        assertEquals(Kind.REVIEW,SmsParser.parse("NEWBANK",body)?.kind)
        val alias=mapOf(BankDirectory.normalize("NEWBANK") to "Future Bank")
        assertEquals("Future Bank",SmsParser.parse("NEWBANK",body,alias)?.provider)
        assertEquals(7550L,SmsParser.parse("NEWBANK",body,alias)?.amount)
        assertNull(SmsParser.parse("NEWBANK","OTP 111222. Paid ETB 75.50",alias))
        assertNull(SmsParser.parse("Awash Bank","Happy holidays from Awash!"))
        assertNull(SmsParser.parse("Awash Bank","Your current balance is unavailable")) // no amount: not a transaction
    }
    @Test fun cbeDebitWithFees() {
        val r=SmsParser.parse("CBE","Account ***1234 debited ETB 2,600.00. Fee ETB 1.00 VAT ETB 0.15 Available balance ETB 8,000.00 Ref ABC123")!!
        assertEquals(Kind.EXPENSE,r.kind);assertEquals(260000L,r.amount);assertEquals(100L,r.fee);assertEquals(15L,r.vat)
        assertEquals(800000L,r.balance);assertEquals("1234",r.account);assertEquals("ABC123",r.reference)
    }
    @Test fun telebirrIncoming() {
        val r=SmsParser.parse("127","Wallet 123 received ETB 500.00. Balance ETB 900.00")!!
        assertEquals("telebirr",r.provider);assertEquals(Kind.INCOME,r.kind);assertEquals(50000L,r.amount)
    }
    @Test fun cbeBirrPayment() {
        val r=SmsParser.parse("CBE Birr","Paid 20.50 Birr for airtime. Fee 0.50 Birr.")!!
        assertEquals("CBE Birr",r.provider);assertEquals(2050L,r.amount);assertEquals("Airtime & data",r.category)
    }
    @Test fun loansAndRepayment() {
        assertEquals(Kind.LOAN,SmsParser.parse("telebirr","Loan disbursed ETB 1000")!!.kind)
        assertEquals(Kind.REPAYMENT,SmsParser.parse("telebirr","Loan repayment ETB 200")!!.kind)
    }
    @Test fun otpAndUnrecognized() {
        assertNull(SmsParser.parse("CBE","OTP 123456. Do not share."))
        assertNull(SmsParser.parse("127","Verification code 123456. Payment ETB 100"))
        assertNull(SmsParser.parse("Friend","See you tomorrow"))
        assertNull(SmsParser.parse("CBE","Account balance notification")) // no amount: not a transaction
        assertEquals(Kind.REVIEW,SmsParser.parse("Unknown","Received ETB 123")!!.kind)
    }
    @Test fun transferCandidatesAndAmbiguity() {
        val o=TransferCandidate("a","CBE",Kind.EXPENSE,50000,1000)
        val i=TransferCandidate("b","telebirr",Kind.INCOME,50000,2000)
        assertEquals(listOf("a" to "b"),transferPairs(listOf(o,i)))
        assertTrue(transferPairs(listOf(o,i,i.copy(id="c"))).isEmpty())
    }
    @Test fun transferPrincipalExcludedButFeeRetained() {
        val out=Record(account="CBE",kind="TRANSFER",amount=50000,fee=100,vat=15,transferDirection="OUT")
        val incoming=Record(account="telebirr",kind="TRANSFER",amount=50000,transferDirection="IN")
        val s=summary(listOf(out,incoming))
        assertEquals(0L,s.income);assertEquals(115L,s.spending);assertEquals(-115L,out.delta()+incoming.delta())
    }
    @Test fun latestSmsBalanceAndLaterMovement() {
        val old=Record(account="CBE",kind="INCOME",amount=10000,date=10)
        val checkpoint=old.copy(id="checkpoint",date=20,balance=50000)
        val later=Record(account="CBE",kind="EXPENSE",amount=2000,fee=50,date=30)
        assertEquals(47950L,balance(Account("CBE"),listOf(old,checkpoint,later)))
    }
    @Test fun exportEscapesFormulaAndQuotes() {
        val exported=csv(listOf(Record(account="CBE",kind="EXPENSE",amount=10,note="=formula,\"test\"")))
        assertTrue(exported.contains("'=formula,\"\"test\"\""))
    }
}
