package com.smartwardrobe.app.recommend

import com.smartwardrobe.app.model.Categories
import java.util.Locale

/**
 * 识别出的衣物信息，用于一键填充添加/编辑页面。
 */
data class ClothingDraft(
    val category: String,
    val tags: List<String>,
    val warmth: Int,
    val color: String
)

/**
 * 离线衣物识别：根据名称与备注中的关键词推断分类、保暖度、标签与颜色。
 * 未启用本地模型或网络不可用时，用它保证"智能识别"始终可用。
 */
object ClothingRecognizer {

    // 顺序很重要：更具体的分类（内裤、内衣、围巾、手套、项链）要排在「裤」「饰品」前面
    private val categoryHints = listOf(
        Categories.SUIT to listOf("套装", "两件套", "三件套", "西服套装", "运动套装", "家居套装"),
        Categories.PAJAMA_BOTTOM to listOf("睡裤", "家居裤", "睡短裤"),
        Categories.PAJAMA_TOP to listOf("睡衣", "家居服", "睡裙", "睡袍", "家居上衣"),
        Categories.AUTUMN_TOP to listOf("秋衣", "保暖上衣", "秋衣秋裤", "薄保暖内衣"),
        Categories.UNDERWEAR_BOTTOM to listOf("内裤", "平角裤", "三角裤", "安全裤"),
        Categories.UNDERWEAR to listOf("内衣", "文胸", "胸罩", "bra", "吊带背心", "保暖内衣"),
        Categories.LEGGINGS to listOf("秋裤", "绒裤", "保暖裤", "棉裤", "线裤"),
        Categories.SOCKS to listOf("袜子", "短袜", "长袜", "船袜", "丝袜", "棉袜"),
        Categories.SCARF to listOf("围巾", "丝巾", "披肩", "围脖"),
        Categories.GLOVES to listOf("手套", "触屏手套", "皮手套"),
        Categories.NECKLACE to listOf("项链", "吊坠", "锁骨链", "颈链"),
        Categories.HAT to listOf("帽子", "棒球帽", "毛线帽", "渔夫帽", "针织帽"),
        Categories.PLUSH to listOf("玩偶", "公仔", "毛绒玩具", "娃娃", "抱枕"),
        Categories.OUTER to listOf(
            "外套", "大衣", "风衣", "夹克", "羽绒", "棉服", "皮衣", "开衫", "冲锋衣", "西装外套"
        ),
        Categories.SKIRT to listOf("连衣裙", "半身裙", "裙"),
        Categories.PANTS to listOf("裤", "牛仔裤", "西裤", "短裤", "打底裤", "阔腿裤", "运动裤"),
        Categories.SHOES to listOf("鞋", "靴", "运动鞋", "皮鞋", "帆布鞋", "凉鞋", "拖鞋", "乐福鞋"),
        Categories.ACCESSORY to listOf(
            "耳环", "耳饰", "手链", "手镯", "手表", "腰带", "墨镜", "戒指", "胸针", "发饰"
        ),
        Categories.BAG to listOf("包包", "托特包", "双肩包", "斜挎包", "手袋", "通勤包")
    )

    private val tagHints = listOf(
        "防水" to listOf("防水", "冲锋", "雨", "徒步"),
        "防风" to listOf("防风", "风衣", "冲锋", "夹克"),
        "保暖" to listOf("羽绒", "加绒", "羊毛", "保暖", "厚", "棉服", "毛衣", "抓绒", "围巾", "手套"),
        "透气" to listOf("透气", "速干", "棉", "麻", "雪纺", "网眼"),
        "运动" to listOf("运动", "速干", "瑜伽", "跑步", "健身"),
        "正式" to listOf("西装", "衬衫", "皮鞋", "西裤", "正装", "项链"),
        "通勤" to listOf("衬衫", "西裤", "乐福", "通勤", "西装"),
        "休闲" to listOf("牛仔", "t恤", "卫衣", "小白鞋", "休闲", "棒球"),
        "百搭" to listOf("白", "黑", "牛仔", "基础", "纯色"),
        "遮阳" to listOf("遮阳", "防晒", "帽", "墨镜"),
        "家居" to listOf("睡衣", "家居", "居家", "拖鞋", "内裤", "内衣"),
        "可爱" to listOf("玩偶", "公仔", "娃娃", "卡通", "可爱", "毛绒")
    )

    private val colors = listOf(
        "藏青", "牛仔蓝", "卡其", "米色", "浅蓝", "深灰", "宝蓝",
        "黑", "白", "灰", "棕", "蓝", "红", "粉", "绿", "黄", "紫"
    )

    fun offline(name: String, note: String = ""): ClothingDraft {
        val text = "$name $note".lowercase(Locale.CHINA)
        val category = categoryHints.firstOrNull { (_, hints) ->
            hints.any { text.contains(it.lowercase(Locale.CHINA)) }
        }?.first ?: Categories.TOP

        val tags = tagHints.filter { (_, hints) ->
            hints.any { text.contains(it.lowercase(Locale.CHINA)) }
        }.map { it.first }.take(4)

        val warmth = when {
            category == Categories.PLUSH -> 1
            category == Categories.PAJAMA_TOP || category == Categories.PAJAMA_BOTTOM -> 2
            category == Categories.UNDERWEAR_BOTTOM || category == Categories.SOCKS -> 2
            category == Categories.LEGGINGS || category == Categories.AUTUMN_TOP -> 4
            category == Categories.SCARF || category == Categories.GLOVES -> 4
            listOf("羽绒", "棉服", "加绒", "羊毛", "抓绒", "厚", "毛衣").any { text.contains(it) } -> 5
            listOf("呢", "针织", "夹克", "大衣", "卫衣", "长袖").any { text.contains(it) } -> 4
            listOf("衬衫", "牛仔", "西裤", "风衣").any { text.contains(it) } -> 3
            listOf("t恤", "短袖", "薄", "雪纺", "半袖").any { text.contains(it) } -> 2
            listOf("背心", "吊带", "短裤", "凉鞋", "拖鞋").any { text.contains(it) } -> 1
            else -> 3
        }

        val color = colors.firstOrNull { text.contains(it) } ?: ""

        return ClothingDraft(
            category = category,
            tags = tags,
            warmth = warmth,
            color = color
        )
    }
}
