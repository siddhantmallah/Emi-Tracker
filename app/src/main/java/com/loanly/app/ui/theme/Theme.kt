package com.loanly.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.loanly.app.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.loanly.app.data.ThemeMode

/** Status colours that read well on both light and dark surfaces. */
object Semantic {
    val Good = Color(0xFF15803D)
    val Warn = Color(0xFFC2410C)
    val Bad = Color(0xFFDC2626)
    val Info = Color(0xFF4F46E5)
}

/** Money-flow colours used by charts and legends. */
object FlowColors {
    val Emi = Color(0xFFFF7A59)
    val Needs = Color(0xFF7C6CF2)
    val Wants = Color(0xFFF5B83D)
    val Savings = Color(0xFF38BDF8)
    val Free = Color(0xFF9BCB12)
}

/** The Kinetic Bento palette: ink and bone with a lime signal, lavender and coral accents. */
object Bento {
    val Ink = Color(0xFF12130F)
    val Bone = Color(0xFFF2F1EC)
    val Sand = Color(0xFFE3E1D8)
    val Lime = Color(0xFFC6F432)
    val LimeDeep = Color(0xFFB2DE22)
    val Lavender = Color(0xFFD9D2FF)
    val Coral = Color(0xFFFF7A59)
    val CoralDeep = Color(0xFFF2643F)
    val Amber = Color(0xFFF5B83D)
    val AmberDeep = Color(0xFFE8A522)
    val Muted = Color(0xFF5B5C55)
}

/** Soft fills for category, loan and income icons. Ink glyphs sit on all of them. */
object Pastel {
    val Lime = Color(0xFFD7F86E)
    val Lavender = Color(0xFFD9D2FF)
    val Peach = Color(0xFFFFCBB8)
    val Sky = Color(0xFFBFE3FF)
    val Butter = Color(0xFFFFE58F)
    val Mint = Color(0xFFBEF0D3)
    val Rose = Color(0xFFFFC8E1)
    val Sand = Color(0xFFE3E1D8)

    private val cycle = listOf(Lime, Lavender, Peach, Sky, Butter, Mint, Rose)

    /** The same soft fill every time for the same name. */
    fun forKey(key: String): Color = cycle[(key.hashCode() and 0x7fffffff) % cycle.size]
}

private val LightColors = lightColorScheme(
    primary = Bento.Ink,
    onPrimary = Bento.Lime,
    primaryContainer = Bento.Lime,
    onPrimaryContainer = Bento.Ink,
    secondary = Color(0xFF4F46B8),
    onSecondary = Color.White,
    secondaryContainer = Bento.Lavender,
    onSecondaryContainer = Color(0xFF1E1A4D),
    tertiary = Color(0xFFB4401C),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFD9CC),
    onTertiaryContainer = Color(0xFF3A0E00),
    background = Bento.Bone,
    onBackground = Bento.Ink,
    surface = Bento.Bone,
    onSurface = Bento.Ink,
    surfaceVariant = Bento.Sand,
    onSurfaceVariant = Bento.Muted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFEAE8E0),
    surfaceContainerHigh = Bento.Sand,
    surfaceContainerHighest = Color(0xFFD8D6CB),
    outline = Color(0xFF8A8B80),
    outlineVariant = Color(0xFFD3D1C6),
)

private val DarkColors = darkColorScheme(
    primary = Bento.Lime,
    onPrimary = Bento.Ink,
    primaryContainer = Color(0xFF3B4A0E),
    onPrimaryContainer = Color(0xFFE4FF9E),
    secondary = Color(0xFFC4BBFF),
    onSecondary = Color(0xFF221C5C),
    secondaryContainer = Color(0xFF35306A),
    onSecondaryContainer = Color(0xFFE6E0FF),
    tertiary = Color(0xFFFF9F80),
    onTertiary = Color(0xFF4A1200),
    tertiaryContainer = Color(0xFF6B2710),
    onTertiaryContainer = Color(0xFFFFDBCF),
    background = Color(0xFF0E0F0B),
    onBackground = Color(0xFFEDEBE3),
    surface = Color(0xFF0E0F0B),
    onSurface = Color(0xFFEDEBE3),
    surfaceVariant = Color(0xFF2A2B24),
    onSurfaceVariant = Color(0xFFB4B3A8),
    // Tiles sit above the ground in dark mode too, so even the lowest container is lighter than it.
    surfaceContainerLowest = Color(0xFF1C1D17),
    surfaceContainerLow = Color(0xFF1A1B16),
    surfaceContainer = Color(0xFF1E1F19),
    surfaceContainerHigh = Color(0xFF26271F),
    surfaceContainerHighest = Color(0xFF31322A),
    outline = Color(0xFF8E8D82),
    outlineVariant = Color(0xFF3A3B33),
)

/**
 * Surface tokens. The bento look uses opaque tiles on a bone (or near-black) ground; the
 * names stay from the earlier glass theme so every screen keeps working.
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
    /** The hero tile: ink in light mode, lime-on-black in dark mode. */
    val heroColor: Color,
    val heroAccent: Color,
    val heroMuted: Color,
)

val LocalGlass = staticCompositionLocalOf { glassTokens(LightColors, isDark = false) }

private fun glassTokens(c: ColorScheme, isDark: Boolean): GlassTokens {
    val heroColor = if (isDark) Color(0xFF1C1D17) else Bento.Ink
    return GlassTokens(
        isDark = isDark,
        card = c.surfaceContainerLow,
        cardStrong = c.surfaceContainerLowest,
        edge = Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)),
        bar = c.background,
        blobs = emptyList(),
        hero = Brush.linearGradient(listOf(heroColor, heroColor)),
        onHero = Bento.Bone,
        heroColor = heroColor,
        heroAccent = Bento.Lime,
        heroMuted = Color(0xFFA9AA9F),
    )
}

private val Tight = (-0.5).sp

/**
 * Space Grotesk for anything that's a heading, a label or a number: squared, technical figures.
 * It's a variable font, so each weight is an instance of the one file.
 */
@OptIn(ExperimentalTextApi::class)
val Grotesk = FontFamily(
    listOf(400, 500, 600, 700).map { w ->
        Font(R.font.space_grotesk, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    },
)

/** Instrument Sans for reading: body copy and descriptions. */
val Instrument = FontFamily(
    Font(R.font.instrument_sans_400, FontWeight.Normal),
    Font(R.font.instrument_sans_500, FontWeight.Medium),
    Font(R.font.instrument_sans_600, FontWeight.SemiBold),
    Font(R.font.instrument_sans_700, FontWeight.Bold),
)

private val BentoType = Typography().let { t ->
    fun TextStyle.g(weight: FontWeight, track: Float = 0f) = copy(fontFamily = Grotesk, fontWeight = weight, letterSpacing = track.sp)
    Typography(
        displayLarge = t.displayLarge.g(FontWeight.Bold, -2.4f),
        displayMedium = t.displayMedium.g(FontWeight.Bold, -1.8f),
        displaySmall = t.displaySmall.g(FontWeight.Bold, -1.4f),
        headlineLarge = t.headlineLarge.g(FontWeight.Bold, -1.1f),
        headlineMedium = t.headlineMedium.g(FontWeight.Bold, -0.9f),
        headlineSmall = t.headlineSmall.g(FontWeight.Bold, -0.6f),
        titleLarge = t.titleLarge.g(FontWeight.Bold, -0.4f),
        titleMedium = t.titleMedium.g(FontWeight.SemiBold, -0.2f),
        titleSmall = t.titleSmall.g(FontWeight.SemiBold),
        bodyLarge = t.bodyLarge.copy(fontFamily = Instrument),
        bodyMedium = t.bodyMedium.copy(fontFamily = Instrument),
        bodySmall = t.bodySmall.copy(fontFamily = Instrument),
        labelLarge = t.labelLarge.g(FontWeight.SemiBold, 0.1f),
        labelMedium = t.labelMedium.g(FontWeight.Medium, 0.2f),
        labelSmall = t.labelSmall.g(FontWeight.Medium, 0.3f),
    )
}

/** The hero number style: huge, black weight, tight tracking. */
val HeroNumber = TextStyle(fontFamily = Grotesk, fontSize = 46.sp, lineHeight = 50.sp, fontWeight = FontWeight.Bold, letterSpacing = (-2).sp)

private val BentoShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun LoanlyTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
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
        MaterialTheme(colorScheme = colors, typography = BentoType, shapes = BentoShapes, content = content)
    }
}
