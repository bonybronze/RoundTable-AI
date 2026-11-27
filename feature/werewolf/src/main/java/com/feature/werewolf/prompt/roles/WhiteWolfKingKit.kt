package com.feature.werewolf.prompt.roles

import com.feature.werewolf.game.Phase
import com.feature.werewolf.game.WerewolfConfig
import com.feature.werewolf.game.WerewolfGame
import com.feature.werewolf.game.WerewolfPromptStyle
import com.feature.werewolf.game.WerewolfRole

/**
 * 白狼王：白天发言或竞选期主动自爆时可指定带走一人（被放逐不能开枪）。
 */
internal object WhiteWolfKingKit : RoleKit {

    override val roles = setOf(WerewolfRole.WHITE_WOLF_KING)

    override fun rules(role: WerewolfRole): List<String> = listOf(
        "白狼王属于狼人阵营：夜间与狼队友共同商议、下刀，**被投票放逐时不能开枪**；" +
            "仅在白天发言或警长竞选发言期间**主动自爆**时可指定带走一名在场玩家。" +
            "在警长竞选期间自爆带人会直接令警徽流失并立即入夜；被带走者无遗言且不能开枪。"
    )

    override fun playbook(role: WerewolfRole, config: WerewolfConfig): List<String> =
        WolfKit.playbook(WerewolfRole.WEREWOLF, config) + listOf(
            "你手里握着白狼王的自爆带人牌：不要首轮就随便换掉一个无关平民；" +
                "最赚的用法是在警上或白天确认到真预言家、真女巫（或已起跳的关键单边神职）时果断自爆将其一起带走，直接打断神边轮次与警徽。"
        )

    override fun notes(game: WerewolfGame, seat: Int): List<String> =
        notes(game, seat, WerewolfPromptStyle.GUIDED)

    override fun notes(game: WerewolfGame, seat: Int, style: WerewolfPromptStyle): List<String> {
        val base = WolfKit.notes(game, seat, style).toMutableList()
        base += "你是白狼王：**被投票放逐没有枪**；只有在白天讨论或竞选发言期间主动自爆时才能带走一人。" +
            "想自爆并直接带人，在发言最开头写「【自爆带 X 号】」；只自爆不带人写「【自爆】」。"
        if (game.phase == Phase.DAY_SHERIFF_SPEECH) {
            base += "若在警长竞选期间写「【自爆带 X 号】」，会当场直接吞掉警徽并带走 X 号直接入夜。"
        }
        return base
    }

    override fun conceal(role: WerewolfRole): String =
        "以上狼队真事绝不能在白天泄露；找准最关键的神职再动用你的自爆带人技能。"
}
