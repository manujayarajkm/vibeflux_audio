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

    var isEqEnabled: Boolean
        get() = prefs.getBoolean(KEY_EQ_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_EQ_ENABLED, value).apply()

    var eqPreset: String
        get() = prefs.getString(KEY_EQ_PRESET, "Flat") ?: "Flat"
        set(value) = prefs.edit().putString(KEY_EQ_PRESET, value).apply()

    var bassBoostStrength: Int
        get() = prefs.getInt(KEY_BASS_BOOST_STRENGTH, 0).coerceIn(0, 1000)
        set(value) = prefs.edit().putInt(KEY_BASS_BOOST_STRENGTH, value.coerceIn(0, 1000)).apply()

    var virtualizerStrength: Int
        get() = prefs.getInt(KEY_VIRTUALIZER_STRENGTH, 0).coerceIn(0, 1000)
        set(value) = prefs.edit().putInt(KEY_VIRTUALIZER_STRENGTH, value.coerceIn(0, 1000)).apply()

    fun getEqBandLevel(bandIndex: Int): Int =
        prefs.getInt("${KEY_EQ_BAND_PREFIX}$bandIndex", 0)

    fun setEqBandLevel(bandIndex: Int, levelMillibels: Int) {
        prefs.edit().putInt("${KEY_EQ_BAND_PREFIX}$bandIndex", levelMillibels).apply()
    }

    fun getEqBandLevels(bandCount: Int = 5): IntArray =
        IntArray(bandCount) { i -> getEqBandLevel(i) }

    fun setEqBandLevels(levels: IntArray) {
        val editor = prefs.edit()
        levels.forEachIndexed { index, level ->
            editor.putInt("${KEY_EQ_BAND_PREFIX}$index", level)
        }
        editor.apply()
    }

    companion object {
        private const val KEY_GAPLESS = "key_gapless_playback"
        private const val KEY_CROSSFADE_ENABLED = "key_crossfade_enabled"
        private const val KEY_CROSSFADE_DURATION = "key_crossfade_duration_ms"

        private const val KEY_EQ_ENABLED = "key_eq_enabled"
        private const val KEY_EQ_PRESET = "key_eq_preset"
        private const val KEY_EQ_BAND_PREFIX = "key_eq_band_"
        private const val KEY_BASS_BOOST_STRENGTH = "key_bass_boost_strength"
        private const val KEY_VIRTUALIZER_STRENGTH = "key_virtualizer_strength"
    }
}
