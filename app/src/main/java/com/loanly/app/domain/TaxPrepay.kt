package com.loanly.app.domain

import com.loanly.app.data.LoanType
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min

enum class TaxRegime(val label: String) { OLD("Old regime"), NEW("New regime") }

/** The user's income-tax regime and the slab their last rupee of income falls in. */
data class TaxProfile(val regime: TaxRegime, val slab: Int) {
    /** Tax on one more rupee, with the 4% health and education cess. */
    val marginal: Double get() = slab / 100.0 * (1 + CESS)

    companion object {
        const val CESS = 0.04
        val SLABS = listOf(0, 5, 10, 15, 20, 25, 30)
    }
}

/** Why a loan's interest does or doesn't cut the user's tax. */
enum class TaxBreak { NONE, HOME_24B, HOME_ABOVE_CAP, HOME_NEW_REGIME, EDUCATION_80E, EDUCATION_EXPIRED, EDUCATION_NEW_REGIME }

/** One loan's real cost after tax: what a rupee prepaid into it actually earns. */
data class PrepayOption(
    val status: LoanStatus,
    val rate: Double,
    /** The rate after the tax the interest saves is taken away. */
    val afterTax: Double,
    val taxBreak: TaxBreak,
    /** Interest over the next twelve months at the current EMI. */
    val yearInterest: Double,
) {
    /** Net first-year gain from prepaying [amount] into this loan. */
    fun firstYearGain(amount: Double): Double = min(amount, status.outstanding) * afterTax / 100
}

/**
 * Which loan to prepay first, once tax is counted. In India's old regime, home-loan interest on a
 * home you live in is deductible up to ₹2 lakh a year (section 24(b)) and education-loan interest
 * fully for eight years (80E). Prepaying a loan whose interest cuts your tax saves less than its
 * rate suggests, so a 9% home loan can cost less than an 8.5% car loan. The new regime allows
 * neither for most people.
 */
object TaxPrepay {
    const val HOME_INTEREST_CAP = 200_000.0
    const val EDUCATION_YEARS = 8L
    /** A typical fixed deposit, to show what the money would earn instead. */
    const val FD_RATE = 7.0

    fun yearInterest(s: LoanStatus): Double {
        var b = s.outstanding
        val r = LoanMath.monthlyRate(s.loan.annualRate)
        var total = 0.0
        repeat(12) {
            if (b <= LoanMath.SETTLED) return total
            val i = b * r
            total += i
            b += i - min(s.loan.emi, b + i)
        }
        return total
    }

    fun options(loans: List<LoanStatus>, tax: TaxProfile, today: LocalDate): List<PrepayOption> {
        val active = loans.filter { it.isActive && it.outstanding > LoanMath.SETTLED }
        val interest = active.associate { it.loan.id to yearInterest(it) }
        // The ₹2 lakh cap is shared by every home loan.
        val homeInterest = active.filter { it.loan.type == LoanType.HOME }.sumOf { interest[it.loan.id] ?: 0.0 }
        return active.map { s ->
            val why = when (s.loan.type) {
                LoanType.HOME -> when {
                    tax.regime == TaxRegime.NEW -> TaxBreak.HOME_NEW_REGIME
                    homeInterest > HOME_INTEREST_CAP -> TaxBreak.HOME_ABOVE_CAP
                    else -> TaxBreak.HOME_24B
                }
                LoanType.EDUCATION -> when {
                    tax.regime == TaxRegime.NEW -> TaxBreak.EDUCATION_NEW_REGIME
                    today.isAfter(s.loan.startDate.plusYears(EDUCATION_YEARS)) -> TaxBreak.EDUCATION_EXPIRED
                    else -> TaxBreak.EDUCATION_80E
                }
                else -> TaxBreak.NONE
            }
            val shielded = why == TaxBreak.HOME_24B || why == TaxBreak.EDUCATION_80E
            val rate = s.loan.annualRate
            PrepayOption(s, rate, if (shielded) rate * (1 - tax.marginal) else rate, why, interest[s.loan.id] ?: 0.0)
        }.sortedWith(compareByDescending<PrepayOption> { it.afterTax }.thenBy { it.status.outstanding })
    }

    /** What a fixed deposit pays after tax at the user's slab. */
    fun fdAfterTax(tax: TaxProfile): Double = FD_RATE * (1 - tax.marginal)

    /** The tax rule behind a loan's after-tax rate, in a sentence. */
    fun explain(o: PrepayOption, tax: TaxProfile): String = when (o.taxBreak) {
        TaxBreak.NONE -> "No tax break on this loan's interest, so every rupee prepaid saves the full ${pct(o.rate)}."
        TaxBreak.HOME_24B -> "Its interest cuts your tax under section 24(b), so prepaying saves ${pct(o.rate)} minus the ${pct(tax.marginal * 100)} tax you'd lose: ${pct(o.afterTax)}."
        TaxBreak.HOME_ABOVE_CAP -> "Your home-loan interest is above the ₹2 lakh you can deduct, so the next rupee prepaid loses no tax break and saves the full ${pct(o.rate)}."
        TaxBreak.HOME_NEW_REGIME -> "The new regime gives no deduction for a home you live in, so prepaying saves the full ${pct(o.rate)}."
        TaxBreak.EDUCATION_80E -> "Its interest is fully deductible under 80E until ${o.status.loan.startDate.plusYears(EDUCATION_YEARS).year}, so prepaying saves only ${pct(o.afterTax)}."
        TaxBreak.EDUCATION_EXPIRED -> "The eight years of 80E deduction are over, so prepaying saves the full ${pct(o.rate)}."
        TaxBreak.EDUCATION_NEW_REGIME -> "The new regime has no 80E deduction, so prepaying saves the full ${pct(o.rate)}."
    }

    private fun pct(v: Double) = "%.1f%%".format(max(0.0, v)).replace(".0%", "%")
}
