package com.smartwardrobe.app.recommend

import com.smartwardrobe.app.data.BodyProfile
import com.smartwardrobe.app.data.HolidayInfo
import com.smartwardrobe.app.data.SolarTerm
import com.smartwardrobe.app.data.WeatherCodes
import com.smartwardrobe.app.data.WeatherNow
import com.smartwardrobe.app.model.Categories
import com.smartwardrobe.app.model.ClothingItem
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 规则式穿搭推荐：按体感温度推算"理想保暖度"，再结合降雨/风力/温感标签/节日风格/收藏打分，
 * 从衣橱里挑选上装、下装、外套、鞋子与饰品。
 */
object OutfitRecommender {

    data class Suggestion(
        val outer: ClothingItem? = null,
        val top: ClothingItem? = null,
        val bottom: ClothingItem? = null,
        val shoes: ClothingItem? = null,
        val accessory: ClothingItem? = null,
        val reasons: List<String> = emptyList(),
        val advice: String = "",
        val highlight: String = "",
        val typePlan: List<String> = emptyList(),
        val targetWarmth: Double = 3.0,
        val holidayName: String? = null
    ) {
        /** 这套搭配里实际存在的单品，顺序为外套、上衣、下装、鞋、饰品。 */
        fun items(): List<ClothingItem> =
            listOfNotNull(outer, top, bottom, shoes, accessory)
    }

    fun recommend(
        items: List<ClothingItem>,
        weather: WeatherNow,
        seed: Long,
        holiday: HolidayInfo? = null,
        body: BodyProfile? = null,
        term: SolarTerm? = null,
        preferenceTags: List<String> = emptyList(),
        wornCounts: Map<String, Int> = emptyMap(),
        recentIds: Set<String> = emptySet(),
        avoidIds: Set<String> = emptySet()
    ): Suggestion {
        if (items.isEmpty()) {
            return Suggestion(reasons = listOf("衣橱还是空的，先添加几件常穿的衣服吧"))
        }

        val feels = weather.feelsLike
        val target = targetWarmth(feels) + (body?.warmthBias ?: 0.0)
        val rainy = weather.rainProb >= 45 || WeatherCodes.isRainy(weather.code)
        val windy = weather.wind >= 5.0
        val hot = feels >= 26
        val cold = feels <= 8
        val needOuter = feels < 17 || (feels < 22 && (windy || rainy))
        val holidayTags = holiday?.tags.orEmpty()

        val used = mutableSetOf<String>()

        fun pick(
            categories: List<String>,
            ideal: Double,
            bonusTags: List<String> = emptyList(),
            against: ClothingItem? = null
        ): ClothingItem? {
            val candidates = items.filter { it.category in categories && it.id !in used }
            if (candidates.isEmpty()) return null
            val scored = candidates.map { item ->
                var score = -abs(item.warmth - ideal) * 1.8
                if (bonusTags.any { item.tags.contains(it) }) score += 1.4
                if (rainy && item.tags.contains("防水")) score += 1.6
                if (windy && item.tags.contains("防风")) score += 0.9
                if (hot && item.tags.contains("透气")) score += 0.7
                if (cold && item.tags.contains("保暖")) score += 0.7
                if (holidayTags.any { item.tags.contains(it) }) score += 1.1
                if (preferenceTags.any { item.tags.contains(it) }) score += 1.2
                if (item.favorite) score += 0.35
                if (body != null && body.styles.any { item.tags.contains(it) }) score += 0.6
                // 颜色协调：中性色百搭、同色系加分，撞色略减
                if (against != null) {
                    score += ColorAdvice.harmony(item.colorName, against.colorName) * 1.5
                }
                // 常穿的单品更贴合实际使用习惯，最近刚穿过则适当避开，避免连续重复
                score += (wornCounts[item.id] ?: 0).coerceAtMost(6) * 0.12
                if (item.id in recentIds) score -= 0.9
                // “换一套”时避开当前这套已有的单品
                if (item.id in avoidIds) score -= 2.2
                item to (score + jitter(item.id, seed) * 1.4)
            }.sortedByDescending { it.second }
            // 从得分最高的三件里按种子挑一件，比直接取最高分更有变化
            val pool = scored.take(3)
            val index = (jitter("pool", seed + used.size * 31L) * pool.size)
                .toInt()
                .coerceIn(0, pool.size - 1)
            val best = pool[index].first
            used.add(best.id)
            return best
        }

        val top = pick(listOf(Categories.TOP), target)
        val bottom = pick(Categories.BOTTOMS, target - 0.3, against = top)
        val outer = if (needOuter) {
            pick(
                listOf(Categories.OUTER),
                (target - 1.9).coerceAtLeast(1.0),
                against = top
            )
        } else {
            null
        }
        val shoes = pick(listOf(Categories.SHOES), shoeWarmth(feels), against = bottom)
        val accessory = pick(
            Categories.ACCESSORIES, 2.5,
            when {
                cold -> listOf("保暖", "防风")
                hot -> listOf("遮阳")
                else -> emptyList()
            },
            against = top
        )

        val reasons = baseReasons(weather, holiday)
        ColorAdvice.hint(top?.colorName.orEmpty(), bottom?.colorName.orEmpty())?.let {
            reasons.add("配色：$it")
        }
        if (holiday != null) {
            reasons.add("${holiday.emoji} ${holiday.name} · ${holiday.styleHint}")
        }
        if (term != null) {
            reasons.add("${term.emoji} ${term.name} · ${term.season}")
        }
        if (rainy) reasons.add("降雨概率 ${weather.rainProb}%，已优先挑选防水单品")
        if (windy) reasons.add("风速 ${String.format(Locale.CHINA, "%.1f", weather.wind)} m/s，注意防风")
        if (hot) reasons.add("天气偏热，优先透气面料")
        if (cold) reasons.add("气温偏低，优先保暖面料")
        if (body != null && body.isComplete) {
            reasons.add(
                "已按身材 ${body.heightCm}cm / ${body.weightKg.roundToInt()}kg / ${body.age}岁 微调保暖与版型"
            )
        }

        val missing = mutableListOf<String>()
        if (top == null) missing.add("上衣")
        if (bottom == null) missing.add("裤子/裙子")
        if (needOuter && outer == null) missing.add("外套")
        if (shoes == null) missing.add("鞋子")
        if (missing.isNotEmpty()) {
            reasons.add("衣橱里还没有${missing.joinToString("、")}，点击下方按钮添加")
        }

        val advice = buildString {
            append("今天 ${weather.tMin.roundToInt()}~${weather.tMax.roundToInt()}°C，${WeatherCodes.describe(weather.code)}。")
            append(describe(feels))
            append("。")
            if (rainy) append("出门记得带伞，鞋子尽量选防水款。")
            else if (weather.tMax >= 28) append("注意防晒和补水。")
            if (windy) append("风有点大，外套选防风款更舒服。")
            if (term != null) append("${term.name}：${term.advice}。")
            if (body != null && body.isComplete) append("版型建议：${body.fitHint()}。")
        }

        return Suggestion(
            outer = outer,
            top = top,
            bottom = bottom,
            shoes = shoes,
            accessory = accessory,
            reasons = reasons,
            advice = advice,
            highlight = localHighlight(holiday, term, rainy, cold, hot),
            typePlan = typePlanOf(weather, holiday, body),
            targetWarmth = target,
            holidayName = holiday?.name
        )
    }

    fun baseReasons(weather: WeatherNow, holiday: HolidayInfo?): MutableList<String> {
        val reasons = mutableListOf<String>()
        reasons.add("体感 ${weather.feelsLike.roundToInt()}°C，${describe(weather.feelsLike)}")
        return reasons
    }

    /**
     * 类型级建议：不依赖衣橱里具体有什么，告诉用户今天适合穿哪一类单品。
     */
    fun typePlanOf(
        weather: WeatherNow,
        holiday: HolidayInfo?,
        body: BodyProfile? = null
    ): List<String> {
        val feels = weather.feelsLike
        val rainy = weather.rainProb >= 45 || WeatherCodes.isRainy(weather.code)
        val windy = weather.wind >= 5.0

        val outer = when {
            feels >= 24 -> null
            feels >= 17 -> "薄风衣 / 牛仔夹克"
            feels >= 10 -> "呢大衣 / 厚夹克"
            feels >= 0 -> "羽绒服 / 厚呢大衣"
            else -> "加厚羽绒服"
        }
        val top = when {
            feels >= 28 -> "短袖 T 恤 / 背心"
            feels >= 22 -> "薄长袖 / 衬衫"
            feels >= 14 -> "针织衫 / 卫衣"
            feels >= 6 -> "毛衣 + 加绒内搭"
            else -> "保暖内衣 + 厚毛衣"
        }
        val bottom = when {
            feels >= 28 -> "短裤 / 薄长裤"
            feels >= 18 -> "直筒裤 / 半裙"
            feels >= 8 -> "厚长裤 / 牛仔裤"
            else -> "加绒长裤 / 打底裤"
        }
        val shoes = when {
            rainy -> "防水运动鞋 / 乐福鞋"
            feels >= 26 -> "透气运动鞋 / 凉鞋"
            feels >= 12 -> "运动鞋 / 小白鞋"
            else -> "短靴 / 加绒运动鞋"
        }
        val extra = when {
            holiday != null -> "${holiday.name}应景配饰（丝巾 / 耳饰）"
            windy -> "防风围巾 / 帽子"
            else -> "简约项链 / 手表"
        }

        return buildList {
            if (outer != null) add("外套：$outer")
            add("上衣：$top")
            add("下装：$bottom")
            add("鞋子：$shoes")
            add("配饰：$extra")
            if (body != null) {
                if (body.isComplete) add("版型：${body.fitHint()}")
                body.styleHint()?.let { add("风格：$it") }
            }
        }
    }

    private fun localHighlight(
        holiday: HolidayInfo?,
        term: SolarTerm?,
        rainy: Boolean,
        cold: Boolean,
        hot: Boolean
    ): String = when {
        holiday != null -> "${holiday.emoji} ${holiday.name}应景搭配"
        rainy -> "防水优先，雨天通勤更从容"
        cold -> "加厚外套 + 保暖内搭，暖和不臃肿"
        hot -> "轻薄透气，炎热天也清爽"
        term != null -> "${term.emoji} ${term.name} · ${term.season}舒服穿法"
        else -> "厚薄刚好，日常通勤好搭"
    }

    fun targetWarmth(feelsLike: Double): Double = when {
        feelsLike >= 30 -> 1.0
        feelsLike >= 26 -> 1.4
        feelsLike >= 21 -> 2.2
        feelsLike >= 16 -> 2.9
        feelsLike >= 10 -> 3.6
        feelsLike >= 4 -> 4.2
        feelsLike >= -3 -> 4.7
        else -> 5.0
    }

    private fun shoeWarmth(feelsLike: Double): Double = when {
        feelsLike >= 24 -> 2.0
        feelsLike >= 15 -> 2.8
        feelsLike >= 5 -> 3.5
        else -> 4.5
    }

    private fun describe(feelsLike: Double): String = when {
        feelsLike >= 30 -> "炎热，穿轻薄透气的短袖短裤最舒服"
        feelsLike >= 26 -> "偏热，短袖、薄裙或轻薄长裤就够"
        feelsLike >= 21 -> "舒适，薄长袖或短袖都很合适"
        feelsLike >= 16 -> "微凉，长袖加一件薄外套刚刚好"
        feelsLike >= 10 -> "偏凉，建议毛衣或夹克"
        feelsLike >= 4 -> "较冷，厚外套或呢子大衣更合适"
        feelsLike >= -3 -> "寒冷，羽绒服搭配加厚长裤"
        else -> "严寒，羽绒服 + 保暖内搭，帽子手套都带上"
    }

    /**
     * 依据衣物 id 与随机种子生成 0..1 的抖动值，让"换一套"能在温感相近的单品间轮换。
     */
    private fun jitter(id: String, seed: Long): Double {
        var h = id.hashCode().toLong() * 1_000_003L + seed * 31L
        h = h xor (h ushr 13)
        h *= 0x5DEECE66DL
        h = h xor (h ushr 17)
        return abs(h % 1000L).toDouble() / 1000.0
    }
}
