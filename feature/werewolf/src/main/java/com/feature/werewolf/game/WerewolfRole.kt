package com.feature.werewolf.game

/**
 * 阵营。
 *
 * 只用两分法：[Faction.WEREWOLF] 与 [Faction.GOOD]。狼人杀的所有胜负判定都能归到这两个集合上，
 * 不需要为「神职」再建一个阵营——神职只是好人里的一个子集（见 [WerewolfRole.isGod]）。
 */
enum class Faction {
    WEREWOLF,
    GOOD,
    ;

    /** 中文名。上帝播报和提示词都要用，写在一处避免各写一份。 */
    val displayName: String
        get() = when (this) {
            WEREWOLF -> "狼人"
            GOOD -> "好人"
        }
}

/**
 * 身份。
 *
 * 身份的**归属**（谁是什么身份）由 [WerewolfGame.players] 决定，这里只描述身份的静态属性：
 * 属于哪个阵营、是否神职、应该在第几个夜晚行动。规则判定不要散在 UI 或编排层。
 *
 * 加一个新身份要动的地方只有四处：这里、它自己的阶段（如果夜里行动）、
 * 提示词里的私有信息、以及复盘和牌桌上怎么称呼它。规则本身写在 [WerewolfGame] 里。
 */
enum class WerewolfRole(val faction: Faction) {
    WEREWOLF(Faction.WEREWOLF),

    /**
     * 狼王。夜里和普通狼人一样商议、下刀，白天被投票放逐时可以开枪带走一个人。
     *
     * 和猎人同样只能被刀 / 被票触发，被女巫毒死不能开枪；被猎人带走也不引发连锁开枪。
     * 他那一枪是在狼队已经全灭之后打的，所以判胜负必须等枪响完——
     * 最后一神如果被打掉，胜负会当场翻盘。
     */
    WEREWOLF_KING(Faction.WEREWOLF),

    /**
     * 白狼王。夜间与狼队友共同商议、下刀，但**被投票放逐时不能开枪**；
     * 白天发言或警长竞选期间可随时**主动自爆并指定带走一名存活玩家**
     * （竞选期间自爆带人直接吞掉警徽、当天入夜；被带走者无遗言且不能开枪）。
     */
    WHITE_WOLF_KING(Faction.WEREWOLF),

    /**
     * 狼美人。夜间参与狼队商议与定刀，定刀后单独魅惑一名玩家（不能自魅、不能连续两夜魅惑同一人）。
     * 狼美人被放逐或被击杀出局时，被魅惑者一同出局；**被女巫毒死或主动自爆时不触发连带**。
     */
    BEAUTY_WOLF(Faction.WEREWOLF),

    /**
     * 石像鬼。狼人阵营的独狼侦察位：场上尚有其他非石像鬼狼队友存活时，
     * 不进入狼队夜聊与定刀（彼此不知道对方身份），每晚单独查验一名玩家的**真实具体底牌**；
     * 当所有其他狼队友均出局后，石像鬼接管夜刀，独自商议并定刀。
     */
    GARGOYLE(Faction.WEREWOLF),

    SEER(Faction.GOOD),
    WITCH(Faction.GOOD),
    HUNTER(Faction.GOOD),

    /**
     * 守卫。每夜先于狼人行动，守一个人，那个人当夜不会被狼刀死。
     *
     * 「先于狼人」是规则的一部分：守卫看不见刀口，只能盲守。让他后行动，
     * 守护就变成了「指定一个人免死」，强度完全不同。
     */
    GUARD(Faction.GOOD),

    /**
     * 白痴。被投票放逐时翻牌，不死，但从此失去投票权（也不能再被投）。
     *
     * 夜里被刀、被毒照常会死——白痴只是「票不死」，不是无敌。
     */
    IDIOT(Faction.GOOD),

    /**
     * 熊。夜里不行动，天亮时如果左右相邻座位里有存活狼人，上帝会公开宣布「熊在咆哮」。
     *
     * 规则上只看**活着的邻居**：夜里有人出局后，咆哮可能因为邻居死掉而停止，
     * 这本身就是一条能用的信息。熊死了就不再咆哮——沉默不等于「两边都是好人」。
     */
    BEAR(Faction.GOOD),

    /**
     * 骑士。每局一次，在白天讨论放逐前可亮明身份并决斗一名存活玩家：
     * 若对方是狼人阵营，狼人立即出局（不能开枪）并直接跳过放逐入夜；
     * 若对方是好人，骑士立即以死谢罪，白天讨论与放逐继续。
     */
    KNIGHT(Faction.GOOD),

    /**
     * 守墓人。第 2 夜起自动获知前一天白天被投票放逐者的阵营（好人 / 狼人），夜间无需选目标。
     */
    GRAVEKEEPER(Faction.GOOD),

    /**
     * 摄梦人。每夜盲梦一名其他存活玩家：当晚被梦游者免疫狼刀与女巫毒药；
     * 若连续两夜梦游同一名玩家，则该玩家梦死；摄梦人无论昼夜出局，当夜被梦游者亦随同出局。
     */
    DREAM_WEAVER(Faction.GOOD),

    VILLAGER(Faction.GOOD),
    ;

    /** 狼人阵营。所有特殊狼牌均算狼人阵营。 */
    val isWerewolf: Boolean get() = faction == Faction.WEREWOLF

    /** 死亡时能否开枪。猎人和狼王共用同一套开枪阶段（白狼王只在自爆时带人）。 */
    val canShootOnDeath: Boolean get() = this == HUNTER || this == WEREWOLF_KING

    /** 神职：预、女、猎、守、白、熊、骑、墓、梦。屠边规则里「神全灭」指的就是这一组。 */
    val isGod: Boolean
        get() = this == SEER || this == WITCH || this == HUNTER || this == GUARD ||
            this == IDIOT || this == BEAR || this == KNIGHT || this == GRAVEKEEPER ||
            this == DREAM_WEAVER

    /** 中文名，直接用于上帝播报和提示词，避免多处各写一份。 */
    val displayName: String
        get() = when (this) {
            WEREWOLF -> "狼人"
            WEREWOLF_KING -> "狼王"
            WHITE_WOLF_KING -> "白狼王"
            BEAUTY_WOLF -> "狼美人"
            GARGOYLE -> "石像鬼"
            SEER -> "预言家"
            WITCH -> "女巫"
            HUNTER -> "猎人"
            GUARD -> "守卫"
            IDIOT -> "白痴"
            BEAR -> "熊"
            KNIGHT -> "骑士"
            GRAVEKEEPER -> "守墓人"
            DREAM_WEAVER -> "摄梦人"
            VILLAGER -> "平民"
        }

    /** 板子列表里的单字简称。12 人板的身份构成用全名一行排不下。 */
    val shortName: String
        get() = when (this) {
            WEREWOLF -> "狼"
            WEREWOLF_KING -> "王"
            WHITE_WOLF_KING -> "白"
            BEAUTY_WOLF -> "美"
            GARGOYLE -> "石"
            SEER -> "预"
            WITCH -> "女"
            HUNTER -> "猎"
            GUARD -> "守"
            IDIOT -> "白"
            BEAR -> "熊"
            KNIGHT -> "骑"
            GRAVEKEEPER -> "墓"
            DREAM_WEAVER -> "梦"
            VILLAGER -> "民"
        }

    /** 角色技能说明，复盘底牌与玩家档案统一引用，保证唯一出处。 */
    val abilitySummary: String
        get() = when (this) {
            WEREWOLF -> "夜间与狼队友共同商议并选择击杀一名玩家，白天伪装身份发言扰乱好人视野。"
            WEREWOLF_KING -> "夜间随狼队共同刀人；被狼刀或白天被放逐出局时可开枪带走一名玩家（被女巫毒死不能开枪）。"
            WHITE_WOLF_KING -> "夜间随狼队共同刀人；白天发言或警长竞选期间可随时自爆并带走一名存活玩家（被放逐时不能开枪）。"
            BEAUTY_WOLF -> "夜间参与狼队定刀后单独魅惑一名玩家；被放逐或被刀出局时被魅惑者一同殉情（被毒或自爆不触发）。"
            GARGOYLE -> "场上仍有其他狼队友时独行每晚查验一人真实身份；其余狼队友全灭后接管狼刀。"
            SEER -> "每晚查验一名存活玩家，立即获知其属于好人阵营还是狼人阵营。"
            WITCH -> "拥有一瓶解药与一瓶毒药：夜间可得知刀口并决定是否救人或用毒，两瓶药不能同一夜使用。"
            HUNTER -> "当被狼刀或被投票放逐出局时，可发动技能开枪带走场上另一名存活玩家（被毒死不可开枪）。"
            GUARD -> "每晚先于狼人守护一名玩家使其当夜免遭狼刀（不能连续两晚守同一人；守中且女巫用解药会同归于尽）。"
            IDIOT -> "白天被投票放逐时翻牌亮明身份免于出局，但从此失去投票权（夜间被刀或被毒仍会死亡）。"
            BEAR -> "每晚不行动；天亮时若存活的左右邻座中至少有一只狼人，上帝会公开宣布「熊在咆哮」。"
            KNIGHT -> "每局限一次，白天放逐前可亮牌决斗一名玩家：对方是狼则狼直接出局并入夜，对方是好人则骑士以死谢罪。"
            GRAVEKEEPER -> "第 2 夜起自动获知前一天白天被投票放逐玩家的阵营（好人 / 狼人），夜间无需选择目标。"
            DREAM_WEAVER -> "每晚盲梦一名其他存活玩家使其当夜免疫狼刀与毒药；连续两夜梦游同一人致其梦死，自身出局时目标也殉情。"
            VILLAGER -> "无夜间特殊技能，依靠白天的倾听、推理与投票找出狼人。"
        }
}
