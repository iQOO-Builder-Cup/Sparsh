package com.sparsh.dsp

import com.sparsh.dsp.model.ClinicalConstants
import com.sparsh.dsp.model.DnsSymptoms
import com.sparsh.dsp.model.ExamSite
import com.sparsh.dsp.model.FusionInputs
import com.sparsh.dsp.model.IdrsBand
import com.sparsh.dsp.model.IwgdfScreeningTier
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.ReliabilityGrade
import com.sparsh.dsp.model.RombergPhaseMetrics
import com.sparsh.dsp.model.RombergResult
import com.sparsh.dsp.model.ScreeningReport
import com.sparsh.dsp.model.SensoryExamResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.lang.management.ManagementFactory
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class RombergAndFusionTest {

    // ---- UT-RB-01..08 ----

    @Test
    @DisplayName("UT-RB-01 Static 35-deg tilt yields ~0 sway; 1 Hz quadrature ellipse matches analytic")
    fun utRb01() {
        val engine = RombergEngine()
        val n = 700
        val apZero = DoubleArray(n) { 35.0 }
        val mlZero = DoubleArray(n) { 0.0 }
        val rZero = engine.analyzeAngles(apZero, mlZero, n)
        assertEquals(0.0f, rZero.ellipseArea95Deg2, 0.02f)
        assertEquals(0.0f, rZero.pathVelocityDegPerSec, 0.01f)

        // Verify live relative sway centers at (0, 0) even with tilted baseline posture
        engine.reset(2.2f, 9.3f, 1.5f)
        val rel = FloatArray(2)
        engine.currentRelativeApMlDeg(rel)
        assertEquals(0.0f, rel[0], 0.5f)
        assertEquals(0.0f, rel[1], 0.5f)

        val apSin = DoubleArray(n) { 2.0 * sin(2.0 * PI * 1.0 * it / 50.0) }
        val mlCos = DoubleArray(n) { 1.0 * cos(2.0 * PI * 1.0 * it / 50.0) }
        val rSin = engine.analyzeAngles(apSin, mlCos, n)
        assertEquals(18.821f, rSin.ellipseArea95Deg2, 1.2f)
        assertTrue(rSin.psdProprioceptivePct >= 99.0f, "got ${rSin.psdProprioceptivePct}")
    }

    @Test
    @DisplayName("UT-RB-02 Ellipse from covariance")
    fun utRb02() {
        val e = RombergEngine.ellipseFromCovariance(2.0, 0.5, 0.6)
        assertEquals(15.057, e.area95, 0.01)
        assertEquals(3.639, e.semiMajor, 0.01)
        assertEquals(1.317, e.semiMinor, 0.01)
        assertEquals(19.33, e.angleDeg, 0.05)
        assertEquals(31, RombergEngine.stabilityScore(e.area95, 2.0))
    }

    @Test
    @DisplayName("UT-RB-03 Path velocity for 1 Hz quadrature ellipse")
    fun utRb03() {
        val engine = RombergEngine()
        val n = 700
        val ap = DoubleArray(n) { 2.0 * sin(2.0 * PI * 1.0 * it / 50.0) }
        val ml = DoubleArray(n) { 1.0 * cos(2.0 * PI * 1.0 * it / 50.0) }
        val r = engine.analyzeAngles(ap, ml, n)
        assertEquals(9.71f, r.pathVelocityDegPerSec, 0.3f)
    }

    @Test
    @DisplayName("UT-RB-04 Three PSD bands, paired EO/EC Romberg Ratio, and zero-signal guard")
    fun utRb04() {
        val engine = RombergEngine()
        val n = 700
        val zeros = DoubleArray(n)
        val r0 = engine.analyzeAngles(zeros, zeros, n)
        assertEquals(0f, r0.psdVisualPct)
        assertEquals(0f, r0.psdProprioceptivePct)
        assertEquals(0f, r0.psdTremorPct)

        val rVis = engine.analyzeAngles(DoubleArray(n) { sin(2.0 * PI * 0.25 * it / 50.0) }, zeros, n)
        assertTrue(rVis.psdVisualPct >= 90f)
        val rProp = engine.analyzeAngles(DoubleArray(n) { sin(2.0 * PI * 1.0 * it / 50.0) }, zeros, n)
        assertTrue(rProp.psdProprioceptivePct >= 95f)
        val rTrem = engine.analyzeAngles(DoubleArray(n) { sin(2.0 * PI * 3.5 * it / 50.0) }, zeros, n)
        assertTrue(rTrem.psdTremorPct >= 95f)
        assertEquals(100f, rTrem.psdVisualPct + rTrem.psdProprioceptivePct + rTrem.psdTremorPct, 0.1f)

        // Paired EO + EC Romberg Ratio check (2D ellipse: 2x amplitude => 2x RMS sway, 4x area)
        val eo = engine.analyzeAngles(
            DoubleArray(n) { 0.5 * sin(2.0 * PI * 0.8 * it / 50.0) },
            DoubleArray(n) { 0.25 * cos(2.0 * PI * 0.8 * it / 50.0) },
            n
        )
        val ec = engine.analyzeAngles(
            DoubleArray(n) { 1.0 * sin(2.0 * PI * 0.8 * it / 50.0) },
            DoubleArray(n) { 0.5 * cos(2.0 * PI * 0.8 * it / 50.0) },
            n
        )
        val paired = RombergEngine.pairedResult(eo, ec)
        assertEquals(2.0f, paired.rombergRatio!!, 0.05f)
        assertEquals(4.0f, paired.areaRatio!!, 0.15f)
    }

    @Test
    @DisplayName("UT-RB-05 Stability score anchors")
    fun utRb05() {
        assertEquals(93, RombergEngine.stabilityScore(1.0, 1.5))
        assertEquals(83, RombergEngine.stabilityScore(2.0, 2.0))
        assertEquals(68, RombergEngine.stabilityScore(4.0, 2.0))
        assertEquals(56, RombergEngine.stabilityScore(6.0, 2.0))
        assertEquals(39, RombergEngine.stabilityScore(10.0, 4.0))
        assertEquals(72, RombergEngine.stabilityScore(1.0, 6.0))
    }

    @Test
    @DisplayName("UT-RB-06 50 Hz resampling preserves 1 Hz sine amplitude within 1%")
    fun utRb06() {
        val fs = 416.67
        val n = (15.0 * fs).toInt()
        val tNs = LongArray(n) { (it * 1e9 / fs).toLong() }
        val sig = FloatArray(n) { sin(2.0 * PI * 1.0 * it / fs).toFloat() }
        val out = FloatArray(750)
        Resampler.linearResample(tNs, sig, n, 0L, 1e9 / 50.0, out, 750)
        var maxV = 0f
        for (v in out) if (kotlin.math.abs(v) > maxV) maxV = kotlin.math.abs(v)
        assertEquals(1.0f, maxV, 0.01f)
    }

    @Test
    @DisplayName("UT-RB-07 Stumble abort above 25 deg and accel spike > 2.5 m/s^2")
    fun utRb07() {
        val ringTilt = ImuRing(4096)
        val dtNs = 10_000_000L
        val startNs = 1_000_000_000L
        for (i in 0 until 1600) {
            val tiltRad = if (i < 500) 0.0 else (30.0 * PI / 180.0)
            val ay = (ClinicalConstants.G0_MS2 * cos(tiltRad)).toFloat()
            val az = (ClinicalConstants.G0_MS2 * sin(tiltRad)).toFloat()
            val gx = if (i == 500) (30.0 * PI / 180.0 / 0.01).toFloat() else 0f
            ringTilt.push(startNs + i * dtNs, 0f, ay, az, gx, 0f, 0f)
        }
        val resTilt = RombergEngine().analyze(ringTilt, startNs)
        assertTrue(resTilt is Outcome.Retry && resTilt.code == "ROMBERG_MOVEMENT_TOO_LARGE")

        val ringSpike = ImuRing(4096)
        for (i in 0 until 1600) {
            val ay = if (i in 500..505) (ClinicalConstants.G0_MS2 + 3.2).toFloat() else ClinicalConstants.G0_MS2.toFloat()
            ringSpike.push(startNs + i * dtNs, 0f, ay, 0f, 0f, 0f, 0f)
        }
        val resSpike = RombergEngine().analyze(ringSpike, startNs)
        assertTrue(resSpike is Outcome.Retry && resSpike.code == "ROMBERG_MOVEMENT_TOO_LARGE")
    }

    @Test
    @DisplayName("UT-RB-08 Madgwick single step match")
    fun utRb08() {
        val engine = RombergEngine()
        engine.setQuaternion(0.70710678, 0.70710678, 0.0, 0.0)
        engine.step(0f, 9.75f, 0.85f, 0.02f, 0f, 0.01f, 0.02f)
        assertEquals(0.707367, engine.q0, 5e-5)
        assertEquals(0.706847, engine.q1, 5e-5)
        assertEquals(-0.000071, engine.q2, 5e-5)
        assertEquals(0.000071, engine.q3, 5e-5)
        val norm = sqrt(engine.q0 * engine.q0 + engine.q1 * engine.q1 + engine.q2 * engine.q2 + engine.q3 * engine.q3)
        assertEquals(1.0, norm, 1e-9)
    }

    @Test
    @DisplayName("UT-RB-09 Inverted phone orientation (vy < 0) avoids 360-deg atan2 wraparound spike")
    fun utRb09InvertedNoWrapSpike() {
        val ring = ImuRing(4096)
        val dtNs = 10_000_000L
        val startNs = 1_000_000_000L
        for (i in 0 until 1600) {
            val swayRad = 0.5 * PI / 180.0 * sin(2.0 * PI * 0.5 * (i * 0.01))
            val ay = (-ClinicalConstants.G0_MS2 * cos(swayRad)).toFloat()
            val az = (ClinicalConstants.G0_MS2 * sin(swayRad)).toFloat()
            val gx = (0.5 * PI / 180.0 * 2.0 * PI * 0.5 * cos(2.0 * PI * 0.5 * (i * 0.01))).toFloat()
            ring.push(startNs + i * dtNs, 0f, ay, az, gx, 0f, 0f)
        }
        val res = RombergEngine().analyzePhase(ring, startNs)
        assertTrue(res is Outcome.Ok, "expected Ok, got $res")
        val m = (res as Outcome.Ok).value
        assertTrue(m.rmsSwayDeg < 5.0f, "wraparound spike detected: rms=${m.rmsSwayDeg}")
        assertTrue(m.ellipseArea95Deg2 < 10.0f, "wraparound spike detected: area=${m.ellipseArea95Deg2}")
    }

    @Test
    @DisplayName("UT-RB-10 Tilted (60-deg viewing angle) and flat phone accurately measure 2-deg sway without 1/vy blow-up")
    fun utRb10OrientationInvariantSway() {
        val engine = RombergEngine()
        val rel = FloatArray(2)

        // 1. Phone tilted back 60 deg (watching screen while standing: vy = 0.5g, vz = 0.866g)
        val baseTilt = 60.0 * PI / 180.0
        engine.reset(0f, (ClinicalConstants.G0_MS2 * cos(baseTilt)).toFloat(), (ClinicalConstants.G0_MS2 * sin(baseTilt)).toFloat())
        engine.currentRelativeApMlDeg(rel)
        assertEquals(0.0f, rel[0], 0.05f)
        assertEquals(0.0f, rel[1], 0.05f)

        // Pure 2.0-deg ML roll at 60-deg viewing angle -> must read ~2.0 deg ML and ~0.0 deg AP (not 4.0 deg!)
        val ringTilted = ImuRing(4096)
        val dtNs = 10_000_000L
        val startNs = 1_000_000_000L
        val swayAmpRad = 2.0 * PI / 180.0
        for (i in 0 until 1600) {
            val t = i * 0.01
            val mlRad = if (i < 100) 0.0 else swayAmpRad * sin(2.0 * PI * 0.5 * t)
            val dMlDt = if (i < 100) 0.0 else swayAmpRad * 2.0 * PI * 0.5 * cos(2.0 * PI * 0.5 * t)
            val ax = (ClinicalConstants.G0_MS2 * sin(mlRad)).toFloat()
            val ay = (ClinicalConstants.G0_MS2 * cos(mlRad) * cos(baseTilt)).toFloat()
            val az = (ClinicalConstants.G0_MS2 * cos(mlRad) * sin(baseTilt)).toFloat()
            // Rotation around world-forward axis in body frame when tilted by baseTilt
            val gy = (-dMlDt * sin(baseTilt)).toFloat()
            val gz = (dMlDt * cos(baseTilt)).toFloat()
            ringTilted.push(startNs + i * dtNs, ax, ay, az, 0f, gy, gz)
        }
        val resTilted = engine.analyzePhase(ringTilted, startNs)
        assertTrue(resTilted is Outcome.Ok, "expected Ok, got $resTilted")
        val mTilted = (resTilted as Outcome.Ok).value
        // RMS of 2.0 deg sine is 2.0 / sqrt(2) = 1.414 deg (old atan2(vx, vy) blew this up to ~2.83 deg!)
        assertEquals(1.414f, mTilted.rmsSwayDeg, 0.25f)

        // 2. Phone held completely flat (vy = 0, vz = +g): static rest must report ~0 deg, zero singularity
        val ringFlat = ImuRing(4096)
        for (i in 0 until 1600) {
            ringFlat.push(startNs + i * dtNs, 0.01f * sin(i * 0.1).toFloat(), 0f, ClinicalConstants.G0_MS2.toFloat(), 0f, 0f, 0f)
        }
        val resFlat = RombergEngine().analyzePhase(ringFlat, startNs)
        assertTrue(resFlat is Outcome.Ok, "expected Ok on flat phone, got $resFlat")
        assertTrue((resFlat as Outcome.Ok).value.rmsSwayDeg < 0.25f, "flat phone singularity detected")
    }

    // ---- UT-IDRS-01..08 & DNS ----

    @Test
    @DisplayName("UT-IDRS-01..08 Exhaustive 108-combination IDRS, sex/inch cutoffs, DNS override, and validator")
    fun utIdrsSuite() {
        assertEquals(0, IdrsCalculator.score(25, "M", 80f, 0, 0))
        assertEquals(100, IdrsCalculator.score(55, "M", 105f, 30, 20))

        val counts = IntArray(11)
        var low = 0; var mod = 0; var high = 0
        for (age in intArrayOf(25, 40, 55)) {
            for (waist in floatArrayOf(75f, 92f, 105f)) {
                for (act in intArrayOf(0, 10, 20, 30)) {
                    for (fam in intArrayOf(0, 10, 20)) {
                        val s = IdrsCalculator.score(age, "M", waist, act, fam)
                        counts[s / 10]++
                        when (IdrsCalculator.band(s)) {
                            IdrsBand.LOW -> low++
                            IdrsBand.MODERATE -> mod++
                            IdrsBand.HIGH -> high++
                        }
                    }
                }
            }
        }
        assertTrue(counts.contentEquals(intArrayOf(1, 3, 7, 12, 17, 20, 19, 15, 9, 4, 1)))
        assertEquals(11, low); assertEquals(49, mod); assertEquals(48, high)

        assertEquals(0, IdrsCalculator.agePoints(34))
        assertEquals(20, IdrsCalculator.agePoints(35))
        assertEquals(20, IdrsCalculator.agePoints(49))
        assertEquals(30, IdrsCalculator.agePoints(50))

        assertEquals(10, IdrsCalculator.waistPoints("F", 85f))
        assertEquals(0, IdrsCalculator.waistPoints("M", 85f))
        assertEquals(10, IdrsCalculator.waistPoints("F", IdrsCalculator.inchesToCm(31.5f)))
        assertEquals(0, IdrsCalculator.waistPoints("F", IdrsCalculator.inchesToCm(31.4f)))

        assertThrows(IllegalArgumentException::class.java) { IdrsCalculator.score(40, "M", 90f, 15, 0) }
        assertThrows(IllegalArgumentException::class.java) { IdrsCalculator.score(40, "M", 90f, 0, 5) }

        assertEquals(IdrsBand.LOW, IdrsCalculator.band(20))
        assertEquals(IdrsBand.MODERATE, IdrsCalculator.band(30))
        assertEquals(IdrsBand.MODERATE, IdrsCalculator.band(50))
        assertEquals(IdrsBand.HIGH, IdrsCalculator.band(60))

        assertTrue(ProfileValidator.validate(RefProfiles.rameshProfile()).isEmpty())
        val bad = RefProfiles.rameshProfile().copy(ageYears = 17, waistCm = 250f, sex = "X", displayName = "")
        val errs = ProfileValidator.validate(bad)
        assertTrue(errs.containsAll(listOf("INVALID_AGE", "INVALID_WAIST", "INVALID_SEX", "INVALID_NAME")))

        assertFalse(DnsSymptomChecker.hasAnyActiveSymptom(DnsSymptoms()))
        assertTrue(DnsSymptomChecker.hasAnyActiveSymptom(DnsSymptoms(hasTingling = true)))
        val round = DnsSymptomChecker.fromCsv(DnsSymptomChecker.toCsv(DnsSymptoms(hasNumbness = true, hasActiveFootSore = true)))
        assertEquals(DnsSymptoms(hasNumbness = true, hasActiveFootSore = true), round)
    }

    // ---- UT-FUS-01..10 & UT-QR-01..04 ----

    @Test
    @DisplayName("UT-FUS-01..08 Complete 32-row IWGDF truth table and all 6 deterministic flags")
    fun utFusSuite() {
        var c0 = 0; var c1 = 0; var c2 = 0; var c3 = 0
        for (mask in 0 until 32) {
            val l = (mask and 16) != 0
            val p = (mask and 8) != 0
            val d = (mask and 4) != 0
            val u = (mask and 2) != 0
            val e = (mask and 1) != 0
            when (ClinicalFusion.tier(l, p, d, u, e)) {
                IwgdfScreeningTier.TIER_0_VERY_LOW -> c0++
                IwgdfScreeningTier.TIER_1_LOW -> c1++
                IwgdfScreeningTier.TIER_2_MODERATE -> c2++
                IwgdfScreeningTier.TIER_3_HIGH -> c3++
            }
        }
        assertEquals(8, c0); assertEquals(2, c1); assertEquals(4, c2); assertEquals(18, c3)

        val baseSens = SensoryExamResult(
            ExamSite.HALLUX_RIGHT, 0.2f, 2f, 125.9f, 14f, 12f, 16f, 12, 0, 3, 0, 100, ReliabilityGrade.RELIABLE, 30f, false, 180f, false
        )
        val ecGoodStabBadRatio = RombergPhaseMetrics(14f, 50f, 1.1f, 3f, 1f, 0.5f, 0f, 1.5f, 30f, 60f, 10f, 75)
        val highRisk = FusionInputs(
            profile = RefProfiles.rameshProfile(knownDiabetic = false, dnsSymptoms = DnsSymptoms(hasNumbness = true)),
            sensory = baseSens.copy(shamFalsePositives = 1, catchHonestyPct = 67, reliabilityGrade = ReliabilityGrade.UNRELIABLE_RETEST_ADVISED, aboveDeviceRange = true),
            romberg = RombergResult(eyesOpen = ecGoodStabBadRatio.copy(rmsSwayDeg = 0.5f), eyesClosed = ecGoodStabBadRatio, rombergRatio = 2.2f, areaRatio = 2.5f),
            priorExams = emptyList(),
            nowMs = 1797483600000L
        )
        val core = ClinicalFusion.evaluate(highRisk)
        assertFalse(core.lopsProxy) // unreliable test does not trigger lopsProxy
        assertTrue(
            core.discordanceFlags.containsAll(
                listOf(
                    ClinicalFusion.FLAG_BALANCE_WITHOUT_SENSORY_LOSS,
                    ClinicalFusion.FLAG_HIGH_IDRS_UNDIAGNOSED,
                    ClinicalFusion.FLAG_LOW_CATCH_HONESTY,
                    ClinicalFusion.FLAG_OVER_CEILING_ELEVATED_RISK,
                    ClinicalFusion.FLAG_SYMPTOM_OVERRIDE_REVIEW
                )
            )
        )
        assertEquals(core.discordanceFlags.sorted(), core.discordanceFlags)

        // Reliable OVER_CEILING with deviceMaxVeqv >= 15 triggers lopsProxy + TIER_1_LOW
        val reliableCeiling = highRisk.copy(
            profile = RefProfiles.rameshProfile(knownDiabetic = true),
            sensory = baseSens.copy(provisionalVeqv = 18f, aboveDeviceRange = true, deviceMaxVeqv = 20f)
        )
        val ceilCore = ClinicalFusion.evaluate(reliableCeiling)
        assertTrue(ceilCore.lopsProxy)
        assertEquals(IwgdfScreeningTier.TIER_1_LOW, ceilCore.iwgdfTier)
        assertTrue(ClinicalFusion.FLAG_OVER_CEILING_ELEVATED_RISK in ceilCore.discordanceFlags)

        // Fingertip demo is NEVER lopsProxy
        val fingerCore = ClinicalFusion.evaluate(highRisk.copy(sensory = baseSens.copy(site = ExamSite.FINGERTIP_DEMO, provisionalVeqv = 30f)))
        assertFalse(fingerCore.lopsProxy)

        // INCOMPLETE sensory (e.g. ERM guard balance-only screening) must NOT emit BALANCE_WITHOUT_SENSORY_LOSS
        val incompleteSensCore = ClinicalFusion.evaluate(
            highRisk.copy(sensory = SensoryExamResult.incomplete(site = ExamSite.HALLUX_RIGHT))
        )
        assertFalse(incompleteSensCore.lopsProxy)
        assertFalse(ClinicalFusion.FLAG_BALANCE_WITHOUT_SENSORY_LOSS in incompleteSensCore.discordanceFlags)

        // Low-ceiling phone (e.g. OnePlus CPH2569 0.10g, deviceMaxV ~8.9V):
        // Healthy (all YES) -> TIER_0_VERY_LOW; Numb (all NO) -> RELIABLE + lopsProxy -> TIER_1_LOW / TIER_3_HIGH
        val cphCal = (Calibrator().buildProfileFromRaw(
            floatArrayOf(0f, 0.0996f, 0.1054f, 0.0941f, 0.0978f, 0.0945f, 0.1000f, 0.0960f),
            0.0008f, 500f, 0.01f, 173.85f, "CPH2569", 35,
            com.sparsh.dsp.model.LraDriverMode.LEGACY_AMP_CONTROL, 180f, 1000L, allowFlatActuator = true
        ) as Outcome.Ok).value

        fun runFlatHallux(feltOnReal: Boolean): SensoryExamResult {
            val s = SensoryExamSession(cphCal, ExamSite.HALLUX_RIGHT, 77L, rejectOnFreeAir = false)
            while (!s.isFinished()) {
                val p = s.nextPresentation()
                val gMeas = if (p.isSham) 0f else 0.085f
                s.onGuardResult(
                    com.sparsh.dsp.model.ContactState.OPTIMAL_LIGHT_TOUCH,
                    GuardFeatures().apply { this.gMeas = gMeas; gRef = 0.098f; ratio = 0.87f }
                )
                s.onResponse(feltYes = if (p.isSham) false else feltOnReal, source = "TOUCH", reactionTimeMs = 400L)
            }
            return s.result()
        }

        val healthyRes = runFlatHallux(feltOnReal = true)
        assertEquals(ReliabilityGrade.RELIABLE, healthyRes.reliabilityGrade)
        assertTrue(healthyRes.provisionalVeqv < 15f)
        val healthyCore = ClinicalFusion.evaluate(
            FusionInputs(RefProfiles.rameshProfile(knownDiabetic = true), healthyRes, null, emptyList(), 1797483600000L)
        )
        assertFalse(healthyCore.lopsProxy)
        assertEquals(IwgdfScreeningTier.TIER_0_VERY_LOW, healthyCore.iwgdfTier)

        val numbRes = runFlatHallux(feltOnReal = false)
        assertEquals(ReliabilityGrade.RELIABLE, numbRes.reliabilityGrade)
        assertTrue(numbRes.aboveDeviceRange)
        assertTrue(numbRes.provisionalVeqv >= 20f)
        val numbCore = ClinicalFusion.evaluate(
            FusionInputs(RefProfiles.rameshProfile(knownDiabetic = true), numbRes, null, emptyList(), 1797483600000L)
        )
        assertTrue(numbCore.lopsProxy)
        assertEquals(IwgdfScreeningTier.TIER_1_LOW, numbCore.iwgdfTier)
        assertTrue(ClinicalFusion.FLAG_OVER_CEILING_ELEVATED_RISK in numbCore.discordanceFlags)

        val highRiskCore = ClinicalFusion.evaluate(
            FusionInputs(
                RefProfiles.rameshProfile(knownDiabetic = true).copy(hasPriorUlcerOrAmputation = true),
                numbRes, null, emptyList(), 1797483600000L
            )
        )
        assertEquals(IwgdfScreeningTier.TIER_3_HIGH, highRiskCore.iwgdfTier)
    }

    @Test
    @DisplayName("UT-FUS-09, UT-FUS-10, UT-QR-01..04 SHA-256, immutability, Base45, and FHIR QR round-trip")
    fun utFusQrSuite() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            Sha256.hex("abc")
        )

        val rep = RefProfiles.sampleVisit5Report()
        val canonical = CanonicalJson.payload(rep)
        assertEquals(rep.sha256Checksum, Sha256.hex(canonical))

        // One-digit tamper changes SHA-256
        val tampered = canonical.replace("\"veqv\":14.2", "\"veqv\":14.1")
        assertTrue(Sha256.hex(tampered) != rep.sha256Checksum)

        // UT-FUS-10: withCarePlan preserves checksum and numeric fields
        val updated = rep.withCarePlan("new en", "new hi", "GEMMA_3N_E2B")
        assertEquals(rep.sha256Checksum, Sha256.hex(CanonicalJson.payload(updated)))
        assertEquals(rep.provisionalVeqv(), updated.provisionalVeqv())

        // UT-QR-02: RFC 9285 Base45 vectors
        assertEquals("BB8", Base45.encode("AB".toByteArray()))
        assertEquals("%69 VD92EX0", Base45.encode("Hello!!".toByteArray()))
        assertEquals("UJCLQE7W581", Base45.encode("base-45".toByteArray()))
        assertEquals("Hello!!", String(Base45.decode("%69 VD92EX0")))

        // UT-QR-01, UT-QR-03, UT-QR-04: Bundle + QR round-trip + size budget
        val qr = FhirBundleBuilder.qrPayload(rep.fhirR4Json)
        assertTrue(qr.startsWith("SPARSH1:"))
        assertTrue(qr.length <= 2369, "QR payload len ${qr.length} exceeds v33-M capacity")
        val decodedBundle = FhirBundleBuilder.decodeQrPayload(qr)
        assertEquals(rep.fhirR4Json, decodedBundle)
        val rebuiltCanonical = FhirBundleBuilder.canonicalPayloadFromBundle(decodedBundle)
        assertEquals(canonical, rebuiltCanonical)
        assertEquals(rep.sha256Checksum, Sha256.hex(rebuiltCanonical))
        assertEquals(rep.sha256Checksum, FhirBundleBuilder.extractChecksumFromBundle(decodedBundle))
    }

    @Test
    @Tag("slow")
    @DisplayName("RP-HIL-08 Zero-allocation and <0.5 ms speed benchmark")
    fun rpHil08AllocationAndSpeed() {
        val bean = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        val tid = Thread.currentThread().threadId()

        val fft = Radix2Fft(256)
        val re = DoubleArray(256) { it * 0.01 }
        val im = DoubleArray(256)
        val romb = RombergEngine().apply { setQuaternion(0.7071, 0.7071, 0.0, 0.0) }
        val guard = ContactGuard()
        val feat = GuardFeatures().apply { gRef = 0.25f; gMeas = 0.18f; ratio = 0.72f }
        val qp = QuestPlusEngine(RefProfiles.refA())

        for (i in 0 until 20_000) {
            fft.forward(re, im)
            romb.step(0f, 9.75f, 0.85f, 0.02f, 0f, 0.01f, 0.02f)
            romb.isAccelSpikeAbort(0f, 9.75f, 0.85f)
            guard.classify(feat, 180, false, 45)
        }
        for (i in 0 until 200) qp.nextCmdAmp(2)

        val beforeBytes = bean.getThreadAllocatedBytes(tid)
        val t0 = System.nanoTime()
        for (i in 0 until 10_000) {
            fft.forward(re, im)
            romb.step(0f, 9.75f, 0.85f, 0.02f, 0f, 0.01f, 0.02f)
            romb.isAccelSpikeAbort(0f, 9.75f, 0.85f)
            guard.classify(feat, 180, false, 45)
        }
        val elapsedMs = (System.nanoTime() - t0) / 1e6
        val afterBytes = bean.getThreadAllocatedBytes(tid)
        assertEquals(0L, afterBytes - beforeBytes, "Hot DSP loop allocated ${afterBytes - beforeBytes} bytes")
        assertTrue(elapsedMs / 10_000.0 < 0.5, "Mean step latency ${elapsedMs / 10_000.0} ms >= 0.5 ms")
    }

    private fun ScreeningReport.provisionalVeqv(): Float = sensory.provisionalVeqv
}
