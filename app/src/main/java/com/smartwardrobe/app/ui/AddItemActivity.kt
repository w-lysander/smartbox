package com.smartwardrobe.app.ui

import com.smartwardrobe.app.data.UiSkins
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.smartwardrobe.app.R
import com.smartwardrobe.app.data.AiOutfitService
import com.smartwardrobe.app.data.LocalLlm
import com.smartwardrobe.app.data.Prefs
import com.smartwardrobe.app.data.WardrobeCatalog
import com.smartwardrobe.app.data.WardrobeRepository
import com.smartwardrobe.app.databinding.ActivityAddItemBinding
import com.smartwardrobe.app.model.Categories
import com.smartwardrobe.app.model.ClothingItem
import com.smartwardrobe.app.recommend.ClothingDraft
import com.smartwardrobe.app.recommend.ClothingRecognizer
import com.smartwardrobe.app.util.ImageColor
import com.smartwardrobe.app.util.ImageLoader
import com.smartwardrobe.app.util.PhotoStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

class AddItemActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAddItemBinding
    private lateinit var repository: WardrobeRepository
    private lateinit var prefs: Prefs
    private val aiService = AiOutfitService()
    private var recognizeJob: Job? = null

    private var editing: ClothingItem? = null
    private var photoPath: String? = null
    private var originalPhoto: String? = null
    private var pendingPhotoFile: File? = null

    private val takePicture =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val file = pendingPhotoFile
            pendingPhotoFile = null
            if (result.resultCode == RESULT_OK && file != null && file.length() > 0) {
                photoPath = file.absolutePath
                showPhoto()
            } else {
                file?.delete()
                toast("已取消拍照")
            }
        }

    private val pickImage =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri == null) return@registerForActivityResult
            importPhoto(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        UiSkins.apply(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        UiSkins.applyBarIcons(this)
        binding = ActivityAddItemBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            insets
        }

        repository = WardrobeRepository.get(this)
        prefs = Prefs(this)

        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.btnTakePhoto.setOnClickListener { takePhoto() }
        binding.btnPickPhoto.setOnClickListener { pickImage.launch("image/*") }
        binding.btnRotatePhoto.setOnClickListener { rotatePhoto() }
        binding.btnSave.setOnClickListener { save() }
        binding.btnDelete.setOnClickListener { confirmDelete() }
        binding.btnAddTag.setOnClickListener { addCustomTag() }
        binding.btnRecognize.setOnClickListener { recognize() }
        binding.etCustomTag.setOnEditorActionListener { _, _, _ ->
            addCustomTag()
            true
        }

        buildCategoryChips(intent.getStringExtra(EXTRA_CATEGORY))
        setupWarmth()

        val id = intent.getStringExtra(EXTRA_ID)
        if (id != null) editing = repository.find(id)

        val item = editing
        if (item != null) {
            fill(item)
            binding.toolbar.title = getString(R.string.edit_clothing)
            binding.btnDelete.isVisible = true
        } else {
            binding.toolbar.title = getString(R.string.add_clothing)
            bindTagChips(emptySet())
        }
        savedInstanceState?.getString(STATE_PHOTO)?.let { photoPath = it }
        showPhoto()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_PHOTO, photoPath)
    }

    private fun fill(item: ClothingItem) {
        binding.etName.setText(item.name)
        binding.etColor.setText(item.colorName)
        binding.etNote.setText(item.note)
        binding.sliderWarmth.value = item.warmth.toFloat().coerceIn(1f, 5f)
        updateWarmthLabel(binding.sliderWarmth.value)
        binding.switchFavorite.isChecked = item.favorite

        buildCategoryChips(item.category)
        bindTagChips(item.tags.toSet())
        photoPath = item.photoPath
        originalPhoto = item.photoPath
    }

    private fun buildCategoryChips(preset: String?) {
        binding.chipCategory.removeAllViews()
        val options = WardrobeCatalog.categories(prefs)
        val selected = preset?.takeIf { it in options } ?: Categories.TOP
        options.forEach { category ->
            val chip = layoutInflater.inflate(R.layout.chip_choice, binding.chipCategory, false) as Chip
            chip.text = category
            chip.isChecked = category == selected
            binding.chipCategory.addView(chip)
        }
    }

    private fun setupWarmth() {
        binding.sliderWarmth.addOnChangeListener { _, value, _ -> updateWarmthLabel(value) }
        updateWarmthLabel(binding.sliderWarmth.value)
    }

    private fun updateWarmthLabel(value: Float) {
        val level = value.roundToInt().coerceIn(1, 5)
        val name = when (level) {
            1 -> "很薄"
            2 -> "薄"
            3 -> "适中"
            4 -> "厚"
            else -> "很厚"
        }
        binding.tvWarmthValue.text = "$level · $name"
    }

    private fun bindTagChips(selected: Set<String>) {
        binding.chipTags.removeAllViews()
        val all = LinkedHashSet(WardrobeCatalog.tags(prefs))
        all.addAll(selected)
        all.forEach { tag ->
            addTagChip(tag, tag in selected)
        }
    }

    private fun addTagChip(text: String, checked: Boolean) {
        val chip = layoutInflater.inflate(R.layout.chip_choice, binding.chipTags, false) as Chip
        chip.text = text
        chip.isChecked = checked
        binding.chipTags.addView(chip)
    }

    private fun addCustomTag() {
        val text = binding.etCustomTag.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        val exists = (0 until binding.chipTags.childCount).any { index ->
            (binding.chipTags.getChildAt(index) as? Chip)?.text?.toString() == text
        }
        if (!exists) addTagChip(text, true)
        binding.etCustomTag.setText("")
    }

    private fun selectedTags(): List<String> {
        val result = mutableListOf<String>()
        for (index in 0 until binding.chipTags.childCount) {
            val chip = binding.chipTags.getChildAt(index) as? Chip ?: continue
            if (chip.isChecked) result.add(chip.text.toString())
        }
        return result
    }

    private fun selectedCategory(): String? {
        val checkedId = binding.chipCategory.checkedChipId
        if (checkedId == View.NO_ID) return null
        return binding.chipCategory.findViewById<Chip>(checkedId)?.text?.toString()
    }

    private fun takePhoto() {
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        val file = PhotoStore.newPhotoFile(this)
        val uri = PhotoStore.uriFor(this, file)
        intent.putExtra(MediaStore.EXTRA_OUTPUT, uri)
        intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        pendingPhotoFile = file
        try {
            takePicture.launch(intent)
        } catch (e: Exception) {
            file.delete()
            pendingPhotoFile = null
            toast("未找到可用的相机应用，可以从相册选择")
        }
    }

    private fun rotatePhoto() {
        val path = photoPath
        if (path == null) {
            toast("先拍照或从相册选择图片")
            return
        }
        binding.btnRotatePhoto.isEnabled = false
        lifecycleScope.launch {
            val rotated = withContext(Dispatchers.IO) {
                PhotoStore.rotate(this@AddItemActivity, path, 90)
            }
            binding.btnRotatePhoto.isEnabled = true
            if (rotated == null) {
                toast("旋转失败，换一张图片试试")
                return@launch
            }
            // 新增模式下旧文件没有被衣物引用，可以直接清理
            if (editing == null) runCatching { File(path).delete() }
            photoPath = rotated
            showPhoto()
        }
    }

    private fun importPhoto(uri: Uri) {
        lifecycleScope.launch {
            val path = withContext(Dispatchers.IO) { PhotoStore.importFromUri(this@AddItemActivity, uri) }
            if (path != null) {
                photoPath = path
                showPhoto()
            } else {
                toast("图片读取失败，换一张试试")
            }
        }
    }

    private fun showPhoto() {
        ImageLoader.load(binding.ivPhoto, photoPath)
        // 选好照片后自动提取主色，填充到颜色字段（已有内容时不覆盖）
        val path = photoPath ?: return
        lifecycleScope.launch {
            val color = withContext(Dispatchers.Default) { ImageColor.dominantName(path) }
                ?: return@launch
            if (!isFinishing && binding.etColor.text.isNullOrBlank()) {
                binding.etColor.setText(color)
            }
        }
    }

    /**
     * 智能识别：有照片时优先让视觉模型看图识别，没有视觉模型则回退到名称识别；
     * 全部失败时保留离线识别结果与图片主色，不阻塞用户手动填写。
     */
    private fun recognize() {
        val name = binding.etName.text?.toString()?.trim().orEmpty()
        val photo = photoPath
        if (name.isEmpty() && photo == null) {
            binding.tilName.error = getString(R.string.recognize_need_input)
            binding.etName.requestFocus()
            return
        }
        binding.tilName.error = null
        val note = binding.etNote.text?.toString()?.trim().orEmpty()
        if (name.isNotEmpty()) {
            applyDraft(ClothingRecognizer.offline(name, note))
            toast(getString(R.string.recognize_offline_done))
        } else {
            toast(getString(R.string.recognize_need_input))
        }

        val config = prefs.aiConfig()
        val vision = prefs.visionConfig()
        val onDevice = LocalLlm.isActive()
        val hasService = prefs.aiEnabled && config.isReady
        val hasVision = vision.isReady
        if (!onDevice && !hasService && !hasVision) return
        if (photo != null && name.isBlank() && !hasService && !hasVision) {
            toast(getString(R.string.recognize_on_device_no_name))
            return
        }
        recognizeJob?.cancel()
        recognizeJob = lifecycleScope.launch {
            binding.btnRecognize.isEnabled = false
            binding.btnRecognize.text = getString(R.string.recognize_running)
            val categories = WardrobeCatalog.categories(prefs)
            val tagOptions = WardrobeCatalog.tags(prefs)
            val result = runCatching {
                when {
                    photo != null && hasVision ->
                        aiService.classifyImage(vision, photo, note, categories, tagOptions)
                    photo != null && hasService ->
                        aiService.classifyImage(config, photo, note, categories, tagOptions)
                    name.isNotBlank() ->
                        aiService.classify(config, name, note, categories, tagOptions)
                    else -> throw IOException("缺少名称")
                }
            }.recoverCatching { error ->
                if (name.isNotBlank()) {
                    aiService.classify(config, name, note, categories, tagOptions)
                } else {
                    throw error
                }
            }
            result.onSuccess { draft ->
                if (isFinishing) return@onSuccess
                applyDraft(draft)
                toast(
                    getString(
                        if (photo != null && (hasVision || hasService)) R.string.recognize_image_done
                        else R.string.recognize_ai_done
                    )
                )
            }.onFailure { error ->
                if (isFinishing) return@onFailure
                toast(getString(R.string.recognize_failed, error.message ?: "未知错误"))
            }
            if (!isFinishing) {
                binding.btnRecognize.isEnabled = true
                binding.btnRecognize.text = getString(R.string.recognize_button)
            }
        }
    }

    private fun applyDraft(draft: ClothingDraft) {
        if (draft.color.isNotBlank()) binding.etColor.setText(draft.color)
        binding.sliderWarmth.value = draft.warmth.toFloat().coerceIn(1f, 5f)
        updateWarmthLabel(binding.sliderWarmth.value)

        // AI 或离线识别可能给出预置之外的新分类/标签，注册后重建选项并选中
        val category = WardrobeCatalog.registerCategory(prefs, draft.category) ?: draft.category
        val tags = LinkedHashSet(selectedTags())
        draft.tags.forEach { tag ->
            WardrobeCatalog.registerTag(prefs, tag)?.let { tags.add(it) }
        }
        buildCategoryChips(category)
        bindTagChips(tags)
    }

    private fun save() {
        val name = binding.etName.text?.toString()?.trim().orEmpty()
        if (name.isEmpty()) {
            binding.tilName.error = "请填写衣物名称"
            binding.etName.requestFocus()
            return
        }
        binding.tilName.error = null

        val category = selectedCategory()
        if (category == null) {
            toast("请选择衣物分类")
            return
        }

        val warmth = binding.sliderWarmth.value.roundToInt().coerceIn(1, 5)
        val color = binding.etColor.text?.toString()?.trim().orEmpty()
        val note = binding.etNote.text?.toString()?.trim().orEmpty()
        val tags = selectedTags()
        val favorite = binding.switchFavorite.isChecked

        val current = editing
        if (current == null) {
            repository.add(
                ClothingItem(
                    name = name,
                    category = category,
                    tags = tags,
                    warmth = warmth,
                    colorName = color,
                    photoPath = photoPath,
                    note = note,
                    favorite = favorite
                )
            )
        } else {
            repository.update(
                current.copy(
                    name = name,
                    category = category,
                    tags = tags,
                    warmth = warmth,
                    colorName = color,
                    photoPath = photoPath,
                    note = note,
                    favorite = favorite
                )
            )
            val old = originalPhoto
            if (old != null && old != photoPath) runCatching { File(old).delete() }
        }
        toast("已保存")
        finish()
    }

    private fun confirmDelete() {
        val item = editing ?: return
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.delete_item_title)
            .setMessage("确定删除「${item.name}」吗？")
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                repository.remove(item.id)
                finish()
            }
            .show()
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val EXTRA_ID = "extra_id"
        const val EXTRA_CATEGORY = "extra_category"
        private const val STATE_PHOTO = "state_photo"
    }
}
