@file:OptIn(ExperimentalMaterial3Api::class)

package com.loanly.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.loanly.app.data.Expense
import com.loanly.app.data.ExpenseCategory
import com.loanly.app.data.ExpenseKind
import com.loanly.app.data.Frequency
import com.loanly.app.domain.status
import com.loanly.app.ui.components.*
import com.loanly.app.ui.theme.Semantic
import com.loanly.app.util.Fmt
import java.time.LocalDate

@Composable
fun ExpenseEditScreen(existing: Expense?, onSave: (Expense) -> Unit, onDelete: (Expense) -> Unit, onBack: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var category by rememberSaveable { mutableStateOf(existing?.category ?: ExpenseCategory.GROCERIES) }
    var kind by rememberSaveable { mutableStateOf(existing?.kind ?: category.defaultKind) }
    var amount by rememberSaveable { mutableStateOf(existing?.amount?.let(Fmt::plain) ?: "") }
    var frequency by rememberSaveable { mutableStateOf(existing?.frequency ?: Frequency.MONTHLY) }
    var dueDay by rememberSaveable { mutableStateOf((existing?.dueDay ?: LocalDate.now().dayOfMonth).toString()) }
    var startDate by rememberSaveable { mutableStateOf(existing?.startDate ?: LocalDate.now()) }
    var tenure by rememberSaveable { mutableStateOf(existing?.tenureMonths?.toString() ?: "") }
    var autoDebit by rememberSaveable { mutableStateOf(existing?.autoDebit ?: false) }
    var notes by rememberSaveable { mutableStateOf(existing?.notes ?: "") }
    var showErrors by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val a = Fmt.parse(amount)
    val d = dueDay.trim().toIntOrNull()
    val t = tenure.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()

    val errors = buildMap<String, String> {
        if (name.isBlank()) put("name", "Give this expense a name")
        if (a == null || a <= 0) put("amount", "Enter the amount")
        if (d == null || d !in 1..31) put("due", "Day between 1 and 31")
        if (tenure.isNotBlank() && (t == null || t !in 1..600)) put("tenure", "1–600 months, or leave blank")
    }
    fun err(key: String) = if (showErrors) errors[key] else null

    fun build() = Expense(
        id = existing?.id ?: 0,
        name = name.trim(),
        category = category,
        kind = kind,
        amount = a ?: 0.0,
        frequency = frequency,
        dueDay = d ?: 1,
        startDate = startDate,
        tenureMonths = t,
        autoDebit = autoDebit,
        notes = notes.trim(),
    )

    val preview = if (errors.isEmpty()) build().status(LocalDate.now()) else null

    LoanlyScaffold(
        title = if (existing == null) "Add expense" else "Edit expense",
        onBack = onBack,
        actions = {
            if (existing != null) {
                IconButton(onClick = { confirmDelete = true }) { Icon(Lucide.Trash, contentDescription = "Delete expense") }
            }
        },
    ) { padding ->
        FormColumn(padding) {
            TextInput(name, { name = it }, "Expense name", supporting = "e.g. Rent, Electricity, Netflix, SIP", error = err("name"))
            DropdownInput(
                "Category", ExpenseCategory.entries, category, { it.label },
                {
                    category = it
                    kind = it.defaultKind
                },
                optionIcon = { it.icon },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberInput(amount, { amount = it }, "Amount", Modifier.weight(1.3f), prefix = "₹ ", error = err("amount"))
                DropdownInput("Every", Frequency.entries, frequency, { it.label }, { frequency = it }, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DateInput("Start date", startDate, { startDate = it }, Modifier.weight(1.4f))
                NumberInput(dueDay, { dueDay = it }, "Due day", Modifier.weight(1f), decimal = false, error = err("due"))
            }
            NumberInput(
                tenure, { tenure = it }, "Tenure (optional)",
                suffix = "months",
                decimal = false,
                error = err("tenure"),
                supporting = t?.let { "Ends after ${Fmt.duration(it)}" } ?: "Leave blank if it's ongoing",
            )

            Text("Type", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExpenseKind.entries.forEach { k ->
                    FilterChip(
                        selected = kind == k,
                        onClick = { kind = k },
                        label = { Text(k.label) },
                    )
                }
            }
            Text(kind.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            SwitchRow("Auto-debit", "Paid automatically from your account", autoDebit) { autoDebit = it }
            TextInput(notes, { notes = it }, "Notes (optional)", singleLine = false)

            if (preview != null) {
                AppCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                    Text("Preview", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    LabelValue("Monthly equivalent", Fmt.money(preview.monthly))
                    LabelValue("Yearly cost", Fmt.money(preview.monthly * 12))
                    LabelValue("Next due", preview.nextDueDate?.let(Fmt::date) ?: "Ended")
                    LabelValue(
                        "Remaining tenure",
                        preview.remainingMonths?.let(Fmt::duration) ?: "Ongoing",
                    )
                }
            }

            Button(
                onClick = {
                    showErrors = true
                    if (errors.isEmpty()) onSave(build())
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(if (existing == null) "Save expense" else "Update expense") }
        }
    }

    if (confirmDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${existing.name}?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete(existing)
                }) { Text("Delete", color = Semantic.Bad) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}
