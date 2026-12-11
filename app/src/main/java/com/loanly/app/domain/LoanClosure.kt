package com.loanly.app.domain

import com.loanly.app.data.LoanType
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * What to do when a loan ends. [daysAfter] is when it should be done by, counted from the last
 * EMI; null when there is no deadline.
 */
enum class ClosureStep(val title: String, val daysAfter: Long?) {
    NOC("Get the closure letter (NOC)", 0),
    MANDATE("Stop the auto-debit", 0),
    PROPERTY_PAPERS("Collect your original property papers", 30),
    PROPERTY_CHARGE("Get the charge on your property removed", 30),
    VEHICLE_RC("Remove the bank's name from your RC", 90),
    VEHICLE_INSURANCE("Update your vehicle insurance", null),
    GOLD("Collect your gold", 0),
    CREDIT_REPORT("Check your credit report", 45),
}

data class ClosureItem(val step: ClosureStep, val detail: String, val dueOn: LocalDate?, val done: Boolean)

/** The checklist for a loan that has just closed, or is about to. */
data class ClosurePlan(
    val status: LoanStatus,
    /** The day of the last EMI: past once the loan has closed, ahead while it is closing. */
    val endsOn: LocalDate,
    val closed: Boolean,
    val items: List<ClosureItem>,
) {
    val left: List<ClosureItem> get() = items.filter { !it.done }
    val next: ClosureItem? get() = left.minByOrNull { it.dueOn ?: LocalDate.MAX }

    /** Days the lender is late returning property papers; 0 while it is still in time. */
    fun papersLate(today: LocalDate): Long = items.firstOrNull { it.step == ClosureStep.PROPERTY_PAPERS && !it.done }?.dueOn
        ?.let { ChronoUnit.DAYS.between(it, today).coerceAtLeast(0) } ?: 0
}

object LoanClosure {
    /** The checklist shows this many days after closing, then steps aside. */
    const val SHOW_FOR_DAYS = 180L
    /** And from this many EMIs before the last one. */
    const val EMIS_BEFORE = 2
    /** What a lender owes for each day it is late returning property papers (RBI, from December 2023). */
    const val LATE_PAPERS_PER_DAY = 5_000.0

    /** Saved as "loanId|STEP" in settings. */
    fun key(loanId: Long, step: ClosureStep) = "$loanId|${step.name}"

    fun plan(s: LoanStatus, done: Set<String>, today: LocalDate, india: Boolean): ClosurePlan? {
        val end = s.closureDate ?: return null
        val closing = !s.isClosed && (s.monthsToClose ?: Int.MAX_VALUE) <= EMIS_BEFORE
        val recentlyClosed = s.isClosed && !end.isAfter(today) && ChronoUnit.DAYS.between(end, today) <= SHOW_FOR_DAYS
        if (!closing && !recentlyClosed) return null
        val lender = s.loan.lender.ifBlank { "the lender" }
        val items = steps(s.loan.type).map { step ->
            ClosureItem(step, detail(step, lender, india), step.daysAfter?.let { end.plusDays(it) }, key(s.loan.id, step) in done)
        }
        return ClosurePlan(s, end, s.isClosed, items)
    }

    fun plans(loans: List<LoanStatus>, done: Set<String>, today: LocalDate, india: Boolean): List<ClosurePlan> =
        loans.mapNotNull { plan(it, done, today, india) }

    private fun steps(type: LoanType): List<ClosureStep> = buildList {
        add(ClosureStep.NOC)
        add(ClosureStep.MANDATE)
        when (type) {
            LoanType.HOME, LoanType.BUSINESS -> {
                add(ClosureStep.PROPERTY_PAPERS)
                add(ClosureStep.PROPERTY_CHARGE)
            }
            LoanType.CAR -> {
                add(ClosureStep.VEHICLE_RC)
                add(ClosureStep.VEHICLE_INSURANCE)
            }
            LoanType.GOLD -> add(ClosureStep.GOLD)
            else -> Unit
        }
        add(ClosureStep.CREDIT_REPORT)
    }

    private fun detail(step: ClosureStep, lender: String, india: Boolean): String = when (step) {
        ClosureStep.NOC -> "Ask $lender for the No Objection Certificate and a final statement showing a zero balance. Keep both for good."
        ClosureStep.MANDATE -> "Ask $lender to cancel the EMI mandate (NACH or ECS), or cancel it in your bank's app, so nothing more is taken."
        ClosureStep.PROPERTY_PAPERS ->
            if (india) "RBI rules say the lender must hand back your original papers within 30 days of the last payment, or pay you ₹5,000 for each day it is late."
            else "Ask $lender to return the original title deeds and papers you gave them."
        ClosureStep.PROPERTY_CHARGE ->
            if (india) "Ask $lender to remove its charge from CERSAI and send you proof. If your mortgage was a registered deed, get a release deed registered too."
            else "Ask $lender to release its charge on the property and send you proof."
        ClosureStep.VEHICLE_RC ->
            if (india) "With the NOC and Form 35 from $lender, apply at your RTO or on the Parivahan website to remove the hypothecation. The NOC is usually valid for 90 days."
            else "Ask $lender to release its lien so the vehicle's papers show you as the only owner."
        ClosureStep.VEHICLE_INSURANCE -> "Ask your insurer to remove $lender's name from the policy, so a claim is paid to you."
        ClosureStep.GOLD -> "Check every piece and its weight against your pledge receipt before you sign for it."
        ClosureStep.CREDIT_REPORT -> "Lenders report a closure in about 30 to 45 days. Check your credit report shows the loan as Closed, not Settled."
    }
}
