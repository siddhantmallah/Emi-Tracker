package com.loanly.app.scan

import com.loanly.app.data.LoanPayment
import com.loanly.app.data.LoanType
import com.loanly.app.data.MessageKind
import com.loanly.app.data.PaymentSource
import com.loanly.app.data.ReviewState
import com.loanly.app.domain.LoanStatus
import com.loanly.app.domain.status
import com.loanly.app.util.Fmt
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** A change to a loan that a message justifies. */
sealed interface LoanAction {
    val loanId: Long

    /** Tick an unticked EMI. */
    data class Tick(override val loanId: Long, val instalment: Int, val amount: Double?, val date: LocalDate) : LoanAction

    /** Upgrade an assumed tick to a confirmed one. */
    data class Confirm(override val loanId: Long, val payment: LoanPayment, val amount: Double?, val date: LocalDate) : LoanAction

    /** Remove a tick the bank says did not go through. */
    data class Untick(override val loanId: Long, val payment: LoanPayment) : LoanAction

    /** Bring the balance to what the lender quotes. [delta] > 0 lowers it. */
    data class Correct(override val loanId: Long, val delta: Double, val target: Double, val date: LocalDate) : LoanAction

    data class Prepay(override val loanId: Long, val amount: Double, val date: LocalDate) : LoanAction

    data class UpdateRate(override val loanId: Long, val rate: Double) : LoanAction
}

data class Decision(
    val state: ReviewState,
    val loanId: Long? = null,
    val action: LoanAction? = null,
    val note: String = "",
)

/**
 * Links a [ParsedMessage] to one of the user's loans and decides what to do with it.
 *
 * Aggressive by design: a confident match is applied straight away (the user can undo it),
 * a weaker one waits for review. Only recent messages raise review items, so the first scan of
 * months of history doesn't bury the user.
 */
object MessageMatcher {
    /** Messages older than this are recorded but never raise a review item or an alert. */
    const val REVIEW_WINDOW_DAYS = 45L

    /** How far before / after a due date an EMI debit may land. */
    private const val EARLY_DAYS = 25L
    private const val LATE_DAYS = 20L

    /** When the user picks the loan themselves, accept a payment this far from a due date. */
    private const val FORCED_WINDOW_DAYS = 60L

    /** A plain debit counts as an EMI when it lands this close to a due date with the exact EMI amount. */
    private const val PLAIN_DEBIT_DAYS = 4L

    /** Two messages about one payment (bank debit + lender receipt) arrive within this many days. */
    private const val SAME_PAYMENT_DAYS = 5L

    /** A late payment clears an overdue EMI up to this many days old. */
    private const val OVERDUE_CATCH_UP_DAYS = 120L

    /** A bounce notice refers to an EMI due up to this many days earlier. */
    private const val BOUNCE_AFTER_DUE_DAYS = 45L

    data class Match(val status: LoanStatus, val confident: Boolean)

    /**
     * Many EMIs only show up as a bank debit ("A/c debited with INR 38,091 as per your request",
     * "paid via UPI to SMFG India Credit") that never says EMI or loan. Turns such a spend into
     * [MessageKind.EMI_PAID] when the payee is the lender, or when the amount is exactly one
     * loan's EMI and the date is right by its due date.
     */
    fun refine(p: ParsedMessage, date: LocalDate, loans: List<LoanStatus>): ParsedMessage {
        if (p.kind != MessageKind.SPEND || p.amount == null) return p
        val active = loans.filter { it.isActive }
        val payeeLender = p.merchant?.let(Lenders::fromText)
        val byPayee = payeeLender?.let { l -> active.filter { Lenders.matches(l, "${it.loan.lender} ${it.loan.name}") } }.orEmpty()
        val payeeLoan = byPayee.singleOrNull { abs(p.amount - it.loan.emi) <= it.loan.emi * 0.05 }
        if (payeeLoan != null) return p.copy(kind = MessageKind.EMI_PAID, lender = payeeLender)
        val byAmount = active.filter { amountMatches(p.amount, it.loan.emi) }.singleOrNull() ?: return p
        if (nearestInstalment(byAmount, date, PLAIN_DEBIT_DAYS, PLAIN_DEBIT_DAYS) == null) return p
        // Keep the bank as lender: the amount alone links it, and the payee (if any) decides confidence.
        return p.copy(kind = MessageKind.EMI_PAID)
    }

    /** A payee that isn't the lender (a person, a wallet) makes an amount-only match worth a second look. */
    private fun payeeIsElsewhere(p: ParsedMessage, s: LoanStatus): Boolean {
        val payee = p.merchant ?: return false
        val lender = Lenders.fromText(payee) ?: return true
        return !Lenders.matches(lender, "${s.loan.lender} ${s.loan.name}")
    }

    fun match(p: ParsedMessage, text: String, loans: List<LoanStatus>): Match? {
        if (loans.isEmpty()) return null
        val candidates = if (p.kind == MessageKind.LOAN_CLOSED || p.kind == MessageKind.LOAN_DISBURSED) loans else loans.filter { it.isActive }
        val emiMatches = p.amount?.let { a -> candidates.filter { amountMatches(a, it.loan.emi) } }.orEmpty()
        val scored = candidates.map { s -> s to score(p, text, s, emiMatches) }.filter { it.second >= 2 }
        val best = scored.maxByOrNull { it.second } ?: return null
        if (scored.count { it.second == best.second } > 1) return null
        val exactAmount = p.amount != null && amountMatches(p.amount, best.first.loan.emi)
        return Match(best.first, best.second >= 4 || (best.second >= 3 && exactAmount))
    }

    private fun score(p: ParsedMessage, text: String, s: LoanStatus, emiMatches: List<LoanStatus>): Int {
        val loan = s.loan
        var score = 0
        if (p.accountTail != null && loan.accountTail.isNotBlank()) {
            score += if (loan.accountTail.endsWith(p.accountTail) || p.accountTail.endsWith(loan.accountTail)) 3 else -3
        }
        if (p.lender != null && Lenders.matches(p.lender, "${loan.lender} ${loan.name}")) score += 2
        if (p.amount != null) {
            when {
                amountMatches(p.amount, loan.emi) -> score += if (emiMatches.size == 1) 3 else 2
                abs(p.amount - loan.emi) <= loan.emi * 0.05 -> score += 1
            }
        }
        if (typeMentioned(loan.type, text)) score += 1
        return score
    }

    private fun amountMatches(amount: Double, emi: Double) = abs(amount - emi) <= maxOf(2.0, emi * 0.01)

    private fun typeMentioned(type: LoanType, text: String): Boolean {
        val words = when (type) {
            LoanType.HOME -> "home|housing"
            LoanType.CAR -> "car|auto|vehicle|two wheeler|bike"
            LoanType.PERSONAL -> "personal"
            LoanType.EDUCATION -> "education|student"
            LoanType.CREDIT_CARD -> "card"
            LoanType.GOLD -> "gold"
            LoanType.BUSINESS -> "business|msme"
            LoanType.CONSUMER -> "consumer|durable"
            LoanType.OTHER -> return false
        }
        return Regex("""\b(?:$words)\b""", RegexOption.IGNORE_CASE).containsMatchIn(text)
    }

    fun decide(p: ParsedMessage, text: String, date: LocalDate, today: LocalDate, loans: List<LoanStatus>): Decision {
        if (!p.kind.loanRelated || p.kind == MessageKind.LOAN_OFFER) return Decision(ReviewState.INFO)
        val recent = ChronoUnit.DAYS.between(date, today) <= REVIEW_WINDOW_DAYS
        val match = match(p, text, loans)
        if (match == null) {
            val needsLoan = recent && p.kind in setOf(MessageKind.EMI_PAID, MessageKind.EMI_MISSED, MessageKind.LOAN_DISBURSED)
            return Decision(
                if (needsLoan) ReviewState.NEW else ReviewState.INFO,
                note = if (needsLoan) "Not linked to any of your loans yet" else "",
            )
        }
        val s = match.status
        val action = actionFor(p, date, s, today, forced = false)
        val confident = match.confident && !payeeIsElsewhere(p, s)
        return when {
            action == null -> Decision(ReviewState.INFO, s.loan.id, note = infoNote(p, s))
            confident && isSafe(action) -> Decision(ReviewState.APPLIED, s.loan.id, action, describe(action, s))
            recent -> Decision(ReviewState.NEW, s.loan.id, note = suggest(action, s))
            else -> Decision(ReviewState.INFO, s.loan.id, note = "Older message")
        }
    }

    /** Ticks and unticks are applied without asking; balance and rate changes are suggested. */
    private fun isSafe(action: LoanAction) =
        action is LoanAction.Tick || action is LoanAction.Confirm || action is LoanAction.Untick

    /**
     * The change this message implies for [s], or null when the loan already agrees with it.
     * [forced] is set when the user picked the loan, which widens the EMI date window.
     */
    fun actionFor(p: ParsedMessage, date: LocalDate, s: LoanStatus, today: LocalDate, forced: Boolean): LoanAction? {
        val loan = s.loan
        return when (p.kind) {
            MessageKind.EMI_PAID -> emiPaid(p, date, s, forced)
            MessageKind.EMI_MISSED -> {
                val k = nearestInstalment(s, date, before = 3, after = BOUNCE_AFTER_DUE_DAYS) ?: return null
                val tick = s.ticks[k] ?: return null
                if (tick.source == PaymentSource.MANUAL && !forced) return null
                // A tick dated after the due date is a repayment made after the bounce: keep it.
                if (tick.source != PaymentSource.AUTO && tick.paidOn.isAfter(s.dueDate(k))) return null
                LoanAction.Untick(loan.id, tick)
            }
            MessageKind.LOAN_BALANCE -> {
                val quoted = p.balance ?: p.amount ?: return null
                // Compare with the app's balance on the day of the message, not today.
                val then = loan.status(date, s.payments.filter { !it.paidOn.isAfter(date) && (it.instalment == null || s.dueDate(it.instalment).isBefore(date)) })
                val delta = then.outstanding - quoted
                if (abs(delta) <= maxOf(100.0, then.outstanding * 0.005)) null else LoanAction.Correct(loan.id, delta, quoted, date)
            }
            MessageKind.LOAN_CLOSED -> if (s.isActive) LoanAction.Correct(loan.id, s.outstanding, 0.0, today) else null
            MessageKind.RATE_CHANGE -> p.rate?.takeIf { abs(it - loan.annualRate) >= 0.01 && it in 1.0..60.0 }
                ?.let { LoanAction.UpdateRate(loan.id, it) }
            else -> null
        }
    }

    private fun emiPaid(p: ParsedMessage, date: LocalDate, s: LoanStatus, forced: Boolean): LoanAction? {
        val loan = s.loan
        val amount = p.amount?.takeIf { !amountMatches(it, loan.emi) }
        val early = if (forced) FORCED_WINDOW_DAYS else EARLY_DAYS
        val late = if (forced) FORCED_WINDOW_DAYS else LATE_DAYS
        // Instalments in the window, nearest due date first.
        val window = (1..loan.tenureMonths)
            .map { it to ChronoUnit.DAYS.between(s.dueDate(it), date) }
            .filter { (_, diff) -> diff in -early..late }
            .sortedBy { abs(it.second) }
            .map { it.first }
        if (window.isEmpty()) {
            return if (forced && p.amount != null) LoanAction.Prepay(loan.id, p.amount, date) else null
        }
        // Bank and lender often both send a message for the same EMI: any tick from a message a
        // few days apart with the same amount is this payment, whichever instalment it went to.
        val sameAmount = p.amount ?: loan.emi
        val alreadyRecorded = s.ticks.values.any {
            it.source != PaymentSource.AUTO && it.source != PaymentSource.MANUAL &&
                abs(ChronoUnit.DAYS.between(it.paidOn, date)) <= SAME_PAYMENT_DAYS && amountMatches(s.amountOf(it), sameAmount)
        }
        if (alreadyRecorded && !forced) return null
        val nearest = window.first()
        val tick = s.ticks[nearest]
        // Lenders settle the oldest unpaid EMI first, so a payment while one is overdue clears that one.
        val oldestOverdue = (1..loan.tenureMonths).firstOrNull {
            it !in s.ticks && !s.dueDate(it).isAfter(date) && ChronoUnit.DAYS.between(s.dueDate(it), date) <= OVERDUE_CATCH_UP_DAYS
        }
        return when {
            oldestOverdue != null -> LoanAction.Tick(loan.id, oldestOverdue, amount, date)
            tick == null -> LoanAction.Tick(loan.id, nearest, amount, date)
            tick.source == PaymentSource.AUTO -> LoanAction.Confirm(loan.id, tick, amount, date)
            else -> window.firstOrNull { it !in s.ticks }?.let { LoanAction.Tick(loan.id, it, amount, date) }
        }
    }

    private fun nearestInstalment(s: LoanStatus, date: LocalDate, before: Long, after: Long): Int? =
        (1..s.loan.tenureMonths)
            .map { it to ChronoUnit.DAYS.between(s.dueDate(it), date) }
            .filter { (_, diff) -> diff in -before..after }
            .minByOrNull { abs(it.second) }
            ?.first

    fun describe(action: LoanAction, s: LoanStatus): String = when (action) {
        is LoanAction.Tick -> "Ticked EMI ${action.instalment} (${Fmt.dayMonth(s.dueDate(action.instalment))}) of ${s.loan.name}"
        is LoanAction.Confirm -> "Confirmed EMI ${action.payment.instalment} of ${s.loan.name} as paid"
        is LoanAction.Untick -> "Unticked EMI ${action.payment.instalment} of ${s.loan.name}: the bank says it wasn't paid"
        is LoanAction.Correct -> "Set ${s.loan.name} outstanding to ${Fmt.money(action.target)}"
        is LoanAction.Prepay -> "Logged a ${Fmt.money(action.amount)} prepayment on ${s.loan.name}"
        is LoanAction.UpdateRate -> "Changed ${s.loan.name} rate to ${Fmt.rate(action.rate)} from now on"
    }

    private fun suggest(action: LoanAction, s: LoanStatus): String = when (action) {
        is LoanAction.Tick -> "Looks like EMI ${action.instalment} of ${s.loan.name}"
        is LoanAction.Confirm -> "Looks like EMI ${action.payment.instalment} of ${s.loan.name}"
        is LoanAction.Untick -> "EMI ${action.payment.instalment} of ${s.loan.name} may have bounced"
        is LoanAction.Correct ->
            if (action.target == 0.0) "Lender says ${s.loan.name} is closed"
            else "Lender quotes ${Fmt.money(action.target)} outstanding; the app shows ${Fmt.money(s.outstanding)}"
        is LoanAction.Prepay -> "Looks like a prepayment on ${s.loan.name}"
        is LoanAction.UpdateRate -> "Rate changed to ${Fmt.rate(action.rate)} (the app has ${Fmt.rate(s.loan.annualRate)})"
    }

    private fun infoNote(p: ParsedMessage, s: LoanStatus): String = when (p.kind) {
        MessageKind.EMI_PAID -> "Already recorded for ${s.loan.name}"
        MessageKind.EMI_DUE -> "${s.loan.name} EMI due" + (p.dueDate?.let { " on ${Fmt.date(it)}" } ?: "")
        MessageKind.EMI_MISSED -> "${s.loan.name}: EMI not paid"
        MessageKind.LOAN_CHARGE -> "Charges on ${s.loan.name}" + (p.amount?.let { " · ${Fmt.money(it)}" } ?: "")
        else -> s.loan.name
    }
}
