package com.feature.werewolf.prompt.boards

import com.feature.werewolf.game.WerewolfBoards
import com.feature.werewolf.game.WerewolfConfig

/** 12 人石像鬼守墓局：石像鬼 + 3 狼 + 预女猎墓 + 4 民，开警长。 */
internal object GargoyleGrave12Board : BoardProfile {

    override val key = WerewolfBoards.GARGOYLE_GRAVE_12

    override fun text(config: WerewolfConfig) = BoardText(
        common = listOf(
            "12 人石像鬼守墓局（石像鬼 + 3 狼 + 预女猎墓 + 4 民，开警长）：" +
                "狼队前期少一名可见刀狼（石像鬼独狼夜间只验人不知队友，直到三名小狼全灭才接管夜刀）；" +
                "好人拥有守墓人能明确复核前一天被放逐者的好狼属性，放逐容错极高，必须认真盘清每次放逐后的阵营变化。"
        ),
        wolves = listOf(
            "前几夜石像鬼与三小狼彼此互不认识：三小狼警惕别错刀隐匿的外置位独狼，一旦场上神民身份暴露较多则果断推进屠边；石像鬼验到队友或真神后暗中配合团队。"
        ),
    )
}
