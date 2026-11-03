package com.loanly.app.domain

import com.loanly.app.data.Expense
import com.loanly.app.data.ExpenseCategory
import com.loanly.app.data.Frequency
import com.loanly.app.data.Loan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LoanMathTest {

    @Test
    fun emiMatchesStandardFormula() {
        // ₹10L at 9% for 20 years ≈ ₹8,997
        assertEquals(8997.26, LoanMath.emi(1_000_000.0, 9.0, 240), 0.5)
        // Zero interest is a straight split.
        assertEquals(1000.0, LoanMath.emi(12_000.0, 0.0, 12), 1e-9)
    }

    @Test
    fun balanceReachesZeroAtEndOfTenure() {
        val emi = LoanMath.emi(500_000.0, 10.0, 60)
        assertEquals(0.0, LoanMath.balanceAfter(500_000.0, 10.0, emi, 60), 1.0)
        assertEquals(500_000.0, LoanMath.balanceAfter(500_000.0, 10.0, emi, 0), 1e-6)
    }

    @Test
    fun simulateWithoutExtrasMatchesTenure() {
        val emi = LoanMath.emi(1_000_000.0, 9.0, 240)
        val payoff = LoanMath.simulate(1_000_000.0, 9.0, emi)
        assertTrue(payoff.closes)
        assertEquals(240, payoff.months)
        assertEquals(emi * 240 - 1_000_000.0, payoff.totalInterest, 50.0)
    }

    @Test
    fun prepaymentsShortenLoanAndCutInterest() {
        val emi = LoanMath.emi(1_000_000.0, 9.0, 240)
        val base = LoanMath.simulate(1_000_000.0, 9.0, emi)
        listOf(
            LoanMath.simulate(1_000_000.0, 9.0, emi, lumpSum = 100_000.0),
            LoanMath.simulate(1_000_000.0, 9.0, emi, extraMonthly = 1_000.0),
            LoanMath.simulate(1_000_000.0, 9.0, emi, annualStepUpPct = 5.0),
            LoanMath.simulate(1_000_000.0, 9.0, emi, extraEmiEveryYear = true),
        ).forEach {
            assertTrue(it.months < base.months)
            assertTrue(it.totalInterest < base.totalInterest)
        }
    }

    @Test
    fun emiBelowInterestNeverCloses() {
        val payoff = LoanMath.simulate(1_000_000.0, 12.0, 5_000.0) // interest alone is 10,000/month
        assertTrue(!payoff.closes)
    }

    @Test
    fun dueDatesClampToShortMonths() {
        val first = Schedule.firstDueDate(LocalDate.of(2026, 1, 15), 31)
        assertEquals(LocalDate.of(2026, 1, 31), first)
        assertEquals(LocalDate.of(2026, 2, 28), Schedule.dueDateAt(first, 31, 1))
        assertEquals(LocalDate.of(2026, 3, 31), Schedule.dueDateAt(first, 31, 2))
        // Due day already passed in the start month → next month.
        assertEquals(LocalDate.of(2026, 2, 5), Schedule.firstDueDate(LocalDate.of(2026, 1, 20), 5))
    }

    @Test
    fun countsOnlyDuesStrictlyBeforeToday() {
        val first = LocalDate.of(2026, 1, 10)
        assertEquals(0, Schedule.countDuesBefore(first, 10, 1, LocalDate.of(2026, 1, 10)))
        assertEquals(1, Schedule.countDuesBefore(first, 10, 1, LocalDate.of(2026, 1, 11)))
        assertEquals(10, Schedule.countDuesBefore(first, 10, 1, LocalDate.of(2026, 10, 27)))
        assertEquals(6, Schedule.countDuesBefore(first, 10, 1, LocalDate.of(2030, 1, 1), limit = 6))
        assertEquals(4, Schedule.countDuesBefore(first, 10, 3, LocalDate.of(2026, 12, 1)))
    }

    @Test
    fun loanStatusTracksRemainingTenure() {
        val loan = Loan(
            name = "Car", principal = 600_000.0, annualRate = 9.0,
            emi = LoanMath.emi(600_000.0, 9.0, 60), tenureMonths = 60,
            startDate = LocalDate.of(2025, 1, 5), dueDay = 5,
        )
        val s = loan.status(LocalDate.of(2026, 10, 27))
        assertEquals(22, s.emisPaid)
        assertEquals(38, s.remainingTenure)
        assertEquals(38, s.monthsToClose)
        assertEquals(LocalDate.of(2026, 11, 5), s.nextDueDate)
        assertEquals(LocalDate.of(2029, 12, 5), s.closureDate)
    }

    @Test
    fun finishedLoanIsClosed() {
        val loan = Loan(
            name = "Phone", principal = 60_000.0, annualRate = 15.0,
            emi = LoanMath.emi(60_000.0, 15.0, 12), tenureMonths = 12,
            startDate = LocalDate.of(2024, 1, 1), dueDay = 1,
        )
        val s = loan.status(LocalDate.of(2026, 10, 27))
        assertTrue(s.isClosed)
        assertEquals(0.0, s.outstanding, 1e-9)
    }

    @Test
    fun expenseWithTenureEnds() {
        val gym = Expense(
            name = "Gym", category = ExpenseCategory.PERSONAL_CARE, amount = 2_000.0,
            dueDay = 5, startDate = LocalDate.of(2026, 1, 5), tenureMonths = 12,
        )
        val active = gym.status(LocalDate.of(2026, 10, 27))
        assertEquals(LocalDate.of(2026, 11, 5), active.nextDueDate)
        assertEquals(3, active.remainingMonths)
        assertTrue(!gym.status(LocalDate.of(2027, 2, 1)).isActive)

        val insurance = gym.copy(amount = 24_000.0, frequency = Frequency.YEARLY, tenureMonths = null)
        assertEquals(2_000.0, insurance.status(LocalDate.of(2026, 10, 27)).monthly, 1e-9)
    }

    @Test
    fun avalancheBeatsBaselineAndRollsOverFreedEmis() {
        val today = LocalDate.of(2026, 10, 27)
        val loans = listOf(
            Loan(name = "Home", principal = 3_000_000.0, annualRate = 8.5, emi = LoanMath.emi(3_000_000.0, 8.5, 240),
                tenureMonths = 240, startDate = today.minusMonths(1), dueDay = 5),
            Loan(name = "Card", principal = 100_000.0, annualRate = 36.0, emi = LoanMath.emi(100_000.0, 36.0, 12),
                tenureMonths = 12, startDate = today.minusMonths(1), dueDay = 10),
        ).map { it.status(today) }

        val baseline = PayoffPlanner.baseline(loans, today)
        val rolloverOnly = PayoffPlanner.plan(loans, 0.0, Strategy.AVALANCHE, today)
        val avalanche = PayoffPlanner.plan(loans, 10_000.0, Strategy.AVALANCHE, today)
        val snowball = PayoffPlanner.plan(loans, 10_000.0, Strategy.SNOWBALL, today)

        assertTrue(baseline.closes && avalanche.closes && snowball.closes)
        assertTrue(rolloverOnly.months < baseline.months)
        assertTrue(avalanche.months < rolloverOnly.months)
        assertTrue(avalanche.totalInterest <= snowball.totalInterest + 1)
        assertEquals("Card", avalanche.events.first().name)
    }
}
