package com.manujayaraj.vibeflux.data

import android.net.Uri

data class MediaFile(
    val id: Long,
    val title: String,
    val artist: String?,
    val path: String,
    val uri: Uri,
    val duration: Long,
    val size: Long,
    val mimeType: String?,
    val width: Int?,
    val height: Int?
)
