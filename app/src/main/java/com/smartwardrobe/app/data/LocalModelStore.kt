package com.smartwardrobe.app.data

import android.content.Context
import java.io.File

data class LocalModelFile(
    val file: File,
    val label: String
) {
    val sizeText: String
        get() {
            val mb = file.length() / (1024.0 * 1024.0)
            return if (mb >= 1024) String.format(java.util.Locale.CHINA, "%.1f GB", mb / 1024)
            else String.format(java.util.Locale.CHINA, "%.0f MB", mb)
        }
}

/**
 * 手机内已下载的 GGUF 模型。同一目录可以放多个模型，由用户选择当前加载哪一个。
 */
object LocalModelStore {

    fun dir(context: Context): File =
        File(context.applicationContext.filesDir, "models").apply { mkdirs() }

    fun installed(context: Context): List<LocalModelFile> =
        dir(context).listFiles()
            .orEmpty()
            .filter { it.isFile && it.name.endsWith(".gguf", ignoreCase = true) && it.length() > 0 }
            .sortedByDescending { it.lastModified() }
            .map { file ->
                LocalModelFile(
                    file = file,
                    label = file.name.removeSuffix(".gguf").removeSuffix(".GGUF")
                )
            }

    fun delete(context: Context, file: File): Boolean = runCatching {
        file.delete()
    }.getOrDefault(false)
}
