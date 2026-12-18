package com.sparsh.dsp

import com.sparsh.dsp.model.CalibrationProfile
import com.sparsh.dsp.model.ClinicalConstants
import com.sparsh.dsp.model.LraDriverMode
import kotlin.math.PI
import kotlin.math.sin

data class DspLatencyBenchmarkResult(
    val iterations: Int,
    val meanMs: Double,
    val p95Ms: Double,
    val p99Ms: Double,
    val maxMs: Double,
    val passTarget: Boolean
)

data class SensorLoopGcBenchmarkResult(
    val samplesProcessed: Int,
    val totalMs: Double,
    val nsPerSample: Double,
    val retainedHeapDeltaBytes: Long,
    val passThroughputTarget: Boolean
)

data class ImuRingStats(
    val sampleCount: Int,
    val rateHz: Float,
    val jitterMs: Float
)

/**
 * Pure-Kotlin deterministic microbenchmarks for NFR-03 (zero-GC sensor loop)
 * and NFR-04 (< 0.5 ms real-time ContactGuard + QUEST+ latency).
 */
object HackMatrixDspBenchmark {

    fun measureRingStats(ring: ImuRing): ImuRingStats {
        val count = ring.size().coerceAtMost(ring.capacity)
        if (count < 2) return ImuRingStats(count, 0f, 0f)
        val ts = LongArray(count)
        val scratch = LongArray(count)
        ring.copyTimestamps(0, count, ts)
        val cal = Calibrator()
        val hz = cal.estimateSampleRateHz(ts, count, scratch)
        val jit = cal.jitterIqrMs(ts, count, scratch)
        return ImuRingStats(sampleCount = count, rateHz = hz, jitterMs = jit)
    }

    fun syntheticReferenceProfile(): CalibrationProfile = CalibrationProfile(
        calibrationId = "hm-ref-cal",
        deviceModel = "HackMatrixRef",
        androidApi = 36,
        lraDriverMode = LraDriverMode.API_36_ENVELOPE,
        targetFreqHz = 110f,
        imuActualHz = 400f,
        imuJitterMs = 0.25f,
        dominantOrAliasHz = 110f,
        noiseFloorG = 0.008f,
        deadzoneAmpMin = 20,
        lutAmps = ClinicalConstants.SWEEP_AMPS,
        lutGrms = floatArrayOf(0.008f, 0.025f, 0.07f, 0.16f, 0.30f, 0.52f, 0.80f, 1.15f),
        fitR2 = 0.99f,
        warningFlags = 0,
        calibratedAtMs = 0L,
        actuatorLatencyMs = 8.0f
    )

    fun runQuestContactBenchmark(iterations: Int = 400, warmup: Int = 400): DspLatencyBenchmarkResult {
        val profile = syntheticReferenceProfile()
        val ring = ImuRing(2048)
        val dtNs = 2_500_000L // 400 Hz
        val pulseStartNs = 400_000_000L
        for (i in 0 until 800) {
            val tNs = i * dtNs
            val tSec = (tNs - pulseStartNs) / 1_000_000_000.0
            val osc = if (tNs in pulseStartNs..(pulseStartNs + 500_000_000L)) {
                (0.22 * ClinicalConstants.G0_MS2 * sin(2.0 * PI * 110.0 * tSec)).toFloat()
            } else {
                0f
            }
            ring.push(tNs, osc, 0f, ClinicalConstants.G0_MS2.toFloat(), 0.005f, -0.004f, 0.002f)
        }

        val guard = ContactGuard()
        val engine = QuestPlusEngine(profile)
        val features = GuardFeatures()
        guard.extract(ring, pulseStartNs, profile, 120, features)

        repeat(warmup) { idx ->
            guard.classify(features, 120, false, profile.deadzoneAmpMin)
            engine.nextCmdAmp((idx % 12) + 1)
            engine.update(0.18f, idx % 2 == 0)
        }

        val samplesMs = DoubleArray(iterations)
        for (i in 0 until iterations) {
            val t0 = System.nanoTime()
            guard.classify(features, 120, false, profile.deadzoneAmpMin)
            val amp = engine.nextCmdAmp((i % 12) + 1)
            val delivered = if (amp > 20) features.gMeas.coerceAtLeast(0.02f) else 0.12f
            engine.update(delivered, i % 2 == 0)
            samplesMs[i] = (System.nanoTime() - t0) / 1_000_000.0
        }

        samplesMs.sort()
        val meanMs = samplesMs.average()
        val p95Ms = samplesMs[((iterations * 0.95).toInt()).coerceIn(0, iterations - 1)]
        val p99Ms = samplesMs[((iterations * 0.99).toInt()).coerceIn(0, iterations - 1)]
        val maxMs = samplesMs[iterations - 1]
        return DspLatencyBenchmarkResult(
            iterations = iterations,
            meanMs = meanMs,
            p95Ms = p95Ms,
            p99Ms = p99Ms,
            maxMs = maxMs,
            passTarget = meanMs < 0.50 && p95Ms < 1.00
        )
    }

    fun runZeroGcSensorLoopBenchmark(samples: Int = 10_000): SensorLoopGcBenchmarkResult {
        val ring = ImuRing(16384)
        val romberg = RombergEngine()
        romberg.reset(0f, ClinicalConstants.G0_MS2.toFloat(), 0f)
        val apMl = FloatArray(2)

        // Warmup outside timed window
        for (i in 0 until 200) {
            ring.push(i * 2_500_000L, 0.01f, 9.80f, 0.02f, 0.001f, 0.002f, -0.001f)
            romberg.step(0.01f, 9.80f, 0.02f, 0.001f, 0.002f, -0.001f, 0.0025f)
            romberg.currentApMlDeg(apMl)
        }
        ring.clear()

        val rt = Runtime.getRuntime()
        System.gc()
        val beforeBytes = rt.totalMemory() - rt.freeMemory()

        val t0 = System.nanoTime()
        var tsNs = 0L
        var ax = 0.01f
        var gx = 0.001f
        for (i in 0 until samples) {
            tsNs += 2_500_000L
            ax = ((i and 7) - 3) * 0.005f
            gx = ((i and 3) - 1) * 0.002f
            ring.push(tsNs, ax, 9.80f, 0.02f, gx, 0.001f, -0.001f)
            romberg.step(ax, 9.80f, 0.02f, gx, 0.001f, -0.001f, 0.0025f)
            romberg.currentApMlDeg(apMl)
        }
        val elapsedNs = (System.nanoTime() - t0).coerceAtLeast(1L)

        val afterBytes = rt.totalMemory() - rt.freeMemory()
        val retainedDelta = (afterBytes - beforeBytes).coerceAtLeast(0L)
        val totalMs = elapsedNs / 1_000_000.0
        val nsPerSample = elapsedNs.toDouble() / samples.toDouble()
        return SensorLoopGcBenchmarkResult(
            samplesProcessed = samples,
            totalMs = totalMs,
            nsPerSample = nsPerSample,
            retainedHeapDeltaBytes = retainedDelta,
            passThroughputTarget = totalMs < 250.0
        )
    }
}
