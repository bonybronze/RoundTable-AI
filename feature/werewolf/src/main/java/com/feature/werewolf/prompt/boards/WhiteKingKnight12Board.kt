package com.feature.werewolf.prompt.boards

import com.feature.werewolf.game.WerewolfBoards
import com.feature.werewolf.game.WerewolfConfig

/** 12 人白狼王骑士局：白狼王 + 3 狼 + 预女守骑 + 4 民，开警长。 */
internal object WhiteKingKnight12Board : BoardProfile {

    override val key = WerewolfBoards.WHITE_KING_KNIGHT_12

    override fun text(config: WerewolfConfig) = BoardText(
        common = listOf(
            "12 人白狼王骑士局（白狼王 + 3 狼 + 预女守骑 + 4 民，开警长）：" +
                "警长竞选阶段就要高度提防白狼王随时自爆带走明跳真预或双药神职并当场吞警徽；" +
                "正因如此，预女守骑前几日需要合理隐藏与借骑士决斗抢先打穿假预。"
        ),
        wolves = listOf(
            "白狼王抓准警上或白天已明跳的关键真神直接自爆带走，是打乱好人全部轮次与吞掉警徽的核心爆发点。"
        ),
    )
}
