package com.smartwardrobe.app.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.smartwardrobe.app.data.CityResult
import com.smartwardrobe.app.databinding.ItemCityResultBinding

class CityAdapter(private val onClick: (CityResult) -> Unit) :
    ListAdapter<CityResult, CityAdapter.ViewHolder>(Diff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemCityResultBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val city = getItem(position)
        holder.binding.tvName.text = city.name
        holder.binding.tvMeta.text = city.region.ifBlank { "纬度 ${city.lat} · 经度 ${city.lon}" }
        holder.binding.root.setOnClickListener { onClick(city) }
    }

    class ViewHolder(val binding: ItemCityResultBinding) : RecyclerView.ViewHolder(binding.root)

    private object Diff : DiffUtil.ItemCallback<CityResult>() {
        override fun areItemsTheSame(oldItem: CityResult, newItem: CityResult): Boolean =
            oldItem.name == newItem.name && oldItem.lat == newItem.lat && oldItem.lon == newItem.lon

        override fun areContentsTheSame(oldItem: CityResult, newItem: CityResult): Boolean =
            oldItem == newItem
    }
}
