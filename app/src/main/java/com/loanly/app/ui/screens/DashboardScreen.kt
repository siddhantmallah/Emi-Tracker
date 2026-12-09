@file:OptIn(ExperimentalMaterial3Api::class)

package com.loanly.app.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.loanly.app.domain.DueItem
import com.loanly.app.domain.FinanceSummary
import com.loanly.app.domain.InsightsEngine
import com.loanly.app.domain.Severity
import com.loanly.app.scan.MessageMatcher
import com.loanly.app.scan.receivedOn
import com.loanly.app.ui.components.*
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
import java.time.temporal.ChronoUnit
import java.util.Locale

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
    spend: com.loanly.app.domain.SpendReport?,
    guard: com.loanly.app.domain.BounceGuardReport?,
    onOpenGuard: () -> Unit,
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
) {
    val bottomBar = LocalBottomBarPadding.current
    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomBar + 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Header(region, onRegionChange, onAddLoan, onAddExpense, onAddIncome, onOpenSettings, onOpenMessages, onOpenCalculator, context = summary?.let { com.loanly.app.domain.ContextEngine.headline(it) })
        if (askAnalytics) AnalyticsConsentTile(onAnswerAnalytics)
        when {
            summary == null -> Box(Modifier.fillMaxWidth().height(320.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            summary.isEmpty -> Welcome(onAddIncome, onAddLoan, onAddExpense, onLoadSample, signedIn, onSignIn)
            else -> BentoGrid(
                summary, onAddIncome, onAddLoan, onOpenLoan, onOpenExpense, onOpenPlan, onOpenCashFlow,
                onOpenMessages, onTickDue, autoTracking, messages, region, spend, onOpenSpending, guard, onOpenGuard,
            )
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
        Box {
            HeaderIcon(Lucide.Plus, "Add", filled = true) { addMenu = true }
            DropdownMenu(addMenu, { addMenu = false }) {
                DropdownMenuItem({ Text("Loan or EMI") }, { addMenu = false; onAddLoan() }, leadingIcon = { Icon(Lucide.Landmark, null) })
                DropdownMenuItem({ Text("Monthly expense") }, { addMenu = false; onAddExpense() }, leadingIcon = { Icon(Lucide.ReceiptText, null) })
                DropdownMenuItem({ Text("Income") }, { addMenu = false; onAddIncome() }, leadingIcon = { Icon(Lucide.Banknote, null) })
            }
        }
        Spacer(Modifier.width(8.dp))
        Box {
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
    spend: com.loanly.app.domain.SpendReport?,
    onOpenSpending: () -> Unit,
    guard: com.loanly.app.domain.BounceGuardReport?,
    onOpenGuard: () -> Unit,
) {
    // A bounce on the way goes above everything else; a calm guard sits lower down.
    val urgentGuard = guard?.worst?.level?.let { it == com.loanly.app.domain.GuardLevel.SHORT || it == com.loanly.app.domain.GuardLevel.TIGHT } == true
    val insights = remember(s) { InsightsEngine.generate(s).filter { it.severity != Severity.GOOD } }
    val dues = remember(s, messages) {
        (s.upcomingDues(30) + billsFromMessages(messages, s.today)).sortedWith(compareBy<DueItem> { it.date }.thenByDescending { it.amount })
    }
    val reviewCount = remember(messages) { messages.count { it.state == ReviewState.NEW } }

    if (s.overdueEmis > 0) OverdueTile(s, Modifier.popIn(1), onOpenPlan)
    if (urgentGuard) GuardHomeTile(guard!!, onOpenGuard, Modifier.popIn(1))
    HeroTile(s, Modifier.popIn(1), onOpenCashFlow)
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
    insights.firstOrNull()?.let { InsightTile(it, Modifier.popIn(4), onOpenPlan) }
    UpNextTile(dues, Modifier.popIn(5), onTickDue) { d ->
        when {
            d.refId < 0 -> onOpenMessages()
            d.isLoan -> onOpenLoan(d.refId)
            else -> onOpenExpense(d.refId)
        }
    }
    if (!urgentGuard && guard != null && guard.plans.isNotEmpty()) GuardHomeTile(guard, onOpenGuard, Modifier.popIn(5))
    if (s.activeLoans.isNotEmpty()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MiniStat("Interest left", Fmt.compact(s.totalRemainingInterest), Modifier.weight(1f).popIn(6), FlowColors.Emi)
            MiniStat("Average rate", Fmt.rate(Math.round(s.weightedRate * 100) / 100.0), Modifier.weight(1f).popIn(6), FlowColors.Needs)
        }
    }
    Box(Modifier.popIn(7)) { MoneyFlowCard(s, spend, onOpenCashFlow, onOpenSpending) }
    if (region.smsTrackingSupported || autoTracking) Box(Modifier.popIn(8)) { AutoTrackCard(autoTracking, reviewCount, onOpenMessages) }
    if (insights.size > 1) {
        SectionTitle("More insights", actionLabel = "See all", onAction = onOpenPlan)
        insights.drop(1).take(2).forEach { InsightCard(it, compact = true) }
    }
    BannerAd()
}

@Composable
private fun HeroTile(s: FinanceSummary, modifier: Modifier, onOpen: () -> Unit) {
    val g = LocalGlass.current
    val month = s.today.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)
    BentoTile(modifier.fillMaxWidth(), color = g.heroColor, contentColor = g.onHero, onClick = onOpen, onClickLabel = "Open cash flow", padding = 18.dp) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("Free cash · $month", style = MaterialTheme.typography.labelLarge, color = g.heroMuted)
                Spacer(Modifier.height(6.dp))
                CountUpText(s.freeCash, Fmt::money, HeroNumber, color = if (s.freeCash >= 0) g.heroAccent else FlowColors.Emi)
                Spacer(Modifier.height(10.dp))
                if (s.monthlyIncome > 0) {
                    Box(Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.1f)).padding(horizontal = 10.dp, vertical = 5.dp)) {
                        Text(
                            "${Fmt.pct(s.savingsRate)} saved · ${Fmt.pct(s.totalOutflow / s.monthlyIncome)} committed",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
            val base = s.monthlyIncome.takeIf { it > 0 } ?: s.totalOutflow
            AnimatedBars(
                listOf(
                    Bar("E", s.totalEmi, Color(0xFF3A3B33)),
                    Bar("N", s.needs, Color(0xFF3A3B33)),
                    Bar("W", s.wants, Color(0xFF3A3B33)),
                    Bar("S", s.savingContributions, Color(0xFF3A3B33)),
                    Bar("F", s.freeCash.coerceAtLeast(0.0), g.heroAccent),
                ).map { it.copy(value = if (base > 0) it.value / base else 0.0) },
                Modifier.height(96.dp),
                labelColor = g.heroMuted,
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth()) {
            HeroStat("Income", s.monthlyIncome, Modifier.weight(1f))
            HeroStat("EMIs", s.totalEmi, Modifier.weight(1f))
            HeroStat("Expenses", s.totalExpenses, Modifier.weight(1f))
        }
    }
}

@Composable
private fun HeroStat(label: String, value: Double, modifier: Modifier) {
    val g = LocalGlass.current
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = g.heroMuted)
        Text(Fmt.compact(value), style = MaterialTheme.typography.titleMedium, color = g.onHero)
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
    val (fill, cookie) = when {
        s.healthScore >= 65 -> Bento.Lime to Bento.LimeDeep
        s.healthScore >= 45 -> Bento.Amber to Bento.AmberDeep
        else -> Bento.Coral to Bento.CoralDeep
    }
    val tile by androidx.compose.animation.animateColorAsState(fill, label = "health")
    val shape by androidx.compose.animation.animateColorAsState(cookie, label = "cookie")
    BentoTile(modifier, color = tile, contentColor = Bento.Ink, onClick = onOpen, onClickLabel = "Open plan", padding = 0.dp) {
        Box(Modifier.fillMaxWidth().heightIn(min = 148.dp)) {
            SpinningCookie(shape, Modifier.size(150.dp).align(Alignment.BottomEnd).offset(x = 40.dp, y = 44.dp))
            Column(Modifier.padding(14.dp)) {
                Text("Health score", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                CountUpText(s.healthScore.toDouble(), { it.toInt().toString() }, MaterialTheme.typography.displayMedium)
                Text(s.healthLabel, style = MaterialTheme.typography.labelLarge)
                Text("FOIR ${Fmt.pct(s.debtToIncome)}", style = MaterialTheme.typography.labelMedium)
            }
        }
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
    val repaid = if (principal > 0) (s.activeLoans.sumOf { it.principalRepaid } / principal).toFloat() else 0f
    BentoTile(modifier, color = bg, contentColor = fg, onClick = onOpenPlan, onClickLabel = "Open plan", padding = 14.dp) {
        Text("Debt-free", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        val date = s.debtFreeDate
        Text(
            if (date != null) Fmt.monthYear(date) else "Not at this EMI",
            style = MaterialTheme.typography.headlineSmall,
            color = if (date != null) fg else Semantic.Bad,
        )
        s.monthsToDebtFree?.let { Text("${Fmt.duration(it)} to go", style = MaterialTheme.typography.labelMedium) }
        Text("${Fmt.compact(s.totalOutstanding)} left", style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.weight(1f))
        Spacer(Modifier.height(8.dp))
        val animated by androidx.compose.animation.core.animateFloatAsState(repaid, BouncySpring, label = "repaid")
        ThinProgress(animated, fg)
    }
}

/**
 * The top insight as a card coloured by how much it matters: coral when it needs attention,
 * butter for a heads-up, lavender for an opportunity, lime when things look good.
 */
@Composable
private fun InsightTile(insight: com.loanly.app.domain.Insight, modifier: Modifier, onOpen: () -> Unit) {
    val (tone, label) = when (insight.severity) {
        com.loanly.app.domain.Severity.CRITICAL -> com.loanly.app.domain.Tone.ALERT to "Needs attention"
        com.loanly.app.domain.Severity.WARNING -> com.loanly.app.domain.Tone.HEADS_UP to "Heads up"
        com.loanly.app.domain.Severity.OPPORTUNITY -> com.loanly.app.domain.Tone.TIP to "Opportunity"
        com.loanly.app.domain.Severity.GOOD -> com.loanly.app.domain.Tone.WIN to "Looking good"
    }
    BentoTile(modifier.fillMaxWidth(), color = tone.fill, contentColor = Bento.Ink, onClick = onOpen, onClickLabel = "Open plan", padding = 0.dp) {
        Box(Modifier.fillMaxWidth()) {
            MorphBlob(Color.White.copy(alpha = 0.28f), Modifier.size(150.dp).align(Alignment.TopEnd).offset(x = 50.dp, y = (-50).dp), seed = 5)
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
    val rowColor by androidx.compose.animation.animateColorAsState(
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
private fun MiniStat(label: String, value: String, modifier: Modifier, accent: Color) {
    BentoTile(modifier, color = MaterialTheme.colorScheme.surfaceContainerLowest, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(accent))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(4.dp))
        Text(value, style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
private fun AnalyticsConsentTile(onAnswer: (Boolean) -> Unit) {
    BentoTile(Modifier.fillMaxWidth().popIn(1), color = MaterialTheme.colorScheme.surfaceContainerLowest, padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Lucide.ChartColumn, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Text("Help improve EMI Track?", style = MaterialTheme.typography.titleMedium)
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
 * Where the month's money goes, drawn as a river from income (and any shortfall) into EMIs,
 * needs, wants, saving and what's left. Under it, what bank messages say was actually spent.
 */
@Composable
private fun MoneyFlowCard(s: FinanceSummary, spend: com.loanly.app.domain.SpendReport?, onOpenCashFlow: () -> Unit, onOpenSpending: () -> Unit) {
    val shortfall = (-s.freeCash).coerceAtLeast(0.0)
    val sinks = listOf(
        RiverPart("EMIs", s.totalEmi, FlowColors.Emi),
        RiverPart("Needs", s.needs, FlowColors.Needs),
        RiverPart("Wants", s.wants, FlowColors.Wants),
        RiverPart("Saving", s.savingContributions, FlowColors.Savings),
        RiverPart("Left over", s.freeCash.coerceAtLeast(0.0), Bento.Lime),
    ).filter { it.value > 0 }
    val sources = listOf(
        RiverPart("Income", s.monthlyIncome, Bento.Lime),
        RiverPart("Shortfall", shortfall, Bento.Coral),
    ).filter { it.value > 0 }
    BentoTile(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow, onClick = onOpenCashFlow, onClickLabel = "Open cash flow", padding = 18.dp) {
        Text("Where your money goes", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
        Text(riverLine(s), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("In ${Fmt.compact(s.monthlyIncome)}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black)
            if (shortfall > 0) {
                Text(" + ", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${Fmt.compact(shortfall)} short", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black, color = Bento.Coral)
            }
            Spacer(Modifier.weight(1f))
            Text("Out ${Fmt.compact(s.totalOutflow)}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.height(8.dp))
        if (sinks.isNotEmpty() && sources.isNotEmpty()) FlowRiver(sources, sinks)
        Spacer(Modifier.height(14.dp))
        SpendStrip(spend, onOpenSpending)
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

/** What bank messages say was really spent this month, leading to the history screen. */
@Composable
private fun SpendStrip(spend: com.loanly.app.domain.SpendReport?, onOpen: () -> Unit) {
    val has = spend?.hasData == true
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Bento.Ink).clickable(onClickLabel = "Open spending history", onClick = onOpen).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                if (has) "Actually spent so far · ${Fmt.compact(spend!!.thisMonth)}" else "See your real spending",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Black,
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
        Box(Modifier.size(36.dp).clip(CircleShape).background(Bento.Lime), contentAlignment = Alignment.Center) {
            Icon(Lucide.ArrowUpRight, contentDescription = null, tint = Bento.Ink, modifier = Modifier.size(18.dp))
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
        BentoTile(Modifier.fillMaxWidth().popIn(1), color = LocalGlass.current.heroColor, contentColor = LocalGlass.current.onHero, padding = 20.dp) {
            Box(Modifier.fillMaxWidth()) {
                SpinningCookie(Bento.Lime, Modifier.size(96.dp).align(Alignment.TopEnd).offset(x = 34.dp, y = (-44).dp))
                Column {
                    Text("Welcome to", style = MaterialTheme.typography.titleMedium, color = LocalGlass.current.heroMuted)
                    Text("EMI Track", style = MaterialTheme.typography.displaySmall, color = Bento.Lime)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Track every EMI and bill, see where your money goes, and get a plan to be debt-free sooner.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        if (!signedIn) {
            BentoTile(Modifier.fillMaxWidth().popIn(2), color = Bento.Lime, contentColor = Bento.Ink, onClick = onSignIn, onClickLabel = "Sign in") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Used EMI Track before?", style = MaterialTheme.typography.titleMedium)
                        Text("Sign in with Google to restore your data", style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Lucide.ArrowRight, contentDescription = null)
                }
            }
        }
        StepCard(1, "Add your monthly income", Lucide.Banknote, Modifier.popIn(3), onAddIncome)
        StepCard(2, "Add your loans & EMIs", Lucide.Landmark, Modifier.popIn(4), onAddLoan)
        StepCard(3, "Add monthly expenses", Lucide.ReceiptText, Modifier.popIn(5), onAddExpense)
        TextButton(onClick = onLoadSample, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Explore with sample data") }
    }
}

@Composable
private fun StepCard(step: Int, label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    AppCard(modifier, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Step $step", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            Icon(Lucide.ChevronRight, contentDescription = null)
        }
    }
}
