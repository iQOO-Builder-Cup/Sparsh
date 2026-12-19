package com.sparsh.sensors

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.sparsh.dsp.model.ClinicalConstants
import com.sparsh.dsp.model.LraDriverMode
import kotlin.math.ceil

enum class HapticAttrMode(val label: String) {
    DEFAULT("Default"),
    USAGE_ACCESSIBILITY("Accessibility"),
    USAGE_HARDWARE_FEEDBACK("HW Feedback"),
    USAGE_ALARM("Alarm")
}

data class VerifiedHapticOverride(
    val deviceModel: String,
    val androidApi: Int,
    val pathId: String,
    val attrMode: HapticAttrMode,
    val verdict: ProbeVerdict,
    val drDb: Float,
    val lowAmpMode: Boolean,
    val timestampMs: Long
) {
    val isUsableForSvpt: Boolean
        get() = verdict == ProbeVerdict.CLINICAL_PASS || verdict == ProbeVerdict.COMPRESSED_PASS

    fun matches(model: String, api: Int): Boolean =
        isUsableForSvpt && deviceModel == model && androidApi == api
}

data class HapticCapability(
    val mode: LraDriverMode,
    val targetFreqHz: Float,
    val resonantFreqHz: Float,
    val minFreqHz: Float,
    val maxFreqHz: Float,
    val maxOutputAccelerationGs: Float,
    val foam110HzGs: Float,
    val envelopeMaxPoints: Int,
    val envelopeMinPointMs: Long,
    val envelopeMaxPointMs: Long,
    val envelopeMaxDurationMs: Long
)

interface HapticActuator {
    fun probe(): HapticCapability
    /** cmdAmp in 1..255 (0 = sham, never vibrates). Returns elapsedRealtimeNanos read immediately before vibrate(). */
    fun pulse(cmdAmp: Int, durationMs: Int, freqOverrideHz: Float? = null): Long
    fun cancel()
}

/**
 * FR-01: Runtime capability-probed Android 16 WaveformEnvelopeBuilder (Path 1A, 110 Hz FOAM >= 0.8g),
 * BasicEnvelopeBuilder (Path 1B), and legacy amplitude fallback (Path 2) with optional API 33+ VibrationAttributes.
 */
class RealHapticActuator(
    context: Context,
    @Volatile var attrMode: HapticAttrMode = HapticAttrMode.DEFAULT,
    vibratorId: Int? = null,
    @Volatile var imuVerifiedLegacyAmp: Boolean = false,
    @Volatile var allowFixedVibratorFallback: Boolean = false
) : HapticActuator {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val mgr = context.getSystemService(VibratorManager::class.java)
        if (vibratorId != null && mgr != null) {
            runCatching { mgr.getVibrator(vibratorId) }.getOrElse { mgr.defaultVibrator }
        } else {
            mgr?.defaultVibrator
        }
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    @Volatile
    private var cachedCap: HapticCapability? = null

    fun rawVibrator(): Vibrator? = vibrator

    fun applyVerifiedOverride(imuVerifiedLegacyAmp: Boolean, attrMode: HapticAttrMode) {
        this.imuVerifiedLegacyAmp = imuVerifiedLegacyAmp
        this.attrMode = attrMode
        this.cachedCap = null
    }

    override fun probe(): HapticCapability {
        val vib = vibrator
        if (vib == null || !vib.hasVibrator()) {
            return unsupported().also { cachedCap = it }
        }

        val resonant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { vib.resonantFrequency }.getOrDefault(Float.NaN)
        } else {
            Float.NaN
        }

        if (Build.VERSION.SDK_INT >= 36) {
            try {
                if (vib.areEnvelopeEffectsSupported()) {
                    val fp = vib.frequencyProfile
                    val info = vib.envelopeEffectInfo
                    if (fp != null && info != null) {
                        val minF = fp.minFrequencyHz
                        val maxF = fp.maxFrequencyHz
                        val maxG = fp.maxOutputAccelerationGs
                        val foam110 = runCatching { fp.getOutputAccelerationGs(ClinicalConstants.F_PATH_A_TARGET_HZ) }
                            .getOrDefault(0f)

                        val preferredTarget = if (foam110.isFinite() && foam110 >= 0.8f) {
                            ClinicalConstants.F_PATH_A_TARGET_HZ
                        } else {
                            val baseTarget = if (resonant.isFinite() && resonant > 0f) resonant else ClinicalConstants.F_EST_DEFAULT_HZ
                            baseTarget.coerceIn(130f, 230f)
                        }
                        val targetF = safeClampFreq(preferredTarget, minF, maxF)

                        val minPtMs = info.minControlPointDurationMillis
                        val maxPtMs = info.maxControlPointDurationMillis
                        val maxDurMs = info.maxDurationMillis
                        val maxSize = info.maxSize
                        val holdMs = 500L - 30L
                        val holdSegments = if (maxPtMs > 0L) ceil(holdMs.toDouble() / maxPtMs.toDouble()).toInt().coerceAtLeast(1) else 1
                        val neededPoints = 2 + holdSegments
                        if (targetF in 60f..400f && minPtMs <= 15L && maxDurMs >= 500L && maxSize >= neededPoints) {
                            return HapticCapability(
                                mode = LraDriverMode.API_36_ENVELOPE,
                                targetFreqHz = targetF,
                                resonantFreqHz = resonant,
                                minFreqHz = minF,
                                maxFreqHz = maxF,
                                maxOutputAccelerationGs = maxG,
                                foam110HzGs = foam110,
                                envelopeMaxPoints = maxSize,
                                envelopeMinPointMs = minPtMs,
                                envelopeMaxPointMs = maxPtMs,
                                envelopeMaxDurationMs = maxDurMs
                            ).also { cachedCap = it }
                        }
                    }
                    // Path 1B: BasicEnvelopeBuilder supported even without full FOAM WaveformEnvelopeBuilder profile
                    return HapticCapability(
                        mode = LraDriverMode.API_36_BASIC_ENVELOPE,
                        targetFreqHz = if (resonant.isFinite() && resonant > 0f) resonant else ClinicalConstants.F_EST_DEFAULT_HZ,
                        resonantFreqHz = resonant,
                        minFreqHz = Float.NaN,
                        maxFreqHz = Float.NaN,
                        maxOutputAccelerationGs = Float.NaN,
                        foam110HzGs = Float.NaN,
                        envelopeMaxPoints = 16,
                        envelopeMinPointMs = 15L,
                        envelopeMaxPointMs = 1000L,
                        envelopeMaxDurationMs = 2000L
                    ).also { cachedCap = it }
                }
            } catch (_: Throwable) {
                // Fall back safely to legacy amplitude control
            }
        }

        if (resolveLegacyAmpMode(vib.hasAmplitudeControl(), imuVerifiedLegacyAmp || allowFixedVibratorFallback) == LraDriverMode.LEGACY_AMP_CONTROL) {
            return HapticCapability(
                mode = LraDriverMode.LEGACY_AMP_CONTROL,
                targetFreqHz = Float.NaN,
                resonantFreqHz = resonant,
                minFreqHz = Float.NaN,
                maxFreqHz = Float.NaN,
                maxOutputAccelerationGs = Float.NaN,
                foam110HzGs = Float.NaN,
                envelopeMaxPoints = 0,
                envelopeMinPointMs = 0L,
                envelopeMaxPointMs = 0L,
                envelopeMaxDurationMs = 0L
            ).also { cachedCap = it }
        }

        return unsupported().also { cachedCap = it }
    }

    override fun pulse(cmdAmp: Int, durationMs: Int, freqOverrideHz: Float?): Long {
        val tNs = SystemClock.elapsedRealtimeNanos()
        if (cmdAmp <= 0 || durationMs <= 0) return tNs
        val vib = vibrator ?: return tNs
        val cap = cachedCap ?: probe()
        val ampClamped = cmdAmp.coerceIn(1, 255)

        if (cap.mode == LraDriverMode.API_36_ENVELOPE && Build.VERSION.SDK_INT >= 36) {
            try {
                val freq = safeClampFreq(
                    (freqOverrideHz ?: cap.targetFreqHz).coerceIn(100f, 230f),
                    cap.minFreqHz,
                    cap.maxFreqHz
                )
                val ampNorm = ampClamped / 255f
                val rampMs = 15L.coerceAtMost((durationMs / 3).toLong().coerceAtLeast(cap.envelopeMinPointMs))
                val holdTotal = (durationMs.toLong() - 2L * rampMs).coerceAtLeast(cap.envelopeMinPointMs)
                val maxSeg = cap.envelopeMaxPointMs.coerceAtLeast(holdTotal)
                val nSegs = ceil(holdTotal.toDouble() / maxSeg.toDouble()).toInt().coerceAtLeast(1)
                val segMs = holdTotal / nSegs

                val builder = VibrationEffect.WaveformEnvelopeBuilder()
                    .setInitialFrequencyHz(freq)
                    .addControlPoint(ampNorm, freq, rampMs)
                var rem = holdTotal
                for (s in 0 until nSegs) {
                    val d = if (s == nSegs - 1) rem else segMs
                    builder.addControlPoint(ampNorm, freq, d)
                    rem -= d
                }
                builder.addControlPoint(0f, freq, rampMs)
                val effect = builder.build()
                val fireNs = SystemClock.elapsedRealtimeNanos()
                vibrateWithAttributes(vib, effect, attrMode)
                return fireNs
            } catch (_: Throwable) {
                // Fall through to BasicEnvelope or legacy waveform
            }
        }

        if (cap.mode == LraDriverMode.API_36_BASIC_ENVELOPE && Build.VERSION.SDK_INT >= 36) {
            try {
                val fireNs = pulseBasicEnvelope(ampClamped, durationMs, attrMode)
                if (fireNs > 0L) return fireNs
            } catch (_: Throwable) {
                // Fall through to legacy waveform if available
            }
        }

        if (resolveLegacyAmpMode(vib.hasAmplitudeControl(), imuVerifiedLegacyAmp || allowFixedVibratorFallback) == LraDriverMode.LEGACY_AMP_CONTROL) {
            val fireNs = SystemClock.elapsedRealtimeNanos()
            val fired = runCatching {
                vibrateWithAttributes(vib, VibrationEffect.createOneShot(durationMs.toLong(), ampClamped), attrMode)
                true
            }.getOrDefault(false)
            if (!fired) {
                runCatching {
                    vibrateWithAttributes(vib, VibrationEffect.createOneShot(durationMs.toLong(), VibrationEffect.DEFAULT_AMPLITUDE), attrMode)
                }
            }
            return fireNs
        }
        return tNs
    }

    /** Path 1B helper (API 36+ BasicEnvelopeBuilder). Returns fireNs or -1L if unsupported. */
    fun pulseBasicEnvelope(
        cmdAmp: Int,
        durationMs: Int,
        mode: HapticAttrMode = attrMode,
        sharpness: Float = 0.5f
    ): Long {
        if (Build.VERSION.SDK_INT < 36 || cmdAmp <= 0 || durationMs <= 0) return -1L
        val vib = vibrator ?: return -1L
        if (!runCatching { vib.areEnvelopeEffectsSupported() }.getOrDefault(false)) return -1L
        val intensity = (cmdAmp.coerceIn(1, 255) / 255f).coerceIn(0.01f, 1.0f)
        val rampMs = 15L.coerceAtMost((durationMs / 3).toLong().coerceAtLeast(10L))
        val holdMs = (durationMs.toLong() - 2L * rampMs).coerceAtLeast(15L)
        val effect = VibrationEffect.BasicEnvelopeBuilder()
            .setInitialSharpness(sharpness)
            .addControlPoint(intensity, sharpness, rampMs)
            .addControlPoint(intensity, sharpness, holdMs)
            .addControlPoint(0f, sharpness, rampMs)
            .build()
        val fireNs = SystemClock.elapsedRealtimeNanos()
        vibrateWithAttributes(vib, effect, mode)
        return fireNs
    }

    /** Path 2 direct one-shot with explicit VibrationAttributes (for multi-usage benchmarking). */
    fun pulseAospAmp(cmdAmp: Int, durationMs: Int, mode: HapticAttrMode): Long {
        val tNs = SystemClock.elapsedRealtimeNanos()
        if (cmdAmp <= 0 || durationMs <= 0) return tNs
        val vib = vibrator ?: return tNs
        val ampClamped = cmdAmp.coerceIn(1, 255)
        val fireNs = SystemClock.elapsedRealtimeNanos()
        vibrateWithAttributes(vib, VibrationEffect.createOneShot(durationMs.toLong(), ampClamped), mode)
        return fireNs
    }

    /** Hardware Bench sanity test: fires DEFAULT_AMPLITUDE even when amp=false to confirm physical motor works. */
    fun rawBuzzDefault(durationMs: Int = 200): Long {
        val tNs = SystemClock.elapsedRealtimeNanos()
        val vib = vibrator ?: return tNs
        if (!vib.hasVibrator() || durationMs <= 0) return tNs
        val fireNs = SystemClock.elapsedRealtimeNanos()
        vibrateWithAttributes(
            vib,
            VibrationEffect.createOneShot(durationMs.toLong(), VibrationEffect.DEFAULT_AMPLITUDE),
            HapticAttrMode.DEFAULT
        )
        return fireNs
    }

    override fun cancel() {
        try {
            vibrator?.cancel()
        } catch (_: Throwable) {
        }
    }

    companion object {
        fun safeClampFreq(value: Float, minF: Float, maxF: Float): Float {
            if (!value.isFinite()) return ClinicalConstants.F_EST_DEFAULT_HZ
            if (!minF.isFinite() || !maxF.isFinite() || minF > maxF) return value
            return value.coerceIn(minF, maxF)
        }

        fun resolveLegacyAmpMode(hasAmplitudeControl: Boolean, imuVerifiedLegacyAmp: Boolean): LraDriverMode =
            if (hasAmplitudeControl || imuVerifiedLegacyAmp) LraDriverMode.LEGACY_AMP_CONTROL else LraDriverMode.UNSUPPORTED

        fun vibrateWithAttributes(vib: Vibrator, effect: VibrationEffect, mode: HapticAttrMode) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && mode != HapticAttrMode.DEFAULT) {
                val usage = when (mode) {
                    HapticAttrMode.USAGE_ACCESSIBILITY -> VibrationAttributes.USAGE_ACCESSIBILITY
                    HapticAttrMode.USAGE_HARDWARE_FEEDBACK -> VibrationAttributes.USAGE_HARDWARE_FEEDBACK
                    HapticAttrMode.USAGE_ALARM -> VibrationAttributes.USAGE_ALARM
                    HapticAttrMode.DEFAULT -> VibrationAttributes.USAGE_UNKNOWN
                }
                val attrs = VibrationAttributes.Builder().setUsage(usage).build()
                vib.vibrate(effect, attrs)
            } else {
                vib.vibrate(effect)
            }
        }
    }

    private fun unsupported() = HapticCapability(
        mode = LraDriverMode.UNSUPPORTED,
        targetFreqHz = Float.NaN,
        resonantFreqHz = Float.NaN,
        minFreqHz = Float.NaN,
        maxFreqHz = Float.NaN,
        maxOutputAccelerationGs = Float.NaN,
        foam110HzGs = Float.NaN,
        envelopeMaxPoints = 0,
        envelopeMinPointMs = 0L,
        envelopeMaxPointMs = 0L,
        envelopeMaxDurationMs = 0L
    )
}
