package com.sparsh.app.ui.exam

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.sparsh.app.AppContainer
import com.sparsh.app.R
import com.sparsh.app.ui.common.AnimatedExamBanner
import com.sparsh.app.ui.common.ClinicalActionButton
import com.sparsh.app.ui.common.ClinicalSecondaryButton
import com.sparsh.app.ui.common.SectionKicker
import com.sparsh.app.ui.common.SparshCard
import com.sparsh.app.ui.common.SparshProgressBar
import com.sparsh.app.ui.components.CouplingSweetSpotArcGauge
import com.sparsh.app.ui.components.EditorialTopBar
import com.sparsh.app.ui.components.InteractivePostureDiagram
import com.sparsh.app.ui.components.ObsidianInstrumentCard
import com.sparsh.app.ui.components.PulsingRenderFrame
import com.sparsh.app.ui.components.ScreeningStepHeaderRail
import com.sparsh.app.ui.components.SparshStatusPill
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.dsp.model.AcousticMaskingState
import com.sparsh.dsp.model.ClinicalConstants
import com.sparsh.dsp.model.ExamPosture
import com.sparsh.dsp.model.ExamSite
import com.sparsh.dsp.model.LraDriverMode
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.SensoryExamResult
import com.sparsh.sensors.SensoryExamRunner
import kotlinx.coroutines.flow.SharedFlow

@Composable
fun SensoryExamScreen(
    container: AppContainer,
    volumeResponses: SharedFlow<Boolean>,
    onBindVolumeCapture: (Boolean) -> Unit,
    onOpenHud: () -> Unit,
    onBack: () -> Unit,
    onRedirectCalibration: () -> Unit = onBack,
    onComplete: (SensoryExamResult) -> Unit
) {
    val c = LocalSparshColors.current
    val context = LocalContext.current
    val session by container.session.collectAsState()
    val lang by container.settings.preferredLangFlow.collectAsState()
    val replayMode by container.settings.replayModeFlow.collectAsState()
    val bgStopEpoch by container.backgroundStopEpoch.collectAsState()
    val initialBgEpoch = remember { bgStopEpoch }
    val replayEffective = replayMode || session.useReplayHal

    val cal = session.calibration
    if (cal == null || !container.isCalibrationValidForCurrentHal(cal)) {
        LaunchedEffect(cal?.calibrationId, replayEffective) {
            container.updateSession { it.copy(calibration = null) }
            onRedirectCalibration()
        }
        return
    }

    var started by remember(session.site) { mutableStateOf(session.site == ExamSite.FINGERTIP_DEMO) }
    var runKey by remember { mutableIntStateOf(0) }
    var bgInterrupted by remember { mutableStateOf(false) }

    val runner = remember(cal.calibrationId, session.site, session.posture, replayEffective, runKey) {
        val hal = container.halForNextExam()
        SensoryExamRunner(
            haptics = hal.haptics,
            imu = hal.imu,
            profile = cal,
            site = session.site,
            posture = session.posture,
            maskingController = container.maskingController,
            seed = if (replayEffective) 20261217L else System.currentTimeMillis()
        )
    }

    val ui by runner.ui.collectAsState()
    var voiceEnabled by remember { mutableStateOf(false) }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        voiceEnabled = granted && container.voiceListener.isAvailable()
    }

    DisposableEffect(runner) {
        onDispose {
            container.voiceListener.stop()
            runner.abort()
        }
    }

    DisposableEffect(started) {
        onBindVolumeCapture(started)
        onDispose {
            onBindVolumeCapture(false)
        }
    }

    LaunchedEffect(volumeResponses, started, runner) {
        if (!started) return@LaunchedEffect
        volumeResponses.collect { felt ->
            if (runner.ui.value.phase == "RESPONSE") {
                container.voiceListener.stop()
                runner.answer(felt, "VOL_KEY")
            }
        }
    }

    LaunchedEffect(ui.phase, voiceEnabled, started) {
        if (started && voiceEnabled && ui.phase == "RESPONSE") {
            container.voiceListener.listenOnce(
                preferredLang = lang,
                onDecision = { ans -> runner.answer(ans, "VOICE") },
                onUnavailable = { /* keep touch + volume keys active */ }
            )
        } else if (ui.phase != "RESPONSE") {
            container.voiceListener.stop()
        }
    }

    LaunchedEffect(bgStopEpoch) {
        if (bgStopEpoch > initialBgEpoch && started && ui.phase != "COMPLETE") {
            bgInterrupted = true
            container.voiceListener.stop()
            runner.abort()
        }
    }

    LaunchedEffect(started, runner) {
        if (!started) return@LaunchedEffect
        bgInterrupted = false
        container.lifecycle.enterPhaseA()
        val outcome = runner.run()
        when (outcome) {
            is Outcome.Ok -> {
                if (!bgInterrupted) {
                    container.updateSession { it.copy(sensory = outcome.value) }
                    onComplete(outcome.value)
                }
            }
            is Outcome.Retry, is Outcome.Unavailable -> Unit
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
    ) {
        EditorialTopBar(
            title = stringResource(R.string.sensory_title),
            subtitle = "${session.site.name} · ${session.posture.name}",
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
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ScreeningStepHeaderRail(activeStep = 2)
                    if (started) {
                        CouplingSweetSpotArcGauge(
                            couplingRatio = ui.couplingRatio,
                            contactState = ui.contactState
                        )
                    } else {
                        Text(
                            text = "Prepare Light Corner Touch",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }
            }
            if (!started) {
                SparshCard(elevationDp = 2.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "Position Phone Lightly Before Starting",
                            style = MaterialTheme.typography.titleMedium,
                            color = c.textPrimary
                        )
                        if (session.site != ExamSite.FINGERTIP_DEMO) {
                            PulsingRenderFrame(
                                drawableRes = R.drawable.sparsh_hallux_glass,
                                contentDescription = "Big toe resting lightly against phone corner",
                                aspectRatio = 16f / 9.5f,
                                cornerRadius = 14.dp,
                                pulseOrigin = Offset(0.56f, 0.72f),
                                pulseColor = Color(0xFF10B981),
                                overlayBadge = "0.45× – 0.98× Sweet Spot"
                            )
                        }
                        InteractivePostureDiagram(site = session.site, posture = session.posture)
                        Text(
                            text = if (session.posture == ExamPosture.FLOOR_REST_HOME) {
                                "Rest the foot flat on the floor. Gently touch the bottom corner of the phone against the side/pad of the ${if (session.site == ExamSite.HALLUX_LEFT) "left" else "right"} big toe without pressing hard."
                            } else {
                                "Rest one corner of the phone lightly on the skin (45%–98% transmission ratio). Avoid squeezing or lifting in air."
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = c.textSecondary
                        )
                        Text(
                            text = if (ui.acousticMasking == AcousticMaskingState.EARPHONES_ACTIVE) {
                                stringResource(R.string.masking_earphones_active)
                            } else {
                                stringResource(R.string.masking_quiet_room)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (ui.acousticMasking == AcousticMaskingState.EARPHONES_ACTIVE) c.emerald else c.textSecondary
                        )
                    }
                }
                ClinicalActionButton(
                    text = "Begin Sensory Exam",
                    containerColor = c.emerald,
                    contentColor = Color.White,
                    onClick = { started = true }
                )
                ClinicalSecondaryButton(
                    text = stringResource(R.string.sensory_skip),
                    onClick = {
                        val isMeasured = cal.lraDriverMode == LraDriverMode.API_36_ENVELOPE ||
                            cal.lraDriverMode == LraDriverMode.AUDIO_HAPTIC_OGG
                        val incomplete = SensoryExamResult.incomplete(
                            site = session.site,
                            fEstHz = if (isMeasured && cal.targetFreqHz.isFinite()) cal.targetFreqHz else ClinicalConstants.F_EST_DEFAULT_HZ,
                            fEstIsMeasured = isMeasured,
                            acousticMasking = ui.acousticMasking,
                            posture = session.posture
                        )
                        container.updateSession { it.copy(sensory = incomplete) }
                        onComplete(incomplete)
                    }
                )
            } else {
                // Progress & Sham badge
                SparshCard(elevationDp = 2.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Trial ${ui.trialNumber} / ~${ui.estimatedTotal}",
                                style = MaterialTheme.typography.titleMedium,
                                color = c.textPrimary
                            )
                            if (ui.lastShamVerified) {
                                SparshStatusPill(
                                    label = "0% Sham Verified",
                                    fgColor = c.emerald,
                                    bgColor = c.emeraldSoft,
                                    showDot = true
                                )
                            }
                        }
                        SparshProgressBar(
                            progress = (ui.trialNumber / ui.estimatedTotal.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f),
                            color = c.accent
                        )
                        Text(
                            text = if (ui.acousticMasking == AcousticMaskingState.EARPHONES_ACTIVE) {
                                stringResource(R.string.masking_earphones_active)
                            } else {
                                stringResource(R.string.masking_quiet_room)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (ui.acousticMasking == AcousticMaskingState.EARPHONES_ACTIVE) c.emerald else c.textSecondary
                        )
                    }
                }

                AnimatedExamBanner(visible = ui.phase == "PAUSED_OVERDAMPED") {
                    SparshCard(borderColor = c.coral.copy(alpha = 0.4f), backgroundColor = c.coralSoft, elevationDp = 0.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.sensory_overdamped), style = MaterialTheme.typography.bodyLarge, color = c.coral)
                            ClinicalActionButton(
                                text = stringResource(R.string.sensory_resume),
                                containerColor = c.coral,
                                contentColor = Color.White,
                                onClick = { runner.resumeAfterPause() }
                            )
                        }
                    }
                }

                AnimatedExamBanner(visible = ui.freeAirWarning) {
                    SparshCard(borderColor = c.amber.copy(alpha = 0.4f), backgroundColor = c.amberSoft, elevationDp = 0.dp) {
                        Text(stringResource(R.string.sensory_free_air), style = MaterialTheme.typography.bodyMedium, color = c.amber)
                    }
                }

                AnimatedExamBanner(visible = ui.phase == "PAUSED_TIMEOUT") {
                    SparshCard(borderColor = c.amber.copy(alpha = 0.4f), backgroundColor = c.amberSoft, elevationDp = 0.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Exam paused due to inactivity.", style = MaterialTheme.typography.bodyMedium, color = c.amber)
                            ClinicalActionButton(
                                text = stringResource(R.string.sensory_resume),
                                onClick = { runner.resumeAfterPause() }
                            )
                        }
                    }
                }

                // Live 60-bin Bayesian QUEST+ Posterior Curve
                SparshCard(elevationDp = 2.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionKicker("Live QUEST+ Posterior Belief (60 bins)")
                        Surface(
                            color = c.bg,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, c.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            PosteriorHistogram(
                                curve = ui.marginalCurve,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(104.dp)
                                    .padding(8.dp)
                            )
                        }
                    }
                }

                if (session.posture == ExamPosture.FLOOR_REST_HOME) {
                    SparshCard(elevationDp = 1.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.sensory_voice_toggle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = voiceEnabled,
                                onCheckedChange = { enable ->
                                    if (enable) {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) {
                                            voiceEnabled = true
                                        } else {
                                            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    } else {
                                        voiceEnabled = false
                                        container.voiceListener.stop()
                                    }
                                }
                            )
                        }
                    }
                }

                if (bgInterrupted) {
                    SparshCard(borderColor = c.amber, backgroundColor = c.amberSoft, elevationDp = 0.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Exam paused because the app moved to the background.", color = c.amber, style = MaterialTheme.typography.bodyMedium)
                            ClinicalActionButton(
                                text = "Restart Sensory Exam",
                                onClick = {
                                    bgInterrupted = false
                                    runKey++
                                }
                            )
                        }
                    }
                }

                ui.errorCode?.let { err ->
                    SparshCard(borderColor = c.coral, backgroundColor = c.coralSoft, elevationDp = 0.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Sensory sensor error: $err", color = c.coral, style = MaterialTheme.typography.bodyMedium)
                            ClinicalActionButton(
                                text = "Retry Sensory Exam",
                                onClick = { runKey++ }
                            )
                        }
                    }
                }

                val waitingResponse = ui.phase == "RESPONSE"
                ClinicalActionButton(
                    text = if (ui.pulsingNow) "Listen / Feel Pulse…" else stringResource(R.string.sensory_yes),
                    enabled = waitingResponse,
                    containerColor = c.emerald,
                    contentColor = Color.White,
                    onClick = {
                        container.voiceListener.stop()
                        runner.answer(true, "TOUCH")
                    }
                )
                ClinicalSecondaryButton(
                    text = stringResource(R.string.sensory_no),
                    enabled = waitingResponse,
                    borderColor = c.accent,
                    textColor = c.accent,
                    onClick = {
                        container.voiceListener.stop()
                        runner.answer(false, "TOUCH")
                    }
                )
                ClinicalSecondaryButton(
                    text = stringResource(R.string.sensory_skip),
                    onClick = {
                        runner.abort()
                        val isMeasured = cal.lraDriverMode == LraDriverMode.API_36_ENVELOPE ||
                            cal.lraDriverMode == LraDriverMode.AUDIO_HAPTIC_OGG
                        val incomplete = SensoryExamResult.incomplete(
                            site = session.site,
                            fEstHz = if (isMeasured && cal.targetFreqHz.isFinite()) cal.targetFreqHz else ClinicalConstants.F_EST_DEFAULT_HZ,
                            fEstIsMeasured = isMeasured,
                            acousticMasking = ui.acousticMasking,
                            posture = session.posture
                        )
                        container.updateSession { it.copy(sensory = incomplete) }
                        onComplete(incomplete)
                    }
                )
                Spacer(modifier = Modifier.height(72.dp))
            }
        }
    }
}

@Composable
private fun PosteriorHistogram(curve: FloatArray, modifier: Modifier = Modifier) {
    val c = LocalSparshColors.current
    Canvas(modifier = modifier) {
        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
        for (g in 1..2) {
            val gy = size.height * (g / 3f)
            drawLine(c.border, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f, pathEffect = dash)
        }
        if (curve.isEmpty()) return@Canvas
        val maxVal = (curve.maxOrNull() ?: 0.05f).coerceAtLeast(1e-4f)
        val path = Path()
        val fill = Path()
        fill.moveTo(0f, size.height)
        for (i in curve.indices) {
            val x = (i.toFloat() / (curve.size - 1).coerceAtLeast(1)) * size.width
            val y = size.height - (curve[i] / maxVal) * (size.height * 0.88f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            fill.lineTo(x, y)
        }
        fill.lineTo(size.width, size.height)
        fill.close()
        drawPath(
            fill,
            brush = Brush.verticalGradient(
                colors = listOf(c.accent.copy(alpha = 0.28f), c.accent.copy(alpha = 0.03f))
            )
        )
        drawPath(path, color = c.accent, style = Stroke(width = 3f))
    }
}
