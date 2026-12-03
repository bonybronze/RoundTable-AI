package com.core.table

import com.core.ai.entity.IAI
import com.core.ai.model.ChatMessage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 轮到人类席位时，将这一步的上下文与交互意图原样交给界面。 */
data class TableHumanTurn(
    val systemPrompt: String,
    val messages: List<ChatMessage>,
    val jsonMode: Boolean,
    val phase: String? = null,
    val actionTag: String? = null,
)

/**
 * 人类桌游席位的 [IAI] 代理实现：
 * 轮到人类操作时挂起 [chat] 并推送 [turn]，由界面提交答案后唤醒恢复，使编排层无需区分人与 AI。
 */
class TableHumanSeatAI(
    private val onTurnChanged: (TableHumanTurn?) -> Unit = {},
) : IAI {

    private val _turn = MutableStateFlow<TableHumanTurn?>(null)
    val turn: StateFlow<TableHumanTurn?> = _turn.asStateFlow()

    @Volatile
    private var waiter: CompletableDeferred<String>? = null

    val waiting: Boolean get() = waiter != null

    @Volatile
    var currentPhase: String? = null

    @Volatile
    var currentActionTag: String? = null

    override suspend fun requestModel() = Unit

    override var modelSet: MutableSet<String> = mutableSetOf()

    override var brandName: String = "你"
    override var company: String = "本机"

    override suspend fun chat(
        messages: List<ChatMessage>,
        model: String,
        systemPrompt: String?,
        enableThinking: Boolean,
        jsonMode: Boolean,
        webSearch: Boolean,
    ): String {
        val deferred = CompletableDeferred<String>()
        waiter = deferred
        val current = TableHumanTurn(
            systemPrompt = systemPrompt.orEmpty(),
            messages = messages,
            jsonMode = jsonMode,
            phase = currentPhase,
            actionTag = currentActionTag,
        )
        _turn.value = current
        onTurnChanged(current)
        try {
            return deferred.await()
        } finally {
            waiter = null
            _turn.value = null
            onTurnChanged(null)
        }
    }

    fun submit(reply: String): Boolean {
        val current = waiter ?: return false
        return current.complete(reply)
    }

    @Deprecated("人类座位不走单条消息接口")
    override suspend fun chat(message: String, model: String): String =
        chat(listOf(ChatMessage.user(message)), model)
}
