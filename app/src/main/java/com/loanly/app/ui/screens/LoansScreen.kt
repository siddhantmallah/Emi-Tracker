@file:OptIn(ExperimentalMaterial3Api::class)

package com.loanly.app.ui.screens

import com.loanly.app.ads.BannerAd
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.loanly.app.domain.FinanceSummary
import com.loanly.app.domain.LoanStatus
import com.loanly.app.ui.components.*
import com.loanly.app.ui.theme.Semantic
import com.loanly.app.util.Fmt

@Composable
fun LoansScreen(summary: FinanceSummary?, onAdd: () -> Unit, onOpen: (Long) -> Unit) {
    LoanlyScaffold(
        title = "Loans & EMIs",
        floatingActionButton = {
            ExtendedFloatingActionButton(
                text = { Text("Add loan") },
                icon = { Icon(Lucide.Plus, contentDescription = null) },
                onClick = onAdd,
            )
        },
    ) { padding ->
        when {
            summary == null -> LoadingBox(padding)
            summary.loans.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                EmptyState(
                    Lucide.Landmark,
                    "No loans yet",
                    "Add home, car, personal loans or card EMIs to see remaining tenure, outstanding balance and your debt-free date.",
                ) {
                    Button(onClick = onAdd) { Text("Add your first loan") }
                }
            }
            else -> LazyColumn(contentPadding = listPadding(padding, 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { LoansSummary(summary) }
                items(summary.activeLoans, key = { it.loan.id }) { LoanCard(it, summary.today) { onOpen(it.loan.id) } }
                if (summary.closedLoans.isNotEmpty()) {
                    item { SectionTitle("Closed") }
                    items(summary.closedLoans, key = { it.loan.id }) { LoanCard(it, summary.today) { onOpen(it.loan.id) } }
                }
                item { BannerAd() }
            }
        }
    }
}

@Composable
private fun LoansSummary(s: FinanceSummary) {
    AppCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
        val onColor = MaterialTheme.colorScheme.onPrimaryContainer
        Text("Total outstanding", style = MaterialTheme.typography.labelMedium, color = onColor)
        Text(Fmt.money(s.totalOutstanding), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = onColor)
        Row(Modifier.fillMaxWidth()) {
            StatTile("Monthly EMI", Fmt.compact(s.totalEmi), Modifier.weight(1f))
            StatTile("Active loans", s.activeLoans.size.toString(), Modifier.weight(1f))
            StatTile("Debt-free", s.debtFreeDate?.let(Fmt::monthYear) ?: "—", Modifier.weight(1f))
        }
    }
}

@Composable
fun LoanCard(status: LoanStatus, today: java.time.LocalDate, onClick: () -> Unit) {
    val loan = status.loan
    val rateColor = when {
        loan.annualRate >= 16 -> Semantic.Bad
        loan.annualRate >= 11 -> Semantic.Warn
        else -> Semantic.Good
    }
    AppCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(loan.type.icon, MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(loan.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    loan.lender.ifBlank { loan.type.label },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(Fmt.money(loan.emi), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("EMI", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (status.isClosed) {
            Pill("Closed ${status.closureDate?.let(Fmt::monthYear) ?: ""}", Semantic.Good)
        } else {
            ActiveLoanProgress(status, rateColor, today)
        }
    }
}

@Composable
private fun ActiveLoanProgress(status: LoanStatus, rateColor: Color, today: java.time.LocalDate) {
    val loan = status.loan
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Outstanding ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(Fmt.money(status.outstanding), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Pill(Fmt.rate(loan.annualRate) + " p.a.", rateColor)
        }
        ThinProgress(status.repaidFraction, MaterialTheme.colorScheme.primary)
        Row {
            Text(
                "${Fmt.pct(status.repaidFraction.toDouble())} repaid · ${status.emisPaid}/${loan.tenureMonths} EMIs",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                status.monthsToClose?.let { "${Fmt.duration(it)} left" } ?: "Not reducing",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = if (status.monthsToClose == null) Semantic.Bad else Color.Unspecified,
            )
        }
        if (status.overdue.isNotEmpty()) {
            val n = status.overdue.size
            Pill(Fmt.overdueEmis(n, loan.emi), Semantic.Bad)
        } else status.nextDueDate?.let { due ->
            Text(
                "Next EMI ${Fmt.dayMonth(due)} · ${Fmt.dueIn(java.time.temporal.ChronoUnit.DAYS.between(today, due))}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
