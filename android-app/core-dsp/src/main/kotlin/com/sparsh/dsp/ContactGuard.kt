package com.sparsh.dsp

import com.sparsh.dsp.model.CalibrationProfile
import com.sparsh.dsp.model.ClinicalConstants
import com.sparsh.dsp.model.ContactState
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class ContactGuardConfig(
    val gyroRmsMaxRadS: Float = 0.35f,
    val tremorMaxG: Float = 0.08f,
    val tiltMaxDeg: Float = 8.0f,
    val overDampedRatio: Float = 0.45f,
    val freeAirRatio: Float = 0.98f,
    val freeAirMinAmpAboveDeadzone: Int = 20,
    val freeAirMicroMaxG: Float = Float.POSITIVE_INFINITY,
    val steadyStateMs: Int = 800,
    val freeAirConsecutiveForWarning: Int = 3,
    val maxRejectedTrials: Int = 10
)

/** Mutable holder reused across every trial to avoid per-trial allocations. */
class GuardFeatures {
    var gMeas: Float = 0f
    var gRef: Float = 0f
    var ratio: Float = 0f
    var gyroRms: Float = 0f
    var tremorG: Float = 0f
    var microG: Float = 0f
    var tiltDeltaDeg: Float = 0f
    var missingWindow: Boolean = false

    fun reset() {
        gMeas = 0f
        gRef = 0f
        ratio = 0f
        gyroRms = 0f
        tremorG = 0f
        microG = 0f
        tiltDeltaDeg = 0f
        missingWindow = false
    }
}

/** P1 shadow extension hook: probabilities are logged only and never influence classify(). */
fun interface ContactGuardShadowScorer {
    fun score(ring: ImuRing, pulseOnNs: Long, out: FloatArray)
}

/**
 * FR-02: Device-invariant physics ratio contact & damping guard.
 * Zero heap allocation inside extract() and classify().
 */
class ContactGuard(
    val cfg: ContactGuardConfig = ContactGuardConfig(),
    private val energy: BandEnergy = BandEnergy(ClinicalConstants.FFT_N)
) {
    private val bufAx = FloatArray(1024)
    private val bufAy = FloatArray(1024)
    private val bufAz = FloatArray(1024)
    private val bufGx = FloatArray(1024)
    private val bufGy = FloatArray(1024)
    private val bufGz = FloatArray(1024)
    private val power = DoubleArray((energy.n ushr 1) + 1)

    private var cachedFsHz: Float = -1f
    private var hpX = Biquad.rbjHighPass(3.0, 400.0)
    private var lpX = Biquad.rbjLowPass(12.0, 400.0)
    private var hpY = Biquad.rbjHighPass(3.0, 400.0)
    private var lpY = Biquad.rbjLowPass(12.0, 400.0)
    private var hpZ = Biquad.rbjHighPass(3.0, 400.0)
    private var lpZ = Biquad.rbjLowPass(12.0, 400.0)

    private fun ensureFilters(fsHz: Float) {
        if (fsHz != cachedFsHz && fsHz > 30f && fsHz.isFinite()) {
            hpX = Biquad.rbjHighPass(3.0, fsHz.toDouble())
            lpX = Biquad.rbjLowPass(12.0, fsHz.toDouble())
            hpY = Biquad.rbjHighPass(3.0, fsHz.toDouble())
            lpY = Biquad.rbjLowPass(12.0, fsHz.toDouble())
            hpZ = Biquad.rbjHighPass(3.0, fsHz.toDouble())
            lpZ = Biquad.rbjLowPass(12.0, fsHz.toDouble())
            cachedFsHz = fsHz
        }
    }

    /**
     * Extracts features for a 500 ms pulse starting at pulseOnNs, using a 250 ms pre-pulse window
     * and three 100 ms sub-windows at +100, +200, +300 ms.
     */
    fun extract(
        ring: ImuRing,
        pulseOnNs: Long,
        profile: CalibrationProfile,
        cmdAmp: Int,
        out: GuardFeatures
    ) {
        out.reset()
        val fsHz = profile.imuActualHz
        if (!fsHz.isFinite() || fsHz < 50f) {
            out.gyroRms = Float.NaN
            return
        }
        ensureFilters(fsHz)

        val gRef = Calibrator.lutAmpToG(profile, cmdAmp)
        out.gRef = gRef

        // Pre-pulse window: [pulseOnNs - 250 ms, pulseOnNs)
        val preLen = (0.250 * fsHz).roundToInt().coerceIn(8, bufAx.size)
        val preStartIdx = ring.indexAtOrAfter(pulseOnNs - 250_000_000L)
        var preMeanX = 0.0
        var preMeanY = 0.0
        var preMeanZ = 0.0
        var preGyroRms = 0.0
        var preTremorG = 0.0
        var hasPre = false

        if (preStartIdx >= 0 && preStartIdx + preLen <= ring.size()) {
            ring.copyAccel(preStartIdx, preLen, bufAx, bufAy, bufAz)
            ring.copyGyro(preStartIdx, preLen, bufGx, bufGy, bufGz)
            if (!allFinite(bufAx, bufAy, bufAz, preLen) || !allFinite(bufGx, bufGy, bufGz, preLen)) {
                out.gyroRms = Float.NaN
                return
            }
            var sx = 0.0; var sy = 0.0; var sz = 0.0
            var gSq = 0.0
            var i = 0
            while (i < preLen) {
                sx += bufAx[i]; sy += bufAy[i]; sz += bufAz[i]
                gSq += bufGx[i].toDouble() * bufGx[i] + bufGy[i].toDouble() * bufGy[i] + bufGz[i].toDouble() * bufGz[i]
                i++
            }
            preMeanX = sx / preLen; preMeanY = sy / preLen; preMeanZ = sz / preLen
            preGyroRms = sqrt(gSq / preLen)
            preTremorG = computeTremorG(bufAx, bufAy, bufAz, preLen)
            hasPre = true
        }

        // Pulse window: [pulseOnNs, pulseOnNs + 500 ms)
        val pulseLen = (0.500 * fsHz).roundToInt().coerceIn(16, bufAx.size)
        val pulseStartIdx = ring.indexAtOrAfter(pulseOnNs)
        if (pulseStartIdx < 0 || pulseStartIdx + pulseLen > ring.size()) {
            out.missingWindow = true
            out.gyroRms = Float.NaN
            return
        }
        ring.copyAccel(pulseStartIdx, pulseLen, bufAx, bufAy, bufAz)
        ring.copyGyro(pulseStartIdx, pulseLen, bufGx, bufGy, bufGz)
        if (!allFinite(bufAx, bufAy, bufAz, pulseLen) || !allFinite(bufGx, bufGy, bufGz, pulseLen)) {
            out.gyroRms = Float.NaN
            return
        }

        var sx = 0.0; var sy = 0.0; var sz = 0.0
        var gSq = 0.0
        var i = 0
        while (i < pulseLen) {
            sx += bufAx[i]; sy += bufAy[i]; sz += bufAz[i]
            gSq += bufGx[i].toDouble() * bufGx[i] + bufGy[i].toDouble() * bufGy[i] + bufGz[i].toDouble() * bufGz[i]
            i++
        }
        val pulseMeanX = sx / pulseLen
        val pulseMeanY = sy / pulseLen
        val pulseMeanZ = sz / pulseLen
        val pulseGyroRms = sqrt(gSq / pulseLen)
        val pulseTremorG = computeTremorG(bufAx, bufAy, bufAz, pulseLen)

        out.gyroRms = max(preGyroRms, pulseGyroRms).toFloat()
        out.tremorG = max(preTremorG, pulseTremorG).toFloat()
        out.microG = preTremorG.toFloat()
        out.tiltDeltaDeg = if (hasPre) {
            angleDeg(preMeanX, preMeanY, preMeanZ, pulseMeanX, pulseMeanY, pulseMeanZ).toFloat()
        } else {
            0f
        }

        // Three 100 ms steady sub-windows at +100, +200, +300 ms
        val subLen = max(8, (ClinicalConstants.WINDOW_S * fsHz).roundToInt()).coerceAtMost(energy.n)
        val halfFft = energy.n ushr 1
        val kMin = ceil(ClinicalConstants.BAND_FLOOR_HZ * energy.n / fsHz).toInt().coerceIn(1, halfFft)
        val kStar = (profile.dominantOrAliasHz * energy.n / fsHz).roundToInt().coerceIn(kMin, halfFft)
        val halfBand = ceil(3.0 * energy.n / subLen.toDouble()).toInt().coerceAtLeast(3)

        var eSum = 0.0
        var subCount = 0
        var offsetMs = 100L
        while (offsetMs <= 300L) {
            val sIdx = ring.indexAtOrAfter(pulseOnNs + offsetMs * 1_000_000L)
            if (sIdx >= 0 && sIdx + subLen <= ring.size()) {
                ring.copyAccel(sIdx, subLen, bufAx, bufAy, bufAz)
                val s2 = energy.spectrum(bufAx, bufAy, bufAz, subLen, power)
                eSum += energy.bandEnergyG2(power, s2, kStar, halfBand, kMin)
                subCount++
            }
            offsetMs += 100L
        }
        if (subCount == 0) {
            out.missingWindow = true
            out.gyroRms = Float.NaN
            return
        }
        val eMean = eSum / subCount
        val e0 = profile.noiseFloorG.toDouble() * profile.noiseFloorG.toDouble()
        val gMeas = sqrt(max(eMean - e0, 0.0)).toFloat()
        out.gMeas = gMeas
        out.ratio = gMeas / max(gRef, 1e-4f)
    }

    /** Computes 3-12 Hz band-passed RMS in g across 3 axes. Zero allocation. */
    fun computeTremorG(ax: FloatArray, ay: FloatArray, az: FloatArray, len: Int, fsHz: Float = cachedFsHz): Double {
        if (len <= 0) return 0.0
        if (fsHz > 30f && fsHz != cachedFsHz) ensureFilters(fsHz)
        hpX.reset(ax[0].toDouble()); lpX.reset(0.0)
        hpY.reset(ay[0].toDouble()); lpY.reset(0.0)
        hpZ.reset(az[0].toDouble()); lpZ.reset(0.0)
        var sumSq = 0.0
        var i = 0
        while (i < len) {
            val fx = lpX.step(hpX.step(ax[i].toDouble()))
            val fy = lpY.step(hpY.step(ay[i].toDouble()))
            val fz = lpZ.step(hpZ.step(az[i].toDouble()))
            sumSq += fx * fx + fy * fy + fz * fz
            i++
        }
        return sqrt(sumSq / len) / ClinicalConstants.G0_MS2
    }

    /** Priority-ordered 4-state classifier (Section 3.4). */
    fun classify(
        f: GuardFeatures,
        cmdAmp: Int,
        isSham: Boolean,
        deadzoneAmpMin: Int
    ): ContactState {
        // Priority 0: Non-finite sentinel
        if (!f.gyroRms.isFinite() || !f.tremorG.isFinite() || !f.tiltDeltaDeg.isFinite() ||
            !f.ratio.isFinite() || !f.gMeas.isFinite() || !f.microG.isFinite()
        ) {
            f.reset()
            return ContactState.MOTION_ARTIFACT
        }
        // Priority 1: Motion artifact
        if (f.gyroRms > cfg.gyroRmsMaxRadS || f.tremorG > cfg.tremorMaxG || f.tiltDeltaDeg > cfg.tiltMaxDeg) {
            return ContactState.MOTION_ARTIFACT
        }
        // Priority 2: Sham or sub-deadzone exemption
        if (isSham || cmdAmp < deadzoneAmpMin) {
            return ContactState.OPTIMAL_LIGHT_TOUCH
        }
        // Priority 3: Over-damped heavy press
        if (f.ratio < cfg.overDampedRatio) {
            return ContactState.OVER_DAMPED
        }
        // Priority 4: Free-air no contact
        if (cmdAmp >= deadzoneAmpMin + cfg.freeAirMinAmpAboveDeadzone &&
            f.ratio > cfg.freeAirRatio &&
            f.microG < cfg.freeAirMicroMaxG
        ) {
            return ContactState.FREE_AIR_NO_CONTACT
        }
        // Priority 5: Optimal light touch
        return ContactState.OPTIMAL_LIGHT_TOUCH
    }

    companion object {
        fun angleDeg(ux: Double, uy: Double, uz: Double, vx: Double, vy: Double, vz: Double): Double {
            val nu = sqrt(ux * ux + uy * uy + uz * uz)
            val nv = sqrt(vx * vx + vy * vy + vz * vz)
            if (nu <= 1e-12 || nv <= 1e-12) return 0.0
            val cosTheta = ((ux * vx + uy * vy + uz * vz) / (nu * nv)).coerceIn(-1.0, 1.0)
            return acos(cosTheta) * (180.0 / PI)
        }

        private fun allFinite(a: FloatArray, b: FloatArray, c: FloatArray, len: Int): Boolean {
            var i = 0
            while (i < len) {
                if (!a[i].isFinite() || !b[i].isFinite() || !c[i].isFinite()) return false
                i++
            }
            return true
        }
    }
}
