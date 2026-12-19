package com.sparsh.app.ui.calibration

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sparsh.app.AppContainer
import com.sparsh.app.R
import com.sparsh.app.ui.common.ClinicalActionButton
import com.sparsh.app.ui.common.ClinicalSecondaryButton
import com.sparsh.app.ui.common.SectionKicker
import com.sparsh.app.ui.common.SparshCard
import com.sparsh.app.ui.common.SparshProgressBar
import com.sparsh.app.ui.common.SparshTopBar
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.dsp.model.CalibrationProfile
import com.sparsh.sensors.CalibrationRunner
import com.sparsh.sensors.CalibrationUiState
import java.util.Locale

@Composable
fun CalibrationScreen(
    container: AppContainer,
    onOpenHud: () -> Unit,
    onBack: () -> Unit,
    onProceedSensory: () -> Unit
) {
    val c = LocalSparshColors.current
    val lang by container.settings.preferredLangFlow.collectAsState()
    val replayMode by container.settings.replayModeFlow.collectAsState()

    var uiState by remember { mutableStateOf<CalibrationUiState>(CalibrationUiState.Loading) }
    var cachedProfile by remember { mutableStateOf<CalibrationProfile?>(null) }
    var runTrigger by remember { mutableIntStateOf(0) }

    LaunchedEffect(replayMode) {
        container.lifecycle.enterPhaseA()
        val calKey = container.calibrationDeviceKey()
        val cached = container.reports.latestValidCalibration(deviceModel = calKey)
        if (cached != null) {
            cachedProfile = cached
            container.updateSession { it.copy(calibration = cached) }
            uiState = CalibrationUiState.Result(cached)
        } else {
            cachedProfile = null
            runTrigger++
        }
    }

    LaunchedEffect(runTrigger) {
        if (runTrigger == 0) return@LaunchedEffect
        val hal = container.halForNextExam()
        val calKey = container.calibrationDeviceKey()
        val runner = CalibrationRunner(
            haptics = hal.haptics,
            imu = hal.imu,
            telemetry = container.telemetry,
            deviceModel = calKey,
            sweepAmps = container.activeSweepAmps()
        )
        runner.run().collect { state ->
            uiState = state
            if (state is CalibrationUiState.Result) {
                cachedProfile = state.profile
                container.reports.saveCalibration(state.profile)
                container.updateSession { it.copy(calibration = state.profile) }
            }
        }
    }

    Scaffold(
        containerColor = c.bg,
        topBar = {
            SparshTopBar(
                title = stringResource(R.string.cal_title),
                profileLabel = "${container.capabilities.deviceTier.name} · ${if (replayMode) "REPLAY" else "LIVE"}",
                lang = lang,
                onOpenHud = onOpenHud,
                onBack = onBack,
                showOfflinePill = true
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SparshCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (val st = uiState) {
                        is CalibrationUiState.Loading -> {
                            Text("Probing vibrator & IMU hardware…", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        is CalibrationUiState.Sweeping -> {
                            Text(
                                text = "Hold phone lightly in free air (2s LRA–IMU Sweep)",
                                style = MaterialTheme.typography.titleMedium,
                                color = c.textPrimary
                            )
                            Text(
                                text = "Step ${st.stepIndex + 1}/8 · Amp ${st.cmdAmp} · Driver ${st.mode.name}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.accent
                            )
                            Surface(
                                color = c.surfaceAlt,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, c.border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(120.dp)
                                        .padding(14.dp)
                                ) {
                                    val barW = size.width / 8f
                                    for (i in 0..7) {
                                        val hFrac = (i + 1) / 8f
                                        val col = if (i <= st.stepIndex) c.accent else c.border
                                        val barH = size.height * hFrac
                                        val w = barW * 0.56f
                                        drawRoundRect(
                                            color = col,
                                            topLeft = Offset(i * barW + (barW - w) / 2f, size.height - barH),
                                            size = Size(w, barH),
                                            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                                        )
                                    }
                                }
                            }
                            SparshProgressBar(progress = (st.stepIndex + 1) / 8f)
                        }
                        is CalibrationUiState.Retry -> {
                            Text(
                                text = "Auto-retrying calibration (${st.code}, attempt ${st.attempt}/3)…",
                                style = MaterialTheme.typography.titleMedium,
                                color = c.amber
                            )
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = c.amber)
                        }
                        is CalibrationUiState.Error -> {
                            Text(
                                text = "Calibration blocked: ${st.code}",
                                style = MaterialTheme.typography.titleMedium,
                                color = c.coral
                            )
                            Text(
                                text = if (st.code == "PHONE_MOVED" || st.code == "CAL_MOTION") {
                                    "Hold phone steadier in free air (not flat on a hard desk) and retry."
                                } else {
                                    "Device hardware check returned ${st.code}. You can retry or switch to Fixture Replay."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.textPrimary
                            )
                            ClinicalActionButton(
                                text = "Retry 2s Sweep",
                                onClick = { runTrigger++ }
                            )
                            ClinicalSecondaryButton(
                                text = stringResource(R.string.erm_switch_replay),
                                onClick = { container.settings.replayMode = true }
                            )
                        }
                        is CalibrationUiState.Result -> {
                            val p = st.profile
                            Text(
                                text = "Calibration Ready (${p.lraDriverMode.name})",
                                style = MaterialTheme.typography.titleMedium,
                                color = c.emerald
                            )
                            Surface(
                                color = c.surfaceAlt,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, c.emerald.copy(alpha = 0.6f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(140.dp)
                                        .padding(14.dp)
                                ) {
                                    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                                    for (g in 1..3) {
                                        val gy = size.height * (g / 4f)
                                        drawLine(c.border, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f, pathEffect = dash)
                                    }
                                    val maxG = (p.lutGrms.maxOrNull() ?: 0.5f).coerceAtLeast(0.05f)
                                    val path = Path()
                                    p.lutAmps.forEachIndexed { idx, amp ->
                                        val x = (amp / 255f) * size.width
                                        val y = size.height - (p.lutGrms[idx] / maxG) * size.height
                                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                                    }
                                    drawPath(path, c.emerald, style = Stroke(width = 3.5f))
                                    p.lutAmps.forEachIndexed { idx, amp ->
                                        val x = (amp / 255f) * size.width
                                        val y = size.height - (p.lutGrms[idx] / maxG) * size.height
                                        val dotColor = if (amp >= p.deadzoneAmpMin) c.emerald else c.amber
                                        drawCircle(color = Color.White, radius = 7.5f, center = Offset(x, y))
                                        drawCircle(color = dotColor, radius = 5f, center = Offset(x, y))
                                    }
                                }
                            }
                            val targetStr = if (p.lraDriverMode == com.sparsh.dsp.model.LraDriverMode.LEGACY_AMP_CONTROL) {
                                if (p.lutAmps.getOrNull(1) == 3) "Legacy Low-Amp (est. 180 Hz)" else "Legacy (est. 180 Hz)"
                            } else {
                                String.format(Locale.US, "%.1f Hz", p.targetFreqHz)
                            }
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "Deadzone min amp: %d/255\nTarget / Peak Hz: %s / %.1f Hz\nDynamic range: %.1f dB · Latency: %.1f ms\nIMU rate: %.1f Hz (jitter %.2f ms)\nLUT fit R²: %.3f · Ceiling %.2fg RMS",
                                    p.deadzoneAmpMin,
                                    targetStr,
                                    p.dominantOrAliasHz,
                                    p.dynamicRangeDb,
                                    p.actuatorLatencyMs,
                                    p.imuActualHz,
                                    p.imuJitterMs,
                                    p.fitR2,
                                    p.lutGrms.lastOrNull() ?: 0f
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.textPrimary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            ClinicalActionButton(
                                text = stringResource(R.string.cal_proceed),
                                onClick = onProceedSensory
                            )
                            ClinicalSecondaryButton(
                                text = stringResource(R.string.cal_recalibrate),
                                onClick = { runTrigger++ }
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(72.dp))
        }
    }
}
