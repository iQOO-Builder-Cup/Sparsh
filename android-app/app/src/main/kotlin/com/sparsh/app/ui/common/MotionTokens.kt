package com.sparsh.app.ui.common

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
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

/**
 * Motion tokens built directly on Emil Kowalski's design-engineering discipline:
 * - Strong custom ease-out curve (never weak default ease or sluggish ease-in).
 * - Asymmetric enter/exit timing (snappy exits faster than enters).
 * - Never animate from scale(0); start from >= 0.95 combined with opacity.
 * - GPU-only graphicsLayer transforms (alpha, scale, translationY) under load.
 * - Full reduced-motion respect via Settings.Global.ANIMATOR_DURATION_SCALE.
 */
object MotionTokens {
    val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
    val EaseInOut = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)
    val EaseDrawer = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

    // Backwards-compatible alias used across existing ring & chart components.
    val EaseOutExpo = EaseOut

    const val PRESS_MS = 140
    const val ENTER_MS = 220
    const val EXIT_MS = 150
    const val NAV_ENTER_MS = 210
    const val NAV_EXIT_MS = 140
    const val RING_MS = 620
    const val STAGGER_STEP_MS = 45
    const val PRESS_SCALE = 0.97f

    fun <T> clinicalSpring(): AnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    fun cardEnter(reducedMotion: Boolean): EnterTransition = if (reducedMotion) {
        fadeIn(tween(1))
    } else {
        fadeIn(tween(ENTER_MS, easing = EaseOut)) +
            scaleIn(
                initialScale = 0.96f,
                transformOrigin = TransformOrigin(0.5f, 0f),
                animationSpec = tween(ENTER_MS, easing = EaseOut)
            ) +
            expandVertically(tween(ENTER_MS, easing = EaseOut))
    }

    fun cardExit(reducedMotion: Boolean): ExitTransition = if (reducedMotion) {
        fadeOut(tween(1))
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
 * Subtle tactile press compression (0.97x) that feels crisp, responsive, and interruptible.
 */
@Composable
fun Modifier.tactilePressScale(
    interactionSource: InteractionSource,
    enabled: Boolean = true
): Modifier {
    val reducedMotion = rememberReducedMotion()
    val pressed by interactionSource.collectIsPressedAsState()
    val target = if (enabled && pressed && !reducedMotion) MotionTokens.PRESS_SCALE else 1f
    val scale by animateFloatAsState(
        targetValue = target,
        animationSpec = if (pressed) {
            tween(durationMillis = 90, easing = MotionTokens.EaseOut)
        } else {
            tween(durationMillis = MotionTokens.PRESS_MS, easing = MotionTokens.EaseOut)
        },
        label = "tactile_press_scale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * GPU-only staggered container entrance (never scale(0), capped delay so UI never feels slow).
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
        animationSpec = tween(if (reducedMotion) 1 else MotionTokens.ENTER_MS, easing = MotionTokens.EaseOut),
        label = "stagger_scale"
    )
    val translateY by animateFloatAsState(
        targetValue = if (visible) 0f else 8f,
        animationSpec = tween(if (reducedMotion) 1 else MotionTokens.ENTER_MS, easing = MotionTokens.EaseOut),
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
