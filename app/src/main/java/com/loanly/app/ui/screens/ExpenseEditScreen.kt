@file:OptIn(ExperimentalMaterial3Api::class)

package com.loanly.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.loanly.app.data.Expense
import com.loanly.app.data.ExpenseCategory
import com.loanly.app.data.ExpenseKind
import com.loanly.app.data.Frequency
import com.loanly.app.domain.ContextEngine
import com.loanly.app.domain.FinanceSummary
import com.loanly.app.domain.status
import com.loanly.app.ui.components.*
import com.loanly.app.ui.theme.Semantic
import com.loanly.app.util.Fmt
import java.time.LocalDate

@Composable
fun ExpenseEditScreen(
    existing: Expense?,
    summary: FinanceSummary?,
    onSave: (Expense) -> Unit,
    onDelete: (Expense) -> Unit,
    onBack: () -> Unit,
    /** A new expense filled in for the user to check, like a yearly bill found in last year's messages. */
    draft: Expense? = null,
) {
    val start = existing ?: draft
    var name by rememberSaveable { mutableStateOf(start?.name ?: "") }
    var category by rememberSaveable { mutableStateOf(start?.category ?: ExpenseCategory.GROCERIES) }
    var categoryTouched by rememberSaveable { mutableStateOf(start != null) }
    var autoPicked by remember { mutableStateOf(false) }
    var kind by rememberSaveable { mutableStateOf(start?.kind ?: category.defaultKind) }
    var amount by rememberSaveable { mutableStateOf(start?.amount?.let(Fmt::plain) ?: "") }
    var frequency by rememberSaveable { mutableStateOf(start?.frequency ?: Frequency.MONTHLY) }
    var frequencyTouched by rememberSaveable { mutableStateOf(start != null) }
    var dueDay by rememberSaveable { mutableIntStateOf(start?.dueDay ?: LocalDate.now().dayOfMonth) }
    var startDate by rememberSaveable { mutableStateOf(start?.startDate ?: LocalDate.now()) }
    var tenure by rememberSaveable { mutableStateOf(start?.tenureMonths?.toString() ?: "") }
    var autoDebit by rememberSaveable { mutableStateOf(start?.autoDebit ?: false) }
    var notes by rememberSaveable { mutableStateOf(start?.notes ?: "") }
    var more by rememberSaveable { mutableStateOf(start?.tenureMonths != null || !start?.notes.isNullOrBlank()) }
    var showErrors by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val a = Fmt.parse(amount)
    val t = tenure.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
    val errors = buildMap<String, String> {
        if (name.isBlank()) put("name", "Give this expense a name")
        if (a == null || a <= 0) put("amount", "Type how much it costs")
        if (tenure.isNotBlank() && (t == null || t !in 1..600)) put("tenure", "1–600 months, or leave blank")
    }
    fun err(key: String) = if (showErrors) errors[key] else null

    fun pickCategory(c: ExpenseCategory) {
        category = c
        kind = c.defaultKind
    }

    val draft = Expense(
        id = existing?.id ?: 0,
        name = name.trim().ifBlank { category.label },
        category = category,
        kind = kind,
        amount = a ?: 0.0,
        frequency = frequency,
        dueDay = dueDay,
        startDate = startDate,
        tenureMonths = t,
        autoDebit = autoDebit,
        notes = notes.trim(),
    )
    val valid = a != null && a > 0 && (tenure.isBlank() || (t != null && t in 1..600))
    val impact = remember(summary, draft, valid) { if (summary == null || !valid) null else ContextEngine.withExpense(summary, existing, draft) }
    val preview = remember(draft, valid) { if (valid) draft.status(LocalDate.now()) else null }
    val tint by animateColorAsState(category.tint, label = "tint")
    val every = when (frequency) {
        Frequency.MONTHLY -> "every month"
        Frequency.QUARTERLY -> "every 3 months"
        Frequency.HALF_YEARLY -> "every 6 months"
        Frequency.YEARLY -> "every year"
    }

    LoanlyScaffold(
        title = if (existing == null) "New expense" else "Edit expense",
        onBack = onBack,
        actions = {
            if (existing != null) {
                IconButton(onClick = { confirmDelete = true }) { Icon(Lucide.Trash, contentDescription = "Delete expense") }
            }
        },
    ) { padding ->
        FormColumn(padding) {
            AmountHero(
                amount, { amount = it },
                label = "How much",
                color = tint,
                suffix = every,
                error = err("amount"),
                autoFocus = existing == null,
                modifier = Modifier.popIn(0),
                decoration = {
                    BlobIcon(category.icon, Color.White.copy(alpha = 0.45f), Modifier.align(Alignment.TopEnd).padding(16.dp), size = 52.dp)
                },
            )

            FieldLabel("What for?")
            TextInput(
                name,
                {
                    name = it
                    if (!categoryTouched) {
                        ContextEngine.guessCategory(it)?.let { c ->
                            if (c != category) pickCategory(c)
                            autoPicked = true
                        }
                    }
                    if (!frequencyTouched) ContextEngine.guessFrequency(it, category)?.let { f -> frequency = f }
                },
                "e.g. Rent, Netflix, Electricity, SIP",
                error = err("name"),
            )
            if (autoPicked && !categoryTouched) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp)) {
                    Icon(Lucide.Sparkles, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "Filed under ${category.label} · ${kind.label.lowercase()}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            FieldLabel("Category", trailing = category.label)
            val listState = rememberLazyListState(initialFirstVisibleItemIndex = ExpenseCategory.entries.indexOf(category).coerceAtLeast(0))
            LaunchedEffect(category) { listState.animateScrollToItem((ExpenseCategory.entries.indexOf(category) - 1).coerceAtLeast(0)) }
            LazyRow(
                state = listState,
                modifier = Modifier.bleed(16.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(ExpenseCategory.entries) { c ->
                    BlobChoice(c.label, c.icon, c.tint, c == category, {
                        categoryTouched = true
                        pickCategory(c)
                        if (!frequencyTouched) ContextEngine.guessFrequency(name, c)?.let { f -> frequency = f }
                    })
                }
            }

            FieldLabel("How often")
            LiquidSegmented(
                listOf("Month", "Quarter", "Half-yr", "Year"),
                Frequency.entries.indexOf(frequency),
                {
                    frequency = Frequency.entries[it]
                    frequencyTouched = true
                },
                height = 46.dp,
            )

            FieldLabel("Due on", trailing = "the ${Fmt.ordinal(dueDay)}")
            DayStrip(dueDay, { dueDay = it }, highlight = summary?.incomes?.map { it.creditDay }?.toSet().orEmpty())
            if (!summary?.incomes.isNullOrEmpty()) {
                val payday = summary!!.incomes.maxBy { it.amount }.creditDay
                Text(
                    if (dueDay >= payday) "Due after payday (the ${Fmt.ordinal(payday)}): easy to cover."
                    else "Due before payday (the ${Fmt.ordinal(payday)}): keep it in the account.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }

            FieldLabel("It's a", trailing = kind.description)
            LiquidSegmented(
                ExpenseKind.entries.map { it.label },
                ExpenseKind.entries.indexOf(kind),
                { kind = ExpenseKind.entries[it] },
                height = 46.dp,
            )

            SwitchRow("Auto-debit", "Paid automatically from your account", autoDebit) { autoDebit = it }

            ImpactCard(
                impact,
                extra = impact?.let { i ->
                    buildList {
                        preview?.let { add("${Fmt.money(it.monthly * 12)} a year") }
                        i.categoryRank?.let { add(if (it == 1) "your biggest category" else "your #$it category of ${i.categoryCount}") }
                    }.joinToString(" · ").ifBlank { null }
                },
            )

            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { more = !more }.padding(vertical = 10.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("More details", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                Text(
                    if (more) "Hide" else "Start date, end, notes",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AnimatedVisibility(more, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    DateInput("Started on", startDate, { startDate = it })
                    NumberInput(
                        tenure, { tenure = it }, "Ends after (optional)",
                        suffix = "months",
                        decimal = false,
                        error = err("tenure"),
                        supporting = t?.let { "Ends ${Fmt.monthYear(startDate.plusMonths(it.toLong()))}" } ?: "Leave blank if it's ongoing",
                    )
                    TextInput(notes, { notes = it }, "Notes (optional)", singleLine = false)
                }
            }

            InkButton(
                if (existing == null) "Save expense" else "Update expense",
                {
                    showErrors = true
                    if (errors.isEmpty()) onSave(draft.copy(name = name.trim()))
                },
                icon = Lucide.Check,
            )
            Spacer(Modifier.height(8.dp))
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
