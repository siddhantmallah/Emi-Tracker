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
    /**
     * EMIs, auto-debits and card bills due in the next [SalaryWatch.LOOK_AHEAD_DAYS] days, soonest first;
     * when nothing is due that soon, the next few within a month ([soon] is false).
     */
    val dues: List<DueItem>,
    /** The account the salary lands in, with its last known balance. */
    val account: BankAccount?,
    val soon: Boolean = true,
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

    private const val LATER_DAYS = 35L
    private val SALARY_WORDS = Regex("""\b(salary|sal cr|sal\b|payroll|neft.{0,60}(?:pvt|private|ltd|limited|technologies|services|solutions))""", RegexOption.IGNORE_CASE)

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
        val income = summary.incomes.filter { it.type == IncomeType.SALARY }.maxByOrNull { it.amount }
        val salary = income?.amount ?: 0.0
        // One salary credit seen is enough: it shows the account sends messages, and roughly when pay comes.
        val pays = credits(messages, salary, today, zone)
        val last = pays.lastOrNull() ?: return null
        // Months of steady pay teach the usual day. With less to go on, the later of the day it last came
        // and the day the user entered (which defaults to the 1st, so it can't be trusted alone).
        val regular = pays.size >= 2 && pays.zipWithNext().all { (a, b) -> ChronoUnit.DAYS.between(a.on, b.on) in 24..38 }
        val offset = if (regular) usualOffset(pays)
        else maxOf(ChronoUnit.DAYS.between(payMonth(last.on), last.on), (income?.creditDay ?: 1) - 1L)
        val expected = workingDay(payMonth(last.on).plusMonths(1).plusDays(offset))
        val late = ChronoUnit.DAYS.between(expected, today)
        if (late < GRACE_DAYS || late > STOP_AFTER_DAYS) return null

        // What's due this week; when nothing is, what comes next, so the warning still says what's at stake.
        fun within(days: Long) = (summary.upcomingDues(withinDays = days) + cardDues.filter { it.daysAway <= days })
            // A bill already overdue isn't waiting on this salary; Bounce Guard and Home flag it.
            .filter { it.amount > 0 && !it.date.isBefore(today) }
            .sortedBy { it.date }
        val week = within(LOOK_AHEAD_DAYS)
        val dues = week.ifEmpty { within(LATER_DAYS).take(3) }
        val payMsg = messages.firstOrNull { it.id == last.messageId }
        val account = payMsg?.let { m -> BounceGuard.accountIn(m.sender, m.body) }
            ?.let { (bank, tail) -> guard?.accounts?.firstOrNull { BounceGuard.same(it.bank, it.tail, bank, tail) } }
        return SalaryDelay(expected, pays.takeLast(3).map { it.amount }.average(), last, late, dues, account, soon = week.isNotEmpty())
    }

    fun nudge(d: SalaryDelay): Nudge {
        val short = d.shortBy
        val body = buildString {
            append("It usually lands by ${Fmt.date(d.expectedOn)}; last time ${Fmt.money(d.lastPay.amount)} on ${Fmt.date(d.lastPay.on)}. ")
            val first = d.dues.firstOrNull()
            when {
                first == null -> append("Nothing is due in the next month, but check with HR or your bank. ")
                d.soon -> append(
                    "${Fmt.plural(d.dues.size, "payment")} worth ${Fmt.money(d.total)} ${if (d.dues.size == 1) "is" else "are"} due in the next week, " +
                        "starting with ${first.title} on ${Fmt.date(first.date)}. ",
                )
                else -> append("Nothing is due this week; next is ${first.title}, ${Fmt.money(first.amount)} on ${Fmt.date(first.date)}. ")
            }
            when {
                d.dues.isEmpty() -> Unit
                short == null -> append("Keep enough in the account they debit, or ask HR when it's coming.")
                short > 0 -> append("${d.account!!.label} is ${Fmt.money(short)} short. Move money in${if (d.dues.any { it.isLoan }) " or ask the lender to present the EMI later" else ""}.")
                else -> append("${d.account!!.label} has enough for now.")
            }
        }
        return Nudge(
            "salary-late-${d.expectedOn}", "Salary ${Fmt.plural(d.daysLate, "day")} late", body,
            if (!d.soon || short != null && short <= 0) Tone.HEADS_UP else Tone.ALERT,
            figure = "${d.daysLate}d", action = NudgeAction.OpenGuard, actionLabel = "See what's due",
        )
    }
}
