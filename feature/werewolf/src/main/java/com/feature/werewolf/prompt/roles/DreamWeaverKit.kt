package com.feature.werewolf.prompt.roles

import com.feature.werewolf.game.Phase
import com.feature.werewolf.game.WerewolfConfig
import com.feature.werewolf.game.WerewolfGame
import com.feature.werewolf.game.WerewolfRole

/**
 * 摄梦人：每夜盲梦一名其他玩家，护刀防毒，连梦两夜同人致死，出局时梦游者随同出局。
 */
internal object DreamWeaverKit : RoleKit {

    override val roles = setOf(WerewolfRole.DREAM_WEAVER)

    override fun rules(role: WerewolfRole): List<String> = listOf(
        "摄梦人每夜先于天亮独立行动，选择一名其他存活玩家入梦（不能梦自己，也可今夜不梦）：" +
            "当晚被梦游者**免疫狼刀与女巫毒药**；但若连续两夜梦游同一名玩家，该玩家会在天亮直接梦死（防不住）；" +
            "无论昼夜，一旦摄梦人自身出局，当夜被梦游者也会**连带随同出局**且不能开枪。"
    )

    override fun playbook(role: WerewolfRole, config: WerewolfConfig): List<String> = buildList {
        add("你的能力同时兼具「守护」与「毒枪」双重威力——**第 1 夜不要梦可疑位**，尽量梦游像好人又可能吃刀的位置；如果连续两夜梦同一个高度坐实的狼人，可直接将他梦死且不吃守护。")
        add("务必谨防被误推或夜里暴露被刀时把昨晚梦游的真神（如真预言家）一起拖走：白天藏好神职身份，只有必须抢拍自证、或已锁定连梦对象准备带狼走时才亮身份。")
    }

    override fun notes(game: WerewolfGame, seat: Int): List<String> = buildList {
        val pastDreams = game.nights.mapNotNull { night ->
            night.dreamed?.let { "第 ${night.day} 夜梦 $it 号" }
        }
        if (pastDreams.isEmpty()) {
            add("你还没有梦游记录。")
        } else {
            add("你的历夜梦游记录：${pastDreams.joinToString("、")}。")
        }
        game.lastDreamedSeat?.let { last ->
            add("⚠️ 昨夜你梦了 $last 号：今晚若再次选择 $last 号，他将在天亮直接梦死。")
        }
        if (!game.phase.name.startsWith("NIGHT_") && game.tonightDreamedSeat != null) {
            add("昨晚（第 ${game.day} 夜）你梦游的是 ${game.tonightDreamedSeat} 号：今天你一旦出局，${game.tonightDreamedSeat} 号也会随同出局。")
        }
        if (game.phase == Phase.NIGHT_DREAM) {
            add("注：夜间梦游保护与女巫/守卫彼此独立，梦游者当晚免疫狼刀与毒药。")
        }
    }
}
