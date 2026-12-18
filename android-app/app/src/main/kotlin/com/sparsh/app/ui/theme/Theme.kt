package com.sparsh.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

@Immutable
data class SparshColors(
    val bg: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val emerald: Color,
    val amber: Color,
    val coral: Color,
    val accent: Color,
    val isDark: Boolean
)

val OledColors = SparshColors(
    bg = Color(0xFF05070B),
    surface = Color(0xFF0F141D),
    surfaceAlt = Color(0xFF171F2C),
    border = Color(0xFF253244),
    textPrimary = Color(0xFFF8FAFC),
    textSecondary = Color(0xFF94A3B8),
    emerald = Color(0xFF10B981),
    amber = Color(0xFFF59E0B),
    coral = Color(0xFFF43F5E),
    accent = Color(0xFF22D3EE),
    isDark = true
)

val DaylightColors = SparshColors(
    bg = Color(0xFFFFFFFF),
    surface = Color(0xFFF4F7FA),
    surfaceAlt = Color(0xFFE6EDF5),
    border = Color(0xFFCBD5E1),
    textPrimary = Color(0xFF0B1220),
    textSecondary = Color(0xFF475569),
    emerald = Color(0xFF047857),
    amber = Color(0xFFB45309),
    coral = Color(0xFFB91C1C),
    accent = Color(0xFF0E7490),
    isDark = false
)

val LocalSparshColors = staticCompositionLocalOf { OledColors }

private fun sparshTypography(textColor: Color): Typography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum",
        color = textColor
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontFeatureSettings = "tnum",
        color = textColor
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        fontFeatureSettings = "tnum",
        color = textColor
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 23.sp,
        color = textColor
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = textColor
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum",
        color = textColor
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontFeatureSettings = "tnum",
        color = textColor
    )
)

@Composable
fun SparshTheme(
    daylight: Boolean,
    content: @Composable () -> Unit
) {
    val palette = if (daylight) DaylightColors else OledColors
    val m3Scheme = if (daylight) {
        lightColorScheme(
            primary = palette.accent,
            secondary = palette.emerald,
            error = palette.coral,
            background = palette.bg,
            surface = palette.surface,
            surfaceVariant = palette.surfaceAlt,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            outline = palette.border
        )
    } else {
        darkColorScheme(
            primary = palette.accent,
            secondary = palette.emerald,
            error = palette.coral,
            background = palette.bg,
            surface = palette.surface,
            surfaceVariant = palette.surfaceAlt,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            outline = palette.border
        )
    }

    CompositionLocalProvider(LocalSparshColors provides palette) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = sparshTypography(palette.textPrimary),
            content = content
        )
    }
}
