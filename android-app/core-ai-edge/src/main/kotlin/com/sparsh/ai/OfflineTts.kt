package com.sparsh.ai

import android.content.Context
import android.speech.tts.TextToSpeech
import com.sparsh.dsp.model.Outcome
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * FR-09 Offline Read-Aloud TTS (Section 6.7).
 *
 * - Strictly selects voices with `!voice.isNetworkConnectionRequired`.
 * - Speech rate 0.9; one utterance per bullet.
 * - Falls back to English when Hindi voice data is missing (EC-22).
 */
class OfflineTts(context: Context) {

    private val ready = AtomicBoolean(false)
    private val shutdownDone = AtomicBoolean(false)
    @Volatile private var tts: TextToSpeech? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            ready.set(status == TextToSpeech.SUCCESS)
        }
    }

    /**
     * Speaks [lines] in [lang] ("hi" or "en").
     * If Hindi voice is unavailable locally, speaks [fallbackEnglishLines] and returns
     * `Outcome.Retry("HINDI_TTS_MISSING", 1, 1)` so the UI can display the EC-22 note.
     */
    fun speak(
        lines: List<String>,
        lang: String,
        fallbackEnglishLines: List<String> = lines
    ): Outcome<Unit> {
        val engine = tts ?: return Outcome.Unavailable("TTS_UNAVAILABLE", "TTS shut down")
        if (!ready.get()) return Outcome.Unavailable("TTS_NOT_READY", "TTS initializing")

        val requestedLocale = if (lang == "hi") Locale("hi", "IN") else Locale("en", "IN")
        var usedFallbackToEnglish = false

        val offlineVoice = selectOfflineVoice(engine, requestedLocale)
        if (offlineVoice != null) {
            engine.voice = offlineVoice
        } else {
            val res = engine.setLanguage(requestedLocale)
            val missing = res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED
            val currentNeedsNet = engine.voice?.isNetworkConnectionRequired == true
            if (missing || currentNeedsNet) {
                if (lang == "hi") {
                    usedFallbackToEnglish = true
                    val enVoice = selectOfflineVoice(engine, Locale("en", "IN"))
                        ?: selectOfflineVoice(engine, Locale.US)
                    if (enVoice != null) {
                        engine.voice = enVoice
                    } else {
                        engine.setLanguage(Locale("en", "IN"))
                    }
                } else {
                    return Outcome.Unavailable("TTS_VOICE_MISSING", "No offline voice installed")
                }
            }
        }

        engine.setSpeechRate(0.9f)
        engine.stop()
        val toSpeak = if (usedFallbackToEnglish) fallbackEnglishLines else lines
        toSpeak.forEachIndexed { idx, line ->
            val mode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            engine.speak(line, mode, null, "sparsh_utt_$idx")
        }

        return if (usedFallbackToEnglish) {
            Outcome.Retry("HINDI_TTS_MISSING", 1, 1)
        } else {
            Outcome.Ok(Unit)
        }
    }

    private fun selectOfflineVoice(engine: TextToSpeech, locale: Locale): android.speech.tts.Voice? {
        val voices = try {
            engine.voices
        } catch (_: Throwable) {
            null
        } ?: return null
        return voices.firstOrNull { v ->
            !v.isNetworkConnectionRequired &&
                v.locale.language.equals(locale.language, ignoreCase = true) &&
                v.locale.country.equals(locale.country, ignoreCase = true)
        } ?: voices.firstOrNull { v ->
            !v.isNetworkConnectionRequired &&
                v.locale.language.equals(locale.language, ignoreCase = true)
        }
    }

    fun stop() {
        try {
            tts?.stop()
        } catch (_: Throwable) {
        }
    }

    fun shutdown() {
        if (shutdownDone.compareAndSet(false, true)) {
            try {
                tts?.stop()
                tts?.shutdown()
            } catch (_: Throwable) {
            }
            tts = null
            ready.set(false)
        }
    }
}
