package com.sparsh.app

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("sparsh_settings", Context.MODE_PRIVATE)

    private val _replayMode = MutableStateFlow(prefs.getBoolean(KEY_REPLAY_MODE, false))
    val replayModeFlow: StateFlow<Boolean> = _replayMode

    private val _daylightTheme = MutableStateFlow(prefs.getBoolean(KEY_DAYLIGHT_THEME, false))
    val daylightThemeFlow: StateFlow<Boolean> = _daylightTheme

    private val _preferredLang = MutableStateFlow(prefs.getString(KEY_LANG, "en") ?: "en")
    val preferredLangFlow: StateFlow<String> = _preferredLang

    private val _sampleHistory = MutableStateFlow(prefs.getBoolean(KEY_SAMPLE_HISTORY, true))
    val sampleHistoryFlow: StateFlow<Boolean> = _sampleHistory

    private val _activeProfileId = MutableStateFlow(prefs.getString(KEY_ACTIVE_PROFILE, null))
    val activeProfileIdFlow: StateFlow<String?> = _activeProfileId

    private val _liveOverlay = MutableStateFlow(prefs.getBoolean(KEY_LIVE_OVERLAY, false))
    val liveOverlayFlow: StateFlow<Boolean> = _liveOverlay

    var replayMode: Boolean
        get() = _replayMode.value
        set(value) {
            prefs.edit().putBoolean(KEY_REPLAY_MODE, value).apply()
            _replayMode.value = value
        }

    var daylightTheme: Boolean
        get() = _daylightTheme.value
        set(value) {
            prefs.edit().putBoolean(KEY_DAYLIGHT_THEME, value).apply()
            _daylightTheme.value = value
        }

    var preferredLang: String
        get() = _preferredLang.value
        set(value) {
            val clean = if (value == "hi") "hi" else "en"
            prefs.edit().putString(KEY_LANG, clean).apply()
            _preferredLang.value = clean
        }

    var sampleHistoryEnabled: Boolean
        get() = _sampleHistory.value
        set(value) {
            prefs.edit().putBoolean(KEY_SAMPLE_HISTORY, value).apply()
            _sampleHistory.value = value
        }

    var activeProfileId: String?
        get() = _activeProfileId.value
        set(value) {
            prefs.edit().putString(KEY_ACTIVE_PROFILE, value).apply()
            _activeProfileId.value = value
        }

    var liveOverlayEnabled: Boolean
        get() = _liveOverlay.value
        set(value) {
            prefs.edit().putBoolean(KEY_LIVE_OVERLAY, value).apply()
            _liveOverlay.value = value
        }

    companion object {
        private const val KEY_REPLAY_MODE = "replay_mode"
        private const val KEY_DAYLIGHT_THEME = "daylight_theme"
        private const val KEY_LANG = "preferred_lang"
        private const val KEY_SAMPLE_HISTORY = "sample_history"
        private const val KEY_ACTIVE_PROFILE = "active_profile_id"
        private const val KEY_LIVE_OVERLAY = "live_hackmatrix_overlay"
    }
}
