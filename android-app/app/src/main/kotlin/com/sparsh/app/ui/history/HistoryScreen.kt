package com.sparsh.app.ui.history

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sparsh.app.AppContainer
import com.sparsh.app.ui.common.ClinicalActionButton
import com.sparsh.app.ui.common.SectionKicker
import com.sparsh.app.ui.common.staggeredEntrance
import com.sparsh.app.ui.components.EditorialScreenTitle
import com.sparsh.app.ui.components.EditorialTopBar
import com.sparsh.app.ui.components.HairlineSheet
import com.sparsh.app.ui.components.HeroKpiCell
import com.sparsh.app.ui.components.HeroKpiStrip
import com.sparsh.app.ui.components.MetricExplainerSheet
import com.sparsh.app.ui.components.MetricExplainerTopic
import com.sparsh.app.ui.components.PatientCarouselRow
import com.sparsh.app.ui.components.PillSegmentSelector
import com.sparsh.app.ui.components.VitalSparklineItem
import com.sparsh.app.ui.components.VitalsSparklineCard
import com.sparsh.app.ui.components.VisitTimelineFeed
import com.sparsh.app.ui.components.WhiskerConfidenceChart
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.dsp.model.IwgdfScreeningTier
import com.sparsh.vault.SampleHistorySeeder
import kotlinx.coroutines.flow.flowOf
import java.util.Locale

private val RANGE_LABELS = listOf("1M", "3M", "6M", "ALL")
private val RANGE_DAYS = listOf(30L, 90L, 180L, 3650L)

@Composable
fun HistoryScreen(
    container: AppContainer,
    onOpenHud: () -> Unit,
    onOpenReport: (String) -> Unit,
    onStartScreening: () -> Unit
) {
    val c = LocalSparshColors.current
    val profiles by container.reports.observeProfiles().collectAsState(initial = emptyList())
    val activeProfileId by container.settings.activeProfileIdFlow.collectAsState()
    val sampleHistory by container.settings.sampleHistoryFlow.collectAsState()
    val lang by container.settings.preferredLangFlow.collectAsState()

    var rangeIdx by remember { mutableIntStateOf(2) }
    var explainerTopic by remember { mutableStateOf<MetricExplainerTopic?>(null) }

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

    val reportsFlow = remember(activeProfile?.profileId) {
        val pid = activeProfile?.profileId
        if (pid != null) container.reports.observeReports(pid) else flowOf(emptyList())
    }
    val trendFlow = remember(activeProfile?.profileId) {
        val pid = activeProfile?.profileId
        if (pid != null) container.reports.observeTrend(pid) else flowOf(emptyList())
    }

    val allReports by reportsFlow.collectAsState(initial = emptyList())
    val allTrend by trendFlow.collectAsState(initial = emptyList())

    val cutoffMs = remember(rangeIdx) {
        System.currentTimeMillis() - RANGE_DAYS[rangeIdx] * 86_400_000L
    }
    val filteredReports = remember(allReports, cutoffMs) {
        allReports.filter { it.timestampMs >= cutoffMs }.sortedByDescending { it.timestampMs }
    }
    val filteredTrend = remember(allTrend, cutoffMs) {
        allTrend.filter { it.timestampMs >= cutoffMs }.sortedBy { it.timestampMs }
    }

    val chronoReports = remember(filteredReports) { filteredReports.reversed() }
    val avgVeqv = remember(filteredTrend) {
        if (filteredTrend.isEmpty()) 0f else filteredTrend.map { it.provisionalVeqv }.average().toFloat()
    }
    val driftDelta = remember(filteredTrend) {
        if (filteredTrend.size >= 2) filteredTrend.last().provisionalVeqv - filteredTrend.first().provisionalVeqv else 0f
    }
    val reliablePct = remember(filteredReports) {
        if (filteredReports.isEmpty()) 0 else {
            val good = filteredReports.count { it.sensory.catchHonestyPct >= 70 }
            (good * 100) / filteredReports.size
        }
    }

    val scrollState = rememberScrollState()
    val scrolledFrac = (scrollState.value / 72f).coerceIn(0f, 1f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
    ) {
        EditorialTopBar(
            title = "Trends",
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
            Column(
                modifier = Modifier.padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                EditorialScreenTitle(
                    kicker = activeProfile?.displayName ?: "Local Room Vault",
                    title = "Longitudinal Trends",
                    subtitle = "Track vibrotactile thresholds and reliability over time."
                )

                if (profiles.size > 1) {
                    PatientCarouselRow(
                        profiles = profiles,
                        activeProfileId = activeProfile?.profileId,
                        onSelectProfile = { prof ->
                            container.settings.activeProfileId = prof.profileId
                            container.updateSession { it.copy(profileId = prof.profileId) }
                        },
                        onAddProfile = onStartScreening
                    )
                }

                PillSegmentSelector(
                    options = RANGE_LABELS,
                    selectedIndex = rangeIdx,
                    onSelect = { rangeIdx = it },
                    onHeroSurface = false
                )
            }

            // Crisp Withings/Apple Health style white chart with axis labels & shaded safe band
            WhiskerConfidenceChart(
                points = filteredTrend,
                darkRoyalBackground = false,
                modifier = Modifier.staggeredEntrance(0)
            )

            HeroKpiStrip(
                cells = listOf(
                    HeroKpiCell("Visits", "${filteredReports.size}", RANGE_LABELS[rangeIdx]),
                    HeroKpiCell(
                        "Average",
                        if (filteredTrend.isEmpty()) "—" else String.format(Locale.US, "%.1f V*", avgVeqv),
                        if (filteredTrend.size >= 2) String.format(Locale.US, "%+.1f drift", driftDelta) else "baseline"
                    ),
                    HeroKpiCell(
                        "Reliable",
                        if (filteredReports.isEmpty()) "—" else "$reliablePct%",
                        "≥70% sham"
                    )
                ),
                onHeroSurface = false,
                modifier = Modifier.staggeredEntrance(1)
            )

            if (filteredReports.isNotEmpty()) {
                val latest = filteredReports.first()
                Column(
                    modifier = Modifier.staggeredEntrance(1),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SectionKicker("Metric Breakdown")
                    VitalsSparklineCard(
                        items = listOf(
                            VitalSparklineItem(
                                title = "Foot Sensitivity",
                                subtitle = "Provisional index · lower is sharper",
                                valueText = String.format(Locale.US, "%.1f V*", latest.sensory.provisionalVeqv),
                                icon = Icons.Outlined.Sensors,
                                tint = c.accent,
                                softBg = c.accentSoft,
                                series = chronoReports.map { it.sensory.provisionalVeqv },
                                onClick = { explainerTopic = MetricExplainerTopic.SENSITIVITY }
                            ),
                            VitalSparklineItem(
                                title = "Balance Stability",
                                subtitle = latest.romberg?.let { "EO/EC ${it.rombergRatio?.let { r -> String.format(Locale.US, "%.2fx", r) } ?: "EC-only"}" } ?: "No Romberg captured",
                                valueText = latest.romberg?.let { "${it.balanceStabilityPct}%" } ?: "—",
                                icon = Icons.Outlined.AccessibilityNew,
                                tint = c.indigo,
                                softBg = c.indigoSoft,
                                series = chronoReports.mapNotNull { it.romberg?.balanceStabilityPct?.toFloat() },
                                onClick = { explainerTopic = MetricExplainerTopic.BALANCE }
                            ),
                            VitalSparklineItem(
                                title = "Catch Honesty",
                                subtitle = "0% sham catch trial reliability",
                                valueText = "${latest.sensory.catchHonestyPct}%",
                                icon = Icons.Outlined.CheckCircle,
                                tint = if (latest.sensory.catchHonestyPct >= 70) c.emerald else c.coral,
                                softBg = if (latest.sensory.catchHonestyPct >= 70) c.emeraldSoft else c.coralSoft,
                                series = chronoReports.map { it.sensory.catchHonestyPct.toFloat() },
                                onClick = { explainerTopic = MetricExplainerTopic.HONESTY }
                            ),
                            VitalSparklineItem(
                                title = "MDRF IDRS Score",
                                subtitle = "Prompts HbA1c if ≥ 60",
                                valueText = "${latest.idrsScore}/100",
                                icon = Icons.AutoMirrored.Outlined.Assignment,
                                tint = c.amber,
                                softBg = c.amberSoft,
                                series = chronoReports.map { it.idrsScore.toFloat() },
                                onClick = { explainerTopic = MetricExplainerTopic.IDRS }
                            )
                        )
                    )
                }

                // Minimal tier count row
                val t0 = filteredReports.count { it.iwgdfTier == IwgdfScreeningTier.TIER_0_VERY_LOW }
                val t12 = filteredReports.count { it.iwgdfTier == IwgdfScreeningTier.TIER_1_LOW || it.iwgdfTier == IwgdfScreeningTier.TIER_2_MODERATE }
                val t3 = filteredReports.count { it.iwgdfTier == IwgdfScreeningTier.TIER_3_HIGH }
                Row(
                    modifier = Modifier.fillMaxWidth().staggeredEntrance(2),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TierDotLabel("Tier 0", t0, c.emerald, Modifier.weight(1f))
                    TierDotLabel("Tier 1–2", t12, c.amber, Modifier.weight(1f))
                    TierDotLabel("Tier 3", t3, c.coral, Modifier.weight(1f))
                }

                Column(
                    modifier = Modifier.staggeredEntrance(2),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SectionKicker("Visit Log (${filteredReports.size})")
                        Text(
                            text = "Tap to open report",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = c.textTertiary
                        )
                    }
                    VisitTimelineFeed(
                        reports = filteredReports,
                        onOpenReport = onOpenReport
                    )
                }
            } else {
                HairlineSheet(contentPaddingDp = 24.dp) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(c.surfaceAlt)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ShowChart,
                                contentDescription = null,
                                tint = c.textPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Text(
                            text = "No Screenings in ${RANGE_LABELS[rangeIdx]}",
                            style = MaterialTheme.typography.titleMedium,
                            color = c.textPrimary
                        )
                        Text(
                            text = "Complete a screening or enable Sample 6-Month History (Ramesh) in Settings to explore trends.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.textSecondary,
                            textAlign = TextAlign.Center
                        )
                        ClinicalActionButton(text = "Start Screening", onClick = onStartScreening)
                    }
                }
            }

            Spacer(modifier = Modifier.height(106.dp))
        }
    }

    explainerTopic?.let { topic ->
        MetricExplainerSheet(topic = topic, onDismiss = { explainerTopic = null })
    }
}

@Composable
private fun TierDotLabel(
    label: String,
    count: Int,
    dotColor: Color,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = c.surface,
        border = BorderStroke(0.8.dp, c.border),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(6.5.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.size(6.dp))
            Text(
                text = "$label · $count",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = c.textPrimary
            )
        }
    }
}
