package com.sparsh.app.ui.home

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sparsh.app.AppContainer
import com.sparsh.app.R
import com.sparsh.app.ui.common.AnimatedExamBanner
import com.sparsh.app.ui.common.ClinicalActionButton
import com.sparsh.app.ui.common.ClinicalDisclaimerStrip
import com.sparsh.app.ui.common.ClinicalSecondaryButton
import com.sparsh.app.ui.common.SectionKicker
import com.sparsh.app.ui.common.SparshCard
import com.sparsh.app.ui.common.TierBadge
import com.sparsh.app.ui.common.staggeredEntrance
import com.sparsh.app.ui.common.tactilePressScale
import com.sparsh.app.ui.components.ClinicalRadialDialGauge
import com.sparsh.app.ui.components.DialOrbitNode
import com.sparsh.app.ui.components.HeroTopActionRow
import com.sparsh.app.ui.components.InteractivePostureDiagram
import com.sparsh.app.ui.components.LocalSecurityFooterBanner
import com.sparsh.app.ui.components.MetricExplainerSheet
import com.sparsh.app.ui.components.MetricExplainerTopic
import com.sparsh.app.ui.components.PatientCarouselRow
import com.sparsh.app.ui.components.SparshCurvedHeroHeader
import com.sparsh.app.ui.components.SparshStatusPill
import com.sparsh.app.ui.components.VitalSparklineItem
import com.sparsh.app.ui.components.VitalsSparklineCard
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.dsp.ProfileValidator
import com.sparsh.dsp.model.AcousticMaskingState
import com.sparsh.dsp.model.DnsSymptoms
import com.sparsh.dsp.model.ExamPosture
import com.sparsh.dsp.model.ExamSite
import com.sparsh.dsp.model.PatientProfile
import com.sparsh.dsp.model.ScreeningReport
import com.sparsh.sensors.DeviceTier
import com.sparsh.sensors.ProbeVerdict
import com.sparsh.vault.SampleHistorySeeder
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    container: AppContainer,
    onOpenHud: () -> Unit,
    onStartIntake: () -> Unit,
    onStartQuickDemo: (hasCachedCalibration: Boolean) -> Unit,
    onViewReport: (String) -> Unit,
    onOpenHistory: () -> Unit = {},
    onOpenGuide: () -> Unit = {},
    onOpenBench: () -> Unit = {},
    onOpenBenchProbe: () -> Unit = onOpenBench
) {
    val c = LocalSparshColors.current
    val scope = rememberCoroutineScope()

    val profiles by container.reports.observeProfiles().collectAsState(initial = emptyList())
    val activeProfileId by container.settings.activeProfileIdFlow.collectAsState()
    val sampleHistory by container.settings.sampleHistoryFlow.collectAsState()
    val replayMode by container.settings.replayModeFlow.collectAsState()
    val verifiedOverrideRaw by container.settings.verifiedHapticOverrideFlow.collectAsState()
    val lang by container.settings.preferredLangFlow.collectAsState()

    var selectedSite by remember { mutableStateOf(ExamSite.HALLUX_RIGHT) }
    var selectedPosture by remember { mutableStateOf(ExamPosture.FLOOR_REST_HOME) }
    var latestReport by remember { mutableStateOf<ScreeningReport?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var explainerTopic by remember { mutableStateOf<MetricExplainerTopic?>(null) }

    val maskingState = remember(replayMode) { container.maskingController.probeMaskingState() }
    val activeOverride = remember(verifiedOverrideRaw) {
        verifiedOverrideRaw?.takeIf { it.matches(Build.MODEL ?: "", Build.VERSION.SDK_INT) }
    }
    val showErmBanner = !replayMode && container.capabilities.deviceTier == DeviceTier.ERM_UNSUPPORTED_GUARD && activeOverride == null
    val showVerifiedOverrideBanner = !replayMode && container.capabilities.deviceTier == DeviceTier.ERM_UNSUPPORTED_GUARD && activeOverride != null

    LaunchedEffect(sampleHistory) {
        if (sampleHistory) {
            if (container.reports.getProfile(SampleHistorySeeder.SAMPLE_PROFILE_ID) == null) {
                SampleHistorySeeder.seed(container.database)
            }
        } else {
            SampleHistorySeeder.clear(container.database)
        }
    }

    val activeProfile = remember(profiles, activeProfileId) {
        profiles.firstOrNull { it.profileId == activeProfileId } ?: profiles.firstOrNull()
    }

    LaunchedEffect(activeProfile?.profileId) {
        val pid = activeProfile?.profileId
        if (pid != null) {
            container.settings.activeProfileId = pid
            container.updateSession { it.copy(profileId = pid) }
            latestReport = container.reports.latestReport(pid)
        } else {
            latestReport = null
        }
    }

    val recentReportsFlow = remember(activeProfile?.profileId) {
        val pid = activeProfile?.profileId
        if (pid != null) container.reports.observeReports(pid) else flowOf(emptyList())
    }
    val recentReports by recentReportsFlow.collectAsState(initial = emptyList())
    val chronoRecent = remember(recentReports) { recentReports.sortedBy { it.timestampMs }.takeLast(8) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
            .verticalScroll(rememberScrollState())
    ) {
        // Signature Royal-Cobalt Curved Hero matching the reference suite
        SparshCurvedHeroHeader(bottomCornerRadius = 32.dp) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HeroTopActionRow(
                    title = stringResource(R.string.home_title),
                    subtitle = activeProfile?.displayName ?: stringResource(R.string.app_subtitle),
                    lang = lang,
                    onToggleLang = { container.settings.preferredLang = if (lang == "hi") "en" else "hi" },
                    onOpenHud = onOpenHud,
                    showBrandLogo = true,
                    showOfflineBadge = true
                )

                PatientCarouselRow(
                    profiles = profiles,
                    activeProfileId = activeProfile?.profileId,
                    onSelectProfile = { prof ->
                        container.settings.activeProfileId = prof.profileId
                        container.updateSession { it.copy(profileId = prof.profileId) }
                    },
                    onAddProfile = { showAddDialog = true }
                )

                val rep = latestReport
                val dialValue = when {
                    rep == null -> "READY"
                    rep.sensory.aboveDeviceRange -> "≥${String.format(Locale.US, "%.0f", rep.sensory.deviceMaxVeqv)}V"
                    else -> String.format(Locale.US, "%.1f", rep.sensory.provisionalVeqv)
                }
                val dialUnit = when {
                    rep == null -> "90s offline screening"
                    else -> String.format(Locale.US, "V-eqv* · %.0f dB", rep.sensory.isoDb)
                }
                val dialProgress = when {
                    rep == null -> 0.72f
                    rep.sensory.aboveDeviceRange -> 0.96f
                    else -> (rep.sensory.provisionalVeqv / 40f).coerceIn(0.14f, 0.96f)
                }
                val dialAccent = when {
                    rep == null -> Color(0xFF7CE8FF)
                    rep.sensory.aboveDeviceRange || rep.sensory.provisionalVeqv >= 25f -> Color(0xFFFF8BA7)
                    rep.sensory.provisionalVeqv >= 15f -> Color(0xFFFCD34D)
                    else -> Color(0xFF6EE7B7)
                }

                ClinicalRadialDialGauge(
                    heroValue = dialValue,
                    heroUnit = dialUnit,
                    heroLabel = if (rep != null) "Latest V-eqv*" else "Sparsh Ready",
                    progress = dialProgress,
                    accentColor = dialAccent,
                    dialSize = 214.dp,
                    nodes = listOf(
                        DialOrbitNode(
                            id = "sens",
                            label = "Sensitivity explainer",
                            valueText = rep?.let { String.format(Locale.US, "%.0fV*", it.sensory.provisionalVeqv) } ?: "SVPT",
                            icon = Icons.Default.Sensors,
                            tint = c.accent,
                            angleDeg = 225f,
                            onClick = { explainerTopic = MetricExplainerTopic.SENSITIVITY }
                        ),
                        DialOrbitNode(
                            id = "bal",
                            label = "Balance explainer",
                            valueText = rep?.romberg?.let { "${it.balanceStabilityPct}%" } ?: "EO/EC",
                            icon = Icons.Default.AccessibilityNew,
                            tint = c.indigo,
                            angleDeg = 180f,
                            onClick = { explainerTopic = MetricExplainerTopic.BALANCE }
                        ),
                        DialOrbitNode(
                            id = "hon",
                            label = "Honesty explainer",
                            valueText = rep?.let { "${it.sensory.catchHonestyPct}%" } ?: "Sham",
                            icon = Icons.Default.CheckCircle,
                            tint = c.emerald,
                            angleDeg = 135f,
                            onClick = { explainerTopic = MetricExplainerTopic.HONESTY }
                        )
                    )
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Quick utility pills — balanced 4-column fit with zero horizontal clipping
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .staggeredEntrance(0),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                QuickUtilityChip(
                    label = "+ Profile",
                    icon = Icons.Default.PersonAdd,
                    tint = c.accent,
                    onClick = { showAddDialog = true },
                    modifier = Modifier.weight(1f)
                )
                QuickUtilityChip(
                    label = "Settings",
                    icon = Icons.Default.Settings,
                    tint = c.textSecondary,
                    onClick = { showSettingsDialog = true },
                    modifier = Modifier.weight(1f)
                )
                QuickUtilityChip(
                    label = "HW Bench",
                    icon = Icons.Default.Memory,
                    tint = c.indigo,
                    onClick = onOpenBench,
                    modifier = Modifier.weight(1f)
                )
                QuickUtilityChip(
                    label = "Trends",
                    icon = Icons.Default.Timeline,
                    tint = c.emerald,
                    onClick = onOpenHistory,
                    modifier = Modifier.weight(1f)
                )
            }

            AnimatedExamBanner(visible = showErmBanner) {
                SparshCard(
                    borderColor = c.coral.copy(alpha = 0.35f),
                    backgroundColor = c.coralSoft,
                    elevationDp = 0.dp
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(20.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(c.coral)
                            )
                            Text(
                                text = stringResource(R.string.erm_guard_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = c.coral
                            )
                        }
                        Text(
                            text = stringResource(R.string.erm_guard_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.textPrimary
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            ClinicalSecondaryButton(
                                text = "Run 5-Path Probe",
                                borderColor = c.accent.copy(alpha = 0.55f),
                                textColor = c.accent,
                                onClick = onOpenBenchProbe,
                                modifier = Modifier.weight(1f)
                            )
                            ClinicalSecondaryButton(
                                text = "Replay Mode",
                                borderColor = c.coral.copy(alpha = 0.45f),
                                textColor = c.coral,
                                onClick = { container.settings.replayMode = true },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            AnimatedExamBanner(visible = showVerifiedOverrideBanner) {
                val ov = activeOverride
                if (ov != null) {
                    val isCompressed = ov.verdict == ProbeVerdict.COMPRESSED_PASS
                    val badgeColor = if (isCompressed) c.amber else c.emerald
                    val badgeBg = if (isCompressed) c.amberSoft else c.emeraldSoft
                    val title = if (isCompressed) {
                        String.format(Locale.US, "IMU-Verified · Compressed Range (%.1f dB) — OS reports amp=false", ov.drDb)
                    } else {
                        String.format(Locale.US, "IMU-Verified · %s (%.1f dB) — OS reports amp=false", ov.pathId, ov.drDb)
                    }
                    SparshCard(
                        borderColor = badgeColor.copy(alpha = 0.35f),
                        backgroundColor = badgeBg,
                        elevationDp = 0.dp
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelLarge,
                                color = badgeColor,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Attr: ${ov.attrMode.label} · Low-Amp Zoom: ${if (ov.lowAmpMode) "ON" else "OFF"}. Physical sweep passed >= 1.8x gate.",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.textSecondary
                            )
                            ClinicalSecondaryButton(
                                text = "Re-probe / Reset Override",
                                borderColor = badgeColor.copy(alpha = 0.5f),
                                textColor = badgeColor,
                                onClick = onOpenBenchProbe
                            )
                        }
                    }
                }
            }

            // Primary Exam Launcher Card with animated posture guide
            SparshCard(elevationDp = 2.dp, modifier = Modifier.staggeredEntrance(1)) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SectionKicker(stringResource(R.string.home_posture_label))
                        SparshStatusPill(
                            label = if (replayMode) "Replay HAL" else "Live Sensors",
                            fgColor = if (replayMode) c.indigo else c.emerald,
                            bgColor = if (replayMode) c.indigoSoft else c.emeraldSoft,
                            showDot = true
                        )
                    }

                    InteractivePostureDiagram(site = selectedSite, posture = selectedPosture)

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterChip(
                            selected = selectedPosture == ExamPosture.FLOOR_REST_HOME,
                            onClick = { selectedPosture = ExamPosture.FLOOR_REST_HOME },
                            label = { Text(stringResource(R.string.posture_floor_rest), style = MaterialTheme.typography.labelSmall) }
                        )
                        FilterChip(
                            selected = selectedPosture == ExamPosture.CORNER_TOUCH_DEMO,
                            onClick = { selectedPosture = ExamPosture.CORNER_TOUCH_DEMO },
                            label = { Text(stringResource(R.string.posture_corner_touch), style = MaterialTheme.typography.labelSmall) }
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionKicker("Exam Site")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = selectedSite == ExamSite.HALLUX_RIGHT,
                                onClick = { selectedSite = ExamSite.HALLUX_RIGHT },
                                label = { Text("Right Hallux", style = MaterialTheme.typography.labelLarge) },
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = selectedSite == ExamSite.HALLUX_LEFT,
                                onClick = { selectedSite = ExamSite.HALLUX_LEFT },
                                label = { Text("Left Hallux", style = MaterialTheme.typography.labelLarge) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    val isEarphones = maskingState == AcousticMaskingState.EARPHONES_ACTIVE
                    Surface(
                        color = if (isEarphones) c.emeraldSoft else c.surfaceAlt,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (isEarphones) c.emerald.copy(alpha = 0.3f) else c.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (isEarphones) c.emerald else c.textTertiary)
                            )
                            Text(
                                text = if (isEarphones) {
                                    stringResource(R.string.masking_earphones_active)
                                } else {
                                    stringResource(R.string.masking_quiet_room)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isEarphones) c.emerald else c.textSecondary
                            )
                        }
                    }

                    ClinicalActionButton(
                        text = if (showErmBanner) {
                            stringResource(R.string.home_start_balance_idrs)
                        } else {
                            stringResource(R.string.home_start_full)
                        },
                        enabled = activeProfile != null,
                        onClick = {
                            container.resetExamOutputs(keepCalibration = true)
                            container.updateSession {
                                it.copy(
                                    profileId = activeProfile?.profileId,
                                    site = selectedSite,
                                    posture = selectedPosture,
                                    demoMode = false
                                )
                            }
                            onStartIntake()
                        }
                    )

                    ClinicalSecondaryButton(
                        text = stringResource(R.string.home_start_demo),
                        enabled = !showErmBanner && activeProfile != null,
                        borderColor = c.accent,
                        textColor = c.accent,
                        onClick = {
                            scope.launch {
                                val calKey = container.calibrationDeviceKey()
                                val cached = container.reports.latestValidCalibration(deviceModel = calKey)
                                container.resetExamOutputs(keepCalibration = false)
                                container.updateSession {
                                    it.copy(
                                        profileId = activeProfile?.profileId,
                                        site = ExamSite.FINGERTIP_DEMO,
                                        posture = ExamPosture.CORNER_TOUCH_DEMO,
                                        demoMode = true,
                                        calibration = cached
                                    )
                                }
                                onStartQuickDemo(cached != null)
                            }
                        }
                    )
                }
            }

            // Latest Report & Sparkline Vitals Preview
            SparshCard(elevationDp = 2.dp, modifier = Modifier.staggeredEntrance(2)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SectionKicker(stringResource(R.string.home_last_report))
                        if (latestReport?.isSampleRecord == true) {
                            SparshStatusPill(label = "SAMPLE", fgColor = c.coral, bgColor = c.coralSoft)
                        }
                    }
                    val rep = latestReport
                    if (rep == null) {
                        Text(
                            text = stringResource(R.string.home_no_reports),
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.textSecondary
                        )
                    } else {
                        TierBadge(tier = rep.iwgdfTier)
                        Text(
                            text = String.format(
                                Locale.US,
                                "Threshold: %.1f V-eqv* (%.1f dB · %.3fg) · Honesty %d%% · IDRS %d/100",
                                rep.sensory.provisionalVeqv,
                                rep.sensory.isoDb,
                                rep.sensory.thresholdGrms,
                                rep.sensory.catchHonestyPct,
                                rep.idrsScore
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.textPrimary,
                            fontWeight = FontWeight.Medium
                        )
                        ClinicalSecondaryButton(
                            text = "Open Full Report & 6-Month Trend",
                            onClick = { onViewReport(rep.sessionId) }
                        )
                    }
                }
            }

            if (chronoRecent.isNotEmpty()) {
                val repLatest = chronoRecent.last()
                Column(
                    modifier = Modifier.staggeredEntrance(3),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SectionKicker("Recent Vitals Snapshot")
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenHistory)
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "See all",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = c.accent
                            )
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = c.accent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    VitalsSparklineCard(
                        items = listOf(
                            VitalSparklineItem(
                                title = "Sensitivity Index (V-eqv*)",
                                subtitle = String.format(Locale.US, "%.1f dB · %.3fg RMS", repLatest.sensory.isoDb, repLatest.sensory.thresholdGrms),
                                valueText = String.format(Locale.US, "%.1f V*", repLatest.sensory.provisionalVeqv),
                                icon = Icons.Default.Sensors,
                                tint = c.accent,
                                softBg = c.accentSoft,
                                series = chronoRecent.map { it.sensory.provisionalVeqv },
                                onClick = { explainerTopic = MetricExplainerTopic.SENSITIVITY }
                            ),
                            VitalSparklineItem(
                                title = "Balance Stability",
                                subtitle = "400 Hz chest-held Romberg sway",
                                valueText = repLatest.romberg?.let { "${it.balanceStabilityPct}%" } ?: "—",
                                icon = Icons.Default.AccessibilityNew,
                                tint = c.indigo,
                                softBg = c.indigoSoft,
                                series = chronoRecent.mapNotNull { it.romberg?.balanceStabilityPct?.toFloat() },
                                onClick = { explainerTopic = MetricExplainerTopic.BALANCE }
                            ),
                            VitalSparklineItem(
                                title = "Sham Catch Honesty",
                                subtitle = "${repLatest.sensory.shamTotal - repLatest.sensory.shamFalsePositives}/${repLatest.sensory.shamTotal} silent shams passed",
                                valueText = "${repLatest.sensory.catchHonestyPct}%",
                                icon = Icons.Default.CheckCircle,
                                tint = if (repLatest.sensory.catchHonestyPct >= 70) c.emerald else c.coral,
                                softBg = if (repLatest.sensory.catchHonestyPct >= 70) c.emeraldSoft else c.coralSoft,
                                series = chronoRecent.map { it.sensory.catchHonestyPct.toFloat() },
                                onClick = { explainerTopic = MetricExplainerTopic.HONESTY }
                            ),
                            VitalSparklineItem(
                                title = "MDRF IDRS Score",
                                subtitle = "Prompts HbA1c if ≥ 60",
                                valueText = "${repLatest.idrsScore}/100",
                                icon = Icons.Default.Assignment,
                                tint = c.amber,
                                softBg = c.amberSoft,
                                series = chronoRecent.map { it.idrsScore.toFloat() },
                                onClick = { explainerTopic = MetricExplainerTopic.IDRS }
                            )
                        )
                    )
                }
            }

            LocalSecurityFooterBanner(
                text = stringResource(R.string.home_consent_text),
                modifier = Modifier.staggeredEntrance(3)
            )
            ClinicalDisclaimerStrip(modifier = Modifier.staggeredEntrance(4))
            Spacer(modifier = Modifier.height(108.dp))
        }
    }

    explainerTopic?.let { topic ->
        MetricExplainerSheet(topic = topic, onDismiss = { explainerTopic = null })
    }

    if (showAddDialog) {
        AddProfileDialog(
            defaultLang = lang,
            onDismiss = { showAddDialog = false },
            onSave = { profile ->
                scope.launch {
                    container.reports.saveProfile(profile)
                    container.settings.activeProfileId = profile.profileId
                    showAddDialog = false
                }
            }
        )
    }

    if (showSettingsDialog) {
        HomeSettingsDialog(
            container = container,
            activeProfile = activeProfile,
            onOpenGuide = {
                showSettingsDialog = false
                onOpenGuide()
            },
            onDismiss = { showSettingsDialog = false }
        )
    }
}

@Composable
private fun QuickUtilityChip(
    label: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    val src = remember(label) { MutableInteractionSource() }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = c.surface,
        border = BorderStroke(1.dp, c.border),
        shadowElevation = 1.dp,
        modifier = modifier
            .tactilePressScale(src)
            .clip(RoundedCornerShape(14.dp))
            .clickable(interactionSource = src, indication = null, onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                color = c.textPrimary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun HomeSettingsDialog(
    container: AppContainer,
    activeProfile: PatientProfile?,
    onOpenGuide: () -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val sampleHistory by container.settings.sampleHistoryFlow.collectAsState()
    val replayMode by container.settings.replayModeFlow.collectAsState()
    val liveOverlay by container.settings.liveOverlayFlow.collectAsState()
    var feedback by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LocalSparshColors.current.surface,
        shape = RoundedCornerShape(22.dp),
        title = { Text("App Settings", color = LocalSparshColors.current.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingSwitchRow("Floating Live HackMatrix Overlay", liveOverlay) {
                    container.settings.liveOverlayEnabled = it
                }
                SettingSwitchRow("Sample 6-Month History (Ramesh)", sampleHistory) {
                    container.settings.sampleHistoryEnabled = it
                }
                SettingSwitchRow("Asset Fixture Replay Mode", replayMode) {
                    container.settings.replayMode = it
                }
                ClinicalSecondaryButton(
                    text = "Open Clinical Guide & HAL Matrix",
                    onClick = onOpenGuide
                )
                ClinicalSecondaryButton(
                    text = "Reset Cached 24h Calibration",
                    onClick = {
                        scope.launch {
                            container.reports.invalidateCalibrations()
                            container.updateSession { it.copy(calibration = null) }
                            feedback = "Calibration cache cleared — next screening runs a fresh 2s sweep."
                        }
                    }
                )
                if (activeProfile != null && !activeProfile.isSampleDemoProfile) {
                    ClinicalSecondaryButton(
                        text = "Delete Profile: ${activeProfile.displayName}",
                        borderColor = LocalSparshColors.current.coral,
                        textColor = LocalSparshColors.current.coral,
                        onClick = {
                            scope.launch {
                                container.reports.deleteProfile(activeProfile.profileId)
                                container.settings.activeProfileId = null
                                feedback = "Deleted ${activeProfile.displayName}."
                            }
                        }
                    )
                }
                feedback?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = LocalSparshColors.current.emerald)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

@Composable
private fun SettingSwitchRow(label: String, checked: Boolean, onChanged: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 8.dp))
        Switch(checked = checked, onCheckedChange = onChanged)
    }
}

@Composable
private fun AddProfileDialog(
    defaultLang: String,
    onDismiss: () -> Unit,
    onSave: (PatientProfile) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var ageText by remember { mutableStateOf("50") }
    var waistText by remember { mutableStateOf("92") }
    var sex by remember { mutableStateOf("M") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LocalSparshColors.current.surface,
        shape = RoundedCornerShape(22.dp),
        title = { Text("Create Local Profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(24); errorMsg = null },
                    label = { Text("Name (1–24 chars)") },
                    singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = ageText,
                        onValueChange = { ageText = it.filter(Char::isDigit).take(3) },
                        label = { Text("Age (18–110)") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = waistText,
                        onValueChange = { waistText = it.filter { ch -> ch.isDigit() || ch == '.' }.take(5) },
                        label = { Text("Waist (cm)") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = sex == "M", onClick = { sex = "M" }, label = { Text("Male") })
                    FilterChip(selected = sex == "F", onClick = { sex = "F" }, label = { Text("Female") })
                }
                errorMsg?.let { Text(it, color = LocalSparshColors.current.coral, style = MaterialTheme.typography.labelSmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val draft = PatientProfile(
                    profileId = UUID.randomUUID().toString(),
                    displayName = name.trim(),
                    ageYears = ageText.toIntOrNull() ?: 0,
                    sex = sex,
                    waistCm = waistText.toFloatOrNull() ?: 0f,
                    activityLevel = 20,
                    familyHistoryPts = 0,
                    isKnownDiabetic = false,
                    hasKnownPadOrClaudication = false,
                    hasVisibleFootDeformity = false,
                    hasPriorUlcerOrAmputation = false,
                    hasEndStageRenalDisease = false,
                    dnsSymptoms = DnsSymptoms(),
                    preferredLang = defaultLang,
                    isSampleDemoProfile = false
                )
                val errs = ProfileValidator.validate(draft)
                if (errs.isEmpty()) {
                    onSave(draft)
                } else {
                    errorMsg = "Invalid fields: ${errs.joinToString()}"
                }
            }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
