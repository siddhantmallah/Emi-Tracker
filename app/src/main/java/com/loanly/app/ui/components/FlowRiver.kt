package com.loanly.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.loanly.app.util.Fmt

data class RiverPart(val label: String, val value: Double, val color: Color)

/**
 * Money as a river: what comes in on the left (income, and a coral shortfall when spending is
 * more than income) flows through soft ribbons into where it goes on the right. Ribbons pour
 * out on first show and a sheen keeps drifting along them.
 */
@Composable
fun FlowRiver(
    sources: List<RiverPart>,
    sinks: List<RiverPart>,
    modifier: Modifier = Modifier,
    height: Dp = 250.dp,
    labelWidth: Dp = 118.dp,
) {
    val total = sinks.sumOf { it.value }.coerceAtLeast(1.0)
    val pour = remember { Animatable(0f) }
    LaunchedEffect(sources, sinks) {
        pour.snapTo(0f)
        pour.animateTo(1f, tween(1300, easing = { 1f - (1f - it) * (1f - it) * (1f - it) }))
    }
    val sheen by rememberInfiniteTransition(label = "sheen").animateFloat(
        -0.4f, 1.4f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "x",
    )
    val density = LocalDensity.current
    val gapDp = 9.dp
    val heightPx = with(density) { height.toPx() }
    val gap = with(density) { gapDp.toPx() }

    // Node rectangles (top, height) on each side, in px.
    val rightScale = ((heightPx - gap * (sinks.size - 1)) / total).toFloat()
    val leftScale = ((heightPx - gap * (sources.size - 1)) / sources.sumOf { it.value }.coerceAtLeast(1.0)).toFloat()
    val right = layout(sinks, rightScale, gap)
    val left = layout(sources, leftScale, gap)

    Row(modifier.fillMaxWidth().height(height)) {
        Canvas(Modifier.weight(1f).fillMaxHeight()) {
            val nodeW = 12.dp.toPx()
            val x0 = 0f
            val x1 = size.width - nodeW
            val p = pour.value

            // Walk the sources in order, handing each sink its share; a sink can straddle two sources.
            var srcIndex = 0
            var srcUsed = 0.0
            sinks.forEachIndexed { i, sink ->
                var remaining = sink.value
                var sinkCursor = right[i].first
                while (remaining > 0.0001 && srcIndex < sources.size) {
                    val src = sources[srcIndex]
                    val take = minOf(remaining, src.value - srcUsed)
                    val lTop = left[srcIndex].first + (srcUsed * leftScale).toFloat()
                    val lH = (take * leftScale).toFloat()
                    val rH = (take * rightScale).toFloat()
                    ribbon(
                        x0 + nodeW, lTop, lH, x1, sinkCursor, rH, p,
                        Brush.horizontalGradient(
                            listOf(if (srcIndex == 0) sink.color.copy(alpha = 0.16f) else src.color.copy(alpha = 0.45f), sink.color.copy(alpha = 0.72f)),
                            startX = x0, endX = x1,
                        ),
                    )
                    // A drifting sheen makes the ribbons read as moving water.
                    val sx = size.width * sheen
                    ribbon(
                        x0 + nodeW, lTop, lH, x1, sinkCursor, rH, p,
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, Color.White.copy(alpha = 0.16f), Color.Transparent),
                            startX = sx - size.width * 0.18f, endX = sx + size.width * 0.18f,
                        ),
                    )
                    sinkCursor += rH
                    remaining -= take
                    srcUsed += take
                    if (src.value - srcUsed <= 0.0001) { srcIndex++; srcUsed = 0.0 }
                }
            }
            val r = CornerRadius(nodeW / 2)
            sources.forEachIndexed { i, s -> drawRoundRect(s.color, Offset(x0, left[i].first), Size(nodeW, left[i].second), r) }
            sinks.forEachIndexed { i, s ->
                val h = right[i].second * p
                drawRoundRect(s.color, Offset(x1, right[i].first + (right[i].second - h) / 2), Size(nodeW, h.coerceAtLeast(1f)), r)
            }
        }
        Spacer(Modifier.width(10.dp))
        // Labels sit by their stream but push apart so small neighbours never overlap.
        val labelH = 40.dp
        val tops = remember(right, height) {
            val want = right.map { with(density) { (it.first + it.second / 2).toDp() } - labelH / 2 }.toMutableList()
            for (i in want.indices) want[i] = maxOf(want[i], if (i == 0) 0.dp else want[i - 1] + labelH)
            for (i in want.indices.reversed()) want[i] = minOf(want[i], if (i == want.lastIndex) height - labelH else want[i + 1] - labelH)
            want.map { it.coerceAtLeast(0.dp) }
        }
        Box(Modifier.width(labelWidth).fillMaxHeight()) {
            sinks.forEachIndexed { i, s ->
                Column(Modifier.offset(y = tops[i]).height(labelH), verticalArrangement = Arrangement.Center) {
                    Text(s.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    Row {
                        Text(Fmt.compact(s.value), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black, maxLines = 1)
                        Text(" ${Fmt.pct(s.value / total)}", style = MaterialTheme.typography.labelMedium, color = s.color, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}

private fun layout(parts: List<RiverPart>, scale: Float, gap: Float): List<Pair<Float, Float>> {
    var y = 0f
    return parts.map { p ->
        val h = (p.value * scale).toFloat()
        (y to h).also { y += h + gap }
    }
}

/** A ribbon from a slice of the left edge to a slice of the right, drawn [p] of the way across. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.ribbon(
    xa: Float, ya: Float, ha: Float,
    xb: Float, yb: Float, hb: Float,
    p: Float,
    brush: Brush,
) {
    if (ha <= 0f || hb <= 0f) return
    val xe = xa + (xb - xa) * p
    // Interpolate the far edge too, so the ribbon pours rather than stretches.
    val ye = ya + (yb - ya) * p
    val he = ha + (hb - ha) * p
    val mid = (xa + xe) / 2
    val path = Path().apply {
        moveTo(xa, ya)
        cubicTo(mid, ya, mid, ye, xe, ye)
        lineTo(xe, ye + he)
        cubicTo(mid, ye + he, mid, ya + ha, xa, ya + ha)
        close()
    }
    drawPath(path, brush)
}
