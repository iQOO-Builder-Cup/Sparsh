package com.sparsh.dsp

import com.sparsh.dsp.model.ClinicalConstants
import com.sparsh.dsp.model.LraDriverMode
import com.sparsh.dsp.model.Outcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class CalibratorAndFftTest {

    @Test
    @DisplayName("UT-CAL-01 Monotonic LUT, deadzone, linearity, and actuator latency on REF_A")
    fun utCal01() {
        val p = RefProfiles.refA()
        assertEquals(45, p.deadzoneAmpMin)
        for (i in 1 until p.lutGrms.size) {
            assertTrue(p.lutGrms[i] > p.lutGrms[i - 1], "LUT must be strictly increasing at $i")
        }
        assertEquals(0.198004f, p.lutGrms[4], 1e-5f)
        assertEquals(0.198005f, p.lutGrms[5], 1e-5f)
        assertEquals(0.9634f, p.fitR2, 0.001f)

        val delayed = buildSyntheticSweep(gyroMag = 0.05f, startupDelayMs = 20L)
        val ok = (Calibrator().analyze(delayed, "Test", 36, LraDriverMode.API_36_ENVELOPE, 110f, 1000L) as Outcome.Ok).value
        assertTrue(ok.actuatorLatencyMs in 10f..30f, "expected 20ms latency, got ${ok.actuatorLatencyMs}")
    }

    @Test
    @DisplayName("UT-CAL-02 Alias-tolerant peak lock at 400 Hz and 200 Hz")
    fun utCal02() {
        val gTrue = 0.25
        val aPeak = gTrue * sqrt(2.0) * ClinicalConstants.G0_MS2
        val fLra = 230.0
        val energy = BandEnergy(256)
        val power = DoubleArray(129)

        for ((fs, expectedK, maxErrPct) in listOf(
            Triple(400.0, 109, 0.5),
            Triple(200.0, 38, 2.5)
        )) {
            val l = (0.100 * fs).toInt()
            val x = FloatArray(l)
            val y = FloatArray(l)
            val z = FloatArray(l) { ClinicalConstants.G0_MS2.toFloat() }
            val kMin = ceil(20.0 * 256.0 / fs).toInt()
            val halfBand = ceil(3.0 * 256.0 / l).toInt()

            var worstErr = 0.0
            for (ph in 0 until 24) {
                val phi = 2.0 * PI * ph / 24.0
                for (n in 0 until l) {
                    x[n] = (aPeak * sin(2.0 * PI * fLra * (n / fs) + phi)).toFloat()
                }
                val s2 = energy.spectrum(x, y, z, l, power)
                var kPeak = kMin
                var pMax = -1.0
                for (k in kMin..128) {
                    if (power[k] > pMax) {
                        pMax = power[k]; kPeak = k
                    }
                }
                assertEquals(expectedK, kPeak)
                val gRec = sqrt(energy.bandEnergyG2(power, s2, kPeak, halfBand, kMin))
                val errPct = abs(gRec - gTrue) / gTrue * 100.0
                if (errPct > worstErr) worstErr = errPct
            }
            assertTrue(worstErr <= maxErrPct, "fs=$fs worstErr=$worstErr% > $maxErrPct%")
        }
    }

    @Test
    @DisplayName("UT-CAL-03 Motion rejection above 1.5 rad/s")
    fun utCal03() {
        val cal = Calibrator()
        val highMotion = buildSyntheticSweep(gyroMag = 1.6f)
        val r1 = cal.analyze(highMotion, "Test", 36, LraDriverMode.API_36_ENVELOPE, 180f, 1000L)
        assertTrue(r1 is Outcome.Retry && r1.code == "CAL_MOTION")

        val lowMotion = buildSyntheticSweep(gyroMag = 1.4f)
        val r2 = cal.analyze(lowMotion, "Test", 36, LraDriverMode.API_36_ENVELOPE, 180f, 1000L)
        assertTrue(r2 is Outcome.Ok)
    }

    @Test
    @DisplayName("UT-CAL-04 Sample rate and jitter estimation + low rate gate")
    fun utCal04() {
        val cal = Calibrator()
        val deltasMs = doubleArrayOf(2.40, 2.41, 2.40, 2.39, 2.40, 2.52, 2.40, 2.41, 2.40)
        val ts = LongArray(deltasMs.size + 1)
        var acc = 1_000_000_000L
        ts[0] = acc
        for (i in deltasMs.indices) {
            acc += (deltasMs[i] * 1_000_000.0).toLong()
            ts[i + 1] = acc
        }
        val scratch = LongArray(32)
        val fs = cal.estimateSampleRateHz(ts, ts.size, scratch)
        val jitter = cal.jitterIqrMs(ts, ts.size, scratch)
        assertEquals(416.67f, fs, 0.1f)
        assertEquals(0.01f, jitter, 0.005f)

        val lowRate = cal.buildProfileFromRaw(
            RefProfiles.REF_A_RAW_G, 0.0012f, 83.3f, 0.1f, 30f, "Test", 35, LraDriverMode.LEGACY_AMP_CONTROL, 180f, 1000L
        )
        assertTrue(lowRate is Outcome.Unavailable && lowRate.code == "CAL_LOW_IMU_RATE")
    }

    @Test
    @DisplayName("UT-CAL-05 Weak actuator rejected below 0.05 g")
    fun utCal05() {
        val cal = Calibrator()
        val weak = floatArrayOf(0f, 0.001f, 0.005f, 0.01f, 0.015f, 0.02f, 0.03f, 0.04f)
        val r1 = cal.buildProfileFromRaw(weak, 0.001f, 400f, 0.01f, 170f, "Test", 36, LraDriverMode.LEGACY_AMP_CONTROL, 180f, 1000L)
        assertTrue(r1 is Outcome.Retry && r1.code == "CAL_WEAK_ACTUATOR")

        val ok = floatArrayOf(0f, 0.001f, 0.005f, 0.01f, 0.02f, 0.03f, 0.04f, 0.05f)
        val r2 = cal.buildProfileFromRaw(ok, 0.001f, 400f, 0.01f, 170f, "Test", 36, LraDriverMode.LEGACY_AMP_CONTROL, 180f, 1000L)
        assertTrue(r2 is Outcome.Ok)
    }

    @Test
    @DisplayName("UT-CAL-06 Ring buffer wraparound and binary search")
    fun utCal06() {
        val ring = ImuRing(16384)
        for (i in 0 until 20_000) {
            ring.push(i * 2_500_000L, i.toFloat(), -i.toFloat(), 9.8f, 0.1f, 0.2f, 0.3f)
        }
        assertEquals(16384, ring.size())
        assertEquals(3616L * 2_500_000L, ring.timestampAt(0))
        assertEquals(19_999L * 2_500_000L, ring.timestampAt(16383))

        val idx = ring.indexAtOrAfter(19_744L * 2_500_000L)
        assertEquals(16384 - 256, idx)
        val ax = FloatArray(256); val ay = FloatArray(256); val az = FloatArray(256)
        ring.copyAccel(idx, 256, ax, ay, az)
        assertEquals(19_744f, ax[0])
        assertEquals(19_999f, ax[255])
    }

    @Test
    @DisplayName("UT-CAL-07 Radix-2 FFT and Parseval energy exact match")
    fun utCal07() {
        val fft = Radix2Fft(8)
        val re = doubleArrayOf(1.0, 0.0, -1.0, 0.0, 1.0, 0.0, -1.0, 0.0)
        val im = DoubleArray(8)
        fft.forward(re, im)
        assertEquals(4.0, re[2], 1e-9)
        assertEquals(4.0, re[6], 1e-9)
        assertEquals(0.0, re[0], 1e-9)

        val fft256 = Radix2Fft(256)
        val r256 = DoubleArray(256) { cos(2.0 * PI * 32.0 * it / 256.0) }
        val i256 = DoubleArray(256)
        var timeE = 0.0
        for (v in r256) timeE += v * v
        fft256.forward(r256, i256)
        var freqE = 0.0
        for (k in 0 until 256) freqE += r256[k] * r256[k] + i256[k] * i256[k]
        assertEquals(timeE, freqE / 256.0, 1e-6)
    }

    @Test
    @DisplayName("UT-CAL-08 LUT inverse lookup and alias-edge warning flag")
    fun utCal08() {
        val p = RefProfiles.refA()
        assertEquals(0.2508f, Calibrator.lutAmpToG(p, 180), 0.001f)
        assertEquals(185, Calibrator.lutGToAmp(p, 0.2688f))
        for (a in 45..255) {
            val g = Calibrator.lutAmpToG(p, a)
            val inv = Calibrator.lutGToAmp(p, g)
            assertTrue(abs(inv - a) <= 1, "amp=$a -> g=$g -> inv=$inv")
        }

        val cal = Calibrator()
        val nearNyq = (cal.buildProfileFromRaw(RefProfiles.REF_A_RAW_G, 0.0012f, 400f, 0.01f, 190f, "T", 36, LraDriverMode.LEGACY_AMP_CONTROL, 180f, 1000L) as Outcome.Ok).value
        assertTrue((nearNyq.warningFlags and ClinicalConstants.WARN_ALIAS_EDGE) != 0)
        val nearLow = (cal.buildProfileFromRaw(RefProfiles.REF_A_RAW_G, 0.0012f, 400f, 0.01f, 20f, "T", 36, LraDriverMode.LEGACY_AMP_CONTROL, 180f, 1000L) as Outcome.Ok).value
        assertTrue((nearLow.warningFlags and ClinicalConstants.WARN_ALIAS_EDGE) != 0)
        assertEquals(0, p.warningFlags and ClinicalConstants.WARN_ALIAS_EDGE)
    }

    @Test
    @DisplayName("UT-CAL-09 Flat non-scaling actuator rejected and compressed actuator flagged")
    fun utCal09() {
        val cal = Calibrator()
        val flat = floatArrayOf(0f, 0.30f, 0.30f, 0.31f, 0.30f, 0.31f, 0.32f, 0.32f)
        val resFlat = cal.buildProfileFromRaw(
            flat, 0.001f, 400f, 0.01f, 170f, "FlatOEM", 36, LraDriverMode.LEGACY_AMP_CONTROL, 180f, 1000L
        )
        assertTrue(resFlat is Outcome.Unavailable && resFlat.code == "CAL_FLAT_ACTUATOR")

        // Real OnePlus CPH2569 flat HAL sweep passes with WARN_FLAT_ACTUATOR when allowFlatActuator=true
        val cph2569 = floatArrayOf(0f, 0.0996f, 0.1054f, 0.0941f, 0.0978f, 0.0945f, 0.1000f, 0.0960f)
        val resDemo = (cal.buildProfileFromRaw(
            cph2569, 0.0008f, 500.05f, 0.01f, 173.85f, "CPH2569", 35, LraDriverMode.LEGACY_AMP_CONTROL, 180f, 1000L, allowFlatActuator = true
        ) as Outcome.Ok).value
        assertTrue((resDemo.warningFlags and ClinicalConstants.WARN_FLAT_ACTUATOR) != 0)
        assertEquals(20, resDemo.deadzoneAmpMin)
        assertTrue(resDemo.lutGrms[7] >= 0.09f)

        val compressed = floatArrayOf(0f, 0.12f, 0.14f, 0.17f, 0.20f, 0.23f, 0.27f, 0.30f)
        val resComp = (cal.buildProfileFromRaw(
            compressed, 0.001f, 400f, 0.01f, 170f, "CompOEM", 35, LraDriverMode.LEGACY_AMP_CONTROL, 180f, 1000L
        ) as Outcome.Ok).value
        assertTrue((resComp.warningFlags and ClinicalConstants.WARN_COMPRESSED_RANGE) != 0)
        assertTrue(resComp.dynamicRangeDb in 7.0f..9.0f, "got ${resComp.dynamicRangeDb}")
    }

    @Test
    @DisplayName("UT-CAL-10 Low-amp zoom sweep LUT, RMX3990 honesty gate, and sweep validation")
    fun utCal10() {
        val cal = Calibrator()
        // Real RMX3990 default-sweep trace (drRatio ~1.747 < 1.8) MUST still reject honestly
        val rmxDefault = floatArrayOf(0f, 0.0652f, 0.1003f, 0.0983f, 0.1092f, 0.1132f, 0.1169f, 0.1139f)
        val rejDefault = cal.buildProfileFromRaw(
            rmxDefault, 0.0010f, 405.1f, 0.02f, 172.47f, "RMX3990", 36, LraDriverMode.LEGACY_AMP_CONTROL, 180f, 1000L
        )
        assertTrue(rejDefault is Outcome.Unavailable && rejDefault.code == "CAL_FLAT_ACTUATOR")

        // Low-amp zoom sweep resolves 3..45 weak-to-strong region cleanly
        val lowAmp = ClinicalConstants.LOW_AMP_SWEEP_AMPS
        val zoomRaw = floatArrayOf(0f, 0.020f, 0.032f, 0.046f, 0.060f, 0.075f, 0.100f, 0.114f)
        val okZoom = (cal.buildProfileFromRaw(
            zoomRaw, 0.0010f, 405.1f, 0.02f, 172.5f, "RMX3990", 36, LraDriverMode.LEGACY_AMP_CONTROL, 180f, 1000L, sweepAmps = lowAmp
        ) as Outcome.Ok).value
        assertEquals(3, okZoom.deadzoneAmpMin)
        assertTrue(okZoom.lutAmps.contentEquals(lowAmp))
        assertTrue(Calibrator.lutGToAmp(okZoom, 0.046f) in 9..11)
        assertTrue(Calibrator.lutAmpToG(okZoom, 16) in 0.055f..0.065f)
        assertTrue(okZoom.dynamicRangeDb > 14f)

        // Compressed low-amp zoom (< 3.5x) keeps WARN_COMPRESSED_RANGE
        val zoomComp = floatArrayOf(0f, 0.045f, 0.055f, 0.065f, 0.075f, 0.085f, 0.100f, 0.114f)
        val okComp = (cal.buildProfileFromRaw(
            zoomComp, 0.0010f, 405.1f, 0.02f, 172.5f, "RMX3990", 36, LraDriverMode.LEGACY_AMP_CONTROL, 180f, 1000L, sweepAmps = lowAmp
        ) as Outcome.Ok).value
        assertTrue((okComp.warningFlags and ClinicalConstants.WARN_COMPRESSED_RANGE) != 0)

        // Invalid sweep arrays are rejected
        val badNonMono = intArrayOf(0, 10, 8, 20, 40, 80, 120, 255)
        val badRes = cal.buildProfileFromRaw(
            zoomRaw, 0.0010f, 400f, 0.01f, 172.5f, "RMX3990", 36, LraDriverMode.LEGACY_AMP_CONTROL, 180f, 1000L, sweepAmps = badNonMono
        )
        assertTrue(badRes is Outcome.Unavailable && badRes.code == "CAL_INVALID_SWEEP")

        // Full analyze() path with synthetic LOW_AMP_SWEEP_AMPS capture
        val zoomCap = buildSyntheticSweep(gyroMag = 0.05f, sweepAmps = lowAmp)
        val analyzed = (cal.analyze(
            zoomCap, "RMX3990", 36, LraDriverMode.LEGACY_AMP_CONTROL, 180f, 1000L, sweepAmps = lowAmp
        ) as Outcome.Ok).value
        assertTrue(analyzed.lutAmps.contentEquals(lowAmp))
        assertTrue(analyzed.lutGrms[7] > analyzed.lutGrms[1])

        // Missing IMU slot window returns CAL_IMU_WINDOW_SHORT (distinct from CAL_WEAK_ACTUATOR)
        val shortRing = ImuRing(1024)
        val dtNs = 2_500_000L
        for (i in 0 until 100) {
            shortRing.push(1_000_000_000L + i * dtNs, 0f, 0f, ClinicalConstants.G0_MS2.toFloat(), 0f, 0f, 0f)
        }
        val latePulses = LongArray(8) { 2_000_000_000L + it * 240_000_000L }
        val shortRes = cal.analyze(
            SweepCapture(shortRing, latePulses), "Test", 36, LraDriverMode.LEGACY_AMP_CONTROL, 180f, 1000L
        )
        assertTrue(shortRes is Outcome.Retry && shortRes.code == "CAL_IMU_WINDOW_SHORT", "got $shortRes")
    }

    private fun buildSyntheticSweep(
        gyroMag: Float,
        startupDelayMs: Long = 0L,
        sweepAmps: IntArray = ClinicalConstants.SWEEP_AMPS
    ): SweepCapture {
        val ring = ImuRing(4096)
        val fs = 400.0
        val dtNs = (1e9 / fs).toLong()
        val pulseOn = LongArray(sweepAmps.size)
        val startNs = 1_000_000_000L
        for (slot in sweepAmps.indices) {
            pulseOn[slot] = startNs + (200L + slot * 240L) * 1_000_000L
        }
        val delayNs = startupDelayMs * 1_000_000L
        val totalSamples = (2.4 * fs).toInt()
        for (i in 0 until totalSamples) {
            val tNs = startNs + i * dtNs
            var gAmp = 0.0
            for (slot in 1 until sweepAmps.size) {
                if (tNs >= pulseOn[slot] + delayNs && tNs < pulseOn[slot] + 140_000_000L) {
                    gAmp = (sweepAmps[slot] / 255.0) * 0.45
                }
            }
            val ax = (gAmp * sqrt(2.0) * ClinicalConstants.G0_MS2 * sin(2.0 * PI * 170.0 * (i / fs))).toFloat()
            ring.push(tNs, ax, 0f, ClinicalConstants.G0_MS2.toFloat(), gyroMag, 0f, 0f)
        }
        return SweepCapture(ring, pulseOn)
    }
}
