package com.feature.undercover.engine

import com.core.ai.entity.IAI
import com.core.ai.isTimeoutLike
import com.core.ai.model.ChatMessage
import com.core.ai.model.TokenCounter
import com.core.ai.model.TokenUsage
import com.core.ai.structured.decide
import com.feature.undercover.decision.UndercoverDecisions
import com.feature.undercover.game.SpeechLength
import com.feature.undercover.game.TurnLimit
import com.feature.undercover.game.UndercoverGame
import com.feature.undercover.game.UndercoverPhase
import com.feature.undercover.game.UndercoverPlayer
import com.feature.undercover.game.UndercoverRole
import com.feature.undercover.prompt.UndercoverPrompt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.random.Random

/** 一位 AI 玩家在牌桌上的运行实例。human 座位只占位、通过 [HumanTurnRequest] 交由用户操作。 */
data class UndercoverSeatAgent(
    val friendId: String,
    val model: String,
    val thinkingEnabled: Boolean,
    val ai: IAI? = null,
    val personaPrompt: String = "",
)

sealed interface HumanTurnRequest {
    val seat: Int

    data class Speak(
        override val seat: Int,
        val round: Int,
        val isPk: Boolean,
        val deferred: CompletableDeferred<String>,
    ) : HumanTurnRequest

    data class Vote(
        override val seat: Int,
        val round: Int,
        val isPk: Boolean,
        val candidates: List<Int>,
        val deferred: CompletableDeferred<Int>,
    ) : HumanTurnRequest

    data class WhiteboardGuess(
        override val seat: Int,
        val round: Int,
        val deferred: CompletableDeferred<String>,
    ) : HumanTurnRequest
}

class UndercoverStepFailedException(
    val seat: Int?,
    val stepTitle: String,
    cause: Throwable,
) : Exception("$stepTitle：${cause.message ?: cause::class.simpleName}", cause)

/**
 * 谁是卧底游戏导演：串行推动各轮发言（带逐字流式），并发隐秘收集投票，并协同人类输入与胜负揭示。
 */
class UndercoverDirector(
    private val agents: Map<Int, UndercoverSeatAgent>,
    private val random: Random = Random.Default,
    private val clock: () -> Long = System::currentTimeMillis,
    private val speechLength: SpeechLength = SpeechLength.STANDARD,
    private val turnLimit: TurnLimit = TurnLimit.STANDARD,
    private val customPrompt: String? = null,
    private val onProgress: suspend (UndercoverProgress) -> Unit = {},
    private val onTranscript: suspend (UndercoverTable) -> Unit = {},
    private val onLive: suspend (UndercoverLive?) -> Unit = {},
    private val onHumanTurn: suspend (HumanTurnRequest?) -> Unit = {},
    private val awaitSpeechCatchUp: suspend (UndercoverTable) -> Unit = {},
) {
    /** 保存开局后的完整游戏直到分出胜负；每次阶段推进都通过 [onUpdate] 回调，方便落库。 */
    suspend fun play(
        initial: UndercoverTable,
        onUpdate: suspend (UndercoverTable) -> Unit = {},
    ): UndercoverTable {
        var current = ensureOpeningAnnouncement(initial)
        if (current !== initial) {
            onTranscript(current)
            onUpdate(current)
        }

        while (!current.game.isFinished) {
            current = when (current.game.phase) {
                UndercoverPhase.DESCRIBE,
                UndercoverPhase.TIE_PK_DESCRIBE -> runDescribePhase(current, onUpdate)
                UndercoverPhase.VOTE,
                UndercoverPhase.TIE_PK_VOTE -> runVotePhase(current)
                UndercoverPhase.WHITEBOARD_GUESS -> runWhiteboardGuessPhase(current)
                UndercoverPhase.FINISHED -> current
            }
            if (!current.game.isFinished) {
                current = maybeAnnounceRoundHeader(current)
            }
            onTranscript(current)
            onUpdate(current)
            awaitSpeechCatchUp(current)
        }

        current = ensureFinalReveal(current)
        onTranscript(current)
        onUpdate(current)
        return current
    }

    private fun ensureOpeningAnnouncement(table: UndercoverTable): UndercoverTable {
        val g = table.game
        val hasOpen = table.transcript.any { it.round == 1 && it.kind == UndercoverMsgKind.SYSTEM }
        if (hasOpen) return table
        val uc = g.players.count { it.role == UndercoverRole.UNDERCOVER }
        val wb = g.players.count { it.role == UndercoverRole.WHITEBOARD }
        val orderText = g.speakingOrder.joinToString(" → ") { "${it}号" }
        val text = buildString {
            append("游戏开始！本局 ${g.players.size} 人（平民 ${g.players.size - uc - wb}、卧底 $uc")
            if (wb > 0) append("、白板 $wb")
            append("）。底牌已秘密发放。\n第 1 轮随机发言顺序：$orderText。")
        }
        return table.append(
            UndercoverMessage(
                round = 1,
                phase = g.phase,
                kind = UndercoverMsgKind.SYSTEM,
                text = text,
                createdAt = clock(),
            )
        )
    }

    private fun maybeAnnounceRoundHeader(table: UndercoverTable): UndercoverTable {
        val g = table.game
        if (g.phase != UndercoverPhase.DESCRIBE) return table
        val already = table.transcript.any {
            it.round == g.round && it.phase == UndercoverPhase.DESCRIBE && it.kind == UndercoverMsgKind.SYSTEM
        }
        if (already) return table
        val orderText = g.speakingOrder.joinToString(" → ") { "${it}号" }
        return table.append(
            UndercoverMessage(
                round = g.round,
                phase = g.phase,
                kind = UndercoverMsgKind.SYSTEM,
                text = "进入第 ${g.round} 轮，存活 ${g.alivePlayers.size} 人。随机发言顺序：$orderText。",
                createdAt = clock(),
            )
        )
    }

    private suspend fun runDescribePhase(
        initial: UndercoverTable,
        onUpdate: suspend (UndercoverTable) -> Unit,
    ): UndercoverTable {
        var table = initial
        val isPk = table.game.phase == UndercoverPhase.TIE_PK_DESCRIBE
        val total = table.game.speakingOrder.size
        while (table.game.phase == UndercoverPhase.DESCRIBE || table.game.phase == UndercoverPhase.TIE_PK_DESCRIBE) {
            val seat = table.game.nextSpeaker() ?: break
            val player = table.game.player(seat) ?: break
            val doneCount = table.game.spokenSeats.size + 1
            onProgress(UndercoverProgress(table.game.round, table.game.phase, doneCount, total, seat = seat))

            val (speech, reasoning, usage) = obtainSpeech(table, player, isPk)
            val msgKind = if (isPk) UndercoverMsgKind.PK_SPEECH else UndercoverMsgKind.SPEECH
            val nextGame = table.game.recordSpeech(seat)
            table = table
                .copy(game = nextGame)
                .append(
                    UndercoverMessage(
                        round = table.game.round,
                        phase = if (isPk) UndercoverPhase.TIE_PK_DESCRIBE else UndercoverPhase.DESCRIBE,
                        seat = seat,
                        kind = msgKind,
                        text = speech,
                        reasoning = reasoning,
                        usage = StoredTokenUsage.from(usage),
                        createdAt = clock(),
                    )
                )
            onTranscript(table)
            onUpdate(table)
        }
        return table
    }

    private suspend fun obtainSpeech(
        table: UndercoverTable,
        player: UndercoverPlayer,
        isPk: Boolean,
    ): Triple<String, String, TokenUsage> {
        if (player.isHuman) {
            val deferred = CompletableDeferred<String>()
            onHumanTurn(HumanTurnRequest.Speak(seat = player.seat, round = table.game.round, isPk = isPk, deferred = deferred))
            return try {
                val raw = deferred.await().trim().ifEmpty { "这轮我暂时没有更多线索补充。" }
                Triple(raw, "", TokenUsage.EMPTY)
            } finally {
                withContext(NonCancellable) { onHumanTurn(null) }
            }
        }

        val agent = agents[player.seat]
            ?: throw UndercoverStepFailedException(player.seat, "读取玩家配置失败", IllegalStateException("找不到 ${player.seat} 号模型"))
        val ai = agent.ai
            ?: throw UndercoverStepFailedException(player.seat, "模型未就绪", IllegalStateException("${player.name} 对应的 AI 厂商暂未配置"))

        val system = UndercoverPrompt.systemPrompt(
            player = player,
            game = table.game,
            personaPrompt = agent.personaPrompt,
            speechLength = speechLength,
            customPrompt = customPrompt,
        )
        val taskText = if (isPk) {
            UndercoverPrompt.pkDescribeTask(table.game, player.seat)
        } else {
            UndercoverPrompt.describeTask(table.game, player.seat)
        }
        val history = UndercoverPrompt.buildHistory(player.seat, table.transcript, table.game.players)
        val messages = appendTaskPrompt(history, taskText)

        return try {
            withTimeout(turnLimit.seconds * 1000L) {
                val content = StringBuilder()
                val reasoning = StringBuilder()
                var measuredUsage: TokenUsage? = null
                ai.chatStream(
                    messages = messages,
                    model = agent.model,
                    systemPrompt = system,
                    enableThinking = agent.thinkingEnabled,
                    jsonMode = false,
                ).collect { delta ->
                    if (delta.content.isNotEmpty()) content.append(delta.content)
                    if (delta.reasoning.isNotEmpty()) reasoning.append(delta.reasoning)
                    if (delta.usage != null) measuredUsage = delta.usage
                    onLive(
                        UndercoverLive(
                            seat = player.seat,
                            round = table.game.round,
                            phase = table.game.phase,
                            content = content.toString(),
                            reasoning = reasoning.toString(),
                        )
                    )
                }
                val finalSpeech = sanitizeSpeech(content.toString(), player.word)
                val usage = measuredUsage ?: TokenUsage(
                    input = TokenCounter.estimateInput(messages, system),
                    output = TokenCounter.estimate(finalSpeech),
                    estimated = true,
                )
                Triple(finalSpeech, reasoning.toString().trim(), usage)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Throwable) {
            if (err.isTimeoutLike()) {
                // 超时降级一次不带思考的短请求兜底
                val fallbackReply = runCatching {
                    withTimeout(25_000L) {
                        ai.chatWithUsage(
                            messages = messages,
                            model = agent.model,
                            systemPrompt = system,
                            enableThinking = false,
                        )
                    }
                }.getOrNull()
                if (fallbackReply != null && fallbackReply.text.isNotBlank()) {
                    return Triple(sanitizeSpeech(fallbackReply.text, player.word), "", fallbackReply.usage)
                }
            }
            throw UndercoverStepFailedException(player.seat, "${player.seat}号 ${player.name} 发言失败", err)
        } finally {
            withContext(NonCancellable) { onLive(null) }
        }
    }

    private suspend fun runVotePhase(table: UndercoverTable): UndercoverTable {
        val game = table.game
        val isPk = game.phase == UndercoverPhase.TIE_PK_VOTE
        val voters = game.eligibleVoters()
        onProgress(UndercoverProgress(game.round, game.phase, 0, voters.size))

        val aiVoters = voters.filter { seat -> game.player(seat)?.isHuman != true }
        val humanVoter = voters.firstOrNull { seat -> game.player(seat)?.isHuman == true }

        val gate = Semaphore(4)
        val aiVotes = coroutineScope {
            val aiJobs = aiVoters.map { voterSeat ->
                async {
                    gate.withPermit {
                        collectAiVote(table, voterSeat, isPk)
                    }
                }
            }
            val humanVoteDeferred = humanVoter?.let { hSeat ->
                async {
                    val allowed = game.validTargetsFor(hSeat)
                    val deferred = CompletableDeferred<Int>()
                    onHumanTurn(HumanTurnRequest.Vote(hSeat, game.round, isPk, allowed, deferred))
                    val target = try {
                        deferred.await().takeIf { it in allowed } ?: allowed.first()
                    } finally {
                        withContext(NonCancellable) { onHumanTurn(null) }
                    }
                    AiVoteResult(seat = hSeat, target = target, thought = "", reasoning = "", usage = TokenUsage.EMPTY)
                }
            }
            val list = aiJobs.awaitAll().toMutableList()
            if (humanVoteDeferred != null) list += humanVoteDeferred.await()
            list.toList()
        }

        val votesMap = aiVotes.associate { it.seat to it.target }
        val nextGame = game.submitVotes(votesMap, random)
        val roundResult = nextGame.roundResults.last()

        var updated = table.copy(game = nextGame)
        aiVotes.sortedBy { it.seat }.forEach { v ->
            val targetName = game.player(v.target)?.name.orEmpty()
            val thoughtText = if (v.thought.isNotBlank()) "投给 ${v.target}号 $targetName：${v.thought}" else "投给 ${v.target}号 $targetName"
            if (v.seat != humanVoter || v.usage != TokenUsage.EMPTY) {
                updated = updated.append(
                    UndercoverMessage(
                        round = game.round,
                        phase = game.phase,
                        seat = v.seat,
                        kind = UndercoverMsgKind.VOTE_THOUGHT,
                        text = thoughtText,
                        reasoning = v.reasoning,
                        usage = StoredTokenUsage.from(v.usage),
                        createdAt = clock(),
                    )
                )
            }
        }

        val tallyDetail = aiVotes.sortedBy { it.seat }
            .joinToString("，") { "${it.seat}号→${it.target}号" }
        val announce = buildString {
            append(if (isPk) "第 ${game.round} 轮 PK 投票结果：" else "第 ${game.round} 轮投票结果：")
            append(tallyDetail).append("。\n")
            append(roundResult.summary)
            if (nextGame.phase == UndercoverPhase.TIE_PK_DESCRIBE) {
                val orderText = nextGame.speakingOrder.joinToString(" → ") { "${it}号" }
                append("\nPK 发言顺序：$orderText。")
            } else if (nextGame.phase == UndercoverPhase.WHITEBOARD_GUESS) {
                val wbSeat = nextGame.pendingWhiteboardSeat
                append("\n身份揭晓：${wbSeat}号是【白板】，获得 1 次爆词反杀机会！")
            } else if (!nextGame.isFinished && roundResult.eliminatedSeat != null) {
                append("（身份暂不公开，游戏继续）")
            }
        }
        return updated.append(
            UndercoverMessage(
                round = game.round,
                phase = game.phase,
                kind = UndercoverMsgKind.SYSTEM,
                text = announce,
                createdAt = clock(),
            )
        )
    }

    private suspend fun collectAiVote(table: UndercoverTable, voterSeat: Int, isPk: Boolean): AiVoteResult {
        val game = table.game
        val player = game.player(voterSeat)!!
        val agent = agents[voterSeat]
            ?: throw UndercoverStepFailedException(voterSeat, "读取玩家配置失败", IllegalStateException("找不到 ${voterSeat} 号模型"))
        val ai = agent.ai
            ?: throw UndercoverStepFailedException(voterSeat, "模型未就绪", IllegalStateException("${player.name} AI 厂商未配置"))

        val validTargets = game.validTargetsFor(voterSeat)
        val system = UndercoverPrompt.systemPrompt(player, game, agent.personaPrompt, speechLength, customPrompt)
        val history = UndercoverPrompt.buildHistory(voterSeat, table.transcript, game.players)
        val messages = appendTaskPrompt(history, UndercoverPrompt.voteTask(game, voterSeat, validTargets, isPk))

        return try {
            withTimeout(turnLimit.seconds * 1000L) {
                val outcome = ai.decide(
                    messages = messages,
                    model = agent.model,
                    spec = UndercoverDecisions.voteSpec(validTargets),
                    fallback = {
                        com.feature.undercover.decision.UndercoverVoteChoice(
                            target = validTargets.random(random),
                            reason = "局势胶着，按直觉投票试探。",
                        )
                    },
                    systemPrompt = system,
                    enableThinking = agent.thinkingEnabled,
                )
                AiVoteResult(
                    seat = voterSeat,
                    target = outcome.value.target,
                    thought = outcome.value.reason.trim(),
                    reasoning = outcome.reasoning.trim(),
                    usage = outcome.usage,
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Throwable) {
            throw UndercoverStepFailedException(voterSeat, "${player.seat}号 ${player.name} 投票失败", err)
        }
    }

    private suspend fun runWhiteboardGuessPhase(table: UndercoverTable): UndercoverTable {
        val game = table.game
        val wbSeat = game.pendingWhiteboardSeat ?: return table
        val player = game.player(wbSeat) ?: return table
        onProgress(UndercoverProgress(game.round, UndercoverPhase.WHITEBOARD_GUESS, 1, 1, seat = wbSeat))

        val (guessWord, reason, usage) = if (player.isHuman) {
            val deferred = CompletableDeferred<String>()
            onHumanTurn(HumanTurnRequest.WhiteboardGuess(wbSeat, game.round, deferred))
            val ans = try {
                deferred.await().trim().ifEmpty { "跳过猜测" }
            } finally {
                withContext(NonCancellable) { onHumanTurn(null) }
            }
            Triple(ans, "", TokenUsage.EMPTY)
        } else {
            val agent = agents[wbSeat]
            val ai = agent?.ai
            if (agent == null || ai == null) {
                Triple("放弃猜测", "", TokenUsage.EMPTY)
            } else {
                val system = UndercoverPrompt.systemPrompt(player, game, agent.personaPrompt, speechLength, customPrompt)
                val history = UndercoverPrompt.buildHistory(wbSeat, table.transcript, game.players)
                val messages = appendTaskPrompt(history, UndercoverPrompt.whiteboardGuessTask(game))
                val outcome = ai.decide(
                    messages = messages,
                    model = agent.model,
                    spec = UndercoverDecisions.whiteboardGuessSpec(),
                    fallback = { com.feature.undercover.decision.UndercoverWordGuess(guess = "未知", reason = "线索不足") },
                    systemPrompt = system,
                    enableThinking = agent.thinkingEnabled,
                )
                Triple(outcome.value.guess.trim(), outcome.value.reason.trim(), outcome.usage)
            }
        }

        val nextGame = game.submitWhiteboardGuess(guessWord, random)
        val hit = nextGame.winner == com.feature.undercover.game.UndercoverWinner.WHITEBOARD
        var updated = table.copy(game = nextGame).append(
            UndercoverMessage(
                round = game.round,
                phase = UndercoverPhase.WHITEBOARD_GUESS,
                seat = wbSeat,
                kind = UndercoverMsgKind.WHITEBOARD_GUESS,
                text = "我猜平民词是：「$guessWord」",
                reasoning = reason,
                usage = StoredTokenUsage.from(usage),
                createdAt = clock(),
            )
        )
        updated = updated.append(
            UndercoverMessage(
                round = game.round,
                phase = UndercoverPhase.WHITEBOARD_GUESS,
                kind = UndercoverMsgKind.SYSTEM,
                text = if (hit) "命中平民底牌！${wbSeat}号白板爆词反杀成功！" else "遗憾，未猜中平民底牌。",
                createdAt = clock(),
            )
        )
        return updated
    }

    private fun ensureFinalReveal(table: UndercoverTable): UndercoverTable {
        val g = table.game
        val winner = g.winner ?: return table
        val marker = "对局结束，底牌揭晓"
        if (table.transcript.lastOrNull()?.text?.contains(marker) == true) return table
        val rolesSummary = g.players.joinToString("\n") { p ->
            val wordText = if (p.word.isBlank()) "无词" else p.word
            "• ${p.seat}号 ${p.name}：${p.role.label}（$wordText）"
        }
        val text = "$marker：${winner.label}！\n平民词：「${g.civilianWord}」  卧底词：「${g.undercoverWord}」\n$rolesSummary"
        return table.append(
            UndercoverMessage(
                round = g.round,
                phase = UndercoverPhase.FINISHED,
                kind = UndercoverMsgKind.SYSTEM,
                text = text,
                createdAt = clock(),
            )
        )
    }

    private fun appendTaskPrompt(history: List<ChatMessage>, task: String): List<ChatMessage> {
        val last = history.lastOrNull()
        return if (last != null && last.role == "user") {
            history.dropLast(1) + last.copy(content = "${last.content}\n\n$task")
        } else {
            history + ChatMessage(role = "user", content = task)
        }
    }

    /** 清洗 AI 输出：去除意外包含的原词字样或舞台括号（保底规则安全）。 */
    private fun sanitizeSpeech(raw: String, secretWord: String): String {
        var clean = raw.trim()
        if (secretWord.isNotBlank()) {
            // 若模型犯规直接完整说出底牌，用脱敏星号替换防止整局坏掉
            clean = clean.replace(secretWord, "「某个词」", ignoreCase = true)
        }
        return clean.ifBlank { "这轮我的提示先说到这里，大家继续盘。" }
    }

    private data class AiVoteResult(
        val seat: Int,
        val target: Int,
        val thought: String,
        val reasoning: String,
        val usage: TokenUsage,
    )
}
