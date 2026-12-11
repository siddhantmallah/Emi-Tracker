package com.loanly.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.loanly.app.ui.theme.Bento
import com.loanly.app.util.Fmt

/**
 * One column of a [Waterfall]. A [total] column stands on zero (income, what's left); any
 * other column is money going out, stepping the running level down by [amount].
 */
data class WaterStep(val label: String, val amount: Double, val color: Color, val total: Boolean = false)

/**
 * A waterfall: starts with a total, then each outgoing amount steps the level down. Anything
 * that falls below zero is hatched in coral, so a shortfall reads at a glance. Columns drop in
 * one after another, and tapping one picks it out and explains it underneath.
 */
@Composable
fun Waterfall(steps: List<WaterStep>, modifier: Modifier = Modifier, height: Dp = 210.dp, showAmounts: Boolean = true) {
    if (steps.isEmpty()) return
    val measurer = rememberTextMeasurer()
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val labelStyle = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
    var picked by remember(steps) { mutableStateOf<Int?>(null) }
    val reveal = remember(steps) { Animatable(introFrom(1f)) }
    LaunchedEffect(steps) { reveal.animateTo(1f, tween(320 * steps.size + 300, easing = FastOutSlowInEasing)) }
    val focus by animateFloatAsState(if (picked == null) 0f else 1f, tween(260), label = "focus")

    // Each column's span, from its top value to its bottom value.
    val bars = remember(steps) {
        var level = 0.0
        steps.map { s ->
            if (s.total) {
                level = s.amount
                s.amount to 0.0
            } else {
                val top = level
                level -= s.amount
                top to level
            }
        }
    }
    val hi = bars.maxOf { it.first }.coerceAtLeast(1.0)
    val lo = bars.minOf { it.second }.coerceAtMost(0.0)
    val endLevel = bars.last().second.let { if (steps.last().total) steps.last().amount else it }

    Column(modifier) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height)
                .pointerInput(steps, showAmounts) {
                    if (!showAmounts) return@pointerInput
                    detectTapGestures { p ->
                        val i = (p.x / (size.width / steps.size)).toInt().coerceIn(0, steps.lastIndex)
                        picked = if (picked == i) null else i
                    }
                },
        ) {
            val top = 26.dp.toPx()
            val bottom = size.height - (if (lo < 0) 24.dp.toPx() else 4.dp.toPx())
            fun y(v: Double) = (top + (hi - v) / (hi - lo) * (bottom - top)).toFloat()
            val slot = size.width / steps.size
            val bw = slot * 0.64f
            val r = CornerRadius(7.dp.toPx())
            val zero = y(0.0)

            // Zero line across the whole chart.
            drawLine(onSurface.copy(alpha = 0.18f), Offset(0f, zero), Offset(size.width, zero), 1.dp.toPx())

            bars.forEachIndexed { i, (from, to) ->
                val s = steps[i]
                val p = ((reveal.value * (steps.size + 1.2f) - i) / 1.2f).coerceIn(0f, 1f)
                if (p <= 0f) return@forEachIndexed
                val dim = if (picked == null || picked == i) 1f else 1f - 0.65f * focus
                val left = slot * i + (slot - bw) / 2f
                val yFrom = y(from)
                val yTo = y(to)
                // Totals rise from zero; outgoings drop from the level before.
                val (t, b) = if (s.total) (zero - (zero - yFrom) * p) to zero else yFrom to (yFrom + (yTo - yFrom) * p)
                if (b - t < 0.5f) return@forEachIndexed
                clipRect(left, t, left + bw, minOf(b, zero)) {
                    drawRoundRect(s.color.copy(alpha = dim), Offset(left, t), Size(bw, b - t), r)
                }
                if (b > zero) hatch(left, maxOf(t, zero), bw, b, r, Bento.Coral.copy(alpha = dim))

                // Dashed step to the next column, at the level this one leaves behind.
                if (i < steps.lastIndex && p >= 1f) {
                    val level = y(if (s.total) from else to)
                    drawLine(
                        onSurface.copy(alpha = 0.28f),
                        Offset(left + bw, level),
                        Offset(left + slot, level),
                        1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())),
                    )
                }

                // Amount over each column.
                if (p >= 1f && showAmounts) {
                    val text = if (s.total) Fmt.compact(s.amount) else "−" + Fmt.compact(s.amount)
                    val m = measurer.measure(text, labelStyle.copy(color = (if (s.total) onSurface else muted).copy(alpha = dim)))
                    val x = (left + bw / 2f - m.size.width / 2f).coerceIn(0f, size.width - m.size.width)
                    drawText(m, topLeft = Offset(x, t - m.size.height - 4.dp.toPx()))
                }
            }

            // How far below zero it ends, under the last column.
            if (endLevel < 0 && reveal.value >= 1f && showAmounts) {
                val m = measurer.measure("${Fmt.compact(-endLevel)} short", labelStyle.copy(color = Bento.Coral))
                val cx = slot * steps.lastIndex + slot / 2f
                val x = (cx - m.size.width / 2f).coerceIn(0f, size.width - m.size.width)
                drawText(m, topLeft = Offset(x, y(endLevel) + 4.dp.toPx()))
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            steps.forEachIndexed { i, s ->
                Text(
                    // "Food & dining" breaks after the ampersand rather than mid-word.
                    s.label.replace(" & ", " &\n"),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (picked == i) onSurface else muted,
                    fontWeight = if (picked == i) FontWeight.Bold else null,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (!showAmounts) return@Column
        Spacer(Modifier.height(10.dp))
        val base = steps.first().amount
        Text(
            picked?.let { i ->
                val s = steps[i]
                when {
                    i == 0 -> "${s.label}: ${Fmt.compact(s.amount)} a month"
                    s.total -> "${s.label}: ${Fmt.compact(s.amount)}, ${Fmt.pct(s.amount / base)} of ${steps.first().label.lowercase()}"
                    else -> "${s.label}: ${Fmt.compact(s.amount)}, ${Fmt.pct(s.amount / base)} of ${steps.first().label.lowercase()}"
                }
            } ?: "Tap a bar to see its share",
            style = MaterialTheme.typography.bodySmall,
            color = if (picked == null) muted.copy(alpha = 0.75f) else onSurface,
        )
    }
}

/** Coral diagonal hatching for the part of a column that falls below zero. */
private fun DrawScope.hatch(left: Float, top: Float, width: Float, bottom: Float, r: CornerRadius, color: Color) {
    clipRect(left, top, left + width, bottom) {
        drawRoundRect(color.copy(alpha = color.alpha * 0.2f), Offset(left, top - r.x), Size(width, bottom - top + r.x), r)
        val gap = 6.dp.toPx()
        val h = bottom - top
        var x = left - h
        while (x < left + width) {
            drawLine(color.copy(alpha = color.alpha * 0.85f), Offset(x, bottom), Offset(x + h, top), 1.5.dp.toPx())
            x += gap
        }
    }
}
