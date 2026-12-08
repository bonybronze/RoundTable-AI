package com.feature.clocktower.game

import kotlinx.serialization.Serializable
import kotlin.random.Random

const val SELF_PLAYER_ID = "__self__"

@Serializable
enum class ClocktowerTeam(val label: String, val isEvil: Boolean) {
    TOWNSFOLK("镇民", false),
    OUTSIDER("外来者", false),
    MINION("爪牙", true),
    DEMON("恶魔", true),
}

@Serializable
enum class ClocktowerScript(
    val zhName: String,
    val enName: String,
    val tagline: String,
    val badge: String,
) {
    TROUBLE_BREWING(
        zhName = "暗流涌动",
        enName = "Trouble Brewing",
        tagline = "经典入门 22 角色 · 醉酒中毒、私聊博弈与红唇继位",
        badge = "经典入门",
    ),
    BAD_MOON_RISING(
        zhName = "黯月初升",
        enName = "Bad Moon Rising",
        tagline = "进阶多杀 25 角色 · 护卫免死、赌命推理与四恶魔暗战",
        badge = "进阶博弈",
    ),
    SECTS_AND_VIOLETS(
        zhName = "梦陨春宵",
        enName = "Sects & Violets",
        tagline = "高阶烧脑 25 角色 · 换角转阵营、涡流假讯与镜像双子",
        badge = "高阶烧脑",
    ),
    ALL_STARS(
        zhName = "群星混典",
        enName = "All-Stars Mix",
        tagline = "三版精选 25 角色 · 信息与强权碰撞的经典混编板子",
        badge = "精选混编",
    ),
}

/**
 * 《血染钟楼》官方三大基础剧本（暗流涌动 / 黯月初升 / 梦陨春宵）全部机制角色。
 * 原 22 个暗流涌动角色枚举名完全保持不变，确保既有存档反序列化向后兼容。
 */
@Serializable
enum class ClocktowerRole(
    val zhName: String,
    val enName: String,
    val team: ClocktowerTeam,
    val abilitySummary: String,
    val firstNightOrder: Int? = null,
    val otherNightOrder: Int? = null,
    val script: ClocktowerScript = ClocktowerScript.TROUBLE_BREWING,
    val requiresStoryteller: Boolean = false,
    val storytellerRequirementReason: String? = null,
) {
    // =====================================================================
    // 一、《暗流涌动 / Trouble Brewing》(22)
    // =====================================================================

    // 镇民 Townsfolk (13)
    WASHERWOMAN("洗衣妇", "Washerwoman", ClocktowerTeam.TOWNSFOLK, "首夜得知两名玩家及其中一人的镇民角色。", firstNightOrder = 32),
    LIBRARIAN("图书管理员", "Librarian", ClocktowerTeam.TOWNSFOLK, "首夜得知两名玩家及其中一人的外来者角色（或场上无外来者）。", firstNightOrder = 33),
    INVESTIGATOR("调查员", "Investigator", ClocktowerTeam.TOWNSFOLK, "首夜得知两名玩家及其中一人的爪牙角色。", firstNightOrder = 34),
    CHEF("厨师", "Chef", ClocktowerTeam.TOWNSFOLK, "首夜得知相邻就座的邪恶玩家共有几对。", firstNightOrder = 35),
    EMPATH("共情者", "Empath", ClocktowerTeam.TOWNSFOLK, "每晚得知自己存活的两名邻居中有几人是邪恶阵营。", firstNightOrder = 36, otherNightOrder = 53),
    FORTUNE_TELLER("占卜师", "Fortune Teller", ClocktowerTeam.TOWNSFOLK, "每晚查验两名玩家是否含恶魔；场上存在一名会被你误判为恶魔的善良宿敌。", firstNightOrder = 37, otherNightOrder = 54),
    UNDERTAKER("送葬者", "Undertaker", ClocktowerTeam.TOWNSFOLK, "若白天有人被处决死亡，当晚得知被处决者的真实角色。", otherNightOrder = 56),
    MONK("僧侣", "Monk", ClocktowerTeam.TOWNSFOLK, "非首夜每晚保护除自己外的一名玩家，使其当晚免遭恶魔击杀。", otherNightOrder = 13),
    RAVENKEEPER("守鸦人", "Ravenkeeper", ClocktowerTeam.TOWNSFOLK, "若你在夜间死亡，立即选择一名玩家并得知他的真实角色。", otherNightOrder = 42),
    VIRGIN("贞洁者", "Virgin", ClocktowerTeam.TOWNSFOLK, "你首次被提名时，若提名者是镇民，提名者立刻被处决并结束今日投票。"),
    SLAYER("猎手", "Slayer", ClocktowerTeam.TOWNSFOLK, "每局限一次，白天公开指定一名玩家；若是恶魔则对方立刻死亡。"),
    SOLDIER("士兵", "Soldier", ClocktowerTeam.TOWNSFOLK, "你不会在夜间被恶魔的攻击杀死。"),
    MAYOR("市长", "Mayor", ClocktowerTeam.TOWNSFOLK, "仅剩 3 人存活且当天无人被处决时善良方获胜；夜间遇袭可能转移给他人。"),

    // 外来者 Outsiders (4)
    BUTLER("管家", "Butler", ClocktowerTeam.OUTSIDER, "每晚选择一名主人；次日白天只有在主人投赞成票时你才能投票。", firstNightOrder = 38, otherNightOrder = 55),
    DRUNK("酒鬼", "Drunk", ClocktowerTeam.OUTSIDER, "你以为自己是一名在场外的镇民，但实际全程处于醉酒状态，得到的技能信息不可靠。"),
    RECLUSE("陌客", "Recluse", ClocktowerTeam.OUTSIDER, "即使你属于善良阵营，部分查验或技能也可能将你视作邪恶、爪牙或恶魔。"),
    SAINT("圣徒", "Saint", ClocktowerTeam.OUTSIDER, "若你因处决而死，你的阵营（善良方）直接落败。"),

    // 爪牙 Minions (4)
    POISONER("投毒者", "Poisoner", ClocktowerTeam.MINION, "每晚选择一名玩家下毒，使其当晚至次日黄昏期间能力失效。", firstNightOrder = 17, otherNightOrder = 8),
    SPY("间谍", "Spy", ClocktowerTeam.MINION, "每晚可查看完整魔典；你也可能被善良玩家的技能误判为镇民或外来者。", firstNightOrder = 48, otherNightOrder = 68),
    SCARLET_WOMAN("红唇女郎", "Scarlet Woman", ClocktowerTeam.MINION, "当 5 名或以上玩家存活而恶魔死亡时，你立刻继承成为新的小恶魔。"),
    BARON("男爵", "Baron", ClocktowerTeam.MINION, "开局修改场上人数配比：增加 2 名外来者、减少 2 名镇民。"),

    // 恶魔 Demon (1)
    IMP("小恶魔", "Imp", ClocktowerTeam.DEMON, "非首夜每晚杀害一名玩家；若你自杀，一名存活爪牙将成为新的小恶魔。", otherNightOrder = 24),

    // =====================================================================
    // 二、《黯月初升 / Bad Moon Rising》(25)
    // =====================================================================

    // 镇民 Townsfolk (13)
    GRANDMOTHER("祖母", "Grandmother", ClocktowerTeam.TOWNSFOLK, "首夜得知一名善良玩家（你的孙子）及他的真实角色；若恶魔将他杀死，你也会一同死亡。", firstNightOrder = 39, otherNightOrder = 50, script = ClocktowerScript.BAD_MOON_RISING),
    SAILOR("水手", "Sailor", ClocktowerTeam.TOWNSFOLK, "每晚选择一名存活玩家，你与他之中有一人醉酒至下个黄昏；你不会死亡。", firstNightOrder = 10, otherNightOrder = 4, script = ClocktowerScript.BAD_MOON_RISING),
    CHAMBERMAID("侍女", "Chambermaid", ClocktowerTeam.TOWNSFOLK, "每晚选择除自己外的两名存活玩家，得知他们今晚有几人因自身能力而醒来。", firstNightOrder = 50, otherNightOrder = 70, script = ClocktowerScript.BAD_MOON_RISING),
    EXORCIST("驱魔人", "Exorcist", ClocktowerTeam.TOWNSFOLK, "非首夜每晚选择一名玩家（不能与昨晚相同）；若是恶魔，他今晚无法行动且得知你是驱魔人。", otherNightOrder = 22, script = ClocktowerScript.BAD_MOON_RISING),
    INNKEEPER("旅店老板", "Innkeeper", ClocktowerTeam.TOWNSFOLK, "非首夜每晚选择两名玩家，他们今晚不会死亡，但其中一人会醉酒至下个黄昏。", otherNightOrder = 9, script = ClocktowerScript.BAD_MOON_RISING),
    GAMBLER("赌徒", "Gambler", ClocktowerTeam.TOWNSFOLK, "非首夜每晚选择一名玩家并猜测其角色；若猜错，你今晚死亡。", otherNightOrder = 11, script = ClocktowerScript.BAD_MOON_RISING),
    GOSSIP("造谣者", "Gossip", ClocktowerTeam.TOWNSFOLK, "每个白天可公开造谣一句话；若所言属实，当晚有一名玩家会死亡。", otherNightOrder = 47, script = ClocktowerScript.BAD_MOON_RISING, requiresStoryteller = true, storytellerRequirementReason = "需说书人裁定白天造谣内容是否属实并决定夜间死亡目标"),
    COURTIER("侍臣", "Courtier", ClocktowerTeam.TOWNSFOLK, "每局限一次，夜晚可指定一个角色，使拥有该角色的玩家连续三天三夜醉酒。", firstNightOrder = 19, otherNightOrder = 10, script = ClocktowerScript.BAD_MOON_RISING),
    PROFESSOR("教授", "Professor", ClocktowerTeam.TOWNSFOLK, "每局限一次，非首夜可选择一名已死亡玩家；若他是镇民，将他复活。", otherNightOrder = 45, script = ClocktowerScript.BAD_MOON_RISING),
    MINSTREL("吟游诗人", "Minstrel", ClocktowerTeam.TOWNSFOLK, "若白天有爪牙因处决而死，所有其余玩家醉酒直到明天黄昏。", script = ClocktowerScript.BAD_MOON_RISING),
    TEA_LADY("茶艺师", "Tea Lady", ClocktowerTeam.TOWNSFOLK, "若与你相邻的两名存活玩家均属于善良阵营，他们不会死亡。", script = ClocktowerScript.BAD_MOON_RISING),
    PACIFIST("和平主义者", "Pacifist", ClocktowerTeam.TOWNSFOLK, "被处决的善良玩家有时不会因此死亡。", script = ClocktowerScript.BAD_MOON_RISING),
    FOOL("弄臣", "Fool", ClocktowerTeam.TOWNSFOLK, "你第一次将要死亡时，免于该次死亡。", script = ClocktowerScript.BAD_MOON_RISING),

    // 外来者 Outsiders (4)
    GOON("莽夫", "Goon", ClocktowerTeam.OUTSIDER, "每晚第一个使用能力选择你的玩家会醉酒至下个黄昏，且你的阵营随他转变。", script = ClocktowerScript.BAD_MOON_RISING),
    LUNATIC("疯子", "Lunatic", ClocktowerTeam.OUTSIDER, "你自以为是恶魔，实际不是；真恶魔会得知你是疯子及你每晚选择的击杀目标。", firstNightOrder = 7, otherNightOrder = 21, script = ClocktowerScript.BAD_MOON_RISING),
    TINKER("修补匠", "Tinker", ClocktowerTeam.OUTSIDER, "你在任意时刻都有可能因意外而突然死亡。", otherNightOrder = 48, script = ClocktowerScript.BAD_MOON_RISING),
    MOONCHILD("月之子", "Moonchild", ClocktowerTeam.OUTSIDER, "当你得知自己死亡时，公开指定一名存活玩家；若他是善良阵营，当晚他也会死亡。", otherNightOrder = 49, script = ClocktowerScript.BAD_MOON_RISING),

    // 爪牙 Minions (4)
    GODFATHER("教父", "Godfather", ClocktowerTeam.MINION, "开局调整外来者数量（+1 或 -1），首夜得知在场外来者；若白天有外来者死亡，当晚可额外杀一人。", firstNightOrder = 21, otherNightOrder = 38, script = ClocktowerScript.BAD_MOON_RISING),
    DEVILS_ADVOCATE("魔鬼代言人", "Devils Advocate", ClocktowerTeam.MINION, "每晚选择一名存活玩家（不能与昨晚相同），若他明天被处决也不会死亡。", firstNightOrder = 22, otherNightOrder = 14, script = ClocktowerScript.BAD_MOON_RISING),
    ASSASSIN("刺客", "Assassin", ClocktowerTeam.MINION, "每局限一次，非首夜可选择击杀一名玩家，且无视任何免死或保护效果。", otherNightOrder = 37, script = ClocktowerScript.BAD_MOON_RISING),
    MASTERMIND("主谋", "Mastermind", ClocktowerTeam.MINION, "若恶魔死于白天处决且游戏本应结束，多进行一天；翌日晚间被处决者所属阵营落败。", script = ClocktowerScript.BAD_MOON_RISING),

    // 恶魔 Demons (4)
    ZOMBUUL("僵怖", "Zombuul", ClocktowerTeam.DEMON, "若白天无人死亡，当晚你击杀一名玩家；你第一次死亡后看似已死，但仍在隐蔽存活。", otherNightOrder = 25, script = ClocktowerScript.BAD_MOON_RISING),
    PUKKA("普卡", "Pukka", ClocktowerTeam.DEMON, "含首夜每晚使一名玩家中毒；此前中毒的该名玩家将在下一夜死亡并解除中毒。", firstNightOrder = 28, otherNightOrder = 26, script = ClocktowerScript.BAD_MOON_RISING),
    SHABBALOTH("沙巴洛斯", "Shabaloth", ClocktowerTeam.DEMON, "非首夜每晚击杀两名玩家；昨晚被你杀死的玩家之一今晚有可能重返生还。", otherNightOrder = 27, script = ClocktowerScript.BAD_MOON_RISING),
    PO("珀", "Po", ClocktowerTeam.DEMON, "非首夜每晚可杀 1 人，或放弃杀人进行蓄力；若昨晚放弃杀人，今晚可连续击杀 3 名玩家。", otherNightOrder = 28, script = ClocktowerScript.BAD_MOON_RISING),

    // =====================================================================
    // 三、《梦陨春宵 / Sects & Violets》(25)
    // =====================================================================

    // 镇民 Townsfolk (13)
    CLOCKMAKER("钟表匠", "Clockmaker", ClocktowerTeam.TOWNSFOLK, "首夜得知恶魔与距他最近的爪牙之间相隔的座位距离。", firstNightOrder = 40, script = ClocktowerScript.SECTS_AND_VIOLETS),
    DREAMER("筑梦师", "Dreamer", ClocktowerTeam.TOWNSFOLK, "每晚选择一名其他玩家，得知一个善良角色与一个邪恶角色，其中之一是他的真实角色。", firstNightOrder = 41, otherNightOrder = 57, script = ClocktowerScript.SECTS_AND_VIOLETS),
    SNAKE_CHARMER("舞蛇人", "Snake Charmer", ClocktowerTeam.TOWNSFOLK, "每晚选择一名存活玩家；若他是恶魔，你们互换角色与阵营且原恶魔中毒。", firstNightOrder = 20, otherNightOrder = 12, script = ClocktowerScript.SECTS_AND_VIOLETS),
    MATHEMATICIAN("数学家", "Mathematician", ClocktowerTeam.TOWNSFOLK, "每晚得知自昨天黎明至今，共有多少名玩家的能力因他人能力干扰而未正常生效。", firstNightOrder = 51, otherNightOrder = 71, script = ClocktowerScript.SECTS_AND_VIOLETS),
    FLOWERGIRL("卖花女", "Flowergirl", ClocktowerTeam.TOWNSFOLK, "非首夜每晚得知今天白天提名投票中是否有恶魔投了赞成票。", otherNightOrder = 58, script = ClocktowerScript.SECTS_AND_VIOLETS),
    TOWN_CRIER("城镇公告员", "Town Crier", ClocktowerTeam.TOWNSFOLK, "非首夜每晚得知今天白天是否有爪牙发起过提名。", otherNightOrder = 59, script = ClocktowerScript.SECTS_AND_VIOLETS),
    ORACLE("神谕者", "Oracle", ClocktowerTeam.TOWNSFOLK, "非首夜每晚得知当前已死亡的玩家中有几人是邪恶阵营。", otherNightOrder = 60, script = ClocktowerScript.SECTS_AND_VIOLETS),
    SAVANT("博学者", "Savant", ClocktowerTeam.TOWNSFOLK, "每个白天说书人会给你两条信息——一条为真、一条为假，需由你自己甄别。", script = ClocktowerScript.SECTS_AND_VIOLETS, requiresStoryteller = true, storytellerRequirementReason = "每个白天需由说书人现编一真一假两条情报"),
    SEAMSTRESS("女裁缝", "Seamstress", ClocktowerTeam.TOWNSFOLK, "每局限一次，夜晚选择两名除自己外的玩家，得知他们是否属于同一阵营。", firstNightOrder = 42, otherNightOrder = 61, script = ClocktowerScript.SECTS_AND_VIOLETS),
    PHILOSOPHER("哲学家", "Philosopher", ClocktowerTeam.TOWNSFOLK, "每局限一次，夜晚声明一个善良角色并获得该能力；若该角色本就在场，则本主醉酒。", firstNightOrder = 2, otherNightOrder = 2, script = ClocktowerScript.SECTS_AND_VIOLETS),
    ARTIST("艺术家", "Artist", ClocktowerTeam.TOWNSFOLK, "每局限一次，白天可私下向说书人提一个是非问题，并得到「是」或「否」的回答。", script = ClocktowerScript.SECTS_AND_VIOLETS, requiresStoryteller = true, storytellerRequirementReason = "需说书人亲自解答玩家提出的自由是非问题"),
    JUGGLER("杂耍艺人", "Juggler", ClocktowerTeam.TOWNSFOLK, "首个白天可公开猜测最多 5 位玩家的身份；当晚得知自己猜中了几个。", otherNightOrder = 62, script = ClocktowerScript.SECTS_AND_VIOLETS),
    SAGE("贤者", "Sage", ClocktowerTeam.TOWNSFOLK, "若恶魔在夜间杀死了你，你立即得知两名玩家，其中有一人正是杀你的恶魔。", otherNightOrder = 43, script = ClocktowerScript.SECTS_AND_VIOLETS),

    // 外来者 Outsiders (4)
    MUTANT("畸形秀演员", "Mutant", ClocktowerTeam.OUTSIDER, "若你在白天公开「疯狂」声称自己是外来者，说书人随时可能将你当场处决。", script = ClocktowerScript.SECTS_AND_VIOLETS, requiresStoryteller = true, storytellerRequirementReason = "需说书人判定发言是否构成「疯狂」并裁定是否处决"),
    SWEETHEART("心上人", "Sweetheart", ClocktowerTeam.OUTSIDER, "当你死亡后，场上会有一名玩家从此处于醉酒状态。", otherNightOrder = 41, script = ClocktowerScript.SECTS_AND_VIOLETS),
    BARBER("理发师", "Barber", ClocktowerTeam.OUTSIDER, "当你死亡时，当晚恶魔可以选择两名玩家互换他们的角色。", otherNightOrder = 40, script = ClocktowerScript.SECTS_AND_VIOLETS),
    KLUTZ("呆瓜", "Klutz", ClocktowerTeam.OUTSIDER, "当你得知自己死亡时，必须公开指定一名存活玩家；若他是邪恶的，善良方直接落败。", script = ClocktowerScript.SECTS_AND_VIOLETS),

    // 爪牙 Minions (4)
    EVIL_TWIN("镜像双子", "Evil Twin", ClocktowerTeam.MINION, "你与一名善良玩家互知彼此身份；若该善良双子被处决则邪恶获胜，只要双子均活善良就无法取胜。", firstNightOrder = 23, script = ClocktowerScript.SECTS_AND_VIOLETS),
    WITCH("女巫", "Witch", ClocktowerTeam.MINION, "每晚选择一名玩家诅咒；若明天白天他主动发起提名，他会立刻死亡（仅剩 3 人时失效）。", firstNightOrder = 24, otherNightOrder = 15, script = ClocktowerScript.SECTS_AND_VIOLETS),
    CERENOVUS("洗脑师", "Cerenovus", ClocktowerTeam.MINION, "每晚选择一名玩家并指定一个善良角色，次日白天他必须假装自己是该角色，否则可能被处决。", firstNightOrder = 25, otherNightOrder = 16, script = ClocktowerScript.SECTS_AND_VIOLETS, requiresStoryteller = true, storytellerRequirementReason = "需说书人判定次日目标是否按要求假扮指定角色并裁定处决"),
    PIT_HAG("麻脸巫婆", "Pit-Hag", ClocktowerTeam.MINION, "非首夜每晚可使一名玩家变成指定的新角色；若因此产生了恶魔，当晚生死由说书人裁定。", otherNightOrder = 17, script = ClocktowerScript.SECTS_AND_VIOLETS, requiresStoryteller = true, storytellerRequirementReason = "若变出新恶魔，当晚生死需由说书人现场裁定"),

    // 恶魔 Demons (4)
    FANG_GU("方古", "Fang Gu", ClocktowerTeam.DEMON, "非首夜每晚杀一人；开局+1外来者；你首次杀死外来者时转为他变成邪恶方古并替代你死去。", otherNightOrder = 29, script = ClocktowerScript.SECTS_AND_VIOLETS),
    VIGORMORTIS("亡骨魔", "Vigormortis", ClocktowerTeam.DEMON, "非首夜每晚杀一人；开局-1外来者；被你杀死的爪牙死后仍保留能力，且使其一名镇民邻座中毒。", otherNightOrder = 32, script = ClocktowerScript.SECTS_AND_VIOLETS),
    NO_DASHII("诺-达鲺", "No Dashii", ClocktowerTeam.DEMON, "非首夜每晚杀一人；与你相邻的两名镇民玩家（跳过非镇民座位）全程处于中毒状态。", otherNightOrder = 30, script = ClocktowerScript.SECTS_AND_VIOLETS),
    VORTEX("涡流", "Vortox", ClocktowerTeam.DEMON, "非首夜每晚杀一人；在场镇民获得的所有能力信息全部为假；若白天无人被处决，邪恶直接获胜。", otherNightOrder = 31, script = ClocktowerScript.SECTS_AND_VIOLETS),
    ;

    val needsNightTarget: Boolean
        get() = this == POISONER || this == MONK || this == BUTLER || this == IMP ||
            this == SAILOR || this == EXORCIST || this == DEVILS_ADVOCATE || this == ASSASSIN ||
            this == PUKKA || this == ZOMBUUL || this == LUNATIC ||
            this == SNAKE_CHARMER || this == DREAMER || this == WITCH ||
            this == FANG_GU || this == VIGORMORTIS || this == NO_DASHII || this == VORTEX

    val needsPairTarget: Boolean
        get() = this == FORTUNE_TELLER || this == CHAMBERMAID || this == INNKEEPER ||
            this == SHABBALOTH || this == SEAMSTRESS
}

@Serializable
data class RoleDistribution(
    val townsfolk: Int,
    val outsiders: Int,
    val minions: Int,
    val demons: Int,
) {
    val total: Int get() = townsfolk + outsiders + minions + demons
}

@Serializable
data class ClocktowerSeatProfile(
    val friendId: String,
    val name: String,
    val avatarPath: String? = null,
    val isHuman: Boolean = false,
)

data class DealtGrimoire(
    val players: List<ClocktowerPlayer>,
    val demonBluffs: List<ClocktowerRole>,
    val redHerringSeat: Int?,
    val evilTwinSeat: Int? = null,
    val goodTwinSeat: Int? = null,
    val grandmotherChildSeat: Int? = null,
    val script: ClocktowerScript = ClocktowerScript.TROUBLE_BREWING,
)

data class ManualSetupValidation(
    val valid: Boolean,
    val error: String? = null,
    val expectedDistribution: RoleDistribution,
    val actualDistribution: RoleDistribution,
)

object ClocktowerSetupRules {

    const val MIN_PLAYERS = 5
    const val MAX_PLAYERS = 12

    private val allStarsRoles: List<ClocktowerRole> = listOf(
        // 镇民 (13)
        ClocktowerRole.WASHERWOMAN,
        ClocktowerRole.INVESTIGATOR,
        ClocktowerRole.EMPATH,
        ClocktowerRole.FORTUNE_TELLER,
        ClocktowerRole.MONK,
        ClocktowerRole.RAVENKEEPER,
        ClocktowerRole.SLAYER,
        ClocktowerRole.GRANDMOTHER,
        ClocktowerRole.CHAMBERMAID,
        ClocktowerRole.GAMBLER,
        ClocktowerRole.TEA_LADY,
        ClocktowerRole.CLOCKMAKER,
        ClocktowerRole.DREAMER,
        // 外来者 (4)
        ClocktowerRole.DRUNK,
        ClocktowerRole.RECLUSE,
        ClocktowerRole.LUNATIC,
        ClocktowerRole.SWEETHEART,
        // 爪牙 (4)
        ClocktowerRole.POISONER,
        ClocktowerRole.SCARLET_WOMAN,
        ClocktowerRole.ASSASSIN,
        ClocktowerRole.WITCH,
        // 恶魔 (4)
        ClocktowerRole.IMP,
        ClocktowerRole.PUKKA,
        ClocktowerRole.FANG_GU,
        ClocktowerRole.NO_DASHII,
    )

    fun rolesFor(script: ClocktowerScript): List<ClocktowerRole> = when (script) {
        ClocktowerScript.ALL_STARS -> allStarsRoles
        else -> ClocktowerRole.entries.filter { it.script == script }
    }

    fun storytellerRequiredRolesFor(script: ClocktowerScript): List<ClocktowerRole> =
        rolesFor(script).filter { it.requiresStoryteller }

    fun requiresStorytellerFor(script: ClocktowerScript): Boolean =
        storytellerRequiredRolesFor(script).isNotEmpty()

    fun requiredStorytellerRolesIn(roles: Collection<ClocktowerRole>): List<ClocktowerRole> =
        roles.filter { it.requiresStoryteller }.distinct()

    fun rolePreferencesFor(script: ClocktowerScript): List<Pair<String, String>> =
        listOf("RANDOM" to "随机分配") + rolesFor(script).map { role ->
            val label = if (role == ClocktowerRole.DRUNK) "酒鬼（随机）" else role.zhName
            role.name to label
        }

    fun baseDistribution(playerCount: Int): RoleDistribution = when (playerCount) {
        5 -> RoleDistribution(3, 0, 1, 1)
        6 -> RoleDistribution(3, 1, 1, 1)
        7 -> RoleDistribution(5, 0, 1, 1)
        8 -> RoleDistribution(5, 1, 1, 1)
        9 -> RoleDistribution(5, 2, 1, 1)
        10 -> RoleDistribution(7, 0, 2, 1)
        11 -> RoleDistribution(7, 1, 2, 1)
        12 -> RoleDistribution(7, 2, 2, 1)
        else -> throw IllegalArgumentException("血染钟楼当前支持 5–12 人局（收到 $playerCount）")
    }

    fun deal(
        roster: List<ClocktowerSeatProfile>,
        random: Random = Random.Default,
        forcedHumanRole: ClocktowerRole? = null,
        script: ClocktowerScript = ClocktowerScript.TROUBLE_BREWING,
        allowStorytellerRoles: Boolean = false,
    ): DealtGrimoire {
        require(roster.size in MIN_PLAYERS..MAX_PLAYERS) {
            "血染钟楼仅支持 $MIN_PLAYERS–$MAX_PLAYERS 人（当前 ${roster.size}）"
        }
        if (!allowStorytellerRoles && forcedHumanRole?.requiresStoryteller == true) {
            throw IllegalArgumentException("【${forcedHumanRole.zhName}】需要说书人现场裁定，必须选择「扮演说书人」")
        }
        val scriptPool = rolesFor(script).let { pool ->
            if (allowStorytellerRoles) pool else pool.filterNot { it.requiresStoryteller }
        }
        val validForced = forcedHumanRole?.takeIf { it in scriptPool }
        val base = baseDistribution(roster.size)
        val allTownsfolk = scriptPool.filter { it.team == ClocktowerTeam.TOWNSFOLK }
        val allOutsiders = scriptPool.filter { it.team == ClocktowerTeam.OUTSIDER }
        val allMinions = scriptPool.filter { it.team == ClocktowerTeam.MINION }
        val allDemons = scriptPool.filter { it.team == ClocktowerTeam.DEMON }

        val forcedHumanIdx = roster.indexOfFirst { it.isHuman }.takeIf { it >= 0 && validForced != null }

        // 先确定恶魔（方古+1外来，亡骨魔-1外来）
        val chosenDemon = if (validForced?.team == ClocktowerTeam.DEMON) {
            validForced
        } else {
            allDemons.random(random)
        }

        val includeBaron = ClocktowerRole.BARON in allMinions && when {
            validForced == ClocktowerRole.BARON -> true
            base.minions >= 2 -> random.nextBoolean()
            else -> base.outsiders + 2 <= allOutsiders.size && random.nextFloat() < 0.35f
        }
        val includeGodfather = ClocktowerRole.GODFATHER in allMinions && when {
            validForced == ClocktowerRole.GODFATHER -> true
            includeBaron -> false
            base.minions >= 2 -> random.nextBoolean()
            else -> random.nextFloat() < 0.35f
        }

        val demonOutsiderDelta = when (chosenDemon) {
            ClocktowerRole.FANG_GU -> 1
            ClocktowerRole.VIGORMORTIS -> -1
            else -> 0
        }
        val minionOutsiderDelta = when {
            includeBaron -> 2
            includeGodfather -> if (base.outsiders + demonOutsiderDelta <= 0) 1 else if (random.nextBoolean()) 1 else -1
            else -> 0
        }
        val minOutsiders = if (validForced?.team == ClocktowerTeam.OUTSIDER && allOutsiders.isNotEmpty()) 1 else 0
        val targetOutsiders = (base.outsiders + demonOutsiderDelta + minionOutsiderDelta)
            .coerceIn(minOutsiders, allOutsiders.size)
        val dist = base.copy(
            outsiders = targetOutsiders,
            townsfolk = (roster.size - base.demons - base.minions - targetOutsiders).coerceAtLeast(0),
        )

        val chosenMinions = buildList {
            if (validForced?.team == ClocktowerTeam.MINION) add(validForced)
            if (includeBaron && ClocktowerRole.BARON !in this) add(ClocktowerRole.BARON)
            if (includeGodfather && ClocktowerRole.GODFATHER !in this) add(ClocktowerRole.GODFATHER)
            val remainingPool = (allMinions - this.toSet())
                .filter { (includeBaron || it != ClocktowerRole.BARON) && (includeGodfather || it != ClocktowerRole.GODFATHER) }
                .shuffled(random)
            addAll(remainingPool.take((dist.minions - size).coerceAtLeast(0)))
        }

        val chosenOutsiders = buildList {
            if (validForced?.team == ClocktowerTeam.OUTSIDER) add(validForced)
            val remainingPool = (allOutsiders - this.toSet()).shuffled(random)
            addAll(remainingPool.take((dist.outsiders - size).coerceAtLeast(0)))
        }

        val chosenTownsfolk = buildList {
            if (validForced?.team == ClocktowerTeam.TOWNSFOLK) add(validForced)
            val remainingPool = (allTownsfolk - this.toSet()).shuffled(random)
            addAll(remainingPool.take((dist.townsfolk - size).coerceAtLeast(0)))
        }

        val roleBag = (chosenTownsfolk + chosenOutsiders + chosenMinions + listOf(chosenDemon)).toMutableList()
        val assignedRoles = MutableList<ClocktowerRole?>(roster.size) { null }

        if (forcedHumanIdx != null && validForced != null && roleBag.remove(validForced)) {
            assignedRoles[forcedHumanIdx] = validForced
        }
        roleBag.shuffle(random)
        for (i in assignedRoles.indices) {
            if (assignedRoles[i] == null) {
                assignedRoles[i] = roleBag.removeAt(0)
            }
        }

        val seatRoles: Map<Int, ClocktowerRole> = roster.indices.associate { idx ->
            (idx + 1) to assignedRoles[idx]!!
        }
        return assembleGrimoire(
            roster = roster,
            roleBySeat = seatRoles,
            allTownsfolk = allTownsfolk,
            allOutsiders = allOutsiders,
            scriptPool = scriptPool,
            inPlayDemon = chosenDemon,
            humanTakesControl = true,
            drunkApparentRole = null,
            lunaticApparentRole = null,
            explicitRedHerringSeat = null,
            explicitGoodTwinSeat = null,
            explicitGrandmotherChildSeat = null,
            random = random,
            script = script,
        )
    }

    /**
     * 说书人模式带锁定的随机配平：保留 [lockedRolesBySeat] 中各座位已锁定的角色，
     * 仅对未锁定席位在当前剧本剩余角色池中重新随机，并尽量自动配平至合法阵营配比。
     */
    fun dealWithLocks(
        roster: List<ClocktowerSeatProfile>,
        lockedRolesBySeat: Map<Int, ClocktowerRole>,
        random: Random = Random.Default,
        script: ClocktowerScript = ClocktowerScript.TROUBLE_BREWING,
        allowStorytellerRoles: Boolean = true,
    ): DealtGrimoire {
        require(roster.size in MIN_PLAYERS..MAX_PLAYERS) {
            "血染钟楼仅支持 $MIN_PLAYERS–$MAX_PLAYERS 人（当前 ${roster.size}）"
        }
        if (lockedRolesBySeat.isEmpty()) {
            return deal(
                roster = roster,
                random = random,
                script = script,
                allowStorytellerRoles = allowStorytellerRoles,
            )
        }
        val scriptPool = rolesFor(script).let { pool ->
            if (allowStorytellerRoles) pool else pool.filterNot { it.requiresStoryteller }
        }
        val validLocked = linkedMapOf<Int, ClocktowerRole>()
        val usedLockedRoles = linkedSetOf<ClocktowerRole>()
        for (seat in 1..roster.size) {
            val role = lockedRolesBySeat[seat] ?: continue
            if (role in scriptPool && role !in usedLockedRoles) {
                validLocked[seat] = role
                usedLockedRoles += role
            }
        }
        if (validLocked.isEmpty()) {
            return deal(
                roster = roster,
                random = random,
                script = script,
                allowStorytellerRoles = allowStorytellerRoles,
            )
        }

        val allTownsfolk = scriptPool.filter { it.team == ClocktowerTeam.TOWNSFOLK }
        val allOutsiders = scriptPool.filter { it.team == ClocktowerTeam.OUTSIDER }
        val allMinions = scriptPool.filter { it.team == ClocktowerTeam.MINION }
        val allDemons = scriptPool.filter { it.team == ClocktowerTeam.DEMON }

        val unlockedSeats = (1..roster.size).filter { it !in validLocked }
        val seatRoles = validLocked.toMutableMap()

        if (unlockedSeats.isNotEmpty()) {
            val base = baseDistribution(roster.size)
            val lockedDemons = validLocked.values.filter { it.team == ClocktowerTeam.DEMON }
            val lockedMinions = validLocked.values.filter { it.team == ClocktowerTeam.MINION }
            val lockedOutsiders = validLocked.values.filter { it.team == ClocktowerTeam.OUTSIDER }
            val lockedTownsfolk = validLocked.values.filter { it.team == ClocktowerTeam.TOWNSFOLK }

            val unlockedDemonsPool = (allDemons - usedLockedRoles).shuffled(random)
            val unlockedMinionsPool = (allMinions - usedLockedRoles).shuffled(random)
            val unlockedOutsidersPool = (allOutsiders - usedLockedRoles).shuffled(random)
            val unlockedTownsfolkPool = (allTownsfolk - usedLockedRoles).shuffled(random)

            val demonPlans: List<List<ClocktowerRole>> = when {
                lockedDemons.isNotEmpty() -> listOf(emptyList())
                else -> unlockedDemonsPool.map { listOf(it) }
            }
            val baronInLocked = ClocktowerRole.BARON in lockedMinions
            val baronCanAdd = !baronInLocked && ClocktowerRole.BARON in unlockedMinionsPool
            val godfatherInLocked = ClocktowerRole.GODFATHER in lockedMinions
            val godfatherCanAdd = !godfatherInLocked && ClocktowerRole.GODFATHER in unlockedMinionsPool

            val baronOpts = if (baronCanAdd) listOf(false, true) else listOf(false)
            val godfatherOpts = if (godfatherCanAdd) listOf(false, true) else listOf(false)

            val feasibleBags = mutableListOf<List<ClocktowerRole>>()
            if (lockedDemons.size <= base.demons && lockedMinions.size <= base.minions) {
                for (addDemons in demonPlans) {
                    val finalDemons = lockedDemons + addDemons
                    if (finalDemons.size != base.demons) continue
                    for (addBaron in baronOpts) {
                        for (addGodfather in godfatherOpts) {
                            val forcedMinions = buildList {
                                if (addBaron) add(ClocktowerRole.BARON)
                                if (addGodfather) add(ClocktowerRole.GODFATHER)
                            }
                            val minionsNeeded = base.minions - lockedMinions.size - forcedMinions.size
                            if (minionsNeeded < 0) continue
                            val remainingMinions = unlockedMinionsPool.filter {
                                it !in forcedMinions &&
                                    (baronInLocked || addBaron || it != ClocktowerRole.BARON) &&
                                    (godfatherInLocked || addGodfather || it != ClocktowerRole.GODFATHER)
                            }
                            if (remainingMinions.size < minionsNeeded) continue
                            val addMinions = forcedMinions + remainingMinions.take(minionsNeeded)

                            val hasBaron = baronInLocked || addBaron
                            val hasGodfather = godfatherInLocked || addGodfather
                            val demonDelta = when {
                                ClocktowerRole.FANG_GU in finalDemons -> 1
                                ClocktowerRole.VIGORMORTIS in finalDemons -> -1
                                else -> 0
                            }
                            val baseDelta = (if (hasBaron) 2 else 0) + demonDelta
                            val allowedOutsiderCounts = if (hasGodfather) {
                                listOf(baseDelta - 1, baseDelta + 1).shuffled(random)
                            } else {
                                listOf(baseDelta)
                            }.map { (base.outsiders + it).coerceIn(0, allOutsiders.size) }.distinct()

                            for (targetOutsiders in allowedOutsiderCounts) {
                                val targetTownsfolk = (roster.size - base.demons - base.minions - targetOutsiders).coerceAtLeast(0)
                                val outsidersNeeded = targetOutsiders - lockedOutsiders.size
                                val townsfolkNeeded = targetTownsfolk - lockedTownsfolk.size
                                if (outsidersNeeded < 0 || townsfolkNeeded < 0) continue
                                if (unlockedOutsidersPool.size < outsidersNeeded || unlockedTownsfolkPool.size < townsfolkNeeded) continue
                                val bag = addDemons +
                                    addMinions +
                                    unlockedOutsidersPool.take(outsidersNeeded) +
                                    unlockedTownsfolkPool.take(townsfolkNeeded)
                                if (bag.size == unlockedSeats.size) {
                                    feasibleBags += bag
                                }
                            }
                        }
                    }
                }
            }

            val chosenBag = if (feasibleBags.isNotEmpty()) {
                feasibleBags.random(random).shuffled(random)
            } else {
                val needDemons = (base.demons - lockedDemons.size).coerceAtLeast(0)
                val needMinions = (base.minions - lockedMinions.size).coerceAtLeast(0)
                val needOutsiders = (base.outsiders - lockedOutsiders.size).coerceAtLeast(0)
                val needTownsfolk = (base.townsfolk - lockedTownsfolk.size).coerceAtLeast(0)
                val picked = buildList {
                    addAll(unlockedDemonsPool.take(needDemons))
                    addAll(unlockedMinionsPool.take(needMinions))
                    addAll(unlockedOutsidersPool.take(needOutsiders))
                    addAll(unlockedTownsfolkPool.take(needTownsfolk))
                }.toMutableList()
                val rest = (scriptPool - usedLockedRoles - picked.toSet()).shuffled(random)
                (picked + rest).take(unlockedSeats.size).shuffled(random)
            }

            unlockedSeats.forEachIndexed { idx, seat ->
                chosenBag.getOrNull(idx)?.let { seatRoles[seat] = it }
            }
        }

        val allAssigned = roster.indices.map { idx -> seatRoles.getValue(idx + 1) }
        val inPlayDemon = allAssigned.firstOrNull { it.team == ClocktowerTeam.DEMON }
            ?: allDemons.first()
        return assembleGrimoire(
            roster = roster,
            roleBySeat = seatRoles,
            allTownsfolk = allTownsfolk,
            allOutsiders = allOutsiders,
            scriptPool = scriptPool,
            inPlayDemon = inPlayDemon,
            humanTakesControl = false,
            drunkApparentRole = null,
            lunaticApparentRole = null,
            explicitRedHerringSeat = null,
            explicitGoodTwinSeat = null,
            explicitGrandmotherChildSeat = null,
            random = random,
            script = script,
        )
    }

    /** 根据当前所选剧本与角色集合（含男爵/教父/方古/亡骨魔外来者修正）校验自定义身份分配是否合法。 */
    fun validateManualDistribution(
        roles: List<ClocktowerRole>,
        script: ClocktowerScript = ClocktowerScript.TROUBLE_BREWING,
    ): ManualSetupValidation {
        val scriptPool = rolesFor(script)
        val base = baseDistribution(roles.size)
        val allOutsidersCount = scriptPool.count { it.team == ClocktowerTeam.OUTSIDER }
        val hasBaron = ClocktowerRole.BARON in roles
        val hasGodfather = ClocktowerRole.GODFATHER in roles
        val demonDelta = when {
            ClocktowerRole.FANG_GU in roles -> 1
            ClocktowerRole.VIGORMORTIS in roles -> -1
            else -> 0
        }
        val allowedOutsiderDeltas = buildList {
            val baseDelta = (if (hasBaron) 2 else 0) + demonDelta
            if (hasGodfather) {
                add(baseDelta - 1)
                add(baseDelta + 1)
            } else {
                add(baseDelta)
            }
        }.map { (base.outsiders + it).coerceIn(0, allOutsidersCount) }.distinct()

        val actual = RoleDistribution(
            townsfolk = roles.count { it.team == ClocktowerTeam.TOWNSFOLK },
            outsiders = roles.count { it.team == ClocktowerTeam.OUTSIDER },
            minions = roles.count { it.team == ClocktowerTeam.MINION },
            demons = roles.count { it.team == ClocktowerTeam.DEMON },
        )
        val matchedOutsiders = allowedOutsiderDeltas.firstOrNull { it == actual.outsiders }
            ?: allowedOutsiderDeltas.first()
        val expected = base.copy(
            outsiders = matchedOutsiders,
            townsfolk = (roles.size - base.demons - base.minions - matchedOutsiders).coerceAtLeast(0),
        )
        val outsiderValid = actual.outsiders in allowedOutsiderDeltas
        val invalidScriptRole = roles.firstOrNull { it !in scriptPool }
        val error = when {
            invalidScriptRole != null ->
                "【${invalidScriptRole.zhName}】不属于当前剧本《${script.zhName}》"
            roles.distinct().size != roles.size ->
                "存在重复分配的角色，请确保每位玩家角色唯一"
            actual.demons != expected.demons ->
                "恶魔人数需为 ${expected.demons} 名（当前 ${actual.demons} 名）"
            actual.minions != expected.minions ->
                "爪牙人数需为 ${expected.minions} 名（当前 ${actual.minions} 名）"
            !outsiderValid ->
                "外来者人数需为 ${allowedOutsiderDeltas.joinToString(" 或 ")} 名（当前 ${actual.outsiders} 名）"
            actual.townsfolk != expected.townsfolk ->
                "镇民人数需为 ${expected.townsfolk} 名（当前 ${actual.townsfolk} 名）"
            else -> null
        }
        return ManualSetupValidation(
            valid = error == null,
            error = error,
            expectedDistribution = expected,
            actualDistribution = actual,
        )
    }

    /** 说书人模式：按指定剧本与座位角色、可选酒鬼/疯子伪装、宿敌/双子/祖母孙子座位构建魔典。 */
    fun dealManual(
        roster: List<ClocktowerSeatProfile>,
        rolesBySeat: Map<Int, ClocktowerRole>,
        drunkApparentRole: ClocktowerRole? = null,
        lunaticApparentRole: ClocktowerRole? = null,
        explicitRedHerringSeat: Int? = null,
        explicitGoodTwinSeat: Int? = null,
        explicitGrandmotherChildSeat: Int? = null,
        random: Random = Random.Default,
        script: ClocktowerScript = ClocktowerScript.TROUBLE_BREWING,
    ): DealtGrimoire {
        require(roster.size in MIN_PLAYERS..MAX_PLAYERS) {
            "血染钟楼仅支持 $MIN_PLAYERS–$MAX_PLAYERS 人（当前 ${roster.size}）"
        }
        val scriptPool = rolesFor(script)
        val assignedRoles = roster.indices.map { idx ->
            val seat = idx + 1
            rolesBySeat[seat] ?: throw IllegalArgumentException("第 $seat 号尚未分配角色")
        }
        val check = validateManualDistribution(assignedRoles, script)
        require(check.valid) { check.error ?: "角色配置不符合《${script.zhName}》规则" }

        val allTownsfolk = scriptPool.filter { it.team == ClocktowerTeam.TOWNSFOLK }
        val allOutsiders = scriptPool.filter { it.team == ClocktowerTeam.OUTSIDER }
        val inPlayDemon = assignedRoles.firstOrNull { it.team == ClocktowerTeam.DEMON }
            ?: scriptPool.first { it.team == ClocktowerTeam.DEMON }
        val seatRoles: Map<Int, ClocktowerRole> = roster.indices.associate { idx ->
            (idx + 1) to assignedRoles[idx]
        }
        return assembleGrimoire(
            roster = roster,
            roleBySeat = seatRoles,
            allTownsfolk = allTownsfolk,
            allOutsiders = allOutsiders,
            scriptPool = scriptPool,
            inPlayDemon = inPlayDemon,
            humanTakesControl = false,
            drunkApparentRole = drunkApparentRole,
            lunaticApparentRole = lunaticApparentRole,
            explicitRedHerringSeat = explicitRedHerringSeat,
            explicitGoodTwinSeat = explicitGoodTwinSeat,
            explicitGrandmotherChildSeat = explicitGrandmotherChildSeat,
            random = random,
            script = script,
        )
    }

    private fun assembleGrimoire(
        roster: List<ClocktowerSeatProfile>,
        roleBySeat: Map<Int, ClocktowerRole>,
        allTownsfolk: List<ClocktowerRole>,
        allOutsiders: List<ClocktowerRole>,
        scriptPool: List<ClocktowerRole>,
        inPlayDemon: ClocktowerRole,
        humanTakesControl: Boolean,
        drunkApparentRole: ClocktowerRole?,
        lunaticApparentRole: ClocktowerRole?,
        explicitRedHerringSeat: Int?,
        explicitGoodTwinSeat: Int? = null,
        explicitGrandmotherChildSeat: Int? = null,
        random: Random,
        script: ClocktowerScript,
    ): DealtGrimoire {
        val assignedRoles = roster.indices.map { idx -> roleBySeat.getValue(idx + 1) }
        val assignedSet = assignedRoles.toSet()
        val unusedTownsfolk = (allTownsfolk - assignedSet).shuffled(random)
        val unusedOutsiders = (allOutsiders - assignedSet).shuffled(random)

        var resolvedDrunkDisguise: ClocktowerRole? = null
        val players = roster.mapIndexed { idx, profile ->
            val seat = idx + 1
            val role = roleBySeat.getValue(seat)
            val apparent = when (role) {
                ClocktowerRole.DRUNK -> {
                    val chosen = drunkApparentRole?.takeIf {
                        it.team == ClocktowerTeam.TOWNSFOLK && it !in assignedSet && it in scriptPool
                    } ?: unusedTownsfolk.firstOrNull() ?: allTownsfolk.first()
                    resolvedDrunkDisguise = chosen
                    chosen
                }
                ClocktowerRole.LUNATIC -> lunaticApparentRole?.takeIf {
                    it.team == ClocktowerTeam.DEMON && it in scriptPool
                } ?: inPlayDemon
                else -> role
            }
            ClocktowerPlayer(
                seat = seat,
                friendId = profile.friendId,
                name = profile.name,
                avatarPath = profile.avatarPath,
                trueRole = role,
                effectiveRole = role,
                apparentRole = apparent,
                alive = true,
                ghostVoteUsed = false,
                isHuman = humanTakesControl && profile.isHuman,
            )
        }

        val goodSeats = players.filter { !it.trueRole.team.isEvil }
        val redHerring = if (players.any { it.apparentRole == ClocktowerRole.FORTUNE_TELLER }) {
            explicitRedHerringSeat?.takeIf { seatNum -> goodSeats.any { it.seat == seatNum } }
                ?: goodSeats.randomOrNull(random)?.seat
        } else {
            null
        }
        val evilTwin = players.firstOrNull { it.trueRole == ClocktowerRole.EVIL_TWIN }?.seat
        val goodTwin = if (evilTwin != null) {
            explicitGoodTwinSeat?.takeIf { seatNum -> goodSeats.any { it.seat == seatNum && seatNum != evilTwin } }
                ?: (players.filter { it.trueRole.team == ClocktowerTeam.TOWNSFOLK }.ifEmpty { goodSeats })
                    .randomOrNull(random)?.seat
        } else {
            null
        }
        val grandmotherSeat = players.firstOrNull { it.trueRole == ClocktowerRole.GRANDMOTHER }?.seat
        val grandmotherChild = if (grandmotherSeat != null) {
            val childPool = goodSeats.filter { it.seat != grandmotherSeat }
            explicitGrandmotherChildSeat?.takeIf { seatNum -> childPool.any { it.seat == seatNum } }
                ?: childPool.randomOrNull(random)?.seat
        } else {
            null
        }

        val bluffCandidates = (unusedTownsfolk.filter { it != resolvedDrunkDisguise } + unusedOutsiders)
            .distinct()
            .shuffled(random)
        val demonBluffs = bluffCandidates.take(3)

        return DealtGrimoire(
            players = players,
            demonBluffs = demonBluffs,
            redHerringSeat = redHerring,
            evilTwinSeat = evilTwin,
            goodTwinSeat = goodTwin,
            grandmotherChildSeat = grandmotherChild,
            script = script,
        )
    }
}
