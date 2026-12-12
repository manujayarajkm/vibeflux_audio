package com.manujayaraj.vibeflux.media

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.manujayaraj.vibeflux.models.AudioTrack
import java.io.File

class Media3Controller(private val context: Context) {

    private var controllerFuture: ListenableFuture<MediaController>? = null

    fun getController(): MediaController? {
        return if (controllerFuture?.isDone == true) {
            try { controllerFuture?.get() } catch (e: Exception) { null }
        } else null
    }

    fun connect(onConnected: (() -> Unit)? = null) {
        if (controllerFuture != null) return

        val sessionToken = SessionToken(
            context,
            ComponentName(context, VibeFluxMediaService::class.java)
        )

        controllerFuture = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture?.addListener({
            Log.d("VibeFluxMedia", "MediaController connected")
            onConnected?.invoke()
        }, MoreExecutors.directExecutor())
    }

    /** Converts AudioTrack model into a MediaItem WITH explicit metadata */
    private fun AudioTrack.toMediaItem(): MediaItem {
        val rawPath = this.path?.trim().orEmpty()

        val fileUri = when {
            rawPath.startsWith("content://") || rawPath.startsWith("file://") -> {
                Uri.parse(rawPath)
            }
            rawPath.isNotEmpty() -> {
                Uri.fromFile(File(rawPath))
            }
            else -> {
                Uri.EMPTY
            }
        }

        val metadata = MediaMetadata.Builder()
            .setTitle(this.title?.takeIf { it.isNotBlank() } ?: "Unknown Title")
            .setArtist(this.artist?.takeIf { it.isNotBlank() } ?: "Unknown Artist")
            .setAlbumTitle(this.album?.takeIf { it.isNotBlank() } ?: "Unknown Album")
            .build()

        val requestMetadata = MediaItem.RequestMetadata.Builder()
            .setMediaUri(fileUri)
            .build()

        return MediaItem.Builder()
            .setUri(fileUri)
            .setMediaId(rawPath.ifEmpty { fileUri.toString() })
            .setRequestMetadata(requestMetadata)
            .setMediaMetadata(metadata)
            .build()
    }

    fun restoreSession(tracks: List<AudioTrack>, startIndex: Int, startPositionMs: Long) {
        if (tracks.isEmpty()) return

        val controller = getController()
        if (controller != null) {
            val mediaItems = tracks.map { it.toMediaItem() }
            val safeIndex = startIndex.coerceIn(0, mediaItems.size - 1)

            controller.setMediaItems(mediaItems, safeIndex, startPositionMs)
            controller.prepare()
            // We do NOT call controller.play() here so it waits in paused state
        } else {
            connect { restoreSession(tracks, startIndex, startPositionMs) }
        }
    }

    /** Plays a single track directly */
    fun playTrack(track: AudioTrack) {
        val controller = getController()
        if (controller != null) {
            Log.d("VibeFluxMedia", "Playing track: ${track.title} at path: ${track.path}")
            val mediaItem = track.toMediaItem()
            controller.setMediaItem(mediaItem)
            controller.prepare()
            controller.play()
        } else {
            connect { playTrack(track) }
        }
    }

    /** Plays a list of tracks starting from the clicked index */
    fun playTrackList(tracks: List<AudioTrack>, startIndex: Int) {
        if (tracks.isEmpty()) return

        val controller = getController()
        if (controller != null) {
            val mediaItems = tracks.map { it.toMediaItem() }
            val safeIndex = startIndex.coerceIn(0, mediaItems.size - 1)

            Log.d("VibeFluxMedia", "Playing list of ${tracks.size} tracks starting at index: $safeIndex")
            controller.setMediaItems(mediaItems, safeIndex, 0L)
            controller.prepare()
            controller.play()
        } else {
            connect { playTrackList(tracks, startIndex) }
        }
    }

    fun release() {
        controllerFuture?.let {
            MediaController.releaseFuture(it)
            controllerFuture = null
        }
    }
}