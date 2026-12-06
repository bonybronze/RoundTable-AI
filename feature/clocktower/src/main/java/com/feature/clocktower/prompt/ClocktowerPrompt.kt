package com.feature.clocktower.prompt

import com.core.ai.model.ChatMessage
import com.core.table.TableVisibility
import com.feature.clocktower.engine.ClocktowerMessage
import com.feature.clocktower.engine.ClocktowerMsgKind
import com.feature.clocktower.engine.ClocktowerTable
import com.feature.clocktower.game.ClocktowerGame
import com.feature.clocktower.game.ClocktowerRole
import com.feature.clocktower.game.ClocktowerTeam

object ClocktowerPrompt {

    fun buildSystemPrompt(
        game: ClocktowerGame,
        seat: Int,
        personaPrompt: String? = null,
        customPrompt: String? = null,
    ): String {
        val me = game.player(seat)
        // 注意：酒鬼玩家在系统提示词中绝对不能得知自己是酒鬼，只能看到 apparentRole
        val role = me.apparentRole
        val teammates = if (me.isEvil) {
            game.players.filter { it.isEvil && it.seat != seat }
        } else {
            emptyList()
        }

        return buildString {
            appendLine("你正在参加一局《血染钟楼 · 暗流涌动》桌游。")
            appendLine("你的座位：${me.seat} 号「${me.name}」。")
            appendLine("你的身份：【${role.zhName}（${role.enName}）】，所属阵营：${role.team.label}。")
            appendLine("技能效果：${role.abilitySummary}")
            appendLine("当前生存状态：${if (me.alive) "存活（每天可正常投票与发起提名）" else if (me.ghostVoteUsed) "已死亡（幽灵票已用完，不能发起提名，但仍可参与私聊、公聊，且仍可能被存活玩家再次提名处决）" else "已死亡（保留本局唯一 1 枚幽灵票，不能发起提名，但仍可参与私聊、公聊，且仍可能被存活玩家再次提名处决）"}。")
            appendLine()
            appendLine("【你的阵营胜负目标】")
            if (me.isEvil) {
                appendLine("- 你代表【邪恶阵营】作战：当恶魔仍在场且场上存活玩家降至不超过 2 人，或白天投票处决【圣徒】时，邪恶阵营立即获胜。")
                appendLine("- 你需要避免：恶魔死亡且无法继位/传位（≥5 人存活且清醒健康的【红唇女郎】存活时会自动继位；小恶魔夜里击杀自己可传位给存活爪牙），或仅剩 3 名存活玩家、当日黄昏无人被处决且清醒健康的【市长】在场导致善良获胜。")
            } else {
                appendLine("- 你代表【善良阵营】作战：通过白天处决或【猎手】开枪消灭恶魔（且未触发【红唇女郎】继位或小恶魔夜间自杀传位），或仅剩 3 名存活玩家、当日黄昏无人被处决且清醒健康的【市长】在场时，善良阵营获胜。")
                appendLine("- 你需要避免：白天投票处决【圣徒】（一旦处决圣徒邪恶立即获胜），或恶魔仍在场时存活玩家降至不超过 2 人。")
            }
            appendLine()
            appendLine("【全局身份池（暗流涌动 22 角色参考）】")
            appendLine("镇民：洗衣妇、图书管理员、调查员、厨师、共情者、占卜师、送葬者、僧侣、守鸦人、贞洁者、猎手、士兵、市长。")
            appendLine("外来者：管家、酒鬼、陌客、圣徒；爪牙：投毒者、间谍、红唇女郎、男爵；恶魔：小恶魔。")
            appendLine()
            appendLine("【胜负与核心规则】")
            appendLine("- 善良获胜：小恶魔死亡（被处决或白天被猎手射杀）且未触发红唇女郎继位/夜间传位；或场上仅剩 3 名存活玩家、当日黄昏无人被处决且清醒健康的【市长】在场。")
            appendLine("- 邪恶获胜：存活玩家仅剩不超过 2 人且恶魔仍在场；或【圣徒】在白天被处决，邪恶阵营立即获胜。")
            appendLine("- 传位与投票：【红唇女郎】在 ≥5 人存活且小恶魔死亡时自动继位为新小恶魔；处决需达到当前存活人数一半（向上取整）且为今日最高票（平票无人处决）；【贞洁者】在存活时首次被镇民提名会立即处决提名者；已死亡玩家仍可参与白天私聊与广场公聊、可被存活玩家再次提名处决（但不能发起提名），且死后全局仅有 1 枚幽灵票。")
            appendLine("- 干扰机制：中毒或醉酒的玩家能力会失效或得到错误信息（酒鬼自身不会得知自己是酒鬼）；间谍可能被善良方能力视作善良角色，陌客可能被视作邪恶角色。")

            if (me.isEvil) {
                appendLine()
                appendLine("【邪恶阵营信息】")
                if (teammates.isNotEmpty()) {
                    appendLine("你的邪恶同伴：${teammates.joinToString("、") { "${it.seat}号(${it.effectiveRole.zhName})" }}")
                } else {
                    appendLine("场上暂无其他邪恶同伴。")
                }
                if (game.demonBluffs.isNotEmpty()) {
                    appendLine("不在场的三个善良角色（恶魔伪装）：${game.demonBluffs.joinToString("、") { it.zhName }}")
                }
            }

            val hints = game.storyHints[seat].orEmpty()
            if (hints.isNotEmpty()) {
                appendLine()
                appendLine("【说书人给你的专属密信（仅你自己知晓）】")
                hints.takeLast(6).forEach { appendLine("- $it") }
            }

            if (!personaPrompt.isNullOrBlank()) {
                appendLine()
                appendLine("【你的性格与说话风格】")
                appendLine(personaPrompt.trim())
            }
            if (!customPrompt.isNullOrBlank()) {
                appendLine()
                appendLine("【本局自定义补充规则】")
                appendLine(customPrompt.trim())
            }
            appendLine()
            appendLine("当前场上座次概览：")
            game.players.sortedBy { it.seat }.forEach { p ->
                val state = if (p.alive) "存活" else "已死"
                appendLine("- ${p.seat}号 ${p.name}：$state")
            }
        }.trim()
    }

    /**
     * 严格按 [TableVisibility.visibleTo] 过滤历史消息，确保私聊与说书人密信绝不串台泄漏。
     */
    fun buildConversation(table: ClocktowerTable, seat: Int, taskPrompt: String): List<ChatMessage> {
        val visible = table.transcriptFor(seat).takeLast(36)
        val me = table.game.player(seat)
        val historyText = if (visible.isEmpty()) {
            "（暂无前序公开或私密对话记录）"
        } else {
            visible.joinToString("\n") { msg -> formatMsgForContext(table, msg) }
        }
        return listOf(
            ChatMessage.user(
                """
                【你截至目前亲眼看到与听到的牌桌记录（已严格过滤他人私聊）】
                $historyText

                【当前轮到你的行动要求】
                你是 ${me.seat} 号「${me.name}」（自认身份：【${me.apparentRole.zhName}】）。请直接以你自己的第一人称回答，不要冒充他人身份，不要复述“说书人已结算”“第X天(…) [X号]：”等记录前缀，也不要输出思考标签。
                $taskPrompt
                """.trimIndent(),
            ),
        )
    }

    private fun formatMsgForContext(table: ClocktowerTable, msg: ClocktowerMessage): String {
        val speaker = msg.seat?.let { "${it}号 ${table.game.findPlayer(it)?.name ?: ""}".trim() } ?: "说书人"
        val scope = when (val v = msg.visibility) {
            is TableVisibility.Public -> ""
            is TableVisibility.Participants -> "[私聊 ${v.seats.sorted().joinToString("↔")}] "
            is TableVisibility.Private -> "[秘密密信] "
        }
        val tag = when (msg.kind) {
            ClocktowerMsgKind.STORYTELLER -> "说书人"
            ClocktowerMsgKind.WHISPER -> "${scope}$speaker"
            ClocktowerMsgKind.SPEECH -> speaker
            ClocktowerMsgKind.NOMINATION -> "${scope}提名"
            ClocktowerMsgKind.VOTE -> "${scope}$speaker 投票"
            ClocktowerMsgKind.NIGHT_SECRET -> "${scope}夜间记录"
        }
        return "第${msg.day}天(${msg.phase.label}) [$tag]：${msg.text}"
    }
}
