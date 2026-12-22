package com.smartwardrobe.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class OutfitRecord(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val city: String,
    val temp: Double,
    val feelsLike: Double,
    val weatherCode: Int,
    val outerId: String? = null,
    val topId: String? = null,
    val bottomId: String? = null,
    val shoesId: String? = null,
    val accessoryId: String? = null,
    val advice: String = "",
    val highlight: String = "",
    val source: String = "local",
    val holiday: String? = null,
    /** 主展示位之外的附加单品（内衣、内裤、秋裤、多件内搭等）。 */
    val extraIds: List<String> = emptyList()
) {
    fun itemIds(): List<String> =
        (listOfNotNull(outerId, topId, bottomId, shoesId, accessoryId) + extraIds).distinct()

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("timestamp", timestamp)
        put("city", city)
        put("temp", temp)
        put("feelsLike", feelsLike)
        put("weatherCode", weatherCode)
        put("outerId", outerId.orEmpty())
        put("topId", topId.orEmpty())
        put("bottomId", bottomId.orEmpty())
        put("shoesId", shoesId.orEmpty())
        put("accessoryId", accessoryId.orEmpty())
        put("extraIds", JSONArray(extraIds))
        put("advice", advice)
        put("highlight", highlight)
        put("source", source)
        put("holiday", holiday.orEmpty())
    }

    companion object {
        fun fromJson(json: JSONObject): OutfitRecord = OutfitRecord(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            timestamp = json.optLong("timestamp", System.currentTimeMillis()),
            city = json.optString("city"),
            temp = json.optDouble("temp", 0.0),
            feelsLike = json.optDouble("feelsLike", 0.0),
            weatherCode = json.optInt("weatherCode", 0),
            outerId = json.optString("outerId").takeIf { it.isNotBlank() },
            topId = json.optString("topId").takeIf { it.isNotBlank() },
            bottomId = json.optString("bottomId").takeIf { it.isNotBlank() },
            shoesId = json.optString("shoesId").takeIf { it.isNotBlank() },
            accessoryId = json.optString("accessoryId").takeIf { it.isNotBlank() },
            extraIds = json.optJSONArray("extraIds")?.let { array ->
                buildList {
                    for (index in 0 until array.length()) {
                        val id = array.optString(index)
                        if (id.isNotBlank()) add(id)
                    }
                }
            } ?: emptyList(),
            advice = json.optString("advice"),
            highlight = json.optString("highlight"),
            source = json.optString("source", "local"),
            holiday = json.optString("holiday").takeIf { it.isNotBlank() }
        )
    }
}

/**
 * 穿搭历史，JSON 持久化，最多保留 200 条。
 */
class HistoryRepository private constructor(context: Context) {

    private val file = File(context.applicationContext.filesDir, "outfit_history.json")
    private val records = mutableListOf<OutfitRecord>()

    init {
        load()
    }

    fun all(): List<OutfitRecord> = records.toList()

    /** 同一天同一套穿搭只记录一次，返回是否记录成功。 */
    fun addUnique(record: OutfitRecord): Boolean {
        val day = dayKey(record.timestamp)
        val same = records.any {
            dayKey(it.timestamp) == day && it.itemIds().toSet() == record.itemIds().toSet()
        }
        if (same) return false
        records.add(0, record)
        if (records.size > MAX_SIZE) {
            while (records.size > MAX_SIZE) records.removeAt(records.size - 1)
        }
        persist()
        return true
    }

    fun remove(id: String) {
        val target = records.firstOrNull { it.id == id } ?: return
        records.remove(target)
        persist()
    }

    /** 修改某条历史穿搭，保留原来的日期与记录位置。 */
    fun update(record: OutfitRecord) {
        val index = records.indexOfFirst { it.id == record.id }
        if (index < 0) return
        val old = records[index]
        records[index] = record.copy(
            id = old.id,
            timestamp = old.timestamp
        )
        persist()
    }

    fun clear() {
        records.clear()
        persist()
    }

    private fun dayKey(timestamp: Long): String =
        SimpleDateFormat("yyyyMMdd", Locale.CHINA).format(Date(timestamp))

    private fun load() {
        records.clear()
        if (!file.exists()) return
        runCatching {
            val root = JSONObject(file.readText())
            val array = root.optJSONArray("records") ?: JSONArray()
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let { records.add(OutfitRecord.fromJson(it)) }
            }
        }
    }

    private fun persist() {
        runCatching {
            val array = JSONArray()
            records.forEach { array.put(it.toJson()) }
            file.writeText(JSONObject().put("records", array).toString())
        }
    }

    companion object {
        private const val MAX_SIZE = 200

        @Volatile
        private var instance: HistoryRepository? = null

        fun get(context: Context): HistoryRepository =
            instance ?: synchronized(this) {
                instance ?: HistoryRepository(context).also { instance = it }
            }
    }
}
