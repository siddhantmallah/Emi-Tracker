package com.loanly.app.scan

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.loanly.app.LoanlyApp
import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.IncomingMessage
import com.loanly.app.data.LoanlyRepository
import com.loanly.app.data.MessageSource
import com.loanly.app.domain.NotifyRules
import com.loanly.app.reminders.BudgetAlerts
import com.loanly.app.reminders.Notifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.concurrent.TimeUnit

data class ScanState(
    /** READ_SMS: the inbox can be read. */
    val smsAccess: Boolean = false,
    /** RECEIVE_SMS: new SMS are read the moment they arrive. */
    val liveSms: Boolean = false,
    /** Notification access, used to read bank emails from mail-app notifications. */
    val emailAccess: Boolean = false,
    val scanning: Boolean = false,
    /** Epoch millis of the last finished inbox read; 0 = never. */
    val lastScanAt: Long = 0,
    val lastRead: Int = 0,
    val lastFound: Int = 0,
    val error: String? = null,
)

/**
 * Feeds SMS and mail-app notifications to [LoanlyRepository.ingest]. The first inbox read goes
 * back [HISTORY_DAYS]; later reads only look at what arrived since. All work on detected
 * messages goes through one lock, so a scan, a live message and "clear all" never interleave.
 */
class MessageScanner(private val context: Context, private val repo: LoanlyRepository) {
    private val prefs = context.getSharedPreferences("message_scan", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val _state = MutableStateFlow(
        access().copy(
            lastScanAt = prefs.getLong(KEY_LAST_SCAN, 0),
            lastRead = prefs.getInt(KEY_LAST_READ, 0),
            lastFound = prefs.getInt(KEY_LAST_FOUND, 0),
        ),
    )
    val state: StateFlow<ScanState> = _state.asStateFlow()

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun access() = ScanState(
        smsAccess = granted(Manifest.permission.READ_SMS),
        liveSms = granted(Manifest.permission.RECEIVE_SMS),
        emailAccess = EmailNotificationListener.hasAccess(context),
    )

    /** Re-checks permissions (they can change in system settings); returns true if SMS access was just granted. */
    fun refreshAccess(): Boolean {
        val before = _state.value.smsAccess
        val now = access()
        _state.update { it.copy(smsAccess = now.smsAccess, liveSms = now.liveSms, emailAccess = now.emailAccess) }
        return now.smsAccess && !before
    }

    suspend fun scan(): Int = mutex.withLock {
        maskStoredOnce()
        runCatching { repo.backfillMerchants() }
        scanLocked()
    }

    /** Masks card data in messages stored before masking caught it. Runs on every open until done, with or without SMS access. */
    private suspend fun maskStoredOnce() {
        if (prefs.getInt(KEY_MASKED, 0) >= MASK_VERSION) return
        runCatching { repo.maskStoredMessages() }.onSuccess { prefs.edit { putInt(KEY_MASKED, MASK_VERSION) } }
    }

    /** Undo what SMS changed and read the whole history again with the current rules. */
    suspend fun rescan(): Int = mutex.withLock {
        repo.forgetSmsMessages()
        resetPosition()
        scanLocked()
    }

    /** Runs [block] (e.g. clearing all data) with no scan in flight, then starts the next read from scratch. */
    suspend fun <T> exclusive(resetPosition: Boolean, block: suspend () -> T): T = mutex.withLock {
        val result = block()
        if (resetPosition) resetPosition()
        result
    }

    suspend fun ingestOne(source: MessageSource, sender: String, body: String, receivedAt: Long): List<DetectedMessage> =
        mutex.withLock {
            val rows = mutableListOf<DetectedMessage>()
            repo.ingest(listOf(IncomingMessage(source, sender, body, receivedAt)), added = rows)
            rows
        }

    private fun resetPosition() {
        prefs.edit { clear() }
        _state.update { access() }
    }

    private suspend fun scanLocked(): Int {
        if (!granted(Manifest.permission.READ_SMS)) {
            refreshAccess()
            return 0
        }
        _state.update { it.copy(smsAccess = true, scanning = true, error = null) }
        return try {
            // A newer reader keeps kinds of message the old one dropped: read the history once more.
            // Messages already stored are skipped by their fingerprint.
            val reread = prefs.getInt(KEY_PARSER, 0) < PARSER_VERSION
            val last = prefs.getLong(KEY_LAST_SMS, 0)
            val since = last.takeIf { it > 0 && !reread }
                ?: (System.currentTimeMillis() - TimeUnit.DAYS.toMillis(HISTORY_DAYS))
            val messages = withContext(Dispatchers.IO) { readInbox(since) }
            val found = repo.ingest(messages)
            val now = System.currentTimeMillis()
            prefs.edit {
                putLong(KEY_LAST_SMS, maxOf(last, messages.maxOfOrNull { it.receivedAt } ?: since))
                putInt(KEY_PARSER, PARSER_VERSION)
                putLong(KEY_LAST_SCAN, now)
                putInt(KEY_LAST_READ, messages.size)
                putInt(KEY_LAST_FOUND, found)
            }
            _state.update { it.copy(scanning = false, lastScanAt = now, lastRead = messages.size, lastFound = found) }
            found
        } catch (e: SecurityException) {
            _state.update { it.copy(scanning = false, smsAccess = false, error = "SMS permission was revoked") }
            0
        } catch (e: Exception) {
            _state.update { it.copy(scanning = false, error = e.message ?: "Couldn't read messages") }
            0
        }
    }

    private fun readInbox(since: Long): List<IncomingMessage> {
        val out = mutableListOf<IncomingMessage>()
        context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            "${Telephony.Sms.DATE} > ?",
            arrayOf(since.toString()),
            "${Telephony.Sms.DATE} ASC",
        )?.use { c ->
            val address = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val body = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val date = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
            while (c.moveToNext()) {
                val text = c.getString(body) ?: continue
                out += IncomingMessage(MessageSource.SMS, c.getString(address).orEmpty(), text, c.getLong(date))
            }
        }
        return out
    }

    companion object {
        const val HISTORY_DAYS = 180L
        private const val KEY_LAST_SMS = "last_sms_at"
        private const val KEY_PARSER = "parser_version"
        private const val KEY_MASKED = "masked_version"
        /** Bump when [SensitiveText.mask] starts catching more, so stored messages are masked again. */
        private const val MASK_VERSION = 1
        /** Bump when the parser starts keeping messages it used to skip (2: card payments, 3: fees not marked "debited", 4: autopay mandates, 5: autopay charges and more bank formats). */
        private const val PARSER_VERSION = 5
        private const val KEY_LAST_SCAN = "last_scan_at"
        private const val KEY_LAST_READ = "last_read"
        private const val KEY_LAST_FOUND = "last_found"
    }
}

/** Ingests one SMS or email handed over by [SmsReceiver] or [EmailNotificationListener]. */
class MessageWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val body = inputData.getString(KEY_BODY) ?: return Result.success()
        val source = inputData.getString(KEY_SOURCE)?.let { name -> MessageSource.entries.firstOrNull { it.name == name } }
            ?: MessageSource.SMS
        return try {
            val c = (applicationContext as LoanlyApp).container
            val at = inputData.getLong(KEY_AT, System.currentTimeMillis())
            val rows = c.scanner.ingestOne(source, inputData.getString(KEY_SENDER).orEmpty(), body, at)
            // Only news: a message more than a day old (a late email, say) isn't worth a buzz.
            if (rows.isNotEmpty() && System.currentTimeMillis() - at < TimeUnit.DAYS.toMillis(1)) {
                runCatching {
                    val today = LocalDate.now()
                    val summary = c.repository.summary(today)
                    val history = c.repository.messages.first().filter { r -> rows.none { it.id == r.id } }
                    val alerts = rows.mapNotNull { NotifyRules.forMessage(it, history, summary) }
                    Notifier.post(applicationContext, alerts)
                }
            }
            // A new debit may have pushed a budget over a line.
            runCatching { BudgetAlerts.check(applicationContext) }
            Result.success()
        } catch (e: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.success()
        }
    }

    companion object {
        private const val KEY_SOURCE = "source"
        private const val KEY_SENDER = "sender"
        private const val KEY_BODY = "body"
        private const val KEY_AT = "at"

        /** Each message is its own job, so one failure can't hold back the others. */
        fun enqueue(context: Context, source: MessageSource, sender: String, body: String, receivedAt: Long) {
            val request = OneTimeWorkRequestBuilder<MessageWorker>()
                .setInputData(
                    workDataOf(KEY_SOURCE to source.name, KEY_SENDER to sender, KEY_BODY to SensitiveText.mask(body).take(2_000), KEY_AT to receivedAt),
                )
                .build()
            WorkManager.getInstance(context).enqueue(request)
        }
    }
}

/** Picks up bank SMS the moment they arrive, without waiting for the inbox to be read. */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent)?.filterNotNull().orEmpty()
        if (parts.isEmpty()) return
        parts.groupBy { it.displayOriginatingAddress.orEmpty() }.forEach { (sender, pieces) ->
            val body = pieces.joinToString("") { it.displayMessageBody.orEmpty() }
            MessageWorker.enqueue(context, MessageSource.SMS, sender, body, pieces.first().timestampMillis)
        }
    }
}
