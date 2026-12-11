package com.loanly.app.domain

import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.IncomeType
import com.loanly.app.data.MessageKind
import com.loanly.app.scan.MessageParser
import com.loanly.app.scan.receivedOn
import com.loanly.app.util.Fmt
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** A salary credit read from a bank message. */
data class PayCredit(val on: LocalDate, val amount: Double, val messageId: Long)

/** The salary hasn't come on its usual day, with what's about to be debited meanwhile. */
data class SalaryDelay(
    val expectedOn: LocalDate,
    val usual: Double,
    val lastPay: PayCredit,
    val daysLate: Long,
    /** EMIs, auto-debits and card bills due in the next [SalaryWatch.LOOK_AHEAD_DAYS] days, soonest first. */
    val dues: List<DueItem>,
    /** The account the salary lands in, with its last known balance. */
    val account: BankAccount?,
) {
    val total: Double get() = dues.sumOf { it.amount }
    /** How much the account is short of the dues, when its balance is known. */
    val shortBy: Double? get() = account?.let { (total - it.balance).coerceAtLeast(0.0) }
}

/**
 * Notices when the salary is late. It learns the usual pay day from past salary credits, and once
 * that day has passed (allowing for weekends) without the credit, it lists the EMIs and
 * auto-debits that will still try to go out.
 */
object SalaryWatch {
    const val LOOK_AHEAD_DAYS = 7L
    /** Days after the usual pay day before it counts as late. */
    const val GRACE_DAYS = 1L
    /** After this long the user knows; stop saying it. */
    const val STOP_AFTER_DAYS = 20L
    private const val HISTORY_DAYS = 200L
    private const val MIN_CREDIT = 5_000.0

    private val SALARY_WORDS = Regex("""\b(salary|sal cr|sal\b|payroll|neft.{0,40}(?:pvt|ltd|limited|technologies|services|solutions))""", RegexOption.IGNORE_CASE)

    /** Salary credits: money in that says so, or that matches the salary the user entered. */
    fun credits(messages: List<DetectedMessage>, salary: Double, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<PayCredit> {
        val since = today.minusDays(HISTORY_DAYS)
        return messages.asSequence()
            .filter { it.kind == MessageKind.BALANCE }
            // Older rows stored the balance as the amount, so the credit is read from the text.
            .mapNotNull { m -> MessageParser.creditedAmount(m.body)?.takeIf { it >= MIN_CREDIT }?.let { m to it } }
            .filter { (m, a) ->
                SALARY_WORDS.containsMatchIn(m.body) && (salary <= 0 || a in salary * 0.5..salary * 1.6) ||
                    salary > 0 && a in salary * 0.85..salary * 1.15
            }
            .map { (m, a) -> PayCredit(m.receivedOn(zone), a, m.id) }
            .filter { it.on.isAfter(since) && !it.on.isAfter(today) }
            // Two messages for one credit (SMS and email, or a bank's follow-up) count once.
            .sortedBy { it.on }
            .fold(mutableListOf<PayCredit>()) { acc, c ->
                if (acc.isEmpty() || ChronoUnit.DAYS.between(acc.last().on, c.on) > 10) acc += c
                acc
            }
    }

    /**
     * The pay month a credit belongs to: pay that comes on the 30th is usually the next month's
     * "1st" paid early, so dates are read ten days on.
     */
    private fun payMonth(d: LocalDate): LocalDate = d.plusDays(10).withDayOfMonth(1)

    /** The latest the salary has come, as days from the start of its pay month (can be negative). */
    private fun usualOffset(credits: List<PayCredit>): Long =
        credits.takeLast(3).maxOf { ChronoUnit.DAYS.between(payMonth(it.on), it.on) }

    /** Moves a Saturday or Sunday pay day to the Monday after: banks credit on working days. */
    private fun workingDay(d: LocalDate): LocalDate = when (d.dayOfWeek) {
        DayOfWeek.SATURDAY -> d.plusDays(2)
        DayOfWeek.SUNDAY -> d.plusDays(1)
        else -> d
    }

    fun check(
        summary: FinanceSummary,
        messages: List<DetectedMessage>,
        cardDues: List<DueItem>,
        guard: BounceGuardReport?,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): SalaryDelay? {
        val salary = summary.incomes.filter { it.type == IncomeType.SALARY }.maxOfOrNull { it.amount } ?: 0.0
        val pays = credits(messages, salary, today, zone)
        if (pays.size < 2) return null
        // Monthly pay: each gap about a month.
        if (pays.zipWithNext().any { (a, b) -> ChronoUnit.DAYS.between(a.on, b.on) !in 24..38 }) return null
        val last = pays.last()
        val expected = workingDay(payMonth(last.on).plusMonths(1).plusDays(usualOffset(pays)))
        val late = ChronoUnit.DAYS.between(expected, today)
        if (late < GRACE_DAYS || late > STOP_AFTER_DAYS) return null

        val horizon = LOOK_AHEAD_DAYS
        val dues = (summary.upcomingDues(withinDays = horizon) + cardDues.filter { it.daysAway <= horizon })
            .filter { it.amount > 0 }
            .sortedBy { it.date }
        if (dues.isEmpty()) return null
        val payMsg = messages.firstOrNull { it.id == last.messageId }
        val account = payMsg?.let { m -> BounceGuard.accountIn(m.sender, m.body) }
            ?.let { (bank, tail) -> guard?.accounts?.firstOrNull { BounceGuard.same(it.bank, it.tail, bank, tail) } }
        return SalaryDelay(expected, pays.takeLast(3).map { it.amount }.average(), last, late, dues, account)
    }

    fun nudge(d: SalaryDelay): Nudge {
        val short = d.shortBy
        val body = buildString {
            append("It usually lands by ${Fmt.date(d.expectedOn)}. ")
            append("${Fmt.plural(d.dues.size, "payment")} worth ${Fmt.money(d.total)} ${if (d.dues.size == 1) "is" else "are"} due in the next week")
            d.dues.firstOrNull()?.let { append(", starting with ${it.title} on ${Fmt.date(it.date)}") }
            append(". ")
            when {
                short == null -> append("Keep enough in the account they debit, or ask HR when it's coming.")
                short > 0 -> append("${d.account!!.label} is ${Fmt.money(short)} short. Move money in or ask the lender to present the EMI later.")
                else -> append("${d.account!!.label} has enough for now.")
            }
        }
        return Nudge(
            "salary-late-${d.expectedOn}", "Salary ${Fmt.plural(d.daysLate, "day")} late", body,
            if (short != null && short <= 0) Tone.HEADS_UP else Tone.ALERT,
            figure = Fmt.compact(d.total), action = NudgeAction.OpenGuard, actionLabel = "See what's due",
        )
    }
}
