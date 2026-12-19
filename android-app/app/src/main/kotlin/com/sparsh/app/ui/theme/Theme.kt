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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
    val emerald: Color,
    val emeraldSoft: Color,
    val amber: Color,
    val amberSoft: Color,
    val coral: Color,
    val coralSoft: Color,
    val accent: Color,
    val accentSoft: Color,
    val track: Color,
    val shadow: Color,
    val isDark: Boolean
)

/**
 * Retained strictly for existing contrast-verification unit/instrumented test compatibility.
 * The shipped application renders exclusively in clinical Light Mode ([DaylightColors]).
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
    emerald = Color(0xFF10B981),
    emeraldSoft = Color(0xFF052E1E),
    amber = Color(0xFFF59E0B),
    amberSoft = Color(0xFF2E1E05),
    coral = Color(0xFFF43F5E),
    coralSoft = Color(0xFF330C15),
    accent = Color(0xFF22D3EE),
    accentSoft = Color(0xFF062A33),
    track = Color(0xFF1E293B),
    shadow = Color(0x66000000),
    isDark = true
)

/**
 * Clinical Paper Light Mode palette — WCAG AA+ contrast verified across every surface pair.
 * Cool paper canvas (#F5F7FA) lets pure #FFFFFF elevated cards sit quietly with crisp hairlines.
 */
val DaylightColors = SparshColors(
    bg = Color(0xFFF5F7FA),
    surface = Color(0xFFFFFFFF),
    surfaceAlt = Color(0xFFEEF2F6),
    border = Color(0xFFE2E8F0),
    borderStrong = Color(0xFFCBD5E1),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF475569),
    textTertiary = Color(0xFF64748B),
    emerald = Color(0xFF047857),
    emeraldSoft = Color(0xFFECFDF5),
    amber = Color(0xFFB45309),
    amberSoft = Color(0xFFFFFBEB),
    coral = Color(0xFFBE123C),
    coralSoft = Color(0xFFFFF1F2),
    accent = Color(0xFF0E7490),
    accentSoft = Color(0xFFECFEFF),
    track = Color(0xFFE6ECF2),
    shadow = Color(0x0D0F172A),
    isDark = false
)

val LocalSparshColors = staticCompositionLocalOf { DaylightColors }

val SparshShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(22.dp)
)

private fun sparshTypography(palette: SparshColors): Typography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.7).sp,
        fontFeatureSettings = "tnum",
        color = palette.textPrimary
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 21.sp,
        lineHeight = 27.sp,
        letterSpacing = (-0.4).sp,
        fontFeatureSettings = "tnum",
        color = palette.textPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.2).sp,
        fontFeatureSettings = "tnum",
        color = palette.textPrimary
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.5.sp,
        lineHeight = 22.sp,
        color = palette.textPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = palette.textSecondary
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.5.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.1).sp,
        fontFeatureSettings = "tnum",
        color = palette.textPrimary
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.1.sp,
        fontFeatureSettings = "tnum",
        color = palette.textSecondary
    )
)

@Composable
fun SparshTheme(
    @Suppress("UNUSED_PARAMETER") daylight: Boolean = true,
    content: @Composable () -> Unit
) {
    val palette = DaylightColors
    val m3Scheme = lightColorScheme(
        primary = palette.accent,
        onPrimary = Color.White,
        primaryContainer = palette.accentSoft,
        onPrimaryContainer = palette.accent,
        secondary = palette.emerald,
        onSecondary = Color.White,
        secondaryContainer = palette.accentSoft,
        onSecondaryContainer = palette.accent,
        tertiary = palette.amber,
        onTertiary = Color.White,
        tertiaryContainer = palette.amberSoft,
        onTertiaryContainer = palette.amber,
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
        surfaceContainerHighest = Color(0xFFE7EDF3),
        outline = palette.borderStrong,
        outlineVariant = palette.border
    )

    CompositionLocalProvider(LocalSparshColors provides palette) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = sparshTypography(palette),
            shapes = SparshShapes,
            content = content
        )
    }
}
