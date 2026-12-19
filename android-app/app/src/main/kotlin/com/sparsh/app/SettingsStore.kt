package com.sparsh.app

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import com.sparsh.sensors.HapticAttrMode
import com.sparsh.sensors.ProbeVerdict
import com.sparsh.sensors.VerifiedHapticOverride
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("sparsh_settings", Context.MODE_PRIVATE)

    private val _replayMode = MutableStateFlow(prefs.getBoolean(KEY_REPLAY_MODE, false))
    val replayModeFlow: StateFlow<Boolean> = _replayMode

    private val _daylightTheme = MutableStateFlow(true)
    val daylightThemeFlow: StateFlow<Boolean> = _daylightTheme

    private val _preferredLang = MutableStateFlow(prefs.getString(KEY_LANG, "en") ?: "en")
    val preferredLangFlow: StateFlow<String> = _preferredLang

    private val _sampleHistory = MutableStateFlow(prefs.getBoolean(KEY_SAMPLE_HISTORY, true))
    val sampleHistoryFlow: StateFlow<Boolean> = _sampleHistory

    private val _activeProfileId = MutableStateFlow(prefs.getString(KEY_ACTIVE_PROFILE, null))
    val activeProfileIdFlow: StateFlow<String?> = _activeProfileId

    private val _liveOverlay = MutableStateFlow(prefs.getBoolean(KEY_LIVE_OVERLAY, false))
    val liveOverlayFlow: StateFlow<Boolean> = _liveOverlay

    private val _forceCpuVision = MutableStateFlow(prefs.getBoolean(KEY_FORCE_CPU_VISION, false))
    val forceCpuVisionFlow: StateFlow<Boolean> = _forceCpuVision

    private val _verifiedHapticOverride = MutableStateFlow(loadVerifiedOverride())
    val verifiedHapticOverrideFlow: StateFlow<VerifiedHapticOverride?> = _verifiedHapticOverride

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

    var forceCpuVision: Boolean
        get() = _forceCpuVision.value
        set(value) {
            prefs.edit().putBoolean(KEY_FORCE_CPU_VISION, value).apply()
            _forceCpuVision.value = value
        }

    fun activeVerifiedHapticOverride(
        deviceModel: String = Build.MODEL ?: "",
        androidApi: Int = Build.VERSION.SDK_INT
    ): VerifiedHapticOverride? =
        _verifiedHapticOverride.value?.takeIf { it.matches(deviceModel, androidApi) }

    fun saveVerifiedHapticOverride(override: VerifiedHapticOverride) {
        if (!override.isUsableForSvpt) {
            clearVerifiedHapticOverride()
            return
        }
        prefs.edit()
            .putString(KEY_VERIFIED_DEVICE_MODEL, override.deviceModel)
            .putInt(KEY_VERIFIED_ANDROID_API, override.androidApi)
            .putString(KEY_VERIFIED_PATH_ID, override.pathId)
            .putString(KEY_VERIFIED_ATTR_MODE, override.attrMode.name)
            .putString(KEY_VERIFIED_VERDICT, override.verdict.name)
            .putFloat(KEY_VERIFIED_DR_DB, override.drDb)
            .putBoolean(KEY_VERIFIED_LOW_AMP_MODE, override.lowAmpMode)
            .putLong(KEY_VERIFIED_TIMESTAMP_MS, override.timestampMs)
            .apply()
        _verifiedHapticOverride.value = override
    }

    fun clearVerifiedHapticOverride() {
        prefs.edit()
            .remove(KEY_VERIFIED_DEVICE_MODEL)
            .remove(KEY_VERIFIED_ANDROID_API)
            .remove(KEY_VERIFIED_PATH_ID)
            .remove(KEY_VERIFIED_ATTR_MODE)
            .remove(KEY_VERIFIED_VERDICT)
            .remove(KEY_VERIFIED_DR_DB)
            .remove(KEY_VERIFIED_LOW_AMP_MODE)
            .remove(KEY_VERIFIED_TIMESTAMP_MS)
            .apply()
        _verifiedHapticOverride.value = null
    }

    private fun loadVerifiedOverride(): VerifiedHapticOverride? {
        val model = prefs.getString(KEY_VERIFIED_DEVICE_MODEL, null) ?: return null
        val pathId = prefs.getString(KEY_VERIFIED_PATH_ID, null) ?: return null
        val api = prefs.getInt(KEY_VERIFIED_ANDROID_API, -1)
        if (api <= 0) return null
        val attrMode = prefs.getString(KEY_VERIFIED_ATTR_MODE, null)
            ?.let { runCatching { HapticAttrMode.valueOf(it) }.getOrNull() }
            ?: HapticAttrMode.DEFAULT
        val verdict = prefs.getString(KEY_VERIFIED_VERDICT, null)
            ?.let { runCatching { ProbeVerdict.valueOf(it) }.getOrNull() }
            ?: return null
        if (verdict != ProbeVerdict.CLINICAL_PASS && verdict != ProbeVerdict.COMPRESSED_PASS) return null
        return VerifiedHapticOverride(
            deviceModel = model,
            androidApi = api,
            pathId = pathId,
            attrMode = attrMode,
            verdict = verdict,
            drDb = prefs.getFloat(KEY_VERIFIED_DR_DB, 0f),
            lowAmpMode = prefs.getBoolean(KEY_VERIFIED_LOW_AMP_MODE, false),
            timestampMs = prefs.getLong(KEY_VERIFIED_TIMESTAMP_MS, 0L)
        )
    }

    companion object {
        private const val KEY_REPLAY_MODE = "replay_mode"
        private const val KEY_DAYLIGHT_THEME = "daylight_theme"
        private const val KEY_LANG = "preferred_lang"
        private const val KEY_SAMPLE_HISTORY = "sample_history"
        private const val KEY_ACTIVE_PROFILE = "active_profile_id"
        private const val KEY_LIVE_OVERLAY = "live_hackmatrix_overlay"
        private const val KEY_FORCE_CPU_VISION = "force_cpu_vision"
        private const val KEY_VERIFIED_DEVICE_MODEL = "verified_haptic_device_model"
        private const val KEY_VERIFIED_ANDROID_API = "verified_haptic_android_api"
        private const val KEY_VERIFIED_PATH_ID = "verified_haptic_path_id"
        private const val KEY_VERIFIED_ATTR_MODE = "verified_haptic_attr_mode"
        private const val KEY_VERIFIED_VERDICT = "verified_haptic_verdict"
        private const val KEY_VERIFIED_DR_DB = "verified_haptic_dr_db"
        private const val KEY_VERIFIED_LOW_AMP_MODE = "verified_haptic_low_amp_mode"
        private const val KEY_VERIFIED_TIMESTAMP_MS = "verified_haptic_timestamp_ms"
    }
}
