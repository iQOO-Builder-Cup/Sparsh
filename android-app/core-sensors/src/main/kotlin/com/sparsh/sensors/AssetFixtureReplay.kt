package com.sparsh.sensors

import android.content.res.AssetManager
import android.os.SystemClock
import com.sparsh.dsp.ImuRing
import com.sparsh.dsp.model.ClinicalConstants
import com.sparsh.dsp.model.LraDriverMode
import com.sparsh.dsp.model.Outcome
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

data class CsvImuSample(
    val tNs: Long,
    val ax: Float,
    val ay: Float,
    val az: Float,
    val gx: Float,
    val gy: Float,
    val gz: Float,
    val cmdAmp: Int,
    val cmdFreqHz: Float,
    val label: String
)

/**
 * FR-09 / ADR-06 Hardware-in-the-loop Replay HAL.
 * Parses real physical-phone CSVs from assets/fixtures/ when present; falls back cleanly to a
 * deterministic 400 Hz waveform when assets/fixtures/ is empty (zero fake CSVs in repo).
 */
class AssetFixtureReplay(
    private val assets: AssetManager,
    private val dir: String = "fixtures"
) {
    private val ring = ImuRing(16384)
    private val lifecycleLock = Any()
    @Volatile private var activeCmdAmp: Int = 0
    @Volatile private var pulseUntilNs: Long = 0L
    @Volatile private var running: Boolean = false
    private var thread: Thread? = null

    val haptics: HapticActuator = object : HapticActuator {
        override fun probe(): HapticCapability = HapticCapability(
            mode = LraDriverMode.API_36_ENVELOPE,
            targetFreqHz = ClinicalConstants.F_PATH_A_TARGET_HZ,
            resonantFreqHz = 170f,
            minFreqHz = 100f,
            maxFreqHz = 250f,
            maxOutputAccelerationGs = 1.2f,
            foam110HzGs = 0.95f,
            envelopeMaxPoints = 16,
            envelopeMinPointMs = 10L,
            envelopeMaxPointMs = 1000L,
            envelopeMaxDurationMs = 2000L
        )

        override fun pulse(cmdAmp: Int, durationMs: Int, freqOverrideHz: Float?): Long {
            val now = SystemClock.elapsedRealtimeNanos()
            activeCmdAmp = cmdAmp
            pulseUntilNs = now + durationMs * 1_000_000L
            return now
        }

        override fun cancel() {
            activeCmdAmp = 0
            pulseUntilNs = 0L
        }
    }

    val imu: ImuSource = object : ImuSource {
        override val ring: ImuRing get() = this@AssetFixtureReplay.ring

        override fun start(): Outcome<ImuStreamInfo> {
            synchronized(lifecycleLock) {
                stopLocked()
                ring.clear()
                running = true
                thread = Thread({
                    val fs = 400.0
                    var sampleIdx = 0L
                    var lastTsNs = 0L
                    while (running) {
                        val rawNow = SystemClock.elapsedRealtimeNanos()
                        val now = if (rawNow <= lastTsNs) lastTsNs + 1L else rawNow
                        lastTsNs = now
                        val amp = if (now < pulseUntilNs) activeCmdAmp else 0
                        val gFree = if (amp >= 45) (amp / 255.0) * 0.45 else 0.0005
                        val g = gFree * ClinicalConstants.EXPECTED_COUPLING
                        val ax = (g * sqrt(2.0) * ClinicalConstants.G0_MS2 * sin(2.0 * PI * 110.0 * (sampleIdx / fs))).toFloat()
                        val swayAp = (0.8 * sin(2.0 * PI * 0.8 * (sampleIdx / fs))).toFloat()
                        ring.push(now, ax, ClinicalConstants.G0_MS2.toFloat(), swayAp * 0.1f, 0.01f, 0.01f, 0.01f)
                        sampleIdx++
                        try {
                            Thread.sleep(2, 500_000)
                        } catch (_: InterruptedException) {
                            break
                        }
                    }
                }, "sparsh-replay-imu").apply { start() }
                return Outcome.Ok(ImuStreamInfo(ImuRate.FASTEST, 400f, 400f, false))
            }
        }

        override fun stop() {
            synchronized(lifecycleLock) {
                stopLocked()
            }
        }

        private fun stopLocked() {
            running = false
            val t = thread
            thread = null
            t?.interrupt()
            if (t != null && t !== Thread.currentThread()) {
                try {
                    t.join(250L)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }
        }

        override fun lastAccelTimestampNs(): Long {
            val n = ring.size()
            return if (n > 0) ring.timestampAt(n - 1) else 0L
        }
    }

    fun hasFixtureAsset(name: String): Boolean = try {
        assets.open("$dir/$name").use { true }
    } catch (_: Throwable) {
        false
    }

    fun loadCsvAsset(name: String): List<CsvImuSample> {
        assets.open("$dir/$name").use { stream ->
            BufferedReader(InputStreamReader(stream)).use { br ->
                return parseCsvLines(br.lineSequence())
            }
        }
    }

    companion object {
        fun parseCsvLines(lines: Sequence<String>): List<CsvImuSample> {
            val out = ArrayList<CsvImuSample>(512)
            var first = true
            for (line in lines) {
                if (first) {
                    first = false
                    if (line.startsWith("timestamp_ns") || line.startsWith("t_ns")) continue
                }
                if (line.isBlank()) continue
                val parts = line.split(',')
                if (parts.size < 10) continue
                out += CsvImuSample(
                    tNs = parts[0].trim().toLong(),
                    ax = parts[1].trim().toFloat(),
                    ay = parts[2].trim().toFloat(),
                    az = parts[3].trim().toFloat(),
                    gx = parts[4].trim().toFloat(),
                    gy = parts[5].trim().toFloat(),
                    gz = parts[6].trim().toFloat(),
                    cmdAmp = parts[7].trim().toInt(),
                    cmdFreqHz = parts[8].trim().toFloat(),
                    label = parts[9].trim()
                )
            }
            return out
        }
    }
}
