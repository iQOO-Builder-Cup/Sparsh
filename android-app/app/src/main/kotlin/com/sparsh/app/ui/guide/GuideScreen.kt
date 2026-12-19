package com.sparsh.app.ui.guide

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.sparsh.app.AppContainer
import com.sparsh.app.R
import com.sparsh.app.ui.common.ClinicalDisclaimerStrip
import com.sparsh.app.ui.common.MotionTokens
import com.sparsh.app.ui.common.SectionKicker
import com.sparsh.app.ui.common.staggeredEntrance
import com.sparsh.app.ui.components.DeviceHalRow
import com.sparsh.app.ui.components.EditorialScreenTitle
import com.sparsh.app.ui.components.EditorialTopBar
import com.sparsh.app.ui.components.HairlineSheet
import com.sparsh.app.ui.components.HalCompatibilityMatrixCard
import com.sparsh.app.ui.components.HalRowStatus
import com.sparsh.app.ui.components.HeroKpiCell
import com.sparsh.app.ui.components.HeroKpiStrip
import com.sparsh.app.ui.components.InteractivePostureDiagram
import com.sparsh.app.ui.components.MetricExplainerSheet
import com.sparsh.app.ui.components.MetricExplainerTopic
import com.sparsh.app.ui.components.MetricGlossaryRowCard
import com.sparsh.app.ui.components.PillSegmentSelector
import com.sparsh.app.ui.components.ProtocolStepData
import com.sparsh.app.ui.components.ProtocolTimelineCard
import com.sparsh.app.ui.components.PulsingRenderFrame
import com.sparsh.app.ui.components.RoyalFeatureCalloutCard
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

    val selectedPosture = if (postureTab == 2) ExamPosture.CORNER_TOUCH_DEMO else ExamPosture.FLOOR_REST_HOME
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
                detail = "Computes MDRF Indian Diabetes Risk Score and screens 4 IWGDF foot-history items plus 4 DNS symptom overrides.",
                icon = Icons.AutoMirrored.Outlined.Assignment,
                tint = c.accent,
                softBg = c.accentSoft
            ),
            ProtocolStepData(
                stepNumber = "2",
                title = "Closed-Loop LRA–IMU Sweep",
                durationBadge = "2s",
                detail = "Measures delivered G-force per amplitude step, maps OEM deadzones, and checks monotonic dynamic range (≥ 1.8×).",
                icon = Icons.Outlined.Tune,
                tint = c.indigo,
                softBg = c.indigoSoft
            ),
            ProtocolStepData(
                stepNumber = "3",
                title = "QUEST+ Toe Exam & Sham Catch",
                durationBadge = "45s",
                detail = "60×5 Bayesian posterior adapts pulse intensity. Live coupling guard pauses if pressed too hard; 0% shams catch guessing.",
                icon = Icons.Outlined.Vibration,
                tint = c.emerald,
                softBg = c.emeraldSoft
            ),
            ProtocolStepData(
                stepNumber = "4",
                title = "EO/EC Romberg + A4 Doctor PDF",
                durationBadge = "30s",
                detail = "Chest-held 400 Hz IMU tracks 0.1–5 Hz sway ellipse and Eyes-Closed ratio, then exports a SHA-256 stamped bilingual PDF.",
                icon = Icons.Outlined.PictureAsPdf,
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
                statusLabel = "Pending",
                statusKind = HalRowStatus.PENDING,
                note = "Flagship 576 mm³ dual-axis motor with expected API 36 BasicEnvelope / FOAM support — probe live on finale hardware."
            ),
            DeviceHalRow(
                deviceName = "OnePlus Nord CE 3 (CPH2569)",
                socAndApi = "SM7325 · API 35",
                actuatorSpec = "X-Axis LRA · amp=true",
                statusLabel = "Compressed",
                statusKind = HalRowStatus.WARN,
                note = "HAL reports amp=true, env=false, ogg=false. Continuous createOneShot pulses measured flat (~0.10g, 0.99–1.04×)."
            ),
            DeviceHalRow(
                deviceName = "realme 13 Pro (RMX3990)",
                socAndApi = "SM7435 · API 36",
                actuatorSpec = "X-Axis LRA · amp=false",
                statusLabel = "Guard Active",
                statusKind = HalRowStatus.GUARD,
                note = "HAL reports amp=false, env=false, ogg=true (silent Ch0 ≤ 0.0009g). Bypass sweeps stayed 0.78–1.44× (< 1.8× gate)."
            ),
            DeviceHalRow(
                deviceName = "vivo V30 5G (V2318)",
                socAndApi = "SM7550 · API 36",
                actuatorSpec = "ERM Coin Motor · amp=false",
                statusLabel = "Guard Active",
                statusKind = HalRowStatus.GUARD,
                note = "Honestly reports amp=false, env=false, prims=[]. Flat ~0.18g on slots 2–7; Romberg + IDRS + PDF run natively."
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

    val scrollState = rememberScrollState()
    val scrolledFrac = (scrollState.value / 72f).coerceIn(0f, 1f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
    ) {
        EditorialTopBar(
            title = "Guide",
            subtitle = null,
            lang = lang,
            onToggleLang = { container.settings.preferredLang = if (lang == "hi") "en" else "hi" },
            onOpenHud = onOpenHud,
            showBrandLogo = false,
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
            EditorialScreenTitle(
                kicker = "Clinical reference",
                title = "How Sparsh Works",
                subtitle = "A deterministic, 100% offline diabetic foot screening workflow built for repeatability and transparent hardware limits.",
                modifier = Modifier.padding(top = 4.dp)
            )

            HeroKpiStrip(
                cells = listOf(
                    HeroKpiCell("Duration", "90 sec", "30s demo"),
                    HeroKpiCell("Cloud Data", "0 Bytes", "No INTERNET"),
                    HeroKpiCell("DSP Gate", "≥ 1.8×", "IMU-verified")
                ),
                onHeroSurface = false,
                modifier = Modifier.staggeredEntrance(0)
            )

            HairlineSheet(modifier = Modifier.staggeredEntrance(1)) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionKicker("Interactive Posture Guide")
                    PillSegmentSelector(
                        options = listOf("Right Toe", "Left Toe", "Fingertip"),
                        selectedIndex = postureTab,
                        onSelect = { postureTab = it }
                    )
                    AnimatedContent(
                        targetState = selectedSite to selectedPosture,
                        transitionSpec = {
                            fadeIn(tween(MotionTokens.ENTER_MS, easing = MotionTokens.EaseOut)) togetherWith
                                fadeOut(tween(MotionTokens.EXIT_MS, easing = MotionTokens.EaseOut))
                        },
                        label = "guide_posture_anim"
                    ) { (site, posture) ->
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            PulsingRenderFrame(
                                drawableRes = if (site == ExamSite.FINGERTIP_DEMO) {
                                    R.drawable.sparsh_hero_sculpture
                                } else {
                                    R.drawable.sparsh_hallux_glass
                                },
                                contentDescription = if (site == ExamSite.FINGERTIP_DEMO) {
                                    "Corner-touch fingertip haptic contact"
                                } else {
                                    "Frosted-glass foot big toe corner touch"
                                },
                                aspectRatio = 16f / 10f,
                                cornerRadius = 16.dp,
                                pulseOrigin = if (site == ExamSite.FINGERTIP_DEMO) {
                                    Offset(0.68f, 0.50f)
                                } else {
                                    Offset(0.56f, 0.72f)
                                },
                                pulseColor = Color(0xFF10B981),
                                overlayBadge = if (site == ExamSite.FINGERTIP_DEMO) {
                                    "Corner-Touch Demo"
                                } else {
                                    "Light Hallux Contact"
                                },
                                parallaxPx = scrollState.value * 0.06f
                            )
                            InteractivePostureDiagram(site = site, posture = posture)
                        }
                    }
                }
            }

            HairlineSheet(modifier = Modifier.staggeredEntrance(1)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionKicker("Postural Sway Biomechanics")
                    PulsingRenderFrame(
                        drawableRes = R.drawable.sparsh_romberg_balance,
                        contentDescription = "Phone inside three gyroscope balance rings",
                        aspectRatio = 16f / 10f,
                        cornerRadius = 16.dp,
                        pulseOrigin = Offset(0.50f, 0.48f),
                        pulseColor = Color(0xFF3B82F6),
                        overlayBadge = "400 Hz Gyroscope · 0.1–5 Hz Band",
                        captionTitle = "EO / EC Romberg Ratio",
                        captionSub = "Hold phone vertically flat on the sternum; measures 95% sway ellipse shift."
                    )
                }
            }

            ProtocolTimelineCard(
                steps = protocolSteps,
                modifier = Modifier.staggeredEntrance(1)
            )

            RoyalFeatureCalloutCard(
                kicker = "Hardware Verification",
                title = "Test Your Phone's Haptic HAL",
                subtitle = "Run the 5-path closed-loop IMU FFT probe (~14s) in Bench.",
                ctaLabel = "Probe →",
                icon = Icons.Outlined.Sensors,
                onClick = onOpenBenchProbe,
                modifier = Modifier.staggeredEntrance(2)
            )

            HalCompatibilityMatrixCard(
                rows = deviceRows,
                modifier = Modifier.staggeredEntrance(2)
            )

            ZeroCloudPrivacyDiagramCard(
                modifier = Modifier.staggeredEntrance(3)
            )

            Column(
                modifier = Modifier.staggeredEntrance(3),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SectionKicker("Metric Glossary")
                MetricGlossaryRowCard(
                    topic = MetricExplainerTopic.SENSITIVITY,
                    icon = Icons.Outlined.Sensors,
                    tint = c.accent,
                    softBg = c.accentSoft,
                    onClick = { explainerTopic = MetricExplainerTopic.SENSITIVITY }
                )
                MetricGlossaryRowCard(
                    topic = MetricExplainerTopic.BALANCE,
                    icon = Icons.Outlined.AccessibilityNew,
                    tint = c.indigo,
                    softBg = c.indigoSoft,
                    onClick = { explainerTopic = MetricExplainerTopic.BALANCE }
                )
                MetricGlossaryRowCard(
                    topic = MetricExplainerTopic.HONESTY,
                    icon = Icons.Outlined.CheckCircle,
                    tint = c.emerald,
                    softBg = c.emeraldSoft,
                    onClick = { explainerTopic = MetricExplainerTopic.HONESTY }
                )
                MetricGlossaryRowCard(
                    topic = MetricExplainerTopic.IDRS,
                    icon = Icons.AutoMirrored.Outlined.Assignment,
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
