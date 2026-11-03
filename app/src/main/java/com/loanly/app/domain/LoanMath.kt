package com.loanly.app.domain

import java.time.YearMonth
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Reducing-balance amortisation math. Rates are annual percentages (9.5 = 9.5% p.a.). */
object LoanMath {
    const val MAX_MONTHS = 600

    /** Balances below this are treated as settled (rounding noise). */
    const val SETTLED = 0.5

    fun monthlyRate(annualRate: Double): Double = annualRate / 1200.0

    fun emi(principal: Double, annualRate: Double, months: Int): Double {
        if (months <= 0 || principal <= 0) return 0.0
        val r = monthlyRate(annualRate)
        if (r == 0.0) return principal / months
        val f = (1 + r).pow(months)
        return principal * r * f / (f - 1)
    }

    /** Scheduled balance after [paidMonths] regular EMIs. */
    fun balanceAfter(principal: Double, annualRate: Double, emi: Double, paidMonths: Int): Double {
        val r = monthlyRate(annualRate)
        if (r == 0.0) return max(0.0, principal - emi * paidMonths)
        val f = (1 + r).pow(paidMonths)
        return max(0.0, principal * f - emi * (f - 1) / r)
    }

    data class Payoff(
        val months: Int,
        val totalInterest: Double,
        val totalPaid: Double,
        /** false when the payment never covers the interest. */
        val closes: Boolean,
    )

    /**
     * Month-by-month payoff of [balance].
     *
     * @param lumpSum one-time prepayment made right now.
     * @param extraMonthly paid on top of the EMI every month.
     * @param annualStepUpPct EMI is raised by this % every 12 months.
     * @param extraEmiEveryYear one additional (original) EMI paid every 12th month.
     */
    fun simulate(
        balance: Double,
        annualRate: Double,
        emi: Double,
        lumpSum: Double = 0.0,
        extraMonthly: Double = 0.0,
        annualStepUpPct: Double = 0.0,
        extraEmiEveryYear: Boolean = false,
    ): Payoff {
        val r = monthlyRate(annualRate)
        val prepaid = min(max(lumpSum, 0.0), max(balance, 0.0))
        var b = max(balance, 0.0) - prepaid
        var paid = prepaid
        var interest = 0.0
        var currentEmi = emi
        var month = 0
        while (b > SETTLED && month < MAX_MONTHS) {
            month++
            if (annualStepUpPct > 0 && month > 1 && (month - 1) % 12 == 0) {
                currentEmi *= 1 + annualStepUpPct / 100
            }
            val i = b * r
            interest += i
            var pay = currentEmi + extraMonthly
            if (extraEmiEveryYear && month % 12 == 0) pay += emi
            pay = min(pay, b + i)
            b = b + i - pay
            paid += pay
        }
        return Payoff(month, interest, paid, b <= SETTLED)
    }

    data class YearRow(val year: Int, val principal: Double, val interest: Double, val closingBalance: Double)

    /** Calendar-year split of principal vs interest from [firstMonth] onwards. */
    fun yearlySchedule(balance: Double, annualRate: Double, emi: Double, firstMonth: YearMonth): List<YearRow> {
        val r = monthlyRate(annualRate)
        val rows = mutableListOf<YearRow>()
        var b = balance
        var m = 0
        var year = firstMonth.year
        var p = 0.0
        var i = 0.0
        while (b > SETTLED && m < MAX_MONTHS) {
            val ym = firstMonth.plusMonths(m.toLong())
            if (ym.year != year) {
                rows += YearRow(year, p, i, b)
                year = ym.year
                p = 0.0
                i = 0.0
            }
            val interest = b * r
            val pay = min(emi, b + interest)
            i += interest
            p += pay - interest
            b = b + interest - pay
            m++
        }
        if (p > 0 || i > 0) rows += YearRow(year, p, i, max(b, 0.0))
        return rows
    }
}
