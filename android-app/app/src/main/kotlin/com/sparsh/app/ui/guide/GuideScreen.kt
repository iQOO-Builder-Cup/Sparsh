package com.sparsh.app.ui.guide

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sparsh.app.AppContainer
import com.sparsh.app.R
import com.sparsh.app.ui.common.ClinicalDisclaimerStrip
import com.sparsh.app.ui.common.MotionTokens
import com.sparsh.app.ui.common.SectionKicker
import com.sparsh.app.ui.common.staggeredEntrance
import com.sparsh.app.ui.components.EditorialScreenTitle
import com.sparsh.app.ui.components.EditorialTopBar
import com.sparsh.app.ui.components.HairlineSheet
import com.sparsh.app.ui.components.HeroKpiCell
import com.sparsh.app.ui.components.HeroKpiStrip
import com.sparsh.app.ui.components.MetricExplainerSheet
import com.sparsh.app.ui.components.MetricExplainerTopic
import com.sparsh.app.ui.components.MetricGlossaryRowCard
import com.sparsh.app.ui.components.PillSegmentSelector
import com.sparsh.app.ui.components.ProtocolStepData
import com.sparsh.app.ui.components.ProtocolTimelineCard
import com.sparsh.app.ui.components.PulsingRenderFrame
import com.sparsh.app.ui.components.RoyalFeatureCalloutCard
import com.sparsh.app.ui.components.SparshStatusPill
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
    var featureTab by remember { mutableIntStateOf(0) }
    var explainerTopic by remember { mutableStateOf<MetricExplainerTopic?>(null) }

    val platformFeatures = remember(c) {
        listOf(
            SparshFeatureItem(
                title = "Closed-Loop LRA–IMU Calibration",
                detail = "2s sweep measures delivered g RMS, resonant f0 via FFT, and OEM motor deadzones.",
                status = "LIVE",
                isRoadmap = false,
                icon = Icons.Outlined.Tune,
                tint = c.emerald,
                softBg = c.emeraldSoft
            ),
            SparshFeatureItem(
                title = "Physics-Coupled Bayesian QUEST+",
                detail = "60×5 Weibull posterior updated with actual IMU-measured acceleration and 95% CI.",
                status = "LIVE",
                isRoadmap = false,
                icon = Icons.Outlined.Vibration,
                tint = c.emerald,
                softBg = c.emeraldSoft
            ),
            SparshFeatureItem(
                title = "ContactGuard & 0% Sham Catch",
                detail = "Rejects over-damping and motion artifacts; silent sham trials catch guessing.",
                status = "LIVE",
                isRoadmap = false,
                icon = Icons.Outlined.Shield,
                tint = c.emerald,
                softBg = c.emeraldSoft
            ),
            SparshFeatureItem(
                title = "3D Tangent-Basis Romberg Balance",
                detail = "400–500 Hz gyro + accel Madgwick AHRS, EO/EC ratio, and 95% sway ellipse.",
                status = "LIVE",
                isRoadmap = false,
                icon = Icons.Outlined.AccessibilityNew,
                tint = c.emerald,
                softBg = c.emeraldSoft
            ),
            SparshFeatureItem(
                title = "Plantar Vision & GLES 3.2 Perfusion",
                detail = "Camera2 Flash-On/Off pair, upright ROI, and relative Δ heatmap (not °C or SpO2).",
                status = "LIVE",
                isRoadmap = false,
                icon = Icons.Outlined.PhotoCamera,
                tint = c.accent,
                softBg = c.accentSoft
            ),
            SparshFeatureItem(
                title = "Gemma 3n E2B INT4 Offline Co-Pilot",
                detail = "Google LiteRT-LM bilingual EN/HI plain-language care plan, PTT audio, and offline TTS.",
                status = "LIVE",
                isRoadmap = false,
                icon = Icons.Outlined.AutoAwesome,
                tint = c.indigo,
                softBg = c.indigoSoft
            ),
            SparshFeatureItem(
                title = "MDRF IDRS & IWGDF Safety Firewall",
                detail = "Deterministic screening tiers with DNS symptom override and OVER_CEILING flag.",
                status = "LIVE",
                isRoadmap = false,
                icon = Icons.AutoMirrored.Outlined.Assignment,
                tint = c.emerald,
                softBg = c.emeraldSoft
            ),
            SparshFeatureItem(
                title = "A4 Doctor PDF & Offline FHIR R4 QR",
                detail = "1-tap vector PDF, SHA-256 payload digest, and 6-month longitudinal trend chart.",
                status = "LIVE",
                isRoadmap = false,
                icon = Icons.Outlined.PictureAsPdf,
                tint = c.emerald,
                softBg = c.emeraldSoft
            ),
            SparshFeatureItem(
                title = "0-Byte Local Vault & Telemetry HUD",
                detail = "INTERNET stripped from APK, Room SQLite vault, and live HackMatrix silicon HUD.",
                status = "LIVE",
                isRoadmap = false,
                icon = Icons.Outlined.QrCode2,
                tint = c.emerald,
                softBg = c.emeraldSoft
            ),
            SparshFeatureItem(
                title = "Google LiteRT Neural IMU Denoiser",
                detail = "On-device INT8 1D-CNN/TCN trained to suppress gyro drift, bias & tremor before fusion.",
                status = "ROADMAP",
                isRoadmap = true,
                icon = Icons.Outlined.Memory,
                tint = c.amber,
                softBg = c.amberSoft
            ),
            SparshFeatureItem(
                title = "LiteRT YOLOv11n-seg Wound Weights",
                detail = "FUSeg+AZH INT8 segmentation model plugging into the existing NPU→GPU→CPU cascade.",
                status = "ROADMAP",
                isRoadmap = true,
                icon = Icons.Outlined.Sensors,
                tint = c.amber,
                softBg = c.amberSoft
            ),
            SparshFeatureItem(
                title = "iQOO 16 Envelope Haptics & OPD Study",
                detail = "Dual-axis 091640 X+Z LRA + Android 16 FOAM 100–120 Hz waveforms + clinical trial.",
                status = "ROADMAP",
                isRoadmap = true,
                icon = Icons.Outlined.Speed,
                tint = c.amber,
                softBg = c.amberSoft
            )
        )
    }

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
                subtitle = "A deterministic, 100% offline diabetic foot screening workflow designed for repeatable testing and clear longitudinal trends.",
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
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = when (site) {
                                        ExamSite.HALLUX_LEFT -> "Left big toe · Light corner touch"
                                        ExamSite.FINGERTIP_DEMO -> "Fingertip · 30s stage demo"
                                        ExamSite.HALLUX_RIGHT -> "Right big toe · Light corner touch"
                                    },
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = c.textPrimary
                                )
                                Text(
                                    text = if (posture == ExamPosture.CORNER_TOUCH_DEMO) {
                                        "Touch one bottom corner lightly against the fingertip without squeezing. Keeps motor free to vibrate."
                                    } else {
                                        "Keep the foot flat on the floor and gently rest one bottom corner against the big toe pad without pressing down."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = c.textSecondary
                                )
                            }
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

            // Platform Features & On-Device Google AI Stack Showcase
            HairlineSheet(modifier = Modifier.staggeredEntrance(2)) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionKicker("On-Device AI & Optical Stack")
                    PulsingRenderFrame(
                        drawableRes = R.drawable.sparsh_plantar_perfusion,
                        contentDescription = "Plantar optical perfusion scan concept",
                        aspectRatio = 16f / 9f,
                        cornerRadius = 14.dp,
                        pulseOrigin = Offset(0.58f, 0.56f),
                        pulseColor = Color(0xFF06B6D4),
                        overlayBadge = "Camera2 + GLES 3.2 Shader",
                        captionTitle = "Relative Optical Perfusion Index",
                        captionSub = "Flash-On minus Flash-Off baseline Δ map (not °C or oxygenation)."
                    )
                    PulsingRenderFrame(
                        drawableRes = R.drawable.sparsh_imu_lra_neural,
                        contentDescription = "Dual-axis LRA and MEMS IMU sensor fusion pipeline",
                        aspectRatio = 16f / 9f,
                        cornerRadius = 14.dp,
                        pulseOrigin = Offset(0.49f, 0.50f),
                        pulseColor = Color(0xFF10B981),
                        overlayBadge = "400–500 Hz IMU · LiteRT Roadmap",
                        captionTitle = "Closed-Loop Physics → Neural Denoising",
                        captionSub = "Madgwick AHRS + QUEST+ live now; INT8 LiteRT gyro/accel denoiser next."
                    )
                    PulsingRenderFrame(
                        drawableRes = R.drawable.sparsh_gemma_silicon,
                        contentDescription = "Offline on-device Gemma 3n silicon privacy vault",
                        aspectRatio = 16f / 9f,
                        cornerRadius = 14.dp,
                        pulseOrigin = Offset(0.57f, 0.54f),
                        pulseColor = Color(0xFF6366F1),
                        overlayBadge = "Google LiteRT-LM · 0 Bytes Out",
                        captionTitle = "Gemma 3n E2B INT4 Co-Pilot",
                        captionSub = "Optional sideload explains verified metrics in plain English & Hindi."
                    )
                }
            }

            HairlineSheet(modifier = Modifier.staggeredEntrance(2)) {
                val filteredFeatures = when (featureTab) {
                    1 -> platformFeatures.filter { !it.isRoadmap }
                    2 -> platformFeatures.filter { it.isRoadmap }
                    else -> platformFeatures
                }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SectionKicker("Application Features")
                        SparshStatusPill(
                            label = "9 Live · 3 AI Roadmap",
                            fgColor = c.accent,
                            bgColor = c.accentSoft,
                            showDot = true
                        )
                    }
                    PillSegmentSelector(
                        options = listOf("All (12)", "Live (9)", "Roadmap (3)"),
                        selectedIndex = featureTab,
                        onSelect = { featureTab = it }
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                        filteredFeatures.forEachIndexed { idx, item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(item.softBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = null,
                                        tint = item.tint,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = c.textPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        SparshStatusPill(
                                            label = item.status,
                                            fgColor = if (item.isRoadmap) c.amber else c.emerald,
                                            bgColor = if (item.isRoadmap) c.amberSoft else c.emeraldSoft
                                        )
                                    }
                                    Text(
                                        text = item.detail,
                                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                                        color = c.textSecondary
                                    )
                                }
                            }
                            if (idx < filteredFeatures.lastIndex) {
                                HorizontalDivider(color = c.border)
                            }
                        }
                    }
                }
            }

            RoyalFeatureCalloutCard(
                kicker = "Silicon Telemetry",
                title = "Explore Live Sensor Bench",
                subtitle = "Inspect 400 Hz IMU streams, frame timings, and 0-byte network proof.",
                ctaLabel = "Open →",
                icon = Icons.Outlined.Sensors,
                onClick = onOpenBenchProbe,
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

private data class SparshFeatureItem(
    val title: String,
    val detail: String,
    val status: String,
    val isRoadmap: Boolean,
    val icon: ImageVector,
    val tint: Color,
    val softBg: Color
)
