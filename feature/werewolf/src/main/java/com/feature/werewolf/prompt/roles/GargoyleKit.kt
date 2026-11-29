package com.feature.werewolf.prompt.roles

import com.feature.werewolf.game.Phase
import com.feature.werewolf.game.WerewolfConfig
import com.feature.werewolf.game.WerewolfGame
import com.feature.werewolf.game.WerewolfPromptStyle
import com.feature.werewolf.game.WerewolfRole

/**
 * 石像鬼：独狼探身份，其余狼全灭前互不相认也不进狼刀，之后接管夜刀。
 */
internal object GargoyleKit : RoleKit {

    override val roles = setOf(WerewolfRole.GARGOYLE)

    override fun rules(role: WerewolfRole): List<String> = listOf(
        "石像鬼属于狼人阵营，在场上还有其他狼队友存活期间处于**独狼**状态：" +
            "不参与夜间狼队商议与定刀，也不知道队友是谁（狼队也不知道谁是石像鬼）；" +
            "石像鬼每夜单独睁眼查验一名其他存活玩家的**真实具体底牌**（能分出具体神职、平民或狼牌）。" +
            "当场上其余狼队友全部出局后，石像鬼停止查验并接管狼人夜刀。"
    )

    override fun playbook(role: WerewolfRole, config: WerewolfConfig): List<String> = buildList {
        add("未与其他狼队友汇合前，你没有队友名单：切记先把每晚查出来的真实底牌悄悄记在心里——如果验出了狼队友，白天暗中配合、绝不把票投给他，但也绝不能暴露自己提前知道他底牌的狼视角。")
        add("查出真神（尤其预言家、守卫或女巫）后，可在发言里引导舆论去怀疑真神或找借口替被压制的真狼打掩护，切忌自己盲目冲在最前面吃刀/吃验。")
        add("一旦其余狼队友全都出局，你将成为场上唯一狼刀并知道全部过往情况，此时夜刀直接锁定剩余真神推进屠边。")
    }

    override fun notes(game: WerewolfGame, seat: Int): List<String> =
        notes(game, seat, WerewolfPromptStyle.GUIDED)

    override fun notes(game: WerewolfGame, seat: Int, style: WerewolfPromptStyle): List<String> {
        val joined = game.gargoyleJoinedPack()
        if (joined) {
            return WolfKit.notes(game, seat, style) + listOf(
                "其余狼队友均已出局，你已作为石像鬼接管狼刀！你的过往查验记录：" +
                    if (game.gargoyleChecks.isEmpty()) "暂无。"
                    else game.gargoyleChecks.joinToString("、") { "第 ${it.day} 夜 ${it.targetSeat} 号＝${it.role.displayName}" }
            )
        }
        val lines = mutableListOf<String>()
        lines += "你是石像鬼（独狼狼牌）：其余狼队友全部出局前，你不进入狼队夜聊与定刀，也不知道队友坐在哪几号。"
        lines += "你拥有每夜探查一人具体真实底牌的能力。"
        if (game.gargoyleChecks.isEmpty()) {
            lines += "目前还没有查验记录。"
        } else {
            game.gargoyleChecks.forEach { c ->
                val side = if (c.role.isWerewolf) "（你查出的狼人同伙！）" else ""
                lines += "第 ${c.day} 夜查验：${c.targetSeat} 号是 **${c.role.displayName}**$side。"
            }
        }
        lines += "【保密红线】你的身份和具体查验底牌只能在心里用，白天绝不可直接说出「我验出 X 号是女巫/狼人」。"
        if (game.phase == Phase.NIGHT_GARGOYLE && game.gargoyleChecks.isNotEmpty()) {
            lines += "今晚挑还没查过的活跃或焦点座位，尽快找齐队友或神牌。"
        }
        return lines
    }

    override fun conceal(role: WerewolfRole): String =
        "绝对不要在白天暴露石像鬼身份或直接复述精准底牌。"
}
