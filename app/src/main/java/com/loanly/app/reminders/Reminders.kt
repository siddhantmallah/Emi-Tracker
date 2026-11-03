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
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.loanly.app.LoanlyApp
import com.loanly.app.MainActivity
import com.loanly.app.R
import com.loanly.app.domain.DueItem
import com.loanly.app.util.Fmt
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * Daily check: reads any SMS that slipped past the receiver, then notifies about overdue EMIs
 * and EMIs and bills due within the next two days.
 */
class DueReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as LoanlyApp).container
        container.scanner.scan()
        val repo = container.repository
        val dues = repo.summary(LocalDate.now()).upcomingDues(withinDays = 2)
        if (dues.isNotEmpty()) Reminders.notifyDues(applicationContext, dues)
        return Result.success()
    }
}

object Reminders {
    private const val CHANNEL_ID = "payment_reminders"
    private const val WORK_NAME = "due-reminders"
    private const val NOTIFICATION_ID = 1001

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, "Payment reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "EMIs and bills due in the next two days"
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<DueReminderWorker>(1, TimeUnit.DAYS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    @SuppressLint("MissingPermission")
    fun notifyDues(context: Context, dues: List<DueItem>) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val lines = dues.map { "${it.title} · ${Fmt.money(it.amount)} · ${Fmt.dueIn(it.daysAway)}" }
        val title = if (dues.size == 1) {
            val d = dues[0]
            if (d.daysAway < 0) "${d.title} is overdue" else "${d.title} due ${Fmt.dueIn(d.daysAway).lowercase()}"
        } else {
            "${dues.size} payments due soon · ${Fmt.money(dues.sumOf { it.amount })}"
        }
        val style = NotificationCompat.InboxStyle().also { s -> lines.forEach { s.addLine(it) } }
        val intent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_loanly)
            .setContentTitle(title)
            .setContentText(lines.first())
            .setStyle(style)
            .setContentIntent(intent)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }
}
