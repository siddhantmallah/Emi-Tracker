@file:OptIn(ExperimentalMaterial3Api::class)

package com.loanly.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.loanly.app.data.Income
import com.loanly.app.data.IncomeType
import com.loanly.app.ui.components.*
import com.loanly.app.ui.theme.Semantic
import com.loanly.app.util.Fmt

@Composable
fun IncomeEditScreen(existing: Income?, onSave: (Income) -> Unit, onDelete: (Income) -> Unit, onBack: () -> Unit) {
    var source by rememberSaveable { mutableStateOf(existing?.source ?: "") }
    var type by rememberSaveable { mutableStateOf(existing?.type ?: IncomeType.SALARY) }
    var amount by rememberSaveable { mutableStateOf(existing?.amount?.let(Fmt::plain) ?: "") }
    var creditDay by rememberSaveable { mutableStateOf((existing?.creditDay ?: 1).toString()) }
    var notes by rememberSaveable { mutableStateOf(existing?.notes ?: "") }
    var showErrors by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val a = Fmt.parse(amount)
    val d = creditDay.trim().toIntOrNull()
    val errors = buildMap<String, String> {
        if (source.isBlank()) put("source", "Name this income source")
        if (a == null || a <= 0) put("amount", "Enter the monthly amount")
        if (d == null || d !in 1..31) put("day", "Day between 1 and 31")
    }
    fun err(key: String) = if (showErrors) errors[key] else null

    LoanlyScaffold(
        title = if (existing == null) "Add income" else "Edit income",
        onBack = onBack,
        actions = {
            if (existing != null) {
                IconButton(onClick = { confirmDelete = true }) { Icon(Lucide.Trash, contentDescription = "Delete income") }
            }
        },
    ) { padding ->
        FormColumn(padding) {
            TextInput(source, { source = it }, "Source", supporting = "e.g. Salary, Rent from flat, Freelance", error = err("source"))
            DropdownInput("Type", IncomeType.entries, type, { it.label }, { type = it }, optionIcon = { it.icon })
            NumberInput(
                amount, { amount = it }, "Monthly amount (in hand)",
                prefix = "₹ ",
                error = err("amount"),
                supporting = "Use take-home pay after tax and deductions",
            )
            NumberInput(creditDay, { creditDay = it }, "Credited on day", decimal = false, error = err("day"))
            TextInput(notes, { notes = it }, "Notes (optional)", singleLine = false)

            Button(
                onClick = {
                    showErrors = true
                    if (errors.isEmpty()) {
                        onSave(
                            Income(
                                id = existing?.id ?: 0,
                                source = source.trim(),
                                type = type,
                                amount = a!!,
                                creditDay = d!!,
                                notes = notes.trim(),
                            ),
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(if (existing == null) "Save income" else "Update income") }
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
