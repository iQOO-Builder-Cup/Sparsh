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
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.sparsh.app.ui.components.HeroKpiCell
import com.sparsh.app.ui.components.HeroKpiStrip
import com.sparsh.app.ui.components.HeroTopActionRow
import com.sparsh.app.ui.components.MetricExplainerSheet
import com.sparsh.app.ui.components.MetricExplainerTopic
import com.sparsh.app.ui.components.PatientCarouselRow
import com.sparsh.app.ui.components.PillSegmentSelector
import com.sparsh.app.ui.components.SparshCurvedHeroHeader
import com.sparsh.app.ui.components.VitalSparklineItem
import com.sparsh.app.ui.components.VitalsSparklineCard
import com.sparsh.app.ui.components.VisitTimelineFeed
import com.sparsh.app.ui.components.WhiskerConfidenceChart
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.dsp.model.IwgdfScreeningTier
import com.sparsh.vault.SampleHistorySeeder
import kotlinx.coroutines.flow.flowOf
import java.util.Locale
import androidx.compose.runtime.mutableStateOf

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
            .verticalScroll(rememberScrollState())
    ) {
        SparshCurvedHeroHeader(bottomCornerRadius = 30.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HeroTopActionRow(
                    title = "History & Trends",
                    subtitle = activeProfile?.displayName ?: "Local Room Vault",
                    lang = lang,
                    onToggleLang = { container.settings.preferredLang = if (lang == "hi") "en" else "hi" },
                    onOpenHud = onOpenHud,
                    showOfflineBadge = true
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

                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PillSegmentSelector(
                        options = RANGE_LABELS,
                        selectedIndex = rangeIdx,
                        onSelect = { rangeIdx = it },
                        onHeroSurface = true
                    )

                    WhiskerConfidenceChart(
                        points = filteredTrend,
                        darkRoyalBackground = true
                    )

                    HeroKpiStrip(
                        cells = listOf(
                            HeroKpiCell("Visits", "${filteredReports.size}", RANGE_LABELS[rangeIdx]),
                            HeroKpiCell(
                                "Avg V-eqv*",
                                if (filteredTrend.isEmpty()) "—" else String.format(Locale.US, "%.1f", avgVeqv),
                                if (filteredTrend.size >= 2) String.format(Locale.US, "%+.1f drift", driftDelta) else "baseline"
                            ),
                            HeroKpiCell(
                                "Reliable",
                                if (filteredReports.isEmpty()) "—" else "$reliablePct%",
                                "≥70% sham"
                            )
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
            if (filteredReports.isNotEmpty()) {
                val sensSeries = chronoReports.map { it.sensory.provisionalVeqv }
                val balSeries = chronoReports.mapNotNull { it.romberg?.balanceStabilityPct?.toFloat() }
                val honSeries = chronoReports.map { it.sensory.catchHonestyPct.toFloat() }
                val idrsSeries = chronoReports.map { it.idrsScore.toFloat() }

                val latest = filteredReports.first()
                Column(
                    modifier = Modifier.staggeredEntrance(0),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SectionKicker("Longitudinal Vitals Summary")
                    VitalsSparklineCard(
                        items = listOf(
                            VitalSparklineItem(
                                title = "Sensitivity (V-eqv*)",
                                subtitle = "Provisional index · lower is sharper",
                                valueText = String.format(Locale.US, "%.1f V*", latest.sensory.provisionalVeqv),
                                icon = Icons.Default.Sensors,
                                tint = c.accent,
                                softBg = c.accentSoft,
                                series = sensSeries,
                                onClick = { explainerTopic = MetricExplainerTopic.SENSITIVITY }
                            ),
                            VitalSparklineItem(
                                title = "Balance Stability",
                                subtitle = latest.romberg?.let { "EO/EC ${it.rombergRatio?.let { r -> String.format(Locale.US, "%.2fx", r) } ?: "EC-only"}" } ?: "No Romberg captured",
                                valueText = latest.romberg?.let { "${it.balanceStabilityPct}%" } ?: "—",
                                icon = Icons.Default.AccessibilityNew,
                                tint = c.indigo,
                                softBg = c.indigoSoft,
                                series = if (balSeries.size >= 2) balSeries else listOf(78f, latest.romberg?.balanceStabilityPct?.toFloat() ?: 78f),
                                onClick = { explainerTopic = MetricExplainerTopic.BALANCE }
                            ),
                            VitalSparklineItem(
                                title = "Catch Honesty",
                                subtitle = "0% sham catch trial reliability",
                                valueText = "${latest.sensory.catchHonestyPct}%",
                                icon = Icons.Default.CheckCircle,
                                tint = if (latest.sensory.catchHonestyPct >= 70) c.emerald else c.coral,
                                softBg = if (latest.sensory.catchHonestyPct >= 70) c.emeraldSoft else c.coralSoft,
                                series = honSeries,
                                onClick = { explainerTopic = MetricExplainerTopic.HONESTY }
                            ),
                            VitalSparklineItem(
                                title = "MDRF IDRS Score",
                                subtitle = "Diabetes risk prompt (not diagnosis)",
                                valueText = "${latest.idrsScore}/100",
                                icon = Icons.Default.Assignment,
                                tint = c.amber,
                                softBg = c.amberSoft,
                                series = idrsSeries,
                                onClick = { explainerTopic = MetricExplainerTopic.IDRS }
                            )
                        )
                    )
                }

                // Risk distribution mini pill strip
                val t0 = filteredReports.count { it.iwgdfTier == IwgdfScreeningTier.TIER_0_VERY_LOW }
                val t12 = filteredReports.count { it.iwgdfTier == IwgdfScreeningTier.TIER_1_LOW || it.iwgdfTier == IwgdfScreeningTier.TIER_2_MODERATE }
                val t3 = filteredReports.count { it.iwgdfTier == IwgdfScreeningTier.TIER_3_HIGH }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = c.surface,
                    border = BorderStroke(1.dp, c.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .staggeredEntrance(1)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TierCountChip("Tier 0", t0, c.emerald, c.emeraldSoft)
                        TierCountChip("Tier 1–2", t12, c.amber, c.amberSoft)
                        TierCountChip("Tier 3", t3, c.coral, c.coralSoft)
                    }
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
                        SectionKicker("Visit Timeline (${filteredReports.size})")
                        Text(
                            text = "Tap any visit to open PDF",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            color = c.textTertiary
                        )
                    }
                    VisitTimelineFeed(
                        reports = filteredReports,
                        onOpenReport = onOpenReport
                    )
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = c.surface,
                    border = BorderStroke(1.dp, c.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(c.accentSoft)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Timeline,
                                contentDescription = null,
                                tint = c.accent,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Text(
                            text = "No Screenings in ${RANGE_LABELS[rangeIdx]}",
                            style = MaterialTheme.typography.titleMedium,
                            color = c.textPrimary
                        )
                        Text(
                            text = "Complete a 90s screening or enable Sample 6-Month History (Ramesh) in Settings to explore longitudinal 95% CI whisker trends.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.textSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        ClinicalActionButton(
                            text = "Start Screening",
                            onClick = onStartScreening
                        )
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
private fun TierCountChip(
    label: String,
    count: Int,
    fg: Color,
    bg: Color
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(fg)
            )
            Text(
                text = "$label · $count",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = fg
            )
        }
    }
}
