package com.smartwardrobe.app.ui

import com.smartwardrobe.app.data.UiSkins
import android.content.Intent
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import com.smartwardrobe.app.R
import com.smartwardrobe.app.data.Holidays
import com.smartwardrobe.app.data.Prefs
import com.smartwardrobe.app.data.WardrobeCatalog
import com.smartwardrobe.app.data.WardrobeRepository
import com.smartwardrobe.app.databinding.ActivityShoppingAdviceBinding
import com.smartwardrobe.app.databinding.ItemPurchaseAdviceBinding
import com.smartwardrobe.app.recommend.WardrobeGapAnalyzer

/**
 * 根据现有衣橱分析缺口，给出值得补货的单品建议（含首饰、包包等）。
 */
class ShoppingAdviceActivity : AppCompatActivity() {

    private lateinit var binding: ActivityShoppingAdviceBinding
    private lateinit var repository: WardrobeRepository
    private lateinit var prefs: Prefs

    override fun onCreate(savedInstanceState: Bundle?) {
        UiSkins.apply(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        UiSkins.applyBarIcons(this)
        binding = ActivityShoppingAdviceBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        repository = WardrobeRepository.get(this)
        prefs = Prefs(this)
        binding.toolbar.setNavigationOnClickListener { finish() }

        load()
    }

    private fun load() {
        val items = repository.all()
        val weather = prefs.cachedWeather()
        val holiday = if (prefs.holidayEnabled) Holidays.upcoming(7)?.info else null

        val score = WardrobeGapAnalyzer.completeness(items)
        binding.tvScore.text = "$score 分"
        binding.tvSummary.text = getString(
            R.string.purchase_summary,
            items.size,
            items.map { it.category }.distinct().size
        )
        binding.progressScore.setProgressCompat(score, true)

        val advices = WardrobeGapAnalyzer.analyze(items, weather, holiday)
        binding.adviceContainer.removeAllViews()
        binding.tvEmpty.isVisible = advices.isEmpty()

        advices.forEach { advice ->
            val row = ItemPurchaseAdviceBinding.inflate(
                layoutInflater, binding.adviceContainer, false
            )
            row.tvEmoji.text = advice.emoji
            row.tvTitle.text = advice.title
            row.tvCategory.text = "建议品类 · ${advice.category} · 点击添加"
            row.tvReason.text = advice.reason
            row.tvPriority.text = if (advice.priority == 1) {
                getString(R.string.purchase_priority)
            } else {
                getString(R.string.purchase_optional)
            }
            row.root.setOnClickListener { openAdd(advice.category) }
            binding.adviceContainer.addView(row.root)
        }
    }

    /** 点击建议直接跳到添加页，并预选对应分类。 */
    private fun openAdd(categoryText: String) {
        val category = categoryText.substringBefore("/").trim()
        val intent = Intent(this, AddItemActivity::class.java)
        if (category in WardrobeCatalog.categories(prefs)) {
            intent.putExtra(AddItemActivity.EXTRA_CATEGORY, category)
        }
        startActivity(intent)
    }
}
