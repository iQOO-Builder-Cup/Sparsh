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

    @Test
    @DisplayName("Attribute bypass probes run when amp=false on API 33+ and Low-Amp Zoom selects best attr mode")
    fun attributeBypassAndZoomSelection() {
        assertTrue(MultiPathHapticProbe.canRunAttributeBypassProbe(hasVibratorService = true, hasVibrator = true, sdkInt = 36))
        assertTrue(MultiPathHapticProbe.canRunAttributeBypassProbe(hasVibratorService = true, hasVibrator = true, sdkInt = 33))
        assertFalse(MultiPathHapticProbe.canRunAttributeBypassProbe(hasVibratorService = true, hasVibrator = true, sdkInt = 32))
        assertFalse(MultiPathHapticProbe.canRunAttributeBypassProbe(hasVibratorService = true, hasVibrator = false, sdkInt = 36))

        val flat2a = HapticPathProbeResult(
            pathId = MultiPathHapticProbe.PATH_2A_ID, title = "2A", apiSupported = false,
            verdict = ProbeVerdict.FLAT_NO_SCALING, gMinAboveDz = 0.065f, gMax = 0.114f, noiseFloorG = 0.001f,
            drRatio = 1.75f, drDb = 4.85f, fitR2 = 0.63f, spearmanRho = 0.93f, peakHz = 172.5f, imuHz = 405f,
            perStepG = floatArrayOf(0f, 0.065f, 0.100f, 0.098f, 0.109f, 0.113f, 0.117f, 0.114f),
            attrModeName = HapticAttrMode.DEFAULT.name
        )
        val comp2b = flat2a.copy(
            pathId = MultiPathHapticProbe.PATH_2B_ID, title = "2B",
            verdict = ProbeVerdict.COMPRESSED_PASS, drRatio = 2.4f, drDb = 7.6f, fitR2 = 0.72f,
            attrModeName = HapticAttrMode.USAGE_ACCESSIBILITY.name
        )
        val pass2c = flat2a.copy(
            pathId = MultiPathHapticProbe.PATH_2C_ID, title = "2C",
            verdict = ProbeVerdict.CLINICAL_PASS, drRatio = 4.2f, drDb = 12.5f, fitR2 = 0.91f,
            attrModeName = HapticAttrMode.USAGE_HARDWARE_FEEDBACK.name
        )

        assertEquals(HapticAttrMode.DEFAULT, MultiPathHapticProbe.selectBestAttrModeForZoom(listOf(flat2a)))
        assertEquals(HapticAttrMode.USAGE_ACCESSIBILITY, MultiPathHapticProbe.selectBestAttrModeForZoom(listOf(flat2a, comp2b)))
        assertEquals(HapticAttrMode.USAGE_HARDWARE_FEEDBACK, MultiPathHapticProbe.selectBestAttrModeForZoom(listOf(flat2a, comp2b, pass2c)))

        // Low-amp zoom sweep R² and JSON serialization
        val zoomG = floatArrayOf(0f, 0.02f, 0.03f, 0.045f, 0.06f, 0.075f, 0.095f, 0.115f)
        val zoomR2 = MultiPathHapticProbe.linearR2(ClinicalConstants.LOW_AMP_SWEEP_AMPS, zoomG, 1, 7)
        assertTrue(zoomR2 in 0.40f..0.75f, "expected compressed zoom R², got $zoomR2")
        val zoomResult = flat2a.copy(
            pathId = MultiPathHapticProbe.PATH_2D_ID,
            title = "2D · Low-Amp Zoom",
            perStepG = zoomG,
            sweepAmps = ClinicalConstants.LOW_AMP_SWEEP_AMPS,
            attrModeName = HapticAttrMode.USAGE_ACCESSIBILITY.name,
            verdict = ProbeVerdict.COMPRESSED_PASS
        )
        val caps = DeviceCapabilities(
            hasVibrator = true, hasAmplitudeControl = false, areEnvelopeEffectsSupported = false,
            supportsPathA110Hz = false, resonantFreqHz = Float.NaN, foamMaxGs = Float.NaN, foam110HzGs = Float.NaN,
            imuAccelMaxHz = 405f, imuGyroMaxHz = 405f, totalRamGb = 7.2f, deviceTier = DeviceTier.ERM_UNSUPPORTED_GUARD
        )
        val json = MultiPathProbeReport(
            deviceManufacturer = "realme", deviceModel = "RMX3990", socModel = "SM7435", androidApi = 36,
            capabilities = caps, results = listOf(zoomResult), bestClinicalPathId = MultiPathHapticProbe.PATH_2D_ID,
            timestampMs = 999L
        ).toJson()
        assertTrue(json.contains("\"sweepAmps\": [0,3,6,10,16,24,45,255]"))
        assertTrue(json.contains("\"attrMode\": \"USAGE_ACCESSIBILITY\""))
    }

    @Test
    @DisplayName("VerifiedHapticOverride matches strictly by device model, API level, and clinical/compressed verdict")
    fun verifiedOverrideMatchingAndLegacyMode() {
        val ov = VerifiedHapticOverride(
            deviceModel = "RMX3990",
            androidApi = 36,
            pathId = MultiPathHapticProbe.PATH_2D_ID,
            attrMode = HapticAttrMode.USAGE_ACCESSIBILITY,
            verdict = ProbeVerdict.COMPRESSED_PASS,
            drDb = 11.2f,
            lowAmpMode = true,
            timestampMs = 1_797_620_000_000L
        )
        assertTrue(ov.matches("RMX3990", 36))
        assertFalse(ov.matches("RMX3990", 35))
        assertFalse(ov.matches("CPH2569", 36))
        assertFalse(ov.copy(verdict = ProbeVerdict.FLAT_NO_SCALING).matches("RMX3990", 36))
        assertFalse(ov.copy(verdict = ProbeVerdict.DIAGNOSTIC_SCALED).matches("RMX3990", 36))
        assertFalse(ov.copy(verdict = ProbeVerdict.NO_SIGNAL).matches("RMX3990", 36))

        assertEquals(LraDriverMode.UNSUPPORTED, RealHapticActuator.resolveLegacyAmpMode(false, false))
        assertEquals(LraDriverMode.LEGACY_AMP_CONTROL, RealHapticActuator.resolveLegacyAmpMode(false, true))
        assertEquals(LraDriverMode.LEGACY_AMP_CONTROL, RealHapticActuator.resolveLegacyAmpMode(true, false))

        // safeClampFreq guards inverted and NaN OEM frequency profiles without throwing
        assertEquals(170f, RealHapticActuator.safeClampFreq(170f, 100f, 230f), 1e-4f)
        assertEquals(170f, RealHapticActuator.safeClampFreq(170f, 250f, 100f), 1e-4f)
        assertEquals(170f, RealHapticActuator.safeClampFreq(170f, Float.NaN, 230f), 1e-4f)
        assertEquals(ClinicalConstants.F_EST_DEFAULT_HZ, RealHapticActuator.safeClampFreq(Float.NaN, 100f, 230f), 1e-4f)
    }
}
