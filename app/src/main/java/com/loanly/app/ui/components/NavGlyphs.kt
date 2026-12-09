package com.loanly.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/**
 * The tab bar's own icons, drawn on a 24-unit grid. Each has a closed body that fills with
 * liquid when its tab is picked, and details (a door, arrows, a pole) that show through the
 * liquid as cut-outs.
 */
enum class NavGlyph(body: String, detail: String, val dots: List<Offset> = emptyList()) {
    /** A soft-roofed house with an arched door. */
    HOME(
        "M4 10.6 Q4 9.6 4.8 9 L10.6 4.4 Q12 3.3 13.4 4.4 L19.2 9 Q20 9.6 20 10.6 V18 Q20 20.5 17.5 20.5 H6.5 Q4 20.5 4 18 Z",
        "M9.6 20.5 V16.6 Q9.6 14.2 12 14.2 Q14.4 14.2 14.4 16.6 V20.5",
    ),

    /** A coin stamped with a percent sign: what a loan really costs. */
    LOANS(
        "M3.5 12 A8.5 8.5 0 1 1 20.5 12 A8.5 8.5 0 1 1 3.5 12 Z",
        "M9.2 14.8 L14.8 9.2",
        listOf(Offset(9.3f, 9.3f), Offset(14.7f, 14.7f)),
    ),

    /** A drop with money flowing in and out of it. */
    CASH(
        "M12 3 C12 3 5 10.4 5 14.6 A7 7 0 0 0 19 14.6 C19 10.4 12 3 12 3 Z",
        "M9.5 18.4 V12.4 M8.1 13.8 L9.5 12.4 L10.9 13.8 M14.5 12.4 V18.4 M13.1 17 L14.5 18.4 L15.9 17",
    ),

    /** A flag on a pole: the day you're debt-free. */
    PLAN(
        "M6 4.6 Q9 3 12 4.6 Q15 6.2 18.5 4.6 V12.6 Q15 14.2 12 12.6 Q9 11 6 12.6 Z",
        "M6 3.8 V20.6",
    );

    val bodyPath: Path = PathParser().parsePathString(body).toPath()
    val detailPath: Path = PathParser().parsePathString(detail).toPath()
}

/**
 * A [NavGlyph] that fills with a rippling liquid when [selected] and drains when not, with a
 * little bounce as it fills.
 */
@Composable
fun LiquidGlyph(
    glyph: NavGlyph,
    selected: Boolean,
    tint: Color,
    cutColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
) {
    val fill by animateFloatAsState(
        if (selected) 0.64f else 0f,
        spring(dampingRatio = 0.45f, stiffness = 140f),
        label = "fill",
    )
    val bounce = remember { Animatable(1f) }
    LaunchedEffect(selected) {
        if (selected) {
            bounce.snapTo(0.78f)
            bounce.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 380f))
        }
    }
    val phase by rememberInfiniteTransition(label = "wave").animateFloat(
        0f, (2 * PI).toFloat(), infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "phase",
    )
    Canvas(
        modifier
            .size(size)
            .graphicsLayer { scaleX = bounce.value; scaleY = bounce.value },
    ) {
        scale(this.size.width / 24f, this.size.height / 24f, pivot = Offset.Zero) {
            drawGlyph(glyph, fill, if (fill > 0.001f) phase else 0f, tint, cutColor)
        }
    }
}

private fun DrawScope.drawGlyph(glyph: NavGlyph, fill: Float, phase: Float, tint: Color, cut: Color) {
    val stroke = Stroke(width = 2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val body = glyph.bodyPath
    val liquid = if (fill > 0.001f) wave(body, fill, phase) else null

    if (liquid != null) {
        clipPath(body) { drawPath(liquid, tint) }
    }
    drawPath(body, tint, style = stroke)
    drawDetails(glyph, tint, stroke)
    // Where the liquid covers a detail, the detail shows through in the cut colour.
    if (liquid != null) {
        clipPath(body) { clipPath(liquid) { drawDetails(glyph, cut, stroke) } }
    }
}

private fun DrawScope.drawDetails(glyph: NavGlyph, color: Color, stroke: Stroke) {
    drawPath(glyph.detailPath, color, style = Stroke(width = 1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    glyph.dots.forEach { drawCircle(color, radius = 1.45f, center = it) }
}

/** The liquid surface: everything below a gently rolling line at [fill] of the body's height. */
private fun wave(body: Path, fill: Float, phase: Float): Path {
    val b = body.getBounds()
    val level = b.bottom - b.height * fill
    val amp = 1.1f
    return Path().apply {
        moveTo(-2f, level)
        var x = -2f
        while (x <= 26f) {
            lineTo(x, level + sin(x / 24f * 2f * PI.toFloat() * 1.2f + phase) * amp)
            x += 0.5f
        }
        lineTo(26f, 30f)
        lineTo(-2f, 30f)
        close()
    }
}
