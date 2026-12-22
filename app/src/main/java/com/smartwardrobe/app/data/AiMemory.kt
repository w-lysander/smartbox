package com.smartwardrobe.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** 压缩后的对话上下文：保留长期摘要和最近几轮原文。 */
data class ChatContext(
    val summary: String,
    val turns: List<ChatTurn>,
    val compacted: Boolean
)

/**
 * 本地对话记忆。上下文接近上限时，把旧对话与已有摘要一起整理成新摘要，
 * 只保留最近几轮原文，避免直接丢弃用户偏好。
 */
object AiMemory {

    private const val LOCAL_HISTORY_BUDGET = 760
    private const val CLOUD_HISTORY_BUDGET = 6000
    private val compactMutex = Mutex()

    fun history(prefs: Prefs): List<ChatTurn> {
        val raw = prefs.aiChatHistory
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val text = item.optString("text").trim()
                    if (text.isNotBlank()) {
                        add(ChatTurn(item.optBoolean("fromUser"), text))
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveHistory(prefs: Prefs, turns: List<ChatTurn>) {
        val array = JSONArray()
        // 只按 token 预算压缩，不能因消息条数上限提前丢掉尚未摘要的原文。
        val retained = turns.dropWhile { !it.fromUser }
        retained.forEach { turn ->
            array.put(
                JSONObject()
                    .put("fromUser", turn.fromUser)
                    .put("text", turn.text)
            )
        }
        prefs.aiChatHistory = array.toString()
    }

    /** 保守估算 token：中文按 1 字约 1 token，英文按约 4 字符 1 token。 */
    fun estimateTokens(text: String): Int {
        var weight = 0
        text.forEach { char -> weight += if (char.code < 128) 1 else 3 }
        return weight / 3 + 4
    }

    suspend fun prepare(
        prefs: Prefs,
        config: AiConfig,
        turns: List<ChatTurn>,
        localModel: Boolean
    ): ChatContext {
        val existing = prefs.aiChatSummary.trim()
        val budget = if (localModel) LOCAL_HISTORY_BUDGET else CLOUD_HISTORY_BUDGET
        val used = estimateTokens(existing) + turns.sumOf { estimateTokens(it.text) + 6 }
        if (used <= budget) return ChatContext(existing, turns, false)

        compactMutex.withLock {
            if (turns.isEmpty()) return ChatContext(existing, turns, false)
            val reserve = (budget * 0.48).toInt()
            val kept = ArrayList<ChatTurn>()
            var cost = 0
            for (turn in turns.asReversed()) {
                val next = estimateTokens(turn.text) + 6
                if (kept.isNotEmpty() && cost + next > reserve) break
                // 最新用户消息在输入处已限制长度；这里不再静默截断原文。
                kept.add(turn)
                cost += next
                if (cost > reserve) break
            }
            kept.reverse()
            while (kept.firstOrNull()?.fromUser == false) kept.removeAt(0)
            if (kept.size >= turns.size) return ChatContext(existing, turns, false)
            val old = turns.dropLast(kept.size)
            val summary = if (old.isEmpty()) existing else summarize(config, existing, old, localModel)
            prefs.aiChatSummary = summary
            saveHistory(prefs, kept)
            return ChatContext(summary, kept, true)
        }
    }

    /** 聊天时能感知城市、身材、风格、当前天气、衣橱与旧对话摘要。 */
    fun systemPrompt(
        prefs: Prefs,
        repository: WardrobeRepository,
        summary: String,
        localModel: Boolean
    ): String {
        val body = prefs.bodyProfile()
        val weather = prefs.cachedWeather()?.takeIf { it.city == prefs.cityName }
        val items = repository.all()
        return buildString {
            append("你是「拾衣」里的穿搭助手，回答简短、口语化，用中文回答，不要输出 Markdown。")
            append("回答要利用下面的用户资料，资料不足时不要编造。")
            append("遇到穿搭、出门、天气的问题，要结合下面的温度和降雨说明，并主动提醒是否需要带伞。")
            append("\n通勤地点：").append(prefs.cityName)
            if (body.isComplete) {
                append("\n身材：身高").append(body.heightCm).append("cm，体重")
                    .append(body.weightKg.roundToInt()).append("kg，年龄").append(body.age).append("岁")
                append("，").append(body.fitHint())
            }
            if (body.styles.isNotEmpty()) append("\n穿衣喜好：").append(body.styles.joinToString("、"))
            if (weather != null) {
                append("\n当前天气：").append(weather.city)
                    .append("，").append(weather.temp.roundToInt()).append("℃，体感")
                    .append(weather.feelsLike.roundToInt()).append("℃，")
                    .append(WeatherCodes.describe(weather.code))
                    .append("，降雨").append(weather.rainProb).append("%")
                    .append("，风速").append(String.format(Locale.CHINA, "%.1f", weather.wind)).append("m/s")
                if (!isToday(weather.updatedAt)) {
                    append("（这条天气不是今天的，回答时提醒用户到首页刷新天气）")
                }
                append("\n带伞建议：")
                    .append(if (needsUmbrella(weather)) "今天需要带伞" else "今天不需要带伞")
            } else {
                append("\n当前天气：暂无数据，提醒用户到首页刷新天气后再判断是否带伞")
            }
            append("\n衣橱：").append(items.size).append("件")
            if (items.isNotEmpty()) {
                val counts = items.groupBy { it.category }
                    .mapValues { it.value.size }
                    .filterValues { it > 0 }
                append("（").append(counts.entries.joinToString("、") { "${it.key}${it.value}件" }).append("）")
                val candidates = items.sortedByDescending { it.favorite }.take(if (localModel) 8 else 16)
                append("\n部分衣物（名称/类别/保暖/颜色）：")
                candidates.forEach { item ->
                    append("\n- ").append(item.name.take(if (localModel) 12 else 18))
                        .append('/').append(item.category)
                        .append('/').append(item.warmth).append('/')
                        .append(item.colorName.ifBlank { "未填" }.take(8))
                }
                if (items.size > candidates.size) append("\n其余衣物可建议用户到衣橱查看。")
            }
            if (summary.isNotBlank()) {
                append("\n旧对话摘要（自动整理，回答时需参考）：\n").append(summary)
            }
        }
    }

    /** 天气缓存是否属于今天，跨天后要提醒用户刷新。 */
    fun isToday(timestamp: Long): Boolean {
        val format = SimpleDateFormat("yyyyMMdd", Locale.CHINA)
        return format.format(Date(timestamp)) == format.format(Date())
    }

    /** 降雨概率或天气码任一达到降雨条件，就建议带伞。 */
    fun needsUmbrella(weather: WeatherNow): Boolean =
        weather.rainProb >= 40 || WeatherCodes.isRainy(weather.code)

    private suspend fun summarize(
        config: AiConfig,
        existing: String,
        oldTurns: List<ChatTurn>,
        localModel: Boolean
    ): String {
        val previous = existing.take(650)
        val totalSourceBudget = if (localModel) 1100 else 5000
        val transcriptBudget = (totalSourceBudget - estimateTokens(previous)).coerceAtLeast(300)
        val lines = ArrayList<String>()
        var transcriptTokens = 0
        for (turn in oldTurns.asReversed()) {
            val role = if (turn.fromUser) "用户" else "助手"
            val line = "$role：${turn.text.take(if (localModel) 90 else 500)}"
            val cost = estimateTokens(line)
            if (lines.isNotEmpty() && transcriptTokens + cost > transcriptBudget) break
            lines.add(line)
            transcriptTokens += cost
            if (transcriptTokens >= transcriptBudget) break
        }
        lines.reverse()
        val source = buildString {
            if (previous.isNotBlank()) append("已有摘要：\n").append(previous).append("\n")
            append("旧对话：\n").append(lines.joinToString("\n"))
        }
        val result = try {
            AiOutfitService().summarizeMemory(config, source, localModel)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ""
        }
        val cleaned = result.replace("```", "").trim().take(650)
        if (cleaned.isNotBlank()) return cleaned
        // 摘要模型失败时也要压缩，保留最近的用户陈述，不能让对话直接中断
        val fallback = oldTurns.filter { it.fromUser }.takeLast(6)
            .joinToString("；") { it.text.take(60) }
        return listOf(existing, fallback)
            .filter { it.isNotBlank() }
            .joinToString("；")
            .takeLast(650)
    }
}
