package com.loanly.app.domain

import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.MessageKind
import com.loanly.app.data.PaymentKind
import com.loanly.app.scan.receivedOn
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.pow
import kotlin.math.roundToInt

/** How Budgee knows the loan's rate moved. */
enum class RateEvidence {
    /** The lender's message announced the new rate. */
    BANK_MESSAGE,
    /** The balances the lender quoted fell more slowly than the rate allows. */
    BALANCE_TREND,
    /** Only the app's own figures: the EMI was entered too low for the tenure. */
    NONE,
}

/**
 * A floating-rate loan whose tenure grew. When rates rise, lenders usually keep the EMI and add
 * months at the end; the borrower only finds out years later.
 */
data class TenureCreep(
    val status: LoanStatus,
    /** The rate the loan is really running at, as far as the messages show. */
    val rate: Double,
    val evidence: RateEvidence,
    val balance: Double,
    /** When the last EMI was due to fall when the loan was taken. */
    val plannedEnd: LocalDate,
    /** When it falls now at the current EMI; null when the EMI no longer covers the interest. */
    val projectedEnd: LocalDate?,
    /** Months added past [plannedEnd]; null when the loan never closes. */
    val extraMonths: Int?,
    /** The EMI that still closes the loan on [plannedEnd]. */
    val emiForPlannedEnd: Double,
    /** Interest saved by paying [emiForPlannedEnd] instead of letting the tenure run on. */
    val interestSaved: Double?,
) {
    val neverCloses: Boolean get() = projectedEnd == null
    val emiRise: Double get() = emiForPlannedEnd - status.loan.emi
}

object TenureWatch {
    /** Smaller gaps are rounding in the EMI the user typed, not a change of terms. */
    const val MIN_EXTRA_MONTHS = 3
    /** A balance trend has to show at least this much more (percentage points) to count. */
    private const val TREND_GAP = 0.25
    /** Two balances need this many EMIs between them for the trend to mean anything. */
    private const val TREND_MIN_EMIS = 2
    /** A quoted balance older than this is too stale to start the projection from. */
    private const val FRESH_BALANCE_DAYS = 62L

    fun all(loans: List<LoanStatus>, messages: List<DetectedMessage>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<TenureCreep> =
        loans.mapNotNull { check(it, messages, today, zone) }

    fun check(s: LoanStatus, messages: List<DetectedMessage>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): TenureCreep? {
        if (s.isClosed || s.outstanding <= 0) return null
        val loan = s.loan
        val mine = messages.filter { it.loanId == loan.id }
        val bankRate = mine.filter { it.kind == MessageKind.RATE_CHANGE && it.rate != null }.maxByOrNull { it.receivedAt }?.rate
        val trend = trend(s, mine, zone)?.takeIf { it.rate >= loan.annualRate + TREND_GAP }

        val (rate, evidence) = when {
            trend != null && (bankRate == null || trend.rate > bankRate + TREND_GAP) -> trend.rate to RateEvidence.BALANCE_TREND
            bankRate != null -> bankRate to RateEvidence.BANK_MESSAGE
            else -> loan.annualRate to RateEvidence.NONE
        }
        // Start from the lender's own figure when it is recent: the app's balance runs on the old rate.
        val balance = trend?.takeIf { evidence == RateEvidence.BALANCE_TREND && ChronoUnit.DAYS.between(it.on, today) <= FRESH_BALANCE_DAYS }
            ?.let { rollForward(it.balance, rate, loan.emi, s.ticks.count { (k, _) -> s.dueDate(k).isAfter(it.on) && !s.dueDate(k).isAfter(today) }) }
            ?: s.outstanding

        val next = s.nextInstalment ?: return null
        val left = (loan.tenureMonths - next + 1).coerceAtLeast(1)
        val plannedEnd = s.dueDate(loan.tenureMonths)
        val payoff = LoanMath.simulate(balance, rate, loan.emi)
        val needed = LoanMath.emi(balance, rate, left)
        val plannedInterest = needed * left - balance
        if (!payoff.closes) {
            return TenureCreep(s, rate, evidence, balance, plannedEnd, null, null, needed, null)
        }
        val extra = payoff.months - left
        if (extra < MIN_EXTRA_MONTHS) return null
        return TenureCreep(
            status = s, rate = rate, evidence = evidence, balance = balance, plannedEnd = plannedEnd,
            projectedEnd = s.dueDate(next + payoff.months - 1), extraMonths = extra,
            emiForPlannedEnd = needed, interestSaved = (payoff.totalInterest - plannedInterest).coerceAtLeast(0.0),
        )
    }

    /** A balance the lender quoted, and the yearly rate its balances imply. */
    data class Trend(val rate: Double, val balance: Double, val on: LocalDate)

    /**
     * The rate the lender is really charging, from two balances it quoted: the rate at which the
     * first balance, less the EMIs paid in between, grows into the second. Null without two
     * usable balances, or when a prepayment or a missed EMI between them muddies the sums.
     */
    fun trend(s: LoanStatus, mine: List<DetectedMessage>, zone: ZoneId = ZoneId.systemDefault()): Trend? {
        val quotes = mine.filter { it.kind == MessageKind.LOAN_BALANCE }
            .mapNotNull { m -> (m.balance ?: m.amount)?.let { Triple(m.receivedOn(zone), it, m.receivedAt) } }
            .sortedBy { it.third }
        val last = quotes.lastOrNull() ?: return null
        for (first in quotes.dropLast(1).reversed()) {
            val between = (1..s.loan.tenureMonths).filter { k -> s.dueDate(k).isAfter(first.first) && !s.dueDate(k).isAfter(last.first) }
            if (between.size < TREND_MIN_EMIS) continue
            if (between.any { it !in s.ticks }) return null
            if (s.payments.any { it.kind == PaymentKind.PREPAYMENT && it.paidOn.isAfter(first.first) && !it.paidOn.isAfter(last.first) }) return null
            val r = solveMonthlyRate(first.second, last.second, s.loan.emi, between.size) ?: return null
            val annual = (r * 1200 * 20).roundToInt() / 20.0
            return if (annual in 1.0..36.0) Trend(annual, last.second, last.first) else null
        }
        return null
    }

    /** The monthly rate r for which [from], after [n] payments of [emi], leaves [to]. */
    internal fun solveMonthlyRate(from: Double, to: Double, emi: Double, n: Int): Double? {
        fun after(r: Double): Double = if (r == 0.0) from - emi * n else from * (1 + r).pow(n) - emi * ((1 + r).pow(n) - 1) / r
        var lo = 0.0
        var hi = 0.05
        if (to < after(lo) || to > after(hi)) return null
        repeat(60) {
            val mid = (lo + hi) / 2
            if (after(mid) < to) lo = mid else hi = mid
        }
        return (lo + hi) / 2
    }

    private fun rollForward(balance: Double, rate: Double, emi: Double, emis: Int): Double {
        val r = LoanMath.monthlyRate(rate)
        var b = balance
        repeat(emis) { b = b * (1 + r) - emi }
        return b.coerceAtLeast(0.0)
    }

    /** A message to the lender asking for a higher EMI instead of a longer loan. */
    fun request(c: TenureCreep, money: (Double) -> String, date: (LocalDate) -> String): Pair<String, String> {
        val loan = c.status.loan
        val ref = loan.accountTail.takeIf { it.isNotBlank() }?.let { " (account ending $it)" }.orEmpty()
        val subject = "Request to keep my ${loan.type.label.lowercase()} tenure: raise the EMI instead"
        val body = buildString {
            appendLine("Dear ${loan.lender.ifBlank { "Sir/Madam" }} team,")
            appendLine()
            appendLine("My ${loan.type.label.lowercase()}$ref was due to close by ${date(c.plannedEnd)}. After the rate change, the tenure appears to have been extended" + (c.projectedEnd?.let { " to ${date(it)}" } ?: "") + " while the EMI stayed at ${money(loan.emi)}.")
            appendLine()
            appendLine("I would like to keep the original closing date. Please revise my EMI to about ${money(c.emiForPlannedEnd)} instead of extending the tenure, and send me the revised repayment schedule.")
            appendLine()
            appendLine("Please also confirm the current rate of interest on the loan.")
            appendLine()
            append("Thank you.")
        }
        return subject to body
    }
}
