package com.sparsh.app.ui.calibration

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sparsh.app.AppContainer
import com.sparsh.app.R
import com.sparsh.app.ui.common.ClinicalActionButton
import com.sparsh.app.ui.common.ClinicalSecondaryButton
import com.sparsh.app.ui.common.SectionKicker
import com.sparsh.app.ui.common.SparshCard
import com.sparsh.app.ui.common.SparshProgressBar
import com.sparsh.app.ui.components.CalibrationCurveChart
import com.sparsh.app.ui.components.CalibrationSweepDial
import com.sparsh.app.ui.components.EditorialTopBar
import com.sparsh.app.ui.components.HeroKpiCell
import com.sparsh.app.ui.components.HeroKpiStrip
import com.sparsh.app.ui.components.ObsidianInstrumentCard
import com.sparsh.app.ui.components.ScreeningStepHeaderRail
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.dsp.model.CalibrationProfile
import com.sparsh.dsp.model.ClinicalConstants
import com.sparsh.dsp.model.LraDriverMode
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
    val session by container.session.collectAsState()
    val calInvalidatedEpoch by container.calInvalidatedEpoch.collectAsState()
    val bgStopEpoch by container.backgroundStopEpoch.collectAsState()
    val initialBgEpoch = remember { bgStopEpoch }
    val replayEffective = replayMode || session.useReplayHal

    var uiState by remember { mutableStateOf<CalibrationUiState>(CalibrationUiState.Loading) }
    var cachedProfile by remember { mutableStateOf<CalibrationProfile?>(null) }
    var usedCached by remember { mutableStateOf(false) }
    var pausedByBg by remember { mutableStateOf(false) }
    var runTrigger by remember { mutableIntStateOf(0) }

    LaunchedEffect(bgStopEpoch) {
        if (bgStopEpoch > initialBgEpoch && (uiState is CalibrationUiState.Sweeping || uiState is CalibrationUiState.Retry || uiState is CalibrationUiState.Loading)) {
            pausedByBg = true
            uiState = CalibrationUiState.Error("PAUSED_BACKGROUND")
        }
    }

    LaunchedEffect(replayMode, session.useReplayHal, calInvalidatedEpoch) {
        container.lifecycle.enterPhaseA()
        val calKey = container.calibrationDeviceKey()
        val cached = container.reports.latestValidCalibration(deviceModel = calKey)
            ?.takeIf { container.isCalibrationValidForCurrentHal(it) }
        if (cached != null) {
            cachedProfile = cached
            usedCached = true
            container.updateSession { it.copy(calibration = cached) }
            uiState = CalibrationUiState.Result(cached)
        } else {
            cachedProfile = null
            usedCached = false
            runTrigger++
        }
    }

    LaunchedEffect(runTrigger) {
        if (runTrigger == 0) return@LaunchedEffect
        usedCached = false
        pausedByBg = false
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
            if (!pausedByBg) {
                uiState = state
                if (state is CalibrationUiState.Result) {
                    cachedProfile = state.profile
                    container.reports.saveCalibration(state.profile)
                    container.updateSession { it.copy(calibration = state.profile) }
                }
            }
        }
    }

    val (completedSteps, dialCenter, dialSub, dialAccent) = when (val st = uiState) {
        is CalibrationUiState.Loading -> listOf(1, "INIT", "Probing HAL", Color(0xFF93C5FD))
        is CalibrationUiState.Sweeping -> listOf(st.stepIndex + 1, "${st.stepIndex + 1}/8", "Amp ${st.cmdAmp}", Color(0xFF7CE8FF))
        is CalibrationUiState.Retry -> listOf(2, "RETRY", "Attempt ${st.attempt}/3", Color(0xFFFCD34D))
        is CalibrationUiState.Error -> listOf(0, "ERR", st.code.take(10), Color(0xFFFDA4AF))
        is CalibrationUiState.Result -> {
            val isFlat = (st.profile.warningFlags and ClinicalConstants.WARN_FLAT_ACTUATOR) != 0
            val sub = if (isFlat) {
                String.format(Locale.US, "%.0f Hz", st.profile.dominantOrAliasHz)
            } else {
                String.format(Locale.US, "%.1f dB", st.profile.dynamicRangeDb)
            }
            listOf(8, "8/8", sub, Color(0xFF4ADE80))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
    ) {
        EditorialTopBar(
            title = stringResource(R.string.cal_title),
            subtitle = "Closed-Loop Sweep · ${if (replayEffective) "Sample Replay (Simulated)" else "Live Sensors"}",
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ObsidianInstrumentCard(cornerRadius = 22.dp) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ScreeningStepHeaderRail(activeStep = 1)
                    CalibrationSweepDial(
                        completedSteps = completedSteps as Int,
                        totalSteps = 8,
                        centerTitle = dialCenter as String,
                        centerSubtitle = dialSub as String,
                        accentColor = dialAccent as Color
                    )
                }
            }
            SparshCard(elevationDp = 2.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (val st = uiState) {
                        is CalibrationUiState.Loading -> {
                            Text("Probing vibrator & IMU hardware…", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = c.accent)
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
                            SparshProgressBar(progress = (st.stepIndex + 1) / 8f, color = c.accent)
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
                                text = when (st.code) {
                                    "PHONE_MOVED", "CAL_MOTION" ->
                                        "Hold phone steadier in free air (not flat on a hard desk) and retry."
                                    "PAUSED_BACKGROUND" ->
                                        "App moved to background during the sweep. Hold phone lightly in free air and tap Retry."
                                    "CAL_IMU_WINDOW_SHORT" ->
                                        "Sensor stream lagged during the sweep. Keep app open, hold lightly, and tap Retry."
                                    "LRA_UNSUPPORTED" ->
                                        "This phone's OS does not expose amplitude-controlled vibration. Use Hardware Bench to probe paths, or switch to simulated Replay."
                                    else ->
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
                            SectionKicker("Monotonic PAVA Transfer Curve")
                            val isFlatHal = (p.warningFlags and ClinicalConstants.WARN_FLAT_ACTUATOR) != 0
                            Text(
                                text = when {
                                    usedCached -> "Cached <24h Calibration (${p.lraDriverMode.name}) — tap Re-calibrate to run motor"
                                    isFlatHal -> "Live IMU Locked · Fixed-Gain OEM HAL (${p.lraDriverMode.name})"
                                    else -> "Calibration Ready (${p.lraDriverMode.name})"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = c.emerald
                            )
                            CalibrationCurveChart(profile = p)
                            HeroKpiStrip(
                                cells = listOf(
                                    HeroKpiCell("Deadzone", "${p.deadzoneAmpMin}/255", "min amp"),
                                    HeroKpiCell("Range", String.format(Locale.US, "%.1f dB", p.dynamicRangeDb), "R² ${String.format(Locale.US, "%.2f", p.fitR2)}"),
                                    HeroKpiCell("IMU Rate", String.format(Locale.US, "%.0f Hz", p.imuActualHz), String.format(Locale.US, "±%.2f ms", p.imuJitterMs))
                                ),
                                onHeroSurface = false
                            )
                            val targetStr = if (p.lraDriverMode == LraDriverMode.LEGACY_AMP_CONTROL) {
                                if (p.lutAmps.getOrNull(1) == 3) "Legacy Low-Amp (est. 180 Hz)" else "Legacy (est. 180 Hz)"
                            } else {
                                String.format(Locale.US, "%.1f Hz", p.targetFreqHz)
                            }
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "Target / Peak Hz: %s / %.1f Hz · Latency: %.1f ms · Ceiling: %.2fg RMS",
                                    targetStr,
                                    p.dominantOrAliasHz,
                                    p.actuatorLatencyMs,
                                    p.lutGrms.lastOrNull() ?: 0f
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.textSecondary
                            )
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
