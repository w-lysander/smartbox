package com.smartwardrobe.app.data

/**
 * 图像识别（视觉）模型预设：用于衣物照片识别。
 * 全部走 OpenAI 兼容的多模态接口，Key 与文本模型分开保存，也可复用同一个平台的 Key。
 */
data class VisionPreset(
    val id: String,
    val title: String,
    val baseUrl: String,
    val model: String,
    val note: String
)

object VisionModels {

    val PRESETS = listOf(
        VisionPreset(
            id = "glm-4v-flash",
            title = "GLM-4V-Flash 免费",
            baseUrl = "https://open.bigmodel.cn/api/paas/v4",
            model = "glm-4v-flash",
            note = "免费额度 · 中文衣物识别够用，推荐首选"
        ),
        VisionPreset(
            id = "qwen-vl-plus",
            title = "通义千问 VL",
            baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
            model = "qwen-vl-plus",
            note = "细节识别更准，识别围巾、项链等小配饰更稳"
        ),
        VisionPreset(
            id = "gpt-4o-mini",
            title = "OpenAI GPT-4o mini",
            baseUrl = "https://api.openai.com/v1",
            model = "gpt-4o-mini",
            note = "海外接口 · 识别稳定，需要可用的网络环境"
        ),
        VisionPreset(
            id = "moonshot-vision",
            title = "Moonshot 视觉",
            baseUrl = "https://api.moonshot.cn/v1",
            model = "moonshot-v1-8k-vision-preview",
            note = "国内直连 · 中文描述自然"
        )
    )

    fun find(idOrModel: String): VisionPreset? =
        PRESETS.firstOrNull { it.id == idOrModel || it.model == idOrModel }
}
