package com.loanly.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class NotifyRulesTest {
    private val day = LocalDate.of(2026, 12, 10)
    private fun due(days: Long, loan: Boolean = true) =
        DueItem("Kotak Prime", "EMI", 12_000.0, day.plusDays(days), days, loan, refId = 7, instalment = if (loan) 14 else null)

    @Test fun eachStageSentOnce() {
        val soon = NotifyRules.dues(listOf(due(2)), emptySet()).single()
        assertTrue(soon.key.endsWith("|soon"))
        assertTrue(NotifyRules.dues(listOf(due(2)), setOf(soon.key)).isEmpty())
        // A day later it's still "soon": no second buzz.
        assertTrue(NotifyRules.dues(listOf(due(1).copy(date = day.plusDays(2))), setOf(soon.key)).isEmpty())
        val today = NotifyRules.dues(listOf(due(0).copy(date = day.plusDays(2))), setOf(soon.key)).single()
        assertTrue(today.key.endsWith("|today"))
        assertEquals(7L to 14, today.markPaid)
    }

    @Test fun overdueIsUrgentAndFarOffIsQuiet() {
        val late = NotifyRules.dues(listOf(due(-1)), emptySet()).single()
        assertTrue(late.urgent)
        assertTrue(late.title.contains("overdue"))
        assertTrue(NotifyRules.dues(listOf(due(5)), emptySet()).isEmpty())
        assertEquals(null, NotifyRules.dues(listOf(due(0, loan = false)), emptySet()).single().markPaid)
    }
}
