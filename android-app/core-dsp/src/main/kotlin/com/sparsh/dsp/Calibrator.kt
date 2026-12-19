package com.sparsh.dsp

import com.sparsh.dsp.model.CalibrationProfile
import com.sparsh.dsp.model.ClinicalConstants
import com.sparsh.dsp.model.LraDriverMode
import com.sparsh.dsp.model.Outcome
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

class SweepCapture(
    val ring: ImuRing,
    val pulseOnNs: LongArray // length 8, corresponding to sweepAmps (default ClinicalConstants.SWEEP_AMPS)
)

/**
 * FR-01: Closed-loop 2.2 s LRA-IMU self-calibration.
 * Pure Kotlin, zero Android imports, Nyquist-safe differential spectrum lock + PAVA strictly increasing LUT.
 */
class Calibrator(
    private val energy: BandEnergy = BandEnergy(ClinicalConstants.FFT_N)
) {
    private val scratchX = FloatArray(1024)
    private val scratchY = FloatArray(1024)
    private val scratchZ = FloatArray(1024)
    private val scratchPower0 = DoubleArray((energy.n ushr 1) + 1)
    private val scratchPower = DoubleArray((energy.n ushr 1) + 1)
    private val scratchPower255 = DoubleArray((energy.n ushr 1) + 1)
    private val scratchDeltas = LongArray(16384)
    private val scratchTimestamps = LongArray(16384)
    private val scratchBlockRms = DoubleArray(14)

    fun estimateSampleRateHz(tNs: LongArray, count: Int, scratch: LongArray): Float {
        if (count < 2) return 0f
        var valid = 0
        var i = 1
        while (i < count) {
            val dt = tNs[i] - tNs[i - 1]
            if (dt > 0L) {
                scratch[valid] = dt
                valid++
            }
            i++
        }
        if (valid == 0) return 0f
        PrimitiveSort.insertionSort(scratch, valid)
        val medNs = PrimitiveSort.medianSorted(scratch, valid)
        if (medNs <= 0.0) return 0f
        return (1e9 / medNs).toFloat()
    }

    fun jitterIqrMs(tNs: LongArray, count: Int, scratch: LongArray): Float {
        if (count < 3) return 0f
        var valid = 0
        var i = 1
        while (i < count) {
            val dt = tNs[i] - tNs[i - 1]
            if (dt > 0L) {
                scratch[valid] = dt
                valid++
            }
            i++
        }
        if (valid < 2) return 0f
        PrimitiveSort.insertionSort(scratch, valid)
        val q25 = PrimitiveSort.percentileSorted(scratch, valid, 0.25)
        val q75 = PrimitiveSort.percentileSorted(scratch, valid, 0.75)
        return ((q75 - q25) * 1e-6).toFloat()
    }

    /**
     * Estimates motor-to-IMU startup latency in milliseconds on cmdAmp=255 (slot 7) as the first
     * 10 ms block exceeding 50% of steady-state (+40..+120 ms) AC RMS above noiseFloorG. Zero allocation.
     */
    fun actuatorLatencyMs(ring: ImuRing, pulse255OnNs: Long, fsHz: Float, noiseFloorG: Float): Float {
        if (!fsHz.isFinite() || fsHz < 100f) return 0f
        val blockLen = (0.010 * fsHz).roundToInt().coerceIn(2, 64)
        var steadySum = 0.0
        var steadyCount = 0
        val nfSq = noiseFloorG.toDouble() * noiseFloorG.toDouble()

        var b = 0
        while (b < 14) {
            val blockNs = pulse255OnNs + b * 10_000_000L
            val idx = ring.indexAtOrAfter(blockNs)
            if (idx < 0 || idx + blockLen > ring.size()) {
                scratchBlockRms[b] = 0.0
            } else {
                ring.copyAccel(idx, blockLen, scratchX, scratchY, scratchZ)
                var mx = 0.0; var my = 0.0; var mz = 0.0
                var k = 0
                while (k < blockLen) {
                    mx += scratchX[k]; my += scratchY[k]; mz += scratchZ[k]
                    k++
                }
                mx /= blockLen; my /= blockLen; mz /= blockLen
                var varAcc = 0.0
                k = 0
                while (k < blockLen) {
                    val dx = scratchX[k] - mx
                    val dy = scratchY[k] - my
                    val dz = scratchZ[k] - mz
                    varAcc += dx * dx + dy * dy + dz * dz
                    k++
                }
                val gSq = (varAcc / blockLen) / (ClinicalConstants.G0_MS2 * ClinicalConstants.G0_MS2)
                val rmsG = sqrt(max(gSq - nfSq, 0.0))
                scratchBlockRms[b] = rmsG
                if (b in 4..11) {
                    steadySum += rmsG
                    steadyCount++
                }
            }
            b++
        }
        val steadyG = if (steadyCount > 0) steadySum / steadyCount else 0.0
        if (steadyG <= 1e-4) return 0f
        val halfSteady = 0.5 * steadyG
        b = 0
        while (b < 14) {
            if (scratchBlockRms[b] >= halfSteady) {
                return b * 10.0f
            }
            b++
        }
        return 0f
    }

    fun analyze(
        capture: SweepCapture,
        deviceModel: String,
        androidApi: Int,
        driver: LraDriverMode,
        targetFreqHz: Float,
        nowMs: Long,
        calibrationId: String = UUID.randomUUID().toString(),
        sweepAmps: IntArray = ClinicalConstants.SWEEP_AMPS,
        allowFlatActuator: Boolean = false
    ): Outcome<CalibrationProfile> {
        if (driver == LraDriverMode.UNSUPPORTED) {
            return Outcome.Unavailable("LRA_UNSUPPORTED")
        }
        if (!isValidSweepAmps(sweepAmps) || capture.pulseOnNs.size != sweepAmps.size) {
            return Outcome.Unavailable("CAL_INVALID_SWEEP")
        }
        val ring = capture.ring
        val nSamples = ring.size()
        if (nSamples < 20) {
            return Outcome.Unavailable("CAL_LOW_IMU_RATE")
        }
        val copyN = min(nSamples, scratchTimestamps.size)
        ring.copyTimestamps(nSamples - copyN, copyN, scratchTimestamps)
        val fsHz = estimateSampleRateHz(scratchTimestamps, copyN, scratchDeltas)
        val jitterMs = jitterIqrMs(scratchTimestamps, copyN, scratchDeltas)

        if (!fsHz.isFinite() || fsHz < 100f) {
            return Outcome.Unavailable("CAL_LOW_IMU_RATE", "Measured IMU rate $fsHz Hz < 100 Hz")
        }

        val sweepStartNs = capture.pulseOnNs[0]
        val sweepEndNs = capture.pulseOnNs[7] + (ClinicalConstants.SWEEP_ON_MS * 1_000_000L)
        val idxStart = ring.indexAtOrAfter(sweepStartNs).let { if (it < 0) 0 else it }
        var gyroSumSq = 0.0
        var gyroCount = 0
        var idx = idxStart
        while (idx < nSamples && ring.timestampAt(idx) <= sweepEndNs) {
            val gx = ring.gxAt(idx).toDouble()
            val gy = ring.gyAt(idx).toDouble()
            val gz = ring.gzAt(idx).toDouble()
            if (gx.isFinite() && gy.isFinite() && gz.isFinite()) {
                gyroSumSq += gx * gx + gy * gy + gz * gz
                gyroCount++
            }
            idx++
        }
        val gyroRms = if (gyroCount > 0) sqrt(gyroSumSq / gyroCount) else 0.0
        if (gyroRms > ClinicalConstants.CAL_GYRO_MAX_RAD_S) {
            return Outcome.Retry("CAL_MOTION")
        }

        val winSamples = max(8, (ClinicalConstants.WINDOW_S * fsHz).roundToInt()).coerceAtMost(energy.n)
        val halfFft = energy.n ushr 1
        val kMin = ceil(ClinicalConstants.BAND_FLOOR_HZ * energy.n / fsHz).toInt().coerceIn(1, halfFft)
        val halfBand = ceil(3.0 * energy.n / winSamples.toDouble()).toInt().coerceAtLeast(3)

        val s2Zero = computeSlotSpectrum(ring, capture.pulseOnNs[0], winSamples, scratchPower0)
        val s2Max = computeSlotSpectrum(ring, capture.pulseOnNs[7], winSamples, scratchPower255)
        if (s2Zero <= 0.0 || s2Max <= 0.0) {
            return Outcome.Retry("CAL_IMU_WINDOW_SHORT")
        }

        var kStar = kMin
        var maxDiff = -1.0
        var k = kMin
        while (k <= halfFft) {
            val diff = max(scratchPower255[k] - scratchPower0[k], 0.0)
            if (diff > maxDiff) {
                maxDiff = diff
                kStar = k
            }
            k++
        }
        val fStarHz = (kStar.toDouble() * fsHz / energy.n).toFloat()

        val e0 = energy.bandEnergyG2(scratchPower0, s2Zero, kStar, halfBand, kMin)
        val noiseFloorG = sqrt(max(e0, 1e-12)).toFloat()
        val rawG = FloatArray(8)
        rawG[0] = 0f
        for (slot in 1..7) {
            val s2 = if (slot == 7) {
                s2Max
            } else {
                computeSlotSpectrum(ring, capture.pulseOnNs[slot], winSamples, scratchPower)
            }
            val pArr = if (slot == 7) scratchPower255 else scratchPower
            val eSlot = energy.bandEnergyG2(pArr, s2, kStar, halfBand, kMin)
            rawG[slot] = sqrt(max(eSlot - e0, 0.0)).toFloat()
        }

        val latencyMs = actuatorLatencyMs(ring, capture.pulseOnNs[7], fsHz, noiseFloorG)

        return buildProfileFromRaw(
            rawG = rawG,
            noiseFloorG = noiseFloorG,
            fsHz = fsHz,
            jitterMs = jitterMs,
            fStarHz = fStarHz,
            deviceModel = deviceModel,
            androidApi = androidApi,
            driver = driver,
            targetFreqHz = targetFreqHz,
            nowMs = nowMs,
            calibrationId = calibrationId,
            actuatorLatencyMs = latencyMs,
            sweepAmps = sweepAmps,
            allowFlatActuator = allowFlatActuator
        )
    }

    /** Direct builder from measured 8-slot free-air g values (also useful for unit verification). */
    fun buildProfileFromRaw(
        rawG: FloatArray,
        noiseFloorG: Float,
        fsHz: Float,
        jitterMs: Float,
        fStarHz: Float,
        deviceModel: String,
        androidApi: Int,
        driver: LraDriverMode,
        targetFreqHz: Float,
        nowMs: Long,
        calibrationId: String = UUID.randomUUID().toString(),
        actuatorLatencyMs: Float = 0f,
        sweepAmps: IntArray = ClinicalConstants.SWEEP_AMPS,
        allowFlatActuator: Boolean = false
    ): Outcome<CalibrationProfile> {
        if (driver == LraDriverMode.UNSUPPORTED) return Outcome.Unavailable("LRA_UNSUPPORTED")
        if (!fsHz.isFinite() || fsHz < 100f) return Outcome.Unavailable("CAL_LOW_IMU_RATE")
        if (rawG.size != 8 || !isValidSweepAmps(sweepAmps)) return Outcome.Unavailable("CAL_INVALID_SWEEP")
        if (!rawG[7].isFinite() || rawG[7] < ClinicalConstants.MIN_G_FREE_255) {
            return Outcome.Retry("CAL_WEAK_ACTUATOR")
        }

        val lutG = rawG.copyOf()
        lutG[0] = 0f
        pavaStrict(lutG, ClinicalConstants.LUT_EPS_G)

        val amps = sweepAmps.copyOf()
        val nf = max(noiseFloorG.toDouble(), 1e-9)

        var deadzoneIdx = 7
        for (i in 1..7) {
            var allPass = true
            for (j in i..7) {
                val snrDb = 20.0 * log10(max(rawG[j].toDouble(), 1e-12) / nf)
                if (snrDb < ClinicalConstants.DEADZONE_SNR_DB) {
                    allPass = false
                    break
                }
            }
            if (allPass) {
                deadzoneIdx = i
                break
            }
        }
        val deadzoneAmpMin = amps[deadzoneIdx]
        val fitR2 = computeR2(amps, lutG, deadzoneIdx, 7)
        val drRatio = if (deadzoneIdx < 7) {
            max(rawG[7].toDouble(), 1e-9) / max(rawG[deadzoneIdx].toDouble(), 1e-9)
        } else {
            1.0
        }
        val dynamicRangeDb = (20.0 * log10(max(drRatio, 1.0))).toFloat()
        val isFlatActuator = deadzoneIdx < 7 && drRatio < ClinicalConstants.MIN_DYNAMIC_RANGE_RATIO
        if (isFlatActuator && !allowFlatActuator) {
            return Outcome.Unavailable(
                "CAL_FLAT_ACTUATOR",
                "Measured dynamic range ratio $drRatio < ${ClinicalConstants.MIN_DYNAMIC_RANGE_RATIO}"
            )
        }

        var warnings = 0
        if (fsHz < 350f) warnings = warnings or ClinicalConstants.WARN_IMU_RATE_BELOW_OPTIMAL
        if (fitR2 < 0.90f) warnings = warnings or ClinicalConstants.WARN_LOW_LINEARITY
        if (drRatio < ClinicalConstants.OPTIMAL_DYNAMIC_RANGE_RATIO) {
            warnings = warnings or ClinicalConstants.WARN_COMPRESSED_RANGE
        }
        if (isFlatActuator) {
            warnings = warnings or ClinicalConstants.WARN_FLAT_ACTUATOR
        }
        if ((fsHz * 0.5f - fStarHz) < 15f || fStarHz < 28f) {
            warnings = warnings or ClinicalConstants.WARN_ALIAS_EDGE
        }
        val fEst = if (
            (driver == LraDriverMode.API_36_ENVELOPE || driver == LraDriverMode.AUDIO_HAPTIC_OGG) &&
            targetFreqHz.isFinite() && targetFreqHz > 0f
        ) {
            targetFreqHz
        } else {
            ClinicalConstants.F_EST_DEFAULT_HZ
        }
        val deviceMaxVeqv = QuestPlusEngine.gToProvisionalVeqv(
            gRms = (ClinicalConstants.EXPECTED_COUPLING * lutG[7]).toFloat(),
            fEstHz = fEst
        )
        if (deviceMaxVeqv < 25f) {
            warnings = warnings or ClinicalConstants.WARN_LIMITED_RANGE
        }

        return Outcome.Ok(
            CalibrationProfile(
                calibrationId = calibrationId,
                deviceModel = deviceModel,
                androidApi = androidApi,
                lraDriverMode = driver,
                targetFreqHz = targetFreqHz,
                imuActualHz = fsHz,
                imuJitterMs = jitterMs,
                dominantOrAliasHz = fStarHz,
                noiseFloorG = noiseFloorG,
                deadzoneAmpMin = deadzoneAmpMin,
                lutAmps = amps,
                lutGrms = lutG,
                fitR2 = fitR2,
                warningFlags = warnings,
                calibratedAtMs = nowMs,
                actuatorLatencyMs = actuatorLatencyMs,
                dynamicRangeDb = dynamicRangeDb
            )
        )
    }

    private fun computeSlotSpectrum(
        ring: ImuRing,
        pulseOnNs: Long,
        winSamples: Int,
        outPower: DoubleArray
    ): Double {
        val trimStartNs = pulseOnNs + (ClinicalConstants.SWEEP_TRIM_MS * 1_000_000L)
        val startIdx = ring.indexAtOrAfter(trimStartNs)
        if (startIdx < 0 || startIdx + winSamples > ring.size()) return 0.0
        ring.copyAccel(startIdx, winSamples, scratchX, scratchY, scratchZ)
        return energy.spectrum(scratchX, scratchY, scratchZ, winSamples, outPower)
    }

    private fun computeR2(amps: IntArray, gVals: FloatArray, fromIdx: Int, toIdx: Int): Float {
        val n = toIdx - fromIdx + 1
        if (n < 2) return 1f
        var meanX = 0.0
        var meanY = 0.0
        for (i in fromIdx..toIdx) {
            meanX += amps[i].toDouble()
            meanY += gVals[i].toDouble()
        }
        meanX /= n
        meanY /= n
        var sxx = 0.0
        var syy = 0.0
        var sxy = 0.0
        for (i in fromIdx..toIdx) {
            val dx = amps[i].toDouble() - meanX
            val dy = gVals[i].toDouble() - meanY
            sxx += dx * dx
            syy += dy * dy
            sxy += dx * dy
        }
        if (sxx <= 1e-12 || syy <= 1e-12) return 1f
        val r = sxy / sqrt(sxx * syy)
        return (r * r).coerceIn(0.0, 1.0).toFloat()
    }

    companion object {
        fun isValidSweepAmps(sweepAmps: IntArray): Boolean {
            if (sweepAmps.size != 8 || sweepAmps[0] != 0 || sweepAmps[7] != 255) return false
            for (i in 1 until sweepAmps.size) {
                if (sweepAmps[i] <= sweepAmps[i - 1]) return false
            }
            return true
        }

        fun pavaStrict(values: FloatArray, eps: Float = ClinicalConstants.LUT_EPS_G) {
            val n = values.size
            if (n <= 1) return
            val blockSum = DoubleArray(n)
            val blockCount = IntArray(n)
            var top = 0
            for (i in 0 until n) {
                blockSum[top] = values[i].toDouble()
                blockCount[top] = 1
                while (top > 0 && (blockSum[top - 1] / blockCount[top - 1]) > (blockSum[top] / blockCount[top])) {
                    blockSum[top - 1] += blockSum[top]
                    blockCount[top - 1] += blockCount[top]
                    top--
                }
                top++
            }
            var idx = 0
            for (b in 0 until top) {
                val mean = (blockSum[b] / blockCount[b]).toFloat()
                var c = 0
                while (c < blockCount[b]) {
                    values[idx] = mean + idx * eps
                    idx++
                    c++
                }
            }
        }

        fun lutAmpToG(p: CalibrationProfile, amp: Int): Float {
            val amps = p.lutAmps
            val gs = p.lutGrms
            if (amp <= amps[0]) return gs[0]
            val last = amps.size - 1
            if (amp >= amps[last]) return gs[last]
            var i = 0
            while (i < last) {
                val a0 = amps[i]
                val a1 = amps[i + 1]
                if (amp in a0..a1) {
                    if (a1 == a0) return gs[i]
                    val frac = (amp - a0).toFloat() / (a1 - a0).toFloat()
                    return gs[i] + frac * (gs[i + 1] - gs[i])
                }
                i++
            }
            return gs[last]
        }

        fun lutGToAmp(p: CalibrationProfile, g: Float): Int {
            val amps = p.lutAmps
            val gs = p.lutGrms
            val minAmp = p.deadzoneAmpMin.coerceIn(1, 255)
            val last = amps.size - 1
            if (g <= gs[0]) return minAmp
            if (g >= gs[last]) return 255
            var i = 0
            while (i < last) {
                val g0 = gs[i]
                val g1 = gs[i + 1]
                if (g >= g0 && g <= g1) {
                    val denom = g1 - g0
                    val frac = if (denom > 1e-12f) (g - g0) / denom else 0f
                    val rawAmp = (amps[i] + frac * (amps[i + 1] - amps[i])).roundToInt()
                    return rawAmp.coerceIn(minAmp, 255)
                }
                i++
            }
            return 255
        }
    }
}
