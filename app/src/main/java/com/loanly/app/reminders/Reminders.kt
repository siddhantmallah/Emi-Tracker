package com.loanly.app.reminders

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.loanly.app.LoanlyApp
import com.loanly.app.data.LoanType
import com.loanly.app.data.Region
import com.loanly.app.domain.Alert
import com.loanly.app.domain.AlertType
import com.loanly.app.domain.BounceGuard
import com.loanly.app.domain.CardTracker
import com.loanly.app.domain.GoldRisk
import com.loanly.app.domain.GoldWatch
import com.loanly.app.domain.Lending
import com.loanly.app.domain.NotifyRules
import com.loanly.app.domain.SalaryWatch
import com.loanly.app.domain.SpendIntel
import com.loanly.app.ui.screens.GuardText
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/**
 * The morning check, around 9am: reads any SMS that slipped past the receiver, then sends what's
 * new since yesterday: dues (each stage once), bounce risks, budgets, and the weekly or monthly recap.
 */
class DueReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as LoanlyApp).container
        container.scanner.scan()
        val repo = container.repository
        val today = LocalDate.now()
        val settings = container.settings.settings.first()
        val summary = repo.summary(today)
        val messages = repo.messages.first()
        val alerts = mutableListOf<Alert>()
        alerts += NotifyRules.dues(summary.upcomingDues(withinDays = 2), settings.alertsSent)
        // Three days out, warn if an account can't cover the auto-debits about to hit it.
        val guard = BounceGuard.report(summary, messages, today, settings.loanAccounts)
        guard.urgent(3)?.let { plan ->
            val day = plan.debits.firstOrNull()?.date ?: today
            alerts += Alert(
                AlertType.BOUNCE, "bounce|${plan.account?.key}|$day", GuardText.title(plan, today), GuardText.body(plan, today),
                route = "bounce-guard", brand = plan.account?.bank, urgent = true,
            )
        }
        // The salary is late and EMIs or auto-debits are about to go out anyway.
        val cards = CardTracker.overview(repo.cards.first(), repo.cardBills.first(), repo.cardPayments.first(), messages, today)
        SalaryWatch.check(summary, messages, CardTracker.dues(cards, today), guard, today)?.let { d ->
            val n = SalaryWatch.nudge(d)
            alerts += Alert(AlertType.BOUNCE, "salary|${d.expectedOn}", n.title, n.body, route = "bounce-guard", urgent = (d.shortBy ?: 0.0) > 0)
        }
        // Gold loans near or past the lender's limit after a price fall: at most once a week per level.
        if (summary.activeLoans.any { it.loan.type == LoanType.GOLD && (it.loan.goldGrams ?: 0.0) > 0 }) {
            val quote = container.goldPrices.quote(settings.region.currencyCode)
            GoldWatch.checks(summary.activeLoans, quote, settings.region == Region.INDIA).forEach { c ->
                val n = GoldWatch.nudge(c, today) ?: return@forEach
                val week = today.minusDays(today.dayOfWeek.value - 1L)
                alerts += Alert(
                    AlertType.LOAN_EVENTS, "gold|${c.status.loan.id}|${c.risk}|$week", n.title, n.body,
                    route = "loan/${c.status.loan.id}", urgent = c.risk >= GoldRisk.MARGIN_CALL,
                )
            }
        }
        // Money lent that's due back: a nudge to send the reminder.
        Lending.nudges(repo.lent.first(), today).forEach { n ->
            alerts += Alert(AlertType.DUES, n.key, n.title, n.body, route = "lent")
        }
        val txns = SpendIntel.transactions(messages, learned = SpendIntel.parseLearned(settings.learnedGroups))
        NotifyRules.weekly(today, txns, summary, settings.alertsSent)?.let { alerts += it }
        NotifyRules.monthly(today, summary, settings.alertsSent)?.let { alerts += it }
        Notifier.post(applicationContext, alerts)
        BudgetAlerts.check(applicationContext)
        return Result.success()
    }
}

object Reminders {
    private const val WORK_NAME = "due-reminders"
    /** Bump when the schedule changes, so installed phones pick up the new one. */
    private const val SCHEDULE_VERSION = 2

    fun createChannel(context: Context) = Notifier.createChannels(context)

    /** Runs the morning check straight away (debug builds, for testing notifications). */
    fun runNow(context: Context) {
        WorkManager.getInstance(context).enqueue(androidx.work.OneTimeWorkRequestBuilder<DueReminderWorker>().build())
    }

    /** Once a day, starting at the next 9am, so reminders come with the morning and not at 3am. */
    fun schedule(context: Context) {
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(9, 0)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val request = PeriodicWorkRequestBuilder<DueReminderWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES)
            .build()
        val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
        val policy = if (prefs.getInt("schedule_version", 0) == SCHEDULE_VERSION) ExistingPeriodicWorkPolicy.KEEP
        else ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, policy, request)
        prefs.edit().putInt("schedule_version", SCHEDULE_VERSION).apply()
    }
}
