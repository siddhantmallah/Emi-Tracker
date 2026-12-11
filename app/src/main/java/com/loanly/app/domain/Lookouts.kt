package com.loanly.app.domain

import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.LentMoney
import com.loanly.app.data.Region
import com.loanly.app.util.Fmt
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Everything the watchers found, worked out once per data change. */
data class Lookout(
    val creeps: List<TenureCreep>,
    val closures: List<ClosurePlan>,
    val fees: FeeReport,
    val annual: List<AnnualBill>,
    val statementTips: List<CardInsights.StatementTip>,
    val waivers: List<FeeWaiver> = emptyList(),
    val salary: SalaryDelay? = null,
    val subscriptions: SubscriptionReport = SubscriptionReport(emptyList()),
    val lent: List<LentMoney> = emptyList(),
    val gold: List<GoldCheck> = emptyList(),
)

/**
 * Watchers that look for money slipping away unnoticed: a loan whose tenure grew, fees the bank
 * took, last year's once-a-year bills, a card about to report high usage, and the loose ends
 * after a loan closes. Everything runs on the phone from the user's own messages and loans.
 */
object Lookouts {
    fun find(
        s: FinanceSummary,
        messages: List<DetectedMessage>,
        cards: CardsOverview?,
        closureDone: Set<String>,
        india: Boolean,
        today: LocalDate,
        lent: List<LentMoney> = emptyList(),
        gold: GoldQuote? = null,
        guard: BounceGuardReport? = null,
    ): Lookout {
        val fees = FeeFinder.report(messages, today)
        return Lookout(
            creeps = TenureWatch.all(s.loans, messages, today),
            closures = LoanClosure.plans(s.loans, closureDone, today, india).filter { it.left.isNotEmpty() },
            fees = fees,
            annual = AnnualBills.upcoming(messages, s.expenses.map { it.expense }, today),
            statementTips = cards?.let { CardInsights.statementTips(it, today) }.orEmpty(),
            waivers = CardFees.waivers(cards, fees, today),
            salary = SalaryWatch.check(s, messages, cards?.let { CardTracker.dues(it, today) }.orEmpty(), guard, today),
            subscriptions = Subscriptions.report(messages, today),
            lent = lent,
            gold = GoldWatch.checks(s.loans, gold, india),
        )
    }

    /** The findings as nudges, the most costly first. */
    fun nudges(l: Lookout, today: LocalDate): List<Nudge> {
        val out = mutableListOf<Nudge>()
        l.gold.filter { it.risk >= GoldRisk.MARGIN_CALL }.forEach { c -> GoldWatch.nudge(c, today)?.let(out::add) }
        l.salary?.let { out += SalaryWatch.nudge(it) }
        l.gold.filter { it.risk == GoldRisk.WATCH }.forEach { c -> GoldWatch.nudge(c, today)?.let(out::add) }
        // Only creep the messages prove; a mismatch in the app's own figures shows on the loan page.
        l.creeps.filter { it.evidence != RateEvidence.NONE }.forEach { out += creepNudge(it) }
        l.closures.forEach { p -> out += closureNudge(p, today) }
        l.statementTips.forEach { t ->
            out += Nudge(
                "lookout-statement-${t.card.card.id}", "Pay ${Fmt.compact(t.pay)} on ${CardTracker.cardTitle(t.card.card)} by ${Fmt.date(t.payBy)}",
                "Its statement on ${Fmt.date(t.statement)} reports your usage to the credit bureaus. Paying this first shows ${Fmt.pct(t.usageAfter)} instead of ${Fmt.pct(t.usageNow)}.",
                Tone.TIP, "${Fmt.pct(t.usageNow)}→${Fmt.pct(t.usageAfter)}", NudgeAction.OpenCard(t.card.card.id), "Open card",
            )
        }
        l.waivers.forEach { w -> CardFees.nudge(w, today)?.let(out::add) }
        out += Subscriptions.nudges(l.subscriptions, today)
        l.annual.forEach { b ->
            val days = b.daysAway(today)
            out += Nudge(
                "lookout-annual-${b.messageId}", "${b.name}: about ${Fmt.money(b.amount)} due ${if (days <= 1) "now" else "in ${Fmt.plural(days, "day")}"}",
                "You paid it on ${Fmt.date(b.lastPaid)} last year. Setting aside ${Fmt.money(b.perWeek(today))} a week covers it.",
                Tone.HEADS_UP, Fmt.compact(b.amount), NudgeAction.AddYearlyBill(b), "Add as yearly bill",
            )
        }
        if (l.fees.total > 0) {
            val ask = l.fees.askable
            val which = when {
                ask.size == 1 && l.fees.fees.size == 1 -> "A charge like this is"
                ask.size == 1 -> "One of these charges is"
                else -> "${ask.size} of these charges are"
            }
            out += Nudge(
                "lookout-fees", "You paid ${Fmt.money(l.fees.total)} in bank fees this year",
                if (ask.isNotEmpty()) "$which often refunded if you ask. Budgee has the request written for you."
                else "Late fees, minimum-balance charges and markups, from your bank messages.",
                if (ask.isNotEmpty()) Tone.HEADS_UP else Tone.TIP, Fmt.compact(l.fees.total), NudgeAction.OpenFees, "See fees",
            )
        }
        out += Lending.nudges(l.lent, today)
        return out
    }

    fun creepNudge(c: TenureCreep): Nudge {
        val loan = c.status.loan
        val why = when (c.evidence) {
            RateEvidence.BANK_MESSAGE -> "${loan.lender.ifBlank { "Your lender" }} moved the rate to ${Fmt.rate(c.rate)} and kept the EMI."
            RateEvidence.BALANCE_TREND -> "The balances ${loan.lender.ifBlank { "your lender" }} sends fall as if the rate is about ${Fmt.rate(c.rate)}, not ${Fmt.rate(loan.annualRate)}."
            RateEvidence.NONE -> "At ${Fmt.money(loan.emi)} a month the loan runs past its tenure."
        }
        return if (c.neverCloses) {
            Nudge(
                "lookout-creep-${loan.id}", "${loan.name}: the EMI no longer covers the interest",
                "$why The balance won't go down. Raising the EMI to ${Fmt.money(c.emiForPlannedEnd)} still closes it on ${Fmt.monthYear(c.plannedEnd)}.",
                Tone.ALERT, "∞", NudgeAction.OpenLoan(loan.id), "See the fix",
            )
        } else {
            Nudge(
                "lookout-creep-${loan.id}", "${loan.name} got ${Fmt.plural(c.extraMonths!!, "month")} longer",
                "$why It now ends in ${Fmt.monthYear(c.projectedEnd!!)}, not ${Fmt.monthYear(c.plannedEnd)}. Paying ${Fmt.money(c.emiRise)} more a month keeps the old date and saves ${Fmt.money(c.interestSaved ?: 0.0)}.",
                Tone.ALERT, "+${c.extraMonths}mo", NudgeAction.OpenLoan(loan.id), "See the fix",
            )
        }
    }

    private fun closureNudge(p: ClosurePlan, today: LocalDate): Nudge {
        val loan = p.status.loan
        val late = p.papersLate(today)
        val next = p.next!!
        return when {
            late > 0 && Fmt.region == Region.INDIA -> Nudge(
                "lookout-closure-${loan.id}", "${loan.lender.ifBlank { "The lender" }} is ${Fmt.plural(late, "day")} late with your property papers",
                "RBI rules say they owe you ${Fmt.money(LoanClosure.LATE_PAPERS_PER_DAY)} for each day past 30. That's ${Fmt.money(late * LoanClosure.LATE_PAPERS_PER_DAY)} so far.",
                Tone.ALERT, Fmt.compact(late * LoanClosure.LATE_PAPERS_PER_DAY), NudgeAction.OpenLoan(loan.id), "Checklist",
            )
            p.closed -> Nudge(
                "lookout-closure-${loan.id}", "${loan.name} is closed: ${Fmt.plural(p.left.size, "step")} left",
                "Next: ${next.step.title.replaceFirstChar { it.lowercase() }}" + (next.dueOn?.let { if (it.isAfter(today)) " by ${Fmt.date(it)}." else "." } ?: "."),
                Tone.HEADS_UP, "${p.left.size}", NudgeAction.OpenLoan(loan.id), "Checklist",
            )
            else -> Nudge(
                "lookout-closure-${loan.id}", "${loan.name} ends in ${Fmt.plural(ChronoUnit.DAYS.between(today, p.endsOn).coerceAtLeast(0), "day")}",
                "Here's what to collect and cancel once the last EMI goes, so nothing is left hanging.",
                Tone.WIN, null, NudgeAction.OpenLoan(loan.id), "Checklist",
            )
        }
    }
}
