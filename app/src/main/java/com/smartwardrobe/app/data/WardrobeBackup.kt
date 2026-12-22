package com.smartwardrobe.app.data

import android.content.Context
import android.net.Uri
import com.smartwardrobe.app.model.ClothingItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ImportResult(
    val added: Int,
    val skipped: Int
)

/**
 * 衣橱数据导出 / 导入：打包 wardrobe.json 与照片为一个 zip，
 * 导入时把照片重新落到本机目录并修正照片路径，可在不同设备间迁移。
 */
object WardrobeBackup {

    private const val MANIFEST = "wardrobe.json"
    private const val PHOTO_DIR = "photos/"

    suspend fun export(context: Context, uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val items = WardrobeRepository.get(context).all()
            val output = context.contentResolver.openOutputStream(uri)
                ?: throw IllegalStateException("无法写入所选文件")
            ZipOutputStream(BufferedOutputStream(output)).use { zip ->
                val array = JSONArray()
                items.forEach { item ->
                    val json = item.toJson()
                    val photo = item.photoPath?.let { File(it) }
                    if (photo != null && photo.exists() && photo.length() > 0) {
                        zip.putNextEntry(ZipEntry(PHOTO_DIR + photo.name))
                        photo.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                        json.put("photo", PHOTO_DIR + photo.name)
                    } else {
                        json.put("photo", "")
                    }
                    array.put(json)
                }
                zip.putNextEntry(ZipEntry(MANIFEST))
                zip.write(
                    JSONObject()
                        .put("version", 1)
                        .put("exportedAt", System.currentTimeMillis())
                        .put("items", array)
                        .toString()
                        .toByteArray(Charsets.UTF_8)
                )
                zip.closeEntry()
            }
            items.size
        }
    }

    suspend fun import(context: Context, uri: Uri): Result<ImportResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("无法读取所选文件")
                val photoDir = File(context.filesDir, "photos").apply { mkdirs() }
                val extracted = mutableMapOf<String, File>()
                var manifest: String? = null

                ZipInputStream(input).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val name = entry.name
                        if (!entry.isDirectory) {
                            when {
                                name == MANIFEST -> manifest = zip.readBytes().toString(Charsets.UTF_8)
                                name.startsWith(PHOTO_DIR) -> {
                                    val fileName = name.substringAfterLast('/')
                                    if (fileName.isNotBlank()) {
                                        val dest = File(
                                            photoDir,
                                            "import_${System.currentTimeMillis()}_$fileName"
                                        )
                                        dest.outputStream().use { out -> zip.copyTo(out) }
                                        if (dest.length() > 0) extracted[name] = dest
                                        else dest.delete()
                                    }
                                }
                            }
                        }
                        zip.closeEntry()
                    }
                }

                val raw = manifest ?: throw IllegalStateException("压缩包里没有 wardrobe.json")
                val root = JSONObject(raw)
                val array = root.optJSONArray("items") ?: JSONArray(raw)
                val repository = WardrobeRepository.get(context)
                val existingIds = repository.all().map { it.id }.toMutableSet()
                val existingNames = repository.all()
                    .map { "${it.name}|${it.category}" }
                    .toMutableSet()
                val added = mutableListOf<ClothingItem>()
                var skipped = 0

                for (index in 0 until array.length()) {
                    val json = array.optJSONObject(index) ?: continue
                    val key = "${json.optString("name")}|${json.optString("category")}"
                    if (key in existingNames) {
                        skipped++
                        continue
                    }
                    var item = ClothingItem.fromJson(json)
                    val photoEntry = json.optString("photo")
                    val photo = extracted[photoEntry]
                    item = item.copy(photoPath = photo?.absolutePath)
                    if (item.id in existingIds) item = item.copy(id = UUID.randomUUID().toString())
                    existingIds.add(item.id)
                    existingNames.add(key)
                    added.add(item)
                }

                repository.addAll(added)
                ImportResult(added.size, skipped)
            }
        }
}
