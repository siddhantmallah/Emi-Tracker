package com.loanly.app.domain

import com.loanly.app.util.Fmt
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToLong

/** Worst first. */
enum class BudgetLevel {
    /** Spent the whole budget. */
    OVER,

    /** 80% or more gone. */
    NEAR,

    /** Under 80%, but this month's pace ends above the budget. */
    PACE,
    ON_TRACK,
}

/** A monthly budget for one spending group, or for all spending when [group] is null. */
data class BudgetLine(
    val key: String,
    val group: SpendGroup?,
    val limit: Double,
    val spent: Double,
    val today: LocalDate,
    val lastMonth: Double,
    /** Where most of it went this month. */
    val topPayee: PayeeTotal?,
) {
    val label: String get() = group?.label ?: "All spending"
    val fraction: Double get() = if (limit <= 0) 0.0 else spent / limit
    val left: Double get() = limit - spent
    val daysLeft: Int get() = today.lengthOfMonth() - today.dayOfMonth + 1
    val perDayLeft: Double get() = left.coerceAtLeast(0.0) / daysLeft

    /** What the month ends at if spending carries on like this. */
    val projected: Double get() = spent / today.dayOfMonth * today.lengthOfMonth()

    /** The share of the budget it's fine to have used by today. */
    val paceFraction: Double get() = today.dayOfMonth.toDouble() / today.lengthOfMonth()

    val level: BudgetLevel
        get() = when {
            spent >= limit -> BudgetLevel.OVER
            fraction >= Budgets.NEAR -> BudgetLevel.NEAR
            today.dayOfMonth >= Budgets.PACE_FROM_DAY && projected > limit * Budgets.PACE_MARGIN -> BudgetLevel.PACE
            else -> BudgetLevel.ON_TRACK
        }
}

/** A budget the app proposes, from the user's own months or their plan. */
data class BudgetSuggestion(
    val key: String,
    val group: SpendGroup?,
    val amount: Double,
    /** A typical month's spend in this group. */
    val usual: Double,
    val fromPlan: Boolean,
) {
    val label: String get() = group?.label ?: "All spending"
}

data class BudgetReport(
    val today: LocalDate,
    /** Worst first, then biggest. */
    val lines: List<BudgetLine>,
    /** For groups without a budget, biggest first. */
    val suggestions: List<BudgetSuggestion>,
    /** This month's spending in groups with no budget of their own. */
    val unbudgeted: Double,
) {
    val total: BudgetLine? get() = lines.firstOrNull { it.group == null }
    val groupLines: List<BudgetLine> get() = lines.filter { it.group != null }
    val attention: List<BudgetLine> get() = lines.filter { it.level != BudgetLevel.ON_TRACK }
    val isEmpty: Boolean get() = lines.isEmpty()
}

/** One notification: a budget crossing a line it hadn't crossed this month. */
data class BudgetAlert(
    val line: BudgetLine,
    /** "pace", "80" or "100". */
    val kind: String,
    /** Every alert id this one settles, so a jump straight to 100% doesn't send the 80% one later. */
    val ids: List<String>,
)

/**
 * Monthly budgets per spending group, checked against what bank messages say was actually
 * spent. Warns early when the pace is heading over, then at 80% and when it's all gone.
 */
object Budgets {
    const val ALL = "ALL"
    const val NEAR = 0.8
    const val PACE_MARGIN = 1.15

    /** Pace warnings wait until the month has enough days to judge by. */
    const val PACE_FROM_DAY = 8

    /** Groups worth budgeting: money spent, not moved or invested. */
    val budgetable: List<SpendGroup> = SpendGroup.entries.filter { !it.isTransfer && it != SpendGroup.INVEST }

    /** Groups where a planned expense in Cash flow is a fair budget; rent and EMIs aren't paid by UPI. */
    private val plannable = setOf(
        SpendGroup.FOOD, SpendGroup.GROCERY, SpendGroup.SHOPPING, SpendGroup.FUN,
        SpendGroup.TRANSPORT, SpendGroup.HEALTH, SpendGroup.SUBSCRIPTIONS,
    )

    fun groupOf(key: String): SpendGroup? = if (key == ALL) null else SpendGroup.entries.firstOrNull { it.name == key }

    fun keyOf(group: SpendGroup?): String = group?.name ?: ALL

    fun report(spend: SpendReport, budgets: Map<String, Double>, planned: List<ExpenseStatus> = emptyList()): BudgetReport {
        val today = spend.today
        val month = YearMonth.from(today)
        val spends = spend.txns.filter { !it.group.isTransfer }
        val thisMonth = spends.filter { YearMonth.from(it.date) == month }
        val lastMonth = spends.filter { YearMonth.from(it.date) == month.minusMonths(1) }

        fun inGroup(list: List<SpendTxn>, g: SpendGroup?) = if (g == null) list else list.filter { it.group == g }

        val lines = budgets.mapNotNull { (key, limit) ->
            if (limit <= 0) return@mapNotNull null
            val g = groupOf(key)
            if (key != ALL && g == null) return@mapNotNull null
            val now = inGroup(thisMonth, g)
            val top = now.filter { it.payee != null }.groupBy { it.payee!! }
                .map { (p, l) -> PayeeTotal(p, l.first().group, l.sumOf { it.amount }, l.size) }
                .maxByOrNull { it.amount }
            BudgetLine(key, g, limit, now.sumOf { it.amount }, today, inGroup(lastMonth, g).sumOf { it.amount }, top)
        }.sortedWith(compareBy<BudgetLine>({ it.level.ordinal }, { it.group != null }, { -it.fraction }))

        val budgetedGroups = lines.mapNotNull { it.group }.toSet()
        val unbudgeted = thisMonth.filter { it.group !in budgetedGroups }.sumOf { it.amount }
        return BudgetReport(today, lines, suggestions(spend, budgets.keys, planned), unbudgeted)
    }

    /**
     * A typical month (the median of the last three full months) less 10%: a stretch, not a
     * fantasy. A planned expense for the group wins, since that's the user's own number.
     */
    fun suggestions(spend: SpendReport, taken: Set<String>, planned: List<ExpenseStatus> = emptyList()): List<BudgetSuggestion> {
        val month = YearMonth.from(spend.today)
        val past = (1..3).map { month.minusMonths(it.toLong()) }
        val spends = spend.txns.filter { !it.group.isTransfer }
        val plan = planned.filter { it.isActive }.groupBy { SpendIntel.groupFor(it.expense.category) }
            .filterKeys { it in plannable }
            .mapValues { (_, l) -> l.sumOf { it.monthly } }

        fun usual(g: SpendGroup?): Double {
            val totals = past.map { m -> spends.filter { YearMonth.from(it.date) == m && (g == null || it.group == g) }.sumOf { it.amount } }
                .filter { it > 0 }.sorted()
            if (totals.isEmpty()) return 0.0
            return if (totals.size % 2 == 1) totals[totals.size / 2] else (totals[totals.size / 2 - 1] + totals[totals.size / 2]) / 2
        }

        val out = mutableListOf<BudgetSuggestion>()
        for (g in budgetable) {
            if (keyOf(g) in taken || g == SpendGroup.OTHER) continue
            val u = usual(g)
            val p = plan[g]
            when {
                p != null && p > 0 -> out += BudgetSuggestion(keyOf(g), g, round(p), u, fromPlan = true)
                u >= MIN_USUAL -> out += BudgetSuggestion(keyOf(g), g, round(u * 0.9), u, fromPlan = false)
            }
        }
        val sorted = out.sortedByDescending { maxOf(it.usual, it.amount) }.take(5).toMutableList()
        if (ALL !in taken) {
            val u = usual(null)
            if (u >= MIN_USUAL) sorted.add(0, BudgetSuggestion(ALL, null, round(u * 0.9), u, fromPlan = false))
        }
        return sorted
    }

    private const val MIN_USUAL = 500.0

    /** To a figure people would pick: ₹100 steps under 2,000, ₹500 under 20,000, ₹1,000 above. */
    fun round(x: Double): Double {
        val step = when {
            x < 2_000 -> 100.0
            x < 20_000 -> 500.0
            else -> 1_000.0
        }
        return (ceil(x / step) * step).coerceAtLeast(step)
    }

    /** New lines crossed this month, one alert per budget (the most serious), skipping any in [sent]. */
    fun alerts(report: BudgetReport, sent: Set<String>): List<BudgetAlert> {
        val month = YearMonth.from(report.today)
        return report.lines.mapNotNull { l ->
            fun id(kind: String) = "$month|${l.key}|$kind"
            val kinds = when (l.level) {
                BudgetLevel.OVER -> listOf("100", "80", "pace")
                BudgetLevel.NEAR -> listOf("80", "pace")
                BudgetLevel.PACE -> listOf("pace")
                BudgetLevel.ON_TRACK -> emptyList()
            }
            val top = kinds.firstOrNull() ?: return@mapNotNull null
            if (id(top) in sent) null else BudgetAlert(l, top, kinds.map(::id))
        }
    }

    /** Whole currency units, for storing. */
    fun clean(amount: Double): Double = amount.roundToLong().toDouble()
}

/** How a budget's state reads, in cards and notifications alike. */
object BudgetText {
    private val day = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

    fun title(l: BudgetLine): String = when (l.level) {
        BudgetLevel.OVER -> "${l.label}: budget used up"
        BudgetLevel.NEAR -> "${l.label}: ${Fmt.pct(l.fraction)} of the budget gone"
        BudgetLevel.PACE -> "${l.label} is heading over budget"
        BudgetLevel.ON_TRACK -> "${l.label} is on track"
    }

    fun body(l: BudgetLine): String {
        val days = Fmt.plural(l.daysLeft, "day")
        val top = l.topPayee?.takeIf { l.group != null && it.amount >= l.spent * 0.3 }
            ?.let { " Most of it went to ${it.payee} (${Fmt.money(it.amount)})." }.orEmpty()
        return when (l.level) {
            BudgetLevel.OVER -> "Over by ${Fmt.money(-l.left)}, with $days still to go.$top"
            BudgetLevel.NEAR -> "${Fmt.money(l.left)} left for $days, about ${Fmt.money(l.perDayLeft)} a day.$top"
            BudgetLevel.PACE ->
                "At this pace it ends near ${Fmt.money(l.projected)} by ${day.format(l.today.withDayOfMonth(l.today.lengthOfMonth()))}. " +
                    "Keep to ${Fmt.money(l.perDayLeft)} a day to stay within ${Fmt.money(l.limit)}."
            BudgetLevel.ON_TRACK -> "${Fmt.money(l.left)} left, about ${Fmt.money(l.perDayLeft)} a day for $days."
        }
    }
}
