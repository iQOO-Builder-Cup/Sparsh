package com.sparsh.app.ui.guide

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sparsh.app.AppContainer
import com.sparsh.app.ui.common.ClinicalDisclaimerStrip
import com.sparsh.app.ui.common.SectionKicker
import com.sparsh.app.ui.common.staggeredEntrance
import com.sparsh.app.ui.components.DeviceHalRow
import com.sparsh.app.ui.components.HalCompatibilityMatrixCard
import com.sparsh.app.ui.components.HalRowStatus
import com.sparsh.app.ui.components.HeroKpiCell
import com.sparsh.app.ui.components.HeroKpiStrip
import com.sparsh.app.ui.components.HeroTopActionRow
import com.sparsh.app.ui.components.InteractivePostureDiagram
import com.sparsh.app.ui.components.MetricExplainerSheet
import com.sparsh.app.ui.components.MetricExplainerTopic
import com.sparsh.app.ui.components.MetricGlossaryRowCard
import com.sparsh.app.ui.components.PillSegmentSelector
import com.sparsh.app.ui.components.ProtocolStepData
import com.sparsh.app.ui.components.ProtocolTimelineCard
import com.sparsh.app.ui.components.RoyalFeatureCalloutCard
import com.sparsh.app.ui.components.SparshCurvedHeroHeader
import com.sparsh.app.ui.components.ZeroCloudPrivacyDiagramCard
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.dsp.model.ExamPosture
import com.sparsh.dsp.model.ExamSite

@Composable
fun GuideScreen(
    container: AppContainer,
    onOpenHud: () -> Unit,
    onOpenBenchProbe: () -> Unit
) {
    val c = LocalSparshColors.current
    val lang by container.settings.preferredLangFlow.collectAsState()
    var postureTab by remember { mutableIntStateOf(0) }
    var explainerTopic by remember { mutableStateOf<MetricExplainerTopic?>(null) }

    val selectedPosture = when (postureTab) {
        2 -> ExamPosture.CORNER_TOUCH_DEMO
        else -> ExamPosture.FLOOR_REST_HOME
    }
    val selectedSite = when (postureTab) {
        1 -> ExamSite.HALLUX_LEFT
        2 -> ExamSite.FINGERTIP_DEMO
        else -> ExamSite.HALLUX_RIGHT
    }

    val protocolSteps = remember(c) {
        listOf(
            ProtocolStepData(
                stepNumber = "1",
                title = "Intake & Risk History",
                durationBadge = "15s",
                detail = "Computes MDRF Indian Diabetes Risk Score (IDRS) and screens 4 IWGDF foot-history items + 4 DNS symptom overrides.",
                icon = Icons.Default.Assignment,
                tint = c.accent,
                softBg = c.accentSoft
            ),
            ProtocolStepData(
                stepNumber = "2",
                title = "Closed-Loop LRA–IMU Sweep",
                durationBadge = "2s",
                detail = "Measures actual delivered G-force per amplitude step, finds OEM deadzones, and checks monotonic dynamic range (≥ 1.8×).",
                icon = Icons.Default.Tune,
                tint = c.indigo,
                softBg = c.indigoSoft
            ),
            ProtocolStepData(
                stepNumber = "3",
                title = "QUEST+ Toe Exam & Sham Catch",
                durationBadge = "45s",
                detail = "60×5 Bayesian posterior adapts intensity after each answer. Live coupling guard pauses if pressed too hard; silent 0% shams catch guessing.",
                icon = Icons.Default.Vibration,
                tint = c.emerald,
                softBg = c.emeraldSoft
            ),
            ProtocolStepData(
                stepNumber = "4",
                title = "EO/EC Romberg + A4 Doctor PDF",
                durationBadge = "30s",
                detail = "Chest-held 400 Hz IMU tracks 0.1–5 Hz sway ellipse and Eyes-Closed ratio, then exports a SHA-256 stamped bilingual A4 PDF.",
                icon = Icons.Default.PictureAsPdf,
                tint = c.amber,
                softBg = c.amberSoft
            )
        )
    }

    val deviceRows = remember {
        listOf(
            DeviceHalRow(
                deviceName = "iQOO 16 (Target Finale)",
                socAndApi = "SD 8 Elite Gen 6 · API 36+",
                actuatorSpec = "091640 X+Z Dual-Axis LRA",
                statusLabel = "Pending Test",
                statusKind = HalRowStatus.PENDING,
                note = "Flagship 576 mm³ dual-axis motor with expected API 36 BasicEnvelope / FOAM support — probe live on finale hardware."
            ),
            DeviceHalRow(
                deviceName = "OnePlus Nord CE 3 (CPH2569)",
                socAndApi = "SM7325 · API 35",
                actuatorSpec = "X-Axis LRA · amp=true",
                statusLabel = "Compressed",
                statusKind = HalRowStatus.WARN,
                note = "HAL reports amp=true, env=false, ogg=false. Continuous createOneShot pulses measured flat (~0.10g, 0.99–1.04×) on vendor HAL."
            ),
            DeviceHalRow(
                deviceName = "realme 13 Pro (RMX3990)",
                socAndApi = "SM7435 · API 36",
                actuatorSpec = "X-Axis LRA · amp=false",
                statusLabel = "Guard Active",
                statusKind = HalRowStatus.GUARD,
                note = "HAL reports amp=false, env=false, ogg=true (silent Ch0 ≤ 0.0009g). Bypass sweeps stayed 0.78–1.44× (< 1.8× clinical gate)."
            ),
            DeviceHalRow(
                deviceName = "vivo V30 5G (V2318)",
                socAndApi = "SM7550 · API 36",
                actuatorSpec = "ERM Coin Motor · amp=false",
                statusLabel = "Guard Active",
                statusKind = HalRowStatus.GUARD,
                note = "Honestly reports amp=false, env=false, prims=[]. Flat ~0.18g on slots 2–7; Romberg Balance + IDRS + PDF run natively."
            ),
            DeviceHalRow(
                deviceName = "Nothing Phone (3a)",
                socAndApi = "Nothing OS · API 35",
                actuatorSpec = "amp=false · env=false",
                statusLabel = "Guard Active",
                statusKind = HalRowStatus.GUARD,
                note = "SVPT safely locked until a physical sweep passes ≥ 1.8×. Use Replay Mode for full DSP verification."
            )
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
            .verticalScroll(rememberScrollState())
    ) {
        SparshCurvedHeroHeader(bottomCornerRadius = 30.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HeroTopActionRow(
                    title = "Clinical Guide",
                    subtitle = "Protocol, Hardware & Privacy",
                    lang = lang,
                    onToggleLang = { container.settings.preferredLang = if (lang == "hi") "en" else "hi" },
                    onOpenHud = onOpenHud,
                    showOfflineBadge = true
                )

                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "How Sparsh Works",
                        style = MaterialTheme.typography.headlineMedium.copy(fontSize = 24.sp),
                        color = Color.White
                    )
                    Text(
                        text = "A deterministic, 100% offline diabetic foot risk screening workflow designed for honesty, repeatability, and transparent hardware limits.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFD9E8FF)
                    )
                    HeroKpiStrip(
                        cells = listOf(
                            HeroKpiCell("Duration", "90 sec", "30s Demo"),
                            HeroKpiCell("Cloud Data", "0 Bytes", "No INTERNET"),
                            HeroKpiCell("DSP Gate", "≥ 1.8×", "IMU-Verified")
                        ),
                        onHeroSurface = true
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Interactive Positioning Preview
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = c.surface,
                border = BorderStroke(1.dp, c.border),
                shadowElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .staggeredEntrance(0)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "INTERACTIVE POSTURE GUIDE",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.7.sp
                        ),
                        color = c.textTertiary
                    )
                    PillSegmentSelector(
                        options = listOf("Right Toe", "Left Toe", "Fingertip"),
                        selectedIndex = postureTab,
                        onSelect = { postureTab = it }
                    )
                    InteractivePostureDiagram(site = selectedSite, posture = selectedPosture)
                }
            }

            // 4-step protocol timeline
            ProtocolTimelineCard(
                steps = protocolSteps,
                modifier = Modifier.staggeredEntrance(1)
            )

            // Quick probe callout
            RoyalFeatureCalloutCard(
                kicker = "Hardware Verification",
                title = "Test Your Phone's Haptic HAL",
                subtitle = "Run the 5-path closed-loop IMU FFT probe (~14s) in Hardware Bench.",
                ctaLabel = "Probe →",
                icon = Icons.Default.Sensors,
                onClick = onOpenBenchProbe,
                modifier = Modifier.staggeredEntrance(2)
            )

            // Empirical Android Haptic HAL Matrix
            HalCompatibilityMatrixCard(
                rows = deviceRows,
                modifier = Modifier.staggeredEntrance(2)
            )

            // Zero-Cloud Privacy diagram
            ZeroCloudPrivacyDiagramCard(
                modifier = Modifier.staggeredEntrance(3)
            )

            // Interactive clinical metric glossary
            Column(
                modifier = Modifier.staggeredEntrance(3),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SectionKicker("Metric Glossary (Tap to Learn)")
                MetricGlossaryRowCard(
                    topic = MetricExplainerTopic.SENSITIVITY,
                    icon = Icons.Default.Sensors,
                    tint = c.accent,
                    softBg = c.accentSoft,
                    onClick = { explainerTopic = MetricExplainerTopic.SENSITIVITY }
                )
                MetricGlossaryRowCard(
                    topic = MetricExplainerTopic.BALANCE,
                    icon = Icons.Default.AccessibilityNew,
                    tint = c.indigo,
                    softBg = c.indigoSoft,
                    onClick = { explainerTopic = MetricExplainerTopic.BALANCE }
                )
                MetricGlossaryRowCard(
                    topic = MetricExplainerTopic.HONESTY,
                    icon = Icons.Default.CheckCircle,
                    tint = c.emerald,
                    softBg = c.emeraldSoft,
                    onClick = { explainerTopic = MetricExplainerTopic.HONESTY }
                )
                MetricGlossaryRowCard(
                    topic = MetricExplainerTopic.IDRS,
                    icon = Icons.Default.Assignment,
                    tint = c.amber,
                    softBg = c.amberSoft,
                    onClick = { explainerTopic = MetricExplainerTopic.IDRS }
                )
            }

            ClinicalDisclaimerStrip(modifier = Modifier.staggeredEntrance(4))
            Spacer(modifier = Modifier.height(106.dp))
        }
    }

    explainerTopic?.let { topic ->
        MetricExplainerSheet(topic = topic, onDismiss = { explainerTopic = null })
    }
}
