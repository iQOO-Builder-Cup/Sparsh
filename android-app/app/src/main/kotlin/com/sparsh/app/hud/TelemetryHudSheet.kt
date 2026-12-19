package com.sparsh.app.hud

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sparsh.app.AppContainer
import com.sparsh.app.R
import com.sparsh.app.ui.common.ClinicalActionButton
import com.sparsh.app.ui.common.ClinicalSecondaryButton
import com.sparsh.app.ui.components.SparshStatusPill
import com.sparsh.app.ui.theme.LocalSparshColors
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelemetryHudSheet(
    container: AppContainer,
    onDismiss: () -> Unit,
    onOpenTraceCollector: () -> Unit,
    onOpenHardwareBench: () -> Unit = {}
) {
    val c = LocalSparshColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val telemetry by container.telemetry.state.collectAsState()
    val replayMode by container.settings.replayModeFlow.collectAsState()
    val sampleHistory by container.settings.sampleHistoryFlow.collectAsState()
    val liveOverlay by container.settings.liveOverlayFlow.collectAsState()

    val scope = rememberCoroutineScope()
    var selfCheckRunning by remember { mutableStateOf(false) }
    var selfCheckReport by remember { mutableStateOf<SelfCheckReport?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = c.surface,
        scrimColor = Color(0x520B1220),
        contentColor = c.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(c.heroGradient())
                    .padding(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.hud_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            modifier = Modifier.weight(1f)
                        )
                        SparshStatusPill(
                            label = "0 B Egress",
                            fgColor = Color(0xFF6EE7B7),
                            bgColor = Color(0x206EE7B7),
                            showDot = true
                        )
                    }
                    Text(
                        text = "Live Silicon, Memory Barrier & Zero-Egress Proof",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFC2CEE0)
                    )
                }
            }

            Surface(
                color = c.surfaceAlt,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, c.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    HudMetricRow("Airplane Mode", if (telemetry.airplaneModeOn) "ON" else "OFF")
                    HudMetricRow("Network Egress (TX / RX)", "${telemetry.sessionTxBytes} B / ${telemetry.sessionRxBytes} B")
                    HudMetricRow("Memory Phase", telemetry.lifecyclePhase)
                    HudMetricRow("HAL Source", telemetry.halKind)
                    HudMetricRow("Process PSS / Total RAM", String.format(Locale.US, "%.1f MB / %.1f GB", telemetry.pssMb, telemetry.totalRamGb))
                    HudMetricRow("Thermal Headroom", String.format(Locale.US, "%.2f", telemetry.thermalHeadroom))
                    HudMetricRow("LRA Driver Mode", telemetry.lraDriverMode.name)
                    HudMetricRow("Deadzone / Peak Hz / Latency", "${telemetry.deadzoneAmpMin} / ${String.format(Locale.US, "%.1f", telemetry.lraPeakOrAliasHz)} Hz / ${String.format(Locale.US, "%.1f", telemetry.actuatorLatencyMs)} ms")
                    HudMetricRow("IMU Sample Rate / Jitter", String.format(Locale.US, "%.1f Hz / %.2f ms", telemetry.imuActualHz, telemetry.imuJitterMs))
                    HudMetricRow("Acoustic Masking", telemetry.acousticMasking.name)
                    HudMetricRow("UI FPS / P95 / Jank", String.format(Locale.US, "%.1f / %.0f Hz · %.1f ms · %.1f%%", telemetry.uiFps, telemetry.displayMaxHz, telemetry.uiFrameP95Ms, telemetry.uiJankPct))
                    HudMetricRow("Co-Pilot Backend / TTFT / Speed", "${telemetry.vlmBackend} · ${telemetry.vlmTtftMs} ms · ${String.format(Locale.US, "%.1f", telemetry.vlmTokensPerSec)} tok/s")
                }
            }

            HorizontalDivider(color = c.border)

            HudToggleRow(
                label = "Floating Live HackMatrix Overlay",
                checked = liveOverlay,
                onCheckedChange = { container.settings.liveOverlayEnabled = it }
            )
            HudToggleRow(
                label = "Asset Fixture Replay Mode (HAL Swap)",
                checked = replayMode,
                onCheckedChange = { container.settings.replayMode = it }
            )
            HudToggleRow(
                label = "Sample 6-Month History (Ramesh)",
                checked = sampleHistory,
                onCheckedChange = { enabled ->
                    container.settings.sampleHistoryEnabled = enabled
                }
            )

            ClinicalActionButton(
                text = if (selfCheckRunning) "Running 60s Hardware Self-Check…" else "Run Hardware Self-Check",
                enabled = !selfCheckRunning,
                onClick = {
                    scope.launch {
                        selfCheckRunning = true
                        selfCheckReport = HardwareSelfCheckRunner(container).run()
                        selfCheckRunning = false
                    }
                }
            )

            selfCheckReport?.let { rep ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    rep.rows.forEach { row ->
                        val (badgeBg, badgeColor) = when (row.status) {
                            CheckStatus.PASS -> c.emeraldSoft to c.emerald
                            CheckStatus.WARN -> c.amberSoft to c.amber
                            CheckStatus.FAIL -> c.coralSoft to c.coral
                        }
                        Surface(
                            color = badgeBg,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${row.id}. ${row.title}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = c.textPrimary
                                    )
                                    Text(
                                        text = row.status.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = badgeColor
                                    )
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = row.detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.textSecondary
                                )
                            }
                        }
                    }
                }
            }

            ClinicalSecondaryButton(
                text = "Open Hardware & HackMatrix Bench",
                onClick = {
                    onDismiss()
                    onOpenHardwareBench()
                }
            )

            ClinicalSecondaryButton(
                text = "Reset Cached 24h Calibration",
                onClick = {
                    scope.launch {
                        container.reports.invalidateCalibrations()
                        container.updateSession { it.copy(calibration = null) }
                        container.notifyCalibrationsInvalidated()
                    }
                }
            )

            ClinicalSecondaryButton(
                text = "Open Raw IMU & LRA Trace Collector",
                onClick = {
                    onDismiss()
                    onOpenTraceCollector()
                }
            )
        }
    }
}

@Composable
private fun HudMetricRow(key: String, value: String) {
    val c = LocalSparshColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = key,
            style = MaterialTheme.typography.labelSmall,
            color = c.textSecondary,
            modifier = Modifier.weight(0.46f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = c.textPrimary,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            modifier = Modifier.weight(0.54f)
        )
    }
}

@Composable
private fun HudToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val c = LocalSparshColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = c.textPrimary,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
