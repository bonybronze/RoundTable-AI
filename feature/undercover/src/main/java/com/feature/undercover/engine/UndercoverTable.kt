package com.feature.undercover.engine

import com.core.ai.model.TokenUsage
import com.feature.undercover.game.UndercoverGame
import com.feature.undercover.game.UndercoverPhase
import kotlinx.serialization.Serializable

@Serializable
enum class UndercoverMsgKind {
    /** 裁判/系统播报（开局、轮次与起始发言位、投票结果、淘汰/胜负公告）。 */
    SYSTEM,
    /** 常规轮流描述发言。 */
    SPEECH,
    /** 平票 PK 补充发言。 */
    PK_SPEECH,
    /** AI 投票时的私密理由（仅复盘、观战或开启思维气泡时展示，绝不进入其他 AI 上下文）。 */
    VOTE_THOUGHT,
    /** 被投出的白板发起爆词反杀的公开猜词宣言。 */
    WHITEBOARD_GUESS,
}

@Serializable
data class StoredTokenUsage(
    val input: Int = 0,
    val output: Int = 0,
    val estimated: Boolean = false,
) {
    val total: Int get() = input + output

    operator fun plus(other: StoredTokenUsage): StoredTokenUsage = StoredTokenUsage(
        input = input + other.input,
        output = output + other.output,
        estimated = estimated || other.estimated,
    )

    companion object {
        fun from(usage: TokenUsage): StoredTokenUsage =
            StoredTokenUsage(input = usage.input, output = usage.output, estimated = usage.estimated)
    }
}

@Serializable
data class UndercoverMessage(
    val round: Int,
    val phase: UndercoverPhase,
    val seat: Int? = null,
    val kind: UndercoverMsgKind,
    val text: String,
    val reasoning: String = "",
    val usage: StoredTokenUsage = StoredTokenUsage(),
    val createdAt: Long = 0L,
) {
    /** 是否对所有存活 AI 可见。私密投票理由绝不可泄露给其他玩家。 */
    val isPublicForAi: Boolean
        get() = kind != UndercoverMsgKind.VOTE_THOUGHT

    /** 是否属于可朗读出来的公开发言或播报。 */
    val isSpokenOutLoud: Boolean
        get() = kind != UndercoverMsgKind.VOTE_THOUGHT
}

@Serializable
data class UndercoverTable(
    val game: UndercoverGame,
    val transcript: List<UndercoverMessage> = emptyList(),
    val totalUsage: StoredTokenUsage = StoredTokenUsage(),
) {
    fun append(message: UndercoverMessage): UndercoverTable = copy(
        transcript = transcript + message,
        totalUsage = totalUsage + message.usage,
    )
}

data class UndercoverProgress(
    val round: Int,
    val phase: UndercoverPhase,
    val step: Int,
    val total: Int,
    val seat: Int? = null,
)

data class UndercoverLive(
    val seat: Int,
    val round: Int,
    val phase: UndercoverPhase,
    val content: String,
    val reasoning: String,
)
