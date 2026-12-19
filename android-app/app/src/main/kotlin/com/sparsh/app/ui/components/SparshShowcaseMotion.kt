package com.sparsh.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.sparsh.app.R
import com.sparsh.app.ui.common.MotionTokens
import com.sparsh.app.ui.common.rememberReducedMotion
import com.sparsh.app.ui.common.rememberSparshHaptics
import com.sparsh.app.ui.common.tactilePressScale
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.app.ui.theme.SparshSerifFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Process-scoped guard so the cold-launch obsidian reveal runs strictly once per session.
 */
object SparshSplashState {
    private val shown = AtomicBoolean(false)
    fun consumeShouldShow(): Boolean = shown.compareAndSet(false, true)
}

/**
 * Full-bleed obsidian cold-launch reveal featuring the chamfered titanium haptic sculpture.
 * Gate: Rare / first-time -> Delight + Explanation.
 * Skips immediately on tap; auto-exits at ~980 ms; honors system reduced-motion setting.
 */
@Composable
fun SparshSplashOverlay(
    visible: Boolean,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!visible) return
    val reducedMotion = rememberReducedMotion()
    var entered by remember { mutableStateOf(reducedMotion) }
    var exiting by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (reducedMotion) {
            delay(260L)
            exiting = true
            delay(140L)
            onFinished()
            return@LaunchedEffect
        }
        entered = true
        delay(720L)
        exiting = true
        delay(200L)
        onFinished()
    }

    val containerAlpha by animateFloatAsState(
        targetValue = if (exiting) 0f else 1f,
        animationSpec = tween(
            durationMillis = if (reducedMotion) 120 else 220,
            easing = MotionTokens.EaseOut
        ),
        label = "splash_exit_alpha"
    )
    val containerScale by animateFloatAsState(
        targetValue = if (exiting && !reducedMotion) 1.035f else 1f,
        animationSpec = tween(220, easing = MotionTokens.EaseOut),
        label = "splash_exit_scale"
    )
    val heroScale by animateFloatAsState(
        targetValue = if (entered || reducedMotion) 1f else 1.07f,
        animationSpec = if (reducedMotion) tween(1) else MotionTokens.fluidSpring(stiffness = 140f),
        label = "splash_hero_zoom"
    )
    val titleAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0.18f,
        animationSpec = tween(if (reducedMotion) 100 else 240, easing = MotionTokens.EaseOut),
        label = "splash_title_alpha"
    )
    val titleOffsetDp by animateFloatAsState(
        targetValue = if (entered || reducedMotion) 0f else 10f,
        animationSpec = if (reducedMotion) tween(1) else MotionTokens.fluidSpring(stiffness = 320f),
        label = "splash_title_y"
    )
    var subEntered by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(Unit) {
        if (!reducedMotion) {
            delay(85L)
            subEntered = true
        }
    }
    val subAlpha by animateFloatAsState(
        targetValue = if (subEntered) 1f else 0f,
        animationSpec = tween(if (reducedMotion) 100 else 300, easing = MotionTokens.EaseOut),
        label = "splash_sub_alpha"
    )
    var badgeEntered by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(Unit) {
        if (!reducedMotion) {
            delay(165L)
            badgeEntered = true
        }
    }
    val badgeAlpha by animateFloatAsState(
        targetValue = if (badgeEntered) 1f else 0f,
        animationSpec = tween(if (reducedMotion) 100 else 280, easing = MotionTokens.EaseOut),
        label = "splash_badge_alpha"
    )
    val waveProgress by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(if (reducedMotion) 1 else 860, easing = MotionTokens.EaseOut),
        label = "splash_wave_prog"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = containerAlpha
                scaleX = containerScale
                scaleY = containerScale
            }
            .background(Color(0xFF070D18))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    if (!exiting) {
                        exiting = true
                        onFinished()
                    }
                }
            )
    ) {
        Image(
            painter = painterResource(R.drawable.sparsh_hero_sculpture),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = heroScale
                    scaleY = heroScale
                    alpha = 0.88f
                }
        )

        // Architectural gradient veil for effortless serif legibility
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color(0xCC070D18),
                        0.38f to Color(0x40070D18),
                        0.68f to Color(0xB8070D18),
                        1f to Color(0xF5070D18)
                    )
                )
        )

        if (!reducedMotion) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val origin = Offset(size.width * 0.72f, size.height * 0.44f)
                val maxR = size.minDimension * 0.78f
                val r = maxR * (0.20f + 0.80f * waveProgress)
                val a = (1f - waveProgress) * 0.32f
                if (a > 0.01f) {
                    drawCircle(
                        color = Color(0xFF6EE7B7).copy(alpha = a),
                        radius = r,
                        center = origin,
                        style = Stroke(width = 1.4.dp.toPx())
                    )
                }
                val r2 = maxR * (0.12f + 0.60f * waveProgress)
                val a2 = (1f - waveProgress) * 0.24f
                if (a2 > 0.01f) {
                    drawCircle(
                        color = Color(0xFF60A5FA).copy(alpha = a2),
                        radius = r2,
                        center = origin,
                        style = Stroke(width = 1.1.dp.toPx())
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 28.dp, vertical = 56.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier.graphicsLayer {
                    alpha = badgeAlpha
                }
            ) {
                Surface(
                    shape = RoundedCornerShape(99.dp),
                    color = Color(0x1E6EE7B7),
                    border = BorderStroke(0.75.dp, Color(0x4D6EE7B7))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF6EE7B7))
                        )
                        Text(
                            text = "OFFLINE · 0 BYTES SENT",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.9.sp
                            ),
                            color = Color(0xFFD1FAE5)
                        )
                    }
                }
            }

            Text(
                text = "Sparsh",
                fontFamily = SparshSerifFamily,
                fontSize = 54.sp,
                lineHeight = 56.sp,
                letterSpacing = (-1.0).sp,
                color = Color.White,
                modifier = Modifier.graphicsLayer {
                    alpha = titleAlpha
                    translationY = titleOffsetDp.dp.toPx()
                }
            )

            Text(
                text = "Precision vibrotactile & postural screener, running wholly inside your pocket.",
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 15.sp,
                    lineHeight = 22.sp
                ),
                color = Color(0xFFC8D5E8),
                modifier = Modifier
                    .fillMaxWidth(0.84f)
                    .graphicsLayer { alpha = subAlpha }
            )
        }
    }
}

/**
 * Interruptible critically damped rolling counter with fixed tabular numerals (`tnum`).
 * Gate: Occasional data arrival -> State indication.
 */
@Composable
fun AnimatedMetricCounter(
    targetValue: Float,
    format: (Float) -> String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val animated by animateFloatAsState(
        targetValue = targetValue,
        animationSpec = if (reducedMotion) tween(1) else MotionTokens.fluidSpring(stiffness = 170f),
        label = "metric_counter"
    )
    Text(
        text = format(animated),
        style = style.copy(fontFeatureSettings = "tnum"),
        color = color,
        modifier = modifier
    )
}

/**
 * Studio 3D render frame with precision hairline rim, optional scroll-linked parallax,
 * and an ambient GPU breathing pulse ring anchored to the physical contact/wave origin.
 * Gate: Occasional / explanation -> Explanation + State indication.
 */
@Composable
fun PulsingRenderFrame(
    @DrawableRes drawableRes: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    aspectRatio: Float = 4f / 3f,
    cornerRadius: Dp = 18.dp,
    pulseOrigin: Offset = Offset(0.56f, 0.70f),
    pulseColor: Color = Color(0xFF10B981),
    showPulse: Boolean = true,
    parallaxPx: Float = 0f,
    overlayBadge: String? = null,
    captionTitle: String? = null,
    captionSub: String? = null
) {
    val c = LocalSparshColors.current
    val reducedMotion = rememberReducedMotion()
    val infinite = rememberInfiniteTransition(label = "render_pulse")
    val phase by if (showPulse && !reducedMotion) {
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "pulse_ring_phase"
        )
    } else {
        remember { mutableStateOf(0f) }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .clip(RoundedCornerShape(cornerRadius))
            .background(Color(0xFFECEFF3))
            .border(0.8.dp, c.border, RoundedCornerShape(cornerRadius))
    ) {
        Image(
            painter = painterResource(drawableRes),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = if (parallaxPx != 0f) 1.07f else 1.02f
                    scaleY = if (parallaxPx != 0f) 1.07f else 1.02f
                    translationY = parallaxPx.coerceIn(-28f, 28f)
                }
        )

        if (showPulse && !reducedMotion) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width * pulseOrigin.x, size.height * pulseOrigin.y)
                val maxRadius = size.minDimension * 0.28f
                val r1 = maxRadius * (0.18f + 0.82f * phase)
                val a1 = (1f - phase) * 0.45f
                drawCircle(
                    color = pulseColor.copy(alpha = a1),
                    radius = r1,
                    center = center,
                    style = Stroke(width = 1.6.dp.toPx())
                )
                val phase2 = (phase + 0.5f) % 1f
                val r2 = maxRadius * (0.18f + 0.82f * phase2)
                val a2 = (1f - phase2) * 0.30f
                drawCircle(
                    color = pulseColor.copy(alpha = a2),
                    radius = r2,
                    center = center,
                    style = Stroke(width = 1.1.dp.toPx())
                )
            }
        }

        if (overlayBadge != null) {
            Surface(
                shape = RoundedCornerShape(99.dp),
                color = Color(0xCCFFFFFF),
                border = BorderStroke(0.75.dp, Color(0x330F172A)),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
            ) {
                Text(
                    text = overlayBadge.uppercase(Locale.US),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.7.sp
                    ),
                    color = c.textPrimary,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
        }

        if (captionTitle != null || captionSub != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomStart)
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.35f to Color(0x880B1424),
                            1f to Color(0xE00B1424)
                        )
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    captionTitle?.let {
                        Text(
                            text = it,
                            fontFamily = SparshSerifFamily,
                            fontSize = 22.sp,
                            lineHeight = 25.sp,
                            color = Color.White
                        )
                    }
                    captionSub?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                            color = Color(0xFFD6E2F2)
                        )
                    }
                }
            }
        }
    }
}

private data class ShowcaseSlide(
    val kicker: String,
    val title: String,
    val body: String,
    val actionLabel: String,
    @DrawableRes val imageRes: Int,
    val pulseOrigin: Offset,
    val pulseColor: Color,
    val onActionKey: String
)

/**
 * Interactive 1:1 HorizontalPager showcasing Sparsh's three physical engineering pillars
 * with studio 3D hardware renders, depth-parallax motion, and haptic settle ticks.
 * Gate: Gesture-driven exploration -> Explanation + Spatial consistency.
 */
@Composable
fun StudioShowcasePager(
    onOpenGuide: () -> Unit,
    onOpenBenchProbe: () -> Unit,
    onStartScreening: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    val haptics = rememberSparshHaptics()
    val reducedMotion = rememberReducedMotion()
    val slides = remember {
        listOf(
            ShowcaseSlide(
                kicker = "01 · Vibrotactile Physics",
                title = "Corner-Touch Calibration",
                body = "One light corner contact avoids weight damping while our 2s IMU sweep compensates OEM deadzones.",
                actionLabel = "Start Screening",
                imageRes = R.drawable.sparsh_hallux_glass,
                pulseOrigin = Offset(0.56f, 0.72f),
                pulseColor = Color(0xFF10B981),
                onActionKey = "screen"
            ),
            ShowcaseSlide(
                kicker = "02 · Postural Telemetry",
                title = "400 Hz Romberg Balance",
                body = "Chest-held gyroscope tracks Eyes-Open vs Eyes-Closed sway ellipses across the 0.1–5 Hz band.",
                actionLabel = "How It Works",
                imageRes = R.drawable.sparsh_romberg_balance,
                pulseOrigin = Offset(0.50f, 0.48f),
                pulseColor = Color(0xFF3B82F6),
                onActionKey = "guide"
            ),
            ShowcaseSlide(
                kicker = "03 · Zero-Cloud Vault",
                title = "0 Bytes Leave Device",
                body = "Pure Kotlin DSP and local Room SQLite run without INTERNET, network state, or camera permissions.",
                actionLabel = "View Telemetry",
                imageRes = R.drawable.sparsh_offline_vault,
                pulseOrigin = Offset(0.50f, 0.50f),
                pulseColor = Color(0xFF10B981),
                onActionKey = "probe"
            )
        )
    }

    val pagerState = rememberPagerState(pageCount = { slides.size })
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .drop(1)
            .collect { haptics.tick() }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "INSIDE SPARSH",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp
                ),
                color = c.textTertiary
            )
            // Expanding capsule page indicator
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(slides.size) { i ->
                    val active = pagerState.currentPage == i
                    val w by animateDpAsState(
                        targetValue = if (active) 18.dp else 6.dp,
                        animationSpec = if (reducedMotion) tween(1) else MotionTokens.fluidSpring(stiffness = 460f),
                        label = "pager_dot_w_$i"
                    )
                    val col by animateColorAsState(
                        targetValue = if (active) c.textPrimary else c.borderStrong,
                        animationSpec = tween(160, easing = MotionTokens.EaseOut),
                        label = "pager_dot_c_$i"
                    )
                    Box(
                        modifier = Modifier
                            .height(5.dp)
                            .width(w)
                            .clip(CircleShape)
                            .background(col)
                    )
                }
            }
        }

        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(end = 26.dp),
            pageSpacing = 12.dp,
            modifier = Modifier.fillMaxWidth()
        ) { page ->
            val slide = slides[page]
            val pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
            val absOff = abs(pageOffset).coerceIn(0f, 1f)
            val cardScale = if (reducedMotion) 1f else lerp(1f, 0.945f, absOff)
            val cardAlpha = if (reducedMotion) 1f else lerp(1f, 0.80f, absOff)
            val imageShift = if (reducedMotion) 0f else -pageOffset * 28f
            val src = remember(slide.title) { MutableInteractionSource() }

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = c.surface,
                border = BorderStroke(0.8.dp, c.border),
                shadowElevation = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = cardScale
                        scaleY = cardScale
                        alpha = cardAlpha
                    }
                    .tactilePressScale(src, pressedScale = 0.985f)
                    .clip(RoundedCornerShape(22.dp))
                    .clickable(interactionSource = src, indication = null) {
                        haptics.select()
                        when (slide.onActionKey) {
                            "screen" -> onStartScreening()
                            "probe" -> onOpenBenchProbe()
                            else -> onOpenGuide()
                        }
                    }
            ) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 10f)
                            .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                            .background(Color(0xFFEAEEF3))
                    ) {
                        Image(
                            painter = painterResource(slide.imageRes),
                            contentDescription = slide.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = 1.09f
                                    scaleY = 1.09f
                                    translationX = imageShift
                                }
                        )
                        // Subtle bottom porcelain melt into card copy
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        0f to Color.Transparent,
                                        0.55f to c.surface.copy(alpha = 0.65f),
                                        1f to c.surface
                                    )
                                )
                        )
                        Surface(
                            shape = RoundedCornerShape(99.dp),
                            color = Color(0xD8FFFFFF),
                            border = BorderStroke(0.7.dp, Color(0x280B1424)),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                        ) {
                            Text(
                                text = slide.kicker.uppercase(Locale.US),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.7.sp
                                ),
                                color = c.textPrimary,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = slide.title,
                            fontFamily = SparshSerifFamily,
                            fontSize = 23.sp,
                            lineHeight = 26.sp,
                            letterSpacing = (-0.4).sp,
                            color = c.textPrimary
                        )
                        Text(
                            text = slide.body,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 13.sp,
                                lineHeight = 18.sp
                            ),
                            color = c.textSecondary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = slide.actionLabel,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = c.accent
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = null,
                                tint = c.accent,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
