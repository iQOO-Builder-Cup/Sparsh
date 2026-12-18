package com.sparsh.dsp

import com.sparsh.dsp.model.AcousticMaskingState
import com.sparsh.dsp.model.ContactState
import com.sparsh.dsp.model.ExamPosture
import com.sparsh.dsp.model.ExamSite
import com.sparsh.dsp.model.LraDriverMode
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.ReliabilityGrade
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log10

class QuestPlusEngineTest {
    private val profile = RefProfiles.refA()

    @Test
    @DisplayName("UT-QP-01 Physics-coupled update uses measuredDeliveredG not nominal cmd")
    fun utQp01() {
        val eMeas = QuestPlusEngine(profile, QuestPlusConfig.hallux(ExamSite.HALLUX_RIGHT))
        val eNom = QuestPlusEngine(profile, QuestPlusConfig.hallux(ExamSite.HALLUX_RIGHT))
        eMeas.update(0.28f, feltYes = false)
        eNom.update(0.50f, feltYes = false)
        assertTrue(
            eNom.posteriorMeanLogG() > eMeas.posteriorMeanLogG() + 0.01,
            "Nominal 0.50g NO must shift mean higher than measured 0.28g NO"
        )

        val eDirect = QuestPlusEngine(profile, QuestPlusConfig.hallux(ExamSite.HALLUX_RIGHT))
        eDirect.update(0.28f, feltYes = false)
        assertEquals(eDirect.posteriorMeanLogG(), eMeas.posteriorMeanLogG(), 1e-9)
    }

    @Test
    @DisplayName("UT-QP-02 Sham scheduling invariants and honesty scoring")
    fun utQp02() {
        for (seed in 1L..1000L) {
            val sHallux = ShamScheduler(ExamSite.HALLUX_RIGHT, seed)
            assertEquals(3, sHallux.positions.size)
            assertFalse(sHallux.isSham(1))
            assertTrue(sHallux.positions[0] in 3..5)
            assertTrue(sHallux.positions[1] in 7..10)
            assertTrue(sHallux.positions[2] in 11..14)
            assertTrue(sHallux.positions[2] - sHallux.positions[1] >= 2)

            val sFinger = ShamScheduler(ExamSite.FINGERTIP_DEMO, seed)
            assertEquals(2, sFinger.positions.size)
            assertTrue(sFinger.positions[0] in 3..4)
            assertTrue(sFinger.positions[1] in 6..8)
            assertTrue(sFinger.positions[1] - sFinger.positions[0] >= 2)
        }

        val session = SensoryExamSession(profile, ExamSite.HALLUX_RIGHT, 20261217L)
        val snapBefore = DoubleArray(QuestPlusEngine.GRID_SIZE)
        val snapAfter = DoubleArray(QuestPlusEngine.GRID_SIZE)
        var shamSeen = 0
        while (!session.isFinished()) {
            val p = session.nextPresentation()
            val gMeas = if (p.isSham) 0f else (0.75f * Calibrator.lutAmpToG(profile, p.cmdAmp))
            val feat = GuardFeatures().apply { this.gMeas = gMeas; gRef = Calibrator.lutAmpToG(profile, p.cmdAmp); ratio = 0.75f }
            session.onGuardResult(ContactState.OPTIMAL_LIGHT_TOUCH, feat)
            if (p.isSham) {
                shamSeen++
                if (shamSeen == 1) {
                    session.engine.copyPosteriorSnapshot(snapBefore)
                    session.onResponse(feltYes = false, source = "TOUCH", reactionTimeMs = 400L)
                    session.engine.copyPosteriorSnapshot(snapAfter)
                    assertArrayEquals(snapBefore, snapAfter)
                } else {
                    session.onResponse(feltYes = true, source = "TOUCH", reactionTimeMs = 400L)
                }
            } else {
                session.onResponse(feltYes = gMeas >= 0.15f, source = "TOUCH", reactionTimeMs = 450L)
            }
        }
        val res = session.result(acousticMasking = AcousticMaskingState.EARPHONES_ACTIVE)
        assertEquals(3, res.shamTotal)
        assertEquals(2, res.shamFalsePositives)
        assertEquals(33, res.catchHonestyPct)
        assertEquals(ReliabilityGrade.UNRELIABLE_RETEST_ADVISED, res.reliabilityGrade)
        assertEquals(AcousticMaskingState.EARPHONES_ACTIVE, res.acousticMasking)
        assertEquals(ExamPosture.FLOOR_REST_HOME, res.posture)
    }

    @Test
    @DisplayName("UT-QP-03 Psychometric Weibull reference points")
    fun utQp03() {
        assertEquals(0.2543544, QuestPlusEngine.psi(-1.1, -0.9, 3.0, 0.05), 1e-6)
        assertEquals(0.6315509, QuestPlusEngine.psi(-0.9, -0.9, 3.0, 0.05), 1e-6)
        assertEquals(0.9528276, QuestPlusEngine.psi(-0.7, -0.9, 3.0, 0.05), 1e-6)
    }

    @Test
    @DisplayName("UT-QP-04 and UT-QP-05 Three-cell Bayes update and entropy selection")
    fun utQp04And05() {
        val alphas = doubleArrayOf(-1.4, -0.9, -0.4)
        val prior = doubleArrayOf(0.25, 0.50, 0.25)
        val psiVals = DoubleArray(3) { QuestPlusEngine.psi(-0.9, alphas[it], 3.0, 0.05) }
        var pYes = 0.0
        for (i in 0 until 3) pYes += prior[i] * psiVals[i]
        assertEquals(0.57793, pYes, 1e-4)
        assertEquals(0.41960, prior[0] * psiVals[0] / pYes, 1e-4)
        assertEquals(0.54639, prior[1] * psiVals[1] / pYes, 1e-4)
        assertEquals(0.03402, prior[2] * psiVals[2] / pYes, 1e-4)

        val cands = doubleArrayOf(-1.40, -1.15, -0.90, -0.65, -0.40)
        var bestX = 0.0
        var bestH = Double.POSITIVE_INFINITY
        for (x in cands) {
            var py = 0.0
            val pPostY = DoubleArray(3)
            val pPostN = DoubleArray(3)
            for (i in 0 until 3) {
                val p = QuestPlusEngine.psi(x, alphas[i], 3.0, 0.05)
                pPostY[i] = prior[i] * p
                pPostN[i] = prior[i] * (1.0 - p)
                py += pPostY[i]
            }
            val pn = 1.0 - py
            var hy = 0.0; var hn = 0.0
            for (i in 0 until 3) {
                val qy = pPostY[i] / py; if (qy > 0) hy -= qy * (ln(qy) / ln(2.0))
                val qn = pPostN[i] / pn; if (qn > 0) hn -= qn * (ln(qn) / ln(2.0))
            }
            val eh = py * hy + pn * hn
            if (eh < bestH) {
                bestH = eh; bestX = x
            }
        }
        assertEquals(-1.15, bestX, 1e-6)
        assertEquals(1.05173, bestH, 1e-4)
    }

    @Test
    @DisplayName("UT-QP-06 Grid bounds, prior sum, and marginal distribution")
    fun utQp06() {
        val engine = QuestPlusEngine(profile, QuestPlusConfig.hallux(ExamSite.HALLUX_RIGHT))
        assertEquals(60, engine.alphaGrid.size)
        assertEquals(5, engine.betaGrid.size)
        assertEquals(log10(0.005), engine.alphaGrid[0], 1e-6)
        assertEquals(log10(1.5), engine.alphaGrid[59], 1e-6)
        val marg = FloatArray(60)
        engine.marginalAlpha(marg)
        var sum = 0.0
        for (v in marg) {
            assertTrue(v >= 0f)
            sum += v
        }
        assertEquals(1.0, sum, 1e-5)
    }

    @Test
    @DisplayName("UT-QP-07 Stopping rules and two-timeout pause")
    fun utQp07() {
        val session = SensoryExamSession(profile, ExamSite.HALLUX_RIGHT, 99L)
        assertFalse(session.engine.shouldStop(11))
        assertTrue(session.engine.shouldStop(16))

        session.nextPresentation()
        session.onTimeout()
        assertFalse(session.pausedForTimeout)
        session.nextPresentation()
        session.onTimeout()
        assertTrue(session.pausedForTimeout)
        session.resumeFromPause()
        assertFalse(session.pausedForTimeout)
    }

    @Test
    @DisplayName("UT-QP-08 Guess-rate replay exact parity")
    fun utQp08() {
        val e1 = QuestPlusEngine(profile, QuestPlusConfig.hallux(ExamSite.HALLUX_RIGHT))
        e1.update(0.20f, true)
        e1.update(0.08f, false)
        e1.update(0.14f, true)
        e1.onShamFailed(shamFalsePositives = 2, shamTotal = 3)
        assertEquals(0.3125, e1.currentGamma, 1e-6)

        val e2 = QuestPlusEngine(profile, QuestPlusConfig.hallux(ExamSite.HALLUX_RIGHT).copy(gamma0 = 0.3125))
        e2.update(0.20f, true)
        e2.update(0.08f, false)
        e2.update(0.14f, true)
        assertEquals(e2.posteriorMeanLogG(), e1.posteriorMeanLogG(), 1e-9)
        assertEquals(e2.posteriorSdLogG(), e1.posteriorSdLogG(), 1e-9)
    }

    @Test
    @DisplayName("UT-QP-09 Displacement, ISO dB, provisional V-eqv mapping, and aboveDeviceRange")
    fun utQp09() {
        assertEquals(1.301f, QuestPlusEngine.gToDisplacementUm(0.12f, 180f), 0.01f)
        assertEquals(11.29f, QuestPlusEngine.gToProvisionalVeqv(0.12f, 180f), 0.05f)
        assertEquals(15.00f, QuestPlusEngine.gToProvisionalVeqv(0.2117f, 180f), 0.05f)
        assertEquals(25.00f, QuestPlusEngine.gToProvisionalVeqv(0.5880f, 180f), 0.05f)
        assertEquals(120.0f, QuestPlusEngine.gToIsoDb(1.0f / 9.80665f), 0.05f)

        val session = SensoryExamSession(profile, ExamSite.HALLUX_RIGHT, 123L)
        while (!session.isFinished()) {
            val p = session.nextPresentation()
            val gMeas = if (p.isSham) 0f else (0.75f * Calibrator.lutAmpToG(profile, p.cmdAmp))
            session.onGuardResult(ContactState.OPTIMAL_LIGHT_TOUCH, GuardFeatures().apply { this.gMeas = gMeas; gRef = Calibrator.lutAmpToG(profile, p.cmdAmp); ratio = 0.75f })
            session.onResponse(feltYes = false, source = "TOUCH", reactionTimeMs = 500L)
        }
        val res = session.result()
        assertTrue(res.aboveDeviceRange)
        assertTrue(res.provisionalVeqv >= 25f)
        assertTrue(res.isoDb > 120f)
    }

    @Test
    @DisplayName("UT-QP-10 Warm-up amplitude = 185 on REF_A and candidates in [45, 255]")
    fun utQp10() {
        val engine = QuestPlusEngine(profile, QuestPlusConfig.hallux(ExamSite.HALLUX_RIGHT))
        assertEquals(185, engine.nextCmdAmp(1))
        for (a in engine.candidateAmps) {
            assertTrue(a in 45..255)
        }
    }

    @Test
    @Tag("slow")
    @DisplayName("MC-QP-01..05 1,000-patient Monte Carlo psychophysics verification")
    fun mcQpSuite() {
        val rng = java.util.Random(20261217L)
        val strongRaw = floatArrayOf(0f, 0.001f, 0.03f, 0.14f, 0.30f, 0.55f, 0.85f, 1.20f)
        val strongProf = (Calibrator().buildProfileFromRaw(strongRaw, 0.0012f, 400f, 0.01f, 170f, "Strong", 36, LraDriverMode.API_36_ENVELOPE, 180f, 1000L) as Outcome.Ok).value

        val errors = DoubleArray(1000)
        var totalPres = 0
        var honestFlagged = 0
        var tp = 0; var fp = 0; var tn = 0; var fn = 0
        for (i in 0 until 1000) {
            val trueLogG = -1.6 + rng.nextDouble() * 1.4
            val trueG = Math.pow(10.0, trueLogG).toFloat()
            val trueV = QuestPlusEngine.gToProvisionalVeqv(trueG, 180f)
            val session = SensoryExamSession(strongProf, ExamSite.HALLUX_RIGHT, 10_000L + i)
            while (!session.isFinished()) {
                val p = session.nextPresentation()
                val coupling = 0.75 * (0.80 + 0.40 * rng.nextDouble())
                val gMeas = if (p.isSham) 0f else (coupling * Calibrator.lutAmpToG(strongProf, p.cmdAmp)).toFloat()
                session.onGuardResult(ContactState.OPTIMAL_LIGHT_TOUCH, GuardFeatures().apply { this.gMeas = gMeas; gRef = Calibrator.lutAmpToG(strongProf, p.cmdAmp); ratio = coupling.toFloat() })
                val probYes = if (p.isSham) 0.02 else QuestPlusEngine.psi(log10(gMeas.toDouble().coerceAtLeast(1e-6)), trueLogG, 3.0, 0.02)
                session.onResponse(rng.nextDouble() < probYes, "TOUCH", 450L)
            }
            val r = session.result()
            errors[i] = abs(log10(r.thresholdGrms.toDouble()) - trueLogG)
            totalPres += r.activeTrialsCount
            if (r.reliabilityGrade == ReliabilityGrade.UNRELIABLE_RETEST_ADVISED) honestFlagged++

            val trueHigh = trueV >= 25.0f
            val predHigh = r.provisionalVeqv >= 25.0f || r.aboveDeviceRange
            when {
                trueHigh && predHigh -> tp++
                !trueHigh && predHigh -> fp++
                !trueHigh && !predHigh -> tn++
                trueHigh && !predHigh -> fn++
            }
        }
        PrimitiveSort.insertionSort(errors, errors.size)
        val medErr = PrimitiveSort.percentileSorted(errors, errors.size, 0.50)
        val p90Err = PrimitiveSort.percentileSorted(errors, errors.size, 0.90)
        val meanTrials = totalPres / 1000.0
        assertTrue(medErr <= 0.06, "MC-QP-01 median err $medErr > 0.06")
        assertTrue(p90Err <= 0.20, "MC-QP-01 p90 err $p90Err > 0.20")
        assertTrue(meanTrials <= 16.0, "MC-QP-01 mean trials $meanTrials > 16")
        assertTrue(honestFlagged / 1000.0 <= 0.08, "MC-QP-05 honest false-flag ${honestFlagged / 10.0}% > 8%")

        var guessersFlagged = 0
        for (i in 0 until 200) {
            val session = SensoryExamSession(strongProf, ExamSite.HALLUX_RIGHT, 50_000L + i)
            while (!session.isFinished()) {
                val p = session.nextPresentation()
                val gMeas = if (p.isSham) 0f else (0.75f * Calibrator.lutAmpToG(strongProf, p.cmdAmp))
                session.onGuardResult(ContactState.OPTIMAL_LIGHT_TOUCH, GuardFeatures().apply { this.gMeas = gMeas; gRef = Calibrator.lutAmpToG(strongProf, p.cmdAmp); ratio = 0.75f })
                val yes = if (p.isSham) rng.nextDouble() < 0.70 else rng.nextDouble() < 0.75
                session.onResponse(yes, "TOUCH", 300L)
            }
            if (session.result().reliabilityGrade == ReliabilityGrade.UNRELIABLE_RETEST_ADVISED) guessersFlagged++
        }
        assertTrue(guessersFlagged / 200.0 >= 0.95, "MC-QP-01 guessers flagged ${guessersFlagged / 2.0}% < 95%")

        var biasCoupled = 0.0; var biasNominal = 0.0
        val trueLog = log10(0.15)
        for (i in 0 until 100) {
            val eC = QuestPlusEngine(strongProf, QuestPlusConfig.hallux(ExamSite.HALLUX_RIGHT))
            val eN = QuestPlusEngine(strongProf, QuestPlusConfig.hallux(ExamSite.HALLUX_RIGHT))
            for (t in 1..14) {
                val ampC = eC.nextCmdAmp(t)
                val gRealC = 0.50f * Calibrator.lutAmpToG(strongProf, ampC)
                val yesC = rng.nextDouble() < QuestPlusEngine.psi(log10(gRealC.toDouble()), trueLog, 3.0, 0.03)
                eC.update(gRealC, yesC)

                val ampN = eN.nextCmdAmp(t)
                val gNomN = Calibrator.lutAmpToG(strongProf, ampN)
                val gRealN = 0.50f * gNomN
                val yesN = rng.nextDouble() < QuestPlusEngine.psi(log10(gRealN.toDouble()), trueLog, 3.0, 0.03)
                eN.update(0.75f * gNomN, yesN)
            }
            biasCoupled += eC.posteriorMeanLogG() - trueLog
            biasNominal += eN.posteriorMeanLogG() - trueLog
        }
        biasCoupled /= 100.0; biasNominal /= 100.0
        assertTrue(abs(biasCoupled) <= 0.05, "MC-QP-02 coupled bias $biasCoupled")
        assertTrue(abs(biasNominal) - abs(biasCoupled) >= 0.10, "MC-QP-02 benefit too small")

        var fingerOk = 0
        for (i in 0 until 100) {
            val session = SensoryExamSession(profile, ExamSite.FINGERTIP_DEMO, 90_000L + i)
            while (!session.isFinished()) {
                val p = session.nextPresentation()
                val gMeas = if (p.isSham) 0f else (0.75f * Calibrator.lutAmpToG(profile, p.cmdAmp))
                session.onGuardResult(ContactState.OPTIMAL_LIGHT_TOUCH, GuardFeatures().apply { this.gMeas = gMeas; gRef = Calibrator.lutAmpToG(profile, p.cmdAmp); ratio = 0.75f })
                val yes = if (p.isSham) false else rng.nextDouble() < QuestPlusEngine.psi(log10(gMeas.toDouble().coerceAtLeast(1e-6)), log10(0.064), 3.0, 0.02)
                session.onResponse(yes, "VOL_KEY", 400L)
            }
            if (session.trials.count { it.accepted } <= 12) fingerOk++
        }
        assertTrue(fingerOk >= 95, "MC-QP-03 fingertip converged=$fingerOk/100")

        var insensateOk = 0
        for (i in 0 until 50) {
            val session = SensoryExamSession(profile, ExamSite.HALLUX_RIGHT, 110_000L + i)
            while (!session.isFinished()) {
                val p = session.nextPresentation()
                val gMeas = if (p.isSham) 0f else (0.75f * Calibrator.lutAmpToG(profile, p.cmdAmp))
                session.onGuardResult(ContactState.OPTIMAL_LIGHT_TOUCH, GuardFeatures().apply { this.gMeas = gMeas; gRef = Calibrator.lutAmpToG(profile, p.cmdAmp); ratio = 0.75f })
                session.onResponse(false, "TOUCH", 500L)
            }
            val r = session.result()
            if (r.provisionalVeqv >= 25f || r.aboveDeviceRange) insensateOk++
        }
        assertEquals(50, insensateOk)

        val sens = if (tp + fn > 0) tp.toDouble() / (tp + fn) else 1.0
        val spec = if (tn + fp > 0) tn.toDouble() / (tn + fp) else 1.0
        val reportDir = File("build/reports").apply { mkdirs() }
        File(reportDir, "mc_report.json").writeText(
            String.format(
                Locale.US,
                """{"seed":20261217,"n_honest":1000,"median_abs_err_log10g":%.4f,"p90_abs_err_log10g":%.4f,"mean_real_trials":%.2f,"honest_false_flag_rate":%.4f,"guessers_flagged_rate":%.4f,"coupled_bias":%.4f,"nominal_bias":%.4f,"fingertip_converged_pct":%d,"insensate_detected":%d,"cutoff_25veqv":{"tp":%d,"fp":%d,"tn":%d,"fn":%d,"sensitivity":%.4f,"specificity":%.4f}}""",
                medErr, p90Err, meanTrials, honestFlagged / 1000.0, guessersFlagged / 200.0,
                biasCoupled, biasNominal, fingerOk, insensateOk, tp, fp, tn, fn, sens, spec
            )
        )
    }
}
