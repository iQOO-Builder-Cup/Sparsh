package com.sparsh.app.ui.exam

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sparsh.app.AppContainer
import com.sparsh.app.R
import com.sparsh.app.ui.common.AnimatedExamBanner
import com.sparsh.app.ui.common.ClinicalActionButton
import com.sparsh.app.ui.common.ClinicalSecondaryButton
import com.sparsh.app.ui.common.SectionKicker
import com.sparsh.app.ui.common.SparshCard
import com.sparsh.app.ui.common.SparshProgressBar
import com.sparsh.app.ui.components.EditorialTopBar
import com.sparsh.app.ui.components.HeroCompactRadialGauge
import com.sparsh.app.ui.components.ObsidianInstrumentCard
import com.sparsh.app.ui.components.PosturalBandDonutChart
import com.sparsh.app.ui.components.PulsingRenderFrame
import com.sparsh.app.ui.components.ScreeningStepHeaderRail
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.RombergResult
import com.sparsh.sensors.RombergRunner
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.hypot

@Composable
fun RombergScreen(
    container: AppContainer,
    onOpenHud: () -> Unit,
    onBack: () -> Unit,
    onComplete: (RombergResult?) -> Unit
) {
    val c = LocalSparshColors.current
    val scope = rememberCoroutineScope()
    val lang by container.settings.preferredLangFlow.collectAsState()
    val replayMode by container.settings.replayModeFlow.collectAsState()
    val session by container.session.collectAsState()
    val bgStopEpoch by container.backgroundStopEpoch.collectAsState()
    val initialBgEpoch = remember { bgStopEpoch }
    val replayEffective = replayMode || session.useReplayHal

    val runner = remember(replayEffective) {
        val hal = container.halForNextExam()
        RombergRunner(hal.imu)
    }
    val ui by runner.ui.collectAsState()
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var lastPairedMode by remember { mutableStateOf(true) }
    var bgInterrupted by remember { mutableStateOf(false) }

    LaunchedEffect(bgStopEpoch) {
        if (bgStopEpoch > initialBgEpoch && (ui.phase == "COUNTDOWN" || ui.phase == "CAPTURING" || ui.phase == "SWITCH_EYES_CLOSED")) {
            bgInterrupted = true
            activeJob?.cancel()
            runner.cancel()
        }
    }

    DisposableEffect(runner) {
        onDispose {
            activeJob?.cancel()
            runner.cancel()
        }
    }

    fun startBalance(paired: Boolean) {
        lastPairedMode = paired
        bgInterrupted = false
        activeJob?.cancel()
        activeJob = scope.launch {
            container.lifecycle.enterPhaseA()
            val outcome = if (paired) runner.runPaired() else runner.runEcOnly()
            if (outcome is Outcome.Ok && !bgInterrupted) {
                container.updateSession { it.copy(romberg = outcome.value) }
                onComplete(outcome.value)
            }
        }
    }

    val (gaugeValue, gaugeUnit, gaugeBadge, gaugeFrac, gaugeColor) = when (ui.phase) {
        "COUNTDOWN" -> listOf("${ui.countdownSec}", "sec", "READY", 1f, Color(0xFFFCD34D))
        "CAPTURING" -> listOf(
            String.format(Locale.US, "%.1f", ui.elapsedSec),
            "/ 15.0s",
            if (ui.segment.contains("OPEN")) "EO" else "EC",
            (ui.elapsedSec / 15f).coerceIn(0f, 1f),
            Color(0xFF7CE8FF)
        )
        "SWITCH_EYES_CLOSED" -> listOf("EC", "next", "CLOSE", 0.5f, Color(0xFFFCD34D))
        "ABORTED", "ERROR" -> listOf("ERR", "retry", "STOP", 0.15f, Color(0xFFFDA4AF))
        "COMPLETE" -> listOf(
            "${ui.result?.balanceStabilityPct ?: 100}%",
            "stability",
            "DONE",
            (ui.result?.balanceStabilityPct ?: 100) / 100f,
            Color(0xFF4ADE80)
        )
        else -> listOf("15s", "per pass", "EO+EC", 0.35f, Color(0xFF93C5FD))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
    ) {
        EditorialTopBar(
            title = stringResource(R.string.romberg_title),
            subtitle = "${ui.segment} · ${ui.phase}",
            lang = lang,
            onOpenHud = onOpenHud,
            onBack = onBack,
            showDivider = true
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ObsidianInstrumentCard(cornerRadius = 22.dp) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ScreeningStepHeaderRail(activeStep = 3)
                    HeroCompactRadialGauge(
                        valueText = gaugeValue as String,
                        unitText = gaugeUnit as String,
                        badgeText = gaugeBadge as String,
                        progress = gaugeFrac as Float,
                        arcColor = gaugeColor as Color,
                        size = 128.dp
                    )
                }
            }
            SparshCard(elevationDp = 2.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = when (ui.phase) {
                            "IDLE" -> "Stand near a wall, holding phone steady against your sternum (any comfortable angle works — auto-centered at start)."
                            "COUNTDOWN" -> "Hold still — locking (0°, 0°) center… ${ui.segment.replace('_', ' ')} in ${ui.countdownSec}"
                            "SWITCH_EYES_CLOSED" -> stringResource(R.string.romberg_switch_msg)
                            "CAPTURING" -> "Recording ${ui.segment.replace('_', ' ')} (${String.format(Locale.US, "%.1f", ui.elapsedSec)} / 15.0 s)"
                            "ABORTED" -> "Sway / stumble threshold exceeded (${ui.errorCode}). Hold steady near a wall and retry."
                            "ERROR" -> "Sensor error: ${ui.errorCode}"
                            else -> "Balance complete"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = if (ui.phase == "ABORTED" || ui.phase == "ERROR") c.coral else c.textPrimary
                    )

                    if (bgInterrupted) {
                SparshCard(borderColor = c.amber, backgroundColor = c.amberSoft, elevationDp = 0.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Balance exam paused because the app moved to the background.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.amber
                        )
                        ClinicalActionButton(
                            text = stringResource(R.string.romberg_retry),
                            onClick = { startBalance(paired = lastPairedMode) }
                        )
                    }
                }
            }

            if (ui.phase == "IDLE") {
                        PulsingRenderFrame(
                            drawableRes = R.drawable.sparsh_romberg_balance,
                            contentDescription = "Chest-held smartphone balance gyroscope",
                            aspectRatio = 16f / 9f,
                            cornerRadius = 14.dp,
                            pulseOrigin = Offset(0.50f, 0.48f),
                            pulseColor = Color(0xFF3B82F6),
                            overlayBadge = "Hold Flat On Sternum"
                        )
                    }

                    if (ui.phase == "CAPTURING") {
                        SparshProgressBar(progress = (ui.elapsedSec / 15f).coerceIn(0f, 1f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = String.format(Locale.US, "AP: %+.2f°", ui.currentApDeg),
                                style = MaterialTheme.typography.labelSmall,
                                color = c.accent
                            )
                            Text(
                                text = String.format(Locale.US, "Sway: %.2f°", hypot(ui.currentApDeg, ui.currentMlDeg)),
                                style = MaterialTheme.typography.labelSmall,
                                color = c.textPrimary
                            )
                            Text(
                                text = String.format(Locale.US, "ML: %+.2f°", ui.currentMlDeg),
                                style = MaterialTheme.typography.labelSmall,
                                color = c.emerald
                            )
                        }
                    }
                }
            }

            // Stabilogram Canvas
            SparshCard(elevationDp = 2.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionKicker("Live AP/ML Sway Stabilogram (±5° · Auto-Zeroed)")
                    SwayCanvas(
                        points = ui.pathPoints,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                    )
                }
            }

            AnimatedExamBanner(visible = ui.phase == "SWITCH_EYES_CLOSED") {
                SparshCard(borderColor = c.amber.copy(alpha = 0.4f), backgroundColor = c.amberSoft, elevationDp = 0.dp) {
                    Text(
                        text = stringResource(R.string.romberg_switch_msg),
                        style = MaterialTheme.typography.bodyLarge,
                        color = c.amber
                    )
                }
            }

            if (bgInterrupted) {
                SparshCard(borderColor = c.amber, backgroundColor = c.amberSoft, elevationDp = 0.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Balance exam paused because the app moved to the background.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.amber
                        )
                        ClinicalActionButton(
                            text = stringResource(R.string.romberg_retry),
                            onClick = { startBalance(paired = lastPairedMode) }
                        )
                    }
                }
            }

            if (ui.phase == "IDLE") {
                ClinicalActionButton(
                    text = stringResource(R.string.romberg_paired_btn),
                    onClick = { startBalance(paired = true) }
                )
                ClinicalSecondaryButton(
                    text = stringResource(R.string.romberg_ec_btn),
                    borderColor = c.accent,
                    textColor = c.accent,
                    onClick = { startBalance(paired = false) }
                )
            } else if (ui.phase == "ABORTED" || ui.phase == "ERROR") {
                ClinicalActionButton(
                    text = stringResource(R.string.romberg_retry),
                    onClick = { startBalance(paired = lastPairedMode) }
                )
            }

            ui.result?.let { res ->
                SparshCard(borderColor = c.emerald.copy(alpha = 0.45f), elevationDp = 2.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Stability ${res.balanceStabilityPct}% · 95% Ellipse ${String.format(Locale.US, "%.2f", res.ellipseArea95Deg2)} deg²",
                            style = MaterialTheme.typography.titleMedium,
                            color = c.emerald
                        )
                        PosturalBandDonutChart(romberg = res)
                        res.rombergRatio?.let { ratio ->
                            Text(
                                text = String.format(Locale.US, "EO/EC Romberg Ratio: %.2fx", ratio),
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.textPrimary
                            )
                        }
                        ClinicalActionButton(
                            text = stringResource(R.string.romberg_continue),
                            onClick = { onComplete(res) }
                        )
                    }
                }
            }

            ClinicalSecondaryButton(
                text = stringResource(R.string.romberg_skip_btn),
                onClick = {
                    activeJob?.cancel()
                    runner.cancel()
                    container.updateSession { it.copy(romberg = null) }
                    onComplete(null)
                }
            )
            Spacer(modifier = Modifier.height(72.dp))
        }
    }
}

@Composable
private fun SwayCanvas(points: List<Pair<Float, Float>>, modifier: Modifier = Modifier) {
    val c = LocalSparshColors.current
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val radius = minOf(cx, cy) * 0.9f
        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)

        // Target crosshair rings: inner = 2.5 deg, outer = 5.0 deg
        drawCircle(c.bg, radius = radius, center = Offset(cx, cy))
        drawCircle(c.border, radius = radius * 0.5f, center = Offset(cx, cy), style = Stroke(width = 1.2f, pathEffect = dash))
        drawLine(c.border, Offset(cx - radius, cy), Offset(cx + radius, cy), strokeWidth = 1.2f)
        drawLine(c.border, Offset(cx, cy - radius), Offset(cx, cy + radius), strokeWidth = 1.2f)
        drawCircle(c.borderStrong, radius = radius, center = Offset(cx, cy), style = Stroke(width = 1.5f))
        // Subtle center origin ring at (0 deg, 0 deg)
        drawCircle(c.borderStrong.copy(alpha = 0.45f), radius = 4.dp.toPx(), center = Offset(cx, cy), style = Stroke(width = 1.2f))

        fun clampToCircle(apDeg: Float, mlDeg: Float): Offset {
            val scale = radius / 5f
            var dx = mlDeg * scale
            var dy = -apDeg * scale
            val dist = hypot(dx, dy)
            val maxR = radius - 6.dp.toPx()
            if (dist > maxR && dist > 1e-4f) {
                val f = maxR / dist
                dx *= f
                dy *= f
            }
            return Offset(cx + dx, cy + dy)
        }

        if (points.size >= 2) {
            val path = Path()
            points.forEachIndexed { idx, (ap, ml) ->
                val pt = clampToCircle(ap, ml)
                if (idx == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
            }
            drawPath(path = path, color = c.accent, style = Stroke(width = 3f))
            val (lastAp, lastMl) = points.last()
            val dotCenter = clampToCircle(lastAp, lastMl)
            val swayMag = hypot(lastAp, lastMl)
            val dotColor = when {
                swayMag >= 3.0f -> c.coral
                swayMag >= 1.5f -> c.amber
                else -> c.emerald
            }
            drawCircle(color = dotColor.copy(alpha = 0.28f), radius = 12.dp.toPx(), center = dotCenter)
            drawCircle(color = Color.White, radius = 8.dp.toPx(), center = dotCenter)
            drawCircle(color = dotColor, radius = 5.5.dp.toPx(), center = dotCenter)
        } else {
            drawCircle(color = c.emerald.copy(alpha = 0.25f), radius = 8.dp.toPx(), center = Offset(cx, cy))
            drawCircle(color = c.emerald, radius = 4.dp.toPx(), center = Offset(cx, cy))
        }
    }
}
