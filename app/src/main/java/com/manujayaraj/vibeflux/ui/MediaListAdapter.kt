package com.manujayaraj.vibeflux.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.manujayaraj.vibeflux.R
import com.manujayaraj.vibeflux.models.MediaFileItem
import com.manujayaraj.vibeflux.utils.ArtworkExtractor

class MediaListAdapter(
    private val items: List<MediaFileItem>,
    private var activePlayingUri: String?,
    private val onItemClick: (MediaFileItem, Int) -> Unit,
    private val onItemLongClick: ((MediaFileItem, Int) -> Unit)? = null
) : RecyclerView.Adapter<MediaListAdapter.MediaViewHolder>() {

    class MediaViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val tvTrackTitle: TextView = itemView.findViewById(R.id.tvTrackTitle)
        val tvTrackArtist: TextView = itemView.findViewById(R.id.tvTrackArtist)
        val imgAlbumArt: ImageView = itemView.findViewById(R.id.imgTrackArt)
        val viewPlayingIndicator: View? = itemView.findViewById(R.id.viewPlayingIndicator)
        val btnTrackMore: View? = itemView.findViewById(R.id.btnTrackMore)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MediaViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_media_track, parent, false)
        return MediaViewHolder(view)
    }

    override fun onBindViewHolder(holder: MediaViewHolder, position: Int) {
        val item = items[position]
        val isCurrentlyPlaying = item.uri.toString() == activePlayingUri

        holder.tvTrackTitle.text = item.title
        holder.tvTrackArtist.text = "${item.artist} • ${item.album}"

        // Highlight playing track with glowing cyan accent
        if (isCurrentlyPlaying) {
            holder.tvTrackTitle.setTextColor(ContextCompat.getColor(holder.itemView.context, R.color.accent_cyan))
            holder.viewPlayingIndicator?.visibility = View.VISIBLE
        } else {
            holder.tvTrackTitle.setTextColor(ContextCompat.getColor(holder.itemView.context, R.color.text_primary))
            holder.viewPlayingIndicator?.visibility = View.GONE
        }

        // Asynchronously load cached artwork thumbnail without blocking UI thread
        ArtworkExtractor.loadArtworkAsync(holder.imgAlbumArt, item.uri)

        // Single tap to play
        holder.itemView.setOnClickListener {
            onItemClick(item, holder.bindingAdapterPosition)
        }

        // Long press to show Context Action Menu
        holder.itemView.setOnLongClickListener {
            onItemLongClick?.invoke(item, holder.bindingAdapterPosition)
            true
        }
    }

    override fun getItemCount(): Int = items.size

    fun updateActivePlayingUri(newUri: String?) {
        if (activePlayingUri == newUri) return
        val oldUri = activePlayingUri
        activePlayingUri = newUri

        val oldIndex = items.indexOfFirst { it.uri.toString() == oldUri }
        val newIndex = items.indexOfFirst { it.uri.toString() == newUri }

        if (oldIndex != -1) notifyItemChanged(oldIndex)
        if (newIndex != -1) notifyItemChanged(newIndex)
    }
}