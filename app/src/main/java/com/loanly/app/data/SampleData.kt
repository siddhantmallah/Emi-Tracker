package com.loanly.app.data

import com.loanly.app.domain.LoanMath
import java.time.LocalDate
import kotlin.math.roundToLong

/** A realistic household used by "Explore with sample data". Dates are relative to today. */
object SampleData {
    data class SampleSet(val incomes: List<Income>, val loans: List<Loan>, val expenses: List<Expense>)

    fun build(today: LocalDate): SampleSet {
        fun monthsAgo(months: Long, day: Int) = today.minusMonths(months).withDayOfMonth(day)

        fun loan(name: String, lender: String, type: LoanType, principal: Double, rate: Double, months: Int, start: LocalDate) =
            Loan(
                name = name,
                lender = lender,
                type = type,
                principal = principal,
                annualRate = rate,
                emi = LoanMath.emi(principal, rate, months).roundToLong().toDouble(),
                tenureMonths = months,
                startDate = start,
                dueDay = start.dayOfMonth,
            )

        fun expense(
            name: String,
            category: ExpenseCategory,
            amount: Double,
            dueDay: Int,
            frequency: Frequency = Frequency.MONTHLY,
            start: LocalDate = monthsAgo(18, dueDay),
            tenure: Int? = null,
            autoDebit: Boolean = false,
        ) = Expense(
            name = name,
            category = category,
            amount = amount,
            frequency = frequency,
            dueDay = dueDay,
            startDate = start,
            tenureMonths = tenure,
            autoDebit = autoDebit,
        )

        val incomes = listOf(
            Income(source = "Salary", type = IncomeType.SALARY, amount = 145_000.0, creditDay = 1),
            Income(source = "Freelance projects", type = IncomeType.FREELANCE, amount = 15_000.0, creditDay = 10),
        )

        val loans = listOf(
            loan("Home loan", "National Housing Bank", LoanType.HOME, 4_500_000.0, 8.6, 240, monthsAgo(42, 5)),
            loan("Car loan", "Auto Finance Co.", LoanType.CAR, 800_000.0, 9.2, 60, monthsAgo(22, 10)),
            loan("Personal loan", "QuickCredit", LoanType.PERSONAL, 300_000.0, 14.5, 36, monthsAgo(16, 15)),
            loan("Phone on card EMI", "Credit card", LoanType.CREDIT_CARD, 90_000.0, 16.0, 12, monthsAgo(7, 20)),
        )

        val expenses = listOf(
            expense("Groceries", ExpenseCategory.GROCERIES, 12_000.0, 3),
            expense("Electricity & water", ExpenseCategory.UTILITIES, 4_500.0, 12, autoDebit = true),
            expense("Mobile & broadband", ExpenseCategory.MOBILE_INTERNET, 1_800.0, 8, autoDebit = true),
            expense("OTT & music apps", ExpenseCategory.SUBSCRIPTIONS, 1_500.0, 15, autoDebit = true),
            expense("Food delivery & dining", ExpenseCategory.DINING, 7_000.0, 28),
            expense("Shopping", ExpenseCategory.SHOPPING, 5_000.0, 25),
            expense("Weekend outings", ExpenseCategory.ENTERTAINMENT, 3_000.0, 22),
            expense("Fuel", ExpenseCategory.TRANSPORT, 5_000.0, 1),
            expense("House help", ExpenseCategory.HOUSEHOLD, 4_000.0, 1),
            expense("Mutual fund SIP", ExpenseCategory.INVESTMENT, 10_000.0, 7, autoDebit = true),
            expense("School fees", ExpenseCategory.EDUCATION, 30_000.0, 10, Frequency.QUARTERLY, monthsAgo(6, 10)),
            expense("Term + health insurance", ExpenseCategory.INSURANCE, 30_000.0, 18, Frequency.YEARLY, monthsAgo(5, 18)),
            expense("Gym membership", ExpenseCategory.PERSONAL_CARE, 2_000.0, 5, start = monthsAgo(10, 5), tenure = 12),
        )

        return SampleSet(incomes, loans, expenses)
    }
}
