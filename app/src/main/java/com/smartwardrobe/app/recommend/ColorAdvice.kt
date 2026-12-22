package com.smartwardrobe.app.recommend

/**
 * 颜色搭配建议：中性色百搭、同色系协调、对比色点睛。
 * 颜色来自衣物录入或图片识别结果，识别不出时不做判断。
 */
object ColorAdvice {

    private val NEUTRALS = listOf(
        "黑", "白", "灰", "米", "卡其", "驼", "藏青", "牛仔", "银", "金", "裸", "棕"
    )
    private val WARM = listOf("红", "橙", "黄", "粉", "棕", "驼", "米", "焦糖", "酒红")
    private val COOL = listOf("蓝", "绿", "紫", "青", "藏青", "牛仔")

    fun isNeutral(color: String): Boolean =
        color.isNotBlank() && NEUTRALS.any { color.contains(it) }

    fun sameFamily(a: String, b: String): Boolean {
        fun family(color: String): Int = when {
            WARM.any { color.contains(it) } -> 1
            COOL.any { color.contains(it) } -> 2
            else -> 0
        }
        val fa = family(a)
        val fb = family(b)
        return fa != 0 && fa == fb
    }

    /** 两件单品的颜色协调分，用于推荐打分。 */
    fun harmony(a: String, b: String): Double {
        if (a.isBlank() || b.isBlank()) return 0.0
        if (isNeutral(a) || isNeutral(b)) return 0.45
        if (a == b) return 0.3
        if (sameFamily(a, b)) return 0.35
        return -0.1
    }

    /** 给用户看的配色说明。 */
    fun hint(topColor: String, bottomColor: String): String? = when {
        topColor.isBlank() || bottomColor.isBlank() -> null
        isNeutral(topColor) && isNeutral(bottomColor) ->
            "$topColor + $bottomColor，中性色干净耐看"
        isNeutral(topColor) || isNeutral(bottomColor) ->
            "用${if (isNeutral(topColor)) topColor else bottomColor}压住亮色，整体更稳"
        sameFamily(topColor, bottomColor) ->
            "同色系 $topColor + $bottomColor，层次自然"
        else -> "$topColor + $bottomColor，撞色点睛"
    }
}
