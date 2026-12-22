package com.smartwardrobe.app.data

import com.smartwardrobe.app.model.ClothingItem

data class ItemUsage(
    val item: ClothingItem,
    val wearCount: Int,
    val lastWorn: Long?,
    val idleDays: Int
) {
    /** 最值：穿得最多；吃灰：从未穿或很久没穿。 */
    val status: UsageStatus
        get() = when {
            wearCount == 0 -> UsageStatus.IDLE
            idleDays >= 60 -> UsageStatus.COOLING
            wearCount >= 5 -> UsageStatus.BEST
            wearCount >= 2 -> UsageStatus.OFTEN
            else -> UsageStatus.OCCASIONAL
        }
}

enum class UsageStatus(val label: String) {
    BEST("最值"),
    OFTEN("常穿"),
    OCCASIONAL("偶尔"),
    COOLING("快吃灰"),
    IDLE("吃灰")
}

/**
 * 衣物利用率：统计每件衣物在历史穿搭中出现次数与最近穿着时间，
 * 用来找出最值得留下和长期闲置的单品。
 */
object UsageStats {

    private const val DAY_MS = 24L * 60 * 60 * 1000

    fun compute(
        items: List<ClothingItem>,
        records: List<OutfitRecord>,
        now: Long = System.currentTimeMillis()
    ): List<ItemUsage> {
        val counts = mutableMapOf<String, Int>()
        val lastWorn = mutableMapOf<String, Long>()
        records.forEach { record ->
            record.itemIds().forEach { id ->
                counts[id] = (counts[id] ?: 0) + 1
                lastWorn[id] = maxOf(lastWorn[id] ?: 0L, record.timestamp)
            }
        }
        return items.map { item ->
            val count = counts[item.id] ?: 0
            val last = lastWorn[item.id]
            val idleDays = if (last == null) {
                ((now - item.createdAt) / DAY_MS).toInt()
            } else {
                ((now - last) / DAY_MS).toInt()
            }.coerceAtLeast(0)
            ItemUsage(item, count, last, idleDays)
        }.sortedWith(
            compareByDescending<ItemUsage> { it.wearCount }
                .thenByDescending { it.lastWorn ?: 0L }
                .thenBy { it.item.name }
        )
    }

    /** 近几天穿过的单品 id，供推荐避开连续重复。 */
    fun recentIds(records: List<OutfitRecord>, days: Int = 2): Set<String> {
        val since = System.currentTimeMillis() - days * DAY_MS
        return records.filter { it.timestamp >= since }
            .flatMap { it.itemIds() }
            .toSet()
    }

    fun wearCounts(records: List<OutfitRecord>): Map<String, Int> {
        val counts = mutableMapOf<String, Int>()
        records.forEach { record ->
            record.itemIds().forEach { id -> counts[id] = (counts[id] ?: 0) + 1 }
        }
        return counts
    }
}
