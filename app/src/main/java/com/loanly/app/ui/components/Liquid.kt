package com.loanly.app.ui.components

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.loanly.app.ui.theme.Bento
import com.loanly.app.ui.theme.LocalGlass
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * The liquid kit. Shapes drawn inside a [goo] layer are blurred and then cut at an alpha
 * threshold, so blobs that come close melt into one another with a soft neck, the way drops
 * of liquid do. Android 12+ does this on the GPU; older phones get a stretchy fallback.
 */

object Goo {
    val supported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
}

@RequiresApi(Build.VERSION_CODES.S)
private fun gooEffect(radiusPx: Float): androidx.compose.ui.graphics.RenderEffect {
    val blur = android.graphics.RenderEffect.createBlurEffect(radiusPx, radiusPx, android.graphics.Shader.TileMode.DECAL)
    // Keep colour, sharpen alpha: everything above ~42% opacity becomes solid, the rest vanishes.
    val threshold = android.graphics.ColorMatrix(
        floatArrayOf(
            1f, 0f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f, 0f,
            0f, 0f, 1f, 0f, 0f,
            0f, 0f, 0f, 24f, -10f * 255f,
        ),
    )
    return android.graphics.RenderEffect
        .createColorFilterEffect(android.graphics.ColorMatrixColorFilter(threshold), blur)
        .asComposeRenderEffect()
}

/** Melts overlapping same-coloured shapes drawn in this layer into liquid blobs. */
fun Modifier.goo(radius: Dp = 9.dp): Modifier =
    if (!Goo.supported) this else graphicsLayer {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) renderEffect = gooEffect(radius.toPx())
    }

/**
 * Three bodies that chase the same target on springs of falling stiffness: a head, a tail and
 * a drop. Drawn in a [goo] layer they stretch, split and re-merge like a blob of liquid.
 */
@Stable
class GooTrail {
    val head = Animatable(0f)
    val tail = Animatable(0f)
    val drop = Animatable(0f)
    private var placed = false

    suspend fun moveTo(x: Float) = coroutineScope {
        if (!placed) {
            head.snapTo(x); tail.snapTo(x); drop.snapTo(x)
            placed = true
            return@coroutineScope
        }
        launch { head.animateTo(x, spring(dampingRatio = 0.62f, stiffness = 420f)) }
        launch { tail.animateTo(x, spring(dampingRatio = 0.72f, stiffness = 150f)) }
        launch { drop.animateTo(x, spring(dampingRatio = 0.85f, stiffness = 60f)) }
    }
}

/** Draws a [GooTrail] as a pill of [width] × [height] centred vertically in the canvas. */
fun DrawScope.drawGooTrail(trail: GooTrail, width: Float, height: Float, color: Color) {
    val top = (size.height - height) / 2f
    val r = height / 2f
    if (Goo.supported) {
        drawRoundRect(color, Offset(trail.head.value - width / 2f, top), Size(width, height), CornerRadius(r))
        val tw = width * 0.7f
        val th = height * 0.72f
        drawRoundRect(color, Offset(trail.tail.value - tw / 2f, top + (height - th) / 2f), Size(tw, th), CornerRadius(th / 2f))
        drawCircle(color, height * 0.27f, Offset(trail.drop.value, size.height / 2f))
    } else {
        val l = min(trail.head.value, trail.tail.value) - width / 2f
        val rr = max(trail.head.value, trail.tail.value) + width / 2f
        drawRoundRect(color, Offset(l, top), Size(rr - l, height), CornerRadius(r))
    }
}

/**
 * A segmented switch whose selection is a blob of ink (lime in dark mode) that flows between
 * options with the same liquid trail as the tab bar.
 */
@Composable
fun LiquidSegmented(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    icons: List<ImageVector>? = null,
    height: Dp = 52.dp,
) {
    val haptics = LocalHapticFeedback.current
    val n = options.size
    var inner by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val seg = if (inner.width == 0) 0f else inner.width.toFloat() / n
    val trail = remember { GooTrail() }
    LaunchedEffect(selected, inner.width) { if (inner.width > 0) trail.moveTo(seg * selected + seg / 2f) }
    val blob = MaterialTheme.colorScheme.primary
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(5.dp)
            .onSizeChanged { inner = it },
    ) {
        Canvas(Modifier.matchParentSize().goo(8.dp)) {
            if (seg > 0f) drawGooTrail(trail, seg - 2.dp.toPx(), size.height - 3.dp.toPx(), blob)
        }
        Row(Modifier.matchParentSize()) {
            options.forEachIndexed { i, label ->
                val on = i == selected
                val fg by animateColorAsState(
                    if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    label = "fg",
                )
                val interaction = remember { MutableInteractionSource() }
                Row(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .springPress(interaction, 0.92f)
                        .clickable(interaction, indication = null, role = Role.Tab) {
                            if (!on) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            onSelect(i)
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    icons?.getOrNull(i)?.let {
                        Icon(it, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(label, color = fg, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                }
            }
        }
    }
}

data class GooAction(val label: String, val icon: ImageVector, val onClick: () -> Unit)

/**
 * The add button: a glowing lime square. With one action it runs it; with several, tapping
 * it slides the options up above it.
 */
@Composable
fun GooAddButton(actions: List<GooAction>, modifier: Modifier = Modifier, contentDescription: String = "Add") {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    var open by remember { mutableStateOf(false) }
    val multi = actions.size > 1
    BackHandler(open) { open = false }

    val spacing = 66.dp
    val canvasW = 84.dp
    val mainR = 30.dp
    val boxH = canvasW + spacing * (if (multi) actions.size else 0)
    val progress = remember(actions.size) { List(actions.size) { Animatable(0f) } }
    LaunchedEffect(open) {
        progress.forEachIndexed { i, p ->
            launch {
                delay(if (open) i * 45L else (progress.size - 1 - i) * 30L)
                p.animateTo(if (open) 1f else 0f, spring(dampingRatio = if (open) 0.55f else 0.8f, stiffness = 260f))
            }
        }
    }
    val turn by animateFloatAsState(if (open) 45f else 0f, spring(dampingRatio = 0.5f, stiffness = 300f), label = "turn")
    val press = remember { MutableInteractionSource() }

    Box(modifier.width(canvasW + 150.dp).height(boxH)) {
        Canvas(
            Modifier
                .align(Alignment.BottomEnd)
                .width(canvasW)
                .fillMaxHeight(),
        ) {
            val cx = size.width / 2f
            val cy = size.height - size.width / 2f
            val r = mainR.toPx()
            // A soft lime glow, then a rounded square with a light top edge.
            drawRoundRect(Bento.Lime.copy(alpha = 0.18f), Offset(cx - r - 6.dp.toPx(), cy - r - 4.dp.toPx()), Size(2 * r + 12.dp.toPx(), 2 * r + 12.dp.toPx()), CornerRadius(26.dp.toPx()))
            drawRoundRect(
                Brush.verticalGradient(listOf(Color(0xFFD9FF5A), Bento.Lime), startY = cy - r, endY = cy + r),
                Offset(cx - r, cy - r), Size(2 * r, 2 * r), CornerRadius(20.dp.toPx()),
            )
            if (multi) {
                progress.forEachIndexed { i, p ->
                    val v = p.value.coerceIn(0f, 1f)
                    if (v > 0.01f) {
                        val y = cy - (i + 1) * spacing.toPx() * p.value
                        drawCircle(Bento.Lime.copy(alpha = v), 25.dp.toPx(), Offset(cx, y))
                    }
                }
            }
        }
        // Options: icon on the droplet, label to its left.
        if (multi) {
            actions.forEachIndexed { i, action ->
                val p = progress[i]
                val yPx = { with(density) { -(i + 1) * spacing.toPx() * p.value } }
                val visible = p.value > 0.05f
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .offset { IntOffset(-((canvasW - 50.dp) / 2).roundToPx(), (yPx() - ((canvasW - 50.dp) / 2).toPx()).roundToInt()) }
                        .size(50.dp)
                        .graphicsLayer { alpha = p.value.coerceIn(0f, 1f) }
                        .clip(RoundedCornerShape(25.dp))
                        .then(
                            if (visible) Modifier.clickable(role = Role.Button, onClickLabel = action.label) {
                                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                open = false
                                action.onClick()
                            } else Modifier,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(action.icon, contentDescription = action.label, tint = Bento.Ink, modifier = Modifier.size(22.dp))
                }
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .offset { IntOffset(-(canvasW + 4.dp).roundToPx(), (yPx() - ((canvasW - 34.dp) / 2).toPx()).roundToInt()) }
                        .graphicsLayer {
                            alpha = ((p.value - 0.4f) / 0.6f).coerceIn(0f, 1f)
                            translationX = (1f - p.value.coerceIn(0f, 1f)) * 24.dp.toPx()
                        }
                        .height(34.dp)
                        .clip(RoundedCornerShape(17.dp))
                        .background(Bento.Ink)
                        .then(if (visible) Modifier.clickable { open = false; action.onClick() } else Modifier)
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(action.label, color = Bento.Bone, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                }
            }
        }
        // The main drop's hit area and icon.
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(end = (canvasW - mainR * 2) / 2, bottom = (canvasW - mainR * 2) / 2)
                .size(mainR * 2)
                .springPress(press, 0.86f)
                .clip(RoundedCornerShape(20.dp))
                .clickable(press, indication = null, role = Role.Button, onClickLabel = if (multi) (if (open) "Close" else "Show add options") else actions.firstOrNull()?.label) {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    if (multi) open = !open else actions.firstOrNull()?.onClick?.invoke()
                }
                .semantics { this.contentDescription = contentDescription },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Lucide.Plus, contentDescription = null, tint = Bento.Ink, modifier = Modifier.size(28.dp).graphicsLayer { rotationZ = turn })
        }
    }
}

/** How far a wave's amplitude should go: none when the level is empty or full. */
private fun waveScale(f: Float) = min(1f, min(f, 1f - f) * 8f).coerceAtLeast(0f)

/** Animates a level from 0 the first time, then glides between values. */
@Composable
private fun rememberLevel(target: Float, animateIn: Boolean): Animatable<Float, *> {
    val level = remember { Animatable(if (animateIn) 0f else target) }
    LaunchedEffect(target) {
        if (animateIn) level.animateTo(target, spring(dampingRatio = 0.65f, stiffness = 90f)) else level.snapTo(target)
    }
    return level
}

@Composable
private fun rememberWavePhase(periodMs: Int = 2200): State<Float> =
    rememberInfiniteTransition(label = "wave").animateFloat(
        0f, (2 * PI).toFloat(), infiniteRepeatable(tween(periodMs, easing = LinearEasing)), label = "phase",
    )

/** A thick progress bar whose leading edge is a moving wave, like liquid sloshing in a tube. */
@Composable
fun LiquidBar(
    fraction: Float,
    color: Color,
    modifier: Modifier = Modifier,
    track: Color = color.copy(alpha = 0.18f),
    height: Dp = 14.dp,
    animateIn: Boolean = true,
) {
    val level = rememberLevel(fraction.coerceIn(0f, 1f), animateIn)
    val phase by rememberWavePhase(1800)
    Canvas(modifier.fillMaxWidth().height(height)) {
        val r = size.height / 2f
        val clip = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r))) }
        clipPath(clip) {
            drawRect(track)
            val f = level.value.coerceIn(0f, 1f)
            if (f <= 0.001f) return@clipPath
            val x0 = f * size.width
            val amp = 3.5.dp.toPx() * waveScale(f)
            val path = Path()
            path.moveTo(0f, 0f)
            val steps = 14
            for (i in 0..steps) {
                val y = size.height * i / steps
                path.lineTo(x0 + amp * sin(phase + i.toFloat() / steps * 2f * PI.toFloat()), y)
            }
            path.lineTo(0f, size.height)
            path.close()
            drawPath(path, color)
        }
    }
}

/** A round flask filled to [fraction] with two layers of moving liquid. */
@Composable
fun LiquidOrb(
    fraction: Float,
    color: Color,
    modifier: Modifier = Modifier,
    track: Color = color.copy(alpha = 0.16f),
    content: @Composable BoxScope.() -> Unit = {},
) {
    val level = rememberLevel(fraction.coerceIn(0f, 1f), animateIn = true)
    val phase by rememberWavePhase(2600)
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val d = size.minDimension
            val clip = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset((size.width - d) / 2f, (size.height - d) / 2f), Size(d, d))) }
            clipPath(clip) {
                drawRect(track)
                val f = level.value.coerceIn(0f, 1f)
                if (f <= 0.001f) return@clipPath
                val amp = 5.dp.toPx() * waveScale(f)
                fun wave(shift: Float, c: Color, lift: Float) {
                    val base = size.height * (1f - f) - lift
                    val p = Path()
                    p.moveTo(0f, size.height)
                    val steps = 24
                    for (i in 0..steps) {
                        val x = size.width * i / steps
                        p.lineTo(x, base + amp * sin(phase + shift + i.toFloat() / steps * 2.4f * PI.toFloat()))
                    }
                    p.lineTo(size.width, size.height)
                    p.close()
                    drawPath(p, c)
                }
                wave(PI.toFloat(), color.copy(alpha = 0.45f), 3.dp.toPx())
                wave(0f, color, 0f)
            }
        }
        content()
    }
}

/** An organic blob that slowly changes shape. Used as soft decoration behind heroes and avatars. */
@Composable
fun MorphBlob(color: Color, modifier: Modifier = Modifier, wobble: Float = 0.1f, periodMs: Int = 7000, seed: Int = 0) {
    val t by rememberInfiniteTransition(label = "morph").animateFloat(
        0f, (2 * PI).toFloat(), infiniteRepeatable(tween(periodMs, easing = LinearEasing)), label = "t",
    )
    Canvas(modifier) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val base = size.minDimension / 2f * (1f - wobble)
        val n = 8
        val pts = List(n) { i ->
            val a = i * 2f * PI.toFloat() / n
            val r = base * (1f + wobble * sin(t + i * 1.7f + seed) + wobble * 0.5f * cos(2f * t + i * 2.3f + seed * 0.7f))
            Offset(c.x + r * cos(a), c.y + r * sin(a))
        }
        val path = Path()
        fun mid(a: Offset, b: Offset) = Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f)
        val start = mid(pts[n - 1], pts[0])
        path.moveTo(start.x, start.y)
        for (i in 0 until n) {
            val p = pts[i]
            val m = mid(p, pts[(i + 1) % n])
            path.quadraticTo(p.x, p.y, m.x, m.y)
        }
        path.close()
        drawPath(path, color)
    }
}

/** A coloured squircle with a bold icon: the app's icon style for categories and actions. */
@Composable
fun BlobIcon(icon: ImageVector, fill: Color, modifier: Modifier = Modifier, size: Dp = 44.dp, tint: Color = Bento.Ink) {
    Box(
        modifier.size(size).clip(RoundedCornerShape(size * 0.34f)).background(fill),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}
