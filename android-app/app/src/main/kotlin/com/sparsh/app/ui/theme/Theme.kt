package com.sparsh.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sparsh.app.R

/**
 * Editorial pairing inspired by Oura Ring v4, Withings, and Function Health:
 * - Instrument Serif for calm, authoritative display headlines and greetings
 * - Plus Jakarta Sans (variable 400–800) with tabular numerals for UI & biometrics
 */
val SparshSerifFamily: FontFamily = FontFamily(
    Font(resId = R.font.instrument_serif, weight = FontWeight.Normal)
)

@OptIn(ExperimentalTextApi::class)
val SparshSansFamily: FontFamily = FontFamily(
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400))
    ),
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500))
    ),
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600))
    ),
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700))
    ),
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.ExtraBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(800))
    )
)

@Immutable
data class SparshColors(
    val bg: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val border: Color,
    val borderStrong: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val heroStart: Color,
    val heroMid: Color,
    val heroEnd: Color,
    val heroSurface: Color,
    val heroText: Color,
    val heroTextMuted: Color,
    val emerald: Color,
    val emeraldSoft: Color,
    val amber: Color,
    val amberSoft: Color,
    val coral: Color,
    val coralSoft: Color,
    val indigo: Color,
    val indigoSoft: Color,
    val accent: Color,
    val accentSoft: Color,
    val track: Color,
    val shadow: Color,
    val isDark: Boolean
) {
    /** Sculpted obsidian-navy hardware instrument gradient (used selectively on hero cards). */
    fun heroGradient(): Brush = Brush.linearGradient(
        colors = listOf(heroStart, heroMid, heroEnd)
    )

    fun heroVerticalGradient(): Brush = Brush.verticalGradient(
        colors = listOf(heroStart, heroMid, heroEnd)
    )
}

/**
 * Retained strictly for existing contrast-verification test compatibility.
 * The shipped application renders exclusively in Porcelain + Obsidian Light Mode ([DaylightColors]).
 */
val OledColors = SparshColors(
    bg = Color(0xFF05070B),
    surface = Color(0xFF0F141D),
    surfaceAlt = Color(0xFF171F2C),
    border = Color(0xFF253244),
    borderStrong = Color(0xFF334155),
    textPrimary = Color(0xFFF8FAFC),
    textSecondary = Color(0xFF94A3B8),
    textTertiary = Color(0xFF64748B),
    heroStart = Color(0xFF0B1424),
    heroMid = Color(0xFF11203A),
    heroEnd = Color(0xFF162C52),
    heroSurface = Color(0x26FFFFFF),
    heroText = Color(0xFFF8FAFC),
    heroTextMuted = Color(0xFFB7C4D8),
    emerald = Color(0xFF10B981),
    emeraldSoft = Color(0xFF052E1E),
    amber = Color(0xFFF59E0B),
    amberSoft = Color(0xFF2E1E05),
    coral = Color(0xFFF43F5E),
    coralSoft = Color(0xFF330C15),
    indigo = Color(0xFF818CF8),
    indigoSoft = Color(0xFF1E1B4B),
    accent = Color(0xFF22D3EE),
    accentSoft = Color(0xFF062A33),
    track = Color(0xFF1E293B),
    shadow = Color(0x66000000),
    isDark = true
)

/**
 * Editorial Porcelain & Obsidian Light Mode palette:
 * - Quiet porcelain canvas (#F5F6F8) so pure white hairline sheets (#FFFFFF) breathe effortlessly
 * - Deep obsidian-navy instrument slabs (#0B1424 -> #162C52) for precision hero data only
 * - Restrained clinical cobalt, sage-emerald, warm amber, and crimson strictly as data signals
 * - Every primary foreground/background pair verified >= 4.5:1 WCAG contrast
 */
val DaylightColors = SparshColors(
    bg = Color(0xFFF5F6F8),
    surface = Color(0xFFFFFFFF),
    surfaceAlt = Color(0xFFEEEFF2),
    border = Color(0xFFE5E8EE),
    borderStrong = Color(0xFFCFD5DF),
    textPrimary = Color(0xFF0B1220),
    textSecondary = Color(0xFF525E70),
    textTertiary = Color(0xFF7A8494),
    heroStart = Color(0xFF0B1424),
    heroMid = Color(0xFF101E36),
    heroEnd = Color(0xFF172C4F),
    heroSurface = Color(0x1CFFFFFF),
    heroText = Color(0xFFFFFFFF),
    heroTextMuted = Color(0xFFC2CEE0),
    emerald = Color(0xFF067647),
    emeraldSoft = Color(0xFFECF8F2),
    amber = Color(0xFFB54708),
    amberSoft = Color(0xFFFEF5EB),
    coral = Color(0xFFC01048),
    coralSoft = Color(0xFFFDF0F4),
    indigo = Color(0xFF3E47C4),
    indigoSoft = Color(0xFFF0F1FC),
    accent = Color(0xFF175CD3),
    accentSoft = Color(0xFFEEF4FD),
    track = Color(0xFFE6EAF0),
    shadow = Color(0x0D0B1220),
    isDark = false
)

val LocalSparshColors = staticCompositionLocalOf { DaylightColors }

val SparshShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

/**
 * NOTE: Do NOT hardcode `color` inside Typography styles so Compose Material 3
 * LocalContentColor inheritance works automatically inside Buttons, Chips, Tabs, and Surfaces.
 */
private fun sparshTypography(): Typography = Typography(
    displayLarge = TextStyle(
        fontFamily = SparshSansFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 35.sp,
        letterSpacing = (-1.15).sp,
        fontFeatureSettings = "tnum"
    ),
    headlineMedium = TextStyle(
        fontFamily = SparshSerifFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 28.sp,
        lineHeight = 31.sp,
        letterSpacing = (-0.42).sp
    ),
    titleMedium = TextStyle(
        fontFamily = SparshSansFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.5.sp,
        lineHeight = 20.5.sp,
        letterSpacing = (-0.28).sp,
        fontFeatureSettings = "tnum"
    ),
    bodyLarge = TextStyle(
        fontFamily = SparshSansFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.5.sp,
        lineHeight = 21.5.sp,
        letterSpacing = 0.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = SparshSansFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.05.sp
    ),
    labelLarge = TextStyle(
        fontFamily = SparshSansFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.5.sp,
        letterSpacing = (-0.12).sp,
        fontFeatureSettings = "tnum"
    ),
    labelSmall = TextStyle(
        fontFamily = SparshSansFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 15.5.sp,
        letterSpacing = 0.18.sp,
        fontFeatureSettings = "tnum"
    )
)

@Composable
fun SparshTheme(
    @Suppress("UNUSED_PARAMETER") daylight: Boolean = true,
    content: @Composable () -> Unit
) {
    val palette = DaylightColors
    val m3Scheme = lightColorScheme(
        primary = palette.textPrimary,
        onPrimary = Color.White,
        primaryContainer = palette.accentSoft,
        onPrimaryContainer = palette.accent,
        secondary = palette.accent,
        onSecondary = Color.White,
        secondaryContainer = palette.accentSoft,
        onSecondaryContainer = palette.accent,
        tertiary = palette.emerald,
        onTertiary = Color.White,
        tertiaryContainer = palette.emeraldSoft,
        onTertiaryContainer = palette.emerald,
        error = palette.coral,
        onError = Color.White,
        errorContainer = palette.coralSoft,
        onErrorContainer = palette.coral,
        background = palette.bg,
        onBackground = palette.textPrimary,
        surface = palette.surface,
        onSurface = palette.textPrimary,
        surfaceVariant = palette.surfaceAlt,
        onSurfaceVariant = palette.textSecondary,
        surfaceContainerLowest = palette.surface,
        surfaceContainerLow = Color(0xFFFAFBFD),
        surfaceContainer = palette.bg,
        surfaceContainerHigh = palette.surfaceAlt,
        surfaceContainerHighest = Color(0xFFE5E8EE),
        outline = palette.borderStrong,
        outlineVariant = palette.border
    )

    CompositionLocalProvider(LocalSparshColors provides palette) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = sparshTypography(),
            shapes = SparshShapes,
            content = content
        )
    }
}
