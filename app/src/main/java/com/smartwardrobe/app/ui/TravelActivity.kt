package com.smartwardrobe.app.ui

import com.smartwardrobe.app.data.UiSkins
import com.google.android.material.color.MaterialColors
import android.app.DatePickerDialog
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.smartwardrobe.app.R
import com.smartwardrobe.app.data.DailyForecast
import com.smartwardrobe.app.data.Prefs
import com.smartwardrobe.app.data.TravelPlan
import com.smartwardrobe.app.data.TravelPlans
import com.smartwardrobe.app.data.WardrobeRepository
import com.smartwardrobe.app.data.WeatherCodes
import com.smartwardrobe.app.data.WeatherRepository
import com.smartwardrobe.app.databinding.ActivityTravelBinding
import com.smartwardrobe.app.recommend.OutfitRecommender
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 旅行计划与未来穿搭：选择目的地、出发日期与天数，
 * 用未来 16 天预报逐日给出穿什么、要不要带伞。
 */
class TravelActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTravelBinding
    private lateinit var prefs: Prefs
    private val weatherRepository = WeatherRepository()

    private var cityName = ""
    private var lat = 0.0
    private var lon = 0.0
    private var startDate = ""
    private var days = 3
    private var plans: List<TravelPlan> = emptyList()
    private var selectedPlanId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        UiSkins.apply(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        UiSkins.applyBarIcons(this)
        binding = ActivityTravelBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        prefs = Prefs(this)
        binding.toolbar.setNavigationOnClickListener { finish() }

        cityName = prefs.cityName
        lat = prefs.latitude
        lon = prefs.longitude
        startDate = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())
        bindNewPlan()

        binding.btnPickCity.setOnClickListener { pickCity() }
        binding.btnPickDate.setOnClickListener { pickDate() }
        binding.btnPickDays.setOnClickListener { pickDays() }
        binding.btnSavePlan.setOnClickListener { savePlan() }

        refreshPlans(selectFirst = true)
    }

    private fun bindNewPlan() {
        binding.tvPlanCity.text = cityName
        binding.tvPlanDate.text = startDate
        binding.tvPlanDays.text = getString(R.string.travel_days_value, days)
    }

    private fun pickCity() {
        val input = EditText(this).apply {
            hint = getString(R.string.travel_city_hint)
            inputType = InputType.TYPE_CLASS_TEXT
            setText(cityName)
            setSelection(text.length)
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.travel_pick_city)
            .setView(input)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.search, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val keyword = input.text?.toString()?.trim().orEmpty()
                if (keyword.isBlank()) return@setOnClickListener
                lifecycleScope.launch {
                    val results = runCatching {
                        weatherRepository.searchCities(keyword)
                    }.getOrDefault(emptyList())
                    if (results.isEmpty()) {
                        toast(getString(R.string.travel_city_not_found))
                        return@launch
                    }
                    val labels = results.map {
                        if (it.region.isBlank()) it.name else "${it.name} · ${it.region}"
                    }.toTypedArray()
                    MaterialAlertDialogBuilder(this@TravelActivity)
                        .setTitle(R.string.travel_pick_city)
                        .setItems(labels) { _, which ->
                            val city = results[which]
                            cityName = city.name
                            lat = city.lat
                            lon = city.lon
                            bindNewPlan()
                            dialog.dismiss()
                        }
                        .show()
                }
            }
        }
        dialog.show()
    }

    private fun pickDate() {
        val calendar = Calendar.getInstance()
        runCatching {
            val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).parse(startDate)
            if (parsed != null) calendar.time = parsed
        }
        DatePickerDialog(
            this,
            { _, year, month, day ->
                startDate = String.format(Locale.CHINA, "%04d-%02d-%02d", year, month + 1, day)
                bindNewPlan()
            },
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    private fun pickDays() {
        val options = arrayOf("1 天", "2 天", "3 天", "4 天", "5 天", "7 天", "10 天")
        val values = intArrayOf(1, 2, 3, 4, 5, 7, 10)
        val checked = values.indexOf(days).coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.travel_days)
            .setSingleChoiceItems(options, checked) { dialog, which ->
                days = values[which]
                bindNewPlan()
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun savePlan() {
        if (cityName.isBlank()) {
            toast(getString(R.string.travel_city_missing))
            return
        }
        val plan = TravelPlan(
            city = cityName,
            lat = lat,
            lon = lon,
            startDate = startDate,
            days = days
        )
        plans = TravelPlans.upsert(prefs, plan)
        refreshPlans(selectFirst = false)
        selectPlan(plan)
        toast(getString(R.string.travel_saved))
    }

    private fun refreshPlans(selectFirst: Boolean) {
        plans = TravelPlans.load(prefs)
        binding.containerPlans.removeAllViews()
        binding.tvPlansEmpty.isVisible = plans.isEmpty()
        plans.forEach { plan ->
            val row = TextView(this).apply {
                text = getString(R.string.travel_plan_row, plan.city, plan.startDate, plan.days)
                textSize = 13f
                setPadding(0, dp(8), 0, dp(8))
                setTextColor(
                    MaterialColors.getColor(
                        this@TravelActivity,
                        if (plan.id == selectedPlanId) R.attr.colorPrimary else R.attr.colorOnSurface,
                        0
                    )
                )
                setOnClickListener { selectPlan(plan) }
                setOnLongClickListener {
                    confirmDeletePlan(plan)
                    true
                }
            }
            binding.containerPlans.addView(row)
        }
        if (selectFirst && plans.isNotEmpty() && selectedPlanId == null) {
            selectPlan(plans.first())
        }
    }

    private fun confirmDeletePlan(plan: TravelPlan) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.travel_delete)
            .setMessage(getString(R.string.travel_plan_row, plan.city, plan.startDate, plan.days))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                plans = TravelPlans.remove(prefs, plan.id)
                if (selectedPlanId == plan.id) {
                    selectedPlanId = null
                    binding.containerForecast.removeAllViews()
                    binding.tvForecastHint.text = getString(R.string.travel_forecast_hint)
                }
                refreshPlans(selectFirst = true)
            }
            .show()
    }

    private fun selectPlan(plan: TravelPlan) {
        selectedPlanId = plan.id
        refreshPlanStyles()
        binding.tvForecastHint.text = getString(
            R.string.travel_forecast_for,
            plan.city,
            plan.startDate,
            plan.days
        )
        binding.containerForecast.removeAllViews()

        lifecycleScope.launch {
            val forecast = runCatching {
                weatherRepository.forecast(plan.lat, plan.lon, 16)
            }.getOrDefault(emptyList())
            if (selectedPlanId != plan.id) return@launch
            renderForecast(plan, forecast)
        }
    }

    private fun refreshPlanStyles() {
        val colorActive = MaterialColors.getColor(this, R.attr.colorPrimary, 0)
        val colorNormal = MaterialColors.getColor(this, R.attr.colorOnSurface, 0)
        for (index in 0 until binding.containerPlans.childCount) {
            val row = binding.containerPlans.getChildAt(index) as? TextView ?: continue
            val plan = plans.getOrNull(index) ?: continue
            row.setTextColor(if (plan.id == selectedPlanId) colorActive else colorNormal)
        }
    }

    private fun renderForecast(plan: TravelPlan, forecast: List<DailyForecast>) {
        binding.containerForecast.removeAllViews()
        val selectedDays = forecast.filter { it.date >= plan.startDate }.take(plan.days)
        if (selectedDays.isEmpty()) {
            addPlainText(getString(R.string.travel_forecast_empty))
            return
        }
        val items = WardrobeRepository.get(this).all()
        val body = prefs.bodyProfile()
        selectedDays.forEach { day ->
            addDayCard(plan, day, items, body)
        }
    }

    private fun addDayCard(
        plan: TravelPlan,
        day: DailyForecast,
        items: List<com.smartwardrobe.app.model.ClothingItem>,
        body: com.smartwardrobe.app.data.BodyProfile
    ) {
        val card = MaterialCardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
            radius = dp(16).toFloat()
            strokeWidth = dp(1)
            cardElevation = 0f
            setStrokeColor(MaterialColors.getColor(this@TravelActivity, R.attr.colorOutlineVariant, 0))
            setCardBackgroundColor(MaterialColors.getColor(this@TravelActivity, R.attr.colorSurface, 0))
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }

        val title = TextView(this).apply {
            text = getString(
                R.string.travel_day_title,
                day.date,
                WeatherCodes.emoji(day.code),
                WeatherCodes.describe(day.code),
                day.tMin.roundToInt(),
                day.tMax.roundToInt()
            )
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(MaterialColors.getColor(this@TravelActivity, R.attr.colorOnSurface, 0))
        }
        val umbrella = day.rainProb >= 40 || WeatherCodes.isRainy(day.code)
        val weatherLine = TextView(this).apply {
            text = getString(
                if (umbrella) R.string.travel_day_rain else R.string.travel_day_dry,
                day.rainProb
            )
            textSize = 11f
            setTextColor(
                MaterialColors.getColor(this@TravelActivity, R.attr.colorOnSurfaceVariant, 0)
            )
            setPadding(0, dp(3), 0, 0)
        }

        val weather = day.asWeather(plan.city)
        val suggestion = OutfitRecommender.recommend(
            items = items,
            weather = weather,
            seed = day.date.hashCode().toLong(),
            body = body
        )
        val outfit = TextView(this).apply {
            val names = suggestion.items().joinToString(" + ") { it.name }
            text = getString(
                R.string.travel_day_outfit,
                names.ifBlank { suggestion.typePlan.take(3).joinToString("；") }
            )
            textSize = 12f
            setTextColor(MaterialColors.getColor(this@TravelActivity, R.attr.colorOnSurfaceVariant, 0))
            setPadding(0, dp(6), 0, 0)
            setLineSpacing(dp(2).toFloat(), 1f)
        }

        content.addView(title)
        content.addView(weatherLine)
        content.addView(outfit)
        card.addView(content)
        binding.containerForecast.addView(card)
    }

    private fun addPlainText(message: String) {
        val text = TextView(this).apply {
            text = message
            textSize = 12f
            setTextColor(MaterialColors.getColor(this@TravelActivity, R.attr.colorOutline, 0))
            setPadding(0, dp(8), 0, dp(4))
        }
        binding.containerForecast.addView(text)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
