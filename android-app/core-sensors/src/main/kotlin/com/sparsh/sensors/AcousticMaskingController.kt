package com.sparsh.sensors

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import com.sparsh.dsp.model.AcousticMaskingState
import com.sparsh.dsp.model.TelemetrySink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * FR-03 / Medical Safety Invariant #4:
 * Earphone-only pink-noise acoustic masking during LRA sensory testing.
 * Strictly blocks playback on the phone loudspeaker (which would mechanically couple into the IMU).
 */
class AcousticMaskingController(
    context: Context,
    private val telemetry: TelemetrySink
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(probeMaskingState())
    val state: StateFlow<AcousticMaskingState> = _state

    @Volatile private var running = false
    private var track: AudioTrack? = null
    private var noiseThread: Thread? = null
    private var deviceCallback: AudioDeviceCallback? = null

    fun findConnectedEarphone(): AudioDeviceInfo? {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return outputs.firstOrNull { dev -> isEarphoneType(dev.type) }
    }

    fun probeMaskingState(): AcousticMaskingState {
        val active = findConnectedEarphone() != null
        return if (active) AcousticMaskingState.EARPHONES_ACTIVE else AcousticMaskingState.UNMASKED_QUIET_ROOM
    }

    fun startIfEarphonesConnected(): AcousticMaskingState {
        stop()
        val earphone = findConnectedEarphone()
        if (earphone == null) {
            _state.value = AcousticMaskingState.UNMASKED_QUIET_ROOM
            telemetry.update { it.copy(acousticMasking = AcousticMaskingState.UNMASKED_QUIET_ROOM) }
            return AcousticMaskingState.UNMASKED_QUIET_ROOM
        }

        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                if (findConnectedEarphone() == null) {
                    stop()
                }
            }
        }
        deviceCallback = cb
        audioManager.registerAudioDeviceCallback(cb, mainHandler)

        val sampleRate = 16000
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(2048)

        return try {
            val at = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            at.setPreferredDevice(earphone)
            at.play()
            track = at
            running = true
            noiseThread = Thread({ streamPinkNoise(at) }, "sparsh-earphone-mask").apply { start() }
            _state.value = AcousticMaskingState.EARPHONES_ACTIVE
            telemetry.update { it.copy(acousticMasking = AcousticMaskingState.EARPHONES_ACTIVE) }
            AcousticMaskingState.EARPHONES_ACTIVE
        } catch (_: Throwable) {
            stop()
            AcousticMaskingState.UNMASKED_QUIET_ROOM
        }
    }

    fun stop() {
        running = false
        deviceCallback?.let { cb ->
            runCatching { audioManager.unregisterAudioDeviceCallback(cb) }
        }
        deviceCallback = null
        noiseThread?.interrupt()
        noiseThread = null
        track?.let { at ->
            runCatching {
                at.pause()
                at.flush()
                at.release()
            }
        }
        track = null
        val cur = probeMaskingState()
        _state.value = cur
        telemetry.update { it.copy(acousticMasking = cur) }
    }

    private fun streamPinkNoise(at: AudioTrack) {
        val pcm = ShortArray(512)
        // 5-octave Voss-McCartney pink noise state
        val rows = IntArray(5)
        var runningSum = 0
        var idx = 0
        var rng = 0x5EED1234_98765432L
        while (running && !Thread.currentThread().isInterrupted) {
            for (i in pcm.indices) {
                var changed = idx.inv() and (idx + 1)
                idx = (idx + 1) and 31
                var b = 0
                while (changed != 0 && b < 5) {
                    if ((changed and 1) != 0) {
                        rng = rng * 6364136223846793005L + 1442695040888963407L
                        val white = ((rng ushr 33) and 0x7FFF).toInt() - 16384
                        runningSum = runningSum - rows[b] + white
                        rows[b] = white
                    }
                    changed = changed ushr 1
                    b++
                }
                val sample = (runningSum / 40).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                pcm[i] = sample.toShort()
            }
            val written = runCatching { at.write(pcm, 0, pcm.size) }.getOrDefault(-1)
            if (written < 0) break
        }
    }

    companion object {
        fun isEarphoneType(type: Int): Boolean =
            type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                type == AudioDeviceInfo.TYPE_BLE_HEADSET
    }
}
