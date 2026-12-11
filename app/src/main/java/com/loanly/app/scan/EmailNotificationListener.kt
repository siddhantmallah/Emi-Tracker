package com.loanly.app.scan

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.loanly.app.data.MessageSource
import java.time.Instant
import java.time.ZoneId

/**
 * Reads bank and lender emails from the notifications of mail apps (Gmail, Outlook, …).
 *
 * Android gives apps no way into the mailbox itself, so this sees each new email's sender,
 * subject and preview as the mail app shows them. Only emails the parser recognises as
 * financial are passed on; everything else is dropped without being stored.
 */
class EmailNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        // Pick up bank emails that are still sitting unread in the shade.
        runCatching { activeNotifications }.getOrNull()?.forEach(::handle)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = handle(sbn)

    private fun handle(sbn: StatusBarNotification) {
        val email = read(sbn) ?: return
        MessageWorker.enqueue(applicationContext, MessageSource.EMAIL, email.sender, email.body, sbn.postTime)
    }

    data class Email(val sender: String, val body: String)

    companion object {
        /** Mail apps whose notifications are read. */
        val EMAIL_APPS = setOf(
            "com.google.android.gm",
            "com.google.android.gm.lite",
            "com.microsoft.office.outlook",
            "com.yahoo.mobile.client.android.mail",
            "com.samsung.android.email.provider",
            "com.android.email",
            "ch.protonmail.android",
            "com.readdle.spark",
            "com.zoho.mail",
            "com.easilydo.mail",
            "com.fsck.k9",
            "net.thunderbird.android",
            "com.rediff.mail.and",
        )

        /** The email in [sbn], or null when it isn't from a mail app or isn't about money. */
        fun read(sbn: StatusBarNotification): Email? {
            if (sbn.packageName !in EMAIL_APPS) return null
            val n = sbn.notification ?: return null
            // The per-email notifications carry the text; the bundle summary would duplicate them.
            if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
            val extras = n.extras ?: return null
            val sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
            // Card data is masked before the text is read, queued or stored.
            val body = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))
                ?.toString()?.trim()?.let(SensitiveText::mask).orEmpty()
            if (sender.isEmpty() || body.isEmpty()) return null
            // Parsed here as a filter, so emails that aren't about money never reach WorkManager's
            // database; the worker parses again when it matches the email to a loan.
            val date = Instant.ofEpochMilli(sbn.postTime).atZone(ZoneId.systemDefault()).toLocalDate()
            return Email(sender, body).takeIf { MessageParser.parse(sender, body, date) != null }
        }

        fun hasAccess(context: Context): Boolean =
            context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

        /** Opens the system screen where the user grants notification access to the app. */
        fun accessSettingsIntent(context: Context): Intent =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    ComponentName(context, EmailNotificationListener::class.java).flattenToString(),
                )
            } else {
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            }
    }
}
