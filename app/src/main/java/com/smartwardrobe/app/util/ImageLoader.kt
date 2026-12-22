package com.smartwardrobe.app.util

import com.google.android.material.color.MaterialColors
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import com.smartwardrobe.app.R
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.max

/**
 * 极简图片加载器：采样解码 + 内存缓存 + EXIF 旋转，避免引入重量级图片库。
 */
object ImageLoader {

    private val cache = object : LruCache<String, Bitmap>(
        max(4 * 1024 * 1024, (Runtime.getRuntime().maxMemory() / 8).toInt())
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private val executor = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())

    fun load(view: ImageView, path: String?) {
        if (path.isNullOrBlank() || !File(path).exists()) {
            view.tag = null
            view.scaleType = ImageView.ScaleType.CENTER_INSIDE
            view.setImageResource(R.drawable.ic_hanger_large)
            view.setColorFilter(MaterialColors.getColor(view.context, R.attr.colorOutline, 0))
            return
        }
        view.clearColorFilter()
        view.scaleType = ImageView.ScaleType.CENTER_CROP
        view.tag = path

        cache.get(path)?.let {
            view.setImageBitmap(it)
            return
        }
        view.setImageDrawable(null)
        executor.execute {
            // 超大图片或损坏文件可能抛异常，解码失败时安静降级到占位图
            val bitmap = runCatching { decode(path, 720) }.getOrNull()
            if (bitmap != null) runCatching { cache.put(path, bitmap) }
            main.post {
                if (view.tag == path) {
                    if (bitmap != null) {
                        view.setImageBitmap(bitmap)
                    } else {
                        view.setImageResource(R.drawable.ic_hanger_large)
                        view.setColorFilter(
                            MaterialColors.getColor(view.context, R.attr.colorOutline, 0)
                        )
                    }
                }
            }
        }
    }

    private fun decode(path: String, targetSize: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetSize) sample *= 2

        val bitmap = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null

        val degrees = runCatching {
            when (ExifInterface(path).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)

        if (degrees == 0f) return bitmap
        return runCatching {
            val matrix = Matrix().apply { postRotate(degrees) }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }
}
