package com.loanly.app.domain

import com.loanly.app.util.Fmt
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToLong

/**
 * What matters about the user's cards today, most urgent first: overdue bills, bills due soon,
 * the cost of paying only the minimum, how much of the limit is used, which card to swipe, and
 * spending that's running ahead of last cycle.
 */
object CardInsights {
    /** Typical Indian card interest: about 3.5% a month on what's carried over. */
    private const val MONTHLY_RATE = 0.0375

    fun nudges(o: CardsOverview, s: FinanceSummary?, today: LocalDate): List<Nudge> {
        if (o.cards.isEmpty()) return emptyList()
        val out = mutableListOf<Nudge>()
        val title = { c: CardStatus -> CardTracker.cardTitle(c.card) }

        o.cards.filter { it.state == BillState.OVERDUE }.forEach { c ->
            val late = -(c.daysToDue ?: 0)
            val min = c.bill?.minDue?.coerceAtMost(c.leftToPay)
            out += Nudge(
                "card-overdue-${c.card.id}", if (late <= 0) "${title(c)} is due today" else "${title(c)} is $late day${if (late == 1L) "" else "s"} overdue",
                (if (min != null) "Pay at least the minimum ${Fmt.money(min)} today to stop the late fee. " else "Pay today to stop the late fee. ") +
                    "Interest now runs on everything you owe, at about ${Fmt.money(c.leftToPay * MONTHLY_RATE)} a month.",
                Tone.ALERT, Fmt.compact(c.leftToPay), NudgeAction.OpenCard(c.card.id), "Open card",
            )
        }

        val soon = o.cards.filter { it.isDue && it.state != BillState.OVERDUE && it.state != BillState.MIN_PAID && (it.daysToDue ?: 99) in 0..5 }
        if (soon.isNotEmpty()) {
            val total = soon.sumOf { it.leftToPay }
            val first = soon.minBy { it.daysToDue!! }
            val spare = s?.freeCash
            val body = when {
                spare != null && spare > 0 && spare < total ->
                    "That's more than this month's spare cash (${Fmt.money(spare)}). Pay the minimums first so nothing is late, then clear the rest by payday."
                soon.size > 1 -> soon.joinToString(" · ") { "${title(it)} ${Fmt.money(it.leftToPay)} ${CardTracker.dueLabel(it).replaceFirstChar { c -> c.lowercase() }}" }
                else -> "Paying the full ${Fmt.money(total)} keeps every purchase interest-free."
            }
            out += Nudge(
                "card-soon", if (soon.size == 1) "${Fmt.money(total)} due on ${title(first)} ${CardTracker.dueLabel(first).removePrefix("Due ").replaceFirstChar { it.lowercase() }}"
                else "${Fmt.money(total)} due on ${soon.size} cards this week",
                body, Tone.HEADS_UP, Fmt.compact(total), NudgeAction.OpenCard(first.card.id), "Open card",
            )
        }

        o.cards.filter { it.state == BillState.MIN_PAID }.forEach { c ->
            val cost = c.leftToPay * MONTHLY_RATE
            out += Nudge(
                "card-min-${c.card.id}", "Only the minimum is paid on ${title(c)}",
                "The ${Fmt.money(c.leftToPay)} left will cost about ${Fmt.money(cost)} in interest by the next bill, and new buys stop being interest-free until it's cleared.",
                Tone.HEADS_UP, Fmt.compact(cost), NudgeAction.OpenCard(c.card.id), "Pay the rest",
            )
        }

        o.utilization?.let { u ->
            if (u > 0.3) {
                val target = o.totalOwed - o.totalLimit * 0.3
                out += Nudge(
                    "card-util", "You're using ${(u * 100).roundToLong()}% of your card limits",
                    "Under 30% looks better to lenders and helps your credit score. Paying ${Fmt.money(target)} before your next statement gets you there.",
                    if (u > 0.6) Tone.HEADS_UP else Tone.TIP, "${(u * 100).roundToLong()}%",
                )
            }
        }

        bestToSwipe(o, today)?.let { (c, days) ->
            out += Nudge(
                "card-best-${c.card.id}", "Swipe ${title(c)} for big buys",
                "Its next statement is on ${Fmt.date(c.nextStatement!!)}, so what you buy now isn't due for about $days days, the longest of your cards.",
                Tone.TIP, "${days}d", NudgeAction.OpenCard(c.card.id), "Open card",
            )
        }

        o.cards.forEach { c ->
            val last = c.lastCycleSpend ?: return@forEach
            if (c.unbilled > last * 1.15 && c.unbilled - last > 1_000) {
                val top = topPayee(c)
                out += Nudge(
                    "card-surge-${c.card.id}", "${title(c)} spending is ahead of last cycle",
                    "${Fmt.money(c.unbilled)} so far against ${Fmt.money(last)} for all of last cycle." + (top?.let { " Most went to ${it.first} (${Fmt.money(it.second)})." } ?: ""),
                    Tone.HEADS_UP, "+${(((c.unbilled - last) / last) * 100).roundToLong()}%", NudgeAction.OpenCard(c.card.id), "See spends",
                )
            }
        }

        o.cards.flatMap { c -> c.payments.filter { it.fromSms && ChronoUnit.DAYS.between(it.on, today) in 0..3 }.map { c to it } }
            .maxByOrNull { it.second.on }
            ?.let { (c, p) ->
                out += Nudge(
                    "card-paid-${c.card.id}-${p.on}", "${title(c)} got your ${Fmt.money(p.amount)}",
                    if (c.state == BillState.PAID) "The bill is paid in full. Nice, no interest this month." else "${Fmt.money(c.leftToPay)} is still left on this bill.",
                    if (c.state == BillState.PAID) Tone.WIN else Tone.HEADS_UP, null, NudgeAction.OpenCard(c.card.id), "Open card",
                )
            }

        if (o.cards.none { it.isDue }) {
            val next = o.cards.mapNotNull { c -> c.nextStatement?.let { c to it } }.minByOrNull { it.second }
            out += Nudge(
                "card-clear", "All card bills are paid",
                next?.let { "Next statement: ${title(it.first)} on ${Fmt.date(it.second)}." } ?: "Nothing is due on your cards right now.",
                Tone.WIN,
            )
        }

        o.cards.mapNotNull { c -> topPayee(c)?.let { c to it } }.maxByOrNull { it.second.second }?.let { (c, top) ->
            if (top.second >= 1_000) out += Nudge(
                "card-top-${c.card.id}", "${top.first} leads your card spends this cycle",
                "${Fmt.money(top.second)} on ${title(c)} across ${top.third} payment${if (top.third == 1) "" else "s"}.",
                Tone.TIP, Fmt.compact(top.second), NudgeAction.OpenCard(c.card.id), "See spends",
            )
        }
        return out
    }

    /** The card whose statement closed most recently: buys on it wait longest before they're due. */
    fun bestToSwipe(o: CardsOverview, today: LocalDate): Pair<CardStatus, Long>? {
        if (o.cards.size < 2) return null
        return o.cards.mapNotNull { c ->
            val next = c.nextStatement ?: return@mapNotNull null
            val gap = c.bill?.let { b -> b.statementDate?.let { ChronoUnit.DAYS.between(it, b.dueDate) } } ?: 20L
            c to (ChronoUnit.DAYS.between(today, next) + gap)
        }.filter { it.second >= 30 }.maxByOrNull { it.second }
    }

    /** Payee, total and count of this cycle's biggest card spend. */
    fun topPayee(c: CardStatus): Triple<String, Double, Int>? = c.spends.filter { it.on >= c.cycleStart && it.payee != null }
        .groupBy { it.payee!! }
        .map { (p, list) -> Triple(p, list.sumOf { it.amount }, list.size) }
        .maxByOrNull { it.second }
}
