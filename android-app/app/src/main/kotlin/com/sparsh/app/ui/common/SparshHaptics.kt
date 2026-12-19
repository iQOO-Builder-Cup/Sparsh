package com.sparsh.app.ui.common

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * Synchronized UI micro-haptics honoring Apple's *Designing Audio-Haptic Experiences* principles:
 * 1. Causality — fire strictly on the physical snap/commit event.
 * 2. Harmony — invoked directly on the same UI frame as the spring target update.
 * 3. Utility — restrained to meaningful transitions (tabs, segments, scrubbed visits, confirms).
 *
 * Uses Android View.performHapticFeedback (never touches the clinical LRA SensoyExamRunner).
 */
class SparshHaptics(private val view: View) {
    /** Ultra-light tick for scrubbing visits or crossing a segmented-control threshold. */
    fun tick() {
        val flag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        view.performHapticFeedback(flag)
    }

    /** Crisp detent for tab selection, toggle flips, or opening quick screening sheets. */
    fun select() {
        val flag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.GESTURE_START
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        view.performHapticFeedback(flag)
    }

    /** Affirming tactile confirmation for primary screening commits and YES/NO trial answers. */
    fun confirm() {
        val flag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        view.performHapticFeedback(flag)
    }

    /** Distinct warning/reject bump for guarded actions or exit cancellation. */
    fun reject() {
        val flag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(flag)
    }
}

@Composable
fun rememberSparshHaptics(): SparshHaptics {
    val view = LocalView.current
    return remember(view) { SparshHaptics(view) }
}
