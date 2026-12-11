package com.loanly.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Springy, slightly bouncy motion used across the app. */
val BouncySpring = spring<Float>(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)

/**
 * Entrance animations (numbers counting up, bars growing, tiles popping in) play when the app
 * opens. Once [played], a screen shown again appears finished: replaying them on every tab change
 * or back press makes the app feel slow. Values that change later still glide.
 */
object Intro {
    @Volatile var played = false
}

/** Where an entrance animation starts: from nothing on the app's first screen, at [end] after. */
fun introFrom(end: Float): Float = if (Intro.played) end else 0f

/** Shrinks a little while pressed and springs back: makes every tap feel physical. */
fun Modifier.springPress(interaction: MutableInteractionSource, pressedScale: Float = 0.95f): Modifier = composed {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) pressedScale else 1f, BouncySpring, label = "press")
    graphicsLayer { scaleX = scale; scaleY = scale }
}

/**
 * Pops in once when first shown: fades in, rises and overshoots slightly. [order] staggers
 * siblings so a screen assembles itself tile by tile.
 */
fun Modifier.popIn(order: Int = 0): Modifier = composed {
    val progress = remember { Animatable(introFrom(1f)) }
    LaunchedEffect(Unit) {
        if (progress.value >= 1f) return@LaunchedEffect
        delay(order * 55L)
        progress.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessLow))
    }
    graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        val s = 0.88f + 0.12f * p
        scaleX = s
        scaleY = s
        translationY = (1f - p) * 28.dp.toPx()
    }
}

/** A bento tile: an opaque, generously rounded block. Clickable tiles spring when pressed. */
@Composable
fun BentoTile(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    var m = modifier.springPress(interaction, 0.97f).clip(RoundedCornerShape(28.dp)).background(color)
    if (onClick != null) {
        m = m.clickable(interaction, indication = null, onClickLabel = onClickLabel, role = Role.Button) {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            onClick()
        }
    }
    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Column(m.padding(padding), content = content)
    }
}

/** Counts up from zero to [target] when first shown and glides between later values. */
@Composable
fun CountUpText(
    target: Double,
    format: (Double) -> String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
) {
    val anim = remember { Animatable(introFrom(target.toFloat())) }
    LaunchedEffect(target) { anim.animateTo(target.toFloat(), tween(1100, easing = { 1f - (1f - it) * (1f - it) * (1f - it) })) }
    Text(
        format(anim.value.toDouble()),
        style = style,
        color = color,
        maxLines = 1,
        modifier = modifier.semantics { contentDescription = format(target) },
    )
}

data class Bar(val label: String, val value: Double, val color: Color)

/** Vertical bars that grow from the baseline one after another, with a spring. */
@Composable
fun AnimatedBars(bars: List<Bar>, modifier: Modifier = Modifier, barWidth: Dp = 12.dp, labelColor: Color = Color.Unspecified) {
    val max = bars.maxOfOrNull { it.value }?.takeIf { it > 0 } ?: 1.0
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        bars.forEachIndexed { i, b ->
            val grow = remember { Animatable(introFrom(1f)) }
            LaunchedEffect(b.value) {
                if (grow.value >= 1f) return@LaunchedEffect
                delay(150L + i * 60L)
                grow.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessLow))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom, modifier = Modifier.fillMaxHeight()) {
                Box(
                    Modifier
                        .weight(1f, fill = false)
                        .fillMaxHeight((b.value / max).toFloat().coerceIn(0.06f, 1f))
                        .width(barWidth)
                        .graphicsLayer { scaleY = grow.value; transformOrigin = TransformOrigin(0.5f, 1f) }
                        .clip(RoundedCornerShape(barWidth / 2))
                        .background(b.color),
                )
                Spacer(Modifier.height(4.dp))
                Text(b.label, style = MaterialTheme.typography.labelSmall, color = labelColor, maxLines = 1)
            }
        }
    }
}

/** A slowly turning scalloped "cookie" shape, drawn behind a tile's content. */
@Composable
fun SpinningCookie(color: Color, modifier: Modifier = Modifier, lobes: Int = 12, periodMs: Int = 18000) {
    val turn by rememberInfiniteTransition(label = "cookie").animateFloat(
        0f, 360f, infiniteRepeatable(tween(periodMs, easing = LinearEasing)), label = "turn",
    )
    Canvas(modifier.graphicsLayer { rotationZ = turn }) {
        val r = size.minDimension / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        val path = Path()
        val steps = 240
        for (i in 0..steps) {
            val t = (i.toFloat() / steps) * 2f * PI.toFloat()
            val rr = r * (0.9f + 0.1f * cos(lobes * t))
            val p = Offset(c.x + rr * cos(t), c.y + rr * sin(t))
            if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        path.close()
        drawPath(path, color)
    }
}

/** A blob that breathes between a circle and a squircle. */
@Composable
fun BreathingBlob(color: Color, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit = {}) {
    val t by rememberInfiniteTransition(label = "blob").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1500), RepeatMode.Reverse), label = "t",
    )
    Box(modifier.clip(RoundedCornerShape(percent = (50 - 14 * t).toInt())).background(color), contentAlignment = Alignment.Center, content = content)
}

/** A round button that morphs into a rounded square and fills when ticked. */
@Composable
fun TickButton(
    checked: Boolean,
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    checkedColor: Color = MaterialTheme.colorScheme.primary,
    checkedTint: Color = MaterialTheme.colorScheme.onPrimary,
    idleColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    idleTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val interaction = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    val corner by animateDpAsState(if (checked) 14.dp else 22.dp, spring(dampingRatio = 0.5f), label = "corner")
    val bg by animateColorAsState(if (checked) checkedColor else idleColor, label = "bg")
    val tint by animateColorAsState(if (checked) checkedTint else idleTint, label = "tint")
    Box(
        modifier
            .size(44.dp)
            .springPress(interaction, 0.85f)
            .clip(RoundedCornerShape(corner))
            .background(bg)
            .clickable(interaction, indication = null, role = Role.Checkbox) {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                onClick()
            }
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Lucide.Check, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
    }
}

data class NavTab(val label: String, val icon: ImageVector)

/**
 * Floating ink pill. The selected tab stretches open to show its label on a lime pill; the
 * others shrink to icons. Width and colour move on a spring.
 */
@Composable
fun KineticNavBar(tabs: List<NavTab>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    Row(
        modifier
            .height(64.dp)
            .shadow(18.dp, RoundedCornerShape(32.dp), ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = 0.3f))
            .clip(RoundedCornerShape(32.dp))
            .background(if (com.loanly.app.ui.theme.LocalGlass.current.isDark) Color(0xFF2A2B24) else Color(0xFF12130F))
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tabs.forEachIndexed { i, tab ->
            val on = i == selected
            val weight by animateFloatAsState(if (on) 2.4f else 1f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow), label = "w")
            val bg by animateColorAsState(if (on) Color(0xFFC6F432) else Color.Transparent, label = "bg")
            val fg by animateColorAsState(if (on) Color(0xFF12130F) else Color(0xFFA9AA9F), label = "fg")
            val interaction = remember { MutableInteractionSource() }
            Row(
                Modifier
                    .weight(weight)
                    .fillMaxHeight()
                    .springPress(interaction, 0.9f)
                    .clip(RoundedCornerShape(26.dp))
                    .background(bg)
                    .clickable(interaction, indication = null, role = Role.Tab, onClickLabel = tab.label) {
                        if (!on) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onSelect(i)
                    }
                    .semantics { contentDescription = tab.label },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(tab.icon, contentDescription = null, tint = fg, modifier = Modifier.size(22.dp))
                AnimatedVisibility(on, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
                    Text(
                        tab.label,
                        color = fg,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
    }
}
