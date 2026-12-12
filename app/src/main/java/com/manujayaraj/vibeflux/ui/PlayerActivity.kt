package com.manujayaraj.vibeflux.ui

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.BounceInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.snackbar.Snackbar
import com.manujayaraj.vibeflux.R
import com.manujayaraj.vibeflux.data.PlaylistRepository
import com.manujayaraj.vibeflux.media.Media3Controller
import com.manujayaraj.vibeflux.models.MediaFileItem
import com.manujayaraj.vibeflux.utils.ArtworkExtractor
import android.view.GestureDetector
import android.view.MotionEvent
import com.manujayaraj.vibeflux.utils.LyricLine
import com.manujayaraj.vibeflux.utils.LyricsFetcher
import com.manujayaraj.vibeflux.utils.LyricsResponse
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.TimeUnit

class PlayerActivity : AppCompatActivity() {


    private lateinit var media3Controller: Media3Controller
    private lateinit var playlistRepo: PlaylistRepository

    private lateinit var imgFullAlbumArt: ImageView
    private lateinit var imgBlurredBackground: ImageView
    private lateinit var tvFullTrackTitle: TextView
    private lateinit var tvFullTrackArtist: TextView
    private lateinit var tvCurrentTime: TextView
    private lateinit var tvTotalDuration: TextView
    private lateinit var waveformSeekBar: WaveformSeekBar
    private lateinit var fabPlayPause: FloatingActionButton
    private lateinit var btnFullPrevious: ImageButton
    private lateinit var btnFullNext: ImageButton
    private lateinit var btnShuffle: ImageButton
    private lateinit var btnRepeat: ImageButton
    private lateinit var btnPlayerMenu: ImageButton
    private lateinit var btnCollapsePlayer: ImageButton
    private lateinit var hudFeedbackBadge: View
    private lateinit var tvHudIcon: TextView
    private lateinit var tvHudMessage: TextView
    private val hudHandler = Handler(Looper.getMainLooper())
    private var hudHideRunnable: Runnable? = null
    private lateinit var playerRootLayout: View
    private lateinit var cardAlbumArt: View
    private lateinit var gestureDetector: GestureDetector

    // Lyrics Views
    private lateinit var layoutLyricsOverlayContainer: View
    private lateinit var pbLyricsLoading: ProgressBar
    private lateinit var layoutLyricsEmpty: View
    private lateinit var tvSadEmoji: TextView
    private lateinit var tvLyricsEmptyTitle: TextView
    private lateinit var tvLyricsEmptySubtitle: TextView
    private lateinit var rvSyncedLyrics: RecyclerView
    private lateinit var svPlainLyrics: ScrollView
    private lateinit var tvPlainLyrics: TextView
    private lateinit var etLyricsSearch: EditText
    private lateinit var btnSubmitLyricsSearch: ImageButton
    private lateinit var btnCloseLyrics: ImageButton

    private var syncedLyricsList: List<LyricLine> = emptyList()
    private var currentLyricIndex: Int = -1
    private lateinit var lyricsAdapter: SyncedLyricsAdapter

    private val progressHandler = Handler(Looper.getMainLooper())
    private var isUserSeeking = false

    private val updateProgressTask = object : Runnable {
        override fun run() {
            val controller = media3Controller.getController()
            if (controller != null && !isUserSeeking) {
                val currentMs = controller.currentPosition
                // Guard against C.TIME_UNSET (-Long.MAX_VALUE) which occurs while buffering
                val rawDuration = controller.duration
                val durationMs = if (rawDuration <= 0L || rawDuration == androidx.media3.common.C.TIME_UNSET) 1L else rawDuration

                waveformSeekBar.max = durationMs
                waveformSeekBar.progress = currentMs.coerceAtLeast(0L)

                tvCurrentTime.text = formatTime(currentMs.coerceAtLeast(0L))
                tvTotalDuration.text = formatTime(durationMs)

                // Sync lyrics with progress
                syncLyricsWithPosition(currentMs)
            }
            progressHandler.postDelayed(this, 250)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_player)

        playlistRepo = PlaylistRepository(this)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (layoutLyricsOverlayContainer.isVisible) {
                    hideLyricsOverlay()
                } else {
                    returnToAudioHome()
                }
            }
        })

        bindViews()

        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(playerRootLayout) { _, insets ->
            val statusBarHeight = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars()).top
            val navBarHeight = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom
            val topBar = findViewById<View>(R.id.topBar)
            topBar.setPadding(
                topBar.paddingLeft,
                statusBarHeight + (4 * resources.displayMetrics.density).toInt(),
                topBar.paddingRight,
                topBar.paddingBottom
            )
            findViewById<View>(R.id.playerBottomSpacer)?.let { spacer ->
                val lp = spacer.layoutParams
                if (lp != null && navBarHeight > 0) {
                    lp.height = navBarHeight
                    spacer.layoutParams = lp
                }
            }
            insets
        }

        media3Controller = Media3Controller(this)
        media3Controller.connect {
            setupControllerSync()
            handleIncomingAudioIntent(intent)
        }

        setupClickListeners()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingAudioIntent(intent)
    }

    private fun handleIncomingAudioIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        if (intent.action == Intent.ACTION_VIEW || intent.action == Intent.ACTION_SEND) {
            val controller = media3Controller.getController() ?: return
            val mediaItem = MediaItem.Builder()
                .setUri(uri)
                .setMediaId(uri.toString())
                .setRequestMetadata(
                    MediaItem.RequestMetadata.Builder()
                        .setMediaUri(uri)
                        .build()
                )
                .build()
            controller.setMediaItem(mediaItem)
            controller.prepare()
            controller.play()
        }
    }

    private fun bindViews() {
        playerRootLayout = findViewById(R.id.playerRootLayout)
        cardAlbumArt = findViewById(R.id.cardAlbumArt)
        imgFullAlbumArt = findViewById(R.id.imgFullAlbumArt)
        imgBlurredBackground = findViewById(R.id.imgBlurredBackground)
        tvFullTrackTitle = findViewById(R.id.tvFullTrackTitle)
        tvFullTrackArtist = findViewById(R.id.tvFullTrackArtist)
        tvCurrentTime = findViewById(R.id.tvCurrentTime)
        tvTotalDuration = findViewById(R.id.tvTotalDuration)
        waveformSeekBar = findViewById(R.id.waveformSeekBar)
        fabPlayPause = findViewById(R.id.fabPlayPause)
        btnFullPrevious = findViewById(R.id.btnFullPrevious)
        btnFullNext = findViewById(R.id.btnFullNext)
        btnShuffle = findViewById(R.id.btnShuffle)
        btnRepeat = findViewById(R.id.btnRepeat)
        btnPlayerMenu = findViewById(R.id.btnPlayerMenu)
        btnCollapsePlayer = findViewById(R.id.btnCollapsePlayer)
        hudFeedbackBadge = findViewById(R.id.hudFeedbackBadge)
        tvHudIcon = findViewById(R.id.tvHudIcon)
        tvHudMessage = findViewById(R.id.tvHudMessage)

        // Bind Lyrics Overlay Views
        layoutLyricsOverlayContainer = findViewById(R.id.layoutLyricsOverlayContainer)
        pbLyricsLoading = findViewById(R.id.pbLyricsLoading)
        layoutLyricsEmpty = findViewById(R.id.layoutLyricsEmpty)
        tvSadEmoji = findViewById(R.id.tvSadEmoji)
        tvLyricsEmptyTitle = findViewById(R.id.tvLyricsEmptyTitle)
        tvLyricsEmptySubtitle = findViewById(R.id.tvLyricsEmptySubtitle)
        rvSyncedLyrics = findViewById(R.id.rvSyncedLyrics)
        svPlainLyrics = findViewById(R.id.svPlainLyrics)
        tvPlainLyrics = findViewById(R.id.tvPlainLyrics)
        etLyricsSearch = findViewById(R.id.etLyricsSearch)
        btnSubmitLyricsSearch = findViewById(R.id.btnSubmitLyricsSearch)
        btnCloseLyrics = findViewById(R.id.btnCloseLyrics)

        setupSwipeGestures()

        rvSyncedLyrics.layoutManager = LinearLayoutManager(this)
        lyricsAdapter = SyncedLyricsAdapter(emptyList()) { line ->
            media3Controller.getController()?.seekTo(line.timestampMs)
        }
        rvSyncedLyrics.adapter = lyricsAdapter

        tvFullTrackTitle.isSelected = true
    }

    private fun setupClickListeners() {
        fabPlayPause.setOnClickListener {
            val controller = media3Controller.getController() ?: return@setOnClickListener
            if (controller.isPlaying) controller.pause() else controller.play()
        }

        btnCollapsePlayer.setOnClickListener {
            returnToAudioHome()
        }

        btnFullPrevious.setOnClickListener {
            playPreviousTrack()
        }

        btnFullNext.setOnClickListener {
            playNextTrack()
        }

        btnShuffle.setOnClickListener {
            val controller = media3Controller.getController() ?: return@setOnClickListener
            val next = !controller.shuffleModeEnabled
            controller.shuffleModeEnabled = next
            updateShuffleButtonUI(next)
            showFeedbackHud("🔀", if (next) "Shuffle turned on" else "Shuffle turned off")
        }

        btnRepeat.setOnClickListener {
            val controller = media3Controller.getController() ?: return@setOnClickListener
            val next = when (controller.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
            controller.repeatMode = next
            updateRepeatButtonUI(next)
            val (icon, msg) = when (next) {
                Player.REPEAT_MODE_ALL -> Pair("🔁", "Repeating all tracks")
                Player.REPEAT_MODE_ONE -> Pair("🔂", "Repeating current track")
                else -> Pair("🔁", "Repeat mode turned off")
            }
            showFeedbackHud(icon, msg)
        }

        btnPlayerMenu.setOnClickListener {
            showPlayerOptionsMenu()
        }

        // Lyrics Overlay Controls
        btnCloseLyrics.setOnClickListener { hideLyricsOverlay() }
        layoutLyricsOverlayContainer.setOnClickListener { hideLyricsOverlay() }
        findViewById<View>(R.id.includeLyricsOverlay).setOnClickListener { /* Prevent click through */ }

        btnSubmitLyricsSearch.setOnClickListener {
            val query = etLyricsSearch.text.toString().trim()
            if (query.isNotEmpty()) searchLyricsManual(query)
        }

        etLyricsSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                btnSubmitLyricsSearch.performClick()
                true
            } else false
        }

        waveformSeekBar.onTrackingTouchListener = { isTracking ->
            isUserSeeking = isTracking
            if (!isTracking) media3Controller.getController()?.seekTo(waveformSeekBar.progress)
        }

        waveformSeekBar.onProgressChangeListener = { newProgress, fromUser ->
            if (fromUser) tvCurrentTime.text = formatTime(newProgress)
        }
    }

    private fun showPlayerOptionsMenu() {
        val controller = media3Controller.getController() ?: return
        val currentItem = controller.currentMediaItem ?: return
        val currentUri = Uri.parse(currentItem.mediaId.ifEmpty { currentItem.requestMetadata.mediaUri?.toString() ?: "" })

        val trackTitle = currentItem.mediaMetadata.title?.toString() ?: "Current Track"
        val artist = currentItem.mediaMetadata.artist?.toString() ?: "Unknown Artist"
        val album = currentItem.mediaMetadata.albumTitle?.toString() ?: "Unknown Album"

        val currentTrack = MediaFileItem(
            name = trackTitle,
            uri = currentUri,
            mimeType = "audio/mpeg",
            title = trackTitle,
            artist = artist,
            album = album,
            durationMs = controller.duration.coerceAtLeast(0L)
        )

        val bottomSheet = BottomSheetDialog(this)
        val sheetView = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_player_options, null)
        bottomSheet.setContentView(sheetView)

        sheetView.findViewById<TextView>(R.id.tvOptionsTrackTitle)?.text = trackTitle

        // 1. Lyrics Option
        sheetView.findViewById<View>(R.id.cardOptionLyrics)?.setOnClickListener {
            bottomSheet.dismiss()
            showLyricsOverlay(trackTitle, artist)
        }

        // 2. Collapsible Playlists Accordion
        val cardPlHeader = sheetView.findViewById<View>(R.id.cardOptionPlaylistsHeader)
        val layoutPlBody = sheetView.findViewById<View>(R.id.layoutPlaylistsBody)
        val imgPlArrow = sheetView.findViewById<ImageView>(R.id.imgPlaylistsArrow)
        val rvPlaylists = sheetView.findViewById<RecyclerView>(R.id.rvPlaylistsInSheet)
        val cardCreateNew = sheetView.findViewById<View>(R.id.cardCreateNewInSheet)

        rvPlaylists?.layoutManager = LinearLayoutManager(this)
        val userPlaylists = playlistRepo.getAllPlaylists()
        rvPlaylists?.adapter = TrackActionHelper.PlaylistSelectionAdapter(userPlaylists, currentTrack) { pl ->
            val added = playlistRepo.addTrackToPlaylist(pl.id, currentTrack)
            Toast.makeText(this, if (added) "Added to ${pl.name}" else "Already in ${pl.name}", Toast.LENGTH_SHORT).show()
            bottomSheet.dismiss()
        }

        cardPlHeader?.setOnClickListener {
            val isExpanding = !layoutPlBody.isVisible
            layoutPlBody.visibility = if (isExpanding) View.VISIBLE else View.GONE
            imgPlArrow.animate().rotation(if (isExpanding) 180f else 0f).setDuration(250).start()
        }

        cardCreateNew?.setOnClickListener {
            TrackActionHelper.showCreatePlaylistDialog(this, playlistRepo) { newPl ->
                playlistRepo.addTrackToPlaylist(newPl.id, currentTrack)
                Toast.makeText(this, "Added to ${newPl.name}", Toast.LENGTH_SHORT).show()
                bottomSheet.dismiss()
            }
        }

        bottomSheet.show()
    }

    private fun showLyricsOverlay(title: String, artist: String) {
        layoutLyricsOverlayContainer.bringToFront()
        (layoutLyricsOverlayContainer.parent as? View)?.invalidate()

        layoutLyricsOverlayContainer.visibility = View.VISIBLE
        layoutLyricsOverlayContainer.alpha = 0f
        layoutLyricsOverlayContainer.animate()
            .alpha(1f)
            .setDuration(250)
            .start()

        etLyricsSearch.setText("$title $artist".trim())
        fetchAndDisplayLyrics(title, artist)
    }

    private fun hideLyricsOverlay() {
        layoutLyricsOverlayContainer.animate().alpha(0f).setDuration(200).withEndAction {
            layoutLyricsOverlayContainer.visibility = View.GONE
        }.start()
    }

    private fun playNextTrack() {
        val controller = media3Controller.getController() ?: return
        if (controller.hasNextMediaItem()) {
            controller.seekToNextMediaItem()
        } else {
            // Loop wrap-around: playing last song -> play first song
            controller.seekToDefaultPosition(0)
        }
    }

    private fun playPreviousTrack() {
        val controller = media3Controller.getController() ?: return
        if (controller.currentPosition > 3000L) {
            controller.seekTo(0L)
        } else if (controller.hasPreviousMediaItem()) {
            controller.seekToPreviousMediaItem()
        } else {
            // Loop wrap-around: playing first song -> play last song
            val count = controller.mediaItemCount
            if (count > 1) {
                controller.seekToDefaultPosition(count - 1)
            } else {
                controller.seekTo(0L)
            }
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!layoutLyricsOverlayContainer.isVisible) {
            gestureDetector.onTouchEvent(ev)
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun setupSwipeGestures() {
        gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            private val SWIPE_THRESHOLD = 80
            private val SWIPE_VELOCITY_THRESHOLD = 80

            override fun onDown(e: MotionEvent): Boolean = true

            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (e1 == null) return false
                val diffX = e2.x - e1.x
                val diffY = e2.y - e1.y
                if (Math.abs(diffX) > Math.abs(diffY)) {
                    // Horizontal swipe — next/previous track
                    if (Math.abs(diffX) > SWIPE_THRESHOLD && Math.abs(velocityX) > SWIPE_VELOCITY_THRESHOLD) {
                        if (diffX < 0) {
                            // Swiped Right-to-Left (Swipe Left) -> Next Track
                            playNextTrack()
                            animateSwipeTransition(isNext = true)
                        } else {
                            // Swiped Left-to-Right (Swipe Right) -> Previous Track
                            playPreviousTrack()
                            animateSwipeTransition(isNext = false)
                        }
                        return true
                    }
                } else {
                    // Vertical swipe — minimize/dismiss player (like YouTube)
                    if (diffY > SWIPE_THRESHOLD && Math.abs(velocityY) > SWIPE_VELOCITY_THRESHOLD) {
                        returnToAudioHome()
                        return true
                    }
                }
                return false
            }
        })

        val swipeTouchListener = View.OnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)
        }

        cardAlbumArt.setOnTouchListener(swipeTouchListener)
        playerRootLayout.setOnTouchListener { _, event ->
            if (layoutLyricsOverlayContainer.isVisible) {
                false
            } else {
                gestureDetector.onTouchEvent(event)
            }
        }
    }

    private fun animateSwipeTransition(isNext: Boolean) {
        val outOffset = if (isNext) -60f else 60f
        val inOffset = if (isNext) 60f else -60f
        cardAlbumArt.animate()
            .translationX(outOffset)
            .alpha(0.6f)
            .setDuration(120)
            .withEndAction {
                cardAlbumArt.translationX = inOffset
                cardAlbumArt.animate()
                    .translationX(0f)
                    .alpha(1f)
                    .setDuration(160)
                    .start()
            }
            .start()
    }

    private fun fetchAndDisplayLyrics(title: String, artist: String) {
        pbLyricsLoading.visibility = View.VISIBLE
        layoutLyricsEmpty.visibility = View.GONE
        rvSyncedLyrics.visibility = View.GONE
        svPlainLyrics.visibility = View.GONE

        lifecycleScope.launch {
            when (val res = LyricsFetcher.fetchLyricsWithStatus(this@PlayerActivity, title, artist)) {
                is LyricsResponse.Success -> {
                    pbLyricsLoading.visibility = View.GONE
                    val result = res.result
                    if (result.syncedLyrics.isNotEmpty()) {
                        syncedLyricsList = result.syncedLyrics
                        currentLyricIndex = -1
                        lyricsAdapter.updateList(syncedLyricsList)
                        rvSyncedLyrics.visibility = View.VISIBLE
                    } else if (!result.plainLyrics.isNullOrEmpty()) {
                        tvPlainLyrics.text = result.plainLyrics
                        svPlainLyrics.visibility = View.VISIBLE
                    } else {
                        showLyricsMessage("🥺🎶", "No Lyrics Found", "Melody speaks for itself. Try custom keywords above!")
                    }
                }
                is LyricsResponse.NoInternet -> {
                    pbLyricsLoading.visibility = View.GONE
                    showLyricsMessage("📡🚫", "No Internet Connection", "Connect to the internet to search and download lyrics for offline playback.")
                }
                is LyricsResponse.NotFound -> {
                    pbLyricsLoading.visibility = View.GONE
                    showLyricsMessage("🥺🎶", "No Lyrics Found", "Melody speaks for itself. Try custom keywords above!")
                }
            }
        }
    }

    private fun searchLyricsManual(query: String) {
        pbLyricsLoading.visibility = View.VISIBLE
        layoutLyricsEmpty.visibility = View.GONE
        rvSyncedLyrics.visibility = View.GONE
        svPlainLyrics.visibility = View.GONE

        lifecycleScope.launch {
            when (val res = LyricsFetcher.fetchLyricsWithStatus(this@PlayerActivity, query, "")) {
                is LyricsResponse.Success -> {
                    pbLyricsLoading.visibility = View.GONE
                    val result = res.result
                    if (result.syncedLyrics.isNotEmpty()) {
                        syncedLyricsList = result.syncedLyrics
                        currentLyricIndex = -1
                        lyricsAdapter.updateList(syncedLyricsList)
                        rvSyncedLyrics.visibility = View.VISIBLE
                    } else if (!result.plainLyrics.isNullOrEmpty()) {
                        tvPlainLyrics.text = result.plainLyrics
                        svPlainLyrics.visibility = View.VISIBLE
                    } else {
                        showLyricsMessage("🥺🎶", "No Lyrics Found", "Melody speaks for itself. Try custom keywords above!")
                    }
                }
                is LyricsResponse.NoInternet -> {
                    pbLyricsLoading.visibility = View.GONE
                    showLyricsMessage("📡🚫", "No Internet Connection", "Connect to the internet to search and download lyrics for offline playback.")
                }
                is LyricsResponse.NotFound -> {
                    pbLyricsLoading.visibility = View.GONE
                    showLyricsMessage("🥺🎶", "No Lyrics Found", "Melody speaks for itself. Try custom keywords above!")
                }
            }
        }
    }

    private fun showSadEmptyLyrics() {
        showLyricsMessage("🥺🎶", "No Lyrics Found", "Melody speaks for itself. Try custom keywords above!")
    }

    private fun showLyricsMessage(emoji: String, title: String, subtitle: String) {
        tvSadEmoji.text = emoji
        tvLyricsEmptyTitle.text = title
        tvLyricsEmptySubtitle.text = subtitle
        layoutLyricsEmpty.visibility = View.VISIBLE
        tvSadEmoji.scaleX = 0.5f
        tvSadEmoji.scaleY = 0.5f
        tvSadEmoji.animate()
            .scaleX(1.15f)
            .scaleY(1.15f)
            .setInterpolator(BounceInterpolator())
            .setDuration(600)
            .start()
    }

    private fun syncLyricsWithPosition(positionMs: Long) {
        if (syncedLyricsList.isEmpty() || !rvSyncedLyrics.isVisible) return

        val activeIndex = syncedLyricsList.indexOfLast { it.timestampMs <= positionMs }
        if (activeIndex != -1 && activeIndex != currentLyricIndex) {
            currentLyricIndex = activeIndex
            lyricsAdapter.setActiveIndex(activeIndex)
            (rvSyncedLyrics.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(activeIndex, 220)
        }
    }

    private fun setupControllerSync() {
        val controller = media3Controller.getController() ?: return
        controller.currentMediaItem?.let { updateTrackUI(it, controller.isPlaying) }
        updateShuffleButtonUI(controller.shuffleModeEnabled)
        updateRepeatButtonUI(controller.repeatMode)

        controller.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                mediaItem?.let {
                    updateTrackUI(it, controller.isPlaying)
                    if (layoutLyricsOverlayContainer.isVisible) {
                        val t = it.mediaMetadata.title?.toString() ?: ""
                        val a = it.mediaMetadata.artist?.toString() ?: ""
                        fetchAndDisplayLyrics(t, a)
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updatePlayPauseButton(isPlaying)
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                updateShuffleButtonUI(shuffleModeEnabled)
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                updateRepeatButtonUI(repeatMode)
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                val isDecoderError =
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED

                val isSourceError =
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NO_PERMISSION ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED

                val message = when {
                    isDecoderError -> "Codec unsupported — try a different file format"
                    isSourceError -> "Can't play this file — format unsupported or file inaccessible"
                    else -> "Playback Error: ${error.localizedMessage ?: "Unknown error"}"
                }
                showFeedbackHud("⚠️", message)

                // Auto-skip to next track after a short delay so playback isn't stuck
                val ctrl = controller
                if (ctrl.hasNextMediaItem()) {
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                        ctrl.seekToNextMediaItem()
                        ctrl.prepare()
                        ctrl.play()
                    }, 1500)
                }
            }
        })

        progressHandler.post(updateProgressTask)
    }

    private fun updateShuffleButtonUI(isShuffleEnabled: Boolean) {
        btnShuffle.setImageResource(R.drawable.ic_shuffle)
        if (isShuffleEnabled) {
            btnShuffle.setBackgroundResource(R.drawable.bg_circle_glass_btn_active)
            btnShuffle.setColorFilter(ContextCompat.getColor(this, R.color.accent_cyan))
        } else {
            btnShuffle.setBackgroundResource(R.drawable.bg_circle_glass_btn)
            btnShuffle.setColorFilter(Color.WHITE)
        }
        btnShuffle.alpha = 1.0f
    }

    private fun updateRepeatButtonUI(repeatMode: Int) {
        when (repeatMode) {
            Player.REPEAT_MODE_ALL -> {
                btnRepeat.setImageResource(R.drawable.ic_repeat)
                btnRepeat.setBackgroundResource(R.drawable.bg_circle_glass_btn_active)
                btnRepeat.setColorFilter(ContextCompat.getColor(this, R.color.accent_cyan))
                btnRepeat.alpha = 1.0f
            }
            Player.REPEAT_MODE_ONE -> {
                btnRepeat.setImageResource(R.drawable.ic_repeat_one)
                btnRepeat.setBackgroundResource(R.drawable.bg_circle_glass_btn_active)
                btnRepeat.setColorFilter(ContextCompat.getColor(this, R.color.accent_cyan))
                btnRepeat.alpha = 1.0f
            }
            else -> {
                btnRepeat.setImageResource(R.drawable.ic_repeat)
                btnRepeat.setBackgroundResource(R.drawable.bg_circle_glass_btn)
                btnRepeat.setColorFilter(Color.WHITE)
                btnRepeat.alpha = 1.0f
            }
        }
    }

    private var currentStellioBgColor: Int = android.graphics.Color.parseColor("#0D1117")

    private fun updateTrackUI(mediaItem: MediaItem, isPlaying: Boolean) {
        val metadata = mediaItem.mediaMetadata
        val title = metadata.title?.toString() ?: "Unknown Title"
        val artist = metadata.artist?.toString() ?: "Unknown Artist"
        val album = metadata.albumTitle?.toString() ?: "Unknown Album"

        tvFullTrackTitle.text = title
        tvFullTrackArtist.text = "$artist • $album"

        waveformSeekBar.setWaveformSeed(title.hashCode().toLong())
        updatePlayPauseButton(isPlaying)

        val uriString = mediaItem.mediaId.ifEmpty { mediaItem.requestMetadata.mediaUri?.toString() }
        val trackUri = if (!uriString.isNullOrEmpty()) Uri.parse(uriString) else null

        if (trackUri != null) {
            imgFullAlbumArt.tag = trackUri.toString()
            // Fade out artwork during transition
            imgFullAlbumArt.animate().alpha(0.3f).setDuration(150).withEndAction {
                lifecycleScope.launch {
                    val bitmap = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        ArtworkExtractor.getArtworkBitmap(this@PlayerActivity, trackUri)
                    }
                    if (imgFullAlbumArt.tag == trackUri.toString()) {
                        if (bitmap != null) {
                            imgFullAlbumArt.setImageBitmap(bitmap)
                            imgBlurredBackground.setImageBitmap(bitmap)

                            // Stellio Dynamic Theme: extract palette and morph all colors
                            val stellio = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                com.manujayaraj.vibeflux.utils.ColorUtils.extractStellioPalette(bitmap)
                            }

                            // 1. Animate background to dark-vibrant blend
                            val targetBg = com.manujayaraj.vibeflux.utils.ColorUtils.blendForBackground(stellio.vibrant)
                            com.manujayaraj.vibeflux.utils.ColorUtils.animateColor(
                                fromColor = currentStellioBgColor,
                                toColor = targetBg
                            ) { color ->
                                playerRootLayout.setBackgroundColor(color)
                            }
                            currentStellioBgColor = targetBg

                            // 2. Morph waveform bars to vibrant gradient
                            waveformSeekBar.applyStellioColors(stellio.vibrant, stellio.darkVibrant)

                            // 3. Tint FAB with vibrant color
                            fabPlayPause.backgroundTintList =
                                android.content.res.ColorStateList.valueOf(stellio.vibrant)

                        } else {
                            imgFullAlbumArt.setImageResource(R.drawable.ic_default_album_art)
                            imgBlurredBackground.setImageDrawable(null)
                            resetToDefaultTheme()
                        }
                        imgFullAlbumArt.animate().alpha(1f).setDuration(200).start()
                    }
                }
            }.start()
        } else {
            imgFullAlbumArt.setImageResource(R.drawable.ic_default_album_art)
            imgBlurredBackground.setImageDrawable(null)
            resetToDefaultTheme()
        }
    }

    private fun resetToDefaultTheme() {
        val defaultBg = android.graphics.Color.parseColor("#0D1117")
        com.manujayaraj.vibeflux.utils.ColorUtils.animateColor(currentStellioBgColor, defaultBg) { color ->
            playerRootLayout.setBackgroundColor(color)
        }
        currentStellioBgColor = defaultBg
        waveformSeekBar.resetToDefaultColors()
        fabPlayPause.backgroundTintList =
            android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#00E5FF"))
    }

    private fun updatePlayPauseButton(isPlaying: Boolean) {
        fabPlayPause.setImageResource(
            if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        )
    }

    private fun showFeedbackHud(icon: String, message: String) {
        tvHudIcon.text = icon
        tvHudMessage.text = message

        hudHideRunnable?.let { hudHandler.removeCallbacks(it) }

        hudFeedbackBadge.visibility = View.VISIBLE
        hudFeedbackBadge.alpha = 0f
        hudFeedbackBadge.scaleX = 0.85f
        hudFeedbackBadge.scaleY = 0.85f
        hudFeedbackBadge.translationY = 30f

        hudFeedbackBadge.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .setDuration(220)
            .setInterpolator(android.view.animation.OvershootInterpolator(1.2f))
            .start()

        val runnable = Runnable {
            hudFeedbackBadge.animate()
                .alpha(0f)
                .scaleX(0.9f)
                .scaleY(0.9f)
                .translationY(20f)
                .setDuration(200)
                .withEndAction {
                    hudFeedbackBadge.visibility = View.GONE
                }
                .start()
        }
        hudHideRunnable = runnable
        hudHandler.postDelayed(runnable, 1800)
    }

    private var isDismissing = false

    private fun returnToAudioHome() {
        if (isDismissing) return
        isDismissing = true

        val height = playerRootLayout.height.toFloat().let { if (it <= 0f) 2000f else it }
        playerRootLayout.animate()
            .translationY(height)
            .scaleX(0.92f)
            .scaleY(0.92f)
            .alpha(0.85f)
            .setDuration(280)
            .setInterpolator(androidx.interpolator.view.animation.FastOutSlowInInterpolator())
            .withEndAction {
                finish()
                overridePendingTransition(0, 0)
            }
            .start()
    }

    private fun formatTime(ms: Long): String {
        val minutes = TimeUnit.MILLISECONDS.toMinutes(ms)
        val seconds = TimeUnit.MILLISECONDS.toSeconds(ms) % 60
        return String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
    }

    override fun onDestroy() {
        super.onDestroy()
        progressHandler.removeCallbacks(updateProgressTask)
        media3Controller.release()
    }

    // Synced Lyrics Adapter
    private class SyncedLyricsAdapter(
        private var items: List<LyricLine>,
        private val onLineClick: (LyricLine) -> Unit
    ) : RecyclerView.Adapter<SyncedLyricsAdapter.ViewHolder>() {

        private var activePos = -1

        fun updateList(newItems: List<LyricLine>) {
            items = newItems
            activePos = -1
            notifyDataSetChanged()
        }

        fun setActiveIndex(pos: Int) {
            val prev = activePos
            activePos = pos
            if (prev != -1) notifyItemChanged(prev)
            if (activePos != -1) notifyItemChanged(activePos)
        }

        class ViewHolder(val tv: TextView) : RecyclerView.ViewHolder(tv)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_lyric_line, parent, false) as TextView
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = items[position]
            holder.tv.text = item.text
            val isActive = position == activePos

            if (isActive) {
                holder.tv.setTextColor(ContextCompat.getColor(holder.itemView.context, R.color.accent_cyan))
                holder.tv.textSize = 21f
                holder.tv.setTypeface(null, android.graphics.Typeface.BOLD)
                holder.tv.alpha = 1f
            } else {
                holder.tv.setTextColor(ContextCompat.getColor(holder.itemView.context, R.color.text_tertiary))
                holder.tv.textSize = 16f
                holder.tv.setTypeface(null, android.graphics.Typeface.NORMAL)
                holder.tv.alpha = 0.6f
            }

            holder.itemView.setOnClickListener { onLineClick(item) }
        }

        override fun getItemCount(): Int = items.size
    }
}