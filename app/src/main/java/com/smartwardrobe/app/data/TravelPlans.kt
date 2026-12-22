package com.smartwardrobe.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** 未来旅行计划：目的地、出发日期与天数，用未来天气预报生成每日穿搭。 */
data class TravelPlan(
    val id: String = UUID.randomUUID().toString(),
    val city: String,
    val lat: Double,
    val lon: Double,
    val startDate: String,
    val days: Int,
    val note: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("city", city)
        put("lat", lat)
        put("lon", lon)
        put("startDate", startDate)
        put("days", days)
        put("note", note)
    }

    companion object {
        fun fromJson(json: JSONObject): TravelPlan? {
            val city = json.optString("city").trim()
            val start = json.optString("startDate").trim()
            if (city.isBlank() || start.isBlank()) return null
            return TravelPlan(
                id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
                city = city,
                lat = json.optDouble("lat", 0.0),
                lon = json.optDouble("lon", 0.0),
                startDate = start,
                days = json.optInt("days", 3).coerceIn(1, 16),
                note = json.optString("note")
            )
        }
    }
}

object TravelPlans {

    fun load(prefs: Prefs): List<TravelPlan> = runCatching {
        val array = JSONArray(prefs.travelPlansJson)
        buildList {
            for (index in 0 until array.length()) {
                array.optJSONObject(index)?.let { json ->
                    TravelPlan.fromJson(json)?.let { add(it) }
                }
            }
        }
    }.getOrDefault(emptyList())

    fun save(prefs: Prefs, plans: List<TravelPlan>) {
        val array = JSONArray()
        plans.forEach { array.put(it.toJson()) }
        prefs.travelPlansJson = array.toString()
    }

    fun upsert(prefs: Prefs, plan: TravelPlan): List<TravelPlan> {
        val plans = load(prefs).toMutableList()
        val index = plans.indexOfFirst { it.id == plan.id }
        if (index >= 0) plans[index] = plan else plans.add(0, plan)
        save(prefs, plans)
        return plans
    }

    fun remove(prefs: Prefs, id: String): List<TravelPlan> {
        val plans = load(prefs).filterNot { it.id == id }
        save(prefs, plans)
        return plans
    }
}
