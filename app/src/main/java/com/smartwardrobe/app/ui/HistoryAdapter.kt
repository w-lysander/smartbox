package com.smartwardrobe.app.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.smartwardrobe.app.data.Holidays
import com.smartwardrobe.app.data.OutfitRecord
import com.smartwardrobe.app.data.WeatherCodes
import com.smartwardrobe.app.databinding.ItemHistoryBinding
import com.smartwardrobe.app.databinding.ItemThumbSmallBinding
import com.smartwardrobe.app.model.ClothingItem
import com.smartwardrobe.app.util.ImageLoader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class HistoryRow(
    val record: OutfitRecord,
    val items: List<ClothingItem>
)

class HistoryAdapter(
    private val onClick: (HistoryRow) -> Unit,
    private val onDelete: (HistoryRow) -> Unit,
    private val onEdit: (HistoryRow) -> Unit
) : ListAdapter<HistoryRow, HistoryAdapter.ViewHolder>(Diff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemHistoryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val row = getItem(position)
        val record = row.record
        val context = holder.binding.root.context

        val time = SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(record.timestamp))
        holder.binding.tvDate.text = "${Holidays.dateTextOf(record.timestamp)} $time"
        holder.binding.tvWeather.text =
            "${WeatherCodes.emoji(record.weatherCode)} ${record.temp.roundToInt()}° · ${record.city}"
        holder.binding.tvBadge.text = when (record.source) {
            "ai" -> "AI"
            "diy" -> "DIY"
            else -> "本地"
        }

        val holiday = record.holiday
        holder.binding.tvHoliday.isVisible = !holiday.isNullOrBlank()
        holder.binding.tvHoliday.text = "🎊 $holiday"

        holder.binding.thumbsContainer.removeAllViews()
        row.items.forEach { item ->
            val thumb = ItemThumbSmallBinding.inflate(
                LayoutInflater.from(context), holder.binding.thumbsContainer, false
            )
            ImageLoader.load(thumb.ivThumb, item.photoPath)
            holder.binding.thumbsContainer.addView(thumb.root)
        }

        holder.binding.tvAdvice.text = when {
            row.items.isEmpty() -> "这套里的单品已被删除"
            record.highlight.isNotBlank() -> "${record.highlight} · ${record.advice}"
            record.advice.isNotBlank() -> record.advice
            else -> row.items.joinToString(" + ") { it.name }
        }

        holder.binding.root.setOnClickListener { onClick(row) }
        holder.binding.ivDelete.setOnClickListener { onDelete(row) }
        holder.binding.tvEdit.setOnClickListener { onEdit(row) }
    }

    class ViewHolder(val binding: ItemHistoryBinding) : RecyclerView.ViewHolder(binding.root)

    private object Diff : DiffUtil.ItemCallback<HistoryRow>() {
        override fun areItemsTheSame(oldItem: HistoryRow, newItem: HistoryRow): Boolean =
            oldItem.record.id == newItem.record.id

        override fun areContentsTheSame(oldItem: HistoryRow, newItem: HistoryRow): Boolean =
            oldItem.record == newItem.record &&
                    oldItem.items.map { it.id } == newItem.items.map { it.id }
    }
}
