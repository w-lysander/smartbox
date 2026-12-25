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

    // 顺序很重要：具体品类优先；下装/鞋要排在外套前，避免「羽绒裤」被识别成外套
    private val categoryHints = listOf(
        Categories.SUIT to listOf(
            "套装", "两件套", "三件套", "西服套装", "运动套装", "家居套装", "裙装套装"
        ),
        Categories.PAJAMA_BOTTOM to listOf("睡裤", "家居裤", "睡短裤"),
        Categories.PAJAMA_TOP to listOf("睡衣", "家居服", "睡裙", "睡袍", "家居上衣", "睡上衣"),
        Categories.AUTUMN_TOP to listOf("秋衣", "保暖上衣", "秋衣秋裤", "薄保暖内衣", "发热内衣"),
        Categories.UNDERWEAR_BOTTOM to listOf("内裤", "平角裤", "三角裤", "安全裤", "丁字裤"),
        Categories.UNDERWEAR to listOf(
            "内衣", "文胸", "胸罩", "bra", "吊带背心", "保暖内衣", "运动内衣", "无痕内衣"
        ),
        Categories.LEGGINGS to listOf("秋裤", "绒裤", "保暖裤", "棉裤", "线裤"),
        Categories.SOCKS to listOf(
            "袜子", "短袜", "长袜", "中筒袜", "船袜", "丝袜", "棉袜", "连裤袜", "堆堆袜"
        ),
        Categories.SCARF to listOf("围巾", "丝巾", "披肩", "围脖", "方巾", "羊绒围巾"),
        Categories.GLOVES to listOf(
            "手套", "触屏手套", "皮手套", "保暖手套", "滑雪手套", "半指手套"
        ),
        Categories.NECKLACE to listOf("项链", "吊坠", "锁骨链", "颈链", "毛衣链"),
        Categories.HAT to listOf(
            "帽子", "棒球帽", "毛线帽", "渔夫帽", "针织帽", "贝雷帽", "鸭舌帽", "遮阳帽", "冷帽"
        ),
        Categories.PLUSH to listOf("玩偶", "公仔", "毛绒玩具", "娃娃", "抱枕"),
        Categories.SKIRT to listOf(
            "连衣裙", "半身裙", "a字裙", "百褶裙", "包臀裙", "伞裙", "长裙", "短裙", "裙"
        ),
        Categories.PANTS to listOf(
            "裤", "羽绒裤", "牛仔裤", "西裤", "工装裤", "直筒裤", "休闲裤", "阔腿裤",
            "运动裤", "打底裤", "灯芯绒裤", "连体裤", "短裤"
        ),
        Categories.SHOES to listOf(
            "鞋", "靴", "雨靴", "雪地靴", "马丁靴", "高跟鞋", "单鞋", "玛丽珍", "老爹鞋",
            "板鞋", "跑鞋", "帆布鞋", "皮鞋", "凉鞋", "拖鞋", "乐福鞋", "洞洞鞋"
        ),
        Categories.OUTER to listOf(
            "外套", "大衣", "风衣", "夹克", "羽绒服", "羽绒", "棉服", "棉衣", "皮衣",
            "开衫", "冲锋衣", "西服", "西装外套", "马甲", "披风", "斗篷", "呢子"
        ),
        Categories.ACCESSORY to listOf(
            "耳环", "耳钉", "耳夹", "手链", "手镯", "手表", "腰带", "皮带", "墨镜",
            "太阳镜", "戒指", "胸针", "发夹", "发卡", "发带", "领带", "领结", "袖扣"
        ),
        Categories.BAG to listOf(
            "包包", "托特包", "双肩包", "斜挎包", "单肩包", "手提包", "腋下包", "腰包",
            "钱包", "手袋", "通勤包", "包"
        )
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
        "可爱" to listOf("玩偶", "公仔", "娃娃", "卡通", "可爱", "毛绒"),
        "复古" to listOf("复古", "灯芯绒", "格纹", "针织", "做旧"),
        "甜美" to listOf("蕾丝", "荷叶边", "蝴蝶结", "泡泡袖", "甜美"),
        "度假" to listOf("度假", "海边", "沙滩", "亚麻", "草帽", "编织")
    )

    private val colors = listOf(
        "牛仔蓝", "藏青", "卡其", "米白", "奶白", "杏色", "浅蓝", "深蓝", "宝蓝",
        "雾霾蓝", "灰蓝", "深灰", "浅灰", "酒红", "焦糖", "驼色", "咖啡", "巧克力",
        "墨绿", "军绿", "橄榄绿", "香芋紫", "藕粉", "玫红", "正红", "银色", "金色",
        "黑", "白", "灰", "棕", "蓝", "红", "粉", "绿", "黄", "紫", "橙", "米"
    ).sortedByDescending { it.length }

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
