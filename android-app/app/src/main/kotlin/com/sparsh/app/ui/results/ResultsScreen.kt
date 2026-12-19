package com.sparsh.app.ui.results

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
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
import com.sparsh.app.ui.common.ThreeRingHero
import com.sparsh.app.ui.common.TierBadge
import com.sparsh.app.ui.common.staggeredEntrance
import com.sparsh.app.ui.components.ClinicalRadialDialGauge
import com.sparsh.app.ui.components.DialOrbitNode
import com.sparsh.app.ui.components.HeroTopActionRow
import com.sparsh.app.ui.components.IwgdfRiskLadderCard
import com.sparsh.app.ui.components.MetricExplainerSheet
import com.sparsh.app.ui.components.MetricExplainerTopic
import com.sparsh.app.ui.components.PosturalBandDonutChart
import com.sparsh.app.ui.components.SparshCurvedHeroHeader
import com.sparsh.app.ui.components.SparshStatusPill
import com.sparsh.app.ui.components.VitalSparklineItem
import com.sparsh.app.ui.components.VitalsSparklineCard
import com.sparsh.app.ui.components.WhiskerConfidenceChart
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
    var explainerTopic by remember { mutableStateOf<MetricExplainerTopic?>(null) }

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

    val rep = report
    if (rep == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(c.bg)
        ) {
            SparshCurvedHeroHeader(bottomCornerRadius = 28.dp) {
                HeroTopActionRow(
                    title = stringResource(R.string.results_title),
                    subtitle = profile?.displayName,
                    lang = lang,
                    onToggleLang = { container.settings.preferredLang = if (lang == "hi") "en" else "hi" },
                    onOpenHud = onOpenHud,
                    onBack = onBackHome,
                    showOfflineBadge = true
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(color = c.accent)
                Spacer(modifier = Modifier.height(12.dp))
                Text("Loading deterministic screening report…", style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
            }
        }
        return
    }

    val dialValue = if (rep.sensory.aboveDeviceRange) {
        "≥${String.format(Locale.US, "%.0f", rep.sensory.deviceMaxVeqv)}V"
    } else {
        String.format(Locale.US, "%.1f", rep.sensory.provisionalVeqv)
    }
    val dialAccent = when {
        rep.sensory.aboveDeviceRange || rep.sensory.provisionalVeqv >= 25f -> Color(0xFFFF8BA7)
        rep.sensory.provisionalVeqv >= 15f -> Color(0xFFFCD34D)
        else -> Color(0xFF6EE7B7)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
            .verticalScroll(rememberScrollState())
    ) {
        // Compact Royal-Cobalt hero keeping ThreeRingHero squarely above the fold
        SparshCurvedHeroHeader(bottomCornerRadius = 30.dp) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HeroTopActionRow(
                    title = stringResource(R.string.results_title),
                    subtitle = profile?.displayName,
                    lang = lang,
                    onToggleLang = { container.settings.preferredLang = if (lang == "hi") "en" else "hi" },
                    onOpenHud = onOpenHud,
                    onBack = onBackHome,
                    showOfflineBadge = true
                )

                ClinicalRadialDialGauge(
                    heroValue = dialValue,
                    heroUnit = String.format(Locale.US, "V-eqv* · %.0f dB", rep.sensory.isoDb),
                    heroLabel = rep.sensory.site.name.replace('_', ' '),
                    progress = if (rep.sensory.aboveDeviceRange) 0.96f else (rep.sensory.provisionalVeqv / 40f).coerceIn(0.14f, 0.96f),
                    accentColor = dialAccent,
                    dialSize = 190.dp,
                    nodes = listOf(
                        DialOrbitNode(
                            id = "sens",
                            label = "Explain sensitivity score",
                            valueText = String.format(Locale.US, "%.0fV*", rep.sensory.provisionalVeqv),
                            icon = Icons.Default.Sensors,
                            tint = c.accent,
                            angleDeg = 225f,
                            onClick = { explainerTopic = MetricExplainerTopic.SENSITIVITY }
                        ),
                        DialOrbitNode(
                            id = "bal",
                            label = "Explain balance score",
                            valueText = rep.romberg?.let { "${it.balanceStabilityPct}%" } ?: "Skip",
                            icon = Icons.Default.AccessibilityNew,
                            tint = c.indigo,
                            angleDeg = 180f,
                            onClick = { explainerTopic = MetricExplainerTopic.BALANCE }
                        ),
                        DialOrbitNode(
                            id = "hon",
                            label = "Explain honesty score",
                            valueText = "${rep.sensory.catchHonestyPct}%",
                            icon = Icons.Default.CheckCircle,
                            tint = c.emerald,
                            angleDeg = 135f,
                            onClick = { explainerTopic = MetricExplainerTopic.HONESTY }
                        )
                    )
                )
                Spacer(modifier = Modifier.height(6.dp))
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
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

            // Primary Three-Ring Summary — single exact "Sensitivity", "Balance", "Catch Honesty" nodes above the fold
            SparshCard(elevationDp = 2.dp, modifier = Modifier.staggeredEntrance(1)) {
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

            // Vitals breakdown card (labels kept distinct from ThreeRingHero for Compose semantics)
            VitalsSparklineCard(
                items = listOf(
                    VitalSparklineItem(
                        title = "Vibrotactile Index (V-eqv*)",
                        subtitle = String.format(Locale.US, "95%% CI [%.1f, %.1f]", rep.sensory.ci95LowVeqv, rep.sensory.ci95HighVeqv),
                        valueText = dialValue,
                        icon = Icons.Default.Sensors,
                        tint = c.accent,
                        softBg = c.accentSoft,
                        series = if (trend.size >= 2) trend.map { it.provisionalVeqv } else listOf(rep.sensory.ci95LowVeqv, rep.sensory.provisionalVeqv, rep.sensory.ci95HighVeqv),
                        onClick = { explainerTopic = MetricExplainerTopic.SENSITIVITY }
                    ),
                    VitalSparklineItem(
                        title = "Postural Stability",
                        subtitle = rep.romberg?.rombergRatio?.let { String.format(Locale.US, "EO/EC Ratio %.2fx", it) } ?: "Optional chest-held sway check",
                        valueText = rep.romberg?.let { "${it.balanceStabilityPct}%" } ?: "Skipped",
                        icon = Icons.Default.AccessibilityNew,
                        tint = c.indigo,
                        softBg = c.indigoSoft,
                        series = rep.romberg?.let { listOf(90f, it.balanceStabilityPct.toFloat()) } ?: emptyList(),
                        onClick = { explainerTopic = MetricExplainerTopic.BALANCE }
                    ),
                    VitalSparklineItem(
                        title = "Sham Reliability Check",
                        subtitle = "${rep.sensory.shamTotal - rep.sensory.shamFalsePositives}/${rep.sensory.shamTotal} silent 0% trials passed",
                        valueText = "${rep.sensory.catchHonestyPct}%",
                        icon = Icons.Default.CheckCircle,
                        tint = if (rep.sensory.catchHonestyPct >= 70) c.emerald else c.coral,
                        softBg = if (rep.sensory.catchHonestyPct >= 70) c.emeraldSoft else c.coralSoft,
                        series = listOf(100f, rep.sensory.catchHonestyPct.toFloat()),
                        onClick = { explainerTopic = MetricExplainerTopic.HONESTY }
                    ),
                    VitalSparklineItem(
                        title = "MDRF IDRS Score",
                        subtitle = "Prompts HbA1c if ≥ 60",
                        valueText = "${rep.idrsScore}/100",
                        icon = Icons.Default.Assignment,
                        tint = c.amber,
                        softBg = c.amberSoft,
                        series = listOf(30f, rep.idrsScore.toFloat()),
                        onClick = { explainerTopic = MetricExplainerTopic.IDRS }
                    )
                ),
                modifier = Modifier.staggeredEntrance(2)
            )

            rep.romberg?.let { rom ->
                SparshCard(elevationDp = 2.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionKicker("Postural Sway Frequency Bands")
                        PosturalBandDonutChart(romberg = rom)
                    }
                }
            }

            IwgdfRiskLadderCard(activeTier = rep.iwgdfTier)

            if (trend.isNotEmpty()) {
                WhiskerConfidenceChart(
                    points = trend,
                    darkRoyalBackground = false,
                    modifier = Modifier.staggeredEntrance(2)
                )
            }

            // Offline Multimodal Co-Pilot Card
            SparshCard(elevationDp = 2.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.results_copilot_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = c.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        SparshStatusPill(
                            label = rep.carePlanSource,
                            fgColor = c.accent,
                            bgColor = c.accentSoft
                        )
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
                        shape = RoundedCornerShape(12.dp),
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

    explainerTopic?.let { topic ->
        MetricExplainerSheet(topic = topic, onDismiss = { explainerTopic = null })
    }
}
