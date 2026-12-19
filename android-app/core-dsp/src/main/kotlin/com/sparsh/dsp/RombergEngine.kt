package com.sparsh.dsp

import com.sparsh.dsp.model.ClinicalConstants
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.RombergPhaseMetrics
import com.sparsh.dsp.model.RombergResult
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class RombergConfig(
    val beta: Float = 0.041f,
    val gridHz: Float = 50f,
    val captureSec: Float = 15f,
    val discardSec: Float = 1f,
    val abortDeg: Float = 25f,
    val abortAccelSpikeMs2: Float = 2.5f,
    val lnAreaScale: Float = 2.573f,
    val velFreeDegS: Float = 2.0f,
    val velScaleDegS: Float = 8.0f
)

/**
 * FR-04: Guided 15 s Eyes-Open + 15 s Eyes-Closed Romberg balance engine
 * (Madgwick AHRS + 95% confidence ellipse + 3-band PSD + EO/EC Romberg Ratio).
 * Zero heap allocation inside step(), isAccelSpikeAbort(), and live-plot paths.
 */
class RombergEngine(
    val cfg: RombergConfig = RombergConfig()
) {
    var q0: Double = 1.0; private set
    var q1: Double = 0.0; private set
    var q2: Double = 0.0; private set
    var q3: Double = 0.0; private set

    private var initVx: Double = 0.0
    private var initVy: Double = 1.0
    private var initVz: Double = 0.0
    private var eMlX: Double = 1.0
    private var eMlY: Double = 0.0
    private var eMlZ: Double = 0.0
    private var eApX: Double = 0.0
    private var eApY: Double = 0.0
    private var eApZ: Double = 1.0
    private var initANorm: Double = ClinicalConstants.G0_MS2

    private val rawT = LongArray(32768)
    private val rawAx = FloatArray(32768)
    private val rawAy = FloatArray(32768)
    private val rawAz = FloatArray(32768)
    private val rawGx = FloatArray(32768)
    private val rawGy = FloatArray(32768)
    private val rawGz = FloatArray(32768)

    private val gridAx = FloatArray(750)
    private val gridAy = FloatArray(750)
    private val gridAz = FloatArray(750)
    private val gridGx = FloatArray(750)
    private val gridGy = FloatArray(750)
    private val gridGz = FloatArray(750)

    private val apRaw = DoubleArray(700)
    private val mlRaw = DoubleArray(700)
    private val apSmooth = DoubleArray(700)
    private val mlSmooth = DoubleArray(700)
    private val filterScratch = DoubleArray(700)
    private val psdAp = FloatArray(700)
    private val psdMl = FloatArray(700)
    private val bandEnergy1024 = BandEnergy(1024)
    private val powerAp = DoubleArray(513)
    private val powerMl = DoubleArray(513)
    private val lpf = Biquad.rombergLowPass5HzAt50Hz()

    fun setQuaternion(w: Double, x: Double, y: Double, z: Double) {
        val norm = sqrt(w * w + x * x + y * y + z * z)
        if (norm > 1e-12) {
            q0 = w / norm; q1 = x / norm; q2 = y / norm; q3 = z / norm
        }
        initVx = 2.0 * (q1 * q3 - q0 * q2)
        initVy = 2.0 * (q0 * q1 + q2 * q3)
        initVz = q0 * q0 - q1 * q1 - q2 * q2 + q3 * q3

        // Orthonormal 3D tangent basis (eMl, eAp) perpendicular to initial gravity unit vector u0.
        // Eliminates atan2(vx, vy) singularity and cross-talk at ANY phone tilt angle (vertical, angled, or flat),
        // while reducing identically to (atan2(vz, vy), atan2(vx, vy)) when vertical u0 = (0, 1, 0).
        val dotX = initVx
        var mlx = 1.0 - dotX * initVx
        var mly = -dotX * initVy
        var mlz = -dotX * initVz
        var mlNorm = sqrt(mlx * mlx + mly * mly + mlz * mlz)
        if (mlNorm < 1e-4) {
            val dotY = initVy
            mlx = -dotY * initVx
            mly = 1.0 - dotY * initVy
            mlz = -dotY * initVz
            mlNorm = sqrt(mlx * mlx + mly * mly + mlz * mlz)
        }
        if (mlNorm > 1e-9) {
            eMlX = mlx / mlNorm; eMlY = mly / mlNorm; eMlZ = mlz / mlNorm
        } else {
            eMlX = 1.0; eMlY = 0.0; eMlZ = 0.0
        }
        eApX = eMlY * initVz - eMlZ * initVy
        eApY = eMlZ * initVx - eMlX * initVz
        eApZ = eMlX * initVy - eMlY * initVx
        val apNorm = sqrt(eApX * eApX + eApY * eApY + eApZ * eApZ)
        if (apNorm > 1e-9) {
            eApX /= apNorm; eApY /= apNorm; eApZ /= apNorm
        }
        initANorm = ClinicalConstants.G0_MS2
    }

    fun reset(ax: Float, ay: Float, az: Float) {
        val norm = sqrt(ax.toDouble() * ax + ay.toDouble() * ay + az.toDouble() * az)
        if (norm <= 1e-9) {
            setQuaternion(1.0, 0.0, 0.0, 0.0)
            initANorm = ClinicalConstants.G0_MS2
            return
        }
        val vx = ax / norm
        val vy = ay / norm
        val vz = az / norm
        if (1.0 + vz < 1e-6) {
            setQuaternion(0.0, 1.0, 0.0, 0.0)
        } else {
            setQuaternion(1.0 + vz, vy, -vx, 0.0)
        }
        initANorm = norm
    }

    /** Returns true if linear acceleration deviates from initial gravity norm by > abortAccelSpikeMs2 (stumble guard). */
    fun isAccelSpikeAbort(ax: Float, ay: Float, az: Float): Boolean {
        val aNorm = sqrt(ax.toDouble() * ax + ay.toDouble() * ay + az.toDouble() * az)
        return abs(aNorm - initANorm) > cfg.abortAccelSpikeMs2.toDouble()
    }

    /** Single Madgwick IMU filter step. Zero allocation. */
    fun step(ax: Float, ay: Float, az: Float, gx: Float, gy: Float, gz: Float, dtSec: Float) {
        val w0 = q0; val w1 = q1; val w2 = q2; val w3 = q3
        val wx = gx.toDouble(); val wy = gy.toDouble(); val wz = gz.toDouble()

        var qDot0 = 0.5 * (-w1 * wx - w2 * wy - w3 * wz)
        var qDot1 = 0.5 * (w0 * wx + w2 * wz - w3 * wy)
        var qDot2 = 0.5 * (w0 * wy - w1 * wz + w3 * wx)
        var qDot3 = 0.5 * (w0 * wz + w1 * wy - w2 * wx)

        val aNorm = sqrt(ax.toDouble() * ax + ay.toDouble() * ay + az.toDouble() * az)
        if (aNorm > 1e-9) {
            val invA = 1.0 / aNorm
            val nAx = ax * invA; val nAy = ay * invA; val nAz = az * invA

            val f1 = 2.0 * (w1 * w3 - w0 * w2) - nAx
            val f2 = 2.0 * (w0 * w1 + w2 * w3) - nAy
            val f3 = 2.0 * (0.5 - w1 * w1 - w2 * w2) - nAz

            val s0 = -2.0 * w2 * f1 + 2.0 * w1 * f2
            val s1 = 2.0 * w3 * f1 + 2.0 * w0 * f2 - 4.0 * w1 * f3
            val s2 = -2.0 * w0 * f1 + 2.0 * w3 * f2 - 4.0 * w2 * f3
            val s3 = 2.0 * w1 * f1 + 2.0 * w2 * f2

            val sNorm = sqrt(s0 * s0 + s1 * s1 + s2 * s2 + s3 * s3)
            if (sNorm > 1e-12) {
                val scale = cfg.beta.toDouble() / sNorm
                qDot0 -= scale * s0
                qDot1 -= scale * s1
                qDot2 -= scale * s2
                qDot3 -= scale * s3
            }
        }

        val dt = dtSec.toDouble()
        val nq0 = w0 + qDot0 * dt
        val nq1 = w1 + qDot1 * dt
        val nq2 = w2 + qDot2 * dt
        val nq3 = w3 + qDot3 * dt
        val nNorm = sqrt(nq0 * nq0 + nq1 * nq1 + nq2 * nq2 + nq3 * nq3)
        if (nNorm > 1e-12) {
            val inv = 1.0 / nNorm
            q0 = nq0 * inv; q1 = nq1 * inv; q2 = nq2 * inv; q3 = nq3 * inv
        }
    }

    /** Writes [thetaApDeg, thetaMlDeg] into out[0..1]. */
    fun currentApMlDeg(out: FloatArray) {
        val vx = 2.0 * (q1 * q3 - q0 * q2)
        val vy = 2.0 * (q0 * q1 + q2 * q3)
        val vz = q0 * q0 - q1 * q1 - q2 * q2 + q3 * q3
        out[0] = (atan2(vz, vy) * (180.0 / PI)).toFloat()
        out[1] = (atan2(vx, vy) * (180.0 / PI)).toFloat()
    }

    /**
     * Writes orientation-invariant relative sway [deltaApDeg, deltaMlDeg] centered at (0, 0) on the initial
     * baseline posture using the 3D tangent basis (eAp, eMl) orthogonal to initial gravity u0. Zero allocation.
     */
    fun currentRelativeApMlDeg(out: FloatArray) {
        val vx = 2.0 * (q1 * q3 - q0 * q2)
        val vy = 2.0 * (q0 * q1 + q2 * q3)
        val vz = q0 * q0 - q1 * q1 - q2 * q2 + q3 * q3
        val projU0 = vx * initVx + vy * initVy + vz * initVz
        val projAp = vx * eApX + vy * eApY + vz * eApZ
        val projMl = vx * eMlX + vy * eMlY + vz * eMlZ
        out[0] = (atan2(projAp, projU0) * (180.0 / PI)).toFloat()
        out[1] = (atan2(projMl, projU0) * (180.0 / PI)).toFloat()
    }

    fun deviationFromStartDeg(): Float {
        val vx = 2.0 * (q1 * q3 - q0 * q2)
        val vy = 2.0 * (q0 * q1 + q2 * q3)
        val vz = q0 * q0 - q1 * q1 - q2 * q2 + q3 * q3
        return ContactGuard.angleDeg(initVx, initVy, initVz, vx, vy, vz).toFloat()
    }

    fun analyzePhase(ring: ImuRing, startNs: Long): Outcome<RombergPhaseMetrics> {
        val startIdx = ring.indexAtOrAfter(startNs)
        if (startIdx < 0) return Outcome.Unavailable("ROMBERG_NO_DATA")
        val endNs = startNs + (cfg.captureSec * 1e9).toLong()
        val nTotal = ring.size()
        var count = 0
        var i = startIdx
        while (i < nTotal && count < rawT.size) {
            val t = ring.timestampAt(i)
            if (t > endNs + 100_000_000L) break
            rawT[count] = t
            rawAx[count] = ring.axAt(i)
            rawAy[count] = ring.ayAt(i)
            rawAz[count] = ring.azAt(i)
            rawGx[count] = ring.gxAt(i)
            rawGy[count] = ring.gyAt(i)
            rawGz[count] = ring.gzAt(i)
            count++
            i++
        }
        if (count < 200) return Outcome.Unavailable("ROMBERG_TOO_SHORT")

        val durationActualSec = (rawT[count - 1] - rawT[0]) * 1e-9
        if (durationActualSec < (cfg.captureSec - 0.5f)) {
            return Outcome.Unavailable("ROMBERG_TOO_SHORT")
        }
        val measuredHz = ((count - 1) / durationActualSec).toFloat()

        val nGrid = (cfg.captureSec * cfg.gridHz).roundToInt().coerceAtMost(750)
        val nDiscard = (cfg.discardSec * cfg.gridHz).roundToInt().coerceAtMost(nGrid - 10)
        val nKeep = nGrid - nDiscard
        val stepNs = 1e9 / cfg.gridHz.toDouble()

        Resampler.linearResample(rawT, rawAx, count, startNs, stepNs, gridAx, nGrid)
        Resampler.linearResample(rawT, rawAy, count, startNs, stepNs, gridAy, nGrid)
        Resampler.linearResample(rawT, rawAz, count, startNs, stepNs, gridAz, nGrid)
        Resampler.linearResample(rawT, rawGx, count, startNs, stepNs, gridGx, nGrid)
        Resampler.linearResample(rawT, rawGy, count, startNs, stepNs, gridGy, nGrid)
        Resampler.linearResample(rawT, rawGz, count, startNs, stepNs, gridGz, nGrid)

        var mx = 0.0; var my = 0.0; var mz = 0.0
        for (k in 0 until 10) {
            mx += gridAx[k]; my += gridAy[k]; mz += gridAz[k]
        }
        reset((mx / 10.0).toFloat(), (my / 10.0).toFloat(), (mz / 10.0).toFloat())

        val dtSec = 1f / cfg.gridHz
        val apMlOut = FloatArray(2)
        for (k in 0 until nGrid) {
            if (isAccelSpikeAbort(gridAx[k], gridAy[k], gridAz[k])) {
                return Outcome.Retry("ROMBERG_MOVEMENT_TOO_LARGE")
            }
            step(gridAx[k], gridAy[k], gridAz[k], gridGx[k], gridGy[k], gridGz[k], dtSec)
            if (deviationFromStartDeg() > cfg.abortDeg) {
                return Outcome.Retry("ROMBERG_MOVEMENT_TOO_LARGE")
            }
            if (k >= nDiscard) {
                currentRelativeApMlDeg(apMlOut)
                val outIdx = k - nDiscard
                apRaw[outIdx] = apMlOut[0].toDouble()
                mlRaw[outIdx] = apMlOut[1].toDouble()
            }
        }

        return Outcome.Ok(analyzeAngles(apRaw, mlRaw, nKeep, cfg.gridHz, measuredHz))
    }

    fun analyzeEcOnly(ring: ImuRing, ecStartNs: Long): Outcome<RombergResult> =
        when (val ec = analyzePhase(ring, ecStartNs)) {
            is Outcome.Ok -> Outcome.Ok(
                RombergResult(
                    eyesOpen = null,
                    eyesClosed = ec.value,
                    rombergRatio = null,
                    areaRatio = null
                )
            )
            is Outcome.Retry -> ec
            is Outcome.Unavailable -> ec
        }

    fun analyzePaired(ring: ImuRing, eoStartNs: Long, ecStartNs: Long): Outcome<RombergResult> {
        val eo = when (val r = analyzePhase(ring, eoStartNs)) {
            is Outcome.Ok -> r.value
            is Outcome.Retry -> return r
            is Outcome.Unavailable -> return r
        }
        val ec = when (val r = analyzePhase(ring, ecStartNs)) {
            is Outcome.Ok -> r.value
            is Outcome.Retry -> return r
            is Outcome.Unavailable -> return r
        }
        return Outcome.Ok(pairedResult(eo, ec))
    }

    fun analyze(ring: ImuRing, startNs: Long): Outcome<RombergResult> = analyzeEcOnly(ring, startNs)

    /** Pure angle-series analysis (also callable directly in unit tests). */
    fun analyzeAngles(
        apDeg: DoubleArray,
        mlDeg: DoubleArray,
        len: Int,
        gridHz: Float = cfg.gridHz,
        reportedSampleRateHz: Float = gridHz
    ): RombergPhaseMetrics {
        var meanApRaw = 0.0
        var meanMlRaw = 0.0
        for (i in 0 until len) {
            meanApRaw += apDeg[i]
            meanMlRaw += mlDeg[i]
        }
        meanApRaw /= len
        meanMlRaw /= len
        for (i in 0 until len) {
            psdAp[i] = (apDeg[i] - meanApRaw).toFloat()
            psdMl[i] = (mlDeg[i] - meanMlRaw).toFloat()
            apSmooth[i] = apDeg[i]
            mlSmooth[i] = mlDeg[i]
        }

        lpf.filterZeroPhase(apSmooth, filterScratch, len)
        lpf.filterZeroPhase(mlSmooth, filterScratch, len)

        var meanAp = 0.0; var meanMl = 0.0
        for (i in 0 until len) {
            meanAp += apSmooth[i]
            meanMl += mlSmooth[i]
        }
        meanAp /= len; meanMl /= len
        for (i in 0 until len) {
            apSmooth[i] -= meanAp
            mlSmooth[i] -= meanMl
        }

        var sxx = 0.0; var syy = 0.0; var sxy = 0.0
        for (i in 0 until len) {
            val x = apSmooth[i]
            val y = mlSmooth[i]
            sxx += x * x
            syy += y * y
            sxy += x * y
        }
        val rmsSway = sqrt((sxx + syy) / len.coerceAtLeast(1))
        val denom = (len - 1).coerceAtLeast(1).toDouble()
        val covXX = sxx / denom
        val covYY = syy / denom
        val covXY = sxy / denom

        val ellipse = ellipseFromCovariance(covXX, covYY, covXY)

        var pathLen = 0.0
        for (i in 1 until len) {
            val dAp = apSmooth[i] - apSmooth[i - 1]
            val dMl = mlSmooth[i] - mlSmooth[i - 1]
            pathLen += sqrt(dAp * dAp + dMl * dMl)
        }
        val durSec = (len - 1).toDouble() / gridHz.toDouble()
        val pathVel = if (durSec > 0.0) pathLen / durSec else 0.0

        bandEnergy1024.spectrum1D(psdAp, len, powerAp)
        bandEnergy1024.spectrum1D(psdMl, len, powerMl)
        var pVis = 0.0; var pProp = 0.0; var pTrem = 0.0
        for (k in 1..512) {
            val freq = k.toDouble() * gridHz / 1024.0
            val p = powerAp[k] + powerMl[k]
            when {
                freq >= 0.1 && freq < 0.5 -> pVis += p
                freq >= 0.5 && freq < 2.0 -> pProp += p
                freq >= 2.0 && freq <= 5.0 -> pTrem += p
            }
        }
        val pTotal = pVis + pProp + pTrem
        val visPct = if (pTotal > 1e-18) (100.0 * pVis / pTotal).toFloat() else 0f
        val propPct = if (pTotal > 1e-18) (100.0 * pProp / pTotal).toFloat() else 0f
        val tremPct = if (pTotal > 1e-18) (100.0 * pTrem / pTotal).toFloat() else 0f

        val stability = stabilityScore(ellipse.area95, pathVel)

        return RombergPhaseMetrics(
            durationSec = (len.toFloat() / gridHz),
            sampleRateHz = reportedSampleRateHz,
            rmsSwayDeg = rmsSway.toFloat(),
            ellipseArea95Deg2 = ellipse.area95.toFloat(),
            semiMajorDeg = ellipse.semiMajor.toFloat(),
            semiMinorDeg = ellipse.semiMinor.toFloat(),
            ellipseAngleDeg = ellipse.angleDeg.toFloat(),
            pathVelocityDegPerSec = pathVel.toFloat(),
            psdVisualPct = visPct,
            psdProprioceptivePct = propPct,
            psdTremorPct = tremPct,
            balanceStabilityPct = stability
        )
    }

    data class EllipseStats(
        val area95: Double,
        val semiMajor: Double,
        val semiMinor: Double,
        val angleDeg: Double
    )

    companion object {
        private const val CHI2_95_2DOF = 5.991

        fun pairedResult(eyesOpen: RombergPhaseMetrics, eyesClosed: RombergPhaseMetrics): RombergResult {
            val ratio = (eyesClosed.rmsSwayDeg.toDouble() / max(eyesOpen.rmsSwayDeg.toDouble(), 1e-4)).toFloat()
            val aRatio = (eyesClosed.ellipseArea95Deg2.toDouble() / max(eyesOpen.ellipseArea95Deg2.toDouble(), 1e-4)).toFloat()
            return RombergResult(
                eyesOpen = eyesOpen,
                eyesClosed = eyesClosed,
                rombergRatio = ratio,
                areaRatio = aRatio
            )
        }

        fun ellipseFromCovariance(covXX: Double, covYY: Double, covXY: Double): EllipseStats {
            val tr = covXX + covYY
            val det = covXX * covYY - covXY * covXY
            val disc = sqrt(max(0.25 * tr * tr - det, 0.0))
            val l1 = max(0.5 * tr + disc, 0.0)
            val l2 = max(0.5 * tr - disc, 0.0)
            val area95 = PI * CHI2_95_2DOF * sqrt(max(l1 * l2, 0.0))
            val semiMajor = sqrt(CHI2_95_2DOF * l1)
            val semiMinor = sqrt(CHI2_95_2DOF * l2)
            val angleDeg = 0.5 * atan2(2.0 * covXY, covXX - covYY) * (180.0 / PI)
            return EllipseStats(area95, semiMajor, semiMinor, angleDeg)
        }

        fun stabilityScore(
            area95Deg2: Double,
            pathVelocityDegPerSec: Double,
            lnAreaScale: Double = 2.573,
            velFreeDegS: Double = 2.0,
            velScaleDegS: Double = 8.0
        ): Int {
            val tArea = ln(1.0 + max(area95Deg2, 0.0)) / lnAreaScale
            val tVel = max(pathVelocityDegPerSec - velFreeDegS, 0.0) / velScaleDegS
            val s = 100.0 * exp(-(tArea * tArea + tVel * tVel))
            return s.roundToInt().coerceIn(0, 100)
        }
    }
}
