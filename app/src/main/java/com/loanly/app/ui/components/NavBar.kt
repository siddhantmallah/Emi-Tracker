package com.loanly.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.loanly.app.ui.theme.Bento

/**
 * The floating tab bar: four equal slots, each an icon over its name, so nothing shifts when
 * the tab changes. A lime capsule slides behind the chosen icon and its name lights up.
 */
@Composable
fun NeonNavBar(tabs: List<NavTab>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    val shape = RoundedCornerShape(28.dp)
    BoxWithConstraints(
        modifier
            .height(70.dp)
            .shadow(24.dp, shape, ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.5f))
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF22231E), Color(0xFF161713))))
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.03f))), shape)
            .padding(horizontal = 6.dp),
    ) {
        val slot = maxWidth / tabs.size
        val pillWidth = 58.dp
        val x by animateDpAsState(
            slot * selected + (slot - pillWidth) / 2,
            spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
            label = "pill",
        )
        // The sliding capsule, with a soft lime glow under it.
        Box(
            Modifier
                .offset(x = x - 4.dp, y = 7.dp)
                .size(pillWidth + 8.dp, 38.dp)
                .clip(RoundedCornerShape(19.dp))
                .background(Bento.Lime.copy(alpha = 0.14f)),
        )
        Box(
            Modifier
                .offset(x = x, y = 9.dp)
                .size(pillWidth, 34.dp)
                .clip(RoundedCornerShape(17.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFFD6FF4D), Bento.Lime))),
        )
        Row(Modifier.fillMaxHeight(), horizontalArrangement = Arrangement.Start) {
            tabs.forEachIndexed { i, tab ->
                val on = i == selected
                val icon by animateColorAsState(if (on) Bento.Ink else Color(0xFF9FA097), label = "icon")
                val label by animateColorAsState(if (on) Bento.Lime else Color(0xFF8A8B83), label = "label")
                val pop by animateFloatAsState(if (on) 1f else 0.92f, spring(dampingRatio = 0.4f, stiffness = 500f), label = "pop")
                val interaction = remember { MutableInteractionSource() }
                Column(
                    Modifier
                        .width(slot)
                        .fillMaxHeight()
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
                ) {
                    Spacer(Modifier.height(14.dp))
                    Icon(tab.icon, contentDescription = null, tint = icon, modifier = Modifier.size(22.dp).scale(pop))
                    Spacer(Modifier.height(11.dp))
                    Text(
                        tab.label,
                        color = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 11.sp,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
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

/**
 * The same bar stood on its side, for wide windows: unfolded foldables, tablets and phones
 * turned sideways. The lime pill slides between the tabs just as it does on the bottom bar.
 */
@Composable
fun NeonNavRail(tabs: List<NavTab>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    val shape = RoundedCornerShape(28.dp)
    val slot = 72.dp
    Box(
        modifier
            .width(76.dp)
            .shadow(24.dp, shape, ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.5f))
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(Color(0xFF22231E), Color(0xFF161713))))
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.03f))), shape)
            .padding(vertical = 8.dp),
    ) {
        val y by animateDpAsState(slot * selected + 10.dp, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow), label = "pill")
        Box(
            Modifier
                .offset(x = 13.dp, y = y)
                .size(50.dp, 30.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFFD6FF4D), Bento.Lime))),
        )
        Column {
            tabs.forEachIndexed { i, tab ->
                val on = i == selected
                val icon by animateColorAsState(if (on) Bento.Ink else Color(0xFF9FA097), label = "icon")
                val label by animateColorAsState(if (on) Bento.Lime else Color(0xFF8A8B83), label = "label")
                val interaction = remember { MutableInteractionSource() }
                Column(
                    Modifier
                        .width(76.dp)
                        .height(slot)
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
                ) {
                    Spacer(Modifier.height(14.dp))
                    Icon(tab.icon, contentDescription = null, tint = icon, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.height(12.dp))
                    Text(tab.label, color = label, style = MaterialTheme.typography.labelSmall, fontSize = 11.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                }
            }
        }
    }
}
