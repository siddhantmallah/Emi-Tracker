@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.loanly.app.ui.screens

import com.loanly.app.ui.components.BrandOrIcon
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.loanly.app.ads.BannerAd
import com.loanly.app.data.Frequency
import com.loanly.app.data.Income
import com.loanly.app.domain.ContextEngine
import com.loanly.app.domain.ExpenseStatus
import com.loanly.app.domain.FinanceSummary
import com.loanly.app.domain.NudgeAction
import com.loanly.app.ui.components.*
import com.loanly.app.ui.theme.Bento
import com.loanly.app.ui.theme.Pastel
import com.loanly.app.ui.theme.FlowColors
import com.loanly.app.ui.theme.HeroNumber
import com.loanly.app.ui.theme.LocalGlass
import com.loanly.app.util.Fmt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.temporal.ChronoUnit

@Composable
fun CashFlowScreen(
    summary: FinanceSummary?,
    onAddExpense: () -> Unit,
    onEditExpense: (Long) -> Unit,
    onAddIncome: () -> Unit,
    onEditIncome: (Long) -> Unit,
    onNudge: (NudgeAction) -> Unit = {},
    spend: com.loanly.app.domain.SpendReport? = null,
    onOpenSpending: () -> Unit = {},
    /** Monthly cost of the subscriptions found, and money lent still out: null while working out. */
    subscriptionsMonthly: Double? = null,
    lentOut: Double? = null,
    onOpenSubscriptions: () -> Unit = {},
    onOpenLent: () -> Unit = {},
) {
    val pager = rememberPagerState { 2 }
    val scope = rememberCoroutineScope()
    LoanlyScaffold(
        title = "Cash flow",
        actions = {
            HeaderAddButton(
                listOf(
                    GooAction("Add expense", Lucide.ReceiptText, onAddExpense),
                    GooAction("Add income", Lucide.Banknote, onAddIncome),
                ),
                contentDescription = "Add expense or income",
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            LiquidSegmented(
                listOf("Spending", "Income"),
                pager.currentPage,
                { scope.launch { pager.animateScrollToPage(it) } },
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                icons = listOf(Lucide.ReceiptText, Lucide.Banknote),
                height = 50.dp,
            )
            if (summary == null) {
                LoadingBox(PaddingValues())
            } else {
                HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
                    val listPad = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = padding.calculateBottomPadding() + 120.dp)
                    if (page == 0) SpendingPage(summary, listPad, onAddExpense, onEditExpense, onNudge, spend, onOpenSpending) {
                        ShortcutPair(subscriptionsMonthly, lentOut, onOpenSubscriptions, onOpenLent, Modifier.popIn(2))
                    }
                    else IncomePage(summary, listPad, onAddIncome, onEditIncome, onNudge)
                }
            }
        }
    }
}

// ---------------- Spending ----------------

@Composable
private fun SpendingPage(
    s: FinanceSummary,
    pad: PaddingValues,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
    onNudge: (NudgeAction) -> Unit,
    spend: com.loanly.app.domain.SpendReport?,
    onOpenSpending: () -> Unit,
    shortcuts: @Composable () -> Unit,
) {
    var showEnded by rememberSaveable { mutableStateOf(false) }
    val nudges = remember(s, Fmt.region) { ContextEngine.forExpenses(s) }
    val marks = remember(s) { monthMarks(s) }
    val payday = remember(s, Fmt.region) { ContextEngine.mainIncome(s)?.let { s.today.withDayOfMonth(minOf(it.creditDay, s.today.lengthOfMonth())) } }
    LazyColumn(contentPadding = pad, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { FlowHero(s, Modifier.popIn(0)) }
        if (nudges.isNotEmpty()) item { ContextRail(nudges, onNudge, Modifier.popIn(1)) }
        item { HistoryTeaser(spend, onOpenSpending, Modifier.popIn(2)) }
        item { shortcuts() }
        if (s.expenses.isEmpty()) {
            item { EmptyTile(Lucide.ReceiptText, "No bills or expenses yet", "Add rent, bills, groceries, subscriptions and SIPs with their due dates. You'll see your month laid out day by day.", "Add an expense", onAdd) }
            return@LazyColumn
        }
        item { MonthStrip(s.today, marks, payday, Modifier.popIn(2)) }
        if (s.categoryTotals.isNotEmpty()) item { CategoryGrid(s, Modifier.popIn(3)) }
        val active = s.activeExpenses.sortedBy { it.nextDueDate }
        item { SectionHeader("Recurring", "${active.size} · ${Fmt.compact(s.totalExpenses)}/mo") }
        items(active, key = { it.expense.id }) { ExpenseRow(it, s, Modifier.animateItem()) { onEdit(it.expense.id) } }
        val ended = s.expenses.filter { !it.isActive }
        if (ended.isNotEmpty()) {
            item {
                Text(
                    if (showEnded) "Hide ${ended.size} ended" else "Show ${ended.size} ended",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable { showEnded = !showEnded }.padding(horizontal = 8.dp, vertical = 8.dp),
                )
            }
            item {
                AnimatedVisibility(showEnded, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { ended.forEach { e -> ExpenseRow(e, s) { onEdit(e.expense.id) } } }
                }
            }
        }
        item { BannerAd() }
    }
}

private fun monthMarks(s: FinanceSummary): List<DayMark> {
    val left = s.today.lengthOfMonth() - s.today.dayOfMonth
    return s.upcomingDues(left.toLong()).map { d ->
        val color = if (d.isLoan) FlowColors.Emi else s.expenses.firstOrNull { it.expense.id == d.refId }?.expense?.kind?.color ?: FlowColors.Needs
        DayMark(d.date, color, d.title, d.amount)
    }
}

/** A door to the spending history: this month's real spend, its pace and the top habit. */
@Composable
private fun HistoryTeaser(spend: com.loanly.app.domain.SpendReport?, onOpen: () -> Unit, modifier: Modifier) {
    val has = spend?.hasData == true
    BentoTile(modifier.fillMaxWidth(), color = Pastel.Lavender, contentColor = Bento.Ink, onClick = onOpen, onClickLabel = "Open spending history", padding = 0.dp) {
        Box(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("HISTORY & HABITS", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Black, letterSpacing = 1.4.sp, modifier = Modifier.weight(1f))
                    Box(Modifier.size(36.dp).clip(CircleShape).background(Bento.Ink), contentAlignment = Alignment.Center) {
                        Icon(Lucide.ArrowUpRight, contentDescription = null, tint = Pastel.Lavender, modifier = Modifier.size(18.dp))
                    }
                }
                if (has) {
                    val r = spend!!
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(Fmt.compact(r.thisMonth), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black, letterSpacing = (-1.5).sp)
                        Text(" spent so far", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 6.dp))
                    }
                    val line = r.nudges.firstOrNull()?.title ?: r.habits.firstOrNull()?.let { "${it.payee}: ${Fmt.compact(it.perMonth)} a month" }
                    if (line != null) Text(line, style = MaterialTheme.typography.bodyMedium, color = Bento.Ink.copy(alpha = 0.7f))
                } else {
                    Spacer(Modifier.height(6.dp))
                    Text("See what you really spend", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                    Text("Your bank's debit alerts become a month-by-month history, with the small habits that add up.", style = MaterialTheme.typography.bodyMedium, color = Bento.Ink.copy(alpha = 0.7f))
                }
            }
        }
    }
}

/** Where the month's income goes, as one bar split into EMIs, needs, wants, saving and free. */
@Composable
private fun FlowHero(s: FinanceSummary, modifier: Modifier) {
    val glass = LocalGlass.current
    val income = s.monthlyIncome
    val parts = listOf(
        FlowPart("EMIs", s.totalEmi, FlowColors.Emi),
        FlowPart("Needs", s.needs, FlowColors.Needs),
        FlowPart("Wants", s.wants, FlowColors.Wants),
        FlowPart("Saving", s.savingContributions, FlowColors.Savings),
        FlowPart("Free", s.freeCash.coerceAtLeast(0.0), Bento.Lime),
    )
    val base = maxOf(income, s.totalOutflow, 1.0)
    BentoTile(modifier.fillMaxWidth(), color = glass.heroColor, contentColor = Bento.Bone, padding = 20.dp) {
        Text(if (income > 0) "Left after everything" else "Going out every month", style = MaterialTheme.typography.titleSmall, color = glass.heroMuted)
        if (income > 0) {
            CountUpText(s.freeCash, { Fmt.money(it) }, HeroNumber, color = if (s.freeCash >= 0) Bento.Lime else Bento.Coral)
            Text(
                if (s.freeCash >= 0) "of ${Fmt.money(income)} coming in" else "short of ${Fmt.money(income)} coming in",
                style = MaterialTheme.typography.bodyMedium,
                color = glass.heroMuted,
            )
        } else {
            CountUpText(s.totalOutflow, { Fmt.money(it) }, HeroNumber, color = Bento.Lime)
            Text("Add income to see what's left", style = MaterialTheme.typography.bodyMedium, color = glass.heroMuted)
        }
        Spacer(Modifier.height(16.dp))
        FlowBar(parts.map { it.color to it.amount / base })
        Spacer(Modifier.height(14.dp))
        FlowRow(maxItemsInEachRow = 3, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            parts.filter { it.amount > 0 }.forEach { p ->
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(p.color))
                        Spacer(Modifier.width(5.dp))
                        Text(p.label, style = MaterialTheme.typography.labelMedium, color = glass.heroMuted)
                    }
                    Text(Fmt.compact(p.amount), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold)
                    if (income > 0) Text(Fmt.pct(p.amount / income), style = MaterialTheme.typography.labelSmall, color = glass.heroMuted)
                }
            }
        }
    }
}

private data class FlowPart(val label: String, val amount: Double, val color: Color)

/** Segments grow in one after another, then share the bar by their size. */
@Composable
private fun FlowBar(parts: List<Pair<Color, Double>>) {
    val shown = parts.filter { it.second > 0 }
    val anims = remember(shown.size) { shown.map { Animatable(introFrom(it.second.toFloat().coerceAtLeast(0f))) } }
    LaunchedEffect(shown.map { it.second }) {
        anims.forEachIndexed { i, a ->
            launch {
                delay(120L + i * 70L)
                a.animateTo(shown[i].second.toFloat().coerceAtLeast(0f), spring(dampingRatio = 0.7f, stiffness = 140f))
            }
        }
    }
    Row(Modifier.fillMaxWidth().height(22.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        shown.forEachIndexed { i, (c, _) ->
            val w = anims.getOrNull(i)?.value ?: 0f
            if (w > 0.002f) Box(Modifier.weight(w).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(c))
        }
        val rest = 1f - anims.sumOf { it.value.toDouble() }.toFloat()
        if (rest > 0.002f) Spacer(Modifier.weight(rest))
    }
}

/** Top categories as a bento grid of their own colours. */
@Composable
private fun CategoryGrid(s: FinanceSummary, modifier: Modifier) {
    val total = s.totalExpenses.takeIf { it > 0 } ?: 1.0
    val top = s.categoryTotals.take(6)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader("By category", if (s.categoryTotals.size > 6) "Top 6 of ${s.categoryTotals.size}" else null)
        top.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (cat, amount) ->
                    BentoTile(Modifier.weight(1f), color = cat.tint, contentColor = Bento.Ink, padding = 14.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BlobIcon(cat.icon, Color.White.copy(alpha = 0.55f), size = 36.dp)
                            Spacer(Modifier.weight(1f))
                            Text(Fmt.pct(amount / total), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(cat.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(Fmt.money(amount), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                        Spacer(Modifier.height(8.dp))
                        LiquidBar((amount / top.first().second).toFloat(), Bento.Ink, track = Color.White.copy(alpha = 0.45f), height = 8.dp)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ExpenseRow(status: ExpenseStatus, s: FinanceSummary, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val e = status.expense
    val days = status.nextDueDate?.let { ChronoUnit.DAYS.between(s.today, it) }
    BentoTile(modifier.fillMaxWidth(), onClick = onClick, onClickLabel = "Edit ${e.name}", padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrandOrIcon(listOf(e.name), e.category.icon, e.category.tint, size = 46.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(e.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(e.kind.color))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        buildString {
                            append(e.frequency.label)
                            append(" · ")
                            append(Fmt.ordinal(e.dueDay))
                            if (e.autoDebit) append(" · Auto")
                            status.remainingMonths?.takeIf { status.isActive }?.let { append(" · ${Fmt.duration(it)} left") }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(Fmt.money(e.amount), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold)
                when {
                    !status.isActive -> Text("Ended", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    days != null && days <= 3 -> SmallChip(Fmt.dueIn(days), Bento.Lime, Bento.Ink)
                    days != null -> Text(
                        if (e.frequency != Frequency.MONTHLY) "${Fmt.compact(status.monthly)}/mo" else Fmt.dueIn(days),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// ---------------- Income ----------------

@Composable
private fun IncomePage(
    s: FinanceSummary,
    pad: PaddingValues,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
    onNudge: (NudgeAction) -> Unit,
) {
    val nudges = remember(s, Fmt.region) { ContextEngine.forIncome(s) }
    LazyColumn(contentPadding = pad, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (s.incomes.isEmpty()) {
            item { EmptyTile(Lucide.Banknote, "Add what comes in", "Your salary and any other monthly income. It unlocks your savings rate, EMI burden and payoff plans.", "Add income", onAdd) }
            return@LazyColumn
        }
        item { IncomeHero(s, Modifier.popIn(0)) }
        if (nudges.isNotEmpty()) item { ContextRail(nudges, onNudge, Modifier.popIn(1)) }
        item { EveryHundred(s, Modifier.popIn(2)) }
        item { SectionHeader("Sources", "${s.incomes.size} · ${Fmt.compact(s.monthlyIncome)}/mo") }
        items(s.incomes.sortedByDescending { it.amount }, key = { it.id }) { IncomeRow(it, s, Modifier.animateItem()) { onEdit(it.id) } }
        item { BannerAd() }
    }
}

/** Total income and a flask that fills up as payday gets closer. */
@Composable
private fun IncomeHero(s: FinanceSummary, modifier: Modifier) {
    val glass = LocalGlass.current
    val main = ContextEngine.mainIncome(s)
    val payday = main?.let { ContextEngine.nextCredit(it, s.today) }
    val days = payday?.let { ChronoUnit.DAYS.between(s.today, it) }
    val cycle = payday?.let { ChronoUnit.DAYS.between(it.minusMonths(1), it).coerceAtLeast(1) }
    val progress = if (days != null && cycle != null) (1f - days.toFloat() / cycle).coerceIn(0f, 1f) else 0f
    BentoTile(modifier.fillMaxWidth(), color = glass.heroColor, contentColor = Bento.Bone, padding = 20.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Comes in every month", style = MaterialTheme.typography.titleSmall, color = glass.heroMuted)
                CountUpText(s.monthlyIncome, { Fmt.compact(it) }, HeroNumber, color = Bento.Lime)
                Text(Fmt.money(s.monthlyIncome * 12) + " a year", style = MaterialTheme.typography.bodyMedium, color = glass.heroMuted)
            }
            if (days != null && main != null) {
                RingGauge(progress, Bento.Lime, Modifier.size(108.dp), stroke = 8.dp, track = Color.White.copy(alpha = 0.08f), tickColor = Color.White.copy(alpha = 0.18f)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            if (days == 0L) "Today" else "$days",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Black,
                            color = Bento.Bone,
                        )
                        Text(
                            if (days == 0L) "payday" else if (days == 1L) "day to pay" else "days to pay",
                            style = MaterialTheme.typography.labelSmall,
                            color = glass.heroMuted,
                        )
                    }
                }
            }
        }
    }
}

/** "Of every 100 you earn": EMIs, bills and lifestyle, and what you keep. */
@Composable
private fun EveryHundred(s: FinanceSummary, modifier: Modifier) {
    val income = s.monthlyIncome.takeIf { it > 0 } ?: return
    val emi = s.totalEmi / income * 100
    val bills = (s.needs + s.wants) / income * 100
    val kept = 100 - emi - bills
    AppCard(modifier) {
        Text("Of every ${Fmt.money(100.0)} you earn", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HundredCell("EMIs", emi, FlowColors.Emi, Modifier.weight(1f))
            HundredCell("Bills & life", bills, FlowColors.Needs, Modifier.weight(1f))
            HundredCell(if (kept >= 0) "You keep" else "Short by", kotlin.math.abs(kept), if (kept >= 0) Bento.Lime else Bento.Coral, Modifier.weight(1f))
        }
    }
}

@Composable
private fun HundredCell(label: String, value: Double, color: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(color.copy(alpha = 0.22f)).padding(12.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        CountUpText(value, { Fmt.money(it) }, MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black))
    }
}

@Composable
private fun IncomeRow(income: Income, s: FinanceSummary, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val share = if (s.monthlyIncome > 0) income.amount / s.monthlyIncome else 0.0
    val next = ContextEngine.nextCredit(income, s.today)
    val days = ChronoUnit.DAYS.between(s.today, next)
    BentoTile(modifier.fillMaxWidth(), onClick = onClick, onClickLabel = "Edit ${income.source}", padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BlobIcon(income.type.icon, income.type.tint, size = 46.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(income.source, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${income.type.label} · on the ${Fmt.ordinal(income.creditDay)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(Fmt.money(income.amount), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold)
                if (days <= 3) SmallChip(if (days == 0L) "Today" else "In $days d", Bento.Lime, Bento.Ink)
                else Text("in $days days", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (s.incomes.size > 1) {
            Spacer(Modifier.height(10.dp))
            LiquidBar(share.toFloat(), MaterialTheme.colorScheme.primary, track = MaterialTheme.colorScheme.surfaceContainerHighest, height = 8.dp)
            Text("${Fmt.pct(share)} of your income", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

// ---------------- Shared ----------------

@Composable
fun SectionHeader(title: String, trailing: String? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp, start = 2.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SmallChip(text: String, bg: Color, fg: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.ExtraBold,
        color = fg,
        maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
fun EmptyTile(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, message: String, cta: String, onClick: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BentoTile(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow, padding = 0.dp) {
            Box(Modifier.fillMaxWidth().heightIn(min = 200.dp)) {
                Column(Modifier.padding(22.dp).align(Alignment.BottomStart)) {
                    BlobIcon(icon, Bento.Lime, size = 50.dp)
                    Spacer(Modifier.height(14.dp))
                    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                    Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        InkButton(cta, onClick, icon = Lucide.Plus)
    }
}

/** Two doors side by side: subscriptions found in bank messages, and money lent to people. */
@Composable
private fun ShortcutPair(subs: Double?, lent: Double?, onSubs: () -> Unit, onLent: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ShortcutTile(Lucide.Repeat, Pastel.Sky, "Subscriptions", subs?.takeIf { it > 0 }?.let { "${Fmt.compact(it)}/mo" } ?: "Autopays & trials", onSubs, Modifier.weight(1f))
        ShortcutTile(Lucide.HandCoins, Pastel.Butter, "Money lent", lent?.takeIf { it > 0 }?.let { "${Fmt.compact(it)} out" } ?: "Who owes you", onLent, Modifier.weight(1f))
    }
}

@Composable
private fun ShortcutTile(icon: androidx.compose.ui.graphics.vector.ImageVector, fill: Color, title: String, value: String, onClick: () -> Unit, modifier: Modifier) {
    BentoTile(modifier, color = fill, contentColor = Bento.Ink, onClick = onClick, onClickLabel = "Open $title", padding = 14.dp) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(value, style = MaterialTheme.typography.bodySmall, color = Bento.Ink.copy(alpha = 0.7f), maxLines = 1)
    }
}
