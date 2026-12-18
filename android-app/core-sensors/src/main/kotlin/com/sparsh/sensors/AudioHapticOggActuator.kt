package com.sparsh.sensors

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.sparsh.dsp.model.ClinicalConstants
import com.sparsh.dsp.model.LraDriverMode
import kotlin.math.abs

/**
 * Path 3 Haptic Actuator: Android Audio-Coupled Haptics (API 29+ public SDK).
 * Plays 2-channel uncoupled OGG Vorbis assets tagged ANDROID_HAPTIC=1:
 *   - Ch 0 (Mono Audio): digital silence (-91 dB, zero speaker hum)
 *   - Ch 1 (Haptic A):   pure 110 Hz sine wave at discrete amplitude steps
 * Routes directly to the Qualcomm/OEM Audio-Haptic HAL via setHapticChannelsMuted(false).
 */
class AudioHapticOggActuator(
    private val context: Context,
    private val assetPrefix: String = "haptics"
) : HapticActuator {

    private val lock = Any()
    private var activePlayer: MediaPlayer? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var stopRunnable: Runnable? = null

    fun isSupported(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val hwSupported = runCatching { AudioManager.isHapticPlaybackSupported() }.getOrDefault(false)
        if (!hwSupported) return false
        return runCatching {
            context.assets.openFd("$assetPrefix/haptic_110hz_a255.ogg").use { true }
        }.getOrDefault(false)
    }

    override fun probe(): HapticCapability {
        if (!isSupported()) {
            return HapticCapability(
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
        return HapticCapability(
            mode = LraDriverMode.AUDIO_HAPTIC_OGG,
            targetFreqHz = ClinicalConstants.F_PATH_A_TARGET_HZ,
            resonantFreqHz = ClinicalConstants.F_PATH_A_TARGET_HZ,
            minFreqHz = ClinicalConstants.F_PATH_A_TARGET_HZ,
            maxFreqHz = ClinicalConstants.F_PATH_A_TARGET_HZ,
            maxOutputAccelerationGs = Float.NaN,
            foam110HzGs = Float.NaN,
            envelopeMaxPoints = 0,
            envelopeMinPointMs = 0L,
            envelopeMaxPointMs = 0L,
            envelopeMaxDurationMs = 500L
        )
    }

    override fun pulse(cmdAmp: Int, durationMs: Int, freqOverrideHz: Float?): Long {
        val tNs = SystemClock.elapsedRealtimeNanos()
        if (cmdAmp <= 0 || durationMs <= 0 || !isSupported()) return tNs
        val nearestStep = STEP_AMPS.minByOrNull { abs(it - cmdAmp) } ?: 255
        val assetPath = "$assetPrefix/haptic_110hz_a$nearestStep.ogg"

        cancel()
        return try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        setHapticChannelsMuted(false)
                    }
                }
                .build()
            val mp = MediaPlayer()
            mp.setAudioAttributes(attrs)
            // Keep volume at 1.0f; speaker channel is digitally silent (-91 dB) so OEM HAL won't mute haptics.
            mp.setVolume(1.0f, 1.0f)
            context.assets.openFd(assetPath).use { afd ->
                mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            }
            mp.prepare()
            mp.setOnCompletionListener { player ->
                synchronized(lock) {
                    if (activePlayer === player) activePlayer = null
                }
                runCatching { player.release() }
            }
            val fireNs = SystemClock.elapsedRealtimeNanos()
            synchronized(lock) {
                activePlayer = mp
            }
            mp.start()
            if (durationMs < 480) {
                val r = Runnable { cancel() }
                synchronized(lock) { stopRunnable = r }
                mainHandler.postDelayed(r, durationMs.toLong())
            }
            fireNs
        } catch (_: Throwable) {
            cancel()
            tNs
        }
    }

    override fun cancel() {
        val oldPlayer: MediaPlayer?
        val oldRun: Runnable?
        synchronized(lock) {
            oldPlayer = activePlayer
            activePlayer = null
            oldRun = stopRunnable
            stopRunnable = null
        }
        oldRun?.let { mainHandler.removeCallbacks(it) }
        if (oldPlayer != null) {
            runCatching { if (oldPlayer.isPlaying) oldPlayer.stop() }
            runCatching { oldPlayer.release() }
        }
    }

    companion object {
        val STEP_AMPS = intArrayOf(20, 45, 80, 120, 165, 210, 255)
    }
}
