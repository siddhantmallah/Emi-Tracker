package com.loanly.app.scan

import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.Expense
import com.loanly.app.data.ExpenseCategory
import com.loanly.app.data.MessageKind
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs

data class MonthSpend(val total: Double, val count: Int, val byCategory: List<Pair<ExpenseCategory, Double>>)

/** A payee debited about the same amount in two or more months, not yet a planned expense. */
data class RecurringPayment(
    val merchant: String,
    val category: ExpenseCategory,
    val amount: Double,
    val dueDay: Int,
    val months: Int,
    val firstSeen: LocalDate,
    val autoDebit: Boolean,
)

object SpendAnalysis {
    fun month(messages: List<DetectedMessage>, month: YearMonth): MonthSpend {
        val spends = messages.filter { it.kind == MessageKind.SPEND && YearMonth.from(it.receivedOn()) == month }
        val byCategory = spends.groupBy { it.category ?: ExpenseCategory.OTHER }
            .map { (c, list) -> c to list.sumOf { it.amount ?: 0.0 } }
            .sortedByDescending { it.second }
        return MonthSpend(spends.sumOf { it.amount ?: 0.0 }, spends.size, byCategory)
    }

    fun recurring(messages: List<DetectedMessage>, expenses: List<Expense>, today: LocalDate): List<RecurringPayment> {
        val since = today.minusDays(150)
        return messages
            .filter { it.kind == MessageKind.SPEND && it.merchant != null && it.amount != null && !it.receivedOn().isBefore(since) }
            .groupBy { it.merchant!!.lowercase() }
            .mapNotNull { (_, list) ->
                val latest = list.maxBy { it.receivedAt }
                val amount = latest.amount!!
                val similar = list.filter { abs(it.amount!! - amount) <= maxOf(10.0, amount * 0.08) }
                val months = similar.map { YearMonth.from(it.receivedOn()) }.distinct().size
                val lastSeen = latest.receivedOn()
                if (months < 2 || ChronoUnit.DAYS.between(lastSeen, today) > MessageMatcher.REVIEW_WINDOW_DAYS) return@mapNotNull null
                val category = latest.category ?: ExpenseCategory.OTHER
                if (expenses.any { covers(it, latest.merchant!!, category, amount) }) return@mapNotNull null
                RecurringPayment(
                    merchant = latest.merchant!!,
                    category = category,
                    amount = amount,
                    dueDay = lastSeen.dayOfMonth,
                    months = months,
                    firstSeen = similar.minOf { it.receivedOn() },
                    autoDebit = similar.any { it.autoDebit },
                )
            }
            .sortedByDescending { it.amount }
    }

    private fun covers(e: Expense, merchant: String, category: ExpenseCategory, amount: Double): Boolean {
        val name = e.name.lowercase()
        val word = merchant.lowercase().split(' ').first()
        if (word.length >= 3 && name.contains(word)) return true
        if (name.length >= 3 && merchant.lowercase().contains(name)) return true
        return e.category == category && abs(e.amount - amount) <= amount * 0.05
    }
}
