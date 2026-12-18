package com.sparsh.app.ui.calibration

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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sparsh.app.AppContainer
import com.sparsh.app.R
import com.sparsh.app.ui.common.ClinicalActionButton
import com.sparsh.app.ui.common.ClinicalSecondaryButton
import com.sparsh.app.ui.common.SparshCard
import com.sparsh.app.ui.common.SparshTopBar
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.dsp.model.CalibrationProfile
import com.sparsh.sensors.CalibrationRunner
import com.sparsh.sensors.CalibrationUiState
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun CalibrationScreen(
    container: AppContainer,
    onOpenHud: () -> Unit,
    onBack: () -> Unit,
    onProceedSensory: () -> Unit
) {
    val c = LocalSparshColors.current
    val scope = rememberCoroutineScope()
    val lang by container.settings.preferredLangFlow.collectAsState()

    var uiState by remember { mutableStateOf<CalibrationUiState>(CalibrationUiState.Loading) }
    var cachedProfile by remember { mutableStateOf<CalibrationProfile?>(null) }
    var runTrigger by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        container.lifecycle.enterPhaseA()
        val cached = container.reports.latestValidCalibration()
        if (cached != null) {
            cachedProfile = cached
            container.updateSession { it.copy(calibration = cached) }
            uiState = CalibrationUiState.Result(cached)
        } else {
            runTrigger++
        }
    }

    LaunchedEffect(runTrigger) {
        if (runTrigger == 0) return@LaunchedEffect
        val hal = container.halForNextExam()
        val runner = CalibrationRunner(hal.haptics, hal.imu, container.telemetry)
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
                profileLabel = container.capabilities.deviceTier.name,
                lang = lang,
                onOpenHud = onOpenHud,
                onBack = onBack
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
                            LinearProgressIndicator(
                                progress = { (st.stepIndex + 1) / 8f },
                                modifier = Modifier.fillMaxWidth()
                            )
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
                                text = if (st.code == "PHONE_MOVED") {
                                    "Hold phone steadier in the hand (not flat on a hard desk) and retry."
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
                                onClick = {
                                    container.settings.replayMode = true
                                    runTrigger++
                                }
                            )
                        }
                        is CalibrationUiState.Result -> {
                            val p = st.profile
                            Text(
                                text = "Calibration Ready (${p.lraDriverMode.name})",
                                style = MaterialTheme.typography.titleMedium,
                                color = c.emerald
                            )
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "Deadzone min amp: %d/255\nTarget / Peak Hz: %.1f Hz / %.1f Hz\nActuator latency: %.1f ms\nIMU rate: %.1f Hz (jitter %.2f ms)\nLUT fit R²: %.3f · Ceiling %.2fg RMS",
                                    p.deadzoneAmpMin,
                                    p.targetFreqHz,
                                    p.dominantOrAliasHz,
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
                                onClick = { scope.launch { runTrigger++ } }
                            )
                        }
                    }
                }
            }

            if (cachedProfile != null && uiState !is CalibrationUiState.Result && uiState !is CalibrationUiState.Error) {
                ClinicalSecondaryButton(
                    text = "Use Existing Cached Calibration Instead",
                    onClick = {
                        cachedProfile?.let {
                            container.updateSession { s -> s.copy(calibration = it) }
                            onProceedSensory()
                        }
                    }
                )
            }
        }
    }
}
