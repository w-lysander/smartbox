package com.smartwardrobe.app.data

import android.content.Context
import org.json.JSONArray
import java.io.FileNotFoundException

/**
 * 内置全国区县中心点（省级 → 市级 → 区县），用于把天气精确到某个区/县。
 * 数据来自公开行政区划边界文件的中心点，仅保存名称与经纬度。
 */
data class DistrictRow(
    val province: String,
    val city: String,
    val district: String,
    val lat: Double,
    val lon: Double
)

object DistrictDirectory {

    private const val ASSET = "china_districts.json"

    @Volatile
    private var rows: List<DistrictRow>? = null

    private fun load(context: Context): List<DistrictRow> {
        rows?.let { return it }
        synchronized(this) {
            rows?.let { return it }
            val list = ArrayList<DistrictRow>(3000)
            runCatching {
                val text = context.assets.open(ASSET).bufferedReader().use { it.readText() }
                val array = JSONArray(text)
                for (i in 0 until array.length()) {
                    val item = array.optJSONArray(i) ?: continue
                    val district = item.optString(2)
                    if (district.isBlank()) continue
                    list.add(
                        DistrictRow(
                            province = item.optString(0),
                            city = item.optString(1),
                            district = district,
                            lat = item.optDouble(3, 0.0),
                            lon = item.optDouble(4, 0.0)
                        )
                    )
                }
            }.onFailure { e ->
                if (e is FileNotFoundException) return emptyList()
            }
            rows = list
            return list
        }
    }

    fun ensureLoaded(context: Context) {
        load(context)
    }

    fun search(context: Context, keyword: String): List<CityResult> {
        val key = keyword.trim()
        if (key.length < 2) return emptyList()
        val data = load(context)
        if (data.isEmpty()) return emptyList()
        val out = ArrayList<CityResult>(16)
        val seen = HashSet<String>()

        fun add(row: DistrictRow) {
            if (!seen.add("${row.district}-${row.city}")) return
            out.add(
                CityResult(
                    name = row.district,
                    region = "${row.province} · ${row.city}",
                    lat = row.lat,
                    lon = row.lon,
                    isDistrict = true
                )
            )
        }

        // 区县名精确/前缀优先
        data.asSequence()
            .filter { it.district.contains(key) }
            .sortedBy { if (it.district == key) 0 else if (it.district.startsWith(key)) 1 else 2 }
            .take(16)
            .forEach { add(it) }

        // 再补该城市下的区县
        if (out.size < 16) {
            data.asSequence()
                .filter { norm(it.city).contains(norm(key)) || it.province.contains(key) }
                .take(16 - out.size)
                .forEach { add(it) }
        }
        return out
    }

    fun districtsOf(context: Context, cityName: String): List<String> =
        load(context)
            .asSequence()
            .filter { norm(it.city) == norm(cityName) }
            .map { it.district }
            .distinct()
            .sorted()
            .toList()

    fun find(context: Context, cityName: String, district: String): DistrictRow? =
        load(context).firstOrNull {
            norm(it.city) == norm(cityName) && it.district == district
        }

    fun hasDistricts(context: Context, cityName: String): Boolean =
        districtsOf(context, cityName).isNotEmpty()

    private fun norm(name: String): String = name
        .removeSuffix("市")
        .removeSuffix("地区")
        .removeSuffix("自治州")
        .removeSuffix("自治县")
        .removeSuffix("特别行政区")
}
