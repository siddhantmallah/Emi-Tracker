@file:OptIn(ExperimentalMaterial3Api::class)

package com.loanly.app.ui.screens

import com.loanly.app.ads.BannerAd
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.loanly.app.domain.FinanceSummary
import com.loanly.app.domain.InsightsEngine
import com.loanly.app.domain.PayoffPlanner
import com.loanly.app.domain.PlanResult
import com.loanly.app.domain.SavingOpportunity
import com.loanly.app.domain.Strategy
import com.loanly.app.ui.components.*
import com.loanly.app.ui.theme.FlowColors
import com.loanly.app.ui.theme.Semantic
import com.loanly.app.util.Fmt
import kotlin.math.ceil
import kotlin.math.roundToInt

@Composable
fun PlanScreen(summary: FinanceSummary?, onOpenLoan: (Long) -> Unit) {
    LoanlyScaffold(title = "Plan & insights") { padding ->
        if (summary == null) {
            LoadingBox(padding)
        } else {
            PlanContent(summary, padding, onOpenLoan)
        }
    }
}

@Composable
private fun PlanContent(s: FinanceSummary, padding: PaddingValues, onOpenLoan: (Long) -> Unit) {
    val insights = remember(s) { InsightsEngine.generate(s) }
    val opportunities = remember(s) { InsightsEngine.savingOpportunities(s) }
    val sliderMax = remember(s) { niceCeil(maxOf(s.freeCash, s.totalEmi * 0.5, 10_000.0)) }
    var extra by rememberSaveable { mutableFloatStateOf(roundTo500(s.freeCash.coerceIn(0.0, sliderMax) * 0.5)) }

    LazyColumn(contentPadding = listPadding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { DebtFreeHeader(s) }
        if (s.activeLoans.isNotEmpty()) {
            item {
                AcceleratorCard(s, extra.coerceIn(0f, sliderMax.toFloat()), sliderMax, { extra = it }, onOpenLoan)
            }
        }
        if (opportunities.isNotEmpty()) item { SavingsPotentialCard(s, opportunities) }
        if (s.monthlyIncome > 0) item { BudgetRuleCard(s) }
        item { SectionTitle("Smart insights") }
        items(insights) { InsightCard(it) }
        item { BannerAd() }
    }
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

@Composable
private fun DebtFreeHeader(s: FinanceSummary) {
    if (s.activeLoans.isEmpty()) {
        AppCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Lucide.PartyPopper, MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("You're debt-free", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Direct ${Fmt.money(s.freeCash.coerceAtLeast(0.0))}/month to your emergency fund and investments.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        return
    }
    AppCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
        val onColor = MaterialTheme.colorScheme.onPrimaryContainer
        Text("At your current EMIs you'll be debt-free by", style = MaterialTheme.typography.labelLarge, color = onColor)
        val date = s.debtFreeDate
        Text(
            date?.let(Fmt::monthYear) ?: "Never: some EMIs don't cover interest",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = if (date == null) Semantic.Bad else onColor,
        )
        s.monthsToDebtFree?.let { Text("${Fmt.duration(it)} from now", style = MaterialTheme.typography.bodyMedium, color = onColor) }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            StatTile("Outstanding", Fmt.compact(s.totalOutstanding), Modifier.weight(1f))
            StatTile("Interest left", Fmt.compact(s.totalRemainingInterest), Modifier.weight(1f))
            StatTile("Monthly EMI", Fmt.compact(s.totalEmi), Modifier.weight(1f))
        }
    }
}

@Composable
private fun AcceleratorCard(
    s: FinanceSummary,
    extra: Float,
    sliderMax: Double,
    onExtraChange: (Float) -> Unit,
    onOpenLoan: (Long) -> Unit,
) {
    val baseline = remember(s) { PayoffPlanner.baseline(s.activeLoans, s.today) }
    val avalanche = remember(s, extra) { PayoffPlanner.plan(s.activeLoans, extra.toDouble(), Strategy.AVALANCHE, s.today) }
    val snowball = remember(s, extra) { PayoffPlanner.plan(s.activeLoans, extra.toDouble(), Strategy.SNOWBALL, s.today) }
    val best = if (avalanche.totalInterest <= snowball.totalInterest) Strategy.AVALANCHE else Strategy.SNOWBALL
    val bestPlan = if (best == Strategy.AVALANCHE) avalanche else snowball

    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Lucide.Rocket, MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            CardTitle("Close loans faster", "Extra you'll pay every month on top of EMIs")
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(Fmt.money(extra.toDouble()), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text("/month", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, bottom = 3.dp))
        }
        Slider(
            value = extra,
            onValueChange = { onExtraChange(roundTo500(it.toDouble())) },
            valueRange = 0f..sliderMax.toFloat(),
        )
        Text(
            if (s.freeCash > 0) "Your unallocated cash is ${Fmt.money(s.freeCash)}/month. Freed EMIs from closed loans are rolled into the next one automatically."
            else "You have no spare cash right now. Trim expenses below to fund prepayments. Freed EMIs still roll over automatically.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        StrategyRow("Current path", "Pay EMIs only, no prepayment", baseline, null, highlighted = false)
        StrategyRow(Strategy.AVALANCHE.label, Strategy.AVALANCHE.blurb, avalanche, baseline, highlighted = best == Strategy.AVALANCHE)
        StrategyRow(Strategy.SNOWBALL.label, Strategy.SNOWBALL.blurb, snowball, baseline, highlighted = best == Strategy.SNOWBALL)

        if (bestPlan.events.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Text("Payoff order with ${best.label}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            bestPlan.events.forEachIndexed { index, event ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onOpenLoan(event.loanId) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${index + 1}.", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, modifier = Modifier.width(28.dp))
                    Text(event.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(Fmt.monthYear(event.date), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun StrategyRow(title: String, blurb: String, plan: PlanResult, baseline: PlanResult?, highlighted: Boolean) {
    val border = if (highlighted) BorderStroke(1.5.dp, Semantic.Good) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    Surface(shape = RoundedCornerShape(14.dp), border = border, color = Color.Transparent, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (highlighted) Pill("Recommended", Semantic.Good)
            }
            Text(blurb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth()) {
                StatTile("Debt-free", plan.debtFreeDate?.let(Fmt::monthYear) ?: "Never", Modifier.weight(1f))
                StatTile("Takes", if (plan.closes) Fmt.duration(plan.months) else "—", Modifier.weight(1f))
                StatTile("Interest", Fmt.compact(plan.totalInterest), Modifier.weight(1f))
            }
            if (baseline != null && baseline.closes && plan.closes) {
                val months = baseline.months - plan.months
                val saved = baseline.totalInterest - plan.totalInterest
                if (months > 0 || saved > 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (months > 0) Pill("${Fmt.duration(months)} sooner", Semantic.Good)
                        if (saved > 0) Pill("Save ${Fmt.compact(saved)}", Semantic.Good)
                    }
                }
            }
        }
    }
}

@Composable
private fun SavingsPotentialCard(s: FinanceSummary, opportunities: List<SavingOpportunity>) {
    val total = opportunities.sumOf { it.monthlySaving }
    val effect = remember(s, total) {
        if (s.activeLoans.isEmpty() || s.hasUnpayableLoan) null
        else PayoffPlanner.baseline(s.activeLoans, s.today) to PayoffPlanner.plan(s.activeLoans, total, Strategy.AVALANCHE, s.today)
    }
    AppCard {
        CardTitle("Where you can save", "Realistic cuts, category by category")
        Text(
            "${Fmt.money(total)}/month · ${Fmt.compact(total * 12)}/year",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = Semantic.Good,
        )
        effect?.let { (base, plan) ->
            val months = base.months - plan.months
            val interest = base.totalInterest - plan.totalInterest
            if (months > 0 || interest > 0) {
                Text(
                    "Put this towards your loans and you'll be debt-free ${Fmt.duration(months.coerceAtLeast(0))} sooner, saving ${Fmt.compact(interest)} in interest.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        opportunities.forEach { o ->
            HorizontalDivider()
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(vertical = 4.dp)) {
                IconBadge(o.category.icon, o.category.defaultKind.color, 34.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("${o.category.label}: cut ${o.cutPct}%", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text("Now ${Fmt.money(o.current)}/mo. ${o.tip}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(8.dp))
                Text("+${Fmt.compact(o.monthlySaving)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = Semantic.Good)
            }
        }
    }
}

@Composable
private fun BudgetRuleCard(s: FinanceSummary) {
    val income = s.monthlyIncome
    val needs = (s.needs + s.totalEmi) / income
    val wants = s.wants / income
    val saved = ((s.freeCash + s.savingContributions) / income).coerceAtLeast(0.0)
    AppCard {
        CardTitle("50 / 30 / 20 check", "Needs (incl. EMIs) ≤ 50% · Wants ≤ 30% · Savings ≥ 20%")
        BudgetBar("Needs + EMIs", needs, 0.5, FlowColors.Needs, overIsBad = true)
        BudgetBar("Wants", wants, 0.3, FlowColors.Wants, overIsBad = true)
        BudgetBar("Savings", saved, 0.2, FlowColors.Savings, overIsBad = false)
    }
}

@Composable
private fun BudgetBar(label: String, actual: Double, target: Double, color: Color, overIsBad: Boolean) {
    val ok = if (overIsBad) actual <= target else actual >= target
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(Fmt.pct(actual), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = if (ok) Semantic.Good else Semantic.Warn)
            Text(" / ${Fmt.pct(target)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(4.dp))
        ThinProgress(actual.toFloat(), color, height = 6.dp)
    }
}
