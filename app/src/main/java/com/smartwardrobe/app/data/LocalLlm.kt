package com.smartwardrobe.app.data

import android.app.ActivityManager
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.min

/**
 * 手机端 Gemma 推理：模型文件常驻内存，按需加载，文本生成不经过任何服务器。
 */
object LocalLlm {

    private const val N_CTX = 2048
    private const val MEMORY_RESERVE = 420L * 1024 * 1024

    private var appContext: Context? = null
    private val loadMutex = Mutex()
    @Volatile private var loadedPath: String? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    val supported: Boolean get() = LlamaNative.available

    val isLoaded: Boolean
        get() {
            val path = loadedPath ?: return false
            return LlamaNative.isLoaded() && File(path).exists()
        }

    fun modelFile(): File? {
        val context = appContext ?: return null
        val path = Prefs(context).localModelPath
        if (path.isBlank()) return null
        return File(path).takeIf { it.exists() && it.length() > 0 }
    }

    /** 是否已经在用手机里的模型（已开启且文件存在）。 */
    fun isActive(): Boolean {
        val context = appContext ?: return false
        if (!supported) return false
        if (!Prefs(context).onDeviceEnabled) return false
        return modelFile() != null
    }

    /** 除模型文件本身，还需要一些内存放 KV 缓存与计算图。 */
    private fun hasEnoughMemory(context: Context, file: File): Boolean {
        val manager = context.getSystemService(ActivityManager::class.java) ?: return true
        val info = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        return info.availMem >= file.length() + MEMORY_RESERVE
    }

    suspend fun ensureLoaded(context: Context? = null): Result<Unit> {
        val ctx = context ?: appContext
            ?: return Result.failure(IOException("应用上下文未初始化"))
        if (!supported) {
            return Result.failure(IOException("当前设备架构不支持端侧推理"))
        }
        val file = modelFile()
            ?: return Result.failure(IOException("还没有下载模型，请先在下方选择并下载"))
        loadMutex.withLock {
            if (loadedPath == file.absolutePath && LlamaNative.isLoaded()) {
                return Result.success(Unit)
            }
            LlamaNative.unload()
            loadedPath = null
            if (!hasEnoughMemory(ctx, file)) {
                return Result.failure(
                    IOException("内存不足：模型约 ${file.length() / 1024 / 1024}MB，请关闭其他应用后重试")
                )
            }
            return withContext(Dispatchers.IO) {
                val error = LlamaNative.load(file.absolutePath, N_CTX, threadCount())
                if (error == null) {
                    loadedPath = file.absolutePath
                    Result.success(Unit)
                } else {
                    Result.failure(IOException(error))
                }
            }
        }
    }

    suspend fun generate(
        system: String,
        user: String,
        maxTokens: Int = 480,
        temperature: Float = 0.6f,
        sink: TokenSink? = null
    ): String = withContext(Dispatchers.IO) {
        if (!isLoaded) throw IOException("端侧模型尚未加载")
        val prompt = buildPrompt(system, user)
        val text = LlamaNative.generate(
            prompt, maxTokens, temperature, topK(), topP(), sink
        )
        if (text.isBlank()) throw IOException("端侧模型没有输出内容，可能是内存不足")
        text
    }

    /** 多轮聊天：每轮都重放历史对话，简单但足以支撑日常问答。 */
    suspend fun chat(
        system: String,
        turns: List<ChatTurn>,
        maxTokens: Int = 512,
        temperature: Float = 0.7f,
        sink: TokenSink? = null
    ): String = withContext(Dispatchers.IO) {
        if (!isLoaded) throw IOException("端侧模型尚未加载")
        val prompt = buildChatPrompt(system, turns)
        val text = LlamaNative.generate(
            prompt, maxTokens, temperature, topK(), topP(), sink
        )
        if (text.isBlank()) throw IOException("模型没有输出内容，可能是内存不足")
        text
    }

    fun cancel() {
        runCatching { LlamaNative.cancel() }
    }

    fun unload() {
        runCatching { LlamaNative.unload() }
        loadedPath = null
    }

    private fun speedMode(): Boolean {
        val context = appContext ?: return true
        return Prefs(context).localSpeedMode
    }

    /** 供推荐等调用方按速度模式缩短输出。 */
    fun speedModeEnabled(): Boolean = speedMode()

    /** 速度优先时用更小的采样集合，省掉一部分采样开销。 */
    private fun topK(): Int = if (speedMode()) 20 else 40

    private fun topP(): Float = if (speedMode()) 0.9f else 0.95f

    fun threadCount(): Int {
        val cores = Runtime.getRuntime().availableProcessors()
        return if (speedMode()) {
            // 速度优先：尽量用满可用核心，但避免超线程调度抖动
            cores.coerceIn(2, 6)
        } else {
            min(4, cores.coerceAtLeast(2))
        }
    }

    private fun buildPrompt(system: String, user: String): String = buildString {
        append("<start_of_turn>user\n")
        if (system.isNotBlank()) append(system).append("\n\n")
        append(user)
        append("<end_of_turn>\n<start_of_turn>model\n")
    }

    private fun buildChatPrompt(system: String, turns: List<ChatTurn>): String = buildString {
        var systemPending = system.isNotBlank()
        turns.forEach { turn ->
            append("<start_of_turn>").append(if (turn.fromUser) "user" else "model").append('\n')
            if (turn.fromUser && systemPending) {
                append(system).append("\n\n")
                systemPending = false
            }
            append(turn.text.trim()).append("<end_of_turn>\n")
        }
        if (systemPending) append("<start_of_turn>user\n").append(system).append("<end_of_turn>\n")
        append("<start_of_turn>model\n")
    }
}

/** 一条对话消息，fromUser 为 false 表示模型回复。 */
data class ChatTurn(
    val fromUser: Boolean,
    val text: String
)
