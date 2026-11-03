package com.loanly.app.domain

import com.loanly.app.data.ExpenseCategory
import com.loanly.app.data.ExpenseKind
import com.loanly.app.util.Fmt

enum class Severity { CRITICAL, WARNING, OPPORTUNITY, GOOD }

data class Insight(
    val title: String,
    val message: String,
    val severity: Severity,
    val monthsSaved: Int? = null,
    val interestSaved: Double? = null,
    val monthlyImpact: Double? = null,
)

data class SavingOpportunity(
    val category: ExpenseCategory,
    val current: Double,
    val cutPct: Int,
    val tip: String,
) {
    val monthlySaving: Double get() = current * cutPct / 100
}

/** Rule-based advisor: turns a [FinanceSummary] into ranked, quantified suggestions. */
object InsightsEngine {

    fun generate(s: FinanceSummary): List<Insight> {
        val out = mutableListOf<Insight>()
        val income = s.monthlyIncome
        val active = s.activeLoans

        if (income <= 0) {
            out += Insight(
                "Add your monthly income",
                "EMI Track needs your income to work out your savings rate, EMI burden and how fast you can close your loans.",
                Severity.WARNING,
            )
        } else {
            cashFlowInsights(s, out)
        }

        // EMIs past their due date that nobody ticked.
        active.filter { it.overdue.isNotEmpty() }.forEach { l ->
            val n = l.overdue.size
            out += Insight(
                "${l.loan.name}: ${Fmt.plural(n, "EMI")} overdue",
                "${Fmt.money(l.loan.emi * n)} is unpaid since ${Fmt.date(l.dueDate(l.overdue.first()))}. Missed EMIs add " +
                    "penal interest and hurt your credit score. Pay it, or tick it on the loan page if it was already paid.",
                Severity.CRITICAL,
            )
        }

        // Loans whose EMI never touches the principal.
        active.filter { it.monthsToClose == null }.forEach { l ->
            out += Insight(
                "${l.loan.name}: EMI doesn't cover interest",
                "At ${Fmt.rate(l.loan.annualRate)} the monthly interest is ${Fmt.money(l.monthlyInterestNow)}, more than the " +
                    "${Fmt.money(l.loan.emi)} EMI. The balance will keep growing. Raise the EMI or prepay now.",
                Severity.CRITICAL,
            )
        }

        val closable = active.filter { it.monthsToClose != null }
        val costliest = closable.maxByOrNull { it.loan.annualRate }

        // Expensive debt.
        closable.filter { it.loan.annualRate >= 16 }.forEach { l ->
            val refinanced = LoanMath.simulate(l.outstanding, 12.0, l.loan.emi)
            val saving = l.remainingInterest - refinanced.totalInterest
            val refinanceHint = if (saving > 1_000) {
                " Moving it to a ~12% loan (balance transfer or top-up on a cheaper loan) would save about ${Fmt.compact(saving)}."
            } else ""
            out += Insight(
                "${l.loan.name} costs ${Fmt.rate(l.loan.annualRate)} a year",
                "Every rupee prepaid here is a guaranteed ${Fmt.rate(l.loan.annualRate)} return, better than most investments.$refinanceHint",
                if (l.loan.annualRate >= 24) Severity.CRITICAL else Severity.WARNING,
                interestSaved = saving.takeIf { it > 1_000 },
            )
        }

        if (closable.isNotEmpty() && !s.hasUnpayableLoan) {
            val baseline = PayoffPlanner.baseline(active, s.today)

            // Spare cash → prepayments.
            if (s.freeCash > 1_000) {
                val extra = s.freeCash * 0.5
                val plan = PayoffPlanner.plan(active, extra, Strategy.AVALANCHE, s.today)
                val months = baseline.months - plan.months
                if (months > 0 && plan.debtFreeDate != null) {
                    out += Insight(
                        "Put half your spare cash to work",
                        "You have ${Fmt.money(s.freeCash)} unallocated each month. Prepaying ${Fmt.money(extra)}/month " +
                            "(highest rate first) makes you debt-free by ${Fmt.monthYear(plan.debtFreeDate)}.",
                        Severity.OPPORTUNITY,
                        monthsSaved = months,
                        interestSaved = baseline.totalInterest - plan.totalInterest,
                    )
                }
            }

            // Lifestyle trim → prepayments.
            if (s.wants > 0 && costliest != null) {
                val trim = s.wants * 0.2
                val plan = PayoffPlanner.plan(active, trim, Strategy.AVALANCHE, s.today)
                val months = baseline.months - plan.months
                val interest = baseline.totalInterest - plan.totalInterest
                if (interest > 500) {
                    out += Insight(
                        "Trim lifestyle spends by 20%",
                        "Redirecting ${Fmt.money(trim)}/month from wants into ${costliest.loan.name} " +
                            "closes your loans sooner and cuts the interest you pay.",
                        Severity.OPPORTUNITY,
                        monthsSaved = months.takeIf { it > 0 },
                        interestSaved = interest,
                        monthlyImpact = trim,
                    )
                }
            }

            // Rolling over EMIs that end soon.
            val next = closable.filter { (it.monthsToClose ?: 0) > 6 }.maxByOrNull { it.loan.annualRate }
            closable.filter { (it.monthsToClose ?: 0) in 1..6 }.forEach { l ->
                val target = next?.let { " Roll it into ${it.loan.name} instead of spending it (debt snowball)." } ?: ""
                out += Insight(
                    "${l.loan.name} closes in ${Fmt.duration(l.monthsToClose ?: 0)}",
                    "That frees ${Fmt.money(l.loan.emi)} every month.$target",
                    Severity.OPPORTUNITY,
                    monthlyImpact = l.loan.emi,
                )
            }

            // Levers on the biggest long-running loan.
            closable.filter { (it.monthsToClose ?: 0) > 36 }.maxByOrNull { it.outstanding }?.let { l ->
                val base = LoanMath.simulate(l.outstanding, l.loan.annualRate, l.loan.emi)
                val stepUp = LoanMath.simulate(l.outstanding, l.loan.annualRate, l.loan.emi, annualStepUpPct = 5.0)
                out += Insight(
                    "Step up your ${l.loan.name} EMI by 5% a year",
                    "As your income grows, raising the EMI by 5% each year closes it much earlier.",
                    Severity.OPPORTUNITY,
                    monthsSaved = base.months - stepUp.months,
                    interestSaved = base.totalInterest - stepUp.totalInterest,
                )
                val extraEmi = LoanMath.simulate(l.outstanding, l.loan.annualRate, l.loan.emi, extraEmiEveryYear = true)
                out += Insight(
                    "Pay one extra EMI a year on ${l.loan.name}",
                    "Just one additional EMI of ${Fmt.money(l.loan.emi)} each year (a bonus works well) shortens the loan noticeably.",
                    Severity.OPPORTUNITY,
                    monthsSaved = base.months - extraEmi.months,
                    interestSaved = base.totalInterest - extraEmi.totalInterest,
                )
                if (l.loan.annualRate >= 8 && l.outstanding >= 500_000) {
                    val lower = LoanMath.simulate(l.outstanding, l.loan.annualRate - 0.5, l.loan.emi)
                    out += Insight(
                        "Negotiate 0.5% off ${l.loan.name}",
                        "Ask your lender for a rate reset or move to a cheaper lender. Keeping the same EMI at " +
                            "${Fmt.rate(l.loan.annualRate - 0.5)} shortens the loan and saves interest.",
                        Severity.OPPORTUNITY,
                        monthsSaved = base.months - lower.months,
                        interestSaved = base.totalInterest - lower.totalInterest,
                    )
                }
            }
        }

        // Expenses ending soon.
        s.activeExpenses.filter { (it.remainingMonths ?: Int.MAX_VALUE) in 1..3 }.forEach { e ->
            out += Insight(
                "${e.expense.name} ends in ${Fmt.duration(e.remainingMonths ?: 0)}",
                "Don't let ${Fmt.money(e.monthly)}/month quietly get absorbed. Redirect it to savings or a loan prepayment.",
                Severity.OPPORTUNITY,
                monthlyImpact = e.monthly,
            )
        }

        // Protection.
        if (s.totalOutstanding > 0 && s.activeExpenses.none { it.expense.category == ExpenseCategory.INSURANCE }) {
            out += Insight(
                "Protect your family from your debt",
                "You owe ${Fmt.compact(s.totalOutstanding)}. A term insurance cover of at least this amount ensures the loans don't fall on your family.",
                Severity.WARNING,
            )
        }
        if (income > 0) {
            val target = (s.needs + s.totalEmi) * 6
            out += Insight(
                "Emergency fund target: ${Fmt.compact(target)}",
                "Keep 6 months of essentials and EMIs in a liquid fund before aggressive prepayments, so a job loss never forces new debt.",
                Severity.OPPORTUNITY,
            )
        }

        if (out.none { it.severity != Severity.GOOD } && active.isEmpty() && income > 0) {
            out += Insight(
                "You're debt-free",
                "Point your spare ${Fmt.money(s.freeCash)} a month at investments and your emergency fund.",
                Severity.GOOD,
            )
        }

        return out.sortedBy { it.severity.ordinal }
    }

    private fun cashFlowInsights(s: FinanceSummary, out: MutableList<Insight>) {
        val income = s.monthlyIncome

        if (s.freeCash < 0) {
            out += Insight(
                "You're overspending by ${Fmt.money(-s.freeCash)} a month",
                "EMIs and expenses are more than your income. Cut lifestyle spends (${Fmt.money(s.wants)}/month) first " +
                    "and avoid any new credit until this turns positive.",
                Severity.CRITICAL,
            )
        }

        val sr = s.savingsRate
        if (sr >= 0.2) {
            out += Insight(
                "Healthy savings rate: ${Fmt.pct(sr)}",
                "You keep at least 20% of your income, the benchmark for building long-term wealth.",
                Severity.GOOD,
            )
        } else if (sr >= 0) {
            val gap = income * 0.2 - (s.freeCash + s.savingContributions)
            out += Insight(
                "Savings rate is only ${Fmt.pct(sr)}",
                "Aim for 20%. You need to free up ${Fmt.money(gap)} more each month to get there.",
                Severity.WARNING,
                monthlyImpact = gap,
            )
        }

        val dti = s.debtToIncome
        when {
            dti > 0.5 -> out += Insight(
                "EMIs take ${Fmt.pct(dti)} of your income",
                "Above 50% is debt-trap territory. Lenders usually cap EMIs at 40–50% of income (FOIR). " +
                    "Prepay your costliest loan and avoid new borrowing.",
                Severity.CRITICAL,
            )
            dti > 0.4 -> {
                val smallest = s.activeLoans.filter { it.monthsToClose != null }.minByOrNull { it.outstanding }
                val hint = smallest?.let {
                    " Clearing ${it.loan.name} (${Fmt.compact(it.outstanding)} left) frees ${Fmt.money(it.loan.emi)} a month."
                } ?: ""
                out += Insight(
                    "EMI burden is high (${Fmt.pct(dti)})",
                    "Try to bring it under 40% of income.$hint",
                    Severity.WARNING,
                )
            }
            dti > 0.3 -> out += Insight(
                "EMI burden is moderate (${Fmt.pct(dti)})",
                "Under 30% is ideal. It keeps you eligible for credit when you really need it.",
                Severity.OPPORTUNITY,
            )
            dti > 0 -> out += Insight(
                "EMI burden is comfortable (${Fmt.pct(dti)})",
                "Your EMIs are well within safe limits.",
                Severity.GOOD,
            )
        }

        val needsPct = (s.needs + s.totalEmi) / income
        if (needsPct > 0.5) {
            out += Insight(
                "Fixed costs are ${Fmt.pct(needsPct)} of income",
                "Essentials plus EMIs should stay near 50%. At this level there's little cushion for emergencies.",
                Severity.WARNING,
            )
        }
        val wantsPct = s.wants / income
        if (wantsPct > 0.3) {
            val excess = s.wants - income * 0.3
            out += Insight(
                "Lifestyle spends are ${Fmt.pct(wantsPct)} of income",
                "Keep wants under 30%. Trimming ${Fmt.money(excess)} a month gets you there.",
                Severity.WARNING,
                monthlyImpact = excess,
            )
        }

        val subs = s.categoryTotals.firstOrNull { it.first == ExpenseCategory.SUBSCRIPTIONS }?.second ?: 0.0
        if (subs > income * 0.015) {
            out += Insight(
                "Audit your subscriptions",
                "${Fmt.money(subs)}/month (${Fmt.compact(subs * 12)} a year) goes on subscriptions. Cancel anything unused in the last 30 days.",
                Severity.OPPORTUNITY,
                monthlyImpact = subs * 0.4,
            )
        }
        val dining = s.categoryTotals.firstOrNull { it.first == ExpenseCategory.DINING }?.second ?: 0.0
        if (dining > income * 0.05) {
            out += Insight(
                "Food delivery is ${Fmt.pct(dining / income)} of income",
                "Cooking 2–3 more meals a week at home typically cuts this by a third.",
                Severity.OPPORTUNITY,
                monthlyImpact = dining / 3,
            )
        }
    }

    /** Category-level cuts with practical tips. Savings/investments are never cut. */
    fun savingOpportunities(s: FinanceSummary): List<SavingOpportunity> =
        s.activeExpenses
            .filter { it.expense.kind != ExpenseKind.SAVING }
            .groupBy { it.expense.category }
            .mapNotNull { (category, list) ->
                val total = list.sumOf { it.monthly }
                val (pct, tip) = advice(category) ?: return@mapNotNull null
                SavingOpportunity(category, total, pct, tip)
            }
            .filter { it.monthlySaving >= 100 }
            .sortedByDescending { it.monthlySaving }

    private fun advice(category: ExpenseCategory): Pair<Int, String>? = when (category) {
        ExpenseCategory.SUBSCRIPTIONS -> 40 to "Cancel overlapping OTT/music apps; share family plans; prefer annual billing."
        ExpenseCategory.DINING -> 30 to "Cap delivery orders per week and cook in batches."
        ExpenseCategory.SHOPPING -> 30 to "Use a 48-hour rule before non-essential buys; unsubscribe from sale alerts."
        ExpenseCategory.ENTERTAINMENT -> 25 to "Alternate paid outings with free plans; book early for offers."
        ExpenseCategory.PERSONAL_CARE -> 20 to "Pick annual memberships only if you use them 3+ times a week."
        ExpenseCategory.TRAVEL -> 20 to "Book off-season and in advance; use card reward points."
        ExpenseCategory.OTHER -> 20 to "Review these line by line; small leaks add up."
        ExpenseCategory.UTILITIES -> 10 to "Set AC to 24–26°C, switch to LED/5-star appliances, fix leaks."
        ExpenseCategory.MOBILE_INTERNET -> 15 to "Move to a family or annual plan; drop unused add-ons."
        ExpenseCategory.TRANSPORT -> 10 to "Carpool or use metro 2 days a week; keep tyre pressure right."
        ExpenseCategory.GROCERIES -> 10 to "Plan weekly menus, buy staples in bulk, avoid quick-commerce markups."
        ExpenseCategory.INSURANCE -> 5 to "Compare premiums at renewal; avoid bundled investment-insurance plans."
        else -> null
    }
}
