package com.feature.werewolf.engine

import com.core.ai.entity.IAI
import com.core.ai.model.ChatMessage
import com.core.table.TableHumanSeatAI
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 轮到人类时，把「模型本该看到的东西」原样交给界面。 */
data class HumanTurn(
    val systemPrompt: String,
    val messages: List<ChatMessage>,
    /** true 表示这次要的是结构化决策（JSON），false 是自由发言。 */
    val jsonMode: Boolean,
    val phase: String? = null,
    val explodeWatch: Boolean = false,
)

/**
 * 人类座位的「模型」：底层挂起/唤醒机制委托给 `:core:table` 的 [TableHumanSeatAI]。
 */
class HumanSeatAI : IAI {

    private val _turn = MutableStateFlow<HumanTurn?>(null)
    val turn: StateFlow<HumanTurn?> = _turn.asStateFlow()

    private val core = TableHumanSeatAI { waitingTurn ->
        _turn.value = waitingTurn?.let {
            HumanTurn(
                systemPrompt = it.systemPrompt,
                messages = it.messages,
                jsonMode = it.jsonMode,
                phase = it.phase,
                explodeWatch = it.actionTag == ACTION_EXPLODE_WATCH,
            )
        }
    }

    val waiting: Boolean get() = core.waiting

    var currentPhase: String?
        get() = core.currentPhase
        set(value) {
            core.currentPhase = value
        }

    var currentExplodeWatch: Boolean
        get() = core.currentActionTag == ACTION_EXPLODE_WATCH
        set(value) {
            core.currentActionTag = if (value) ACTION_EXPLODE_WATCH else null
        }

    override suspend fun requestModel() = core.requestModel()

    override var modelSet: MutableSet<String>
        get() = core.modelSet
        set(value) {
            core.modelSet = value
        }

    override var brandName: String
        get() = core.brandName
        set(value) {
            core.brandName = value
        }

    override var company: String
        get() = core.company
        set(value) {
            core.company = value
        }

    override suspend fun chat(
        messages: List<ChatMessage>,
        model: String,
        systemPrompt: String?,
        enableThinking: Boolean,
        jsonMode: Boolean,
        webSearch: Boolean,
    ): String = core.chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch)

    fun submit(reply: String): Boolean = core.submit(reply)

    @Suppress("DEPRECATION")
    @Deprecated("人类座位不走单条消息接口")
    override suspend fun chat(message: String, model: String): String =
        chat(listOf(ChatMessage.user(message)), model)

    private companion object {
        const val ACTION_EXPLODE_WATCH = "explode_watch"
    }
}
