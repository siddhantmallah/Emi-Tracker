@file:OptIn(ExperimentalMaterial3Api::class)

package com.loanly.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.loanly.app.ads.BannerAd
import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.MessageKind
import com.loanly.app.data.Region
import com.loanly.app.data.ReviewState
import com.loanly.app.domain.BounceGuardReport
import com.loanly.app.domain.BudgetReport
import com.loanly.app.domain.CardTracker
import com.loanly.app.domain.CardsOverview
import com.loanly.app.domain.ContextEngine
import com.loanly.app.domain.DueItem
import com.loanly.app.domain.FinanceSummary
import com.loanly.app.domain.GuardLevel
import com.loanly.app.domain.Insight
import com.loanly.app.domain.InsightsEngine
import com.loanly.app.domain.Nudge
import com.loanly.app.domain.NudgeAction
import com.loanly.app.domain.PayoffPlanner
import com.loanly.app.domain.Severity
import com.loanly.app.domain.SpendReport
import com.loanly.app.domain.Tone
import com.loanly.app.scan.MessageMatcher
import com.loanly.app.scan.receivedOn
import com.loanly.app.ui.components.*
import com.loanly.app.ui.components.LocalRailPadding
import com.loanly.app.ui.components.Panes
import com.loanly.app.ui.components.ReadableWidth
import com.loanly.app.ui.components.SpendMeter
import com.loanly.app.ui.components.WideWidth
import com.loanly.app.ui.components.WidthClass
import com.loanly.app.ui.components.widthClass
import com.loanly.app.ui.theme.Bento
import com.loanly.app.ui.theme.FlowColors
import com.loanly.app.ui.theme.HeroNumber
import com.loanly.app.ui.theme.LocalGlass
import com.loanly.app.ui.theme.Semantic
import com.loanly.app.util.Fmt
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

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
    onOpenSpending: () -> Unit,
    spend: SpendReport?,
    guard: BounceGuardReport?,
    onOpenGuard: () -> Unit,
    budgets: BudgetReport? = null,
    onOpenBudgets: () -> Unit = {},
    onTickDue: (DueItem) -> Unit,
    autoTracking: Boolean,
    messages: List<DetectedMessage>,
    onLoadSample: () -> Unit,
    region: Region,
    onRegionChange: (Region) -> Unit,
    signedIn: Boolean,
    onSignIn: () -> Unit,
    askAnalytics: Boolean,
    onAnswerAnalytics: (Boolean) -> Unit,
    cards: CardsOverview? = null,
    onOpenCard: (Long) -> Unit = {},
    lookouts: List<Nudge> = emptyList(),
    onNudge: (NudgeAction) -> Unit = {},
) {
    val bottomBar = LocalBottomBarPadding.current
    val wide = widthClass() == WidthClass.EXPANDED
    Box(Modifier.fillMaxSize().padding(start = LocalRailPadding.current)) {
    // The whole width scrolls; the tiles sit in a centred column (two side by side when wide).
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.statusBars),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
    Column(
        Modifier
            .widthIn(max = if (wide) WideWidth else ReadableWidth)
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomBar + 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Header(region, onRegionChange, onAddLoan, onAddExpense, onAddIncome, onOpenSettings, onOpenMessages, onOpenCalculator, context = summary?.let { ContextEngine.headline(it) })
        if (askAnalytics) AnalyticsConsentTile(onAnswerAnalytics)
        when {
            summary == null -> Box(Modifier.fillMaxWidth().height(320.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            // Cards count as a start too: someone who only tracks cards gets the dashboard.
            summary.isEmpty && cards?.cards.isNullOrEmpty() -> Welcome(onAddIncome, onAddLoan, onAddExpense, onLoadSample, signedIn, onSignIn)
            else -> BentoGrid(
                summary, onAddIncome, onAddLoan, onOpenLoan, onOpenExpense, onOpenPlan, onOpenCashFlow,
                onOpenMessages, onTickDue, autoTracking, messages, region, spend, onOpenSpending, guard, onOpenGuard,
                budgets, onOpenBudgets, wide, cards, onOpenCard, lookouts, onNudge,
            )
        }
    }
    }
    // Keeps the clock and battery readable while tiles scroll under them.
    Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(MaterialTheme.colorScheme.background))
    }
}

private fun greeting(now: LocalTime = LocalTime.now()) = when (now.hour) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    else -> "Good evening"
}

@Composable
private fun Header(
    region: Region,
    onRegionChange: (Region) -> Unit,
    onAddLoan: () -> Unit,
    onAddExpense: () -> Unit,
    onAddIncome: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMessages: () -> Unit,
    onOpenCalculator: () -> Unit,
    context: String? = null,
) {
    var regionMenu by remember { mutableStateOf(false) }
    var addMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().popIn(0).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (context != null) {
                    Text(" · ", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    PulseDot(size = 7.dp)
                    Text(
                        context,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(greeting(), style = MaterialTheme.typography.headlineMedium, maxLines = 1)
        }
        Box {
            HeaderChip(Fmt.symbol + " " + region.flagCode, "Region: ${region.label}") { regionMenu = true }
            DropdownMenu(regionMenu, { regionMenu = false }) {
                Region.entries.forEach { r ->
                    DropdownMenuItem(
                        text = { Text(r.label) },
                        leadingIcon = { Text(r.currency.getSymbol(r.formatLocale()), fontWeight = FontWeight.Bold) },
                        trailingIcon = { if (r == region) Icon(Lucide.Check, contentDescription = "Selected") },
                        onClick = { regionMenu = false; onRegionChange(r) },
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.tourTarget("home_add")) {
            HeaderIcon(Lucide.Plus, "Add", filled = true) { addMenu = true }
            DropdownMenu(addMenu, { addMenu = false }) {
                DropdownMenuItem({ Text("Loan or EMI") }, { addMenu = false; onAddLoan() }, leadingIcon = { Icon(Lucide.Landmark, null) })
                DropdownMenuItem({ Text("Monthly expense") }, { addMenu = false; onAddExpense() }, leadingIcon = { Icon(Lucide.ReceiptText, null) })
                DropdownMenuItem({ Text("Income") }, { addMenu = false; onAddIncome() }, leadingIcon = { Icon(Lucide.Banknote, null) })
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.tourTarget("home_more")) {
            HeaderIcon(Lucide.EllipsisVertical, "More options") { moreMenu = true }
            DropdownMenu(moreMenu, { moreMenu = false }) {
                DropdownMenuItem({ Text("Settings & account") }, { moreMenu = false; onOpenSettings() }, leadingIcon = { Icon(Lucide.Settings, null) })
                DropdownMenuItem({ Text("Auto-track from SMS & email") }, { moreMenu = false; onOpenMessages() }, leadingIcon = { Icon(Lucide.MessageSquareText, null) })
                DropdownMenuItem({ Text("EMI calculator") }, { moreMenu = false; onOpenCalculator() }, leadingIcon = { Icon(Lucide.Calculator, null) })
            }
        }
    }
}

@Composable
private fun HeaderChip(text: String, description: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .height(44.dp)
            .springPress(interaction, 0.9f)
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(interaction, indication = null, onClickLabel = description, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold) }
}

@Composable
private fun HeaderIcon(icon: ImageVector, description: String, filled: Boolean = false, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val bg = if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (filled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Box(
        Modifier
            .size(44.dp)
            .springPress(interaction, 0.85f)
            .clip(CircleShape)
            .background(bg)
            .clickable(interaction, indication = null, onClickLabel = description, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = description, tint = fg, modifier = Modifier.size(22.dp)) }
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
private fun BentoGrid(
    s: FinanceSummary,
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
    region: Region,
    spend: SpendReport?,
    onOpenSpending: () -> Unit,
    guard: BounceGuardReport?,
    onOpenGuard: () -> Unit,
    budgets: BudgetReport?,
    onOpenBudgets: () -> Unit,
    wide: Boolean = false,
    cards: CardsOverview? = null,
    onOpenCard: (Long) -> Unit = {},
    lookouts: List<Nudge> = emptyList(),
    onNudge: (NudgeAction) -> Unit = {},
) {
    // A bounce on the way goes above everything else; a calm guard sits lower down.
    val urgentGuard = guard?.worst?.level?.let { it == GuardLevel.SHORT || it == GuardLevel.TIGHT } == true
    val insights = remember(s, Fmt.region) { InsightsEngine.generate(s).filter { it.severity != Severity.GOOD } }
    val dues = remember(s, messages, cards) {
        // Tracked cards bring their own bills; SMS bills fill in for banks without a card added.
        // A bank's bill SMS shows on its own only when none of that bank's cards are tracked.
        val tracked = cards?.cards.orEmpty().mapNotNull { CardTracker.issuerKey(it.card.issuer) }.toSet()
        val cardDues = cards?.let { CardTracker.dues(it, s.today) }.orEmpty().filter { it.daysAway <= 30 }
        val smsBills = billsFromMessages(messages.filter { CardTracker.issuerKey(it.lender ?: it.sender) !in tracked }, s.today)
        (s.upcomingDues(30) + cardDues + smsBills).sortedWith(compareBy<DueItem> { it.date }.thenByDescending { it.amount })
    }
    val reviewCount = remember(messages) { messages.count { it.state == ReviewState.NEW } }

    Panes(wide, left = {
    if (s.overdueEmis > 0) OverdueTile(s, Modifier.popIn(1), onOpenPlan)
    if (urgentGuard) GuardHomeTile(guard!!, onOpenGuard, Modifier.popIn(1))
    HeroTile(s, Modifier.popIn(1).tourTarget("home_hero"), onOpenCashFlow)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (s.monthlyIncome > 0) {
            HealthTile(s, Modifier.weight(1f).fillMaxHeight().popIn(2), onOpenPlan)
        } else {
            BentoTile(Modifier.weight(1f).fillMaxHeight().popIn(2), color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer, onClick = onAddIncome) {
                Text("Health score", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                Text("Add your income to see it", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.weight(1f))
                Icon(Lucide.Plus, contentDescription = null)
            }
        }
        DebtFreeTile(s, Modifier.weight(1f).fillMaxHeight().popIn(3), onOpenPlan, onAddLoan)
    }
    // Money slipping away unnoticed: a longer loan, bank fees, a yearly bill, a card statement.
    if (lookouts.isNotEmpty()) ContextRail(lookouts, onNudge, Modifier.popIn(4), title = "Worth a look")
    budgets?.let { BudgetAlertTile(it, onOpenBudgets, Modifier.popIn(4)) }
    insights.firstOrNull()?.let { InsightTile(it, Modifier.popIn(4), onOpenPlan) }
    UpNextTile(dues, Modifier.popIn(5), onTickDue) { d ->
        when {
            d.cardId != null -> onOpenCard(d.cardId)
            d.refId < 0 -> onOpenMessages()
            d.isLoan -> onOpenLoan(d.refId)
            else -> onOpenExpense(d.refId)
        }
    }
    if (!urgentGuard && guard != null && guard.plans.isNotEmpty()) GuardHomeTile(guard, onOpenGuard, Modifier.popIn(5))
    }, right = {
    if (s.activeLoans.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MiniStat("Interest left", Fmt.compact(s.totalRemainingInterest), Modifier.weight(1f).fillMaxHeight().popIn(6), FlowColors.Emi) {
                // Of everything still to pay, how much is interest.
                val share = (s.totalRemainingInterest / (s.totalRemainingInterest + s.totalOutstanding).coerceAtLeast(1.0)).toFloat()
                LiquidBar(share, FlowColors.Emi, track = FlowColors.Emi.copy(alpha = 0.14f), height = 8.dp)
                Spacer(Modifier.height(6.dp))
                Text("${Fmt.pct(share.toDouble())} of what's left to pay", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            MiniStat("Average rate", Fmt.rate(Math.round(s.weightedRate * 100) / 100.0), Modifier.weight(1f).fillMaxHeight().popIn(6), FlowColors.Needs) {
                val rates = s.activeLoans.map { it.loan.annualRate }
                GlowBars(rates, FlowColors.Needs, height = 34.dp, highlight = rates.indices.maxByOrNull { rates[it] })
                Spacer(Modifier.height(6.dp))
                Text("Rate of each loan", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    Box(Modifier.popIn(7)) { MoneyFlowCard(s, spend, onOpenCashFlow, onOpenSpending) }
    if (region.smsTrackingSupported || autoTracking) Box(Modifier.popIn(8)) { AutoTrackCard(autoTracking, reviewCount, onOpenMessages) }
    if (insights.size > 1) {
        SectionTitle("More insights", actionLabel = "See all", onAction = onOpenPlan)
        insights.drop(1).take(2).forEach { InsightCard(it, compact = true) }
    }
    })
    BannerAd()
}

@Composable
private fun HeroTile(s: FinanceSummary, modifier: Modifier, onOpen: () -> Unit) {
    val g = LocalGlass.current
    val month = s.today.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    BentoTile(modifier.fillMaxWidth(), color = g.heroColor, contentColor = g.onHero, onClick = onOpen, onClickLabel = "Open cash flow", padding = 20.dp) {
        Text("Free cash · $month", style = MaterialTheme.typography.labelLarge, color = g.heroMuted)
        Spacer(Modifier.height(4.dp))
        CountUpText(s.freeCash, Fmt::money, HeroNumber, color = if (s.freeCash >= 0) g.heroAccent else FlowColors.Emi)
        if (s.monthlyIncome > 0) {
            Spacer(Modifier.height(2.dp))
            Text(
                "${Fmt.pct(s.totalOutflow / s.monthlyIncome)} of income is committed",
                style = MaterialTheme.typography.labelMedium,
                color = g.heroMuted,
            )
            Spacer(Modifier.height(14.dp))
            SpendMeter(
                listOf(
                    s.totalEmi to FlowColors.Emi,
                    s.needs to FlowColors.Needs,
                    s.wants to FlowColors.Wants,
                    s.savingContributions to FlowColors.Savings,
                ),
                income = s.monthlyIncome,
                marker = g.onHero,
            )
            Row(Modifier.fillMaxWidth()) {
                Text("${Fmt.compact(s.totalOutflow)} going out", style = MaterialTheme.typography.labelSmall, color = g.heroMuted, modifier = Modifier.weight(1f))
                Text(
                    if (s.freeCash < 0) "${Fmt.compact(-s.freeCash)} past your income" else "${Fmt.compact(s.freeCash)} to spare",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (s.freeCash < 0) FlowColors.Emi else g.heroAccent,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth()) {
            HeroStat("Income", s.monthlyIncome, Bento.Lime, Modifier.weight(1f))
            HeroStat("EMIs", s.totalEmi, FlowColors.Emi, Modifier.weight(1f))
            HeroStat("Needs", s.needs, FlowColors.Needs, Modifier.weight(1f))
            HeroStat("Wants", s.wants, FlowColors.Wants, Modifier.weight(1f))
        }
    }
}

@Composable
private fun HeroStat(label: String, value: Double, dot: Color, modifier: Modifier) {
    val g = LocalGlass.current
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(5.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = g.heroMuted, maxLines = 1)
        }
        Spacer(Modifier.height(2.dp))
        Text(Fmt.compact(value), style = MaterialTheme.typography.titleMedium, color = g.onHero, maxLines = 1)
    }
}

@Composable
private fun OverdueTile(s: FinanceSummary, modifier: Modifier, onOpen: () -> Unit) {
    val amount = s.activeLoans.sumOf { it.overdue.size * it.loan.emi }
    BentoTile(modifier.fillMaxWidth(), color = Bento.Coral, contentColor = Bento.Ink, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Lucide.TriangleAlert, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("${Fmt.plural(s.overdueEmis, "EMI")} overdue", style = MaterialTheme.typography.titleMedium)
                Text("${Fmt.money(amount)} · pay soon to avoid penalties", style = MaterialTheme.typography.bodySmall)
            }
            Icon(Lucide.ChevronRight, contentDescription = null)
        }
    }
}

@Composable
private fun HealthTile(s: FinanceSummary, modifier: Modifier, onOpen: () -> Unit) {
    // The tile's colour carries the verdict, in the same bands as the label:
    // lime for Good and Excellent, amber for Fair, coral for Needs attention.
    val fill = when {
        s.healthScore >= 65 -> Bento.Lime
        s.healthScore >= 45 -> Bento.Amber
        else -> Bento.Coral
    }
    val tile by animateColorAsState(fill, label = "health")
    BentoTile(modifier, color = tile, contentColor = Bento.Ink, onClick = onOpen, onClickLabel = "Open plan", padding = 14.dp) {
        Text("Health score", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(4.dp))
        RingGauge(
            s.healthScore / 100f,
            Bento.Ink,
            Modifier.size(104.dp).align(Alignment.CenterHorizontally),
            stroke = 8.dp,
            track = Bento.Ink.copy(alpha = 0.14f),
            tickColor = Bento.Ink.copy(alpha = 0.3f),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CountUpText(s.healthScore.toDouble(), { it.toInt().toString() }, MaterialTheme.typography.headlineLarge)
                Text("of 100", style = MaterialTheme.typography.labelSmall, color = Bento.Ink.copy(alpha = 0.6f))
            }
        }
        Spacer(Modifier.weight(1f))
        Text(s.healthLabel, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        Text("FOIR ${Fmt.pct(s.debtToIncome)}", style = MaterialTheme.typography.labelMedium, color = Bento.Ink.copy(alpha = 0.65f))
    }
}

@Composable
private fun DebtFreeTile(s: FinanceSummary, modifier: Modifier, onOpenPlan: () -> Unit, onAddLoan: () -> Unit) {
    val dark = LocalGlass.current.isDark
    val bg = if (dark) MaterialTheme.colorScheme.secondaryContainer else Bento.Lavender
    val fg = if (dark) MaterialTheme.colorScheme.onSecondaryContainer else Bento.Ink
    if (s.activeLoans.isEmpty()) {
        BentoTile(modifier, color = bg, contentColor = fg, onClick = onAddLoan) {
            Text("Debt-free", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))
            Text("No active loans", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.weight(1f))
            Text("Add a loan to track it", style = MaterialTheme.typography.labelMedium)
        }
        return
    }
    val principal = s.activeLoans.sumOf { it.loan.principal }
    val repaid = if (principal > 0) s.activeLoans.sumOf { it.principalRepaid } / principal else 0.0
    // The total balance month by month until the last EMI, thinned to a few dozen points.
    val curve = remember(s) {
        val b = PayoffPlanner.baseline(s.activeLoans, s.today).balances
        val step = (b.size / 36).coerceAtLeast(1)
        b.filterIndexed { i, _ -> i % step == 0 || i == b.lastIndex }
    }
    BentoTile(modifier, color = bg, contentColor = fg, onClick = onOpenPlan, onClickLabel = "Open plan", padding = 14.dp) {
        Text("Debt-free", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(4.dp))
        val date = s.debtFreeDate
        Text(
            if (date != null) Fmt.monthYear(date) else "Not at this EMI",
            style = MaterialTheme.typography.headlineSmall,
            color = if (date != null) fg else Semantic.Bad,
            maxLines = 1,
        )
        s.monthsToDebtFree?.let { Text("${Fmt.duration(it)} to go", style = MaterialTheme.typography.labelMedium, color = fg.copy(alpha = 0.7f)) }
        Spacer(Modifier.weight(1f))
        Spacer(Modifier.height(8.dp))
        AreaChart(curve, if (dark) Bento.Lime else Bento.Ink, height = 46.dp, lineWidth = 1.6.dp, pulse = false)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${Fmt.compact(s.totalOutstanding)} left", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f), maxLines = 1)
            Text("${Fmt.pct(repaid)} paid", style = MaterialTheme.typography.labelMedium, color = fg.copy(alpha = 0.7f), maxLines = 1)
        }
    }
}

/**
 * The top insight as a card coloured by how much it matters: coral when it needs attention,
 * butter for a heads-up, lavender for an opportunity, lime when things look good.
 */
@Composable
private fun InsightTile(insight: Insight, modifier: Modifier, onOpen: () -> Unit) {
    val (tone, label) = when (insight.severity) {
        Severity.CRITICAL -> Tone.ALERT to "Needs attention"
        Severity.WARNING -> Tone.HEADS_UP to "Heads up"
        Severity.OPPORTUNITY -> Tone.TIP to "Opportunity"
        Severity.GOOD -> Tone.WIN to "Looking good"
    }
    BentoTile(modifier.fillMaxWidth(), color = tone.fill, contentColor = Bento.Ink, onClick = onOpen, onClickLabel = "Open plan", padding = 0.dp) {
        Box(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PulseDot(Bento.Ink, 7.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(label.uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp)
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.size(36.dp).clip(CircleShape).background(Bento.Ink), contentAlignment = Alignment.Center) {
                        Icon(Lucide.ArrowUpRight, contentDescription = null, tint = tone.fill, modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(insight.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                Spacer(Modifier.height(4.dp))
                Text(insight.message, style = MaterialTheme.typography.bodyMedium, color = Bento.Ink.copy(alpha = 0.72f), maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun UpNextTile(dues: List<DueItem>, modifier: Modifier, onTickDue: (DueItem) -> Unit, onOpen: (DueItem) -> Unit) {
    // Ticked rows show their tick for a moment, then the EMI is saved and the row leaves.
    var ticked by remember { mutableStateOf(setOf<String>()) }
    BentoTile(modifier.fillMaxWidth().animateContentSize(), color = MaterialTheme.colorScheme.surfaceContainerHigh, padding = 12.dp) {
        Row(Modifier.padding(horizontal = 6.dp).padding(bottom = 6.dp), verticalAlignment = Alignment.Bottom) {
            Text("Up next", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Text("30 days · ${Fmt.compact(dues.sumOf { it.amount })}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (dues.isEmpty()) {
            Text("Nothing due in the next 30 days.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(6.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            dues.take(5).forEach { d ->
                val key = "${d.isLoan}-${d.refId}-${d.instalment}-${d.date}"
                key(key) {
                    val isTicked = key in ticked
                    LaunchedEffect(isTicked) {
                        if (isTicked) {
                            delay(550)
                            onTickDue(d)
                        }
                    }
                    DueRow(d, isTicked, if (d.isLoan && d.instalment != null) { { ticked = ticked + key } } else null) { onOpen(d) }
                }
            }
        }
        if (dues.size > 5) {
            Text("+${dues.size - 5} more", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(6.dp))
        }
    }
}

@Composable
private fun DueRow(d: DueItem, ticked: Boolean, onTick: (() -> Unit)?, onClick: () -> Unit) {
    val rowColor by animateColorAsState(
        if (ticked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background, label = "row",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(rowColor)
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(d.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (ticked) "Paid" else "${Fmt.dayMonth(d.date)} · ${Fmt.dueIn(d.daysAway)}",
                style = MaterialTheme.typography.bodySmall,
                color = when {
                    ticked -> MaterialTheme.colorScheme.onPrimaryContainer
                    d.daysAway < 0 -> Semantic.Bad
                    d.daysAway <= 2 -> Semantic.Warn
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(Fmt.money(d.amount), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.width(8.dp))
        if (onTick != null) {
            TickButton(ticked, onClick = { if (!ticked) onTick() }, contentDescription = "Mark ${d.title} paid")
        } else {
            Spacer(Modifier.width(44.dp))
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, modifier: Modifier, accent: Color, chart: @Composable () -> Unit = {}) {
    BentoTile(modifier, color = MaterialTheme.colorScheme.surfaceContainerLowest, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(4.dp))
        Text(value, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.weight(1f))
        Spacer(Modifier.height(10.dp))
        chart()
    }
}

@Composable
private fun AnalyticsConsentTile(onAnswer: (Boolean) -> Unit) {
    BentoTile(Modifier.fillMaxWidth().popIn(1), color = MaterialTheme.colorScheme.surfaceContainerLowest, padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Lucide.ChartColumn, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Text("Help improve Budgee?", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Share anonymous usage and crash reports. Never your loans, amounts, messages or contacts. Change it any time in Settings.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onAnswer(true) }, modifier = Modifier.height(44.dp)) { Text("Allow") }
            OutlinedButton(onClick = { onAnswer(false) }, modifier = Modifier.height(44.dp)) { Text("No thanks") }
        }
    }
}

/**
 * Where the month's money goes, as a waterfall: income, then EMIs, needs, wants and saving each
 * stepping it down, ending at what's left or how far short it falls. "Actual" switches to what bank messages say was
 * really spent this month, by kind. Under it, a line of the last 30 days of spending.
 */
@Composable
private fun MoneyFlowCard(s: FinanceSummary, spend: SpendReport?, onOpenCashFlow: () -> Unit, onOpenSpending: () -> Unit) {
    val hasActual = spend?.hasData == true && spend.thisMonth > 0
    var actual by rememberSaveable { mutableStateOf(false) }
    val showActual = actual && hasActual
    val steps = remember(showActual, s, spend) {
        if (showActual) {
            val groups = spend!!.groups.filter { !it.group.isTransfer && it.amount > 0 }
            val colors = listOf(FlowColors.Emi, FlowColors.Needs, FlowColors.Wants, FlowColors.Savings)
            val top = groups.take(4)
            val rest = groups.drop(4).sumOf { it.amount }
            listOf(WaterStep("Spent", groups.sumOf { it.amount }, Bento.Lime, total = true)) +
                top.mapIndexed { i, g -> WaterStep(shortLabel(g.group.label), g.amount, colors[i]) } +
                listOfNotNull(if (rest > 0) WaterStep("Other", rest, Bento.Bone.copy(alpha = 0.55f)) else null)
        } else if (s.monthlyIncome <= 0) {
            emptyList()
        } else {
            listOf(WaterStep("Income", s.monthlyIncome, Bento.Lime, total = true)) +
                listOf(
                    WaterStep("EMIs", s.totalEmi, FlowColors.Emi),
                    WaterStep("Needs", s.needs, FlowColors.Needs),
                    WaterStep("Wants", s.wants, FlowColors.Wants),
                    WaterStep("Saving", s.savingContributions, FlowColors.Savings),
                ).filter { it.amount > 0 } +
                listOfNotNull(if (s.freeCash > 0) WaterStep("Left", s.freeCash, Bento.Lime, total = true) else null)
        }
    }
    BentoTile(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow, padding = 18.dp) {
        Text("Where your money goes", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(4.dp))
        Text(
            if (showActual) "What your bank messages say went out this month, by kind. Transfers to people and your own accounts are left out."
            else riverLine(s),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (hasActual) {
            Spacer(Modifier.height(12.dp))
            FlowModeSwitch(showActual) { actual = it }
        }
        Spacer(Modifier.height(18.dp))
        Waterfall(steps)
        Spacer(Modifier.height(14.dp))
        SpendStrip(spend, onOpenSpending)
    }
}

/** Names short enough to sit under a narrow column without breaking mid-word. */
private fun shortLabel(label: String): String = when (label) {
    "Subscriptions" -> "Subs"
    "Investments" -> "Invest"
    "Cards, credit lines & wallets" -> "Cards"
    else -> label
}

/** Planned / Actual, as a small two-way switch. */
@Composable
private fun FlowModeSwitch(actual: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(3.dp),
    ) {
        listOf(false to "Planned", true to "Actual").forEach { (value, label) ->
            val on = value == actual
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (on) Bento.Ink else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (on) Bento.Lime else Color.Transparent)
                    .clickable(role = Role.Tab) { onChange(value) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

/** One plain sentence about the split, per ₹100 earned. */
private fun riverLine(s: FinanceSummary): String {
    val income = s.monthlyIncome
    if (income <= 0) return "Add your income to see how it splits."
    fun per100(x: Double) = Fmt.compact(x / income * 100)
    val parts = listOf("EMIs" to s.totalEmi, "needs" to s.needs, "wants" to s.wants, "saving" to s.savingContributions)
        .filter { it.second > 0 }.sortedByDescending { it.second }.take(3)
        .joinToString(", ") { "${per100(it.second)} to ${it.first}" }
    return if (s.freeCash < 0) "Of every ${Fmt.compact(100.0)} you earn: $parts. That's ${per100(s.totalOutflow)} out for every ${Fmt.compact(100.0)} in."
    else "Of every ${Fmt.compact(100.0)} you earn: $parts, and ${per100(s.freeCash)} stays with you."
}

/** What bank messages say was really spent: the last 30 days as a line, leading to the history screen. */
@Composable
private fun SpendStrip(spend: SpendReport?, onOpen: () -> Unit) {
    val has = spend?.hasData == true
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Bento.Ink).clickable(onClickLabel = "Open spending history", onClick = onOpen).padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (has) "Actually spent · ${Fmt.compact(spend!!.thisMonth)}" else "See your real spending",
                    style = MaterialTheme.typography.titleSmall,
                    color = Bento.Lime,
                )
                Text(
                    if (has) {
                        val h = spend!!.habits.firstOrNull()
                        h?.let { "Top habit: ${it.payee}, ${Fmt.compact(it.perMonth)} a month" } ?: "History, habits and where it went"
                    } else "History and habits from your bank messages",
                    style = MaterialTheme.typography.bodySmall,
                    color = Bento.Bone.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(10.dp))
            Box(Modifier.size(34.dp).clip(CircleShape).background(Bento.Lime), contentAlignment = Alignment.Center) {
                Icon(Lucide.ArrowUpRight, contentDescription = null, tint = Bento.Ink, modifier = Modifier.size(17.dp))
            }
        }
        if (has) {
            val days = spend!!.daily.takeLast(30)
            Spacer(Modifier.height(10.dp))
            AreaChart(days.map { it.second }, Bento.Lime, height = 54.dp, lineWidth = 1.8.dp, target = spend.dailyAvg.takeIf { it > 0 }, targetColor = Bento.Bone.copy(alpha = 0.35f))
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text("30 days ago", style = MaterialTheme.typography.labelSmall, color = Bento.Bone.copy(alpha = 0.5f), modifier = Modifier.weight(1f))
                Text("today", style = MaterialTheme.typography.labelSmall, color = Bento.Bone.copy(alpha = 0.5f))
            }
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
private fun Welcome(
    onAddIncome: () -> Unit,
    onAddLoan: () -> Unit,
    onAddExpense: () -> Unit,
    onLoadSample: () -> Unit,
    signedIn: Boolean,
    onSignIn: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        WelcomeHero(Modifier.popIn(1))
        SetupSteps(
            listOf(
                SetupStep("What comes in", "Salary and any other money you get each month", Lucide.Banknote, onAddIncome),
                SetupStep("Your loans", "Home, car, personal, gold: the EMI and what's left", Lucide.Landmark, onAddLoan),
                SetupStep("Regular bills", "Rent, phone, groceries: the money that always goes", Lucide.ReceiptText, onAddExpense),
            ),
            Modifier.popIn(2),
        )
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).popIn(3), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!signedIn) {
                SideTile("Restore my data", "Used Budgee before?", Bento.Lavender, Modifier.weight(1f).fillMaxHeight(), onSignIn) {
                    Box(Modifier.size(36.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) { GoogleG(Modifier.size(18.dp)) }
                }
            }
            SideTile("Look around first", "Try it with sample data", Bento.Sand, Modifier.weight(1f).fillMaxHeight(), onLoadSample) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(Bento.Ink), contentAlignment = Alignment.Center) {
                    Icon(Lucide.Sparkles, contentDescription = null, tint = Bento.Lime, modifier = Modifier.size(18.dp))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).popIn(4), verticalAlignment = Alignment.CenterVertically) {
            Icon(Lucide.ShieldCheck, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "Bank SMS are read on this phone and never uploaded. Backup is yours to turn on.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The first thing a new user sees: what Budgee will work out for them, with the answers still hidden. */
@Composable
private fun WelcomeHero(modifier: Modifier = Modifier) {
    val glass = LocalGlass.current
    val t = rememberInfiniteTransition(label = "hero")
    val drift by t.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(14000, easing = LinearEasing)), label = "drift")
    // Read only while drawing, so the light moves without recomposing the tile.
    val sweep = t.animateFloat(-0.4f, 1.4f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "sweep")
    Box(
        modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(glass.heroColor).drawBehind {
            val c = Offset(size.width * (0.82f + 0.06f * cos(drift)), size.height * (0.12f + 0.08f * sin(drift)))
            drawCircle(Brush.radialGradient(listOf(Bento.Lime.copy(alpha = 0.30f), Color.Transparent), c, size.width * 0.75f), size.width * 0.75f, c)
            val l = Offset(size.width * 0.05f, size.height * 1.05f)
            drawCircle(Brush.radialGradient(listOf(Bento.Lavender.copy(alpha = 0.16f), Color.Transparent), l, size.width * 0.6f), size.width * 0.6f, l)
            val step = 18.dp.toPx()
            var y = step / 2
            while (y < size.height) {
                var x = step / 2
                while (x < size.width) {
                    val d = (Offset(x, y) - c).getDistance() / size.width
                    drawCircle(Color.White.copy(alpha = (0.10f - d * 0.09f).coerceAtLeast(0.015f)), 1.1.dp.toPx(), Offset(x, y))
                    x += step
                }
                y += step
            }
        },
    ) {
        Column(Modifier.padding(22.dp)) {
            Text(
                "3 STEPS  ·  ABOUT 2 MINUTES",
                style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp,
                color = Bento.Ink,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Bento.Lime).padding(horizontal = 10.dp, vertical = 5.dp),
            )
            Spacer(Modifier.height(18.dp))
            Text("Let's find your", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp, color = glass.onHero)
            Text("debt-free date.", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp, color = Bento.Lime)
            Spacer(Modifier.height(10.dp))
            Text(
                "Tell Budgee what comes in and what goes out. It does the maths, reads your bank SMS and keeps every due date in view.",
                style = MaterialTheme.typography.bodyMedium, color = glass.heroMuted,
            )
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LockedStat("Debt-free", "Mar 20••", Modifier.weight(1f)) { sweep.value }
                LockedStat("Free cash", "${Fmt.symbol}••,•••", Modifier.weight(1f)) { sweep.value - 0.25f }
                LockedStat("Next due", "•• Dec", Modifier.weight(1f)) { sweep.value - 0.5f }
            }
        }
    }
}

/** A stat the user unlocks by finishing setup: blurred, with light passing over it. */
@Composable
private fun LockedStat(label: String, value: String, modifier: Modifier, sweep: () -> Float) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .drawWithContent {
                drawContent()
                val x = size.width * sweep()
                drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.10f), Color.Transparent), Offset(x - size.width * 0.4f, 0f), Offset(x + size.width * 0.4f, size.height)))
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = LocalGlass.current.heroMuted)
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = LocalGlass.current.onHero, maxLines = 1, modifier = Modifier.weight(1f, fill = false).blur(5.dp))
            Spacer(Modifier.width(4.dp))
            Icon(Lucide.Lock, contentDescription = null, tint = LocalGlass.current.heroMuted, modifier = Modifier.size(12.dp))
        }
    }
}

private class SetupStep(val title: String, val body: String, val icon: ImageVector, val onClick: () -> Unit)

/** The three setup steps as one connected path. */
@Composable
private fun SetupSteps(steps: List<SetupStep>, modifier: Modifier = Modifier) {
    BentoTile(modifier.fillMaxWidth(), padding = 0.dp) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Set up Budgee", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("Any order", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val line = MaterialTheme.colorScheme.outlineVariant
            steps.forEachIndexed { i, st ->
                val first = i == 0
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min)
                        .clickable(onClickLabel = st.title, role = Role.Button, onClick = st.onClick)
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(36.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) {
                            val x = size.width / 2
                            val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                            if (i > 0) drawLine(line, Offset(x, 0f), Offset(x, size.height / 2 - 18.dp.toPx()), 2.dp.toPx(), pathEffect = dash)
                            if (i < steps.lastIndex) drawLine(line, Offset(x, size.height / 2 + 18.dp.toPx()), Offset(x, size.height), 2.dp.toPx(), pathEffect = dash)
                        }
                        Box(
                            Modifier.size(36.dp).clip(CircleShape)
                                .background(if (first) Bento.Lime else Color.Transparent)
                                .then(if (first) Modifier else Modifier.border(2.dp, line, CircleShape)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(st.icon, contentDescription = null, tint = if (first) Bento.Ink else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f).padding(vertical = 16.dp)) {
                        Text(st.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(st.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(10.dp))
                    if (first) {
                        Text(
                            "Start", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Bento.Ink,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(Bento.Lime).padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    } else {
                        Icon(Lucide.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun SideTile(title: String, body: String, color: Color, modifier: Modifier, onClick: () -> Unit, badge: @Composable () -> Unit) {
    BentoTile(modifier, color = color, contentColor = Bento.Ink, onClick = onClick, onClickLabel = title) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                badge()
                Spacer(Modifier.weight(1f))
                Icon(Lucide.ArrowUpRight, contentDescription = null, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.height(18.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(body, style = MaterialTheme.typography.bodySmall, color = Bento.Ink.copy(alpha = 0.7f))
        }
    }
}
