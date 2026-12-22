package com.smartwardrobe.app.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class HolidayInfo(
    val name: String,
    val month: Int,
    val day: Int,
    val emoji: String,
    val tags: List<String>,
    val styleHint: String
)

data class UpcomingHoliday(
    val info: HolidayInfo,
    val daysUntil: Int,
    val dateText: String
)

/**
 * 内置节假日日历（2026 / 2027，含农历节日），用于节日穿搭推荐。
 */
object Holidays {

    private val fixed = listOf(
        HolidayInfo("元旦", 1, 1, "🎉", listOf("聚会", "喜庆", "正式"), "新年新气象，可以穿得精神一点"),
        HolidayInfo("情人节", 2, 14, "🌹", listOf("约会", "精致", "正式"), "约会日，挑一套精致有心的"),
        HolidayInfo("妇女节", 3, 8, "🌷", listOf("通勤", "正式"), "给自己一点仪式感"),
        HolidayInfo("清明节", 4, 5, "🌿", listOf("休闲", "防水", "防风"), "踏青出行，舒适防水更合适"),
        HolidayInfo("劳动节", 5, 1, "🌞", listOf("休闲", "运动", "舒适"), "假期出游，轻松舒适为主"),
        HolidayInfo("儿童节", 6, 1, "🎈", listOf("休闲", "活泼"), "今天可以活泼一点"),
        HolidayInfo("教师节", 9, 10, "📚", listOf("正式", "通勤"), "稳妥得体的一天"),
        HolidayInfo("国庆节", 10, 1, "🇨🇳", listOf("休闲", "运动", "出行"), "长假出行，舒适耐走最重要"),
        HolidayInfo("万圣夜", 10, 31, "🎃", listOf("聚会", "个性"), "今晚适合一点小心机"),
        HolidayInfo("平安夜", 12, 24, "🎄", listOf("聚会", "约会"), "聚会夜，穿得亮眼一点"),
        HolidayInfo("圣诞节", 12, 25, "🎅", listOf("聚会", "喜庆", "正式"), "节日氛围感可以拉满")
    )

    private val lunar = mapOf(
        2026 to listOf(
            HolidayInfo("春节", 2, 17, "🧧", listOf("喜庆", "保暖", "正式"), "走亲访友，红色或新中式最应景"),
            HolidayInfo("元宵节", 3, 3, "🏮", listOf("喜庆", "休闲"), "团圆日，温暖喜庆一点"),
            HolidayInfo("端午节", 6, 19, "🍃", listOf("休闲", "透气"), "清爽舒适，方便出门"),
            HolidayInfo("七夕", 8, 19, "🌌", listOf("约会", "精致", "正式"), "浪漫一点，精致一点"),
            HolidayInfo("中秋节", 9, 25, "🌕", listOf("家庭", "正式", "保暖"), "团圆赏月，温和体面")
        ),
        2027 to listOf(
            HolidayInfo("春节", 2, 6, "🧧", listOf("喜庆", "保暖", "正式"), "走亲访友，红色或新中式最应景"),
            HolidayInfo("端午节", 6, 9, "🍃", listOf("休闲", "透气"), "清爽舒适，方便出门"),
            HolidayInfo("中秋节", 9, 15, "🌕", listOf("家庭", "正式", "保暖"), "团圆赏月，温和体面")
        )
    )

    private data class Entry(val info: HolidayInfo, val year: Int)

    private fun entriesFor(year: Int): List<Entry> {
        val list = fixed.map { Entry(it, year) }.toMutableList()
        lunar[year]?.forEach { list.add(Entry(it, year)) }
        list.sortBy { it.info.month * 100 + it.info.day }
        return list
    }

    /**
     * 返回未来 withinDays 天内最近的节日；今天就是节日时 daysUntil = 0。
     */
    fun upcoming(withinDays: Int = 21): UpcomingHoliday? {
        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val year = today.get(Calendar.YEAR)
        val candidates = entriesFor(year) + entriesFor(year + 1)
        val best = candidates.mapNotNull { entry ->
            val date = Calendar.getInstance().apply {
                clear()
                set(entry.year, entry.info.month - 1, entry.info.day)
            }
            val days = ((date.timeInMillis - today.timeInMillis) / DAY_MILLIS).toInt()
            if (days in 0..withinDays) entry to days else null
        }.minByOrNull { it.second } ?: return null

        val info = best.first.info
        return UpcomingHoliday(info, best.second, "${info.month}月${info.day}日")
    }

    fun todayInfo(): HolidayInfo? = upcoming(0)?.info

    fun dateTextOf(timestamp: Long): String =
        SimpleDateFormat("M月d日 EEE", Locale.CHINA).format(Date(timestamp))

    private const val DAY_MILLIS = 24 * 60 * 60 * 1000L
}
