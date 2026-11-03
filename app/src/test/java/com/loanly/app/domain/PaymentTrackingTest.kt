package com.loanly.app.domain

import com.loanly.app.data.Loan
import com.loanly.app.data.LoanPayment
import com.loanly.app.data.PaymentKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PaymentTrackingTest {
    private val today = LocalDate.of(2026, 10, 27)
    private val loan = Loan(
        id = 1, name = "Car", principal = 600_000.0, annualRate = 9.0,
        emi = LoanMath.emi(600_000.0, 9.0, 60), tenureMonths = 60,
        startDate = LocalDate.of(2025, 1, 5), dueDay = 5,
    )
    private val assumed = loan.assumedPayments(today)

    @Test
    fun assumedTicksMatchTheScheduledBalance() {
        val s = loan.status(today, assumed)
        assertEquals(22, s.emisPaid)
        assertEquals(LoanMath.balanceAfter(loan.principal, loan.annualRate, loan.emi, 22), s.outstanding, 0.01)
        assertTrue(s.overdue.isEmpty())
    }

    @Test
    fun noTicksMeansEveryDueEmiIsOverdue() {
        val s = loan.status(today, emptyList())
        assertEquals(0, s.emisPaid)
        assertEquals((1..22).toList(), s.overdue)
        assertEquals(LocalDate.of(2025, 1, 5), s.nextDueDate)
        // Interest keeps accruing on a loan that isn't being paid.
        assertTrue(s.outstanding > loan.principal)
    }

    @Test
    fun eachTickLowersTheOutstanding() {
        val missedLast = assumed.filter { it.instalment != 22 }
        val missed = loan.status(today, missedLast)
        val paid = loan.status(today, assumed)
        assertEquals(listOf(22), missed.overdue)
        assertEquals(21, missed.emisPaid)
        // Unpaid EMI stays on the balance.
        assertEquals(loan.emi, missed.outstanding - paid.outstanding, 0.01)
        assertEquals(LocalDate.of(2026, 10, 5), missed.nextDueDate)
    }

    @Test
    fun tickingNextEmiEarlyReducesBalance() {
        val early = assumed + LoanPayment(loanId = 1, instalment = 23, paidOn = today)
        val s = loan.status(today, early)
        assertEquals(23, s.emisPaid)
        assertTrue(s.outstanding < loan.status(today, assumed).outstanding)
        assertEquals(LocalDate.of(2026, 12, 5), s.nextDueDate)
    }

    @Test
    fun prepaymentCutsBalanceAndTenure() {
        val base = loan.status(today, assumed)
        val prepaid = loan.status(
            today,
            assumed + LoanPayment(loanId = 1, kind = PaymentKind.PREPAYMENT, paidOn = today, amount = 100_000.0),
        )
        assertEquals(base.outstanding - 100_000.0, prepaid.outstanding, 0.01)
        assertTrue(prepaid.monthsToClose!! < base.monthsToClose!!)
        assertTrue(prepaid.closureDate!!.isBefore(base.closureDate))
    }

    @Test
    fun correctionSetsTheBalance() {
        val base = loan.status(today, assumed)
        val target = 300_000.0
        val fix = LoanPayment(loanId = 1, kind = PaymentKind.CORRECTION, paidOn = today, amount = base.outstanding - target)
        assertEquals(target, loan.status(today, assumed + fix).outstanding, 0.01)
    }

    @Test
    fun prepayingEverythingClosesTheLoan() {
        val base = loan.status(today, assumed)
        val s = loan.status(
            today,
            assumed + LoanPayment(loanId = 1, kind = PaymentKind.PREPAYMENT, paidOn = today, amount = base.outstanding),
        )
        assertTrue(s.isClosed)
        assertEquals(0.0, s.outstanding, 1e-9)
        assertEquals(today, s.closureDate)
        assertTrue(s.overdue.isEmpty())
    }

    @Test
    fun overdueEmisShowInSummaryAndInsights() {
        val summary = FinanceSummary.build(today, emptyList(), listOf(loan), emptyList(), assumed.filter { it.instalment!! < 21 })
        assertEquals(2, summary.overdueEmis)
        val due = summary.upcomingDues(30).first()
        assertEquals(21, due.instalment)
        assertTrue(due.daysAway < 0)
        assertTrue(InsightsEngine.generate(summary).any { it.title.contains("overdue") && it.severity == Severity.CRITICAL })
    }
}
