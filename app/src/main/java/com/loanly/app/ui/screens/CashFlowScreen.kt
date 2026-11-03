@file:OptIn(ExperimentalMaterial3Api::class)

package com.loanly.app.ui.screens

import com.loanly.app.ads.BannerAd
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.loanly.app.data.Frequency
import com.loanly.app.data.Income
import com.loanly.app.domain.ExpenseStatus
import com.loanly.app.domain.FinanceSummary
import com.loanly.app.ui.components.*
import com.loanly.app.ui.theme.FlowColors
import com.loanly.app.ui.theme.Semantic
import com.loanly.app.util.Fmt

@Composable
fun CashFlowScreen(
    summary: FinanceSummary?,
    onAddExpense: () -> Unit,
    onEditExpense: (Long) -> Unit,
    onAddIncome: () -> Unit,
    onEditIncome: (Long) -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }

    LoanlyScaffold(
        title = "Cash flow",
        floatingActionButton = {
            ExtendedFloatingActionButton(
                text = { Text(if (tab == 0) "Add expense" else "Add income") },
                icon = { Icon(Lucide.Plus, contentDescription = null) },
                onClick = if (tab == 0) onAddExpense else onAddIncome,
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Expenses") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Income") })
            }
            if (summary == null) {
                LoadingBox(PaddingValues())
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = padding.calculateBottomPadding() + 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item { FlowSummary(summary) }
                    if (tab == 0) {
                        expenseItems(summary, onAddExpense, onEditExpense)
                    } else {
                        incomeItems(summary, onAddIncome, onEditIncome)
                    }
                    item { BannerAd() }
                }
            }
        }
    }
}

@Composable
private fun FlowSummary(s: FinanceSummary) {
    AppCard {
        Row(Modifier.fillMaxWidth()) {
            StatTile("Income", Fmt.compact(s.monthlyIncome), Modifier.weight(1f))
            StatTile("EMIs", Fmt.compact(s.totalEmi), Modifier.weight(1f))
            StatTile("Expenses", Fmt.compact(s.totalExpenses), Modifier.weight(1f))
            StatTile("Free", Fmt.compact(s.freeCash), Modifier.weight(1f), valueColor = if (s.freeCash >= 0) Semantic.Good else Semantic.Bad)
        }
        if (s.totalExpenses > 0) {
            val total = s.totalExpenses
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (s.needs > 0) Box(Modifier.weight((s.needs / total).toFloat())) { ThinProgress(1f, FlowColors.Needs) }
                if (s.wants > 0) Box(Modifier.weight((s.wants / total).toFloat())) { ThinProgress(1f, FlowColors.Wants) }
                if (s.savingContributions > 0) Box(Modifier.weight((s.savingContributions / total).toFloat())) { ThinProgress(1f, FlowColors.Savings) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Needs ${Fmt.compact(s.needs)}", style = MaterialTheme.typography.labelSmall, color = FlowColors.Needs)
                Text("Wants ${Fmt.compact(s.wants)}", style = MaterialTheme.typography.labelSmall, color = FlowColors.Wants)
                Text("Saving ${Fmt.compact(s.savingContributions)}", style = MaterialTheme.typography.labelSmall, color = FlowColors.Savings)
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.expenseItems(
    s: FinanceSummary,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
) {
    if (s.expenses.isEmpty()) {
        item {
            EmptyState(
                Lucide.ReceiptText,
                "No expenses yet",
                "Add rent, bills, groceries, subscriptions, SIPs and other recurring payments with their due dates.",
            ) { Button(onClick = onAdd) { Text("Add an expense") } }
        }
        return
    }
    if (s.categoryTotals.isNotEmpty()) {
        item {
            val max = s.categoryTotals.first().second
            AppCard {
                CardTitle("By category", "Monthly equivalent")
                s.categoryTotals.take(8).forEach { (category, amount) ->
                    HBarRow(category.label, Fmt.money(amount), (amount / max).toFloat(), category.defaultKind.color, category.icon)
                }
            }
        }
    }
    val active = s.activeExpenses
    val ended = s.expenses.filter { !it.isActive }
    item { SectionTitle("Recurring expenses (${active.size})") }
    items(active, key = { it.expense.id }) { ExpenseRow(it) { onEdit(it.expense.id) } }
    if (ended.isNotEmpty()) {
        item { SectionTitle("Ended") }
        items(ended, key = { it.expense.id }) { ExpenseRow(it) { onEdit(it.expense.id) } }
    }
}

@Composable
private fun ExpenseRow(status: ExpenseStatus, onClick: () -> Unit) {
    val e = status.expense
    AppCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(e.category.icon, e.kind.color)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(e.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${e.frequency.label} · due ${Fmt.ordinal(e.dueDay)}" + if (e.autoDebit) " · auto-debit" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val tenureText = when {
                    !status.isActive -> "Ended ${status.endDate?.let(Fmt::monthYear) ?: ""}"
                    status.remainingMonths == null -> "Ongoing"
                    else -> "${Fmt.duration(status.remainingMonths)} left · ends ${status.endDate?.let(Fmt::monthYear) ?: ""}"
                }
                Text(tenureText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                status.nextDueDate?.let {
                    Text("Next: ${Fmt.dayMonth(it)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(Fmt.money(e.amount), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (e.frequency != Frequency.MONTHLY) {
                    Text("${Fmt.money(status.monthly)}/mo", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Pill(e.kind.label, e.kind.color)
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.incomeItems(
    s: FinanceSummary,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
) {
    if (s.incomes.isEmpty()) {
        item {
            EmptyState(
                Lucide.Banknote,
                "No income added",
                "Add your salary and any other monthly income to unlock savings and payoff insights.",
            ) { Button(onClick = onAdd) { Text("Add income") } }
        }
        return
    }
    item { SectionTitle("Monthly income (${s.incomes.size})") }
    items(s.incomes, key = { it.id }) { IncomeRow(it, s.monthlyIncome) { onEdit(it.id) } }
}

@Composable
private fun IncomeRow(income: Income, total: Double, onClick: () -> Unit) {
    AppCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(income.type.icon, Semantic.Good)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(income.source, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "${income.type.label} · credited on ${Fmt.ordinal(income.creditDay)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(Fmt.money(income.amount), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Semantic.Good)
                if (total > 0) {
                    Text("${Fmt.pct(income.amount / total)} of total", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
