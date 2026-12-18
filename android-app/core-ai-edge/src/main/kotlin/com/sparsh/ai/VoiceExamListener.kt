package com.sparsh.ai

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * FR-03 / FR-08 Optional offline speech recognition hook ("Haan/Nahi", "Yes/No")
 * during Floor-Rest Mode sensory exams. Degrades silently if offline voice pack or mic is absent.
 */
class VoiceExamListener(private val context: Context) {

    @Volatile private var recognizer: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    fun isAvailable(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
            runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)

    fun listenOnce(
        preferredLang: String,
        onDecision: (Boolean) -> Unit,
        onUnavailable: (String) -> Unit
    ) {
        if (!isAvailable()) {
            onUnavailable("VOICE_UNAVAILABLE")
            return
        }
        val action = {
            stopInternal()
            try {
                val sr = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
                recognizer = sr
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) = Unit
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit

                    override fun onError(error: Int) {
                        stopInternal()
                        onUnavailable("VOICE_ERR_$error")
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        parseDecision(matches)?.let { ans ->
                            stopInternal()
                            onDecision(ans)
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val ans = parseDecision(matches)
                        stopInternal()
                        if (ans != null) onDecision(ans) else onUnavailable("VOICE_NO_MATCH")
                    }
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE,
                        if (preferredLang == "hi") "hi-IN" else "en-IN"
                    )
                }
                sr.startListening(intent)
            } catch (_: Throwable) {
                stopInternal()
                onUnavailable("VOICE_INIT_FAILED")
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) action() else mainHandler.post(action)
    }

    fun stop() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            stopInternal()
        } else {
            mainHandler.post { stopInternal() }
        }
    }

    private fun stopInternal() {
        recognizer?.let { sr ->
            runCatching {
                sr.cancel()
                sr.destroy()
            }
        }
        recognizer = null
    }

    companion object {
        private val AFFIRMATIVE = setOf("yes", "yeah", "yep", "felt", "haan", "ha", "han", "haanji", "हाँ", "हां", "हा")
        private val NEGATIVE = setOf("no", "nope", "didnt", "didn't", "nahi", "nahin", "na", "नहीं", "ना")

        fun parseDecision(matches: List<String>?): Boolean? {
            if (matches.isNullOrEmpty()) return null
            for (raw in matches) {
                val tokens = raw.lowercase(Locale.US)
                    .split(Regex("""[\s,।.!?]+"""))
                    .filter { it.isNotBlank() }
                for (tok in tokens) {
                    if (tok in NEGATIVE) return false
                    if (tok in AFFIRMATIVE) return true
                }
            }
            return null
        }
    }
}
