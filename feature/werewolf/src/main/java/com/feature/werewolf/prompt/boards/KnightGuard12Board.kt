package com.feature.werewolf.prompt.boards

import com.feature.werewolf.game.WerewolfBoards
import com.feature.werewolf.game.WerewolfConfig

/** 12 人守卫骑士局：4 狼 + 预女骑守 + 4 民，开警长。 */
internal object KnightGuard12Board : BoardProfile {

    override val key = WerewolfBoards.KNIGHT_GUARD_12

    override fun text(config: WerewolfConfig) = BoardText(
        common = listOf(
            "12 人守卫骑士局（4 狼 + 预女骑守 + 4 民，开警长）：" +
                "无猎人枪但既有守卫盲守防刀、又有骑士白天随时翻牌决斗验证；" +
                "由于狼队夜间仍有 4 刀压力且缺猎人补刀，好人需要靠骑士精确戳狼或守卫保住真预言家拉开信息差。"
        ),
        wolves = listOf(
            "好人有骑士也有守卫：谨防悍跳发言破绽过大遭骑士当场决斗验穿，也注意躲开守卫对核心神职的守护。"
        ),
    )
}
