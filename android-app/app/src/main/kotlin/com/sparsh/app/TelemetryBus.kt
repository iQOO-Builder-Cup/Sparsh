package com.sparsh.app

import android.app.ActivityManager
import android.content.Context
import android.net.TrafficStats
import android.os.Debug
import android.os.Process
import android.provider.Settings
import com.sparsh.ai.Gemma3nCoPilot
import com.sparsh.dsp.model.TelemetrySink
import com.sparsh.dsp.model.TelemetrySnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.util.Arrays

class TelemetryBus(context: Context) : TelemetrySink {
    private val appContext = context.applicationContext
    private val uid = Process.myUid()
    private val baseTxBytes = TrafficStats.getUidTxBytes(uid).coerceAtLeast(0L)
    private val baseRxBytes = TrafficStats.getUidRxBytes(uid).coerceAtLeast(0L)

    private val initialTotalRamGb: Float = runCatching {
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        mi.totalMem / (1024f * 1024f * 1024f)
    }.getOrDefault(0f)

    // Pre-allocated 120-frame sliding rings for zero-GC FrameMetrics collection
    private val renderRing = FloatArray(120)
    private val renderScratch = FloatArray(120)
    private val vsyncGapRing = FloatArray(120)
    private val jankRing = BooleanArray(120)
    private var frameWriteIdx = 0
    private var frameCount = 0
    @Volatile private var displayRefreshHz: Float = 60f
    @Volatile private var coldStartMs: Long = 0L
    @Volatile private var lastRouteMs: Long = 0L

    private val _state = MutableStateFlow(
        TelemetrySnapshot(
            airplaneModeOn = readAirplaneMode(),
            sessionTxBytes = 0L,
            sessionRxBytes = 0L,
            pssMb = readPssMb(),
            totalRamGb = initialTotalRamGb,
            thermalHeadroom = Gemma3nCoPilot.readThermalHeadroom(appContext),
            displayMaxHz = displayRefreshHz
        )
    )
    val state: StateFlow<TelemetrySnapshot> = _state

    override fun update(transform: (TelemetrySnapshot) -> TelemetrySnapshot) {
        _state.update(transform)
    }

    fun recordFrameSample(renderMs: Float, vsyncDeltaMs: Float, refreshHz: Float, isJanky: Boolean = false) {
        if (!renderMs.isFinite() || renderMs <= 0f || renderMs > 1000f) return
        displayRefreshHz = refreshHz.coerceAtLeast(30f)
        synchronized(renderRing) {
            renderRing[frameWriteIdx] = renderMs
            vsyncGapRing[frameWriteIdx] = vsyncDeltaMs
            jankRing[frameWriteIdx] = isJanky
            frameWriteIdx = (frameWriteIdx + 1) % renderRing.size
            if (frameCount < renderRing.size) frameCount++
        }
    }

    fun recordColdStartMs(ms: Long) {
        if (coldStartMs == 0L && ms > 0L) {
            coldStartMs = ms
            _state.update { it.copy(coldStartMs = ms) }
        }
    }

    fun recordRouteLatencyMs(ms: Long) {
        lastRouteMs = ms.coerceAtLeast(0L)
        _state.update { it.copy(lastRouteMs = lastRouteMs) }
    }

    fun refreshSystemMetrics() {
        val tx = (TrafficStats.getUidTxBytes(uid) - baseTxBytes).coerceAtLeast(0L)
        val rx = (TrafficStats.getUidRxBytes(uid) - baseRxBytes).coerceAtLeast(0L)
        val pss = readPssMb()
        val airplane = readAirplaneMode()
        val thermal = Gemma3nCoPilot.readThermalHeadroom(appContext)

        var fps = 0f
        var p95 = 0f
        var jankPct = 0f
        val frameBudgetMs = (1000f / displayRefreshHz).coerceAtLeast(5f)
        synchronized(renderRing) {
            val n = frameCount
            if (n > 0) {
                var sumRender = 0.0
                var sumVsync = 0.0
                var activeVsyncCount = 0
                var jankCount = 0
                for (i in 0 until n) {
                    val r = renderRing[i]
                    val g = vsyncGapRing[i]
                    renderScratch[i] = r
                    sumRender += r
                    if (g in 1f..200f) {
                        sumVsync += g
                        activeVsyncCount++
                    }
                    if (jankRing[i]) jankCount++
                }
                Arrays.sort(renderScratch, 0, n)
                p95 = renderScratch[((n * 0.95f).toInt()).coerceIn(0, n - 1)]
                jankPct = (jankCount * 100f) / n.toFloat()
                val avgRenderMs = (sumRender / n).toFloat().coerceAtLeast(1f)
                fps = if (activeVsyncCount >= 5) {
                    (1000.0 / (sumVsync / activeVsyncCount)).toFloat().coerceAtMost(displayRefreshHz)
                } else {
                    (1000f / avgRenderMs).coerceAtMost(displayRefreshHz)
                }
            }
        }

        _state.update {
            it.copy(
                airplaneModeOn = airplane,
                sessionTxBytes = tx,
                sessionRxBytes = rx,
                pssMb = pss,
                totalRamGb = initialTotalRamGb,
                thermalHeadroom = thermal,
                uiFps = fps,
                uiFrameP95Ms = p95,
                uiJankPct = jankPct,
                displayMaxHz = displayRefreshHz,
                coldStartMs = coldStartMs,
                lastRouteMs = lastRouteMs
            )
        }
    }

    private fun readPssMb(): Float = Debug.getPss() / 1024f

    private fun readAirplaneMode(): Boolean = runCatching {
        Settings.Global.getInt(appContext.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
    }.getOrDefault(false)
}
