package com.loanly.app.domain

import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.Income
import com.loanly.app.data.Loan
import com.loanly.app.data.MessageKind
import com.loanly.app.data.MessageSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class BounceGuardTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 9)
    private var n = 0

    private fun msg(sender: String, body: String, day: LocalDate, kind: MessageKind, amount: Double? = null, loanId: Long? = null, lender: String? = null, hour: Int = 12) =
        DetectedMessage(
            source = MessageSource.SMS, sender = sender, body = body,
            receivedAt = day.atTime(hour, 0).toInstant(zone).toEpochMilli(),
            kind = kind, amount = amount, loanId = loanId, lender = lender, fingerprint = "m${n++}",
        )

    private val smfg = Loan(id = 1, name = "SMFG", lender = "SMFG", principal = 1_000_000.0, annualRate = 20.0, emi = 38_091.0, tenureMonths = 36, startDate = LocalDate.of(2026, 6, 1), dueDay = 5)
    private val kotak = Loan(id = 3, name = "Kotak Prime", lender = "Kotak Bank", principal = 300_000.0, annualRate = 12.0, emi = 11_370.0, tenureMonths = 36, startDate = LocalDate.of(2026, 6, 1), dueDay = 5)

    private fun summary(vararg loans: Loan, incomes: List<Income> = emptyList()) =
        FinanceSummary.build(today, incomes, loans.toList(), emptyList(), loans.flatMap { it.assumedPayments(today) })

    @Test
    fun readsBalancesFromBankMessages() {
        val fed = BounceGuard.readBalance("AX-FEDBNK-S", "Debited Rs 500.00 from a/c X7730 on 08Dec26 via UPI to ZOMATO. Ref 1.Bal Rs 3,734.08. Not you? -Federal Bank")
        assertEquals(BounceGuard.BalanceRead("Federal Bank", "7730", 3734.08), fed)
        val hsbc = BounceGuard.readBalance("JD-HSBCIN-S", "HSBC: Dear Customer, your HSBC A/c 117-302***-821 has been debited with INR 38,091.00- on 08DEC as per your request . Your avl Bal is 0.00 .")
        assertEquals(BounceGuard.BalanceRead("HSBC", "821", 0.0), hsbc)
        val au = BounceGuard.readBalance("AD-AUBANK-S", "Dr INR 18,000.00 - AU A/c X9142 09-NOV-2026 UPI/DR/123456789/NEHA Bal INR 7.54 Fraud? Call")
        assertEquals(BounceGuard.BalanceRead("AU Bank", "9142", 7.54), au)
        // A card's available limit is not money in the bank.
        assertNull(BounceGuard.readBalance("BP-ICICIT-S", "INR 5,165.00 spent using ICICI Bank Card XX1004 on 20-Nov-26 on Cred. Avl Limit: INR 361.37"))
        // "Keep sufficient balance" carries no figure.
        assertNull(BounceGuard.readBalance("VM-FIBETM-S", "EMI of Rs. 12546.0 will be auto-debited from your HSBC Bank account ending with XXXXXXX4821 on 08-12-2026. Keep sufficient balance"))
    }

    @Test
    fun mergesTheSameAccountWrittenTwoWays() {
        val msgs = listOf(
            msg("JM-HSBCIN-S", "INR 900.00 is paid from HSBC account XXXXXX4821 to Zomato. Avl Bal: INR 12,000.00", today.minusDays(5), MessageKind.SPEND, 900.0),
            msg("JD-HSBCIN-S", "your HSBC A/c 117-302***-821 has been debited with INR 38,091.00- on 08DEC as per your request . Your avl Bal is 0.00 .", today.minusDays(1), MessageKind.EMI_PAID, 38_091.0),
        )
        val accounts = BounceGuard.accounts(msgs, zone)
        assertEquals(1, accounts.size)
        assertEquals("4821", accounts[0].tail)
        assertEquals(0.0, accounts[0].balance, 0.01)
    }

    private val history = listOf(
        // SMFG takes its EMI from HSBC by standing instruction…
        msg("VD-HSBCIN-S", "your HSBC A/c 117-302***-821 has been debited with INR 38,091.00- on 05SEP as per your request . Your avl Bal is 0.00 .", LocalDate.of(2026, 9, 5), MessageKind.EMI_PAID, 38_091.0, loanId = 1),
        msg("CP-HSBCIN-S", "your HSBC A/c 117-302***-821 has been debited with INR 38,091.00- on 05DEC as per your request . Your avl Bal is 0.00 .", LocalDate.of(2026, 12, 5), MessageKind.EMI_PAID, 38_091.0, loanId = 1),
        // …and once the user paid it by hand from Federal after a bounce.
        msg("AX-FEDBNK-S", "Debited Rs 38091.00 from a/c X7730 on 27Oct26 11:04 via UPI to SMFG India C. Ref 1.Bal Rs 5412.62. Not you? -Federal Bank", LocalDate.of(2026, 10, 27), MessageKind.EMI_PAID, 38_091.0, loanId = 1),
        msg("AD-FEDBNK-S", "Debited Rs 200.00 from a/c X7730 on 08Dec26 via UPI to TEA. Ref 2.Bal Rs 63,000.00. Not you? -Federal Bank", today.minusDays(1), MessageKind.SPEND, 200.0),
        // Kotak's money moved to a person from HSBC: not an EMI debit.
        msg("AD-HSBCIN-S", "INR 11370.00 is paid from HSBC account XXXXXX4821 to ROHAN VERMA on 04-Oct-26 with ref 1.", LocalDate.of(2026, 10, 4), MessageKind.EMI_PAID, 11_370.0, loanId = 3),
    )

    @Test
    fun learnsWhichAccountPaysEachLoan() {
        val accounts = BounceGuard.accounts(history, zone)
        assertEquals("HSBC", BounceGuard.payingAccount(smfg, history, accounts, today, zone)?.bank)
        assertNull(BounceGuard.payingAccount(kotak, history, accounts, today, zone))
        // The account digits typed on the loan are used when nothing else says.
        assertEquals("Federal Bank", BounceGuard.payingAccount(kotak.copy(accountTail = "7730"), history, accounts, today, zone)?.bank)
    }

    @Test
    fun warnsWhenTheAccountCantCoverTheNextDebits() {
        val salary = Income(source = "Salary", amount = 90_000.0, creditDay = 1)
        val r = BounceGuard.report(summary(smfg, kotak.copy(accountTail = "821"), incomes = listOf(salary)), history, today, zone = zone)
        val hsbc = r.plans.first()
        assertEquals(GuardLevel.SHORT, hsbc.level)
        assertEquals("HSBC ··4821", hsbc.account?.label)
        assertEquals(2, hsbc.debits.size)
        assertEquals(38_091.0 + 11_370.0, hsbc.shortfall, 0.01)
        assertEquals(LocalDate.of(2027, 1, 5), hsbc.firstMiss?.date)
        assertEquals(LocalDate.of(2027, 1, 4), hsbc.moveBy)
        // Pay on the 1st may land first.
        assertEquals(LocalDate.of(2027, 1, 1), hsbc.incoming?.date)
        assertNull(r.urgent(3))
        assertNotNull(BounceGuard.report(summary(smfg), history, LocalDate.of(2027, 1, 3), zone = zone).urgent(3))
    }

    @Test
    fun expectsAnUntrackedLoansUsualDebit() {
        val fibe = msg(
            "VM-FIBETM-S", "your Fibe loan EMI of Rs. 12546.0 will be auto-debited from your HSBC Bank account ending with XXXXXXX4821 on 08-12-2026.",
            LocalDate.of(2026, 12, 5), MessageKind.EMI_DUE, 12_546.0, lender = "Fibe",
        ).copy(dueDate = LocalDate.of(2026, 12, 8))
        val r = BounceGuard.report(summary(smfg), history + fibe, today, zone = zone)
        val hsbc = r.plans.first()
        assertEquals(listOf("SMFG", "Fibe EMI"), hsbc.debits.map { it.title })
        assertEquals(LocalDate.of(2027, 1, 8), hsbc.debits[1].date)
        assertEquals(true, hsbc.debits[1].expected)
        assertEquals(38_091.0 + 12_546.0, hsbc.shortfall, 0.01)
    }

    @Test
    fun aChosenAccountWins() {
        val r = BounceGuard.report(summary(smfg), history, today, chosen = mapOf(1L to "Federal Bank|7730"), zone = zone)
        assertEquals("Federal Bank", r.payFrom[1L]?.bank)
        assertEquals(GuardLevel.COVERED, r.plans.first().level)
    }

    @Test
    fun countsEachBounceOnceAndAddsUpCharges() {
        val msgs = listOf(
            msg("VM-SMICOR-S", "Dear Customer, your EMI of INR 38091 for loan 48213 has been dishonored by your bank and is overdue.", LocalDate.of(2026, 12, 7), MessageKind.EMI_MISSED, 38_091.0, loanId = 1),
            msg("VD-SMICOP-S", "Payment of Rs 38091 against your loan a/c 48213 has bounced. Please pay overdue EMI to avoid further levy of late payment charges", LocalDate.of(2026, 12, 8), MessageKind.EMI_MISSED, 38_091.0, loanId = 1),
            msg("VD-SMICOP-S", "Payment of Rs. 38091 against your Loan a/c. 48213 has BOUNCED.", LocalDate.of(2026, 10, 12), MessageKind.EMI_MISSED, 38_091.0, loanId = 1),
            msg("VD-SMICOP-S", "your SMFG India Credit loan no ending with 48213 is overdue for bounce and penal charges of INR 1000. We would be initiating", LocalDate.of(2026, 10, 13), MessageKind.LOAN_CHARGE, 1_000.0, loanId = 1),
            msg("JX-FIBETM-S", "Auto-payment of your Fibe loan from your account ending XXXXXXXXX4821 is bounced. A charge of Rs. 500 will be added to your repayment amount.", LocalDate.of(2026, 12, 8), MessageKind.EMI_MISSED, 500.0, lender = "Fibe"),
            msg("VM-IDFCFB-S", "overdue charges of Rs.1750.00 for IDFC FIRST Bank Two Wheeler Loan xxxx0998 will be debited on 01-Dec-2026.", LocalDate.of(2026, 11, 30), MessageKind.LOAN_CHARGE, 1_750.0, lender = "IDFC First"),
            msg("VM-IDFCFB-S", "overdue charges of Rs.1750.00 for IDFC FIRST Bank Two Wheeler Loan xxxx0998 will be debited on 01-Dec-2026.", LocalDate.of(2026, 12, 1), MessageKind.LOAN_CHARGE, 1_750.0, lender = "IDFC First"),
            msg("VK-IDFCFB-S", "EMI paid, but Rs.11685.80 charges are overdue on your IDFC FIRST Bank loan a/c. Pay now", LocalDate.of(2026, 11, 25), MessageKind.LOAN_CHARGE, 11_685.8, lender = "IDFC First"),
        )
        val records = BounceGuard.records(msgs, listOf(smfg), today, zone)
        val s = records.first { it.loanId == 1L }
        assertEquals(2, s.count)
        assertEquals(1_000.0, s.charges, 0.01)
        val fibe = records.first { it.name == "Fibe" }
        assertEquals(1, fibe.count)
        assertEquals(500.0, fibe.charges, 0.01)
        assertEquals(1_750.0, records.first { it.name == "IDFC First" }.charges, 0.01)
    }
}
