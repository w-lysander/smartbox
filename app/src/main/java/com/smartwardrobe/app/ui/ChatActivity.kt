package com.smartwardrobe.app.ui

import com.smartwardrobe.app.data.UiSkins
import com.google.android.material.color.MaterialColors
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.smartwardrobe.app.R
import com.smartwardrobe.app.data.AiMemory
import com.smartwardrobe.app.data.AiOutfitService
import com.smartwardrobe.app.data.ChatTurn
import com.smartwardrobe.app.data.LocalLlm
import com.smartwardrobe.app.data.Prefs
import com.smartwardrobe.app.data.TokenSink
import com.smartwardrobe.app.data.WardrobeRepository
import com.smartwardrobe.app.data.WeatherRepository
import com.smartwardrobe.app.databinding.ActivityChatBinding
import com.smartwardrobe.app.databinding.ItemChatMessageBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * 和本地 Gemma（或已配置的云端服务）简单对话。
 */
class ChatActivity : AppCompatActivity() {

    private lateinit var binding: ActivityChatBinding
    private lateinit var prefs: Prefs
    private val service = AiOutfitService()
    private val adapter = ChatAdapter()
    private val messages = mutableListOf<ChatMessage>()
    private val history = mutableListOf<ChatTurn>()
    private var generating = false

    private data class ChatMessage(var text: String, val fromUser: Boolean)

    override fun onCreate(savedInstanceState: Bundle?) {
        UiSkins.apply(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        UiSkins.applyBarIcons(this)
        binding = ActivityChatBinding.inflate(layoutInflater)
        setContentView(binding.root)
        prefs = Prefs(this)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            insets
        }

        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.rvChat.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        binding.rvChat.adapter = adapter

        binding.btnSend.setOnClickListener { if (generating) LocalLlm.cancel() else send() }
        binding.etInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                send()
                true
            } else {
                false
            }
        }

        messages.add(ChatMessage(getString(R.string.chat_welcome), false))
        history.addAll(AiMemory.history(prefs))
        history.forEach { messages.add(ChatMessage(it.text, it.fromUser)) }
        adapter.submit(messages)
        renderStatus()
        renderMemoryStatus()
        prepareModel()
        refreshTodayWeather()
        scrollToBottom()
    }

    override fun onDestroy() {
        if (generating) LocalLlm.cancel()
        super.onDestroy()
    }

    private fun renderStatus() {
        val local = LocalLlm.isActive()
        val config = prefs.aiConfig()
        binding.tvStatus.setOnClickListener(null)
        when {
            local -> binding.tvStatus.text = getString(
                R.string.chat_status_local,
                prefs.localModelLabel.ifBlank { "Gemma" }
            )
            prefs.aiEnabled && config.isReady -> binding.tvStatus.text =
                getString(R.string.chat_status_cloud, config.model)
            else -> {
                binding.tvStatus.text = getString(R.string.chat_status_none)
                binding.tvStatus.setOnClickListener {
                    startActivity(Intent(this, LocalModelActivity::class.java))
                }
            }
        }
    }

    private fun renderMemoryStatus() {
        val hasSummary = prefs.aiChatSummary.isNotBlank()
        binding.tvMemory.text = getString(
            if (hasSummary) R.string.chat_memory_with_summary else R.string.chat_memory_recent,
            history.size
        )
    }

    private fun prepareModel() {
        if (!LocalLlm.isActive()) return
        lifecycleScope.launch {
            binding.tvStatus.text = getString(R.string.chat_preparing)
            val result = LocalLlm.ensureLoaded(this@ChatActivity)
            if (isFinishing) return@launch
            if (result.isFailure) {
                binding.tvStatus.text = getString(
                    R.string.chat_prepare_failed,
                    result.exceptionOrNull()?.message ?: "加载失败"
                )
                binding.tvStatus.setOnClickListener {
                    startActivity(Intent(this@ChatActivity, LocalModelActivity::class.java))
                }
            } else {
                renderStatus()
            }
        }
    }

    /** 对话要知道今天的天气：缓存缺失或跨天时静默刷新一次。 */
    private fun refreshTodayWeather() {
        val cached = prefs.cachedWeather()
        val stale = cached == null ||
            cached.city != prefs.cityName ||
            !AiMemory.isToday(cached.updatedAt)
        if (!stale) return
        lifecycleScope.launch {
            runCatching {
                WeatherRepository().load(prefs.latitude, prefs.longitude, prefs.cityName)
            }.onSuccess { latest ->
                if (latest.city == prefs.cityName) prefs.saveWeather(latest)
            }
        }
    }

    private fun send() {
        if (generating) return
        val text = binding.etInput.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        val inputBudget = if (LocalLlm.isActive()) 320 else 2400
        if (AiMemory.estimateTokens(text) > inputBudget) {
            Toast.makeText(this, R.string.chat_input_too_long, Toast.LENGTH_SHORT).show()
            return
        }
        binding.etInput.setText("")

        messages.add(ChatMessage(text, true))
        messages.add(ChatMessage("", false))
        history.add(ChatTurn(true, text))
        AiMemory.saveHistory(prefs, history)
        renderMemoryStatus()
        adapter.submit(messages)
        scrollToBottom()
        setGenerating(true)

        lifecycleScope.launch {
            try {
                val local = LocalLlm.isActive()
                val config = prefs.aiConfig()
                val memory = AiMemory.prepare(prefs, config, history.toList(), local)
                history.clear()
                history.addAll(memory.turns)
                renderMemoryStatus()
                if (memory.compacted) {
                    Toast.makeText(
                        this@ChatActivity,
                        R.string.chat_memory_compacted,
                        Toast.LENGTH_SHORT
                    ).show()
                }
                val system = AiMemory.systemPrompt(
                    prefs,
                    WardrobeRepository.get(this@ChatActivity),
                    memory.summary,
                    local
                )
                val reply = if (local) {
                    val loaded = LocalLlm.ensureLoaded(this@ChatActivity)
                    if (loaded.isFailure) {
                        throw IOException(loaded.exceptionOrNull()?.message ?: "模型加载失败")
                    }
                    LocalLlm.chat(
                        system = system,
                        turns = memory.turns,
                        maxTokens = if (prefs.localSpeedMode) 256 else 384,
                        sink = TokenSink { piece ->
                            runOnUiThread {
                                if (!isFinishing) {
                                    val last = messages.lastOrNull() ?: return@runOnUiThread
                                    last.text += piece
                                    notifyLast()
                                }
                            }
                        }
                    )
                } else {
                    service.chat(
                        config,
                        system,
                        memory.turns.map { (if (it.fromUser) "user" else "assistant") to it.text }
                    )
                }
                if (isFinishing) return@launch
                val cleaned = reply.trim()
                messages.last().text = cleaned.ifBlank { getString(R.string.chat_empty_reply) }
                notifyLast()
                if (cleaned.isNotBlank()) {
                    history.add(ChatTurn(false, cleaned))
                    AiMemory.saveHistory(prefs, history)
                    renderMemoryStatus()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isFinishing) return@launch
                messages.last().text = getString(
                    R.string.chat_error,
                    e.message ?: "未知错误"
                )
                notifyLast()
            } finally {
                if (!isFinishing) {
                    setGenerating(false)
                    scrollToBottom()
                }
            }
        }
    }

    private fun setGenerating(value: Boolean) {
        generating = value
        binding.btnSend.text = getString(if (value) R.string.chat_stop else R.string.chat_send)
    }

    private fun notifyLast() {
        if (messages.isEmpty()) return
        adapter.notifyItemChanged(messages.size - 1)
        scrollToBottom()
    }

    private fun scrollToBottom() {
        binding.rvChat.post {
            if (messages.isNotEmpty()) binding.rvChat.scrollToPosition(messages.size - 1)
        }
    }

    private inner class ChatAdapter : RecyclerView.Adapter<ChatAdapter.Holder>() {

        fun submit(list: List<ChatMessage>) = notifyDataSetChanged()

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val item = ItemChatMessageBinding.inflate(
                LayoutInflater.from(parent.context), parent, false
            )
            return Holder(item)
        }

        override fun getItemCount(): Int = messages.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            holder.bind(messages[position])
        }

        inner class Holder(private val item: ItemChatMessageBinding) :
            RecyclerView.ViewHolder(item.root) {

            fun bind(message: ChatMessage) {
                item.tvMessage.text = message.text
                val params = item.tvMessage.layoutParams as ViewGroup.MarginLayoutParams
                if (message.fromUser) {
                    item.root.gravity = Gravity.END
                    item.tvMessage.setBackgroundResource(R.drawable.bg_chat_user)
                    item.tvMessage.setTextColor(MaterialColors.getColor(item.tvMessage, R.attr.colorOnPrimary, 0))
                    params.marginStart = 44
                    params.marginEnd = 0
                } else {
                    item.root.gravity = Gravity.START
                    item.tvMessage.setBackgroundResource(R.drawable.bg_chat_ai)
                    item.tvMessage.setTextColor(MaterialColors.getColor(item.tvMessage, R.attr.colorOnSurface, 0))
                    params.marginStart = 0
                    params.marginEnd = 44
                }
                item.tvMessage.layoutParams = params
            }
        }
    }
}
