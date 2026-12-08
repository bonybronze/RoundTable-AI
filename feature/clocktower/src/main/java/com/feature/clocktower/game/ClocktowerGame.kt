package com.feature.clocktower.game

import kotlinx.serialization.Serializable
import kotlin.math.ceil
import kotlin.random.Random

@Serializable
enum class ClocktowerPhase(val label: String) {
    FIRST_NIGHT("首夜"),
    DAWN_REPORT("天亮"),
    DAY_WHISPER("白天私聊"),
    DAY_PUBLIC("广场公聊"),
    DAY_NOMINATION("提名"),
    DAY_VOTE("投票"),
    DUSK_EXECUTION("黄昏处决"),
    OTHER_NIGHT("夜晚"),
    FINISHED("已结束"),
    ;

    val isNight: Boolean
        get() = this == FIRST_NIGHT || this == OTHER_NIGHT
}

@Serializable
enum class ClocktowerWinner(val label: String) {
    GOOD("善良阵营获胜"),
    EVIL("邪恶阵营获胜"),
}

@Serializable
data class ClocktowerPlayer(
    val seat: Int,
    val friendId: String,
    val name: String,
    val avatarPath: String? = null,
    val trueRole: ClocktowerRole,
    /** 实际履行职责的角色（红唇女郎、小恶魔传位、舞蛇人、方古、哲学家等可能会改变）。 */
    val effectiveRole: ClocktowerRole = trueRole,
    /** 玩家自以为的角色（酒鬼以为是不在场镇民，疯子以为是恶魔；其余等同 effectiveRole）。 */
    val apparentRole: ClocktowerRole = trueRole,
    val alive: Boolean = true,
    val ghostVoteUsed: Boolean = false,
    val poisoned: Boolean = false,
    val protectedTonight: Boolean = false,
    val butlerMasterSeat: Int? = null,
    val slayerUsed: Boolean = false,
    val virginUsed: Boolean = false,
    val isHuman: Boolean = false,
    val drunk: Boolean = false,
    val drunkTurnsRemaining: Int = 0,
    val poisonedUntilEnd: Boolean = false,
    val alignmentEvilOverride: Boolean? = null,
    val abilityUsed: Boolean = false,
    val foolUsed: Boolean = false,
    val zombuulPseudoDead: Boolean = false,
    val vigormortisRetained: Boolean = false,
    val philosopherOriginalRole: ClocktowerRole? = null,
    val philosopherDrunkFromSeat: Int? = null,
    val registeredWokeTonight: Boolean = false,
    val protectedFromDemonTonight: Boolean = false,
) {
    val canVote: Boolean get() = alive || !ghostVoteUsed
    val isEvil: Boolean get() = alignmentEvilOverride ?: effectiveRole.team.isEvil
    val isDemon: Boolean get() = effectiveRole.team == ClocktowerTeam.DEMON
    val isDrunkOrPoisoned: Boolean
        get() = poisoned || poisonedUntilEnd || drunk || drunkTurnsRemaining > 0 || trueRole == ClocktowerRole.DRUNK
    val trulyAlive: Boolean get() = alive || zombuulPseudoDead
}

@Serializable
data class ClocktowerNominationRecord(
    val day: Int,
    val nominatorSeat: Int,
    val nomineeSeat: Int,
    val yesVoters: List<Int> = emptyList(),
    val requiredVotes: Int = 0,
    val putOnBlock: Boolean = false,
    val virginTriggered: Boolean = false,
    val witchKilledNominator: Boolean = false,
)

@Serializable
data class ClocktowerNightKillOutcome(
    val game: ClocktowerGame,
    val diedSeat: Int? = null,
    val diedSeats: List<Int> = listOfNotNull(diedSeat),
    val ravenkeeperTriggerSeat: Int? = null,
    val sageTriggerSeat: Int? = null,
    val scarletSuccessionSeat: Int? = null,
    val impPassSeat: Int? = null,
    val fangGuJumpSeat: Int? = null,
)

@Serializable
data class ClocktowerSlayerOutcome(
    val game: ClocktowerGame,
    val shotSeat: Int,
    val targetDied: Boolean,
    val scarletSuccessionSeat: Int? = null,
)

@Serializable
data class ClocktowerNominationOutcome(
    val game: ClocktowerGame,
    val virginExecutedNominator: Int? = null,
    val witchKilledNominator: Int? = null,
)

@Serializable
data class ClocktowerWhisperCheckpoint(
    val round: Int = 1,
    val doneInviteSeats: Set<Int> = emptySet(),
    val invitesBySeat: Map<Int, Int?> = emptyMap(),
    val declinedByInitiator: Map<Int, Set<Int>> = emptyMap(),
    val activeRooms: List<List<Int>> = emptyList(),
    val roomTurnsDone: Map<String, Int> = emptyMap(),
)

@Serializable
data class ClocktowerActiveVoteCheckpoint(
    val nominator: Int,
    val nominee: Int,
    val prosecutionDone: Boolean = false,
    val defenseDone: Boolean = false,
    val votesBySeat: Map<Int, Boolean> = emptyMap(),
    val yesVotersOrder: List<Int> = emptyList(),
)

@Serializable
data class ClocktowerGame(
    val day: Int = 1,
    val phase: ClocktowerPhase = ClocktowerPhase.FIRST_NIGHT,
    val players: List<ClocktowerPlayer>,
    val demonBluffs: List<ClocktowerRole> = emptyList(),
    val redHerringSeat: Int? = null,
    val poisonedSeat: Int? = null,
    val protectedSeat: Int? = null,
    val lastExecutedSeat: Int? = null,
    val lastExecutedRole: ClocktowerRole? = null,
    val onTheBlockSeat: Int? = null,
    val onTheBlockVotes: Int = 0,
    val executedToday: Boolean = false,
    val nominatorsToday: Set<Int> = emptySet(),
    val nomineesToday: Set<Int> = emptySet(),
    val nominations: List<ClocktowerNominationRecord> = emptyList(),
    val whisperPairsToday: List<Pair<Int, Int>> = emptyList(),
    val whisperRoomsToday: List<List<Int>> = emptyList(),
    val storyHints: Map<Int, List<String>> = emptyMap(),
    val publicHistory: List<String> = emptyList(),
    val winner: ClocktowerWinner? = null,
    val winReason: String? = null,
    val humanStoryteller: Boolean = false,
    val script: ClocktowerScript = ClocktowerScript.TROUBLE_BREWING,
    val evilTwinSeat: Int? = null,
    val goodTwinSeat: Int? = null,
    val grandmotherSeat: Int? = null,
    val grandmotherChildSeat: Int? = null,
    val pukkaPoisonedSeat: Int? = null,
    val exorcistTargetSeat: Int? = null,
    val exorcistLastTarget: Int? = null,
    val devilAdvocateProtectedSeat: Int? = null,
    val devilAdvocateLastTarget: Int? = null,
    val witchCursedSeat: Int? = null,
    val cerenovusTargetSeat: Int? = null,
    val cerenovusMadRole: ClocktowerRole? = null,
    val poCharged: Boolean = false,
    val outsiderDiedToday: Boolean = false,
    val nobodyDiedToday: Boolean = true,
    val shabbalothLastKills: List<Int> = emptyList(),
    val demonVotedToday: Boolean = false,
    val minionNominatedToday: Boolean = false,
    val anomalizedTonightCount: Int = 0,
    val mastermindExtraDay: Boolean = false,
    val barberPending: Boolean = false,
    val sweetheartTriggeredSeat: Int? = null,
    val jugglerGuesses: Map<Int, ClocktowerRole> = emptyMap(),
    val jugglerCorrectCount: Int? = null,
    val lunaticLastTargets: List<Int> = emptyList(),
    val moonchildTargetSeat: Int? = null,
    val gossipStatementToday: String? = null,
    val gossipSpeakerSeatToday: Int? = null,
    val nightProgressStep: Int = 0,
    val nightCompletedKeys: Set<String> = emptySet(),
    val pendingNightDeaths: List<Int> = emptyList(),
    val pendingRavenkeeperSeat: Int? = null,
    val pendingSageSeat: Int? = null,
    val whisperCheckpoint: ClocktowerWhisperCheckpoint? = null,
    val publicPendingMentionsToday: List<Int> = emptyList(),
    val dayPublicDiscussionDone: Boolean = false,
    val dayPublicCompletedActions: Set<String> = emptySet(),
    val activeVote: ClocktowerActiveVoteCheckpoint? = null,
    val duskSettledDay: Int? = null,
) {
    val isFinished: Boolean get() = phase == ClocktowerPhase.FINISHED || winner != null
    val alivePlayers: List<ClocktowerPlayer> get() = players.filter { it.alive }
    val aliveCount: Int get() = players.count { it.alive }
    val requiredVotesToExecute: Int get() = ceil(aliveCount / 2.0).toInt().coerceAtLeast(1)
    val maxPossibleVoteCount: Int get() = players.count { it.canVote }

    /**
     * 判断今日待处决席是否已彻底锁定：
     * 1) 若场上剩余最大可投票数 < 当前最高票，后续任何提名都无法追平或反超；
     * 2) 若已到最后一天（存活 ≤ 3 人）且剩余最大可投票数 ≤ 当前最高票，后续必不可能有人获得更多处决票，直接进入结算。
     */
    fun isExecutionOutcomeLocked(): Boolean {
        onTheBlockSeat ?: return false
        val maxVotes = maxPossibleVoteCount
        return maxVotes < onTheBlockVotes || (aliveCount <= 3 && maxVotes <= onTheBlockVotes)
    }

    fun player(seat: Int): ClocktowerPlayer = players.first { it.seat == seat }
    fun findPlayer(seat: Int): ClocktowerPlayer? = players.firstOrNull { it.seat == seat }

    /** 局中换人时同步更新玩家身份资料与已有密信中的对应旧称呼，避免后续混名或认错队友。 */
    fun swapSeatIdentity(
        seat: Int,
        friendId: String,
        name: String,
        avatarPath: String?,
    ): ClocktowerGame {
        val oldName = findPlayer(seat)?.name.orEmpty()
        val updatedPlayers = players.map { p ->
            if (p.seat == seat) p.copy(friendId = friendId, name = name, avatarPath = avatarPath) else p
        }
        val updatedHints = if (oldName.isBlank() || oldName == name) {
            storyHints
        } else {
            storyHints.mapValues { (_, list) ->
                list.map { msg ->
                    msg.replace("${seat}号「$oldName」", "${seat}号「$name」")
                        .replace("${seat}号 $oldName", "${seat}号 $name")
                        .replace("${seat}号$oldName", "${seat}号$name")
                }
            }
        }
        return copy(players = updatedPlayers, storyHints = updatedHints)
    }

    fun isSoberAndHealthy(seat: Int): Boolean =
        findPlayer(seat)?.let { !it.isDrunkOrPoisoned } ?: false

    /** 检查从 [seat] 起顺时针顺序（用于投票顺序、邻居统计）。 */
    fun clockwiseSeatsStartingAfter(startSeat: Int): List<Int> {
        val sorted = players.sortedBy { it.seat }.map { it.seat }
        val idx = sorted.indexOf(startSeat)
        if (idx < 0) return sorted
        return sorted.drop(idx + 1) + sorted.take(idx + 1)
    }

    /** 存活的左右邻座。 */
    fun aliveNeighborsOf(seat: Int): Pair<ClocktowerPlayer?, ClocktowerPlayer?> {
        val aliveSorted = players.filter { it.alive }.sortedBy { it.seat }
        val idx = aliveSorted.indexOfFirst { it.seat == seat }
        if (idx < 0 || aliveSorted.size < 2) return null to null
        val prev = aliveSorted[(idx - 1 + aliveSorted.size) % aliveSorted.size]
        val next = aliveSorted[(idx + 1) % aliveSorted.size]
        return prev to next
    }

    /** 检查该座位在常规阵营探测中的判定结果（含陌客/间谍误判）。 */
    fun registersAsEvil(seat: Int, allowMisregistration: Boolean = true, random: Random = Random.Default): Boolean {
        val p = findPlayer(seat) ?: return false
        if (allowMisregistration && isSoberAndHealthy(p.seat)) {
            if (p.effectiveRole == ClocktowerRole.RECLUSE && random.nextFloat() < 0.7f) return true
            if (p.effectiveRole == ClocktowerRole.SPY && random.nextFloat() < 0.7f) return false
        }
        return p.isEvil
    }

    fun hasActiveVortox(): Boolean =
        players.any { it.trulyAlive && it.effectiveRole == ClocktowerRole.VORTEX && isSoberAndHealthy(it.seat) }

    fun hasLiveTwinStalemate(): Boolean {
        val evilSeat = evilTwinSeat ?: return false
        val goodSeat = goodTwinSeat ?: return false
        val et = findPlayer(evilSeat) ?: return false
        val gt = findPlayer(goodSeat) ?: return false
        return et.alive && gt.alive && et.effectiveRole == ClocktowerRole.EVIL_TWIN && et.isEvil && isSoberAndHealthy(evilSeat)
    }

    /** 刷新场上永久/光环型中毒（诺-达鲺两名镇民邻座、亡骨魔已死爪牙的邻近镇民）。 */
    fun refreshPassiveAuras(): ClocktowerGame {
        val sorted = players.sortedBy { it.seat }
        val permanentPoisonSeats = mutableSetOf<Int>()

        // 诺-达鲺：左右最近的两名镇民玩家全程中毒
        sorted.firstOrNull { it.trulyAlive && it.effectiveRole == ClocktowerRole.NO_DASHII }?.let { nd ->
            val ndIdx = sorted.indexOfFirst { it.seat == nd.seat }
            val leftTown = (1 until sorted.size)
                .map { offset -> sorted[(ndIdx - offset + sorted.size) % sorted.size] }
                .firstOrNull { it.trueRole.team == ClocktowerTeam.TOWNSFOLK }
            val rightTown = (1 until sorted.size)
                .map { offset -> sorted[(ndIdx + offset) % sorted.size] }
                .firstOrNull { it.trueRole.team == ClocktowerTeam.TOWNSFOLK }
            leftTown?.let { permanentPoisonSeats += it.seat }
            rightTown?.let { permanentPoisonSeats += it.seat }
        }

        // 亡骨魔：若亡骨魔在场，已死爪牙保留能力并使邻近一名镇民中毒
        val vigorAlive = sorted.any { it.trulyAlive && it.effectiveRole == ClocktowerRole.VIGORMORTIS }
        if (vigorAlive) {
            for ((idx, p) in sorted.withIndex()) {
                if (!p.alive && p.vigormortisRetained) {
                    val left = sorted[(idx - 1 + sorted.size) % sorted.size]
                    val right = sorted[(idx + 1) % sorted.size]
                    val poisonedNeighbor = listOf(left, right).firstOrNull { it.trueRole.team == ClocktowerTeam.TOWNSFOLK }
                    poisonedNeighbor?.let { permanentPoisonSeats += it.seat }
                }
            }
        }

        // 心上人：若已死心上人触发，保持已醉酒玩家醉酒
        return copy(
            players = players.map { p ->
                val pAura = p.seat in permanentPoisonSeats
                if (p.poisonedUntilEnd == pAura) p else p.copy(poisonedUntilEnd = pAura)
            },
        )
    }

    fun startNewNight(): ClocktowerGame {
        val stepped = copy(
            phase = if (day == 1) ClocktowerPhase.FIRST_NIGHT else ClocktowerPhase.OTHER_NIGHT,
            poisonedSeat = null,
            protectedSeat = null,
            exorcistTargetSeat = null,
            devilAdvocateProtectedSeat = null,
            witchCursedSeat = null,
            cerenovusTargetSeat = null,
            cerenovusMadRole = null,
            anomalizedTonightCount = 0,
            nightProgressStep = 0,
            nightCompletedKeys = emptySet(),
            pendingNightDeaths = emptyList(),
            pendingRavenkeeperSeat = null,
            pendingSageSeat = null,
            whisperCheckpoint = null,
            publicPendingMentionsToday = emptyList(),
            dayPublicDiscussionDone = false,
            dayPublicCompletedActions = emptySet(),
            activeVote = null,
            duskSettledDay = null,
            players = players.map { p ->
                val nextDrunkTurns = if (p.drunkTurnsRemaining > 0) p.drunkTurnsRemaining - 1 else 0
                val keepDrunk = p.sweetheartKeepDrunk() || nextDrunkTurns > 0
                p.copy(
                    poisoned = (p.seat == pukkaPoisonedSeat),
                    protectedTonight = false,
                    protectedFromDemonTonight = false,
                    registeredWokeTonight = false,
                    drunkTurnsRemaining = nextDrunkTurns,
                    drunk = keepDrunk,
                )
            },
        )
        return stepped.refreshPassiveAuras()
    }

    private fun ClocktowerPlayer.sweetheartKeepDrunk(): Boolean =
        drunk && sweetheartTriggeredSeat == seat

    fun markWokeTonight(seat: Int): ClocktowerGame = copy(
        players = players.map { if (it.seat == seat) it.copy(registeredWokeTonight = true) else it },
    )

    fun recordAnomalyIfInterfered(seat: Int): ClocktowerGame {
        val interfered = findPlayer(seat)?.isDrunkOrPoisoned == true
        return if (interfered) copy(anomalizedTonightCount = anomalizedTonightCount + 1) else this
    }

    /** 莽夫规则：每晚第一个用能力选中莽夫的玩家醉酒至黄昏，且莽夫阵营倒向该玩家所属阵营。 */
    private fun checkAndApplyGoonVisit(actorSeat: Int, targetSeat: Int): Pair<ClocktowerGame, Boolean> {
        val actor = findPlayer(actorSeat) ?: return this to false
        val target = findPlayer(targetSeat) ?: return this to false
        if (target.alive && target.effectiveRole == ClocktowerRole.GOON && isSoberAndHealthy(targetSeat)) {
            val actorDrunk = copy(
                anomalizedTonightCount = anomalizedTonightCount + 1,
                players = players.map { p ->
                    when (p.seat) {
                        actorSeat -> p.copy(drunk = true)
                        targetSeat -> p.copy(alignmentEvilOverride = actor.isEvil)
                        else -> p
                    }
                },
            )
            return actorDrunk to true
        }
        return this to false
    }

    fun applyPoison(targetSeat: Int, actorSeat: Int? = null): ClocktowerGame {
        val (afterGoon, blocked) = actorSeat?.let { checkAndApplyGoonVisit(it, targetSeat) } ?: (this to false)
        if (blocked) return afterGoon
        val targetDrunkBefore = afterGoon.findPlayer(targetSeat)?.isDrunkOrPoisoned == true
        return afterGoon.copy(
            poisonedSeat = targetSeat,
            anomalizedTonightCount = afterGoon.anomalizedTonightCount + if (!targetDrunkBefore) 1 else 0,
            players = afterGoon.players.map { it.copy(poisoned = it.poisoned || it.seat == targetSeat) },
        )
    }

    fun applyMonkProtect(monkSeat: Int, targetSeat: Int): ClocktowerGame {
        if (!isSoberAndHealthy(monkSeat)) return this
        if (monkSeat == targetSeat) return this
        val (afterGoon, blocked) = checkAndApplyGoonVisit(monkSeat, targetSeat)
        if (blocked) return afterGoon
        return afterGoon.copy(
            protectedSeat = targetSeat,
            players = afterGoon.players.map { it.copy(protectedFromDemonTonight = it.seat == targetSeat) },
        )
    }

    fun applyButlerMaster(butlerSeat: Int, masterSeat: Int): ClocktowerGame {
        val (afterGoon, _) = checkAndApplyGoonVisit(butlerSeat, masterSeat)
        return afterGoon.copy(
            players = afterGoon.players.map {
                if (it.seat == butlerSeat && it.seat != masterSeat) it.copy(butlerMasterSeat = masterSeat) else it
            },
        )
    }

    fun applySailorDrink(
        sailorSeat: Int,
        targetSeat: Int,
        random: Random = Random.Default,
        explicitDrunkSeat: Int? = null,
    ): Pair<ClocktowerGame, Int?> {
        if (!isSoberAndHealthy(sailorSeat)) return this to null
        val (afterGoon, blocked) = checkAndApplyGoonVisit(sailorSeat, targetSeat)
        if (blocked) return afterGoon to sailorSeat
        val drunkSeat = explicitDrunkSeat?.takeIf { it == sailorSeat || it == targetSeat }
            ?: if (random.nextBoolean()) sailorSeat else targetSeat
        return afterGoon.copy(
            anomalizedTonightCount = afterGoon.anomalizedTonightCount + 1,
            players = afterGoon.players.map { if (it.seat == drunkSeat) it.copy(drunk = true) else it },
        ) to drunkSeat
    }

    fun applyInnkeeper(
        actorSeat: Int,
        targetA: Int,
        targetB: Int,
        random: Random = Random.Default,
        explicitDrunkSeat: Int? = null,
    ): ClocktowerGame {
        if (!isSoberAndHealthy(actorSeat)) return this
        val (g1, _) = checkAndApplyGoonVisit(actorSeat, targetA)
        val (g2, blocked) = g1.checkAndApplyGoonVisit(actorSeat, targetB)
        if (blocked) return g2
        val drunkSeat = explicitDrunkSeat?.takeIf { it == targetA || it == targetB }
            ?: listOf(targetA, targetB).random(random)
        return g2.copy(
            anomalizedTonightCount = g2.anomalizedTonightCount + 1,
            players = g2.players.map { p ->
                val protect = p.seat == targetA || p.seat == targetB
                val makeDrunk = p.seat == drunkSeat
                p.copy(
                    protectedTonight = p.protectedTonight || protect,
                    drunk = p.drunk || makeDrunk,
                )
            },
        )
    }

    fun applySweetheartDrunk(targetSeat: Int): ClocktowerGame = copy(
        sweetheartTriggeredSeat = targetSeat,
        players = players.map { if (it.seat == targetSeat) it.copy(drunk = true) else it },
    ).refreshPassiveAuras()

    fun applyCourtierDrunk(courtierSeat: Int, targetRole: ClocktowerRole): ClocktowerGame {
        val marked = copy(players = players.map { if (it.seat == courtierSeat) it.copy(abilityUsed = true) else it })
        if (!isSoberAndHealthy(courtierSeat)) return marked
        return marked.copy(
            anomalizedTonightCount = marked.anomalizedTonightCount +
                if (marked.players.any { it.alive && it.effectiveRole == targetRole }) 1 else 0,
            players = marked.players.map { p ->
                if (p.effectiveRole == targetRole) p.copy(drunk = true, drunkTurnsRemaining = 3) else p
            },
        )
    }

    fun applyExorcist(exorcistSeat: Int, targetSeat: Int): Pair<ClocktowerGame, Boolean> {
        val base = copy(exorcistLastTarget = targetSeat)
        if (!base.isSoberAndHealthy(exorcistSeat)) return base to false
        val (afterGoon, blocked) = base.checkAndApplyGoonVisit(exorcistSeat, targetSeat)
        if (blocked) return afterGoon to false
        val isHitDemon = afterGoon.findPlayer(targetSeat)?.let { it.trulyAlive && it.isDemon } == true
        return afterGoon.copy(
            exorcistTargetSeat = if (isHitDemon) targetSeat else null,
            anomalizedTonightCount = afterGoon.anomalizedTonightCount + if (isHitDemon) 1 else 0,
        ) to isHitDemon
    }

    fun applyDevilsAdvocate(daSeat: Int, targetSeat: Int): ClocktowerGame {
        val base = copy(devilAdvocateLastTarget = targetSeat)
        if (!base.isSoberAndHealthy(daSeat)) return base
        val (afterGoon, blocked) = base.checkAndApplyGoonVisit(daSeat, targetSeat)
        if (blocked) return afterGoon
        return afterGoon.copy(devilAdvocateProtectedSeat = targetSeat)
    }

    fun applyWitchCurse(witchSeat: Int, targetSeat: Int): ClocktowerGame {
        if (!isSoberAndHealthy(witchSeat) || aliveCount <= 3) return this
        val (afterGoon, blocked) = checkAndApplyGoonVisit(witchSeat, targetSeat)
        if (blocked) return afterGoon
        return afterGoon.copy(witchCursedSeat = targetSeat)
    }

    fun applyCerenovus(cereSeat: Int, targetSeat: Int, madRole: ClocktowerRole): ClocktowerGame {
        if (!isSoberAndHealthy(cereSeat)) return this
        val (afterGoon, blocked) = checkAndApplyGoonVisit(cereSeat, targetSeat)
        if (blocked) return afterGoon
        return afterGoon.copy(cerenovusTargetSeat = targetSeat, cerenovusMadRole = madRole)
    }

    fun applySnakeCharmer(scSeat: Int, targetSeat: Int): Pair<ClocktowerGame, Boolean> {
        if (!isSoberAndHealthy(scSeat)) return this to false
        val (afterGoon, blocked) = checkAndApplyGoonVisit(scSeat, targetSeat)
        if (blocked) return afterGoon to false
        val sc = afterGoon.player(scSeat)
        val target = afterGoon.findPlayer(targetSeat) ?: return afterGoon to false
        if (!target.trulyAlive || !target.isDemon) return afterGoon to false
        val demonRole = target.effectiveRole
        val updatedPlayers = afterGoon.players.map { p ->
            when (p.seat) {
                scSeat -> p.copy(
                    trueRole = demonRole,
                    effectiveRole = demonRole,
                    apparentRole = demonRole,
                    alignmentEvilOverride = true,
                )
                targetSeat -> p.copy(
                    trueRole = ClocktowerRole.SNAKE_CHARMER,
                    effectiveRole = ClocktowerRole.SNAKE_CHARMER,
                    apparentRole = ClocktowerRole.SNAKE_CHARMER,
                    alignmentEvilOverride = false,
                    poisoned = true,
                )
                else -> p
            }
        }
        return afterGoon.copy(
            players = updatedPlayers,
            anomalizedTonightCount = afterGoon.anomalizedTonightCount + 1,
        ).refreshPassiveAuras() to true
    }

    fun applyPhilosopher(philSeat: Int, chosenRole: ClocktowerRole): ClocktowerGame {
        val base = copy(players = players.map { if (it.seat == philSeat) it.copy(abilityUsed = true) else it })
        if (!base.isSoberAndHealthy(philSeat) || chosenRole.team != ClocktowerTeam.TOWNSFOLK && chosenRole.team != ClocktowerTeam.OUTSIDER) {
            return base
        }
        val inPlayHolder = base.players.firstOrNull { it.seat != philSeat && it.effectiveRole == chosenRole }
        return base.copy(
            players = base.players.map { p ->
                when {
                    p.seat == philSeat -> p.copy(
                        philosopherOriginalRole = ClocktowerRole.PHILOSOPHER,
                        effectiveRole = chosenRole,
                        apparentRole = chosenRole,
                    )
                    inPlayHolder != null && p.seat == inPlayHolder.seat -> p.copy(
                        drunk = true,
                        philosopherDrunkFromSeat = philSeat,
                    )
                    else -> p
                }
            },
        )
    }

    fun applyBarberSwap(seatA: Int, seatB: Int): ClocktowerGame {
        val a = findPlayer(seatA) ?: return copy(barberPending = false)
        val b = findPlayer(seatB) ?: return copy(barberPending = false)
        if (seatA == seatB) return copy(barberPending = false)
        val swapped = players.map { p ->
            when (p.seat) {
                seatA -> p.copy(
                    trueRole = b.trueRole,
                    effectiveRole = b.effectiveRole,
                    apparentRole = b.apparentRole,
                    alignmentEvilOverride = a.isEvil,
                )
                seatB -> p.copy(
                    trueRole = a.trueRole,
                    effectiveRole = a.effectiveRole,
                    apparentRole = a.apparentRole,
                    alignmentEvilOverride = b.isEvil,
                )
                else -> p
            }
        }
        return copy(players = swapped, barberPending = false).refreshPassiveAuras()
    }

    /** 麻脸巫婆将目标变为指定剧本内角色（官方规则：仅变更角色，保留目标原阵营）。 */
    fun applyPitHagChange(pitHagSeat: Int, targetSeat: Int, newRole: ClocktowerRole): Pair<ClocktowerGame, Boolean> {
        val (afterGoon, blocked) = checkAndApplyGoonVisit(pitHagSeat, targetSeat)
        if (blocked) return afterGoon to false
        if (!afterGoon.isSoberAndHealthy(pitHagSeat)) return afterGoon to false
        if (afterGoon.players.any { it.effectiveRole == newRole }) return afterGoon to false
        val target = afterGoon.findPlayer(targetSeat) ?: return afterGoon to false
        val changed = afterGoon.copy(
            anomalizedTonightCount = afterGoon.anomalizedTonightCount + 1,
            players = afterGoon.players.map { p ->
                if (p.seat == targetSeat) {
                    p.copy(
                        trueRole = newRole,
                        effectiveRole = newRole,
                        apparentRole = newRole,
                        alignmentEvilOverride = target.isEvil,
                        abilityUsed = false,
                        slayerUsed = false,
                        virginUsed = false,
                        foolUsed = false,
                        zombuulPseudoDead = false,
                        philosopherOriginalRole = null,
                    )
                } else p
            },
        ).refreshPassiveAuras()
        return changed to true
    }

    /** 月之子得知自己死亡后，公开指定一名存活玩家。 */
    fun applyMoonchildPick(moonchildSeat: Int, targetSeat: Int): ClocktowerGame {
        val sober = isSoberAndHealthy(moonchildSeat)
        return copy(
            players = players.map { if (it.seat == moonchildSeat) it.copy(abilityUsed = true) else it },
            moonchildTargetSeat = if (sober) targetSeat else null,
            publicHistory = publicHistory + "$moonchildSeat 号触发【月之子】，公开指定了 $targetSeat 号！",
        )
    }

    /** 夜晚结算月之子指定目标：若对方仍存活且判定为善良，则当晚死亡。 */
    fun resolveMoonchildNightKill(
        random: Random = Random.Default,
        deferSweetheartDrunk: Boolean = false,
    ): ClocktowerNightKillOutcome {
        val targetSeat = moonchildTargetSeat ?: return ClocktowerNightKillOutcome(this)
        val cleared = copy(moonchildTargetSeat = null)
        val target = cleared.findPlayer(targetSeat)
        if (target == null || !target.trulyAlive) return ClocktowerNightKillOutcome(cleared)
        if (cleared.registersAsEvil(targetSeat, allowMisregistration = true, random = random)) {
            return ClocktowerNightKillOutcome(cleared)
        }
        return cleared.resolveSingleNightKill(
            targetSeat = targetSeat,
            killerSeat = null,
            byDemon = false,
            ignoreProtection = false,
            random = random,
            deferSweetheartDrunk = deferSweetheartDrunk,
        )
    }

    /** 说书人因【畸形秀演员】或【洗脑师】违背「疯狂」规则，将指定玩家当场处决。 */
    fun applyStorytellerMadnessExecution(
        targetSeat: Int,
        reasonTag: String,
        random: Random = Random.Default,
        deferSweetheartDrunk: Boolean = false,
    ): ClocktowerGame {
        val target = findPlayer(targetSeat) ?: return this
        if (!target.alive) return this
        val afterExec = copy(
            onTheBlockSeat = targetSeat,
            onTheBlockVotes = requiredVotesToExecute,
            executedToday = false,
        ).settleDuskAndAdvanceNight(random = random, deferSweetheartDrunk = deferSweetheartDrunk)
        // 如果结算已直接结束游戏，保留结束状态；若推进了夜晚则仍允许当天剩余收尾（还原 day/phase? No: in official SnV madness execution counts as day's execution and moves to dusk/night! Or mark publicHistory clearly）
        return afterExec.copy(
            publicHistory = afterExec.publicHistory + "【说书人疯狂处决 · $reasonTag】$targetSeat 号违背疯狂限制，被说书人当场处决。",
        )
    }

    fun applyProfessorRevive(profSeat: Int, targetSeat: Int): Pair<ClocktowerGame, Boolean> {
        val base = copy(players = players.map { if (it.seat == profSeat) it.copy(abilityUsed = true) else it })
        if (!base.isSoberAndHealthy(profSeat)) return base to false
        val target = base.findPlayer(targetSeat) ?: return base to false
        if (target.alive || target.trueRole.team != ClocktowerTeam.TOWNSFOLK) return base to false
        return base.copy(
            players = base.players.map { if (it.seat == targetSeat) it.copy(alive = true) else it },
        ).refreshPassiveAuras() to true
    }

    fun appendStoryHint(seat: Int, hint: String): ClocktowerGame {
        val prev = storyHints[seat].orEmpty()
        return copy(storyHints = storyHints + (seat to (prev + hint)))
    }

    /**
     * 为首夜/每夜/白天信息角色计算说书人发给该玩家的密信。
     * 清醒健康且无【涡流】影响时给严格真实信息；醉酒/中毒/涡流时给误导虚假信息。
     */
    fun computeNightInfo(
        seat: Int,
        targetA: Int? = null,
        targetB: Int? = null,
        guessedRole: ClocktowerRole? = null,
        random: Random = Random.Default,
    ): String {
        val me = player(seat)
        val actingRole = me.apparentRole
        val vortoxForcedFalse = me.effectiveRole.team == ClocktowerTeam.TOWNSFOLK && hasActiveVortox()
        val sober = isSoberAndHealthy(seat) && !vortoxForcedFalse
        val others = players.filter { it.seat != seat }
        val scriptPool = ClocktowerSetupRules.rolesFor(script)

        return when (actingRole) {
            ClocktowerRole.WASHERWOMAN -> {
                val townsfolk = others.filter {
                    it.effectiveRole.team == ClocktowerTeam.TOWNSFOLK ||
                        (it.effectiveRole == ClocktowerRole.SPY && !it.poisoned && random.nextFloat() < 0.5f)
                }
                val tfPool = scriptPool.filter { it.team == ClocktowerTeam.TOWNSFOLK }
                if (sober && townsfolk.isNotEmpty()) {
                    val real = townsfolk.random(random)
                    val decoy = (others - real).randomOrNull(random) ?: real
                    val pair = listOf(real.seat, decoy.seat).sorted()
                    val shownRole = if (real.effectiveRole.team == ClocktowerTeam.TOWNSFOLK) {
                        real.effectiveRole
                    } else {
                        tfPool.random(random)
                    }
                    "【首夜信息·洗衣妇】${pair.joinToString(" 号、")} 号之中，有一位是【${shownRole.zhName}】。"
                } else {
                    val pair = others.shuffled(random).take(2).map { it.seat }.sorted()
                    val fakeRole = tfPool.random(random)
                    "【首夜信息·洗衣妇】${pair.joinToString(" 号、")} 号之中，有一位是【${fakeRole.zhName}】。"
                }
            }

            ClocktowerRole.LIBRARIAN -> {
                val outsiders = others.filter {
                    it.trueRole.team == ClocktowerTeam.OUTSIDER ||
                        (it.effectiveRole == ClocktowerRole.SPY && !it.poisoned && random.nextFloat() < 0.5f)
                }
                val outPool = scriptPool.filter { it.team == ClocktowerTeam.OUTSIDER }
                if (sober) {
                    if (outsiders.isEmpty()) {
                        "【首夜信息·图书管理员】本局场上没有任何外来者。"
                    } else {
                        val real = outsiders.random(random)
                        val decoy = (others - real).randomOrNull(random) ?: real
                        val pair = listOf(real.seat, decoy.seat).sorted()
                        val shownRole = if (real.trueRole.team == ClocktowerTeam.OUTSIDER) {
                            real.trueRole
                        } else {
                            outPool.random(random)
                        }
                        "【首夜信息·图书管理员】${pair.joinToString(" 号、")} 号之中，有一位是【${shownRole.zhName}】。"
                    }
                } else {
                    if (random.nextBoolean() || others.size < 2) {
                        "【首夜信息·图书管理员】本局场上没有任何外来者。"
                    } else {
                        val pair = others.shuffled(random).take(2).map { it.seat }.sorted()
                        val fakeRole = outPool.random(random)
                        "【首夜信息·图书管理员】${pair.joinToString(" 号、")} 号之中，有一位是【${fakeRole.zhName}】。"
                    }
                }
            }

            ClocktowerRole.INVESTIGATOR -> {
                val minions = others.filter {
                    it.effectiveRole.team == ClocktowerTeam.MINION ||
                        (it.effectiveRole == ClocktowerRole.RECLUSE && isSoberAndHealthy(it.seat) && random.nextFloat() < 0.5f)
                }
                val minionPool = scriptPool.filter { it.team == ClocktowerTeam.MINION }
                if (sober && minions.isNotEmpty()) {
                    val real = minions.random(random)
                    val decoy = (others - real).randomOrNull(random) ?: real
                    val pair = listOf(real.seat, decoy.seat).sorted()
                    val shownRole = if (real.effectiveRole.team == ClocktowerTeam.MINION) {
                        real.effectiveRole
                    } else {
                        minionPool.random(random)
                    }
                    "【首夜信息·调查员】${pair.joinToString(" 号、")} 号之中，有一位是【${shownRole.zhName}】。"
                } else {
                    val pair = others.shuffled(random).take(2).map { it.seat }.sorted()
                    val fakeRole = minionPool.random(random)
                    "【首夜信息·调查员】${pair.joinToString(" 号、")} 号之中，有一位是【${fakeRole.zhName}】。"
                }
            }

            ClocktowerRole.CHEF -> {
                val sorted = players.sortedBy { it.seat }
                val evilFlags = sorted.map { registersAsEvil(it.seat, allowMisregistration = true, random = random) }
                val pairs = sorted.indices.count { i ->
                    evilFlags[i] && evilFlags[(i + 1) % sorted.size]
                }
                val reported = if (sober) pairs else ((pairs + listOf(1, -1).random(random)).coerceIn(0, 2))
                "【首夜信息·厨师】场上相邻就座的邪恶玩家共有 $reported 对。"
            }

            ClocktowerRole.EMPATH -> {
                val (prev, next) = aliveNeighborsOf(seat)
                val trueEvilNeighbors = listOfNotNull(prev, next).distinctBy { it.seat }
                    .count { registersAsEvil(it.seat, allowMisregistration = true, random = random) }
                val reported = if (sober) trueEvilNeighbors else listOf(0, 1, 2).filter { it != trueEvilNeighbors }.random(random)
                "【第 $day 夜·共情者】你存活的两名邻座（${prev?.seat ?: "?"} 号、${next?.seat ?: "?"} 号）中，有 $reported 人是邪恶阵营。"
            }

            ClocktowerRole.FORTUNE_TELLER -> {
                val a = targetA ?: others.first().seat
                val b = targetB ?: others.last().seat
                val hit = if (sober) {
                    listOf(a, b).any { t ->
                        val tp = findPlayer(t)
                        tp != null && (
                            tp.isDemon ||
                                t == redHerringSeat ||
                                (tp.trueRole == ClocktowerRole.RECLUSE && !tp.poisoned && random.nextFloat() < 0.5f)
                            )
                    }
                } else {
                    random.nextBoolean()
                }
                "【第 $day 夜·占卜师】你查验了 $a 号与 $b 号，结果：${if (hit) "存在恶魔信号（是）" else "未检测到恶魔（否）"}。"
            }

            ClocktowerRole.UNDERTAKER -> {
                val exSeat = lastExecutedSeat ?: return ""
                val exPlayer = findPlayer(exSeat) ?: return ""
                val actualRole = exPlayer.philosopherOriginalRole ?: exPlayer.effectiveRole
                val roleShown = if (sober) {
                    if (exPlayer.effectiveRole == ClocktowerRole.SPY && isSoberAndHealthy(exPlayer.seat) && random.nextFloat() < 0.5f) {
                        scriptPool.filter { !it.team.isEvil }.random(random)
                    } else {
                        actualRole
                    }
                } else {
                    scriptPool.filter { it != actualRole }.random(random)
                }
                "【第 $day 夜·送葬者】今日被处决的 $exSeat 号真实身份是【${roleShown.zhName}】。"
            }

            ClocktowerRole.RAVENKEEPER -> {
                val inspected = targetA ?: others.random(random).seat
                val tp = player(inspected)
                val shown = if (sober) {
                    tp.effectiveRole
                } else {
                    scriptPool.filter { it != tp.effectiveRole }.random(random)
                }
                "【守鸦人遗讯】你查验了 $inspected 号，得知他的角色是【${shown.zhName}】。"
            }

            ClocktowerRole.SPY -> {
                val grimoire = players.joinToString("；") { p ->
                    val status = buildList {
                        if (!p.alive) add("已死亡")
                        if (p.poisoned || p.poisonedUntilEnd) add("中毒")
                        if (p.drunk || p.trueRole == ClocktowerRole.DRUNK) add("醉酒(${p.apparentRole.zhName})")
                    }.joinToString("/")
                    val tag = if (status.isNotEmpty()) "[$status]" else ""
                    "${p.seat}号=${p.effectiveRole.zhName}$tag"
                }
                "【第 $day 夜·间谍魔典】$grimoire"
            }

            // --- 《黯月初升 / Bad Moon Rising》信息角色 ---
            ClocktowerRole.GRANDMOTHER -> {
                val childSeat = grandmotherChildSeat ?: others.filter { !it.isEvil }.randomOrNull(random)?.seat ?: others.first().seat
                val cp = player(childSeat)
                val shownRole = if (sober) {
                    cp.trueRole
                } else {
                    scriptPool.filter { !it.team.isEvil && it != cp.trueRole }.randomOrNull(random) ?: cp.trueRole
                }
                "【首夜信息·祖母】你的孙子是 $childSeat 号「${cp.name}」，他的真实角色是【${shownRole.zhName}】。"
            }

            ClocktowerRole.CHAMBERMAID -> {
                val a = targetA ?: others.first().seat
                val b = targetB ?: others.last().seat
                val woken = listOf(a, b).count { findPlayer(it)?.registeredWokeTonight == true }
                val reported = if (sober) woken else listOf(0, 1, 2).filter { it != woken }.random(random)
                "【第 $day 夜·侍女】你探查了 $a 号与 $b 号，今晚共有 $reported 人因自身能力醒来。"
            }

            ClocktowerRole.GODFATHER -> {
                val outsiders = players.filter { it.trueRole.team == ClocktowerTeam.OUTSIDER }
                if (outsiders.isEmpty()) {
                    "【首夜·教父密信】本局场上没有任何外来者。"
                } else {
                    "【首夜·教父密信】本局在场的外来者身份包括：${outsiders.joinToString("、") { "【${it.trueRole.zhName}】" }}。"
                }
            }

            // --- 《梦陨春宵 / Sects & Violets》信息角色 ---
            ClocktowerRole.CLOCKMAKER -> {
                val sorted = players.sortedBy { it.seat }
                val demonIdx = sorted.indexOfFirst { it.isDemon }.takeIf { it >= 0 } ?: 0
                val minDist = sorted.indices
                    .filter { sorted[it].effectiveRole.team == ClocktowerTeam.MINION }
                    .minOfOrNull { mIdx ->
                        val cw = (mIdx - demonIdx + sorted.size) % sorted.size
                        val ccw = (demonIdx - mIdx + sorted.size) % sorted.size
                        minOf(cw, ccw)
                    } ?: 1
                val reported = if (sober) minDist else ((minDist + listOf(1, -1).random(random)).coerceIn(1, sorted.size / 2))
                "【首夜信息·钟表匠】恶魔与距离他最近的爪牙之间相隔 $reported 步座位。"
            }

            ClocktowerRole.DREAMER -> {
                val t = targetA ?: others.random(random).seat
                val tp = player(t)
                val goodPool = scriptPool.filter { !it.team.isEvil }
                val evilPool = scriptPool.filter { it.team.isEvil }
                val (goodShow, evilShow) = if (sober) {
                    if (!tp.isEvil) {
                        val realGood = if (tp.trueRole in goodPool) tp.trueRole else goodPool.random(random)
                        realGood to evilPool.random(random)
                    } else {
                        val realEvil = if (tp.effectiveRole in evilPool) tp.effectiveRole else evilPool.random(random)
                        goodPool.random(random) to realEvil
                    }
                } else {
                    goodPool.filter { it != tp.effectiveRole && it != tp.trueRole }.random(random) to
                        evilPool.filter { it != tp.effectiveRole }.random(random)
                }
                "【第 $day 夜·筑梦师】你窥见 $t 号「${tp.name}」的身份幻影：【${goodShow.zhName}】或【${evilShow.zhName}】。"
            }

            ClocktowerRole.MATHEMATICIAN -> {
                val actual = anomalizedTonightCount
                val reported = if (sober) actual else ((actual + listOf(1, 2).random(random)).coerceAtLeast(0))
                "【第 $day 夜·数学家】昨日黎明至今共有 $reported 名玩家的能力因他人能力干扰而运行异常。"
            }

            ClocktowerRole.FLOWERGIRL -> {
                val voted = if (sober) demonVotedToday else !demonVotedToday
                "【第 $day 夜·卖花女】今天白天的处决投票中，${if (voted) "有恶魔投出了赞成票" else "没有任何恶魔投过赞成票"}。"
            }

            ClocktowerRole.TOWN_CRIER -> {
                val nom = if (sober) minionNominatedToday else !minionNominatedToday
                "【第 $day 夜·城镇公告员】今天白天的提名阶段中，${if (nom) "有爪牙主动发起过提名" else "没有爪牙发起过提名"}。"
            }

            ClocktowerRole.ORACLE -> {
                val evilDead = players.count { !it.alive && registersAsEvil(it.seat, allowMisregistration = true, random = random) }
                val reported = if (sober) evilDead else ((evilDead + 1).coerceAtMost(players.count { !it.alive }.coerceAtLeast(1)))
                "【第 $day 夜·神谕者】目前已死亡的玩家之中，共有 $reported 人是邪恶阵营。"
            }

            ClocktowerRole.SEAMSTRESS -> {
                val a = targetA ?: others.first().seat
                val b = targetB ?: others.last().seat
                val same = registersAsEvil(a, true, random) == registersAsEvil(b, true, random)
                val reported = if (sober) same else !same
                "【夜讯·女裁缝】你比对了 $a 号与 $b 号，他们${if (reported) "属于同一阵营" else "分属不同阵营"}。"
            }

            ClocktowerRole.JUGGLER -> {
                val actual = jugglerCorrectCount ?: 0
                val reported = if (sober) actual else ((actual + 1).coerceAtMost(5))
                "【第 $day 夜·杂耍艺人】你首个白天公开猜测的身份命中了 $reported 个。"
            }

            ClocktowerRole.SAGE -> {
                val demon = players.firstOrNull { it.trulyAlive && it.isDemon }
                val decoy = (others.filter { it.seat != demon?.seat }).randomOrNull(random)
                val pair = if (sober && demon != null && decoy != null) {
                    listOf(demon.seat, decoy.seat).sorted()
                } else {
                    others.shuffled(random).take(2).map { it.seat }.sorted()
                }
                "【贤者遗讯】${pair.joinToString(" 号、")} 号之中，有一人是昨晚击杀你的恶魔。"
            }

            ClocktowerRole.SAVANT -> {
                val evilAlive = players.count { it.alive && it.isEvil }
                val evilSeats = players.filter { it.isEvil }.map { it.seat }
                val trueFact = "场上目前共有 $evilAlive 名邪恶玩家处于存活状态"
                val wrongNum = (evilAlive + 1).coerceAtMost(players.size)
                val falseFact = "场上目前共有 $wrongNum 名邪恶玩家处于存活状态（或 ${evilSeats.firstOrNull() ?: 1} 号是镇民）"
                val pair = if (random.nextBoolean()) listOf(trueFact, falseFact) else listOf(falseFact, trueFact)
                if (sober) {
                    "【第 $day 天·博学者】两条情报（一真一假）：1) ${pair[0]}；2) ${pair[1]}。"
                } else {
                    "【第 $day 天·博学者】两条情报（已受扰）：1) $falseFact；2) 场上所有存活外来者总数高于镇民。"
                }
            }

            else -> ""
        }
    }

    /** 茶艺师免死检查：若茶艺师存活且清醒健康，且其存活的左右邻座均为善良，则该座位免死。 */
    private fun isProtectedByTeaLady(targetSeat: Int): Boolean {
        val teaLady = players.firstOrNull {
            it.alive && it.effectiveRole == ClocktowerRole.TEA_LADY && isSoberAndHealthy(it.seat)
        } ?: return false
        val (prev, next) = aliveNeighborsOf(teaLady.seat)
        if (prev == null || next == null) return false
        if (prev.isEvil || next.isEvil) return false
        return targetSeat == prev.seat || targetSeat == next.seat
    }

    /** 兼容旧接口：单目标恶魔击杀。 */
    fun resolveImpKill(targetSeat: Int, random: Random = Random.Default): ClocktowerNightKillOutcome =
        resolveDemonNightKills(listOf(targetSeat), random)

    /** 统一夜间恶魔击杀结算（覆盖小恶魔/僵怖/普卡/沙巴洛斯/珀/方古/亡骨魔/诺-达鲺/涡流）。 */
    fun resolveDemonNightKills(
        targets: List<Int>,
        random: Random = Random.Default,
        mayorBounceTargetOverride: Map<Int, Int?> = emptyMap(),
        deferSweetheartDrunk: Boolean = false,
    ): ClocktowerNightKillOutcome {
        val demon = players.firstOrNull { it.trulyAlive && it.isDemon }
            ?: return ClocktowerNightKillOutcome(this)

        // 若被驱魔人命中或恶魔醉酒/中毒，今晚恶魔无法杀人
        if (exorcistTargetSeat == demon.seat || !isSoberAndHealthy(demon.seat)) {
            return ClocktowerNightKillOutcome(this)
        }

        // 小恶魔自杀传位给存活爪牙
        if (demon.effectiveRole == ClocktowerRole.IMP && targets.size == 1 && targets.first() == demon.seat) {
            val aliveMinions = players.filter { it.alive && it.effectiveRole.team == ClocktowerTeam.MINION }
            if (aliveMinions.isEmpty()) {
                val updatedPlayers = players.map { if (it.seat == demon.seat) it.copy(alive = false) else it }
                val nextGame = copy(
                    players = updatedPlayers,
                    phase = ClocktowerPhase.FINISHED,
                    winner = ClocktowerWinner.GOOD,
                    winReason = "${demon.seat} 号小恶魔夜间自杀且场上已无存活爪牙，善良阵营获胜",
                )
                return ClocktowerNightKillOutcome(nextGame, diedSeat = demon.seat, diedSeats = listOf(demon.seat))
            }
            val successor = aliveMinions.firstOrNull { it.effectiveRole == ClocktowerRole.SCARLET_WOMAN }
                ?: aliveMinions.random(random)
            val updatedPlayers = players.map {
                when (it.seat) {
                    demon.seat -> it.copy(alive = false)
                    successor.seat -> it.copy(effectiveRole = ClocktowerRole.IMP, apparentRole = ClocktowerRole.IMP)
                    else -> it
                }
            }
            val nextGame = copy(players = updatedPlayers).appendStoryHint(
                successor.seat,
                "【紧急密信】${demon.seat} 号小恶魔夜间自杀，你已继承成为新的【小恶魔】！",
            )
            return ClocktowerNightKillOutcome(
                game = nextGame,
                diedSeat = demon.seat,
                diedSeats = listOf(demon.seat),
                impPassSeat = successor.seat,
            )
        }

        var current = this
        val diedSeats = mutableListOf<Int>()
        var rkTrigger: Int? = null
        var sageTrigger: Int? = null
        var fangGuJump: Int? = null

        for (t in targets) {
            if (current.isFinished) break
            val res = current.resolveSingleNightKill(
                targetSeat = t,
                killerSeat = demon.seat,
                byDemon = true,
                ignoreProtection = false,
                random = random,
                mayorBounceTargetOverride = mayorBounceTargetOverride,
                deferSweetheartDrunk = deferSweetheartDrunk,
            )
            current = res.game
            diedSeats += res.diedSeats
            if (rkTrigger == null) rkTrigger = res.ravenkeeperTriggerSeat
            if (sageTrigger == null) sageTrigger = res.sageTriggerSeat
            if (fangGuJump == null) fangGuJump = res.fangGuJumpSeat
        }

        return ClocktowerNightKillOutcome(
            game = current,
            diedSeat = diedSeats.firstOrNull(),
            diedSeats = diedSeats.distinct(),
            ravenkeeperTriggerSeat = rkTrigger,
            sageTriggerSeat = sageTrigger,
            fangGuJumpSeat = fangGuJump,
        )
    }

    /** 统一单目标夜间死亡结算（恶魔、刺客、教父、造谣者、修补匠、赌徒、月之子）。 */
    fun resolveSingleNightKill(
        targetSeat: Int,
        killerSeat: Int? = null,
        byDemon: Boolean = false,
        ignoreProtection: Boolean = false,
        random: Random = Random.Default,
        mayorBounceTargetOverride: Map<Int, Int?> = emptyMap(),
        deferSweetheartDrunk: Boolean = false,
    ): ClocktowerNightKillOutcome {
        if (isFinished) return ClocktowerNightKillOutcome(this)

        // 莽夫判定（如果带技能的杀手首次指到莽夫）
        var current = this
        if (killerSeat != null) {
            val killer = findPlayer(killerSeat)
            val (afterGoon, blocked) = checkAndApplyGoonVisit(killerSeat, targetSeat)
            if (blocked) return ClocktowerNightKillOutcome(afterGoon)
            if (killer == null) return ClocktowerNightKillOutcome(current)
            current = afterGoon
        }

        val initialTarget = current.findPlayer(targetSeat) ?: return ClocktowerNightKillOutcome(current)
        if (!initialTarget.trulyAlive) return ClocktowerNightKillOutcome(current)

        // 市长夜间转移（仅恶魔击杀时）
        var actualTarget = initialTarget
        if (byDemon &&
            !ignoreProtection &&
            initialTarget.effectiveRole == ClocktowerRole.MAYOR &&
            current.isSoberAndHealthy(initialTarget.seat) &&
            !initialTarget.protectedTonight &&
            !initialTarget.protectedFromDemonTonight
        ) {
            if (initialTarget.seat in mayorBounceTargetOverride) {
                val chosenSeat = mayorBounceTargetOverride[initialTarget.seat]
                if (chosenSeat != null) {
                    current.findPlayer(chosenSeat)
                        ?.takeIf { it.alive && it.seat != initialTarget.seat }
                        ?.let { actualTarget = it }
                }
            } else if (random.nextFloat() < 0.75f) {
                val bounceCandidates = current.alivePlayers.filter { it.seat != initialTarget.seat && !it.isDemon }
                if (bounceCandidates.isNotEmpty()) {
                    actualTarget = bounceCandidates.random(random)
                }
            }
        }

        // 免死与保护检查（刺客无视一切保护；僧侣与士兵仅防御恶魔击杀；旅店老板保护免于当晚一切常规夜死）
        if (!ignoreProtection) {
            val sailorImmunity = actualTarget.effectiveRole == ClocktowerRole.SAILOR && current.isSoberAndHealthy(actualTarget.seat)
            val soldierImmunity = byDemon && actualTarget.effectiveRole == ClocktowerRole.SOLDIER && current.isSoberAndHealthy(actualTarget.seat)
            val monkImmunity = byDemon && actualTarget.protectedFromDemonTonight
            val teaLadyImmunity = current.isProtectedByTeaLady(actualTarget.seat)
            if (actualTarget.protectedTonight || monkImmunity || soldierImmunity || sailorImmunity || teaLadyImmunity) {
                return ClocktowerNightKillOutcome(current)
            }
            if (actualTarget.effectiveRole == ClocktowerRole.FOOL && !actualTarget.foolUsed && current.isSoberAndHealthy(actualTarget.seat)) {
                val foolSpent = current.copy(
                    players = current.players.map { if (it.seat == actualTarget.seat) it.copy(foolUsed = true) else it },
                )
                return ClocktowerNightKillOutcome(foolSpent)
            }
        }

        // 方古首次击杀外来者：改为该外来者变成邪恶方古，原方古死亡
        val demonActor = killerSeat?.let { current.findPlayer(it) }
        if (byDemon &&
            demonActor != null &&
            demonActor.effectiveRole == ClocktowerRole.FANG_GU &&
            actualTarget.trueRole.team == ClocktowerTeam.OUTSIDER &&
            !demonActor.abilityUsed
        ) {
            val jumpedPlayers = current.players.map { p ->
                when (p.seat) {
                    demonActor.seat -> p.copy(alive = false, abilityUsed = true)
                    actualTarget.seat -> p.copy(
                        trueRole = ClocktowerRole.FANG_GU,
                        effectiveRole = ClocktowerRole.FANG_GU,
                        apparentRole = ClocktowerRole.FANG_GU,
                        alignmentEvilOverride = true,
                        abilityUsed = true,
                    )
                    else -> p
                }
            }
            val afterJump = current.copy(players = jumpedPlayers).refreshPassiveAuras()
                .appendStoryHint(actualTarget.seat, "【紧急密信】你被【方古】选为新宿主，你已转为邪恶阵营并成为新的【方古】！")
            return ClocktowerNightKillOutcome(
                game = afterJump,
                diedSeat = demonActor.seat,
                diedSeats = listOf(demonActor.seat),
                fangGuJumpSeat = actualTarget.seat,
            )
        }

        // 僵怖首次死亡假死处理
        if (actualTarget.effectiveRole == ClocktowerRole.ZOMBUUL && !actualTarget.zombuulPseudoDead) {
            val zGame = current.copy(
                players = current.players.map {
                    if (it.seat == actualTarget.seat) it.copy(alive = false, zombuulPseudoDead = true) else it
                },
            )
            return ClocktowerNightKillOutcome(
                game = zGame,
                diedSeat = actualTarget.seat,
                diedSeats = listOf(actualTarget.seat),
            )
        }

        // 亡骨魔击杀爪牙时，保留爪牙死后能力
        val vigorRetain = byDemon &&
            demonActor?.effectiveRole == ClocktowerRole.VIGORMORTIS &&
            actualTarget.effectiveRole.team == ClocktowerTeam.MINION

        val poisonerDied = actualTarget.effectiveRole == ClocktowerRole.POISONER && !vigorRetain
        val diedSeats = mutableListOf(actualTarget.seat)

        // 祖母连带死亡：若孙子被恶魔杀死且祖母存活清醒，祖母一同死亡
        val grandMotherSeat = if (byDemon && actualTarget.seat == current.grandmotherChildSeat) {
            current.players.firstOrNull {
                it.alive && it.effectiveRole == ClocktowerRole.GRANDMOTHER && current.isSoberAndHealthy(it.seat)
            }?.seat
        } else null
        if (grandMotherSeat != null && grandMotherSeat !in diedSeats) {
            diedSeats += grandMotherSeat
        }

        // 心上人死亡触发场上一名玩家醉酒
        var newSweetheartDrunkSeat = current.sweetheartTriggeredSeat
        if (!deferSweetheartDrunk && actualTarget.trueRole == ClocktowerRole.SWEETHEART && newSweetheartDrunkSeat == null) {
            newSweetheartDrunkSeat = current.alivePlayers
                .filter { it.seat !in diedSeats }
                .randomOrNull(random)?.seat
        }

        val updatedPlayers = current.players.map { p ->
            val nextAlive = if (p.seat in diedSeats) false else p.alive
            val nextPseudo = if (p.seat in diedSeats) false else p.zombuulPseudoDead
            val nextPoisoned = if (poisonerDied) false else p.poisoned
            val nextDrunk = p.drunk || (p.seat == newSweetheartDrunkSeat)
            val nextRetained = p.vigormortisRetained || (p.seat == actualTarget.seat && vigorRetain)
            p.copy(
                alive = nextAlive,
                zombuulPseudoDead = nextPseudo,
                poisoned = nextPoisoned,
                drunk = nextDrunk,
                vigormortisRetained = nextRetained,
            )
        }

        val rkTrigger = actualTarget.seat.takeIf {
            actualTarget.apparentRole == ClocktowerRole.RAVENKEEPER &&
                (poisonerDied || current.isSoberAndHealthy(actualTarget.seat))
        }
        val sageTrigger = actualTarget.seat.takeIf {
            byDemon && actualTarget.apparentRole == ClocktowerRole.SAGE && current.isSoberAndHealthy(actualTarget.seat)
        }
        val barberTrigger = current.barberPending || (actualTarget.trueRole == ClocktowerRole.BARBER)

        val afterKill = current.copy(
            players = updatedPlayers,
            poisonedSeat = if (poisonerDied) null else current.poisonedSeat,
            barberPending = barberTrigger,
            sweetheartTriggeredSeat = newSweetheartDrunkSeat,
        ).refreshPassiveAuras().checkEndAfterDeath(diedSeat = actualTarget.seat)

        return ClocktowerNightKillOutcome(
            game = afterKill,
            diedSeat = actualTarget.seat,
            diedSeats = diedSeats,
            ravenkeeperTriggerSeat = rkTrigger,
            sageTriggerSeat = sageTrigger,
        )
    }

    /** 结算白天开始（清空今日处决/提名/投票统计标记）。 */
    fun enterDawn(nightDeathSeat: Int?): ClocktowerGame =
        enterDawn(listOfNotNull(nightDeathSeat))

    fun enterDawn(nightDeaths: List<Int>): ClocktowerGame {
        if (isFinished) return this
        val distinctDeaths = nightDeaths.distinct().sorted()
        val announcement = if (distinctDeaths.isNotEmpty()) {
            "第 $day 天黎明到来：昨夜 ${distinctDeaths.joinToString("、")} 号玩家倒下了。"
        } else {
            "第 $day 天黎明到来：昨夜是个平安夜，无人倒下。"
        }
        val base = copy(
            phase = ClocktowerPhase.DAY_WHISPER,
            onTheBlockSeat = null,
            onTheBlockVotes = 0,
            executedToday = false,
            lastExecutedSeat = null,
            lastExecutedRole = null,
            nominatorsToday = emptySet(),
            nomineesToday = emptySet(),
            whisperPairsToday = emptyList(),
            whisperRoomsToday = emptyList(),
            outsiderDiedToday = false,
            nobodyDiedToday = true,
            demonVotedToday = false,
            minionNominatedToday = false,
            gossipStatementToday = null,
            gossipSpeakerSeatToday = null,
            nightProgressStep = 0,
            nightCompletedKeys = emptySet(),
            pendingNightDeaths = emptyList(),
            pendingRavenkeeperSeat = null,
            pendingSageSeat = null,
            whisperCheckpoint = null,
            publicPendingMentionsToday = emptyList(),
            dayPublicDiscussionDone = false,
            dayPublicCompletedActions = emptySet(),
            activeVote = null,
            duskSettledDay = null,
            publicHistory = publicHistory + announcement,
        )
        return base.checkImmediateEnd()
    }

    /** 猎手白天开枪。 */
    fun applySlayerShot(slayerSeat: Int, targetSeat: Int, random: Random = Random.Default): ClocktowerSlayerOutcome {
        val target = player(targetSeat)
        val markedPlayers = players.map {
            if (it.seat == slayerSeat) it.copy(slayerUsed = true, abilityUsed = true) else it
        }
        val sober = isSoberAndHealthy(slayerSeat)
        val isHit = sober && target.trulyAlive && (
            target.isDemon ||
                (target.effectiveRole == ClocktowerRole.RECLUSE && isSoberAndHealthy(target.seat) && random.nextFloat() < 0.5f)
            )
        if (!isHit) {
            val g = copy(
                players = markedPlayers,
                publicHistory = publicHistory + "$slayerSeat 号发动「猎手」技能指定 $targetSeat 号，但什么也没有发生。",
            )
            return ClocktowerSlayerOutcome(g, shotSeat = targetSeat, targetDied = false)
        }

        val aliveBefore = aliveCount
        val afterShot = markedPlayers.map {
            if (it.seat == targetSeat) it.copy(alive = false, zombuulPseudoDead = false) else it
        }
        val sw = afterShot.firstOrNull {
            it.alive && it.effectiveRole == ClocktowerRole.SCARLET_WOMAN && !it.isDrunkOrPoisoned
        }
        val demonRole = target.effectiveRole
        val baseGame = copy(
            players = afterShot,
            nobodyDiedToday = false,
            outsiderDiedToday = outsiderDiedToday || target.trueRole.team == ClocktowerTeam.OUTSIDER,
            publicHistory = publicHistory + "$slayerSeat 号发动「猎手」技能击中了 $targetSeat 号！$targetSeat 号当场死亡。",
        )
        if (target.isDemon && aliveBefore >= 5 && sw != null) {
            val promoted = baseGame.players.map {
                if (it.seat == sw.seat) it.copy(effectiveRole = demonRole, apparentRole = demonRole) else it
            }
            val next = baseGame.copy(players = promoted).refreshPassiveAuras().appendStoryHint(
                sw.seat,
                "【紧急密信】原恶魔白天被猎手射杀，因为存活人数不少于 5 人，你已继承成为新的【${demonRole.zhName}】！",
            )
            return ClocktowerSlayerOutcome(next, shotSeat = targetSeat, targetDied = true, scarletSuccessionSeat = sw.seat)
        }
        val ended = baseGame.checkEndAfterDeath(targetSeat)
        return ClocktowerSlayerOutcome(ended, shotSeat = targetSeat, targetDied = true)
    }

    /** 发起提名并即时校验女巫诅咒与贞洁者神迹。 */
    fun beginNomination(nominatorSeat: Int, nomineeSeat: Int, random: Random = Random.Default): ClocktowerNominationOutcome {
        val nominator = player(nominatorSeat)
        val nominee = player(nomineeSeat)
        val isMinionNom = nominator.effectiveRole.team == ClocktowerTeam.MINION ||
            (nominator.effectiveRole == ClocktowerRole.RECLUSE && isSoberAndHealthy(nominatorSeat) && random.nextFloat() < 0.35f)
        val markedNom = copy(
            nominatorsToday = nominatorsToday + nominatorSeat,
            nomineesToday = nomineesToday + nomineeSeat,
            minionNominatedToday = minionNominatedToday || isMinionNom,
        )

        // 1. 女巫诅咒判定（若当前被诅咒者发起提名且存活>3，当场死亡但提名继续进行）
        var currentGame = markedNom
        var witchKilled: Int? = null
        if (witchCursedSeat == nominatorSeat && nominator.alive && aliveCount > 3) {
            witchKilled = nominatorSeat
            val killedPlayers = currentGame.players.map { if (it.seat == nominatorSeat) it.copy(alive = false) else it }
            currentGame = currentGame.copy(
                players = killedPlayers,
                witchCursedSeat = null,
                nobodyDiedToday = false,
                outsiderDiedToday = currentGame.outsiderDiedToday || nominator.trueRole.team == ClocktowerTeam.OUTSIDER,
                publicHistory = currentGame.publicHistory + "$nominatorSeat 号因触发【女巫】诅咒，在发起提名时当场死亡！",
            ).checkEndAfterDeath(nominatorSeat)
            if (currentGame.isFinished) {
                return ClocktowerNominationOutcome(currentGame, witchKilledNominator = witchKilled)
            }
        }

        // 2. 贞洁者判定（须贞洁者存活且未触发过）
        if (nominee.alive && nominee.effectiveRole == ClocktowerRole.VIRGIN && !nominee.virginUsed) {
            val updatedPlayers = currentGame.players.map {
                if (it.seat == nomineeSeat) it.copy(virginUsed = true) else it
            }
            val isTownsfolkNominator = nominator.trueRole.team == ClocktowerTeam.TOWNSFOLK ||
                (nominator.effectiveRole == ClocktowerRole.SPY && isSoberAndHealthy(nominatorSeat) && random.nextFloat() < 0.7f)
            if (currentGame.isSoberAndHealthy(nomineeSeat) && isTownsfolkNominator) {
                val killPlayers = updatedPlayers.map { if (it.seat == nominatorSeat) it.copy(alive = false) else it }
                val record = ClocktowerNominationRecord(
                    day = day,
                    nominatorSeat = nominatorSeat,
                    nomineeSeat = nomineeSeat,
                    virginTriggered = true,
                    witchKilledNominator = witchKilled != null,
                )
                val next = currentGame.copy(
                    players = killPlayers,
                    onTheBlockSeat = null,
                    onTheBlockVotes = 0,
                    executedToday = true,
                    nobodyDiedToday = false,
                    lastExecutedSeat = nominatorSeat,
                    lastExecutedRole = nominator.philosopherOriginalRole ?: nominator.effectiveRole,
                    nominations = currentGame.nominations + record,
                    publicHistory = currentGame.publicHistory + "$nominatorSeat 号提名了 $nomineeSeat 号，触发【贞洁者】神迹！$nominatorSeat 号立即被处决，今日提名结束。",
                ).checkEndAfterDeath(nominatorSeat)
                return ClocktowerNominationOutcome(next, virginExecutedNominator = nominatorSeat, witchKilledNominator = witchKilled)
            }
            return ClocktowerNominationOutcome(currentGame.copy(players = updatedPlayers), witchKilledNominator = witchKilled)
        }
        return ClocktowerNominationOutcome(currentGame, witchKilledNominator = witchKilled)
    }

    /** 结算一次顺时针公开投票结果。 */
    fun resolveNominationVote(
        nominatorSeat: Int,
        nomineeSeat: Int,
        yesVoters: List<Int>,
    ): ClocktowerGame {
        val req = requiredVotesToExecute
        val voteCount = yesVoters.size
        val demonVoted = yesVoters.any { findPlayer(it)?.isDemon == true }
        val updatedPlayers = players.map { p ->
            if (!p.alive && p.seat in yesVoters) p.copy(ghostVoteUsed = true) else p
        }
        val (newBlockSeat, newBlockVotes, putOnBlock, summary) = when {
            voteCount < req -> Quad(
                onTheBlockSeat, onTheBlockVotes, false,
                "$nominatorSeat 号提名 $nomineeSeat 号：获得 $voteCount 票（未达过半阈值 $req 票），不处决。",
            )
            voteCount > onTheBlockVotes -> Quad(
                nomineeSeat, voteCount, true,
                "$nominatorSeat 号提名 $nomineeSeat 号：获得 $voteCount 票（最高票），$nomineeSeat 号暂列待处决席！",
            )
            voteCount == onTheBlockVotes -> Quad(
                null, voteCount, false,
                "$nominatorSeat 号提名 $nomineeSeat 号：同样获得 $voteCount 票（平票），待处决席清零！",
            )
            else -> Quad(
                onTheBlockSeat, onTheBlockVotes, false,
                "$nominatorSeat 号提名 $nomineeSeat 号：获得 $voteCount 票（未超过当前最高 $onTheBlockVotes 票），暂不替换。",
            )
        }
        val record = ClocktowerNominationRecord(
            day = day,
            nominatorSeat = nominatorSeat,
            nomineeSeat = nomineeSeat,
            yesVoters = yesVoters,
            requiredVotes = req,
            putOnBlock = putOnBlock,
        )
        return copy(
            players = updatedPlayers,
            onTheBlockSeat = newBlockSeat,
            onTheBlockVotes = newBlockVotes,
            demonVotedToday = demonVotedToday || demonVoted,
            nominations = nominations + record,
            publicHistory = publicHistory + summary,
        )
    }

    /** 黄昏结算处决并进入下一夜（或结束）。 */
    fun settleDuskAndAdvanceNight(
        random: Random = Random.Default,
        pacifistSaveOverride: Boolean? = null,
        deferSweetheartDrunk: Boolean = false,
    ): ClocktowerGame {
        if (isFinished) return this
        val targetSeat = onTheBlockSeat
        // 主谋额外日优先裁决（覆盖今天无处决、常规投票处决以及贞洁者/疯狂日间处决）
        if (mastermindExtraDay && (executedToday || targetSeat == null)) {
            val execSeat = lastExecutedSeat
            val execPlayer = execSeat?.let { findPlayer(it) }
            val winnerSide = if (execPlayer == null || execPlayer.isEvil) ClocktowerWinner.GOOD else ClocktowerWinner.EVIL
            val winMsg = if (execSeat == null) {
                "【主谋】额外日无人被处决，善良阵营获胜！"
            } else {
                "【主谋】额外日 $execSeat 号被处决，${winnerSide.label}！"
            }
            return copy(
                phase = ClocktowerPhase.FINISHED,
                winner = winnerSide,
                onTheBlockSeat = null,
                onTheBlockVotes = 0,
                winReason = winMsg,
                publicHistory = publicHistory + "第 $day 天黄昏：$winMsg",
            )
        }
        if (executedToday) {
            return copy(
                day = day + 1,
                phase = ClocktowerPhase.OTHER_NIGHT,
                onTheBlockSeat = null,
                onTheBlockVotes = 0,
                publicHistory = publicHistory + "第 $day 天黄昏：今日已完成处决，黑夜降临。",
            ).startNewNight()
        }

        if (targetSeat == null) {
            // 涡流规则：若今日白天无人被处决且清醒健康的涡流存活 -> 邪恶阵营立即获胜
            if (hasActiveVortox()) {
                return copy(
                    phase = ClocktowerPhase.FINISHED,
                    winner = ClocktowerWinner.EVIL,
                    onTheBlockSeat = null,
                    onTheBlockVotes = 0,
                    winReason = "今天白天无人被处决，【涡流】能力触发，邪恶阵营获胜！",
                    publicHistory = publicHistory + "第 $day 天黄昏：今日无人被处决，【涡流】促成邪恶阵营获胜！",
                )
            }
            // 市长 3 人局胜利条件（双子对立时不可直接获胜）
            val mayorWin = !hasLiveTwinStalemate() && aliveCount == 3 && players.any {
                it.alive && it.effectiveRole == ClocktowerRole.MAYOR && isSoberAndHealthy(it.seat)
            }
            if (mayorWin) {
                return copy(
                    phase = ClocktowerPhase.FINISHED,
                    winner = ClocktowerWinner.GOOD,
                    onTheBlockSeat = null,
                    onTheBlockVotes = 0,
                    winReason = "场上仅剩 3 名存活玩家且今日无人被处决，【市长】能力生效，善良阵营获胜！",
                    publicHistory = publicHistory + "第 $day 天黄昏：今日无人被处决，【市长】在 3 人局促成善良阵营胜利！",
                )
            }
            return copy(
                day = day + 1,
                phase = ClocktowerPhase.OTHER_NIGHT,
                onTheBlockSeat = null,
                onTheBlockVotes = 0,
                publicHistory = publicHistory + "第 $day 天黄昏：今日无人被处决，黑夜降临。",
            ).startNewNight()
        }

        val target = player(targetSeat)
        val targetWasAlive = target.alive
        val aliveBefore = aliveCount

        // 主谋额外日处决结局：被处决者所在阵营落败
        if (mastermindExtraDay) {
            val winnerSide = if (target.isEvil) ClocktowerWinner.GOOD else ClocktowerWinner.EVIL
            return copy(
                phase = ClocktowerPhase.FINISHED,
                winner = winnerSide,
                onTheBlockSeat = null,
                onTheBlockVotes = 0,
                winReason = "【主谋】额外日 $targetSeat 号被处决，${winnerSide.label}！",
                publicHistory = publicHistory + "第 $day 天黄昏：主谋额外日处决了 $targetSeat 号，${winnerSide.label}！",
            )
        }

        // 处决免死判定：魔鬼代言人 / 和平主义者 / 水手 / 茶艺师 / 弄臣 / 僵怖假死
        val daSaved = devilAdvocateProtectedSeat == targetSeat
        val sailorSaved = target.effectiveRole == ClocktowerRole.SAILOR && isSoberAndHealthy(targetSeat)
        val teaLadySaved = isProtectedByTeaLady(targetSeat)
        val hasActivePacifist = !target.isEvil && players.any {
            it.alive && it.effectiveRole == ClocktowerRole.PACIFIST && isSoberAndHealthy(it.seat)
        }
        val pacifistSaved = hasActivePacifist && (pacifistSaveOverride ?: (random.nextFloat() < 0.5f))
        val targetExecutedRole = target.philosopherOriginalRole ?: target.effectiveRole

        if (targetWasAlive && (daSaved || sailorSaved || teaLadySaved || pacifistSaved)) {
            return copy(
                day = day + 1,
                phase = ClocktowerPhase.OTHER_NIGHT,
                onTheBlockSeat = null,
                onTheBlockVotes = 0,
                executedToday = true,
                lastExecutedSeat = targetSeat,
                lastExecutedRole = targetExecutedRole,
                publicHistory = publicHistory + "第 $day 天黄昏：$targetSeat 号被送上处决台，但奇迹般地存活了下来！",
            ).startNewNight()
        }

        if (targetWasAlive && target.effectiveRole == ClocktowerRole.FOOL && !target.foolUsed && isSoberAndHealthy(targetSeat)) {
            val foolPlayers = players.map { if (it.seat == targetSeat) it.copy(foolUsed = true) else it }
            return copy(
                players = foolPlayers,
                day = day + 1,
                phase = ClocktowerPhase.OTHER_NIGHT,
                onTheBlockSeat = null,
                onTheBlockVotes = 0,
                executedToday = true,
                lastExecutedSeat = targetSeat,
                lastExecutedRole = targetExecutedRole,
                publicHistory = publicHistory + "第 $day 天黄昏：$targetSeat 号被送上处决台，但【弄臣】免疫了首次死亡！",
            ).startNewNight()
        }

        // 镜像双子：若善良双子被处决（且邪恶双子存活清醒），邪恶立即获胜
        if (targetWasAlive && targetSeat == goodTwinSeat && evilTwinSeat != null &&
            findPlayer(evilTwinSeat)?.alive == true && isSoberAndHealthy(evilTwinSeat)
        ) {
            return copy(
                players = players.map { if (it.seat == targetSeat) it.copy(alive = false) else it },
                phase = ClocktowerPhase.FINISHED,
                winner = ClocktowerWinner.EVIL,
                onTheBlockSeat = null,
                onTheBlockVotes = 0,
                winReason = "$targetSeat 号作为善良【镜像双子】配对者被处决，邪恶阵营立即获胜！",
                publicHistory = publicHistory + "第 $day 天黄昏：善良双子 $targetSeat 号被处决，邪恶阵营获胜！",
            )
        }

        // 僵怖第一次被处决：对外看似死亡，实际转为假死
        if (targetWasAlive && target.effectiveRole == ClocktowerRole.ZOMBUUL && !target.zombuulPseudoDead) {
            val zPlayers = players.map {
                if (it.seat == targetSeat) it.copy(alive = false, zombuulPseudoDead = true) else it
            }
            return copy(
                players = zPlayers,
                day = day + 1,
                phase = ClocktowerPhase.OTHER_NIGHT,
                onTheBlockSeat = null,
                onTheBlockVotes = 0,
                executedToday = true,
                nobodyDiedToday = false,
                lastExecutedSeat = targetSeat,
                lastExecutedRole = targetExecutedRole,
                publicHistory = publicHistory + "第 $day 天黄昏：$targetSeat 号被送上处决台并死亡。",
            ).startNewNight()
        }

        var nextDrunkPlayers = players.map {
            if (it.seat == targetSeat) it.copy(alive = false, zombuulPseudoDead = false) else it
        }
        // 吟游诗人：若今日处决了一名爪牙（且吟游诗人存活清醒），所有其余玩家醉酒至明天黄昏
        val minstrelActive = targetWasAlive && target.effectiveRole.team == ClocktowerTeam.MINION &&
            players.any { it.alive && it.effectiveRole == ClocktowerRole.MINSTREL && isSoberAndHealthy(it.seat) }
        if (minstrelActive) {
            nextDrunkPlayers = nextDrunkPlayers.map { p ->
                if (p.effectiveRole != ClocktowerRole.MINSTREL) {
                    p.copy(drunk = true, drunkTurnsRemaining = maxOf(p.drunkTurnsRemaining, 2))
                } else {
                    p
                }
            }
        }

        // 心上人被处决时触发一名存活玩家醉酒
        var newSweetheartDrunkSeat = sweetheartTriggeredSeat
        if (!deferSweetheartDrunk && targetWasAlive && target.effectiveRole == ClocktowerRole.SWEETHEART && newSweetheartDrunkSeat == null) {
            newSweetheartDrunkSeat = nextDrunkPlayers.filter { it.alive }.randomOrNull(random)?.seat
            if (newSweetheartDrunkSeat != null) {
                nextDrunkPlayers = nextDrunkPlayers.map {
                    if (it.seat == newSweetheartDrunkSeat) it.copy(drunk = true) else it
                }
            }
        }

        val execNotice = if (targetWasAlive) {
            "第 $day 天黄昏：$targetSeat 号被送上处决台并死亡。"
        } else {
            "第 $day 天黄昏：$targetSeat 号在已死亡状态下被再次处决。"
        }
        val executedGame = copy(
            players = nextDrunkPlayers,
            onTheBlockSeat = null,
            onTheBlockVotes = 0,
            executedToday = true,
            nobodyDiedToday = nobodyDiedToday && !targetWasAlive,
            outsiderDiedToday = outsiderDiedToday || (targetWasAlive && target.trueRole.team == ClocktowerTeam.OUTSIDER),
            lastExecutedSeat = targetSeat,
            lastExecutedRole = targetExecutedRole,
            sweetheartTriggeredSeat = newSweetheartDrunkSeat,
            barberPending = barberPending || (targetWasAlive && target.effectiveRole == ClocktowerRole.BARBER),
            publicHistory = publicHistory + execNotice,
        ).refreshPassiveAuras()

        // 圣徒被处决直接判邪恶胜（须圣徒处决前存活且清醒健康；已死角色无能力）
        if (targetWasAlive && target.effectiveRole == ClocktowerRole.SAINT && isSoberAndHealthy(targetSeat)) {
            return executedGame.copy(
                phase = ClocktowerPhase.FINISHED,
                winner = ClocktowerWinner.EVIL,
                winReason = "$targetSeat 号【圣徒】被处决，邪恶阵营立即获胜！",
            )
        }

        // 恶魔被处决：检查红唇女郎继承（处决前存活>=5）或主谋额外日
        if (targetWasAlive && target.isDemon) {
            val demonRole = target.effectiveRole
            val sw = nextDrunkPlayers.firstOrNull {
                it.alive && it.effectiveRole == ClocktowerRole.SCARLET_WOMAN && !it.isDrunkOrPoisoned
            }
            if (aliveBefore >= 5 && sw != null) {
                val promoted = executedGame.players.map {
                    if (it.seat == sw.seat) it.copy(effectiveRole = demonRole, apparentRole = demonRole) else it
                }
                return executedGame.copy(
                    players = promoted,
                    day = day + 1,
                ).refreshPassiveAuras().appendStoryHint(
                    sw.seat,
                    "【紧急密信】原恶魔在 $aliveBefore 人存活时被处决，你已继承成为新的【${demonRole.zhName}】！",
                ).startNewNight()
            }
            val mastermind = nextDrunkPlayers.firstOrNull {
                it.alive && it.effectiveRole == ClocktowerRole.MASTERMIND && !it.isDrunkOrPoisoned
            }
            if (mastermind != null && !mastermindExtraDay) {
                return executedGame.copy(
                    mastermindExtraDay = true,
                    day = day + 1,
                    publicHistory = executedGame.publicHistory + "【主谋】能力触发！恶魔虽被处决但对局将额外再进行一天。",
                ).startNewNight()
            }
            if (!executedGame.hasLiveTwinStalemate()) {
                return executedGame.copy(
                    phase = ClocktowerPhase.FINISHED,
                    winner = ClocktowerWinner.GOOD,
                    winReason = "$targetSeat 号【${demonRole.zhName}】已被处决，善良阵营获胜！",
                )
            }
        }

        val checked = executedGame.checkImmediateEnd()
        if (checked.isFinished) return checked

        return checked.copy(day = day + 1).startNewNight()
    }

    private fun checkEndAfterDeath(diedSeat: Int): ClocktowerGame {
        val died = findPlayer(diedSeat) ?: return checkImmediateEnd()
        if (died.isDemon && !died.zombuulPseudoDead && !mastermindExtraDay && !hasLiveTwinStalemate()) {
            val noOtherDemon = players.none { it.trulyAlive && it.isDemon }
            if (noOtherDemon) {
                return copy(
                    phase = ClocktowerPhase.FINISHED,
                    winner = ClocktowerWinner.GOOD,
                    winReason = "$diedSeat 号【${died.effectiveRole.zhName}】已死亡，善良阵营获胜！",
                )
            }
        }
        return checkImmediateEnd()
    }

    fun checkImmediateEnd(): ClocktowerGame {
        if (isFinished) return this
        if (mastermindExtraDay) return this
        val demonAlive = players.any { it.trulyAlive && it.isDemon }
        if (!demonAlive && !hasLiveTwinStalemate()) {
            return copy(
                phase = ClocktowerPhase.FINISHED,
                winner = ClocktowerWinner.GOOD,
                winReason = "场上已无存活恶魔，善良阵营获胜！",
            )
        }
        if (aliveCount <= 2) {
            return copy(
                phase = ClocktowerPhase.FINISHED,
                winner = ClocktowerWinner.EVIL,
                winReason = "场上仅剩 $aliveCount 名存活玩家且恶魔仍在场，邪恶阵营获胜！",
            )
        }
        return this
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
