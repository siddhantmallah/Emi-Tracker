@file:OptIn(ExperimentalMaterial3Api::class)

package com.loanly.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.loanly.app.ads.BannerAd
import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.MessageKind
import com.loanly.app.data.ReviewState
import com.loanly.app.domain.DueItem
import com.loanly.app.domain.Severity
import com.loanly.app.scan.MessageMatcher
import com.loanly.app.scan.receivedOn
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import com.loanly.app.domain.FinanceSummary
import com.loanly.app.domain.InsightsEngine
import com.loanly.app.ui.components.*
import com.loanly.app.ui.theme.LocalGlass
import com.loanly.app.ui.theme.FlowColors
import com.loanly.app.ui.theme.Semantic
import com.loanly.app.util.Fmt

@Composable
fun DashboardScreen(
    summary: FinanceSummary?,
    onAddIncome: () -> Unit,
    onAddLoan: () -> Unit,
    onAddExpense: () -> Unit,
    onOpenLoan: (Long) -> Unit,
    onOpenExpense: (Long) -> Unit,
    onOpenPlan: () -> Unit,
    onOpenCashFlow: () -> Unit,
    onOpenMessages: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCalculator: () -> Unit,
    onTickDue: (DueItem) -> Unit,
    autoTracking: Boolean,
    messages: List<DetectedMessage>,
    onLoadSample: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }

    LoanlyScaffold(
        title = "EMI Track",
        actions = {
            IconButton(onClick = onOpenSettings) { Icon(Lucide.Settings, contentDescription = "Settings") }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Lucide.EllipsisVertical, contentDescription = "More options")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Auto-track from SMS & email") },
                        leadingIcon = { Icon(Lucide.MessageSquareText, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onOpenMessages()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("EMI calculator") },
                        leadingIcon = { Icon(Lucide.Calculator, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onOpenCalculator()
                        },
                    )
                }
            }
        },
    ) { padding ->
        when {
            summary == null -> LoadingBox(padding)
            summary.isEmpty -> Welcome(padding, onAddIncome, onAddLoan, onAddExpense, onLoadSample)
            else -> DashboardContent(
                summary, padding, onAddIncome, onAddLoan, onOpenLoan, onOpenExpense, onOpenPlan, onOpenCashFlow,
                onOpenMessages, onTickDue, autoTracking, messages,
            )
        }
    }
}

/** Card and credit-line bills read from messages, shown alongside EMIs and planned bills. */
private fun billsFromMessages(messages: List<DetectedMessage>, today: LocalDate): List<DueItem> = messages
    .filter { m ->
        val due = m.dueDate
        m.kind == MessageKind.CARD_BILL && m.amount != null && due != null && !due.isBefore(today) &&
            ChronoUnit.DAYS.between(m.receivedOn(), today) <= MessageMatcher.REVIEW_WINDOW_DAYS
    }
    // Banks send several reminders per bill; keep the latest one.
    .groupBy { (it.lender ?: it.sender) to it.dueDate }
    .map { (_, list) -> list.maxBy { it.receivedAt } }
    .map { m ->
        DueItem(
            title = (m.lender ?: "Card") + " bill",
            subtitle = "Bill due · from your messages",
            amount = m.amount!!,
            date = m.dueDate!!,
            daysAway = ChronoUnit.DAYS.between(today, m.dueDate),
            isLoan = false,
            refId = -1,
        )
    }

@Composable
private fun DashboardContent(
    s: FinanceSummary,
    padding: PaddingValues,
    onAddIncome: () -> Unit,
    onAddLoan: () -> Unit,
    onOpenLoan: (Long) -> Unit,
    onOpenExpense: (Long) -> Unit,
    onOpenPlan: () -> Unit,
    onOpenCashFlow: () -> Unit,
    onOpenMessages: () -> Unit,
    onTickDue: (DueItem) -> Unit,
    autoTracking: Boolean,
    messages: List<DetectedMessage>,
) {
    val insights = remember(s) { InsightsEngine.generate(s).filter { it.severity != Severity.GOOD } }
    val dues = remember(s, messages) {
        (s.upcomingDues(30) + billsFromMessages(messages, s.today)).sortedWith(compareBy<DueItem> { it.date }.thenByDescending { it.amount })
    }
    val reviewCount = remember(messages) { messages.count { it.state == ReviewState.NEW } }

    LazyColumn(contentPadding = listPadding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { HeroCard(s) }
        if (s.monthlyIncome <= 0) {
            item {
                NudgeCard(
                    "Add your monthly income",
                    "Your savings rate, health score and payoff plan all depend on it.",
                    "Add income",
                    onAddIncome,
                )
            }
        } else {
            item { HealthCard(s) }
        }
        item { DebtFreeCard(s, onOpenPlan, onAddLoan) }
        item { MoneyFlowCard(s, onOpenCashFlow) }
        item {
            UpcomingCard(dues, onTickDue) { d ->
                when {
                    d.refId < 0 -> onOpenMessages()
                    d.isLoan -> onOpenLoan(d.refId)
                    else -> onOpenExpense(d.refId)
                }
            }
        }
        item { AutoTrackCard(autoTracking, reviewCount, onOpenMessages) }
        if (insights.isNotEmpty()) {
            item { SectionTitle("Top insights", actionLabel = "See all", onAction = onOpenPlan) }
            items(insights.take(3)) { InsightCard(it, compact = true) }
        }
        item { BannerAd() }
    }
}

@Composable
private fun HeroCard(s: FinanceSummary) {
    val onHero = LocalGlass.current.onHero
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(LocalGlass.current.hero)
            .padding(20.dp),
    ) {
        Column {
            Text("Free cash every month", style = MaterialTheme.typography.labelLarge, color = onHero.copy(alpha = 0.85f))
            Text(
                Fmt.money(s.freeCash),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = onHero,
            )
            if (s.monthlyIncome > 0) {
                Text(
                    "${Fmt.pct(s.savingsRate)} savings rate · ${Fmt.pct(s.totalOutflow / s.monthlyIncome)} of income committed",
                    style = MaterialTheme.typography.bodySmall,
                    color = onHero.copy(alpha = 0.85f),
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth()) {
                HeroStat("Income", s.monthlyIncome, Modifier.weight(1f))
                HeroStat("EMIs", s.totalEmi, Modifier.weight(1f))
                HeroStat("Expenses", s.totalExpenses, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HeroStat(label: String, value: Double, modifier: Modifier) {
    val onHero = LocalGlass.current.onHero
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = onHero.copy(alpha = 0.75f))
        Text(Fmt.compact(value), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = onHero)
    }
}

@Composable
private fun NudgeCard(title: String, message: String, action: String, onClick: () -> Unit) {
    AppCard(containerColor = MaterialTheme.colorScheme.tertiaryContainer) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onTertiaryContainer)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
        FilledTonalButton(onClick = onClick) { Text(action) }
    }
}

@Composable
private fun HealthCard(s: FinanceSummary) {
    val color = scoreColor(s.healthScore)
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ScoreGauge(s.healthScore, color, Modifier.size(108.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text("Financial health", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(s.healthLabel, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = color)
                Spacer(Modifier.height(4.dp))
                LabelValue("Savings rate", Fmt.pct(s.savingsRate), if (s.savingsRate >= 0.2) Semantic.Good else Semantic.Warn)
                LabelValue("EMI to income", Fmt.pct(s.debtToIncome), dtiColor(s.debtToIncome))
                LabelValue("Essentials + EMIs", Fmt.pct((s.needs + s.totalEmi) / s.monthlyIncome))
            }
        }
    }
}

@Composable
private fun DebtFreeCard(s: FinanceSummary, onOpenPlan: () -> Unit, onAddLoan: () -> Unit) {
    if (s.activeLoans.isEmpty()) {
        AppCard(onClick = onAddLoan) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Lucide.PartyPopper, Semantic.Good)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("No active loans", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Add a loan or EMI to track its payoff.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        return
    }
    AppCard(onClick = onOpenPlan) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Lucide.Flag, MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Debt-free by", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val date = s.debtFreeDate
                Text(
                    if (date != null) Fmt.monthYear(date) else "Never at current EMIs",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (date != null) Color.Unspecified else Semantic.Bad,
                )
                s.monthsToDebtFree?.let {
                    Text("${Fmt.duration(it)} to go", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Icon(Lucide.ChevronRight, contentDescription = null)
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            StatTile("Outstanding", Fmt.compact(s.totalOutstanding), Modifier.weight(1f))
            StatTile("Interest left", Fmt.compact(s.totalRemainingInterest), Modifier.weight(1f), valueColor = Semantic.Bad)
            StatTile("Avg. rate", Fmt.rate(Math.round(s.weightedRate * 100) / 100.0), Modifier.weight(1f))
        }
        Text(
            "Tap to see how to close your loans faster",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun MoneyFlowCard(s: FinanceSummary, onOpenCashFlow: () -> Unit) {
    val slices = listOf(
        Slice("EMIs", s.totalEmi, FlowColors.Emi),
        Slice("Needs", s.needs, FlowColors.Needs),
        Slice("Wants", s.wants, FlowColors.Wants),
        Slice("SIP & savings", s.savingContributions, FlowColors.Savings),
        Slice("Free cash", s.freeCash.coerceAtLeast(0.0), FlowColors.Free),
    ).filter { it.value > 0 }
    val base = maxOf(s.monthlyIncome, s.totalOutflow)

    AppCard(onClick = onOpenCashFlow) {
        CardTitle("Where your money goes", "Per month, as a share of ${if (s.monthlyIncome >= s.totalOutflow) "income" else "spending"}")
        Row(verticalAlignment = Alignment.CenterVertically) {
            DonutChart(slices, Modifier.size(132.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Income", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(Fmt.compact(s.monthlyIncome), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                slices.forEach { slice ->
                    LegendRow(slice.color, slice.label, Fmt.compact(slice.value), if (base > 0) Fmt.pct(slice.value / base) else null)
                }
            }
        }
        if (s.freeCash < 0) {
            Text(
                "You're short by ${Fmt.money(-s.freeCash)} every month.",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = Semantic.Bad,
            )
        }
    }
}

@Composable
private fun AutoTrackCard(enabled: Boolean, reviewCount: Int, onOpen: () -> Unit) {
    AppCard(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Lucide.MessageSquareText, if (enabled) Semantic.Good else MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (enabled) "Tracking your bank messages" else "Auto-track loans from SMS & email",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    when {
                        !enabled -> "Tick EMIs automatically and catch bounces, dues and rate changes."
                        reviewCount > 0 -> "$reviewCount message${if (reviewCount > 1) "s need" else " needs"} your review"
                        else -> "EMIs, dues, bounces and spending are checked as messages arrive."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (enabled && reviewCount > 0) Semantic.Warn else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Lucide.ChevronRight, contentDescription = null)
        }
    }
}

@Composable
private fun UpcomingCard(dues: List<DueItem>, onTickDue: (DueItem) -> Unit, onOpen: (DueItem) -> Unit) {
    AppCard {
        CardTitle("Upcoming payments", "Next 30 days · ${Fmt.money(dues.sumOf { it.amount })}")
        if (dues.isEmpty()) {
            Text("Nothing due in the next 30 days.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        dues.take(6).forEach { d ->
            val tick: (() -> Unit)? = if (d.isLoan && d.instalment != null) { { onTickDue(d) } } else null
            DueRow(d, tick) { onOpen(d) }
        }
        if (dues.size > 6) {
            Text("+${dues.size - 6} more", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DueRow(d: DueItem, onTick: (() -> Unit)?, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .width(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(d.date.dayOfMonth.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(Fmt.monthShort(d.date), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(d.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(d.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(Fmt.money(d.amount), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Pill(
                Fmt.dueIn(d.daysAway),
                when {
                    d.daysAway < 0 -> Semantic.Bad
                    d.daysAway <= 2 -> Semantic.Warn
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        if (onTick != null) {
            IconButton(onClick = onTick) {
                Icon(Lucide.CircleCheck, contentDescription = "Mark EMI paid", tint = Semantic.Good)
            }
        }
    }
}

@Composable
private fun Welcome(
    padding: PaddingValues,
    onAddIncome: () -> Unit,
    onAddLoan: () -> Unit,
    onAddExpense: () -> Unit,
    onLoadSample: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(16.dp))
        IconBadge(Lucide.PiggyBank, MaterialTheme.colorScheme.primary, 88.dp)
        Text("Welcome to EMI Track", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "Track every EMI and monthly bill, see where your money goes, and get a clear plan to become debt-free sooner.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        StepCard(1, "Add your monthly income", Lucide.Banknote, onAddIncome)
        StepCard(2, "Add your loans & EMIs", Lucide.Landmark, onAddLoan)
        StepCard(3, "Add monthly expenses", Lucide.ReceiptText, onAddExpense)
        TextButton(onClick = onLoadSample) { Text("Explore with sample data") }
    }
}

@Composable
private fun StepCard(step: Int, label: String, icon: ImageVector, onClick: () -> Unit) {
    AppCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Step $step", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            Icon(Lucide.ChevronRight, contentDescription = null)
        }
    }
}
