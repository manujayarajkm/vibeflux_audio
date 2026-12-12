package com.manujayaraj.vibeflux.data

import android.content.Context
import android.content.SharedPreferences

enum class PlayerMode {
    AUDIO,
    VIDEO
}

class AppLaunchManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("VibeFlux_LaunchPrefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_LAST_PLAYER_MODE = "last_selected_player_mode"
    }

    var lastPlayerMode: PlayerMode
        get() {
            val modeStr = prefs.getString(KEY_LAST_PLAYER_MODE, PlayerMode.AUDIO.name)
            return try {
                PlayerMode.valueOf(modeStr ?: PlayerMode.AUDIO.name)
            } catch (e: Exception) {
                PlayerMode.AUDIO
            }
        }
        set(value) {
            prefs.edit().putString(KEY_LAST_PLAYER_MODE, value.name).apply()
        }
}