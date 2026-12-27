package com.smartwardrobe.app.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * 一件衣物。warmth 为保暖指数（1 很薄 ~ 5 很厚），用于推荐时的匹配。
 */
data class ClothingItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val category: String,
    val tags: List<String> = emptyList(),
    val warmth: Int = 3,
    val colorName: String = "",
    val photoPath: String? = null,
    val note: String = "",
    val favorite: Boolean = false,
    /** 套装包含的单品 id，非套装分类为空。 */
    val members: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis()
) {

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("category", category)
        put("tags", JSONArray(tags))
        put("warmth", warmth)
        put("color", colorName)
        put("photo", photoPath.orEmpty())
        put("note", note)
        put("favorite", favorite)
        put("members", JSONArray(members))
        put("createdAt", createdAt)
    }

    companion object {
        fun fromJson(json: JSONObject): ClothingItem {
            val tags = mutableListOf<String>()
            json.optJSONArray("tags")?.let { array ->
                for (i in 0 until array.length()) {
                    val tag = array.optString(i)
                    if (tag.isNotBlank()) tags.add(tag)
                }
            }
            val members = mutableListOf<String>()
            json.optJSONArray("members")?.let { array ->
                for (i in 0 until array.length()) {
                    val id = array.optString(i)
                    if (id.isNotBlank() && id !in members) members.add(id)
                }
            }
            return ClothingItem(
                id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = json.optString("name"),
                category = json.optString("category").ifBlank { Categories.TOP },
                tags = tags,
                warmth = json.optInt("warmth", 3).coerceIn(1, 5),
                colorName = json.optString("color"),
                photoPath = json.optString("photo").takeIf { it.isNotBlank() },
                note = json.optString("note"),
                favorite = json.optBoolean("favorite", false),
                members = members,
                createdAt = json.optLong("createdAt", System.currentTimeMillis())
            )
        }
    }
}

object Categories {
    const val TOP = "上衣"
    const val PANTS = "裤子"
    const val SKIRT = "裙子"
    const val OUTER = "外套"
    const val SHOES = "鞋子"
    const val ACCESSORY = "饰品"
    const val BAG = "包包"
    const val UNDERWEAR = "内衣"
    const val UNDERWEAR_BOTTOM = "内裤"
    const val LEGGINGS = "秋裤"
    const val AUTUMN_TOP = "秋衣"
    const val PAJAMA_TOP = "睡衣"
    const val PAJAMA_BOTTOM = "睡裤"
    const val SUIT = "套装"
    const val SOCKS = "袜子"
    const val SCARF = "围巾"
    const val GLOVES = "手套"
    const val NECKLACE = "项链"
    const val HAT = "帽子"
    const val PLUSH = "玩偶"

    val ALL = listOf(
        TOP, PANTS, SKIRT, OUTER, SHOES,
        UNDERWEAR, UNDERWEAR_BOTTOM, LEGGINGS, AUTUMN_TOP, PAJAMA_TOP, PAJAMA_BOTTOM,
        SOCKS, SCARF, GLOVES, NECKLACE, HAT,
        ACCESSORY, BAG, PLUSH, SUIT
    )
    val BOTTOMS = listOf(PANTS, SKIRT)
    /** 贴身层：内衣、内裤、秋衣、秋裤、睡衣、睡裤、袜子，可同时穿多件。 */
    val INNERWEAR = listOf(
        UNDERWEAR, UNDERWEAR_BOTTOM, LEGGINGS, AUTUMN_TOP,
        PAJAMA_TOP, PAJAMA_BOTTOM, SOCKS
    )
    /** 可以作为搭配点缀的配饰类，冷天会优先挑围巾手套。 */
    val ACCESSORIES = listOf(ACCESSORY, BAG, SCARF, GLOVES, NECKLACE, HAT)
}

object ClothingTags {
    val PRESET = listOf(
        "通勤", "休闲", "运动", "正式", "防水", "防风",
        "保暖", "透气", "百搭", "遮阳", "家居", "可爱"
    )
}
