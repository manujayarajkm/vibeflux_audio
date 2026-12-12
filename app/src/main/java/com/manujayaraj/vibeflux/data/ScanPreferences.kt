package com.manujayaraj.vibeflux.data

import android.content.Context
import android.content.SharedPreferences

class ScanPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("VibeFlux_ScannerPrefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_FOLDERS = "scanned_folder_uris"
        private const val KEY_SCAN_ON_LAUNCH = "scan_on_launch"
        private const val KEY_SKIP_NOMEDIA = "skip_nomedia"
        private const val KEY_MIN_DURATION_SEC = "min_duration_sec"
    }

    var scannedFolderUris: Set<String>
        get() = prefs.getStringSet(KEY_FOLDERS, emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_FOLDERS, value).apply()

    fun addFolderUri(uriString: String) {
        val updated = scannedFolderUris.toMutableSet().apply { add(uriString) }
        scannedFolderUris = updated
    }

    fun removeFolderUri(uriString: String) {
        val updated = scannedFolderUris.toMutableSet().apply { remove(uriString) }
        scannedFolderUris = updated
    }

    var isScanOnLaunchEnabled: Boolean
        get() = prefs.getBoolean(KEY_SCAN_ON_LAUNCH, true)
        set(value) = prefs.edit().putBoolean(KEY_SCAN_ON_LAUNCH, value).apply()

    var isSkipNoMediaEnabled: Boolean
        get() = prefs.getBoolean(KEY_SKIP_NOMEDIA, true)
        set(value) = prefs.edit().putBoolean(KEY_SKIP_NOMEDIA, value).apply()

    var minDurationSec: Int
        get() = prefs.getInt(KEY_MIN_DURATION_SEC, 30) // Default: ignore audio < 30s
        set(value) = prefs.edit().putInt(KEY_MIN_DURATION_SEC, value).apply()
}