package com.manujayaraj.vibeflux.models

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class AudioTrack(
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val path: String,
    val durationMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val dateModified: Long = 0L
) : Parcelable