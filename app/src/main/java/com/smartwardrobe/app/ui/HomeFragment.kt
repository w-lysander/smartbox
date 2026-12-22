package com.smartwardrobe.app.ui

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.smartwardrobe.app.R
import com.smartwardrobe.app.WardrobeApp
import com.smartwardrobe.app.data.AiOutfitService
import com.smartwardrobe.app.data.DefaultAdvice
import com.smartwardrobe.app.data.HolidayInfo
import com.smartwardrobe.app.data.HistoryRepository
import com.smartwardrobe.app.data.Holidays
import com.smartwardrobe.app.data.LocalLlm
import com.smartwardrobe.app.data.OutfitRecord
import com.smartwardrobe.app.data.Prefs
import com.smartwardrobe.app.data.SolarTerms
import com.smartwardrobe.app.data.WardrobeRepository
import com.smartwardrobe.app.data.WeatherCodes
import com.smartwardrobe.app.data.WeatherNow
import com.smartwardrobe.app.data.WeatherRepository
import com.smartwardrobe.app.databinding.FragmentHomeBinding
import com.smartwardrobe.app.databinding.ItemOutfitRowBinding
import com.smartwardrobe.app.model.ClothingItem
import com.smartwardrobe.app.recommend.OutfitRecommender
import com.smartwardrobe.app.util.ImageLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private lateinit var prefs: Prefs
    private lateinit var repository: WardrobeRepository
    private lateinit var historyRepository: HistoryRepository
    private val weatherRepository = WeatherRepository()
    private val aiService = AiOutfitService()

    private var weather: WeatherNow? = null
    private var suggestion: OutfitRecommender.Suggestion? = null
    private var suggestionSource = "local"
    private var seed: Long = System.currentTimeMillis()
    private var weatherJob: Job? = null
    private var aiJob: Job? = null
    private var aiKey: String? = null
    private var aiSuggestion: OutfitRecommender.Suggestion? = null
    private var aiAttemptKey: String? = null

    /** 当前展示的单品，点“换一套”时用来避开重复。 */
    private var shownIds: Set<String> = emptySet()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        prefs = Prefs(requireContext())
        repository = WardrobeRepository.get(requireContext())
        historyRepository = HistoryRepository.get(requireContext())
        repository.seedIfNeeded(prefs)

        binding.tvGreeting.text = greeting()
        binding.tvDate.text = SimpleDateFormat("M月d日 EEEE", Locale.CHINA).format(Date())
        binding.btnTheme.setImageResource(if (isNight()) R.drawable.ic_sun else R.drawable.ic_moon)

        binding.btnTheme.setOnClickListener { toggleTheme() }
        binding.btnChat.setOnClickListener {
            startActivity(Intent(requireContext(), ChatActivity::class.java))
        }
        binding.btnRefresh.setOnClickListener { loadWeather() }
        binding.btnChangeOutfit.setOnClickListener {
            shownIds = suggestion?.items()?.map { it.id }?.toSet().orEmpty()
            seed = System.nanoTime()
            renderOutfit()
        }
        binding.btnRecord.setOnClickListener { recordCurrent() }
        binding.btnPreview.setOnClickListener { openPreview() }
        binding.btnGoAdd.setOnClickListener {
            startActivity(Intent(requireContext(), AddItemActivity::class.java))
        }

        renderHoliday()
        renderDefaultAdvice()
        prefs.cachedWeather()?.takeIf { it.city == prefs.cityName }?.let {
            weather = it
            renderWeather(it)
        }
        renderOutfit()
        loadWeather()
        revealContent()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (hidden) return
        if (_binding == null) return
        renderHoliday()
        renderDefaultAdvice()
        renderOutfit()
        loadWeather()
        revealContent()
    }

    override fun onDestroyView() {
        aiJob?.cancel()
        super.onDestroyView()
        _binding = null
    }

    private fun isNight(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private fun toggleTheme() {
        val target = if (isNight()) 1 else 2
        prefs.themeMode = target
        AppCompatDelegate.setDefaultNightMode(WardrobeApp.nightModeFor(target))
    }

    private fun renderHoliday() {
        val upcoming = if (prefs.holidayEnabled) Holidays.upcoming(21) else null
        if (upcoming == null) {
            binding.cardHoliday.isVisible = false
            return
        }
        binding.cardHoliday.isVisible = true
        binding.tvHolidayEmoji.text = upcoming.info.emoji
        binding.tvHolidayTitle.text = if (upcoming.daysUntil == 0) {
            "今天是${upcoming.info.name}"
        } else {
            "距离${upcoming.info.name}还有 ${upcoming.daysUntil} 天"
        }
        binding.tvHolidayDesc.text = upcoming.info.styleHint
    }

    private fun holidayOfWeek(): HolidayInfo? =
        if (prefs.holidayEnabled) Holidays.upcoming(7)?.info else null

    private fun loadWeather() {
        // 切换地区后可能马上回到首页，取消上一次请求，保证按新的经纬度重新取天气
        weatherJob?.cancel()
        binding.tvUpdated.text = "正在获取天气…"
        binding.tvUpdated.setOnClickListener(null)
        binding.tvCity.text = prefs.cityName

        weatherJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val latest = weatherRepository.load(prefs.latitude, prefs.longitude, prefs.cityName)
                prefs.saveWeather(latest)
                if (_binding == null || !isAdded) return@launch
                weather = latest
                renderWeather(latest)
                renderOutfit()
                renderDefaultAdvice()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (_binding == null || !isAdded) return@launch
                val cached = weather?.takeIf { it.city == prefs.cityName } ?: prefs.cachedWeather()
                if (cached != null && cached.city == prefs.cityName) {
                    weather = cached
                    renderWeather(cached)
                    renderOutfit()
                    renderDefaultAdvice()
                    binding.tvUpdated.text = "网络异常，显示上次数据 · 点击重试"
                } else {
                    binding.tvCity.text = prefs.cityName
                    binding.tvTemp.text = "--°"
                    binding.tvCondition.text = "天气获取失败"
                    binding.tvUpdated.text = "无法连接天气服务 · 点击重试"
                    binding.tvReasons.text = "天气获取失败，暂时无法推荐穿搭"
                    binding.btnRecord.isEnabled = false
                    binding.btnPreview.isEnabled = false
                    binding.tvDefaultAdvice.text = getString(R.string.default_advice_loading)
                }
                binding.tvUpdated.setOnClickListener { loadWeather() }
            }
        }
    }

    /** 未启用 AI 时的本地兜底建议：节气物候 + 体感温度分层。 */
    private fun renderDefaultAdvice() {
        if (_binding == null) return
        val term = SolarTerms.today()
        binding.tvTermChip.text = SolarTerms.todayText()
        binding.tvTermLine.text = "${term.emoji} ${term.name} · ${term.season}"
        val current = weather
        binding.tvDefaultAdvice.text = if (current != null) {
            DefaultAdvice.compose(current, prefs.bodyProfile(), term)
        } else {
            getString(R.string.default_advice_loading)
        }
    }

    /** 首页进入时按顺序淡入各个区块。 */
    private fun revealContent() {
        if (_binding == null) return
        val container = binding.content
        val views = (0 until container.childCount).map { container.getChildAt(it) }
        Reveal.stagger(views, startDelay = 40L, interval = 35L, offsetDp = 12f)
    }

    private fun renderWeather(latest: WeatherNow) {
        binding.tvCity.text = latest.city
        binding.tvTemp.text = "${latest.temp.roundToInt()}°"
        binding.tvCondition.text = "${WeatherCodes.emoji(latest.code)} ${WeatherCodes.describe(latest.code)}"
        binding.tvRange.text = "最低 ${latest.tMin.roundToInt()}° / 最高 ${latest.tMax.roundToInt()}°"
        binding.tvFeels.text = "${latest.feelsLike.roundToInt()}°"
        binding.tvHumidity.text = "${latest.humidity}%"
        binding.tvWind.text = String.format(Locale.CHINA, "%.1f", latest.wind)
        binding.tvRain.text = "${latest.rainProb}%"
        binding.tvUpdated.text = "更新于 " +
                SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(latest.updatedAt)) +
                " · 数据来源 Open-Meteo"
        binding.tvUpdated.setOnClickListener(null)
    }

    private fun renderOutfit() {
        aiJob?.cancel()
        val items = repository.all()
        binding.outfitContainer.removeAllViews()
        binding.cardEmpty.isVisible = items.isEmpty()

        if (items.isEmpty()) {
            suggestion = null
            binding.tvSource.text = "先添加衣物"
            binding.tvReasons.text = "添加几件常穿的衣服，就能根据天气自动推荐穿搭。"
            binding.tvAdvice.text = "建议先添加：一件上衣、一条裤子、一件外套和一双鞋。"
            binding.btnRecord.isEnabled = false
            binding.btnPreview.isEnabled = false
            val current = weather
            binding.tvTypePlan.isVisible = current != null
            if (current != null) {
                val plan = OutfitRecommender.typePlanOf(
                    current,
                    holidayOfWeek(),
                    prefs.bodyProfile()
                )
                binding.tvTypePlan.text = getString(R.string.type_plan_prefix) +
                        plan.joinToString("；")
            }
            return
        }

        val current = weather
        if (current == null) {
            binding.tvReasons.text = "天气数据加载中…"
            binding.btnRecord.isEnabled = false
            binding.btnPreview.isEnabled = false
            return
        }

        val holidayInfo = if (prefs.holidayEnabled) Holidays.upcoming(7)?.info else null
        val local = OutfitRecommender.recommend(
            items,
            current,
            seed,
            holidayInfo,
            prefs.bodyProfile(),
            term = SolarTerms.today(),
            avoidIds = shownIds
        )
        applySuggestion(local, "local")

        if (prefs.aiEnabled && (prefs.aiConfig().isReady || LocalLlm.isActive())) {
            val key = aiKeyOf(current, holidayInfo)
            val cached = aiSuggestion
            if (cached != null && aiKey == key) {
                applySuggestion(cached, "ai")
            } else if (aiAttemptKey != key) {
                aiAttemptKey = key
                requestAi(items, current, holidayInfo, key)
            }
        }
    }

    /** AI 结果缓存键：天气、随机种子、节日、身材与接口配置任一变化才重新请求。 */
    private fun aiKeyOf(latest: WeatherNow, holiday: HolidayInfo?): String {
        val body = prefs.bodyProfile()
        return listOf(
            seed,
            latest.updatedAt,
            latest.city,
            holiday?.name.orEmpty(),
            SolarTerms.today().name,
            body.heightCm,
            body.weightKg,
            body.age,
            body.styles.joinToString(","),
            prefs.aiChatSummary.hashCode(),
            prefs.aiBaseUrl,
            prefs.aiModel
        ).joinToString("|")
    }

    private fun applySuggestion(outfit: OutfitRecommender.Suggestion, source: String) {
        suggestion = outfit
        suggestionSource = source
        shownIds = outfit.items().map { it.id }.toSet()
        binding.outfitContainer.removeAllViews()

        val rows = listOf(
            "外套" to outfit.outer,
            "上衣" to outfit.top,
            "下装" to outfit.bottom,
            "鞋子" to outfit.shoes,
            "饰品" to outfit.accessory
        )
        val rowViews = mutableListOf<View>()
        rows.forEach { (label, item) ->
            if (item != null) rowViews.add(buildRow(label, item))
        }
        rowViews.forEach { binding.outfitContainer.addView(it) }
        Reveal.stagger(rowViews, startDelay = 30L, interval = 45L, offsetDp = 8f, duration = 220L)
        if (binding.outfitContainer.childCount == 0) {
            binding.tvReasons.text = "衣橱里缺少可搭配的单品，先去添加一些吧"
        } else {
            binding.tvReasons.text = outfit.reasons.joinToString("\n") { "· $it" }
        }
        binding.tvAdvice.text = if (outfit.highlight.isNotBlank()) {
            "${outfit.highlight}\n${outfit.advice}"
        } else {
            outfit.advice
        }
        binding.tvSource.text = if (source == "ai") {
            if (LocalLlm.isActive()) "手机端模型搭配" else "AI 搭配 · ${prefs.aiModel}"
        } else {
            "本地规则搭配"
        }
        binding.tvTypePlan.isVisible = outfit.typePlan.isNotEmpty()
        binding.tvTypePlan.text = if (outfit.typePlan.isNotEmpty()) {
            getString(R.string.type_plan_prefix) + outfit.typePlan.joinToString("；")
        } else {
            ""
        }
        binding.btnRecord.isEnabled = true
        binding.btnPreview.isEnabled = true
    }

    private fun requestAi(
        items: List<ClothingItem>,
        latest: WeatherNow,
        holiday: HolidayInfo?,
        key: String
    ) {
        val config = prefs.aiConfig()
        val term = SolarTerms.today()
        val baseline = DefaultAdvice.compose(latest, prefs.bodyProfile(), term)
        aiJob = viewLifecycleOwner.lifecycleScope.launch {
            if (_binding == null) return@launch
            binding.tvSource.text =
                if (LocalLlm.isActive()) "手机端模型计算中，首次会慢一些…" else "AI 正在搭配…"
            runCatching {
                aiService.recommend(
                    config,
                    latest,
                    holiday?.name,
                    items,
                    prefs.bodyProfile(),
                    term.name,
                    term.advice,
                    baseline = baseline,
                    memorySummary = prefs.aiChatSummary
                )
            }
                .onSuccess { ai ->
                    if (_binding == null || !isAdded) return@onSuccess
                    val byId = items.associateBy { it.id }
                    val base = suggestion ?: return@onSuccess
                    val merged = base.copy(
                        outer = ai.outerId?.let { byId[it] },
                        top = ai.topId?.let { byId[it] } ?: base.top,
                        bottom = ai.bottomId?.let { byId[it] } ?: base.bottom,
                        shoes = ai.shoesId?.let { byId[it] } ?: base.shoes,
                        accessory = ai.accessoryId?.let { byId[it] },
                        advice = ai.advice.ifBlank { base.advice },
                        highlight = ai.highlight,
                        holidayName = holiday?.name
                    )
                    aiKey = key
                    aiSuggestion = merged
                    applySuggestion(merged, "ai")
                }
                .onFailure { error ->
                    if (_binding == null || !isAdded) return@onFailure
                    if (suggestionSource != "ai") {
                        binding.tvSource.text = if (LocalLlm.isActive()) {
                            "本地模型未就绪：${error.message?.take(30) ?: "请重试"}"
                        } else {
                            "本地规则搭配 · AI 暂不可用"
                        }
                    }
                }
        }
    }

    private fun recordCurrent() {
        val outfit = suggestion ?: return
        val current = weather ?: return
        val record = OutfitRecord(
            city = current.city,
            temp = current.temp,
            feelsLike = current.feelsLike,
            weatherCode = current.code,
            outerId = outfit.outer?.id,
            topId = outfit.top?.id,
            bottomId = outfit.bottom?.id,
            shoesId = outfit.shoes?.id,
            accessoryId = outfit.accessory?.id,
            advice = outfit.advice,
            highlight = outfit.highlight,
            source = suggestionSource,
            holiday = outfit.holidayName
        )
        val added = historyRepository.addUnique(record)
        Toast.makeText(
            requireContext(),
            if (added) getString(R.string.recorded) else getString(R.string.record_duplicate),
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun openPreview() {
        val outfit = suggestion ?: return
        val intent = Intent(requireContext(), OutfitPreviewActivity::class.java).apply {
            putExtra(OutfitPreviewActivity.EXTRA_OUTER, outfit.outer?.id)
            putExtra(OutfitPreviewActivity.EXTRA_TOP, outfit.top?.id)
            putExtra(OutfitPreviewActivity.EXTRA_BOTTOM, outfit.bottom?.id)
            putExtra(OutfitPreviewActivity.EXTRA_SHOES, outfit.shoes?.id)
            putExtra(OutfitPreviewActivity.EXTRA_ACCESSORY, outfit.accessory?.id)
            putExtra(OutfitPreviewActivity.EXTRA_ADVICE, outfit.advice)
            putExtra(OutfitPreviewActivity.EXTRA_HIGHLIGHT, outfit.highlight)
            putExtra(OutfitPreviewActivity.EXTRA_HOLIDAY, outfit.holidayName)
        }
        startActivity(intent)
    }

    private fun buildRow(label: String, item: ClothingItem): View {
        val row = ItemOutfitRowBinding.inflate(layoutInflater, binding.outfitContainer, false)
        row.tvLabel.text = label
        row.tvName.text = item.name
        row.tvTags.text = if (item.tags.isEmpty()) item.category else item.tags.joinToString(" · ")
        ImageLoader.load(row.ivThumb, item.photoPath)
        row.root.setOnClickListener {
            val intent = Intent(requireContext(), AddItemActivity::class.java)
            intent.putExtra(AddItemActivity.EXTRA_ID, item.id)
            startActivity(intent)
        }
        return row.root
    }

    private fun greeting(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 5..10 -> "早上好 ☀️"
            in 11..13 -> "中午好 🌤️"
            in 14..18 -> "下午好 ☕"
            else -> "晚上好 🌙"
        }
    }
}
