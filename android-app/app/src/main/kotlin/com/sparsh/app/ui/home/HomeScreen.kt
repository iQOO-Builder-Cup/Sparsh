package com.sparsh.app.ui.home

import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.outlined.PhotoCamera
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sparsh.app.AppContainer
import com.sparsh.app.R
import com.sparsh.app.ui.common.ClinicalActionButton
import com.sparsh.app.ui.common.ClinicalDisclaimerStrip
import com.sparsh.app.ui.common.ClinicalSecondaryButton
import com.sparsh.app.ui.common.MotionTokens
import com.sparsh.app.ui.common.SectionKicker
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
import com.sparsh.dsp.model.ReliabilityGrade
import com.sparsh.dsp.model.ScreeningReport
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
    onStartQuickDemo: (hasCachedCalibration: Boolean, skipToBalance: Boolean) -> Unit,
    onViewReport: (String) -> Unit,
    onOpenHistory: () -> Unit = {},
    onOpenGuide: () -> Unit = {},
    onOpenBench: () -> Unit = {},
    onOpenBenchProbe: () -> Unit = onOpenBench,
    onOpenPlantar: () -> Unit = {}
) {
    val c = LocalSparshColors.current
    val scope = rememberCoroutineScope()

    val profiles by container.reports.observeProfiles().collectAsState(initial = emptyList())
    val activeProfileId by container.settings.activeProfileIdFlow.collectAsState()
    val sampleHistory by container.settings.sampleHistoryFlow.collectAsState()
    val replayMode by container.settings.replayModeFlow.collectAsState()
    val session by container.session.collectAsState()
    val replayEffective = replayMode || session.useReplayHal
    val lang by container.settings.preferredLangFlow.collectAsState()

    var selectedSite by remember { mutableStateOf(ExamSite.HALLUX_RIGHT) }
    var selectedPosture by remember { mutableStateOf(ExamPosture.FLOOR_REST_HOME) }
    var latestReport by remember { mutableStateOf<ScreeningReport?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var explainerTopic by remember { mutableStateOf<MetricExplainerTopic?>(null) }

    val maskingState = remember(replayMode) { container.maskingController.probeMaskingState() }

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
                            container.updateSession {
                                it.copy(
                                    profileId = prof.profileId,
                                    useReplayHal = false,
                                    calibration = null
                                )
                            }
                        },
                        onAddProfile = { showAddDialog = true }
                    )
                }
            }

            // Signature Obsidian Instrument Hero — Nano Banana floating calibration render + live metrics ABOVE THE FOLD
            val rep = latestReport
            ObsidianInstrumentCard(
                cornerRadius = 26.dp,
                backdropRes = R.drawable.sparsh_home_companion,
                backdropAlpha = 0.96f,
                backdropParallaxPx = (scrollState.value * 0.14f),
                modifier = Modifier.staggeredEntrance(0)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                                letterSpacing = 0.95.sp
                            ),
                            color = Color(0xFFB5C7DF)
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
                            bgColor = pillCol.copy(alpha = 0.16f),
                            showDot = true
                        )
                    }

                    // Macro metric readout framed left of the floating frosted-glass phone halo
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            val heroStyle = MaterialTheme.typography.displayLarge.copy(
                                fontSize = 52.sp,
                                lineHeight = 52.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-1.8).sp
                            )
                            val repSensNotRun = rep != null && rep.sensory.activeTrialsCount == 0 && rep.sensory.reliabilityGrade == ReliabilityGrade.INCOMPLETE
                            when {
                                rep == null -> Text(
                                    text = "90s",
                                    style = heroStyle,
                                    color = Color.White
                                )
                                repSensNotRun -> Text(
                                    text = rep.romberg?.let { "${it.balanceStabilityPct}%" } ?: "—",
                                    style = heroStyle,
                                    color = Color.White
                                )
                                rep.sensory.aboveDeviceRange -> AnimatedMetricCounter(
                                    targetValue = maxOf(rep.sensory.deviceMaxVeqv, rep.sensory.provisionalVeqv),
                                    format = { v -> ">${String.format(Locale.US, "%.0f", v)}" },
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
                            Spacer(modifier = Modifier.width(7.dp))
                            Text(
                                text = when {
                                    rep == null -> "foot check"
                                    repSensNotRun -> if (rep.romberg != null) "balance" else "not run"
                                    else -> "V-eqv*"
                                },
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.5.sp),
                                color = Color(0xFFD2DDF0),
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                        }
                        // Frosted glass hardware capability strip on left below metric
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val repSensNotRunChip = rep != null && rep.sensory.activeTrialsCount == 0 && rep.sensory.reliabilityGrade == ReliabilityGrade.INCOMPLETE
                            if (rep != null && !repSensNotRunChip) {
                                HeroMiniChip(String.format(Locale.US, "%.0f dB · %.2fg", rep.sensory.isoDb, rep.sensory.thresholdGrms))
                            } else {
                                HeroMiniChip("90s Exam")
                            }
                            HeroMiniChip("400 Hz IMU")
                            HeroMiniChip("0 B Sent", dotColor = Color(0xFF34D399))
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Calibrated horizontal spectrum bar (Oura / Withings precision gauge)
                    val repHasSens = rep != null && !(rep.sensory.activeTrialsCount == 0 && rep.sensory.reliabilityGrade == ReliabilityGrade.INCOMPLETE)
                    PrecisionSpectrumMeter(
                        valueVeqv = if (repHasSens) maxOf(rep!!.sensory.provisionalVeqv, if (rep.sensory.aboveDeviceRange) rep.sensory.deviceMaxVeqv else 0f) else 10f,
                        showMarker = repHasSens
                    )

                    // Crisp pure-white primary action directly inside the hero slab (>= 56dp)
                    ClinicalActionButton(
                        text = stringResource(R.string.home_start_full),
                        enabled = activeProfile != null,
                        containerColor = Color.White,
                        contentColor = c.textPrimary,
                        onClick = {
                            val sessionReplay = activeProfile?.isSampleDemoProfile == true && !container.isSvptSupportedLive()
                            container.resetExamOutputs(keepCalibration = !sessionReplay && !session.useReplayHal)
                            container.updateSession {
                                it.copy(
                                    profileId = activeProfile?.profileId,
                                    site = selectedSite,
                                    posture = selectedPosture,
                                    demoMode = false,
                                    useReplayHal = sessionReplay,
                                    calibration = it.calibration?.takeIf { c -> !sessionReplay && !session.useReplayHal }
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

            // Clean Hairline Exam Configuration Sheet (zero nested bordered boxes!)
            HairlineSheet(modifier = Modifier.staggeredEntrance(2)) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SectionKicker(stringResource(R.string.home_posture_label))
                        val isSampleMode = replayEffective && activeProfile?.isSampleDemoProfile == true
                        Text(
                            text = when {
                                isSampleMode -> "Sample demo replay (simulated)"
                                replayEffective -> "Fixture replay (simulated)"
                                else -> "Live sensors"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (replayEffective) c.indigo else c.emerald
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
                        enabled = activeProfile != null,
                        borderColor = c.borderStrong,
                        textColor = c.textPrimary,
                        onClick = {
                            scope.launch {
                                val isSample = activeProfile?.isSampleDemoProfile == true
                                val sessionReplay = isSample && !container.isSvptSupportedLive()
                                val willReplay = container.settings.replayMode || sessionReplay
                                val skipToBalance = !willReplay && !container.isSvptSupportedLive()
                                container.resetExamOutputs(keepCalibration = false)
                                container.updateSession {
                                    it.copy(
                                        profileId = activeProfile?.profileId,
                                        site = ExamSite.FINGERTIP_DEMO,
                                        posture = ExamPosture.CORNER_TOUCH_DEMO,
                                        demoMode = true,
                                        useReplayHal = sessionReplay,
                                        calibration = null
                                    )
                                }
                                if (skipToBalance) {
                                    onStartQuickDemo(false, true)
                                } else {
                                    val calKey = container.calibrationDeviceKey()
                                    val cached = container.reports.latestValidCalibration(deviceModel = calKey)
                                        ?.takeIf { container.isCalibrationValidForCurrentHal(it) }
                                    container.updateSession { it.copy(calibration = cached) }
                                    onStartQuickDemo(cached != null, false)
                                }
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
                    val sessionReplay = activeProfile?.isSampleDemoProfile == true && !container.isSvptSupportedLive()
                    container.resetExamOutputs(keepCalibration = !sessionReplay && !session.useReplayHal)
                    container.updateSession {
                        it.copy(
                            profileId = activeProfile?.profileId,
                            site = selectedSite,
                            posture = selectedPosture,
                            demoMode = false,
                            useReplayHal = sessionReplay,
                            calibration = it.calibration?.takeIf { c -> !sessionReplay && !session.useReplayHal }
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

            // Plantar Vision & Adreno GLES 3.2 Relative Perfusion Scan (branch preview)
            HairlineSheet(modifier = Modifier.staggeredEntrance(2)) {
                val pv = session.plantarVision
                val pvThumb = remember(pv?.roiImageUri) {
                    pv?.roiImageUri?.let { runCatching { BitmapFactory.decodeFile(it) }.getOrNull() }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenPlantar() },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.accentSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        if (pvThumb != null) {
                            Image(
                                bitmap = pvThumb.asImageBitmap(),
                                contentDescription = "Latest plantar scan thumbnail",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.PhotoCamera,
                                contentDescription = null,
                                tint = c.accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.plantar_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = c.textPrimary
                        )
                        Text(
                            text = if (pv != null) {
                                "${pv.mode} · Δ ${"%.2f".format(Locale.US, pv.maxRelativePerfusionDelta)} (${pv.peakZoneName}) · ${if (pv.flashAmbientSubtracted) "Flash pair" else "Single frame"}"
                            } else {
                                "Camera2 + GLES 3.2 relative perfusion · Offline preview"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.textSecondary
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = c.textTertiary
                    )
                }
            }

            // Latest Report / Featured Sample Case Showcase
            if (rep != null) {
                val isRameshShowcase = rep.isSampleRecord && chronoRecent.size >= 2
                HairlineSheet(modifier = Modifier.staggeredEntrance(3)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SectionKicker(
                                if (isRameshShowcase) {
                                    "Sample Case · ${activeProfile?.ageYears ?: 58}${activeProfile?.sex ?: "M"}"
                                } else {
                                    stringResource(R.string.home_last_report)
                                }
                            )
                            if (rep.isSampleRecord) {
                                val delta = if (chronoRecent.size >= 2) {
                                    chronoRecent.last().sensory.provisionalVeqv - chronoRecent.first().sensory.provisionalVeqv
                                } else {
                                    0f
                                }
                                SparshStatusPill(
                                    label = if (delta > 0.1f) {
                                        String.format(Locale.US, "%d visits · +%.1f V*", chronoRecent.size, delta)
                                    } else {
                                        "Sample"
                                    },
                                    fgColor = if (delta > 0.1f) c.amber else c.indigo,
                                    bgColor = if (delta > 0.1f) c.amberSoft else c.indigoSoft,
                                    showDot = true
                                )
                            }
                        }
                        TierBadge(tier = rep.iwgdfTier)
                        if (isRameshShowcase) {
                            val firstV = chronoRecent.first().sensory.provisionalVeqv
                            val lastV = chronoRecent.last().sensory.provisionalVeqv
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(c.surfaceAlt)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                CaseStatCell("6-Month Shift", String.format(Locale.US, "%.1f → %.1f V*", firstV, lastV))
                                CaseStatCell("Romberg Ratio", rep.romberg?.rombergRatio?.let { String.format(Locale.US, "%.2f×", it) } ?: "—")
                                CaseStatCell("MDRF IDRS", "${rep.idrsScore}/100")
                            }
                            Text(
                                text = "A single check still reads < 15 V*, yet longitudinal tracking across ${chronoRecent.size} visits catches steady upward drift early.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.textSecondary
                            )
                        } else {
                            val repSensSkip = rep.sensory.activeTrialsCount == 0 && rep.sensory.reliabilityGrade == ReliabilityGrade.INCOMPLETE
                            val sensLabel = when {
                                repSensSkip -> "Sensory skipped"
                                rep.sensory.aboveDeviceRange -> String.format(Locale.US, "Threshold >%.0f V-eqv*", maxOf(rep.sensory.deviceMaxVeqv, rep.sensory.provisionalVeqv))
                                else -> String.format(Locale.US, "Threshold %.1f V-eqv*", rep.sensory.provisionalVeqv)
                            }
                            Text(
                                text = "$sensLabel · Honesty ${rep.sensory.catchHonestyPct}% · IDRS ${rep.idrsScore}/100",
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.textSecondary
                            )
                        }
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
                    val latestSensNotRun = repLatest.sensory.activeTrialsCount == 0 && repLatest.sensory.reliabilityGrade == ReliabilityGrade.INCOMPLETE
                    VitalsSparklineCard(
                        items = listOf(
                            VitalSparklineItem(
                                title = "Foot Sensitivity",
                                subtitle = if (latestSensNotRun) {
                                    "Sensory exam not run"
                                } else {
                                    String.format(Locale.US, "%.1f dB · %.3fg RMS", repLatest.sensory.isoDb, repLatest.sensory.thresholdGrms)
                                },
                                valueText = when {
                                    latestSensNotRun -> "Skipped"
                                    repLatest.sensory.aboveDeviceRange -> String.format(Locale.US, ">%.0f V*", maxOf(repLatest.sensory.deviceMaxVeqv, repLatest.sensory.provisionalVeqv))
                                    else -> String.format(Locale.US, "%.1f V*", repLatest.sensory.provisionalVeqv)
                                },
                                icon = Icons.Outlined.Sensors,
                                tint = c.accent,
                                softBg = c.accentSoft,
                                series = chronoRecent.filter { it.sensory.activeTrialsCount > 0 }.map { it.sensory.provisionalVeqv },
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
                    container.updateSession {
                        it.copy(
                            profileId = profile.profileId,
                            useReplayHal = false,
                            calibration = null
                        )
                    }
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
                drawCircle(Color(0x3834D399), radius = 11.dp.toPx(), center = Offset(px, cy))
                drawCircle(Color(0x70FFFFFF), radius = 7.5.dp.toPx(), center = Offset(px, cy))
                drawCircle(Color.White, radius = 5.dp.toPx(), center = Offset(px, cy))
                drawCircle(Color(0xFF060F18), radius = 2.2.dp.toPx(), center = Offset(px, cy))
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
                val maxV = (slice.maxOrNull() ?: 1f).coerceAtLeast(0.01f)
                slice.forEachIndexed { idx, v ->
                    // Honest zero-anchored proportional scale so mild dips aren't exaggerated
                    val norm = (v / maxV).coerceIn(0.24f, 1f)
                    val bh = norm * size.height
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
private fun HeroMiniChip(
    text: String,
    dotColor: Color? = null
) {
    Surface(
        shape = RoundedCornerShape(99.dp),
        color = Color(0x280B1424),
        border = BorderStroke(0.7.dp, Color(0x30FFFFFF))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (dotColor != null) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum"
                ),
                color = Color(0xFFE2ECF8),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CaseStatCell(label: String, value: String) {
    val c = LocalSparshColors.current
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label.uppercase(Locale.US),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 0.5.sp),
            color = c.textTertiary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Bold),
            color = c.textPrimary
        )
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
                    text = "Open Clinical Guide",
                    onClick = onOpenGuide
                )
                ClinicalSecondaryButton(
                    text = "Reset Cached 24h Calibration",
                    onClick = {
                        scope.launch {
                            container.reports.invalidateCalibrations()
                            container.updateSession { it.copy(calibration = null) }
                            container.notifyCalibrationsInvalidated()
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
