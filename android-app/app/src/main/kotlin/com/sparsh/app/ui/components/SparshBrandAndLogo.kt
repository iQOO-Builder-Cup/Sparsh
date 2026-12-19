package com.sparsh.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sparsh.app.R
import com.sparsh.app.ui.common.rememberReducedMotion
import com.sparsh.app.ui.common.rememberSparshHaptics
import com.sparsh.app.ui.common.tactilePressScale
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.app.ui.theme.SparshSerifFamily
import kotlin.math.abs

/**
 * Minimalist precision biometric mark matching the obsidian adaptive launcher icon:
 * dual resonance brackets, crisp damped sine pulse, and single sage-emerald live dot.
 */
@Composable
fun SparshBrandLogo(
    size: Dp = 32.dp,
    onLight: Boolean = true,
    animated: Boolean = false,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    val reducedMotion = rememberReducedMotion()
    val pulseFrac = if (animated && !reducedMotion) {
        val inf = rememberInfiniteTransition(label = "sparsh_logo_pulse")
        val p by inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "logo_wave"
        )
        p
    } else {
        0f
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.27f))
            .background(
                if (onLight) {
                    Brush.linearGradient(listOf(c.heroStart, c.heroMid, c.heroEnd))
                } else {
                    Brush.linearGradient(listOf(Color(0x28FFFFFF), Color(0x14FFFFFF)))
                }
            )
            .border(
                width = 0.75.dp,
                color = if (onLight) Color(0x240B1220) else Color(0x38FFFFFF),
                shape = RoundedCornerShape(size * 0.27f)
            )
    ) {
        Canvas(modifier = Modifier.size(size * 0.76f)) {
            val w = this.size.width
            val h = this.size.height
            val cx = w / 2f
            val cy = h / 2f

            if (animated && !reducedMotion) {
                drawCircle(
                    color = Color(0xFF34D399).copy(alpha = (1f - pulseFrac) * 0.35f),
                    radius = w * (0.20f + pulseFrac * 0.28f),
                    center = Offset(cx, cy),
                    style = Stroke(width = w * 0.04f)
                )
            }

            // Minimal left/right resonance arcs
            drawArc(
                color = Color(0x88FFFFFF),
                startAngle = 142f,
                sweepAngle = 76f,
                useCenter = false,
                topLeft = Offset(cx - w * 0.40f, cy - h * 0.40f),
                size = Size(w * 0.80f, h * 0.80f),
                style = Stroke(width = w * 0.055f, cap = StrokeCap.Round)
            )
            drawArc(
                color = Color(0x88FFFFFF),
                startAngle = -38f,
                sweepAngle = 76f,
                useCenter = false,
                topLeft = Offset(cx - w * 0.40f, cy - h * 0.40f),
                size = Size(w * 0.80f, h * 0.80f),
                style = Stroke(width = w * 0.055f, cap = StrokeCap.Round)
            )

            // Crisp single-stroke damped tactile waveform
            val wave = Path().apply {
                moveTo(cx - w * 0.31f, cy)
                cubicTo(cx - w * 0.21f, cy, cx - w * 0.18f, cy - h * 0.18f, cx - w * 0.11f, cy - h * 0.18f)
                cubicTo(cx - w * 0.05f, cy - h * 0.18f, cx - w * 0.03f, cy + h * 0.24f, cx + w * 0.02f, cy + h * 0.24f)
                cubicTo(cx + w * 0.08f, cy + h * 0.24f, cx + w * 0.11f, cy - h * 0.14f, cx + w * 0.17f, cy - h * 0.14f)
                cubicTo(cx + w * 0.22f, cy - h * 0.14f, cx + w * 0.24f, cy, cx + w * 0.31f, cy)
            }
            drawPath(
                wave,
                color = Color.White,
                style = Stroke(width = w * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Tiny sage-emerald offline calibration dot
            drawCircle(
                color = Color(0xFF34D399),
                radius = w * 0.075f,
                center = Offset(cx + w * 0.28f, cy - h * 0.28f)
            )
        }
    }
}

/**
 * Clean porcelain editorial navigation bar inspired by Apple Health, Oura Ring v4, and One Medical.
 * Eliminates the heavy blue header block while preserving 1-tap EN/हिं and HUD access.
 */
@Composable
fun EditorialTopBar(
    title: String,
    subtitle: String? = null,
    lang: String,
    onToggleLang: (() -> Unit)? = null,
    onOpenHud: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    showBrandLogo: Boolean = false,
    showDivider: Boolean = false,
    scrolledFraction: Float = 0f,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    val haptics = rememberSparshHaptics()
    val edgeAlpha = scrolledFraction.coerceIn(0f, 1f)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(if (edgeAlpha > 0.01f) Color(0xF0F5F6F8) else c.bg)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                val src = remember { MutableInteractionSource() }
                Surface(
                    shape = CircleShape,
                    color = c.surface,
                    border = BorderStroke(0.75.dp, c.border),
                    modifier = Modifier
                        .size(38.dp)
                        .tactilePressScale(src)
                        .clip(CircleShape)
                        .clickable(interactionSource = src, indication = null) {
                            haptics.select()
                            onBack()
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = c.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
            } else if (showBrandLogo) {
                SparshBrandLogo(size = 32.dp, onLight = true, animated = false)
                Spacer(modifier = Modifier.width(10.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = if (showBrandLogo) {
                        MaterialTheme.typography.titleMedium.copy(
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.42).sp
                        )
                    } else {
                        MaterialTheme.typography.titleMedium.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.3).sp
                        )
                    },
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() }
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = c.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (onToggleLang != null) {
                val langSrc = remember { MutableInteractionSource() }
                Surface(
                    shape = RoundedCornerShape(99.dp),
                    color = c.surface,
                    border = BorderStroke(0.75.dp, c.border),
                    modifier = Modifier
                        .tactilePressScale(langSrc)
                        .clip(RoundedCornerShape(99.dp))
                        .clickable(interactionSource = langSrc, indication = null) {
                            haptics.tick()
                            onToggleLang()
                        }
                ) {
                    Text(
                        text = if (lang == "hi") "हिं/EN" else "EN/हिं",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = c.textPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
            }

            if (onOpenHud != null) {
                val hudSrc = remember { MutableInteractionSource() }
                Surface(
                    shape = RoundedCornerShape(99.dp),
                    color = c.surface,
                    border = BorderStroke(0.75.dp, c.border),
                    modifier = Modifier
                        .tactilePressScale(hudSrc)
                        .clip(RoundedCornerShape(99.dp))
                        .clickable(interactionSource = hudSrc, indication = null) {
                            haptics.select()
                            onOpenHud()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Bolt,
                            contentDescription = stringResource(R.string.cd_open_hud),
                            tint = c.accent,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "HUD",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = c.textPrimary
                        )
                    }
                }
            }
        }
        val lineAlpha = if (showDivider) 1f else edgeAlpha
        if (lineAlpha > 0.01f) {
            HorizontalDivider(thickness = 0.75.dp, color = c.border.copy(alpha = lineAlpha))
        }
    }
}

/**
 * Editorial serif display header block placed under [EditorialTopBar] (Oura v4 / Function Health pattern).
 */
@Composable
fun EditorialScreenTitle(
    kicker: String? = null,
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (!kicker.isNullOrBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(c.emerald)
                )
                Text(
                    text = kicker,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.3.sp
                    ),
                    color = c.textSecondary
                )
            }
        }
        Text(
            text = title,
            fontFamily = SparshSerifFamily,
            fontSize = 34.sp,
            lineHeight = 38.sp,
            letterSpacing = (-0.4).sp,
            color = c.textPrimary
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = c.textSecondary
            )
        }
    }
}

/**
 * Sculpted deep obsidian-navy hardware instrument card used selectively (one per screen)
 * to anchor flagship metrics against the quiet porcelain canvas.
 */
@Composable
fun ObsidianInstrumentCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    @DrawableRes backdropRes: Int? = null,
    backdropAlpha: Float = 0.62f,
    backdropParallaxPx: Float = 0f,
    content: @Composable BoxScope.() -> Unit
) {
    val c = LocalSparshColors.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cornerRadius))
            .background(c.heroGradient())
            .border(
                width = 0.9.dp,
                brush = Brush.verticalGradient(
                    0f to Color(0x42FFFFFF),
                    0.38f to Color(0x18FFFFFF),
                    1f to Color(0x0AFFFFFF)
                ),
                shape = RoundedCornerShape(cornerRadius)
            )
    ) {
        if (backdropRes != null) {
            Image(
                painter = painterResource(backdropRes),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.CenterEnd,
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        alpha = backdropAlpha
                        scaleX = 1.06f
                        scaleY = 1.06f
                        translationY = backdropParallaxPx.coerceIn(-24f, 24f)
                    }
            )
            // Soft obsidian fade mask on the left keeps display numerals razor-sharp while letting the right-side studio render shine
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            0f to Color(0xEB060F18),
                            0.38f to Color(0xA6060F18),
                            0.66f to Color(0x16060F18),
                            1f to Color(0x04060F18)
                        )
                    )
            )
        }
        Canvas(modifier = Modifier.matchParentSize()) {
            // Optical sapphire-glass corner sheen + subtle bottom-left ambient rim
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x283B82F6), Color.Transparent),
                    center = Offset(size.width * 0.90f, size.height * 0.05f),
                    radius = size.width * 0.72f
                ),
                radius = size.width * 0.72f,
                center = Offset(size.width * 0.90f, size.height * 0.05f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x1434D399), Color.Transparent),
                    center = Offset(size.width * 0.08f, size.height * 0.95f),
                    radius = size.width * 0.48f
                ),
                radius = size.width * 0.48f,
                center = Offset(size.width * 0.08f, size.height * 0.95f)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            content = content
        )
    }
}

/**
 * Clean hairline white surface (zero heavy elevation stacking).
 */
@Composable
fun HairlineSheet(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    backgroundColor: Color = LocalSparshColors.current.surface,
    borderColor: Color = LocalSparshColors.current.border,
    contentPaddingDp: Dp = 16.dp,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = backgroundColor,
        border = BorderStroke(0.8.dp, borderColor),
        shadowElevation = 0.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.padding(contentPaddingDp)) {
            content()
        }
    }
}

/**
 * Backwards-compatible hero alias now routed to a refined compact obsidian instrument header.
 */
@Composable
fun SparshCurvedHeroHeader(
    modifier: Modifier = Modifier,
    bottomCornerRadius: Dp = 24.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val c = LocalSparshColors.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(c.bg)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        ObsidianInstrumentCard(cornerRadius = bottomCornerRadius, content = content)
    }
}

/**
 * Backwards-compatible transparent top row for legacy call sites inside obsidian cards.
 */
@Composable
fun HeroTopActionRow(
    title: String,
    subtitle: String? = null,
    lang: String,
    onToggleLang: (() -> Unit)? = null,
    onOpenHud: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    showBrandLogo: Boolean = false,
    showOfflineBadge: Boolean = true
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            val src = remember { MutableInteractionSource() }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color(0x1FFFFFFF))
                    .tactilePressScale(src)
                    .clickable(interactionSource = src, indication = null, onClick = onBack)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
        } else if (showBrandLogo) {
            SparshBrandLogo(size = 32.dp, onLight = false, animated = false)
            Spacer(modifier = Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() }
            )
            if (!subtitle.isNullOrBlank() || showOfflineBadge) {
                Text(
                    text = listOfNotNull(if (showOfflineBadge) "Offline · 0 B" else null, subtitle).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = Color(0xFFC2CEE0),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (onToggleLang != null) {
            val langSrc = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0x1FFFFFFF))
                    .tactilePressScale(langSrc)
                    .clickable(interactionSource = langSrc, indication = null, onClick = onToggleLang)
                    .padding(horizontal = 9.dp, vertical = 5.dp)
            ) {
                Text(
                    text = if (lang == "hi") "हिं/EN" else "EN/हिं",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
        }
        if (onOpenHud != null) {
            val hudSrc = remember { MutableInteractionSource() }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0x22FFFFFF))
                    .tactilePressScale(hudSrc)
                    .clickable(interactionSource = hudSrc, indication = null, onClick = onOpenHud)
                    .padding(horizontal = 9.dp, vertical = 5.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Bolt,
                    contentDescription = stringResource(R.string.cd_open_hud),
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(2.dp))
                Text(text = "HUD", style = MaterialTheme.typography.labelSmall, color = Color.White)
            }
        }
    }
}

@Composable
fun SparshAvatarBadge(
    name: String,
    size: Dp = 32.dp,
    borderColor: Color = LocalSparshColors.current.border,
    modifier: Modifier = Modifier
) {
    val initials = remember(name) {
        val parts = name.replace("·", " ").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        when {
            parts.size >= 2 -> "${parts[0].first().uppercaseChar()}${parts[1].first().uppercaseChar()}"
            parts.isNotEmpty() -> parts[0].take(2).uppercase()
            else -> "SP"
        }
    }
    val palette = listOf(
        Color(0xFF0B1220) to Color(0xFFECEFF3),
        Color(0xFF175CD3) to Color(0xFFEEF4FD),
        Color(0xFF067647) to Color(0xFFECF8F2),
        Color(0xFF3E47C4) to Color(0xFFF0F1FC),
        Color(0xFFB54708) to Color(0xFFFEF5EB)
    )
    val (fg, bg) = palette[abs(name.hashCode()) % palette.size]

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .border(width = 1.dp, color = borderColor, shape = CircleShape)
    ) {
        Text(
            text = initials,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = (size.value * 0.34f).sp,
                fontWeight = FontWeight.Bold
            ),
            color = fg
        )
    }
}

@Composable
fun SparshStatusPill(
    label: String,
    fgColor: Color,
    bgColor: Color,
    showDot: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        color = bgColor,
        shape = RoundedCornerShape(99.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (showDot) {
                Box(
                    modifier = Modifier
                        .size(5.5.dp)
                        .clip(CircleShape)
                        .background(fgColor)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = fgColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
