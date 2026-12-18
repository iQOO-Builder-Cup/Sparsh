package com.sparsh.sensors

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.sparsh.dsp.model.ClinicalConstants
import com.sparsh.dsp.model.LraDriverMode
import kotlin.math.ceil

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
 * FR-01: Runtime capability-probed Android 16 WaveformEnvelopeBuilder (110 Hz Path A when FOAM >= 0.8g)
 * + legacy amplitude fallback (Path B).
 */
class RealHapticActuator(context: Context) : HapticActuator {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    @Volatile
    private var cachedCap: HapticCapability? = null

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
                        val targetF = preferredTarget.coerceIn(minF, maxF)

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
                }
            } catch (_: Throwable) {
                // Fall back safely to legacy amplitude control
            }
        }

        if (vib.hasAmplitudeControl()) {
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
                val freq = (freqOverrideHz ?: cap.targetFreqHz)
                    .coerceIn(100f, 230f)
                    .coerceIn(cap.minFreqHz, cap.maxFreqHz)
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
                vib.vibrate(effect)
                return fireNs
            } catch (_: Throwable) {
                // Fall through to legacy waveform
            }
        }

        if (cap.mode != LraDriverMode.UNSUPPORTED) {
            val fireNs = SystemClock.elapsedRealtimeNanos()
            vib.vibrate(VibrationEffect.createOneShot(durationMs.toLong(), ampClamped))
            return fireNs
        }
        return tNs
    }

    override fun cancel() {
        try {
            vibrator?.cancel()
        } catch (_: Throwable) {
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
