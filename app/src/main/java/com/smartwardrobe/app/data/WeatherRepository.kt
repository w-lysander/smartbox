package com.smartwardrobe.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.roundToInt

data class WeatherNow(
    val city: String,
    val temp: Double,
    val feelsLike: Double,
    val code: Int,
    val wind: Double,
    val humidity: Int,
    val rainProb: Int,
    val tMax: Double,
    val tMin: Double,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("city", city)
        put("temp", temp)
        put("feelsLike", feelsLike)
        put("code", code)
        put("wind", wind)
        put("humidity", humidity)
        put("rainProb", rainProb)
        put("tMax", tMax)
        put("tMin", tMin)
        put("updatedAt", updatedAt)
    }

    companion object {
        fun fromJson(json: JSONObject): WeatherNow = WeatherNow(
            city = json.optString("city"),
            temp = json.optDouble("temp", 20.0),
            feelsLike = json.optDouble("feelsLike", 20.0),
            code = json.optInt("code", 0),
            wind = json.optDouble("wind", 0.0),
            humidity = json.optInt("humidity", 0),
            rainProb = json.optInt("rainProb", 0),
            tMax = json.optDouble("tMax", 20.0),
            tMin = json.optDouble("tMin", 20.0),
            updatedAt = json.optLong("updatedAt", System.currentTimeMillis())
        )
    }
}

data class CityResult(
    val name: String,
    val region: String,
    val lat: Double,
    val lon: Double,
    val isDistrict: Boolean = false
)

data class DailyForecast(
    val date: String,
    val code: Int,
    val tMax: Double,
    val tMin: Double,
    val rainProb: Int,
    val wind: Double
) {
    /** 未来穿搭用日均温作为体感温度。 */
    fun asWeather(city: String): WeatherNow {
        val mid = (tMax + tMin) / 2.0
        return WeatherNow(
            city = city,
            temp = mid,
            feelsLike = mid,
            code = code,
            wind = wind,
            humidity = 55,
            rainProb = rainProb,
            tMax = tMax,
            tMin = tMin
        )
    }
}

/**
 * 天气与城市搜索。使用 Open-Meteo 免费接口，无需 API Key。
 */
class WeatherRepository {

    /** 未来最多 16 天的逐日预报，用于旅行计划与未来穿搭。 */
    suspend fun forecast(lat: Double, lon: Double, days: Int = 16): List<DailyForecast> =
        withContext(Dispatchers.IO) {
            val count = days.coerceIn(1, 16)
            val url = "https://api.open-meteo.com/v1/forecast" +
                    "?latitude=$lat&longitude=$lon" +
                    "&daily=weather_code,temperature_2m_max,temperature_2m_min," +
                    "precipitation_probability_max,wind_speed_10m_max" +
                    "&wind_speed_unit=ms&timezone=auto&forecast_days=$count"
            val root = JSONObject(httpGet(url))
            val daily = root.optJSONObject("daily") ?: return@withContext emptyList()
            val dates = daily.optJSONArray("time") ?: return@withContext emptyList()
            val codes = daily.optJSONArray("weather_code")
            val maxes = daily.optJSONArray("temperature_2m_max")
            val mins = daily.optJSONArray("temperature_2m_min")
            val rains = daily.optJSONArray("precipitation_probability_max")
            val winds = daily.optJSONArray("wind_speed_10m_max")

            (0 until dates.length()).mapNotNull { index ->
                val date = dates.optString(index)
                if (date.isBlank()) return@mapNotNull null
                DailyForecast(
                    date = date,
                    code = codes?.optInt(index, 0) ?: 0,
                    tMax = maxes?.optDouble(index, 20.0) ?: 20.0,
                    tMin = mins?.optDouble(index, 20.0) ?: 20.0,
                    rainProb = rains?.optInt(index, 0) ?: 0,
                    wind = winds?.optDouble(index, 0.0) ?: 0.0
                )
            }
        }

    suspend fun load(lat: Double, lon: Double, city: String): WeatherNow = withContext(Dispatchers.IO) {
        val url = "https://api.open-meteo.com/v1/forecast" +
                "?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m" +
                "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                "&wind_speed_unit=ms&timezone=auto&forecast_days=1"
        val root = JSONObject(httpGet(url))
        val current = root.getJSONObject("current")
        val daily = root.getJSONObject("daily")
        val temp = current.getDouble("temperature_2m")

        fun dailyValue(key: String, fallback: Double): Double {
            val array = daily.optJSONArray(key) ?: return fallback
            if (array.length() == 0 || array.isNull(0)) return fallback
            return array.optDouble(0, fallback)
        }

        WeatherNow(
            city = city,
            temp = temp,
            feelsLike = current.optDouble("apparent_temperature", temp),
            code = current.optInt("weather_code", 0),
            wind = current.optDouble("wind_speed_10m", 0.0),
            humidity = current.optInt("relative_humidity_2m", 0),
            rainProb = dailyValue("precipitation_probability_max", 0.0).roundToInt(),
            tMax = dailyValue("temperature_2m_max", temp),
            tMin = dailyValue("temperature_2m_min", temp)
        )
    }

    suspend fun searchCities(keyword: String): List<CityResult> = withContext(Dispatchers.IO) {
        val raw = keyword.trim()
        if (raw.isEmpty()) return@withContext emptyList()
        // 支持「杭州西湖区」这类区县级检索：先查原串，再用去掉“区/县”的名字补一次
        val suffix = raw.last().takeIf { it == '区' || it == '县' }
        val stripped = if (suffix != null && raw.length > 2) raw.dropLast(1) else null
        val merged = LinkedHashMap<String, CityResult>()
        suspend fun collect(query: String) {
            val items = runCatching { geocode(query) }.getOrDefault(emptyList())
            items.forEach { item ->
                val result = toCityResult(item, suffix) ?: return@forEach
                val key = "${result.name}-${"%.2f".format(result.lat)}-${"%.2f".format(result.lon)}"
                merged.putIfAbsent(key, result)
            }
        }
        collect(raw)
        if (stripped != null) collect(stripped)
        merged.values.toList()
    }

    private fun geocode(query: String): List<JSONObject> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded" +
                "&count=10&language=zh&format=json"
        val root = JSONObject(httpGet(url))
        val results = root.optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { results.optJSONObject(it) }
    }

    /**
     * 把地理编码结果转成展示用的城市/区县。
     * 区县会拼成「杭州市西湖区」，并保留省市信息作为副标题。
     */
    private fun toCityResult(item: JSONObject, suffix: Char?): CityResult? {
        val name = item.optString("name").ifBlank { return null }
        val admin1 = item.optString("admin1")
        val admin2 = item.optString("admin2")
        val country = item.optString("country")
        val feature = item.optString("feature_code")
        val isDivision = feature.startsWith("PPLA")
        val hasSuffix = name.endsWith("区") || name.endsWith("县")

        val displayName = when {
            isDivision && admin2.isNotBlank() && admin2 != name ->
                admin2 + name + if (suffix != null && !hasSuffix) suffix else ""
            suffix != null && isDivision && !hasSuffix -> name + suffix
            else -> name
        }
        val region = listOf(
            admin1,
            admin2.takeIf { it != admin1 }.orEmpty(),
            country.takeIf { it.isNotBlank() && it != "中国" && it != "China" }.orEmpty()
        ).filter { it.isNotBlank() }.joinToString(" · ")

        return CityResult(
            name = displayName,
            region = region,
            lat = item.optDouble("latitude", 0.0),
            lon = item.optDouble("longitude", 0.0)
        )
    }

    suspend fun reverseGeocode(lat: Double, lon: Double): String? = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://api.bigdatacloud.net/data/reverse-geocode-client" +
                    "?latitude=$lat&longitude=$lon&localityLanguage=zh"
            val json = JSONObject(httpGet(url))
            listOf("city", "locality", "principalSubdivision")
                .map { json.optString(it) }
                .firstOrNull { it.isNotBlank() }
        }.getOrNull()
    }

    private fun httpGet(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 8000
        connection.readTimeout = 8000
        connection.setRequestProperty("User-Agent", "Shiyi/1.5 (Android)")
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}

object WeatherCodes {

    fun describe(code: Int): String = when (code) {
        0 -> "晴"
        1 -> "大部晴朗"
        2 -> "多云"
        3 -> "阴"
        45, 48 -> "有雾"
        51, 53, 55 -> "毛毛雨"
        56, 57 -> "冻雨"
        61 -> "小雨"
        63 -> "中雨"
        65 -> "大雨"
        66, 67 -> "冻雨"
        71 -> "小雪"
        73 -> "中雪"
        75 -> "大雪"
        77 -> "米雪"
        80, 81, 82 -> "阵雨"
        85, 86 -> "阵雪"
        95 -> "雷阵雨"
        96, 99 -> "雷暴冰雹"
        else -> "多云"
    }

    fun emoji(code: Int): String = when (code) {
        0 -> "☀️"
        1 -> "🌤️"
        2 -> "⛅"
        3 -> "☁️"
        45, 48 -> "🌫️"
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> "🌧️"
        71, 73, 75, 77, 85, 86 -> "❄️"
        95, 96, 99 -> "⛈️"
        else -> "🌤️"
    }

    fun isRainy(code: Int): Boolean = code in setOf(
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82, 95, 96, 99
    )
}
