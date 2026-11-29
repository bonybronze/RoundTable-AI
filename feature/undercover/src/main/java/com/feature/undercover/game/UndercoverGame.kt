package com.feature.undercover.game

import kotlinx.serialization.Serializable
import kotlin.random.Random

/**
 * 「谁是卧底」纯规则状态机。
 *
 * 所有状态变迁全部是纯函数返回新实例，不依赖协程、数据库或网络；
 * 任何外部非法输入（已淘汰座位投票、投给自己、乱序阶段调用）都在这里拦截。
 */
@Serializable
data class UndercoverGame(
    val round: Int,
    val phase: UndercoverPhase,
    val players: List<UndercoverPlayer>,
    val civilianWord: String,
    val undercoverWord: String,
    val category: WordCategory = WordCategory.ALL,
    /** 当前这一轮的发言顺序（由随机起始座位 + 随机顺/逆时针确定，不含已出局玩家）。 */
    val speakingOrder: List<Int>,
    /** 当前阶段已发言的座位。 */
    val spokenSeats: Set<Int> = emptySet(),
    /** 进入平票 PK 时的候选座位集合；非 PK 时为空。 */
    val pkCandidates: List<Int> = emptyList(),
    val ballots: List<UndercoverBallot> = emptyList(),
    val roundResults: List<UndercoverRoundResult> = emptyList(),
    /** 被投出的白板正在尝试爆词反杀时，记录其座位号。 */
    val pendingWhiteboardSeat: Int? = null,
    val whiteboardGuess: String? = null,
    val winner: UndercoverWinner? = null,
    val consecutiveNoElimRounds: Int = 0,
) {
    val alivePlayers: List<UndercoverPlayer> get() = players.filter { it.alive }
    val aliveSeats: List<Int> get() = alivePlayers.map { it.seat }
    val isFinished: Boolean get() = phase == UndercoverPhase.FINISHED

    fun player(seat: Int): UndercoverPlayer? = players.firstOrNull { it.seat == seat }

    /** 当前等待发言的下一位座位；若所有应发言者均已说过，返回 null。 */
    fun nextSpeaker(): Int? = speakingOrder.firstOrNull { it !in spokenSeats && player(it)?.alive == true }

    /** 当前投票阶段有资格投票的存活座位（平票 PK 与普通投票均由全体存活玩家参与）。 */
    fun eligibleVoters(): List<Int> = when (phase) {
        UndercoverPhase.VOTE, UndercoverPhase.TIE_PK_VOTE -> aliveSeats
        else -> emptyList()
    }

    /** 指定投票人在当前阶段的合法可投目标座位（禁止自投）。 */
    fun validTargetsFor(voterSeat: Int): List<Int> = when (phase) {
        UndercoverPhase.VOTE -> aliveSeats.filter { it != voterSeat }
        UndercoverPhase.TIE_PK_VOTE -> {
            val candidates = pkCandidates.filter { player(it)?.alive == true && it != voterSeat }
            candidates.ifEmpty { aliveSeats.filter { it != voterSeat } }
        }
        else -> emptyList()
    }

    /** 记录一位玩家完成本阶段发言；全部说完自动切到对应投票阶段。 */
    fun recordSpeech(seat: Int): UndercoverGame {
        require(phase == UndercoverPhase.DESCRIBE || phase == UndercoverPhase.TIE_PK_DESCRIBE) {
            "当前阶段 $phase 不允许记录发言"
        }
        require(seat in speakingOrder && player(seat)?.alive == true) {
            "座位 $seat 不在本阶段待发言队列中"
        }
        val nextSpoken = spokenSeats + seat
        val remaining = speakingOrder.firstOrNull { it !in nextSpoken && player(it)?.alive == true }
        return if (remaining == null) {
            val nextPhase = if (phase == UndercoverPhase.TIE_PK_DESCRIBE) {
                UndercoverPhase.TIE_PK_VOTE
            } else {
                UndercoverPhase.VOTE
            }
            copy(phase = nextPhase, spokenSeats = nextSpoken)
        } else {
            copy(spokenSeats = nextSpoken)
        }
    }

    /** 提交本轮全体有效投票并结算：淘汰、进入平票 PK、白板爆词或直接分出胜负。 */
    fun submitVotes(
        votesBySeat: Map<Int, Int>,
        random: Random = Random.Default,
    ): UndercoverGame {
        val isPk = phase == UndercoverPhase.TIE_PK_VOTE
        require(phase == UndercoverPhase.VOTE || isPk) {
            "当前阶段 $phase 不接受投票"
        }
        val voters = eligibleVoters()
        val roundBallots = voters.map { voter ->
            val allowed = validTargetsFor(voter)
            val picked = votesBySeat[voter]?.takeIf { it in allowed } ?: allowed.random(random)
            UndercoverBallot(round = round, voterSeat = voter, targetSeat = picked, isPk = isPk)
        }
        val allBallots = ballots + roundBallots
        val tallies = roundBallots.groupingBy { it.targetSeat }.eachCount()
        val maxVotes = tallies.values.maxOrNull() ?: 0
        val topSeats = tallies.filterValues { it == maxVotes }.keys.sorted()

        // 平票处理：首次平票进 PK；PK 仍平票则先记平安局，连续第 2 次平局则按历史累计/随机破平防死循环。
        if (topSeats.size > 1) {
            if (!isPk) {
                val result = UndercoverRoundResult(
                    round = round,
                    isPk = false,
                    tallies = tallies,
                    pkSeats = topSeats,
                    summary = "${topSeats.joinToString("、") { "${it}号" }} 同获 $maxVotes 票，进入平票 PK",
                )
                return copy(
                    phase = UndercoverPhase.TIE_PK_DESCRIBE,
                    speakingOrder = rollSpeakingOrder(topSeats, random),
                    spokenSeats = emptySet(),
                    pkCandidates = topSeats,
                    ballots = allBallots,
                    roundResults = roundResults + result,
                )
            }
            if (consecutiveNoElimRounds < 1) {
                val result = UndercoverRoundResult(
                    round = round,
                    isPk = true,
                    tallies = tallies,
                    pkSeats = topSeats,
                    summary = "PK 仍打平，本轮无人出局，进入第 ${round + 1} 轮描述",
                )
                return copy(
                    round = round + 1,
                    phase = UndercoverPhase.DESCRIBE,
                    speakingOrder = rollSpeakingOrder(aliveSeats, random),
                    spokenSeats = emptySet(),
                    pkCandidates = emptyList(),
                    ballots = allBallots,
                    roundResults = roundResults + result,
                    consecutiveNoElimRounds = consecutiveNoElimRounds + 1,
                )
            }
        }

        // 决定被淘汰座位：唯一最高票，或连续僵局后破平（取历史累计得票最高者，再平则随机）
        val eliminatedSeat = if (topSeats.size == 1) {
            topSeats.first()
        } else {
            val cumulative = allBallots.groupingBy { it.targetSeat }.eachCount()
            val maxCum = topSeats.maxOf { cumulative[it] ?: 0 }
            topSeats.filter { (cumulative[it] ?: 0) == maxCum }.random(random)
        }
        val elimPlayer = player(eliminatedSeat)!!
        val updatedPlayers = players.map {
            if (it.seat == eliminatedSeat) it.copy(alive = false, eliminatedRound = round) else it
        }
        val result = UndercoverRoundResult(
            round = round,
            isPk = isPk,
            tallies = tallies,
            eliminatedSeat = eliminatedSeat,
            summary = if (topSeats.size == 1) {
                "${eliminatedSeat}号 ${elimPlayer.name} 以 $maxVotes 票出局"
            } else {
                "连续平票破局，${eliminatedSeat}号 ${elimPlayer.name} 出局"
            },
        )
        val afterVote = copy(
            players = updatedPlayers,
            pkCandidates = emptyList(),
            ballots = allBallots,
            roundResults = roundResults + result,
            consecutiveNoElimRounds = 0,
        )

        // 白板被投出且平民词语存在时，给予一次爆词反杀机会
        if (elimPlayer.role == UndercoverRole.WHITEBOARD) {
            return afterVote.copy(
                phase = UndercoverPhase.WHITEBOARD_GUESS,
                pendingWhiteboardSeat = eliminatedSeat,
                spokenSeats = emptySet(),
            )
        }

        return afterVote.advanceAfterElimination(random)
    }

    /** 处理白板出局时的爆词猜测：猜对平民词直接反杀获胜，猜错继续判断胜负或进入下一轮。 */
    fun submitWhiteboardGuess(
        guess: String,
        random: Random = Random.Default,
    ): UndercoverGame {
        require(phase == UndercoverPhase.WHITEBOARD_GUESS && pendingWhiteboardSeat != null) {
            "当前不在白板爆词阶段"
        }
        val trimmed = guess.trim()
        return if (UndercoverWordBank.isWordMatch(trimmed, civilianWord)) {
            copy(
                phase = UndercoverPhase.FINISHED,
                whiteboardGuess = trimmed,
                winner = UndercoverWinner.WHITEBOARD,
            )
        } else {
            copy(
                pendingWhiteboardSeat = null,
                whiteboardGuess = trimmed,
            ).advanceAfterElimination(random)
        }
    }

    private fun advanceAfterElimination(random: Random): UndercoverGame {
        val judgedWinner = evaluateWinner()
        return if (judgedWinner != null) {
            copy(
                phase = UndercoverPhase.FINISHED,
                winner = judgedWinner,
                pendingWhiteboardSeat = null,
            )
        } else {
            val nextRound = round + 1
            copy(
                round = nextRound,
                phase = UndercoverPhase.DESCRIBE,
                speakingOrder = rollSpeakingOrder(aliveSeats, random),
                spokenSeats = emptySet(),
                pendingWhiteboardSeat = null,
            )
        }
    }

    /** 胜负判定：平民全清非平民胜；卧底人数 ≥ 存活平民即锁胜；仅剩白板与至多 1 名平民则白板胜。 */
    fun evaluateWinner(): UndercoverWinner? {
        val alive = alivePlayers
        val civs = alive.count { it.role == UndercoverRole.CIVILIAN }
        val ucs = alive.count { it.role == UndercoverRole.UNDERCOVER }
        val wbs = alive.count { it.role == UndercoverRole.WHITEBOARD }

        return when {
            ucs == 0 && wbs == 0 -> UndercoverWinner.CIVILIAN
            ucs > 0 && ucs >= civs -> UndercoverWinner.UNDERCOVER
            ucs == 0 && wbs > 0 && civs <= wbs -> UndercoverWinner.WHITEBOARD
            else -> null
        }
    }

    companion object {
        /** 按顺时针环状列表随机选起始位并随机选顺/逆时针方向，避免每次都由 1 号起手。 */
        fun rollSpeakingOrder(seats: List<Int>, random: Random = Random.Default): List<Int> {
            val sorted = seats.sorted()
            if (sorted.size <= 1) return sorted
            val startIdx = random.nextInt(sorted.size)
            val step = if (random.nextBoolean()) 1 else -1
            return List(sorted.size) { offset ->
                val idx = ((startIdx + offset * step) % sorted.size + sorted.size) % sorted.size
                sorted[idx]
            }
        }

        fun start(
            roster: List<SeatProfile>,
            wordPair: WordPair,
            roleConfig: RoleConfig = UndercoverRules.recommended(roster.size),
            random: Random = Random.Default,
        ): UndercoverGame {
            val err = UndercoverRules.validate(roster.size, roleConfig)
            require(err == null) { err ?: "开局参数不合法" }
            require(wordPair.civilian.isNotBlank() && wordPair.undercover.isNotBlank()) { "词组不能为空" }

            val roleDeck = buildList {
                repeat(roleConfig.civilianCount(roster.size)) { add(UndercoverRole.CIVILIAN) }
                repeat(roleConfig.undercoverCount) { add(UndercoverRole.UNDERCOVER) }
                repeat(roleConfig.whiteboardCount) { add(UndercoverRole.WHITEBOARD) }
            }.shuffled(random)

            val players = roster.mapIndexed { index, profile ->
                val seat = index + 1
                val role = roleDeck[index]
                val secretWord = when (role) {
                    UndercoverRole.CIVILIAN -> wordPair.civilian.trim()
                    UndercoverRole.UNDERCOVER -> wordPair.undercover.trim()
                    UndercoverRole.WHITEBOARD -> ""
                }
                UndercoverPlayer(
                    seat = seat,
                    id = profile.id,
                    name = profile.name,
                    avatarPath = profile.avatarPath,
                    role = role,
                    word = secretWord,
                    alive = true,
                )
            }

            return UndercoverGame(
                round = 1,
                phase = UndercoverPhase.DESCRIBE,
                players = players,
                civilianWord = wordPair.civilian.trim(),
                undercoverWord = wordPair.undercover.trim(),
                category = wordPair.category,
                speakingOrder = rollSpeakingOrder(players.map { it.seat }, random),
            )
        }
    }
}

@Serializable
data class SeatProfile(
    val id: String,
    val name: String,
    val avatarPath: String? = null,
)
