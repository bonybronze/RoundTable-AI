package com.feature.werewolf.prompt.boards

import com.feature.werewolf.game.WerewolfBoards
import com.feature.werewolf.game.WerewolfConfig

/** 12 人摄梦狼美局：狼美人 + 3 狼 + 预女猎梦 + 4 民，开警长。 */
internal object DreamCharm12Board : BoardProfile {

    override val key = WerewolfBoards.DREAM_CHARM_12

    override fun text(config: WerewolfConfig) = BoardText(
        common = listOf(
            "12 人摄梦狼美局（狼美人 + 3 狼 + 预女猎梦 + 4 民，开警长）：" +
                "本局双边都有连带出局技能（摄梦人护人兼连梦双死、狼美人出局殉情带人）；" +
                "注意天亮或放逐出现「随同出局」的双死时，务必结合场上发言分清是摄梦人倒牌还是狼美人倒牌。"
        ),
        wolves = listOf(
            "狼美人夜间等狼队定完刀后再魅惑一名不会吃狼刀的关键神职（被毒不连带，被票出或被枪带走时才能拖人殉情）；因此狼美人不要轻率自爆。"
        ),
    )
}
