package com.loanly.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.loanly.app.data.LentMoney
import com.loanly.app.data.Region
import com.loanly.app.domain.LendHint
import com.loanly.app.domain.Lending
import com.loanly.app.ui.components.BentoTile
import com.loanly.app.ui.components.BrandOrIcon
import com.loanly.app.ui.components.CountUpText
import com.loanly.app.ui.components.DateInput
import com.loanly.app.ui.components.FillBar
import com.loanly.app.ui.components.InkButton
import com.loanly.app.ui.components.LoadingBox
import com.loanly.app.ui.components.LoanlyScaffold
import com.loanly.app.ui.components.Lucide
import com.loanly.app.ui.components.NumberInput
import com.loanly.app.ui.components.SectionTitle
import com.loanly.app.ui.components.SwitchRow
import com.loanly.app.ui.components.TextInput
import com.loanly.app.ui.components.listPadding
import com.loanly.app.ui.components.popIn
import com.loanly.app.ui.components.shareText
import com.loanly.app.ui.theme.Bento
import com.loanly.app.ui.theme.Grotesk
import com.loanly.app.ui.theme.Pastel
import com.loanly.app.ui.theme.Semantic
import com.loanly.app.util.Fmt
import java.time.LocalDate

/** Money lent to friends and family: who has what, gentle reminders, and what came back. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LentScreen(
    lent: List<LentMoney>?,
    hints: List<LendHint>,
    onSave: (LentMoney) -> Unit,
    onDelete: (Long) -> Unit,
    onBack: () -> Unit,
) {
    var editing by remember { mutableStateOf<LentMoney?>(null) }
    var repaying by remember { mutableStateOf<LentMoney?>(null) }
    LoanlyScaffold(
        title = "Money lent",
        onBack = onBack,
        actions = { IconButton(onClick = { editing = LentMoney(person = "", amount = 0.0, lentOn = LocalDate.now()) }) { Icon(Lucide.Plus, contentDescription = "Add money lent") } },
    ) { padding ->
        if (lent == null) LoadingBox(padding) else LentList(lent, hints, padding, onEdit = { editing = it }, onRepay = { repaying = it }, onSave = onSave)
    }
    editing?.let { l ->
        ModalBottomSheet(onDismissRequest = { editing = null }) {
            LentForm(l, onSave = { onSave(it); editing = null }, onDelete = if (l.id != 0L) ({ onDelete(l.id); editing = null }) else null)
        }
    }
    repaying?.let { l -> RepayDialog(l, onDismiss = { repaying = null }, onSave = { onSave(it); repaying = null }) }
}

@Composable
private fun LentList(
    all: List<LentMoney>,
    hints: List<LendHint>,
    padding: PaddingValues,
    onEdit: (LentMoney) -> Unit,
    onRepay: (LentMoney) -> Unit,
    onSave: (LentMoney) -> Unit,
) {
    val today = LocalDate.now()
    val open = Lending.open(all)
    val settled = all.filter { !it.isOpen }
    LazyColumn(contentPadding = listPadding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item("hero") {
            BentoTile(Modifier.fillMaxWidth().popIn(0), color = Bento.Ink, contentColor = Bento.Bone, padding = 20.dp) {
                Text("Owed to you", style = MaterialTheme.typography.labelLarge, color = Bento.Bone.copy(alpha = 0.7f))
                CountUpText(Lending.outstanding(all), Fmt::money, MaterialTheme.typography.displaySmall.copy(fontFamily = Grotesk, fontWeight = FontWeight.Bold), color = Bento.Lime)
                Text(
                    if (open.isEmpty()) "Lend to a friend or family member? Note it here and Budgee reminds you when to ask, with a kind message ready to send."
                    else "By ${Fmt.plural(open.map { it.person.lowercase() }.distinct().size, "person")}. Budgee reminds you when it's time to ask.",
                    style = MaterialTheme.typography.bodyMedium, color = Bento.Bone.copy(alpha = 0.85f),
                )
            }
        }
        if (hints.isNotEmpty()) {
            item("hint-title") { SectionTitle("Sent to people lately") }
            items(hints, key = { "h-${it.person}-${it.on}-${it.amount}" }) { h ->
                BentoTile(Modifier.fillMaxWidth(), padding = 14.dp, onClick = { onEdit(LentMoney(person = h.person, amount = h.amount, lentOn = h.on)) }, onClickLabel = "Mark as lent") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${Fmt.money(h.amount)} to ${h.person}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("${Fmt.date(h.on)} · Was it a loan? Tap to note it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Lucide.Plus, contentDescription = null, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
        if (open.isNotEmpty()) {
            item("open-title") { SectionTitle("Still out") }
            items(open, key = { "o-${it.id}" }) { l -> LentRow(l, today, onEdit, onRepay, onSave) }
        }
        if (settled.isNotEmpty()) {
            item("done-title") { SectionTitle("Settled") }
            items(settled, key = { "s-${it.id}" }) { l ->
                BentoTile(Modifier.fillMaxWidth(), padding = 14.dp, onClick = { onEdit(l) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(l.person, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Text(
                            if (l.left < 1) "Paid back ${Fmt.money(l.amount)}" else "Let go ${Fmt.money(l.left)}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LentRow(l: LentMoney, today: LocalDate, onEdit: (LentMoney) -> Unit, onRepay: (LentMoney) -> Unit, onSave: (LentMoney) -> Unit) {
    val context = LocalContext.current
    val due = Lending.due(l, today)
    BentoTile(Modifier.fillMaxWidth(), padding = 16.dp, onClick = { onEdit(l) }, onClickLabel = "Edit") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrandOrIcon(emptyList(), Lucide.HandCoins, Pastel.forKey(l.person.lowercase()), size = 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(l.person, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "Lent ${Fmt.date(l.lentOn)} · ${Fmt.plural(Lending.daysOut(l, today), "day")} ago" + (l.dueOn?.let { " · back by ${Fmt.date(it)}" } ?: ""),
                    style = MaterialTheme.typography.bodySmall, color = if (due) Semantic.Warn else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(Fmt.money(l.left), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        if (l.returned > 0) {
            Spacer(Modifier.height(8.dp))
            FillBar((l.returned / l.amount).toFloat(), Semantic.Good)
            Text("${Fmt.money(l.returned)} of ${Fmt.money(l.amount)} back", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (l.note.isNotBlank()) Text(l.note, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = {
                shareText(context, "Reminder", Lending.reminder(l, today, upi = Fmt.region == Region.INDIA), title = "Send a reminder")
            }) {
                Icon(Lucide.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (due) "Remind" else "Send a reminder", fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = { onRepay(l) }) { Text("Got some back", fontWeight = FontWeight.Bold) }
            TextButton(onClick = { onSave(l.copy(returned = l.amount, closedOn = today)) }) { Text("Settled", fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun LentForm(l: LentMoney, onSave: (LentMoney) -> Unit, onDelete: (() -> Unit)?) {
    var person by rememberSaveable { mutableStateOf(l.person) }
    var amount by rememberSaveable { mutableStateOf(l.amount.takeIf { it > 0 }?.let(Fmt::plain) ?: "") }
    var lentOn by rememberSaveable { mutableStateOf(l.lentOn) }
    var hasDue by rememberSaveable { mutableStateOf(l.dueOn != null) }
    var dueOn by rememberSaveable { mutableStateOf(l.dueOn ?: l.lentOn.plusMonths(1)) }
    var note by rememberSaveable { mutableStateOf(l.note) }
    var letGo by rememberSaveable { mutableStateOf(l.closedOn != null && l.left >= 1) }
    var showErrors by remember { mutableStateOf(false) }
    val value = Fmt.parse(amount)
    val errors = buildMap {
        if (person.isBlank()) put("person", "Who did you lend to?")
        if (value == null || value <= 0) put("amount", "How much?")
    }
    Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (l.id == 0L) "Money lent" else "Edit", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
        TextInput(person, { person = it.take(80) }, "To", error = if (showErrors) errors["person"] else null)
        NumberInput(amount, { amount = it }, "Amount", prefix = Fmt.symbol + " ", error = if (showErrors) errors["amount"] else null)
        DateInput("Lent on", lentOn, { lentOn = it })
        SwitchRow("They said when they'd pay back", null, hasDue) { hasDue = it }
        if (hasDue) DateInput("Pay back by", dueOn, { dueOn = it })
        TextInput(note, { note = it.take(500) }, "Note (optional)", supporting = "For the hospital bill, for the bike…")
        if (l.id != 0L && l.left >= 1) SwitchRow("Let the rest go", "Stops reminders without counting it as paid back", letGo) { letGo = it }
        InkButton("Save", {
            showErrors = true
            if (errors.isEmpty()) {
                onSave(
                    l.copy(
                        person = person.trim(), amount = value!!, lentOn = lentOn, dueOn = if (hasDue) dueOn else null, note = note.trim(),
                        closedOn = if (letGo) l.closedOn ?: LocalDate.now() else if (l.returned >= value - 0.5) l.closedOn else null,
                    ),
                )
            }
        })
        if (onDelete != null) TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) { Text("Delete", color = Semantic.Bad) }
    }
}

@Composable
private fun RepayDialog(l: LentMoney, onDismiss: () -> Unit, onSave: (LentMoney) -> Unit) {
    var amount by rememberSaveable { mutableStateOf("") }
    val value = Fmt.parse(amount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${l.person} paid back") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${Fmt.money(l.left)} is still out.", style = MaterialTheme.typography.bodyMedium)
                NumberInput(amount, { amount = it }, "Amount returned", prefix = Fmt.symbol + " ")
            }
        },
        confirmButton = {
            TextButton(enabled = value != null && value > 0, onClick = {
                val returned = (l.returned + value!!).coerceAtMost(l.amount)
                onSave(l.copy(returned = returned, closedOn = if (returned >= l.amount - 0.5) LocalDate.now() else l.closedOn))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
