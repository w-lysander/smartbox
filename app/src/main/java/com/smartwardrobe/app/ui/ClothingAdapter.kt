package com.smartwardrobe.app.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.smartwardrobe.app.R
import com.smartwardrobe.app.databinding.ItemClothingGridBinding
import com.smartwardrobe.app.model.Categories
import com.smartwardrobe.app.model.ClothingItem
import com.smartwardrobe.app.util.ImageLoader

class ClothingAdapter(
    private val onClick: (ClothingItem) -> Unit,
    private val onToggleFavorite: (ClothingItem) -> Unit
) : ListAdapter<ClothingItem, ClothingAdapter.ViewHolder>(Diff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemClothingGridBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = getItem(position)
        holder.binding.tvName.text = item.name
        val context = holder.binding.root.context
        holder.binding.tvMeta.text = if (item.category == Categories.SUIT && item.members.isNotEmpty()) {
            context.getString(R.string.suit_meta, item.members.size)
        } else {
            "${item.category} · 保暖 ${item.warmth}"
        }
        holder.binding.tvCategoryBadge.text = item.category
        ImageLoader.load(holder.binding.ivThumb, item.photoPath)

        holder.binding.ivFav.setImageResource(
            if (item.favorite) R.drawable.ic_heart else R.drawable.ic_heart_outline
        )
        holder.binding.ivFav.setColorFilter(
            ContextCompat.getColor(
                holder.binding.root.context,
                if (item.favorite) R.color.danger else R.color.text_hint
            )
        )
        holder.binding.ivFav.setOnClickListener { onToggleFavorite(item) }
        holder.binding.root.setOnClickListener { onClick(item) }
    }

    class ViewHolder(val binding: ItemClothingGridBinding) : RecyclerView.ViewHolder(binding.root)

    private object Diff : DiffUtil.ItemCallback<ClothingItem>() {
        override fun areItemsTheSame(oldItem: ClothingItem, newItem: ClothingItem): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: ClothingItem, newItem: ClothingItem): Boolean =
            oldItem == newItem
    }
}
