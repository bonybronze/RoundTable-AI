package com.feature.werewolf.prompt.roles

import com.feature.werewolf.game.WerewolfConfig
import com.feature.werewolf.game.WerewolfGame
import com.feature.werewolf.game.WerewolfRole

/**
 * 守墓人：第 2 夜起自动获知前一天白天被投票放逐者的好/狼阵营。
 */
internal object GravekeeperKit : RoleKit {

    override val roles = setOf(WerewolfRole.GRAVEKEEPER)

    override fun rules(role: WerewolfRole): List<String> = listOf(
        "守墓人是信息神职：第 1 夜无行动；从第 2 夜起，若前一天白天有人被投票放逐出局，" +
            "守墓人自动获知被放逐者属于**好人**还是**狼人**（不知道具体角色，只知阵营；平票无人出局或被自爆中断则无记录）。"
    )

    override fun playbook(role: WerewolfRole, config: WerewolfConfig): List<String> = listOf(
        "第 1 天你没有任何信息，像闭眼好人一样盘逻辑并隐藏守墓人身份，不要急着起跳。",
        "从第 2 天起你手握前一天被票出局者的铁事实（好人或狼人）：如果放逐出了一只狼，果断带队巩固真预阵营、顺着昨天站边他的人继续摸狼坑；" +
            "如果投错了好人（或放逐的恰恰是你怀疑的假预言家竟是好人），及时跳明身份把底牌定性拍实，扭转全场站边。"
    )

    override fun notes(game: WerewolfGame, seat: Int): List<String> = buildList {
        if (game.gravekeeperChecks.isEmpty()) {
            add("暂无守墓验尸记录（只有在第 2 夜起、且前一天有人被投票放逐时才会获得记录）。")
        } else {
            add("你的守墓验尸记录（私有事实，绝对准确）：")
            game.gravekeeperChecks.forEach { c ->
                val camp = if (c.isWerewolf) "狼人阵营" else "好人阵营"
                add("第 ${c.day - 1} 天被投票放逐的 ${c.exiledSeat} 号是：$camp。")
            }
        }
    }
}
