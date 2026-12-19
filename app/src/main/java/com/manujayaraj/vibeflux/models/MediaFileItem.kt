package com.manujayaraj.vibeflux.models

import android.net.Uri
import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class MediaFileItem(
    val name: String,
    val uri: Uri,
    val mimeType: String,
    val isVideo: Boolean = false,
    val title: String = name,
    val artist: String = "Unknown Artist",
    val album: String = "Unknown Album",
    val genre: String = "General",
    val durationMs: Long = 0L,
    val folderPath: String = "",
    val dateAddedMs: Long = 0L
) : Parcelable