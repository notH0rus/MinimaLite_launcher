package com.example.minimalapp

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.recyclerview.widget.RecyclerView

class WallpaperAdapter(
    private val wallpapers: List<Int>, // Usaremos los IDs de los drawables
    private val clickListener: (Int) -> Unit
) : RecyclerView.Adapter<WallpaperAdapter.WallpaperViewHolder>() {

    class WallpaperViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val thumbnail: ImageView = itemView.findViewById(R.id.wallpaper_thumbnail)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): WallpaperViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_wallpaper, parent, false)
        return WallpaperViewHolder(view)
    }

    override fun onBindViewHolder(holder: WallpaperViewHolder, position: Int) {
        val wallpaperResId = wallpapers[position]
        holder.thumbnail.setImageResource(wallpaperResId)
        holder.itemView.setOnClickListener { clickListener(wallpaperResId) }
    }

    override fun getItemCount(): Int = wallpapers.size
}