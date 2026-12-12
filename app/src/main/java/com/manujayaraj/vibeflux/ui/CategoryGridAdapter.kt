package com.manujayaraj.vibeflux.ui

import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.manujayaraj.vibeflux.R
import com.manujayaraj.vibeflux.models.MediaFileItem
import com.manujayaraj.vibeflux.utils.ArtworkExtractor

data class GridCategoryItem(
    val title: String,
    val subtitle: String,
    val representativeUri: Uri?,
    val originalItems: List<MediaFileItem>
)

class CategoryGridAdapter(
    private val items: List<GridCategoryItem>,
    private val onItemClick: (GridCategoryItem) -> Unit
) : RecyclerView.Adapter<CategoryGridAdapter.GridViewHolder>() {

    class GridViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val imgArtwork: ImageView = view.findViewById(R.id.imgCardVisual)
        val tvTitle: TextView = view.findViewById(R.id.tvCardTitle)
        val tvSubtitle: TextView = view.findViewById(R.id.tvCardSubtitle)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): GridViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_grid_category, parent, false)
        return GridViewHolder(view)
    }

    override fun onBindViewHolder(holder: GridViewHolder, position: Int) {
        val item = items[position]
        holder.tvTitle.text = item.title
        holder.tvSubtitle.text = item.subtitle

        ArtworkExtractor.loadArtworkAsync(holder.imgArtwork, item.representativeUri)

        holder.itemView.setOnClickListener { onItemClick(item) }
    }

    override fun getItemCount(): Int = items.size
}