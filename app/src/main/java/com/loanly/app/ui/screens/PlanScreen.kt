@file:OptIn(ExperimentalMaterial3Api::class)

package com.loanly.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.loanly.app.ads.BannerAd
import com.loanly.app.domain.ContextEngine
import com.loanly.app.domain.FinanceSummary
import com.loanly.app.domain.Insight
import com.loanly.app.domain.InsightsEngine
import com.loanly.app.domain.NudgeAction
import com.loanly.app.domain.PayoffPlanner
import com.loanly.app.domain.PlanResult
import com.loanly.app.domain.SavingOpportunity
import com.loanly.app.domain.Strategy
import com.loanly.app.domain.TaxPrepay
import com.loanly.app.domain.TaxProfile
import com.loanly.app.ui.components.*
import com.loanly.app.ui.components.TaxPrepayCard
import com.loanly.app.ui.theme.Bento
import com.loanly.app.ui.theme.FlowColors
import com.loanly.app.ui.theme.HeroNumber
import com.loanly.app.ui.theme.LocalGlass
import com.loanly.app.util.Fmt
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.roundToInt

@Composable
fun PlanScreen(
    summary: FinanceSummary?,
    onOpenLoan: (Long) -> Unit,
    onNudge: (NudgeAction) -> Unit = {},
    /** India only: tax-aware prepayment needs the user's regime and slab. */
    showTax: Boolean = false,
    tax: TaxProfile? = null,
    onTax: (TaxProfile) -> Unit = {},
) {
    LoanlyScaffold(title = "Plan") { padding ->
        if (summary == null) LoadingBox(padding) else PlanContent(summary, padding, onOpenLoan, onNudge, showTax, tax, onTax)
    }
}

@Composable
private fun PlanContent(
    s: FinanceSummary,
    padding: PaddingValues,
    onOpenLoan: (Long) -> Unit,
    onNudge: (NudgeAction) -> Unit,
    showTax: Boolean,
    tax: TaxProfile?,
    onTax: (TaxProfile) -> Unit,
) {
    val taxOptions = remember(s, tax) { tax?.let { TaxPrepay.options(s.activeLoans, it, s.today) }.orEmpty() }
    val insights = remember(s, Fmt.region) { InsightsEngine.generate(s) }
    val opportunities = remember(s, Fmt.region) { InsightsEngine.savingOpportunities(s) }
    val best = remember(s, Fmt.region) { ContextEngine.bestMove(s) }
    LazyColumn(contentPadding = listPadding(padding, 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        best?.let { item { BestMove(it, s, onNudge, Modifier.popIn(0)) } }
        if (s.activeLoans.isNotEmpty()) item { PayoffLab(s, onOpenLoan, Modifier.popIn(1)) } else item { DebtFreeTile(s, Modifier.popIn(1)) }
        // With two or more loans, which one to prepay changes once tax is counted.
        if (showTax && s.activeLoans.size >= 2) item { TaxPrepayCard(taxOptions, tax, onTax, Modifier.popIn(2)) }
        if (s.monthlyIncome > 0) item { BudgetFlasks(s, Modifier.popIn(2)) }
        if (opportunities.isNotEmpty()) item { SavingsCard(s, opportunities, Modifier.popIn(3)) }
        if (insights.isNotEmpty()) {
            item { SectionHeader("Everything we noticed", "${insights.size}") }
            items(insights) { InsightRow(it) }
        }
        item { BannerAd() }
    }
}

/** The one thing to do this month, front and centre. */
private val GiantFigure = androidx.compose.ui.text.TextStyle(
    fontFamily = com.loanly.app.ui.theme.Grotesk, fontSize = 68.sp, lineHeight = 68.sp, fontWeight = FontWeight.Bold, letterSpacing = (-3.5).sp,
)

/**
 * The plan's headline. A prepayment gets a poster: the monthly amount set huge, the loan it goes
 * into as an ink chip, what it buys in two ink tiles, and the debt-free date moving. Anything
 * else (a gap to close, a first step) gets the same type with its own figure.
 */
@Composable
private fun BestMove(n: com.loanly.app.domain.Nudge, s: FinanceSummary, onNudge: (NudgeAction) -> Unit, modifier: Modifier) {
    val move = remember(s, Fmt.region) { ContextEngine.prepayMove(s) }?.takeIf { n.action is NudgeAction.OpenLoan }
    BentoTile(modifier.fillMaxWidth(), color = n.tone.fill, contentColor = Bento.Ink, padding = 0.dp, onClick = n.action?.let { a -> { onNudge(a) } }) {
        Box(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PulseDot(Bento.Ink, 7.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("YOUR BEST MOVE", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Black, letterSpacing = 1.6.sp)
                    Spacer(Modifier.weight(1f))
                    if (n.action != null) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(Bento.Ink), contentAlignment = Alignment.Center) {
                            Icon(Lucide.ArrowUpRight, contentDescription = n.actionLabel, tint = n.tone.fill, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                if (move != null) PrepayPoster(move) else GenericPoster(n)
            }
        }
    }
}

@Composable
private fun PrepayPoster(m: com.loanly.app.domain.PrepayMove) {
    val shown = remember(m.extra) { Animatable(introFrom(m.extra.toFloat())) }
    LaunchedEffect(m.extra) { shown.animateTo(m.extra.toFloat(), spring(dampingRatio = 1f, stiffness = 40f)) }
    Spacer(Modifier.height(10.dp))
    Text("Put an extra", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Bento.Ink.copy(alpha = 0.7f))
    Row(verticalAlignment = Alignment.Bottom) {
        Text(Fmt.compact((Math.round(shown.value / 100.0) * 100.0)), style = GiantFigure)
        Text(" / month", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(bottom = 10.dp))
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("into", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Bento.Ink.copy(alpha = 0.7f))
        Spacer(Modifier.width(8.dp))
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Bento.Ink).padding(start = 5.dp, end = 14.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(m.loan.type.tint), contentAlignment = Alignment.Center) {
                Icon(m.loan.type.icon, contentDescription = null, tint = Bento.Ink, modifier = Modifier.size(15.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(
                m.loan.name, color = Bento.Bone, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
            )
            Text(" · ${Fmt.rate(m.loan.annualRate)}", color = Bento.Lime, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold)
        }
    }
    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GainTile(Fmt.duration(m.monthsSooner), "sooner debt-free", Modifier.weight(1f))
        GainTile(Fmt.compact(m.interestSaved), "interest you keep", Modifier.weight(1f))
    }
    if (m.debtFreeBefore != null && m.debtFreeAfter != null) {
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Debt-free", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Bento.Ink.copy(alpha = 0.7f))
            Spacer(Modifier.width(8.dp))
            Text(
                Fmt.monthYear(m.debtFreeBefore),
                style = MaterialTheme.typography.labelLarge.copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough),
                color = Bento.Ink.copy(alpha = 0.5f),
            )
            Icon(Lucide.ArrowRight, contentDescription = "becomes", tint = Bento.Ink, modifier = Modifier.padding(horizontal = 6.dp).size(14.dp))
            Text(Fmt.monthYear(m.debtFreeAfter), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black)
        }
    }
    Spacer(Modifier.height(4.dp))
    Text(
        if (m.fromSpareCash) "That's half your spare cash each month." else "Funded by the cuts suggested below.",
        style = MaterialTheme.typography.bodySmall,
        color = Bento.Ink.copy(alpha = 0.6f),
    )
}

@Composable
private fun GainTile(value: String, label: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(Bento.Ink).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Text(value, color = Bento.Lime, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, maxLines = 1)
        Text(label, color = Bento.Bone.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
private fun GenericPoster(n: com.loanly.app.domain.Nudge) {
    Spacer(Modifier.height(10.dp))
    n.figure?.let { Text(it, style = GiantFigure) }
    Text(n.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
    Spacer(Modifier.height(4.dp))
    Text(n.body, style = MaterialTheme.typography.bodyMedium, color = Bento.Ink.copy(alpha = 0.72f))
}

private fun niceCeil(x: Double): Double {
    val step = when {
        x <= 20_000 -> 1_000.0
        x <= 100_000 -> 5_000.0
        else -> 10_000.0
    }
    return ceil(x / step) * step
}

private fun roundTo500(x: Double): Float = ((x / 500).roundToInt() * 500).toFloat()

/**
 * Drag the extra amount and watch the debt-free date and each loan's closing drop slide
 * towards today. The strategy switch flips between avalanche and snowball.
 */
@Composable
private fun PayoffLab(s: FinanceSummary, onOpenLoan: (Long) -> Unit, modifier: Modifier) {
    val glass = LocalGlass.current
    val sliderMax = remember(s) { niceCeil(maxOf(s.freeCash, s.totalEmi * 0.5, 10_000.0)) }
    var extra by rememberSaveable { mutableFloatStateOf(roundTo500(s.freeCash.coerceIn(0.0, sliderMax) * 0.5)) }
    val baseline = remember(s) { PayoffPlanner.baseline(s.activeLoans, s.today) }
    val avalanche = remember(s, extra) { PayoffPlanner.plan(s.activeLoans, extra.toDouble(), Strategy.AVALANCHE, s.today) }
    val snowball = remember(s, extra) { PayoffPlanner.plan(s.activeLoans, extra.toDouble(), Strategy.SNOWBALL, s.today) }
    val recommended = if (avalanche.totalInterest <= snowball.totalInterest) Strategy.AVALANCHE else Strategy.SNOWBALL
    var picked by rememberSaveable { mutableStateOf<Strategy?>(null) }
    val strategy = picked ?: recommended
    val plan = if (strategy == Strategy.AVALANCHE) avalanche else snowball
    val sooner = if (baseline.closes && plan.closes) baseline.months - plan.months else 0
    val saved = if (baseline.closes && plan.closes) baseline.totalInterest - plan.totalInterest else 0.0

    BentoTile(modifier.fillMaxWidth(), color = glass.heroColor, contentColor = Bento.Bone, padding = 20.dp) {
        Text("Debt-free by", style = MaterialTheme.typography.titleSmall, color = glass.heroMuted)
        AnimatedContent(
            plan.debtFreeDate?.let(Fmt::monthYear) ?: "Never",
            transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) },
            label = "date",
        ) { text -> Text(text, style = HeroNumber, color = if (plan.closes) Bento.Lime else Bento.Coral) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 2.dp)) {
            if (sooner > 0) SmallChip("${Fmt.duration(sooner)} sooner", Bento.Lime, Bento.Ink)
            if (saved >= 1) SmallChip("${Fmt.compact(saved)} less interest", Bento.Bone, Bento.Ink)
            if (sooner <= 0 && saved < 1) Text(
                if (plan.closes) "at today's EMIs, ${Fmt.duration(plan.months)} from now" else "Some EMIs don't cover their interest",
                style = MaterialTheme.typography.bodyMedium,
                color = glass.heroMuted,
            )
        }
        Spacer(Modifier.height(16.dp))
        PayoffTimeline(baseline, plan)
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text("Extra each month", style = MaterialTheme.typography.titleSmall, color = glass.heroMuted, modifier = Modifier.weight(1f))
            Text(Fmt.money(extra.toDouble()), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
        }
        LiquidSlider(extra.coerceIn(0f, sliderMax.toFloat()), { extra = roundTo500(it.toDouble()) }, 0f..sliderMax.toFloat())
        Text(
            if (s.freeCash > 0) "You have ${Fmt.money(s.freeCash)} spare a month. Freed EMIs roll into the next loan automatically."
            else "No spare cash yet. Fund this from the cuts below; freed EMIs still roll over.",
            style = MaterialTheme.typography.bodySmall,
            color = glass.heroMuted,
        )
        Spacer(Modifier.height(14.dp))
        StrategySwitch(strategy, recommended) { picked = it }
        Spacer(Modifier.height(12.dp))
        Text("Order they close", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold)
        val baseMonths = baseline.events.associate { it.loanId to it.month }
        plan.events.forEachIndexed { i, e ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onOpenLoan(e.loanId) }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(26.dp).clip(CircleShape).background(Bento.Lime), contentAlignment = Alignment.Center) {
                    Text("${i + 1}", color = Bento.Ink, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black)
                }
                Spacer(Modifier.width(10.dp))
                Text(e.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                val gain = (baseMonths[e.loanId] ?: e.month) - e.month
                if (gain > 0) Text("−${Fmt.duration(gain)}", style = MaterialTheme.typography.labelMedium, color = Bento.Lime, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(end = 8.dp))
                Text(Fmt.monthYear(e.date), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

/**
 * What you'll owe, month by month: the dashed line is today's EMIs alone, the glowing one is
 * the plan. Lime drops mark each loan closing under the plan.
 */
@Composable
private fun PayoffTimeline(base: PlanResult, plan: PlanResult) {
    val glass = LocalGlass.current
    val span = maxOf(base.balances.size, plan.balances.size, 2) - 1
    // Both lines on one time axis: thin each by the same step so they line up.
    val step = (span / 48).coerceAtLeast(1)
    val baseLine = base.balances.filterIndexed { i, _ -> i % step == 0 }
    val planLine = plan.balances.filterIndexed { i, _ -> i % step == 0 } + listOf(0.0)
    Column {
        MultiLineChart(
            listOf(
                LineSeries(baseLine, glass.heroMuted.copy(alpha = 0.7f), dashed = true),
                LineSeries(planLine, Bento.Lime, fill = true),
            ),
            height = 150.dp,
            gridColor = Color.White.copy(alpha = 0.07f),
            markers = plan.events.map { (it.month.toFloat() / span) to Bento.Lime },
        )
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Today · ${Fmt.compact(base.balances.firstOrNull() ?: 0.0)} owed", style = MaterialTheme.typography.labelSmall, color = glass.heroMuted, modifier = Modifier.weight(1f))
            Text(
                base.debtFreeDate?.let { "Without extra: ${Fmt.monthYear(it)}" } ?: "",
                style = MaterialTheme.typography.labelSmall,
                color = glass.heroMuted,
                textAlign = TextAlign.End,
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(14.dp).height(2.dp).background(Bento.Lime))
            Spacer(Modifier.width(6.dp))
            Text("With the plan", style = MaterialTheme.typography.labelSmall, color = Bento.Lime)
            Spacer(Modifier.width(14.dp))
            Box(Modifier.width(14.dp).height(2.dp).background(glass.heroMuted))
            Spacer(Modifier.width(6.dp))
            Text("EMIs only", style = MaterialTheme.typography.labelSmall, color = glass.heroMuted)
        }
    }
}

@Composable
private fun StrategySwitch(strategy: Strategy, recommended: Strategy, onPick: (Strategy) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.08f)).padding(4.dp)) {
            Strategy.entries.forEach { st ->
                val on = st == strategy
                Row(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (on) Bento.Bone else Color.Transparent)
                        .clickable { onPick(st) }
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(st.label, color = if (on) Bento.Ink else Bento.Bone, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold)
                    if (st == recommended) {
                        Spacer(Modifier.width(6.dp))
                        Icon(Lucide.Sparkles, contentDescription = "Recommended", tint = if (on) Bento.Ink else Bento.Lime, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
        Text(
            strategy.blurb + if (strategy == recommended) " Best for you." else "",
            style = MaterialTheme.typography.bodySmall,
            color = LocalGlass.current.heroMuted,
        )
    }
}

/** A thick liquid track with a lime drop that swells while you drag it. */
@Composable
fun LiquidSlider(value: Float, onValueChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val dragged by interaction.collectIsDraggedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (dragged || pressed) 1.3f else 1f, spring(dampingRatio = 0.4f, stiffness = 500f), label = "thumb")
    Slider(
        value = value,
        onValueChange = onValueChange,
        valueRange = range,
        interactionSource = interaction,
        modifier = modifier,
        thumb = {
            Box(
                Modifier
                    .size(30.dp)
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .shadow(8.dp, CircleShape)
                    .clip(CircleShape)
                    .background(Bento.Lime)
                    .border(4.dp, Bento.Ink, CircleShape),
            )
        },
        track = { state ->
            val span = (state.valueRange.endInclusive - state.valueRange.start).takeIf { it > 0f } ?: 1f
            LiquidBar((state.value - state.valueRange.start) / span, Bento.Lime, track = Color.White.copy(alpha = 0.12f), height = 14.dp, animateIn = false)
        },
    )
}

@Composable
private fun DebtFreeTile(s: FinanceSummary, modifier: Modifier) {
    BentoTile(modifier.fillMaxWidth(), color = Bento.Lime, contentColor = Bento.Ink, padding = 20.dp) {
        BlobIcon(Lucide.PartyPopper, Color.White.copy(alpha = 0.55f), size = 48.dp)
        Spacer(Modifier.height(12.dp))
        Text("No loans running", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
        Text(
            if (s.freeCash > 0) "Send ${Fmt.money(s.freeCash)} a month to an emergency fund first, then invest it."
            else "Add a loan to see your payoff plan here.",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** The 50/30/20 rule as three flasks, each filled to its share of income. */
@Composable
private fun BudgetFlasks(s: FinanceSummary, modifier: Modifier) {
    val income = s.monthlyIncome
    val needs = (s.needs + s.totalEmi) / income
    val wants = s.wants / income
    val saved = ((s.freeCash + s.savingContributions) / income).coerceAtLeast(0.0)
    AppCard(modifier) {
        Text("50 · 30 · 20 check", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
        Text(
            "Needs and EMIs under half your income, lifestyle under 30%, and at least 20% kept.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Flask("Needs + EMIs", needs, 0.5, FlowColors.Needs, overIsBad = true)
            Flask("Lifestyle", wants, 0.3, FlowColors.Wants, overIsBad = true)
            Flask("Kept", saved, 0.2, Bento.LimeDeep, overIsBad = false)
        }
    }
}

@Composable
private fun Flask(label: String, actual: Double, target: Double, color: Color, overIsBad: Boolean) {
    val ok = if (overIsBad) actual <= target else actual >= target
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        RingGauge(
            actual.toFloat().coerceIn(0f, 1f),
            if (ok) color else Bento.Coral,
            Modifier.size(92.dp),
            stroke = 7.dp,
            target = target.toFloat(),
            targetColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Text(Fmt.pct(actual), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        Text(
            (if (overIsBad) "under " else "over ") + Fmt.pct(target),
            style = MaterialTheme.typography.labelSmall,
            color = if (ok) MaterialTheme.colorScheme.onSurfaceVariant else Bento.CoralDeep,
            fontWeight = if (ok) FontWeight.Medium else FontWeight.Bold,
        )
    }
}

@Composable
private fun SavingsCard(s: FinanceSummary, opportunities: List<SavingOpportunity>, modifier: Modifier) {
    val total = opportunities.sumOf { it.monthlySaving }
    val effect = remember(s, total) {
        if (s.activeLoans.isEmpty() || s.hasUnpayableLoan) null
        else PayoffPlanner.baseline(s.activeLoans, s.today) to PayoffPlanner.plan(s.activeLoans, total, Strategy.AVALANCHE, s.today)
    }
    AppCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Where you could save", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                Text("Realistic cuts, by category", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End) {
                CountUpText(total, { Fmt.compact(it) }, MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black))
                Text("a month", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        effect?.let { (base, plan) ->
            val months = base.months - plan.months
            val interest = base.totalInterest - plan.totalInterest
            if (months > 0 || interest > 0) {
                Text(
                    "Put it into your loans: debt-free ${Fmt.duration(months.coerceAtLeast(0))} sooner, ${Fmt.compact(interest)} less interest.",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Bento.Lime.copy(alpha = 0.35f)).padding(12.dp),
                )
            }
        }
        opportunities.forEach { o ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                BlobIcon(o.category.icon, o.category.tint, size = 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("${o.category.label} · cut ${o.cutPct}%", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                    Text(o.tip, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(8.dp))
                Text("+${Fmt.compact(o.monthlySaving)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black)
            }
        }
    }
}

@Composable
private fun InsightRow(insight: Insight) {
    val fill = when (insight.severity) {
        com.loanly.app.domain.Severity.CRITICAL -> Bento.Coral
        com.loanly.app.domain.Severity.WARNING -> com.loanly.app.ui.theme.Pastel.Butter
        com.loanly.app.domain.Severity.OPPORTUNITY -> com.loanly.app.ui.theme.Pastel.Lavender
        com.loanly.app.domain.Severity.GOOD -> Bento.Lime
    }
    BentoTile(Modifier.fillMaxWidth(), padding = 16.dp) {
        Row(verticalAlignment = Alignment.Top) {
            BlobIcon(insight.severity.icon, fill, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(insight.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold)
                Text(insight.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val chips = buildList {
                    insight.monthsSaved?.takeIf { it > 0 }?.let { add("${Fmt.duration(it)} sooner") }
                    insight.interestSaved?.takeIf { it >= 1 }?.let { add("Save ${Fmt.compact(it)}") }
                    insight.monthlyImpact?.takeIf { it >= 1 }?.let { add("${Fmt.compact(it)}/mo") }
                }
                if (chips.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                        chips.forEach { SmallChip(it, fill, Bento.Ink) }
                    }
                }
            }
        }
    }
}
