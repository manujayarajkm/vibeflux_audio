package com.manujayaraj.vibeflux.media

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.manujayaraj.vibeflux.R
import com.manujayaraj.vibeflux.data.AudioPreferences
import com.manujayaraj.vibeflux.ui.PlayerActivity
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.lang.ref.WeakReference

@OptIn(UnstableApi::class)
class VibeFluxMediaService : MediaSessionService() {

    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private lateinit var audioPrefs: AudioPreferences
    private val fadeHandler = Handler(Looper.getMainLooper())

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null

    override fun onCreate() {
        super.onCreate()
        activeInstance = WeakReference(this)

        audioPrefs = AudioPreferences(this)

        // 1. Audio Focus & Routing
        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        // 2. DefaultRenderersFactory with platform hardware + software MediaCodec fallback
        val renderersFactory = DefaultRenderersFactory(this)
            .setEnableDecoderFallback(true)

        val trackSelector = DefaultTrackSelector(this).apply {
            parameters = buildUponParameters()
                .setAllowMultipleAdaptiveSelections(true)
                .setExceedRendererCapabilitiesIfNecessary(true)
                .setExceedAudioConstraintsIfNecessary(true)
                .build()
        }

        // 3. DataSource + Extractors for robust content:// URI handling and format support
        val dataSourceFactory = DefaultDataSource.Factory(this)
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)

        // 4. ExoPlayer Setup with platform hardware + MediaCodec decoding
        val exoPlayer = ExoPlayer.Builder(this, renderersFactory)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        // 3. Gapless, Fade-in & AudioFX Listener
        exoPlayer.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (audioPrefs.isCrossfadeEnabled && !audioPrefs.isGaplessEnabled) {
                    applyFadeIn(exoPlayer, audioPrefs.crossfadeDurationMs)
                } else {
                    fadeHandler.removeCallbacksAndMessages(null)
                    exoPlayer.volume = 1.0f
                }
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                attachAudioEffects(audioSessionId)
            }

            override fun onPlayerError(error: PlaybackException) {
                val msg = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                    PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED ->
                        "Codec unsupported — try a different audio format"
                    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
                    PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
                        "Audio file inaccessible or missing"
                    else -> "Playback error: ${error.localizedMessage ?: error.errorCodeName}"
                }
                Log.e(TAG, msg, error)
                _playerErrors.tryEmit(msg)
            }
        })

        if (exoPlayer.audioSessionId != C.AUDIO_SESSION_ID_UNSET && exoPlayer.audioSessionId != 0) {
            attachAudioEffects(exoPlayer.audioSessionId)
        }

        player = exoPlayer

        // 4. Return to Player Intent with AudioHomeActivity back stack
        val homeIntent = Intent(this, com.manujayaraj.vibeflux.ui.AudioHomeActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val sessionIntent = Intent(this, PlayerActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionPendingIntent = androidx.core.app.TaskStackBuilder.create(this).run {
            addNextIntent(homeIntent)
            addNextIntent(sessionIntent)
            getPendingIntent(
                0,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )!!
        }

        // 5. Build MediaSession
        mediaSession = MediaSession.Builder(this, exoPlayer)
            .setSessionActivity(sessionPendingIntent)
            .setCallback(MediaSessionCallback())
            .build()

        createNotificationChannel()

        // 6. Notification Provider
        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(CHANNEL_ID)
            .setChannelName(R.string.notification_channel_name)
            .build()

        setMediaNotificationProvider(notificationProvider)
    }

    private fun applyFadeIn(exoPlayer: ExoPlayer?, durationMs: Int) {
        exoPlayer ?: return
        exoPlayer.volume = 0f
        val steps = 20
        val stepInterval = (durationMs / steps).toLong().coerceAtLeast(10L)
        var currentStep = 0

        fadeHandler.removeCallbacksAndMessages(null)
        val fadeInTask = object : Runnable {
            override fun run() {
                currentStep++
                val newVol = (currentStep.toFloat() / steps).coerceIn(0f, 1f)
                exoPlayer.volume = newVol
                if (currentStep < steps) {
                    fadeHandler.postDelayed(this, stepInterval)
                }
            }
        }
        fadeHandler.post(fadeInTask)
    }

    private inner class MediaSessionCallback : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val availablePlayerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                .add(Player.COMMAND_SET_MEDIA_ITEM)
                .add(Player.COMMAND_CHANGE_MEDIA_ITEMS)
                .add(Player.COMMAND_PREPARE)
                .add(Player.COMMAND_PLAY_PAUSE)
                .add(Player.COMMAND_STOP)
                .add(Player.COMMAND_SET_REPEAT_MODE)
                .add(Player.COMMAND_SET_SHUFFLE_MODE)
                .add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
                .add(Player.COMMAND_GET_TIMELINE)
                .add(Player.COMMAND_SEEK_TO_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_TO_NEXT)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                .add(Player.COMMAND_SEEK_TO_DEFAULT_POSITION)
                .build()

            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailablePlayerCommands(availablePlayerCommands)
                .build()
        }

        private fun resolveMediaItem(mediaItem: MediaItem): MediaItem {
            if (mediaItem.localConfiguration != null) {
                return mediaItem
            }

            val rawUriString = mediaItem.requestMetadata.mediaUri?.toString()
                ?: mediaItem.mediaId.takeIf { it.isNotBlank() }

            val playableUri = when {
                rawUriString.isNullOrEmpty() -> android.net.Uri.EMPTY
                rawUriString.startsWith("content://") ||
                rawUriString.startsWith("file://") ||
                rawUriString.startsWith("http://") ||
                rawUriString.startsWith("https://") -> android.net.Uri.parse(rawUriString)
                else -> android.net.Uri.fromFile(java.io.File(rawUriString))
            }

            val updatedRequestMetadata = mediaItem.requestMetadata.buildUpon()
                .setMediaUri(playableUri)
                .build()

            return mediaItem.buildUpon()
                .setUri(playableUri)
                .setRequestMetadata(updatedRequestMetadata)
                .build()
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): com.google.common.util.concurrent.ListenableFuture<List<MediaItem>> {
            val resolvedItems = mediaItems.map { resolveMediaItem(it) }
            return com.google.common.util.concurrent.Futures.immediateFuture(resolvedItems)
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long
        ): com.google.common.util.concurrent.ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val resolvedItems = mediaItems.map { resolveMediaItem(it) }
            return com.google.common.util.concurrent.Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(resolvedItems, startIndex, startPositionMs)
            )
        }

    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val currentPlayer = player
        if (currentPlayer == null || !currentPlayer.playWhenReady || currentPlayer.mediaItemCount == 0) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Playback controls for VibeFlux"
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                setShowBadge(false)
            }

            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    private fun attachAudioEffects(audioSessionId: Int) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId == 0) return
        releaseAudioEffects()

        try {
            equalizer = Equalizer(0, audioSessionId)
        } catch (e: Exception) {
            Log.w(TAG, "Equalizer not supported on this device", e)
            equalizer = null
        }

        try {
            bassBoost = BassBoost(0, audioSessionId)
        } catch (e: Exception) {
            Log.w(TAG, "BassBoost not supported on this device", e)
            bassBoost = null
        }

        try {
            virtualizer = Virtualizer(0, audioSessionId)
        } catch (e: Exception) {
            Log.w(TAG, "Virtualizer not supported on this device", e)
            virtualizer = null
        }

        applyAudioEffects()
    }

    fun applyAudioEffects() {
        val enabled = audioPrefs.isEqEnabled

        try {
            equalizer?.let { eq ->
                eq.enabled = enabled
                val numBands = eq.numberOfBands.toInt()
                val range = eq.bandLevelRange
                val minLevel = range[0].toInt()
                val maxLevel = range[1].toInt()
                for (band in 0 until numBands) {
                    val level = audioPrefs.getEqBandLevel(band).coerceIn(minLevel, maxLevel).toShort()
                    eq.setBandLevel(band.toShort(), level)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to apply Equalizer settings", e)
        }

        try {
            bassBoost?.let { bb ->
                val strength = audioPrefs.bassBoostStrength.coerceIn(0, 1000).toShort()
                bb.enabled = enabled && strength > 0
                if (bb.strengthSupported) {
                    bb.setStrength(strength)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to apply BassBoost settings", e)
        }

        try {
            virtualizer?.let { virt ->
                val strength = audioPrefs.virtualizerStrength.coerceIn(0, 1000).toShort()
                virt.enabled = enabled && strength > 0
                if (virt.strengthSupported) {
                    virt.setStrength(strength)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to apply Virtualizer settings", e)
        }
    }

    private fun releaseAudioEffects() {
        try {
            equalizer?.release()
        } catch (_: Exception) {
        } finally {
            equalizer = null
        }
        try {
            bassBoost?.release()
        } catch (_: Exception) {
        } finally {
            bassBoost = null
        }
        try {
            virtualizer?.release()
        } catch (_: Exception) {
        } finally {
            virtualizer = null
        }
    }

    override fun onDestroy() {
        fadeHandler.removeCallbacksAndMessages(null)
        releaseAudioEffects()
        activeInstance = null
        mediaSession?.run {
            player.stop()
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    data class EqualizerBandInfo(
        val bandCount: Int,
        val centerFreqsHz: IntArray,
        val minLevelMb: Int,
        val maxLevelMb: Int
    )

    companion object {
        private const val TAG = "VibeFluxMediaService"
        private const val CHANNEL_ID = "vibeflux_playback_channel"

        private val _playerErrors = MutableSharedFlow<String>(extraBufferCapacity = 8)
        val playerErrors: SharedFlow<String> = _playerErrors.asSharedFlow()

        @Volatile
        private var activeInstance: WeakReference<VibeFluxMediaService>? = null

        fun applyAudioEffectsFromPrefs() {
            activeInstance?.get()?.applyAudioEffects()
        }

        fun getEqualizerBandInfo(): EqualizerBandInfo {
            val eq = activeInstance?.get()?.equalizer
            if (eq != null) {
                try {
                    val count = eq.numberOfBands.toInt().coerceAtMost(5)
                    val freqs = IntArray(count) { i -> eq.getCenterFreq(i.toShort()) / 1000 }
                    val range = eq.bandLevelRange
                    return EqualizerBandInfo(
                        bandCount = count,
                        centerFreqsHz = freqs,
                        minLevelMb = range[0].toInt(),
                        maxLevelMb = range[1].toInt()
                    )
                } catch (_: Exception) {
                }
            }
            return EqualizerBandInfo(
                bandCount = 5,
                centerFreqsHz = intArrayOf(60, 230, 910, 3600, 14000),
                minLevelMb = -1500,
                maxLevelMb = 1500
            )
        }
    }
}