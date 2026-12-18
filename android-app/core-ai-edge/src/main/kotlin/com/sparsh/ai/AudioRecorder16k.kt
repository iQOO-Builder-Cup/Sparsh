package com.sparsh.ai

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import com.sparsh.dsp.model.Outcome
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * FR-09 Push-to-Talk 16 kHz mono PCM recorder (Section 6.7).
 *
 * - Hard stop at 20.0 seconds (320,000 samples in a pre-sized ShortArray).
 * - Exists in RAM only; NEVER written to disk.
 * - Silence guard: drops clips below -50 dBFS or shorter than 0.5 s.
 * - AudioRecord.release() called on stop() and onStop() (IT-TORCH-05).
 */
class AudioRecorder16k(private val context: Context) {

    companion object {
        const val SAMPLE_RATE_HZ = 16_000
        const val MAX_SECONDS = 20
        const val MAX_SAMPLES = SAMPLE_RATE_HZ * MAX_SECONDS
        const val MIN_SAMPLES = SAMPLE_RATE_HZ / 2 // 0.5 s
        const val SILENCE_THRESHOLD_DBFS = -50.0

        fun encodeWav16kMono(samples: ShortArray, count: Int): ByteArray {
            val dataBytes = count * 2
            val out = ByteArrayOutputStream(44 + dataBytes)
            fun writeStr(s: String) = s.forEach { out.write(it.code) }
            fun writeIntLE(v: Int) {
                out.write(v and 0xFF)
                out.write((v shr 8) and 0xFF)
                out.write((v shr 16) and 0xFF)
                out.write((v shr 24) and 0xFF)
            }
            fun writeShortLE(v: Int) {
                out.write(v and 0xFF)
                out.write((v shr 8) and 0xFF)
            }
            writeStr("RIFF")
            writeIntLE(36 + dataBytes)
            writeStr("WAVE")
            writeStr("fmt ")
            writeIntLE(16)
            writeShortLE(1) // PCM
            writeShortLE(1) // mono
            writeIntLE(SAMPLE_RATE_HZ)
            writeIntLE(SAMPLE_RATE_HZ * 2) // byte rate
            writeShortLE(2) // block align
            writeShortLE(16) // bits per sample
            writeStr("data")
            writeIntLE(dataBytes)
            for (i in 0 until count) {
                writeShortLE(samples[i].toInt())
            }
            return out.toByteArray()
        }
    }

    private val recording = AtomicBoolean(false)
    private var recorder: AudioRecord? = null
    private var readerThread: Thread? = null
    private val pcmBuffer = ShortArray(MAX_SAMPLES)
    @Volatile private var capturedSamples = 0
    @Volatile var liveLevelDbfs: Float = -90f
        private set

    fun isRecording(): Boolean = recording.get()

    fun start(onAutoStopped: ((ByteArray?) -> Unit)? = null): Outcome<Unit> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return Outcome.Unavailable("MIC_PERMISSION_DENIED", "RECORD_AUDIO permission not granted")
        }
        if (!recording.compareAndSet(false, true)) {
            return Outcome.Ok(Unit)
        }
        capturedSamples = 0
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        } catch (se: SecurityException) {
            recording.set(false)
            return Outcome.Unavailable("MIC_PERMISSION_DENIED", se.message ?: "security")
        } catch (t: Throwable) {
            recording.set(false)
            return Outcome.Unavailable("MIC_INIT_FAILED", t.message ?: "init")
        }

        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            recording.set(false)
            return Outcome.Unavailable("MIC_INIT_FAILED", "AudioRecord not initialized")
        }

        recorder = rec
        rec.startRecording()

        readerThread = Thread({
            val chunk = ShortArray(1024)
            while (recording.get() && capturedSamples < MAX_SAMPLES) {
                val remaining = MAX_SAMPLES - capturedSamples
                val toRead = minOf(chunk.size, remaining)
                val n = rec.read(chunk, 0, toRead)
                if (n > 0) {
                    System.arraycopy(chunk, 0, pcmBuffer, capturedSamples, n)
                    capturedSamples += n
                    var cSumSq = 0.0
                    for (ci in 0 until n) {
                        val s = chunk[ci].toDouble() / 32768.0
                        cSumSq += s * s
                    }
                    val cRms = sqrt(cSumSq / n)
                    liveLevelDbfs = if (cRms <= 1e-9) -90f else (20.0 * log10(cRms)).toFloat()
                } else if (n < 0) {
                    break
                }
            }
            if (capturedSamples >= MAX_SAMPLES && recording.get()) {
                val wav = stop()
                onAutoStopped?.invoke(wav)
            }
        }, "sparsh-audio-ptt").also { it.start() }

        return Outcome.Ok(Unit)
    }

    /** Stops recording, releases AudioRecord, returns 44-byte WAV + PCM bytes or null if silent/short. */
    fun stop(): ByteArray? {
        val wasRecording = recording.getAndSet(false)
        liveLevelDbfs = -90f
        val rec = recorder
        recorder = null
        try {
            if (rec != null) {
                try {
                    if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        rec.stop()
                    }
                } catch (_: Throwable) {
                }
                rec.release()
            }
        } catch (_: Throwable) {
        }
        try {
            readerThread?.join(300)
        } catch (_: InterruptedException) {
        }
        readerThread = null

        if (!wasRecording) return null
        val n = capturedSamples
        if (n < MIN_SAMPLES) return null

        var sumSq = 0.0
        for (i in 0 until n) {
            val s = pcmBuffer[i].toDouble() / 32768.0
            sumSq += s * s
        }
        val rms = sqrt(sumSq / n)
        val dbfs = if (rms <= 1e-12) -120.0 else 20.0 * log10(rms)
        if (dbfs < SILENCE_THRESHOLD_DBFS) {
            // Wipe RAM buffer immediately
            pcmBuffer.fill(0, 0, n)
            capturedSamples = 0
            return null
        }

        val wav = encodeWav16kMono(pcmBuffer, n)
        // Clear working buffer once encoded
        pcmBuffer.fill(0, 0, n)
        capturedSamples = 0
        return wav
    }

    /** Idempotent hardware release for Activity.onStop(). */
    fun release() {
        stop()
        pcmBuffer.fill(0)
        capturedSamples = 0
    }
}
