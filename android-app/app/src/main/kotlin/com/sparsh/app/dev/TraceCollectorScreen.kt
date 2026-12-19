package com.sparsh.app.dev

import android.content.Intent
import android.os.Build
import android.os.SystemClock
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.sparsh.app.AppContainer
import com.sparsh.app.R
import com.sparsh.app.ui.common.ClinicalActionButton
import com.sparsh.app.ui.common.ClinicalSecondaryButton
import com.sparsh.app.ui.common.SparshCard
import com.sparsh.app.ui.components.HeroTopActionRow
import com.sparsh.app.ui.components.SparshCurvedHeroHeader
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.dsp.model.Outcome
import com.sparsh.sensors.RealHapticActuator
import com.sparsh.sensors.RealImuSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.util.Locale

private val TRACE_PRESETS = listOf(
    "cal_free_air",
    "hallux_light_touch",
    "hallux_overdamped",
    "fingertip_light_touch",
    "romberg_eyes_open",
    "romberg_eyes_closed",
    "free_air_lift"
)

/**
 * FR-11 Raw IMU + LRA Trace Collector (7 Core IMU/Haptic presets only; camera-free).
 * Captures real physical sensor traces to local storage for hardware-in-the-loop replay.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TraceCollectorScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val c = LocalSparshColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedPreset by remember { mutableStateOf(TRACE_PRESETS.first()) }
    var testAmp by remember { mutableIntStateOf(165) }
    var recording by remember { mutableStateOf(false) }
    var sampleCount by remember { mutableIntStateOf(0) }
    var savedFile by remember { mutableStateOf<File?>(null) }
    var statusMessage by remember { mutableStateOf("Select a posture preset and record 10s of physical IMU + LRA pulses.") }

    val realImu = remember { RealImuSource(context, container.telemetry) }
    val realHaptics = remember { RealHapticActuator(context) }
    var captureJob by remember { mutableStateOf<Job?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            captureJob?.cancel()
            realHaptics.cancel()
            realImu.stop()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
    ) {
        SparshCurvedHeroHeader(bottomCornerRadius = 26.dp) {
            HeroTopActionRow(
                title = stringResource(R.string.trace_collector_title),
                subtitle = "${Build.MODEL} · API ${Build.VERSION.SDK_INT}",
                lang = container.settings.preferredLang,
                onBack = onBack,
                showOfflineBadge = true
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SparshCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "7 Hardware Trace Presets (CSV)",
                        style = MaterialTheme.typography.titleMedium,
                        color = c.textPrimary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TRACE_PRESETS.forEach { preset ->
                            FilterChip(
                                selected = selectedPreset == preset,
                                onClick = { if (!recording) selectedPreset = preset },
                                label = { Text(preset, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 80, 165, 255).forEach { amp ->
                            FilterChip(
                                selected = testAmp == amp,
                                onClick = { testAmp = amp },
                                label = { Text("Amp $amp", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }

            Surface(
                color = c.surfaceAlt,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, c.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(text = statusMessage, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(text = "Buffered samples: $sampleCount", style = MaterialTheme.typography.labelSmall, color = c.accent)
                }
            }

            ClinicalActionButton(
                text = if (recording) "Stop Capture & Write CSV" else "Start 10s Capture + Pulse",
                onClick = {
                    if (recording) {
                        captureJob?.cancel()
                        recording = false
                    } else {
                        recording = true
                        savedFile = null
                        sampleCount = 0
                        statusMessage = "Capturing physical IMU ($selectedPreset, amp=$testAmp)…"
                        captureJob = scope.launch {
                            val startRes = realImu.start()
                            if (startRes is Outcome.Unavailable) {
                                statusMessage = "IMU unavailable: ${startRes.code}"
                                recording = false
                                return@launch
                            }
                            try {
                                val startSize = realImu.ring.size()
                                if (testAmp > 0) {
                                    realHaptics.pulse(testAmp, 500)
                                }
                                repeat(40) {
                                    delay(250L)
                                    sampleCount = (realImu.ring.size() - startSize).coerceAtLeast(0)
                                    if (it % 8 == 6 && testAmp > 0) {
                                        realHaptics.pulse(testAmp, 500)
                                    }
                                }
                                val outFile = writeTraceCsv(
                                    rootDir = File(context.filesDir, "traces"),
                                    preset = selectedPreset,
                                    amp = testAmp,
                                    ring = realImu.ring,
                                    fromIdx = startSize
                                )
                                savedFile = outFile
                                statusMessage = "Saved ${outFile.name} (${outFile.length()} bytes)"
                            } finally {
                                realHaptics.cancel()
                                realImu.stop()
                                recording = false
                            }
                        }
                    }
                }
            )

            savedFile?.let { file ->
                ClinicalSecondaryButton(
                    text = "Share Trace CSV",
                    onClick = {
                        val uri = FileProvider.getUriForFile(context, "com.sparsh.app.fileprovider", file)
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/csv"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share IMU Trace"))
                    }
                )
            }
        }
    }
}

private suspend fun writeTraceCsv(
    rootDir: File,
    preset: String,
    amp: Int,
    ring: com.sparsh.dsp.ImuRing,
    fromIdx: Int
): File = withContext(Dispatchers.IO) {
    rootDir.mkdirs()
    val ts = SystemClock.elapsedRealtime()
    val outFile = File(rootDir, "trace_${preset}_$ts.csv")
    BufferedWriter(FileWriter(outFile)).use { w ->
        w.write("t_ns,ax,ay,az,gx,gy,gz,cmd_amp,cmd_freq_hz,label\n")
        val n = ring.size()
        for (i in fromIdx until n) {
            w.write(
                String.format(
                    Locale.US,
                    "%d,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%d,170.0,%s\n",
                    ring.timestampAt(i),
                    ring.axAt(i),
                    ring.ayAt(i),
                    ring.azAt(i),
                    ring.gxAt(i),
                    ring.gyAt(i),
                    ring.gzAt(i),
                    amp,
                    preset
                )
            )
        }
    }
    outFile
}
