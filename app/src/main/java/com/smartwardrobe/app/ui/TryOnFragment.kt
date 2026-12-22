package com.smartwardrobe.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.google.android.material.chip.Chip
import com.smartwardrobe.app.R
import com.smartwardrobe.app.data.DefaultAdvice
import com.smartwardrobe.app.data.HistoryRepository
import com.smartwardrobe.app.data.HolidayInfo
import com.smartwardrobe.app.data.Holidays
import com.smartwardrobe.app.data.Prefs
import com.smartwardrobe.app.data.SolarTerms
import com.smartwardrobe.app.data.UsageStats
import com.smartwardrobe.app.data.WardrobeRepository
import com.smartwardrobe.app.data.WeatherCodes
import com.smartwardrobe.app.data.WeatherNow
import com.smartwardrobe.app.databinding.FragmentTryonBinding
import com.smartwardrobe.app.databinding.ItemThumbSmallBinding
import com.smartwardrobe.app.databinding.ItemTryonLookBinding
import com.smartwardrobe.app.recommend.OutfitRecommender
import com.smartwardrobe.app.util.ImageLoader
import kotlin.math.roundToInt

/**
 * 模拟穿搭：按场景（通勤 / 休闲 / 约会 / 运动 / 保暖）批量生成造型，
 * 每张卡片可直接进入效果预览，支持一键换一批。
 */
class TryOnFragment : Fragment() {

    private var _binding: FragmentTryonBinding? = null
    private val binding get() = _binding!!

    private lateinit var prefs: Prefs
    private lateinit var repository: WardrobeRepository

    private var seed = System.nanoTime()
    private var selectedScene = 0
    private var firstResume = true

    private data class Scene(
        val label: String,
        val emoji: String,
        val title: String,
        val tags: List<String>
    )

    private val scenes = listOf(
        Scene("通勤", "💼", "通勤 · 利落知性", listOf("通勤", "正式")),
        Scene("休闲", "☕", "休闲 · 松弛有型", listOf("休闲", "百搭")),
        Scene("约会", "🌹", "约会 · 温柔精致", listOf("正式", "百搭")),
        Scene("运动", "🏃", "运动 · 活力清爽", listOf("运动", "透气")),
        Scene("保暖", "🧣", "保暖 · 温暖不臃肿", listOf("保暖", "防风")),
        Scene("旅行", "✈️", "旅行 · 轻便好走", listOf("休闲", "防水", "透气")),
        Scene("居家", "🏠", "居家 · 松弛舒服", listOf("家居", "休闲")),
        Scene("聚会", "🥂", "聚会 · 亮眼有型", listOf("正式", "百搭"))
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTryonBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        prefs = Prefs(requireContext())
        repository = WardrobeRepository.get(requireContext())

        buildSceneChips()
        binding.btnShuffle.setOnClickListener {
            seed = System.nanoTime()
            refresh(animate = true)
        }
        binding.btnDiy.setOnClickListener {
            startActivity(Intent(requireContext(), DiyOutfitActivity::class.java))
        }
        binding.btnEmptyAdd.setOnClickListener {
            (activity as? MainActivity)?.selectTab(R.id.nav_wardrobe)
        }
        refresh(animate = true)
    }

    override fun onResume() {
        super.onResume()
        if (firstResume) {
            firstResume = false
            return
        }
        if (!isHidden && _binding != null) refresh(animate = false)
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && _binding != null) refresh(animate = true)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun buildSceneChips() {
        val labels = listOf(getString(R.string.tryon_scene_all)) + scenes.map { it.label }
        labels.forEachIndexed { index, label ->
            val chip = layoutInflater.inflate(
                R.layout.chip_choice, binding.chipGroupScene, false
            ) as Chip
            chip.text = label
            chip.isChecked = index == selectedScene
            chip.setOnCheckedChangeListener { _, checked ->
                if (checked && selectedScene != index) {
                    selectedScene = index
                    refresh(animate = true)
                }
            }
            binding.chipGroupScene.addView(chip)
        }
    }

    private fun refresh(animate: Boolean) {
        if (_binding == null) return
        seed = if (seed == 0L) System.nanoTime() else seed
        val items = repository.all()
        bindHeader()

        val empty = items.isEmpty()
        binding.layoutEmpty.isVisible = empty
        binding.lookContainer.isVisible = !empty
        binding.btnShuffle.isVisible = !empty
        binding.lookContainer.removeAllViews()

        if (empty) {
            binding.tvCount.text = getString(R.string.tryon_count, 0)
            return
        }

        val weather = currentWeather()
        val term = SolarTerms.today()
        val holiday: HolidayInfo? = if (prefs.holidayEnabled) Holidays.upcoming(7)?.info else null
        val body = prefs.bodyProfile()
        val visibleScenes = if (selectedScene == 0) {
            scenes
        } else {
            listOf(scenes[selectedScene - 1])
        }
        val history = HistoryRepository.get(requireContext()).all()
        val wornCounts = UsageStats.wearCounts(history)
        val recentIds = UsageStats.recentIds(history, days = 2)
        // 全部场景各给一套，选中某个场景时多给一套方便对比
        val perScene = if (selectedScene == 0) 1 else 2

        var built = 0
        visibleScenes.forEachIndexed { index, scene ->
            repeat(perScene) { variant ->
                val suggestion = OutfitRecommender.recommend(
                    items = items,
                    weather = weather,
                    seed = seed + index * 97L + variant * 1009L,
                    holiday = holiday,
                    body = body,
                    term = term,
                    preferenceTags = scene.tags,
                    wornCounts = wornCounts,
                    recentIds = recentIds
                )
                if (suggestion.items().isEmpty()) return@repeat
                binding.lookContainer.addView(
                    buildCard(scene, suggestion, built, animate, variant, perScene)
                )
                built++
            }
        }

        binding.tvCount.text = getString(R.string.tryon_count, built)
        if (built == 0) {
            binding.layoutEmpty.isVisible = true
            binding.lookContainer.isVisible = false
            binding.btnShuffle.isVisible = false
        }
    }

    private fun bindHeader() {
        val weather = currentWeather()
        val fallback = prefs.cachedWeather() == null
        val term = SolarTerms.today()
        binding.tvTermChip.text = "${term.emoji} ${term.name} · ${term.season}"
        binding.tvWeather.text =
            "${WeatherCodes.emoji(weather.code)} ${weather.temp.roundToInt()}° · ${weather.city}"
        binding.tvWeatherHint.text = getString(
            if (fallback) R.string.tryon_weather_missing else R.string.tryon_weather_ready
        )
    }

    /** 优先使用最近一次天气；没有缓存时用常温数据兜底，保证造型仍可生成。 */
    private fun currentWeather(): WeatherNow = prefs.cachedWeather() ?: WeatherNow(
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

    private fun buildCard(
        scene: Scene,
        suggestion: OutfitRecommender.Suggestion,
        index: Int,
        animate: Boolean,
        variant: Int = 0,
        variants: Int = 1
    ): View {
        val card = ItemTryonLookBinding.inflate(layoutInflater, binding.lookContainer, false)
        card.tvTitle.text = if (variants > 1) "${scene.title} · ${variant + 1}" else scene.title
        card.tvBadge.text = "${scene.emoji} ${scene.label}"
        card.tvHighlight.text = suggestion.highlight.ifBlank {
            DefaultAdvice.summary(currentWeather(), SolarTerms.today())
        }

        val outfitItems = suggestion.items()
        card.thumbsContainer.removeAllViews()
        outfitItems.forEach { item ->
            val thumb = ItemThumbSmallBinding.inflate(
                layoutInflater, card.thumbsContainer, false
            )
            ImageLoader.load(thumb.ivThumb, item.photoPath)
            card.thumbsContainer.addView(thumb.root)
        }

        card.tvItems.text = if (outfitItems.isEmpty()) {
            getString(R.string.tryon_item_missing)
        } else {
            outfitItems.joinToString(" + ") { it.name }
        }
        card.tvPlan.text = suggestion.typePlan.take(3).joinToString("；")
        card.tvItemsCount.text = getString(R.string.tryon_items_count, outfitItems.size)

        card.root.setOnClickListener { openPreview(suggestion) }
        card.btnView.setOnClickListener { openPreview(suggestion) }

        if (animate) Reveal.play(card.root, startDelay = index * 70L, offsetDp = 12f, scaleFrom = 0.98f)
        return card.root
    }

    private fun openPreview(suggestion: OutfitRecommender.Suggestion) {
        val intent = Intent(requireContext(), OutfitPreviewActivity::class.java).apply {
            putExtra(OutfitPreviewActivity.EXTRA_OUTER, suggestion.outer?.id)
            putExtra(OutfitPreviewActivity.EXTRA_TOP, suggestion.top?.id)
            putExtra(OutfitPreviewActivity.EXTRA_BOTTOM, suggestion.bottom?.id)
            putExtra(OutfitPreviewActivity.EXTRA_SHOES, suggestion.shoes?.id)
            putExtra(OutfitPreviewActivity.EXTRA_ACCESSORY, suggestion.accessory?.id)
            putExtra(OutfitPreviewActivity.EXTRA_ADVICE, suggestion.advice)
            putExtra(OutfitPreviewActivity.EXTRA_HIGHLIGHT, suggestion.highlight)
            putExtra(OutfitPreviewActivity.EXTRA_HOLIDAY, suggestion.holidayName)
        }
        startActivity(intent)
    }
}
