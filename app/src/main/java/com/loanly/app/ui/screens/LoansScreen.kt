@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.loanly.app.ui.screens

import com.loanly.app.ui.components.BrandOrIcon
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.loanly.app.ads.BannerAd
import com.loanly.app.domain.ContextEngine
import com.loanly.app.domain.FinanceSummary
import com.loanly.app.domain.LoanStatus
import com.loanly.app.domain.NudgeAction
import com.loanly.app.ui.components.*
import com.loanly.app.ui.theme.Bento
import com.loanly.app.ui.theme.HeroNumber
import com.loanly.app.ui.theme.LocalGlass
import com.loanly.app.util.Fmt
import java.time.temporal.ChronoUnit

private enum class LoanSort(val label: String) { DUE("Due soon"), COST("Costliest"), SIZE("Biggest") }

@Composable
fun LoansScreen(
    summary: FinanceSummary?,
    onAdd: () -> Unit,
    onOpen: (Long) -> Unit,
    onNudge: (NudgeAction) -> Unit = {},
    guard: com.loanly.app.domain.BounceGuardReport? = null,
    onOpenGuard: () -> Unit = {},
) {
    LoanlyScaffold(
        title = "Loans",
        actions = { HeaderAddButton(listOf(GooAction("Add loan", Lucide.Landmark, onAdd)), contentDescription = "Add loan") },
    ) { padding ->
        when {
            summary == null -> LoadingBox(padding)
            summary.loans.isEmpty() -> LoansEmpty(padding, onAdd)
            else -> LoansContent(summary, padding, onOpen, onNudge, guard, onOpenGuard)
        }
    }
}

@Composable
private fun LoansContent(
    s: FinanceSummary,
    padding: PaddingValues,
    onOpen: (Long) -> Unit,
    onNudge: (NudgeAction) -> Unit,
    guard: com.loanly.app.domain.BounceGuardReport?,
    onOpenGuard: () -> Unit,
) {
    var sort by rememberSaveable { mutableStateOf(LoanSort.DUE) }
    var showClosed by rememberSaveable { mutableStateOf(false) }
    val nudges = remember(s, Fmt.region) { ContextEngine.forLoans(s) }
    val rank = remember(s, Fmt.region) { ContextEngine.costRank(s) }
    val sorted = remember(s, sort) {
        when (sort) {
            LoanSort.DUE -> s.activeLoans.sortedWith(compareBy<LoanStatus> { it.overdue.isEmpty() }.thenBy { it.nextDueDate })
            LoanSort.COST -> s.activeLoans.sortedByDescending { it.loan.annualRate }
            LoanSort.SIZE -> s.activeLoans.sortedByDescending { it.outstanding }
        }
    }
    LazyColumn(contentPadding = listPadding(padding, 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { LoansHero(s, Modifier.popIn(0)) }
        if (guard != null && guard.plans.isNotEmpty()) item { GuardHomeTile(guard, onOpenGuard, Modifier.popIn(1)) }
        if (nudges.isNotEmpty()) item { ContextRail(nudges, onNudge, Modifier.popIn(1)) }
        if (s.activeLoans.size > 1) {
            item {
                LiquidSegmented(
                    LoanSort.entries.map { it.label },
                    sort.ordinal,
                    { sort = LoanSort.entries[it] },
                    Modifier.popIn(2).padding(top = 4.dp),
                    height = 46.dp,
                )
            }
        }
        items(sorted, key = { it.loan.id }) { l ->
            LoanCard(l, s, rank[l.loan.id], Modifier.animateItem()) { onOpen(l.loan.id) }
        }
        if (s.closedLoans.isNotEmpty()) {
            item {
                val turn by animateFloatAsState(if (showClosed) 180f else 0f, label = "chev")
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { showClosed = !showClosed }
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Lucide.PartyPopper, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Closed · ${s.closedLoans.size}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                    Text(
                        Fmt.compact(s.closedLoans.sumOf { it.loan.principal }) + " repaid",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(Lucide.ChevronDown, contentDescription = if (showClosed) "Hide closed loans" else "Show closed loans", modifier = Modifier.padding(start = 6.dp).size(18.dp).graphicsLayer { rotationZ = turn })
                }
            }
            item {
                AnimatedVisibility(showClosed, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        s.closedLoans.forEach { ClosedLoanRow(it) { onOpen(it.loan.id) } }
                    }
                }
            }
        }
        item { BannerAd() }
    }
}

@Composable
private fun LoansHero(s: FinanceSummary, modifier: Modifier) {
    val glass = LocalGlass.current
    val principal = s.activeLoans.sumOf { it.loan.principal }
    val repaid = if (principal > 0) (s.activeLoans.sumOf { it.principalRepaid } / principal).toFloat() else 1f
    BentoTile(modifier.fillMaxWidth(), color = glass.heroColor, contentColor = Bento.Bone, padding = 20.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Still to repay", style = MaterialTheme.typography.titleSmall, color = glass.heroMuted)
                CountUpText(s.totalOutstanding, { Fmt.compact(it) }, HeroNumber, color = Bento.Lime)
                Text(
                    "across ${Fmt.plural(s.activeLoans.size, "loan")}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = glass.heroMuted,
                )
            }
            RingGauge(repaid, Bento.Lime, Modifier.size(112.dp), stroke = 8.dp, track = Color.White.copy(alpha = 0.08f), tickColor = Color.White.copy(alpha = 0.18f)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        Fmt.pct(repaid.toDouble()),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black,
                        color = Bento.Bone,
                    )
                    Text("repaid", style = MaterialTheme.typography.labelSmall, color = glass.heroMuted)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth()) {
            HeroStat("Every month", Fmt.compact(s.totalEmi), Modifier.weight(1f))
            HeroStat("Debt-free", s.debtFreeDate?.let(Fmt::monthYear) ?: "Never", Modifier.weight(1f))
            HeroStat("Interest left", Fmt.compact(s.totalRemainingInterest), Modifier.weight(1f))
        }
    }
}

@Composable
private fun HeroStat(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = LocalGlass.current.heroMuted)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}

/** One active loan as a tile: what's left, how far along, and what happens next. */
@Composable
fun LoanCard(l: LoanStatus, s: FinanceSummary, costRank: Int?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val loan = l.loan
    val overdue = l.overdue.isNotEmpty()
    val days = l.nextDueDate?.let { ChronoUnit.DAYS.between(s.today, it) }
    BentoTile(modifier.fillMaxWidth(), onClick = onClick, onClickLabel = "Open ${loan.name}", padding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrandOrIcon(listOf(loan.lender, loan.name), loan.type.icon, loan.type.tint, size = 48.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(loan.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    loan.lender.ifBlank { loan.type.label },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(Fmt.money(loan.emi), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                Text("a month", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("Left to pay", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(Fmt.money(l.outstanding), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
            }
            RateChip(loan.annualRate, if (s.activeLoans.size > 1 && costRank == 1) "costliest" else null)
        }
        Spacer(Modifier.height(10.dp))
        LiquidBar(l.repaidFraction, MaterialTheme.colorScheme.primary, track = MaterialTheme.colorScheme.surfaceContainerHighest, height = 16.dp)
        Spacer(Modifier.height(6.dp))
        Row {
            Text(
                "${Fmt.pct(l.repaidFraction.toDouble())} repaid",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${l.emisPaid} of ${loan.tenureMonths} EMIs",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when {
                overdue -> StatusChip(Lucide.CircleAlert, Fmt.overdueEmis(l.overdue.size, loan.emi), Bento.Coral, Bento.Ink)
                days != null -> StatusChip(
                    Lucide.CalendarClock,
                    "EMI ${Fmt.dueIn(days).lowercase()}",
                    if (days <= 3) Bento.Lime else MaterialTheme.colorScheme.surfaceContainerHigh,
                    if (days <= 3) Bento.Ink else MaterialTheme.colorScheme.onSurface,
                )
            }
            when (val m = l.monthsToClose) {
                null -> StatusChip(Lucide.TriangleAlert, "Not reducing", Bento.Coral, Bento.Ink)
                else -> StatusChip(Lucide.Hourglass, "${Fmt.duration(m)} left", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface)
            }
            l.closureDate?.let {
                StatusChip(Lucide.Flag, "Ends ${Fmt.monthYear(it)}", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun RateChip(rate: Double, note: String?) {
    val (bg, fg) = when {
        rate >= 16 -> Bento.Coral to Bento.Ink
        rate >= 11 -> com.loanly.app.ui.theme.Pastel.Butter to Bento.Ink
        else -> com.loanly.app.ui.theme.Pastel.Mint to Bento.Ink
    }
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Lucide.Percent, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(Fmt.rate(rate) + (note?.let { " · $it" } ?: ""), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, color = fg)
    }
}

@Composable
fun StatusChip(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, bg: Color, fg: Color) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(5.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = fg, maxLines = 1)
    }
}

@Composable
private fun ClosedLoanRow(l: LoanStatus, onClick: () -> Unit) {
    BentoTile(Modifier.fillMaxWidth(), onClick = onClick, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrandOrIcon(listOf(l.loan.lender, l.loan.name), l.loan.type.icon, l.loan.type.tint, size = 38.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(l.loan.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "Closed ${l.closureDate?.let(Fmt::monthYear) ?: ""} · ${Fmt.compact(l.loan.principal)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            BlobIcon(Lucide.Check, Bento.Lime, size = 30.dp)
        }
    }
}

@Composable
private fun LoansEmpty(padding: PaddingValues, onAdd: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(padding).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BentoTile(Modifier.fillMaxWidth().popIn(0), color = Bento.Lime, contentColor = Bento.Ink, padding = 0.dp) {
            Box(Modifier.fillMaxWidth().height(240.dp)) {
                Column(Modifier.padding(22.dp).align(Alignment.BottomStart)) {
                    BlobIcon(Lucide.Landmark, Color.White.copy(alpha = 0.6f), size = 52.dp)
                    Spacer(Modifier.height(14.dp))
                    Text("No loans yet", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                    Text(
                        "Add a home, car or personal loan, or a card EMI. You'll see what's left, how far along you are, and your debt-free date.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        InkButton("Add your first loan", onAdd, Modifier.popIn(1), icon = Lucide.Plus)
    }
}
