package com.sparsh.sensors

import android.media.AudioDeviceInfo
import com.sparsh.dsp.ImuRing
import com.sparsh.dsp.model.ClinicalConstants
import com.sparsh.dsp.model.LraDriverMode
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.TelemetrySink
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class CoreSensorsUnitTest {

    @Test
    @DisplayName("CSV replay parser handles physical trace header and blank lines cleanly")
    fun csvParserWorks() {
        val sampleLines = sequenceOf(
            "timestamp_ns,ax,ay,az,gx,gy,gz,cmd_amp,cmd_freq_hz,label",
            "1000000000,0.01,-0.02,9.81,0.001,0.002,0.003,180,110.0,OPTIMAL_LIGHT_TOUCH",
            "",
            "1002500000,0.12,0.03,9.79,0.001,0.001,0.001,180,110.0,OPTIMAL_LIGHT_TOUCH"
        )
        val rows = AssetFixtureReplay.parseCsvLines(sampleLines)
        assertEquals(2, rows.size)
        assertEquals(180, rows[0].cmdAmp)
        assertEquals(110.0f, rows[0].cmdFreqHz, 0.01f)
        assertEquals("OPTIMAL_LIGHT_TOUCH", rows[1].label)
    }

    @Test
    @DisplayName("AcousticMaskingController accepts earphones and strictly excludes speaker types")
    fun earphoneTypeCheck() {
        assertTrue(AcousticMaskingController.isEarphoneType(AudioDeviceInfo.TYPE_WIRED_HEADPHONES))
        assertTrue(AcousticMaskingController.isEarphoneType(AudioDeviceInfo.TYPE_WIRED_HEADSET))
        assertTrue(AcousticMaskingController.isEarphoneType(AudioDeviceInfo.TYPE_USB_HEADSET))
        assertTrue(AcousticMaskingController.isEarphoneType(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
        assertTrue(AcousticMaskingController.isEarphoneType(AudioDeviceInfo.TYPE_BLE_HEADSET))
        assertFalse(AcousticMaskingController.isEarphoneType(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
        assertFalse(AcousticMaskingController.isEarphoneType(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE))
    }

    @Test
    @DisplayName("CalibrationRunner Nyquist alias-edge performs one-time retry with shifted frequency")
    fun aliasEdgeRetryTest() = runTest {
        val ring = ImuRing(16384)
        var runIdx = 0
        var lastFreq = 190f
        var slotCounter = 0
        val sweepStartNs = 1_000_000_000L

        fun fillRingForFreq(freqHz: Double) {
            ring.clear()
            val fs = 400.0
            val dtNs = (1e9 / fs).toLong()
            val totalSamples = (2.6 * fs).toInt()
            for (i in 0 until totalSamples) {
                val tNs = 800_000_000L + i * dtNs
                var amp = 0
                for (slot in 1 until 8) {
                    val on = sweepStartNs + slot * 240_000_000L
                    if (tNs >= on && tNs < on + 140_000_000L) amp = ClinicalConstants.SWEEP_AMPS[slot]
                }
                val g = (amp / 255.0) * 0.45
                val ax = (g * sqrt(2.0) * ClinicalConstants.G0_MS2 * sin(2.0 * PI * freqHz * (i / fs))).toFloat()
                ring.push(tNs, ax, 0f, ClinicalConstants.G0_MS2.toFloat(), 0f, 0f, 0f)
            }
        }

        val fakeHaptics = object : HapticActuator {
            override fun probe() = HapticCapability(
                mode = LraDriverMode.API_36_ENVELOPE,
                targetFreqHz = 190f,
                resonantFreqHz = 190f,
                minFreqHz = 100f,
                maxFreqHz = 230f,
                maxOutputAccelerationGs = 1.2f,
                foam110HzGs = 0.6f,
                envelopeMaxPoints = 16,
                envelopeMinPointMs = 10L,
                envelopeMaxPointMs = 1000L,
                envelopeMaxDurationMs = 2000L
            )

            override fun pulse(cmdAmp: Int, durationMs: Int, freqOverrideHz: Float?): Long {
                val f = freqOverrideHz ?: 190f
                if (f != lastFreq) {
                    lastFreq = f
                    fillRingForFreq(f.toDouble())
                }
                val idx = slotCounter % 8
                slotCounter++
                return sweepStartNs + idx * 240_000_000L
            }

            override fun cancel() = Unit
        }
        val fakeImu = object : ImuSource {
            override val ring: ImuRing = ring
            override fun start(): Outcome<ImuStreamInfo> {
                slotCounter = 0
                val f = if (runIdx == 0) 190.0 else 170.0
                runIdx++
                fillRingForFreq(f)
                return Outcome.Ok(ImuStreamInfo(ImuRate.FASTEST, 400f, 400f, false))
            }

            override fun stop() = Unit
            override fun lastAccelTimestampNs(): Long = 0L
        }

        val sink = TelemetrySink { _ -> }
        val runner = CalibrationRunner(
            haptics = fakeHaptics,
            imu = fakeImu,
            telemetry = sink,
            clockNs = {
                val idx = slotCounter % 8
                slotCounter++
                sweepStartNs + idx * 240_000_000L
            },
            clockMs = { 1_797_483_600_000L },
            deviceModel = "TestPhone",
            androidApi = 36
        )
        val states = runner.run().toList()
        assertTrue(states.any { it is CalibrationUiState.Retry && it.code == "ALIAS_EDGE" })
        val result = states.last() as CalibrationUiState.Result
        assertEquals(170f, result.profile.targetFreqHz, 1f)
        assertEquals(0, result.profile.warningFlags and ClinicalConstants.WARN_ALIAS_EDGE)
    }

    @Test
    @DisplayName("MultiPathHapticProbe classifies clinical, compressed, flat, PWM, and silent sweeps cleanly")
    fun multiPathProbeMathAndVerdicts() {
        val ramp = floatArrayOf(0f, 0.04f, 0.09f, 0.16f, 0.24f, 0.33f, 0.42f, 0.52f)
        val rho = MultiPathHapticProbe.spearmanRho(ramp, 1, 7)
        val r2 = MultiPathHapticProbe.linearR2(ClinicalConstants.SWEEP_AMPS, ramp, 1, 7)
        assertEquals(1.0f, rho, 1e-4f)
        assertTrue(r2 > 0.99f)
        assertEquals(
            ProbeVerdict.CLINICAL_PASS,
            MultiPathHapticProbe.classifyVerdict(0.52f, 13.0f, r2, rho, isPwm = false)
        )
        assertEquals(
            ProbeVerdict.COMPRESSED_PASS,
            MultiPathHapticProbe.classifyVerdict(0.30f, 2.5f, 0.72f, 0.95f, isPwm = false)
        )
        assertEquals(
            ProbeVerdict.FLAT_NO_SCALING,
            MultiPathHapticProbe.classifyVerdict(0.30f, 1.1f, 0.1f, 0.2f, isPwm = false)
        )
        assertEquals(
            ProbeVerdict.DIAGNOSTIC_SCALED,
            MultiPathHapticProbe.classifyVerdict(0.35f, 4.0f, 0.95f, 0.96f, isPwm = true)
        )
        assertEquals(
            ProbeVerdict.NO_SIGNAL,
            MultiPathHapticProbe.classifyVerdict(0.01f, 5.0f, 0.99f, 1.0f, isPwm = false)
        )

        val caps = DeviceCapabilities(
            hasVibrator = true,
            hasAmplitudeControl = false,
            areEnvelopeEffectsSupported = false,
            supportsPathA110Hz = false,
            resonantFreqHz = Float.NaN,
            foamMaxGs = Float.NaN,
            foam110HzGs = Float.NaN,
            imuAccelMaxHz = 400f,
            imuGyroMaxHz = 400f,
            totalRamGb = 7.2f,
            deviceTier = DeviceTier.ERM_UNSUPPORTED_GUARD,
            vibratorIds = intArrayOf(0),
            isHapticPlaybackSupported = true,
            supportedPrimitives = listOf("CLICK", "LOW_TICK")
        )
        val report = MultiPathProbeReport(
            deviceManufacturer = "realme",
            deviceModel = "RMX3990",
            socModel = "SM7435",
            androidApi = 36,
            capabilities = caps,
            results = listOf(
                HapticPathProbeResult(
                    pathId = "PATH_3_AUDIO_HAPTIC_110HZ",
                    title = "3 · Audio-Haptic 110Hz OGG",
                    apiSupported = true,
                    verdict = ProbeVerdict.CLINICAL_PASS,
                    gMinAboveDz = 0.05f,
                    gMax = 0.42f,
                    noiseFloorG = 0.002f,
                    drRatio = 8.4f,
                    drDb = 18.5f,
                    fitR2 = 0.97f,
                    spearmanRho = 1.0f,
                    peakHz = 110f,
                    imuHz = 400f,
                    perStepG = ramp
                )
            ),
            bestClinicalPathId = "PATH_3_AUDIO_HAPTIC_110HZ",
            timestampMs = 123456L
        )
        val json = report.toJson()
        assertTrue(json.contains("\"bestClinicalPath\": \"PATH_3_AUDIO_HAPTIC_110HZ\""))
        assertTrue(json.contains("\"isHapticPlaybackSupported\": true"))
        assertTrue(json.contains("\"verdict\": \"CLINICAL_PASS\""))
    }
}
