package com.manujayaraj.vibeflux.ui

import android.app.Dialog
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.manujayaraj.vibeflux.R
import com.manujayaraj.vibeflux.data.Playlist
import com.manujayaraj.vibeflux.data.PlaylistRepository
import com.manujayaraj.vibeflux.models.MediaFileItem

fun Dialog.applyGlassSizing(widthPercent: Float = 0.86f, maxWidthDp: Int = 360) {
    window?.apply {
        setBackgroundDrawableResource(android.R.color.transparent)
        val dm = context.resources.displayMetrics
        val maxPx = (maxWidthDp * dm.density).toInt()
        val targetWidth = minOf((dm.widthPixels * widthPercent).toInt(), maxPx)
        setLayout(targetWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
        addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        setDimAmount(0.65f)
    }
}

fun BottomSheetDialog.applyGlassSheetSizing(maxWidthDp: Int = 480) {
    window?.apply {
        addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        setDimAmount(0.65f)
    }
    findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.let { sheet ->
        sheet.setBackgroundResource(R.drawable.bg_glass_sheet)
        val dm = context.resources.displayMetrics
        behavior.maxWidth = (maxWidthDp * dm.density).toInt()
    }
}

object TrackActionHelper {

    fun showTrackOptionsMenu(
        context: Context,
        track: MediaFileItem,
        playlistRepo: PlaylistRepository,
        currentPlaylistId: String? = null,
        onPlaylistUpdated: (() -> Unit)? = null
    ) {
        val bottomSheet = BottomSheetDialog(context)
        val sheetView = LayoutInflater.from(context).inflate(R.layout.bottom_sheet_add_to_playlist, null)
        bottomSheet.setContentView(sheetView)

        val cardNewPlaylist = sheetView.findViewById<View>(R.id.cardNewPlaylistAction)
        val rvPlaylists = sheetView.findViewById<RecyclerView>(R.id.rvSelectPlaylists)
        rvPlaylists?.layoutManager = LinearLayoutManager(context)

        fun reloadPlaylists() {
            val playlists = playlistRepo.getAllPlaylists()
            rvPlaylists?.adapter = PlaylistSelectionAdapter(playlists, track) { selectedPlaylist ->
                if (currentPlaylistId != null && currentPlaylistId != selectedPlaylist.id) {
                    playlistRepo.moveTrackToPlaylist(currentPlaylistId, selectedPlaylist.id, track)
                    Toast.makeText(context, "Moved to ${selectedPlaylist.name}", Toast.LENGTH_SHORT).show()
                } else {
                    val added = playlistRepo.addTrackToPlaylist(selectedPlaylist.id, track)
                    if (added) {
                        Toast.makeText(context, "Added to ${selectedPlaylist.name}", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Already in ${selectedPlaylist.name}", Toast.LENGTH_SHORT).show()
                    }
                }
                onPlaylistUpdated?.invoke()
                bottomSheet.dismiss()
            }
        }

        cardNewPlaylist?.setOnClickListener {
            showCreatePlaylistDialog(context, playlistRepo) { newPlaylist ->
                if (currentPlaylistId != null) {
                    playlistRepo.moveTrackToPlaylist(currentPlaylistId, newPlaylist.id, track)
                } else {
                    playlistRepo.addTrackToPlaylist(newPlaylist.id, track)
                }
                Toast.makeText(context, "Added to ${newPlaylist.name}", Toast.LENGTH_SHORT).show()
                onPlaylistUpdated?.invoke()
                bottomSheet.dismiss()
            }
        }

        reloadPlaylists()
        bottomSheet.show()
        bottomSheet.applyGlassSheetSizing()
    }

    /**
     * Shows Modern Glass Action Sheet for Renaming and Deleting Playlists
     */
    fun showPlaylistManageMenu(
        context: Context,
        playlist: Playlist,
        playlistRepo: PlaylistRepository,
        onChanged: () -> Unit
    ) {
        val bottomSheet = BottomSheetDialog(context)
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_playlist_actions, null)
        bottomSheet.setContentView(view)

        view.findViewById<TextView>(R.id.tvActionSheetTitle)?.text = playlist.name

        view.findViewById<View>(R.id.cardOptionRename)?.setOnClickListener {
            bottomSheet.dismiss()
            showRenamePlaylistDialog(context, playlist, playlistRepo, onChanged)
        }

        view.findViewById<View>(R.id.cardOptionDelete)?.setOnClickListener {
            bottomSheet.dismiss()
            showConfirmDeleteDialog(context, "Delete Playlist?", "Are you sure you want to delete \"${playlist.name}\"?") {
                playlistRepo.deletePlaylist(playlist.id)
                Toast.makeText(context, "Playlist deleted", Toast.LENGTH_SHORT).show()
                onChanged()
            }
        }

        bottomSheet.show()
        bottomSheet.applyGlassSheetSizing()
    }

    fun showConfirmDeleteDialog(
        context: Context,
        title: String,
        message: String,
        onConfirmed: () -> Unit
    ) {
        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_confirm_delete, null)
        val dialog = AlertDialog.Builder(context)
            .setView(dialogView)
            .create()

        dialogView.findViewById<TextView>(R.id.tvConfirmTitle)?.text = title
        dialogView.findViewById<TextView>(R.id.tvConfirmMessage)?.text = message

        dialogView.findViewById<MaterialButton>(R.id.btnCancelConfirm)?.setOnClickListener {
            dialog.dismiss()
        }

        dialogView.findViewById<MaterialButton>(R.id.btnPositiveConfirm)?.setOnClickListener {
            onConfirmed()
            dialog.dismiss()
        }

        dialog.show()
        dialog.applyGlassSizing()
    }

    fun showCreatePlaylistDialog(
        context: Context,
        playlistRepo: PlaylistRepository,
        onCreated: (Playlist) -> Unit
    ) {
        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_create_playlist, null)
        val dialog = AlertDialog.Builder(context)
            .setView(dialogView)
            .create()

        val etPlaylistName = dialogView.findViewById<TextInputEditText>(R.id.etPlaylistName)
        val btnCancel = dialogView.findViewById<MaterialButton>(R.id.btnCancelDialog)
        val btnCreate = dialogView.findViewById<MaterialButton>(R.id.btnCreateDialog)

        btnCancel?.setOnClickListener { dialog.dismiss() }

        btnCreate?.setOnClickListener {
            val name = etPlaylistName?.text.toString().trim()
            if (name.isNotEmpty()) {
                val newPlaylist = playlistRepo.createPlaylist(name)
                onCreated(newPlaylist)
                dialog.dismiss()
            } else {
                etPlaylistName?.error = "Name cannot be empty"
            }
        }

        dialog.show()
        dialog.applyGlassSizing()
    }

    fun showRenamePlaylistDialog(
        context: Context,
        playlist: Playlist,
        playlistRepo: PlaylistRepository,
        onRenamed: () -> Unit
    ) {
        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_rename_playlist, null)
        val dialog = AlertDialog.Builder(context)
            .setView(dialogView)
            .create()

        val etPlaylistName = dialogView.findViewById<TextInputEditText>(R.id.etRenamePlaylistName)
        val btnCancel = dialogView.findViewById<MaterialButton>(R.id.btnCancelRename)
        val btnSave = dialogView.findViewById<MaterialButton>(R.id.btnSaveRename)

        etPlaylistName?.setText(playlist.name)
        etPlaylistName?.setSelection(playlist.name.length)

        btnCancel?.setOnClickListener { dialog.dismiss() }

        btnSave?.setOnClickListener {
            val newName = etPlaylistName?.text.toString().trim()
            if (newName.isNotEmpty()) {
                playlistRepo.renamePlaylist(playlist.id, newName)
                Toast.makeText(context, "Playlist renamed", Toast.LENGTH_SHORT).show()
                onRenamed()
                dialog.dismiss()
            } else {
                etPlaylistName?.error = "Name cannot be empty"
            }
        }

        dialog.show()
        dialog.applyGlassSizing()
    }

    class PlaylistSelectionAdapter(
        private val playlists: List<Playlist>,
        private val currentTrack: MediaFileItem,
        private val onSelect: (Playlist) -> Unit
    ) : RecyclerView.Adapter<PlaylistSelectionAdapter.ViewHolder>() {

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val tvName: TextView = view.findViewById(R.id.tvPlaylistRowName)
            val tvCount: TextView = view.findViewById(R.id.tvPlaylistTrackCount)
            val tvBadge: TextView = view.findViewById(R.id.tvAlreadyAddedBadge)
            val imgCheck: ImageView = view.findViewById(R.id.imgCheckStatus)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_select_playlist, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = playlists[position]
            val trackUriStr = currentTrack.uri.toString()
            val isAlreadyIn = item.tracks.any { it.uri.toString() == trackUriStr }

            holder.tvName.text = item.name
            holder.tvCount.text = "${item.tracks.size} tracks"

            if (isAlreadyIn) {
                holder.tvBadge.visibility = View.VISIBLE
                holder.imgCheck.visibility = View.VISIBLE
            } else {
                holder.tvBadge.visibility = View.GONE
                holder.imgCheck.visibility = View.GONE
            }

            holder.itemView.setOnClickListener { onSelect(item) }
        }

        override fun getItemCount(): Int = playlists.size
    }
}