package com.sparsh.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sparsh.app.ui.common.rememberSparshHaptics
import com.sparsh.app.ui.common.tactilePressScale
import com.sparsh.app.ui.theme.LocalSparshColors

enum class MetricExplainerTopic(
    val title: String,
    val badge: String,
    val plainSummary: String,
    val clinicalNote: String
) {
    SENSITIVITY(
        title = "Vibrotactile Sensitivity (V-eqv*)",
        badge = "FR-03 · QUEST+",
        plainSummary = "Measures the faintest vibration your toe or fingertip can reliably detect using a physics-coupled Bayesian staircase.",
        clinicalNote = "Raw values are always reported in g RMS, μm, and ISO dB. Provisional V-eqv* is an unvalidated index pending clinical biothesiometer correlation."
    ),
    BALANCE(
        title = "Romberg Sway & Ratio",
        badge = "FR-04 · 400 Hz IMU",
        plainSummary = "Compares chest-held postural sway with Eyes Open vs. Eyes Closed over 15 seconds each to screen proprioceptive stability.",
        clinicalNote = "An Eyes-Closed / Eyes-Open ratio ≥ 1.8x or low stability suggests visual compensation — discuss fall-risk precautions with a clinician."
    ),
    HONESTY(
        title = "Catch Honesty (0% Sham Trials)",
        badge = "PSYCHO-PHYSICS",
        plainSummary = "Silent sham trials play the identical audio beep with 0% motor output to detect accidental guessing.",
        clinicalNote = "Honesty below 70% marks the exam UNRELIABLE_RETEST_ADVISED so false guesses never distort long-term trends."
    ),
    IDRS(
        title = "MDRF Indian Diabetes Risk Score",
        badge = "FR-07 · SCREENING",
        plainSummary = "Four-factor questionnaire (age, waist, activity, family history) developed in India to flag adults needing a blood test.",
        clinicalNote = "IDRS is a risk score, not a diagnosis. High scores (≥ 60) prompt a confirmatory HbA1c or fasting glucose lab test."
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MetricExplainerSheet(
    topic: MetricExplainerTopic,
    onDismiss: () -> Unit
) {
    val c = LocalSparshColors.current
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = c.surface,
        scrimColor = Color(0x520B1220)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SparshStatusPill(label = topic.badge, fgColor = c.accent, bgColor = c.accentSoft, showDot = true)
            Text(
                text = topic.title,
                style = MaterialTheme.typography.headlineMedium,
                color = c.textPrimary
            )
            Text(
                text = topic.plainSummary,
                style = MaterialTheme.typography.bodyLarge,
                color = c.textPrimary
            )
            Surface(
                color = c.surfaceAlt,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, c.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = topic.clinicalNote,
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.textSecondary,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickActionFabSheet(
    svptEnabled: Boolean,
    onStartFull: () -> Unit,
    onStartDemo: () -> Unit,
    onStartBalanceOnly: () -> Unit,
    onRunProbe: () -> Unit,
    onDismiss: () -> Unit
) {
    val c = LocalSparshColors.current
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = c.surface,
        scrimColor = Color(0x520B1220)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Quick Screening",
                style = MaterialTheme.typography.headlineMedium,
                color = c.textPrimary
            )
            Text(
                text = "100% offline · Zero bytes sent · Room local vault",
                style = MaterialTheme.typography.bodyMedium,
                color = c.textSecondary
            )
            Spacer(modifier = Modifier.height(2.dp))

            QuickActionTile(
                title = if (svptEnabled) "90s Full Screening" else "Balance + IDRS Screening",
                subtitle = if (svptEnabled) "Intake · 2s Cal · Toe QUEST+ · Romberg · PDF" else "SVPT disabled on this HAL — live IMU & IDRS",
                icon = Icons.Default.PlayArrow,
                tint = c.accent,
                softBg = c.accentSoft,
                onClick = { onDismiss(); onStartFull() }
            )
            QuickActionTile(
                title = "30s Fingertip Stage Demo",
                subtitle = if (svptEnabled) "Corner-touch adaptive staircase demo" else "Enable Replay Mode or verify HAL first",
                icon = Icons.Default.TouchApp,
                tint = c.emerald,
                softBg = c.emeraldSoft,
                enabled = svptEnabled,
                onClick = { onDismiss(); onStartDemo() }
            )
            QuickActionTile(
                title = "Romberg Balance Check",
                subtitle = "15s Eyes-Open + 15s Eyes-Closed sway test",
                icon = Icons.Default.AccessibilityNew,
                tint = c.indigo,
                softBg = c.indigoSoft,
                onClick = { onDismiss(); onStartBalanceOnly() }
            )
            QuickActionTile(
                title = "5-Path Haptic HAL Probe",
                subtitle = "Closed-loop IMU FFT check across Android haptic APIs",
                icon = Icons.Default.Bolt,
                tint = c.amber,
                softBg = c.amberSoft,
                onClick = { onDismiss(); onRunProbe() }
            )
        }
    }
}

@Composable
private fun QuickActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    softBg: Color,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val c = LocalSparshColors.current
    val haptics = rememberSparshHaptics()
    val src = remember(title) { MutableInteractionSource() }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (enabled) c.surface else c.bg,
        border = BorderStroke(0.75.dp, c.border),
        shadowElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .tactilePressScale(src, enabled = enabled)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, interactionSource = src, indication = null) {
                haptics.select()
                onClick()
            }
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (enabled) softBg else c.surfaceAlt)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = if (enabled) tint else c.textTertiary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold),
                    color = if (enabled) c.textPrimary else c.textTertiary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textSecondary
                )
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = c.textTertiary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
