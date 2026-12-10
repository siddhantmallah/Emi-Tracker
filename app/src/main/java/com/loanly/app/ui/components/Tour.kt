package com.loanly.app.ui.components

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.loanly.app.ui.theme.Bento

/** Where each part of the screen the tour points at sits, by key. */
class TourState {
    val targets = mutableStateMapOf<String, Rect>()
    /** The live layout of each target, so the tour can re-measure as tiles animate or move. */
    internal val coords = HashMap<String, LayoutCoordinates>()

    /** Reads every target's current place on screen; cheap enough to run each frame of the tour. */
    internal fun refresh() {
        coords.forEach { (k, c) ->
            if (c.isAttached) {
                val r = c.boundsInRoot()
                if (targets[k] != r) targets[k] = r
            }
        }
    }
}

val LocalTour = staticCompositionLocalOf<TourState?> { null }

/** Lets the tour find this element under [key]. Does nothing when no tour is set up. */
fun Modifier.tourTarget(key: String): Modifier = composed {
    val tour = LocalTour.current
    if (tour == null) this else onGloballyPositioned {
        tour.coords[key] = it
        tour.targets[key] = it.boundsInRoot()
    }
}

data class TourStop(val key: String, val title: String, val body: String)

/**
 * A guided tour: the screen dims, a lit window glides from one part of the app to the next,
 * and a card beside it says what that part does. Stops whose element isn't on screen show
 * their card in the middle instead.
 */
@Composable
fun TourOverlay(state: TourState, stops: List<TourStop>, onFinish: () -> Unit) {
    var index by remember { mutableIntStateOf(0) }
    val stop = stops[index]
    // Tiles pop in and data can push them down after the tour starts: keep the window on them.
    LaunchedEffect(state) {
        while (true) {
            withFrameNanos { }
            state.refresh()
        }
    }
    val target = state.targets[stop.key]
    val density = LocalDensity.current
    val pad = with(density) { 8.dp.toPx() }
    val hole = target?.inflate(pad)
    val rect by animateRectAsState(hole ?: Rect.Zero, tween(420, easing = FastOutSlowInEasing), label = "hole")
    val holeAlpha by animateFloatAsState(if (hole == null) 0f else 1f, tween(250), label = "holeAlpha")
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Restart), label = "p",
    )
    val enter by animateFloatAsState(1f, tween(300), label = "enter")

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .alpha(enter)
            // Taps outside the card do nothing, so the app underneath can't be used mid-tour.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        val screenH = with(density) { maxHeight.toPx() }
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            drawRect(Color(0xFF0B0C09).copy(alpha = 0.82f))
            if (holeAlpha > 0f) {
                val r = CornerRadius(20.dp.toPx())
                drawRoundRect(Color.Black, rect.topLeft, rect.size, r, blendMode = BlendMode.Clear, alpha = holeAlpha)
                drawRoundRect(Bento.Lime.copy(alpha = holeAlpha), rect.topLeft, rect.size, r, style = Stroke(2.dp.toPx()))
                // A ring breathing out from the lit window.
                val grow = 10.dp.toPx() * pulse
                drawRoundRect(
                    Bento.Lime.copy(alpha = (1f - pulse) * 0.5f * holeAlpha),
                    rect.topLeft.copy(rect.left - grow, rect.top - grow),
                    rect.size.copy(rect.width + grow * 2, rect.height + grow * 2),
                    CornerRadius(20.dp.toPx() + grow),
                    style = Stroke(2.dp.toPx()),
                )
            }
        }

        // The card sits below a target in the top half of the screen, above one in the bottom half.
        var cardH by remember { mutableIntStateOf(0) }
        val gap = with(density) { 18.dp.toPx() }
        val y = when {
            hole == null -> (screenH - cardH) / 2f
            hole.center.y < screenH / 2f -> rect.bottom + gap
            else -> rect.top - gap - cardH
        }.coerceIn(with(density) { 40.dp.toPx() }, (screenH - cardH - with(density) { 24.dp.toPx() }).coerceAtLeast(0f))
        Column(
            Modifier
                .offset { IntOffset(0, y.toInt()) }
                .padding(horizontal = 20.dp)
                .fillMaxWidth()
                .onSizeChanged { cardH = it.height }
                .clip(RoundedCornerShape(26.dp))
                .background(Bento.Bone)
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    stops.indices.forEach { i ->
                        Box(
                            Modifier.height(6.dp).width(if (i == index) 20.dp else 6.dp).clip(CircleShape)
                                .background(if (i <= index) Bento.Ink else Bento.Ink.copy(alpha = 0.18f)),
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Text("${index + 1} of ${stops.size}", style = MaterialTheme.typography.labelMedium, color = Bento.Ink.copy(alpha = 0.55f))
            }
            Spacer(Modifier.height(14.dp))
            Text(stop.title, style = MaterialTheme.typography.titleLarge, color = Bento.Ink)
            Spacer(Modifier.height(6.dp))
            Text(stop.body, style = MaterialTheme.typography.bodyMedium, color = Bento.Ink.copy(alpha = 0.75f))
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (index < stops.lastIndex) {
                    Text(
                        "Skip tour",
                        style = MaterialTheme.typography.labelLarge,
                        color = Bento.Ink.copy(alpha = 0.6f),
                        modifier = Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = onFinish).padding(horizontal = 6.dp, vertical = 10.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    if (index < stops.lastIndex) "Next" else "Start using EMI Track",
                    style = MaterialTheme.typography.titleSmall,
                    color = Bento.Lime,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Bento.Ink)
                        .clickable(role = Role.Button) { if (index < stops.lastIndex) index++ else onFinish() }
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                )
            }
        }
    }
}
