package com.sparsh.dsp

import com.sparsh.dsp.model.CalibrationProfile
import com.sparsh.dsp.model.ClinicalConstants
import com.sparsh.dsp.model.ExamSite
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class QuestPlusConfig(
    val site: ExamSite = ExamSite.HALLUX_RIGHT,
    val minTrials: Int = 12,
    val maxTrials: Int = 16,
    val shamCount: Int = 3,
    val priorMeanLogG: Double = log10(0.12),
    val priorSd: Double = 0.65,
    val lambda: Double = 0.03,
    val gamma0: Double = 0.05,
    val sdStop: Double = 0.12,
    val coupling: Double = ClinicalConstants.EXPECTED_COUPLING,
    val candidates: Int = 40
) {
    companion object {
        fun hallux(site: ExamSite): QuestPlusConfig {
            require(site == ExamSite.HALLUX_RIGHT || site == ExamSite.HALLUX_LEFT)
            return QuestPlusConfig(
                site = site,
                minTrials = 12,
                maxTrials = 16,
                shamCount = 3,
                priorMeanLogG = log10(0.12)
            )
        }

        fun fingertipDemo(): QuestPlusConfig = QuestPlusConfig(
            site = ExamSite.FINGERTIP_DEMO,
            minTrials = 8,
            maxTrials = 10,
            shamCount = 2,
            priorMeanLogG = log10(0.03)
        )
    }
}

/**
 * FR-03: 60x5 = 300-cell physics-coupled Bayesian QUEST+ engine.
 * Updates on actual IMU-measured g_delivered (never nominal command) and supports zero-allocation update/select.
 */
class QuestPlusEngine(
    private val profile: CalibrationProfile,
    val cfg: QuestPlusConfig = QuestPlusConfig()
) {
    val alphaGrid: DoubleArray = DoubleArray(ALPHA_BINS)
    val betaGrid: DoubleArray = doubleArrayOf(1.5, 2.2, 3.0, 4.0, 5.5)

    private val prior = DoubleArray(GRID_SIZE)
    private val posterior = DoubleArray(GRID_SIZE)
    private val marginalScratch = DoubleArray(ALPHA_BINS)

    val candidateAmps: IntArray
    private val candidateLogG: DoubleArray
    private val candidateCount: Int
    private val psiTable: DoubleArray
    private val psiNegH2Table: DoubleArray

    private val historyLogG = DoubleArray(64)
    private val historyYes = BooleanArray(64)
    private var historyLen: Int = 0

    var currentGamma: Double = cfg.gamma0
        private set

    init {
        val alphaMin = log10(max(1.5 * profile.noiseFloorG.toDouble(), 0.005))
        val alphaMax = log10(max(profile.lutGrms[7].toDouble(), 1.5))
        val step = (alphaMax - alphaMin) / (ALPHA_BINS - 1)
        for (i in 0 until ALPHA_BINS) {
            alphaGrid[i] = alphaMin + i * step
        }

        var sum = 0.0
        val inv2Sig2 = 1.0 / (2.0 * cfg.priorSd * cfg.priorSd)
        for (a in 0 until ALPHA_BINS) {
            val d = alphaGrid[a] - cfg.priorMeanLogG
            val w = exp(-d * d * inv2Sig2)
            for (b in 0 until BETA_BINS) {
                val idx = a * BETA_BINS + b
                prior[idx] = w
                sum += w
            }
        }
        val invSum = 1.0 / sum
        for (i in 0 until GRID_SIZE) {
            prior[i] *= invSum
            posterior[i] = prior[i]
        }

        val d = profile.deadzoneAmpMin.coerceIn(1, 255).toDouble()
        val tempAmps = IntArray(cfg.candidates)
        var uCount = 0
        for (j in 0 until cfg.candidates) {
            val amp = (d * (255.0 / d).pow(j.toDouble() / (cfg.candidates - 1))).roundToInt().coerceIn(d.toInt(), 255)
            if (uCount == 0 || tempAmps[uCount - 1] != amp) {
                tempAmps[uCount] = amp
                uCount++
            }
        }
        candidateCount = uCount
        candidateAmps = IntArray(uCount)
        candidateLogG = DoubleArray(uCount)
        for (j in 0 until uCount) {
            candidateAmps[j] = tempAmps[j]
            val expectedG = max(cfg.coupling * Calibrator.lutAmpToG(profile, tempAmps[j]).toDouble(), 1e-6)
            candidateLogG[j] = log10(expectedG)
        }
        psiTable = DoubleArray(uCount * GRID_SIZE)
        psiNegH2Table = DoubleArray(uCount * GRID_SIZE)
        rebuildPsiTable()
    }

    private fun rebuildPsiTable() {
        var j = 0
        while (j < candidateCount) {
            val x = candidateLogG[j]
            val base = j * GRID_SIZE
            var a = 0
            while (a < ALPHA_BINS) {
                val alpha = alphaGrid[a]
                var b = 0
                while (b < BETA_BINS) {
                    val idx = base + a * BETA_BINS + b
                    val p = psi(x, alpha, betaGrid[b], currentGamma, cfg.lambda)
                    psiTable[idx] = p
                    val negH2 = (if (p > 1e-300) p * ln(p) else 0.0) +
                        (if (1.0 - p > 1e-300) (1.0 - p) * ln(1.0 - p) else 0.0)
                    psiNegH2Table[idx] = negH2
                    b++
                }
                a++
            }
            j++
        }
    }

    fun nextCmdAmp(realTrialNumber: Int): Int {
        if (realTrialNumber <= 1) {
            val warmG = (0.60 * profile.lutGrms[7]).toFloat()
            return Calibrator.lutGToAmp(profile, warmG)
        }
        var bestIdx = 0
        var bestDeltaH = Double.POSITIVE_INFINITY
        var j = 0
        while (j < candidateCount) {
            val base = j * GRID_SIZE
            var pYes = 0.0
            var sumPostNegH2 = 0.0
            var i = 0
            while (i < GRID_SIZE) {
                val post = posterior[i]
                if (post > 1e-300) {
                    pYes += post * psiTable[base + i]
                    sumPostNegH2 += post * psiNegH2Table[base + i]
                }
                i++
            }
            val pNo = 1.0 - pYes
            var deltaH = -sumPostNegH2
            if (pYes > 1e-15) {
                deltaH += pYes * ln(pYes)
            }
            if (pNo > 1e-15) {
                deltaH += pNo * ln(pNo)
            }
            if (deltaH < bestDeltaH - 1e-12) {
                bestDeltaH = deltaH
                bestIdx = j
            }
            j++
        }
        return candidateAmps[bestIdx]
    }

    fun update(measuredDeliveredG: Float, feltYes: Boolean) {
        val x = log10(max(measuredDeliveredG.toDouble(), 1e-6))
        if (historyLen < historyLogG.size) {
            historyLogG[historyLen] = x
            historyYes[historyLen] = feltYes
            historyLen++
        }
        var sum = 0.0
        var a = 0
        while (a < ALPHA_BINS) {
            val alpha = alphaGrid[a]
            var b = 0
            while (b < BETA_BINS) {
                val idx = a * BETA_BINS + b
                val pVal = psi(x, alpha, betaGrid[b], currentGamma, cfg.lambda)
                val like = if (feltYes) pVal else (1.0 - pVal)
                val updated = posterior[idx] * like
                posterior[idx] = updated
                sum += updated
                b++
            }
            a++
        }
        if (sum > 1e-300) {
            val inv = 1.0 / sum
            var i = 0
            while (i < GRID_SIZE) {
                posterior[i] *= inv
                i++
            }
        }
    }

    /** Recomputes gamma and replays stored real-trial likelihoods in log domain. */
    fun onShamFailed(shamFalsePositives: Int, shamTotal: Int) {
        val newGamma = (shamFalsePositives.toDouble() + 0.5) / (shamTotal.toDouble() + 5.0)
        currentGamma = newGamma.coerceIn(0.01, 0.49)
        rebuildPsiTable()

        var maxLog = Double.NEGATIVE_INFINITY
        var a = 0
        while (a < ALPHA_BINS) {
            val alpha = alphaGrid[a]
            var b = 0
            while (b < BETA_BINS) {
                val idx = a * BETA_BINS + b
                var logP = ln(max(prior[idx], 1e-300))
                var t = 0
                while (t < historyLen) {
                    val pVal = psi(historyLogG[t], alpha, betaGrid[b], currentGamma, cfg.lambda)
                    val like = if (historyYes[t]) pVal else (1.0 - pVal)
                    logP += ln(max(like, 1e-300))
                    t++
                }
                posterior[idx] = logP
                if (logP > maxLog) maxLog = logP
                b++
            }
            a++
        }
        var sum = 0.0
        var i = 0
        while (i < GRID_SIZE) {
            val v = exp(posterior[i] - maxLog)
            posterior[i] = v
            sum += v
            i++
        }
        val inv = 1.0 / sum
        i = 0
        while (i < GRID_SIZE) {
            posterior[i] *= inv
            i++
        }
    }

    fun posteriorMeanLogG(): Double {
        var mean = 0.0
        var a = 0
        while (a < ALPHA_BINS) {
            var pA = 0.0
            var b = 0
            while (b < BETA_BINS) {
                pA += posterior[a * BETA_BINS + b]
                b++
            }
            mean += pA * alphaGrid[a]
            a++
        }
        return mean
    }

    fun posteriorSdLogG(): Double {
        val mean = posteriorMeanLogG()
        var varAcc = 0.0
        var a = 0
        while (a < ALPHA_BINS) {
            var pA = 0.0
            var b = 0
            while (b < BETA_BINS) {
                pA += posterior[a * BETA_BINS + b]
                b++
            }
            val d = alphaGrid[a] - mean
            varAcc += pA * d * d
            a++
        }
        return sqrt(max(varAcc, 0.0))
    }

    fun credibleIntervalLogG(out: DoubleArray) {
        var a = 0
        while (a < ALPHA_BINS) {
            var pA = 0.0
            var b = 0
            while (b < BETA_BINS) {
                pA += posterior[a * BETA_BINS + b]
                b++
            }
            marginalScratch[a] = pA
            a++
        }
        out[0] = quantileFromMarginal(0.025)
        out[1] = quantileFromMarginal(0.975)
    }

    private fun quantileFromMarginal(q: Double): Double {
        var cum = 0.0
        var prevCum = 0.0
        for (a in 0 until ALPHA_BINS) {
            cum += marginalScratch[a]
            if (cum >= q) {
                if (a == 0) return alphaGrid[0]
                val span = cum - prevCum
                val frac = if (span > 1e-15) (q - prevCum) / span else 0.0
                return alphaGrid[a - 1] + frac * (alphaGrid[a] - alphaGrid[a - 1])
            }
            prevCum = cum
        }
        return alphaGrid[ALPHA_BINS - 1]
    }

    fun marginalAlpha(out: FloatArray) {
        var a = 0
        while (a < ALPHA_BINS) {
            var pA = 0.0
            var b = 0
            while (b < BETA_BINS) {
                pA += posterior[a * BETA_BINS + b]
                b++
            }
            out[a] = pA.toFloat()
            a++
        }
    }

    fun copyPosteriorSnapshot(out300: DoubleArray) {
        posterior.copyInto(out300)
    }

    fun shouldStop(activeTrials: Int): Boolean {
        if (activeTrials >= cfg.maxTrials) return true
        return activeTrials >= cfg.minTrials && posteriorSdLogG() <= cfg.sdStop
    }

    companion object {
        const val ALPHA_BINS = 60
        const val BETA_BINS = 5
        const val GRID_SIZE = ALPHA_BINS * BETA_BINS

        fun psi(x: Double, alpha: Double, beta: Double, gamma: Double, lambda: Double = 0.03): Double {
            val expArg = 10.0.pow((beta * (x - alpha)).coerceIn(-12.0, 12.0))
            return gamma + (1.0 - gamma - lambda) * (1.0 - exp(-expArg))
        }

        fun gToDisplacementUm(gRms: Float, fEstHz: Float = ClinicalConstants.F_EST_DEFAULT_HZ): Float {
            val aPeak = gRms.toDouble() * ClinicalConstants.G0_MS2 * sqrt(2.0)
            val omega = 2.0 * PI * fEstHz.toDouble()
            return ((aPeak / (omega * omega)) * 1e6).toFloat()
        }

        /** ISO 13091-1 / ISO 2631 acceleration level in dB re 1e-6 m/s^2. */
        fun gToIsoDb(gRms: Float): Float {
            val aRmsMs2 = max(gRms.toDouble() * ClinicalConstants.G0_MS2, 1e-9)
            return (20.0 * log10(aRmsMs2 / 1e-6)).toFloat()
        }

        fun gToProvisionalVeqv(gRms: Float, fEstHz: Float = ClinicalConstants.F_EST_DEFAULT_HZ): Float {
            val dUm = gToDisplacementUm(gRms, fEstHz).toDouble()
            val v = sqrt(max(dUm, 0.0) / ClinicalConstants.K_UM_PER_V2)
            return min(50.0, v).toFloat()
        }
    }
}
