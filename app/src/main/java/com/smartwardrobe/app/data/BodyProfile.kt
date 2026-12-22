package com.smartwardrobe.app.data

/**
 * 身材与穿衣喜好，用于微调目标保暖度、版型与风格建议。
 */
data class BodyProfile(
    val heightCm: Int = 0,
    val weightKg: Float = 0f,
    val age: Int = 0,
    val styles: List<String> = emptyList()
) {

    val isComplete: Boolean
        get() = heightCm in 120..230 && weightKg in 30f..200f && age in 10..100

    val bmi: Float
        get() {
            if (heightCm <= 0) return 0f
            val meters = heightCm / 100f
            return weightKg / (meters * meters)
        }

    val bmiLabel: String
        get() = when {
            bmi <= 0f -> "未填"
            bmi < 18.5f -> "偏瘦"
            bmi < 24f -> "标准"
            bmi < 28f -> "偏壮"
            else -> "偏丰满"
        }

    /** 年龄偏大或偏瘦的人更怕冷，据此微调目标保暖度。 */
    val warmthBias: Double
        get() = when {
            age >= 55 -> 0.25
            age >= 45 -> 0.15
            bmi > 0f && bmi < 18.5f -> 0.15
            bmi >= 28f -> -0.1
            else -> 0.0
        }

    /** 版型建议：结合身高与体型给一句可执行的话。 */
    fun fitHint(): String = when {
        heightCm >= 180 -> "高个子可以尝试长款外套 + 阔腿裤，比例更利落"
        heightCm in 1..159 -> "小个子优先短款外套 + 高腰下装，显高不拖沓"
        bmi >= 25f -> "V 领、直筒版型更显利落，避免过紧的针织"
        bmi > 0f && bmi < 18.5f -> "用叠穿增加体积感，选有结构感的外套"
        else -> "常规版型即可，注意上下装厚薄平衡"
    }

    /** 穿衣喜好对应的风格建议，未选择时返回 null。 */
    fun styleHint(): String? = when (styles.firstOrNull()) {
        "通勤" -> "通勤优先：衬衫 / 西装裤 / 乐福鞋"
        "休闲" -> "休闲优先：卫衣 / 牛仔裤 / 小白鞋"
        "运动" -> "运动优先：速干上衣 / 束脚裤 / 运动鞋"
        "正式" -> "正式优先：衬衫 / 西裤 / 皮鞋"
        "简约" -> "简约优先：基础色 + 干净线条"
        "甜美" -> "甜美优先：浅色针织 / 半裙 / 小配饰"
        else -> null
    }
}

object StyleOptions {
    val ALL = listOf("通勤", "休闲", "运动", "正式", "简约", "甜美")
}
