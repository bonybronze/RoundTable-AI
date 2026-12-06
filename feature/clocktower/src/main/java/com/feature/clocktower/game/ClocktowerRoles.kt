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

/**
 * 《暗流涌动 / Trouble Brewing》全套 22 个官方机制角色（原创中文描述与编号）。
 */
@Serializable
enum class ClocktowerRole(
    val zhName: String,
    val enName: String,
    val team: ClocktowerTeam,
    val abilitySummary: String,
    val firstNightOrder: Int? = null,
    val otherNightOrder: Int? = null,
) {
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
    ;

    val needsNightTarget: Boolean
        get() = this == POISONER || this == MONK || this == BUTLER || this == IMP

    val needsPairTarget: Boolean
        get() = this == FORTUNE_TELLER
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
)

object ClocktowerSetupRules {

    const val MIN_PLAYERS = 5
    const val MAX_PLAYERS = 12

    fun baseDistribution(playerCount: Int): RoleDistribution = when (playerCount) {
        5 -> RoleDistribution(3, 0, 1, 1)
        6 -> RoleDistribution(3, 1, 1, 1)
        7 -> RoleDistribution(5, 0, 1, 1)
        8 -> RoleDistribution(5, 1, 1, 1)
        9 -> RoleDistribution(5, 2, 1, 1)
        10 -> RoleDistribution(7, 0, 2, 1)
        11 -> RoleDistribution(7, 1, 2, 1)
        12 -> RoleDistribution(7, 2, 2, 1)
        else -> throw IllegalArgumentException("暗流涌动当前支持 5–12 人局（收到 $playerCount）")
    }

    fun deal(
        roster: List<ClocktowerSeatProfile>,
        random: Random = Random.Default,
        forcedHumanRole: ClocktowerRole? = null,
    ): DealtGrimoire {
        require(roster.size in MIN_PLAYERS..MAX_PLAYERS) {
            "暗流涌动仅支持 $MIN_PLAYERS–$MAX_PLAYERS 人（当前 ${roster.size}）"
        }
        val base = baseDistribution(roster.size)
        val allTownsfolk = ClocktowerRole.entries.filter { it.team == ClocktowerTeam.TOWNSFOLK }
        val allOutsiders = ClocktowerRole.entries.filter { it.team == ClocktowerTeam.OUTSIDER }
        val allMinions = ClocktowerRole.entries.filter { it.team == ClocktowerTeam.MINION }

        val forcedHumanIdx = roster.indexOfFirst { it.isHuman }.takeIf { it >= 0 && forcedHumanRole != null }
        val includeBaron = when {
            forcedHumanRole == ClocktowerRole.BARON -> true
            base.minions >= 2 -> random.nextBoolean()
            // 5-9 人 1 爪牙局，只在 baseOutsiders <= 2 时按 35% 概率出现男爵
            else -> base.outsiders + 2 <= allOutsiders.size && random.nextFloat() < 0.35f
        }
        val dist = if (includeBaron) {
            val added = minOf(2, allOutsiders.size - base.outsiders)
            base.copy(
                townsfolk = base.townsfolk - added,
                outsiders = base.outsiders + added,
            )
        } else {
            base
        }

        val chosenMinions = buildList {
            if (forcedHumanRole?.team == ClocktowerTeam.MINION) add(forcedHumanRole)
            if (includeBaron && ClocktowerRole.BARON !in this) add(ClocktowerRole.BARON)
            val remainingPool = (allMinions - this.toSet()).filter { includeBaron || it != ClocktowerRole.BARON }.shuffled(random)
            addAll(remainingPool.take((dist.minions - size).coerceAtLeast(0)))
        }

        val chosenOutsiders = buildList {
            if (forcedHumanRole?.team == ClocktowerTeam.OUTSIDER) add(forcedHumanRole)
            val remainingPool = (allOutsiders - this.toSet()).shuffled(random)
            addAll(remainingPool.take((dist.outsiders - size).coerceAtLeast(0)))
        }

        val chosenTownsfolk = buildList {
            if (forcedHumanRole?.team == ClocktowerTeam.TOWNSFOLK) add(forcedHumanRole)
            val remainingPool = (allTownsfolk - this.toSet()).shuffled(random)
            addAll(remainingPool.take((dist.townsfolk - size).coerceAtLeast(0)))
        }

        val unusedTownsfolk = (allTownsfolk - chosenTownsfolk.toSet()).shuffled(random)
        val unusedOutsiders = (allOutsiders - chosenOutsiders.toSet()).shuffled(random)

        val roleBag = (chosenTownsfolk + chosenOutsiders + chosenMinions + listOf(ClocktowerRole.IMP)).toMutableList()
        val assignedRoles = MutableList<ClocktowerRole?>(roster.size) { null }

        if (forcedHumanIdx != null && forcedHumanRole != null && roleBag.remove(forcedHumanRole)) {
            assignedRoles[forcedHumanIdx] = forcedHumanRole
        }
        roleBag.shuffle(random)
        for (i in assignedRoles.indices) {
            if (assignedRoles[i] == null) {
                assignedRoles[i] = roleBag.removeAt(0)
            }
        }

        var drunkDisguise: ClocktowerRole? = null
        val players = roster.mapIndexed { idx, profile ->
            val seat = idx + 1
            val role = assignedRoles[idx]!!
            val apparent = if (role == ClocktowerRole.DRUNK) {
                (unusedTownsfolk.firstOrNull() ?: ClocktowerRole.EMPATH).also { drunkDisguise = it }
            } else {
                role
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
                isHuman = profile.isHuman,
            )
        }

        val goodSeats = players.filter { !it.trueRole.team.isEvil }
        val redHerring = if (players.any { it.apparentRole == ClocktowerRole.FORTUNE_TELLER }) {
            goodSeats.randomOrNull(random)?.seat
        } else {
            null
        }

        val bluffCandidates = (unusedTownsfolk.filter { it != drunkDisguise } + unusedOutsiders)
            .distinct()
            .shuffled(random)
        val demonBluffs = bluffCandidates.take(3)

        return DealtGrimoire(
            players = players,
            demonBluffs = demonBluffs,
            redHerringSeat = redHerring,
        )
    }
}
