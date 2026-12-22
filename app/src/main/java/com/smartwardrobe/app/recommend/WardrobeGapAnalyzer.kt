package com.smartwardrobe.app.recommend

import com.smartwardrobe.app.data.HolidayInfo
import com.smartwardrobe.app.data.WeatherNow
import com.smartwardrobe.app.model.Categories
import com.smartwardrobe.app.model.ClothingItem
import java.util.Calendar
import kotlin.math.roundToInt

data class PurchaseAdvice(
    val emoji: String,
    val title: String,
    val category: String,
    val reason: String,
    val priority: Int
)

/**
 * 衣橱缺口分析：从品类覆盖、保暖层次、功能标签、颜色与节日氛围推导"值得补货"的单品。
 */
object WardrobeGapAnalyzer {

    fun analyze(
        items: List<ClothingItem>,
        weather: WeatherNow?,
        holiday: HolidayInfo?
    ): List<PurchaseAdvice> {
        if (items.isEmpty()) {
            return listOf(
                PurchaseAdvice("👕", "先搭一套基础衣橱", "上衣", "从 3 件上衣、2 条裤子、1 件外套、2 双鞋开始，覆盖大多数场景", 1),
                PurchaseAdvice("💍", "加一点基础首饰", "饰品", "简约项链 + 小耳饰，最少的投入提升整套完成度", 1),
                PurchaseAdvice("👜", "一个通勤包", "包包", "能装电脑的托特包最实用", 2)
            )
        }

        val counts = Categories.ALL.associateWith { category -> items.count { it.category == category } }
        val topCount = counts[Categories.TOP] ?: 0
        val bottomCount = (counts[Categories.PANTS] ?: 0) + (counts[Categories.SKIRT] ?: 0)
        val outerCount = counts[Categories.OUTER] ?: 0
        val shoesCount = counts[Categories.SHOES] ?: 0
        val accessoryCount = Categories.ACCESSORIES.sumOf { counts[it] ?: 0 }
        val bagCount = counts[Categories.BAG] ?: 0
        val allTags = items.flatMap { it.tags }.toSet()
        val warmthList = items.map { it.warmth }
        val month = Calendar.getInstance().get(Calendar.MONTH) + 1
        val feels = weather?.feelsLike ?: 18.0
        val coldSeason = feels < 12 || month in listOf(11, 12, 1, 2, 3)

        val advices = mutableListOf<PurchaseAdvice>()

        // 基础品类覆盖
        if (topCount < 3) {
            advices.add(
                PurchaseAdvice(
                    "👕", "基础上衣不够", "上衣",
                    "目前只有 $topCount 件上衣，建议保持 3 件以上：打底 + 通勤 + 休闲", 1
                )
            )
        }
        if (bottomCount < 2) {
            advices.add(
                PurchaseAdvice(
                    "👖", "下装偏少", "裤子 / 裙子",
                    "只有 $bottomCount 件下装，先补一条百搭直筒裤或半裙更方便轮换", 1
                )
            )
        }
        if (outerCount == 0) {
            advices.add(
                PurchaseAdvice(
                    "🧥", "缺一件外套", "外套",
                    if (coldSeason) "当前季节早晚温差大，先备一件薄外套或风衣" else "空调房和早晚温差场景都需要一件薄外套",
                    if (coldSeason) 1 else 2
                )
            )
        } else if (outerCount < 2) {
            advices.add(
                PurchaseAdvice(
                    "🧥", "外套层次单一", "外套",
                    "建议区分薄外套（春秋）和厚外套（冬季），应对不同温度", 2
                )
            )
        }
        if (shoesCount < 2) {
            advices.add(
                PurchaseAdvice(
                    "👟", "鞋子不够轮换", "鞋子",
                    "建议一双通勤鞋 + 一双休闲运动鞋，耐走也更好搭", 1
                )
            )
        }

        // 功能标签
        val shoeItems = items.filter { it.category == Categories.SHOES }
        if (shoeItems.none { it.tags.contains("防水") }) {
            val rainy = (weather?.rainProb ?: 0) >= 40
            advices.add(
                PurchaseAdvice(
                    "☔", "缺一双防水鞋", "鞋子",
                    if (rainy) "今天降雨概率 ${weather?.rainProb}%，一双防水通勤鞋很实用"
                    else "雨季或临时下雨时，防水/易打理的鞋更从容",
                    if (rainy) 1 else 2
                )
            )
        }
        if (coldSeason && allTags.none { it == "防风" }) {
            advices.add(
                PurchaseAdvice("🌬️", "缺防风单品", "外套", "降温或大风天，防风面料比单纯加厚更有效", 2)
            )
        }
        if (allTags.none { it == "正式" }) {
            advices.add(
                PurchaseAdvice("👔", "缺正式单品", "上衣 / 鞋子", "面试、见客户时建议备一件衬衫 + 一双皮鞋", 2)
            )
        }
        if (allTags.none { it == "运动" }) {
            advices.add(
                PurchaseAdvice("🏃", "缺运动装", "上衣 / 裤子", "周末运动或居家，速干上衣 + 运动裤更舒服", 2)
            )
        }

        // 首饰与包
        if (accessoryCount == 0) {
            advices.add(
                PurchaseAdvice(
                    "💍", "首饰基本空缺", "饰品",
                    "一条简约项链 + 一对小耳饰 + 一块手表，是最通用的三件套", 1
                )
            )
        } else if (accessoryCount < 2) {
            advices.add(
                PurchaseAdvice("💍", "配饰可以再丰富", "饰品", "试试腰带、丝巾或手表，换季时很好搭", 2)
            )
        }
        if (bagCount == 0) {
            advices.add(
                PurchaseAdvice("👜", "缺通勤包", "包包", "一个能装电脑的托特包 + 一个休闲斜挎包最实用", 2)
            )
        }

        // 保暖层次
        if (coldSeason && (warmthList.maxOrNull() ?: 0) < 4) {
            advices.add(
                PurchaseAdvice("🧣", "缺保暖厚款", "外套", "冬天需要一件厚外套或羽绒服，最好带防风面料", 1)
            )
        }
        if ((warmthList.minOrNull() ?: 5) > 2) {
            advices.add(
                PurchaseAdvice("👚", "缺轻薄内搭", "上衣", "夏季或室内暖气场景，需要薄款 T 恤/背心", 2)
            )
        }

        // 颜色体系
        val colors = items.mapNotNull { item -> item.colorName.takeIf { it.isNotBlank() } }.distinct()
        if (colors.size in 1..2) {
            advices.add(
                PurchaseAdvice("🎨", "基础色不全", "上衣 / 裤子", "补充黑、白、米色基础款，搭配成功率明显更高", 2)
            )
        }

        // 节日应景
        if (holiday != null) {
            advices.add(
                PurchaseAdvice(
                    holiday.emoji, "${holiday.name}应景单品", "饰品",
                    "${holiday.styleHint}；可考虑应景的丝巾、胸针或耳饰", 1
                )
            )
        }

        return advices.sortedBy { it.priority }.take(10)
    }

    fun completeness(items: List<ClothingItem>): Int {
        if (items.isEmpty()) return 0
        val counts = Categories.ALL.associateWith { category -> items.count { it.category == category } }
        val bottoms = (counts[Categories.PANTS] ?: 0) + (counts[Categories.SKIRT] ?: 0)
        var score = 0.0
        score += minOf(counts[Categories.TOP] ?: 0, 3) / 3.0 * 25
        score += minOf(bottoms, 2) / 2.0 * 20
        score += minOf(counts[Categories.OUTER] ?: 0, 2) / 2.0 * 20
        score += minOf(counts[Categories.SHOES] ?: 0, 2) / 2.0 * 15
        score += minOf(Categories.ACCESSORIES.sumOf { counts[it] ?: 0 }, 2) / 2.0 * 10
        score += if ((counts[Categories.BAG] ?: 0) > 0) 10 else 0
        return score.roundToInt().coerceIn(0, 100)
    }
}
