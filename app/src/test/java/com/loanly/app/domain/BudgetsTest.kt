package com.loanly.app.domain

import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.Expense
import com.loanly.app.data.ExpenseCategory
import com.loanly.app.data.MessageKind
import com.loanly.app.data.MessageSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class BudgetsTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 10)
    private var n = 0

    private fun spend(merchant: String, amount: Double, date: LocalDate) = DetectedMessage(
        source = MessageSource.SMS, sender = "BANK", body = "UPI debit",
        receivedAt = date.atTime(13, 0).toInstant(zone).toEpochMilli(),
        kind = MessageKind.SPEND, amount = amount, merchant = merchant, category = ExpenseCategory.OTHER,
        fingerprint = "s${n++}",
    )

    private fun report(msgs: List<DetectedMessage>, day: LocalDate = today) = SpendIntel.report(msgs, day, zone)

    @Test
    fun levelsFollowSpendAndPace() {
        val near = Budgets.report(report(listOf(spend("Zomato", 2_500.0, today.minusDays(2)))), mapOf("FOOD" to 3_000.0)).lines.single()
        assertEquals(BudgetLevel.NEAR, near.level)
        assertEquals(500.0, near.left, 0.01)
        assertEquals(22, near.daysLeft)

        // 1,500 in ten days heads for 4,650: over a 3,000 budget, though only half is used.
        val pace = Budgets.report(report(listOf(spend("Zomato", 1_500.0, today.minusDays(2)))), mapOf("FOOD" to 3_000.0)).lines.single()
        assertEquals(BudgetLevel.PACE, pace.level)

        val over = Budgets.report(report(listOf(spend("Zomato", 3_200.0, today))), mapOf("FOOD" to 3_000.0, "ALL" to 50_000.0))
        assertEquals(BudgetLevel.OVER, over.lines.first().level)
        assertEquals("Zomato", over.lines.first().topPayee?.payee)
        assertEquals(BudgetLevel.ON_TRACK, over.total?.level)
    }

    @Test
    fun alertsOnceForEachLineCrossed() {
        val msgs = mutableListOf(spend("Zomato", 2_500.0, today.minusDays(2)))
        val near = Budgets.report(report(msgs), mapOf("FOOD" to 3_000.0))
        val first = Budgets.alerts(near, emptySet())
        assertEquals("80", first.single().kind)
        val sent = first.flatMap { it.ids }.toSet()
        assertTrue(Budgets.alerts(near, sent).isEmpty())

        msgs += spend("Swiggy", 800.0, today)
        val over = Budgets.report(report(msgs), mapOf("FOOD" to 3_000.0))
        assertEquals("100", Budgets.alerts(over, sent).single().kind)
    }

    @Test
    fun suggestsALittleUnderAUsualMonth() {
        val msgs = listOf(
            spend("Zomato", 4_000.0, LocalDate.of(2026, 9, 12)),
            spend("Zomato", 5_000.0, LocalDate.of(2026, 10, 12)),
            spend("Zomato", 6_000.0, LocalDate.of(2026, 11, 12)),
        )
        val s = Budgets.suggestions(report(msgs), emptySet())
        val food = s.first { it.group == SpendGroup.FOOD }
        assertEquals(5_000.0, food.usual, 0.01)
        assertEquals(4_500.0, food.amount, 0.01)
        assertEquals(Budgets.ALL, s.first().key)

        // A plan in Cash flow is the user's own number, so it wins.
        val dining = Expense(name = "Eating out", category = ExpenseCategory.DINING, amount = 3_000.0, dueDay = 1, startDate = LocalDate.of(2026, 1, 1))
        val planned = Budgets.suggestions(report(msgs), emptySet(), listOf(dining.status(today)))
        assertEquals(3_000.0, planned.first { it.group == SpendGroup.FOOD }.amount, 0.01)
        assertTrue(planned.first { it.group == SpendGroup.FOOD }.fromPlan)

        // Groups with a budget aren't suggested again.
        assertTrue(Budgets.suggestions(report(msgs), setOf("FOOD", "ALL")).isEmpty())
    }

    @Test
    fun roundsToFiguresPeoplePick() {
        assertEquals(1_300.0, Budgets.round(1_234.0), 0.01)
        assertEquals(5_000.0, Budgets.round(4_501.0), 0.01)
        assertEquals(24_000.0, Budgets.round(23_400.0), 0.01)
    }
}
