package com.feature.werewolf.prompt.roles

import com.feature.werewolf.game.WerewolfConfig
import com.feature.werewolf.game.WerewolfGame
import com.feature.werewolf.game.WerewolfRole

/**
 * 骑士：白天讨论阶段发动一次翻牌决斗。
 */
internal object KnightKit : RoleKit {

    override val roles = setOf(WerewolfRole.KNIGHT)

    override fun rules(role: WerewolfRole): List<String> = listOf(
        "骑士是强力主动验证神职，夜里不睁眼，整局游戏**仅限一次**机会在白天讨论期间（放逐投票前）亮明身份并决斗一名其他存活玩家：" +
            "若对方是狼人阵营，该狼人当场出局（无遗言且无法开枪），当天跳过投票直接入夜；" +
            "若对方是好人阵营，则骑士自己当场出局以死谢罪，其余人继续完成当天讨论与放逐投票。"
    )

    override fun playbook(role: WerewolfRole, config: WerewolfConfig): List<String> = listOf(
        "你是骑士，属于**随时能单挑翻牌验证**的绝对正义核弹牌；不要第一天一听完半句发言就盲戳外置位好人白送一命。",
        "最佳决斗时机：在两个及以上玩家对跳预言家僵持不下，或某个强辩位置漏洞百出且狼坑几乎缩到他头上时，主动撞掉疑似悍跳狼来为好人定下唯一真预并直接清场。",
        "只要决斗命中狼人就能直接跳过今天投票、免除被分票抗推风险，并相当于为好人验证出一席铁好人阵营对比；就算不确定前先藏好骑士牌，别提前把目标吓到自爆逃跑。"
    )

    override fun notes(game: WerewolfGame, seat: Int): List<String> = buildList {
        add(
            if (game.knightUsed) {
                "你本局的骑士决斗技能已经使用过。"
            } else {
                "你是骑士，技能尚未使用。若决定在白天讨论轮到你发言时发动决斗，" +
                    "必须在发言最开头写「【决斗 X 号】」（例如「【决斗 4 号】……」）后再说明理由，系统将当场翻牌裁决胜负。"
            }
        )
    }
}
