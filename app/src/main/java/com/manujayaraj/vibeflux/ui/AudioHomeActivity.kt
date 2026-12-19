package com.manujayaraj.vibeflux.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.text.Editable
import android.text.TextWatcher
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.ActionBarDrawerToggle
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GravityCompat
import androidx.core.view.isVisible
import androidx.drawerlayout.widget.DrawerLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.transition.AutoTransition
import androidx.transition.ChangeBounds
import androidx.transition.Fade
import androidx.transition.TransitionManager
import androidx.transition.TransitionSet
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import android.view.ViewGroup
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.navigation.NavigationView
import com.google.android.material.snackbar.Snackbar
import com.manujayaraj.vibeflux.R
import com.manujayaraj.vibeflux.data.AppLaunchManager
import com.manujayaraj.vibeflux.data.FavoritesRepository
import com.manujayaraj.vibeflux.data.PlaybackSessionManager
import com.manujayaraj.vibeflux.data.PlayerMode
import com.manujayaraj.vibeflux.data.PlaylistRepository
import com.manujayaraj.vibeflux.data.ScanPreferences
import com.manujayaraj.vibeflux.data.TrackCacheRepository
import com.manujayaraj.vibeflux.media.Media3Controller
import com.manujayaraj.vibeflux.models.AudioTrack
import com.manujayaraj.vibeflux.models.MediaFileItem
import com.manujayaraj.vibeflux.utils.ArtworkExtractor
import com.manujayaraj.vibeflux.utils.ColorUtils
import com.manujayaraj.vibeflux.utils.MediaScannerEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.OnBackPressedCallback

class AudioHomeActivity : AppCompatActivity() {

    private lateinit var drawerLayout: DrawerLayout
    private lateinit var navigationView: NavigationView
    private lateinit var btnOpenDrawer: ImageButton
    private lateinit var tvLibraryTitle: TextView
    private lateinit var recyclerView: RecyclerView
    private lateinit var miniPlayerCard: View
    private lateinit var layoutScannerLoader: View
    private lateinit var tvScannerVibeMessage: TextView
    private lateinit var scanProgressBar: com.google.android.material.progressindicator.LinearProgressIndicator
    private lateinit var tvScanPercentage: TextView
    private lateinit var tvScanTracksFound: TextView

    // Search & Empty State Views
    private lateinit var layoutSearchBar: View
    private lateinit var etSearchTracks: EditText
    private lateinit var btnToggleSearch: ImageButton
    private lateinit var btnClearSearch: ImageButton
    private lateinit var navTabAllTracks: TextView
    private lateinit var navTabAlbums: TextView
    private lateinit var navTabPlaylists: TextView
    private lateinit var navTabFavorites: TextView
    private lateinit var btnDrawerAddFolder: View
    private lateinit var layoutEmptyState: LinearLayout
    private lateinit var tvEmptyTitle: TextView
    private lateinit var tvEmptySubtitle: TextView
    private lateinit var btnEmptyAddFolder: Button

    // Fast Scroller Views
    private lateinit var layoutFastScrollTrack: FrameLayout
    private lateinit var cardFastScrollThumb: com.google.android.material.card.MaterialCardView
    private var isDraggingFastScroll = false
    private var lastFastScrollIndex = -1
    private var searchBarAnimator: android.animation.ValueAnimator? = null

    // In-Activity Navigation Back Stack
    sealed class NavDestination {
        object AllSongs : NavDestination()
        object Albums : NavDestination()
        object Artists : NavDestination()
        object Genres : NavDestination()
        object Playlists : NavDestination()
        object Folders : NavDestination()
        data class CategoryTracks(val title: String, val tracks: List<MediaFileItem>, val parentDestination: NavDestination) : NavDestination()
        data class PlaylistTracks(val playlist: com.manujayaraj.vibeflux.data.Playlist) : NavDestination()
    }

    private var currentNavDestination: NavDestination = NavDestination.AllSongs
    private val navigationStack = ArrayDeque<NavDestination>()
    private var lastBackPressTimestamp = 0L
    private var lastExitPromptTimestamp = 0L
    private var hasRestoredSession = false

    // Caches for Category Grids to avoid UI freezes on tab switching / back press
    private var cachedAlbums: List<GridCategoryItem>? = null
    private var cachedArtists: List<GridCategoryItem>? = null
    private var cachedGenres: List<GridCategoryItem>? = null
    private var cachedFolders: List<CategoryItem>? = null

    private fun invalidateCategoryCaches() {
        cachedAlbums = null
        cachedArtists = null
        cachedGenres = null
        cachedFolders = null
    }

    // Controllers & Repositories
    private lateinit var media3Controller: Media3Controller
    private lateinit var scanPreferences: ScanPreferences
    private lateinit var sessionManager: PlaybackSessionManager
    private lateinit var launchManager: AppLaunchManager
    private lateinit var trackCacheRepo: TrackCacheRepository
    private lateinit var playlistRepo: PlaylistRepository

    private var mediaListAdapter: MediaListAdapter? = null
    private val allScannedTracks = mutableListOf<MediaFileItem>()
    private var currentPlayingIndex = 0

    // Section tracking for search-context awareness
    private var currentSection = "all_songs"
    private var currentSectionTracks: List<MediaFileItem> = allScannedTracks

    // Vibe Scanner Messages Rotation
    private val vibeMessages = arrayOf(
        "Finding good music for you, please wait...",
        "Tuning into good vibrations... ✨",
        "Organizing your soundwaves... 🎧",
        "Polishing your album art... 🎨",
        "Almost ready to vibe! 🚀"
    )
    private var messageIndex = 0
    private val vibeHandler = Handler(Looper.getMainLooper())
    private val vibeRunnable = object : Runnable {
        override fun run() {
            messageIndex = (messageIndex + 1) % vibeMessages.size
            tvScannerVibeMessage.animate().alpha(0f).setDuration(250).withEndAction {
                tvScannerVibeMessage.text = vibeMessages[messageIndex]
                tvScannerVibeMessage.animate().alpha(1f).setDuration(250).start()
            }.start()
            vibeHandler.postDelayed(this, 2800)
        }
    }

    // Mini Player Controls
    private var cardMiniPlayer: View? = null
    private var tvMiniTitle: TextView? = null
    private var tvMiniArtist: TextView? = null
    private var btnMiniPrevious: ImageButton? = null
    private var btnMiniPlayPause: ImageButton? = null
    private var btnMiniNext: ImageButton? = null

    private val openFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        uri?.let {
            contentResolver.takePersistableUriPermission(
                it,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            scanPreferences.addFolderUri(it.toString())
            startProgressiveScan(isFirstTime = allScannedTracks.isEmpty())
        }
    }

    /** Root URI to force the folder picker to always start from device root */
    private val folderPickerRootUri: Uri by lazy {
        DocumentsContract.buildRootUri("com.android.externalstorage.documents", "primary")
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions.values.all { it }) {
            openFolderLauncher.launch(folderPickerRootUri)
        } else {
            recyclerView.showGlassMessage("Storage permission required")
        }
    }

    private var pendingDeleteTrackUri: Uri? = null
    private val deleteTrackLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            onTrackDeletedFromHome(pendingDeleteTrackUri)
        } else {
            recyclerView.showGlassMessage("Track deletion cancelled")
        }
        pendingDeleteTrackUri = null
    }

    private val autoMediaPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions.values.any { it }) {
            startProgressiveScan(isFirstTime = allScannedTracks.isEmpty())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = androidx.core.content.ContextCompat.getColor(this, R.color.bg_canvas)
        window.navigationBarColor = androidx.core.content.ContextCompat.getColor(this, R.color.bg_canvas)
        setContentView(R.layout.activity_audio_home)

        // 1. Initialize Repositories & Session Handlers
        scanPreferences = ScanPreferences(this)
        sessionManager = PlaybackSessionManager(this)
        launchManager = AppLaunchManager(this)
        trackCacheRepo = TrackCacheRepository(this)
        playlistRepo = PlaylistRepository(this)
        FavoritesRepository.init(this)
        launchManager.lastPlayerMode = PlayerMode.AUDIO

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                FavoritesRepository.favoritesFlow.collect {
                    if (currentSection == "favorites") {
                        displayFavorites()
                    }
                }
            }
        }

        // 2. Bind Layout Views
        drawerLayout = findViewById(R.id.drawerLayout)
        drawerLayout.setStatusBarBackgroundColor(androidx.core.content.ContextCompat.getColor(this, R.color.bg_canvas))
        navigationView = findViewById(R.id.navigationView)
        btnOpenDrawer = findViewById(R.id.btnOpenDrawer)
        tvLibraryTitle = findViewById(R.id.tvLibraryTitle)
        recyclerView = findViewById(R.id.recyclerViewAudio)
        miniPlayerCard = findViewById(R.id.miniPlayerCard)
        layoutScannerLoader = findViewById(R.id.layoutScannerLoader)
        tvScannerVibeMessage = findViewById(R.id.tvScannerVibeMessage)
        scanProgressBar = findViewById(R.id.scanProgressBar)
        tvScanPercentage = findViewById(R.id.tvScanPercentage)
        tvScanTracksFound = findViewById(R.id.tvScanTracksFound)

        // 3. Bind Search & Empty State Views
        layoutSearchBar = findViewById(R.id.layoutSearchBar)
        etSearchTracks = findViewById(R.id.etSearchTracks)
        btnToggleSearch = findViewById(R.id.btnToggleSearch)
        btnClearSearch = findViewById(R.id.btnClearSearch)
        layoutEmptyState = findViewById(R.id.layoutEmptyState)
        tvEmptyTitle = findViewById(R.id.tvEmptyTitle)
        tvEmptySubtitle = findViewById(R.id.tvEmptySubtitle)
        btnEmptyAddFolder = findViewById(R.id.btnEmptyAddFolder)

        // Bind Fast Scroll Views
        layoutFastScrollTrack = findViewById(R.id.layoutFastScrollTrack)
        cardFastScrollThumb = findViewById(R.id.cardFastScrollThumb)
        setupFastScroller()

        navTabAllTracks = findViewById(R.id.navTabAllTracks)
        navTabAlbums = findViewById(R.id.navTabAlbums)
        navTabPlaylists = findViewById(R.id.navTabPlaylists)
        navTabFavorites = findViewById(R.id.navTabFavorites)
        btnDrawerAddFolder = findViewById(R.id.btnDrawerAddFolder)

        setupDrawerNavigation()
        setupBottomNavBar()
        setupSearchFunctionality()
        initMiniPlayerViews()

        lifecycleScope.launch {
            com.manujayaraj.vibeflux.media.VibeFluxMediaService.playerErrors.collect { msg ->
                recyclerView.showGlassMessage(msg)
            }
        }

        // Modern OnBackPressedDispatcher with debounced in-activity back stack navigation
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBackNavigation()
            }
        })

        media3Controller = Media3Controller(this)
        media3Controller.connect {
            setupMiniPlayerListener()
        }

        setupMiniPlayerClickListeners()

        // 4. Non-blocking Cache Load on background I/O to ensure zero startup delay from MainActivity
        lifecycleScope.launch {
            val cached = withContext(Dispatchers.IO) {
                trackCacheRepo.getCachedTracks()
            }
            if (cached.isNotEmpty()) {
                allScannedTracks.clear()
                allScannedTracks.addAll(cached)
                invalidateCategoryCaches()
                displayAllSongs(addToBackStack = false)
            } else {
                updateEmptyState(
                    isEmpty = true,
                    title = "It's so lonely here... 🎧",
                    subtitle = "No tracks found. Scan device music or add folders to bring your soundwaves to life!",
                    showAddFolderButton = true
                )
            }

            // 5. Automatic Media Scan or Permission Prompt
            checkAndStartAutoScan(isFirstTime = cached.isEmpty())
        }
    }

    private fun checkAndStartAutoScan(isFirstTime: Boolean) {
        // Only scan if the user has configured at least one folder
        if (scanPreferences.scannedFolderUris.isEmpty()) {
            if (allScannedTracks.isEmpty()) {
                updateEmptyState(
                    isEmpty = true,
                    title = "No Music Folders Added 🎧",
                    subtitle = "Tap \"Add Music Folders\" to tell VibeFlux where your music lives.",
                    showAddFolderButton = true
                )
            }
            return
        }

        // MediaStore queries require audio permission
        val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

        val hasPermission = permissions.all {
            androidx.core.content.ContextCompat.checkSelfPermission(this, it) == android.content.pm.PackageManager.PERMISSION_GRANTED
        }

        if (!hasPermission) {
            autoMediaPermissionLauncher.launch(permissions)
            return
        }

        if (isFirstTime) {
            startProgressiveScan(isFirstTime = true)
        } else {
            if (scanPreferences.isScanOnLaunchEnabled) {
                startProgressiveScan(isFirstTime = false)
            }
        }
    }

    private fun animateSearchBarToggle(show: Boolean) {
        searchBarAnimator?.cancel()

        val targetHeight = (48 * resources.displayMetrics.density).toInt()
        val targetBottomMargin = (10 * resources.displayMetrics.density).toInt()

        if (show) {
            layoutSearchBar.visibility = View.VISIBLE
            val params = layoutSearchBar.layoutParams as ViewGroup.MarginLayoutParams
            params.height = 0
            params.bottomMargin = 0
            layoutSearchBar.layoutParams = params
            layoutSearchBar.alpha = 0f
            layoutSearchBar.translationY = -15f

            searchBarAnimator = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 260
                interpolator = FastOutSlowInInterpolator()
                addUpdateListener { va ->
                    val fraction = va.animatedValue as Float
                    params.height = (fraction * targetHeight).toInt()
                    params.bottomMargin = (fraction * targetBottomMargin).toInt()
                    layoutSearchBar.layoutParams = params
                    layoutSearchBar.alpha = fraction
                    layoutSearchBar.translationY = (1f - fraction) * -15f
                }
                start()
            }
            etSearchTracks.requestFocus()
            val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.showSoftInput(etSearchTracks, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        } else {
            val params = layoutSearchBar.layoutParams as ViewGroup.MarginLayoutParams
            val initialHeight = layoutSearchBar.height.let { if (it > 0) it else targetHeight }
            val initialMargin = params.bottomMargin.let { if (it > 0) it else targetBottomMargin }

            searchBarAnimator = android.animation.ValueAnimator.ofFloat(1f, 0f).apply {
                duration = 220
                interpolator = FastOutSlowInInterpolator()
                addUpdateListener { va ->
                    val fraction = va.animatedValue as Float
                    params.height = (fraction * initialHeight).toInt()
                    params.bottomMargin = (fraction * initialMargin).toInt()
                    layoutSearchBar.layoutParams = params
                    layoutSearchBar.alpha = fraction
                    layoutSearchBar.translationY = (1f - fraction) * -15f
                }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        layoutSearchBar.visibility = View.GONE
                        params.height = targetHeight
                        params.bottomMargin = targetBottomMargin
                        layoutSearchBar.layoutParams = params
                        layoutSearchBar.alpha = 1f
                        layoutSearchBar.translationY = 0f
                    }
                })
                start()
            }
            val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(etSearchTracks.windowToken, 0)
            if (etSearchTracks.text.isNotEmpty()) {
                etSearchTracks.setText("")
            } else {
                restoreCurrentSection()
            }
        }
    }

    private fun setupSearchFunctionality() {
        btnToggleSearch.setOnClickListener {
            animateSearchBarToggle(!layoutSearchBar.isVisible)
        }

        btnClearSearch.setOnClickListener {
            etSearchTracks.setText("")
            restoreCurrentSection()
        }

        etSearchTracks.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val query = s?.toString()?.trim() ?: ""
                btnClearSearch.visibility = if (query.isNotEmpty()) View.VISIBLE else View.GONE
                filterTracks(query)
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        btnEmptyAddFolder.setOnClickListener {
            checkPermissionsAndOpenFolder()
        }
    }

    /** Restores the display to whatever section the user was on before searching */
    private fun restoreCurrentSection() {
        when (val dest = currentNavDestination) {
            is NavDestination.AllSongs -> displayAllSongs(addToBackStack = false)
            is NavDestination.Albums -> displayAlbums(addToBackStack = false)
            is NavDestination.Artists -> displayArtists(addToBackStack = false)
            is NavDestination.Genres -> displayGenres(addToBackStack = false)
            is NavDestination.Playlists -> displayPlaylists(addToBackStack = false)
            is NavDestination.Folders -> displayFolders(addToBackStack = false)
            is NavDestination.CategoryTracks -> openCategoryTracks(
                title = dest.title,
                tracks = dest.tracks,
                parentDestination = dest.parentDestination,
                addToBackStack = false
            )
            is NavDestination.PlaylistTracks -> openPlaylistTracks(dest.playlist, addToBackStack = false)
        }
    }

    private fun filterTracks(query: String) {
        if (query.isEmpty()) {
            restoreCurrentSection()
            return
        }

        val source = currentSectionTracks.ifEmpty { allScannedTracks }
        val filtered = source.filter {
            it.title.contains(query, ignoreCase = true) ||
                    it.artist.contains(query, ignoreCase = true) ||
                    it.album.contains(query, ignoreCase = true)
        }

        tvLibraryTitle.text = "Results (${filtered.size})"
        val layoutManager = LinearLayoutManager(this)
        recyclerView.layoutManager = layoutManager

        val activeUri = media3Controller.getController()?.currentMediaItem?.mediaId ?: sessionManager.lastTrackUri

        mediaListAdapter = MediaListAdapter(
            items = filtered,
            activePlayingUri = activeUri,
            onItemClick = { _, index ->
                playTrackList(filtered, index)
            },
            onItemLongClick = { track, _ ->
                openTrackActionsSheet(track)
            }
        )
        recyclerView.adapter = mediaListAdapter

        layoutFastScrollTrack.visibility = View.GONE
        updateEmptyState(
            isEmpty = filtered.isEmpty(),
            title = "No Matches Found 🔍",
            subtitle = "We couldn't find any songs matching '$query'",
            showAddFolderButton = false
        )
    }

    private fun updateEmptyState(
        isEmpty: Boolean,
        title: String,
        subtitle: String,
        showAddFolderButton: Boolean = true
    ) {
        layoutEmptyState.visibility = if (isEmpty) View.VISIBLE else View.GONE
        recyclerView.visibility = if (isEmpty) View.GONE else View.VISIBLE
        tvEmptyTitle.text = title
        tvEmptySubtitle.text = subtitle
        btnEmptyAddFolder.visibility = if (showAddFolderButton) View.VISIBLE else View.GONE
    }

    private fun setupFastScroller() {
        recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (!isDraggingFastScroll && layoutFastScrollTrack.isVisible) {
                    syncFastScrollWithRecyclerView()
                }
            }
        })

        layoutFastScrollTrack.setOnTouchListener { _, event ->
            if (allScannedTracks.isEmpty()) return@setOnTouchListener false

            when (event.action) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    isDraggingFastScroll = true
                    val trackHeight = layoutFastScrollTrack.height.toFloat()
                    val thumbHeight = cardFastScrollThumb.height.toFloat()
                    val availableHeight = (trackHeight - thumbHeight).coerceAtLeast(1f)

                    val clampedY = (event.y - thumbHeight / 2f).coerceIn(0f, availableHeight)
                    cardFastScrollThumb.translationY = clampedY

                    val scrollRatio = (clampedY / availableHeight).coerceIn(0f, 1f)
                    val targetIndex = (scrollRatio * (allScannedTracks.size - 1)).toInt().coerceIn(0, allScannedTracks.size - 1)

                    if (targetIndex != lastFastScrollIndex) {
                        lastFastScrollIndex = targetIndex
                        (recyclerView.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(targetIndex, 0)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isDraggingFastScroll = false
                    lastFastScrollIndex = -1
                    true
                }
                else -> false
            }
        }
    }

    private fun syncFastScrollWithRecyclerView() {
        val lm = recyclerView.layoutManager as? LinearLayoutManager ?: return
        val totalItems = allScannedTracks.size
        if (totalItems <= 1) return

        val firstPos = lm.findFirstVisibleItemPosition().coerceAtLeast(0)
        val visibleCount = recyclerView.childCount
        val maxScroll = (totalItems - visibleCount).coerceAtLeast(1)
        val ratio = (firstPos.toFloat() / maxScroll).coerceIn(0f, 1f)

        val trackHeight = layoutFastScrollTrack.height.toFloat()
        val thumbHeight = cardFastScrollThumb.height.toFloat()
        val availableHeight = (trackHeight - thumbHeight).coerceAtLeast(0f)

        cardFastScrollThumb.translationY = ratio * availableHeight
    }

    private fun updateFastScrollThumb() {
        if (!tvLibraryTitle.text.toString().startsWith("All Songs") || allScannedTracks.size < 10) {
            layoutFastScrollTrack.visibility = View.GONE
            return
        }
        layoutFastScrollTrack.visibility = View.VISIBLE

        layoutFastScrollTrack.post {
            val trackHeight = layoutFastScrollTrack.height
            if (trackHeight > 0 && allScannedTracks.isNotEmpty()) {
                val dynamicHeight = (trackHeight * (12f / allScannedTracks.size.coerceAtLeast(12))).toInt().coerceIn(36, 140)
                val params = cardFastScrollThumb.layoutParams
                params.height = dynamicHeight
                cardFastScrollThumb.layoutParams = params
                syncFastScrollWithRecyclerView()
            }
        }
    }

    private fun isSameTrack(a: MediaFileItem, b: MediaFileItem): Boolean {
        if (a.uri == b.uri) return true
        val sameName = a.name.equals(b.name, ignoreCase = true)
        val sameFolder = normalizeFolderPath(a.folderPath).equals(normalizeFolderPath(b.folderPath), ignoreCase = true)
        if (sameName && sameFolder) return true
        val sameTitle = a.title.trim().equals(b.title.trim(), ignoreCase = true)
        val sameArtist = a.artist.trim().equals(b.artist.trim(), ignoreCase = true)
        val durDiff = Math.abs(a.durationMs - b.durationMs)
        return (sameTitle && (sameArtist || a.artist.isBlank() || b.artist.isBlank()) && durDiff < 3000L) ||
               (sameName && durDiff < 3000L)
    }

    private fun startProgressiveScan(isFirstTime: Boolean) {
        if (isFirstTime) {
            // Clear stale tracks to force a full rescan with proper MediaStore URIs
            allScannedTracks.clear()
            scanProgressBar.progress = 0
            tvScanPercentage.text = "0%"
            tvScanTracksFound.text = "0 tracks found"
            layoutScannerLoader.visibility = View.VISIBLE
            vibeHandler.post(vibeRunnable)
        }

        lifecycleScope.launch {
            MediaScannerEngine.scanProgressive(this@AudioHomeActivity).collect { update ->
                update.item?.let { newItem ->
                    if (allScannedTracks.none { isSameTrack(it, newItem) }) {
                        // Binary search insertion to keep list alphabetically sorted at all times
                        val insertionIndex = allScannedTracks.binarySearch {
                            String.CASE_INSENSITIVE_ORDER.compare(it.title, newItem.title)
                        }.let { if (it < 0) -it - 1 else it }

                        allScannedTracks.add(insertionIndex, newItem)

                        if (tvLibraryTitle.text.toString().startsWith("All Songs")) {
                            tvLibraryTitle.text = "All Songs (${allScannedTracks.size})"
                            mediaListAdapter?.notifyItemInserted(insertionIndex)
                            updateEmptyState(false, "", "", showAddFolderButton = false)
                            updateFastScrollThumb()
                        }
                        updateDrawerTrackCountBadge()
                    }
                }

                if (isFirstTime) {
                    scanProgressBar.progress = update.progressPercent
                    tvScanPercentage.text = "${update.progressPercent}%"
                    val count = update.tracksFound.coerceAtLeast(allScannedTracks.size)
                    tvScanTracksFound.text = if (count == 1) "1 track found" else "$count tracks found"
                }
            }

            invalidateCategoryCaches()
            trackCacheRepo.saveTracks(allScannedTracks)

            if (isFirstTime) {
                scanProgressBar.progress = 100
                tvScanPercentage.text = "100%"
                val count = allScannedTracks.size
                tvScanTracksFound.text = if (count == 1) "1 track found" else "$count tracks found"
                kotlinx.coroutines.delay(350)
                vibeHandler.removeCallbacks(vibeRunnable)
                layoutScannerLoader.animate().alpha(0f).setDuration(300).withEndAction {
                    layoutScannerLoader.visibility = View.GONE
                    layoutScannerLoader.alpha = 1f
                }.start()
                displayAllSongs(addToBackStack = false)
            } else {
                restoreCurrentSection()
            }
        }
    }

    private fun setupDrawerNavigation() {
        navigationView.bringToFront()

        val toggle = ActionBarDrawerToggle(
            this,
            drawerLayout,
            R.string.navigation_drawer_open,
            R.string.navigation_drawer_close
        )
        drawerLayout.addDrawerListener(toggle)
        toggle.syncState()

        btnOpenDrawer.setOnClickListener {
            if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
                drawerLayout.closeDrawer(GravityCompat.START)
            } else {
                drawerLayout.openDrawer(GravityCompat.START)
            }
        }

        navigationView.setNavigationItemSelectedListener { menuItem ->
            layoutSearchBar.visibility = View.GONE
            menuItem.isChecked = true
            when (menuItem.itemId) {
                R.id.nav_current -> openFullPlayer()
                R.id.nav_all_songs -> {
                    navigationStack.clear()
                    displayAllSongs(addToBackStack = false)
                }
                R.id.nav_albums -> displayAlbums(addToBackStack = true)
                R.id.nav_artists -> displayArtists(addToBackStack = true)
                R.id.nav_genres -> displayGenres(addToBackStack = true)
                R.id.nav_playlists -> displayPlaylists(addToBackStack = true)
                R.id.nav_folders -> displayFolders(addToBackStack = true)

                R.id.nav_equalizer -> showEqualizerDialog()
                R.id.nav_settings -> showSettingsBottomSheet()
                R.id.nav_about -> AboutBottomSheet().show(supportFragmentManager, AboutBottomSheet.TAG)
            }
            drawerLayout.closeDrawer(GravityCompat.START)
            true
        }
        // Set All Songs as initially checked
        navigationView.setCheckedItem(R.id.nav_all_songs)
        updateDrawerTrackCountBadge()

        btnDrawerAddFolder.setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            checkPermissionsAndOpenFolder()
        }
    }

    private fun updateDrawerTrackCountBadge() {
        val menuItem = navigationView.menu.findItem(R.id.nav_all_songs) ?: return
        val density = resources.displayMetrics.density
        val badge = (menuItem.actionView as? TextView) ?: TextView(this).apply {
            setBackgroundResource(R.drawable.bg_quality_pill)
            setTextColor(androidx.core.content.ContextCompat.getColor(context, R.color.accent_cyan))
            textSize = 11f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding((8 * density).toInt(), (2 * density).toInt(), (8 * density).toInt(), (2 * density).toInt())
            gravity = android.view.Gravity.CENTER
            layoutParams = android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.CENTER_VERTICAL
            )
            menuItem.actionView = this
        }
        badge.text = allScannedTracks.size.toString()
    }

    private fun setupBottomNavBar() {
        navTabAllTracks.setOnClickListener {
            navigationStack.clear()
            displayAllSongs(addToBackStack = false)
        }
        navTabAlbums.setOnClickListener {
            displayAlbums(addToBackStack = true)
        }
        navTabPlaylists.setOnClickListener {
            displayPlaylists(addToBackStack = true)
        }
        navTabFavorites.setOnClickListener {
            displayFavorites()
        }
        updateBottomNavSelection(R.id.navTabAllTracks)
    }

    private fun updateBottomNavSelection(activeTabId: Int) {
        val tabs = listOf(navTabAllTracks, navTabAlbums, navTabPlaylists, navTabFavorites)
        val gold = androidx.core.content.ContextCompat.getColor(this, R.color.accent_gold)
        val secondary = androidx.core.content.ContextCompat.getColor(this, R.color.text_secondary)
        for (tab in tabs) {
            if (tab.id == activeTabId) {
                tab.setBackgroundResource(R.drawable.bg_glass_card_active)
                tab.setTextColor(gold)
                tab.setTypeface(null, android.graphics.Typeface.BOLD)
            } else {
                tab.setBackgroundResource(0)
                tab.setTextColor(secondary)
                tab.setTypeface(null, android.graphics.Typeface.NORMAL)
            }
        }
    }

    private fun displayFavorites() {
        updateBottomNavSelection(R.id.navTabFavorites)
        val favUris = FavoritesRepository.favoritesFlow.value
        val favFromStore = allScannedTracks.filter { favUris.contains(it.uri.toString()) }
        val legacyFavTracks = playlistRepo.getAllPlaylists()
            .firstOrNull { it.name.equals("Favorites", ignoreCase = true) }
            ?.tracks ?: emptyList()
        val favTracks = (favFromStore + legacyFavTracks).distinctBy { it.uri.toString() }
        currentSection = "favorites"
        currentSectionTracks = favTracks
        tvLibraryTitle.text = "Favorites (${favTracks.size})"
        recyclerView.layoutManager = LinearLayoutManager(this)
        val activeUri = media3Controller.getController()?.currentMediaItem?.mediaId ?: sessionManager.lastTrackUri
        mediaListAdapter = MediaListAdapter(
            items = favTracks,
            activePlayingUri = activeUri,
            onItemClick = { _, index -> playTrackList(favTracks, index) },
            onItemLongClick = { item, _ -> openTrackActionsSheet(item) }
        )
        recyclerView.adapter = mediaListAdapter
        if (favTracks.isEmpty()) {
            updateEmptyState(true, "No Favorites Yet", "Tap the heart icon on any track or long-press a track to add it to Favorites.", showAddFolderButton = false)
        } else {
            updateEmptyState(false, "", "", showAddFolderButton = false)
        }
        updateFastScrollThumb()
    }

    private fun displayAllSongs(addToBackStack: Boolean = true) {
        if (addToBackStack && currentNavDestination !is NavDestination.AllSongs) {
            navigationStack.addLast(currentNavDestination)
        }
        currentNavDestination = NavDestination.AllSongs
        currentSection = "all_songs"
        currentSectionTracks = allScannedTracks
        navigationView.setCheckedItem(R.id.nav_all_songs)
        updateBottomNavSelection(R.id.navTabAllTracks)
        updateDrawerTrackCountBadge()
        tvLibraryTitle.text = "All Songs (${allScannedTracks.size})"
        val layoutManager = LinearLayoutManager(this)
        recyclerView.layoutManager = layoutManager

        val controller = media3Controller.getController()

        // Restore last session on cold start once if idle
        if (!hasRestoredSession && controller?.currentMediaItem == null && sessionManager.hasSavedSession && allScannedTracks.isNotEmpty()) {
            hasRestoredSession = true
            val audioTracks = allScannedTracks.map {
                AudioTrack(it.title, it.artist, it.album, it.uri.toString(), it.durationMs)
            }
            val targetIndex = sessionManager.lastTrackIndex.coerceIn(0, audioTracks.size - 1)
            media3Controller.restoreSession(audioTracks, targetIndex, sessionManager.lastPositionMs)
        }

        val activeUri = controller?.currentMediaItem?.mediaId ?: sessionManager.lastTrackUri
        mediaListAdapter = MediaListAdapter(
            items = allScannedTracks,
            activePlayingUri = activeUri,
            onItemClick = { _, index ->
                currentPlayingIndex = index
                playTrackList(allScannedTracks, index)
            },
            onItemLongClick = { track, _ ->
                openTrackActionsSheet(track)
            }
        )
        recyclerView.adapter = mediaListAdapter

        // Auto-scroll to the active/playing song
        if (activeUri != null && allScannedTracks.isNotEmpty()) {
            val activeIndex = allScannedTracks.indexOfFirst { it.uri.toString() == activeUri }
            if (activeIndex != -1) {
                recyclerView.post {
                    layoutManager.scrollToPositionWithOffset(activeIndex, 120)
                }
            }
        }

        updateEmptyState(
            isEmpty = allScannedTracks.isEmpty(),
            title = "It's so lonely here... 🎧",
            subtitle = "No tracks found. Add music folders to bring your soundwaves to life!",
            showAddFolderButton = true
        )
        updateFastScrollThumb()
    }

    private fun displayAlbums(addToBackStack: Boolean = true) {
        if (addToBackStack && currentNavDestination !is NavDestination.Albums) {
            navigationStack.addLast(currentNavDestination)
        }
        currentNavDestination = NavDestination.Albums
        currentSection = "albums"
        currentSectionTracks = allScannedTracks
        navigationView.setCheckedItem(R.id.nav_albums)
        updateBottomNavSelection(R.id.navTabAlbums)
        layoutFastScrollTrack.visibility = View.GONE
        tvLibraryTitle.text = "Albums"
        recyclerView.layoutManager = GridLayoutManager(this, 2)

        val gridItems = cachedAlbums ?: run {
            val grouped = allScannedTracks.groupBy { it.album }
            grouped.map { (albumName, songs) ->
                GridCategoryItem(
                    title = albumName,
                    subtitle = "${songs.size} Tracks",
                    representativeUri = songs.firstOrNull()?.uri,
                    originalItems = songs
                )
            }.also { cachedAlbums = it }
        }
        recyclerView.adapter = CategoryGridAdapter(gridItems) { selected ->
            openCategoryTracks(selected.title, selected.originalItems, parentDestination = NavDestination.Albums, addToBackStack = true)
        }

        updateEmptyState(
            isEmpty = gridItems.isEmpty(),
            title = "No Albums Found 💿",
            subtitle = "Add folders with tagged music to browse albums."
        )
    }

    private fun displayArtists(addToBackStack: Boolean = true) {
        if (addToBackStack && currentNavDestination !is NavDestination.Artists) {
            navigationStack.addLast(currentNavDestination)
        }
        currentNavDestination = NavDestination.Artists
        currentSection = "artists"
        currentSectionTracks = allScannedTracks
        navigationView.setCheckedItem(R.id.nav_artists)
        layoutFastScrollTrack.visibility = View.GONE
        tvLibraryTitle.text = "Artists"
        recyclerView.layoutManager = GridLayoutManager(this, 2)

        val gridItems = cachedArtists ?: run {
            val grouped = allScannedTracks.groupBy { it.artist }
            grouped.map { (artistName, songs) ->
                GridCategoryItem(
                    title = artistName,
                    subtitle = "${songs.size} Tracks",
                    representativeUri = songs.firstOrNull()?.uri,
                    originalItems = songs
                )
            }.also { cachedArtists = it }
        }
        recyclerView.adapter = CategoryGridAdapter(gridItems) { selected ->
            openCategoryTracks(selected.title, selected.originalItems, parentDestination = NavDestination.Artists, addToBackStack = true)
        }

        updateEmptyState(
            isEmpty = gridItems.isEmpty(),
            title = "No Artists Found 🎤",
            subtitle = "Add folders with tagged music to browse artists."
        )
    }

    private fun displayGenres(addToBackStack: Boolean = true) {
        if (addToBackStack && currentNavDestination !is NavDestination.Genres) {
            navigationStack.addLast(currentNavDestination)
        }
        currentNavDestination = NavDestination.Genres
        currentSection = "genres"
        currentSectionTracks = allScannedTracks
        navigationView.setCheckedItem(R.id.nav_genres)
        layoutFastScrollTrack.visibility = View.GONE
        tvLibraryTitle.text = "Genres"
        recyclerView.layoutManager = GridLayoutManager(this, 2)

        val gridItems = cachedGenres ?: run {
            val grouped = allScannedTracks.groupBy { it.genre }
            grouped.map { (genreName, songs) ->
                GridCategoryItem(
                    title = genreName,
                    subtitle = "${songs.size} Tracks",
                    representativeUri = songs.firstOrNull()?.uri,
                    originalItems = songs
                )
            }.also { cachedGenres = it }
        }
        recyclerView.adapter = CategoryGridAdapter(gridItems) { selected ->
            openCategoryTracks(selected.title, selected.originalItems, parentDestination = NavDestination.Genres, addToBackStack = true)
        }

        updateEmptyState(
            isEmpty = gridItems.isEmpty(),
            title = "No Genres Found 🎷",
            subtitle = "Add folders with tagged music to browse genres."
        )
    }

    private fun displayPlaylists(addToBackStack: Boolean = true) {
        if (addToBackStack && currentNavDestination !is NavDestination.Playlists) {
            navigationStack.addLast(currentNavDestination)
        }
        currentNavDestination = NavDestination.Playlists
        currentSection = "playlists"
        currentSectionTracks = allScannedTracks
        navigationView.setCheckedItem(R.id.nav_playlists)
        updateBottomNavSelection(R.id.navTabPlaylists)
        layoutFastScrollTrack.visibility = View.GONE
        tvLibraryTitle.text = "Playlists"
        recyclerView.layoutManager = LinearLayoutManager(this)

        val userPlaylists = playlistRepo.getAllPlaylists()
        val categoryItems = mutableListOf<CategoryItem>()

        // 1. Smart "Recently Added" playlist — always pinned at top of Playlists tab
        val cutoffMs = System.currentTimeMillis() - java.util.concurrent.TimeUnit.DAYS.toMillis(7)
        val recentTracks = allScannedTracks
            .filter { it.dateAddedMs >= cutoffMs }
            .sortedByDescending { it.dateAddedMs }
            .toMutableList()
        val recentlyAddedPlaylist = com.manujayaraj.vibeflux.data.Playlist(
            id = "system_recently_added",
            name = "Recently Added",
            tracks = recentTracks,
            isSystem = true
        )
        categoryItems.add(
            CategoryItem(
                recentlyAddedPlaylist.name,
                "${recentTracks.size} ${if (recentTracks.size == 1) "track" else "tracks"} • Last 7 days",
                R.drawable.ic_playlist_modern,
                recentTracks
            )
        )

        // 2. Create New Playlist
        categoryItems.add(
            CategoryItem("➕ Create New Playlist", "Tap to add an empty playlist", R.drawable.ic_playlist_modern, emptyList())
        )

        // 3. User playlists
        categoryItems.addAll(userPlaylists.map { pl ->
            CategoryItem(
                pl.name,
                "${pl.tracks.size} tracks",
                R.drawable.ic_playlist_modern,
                pl.tracks
            )
        })

        recyclerView.adapter = CategoryListAdapter(
            categoryItems,
            onItemClick = { selected ->
                if (selected.title.startsWith("➕")) {
                    TrackActionHelper.showCreatePlaylistDialog(this, playlistRepo) {
                        displayPlaylists(addToBackStack = false)
                    }
                } else if (selected.title == recentlyAddedPlaylist.name) {
                    openPlaylistTracks(recentlyAddedPlaylist, addToBackStack = true)
                } else {
                    val matchingPlaylist = userPlaylists.find { it.name == selected.title }
                    if (matchingPlaylist != null) {
                        openPlaylistTracks(matchingPlaylist, addToBackStack = true)
                    }
                }
            },
            onItemLongClick = { selected ->
                val matchingPlaylist = userPlaylists.find { it.name == selected.title }
                if (matchingPlaylist != null && !matchingPlaylist.isSystem) {
                    TrackActionHelper.showPlaylistManageMenu(this, matchingPlaylist, playlistRepo) {
                        displayPlaylists(addToBackStack = false)
                    }
                }
            }
        )

        updateEmptyState(false, "", "", showAddFolderButton = false)
    }

    private fun openPlaylistTracks(playlist: com.manujayaraj.vibeflux.data.Playlist, addToBackStack: Boolean = true) {
        if (addToBackStack) {
            navigationStack.addLast(currentNavDestination)
        }
        currentNavDestination = NavDestination.PlaylistTracks(playlist)
        currentSection = playlist.name
        currentSectionTracks = playlist.tracks
        navigationView.setCheckedItem(R.id.nav_playlists)
        updateBottomNavSelection(R.id.navTabPlaylists)
        layoutFastScrollTrack.visibility = View.GONE
        tvLibraryTitle.text = playlist.name
        val layoutManager = LinearLayoutManager(this)
        recyclerView.layoutManager = layoutManager

        val activeUri = media3Controller.getController()?.currentMediaItem?.mediaId ?: sessionManager.lastTrackUri

        mediaListAdapter = MediaListAdapter(
            items = playlist.tracks,
            activePlayingUri = activeUri,
            onItemClick = { _, index ->
                playTrackList(playlist.tracks, index)
            },
            onItemLongClick = { track, _ ->
                openTrackActionsSheet(track)
            }
        )
        recyclerView.adapter = mediaListAdapter

        updateEmptyState(
            isEmpty = playlist.tracks.isEmpty(),
            title = "Playlist is Empty 🎧",
            subtitle = "You can add songs to '${playlist.name}' from the All Songs list or full screen player.",
            showAddFolderButton = false
        )
    }

    private fun normalizeFolderPath(rawPath: String): String {
        if (rawPath.isBlank()) return "Music"
        var p = rawPath.trim().replace("\\", "/")
        while (p.contains("//")) {
            p = p.replace("//", "/")
        }
        val parts = p.split("/").map { it.trim() }.filter { it.isNotEmpty() }
        p = parts.joinToString("/")

        val prefixes = listOf(
            "storage/emulated/0",
            "sdcard",
            "mnt/sdcard",
            "storage/emulated/legacy"
        )
        for (prefix in prefixes) {
            if (p.equals(prefix, ignoreCase = true)) {
                return "Internal Storage"
            }
            if (p.startsWith("$prefix/", ignoreCase = true)) {
                val stripped = p.substring(prefix.length + 1).trim()
                if (stripped.isNotEmpty()) return stripped
            }
        }

        val sdCardRegex = Regex("^storage/[A-Fa-f0-9-]+/(.+)$", RegexOption.IGNORE_CASE)
        val match = sdCardRegex.find(p)
        if (match != null) {
            val rel = match.groupValues[1].trim()
            if (rel.isNotEmpty()) return rel
        }

        return if (p.isNotEmpty()) p else "Music"
    }

    private fun displayFolders(addToBackStack: Boolean = true) {
        if (addToBackStack && currentNavDestination !is NavDestination.Folders) {
            navigationStack.addLast(currentNavDestination)
        }
        currentNavDestination = NavDestination.Folders
        currentSection = "folders"
        currentSectionTracks = allScannedTracks
        navigationView.setCheckedItem(R.id.nav_folders)
        layoutFastScrollTrack.visibility = View.GONE
        tvLibraryTitle.text = "Folders"
        recyclerView.layoutManager = LinearLayoutManager(this)

        val folderItems = cachedFolders ?: run {
            val grouped = allScannedTracks.groupBy { normalizeFolderPath(it.folderPath) }
            grouped.map { (normalizedPath, songs) ->
                val folderDisplayName = normalizedPath.substringAfterLast("/").ifEmpty { normalizedPath }
                CategoryItem(
                    folderDisplayName,
                    "${songs.size} tracks • $normalizedPath",
                    android.R.drawable.ic_menu_sort_by_size,
                    songs.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
                )
            }.sortedBy { it.title.lowercase() }.also { cachedFolders = it }
        }

        recyclerView.adapter = CategoryListAdapter(
            items = folderItems,
            onItemClick = { selected ->
                openCategoryTracks(selected.title, selected.originalItems, parentDestination = NavDestination.Folders, addToBackStack = true)
            }
        )

        updateEmptyState(
            isEmpty = folderItems.isEmpty(),
            title = "No Folders Scanned 📁",
            subtitle = "Configure music folders from settings to view folder trees.",
            showAddFolderButton = true
        )
    }

    private fun openCategoryTracks(
        title: String,
        tracks: List<MediaFileItem>,
        parentDestination: NavDestination = currentNavDestination,
        addToBackStack: Boolean = true
    ) {
        if (addToBackStack) {
            navigationStack.addLast(parentDestination)
        }
        currentNavDestination = NavDestination.CategoryTracks(title, tracks, parentDestination)
        currentSection = title
        currentSectionTracks = tracks
        layoutFastScrollTrack.visibility = View.GONE
        tvLibraryTitle.text = title
        val layoutManager = LinearLayoutManager(this)
        recyclerView.layoutManager = layoutManager

        val activeUri = media3Controller.getController()?.currentMediaItem?.mediaId ?: sessionManager.lastTrackUri

        mediaListAdapter = MediaListAdapter(
            items = tracks,
            activePlayingUri = activeUri,
            onItemClick = { _, index ->
                playTrackList(tracks, index)
            },
            onItemLongClick = { track, _ ->
                openTrackActionsSheet(track)
            }
        )
        recyclerView.adapter = mediaListAdapter

        updateEmptyState(
            isEmpty = tracks.isEmpty(),
            title = "This Category is Empty",
            subtitle = "No songs found in '$title'",
            showAddFolderButton = false
        )
    }

    private fun openTrackActionsSheet(track: MediaFileItem) {
        TrackActionsSheet.show(
            activity = this,
            anchorView = recyclerView,
            track = track,
            playlistRepo = playlistRepo,
            deleteRequestLauncher = deleteTrackLauncher,
            onPendingDeleteUri = { pendingDeleteTrackUri = it },
            onFavoriteToggled = {
                if (currentSection == "favorites") {
                    displayFavorites()
                }
            },
            onCoverUpdated = { _, _ ->
                mediaListAdapter?.notifyDataSetChanged()
                media3Controller.getController()?.let { controller ->
                    controller.currentMediaItem?.let { updateMiniPlayerUI(it, controller.isPlaying) }
                }
            },
            onTrackDeleted = { deletedUri ->
                onTrackDeletedFromHome(deletedUri)
            }
        )
    }

    private fun onTrackDeletedFromHome(deletedUri: Uri?) {
        if (deletedUri == null) return
        val uriStr = deletedUri.toString()
        allScannedTracks.removeAll { it.uri.toString() == uriStr }
        currentSectionTracks = currentSectionTracks.filterNot { it.uri.toString() == uriStr }
        trackCacheRepo.saveTracks(allScannedTracks)
        updateDrawerTrackCountBadge()

        media3Controller.getController()?.let { controller ->
            for (i in 0 until controller.mediaItemCount) {
                if (controller.getMediaItemAt(i).mediaId == uriStr) {
                    controller.removeMediaItem(i)
                    break
                }
            }
        }

        when (currentSection) {
            "favorites" -> displayFavorites()
            "all_songs" -> displayAllSongs(addToBackStack = false)
            else -> {
                mediaListAdapter = MediaListAdapter(
                    items = currentSectionTracks,
                    activePlayingUri = media3Controller.getController()?.currentMediaItem?.mediaId ?: sessionManager.lastTrackUri,
                    onItemClick = { _, index -> playTrackList(currentSectionTracks, index) },
                    onItemLongClick = { track, _ -> openTrackActionsSheet(track) }
                )
                recyclerView.adapter = mediaListAdapter
            }
        }
        recyclerView.showGlassMessage("Track deleted")
    }

    private fun playTrackList(tracks: List<MediaFileItem>, index: Int) {
        val audioTracks = tracks.map {
            AudioTrack(it.title, it.artist, it.album, it.uri.toString(), it.durationMs)
        }
        media3Controller.playTrackList(audioTracks, index)
        openFullPlayer()
    }

    private fun openFullPlayer() {
        // Do NOT pass the playlist via Intent extras — this causes TransactionTooLargeException
        // when the library is large. Media3/ExoPlayer already holds the queue in the service.
        val intent = Intent(this, PlayerActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        }
        startActivity(intent)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, R.anim.slide_up, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.slide_up, 0)
        }
    }

    private var imgMiniShuffleIndicator: ImageView? = null
    private var imgMiniRepeatIndicator: ImageView? = null
    private fun initMiniPlayerViews() {
        cardMiniPlayer = miniPlayerCard.findViewById(R.id.miniPlayerCard)
        tvMiniTitle = miniPlayerCard.findViewById(R.id.tvMiniTrackTitle)
        tvMiniArtist = miniPlayerCard.findViewById(R.id.tvMiniTrackArtist)
        btnMiniPrevious = miniPlayerCard.findViewById(R.id.btnMiniPrevious)
        btnMiniPlayPause = miniPlayerCard.findViewById(R.id.fabMiniPlayPause)
        btnMiniNext = miniPlayerCard.findViewById(R.id.btnMiniNext)

        // Bind Mini Indicators
        imgMiniShuffleIndicator = miniPlayerCard.findViewById(R.id.imgMiniShuffleIndicator)
        imgMiniRepeatIndicator = miniPlayerCard.findViewById(R.id.imgMiniRepeatIndicator)
    }

    private fun setupMiniPlayerClickListeners() {
        // 1. Open Full Player on clicking metadata/thumbnail
        miniPlayerCard.findViewById<View>(R.id.layoutMiniInfoClickArea)?.setOnClickListener {
            openFullPlayer()
        }

        // 2. Play / Pause Toggle
        btnMiniPlayPause?.setOnClickListener {
            val controller = media3Controller.getController() ?: return@setOnClickListener
            if (controller.isPlaying) {
                controller.pause()
            } else {
                controller.play()
            }
        }

        // 3. Previous Track (Honors Repeat & Shuffle order)
        btnMiniPrevious?.setOnClickListener {
            val controller = media3Controller.getController() ?: return@setOnClickListener
            if (controller.currentPosition > 3000L) {
                // Standard player behavior: restart song if played > 3 seconds
                controller.seekTo(0L)
            } else {
                // Respects shuffle order and repeat mode
                if (controller.hasPreviousMediaItem()) {
                    controller.seekToPreviousMediaItem()
                } else {
                    controller.seekTo(0L)
                }
            }
        }

        // 4. Next Track (Honors Repeat & Shuffle order)
        btnMiniNext?.setOnClickListener {
            val controller = media3Controller.getController() ?: return@setOnClickListener
            if (controller.hasNextMediaItem()) {
                controller.seekToNextMediaItem()
            } else if (controller.repeatMode == Player.REPEAT_MODE_ALL || controller.shuffleModeEnabled) {
                // Loop back or jump to next shuffled entry
                controller.seekToDefaultPosition(0)
            }
        }

        // 5. Swipe Up on Mini Player → Expand to Full Player (like YouTube)
        val miniGestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            private val SWIPE_THRESHOLD = 60
            private val SWIPE_VELOCITY_THRESHOLD = 60

            override fun onDown(e: MotionEvent): Boolean = true

            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (e1 == null) return false
                val diffY = e2.y - e1.y
                if (diffY < -SWIPE_THRESHOLD && Math.abs(velocityY) > SWIPE_VELOCITY_THRESHOLD) {
                    // Swiped upward → expand to full player
                    openFullPlayer()
                    return true
                }
                return false
            }
        })

        miniPlayerCard.setOnTouchListener { v, event ->
            if (miniGestureDetector.onTouchEvent(event)) {
                true
            } else {
                // Let the children (play/pause, next, previous buttons) handle their own clicks
                false
            }
        }
    }

    private fun setupMiniPlayerListener() {
        val controller = media3Controller.getController() ?: return

        // Initial state sync
        updateMiniShuffleIndicator(controller.shuffleModeEnabled)
        updateMiniRepeatIndicator(controller.repeatMode)

        controller.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                mediaItem?.let {
                    currentPlayingIndex = controller.currentMediaItemIndex
                    updateMiniPlayerUI(it, controller.isPlaying)
                    mediaListAdapter?.updateActivePlayingUri(it.mediaId)

                    if (tvLibraryTitle.text.toString().startsWith("All Songs")) {
                        val idx = allScannedTracks.indexOfFirst { track -> track.uri.toString() == it.mediaId }
                        if (idx != -1) {
                            recyclerView.post {
                                (recyclerView.layoutManager as? LinearLayoutManager)
                                    ?.scrollToPositionWithOffset(idx, 120)
                            }
                        }
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                btnMiniPlayPause?.setImageResource(
                    if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
                )
            }



            // Real-time state listeners across Full & Mini Players
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                updateMiniShuffleIndicator(shuffleModeEnabled)
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                updateMiniRepeatIndicator(repeatMode)
            }
        })

        if (controller.currentMediaItem != null) {
            updateMiniPlayerUI(controller.currentMediaItem!!, controller.isPlaying)
            mediaListAdapter?.updateActivePlayingUri(controller.currentMediaItem!!.mediaId)
        }
    }

    private fun updateMiniShuffleIndicator(isShuffleEnabled: Boolean) {
        imgMiniShuffleIndicator?.visibility = if (isShuffleEnabled) View.VISIBLE else View.GONE
    }

    private fun updateMiniRepeatIndicator(repeatMode: Int) {
        when (repeatMode) {
            Player.REPEAT_MODE_ALL -> {
                imgMiniRepeatIndicator?.visibility = View.VISIBLE
                imgMiniRepeatIndicator?.setImageResource(R.drawable.ic_repeat)
            }
            Player.REPEAT_MODE_ONE -> {
                imgMiniRepeatIndicator?.visibility = View.VISIBLE
                imgMiniRepeatIndicator?.setImageResource(R.drawable.ic_repeat_one)
            }
            else -> {
                imgMiniRepeatIndicator?.visibility = View.GONE
            }
        }
    }
    private fun updateMiniPlayerUI(mediaItem: MediaItem, isPlaying: Boolean) {
        if (!miniPlayerCard.isVisible) {
            miniPlayerCard.visibility = View.VISIBLE
        }

        val metadata = mediaItem.mediaMetadata
        tvMiniTitle?.text = metadata.title ?: "Playing Audio"
        tvMiniArtist?.text = metadata.artist ?: "Unknown Artist"

        btnMiniPlayPause?.setImageResource(
            if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        )

        val trackUri = Uri.parse(mediaItem.mediaId)
        val imgMiniAlbumArt = miniPlayerCard.findViewById<ImageView>(R.id.imgMiniArtwork)
        if (imgMiniAlbumArt != null) {
            ArtworkExtractor.loadArtworkAsync(imgMiniAlbumArt, trackUri)
        }
        // Fixed background: no thumbnail tinting on lists
    }

    private fun showEqualizerDialog() {
        showVibeFluxEqualizerDialog(this)
    }

    private fun showSettingsBottomSheet() {
        val audioPrefs = com.manujayaraj.vibeflux.data.AudioPreferences(this)
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.layout_settings_bottom_sheet, null)
        dialog.setContentView(view)

        // 1. Audio Accordion Elements
        val cardAudioHeader = view.findViewById<androidx.cardview.widget.CardView>(R.id.cardAudioSettingsHeader)
        val layoutAudioBody = view.findViewById<LinearLayout>(R.id.layoutAudioAccordionBody)
        val imgAudioArrow = view.findViewById<ImageView>(R.id.imgAudioAccordionArrow)
        val switchGapless = view.findViewById<androidx.appcompat.widget.SwitchCompat>(R.id.switchGaplessPlayback)
        val switchCrossfade = view.findViewById<androidx.appcompat.widget.SwitchCompat>(R.id.switchCrossfade)
        val layoutCrossfadeSlider = view.findViewById<LinearLayout>(R.id.layoutCrossfadeSlider)
        val sliderCrossfade = view.findViewById<com.google.android.material.slider.Slider>(R.id.sliderCrossfade)
        val tvCrossfadeValue = view.findViewById<TextView>(R.id.tvCrossfadeValue)
        val btnSaveAudio = view.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnSaveAudioSettings)

        // 2. Media Scanner Elements
        val cardScannerHeader = view.findViewById<androidx.cardview.widget.CardView>(R.id.cardMediaScannerHeader)
        val layoutScannerBody = view.findViewById<LinearLayout>(R.id.layoutScannerAccordionBody)
        val imgScannerArrow = view.findViewById<ImageView>(R.id.imgAccordionArrow)
        val btnAddNewFolder = view.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnAddNewFolder)
        val layoutFoldersList = view.findViewById<LinearLayout>(R.id.layoutConfiguredFoldersList)
        val switchScanLaunch = view.findViewById<androidx.appcompat.widget.SwitchCompat>(R.id.switchScanOnLaunch)
        val switchSkipNoMedia = view.findViewById<androidx.appcompat.widget.SwitchCompat>(R.id.switchSkipNoMedia)
        val spinnerDuration = view.findViewById<Spinner>(R.id.spinnerDurationFilter)
        val btnRescanNow = view.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnRescanNow)

        // Audio Accordion Toggle
        cardAudioHeader.setOnClickListener {
            val isExpanding = !layoutAudioBody.isVisible
            layoutAudioBody.visibility = if (isExpanding) View.VISIBLE else View.GONE
            imgAudioArrow.animate().rotation(if (isExpanding) 180f else 0f).setDuration(250).start()
        }

        // Scanner Accordion Toggle
        cardScannerHeader.setOnClickListener {
            val isExpanding = !layoutScannerBody.isVisible
            layoutScannerBody.visibility = if (isExpanding) View.VISIBLE else View.GONE
            imgScannerArrow.animate().rotation(if (isExpanding) 180f else 0f).setDuration(250).start()
        }

        // Populate Audio Initial Values
        switchGapless.isChecked = audioPrefs.isGaplessEnabled
        val fadeAllowed = !audioPrefs.isGaplessEnabled
        switchCrossfade.isEnabled = fadeAllowed
        switchCrossfade.isChecked = fadeAllowed && audioPrefs.isCrossfadeEnabled
        layoutCrossfadeSlider.visibility = if (switchCrossfade.isChecked) View.VISIBLE else View.GONE

        val initialDuration = audioPrefs.crossfadeDurationMs.coerceIn(100, 10000)
        sliderCrossfade.value = initialDuration.toFloat()
        tvCrossfadeValue.text = String.format(java.util.Locale.US, "%.1fs (%d ms)", initialDuration / 1000f, initialDuration)

        switchGapless.setOnCheckedChangeListener { _, isGaplessOn ->
            if (isGaplessOn) {
                switchCrossfade.isChecked = false
                switchCrossfade.isEnabled = false
                layoutCrossfadeSlider.visibility = View.GONE
            } else {
                switchCrossfade.isEnabled = true
            }
        }

        switchCrossfade.setOnCheckedChangeListener { _, isChecked ->
            layoutCrossfadeSlider.visibility = if (isChecked && switchCrossfade.isEnabled) View.VISIBLE else View.GONE
        }

        sliderCrossfade.addOnChangeListener { _, value, _ ->
            val ms = value.toInt()
            tvCrossfadeValue.text = String.format(java.util.Locale.US, "%.1fs (%d ms)", ms / 1000f, ms)
        }

        btnSaveAudio.setOnClickListener {
            audioPrefs.isGaplessEnabled = switchGapless.isChecked
            audioPrefs.isCrossfadeEnabled = switchCrossfade.isChecked
            audioPrefs.crossfadeDurationMs = sliderCrossfade.value.toInt()
            recyclerView.showGlassMessage("Audio preferences saved")
            dialog.dismiss()
        }

        // Populate Scanner Initial Values & Folders List
        populateConfiguredFoldersList(layoutFoldersList)
        switchScanLaunch.isChecked = scanPreferences.isScanOnLaunchEnabled
        switchSkipNoMedia.isChecked = scanPreferences.isSkipNoMediaEnabled

        switchScanLaunch.setOnCheckedChangeListener { _, isChecked -> scanPreferences.isScanOnLaunchEnabled = isChecked }
        switchSkipNoMedia.setOnCheckedChangeListener { _, isChecked -> scanPreferences.isSkipNoMediaEnabled = isChecked }

        val durations = arrayOf("0 seconds (All files)", "10 seconds", "20 seconds", "30 seconds", "60 seconds")
        val durationValues = arrayOf(0, 10, 20, 30, 60)
        spinnerDuration.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, durations)
        val currentIdx = durationValues.indexOf(scanPreferences.minDurationSec).coerceAtLeast(0)
        spinnerDuration.setSelection(currentIdx)

        btnAddNewFolder.setOnClickListener {
            dialog.dismiss()
            checkPermissionsAndOpenFolder()
        }

        btnRescanNow.setOnClickListener {
            scanPreferences.minDurationSec = durationValues[spinnerDuration.selectedItemPosition]
            dialog.dismiss()
            startProgressiveScan(isFirstTime = true)
        }

        dialog.show()
        dialog.applyGlassSheetSizing()
    }

    private fun populateConfiguredFoldersList(container: LinearLayout) {
        container.removeAllViews()
        val folderUris = scanPreferences.scannedFolderUris
        if (folderUris.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = "No folders configured yet. Tap Add Music Folder below."
                setTextColor(android.graphics.Color.parseColor("#80FFFFFF"))
                textSize = 13f
                setPadding(0, 8, 0, 8)
            }
            container.addView(emptyTv)
            return
        }

        for (uriString in folderUris) {
            val itemView = layoutInflater.inflate(R.layout.item_configured_folder, container, false)
            val tvName = itemView.findViewById<TextView>(R.id.tvFolderName)
            val tvPath = itemView.findViewById<TextView>(R.id.tvFolderPath)
            val btnRemove = itemView.findViewById<ImageButton>(R.id.btnRemoveFolder)

            val resolvedPath = safTreeUriToDisplayPath(uriString)
            val folderName = resolvedPath.substringAfterLast("/").ifEmpty { resolvedPath }

            tvName.text = folderName
            tvPath.text = resolvedPath

            btnRemove.setOnClickListener {
                scanPreferences.removeFolderUri(uriString)
                populateConfiguredFoldersList(container)
                recyclerView.showGlassMessage("Folder removed: $folderName")
            }

            container.addView(itemView)
        }
    }

    private fun safTreeUriToDisplayPath(uriString: String): String {
        return try {
            val uri = Uri.parse(uriString)
            val docId = if (uri.pathSegments.size >= 2 && uri.pathSegments[0] == "tree") uri.pathSegments[1] else return uriString
            val split = docId.split(":", limit = 2)
            if (split.size != 2) return uriString
            val volumeId = split[0]
            val relativePath = split[1]
            val basePath = if (volumeId.equals("primary", ignoreCase = true)) "/storage/emulated/0" else "/storage/$volumeId"
            if (relativePath.isNotEmpty()) "$basePath/$relativePath" else basePath
        } catch (_: Exception) {
            uriString
        }
    }

    private fun checkPermissionsAndOpenFolder() {
        val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        requestPermissionLauncher.launch(permissions)
    }

    private fun saveCurrentSession() {
        val controller = media3Controller.getController() ?: return
        val currentItem = controller.currentMediaItem ?: return

        sessionManager.savePlaybackState(
            uri = currentItem.mediaId,
            index = controller.currentMediaItemIndex,
            positionMs = controller.currentPosition,
            title = currentItem.mediaMetadata.title?.toString(),
            artist = currentItem.mediaMetadata.artist?.toString()
        )
    }

    override fun onPause() {
        super.onPause()
        saveCurrentSession()
    }

    private fun handleBackNavigation() {
        val now = android.os.SystemClock.elapsedRealtime()
        // Debounce back presses within 300ms to eliminate queued/stuck rapid taps
        if (now - lastBackPressTimestamp < 300L) {
            return
        }
        lastBackPressTimestamp = now

        // 1. Close drawer if open
        if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
            drawerLayout.closeDrawer(GravityCompat.START)
            return
        }

        // 2. Close search bar if visible
        if (layoutSearchBar.isVisible) {
            animateSearchBarToggle(false)
            return
        }

        // 3. Navigate backwards through in-activity back stack
        while (navigationStack.isNotEmpty()) {
            val prev = navigationStack.removeLast()
            if (prev != currentNavDestination) {
                navigateToDestination(prev)
                return
            }
        }

        // 4. If stack is empty but we're in a sub-section, go back to All Songs
        if (currentNavDestination !is NavDestination.AllSongs) {
            displayAllSongs(addToBackStack = false)
            return
        }

        // 5. Already at Root (All Songs): double back press to exit
        if (now - lastExitPromptTimestamp < 2000L) {
            finish()
        } else {
            lastExitPromptTimestamp = now
            recyclerView.showGlassMessage("Press back again to exit")
        }
    }

    private fun navigateToDestination(destination: NavDestination) {
        when (destination) {
            is NavDestination.AllSongs -> displayAllSongs(addToBackStack = false)
            is NavDestination.Albums -> displayAlbums(addToBackStack = false)
            is NavDestination.Artists -> displayArtists(addToBackStack = false)
            is NavDestination.Genres -> displayGenres(addToBackStack = false)
            is NavDestination.Playlists -> displayPlaylists(addToBackStack = false)
            is NavDestination.Folders -> displayFolders(addToBackStack = false)
            is NavDestination.CategoryTracks -> openCategoryTracks(
                title = destination.title,
                tracks = destination.tracks,
                parentDestination = destination.parentDestination,
                addToBackStack = false
            )
            is NavDestination.PlaylistTracks -> {
                val refreshed = playlistRepo.getAllPlaylists().find { it.id == destination.playlist.id }
                if (refreshed != null) {
                    openPlaylistTracks(refreshed, addToBackStack = false)
                } else {
                    displayPlaylists(addToBackStack = false)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        media3Controller.getController()?.let { controller ->
            updateMiniShuffleIndicator(controller.shuffleModeEnabled)
            updateMiniRepeatIndicator(controller.repeatMode)
            controller.currentMediaItem?.let { updateMiniPlayerUI(it, controller.isPlaying) }
        }
        mediaListAdapter?.notifyDataSetChanged()
    }

    override fun onDestroy() {
        vibeHandler.removeCallbacks(vibeRunnable)
        saveCurrentSession()
        super.onDestroy()
        media3Controller.release()
    }
}