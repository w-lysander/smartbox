package com.smartwardrobe.app.ui

import com.smartwardrobe.app.data.UiSkins
import com.google.android.material.color.MaterialColors
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.smartwardrobe.app.R
import com.smartwardrobe.app.data.DefaultAdvice
import com.smartwardrobe.app.data.HistoryRepository
import com.smartwardrobe.app.data.Holidays
import com.smartwardrobe.app.data.OutfitRecord
import com.smartwardrobe.app.data.Prefs
import com.smartwardrobe.app.data.SolarTerms
import com.smartwardrobe.app.data.WardrobeRepository
import com.smartwardrobe.app.data.WeatherNow
import com.smartwardrobe.app.databinding.ActivityDiyOutfitBinding
import com.smartwardrobe.app.databinding.ItemDiyOptionBinding
import com.smartwardrobe.app.databinding.ItemThumbSmallBinding
import com.smartwardrobe.app.model.Categories
import com.smartwardrobe.app.model.ClothingItem
import com.smartwardrobe.app.recommend.OutfitRecommender
import com.smartwardrobe.app.util.ImageLoader

/**
 * DIY 穿搭：按分组自由挑选单品，支持同组多选（内衣、内裤、秋裤、内搭、袜子等），
 * 实时查看已选组合，可一键展示整套效果或保存到历史。
 */
class DiyOutfitActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDiyOutfitBinding
    private lateinit var prefs: Prefs
    private lateinit var repository: WardrobeRepository
    private lateinit var historyRepository: HistoryRepository

    private data class Section(val key: String, val categories: List<String>)

    private val sections = listOf(
        Section(KEY_INNER, Categories.INNERWEAR),
        Section(KEY_OUTER, listOf(Categories.OUTER)),
        Section(KEY_TOP, listOf(Categories.TOP)),
        Section(KEY_BOTTOM, Categories.BOTTOMS),
        Section(KEY_SHOES, listOf(Categories.SHOES)),
        Section(KEY_ACCESSORY, Categories.ACCESSORIES)
    )

    /** 每组可以选多件：分组 key -> 衣物 id 集合（保留选择顺序） */
    private val selected = linkedMapOf<String, MutableSet<String>>()
    private val optionViews = mutableMapOf<String, MutableList<Pair<ClothingItem, ItemDiyOptionBinding>>>()

    /** 修改历史穿搭时保留原记录 id 与日期。 */
    private var editingRecordId: String? = null
    private var editingTimestamp: Long? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        UiSkins.apply(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        UiSkins.applyBarIcons(this)
        binding = ActivityDiyOutfitBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        prefs = Prefs(this)
        repository = WardrobeRepository.get(this)
        historyRepository = HistoryRepository.get(this)

        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.btnClear.setOnClickListener {
            selected.clear()
            applySelectionStyles()
            renderSummary()
        }
        binding.btnRandom.setOnClickListener { randomFill() }
        binding.btnView.setOnClickListener { openPreview() }
        binding.btnSaveHistory.setOnClickListener { saveToHistory() }

        savedInstanceState?.let { state ->
            state.getStringArrayList(STATE_PAIRS).orEmpty().forEach { pair ->
                val split = pair.indexOf(SEP)
                if (split <= 0 || split >= pair.length - 1) return@forEach
                val key = pair.substring(0, split)
                val id = pair.substring(split + 1)
                selected.getOrPut(key) { linkedSetOf() }.add(id)
            }
        }

        editingRecordId = intent.getStringExtra(EXTRA_RECORD_ID)
        if (savedInstanceState == null && editingRecordId != null) {
            historyRepository.all().firstOrNull { it.id == editingRecordId }?.let {
                prefillFromRecord(it)
            }
        }
    }

    /** 用历史记录预填多选，主件与附加单品都按分类回到各自分组。 */
    private fun prefillFromRecord(record: OutfitRecord) {
        editingTimestamp = record.timestamp
        binding.toolbar.title = getString(R.string.history_edit_title)
        val byId = repository.all().associateBy { it.id }
        record.itemIds().forEach { id ->
            val item = byId[id] ?: return@forEach
            addSelection(sectionKeyOf(item), item.id)
        }
    }

    private fun sectionKeyOf(item: ClothingItem): String = when {
        item.category == Categories.OUTER -> KEY_OUTER
        item.category == Categories.TOP -> KEY_TOP
        item.category in Categories.BOTTOMS -> KEY_BOTTOM
        item.category == Categories.SHOES -> KEY_SHOES
        item.category in Categories.ACCESSORIES -> KEY_ACCESSORY
        item.category in Categories.INNERWEAR -> KEY_INNER
        else -> KEY_INNER
    }

    override fun onSaveInstanceState(outState: Bundle) {
        val pairs = ArrayList<String>()
        selected.forEach { (key, ids) -> ids.forEach { pairs.add(key + SEP + it) } }
        outState.putStringArrayList(STATE_PAIRS, pairs)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        // 衣物可能在衣橱里被删除，先剔除失效选择再重建列表
        val validIds = repository.all().map { it.id }.toSet()
        selected.values.forEach { it.retainAll(validIds) }
        selected.entries.removeAll { it.value.isEmpty() }
        renderOptions()
        applySelectionStyles()
        renderSummary()
    }

    private fun renderOptions() {
        val items = repository.all()
        sections.forEach { section ->
            val container = containerFor(section.key)
            container.removeAllViews()
            optionViews[section.key] = mutableListOf()

            val choices = items.filter { it.category in section.categories }
            if (choices.isEmpty()) {
                val hint = TextView(this).apply {
                    text = getString(R.string.diy_empty_section)
                    setTextColor(MaterialColors.getColor(this@DiyOutfitActivity, R.attr.colorOutline, 0))
                    textSize = 12f
                    setPadding(dp(4), dp(10), dp(4), dp(10))
                }
                container.addView(hint)
                return@forEach
            }

            choices.forEach { item ->
                val option = ItemDiyOptionBinding.inflate(layoutInflater, container, false)
                option.tvName.text = item.name
                ImageLoader.load(option.ivPhoto, item.photoPath)
                option.root.setOnClickListener { toggle(section.key, item.id) }
                container.addView(option.root)
                optionViews.getOrPut(section.key) { mutableListOf() }.add(item to option)
            }
        }

        val cards = optionViews.values.flatten().map { it.second.root }
        Reveal.stagger(
            cards.take(15),
            startDelay = 40L,
            interval = 22L,
            offsetDp = 8f,
            duration = 220L,
            scaleFrom = 0.98f
        )
    }

    private fun toggle(key: String, itemId: String) {
        val ids = selected.getOrPut(key) { linkedSetOf() }
        if (!ids.add(itemId)) ids.remove(itemId)
        if (ids.isEmpty()) selected.remove(key)
        applySelectionStyles()
        renderSummary()
    }

    private fun applySelectionStyles() {
        val primary = MaterialColors.getColor(this, R.attr.colorPrimary, 0)
        val divider = MaterialColors.getColor(this, R.attr.colorOutlineVariant, 0)
        val surface = MaterialColors.getColor(this, R.attr.colorSurface, 0)
        val selectedBg = MaterialColors.getColor(this, R.attr.colorPrimaryContainer, 0)
        val textPrimary = MaterialColors.getColor(this, R.attr.colorOnSurface, 0)

        optionViews.forEach { (key, views) ->
            val ids = selected[key].orEmpty()
            views.forEach { (item, view) ->
                val checked = item.id in ids
                view.root.strokeWidth = dp(if (checked) 2 else 1)
                view.root.strokeColor = if (checked) primary else divider
                view.root.setCardBackgroundColor(if (checked) selectedBg else surface)
                view.tvName.setTextColor(if (checked) primary else textPrimary)
                view.tvName.setTypeface(null, if (checked) Typeface.BOLD else Typeface.NORMAL)
            }
        }
    }

    private fun renderSummary() {
        val chosen = chosenItems()
        binding.tvSelectedCount.text = if (chosen.isEmpty()) {
            getString(R.string.diy_selected_count_empty)
        } else {
            getString(R.string.diy_selected_count, chosen.size)
        }

        binding.selectedContainer.removeAllViews()
        chosen.forEach { item ->
            val thumb = ItemThumbSmallBinding.inflate(
                layoutInflater, binding.selectedContainer, false
            )
            ImageLoader.load(thumb.ivThumb, item.photoPath)
            binding.selectedContainer.addView(thumb.root)
        }

        binding.tvSelectedNames.text = if (chosen.isEmpty()) {
            getString(R.string.diy_selected_hint)
        } else {
            chosen.joinToString("、") { it.name }
        }
        binding.btnView.isEnabled = chosen.isNotEmpty()
        binding.btnSaveHistory.isEnabled = chosen.size >= 2
    }

    private fun chosenItems(): List<ClothingItem> {
        val byId = repository.all().associateBy { it.id }
        val result = mutableListOf<ClothingItem>()
        sections.forEach { section ->
            selected[section.key].orEmpty().forEach { id ->
                val item = byId[id] ?: return@forEach
                if (result.none { it.id == item.id }) result.add(item)
            }
        }
        return result
    }

    /** 每个分组取第一件作为主展示位，其余多选的单品作为附加单品展示。 */
    private fun mainSlots(): Map<String, String?> = mapOf(
        KEY_OUTER to selected[KEY_OUTER].orEmpty().firstOrNull(),
        KEY_TOP to selected[KEY_TOP].orEmpty().firstOrNull(),
        KEY_BOTTOM to selected[KEY_BOTTOM].orEmpty().firstOrNull(),
        KEY_SHOES to selected[KEY_SHOES].orEmpty().firstOrNull(),
        KEY_ACCESSORY to selected[KEY_ACCESSORY].orEmpty().firstOrNull()
    )

    private fun addSelection(key: String, itemId: String) {
        selected.getOrPut(key) { linkedSetOf() }.add(itemId)
    }

    /** 按当前天气与节气推荐一套，填入选择区，用户可继续微调。 */
    private fun randomFill() {
        val items = repository.all()
        if (items.isEmpty()) {
            toast(getString(R.string.tryon_empty_title))
            return
        }
        val holiday = if (prefs.holidayEnabled) Holidays.upcoming(7)?.info else null
        val suggestion = OutfitRecommender.recommend(
            items = items,
            weather = weatherForUse(),
            seed = System.nanoTime(),
            holiday = holiday,
            body = prefs.bodyProfile(),
            term = SolarTerms.today()
        )
        selected.clear()
        suggestion.outer?.let { addSelection(KEY_OUTER, it.id) }
        suggestion.top?.let { addSelection(KEY_TOP, it.id) }
        suggestion.bottom?.let { addSelection(KEY_BOTTOM, it.id) }
        suggestion.shoes?.let { addSelection(KEY_SHOES, it.id) }
        suggestion.accessory?.let { addSelection(KEY_ACCESSORY, it.id) }
        applySelectionStyles()
        renderSummary()
        toast(getString(R.string.diy_fill_done))
    }

    private fun openPreview() {
        val chosen = chosenItems()
        if (chosen.isEmpty()) {
            toast(getString(R.string.diy_need_item))
            return
        }
        val weather = prefs.cachedWeather()
        val term = SolarTerms.today()
        val advice = weather?.let { DefaultAdvice.compose(it, prefs.bodyProfile(), term) }.orEmpty()
        val main = mainSlots()
        val mainIds = main.values.filterNotNull().toSet()
        val extraIds = chosen.map { it.id }.filter { it !in mainIds }
        val intent = Intent(this, OutfitPreviewActivity::class.java).apply {
            putExtra(OutfitPreviewActivity.EXTRA_OUTER, main[KEY_OUTER])
            putExtra(OutfitPreviewActivity.EXTRA_TOP, main[KEY_TOP])
            putExtra(OutfitPreviewActivity.EXTRA_BOTTOM, main[KEY_BOTTOM])
            putExtra(OutfitPreviewActivity.EXTRA_SHOES, main[KEY_SHOES])
            putExtra(OutfitPreviewActivity.EXTRA_ACCESSORY, main[KEY_ACCESSORY])
            putStringArrayListExtra(
                OutfitPreviewActivity.EXTRA_EXTRA_IDS,
                ArrayList(extraIds)
            )
            putExtra(OutfitPreviewActivity.EXTRA_ADVICE, advice)
            putExtra(OutfitPreviewActivity.EXTRA_HIGHLIGHT, getString(R.string.diy_highlight))
        }
        startActivity(intent)
    }

    private fun saveToHistory() {
        val chosen = chosenItems()
        if (chosen.size < 2) {
            toast(getString(R.string.diy_need_item))
            return
        }
        val weather = weatherForUse()
        val main = mainSlots()
        val mainIds = main.values.filterNotNull().toSet()
        val record = OutfitRecord(
            city = weather.city,
            temp = weather.temp,
            feelsLike = weather.feelsLike,
            weatherCode = weather.code,
            outerId = main[KEY_OUTER],
            topId = main[KEY_TOP],
            bottomId = main[KEY_BOTTOM],
            shoesId = main[KEY_SHOES],
            accessoryId = main[KEY_ACCESSORY],
            extraIds = chosen.map { it.id }.filter { it !in mainIds },
            advice = DefaultAdvice.compose(weather, prefs.bodyProfile(), SolarTerms.today()),
            highlight = getString(R.string.diy_highlight),
            source = "diy"
        )
        val recordId = editingRecordId
        if (recordId != null) {
            historyRepository.update(
                record.copy(
                    id = recordId,
                    timestamp = editingTimestamp ?: System.currentTimeMillis()
                )
            )
            toast(getString(R.string.history_updated))
            finish()
            return
        }
        val added = historyRepository.addUnique(record)
        toast(getString(if (added) R.string.diy_saved else R.string.diy_duplicate))
    }

    private fun weatherForUse(): WeatherNow = prefs.cachedWeather() ?: WeatherNow(
        city = prefs.cityName,
        temp = 18.0,
        feelsLike = 18.0,
        code = 1,
        wind = 2.0,
        humidity = 55,
        rainProb = 10,
        tMax = 22.0,
        tMin = 14.0
    )

    private fun containerFor(key: String): LinearLayout = when (key) {
        KEY_INNER -> binding.optionsInner
        KEY_OUTER -> binding.optionsOuter
        KEY_TOP -> binding.optionsTop
        KEY_BOTTOM -> binding.optionsBottom
        KEY_SHOES -> binding.optionsShoes
        else -> binding.optionsAccessory
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val EXTRA_RECORD_ID = "diy_record_id"
        private const val STATE_PAIRS = "diy_selected_pairs"
        private const val SEP = "\u0001"
        private const val KEY_INNER = "inner"
        private const val KEY_OUTER = "outer"
        private const val KEY_TOP = "top"
        private const val KEY_BOTTOM = "bottom"
        private const val KEY_SHOES = "shoes"
        private const val KEY_ACCESSORY = "accessory"
    }
}
