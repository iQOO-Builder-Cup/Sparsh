package com.sparsh.sensors

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import com.sparsh.dsp.BandEnergy
import com.sparsh.dsp.Calibrator
import com.sparsh.dsp.ImuRing
import com.sparsh.dsp.model.ClinicalConstants
import com.sparsh.dsp.model.Outcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class ProbeVerdict(val label: String) {
    CLINICAL_PASS("CLINICAL PASS"),
    COMPRESSED_PASS("COMPRESSED"),
    DIAGNOSTIC_SCALED("PWM DIAG ONLY"),
    FLAT_NO_SCALING("FLAT (NO SCALE)"),
    FIXED_BUZZ_OK("BUZZ OK (FIXED)"),
    NO_SIGNAL("NO SIGNAL"),
    API_UNSUPPORTED("UNSUPPORTED"),
    ERROR("ERROR")
}

data class HapticPathProbeResult(
    val pathId: String,
    val title: String,
    val apiSupported: Boolean,
    val verdict: ProbeVerdict,
    val gMinAboveDz: Float,
    val gMax: Float,
    val noiseFloorG: Float,
    val drRatio: Float,
    val drDb: Float,
    val fitR2: Float,
    val spearmanRho: Float,
    val peakHz: Float,
    val imuHz: Float,
    val perStepG: FloatArray,
    val note: String = "",
    val sweepAmps: IntArray = ClinicalConstants.SWEEP_AMPS,
    val attrModeName: String? = null
)

data class MultiPathProbeReport(
    val deviceManufacturer: String,
    val deviceModel: String,
    val socModel: String,
    val androidApi: Int,
    val capabilities: DeviceCapabilities,
    val results: List<HapticPathProbeResult>,
    val bestClinicalPathId: String?,
    val timestampMs: Long
) {
    fun toJson(): String {
        val sb = StringBuilder(2048)
        sb.append("{\n")
        sb.append("  \"manufacturer\": \"").append(esc(deviceManufacturer)).append("\",\n")
        sb.append("  \"model\": \"").append(esc(deviceModel)).append("\",\n")
        sb.append("  \"soc\": \"").append(esc(socModel)).append("\",\n")
        sb.append("  \"api\": ").append(androidApi).append(",\n")
        sb.append("  \"timestampMs\": ").append(timestampMs).append(",\n")
        sb.append("  \"bestClinicalPath\": ")
            .append(if (bestClinicalPathId != null) "\"${esc(bestClinicalPathId)}\"" else "null")
            .append(",\n")
        sb.append("  \"capabilities\": {\n")
        sb.append("    \"tier\": \"").append(capabilities.deviceTier.name).append("\",\n")
        sb.append("    \"vibratorIds\": [").append(capabilities.vibratorIds.joinToString(",")).append("],\n")
        sb.append("    \"hasVibrator\": ").append(capabilities.hasVibrator).append(",\n")
        sb.append("    \"hasAmplitudeControl\": ").append(capabilities.hasAmplitudeControl).append(",\n")
        sb.append("    \"hasFrequencyControl\": ").append(capabilities.hasFrequencyControl).append(",\n")
        sb.append("    \"areEnvelopeEffectsSupported\": ").append(capabilities.areEnvelopeEffectsSupported).append(",\n")
        sb.append("    \"resonantFreqHz\": ").append(fmtNum(capabilities.resonantFreqHz)).append(",\n")
        sb.append("    \"qFactor\": ").append(fmtNum(capabilities.qFactor)).append(",\n")
        sb.append("    \"foam110HzGs\": ").append(fmtNum(capabilities.foam110HzGs)).append(",\n")
        sb.append("    \"foamMaxGs\": ").append(fmtNum(capabilities.foamMaxGs)).append(",\n")
        sb.append("    \"isHapticPlaybackSupported\": ").append(capabilities.isHapticPlaybackSupported).append(",\n")
        sb.append("    \"isHapticGeneratorAvailable\": ").append(capabilities.isHapticGeneratorAvailable).append(",\n")
        sb.append("    \"supportedPrimitives\": [")
            .append(capabilities.supportedPrimitives.joinToString(",") { "\"$it\"" })
            .append("],\n")
        sb.append("    \"imuAccelMaxHz\": ").append(fmtNum(capabilities.imuAccelMaxHz)).append(",\n")
        sb.append("    \"imuGyroMaxHz\": ").append(fmtNum(capabilities.imuGyroMaxHz)).append("\n")
        sb.append("  },\n")
        sb.append("  \"paths\": [\n")
        results.forEachIndexed { idx, r ->
            sb.append("    {\n")
            sb.append("      \"pathId\": \"").append(esc(r.pathId)).append("\",\n")
            sb.append("      \"apiSupported\": ").append(r.apiSupported).append(",\n")
            sb.append("      \"verdict\": \"").append(r.verdict.name).append("\",\n")
            sb.append("      \"gMin\": ").append(fmtNum(r.gMinAboveDz)).append(",\n")
            sb.append("      \"gMax\": ").append(fmtNum(r.gMax)).append(",\n")
            sb.append("      \"noiseFloorG\": ").append(fmtNum(r.noiseFloorG)).append(",\n")
            sb.append("      \"drRatio\": ").append(fmtNum(r.drRatio)).append(",\n")
            sb.append("      \"drDb\": ").append(fmtNum(r.drDb)).append(",\n")
            sb.append("      \"fitR2\": ").append(fmtNum(r.fitR2)).append(",\n")
            sb.append("      \"spearmanRho\": ").append(fmtNum(r.spearmanRho)).append(",\n")
            sb.append("      \"peakHz\": ").append(fmtNum(r.peakHz)).append(",\n")
            sb.append("      \"imuHz\": ").append(fmtNum(r.imuHz)).append(",\n")
            sb.append("      \"perStepG\": [")
                .append(r.perStepG.joinToString(",") { String.format(Locale.US, "%.4f", it) })
                .append("],\n")
            if (r.perStepG.size == r.sweepAmps.size) {
                sb.append("      \"sweepAmps\": [")
                    .append(r.sweepAmps.joinToString(","))
                    .append("],\n")
            }
            if (r.attrModeName != null) {
                sb.append("      \"attrMode\": \"").append(esc(r.attrModeName)).append("\",\n")
            }
            sb.append("      \"note\": \"").append(esc(r.note)).append("\"\n")
            sb.append("    }").append(if (idx < results.lastIndex) "," else "").append("\n")
        }
        sb.append("  ]\n")
        sb.append("}")
        return sb.toString()
    }

    private fun fmtNum(v: Float): String = if (v.isFinite()) String.format(Locale.US, "%.4f", v) else "null"
    private fun esc(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ")
}

/**
 * Automated closed-loop IMU probe across ALL Android haptic API pathways.
 * Proves empirically (via 400-500 Hz IMU FFT g_rms) which doors produce genuine amplitude scaling
 * on any OEM device (OnePlus, Realme, Nothing, iQOO 16).
 */
class MultiPathHapticProbe(
    private val context: Context,
    private val haptics: RealHapticActuator,
    private val imu: ImuSource
) {
    private val audioHaptic = AudioHapticOggActuator(context)

    suspend fun runAll(onProgress: (String) -> Unit = {}): MultiPathProbeReport {
        val caps = DeviceCapabilityProfiler.probe(context)
        val vib = haptics.rawVibrator()
        val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL.ifBlank { Build.HARDWARE }
        } else {
            Build.HARDWARE
        }
        val results = mutableListOf<HapticPathProbeResult>()

        // 1A. API 36 WaveformEnvelopeBuilder (FOAM)
        onProgress("1/10 Probing API 36 FOAM Envelope…")
        val cap1a = haptics.probe()
        if (Build.VERSION.SDK_INT >= 36 && cap1a.mode == com.sparsh.dsp.model.LraDriverMode.API_36_ENVELOPE) {
            results += runSweep(
                pathId = "PATH_1A_FOAM_ENVELOPE",
                title = "1A · API 36 FOAM Envelope",
                isPwm = false,
                note = "target=${cap1a.targetFreqHz.toInt()} Hz",
                fire = { amp, dur -> haptics.pulse(amp, dur) },
                stop = { haptics.cancel() }
            )
        } else {
            results += unsupported("PATH_1A_FOAM_ENVELOPE", "1A · API 36 FOAM Envelope", "env=${caps.areEnvelopeEffectsSupported}")
        }

        // 1B. API 36 BasicEnvelopeBuilder
        onProgress("2/10 Probing API 36 Basic Envelope…")
        if (Build.VERSION.SDK_INT >= 36 && caps.areEnvelopeEffectsSupported) {
            results += runSweep(
                pathId = "PATH_1B_BASIC_ENVELOPE",
                title = "1B · API 36 Basic Envelope",
                isPwm = false,
                note = "sharpness=0.5",
                fire = { amp, dur -> haptics.pulseBasicEnvelope(amp, dur, HapticAttrMode.DEFAULT, 0.5f) },
                stop = { haptics.cancel() }
            )
        } else {
            results += unsupported("PATH_1B_BASIC_ENVELOPE", "1B · API 36 Basic Envelope", "env=${caps.areEnvelopeEffectsSupported}")
        }

        // 2A. AOSP createOneShot (Default attributes) — run even when amp=false to empirically test scaling
        onProgress("3/10 Probing AOSP createOneShot (Default)…")
        if (vib != null && caps.hasVibrator) {
            results += runSweep(
                pathId = PATH_2A_ID,
                title = "2A · AOSP Amp (Default)",
                isPwm = false,
                apiSupported = caps.hasAmplitudeControl,
                note = if (caps.hasAmplitudeControl) "amp=true" else "amp=false (bypass test)",
                attrModeName = HapticAttrMode.DEFAULT.name,
                fire = { amp, dur -> haptics.pulseAospAmp(amp, dur, HapticAttrMode.DEFAULT) },
                stop = { haptics.cancel() }
            )
        } else {
            results += unsupported(PATH_2A_ID, "2A · AOSP Amp (Default)", "no vibrator")
        }

        // 2B. AOSP createOneShot + USAGE_ACCESSIBILITY (run even when amp=false to test OEM compression bypass)
        onProgress("4/10 Probing AOSP Amp (USAGE_ACCESSIBILITY)…")
        if (canRunAttributeBypassProbe(vib != null, caps.hasVibrator, Build.VERSION.SDK_INT)) {
            results += runSweep(
                pathId = PATH_2B_ID,
                title = "2B · AOSP Amp (Accessibility)",
                isPwm = false,
                apiSupported = caps.hasAmplitudeControl,
                note = if (caps.hasAmplitudeControl) "API 33+ VibrationAttributes" else "API 33+ VibrationAttributes (amp=false bypass test)",
                attrModeName = HapticAttrMode.USAGE_ACCESSIBILITY.name,
                fire = { amp, dur -> haptics.pulseAospAmp(amp, dur, HapticAttrMode.USAGE_ACCESSIBILITY) },
                stop = { haptics.cancel() }
            )
        } else {
            results += unsupported(PATH_2B_ID, "2B · AOSP Amp (Accessibility)", "api=${Build.VERSION.SDK_INT}, vib=${caps.hasVibrator}")
        }

        // 2C. AOSP createOneShot + USAGE_HARDWARE_FEEDBACK (run even when amp=false to test OEM compression bypass)
        onProgress("5/10 Probing AOSP Amp (HW_FEEDBACK)…")
        if (canRunAttributeBypassProbe(vib != null, caps.hasVibrator, Build.VERSION.SDK_INT)) {
            results += runSweep(
                pathId = PATH_2C_ID,
                title = "2C · AOSP Amp (HW Feedback)",
                isPwm = false,
                apiSupported = caps.hasAmplitudeControl,
                note = if (caps.hasAmplitudeControl) "API 33+ VibrationAttributes" else "API 33+ VibrationAttributes (amp=false bypass test)",
                attrModeName = HapticAttrMode.USAGE_HARDWARE_FEEDBACK.name,
                fire = { amp, dur -> haptics.pulseAospAmp(amp, dur, HapticAttrMode.USAGE_HARDWARE_FEEDBACK) },
                stop = { haptics.cancel() }
            )
        } else {
            results += unsupported(PATH_2C_ID, "2C · AOSP Amp (HW Feedback)", "api=${Build.VERSION.SDK_INT}, vib=${caps.hasVibrator}")
        }

        // 2D. Low-Amp Zoom [0, 3, 6, 10, 16, 24, 45, 255] using the best attribute mode from 2A/2B/2C
        val bestZoomAttr = selectBestAttrModeForZoom(results)
        onProgress("6/10 Probing Low-Amp Zoom (${bestZoomAttr.label})…")
        if (vib != null && caps.hasVibrator) {
            results += runSweep(
                pathId = PATH_2D_ID,
                title = "2D · Low-Amp Zoom (${bestZoomAttr.label})",
                isPwm = false,
                apiSupported = caps.hasAmplitudeControl,
                sweepAmps = ClinicalConstants.LOW_AMP_SWEEP_AMPS,
                note = "attr=${bestZoomAttr.name} low-amp [0,3,6,10,16,24,45,255]",
                attrModeName = bestZoomAttr.name,
                fire = { amp, dur -> haptics.pulseAospAmp(amp, dur, bestZoomAttr) },
                stop = { haptics.cancel() }
            )
        } else {
            results += unsupported(PATH_2D_ID, "2D · Low-Amp Zoom", "no vibrator")
        }

        // 3. Audio-Coupled Haptics (ANDROID_HAPTIC=1 silent-L/R + 110 Hz sine)
        // MediaPlayer audio pipeline startup can take 50-150 ms, so use a 450 ms clip with 180 ms trim.
        onProgress("7/10 Probing Audio-Coupled 110 Hz OGG…")
        if (audioHaptic.isSupported()) {
            val mediaVolPct = readMediaVolumePct()
            results += runSweep(
                pathId = "PATH_3_AUDIO_HAPTIC_110HZ",
                title = "3 · Audio-Haptic 110Hz OGG",
                isPwm = false,
                onMs = 450,
                offMs = 120,
                trimMs = 180,
                note = "ANDROID_HAPTIC=1 silent Ch0 · mediaVol=${mediaVolPct}%",
                fire = { amp, dur -> audioHaptic.pulse(amp, dur) },
                stop = { audioHaptic.cancel() }
            )
        } else {
            results += unsupported(
                "PATH_3_AUDIO_HAPTIC_110HZ",
                "3 · Audio-Haptic 110Hz OGG",
                "isHapticPlaybackSupported=${caps.isHapticPlaybackSupported}"
            )
        }

        // 4. Composition Scaled Primitives
        onProgress("8/10 Probing Composition Primitives…")
        val primPair = pickBestPrimitive(vib)
        if (vib != null && primPair != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val (primId, primName) = primPair
            results += runSweep(
                pathId = "PATH_4_COMPOSITION_PRIMITIVES",
                title = "4 · Composition ($primName)",
                isPwm = false,
                onMs = 200,
                offMs = 100,
                trimMs = 20,
                note = "prim=$primName scale=0.08..1.0",
                fire = { amp, _ -> fireScaledPrimitiveBurst(vib, primId, amp) },
                stop = { haptics.cancel() }
            )
        } else {
            results += unsupported(
                "PATH_4_COMPOSITION_PRIMITIVES",
                "4 · Composition Primitives",
                "supported=${caps.supportedPrimitives.joinToString(",")}"
            )
        }

        // 5. Micro-PWM Duty-Cycle Burst (DIAGNOSTIC ONLY — never clinical SVPT)
        onProgress("9/10 Probing Micro-PWM Diagnostic…")
        if (vib != null && caps.hasVibrator) {
            results += runSweep(
                pathId = "PATH_5_PWM_DIAGNOSTIC",
                title = "5 · Micro-PWM (Diagnostic Only)",
                isPwm = true,
                note = "duty 10%..100% (non-clinical)",
                fire = { amp, dur -> firePwmBurst(vib, amp, dur) },
                stop = { haptics.cancel() }
            )
        } else {
            results += unsupported("PATH_5_PWM_DIAGNOSTIC", "5 · Micro-PWM (Diagnostic Only)", "no vibrator")
        }

        // 6. Raw DEFAULT_AMPLITUDE Motor Sanity Buzz
        onProgress("10/10 Probing Raw Motor Buzz (DEFAULT)…")
        if (vib != null && caps.hasVibrator) {
            results += runSingleRawBuzz()
        } else {
            results += unsupported("RAW_DEFAULT_BUZZ", "Raw Motor Sanity Buzz", "no vibrator")
        }

        val bestClinical = results
            .filter { it.verdict == ProbeVerdict.CLINICAL_PASS || it.verdict == ProbeVerdict.COMPRESSED_PASS }
            .sortedWith(
                compareBy<HapticPathProbeResult> { if (it.verdict == ProbeVerdict.CLINICAL_PASS) 0 else 1 }
                    .thenByDescending { it.drDb }
                    .thenByDescending { it.fitR2 }
            )
            .firstOrNull()?.pathId

        onProgress("Probe complete (${results.size} paths measured)")
        return MultiPathProbeReport(
            deviceManufacturer = Build.MANUFACTURER ?: "Android",
            deviceModel = Build.MODEL ?: "Unknown",
            socModel = soc,
            androidApi = Build.VERSION.SDK_INT,
            capabilities = caps,
            results = results,
            bestClinicalPathId = bestClinical,
            timestampMs = System.currentTimeMillis()
        )
    }

    private fun readMediaVolumePct(): Int {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return -1
        return runCatching {
            val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            (cur * 100f / max).roundToInt().coerceIn(0, 100)
        }.getOrDefault(-1)
    }

    private suspend fun runSweep(
        pathId: String,
        title: String,
        isPwm: Boolean,
        apiSupported: Boolean = true,
        sweepAmps: IntArray = ClinicalConstants.SWEEP_AMPS,
        onMs: Int = ClinicalConstants.SWEEP_ON_MS,
        offMs: Int = 80,
        trimMs: Int = ClinicalConstants.SWEEP_TRIM_MS,
        note: String,
        attrModeName: String? = null,
        fire: (cmdAmp: Int, durationMs: Int) -> Long,
        stop: () -> Unit
    ): HapticPathProbeResult {
        val imuRes = imu.start()
        if (imuRes is Outcome.Unavailable) {
            return errorRow(pathId, title, "IMU unavailable: ${imuRes.code}")
        }
        val pulseOnNs = LongArray(sweepAmps.size)
        try {
            delay(160L)
            for (slot in sweepAmps.indices) {
                val amp = sweepAmps[slot]
                pulseOnNs[slot] = if (amp == 0) {
                    SystemClock.elapsedRealtimeNanos()
                } else {
                    fire(amp, onMs)
                }
                delay((onMs + offMs).toLong())
            }
            delay(80L)
            stop()
            return withContext(Dispatchers.Default) {
                analyzeRingSweep(
                    pathId = pathId,
                    title = title,
                    apiSupported = apiSupported,
                    isPwm = isPwm,
                    note = note,
                    ring = imu.ring,
                    pulseOnNs = pulseOnNs,
                    trimMs = trimMs,
                    sweepAmps = sweepAmps,
                    attrModeName = attrModeName
                )
            }
        } catch (t: Throwable) {
            return errorRow(pathId, title, t.message ?: t.javaClass.simpleName)
        } finally {
            runCatching { stop() }
            runCatching { imu.stop() }
        }
    }

    private suspend fun runSingleRawBuzz(): HapticPathProbeResult {
        val imuRes = imu.start()
        if (imuRes is Outcome.Unavailable) {
            return errorRow("RAW_DEFAULT_BUZZ", "Raw Motor Sanity Buzz", "IMU unavailable: ${imuRes.code}")
        }
        try {
            delay(160L)
            val tBase = SystemClock.elapsedRealtimeNanos()
            delay(200L)
            val tBuzz = haptics.rawBuzzDefault(160)
            delay(240L)
            haptics.cancel()
            return withContext(Dispatchers.Default) {
                val ring = imu.ring
                val energy = BandEnergy(ClinicalConstants.FFT_N)
                val fsHz = estimateFs(ring)
                if (fsHz < 50f) {
                    return@withContext errorRow("RAW_DEFAULT_BUZZ", "Raw Motor Sanity Buzz", "low IMU rate $fsHz")
                }
                val winSamples = max(8, (ClinicalConstants.WINDOW_S * fsHz).roundToInt()).coerceAtMost(energy.n)
                val halfFft = energy.n ushr 1
                val kMin = ceil(ClinicalConstants.BAND_FLOOR_HZ * energy.n / fsHz).toInt().coerceIn(1, halfFft)
                val halfBand = ceil(3.0 * energy.n / winSamples.toDouble()).toInt().coerceAtLeast(3)
                val p0 = DoubleArray(halfFft + 1)
                val p1 = DoubleArray(halfFft + 1)
                val s0 = slotSpectrum(ring, energy, tBase, winSamples, p0)
                val s1 = slotSpectrum(ring, energy, tBuzz, winSamples, p1)
                var kStar = kMin
                var maxDiff = -1.0
                for (k in kMin..halfFft) {
                    val d = max(p1[k] - p0[k], 0.0)
                    if (d > maxDiff) { maxDiff = d; kStar = k }
                }
                val e0 = if (s0 > 0) energy.bandEnergyG2(p0, s0, kStar, halfBand, kMin) else 1e-8
                val e1 = if (s1 > 0) energy.bandEnergyG2(p1, s1, kStar, halfBand, kMin) else 0.0
                val nf = sqrt(max(e0, 1e-12)).toFloat()
                val gBuzz = sqrt(max(e1 - e0, 0.0)).toFloat()
                val peakHz = (kStar.toDouble() * fsHz / energy.n).toFloat()
                val verdict = if (gBuzz >= 0.05f) ProbeVerdict.FIXED_BUZZ_OK else ProbeVerdict.NO_SIGNAL
                HapticPathProbeResult(
                    pathId = "RAW_DEFAULT_BUZZ",
                    title = "Raw Motor Sanity Buzz",
                    apiSupported = true,
                    verdict = verdict,
                    gMinAboveDz = gBuzz,
                    gMax = gBuzz,
                    noiseFloorG = nf,
                    drRatio = 1f,
                    drDb = 0f,
                    fitR2 = 0f,
                    spearmanRho = 0f,
                    peakHz = peakHz,
                    imuHz = fsHz,
                    perStepG = floatArrayOf(0f, gBuzz),
                    note = "DEFAULT_AMPLITUDE 160ms"
                )
            }
        } catch (t: Throwable) {
            return errorRow("RAW_DEFAULT_BUZZ", "Raw Motor Sanity Buzz", t.message ?: "error")
        } finally {
            runCatching { haptics.cancel() }
            runCatching { imu.stop() }
        }
    }

    private fun pickBestPrimitive(vib: Vibrator?): Pair<Int, String>? {
        if (vib == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val candidates = mutableListOf<Pair<Int, String>>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            candidates += VibrationEffect.Composition.PRIMITIVE_LOW_TICK to "LOW_TICK"
            candidates += VibrationEffect.Composition.PRIMITIVE_SPIN to "SPIN"
            candidates += VibrationEffect.Composition.PRIMITIVE_THUD to "THUD"
        }
        candidates += VibrationEffect.Composition.PRIMITIVE_TICK to "TICK"
        candidates += VibrationEffect.Composition.PRIMITIVE_CLICK to "CLICK"
        val ids = candidates.map { it.first }.toIntArray()
        val ok = runCatching { vib.arePrimitivesSupported(*ids) }.getOrNull() ?: return null
        for (i in candidates.indices) {
            if (i < ok.size && ok[i]) return candidates[i]
        }
        return null
    }

    private fun fireScaledPrimitiveBurst(vib: Vibrator, primId: Int, cmdAmp: Int): Long {
        val tNs = SystemClock.elapsedRealtimeNanos()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || cmdAmp <= 0) return tNs
        val scale = (cmdAmp.coerceIn(1, 255) / 255f).coerceIn(0.05f, 1.0f)
        val comp = VibrationEffect.startComposition()
        // Chain 16 rapid scaled primitives across ~180-240 ms so the 100 ms FFT window sits inside the burst.
        for (k in 0 until 16) {
            comp.addPrimitive(primId, scale, if (k == 0) 0 else 6)
        }
        val fireNs = SystemClock.elapsedRealtimeNanos()
        vib.vibrate(comp.compose())
        return fireNs
    }

    private fun firePwmBurst(vib: Vibrator, cmdAmp: Int, durationMs: Int): Long {
        val tNs = SystemClock.elapsedRealtimeNanos()
        if (cmdAmp <= 0) return tNs
        val duty = (cmdAmp.coerceIn(1, 255) / 255.0).coerceIn(0.10, 1.0)
        val periodMs = 20L
        val onMs = (periodMs * duty).roundToInt().toLong().coerceIn(2L, periodMs)
        val offMs = (periodMs - onMs).coerceAtLeast(0L)
        val fireNs = SystemClock.elapsedRealtimeNanos()
        if (offMs == 0L) {
            vib.vibrate(VibrationEffect.createOneShot(durationMs.toLong(), VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            val cycles = (durationMs / periodMs).toInt().coerceIn(2, 12)
            val timings = LongArray(1 + cycles * 2)
            timings[0] = 0L
            for (c in 0 until cycles) {
                timings[1 + c * 2] = onMs
                timings[2 + c * 2] = offMs
            }
            vib.vibrate(VibrationEffect.createWaveform(timings, -1))
        }
        return fireNs
    }

    private fun estimateFs(ring: ImuRing): Float {
        val n = ring.size()
        if (n < 16) return 0f
        val copyN = min(n, 4096)
        val ts = LongArray(copyN)
        val deltas = LongArray(copyN)
        ring.copyTimestamps(n - copyN, copyN, ts)
        return Calibrator().estimateSampleRateHz(ts, copyN, deltas)
    }

    private fun slotSpectrum(
        ring: ImuRing,
        energy: BandEnergy,
        pulseOnNs: Long,
        winSamples: Int,
        outPower: DoubleArray,
        trimMs: Int = ClinicalConstants.SWEEP_TRIM_MS
    ): Double {
        val trimStart = pulseOnNs + (trimMs * 1_000_000L)
        val startIdx = ring.indexAtOrAfter(trimStart)
        if (startIdx < 0 || startIdx + winSamples > ring.size()) return 0.0
        val ax = FloatArray(winSamples)
        val ay = FloatArray(winSamples)
        val az = FloatArray(winSamples)
        ring.copyAccel(startIdx, winSamples, ax, ay, az)
        return energy.spectrum(ax, ay, az, winSamples, outPower)
    }

    private fun analyzeRingSweep(
        pathId: String,
        title: String,
        apiSupported: Boolean,
        isPwm: Boolean,
        note: String,
        ring: ImuRing,
        pulseOnNs: LongArray,
        trimMs: Int = ClinicalConstants.SWEEP_TRIM_MS,
        sweepAmps: IntArray = ClinicalConstants.SWEEP_AMPS,
        attrModeName: String? = null
    ): HapticPathProbeResult {
        if (sweepAmps.size != 8 || pulseOnNs.size != 8) {
            return errorRow(pathId, title, "invalid sweep size")
        }
        val fsHz = estimateFs(ring)
        if (!fsHz.isFinite() || fsHz < 50f) {
            return errorRow(pathId, title, "IMU rate too low ($fsHz Hz)")
        }
        val energy = BandEnergy(ClinicalConstants.FFT_N)
        val winSamples = max(8, (ClinicalConstants.WINDOW_S * fsHz).roundToInt()).coerceAtMost(energy.n)
        val halfFft = energy.n ushr 1
        val kMin = ceil(ClinicalConstants.BAND_FLOOR_HZ * energy.n / fsHz).toInt().coerceIn(1, halfFft)
        val halfBand = ceil(3.0 * energy.n / winSamples.toDouble()).toInt().coerceAtLeast(3)

        val p0 = DoubleArray(halfFft + 1)
        val pMax = DoubleArray(halfFft + 1)
        val pSlot = DoubleArray(halfFft + 1)
        val s0 = slotSpectrum(ring, energy, pulseOnNs[0], winSamples, p0, trimMs)
        val sMax = slotSpectrum(ring, energy, pulseOnNs[7], winSamples, pMax, trimMs)
        if (s0 <= 0.0 || sMax <= 0.0) {
            return errorRow(pathId, title, "insufficient IMU window")
        }

        var kStar = kMin
        var maxDiff = -1.0
        for (k in kMin..halfFft) {
            val diff = max(pMax[k] - p0[k], 0.0)
            if (diff > maxDiff) { maxDiff = diff; kStar = k }
        }
        val peakHz = (kStar.toDouble() * fsHz / energy.n).toFloat()
        val e0 = energy.bandEnergyG2(p0, s0, kStar, halfBand, kMin)
        val nf = sqrt(max(e0, 1e-12)).toFloat()

        val rawG = FloatArray(8)
        rawG[0] = 0f
        for (slot in 1..7) {
            val s2 = if (slot == 7) sMax else slotSpectrum(ring, energy, pulseOnNs[slot], winSamples, pSlot, trimMs)
            val arr = if (slot == 7) pMax else pSlot
            val eSlot = if (s2 > 0.0) energy.bandEnergyG2(arr, s2, kStar, halfBand, kMin) else 0.0
            rawG[slot] = sqrt(max(eSlot - e0, 0.0)).toFloat()
        }

        var dzIdx = 7
        for (i in 1..7) {
            var allPass = true
            for (j in i..7) {
                val snr = 20.0 * log10(max(rawG[j].toDouble(), 1e-12) / max(nf.toDouble(), 1e-9))
                if (snr < ClinicalConstants.DEADZONE_SNR_DB) { allPass = false; break }
            }
            if (allPass) { dzIdx = i; break }
        }

        val gMax = rawG[7]
        val gMin = rawG[dzIdx]
        val drRatio = if (dzIdx < 7 && gMin > 1e-6f) (gMax / gMin) else 1f
        val drDb = (20.0 * log10(max(drRatio.toDouble(), 1.0))).toFloat()
        val fitR2 = linearR2(sweepAmps, rawG, dzIdx, 7)
        val rho = spearmanRho(rawG, 1, 7)
        val verdict = classifyVerdict(gMax, drRatio, fitR2, rho, isPwm)

        return HapticPathProbeResult(
            pathId = pathId,
            title = title,
            apiSupported = apiSupported,
            verdict = verdict,
            gMinAboveDz = gMin,
            gMax = gMax,
            noiseFloorG = nf,
            drRatio = drRatio,
            drDb = drDb,
            fitR2 = fitR2,
            spearmanRho = rho,
            peakHz = peakHz,
            imuHz = fsHz,
            perStepG = rawG,
            note = note,
            sweepAmps = sweepAmps.copyOf(),
            attrModeName = attrModeName
        )
    }

    private fun unsupported(pathId: String, title: String, note: String) = HapticPathProbeResult(
        pathId = pathId,
        title = title,
        apiSupported = false,
        verdict = ProbeVerdict.API_UNSUPPORTED,
        gMinAboveDz = 0f,
        gMax = 0f,
        noiseFloorG = 0f,
        drRatio = 1f,
        drDb = 0f,
        fitR2 = 0f,
        spearmanRho = 0f,
        peakHz = 0f,
        imuHz = 0f,
        perStepG = FloatArray(8),
        note = note
    )

    private fun errorRow(pathId: String, title: String, note: String) = HapticPathProbeResult(
        pathId = pathId,
        title = title,
        apiSupported = true,
        verdict = ProbeVerdict.ERROR,
        gMinAboveDz = 0f,
        gMax = 0f,
        noiseFloorG = 0f,
        drRatio = 1f,
        drDb = 0f,
        fitR2 = 0f,
        spearmanRho = 0f,
        peakHz = 0f,
        imuHz = 0f,
        perStepG = FloatArray(8),
        note = note
    )

    companion object {
        const val PATH_2A_ID = "PATH_2A_AOSP_DEFAULT"
        const val PATH_2B_ID = "PATH_2B_AOSP_ACCESSIBILITY"
        const val PATH_2C_ID = "PATH_2C_AOSP_HW_FEEDBACK"
        const val PATH_2D_ID = "PATH_2D_LOW_AMP_ZOOM"

        fun canRunAttributeBypassProbe(hasVibratorService: Boolean, hasVibrator: Boolean, sdkInt: Int): Boolean =
            hasVibratorService && hasVibrator && sdkInt >= Build.VERSION_CODES.TIRAMISU

        fun attrModeForPath(pathId: String?): HapticAttrMode = when (pathId) {
            PATH_2B_ID -> HapticAttrMode.USAGE_ACCESSIBILITY
            PATH_2C_ID -> HapticAttrMode.USAGE_HARDWARE_FEEDBACK
            else -> HapticAttrMode.DEFAULT
        }

        fun selectBestAttrModeForZoom(results: List<HapticPathProbeResult>): HapticAttrMode {
            val candidates = results.filter {
                it.pathId == PATH_2A_ID || it.pathId == PATH_2B_ID || it.pathId == PATH_2C_ID
            }.filter { it.verdict != ProbeVerdict.API_UNSUPPORTED && it.verdict != ProbeVerdict.ERROR }
            val best = candidates.sortedWith(
                compareBy<HapticPathProbeResult> {
                    when (it.verdict) {
                        ProbeVerdict.CLINICAL_PASS -> 0
                        ProbeVerdict.COMPRESSED_PASS -> 1
                        ProbeVerdict.FLAT_NO_SCALING -> 2
                        else -> 3
                    }
                }
                    .thenByDescending { it.drDb }
                    .thenByDescending { it.fitR2 }
                    .thenBy {
                        when (it.pathId) {
                            PATH_2A_ID -> 0
                            PATH_2B_ID -> 1
                            PATH_2C_ID -> 2
                            else -> 3
                        }
                    }
            ).firstOrNull() ?: return HapticAttrMode.DEFAULT
            return best.attrModeName?.let { name -> runCatching { HapticAttrMode.valueOf(name) }.getOrNull() }
                ?: attrModeForPath(best.pathId)
        }

        fun classifyVerdict(
            gMax: Float,
            drRatio: Float,
            fitR2: Float,
            spearmanRho: Float,
            isPwm: Boolean
        ): ProbeVerdict {
            if (gMax < ClinicalConstants.MIN_G_FREE_255.toFloat()) return ProbeVerdict.NO_SIGNAL
            if (drRatio < ClinicalConstants.MIN_DYNAMIC_RANGE_RATIO.toFloat()) return ProbeVerdict.FLAT_NO_SCALING
            if (isPwm) {
                return if (spearmanRho >= 0.70f) ProbeVerdict.DIAGNOSTIC_SCALED else ProbeVerdict.FLAT_NO_SCALING
            }
            if (drRatio >= ClinicalConstants.OPTIMAL_DYNAMIC_RANGE_RATIO.toFloat() && fitR2 >= 0.85f && spearmanRho >= 0.85f) {
                return ProbeVerdict.CLINICAL_PASS
            }
            if (spearmanRho >= 0.70f && fitR2 >= 0.45f) {
                return ProbeVerdict.COMPRESSED_PASS
            }
            return ProbeVerdict.FLAT_NO_SCALING
        }

        fun linearR2(x: IntArray, y: FloatArray, from: Int, to: Int): Float {
            val count = to - from + 1
            if (count < 2) return 0f
            var mx = 0.0; var my = 0.0
            for (i in from..to) { mx += x[i]; my += y[i] }
            mx /= count; my /= count
            var sxx = 0.0; var syy = 0.0; var sxy = 0.0
            for (i in from..to) {
                val dx = x[i] - mx
                val dy = y[i] - my
                sxx += dx * dx; syy += dy * dy; sxy += dx * dy
            }
            if (sxx <= 1e-12 || syy <= 1e-12) return 0f
            val r = sxy / sqrt(sxx * syy)
            return (r * r).toFloat().coerceIn(0f, 1f)
        }

        fun spearmanRho(y: FloatArray, from: Int, to: Int): Float {
            val n = to - from + 1
            if (n < 2) return 0f
            val slice = FloatArray(n) { y[from + it] }
            val ranksY = averageRanks(slice)
            val ranksX = DoubleArray(n) { it + 1.0 }
            var mx = 0.0; var my = 0.0
            for (i in 0 until n) { mx += ranksX[i]; my += ranksY[i] }
            mx /= n; my /= n
            var sxx = 0.0; var syy = 0.0; var sxy = 0.0
            for (i in 0 until n) {
                val dx = ranksX[i] - mx
                val dy = ranksY[i] - my
                sxx += dx * dx; syy += dy * dy; sxy += dx * dy
            }
            if (sxx <= 1e-12 || syy <= 1e-12) return 0f
            return (sxy / sqrt(sxx * syy)).toFloat().coerceIn(-1f, 1f)
        }

        private fun averageRanks(vals: FloatArray): DoubleArray {
            val n = vals.size
            val order = (0 until n).sortedBy { vals[it] }
            val ranks = DoubleArray(n)
            var i = 0
            while (i < n) {
                var j = i
                while (j + 1 < n && vals[order[j + 1]] == vals[order[i]]) j++
                val avgRank = (i + j) / 2.0 + 1.0
                for (k in i..j) ranks[order[k]] = avgRank
                i = j + 1
            }
            return ranks
        }
    }
}
