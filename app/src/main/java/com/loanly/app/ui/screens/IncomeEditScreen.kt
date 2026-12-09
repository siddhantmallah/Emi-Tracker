@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.loanly.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.loanly.app.data.Income
import com.loanly.app.data.IncomeType
import com.loanly.app.domain.ContextEngine
import com.loanly.app.domain.FinanceSummary
import com.loanly.app.ui.components.*
import com.loanly.app.ui.theme.Semantic
import com.loanly.app.util.Fmt

@Composable
fun IncomeEditScreen(
    existing: Income?,
    summary: FinanceSummary?,
    onSave: (Income) -> Unit,
    onDelete: (Income) -> Unit,
    onBack: () -> Unit,
) {
    var source by rememberSaveable { mutableStateOf(existing?.source ?: "") }
    var type by rememberSaveable { mutableStateOf(existing?.type ?: IncomeType.SALARY) }
    var typeTouched by rememberSaveable { mutableStateOf(existing != null) }
    var amount by rememberSaveable { mutableStateOf(existing?.amount?.let(Fmt::plain) ?: "") }
    var creditDay by rememberSaveable { mutableIntStateOf(existing?.creditDay ?: ContextEngine.usualCreditDay(IncomeType.SALARY)) }
    var dayTouched by rememberSaveable { mutableStateOf(existing != null) }
    var notes by rememberSaveable { mutableStateOf(existing?.notes ?: "") }
    var showErrors by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val a = Fmt.parse(amount)
    val errors = buildMap<String, String> {
        if (source.isBlank()) put("source", "Give it a name")
        if (a == null || a <= 0) put("amount", "Type the amount that reaches your account")
    }
    fun err(key: String) = if (showErrors) errors[key] else null

    fun pickType(t: IncomeType) {
        type = t
        if (!dayTouched) creditDay = ContextEngine.usualCreditDay(t)
    }

    val draft = Income(id = existing?.id ?: 0, source = source.trim().ifBlank { type.label }, type = type, amount = a ?: 0.0, creditDay = creditDay, notes = notes.trim())
    val impact = remember(summary, draft) {
        if (summary == null || a == null || a <= 0) null else ContextEngine.withIncome(summary, existing, draft)
    }
    val others = summary?.incomes?.filter { it.id != existing?.id }.orEmpty()
    val share = if (a != null && a > 0) a / (others.sumOf { it.amount } + a) else null
    val tint by animateColorAsState(type.tint, label = "tint")

    LoanlyScaffold(
        title = if (existing == null) "New income" else "Edit income",
        onBack = onBack,
        actions = {
            if (existing != null) {
                IconButton(onClick = { confirmDelete = true }) { Icon(Lucide.Trash, contentDescription = "Delete income") }
            }
        },
    ) { padding ->
        FormColumn(padding) {
            AmountHero(
                amount, { amount = it },
                label = "Reaches your account",
                color = tint,
                error = err("amount"),
                autoFocus = existing == null,
                modifier = Modifier.popIn(0),
                decoration = {
                    MorphBlob(Color.White.copy(alpha = 0.32f), Modifier.size(170.dp).align(Alignment.TopEnd).offset(x = 50.dp, y = (-50).dp))
                },
            )
            Text(
                "Use take-home pay, after tax and deductions.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp),
            )

            FieldLabel("What kind?")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                IncomeType.entries.forEach { t ->
                    BlobChoice(t.label, t.icon, t.tint, type == t, {
                        typeTouched = true
                        pickType(t)
                    })
                }
            }

            FieldLabel("Name it")
            TextInput(
                source,
                {
                    source = it
                    if (!typeTouched) ContextEngine.guessIncomeType(it)?.let(::pickType)
                },
                "e.g. Salary, Rent from flat",
                error = err("source"),
            )
            val suggestions = remember(type, others, source) {
                ContextEngine.incomeNames(type, others).filter { !it.equals(source.trim(), ignoreCase = true) }
            }
            SuggestionChips(suggestions.filter { source.isBlank() || it.startsWith(source.trim(), ignoreCase = true) }, { source = it })

            FieldLabel("Lands on", trailing = "the ${Fmt.ordinal(creditDay)} of every month")
            DayStrip(creditDay, {
                creditDay = it
                dayTouched = true
            })

            ImpactCard(
                impact,
                extra = share?.takeIf { others.isNotEmpty() }?.let { "This is ${Fmt.pct(it)} of your income." },
            )

            TextInput(notes, { notes = it }, "Notes (optional)", singleLine = false)

            InkButton(
                if (existing == null) "Save income" else "Update income",
                {
                    showErrors = true
                    if (errors.isEmpty()) onSave(draft.copy(source = source.trim()))
                },
                icon = Lucide.Check,
            )
            Spacer(Modifier.height(8.dp))
        }
    }

    if (confirmDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${existing.source}?") },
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
