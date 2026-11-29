package com.feature.werewolf.prompt.roles

import com.feature.werewolf.engine.isNight
import com.feature.werewolf.game.Phase
import com.feature.werewolf.game.WerewolfConfig
import com.feature.werewolf.game.WerewolfGame
import com.feature.werewolf.game.WerewolfPromptStyle
import com.feature.werewolf.game.WerewolfRole

/**
 * 狼美人：夜间参与狼队商议定刀，定刀后单独魅惑一名好人绑定出局连带（毒死或自爆不触发）。
 */
internal object BeautyWolfKit : RoleKit {

    override val roles = setOf(WerewolfRole.BEAUTY_WOLF)

    override fun rules(role: WerewolfRole): List<String> = listOf(
        "狼美人属于狼人阵营：夜间先随狼队共同商议定刀，随后单独魅惑一名存活玩家（不能自魅，不能连续两夜魅惑同一人）。" +
            "狼美人出局时（被投票放逐、被刀、被猎人开枪、或被骑士决斗出局），被魅惑者将当场一同出局且不能开枪；" +
            "**但狼美人被女巫毒死或主动自爆时，不会触发魅惑连带**。"
    )

    override fun playbook(role: WerewolfRole, config: WerewolfConfig): List<String> =
        WolfKit.playbook(WerewolfRole.WEREWOLF, config) + listOf(
            "你是狼美人：尽量魅惑已经起跳拍明身份、且短期不会被女巫毒掉的关键神职（如预言家、守卫、猎人或有威胁的好人核心），不要魅惑狼队友或当晚大概率倒牌的狼刀目标。",
            "白天的生存定位：不要无意义自爆（自爆会浪费魅惑连带），可适当打得偏硬或抢穿稳神位置让好人用投票来出掉你，一旦被票出就能一换一直接带走关键神职。"
        )

    override fun notes(game: WerewolfGame, seat: Int): List<String> =
        notes(game, seat, WerewolfPromptStyle.GUIDED)

    override fun notes(game: WerewolfGame, seat: Int, style: WerewolfPromptStyle): List<String> {
        val base = WolfKit.notes(game, seat, style).toMutableList()
        base += "你是狼美人：除被女巫毒死或自爆外，你出局时会连带昨晚魅惑的人一起出局（所以非极端危局不主动自爆）。"
        if (!game.phase.isNight && game.tonightCharmedSeat != null) {
            base += "昨夜你魅惑的是 ${game.tonightCharmedSeat} 号（若你今天被票出、被决斗出局或被枪带走，他会随你一同出局）。"
        } else if (game.lastCharmedSeat != null) {
            base += "上一夜你魅惑的是 ${game.lastCharmedSeat} 号，今晚不能连续魅惑他。"
        }
        return base
    }

    override fun conceal(role: WerewolfRole): String =
        "以上狼队真事绝不能在白天泄露；妥善利用魅惑绑定高价值神职。"
}
