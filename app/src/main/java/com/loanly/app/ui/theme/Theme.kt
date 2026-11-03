package com.loanly.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.loanly.app.data.ThemeMode

/** Status colours that read well on both light and dark surfaces. */
object Semantic {
    val Good = Color(0xFF16A34A)
    val Warn = Color(0xFFD97706)
    val Bad = Color(0xFFDC2626)
    val Info = Color(0xFF2563EB)
}

/** Money-flow colours used by the donut and legends. */
object FlowColors {
    val Emi = Color(0xFFE11D48)
    val Needs = Color(0xFF4F46E5)
    val Wants = Color(0xFFF59E0B)
    val Savings = Color(0xFF0EA5E9)
    val Free = Color(0xFF16A34A)
}

private val LightColors = lightColorScheme(
    primary = Color(0xFF0E7C66),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB8F0DF),
    onPrimaryContainer = Color(0xFF00201A),
    secondary = Color(0xFF3F51B5),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDE1FF),
    onSecondaryContainer = Color(0xFF001257),
    tertiary = Color(0xFFB45309),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDDB8),
    onTertiaryContainer = Color(0xFF2C1600),
    background = Color(0xFFF5F8F7),
    onBackground = Color(0xFF171D1B),
    surface = Color(0xFFF5F8F7),
    onSurface = Color(0xFF171D1B),
    surfaceVariant = Color(0xFFDBE5E0),
    onSurfaceVariant = Color(0xFF4A5450),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFEDF2F0),
    surfaceContainerHigh = Color(0xFFE6ECEA),
    surfaceContainerHighest = Color(0xFFDFE6E3),
    outline = Color(0xFF6F7975),
    outlineVariant = Color(0xFFD3DCD8),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF6DDBBE),
    onPrimary = Color(0xFF00382D),
    primaryContainer = Color(0xFF005142),
    onPrimaryContainer = Color(0xFFB8F0DF),
    secondary = Color(0xFFB9C3FF),
    onSecondary = Color(0xFF08218A),
    secondaryContainer = Color(0xFF2A3BA1),
    onSecondaryContainer = Color(0xFFDDE1FF),
    tertiary = Color(0xFFFFB86E),
    onTertiary = Color(0xFF4A2800),
    tertiaryContainer = Color(0xFF6A3B00),
    onTertiaryContainer = Color(0xFFFFDDB8),
    background = Color(0xFF0F1513),
    onBackground = Color(0xFFDEE4E1),
    surface = Color(0xFF0F1513),
    onSurface = Color(0xFFDEE4E1),
    surfaceVariant = Color(0xFF3F4945),
    onSurfaceVariant = Color(0xFFBFC9C4),
    surfaceContainerLowest = Color(0xFF0A0F0E),
    surfaceContainerLow = Color(0xFF1A201E),
    surfaceContainer = Color(0xFF1E2422),
    surfaceContainerHigh = Color(0xFF282E2C),
    surfaceContainerHighest = Color(0xFF333937),
    outline = Color(0xFF89938F),
    outlineVariant = Color(0xFF3F4945),
)

/**
 * Glass surfaces: translucent cards with a light edge, over a soft colour backdrop.
 * Values differ between light and dark so text keeps its contrast.
 */
data class GlassTokens(
    val isDark: Boolean,
    val card: Color,
    val cardStrong: Color,
    val edge: Brush,
    val bar: Color,
    val blobs: List<Color>,
    val hero: Brush,
    val onHero: Color,
)

val LocalGlass = staticCompositionLocalOf { glassTokens(LightColors, isDark = false) }

private fun glassTokens(c: ColorScheme, isDark: Boolean) = GlassTokens(
    isDark = isDark,
    card = c.surface.copy(alpha = if (isDark) 0.55f else 0.62f),
    cardStrong = c.surface.copy(alpha = if (isDark) 0.75f else 0.82f),
    edge = Brush.verticalGradient(
        if (isDark) listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.04f))
        else listOf(Color.White.copy(alpha = 0.9f), Color.White.copy(alpha = 0.35f)),
    ),
    bar = c.surface.copy(alpha = if (isDark) 0.6f else 0.7f),
    blobs = listOf(c.primary, c.tertiary, c.secondary).map { it.copy(alpha = if (isDark) 0.28f else 0.32f) },
    hero = Brush.linearGradient(
        if (isDark) listOf(c.primaryContainer, c.tertiaryContainer) else listOf(c.primary, c.tertiary),
    ),
    onHero = if (isDark) c.onPrimaryContainer else c.onPrimary,
)

@Composable
fun LoanlyTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val context = LocalContext.current
    val colors = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        isDark -> DarkColors
        else -> LightColors
    }
    CompositionLocalProvider(LocalGlass provides glassTokens(colors, isDark)) {
        MaterialTheme(colorScheme = colors, content = content)
    }
}
