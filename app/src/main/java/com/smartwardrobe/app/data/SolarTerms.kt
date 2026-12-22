package com.smartwardrobe.app.data

import java.util.Calendar

/**
 * 一个节气：名称、物候季节、穿搭提示与所在日期。
 */
data class SolarTerm(
    val name: String,
    val season: String,
    val emoji: String,
    val month: Int,
    val day: Int,
    val advice: String
)

/**
 * 内置 2026 / 2027 年二十四节气，用于首页节气提示与默认穿搭建议。
 * 日期为常用近似值，个别年份可能相差一天。
 */
object SolarTerms {

    private val terms2026 = listOf(
        SolarTerm("小寒", "隆冬", "❄️", 1, 5, "小寒进补，头颈和脚踝最怕冷，围巾与厚袜别落下"),
        SolarTerm("大寒", "隆冬", "🧣", 1, 20, "一年最冷的时候，羽绒服 + 加绒裤是通勤标配"),
        SolarTerm("立春", "初春", "🌱", 2, 4, "立春乍暖还寒，洋葱式叠穿最稳妥"),
        SolarTerm("雨水", "初春", "🌧️", 2, 18, "雨水渐多，备一双防水鞋和一把折叠伞"),
        SolarTerm("惊蛰", "仲春", "🐛", 3, 5, "惊蛰回暖但早晚温差大，薄外套先别收"),
        SolarTerm("春分", "仲春", "🌸", 3, 20, "昼夜均分，薄外套 + 长袖衬衫刚好"),
        SolarTerm("清明", "暮春", "🌿", 4, 5, "清明多雨，踏青选防水鞋与防风外套"),
        SolarTerm("谷雨", "暮春", "🌾", 4, 20, "谷雨湿气重，速干透气的面料更舒服"),
        SolarTerm("立夏", "初夏", "☀️", 5, 5, "立夏转热，轻薄棉麻可以上场了"),
        SolarTerm("小满", "初夏", "🌤️", 5, 21, "小满湿热，浅色透气衣物更清爽"),
        SolarTerm("芒种", "仲夏", "🌦️", 6, 5, "芒种闷热多雨，速干 + 防水是关键词"),
        SolarTerm("夏至", "仲夏", "🌞", 6, 21, "夏至日长，防晒帽与冰袖安排上"),
        SolarTerm("小暑", "盛夏", "🔥", 7, 7, "小暑炎热，宽松浅色 + 草帽更降温"),
        SolarTerm("大暑", "盛夏", "🥤", 7, 23, "大暑最热，轻薄短打，注意补水防晒"),
        SolarTerm("立秋", "初秋", "🍃", 8, 7, "立秋暑气未消，早晚可加一件薄衫"),
        SolarTerm("处暑", "初秋", "🌤️", 8, 23, "处暑转凉，长袖与薄外套可以备上"),
        SolarTerm("白露", "仲秋", "💧", 9, 7, "白露生凉，披肩或薄针织很实用"),
        SolarTerm("秋分", "仲秋", "🍂", 9, 23, "秋分凉爽，衬衫 + 薄外套层次感刚好"),
        SolarTerm("寒露", "深秋", "🥶", 10, 8, "寒露脚不露，袜子与短靴该登场了"),
        SolarTerm("霜降", "深秋", "🌫️", 10, 23, "霜降转寒，呢大衣与厚针织安排上"),
        SolarTerm("立冬", "初冬", "🧥", 11, 7, "立冬进补，羽绒服与加绒裤可以备好"),
        SolarTerm("小雪", "初冬", "🌨️", 11, 22, "小雪渐冷，围巾手套别忘带"),
        SolarTerm("大雪", "仲冬", "❄️", 12, 7, "大雪寒深，厚外套 + 保暖内搭最踏实"),
        SolarTerm("冬至", "仲冬", "🥟", 12, 21, "冬至数九，最厚的那件该出场了")
    )

    private val terms2027 = listOf(
        SolarTerm("小寒", "隆冬", "❄️", 1, 5, "小寒进补，头颈和脚踝最怕冷，围巾与厚袜别落下"),
        SolarTerm("大寒", "隆冬", "🧣", 1, 20, "一年最冷的时候，羽绒服 + 加绒裤是通勤标配"),
        SolarTerm("立春", "初春", "🌱", 2, 4, "立春乍暖还寒，洋葱式叠穿最稳妥"),
        SolarTerm("雨水", "初春", "🌧️", 2, 19, "雨水渐多，备一双防水鞋和一把折叠伞"),
        SolarTerm("惊蛰", "仲春", "🐛", 3, 6, "惊蛰回暖但早晚温差大，薄外套先别收"),
        SolarTerm("春分", "仲春", "🌸", 3, 21, "昼夜均分，薄外套 + 长袖衬衫刚好"),
        SolarTerm("清明", "暮春", "🌿", 4, 5, "清明多雨，踏青选防水鞋与防风外套"),
        SolarTerm("谷雨", "暮春", "🌾", 4, 20, "谷雨湿气重，速干透气的面料更舒服"),
        SolarTerm("立夏", "初夏", "☀️", 5, 6, "立夏转热，轻薄棉麻可以上场了"),
        SolarTerm("小满", "初夏", "🌤️", 5, 21, "小满湿热，浅色透气衣物更清爽"),
        SolarTerm("芒种", "仲夏", "🌦️", 6, 6, "芒种闷热多雨，速干 + 防水是关键词"),
        SolarTerm("夏至", "仲夏", "🌞", 6, 21, "夏至日长，防晒帽与冰袖安排上"),
        SolarTerm("小暑", "盛夏", "🔥", 7, 7, "小暑炎热，宽松浅色 + 草帽更降温"),
        SolarTerm("大暑", "盛夏", "🥤", 7, 23, "大暑最热，轻薄短打，注意补水防晒"),
        SolarTerm("立秋", "初秋", "🍃", 8, 8, "立秋暑气未消，早晚可加一件薄衫"),
        SolarTerm("处暑", "初秋", "🌤️", 8, 23, "处暑转凉，长袖与薄外套可以备上"),
        SolarTerm("白露", "仲秋", "💧", 9, 8, "白露生凉，披肩或薄针织很实用"),
        SolarTerm("秋分", "仲秋", "🍂", 9, 23, "秋分凉爽，衬衫 + 薄外套层次感刚好"),
        SolarTerm("寒露", "深秋", "🥶", 10, 8, "寒露脚不露，袜子与短靴该登场了"),
        SolarTerm("霜降", "深秋", "🌫️", 10, 24, "霜降转寒，呢大衣与厚针织安排上"),
        SolarTerm("立冬", "初冬", "🧥", 11, 8, "立冬进补，羽绒服与加绒裤可以备好"),
        SolarTerm("小雪", "初冬", "🌨️", 11, 22, "小雪渐冷，围巾手套别忘带"),
        SolarTerm("大雪", "仲冬", "❄️", 12, 7, "大雪寒深，厚外套 + 保暖内搭最踏实"),
        SolarTerm("冬至", "仲冬", "🥟", 12, 22, "冬至数九，最厚的那件该出场了")
    )

    private fun termsFor(year: Int): List<SolarTerm> = when (year) {
        2027 -> terms2027
        else -> terms2026
    }

    /** 今天所处的节气（以最近一个已到来的节气为准）。 */
    fun today(calendar: Calendar = Calendar.getInstance()): SolarTerm {
        val month = calendar.get(Calendar.MONTH) + 1
        val day = calendar.get(Calendar.DAY_OF_MONTH)
        val current = termsFor(calendar.get(Calendar.YEAR))
            .filter { it.month * 100 + it.day <= month * 100 + day }
            .maxByOrNull { it.month * 100 + it.day }
        return current ?: termsFor(calendar.get(Calendar.YEAR) - 1).last()
    }

    /** 下一个节气距离今天的天数；今天正好是节气时返回 0。 */
    fun daysToNext(calendar: Calendar = Calendar.getInstance()): Pair<SolarTerm, Int> {
        val today = (calendar.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val year = today.get(Calendar.YEAR)
        val candidates = termsFor(year).map { year to it } +
                termsFor(year + 1).map { year + 1 to it }
        val nearest = candidates.mapNotNull { (termYear, term) ->
            val date = (today.clone() as Calendar).apply {
                clear()
                set(termYear, term.month - 1, term.day)
            }
            val days = ((date.timeInMillis - today.timeInMillis) / DAY_MILLIS).toInt()
            if (days >= 0) term to days else null
        }.minByOrNull { it.second }
        return nearest ?: (termsFor(year).first() to 0)
    }

    /** 首页节气角标文案，例如「❄️ 大雪 · 仲冬 · 距冬至还有 1 天」。 */
    fun todayText(): String {
        val term = today()
        val (next, days) = daysToNext()
        return if (days == 0) {
            "${term.emoji} ${term.name} · ${term.season} · 今日交节"
        } else {
            "${term.emoji} ${term.name} · ${term.season} · 距${next.name}还有 $days 天"
        }
    }

    private const val DAY_MILLIS = 24 * 60 * 60 * 1000L
}
