package com.loanly.app.domain

import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.LentMoney
import com.loanly.app.data.MessageKind
import com.loanly.app.scan.MessageParser
import com.loanly.app.scan.receivedOn
import com.loanly.app.util.Fmt
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** A transfer to a person that may have been a loan, from the user's bank messages. */
data class LendHint(val person: String, val amount: Double, val on: LocalDate)

/**
 * Money lent to friends and family: who still owes what, when to remind them, and a kind message
 * the user can send in their own words.
 */
object Lending {
    /** Without a promised date, a first reminder after this long. */
    const val FIRST_NUDGE_DAYS = 30L
    /** Then no more often than this. */
    const val NUDGE_EVERY_DAYS = 21L
    private const val HINT_DAYS = 30L
    private const val HINT_MIN = 2_000.0

    fun open(all: List<LentMoney>): List<LentMoney> = all.filter { it.isOpen }.sortedBy { it.lentOn }
    fun outstanding(all: List<LentMoney>): Double = open(all).sumOf { it.left }

    /** The day a reminder is due: the promised date, else a month after lending, then every three weeks. */
    fun remindOn(l: LentMoney, today: LocalDate): LocalDate {
        val first = l.dueOn ?: l.lentOn.plusDays(FIRST_NUDGE_DAYS)
        if (!today.isAfter(first)) return first
        val rounds = ChronoUnit.DAYS.between(first, today) / NUDGE_EVERY_DAYS
        return first.plusDays(rounds * NUDGE_EVERY_DAYS)
    }

    fun due(l: LentMoney, today: LocalDate): Boolean = l.isOpen && !remindOn(l, today).isAfter(today)

    fun daysOut(l: LentMoney, today: LocalDate): Long = ChronoUnit.DAYS.between(l.lentOn, today)

    /** A gentle reminder, warmer the first time and plainer once it's long overdue. */
    fun reminder(l: LentMoney, today: LocalDate, upi: Boolean): String {
        val name = l.person.trim().split(' ').first().ifBlank { "there" }
        val what = if (l.returned > 0) "the ${Fmt.money(l.left)} still left from the ${Fmt.money(l.amount)}" else "the ${Fmt.money(l.amount)}"
        val late = l.dueOn?.let { ChronoUnit.DAYS.between(it, today) } ?: (daysOut(l, today) - FIRST_NUDGE_DAYS)
        val pay = if (upi) " You can UPI it whenever it suits." else ""
        return when {
            late <= 14 -> "Hi $name! Hope all's well. Just a gentle reminder about $what I lent you on ${Fmt.date(l.lentOn)}.$pay No pressure, let me know when works for you. Thanks!"
            late <= 60 -> "Hi $name, hope you're doing well. Checking in about $what from ${Fmt.date(l.lentOn)}. Could you let me know when you'll be able to return it? Even part of it now would help.$pay Thanks!"
            else -> "Hi $name, it's been a while since I lent you $what on ${Fmt.date(l.lentOn)}. I could do with it back now. Could we fix a date this week, even for part of it?$pay Thanks."
        }
    }

    fun nudges(all: List<LentMoney>, today: LocalDate): List<Nudge> {
        val due = open(all).filter { due(it, today) }
        if (due.isEmpty()) return emptyList()
        if (due.size == 1) {
            val l = due.single()
            return listOf(
                Nudge(
                    "lent-${l.id}-${remindOn(l, today)}", "${l.person} still has ${Fmt.money(l.left)}",
                    "Lent ${Fmt.date(l.lentOn)}${l.dueOn?.let { ", promised by ${Fmt.date(it)}" } ?: ""}. A friendly reminder usually does it.",
                    Tone.TIP, figure = Fmt.compact(l.left), action = NudgeAction.OpenLent, actionLabel = "Send a reminder",
                ),
            )
        }
        return listOf(
            Nudge(
                "lent-many-$today", "${Fmt.money(due.sumOf { it.left })} lent out is due back",
                "${due.joinToString { it.person.split(' ').first() }} ${if (due.size == 2) "both" else "all"} have money of yours past the date to ask.",
                Tone.TIP, figure = Fmt.compact(due.sumOf { it.left }), action = NudgeAction.OpenLent, actionLabel = "See who",
            ),
        )
    }

    /** Recent transfers to people that might be loans, leaving out ones already recorded. */
    fun hints(
        txns: List<SpendTxn>,
        all: List<LentMoney>,
        today: LocalDate,
        self: String? = null,
        credits: List<Pair<LocalDate, Double>> = emptyList(),
    ): List<LendHint> = txns.asSequence()
        .filter { it.group == SpendGroup.PEOPLE && it.amount >= HINT_MIN && it.payee != null }
        .filter { !isSelf(it.payee!!, self) }
        // The same sum landing in another of the user's accounts within a day: a move between own accounts.
        .filter { t -> credits.none { (on, amount) -> abs(amount - t.amount) < 1 && abs(ChronoUnit.DAYS.between(t.date, on)) <= 1 } }
        .filter { ChronoUnit.DAYS.between(it.date, today) in 0..HINT_DAYS }
        .filter { t -> all.none { l -> l.lentOn == t.date && l.amount == t.amount } }
        .sortedByDescending { it.at }
        .map { LendHint(it.payee!!, it.amount, it.date) }
        .take(3)
        .toList()

    /** "Priya Nair" sending to "PRIYA R NAIR": money moved to the user's own account, not lent. */
    /** Money that came into the user's accounts, read from credit alerts, for [hints]. */
    fun credits(messages: List<DetectedMessage>, zone: ZoneId = ZoneId.systemDefault()): List<Pair<LocalDate, Double>> =
        messages.asSequence()
            .filter { it.kind != MessageKind.SPEND && !DEBITED.containsMatchIn(it.body) }
            .mapNotNull { m -> MessageParser.creditedAmount(m.body)?.let { m.receivedOn(zone) to it } }
            .toList()

    private val DEBITED = Regex("""\bdebited\b""", RegexOption.IGNORE_CASE)

    internal fun isSelf(payee: String, self: String?): Boolean {
        fun words(s: String) = s.lowercase().split(Regex("""[^a-z]+""")).filter { it.length >= 2 }
        val me = words(self ?: return false)
        if (me.size < 2) return false
        val them = words(payee).toSet()
        return me.first() in them && me.last() in them
    }
}
