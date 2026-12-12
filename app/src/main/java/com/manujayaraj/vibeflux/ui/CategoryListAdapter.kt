package com.manujayaraj.vibeflux.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.manujayaraj.vibeflux.R
import com.manujayaraj.vibeflux.models.MediaFileItem

data class CategoryItem(
    val title: String,
    val subtitle: String,
    val iconRes: Int,
    val originalItems: List<MediaFileItem>
)

class CategoryListAdapter(
    private val items: List<CategoryItem>,
    private val onItemClick: (CategoryItem) -> Unit,
    private val onItemLongClick: ((CategoryItem) -> Unit)? = null
) : RecyclerView.Adapter<CategoryListAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val imgIcon: ImageView = view.findViewById(R.id.imgPlaylistIcon)
        val tvTitle: TextView = view.findViewById(R.id.tvPlaylistTitle)
        val tvSubtitle: TextView = view.findViewById(R.id.tvPlaylistSubtitle)
        val btnMore: View? = view.findViewById(R.id.btnPlaylistMore)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_playlist_card, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.tvTitle.text = item.title
        holder.tvSubtitle.text = item.subtitle
        holder.imgIcon.setImageResource(item.iconRes)

        holder.itemView.setOnClickListener {
            onItemClick(item)
        }

        val shouldSupportLongClick = onItemLongClick != null && !item.title.startsWith("➕")
        holder.btnMore?.visibility = View.GONE

        if (shouldSupportLongClick) {
            holder.itemView.setOnLongClickListener {
                onItemLongClick?.invoke(item)
                true
            }
        } else {
            holder.itemView.setOnLongClickListener(null)
        }
    }

    override fun getItemCount(): Int = items.size
}