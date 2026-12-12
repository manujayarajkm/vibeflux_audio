package com.manujayaraj.vibeflux.data

import android.content.Context
import android.content.SharedPreferences

class PlaybackSessionManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("VibeFlux_PlaybackSession", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_LAST_TRACK_URI = "last_track_uri"
        private const val KEY_LAST_TRACK_INDEX = "last_track_index"
        private const val KEY_LAST_POSITION_MS = "last_position_ms"
        private const val KEY_LAST_TITLE = "last_title"
        private const val KEY_LAST_ARTIST = "last_artist"
    }

    fun savePlaybackState(uri: String, index: Int, positionMs: Long, title: String?, artist: String?) {
        prefs.edit()
            .putString(KEY_LAST_TRACK_URI, uri)
            .putInt(KEY_LAST_TRACK_INDEX, index)
            .putLong(KEY_LAST_POSITION_MS, positionMs)
            .putString(KEY_LAST_TITLE, title)
            .putString(KEY_LAST_ARTIST, artist)
            .apply()
    }

    val lastTrackUri: String? get() = prefs.getString(KEY_LAST_TRACK_URI, null)
    val lastTrackIndex: Int get() = prefs.getInt(KEY_LAST_TRACK_INDEX, 0)
    val lastPositionMs: Long get() = prefs.getLong(KEY_LAST_POSITION_MS, 0L)
    val lastTitle: String? get() = prefs.getString(KEY_LAST_TITLE, null)
    val lastArtist: String? get() = prefs.getString(KEY_LAST_ARTIST, null)

    val hasSavedSession: Boolean get() = lastTrackUri != null
}