package com.loanly.app.domain

import com.loanly.app.data.LoanType
import com.loanly.app.util.Fmt
import java.time.Instant
import java.time.LocalDate
import kotlin.math.max

/** Today's gold price, per gram of 24-karat gold, in the user's currency. */
data class GoldQuote(val perGram24k: Double, val currency: String, val at: Instant)

enum class GoldRisk { SAFE, WATCH, MARGIN_CALL, AUCTION }

/** How close a gold loan is to the lender asking for more gold, or selling it. */
data class GoldCheck(
    val status: LoanStatus,
    val grams: Double,
    val karat: Int,
    /** The pledged gold at today's price. */
    val value: Double,
    val owed: Double,
    /** Loan to value: owed / value. */
    val ltv: Double,
    /** The most a lender may lend against the gold, as a share of its value. */
    val cap: Double,
    val risk: GoldRisk,
    val quote: GoldQuote,
) {
    /** How far gold can fall before the loan crosses [cap]; 0 when it already has. */
    val dropToCap: Double get() = max(0.0, 1 - ltv / cap)

    /** What to pay back to bring the loan under [cap] again. */
    val repayToCap: Double get() = max(0.0, owed - value * cap)
}

/**
 * Watches gold loans against the gold price. When gold falls, the same loan is a bigger share of
 * the gold's value; past the lender's limit it asks for a part-payment or more gold, and if that
 * doesn't come it can auction the gold after notice.
 */
object GoldWatch {
    const val TROY_OUNCE_GRAMS = 31.1034768
    /**
     * Gold in India costs more than the world price: import duty and local premium. Lenders value
     * pledges at the Indian (IBJA) rate, so the world price is lifted by this much.
     */
    const val INDIA_PREMIUM = 0.06
    /** Within this of the limit is worth watching. */
    const val WATCH_MARGIN = 0.05
    /** Beyond this share of the gold's value, lenders move to auction. */
    const val AUCTION_LTV = 0.90
    /** A price older than this is fetched again. */
    const val STALE_HOURS = 6L

    /** From a world price per troy ounce in [currency] to a price per gram the lender would use. */
    fun perGram(ouncePrice: Double, currency: String): Double =
        ouncePrice / TROY_OUNCE_GRAMS * (if (currency == "INR") 1 + INDIA_PREMIUM else 1.0)

    /**
     * RBI's limits for gold loans, from April 2026: up to 85% of the gold's value for loans up to
     * ₹2.5 lakh, 80% up to ₹5 lakh, and 75% above. Elsewhere, 75%.
     */
    fun cap(owed: Double, india: Boolean): Double = when {
        !india -> 0.75
        owed <= 250_000 -> 0.85
        owed <= 500_000 -> 0.80
        else -> 0.75
    }

    fun check(s: LoanStatus, quote: GoldQuote?, india: Boolean): GoldCheck? {
        val loan = s.loan
        if (loan.type != LoanType.GOLD || !s.isActive || quote == null) return null
        val grams = loan.goldGrams?.takeIf { it > 0 } ?: return null
        val karat = (loan.goldKarat ?: 22).coerceIn(10, 24)
        val value = grams * karat / 24.0 * quote.perGram24k
        if (value <= 0) return null
        val owed = s.outstanding
        val ltv = owed / value
        val cap = cap(owed, india)
        val risk = when {
            ltv >= AUCTION_LTV -> GoldRisk.AUCTION
            ltv >= cap -> GoldRisk.MARGIN_CALL
            ltv >= cap - WATCH_MARGIN -> GoldRisk.WATCH
            else -> GoldRisk.SAFE
        }
        return GoldCheck(s, grams, karat, value, owed, ltv, cap, risk, quote)
    }

    fun checks(loans: List<LoanStatus>, quote: GoldQuote?, india: Boolean): List<GoldCheck> =
        loans.mapNotNull { check(it, quote, india) }.sortedByDescending { it.ltv }

    /** Gold loans with no weight entered, so they can't be watched yet. */
    fun missingWeight(loans: List<LoanStatus>): List<LoanStatus> =
        loans.filter { it.isActive && it.loan.type == LoanType.GOLD && (it.loan.goldGrams ?: 0.0) <= 0 }

    fun nudge(c: GoldCheck, today: LocalDate): Nudge? {
        val name = c.status.loan.name
        val pct = { v: Double -> "${Math.round(v * 100)}%" }
        return when (c.risk) {
            GoldRisk.SAFE -> null
            GoldRisk.WATCH -> Nudge(
                "gold-watch-${c.status.loan.id}-${today.withDayOfMonth(1)}", "$name is near the gold limit",
                "It's ${pct(c.ltv)} of your gold's value; the limit is ${pct(c.cap)}. A ${pct(c.dropToCap)} fall in gold and the lender can ask you to pay part of it.",
                Tone.HEADS_UP, figure = pct(c.ltv), action = NudgeAction.OpenLoan(c.status.loan.id), actionLabel = "See loan",
            )
            GoldRisk.MARGIN_CALL -> Nudge(
                "gold-margin-${c.status.loan.id}-$today", "$name is over the gold limit",
                "Gold has fallen: the loan is ${pct(c.ltv)} of the gold's value, past ${pct(c.cap)}. Paying ${Fmt.money(c.repayToCap)} brings it back; otherwise expect a call to top up.",
                Tone.ALERT, figure = pct(c.ltv), action = NudgeAction.OpenLoan(c.status.loan.id), actionLabel = "See loan",
            )
            GoldRisk.AUCTION -> Nudge(
                "gold-auction-${c.status.loan.id}-$today", "Your gold could be auctioned",
                "$name is ${pct(c.ltv)} of your gold's value. Pay ${Fmt.money(c.repayToCap)} or pledge more gold soon, and reply to any notice from the lender.",
                Tone.ALERT, figure = pct(c.ltv), action = NudgeAction.OpenLoan(c.status.loan.id), actionLabel = "See loan",
            )
        }
    }
}
