package com.loanly.app.domain

import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.Expense
import com.loanly.app.data.ExpenseCategory
import com.loanly.app.data.Frequency
import com.loanly.app.data.MessageKind
import com.loanly.app.scan.receivedOn
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** A once-a-year payment from last year that is due again soon. */
data class AnnualBill(
    val name: String,
    val category: ExpenseCategory,
    val amount: Double,
    val lastPaid: LocalDate,
    val expected: LocalDate,
    val messageId: Long,
) {
    fun daysAway(today: LocalDate): Long = ChronoUnit.DAYS.between(today, expected)

    /** What to put aside each week from now so the money is there on the day. */
    fun perWeek(today: LocalDate): Double = amount / (daysAway(today) / 7.0).coerceAtLeast(1.0)

    /** The bill as a yearly expense, for the user to check and save. */
    fun toExpense(): Expense = Expense(
        name = name, category = category, amount = amount, frequency = Frequency.YEARLY,
        dueDay = expected.dayOfMonth, startDate = expected,
    )
}

/**
 * Insurance renewals, school fees, memberships and taxes come once a year and catch people out.
 * Last year's bank messages already show them: this finds the ones due again in the next weeks.
 */
object AnnualBills {
    /** How far ahead to warn. */
    const val LOOKAHEAD_DAYS = 60L
    /** Smaller one-off payments aren't worth planning for. */
    private const val MIN_AMOUNT = 1_500.0
    /** Paid again this recently, at about the same amount: already renewed. */
    private const val RENEWED_DAYS = 75L
    /** A payee paid more often than this in a year is a regular, not a yearly bill. */
    private const val MAX_A_YEAR = 2

    private val YEARLY = Regex(
        """premium|\bpolicy\b|insurance|\blic\b|renewal|\bannual\b|\byearly\b|membership|""" +
            """school|tuition|college|universit|admission|term fee|property tax|house tax|municipal|road tax""",
        RegexOption.IGNORE_CASE,
    )
    private val LIKELY_YEARLY = setOf(ExpenseCategory.INSURANCE, ExpenseCategory.EDUCATION)

    fun upcoming(
        messages: List<DetectedMessage>,
        expenses: List<Expense>,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<AnnualBill> {
        val spends = messages.filter { it.kind == MessageKind.SPEND && (it.amount ?: 0.0) >= MIN_AMOUNT }
            .map { it to it.receivedOn(zone) }
        val yearAgo = today.minusYears(1)
        return spends
            .filter { (m, on) ->
                val next = on.plusYears(1)
                !next.isBefore(today) && !next.isAfter(today.plusDays(LOOKAHEAD_DAYS)) &&
                    (YEARLY.containsMatchIn(m.body) || m.category in LIKELY_YEARLY)
            }
            .mapNotNull { (m, on) ->
                val key = payee(m)
                val sameYear = spends.filter { (o, d) -> payee(o) == key && d.isAfter(yearAgo.minusDays(30)) && !d.isAfter(today) }
                // A regular payee (monthly premium, weekly tuition) is not a yearly bill.
                if (sameYear.size > MAX_A_YEAR) return@mapNotNull null
                // Already paid again, at about the same amount.
                val amount = m.amount!!
                if (sameYear.any { (o, d) -> o.id != m.id && ChronoUnit.DAYS.between(d, today) <= RENEWED_DAYS && abs(o.amount!! - amount) <= amount * 0.3 }) return@mapNotNull null
                AnnualBill(name(m), m.category ?: categoryOf(m.body), amount, on, on.plusYears(1), m.id)
            }
            // Bills the user already tracks as yearly expenses are covered.
            .filter { b -> expenses.none { e -> e.frequency != Frequency.MONTHLY && (e.category == b.category && abs(e.amount - b.amount) <= b.amount * 0.4 || e.name.equals(b.name, true)) } }
            .distinctBy { payeeKey(it.name) to it.expected.month }
            .sortedBy { it.expected }
    }

    private fun payee(m: DetectedMessage): String = payeeKey(m.merchant ?: name(m))

    private fun payeeKey(name: String) = name.lowercase().filter(Char::isLetterOrDigit)

    private fun name(m: DetectedMessage): String = m.merchant?.takeIf { it.isNotBlank() } ?: when (categoryOf(m.body)) {
        ExpenseCategory.INSURANCE -> "Insurance premium"
        ExpenseCategory.EDUCATION -> "School fees"
        ExpenseCategory.UTILITIES -> "Property tax"
        else -> "Yearly payment"
    }

    private fun categoryOf(text: String): ExpenseCategory {
        val t = text.lowercase()
        return when {
            listOf("premium", "policy", "insurance", "lic ").any { it in t } -> ExpenseCategory.INSURANCE
            listOf("school", "tuition", "college", "universit", "admission", "term fee").any { it in t } -> ExpenseCategory.EDUCATION
            listOf("property tax", "house tax", "municipal").any { it in t } -> ExpenseCategory.UTILITIES
            listOf("membership").any { it in t } -> ExpenseCategory.PERSONAL_CARE
            else -> ExpenseCategory.OTHER
        }
    }
}
