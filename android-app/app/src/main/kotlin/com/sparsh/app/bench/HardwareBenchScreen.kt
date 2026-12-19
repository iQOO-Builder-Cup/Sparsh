package com.sparsh.app.bench

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.sparsh.ai.CoPilotEvent
import com.sparsh.ai.CarePlanRequest
import com.sparsh.ai.DeterministicCarePlan
import com.sparsh.app.AppContainer
import com.sparsh.app.ui.common.ClinicalActionButton
import com.sparsh.app.ui.common.ClinicalSecondaryButton
import com.sparsh.app.ui.common.SparshCard
import com.sparsh.app.ui.components.HeroTopActionRow
import com.sparsh.app.ui.components.SparshCurvedHeroHeader
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.dsp.Calibrator
import com.sparsh.dsp.ClinicalFusion
import com.sparsh.dsp.HackMatrixDspBenchmark
import com.sparsh.dsp.model.AcousticMaskingState
import com.sparsh.dsp.model.CalibrationProfile
import com.sparsh.dsp.model.ClinicalConstants
import com.sparsh.dsp.model.DnsSymptoms
import com.sparsh.dsp.model.ExamPosture
import com.sparsh.dsp.model.ExamSite
import com.sparsh.dsp.model.FusionInputs
import com.sparsh.dsp.model.LraDriverMode
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.PatientProfile
import com.sparsh.dsp.model.SensoryExamResult
import com.sparsh.sensors.AudioHapticOggActuator
import com.sparsh.sensors.CalibrationRunner
import com.sparsh.sensors.CalibrationUiState
import com.sparsh.sensors.HapticAttrMode
import com.sparsh.sensors.MultiPathHapticProbe
import com.sparsh.sensors.MultiPathProbeReport
import com.sparsh.sensors.ProbeVerdict
import com.sparsh.sensors.RealHapticActuator
import com.sparsh.sensors.RealImuSource
import com.sparsh.sensors.VerifiedHapticOverride
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

/**
 * Installable All-Hardware Test Bench & Live HackMatrix Performance Suite.
 * Directly reachable via standalone "Sparsh HW Bench" Android launcher shortcut or HUD/Home.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HardwareBenchScreen(
    container: AppContainer,
    volumeResponses: SharedFlow<Boolean>,
    onBindVolumeCapture: (Boolean) -> Unit,
    onOpenHud: () -> Unit,
    onOpenTraceCollector: () -> Unit,
    onLaunchAppWithOverlay: () -> Unit,
    onBack: () -> Unit,
    initialScrollToCard: Int = 0
) {
    val c = LocalSparshColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val telemetry by container.telemetry.state.collectAsState()
    val replayMode by container.settings.replayModeFlow.collectAsState()
    val liveOverlay by container.settings.liveOverlayFlow.collectAsState()
    val verifiedOverrideRaw by container.settings.verifiedHapticOverrideFlow.collectAsState()
    val lang by container.settings.preferredLangFlow.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }
    var volCaptureEnabled by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    var card2Y by remember { mutableIntStateOf(0) }
    var didAutoScroll by remember { mutableStateOf(false) }

    val activeOverride = remember(verifiedOverrideRaw) {
        verifiedOverrideRaw?.takeIf { it.matches(Build.MODEL ?: "", Build.VERSION.SDK_INT) }
    }
    val realHaptics = remember {
        val ov = container.activeHapticOverride()
        RealHapticActuator(
            context = context,
            attrMode = ov?.attrMode ?: HapticAttrMode.DEFAULT,
            imuVerifiedLegacyAmp = ov != null
        )
    }
    val realImu = remember { RealImuSource(context, container.telemetry) }

    LaunchedEffect(activeOverride) {
        realHaptics.applyVerifiedOverride(
            imuVerifiedLegacyAmp = activeOverride != null,
            attrMode = activeOverride?.attrMode ?: HapticAttrMode.DEFAULT
        )
    }

    LaunchedEffect(initialScrollToCard, card2Y, selectedTab) {
        if (initialScrollToCard == 2 && selectedTab == 0 && card2Y > 0 && !didAutoScroll) {
            didAutoScroll = true
            scrollState.animateScrollTo(card2Y)
        }
    }

    LaunchedEffect(volCaptureEnabled) {
        onBindVolumeCapture(volCaptureEnabled)
    }

    DisposableEffect(Unit) {
        onDispose {
            onBindVolumeCapture(false)
            runCatching { realHaptics.cancel() }
            runCatching { realImu.stop() }
            runCatching { container.maskingController.stop() }
            runCatching { container.audioRecorder.stop() }
            runCatching { container.offlineTts.stop() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
    ) {
        SparshCurvedHeroHeader(bottomCornerRadius = 26.dp) {
            HeroTopActionRow(
                title = "Hardware & HackMatrix",
                subtitle = "${Build.MODEL} · API ${Build.VERSION.SDK_INT}",
                lang = lang,
                onBack = onBack,
                onOpenHud = onOpenHud,
                showOfflineBadge = true
            )
        }
        Column(modifier = Modifier.fillMaxSize()) {
            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = c.surface,
                contentColor = c.accent
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("All Hardware Bench") }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("HackMatrix Metrics") }
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Shared control strip: live overlay toggle + launch clinical app with overlay
                SparshCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Floating Live HackMatrix Overlay",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = c.textPrimary
                                )
                                Text(
                                    text = "Shows real-time FPS, P95 ms, PSS RAM, IMU Hz & 0 B TX/RX over all screens",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.textSecondary
                                )
                            }
                            Switch(
                                checked = liveOverlay,
                                onCheckedChange = { container.settings.liveOverlayEnabled = it }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Use Asset Fixture Replay (Emulator Fallback)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.textSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = replayMode,
                                onCheckedChange = { container.settings.replayMode = it }
                            )
                        }
                        ClinicalActionButton(
                            text = "Run Sparsh App w/ Live Overlay →",
                            onClick = {
                                container.settings.liveOverlayEnabled = true
                                onLaunchAppWithOverlay()
                            }
                        )
                    }
                }

                if (selectedTab == 0) {
                    HardwareCapabilityCard(container = container, telemetry = telemetry)
                    Box(
                        modifier = Modifier.onGloballyPositioned { coords ->
                            card2Y = coords.positionInParent().y.toInt()
                        }
                    ) {
                        LraHapticTesterCard(
                            container = container,
                            realHaptics = realHaptics,
                            realImu = realImu,
                            replayMode = replayMode,
                            activeOverride = activeOverride
                        )
                    }
                    ImuLiveStreamCard(
                        container = container,
                        realImu = realImu,
                        replayMode = replayMode
                    )
                    AudioMicVolumeTtsCard(
                        container = container,
                        volumeResponses = volumeResponses,
                        volCaptureEnabled = volCaptureEnabled,
                        onToggleVolCapture = { volCaptureEnabled = it }
                    )
                    CopilotWarmupCard(container = container, scope = scope)
                } else {
                    HackMatrixSuiteTab(
                        container = container,
                        onOpenTraceCollector = onOpenTraceCollector
                    )
                }
                Spacer(modifier = Modifier.height(110.dp))
            }
        }
    }
}

@Composable
private fun HardwareCapabilityCard(
    container: AppContainer,
    telemetry: com.sparsh.dsp.model.TelemetrySnapshot
) {
    val c = LocalSparshColors.current
    val caps = container.capabilities
    val socName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Build.SOC_MODEL.ifBlank { Build.HARDWARE }
    } else {
        Build.HARDWARE
    }
    val vlmAvail = remember(telemetry.lifecyclePhase) { container.coPilot.availability() }

    SparshCard {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "1. Physical Silicon & Sensor Capabilities",
                style = MaterialTheme.typography.titleMedium,
                color = c.textPrimary
            )
            BenchKvRow("Device / SoC", "${Build.MANUFACTURER} ${Build.MODEL} · $socName")
            BenchKvRow("Android / Display", "API ${Build.VERSION.SDK_INT} · ${telemetry.displayMaxHz.toInt()} Hz max")
            BenchKvRow("Hardware Tier", caps.deviceTier.name)
            BenchKvRow(
                "Haptics & FOAM",
                "vib=${caps.hasVibrator} · amp=${caps.hasAmplitudeControl} · env=${caps.areEnvelopeEffectsSupported}"
            )
            BenchKvRow(
                "Resonant / FOAM 110Hz",
                String.format(
                    Locale.US,
                    "f0=%.1f Hz · 110Hz=%.2fg · max=%.2fg",
                    caps.resonantFreqHz,
                    caps.foam110HzGs,
                    caps.foamMaxGs
                )
            )
            BenchKvRow(
                "Vib IDs / Freq / Q",
                String.format(
                    Locale.US,
                    "ids=[%s] · freq=%s · Q=%.1f",
                    caps.vibratorIds.joinToString(","),
                    caps.hasFrequencyControl,
                    caps.qFactor
                )
            )
            BenchKvRow(
                "Audio-Haptic / Prims",
                "ogg=${caps.isHapticPlaybackSupported} · gen=${caps.isHapticGeneratorAvailable} · ${
                    if (caps.supportedPrimitives.isEmpty()) "none" else caps.supportedPrimitives.joinToString(",")
                }"
            )
            BenchKvRow(
                "IMU Max Rate",
                String.format(Locale.US, "Accel %.0f Hz · Gyro %.0f Hz", caps.imuAccelMaxHz, caps.imuGyroMaxHz)
            )
            BenchKvRow(
                "RAM & Gemma 3n E2B",
                String.format(Locale.US, "%.1f GB total · %s", caps.totalRamGb, vlmAvail.name)
            )
            BenchKvRow(
                "Thermal & Network",
                String.format(
                    Locale.US,
                    "Headroom %.2f · TX %d B / RX %d B",
                    telemetry.thermalHeadroom,
                    telemetry.sessionTxBytes,
                    telemetry.sessionRxBytes
                )
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LraHapticTesterCard(
    container: AppContainer,
    realHaptics: RealHapticActuator,
    realImu: RealImuSource,
    replayMode: Boolean,
    activeOverride: VerifiedHapticOverride?
) {
    val c = LocalSparshColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val audioHaptic = remember { AudioHapticOggActuator(context) }
    val multiProbe = remember { MultiPathHapticProbe(context, realHaptics, realImu) }
    var amp by remember { mutableIntStateOf(165) }
    var durationMs by remember { mutableIntStateOf(300) }
    var attrMode by remember { mutableStateOf(realHaptics.attrMode) }
    var sweepRunning by remember { mutableStateOf(false) }
    var probeRunning by remember { mutableStateOf(false) }
    var probeProgress by remember { mutableStateOf("") }
    var probeReport by remember { mutableStateOf<MultiPathProbeReport?>(null) }
    var sweepResult by remember { mutableStateOf<CalibrationProfile?>(null) }
    var statusText by remember { mutableStateOf("Ready to pulse, sweep, or probe all haptic paths") }
    var sweepBars by remember { mutableStateOf(FloatArray(8)) }
    var cap by remember(activeOverride) { mutableStateOf(realHaptics.probe()) }
    val busy = sweepRunning || probeRunning
    val testAmps = if (activeOverride?.lowAmpMode == true) {
        listOf(3, 6, 10, 16, 24, 45, 120, 255)
    } else {
        listOf(20, 45, 80, 120, 165, 210, 255)
    }

    LaunchedEffect(activeOverride) {
        attrMode = realHaptics.attrMode
        cap = realHaptics.probe()
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { audioHaptic.cancel() }
        }
    }

    SparshCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "2. LRA Haptic Motor & Multi-Path HAL Probe",
                style = MaterialTheme.typography.titleMedium,
                color = c.textPrimary
            )
            Text(
                text = "Driver: ${cap.mode.name} · Target=${if (cap.targetFreqHz.isFinite()) "${cap.targetFreqHz.toInt()} Hz" else "Legacy Amp"} · Attr=${attrMode.label}",
                style = MaterialTheme.typography.labelSmall,
                color = c.accent
            )

            activeOverride?.let { ov ->
                Surface(
                    color = (if (ov.verdict == ProbeVerdict.CLINICAL_PASS) c.emerald else c.amber).copy(alpha = 0.12f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, if (ov.verdict == ProbeVerdict.CLINICAL_PASS) c.emerald else c.amber),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = String.format(
                                Locale.US,
                                "Applied IMU-Verified Path: %s (%s · %.1f dB · %s · lowAmp=%s)",
                                ov.pathId,
                                ov.verdict.label,
                                ov.drDb,
                                ov.attrMode.label,
                                ov.lowAmpMode
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (ov.verdict == ProbeVerdict.CLINICAL_PASS) c.emerald else c.amber,
                            fontWeight = FontWeight.SemiBold
                        )
                        ClinicalSecondaryButton(
                            text = "Reset Override",
                            enabled = !busy,
                            onClick = {
                                container.settings.clearVerifiedHapticOverride()
                                container.syncRealHapticOverride()
                                realHaptics.applyVerifiedOverride(false, HapticAttrMode.DEFAULT)
                                attrMode = HapticAttrMode.DEFAULT
                                cap = realHaptics.probe()
                                scope.launch {
                                    container.reports.invalidateCalibrations()
                                    container.updateSession { it.copy(calibration = null) }
                                }
                                statusText = "Cleared IMU-verified haptic override & calibration cache."
                            }
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                testAmps.forEach { a ->
                    FilterChip(
                        selected = amp == a,
                        onClick = { amp = a },
                        label = { Text("A$a", style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(150, 300, 500).forEach { d ->
                    FilterChip(
                        selected = durationMs == d,
                        onClick = { durationMs = d },
                        label = { Text("${d}ms", style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HapticAttrMode.entries.forEach { m ->
                        FilterChip(
                            selected = attrMode == m,
                            onClick = {
                                attrMode = m
                                realHaptics.attrMode = m
                                statusText = "VibrationAttributes set to ${m.label}"
                            },
                            label = { Text(m.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                ClinicalSecondaryButton(
                    text = "Pulse LRA ($amp)",
                    enabled = !busy,
                    onClick = {
                        val hal = if (replayMode) container.halForNextExam().haptics else realHaptics
                        val ts = hal.pulse(amp, durationMs)
                        statusText = "Fired amp=$amp for ${durationMs}ms at ${ts / 1_000_000L} ms (${cap.mode.name}, ${attrMode.label})"
                    },
                    modifier = Modifier.weight(1f)
                )
                ClinicalSecondaryButton(
                    text = "Stop Motor",
                    onClick = {
                        realHaptics.cancel()
                        audioHaptic.cancel()
                        statusText = "Cancelled haptic waveform"
                    },
                    modifier = Modifier.weight(0.7f)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                ClinicalSecondaryButton(
                    text = "Raw Buzz (DEFAULT)",
                    enabled = !busy,
                    onClick = {
                        val ts = realHaptics.rawBuzzDefault(durationMs)
                        statusText = "Fired raw DEFAULT_AMPLITUDE buzz (${durationMs}ms) at ${ts / 1_000_000L} ms"
                    },
                    modifier = Modifier.weight(1f)
                )
                ClinicalSecondaryButton(
                    text = "Audio-Haptic 110Hz",
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            if (!audioHaptic.isSupported()) {
                                statusText = "Audio-Haptic OGG unsupported (isHapticPlaybackSupported=false)"
                                return@launch
                            }
                            for (lv in intArrayOf(20, 120, 255)) {
                                statusText = "Path 3 Audio-Haptic 110Hz A$lv (ear check: should be silent speaker!)"
                                audioHaptic.pulse(lv, 450)
                                delay(950L)
                            }
                            audioHaptic.cancel()
                            statusText = "Path 3 110Hz OGG ramp complete (confirm zero speaker hum)."
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            val compareLevels = if (activeOverride?.lowAmpMode == true) intArrayOf(6, 24, 255) else intArrayOf(20, 120, 255)
            ClinicalSecondaryButton(
                text = "Compare A${compareLevels[0]} → A${compareLevels[1]} → A${compareLevels[2]} (Corner-Touch)",
                enabled = !busy,
                onClick = {
                    scope.launch {
                        val hal = if (replayMode) container.halForNextExam().haptics else realHaptics
                        for (lv in compareLevels) {
                            statusText = "Pulsing Corner-Touch amp=$lv ($durationMs ms, ${attrMode.label})…"
                            hal.pulse(lv, durationMs)
                            delay(durationMs.toLong() + 500L)
                        }
                        statusText = "Compare ramp complete (touch one bottom corner lightly to compare levels)."
                    }
                }
            )

            ClinicalActionButton(
                text = if (sweepRunning) "Sweeping 8 Levels…" else "Run 2s Closed-Loop LRA–IMU Sweep",
                enabled = !busy,
                onClick = {
                    scope.launch {
                        sweepRunning = true
                        sweepResult = null
                        val halHaptics = if (replayMode) container.halForNextExam().haptics else realHaptics
                        val halImu = if (replayMode) container.halForNextExam().imu else realImu
                        val sweepAmps = container.activeSweepAmps()
                        statusText = "Hold phone lightly on 2 fingers for 2.2s LRA–IMU sweep…"
                        CalibrationRunner(halHaptics, halImu, container.telemetry, sweepAmps = sweepAmps).run().collect { st ->
                            when (st) {
                                is CalibrationUiState.Sweeping -> {
                                    statusText = "Step ${st.stepIndex + 1}/${sweepAmps.size} (amp=${st.cmdAmp}, ${st.mode.name})"
                                }
                                is CalibrationUiState.Result -> {
                                    sweepResult = st.profile
                                    sweepBars = st.profile.lutGrms.copyOf()
                                    statusText = String.format(
                                        Locale.US,
                                        "%s · peak=%.1fHz · dz=%d · DR=%.1fdB · lat=%.1fms · R2=%.3f",
                                        st.profile.lraDriverMode.name,
                                        st.profile.dominantOrAliasHz,
                                        st.profile.deadzoneAmpMin,
                                        st.profile.dynamicRangeDb,
                                        st.profile.actuatorLatencyMs,
                                        st.profile.fitR2
                                    )
                                }
                                is CalibrationUiState.Error -> {
                                    statusText = "Sweep error: ${st.code}"
                                }
                                else -> Unit
                            }
                        }
                        sweepRunning = false
                    }
                }
            )

            ClinicalActionButton(
                text = if (probeRunning) probeProgress.ifBlank { "Probing All Haptic Paths…" } else "Run 5-Path Haptic HAL & IMU Probe (~16s)",
                enabled = !busy,
                onClick = {
                    scope.launch {
                        probeRunning = true
                        probeReport = null
                        probeProgress = "Hold phone lightly (do not grip) — starting probe…"
                        statusText = probeProgress
                        val rep = multiProbe.runAll { msg ->
                            probeProgress = msg
                            statusText = msg
                        }
                        probeReport = rep
                        val winner = rep.bestClinicalPathId?.let { id -> rep.results.firstOrNull { it.pathId == id } }
                        if (winner != null && (winner.verdict == ProbeVerdict.CLINICAL_PASS || winner.verdict == ProbeVerdict.COMPRESSED_PASS)) {
                            val winAttr = winner.attrModeName
                                ?.let { name -> runCatching { HapticAttrMode.valueOf(name) }.getOrNull() }
                                ?: MultiPathHapticProbe.attrModeForPath(winner.pathId)
                            val ov = VerifiedHapticOverride(
                                deviceModel = rep.deviceModel,
                                androidApi = rep.androidApi,
                                pathId = winner.pathId,
                                attrMode = winAttr,
                                verdict = winner.verdict,
                                drDb = winner.drDb,
                                lowAmpMode = winner.pathId == MultiPathHapticProbe.PATH_2D_ID,
                                timestampMs = rep.timestampMs
                            )
                            container.settings.saveVerifiedHapticOverride(ov)
                            container.syncRealHapticOverride()
                            realHaptics.applyVerifiedOverride(true, winAttr)
                            attrMode = winAttr
                            cap = realHaptics.probe()
                            container.reports.invalidateCalibrations()
                            container.updateSession { it.copy(calibration = null) }
                            statusText = String.format(
                                Locale.US,
                                "Applied IMU-Verified Path: %s (%.1f dB, %s)",
                                winner.pathId,
                                winner.drDb,
                                winAttr.label
                            )
                        } else {
                            container.settings.clearVerifiedHapticOverride()
                            container.syncRealHapticOverride()
                            realHaptics.applyVerifiedOverride(false, HapticAttrMode.DEFAULT)
                            attrMode = HapticAttrMode.DEFAULT
                            cap = realHaptics.probe()
                            statusText = "No path reached 1.8x dynamic range — ERM guard remains active."
                        }
                        probeRunning = false
                    }
                }
            )

            if (probeRunning) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = c.accent)
            }

            probeReport?.let { rep ->
                Surface(
                    color = c.surfaceAlt,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, c.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "5-Path Probe Summary · Best Clinical: ${rep.bestClinicalPathId ?: "NONE (ERM Guard)"}",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (rep.bestClinicalPathId != null) c.emerald else c.coral,
                            fontWeight = FontWeight.Bold
                        )
                        rep.results.forEach { row ->
                            val (badgeBg, badgeColor) = when (row.verdict) {
                                ProbeVerdict.CLINICAL_PASS -> c.emeraldSoft to c.emerald
                                ProbeVerdict.COMPRESSED_PASS, ProbeVerdict.DIAGNOSTIC_SCALED, ProbeVerdict.FIXED_BUZZ_OK -> c.amberSoft to c.amber
                                ProbeVerdict.FLAT_NO_SCALING, ProbeVerdict.NO_SIGNAL, ProbeVerdict.ERROR -> c.coralSoft to c.coral
                                ProbeVerdict.API_UNSUPPORTED -> c.surfaceAlt to c.textSecondary
                            }
                            Surface(
                                color = badgeBg,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = row.title,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = c.textPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = row.verdict.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = badgeColor,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    if (row.verdict != ProbeVerdict.API_UNSUPPORTED && row.verdict != ProbeVerdict.ERROR) {
                                        Text(
                                            text = String.format(
                                                Locale.US,
                                                "g: %.3f→%.3fg · DR %.1fdB (%.2fx) · R² %.2f · ρ %.2f · %.0fHz",
                                                row.gMinAboveDz,
                                                row.gMax,
                                                row.drDb,
                                                row.drRatio,
                                                row.fitR2,
                                                row.spearmanRho,
                                                row.peakHz
                                            ),
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = c.accent
                                        )
                                        if (row.perStepG.size == row.sweepAmps.size && row.gMax >= 0.02f) {
                                            val amps = row.sweepAmps
                                            val stepsStr = (1 until row.perStepG.size).joinToString(" ") { idx ->
                                                String.format(Locale.US, "A%d:%.2f", amps[idx], row.perStepG[idx])
                                            }
                                            Text(
                                                text = stepsStr,
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                color = c.textSecondary
                                            )
                                        }
                                        if (row.note.contains("mediaVol=")) {
                                            Text(
                                                text = row.note,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = c.textSecondary
                                            )
                                        }
                                    } else if (row.note.isNotBlank()) {
                                        Text(
                                            text = row.note,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = c.textSecondary
                                        )
                                    }
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            ClinicalSecondaryButton(
                                text = "Copy Probe JSON",
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("Sparsh Haptic Probe", rep.toJson()))
                                    statusText = "Copied 5-Path Probe JSON to clipboard!"
                                },
                                modifier = Modifier.weight(1f)
                            )
                            ClinicalSecondaryButton(
                                text = "Share Probe JSON",
                                onClick = {
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "Sparsh 5-Path Haptic Probe (${rep.deviceModel})")
                                        putExtra(Intent.EXTRA_TEXT, rep.toJson())
                                    }
                                    context.startActivity(Intent.createChooser(share, "Share Haptic Probe JSON"))
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            sweepResult?.let { res ->
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                ) {
                    val maxG = (sweepBars.maxOrNull() ?: 1f).coerceAtLeast(0.05f)
                    val barW = size.width / 8f
                    val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                    drawLine(c.border, Offset(0f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), strokeWidth = 1f, pathEffect = dash)
                    for (i in 0 until 8) {
                        val hFrac = (sweepBars[i] / maxG).coerceIn(0.05f, 1f)
                        val barH = hFrac * size.height
                        drawRoundRect(
                            color = c.accent,
                            topLeft = Offset(i * barW + 6f, size.height - barH),
                            size = Size((barW - 12f).coerceAtLeast(4f), barH),
                            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                        )
                    }
                }
                val lutText = res.lutAmps.indices.joinToString(" · ") { idx ->
                    String.format(Locale.US, "A%d:%.3fg", res.lutAmps[idx], res.lutGrms[idx])
                }
                Text(
                    text = "IMU LUT: $lutText",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = c.accent
                )
            }

            Text(text = statusText, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
        }
    }
}

@Composable
private fun ImuLiveStreamCard(
    container: AppContainer,
    realImu: RealImuSource,
    replayMode: Boolean
) {
    val c = LocalSparshColors.current
    val scope = rememberCoroutineScope()
    var streaming by remember { mutableStateOf(false) }
    var imuStatus by remember { mutableStateOf("Stopped") }
    var actualHz by remember { mutableFloatStateOf(0f) }
    var jitterMs by remember { mutableFloatStateOf(0f) }
    var samplesCount by remember { mutableIntStateOf(0) }
    var accelReadout by remember { mutableStateOf("ax=0.00  ay=0.00  az=0.00 m/s²") }
    var gyroReadout by remember { mutableStateOf("gx=0.000 gy=0.000 gz=0.000 rad/s") }
    var swayDeltaReadout by remember { mutableStateOf("Sway delta (auto-zeroed, ±3.0 m/s²): 0.00 m/s²") }
    val wavePoints = remember { mutableStateListOf<Float>() }
    var streamJob by remember { mutableStateOf<Job?>(null) }

    SparshCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "3. Live 6-Axis IMU Stream & Rate Check",
                style = MaterialTheme.typography.titleMedium,
                color = c.textPrimary
            )
            BenchKvRow("Stream Status", "$imuStatus · $samplesCount samples")
            BenchKvRow("Sample Rate / Jitter", String.format(Locale.US, "%.1f Hz / %.2f ms", actualHz, jitterMs))
            Text(text = accelReadout, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = c.accent)
            Text(text = gyroReadout, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = c.textSecondary)
            Text(text = swayDeltaReadout, style = MaterialTheme.typography.labelSmall, color = c.emerald)

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
            ) {
                val midY = size.height / 2f
                val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                drawLine(c.borderStrong, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1f)
                drawLine(c.border, Offset(0f, size.height * 0.25f), Offset(size.width, size.height * 0.25f), strokeWidth = 1f, pathEffect = dash)
                drawLine(c.border, Offset(0f, size.height * 0.75f), Offset(size.width, size.height * 0.75f), strokeWidth = 1f, pathEffect = dash)
                if (wavePoints.size > 1) {
                    val path = Path()
                    val stepX = size.width / (wavePoints.size - 1).coerceAtLeast(1)
                    wavePoints.forEachIndexed { idx, v ->
                        val normY = (midY - (v / 3.0f).coerceIn(-1f, 1f) * (midY * 0.90f))
                        if (idx == 0) path.moveTo(0f, normY) else path.lineTo(idx * stepX, normY)
                    }
                    drawPath(path = path, color = c.emerald, style = Stroke(width = 3.5f))
                }
            }

            ClinicalActionButton(
                text = if (streaming) "Stop IMU Stream" else "Start Live IMU Stream",
                onClick = {
                    if (streaming) {
                        streamJob?.cancel()
                        streamJob = null
                        runCatching { realImu.stop() }
                        runCatching { container.halForNextExam().imu.stop() }
                        streaming = false
                        imuStatus = "Stopped"
                    } else {
                        wavePoints.clear()
                        val activeImu = if (replayMode) container.halForNextExam().imu else realImu
                        when (val startRes = activeImu.start()) {
                            is Outcome.Ok -> {
                                streaming = true
                                imuStatus = "Active (${startRes.value.grantedRate.name})"
                                streamJob = scope.launch {
                                    var baseInit = false
                                    var baseAx = 0f
                                    var baseAy = 0f
                                    var baseAz = 0f
                                    while (isActive && streaming) {
                                        delay(80L)
                                        val ring = activeImu.ring
                                        val stats = HackMatrixDspBenchmark.measureRingStats(ring)
                                        val n = stats.sampleCount
                                        samplesCount = n
                                        actualHz = stats.rateHz
                                        jitterMs = stats.jitterMs
                                        container.telemetry.update { it.copy(imuActualHz = actualHz, imuJitterMs = jitterMs) }
                                        if (n > 0) {
                                            val last = n - 1
                                            val ax = ring.axAt(last)
                                            val ay = ring.ayAt(last)
                                            val az = ring.azAt(last)
                                            val gx = ring.gxAt(last)
                                            val gy = ring.gyAt(last)
                                            val gz = ring.gzAt(last)
                                            if (!baseInit) {
                                                baseAx = ax; baseAy = ay; baseAz = az
                                                baseInit = true
                                            }
                                            val dax = ax - baseAx
                                            val day = ay - baseAy
                                            val daz = az - baseAz
                                            val mag = kotlin.math.sqrt((dax * dax + day * day + daz * daz).toDouble()).toFloat()
                                            val signedDelta = if (abs(dax) >= abs(daz)) dax else daz
                                            accelReadout = String.format(Locale.US, "ax=%.2f  ay=%.2f  az=%.2f m/s²", ax, ay, az)
                                            gyroReadout = String.format(Locale.US, "gx=%.3f gy=%.3f gz=%.3f rad/s", gx, gy, gz)
                                            swayDeltaReadout = String.format(Locale.US, "Sway delta (auto-zeroed, ±3.0 m/s²): %.2f m/s²", mag)
                                            wavePoints.add(signedDelta)
                                            if (wavePoints.size > 90) wavePoints.removeAt(0)
                                        }
                                    }
                                }
                            }
                            is Outcome.Unavailable -> {
                                imuStatus = "Unavailable: ${startRes.code}"
                            }
                            is Outcome.Retry -> Unit
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun AudioMicVolumeTtsCard(
    container: AppContainer,
    volumeResponses: SharedFlow<Boolean>,
    volCaptureEnabled: Boolean,
    onToggleVolCapture: (Boolean) -> Unit
) {
    val c = LocalSparshColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var hasMicPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    var micRecording by remember { mutableStateOf(false) }
    var micLevelDb by remember { mutableFloatStateOf(-90f) }
    var micSummary by remember { mutableStateOf("Tap Start Mic Test to verify 16 kHz RAM capture") }
    var maskingStatus by remember { mutableStateOf(container.maskingController.probeMaskingState().name) }
    var ttsStatus by remember { mutableStateOf("Ready") }
    var volUpCount by remember { mutableIntStateOf(0) }
    var volDownCount by remember { mutableIntStateOf(0) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasMicPerm = granted
        if (!granted) micSummary = "Microphone permission denied — enable in Android Settings"
    }

    LaunchedEffect(volCaptureEnabled) {
        if (!volCaptureEnabled) return@LaunchedEffect
        volumeResponses.collect { feltYes ->
            if (feltYes) volUpCount++ else volDownCount++
        }
    }

    LaunchedEffect(micRecording) {
        while (micRecording && container.audioRecorder.isRecording()) {
            micLevelDb = container.audioRecorder.liveLevelDbfs
            delay(80L)
        }
    }

    SparshCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "4. Earphones, 16 kHz Mic, Offline TTS & Volume Keys",
                style = MaterialTheme.typography.titleMedium,
                color = c.textPrimary
            )

            // Earphones-only pink noise
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ClinicalSecondaryButton(
                    text = "Test Earphone Masking (1s)",
                    onClick = {
                        scope.launch {
                            val st = container.maskingController.startIfEarphonesConnected()
                            maskingStatus = if (st == AcousticMaskingState.EARPHONES_ACTIVE) {
                                "EARPHONES_ACTIVE (pink noise playing 1s)"
                            } else {
                                "UNMASKED_QUIET_ROOM (speaker locked off)"
                            }
                            if (st == AcousticMaskingState.EARPHONES_ACTIVE) {
                                delay(1000L)
                                container.maskingController.stop()
                                maskingStatus = "EARPHONES_ACTIVE (1s test complete)"
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
            Text(text = "Masking: $maskingStatus", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)

            // 16 kHz Microphone VU Meter
            val vuNorm = ((micLevelDb + 60f) / 60f).coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { if (micRecording) vuNorm else 0f },
                modifier = Modifier.fillMaxWidth().height(8.dp),
                color = if (vuNorm > 0.7f) c.emerald else c.accent
            )
            Text(
                text = if (micRecording) String.format(Locale.US, "Live Mic Level: %.1f dBFS", micLevelDb) else micSummary,
                style = MaterialTheme.typography.labelSmall,
                color = c.textSecondary
            )
            ClinicalSecondaryButton(
                text = when {
                    !hasMicPerm -> "Grant Mic Permission & Test"
                    micRecording -> "Stop 16 kHz Mic Test"
                    else -> "Start 16 kHz RAM Mic Test"
                },
                onClick = {
                    if (!hasMicPerm) {
                        permLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    } else if (micRecording) {
                        val wav = container.audioRecorder.stop()
                        micRecording = false
                        micSummary = if (wav != null) {
                            "Captured ${wav.size} bytes WAV in RAM cleanly (0 disk writes)"
                        } else {
                            "Recording stopped (silence guard dropped < -50 dBFS or < 0.5 s)"
                        }
                    } else {
                        when (val res = container.audioRecorder.start { wav ->
                            scope.launch {
                                micRecording = false
                                micSummary = if (wav != null) {
                                    "Auto-stopped at 20s: ${wav.size} bytes WAV in RAM"
                                } else {
                                    "Auto-stopped (silence guard)"
                                }
                            }
                        }) {
                            is Outcome.Ok -> {
                                micRecording = true
                                micSummary = "Listening in RAM..."
                            }
                            is Outcome.Unavailable -> micSummary = "Mic unavailable: ${res.code}"
                            is Outcome.Retry -> Unit
                        }
                    }
                }
            )

            // Offline TTS EN/HI
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                ClinicalSecondaryButton(
                    text = "Speak EN TTS",
                    onClick = {
                        val res = container.offlineTts.speak(listOf("Sparsh hardware voice check passed."), "en")
                        ttsStatus = "EN TTS: ${res::class.simpleName}"
                    },
                    modifier = Modifier.weight(1f)
                )
                ClinicalSecondaryButton(
                    text = "Speak HI TTS",
                    onClick = {
                        val res = container.offlineTts.speak(
                            lines = listOf("स्पर्श ऑफ़लाइन आवाज़ जाँच सफल।"),
                            lang = "hi",
                            fallbackEnglishLines = listOf("Hindi voice missing locally; English offline fallback active.")
                        )
                        ttsStatus = "HI TTS: ${res::class.simpleName}"
                    },
                    modifier = Modifier.weight(1f)
                )
            }
            Text(text = ttsStatus, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)

            // Volume + / - hardware buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Capture Volume Keys: Vol+ [$volUpCount] · Vol- [$volDownCount]",
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                Switch(checked = volCaptureEnabled, onCheckedChange = onToggleVolCapture)
            }
        }
    }
}

@Composable
private fun CopilotWarmupCard(
    container: AppContainer,
    scope: kotlinx.coroutines.CoroutineScope
) {
    val c = LocalSparshColors.current
    var running by remember { mutableStateOf(false) }
    var resultText by remember { mutableStateOf("Model status: ${container.coPilot.availability().name}") }

    SparshCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "5. Phase-B Gemma 3n E2B Inference Bench",
                style = MaterialTheme.typography.titleMedium,
                color = c.textPrimary
            )
            Text(
                text = "Path: ${container.coPilot.modelFile().absolutePath}",
                style = MaterialTheme.typography.labelSmall,
                color = c.textSecondary
            )
            Text(text = resultText, style = MaterialTheme.typography.labelSmall, color = c.accent)
            ClinicalSecondaryButton(
                text = if (running) "Running Phase A->B Barrier + AI…" else "Test 2-Phase Barrier & Gemma 3n",
                enabled = !running,
                onClick = {
                    scope.launch {
                        running = true
                        container.lifecycle.closePhaseA { container.releasePhaseAHardware() }
                        val profile = PatientProfile(
                            profileId = "bench-ai",
                            displayName = "Bench Test",
                            ageYears = 50,
                            sex = "M",
                            waistCm = 94f,
                            activityLevel = 20,
                            familyHistoryPts = 0,
                            isKnownDiabetic = false,
                            hasKnownPadOrClaudication = false,
                            hasVisibleFootDeformity = false,
                            hasPriorUlcerOrAmputation = false,
                            hasEndStageRenalDisease = false,
                            dnsSymptoms = DnsSymptoms(),
                            preferredLang = "en"
                        )
                        val sensory = SensoryExamResult.incomplete(
                            site = ExamSite.FINGERTIP_DEMO,
                            posture = ExamPosture.CORNER_TOUCH_DEMO
                        )
                        val inputs = FusionInputs(profile, sensory, null, emptyList(), System.currentTimeMillis())
                        val core = ClinicalFusion.evaluate(inputs)
                        val rep = ClinicalFusion.assemble(
                            sessionId = "bench-ai-${System.currentTimeMillis()}",
                            inputs = inputs,
                            core = core,
                            carePlan = DeterministicCarePlan.render(core, false),
                            calibrationSummaryJson = "{}",
                            telemetrySnapshotJson = "{}",
                            symptomChips = emptyList()
                        )
                        if (rep is Outcome.Ok) {
                            container.coPilot.generate(
                                CarePlanRequest(
                                    report = rep.value,
                                    isKnownDiabetic = false,
                                    audioWav = null,
                                    symptomChips = emptyList(),
                                    preferredLang = "en"
                                )
                            ).collect { ev ->
                                when (ev) {
                                    is CoPilotEvent.Loading -> resultText = "Loading on ${ev.backend}..."
                                    is CoPilotEvent.Partial -> resultText = String.format(Locale.US, "Streaming %.1f tok/s…", ev.tokensPerSecond)
                                    is CoPilotEvent.Done -> resultText = String.format(Locale.US, "PASS (%s): TTFT %d ms · %.1f tok/s", ev.backend, ev.ttftMs, ev.tokensPerSecond)
                                    is CoPilotEvent.Fallback -> resultText = "Template Fallback (${ev.reason}): Deterministic plan verified"
                                }
                            }
                        }
                        container.coPilot.release()
                        running = false
                    }
                }
            )
        }
    }
}

@Composable
private fun HackMatrixSuiteTab(
    container: AppContainer,
    onOpenTraceCollector: () -> Unit
) {
    val c = LocalSparshColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    val liveRows = remember { mutableStateListOf<HackMatrixRow>() }
    var suiteReport by remember { mutableStateOf<HackMatrixSuiteReport?>(null) }

    SparshCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "HackMatrix Performance & NFR Suite",
                style = MaterialTheme.typography.titleMedium,
                color = c.textPrimary
            )
            Text(
                text = "Measures DSP <0.5ms, 0-GC sensor loop, IMU rate, LRA sweep, PSS memory barrier, UI FPS/jank, PDF/QR ms, zero-egress lock, and thermal headroom on device.",
                style = MaterialTheme.typography.bodyMedium,
                color = c.textSecondary
            )
            ClinicalActionButton(
                text = if (running) "Running HackMatrix (HM-01..HM-09)…" else "Run Full HackMatrix Benchmark",
                enabled = !running,
                onClick = {
                    scope.launch {
                        running = true
                        liveRows.clear()
                        suiteReport = null
                        val report = HackMatrixBenchmarkRunner(container).runAll { row ->
                            liveRows += row
                        }
                        suiteReport = report
                        running = false
                    }
                }
            )

            suiteReport?.let { rep ->
                Surface(
                    color = c.surfaceAlt,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (rep.passedCount == rep.totalCount) c.emerald else c.amber),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "${rep.passedCount} / ${rep.totalCount} PASS · ${rep.model} (API ${rep.androidApi}) · HAL=${rep.halMode}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (rep.passedCount == rep.totalCount) c.emerald else c.amber,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
    }

    liveRows.forEach { row ->
        val badgeColor = when (row.status) {
            MetricStatus.PASS -> c.emerald
            MetricStatus.WARN -> c.amber
            MetricStatus.FAIL -> c.coral
        }
        Surface(
            color = c.surface,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${row.code} · ${row.title}",
                        style = MaterialTheme.typography.labelLarge,
                        color = c.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = row.status.name,
                        style = MaterialTheme.typography.labelLarge,
                        color = badgeColor
                    )
                }
                Text(
                    text = "Measured: ${row.measured}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    color = c.accent
                )
                Text(
                    text = "Target: ${row.target} · ${row.detail}",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textSecondary
                )
            }
        }
    }

    suiteReport?.jsonFile?.let { file ->
        ClinicalSecondaryButton(
            text = "Share HackMatrix Report JSON",
            onClick = {
                val uri = FileProvider.getUriForFile(context, "com.sparsh.app.fileprovider", file)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Share HackMatrix Benchmark Report"))
            }
        )
    }

    ClinicalSecondaryButton(
        text = "Open 7-Preset Raw IMU & LRA Trace Collector",
        onClick = onOpenTraceCollector
    )
}

@Composable
private fun BenchKvRow(label: String, value: String) {
    val c = LocalSparshColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = c.textSecondary,
            modifier = Modifier.weight(0.42f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = c.textPrimary,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.58f)
        )
    }
}
