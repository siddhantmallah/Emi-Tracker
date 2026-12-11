package com.loanly.app.domain

import com.loanly.app.data.Expense
import com.loanly.app.data.ExpenseCategory
import com.loanly.app.data.ExpenseKind
import com.loanly.app.data.Income
import com.loanly.app.data.Loan
import com.loanly.app.data.LoanPayment
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

data class DueItem(
    val title: String,
    val subtitle: String,
    val amount: Double,
    val date: LocalDate,
    val daysAway: Long,
    val isLoan: Boolean,
    val refId: Long,
    /** For a loan EMI: the instalment number, so it can be ticked from the list. */
    val instalment: Int? = null,
    /** For a credit card bill: the card. */
    val cardId: Long? = null,
)

/** Everything the dashboard, insights and reminders need, computed once per data change. */
class FinanceSummary(
    val today: LocalDate,
    val incomes: List<Income>,
    val loans: List<LoanStatus>,
    val expenses: List<ExpenseStatus>,
) {
    val activeLoans: List<LoanStatus> = loans.filter { it.isActive }
    val closedLoans: List<LoanStatus> = loans.filter { it.isClosed }
    val activeExpenses: List<ExpenseStatus> = expenses.filter { it.isActive }

    val monthlyIncome: Double = incomes.sumOf { it.amount }
    val totalEmi: Double = activeLoans.sumOf { it.loan.emi }
    val needs: Double = sumKind(ExpenseKind.NEED)
    val wants: Double = sumKind(ExpenseKind.WANT)
    val savingContributions: Double = sumKind(ExpenseKind.SAVING)
    val totalExpenses: Double = needs + wants + savingContributions
    val totalOutflow: Double = totalEmi + totalExpenses

    /** Money left after EMIs and every planned expense (including SIPs). */
    val freeCash: Double = monthlyIncome - totalOutflow

    /** (Unallocated cash + SIP/investments) / income. */
    val savingsRate: Double = if (monthlyIncome > 0) (freeCash + savingContributions) / monthlyIncome else 0.0

    /** EMI / income, a.k.a. FOIR. */
    val debtToIncome: Double = when {
        monthlyIncome > 0 -> totalEmi / monthlyIncome
        totalEmi > 0 -> 1.0
        else -> 0.0
    }

    val totalOutstanding: Double = activeLoans.sumOf { it.outstanding }
    val totalRemainingInterest: Double = activeLoans.sumOf { it.remainingInterest }
    val weightedRate: Double =
        if (totalOutstanding > 0) activeLoans.sumOf { it.outstanding * it.loan.annualRate } / totalOutstanding else 0.0

    /** Overdue (unticked, past due) EMIs across all loans. */
    val overdueEmis: Int = activeLoans.sumOf { it.overdue.size }

    val hasUnpayableLoan: Boolean = activeLoans.any { it.monthsToClose == null }
    val monthsToDebtFree: Int? =
        if (hasUnpayableLoan) null else activeLoans.maxOfOrNull { it.monthsToClose ?: 0 } ?: 0
    val debtFreeDate: LocalDate? =
        if (hasUnpayableLoan) null else activeLoans.mapNotNull { it.closureDate }.maxOrNull()

    val categoryTotals: List<Pair<ExpenseCategory, Double>> = activeExpenses
        .groupBy { it.expense.category }
        .map { (category, list) -> category to list.sumOf { it.monthly } }
        .sortedByDescending { it.second }

    val isEmpty: Boolean get() = incomes.isEmpty() && loans.isEmpty() && expenses.isEmpty()

    val healthScore: Int = computeHealthScore()

    val healthLabel: String = when {
        monthlyIncome <= 0 -> "Add income"
        healthScore >= 80 -> "Excellent"
        healthScore >= 65 -> "Good"
        healthScore >= 45 -> "Fair"
        else -> "Needs attention"
    }

    fun upcomingDues(withinDays: Long): List<DueItem> {
        val items = mutableListOf<DueItem>()
        activeLoans.forEach { s ->
            val date = s.nextDueDate ?: return@forEach
            val days = ChronoUnit.DAYS.between(today, date)
            if (days <= withinDays) {
                val overdue = if (s.overdue.size > 1) " · ${s.overdue.size} EMIs overdue" else ""
                items += DueItem(
                    title = s.loan.name,
                    subtitle = "EMI · " + s.loan.lender.ifBlank { s.loan.type.label } + overdue,
                    amount = s.loan.emi,
                    date = date,
                    daysAway = days,
                    isLoan = true,
                    refId = s.loan.id,
                    instalment = s.nextInstalment,
                )
            }
        }
        activeExpenses.forEach { s ->
            val date = s.nextDueDate ?: return@forEach
            val days = ChronoUnit.DAYS.between(today, date)
            if (days <= withinDays) {
                items += DueItem(
                    title = s.expense.name,
                    subtitle = s.expense.category.label + if (s.expense.autoDebit) " · Auto-debit" else "",
                    amount = s.expense.amount,
                    date = date,
                    daysAway = days,
                    isLoan = false,
                    refId = s.expense.id,
                )
            }
        }
        return items.sortedWith(compareBy<DueItem> { it.date }.thenByDescending { it.amount })
    }

    private fun sumKind(kind: ExpenseKind) = activeExpenses.filter { it.expense.kind == kind }.sumOf { it.monthly }

    private fun computeHealthScore(): Int {
        if (monthlyIncome <= 0) return 0
        var score = 100.0
        score -= when {
            savingsRate >= 0.2 -> 0.0
            savingsRate >= 0.1 -> 12.0
            savingsRate >= 0.0 -> 25.0
            else -> 40.0
        }
        score -= when {
            debtToIncome <= 0.3 -> 0.0
            debtToIncome <= 0.4 -> 10.0
            debtToIncome <= 0.5 -> 20.0
            else -> 30.0
        }
        if (totalOutstanding > 0) {
            val costly = activeLoans.filter { it.loan.annualRate >= 15 }.sumOf { it.outstanding }
            score -= costly / totalOutstanding * 15
        }
        if (wants / monthlyIncome > 0.3) score -= 10
        if (hasUnpayableLoan) score -= 15
        if (overdueEmis > 0) score -= 10
        return score.coerceIn(0.0, 100.0).roundToInt()
    }

    companion object {
        fun build(
            today: LocalDate,
            incomes: List<Income>,
            loans: List<Loan>,
            expenses: List<Expense>,
            payments: List<LoanPayment>,
        ): FinanceSummary {
            val byLoan = payments.groupBy { it.loanId }
            return FinanceSummary(
                today = today,
                incomes = incomes,
                loans = loans.map { it.status(today, byLoan[it.id].orEmpty()) },
                expenses = expenses.map { it.status(today) },
            )
        }
    }
}
