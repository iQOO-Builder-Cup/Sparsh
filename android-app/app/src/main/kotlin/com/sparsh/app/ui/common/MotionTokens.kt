package com.sparsh.app.ui.common

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * Fluid motion system combining Emil Kowalski's curve discipline and Apple's
 * WWDC *Designing Fluid Interfaces* spring physics:
 * - Default UI springs are critically damped (`dampingRatio = 1.0f`) — graceful, zero overshoot.
 * - Momentum springs (`dampingRatio = 0.8f`) are reserved strictly for gesture release/flicks.
 * - Instant pointer-down press compression (`scale = 0.97f`) reacts on frame 1.
 * - Includes Apple's exact exponential-decay momentum projection and rubber-banding math.
 */
object MotionTokens {
    val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
    val EaseInOut = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)
    val EaseDrawer = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
    val EaseOutExpo = EaseOut

    const val PRESS_MS = 140
    const val ENTER_MS = 220
    const val EXIT_MS = 150
    const val NAV_ENTER_MS = 280
    const val NAV_EXIT_MS = 240
    const val RING_MS = 640
    const val STAGGER_STEP_MS = 45
    const val PRESS_SCALE = 0.97f

    /** Critically damped default Apple UI spring (damping 1.0, response ~0.31s, zero bounce). */
    fun <T> fluidSpring(stiffness: Float = 400f): FiniteAnimationSpec<T> = spring(
        dampingRatio = 1.0f,
        stiffness = stiffness
    )

    /** Lightly under-damped spring reserved for gesture-release / momentum snap (damping 0.8). */
    fun <T> momentumSpring(stiffness: Float = 380f): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.80f,
        stiffness = stiffness
    )

    /** Snappy press spring so buttons react instantaneously on touch-down. */
    fun pressSpring(): FiniteAnimationSpec<Float> = spring(
        dampingRatio = 0.90f,
        stiffness = 900f
    )

    fun <T> clinicalSpring(): FiniteAnimationSpec<T> = fluidSpring(stiffness = 380f)

    /**
     * Apple *Designing Fluid Interfaces* exponential-decay momentum projection.
     * Predicts the resting coordinate from a release velocity before snapping to nearest target.
     */
    fun projectMomentum(initialVelocityPxPerSec: Float, decelerationRate: Float = 0.998f): Float =
        (initialVelocityPxPerSec / 1000f) * decelerationRate / (1f - decelerationRate)

    /**
     * Apple soft-boundary rubber-banding — resists progressively instead of hard-stopping.
     */
    fun rubberband(overshoot: Float, dimension: Float, constant: Float = 0.55f): Float {
        if (dimension <= 0f) return 0f
        return (overshoot * dimension * constant) / (dimension + constant * abs(overshoot))
    }

    fun cardEnter(reducedMotion: Boolean): EnterTransition = if (reducedMotion) {
        fadeIn(tween(140))
    } else {
        fadeIn(tween(ENTER_MS, easing = EaseOut)) +
            scaleIn(
                initialScale = 0.96f,
                transformOrigin = TransformOrigin(0.5f, 0f),
                animationSpec = fluidSpring(stiffness = 440f)
            ) +
            expandVertically(fluidSpring(stiffness = 420f))
    }

    fun cardExit(reducedMotion: Boolean): ExitTransition = if (reducedMotion) {
        fadeOut(tween(100))
    } else {
        fadeOut(tween(EXIT_MS, easing = EaseOut)) +
            scaleOut(
                targetScale = 0.97f,
                transformOrigin = TransformOrigin(0.5f, 0f),
                animationSpec = tween(EXIT_MS, easing = EaseOut)
            ) +
            shrinkVertically(tween(EXIT_MS, easing = EaseOut))
    }
}

@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
            scale == 0f
        }.getOrDefault(false)
    }
}

/**
 * Interruptible spring press scale reacting immediately on pointer-down (frame 1).
 */
@Composable
fun Modifier.tactilePressScale(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = MotionTokens.PRESS_SCALE
): Modifier {
    val reducedMotion = rememberReducedMotion()
    val pressed by interactionSource.collectIsPressedAsState()
    val target = if (enabled && pressed && !reducedMotion) pressedScale else 1f
    val scale by animateFloatAsState(
        targetValue = target,
        animationSpec = if (reducedMotion) tween(1) else MotionTokens.pressSpring(),
        label = "tactile_press_scale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * GPU-only staggered container entrance using critically damped springs (never scale(0)).
 */
@Composable
fun Modifier.staggeredEntrance(order: Int): Modifier {
    val reducedMotion = rememberReducedMotion()
    var visible by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(Unit) {
        if (!reducedMotion) {
            val delayMs = (order.coerceIn(0, 4) * MotionTokens.STAGGER_STEP_MS).toLong()
            if (delayMs > 0L) delay(delayMs)
            visible = true
        }
    }
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(if (reducedMotion) 1 else MotionTokens.ENTER_MS, easing = MotionTokens.EaseOut),
        label = "stagger_alpha"
    )
    val scale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.97f,
        animationSpec = if (reducedMotion) tween(1) else MotionTokens.fluidSpring(stiffness = 420f),
        label = "stagger_scale"
    )
    val translateY by animateFloatAsState(
        targetValue = if (visible) 0f else 10f,
        animationSpec = if (reducedMotion) tween(1) else MotionTokens.fluidSpring(stiffness = 380f),
        label = "stagger_y"
    )
    return this.graphicsLayer {
        this.alpha = alpha
        this.scaleX = scale
        this.scaleY = scale
        this.translationY = translateY.dp.toPx()
    }
}

@Composable
fun AnimatedExamBanner(
    visible: Boolean,
    content: @Composable () -> Unit
) {
    val reducedMotion = rememberReducedMotion()
    AnimatedVisibility(
        visible = visible,
        enter = MotionTokens.cardEnter(reducedMotion),
        exit = MotionTokens.cardExit(reducedMotion)
    ) {
        content()
    }
}
