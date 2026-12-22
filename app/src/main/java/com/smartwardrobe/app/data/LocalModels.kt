package com.smartwardrobe.app.data

/**
 * 本地 Gemma 模型预设：全部走国内可访问的镜像，下载后仅保存在本机。
 */
data class LocalModelPreset(
    val id: String,
    val title: String,
    val sizeText: String,
    val url: String,
    val note: String,
    val repo: String = ""
)

object LocalModels {

    private const val HF_MIRROR = "https://hf-mirror.com"

    val PRESETS = listOf(
        LocalModelPreset(
            id = "gemma3-270m",
            title = "Gemma 3 270M IT · Q4_K_M",
            sizeText = "约 0.25 GB",
            url = "$HF_MIRROR/unsloth/gemma-3-270m-it-GGUF/resolve/main/gemma-3-270m-it-Q4_K_M.gguf",
            note = "hf-mirror 国内镜像 · 体积最小，聊天和低配手机首选",
            repo = "unsloth/gemma-3-270m-it-GGUF"
        ),
        LocalModelPreset(
            id = "gemma3-1b",
            title = "Gemma 3 1B IT · Q4_K_M",
            sizeText = "约 0.8 GB",
            url = "$HF_MIRROR/unsloth/gemma-3-1b-it-GGUF/resolve/main/gemma-3-1b-it-Q4_K_M.gguf",
            note = "hf-mirror 国内镜像 · 识别与推荐够用，速度均衡",
            repo = "unsloth/gemma-3-1b-it-GGUF"
        ),
        LocalModelPreset(
            id = "gemma2-2b",
            title = "Gemma 2 2B IT · Q4_K_M",
            sizeText = "约 1.7 GB",
            url = "$HF_MIRROR/bartowski/gemma-2-2b-it-GGUF/resolve/main/gemma-2-2b-it-Q4_K_M.gguf",
            note = "hf-mirror 国内镜像 · 中文对话更稳，占用更大",
            repo = "bartowski/gemma-2-2b-it-GGUF"
        ),
        LocalModelPreset(
            id = "gemma3-4b",
            title = "Gemma 3 4B IT · Q4_K_M",
            sizeText = "约 2.4 GB",
            url = "$HF_MIRROR/unsloth/gemma-3-4b-it-GGUF/resolve/main/gemma-3-4b-it-Q4_K_M.gguf",
            note = "hf-mirror 国内镜像 · 效果最好，建议 8GB 内存",
            repo = "unsloth/gemma-3-4b-it-GGUF"
        ),
        LocalModelPreset(
            id = "modelscope-1b",
            title = "Gemma 3 1B · 魔搭镜像",
            sizeText = "约 0.8 GB",
            url = "https://modelscope.cn/models/unsloth/gemma-3-1b-it-GGUF/resolve/master/gemma-3-1b-it-Q4_K_M.gguf",
            note = "ModelScope 魔搭社区镜像 · 国内直连",
            repo = ""
        )
    )

    /**
     * 由 HuggingFace 仓库 id 拼出 hf-mirror 下载地址。
     * 没填文件名时按仓库名推断，例如 unsloth/gemma-3-4b-it-GGUF → gemma-3-4b-it-Q4_K_M.gguf。
     */
    fun hfMirrorUrl(repoId: String, fileName: String): String {
        val repo = repoId.trim().trim('/')
        val file = fileName.trim().ifBlank { defaultFileName(repo) }
        return "$HF_MIRROR/$repo/resolve/main/$file"
    }

    fun defaultFileName(repoId: String): String {
        var base = repoId.trim().trim('/').substringAfterLast('/')
        if (base.endsWith(".gguf", ignoreCase = true)) return base
        if (base.endsWith("-GGUF", ignoreCase = true)) base = base.dropLast(5)
        return "$base-Q4_K_M.gguf"
    }

    /** 从下载地址推断文件名，保证以 .gguf 结尾。 */
    fun fileNameOf(url: String): String {
        val raw = url.substringBefore('?').substringBefore('#').substringAfterLast('/')
        return raw.ifBlank { "gemma.gguf" }
    }
}
