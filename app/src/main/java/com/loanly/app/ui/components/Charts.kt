package com.loanly.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.loanly.app.ui.theme.Bento
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

// A small chart kit with one look: thin neon strokes with a soft glow, gradient fills that fade
// to nothing, and everything drawing itself in when it first appears.

private val Reveal = tween<Float>(1100, easing = FastOutSlowInEasing)

/** 0 → 1 once when [key] changes: how much of a chart has drawn in. */
@Composable
fun rememberReveal(key: Any?): Float {
    val a = remember { Animatable(introFrom(1f)) }
    // Shown finished when it reappears; drawn in again only when what it shows changes.
    val drawn = remember { booleanArrayOf(a.value >= 1f) }
    LaunchedEffect(key) {
        if (drawn[0]) { drawn[0] = false; return@LaunchedEffect }
        a.snapTo(0f)
        a.animateTo(1f, Reveal)
    }
    return a.value
}

/** A stroke with a soft halo: two wide faint passes under the real line. */
fun DrawScope.glowStroke(path: Path, color: Color, width: Float, glow: Float = 1f) {
    if (glow > 0f) {
        drawPath(path, color.copy(alpha = color.alpha * 0.07f * glow), style = Stroke(width * 2.2f, cap = StrokeCap.Butt, join = StrokeJoin.Round))
        drawPath(path, color.copy(alpha = color.alpha * 0.14f * glow), style = Stroke(width * 1.5f, cap = StrokeCap.Butt, join = StrokeJoin.Round))
    }
    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** A glowing dot: halo, ring, core. */
fun DrawScope.glowDot(center: Offset, color: Color, radius: Float, halo: Float = 1f) {
    drawCircle(color.copy(alpha = 0.14f * halo), radius * 3.2f, center)
    drawCircle(color.copy(alpha = 0.3f * halo), radius * 1.9f, center)
    drawCircle(color, radius, center)
}

/** Faint dashed horizontal guides across a chart. */
fun DrawScope.guides(color: Color, rows: Int = 3, top: Float = 0f, bottom: Float = size.height) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 5.dp.toPx()))
    for (i in 0..rows) {
        val y = top + (bottom - top) * i / rows
        drawLine(color, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = dash)
    }
}

/** A smooth line through [points] that never overshoots between them. */
fun smoothPath(points: List<Offset>): Path = Path().apply {
    if (points.isEmpty()) return@apply
    moveTo(points[0].x, points[0].y)
    for (i in 1 until points.size) {
        val a = points[i - 1]
        val b = points[i]
        val mid = (b.x - a.x) / 2f
        cubicTo(a.x + mid, a.y, b.x - mid, b.y, b.x, b.y)
    }
}

/**
 * A neon line with a fading area under it. [target] draws a dashed level (a budget, a pace);
 * the last point pulses.
 */
@Composable
fun AreaChart(
    values: List<Double>,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 120.dp,
    lineWidth: Dp = 2.dp,
    target: Double? = null,
    targetColor: Color = color.copy(alpha = 0.6f),
    gridColor: Color? = null,
    pulse: Boolean = true,
) {
    val reveal = rememberReveal(values)
    val beat by rememberInfiniteTransition(label = "beat").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "beat",
    )
    Canvas(modifier.fillMaxWidth().height(height)) {
        if (values.size < 2) return@Canvas
        val top = 6.dp.toPx()
        val bottom = size.height - 2.dp.toPx()
        val hi = max(values.max(), target ?: 0.0).coerceAtLeast(1e-9)
        fun y(v: Double) = (bottom - (v / hi) * (bottom - top)).toFloat()
        val step = size.width / (values.size - 1)
        val pts = values.mapIndexed { i, v -> Offset(i * step, y(v)) }
        gridColor?.let { guides(it, 3, top, bottom) }
        val line = smoothPath(pts)
        val area = Path().apply {
            addPath(line)
            lineTo(pts.last().x, size.height)
            lineTo(0f, size.height)
            close()
        }
        clipRect(right = size.width * reveal) {
            drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.32f), color.copy(alpha = 0f)), startY = top, endY = size.height))
            glowStroke(line, color, lineWidth.toPx())
        }
        target?.let {
            val ty = y(it)
            drawLine(
                targetColor, Offset(0f, ty), Offset(size.width, ty), 1.4.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
            )
        }
        if (reveal > 0.98f) {
            val last = pts.last()
            if (pulse) drawCircle(color.copy(alpha = (1f - beat) * 0.35f), 4.dp.toPx() + beat * 10.dp.toPx(), last)
            glowDot(last, color, 3.5.dp.toPx())
        }
    }
}

/**
 * An open arc gauge (270° by default) with tick marks round the outside, a glowing fill and an
 * optional [target] notch. [content] sits in the middle.
 */
@Composable
fun RingGauge(
    fraction: Float,
    color: Color,
    modifier: Modifier = Modifier,
    stroke: Dp = 10.dp,
    track: Color = color.copy(alpha = 0.16f),
    sweep: Float = 270f,
    target: Float? = null,
    targetColor: Color = Color.White,
    ticks: Boolean = true,
    tickColor: Color = track,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val reveal = rememberReveal(fraction)
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = stroke.toPx()
            val inset = w / 2f + (if (ticks) 7.dp.toPx() else 1.dp.toPx())
            val d = size.minDimension - inset * 2
            val tl = Offset((size.width - d) / 2f, (size.height - d) / 2f)
            val start = 90f + (360f - sweep) / 2f
            drawArc(track, start, sweep, false, tl, Size(d, d), style = Stroke(w, cap = StrokeCap.Round))
            val f = fraction.coerceIn(0f, 1f) * reveal
            if (f > 0.001f) {
                val arc = Path().apply { addArc(androidx.compose.ui.geometry.Rect(tl, Size(d, d)), start, sweep * f) }
                glowStroke(arc, color, w)
            }
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = d / 2f
            if (ticks) {
                val n = 24
                for (i in 0..n) {
                    val a = Math.toRadians((start + sweep * i / n).toDouble())
                    val r0 = r + w / 2f + 3.dp.toPx()
                    val r1 = r0 + if (i % 6 == 0) 4.dp.toPx() else 2.dp.toPx()
                    drawLine(
                        tickColor,
                        Offset(c.x + cos(a).toFloat() * r0, c.y + sin(a).toFloat() * r0),
                        Offset(c.x + cos(a).toFloat() * r1, c.y + sin(a).toFloat() * r1),
                        1.2.dp.toPx(),
                        StrokeCap.Round,
                    )
                }
            }
            target?.let {
                val a = Math.toRadians((start + sweep * it.coerceIn(0f, 1f)).toDouble())
                val r0 = r - w / 2f - 2.dp.toPx()
                val r1 = r + w / 2f + 2.dp.toPx()
                drawLine(
                    targetColor,
                    Offset(c.x + cos(a).toFloat() * r0, c.y + sin(a).toFloat() * r0),
                    Offset(c.x + cos(a).toFloat() * r1, c.y + sin(a).toFloat() * r1),
                    2.dp.toPx(),
                    StrokeCap.Round,
                )
            }
        }
        content()
    }
}

/** A ring split into slices with small gaps, sweeping round on first show. */
@Composable
fun DonutRing(
    slices: List<Pair<Double, Color>>,
    modifier: Modifier = Modifier,
    stroke: Dp = 12.dp,
    gapDegrees: Float = 4f,
    track: Color = Color.White.copy(alpha = 0.06f),
    content: @Composable BoxScope.() -> Unit = {},
) {
    val reveal = rememberReveal(slices.map { it.first })
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = stroke.toPx()
            val inset = w * 1.4f
            val d = size.minDimension - inset * 2
            val tl = Offset((size.width - d) / 2f, (size.height - d) / 2f)
            val rect = androidx.compose.ui.geometry.Rect(tl, Size(d, d))
            drawArc(track, 0f, 360f, false, tl, Size(d, d), style = Stroke(w))
            val total = slices.sumOf { it.first }.takeIf { it > 0 } ?: return@Canvas
            val shown = slices.filter { it.first > 0 }
            val gap = if (shown.size > 1) gapDegrees else 0f
            var at = -90f
            val budget = 360f * reveal
            for ((v, c) in shown) {
                val full = (v / total * 360f).toFloat()
                val sweep = (full - gap).coerceAtLeast(0.6f)
                val visible = (budget - (at + 90f)).coerceIn(0f, sweep)
                if (visible > 0f) {
                    val arc = Path().apply { addArc(rect, at, visible) }
                    drawPath(arc, c.copy(alpha = 0.16f), style = Stroke(w * 2f))
                    drawPath(arc, c, style = Stroke(w))
                }
                at += full
            }
        }
        content()
    }
}

/**
 * Rounded bars that grow in one after another. [highlight] gets the full colour and a glow,
 * the rest a dimmer shade; [target] draws a dashed level.
 */
@Composable
fun GlowBars(
    values: List<Double>,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 110.dp,
    highlight: Int? = values.lastIndex,
    dim: Color = color.copy(alpha = 0.28f),
    colors: List<Color>? = null,
    target: Double? = null,
    gapFraction: Float = 0.38f,
) {
    val reveal = rememberReveal(values)
    Canvas(modifier.fillMaxWidth().height(height)) {
        if (values.isEmpty()) return@Canvas
        val hi = max(values.max(), target ?: 0.0).coerceAtLeast(1e-9)
        val slot = size.width / values.size
        val bw = (slot * (1f - gapFraction)).coerceAtMost(14.dp.toPx())
        val r = androidx.compose.ui.geometry.CornerRadius(minOf(bw / 2f, 3.dp.toPx()), minOf(bw / 2f, 3.dp.toPx()))
        values.forEachIndexed { i, v ->
            val delay = i.toFloat() / values.size * 0.5f
            val grow = ((reveal - delay) / 0.5f).coerceIn(0f, 1f)
            val h = (v / hi * size.height).toFloat() * grow
            val x = i * slot + (slot - bw) / 2f
            val on = i == highlight
            val c = colors?.getOrNull(i) ?: if (on) color else dim
            drawRoundRect(Color.White.copy(alpha = 0.04f), Offset(x, 0f), Size(bw, size.height), r)
            if (h > 0.5f) {
                if (on) drawRoundRect(c.copy(alpha = 0.22f), Offset(x - 3.dp.toPx(), size.height - h - 3.dp.toPx()), Size(bw + 6.dp.toPx(), h + 3.dp.toPx()), r)
                drawRoundRect(
                    Brush.verticalGradient(listOf(c, c.copy(alpha = if (on) 0.75f else 0.55f)), startY = size.height - h, endY = size.height),
                    Offset(x, size.height - h), Size(bw, h), r,
                )
            }
        }
        target?.let {
            val ty = (size.height - it / hi * size.height).toFloat()
            drawLine(
                Color.White.copy(alpha = 0.5f), Offset(0f, ty), Offset(size.width, ty), 1.2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())),
            )
        }
    }
}

data class LineSeries(val values: List<Double>, val color: Color, val dashed: Boolean = false, val fill: Boolean = false)

/**
 * Several lines on one scale, e.g. a balance falling to zero with and without extra payments.
 * Shorter series simply end early. [markers] are x positions (0..1) drawn as glowing drops.
 */
@Composable
fun MultiLineChart(
    series: List<LineSeries>,
    modifier: Modifier = Modifier,
    height: Dp = 150.dp,
    gridColor: Color = Color.White.copy(alpha = 0.08f),
    markers: List<Pair<Float, Color>> = emptyList(),
) {
    val reveal = rememberReveal(series.map { it.values.size to it.values.firstOrNull() })
    Canvas(modifier.fillMaxWidth().height(height)) {
        val all = series.flatMap { it.values }
        if (all.isEmpty()) return@Canvas
        val top = 8.dp.toPx()
        val bottom = size.height - 4.dp.toPx()
        val hi = all.max().coerceAtLeast(1e-9)
        val span = series.maxOf { it.values.size }.coerceAtLeast(2) - 1
        guides(gridColor, 4, top, bottom)
        clipRect(right = size.width * reveal) {
            series.forEach { s ->
                if (s.values.size < 2) return@forEach
                val pts = s.values.mapIndexed { i, v -> Offset(size.width * i / span, (bottom - v / hi * (bottom - top)).toFloat()) }
                val line = smoothPath(pts)
                if (s.fill) {
                    val area = Path().apply {
                        addPath(line)
                        lineTo(pts.last().x, bottom)
                        lineTo(0f, bottom)
                        close()
                    }
                    drawPath(area, Brush.verticalGradient(listOf(s.color.copy(alpha = 0.28f), s.color.copy(alpha = 0f)), startY = top, endY = bottom))
                }
                if (s.dashed) {
                    drawPath(line, s.color, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx()))))
                } else {
                    glowStroke(line, s.color, 2.2.dp.toPx())
                }
                glowDot(pts.last(), s.color, 3.dp.toPx(), halo = if (s.dashed) 0.4f else 1f)
            }
        }
        if (reveal > 0.98f) markers.forEach { (x, c) ->
            // A thin tick rising from the axis with a small dot: crisp even when two sit close.
            val px = size.width * x.coerceIn(0f, 1f)
            drawLine(c.copy(alpha = 0.45f), Offset(px, bottom), Offset(px, bottom - 14.dp.toPx()), 1.dp.toPx())
            drawCircle(c, 2.5.dp.toPx(), Offset(px, bottom - 14.dp.toPx()))
        }
    }
}

/** Angle helper for callers laying text round a ring. */
fun ringPoint(center: Offset, radius: Float, degrees: Float): Offset {
    val a = degrees / 180f * PI.toFloat()
    return Offset(center.x + cos(a) * radius, center.y + sin(a) * radius)
}

/**
 * How much of income is spoken for, as one bar: each part ([parts], amount → colour) a flat
 * block, a marker where income runs out, and anything past it hatched in coral. Grows in from
 * the left.
 */
@Composable
fun SpendMeter(
    parts: List<Pair<Double, Color>>,
    income: Double,
    modifier: Modifier = Modifier,
    track: Color = Color.White.copy(alpha = 0.07f),
    marker: Color = Color.White,
) {
    val shown = parts.filter { it.first > 0 }
    val total = shown.sumOf { it.first }
    val reveal = rememberReveal(shown.map { it.first } + income)
    Canvas(modifier.fillMaxWidth().height(34.dp)) {
        val barH = 16.dp.toPx()
        val top = (size.height - barH) / 2f
        val scale = maxOf(total, income, 1.0)
        val w = size.width
        val r = CornerRadius(5.dp.toPx())
        val gap = 3.dp.toPx()
        val incomeX = (income / scale * w).toFloat()

        drawRoundRect(track, Offset(0f, top), Size(w, barH), r)
        var x = 0f
        shown.forEach { (amount, color) ->
            val full = (amount / scale * w).toFloat()
            val segW = (full - gap).coerceAtLeast(1f)
            val visible = (w * reveal - x).coerceIn(0f, segW)
            if (visible > 0f) drawRoundRect(color, Offset(x, top), Size(visible, barH), r)
            x += full
        }
        // Past income: hatched coral over whatever spills beyond the marker.
        val spill = (minOf(x, w * reveal) - incomeX)
        if (income > 0 && spill > 0f) {
            clipRect(incomeX, top, incomeX + spill, top + barH) {
                drawRect(Color(0xFF12130F).copy(alpha = 0.55f), Offset(incomeX, top), Size(spill, barH))
                val step = 5.dp.toPx()
                var hx = incomeX - barH
                while (hx < incomeX + spill) {
                    drawLine(Bento.Coral, Offset(hx, top + barH), Offset(hx + barH, top), 1.6.dp.toPx())
                    hx += step
                }
            }
        }
        // Where income runs out.
        if (income > 0 && reveal > 0.98f) {
            drawLine(marker, Offset(incomeX, 0f), Offset(incomeX, size.height), 2.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}
