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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sparsh.app.R
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.dsp.model.ExamSite
import com.sparsh.dsp.model.IwgdfScreeningTier
import com.sparsh.dsp.model.ReliabilityGrade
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
    onBack: (() -> Unit)? = null,
    showOfflinePill: Boolean = false
) {
    val c = LocalSparshColors.current
    Surface(
        color = c.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onBack != null) {
                    val backSource = remember { MutableInteractionSource() }
                    IconButton(
                        onClick = onBack,
                        interactionSource = backSource,
                        modifier = Modifier
                            .size(42.dp)
                            .tactilePressScale(backSource)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = c.textPrimary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = TextUnit(16f, TextUnitType.Sp),
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.25).sp
                        ),
                        color = c.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() }
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (showOfflinePill) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(c.emerald)
                                )
                                Text(
                                    text = "OFFLINE · 0B",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.4.sp
                                    ),
                                    color = c.emerald
                                )
                            }
                            if (!profileLabel.isNullOrBlank()) {
                                Text(
                                    text = "·",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.borderStrong
                                )
                            }
                        }
                        if (!profileLabel.isNullOrBlank()) {
                            Text(
                                text = profileLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = c.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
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
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = c.textPrimary,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                }
                if (onOpenHud != null) {
                    val hudSource = remember { MutableInteractionSource() }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = c.accentSoft,
                        border = BorderStroke(1.dp, c.accent.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .tactilePressScale(hudSource)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(interactionSource = hudSource, indication = null, onClick = onOpenHud)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bolt,
                                contentDescription = stringResource(R.string.cd_open_hud),
                                tint = c.accent,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "HUD",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = c.accent
                            )
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = c.border)
        }
    }
}

@Composable
fun SectionKicker(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = LocalSparshColors.current.textTertiary
) {
    Text(
        text = text.uppercase(Locale.US),
        style = MaterialTheme.typography.labelSmall.copy(
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp
        ),
        color = color,
        modifier = modifier
    )
}

@Composable
fun ClinicalActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = LocalSparshColors.current.textPrimary,
    contentColor: Color = Color.White
) {
    val c = LocalSparshColors.current
    val haptics = rememberSparshHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    Button(
        onClick = {
            haptics.confirm()
            onClick()
        },
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(14.dp),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 0.dp,
            pressedElevation = 0.dp,
            disabledElevation = 0.dp
        ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = c.surfaceAlt,
            disabledContentColor = c.textTertiary
        ),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .tactilePressScale(interactionSource, enabled = enabled)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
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
    borderColor: Color = LocalSparshColors.current.borderStrong,
    textColor: Color = LocalSparshColors.current.textPrimary
) {
    val c = LocalSparshColors.current
    val haptics = rememberSparshHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = {
            haptics.select()
            onClick()
        },
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        border = BorderStroke(0.8.dp, if (enabled) borderColor else c.border),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = c.surface,
            contentColor = textColor,
            disabledContainerColor = c.bg,
            disabledContentColor = c.textTertiary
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
fun SparshCard(
    modifier: Modifier = Modifier,
    borderColor: Color = LocalSparshColors.current.border,
    backgroundColor: Color = LocalSparshColors.current.surface,
    elevationDp: Dp = 0.dp,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = backgroundColor,
        border = BorderStroke(0.8.dp, borderColor),
        shadowElevation = elevationDp,
        modifier = modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

@Composable
fun SparshProgressBar(
    progress: Float,
    color: Color = LocalSparshColors.current.accent,
    trackColor: Color = LocalSparshColors.current.track,
    height: Dp = 7.dp,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val animProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = if (reducedMotion) tween(1) else MotionTokens.fluidSpring(stiffness = 380f),
        label = "sparsh_progress"
    )
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val r = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(color = trackColor, size = size, cornerRadius = r)
        if (animProgress > 0.005f) {
            drawRoundRect(
                color = color,
                size = Size(width = size.width * animProgress, height = size.height),
                cornerRadius = r
            )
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
        animationSpec = if (reducedMotion) tween(1) else MotionTokens.fluidSpring(stiffness = 180f),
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
                val strokeW = 7.dp.toPx()
                drawArc(
                    color = c.track,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
                if (animProgress > 0.005f) {
                    drawArc(
                        color = color,
                        startAngle = -90f,
                        sweepAngle = 360f * animProgress,
                        useCenter = false,
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )
                }
            }
            Text(
                text = valueText,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = c.textPrimary
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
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

    val sensNotRun = sensory.activeTrialsCount == 0 && sensory.reliabilityGrade == ReliabilityGrade.INCOMPLETE
    val displayOverV = maxOf(sensory.deviceMaxVeqv, sensory.provisionalVeqv)
    val sensColor = when {
        sensNotRun -> c.textTertiary
        sensory.site == ExamSite.FINGERTIP_DEMO -> c.accent
        sensory.aboveDeviceRange || sensory.provisionalVeqv >= 25f -> c.coral
        sensory.provisionalVeqv >= 15f -> c.amber
        else -> c.emerald
    }
    val sensFrac = when {
        sensNotRun -> 0f
        sensory.aboveDeviceRange -> 0.15f
        else -> (1f - (sensory.provisionalVeqv / 40f).coerceIn(0f, 0.9f))
    }
    val sensVal = when {
        sensNotRun -> stringResource(R.string.state_skipped_short)
        sensory.aboveDeviceRange -> ">${String.format(Locale.US, "%.0f", displayOverV)}V*"
        else -> "${String.format(Locale.US, "%.1f", sensory.provisionalVeqv)}V*"
    }
    val sensSub = when {
        sensNotRun -> "Not assessed"
        sensory.aboveDeviceRange -> "Missed max pulse"
        else -> String.format(Locale.US, "%.0f dB · %.2fg", sensory.isoDb, sensory.thresholdGrms)
    }

    val balColor = when {
        romberg == null -> c.textTertiary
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
        IwgdfScreeningTier.TIER_0_VERY_LOW -> Triple(c.emeraldSoft, c.emerald, stringResource(R.string.tier_0_title))
        IwgdfScreeningTier.TIER_1_LOW -> Triple(c.amberSoft, c.amber, stringResource(R.string.tier_1_title))
        IwgdfScreeningTier.TIER_2_MODERATE -> Triple(c.amberSoft, c.amber, stringResource(R.string.tier_2_title))
        IwgdfScreeningTier.TIER_3_HIGH -> Triple(c.coralSoft, c.coral, stringResource(R.string.tier_3_title))
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(fg)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold),
            color = fg
        )
    }
}

@Composable
fun ClinicalDisclaimerStrip(modifier: Modifier = Modifier) {
    val c = LocalSparshColors.current
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
        Text(
            text = stringResource(R.string.clinical_disclaimer_full),
            style = MaterialTheme.typography.labelSmall.copy(lineHeight = 16.5.sp),
            color = c.textTertiary
        )
    }
}

@Composable
fun StopScreeningDialog(
    onConfirmStop: () -> Unit,
    onDismiss: () -> Unit
) {
    val c = LocalSparshColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        shape = RoundedCornerShape(22.dp),
        title = { Text("Exit Screening?", color = c.textPrimary) },
        text = { Text("Current sensor measurements from this screening will be discarded.", color = c.textSecondary) },
        confirmButton = {
            TextButton(onClick = onConfirmStop) {
                Text("Exit", color = c.coral, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Continue", color = c.textPrimary)
            }
        }
    )
}

@Composable
fun PermissionDeniedCard(
    title: String,
    body: String,
    onSkip: () -> Unit,
    onRetryPermission: () -> Unit
) {
    val c = LocalSparshColors.current
    val ctx = LocalContext.current
    Column(
        modifier = Modifier
            .testTag("card_permission_denied")
            .fillMaxWidth()
            .background(c.surface, RoundedCornerShape(16.dp))
            .border(1.dp, c.amber, RoundedCornerShape(16.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.amber)
        Text(body, fontSize = 15.sp, color = c.textPrimary)
        Button(
            onClick = onRetryPermission,
            modifier = Modifier
                .testTag("btn_grant_permission")
                .fillMaxWidth()
                .height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.emerald, contentColor = Color.White)
        ) {
            Text(stringResource(R.string.btn_grant_permission), fontWeight = FontWeight.Bold)
        }
        OutlinedButton(
            onClick = {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", ctx.packageName, null)
                }
                ctx.startActivity(intent)
            },
            modifier = Modifier
                .testTag("btn_open_settings")
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Text(stringResource(R.string.btn_open_settings))
        }
        TextButton(
            onClick = onSkip,
            modifier = Modifier
                .testTag("btn_skip_permission")
                .fillMaxWidth()
        ) {
            Text(stringResource(R.string.btn_skip_step), color = c.textSecondary)
        }
    }
}
