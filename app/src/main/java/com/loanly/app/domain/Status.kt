package com.loanly.app.domain

import com.loanly.app.data.Expense
import com.loanly.app.data.Frequency
import com.loanly.app.data.Loan
import com.loanly.app.data.LoanPayment
import com.loanly.app.data.PaymentKind
import com.loanly.app.data.PaymentSource
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** Due-date arithmetic shared by loans and expenses. */
object Schedule {
    /** First occurrence of [dueDay] on or after [start] (clamped to short months). */
    fun firstDueDate(start: LocalDate, dueDay: Int): LocalDate {
        val sameMonth = start.withDayOfMonth(min(dueDay.coerceIn(1, 31), start.lengthOfMonth()))
        if (!sameMonth.isBefore(start)) return sameMonth
        return dueDateAt(YearMonth.from(start).plusMonths(1).atDay(1), dueDay, 0)
    }

    /** Due date [monthsAfter] months after [first], keeping [dueDay] even across short months. */
    fun dueDateAt(first: LocalDate, dueDay: Int, monthsAfter: Long): LocalDate {
        val ym = YearMonth.from(first).plusMonths(monthsAfter)
        return ym.atDay(min(dueDay.coerceIn(1, 31), ym.lengthOfMonth()))
    }

    /** Number of instalments (every [stepMonths]) that fell strictly before [today]. */
    fun countDuesBefore(first: LocalDate, dueDay: Int, stepMonths: Int, today: LocalDate, limit: Int? = null): Int {
        if (!first.isBefore(today)) return 0
        val elapsed = ChronoUnit.MONTHS.between(first, today)
        var k = max(0L, elapsed / stepMonths - 1)
        while (dueDateAt(first, dueDay, k * stepMonths).isBefore(today)) {
            k++
            if (limit != null && k >= limit) return limit
        }
        return if (limit != null) min(k.toInt(), limit) else k.toInt()
    }
}

data class LoanStatus(
    val loan: Loan,
    val firstEmiDate: LocalDate,
    /** EMIs ticked as paid. */
    val emisPaid: Int,
    /** Scheduled EMIs not yet ticked. */
    val remainingTenure: Int,
    val outstanding: Double,
    val principalRepaid: Double,
    val interestPaid: Double,
    val remainingInterest: Double,
    /** Months to close at the current EMI; null when the EMI does not cover the interest. */
    val monthsToClose: Int?,
    val closureDate: LocalDate?,
    /** Due date of the first unticked EMI; may be in the past when an EMI is overdue. */
    val nextDueDate: LocalDate?,
    val lifetimeInterest: Double,
    val payments: List<LoanPayment> = emptyList(),
    /** Instalment number → its EMI tick. */
    val ticks: Map<Int, LoanPayment> = emptyMap(),
    /** Unticked instalments whose due date has passed, oldest first. */
    val overdue: List<Int> = emptyList(),
    /** Instalments whose due date fell before today. */
    val dueCount: Int = 0,
) {
    val isClosed: Boolean get() = monthsToClose == 0
    val isActive: Boolean get() = !isClosed
    val repaidFraction: Float
        get() = if (loan.principal <= 0) 1f else (principalRepaid / loan.principal).toFloat().coerceIn(0f, 1f)
    val tenureFraction: Float
        get() = if (loan.tenureMonths <= 0) 1f else (emisPaid.toFloat() / loan.tenureMonths).coerceIn(0f, 1f)
    val monthlyInterestNow: Double get() = outstanding * LoanMath.monthlyRate(loan.annualRate)
    val nextInstalment: Int? get() = if (isClosed) null else (1..loan.tenureMonths).firstOrNull { it !in ticks }
    val extraPayments: List<LoanPayment> get() = payments.filter { it.kind != PaymentKind.EMI }

    fun dueDate(instalment: Int): LocalDate = Schedule.dueDateAt(firstEmiDate, loan.dueDay, (instalment - 1).toLong())
    fun amountOf(payment: LoanPayment): Double = payment.amount ?: loan.emi
}

/** EMI ticks for every instalment due before [today], as if the borrower never missed one. */
fun Loan.assumedPayments(today: LocalDate): List<LoanPayment> {
    val first = Schedule.firstDueDate(startDate, dueDay)
    val due = Schedule.countDuesBefore(first, dueDay, 1, today, tenureMonths)
    return (1..due).map { k ->
        LoanPayment(loanId = id, instalment = k, paidOn = Schedule.dueDateAt(first, dueDay, (k - 1).toLong()), source = PaymentSource.AUTO)
    }
}

/**
 * Balance from the recorded [payments], month by month on the reducing balance.
 *
 * Interest accrues for every instalment up to the later of the last one due and the last one
 * ticked. A missed EMI therefore keeps its interest on the balance, as a lender would.
 * Prepayments and corrections apply before the interest of the instalment that follows them.
 */
fun Loan.status(today: LocalDate, payments: List<LoanPayment> = assumedPayments(today)): LoanStatus {
    val first = Schedule.firstDueDate(startDate, dueDay)
    val dueCount = Schedule.countDuesBefore(first, dueDay, 1, today, tenureMonths)
    val ticks = payments
        .filter { it.kind == PaymentKind.EMI && it.instalment != null && it.instalment in 1..tenureMonths }
        .associateBy { it.instalment!! }
    val extras = payments.filter { it.kind != PaymentKind.EMI }.sortedBy { it.paidOn }
    val horizon = max(dueCount, ticks.keys.maxOrNull() ?: 0)
    val r = LoanMath.monthlyRate(annualRate)

    var b = principal
    var e = 0
    var settledOn: LocalDate? = null
    fun settle(on: LocalDate) {
        if (b <= 1.0 && settledOn == null) settledOn = on
    }
    for (k in 1..horizon) {
        val due = Schedule.dueDateAt(first, dueDay, (k - 1).toLong())
        while (e < extras.size && extras[e].paidOn.isBefore(due)) {
            b -= extras[e].amount ?: 0.0
            settle(extras[e].paidOn)
            e++
        }
        if (settledOn != null) break
        b += b * r
        ticks[k]?.let { b -= it.amount ?: emi }
        settle(due)
    }
    while (e < extras.size && settledOn == null) {
        b -= extras[e].amount ?: 0.0
        settle(extras[e].paidOn)
        e++
    }

    val allTicked = (1..tenureMonths).all { it in ticks }
    val closed = settledOn != null || (allTicked && b < emi)
    val outstanding = if (closed) 0.0 else b.coerceAtLeast(0.0)
    val totalPaid = ticks.values.sumOf { it.amount ?: emi } + extras.sumOf { it.amount ?: 0.0 }
    val payoff = LoanMath.simulate(outstanding, annualRate, emi)
    val monthsToClose = when {
        closed -> 0
        payoff.closes -> payoff.months
        else -> null
    }
    val nextDue = if (closed) null else (1..tenureMonths).firstOrNull { it !in ticks }
        ?.let { Schedule.dueDateAt(first, dueDay, (it - 1).toLong()) }
    val closure = when {
        closed -> settledOn ?: Schedule.dueDateAt(first, dueDay, (tenureMonths - 1).toLong())
        monthsToClose != null -> Schedule.dueDateAt(first, dueDay, (horizon + monthsToClose - 1).toLong())
        else -> null
    }
    return LoanStatus(
        loan = this,
        firstEmiDate = first,
        emisPaid = ticks.size,
        remainingTenure = (tenureMonths - ticks.size).coerceAtLeast(0),
        outstanding = outstanding,
        principalRepaid = (principal - outstanding).coerceIn(0.0, principal),
        interestPaid = (totalPaid - (principal - outstanding)).coerceAtLeast(0.0),
        remainingInterest = if (closed) 0.0 else payoff.totalInterest,
        monthsToClose = monthsToClose,
        closureDate = closure,
        nextDueDate = nextDue,
        lifetimeInterest = LoanMath.simulate(principal, annualRate, emi).totalInterest,
        payments = payments,
        ticks = ticks,
        overdue = if (closed) emptyList() else (1..dueCount).filter { it !in ticks },
        dueCount = dueCount,
    )
}

data class ExpenseStatus(
    val expense: Expense,
    /** Amount normalised to a monthly figure (yearly premium / 12, etc.). */
    val monthly: Double,
    val paymentsMade: Int,
    /** null = ongoing. */
    val remainingMonths: Int?,
    val endDate: LocalDate?,
    val nextDueDate: LocalDate?,
) {
    val isActive: Boolean get() = nextDueDate != null
}

fun Expense.status(today: LocalDate): ExpenseStatus {
    val step = frequency.months
    val first = Schedule.firstDueDate(startDate, dueDay)
    val totalPayments = tenureMonths?.let { ceil(it / step.toDouble()).toInt().coerceAtLeast(1) }
    val made = Schedule.countDuesBefore(first, dueDay, step, today, totalPayments)
    val ended = totalPayments != null && made >= totalPayments
    val remaining = tenureMonths?.let {
        val elapsed = ChronoUnit.MONTHS.between(startDate, today).toInt().coerceAtLeast(0)
        (it - elapsed).coerceIn(0, it)
    }
    return ExpenseStatus(
        expense = this,
        monthly = if (frequency == Frequency.MONTHLY) amount else amount / step,
        paymentsMade = made,
        remainingMonths = if (ended) 0 else remaining,
        endDate = tenureMonths?.let { startDate.plusMonths(it.toLong()) },
        nextDueDate = if (ended) null else Schedule.dueDateAt(first, dueDay, made.toLong() * step),
    )
}
