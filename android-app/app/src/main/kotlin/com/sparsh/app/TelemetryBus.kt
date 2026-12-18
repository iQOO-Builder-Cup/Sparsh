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

    private val _state = MutableStateFlow(
        TelemetrySnapshot(
            airplaneModeOn = readAirplaneMode(),
            sessionTxBytes = 0L,
            sessionRxBytes = 0L,
            pssMb = readPssMb(),
            totalRamGb = initialTotalRamGb,
            thermalHeadroom = Gemma3nCoPilot.readThermalHeadroom(appContext)
        )
    )
    val state: StateFlow<TelemetrySnapshot> = _state

    override fun update(transform: (TelemetrySnapshot) -> TelemetrySnapshot) {
        _state.update(transform)
    }

    fun refreshSystemMetrics() {
        val tx = (TrafficStats.getUidTxBytes(uid) - baseTxBytes).coerceAtLeast(0L)
        val rx = (TrafficStats.getUidRxBytes(uid) - baseRxBytes).coerceAtLeast(0L)
        val pss = readPssMb()
        val airplane = readAirplaneMode()
        val thermal = Gemma3nCoPilot.readThermalHeadroom(appContext)
        _state.update {
            it.copy(
                airplaneModeOn = airplane,
                sessionTxBytes = tx,
                sessionRxBytes = rx,
                pssMb = pss,
                totalRamGb = initialTotalRamGb,
                thermalHeadroom = thermal
            )
        }
    }

    private fun readPssMb(): Float = Debug.getPss() / 1024f

    private fun readAirplaneMode(): Boolean = runCatching {
        Settings.Global.getInt(appContext.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
    }.getOrDefault(false)
}
