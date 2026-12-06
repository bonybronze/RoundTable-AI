package com.feature.clocktower.engine

import com.core.ai.entity.IAI
import com.core.ai.model.TokenUsage
import com.core.table.TableTokenUsage
import com.core.table.TableVisibility
import com.feature.clocktower.game.ClocktowerGame
import com.feature.clocktower.game.ClocktowerPhase
import kotlinx.serialization.Serializable

data class ClocktowerSeatAgent(
    val friendId: String,
    val model: String,
    val thinkingEnabled: Boolean,
    val ai: IAI,
    val personaPrompt: String? = null,
)

@Serializable
enum class ClocktowerMsgKind {
    /** 说书人公开公告（天亮死亡通报、猎手开枪结果、处决公告、胜负结算）。 */
    STORYTELLER,
    /** 广场公开发言。 */
    SPEECH,
    /** 白天双人私聊（通过 TableVisibility.Participants 严格隔离）。 */
    WHISPER,
    /** 发起提名与唱票通报。 */
    NOMINATION,
    /** 顺时针逐位公开投票结果（公开表态 + 思考原因仅限本人/复盘可见）。 */
    VOTE,
    /** 说书人单独发给该玩家的夜间信息 / 行动记录（仅本人与复盘可见）。 */
    NIGHT_SECRET,
}

@Serializable
data class ClocktowerMessage(
    val day: Int,
    val phase: ClocktowerPhase,
    val seat: Int? = null,
    val kind: ClocktowerMsgKind,
    val visibility: TableVisibility = TableVisibility.Public,
    val text: String,
    val reasoning: String = "",
    val usage: TableTokenUsage = TableTokenUsage(),
    val createdAt: Long = 0L,
) {
    val isPublic: Boolean get() = visibility.isPublic
    fun visibleTo(seat: Int): Boolean = visibility.visibleTo(seat)

    val isSpokenOutLoud: Boolean
        get() = kind == ClocktowerMsgKind.STORYTELLER ||
            kind == ClocktowerMsgKind.SPEECH ||
            kind == ClocktowerMsgKind.NOMINATION
}

@Serializable
data class ClocktowerTable(
    val game: ClocktowerGame,
    val transcript: List<ClocktowerMessage> = emptyList(),
    val totalUsage: TableTokenUsage = TableTokenUsage(),
) {
    val publicTranscript: List<ClocktowerMessage>
        get() = transcript.filter { it.isPublic }

    fun transcriptFor(seat: Int): List<ClocktowerMessage> =
        transcript.filter { it.visibleTo(seat) }

    fun append(message: ClocktowerMessage): ClocktowerTable = copy(
        transcript = transcript + message,
        totalUsage = totalUsage + message.usage,
    )
}

data class ClocktowerProgress(
    val day: Int,
    val phase: ClocktowerPhase,
    val step: Int,
    val total: Int,
    val seat: Int? = null,
    val seats: List<Int> = emptyList(),
    val note: String? = null,
    val deadlineMs: Long? = null,
    val activePairs: List<Pair<Int, Int>> = emptyList(),
    val activeRooms: List<List<Int>> = emptyList(),
)

data class ClocktowerLive(
    val seat: Int,
    val day: Int,
    val phase: ClocktowerPhase,
    val text: String = "",
    val reasoning: String = "",
    val isDecision: Boolean = false,
    val usage: TokenUsage = TokenUsage.EMPTY,
)

@Serializable
data class ClocktowerSnapshot(
    val table: ClocktowerTable,
    val customPrompt: String? = null,
    val limitName: String = "STANDARD",
    val thinkingOff: Set<Int> = emptySet(),
    val hasHuman: Boolean = false,
)
