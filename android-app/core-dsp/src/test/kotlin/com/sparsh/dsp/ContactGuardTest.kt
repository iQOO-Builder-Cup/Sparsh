package com.sparsh.dsp

import com.sparsh.dsp.model.ClinicalConstants
import com.sparsh.dsp.model.ContactState
import com.sparsh.dsp.model.ExamSite
import com.sparsh.dsp.model.ReliabilityGrade
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.sin

class ContactGuardTest {
    private val guard = ContactGuard()
    private val profile = RefProfiles.refA()

    @Test
    @DisplayName("UT-CG-01 Four-state classification (Example 3.4-A)")
    fun utCg01() {
        val f = GuardFeatures().apply { gRef = 0.2508f; gMeas = 0.1806f; ratio = 0.72f }
        assertEquals(ContactState.OPTIMAL_LIGHT_TOUCH, guard.classify(f, 180, false, profile.deadzoneAmpMin))

        f.apply { gMeas = 0.0627f; ratio = 0.25f }
        assertEquals(ContactState.OVER_DAMPED, guard.classify(f, 180, false, profile.deadzoneAmpMin))

        f.apply { gMeas = 0.35f; ratio = 1.40f }
        assertEquals(ContactState.FREE_AIR_NO_CONTACT, guard.classify(f, 180, false, profile.deadzoneAmpMin))

        f.apply { gMeas = 0.1806f; ratio = 0.72f; gyroRms = 0.60f }
        assertEquals(ContactState.MOTION_ARTIFACT, guard.classify(f, 180, false, profile.deadzoneAmpMin))
    }

    @Test
    @DisplayName("UT-CG-02 Exact threshold boundaries")
    fun utCg02() {
        val f = GuardFeatures().apply { gRef = 0.25f; gMeas = 0.1125f; ratio = 0.45f }
        assertEquals(ContactState.OPTIMAL_LIGHT_TOUCH, guard.classify(f, 180, false, 45))
        f.ratio = 0.4499f
        assertEquals(ContactState.OVER_DAMPED, guard.classify(f, 180, false, 45))

        // Light corner touch (0.95..1.35) must NOT trigger false FREE_AIR_NO_CONTACT warnings
        f.ratio = 1.05f
        assertEquals(ContactState.OPTIMAL_LIGHT_TOUCH, guard.classify(f, 180, false, 45))
        f.ratio = 1.35f
        assertEquals(ContactState.OPTIMAL_LIGHT_TOUCH, guard.classify(f, 180, false, 45))
        f.ratio = 1.3501f
        assertEquals(ContactState.FREE_AIR_NO_CONTACT, guard.classify(f, 180, false, 45))

        f.ratio = 0.70f; f.gyroRms = 0.35f
        assertEquals(ContactState.OPTIMAL_LIGHT_TOUCH, guard.classify(f, 180, false, 45))
        f.gyroRms = 0.3501f
        assertEquals(ContactState.MOTION_ARTIFACT, guard.classify(f, 180, false, 45))
    }

    @Test
    @DisplayName("UT-CG-03 Priority order: MOTION_ARTIFACT wins over OVER_DAMPED and FREE_AIR")
    fun utCg03() {
        val f1 = GuardFeatures().apply { ratio = 0.20f; gyroRms = 0.50f }
        assertEquals(ContactState.MOTION_ARTIFACT, guard.classify(f1, 180, false, 45))

        val f2 = GuardFeatures().apply { ratio = 0.99f; tiltDeltaDeg = 9.0f }
        assertEquals(ContactState.MOTION_ARTIFACT, guard.classify(f2, 180, false, 45))
    }

    @Test
    @DisplayName("UT-CG-04 Sham and sub-deadzone trials bypass ratio checks")
    fun utCg04() {
        val f = GuardFeatures().apply { gRef = 0f; gMeas = 0.001f; ratio = 0.01f }
        assertEquals(ContactState.OPTIMAL_LIGHT_TOUCH, guard.classify(f, 0, true, 45))
        assertEquals(ContactState.OPTIMAL_LIGHT_TOUCH, guard.classify(f, 20, false, 45))
        f.gyroRms = 0.5f
        assertEquals(ContactState.MOTION_ARTIFACT, guard.classify(f, 0, true, 45))
    }

    @Test
    @DisplayName("UT-CG-05 Tremor 3-12 Hz cascade passes 6 Hz and rejects 1 Hz and 170 Hz (Example 3.4-B)")
    fun utCg05() {
        val fs = 400.0
        val n = 400
        fun makeTone(freqHz: Double, ampG: Double): Double {
            val ax = FloatArray(n) { (ampG * ClinicalConstants.G0_MS2 * sin(2.0 * PI * freqHz * it / fs)).toFloat() }
            val ay = FloatArray(n)
            val az = FloatArray(n) { ClinicalConstants.G0_MS2.toFloat() }
            return guard.computeTremorG(ax, ay, az, n, fs.toFloat())
        }
        val t6 = makeTone(6.0, 0.14)
        val t1 = makeTone(1.0, 0.14)
        val t170 = makeTone(170.0, 0.30)
        assertTrue(t6 > 0.08, "6 Hz tremor should trigger (>0.08g), got $t6")
        assertTrue(t1 < 0.03, "1 Hz sway should not trigger, got $t1")
        assertTrue(t170 < 0.005, "170 Hz vibration should not trigger, got $t170")
    }

    @Test
    @DisplayName("UT-CG-06 Gravity tilt delta angle (Example 3.4-B)")
    fun utCg06() {
        val a1 = ContactGuard.angleDeg(0.50, 0.20, 9.78, 1.70, 0.30, 9.65)
        val a2 = ContactGuard.angleDeg(0.50, 0.20, 9.78, 1.95, 0.30, 9.60)
        assertEquals(7.09, a1, 0.05)
        assertEquals(8.57, a2, 0.05)
    }

    @Test
    @DisplayName("UT-CG-07 Free-air consecutive warning and 11-reject budget")
    fun utCg07() {
        val session = SensoryExamSession(profile, ExamSite.HALLUX_RIGHT, 20261217L, guard)
        val freeFeat = GuardFeatures().apply { gRef = 0.25f; gMeas = 0.36f; ratio = 1.44f }
        session.nextPresentation()
        assertFalse(session.onGuardResult(ContactState.FREE_AIR_NO_CONTACT, freeFeat))
        assertFalse(session.freeAirWarningActive)

        session.nextPresentation()
        assertFalse(session.onGuardResult(ContactState.FREE_AIR_NO_CONTACT, freeFeat))
        assertFalse(session.freeAirWarningActive)

        session.nextPresentation()
        assertFalse(session.onGuardResult(ContactState.FREE_AIR_NO_CONTACT, freeFeat))
        assertTrue(session.freeAirWarningActive)

        // Reach 11 rejections -> finished as INCOMPLETE
        for (i in 0 until 8) {
            session.nextPresentation()
            session.onGuardResult(ContactState.MOTION_ARTIFACT, freeFeat)
        }
        assertTrue(session.isFinished())
        assertEquals(ReliabilityGrade.INCOMPLETE, session.result().reliabilityGrade)
    }

    @Test
    @DisplayName("UT-CG-09 Missing IMU pulse/sub-window sets missingWindow=true instead of false OVER_DAMPED")
    fun utCg09() {
        val emptyRing = ImuRing(1024)
        val f = GuardFeatures()
        guard.extract(emptyRing, 1_000_000_000L, profile, 180, f)
        assertTrue(f.missingWindow)
        assertTrue(f.gyroRms.isNaN())
        assertEquals(ContactState.MOTION_ARTIFACT, guard.classify(f, 180, false, profile.deadzoneAmpMin))

        // Live demo session (rejectOnFreeAir=false) accepts loose coupling without trapping user, while OVER_DAMPED still pauses
        val liveSess = SensoryExamSession(profile, ExamSite.HALLUX_RIGHT, 20261217L, guard, rejectOnFreeAir = false)
        liveSess.nextPresentation()
        assertTrue(liveSess.onGuardResult(ContactState.FREE_AIR_NO_CONTACT, GuardFeatures().apply { gRef = 0.10f; gMeas = 0.15f; ratio = 1.50f }))
        assertFalse(liveSess.freeAirWarningActive)
        liveSess.onResponse(true, "TOUCH", 350L)

        liveSess.nextPresentation()
        assertFalse(liveSess.onGuardResult(ContactState.OVER_DAMPED, GuardFeatures().apply { gRef = 0.10f; gMeas = 0.02f; ratio = 0.20f }))
        assertTrue(liveSess.pausedForOverDamped)
    }

    @Test
    @DisplayName("UT-CG-08 Non-finite sentinel returns MOTION_ARTIFACT without exception")
    fun utCg08() {
        val f = GuardFeatures().apply { gyroRms = Float.NaN; ratio = Float.POSITIVE_INFINITY }
        assertEquals(ContactState.MOTION_ARTIFACT, guard.classify(f, 180, false, 45))
        assertTrue(f.gyroRms.isFinite() && f.ratio.isFinite())
    }
}
