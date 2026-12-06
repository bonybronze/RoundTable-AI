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
    /** 实际履行职责的角色（红唇女郎或爪牙接任恶魔后会变为 IMP）。 */
    val effectiveRole: ClocktowerRole = trueRole,
    /** 玩家自以为的角色（酒鬼以为自己是不在场镇民；其余角色等同 effectiveRole）。 */
    val apparentRole: ClocktowerRole = trueRole,
    val alive: Boolean = true,
    val ghostVoteUsed: Boolean = false,
    val poisoned: Boolean = false,
    val protectedTonight: Boolean = false,
    val butlerMasterSeat: Int? = null,
    val slayerUsed: Boolean = false,
    val virginUsed: Boolean = false,
    val isHuman: Boolean = false,
) {
    val canVote: Boolean get() = alive || !ghostVoteUsed
    val isEvil: Boolean get() = effectiveRole.team.isEvil
    val isDemon: Boolean get() = effectiveRole == ClocktowerRole.IMP
    val isDrunkOrPoisoned: Boolean get() = poisoned || trueRole == ClocktowerRole.DRUNK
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
)

@Serializable
data class ClocktowerNightKillOutcome(
    val game: ClocktowerGame,
    val diedSeat: Int? = null,
    val ravenkeeperTriggerSeat: Int? = null,
    val scarletSuccessionSeat: Int? = null,
    val impPassSeat: Int? = null,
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
) {
    val isFinished: Boolean get() = phase == ClocktowerPhase.FINISHED || winner != null
    val alivePlayers: List<ClocktowerPlayer> get() = players.filter { it.alive }
    val aliveCount: Int get() = players.count { it.alive }
    val requiredVotesToExecute: Int get() = ceil(aliveCount / 2.0).toInt().coerceAtLeast(1)

    fun player(seat: Int): ClocktowerPlayer = players.first { it.seat == seat }
    fun findPlayer(seat: Int): ClocktowerPlayer? = players.firstOrNull { it.seat == seat }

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
        if (allowMisregistration) {
            if (p.trueRole == ClocktowerRole.RECLUSE && !p.poisoned && random.nextFloat() < 0.7f) return true
            if (p.trueRole == ClocktowerRole.SPY && !p.poisoned && random.nextFloat() < 0.7f) return false
        }
        return p.isEvil
    }

    fun startNewNight(): ClocktowerGame = copy(
        phase = if (day == 1) ClocktowerPhase.FIRST_NIGHT else ClocktowerPhase.OTHER_NIGHT,
        poisonedSeat = null,
        protectedSeat = null,
        players = players.map { it.copy(poisoned = false, protectedTonight = false) },
    )

    fun applyPoison(targetSeat: Int): ClocktowerGame = copy(
        poisonedSeat = targetSeat,
        players = players.map { it.copy(poisoned = it.seat == targetSeat) },
    )

    fun applyMonkProtect(monkSeat: Int, targetSeat: Int): ClocktowerGame {
        if (!isSoberAndHealthy(monkSeat)) return this
        if (monkSeat == targetSeat) return this
        return copy(
            protectedSeat = targetSeat,
            players = players.map { it.copy(protectedTonight = it.seat == targetSeat) },
        )
    }

    fun applyButlerMaster(butlerSeat: Int, masterSeat: Int): ClocktowerGame = copy(
        players = players.map {
            if (it.seat == butlerSeat && it.seat != masterSeat) it.copy(butlerMasterSeat = masterSeat) else it
        },
    )

    fun appendStoryHint(seat: Int, hint: String): ClocktowerGame {
        val prev = storyHints[seat].orEmpty()
        return copy(storyHints = storyHints + (seat to (prev + hint)))
    }

    /**
     * 为首夜/每夜信息角色计算说书人发给该玩家的密信。
     * 清醒健康时给严格真实信息；醉酒/中毒时给合理误导的虚假信息。
     */
    fun computeNightInfo(
        seat: Int,
        targetA: Int? = null,
        targetB: Int? = null,
        random: Random = Random.Default,
    ): String {
        val me = player(seat)
        val sober = isSoberAndHealthy(seat)
        val actingRole = me.apparentRole
        val others = players.filter { it.seat != seat }

        return when (actingRole) {
            ClocktowerRole.WASHERWOMAN -> {
                val townsfolk = others.filter {
                    it.effectiveRole.team == ClocktowerTeam.TOWNSFOLK ||
                        (it.effectiveRole == ClocktowerRole.SPY && !it.poisoned && random.nextFloat() < 0.5f)
                }
                if (sober && townsfolk.isNotEmpty()) {
                    val real = townsfolk.random(random)
                    val decoy = (others - real).randomOrNull(random) ?: real
                    val pair = listOf(real.seat, decoy.seat).sorted()
                    val shownRole = if (real.effectiveRole.team == ClocktowerTeam.TOWNSFOLK) {
                        real.effectiveRole
                    } else {
                        ClocktowerRole.entries.filter { it.team == ClocktowerTeam.TOWNSFOLK }.random(random)
                    }
                    "【首夜信息·洗衣妇】${pair.joinToString(" 号、")} 号之中，有一位是【${shownRole.zhName}】。"
                } else {
                    val pair = others.shuffled(random).take(2).map { it.seat }.sorted()
                    val fakeRole = ClocktowerRole.entries.filter { it.team == ClocktowerTeam.TOWNSFOLK }.random(random)
                    "【首夜信息·洗衣妇】${pair.joinToString(" 号、")} 号之中，有一位是【${fakeRole.zhName}】。"
                }
            }

            ClocktowerRole.LIBRARIAN -> {
                val outsiders = others.filter {
                    it.trueRole.team == ClocktowerTeam.OUTSIDER ||
                        (it.effectiveRole == ClocktowerRole.SPY && !it.poisoned && random.nextFloat() < 0.5f)
                }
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
                            ClocktowerRole.entries.filter { it.team == ClocktowerTeam.OUTSIDER }.random(random)
                        }
                        "【首夜信息·图书管理员】${pair.joinToString(" 号、")} 号之中，有一位是【${shownRole.zhName}】。"
                    }
                } else {
                    if (random.nextBoolean() || others.size < 2) {
                        "【首夜信息·图书管理员】本局场上没有任何外来者。"
                    } else {
                        val pair = others.shuffled(random).take(2).map { it.seat }.sorted()
                        val fakeRole = ClocktowerRole.entries.filter { it.team == ClocktowerTeam.OUTSIDER }.random(random)
                        "【首夜信息·图书管理员】${pair.joinToString(" 号、")} 号之中，有一位是【${fakeRole.zhName}】。"
                    }
                }
            }

            ClocktowerRole.INVESTIGATOR -> {
                val minions = others.filter {
                    it.effectiveRole.team == ClocktowerTeam.MINION ||
                        (it.trueRole == ClocktowerRole.RECLUSE && !it.poisoned && random.nextFloat() < 0.5f)
                }
                if (sober && minions.isNotEmpty()) {
                    val real = minions.random(random)
                    val decoy = (others - real).randomOrNull(random) ?: real
                    val pair = listOf(real.seat, decoy.seat).sorted()
                    val shownRole = if (real.effectiveRole.team == ClocktowerTeam.MINION) {
                        real.effectiveRole
                    } else {
                        ClocktowerRole.entries.filter { it.team == ClocktowerTeam.MINION }.random(random)
                    }
                    "【首夜信息·调查员】${pair.joinToString(" 号、")} 号之中，有一位是【${shownRole.zhName}】。"
                } else {
                    val pair = others.shuffled(random).take(2).map { it.seat }.sorted()
                    val fakeRole = ClocktowerRole.entries.filter { it.team == ClocktowerTeam.MINION }.random(random)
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
                val roleShown = if (sober) {
                    if (exPlayer.trueRole == ClocktowerRole.SPY && !exPlayer.poisoned && random.nextFloat() < 0.5f) {
                        ClocktowerRole.entries.filter { !it.team.isEvil }.random(random)
                    } else {
                        exPlayer.trueRole
                    }
                } else {
                    ClocktowerRole.entries.filter { it != exPlayer.trueRole }.random(random)
                }
                "【第 $day 夜·送葬者】今日被处决的 $exSeat 号真实身份是【${roleShown.zhName}】。"
            }

            ClocktowerRole.RAVENKEEPER -> {
                val inspected = targetA ?: others.random(random).seat
                val tp = player(inspected)
                val shown = if (sober) {
                    tp.effectiveRole
                } else {
                    ClocktowerRole.entries.filter { it != tp.effectiveRole }.random(random)
                }
                "【守鸦人遗讯】你查验了 $inspected 号，得知他的角色是【${shown.zhName}】。"
            }

            ClocktowerRole.SPY -> {
                val grimoire = players.joinToString("；") { p ->
                    val status = buildList {
                        if (!p.alive) add("已死亡")
                        if (p.poisoned) add("中毒")
                        if (p.trueRole == ClocktowerRole.DRUNK) add("酒鬼(${p.apparentRole.zhName})")
                    }.joinToString("/")
                    val tag = if (status.isNotEmpty()) "[$status]" else ""
                    "${p.seat}号=${p.effectiveRole.zhName}$tag"
                }
                "【第 $day 夜·间谍魔典】$grimoire"
            }

            else -> ""
        }
    }

    /**
     * 结算小恶魔夜间击杀。支持僧侣保护、清醒士兵免疫、清醒市长转移、自杀传位爪牙及红唇女郎继承。
     */
    fun resolveImpKill(targetSeat: Int, random: Random = Random.Default): ClocktowerNightKillOutcome {
        val imp = players.firstOrNull { it.alive && it.isDemon }
            ?: return ClocktowerNightKillOutcome(this)

        // 若小恶魔今晚自己处于醉酒/中毒状态，则击杀失效
        if (!isSoberAndHealthy(imp.seat)) {
            return ClocktowerNightKillOutcome(this)
        }

        // 1. 小恶魔自杀传位给一名存活爪牙
        if (targetSeat == imp.seat) {
            val aliveMinions = players.filter { it.alive && it.effectiveRole.team == ClocktowerTeam.MINION }
            if (aliveMinions.isEmpty()) {
                val updatedPlayers = players.map { if (it.seat == imp.seat) it.copy(alive = false) else it }
                val nextGame = copy(
                    players = updatedPlayers,
                    phase = ClocktowerPhase.FINISHED,
                    winner = ClocktowerWinner.GOOD,
                    winReason = "${imp.seat} 号小恶魔夜间自杀且场上已无存活爪牙，善良阵营获胜",
                )
                return ClocktowerNightKillOutcome(nextGame, diedSeat = imp.seat)
            }
            val successor = aliveMinions.firstOrNull { it.effectiveRole == ClocktowerRole.SCARLET_WOMAN }
                ?: aliveMinions.random(random)
            val updatedPlayers = players.map {
                when (it.seat) {
                    imp.seat -> it.copy(alive = false)
                    successor.seat -> it.copy(effectiveRole = ClocktowerRole.IMP, apparentRole = ClocktowerRole.IMP)
                    else -> it
                }
            }
            val nextGame = copy(players = updatedPlayers).appendStoryHint(
                successor.seat,
                "【紧急密信】${imp.seat} 号小恶魔夜间自杀，你已继承成为新的【小恶魔】！",
            )
            return ClocktowerNightKillOutcome(nextGame, diedSeat = imp.seat, impPassSeat = successor.seat)
        }

        val initialTarget = findPlayer(targetSeat) ?: return ClocktowerNightKillOutcome(this)
        if (!initialTarget.alive) return ClocktowerNightKillOutcome(this)

        // 2. 市长夜间转移击杀（清醒健康且未受保护时，有 75% 概率由说书人转移给另一名存活非恶魔玩家）
        var actualTarget = initialTarget
        if (initialTarget.trueRole == ClocktowerRole.MAYOR &&
            isSoberAndHealthy(initialTarget.seat) &&
            !initialTarget.protectedTonight &&
            random.nextFloat() < 0.75f
        ) {
            val bounceCandidates = alivePlayers.filter { it.seat != initialTarget.seat && !it.isDemon }
            if (bounceCandidates.isNotEmpty()) {
                actualTarget = bounceCandidates.random(random)
            }
        }

        // 3. 僧侣保护 or 清醒健康士兵免疫
        if (actualTarget.protectedTonight ||
            (actualTarget.trueRole == ClocktowerRole.SOLDIER && isSoberAndHealthy(actualTarget.seat))
        ) {
            return ClocktowerNightKillOutcome(this)
        }

        // 4. 击杀结算（若投毒者当晚死亡，其下毒效果立刻失效）
        val poisonerDied = actualTarget.trueRole == ClocktowerRole.POISONER
        val updatedPlayers = players.map { p ->
            val nextAlive = if (p.seat == actualTarget.seat) false else p.alive
            val nextPoisoned = if (poisonerDied) false else p.poisoned
            p.copy(alive = nextAlive, poisoned = nextPoisoned)
        }
        val ravenkeeperTrigger = actualTarget.seat.takeIf {
            actualTarget.trueRole == ClocktowerRole.RAVENKEEPER &&
                (poisonerDied || isSoberAndHealthy(actualTarget.seat))
        }
        val afterKill = copy(
            players = updatedPlayers,
            poisonedSeat = if (poisonerDied) null else poisonedSeat,
        ).checkEndAfterDeath(diedSeat = actualTarget.seat)
        return ClocktowerNightKillOutcome(
            game = afterKill,
            diedSeat = actualTarget.seat,
            ravenkeeperTriggerSeat = ravenkeeperTrigger,
        )
    }

    /** 结算白天开始（清空今日处决/提名标记）。 */
    fun enterDawn(nightDeathSeat: Int?): ClocktowerGame {
        if (isFinished) return this
        val announcement = if (nightDeathSeat != null) {
            "第 $day 天黎明到来：昨夜 $nightDeathSeat 号玩家倒下了。"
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
            publicHistory = publicHistory + announcement,
        )
        return base.checkImmediateEnd()
    }

    /** 猎手白天开枪。 */
    fun applySlayerShot(slayerSeat: Int, targetSeat: Int, random: Random = Random.Default): ClocktowerSlayerOutcome {
        val slayer = player(slayerSeat)
        val target = player(targetSeat)
        val markedPlayers = players.map { if (it.seat == slayerSeat) it.copy(slayerUsed = true) else it }
        val sober = isSoberAndHealthy(slayerSeat)
        val isHit = sober && target.alive && (
            target.isDemon ||
                (target.trueRole == ClocktowerRole.RECLUSE && !target.poisoned && random.nextFloat() < 0.5f)
            )
        if (!isHit) {
            val g = copy(
                players = markedPlayers,
                publicHistory = publicHistory + "$slayerSeat 号发动「猎手」技能指定 $targetSeat 号，但什么也没有发生。",
            )
            return ClocktowerSlayerOutcome(g, shotSeat = targetSeat, targetDied = false)
        }

        val aliveBefore = aliveCount
        val afterShot = markedPlayers.map { if (it.seat == targetSeat) it.copy(alive = false) else it }
        val sw = afterShot.firstOrNull {
            it.alive && it.effectiveRole == ClocktowerRole.SCARLET_WOMAN && !it.isDrunkOrPoisoned
        }
        val baseGame = copy(
            players = afterShot,
            publicHistory = publicHistory + "$slayerSeat 号发动「猎手」技能击中了 $targetSeat 号！$targetSeat 号当场死亡。",
        )
        if (target.isDemon && aliveBefore >= 5 && sw != null) {
            val promoted = baseGame.players.map {
                if (it.seat == sw.seat) it.copy(effectiveRole = ClocktowerRole.IMP, apparentRole = ClocktowerRole.IMP) else it
            }
            val next = baseGame.copy(players = promoted).appendStoryHint(
                sw.seat,
                "【紧急密信】原小恶魔白天被猎手射杀，因为存活人数不少于 5 人，你已继承成为新的【小恶魔】！",
            )
            return ClocktowerSlayerOutcome(next, shotSeat = targetSeat, targetDied = true, scarletSuccessionSeat = sw.seat)
        }
        val ended = baseGame.checkEndAfterDeath(targetSeat)
        return ClocktowerSlayerOutcome(ended, shotSeat = targetSeat, targetDied = true)
    }

    /** 发起提名并即时校验贞洁者。 */
    fun beginNomination(nominatorSeat: Int, nomineeSeat: Int, random: Random = Random.Default): ClocktowerNominationOutcome {
        val nominator = player(nominatorSeat)
        val nominee = player(nomineeSeat)
        val markedNom = copy(
            nominatorsToday = nominatorsToday + nominatorSeat,
            nomineesToday = nomineesToday + nomineeSeat,
        )
        if (nominee.alive && nominee.trueRole == ClocktowerRole.VIRGIN && !nominee.virginUsed) {
            val updatedPlayers = markedNom.players.map {
                if (it.seat == nomineeSeat) it.copy(virginUsed = true) else it
            }
            val isTownsfolkNominator = nominator.trueRole.team == ClocktowerTeam.TOWNSFOLK ||
                (nominator.trueRole == ClocktowerRole.SPY && !nominator.poisoned && random.nextFloat() < 0.7f)
            if (isSoberAndHealthy(nomineeSeat) && isTownsfolkNominator) {
                val killPlayers = updatedPlayers.map { if (it.seat == nominatorSeat) it.copy(alive = false) else it }
                val record = ClocktowerNominationRecord(
                    day = day,
                    nominatorSeat = nominatorSeat,
                    nomineeSeat = nomineeSeat,
                    virginTriggered = true,
                )
                val next = markedNom.copy(
                    players = killPlayers,
                    onTheBlockSeat = null,
                    onTheBlockVotes = 0,
                    executedToday = true,
                    lastExecutedSeat = nominatorSeat,
                    lastExecutedRole = nominator.trueRole,
                    nominations = nominations + record,
                    publicHistory = publicHistory + "$nominatorSeat 号提名了 $nomineeSeat 号，触发【贞洁者】神迹！$nominatorSeat 号立即被处决，今日提名结束。",
                ).checkEndAfterDeath(nominatorSeat)
                return ClocktowerNominationOutcome(next, virginExecutedNominator = nominatorSeat)
            }
            return ClocktowerNominationOutcome(markedNom.copy(players = updatedPlayers))
        }
        return ClocktowerNominationOutcome(markedNom)
    }

    /** 结算一次顺时针公开投票结果。 */
    fun resolveNominationVote(
        nominatorSeat: Int,
        nomineeSeat: Int,
        yesVoters: List<Int>,
    ): ClocktowerGame {
        val req = requiredVotesToExecute
        val voteCount = yesVoters.size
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
            nominations = nominations + record,
            publicHistory = publicHistory + summary,
        )
    }

    /** 黄昏结算处决并进入下一夜（或结束）。 */
    fun settleDuskAndAdvanceNight(): ClocktowerGame {
        if (isFinished) return this
        val targetSeat = onTheBlockSeat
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
            // 今日无人被处决：检查 3 人市长胜利条件
            val mayorWin = aliveCount == 3 && players.any {
                it.alive && it.trueRole == ClocktowerRole.MAYOR && isSoberAndHealthy(it.seat)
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
        val afterExecPlayers = players.map { if (it.seat == targetSeat) it.copy(alive = false) else it }
        val execNotice = if (targetWasAlive) {
            "第 $day 天黄昏：$targetSeat 号被送上处决台并死亡。"
        } else {
            "第 $day 天黄昏：$targetSeat 号在已死亡状态下被再次处决。"
        }
        val executedGame = copy(
            players = afterExecPlayers,
            onTheBlockSeat = null,
            onTheBlockVotes = 0,
            executedToday = true,
            lastExecutedSeat = targetSeat,
            lastExecutedRole = target.trueRole,
            publicHistory = publicHistory + execNotice,
        )

        // 圣徒被处决直接判邪恶胜（须圣徒处决前存活且清醒健康；已死角色无能力）
        if (targetWasAlive && target.trueRole == ClocktowerRole.SAINT && isSoberAndHealthy(targetSeat)) {
            return executedGame.copy(
                phase = ClocktowerPhase.FINISHED,
                winner = ClocktowerWinner.EVIL,
                winReason = "$targetSeat 号【圣徒】被处决，邪恶阵营立即获胜！",
            )
        }

        // 恶魔被处决：检查红唇女郎继承（处决前存活>=5）
        if (targetWasAlive && target.isDemon) {
            val sw = afterExecPlayers.firstOrNull {
                it.alive && it.effectiveRole == ClocktowerRole.SCARLET_WOMAN && !it.isDrunkOrPoisoned
            }
            if (aliveBefore >= 5 && sw != null) {
                val promoted = executedGame.players.map {
                    if (it.seat == sw.seat) it.copy(effectiveRole = ClocktowerRole.IMP, apparentRole = ClocktowerRole.IMP) else it
                }
                return executedGame.copy(
                    players = promoted,
                    day = day + 1,
                ).appendStoryHint(
                    sw.seat,
                    "【紧急密信】原小恶魔在 $aliveBefore 人存活时被处决，你已继承成为新的【小恶魔】！",
                ).startNewNight()
            }
            return executedGame.copy(
                phase = ClocktowerPhase.FINISHED,
                winner = ClocktowerWinner.GOOD,
                winReason = "$targetSeat 号【小恶魔】已被处决，善良阵营获胜！",
            )
        }

        val checked = executedGame.checkImmediateEnd()
        if (checked.isFinished) return checked

        return checked.copy(day = day + 1).startNewNight()
    }

    private fun checkEndAfterDeath(diedSeat: Int): ClocktowerGame {
        val died = findPlayer(diedSeat) ?: return checkImmediateEnd()
        if (died.isDemon) {
            return copy(
                phase = ClocktowerPhase.FINISHED,
                winner = ClocktowerWinner.GOOD,
                winReason = "$diedSeat 号【小恶魔】已死亡，善良阵营获胜！",
            )
        }
        return checkImmediateEnd()
    }

    fun checkImmediateEnd(): ClocktowerGame {
        if (isFinished) return this
        val demonAlive = players.any { it.alive && it.isDemon }
        if (!demonAlive) {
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
