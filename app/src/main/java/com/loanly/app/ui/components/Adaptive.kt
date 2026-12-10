package com.loanly.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How wide the window is, in the Material breakpoints: phones (and folded foldables) are
 * COMPACT; unfolded book-style foldables, small tablets and phones on their side are MEDIUM or
 * EXPANDED.
 */
enum class WidthClass { COMPACT, MEDIUM, EXPANDED }

@Composable
fun widthClass(): WidthClass {
    val w = LocalConfiguration.current.screenWidthDp
    return when {
        w >= 840 -> WidthClass.EXPANDED
        w >= 600 -> WidthClass.MEDIUM
        else -> WidthClass.COMPACT
    }
}

/** True on windows short enough that a bottom bar would eat the page, such as a phone on its side. */
@Composable
fun isShortWindow(): Boolean = LocalConfiguration.current.screenHeightDp < 480

/** Lists and forms read best at about this width; wider, they're centred. */
val ReadableWidth: Dp = 720.dp

/** Home's two columns together. */
val WideWidth: Dp = 1120.dp

/** Space the side rail takes on wide windows; tab screens are given it as start padding. */
val LocalRailPadding = compositionLocalOf { 0.dp }

/** Horizontal room either side of a column of at most [max] in a space [available] wide. */
fun sideGap(available: Dp, max: Dp): Dp = ((available - max) / 2).coerceAtLeast(0.dp)

/**
 * Two columns side by side when [wide], else one after the other. Both columns space their
 * tiles like the rest of the bento grid.
 */
@Composable
fun Panes(wide: Boolean, left: @Composable ColumnScope.() -> Unit, right: @Composable ColumnScope.() -> Unit) {
    if (wide) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), content = left)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), content = right)
        }
    } else {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            left()
            right()
        }
    }
}
