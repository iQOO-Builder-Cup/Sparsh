package com.sparsh.app.hud

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.sparsh.ai.CoPilotAvailability
import com.sparsh.ai.Gemma3nCoPilot
import com.sparsh.app.AppContainer
import com.sparsh.dsp.model.AcousticMaskingState
import com.sparsh.dsp.model.LraDriverMode
import com.sparsh.sensors.CalibrationRunner
import com.sparsh.sensors.CalibrationUiState
import com.sparsh.sensors.DeviceCapabilityProfiler
import com.sparsh.sensors.DeviceTier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

enum class CheckStatus { PASS, WARN, FAIL }

data class SelfCheckRow(
    val id: Int,
    val title: String,
    val status: CheckStatus,
    val detail: String
)

data class SelfCheckReport(
    val rows: List<SelfCheckRow>,
    val allCriticalPass: Boolean,
    val jsonSummary: String
)

/**
 * FR-11 Camera-free 60-Second Hardware Self-Check for Finale / Dev Device Triage.
 */
class HardwareSelfCheckRunner(private val container: AppContainer) {

    suspend fun run(): SelfCheckReport = withContext(Dispatchers.Default) {
        val ctx = container.app
        val rows = ArrayList<SelfCheckRow>(7)

        // 1. Offline Manifest + IMU rate
        val hasInternetPerm = checkManifestHasInternet(ctx)
        val caps = DeviceCapabilityProfiler.probe(ctx)
        val imuOk = caps.imuAccelMaxHz >= 100f && caps.imuGyroMaxHz >= 100f
        rows += SelfCheckRow(
            id = 1,
            title = "Manifest Privacy & High-Rate IMU",
            status = when {
                hasInternetPerm -> CheckStatus.FAIL
                caps.imuAccelMaxHz >= 350f -> CheckStatus.PASS
                imuOk -> CheckStatus.WARN
                else -> CheckStatus.FAIL
            },
            detail = "INTERNET=${if (hasInternetPerm) "PRESENT" else "ABSENT"} · Accel ${caps.imuAccelMaxHz.toInt()} Hz · Gyro ${caps.imuGyroMaxHz.toInt()} Hz"
        )

        // 2. Live 2s LRA-IMU Sweep Calibration
        val hal = container.halForNextExam()
        var calDetail = "Not run"
        var calStatus = CheckStatus.WARN
        val calRunner = CalibrationRunner(hal.haptics, hal.imu, container.telemetry, sweepAmps = container.activeSweepAmps())
        calRunner.run().collect { st ->
            when (st) {
                is CalibrationUiState.Result -> {
                    val p = st.profile
                    calStatus = if (p.lraDriverMode != LraDriverMode.UNSUPPORTED) CheckStatus.PASS else CheckStatus.FAIL
                    calDetail = String.format(
                        Locale.US,
                        "%s · deadzone=%d · peak=%.1fHz · lat=%.1fms · R2=%.2f",
                        p.lraDriverMode.name,
                        p.deadzoneAmpMin,
                        p.dominantOrAliasHz,
                        p.actuatorLatencyMs,
                        p.fitR2
                    )
                }
                is CalibrationUiState.Error -> {
                    calStatus = if (st.code == "PHONE_MOVED" || st.code == "LRA_UNSUPPORTED") CheckStatus.WARN else CheckStatus.FAIL
                    calDetail = if (st.code == "LRA_UNSUPPORTED") {
                        "SVPT disabled on this HAL (IDRS + Romberg remain live)"
                    } else {
                        "Sweep stopped: ${st.code}"
                    }
                }
                else -> Unit
            }
        }
        rows += SelfCheckRow(
            id = 2,
            title = "LRA–IMU 2s Closed-Loop Sweep",
            status = calStatus,
            detail = calDetail
        )

        // 3. DeviceCapabilityProfiler & FOAM Path A/B
        val tierStatus = when (caps.deviceTier) {
            DeviceTier.FULL_STACK -> CheckStatus.PASS
            DeviceTier.CORE_SCREENER, DeviceTier.ERM_UNSUPPORTED_GUARD -> CheckStatus.WARN
        }
        val foamStr = if (caps.supportsPathA110Hz) {
            String.format(Locale.US, "Path A 110 Hz (%.2fg >= 0.8g)", caps.foam110HzGs)
        } else {
            String.format(Locale.US, "Path B Legacy (envelope=%s, f0=%.0fHz)", caps.areEnvelopeEffectsSupported, caps.resonantFreqHz)
        }
        rows += SelfCheckRow(
            id = 3,
            title = "Actuator Tier & API 36 Envelope",
            status = tierStatus,
            detail = "${caps.deviceTier.name} · $foamStr · RAM ${String.format(Locale.US, "%.1f", caps.totalRamGb)} GB"
        )

        // 4. Earphone Acoustic Masking Probe (speaker never allowed)
        val maskState = container.maskingController.probeMaskingState()
        rows += SelfCheckRow(
            id = 4,
            title = "Earphone-Only Acoustic Masking",
            status = if (maskState == AcousticMaskingState.EARPHONES_ACTIVE) CheckStatus.PASS else CheckStatus.WARN,
            detail = if (maskState == AcousticMaskingState.EARPHONES_ACTIVE) {
                "EARPHONES_ACTIVE — pink noise routed strictly to headset"
            } else {
                "UNMASKED_QUIET_ROOM — no headset attached; loudspeaker blocked"
            }
        )

        // 5. Thermal Headroom & Available RAM after Phase A release
        System.gc()
        val thermal = Gemma3nCoPilot.readThermalHeadroom(ctx)
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val availGb = mi.availMem / (1024f * 1024f * 1024f)
        val memThermalOk = thermal < Gemma3nCoPilot.THERMAL_REDUCE_THRESHOLD && mi.availMem >= Gemma3nCoPilot.MIN_AVAIL_RAM_BYTES
        rows += SelfCheckRow(
            id = 5,
            title = "Thermal Headroom & Phase-B RAM",
            status = when {
                thermal >= Gemma3nCoPilot.THERMAL_ABORT_THRESHOLD -> CheckStatus.FAIL
                memThermalOk -> CheckStatus.PASS
                else -> CheckStatus.WARN
            },
            detail = String.format(Locale.US, "Thermal=%.2f · Avail RAM=%.2f GB", thermal, availGb)
        )

        // 6. Gemma 3n E2B Sidecar Asset Check (amber if missing, never crashes)
        val vlmAvail = container.coPilot.availability()
        val vlmPath = container.coPilot.modelFile().absolutePath
        rows += SelfCheckRow(
            id = 6,
            title = "Gemma 3n E2B INT4 Sidecar",
            status = if (vlmAvail == CoPilotAvailability.READY) CheckStatus.PASS else CheckStatus.WARN,
            detail = if (vlmAvail == CoPilotAvailability.READY) {
                "READY at $vlmPath"
            } else {
                "${vlmAvail.name} — template fallback active. Stage via: adb push gemma-3n-E2B-it-int4.litertlm $vlmPath"
            }
        )

        // 7. Zero Cloud Egress Verification
        container.telemetry.refreshSystemMetrics()
        val snap = container.telemetry.state.value
        val netZero = snap.sessionTxBytes == 0L && snap.sessionRxBytes == 0L
        rows += SelfCheckRow(
            id = 7,
            title = "Zero Cloud Egress (TrafficStats)",
            status = if (netZero) CheckStatus.PASS else CheckStatus.FAIL,
            detail = "TX=${snap.sessionTxBytes} B · RX=${snap.sessionRxBytes} B · Airplane=${snap.airplaneModeOn}"
        )

        val criticalOk = rows.none { it.status == CheckStatus.FAIL }
        val json = buildString {
            append("""{"model":"${Build.MODEL}","api":${Build.VERSION.SDK_INT},"criticalPass":$criticalOk,"rows":[""")
            rows.forEachIndexed { idx, r ->
                if (idx > 0) append(',')
                append("""{"id":${r.id},"status":"${r.status.name}","title":"${r.title}"}""")
            }
            append("]}")
        }
        Log.i("SPARSH_SELF_CHECK", json)
        SelfCheckReport(rows = rows, allCriticalPass = criticalOk, jsonSummary = json)
    }

    private fun checkManifestHasInternet(ctx: Context): Boolean {
        return runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ctx.packageManager.getPackageInfo(
                    ctx.packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS)
            }
            val perms = info.requestedPermissions?.toSet() ?: emptySet()
            "android.permission.INTERNET" in perms ||
                "android.permission.ACCESS_NETWORK_STATE" in perms ||
                "android.permission.CAMERA" in perms
        }.getOrDefault(false)
    }
}
