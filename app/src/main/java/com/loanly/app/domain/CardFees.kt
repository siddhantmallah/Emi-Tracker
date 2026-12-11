package com.loanly.app.domain

import com.loanly.app.data.CreditCard
import com.loanly.app.scan.CardCatalog
import com.loanly.app.scan.CardModel
import com.loanly.app.util.Fmt
import com.loanly.app.util.MonthDays
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.max

/** A card's yearly fee and the spend that waives it: the user's own figures, else the catalog's. */
data class FeeTerms(val fee: Double?, val waiverSpend: Double?, val fromCatalog: Boolean) {
    val known: Boolean get() = fee != null
    val free: Boolean get() = fee == 0.0
}

/** How far a card is from the spend that waives this year's fee. */
data class FeeWaiver(
    val status: CardStatus,
    val fee: Double,
    val target: Double,
    /** The day the fee is charged: the end of the card year. */
    val feeDate: LocalDate,
    val yearStart: LocalDate,
    /** Card spends Budgee read from the issuer's messages since [yearStart]. */
    val spent: Double,
    val fromCatalog: Boolean,
) {
    val left: Double get() = max(0.0, target - spent)
    val reached: Boolean get() = left < 1
    fun daysLeft(today: LocalDate): Long = ChronoUnit.DAYS.between(today, feeDate).coerceAtLeast(0)

    /** What has to go on the card each month from now to reach the target in time. */
    fun perMonthNeeded(today: LocalDate): Double = left / max(1.0, daysLeft(today) / 30.44)

    /** What the card has averaged a month this card year. */
    fun perMonthSoFar(today: LocalDate): Double = spent / max(1.0, ChronoUnit.DAYS.between(yearStart, today) / 30.44)

    /** At the pace so far, the target is reached before the fee date. */
    fun onTrack(today: LocalDate): Boolean = reached || perMonthSoFar(today) >= perMonthNeeded(today)

    /**
     * Reaching the target would take far more than the card usually sees: spending to chase it
     * costs more than the fee, so the better move is asking for a waiver or a free card.
     */
    fun outOfReach(today: LocalDate): Boolean = !reached && perMonthNeeded(today) > max(perMonthSoFar(today), 1.0) * CardFees.OUT_OF_REACH
}

/**
 * Card annual fees: the usual fee and waiver for well-known cards, and how much more spend this
 * card year waives the next fee.
 */
object CardFees {
    /** Waivers are worth mentioning in the last months of the card year. */
    const val SHOW_WITHIN_DAYS = 100L
    /** Needing more than this many times the usual monthly spend is out of reach. */
    const val OUT_OF_REACH = 2.5

    fun model(card: CreditCard): CardModel? {
        val issuer = CardTracker.issuerKey(card.issuer)
        return CardCatalog.models.firstOrNull { m ->
            m.name.equals(card.name.trim(), ignoreCase = true) && CardTracker.issuerKey(m.issuer).equals(issuer, ignoreCase = true)
        } ?: card.name.takeIf { it.isNotBlank() }?.let { CardCatalog.find("${card.issuer} ${card.name}") }
            ?.takeIf { CardTracker.issuerKey(it.issuer).equals(issuer, ignoreCase = true) }
    }

    fun terms(card: CreditCard): FeeTerms {
        val m = model(card)
        val ownFee = card.annualFee
        return FeeTerms(
            fee = ownFee ?: m?.fee,
            // A user-set fee without a waiver means none; otherwise the catalog's.
            waiverSpend = card.feeWaiverSpend ?: if (ownFee == null) m?.waiverSpend else null,
            fromCatalog = ownFee == null && m?.fee != null,
        )
    }

    /**
     * The next fee date: the card's fee month (the user's, or the month an annual fee was last
     * charged on it), on the statement day.
     */
    fun feeDate(card: CreditCard, chargedOn: LocalDate?, today: LocalDate): LocalDate? {
        val month = card.feeMonth ?: chargedOn?.monthValue ?: return null
        val day = card.statementDay ?: chargedOn?.dayOfMonth ?: 1
        var d = MonthDays.dayIn(today.withMonth(month), day)
        if (!d.isAfter(today)) d = MonthDays.dayIn(today.plusYears(1).withMonth(month), day)
        return d
    }

    /** The last annual fee charged on [card], from the fees found in bank messages. */
    fun lastCharged(card: CreditCard, fees: FeeReport?): LocalDate? = fees?.fees
        ?.filter { it.type == FeeType.ANNUAL_FEE && it.onCard && card.last4.isNotBlank() && it.tail == card.last4 }
        ?.maxOfOrNull { it.on }

    fun waiver(s: CardStatus, fees: FeeReport?, today: LocalDate): FeeWaiver? {
        val t = terms(s.card)
        val fee = t.fee?.takeIf { it > 0 } ?: return null
        val target = t.waiverSpend?.takeIf { it > 0 } ?: return null
        val due = feeDate(s.card, lastCharged(s.card, fees), today) ?: return null
        val start = due.minusYears(1)
        val spent = s.spends.filter { it.on > start && !it.on.isAfter(today) }.sumOf { it.amount }
        return FeeWaiver(s, fee, target, due, start, spent, t.fromCatalog)
    }

    fun waivers(o: CardsOverview?, fees: FeeReport?, today: LocalDate): List<FeeWaiver> =
        o?.cards.orEmpty().mapNotNull { waiver(it, fees, today) }.sortedBy { it.feeDate }

    fun nudge(w: FeeWaiver, today: LocalDate): Nudge? {
        val days = w.daysLeft(today)
        if (days > SHOW_WITHIN_DAYS) return null
        val card = CardTracker.cardTitle(w.status.card)
        val by = Fmt.monthYear(w.feeDate)
        val key = "card-fee-${w.status.card.id}-${w.feeDate}"
        return when {
            w.reached -> Nudge(
                key, "$card's fee is waived", "You've put ${Fmt.compact(w.spent)} on it this card year, past the ${Fmt.compact(w.target)} that waives the ${Fmt.money(w.fee)} fee. Check it's reversed if it's still charged.",
                Tone.WIN, figure = Fmt.compact(w.fee), action = NudgeAction.OpenCard(w.status.card.id), actionLabel = "See card",
            )
            w.outOfReach(today) -> Nudge(
                key, "Ask to waive $card's ${Fmt.money(w.fee)} fee",
                "The waiver needs ${Fmt.compact(w.left)} more by $by: about ${Fmt.compact(w.perMonthNeeded(today))} a month, far above your usual. Don't spend for it; ask the bank for a waiver or a lifetime-free version.",
                Tone.HEADS_UP, figure = Fmt.compact(w.fee), action = NudgeAction.OpenCard(w.status.card.id), actionLabel = "See card",
            )
            else -> Nudge(
                key, "Spend ${Fmt.compact(w.left)} more on $card by $by",
                "That waives the ${Fmt.money(w.fee)} annual fee. ${if (w.onTrack(today)) "At your usual pace you'll get there." else "About ${Fmt.compact(w.perMonthNeeded(today))} a month: move spends you'd make anyway, not extra ones."}",
                Tone.TIP, figure = Fmt.compact(w.left), action = NudgeAction.OpenCard(w.status.card.id), actionLabel = "See card",
            )
        }
    }
}
