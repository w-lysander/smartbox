package com.smartwardrobe.app.ui

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.smartwardrobe.app.data.DistrictDirectory
import com.smartwardrobe.app.data.CityResult
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.smartwardrobe.app.R
import com.smartwardrobe.app.BuildConfig
import com.smartwardrobe.app.WardrobeApp
import com.smartwardrobe.app.data.BodyProfile
import com.smartwardrobe.app.data.CityDirectory
import com.smartwardrobe.app.data.DailyReminder
import com.smartwardrobe.app.data.HistoryRepository
import com.smartwardrobe.app.data.IconThemes
import com.smartwardrobe.app.data.LocalLlm
import com.smartwardrobe.app.data.Prefs
import com.smartwardrobe.app.data.StyleOptions
import com.smartwardrobe.app.data.UpdateChecker
import com.smartwardrobe.app.data.UpdateInfo
import com.smartwardrobe.app.data.UsageStats
import com.smartwardrobe.app.data.UsageStatus
import com.smartwardrobe.app.data.WardrobeBackup
import com.smartwardrobe.app.data.WardrobeRepository
import com.smartwardrobe.app.data.WeatherRepository
import com.smartwardrobe.app.databinding.DialogBodyProfileBinding
import com.smartwardrobe.app.databinding.DialogCitySearchBinding
import com.smartwardrobe.app.databinding.FragmentProfileBinding
import com.smartwardrobe.app.util.LocationHelper
import com.smartwardrobe.app.widget.OutfitWidgetProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ProfileFragment : Fragment() {

    private var _binding: FragmentProfileBinding? = null
    private val binding get() = _binding!!

    private lateinit var prefs: Prefs
    private lateinit var repository: WardrobeRepository
    private val weatherRepository = WeatherRepository()
    private var searchJob: Job? = null

    private val locationPermission =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            if (result.values.any { it }) {
                requestLocation()
            } else {
                toast("未获得定位权限，可手动搜索城市")
            }
        }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) toast(getString(R.string.reminder_no_permission))
        }

    private val exportWardrobe =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            lifecycleScope.launch {
                WardrobeBackup.export(ctx, uri)
                    .onSuccess { count ->
                        toast(getString(R.string.backup_export_done, count))
                    }
                    .onFailure { error ->
                        toast(getString(R.string.backup_failed, error.message ?: "未知错误"))
                    }
            }
        }

    private val importWardrobe =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            lifecycleScope.launch {
                WardrobeBackup.import(ctx, uri)
                    .onSuccess { result ->
                        if (_binding == null) return@launch
                        bindStats()
                        toast(
                            getString(
                                R.string.backup_import_done,
                                result.added,
                                result.skipped
                            )
                        )
                    }
                    .onFailure { error ->
                        toast(getString(R.string.backup_failed, error.message ?: "未知错误"))
                    }
            }
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        prefs = Prefs(requireContext())
        repository = WardrobeRepository.get(requireContext())

        binding.tvVersion.text = when {
            BuildConfig.SEED_DEMO -> "版本 ${BuildConfig.VERSION_NAME} · 演示数据版"
            BuildConfig.FLAVOR == "official" -> "版本 ${BuildConfig.VERSION_NAME} · 正式版"
            else -> "版本 ${BuildConfig.VERSION_NAME}"
        }

        buildThemeChips()
        bindIconTheme()
        bindUiTheme()
        binding.rowIcon.setOnClickListener { showIconPicker() }
        binding.rowSkin.setOnClickListener { showSkinPicker() }
        bindWidgetRow()
        binding.switchHoliday.isChecked = prefs.holidayEnabled
        binding.switchHoliday.setOnCheckedChangeListener { _, checked ->
            prefs.holidayEnabled = checked
        }
        binding.switchReminder.isChecked = prefs.dailyReminder
        binding.switchReminder.setOnCheckedChangeListener { _, checked ->
            if (checked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    requireContext(),
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            DailyReminder.setEnabled(requireContext(), checked)
            if (checked) toast(getString(R.string.reminder_desc))
        }
        binding.btnAiConfig.setOnClickListener {
            startActivity(Intent(requireContext(), AiSettingsActivity::class.java))
        }
        binding.btnLocalModel.setOnClickListener {
            startActivity(Intent(requireContext(), LocalModelActivity::class.java))
        }

        binding.btnSearchCity.setOnClickListener { showCitySearch() }
        binding.cardCity.setOnClickListener { showCitySearch() }
        binding.btnEditBody.setOnClickListener { showBodyEditor() }
        binding.rowUsage.setOnClickListener {
            startActivity(Intent(requireContext(), StatsActivity::class.java))
        }
        binding.rowTravel.setOnClickListener {
            startActivity(Intent(requireContext(), TravelActivity::class.java))
        }
        binding.tvUpdateValue.text = getString(R.string.update_value, BuildConfig.VERSION_NAME)
        binding.rowUpdate.setOnClickListener { checkUpdate() }
        binding.rowChangelog.setOnClickListener {
            startActivity(Intent(requireContext(), ChangelogActivity::class.java))
        }
        binding.rowHelp.setOnClickListener {
            startActivity(Intent(requireContext(), HelpActivity::class.java))
        }
        binding.btnExportWardrobe.setOnClickListener {
            val name = "拾衣衣物备份_" +
                    SimpleDateFormat("yyyyMMdd", Locale.CHINA).format(Date()) + ".zip"
            exportWardrobe.launch(name)
        }
        binding.btnImportWardrobe.setOnClickListener {
            importWardrobe.launch(arrayOf("application/zip", "application/octet-stream"))
        }
        binding.btnUseLocation.setOnClickListener {
            if (LocationHelper.hasPermission(requireContext())) {
                requestLocation()
            } else {
                locationPermission.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                        Manifest.permission.ACCESS_FINE_LOCATION
                    )
                )
            }
        }

        bindCity()
        bindBody()
        bindStats()
        bindAiStatus()
        bindLocalModel()
    }

    override fun onResume() {
        super.onResume()
        if (!isHidden && _binding != null) {
            bindBody()
            bindStats()
            bindAiStatus()
            bindLocalModel()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun buildThemeChips() {
        val options = listOf(
            getString(R.string.theme_follow) to 0,
            getString(R.string.theme_light) to 1,
            getString(R.string.theme_dark) to 2
        )
        options.forEach { (label, mode) ->
            val chip = layoutInflater.inflate(R.layout.chip_choice, binding.chipTheme, false) as Chip
            chip.text = label
            chip.isChecked = prefs.themeMode == mode
            chip.setOnCheckedChangeListener { _, checked ->
                if (checked) {
                    prefs.themeMode = mode
                    AppCompatDelegate.setDefaultNightMode(WardrobeApp.nightModeFor(mode))
                }
            }
            binding.chipTheme.addView(chip)
        }
    }

    private fun bindIconTheme() {
        binding.tvIconValue.text = IconThemes.find(prefs.iconTheme).title
    }

    private fun bindUiTheme() {
        binding.tvSkinValue.text = IconThemes.find(prefs.uiTheme).title
    }

    private fun bindWidgetRow() {
        binding.tvWidgetValue.text = widgetLabel(prefs.widgetMode)
        binding.rowWidget.setOnClickListener { showWidgetPicker() }
    }

    private fun widgetLabel(mode: String): String = getString(
        when (mode) {
            "travel" -> R.string.widget_value_travel
            "diy" -> R.string.widget_value_diy
            "history" -> R.string.widget_value_history
            else -> R.string.widget_value_today
        }
    )

    private fun showWidgetPicker() {
        val modes = listOf("today", "travel", "diy", "history")
        val labels = modes.map { widgetLabel(it) }
        val current = modes.indexOf(prefs.widgetMode).coerceAtLeast(0)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.widget_picker_title)
            .setMessage(R.string.widget_picker_hint)
            .setSingleChoiceItems(labels.toTypedArray(), current) { dialog, which ->
                val mode = modes[which]
                prefs.widgetMode = mode
                bindWidgetRow()
                OutfitWidgetProvider.refresh(requireContext())
                dialog.dismiss()
                toast(getString(R.string.widget_changed, widgetLabel(mode)))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showSkinPicker() {
        val themes = IconThemes.ALL
        val current = themes.indexOfFirst { it.id == prefs.uiTheme }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.ui_theme)
            .setSingleChoiceItems(themes.map { it.title }.toTypedArray(), current) { dialog, which ->
                val theme = themes[which]
                if (prefs.uiTheme != theme.id) {
                    prefs.uiTheme = theme.id
                    bindUiTheme()
                    dialog.dismiss()
                    binding.root.post { requireActivity().recreate() }
                } else {
                    dialog.dismiss()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showIconPicker() {
        val themes = IconThemes.ALL
        val current = themes.indexOfFirst { it.id == IconThemes.find(prefs.iconTheme).id }
        val labels = themes.map { "${it.title}\n${it.note}" }.toTypedArray()
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.icon_theme)
            .setSingleChoiceItems(labels, current) { dialog, which ->
                val theme = themes[which]
                prefs.iconTheme = theme.id
                IconThemes.apply(requireContext(), theme.id)
                bindIconTheme()
                dialog.dismiss()
                toast(getString(R.string.icon_theme_changed, theme.title))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun bindAiStatus() {
        val config = prefs.aiConfig()
        val onDevice = LocalLlm.isActive()
        binding.tvAiStatus.text = when {
            onDevice -> getString(
                R.string.ai_on_device_summary,
                prefs.localModelLabel.ifBlank { "Gemma" }
            )
            config.isReady && prefs.aiEnabled -> getString(
                R.string.ai_enabled_summary,
                config.model
            )
            config.isReady -> getString(R.string.ai_configured_off)
            else -> getString(R.string.ai_not_configured)
        }
    }

    private fun bindLocalModel() {
        if (_binding == null) return
        val file = prefs.localModelPath
            .takeIf { it.isNotBlank() }
            ?.let { File(it) }
            ?.takeIf { it.exists() }
        binding.tvLocalModelStatus.text = if (file != null) {
            val label = prefs.localModelLabel.ifBlank { file.name }
            val size = Formatter.formatShortFileSize(requireContext(), file.length())
            if (prefs.onDeviceEnabled) {
                getString(R.string.local_model_active, "$label · $size")
            } else {
                getString(R.string.local_model_ready, "$label · $size")
            }
        } else {
            getString(R.string.local_model_desc)
        }
    }

    private fun bindCity() {
        binding.tvCityName.text = prefs.cityName
        binding.tvCityCoords.text = String.format(
            Locale.CHINA,
            "纬度 %.4f · 经度 %.4f",
            prefs.latitude,
            prefs.longitude
        )
    }

    private fun checkUpdate() {
        val ctx = context ?: return
        toast(getString(R.string.update_checking))
        lifecycleScope.launch {
            UpdateChecker.check()
                .onSuccess { info ->
                    if (info == null || !info.isNewerThan(BuildConfig.VERSION_NAME)) {
                        toast(getString(R.string.update_latest, BuildConfig.VERSION_NAME))
                        return@onSuccess
                    }
                    binding.tvUpdateValue.text =
                        getString(R.string.update_new_value, info.latestVersion)
                    val cached = UpdateChecker.downloadedApk(ctx, info)
                    if (cached != null) {
                        toast(getString(R.string.update_local_ready, info.latestVersion))
                        installApk(ctx, cached)
                    } else {
                        showUpdateDialog(info)
                    }
                }
                .onFailure { error ->
                    toast(
                        getString(
                            R.string.update_check_failed,
                            error.message ?: "网络异常"
                        )
                    )
                }
        }
    }

    private fun showUpdateDialog(info: UpdateInfo) {
        val ctx = context ?: return
        val message = buildString {
            append(getString(R.string.update_available, info.latestVersion))
            if (info.notes.isNotBlank()) {
                append("\n\n")
                append(info.notes.take(900))
            }
        }
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.update_title)
            .setMessage(message)
            .setNegativeButton(R.string.update_later, null)
            .setPositiveButton(R.string.update_download) { _, _ -> downloadUpdate(ctx, info) }
            .show()
    }

    private fun downloadUpdate(ctx: android.content.Context, info: UpdateInfo) {
        val cached = UpdateChecker.downloadedApk(ctx, info)
        if (cached != null) {
            toast(getString(R.string.update_local_ready, info.latestVersion))
            installApk(ctx, cached)
            return
        }
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.update_title)
            .setMessage(getString(R.string.update_downloading, 0))
            .setCancelable(false)
            .create()
        dialog.show()
        lifecycleScope.launch {
            runCatching {
                UpdateChecker.download(ctx, info.apkUrl, info.latestVersion) { percent ->
                    activity?.runOnUiThread {
                        dialog.setMessage(getString(R.string.update_downloading, percent))
                    }
                }
            }.onSuccess { file ->
                dialog.dismiss()
                installApk(ctx, file)
            }.onFailure { error ->
                dialog.dismiss()
                toast(getString(R.string.update_download_failed, error.message ?: "网络异常"))
            }
        }
    }

    private fun installApk(ctx: android.content.Context, file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !ctx.packageManager.canRequestPackageInstalls()
        ) {
            toast(getString(R.string.update_install_hint))
            runCatching {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${ctx.packageName}")
                    )
                )
            }
            return
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(intent) }
            .onFailure { toast(getString(R.string.update_open_failed)) }
    }

    private fun bindStats() {
        val all = repository.all()
        val history = HistoryRepository.get(requireContext()).all()
        val usages = UsageStats.compute(all, history)
        val idle = usages.count { it.status == UsageStatus.IDLE }
        val best = usages.firstOrNull { it.wearCount > 0 }
        binding.tvUsageSummary.text = if (all.isEmpty()) {
            getString(R.string.usage_desc)
        } else {
            getString(
                R.string.usage_summary,
                idle,
                best?.item?.name ?: getString(R.string.usage_none_yet)
            )
        }

        if (all.isEmpty()) {
            binding.tvStats.text = "衣橱还是空的"
            return
        }
        val detail = repository.countByCategory()
            .filterValues { it > 0 }
            .map { (category, count) -> "$category $count" }
            .joinToString(" · ")
        val favorite = all.count { it.favorite }
        binding.tvStats.text = "共 ${all.size} 件（收藏 $favorite）\n$detail"
    }

    private fun bindBody() {
        val body = prefs.bodyProfile()
        if (!body.isComplete) {
            binding.tvBodySummary.text = getString(R.string.body_empty)
            binding.tvBodyTags.text = getString(R.string.body_empty_hint)
            return
        }
        binding.tvBodySummary.text = String.format(
            Locale.CHINA,
            "%d cm · %.0f kg · %d 岁 · BMI %.1f（%s）",
            body.heightCm,
            body.weightKg,
            body.age,
            body.bmi,
            body.bmiLabel
        )
        val styles = if (body.styles.isEmpty()) "未选择" else body.styles.joinToString(" · ")
        binding.tvBodyTags.text = buildString {
            append("穿衣喜好：").append(styles).append("\n")
            append("版型建议：").append(body.fitHint())
            body.styleHint()?.let { append("\n风格建议：").append(it) }
        }
    }

    private fun showBodyEditor() {
        val dialogBinding = DialogBodyProfileBinding.inflate(layoutInflater)
        val body = prefs.bodyProfile()
        if (body.heightCm > 0) dialogBinding.etHeight.setText(body.heightCm.toString())
        if (body.weightKg > 0f) {
            val weightText = if (body.weightKg % 1f == 0f) {
                body.weightKg.toInt().toString()
            } else {
                String.format(Locale.CHINA, "%.1f", body.weightKg)
            }
            dialogBinding.etWeight.setText(weightText)
        }
        if (body.age > 0) dialogBinding.etAge.setText(body.age.toString())

        val chips = mutableListOf<Chip>()
        StyleOptions.ALL.forEach { style ->
            val chip = layoutInflater.inflate(
                R.layout.chip_choice,
                dialogBinding.chipStyles,
                false
            ) as Chip
            chip.text = style
            chip.isChecked = body.styles.contains(style)
            dialogBinding.chipStyles.addView(chip)
            chips.add(chip)
        }

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.body_title)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save, null)
            .create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val height = dialogBinding.etHeight.text?.toString()?.trim()?.toIntOrNull() ?: 0
            val weight = dialogBinding.etWeight.text?.toString()?.trim()?.toFloatOrNull() ?: 0f
            val age = dialogBinding.etAge.text?.toString()?.trim()?.toIntOrNull() ?: 0
            if (height !in 120..230 || weight !in 30f..200f || age !in 10..100) {
                toast(getString(R.string.body_invalid))
                return@setOnClickListener
            }
            val styles = chips.filter { it.isChecked }.map { it.text.toString() }
            prefs.saveBodyProfile(BodyProfile(height, weight, age, styles))
            bindBody()
            dialog.dismiss()
            toast(getString(R.string.body_saved))
        }
    }

    private fun showCitySearch() {
        val dialogBinding = DialogCitySearchBinding.inflate(layoutInflater)
        // 提前捕获 View 生命周期，避免弹窗关闭后仍持有已销毁的 viewLifecycleOwner
        val owner = viewLifecycleOwner
        var dialog: AlertDialog? = null

        fun applyCity(name: String, lat: Double, lon: Double) {
            if (!isAdded || _binding == null) return
            prefs.cityName = name
            prefs.latitude = lat
            prefs.longitude = lon
            bindCity()
            dialog?.dismiss()
            toast("已切换到通勤地点：$name")
            (activity as? MainActivity)?.selectTab(R.id.nav_home)
        }

        fun applyDistrict(cityName: String, district: String) {
            val row = DistrictDirectory.find(requireContext(), cityName, district) ?: return
            applyCity(row.city + row.district, row.lat, row.lon)
        }

        fun pickCity(city: CityResult) {
            if (!isAdded || _binding == null) return
            val districts = if (city.isDistrict) {
                emptyList()
            } else {
                DistrictDirectory.districtsOf(requireContext(), city.name)
            }
            if (districts.isEmpty()) {
                applyCity(city.name, city.lat, city.lon)
                return
            }
            val labels = ArrayList<String>(districts.size + 1)
            labels.add(getString(R.string.district_whole_city, city.name))
            labels.addAll(districts)
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.district_pick_title, city.name))
                .setItems(labels.toTypedArray()) { sheet, which ->
                    sheet.dismiss()
                    if (which == 0) {
                        applyCity(city.name, city.lat, city.lon)
                    } else {
                        applyDistrict(city.name, districts[which - 1])
                    }
                }
                .show()
        }

        val adapter = CityAdapter { city -> pickCity(city) }
        dialogBinding.rvCities.layoutManager = LinearLayoutManager(requireContext())
        dialogBinding.rvCities.adapter = adapter

        // 热门城市：不依赖网络，点一下就能设置地区
        CityDirectory.HOT.forEach { name ->
            val chip = layoutInflater.inflate(R.layout.chip_choice, dialogBinding.chipHotCities, false) as Chip
            chip.text = name
            chip.isCheckable = false
            chip.setOnClickListener {
                val city = CityDirectory.find(name) ?: return@setOnClickListener
                pickCity(CityResult(city.name, city.province, city.lat, city.lon))
            }
            dialogBinding.chipHotCities.addView(chip)
        }

        dialogBinding.etCity.doAfterTextChanged { text ->
            searchJob?.cancel()
            val keyword = text?.toString()?.trim().orEmpty()
            if (keyword.isEmpty()) {
                adapter.submitList(emptyList())
                dialogBinding.progressCity.isVisible = false
                dialogBinding.tvCityHint.isVisible = true
                dialogBinding.tvCityHint.text = getString(R.string.city_search_hint)
                return@doAfterTextChanged
            }
            // 先给出内置城市结果，联网结果回来后再合并
            val local = CityDirectory.search(keyword)
            adapter.submitList(local)
            dialogBinding.tvCityHint.isVisible = true
            dialogBinding.tvCityHint.text = when {
                local.isNotEmpty() -> getString(R.string.city_search_local, local.size)
                else -> getString(R.string.city_searching)
            }
            dialogBinding.progressCity.isVisible = true

            searchJob = owner.lifecycleScope.launch {
                delay(350)
                val ctx = context
                val districts = if (ctx == null) emptyList() else
                    withContext(Dispatchers.Default) { DistrictDirectory.search(ctx, keyword) }
                val result = runCatching { weatherRepository.searchCities(keyword) }
                if (!isAdded || _binding == null) return@launch
                dialogBinding.progressCity.isVisible = false
                val remote = result.getOrDefault(emptyList())
                val merged = (districts + local + remote).distinctBy {
                    "${it.name}-${"%.2f".format(it.lat)}-${"%.2f".format(it.lon)}"
                }
                adapter.submitList(merged)
                dialogBinding.tvCityHint.text = when {
                    merged.isNotEmpty() -> getString(R.string.city_search_count, merged.size)
                    result.isFailure -> getString(R.string.city_search_offline)
                    else -> getString(R.string.city_search_empty)
                }
            }
        }

        val created = MaterialAlertDialogBuilder(requireContext())
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.cancel, null)
            .create()
        created.setOnDismissListener { searchJob?.cancel() }
        created.show()
        dialog = created
    }

    private fun requestLocation() {
        toast("正在定位，请稍候…")
        val owner = viewLifecycleOwner
        LocationHelper.requestCurrent(
            requireContext(),
            onResult = { location ->
                prefs.latitude = location.latitude
                prefs.longitude = location.longitude
                owner.lifecycleScope.launch {
                    val name = runCatching {
                        weatherRepository.reverseGeocode(location.latitude, location.longitude)
                    }.getOrNull()
                    if (!isAdded || _binding == null) return@launch
                    prefs.cityName = name?.takeIf { it.isNotBlank() } ?: "当前位置"
                    bindCity()
                    toast("已使用当前位置：${prefs.cityName}")
                    (activity as? MainActivity)?.selectTab(R.id.nav_home)
                }
            },
            onError = { message -> toast(message) }
        )
    }

    private fun toast(message: String) {
        val ctx = context ?: return
        Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show()
    }
}
