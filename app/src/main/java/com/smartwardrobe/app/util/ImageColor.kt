package com.smartwardrobe.app.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlin.math.max
import kotlin.math.min

/**
 * 从衣物照片中提取主色，用于离线填充颜色字段。
 * 取中间区域做颜色分桶，尽量避免背景干扰。
 */
object ImageColor {

    fun dominantName(path: String): String? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        val sample = max(1, min(bounds.outWidth, bounds.outHeight) / 96)
        val bitmap = BitmapFactory.decodeFile(
            path,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return@runCatching null
        try {
            analyze(bitmap)
        } finally {
            bitmap.recycle()
        }
    }.getOrNull()

    private fun analyze(bitmap: Bitmap): String? {
        val width = bitmap.width
        val height = bitmap.height
        if (width == 0 || height == 0) return null

        val left = (width * 0.16f).toInt()
        val top = (height * 0.16f).toInt()
        val right = (width * 0.84f).toInt().coerceAtMost(width)
        val bottom = (height * 0.84f).toInt().coerceAtMost(height)
        if (right <= left || bottom <= top) return null

        val buckets = HashMap<Int, IntArray>()
        var row = 0
        var y = top
        while (y < bottom) {
            var x = left
            while (x < right) {
                val color = bitmap.getPixel(x, y)
                val alpha = (color ushr 24) and 0xFF
                if (alpha > 200) {
                    val r = (color shr 16) and 0xFF
                    val g = (color shr 8) and 0xFF
                    val b = color and 0xFF
                    val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
                    val sum = buckets.getOrPut(key) { IntArray(4) }
                    sum[0]++
                    sum[1] += r
                    sum[2] += g
                    sum[3] += b
                }
                x += 3
            }
            y += 3
            row++
        }
        if (buckets.isEmpty()) return null

        val best = buckets.values.maxByOrNull { it[0] } ?: return null
        val count = best[0].coerceAtLeast(1)
        if (count < 12) return null
        return nameOf(best[1] / count, best[2] / count, best[3] / count)
    }

    private fun nameOf(r: Int, g: Int, b: Int): String {
        val maxC = maxOf(r, g, b)
        val minC = minOf(r, g, b)
        val brightness = (r * 299 + g * 587 + b * 114) / 1000
        val saturation = if (maxC == 0) 0f else (maxC - minC).toFloat() / maxC

        if (brightness >= 238 && saturation < 0.12f) return "白色"
        if (brightness <= 45) return "黑色"
        if (saturation < 0.12f) {
            return when {
                brightness > 200 -> "浅灰"
                brightness > 130 -> "灰色"
                else -> "深灰"
            }
        }
        val span = (maxC - minC).coerceAtLeast(1)
        val hue = when (maxC) {
            r -> (60f * (g - b) / span + 360f) % 360f
            g -> 60f * (b - r) / span + 120f
            else -> 60f * (r - g) / span + 240f
        }
        return when {
            brightness < 95 && hue in 15f..55f -> "棕色"
            hue < 15f || hue >= 345f -> if (brightness > 185) "粉色" else "红色"
            hue < 40f -> "橙色"
            hue < 70f -> "黄色"
            hue < 170f -> "绿色"
            hue < 200f -> "青色"
            hue < 260f -> "蓝色"
            hue < 300f -> "紫色"
            else -> "粉色"
        }
    }
}
