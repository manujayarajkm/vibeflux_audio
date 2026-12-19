package com.manujayaraj.vibeflux.utils

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.manujayaraj.vibeflux.data.ScanPreferences
import com.manujayaraj.vibeflux.models.MediaFileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

data class ScanProgressUpdate(
    val item: MediaFileItem? = null,
    val tracksFound: Int = 0,
    val progressPercent: Int = 0,
    val isComplete: Boolean = false
)

object MediaScannerEngine {

    private val BASE_AUDIO_EXTENSIONS = setOf(
        ".mp3", ".flac", ".m4a", ".wav", ".ogg", ".opus",
        ".aac", ".mka", ".amr", ".mid", ".midi", ".webm"
    )

    private val FFMPEG_ONLY_EXTENSIONS = setOf(
        ".wma", ".ape", ".dts", ".aiff", ".aif", ".ac3"
    )

    private val hasFfmpegExtension: Boolean by lazy {
        try {
            Class.forName("io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory")
            true
        } catch (_: Throwable) {
            false
        }
    }

    private val AUDIO_EXTENSIONS: Set<String> by lazy {
        if (hasFfmpegExtension) BASE_AUDIO_EXTENSIONS + FFMPEG_ONLY_EXTENSIONS else BASE_AUDIO_EXTENSIONS
    }

    private fun isSupportedAudioFile(name: String, mimeType: String): Boolean {
        val lowerName = name.lowercase()
        if (!hasFfmpegExtension && FFMPEG_ONLY_EXTENSIONS.any { lowerName.endsWith(it) }) {
            return false
        }
        if (!hasFfmpegExtension) {
            val lowerMime = mimeType.lowercase()
            if (lowerMime.contains("wma") || lowerMime.contains("ape") ||
                lowerMime.contains("dts") || lowerMime.contains("aiff")
            ) {
                return false
            }
        }
        return mimeType.startsWith("audio/") || AUDIO_EXTENSIONS.any { lowerName.endsWith(it) }
    }

    /** Strips known audio extensions from a filename to produce a clean display title */
    private fun stripAudioExtension(name: String): String {
        val lower = name.lowercase()
        for (ext in AUDIO_EXTENSIONS) {
            if (lower.endsWith(ext)) {
                return name.dropLast(ext.length)
            }
        }
        return name
    }

    /**
     * Scans songs from user-configured folders only.
     *
     * Strategy:
     * 1. Resolve each configured SAF tree URI into a filesystem path.
     * 2. Query MediaStore filtering by those paths (fast, gives reliable playable URIs).
     * 3. Supplement with SAF recursive scan for any files MediaStore hasn't indexed yet.
     */
    fun scanProgressive(context: Context): Flow<ScanProgressUpdate> = flow {
        val prefs = ScanPreferences(context)
        val folderUris = prefs.scannedFolderUris
        val skipNoMedia = prefs.isSkipNoMediaEnabled
        val minDurationMs = prefs.minDurationSec * 1000L
        val seenUris = mutableSetOf<String>()
        val seenPaths = mutableSetOf<String>()
        val seenFileNames = mutableSetOf<String>()
        val seenTitles = mutableSetOf<String>()
        var tracksEmitted = 0

        if (folderUris.isEmpty()) {
            emit(ScanProgressUpdate(null, 0, 100, isComplete = true))
            return@flow
        }

        // 1. Resolve configured SAF tree URIs → filesystem paths
        val folderPaths = mutableListOf<String>()
        for (uriString in folderUris) {
            val path = safTreeUriToFilePath(uriString)
            if (path != null) {
                folderPaths.add(path)
            }
        }

        // 2. Fast MediaStore query filtered by configured folder paths
        if (folderPaths.isNotEmpty()) {
            try {
                val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

                val projection = arrayOf(
                    MediaStore.Audio.Media._ID,
                    MediaStore.Audio.Media.DISPLAY_NAME,
                    MediaStore.Audio.Media.TITLE,
                    MediaStore.Audio.Media.ARTIST,
                    MediaStore.Audio.Media.ALBUM,
                    MediaStore.Audio.Media.DURATION,
                    MediaStore.Audio.Media.MIME_TYPE,
                    MediaStore.Audio.Media.DATA,
                    MediaStore.Audio.Media.DATE_ADDED
                )

                // Build WHERE clause: DATA LIKE '/folder/path/%' OR DATA LIKE '/folder/path2/%' ...
                val selectionParts = mutableListOf<String>()
                val selectionArgs = mutableListOf<String>()

                // Duration filter
                selectionParts.add("${MediaStore.Audio.Media.DURATION} >= ?")
                selectionArgs.add(minDurationMs.toString())

                // Folder path filter
                val pathConditions = folderPaths.joinToString(" OR ") {
                    "${MediaStore.Audio.Media.DATA} LIKE ?"
                }
                selectionParts.add("($pathConditions)")
                folderPaths.forEach { path ->
                    selectionArgs.add("$path/%")
                }

                val selection = selectionParts.joinToString(" AND ")
                val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

                context.contentResolver.query(
                    collection,
                    projection,
                    selection,
                    selectionArgs.toTypedArray(),
                    sortOrder
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                    val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                    val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                    val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                    val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                    val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                    val dataCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
                    val dateAddedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)

                    val totalInMediaStore = cursor.count

                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val name = cursor.getString(nameCol) ?: "Track_$id"
                        val mime = cursor.getString(mimeCol) ?: "audio/mpeg"
                        if (!isSupportedAudioFile(name, mime)) continue
                        val title = cursor.getString(titleCol)?.let { t ->
                            // MediaStore TITLE column sometimes still has the extension
                            if (AUDIO_EXTENSIONS.any { ext -> t.lowercase().endsWith(ext) }) stripAudioExtension(t) else t
                        } ?: stripAudioExtension(name)
                        val artist = cursor.getString(artistCol) ?: "Unknown Artist"
                        val album = cursor.getString(albumCol) ?: "Unknown Album"
                        val duration = cursor.getLong(durCol)
                        val dataPath = cursor.getString(dataCol) ?: ""
                        val rawDateAddedSec = cursor.getLong(dateAddedCol)
                        val dateAddedMs = when {
                            rawDateAddedSec > 0L -> rawDateAddedSec * 1000L
                            dataPath.isNotEmpty() -> java.io.File(dataPath).lastModified().coerceAtLeast(0L)
                            else -> 0L
                        }

                        val contentUri = ContentUris.withAppendedId(collection, id)
                        val uriString = contentUri.toString()

                        if (seenUris.add(uriString)) {
                            val fileName = if (dataPath.contains("/")) dataPath.substringAfterLast("/") else name
                            seenPaths.add(dataPath.lowercase())
                            seenFileNames.add(fileName.lowercase())
                            seenFileNames.add(name.lowercase())
                            seenTitles.add("${title.trim().lowercase()}_${artist.trim().lowercase()}")
                            val folderPath = if (dataPath.contains("/")) dataPath.substringBeforeLast("/") else "Music"
                            tracksEmitted++

                            val percent = if (totalInMediaStore > 0) {
                                (((cursor.position + 1).toFloat() / totalInMediaStore) * 85).toInt().coerceIn(1, 85)
                            } else {
                                (tracksEmitted * 2).coerceIn(1, 85)
                            }

                            emit(
                                ScanProgressUpdate(
                                    item = MediaFileItem(
                                        name = name,
                                        uri = contentUri,
                                        mimeType = mime,
                                        isVideo = false,
                                        title = title,
                                        artist = if (artist.contains("<unknown>", true)) "Unknown Artist" else artist,
                                        album = if (album.contains("<unknown>", true)) "Unknown Album" else album,
                                        genre = "General",
                                        durationMs = duration,
                                        folderPath = folderPath,
                                        dateAddedMs = dateAddedMs
                                    ),
                                    tracksFound = tracksEmitted,
                                    progressPercent = percent
                                )
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        // 3. Fall back to SAF + MediaMetadataRetriever only for SAF-only URIs (without a local filesystem path)
        val safOnlyUris = folderUris.filter { safTreeUriToFilePath(it) == null }
        if (safOnlyUris.isNotEmpty()) {
            val retriever = MediaMetadataRetriever()
            try {
                for (uriString in safOnlyUris) {
                    try {
                        val rootTreeUri = Uri.parse(uriString)
                        val rootDir = DocumentFile.fromTreeUri(context, rootTreeUri) ?: continue
                        val baseFsPath = rootDir.name ?: "Music"
                        scanDirectory(
                            context = context,
                            directory = rootDir,
                            parentPath = baseFsPath,
                            skipNoMedia = skipNoMedia,
                            minDurationMs = minDurationMs,
                            retriever = retriever,
                            seenPaths = seenPaths,
                            seenFileNames = seenFileNames,
                            seenTitles = seenTitles
                        ) { item ->
                            if (seenUris.add(item.uri.toString())) {
                                tracksEmitted++
                                val percent = (85 + (tracksEmitted % 14)).coerceIn(85, 98)
                                emit(
                                    ScanProgressUpdate(
                                        item = item,
                                        tracksFound = tracksEmitted,
                                        progressPercent = percent
                                    )
                                )
                            }
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            } finally {
                try { retriever.release() } catch (_: Exception) {}
            }
        }

        // 4. Scan Finished: Emit 100% completion
        emit(
            ScanProgressUpdate(
                item = null,
                tracksFound = tracksEmitted,
                progressPercent = 100,
                isComplete = true
            )
        )
    }.flowOn(Dispatchers.IO)

    /**
     * Convert a SAF tree URI to a filesystem path.
     *
     * Example: content://com.android.externalstorage.documents/tree/primary%3AMusic
     *   → /storage/emulated/0/Music
     *
     * Example: content://com.android.externalstorage.documents/tree/1234-5678%3AMusic
     *   → /storage/1234-5678/Music
     */
    private fun safTreeUriToFilePath(uriString: String): String? {
        try {
            val uri = Uri.parse(uriString)
            val docId = when {
                uri.pathSegments.size >= 2 && uri.pathSegments[0] == "tree" -> {
                    uri.pathSegments[1]
                }
                else -> return null
            }

            val split = docId.split(":", limit = 2)
            if (split.size != 2) return null

            val volumeId = split[0]
            val relativePath = split[1]

            val basePath = when {
                volumeId.equals("primary", ignoreCase = true) -> {
                    Environment.getExternalStorageDirectory().absolutePath
                }
                else -> {
                    // SD card or USB storage
                    "/storage/$volumeId"
                }
            }

            return if (relativePath.isNotEmpty()) {
                "$basePath/$relativePath"
            } else {
                basePath
            }
        } catch (e: Exception) {
            e.printStackTrace()
            return null
        }
    }

    /**
     * SAF recursive directory scan — only emits files not already found by MediaStore.
     */
    private suspend fun scanDirectory(
        context: Context,
        directory: DocumentFile,
        parentPath: String,
        skipNoMedia: Boolean,
        minDurationMs: Long,
        retriever: MediaMetadataRetriever,
        seenPaths: MutableSet<String>,
        seenFileNames: MutableSet<String>,
        seenTitles: MutableSet<String>,
        onFound: suspend (MediaFileItem) -> Unit
    ) {
        if (!directory.isDirectory || !directory.canRead()) return

        val children = try {
            directory.listFiles()
        } catch (e: Exception) {
            return
        }

        if (skipNoMedia && children.any { it.name.equals(".nomedia", ignoreCase = true) }) return

        for (file in children) {
            if (file.isDirectory) {
                val subName = file.name ?: "Folder"
                val nextPath = if (parentPath.endsWith("/")) "$parentPath$subName" else "$parentPath/$subName"
                scanDirectory(context, file, nextPath, skipNoMedia, minDurationMs, retriever, seenPaths, seenFileNames, seenTitles, onFound)
            } else {
                val name = file.name ?: ""
                val mime = file.type ?: ""
                if (!isSupportedAudioFile(name, mime)) continue

                // Skip if MediaStore or previous folder scan already found this file
                if (seenFileNames.contains(name.lowercase())) continue
                val filePath = if (parentPath.endsWith("/")) "$parentPath$name" else "$parentPath/$name"
                if (seenPaths.contains(filePath.lowercase())) continue

                var title = stripAudioExtension(name)
                var artist = "Unknown Artist"
                var album = "Unknown Album"
                var genre = "General"
                var durationMs = 0L

                try {
                    retriever.setDataSource(context, file.uri)
                    title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.let { t ->
                        if (AUDIO_EXTENSIONS.any { ext -> t.lowercase().endsWith(ext) }) stripAudioExtension(t) else t
                    } ?: stripAudioExtension(name)
                    artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: "Unknown Artist"
                    album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: "Unknown Album"
                    genre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE) ?: "General"
                    durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                } catch (_: Exception) {}

                val titleArtistKey = "${title.trim().lowercase()}_${artist.trim().lowercase()}"
                if (seenTitles.contains(titleArtistKey)) continue

                seenFileNames.add(name.lowercase())
                seenPaths.add(filePath.lowercase())
                seenTitles.add(titleArtistKey)

                if (durationMs > 0L && durationMs < minDurationMs) continue

                val safModifiedMs = file.lastModified()
                val dateAddedMs = if (safModifiedMs > 0L) {
                    safModifiedMs
                } else {
                    java.io.File(filePath).lastModified().coerceAtLeast(0L)
                }

                val item = MediaFileItem(
                    name = name,
                    uri = file.uri,
                    mimeType = if (mime.isNotEmpty()) mime else "audio/mpeg",
                    title = title,
                    artist = if (artist.contains("<unknown>", true)) "Unknown Artist" else artist,
                    album = if (album.contains("<unknown>", true)) "Unknown Album" else album,
                    genre = genre.ifEmpty { "General" },
                    durationMs = durationMs,
                    folderPath = parentPath,
                    dateAddedMs = dateAddedMs
                )
                onFound(item)
            }
        }
    }
}