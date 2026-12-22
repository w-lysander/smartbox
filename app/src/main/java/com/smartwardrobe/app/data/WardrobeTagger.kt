package com.smartwardrobe.app.data

import com.smartwardrobe.app.model.ClothingItem
import com.smartwardrobe.app.recommend.ClothingRecognizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AutoTagSummary(
    val updated: Int,
    val newCategories: List<String>,
    val newTags: List<String>,
    val usedModel: Boolean
)

/**
 * 一键整理衣橱：优先用手机端模型（或已启用的 AI 服务）批量判断分类与标签，
 * 模型不可用时用离线关键词规则兜底，保证一次点击总有结果。
 */
object WardrobeTagger {

    private const val BATCH_LOCAL = 4
    private const val BATCH_CLOUD = 8

    suspend fun run(
        prefs: Prefs,
        repository: WardrobeRepository,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): AutoTagSummary = withContext(Dispatchers.IO) {
        val items = repository.all()
        if (items.isEmpty()) return@withContext AutoTagSummary(0, emptyList(), emptyList(), false)

        val local = LocalLlm.isActive()
        val config = prefs.aiConfig()
        val useModel = local || (prefs.aiEnabled && config.isReady)
        val service = AiOutfitService()
        val batchSize = if (local) BATCH_LOCAL else BATCH_CLOUD

        val newCategories = LinkedHashSet<String>()
        val newTags = LinkedHashSet<String>()
        var updated = 0
        var done = 0

        items.chunked(batchSize).forEach { batch ->
            val knownCategories = prefs.customCategories.toSet()
            val knownTags = prefs.customTags.toSet()

            val drafts = if (useModel) {
                try {
                    service.tagBatch(
                        config = config,
                        items = batch,
                        categories = WardrobeCatalog.categories(prefs),
                        tags = WardrobeCatalog.tags(prefs)
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 单批失败时整批走离线兜底，不中断剩余衣物
                    emptyList()
                }
            } else {
                emptyList()
            }

            // 模型漏掉的衣物保留原分类与标签；只有整批不可用时才用离线规则覆盖
            val useFallback = !useModel || drafts.isEmpty()
            val changes = ArrayList<ClothingItem>(batch.size)
            batch.forEach { item ->
                val ai = drafts.firstOrNull { it.id == item.id }
                val offline = if (useFallback && ai == null) {
                    ClothingRecognizer.offline(item.name, item.note)
                } else {
                    null
                }
                val category = ai?.category ?: offline?.category ?: return@forEach
                val tagged = applyDraft(
                    prefs = prefs,
                    item = item,
                    categoryRaw = category,
                    tagValues = ai?.tags ?: offline?.tags.orEmpty(),
                    warmth = ai?.warmth ?: offline?.warmth ?: item.warmth,
                    color = ai?.color ?: offline?.color.orEmpty()
                )
                if (tagged != item) {
                    changes.add(tagged)
                    updated++
                }
            }
            repository.updateMany(changes)

            (prefs.customCategories.toSet() - knownCategories).forEach { newCategories.add(it) }
            (prefs.customTags.toSet() - knownTags).forEach { newTags.add(it) }

            done += batch.size
            onProgress(done, items.size)
        }

        AutoTagSummary(updated, newCategories.toList(), newTags.toList(), useModel)
    }

    /** 注册 AI 新建的分类/标签，并生成需要写回的衣物；空结果保留原值。 */
    private fun applyDraft(
        prefs: Prefs,
        item: ClothingItem,
        categoryRaw: String,
        tagValues: List<String>,
        warmth: Int,
        color: String
    ): ClothingItem {
        val category = WardrobeCatalog.registerCategory(prefs, categoryRaw) ?: item.category
        val tags = tagValues
            .mapNotNull { WardrobeCatalog.registerTag(prefs, it) }
            .distinct()
            .take(4)
        return item.copy(
            category = category,
            tags = if (tags.isEmpty()) item.tags else tags,
            warmth = warmth.coerceIn(1, 5),
            colorName = color.ifBlank { item.colorName }
        )
    }
}
