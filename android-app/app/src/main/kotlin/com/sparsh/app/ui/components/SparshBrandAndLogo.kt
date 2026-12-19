package com.sparsh.app.ui.components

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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.sparsh.app.ui.common.tactilePressScale
import com.sparsh.app.ui.theme.LocalSparshColors
import kotlin.math.abs

/**
 * Custom vector brand emblem for Sparsh — sensory fingertip pulse drop + concentric
 * vibrotactile resonance rings + emerald offline live indicator.
 */
@Composable
fun SparshBrandLogo(
    size: Dp = 40.dp,
    onLight: Boolean = false,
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
                animation = tween(durationMillis = 2200, easing = LinearEasing),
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
            .clip(RoundedCornerShape(size * 0.28f))
            .background(
                if (onLight) {
                    Brush.linearGradient(listOf(c.heroStart, c.heroMid, c.heroEnd))
                } else {
                    Brush.linearGradient(listOf(Color(0x38FFFFFF), Color(0x1CFFFFFF)))
                }
            )
            .border(
                width = 1.dp,
                color = if (onLight) Color.Transparent else Color(0x40FFFFFF),
                shape = RoundedCornerShape(size * 0.28f)
            )
    ) {
        Canvas(modifier = Modifier.size(size * 0.78f)) {
            val w = this.size.width
            val h = this.size.height
            val cx = w / 2f
            val cy = h / 2f

            if (animated && !reducedMotion) {
                val ringR = w * (0.28f + pulseFrac * 0.22f)
                drawCircle(
                    color = Color.White.copy(alpha = (1f - pulseFrac) * 0.35f),
                    radius = ringR,
                    center = Offset(cx, cy),
                    style = Stroke(width = w * 0.045f)
                )
            }

            // Concentric tactile arc brackets
            drawArc(
                color = Color(0xAAFFFFFF),
                startAngle = 215f,
                sweepAngle = 110f,
                useCenter = false,
                topLeft = Offset(cx - w * 0.39f, cy - h * 0.39f),
                size = Size(w * 0.78f, h * 0.78f),
                style = Stroke(width = w * 0.065f, cap = StrokeCap.Round)
            )
            drawArc(
                color = Color(0xAAFFFFFF),
                startAngle = 35f,
                sweepAngle = 110f,
                useCenter = false,
                topLeft = Offset(cx - w * 0.39f, cy - h * 0.39f),
                size = Size(w * 0.78f, h * 0.78f),
                style = Stroke(width = w * 0.065f, cap = StrokeCap.Round)
            )

            // White pulse drop / fingertip shield
            val drop = Path().apply {
                moveTo(cx, cy - h * 0.28f)
                cubicTo(
                    cx + w * 0.19f, cy - h * 0.28f,
                    cx + w * 0.28f, cy - h * 0.13f,
                    cx + w * 0.28f, cy + h * 0.02f
                )
                cubicTo(
                    cx + w * 0.28f, cy + h * 0.18f,
                    cx + w * 0.14f, cy + h * 0.31f,
                    cx, cy + h * 0.39f
                )
                cubicTo(
                    cx - w * 0.14f, cy + h * 0.31f,
                    cx - w * 0.28f, cy + h * 0.18f,
                    cx - w * 0.28f, cy + h * 0.02f
                )
                cubicTo(
                    cx - w * 0.28f, cy - h * 0.13f,
                    cx - w * 0.19f, cy - h * 0.28f,
                    cx, cy - h * 0.28f
                )
                close()
            }
            drawPath(drop, color = Color.White)

            // Carved cobalt vibrotactile waveform
            val wave = Path().apply {
                moveTo(cx - w * 0.19f, cy + h * 0.03f)
                lineTo(cx - w * 0.10f, cy + h * 0.03f)
                lineTo(cx - w * 0.045f, cy - h * 0.11f)
                lineTo(cx + w * 0.025f, cy + h * 0.16f)
                lineTo(cx + w * 0.085f, cy - h * 0.02f)
                lineTo(cx + w * 0.125f, cy + h * 0.03f)
                lineTo(cx + w * 0.19f, cy + h * 0.03f)
            }
            drawPath(
                wave,
                color = c.heroMid,
                style = Stroke(width = w * 0.068f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Live offline emerald indicator node
            drawCircle(color = Color.White, radius = w * 0.105f, center = Offset(cx + w * 0.31f, cy - h * 0.29f))
            drawCircle(color = Color(0xFF22D39A), radius = w * 0.075f, center = Offset(cx + w * 0.31f, cy - h * 0.29f))
        }
    }
}

/**
 * Signature Royal-Cobalt curved hero container matching our reference medical suite aesthetic.
 * Adds subtle architectural translucent circles so the surface feels crafted, never flat.
 */
@Composable
fun SparshCurvedHeroHeader(
    modifier: Modifier = Modifier,
    bottomCornerRadius: Dp = 30.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val c = LocalSparshColors.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = bottomCornerRadius, bottomEnd = bottomCornerRadius))
            .background(c.heroGradient())
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            drawCircle(
                color = Color(0x16FFFFFF),
                radius = size.width * 0.42f,
                center = Offset(size.width * 0.92f, size.height * 0.08f)
            )
            drawCircle(
                color = Color(0x10FFFFFF),
                radius = size.width * 0.32f,
                center = Offset(size.width * 0.08f, size.height * 0.92f)
            )
            drawCircle(
                color = Color(0x12FFFFFF),
                radius = size.width * 0.52f,
                center = Offset(size.width * 0.5f, size.height * 0.55f),
                style = Stroke(width = 1.5f)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(bottom = 18.dp),
            content = content
        )
    }
}

/**
 * Transparent top navigation bar designed to sit inside [SparshCurvedHeroHeader].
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
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            val src = remember { MutableInteractionSource() }
            IconButton(
                onClick = onBack,
                interactionSource = src,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(0x24FFFFFF))
                    .tactilePressScale(src)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
        } else if (showBrandLogo) {
            SparshBrandLogo(size = 40.dp, onLight = false, animated = true)
            Spacer(modifier = Modifier.width(10.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp
                ),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() }
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (showOfflineBadge) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF4ADE80))
                        )
                        Text(
                            text = "OFFLINE · 0B",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.4.sp
                            ),
                            color = Color(0xFFD1FAE5)
                        )
                    }
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = "·",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0x88FFFFFF)
                        )
                    }
                }
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFD9E8FF),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (onToggleLang != null) {
            val langSrc = remember { MutableInteractionSource() }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0x26FFFFFF),
                border = BorderStroke(1.dp, Color(0x40FFFFFF)),
                modifier = Modifier
                    .tactilePressScale(langSrc)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(interactionSource = langSrc, indication = null, onClick = onToggleLang)
            ) {
                Text(
                    text = if (lang == "hi") "हिं/EN" else "EN/हिं",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp)
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
        }

        if (onOpenHud != null) {
            val hudSrc = remember { MutableInteractionSource() }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0x30FFFFFF),
                border = BorderStroke(1.dp, Color(0x55FFFFFF)),
                modifier = Modifier
                    .tactilePressScale(hudSrc)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(interactionSource = hudSrc, indication = null, onClick = onOpenHud)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Bolt,
                        contentDescription = stringResource(R.string.cd_open_hud),
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "HUD",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                }
            }
        }
    }
}

/**
 * Rounded initials avatar with crisp white perimeter ring (used on overlapping patient cards).
 */
@Composable
fun SparshAvatarBadge(
    name: String,
    size: Dp = 36.dp,
    borderColor: Color = Color.White,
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
        Color(0xFF1B5EC4) to Color(0xFFE8F1FF),
        Color(0xFF057A55) to Color(0xFFE7F9F2),
        Color(0xFF4338CA) to Color(0xFFECEBFF),
        Color(0xFFB45309) to Color(0xFFFFF4E1),
        Color(0xFF0E7490) to Color(0xFFE5F8FC)
    )
    val (fg, bg) = palette[abs(name.hashCode()) % palette.size]

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .border(width = 2.dp, color = borderColor, shape = CircleShape)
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
        border = BorderStroke(1.dp, fgColor.copy(alpha = 0.25f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (showDot) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(fgColor)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = fgColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
