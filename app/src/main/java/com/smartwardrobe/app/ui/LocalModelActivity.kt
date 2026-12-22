package com.smartwardrobe.app.ui

import com.smartwardrobe.app.data.UiSkins
import com.google.android.material.color.MaterialColors
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.text.format.Formatter
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.smartwardrobe.app.R
import com.smartwardrobe.app.data.AiConfig
import com.smartwardrobe.app.data.AiOutfitService
import com.smartwardrobe.app.data.LocalLlm
import com.smartwardrobe.app.data.LocalModelFile
import com.smartwardrobe.app.data.LocalModelStore
import com.smartwardrobe.app.data.LocalModels
import com.smartwardrobe.app.data.Prefs
import com.smartwardrobe.app.data.TokenSink
import com.smartwardrobe.app.databinding.ActivityLocalModelBinding
import com.smartwardrobe.app.databinding.ItemLocalModelBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * 本地 Gemma 模型中心：国内镜像下载、进度管理、删除，
 * 以及一键把 AI 推荐与衣物识别切换到本地推理服务。
 */
class LocalModelActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLocalModelBinding
    private lateinit var prefs: Prefs
    private val service = AiOutfitService()

    private var selectedPreset = 0
    private var downloadJob: Job? = null
    private var downloading = false
    private var syncingSwitch = false
    private val presetBindings = mutableListOf<ItemLocalModelBinding>()

    override fun onCreate(savedInstanceState: Bundle?) {
        UiSkins.apply(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        UiSkins.applyBarIcons(this)
        binding = ActivityLocalModelBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        prefs = Prefs(this)
        binding.toolbar.setNavigationOnClickListener { finish() }

        buildPresets()
        binding.etServiceUrl.setText(prefs.localServiceUrl)
        binding.etServiceModel.setText(prefs.localServiceModel)
        binding.etCustomRepo.setText(prefs.customModelRepo)
        binding.etCustomFile.setText(prefs.customModelFile)
        updateCustomUrlPreview()
        binding.etCustomRepo.doAfterTextChanged { updateCustomUrlPreview() }
        binding.etCustomFile.doAfterTextChanged { updateCustomUrlPreview() }

        binding.btnDownload.setOnClickListener {
            if (downloading) downloadJob?.cancel() else startDownload()
        }
        binding.btnDelete.setOnClickListener { deleteModel() }
        binding.btnApply.setOnClickListener { applyLocalService() }
        binding.btnTestLocal.setOnClickListener { testLocalService() }
        binding.btnCopyUrl.setOnClickListener { copyDownloadUrl() }
        binding.btnVisionConfig.setOnClickListener {
            startActivity(Intent(this, AiSettingsActivity::class.java))
        }

        binding.switchOnDevice.isChecked = prefs.onDeviceEnabled
        binding.switchOnDevice.isEnabled = LocalLlm.supported
        attachOnDeviceSwitch()
        if (!LocalLlm.supported) {
            binding.switchOnDevice.isChecked = false
            binding.tvOnDeviceMemory.text = getString(R.string.on_device_unsupported)
        }
        binding.btnOnDeviceLoad.setOnClickListener { loadModel() }
        binding.btnOnDeviceUnload.setOnClickListener { unloadModel() }
        binding.btnOnDeviceTest.setOnClickListener { testOnDevice() }

        binding.switchSpeedMode.isChecked = prefs.localSpeedMode
        binding.switchSpeedMode.isEnabled = LocalLlm.supported
        binding.switchSpeedMode.setOnCheckedChangeListener { _, checked ->
            prefs.localSpeedMode = checked
            toast(getString(R.string.on_device_speed_changed))
        }

        renderModelState()
        renderInstalledModels()
    }

    /** 列出手机里已下载的全部模型，点击切换当前加载的模型，长按删除。 */
    private fun renderInstalledModels() {
        binding.containerInstalledModels.removeAllViews()
        val models = LocalModelStore.installed(this)
        binding.tvInstalledEmpty.isVisible = models.isEmpty()
        val activePath = prefs.localModelPath
        models.forEach { model ->
            val row = TextView(this).apply {
                val active = model.file.absolutePath == activePath
                text = buildString {
                    if (active) append("使用中 · ")
                    append(model.label)
                    append(" · ")
                    append(model.sizeText)
                }
                textSize = 13f
                setTextColor(
                    MaterialColors.getColor(
                        this@LocalModelActivity,
                        if (active) R.attr.colorPrimary else R.attr.colorOnSurface,
                        0
                    )
                )
                setPadding(0, dp(9), 0, dp(9))
                setOnClickListener { switchModel(model) }
                setOnLongClickListener {
                    confirmDeleteModel(model)
                    true
                }
            }
            binding.containerInstalledModels.addView(row)
        }
    }

    private fun switchModel(model: LocalModelFile) {
        if (model.file.absolutePath == prefs.localModelPath) return
        prefs.localModelPath = model.file.absolutePath
        prefs.localModelLabel = model.label
        prefs.onDeviceEnabled = true
        prefs.aiEnabled = true
        if (LocalLlm.isLoaded) {
            // 旧模型正占着内存，先卸载再让用户加载新模型，避免两个模型同时驻留
            lifecycleScope.launch {
                withContext(Dispatchers.IO) { LocalLlm.unload() }
                renderModelState()
                renderInstalledModels()
                toast(getString(R.string.installed_models_switched_reload, model.label))
            }
            return
        }
        renderModelState()
        renderInstalledModels()
        toast(getString(R.string.installed_models_switched, model.label))
    }

    private fun confirmDeleteModel(model: LocalModelFile) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.installed_models_delete)
            .setMessage(model.label)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                if (LocalLlm.isLoaded && prefs.localModelPath == model.file.absolutePath) {
                    unloadModel()
                }
                LocalModelStore.delete(this, model.file)
                if (prefs.localModelPath == model.file.absolutePath) {
                    prefs.localModelPath = ""
                    prefs.localModelLabel = ""
                }
                renderModelState()
                renderInstalledModels()
            }
            .show()
    }

    override fun onDestroy() {
        downloadJob?.cancel()
        super.onDestroy()
    }

    private fun attachOnDeviceSwitch() {
        binding.switchOnDevice.setOnCheckedChangeListener { _, checked ->
            if (syncingSwitch) return@setOnCheckedChangeListener
            if (!binding.switchOnDevice.isEnabled) return@setOnCheckedChangeListener
            if (!checked) {
                prefs.onDeviceEnabled = false
                toast(getString(R.string.on_device_disabled))
                renderOnDevice()
                return@setOnCheckedChangeListener
            }
            if (currentModelFile() == null) {
                toast(getString(R.string.on_device_need_model))
                binding.switchOnDevice.isChecked = false
                return@setOnCheckedChangeListener
            }
            prefs.onDeviceEnabled = true
            prefs.aiEnabled = true
            toast(getString(R.string.on_device_enabled))
            renderOnDevice()
        }
    }

    private fun currentModelFile(): File? {
        val path = prefs.localModelPath
        if (path.isBlank()) return null
        return File(path).takeIf { it.exists() && it.length() > 0 }
    }

    private fun loadModel() {
        val file = currentModelFile()
        if (file == null) {
            toast(getString(R.string.on_device_need_model))
            return
        }
        setLoadingModel(true)
        lifecycleScope.launch {
            val result = LocalLlm.ensureLoaded(this@LocalModelActivity)
            if (isFinishing) return@launch
            setLoadingModel(false)
            result.onSuccess {
                prefs.onDeviceEnabled = true
                prefs.aiEnabled = true
                binding.switchOnDevice.isChecked = true
            }.onFailure { error ->
                toast(getString(R.string.on_device_test_fail, error.message ?: "加载失败"))
            }
            renderOnDevice()
        }
    }

    private fun unloadModel() {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { LocalLlm.unload() }
            if (!isFinishing) renderOnDevice()
        }
    }

    private fun setLoadingModel(loading: Boolean) {
        binding.progressOnDevice.isVisible = loading
        binding.btnOnDeviceLoad.isEnabled = !loading
        binding.btnOnDeviceTest.isEnabled = !loading
        binding.btnOnDeviceUnload.isEnabled = !loading
        if (loading) binding.tvOnDeviceState.text = getString(R.string.on_device_loading)
    }

    private fun testOnDevice() {
        val status = binding.tvOnDeviceTest
        status.isVisible = true
        status.setTextColor(MaterialColors.getColor(this, R.attr.colorOnSurfaceVariant, 0))
        status.text = getString(R.string.on_device_testing)
        binding.btnOnDeviceTest.isEnabled = false
        lifecycleScope.launch {
            val result = LocalLlm.ensureLoaded(this@LocalModelActivity)
            if (isFinishing) return@launch
            if (result.isFailure) {
                status.setTextColor(ContextCompat.getColor(this@LocalModelActivity, R.color.danger))
                status.text = getString(
                    R.string.on_device_test_fail,
                    result.exceptionOrNull()?.message ?: "加载失败"
                )
                binding.btnOnDeviceTest.isEnabled = true
                renderOnDevice()
                return@launch
            }
            if (isFinishing) return@launch
            renderOnDevice()
            val builder = StringBuilder()
            val outcome = runCatching {
                LocalLlm.generate(
                    system = "你是简洁的中文穿搭助手。",
                    user = "用一句话说明：冬天通勤穿什么最保暖。",
                    maxTokens = 80,
                    temperature = 0.6f,
                    sink = TokenSink { piece ->
                        runOnUiThread {
                            if (isFinishing) return@runOnUiThread
                            builder.append(piece)
                            status.text = getString(
                                R.string.on_device_test_ok,
                                builder.toString().trim()
                            )
                        }
                    }
                )
            }
            if (isFinishing) return@launch
            outcome.onSuccess { text ->
                status.setTextColor(MaterialColors.getColor(this@LocalModelActivity, R.attr.colorSecondary, 0))
                status.text = getString(R.string.on_device_test_ok, text.trim())
                if (!prefs.onDeviceEnabled) {
                    prefs.onDeviceEnabled = true
                    binding.switchOnDevice.isChecked = true
                }
            }.onFailure { error ->
                status.setTextColor(ContextCompat.getColor(this@LocalModelActivity, R.color.danger))
                status.text = getString(
                    R.string.on_device_test_fail,
                    error.message ?: "未知错误"
                )
            }
            binding.btnOnDeviceTest.isEnabled = true
            renderOnDevice()
        }
    }

    private fun renderOnDevice() {
        val file = currentModelFile()
        binding.btnOnDeviceUnload.isVisible = LocalLlm.isLoaded
        binding.btnOnDeviceLoad.isVisible = !LocalLlm.isLoaded
        binding.switchOnDevice.isEnabled = LocalLlm.supported && file != null
        if (prefs.onDeviceEnabled != binding.switchOnDevice.isChecked) {
            syncingSwitch = true
            binding.switchOnDevice.isChecked = prefs.onDeviceEnabled
            syncingSwitch = false
        }
        binding.tvOnDeviceState.text = if (!LocalLlm.supported) {
            getString(R.string.on_device_unsupported)
        } else if (LocalLlm.isLoaded) {
            getString(R.string.on_device_loaded, 2048)
        } else if (file != null && prefs.onDeviceEnabled) {
            getString(R.string.on_device_idle_auto)
        } else {
            getString(R.string.on_device_idle)
        }
        if (LocalLlm.supported) {
            binding.tvOnDeviceMemory.text = if (file != null) {
                getString(
                    R.string.on_device_memory_hint,
                    Formatter.formatShortFileSize(this, file.length())
                )
            } else {
                getString(R.string.on_device_need_model)
            }
        }
    }

    private fun buildPresets() {
        LocalModels.PRESETS.forEachIndexed { index, preset ->
            val item = ItemLocalModelBinding.inflate(
                layoutInflater, binding.presetContainer, false
            )
            item.tvTitle.text = preset.title
            item.tvNote.text = preset.note
            item.tvSize.text = preset.sizeText
            item.root.setOnClickListener {
                if (downloading) return@setOnClickListener
                selectedPreset = index
                binding.etCustomRepo.setText("")
                binding.etCustomFile.setText("")
                updateCustomUrlPreview()
                applyPresetStyles()
            }
            binding.presetContainer.addView(item.root)
            presetBindings.add(item)
        }
        applyPresetStyles()
    }

    private fun applyPresetStyles() {
        val primary = MaterialColors.getColor(this, R.attr.colorPrimary, 0)
        val divider = MaterialColors.getColor(this, R.attr.colorOutlineVariant, 0)
        val surface = MaterialColors.getColor(this, R.attr.colorSurface, 0)
        val selectedBg = MaterialColors.getColor(this, R.attr.colorPrimaryContainer, 0)
        presetBindings.forEachIndexed { index, item ->
            val checked = index == selectedPreset
            item.root.strokeWidth = dp(if (checked) 2 else 1)
            item.root.strokeColor = if (checked) primary else divider
            item.root.setCardBackgroundColor(if (checked) selectedBg else surface)
        }
    }

    private fun downloadUrl(): String {
        val repo = binding.etCustomRepo.text?.toString()?.trim().orEmpty()
        val file = binding.etCustomFile.text?.toString()?.trim().orEmpty()
        if (repo.isNotBlank()) return LocalModels.hfMirrorUrl(repo, file)
        if (file.isNotBlank()) return LocalModels.hfMirrorUrl(repoOfPreset(), file)
        return LocalModels.PRESETS[selectedPreset].url
    }

    /** 预设对应的 HuggingFace 仓库 id，用户只改文件名时用它拼地址。 */
    private fun repoOfPreset(): String =
        LocalModels.PRESETS[selectedPreset].repo.ifBlank { "unsloth/gemma-3-1b-it-GGUF" }

    private fun updateCustomUrlPreview() {
        val repo = binding.etCustomRepo.text?.toString()?.trim().orEmpty()
        val file = binding.etCustomFile.text?.toString()?.trim().orEmpty()
        if (repo.isBlank() && file.isBlank()) {
            binding.tvCustomUrl.isVisible = false
            return
        }
        binding.tvCustomUrl.isVisible = true
        binding.tvCustomUrl.text = getString(R.string.local_model_custom_preview, downloadUrl())
    }

    private fun startDownload() {
        val url = downloadUrl()
        val fileName = LocalModels.fileNameOf(url)
        if (!fileName.endsWith(".gguf", ignoreCase = true)) {
            toast(getString(R.string.local_model_bad_url))
            return
        }
        val dir = File(filesDir, "models")
        if (!dir.exists()) dir.mkdirs()
        val target = File(dir, fileName)
        val temp = File(dir, "$fileName.part")
        temp.delete()

        downloadJob = lifecycleScope.launch {
            setDownloading(true)
            try {
                withContext(Dispatchers.IO) { downloadTo(url, temp) }
                if (!temp.exists() || temp.length() == 0L) throw IOException("下载内容为空")
                target.delete()
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                }
                prefs.localModelPath = target.absolutePath
                // 下载完直接启用端侧模型与 AI 推荐，避免用户以为“已配置却仍提示 AI 不可用”
                prefs.onDeviceEnabled = true
                prefs.aiEnabled = true
                val repo = binding.etCustomRepo.text?.toString()?.trim().orEmpty()
                prefs.localModelLabel = if (repo.isNotBlank()) {
                    fileName
                } else {
                    LocalModels.PRESETS.getOrNull(selectedPreset)?.title ?: fileName
                }
                prefs.customModelRepo = repo
                prefs.customModelFile = binding.etCustomFile.text?.toString()?.trim().orEmpty()
                toast(getString(R.string.local_model_done))
            } catch (e: CancellationException) {
                toast(getString(R.string.local_model_cancelled))
            } catch (e: Exception) {
                toast(getString(R.string.local_model_download_failed, e.message ?: "网络异常"))
            } finally {
                temp.delete()
                setDownloading(false)
                renderModelState()
            }
        }
    }

    private suspend fun downloadTo(url: String, temp: File) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Shiyi/1.6 (Android)")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            val total = connection.contentLengthLong
            var done = 0L
            var lastPercent = -1
            var lastBucket = -1L
            connection.inputStream.use { input ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (!currentCoroutineContext().isActive) throw CancellationException("已取消")
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (total > 0) {
                            val percent = (done * 100 / total).toInt()
                            if (percent != lastPercent) {
                                lastPercent = percent
                                withContext(Dispatchers.Main) {
                                    binding.progressDownload.progress = percent
                                    binding.tvDownloadStatus.text =
                                        getString(R.string.local_model_downloading, percent)
                                }
                            }
                        } else {
                            val bucket = done / (4L * 1024 * 1024)
                            if (bucket != lastBucket) {
                                lastBucket = bucket
                                val size = Formatter.formatShortFileSize(
                                    this@LocalModelActivity, done
                                )
                                withContext(Dispatchers.Main) {
                                    binding.tvDownloadStatus.text =
                                        getString(R.string.local_model_downloading_size, size)
                                }
                            }
                        }
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun setDownloading(value: Boolean) {
        downloading = value
        binding.progressDownload.isVisible = value
        if (value) {
            binding.progressDownload.progress = 0
            binding.tvDownloadStatus.text = getString(R.string.local_model_downloading, 0)
            binding.btnDownload.text = getString(R.string.local_model_cancel)
            binding.btnDelete.isEnabled = false
        } else {
            binding.btnDelete.isEnabled = true
        }
    }

    private fun renderModelState() {
        val file = prefs.localModelPath
            .takeIf { it.isNotBlank() }
            ?.let { File(it) }
            ?.takeIf { it.exists() }
        if (downloading) return
        binding.progressDownload.isVisible = false
        binding.btnDelete.isVisible = file != null
        // 按当前选中的下载目标判断，已存在才是“重新下载”，否则是“下载并添加”
        val targetName = runCatching { LocalModels.fileNameOf(downloadUrl()) }.getOrDefault("")
        val target = targetName.takeIf { it.isNotBlank() }
            ?.let { File(File(filesDir, "models"), it) }
        val targetExists = target != null && target.exists() && target.length() > 0
        binding.btnDownload.text = getString(
            if (targetExists) R.string.local_model_redownload else R.string.local_model_download_add
        )
        binding.tvDownloadStatus.text = if (file != null) {
            val size = Formatter.formatShortFileSize(this, file.length())
            getString(R.string.local_model_downloaded, "${file.name} · $size")
        } else {
            getString(R.string.local_model_not_downloaded)
        }
        renderOnDevice()
        renderInstalledModels()
    }

    private fun copyDownloadUrl() {
        val clipboard = getSystemService(ClipboardManager::class.java) ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText("gemma-model-url", downloadUrl()))
        toast(getString(R.string.local_model_url_copied))
    }

    private fun deleteModel() {
        prefs.onDeviceEnabled = false
        binding.switchOnDevice.setOnCheckedChangeListener(null)
        binding.switchOnDevice.isChecked = false
        attachOnDeviceSwitch()
        val path = prefs.localModelPath
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                LocalLlm.unload()
                if (path.isNotBlank()) File(path).delete()
            }
            prefs.localModelPath = ""
            prefs.localModelLabel = ""
            toast(getString(R.string.local_model_delete_done))
            renderModelState()
        }
    }

    private fun applyLocalService() {
        val config = serviceConfigOrNull() ?: return
        prefs.localServiceUrl = config.baseUrl
        prefs.localServiceModel = config.model
        prefs.aiBaseUrl = config.baseUrl
        prefs.aiModel = config.model
        prefs.aiApiKey = "local"
        prefs.aiEnabled = true
        prefs.onDeviceEnabled = false
        binding.switchOnDevice.isChecked = false
        renderOnDevice()
        toast(getString(R.string.local_service_applied))
    }

    private fun testLocalService() {
        val config = serviceConfigOrNull() ?: return
        binding.tvTestStatus.isVisible = true
        binding.tvTestStatus.setTextColor(MaterialColors.getColor(this, R.attr.colorOnSurfaceVariant, 0))
        binding.tvTestStatus.text = getString(R.string.local_service_testing)
        lifecycleScope.launch {
            binding.btnTestLocal.isEnabled = false
            runCatching { service.test(config) }
                .onSuccess { reply ->
                    if (isFinishing) return@onSuccess
                    binding.tvTestStatus.setTextColor(
                        MaterialColors.getColor(this@LocalModelActivity, R.attr.colorSecondary, 0)
                    )
                    binding.tvTestStatus.text = getString(R.string.local_service_ok, reply)
                }
                .onFailure { error ->
                    if (isFinishing) return@onFailure
                    binding.tvTestStatus.setTextColor(
                        ContextCompat.getColor(this@LocalModelActivity, R.color.danger)
                    )
                    binding.tvTestStatus.text = getString(
                        R.string.local_service_fail,
                        error.message ?: "未知错误"
                    )                }
            if (!isFinishing) binding.btnTestLocal.isEnabled = true
        }
    }

    private fun serviceConfigOrNull(): AiConfig? {
        var url = binding.etServiceUrl.text?.toString()?.trim().orEmpty()
        val model = binding.etServiceModel.text?.toString()?.trim().orEmpty()
        if (url.isNotBlank() && !url.contains("://")) url = "http://$url"
        var valid = true
        if (!url.startsWith("http")) {
            binding.tilServiceUrl.error = "请填写 http 开头的服务地址"
            valid = false
        } else {
            binding.tilServiceUrl.error = null
        }
        if (model.isBlank()) {
            binding.tilServiceModel.error = "请填写模型名称"
            valid = false
        } else {
            binding.tilServiceModel.error = null
        }
        if (!valid) return null
        val normalized = AiOutfitService.normalizeBaseUrl(url)
        binding.etServiceUrl.setText(normalized)
        return AiConfig(normalized, "local", model)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
