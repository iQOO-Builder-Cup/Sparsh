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
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext

/**
 * Tactile motion and transition tokens shaped by Emil Kowalski's design-engineering discipline
 * and Apple HIG physical motion:
 * - Natural ease-out-expo for UI state entries (no robotic linear pacing).
 * - Non-bouncy springs for clinical indicators (zero overshoot on threshold readouts).
 * - Press-feedback scaling (0.97x) that honors the device's reduced-motion setting.
 */
object MotionTokens {
    val EaseOutExpo = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val EaseDrawer = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

    const val ENTER_MS = 240
    const val EXIT_MS = 160
    const val RING_MS = 650
    const val PRESS_SCALE = 0.97f

    fun <T> clinicalSpring(): AnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    fun cardEnter(reducedMotion: Boolean): EnterTransition = if (reducedMotion) {
        fadeIn(tween(1))
    } else {
        fadeIn(tween(ENTER_MS, easing = EaseOutExpo)) +
            expandVertically(tween(ENTER_MS, easing = EaseOutExpo))
    }

    fun cardExit(reducedMotion: Boolean): ExitTransition = if (reducedMotion) {
        fadeOut(tween(1))
    } else {
        fadeOut(tween(EXIT_MS, easing = EaseOutExpo)) +
            shrinkVertically(tween(EXIT_MS, easing = EaseOutExpo))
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
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 700f),
        label = "tactile_press_scale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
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
