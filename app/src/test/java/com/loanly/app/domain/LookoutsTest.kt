package com.loanly.app.domain

import com.loanly.app.data.CardBill
import com.loanly.app.data.CreditCard
import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.Expense
import com.loanly.app.data.ExpenseCategory
import com.loanly.app.data.Frequency
import com.loanly.app.data.Loan
import com.loanly.app.data.LoanType
import com.loanly.app.data.MessageKind
import com.loanly.app.data.MessageSource
import com.loanly.app.scan.MessageParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class LookoutsTest {
    private val today = LocalDate.of(2026, 12, 11)
    private val zone = ZoneOffset.UTC
    private var nextId = 1L

    private fun at(on: LocalDate) = on.atTime(10, 0).toInstant(zone).toEpochMilli()

    private fun row(
        kind: MessageKind, on: LocalDate, body: String = "", amount: Double? = null, loanId: Long? = null,
        rate: Double? = null, balance: Double? = null, merchant: String? = null, category: ExpenseCategory? = null,
        sender: String = "VM-HDFCBK", lender: String? = "HDFC",
    ) = DetectedMessage(
        id = nextId++, source = MessageSource.SMS, sender = sender, body = body, receivedAt = at(on), kind = kind,
        amount = amount, lender = lender, loanId = loanId, rate = rate, balance = balance, merchant = merchant,
        category = category, fingerprint = "f$nextId",
    )

    /** Parses [body] the way the inbox scan does. */
    private fun sms(sender: String, body: String, on: LocalDate): DetectedMessage? {
        val p = MessageParser.parse(sender, body, on) ?: return null
        return DetectedMessage(
            id = nextId++, source = MessageSource.SMS, sender = sender, body = body, receivedAt = at(on), kind = p.kind,
            amount = p.amount, lender = p.lender, accountTail = p.accountTail, merchant = p.merchant, category = p.category,
            fingerprint = "f$nextId",
        )
    }

    // --- Tenure creep ---------------------------------------------------------------------------

    private val principal = 5_000_000.0
    private val emi = LoanMath.emi(principal, 8.5, 240)
    private fun homeLoan(rate: Double = 8.5) = Loan(
        id = 1, name = "Home loan", lender = "HDFC", type = LoanType.HOME, principal = principal, annualRate = rate,
        emi = emi, tenureMonths = 240, startDate = LocalDate.of(2022, 1, 1), dueDay = 5,
    )

    @Test
    fun aRateRiseTheBankAnnouncedStretchesTheLoan() {
        val s = homeLoan(rate = 9.5).status(today)
        val msg = row(MessageKind.RATE_CHANGE, LocalDate.of(2025, 4, 2), loanId = 1, rate = 9.5)
        val c = TenureWatch.check(s, listOf(msg), today, zone)!!
        assertEquals(RateEvidence.BANK_MESSAGE, c.evidence)
        assertTrue("months added: ${c.extraMonths}", c.extraMonths!! >= 24)
        assertTrue(c.projectedEnd!!.isAfter(c.plannedEnd))
        assertEquals(s.dueDate(240), c.plannedEnd)
        // The EMI that keeps the old date is higher, and paying it saves interest.
        assertTrue(c.emiForPlannedEnd > emi)
        assertTrue(c.interestSaved!! > 100_000)
        val (subject, body) = TenureWatch.request(c, { "Rs ${it.toLong()}" }, { it.toString() })
        assertTrue(subject.contains("tenure"))
        assertTrue(body.contains("Rs ${c.emiForPlannedEnd.toLong()}"))
    }

    @Test
    fun balancesThatFallTooSlowlyRevealAHigherRate() {
        // Budgee has 8.5%; the bank is really charging 9.75% and only its balances show it.
        val s = homeLoan().status(today)
        fun quote(after: Int, on: LocalDate) = row(MessageKind.LOAN_BALANCE, on, loanId = 1, balance = LoanMath.balanceAfter(principal, 9.75, emi, after))
        val messages = listOf(quote(50, LocalDate.of(2026, 2, 10)), quote(60, LocalDate.of(2026, 12, 8)))
        val trend = TenureWatch.trend(s, messages, zone)!!
        assertEquals(9.75, trend.rate, 0.06)
        val c = TenureWatch.check(s, messages, today, zone)!!
        assertEquals(RateEvidence.BALANCE_TREND, c.evidence)
        assertTrue(c.extraMonths!! > TenureWatch.MIN_EXTRA_MONTHS)
        // The projection starts from the bank's balance, not the app's lower one.
        assertTrue(c.balance > s.outstanding)
    }

    @Test
    fun aLoanOnScheduleIsLeftAlone() {
        val s = homeLoan().status(today)
        assertNull(TenureWatch.check(s, emptyList(), today, zone))
        // Balances that match the rate show no trend.
        fun quote(after: Int, on: LocalDate) = row(MessageKind.LOAN_BALANCE, on, loanId = 1, balance = LoanMath.balanceAfter(principal, 8.5, emi, after))
        assertNull(TenureWatch.check(s, listOf(quote(50, LocalDate.of(2026, 2, 10)), quote(60, LocalDate.of(2026, 12, 8))), today, zone))
    }

    @Test
    fun anEmiThatNoLongerCoversTheInterest() {
        val s = homeLoan(rate = 14.0).status(today)
        val c = TenureWatch.check(s, listOf(row(MessageKind.RATE_CHANGE, LocalDate.of(2025, 4, 2), loanId = 1, rate = 14.0)), today, zone)!!
        assertTrue(c.neverCloses)
        assertTrue(Lookouts.creepNudge(c).title.contains("no longer covers"))
    }

    @Test
    fun solvesTheRateBackFromBalances() {
        val b = LoanMath.balanceAfter(1_000_000.0, 10.0, 15_000.0, 12)
        assertEquals(10.0 / 1200, TenureWatch.solveMonthlyRate(1_000_000.0, b, 15_000.0, 12)!!, 1e-7)
    }

    // --- Fees -----------------------------------------------------------------------------------

    @Test
    fun findsFeesTheBankTook() {
        val late = "Late payment fee of Rs 1,180.00 (incl GST) debited to your HDFC Bank Credit Card XX4821 on 02-12-26."
        val messages = listOfNotNull(
            sms("VM-HDFCBK", late, LocalDate.of(2026, 12, 2)),
            sms("AD-HDFCBK", late, LocalDate.of(2026, 12, 2)),
            sms("AD-ICICIB", "Rs 354.00 debited from A/c XX1234 towards non-maintenance of minimum balance charges.", LocalDate.of(2026, 10, 3)),
            sms("JD-SBICRD", "Annual fee of Rs 499 + GST levied on your SBI Card ending 7730.", LocalDate.of(2026, 6, 1)),
            sms("VM-SBIINB", "Rs 20.00 debited from A/c XX5521 for PMSBY premium.", LocalDate.of(2026, 5, 31)),
            // Not fees: a warning, and a gym's membership.
            sms("VM-HDFCBK", "Pay by 15-Dec to avoid late payment fee of Rs 1,300 on your HDFC Bank Credit Card XX4821.", LocalDate.of(2026, 12, 1)),
            sms("JD-CULTFT", "Rs 2,000 paid towards your membership fee at Cult.", LocalDate.of(2026, 11, 1)),
            // Older than a year.
            sms("VM-HDFCBK", late, LocalDate.of(2025, 11, 2)),
        )
        val r = FeeFinder.report(messages, today, zone)
        assertEquals(
            listOf(FeeType.LATE_PAYMENT, FeeType.MIN_BALANCE, FeeType.ANNUAL_FEE, FeeType.INSURANCE),
            r.fees.map { it.type },
        )
        assertEquals("4821", r.fees.first().tail)
        // The insurance premium isn't a fee.
        assertEquals(1_180.0 + 354.0 + 499.0, r.total, 0.01)
        assertEquals(3, r.askable.size)
        val (subject, body) = FeeFinder.waiverRequest(r.fees.first(), { "Rs ${it.toLong()}" }, { it.toString() })
        assertTrue(subject.contains("late payment fee"))
        assertTrue(body.contains("card ending 4821"))
        assertTrue(body.contains("one-off delay"))
    }

    // --- Yearly bills ---------------------------------------------------------------------------

    private fun premium(on: LocalDate, amount: Double = 14_200.0) = row(
        MessageKind.SPEND, on, body = "Rs ${amount.toLong()} debited towards motor insurance premium", amount = amount,
        merchant = "ICICI Lombard", category = ExpenseCategory.INSURANCE,
    )

    @Test
    fun lastYearsPremiumComesRoundAgain() {
        val bills = AnnualBills.upcoming(listOf(premium(LocalDate.of(2025, 12, 28))), emptyList(), today, zone)
        val b = bills.single()
        assertEquals("ICICI Lombard", b.name)
        assertEquals(LocalDate.of(2026, 12, 28), b.expected)
        assertEquals(17L, b.daysAway(today))
        assertEquals(14_200.0 / (17 / 7.0), b.perWeek(today), 0.5)
        val e = b.toExpense()
        assertEquals(Frequency.YEARLY, e.frequency)
        assertEquals(28, e.dueDay)
        assertEquals(ExpenseCategory.INSURANCE, e.category)
    }

    @Test
    fun yearlyBillsAlreadyCoveredAreSkipped() {
        val last = premium(LocalDate.of(2025, 12, 28))
        // Renewed early this year.
        assertTrue(AnnualBills.upcoming(listOf(last, premium(LocalDate.of(2026, 11, 30), 14_900.0)), emptyList(), today, zone).isEmpty())
        // Tracked as a yearly expense.
        val tracked = Expense(name = "Car insurance", category = ExpenseCategory.INSURANCE, amount = 14_000.0, frequency = Frequency.YEARLY, dueDay = 28, startDate = LocalDate.of(2025, 12, 28))
        assertTrue(AnnualBills.upcoming(listOf(last), listOf(tracked), today, zone).isEmpty())
        // Paid every month: not a yearly bill.
        val monthly = (0L..11L).map { premium(LocalDate.of(2025, 12, 28).plusMonths(it), 2_000.0) }
        assertTrue(AnnualBills.upcoming(monthly, emptyList(), today, zone).isEmpty())
        // Too far ahead.
        assertTrue(AnnualBills.upcoming(listOf(premium(LocalDate.of(2026, 3, 1))), emptyList(), today, zone).isEmpty())
    }

    // --- Loan closure ---------------------------------------------------------------------------

    private fun closedLoan(type: LoanType) = Loan(
        id = 7, name = "Car loan", lender = "Axis", type = type, principal = 600_000.0, annualRate = 9.0,
        emi = LoanMath.emi(600_000.0, 9.0, 36), tenureMonths = 36, startDate = LocalDate.of(2023, 11, 1), dueDay = 5,
    ).status(today)

    @Test
    fun aClosedCarLoanHasItsOwnSteps() {
        val s = closedLoan(LoanType.CAR)
        assertTrue(s.isClosed)
        val p = LoanClosure.plan(s, emptySet(), today, india = true)!!
        assertTrue(p.closed)
        assertEquals(LocalDate.of(2026, 10, 5), p.endsOn)
        val steps = p.items.map { it.step }
        assertTrue(ClosureStep.VEHICLE_RC in steps && ClosureStep.VEHICLE_INSURANCE in steps)
        assertTrue(ClosureStep.PROPERTY_PAPERS !in steps)
        assertEquals(LocalDate.of(2027, 1, 3), p.items.first { it.step == ClosureStep.VEHICLE_RC }.dueOn)
        // Ticked steps drop out of what's left.
        val done = setOf(LoanClosure.key(7, ClosureStep.NOC), LoanClosure.key(7, ClosureStep.MANDATE))
        assertEquals(steps.size - 2, LoanClosure.plan(s, done, today, india = true)!!.left.size)
    }

    @Test
    fun propertyPapersRunLate() {
        val p = LoanClosure.plan(closedLoan(LoanType.HOME), emptySet(), today, india = true)!!
        // Due 30 days after 5 October; 11 December is 37 days late.
        assertEquals(37L, p.papersLate(today))
        assertTrue(p.items.first { it.step == ClosureStep.PROPERTY_PAPERS }.detail.contains("₹5,000"))
        assertTrue(LoanClosure.plan(closedLoan(LoanType.HOME), emptySet(), today, india = false)!!.items.none { "RBI" in it.detail })
        // Long after closing, the checklist steps aside.
        assertNull(LoanClosure.plan(closedLoan(LoanType.HOME), emptySet(), today.plusDays(200), india = true))
    }

    @Test
    fun theChecklistAppearsJustBeforeTheLastEmi() {
        val loan = Loan(
            id = 8, name = "Phone EMI", type = LoanType.CONSUMER, principal = 30_000.0, annualRate = 14.0,
            emi = LoanMath.emi(30_000.0, 14.0, 12), tenureMonths = 12, startDate = LocalDate.of(2026, 3, 1), dueDay = 5,
        )
        val p = LoanClosure.plan(loan.status(today), emptySet(), today, india = true)!!
        assertTrue(!p.closed)
        assertNull(LoanClosure.plan(homeLoan().status(today), emptySet(), today, india = true))
    }

    // --- Statement-date tip ---------------------------------------------------------------------

    @Test
    fun payingBeforeTheStatementLowersReportedUsage() {
        val card = CreditCard(id = 1, issuer = "Axis Bank", name = "Flipkart", last4 = "5521", creditLimit = 100_000.0, statementDay = 15)
        val bill = CardBill(id = 1, cardId = 1, dueDate = LocalDate.of(2026, 12, 20), totalDue = 46_000.0, statementDate = LocalDate.of(2026, 11, 28))
        val o = CardTracker.overview(listOf(card), listOf(bill), emptyList(), emptyList(), today, zone)
        val tip = CardInsights.statementTips(o, today).single()
        assertEquals(LocalDate.of(2026, 12, 15), tip.statement)
        assertEquals(LocalDate.of(2026, 12, 13), tip.payBy)
        assertEquals(17_000.0, tip.pay, 0.01)
        assertEquals(0.46, tip.usageNow, 0.001)
        assertTrue(tip.usageAfter < CardInsights.GOOD_USAGE)
        assertNotNull(CardInsights.nudges(o, null, today).firstOrNull { it.key == "card-statement-1" })
        // Too early, or already under 30%: nothing to do.
        assertTrue(CardInsights.statementTips(o, LocalDate.of(2026, 12, 1)).isEmpty())
        val low = CardTracker.overview(listOf(card), listOf(bill.copy(totalDue = 20_000.0)), emptyList(), emptyList(), today, zone)
        assertTrue(CardInsights.statementTips(low, today).isEmpty())
    }
}
