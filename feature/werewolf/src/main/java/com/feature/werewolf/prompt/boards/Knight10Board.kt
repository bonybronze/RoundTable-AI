package com.feature.werewolf.prompt.boards

import com.feature.werewolf.game.WerewolfBoards
import com.feature.werewolf.game.WerewolfConfig

/** 10 人骑士局：3 狼 + 预女猎骑 + 3 民，无警长。 */
internal object Knight10Board : BoardProfile {

    override val key = WerewolfBoards.KNIGHT_10

    override fun text(config: WerewolfConfig) = BoardText(
        common = listOf(
            "10 人骑士局（3 狼 + 预女猎骑 + 3 民）：好人手里有强力白天决斗验证牌（骑士），" +
                "一旦看准悍跳狼直接决斗命中即可跳过投票直接入夜并坐实真预；" +
                "决斗好人虽会白损一名神职但也能排除一坑，务必结合发言与票型稳准出剑。"
        ),
        wolves = listOf(
            "场上有骑士盯着：悍跳尽量别把伪装破绽留在台面上，必要时通过强逼好人站边或果断自爆打断骑士决斗节奏。"
        ),
    )
}
