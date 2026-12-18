package com.sparsh.app.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sparsh.app.R
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.dsp.model.ExamSite
import com.sparsh.dsp.model.IwgdfScreeningTier
import com.sparsh.dsp.model.RombergResult
import com.sparsh.dsp.model.SensoryExamResult
import java.util.Locale

@Composable
fun SparshTopBar(
    title: String,
    profileLabel: String?,
    lang: String,
    onToggleLang: (() -> Unit)? = null,
    onOpenHud: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null
) {
    val c = LocalSparshColors.current
    Surface(
        color = c.bg,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = c.textPrimary
                    )
                }
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = androidx.compose.ui.unit.TextUnit(15.5f, androidx.compose.ui.unit.TextUnitType.Sp)),
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() }
                )
                if (!profileLabel.isNullOrBlank()) {
                    Text(
                        text = profileLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = c.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (onToggleLang != null) {
                val chipSource = remember { MutableInteractionSource() }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = c.surfaceAlt,
                    border = BorderStroke(1.dp, c.border),
                    modifier = Modifier
                        .tactilePressScale(chipSource)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(interactionSource = chipSource, indication = null, onClick = onToggleLang)
                ) {
                    Text(
                        text = if (lang == "hi") "हिं/EN" else "EN/हिं",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
            }
            if (onOpenHud != null) {
                val hudSource = remember { MutableInteractionSource() }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = c.surfaceAlt,
                    border = BorderStroke(1.dp, c.accent.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .tactilePressScale(hudSource)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(interactionSource = hudSource, indication = null, onClick = onOpenHud)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Bolt,
                            contentDescription = stringResource(R.string.cd_open_hud),
                            tint = c.accent,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "HUD",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.accent
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ClinicalActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = LocalSparshColors.current.accent,
    contentColor: Color = if (LocalSparshColors.current.isDark) Color(0xFF041016) else Color.White
) {
    val interactionSource = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = LocalSparshColors.current.surfaceAlt,
            disabledContentColor = LocalSparshColors.current.textSecondary
        ),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .tactilePressScale(interactionSource, enabled = enabled)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun ClinicalSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    borderColor: Color = LocalSparshColors.current.border,
    textColor: Color = LocalSparshColors.current.textPrimary
) {
    val interactionSource = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (enabled) borderColor else borderColor.copy(alpha = 0.4f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = textColor),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .tactilePressScale(interactionSource, enabled = enabled)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun SparshCard(
    modifier: Modifier = Modifier,
    borderColor: Color = LocalSparshColors.current.border,
    backgroundColor: Color = LocalSparshColors.current.surface,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = backgroundColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.padding(14.dp)) {
            content()
        }
    }
}

@Composable
fun MetricRing(
    title: String,
    valueText: String,
    subText: String,
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 96.dp
) {
    val c = LocalSparshColors.current
    val reducedMotion = rememberReducedMotion()
    val animProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = if (reducedMotion) 1 else MotionTokens.RING_MS, easing = MotionTokens.EaseOutExpo),
        label = "ring_progress"
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(size)
        ) {
            Canvas(modifier = Modifier.size(size)) {
                val strokeW = 9.dp.toPx()
                drawArc(
                    color = c.surfaceAlt,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 360f * animProgress,
                    useCenter = false,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.titleMedium,
                    color = c.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = c.textPrimary,
            textAlign = TextAlign.Center
        )
        Text(
            text = subText,
            style = MaterialTheme.typography.labelSmall,
            color = c.textSecondary,
            textAlign = TextAlign.Center,
            maxLines = 2
        )
    }
}

@Composable
fun ThreeRingHero(
    sensory: SensoryExamResult,
    romberg: RombergResult?,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current

    val sensColor = when {
        sensory.site == ExamSite.FINGERTIP_DEMO -> c.accent
        sensory.aboveDeviceRange || sensory.provisionalVeqv >= 25f -> c.coral
        sensory.provisionalVeqv >= 15f -> c.amber
        else -> c.emerald
    }
    val sensFrac = if (sensory.aboveDeviceRange) {
        0.15f
    } else {
        (1f - (sensory.provisionalVeqv / 40f).coerceIn(0f, 0.9f))
    }
    val sensVal = if (sensory.aboveDeviceRange) {
        "≥${String.format(Locale.US, "%.0f", sensory.deviceMaxVeqv)}V*"
    } else {
        "${String.format(Locale.US, "%.1f", sensory.provisionalVeqv)}V*"
    }
    val sensSub = if (sensory.aboveDeviceRange) {
        "Above ceiling"
    } else {
        String.format(Locale.US, "%.0f dB · %.2fg", sensory.isoDb, sensory.thresholdGrms)
    }

    val balColor = when {
        romberg == null -> c.textSecondary
        romberg.balanceStabilityPct < 60 || (romberg.rombergRatio ?: 0f) >= 1.8f -> c.coral
        romberg.balanceStabilityPct < 80 -> c.amber
        else -> c.emerald
    }
    val balFrac = romberg?.let { it.balanceStabilityPct / 100f } ?: 0f
    val balVal = romberg?.let { "${it.balanceStabilityPct}%" } ?: stringResource(R.string.state_skipped_short)
    val balSub = if (romberg?.rombergRatio != null) {
        String.format(Locale.US, "EO/EC %.2fx", romberg.rombergRatio)
    } else if (romberg != null) {
        String.format(Locale.US, "%.1f deg²", romberg.ellipseArea95Deg2)
    } else {
        stringResource(R.string.ring_balance_not_run)
    }

    val honColor = when {
        sensory.catchHonestyPct >= 85 -> c.emerald
        sensory.catchHonestyPct >= 70 -> c.amber
        else -> c.coral
    }
    val honFrac = sensory.catchHonestyPct / 100f
    val honVal = "${sensory.catchHonestyPct}%"
    val honSub = "${sensory.shamTotal - sensory.shamFalsePositives}/${sensory.shamTotal} sham"

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        MetricRing(
            title = stringResource(R.string.ring_sensitivity),
            valueText = sensVal,
            subText = sensSub,
            progress = sensFrac,
            color = sensColor,
            modifier = Modifier.weight(1f)
        )
        MetricRing(
            title = stringResource(R.string.ring_balance),
            valueText = balVal,
            subText = balSub,
            progress = balFrac,
            color = balColor,
            modifier = Modifier.weight(1f)
        )
        MetricRing(
            title = stringResource(R.string.ring_honesty),
            valueText = honVal,
            subText = honSub,
            progress = honFrac,
            color = honColor,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun TierBadge(
    tier: IwgdfScreeningTier,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    val (bg, fg, title) = when (tier) {
        IwgdfScreeningTier.TIER_0_VERY_LOW -> Triple(
            c.emerald.copy(alpha = 0.16f),
            c.emerald,
            stringResource(R.string.tier_0_title)
        )
        IwgdfScreeningTier.TIER_1_LOW -> Triple(
            c.amber.copy(alpha = 0.16f),
            c.amber,
            stringResource(R.string.tier_1_title)
        )
        IwgdfScreeningTier.TIER_2_MODERATE -> Triple(
            c.amber.copy(alpha = 0.22f),
            c.amber,
            stringResource(R.string.tier_2_title)
        )
        IwgdfScreeningTier.TIER_3_HIGH -> Triple(
            c.coral.copy(alpha = 0.20f),
            c.coral,
            stringResource(R.string.tier_3_title)
        )
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = fg,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun ClinicalDisclaimerStrip(modifier: Modifier = Modifier) {
    val c = LocalSparshColors.current
    Surface(
        color = c.surfaceAlt,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, c.border),
        modifier = modifier.fillMaxWidth()
    ) {
        Text(
            text = stringResource(R.string.clinical_disclaimer_full),
            style = MaterialTheme.typography.bodyMedium,
            color = c.textSecondary,
            modifier = Modifier.padding(12.dp)
        )
    }
}

@Composable
fun StopScreeningDialog(
    onConfirmStop: () -> Unit,
    onDismiss: () -> Unit
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Exit Screening?") },
        text = { Text("Current sensor measurements from this screening will be discarded.") },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onConfirmStop) {
                Text("Exit", color = LocalSparshColors.current.coral)
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text("Continue")
            }
        }
    )
}
