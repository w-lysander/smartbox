package com.smartwardrobe.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** 一套已保存的云端模型配置，可在 AI 设置里随时切换。 */
data class ModelProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val baseUrl: String,
    val model: String,
    val apiKey: String
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("baseUrl", baseUrl)
        put("model", model)
        put("apiKey", apiKey)
    }

    companion object {
        fun fromJson(json: JSONObject): ModelProfile? {
            val model = json.optString("model").trim()
            val baseUrl = json.optString("baseUrl").trim()
            if (baseUrl.isBlank() || model.isBlank()) return null
            return ModelProfile(
                id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = json.optString("name").ifBlank { model },
                baseUrl = baseUrl,
                model = model,
                apiKey = json.optString("apiKey")
            )
        }
    }
}

/**
 * 模型配置管理：保存、删除、切换。切换时把配置写回 Prefs 的 AI 字段，
 * 已有的推荐、聊天、识别调用无需感知多套配置。
 */
object ModelProfiles {

    fun load(prefs: Prefs): List<ModelProfile> {
        val raw = prefs.aiProfilesJson
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    array.optJSONObject(index)?.let { json ->
                        ModelProfile.fromJson(json)?.let { add(it) }
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun save(prefs: Prefs, profiles: List<ModelProfile>) {
        val array = JSONArray()
        profiles.forEach { array.put(it.toJson()) }
        prefs.aiProfilesJson = array.toString()
    }

    /** 用当前填写的字段新增或更新一套配置，返回最新列表。 */
    fun upsert(prefs: Prefs, profile: ModelProfile): List<ModelProfile> {
        val profiles = load(prefs).toMutableList()
        val same = profiles.indexOfFirst {
            it.baseUrl == profile.baseUrl && it.model == profile.model
        }
        if (same >= 0) {
            profiles[same] = profiles[same].copy(
                name = profile.name,
                apiKey = profile.apiKey
            )
        } else {
            profiles.add(0, profile)
        }
        save(prefs, profiles)
        return profiles
    }

    fun remove(prefs: Prefs, id: String): List<ModelProfile> {
        val profiles = load(prefs).filterNot { it.id == id }
        save(prefs, profiles)
        return profiles
    }

    /** 把某套配置设为当前使用的模型。 */
    fun apply(prefs: Prefs, profile: ModelProfile) {
        prefs.aiBaseUrl = profile.baseUrl
        prefs.aiModel = profile.model
        prefs.aiApiKey = profile.apiKey
    }

    /** 当前生效的配置是否与某套常用模型一致。 */
    fun isActive(prefs: Prefs, profile: ModelProfile): Boolean =
        prefs.aiBaseUrl == profile.baseUrl &&
                prefs.aiModel == profile.model &&
                prefs.aiApiKey == profile.apiKey
}
