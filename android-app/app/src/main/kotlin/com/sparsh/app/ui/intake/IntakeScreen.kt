package com.sparsh.app.ui.intake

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sparsh.app.AppContainer
import com.sparsh.app.R
import com.sparsh.app.ui.common.AnimatedExamBanner
import com.sparsh.app.ui.common.ClinicalActionButton
import com.sparsh.app.ui.common.SectionKicker
import com.sparsh.app.ui.common.SparshCard
import com.sparsh.app.ui.common.SparshProgressBar
import com.sparsh.app.ui.components.EditorialScreenTitle
import com.sparsh.app.ui.components.EditorialTopBar
import com.sparsh.app.ui.components.HeroCompactRadialGauge
import com.sparsh.app.ui.components.ObsidianInstrumentCard
import com.sparsh.app.ui.components.ScreeningStepHeaderRail
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.dsp.DnsSymptomChecker
import com.sparsh.dsp.IdrsCalculator
import com.sparsh.dsp.ProfileValidator
import com.sparsh.dsp.model.DnsSymptoms
import com.sparsh.dsp.model.IdrsBand
import com.sparsh.dsp.model.PatientProfile
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IntakeScreen(
    container: AppContainer,
    onOpenHud: () -> Unit,
    onBack: () -> Unit,
    onProceedCalibration: () -> Unit
) {
    val c = LocalSparshColors.current
    val scope = rememberCoroutineScope()
    val session by container.session.collectAsState()
    val lang by container.settings.preferredLangFlow.collectAsState()

    var baseProfile by remember { mutableStateOf<PatientProfile?>(null) }
    var ageText by remember { mutableStateOf("54") }
    var sex by remember { mutableStateOf("M") }
    var waistInput by remember { mutableStateOf("94") }
    var useInches by remember { mutableStateOf(false) }
    var activityPts by remember { mutableIntStateOf(20) }
    var familyPts by remember { mutableIntStateOf(10) }
    var isKnownDiabetic by remember { mutableStateOf(false) }

    var pad by remember { mutableStateOf(false) }
    var deformity by remember { mutableStateOf(false) }
    var priorUlcer by remember { mutableStateOf(false) }
    var esrd by remember { mutableStateOf(false) }

    var dnsNumbness by remember { mutableStateOf(false) }
    var dnsTingling by remember { mutableStateOf(false) }
    var dnsBurning by remember { mutableStateOf(false) }
    var dnsSore by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(session.profileId) {
        val pid = session.profileId ?: return@LaunchedEffect
        val loaded = container.reports.getProfile(pid) ?: return@LaunchedEffect
        baseProfile = loaded
        ageText = loaded.ageYears.toString()
        sex = loaded.sex
        waistInput = String.format(Locale.US, "%.0f", loaded.waistCm)
        useInches = false
        activityPts = loaded.activityLevel
        familyPts = loaded.familyHistoryPts
        isKnownDiabetic = loaded.isKnownDiabetic
        pad = loaded.hasKnownPadOrClaudication
        deformity = loaded.hasVisibleFootDeformity
        priorUlcer = loaded.hasPriorUlcerOrAmputation
        esrd = loaded.hasEndStageRenalDisease
        dnsNumbness = loaded.dnsSymptoms.hasNumbness
        dnsTingling = loaded.dnsSymptoms.hasTingling
        dnsBurning = loaded.dnsSymptoms.hasBurningOrNightPain
        dnsSore = loaded.dnsSymptoms.hasActiveFootSore
    }

    val ageVal = (ageText.toIntOrNull() ?: 50).coerceIn(18, 110)
    val waistCmVal = remember(waistInput, useInches) {
        val raw = waistInput.toFloatOrNull() ?: 90f
        if (useInches) IdrsCalculator.inchesToCm(raw) else raw
    }.coerceIn(45f, 200f)

    val liveIdrs = remember(ageVal, sex, waistCmVal, activityPts, familyPts) {
        IdrsCalculator.score(ageVal, sex, waistCmVal, activityPts, familyPts)
    }
    val liveBand = remember(liveIdrs) { IdrsCalculator.band(liveIdrs) }
    val dnsDraft = remember(dnsNumbness, dnsTingling, dnsBurning, dnsSore) {
        DnsSymptoms(dnsNumbness, dnsTingling, dnsBurning, dnsSore)
    }
    val idrsArcColor = when (liveBand) {
        IdrsBand.LOW -> Color(0xFF4ADE80)
        IdrsBand.MODERATE -> Color(0xFFFCD34D)
        IdrsBand.HIGH -> Color(0xFFFDA4AF)
    }

    val scrollState = rememberScrollState()
    val scrolledFrac = (scrollState.value / 72f).coerceIn(0f, 1f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
    ) {
        EditorialTopBar(
            title = stringResource(R.string.intake_title),
            subtitle = baseProfile?.displayName,
            lang = lang,
            onOpenHud = onOpenHud,
            onBack = onBack,
            showDivider = false,
            scrolledFraction = scrolledFrac
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            EditorialScreenTitle(
                kicker = "Step 1 of 4 · Offline intake",
                title = "Risk & Symptom Check"
            )
            ObsidianInstrumentCard(cornerRadius = 22.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    ScreeningStepHeaderRail(activeStep = 0)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        HeroCompactRadialGauge(
                            valueText = "$liveIdrs",
                            unitText = "/ 100 IDRS",
                            badgeText = liveBand.name,
                            progress = liveIdrs / 100f,
                            arcColor = idrsArcColor,
                            size = 104.dp
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = if (isKnownDiabetic) "Known Diabetic Foot Check" else "Live Diabetes Risk Score",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White
                            )
                            Text(
                                text = if (liveBand == IdrsBand.HIGH) {
                                    "High score (≥60) flags need for confirmatory HbA1c lab testing."
                                } else {
                                    "MDRF IDRS scores age, waist, activity, and family history offline."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFFC2CEE0)
                            )
                        }
                    }
                }
            }
            SparshCard(elevationDp = 2.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Already Diagnosed with Diabetes?", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Text(
                            text = if (isKnownDiabetic) stringResource(R.string.intake_idrs_known) else "No / Unknown — IDRS prompts confirmatory HbA1c if High",
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.textSecondary
                        )
                    }
                    Switch(checked = isKnownDiabetic, onCheckedChange = { isKnownDiabetic = it })
                }
            }

            // MDRF IDRS Card
            SparshCard(elevationDp = 2.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.intake_idrs_prompt),
                            style = MaterialTheme.typography.titleMedium,
                            color = c.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        val (bandBg, bandColor) = when (liveBand) {
                            IdrsBand.LOW -> c.emeraldSoft to c.emerald
                            IdrsBand.MODERATE -> c.amberSoft to c.amber
                            IdrsBand.HIGH -> c.coralSoft to c.coral
                        }
                        Surface(
                            color = bandBg,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, bandColor.copy(alpha = 0.3f))
                        ) {
                            Text(
                                text = "IDRS $liveIdrs/100 · ${liveBand.name}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = bandColor,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                    }
                    SparshProgressBar(
                        progress = (liveIdrs / 100f).coerceIn(0f, 1f),
                        color = when (liveBand) {
                            IdrsBand.LOW -> c.emerald
                            IdrsBand.MODERATE -> c.amber
                            IdrsBand.HIGH -> c.coral
                        }
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = ageText,
                            onValueChange = { ageText = it.filter(Char::isDigit).take(3); errorMsg = null },
                            label = { Text("Age (18–110)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = waistInput,
                            onValueChange = { waistInput = it.filter { ch -> ch.isDigit() || ch == '.' }.take(5); errorMsg = null },
                            label = { Text(if (useInches) "Waist (in)" else "Waist (cm)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = sex == "M", onClick = { sex = "M" }, label = { Text("Male") })
                        FilterChip(selected = sex == "F", onClick = { sex = "F" }, label = { Text("Female") })
                        FilterChip(
                            selected = useInches,
                            onClick = {
                                val raw = waistInput.toFloatOrNull()
                                if (raw != null) {
                                    val converted = if (!useInches) raw / 2.54f else raw * 2.54f
                                    waistInput = String.format(Locale.US, "%.1f", converted)
                                }
                                useInches = !useInches
                            },
                            label = { Text(if (useInches) "Unit: inches" else "Unit: cm") }
                        )
                    }

                    Text("Physical Activity", style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(0 to "Vigorous", 10 to "Moderate", 20 to "Mild", 30 to "Sedentary").forEach { (pts, lbl) ->
                            FilterChip(
                                selected = activityPts == pts,
                                onClick = { activityPts = pts },
                                label = { Text(lbl, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    Text("Family History of Diabetes", style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(0 to "None", 10 to "One parent", 20 to "Both").forEach { (pts, lbl) ->
                            FilterChip(
                                selected = familyPts == pts,
                                onClick = { familyPts = pts },
                                label = { Text(lbl, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }

            // 4 IWGDF Foot-History Checkboxes
            SparshCard(elevationDp = 2.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SectionKicker(stringResource(R.string.intake_foot_history), modifier = Modifier.padding(bottom = 6.dp))
                    CheckRow("Leg pain on walking / known PAD", pad) { pad = it }
                    HorizontalDivider(color = c.border)
                    CheckRow("Visible foot deformity or hammertoes", deformity) { deformity = it }
                    HorizontalDivider(color = c.border)
                    CheckRow("Prior foot ulcer or amputation", priorUlcer) { priorUlcer = it }
                    HorizontalDivider(color = c.border)
                    CheckRow("End-stage renal disease (dialysis)", esrd) { esrd = it }
                }
            }

            // 4 DNS Symptom Override Checkboxes
            SparshCard(
                borderColor = if (DnsSymptomChecker.hasAnyActiveSymptom(dnsDraft)) c.coral.copy(alpha = 0.45f) else c.border,
                elevationDp = 2.dp
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SectionKicker(stringResource(R.string.intake_dns_symptoms), modifier = Modifier.padding(bottom = 2.dp))
                    Text(
                        stringResource(R.string.intake_dns_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textSecondary,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                    CheckRow("Foot numbness", dnsNumbness) { dnsNumbness = it }
                    HorizontalDivider(color = c.border)
                    CheckRow("Tingling or pins-and-needles", dnsTingling) { dnsTingling = it }
                    HorizontalDivider(color = c.border)
                    CheckRow("Burning or aching pain at night", dnsBurning) { dnsBurning = it }
                    HorizontalDivider(color = c.border)
                    CheckRow("Active unhealed foot sore or blister", dnsSore) { dnsSore = it }

                    AnimatedExamBanner(visible = DnsSymptomChecker.hasAnyActiveSymptom(dnsDraft)) {
                        Surface(
                            color = c.coralSoft,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, c.coral.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                        ) {
                            Text(
                                text = "SYMPTOM_OVERRIDE_REVIEW active — report will advise prompt clinician foot exam even if vibration passes.",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.coral,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }

            errorMsg?.let { Text(it, color = c.coral, style = MaterialTheme.typography.bodyMedium) }

            val isSampleProfile = baseProfile?.isSampleDemoProfile == true
            val skipSvptForErm = !isSampleProfile && !container.isReplayEffective() && !container.isSvptSupportedLive()
            ClinicalActionButton(
                text = if (skipSvptForErm) {
                    stringResource(R.string.intake_continue_balance)
                } else {
                    stringResource(R.string.intake_continue)
                },
                onClick = {
                    val cur = baseProfile ?: return@ClinicalActionButton
                    val rawAge = ageText.toIntOrNull() ?: 0
                    val rawWaist = waistInput.toFloatOrNull()?.let { if (useInches) IdrsCalculator.inchesToCm(it) else it } ?: 0f
                    val updated = cur.copy(
                        ageYears = rawAge,
                        sex = sex,
                        waistCm = rawWaist,
                        activityLevel = activityPts,
                        familyHistoryPts = familyPts,
                        isKnownDiabetic = isKnownDiabetic,
                        hasKnownPadOrClaudication = pad,
                        hasVisibleFootDeformity = deformity,
                        hasPriorUlcerOrAmputation = priorUlcer,
                        hasEndStageRenalDisease = esrd,
                        dnsSymptoms = dnsDraft
                    )
                    val errors = ProfileValidator.validate(updated)
                    if (errors.isNotEmpty()) {
                        errorMsg = "Check age (18–110) and waist (45–200 cm): ${errors.joinToString()}"
                        return@ClinicalActionButton
                    }
                    scope.launch {
                        val sessionReplay = updated.isSampleDemoProfile && !container.isSvptSupportedLive()
                        container.updateSession { it.copy(useReplayHal = sessionReplay) }
                        container.reports.saveProfile(updated)
                        onProceedCalibration()
                    }
                }
            )
            Spacer(modifier = Modifier.height(72.dp))
        }
    }
}

@Composable
private fun CheckRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val c = LocalSparshColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .toggleable(
                value = checked,
                role = Role.Checkbox,
                onValueChange = onCheckedChange
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = c.textPrimary,
            modifier = Modifier.weight(1f).padding(start = 10.dp)
        )
    }
}
