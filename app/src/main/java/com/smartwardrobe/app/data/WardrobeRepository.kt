package com.smartwardrobe.app.data

import android.content.Context
import com.smartwardrobe.app.BuildConfig
import com.smartwardrobe.app.model.Categories
import com.smartwardrobe.app.model.ClothingItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 衣橱数据仓库，JSON 文件持久化（只存本机）。
 */
class WardrobeRepository private constructor(context: Context) {

    private val file = File(context.applicationContext.filesDir, "wardrobe.json")
    private val items = mutableListOf<ClothingItem>()

    init {
        load()
    }

    fun all(): List<ClothingItem> = items.toList()

    fun find(id: String): ClothingItem? = items.firstOrNull { it.id == id }

    fun add(item: ClothingItem) {
        items.add(0, item)
        persist()
    }

    /** 批量导入，只落盘一次。 */
    fun addAll(newItems: List<ClothingItem>) {
        if (newItems.isEmpty()) return
        items.addAll(0, newItems)
        persist()
    }

    fun update(item: ClothingItem) {
        val index = items.indexOfFirst { it.id == item.id }
        if (index >= 0) {
            items[index] = item
            persist()
        }
    }

    /** 批量写回，只落盘一次，供一键整理衣橱使用。 */
    fun updateMany(updated: List<ClothingItem>) {
        var changed = false
        updated.forEach { item ->
            val index = items.indexOfFirst { it.id == item.id }
            if (index >= 0) {
                items[index] = item
                changed = true
            }
        }
        if (changed) persist()
    }

    fun remove(id: String) {
        val target = items.firstOrNull { it.id == id } ?: return
        items.remove(target)
        target.photoPath?.let { path -> runCatching { File(path).delete() } }
        persist()
    }

    fun countByCategory(): Map<String, Int> =
        Categories.ALL.associateWith { category -> items.count { it.category == category } }

    /**
     * 演示版首次启动时填充示例衣物，空白版（SEED_DEMO=false）保持衣橱为空。
     */
    fun seedIfNeeded(prefs: Prefs) {
        if (prefs.seeded) return
        if (BuildConfig.SEED_DEMO && items.isEmpty()) {
            items.addAll(demoItems())
            persist()
        }
        prefs.seeded = true
    }

    private fun demoItems(): List<ClothingItem> = listOf(
        ClothingItem(name = "白色纯棉T恤", category = Categories.TOP, tags = listOf("百搭", "透气", "休闲"), warmth = 1, colorName = "白色", favorite = true),
        ClothingItem(name = "黑色速干运动T恤", category = Categories.TOP, tags = listOf("运动", "透气"), warmth = 1, colorName = "黑色"),
        ClothingItem(name = "浅蓝牛津衬衫", category = Categories.TOP, tags = listOf("通勤", "正式", "百搭"), warmth = 2, colorName = "浅蓝"),
        ClothingItem(name = "藏青针织衫", category = Categories.TOP, tags = listOf("通勤", "保暖"), warmth = 3, colorName = "藏青"),
        ClothingItem(name = "米色高领毛衣", category = Categories.TOP, tags = listOf("保暖", "通勤"), warmth = 4, colorName = "米色"),
        ClothingItem(name = "蓝色直筒牛仔裤", category = Categories.PANTS, tags = listOf("休闲", "百搭"), warmth = 3, colorName = "牛仔蓝", favorite = true),
        ClothingItem(name = "黑色西装裤", category = Categories.PANTS, tags = listOf("通勤", "正式"), warmth = 3, colorName = "黑色"),
        ClothingItem(name = "灰色运动束脚裤", category = Categories.PANTS, tags = listOf("运动", "休闲"), warmth = 2, colorName = "灰色"),
        ClothingItem(name = "加绒打底裤", category = Categories.PANTS, tags = listOf("保暖"), warmth = 4, colorName = "黑色"),
        ClothingItem(name = "碎花连衣裙", category = Categories.SKIRT, tags = listOf("休闲", "遮阳"), warmth = 2, colorName = "多色"),
        ClothingItem(name = "黑色半身裙", category = Categories.SKIRT, tags = listOf("通勤"), warmth = 3, colorName = "黑色"),
        ClothingItem(name = "米色风衣", category = Categories.OUTER, tags = listOf("通勤", "防风"), warmth = 3, colorName = "米色", favorite = true),
        ClothingItem(name = "黑色皮夹克", category = Categories.OUTER, tags = listOf("防风", "休闲"), warmth = 3, colorName = "黑色"),
        ClothingItem(name = "轻薄羽绒服", category = Categories.OUTER, tags = listOf("保暖", "防风"), warmth = 5, colorName = "藏青"),
        ClothingItem(name = "白色小白鞋", category = Categories.SHOES, tags = listOf("休闲", "百搭"), warmth = 3, colorName = "白色", favorite = true),
        ClothingItem(name = "黑色乐福鞋", category = Categories.SHOES, tags = listOf("通勤", "正式"), warmth = 3, colorName = "黑色"),
        ClothingItem(name = "防水徒步鞋", category = Categories.SHOES, tags = listOf("防水", "运动"), warmth = 4, colorName = "深灰"),
        ClothingItem(name = "棕色短靴", category = Categories.SHOES, tags = listOf("保暖", "通勤"), warmth = 4, colorName = "棕色"),
        ClothingItem(name = "简约细项链", category = Categories.ACCESSORY, tags = listOf("通勤", "百搭"), warmth = 1, colorName = "金色"),
        ClothingItem(name = "米色棒球帽", category = Categories.ACCESSORY, tags = listOf("休闲", "遮阳"), warmth = 1, colorName = "米色"),
        ClothingItem(name = "灰色羊毛围巾", category = Categories.ACCESSORY, tags = listOf("保暖", "防风"), warmth = 3, colorName = "灰色"),
        ClothingItem(name = "黑色托特通勤包", category = Categories.BAG, tags = listOf("通勤", "百搭"), warmth = 1, colorName = "黑色")
    )

    private fun load() {
        items.clear()
        if (!file.exists()) return
        runCatching {
            val root = JSONObject(file.readText())
            val array = root.optJSONArray("items") ?: JSONArray()
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let { items.add(ClothingItem.fromJson(it)) }
            }
        }
    }

    private fun persist() {
        runCatching {
            val array = JSONArray()
            items.forEach { array.put(it.toJson()) }
            file.writeText(JSONObject().put("items", array).toString())
        }
    }

    companion object {
        @Volatile
        private var instance: WardrobeRepository? = null

        fun get(context: Context): WardrobeRepository =
            instance ?: synchronized(this) {
                instance ?: WardrobeRepository(context).also { instance = it }
            }
    }
}
