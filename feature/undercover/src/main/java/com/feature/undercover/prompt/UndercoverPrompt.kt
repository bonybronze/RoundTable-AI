package com.feature.undercover.prompt

import com.core.ai.model.ChatMessage
import com.feature.undercover.engine.UndercoverMessage
import com.feature.undercover.engine.UndercoverMsgKind
import com.feature.undercover.game.SpeechLength
import com.feature.undercover.game.UndercoverGame
import com.feature.undercover.game.UndercoverPlayer
import com.feature.undercover.game.UndercoverRole

/**
 * 「谁是卧底」提示词拼装器。
 *
 * 严格遵循防剧透原则：
 * 1. 非白板玩家只拿到自己的底牌词语，**不知道自己究竟是平民还是卧底**；
 * 2. 永远不向任何玩家暴露场上其他人的词语、真实身份或私密投票理由；
 * 3. 每轮现拼 system prompt，保证长对局截断后依然记得自己的底牌与当前存活座位。
 */
object UndercoverPrompt {

    fun systemPrompt(
        player: UndercoverPlayer,
        game: UndercoverGame,
        personaPrompt: String,
        speechLength: SpeechLength,
        customPrompt: String? = null,
    ): String = buildString {
        if (personaPrompt.isNotBlank()) {
            append(personaPrompt.trim())
            append("\n\n")
        }
        append("你正在参与一局《谁是卧底》桌面推理游戏，你的座位是「${player.seat}号 ${player.name}」。\n")
        append("请始终保持你的性格语气与说话习惯，用自然的简体中文第一人称发言。\n\n")

        append("【当前对局规则与状态】\n")
        val ucCount = game.players.count { it.role == UndercoverRole.UNDERCOVER }
        val wbCount = game.players.count { it.role == UndercoverRole.WHITEBOARD }
        append("- 本局共 ${game.players.size} 人：平民 ${game.players.size - ucCount - wbCount} 名、卧底 $ucCount 名")
        if (wbCount > 0) append("、白板 $wbCount 名")
        append("。第 ${game.round} 轮。\n")
        append("- 平民与卧底拿到的词语相似但不同；白板没有词语，需靠听别人描述来伪装；出局时不会公布身份（除非触发白板爆词反杀）。\n")
        append("- 存活名单：")
        append(game.players.joinToString("、") { p ->
            val mark = if (p.seat == player.seat) "(你)" else ""
            val status = if (p.alive) "" else "[已出局]"
            "${p.seat}号${p.name}$mark$status"
        })
        append("\n\n")

        append("【你的秘密底牌（绝对不可直说）】\n")
        if (player.role == UndercoverRole.WHITEBOARD) {
            append("你抽到了【白板】（没有任何词语）！\n")
            append("你的目标：通过仔细听取别人前几轮的描述，猜出大多数人手里的平民词，像真有这个词一样自然附和描述并生存到最后；如果你不幸被票出，你还有唯一一次机会直接猜出平民词并逆袭获胜！\n")
        } else {
            append("你的词语是：「${player.word}」。\n")
            append("注意：系统不会告诉你自己是平民还是卧底！你需要通过听取他人描述，判断自己拿的是多数派词语还是少数派词语。\n")
            append("- 严禁在发言中直接说出「${player.word}」或该词里的任何单字！\n")
            append("- 描述技巧：给出具体但保留模糊空间的特征，既让同阵营听懂暗号，又不让白板或对立面一秒锁定原词；如果你怀疑自己是卧底，可以巧妙向主流特征靠拢伪装。\n")
        }

        append("\n【发言长度建议】\n")
        append("每次公开发言控制在 ${speechLength.hint} 左右，口语自然，像线下桌游接话一样直接开口，不要加括号动作描写或编号前缀。")

        if (!customPrompt.isNullOrBlank()) {
            append("\n\n【本局补充设定】\n")
            append(customPrompt.trim())
        }
    }

    /** 将公开历史整理为模型上下文，严格过滤掉任何人的 VOTE_THOUGHT 隐私内容。 */
    fun buildHistory(
        seat: Int,
        transcript: List<UndercoverMessage>,
        players: List<UndercoverPlayer>,
    ): List<ChatMessage> {
        val nameOf = players.associate { it.seat to it.name }
        val result = mutableListOf<ChatMessage>()
        for (msg in transcript) {
            if (!msg.isPublicForAi) continue
            val role = if (msg.seat == seat && (msg.kind == UndercoverMsgKind.SPEECH || msg.kind == UndercoverMsgKind.PK_SPEECH)) {
                "assistant"
            } else {
                "user"
            }
            val content = when {
                msg.kind == UndercoverMsgKind.SYSTEM -> "【主持人播报】${msg.text}"
                msg.seat == seat && role == "assistant" -> msg.text
                msg.seat != null -> {
                    val speakerName = nameOf[msg.seat] ?: "${msg.seat}号"
                    val prefix = if (msg.kind == UndercoverMsgKind.PK_SPEECH) "【PK发言】" else ""
                    "${msg.seat}号 $speakerName $prefix：${msg.text}"
                }
                else -> msg.text
            }
            val last = result.lastOrNull()
            if (last != null && last.role == role) {
                result[result.lastIndex] = last.copy(content = "${last.content}\n$content")
            } else {
                result += ChatMessage(role = role, content = content)
            }
        }
        return result
    }

    fun describeTask(game: UndercoverGame, seat: Int): String = buildString {
        append("现在轮到第 ${game.round} 轮发言，请你作为 ${seat} 号给出一条关于你底牌的线索描述。")
        if (game.spokenSeats.isEmpty()) {
            append("你是本轮首位发言者，给出一个适中、不至于太窄也不太送分的切入点。")
        } else {
            append("请结合前面玩家已经说过的信息做出区分或呼应，尽量不要原封不动重复别人刚说过的特征。")
        }
        append("只输出你的公开发言正文，不要输出思维过程。")
    }

    fun pkDescribeTask(game: UndercoverGame, seat: Int): String {
        val rivals = game.pkCandidates.filter { it != seat }.joinToString("、") { "${it}号" }
        return "你与 $rivals 在第 ${game.round} 轮投票打平，现在进入平票 PK 发言阶段。" +
            "请你在不直接说出底牌字眼的前提下，再补充一条能证明你更合群、或指出对手描述矛盾之处的简短辩解。只输出发言正文。"
    }

    fun voteTask(game: UndercoverGame, voterSeat: Int, validTargets: List<Int>, isPk: Boolean): String {
        val candidateDesc = validTargets.joinToString("、") { s ->
            val p = game.player(s)
            "${s}号${p?.name.orEmpty()}"
        }
        return if (isPk) {
            "第 ${game.round} 轮平票 PK 发言已结束。请你在候选人 [$candidateDesc] 中选出 1 位你认为最可疑（词与多数人不同或明显装白板）的玩家投票淘汰。"
        } else {
            "第 ${game.round} 轮所有人发言完毕。请从 [$candidateDesc] 中选出 1 位你认为最可能是卧底或白板的玩家投票放逐。"
        }
    }

    fun whiteboardGuessTask(game: UndercoverGame): String =
        "你在第 ${game.round} 轮被投票淘汰，作为本局的【白板】，你现在拥有唯一一次爆词反杀机会！" +
            "请综合全场至今所有玩家的描述，直接猜出大多数平民手里的底牌词语。"
}
