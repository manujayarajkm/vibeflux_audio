package com.manujayaraj.vibeflux.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.manujayaraj.vibeflux.data.MediaFile
import com.manujayaraj.vibeflux.databinding.ItemMediaGridBinding
import com.manujayaraj.vibeflux.databinding.ItemMediaListBinding

/**
 * Specialist RecyclerView Adapter for MediaFiles.
 * Supports dynamic switching between List and Grid layouts.
 */
class MediaAdapter(
    private val onItemClick: (MediaFile) -> Unit,
    private val onItemLongClick: (MediaFile, View) -> Unit
) : ListAdapter<MediaFile, RecyclerView.ViewHolder>(MediaDiffCallback()) {

    private var isGridView: Boolean = false

    companion object {
        private const val VIEW_TYPE_LIST = 0
        private const val VIEW_TYPE_GRID = 1
    }

    /**
     * Toggles the adapter's view type mode.
     * Note: The LayoutManager on the RecyclerView must also be changed by the caller.
     */
    fun setGridView(isGrid: Boolean) {
        if (this.isGridView != isGrid) {
            this.isGridView = isGrid
            notifyItemRangeChanged(0, itemCount)
        }
    }

    override fun getItemViewType(position: Int): Int {
        return if (isGridView) VIEW_TYPE_GRID else VIEW_TYPE_LIST
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == VIEW_TYPE_GRID) {
            GridViewHolder(ItemMediaGridBinding.inflate(inflater, parent, false))
        } else {
            ListViewHolder(ItemMediaListBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val mediaFile = getItem(position)
        when (holder) {
            is ListViewHolder -> holder.bind(mediaFile)
            is GridViewHolder -> holder.bind(mediaFile)
        }
    }

    // --- ViewHolders ---

    inner class ListViewHolder(private val binding: ItemMediaListBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(mediaFile: MediaFile) {
            binding.apply {
                tvTitle.text = mediaFile.title
                tvArtist.text = mediaFile.artist ?: "Unknown Artist"
                
                root.setOnClickListener { onItemClick(mediaFile) }
                root.setOnLongClickListener {
                    onItemLongClick(mediaFile, it)
                    true
                }
            }
        }
    }

    inner class GridViewHolder(private val binding: ItemMediaGridBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(mediaFile: MediaFile) {
            binding.apply {
                tvTitle.text = mediaFile.title
                
                root.setOnClickListener { onItemClick(mediaFile) }
                root.setOnLongClickListener {
                    onItemLongClick(mediaFile, it)
                    true
                }
            }
        }
    }

    // --- DiffUtil for smooth updates ---

    class MediaDiffCallback : DiffUtil.ItemCallback<MediaFile>() {
        override fun areItemsTheSame(oldItem: MediaFile, newItem: MediaFile): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: MediaFile, newItem: MediaFile): Boolean {
            return oldItem == newItem
        }
    }
}
