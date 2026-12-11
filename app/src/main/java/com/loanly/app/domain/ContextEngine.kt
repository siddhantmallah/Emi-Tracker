package com.loanly.app.domain

import com.loanly.app.data.Expense
import com.loanly.app.data.ExpenseCategory
import com.loanly.app.data.ExpenseKind
import com.loanly.app.data.Frequency
import com.loanly.app.data.Income
import com.loanly.app.data.IncomeType
import com.loanly.app.data.Loan
import com.loanly.app.util.Fmt
import com.loanly.app.util.MonthDays
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

/** How a nudge should feel: it picks the colour and icon. */
enum class Tone { ALERT, HEADS_UP, WIN, TIP }

sealed interface NudgeAction {
    data class OpenLoan(val id: Long) : NudgeAction
    data class OpenExpense(val id: Long) : NudgeAction
    data object AddIncome : NudgeAction
    data object AddExpense : NudgeAction
    data object AddLoan : NudgeAction
    data object OpenPlan : NudgeAction
    data class OpenCard(val id: Long) : NudgeAction
    data object OpenFees : NudgeAction
    data object OpenGuard : NudgeAction
    data object OpenSubscriptions : NudgeAction
    data object OpenLent : NudgeAction
    /** Opens a new yearly expense filled in from [bill], for the user to check and save. */
    data class AddYearlyBill(val bill: AnnualBill) : NudgeAction
}

/** A short, specific observation about the user's money, with an optional next step. */
data class Nudge(
    val key: String,
    val title: String,
    val body: String,
    val tone: Tone,
    /** A figure worth showing big next to the text, like "₹16K" or "3 mo". */
    val figure: String? = null,
    val action: NudgeAction? = null,
    val actionLabel: String? = null,
)

/** The single prepayment that helps most: how much, into which loan, and what it buys. */
data class PrepayMove(
    val extra: Double,
    val loan: Loan,
    val monthsSooner: Int,
    val interestSaved: Double,
    val debtFreeBefore: LocalDate?,
    val debtFreeAfter: LocalDate?,
    /** True when the money comes from spare cash; false when it needs the suggested cuts. */
    val fromSpareCash: Boolean,
)

/** Before and after a change the user is typing in, so forms can show its effect live. */
data class Impact(
    val freeCashBefore: Double,
    val freeCashAfter: Double,
    val savingsBefore: Double,
    val savingsAfter: Double,
    val healthBefore: Int,
    val healthAfter: Int,
    val foirBefore: Double,
    val foirAfter: Double,
    /** Where an expense's category would rank among the user's categories, 1 = biggest. */
    val categoryRank: Int? = null,
    val categoryCount: Int = 0,
) {
    val freeCashDelta: Double get() = freeCashAfter - freeCashBefore
    val healthDelta: Int get() = healthAfter - healthBefore
}

/**
 * Turns the money picture into context: what matters on each screen today, what a change
 * would do, and what to type next. Everything is computed on the phone from the user's data.
 */
object ContextEngine {

    // ---------- Payday ----------

    /** The main income: the largest salary, else the largest source. */
    fun mainIncome(s: FinanceSummary): Income? =
        s.incomes.filter { it.type == IncomeType.SALARY }.maxByOrNull { it.amount } ?: s.incomes.maxByOrNull { it.amount }

    fun nextCredit(income: Income, today: LocalDate): LocalDate = MonthDays.onOrAfter(income.creditDay, today)

    /** Dues that fall before the next payday, and the payday itself. */
    fun beforePayday(s: FinanceSummary): Pair<LocalDate, List<DueItem>>? {
        val main = mainIncome(s) ?: return null
        val payday = nextCredit(main, s.today)
        val days = ChronoUnit.DAYS.between(s.today, payday)
        val dues = s.upcomingDues(days).filter { it.date.isBefore(payday) }
        return payday to dues
    }

    // ---------- Loans ----------

    fun forLoans(s: FinanceSummary): List<Nudge> {
        val out = mutableListOf<Nudge>()
        val active = s.activeLoans
        if (active.isEmpty()) return out

        active.filter { it.overdue.isNotEmpty() }.forEach { l ->
            val n = l.overdue.size
            out += Nudge(
                "overdue-${l.loan.id}", "${l.loan.name} is behind",
                "${Fmt.plural(n, "EMI")} unticked since ${Fmt.dayMonth(l.dueDate(l.overdue.first()))}. Tick it if it's paid, or pay to avoid penal interest.",
                Tone.ALERT, Fmt.compact(l.loan.emi * n), NudgeAction.OpenLoan(l.loan.id), "Open loan",
            )
        }
        active.filter { it.monthsToClose == null }.forEach { l ->
            out += Nudge(
                "stuck-${l.loan.id}", "${l.loan.name} isn't shrinking",
                "Its monthly interest (${Fmt.money(l.monthlyInterestNow)}) is more than the EMI. Raise the EMI or prepay.",
                Tone.ALERT, null, NudgeAction.OpenLoan(l.loan.id), "Fix it",
            )
        }

        val week = s.upcomingDues(7).filter { it.isLoan && it.daysAway >= 0 }
        if (week.isNotEmpty()) {
            out += Nudge(
                "week", "${Fmt.plural(week.size, "EMI")} this week",
                week.joinToString(" · ") { "${it.title} ${Fmt.dueIn(it.daysAway).lowercase()}" },
                Tone.HEADS_UP, Fmt.compact(week.sumOf { it.amount }),
            )
        }

        active.filter { (it.monthsToClose ?: Int.MAX_VALUE) in 1..6 }.minByOrNull { it.monthsToClose!! }?.let { l ->
            out += Nudge(
                "closing-${l.loan.id}", "${l.loan.name} is almost done",
                "${Fmt.plural(l.monthsToClose!!, "EMI")} left. From ${l.closureDate?.let(Fmt::monthYear)} you get ${Fmt.money(l.loan.emi)} a month back.",
                Tone.WIN, "${l.monthsToClose} left", NudgeAction.OpenLoan(l.loan.id), "See loan",
            )
        }

        val closable = active.filter { it.monthsToClose != null && it.outstanding > 0 }
        if (closable.size >= 2) {
            val costly = closable.maxBy { it.loan.annualRate }
            val chunk = roundChunk(costly.loan.emi)
            val saved = interestSavedByPrepaying(costly, chunk)
            if (saved >= 100) {
                out += Nudge(
                    "costly-${costly.loan.id}", "Prepay ${costly.loan.name} first",
                    "At ${Fmt.rate(costly.loan.annualRate)} it's your costliest loan. Each ${Fmt.compact(chunk)} you prepay here saves about ${Fmt.compact(saved)} in interest.",
                    Tone.TIP, Fmt.rate(costly.loan.annualRate), NudgeAction.OpenPlan, "Plan payoff",
                )
            }
        }

        if (s.monthlyIncome > 0) {
            val foir = s.debtToIncome
            when {
                foir > 0.5 -> out += Nudge(
                    "foir", "EMIs eat ${Fmt.pct(foir)} of income",
                    "Lenders get wary above 50% and prefer under 40%. Avoid new loans until one of these closes.",
                    Tone.HEADS_UP, Fmt.pct(foir),
                )
                foir <= 0.3 -> out += Nudge(
                    "foir", "EMIs are comfortable",
                    "They take ${Fmt.pct(foir)} of your income, well under the 40% lenders look for.",
                    Tone.WIN, Fmt.pct(foir),
                )
            }
        } else {
            out += Nudge(
                "no-income", "Add your income",
                "Then Budgee can tell you how heavy these EMIs really are.",
                Tone.TIP, null, NudgeAction.AddIncome, "Add income",
            )
        }

        if (s.totalRemainingInterest > 0 && s.totalOutstanding > 0) {
            val share = s.totalRemainingInterest / (s.totalRemainingInterest + s.totalOutstanding)
            out += Nudge(
                "interest", "${Fmt.compact(s.totalRemainingInterest)} is still interest",
                "${Fmt.pct(share)} of what you'll pay from here goes to interest, not the loans themselves.",
                Tone.TIP, Fmt.pct(share), NudgeAction.OpenPlan, "Cut it",
            )
        }
        return out
    }

    private fun roundChunk(emi: Double): Double {
        val step = if (emi >= 20_000) 10_000.0 else if (emi >= 2_000) 1_000.0 else 100.0
        return (Math.ceil(emi / step) * step).coerceAtLeast(step)
    }

    private fun interestSavedByPrepaying(l: LoanStatus, amount: Double): Double {
        val now = LoanMath.simulate(l.outstanding, l.loan.annualRate, l.loan.emi)
        val after = LoanMath.simulate(l.outstanding, l.loan.annualRate, l.loan.emi, lumpSum = amount)
        return (now.totalInterest - after.totalInterest).coerceAtLeast(0.0)
    }

    // ---------- Expenses ----------

    fun forExpenses(s: FinanceSummary): List<Nudge> {
        val out = mutableListOf<Nudge>()
        if (s.activeExpenses.isEmpty()) return out
        val income = s.monthlyIncome

        if (income > 0 && s.freeCash < 0) {
            out += Nudge(
                "over", "Spending more than you earn",
                "EMIs and bills come to ${Fmt.money(s.totalOutflow)} a month against ${Fmt.money(income)} coming in.",
                Tone.ALERT, Fmt.compact(-s.freeCash),
            )
        }

        beforePayday(s)?.let { (payday, dues) ->
            val bills = dues.filter { it.daysAway >= 0 }
            if (bills.isNotEmpty()) {
                out += Nudge(
                    "payday", "${Fmt.plural(bills.size, "payment")} before payday",
                    "${Fmt.compact(bills.sumOf { it.amount })} goes out before your income lands on ${Fmt.dayMonth(payday)}. Keep it in the account.",
                    Tone.HEADS_UP, Fmt.compact(bills.sumOf { it.amount }),
                )
            }
        }

        // Yearly or quarterly bills coming up: the ones that catch people out.
        s.activeExpenses
            .filter { it.expense.frequency != Frequency.MONTHLY }
            .mapNotNull { e -> e.nextDueDate?.let { d -> e to ChronoUnit.DAYS.between(s.today, d) } }
            .filter { it.second in 0..75 }
            .minByOrNull { it.second }
            ?.let { (e, days) ->
                val months = (days / 30.0).coerceAtLeast(1.0)
                out += Nudge(
                    "lumpy-${e.expense.id}", "${e.expense.name} is coming",
                    "${Fmt.money(e.expense.amount)} is due ${Fmt.dueIn(days).lowercase()}. Set aside ${Fmt.compact(e.expense.amount / months)} a month so it doesn't sting.",
                    Tone.HEADS_UP, Fmt.compact(e.expense.amount), NudgeAction.OpenExpense(e.expense.id), "Open",
                )
            }

        val total = s.totalExpenses
        s.categoryTotals.firstOrNull()?.let { (cat, amount) ->
            if (total > 0) {
                out += Nudge(
                    "top", "${cat.label} leads your spending",
                    "${Fmt.money(amount)} a month, ${Fmt.pct(amount / total)} of everything you spend on bills and lifestyle.",
                    Tone.TIP, Fmt.pct(amount / total),
                )
            }
        }

        if (income > 0) {
            val wants = s.wants / income
            if (wants > 0.3) {
                out += Nudge(
                    "wants", "Lifestyle is ${Fmt.pct(wants)} of income",
                    "The 50/30/20 rule keeps wants under 30%. Trimming to that frees ${Fmt.compact(s.wants - income * 0.3)} a month.",
                    Tone.HEADS_UP, Fmt.pct(wants), NudgeAction.OpenPlan, "Where to cut",
                )
            }
        }

        val subs = s.activeExpenses.filter { it.expense.category == ExpenseCategory.SUBSCRIPTIONS }
        if (subs.isNotEmpty()) {
            val yearly = subs.sumOf { it.monthly } * 12
            out += Nudge(
                "subs", "Subscriptions cost ${Fmt.compact(yearly)} a year",
                "${Fmt.plural(subs.size, "subscription")}: ${subs.joinToString { it.expense.name }}. Cancel the ones you don't open weekly.",
                Tone.TIP, Fmt.compact(yearly),
            )
        }

        s.activeExpenses
            .filter { (it.remainingMonths ?: Int.MAX_VALUE) in 1..3 }
            .maxByOrNull { it.monthly }
            ?.let { e ->
                out += Nudge(
                    "ending-${e.expense.id}", "${e.expense.name} ends soon",
                    "${Fmt.money(e.monthly)} a month frees up from ${e.endDate?.let(Fmt::monthYear)}. Decide now where it goes.",
                    Tone.WIN, Fmt.compact(e.monthly),
                )
            }

        val manual = s.activeExpenses.filter { !it.expense.autoDebit && it.expense.kind == ExpenseKind.NEED }
        if (manual.size >= 3) {
            out += Nudge(
                "autodebit", "${manual.size} bills paid by hand",
                "Put essentials like ${manual.take(2).joinToString(" and ") { it.expense.name }} on auto-debit so a busy week never means a late fee.",
                Tone.TIP,
            )
        }
        return out
    }

    // ---------- Income ----------

    fun forIncome(s: FinanceSummary): List<Nudge> {
        val out = mutableListOf<Nudge>()
        if (s.incomes.isEmpty()) {
            out += Nudge(
                "none", "No income yet",
                "Add your take-home pay and every number in the app starts to mean something.",
                Tone.ALERT, null, NudgeAction.AddIncome, "Add income",
            )
            return out
        }
        val main = mainIncome(s)!!
        val payday = nextCredit(main, s.today)
        val days = ChronoUnit.DAYS.between(s.today, payday)
        out += Nudge(
            "next", if (days == 0L) "${main.source} lands today" else "${main.source} lands ${Fmt.dueIn(days).lowercase()}",
            "Expected on ${Fmt.dayMonth(payday)}. " + (beforePayday(s)?.second?.filter { it.daysAway >= 0 }?.takeIf { it.isNotEmpty() }
                ?.let { "${Fmt.compact(it.sumOf { d -> d.amount })} of payments fall before it." } ?: "Nothing big is due before it."),
            Tone.HEADS_UP, if (days == 0L) "Today" else "${days}d",
        )

        val share = main.amount / s.monthlyIncome
        val outflow = s.totalOutflow
        if (share >= 0.9 && outflow > 0) {
            out += Nudge(
                "single", "One source pays for everything",
                "${main.source} is ${Fmt.pct(share)} of your income. A cushion of 6 months' outgoings (${Fmt.compact(outflow * 6)}) keeps EMIs safe if it stops.",
                Tone.TIP, Fmt.compact(outflow * 6),
            )
        }

        val rate = s.savingsRate
        out += when {
            rate >= 0.2 -> Nudge("rate", "You keep ${Fmt.pct(rate)} of what you earn", "Above the 20% that builds real wealth. Point the spare at your costliest loan or investments.", Tone.WIN, Fmt.pct(rate))
            rate >= 0 -> Nudge("rate", "You keep ${Fmt.pct(rate)} of what you earn", "Aim for 20%. That's ${Fmt.compact(s.monthlyIncome * 0.2 - (s.freeCash + s.savingContributions))} more a month.", Tone.HEADS_UP, Fmt.pct(rate), NudgeAction.OpenPlan, "How")
            else -> Nudge("rate", "Income doesn't cover outgoings", "You're short ${Fmt.money(-s.freeCash)} a month. Add any missing income, or see where to cut.", Tone.ALERT, Fmt.compact(-s.freeCash), NudgeAction.OpenPlan, "Fix it")
        }

        if (s.totalEmi > 0) {
            val perEmi = s.monthlyIncome / s.totalEmi
            out += Nudge(
                "cover", "Income covers EMIs ${String.format(Locale.ENGLISH, "%.1f", perEmi)}×",
                "Every ${Fmt.money(100.0)} you earn, ${Fmt.money(100.0 / perEmi)} goes to EMIs.",
                if (perEmi >= 2.5) Tone.WIN else Tone.TIP, "${String.format(Locale.ENGLISH, "%.1f", perEmi)}×",
            )
        }
        return out
    }

    // ---------- Plan ----------

    /** The single most useful thing to do this month. */
    /** Half the spare cash (or the suggested cuts) into the costliest loan, if that helps. */
    fun prepayMove(s: FinanceSummary): PrepayMove? {
        val active = s.activeLoans.filter { it.monthsToClose != null }
        if (s.monthlyIncome <= 0 || active.isEmpty() || s.hasUnpayableLoan) return null
        val fromSpare = s.freeCash > 0
        val spare = if (fromSpare) s.freeCash * 0.5 else InsightsEngine.savingOpportunities(s).sumOf { it.monthlySaving }
        val extra = Math.round(spare / 500.0) * 500.0
        if (extra < 500) return null
        val base = PayoffPlanner.baseline(s.activeLoans, s.today)
        val plan = PayoffPlanner.plan(s.activeLoans, extra, Strategy.AVALANCHE, s.today)
        val sooner = base.months - plan.months
        val saved = base.totalInterest - plan.totalInterest
        if (sooner <= 0 && saved <= 0) return null
        return PrepayMove(
            extra, active.maxBy { it.loan.annualRate }.loan, sooner.coerceAtLeast(0), saved.coerceAtLeast(0.0),
            base.debtFreeDate, plan.debtFreeDate, fromSpare,
        )
    }

    fun bestMove(s: FinanceSummary): Nudge? {
        if (s.monthlyIncome <= 0) {
            return Nudge("best", "Add your income first", "The plan needs it to find spare cash for your loans.", Tone.TIP, null, NudgeAction.AddIncome, "Add income")
        }
        prepayMove(s)?.let { m ->
            val source = if (m.fromSpareCash) "half your spare cash" else "the cuts below"
            return Nudge(
                "best", "Put ${Fmt.compact(m.extra)} a month into ${m.loan.name}",
                "That's $source. You'd be debt-free ${Fmt.duration(m.monthsSooner)} sooner and keep ${Fmt.compact(m.interestSaved)} of interest.",
                Tone.WIN, Fmt.duration(m.monthsSooner), NudgeAction.OpenLoan(m.loan.id), "Open loan",
            )
        }
        if (s.freeCash < 0) {
            val top = InsightsEngine.savingOpportunities(s).maxByOrNull { it.monthlySaving }
            return Nudge(
                "best", "Close the ${Fmt.compact(-s.freeCash)} gap",
                top?.let { "Start with ${it.category.label.lowercase()}: cutting ${it.cutPct}% frees ${Fmt.compact(it.monthlySaving)} a month." }
                    ?: "Add any income you've missed, or trim lifestyle spends.",
                Tone.ALERT, Fmt.compact(-s.freeCash),
            )
        }
        if (s.activeLoans.isEmpty() && s.freeCash > 0) {
            return Nudge(
                "best", "Put ${Fmt.compact(s.freeCash)} to work",
                "You're debt-free. Build 6 months of expenses as a cushion, then invest the rest every month.",
                Tone.WIN, Fmt.compact(s.freeCash),
            )
        }
        return null
    }

    // ---------- What-ifs ----------

    fun withIncome(s: FinanceSummary, old: Income?, new: Income): Impact {
        val incomes = s.incomes.filter { old == null || it.id != old.id } + new
        val after = FinanceSummary(s.today, incomes, s.loans, s.expenses)
        return impact(s, after)
    }

    fun withExpense(s: FinanceSummary, old: Expense?, new: Expense): Impact {
        val expenses = s.expenses.filter { old == null || it.expense.id != old.id } + new.status(s.today)
        val after = FinanceSummary(s.today, s.incomes, s.loans, expenses)
        val rank = after.categoryTotals.indexOfFirst { it.first == new.category }.takeIf { it >= 0 }?.plus(1)
        return impact(s, after).copy(categoryRank = rank, categoryCount = after.categoryTotals.size)
    }

    private fun impact(before: FinanceSummary, after: FinanceSummary) = Impact(
        freeCashBefore = before.freeCash,
        freeCashAfter = after.freeCash,
        savingsBefore = before.savingsRate,
        savingsAfter = after.savingsRate,
        healthBefore = before.healthScore,
        healthAfter = after.healthScore,
        foirBefore = before.debtToIncome,
        foirAfter = after.debtToIncome,
    )

    // ---------- Smart fill ----------

    private val categoryWords: List<Pair<ExpenseCategory, List<String>>> = listOf(
        ExpenseCategory.RENT to listOf("rent", "pg", "hostel", "lease", "mortgage", "housing", "society", "maintenance"),
        ExpenseCategory.GROCERIES to listOf("grocer", "kirana", "vegetable", "milk", "blinkit", "zepto", "bigbasket", "instamart", "tesco", "aldi", "lidl", "walmart", "costco", "sainsbury"),
        ExpenseCategory.UTILITIES to listOf("electric", "power", "water", "gas", "bijli", "utility", "council tax", "energy"),
        ExpenseCategory.MOBILE_INTERNET to listOf("mobile", "phone", "internet", "wifi", "broadband", "jio", "airtel", "vodafone", "vi ", "bsnl", "fiber", "fibre", "ee ", "o2", "verizon", "t-mobile"),
        ExpenseCategory.TRANSPORT to listOf("fuel", "petrol", "diesel", "uber", "ola", "metro", "bus", "train", "commute", "parking", "toll", "fastag", "oyster", "transit"),
        ExpenseCategory.INSURANCE to listOf("insurance", "lic", "premium", "policy", "term plan", "mediclaim"),
        ExpenseCategory.EDUCATION to listOf("school", "tuition", "fees", "college", "course", "coaching", "class"),
        ExpenseCategory.HEALTH to listOf("medic", "doctor", "pharma", "hospital", "health", "clinic", "dental", "pharmacy"),
        ExpenseCategory.HOUSEHOLD to listOf("maid", "cook", "help", "cleaning", "laundry", "repair", "driver"),
        ExpenseCategory.FAMILY to listOf("parents", "family", "mom", "dad", "mum", "kids", "allowance", "pocket money"),
        ExpenseCategory.SUBSCRIPTIONS to listOf("netflix", "prime", "hotstar", "spotify", "youtube", "disney", "icloud", "google one", "subscription", "ott", "apple", "chatgpt", "zee5", "sonyliv"),
        ExpenseCategory.DINING to listOf("swiggy", "zomato", "dining", "restaurant", "food", "cafe", "coffee", "deliveroo", "just eat", "doordash", "takeaway"),
        ExpenseCategory.ENTERTAINMENT to listOf("movie", "cinema", "concert", "games", "outing", "party", "pub", "club"),
        ExpenseCategory.SHOPPING to listOf("amazon", "flipkart", "myntra", "shopping", "clothes", "ajio", "meesho", "nykaa"),
        ExpenseCategory.PERSONAL_CARE to listOf("gym", "salon", "spa", "yoga", "fitness", "cult", "grooming"),
        ExpenseCategory.TRAVEL to listOf("travel", "flight", "trip", "holiday", "vacation", "hotel"),
        ExpenseCategory.INVESTMENT to listOf("sip", "mutual", "rd", "ppf", "nps", "invest", "stocks", "isa", "401k", "pension", "savings", "fd", "gold"),
    )

    /** Guesses the category from what the user typed as the expense's name. */
    fun guessCategory(name: String): ExpenseCategory? {
        val n = " ${name.lowercase().trim()} "
        if (n.isBlank()) return null
        return categoryWords.firstOrNull { (_, words) -> words.any { n.contains(it) } }?.first
    }

    /** Guesses how often it's paid. */
    fun guessFrequency(name: String, category: ExpenseCategory): Frequency? {
        val n = name.lowercase()
        return when {
            listOf("yearly", "annual", "annum").any { n.contains(it) } -> Frequency.YEARLY
            listOf("quarter").any { n.contains(it) } -> Frequency.QUARTERLY
            listOf("half-year", "half year", "semester").any { n.contains(it) } -> Frequency.HALF_YEARLY
            category == ExpenseCategory.INSURANCE -> Frequency.YEARLY
            else -> null
        }
    }

    fun guessIncomeType(name: String): IncomeType? {
        val n = name.lowercase()
        if (n.isBlank()) return null
        return when {
            listOf("salary", "pay", "wage", "stipend", "ctc", "job").any { n.contains(it) } -> IncomeType.SALARY
            listOf("freelance", "upwork", "fiverr", "client", "consult", "gig").any { n.contains(it) } -> IncomeType.FREELANCE
            listOf("rent", "tenant", "lease", "property").any { n.contains(it) } -> IncomeType.RENTAL
            listOf("interest", "dividend", "fd", "bond", "coupon").any { n.contains(it) } -> IncomeType.INTEREST
            listOf("business", "shop", "store", "sales", "profit").any { n.contains(it) } -> IncomeType.BUSINESS
            else -> null
        }
    }

    /** Name suggestions for an income type, minus the ones the user already has. */
    fun incomeNames(type: IncomeType, existing: List<Income>): List<String> {
        val taken = existing.map { it.source.lowercase() }.toSet()
        val names = when (type) {
            IncomeType.SALARY -> listOf("Salary", "Partner's salary", "Bonus")
            IncomeType.BUSINESS -> listOf("Business income", "Shop", "Side business")
            IncomeType.FREELANCE -> listOf("Freelance", "Consulting", "Tutoring")
            IncomeType.RENTAL -> listOf("Rent from flat", "Rent from shop", "Room rent")
            IncomeType.INTEREST -> listOf("FD interest", "Dividends", "Savings interest")
            IncomeType.OTHER -> listOf("Pension", "Allowance", "Family support")
        }
        return names.filter { it.lowercase() !in taken }
    }

    /** The day salary usually lands for a type of income. */
    fun usualCreditDay(type: IncomeType): Int = when (type) {
        IncomeType.SALARY -> 1
        IncomeType.RENTAL -> 5
        else -> 10
    }

    /** One line for the top of Home, based on what's happening today. */
    fun headline(s: FinanceSummary): String? {
        if (s.isEmpty) return null
        if (s.overdueEmis > 0) return "${Fmt.plural(s.overdueEmis, "EMI")} overdue"
        val today = s.upcomingDues(0).filter { it.daysAway == 0L }
        if (today.isNotEmpty()) return "${Fmt.compact(today.sumOf { it.amount })} due today"
        val week = s.upcomingDues(7).filter { it.daysAway > 0 }
        if (week.isNotEmpty()) return "${week.size} due this week"
        mainIncome(s)?.let { val d = ChronoUnit.DAYS.between(s.today, nextCredit(it, s.today)); if (d in 0..3) return if (d == 0L) "Payday today" else "Payday in ${Fmt.plural(d, "day")}" }
        return "All clear this week"
    }

    /** Loans that would change the most with a prepayment, ordered by cost. */
    fun costRank(s: FinanceSummary): Map<Long, Int> =
        s.activeLoans.sortedByDescending { it.loan.annualRate }.mapIndexed { i, l -> l.loan.id to i + 1 }.toMap()
}
