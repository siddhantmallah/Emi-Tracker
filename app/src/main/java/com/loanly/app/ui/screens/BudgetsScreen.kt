package com.loanly.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.loanly.app.domain.BudgetLevel
import com.loanly.app.domain.BudgetLine
import com.loanly.app.domain.BudgetReport
import com.loanly.app.domain.BudgetSuggestion
import com.loanly.app.domain.BudgetText
import com.loanly.app.domain.Budgets
import com.loanly.app.domain.SpendGroup
import com.loanly.app.ui.components.*
import com.loanly.app.ui.theme.Bento
import com.loanly.app.ui.theme.FlowColors
import com.loanly.app.ui.theme.HeroNumber
import com.loanly.app.ui.theme.LocalGlass
import com.loanly.app.ui.theme.Pastel
import com.loanly.app.util.Fmt
import java.time.format.TextStyle
import java.util.Locale

private val BudgetLevel.color: Color
    get() = when (this) {
        BudgetLevel.OVER -> Bento.Coral
        BudgetLevel.NEAR -> Bento.AmberDeep
        BudgetLevel.PACE -> Bento.Amber
        BudgetLevel.ON_TRACK -> FlowColors.Free
    }

private val BudgetLevel.chip: String
    get() = when (this) {
        BudgetLevel.OVER -> "Over"
        BudgetLevel.NEAR -> "Nearly gone"
        BudgetLevel.PACE -> "Heading over"
        BudgetLevel.ON_TRACK -> "On track"
    }

private val SpendGroup?.budgetIcon: ImageVector
    @Composable get() = this?.icon ?: Lucide.Wallet

private val SpendGroup?.budgetTint: Color
    get() = this?.tint ?: Pastel.Lime

/** A budget bar: liquid fill for what's spent, a tick for where today's pace says it should be. */
@Composable
private fun BudgetBar(l: BudgetLine, track: Color, tick: Color, height: androidx.compose.ui.unit.Dp = 14.dp, fill: Color = l.level.color) {
    Box(Modifier.fillMaxWidth()) {
        LiquidBar(l.fraction.toFloat().coerceIn(0f, 1f), fill, track = track, height = height)
        Canvas(Modifier.matchParentSize()) {
            val x = (l.paceFraction * size.width).toFloat()
            drawLine(tick, Offset(x, -3.dp.toPx()), Offset(x, size.height + 3.dp.toPx()), strokeWidth = 2.dp.toPx())
        }
    }
}

// ---------------- Screen ----------------

/**
 * Monthly budgets per spending group, checked against what the bank says was spent: how much
 * is left, a daily allowance for the rest of the month, and a pace tick on every bar.
 */
@Composable
fun BudgetsScreen(
    report: BudgetReport?,
    onBack: () -> Unit,
    onSet: (key: String, amount: Double?) -> Unit,
    onSetAll: (Map<String, Double>) -> Unit,
    autoTracking: Boolean,
    onOpenMessages: () -> Unit,
) {
    var editing by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    LoanlyScaffold(title = "Budgets", onBack = onBack) { pad ->
        val r = report
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 4.dp, bottom = pad.calculateBottomPadding() + 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (r == null) return@LazyColumn
            if (r.isEmpty && r.suggestions.isEmpty()) {
                item {
                    EmptyTile(
                        Lucide.Target,
                        if (autoTracking) "A month of spends first" else "Budgets need your bank messages",
                        "Budgets are checked against the debits your bank sends by SMS. Once a month or so of spending is read, EMI Track suggests a budget for each kind of spend.",
                        if (autoTracking) "Add one anyway" else "Turn on auto-track",
                        if (autoTracking) ({ adding = true }) else onOpenMessages,
                    )
                }
                return@LazyColumn
            }
            item { BudgetHero(r, Modifier.popIn(0)) }
            if (r.isEmpty && r.suggestions.isNotEmpty()) item { SuggestionTile(r.suggestions, onSet, onSetAll, Modifier.popIn(1), first = true) }
            if (!r.isEmpty) item { SectionHeader("This month", "${r.today.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} · ${Fmt.plural(r.lines.first().daysLeft, "day")} left") }
            r.lines.forEachIndexed { i, l -> item(key = l.key) { BudgetCard(l, { editing = l.key }, Modifier.popIn(2 + i)) } }
            if (!r.isEmpty && r.suggestions.isNotEmpty()) item { SuggestionTile(r.suggestions, onSet, onSetAll, Modifier.popIn(2 + r.lines.size), first = false) }
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .clickable { adding = true }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(Bento.Lime), contentAlignment = Alignment.Center) {
                        Icon(Lucide.Plus, contentDescription = null, tint = Bento.Ink)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text("Add a budget", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold)
                }
            }
            item {
                Text(
                    "You'll get a heads-up when a budget is heading over, at 80%, and when it's used up. Spends come from your bank's SMS, and transfers to people or your own accounts don't count.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                )
            }
        }
    }

    val r = report
    editing?.let { key ->
        val line = r?.lines?.firstOrNull { it.key == key }
        BudgetDialog(
            title = line?.label ?: Budgets.groupOf(key)?.label ?: "All spending",
            current = line?.limit,
            hint = line?.lastMonth?.takeIf { it > 0 }?.let { "Last month: ${Fmt.money(it)}" },
            onSave = {
                onSet(key, it)
                editing = null
            },
            onRemove = {
                onSet(key, null)
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
    if (adding && r != null) {
        AddBudgetDialog(r, onSave = { k, v ->
            onSet(k, v)
            adding = false
        }, onDismiss = { adding = false })
    }
}

@Composable
private fun BudgetHero(r: BudgetReport, modifier: Modifier) {
    val glass = LocalGlass.current
    val total = r.total
    val limit = total?.limit ?: r.groupLines.sumOf { it.limit }
    val spent = total?.spent ?: r.groupLines.sumOf { it.spent }
    val left = limit - spent
    val days = r.today.lengthOfMonth() - r.today.dayOfMonth + 1
    BentoTile(modifier.fillMaxWidth(), color = glass.heroColor, contentColor = Bento.Bone, padding = 0.dp) {
        Box(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                if (r.isEmpty) {
                    Text("No budgets yet", style = MaterialTheme.typography.titleSmall, color = glass.heroMuted)
                    Text("Start with one tap", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, color = Bento.Lime)
                    Text("Budgets below come from your own months, a little under what you usually spend.", style = MaterialTheme.typography.bodyMedium, color = glass.heroMuted)
                    return@Column
                }
                Text(if (total != null) "Left to spend this month" else "Left in your budgets", style = MaterialTheme.typography.titleSmall, color = glass.heroMuted)
                CountUpText(kotlin.math.abs(left), { if (left < 0) "−" + Fmt.money(it) else Fmt.money(it) }, HeroNumber, color = if (left < 0) Bento.Coral else Bento.Lime)
                Text(
                    if (left < 0) "Over by that much, with ${Fmt.plural(days, "day")} to go."
                    else "About ${Fmt.money(left / days)} a day for ${Fmt.plural(days, "day")}, of ${Fmt.money(limit)}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = glass.heroMuted,
                )
                Spacer(Modifier.height(14.dp))
                val line = total ?: BudgetLine(Budgets.ALL, null, limit, spent, r.today, 0.0, null)
                BudgetBar(line, Bento.Bone.copy(alpha = 0.1f), Bento.Bone, height = 16.dp)
                Spacer(Modifier.height(6.dp))
                Text("The tick is where today's share of the month falls.", style = MaterialTheme.typography.labelSmall, color = glass.heroMuted)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val ok = r.lines.count { it.level == BudgetLevel.ON_TRACK }
                    HeroChip("$ok", "on track", Modifier.weight(1f), Bento.Lime)
                    HeroChip("${r.attention.size}", "need a look", Modifier.weight(1f), if (r.attention.isEmpty()) Bento.Bone else Bento.Coral)
                    HeroChip(Fmt.compact(r.unbudgeted), "no budget", Modifier.weight(1f), Bento.Bone)
                }
            }
        }
    }
}

@Composable
private fun HeroChip(value: String, label: String, modifier: Modifier, color: Color) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(Bento.Bone.copy(alpha = 0.07f)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = color, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = LocalGlass.current.heroMuted, maxLines = 1)
    }
}

@Composable
private fun BudgetCard(l: BudgetLine, onEdit: () -> Unit, modifier: Modifier) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    BentoTile(modifier.fillMaxWidth(), onClick = onEdit, onClickLabel = "Change budget", padding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BlobIcon(l.group.budgetIcon, l.group.budgetTint, size = 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(l.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${Fmt.money(l.spent)} of ${Fmt.money(l.limit)}", style = MaterialTheme.typography.bodySmall, color = muted)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(Fmt.pct(l.fraction), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, color = if (l.level == BudgetLevel.ON_TRACK) Color.Unspecified else l.level.color)
                SmallChip(l.level.chip, l.level.color.copy(alpha = 0.22f), MaterialTheme.colorScheme.onSurface)
            }
        }
        Spacer(Modifier.height(12.dp))
        BudgetBar(l, MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(10.dp))
        Text(BudgetText.body(l), style = MaterialTheme.typography.bodySmall, color = muted)
        if (l.lastMonth > 0) {
            Spacer(Modifier.height(4.dp))
            Text("All of last month: ${Fmt.money(l.lastMonth)}", style = MaterialTheme.typography.labelSmall, color = muted)
        }
    }
}

@Composable
private fun SuggestionTile(s: List<BudgetSuggestion>, onSet: (String, Double?) -> Unit, onSetAll: (Map<String, Double>) -> Unit, modifier: Modifier, first: Boolean) {
    BentoTile(modifier.fillMaxWidth(), color = if (first) Pastel.Lavender else MaterialTheme.colorScheme.surfaceContainerLow, contentColor = if (first) Bento.Ink else MaterialTheme.colorScheme.onSurface, padding = 18.dp) {
        val sub = if (first) Bento.Ink.copy(alpha = 0.65f) else MaterialTheme.colorScheme.onSurfaceVariant
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (first) "SUGGESTED FROM YOUR MONTHS" else "MORE YOU COULD BUDGET", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp, modifier = Modifier.weight(1f))
            if (first && s.size > 1) {
                Text(
                    "Set all",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Black,
                    color = Bento.Lime,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Bento.Ink)
                        .clickable { onSetAll(s.associate { it.key to it.amount }) }.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
        s.forEach { g ->
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                BlobIcon(g.group.budgetIcon, if (first) Color.White.copy(alpha = 0.7f) else g.group.budgetTint, size = 38.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(g.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (g.fromPlan) "What you planned in Cash flow" else "Usually ${Fmt.money(g.usual)} a month",
                        style = MaterialTheme.typography.bodySmall,
                        color = sub,
                    )
                }
                Text(
                    "Set ${Fmt.compact(g.amount)}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Black,
                    color = Bento.Ink,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (first) Color.White.copy(alpha = 0.75f) else Bento.Lime)
                        .clickable { onSet(g.key, g.amount) }.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun BudgetDialog(
    title: String,
    current: Double?,
    hint: String?,
    onSave: (Double) -> Unit,
    onRemove: (() -> Unit)?,
    onDismiss: () -> Unit,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    var text by remember(current) { mutableStateOf(current?.let { Fmt.plain(it) }.orEmpty()) }
    val amount = Fmt.parse(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                extra()
                OutlinedTextField(
                    value = text,
                    onValueChange = { v -> text = v.filter { it.isDigit() || it == ',' || it == '.' } },
                    label = { Text("Monthly budget") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (hint != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = amount != null && amount > 0, onClick = { amount?.let { onSave(Budgets.clean(it)) } }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (onRemove != null && current != null) TextButton(onClick = onRemove) { Text("Remove", color = Bento.CoralDeep) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun AddBudgetDialog(r: BudgetReport, onSave: (String, Double) -> Unit, onDismiss: () -> Unit) {
    val taken = r.lines.map { it.key }.toSet()
    val options = (listOf<SpendGroup?>(null) + Budgets.budgetable).filter { Budgets.keyOf(it) !in taken }
    if (options.isEmpty()) {
        onDismiss()
        return
    }
    var picked by remember { mutableStateOf(options.first()) }
    val suggestion = r.suggestions.firstOrNull { it.key == Budgets.keyOf(picked) }
    BudgetDialog(
        title = "Add a budget",
        current = suggestion?.amount,
        hint = suggestion?.let { if (it.fromPlan) "From what you planned in Cash flow" else "You usually spend ${Fmt.money(it.usual)} a month on this" },
        onSave = { onSave(Budgets.keyOf(picked), it) },
        onRemove = null,
        onDismiss = onDismiss,
    ) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { g ->
                val on = g == picked
                Text(
                    g?.label ?: "All spending",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (on) Bento.Ink else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(if (on) Bento.Lime else MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clickable { picked = g }.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}

// ---------------- Tiles elsewhere ----------------

/** On the Spending screen: the budgets at a glance, or an offer to set them up. */
@Composable
fun BudgetSummaryTile(r: BudgetReport, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    if (r.isEmpty) {
        if (r.suggestions.isEmpty()) return
        BentoTile(modifier.fillMaxWidth(), color = Bento.Lime, contentColor = Bento.Ink, onClick = onOpen, onClickLabel = "Set budgets", padding = 18.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Lucide.Target, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("SET BUDGETS IN ONE TAP", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp, modifier = Modifier.weight(1f))
                Icon(Lucide.ArrowUpRight, contentDescription = null)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                r.suggestions.take(3).joinToString(" · ") { "${it.label} ${Fmt.compact(it.amount)}" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Black,
            )
            Text("Worked out from your own months, with an alert before you go over.", style = MaterialTheme.typography.bodySmall, color = Bento.Ink.copy(alpha = 0.7f))
        }
        return
    }
    BentoTile(modifier.fillMaxWidth(), onClick = onOpen, onClickLabel = "Open budgets", padding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Budgets", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            Text("Manage", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(Lucide.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        r.lines.take(4).forEach { l ->
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(l.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (l.left >= 0) "${Fmt.compact(l.left)} left" else "${Fmt.compact(-l.left)} over",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Black,
                    color = if (l.level == BudgetLevel.ON_TRACK) Color.Unspecified else l.level.color,
                )
            }
            Spacer(Modifier.height(6.dp))
            BudgetBar(l, MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface, height = 10.dp)
        }
    }
}

/** On Home, only when a budget needs a look: the worst one, said plainly. */
@Composable
fun BudgetAlertTile(r: BudgetReport, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val l = r.attention.firstOrNull() ?: return
    val fill = when (l.level) {
        BudgetLevel.OVER -> Bento.Coral
        else -> Bento.Amber
    }
    BentoTile(modifier.fillMaxWidth(), color = fill, contentColor = Bento.Ink, onClick = onOpen, onClickLabel = "Open budgets", padding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BlobIcon(l.group.budgetIcon, Color.White.copy(alpha = 0.45f), size = 40.dp)
            Spacer(Modifier.width(10.dp))
            Text("BUDGET", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black, letterSpacing = 1.4.sp, modifier = Modifier.weight(1f))
            if (r.attention.size > 1) SmallChip("+${r.attention.size - 1} more", Bento.Ink.copy(alpha = 0.12f), Bento.Ink)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(32.dp).clip(CircleShape).background(Bento.Ink), contentAlignment = Alignment.Center) {
                Icon(Lucide.ArrowUpRight, contentDescription = null, tint = Bento.Lime, modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(BudgetText.title(l), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(4.dp))
        Text(BudgetText.body(l), style = MaterialTheme.typography.bodyMedium, color = Bento.Ink.copy(alpha = 0.72f))
        Spacer(Modifier.height(12.dp))
        BudgetBar(l, Bento.Ink.copy(alpha = 0.12f), Bento.Bone, height = 12.dp, fill = Bento.Ink)
    }
}
