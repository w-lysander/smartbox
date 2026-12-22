package com.smartwardrobe.app.ui

import com.smartwardrobe.app.data.UiSkins
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import com.google.android.material.card.MaterialCardView
import com.smartwardrobe.app.R
import com.smartwardrobe.app.data.DefaultAdvice
import com.smartwardrobe.app.data.Holidays
import com.smartwardrobe.app.data.Prefs
import com.smartwardrobe.app.data.SolarTerms
import com.smartwardrobe.app.data.WardrobeRepository
import com.smartwardrobe.app.data.WeatherCodes
import com.smartwardrobe.app.databinding.ActivityOutfitPreviewBinding
import com.smartwardrobe.app.databinding.ItemDiyOptionBinding
import com.smartwardrobe.app.model.ClothingItem
import com.smartwardrobe.app.recommend.OutfitRecommender
import com.smartwardrobe.app.util.ImageLoader
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 穿搭效果模拟：把选中的单品组合成一张 OOTD 卡片，并支持导出为图片。
 */
class OutfitPreviewActivity : AppCompatActivity() {

    private lateinit var binding: ActivityOutfitPreviewBinding
    private lateinit var repository: WardrobeRepository
    private lateinit var prefs: Prefs

    /** 主展示位之外的附加单品，如内衣、内裤、秋裤、多件内搭。 */
    private val extraIds = mutableListOf<String>()
    private var mainIds: Set<String> = emptySet()

    override fun onCreate(savedInstanceState: Bundle?) {
        UiSkins.apply(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        UiSkins.applyBarIcons(this)
        binding = ActivityOutfitPreviewBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        repository = WardrobeRepository.get(this)
        prefs = Prefs(this)

        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.btnDone.setOnClickListener { finish() }
        binding.btnReroll.setOnClickListener { reroll() }
        binding.btnSaveImage.setOnClickListener { saveImage() }

        binding.tvCanvasHeader.text =
            "今日 OOTD · " + SimpleDateFormat("M月d日", Locale.CHINA).format(Date())

        val weather = prefs.cachedWeather()
        binding.tvCanvasWeather.text = if (weather != null) {
            "${WeatherCodes.emoji(weather.code)} ${weather.temp.roundToInt()}° · ${weather.city}"
        } else {
            "天气数据待更新"
        }

        val term = SolarTerms.today()
        binding.tvCanvasTerm.text = "${term.emoji} ${term.name} · ${term.season}"

        val holiday = intent.getStringExtra(EXTRA_HOLIDAY)
        binding.tvCanvasHoliday.isVisible = !holiday.isNullOrBlank()
        binding.tvCanvasHoliday.text = holiday.orEmpty()

        val holidayInfo = if (prefs.holidayEnabled) Holidays.upcoming(7)?.info else null
        binding.tvCanvasPlan.isVisible = weather != null
        binding.tvCanvasPlan.text = weather?.let {
            getString(R.string.type_plan_prefix) +
                    OutfitRecommender.typePlanOf(it, holidayInfo, prefs.bodyProfile())
                        .joinToString("；")
        }.orEmpty()

        intent.getStringArrayListExtra(EXTRA_EXTRA_IDS)?.let { extraIds.addAll(it) }
        applyItems(
            find(intent.getStringExtra(EXTRA_OUTER)),
            find(intent.getStringExtra(EXTRA_TOP)),
            find(intent.getStringExtra(EXTRA_BOTTOM)),
            find(intent.getStringExtra(EXTRA_SHOES)),
            find(intent.getStringExtra(EXTRA_ACCESSORY))
        )

        val highlight = intent.getStringExtra(EXTRA_HIGHLIGHT).orEmpty()
        val advice = intent.getStringExtra(EXTRA_ADVICE).orEmpty()
        binding.tvCanvasHighlight.isVisible = highlight.isNotBlank()
        binding.tvCanvasHighlight.text = highlight
        binding.tvPreviewAdvice.text = when {
            highlight.isNotBlank() && advice.isNotBlank() -> "$highlight\n$advice"
            advice.isNotBlank() -> advice
            highlight.isNotBlank() -> highlight
            weather != null -> DefaultAdvice.compose(weather, prefs.bodyProfile(), term)
            else -> "这套搭配来自你的穿搭记录"
        }

        Reveal.stagger(
            listOf(
                binding.cardOuter,
                binding.cardTop,
                binding.cardBottom,
                binding.cardShoes,
                binding.cardAccessory
            ),
            startDelay = 60L,
            interval = 55L,
            offsetDp = 10f,
            scaleFrom = 0.97f
        )
    }

    private fun find(id: String?): ClothingItem? = id?.let { repository.find(it) }

    private fun applyItems(
        outer: ClothingItem?,
        top: ClothingItem?,
        bottom: ClothingItem?,
        shoes: ClothingItem?,
        accessory: ClothingItem?
    ) {
        mainIds = setOfNotNull(
            outer?.id, top?.id, bottom?.id, shoes?.id, accessory?.id
        )
        bindCard(binding.cardOuter, binding.ivOuter, binding.tvOuterName, outer)
        bindCard(binding.cardTop, binding.ivTop, binding.tvTopName, top)
        bindCard(binding.cardBottom, binding.ivBottom, binding.tvBottomName, bottom)
        bindCard(binding.cardShoes, binding.ivShoes, binding.tvShoesName, shoes)
        bindCard(binding.cardAccessory, binding.ivAccessory, binding.tvAccessoryName, accessory)
        renderExtras()
    }

    /** 多选的内衣、内裤、秋裤、内搭等额外单品，以缩略卡形式一起展示。 */
    private fun renderExtras() {
        binding.extraContainer.removeAllViews()
        val items = extraIds.mapNotNull { repository.find(it) }
            .filter { it.id !in mainIds }
            .distinctBy { it.id }
        binding.tvExtraTitle.isVisible = items.isNotEmpty()
        binding.extraScroll.isVisible = items.isNotEmpty()
        items.forEach { item ->
            val option = ItemDiyOptionBinding.inflate(
                layoutInflater, binding.extraContainer, false
            )
            option.tvName.text = item.name
            option.root.isClickable = false
            option.root.isFocusable = false
            ImageLoader.load(option.ivPhoto, item.photoPath)
            binding.extraContainer.addView(option.root)
        }
    }

    private fun bindCard(
        card: MaterialCardView,
        image: ImageView,
        name: TextView,
        item: ClothingItem?
    ) {
        if (item == null) {
            card.isVisible = false
            return
        }
        card.isVisible = true
        name.text = item.name
        ImageLoader.load(image, item.photoPath)
    }

    private fun reroll() {
        val weather = prefs.cachedWeather()
        if (weather == null) {
            Toast.makeText(this, "天气还没更新，回首页刷新一下再试", Toast.LENGTH_SHORT).show()
            return
        }
        val items = repository.all()
        if (items.isEmpty()) {
            Toast.makeText(this, getString(R.string.preview_empty), Toast.LENGTH_SHORT).show()
            return
        }
        val holiday = if (prefs.holidayEnabled) Holidays.upcoming(7)?.info else null
        val term = SolarTerms.today()
        val suggestion = OutfitRecommender.recommend(
            items,
            weather,
            System.nanoTime(),
            holiday,
            prefs.bodyProfile(),
            term = term
        )
        // 重新换一套后，附件的多选单品不再适用
        extraIds.clear()
        applyItems(
            suggestion.outer,
            suggestion.top,
            suggestion.bottom,
            suggestion.shoes,
            suggestion.accessory
        )
        binding.tvCanvasWeather.text =
            "${WeatherCodes.emoji(weather.code)} ${weather.temp.roundToInt()}° · ${weather.city}"
        binding.tvCanvasTerm.text = "${term.emoji} ${term.name} · ${term.season}"
        binding.tvCanvasHoliday.isVisible = holiday != null
        binding.tvCanvasHoliday.text = holiday?.let { "${it.emoji} ${it.name}" }.orEmpty()
        binding.tvCanvasPlan.isVisible = true
        binding.tvCanvasPlan.text = getString(R.string.type_plan_prefix) +
                suggestion.typePlan.joinToString("；")
        binding.tvCanvasHighlight.isVisible = suggestion.highlight.isNotBlank()
        binding.tvCanvasHighlight.text = suggestion.highlight
        binding.tvPreviewAdvice.text = when {
            suggestion.highlight.isNotBlank() && suggestion.advice.isNotBlank() ->
                "${suggestion.highlight}\n${suggestion.advice}"
            suggestion.advice.isNotBlank() -> suggestion.advice
            suggestion.highlight.isNotBlank() -> suggestion.highlight
            else -> DefaultAdvice.compose(weather, prefs.bodyProfile(), term)
        }
        Reveal.stagger(
            listOf(
                binding.cardOuter,
                binding.cardTop,
                binding.cardBottom,
                binding.cardShoes,
                binding.cardAccessory
            ),
            startDelay = 20L,
            interval = 55L,
            offsetDp = 10f,
            scaleFrom = 0.97f
        )
    }

    private fun saveImage() {
        val canvasView = binding.canvasCard
        if (canvasView.width <= 0 || canvasView.height <= 0) {
            Toast.makeText(
                this,
                getString(R.string.save_failed, "画布尚未就绪"),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        val bitmap = Bitmap.createBitmap(
            canvasView.width,
            canvasView.height,
            Bitmap.Config.ARGB_8888
        )
        canvasView.draw(Canvas(bitmap))
        val name = "ootd_" +
                SimpleDateFormat("yyyyMMdd_HHmmss", Locale.CHINA).format(Date()) +
                ".png"
        val saved = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveToGallery(bitmap, name)
            } else {
                saveToAppDir(bitmap, name)
            }
        }
        bitmap.recycle()
        saved.onSuccess { shared ->
            Toast.makeText(
                this,
                if (shared) getString(R.string.saved_to_app) else getString(R.string.saved_to_gallery),
                Toast.LENGTH_LONG
            ).show()
        }.onFailure { error ->
            Toast.makeText(
                this,
                getString(R.string.save_failed, error.message ?: "未知错误"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    /** Android 10+ 直接写入相册，返回 false 表示已保存到相册。 */
    private fun saveToGallery(bitmap: Bitmap, name: String): Boolean {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                Environment.DIRECTORY_PICTURES + "/拾衣"
            )
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("无法创建相册文件")
        resolver.openOutputStream(uri)?.use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        } ?: error("相册文件不可写")
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return false
    }

    /** Android 9 及以下没有分区存储，先存到应用目录再走分享面板存图。 */
    private fun saveToAppDir(bitmap: Bitmap, name: String): Boolean {
        // 部分设备（如未挂载外部存储）getExternalFilesDir 会返回 null，回退到内部目录避免空指针
        val baseDir = getExternalFilesDir(Environment.DIRECTORY_PICTURES)
            ?: File(filesDir, "pictures")
        val dir = File(baseDir, "拾衣")
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, name)
        FileOutputStream(file).use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        }
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(share, getString(R.string.save_image)))
        return true
    }

    companion object {
        const val EXTRA_OUTER = "extra_outer"
        const val EXTRA_TOP = "extra_top"
        const val EXTRA_BOTTOM = "extra_bottom"
        const val EXTRA_SHOES = "extra_shoes"
        const val EXTRA_ACCESSORY = "extra_accessory"
        const val EXTRA_EXTRA_IDS = "extra_extra_ids"
        const val EXTRA_ADVICE = "extra_advice"
        const val EXTRA_HIGHLIGHT = "extra_highlight"
        const val EXTRA_HOLIDAY = "extra_holiday"
    }
}
