package com.smartwardrobe.app.data

import com.smartwardrobe.app.model.Categories
import com.smartwardrobe.app.model.ClothingTags

/**
 * 分类与标签目录：内置预置 + 用户/AI 新增，统一给识别、筛选和衣物编辑页使用。
 */
object WardrobeCatalog {

    private const val MAX_CATEGORY_LENGTH = 6
    private const val MAX_TAG_LENGTH = 8

    fun categories(prefs: Prefs): List<String> =
        (Categories.ALL + prefs.customCategories).distinct()

    fun tags(prefs: Prefs): List<String> =
        (ClothingTags.PRESET + prefs.customTags).distinct()

    /** 规范 AI 返回的分类名：去掉标点和空白，过长或夹带数字的视为无效。 */
    fun normalizeCategory(raw: String): String? =
        normalize(raw, MAX_CATEGORY_LENGTH)

    fun normalizeTag(raw: String): String? =
        normalize(raw, MAX_TAG_LENGTH)

    /**
     * 注册分类；命中内置分类直接返回，新分类写入本机并返回规范名，无效返回 null。
     */
    fun registerCategory(prefs: Prefs, raw: String): String? {
        val name = normalizeCategory(raw) ?: return null
        if (name in Categories.ALL) return name
        val custom = prefs.customCategories
        if (name !in custom) prefs.customCategories = custom + name
        return name
    }

    /** 注册标签；内置标签直接返回，新标签写入本机。 */
    fun registerTag(prefs: Prefs, raw: String): String? {
        val name = normalizeTag(raw) ?: return null
        if (name in ClothingTags.PRESET) return name
        val custom = prefs.customTags
        if (name !in custom) prefs.customTags = custom + name
        return name
    }

    private fun normalize(raw: String, maxLength: Int): String? {
        val cleaned = raw.trim()
            .trim('，', ',', '。', '.', '、', '；', ';', '：', ':', '|', '/', '"', '\'', '`', ' ', '\n', '\t')
        if (cleaned.isEmpty() || cleaned.length > maxLength) return null
        // 纯数字、纯符号或无意义的占位词都不能成为分类/标签
        if (cleaned.none { it.isLetter() }) return null
        if (cleaned.equals("无", true) || cleaned.equals("无标签", true)) return null
        if (cleaned.equals("null", true) || cleaned.equals("其他", true)) return null
        return cleaned
    }
}
