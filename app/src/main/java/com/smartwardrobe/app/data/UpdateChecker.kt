package com.smartwardrobe.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val latestVersion: String,
    val notes: String,
    val apkUrl: String,
    val pageUrl: String,
    val publishedAt: String,
    val apkSize: Long
) {
    fun isNewerThan(current: String): Boolean =
        UpdateChecker.compareVersions(latestVersion, current) > 0
}

/**
 * 从 GitHub Releases 获取最新正式版。
 * 仓库：https://github.com/w-lysander/smartbox
 */
object UpdateChecker {

    private const val API =
        "https://api.github.com/repos/w-lysander/smartbox/releases/latest"
    const val RELEASES_URL = "https://github.com/w-lysander/smartbox/releases"
    const val ISSUES_URL = "https://github.com/w-lysander/smartbox/issues/new"

    suspend fun check(): Result<UpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val root = JSONObject(httpGet(API))
            val tag = root.optString("tag_name").trim().removePrefix("v").removePrefix("V")
            if (tag.isBlank()) return@runCatching null
            val assets = root.optJSONArray("assets")
            var apkUrl = ""
            var apkSize = 0L
            if (assets != null) {
                for (index in 0 until assets.length()) {
                    val asset = assets.optJSONObject(index) ?: continue
                    val name = asset.optString("name")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = asset.optString("browser_download_url")
                        apkSize = asset.optLong("size", 0L)
                        break
                    }
                }
            }
            if (apkUrl.isBlank()) return@runCatching null
            UpdateInfo(
                latestVersion = tag,
                notes = root.optString("body").trim(),
                apkUrl = apkUrl,
                pageUrl = root.optString("html_url", RELEASES_URL),
                publishedAt = root.optString("published_at").take(10),
                apkSize = apkSize
            )
        }
    }

    /** 下载 APK 到缓存目录，返回可直接安装的文件。 */
    suspend fun download(
        context: Context,
        url: String,
        version: String,
        onProgress: (Int) -> Unit = {}
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, "smart-wardrobe-$version.apk")
        val temp = File(dir, "smart-wardrobe-$version.part")
        temp.delete()

        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15000
        connection.readTimeout = 30000
        connection.setRequestProperty("User-Agent", "Shiyi-Android")
        connection.instanceFollowRedirects = true
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("下载失败 HTTP $code")
            val total = connection.contentLengthLong
            connection.inputStream.use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var written = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        written += read
                        if (total > 0) {
                            onProgress(((written * 100) / total).toInt().coerceIn(0, 100))
                        }
                    }
                }
            }
            if (temp.length() <= 0L) throw IOException("下载内容为空")
            target.delete()
            if (!temp.renameTo(target)) temp.copyTo(target, overwrite = true)
            temp.delete()
            target
        } finally {
            connection.disconnect()
        }
    }

    /**
     * 检查本地是否已经下好该版本的安装包。
     * 文件大小与 Release 记录不一致时视为未下完，直接清理，避免安装损坏的包。
     */
    fun downloadedApk(context: Context, info: UpdateInfo): File? {
        val dir = File(context.cacheDir, "updates")
        val target = File(dir, "smart-wardrobe-${info.latestVersion}.apk")
        if (!target.isFile) return null
        if (target.length() <= 0L) return null
        if (info.apkSize > 0L && target.length() != info.apkSize) {
            target.delete()
            return null
        }
        return target
    }

    fun compareVersions(left: String, right: String): Int {
        val a = left.split('.', '-', '+').mapNotNull { it.toIntOrNull() }
        val b = right.split('.', '-', '+').mapNotNull { it.toIntOrNull() }
        val size = maxOf(a.size, b.size)
        for (index in 0 until size) {
            val x = a.getOrElse(index) { 0 }
            val y = b.getOrElse(index) { 0 }
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    private fun httpGet(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 10000
        connection.readTimeout = 10000
        connection.setRequestProperty("User-Agent", "Shiyi-Android")
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("检查更新失败 HTTP $code")
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
