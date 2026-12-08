package com.core.table

import com.core.ai.entity.IAI
import com.core.ai.isTimeoutLike
import com.core.ai.model.ChatDelta
import com.core.ai.model.ChatMessage
import com.core.ai.model.ChatReply
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 牌桌上「某一步请求失败、等待用户决定重发或放弃」的提示载体。
 */
data class TableRetryPrompt(
    val seat: Int,
    val message: String,
    val attempt: Int,
    val at: Long = System.currentTimeMillis(),
)

enum class RetryDecision { RETRY, GIVE_UP }

/**
 * 串行挂起等待用户决定「重发/放弃」的协调器：并发阶段多个座位同时出错时，牌桌上一次只展示一条提示。
 */
class TableRetryCoordinator {
    private val _prompt = MutableStateFlow<TableRetryPrompt?>(null)
    val prompt: StateFlow<TableRetryPrompt?> = _prompt.asStateFlow()

    private val lock = Mutex()

    @Volatile
    private var gate: CompletableDeferred<RetryDecision>? = null

    /** 发布提示并挂起，直到界面点击「重新请求」或「放弃」。 */
    suspend fun park(seat: Int, message: String, attempt: Int): RetryDecision = lock.withLock {
        val deferred = CompletableDeferred<RetryDecision>()
        gate = deferred
        _prompt.value = TableRetryPrompt(seat, message, attempt)
        try {
            deferred.await()
        } finally {
            if (gate === deferred) {
                gate = null
                _prompt.value = null
            }
        }
    }

    fun resolve(decision: RetryDecision) {
        gate?.complete(decision)
    }

    /** 换局或退出时调用，清理可能仍处于等待中的提示。 */
    fun cancelAll() {
        gate?.cancel()
        gate = null
        _prompt.value = null
    }
}

/**
 * 为桌游座位模型包装一层「可重试传输错误 / 空回复挂起重发」装饰器。
 *
 * - 超时与结构化格式错误交给各自的看门狗与 `decide()` 处理；
 * - 流式请求仅在正文尚未吐字时才允许原地重发，避免牌桌上重复前半句。
 */
open class RetryableAI(
    private val delegate: IAI,
    private val seat: Int,
    private val seatName: String,
    private val coordinator: TableRetryCoordinator,
    private val modelIdFormatter: (String) -> String = { it },
) : IAI by delegate {

    override suspend fun chat(
        messages: List<ChatMessage>,
        model: String,
        systemPrompt: String?,
        enableThinking: Boolean,
        jsonMode: Boolean,
        webSearch: Boolean,
    ): String {
        var attempt = 0
        while (true) {
            try {
                return delegate.chat(
                    messages, model, systemPrompt, enableThinking, jsonMode, webSearch,
                )
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                if (!t.isRetryableTransport()) throw t
                attempt++
                when (park(t, model, attempt)) {
                    RetryDecision.RETRY -> continue
                    RetryDecision.GIVE_UP -> throw t
                }
            }
        }
    }

    override suspend fun chatWithUsage(
        messages: List<ChatMessage>,
        model: String,
        systemPrompt: String?,
        enableThinking: Boolean,
        jsonMode: Boolean,
        webSearch: Boolean,
    ): ChatReply {
        var attempt = 0
        while (true) {
            try {
                return delegate.chatWithUsage(
                    messages, model, systemPrompt, enableThinking, jsonMode, webSearch,
                )
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                if (!t.isRetryableTransport()) throw t
                attempt++
                when (park(t, model, attempt)) {
                    RetryDecision.RETRY -> continue
                    RetryDecision.GIVE_UP -> throw t
                }
            }
        }
    }

    override fun chatStream(
        messages: List<ChatMessage>,
        model: String,
        systemPrompt: String?,
        enableThinking: Boolean,
        jsonMode: Boolean,
        webSearch: Boolean,
    ): Flow<ChatDelta> = flow {
        var attempt = 0
        while (true) {
            var emittedContent = false
            var failure: Throwable? = null
            try {
                delegate.chatStream(
                    messages, model, systemPrompt, enableThinking, jsonMode, webSearch,
                )
                    .collect { delta ->
                        if (delta.content.isNotEmpty()) emittedContent = true
                        emit(delta)
                    }
                return@flow
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                failure = t
            }
            val error = failure!!
            if (emittedContent && !error.isEmptyReply()) throw error
            if (!error.isRetryableTransport()) throw error
            attempt++
            when (park(error, model, attempt)) {
                RetryDecision.RETRY -> continue
                RetryDecision.GIVE_UP -> throw error
            }
        }
    }

    private suspend fun park(error: Throwable, model: String, attempt: Int): RetryDecision {
        val cleanModel = modelIdFormatter(model)
        val modelTag = listOf(delegate.brandName.trim(), cleanModel.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" · ")
        val who = if (modelTag.isNotEmpty()) "${seat} 号 $seatName（$modelTag）" else "${seat} 号 $seatName"
        return coordinator.park(seat, "$who：${readableReason(error)}", attempt)
    }
}

private fun Throwable.isRetryableTransport(): Boolean {
    if (isTimeoutLike()) return false
    if (isEmptyReply()) return true
    return when (this::class.simpleName) {
        "ServerException",
        "NetworkException",
        "UnauthorizedException",
        "NotFoundException",
        "UnsupportedOperationException" -> true
        else -> false
    }
}

private fun Throwable.isEmptyReply(): Boolean =
    this is IllegalStateException && message?.contains("没有返回内容") == true

private fun readableReason(error: Throwable): String {
    val raw = error.message
        ?.replace(Regex("""^\[[^\]]+]\s*"""), "")
        ?.take(160)
        ?.takeIf { it.isNotBlank() }
        ?: "请求失败"
    return when {
        raw.contains("429") -> "请求过于频繁，被上游限流（429）"
        raw.contains("402") -> "账户余额不足（402）"
        raw.contains("401") || raw.contains("403") -> "API Key 无效或无权限"
        raw.contains("404") -> "模型不存在或未开通（404）"
        else -> raw
    }
}
