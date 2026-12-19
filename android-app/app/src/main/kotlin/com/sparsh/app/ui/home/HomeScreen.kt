package com.sparsh.app.ui.home

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import com.sparsh.app.ui.common.MotionTokens
import com.sparsh.app.ui.common.SectionKicker
import com.sparsh.app.ui.common.SparshCard
import com.sparsh.app.ui.common.TierBadge
import com.sparsh.app.ui.common.rememberReducedMotion
import com.sparsh.app.ui.common.staggeredEntrance
import com.sparsh.app.ui.common.tactilePressScale
import com.sparsh.app.ui.components.AnimatedMetricCounter
import com.sparsh.app.ui.components.EditorialScreenTitle
import com.sparsh.app.ui.components.EditorialTopBar
import com.sparsh.app.ui.components.HairlineSheet
import com.sparsh.app.ui.components.InteractivePostureDiagram
import com.sparsh.app.ui.components.MetricExplainerSheet
import com.sparsh.app.ui.components.MetricExplainerTopic
import com.sparsh.app.ui.components.ObsidianInstrumentCard
import com.sparsh.app.ui.components.PatientCarouselRow
import com.sparsh.app.ui.components.PillSegmentSelector
import com.sparsh.app.ui.components.SparshStatusPill
import com.sparsh.app.ui.components.StudioShowcasePager
import com.sparsh.app.ui.components.VitalSparklineItem
import com.sparsh.app.ui.components.VitalsSparklineCard
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.dsp.ProfileValidator
import com.sparsh.dsp.model.AcousticMaskingState
import com.sparsh.dsp.model.DnsSymptoms
import com.sparsh.dsp.model.ExamPosture
import com.sparsh.dsp.model.ExamSite
import com.sparsh.dsp.model.IwgdfScreeningTier
import com.sparsh.dsp.model.PatientProfile
import com.sparsh.dsp.model.ScreeningReport
import com.sparsh.sensors.DeviceTier
import com.sparsh.sensors.ProbeVerdict
import com.sparsh.vault.SampleHistorySeeder
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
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
    val todayLabel = remember { SimpleDateFormat("EEEE, d MMM", Locale.US).format(Date()) }
    val scrollState = rememberScrollState()
    val scrolledFrac = (scrollState.value / 72f).coerceIn(0f, 1f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
    ) {
        EditorialTopBar(
            title = "Sparsh",
            subtitle = null,
            lang = lang,
            onToggleLang = { container.settings.preferredLang = if (lang == "hi") "en" else "hi" },
            onOpenHud = onOpenHud,
            showBrandLogo = true,
            showDivider = false,
            scrolledFraction = scrolledFrac
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Editorial serif greeting (Oura v4 / Function Health hierarchy)
            Column(
                modifier = Modifier.padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                EditorialScreenTitle(
                    kicker = "$todayLabel · Offline · 0 bytes sent",
                    title = activeProfile?.displayName ?: stringResource(R.string.home_title)
                )
                if (profiles.isNotEmpty()) {
                    PatientCarouselRow(
                        profiles = profiles,
                        activeProfileId = activeProfile?.profileId,
                        onSelectProfile = { prof ->
                            container.settings.activeProfileId = prof.profileId
                            container.updateSession { it.copy(profileId = prof.profileId) }
                        },
                        onAddProfile = { showAddDialog = true }
                    )
                }
            }

            // Signature Obsidian Instrument Hero — puts primary CTA & score ABOVE THE FOLD
            val rep = latestReport
            ObsidianInstrumentCard(
                cornerRadius = 24.dp,
                backdropRes = R.drawable.sparsh_hero_sculpture,
                backdropAlpha = 0.68f,
                backdropParallaxPx = (scrollState.value * 0.14f),
                modifier = Modifier.staggeredEntrance(0)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (rep != null) "VIBROTACTILE INDEX" else "READY TO SCREEN",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.9.sp
                            ),
                            color = Color(0xFFAAB9CF)
                        )
                        val (pillTxt, pillCol) = when {
                            rep == null -> "Offline · Local" to Color(0xFF6EE7B7)
                            rep.iwgdfTier == IwgdfScreeningTier.TIER_0_VERY_LOW -> "Tier 0 · Low" to Color(0xFF6EE7B7)
                            rep.iwgdfTier == IwgdfScreeningTier.TIER_1_LOW -> "Tier 1 · Borderline" to Color(0xFFFCD34D)
                            rep.iwgdfTier == IwgdfScreeningTier.TIER_2_MODERATE -> "Tier 2 · Moderate" to Color(0xFFFCD34D)
                            else -> "Tier 3 · High" to Color(0xFFFDA4AF)
                        }
                        SparshStatusPill(
                            label = pillTxt,
                            fgColor = pillCol,
                            bgColor = pillCol.copy(alpha = 0.14f),
                            showDot = true
                        )
                    }

                    // Macro metric readout
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            val heroStyle = MaterialTheme.typography.displayLarge.copy(
                                fontSize = 46.sp,
                                lineHeight = 46.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-1.6).sp
                            )
                            when {
                                rep == null -> Text(
                                    text = "90s",
                                    style = heroStyle,
                                    color = Color.White
                                )
                                rep.sensory.aboveDeviceRange -> AnimatedMetricCounter(
                                    targetValue = rep.sensory.deviceMaxVeqv,
                                    format = { v -> "≥${String.format(Locale.US, "%.0f", v)}" },
                                    style = heroStyle,
                                    color = Color.White
                                )
                                else -> AnimatedMetricCounter(
                                    targetValue = rep.sensory.provisionalVeqv,
                                    format = { v -> String.format(Locale.US, "%.1f", v) },
                                    style = heroStyle,
                                    color = Color.White
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (rep == null) "foot check" else "V-eqv*",
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                                color = Color(0xFFC2CEE0),
                                modifier = Modifier.padding(bottom = 7.dp)
                            )
                        }
                        if (rep != null) {
                            Text(
                                text = String.format(Locale.US, "%.0f dB · %.2fg", rep.sensory.isoDb, rep.sensory.thresholdGrms),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFAAB9CF),
                                modifier = Modifier.padding(bottom = 9.dp)
                            )
                        }
                    }

                    // Calibrated horizontal spectrum bar (Oura / Withings precision gauge)
                    PrecisionSpectrumMeter(
                        valueVeqv = rep?.sensory?.provisionalVeqv ?: 10f,
                        showMarker = rep != null
                    )

                    // Crisp pure-white primary action directly inside the hero slab (>= 56dp)
                    ClinicalActionButton(
                        text = if (showErmBanner) {
                            stringResource(R.string.home_start_balance_idrs)
                        } else {
                            stringResource(R.string.home_start_full)
                        },
                        enabled = activeProfile != null,
                        containerColor = Color.White,
                        contentColor = c.textPrimary,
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
                }
            }

            // Asymmetrical 2-Column Bento Companion Row (Balance & Catch Honesty above the fold!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .staggeredEntrance(1),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BentoMetricTile(
                    label = "BALANCE",
                    value = rep?.romberg?.let { "${it.balanceStabilityPct}%" } ?: "—",
                    numericTarget = rep?.romberg?.balanceStabilityPct?.toFloat(),
                    numericFormat = { v -> "${v.toInt()}%" },
                    sub = rep?.romberg?.rombergRatio?.let { String.format(Locale.US, "Ratio %.2fx", it) } ?: "15s EO/EC sway",
                    accent = c.indigo,
                    bars = chronoRecent.mapNotNull { it.romberg?.balanceStabilityPct?.toFloat()?.div(100f) }.ifEmpty { listOf(0.55f, 0.72f, 0.68f, 0.82f) },
                    onClick = { explainerTopic = MetricExplainerTopic.BALANCE },
                    modifier = Modifier.weight(1f)
                )
                BentoMetricTile(
                    label = "HONESTY",
                    value = rep?.let { "${it.sensory.catchHonestyPct}%" } ?: "—",
                    numericTarget = rep?.sensory?.catchHonestyPct?.toFloat(),
                    numericFormat = { v -> "${v.toInt()}%" },
                    sub = rep?.let { "${it.sensory.shamTotal - it.sensory.shamFalsePositives}/${it.sensory.shamTotal} sham passed" } ?: "0% sham trials",
                    accent = if ((rep?.sensory?.catchHonestyPct ?: 100) >= 70) c.emerald else c.coral,
                    bars = chronoRecent.map { it.sensory.catchHonestyPct / 100f }.ifEmpty { listOf(1f, 1f, 1f, 1f) },
                    onClick = { explainerTopic = MetricExplainerTopic.HONESTY },
                    modifier = Modifier.weight(1f)
                )
            }

            // Hardware guard banners (calm flat semantic surface, zero loud outline stack)
            AnimatedExamBanner(visible = showErmBanner) {
                SparshCard(borderColor = c.coral.copy(alpha = 0.25f), backgroundColor = c.coralSoft) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = stringResource(R.string.erm_guard_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = c.coral
                        )
                        Text(
                            text = stringResource(R.string.erm_guard_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.textPrimary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            ClinicalSecondaryButton(
                                text = "Run 5-Path Probe",
                                borderColor = c.borderStrong,
                                textColor = c.textPrimary,
                                onClick = onOpenBenchProbe,
                                modifier = Modifier.weight(1f)
                            )
                            ClinicalSecondaryButton(
                                text = "Replay Mode",
                                borderColor = c.coral.copy(alpha = 0.4f),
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
                    SparshCard(borderColor = badgeColor.copy(alpha = 0.25f), backgroundColor = badgeBg) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (isCompressed) {
                                    String.format(Locale.US, "IMU-Verified · Compressed Range (%.1f dB) — OS reports amp=false", ov.drDb)
                                } else {
                                    String.format(Locale.US, "IMU-Verified · %s (%.1f dB) — OS reports amp=false", ov.pathId, ov.drDb)
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = badgeColor
                            )
                            Text(
                                text = "Attr: ${ov.attrMode.label} · Low-Amp Zoom: ${if (ov.lowAmpMode) "ON" else "OFF"}. Physical sweep passed >= 1.8x gate.",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.textSecondary
                            )
                            ClinicalSecondaryButton(
                                text = "Re-probe / Reset Override",
                                onClick = onOpenBenchProbe
                            )
                        }
                    }
                }
            }

            // Clean Hairline Exam Configuration Sheet (zero nested bordered boxes!)
            HairlineSheet(modifier = Modifier.staggeredEntrance(2)) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SectionKicker(stringResource(R.string.home_posture_label))
                        Text(
                            text = if (replayMode) "Fixture replay" else "Live sensors",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (replayMode) c.indigo else c.emerald
                        )
                    }

                    AnimatedContent(
                        targetState = selectedSite to selectedPosture,
                        transitionSpec = {
                            fadeIn(tween(MotionTokens.ENTER_MS, easing = MotionTokens.EaseOut)) togetherWith
                                fadeOut(tween(MotionTokens.EXIT_MS, easing = MotionTokens.EaseOut))
                        },
                        label = "home_posture_preview"
                    ) { (site, posture) ->
                        InteractivePostureDiagram(site = site, posture = posture)
                    }

                    HorizontalDivider(thickness = 0.8.dp, color = c.border)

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

                    PillSegmentSelector(
                        options = listOf("Right Hallux", "Left Hallux"),
                        selectedIndex = if (selectedSite == ExamSite.HALLUX_RIGHT) 0 else 1,
                        onSelect = { selectedSite = if (it == 0) ExamSite.HALLUX_RIGHT else ExamSite.HALLUX_LEFT }
                    )

                    val isEarphones = maskingState == AcousticMaskingState.EARPHONES_ACTIVE
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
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

                    ClinicalSecondaryButton(
                        text = stringResource(R.string.home_start_demo),
                        enabled = !showErmBanner && activeProfile != null,
                        borderColor = c.borderStrong,
                        textColor = c.textPrimary,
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

            // Interactive studio showcase pager with 3D hardware renders & depth parallax
            StudioShowcasePager(
                onOpenGuide = onOpenGuide,
                onOpenBenchProbe = onOpenBenchProbe,
                onStartScreening = {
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
                },
                modifier = Modifier.staggeredEntrance(2)
            )

            // Balanced 4-column Quick Actions (zero clipping, exact "HW Bench" node preserved)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .staggeredEntrance(2),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickUtilityTile("+ Profile", Icons.Outlined.PersonAdd, { showAddDialog = true }, Modifier.weight(1f))
                QuickUtilityTile("Settings", Icons.Outlined.Settings, { showSettingsDialog = true }, Modifier.weight(1f))
                QuickUtilityTile("HW Bench", Icons.Outlined.Memory, onOpenBench, Modifier.weight(1f))
                QuickUtilityTile("Trends", Icons.AutoMirrored.Outlined.ShowChart, onOpenHistory, Modifier.weight(1f))
            }

            // Latest Report Summary
            if (rep != null) {
                HairlineSheet(modifier = Modifier.staggeredEntrance(3)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SectionKicker(stringResource(R.string.home_last_report))
                            if (rep.isSampleRecord) {
                                SparshStatusPill(label = "Sample", fgColor = c.coral, bgColor = c.coralSoft)
                            }
                        }
                        TierBadge(tier = rep.iwgdfTier)
                        Text(
                            text = String.format(
                                Locale.US,
                                "Threshold %.1f V-eqv* · Honesty %d%% · IDRS %d/100",
                                rep.sensory.provisionalVeqv,
                                rep.sensory.catchHonestyPct,
                                rep.idrsScore
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.textSecondary
                        )
                        ClinicalSecondaryButton(
                            text = "Open Full Report & 6-Month Trend",
                            onClick = { onViewReport(rep.sessionId) }
                        )
                    }
                }
            }

            // Grouped Apple Health style Vitals Snapshot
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
                        SectionKicker("Vitals Snapshot")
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
                                imageVector = Icons.Outlined.ChevronRight,
                                contentDescription = null,
                                tint = c.accent,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    VitalsSparklineCard(
                        items = listOf(
                            VitalSparklineItem(
                                title = "Foot Sensitivity",
                                subtitle = String.format(Locale.US, "%.1f dB · %.3fg RMS", repLatest.sensory.isoDb, repLatest.sensory.thresholdGrms),
                                valueText = String.format(Locale.US, "%.1f V*", repLatest.sensory.provisionalVeqv),
                                icon = Icons.Outlined.Sensors,
                                tint = c.accent,
                                softBg = c.accentSoft,
                                series = chronoRecent.map { it.sensory.provisionalVeqv },
                                onClick = { explainerTopic = MetricExplainerTopic.SENSITIVITY }
                            ),
                            VitalSparklineItem(
                                title = "Balance Stability",
                                subtitle = "Chest-held Romberg sway",
                                valueText = repLatest.romberg?.let { "${it.balanceStabilityPct}%" } ?: "—",
                                icon = Icons.Outlined.AccessibilityNew,
                                tint = c.indigo,
                                softBg = c.indigoSoft,
                                series = chronoRecent.mapNotNull { it.romberg?.balanceStabilityPct?.toFloat() },
                                onClick = { explainerTopic = MetricExplainerTopic.BALANCE }
                            ),
                            VitalSparklineItem(
                                title = "Catch Honesty",
                                subtitle = "${repLatest.sensory.shamTotal - repLatest.sensory.shamFalsePositives}/${repLatest.sensory.shamTotal} silent shams passed",
                                valueText = "${repLatest.sensory.catchHonestyPct}%",
                                icon = Icons.Outlined.CheckCircle,
                                tint = if (repLatest.sensory.catchHonestyPct >= 70) c.emerald else c.coral,
                                softBg = if (repLatest.sensory.catchHonestyPct >= 70) c.emeraldSoft else c.coralSoft,
                                series = chronoRecent.map { it.sensory.catchHonestyPct.toFloat() },
                                onClick = { explainerTopic = MetricExplainerTopic.HONESTY }
                            ),
                            VitalSparklineItem(
                                title = "MDRF IDRS Score",
                                subtitle = "Prompts HbA1c if ≥ 60",
                                valueText = "${repLatest.idrsScore}/100",
                                icon = Icons.AutoMirrored.Outlined.Assignment,
                                tint = c.amber,
                                softBg = c.amberSoft,
                                series = chronoRecent.map { it.idrsScore.toFloat() },
                                onClick = { explainerTopic = MetricExplainerTopic.IDRS }
                            )
                        )
                    )
                }
            }

            ClinicalDisclaimerStrip(modifier = Modifier.staggeredEntrance(4))
            Spacer(modifier = Modifier.height(106.dp))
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
private fun PrecisionSpectrumMeter(
    valueVeqv: Float,
    showMarker: Boolean
) {
    val reducedMotion = rememberReducedMotion()
    val target = (valueVeqv / 40f).coerceIn(0.03f, 0.97f)
    val frac by animateFloatAsState(
        targetValue = target,
        animationSpec = if (reducedMotion) tween(1) else MotionTokens.fluidSpring(stiffness = 220f),
        label = "spectrum_pin"
    )
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
        ) {
            val cy = size.height / 2f
            val hBar = 5.dp.toPx()
            val gap = 3.dp.toPx()
            val w1 = size.width * (15f / 40f) - gap / 2f
            val w2 = size.width * (10f / 40f) - gap
            val w3 = size.width * (15f / 40f) - gap / 2f

            drawRoundRect(Color(0xFF34D399), Offset(0f, cy - hBar / 2f), Size(w1, hBar), CornerRadius(3.dp.toPx()))
            drawRoundRect(Color(0xFFFBBF24), Offset(w1 + gap, cy - hBar / 2f), Size(w2, hBar), CornerRadius(3.dp.toPx()))
            drawRoundRect(Color(0xFFFB7185), Offset(w1 + gap + w2 + gap, cy - hBar / 2f), Size(w3, hBar), CornerRadius(3.dp.toPx()))

            if (showMarker) {
                val px = frac * size.width
                drawCircle(Color(0x55FFFFFF), radius = 8.dp.toPx(), center = Offset(px, cy))
                drawCircle(Color.White, radius = 5.dp.toPx(), center = Offset(px, cy))
                drawCircle(Color(0xFF0B1424), radius = 2.dp.toPx(), center = Offset(px, cy))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("0", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = Color(0xFF8C9EB8))
            Text("15V* borderline", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = Color(0xFF8C9EB8))
            Text("25V*", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = Color(0xFF8C9EB8))
            Text("40", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = Color(0xFF8C9EB8))
        }
    }
}

@Composable
private fun BentoMetricTile(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    bars: List<Float>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    numericTarget: Float? = null,
    numericFormat: ((Float) -> String)? = null
) {
    val c = LocalSparshColors.current
    val src = remember(label) { MutableInteractionSource() }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = c.surface,
        border = BorderStroke(0.8.dp, c.border),
        modifier = modifier
            .heightIn(min = 122.dp)
            .tactilePressScale(src)
            .clip(RoundedCornerShape(20.dp))
            .clickable(interactionSource = src, indication = null, onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.7.sp
                    ),
                    color = c.textTertiary
                )
                val tileStyle = MaterialTheme.typography.displayLarge.copy(
                    fontSize = 26.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.Bold
                )
                if (numericTarget != null && numericFormat != null) {
                    AnimatedMetricCounter(
                        targetValue = numericTarget,
                        format = numericFormat,
                        style = tileStyle,
                        color = c.textPrimary
                    )
                } else {
                    Text(
                        text = value,
                        style = tileStyle,
                        color = c.textPrimary
                    )
                }
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp)
                    .padding(vertical = 2.dp)
            ) {
                val slice = bars.takeLast(6).ifEmpty { listOf(0.5f) }
                val n = slice.size
                val gap = 5.dp.toPx()
                val bw = ((size.width - gap * (n - 1)) / n).coerceAtLeast(4f)
                val minV = slice.minOrNull() ?: 0f
                val maxV = slice.maxOrNull() ?: 1f
                val span = maxV - minV
                slice.forEachIndexed { idx, v ->
                    val norm = if (span > 0.015f) {
                        0.28f + 0.72f * ((v - minV) / span)
                    } else {
                        0.68f
                    }
                    val bh = norm.coerceIn(0.24f, 1f) * size.height
                    val x = idx * (bw + gap)
                    drawRoundRect(
                        color = if (idx == n - 1) accent else accent.copy(alpha = 0.20f),
                        topLeft = Offset(x, size.height - bh),
                        size = Size(bw, bh),
                        cornerRadius = CornerRadius(4.dp.toPx())
                    )
                }
            }
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = c.textSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun QuickUtilityTile(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    val src = remember(label) { MutableInteractionSource() }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = c.surface,
        border = BorderStroke(0.8.dp, c.border),
        modifier = modifier
            .tactilePressScale(src)
            .clip(RoundedCornerShape(14.dp))
            .clickable(interactionSource = src, indication = null, onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = c.textPrimary, modifier = Modifier.size(18.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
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
