package com.sparsh.app.ui.home

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sparsh.app.AppContainer
import com.sparsh.app.R
import com.sparsh.app.ui.common.AnimatedExamBanner
import com.sparsh.app.ui.common.ClinicalActionButton
import com.sparsh.app.ui.common.ClinicalDisclaimerStrip
import com.sparsh.app.ui.common.ClinicalSecondaryButton
import com.sparsh.app.ui.common.SectionKicker
import com.sparsh.app.ui.common.SparshCard
import com.sparsh.app.ui.common.SparshTopBar
import com.sparsh.app.ui.common.TierBadge
import com.sparsh.app.ui.common.staggeredEntrance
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

    val maskingState = remember(replayMode) { container.maskingController.probeMaskingState() }
    val activeOverride = remember(verifiedOverrideRaw) {
        verifiedOverrideRaw?.takeIf { it.matches(Build.MODEL ?: "", Build.VERSION.SDK_INT) }
    }
    val showErmBanner = !replayMode && container.capabilities.deviceTier == DeviceTier.ERM_UNSUPPORTED_GUARD && activeOverride == null
    val showVerifiedOverrideBanner = !replayMode && container.capabilities.deviceTier == DeviceTier.ERM_UNSUPPORTED_GUARD && activeOverride != null

    LaunchedEffect(sampleHistory) {
        if (sampleHistory) {
            val existing = container.reports.getProfile(SampleHistorySeeder.SAMPLE_PROFILE_ID)
            if (existing == null) {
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

    Scaffold(
        containerColor = c.bg,
        topBar = {
            SparshTopBar(
                title = stringResource(R.string.home_title),
                profileLabel = activeProfile?.displayName ?: stringResource(R.string.app_subtitle),
                lang = lang,
                onToggleLang = { container.settings.preferredLang = if (lang == "hi") "en" else "hi" },
                onOpenHud = onOpenHud,
                showOfflinePill = true
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            AnimatedExamBanner(visible = showErmBanner) {
                SparshCard(borderColor = c.coral.copy(alpha = 0.35f), backgroundColor = c.coralSoft, elevationDp = 0.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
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
                    SparshCard(borderColor = badgeColor.copy(alpha = 0.35f), backgroundColor = badgeBg, elevationDp = 0.dp) {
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

            // Profile selector & quick utility row
            Column(
                modifier = Modifier.staggeredEntrance(0),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SectionKicker("Active Profile")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    profiles.forEach { prof ->
                        FilterChip(
                            selected = prof.profileId == activeProfile?.profileId,
                            onClick = {
                                container.settings.activeProfileId = prof.profileId
                                container.updateSession { it.copy(profileId = prof.profileId) }
                            },
                            label = { Text(prof.displayName, style = MaterialTheme.typography.labelLarge) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = false,
                        onClick = { showAddDialog = true },
                        label = { Text(stringResource(R.string.home_add_profile), style = MaterialTheme.typography.labelSmall) }
                    )
                    FilterChip(
                        selected = false,
                        onClick = { showSettingsDialog = true },
                        label = { Text("Settings", style = MaterialTheme.typography.labelSmall) }
                    )
                    FilterChip(
                        selected = false,
                        onClick = onOpenBench,
                        label = { Text("HW Bench", style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            // Primary Exam Card
            SparshCard(modifier = Modifier.staggeredEntrance(1)) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionKicker(stringResource(R.string.home_posture_label))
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
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (isEarphones) c.emerald.copy(alpha = 0.3f) else c.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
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

            // Latest report snapshot
            SparshCard(modifier = Modifier.staggeredEntrance(2)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SectionKicker(stringResource(R.string.home_last_report))
                        if (latestReport?.isSampleRecord == true) {
                            Surface(
                                color = c.coralSoft,
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, c.coral.copy(alpha = 0.25f))
                            ) {
                                Text(
                                    text = "SAMPLE",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = c.coral,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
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

            // Local privacy & disclaimer
            SparshCard(
                backgroundColor = c.accentSoft,
                borderColor = c.accent.copy(alpha = 0.22f),
                elevationDp = 0.dp,
                modifier = Modifier.staggeredEntrance(3)
            ) {
                Text(
                    text = stringResource(R.string.home_consent_text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.textPrimary
                )
            }
            ClinicalDisclaimerStrip(modifier = Modifier.staggeredEntrance(4))
            Spacer(modifier = Modifier.height(72.dp))
        }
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
            onDismiss = { showSettingsDialog = false }
        )
    }
}

@Composable
private fun HomeSettingsDialog(
    container: AppContainer,
    activeProfile: PatientProfile?,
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
