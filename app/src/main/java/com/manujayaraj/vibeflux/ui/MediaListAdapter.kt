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
import java.util.Locale
import java.util.concurrent.TimeUnit

class MediaListAdapter(
    private val items: List<MediaFileItem>,
    private var activePlayingUri: String?,
    private val onItemClick: (MediaFileItem, Int) -> Unit,
    private val onItemLongClick: ((MediaFileItem, Int) -> Unit)? = null
) : RecyclerView.Adapter<MediaListAdapter.MediaViewHolder>() {

    class MediaViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val cardTrackRoot: View = itemView.findViewById(R.id.cardTrackRoot)
        val tvTrackTitle: TextView = itemView.findViewById(R.id.tvTrackTitle)
        val tvTrackArtist: TextView = itemView.findViewById(R.id.tvTrackArtist)
        val imgAlbumArt: ImageView = itemView.findViewById(R.id.imgTrackArt)
        val imgThumbPlayOverlay: View? = itemView.findViewById(R.id.imgThumbPlayOverlay)
        val tvTrackQualityPill: TextView? = itemView.findViewById(R.id.tvTrackQualityPill)
        val tvTrackDuration: TextView? = itemView.findViewById(R.id.tvTrackDuration)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MediaViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_media_track, parent, false)
        return MediaViewHolder(view)
    }

    override fun onBindViewHolder(holder: MediaViewHolder, position: Int) {
        val item = items[position]
        val isCurrentlyPlaying = item.uri.toString() == activePlayingUri
        val context = holder.itemView.context

        holder.tvTrackTitle.text = item.title
        holder.tvTrackArtist.text = "${item.artist} • ${item.album}"
        holder.tvTrackQualityPill?.text = resolveFormatBadge(item)
        holder.tvTrackDuration?.text = formatDuration(item.durationMs)

        if (isCurrentlyPlaying) {
            holder.cardTrackRoot.setBackgroundResource(R.drawable.bg_glass_card_active)
            holder.tvTrackTitle.setTextColor(ContextCompat.getColor(context, R.color.accent_gold))
            holder.imgThumbPlayOverlay?.visibility = View.VISIBLE
        } else {
            holder.cardTrackRoot.setBackgroundResource(R.drawable.bg_glass_card)
            holder.tvTrackTitle.setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            holder.imgThumbPlayOverlay?.visibility = View.GONE
        }

        ArtworkExtractor.loadArtworkAsync(holder.imgAlbumArt, item.uri)

        holder.itemView.setOnClickListener {
            onItemClick(item, holder.bindingAdapterPosition)
        }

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

    private fun resolveFormatBadge(item: MediaFileItem): String {
        val ext = item.name.substringAfterLast('.', "").uppercase(Locale.US)
        if (ext in setOf("FLAC", "MP3", "AAC", "M4A", "OPUS", "OGG", "WAV", "ALAC", "WMA", "APE")) {
            return ext
        }
        val mime = item.mimeType.lowercase(Locale.US)
        return when {
            mime.contains("flac") -> "FLAC"
            mime.contains("mpeg") || mime.contains("mp3") -> "MP3"
            mime.contains("mp4") || mime.contains("aac") -> "AAC"
            mime.contains("opus") -> "OPUS"
            mime.contains("ogg") || mime.contains("vorbis") -> "OGG"
            mime.contains("wav") || mime.contains("x-wav") -> "WAV"
            else -> "AUDIO"
        }
    }

    private fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "--:--"
        val minutes = TimeUnit.MILLISECONDS.toMinutes(durationMs)
        val seconds = TimeUnit.MILLISECONDS.toSeconds(durationMs) % 60
        return String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
    }
}
