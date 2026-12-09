@file:OptIn(ExperimentalLayoutApi::class)

package com.loanly.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.loanly.app.domain.Impact
import com.loanly.app.domain.Nudge
import com.loanly.app.domain.NudgeAction
import com.loanly.app.domain.Tone
import com.loanly.app.ui.theme.Bento
import com.loanly.app.ui.theme.HeroNumber
import com.loanly.app.ui.theme.LocalGlass
import com.loanly.app.ui.theme.Pastel
import com.loanly.app.util.Fmt
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

val Tone.fill: Color
    get() = when (this) {
        Tone.ALERT -> Bento.Coral
        Tone.HEADS_UP -> Pastel.Butter
        Tone.WIN -> Bento.Lime
        Tone.TIP -> Pastel.Lavender
    }

val Tone.icon: ImageVector
    @Composable get() = when (this) {
        Tone.ALERT -> Lucide.CircleAlert
        Tone.HEADS_UP -> Lucide.Bell
        Tone.WIN -> Lucide.TrendingUp
        Tone.TIP -> Lucide.Lightbulb
    }

/** Lets a child of a padded list run edge to edge, e.g. a horizontal rail. */
fun Modifier.bleed(horizontal: Dp): Modifier = layout { measurable, constraints ->
    val extra = horizontal.roundToPx() * 2
    val placeable = measurable.measure(constraints.copy(minWidth = constraints.minWidth + extra, maxWidth = constraints.maxWidth + extra))
    layout(placeable.width - extra, placeable.height) { placeable.place(-extra / 2, 0) }
}

/** A lime dot with a ring that keeps pulsing out of it: "this part is live". */
@Composable
fun PulseDot(color: Color = Bento.Lime, size: Dp = 10.dp) {
    val t by rememberInfiniteTransition(label = "pulse").animateFloat(0f, 1f, infiniteRepeatable(tween(1600)), label = "t")
    Box(Modifier.size(size * 2.2f), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(size)
                .graphicsLayer { scaleX = 1f + t * 1.2f; scaleY = 1f + t * 1.2f; alpha = 1f - t }
                .clip(CircleShape)
                .background(color),
        )
        Box(Modifier.size(size).clip(CircleShape).background(color))
    }
}

/**
 * A row of context cards that scrolls sideways under a live header. Each card is one specific
 * observation with its figure, and a next step when there is one.
 */
@Composable
fun ContextRail(
    nudges: List<Nudge>,
    onAction: (NudgeAction) -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Noticed for you",
) {
    if (nudges.isEmpty()) return
    Column(modifier) {
        Row(Modifier.padding(start = 2.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            PulseDot()
            Spacer(Modifier.width(6.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            Text(
                "${nudges.size}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 4.dp),
            )
        }
        LazyRow(
            Modifier.bleed(16.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            itemsIndexed(nudges, key = { _, n -> n.key }) { i, n ->
                NudgeCard(n, onAction, Modifier.width(272.dp).popIn(i).animateItem())
            }
        }
    }
}

@Composable
fun NudgeCard(n: Nudge, onAction: (NudgeAction) -> Unit, modifier: Modifier = Modifier) {
    val ink = Bento.Ink
    BentoTile(
        modifier.height(190.dp),
        color = n.tone.fill,
        contentColor = ink,
        onClick = n.action?.let { a -> { onAction(a) } },
        onClickLabel = n.actionLabel,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BlobIcon(n.tone.icon, Color.White.copy(alpha = 0.5f), size = 34.dp)
            Spacer(Modifier.weight(1f))
            n.figure?.let {
                Text(it, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, maxLines = 1)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(n.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text(
            n.body,
            style = MaterialTheme.typography.bodySmall,
            color = ink.copy(alpha = 0.72f),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (n.actionLabel != null && n.action != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(n.actionLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.width(4.dp))
                Icon(Lucide.ArrowRight, contentDescription = null, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/**
 * Shows, while the user types, what the change does to their month: free cash, savings rate
 * and health score before and after.
 */
@Composable
fun ImpactCard(impact: Impact?, modifier: Modifier = Modifier, extra: String? = null) {
    val glass = LocalGlass.current
    BentoTile(modifier.fillMaxWidth(), color = glass.heroColor, contentColor = Bento.Bone) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PulseDot()
            Spacer(Modifier.width(6.dp))
            Text("What this changes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
        }
        Spacer(Modifier.height(10.dp))
        if (impact == null) {
            Text(
                "Enter an amount and you'll see its effect on your month here, live.",
                style = MaterialTheme.typography.bodyMedium,
                color = glass.heroMuted,
            )
            return@BentoTile
        }
        ImpactRow("Free cash / month", Fmt.compact(impact.freeCashBefore), impact.freeCashAfter, { Fmt.compact(it) }, impact.freeCashDelta >= 0, impact.freeCashDelta != 0.0)
        ImpactRow("You keep", Fmt.pct(impact.savingsBefore), impact.savingsAfter, { Fmt.pct(it) }, impact.savingsAfter >= impact.savingsBefore, impact.savingsAfter != impact.savingsBefore)
        ImpactRow("Health score", "${impact.healthBefore}", impact.healthAfter.toDouble(), { "${it.toInt()}" }, impact.healthDelta >= 0, impact.healthDelta != 0)
        if (extra != null) {
            Spacer(Modifier.height(4.dp))
            Text(extra, style = MaterialTheme.typography.bodySmall, color = glass.heroMuted)
        }
    }
}

@Composable
private fun ImpactRow(label: String, before: String, after: Double, format: (Double) -> String, good: Boolean, changed: Boolean) {
    val glass = LocalGlass.current
    val accent by animateColorAsState(if (!changed) Bento.Bone else if (good) Bento.Lime else Bento.Coral, label = "accent")
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = glass.heroMuted, modifier = Modifier.weight(1f))
        if (changed) {
            Text(before, style = MaterialTheme.typography.bodyMedium, color = glass.heroMuted)
            Icon(
                if (good) Lucide.ArrowUpRight else Lucide.ArrowDownRight,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.padding(horizontal = 6.dp).size(16.dp),
            )
        }
        CountUpText(after, format, MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black), color = accent)
    }
}

data class DayMark(val date: LocalDate, val color: Color, val label: String, val amount: Double)

/**
 * This month as a strip of days. Payday is lime, each EMI or bill is a dot under its day,
 * and tapping a day lists what happens on it.
 */
@Composable
fun MonthStrip(today: LocalDate, marks: List<DayMark>, payday: LocalDate?, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    val month = today.withDayOfMonth(1)
    val days = (1..today.lengthOfMonth()).map { month.withDayOfMonth(it) }
    val byDay = marks.filter { it.date.month == today.month && it.date.year == today.year }.groupBy { it.date.dayOfMonth }
    val firstUpcoming = byDay.keys.filter { it >= today.dayOfMonth }.minOrNull() ?: today.dayOfMonth
    var selected by remember(today) { mutableIntStateOf(firstUpcoming) }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (today.dayOfMonth - 3).coerceAtLeast(0))
    AppCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                today.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.weight(1f),
            )
            val left = byDay.filterKeys { it >= today.dayOfMonth }.values.flatten().sumOf { it.amount }
            Text("${Fmt.compact(left)} still to go", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyRow(state = state, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.bleed(16.dp), contentPadding = PaddingValues(horizontal = 16.dp)) {
            itemsIndexed(days) { _, d ->
                val n = d.dayOfMonth
                val isToday = d == today
                val isPay = payday != null && d == payday
                val isSel = n == selected
                val past = d.isBefore(today)
                val scale by animateFloatAsState(if (isSel) 1.08f else 1f, spring(dampingRatio = 0.5f), label = "s")
                val bg = when {
                    isPay -> Bento.Lime
                    isToday -> MaterialTheme.colorScheme.onSurface
                    isSel -> MaterialTheme.colorScheme.surfaceContainerHigh
                    else -> Color.Transparent
                }
                val fg = when {
                    isPay -> Bento.Ink
                    isToday -> MaterialTheme.colorScheme.surface
                    past -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    else -> MaterialTheme.colorScheme.onSurface
                }
                Column(
                    Modifier
                        .width(42.dp)
                        .graphicsLayer { scaleX = scale; scaleY = scale }
                        .clip(RoundedCornerShape(16.dp))
                        .then(if (isSel && !isToday && !isPay) Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp)) else Modifier)
                        .background(bg)
                        .clickable(role = Role.Button) {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            selected = n
                        }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(d.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.ENGLISH), style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.7f))
                    Text("$n", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = fg)
                    Row(Modifier.height(8.dp).padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        byDay[n].orEmpty().take(3).forEach { m ->
                            Box(Modifier.size(6.dp).clip(CircleShape).background(if (isToday) MaterialTheme.colorScheme.surface else m.color))
                        }
                    }
                }
            }
        }
        val sel = month.withDayOfMonth(selected.coerceIn(1, today.lengthOfMonth()))
        val items = byDay[selected].orEmpty()
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                when {
                    payday == sel && items.isEmpty() -> "${Fmt.dayMonth(sel)} · Payday"
                    items.isEmpty() -> "${Fmt.dayMonth(sel)} · Nothing due"
                    else -> "${Fmt.dayMonth(sel)}${if (payday == sel) " · Payday" else ""} · ${Fmt.money(items.sumOf { it.amount })}"
                },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            items.forEach { m ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(m.color))
                    Spacer(Modifier.width(8.dp))
                    Text(m.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(Fmt.money(m.amount), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/**
 * The amount, typed straight into a big coloured tile in hero type, with its
 * short form underneath ("₹1.2L a month").
 */
@Composable
fun AmountHero(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    color: Color,
    modifier: Modifier = Modifier,
    suffix: String = "a month",
    error: String? = null,
    autoFocus: Boolean = false,
    decoration: @Composable BoxScope.() -> Unit = {},
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(autoFocus) { if (autoFocus) runCatching { focus.requestFocus() } }
    BentoTile(modifier.fillMaxWidth(), color = color, contentColor = Bento.Ink, padding = 0.dp) {
        Box(Modifier.fillMaxWidth()) {
            decoration()
            Column(Modifier.padding(20.dp)) {
                Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Fmt.symbol, style = HeroNumber, color = Bento.Ink.copy(alpha = 0.55f))
                    Spacer(Modifier.width(4.dp))
                    BasicTextField(
                        value = value,
                        onValueChange = { text ->
                            val cleaned = text.filter { it.isDigit() || it == '.' }
                            if (cleaned.count { it == '.' } <= 1 && cleaned.length <= 11) onValueChange(cleaned)
                        },
                        textStyle = HeroNumber.copy(color = Bento.Ink),
                        singleLine = true,
                        cursorBrush = SolidColor(Bento.Ink),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f).focusRequester(focus),
                        decorationBox = { inner ->
                            Box {
                                if (value.isEmpty()) Text("0", style = HeroNumber, color = Bento.Ink.copy(alpha = 0.25f))
                                inner()
                            }
                        },
                    )
                }
                val amount = Fmt.parse(value)
                Text(
                    error ?: if (amount != null && amount > 0) "${Fmt.money(amount)} $suffix" else "Tap to type",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (error != null) FontWeight.Bold else FontWeight.Medium,
                    color = if (error != null) Color(0xFF9A1B00) else Bento.Ink.copy(alpha = 0.65f),
                )
            }
        }
    }
}

/** Day of month as a row of round buttons; the chosen day is ink and springs up. */
@Composable
fun DayStrip(day: Int, onDay: (Int) -> Unit, modifier: Modifier = Modifier, highlight: Set<Int> = emptySet()) {
    val haptics = LocalHapticFeedback.current
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (day - 3).coerceAtLeast(0))
    LazyRow(
        modifier.bleed(16.dp),
        state = state,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        itemsIndexed((1..31).toList()) { _, d ->
            val on = d == day
            val scale by animateFloatAsState(if (on) 1.12f else 1f, spring(dampingRatio = 0.45f), label = "s")
            val bg by animateColorAsState(
                when {
                    on -> MaterialTheme.colorScheme.primary
                    d in highlight -> MaterialTheme.colorScheme.surfaceContainerHighest
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                },
                label = "bg",
            )
            Box(
                Modifier
                    .size(44.dp)
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .clip(CircleShape)
                    .background(bg)
                    .clickable(role = Role.RadioButton) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onDay(d)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "$d",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/** A choice shown as an icon blob and a label; the chosen one fills with its colour. */
@Composable
fun BlobChoice(label: String, icon: ImageVector, tint: Color, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val bg by animateColorAsState(if (selected) tint else MaterialTheme.colorScheme.surfaceContainerLow, label = "bg")
    val fg = if (selected) Bento.Ink else MaterialTheme.colorScheme.onSurface
    Row(
        modifier
            .springPress(interaction, 0.92f)
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .clickable(interaction, indication = null, role = Role.RadioButton) {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onClick()
            }
            .padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BlobIcon(icon, if (selected) Color.White.copy(alpha = 0.55f) else tint, size = 34.dp)
        Spacer(Modifier.width(8.dp))
        CompositionLocalProvider(LocalContentColor provides fg) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

/** Small "did you mean" suggestion chips under a text field. */
@Composable
fun SuggestionChips(options: List<String>, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    if (options.isEmpty()) return
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { o ->
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable { onPick(o) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Lucide.Sparkles, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(5.dp))
                Text(o, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** A big pill button in ink with lime text, the app's primary action. */
@Composable
fun InkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true) {
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val dark = LocalGlass.current.isDark
    Row(
        modifier
            .fillMaxWidth()
            .height(60.dp)
            .springPress(interaction, 0.95f)
            .clip(RoundedCornerShape(30.dp))
            .background(if (dark) Bento.Lime else Bento.Ink)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button) {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                onClick()
            },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fg = if (dark) Bento.Ink else Bento.Lime
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = fg, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
    }
}

/** A field label in the forms' style. */
@Composable
fun FieldLabel(text: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(modifier.fillMaxWidth().padding(top = 6.dp, start = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
