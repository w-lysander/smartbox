package com.smartwardrobe.app.ui

import com.smartwardrobe.app.data.UiSkins
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.smartwardrobe.app.R
import com.smartwardrobe.app.data.HistoryRepository
import com.smartwardrobe.app.data.ItemUsage
import com.smartwardrobe.app.data.UsageStats
import com.smartwardrobe.app.data.UsageStatus
import com.smartwardrobe.app.data.WardrobeRepository
import com.smartwardrobe.app.databinding.ActivityStatsBinding
import com.smartwardrobe.app.databinding.ItemUsageBinding
import com.smartwardrobe.app.util.ImageLoader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 衣物利用率：统计每件衣物穿过多少次、多久没穿，
 * 一眼看出哪件最值、哪件在吃灰。
 */
class StatsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStatsBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        UiSkins.apply(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        UiSkins.applyBarIcons(this)
        binding = ActivityStatsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        binding.toolbar.setNavigationOnClickListener { finish() }

        val items = WardrobeRepository.get(this).all()
        val records = HistoryRepository.get(this).all()
        val usages = UsageStats.compute(items, records)

        val idle = usages.count { it.status == UsageStatus.IDLE }
        val best = usages.firstOrNull { it.wearCount > 0 }
        val seldom = usages.count { it.status == UsageStatus.COOLING }
        binding.tvSummary.text = when {
            usages.isEmpty() -> getString(R.string.usage_empty)
            else -> getString(
                R.string.usage_summary_long,
                usages.size,
                records.size,
                best?.item?.name ?: getString(R.string.usage_none_yet),
                best?.wearCount ?: 0,
                idle,
                seldom
            )
        }

        val adapter = UsageAdapter()
        binding.rvUsage.layoutManager = LinearLayoutManager(this)
        binding.rvUsage.adapter = adapter
        adapter.submitList(usages)
    }
}

private class UsageAdapter : ListAdapter<ItemUsage, UsageAdapter.Holder>(Diff) {

    private val dateFormat = SimpleDateFormat("M月d日", Locale.CHINA)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemUsageBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val usage = getItem(position)
        val item = usage.item
        holder.binding.tvName.text = item.name
        holder.binding.tvDetail.text = buildString {
            append(item.category)
            append(" · 穿过 ")
            append(usage.wearCount)
            append(" 次")
            if (usage.lastWorn != null) {
                append(" · 上次 ")
                append(dateFormat.format(Date(usage.lastWorn)))
            } else {
                append(" · 还没穿过")
            }
            if (usage.idleDays > 0) {
                append(" · 闲置 ")
                append(usage.idleDays)
                append(" 天")
            }
        }
        holder.binding.tvStatus.text = usage.status.label
        ImageLoader.load(holder.binding.ivPhoto, item.photoPath)
    }

    class Holder(val binding: ItemUsageBinding) : RecyclerView.ViewHolder(binding.root)

    private object Diff : DiffUtil.ItemCallback<ItemUsage>() {
        override fun areItemsTheSame(oldItem: ItemUsage, newItem: ItemUsage): Boolean =
            oldItem.item.id == newItem.item.id

        override fun areContentsTheSame(oldItem: ItemUsage, newItem: ItemUsage): Boolean =
            oldItem == newItem
    }
}
