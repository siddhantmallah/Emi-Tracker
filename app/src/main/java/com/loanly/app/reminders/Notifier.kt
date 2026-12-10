package com.loanly.app.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.PathParser
import androidx.core.graphics.createBitmap
import com.loanly.app.LoanlyApp
import com.loanly.app.MainActivity
import com.loanly.app.R
import com.loanly.app.domain.Alert
import com.loanly.app.domain.AlertType
import com.loanly.app.ui.components.Brand
import com.loanly.app.ui.components.Brands
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalTime

/** Posts every notification the app sends, so they all look and behave the same. */
object Notifier {
    const val EXTRA_ROUTE = "open_route"
    private const val GROUP = "budgee"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        AlertType.entries.forEach { t ->
            val ch = NotificationChannel(t.channel, t.label, if (t.high) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT)
            ch.description = t.blurb
            nm.createNotificationChannel(ch)
        }
    }

    private fun allowed(context: Context) = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Late at night only urgent news makes a sound; the rest arrives silently. */
    private fun quiet(now: LocalTime = LocalTime.now()) = now.hour >= 22 || now.hour < 7

    /**
     * Posts the [alerts] the user hasn't muted and hasn't already been sent, then records them
     * as sent. Several of one type arrive as one summary instead of a stack.
     */
    suspend fun post(context: Context, alerts: List<Alert>) {
        if (alerts.isEmpty() || !allowed(context)) return
        val settings = (context.applicationContext as LoanlyApp).container.settings
        val s = settings.settings.first()
        val fresh = alerts.filter { it.type.name !in s.mutedAlerts && it.key !in s.alertsSent }.distinctBy { it.key }
        if (fresh.isEmpty()) return
        fresh.groupBy { it.type }.forEach { (type, list) ->
            if (list.size <= 2) list.forEach { show(context, it) } else show(context, summary(type, list))
        }
        settings.markAlertsSent(fresh.map { it.key })
    }

    private fun summary(type: AlertType, list: List<Alert>): Alert {
        val urgent = list.any { it.urgent }
        val title = when (type) {
            AlertType.DUES -> "${list.size} payments need you" + if (urgent) ", one is overdue" else ""
            AlertType.LOAN_EVENTS -> "${list.size} updates on your loans"
            AlertType.SPENDING -> "${list.size} spends worth a look"
            else -> "${list.size} ${type.label.lowercase()}"
        }
        return Alert(type, "sum|${type.name}|${list.first().key}", title, list.joinToString(" · ") { it.title }, list.first().route, urgent = urgent, lines = list.map { it.title })
    }

    @SuppressLint("MissingPermission")
    private fun show(context: Context, a: Alert) {
        val id = a.key.hashCode()
        val b = NotificationCompat.Builder(context, a.type.channel)
            .setSmallIcon(R.drawable.ic_stat_loanly)
            .setColor(0xFFC8F031.toInt())
            .setContentTitle(a.title)
            .setContentText(a.body)
            .setContentIntent(open(context, a.route, id))
            .setAutoCancel(true)
            .setGroup(GROUP)
            .setCategory(if (a.type == AlertType.DUES || a.type == AlertType.BOUNCE) NotificationCompat.CATEGORY_REMINDER else NotificationCompat.CATEGORY_STATUS)
            .setPriority(if (a.urgent || a.type.high) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setSilent(quiet() && !a.urgent && !a.type.high)
        if (a.lines.isNotEmpty()) {
            b.setStyle(NotificationCompat.InboxStyle().also { st -> a.lines.take(6).forEach(st::addLine) })
        } else {
            b.setStyle(NotificationCompat.BigTextStyle().bigText(a.body))
        }
        a.brand?.let { Brands.find(it) }?.let { brand ->
            runCatching { logo(context, brand) }.getOrNull()?.let(b::setLargeIcon)
        }
        a.markPaid?.let { (loanId, n) ->
            val i = Intent(context, MarkPaidReceiver::class.java)
                .putExtra(MarkPaidReceiver.LOAN, loanId).putExtra(MarkPaidReceiver.INSTALMENT, n).putExtra(MarkPaidReceiver.NOTIFICATION, id)
            val pi = PendingIntent.getBroadcast(context, id, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            b.addAction(0, "Mark paid", pi)
        }
        NotificationManagerCompat.from(context).notify(id, b.build())
    }

    private fun open(context: Context, route: String?, code: Int): PendingIntent = PendingIntent.getActivity(
        context,
        code,
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .apply { route?.let { putExtra(EXTRA_ROUTE, it) } },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** The brand's logo as a rounded square, for the notification's large icon. */
    private fun logo(context: Context, brand: Brand): Bitmap {
        val px = (64 * context.resources.displayMetrics.density).toInt()
        val bmp = createBitmap(px, px)
        val c = Canvas(bmp)
        val r = px * 0.3f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val res = brand.res
        if (res != null) {
            paint.color = android.graphics.Color.WHITE
            c.drawRoundRect(RectF(0f, 0f, px.toFloat(), px.toFloat()), r, r, paint)
            if (brand.fill) {
                // Clip the app icon to the same rounded square.
                val clip = android.graphics.Path().apply { addRoundRect(RectF(0f, 0f, px.toFloat(), px.toFloat()), r, r, android.graphics.Path.Direction.CW) }
                c.clipPath(clip)
            }
            ContextCompat.getDrawable(context, res)?.let { d ->
                val pad = if (brand.fill) 0 else (px * 0.16f).toInt()
                val box = px - 2 * pad
                val iw = d.intrinsicWidth.coerceAtLeast(1)
                val ih = d.intrinsicHeight.coerceAtLeast(1)
                val k = minOf(box.toFloat() / iw, box.toFloat() / ih)
                val w = (iw * k).toInt()
                val h = (ih * k).toInt()
                d.setBounds((px - w) / 2, (px - h) / 2, (px + w) / 2, (px + h) / 2)
                d.draw(c)
            }
        } else {
            paint.color = brand.color.toInt()
            c.drawRoundRect(RectF(0f, 0f, px.toFloat(), px.toFloat()), r, r, paint)
            val path = PathParser.createPathFromPathData(brand.path ?: "")
            val inner = px * 0.54f
            path.transform(Matrix().apply { setScale(inner / 24f, inner / 24f); postTranslate((px - inner) / 2, (px - inner) / 2) })
            val bg = brand.color.toInt()
            val lum = (0.299 * ((bg shr 16) and 0xFF) + 0.587 * ((bg shr 8) and 0xFF) + 0.114 * (bg and 0xFF)) / 255
            paint.color = if (lum > 0.7) 0xFF12130F.toInt() else android.graphics.Color.WHITE
            c.drawPath(path, paint)
        }
        return bmp
    }
}

/** "Mark paid" on a due reminder: ticks the EMI without opening the app. */
class MarkPaidReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val loanId = intent.getLongExtra(LOAN, -1)
        val n = intent.getIntExtra(INSTALMENT, -1)
        if (loanId < 0 || n < 0) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                (context.applicationContext as LoanlyApp).container.repository.setEmiPaid(loanId, n, true)
                NotificationManagerCompat.from(context).cancel(intent.getIntExtra(NOTIFICATION, 0))
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val LOAN = "loan"
        const val INSTALMENT = "instalment"
        const val NOTIFICATION = "notification"
    }
}
