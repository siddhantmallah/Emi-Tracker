package com.loanly.app.ui.screens

import com.loanly.app.ui.components.BrandOrIcon
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.loanly.app.domain.Habit
import com.loanly.app.domain.PayeeTotal
import com.loanly.app.domain.SpendGroup
import com.loanly.app.domain.SpendIntel
import com.loanly.app.domain.SpendReport
import com.loanly.app.domain.SpendTxn
import com.loanly.app.ui.components.*
import com.loanly.app.ui.theme.Bento
import com.loanly.app.ui.theme.HeroNumber
import com.loanly.app.ui.theme.LocalGlass
import com.loanly.app.ui.theme.Pastel
import com.loanly.app.util.Fmt
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

val SpendGroup.tint: Color
    get() = when (this) {
        SpendGroup.FOOD -> Pastel.Peach
        SpendGroup.PAAN -> Pastel.Rose
        SpendGroup.GROCERY -> Pastel.Mint
        SpendGroup.HEALTH -> Pastel.Sky
        SpendGroup.TRANSPORT -> Pastel.Butter
        SpendGroup.SHOPPING -> Pastel.Lavender
        SpendGroup.BILLS -> Pastel.Lime
        SpendGroup.SUBSCRIPTIONS -> Pastel.Lavender
        SpendGroup.FUN -> Pastel.Rose
        SpendGroup.INVEST -> Pastel.Sky
        SpendGroup.OTHER -> Pastel.Sand
        SpendGroup.PEOPLE -> Pastel.Butter
        SpendGroup.TRANSFER -> Pastel.Sand
        SpendGroup.CARD_PAY -> Pastel.Sky
    }

val SpendGroup.icon: ImageVector
    @Composable get() = when (this) {
        SpendGroup.FOOD -> Lucide.Utensils
        SpendGroup.PAAN -> Lucide.Flame
        SpendGroup.GROCERY -> Lucide.ShoppingBasket
        SpendGroup.HEALTH -> Lucide.HeartPulse
        SpendGroup.TRANSPORT -> Lucide.Fuel
        SpendGroup.SHOPPING -> Lucide.ShoppingBag
        SpendGroup.BILLS -> Lucide.Zap
        SpendGroup.SUBSCRIPTIONS -> Lucide.Tv
        SpendGroup.FUN -> Lucide.Clapperboard
        SpendGroup.INVEST -> Lucide.PiggyBank
        SpendGroup.OTHER -> Lucide.Shapes
        SpendGroup.PEOPLE -> Lucide.Users
        SpendGroup.TRANSFER -> Lucide.Landmark
        SpendGroup.CARD_PAY -> Lucide.CreditCard
    }

/**
 * Spending history read from bank messages: this month's pace against last month, what's
 * been noticed, six months at a glance, the small habits that add up, a 5-week heat map,
 * the weekly rhythm, and where it all went.
 */
@Composable
fun SpendingScreen(
    report: SpendReport?,
    autoTracking: Boolean,
    onBack: () -> Unit,
    onOpenMessages: () -> Unit,
    budgets: com.loanly.app.domain.BudgetReport? = null,
    onOpenBudgets: () -> Unit = {},
) {
    LoanlyScaffold(title = "Spending", onBack = onBack) { pad ->
        val r = report
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 4.dp, bottom = pad.calculateBottomPadding() + 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (r == null || !r.hasData) {
                item {
                    EmptyTile(
                        Lucide.MessageSquareText,
                        if (autoTracking) "No spends read yet" else "Let your bank messages fill this in",
                        "Turn on auto-track and Budgee reads debit alerts from your bank on this phone. You'll see your history, habits and the small spends that add up. Nothing leaves your phone.",
                        if (autoTracking) "Check messages" else "Turn on auto-track",
                        onOpenMessages,
                    )
                }
                return@LazyColumn
            }
            item { PaceHero(r, Modifier.popIn(0)) }
            if (budgets != null) item { BudgetSummaryTile(budgets, onOpenBudgets, Modifier.popIn(1)) }
            if (r.nudges.isNotEmpty()) item { ContextRail(r.nudges, {}, Modifier.popIn(1), title = "Noticed in your spending") }
            item { MonthBars(r, Modifier.popIn(2)) }
            if (r.habits.isNotEmpty()) {
                item { SectionHeader("Habits that add up", "last 60 days") }
                item { HabitRow(r.habits) }
            }
            item { HeatMap(r, Modifier.popIn(3)) }
            item { WeekRhythm(r, Modifier.popIn(4)) }
            item { SectionHeader("Where it went", Fmt.monthYear(r.today)) }
            item { GroupList(r, Modifier.popIn(5)) }
            if (r.topPayees.isNotEmpty()) {
                item { SectionHeader("Places you pay most", "30 days") }
                item { PayeeList(r.topPayees) }
            }
            if (r.people.isNotEmpty()) {
                item { SectionHeader("People you send money to", "30 days") }
                item { PayeeList(r.people) }
            }
            if (r.biggest.isNotEmpty()) {
                item { SectionHeader("Biggest spends", "30 days") }
                item { BiggestList(r.biggest) }
            }
            item {
                Text(
                    "Read from ${r.txns.size} debit alerts on this phone. Transfers to people and other accounts are kept out of spending.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                )
            }
        }
    }
}

// ---------------- Pace ----------------

@Composable
private fun PaceHero(r: SpendReport, modifier: Modifier) {
    val glass = LocalGlass.current
    val faster = r.lastMonthSameDay > 0 && r.thisMonth > r.lastMonthSameDay
    val top = maxOf(r.thisMonth, r.lastMonthSameDay, 1.0)
    BentoTile(modifier.fillMaxWidth(), color = glass.heroColor, contentColor = Bento.Bone, padding = 0.dp) {
        Box(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                Text("Spent this month", style = MaterialTheme.typography.titleSmall, color = glass.heroMuted)
                CountUpText(r.thisMonth, { Fmt.money(it) }, HeroNumber, color = Bento.Lime)
                Text(
                    "${Fmt.compact(r.dailyAvg)} a day · day ${r.today.dayOfMonth} of ${r.today.lengthOfMonth()}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = glass.heroMuted,
                )
                Spacer(Modifier.height(18.dp))
                PaceLine("This month", r.thisMonth, top, if (faster) Bento.Coral else Bento.Lime)
                Spacer(Modifier.height(10.dp))
                PaceLine("Last month by the ${r.today.dayOfMonth}${suffix(r.today.dayOfMonth)}", r.lastMonthSameDay, top, Bento.Bone.copy(alpha = 0.55f))
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HeroStat("Heading for", Fmt.compact(r.projected), Modifier.weight(1f))
                    HeroStat("Last month", Fmt.compact(r.lastMonth), Modifier.weight(1f))
                    HeroStat("Sent out", Fmt.compact(r.thisMonthTransfers), Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PaceLine(label: String, value: Double, top: Double, color: Color) {
    val glass = LocalGlass.current
    Row(verticalAlignment = Alignment.Bottom) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = glass.heroMuted, modifier = Modifier.weight(1f))
        Text(Fmt.compact(value), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black)
    }
    Spacer(Modifier.height(5.dp))
    LiquidBar((value / top).toFloat(), color, track = Bento.Bone.copy(alpha = 0.08f), height = 12.dp)
}

@Composable
private fun HeroStat(label: String, value: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(Bento.Bone.copy(alpha = 0.07f)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = LocalGlass.current.heroMuted, maxLines = 1)
    }
}

// ---------------- Six months ----------------

@Composable
private fun MonthBars(r: SpendReport, modifier: Modifier) {
    val top = r.months.maxOf { it.spend + it.transfers }.coerceAtLeast(1.0)
    var picked by rememberSaveable { mutableIntStateOf(r.months.lastIndex) }
    val m = r.months[picked]
    BentoTile(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow, padding = 18.dp) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("Six months", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                Text(
                    "${m.month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}: ${Fmt.compact(m.spend)} spent · ${Fmt.compact(m.transfers)} sent",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth().height(150.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
            r.months.forEachIndexed { i, mt ->
                val on = i == picked
                val grow = remember { Animatable(introFrom(1f)) }
                LaunchedEffect(Unit) {
                    if (grow.value >= 1f) return@LaunchedEffect
                    kotlinx.coroutines.delay(i * 60L)
                    grow.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 120f))
                }
                val fill by animateColorAsState(if (on) Bento.Lime else Bento.Lime.copy(alpha = 0.35f), label = "bar")
                val sent = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).clickable { picked = i },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Text(
                        Fmt.compact(mt.spend),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (on) FontWeight.Black else FontWeight.Medium,
                        maxLines = 1,
                        color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Canvas(Modifier.fillMaxWidth().weight(1f)) {
                        val g = grow.value.coerceAtLeast(0f)
                        val spendH = (mt.spend / top).toFloat() * size.height * g
                        val sentH = (mt.transfers / top).toFloat() * size.height * g
                        val r12 = CornerRadius(12.dp.toPx())
                        if (sentH > 0f) drawRoundRect(sent, Offset(0f, size.height - spendH - sentH), Size(size.width, sentH + r12.x), r12)
                        if (spendH > 0f) drawRoundRect(fill, Offset(0f, size.height - spendH.coerceAtLeast(6f)), Size(size.width, spendH.coerceAtLeast(6f)), r12)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        mt.month.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(Bento.Lime))
            Text(" Spent", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)))
            Text(" Sent to people & accounts", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---------------- Habits ----------------

@Composable
private fun HabitRow(habits: List<Habit>) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.bleed(16.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
    ) {
        items(habits, key = { it.payee }) { h -> HabitCard(h) }
    }
}

@Composable
private fun HabitCard(h: Habit) {
    BentoTile(Modifier.width(230.dp), color = h.group.tint, contentColor = Bento.Ink, padding = 0.dp) {
        Box {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BrandOrIcon(listOf(h.payee), h.group.icon, Color.White.copy(alpha = 0.6f), size = 38.dp)
                    Spacer(Modifier.weight(1f))
                    Text(
                        String.format(Locale.ENGLISH, "%.1f× a week", h.perWeek),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Bento.Ink.copy(alpha = 0.1f)).padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(com.loanly.app.ui.components.Brands.displayName(h.payee), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${h.visits} visits · about ${Fmt.compact(h.avgTicket)} each", style = MaterialTheme.typography.bodySmall, color = Bento.Ink.copy(alpha = 0.65f), maxLines = 1)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(Fmt.compact(h.perMonth), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, letterSpacing = (-1).sp)
                    Text(" / month", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "${Fmt.compact(h.perYear)} a year",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = h.group.tint,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Bento.Ink).padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
}

// ---------------- Heat map ----------------

@Composable
private fun HeatMap(r: SpendReport, modifier: Modifier) {
    val top = r.daily.maxOf { it.second }.coerceAtLeast(1.0)
    var picked by remember { mutableStateOf(r.today) }
    val txOnDay = remember(picked, r) { r.txns.filter { it.date == picked && !it.group.isTransfer } }
    // Start on the Monday before the first day so columns line up with weekdays.
    val first = r.daily.first().first
    val start = first.minusDays((first.dayOfWeek.value - 1).toLong())
    val days = generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(r.today) }.toList()
    val byDay = r.daily.toMap()
    BentoTile(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow, padding = 18.dp) {
        Text("Your last five weeks", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
        Text("Darker days cost more. Tap one.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth()) {
            DayOfWeek.entries.forEach { d ->
                Text(
                    d.getDisplayName(TextStyle.NARROW, Locale.ENGLISH),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        days.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                week.forEach { d ->
                    val amount = byDay[d] ?: 0.0
                    val level = if (amount <= 0) 0f else (0.18f + 0.82f * kotlin.math.sqrt((amount / top).toFloat().coerceIn(0f, 1f)))
                    val shown by animateFloatAsState(level, spring(stiffness = 200f), label = "heat")
                    val on = d == picked
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .background(Bento.Lime.copy(alpha = shown))
                            .then(if (on) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(10.dp)) else Modifier)
                            .clickable(enabled = d in byDay) { picked = d },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "${d.dayOfMonth}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (on) FontWeight.Black else FontWeight.Medium,
                            color = if (shown > 0.55f) Bento.Ink else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (d in byDay) 1f else 0.35f),
                        )
                    }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Spacer(Modifier.height(10.dp))
        val label = picked.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH))
        Text(
            if (txOnDay.isEmpty()) "$label · no spends" else "$label · ${Fmt.money(txOnDay.sumOf { it.amount })} over ${txOnDay.size} payment${if (txOnDay.size > 1) "s" else ""}",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        txOnDay.take(4).forEach { t ->
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(t.group.tint))
                Spacer(Modifier.width(8.dp))
                Text(t.payee?.let(com.loanly.app.ui.components.Brands::displayName) ?: t.group.label, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(Fmt.money(t.amount), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// ---------------- Weekly rhythm ----------------

@Composable
private fun WeekRhythm(r: SpendReport, modifier: Modifier) {
    val top = r.weekday.maxOf { it.second }.coerceAtLeast(1.0)
    val peak = r.weekday.maxBy { it.second }
    BentoTile(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow, padding = 18.dp) {
        Text("Your week", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
        Text(
            if (peak.second > 0) "A typical ${peak.first.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} costs the most, about ${Fmt.compact(peak.second)}" else "Not enough spends yet",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            r.weekday.forEach { (d, v) ->
                val isPeak = d == peak.first && v > 0
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.BottomCenter) {
                        LiquidPillar((v / top).toFloat(), if (isPeak) Bento.Coral else Bento.Lime.copy(alpha = 0.75f))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(d.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).take(2), style = MaterialTheme.typography.labelSmall, fontWeight = if (isPeak) FontWeight.Black else FontWeight.Medium)
                }
            }
        }
    }
}

/** A rounded column that rises with a spring and a soft drop on top. */
@Composable
private fun LiquidPillar(fraction: Float, color: Color) {
    val grow = remember { Animatable(introFrom(fraction.coerceIn(0.04f, 1f))) }
    LaunchedEffect(fraction) { grow.animateTo(fraction.coerceIn(0.04f, 1f), spring(dampingRatio = 0.5f, stiffness = 90f)) }
    Canvas(Modifier.fillMaxSize()) {
        val h = size.height * grow.value
        val w = size.width
        drawRoundRect(color, Offset(0f, size.height - h), Size(w, h), CornerRadius(w / 2))
    }
}

// ---------------- Lists ----------------

@Composable
private fun GroupList(r: SpendReport, modifier: Modifier) {
    val spendGroups = r.groups.filter { !it.group.isTransfer && it.amount > 0 }
    val total = spendGroups.sumOf { it.amount }.coerceAtLeast(1.0)
    BentoTile(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow, padding = 14.dp) {
        if (spendGroups.isEmpty()) {
            Text("No spends yet this month.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        spendGroups.forEachIndexed { i, g ->
            if (i > 0) Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                BlobIcon(g.group.icon, g.group.tint, size = 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(g.group.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(Fmt.money(g.amount), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${g.count} payment${if (g.count == 1) "" else "s"} · ${SpendIntel.share(g.amount, total)}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        DeltaChip(g.amount, g.lastMonth)
                    }
                    Spacer(Modifier.height(6.dp))
                    LiquidBar((g.amount / total).toFloat(), g.group.tint, height = 8.dp, track = MaterialTheme.colorScheme.surfaceContainerHighest)
                }
            }
        }
    }
}

/** Change against all of last month. Up is coral, down is mint. */
@Composable
private fun DeltaChip(now: Double, before: Double) {
    if (before <= 0) {
        SmallChip("new", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface)
        return
    }
    val up = now > before
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(if (up) Bento.Coral.copy(alpha = 0.2f) else Pastel.Mint.copy(alpha = 0.3f)).padding(horizontal = 7.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (up) Lucide.ArrowUpRight else Lucide.ArrowDownRight, contentDescription = if (up) "up" else "down", modifier = Modifier.size(12.dp), tint = if (up) Bento.Coral else MaterialTheme.colorScheme.onSurface)
        Text(
            " ${Fmt.compact(kotlin.math.abs(now - before))} vs last month",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun PayeeList(list: List<PayeeTotal>) {
    BentoTile(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow, padding = 14.dp) {
        val top = list.maxOf { it.amount }.coerceAtLeast(1.0)
        list.forEachIndexed { i, p ->
            if (i > 0) Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val brand = remember(p.payee) { com.loanly.app.ui.components.Brands.find(p.payee) }
                if (brand != null) {
                    com.loanly.app.ui.components.BrandLogo(brand, size = 36.dp)
                } else {
                    Box(Modifier.size(36.dp).clip(CircleShape).background(p.group.tint), contentAlignment = Alignment.Center) {
                        Text(p.payee.take(1), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black, color = Bento.Ink)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(com.loanly.app.ui.components.Brands.displayName(p.payee), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    LiquidBar((p.amount / top).toFloat(), p.group.tint, height = 6.dp, track = Color.Transparent)
                }
                Spacer(Modifier.width(12.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(Fmt.money(p.amount), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black)
                    Text("${p.count}×", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun BiggestList(list: List<SpendTxn>) {
    BentoTile(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow, padding = 14.dp) {
        list.forEachIndexed { i, t ->
            if (i > 0) Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandOrIcon(listOf(t.payee), t.group.icon, t.group.tint, size = 36.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.payee?.let(com.loanly.app.ui.components.Brands::displayName) ?: t.group.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        t.at.format(DateTimeFormatter.ofPattern("EEE d MMM · h:mm a", Locale.ENGLISH)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(Fmt.money(t.amount), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black)
            }
        }
    }
}

private fun suffix(d: Int): String = when {
    d in 11..13 -> "th"
    d % 10 == 1 -> "st"
    d % 10 == 2 -> "nd"
    d % 10 == 3 -> "rd"
    else -> "th"
}
