package com.manujayaraj.vibeflux.data

import android.content.Context
import android.content.SharedPreferences

class AudioPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("vibeflux_audio_prefs", Context.MODE_PRIVATE)

    var isGaplessEnabled: Boolean
        get() = prefs.getBoolean(KEY_GAPLESS, true)
        set(value) = prefs.edit().putBoolean(KEY_GAPLESS, value).apply()

    var isCrossfadeEnabled: Boolean
        get() = prefs.getBoolean(KEY_CROSSFADE_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_CROSSFADE_ENABLED, value).apply()

    var crossfadeDurationMs: Int
        get() = prefs.getInt(KEY_CROSSFADE_DURATION, 2000) // Default 2000ms
        set(value) = prefs.edit().putInt(KEY_CROSSFADE_DURATION, value).apply()

    companion object {
        private const val KEY_GAPLESS = "key_gapless_playback"
        private const val KEY_CROSSFADE_ENABLED = "key_crossfade_enabled"
        private const val KEY_CROSSFADE_DURATION = "key_crossfade_duration_ms"
    }
}