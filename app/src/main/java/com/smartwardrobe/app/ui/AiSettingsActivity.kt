package com.smartwardrobe.app.ui

import com.smartwardrobe.app.data.UiSkins
import com.google.android.material.color.MaterialColors
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.smartwardrobe.app.R
import com.smartwardrobe.app.data.AiConfig
import com.smartwardrobe.app.data.AiOutfitService
import com.smartwardrobe.app.data.LocalModelFile
import com.smartwardrobe.app.data.LocalModelStore
import com.smartwardrobe.app.data.ModelProfile
import com.smartwardrobe.app.data.ModelProfiles
import com.smartwardrobe.app.data.Prefs
import com.smartwardrobe.app.data.VisionModels
import com.smartwardrobe.app.databinding.ActivityAiSettingsBinding
import kotlinx.coroutines.launch

class AiSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAiSettingsBinding
    private lateinit var prefs: Prefs
    private val service = AiOutfitService()

    private data class Preset(val name: String, val baseUrl: String, val model: String)

    private val presets = listOf(
        Preset("智谱 GLM（免费）", "https://open.bigmodel.cn/api/paas/v4", "glm-4.7-flash"),
        Preset("DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat"),
        Preset("通义千问", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus"),
        Preset("Moonshot", "https://api.moonshot.cn/v1", "moonshot-v1-8k"),
        Preset("OpenAI", "https://api.openai.com/v1", "gpt-4o-mini"),
        Preset("电脑 Ollama（备用）", "http://127.0.0.1:11434/v1", "gemma3:1b")
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        UiSkins.apply(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        UiSkins.applyBarIcons(this)
        binding = ActivityAiSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            insets
        }

        prefs = Prefs(this)
        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.switchAi.isChecked = prefs.aiEnabled
        binding.etBaseUrl.setText(prefs.aiBaseUrl)
        binding.etModel.setText(prefs.aiModel)
        binding.etApiKey.setText(prefs.aiApiKey)

        buildPresetChips()
        buildProfileChips()
        buildVisionChips()
        bindVision()
        renderLocalModels()
        binding.btnSaveProfile.setOnClickListener { saveCurrentProfile() }
        binding.btnSave.setOnClickListener { save() }
        binding.btnTest.setOnClickListener { testConnection() }
        binding.btnGetKey.setOnClickListener { openKeyPage() }
        binding.btnClearMemory.setOnClickListener { confirmClearMemory() }
        binding.btnSaveVision.setOnClickListener { saveVision() }
    }

    /** 图像识别模型：选择预设后填入地址与模型名，识别衣物照片时优先使用。 */
    private fun buildVisionChips() {
        VisionModels.PRESETS.forEach { preset ->
            val chip = layoutInflater.inflate(
                R.layout.chip_choice, binding.chipVisionPresets, false
            ) as Chip
            chip.text = preset.title
            chip.setOnCheckedChangeListener { _, checked ->
                if (checked) {
                    binding.etVisionBase.setText(preset.baseUrl)
                    binding.etVisionModel.setText(preset.model)
                    binding.tilVisionBase.error = null
                    binding.tilVisionModel.error = null
                }
            }
            binding.chipVisionPresets.addView(chip)
        }
        binding.tilVisionKey.helperText = getString(R.string.ai_vision_key_hint)
    }

    private fun bindVision() {
        binding.etVisionBase.setText(prefs.visionBaseUrl)
        binding.etVisionModel.setText(prefs.visionModel)
        binding.etVisionKey.setText(prefs.visionApiKey)
    }

    private fun saveVision() {        val base = binding.etVisionBase.text?.toString()?.trim().orEmpty()
        val model = binding.etVisionModel.text?.toString()?.trim().orEmpty()
        if (base.isBlank()) {
            binding.tilVisionBase.error = getString(R.string.ai_vision_incomplete)
            return
        }
        if (model.isBlank()) {
            binding.tilVisionModel.error = getString(R.string.ai_vision_incomplete)
            return
        }
        binding.tilVisionBase.error = null
        binding.tilVisionModel.error = null
        prefs.visionBaseUrl = base
        prefs.visionModel = model
        prefs.visionApiKey = binding.etVisionKey.text?.toString()?.trim().orEmpty()
        Toast.makeText(this, R.string.ai_vision_saved, Toast.LENGTH_SHORT).show()
    }

    /** 列出手机里已下载的模型，点一下就能设为 AI 推荐使用的本地模型。 */
    private fun renderLocalModels() {
        binding.containerLocalModels.removeAllViews()
        val models = LocalModelStore.installed(this)
        binding.tvLocalModelsEmpty.isVisible = models.isEmpty()
        models.forEach { model ->
            val active = model.file.absolutePath == prefs.localModelPath
            val row = android.widget.TextView(this).apply {
                text = if (active) {
                    "使用中 · ${model.label} · ${model.sizeText}"
                } else {
                    "${model.label} · ${model.sizeText}"
                }
                textSize = 13f
                setTextColor(
                    MaterialColors.getColor(
                        this@AiSettingsActivity,
                        if (active) R.attr.colorPrimary else R.attr.colorOnSurface,
                        0
                    )
                )
                setPadding(0, dp(9), 0, dp(9))
                setOnClickListener { chooseLocalModel(model) }
            }
            binding.containerLocalModels.addView(row)
        }
    }

    private fun chooseLocalModel(model: LocalModelFile) {
        prefs.localModelPath = model.file.absolutePath
        prefs.localModelLabel = model.label
        prefs.onDeviceEnabled = true
        prefs.aiEnabled = true
        renderLocalModels()
        Toast.makeText(
            this,
            getString(R.string.ai_local_model_selected, model.label),
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun confirmClearMemory() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.ai_clear_memory)
            .setMessage(R.string.ai_clear_memory_confirm)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.clear) { _, _ ->
                prefs.aiChatSummary = ""
                prefs.aiChatHistory = ""
                Toast.makeText(this, R.string.ai_clear_memory_done, Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    /** 已保存的模型配置：点击即切换，长按删除。 */
    private fun buildProfileChips() {
        binding.chipProfiles.removeAllViews()
        val profiles = ModelProfiles.load(prefs)
        binding.tvProfilesEmpty.isVisible = profiles.isEmpty()
        profiles.forEach { profile ->
            val chip = layoutInflater.inflate(R.layout.chip_choice, binding.chipProfiles, false) as Chip
            chip.text = profile.name
            chip.isChecked = ModelProfiles.isActive(prefs, profile)
            chip.setOnClickListener {
                ModelProfiles.apply(prefs, profile)
                binding.etBaseUrl.setText(profile.baseUrl)
                binding.etModel.setText(profile.model)
                binding.etApiKey.setText(profile.apiKey)
                binding.tilBaseUrl.error = null
                binding.tilModel.error = null
                binding.tilApiKey.error = null
                Toast.makeText(
                    this,
                    getString(R.string.ai_profile_switched, profile.name),
                    Toast.LENGTH_SHORT
                ).show()
            }
            chip.setOnLongClickListener {
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.ai_profile_delete)
                    .setMessage(profile.name)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.delete) { _, _ ->
                        ModelProfiles.remove(prefs, profile.id)
                        buildProfileChips()
                    }
                    .show()
                true
            }
            binding.chipProfiles.addView(chip)
        }
    }

    private fun saveCurrentProfile() {
        val config = currentConfig()
        if (!config.isReady) {
            Toast.makeText(this, R.string.ai_profile_incomplete, Toast.LENGTH_SHORT).show()
            return
        }
        ModelProfiles.upsert(
            prefs,
            ModelProfile(
                name = config.model,
                baseUrl = config.baseUrl,
                model = config.model,
                apiKey = config.apiKey
            )
        )
        buildProfileChips()
        Toast.makeText(this, R.string.ai_profile_saved, Toast.LENGTH_SHORT).show()
    }

    private fun buildPresetChips() {
        presets.forEach { preset ->
            val chip = layoutInflater.inflate(R.layout.chip_choice, binding.chipPresets, false) as Chip
            chip.text = preset.name
            chip.setOnCheckedChangeListener { _, checked ->
                if (checked) {
                    binding.etBaseUrl.setText(preset.baseUrl)
                    binding.etModel.setText(preset.model)
                    binding.tilBaseUrl.error = null
                    binding.tilModel.error = null
                    if (preset.baseUrl.contains("127.0.0.1") || preset.baseUrl.contains(":11434")) {
                        // 本地 Ollama 不校验 Key，填 local 占位即可
                        if (binding.etApiKey.text.isNullOrBlank()) {
                            binding.etApiKey.setText("local")
                        }
                        binding.tilApiKey.error = null
                    }
                }
            }
            binding.chipPresets.addView(chip)
        }
        binding.tilApiKey.helperText = getString(R.string.ai_free_key_hint)
    }

    private fun openKeyPage() {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://open.bigmodel.cn/")))
        }.onFailure {
            Toast.makeText(this, "未找到可用浏览器，请访问 open.bigmodel.cn", Toast.LENGTH_SHORT).show()
        }
    }

    private fun currentConfig(): AiConfig = AiConfig(
        baseUrl = binding.etBaseUrl.text?.toString()?.trim().orEmpty(),
        apiKey = binding.etApiKey.text?.toString()?.trim().orEmpty(),
        model = binding.etModel.text?.toString()?.trim().orEmpty()
    )

    private fun save() {
        val config = currentConfig()
        if (binding.switchAi.isChecked) {
            if (!config.baseUrl.startsWith("http")) {
                binding.tilBaseUrl.error = "请填写以 http 开头的接口地址"
                return
            }
            binding.tilBaseUrl.error = null
            if (config.model.isBlank()) {
                binding.tilModel.error = "请填写模型名称"
                return
            }
            binding.tilModel.error = null
            if (config.apiKey.isBlank()) {
                binding.tilApiKey.error = "请填写 API Key"
                return
            }
            binding.tilApiKey.error = null
        }

        prefs.aiBaseUrl = config.baseUrl.ifBlank { "https://open.bigmodel.cn/api/paas/v4" }
        prefs.aiModel = config.model.ifBlank { "glm-4.7-flash" }
        prefs.aiApiKey = config.apiKey
        prefs.aiEnabled = binding.switchAi.isChecked
        Toast.makeText(this, getString(R.string.ai_saved), Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun testConnection() {
        val config = currentConfig()
        binding.tvTestStatus.isVisible = true
        if (!config.isReady) {
            binding.tvTestStatus.setTextColor(ContextCompat.getColor(this, R.color.danger))
            binding.tvTestStatus.text = "请先填写接口地址、模型和 API Key"
            return
        }
        binding.btnTest.isEnabled = false
        binding.tvTestStatus.setTextColor(MaterialColors.getColor(this, R.attr.colorOnSurfaceVariant, 0))
        binding.tvTestStatus.text = getString(R.string.ai_testing)

        lifecycleScope.launch {
            runCatching { service.test(config) }
                .onSuccess { reply ->
                    binding.tvTestStatus.setTextColor(MaterialColors.getColor(this@AiSettingsActivity, R.attr.colorSecondary, 0))
                    binding.tvTestStatus.text = "连接成功 · 模型回复：$reply"
                }
                .onFailure { error ->
                    binding.tvTestStatus.setTextColor(ContextCompat.getColor(this@AiSettingsActivity, R.color.danger))
                    binding.tvTestStatus.text = "连接失败：${error.message ?: "未知错误"}"
                }
            binding.btnTest.isEnabled = true
        }
    }
}
