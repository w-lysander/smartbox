package com.smartwardrobe.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.smartwardrobe.app.model.Categories
import com.smartwardrobe.app.model.ClothingItem
import com.smartwardrobe.app.model.ClothingTags
import com.smartwardrobe.app.recommend.ClothingDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.Locale
import kotlin.math.roundToInt

data class AiOutfit(
    val outerId: String? = null,
    val topId: String? = null,
    val bottomId: String? = null,
    val shoesId: String? = null,
    val accessoryId: String? = null,
    val advice: String = "",
    val highlight: String = ""
)

/** 批量整理衣橱时，单件衣物得到的分类与标签结果。 */
data class AiTagDraft(
    val id: String,
    val category: String,
    val tags: List<String>,
    val warmth: Int,
    val color: String
)

/**
 * 兼容 OpenAI Chat Completions 的大模型穿搭推荐。
 */
class AiOutfitService {

    suspend fun recommend(
        config: AiConfig,
        weather: WeatherNow,
        holidayName: String?,
        items: List<ClothingItem>,
        body: BodyProfile? = null,
        termName: String? = null,
        termAdvice: String? = null,
        baseline: String? = null,
        memorySummary: String = ""
    ): AiOutfit = withContext(Dispatchers.IO) {
        requireDeliverable(config)

        val localModel = LocalLlm.isActive()
        val candidates = recommendationCandidates(items, weather, body, localModel)
        val wardrobe = candidates.joinToString("\n") { wardrobeLine(it, localModel) }
        val weatherText = "城市${weather.city}，气温${weather.temp.roundToInt()}℃，体感${weather.feelsLike.roundToInt()}℃，" +
                "${WeatherCodes.describe(weather.code)}，降雨概率${weather.rainProb}%，" +
                "风速${String.format(Locale.CHINA, "%.1f", weather.wind)}m/s"
        val prompt = buildString {
            append("天气：").append(weatherText).append("\n")
            if (termName != null) {
                append("节气：").append(termName)
                if (!termAdvice.isNullOrBlank()) {
                    append("，穿衣要点：").append(termAdvice.take(if (localModel) 90 else 600))
                }
                append("\n")
            }
            if (holidayName != null) append("今天是").append(holidayName).append("，搭配要贴合节日氛围。\n")
            if (body != null && body.isComplete) {
                append("身材：身高${body.heightCm}cm，体重${body.weightKg.roundToInt()}kg，年龄${body.age}岁，")
                append("BMI ${String.format(Locale.CHINA, "%.1f", body.bmi)}（${body.bmiLabel}），搭配要扬长避短。\n")
            }
            if (body != null && body.styles.isNotEmpty()) {
                append("穿衣喜好：").append(body.styles.joinToString("、")).append("，风格尽量贴合。\n")
            }
            if (memorySummary.isNotBlank()) {
                append("过往对话摘要（记住其中明确的偏好与需求，不要复述）：\n")
                append(memorySummary.take(if (localModel) 300 else 2400)).append("\n")
            }
            if (!baseline.isNullOrBlank()) {
                append("本地参考建议（可在其基础上优化）：\n")
                append(baseline.take(if (localModel) 180 else 1200)).append("\n")
            }
            if (candidates.size < items.size) {
                append("衣橱共${items.size}件，为避免超出上下文，已按天气、收藏、品类和保暖度筛选${candidates.size}件候选。\n")
            }
            append("候选衣物（id | 名称 | 类别 | 颜色 | 保暖指数 | 标签）：\n")
            append(wardrobe).append("\n\n")
            append("请从候选衣物里挑一套今天最合适的穿搭，要求：\n")
            append("1. 只能使用上面出现的 id，禁止编造；没有合适的品类就返回空字符串；\n")
            append("2. 体感低于 17℃ 要选外套，下雨优先防水鞋，节日要贴合节日风格；\n")
            append("3. 结合每件的类别、标签和颜色搭配：中性色（黑白灰米驼藏青牛仔）最百搭，同色系更协调，亮色只留一个重点；\n")
            append("4. highlight 里用一句话说明配色思路。\n")
            append("5. 只输出 JSON，不要 markdown 代码块，格式：\n")
            append("{\"outer\":\"id或空\",\"top\":\"id\",\"bottom\":\"id\",\"shoes\":\"id\",\"accessory\":\"id\",\"advice\":\"40字内的出门建议\",\"highlight\":\"20字内的搭配亮点\"}")
        }

        val content = complete(
            config = config,
            system = "你是严谨的中文穿搭顾问，只输出合法 JSON。",
            user = prompt,
            maxTokens = when {
                !localModel -> 700
                LocalLlm.speedModeEnabled() -> 288
                else -> 360
            },
            temperature = 0.7
        )
        val json = extractJsonObject(content)
        val byId = candidates.associateBy { it.id }

        fun pick(key: String, categories: List<String>): String? {
            val id = json.optString(key).trim()
            if (id.isBlank() || id.equals("null", ignoreCase = true)) return null
            val item = byId[id] ?: return null
            return if (item.category in categories) item.id else null
        }

        val result = AiOutfit(
            outerId = pick("outer", listOf(Categories.OUTER)),
            topId = pick("top", listOf(Categories.TOP)),
            bottomId = pick("bottom", Categories.BOTTOMS),
            shoesId = pick("shoes", listOf(Categories.SHOES)),
            accessoryId = pick("accessory", Categories.ACCESSORIES),
            advice = json.optString("advice").trim(),
            highlight = json.optString("highlight").trim()
        )
        if (result.topId == null && result.bottomId == null && result.outerId == null) {
            throw IOException("AI 未返回有效单品")
        }
        result
    }

    /** 大衣橱先按真实衣物结构化筛选，再按 token 预算截断，保留原有 id。 */
    private fun recommendationCandidates(
        items: List<ClothingItem>,
        weather: WeatherNow,
        body: BodyProfile?,
        localModel: Boolean
    ): List<ClothingItem> {
        val limit = if (localModel) 24 else 96
        val tokenBudget = if (localModel) 520 else 9000
        val targetWarmth = when {
            weather.feelsLike < 5 -> 5
            weather.feelsLike < 11 -> 4
            weather.feelsLike < 17 -> 3
            weather.feelsLike < 24 -> 2
            else -> 1
        }
        val preferredStyles = body?.styles.orEmpty()
        val ranked = items.sortedByDescending { item ->
            var score = if (item.favorite) 100 else 0
            score -= kotlin.math.abs(item.warmth - targetWarmth) * 12
            if (weather.rainProb >= 40 && "防水" in item.tags) score += 35
            if (weather.wind >= 5 && "防风" in item.tags) score += 20
            score += item.tags.count { it in preferredStyles } * 18
            score
        }
        val selected = LinkedHashMap<String, ClothingItem>()
        var usedTokens = 0

        fun add(item: ClothingItem): Boolean {
            if (selected.size >= limit) return false
            val cost = AiMemory.estimateTokens(wardrobeLine(item, localModel))
            if (usedTokens + cost > tokenBudget) return false
            selected[item.id] = item
            usedTokens += cost
            return true
        }

        // 先按轮次覆盖每个品类，避免预算全被某一种衣物占满。
        val perCategory = if (localModel) 2 else 8
        for (round in 0 until perCategory) {
            for (category in Categories.ALL) {
                val item = ranked.filter { it.category == category }.getOrNull(round) ?: continue
                if (!add(item)) return selected.values.toList()
            }
        }
        for (item in ranked) {
            if (item.id in selected) continue
            if (!add(item)) break
        }
        return selected.values.toList()
    }

    private fun wardrobeLine(item: ClothingItem, localModel: Boolean): String {
        val tags = if (item.tags.isEmpty()) {
            "无标签"
        } else {
            item.tags.take(4).joinToString("/") { it.take(8) }
        }
        val name = item.name.take(if (localModel) 20 else 28)
        val color = item.colorName.take(if (localModel) 4 else 8).ifBlank { "未知" }
        return "${item.id} | $name | ${item.category} | 颜色$color | 保暖${item.warmth} | $tags"
    }

    /** 用当前实际推理路线整理长期记忆；失败由 AiMemory 提供本地降级摘要。 */
    suspend fun summarizeMemory(
        config: AiConfig,
        source: String,
        localModel: Boolean
    ): String = withContext(Dispatchers.IO) {
        requireDeliverable(config)
        complete(
            config = config,
            system = "你是中文对话整理器，只输出摘要正文，不输出标题、Markdown 或解释。",
            user = buildString {
                append("请把已有摘要与旧对话合并整理为不超过")
                append(if (localModel) "220" else "600")
                append("字的中文摘要。保留用户明确说过的个人情况、长期偏好、重要决定和待办，")
                append("删除寒暄、重复内容与已经解决的临时问题；不要编造。\n\n")
                append(source)
            },
            maxTokens = if (localModel) 220 else 500,
            temperature = 0.2
        ).trim()
    }

    /**
     * 按名称与备注识别衣物分类、标签、保暖度与颜色。
     * 分类优先从 [categories] 里选，确实不合适时允许新建一个短分类；标签同理。
     */
    suspend fun classify(
        config: AiConfig,
        name: String,
        note: String = "",
        categories: List<String> = Categories.ALL,
        tags: List<String> = ClothingTags.PRESET
    ): ClothingDraft =
        withContext(Dispatchers.IO) {
            requireDeliverable(config)
            val prompt = buildString {
                append("请识别这件衣物的信息。\n名称：").append(name).append("\n")
                if (note.isNotBlank()) append("备注：").append(note).append("\n")
                append("分类优先从以下选择：").append(categories.joinToString("、")).append("\n")
                append("若都不合适，可以新建一个 2-5 个字的分类（如玩偶、围巾、手套、项链）。\n")
                append("标签优先从以下选择，最多 4 个：").append(tags.joinToString("、")).append("\n")
                append("也可以补充 1-2 个更贴切的新标签（2-4 个字）。\n")
                append("保暖指数为 1（很薄）到 5（很厚）的整数；颜色用常见中文颜色名，识别不出就留空。\n")
                append("只输出 JSON，不要 markdown：")
                append("{\"category\":\"上衣\",\"tags\":[\"通勤\",\"百搭\"],\"warmth\":3,\"color\":\"白色\"}")
            }
            val content = complete(
                config = config,
                system = "你是严谨的中文衣物分类助手，只输出合法 JSON。",
                user = prompt,
                maxTokens = 200,
                temperature = 0.2
            )
            parseDraft(content, categories, tags)
        }

    /**
     * 根据衣物照片识别分类、标签、保暖度与颜色。
     * 需要服务端支持视觉模型（如 gemma3:4b、llava、qwen2.5vl、GLM-4V）。
     */
    suspend fun classifyImage(
        config: AiConfig,
        imagePath: String,
        note: String = "",
        categories: List<String> = Categories.ALL,
        tags: List<String> = ClothingTags.PRESET
    ): ClothingDraft = withContext(Dispatchers.IO) {
        if (!config.isReady) throw IOException("图片识别需要视觉模型服务，请先在「AI 设置」里配置")
        val dataUrl = encodeImage(imagePath) ?: throw IOException("图片读取失败")
        val prompt = buildString {
            append("请只观察图片中的主要衣物，忽略背景、模特、衣架和其他道具。\n")
            if (note.isNotBlank()) append("用户备注：").append(note).append("\n")
            append("1. 先判断主品类，优先从以下分类选择：")
            append(categories.joinToString("、")).append("\n")
            append("2. 若都不合适，可以新建一个 2-5 个字的分类（如玩偶、围巾、手套、项链），")
            append("不要用「服装」「配饰」这类笼统词。\n")
            append("3. 颜色用 2-4 个常见中文颜色名（如白色、米白、藏青、军绿），不要输出英文。\n")
            append("4. 标签优先从以下选择，最多 4 个：").append(tags.joinToString("、")).append("\n")
            append("5. 也可以补充 1-2 个更贴切的新标签（2-4 个字）。\n")
            append("6. 保暖指数 1（很薄）到 5（很厚），按材质和厚度判断。\n")
            append("只输出 JSON，不要 markdown：")
            append("{\"category\":\"上衣\",\"tags\":[\"通勤\",\"百搭\"],\"warmth\":3,\"color\":\"白色\"}")
        }
        val body = JSONObject().apply {
            put("model", config.model)
            put("temperature", 0.2)
            put("max_tokens", 220)
            put("stream", false)
            put("messages", JSONArray().apply {
                put(
                    JSONObject().put("role", "system")
                        .put("content", "你是严谨的中文衣物识别助手，只输出合法 JSON。")
                )
                put(
                    JSONObject().put("role", "user").put(
                        "content",
                        JSONArray().apply {
                            put(JSONObject().put("type", "text").put("text", prompt))
                            put(
                                JSONObject().put("type", "image_url")
                                    .put("image_url", JSONObject().put("url", dataUrl))
                            )
                        }
                    )
                )
            })
        }
        parseDraft(extractContent(postChat(config, body.toString())), categories, tags)
    }

    /**
     * 批量整理衣橱：让本地模型为每件衣物重新判断分类与标签，
     * 分类/标签都可以在现有基础上新增。返回只包含真实衣物 id 的结果。
     */
    suspend fun tagBatch(
        config: AiConfig,
        items: List<ClothingItem>,
        categories: List<String>,
        tags: List<String>
    ): List<AiTagDraft> = withContext(Dispatchers.IO) {
        requireDeliverable(config)
        val localModel = LocalLlm.isActive()
        val rows = items.joinToString("\n") { item ->
            val note = item.note.replace("\n", " ").take(24)
            buildString {
                append(item.id).append(" | ").append(item.name.take(20))
                append(" | 现在分类：").append(item.category)
                if (note.isNotBlank()) append(" | 备注：").append(note)
            }
        }
        val prompt = buildString {
            append("给下面每件衣物重新确定分类和标签，用于衣物管理。\n")
            append("分类优先从这些里选：").append(categories.joinToString("、")).append("\n")
            append("都不合适时可以新建 2-5 个字的分类，例如玩偶、围巾、手套、项链、内衣。\n")
            append("标签优先从这些里选，每件最多 4 个：").append(tags.joinToString("、")).append("\n")
            append("也可以新建 1-2 个 2-4 字的新标签。\n")
            append("保暖指数 1（很薄）到 5（很厚）；颜色用常见中文颜色名，看不出来就留空。\n")
            append("衣物列表（id | 名称 | 现有分类 | 备注）：\n").append(rows).append("\n\n")
            append("只输出 JSON 数组，不要 markdown，也不要解释，必须包含上面每个 id：\n")
            append("[{\"id\":\"原id\",\"category\":\"分类\",\"tags\":[\"标签\"],\"warmth\":3,\"color\":\"颜色\"}]")
        }
        val content = complete(
            config = config,
            system = "你是严谨的中文衣橱整理助手，只输出合法 JSON 数组。",
            user = prompt,
            maxTokens = if (localModel) {
                if (LocalLlm.speedModeEnabled()) 360 else 460
            } else {
                900
            },
            temperature = 0.2
        )
        parseTagDrafts(content, items)
    }

    private fun parseTagDrafts(content: String, items: List<ClothingItem>): List<AiTagDraft> {
        val byId = items.associateBy { it.id }
        val array = runCatching { extractJsonArray(content) }.getOrNull()
            ?: runCatching { JSONArray().put(extractJsonObject(content)) }.getOrNull()
            ?: return emptyList()
        val result = mutableListOf<AiTagDraft>()
        for (index in 0 until array.length()) {
            val json = array.optJSONObject(index) ?: continue
            val item = byId[json.optString("id").trim()] ?: continue
            val category = WardrobeCatalog.normalizeCategory(json.optString("category"))
                ?: item.category
            val tags = mutableListOf<String>()
            json.optJSONArray("tags")?.let { tagArray ->
                for (tagIndex in 0 until tagArray.length()) {
                    val tag = WardrobeCatalog.normalizeTag(tagArray.optString(tagIndex)) ?: continue
                    if (tag !in tags) tags.add(tag)
                }
            }
            result.add(
                AiTagDraft(
                    id = item.id,
                    category = category,
                    tags = tags.take(4),
                    warmth = json.optInt("warmth", item.warmth).coerceIn(1, 5),
                    color = json.optString("color").trim().take(8)
                )
            )
        }
        return result
    }

    /**
     * 统一出口：手机里已启用端侧模型时直接本地推理，失败或未启用时回退到 HTTP 服务。
     */
    private suspend fun complete(
        config: AiConfig,
        system: String,
        user: String,
        maxTokens: Int,
        temperature: Double
    ): String {
        var localError: Exception? = null
        if (LocalLlm.isActive()) {
            val loaded = LocalLlm.ensureLoaded()
            if (loaded.isSuccess) {
                try {
                    return LocalLlm.generate(
                        system = system,
                        user = user,
                        maxTokens = maxTokens,
                        temperature = temperature.toFloat()
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // 端侧失败（例如内存不足）时继续尝试 HTTP
                    localError = e
                }
            } else {
                localError = loaded.exceptionOrNull() as? Exception
            }
        }
        if (!config.isReady) {
            // 本地已启用但没跑起来时，把真实原因告诉用户，而不是笼统的“不可用”
            throw IOException(
                localError?.message
                    ?: "请先在「本地 Gemma 模型」下载并启用手机端模型，或填写 AI 服务地址"
            )
        }
        val body = JSONObject().apply {
            put("model", config.model)
            put("temperature", temperature)
            put("max_tokens", maxTokens)
            put("stream", false)
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", system))
                put(JSONObject().put("role", "user").put("content", user))
            })
        }
        return extractContent(postChat(config, body.toString()))
    }

    private fun requireDeliverable(config: AiConfig) {
        if (!config.isReady && !LocalLlm.isActive()) {
            throw IOException("请先在「本地 Gemma 模型」下载并启用手机端模型，或填写 AI 服务地址")
        }
    }

    /**
     * 简单多轮对话，仅在未启用端侧模型时走 HTTP 服务。
     * [turns] 为 (role, content)，role 取 user / assistant。
     */
    suspend fun chat(
        config: AiConfig,
        system: String,
        turns: List<Pair<String, String>>
    ): String = withContext(Dispatchers.IO) {
        requireDeliverable(config)
        if (LocalLlm.isActive()) {
            val loaded = LocalLlm.ensureLoaded()
            if (loaded.isSuccess) {
                val chatTurns = turns.map { ChatTurn(it.first == "user", it.second) }
                val local = runCatching {
                    LocalLlm.chat(system = system, turns = chatTurns, maxTokens = 384)
                }
                local.getOrNull()?.let { return@withContext it }
            }
        }
        if (!config.isReady) {
            throw IOException("请先在「本地 Gemma 模型」启用手机端模型，或配置 AI 服务")
        }
        val messages = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", system))
            turns.forEach { (role, text) ->
                put(JSONObject().put("role", role).put("content", text))
            }
        }
        val body = JSONObject().apply {
            put("model", config.model)
            put("temperature", 0.7)
            put("max_tokens", 700)
            put("stream", false)
            put("messages", messages)
        }
        extractContent(postChat(config, body.toString())).trim()
    }

    private fun parseDraft(
        content: String,
        categories: List<String> = Categories.ALL,
        allowedTags: List<String> = ClothingTags.PRESET
    ): ClothingDraft {
        val json = extractJsonObject(content)
        val rawCategory = json.optString("category").trim()
        // 允许模型在预置分类都不合适时新建短分类（玩偶、围巾等），但仍要过滤无效词
        val category = rawCategory.takeIf { it in categories }
            ?: WardrobeCatalog.normalizeCategory(rawCategory)
            ?: throw IOException("模型未返回有效分类")
        val tags = mutableListOf<String>()
        json.optJSONArray("tags")?.let { array ->
            for (index in 0 until array.length()) {
                val raw = array.optString(index)
                val tag = raw.trim().takeIf { it in allowedTags }
                    ?: WardrobeCatalog.normalizeTag(raw)
                    ?: continue
                if (tag !in tags) tags.add(tag)
            }
        }
        return ClothingDraft(
            category = category,
            tags = tags.take(4),
            warmth = json.optInt("warmth", 3).coerceIn(1, 5),
            color = normalizeColor(json.optString("color"))
        )
    }

    /** 视觉模型偶尔会输出英文颜色，统一转成中文，避免界面显示 white、navy 这类词。 */
    private fun normalizeColor(raw: String): String {
        val value = raw.trim()
        if (value.isEmpty()) return ""
        val alias = mapOf(
            "white" to "白色", "black" to "黑色", "gray" to "灰色", "grey" to "灰色",
            "beige" to "米白", "cream" to "奶白", "navy" to "藏青", "blue" to "蓝色",
            "red" to "红色", "pink" to "粉色", "green" to "绿色", "brown" to "棕色",
            "khaki" to "卡其", "yellow" to "黄色", "purple" to "紫色", "orange" to "橙色",
            "silver" to "银色", "gold" to "金色"
        )
        return alias[value.lowercase()] ?: value.take(8)
    }

    /** 图片压缩到最长边 768px 的 JPEG data URL，控制请求体积。 */
    private fun encodeImage(path: String): String? {
        val file = File(path)
        if (!file.exists()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1024) sample *= 2
            val bitmap = BitmapFactory.decodeFile(
                path,
                BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: return null
            val longest = maxOf(bitmap.width, bitmap.height)
            val scaled = if (longest > 768) {
                val ratio = 768f / longest
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * ratio).toInt().coerceAtLeast(1),
                    (bitmap.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                bitmap
            }
            val output = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, output)
            "data:image/jpeg;base64," + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }

    suspend fun test(config: AiConfig): String = withContext(Dispatchers.IO) {
        if (!config.isReady) throw IOException("请先填写接口地址、模型和 API Key")
        val body = JSONObject().apply {
            put("model", config.model)
            put("max_tokens", 40)
            put("stream", false)
            put("messages", JSONArray().put(
                JSONObject().put("role", "user").put("content", "用一句中文打个招呼")
            ))
        }
        extractContent(postChat(config, body.toString())).trim().take(60).ifBlank { "连接成功" }
    }

    private fun postChat(config: AiConfig, body: String): String {
        val base = normalizeBaseUrl(config.baseUrl)
        val url = "$base/chat/completions"
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.connectTimeout = 10_000
        connection.readTimeout = 25_000
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("User-Agent", "Shiyi/1.6 (Android)")
        if (config.apiKey.isNotBlank()) {
            connection.setRequestProperty("Authorization", "Bearer ${config.apiKey}")
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw IOException("HTTP $code ${text.take(160)}")
            }
            return text
        } catch (e: ConnectException) {
            throw IOException(
                "无法连接：请确认本地服务已启动、地址端口正确；手机访问电脑服务请填电脑局域网 IP",
                e
            )
        } catch (e: SocketTimeoutException) {
            throw IOException("连接超时：请检查服务地址与网络", e)
        } catch (e: UnknownHostException) {
            throw IOException("找不到服务器：请检查 Base URL", e)
        } finally {
            connection.disconnect()
        }
    }

    private fun extractContent(response: String): String {
        val json = JSONObject(response)
        val choices = json.optJSONArray("choices") ?: throw IOException("接口返回格式异常")
        if (choices.length() == 0) throw IOException("接口返回为空")
        val message = choices.optJSONObject(0)?.optJSONObject("message")
            ?: throw IOException("接口返回格式异常")
        return message.optString("content")
    }

    private fun extractJsonObject(content: String): JSONObject {
        val cleaned = content.replace("```json", "```").trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) throw IOException("AI 返回内容无法解析")
        return JSONObject(cleaned.substring(start, end + 1))
    }

    private fun extractJsonArray(content: String): JSONArray {
        val cleaned = content.replace("```json", "```").trim()
        val start = cleaned.indexOf('[')
        val end = cleaned.lastIndexOf(']')
        if (start < 0 || end <= start) throw IOException("AI 返回内容无法解析")
        return JSONArray(cleaned.substring(start, end + 1))
    }

    companion object {
        /**
         * 补全本地服务的 OpenAI 兼容路径：用户只填 http://ip:11434 时自动补 /v1，
         * 云端服务保持原样（如智谱的 /api/paas/v4）。
         */
        fun normalizeBaseUrl(baseUrl: String): String {
            var base = baseUrl.trim().trimEnd('/')
            if (base.endsWith("/chat/completions")) {
                base = base.removeSuffix("/chat/completions").trimEnd('/')
            }
            if (base.contains("/v1")) return base
            val host = runCatching { URL(base).host }.getOrNull().orEmpty()
            val local = host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2" ||
                    host.startsWith("192.168.") || host.startsWith("10.") || host.startsWith("172.")
            return if (local) "$base/v1" else base
        }
    }
}
