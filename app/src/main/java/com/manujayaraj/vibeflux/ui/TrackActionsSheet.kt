package com.manujayaraj.vibeflux.ui

import android.app.RecoverableSecurityException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.manujayaraj.vibeflux.R
import com.manujayaraj.vibeflux.data.FavoritesRepository
import com.manujayaraj.vibeflux.data.PlaylistRepository
import com.manujayaraj.vibeflux.models.MediaFileItem
import com.manujayaraj.vibeflux.utils.ArtworkExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

object TrackActionsSheet {

    private val coverHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    fun show(
        activity: AppCompatActivity,
        anchorView: View,
        track: MediaFileItem,
        playlistRepo: PlaylistRepository,
        deleteRequestLauncher: ActivityResultLauncher<IntentSenderRequest>,
        onPendingDeleteUri: (Uri) -> Unit,
        onFavoriteToggled: ((Boolean) -> Unit)? = null,
        onCoverUpdated: ((Uri, Bitmap) -> Unit)? = null,
        onTrackDeleted: ((Uri) -> Unit)? = null
    ) {
        FavoritesRepository.init(activity)
        val uriString = track.uri.toString()

        val bottomSheet = BottomSheetDialog(activity)
        val sheetView = LayoutInflater.from(activity).inflate(R.layout.bottom_sheet_player_overflow, null)
        bottomSheet.setContentView(sheetView)

        sheetView.findViewById<TextView>(R.id.tvOverflowTrackTitle)?.text = track.title
        sheetView.findViewById<TextView>(R.id.tvOverflowTrackArtist)?.text = track.artist

        // 0. Add / Remove Favorite
        val imgFav = sheetView.findViewById<ImageView>(R.id.imgOverflowFavorite)
        val tvFav = sheetView.findViewById<TextView>(R.id.tvOverflowFavorite)
        val isFavNow = FavoritesRepository.isFavorite(activity, uriString)
        if (isFavNow) {
            imgFav?.setImageResource(R.drawable.ic_favorite)
            imgFav?.setColorFilter(ContextCompat.getColor(activity, R.color.accent_gold))
            tvFav?.text = "Remove from Favorites"
        } else {
            imgFav?.setImageResource(R.drawable.ic_favorite_border)
            imgFav?.setColorFilter(ContextCompat.getColor(activity, R.color.text_primary))
            tvFav?.text = "Add to Favorites"
        }

        sheetView.findViewById<View>(R.id.rowOverflowFavorite)?.setOnClickListener {
            val nowFavorite = FavoritesRepository.toggleFavorite(activity, uriString)
            bottomSheet.dismiss()
            onFavoriteToggled?.invoke(nowFavorite)
            val msg = if (nowFavorite) "Added to Favorites" else "Removed from Favorites"
            Snackbar.make(anchorView, msg, Snackbar.LENGTH_SHORT).show()
        }

        // 1. Add to Playlist
        sheetView.findViewById<View>(R.id.rowOverflowAddToPlaylist)?.setOnClickListener {
            bottomSheet.dismiss()
            TrackActionHelper.showTrackOptionsMenu(activity, track, playlistRepo)
        }

        // 2. Cover Art (Search Online)
        sheetView.findViewById<View>(R.id.rowOverflowCoverArt)?.setOnClickListener {
            bottomSheet.dismiss()
            showCoverArtSearchDialog(activity, anchorView, track.uri, track.artist, track.title, onCoverUpdated)
        }

        // 3. Share
        sheetView.findViewById<View>(R.id.rowOverflowShare)?.setOnClickListener {
            bottomSheet.dismiss()
            try {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "audio/*"
                    putExtra(Intent.EXTRA_STREAM, track.uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                activity.startActivity(Intent.createChooser(shareIntent, "Share Track"))
            } catch (_: Exception) {
                Snackbar.make(anchorView, "Unable to share this track", Snackbar.LENGTH_SHORT).show()
            }
        }

        // 4. Set as Ringtone
        sheetView.findViewById<View>(R.id.rowOverflowRingtone)?.setOnClickListener {
            bottomSheet.dismiss()
            handleSetAsRingtone(activity, anchorView, track.uri, track.title)
        }

        // 5. Delete Track
        sheetView.findViewById<View>(R.id.rowOverflowDelete)?.setOnClickListener {
            bottomSheet.dismiss()
            showObsidianConfirmDialog(
                activity = activity,
                iconRes = R.drawable.ic_delete_modern,
                iconTint = ContextCompat.getColor(activity, R.color.accent_red),
                title = "Delete Track?",
                message = "Permanently delete \"${track.title}\" from your device?",
                positiveText = "Delete",
                positiveBgColor = 0x33FF5252,
                positiveTextColor = 0xFFFF6B6B.toInt()
            ) {
                deleteTrackFromDevice(
                    activity = activity,
                    anchorView = anchorView,
                    trackUri = track.uri,
                    deleteRequestLauncher = deleteRequestLauncher,
                    onPendingDeleteUri = onPendingDeleteUri,
                    onTrackDeleted = onTrackDeleted
                )
            }
        }

        bottomSheet.show()
        bottomSheet.applyGlassSheetSizing()
    }

    private fun handleSetAsRingtone(
        activity: AppCompatActivity,
        anchorView: View,
        trackUri: Uri,
        trackTitle: String
    ) {
        if (!Settings.System.canWrite(activity)) {
            showObsidianConfirmDialog(
                activity = activity,
                iconRes = R.drawable.ic_audio_settings,
                iconTint = ContextCompat.getColor(activity, R.color.accent_gold),
                title = "Allow Modify Settings",
                message = "VibeFlux needs permission to modify system settings to set \"$trackTitle\" as your default ringtone.",
                positiveText = "Open Settings",
                positiveBgColor = ContextCompat.getColor(activity, R.color.accent_gold),
                positiveTextColor = ContextCompat.getColor(activity, R.color.bg_obsidian)
            ) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    Uri.parse("package:${activity.packageName}")
                )
                activity.startActivity(intent)
            }
            return
        }

        try {
            RingtoneManager.setActualDefaultRingtoneUri(activity, RingtoneManager.TYPE_RINGTONE, trackUri)
            Snackbar.make(anchorView, "Ringtone set to $trackTitle", Snackbar.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Snackbar.make(anchorView, "Failed to set ringtone: ${e.localizedMessage ?: "error"}", Snackbar.LENGTH_SHORT).show()
        }
    }

    private fun deleteTrackFromDevice(
        activity: AppCompatActivity,
        anchorView: View,
        trackUri: Uri,
        deleteRequestLauncher: ActivityResultLauncher<IntentSenderRequest>,
        onPendingDeleteUri: (Uri) -> Unit,
        onTrackDeleted: ((Uri) -> Unit)?
    ) {
        try {
            val deleted = activity.contentResolver.delete(trackUri, null, null)
            if (deleted > 0) {
                onTrackDeleted?.invoke(trackUri)
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val intentSender = MediaStore.createDeleteRequest(activity.contentResolver, listOf(trackUri)).intentSender
                onPendingDeleteUri(trackUri)
                deleteRequestLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
            } else {
                Snackbar.make(anchorView, "Could not delete track", Snackbar.LENGTH_SHORT).show()
            }
        } catch (e: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val intentSender = MediaStore.createDeleteRequest(activity.contentResolver, listOf(trackUri)).intentSender
                onPendingDeleteUri(trackUri)
                deleteRequestLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                onPendingDeleteUri(trackUri)
                deleteRequestLauncher.launch(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
            } else {
                Snackbar.make(anchorView, "Permission denied to delete track", Snackbar.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Snackbar.make(anchorView, "Delete failed: ${e.localizedMessage ?: "error"}", Snackbar.LENGTH_SHORT).show()
        }
    }

    private fun showObsidianConfirmDialog(
        activity: AppCompatActivity,
        iconRes: Int,
        iconTint: Int,
        title: String,
        message: String,
        positiveText: String,
        positiveBgColor: Int,
        positiveTextColor: Int,
        onConfirm: () -> Unit
    ) {
        val dialogView = LayoutInflater.from(activity).inflate(R.layout.dialog_obsidian_confirm, null)
        val dialog = MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_VibeFlux_GlassDialog)
            .setView(dialogView)
            .create()

        dialogView.findViewById<ImageView>(R.id.imgObsidianConfirmIcon)?.apply {
            setImageResource(iconRes)
            setColorFilter(iconTint)
        }
        dialogView.findViewById<TextView>(R.id.tvObsidianConfirmTitle)?.text = title
        dialogView.findViewById<TextView>(R.id.tvObsidianConfirmMessage)?.text = message

        dialogView.findViewById<MaterialButton>(R.id.btnObsidianConfirmCancel)?.setOnClickListener {
            dialog.dismiss()
        }
        dialogView.findViewById<MaterialButton>(R.id.btnObsidianConfirmOk)?.apply {
            text = positiveText
            setBackgroundColor(positiveBgColor)
            setTextColor(positiveTextColor)
            setOnClickListener {
                dialog.dismiss()
                onConfirm()
            }
        }
        dialog.show()
        dialog.applyGlassSizing()
    }

    private fun showCoverArtSearchDialog(
        activity: AppCompatActivity,
        anchorView: View,
        trackUri: Uri,
        artist: String,
        title: String,
        onCoverUpdated: ((Uri, Bitmap) -> Unit)?
    ) {
        val dialogView = LayoutInflater.from(activity).inflate(R.layout.dialog_cover_art_search, null)
        val dialog = MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_VibeFlux_GlassDialog)
            .setView(dialogView)
            .create()

        val etQuery = dialogView.findViewById<EditText>(R.id.etCoverSearchQuery)
        val btnSearch = dialogView.findViewById<ImageButton>(R.id.btnSubmitCoverSearch)
        val btnClose = dialogView.findViewById<ImageButton>(R.id.btnCloseCoverSearch)
        val rvResults = dialogView.findViewById<RecyclerView>(R.id.rvCoverArtResults)
        val pbLoading = dialogView.findViewById<ProgressBar>(R.id.pbCoverSearchLoading)
        val tvStatus = dialogView.findViewById<TextView>(R.id.tvCoverSearchStatus)

        val initialQuery = "$artist $title".trim()
        etQuery.setText(initialQuery)
        etQuery.setSelection(initialQuery.length)

        val coverThumbCache = LruCache<String, Bitmap>(16)
        lateinit var coverAdapter: CoverArtGridAdapter
        coverAdapter = CoverArtGridAdapter(activity, emptyList(), coverThumbCache) { selectedUrl ->
            pbLoading.visibility = View.VISIBLE
            rvResults.alpha = 0.4f
            activity.lifecycleScope.launch {
                val savedBitmap = withContext(Dispatchers.IO) {
                    try {
                        val req = Request.Builder().url(selectedUrl).build()
                        coverHttpClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) return@withContext null
                            val bytes = resp.body?.bytes() ?: return@withContext null
                            ArtworkExtractor.saveCustomCover(activity, trackUri, bytes)
                        }
                    } catch (_: Exception) {
                        null
                    }
                }
                pbLoading.visibility = View.GONE
                rvResults.alpha = 1f
                if (savedBitmap != null) {
                    onCoverUpdated?.invoke(trackUri, savedBitmap)
                    dialog.dismiss()
                    Snackbar.make(anchorView, "Cover art updated", Snackbar.LENGTH_SHORT).show()
                } else {
                    Snackbar.make(anchorView, "Failed to download cover art", Snackbar.LENGTH_SHORT).show()
                }
            }
        }

        rvResults.layoutManager = GridLayoutManager(activity, 3)
        rvResults.adapter = coverAdapter

        fun performSearch(query: String) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return
            pbLoading.visibility = View.VISIBLE
            tvStatus.visibility = View.GONE
            rvResults.visibility = View.GONE

            activity.lifecycleScope.launch {
                val urls = withContext(Dispatchers.IO) {
                    try {
                        val encoded = URLEncoder.encode(trimmed, "UTF-8")
                        val apiUrl = "https://itunes.apple.com/search?term=$encoded&entity=song&limit=12"
                        val request = Request.Builder().url(apiUrl).build()
                        coverHttpClient.newCall(request).execute().use { response ->
                            if (!response.isSuccessful) return@withContext emptyList()
                            val body = response.body?.string() ?: return@withContext emptyList()
                            val json = JSONObject(body)
                            val results = json.optJSONArray("results") ?: return@withContext emptyList()
                            val list = mutableListOf<String>()
                            for (i in 0 until results.length()) {
                                val art100 = results.getJSONObject(i).optString("artworkUrl100", "")
                                if (art100.isNotBlank()) {
                                    val art600 = art100
                                        .replace("100x100bb", "600x600bb")
                                        .replace("100x100", "600x600")
                                    if (!list.contains(art600)) list.add(art600)
                                }
                            }
                            list
                        }
                    } catch (_: Exception) {
                        emptyList()
                    }
                }

                pbLoading.visibility = View.GONE
                if (urls.isEmpty()) {
                    tvStatus.text = "No cover art results found. Try different keywords."
                    tvStatus.visibility = View.VISIBLE
                    rvResults.visibility = View.GONE
                } else {
                    coverAdapter.updateUrls(urls)
                    rvResults.visibility = View.VISIBLE
                    tvStatus.visibility = View.GONE
                }
            }
        }

        btnClose.setOnClickListener { dialog.dismiss() }
        btnSearch.setOnClickListener { performSearch(etQuery.text.toString()) }
        etQuery.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                performSearch(etQuery.text.toString())
                true
            } else false
        }

        dialog.show()
        if (initialQuery.isNotEmpty()) {
            performSearch(initialQuery)
        }
    }

    private class CoverArtGridAdapter(
        private val activity: AppCompatActivity,
        private var urls: List<String>,
        private val thumbCache: LruCache<String, Bitmap>,
        private val onSelect: (String) -> Unit
    ) : RecyclerView.Adapter<CoverArtGridAdapter.CoverViewHolder>() {

        fun updateUrls(newUrls: List<String>) {
            urls = newUrls
            notifyDataSetChanged()
        }

        class CoverViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val img: ImageView = view.findViewById(R.id.imgCoverArtResult)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CoverViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_cover_art_result, parent, false)
            return CoverViewHolder(view)
        }

        override fun onBindViewHolder(holder: CoverViewHolder, position: Int) {
            val url = urls[position]
            holder.img.tag = url
            val cached = thumbCache.get(url)
            if (cached != null) {
                holder.img.setImageBitmap(cached)
            } else {
                holder.img.setImageResource(R.drawable.ic_default_album_art)
                activity.lifecycleScope.launch {
                    val bmp = withContext(Dispatchers.IO) {
                        try {
                            val req = Request.Builder().url(url).build()
                            coverHttpClient.newCall(req).execute().use { resp ->
                                if (!resp.isSuccessful) return@withContext null
                                val bytes = resp.body?.bytes() ?: return@withContext null
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            }
                        } catch (_: Exception) {
                            null
                        }
                    }
                    if (bmp != null) {
                        thumbCache.put(url, bmp)
                        if (holder.img.tag == url) {
                            holder.img.setImageBitmap(bmp)
                        }
                    }
                }
            }
            holder.itemView.setOnClickListener { onSelect(url) }
        }

        override fun getItemCount(): Int = urls.size
    }
}
