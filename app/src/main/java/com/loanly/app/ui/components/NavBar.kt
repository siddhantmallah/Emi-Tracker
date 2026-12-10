package com.loanly.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.loanly.app.ui.theme.Bento
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** How tall the bottom bar is, for screens that leave room under their content. */
val NavBarHeight = 64.dp

/** How wide the side rail is. */
val NavRailWidth = 72.dp

private val RailSlot = 68.dp
private val BarInset = 4.dp
private val OffTab = Color(0xFF8E9087)

/**
 * The tab bar: a dark capsule with a drop of lime liquid that sits under the chosen tab.
 * The drop's two ends move on different springs, so it stretches towards the tab you pick,
 * thins as it stretches and gathers itself up when it arrives. Drag along the bar and the drop
 * follows your finger; let go and it settles on the nearest tab.
 */
@Composable
fun NeonNavBar(tabs: List<NavTab>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) =
    LiquidTabs(tabs, selected, onSelect, vertical = false, modifier = modifier.height(NavBarHeight))

/** The same bar stood on its side, for wide windows: unfolded foldables, tablets and phones turned sideways. */
@Composable
fun NeonNavRail(tabs: List<NavTab>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) =
    LiquidTabs(tabs, selected, onSelect, vertical = true, modifier = modifier.width(NavRailWidth).height(RailSlot * tabs.size + BarInset * 2))

@Composable
private fun LiquidTabs(tabs: List<NavTab>, selected: Int, onSelect: (Int) -> Unit, vertical: Boolean, modifier: Modifier) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val shape = RoundedCornerShape(percent = 50)
    BoxWithConstraints(
        modifier
            .shadow(20.dp, shape, ambientColor = Color.Black.copy(alpha = 0.45f), spotColor = Color.Black.copy(alpha = 0.45f))
            .background(
                if (vertical) Brush.horizontalGradient(listOf(Color(0xFF25261F), Color(0xFF181914)))
                else Brush.verticalGradient(listOf(Color(0xFF25261F), Color(0xFF181914))),
                shape,
            )
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.02f))), shape),
    ) {
        val inset = with(density) { BarInset.toPx() }
        val mainPx = with(density) { (if (vertical) maxHeight else maxWidth).toPx() }
        val crossPx = with(density) { (if (vertical) maxWidth else maxHeight).toPx() }
        val slot = (mainPx - inset * 2) / tabs.size
        val start = remember { Animatable(inset + slot * selected) }
        val end = remember { Animatable(inset + slot * (selected + 1)) }
        var dragging by remember { mutableStateOf(false) }
        var dragIndex by remember { mutableIntStateOf(selected) }

        // The leading end is quick and a little bouncy; the trailing end lags, which is the stretch.
        fun flowTo(from: Float, to: Float) {
            val a = from.coerceIn(inset, mainPx - inset - slot)
            val b = a + (to - from)
            val forward = (a + b) / 2 > (start.value + end.value) / 2
            val lead = spring<Float>(dampingRatio = 0.6f, stiffness = 650f)
            val trail = spring<Float>(dampingRatio = 0.8f, stiffness = 190f)
            scope.launch { start.animateTo(a, if (forward) trail else lead) }
            scope.launch { end.animateTo(b, if (forward) lead else trail) }
        }
        fun settle(i: Int) = flowTo(inset + slot * i, inset + slot * (i + 1))
        fun nearest(): Int = (((start.value + end.value) / 2 - inset) / slot).toInt().coerceIn(0, tabs.lastIndex)

        LaunchedEffect(selected, slot) { if (!dragging) settle(selected) }

        val dragModifier = Modifier.pointerInput(tabs.size, slot, vertical) {
            val begin: (Offset) -> Unit = {
                dragging = true
                dragIndex = nearest()
            }
            val move: (Float) -> Unit = { at ->
                flowTo(at - slot / 2, at + slot / 2)
                val i = ((at - inset) / slot).toInt().coerceIn(0, tabs.lastIndex)
                if (i != dragIndex) {
                    dragIndex = i
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                }
            }
            val finish: () -> Unit = {
                dragging = false
                val i = nearest()
                settle(i)
                if (i != selected) onSelect(i)
            }
            if (vertical) {
                detectVerticalDragGestures(onDragStart = begin, onDragEnd = finish, onDragCancel = finish) { change, _ -> move(change.position.y) }
            } else {
                detectHorizontalDragGestures(onDragStart = begin, onDragEnd = finish, onDragCancel = finish) { change, _ -> move(change.position.x) }
            }
        }

        // The drop, under the tabs.
        Canvas(Modifier.fillMaxSize()) {
            val gap = 2.dp.toPx()
            val length = (end.value - start.value - gap * 2).coerceAtLeast(slot * 0.3f)
            // Stretched liquid thins out, as if it kept its volume.
            val stretch = max(1f, length / (slot - gap * 2))
            val thickness = (crossPx - inset * 2) / sqrt(stretch).coerceAtMost(1.35f)
            val across = (crossPx - thickness) / 2
            val along = start.value + gap
            if (vertical) drawDrop(Offset(across, along), Size(thickness, length))
            else drawDrop(Offset(along, across), Size(length, thickness))
        }

        val content: @Composable (Int, NavTab) -> Unit = { i, tab ->
            val on = i == selected
            // A tab's ink darkens as the drop slides under it, so the colour follows the liquid.
            val c = inset + slot * (i + 0.5f)
            val margin = slot * 0.3f
            val outside = max(max(start.value + margin - c, c - (end.value - margin)), 0f)
            val cover = (1f - outside / margin).coerceIn(0f, 1f)
            val tint = lerp(OffTab, Bento.Ink, cover)
            val interaction = remember { MutableInteractionSource() }
            Column(
                Modifier
                    .then(if (vertical) Modifier.height(with(density) { slot.toDp() }).width(NavRailWidth) else Modifier.width(with(density) { slot.toDp() }).height(NavBarHeight))
                    .tourTarget("tab_$i")
                    .clickable(interaction, indication = null, role = Role.Tab, onClickLabel = tab.label) {
                        if (!on) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onSelect(i)
                    }
                    .semantics {
                        contentDescription = tab.label
                        this.selected = on
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(tab.icon, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
                Spacer(Modifier.height(3.dp))
                Text(
                    tab.label,
                    color = tint,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 11.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
        val pad: Dp = BarInset
        if (vertical) {
            Column(Modifier.fillMaxSize().padding(vertical = pad).then(dragModifier)) { tabs.forEachIndexed { i, t -> content(i, t) } }
        } else {
            Row(Modifier.fillMaxSize().padding(horizontal = pad).then(dragModifier)) { tabs.forEachIndexed { i, t -> content(i, t) } }
        }
    }
}

/** A glossy drop of lime: a soft shadow, a body lit from above, a sheen on top and a faint rim. */
private fun DrawScope.drawDrop(topLeft: Offset, size: Size) {
    val radius = CornerRadius(min(size.width, size.height) / 2)
    val top = topLeft.y
    val bottom = topLeft.y + size.height
    // Shadow under the drop (ignored by hardware canvases before Android 9, which is fine).
    drawIntoCanvas { canvas ->
        val paint = Paint().apply {
            color = Bento.Lime.copy(alpha = 0.01f)
            asFrameworkPaint().setShadowLayer(8.dp.toPx(), 0f, 3.dp.toPx(), Color.Black.copy(alpha = 0.55f).toArgb())
        }
        canvas.drawRoundRect(topLeft.x, top, topLeft.x + size.width, bottom, radius.x, radius.y, paint)
    }
    drawRoundRect(
        Brush.verticalGradient(listOf(Color(0xFFE3FF7E), Bento.Lime, Color(0xFFA5CF18)), startY = top, endY = bottom),
        topLeft, size, radius,
    )
    // The sheen: a lighter band across the upper half, inset from the ends.
    val r = min(size.width, size.height) / 2
    val sheenInset = r * 0.55f
    val sheenSize = Size((size.width - sheenInset * 2).coerceAtLeast(0f), size.height * 0.36f)
    drawRoundRect(
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0f)), startY = top + 2.dp.toPx(), endY = top + 2.dp.toPx() + sheenSize.height),
        Offset(topLeft.x + sheenInset, top + 2.dp.toPx()), sheenSize, CornerRadius(sheenSize.height / 2),
    )
    // A darker rim at the bottom edge gives it depth.
    drawRoundRect(
        Brush.verticalGradient(listOf(Color.Transparent, Color(0x33405000)), startY = top + size.height * 0.55f, endY = bottom),
        topLeft, size, radius, style = Stroke(1.5.dp.toPx()),
    )
}

/**
 * The page's add button, in the header: a lime circle. With one action it runs it; with
 * several it opens a small menu.
 */
@Composable
fun HeaderAddButton(actions: List<GooAction>, contentDescription: String) {
    var open by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    Box(Modifier.padding(end = 12.dp)) {
        Box(
            Modifier
                .size(44.dp)
                .springPress(interaction, 0.85f)
                .clip(CircleShape)
                .background(Bento.Lime)
                .clickable(interaction, indication = null, role = Role.Button, onClickLabel = contentDescription) {
                    if (actions.size == 1) actions.single().onClick() else open = true
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Lucide.Plus, contentDescription = contentDescription, tint = Bento.Ink, modifier = Modifier.size(22.dp))
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            actions.forEach { a ->
                DropdownMenuItem(
                    text = { Text(a.label, style = MaterialTheme.typography.titleSmall) },
                    leadingIcon = { Icon(a.icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
                    onClick = {
                        open = false
                        a.onClick()
                    },
                )
            }
        }
    }
}

