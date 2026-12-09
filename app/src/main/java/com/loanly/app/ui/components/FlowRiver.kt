package com.loanly.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.loanly.app.util.Fmt
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

data class RiverPart(val label: String, val value: Double, val color: Color)

/** One ribbon: a slice of a source on the left flowing into a slice of a sink on the right. */
private class Stream(val source: Int, val sink: Int, val l0: Float, val l1: Float, val r0: Float, val r1: Float)

/**
 * Money as bundles of light: what comes in on the left (income, and a coral shortfall when
 * spending is more than income) runs as thin neon threads into where it goes on the right.
 * The threads draw in on first show, pulses of light keep running along them, and tapping a
 * stream lights it up while the rest dim.
 */
@Composable
fun FlowRiver(
    sources: List<RiverPart>,
    sinks: List<RiverPart>,
    modifier: Modifier = Modifier,
    height: Dp = 236.dp,
    labelWidth: Dp = 112.dp,
) {
    val total = sinks.sumOf { it.value }.coerceAtLeast(1.0)
    var picked by remember(sinks.map { it.label }) { mutableStateOf<Int?>(null) }
    val pour = remember { Animatable(0f) }
    LaunchedEffect(sources.map { it.value }, sinks.map { it.value }) {
        pour.snapTo(0f)
        pour.animateTo(1f, tween(1400, easing = { 1f - (1f - it) * (1f - it) * (1f - it) }))
    }
    val flow by rememberInfiniteTransition(label = "flow").animateFloat(
        0f, 1f, infiniteRepeatable(tween(4200, easing = LinearEasing)), label = "t",
    )
    val focus = remember { Animatable(0f) }
    LaunchedEffect(picked) { focus.animateTo(if (picked == null) 0f else 1f, tween(280)) }

    val density = LocalDensity.current
    val heightPx = with(density) { height.toPx() }
    val gap = with(density) { 8.dp.toPx() }
    val rightScale = ((heightPx - gap * (sinks.size - 1)) / total).toFloat()
    // Money comes in as a narrow beam in the middle and fans out to where it goes.
    val beam = heightPx * 0.42f
    val srcGap = with(density) { 4.dp.toPx() }
    val leftScale = ((beam - srcGap * (sources.size - 1)) / sources.sumOf { it.value }.coerceAtLeast(1.0)).toFloat()
    val right = stack(sinks, rightScale, gap)
    val left = stack(sources, leftScale, srcGap).map { (top, h) -> (top + (heightPx - beam) / 2f) to h }
    val streams = remember(sources, sinks, heightPx) { streams(sources, sinks, left, right, leftScale, rightScale) }

    Row(modifier.fillMaxWidth().height(height)) {
        BoxWithConstraints(Modifier.weight(1f).height(height)) {
            val widthPx = with(density) { maxWidth.toPx() }
            Canvas(
                Modifier
                    .fillMaxSize()
                    .pointerInput(streams, widthPx) {
                        detectTapGestures { p ->
                            val hit = streams.firstOrNull { s ->
                                val u = (p.x / widthPx).coerceIn(0f, 1f)
                                val e = ease(u)
                                val top = s.l0 + (s.r0 - s.l0) * e
                                val bottom = s.l1 + (s.r1 - s.l1) * e
                                p.y in (top - 6f)..(bottom + 6f)
                            }?.sink
                            picked = if (hit == null || hit == picked) null else hit
                        }
                    },
            ) {
                val node = 4.dp.toPx()
                val x0 = node + 2.dp.toPx()
                val x1 = size.width - node - 2.dp.toPx()
                val fiberGap = 4.6.dp.toPx()
                clipRect(right = size.width * pour.value) {
                    streams.forEach { s ->
                        val src = sources[s.source].color
                        val dst = sinks[s.sink].color
                        val on = picked == null || picked == s.sink
                        val dim = if (on) 1f else 1f - 0.8f * focus.value
                        val lift = if (picked == s.sink) 0.25f * focus.value else 0f
                        val thick = s.r1 - s.r0
                        val n = (thick / fiberGap).roundToInt().coerceIn(2, 40)
                        // A bundle of thin threads, one colour per stream, brightening as it arrives.
                        for (j in 0 until n) {
                            val f = (j + 0.5f) / n
                            val yl = s.l0 + (s.l1 - s.l0) * f
                            val yr = s.r0 + (s.r1 - s.r0) * f
                            val edgeBoost = if (j == 0 || j == n - 1) 1.6f else 1f
                            drawPath(
                                edge(x0, x1, yl, yr),
                                Brush.horizontalGradient(
                                    listOf(
                                        src.copy(alpha = ((0.45f + lift) * dim).coerceAtMost(1f)),
                                        dst.copy(alpha = ((0.28f + lift) * edgeBoost * dim).coerceAtMost(1f)),
                                        dst.copy(alpha = ((0.8f + lift) * dim).coerceAtMost(1f)),
                                    ),
                                    startX = x0, endX = x1,
                                ),
                                style = Stroke(if (j == 0 || j == n - 1) 1.3.dp.toPx() else 0.9.dp.toPx()),
                            )
                        }
                        comets(s, x0, x1, flow, dst, dim, total, sinks[s.sink].value)
                    }
                }
                left.forEachIndexed { i, (top, h) -> node(Offset(0f, top), Size(node, h), sources[i].color, 1f) }
                right.forEachIndexed { i, (top, h) ->
                    val on = picked == null || picked == i
                    node(Offset(size.width - node, top), Size(node, h), sinks[i].color, if (on) 1f else 1f - 0.7f * focus.value)
                }
            }
        }
        Labels(sinks, right, total, picked, labelWidth, height) { picked = if (picked == it) null else it }
    }
}

/** Sink labels, each beside its node, pushed apart so they never overlap. */
@Composable
private fun Labels(sinks: List<RiverPart>, right: List<Pair<Float, Float>>, total: Double, picked: Int?, width: Dp, height: Dp, onPick: (Int) -> Unit) {
    val density = LocalDensity.current
    val rowPx = with(density) { 38.dp.toPx() }
    val heightPx = with(density) { height.toPx() }
    val centres = right.map { (top, h) -> top + h / 2f }.toMutableList()
    for (i in centres.indices) {
        val minY = if (i == 0) rowPx / 2f else centres[i - 1] + rowPx
        centres[i] = max(centres[i], minY)
    }
    for (i in centres.indices.reversed()) {
        val maxY = if (i == centres.lastIndex) heightPx - rowPx / 2f else centres[i + 1] - rowPx
        centres[i] = minOf(centres[i], maxY)
    }
    Box(Modifier.width(width).height(height)) {
        sinks.forEachIndexed { i, p ->
            val dim = picked != null && picked != i
            val y = with(density) { (centres[i] - rowPx / 2f).toDp() }
            Column(
                Modifier
                    .offset(x = 10.dp, y = y)
                    .height(38.dp)
                    .pointerInput(i) { detectTapGestures { onPick(i) } },
            ) {
                Text(
                    p.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (dim) 0.4f else 1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row {
                    Text(
                        Fmt.compact(p.value),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (dim) 0.4f else 1f),
                        maxLines = 1,
                    )
                    Text(
                        "  ${(p.value / total * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = p.color.copy(alpha = if (dim) 0.4f else 1f),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Tops and heights of stacked nodes. */
private fun stack(parts: List<RiverPart>, scale: Float, gap: Float): List<Pair<Float, Float>> {
    var y = 0f
    return parts.map { p ->
        val h = (p.value * scale).toFloat().coerceAtLeast(2f)
        val top = y
        y += h + gap
        top to h
    }
}

/** Splits each sink across the sources it draws from, in order from the top. */
private fun streams(
    sources: List<RiverPart>,
    sinks: List<RiverPart>,
    left: List<Pair<Float, Float>>,
    right: List<Pair<Float, Float>>,
    leftScale: Float,
    rightScale: Float,
): List<Stream> {
    val srcStart = sources.runningFold(0.0) { a, p -> a + p.value }
    val out = mutableListOf<Stream>()
    var at = 0.0
    sinks.forEachIndexed { k, sink ->
        val a = at
        val b = at + sink.value
        sources.indices.forEach { j ->
            val lo = maxOf(a, srcStart[j])
            val hi = minOf(b, srcStart[j + 1])
            if (hi - lo > 1e-6) {
                val l0 = left[j].first + ((lo - srcStart[j]) * leftScale).toFloat()
                val l1 = left[j].first + ((hi - srcStart[j]) * leftScale).toFloat()
                val r0 = right[k].first + ((lo - a) * rightScale).toFloat()
                val r1 = right[k].first + ((hi - a) * rightScale).toFloat()
                out += Stream(j, k, l0, l1, r0, r1)
            }
        }
        at = b
    }
    return out
}

/** The S-curve the streams follow, as a fraction of the way across. */
private fun ease(u: Float): Float = u * u * (3f - 2f * u)

private fun edge(x0: Float, x1: Float, yl: Float, yr: Float): Path = Path().apply {
    val mid = (x1 - x0) / 2f
    moveTo(x0, yl)
    cubicTo(x0 + mid, yl, x1 - mid, yr, x1, yr)
}

private fun ribbon(x0: Float, x1: Float, l0: Float, l1: Float, r0: Float, r1: Float): Path = Path().apply {
    val mid = (x1 - x0) / 2f
    moveTo(x0, l0)
    cubicTo(x0 + mid, l0, x1 - mid, r0, x1, r0)
    lineTo(x1, r1)
    cubicTo(x1 - mid, r1, x0 + mid, l1, x0, l1)
    close()
}

private fun DrawScope.node(at: Offset, size: Size, color: Color, alpha: Float) {
    val r = CornerRadius(size.width / 2f, size.width / 2f)
    drawRoundRect(color.copy(alpha = 0.18f * alpha), Offset(at.x - 3.dp.toPx(), at.y), Size(size.width + 6.dp.toPx(), size.height), r)
    drawRoundRect(color.copy(alpha = alpha), at, size, r)
}

/** Point on a stream's thread at fraction [lane] across it, [u] of the way along. */
private fun at(s: Stream, x0: Float, x1: Float, u: Float, lane: Float): Offset {
    // The threads are cubics with flat ends; solve x(t) = u roughly by using t = u, which
    // matches the curve closely because the control points sit at the mid-line.
    val t = u
    val mt = 1 - t
    val yl = s.l0 + (s.l1 - s.l0) * lane
    val yr = s.r0 + (s.r1 - s.r0) * lane
    val mid = (x1 - x0) / 2f
    val x = mt * mt * mt * x0 + 3 * mt * mt * t * (x0 + mid) + 3 * mt * t * t * (x1 - mid) + t * t * t * x1
    val y = mt * mt * mt * yl + 3 * mt * mt * t * yl + 3 * mt * t * t * yr + t * t * t * yr
    return Offset(x, y)
}

/** Pulses of light running along the threads, each with a fading tail; bigger flows carry more. */
private fun DrawScope.comets(s: Stream, x0: Float, x1: Float, flow: Float, color: Color, alpha: Float, total: Double, value: Double) {
    val count = (value / total * 10).roundToInt().coerceIn(1, 5)
    for (j in 0 until count) {
        val u = (flow * 1.0f + j.toFloat() / count + s.sink * 0.17f) % 1f
        val lane = 0.15f + ((j * 0.618f + s.sink * 0.29f) % 1f) * 0.7f
        val fade = sin(u * PI).toFloat() * alpha
        if (fade < 0.02f) continue
        for (k in 7 downTo 1) {
            val tu = (u - k * 0.012f).coerceAtLeast(0f)
            drawCircle(color.copy(alpha = fade * (1f - k / 8f) * 0.5f), (1.6f - k * 0.12f) * density, at(s, x0, x1, tu, lane))
        }
        val head = at(s, x0, x1, u, lane)
        drawCircle(color.copy(alpha = 0.22f * fade), 6f * density, head)
        drawCircle(Color.White.copy(alpha = fade), 1.8f * density, head)
    }
}
