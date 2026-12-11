@file:OptIn(ExperimentalMaterial3Api::class)

package com.loanly.app.ui.screens

import com.loanly.app.ui.components.BrandOrIcon
import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.loanly.app.data.AppliedAction
import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.Expense
import com.loanly.app.data.MessageKind
import com.loanly.app.data.ReviewState
import com.loanly.app.domain.FinanceSummary
import com.loanly.app.domain.LoanStatus
import com.loanly.app.scan.EmailNotificationListener
import com.loanly.app.scan.RecurringPayment
import com.loanly.app.scan.ScanState
import com.loanly.app.scan.MessageMatcher
import com.loanly.app.scan.MessageScanner
import com.loanly.app.scan.SpendAnalysis
import com.loanly.app.scan.receivedOn
import com.loanly.app.ui.components.*
import com.loanly.app.ui.theme.Semantic
import com.loanly.app.util.Fmt
import java.time.YearMonth
import java.time.temporal.ChronoUnit

private val ALERT_KINDS = setOf(
    MessageKind.EMI_DUE, MessageKind.EMI_MISSED, MessageKind.CARD_BILL, MessageKind.RATE_CHANGE,
    MessageKind.LOAN_BALANCE, MessageKind.LOAN_CLOSED, MessageKind.LOAN_DISBURSED, MessageKind.LOAN_CHARGE,
)

val MessageKind.icon: ImageVector
    @Composable get() = when (this) {
        MessageKind.EMI_PAID -> Lucide.CircleCheck
        MessageKind.EMI_DUE -> Lucide.CalendarClock
        MessageKind.EMI_MISSED -> Lucide.CircleAlert
        MessageKind.LOAN_BALANCE -> Lucide.Landmark
        MessageKind.RATE_CHANGE -> Lucide.Percent
        MessageKind.LOAN_DISBURSED -> Lucide.Banknote
        MessageKind.LOAN_CLOSED -> Lucide.PartyPopper
        MessageKind.LOAN_CHARGE -> Lucide.TriangleAlert
        MessageKind.CARD_BILL -> Lucide.CreditCard
        MessageKind.CARD_PAYMENT -> Lucide.CircleCheck
        MessageKind.LOAN_OFFER -> Lucide.Tag
        MessageKind.SPEND -> Lucide.ShoppingCart
        MessageKind.BALANCE -> Lucide.Wallet
        MessageKind.MANDATE -> Lucide.Repeat
    }

private val MessageKind.tint: Color
    @Composable get() = when (this) {
        MessageKind.EMI_PAID, MessageKind.LOAN_CLOSED, MessageKind.CARD_PAYMENT -> Semantic.Good
        MessageKind.EMI_MISSED, MessageKind.LOAN_CHARGE -> Semantic.Bad
        MessageKind.EMI_DUE, MessageKind.CARD_BILL, MessageKind.RATE_CHANGE -> Semantic.Warn
        else -> MaterialTheme.colorScheme.primary
    }

@Composable
fun MessagesScreen(
    summary: FinanceSummary?,
    messages: List<DetectedMessage>,
    offerCount: Int,
    scan: ScanState,
    onBack: () -> Unit,
    disclosureAccepted: Boolean,
    onAcceptDisclosure: () -> Unit,
    onRefreshAccess: () -> Unit,
    onScan: () -> Unit,
    onRescan: () -> Unit,
    onApply: (messageId: Long, loanId: Long, asPrepayment: Boolean) -> Unit,
    onDismiss: (Long) -> Unit,
    onUndo: (Long) -> Unit,
    onOpenLoan: (Long) -> Unit,
    onAddLoan: () -> Unit,
    onAddExpense: (Expense) -> Unit,
) {
    val context = LocalContext.current
    var askedOnce by rememberSaveable { mutableStateOf(false) }
    var confirmRescan by remember { mutableStateOf(false) }
    /** What the disclosure is shown for: the SMS permission or notification access. */
    var disclosureFor by remember { mutableStateOf<Access?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        askedOnce = true
        onRefreshAccess()
    }
    fun request(access: Access) = when (access) {
        Access.SMS -> launcher.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS))
        Access.EMAIL -> context.startActivity(EmailNotificationListener.accessSettingsIntent(context))
    }
    fun ask(access: Access) = if (disclosureAccepted) request(access) else disclosureFor = access
    // Notification access is granted in system settings; re-check when the user comes back.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onRefreshAccess() }

    LoanlyScaffold(
        title = "Auto-track",
        onBack = onBack,
        actions = {
            if (scan.smsAccess) {
                IconButton(onClick = onScan, enabled = !scan.scanning) { Icon(Lucide.RefreshCw, contentDescription = "Check messages now") }
            }
        },
    ) { padding ->
        if (summary == null) {
            LoadingBox(padding)
            return@LoanlyScaffold
        }
        val today = summary.today
        val review = messages.filter { it.state == ReviewState.NEW }
        val alerts = messages.filter {
            it.kind in ALERT_KINDS && it.state != ReviewState.NEW && ChronoUnit.DAYS.between(it.receivedOn(), today) <= MessageMatcher.REVIEW_WINDOW_DAYS
        }
        val applied = messages.filter { it.state == ReviewState.APPLIED }
        val spend = remember(messages) { SpendAnalysis.month(messages, YearMonth.from(today)) }
        val recurring = remember(messages, summary) {
            SpendAnalysis.recurring(messages, summary.expenses.map { it.expense }, today)
        }

        if (confirmRescan) {
            AlertDialog(
                onDismissRequest = { confirmRescan = false },
                title = { Text("Re-read all messages?") },
                text = {
                    Text(
                        "EMIs ticked or unticked from SMS go back to how they were, then the last " +
                            "${MessageScanner.HISTORY_DAYS / 30} months of SMS are read again. Ticks you made, items you " +
                            "applied or dismissed, and everything from email stay as they are.",
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        confirmRescan = false
                        onRescan()
                    }) { Text("Re-read") }
                },
                dismissButton = { TextButton(onClick = { confirmRescan = false }) { Text("Cancel") } },
            )
        }

        disclosureFor?.let { access ->
            TrackingDisclosure(
                onAgree = {
                    disclosureFor = null
                    onAcceptDisclosure()
                    request(access)
                },
                onDecline = { disclosureFor = null },
            )
        }

        LazyColumn(contentPadding = listPadding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                ScanCard(
                    scan,
                    askedOnce,
                    onAllow = { ask(Access.SMS) },
                    onScan = onScan,
                    onRescan = { confirmRescan = true },
                )
            }
            item { EmailCard(scan.emailAccess, onAllow = { ask(Access.EMAIL) }) }
            if (review.isNotEmpty()) {
                item { SectionTitle("Needs your review (${review.size})") }
                items(review.take(30), key = { it.id }) { m ->
                    ReviewCard(m, summary.loans, onApply, onDismiss, onAddLoan)
                }
            }
            if (alerts.isNotEmpty()) {
                item { AlertsCard(alerts.take(12), summary, onOpenLoan) }
            }
            if (applied.isNotEmpty()) {
                item { AppliedCard(applied.take(15), onUndo) }
            }
            if (spend.count > 0) {
                item { SpendCard(spend, summary) }
            }
            if (recurring.isNotEmpty()) {
                item { RecurringCard(recurring, onAddExpense) }
            }
            if (scan.smsAccess || scan.emailAccess) {
                item {
                    Text(
                        buildString {
                            append("Messages are read and matched on this phone only. OTPs and personal chats are skipped")
                            if (offerCount > 0) append(", and $offerCount loan offer${if (offerCount > 1) "s were" else " was"} ignored")
                            append(".")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ScanCard(scan: ScanState, askedOnce: Boolean, onAllow: () -> Unit, onScan: () -> Unit, onRescan: () -> Unit) {
    val context = LocalContext.current
    if (!scan.smsAccess) {
        AppCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
            val onColor = MaterialTheme.colorScheme.onPrimaryContainer
            IconBadge(Lucide.MessageSquareText, onColor)
            Text("Track loans from your SMS", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = onColor)
            Text(
                "Budgee reads bank and lender SMS to tick EMIs as they're debited, untick ones that bounce, and catch due " +
                    "reminders, rate changes, balance updates, card bills and what you spend. It checks the last " +
                    "${MessageScanner.HISTORY_DAYS / 30} months, then every new SMS as it arrives.",
                style = MaterialTheme.typography.bodyMedium,
                color = onColor,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Lucide.Lock, contentDescription = null, tint = onColor, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Nothing leaves your phone.", style = MaterialTheme.typography.bodySmall, color = onColor)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onAllow) { Text("Allow SMS access") }
                if (askedOnce) {
                    TextButton(onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                        )
                    }) { Text("Open settings") }
                }
            }
        }
        return
    }
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Lucide.MessageSquareText, Semantic.Good)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Reading your SMS", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    when {
                        scan.scanning -> "Checking messages…"
                        scan.lastScanAt == 0L -> "Not checked yet"
                        else -> "Last checked ${Fmt.dateTime(scan.lastScanAt)} · ${scan.lastFound} new of ${scan.lastRead} read"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (scan.scanning) LinearProgressIndicator(Modifier.fillMaxWidth())
        scan.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Semantic.Bad) }
        Text(
            if (scan.liveSms) "New bank SMS are read as they arrive, and the inbox is checked again every day."
            else "The inbox is checked when you open the app and once a day. Allow \"Receive SMS\" to read them as they arrive.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!scan.scanning) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onScan) { Text("Check now") }
                TextButton(onClick = onRescan) { Text("Re-read all messages") }
            }
        }
    }
}

@Composable
private fun EmailCard(enabled: Boolean, onAllow: () -> Unit) {
    val context = LocalContext.current
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Lucide.Mail, if (enabled) Semantic.Good else MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (enabled) "Reading bank emails" else "Also read bank emails",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    if (enabled) {
                        "New emails in Gmail, Outlook and other mail apps are checked as they arrive."
                    } else {
                        "Catch EMI receipts, loan statements, rate changes and card bills that come by email."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            "Budgee sees each new email's sender, subject and preview from its notification. Emails that aren't " +
                "about money are ignored and never stored. Only emails still showing as notifications, or arriving " +
                "after you allow access, can be read.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!enabled) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onAllow) {
                    Text("Allow notification access")
                }
                TextButton(onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                    )
                }) { Text("App info") }
            }
            Text(
                "If Android says the setting is restricted, open App info → ⋮ → Allow restricted settings, then try again.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MessageHeader(m: DetectedMessage) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        BrandOrIcon(listOf(m.lender, m.sender), m.kind.icon, m.kind.tint.copy(alpha = 0.16f), size = 36.dp, tint = m.kind.tint)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                m.kind.label + (m.amount?.let { " · ${Fmt.money(it)}" } ?: ""),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "${m.lender ?: m.sender} · ${Fmt.date(m.receivedOn())}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ReviewCard(
    m: DetectedMessage,
    loans: List<LoanStatus>,
    onApply: (Long, Long, Boolean) -> Unit,
    onDismiss: (Long) -> Unit,
    onAddLoan: () -> Unit,
) {
    var loanId by remember(m.id) { mutableStateOf(m.loanId ?: loans.singleOrNull()?.loan?.id) }
    var picking by remember { mutableStateOf(false) }
    AppCard {
        MessageHeader(m)
        Text(m.body, style = MaterialTheme.typography.bodySmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
        if (m.note.isNotBlank()) {
            Text(m.note, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
        }
        if (m.kind == MessageKind.LOAN_DISBURSED && m.loanId == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onAddLoan) { Text("Add this loan") }
                TextButton(onClick = { onDismiss(m.id) }) { Text("Dismiss") }
            }
            return@AppCard
        }
        if (loans.isNotEmpty()) {
            Box {
                OutlinedButton(onClick = { picking = true }) {
                    Text(loans.firstOrNull { it.loan.id == loanId }?.loan?.name ?: "Choose a loan", maxLines = 1)
                    Icon(Lucide.ChevronDown, contentDescription = null)
                }
                DropdownMenu(expanded = picking, onDismissRequest = { picking = false }) {
                    loans.forEach { s ->
                        DropdownMenuItem(
                            text = { Text("${s.loan.name} · ${Fmt.money(s.loan.emi)}") },
                            onClick = {
                                loanId = s.loan.id
                                picking = false
                            },
                        )
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val id = loanId
            if (loans.isEmpty()) {
                Button(onClick = onAddLoan) { Text("Add loan") }
            } else {
                Button(onClick = { id?.let { onApply(m.id, it, false) } }, enabled = id != null) { Text(applyLabel(m.kind)) }
                if (m.kind == MessageKind.EMI_PAID && m.amount != null) {
                    TextButton(onClick = { id?.let { onApply(m.id, it, true) } }, enabled = id != null) { Text("Prepayment") }
                }
            }
            TextButton(onClick = { onDismiss(m.id) }) { Text("Dismiss") }
        }
    }
}

private fun applyLabel(kind: MessageKind) = when (kind) {
    MessageKind.EMI_PAID -> "Tick EMI"
    MessageKind.EMI_MISSED -> "Untick EMI"
    MessageKind.LOAN_BALANCE -> "Fix balance"
    MessageKind.LOAN_CLOSED -> "Mark closed"
    MessageKind.RATE_CHANGE -> "Update rate"
    MessageKind.EMI_DUE -> "Update EMI"
    else -> "Apply"
}

@Composable
private fun AlertsCard(alerts: List<DetectedMessage>, summary: FinanceSummary, onOpenLoan: (Long) -> Unit) {
    AppCard {
        CardTitle("Loan & card alerts", "From the last ${MessageMatcher.REVIEW_WINDOW_DAYS} days")
        alerts.forEach { m ->
            val loan = m.loanId?.let { id -> summary.loans.firstOrNull { it.loan.id == id } }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(m.kind.icon, contentDescription = null, tint = m.kind.tint, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        listOfNotNull(m.kind.label, loan?.loan?.name ?: m.lender).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val detail = listOfNotNull(
                        m.amount?.let(Fmt::money),
                        m.rate?.let { Fmt.rate(it) },
                        m.dueDate?.let { "due ${Fmt.date(it)}" },
                        m.balance?.takeIf { m.kind != MessageKind.LOAN_BALANCE }?.let { "o/s ${Fmt.compact(it)}" },
                    ).joinToString(" · ")
                    Text(
                        detail.ifBlank { m.note },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(Fmt.dayMonth(m.receivedOn()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (loan != null) {
                    TextButton(onClick = { onOpenLoan(loan.loan.id) }) { Text("Open") }
                }
            }
        }
    }
}

@Composable
private fun AppliedCard(applied: List<DetectedMessage>, onUndo: (Long) -> Unit) {
    AppCard {
        CardTitle("Updated from your messages", "Undo anything that looks wrong")
        applied.forEach { m ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(m.kind.icon, contentDescription = null, tint = m.kind.tint, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(m.note, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "${m.source.label} from ${m.lender ?: m.sender} · ${Fmt.date(m.receivedOn())}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (m.appliedAction != AppliedAction.LOAN_UPDATED) {
                    IconButton(onClick = { onUndo(m.id) }) {
                        Icon(Lucide.Undo, contentDescription = "Undo")
                    }
                }
            }
        }
    }
}

@Composable
private fun SpendCard(spend: com.loanly.app.scan.MonthSpend, summary: FinanceSummary) {
    val plan = summary.categoryTotals.toMap()
    AppCard {
        CardTitle("Spent this month", "${Fmt.plural(spend.count, "debit")} read from your messages · ${Fmt.money(spend.total)}")
        spend.byCategory.take(6).forEach { (category, actual) ->
            val planned = plan[category] ?: 0.0
            val over = planned > 0 && actual > planned * 1.1
            HBarRow(
                label = category.label,
                amount = if (planned > 0) "${Fmt.compact(actual)} / ${Fmt.compact(planned)}" else Fmt.compact(actual),
                fraction = if (planned > 0) (actual / maxOf(planned, actual)).toFloat() else 1f,
                color = if (over) Semantic.Bad else MaterialTheme.colorScheme.primary,
                icon = category.icon,
            )
        }
        val overspent = spend.byCategory.filter { (c, a) -> (plan[c] ?: 0.0).let { it > 0 && a > it * 1.1 } }
        if (overspent.isNotEmpty()) {
            Text(
                "Over plan: " + overspent.joinToString { (c, a) -> "${c.label} by ${Fmt.compact(a - plan.getValue(c))}" },
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = Semantic.Bad,
            )
        }
        Text(
            "Shown against the monthly amounts you planned on the Cash flow tab.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RecurringCard(recurring: List<RecurringPayment>, onAddExpense: (Expense) -> Unit) {
    AppCard {
        CardTitle("Recurring payments found", "Debited about the same amount every month, but not in your plan")
        recurring.take(8).forEach { r ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(r.category.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("${r.merchant} · ${Fmt.money(r.amount)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text(
                        "${r.category.label} · seen in ${r.months} months" + if (r.autoDebit) " · auto-debit" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = {
                    onAddExpense(
                        Expense(
                            name = r.merchant, category = r.category, amount = r.amount, dueDay = r.dueDay,
                            startDate = r.firstSeen, autoDebit = r.autoDebit, notes = "Found in your messages",
                        ),
                    )
                }) { Text("Add") }
            }
        }
    }
}

private enum class Access { SMS, EMAIL }

/**
 * Prominent disclosure, shown once before asking for SMS or notification access, as Google
 * Play requires for apps that read SMS or notifications.
 */
@Composable
private fun TrackingDisclosure(onAgree: () -> Unit, onDecline: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDecline,
        icon = { Icon(Lucide.ShieldCheck, contentDescription = null) },
        title = { Text("Before you allow access") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Budgee reads your SMS and the notifications of your email apps to find messages from banks, lenders and card issuers.")
                Text("From them it reads EMI payments and bounces, due dates, loan balances, interest-rate changes, card bills and debits, to keep your loans and spending up to date.")
                Text("This happens only on your phone. Message text is never uploaded, shared or used for ads. OTPs and personal messages are skipped.")
                Text("You can turn this off any time in your phone's settings.")
            }
        },
        confirmButton = { TextButton(onClick = onAgree) { Text("Agree and continue") } },
        dismissButton = { TextButton(onClick = onDecline) { Text("Not now") } },
    )
}
