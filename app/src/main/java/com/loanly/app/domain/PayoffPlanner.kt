package com.loanly.app.domain

import java.time.LocalDate
import kotlin.math.min

enum class Strategy(val label: String, val blurb: String) {
    AVALANCHE("Avalanche", "Highest interest rate first. Saves the most money."),
    SNOWBALL("Snowball", "Smallest balance first. Quick wins free up EMIs sooner."),
}

data class ClosureEvent(val loanId: Long, val name: String, val month: Int, val date: LocalDate)

data class PlanResult(
    val months: Int,
    val totalInterest: Double,
    val closes: Boolean,
    val debtFreeDate: LocalDate?,
    val events: List<ClosureEvent>,
    /** Total balance still owed at the start and after each month, for charts. */
    val balances: List<Double> = emptyList(),
)

/**
 * Simulates all active loans together.
 *
 * With a [Strategy], the extra amount plus every EMI freed by a closed loan ("rollover")
 * is thrown at one target loan at a time. Without one, each loan just runs its own EMI.
 */
object PayoffPlanner {
    fun baseline(loans: List<LoanStatus>, today: LocalDate): PlanResult = simulate(loans, 0.0, null, today)

    fun plan(loans: List<LoanStatus>, extraMonthly: Double, strategy: Strategy, today: LocalDate): PlanResult =
        simulate(loans, extraMonthly, strategy, today)

    private class Track(val status: LoanStatus) {
        var balance = status.outstanding
        val rate = LoanMath.monthlyRate(status.loan.annualRate)
        val emi = status.loan.emi
        var closedAt: Int? = null
    }

    private fun simulate(loans: List<LoanStatus>, extra: Double, strategy: Strategy?, today: LocalDate): PlanResult {
        val tracks = loans.filter { it.isActive }.map(::Track)
        if (tracks.isEmpty()) return PlanResult(0, 0.0, true, today, emptyList())

        val firstDue = tracks.mapNotNull { it.status.nextDueDate }.minOrNull() ?: today
        val rollover = strategy != null
        var month = 0
        var interest = 0.0
        val events = mutableListOf<ClosureEvent>()
        val balances = mutableListOf(tracks.sumOf { it.balance.coerceAtLeast(0.0) })

        while (tracks.any { it.closedAt == null } && month < LoanMath.MAX_MONTHS) {
            month++
            var pool = extra
            for (t in tracks) {
                if (t.closedAt != null) {
                    if (rollover) pool += t.emi
                    continue
                }
                val i = t.balance * t.rate
                interest += i
                val pay = min(t.emi, t.balance + i)
                t.balance += i - pay
                if (rollover) pool += t.emi - pay
            }
            if (strategy != null && pool > 0) {
                val open = tracks.filter { it.closedAt == null && it.balance > LoanMath.SETTLED }
                val order = when (strategy) {
                    Strategy.AVALANCHE -> open.sortedWith(compareByDescending<Track> { it.rate }.thenBy { it.balance })
                    Strategy.SNOWBALL -> open.sortedWith(compareBy<Track> { it.balance }.thenByDescending { it.rate })
                }
                for (t in order) {
                    if (pool <= 0) break
                    val amount = min(pool, t.balance)
                    t.balance -= amount
                    pool -= amount
                }
            }
            for (t in tracks) {
                if (t.closedAt == null && t.balance <= LoanMath.SETTLED) {
                    t.closedAt = month
                    events += ClosureEvent(t.status.loan.id, t.status.loan.name, month, firstDue.plusMonths((month - 1).toLong()))
                }
            }
            balances += tracks.sumOf { it.balance.coerceAtLeast(0.0) }
        }

        val closes = tracks.all { it.closedAt != null }
        return PlanResult(
            months = month,
            totalInterest = interest,
            closes = closes,
            debtFreeDate = if (closes) firstDue.plusMonths((month - 1).toLong()) else null,
            events = events,
            balances = balances,
        )
    }
}
