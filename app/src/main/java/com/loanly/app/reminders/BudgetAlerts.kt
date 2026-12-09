package com.loanly.app.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.loanly.app.LoanlyApp
import com.loanly.app.MainActivity
import com.loanly.app.R
import com.loanly.app.domain.BudgetAlert
import com.loanly.app.domain.BudgetText
import com.loanly.app.domain.Budgets
import com.loanly.app.domain.SpendIntel
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.YearMonth

/** Tells the user once when a budget starts heading over, reaches 80%, and runs out. */
object BudgetAlerts {
    private const val CHANNEL_ID = "budget_alerts"

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, "Budget alerts", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "When a monthly budget is heading over, 80% gone or used up"
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    suspend fun check(context: Context) {
        val c = (context.applicationContext as LoanlyApp).container
        val settings = c.settings.settings.first()
        if (settings.budgets.isEmpty()) return
        val today = LocalDate.now()
        val spend = SpendIntel.report(c.repository.messages.first(), today, learned = SpendIntel.parseLearned(settings.learnedGroups))
        val alerts = Budgets.alerts(Budgets.report(spend, settings.budgets), settings.budgetAlertsSent)
        if (alerts.isEmpty()) return
        if (alerts.size == 1) notify(context, alerts.single()) else notifyMany(context, alerts)
        c.settings.markBudgetAlerts(alerts.flatMap { it.ids }, YearMonth.from(today))
    }

    private fun allowed(context: Context) = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun notifyMany(context: Context, alerts: List<BudgetAlert>) {
        if (!allowed(context)) return
        val lines = alerts.map { BudgetText.title(it.line) }
        val style = NotificationCompat.InboxStyle()
        lines.forEach { style.addLine(it) }
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_loanly)
            .setContentTitle("${alerts.size} budgets need a look")
            .setContentText(lines.joinToString(" · "))
            .setStyle(style)
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(1999, n)
    }

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        2,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    @SuppressLint("MissingPermission")
    private fun notify(context: Context, alert: BudgetAlert) {
        if (!allowed(context)) return
        val body = BudgetText.body(alert.line)
        val intent = PendingIntent.getActivity(
            context,
            2,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_loanly)
            .setContentTitle(BudgetText.title(alert.line))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(intent)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(2000 + (alert.line.key.hashCode() and 0x3FF), n)
    }
}
