package com.loanly.app.reminders

import android.content.Context
import com.loanly.app.LoanlyApp
import com.loanly.app.domain.Alert
import com.loanly.app.domain.AlertType
import com.loanly.app.domain.BudgetText
import com.loanly.app.domain.Budgets
import com.loanly.app.domain.SpendIntel
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.YearMonth

/** Tells the user once when a budget starts heading over, reaches 80%, and runs out. */
object BudgetAlerts {
    fun createChannel(context: Context) = Notifier.createChannels(context)

    suspend fun check(context: Context) {
        val c = (context.applicationContext as LoanlyApp).container
        val settings = c.settings.settings.first()
        if (settings.budgets.isEmpty()) return
        val today = LocalDate.now()
        val spend = SpendIntel.report(c.repository.messages.first(), today, learned = SpendIntel.parseLearned(settings.learnedGroups))
        val alerts = Budgets.alerts(Budgets.report(spend, settings.budgets), settings.budgetAlertsSent)
        if (alerts.isEmpty()) return
        Notifier.post(
            context,
            alerts.map { Alert(AlertType.BUDGETS, "budget|" + it.ids.joinToString(","), BudgetText.title(it.line), BudgetText.body(it.line), route = "budgets") },
        )
        c.settings.markBudgetAlerts(alerts.flatMap { it.ids }, YearMonth.from(today))
    }
}
