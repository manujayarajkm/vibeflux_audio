package com.manujayaraj.vibeflux.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.Space
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.manujayaraj.vibeflux.R
import com.manujayaraj.vibeflux.models.AudioTrack
import com.manujayaraj.vibeflux.models.FolderNode

class FolderTreeAdapter(
    private val onTrackClicked: (AudioTrack) -> Unit,
    private val onFolderLongClicked: ((FolderNode) -> Unit)? = null
) : RecyclerView.Adapter<FolderTreeAdapter.NodeViewHolder>() {

    // Visible, flattened tree projection
    private val visibleItems = mutableListOf<DisplayItem>()

    data class DisplayItem(
        val node: FolderNode,
        val depth: Int,
        var isExpanded: Boolean = false
    )

    fun setRootNodes(rootNodes: List<FolderNode>) {
        visibleItems.clear()
        rootNodes.forEach { root ->
            visibleItems.add(DisplayItem(node = root, depth = 0))
        }
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = visibleItems.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NodeViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_folder_node, parent, false)
        return NodeViewHolder(view)
    }

    override fun onBindViewHolder(holder: NodeViewHolder, position: Int) {
        val item = visibleItems[position]
        holder.bind(item)
    }

    inner class NodeViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val indentSpace: Space = itemView.findViewById(R.id.indentSpace)
        private val iconNode: ImageView = itemView.findViewById(R.id.iconNode)
        private val textTitle: TextView = itemView.findViewById(R.id.textTitle)
        private val textSubtitle: TextView = itemView.findViewById(R.id.textSubtitle)

        fun bind(item: DisplayItem) {
            val node = item.node

            // Set dynamic indention based on tree depth (24dp per level)
            val indentPx = (item.depth * 24 * itemView.context.resources.displayMetrics.density).toInt()
            indentSpace.layoutParams.width = indentPx

            textTitle.text = node.name

            if (node.isFolder) {
                bindFolder(item)
            } else {
                bindTrack(node.audioTrack)
            }
        }

        private fun bindFolder(item: DisplayItem) {
            val node = item.node
            val subFolders = node.subFolders.size
            val tracks = node.tracks.size

            textSubtitle.isVisible = true
            textSubtitle.text = "$tracks tracks • $subFolders folders"

            // Toggle expansion icon state
            iconNode.setImageResource(
                if (item.isExpanded) R.drawable.ic_folder_expanded
                else R.drawable.ic_folder_collapsed
            )

            itemView.setOnClickListener {
                val position = adapterPosition
                if (position != RecyclerView.NO_POSITION) {
                    toggleFolderExpansion(position)
                }
            }

            itemView.setOnLongClickListener {
                onFolderLongClicked?.invoke(node)
                true
            }
        }

        private fun bindTrack(track: AudioTrack?) {
            textSubtitle.isVisible = track?.artist != null
            textSubtitle.text = track?.artist ?: ""

            iconNode.setImageResource(R.drawable.ic_audio_track)

            itemView.setOnClickListener {
                track?.let { onTrackClicked(it) }
            }
            itemView.setOnLongClickListener(null)
        }
    }

    private fun toggleFolderExpansion(position: Int) {
        val parentItem = visibleItems[position]
        val parentNode = parentItem.node

        if (parentItem.isExpanded) {
            // Collapse: Remove all descendants from visibleItems
            var removeCount = 0
            val startRemovePosition = position + 1

            while (startRemovePosition < visibleItems.size &&
                visibleItems[startRemovePosition].depth > parentItem.depth
            ) {
                visibleItems.removeAt(startRemovePosition)
                removeCount++
            }

            parentItem.isExpanded = false
            notifyItemChanged(position)
            notifyItemRangeRemoved(startRemovePosition, removeCount)
        } else {
            // Expand: Flatten immediate child folders and audio tracks
            val childDepth = parentItem.depth + 1
            val childrenToInsert = mutableListOf<DisplayItem>()

            // Add subfolders
            parentNode.subFolders.forEach { subFolder ->
                childrenToInsert.add(DisplayItem(node = subFolder, depth = childDepth))
            }

            // Add audio tracks wrapped in FolderNodes
            parentNode.tracks.forEach { track ->
                val trackNode = FolderNode(
                    name = track.title ?: "Unknown Track",
                    path = track.path,
                    isFolder = false,
                    audioTrack = track
                )
                childrenToInsert.add(DisplayItem(node = trackNode, depth = childDepth))
            }

            parentItem.isExpanded = true
            visibleItems.addAll(position + 1, childrenToInsert)
            notifyItemChanged(position)
            notifyItemRangeInserted(position + 1, childrenToInsert.size)
        }
    }
}