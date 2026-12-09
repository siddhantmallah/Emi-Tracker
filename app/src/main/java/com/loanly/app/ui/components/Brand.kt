package com.loanly.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.loanly.app.ui.theme.Bento
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * The EMI Track mark: a lime ring, the loan running its course, with a drop pulling away from
 * its end, the last EMI leaving. Geometry matches the launcher icon (108-unit canvas, of which
 * the middle 72 units show).
 */

private const val RING_R = 21f
private const val RING_W = 11f
private const val DROP_R = 7f
private const val START = -80f
private const val SWEEP = 250f
private const val DROP_AT = 225f

/**
 * The logo on an ink squircle. When [animate] is on, the ring draws itself and then the drop
 * drips off its end, melting away through the goo layer.
 */
@Composable
fun BrandMark(modifier: Modifier = Modifier, animate: Boolean = true, background: Color = Bento.Ink, color: Color = Bento.Lime) {
    val sweep = remember { Animatable(if (animate) 0f else SWEEP) }
    val drip = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (animate) {
            sweep.animateTo(SWEEP, tween(750, easing = FastOutSlowInEasing))
            drip.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 160f))
        }
    }
    BoxWithConstraints(
        modifier
            .clip(RoundedCornerShape(percent = 30))
            .background(background)
            .semantics { contentDescription = "EMI Track" },
    ) {
        val blur = maxWidth * 0.05f
        Canvas(Modifier.fillMaxSize().goo(blur)) {
            val s = size.minDimension / 72f
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = RING_R * s
            drawArc(
                color,
                startAngle = START,
                sweepAngle = sweep.value,
                useCenter = false,
                topLeft = Offset(c.x - r, c.y - r),
                size = Size(r * 2, r * 2),
                style = Stroke(RING_W * s, cap = StrokeCap.Round),
            )
            if (sweep.value >= SWEEP - 1f) {
                // The drop starts inside the ring's end and slides to its place in the gap.
                val endAngle = START + SWEEP
                val a = (endAngle + (DROP_AT + 360f - endAngle) % 360f * drip.value) * PI.toFloat() / 180f
                val dr = (RING_W / 2f + (DROP_R - RING_W / 2f) * drip.value) * s
                drawCircle(color, dr, Offset(c.x + r * cos(a), c.y + r * sin(a)))
            }
        }
    }
}
