package com.sparsh.app.ui.exam

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.sparsh.app.AppContainer
import com.sparsh.app.R
import com.sparsh.app.ui.common.AnimatedExamBanner
import com.sparsh.app.ui.common.ClinicalActionButton
import com.sparsh.app.ui.common.ClinicalSecondaryButton
import com.sparsh.app.ui.common.MotionTokens
import com.sparsh.app.ui.common.SparshCard
import com.sparsh.app.ui.common.SparshTopBar
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.dsp.model.AcousticMaskingState
import com.sparsh.dsp.model.ContactState
import com.sparsh.dsp.model.ExamPosture
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.SensoryExamResult
import com.sparsh.sensors.SensoryExamRunner
import com.sparsh.sensors.SensoryUiState
import kotlinx.coroutines.flow.SharedFlow
import java.util.Locale

@Composable
fun SensoryExamScreen(
    container: AppContainer,
    volumeResponses: SharedFlow<Boolean>,
    onBindVolumeCapture: (Boolean) -> Unit,
    onOpenHud: () -> Unit,
    onBack: () -> Unit,
    onComplete: (SensoryExamResult) -> Unit
) {
    val c = LocalSparshColors.current
    val context = LocalContext.current
    val session by container.session.collectAsState()
    val lang by container.settings.preferredLangFlow.collectAsState()

    val cal = session.calibration
    if (cal == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    val runner = remember(cal.calibrationId, session.site, session.posture) {
        val hal = container.halForNextExam()
        SensoryExamRunner(
            haptics = hal.haptics,
            imu = hal.imu,
            profile = cal,
            site = session.site,
            posture = session.posture,
            maskingController = container.maskingController
        )
    }

    val ui by runner.ui.collectAsState()
    var voiceEnabled by remember { mutableStateOf(false) }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        voiceEnabled = granted && container.voiceListener.isAvailable()
    }

    DisposableEffect(Unit) {
        onBindVolumeCapture(true)
        onDispose {
            onBindVolumeCapture(false)
            container.voiceListener.stop()
            runner.abort()
        }
    }

    LaunchedEffect(volumeResponses) {
        volumeResponses.collect { felt ->
            if (runner.ui.value.phase == "RESPONSE") {
                container.voiceListener.stop()
                runner.answer(felt, "VOL_KEY")
            }
        }
    }

    LaunchedEffect(ui.phase, voiceEnabled) {
        if (voiceEnabled && ui.phase == "RESPONSE") {
            container.voiceListener.listenOnce(
                preferredLang = lang,
                onDecision = { ans -> runner.answer(ans, "VOICE") },
                onUnavailable = { /* stay responsive on touch & volume keys */ }
            )
        } else if (ui.phase != "RESPONSE") {
            container.voiceListener.stop()
        }
    }

    LaunchedEffect(runner) {
        container.lifecycle.enterPhaseA()
        val outcome = runner.run()
        when (outcome) {
            is Outcome.Ok -> {
                container.updateSession { it.copy(sensory = outcome.value) }
                onComplete(outcome.value)
            }
            is Outcome.Retry, is Outcome.Unavailable -> Unit
        }
    }

    val ratioAnimated by animateFloatAsState(
        targetValue = (ui.couplingRatio / 1.2f).coerceIn(0f, 1f),
        animationSpec = MotionTokens.clinicalSpring(),
        label = "coupling_ratio_anim"
    )

    Scaffold(
        containerColor = c.bg,
        topBar = {
            SparshTopBar(
                title = stringResource(R.string.sensory_title),
                profileLabel = "${session.site.name} · ${session.posture.name}",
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Progress & Sham badge
            SparshCard {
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
                            Surface(
                                color = c.emerald.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, c.emerald)
                            ) {
                                Text(
                                    text = "0% Sham Verified",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.emerald,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    LinearProgressIndicator(
                        progress = { (ui.trialNumber / ui.estimatedTotal.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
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

            // Live Contact Coupling Guard meter
            SparshCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Skin Coupling Ratio", style = MaterialTheme.typography.labelLarge, color = c.textPrimary)
                        val stateColor = when (ui.contactState) {
                            ContactState.OPTIMAL_LIGHT_TOUCH -> c.emerald
                            ContactState.OVER_DAMPED -> c.coral
                            ContactState.MOTION_ARTIFACT, ContactState.FREE_AIR_NO_CONTACT -> c.amber
                        }
                        Text(
                            text = String.format(Locale.US, "%.2fx · %s", ui.couplingRatio, ui.contactState.name),
                            style = MaterialTheme.typography.labelSmall,
                            color = stateColor
                        )
                    }
                    LinearProgressIndicator(
                        progress = { ratioAnimated },
                        modifier = Modifier.fillMaxWidth(),
                        color = when (ui.contactState) {
                            ContactState.OPTIMAL_LIGHT_TOUCH -> c.emerald
                            ContactState.OVER_DAMPED -> c.coral
                            else -> c.amber
                        }
                    )
                    Text(
                        text = if (ui.posture == ExamPosture.FLOOR_REST_HOME) {
                            "Foot resting on floor, top corner of phone gently touching toe."
                        } else {
                            "Hold bottom corner lightly against skin (0.45x–0.94x ideal)."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textSecondary
                    )
                }
            }

            AnimatedExamBanner(visible = ui.phase == "PAUSED_OVERDAMPED") {
                SparshCard(borderColor = c.coral, backgroundColor = c.coral.copy(alpha = 0.14f)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.sensory_overdamped), style = MaterialTheme.typography.bodyLarge, color = c.coral)
                        ClinicalActionButton(
                            text = stringResource(R.string.sensory_resume),
                            containerColor = c.coral,
                            contentColor = c.textPrimary,
                            onClick = { runner.resumeAfterPause() }
                        )
                    }
                }
            }

            AnimatedExamBanner(visible = ui.freeAirWarning) {
                SparshCard(borderColor = c.amber, backgroundColor = c.amber.copy(alpha = 0.14f)) {
                    Text(stringResource(R.string.sensory_free_air), style = MaterialTheme.typography.bodyMedium, color = c.amber)
                }
            }

            AnimatedExamBanner(visible = ui.phase == "PAUSED_TIMEOUT") {
                SparshCard(borderColor = c.amber, backgroundColor = c.amber.copy(alpha = 0.14f)) {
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
            SparshCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Live QUEST+ Posterior Belief (60 bins)", style = MaterialTheme.typography.labelLarge, color = c.textPrimary)
                    PosteriorHistogram(curve = ui.marginalCurve, modifier = Modifier.fillMaxWidth().height(92.dp))
                }
            }

            if (session.posture == ExamPosture.FLOOR_REST_HOME) {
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

            ui.errorCode?.let { err ->
                Text("Sensory sensor error: $err", color = c.coral, style = MaterialTheme.typography.bodyMedium)
            }

            val waitingResponse = ui.phase == "RESPONSE"
            ClinicalActionButton(
                text = if (ui.pulsingNow) "Listen / Feel Pulse…" else stringResource(R.string.sensory_yes),
                enabled = waitingResponse,
                containerColor = c.emerald,
                contentColor = LocalSparshColors.current.bg,
                onClick = { runner.answer(true, "TOUCH") }
            )
            ClinicalSecondaryButton(
                text = stringResource(R.string.sensory_no),
                enabled = waitingResponse,
                borderColor = c.accent,
                textColor = c.accent,
                onClick = { runner.answer(false, "TOUCH") }
            )
            ClinicalSecondaryButton(
                text = stringResource(R.string.sensory_skip),
                onClick = {
                    runner.abort()
                    val incomplete = SensoryExamResult.incomplete(
                        site = session.site,
                        fEstHz = cal.targetFreqHz,
                        fEstIsMeasured = true,
                        acousticMasking = ui.acousticMasking,
                        posture = session.posture
                    )
                    container.updateSession { it.copy(sensory = incomplete) }
                    onComplete(incomplete)
                }
            )
        }
    }
}

@Composable
private fun PosteriorHistogram(curve: FloatArray, modifier: Modifier = Modifier) {
    val c = LocalSparshColors.current
    Canvas(modifier = modifier) {
        if (curve.isEmpty()) return@Canvas
        val maxVal = (curve.maxOrNull() ?: 1f).coerceAtLeast(1e-4f)
        val barW = size.width / curve.size.toFloat()
        for (i in curve.indices) {
            val h = ((curve[i] / maxVal) * size.height).coerceIn(2f, size.height)
            drawRect(
                color = c.accent,
                topLeft = Offset(i * barW + 0.5f, size.height - h),
                size = Size((barW - 1f).coerceAtLeast(1f), h)
            )
        }
    }
}
