package com.feature.clocktower.prompt

import com.core.ai.model.ChatMessage
import com.core.table.TableVisibility
import com.feature.clocktower.engine.ClocktowerMessage
import com.feature.clocktower.engine.ClocktowerMsgKind
import com.feature.clocktower.engine.ClocktowerTable
import com.feature.clocktower.game.ClocktowerGame
import com.feature.clocktower.game.ClocktowerRole
import com.feature.clocktower.game.ClocktowerScript
import com.feature.clocktower.game.ClocktowerSetupRules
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
        val scriptRoles = ClocktowerSetupRules.rolesFor(game.script)
        val towns = scriptRoles.filter { it.team == ClocktowerTeam.TOWNSFOLK }.joinToString("、") { it.zhName }
        val outsiders = scriptRoles.filter { it.team == ClocktowerTeam.OUTSIDER }.joinToString("、") { it.zhName }
        val minions = scriptRoles.filter { it.team == ClocktowerTeam.MINION }.joinToString("、") { it.zhName }
        val demons = scriptRoles.filter { it.team == ClocktowerTeam.DEMON }.joinToString("、") { it.zhName }
        val teammates = if (me.isEvil && me.effectiveRole != ClocktowerRole.GOON) {
            game.players.filter { it.isEvil && it.seat != seat }
        } else {
            emptyList()
        }

        return buildString {
            appendLine("你正在参加一局《血染钟楼 · ${game.script.zhName}》桌游。")
            appendLine("你的座位：${me.seat} 号「${me.name}」。")
            appendLine("你的身份：【${role.zhName}（${role.enName}）】，所属阵营：${if (me.isEvil && !role.team.isEvil) "邪恶阵营（已转变）" else role.team.label}。")
            appendLine("技能效果：${role.abilitySummary}")
            val lifeStatus = when {
                me.alive -> "存活（每天可正常投票与发起提名）"
                me.zombuulPseudoDead -> "已进入【僵怖】首次假死状态（对外看似已死亡：不能发起提名，投票将消耗唯一幽灵票，仍可参与私聊与公聊；但你真身仍在隐蔽存活，只要白天无人死亡的夜晚仍可继续杀人）"
                me.vigormortisRetained && me.ghostVoteUsed -> "已死亡（幽灵票已用完，不能发起提名，但因【亡骨魔】能力保留了爪牙技能，夜晚仍可继续发动能力）"
                me.vigormortisRetained -> "已死亡（保留唯一 1 枚幽灵票，不能发起提名，且因【亡骨魔】能力保留了爪牙技能，夜晚仍可继续发动能力）"
                me.ghostVoteUsed -> "已死亡（幽灵票已用完，不能发起提名，但仍可参与私聊、公聊，且仍可能被存活玩家再次提名处决）"
                else -> "已死亡（保留本局唯一 1 枚幽灵票，不能发起提名，但仍可参与私聊、公聊，且仍可能被存活玩家再次提名处决）"
            }
            appendLine("当前生存状态：$lifeStatus。")
            if (me.philosopherOriginalRole != null) {
                appendLine("技能使用状态：你的【哲学家】变身能力已触发，本局请持续以获得的【${role.zhName}】身份与技能参与行动。")
            }
            if (!me.isDemon && (me.slayerUsed || me.foolUsed || me.virginUsed || (me.abilityUsed && me.philosopherOriginalRole == null))) {
                appendLine("技能使用状态：你的每局限一次技能已消耗完毕，请勿再规划发动或自称尚未用过该技能。")
            }
            appendLine()
            val thinksEvil = role.team.isEvil || me.isEvil
            appendLine("【你的阵营胜负目标】")
            if (thinksEvil) {
                appendLine("- 你代表【邪恶阵营】作战：当恶魔仍在场且场上存活玩家降至不超过 2 人，或符合剧本特定邪恶获胜条件时（如处决【圣徒】、无处决触发【涡流】、处决善良【镜像双子】等），邪恶阵营立即获胜。")
                appendLine("- 你需要避免：恶魔死亡且无法继位/传位（【红唇女郎】在 ≥5 人存活时继位、小恶魔自杀传位、【方古】首次杀外来者跳转、【主谋】触发额外一天等），或因【市长】3 人平安夜导致善良获胜。")
            } else {
                appendLine("- 你代表【善良阵营】作战：通过白天处决或能力消灭场上所有恶魔（留意【僵怖】首次假死、【红唇女郎】继位与【方古】外来者跳转），或达成【市长】3 人无处决获胜。")
                appendLine("- 你需要避免：触发邪恶方即时获胜条件（如处决【圣徒】、处决善良【镜像双子】、在【涡流】在场时白天无人被处决），或让存活玩家降至 ≤2 人。")
            }
            appendLine()
            appendLine("【本局剧本身份池（《${game.script.zhName}》共 ${scriptRoles.size} 角色参考）】")
            appendLine("镇民：$towns。")
            appendLine("外来者：$outsiders；爪牙：$minions；恶魔：$demons。")
            appendLine()
            if (game.players.size in ClocktowerSetupRules.MIN_PLAYERS..ClocktowerSetupRules.MAX_PLAYERS) {
                val playerCount = game.players.size
                val baseDist = ClocktowerSetupRules.baseDistribution(playerCount)
                val goodCount = baseDist.townsfolk + baseDist.outsiders
                val evilCount = baseDist.minions + baseDist.demons
                val modifiers = buildList {
                    if (ClocktowerRole.BARON in scriptRoles) add("【男爵】会使外来者 +2、镇民 -2")
                    if (ClocktowerRole.GODFATHER in scriptRoles) add("【教父】会使外来者 +1 或 -1")
                    if (ClocktowerRole.FANG_GU in scriptRoles) add("【方古】会使外来者 +1、镇民 -1")
                    if (ClocktowerRole.VIGORMORTIS in scriptRoles) add("【亡骨魔】会使外来者 -1、镇民 +1")
                }
                appendLine("【本局人数与阵营配置规则】")
                appendLine("- 本局为 $playerCount 人《${game.script.zhName}》，标准默认配置：善良阵营共 $goodCount 人（${baseDist.townsfolk} 名镇民、${baseDist.outsiders} 名外来者）；邪恶阵营共 $evilCount 人（${baseDist.minions} 名爪牙、${baseDist.demons} 名恶魔）。")
                if (modifiers.isNotEmpty()) {
                    appendLine("- 配置修正说明：部分角色可改变开局善良方人数配置（${modifiers.joinToString("；")}），实际在场外来者与镇民人数可能据此增减，但邪恶方总人数不变。")
                }
                appendLine()
            }
            appendLine("【胜负与核心规则】")
            if (game.script == ClocktowerScript.TROUBLE_BREWING) {
                appendLine("- 善良获胜：小恶魔死亡（被处决或猎手射杀）且未触发红唇女郎继位/夜间传位，或触发【市长】3 人局平安黄昏。")
            } else {
                appendLine("- 善良获胜：场上已无存活恶魔（且不存在【镜像双子】共存对峙）或触发【市长】3 人局平安黄昏。")
            }
            appendLine("- 邪恶获胜：存活玩家降至不超过 2 人且恶魔仍在场，或触发特殊角色即胜（【圣徒】被处决 / 【涡流】局白天无人被处决 / 善良【镜像双子】被处决等）。")
            appendLine("- 剧本机制提示：处决需达存活人数一半（向上取整）且最高票；死后仍可私聊、公聊、可被再次提名处决，不能发起提名，保留唯一 1 枚幽灵票。")
            if (game.script == ClocktowerScript.BAD_MOON_RISING) {
                appendLine("- 黯月初升重点：多角色具免死（水手、弄臣、茶艺师、和平主义者、魔鬼代言人）或多死（沙巴洛斯、珀、教父、造谣者、赌徒、月之子），且【僵怖】首次死亡呈假死。")
            } else if (game.script == ClocktowerScript.SECTS_AND_VIOLETS) {
                appendLine("- 梦陨春宵重点：【涡流】在场时全部镇民获得假信息且无人处决即邪恶胜；【诺-达鲺】毒害相邻镇民；【洗脑师】与【畸形秀演员】涉及疯狂伪装；角色可被【麻脸巫婆】【哲学家】【舞蛇人】改变。")
            }
            appendLine("- 干扰机制：中毒或醉酒的玩家能力失效或获得错误信息（酒鬼/疯子自身不知真实处境）。")
            appendLine("- 隐私边界：未进入他人私聊密室时绝不可能听见其中对话，只有对方亲口公开或转述后你才知情，切勿声称自己“亲耳听见”他人私聊。")
            if (game.cerenovusTargetSeat == seat && game.cerenovusMadRole != null) {
                appendLine("- 【紧急疯狂提示】你昨晚被【洗脑师】洗脑，今天必须「疯狂」伪装声称自己是【${game.cerenovusMadRole.zhName}】，否则说书人可能将你处决！")
            }
            if (role == ClocktowerRole.MUTANT) {
                appendLine("- 【疯狂提醒】你是【畸形秀演员】，请伪装成镇民并避免公开「疯狂」声称自己是外来者，否则说书人随时可能将你当场处决。")
            }

            if (me.isEvil && me.effectiveRole != ClocktowerRole.GOON) {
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
                val retainedHints = if (hints.size <= 10) hints else (hints.take(2) + hints.takeLast(8)).distinct()
                appendLine()
                appendLine("【说书人给你的专属密信（仅你自己知晓）】")
                retainedHints.forEach { appendLine("- $it") }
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
        val allVisible = table.transcriptFor(seat)
        val visible = allVisible.takeLast(36)
        // 长对局中将早期的个人夜间密信与自身行动记录固定保留，避免滑出最近 36 条窗口导致“失忆”或编造目标
        val earlierSecrets = allVisible
            .dropLast(visible.size)
            .filter { it.kind == ClocktowerMsgKind.NIGHT_SECRET }
            .takeLast(12)
        val me = table.game.player(seat)
        val historyText = if (visible.isEmpty()) {
            "（暂无前序公开或私密对话记录）"
        } else {
            visible.joinToString("\n") { msg -> formatMsgForContext(table, msg) }
        }
        val secretPinBlock = if (earlierSecrets.isNotEmpty()) {
            buildString {
                appendLine("【你早期的个人夜间密信与行动备忘（永久保留，切勿遗忘）】")
                earlierSecrets.forEach { appendLine(formatMsgForContext(table, it)) }
                appendLine()
            }
        } else {
            ""
        }
        return listOf(
            ChatMessage.user(
                """
                $secretPinBlock【你截至目前亲眼看到与听到的牌桌记录（已严格过滤他人私聊）】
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
