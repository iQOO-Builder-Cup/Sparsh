package com.sparsh.app.ui.results

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.sparsh.ai.CarePlanRequest
import com.sparsh.ai.CoPilotAvailability
import com.sparsh.ai.CoPilotEvent
import com.sparsh.app.AppContainer
import com.sparsh.app.R
import com.sparsh.app.ui.common.ClinicalActionButton
import com.sparsh.app.ui.common.ClinicalDisclaimerStrip
import com.sparsh.app.ui.common.ClinicalSecondaryButton
import com.sparsh.app.ui.common.SectionKicker
import com.sparsh.app.ui.common.SparshCard
import com.sparsh.app.ui.common.SparshTopBar
import com.sparsh.app.ui.common.ThreeRingHero
import com.sparsh.app.ui.common.TierBadge
import com.sparsh.app.ui.common.staggeredEntrance
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.dsp.ClinicalFusion
import com.sparsh.dsp.DnsSymptomChecker
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.PatientProfile
import com.sparsh.dsp.model.ScreeningReport
import com.sparsh.dsp.model.TrendPoint
import kotlinx.coroutines.launch
import java.util.Locale

private val SYMPTOM_CHIPS = listOf(
    "Pins & needles",
    "Burning at night",
    "Numbness",
    "Cold feet",
    "Foot swelling"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ResultsScreen(
    container: AppContainer,
    sessionId: String,
    onOpenHud: () -> Unit,
    onBackHome: () -> Unit,
    onAddBalance: () -> Unit,
    onOpenPdfPreview: (String) -> Unit
) {
    val c = LocalSparshColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lang by container.settings.preferredLangFlow.collectAsState()
    val session by container.session.collectAsState()

    var report by remember { mutableStateOf<ScreeningReport?>(null) }
    var profile by remember { mutableStateOf<PatientProfile?>(null) }
    var trend by remember { mutableStateOf<List<TrendPoint>>(emptyList()) }
    var planLang by remember(lang) { mutableStateOf(lang) }

    var selectedChips by remember { mutableStateOf<Set<String>>(emptySet()) }
    var recordedWav by remember { mutableStateOf<ByteArray?>(null) }
    var isRecordingAudio by remember { mutableStateOf(false) }
    var regenCount by remember { mutableIntStateOf(0) }
    var aiStatusText by remember { mutableStateOf<String?>(null) }
    var aiStreamingText by remember { mutableStateOf<String?>(null) }
    var isGeneratingAi by remember { mutableStateOf(false) }
    var ttsNote by remember { mutableStateOf<String?>(null) }
    var pdfBusy by remember { mutableStateOf(false) }
    var pdfError by remember { mutableStateOf<String?>(null) }

    val modelAvail = remember { container.coPilot.availability() }

    val micPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            when (
                val res = container.audioRecorder.start(onAutoStopped = { wav ->
                    recordedWav = wav
                    isRecordingAudio = false
                    aiStatusText = if (wav != null) {
                        "20s limit reached — saved audio symptom note in RAM (${wav.size / 1024} KB)."
                    } else {
                        "Audio too quiet or short — ignored safely."
                    }
                })
            ) {
                is Outcome.Ok -> {
                    isRecordingAudio = true
                    aiStatusText = "Recording symptom note (max 20s, RAM only)…"
                }
                is Outcome.Retry -> aiStatusText = "Audio busy (${res.code})"
                is Outcome.Unavailable -> aiStatusText = "Microphone unavailable: ${res.code}"
            }
        } else {
            aiStatusText = "Microphone permission declined — text chips work offline."
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { container.audioRecorder.stop() }
            runCatching { container.offlineTts.stop() }
        }
    }

    LaunchedEffect(sessionId) {
        container.lifecycle.closePhaseA {
            container.releasePhaseAHardware()
        }
        val loaded = container.reports.reportById(sessionId)
        if (loaded != null) {
            report = loaded
            profile = container.reports.getProfile(loaded.profileId)
            trend = container.reports.trendSnapshot(loaded.profileId)
            container.updateSession { it.copy(activeReport = loaded, activeReportId = loaded.sessionId) }
        }
    }

    Scaffold(
        containerColor = c.bg,
        topBar = {
            SparshTopBar(
                title = stringResource(R.string.results_title),
                profileLabel = profile?.displayName,
                lang = lang,
                onToggleLang = { container.settings.preferredLang = if (lang == "hi") "en" else "hi" },
                onOpenHud = onOpenHud,
                onBack = onBackHome,
                showOfflinePill = true
            )
        }
    ) { innerPadding ->
        val rep = report
        if (rep == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(color = c.accent)
                Spacer(modifier = Modifier.height(12.dp))
                Text("Loading deterministic screening report…", style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (rep.isSampleRecord) {
                Surface(
                    color = c.coralSoft,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, c.coral.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "SAMPLE DEMO RECORD — Illustrative 6-month trend",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.coral,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }

            TierBadge(tier = rep.iwgdfTier, modifier = Modifier.staggeredEntrance(0))

            SparshCard(modifier = Modifier.staggeredEntrance(1)) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ThreeRingHero(sensory = rep.sensory, romberg = rep.romberg)
                    HorizontalDivider(color = c.border)
                    Text(
                        text = if (rep.sensory.aboveDeviceRange) {
                            String.format(
                                Locale.US,
                                "Above phone ceiling: ≥ %.1f V-eqv* (extrapolated QUEST+ mean ≥ %.1f V-eqv*, 95%% CI [%.1f, %.1f]) · Reliability: %s",
                                rep.sensory.deviceMaxVeqv,
                                rep.sensory.provisionalVeqv,
                                rep.sensory.ci95LowVeqv,
                                rep.sensory.ci95HighVeqv,
                                rep.sensory.reliabilityGrade.name
                            )
                        } else {
                            String.format(
                                Locale.US,
                                "Threshold: %.4fg RMS · %.2f μm · %.1f dB · 95%% CI [%.1f, %.1f] V-eqv* · Reliability: %s",
                                rep.sensory.thresholdGrms,
                                rep.sensory.estimatedDisplacementUm,
                                rep.sensory.isoDb,
                                rep.sensory.ci95LowVeqv,
                                rep.sensory.ci95HighVeqv,
                                rep.sensory.reliabilityGrade.name
                            )
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textPrimary
                    )
                    Text(
                        text = "Unvalidated provisional V-eqv index (pending OPD biothesiometer study); raw physical threshold shown in g RMS, μm & ISO dB.",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textSecondary
                    )
                }
            }

            if (session.demoMode && rep.romberg == null && rep.sessionId == session.activeReportId) {
                ClinicalSecondaryButton(
                    text = stringResource(R.string.results_add_balance),
                    borderColor = c.accent,
                    textColor = c.accent,
                    onClick = onAddBalance
                )
            }

            if (rep.discordanceFlags.isNotEmpty() || DnsSymptomChecker.hasAnyActiveSymptom(rep.dnsSymptoms)) {
                SparshCard(borderColor = c.amber.copy(alpha = 0.38f), backgroundColor = c.amberSoft, elevationDp = 0.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionKicker("Clinical Safety Flags (${rep.discordanceFlags.size})", color = c.amber)
                        rep.discordanceFlags.forEach { flag ->
                            val desc = if (planLang == "hi") ClinicalFusion.flagTextHi(flag) else ClinicalFusion.flagTextEn(flag)
                            Text("• [$flag] $desc", style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                        }
                    }
                }
            }

            if (trend.isNotEmpty()) {
                SparshCard(modifier = Modifier.staggeredEntrance(2)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val visitLabel = if (trend.size == 1) "1 visit" else "${trend.size} visits"
                        SectionKicker("6-Month Hallux Sensitivity Trend · $visitLabel")
                        TrendSparkline(points = trend, modifier = Modifier.fillMaxWidth().height(118.dp))
                    }
                }
            }

            // Offline Multimodal Co-Pilot Card
            SparshCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.results_copilot_title), style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.weight(1f))
                        Surface(
                            color = c.surfaceAlt,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, c.border)
                        ) {
                            Text(
                                text = rep.carePlanSource,
                                style = MaterialTheme.typography.labelSmall,
                                color = c.accent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = planLang == "en",
                            onClick = { planLang = "en" },
                            label = { Text("English", style = MaterialTheme.typography.labelSmall) }
                        )
                        FilterChip(
                            selected = planLang == "hi",
                            onClick = { planLang = "hi" },
                            label = { Text("हिंदी", style = MaterialTheme.typography.labelSmall) }
                        )
                    }

                    if (modelAvail != CoPilotAvailability.READY) {
                        Surface(
                            color = c.amberSoft,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, c.amber.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Gemma 3n E2B sidecar (${modelAvail.name}) not loaded — verified deterministic template is active. Push sidecar to: ${container.coPilot.modelFile().absolutePath}",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.amber,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SYMPTOM_CHIPS.forEach { chip ->
                            FilterChip(
                                selected = chip in selectedChips,
                                onClick = {
                                    selectedChips = if (chip in selectedChips) selectedChips - chip else selectedChips + chip
                                },
                                label = { Text(chip, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    ClinicalSecondaryButton(
                        text = if (isRecordingAudio) stringResource(R.string.results_ptt_stop) else stringResource(R.string.results_ptt_hold),
                        onClick = {
                            if (isRecordingAudio) {
                                recordedWav = container.audioRecorder.stop()
                                isRecordingAudio = false
                                aiStatusText = if (recordedWav != null) {
                                    "Audio symptom note captured in RAM (${recordedWav!!.size / 1024} KB)."
                                } else {
                                    "Audio too short or silent — ignored safely."
                                }
                            } else {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    when (
                                        val r = container.audioRecorder.start(onAutoStopped = { wav ->
                                            recordedWav = wav
                                            isRecordingAudio = false
                                            aiStatusText = if (wav != null) {
                                                "20s limit reached — saved audio symptom note in RAM (${wav.size / 1024} KB)."
                                            } else {
                                                "Audio too quiet or short — ignored safely."
                                            }
                                        })
                                    ) {
                                        is Outcome.Ok -> {
                                            isRecordingAudio = true
                                            aiStatusText = "Recording symptom note (max 20s, RAM only)…"
                                        }
                                        is Outcome.Retry -> aiStatusText = "Audio busy (${r.code})"
                                        is Outcome.Unavailable -> aiStatusText = "Microphone unavailable: ${r.code}"
                                    }
                                } else {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        }
                    )

                    ClinicalSecondaryButton(
                        text = if (isGeneratingAi) {
                            "Generating on-device explanation…"
                        } else if (regenCount >= 3) {
                            "AI Refinement Limit Reached (3/3)"
                        } else {
                            stringResource(R.string.results_run_ai)
                        },
                        enabled = !isGeneratingAi && !isRecordingAudio && regenCount < 3,
                        borderColor = c.accent,
                        textColor = c.accent,
                        onClick = {
                            val prof = profile ?: return@ClinicalSecondaryButton
                            scope.launch {
                                regenCount++
                                isGeneratingAi = true
                                aiStreamingText = null
                                val req = CarePlanRequest(
                                    report = rep,
                                    isKnownDiabetic = prof.isKnownDiabetic,
                                    audioWav = recordedWav,
                                    symptomChips = selectedChips.toList(),
                                    preferredLang = planLang
                                )
                                container.coPilot.generate(req).collect { ev ->
                                    when (ev) {
                                        is CoPilotEvent.Loading -> aiStatusText = "Loading Gemma 3n E2B (${ev.backend})…"
                                        is CoPilotEvent.Partial -> aiStreamingText = ev.textSoFar
                                        is CoPilotEvent.Done -> {
                                            aiStreamingText = null
                                            aiStatusText = "Verified via ${ev.backend} · ${ev.ttftMs} ms TTFT · ${String.format(Locale.US, "%.1f", ev.tokensPerSecond)} tok/s"
                                            val updated = rep.withCarePlan(ev.plan.en, ev.plan.hi, ev.plan.source)
                                            report = updated
                                            container.reports.updateCarePlan(rep.sessionId, ev.plan.en, ev.plan.hi, ev.plan.source)
                                            container.updateSession { it.copy(activeReport = updated) }
                                        }
                                        is CoPilotEvent.Fallback -> {
                                            aiStreamingText = null
                                            aiStatusText = "Showing curated bilingual template (${ev.reason})."
                                        }
                                    }
                                }
                                isGeneratingAi = false
                            }
                        }
                    )

                    aiStatusText?.let {
                        Text(text = it, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                    }

                    val displayedPlan = if (aiStreamingText != null) {
                        aiStreamingText!!
                    } else if (planLang == "hi") {
                        rep.carePlanHi
                    } else {
                        rep.carePlanEn
                    }
                    Surface(
                        color = c.surfaceAlt,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, c.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = displayedPlan,
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.textPrimary,
                            fontWeight = FontWeight.Normal,
                            modifier = Modifier.padding(12.dp)
                        )
                    }

                    ClinicalSecondaryButton(
                        text = stringResource(R.string.results_read_aloud),
                        onClick = {
                            val hiLines = rep.carePlanHi.lines().filter { it.isNotBlank() }
                            val enLines = rep.carePlanEn.lines().filter { it.isNotBlank() }
                            val out = container.offlineTts.speak(
                                lines = if (planLang == "hi") hiLines else enLines,
                                lang = planLang,
                                fallbackEnglishLines = enLines
                            )
                            ttsNote = when (out) {
                                is Outcome.Ok -> null
                                is Outcome.Retry -> "Offline Hindi voice pack missing — playing offline English voice."
                                is Outcome.Unavailable -> "Offline speech engine unavailable: ${out.code}"
                            }
                        }
                    )
                    ttsNote?.let { Text(text = it, style = MaterialTheme.typography.labelSmall, color = c.amber) }
                }
            }

            pdfError?.let { Text(text = it, style = MaterialTheme.typography.bodyMedium, color = c.coral) }

            ClinicalActionButton(
                text = if (pdfBusy) "Generating A4 Doctor PDF…" else stringResource(R.string.results_export_pdf),
                enabled = !pdfBusy,
                onClick = {
                    val prof = profile ?: return@ClinicalActionButton
                    scope.launch {
                        pdfBusy = true
                        pdfError = null
                        val pdfOut = container.pdfGenerator.generate(
                            report = rep,
                            profile = prof,
                            calibration = session.calibration?.takeIf { !rep.isSampleRecord && rep.sessionId == session.activeReportId },
                            trend = trend
                        )
                        when (pdfOut) {
                            is Outcome.Ok -> {
                                val updated = rep.withPdfUri(pdfOut.value.absolutePath)
                                report = updated
                                container.reports.updatePdfUri(rep.sessionId, pdfOut.value.absolutePath)
                                container.updateSession { it.copy(activeReport = updated) }
                                onOpenPdfPreview(rep.sessionId)
                            }
                            is Outcome.Retry -> pdfError = "PDF retry: ${pdfOut.code}"
                            is Outcome.Unavailable -> pdfError = "PDF generation failed: ${pdfOut.detail}"
                        }
                        pdfBusy = false
                    }
                }
            )

            ClinicalDisclaimerStrip()
            Spacer(modifier = Modifier.height(72.dp))
        }
    }
}

@Composable
private fun TrendSparkline(points: List<TrendPoint>, modifier: Modifier = Modifier) {
    val c = LocalSparshColors.current
    Canvas(modifier = modifier) {
        if (points.isEmpty()) return@Canvas
        val maxV = maxOf(35f, points.maxOf { it.ci95HighVeqv } + 2f)
        fun yFor(v: Float): Float = size.height - ((v / maxV).coerceIn(0f, 1f) * size.height)
        val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)

        drawLine(c.amber.copy(alpha = 0.55f), Offset(0f, yFor(15f)), Offset(size.width, yFor(15f)), strokeWidth = 1.5f, pathEffect = dash)
        drawLine(c.coral.copy(alpha = 0.55f), Offset(0f, yFor(25f)), Offset(size.width, yFor(25f)), strokeWidth = 1.5f, pathEffect = dash)

        val stepX = if (points.size > 1) size.width / (points.size - 1).toFloat() else size.width / 2f
        val linePath = Path()
        points.forEachIndexed { i, pt ->
            val x = if (points.size > 1) i * stepX else size.width / 2f
            val y = yFor(pt.provisionalVeqv)
            val yLo = yFor(pt.ci95LowVeqv)
            val yHi = yFor(pt.ci95HighVeqv)
            drawLine(c.accent.copy(alpha = 0.30f), Offset(x, yHi), Offset(x, yLo), strokeWidth = 4f)
            if (i == 0) linePath.moveTo(x, y) else linePath.lineTo(x, y)
        }
        if (points.size > 1) {
            drawPath(linePath, color = c.accent, style = Stroke(width = 3.5f))
        }
        points.forEachIndexed { i, pt ->
            val x = if (points.size > 1) i * stepX else size.width / 2f
            val dotColor = when {
                pt.provisionalVeqv >= 25f -> c.coral
                pt.provisionalVeqv >= 15f -> c.amber
                else -> c.emerald
            }
            drawCircle(Color.White, radius = 8.dp.toPx(), center = Offset(x, yFor(pt.provisionalVeqv)))
            drawCircle(dotColor, radius = 5.5.dp.toPx(), center = Offset(x, yFor(pt.provisionalVeqv)))
        }
    }
}
