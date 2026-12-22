package com.smartwardrobe.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream

/**
 * 衣物照片存放：应用私有目录 files/photos，通过 FileProvider 供相机写入。
 */
object PhotoStore {

    private const val MAX_SIZE = 1600

    fun newPhotoFile(context: Context): File {
        val dir = File(context.filesDir, "photos")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "item_${System.currentTimeMillis()}.jpg")
    }

    fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    /**
     * 从相册导入：限制最长边 1600px 后压缩保存，避免占用过多空间。
     */
    fun importFromUri(context: Context, uri: Uri): String? {
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull() ?: return null

        val destination = newPhotoFile(context)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)

        if (bounds.outWidth > 0 && bounds.outHeight > 0) {
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= MAX_SIZE) sample *= 2
            val bitmap = BitmapFactory.decodeByteArray(
                bytes, 0, bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sample }
            )
            if (bitmap != null) {
                runCatching {
                    FileOutputStream(destination).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
                    }
                }.onSuccess { return destination.absolutePath }
            }
        }

        return runCatching {
            destination.writeBytes(bytes)
            destination.absolutePath
        }.getOrNull()
    }

    /**
     * 把照片顺时针旋转指定角度，生成新文件并返回路径。
     * 会先把相机写入的 EXIF 方向应用到像素，避免旋转后方向错乱；
     * 源文件不在这里删除，由调用方在保存/放弃时决定是否清理。
     */
    fun rotate(context: Context, path: String, degrees: Int = 90): String? {
        val source = File(path)
        if (!source.exists()) return null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIZE) sample *= 2
        val bitmap = BitmapFactory.decodeFile(
            path,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return null

        val exifDegrees = runCatching {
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

        val destination = newPhotoFile(context)
        val ok = runCatching {
            var upright = if (exifDegrees != 0f) {
                Bitmap.createBitmap(
                    bitmap, 0, 0, bitmap.width, bitmap.height,
                    Matrix().apply { postRotate(exifDegrees) }, true
                )
            } else {
                bitmap
            }
            upright = Bitmap.createBitmap(
                upright, 0, 0, upright.width, upright.height,
                Matrix().apply { postRotate(degrees.toFloat()) }, true
            )
            FileOutputStream(destination).use { out ->
                upright.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
        }.isSuccess

        if (!ok || destination.length() == 0L) {
            destination.delete()
            return null
        }
        return destination.absolutePath
    }
}
