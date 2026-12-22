package com.smartwardrobe.app.data

/** 端侧流式输出的回调，实现方需自行切回主线程更新界面。 */
fun interface TokenSink {
    fun onToken(text: String)
}

/**
 * llama.cpp 的原生入口，全部在后台线程调用。
 * 库不存在或设备不支持时 [available] 为 false，上层会自动回退到 HTTP 服务。
 */
object LlamaNative {

    private val loaded: Boolean = runCatching { System.loadLibrary("shiyi_llm") }.isSuccess

    val available: Boolean get() = loaded

    external fun version(): String

    /** 返回 null 表示加载成功，否则是错误说明。 */
    external fun load(path: String, nCtx: Int, threads: Int): String?

    external fun unload()

    external fun isLoaded(): Boolean

    external fun generate(
        prompt: String,
        maxTokens: Int,
        temperature: Float,
        topK: Int,
        topP: Float,
        sink: TokenSink?
    ): String

    external fun cancel()
}
