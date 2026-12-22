package com.smartwardrobe.app.data

import java.util.Locale
import kotlin.math.roundToInt

/**
 * 未启用 AI 时的本地默认建议：按体感温度分层给出穿衣、面料与搭配建议，
 * 并叠加节气物候提示，保证任何时候打开应用都有可执行的建议。
 */
object DefaultAdvice {

    /** 按体感温度给出温度分层建议。 */
    fun temperatureBand(feelsLike: Double): String = when {
        feelsLike >= 30 ->
            "体感 ${feelsLike.roundToInt()}°C，炎热。短袖 / 背心配短裤或薄裙，选棉麻、真丝等透气面料，随身带件薄开衫应付空调房。"
        feelsLike >= 26 ->
            "体感 ${feelsLike.roundToInt()}°C，偏热。短袖、薄衬衫或连衣裙即可，浅色更清爽，注意防晒。"
        feelsLike >= 21 ->
            "体感 ${feelsLike.roundToInt()}°C，舒适。薄长袖、T 恤或衬衫都合适，下装配直筒裤或半裙。"
        feelsLike >= 16 ->
            "体感 ${feelsLike.roundToInt()}°C，微凉。长袖 + 薄外套（风衣 / 牛仔夹克）刚好，早晚可加一条薄围巾。"
        feelsLike >= 10 ->
            "体感 ${feelsLike.roundToInt()}°C，偏凉。针织衫或卫衣打底，外搭夹克 / 薄呢大衣，下装选厚长裤。"
        feelsLike >= 4 ->
            "体感 ${feelsLike.roundToInt()}°C，较冷。毛衣 + 呢大衣或厚夹克，配加绒长裤，脚上换短靴。"
        feelsLike >= -3 ->
            "体感 ${feelsLike.roundToInt()}°C，寒冷。保暖内衣 + 厚毛衣 + 羽绒服，加绒裤与厚袜一起上，帽子手套别忘。"
        else ->
            "体感 ${feelsLike.roundToInt()}°C，严寒。最厚的羽绒服 + 抓绒内搭，围巾、帽子、手套和厚底鞋全套装备。"
    }

    /** 只给一句面料 / 版型的补充建议，用于精简展示。 */
    fun fabricHint(feelsLike: Double): String = when {
        feelsLike >= 26 -> "面料优先棉麻、真丝与速干材质，宽松版型更透气。"
        feelsLike >= 16 -> "棉质或薄针织最舒服，叠穿方便随时增减。"
        feelsLike >= 4 -> "羊毛、灯芯绒与防风面料更扛凉，注意内薄外厚。"
        else -> "抓绒、羽绒与加厚针织优先，重点护住头颈和脚踝。"
    }

    /**
     * 组合出完整的默认建议：节气 + 温度 + 降雨/风力 + 身材版型。
     */
    fun compose(
        weather: WeatherNow,
        body: BodyProfile?,
        term: SolarTerm? = null
    ): String {
        val feels = weather.feelsLike
        val lines = mutableListOf<String>()
        term?.let { lines.add("节气提示：${it.advice}") }
        lines.add(temperatureBand(feels))
        if (weather.rainProb >= 45 || WeatherCodes.isRainy(weather.code)) {
            lines.add("降雨概率 ${weather.rainProb}%，出门带伞，鞋子优先防水款。")
        }
        if (weather.wind >= 5.0) {
            lines.add("风速 ${String.format(Locale.CHINA, "%.1f", weather.wind)} m/s，外套选防风面料更扛风。")
        }
        if (body != null && body.isComplete) {
            lines.add("版型：${body.fitHint()}。")
        }
        return lines.joinToString("\n")
    }

    /** 头像区的一句话总结，用于首页角标或通知式提示。 */
    fun summary(weather: WeatherNow, term: SolarTerm?): String {
        val feels = weather.feelsLike.roundToInt()
        val season = term?.season ?: "今日"
        return when {
            feels >= 30 -> "$season · ${feels}° 炎热，轻薄透气为主"
            feels >= 26 -> "$season · ${feels}° 偏热，短袖薄衫即可"
            feels >= 21 -> "$season · ${feels}° 舒适，薄长袖刚好"
            feels >= 16 -> "$season · ${feels}° 微凉，记得带件薄外套"
            feels >= 10 -> "$season · ${feels}° 偏凉，针织 + 夹克"
            feels >= 4 -> "$season · ${feels}° 较冷，呢大衣上身"
            else -> "$season · ${feels}° 寒冷，羽绒服 + 保暖内搭"
        }
    }
}
