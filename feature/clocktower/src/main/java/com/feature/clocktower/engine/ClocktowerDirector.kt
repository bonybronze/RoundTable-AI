package com.feature.clocktower.engine

import com.core.ai.entity.IAI
import com.core.ai.isTimeoutLike
import com.core.ai.model.ChatMessage
import com.core.ai.model.ChatReply
import com.core.ai.model.ThinkTagSplitter
import com.core.ai.model.TokenCounter
import com.core.ai.model.TokenUsage
import com.core.ai.structured.StructuredOutcome
import com.core.ai.structured.StructuredSpec
import com.core.ai.structured.decide
import com.core.table.NudgeBatchAnchor
import com.core.table.SpeechDegeneration
import com.core.table.TablePacing
import com.core.table.TableTokenUsage
import com.core.table.TableVisibility
import com.core.table.ThinkingBubbleCoordinator
import com.core.table.TurnKind
import com.core.table.windowedAsync
import com.feature.clocktower.decision.ClocktowerDecisions
import com.feature.clocktower.game.ClocktowerGame
import com.feature.clocktower.game.ClocktowerPhase
import com.feature.clocktower.game.ClocktowerPlayer
import com.feature.clocktower.game.ClocktowerRole
import com.feature.clocktower.game.ClocktowerTeam
import com.feature.clocktower.prompt.ClocktowerPrompt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Collections
import java.util.LinkedHashSet
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

/** 轮到人类操作时附加给 UI 的结构化上下文（经 TableHumanSeatAI 统一挂起提交）。 */
sealed interface ClocktowerHumanRequest {
    val seat: Int
    val day: Int
    val phase: ClocktowerPhase

    data class NightTarget(
        override val seat: Int,
        override val day: Int,
        override val phase: ClocktowerPhase,
        val role: ClocktowerRole,
        val title: String,
        val validTargets: List<Int>,
    ) : ClocktowerHumanRequest

    data class NightPair(
        override val seat: Int,
        override val day: Int,
        override val phase: ClocktowerPhase,
        val role: ClocktowerRole,
        val validTargets: List<Int>,
    ) : ClocktowerHumanRequest

    data class WhisperPick(
        override val seat: Int,
        override val day: Int,
        override val phase: ClocktowerPhase,
        val candidates: List<Int>,
        val titleOverride: String? = null,
        val subtitleOverride: String? = null,
    ) : ClocktowerHumanRequest

    data class WhisperSay(
        override val seat: Int,
        override val day: Int,
        override val phase: ClocktowerPhase,
        val partnerSeat: Int,
        val partnerName: String,
        val roomDesc: String? = null,
        val turnRound: Int = 1,
        val canEndRoom: Boolean = false,
    ) : ClocktowerHumanRequest

    data class WhisperInviteConfirm(
        override val seat: Int,
        override val day: Int,
        override val phase: ClocktowerPhase,
        val inviterSeat: Int,
        val inviterName: String,
        val promptTitle: String? = null,
        val promptBody: String? = null,
        val acceptLabel: String = "同意进入私聊",
        val declineLabel: String = "婉拒私聊",
    ) : ClocktowerHumanRequest

    data class SlayerShot(
        override val seat: Int,
        override val day: Int,
        override val phase: ClocktowerPhase,
        val candidates: List<Int>,
    ) : ClocktowerHumanRequest

    data class PublicSpeech(
        override val seat: Int,
        override val day: Int,
        override val phase: ClocktowerPhase,
        val promptHint: String? = null,
    ) : ClocktowerHumanRequest

    data class Nomination(
        override val seat: Int,
        override val day: Int,
        override val phase: ClocktowerPhase,
        val nominees: List<Int>,
    ) : ClocktowerHumanRequest

    data class ClockwiseVote(
        override val seat: Int,
        override val day: Int,
        override val phase: ClocktowerPhase,
        val nominatorSeat: Int,
        val nomineeSeat: Int,
        val yesSoFar: Int,
        val requiredVotes: Int,
        val isGhostVote: Boolean,
        val mustAbstainByButler: Boolean,
    ) : ClocktowerHumanRequest

    data class StorytellerInfo(
        override val seat: Int,
        override val day: Int,
        override val phase: ClocktowerPhase,
        val targetName: String,
        val roleTitle: String,
        val teamLabel: String,
        val abilitySummary: String,
        val statusSummary: String,
        val isHealthyAndSober: Boolean,
        val contextSummary: String,
        val suggestedInfo: String,
    ) : ClocktowerHumanRequest
}

class ClocktowerDirector(
    private val agents: Map<Int, ClocktowerSeatAgent>,
    private val random: Random = Random.Default,
    private val clock: () -> Long = System::currentTimeMillis,
    private val pacing: TablePacing = TablePacing(),
    private val customPrompt: String? = null,
    private val streamIntervalMs: Long = 80L,
    private val duskPauseMs: Long = 2_000L,
    private val controls: ClocktowerLiveControls? = null,
    private val storytellerAi: IAI? = null,
    private val whisperDurationMs: Long? = null,
    private val whisperMaxRounds: Int? = null,
    private val publicDurationMs: Long? = null,
    private val onProgress: suspend (ClocktowerProgress) -> Unit = {},
    private val onTranscript: suspend (ClocktowerTable) -> Unit = {},
    private val onLive: suspend (ClocktowerLive?) -> Unit = {},
    private val onHumanRequest: suspend (ClocktowerHumanRequest?) -> Unit = {},
    private val awaitSpeechCatchUp: suspend (ClocktowerTable) -> Unit = {},
) {
    private val bubbleCoordinator = ThinkingBubbleCoordinator()

    private fun effectiveWhisperBudgetMs(): Long = (whisperDurationMs ?: when (pacing.currentLimit.speechSeconds) {
        0 -> 300_000L
        in 1..60 -> 120_000L
        in 61..100 -> 180_000L
        else -> 240_000L
    }).coerceAtLeast(1_000L)

    private fun effectivePublicBudgetMs(): Long = (publicDurationMs ?: when (pacing.currentLimit.speechSeconds) {
        0 -> 300_000L
        in 1..60 -> 120_000L
        in 61..100 -> 180_000L
        else -> 240_000L
    }).coerceAtLeast(1_000L)

    private suspend fun runPhaseInterruptible(
        deadlineMs: Long?,
        block: suspend () -> Unit,
    ) {
        val startEpoch = controls?.advanceEpoch?.value
        try {
            coroutineScope {
                val workJob = launch { block() }
                val watcherJob = launch {
                    val timerJob = deadlineMs?.let { dl ->
                        launch {
                            val remaining = (dl - System.currentTimeMillis()).coerceAtLeast(1L)
                            delay(remaining)
                            workJob.cancel()
                        }
                    }
                    val advanceJob = controls?.let { ctrl ->
                        launch {
                            ctrl.advanceEpoch.first { it != startEpoch }
                            workJob.cancel()
                        }
                    }
                    workJob.join()
                    timerJob?.cancel()
                    advanceJob?.cancel()
                }
                workJob.join()
                watcherJob.cancel()
            }
        } catch (ce: CancellationException) {
            if (!currentCoroutineContext().isActive) throw ce
        }
    }

    suspend fun play(
        initial: ClocktowerTable,
        onUpdate: suspend (ClocktowerTable) -> Unit = {},
    ): ClocktowerTable {
        var current = initial
        while (!current.game.isFinished) {
            current = when (current.game.phase) {
                ClocktowerPhase.FIRST_NIGHT -> runFirstNight(current, onUpdate)
                ClocktowerPhase.DAWN_REPORT -> current.copy(game = current.game.copy(phase = ClocktowerPhase.DAY_WHISPER))
                ClocktowerPhase.DAY_WHISPER -> runWhisperPhase(current, onUpdate)
                ClocktowerPhase.DAY_PUBLIC -> runPublicSpeechPhase(current, onUpdate)
                ClocktowerPhase.DAY_NOMINATION,
                ClocktowerPhase.DAY_VOTE -> runNominationAndVotePhase(current, onUpdate)
                ClocktowerPhase.DUSK_EXECUTION -> runDusk(current, onUpdate)
                ClocktowerPhase.OTHER_NIGHT -> runOtherNight(current, onUpdate)
                ClocktowerPhase.FINISHED -> current
            }
        }
        return current
    }

    private suspend fun runFirstNight(
        initial: ClocktowerTable,
        onUpdate: suspend (ClocktowerTable) -> Unit,
    ): ClocktowerTable {
        var table = initial
        onProgress(ClocktowerProgress(day = 1, phase = ClocktowerPhase.FIRST_NIGHT, step = 0, total = 5, note = "首夜降临"))

        // 1. 爪牙互认环节：说书人先唤醒全部爪牙，指出谁是恶魔并互认同伴爪牙
        val minions = table.game.players.filter { it.effectiveRole.team == ClocktowerTeam.MINION }
        val demon = table.game.players.firstOrNull { it.isDemon }
        if (minions.isNotEmpty()) {
            onProgress(ClocktowerProgress(day = 1, phase = ClocktowerPhase.FIRST_NIGHT, step = 1, total = 5, note = "唤醒爪牙互认"))
            for (m in minions) {
                val fellowMinions = minions.filter { it.seat != m.seat }
                    .joinToString("、") { "${it.seat}号「${it.name}」(${it.effectiveRole.zhName})" }
                val demonLine = demon?.let { "${it.seat}号「${it.name}」" } ?: "暂无"
                val fellowLine = if (fellowMinions.isNotBlank()) "；其余爪牙同伴：$fellowMinions" else ""
                val suggested = "【首夜·爪牙互认】说书人指示你的恶魔是 $demonLine$fellowLine。"
                val minionMsg = resolveStorytellerDelivery(
                    table = table,
                    target = m,
                    roleTitle = m.effectiveRole.zhName,
                    teamLabel = m.effectiveRole.team.label,
                    abilitySummary = m.effectiveRole.abilitySummary,
                    contextSummary = "首夜唤醒爪牙：场上恶魔为 $demonLine$fellowLine",
                    suggestedInfo = suggested,
                )
                table = table.copy(game = table.game.appendStoryHint(m.seat, minionMsg))
                    .appendSecret(m.seat, minionMsg)
            }
            onTranscript(table)
        }

        // 2. 恶魔唤醒环节：说书人告知恶魔哪些座位是爪牙，以及三个场外善良伪装身份
        if (demon != null) {
            onProgress(ClocktowerProgress(day = 1, phase = ClocktowerPhase.FIRST_NIGHT, step = 2, total = 5, seat = demon.seat, note = "唤醒恶魔确认爪牙与伪装"))
            val minionText = if (minions.isNotEmpty()) {
                "你的爪牙队友是：${minions.joinToString("、") { "${it.seat}号「${it.name}」(${it.effectiveRole.zhName})" }}。"
            } else {
                "本局场上无爪牙同伴。"
            }
            val bluffText = if (table.game.demonBluffs.isNotEmpty()) {
                "场外三个不在场的善良伪装角色：${table.game.demonBluffs.joinToString("、") { it.zhName }}。"
            } else {
                "准备迎战善良阵营。"
            }
            val suggestedDemonMsg = "【首夜·恶魔密信】$minionText$bluffText"
            val demonMsg = resolveStorytellerDelivery(
                table = table,
                target = demon,
                roleTitle = demon.effectiveRole.zhName,
                teamLabel = demon.effectiveRole.team.label,
                abilitySummary = demon.effectiveRole.abilitySummary,
                contextSummary = "首夜唤醒恶魔：确认爪牙同伴与三个场外善良伪装身份",
                suggestedInfo = suggestedDemonMsg,
            )
            val g = table.game.appendStoryHint(demon.seat, demonMsg)
            table = table.copy(game = g).appendSecret(demon.seat, demonMsg)
            onTranscript(table)
        }

        // 3. 投毒者先手下毒
        val poisoner = table.game.alivePlayers.firstOrNull { it.effectiveRole == ClocktowerRole.POISONER }
        if (poisoner != null) {
            val targets = table.game.alivePlayers.filter { it.seat != poisoner.seat }.map { it.seat }
            val chosen = askSeatTarget(
                table = table,
                seat = poisoner.seat,
                targets = targets,
                allowPass = false,
                actionDesc = "首夜【投毒者】选择一名玩家下毒，使其能力失效。",
                humanBuilder = {
                    ClocktowerHumanRequest.NightTarget(
                        seat = poisoner.seat, day = 1, phase = ClocktowerPhase.FIRST_NIGHT,
                        role = ClocktowerRole.POISONER, title = "投毒者：选择今晚下毒目标", validTargets = targets,
                    )
                },
            )
            table = table.copy(game = table.game.applyPoison(chosen.value ?: targets.random(random)))
                .appendSecret(poisoner.seat, "【第 1 夜·投毒者】你向 ${chosen.value} 号下毒。", chosen.reasoning, chosen.usage)
            onTranscript(table)
        }

        // 4. 按首夜唤醒顺序分发信息 & 占卜师/管家选择目标
        val firstNightRoles = listOf(
            ClocktowerRole.WASHERWOMAN,
            ClocktowerRole.LIBRARIAN,
            ClocktowerRole.INVESTIGATOR,
            ClocktowerRole.CHEF,
            ClocktowerRole.EMPATH,
            ClocktowerRole.FORTUNE_TELLER,
            ClocktowerRole.BUTLER,
            ClocktowerRole.SPY,
        )
        for ((idx, role) in firstNightRoles.withIndex()) {
            val actor = table.game.alivePlayers.firstOrNull { it.apparentRole == role } ?: continue
            onProgress(ClocktowerProgress(1, ClocktowerPhase.FIRST_NIGHT, idx + 1, firstNightRoles.size, seat = actor.seat))
            table = executeInfoOrChoiceRole(table, actor, role)
            onTranscript(table)
        }

        val dawnGame = table.game.enterDawn(nightDeathSeat = null)
        table = table.copy(game = dawnGame).appendStoryteller(dawnGame.publicHistory.last())
        onTranscript(table)
        onUpdate(table)
        return table
    }

    private suspend fun runOtherNight(
        initial: ClocktowerTable,
        onUpdate: suspend (ClocktowerTable) -> Unit,
    ): ClocktowerTable {
        var table = initial
        val day = table.game.day
        onProgress(ClocktowerProgress(day, ClocktowerPhase.OTHER_NIGHT, 0, 5, note = "第 $day 夜降临"))

        // 1. 投毒者
        table.game.alivePlayers.firstOrNull { it.effectiveRole == ClocktowerRole.POISONER }?.let { poisoner ->
            val targets = table.game.alivePlayers.filter { it.seat != poisoner.seat }.map { it.seat }
            if (targets.isNotEmpty()) {
                val chosen = askSeatTarget(
                    table, poisoner.seat, targets, false,
                    "第 $day 夜【投毒者】选择今晚下毒目标。",
                ) {
                    ClocktowerHumanRequest.NightTarget(poisoner.seat, day, ClocktowerPhase.OTHER_NIGHT, ClocktowerRole.POISONER, "投毒者：选择今晚下毒目标", targets)
                }
                val target = chosen.value ?: targets.random(random)
                table = table.copy(game = table.game.applyPoison(target))
                    .appendSecret(poisoner.seat, "【第 $day 夜·投毒者】你向 $target 号下毒。", chosen.reasoning, chosen.usage)
                onTranscript(table)
            }
        }

        // 2. 僧侣保护
        table.game.alivePlayers.firstOrNull { it.apparentRole == ClocktowerRole.MONK }?.let { monk ->
            val targets = table.game.alivePlayers.filter { it.seat != monk.seat }.map { it.seat }
            if (targets.isNotEmpty()) {
                val chosen = askSeatTarget(
                    table, monk.seat, targets, false,
                    "第 $day 夜【僧侣】选择今晚保护的目标（不能选自己）。",
                ) {
                    ClocktowerHumanRequest.NightTarget(monk.seat, day, ClocktowerPhase.OTHER_NIGHT, ClocktowerRole.MONK, "僧侣：选择今晚保护目标", targets)
                }
                val target = chosen.value ?: targets.random(random)
                table = table.copy(game = table.game.applyMonkProtect(monk.seat, target))
                    .appendSecret(monk.seat, "【第 $day 夜·僧侣】你今晚守护了 $target 号。", chosen.reasoning, chosen.usage)
                onTranscript(table)
            }
        }

        // 3. 小恶魔下刀
        var nightDeath: Int? = null
        table.game.alivePlayers.firstOrNull { it.isDemon }?.let { imp ->
            val targets = table.game.alivePlayers.map { it.seat }
            val chosen = askSeatTarget(
                table, imp.seat, targets, false,
                "第 $day 夜【小恶魔】选择今晚要杀害的玩家（若选择自己自杀，将传位给存活爪牙）。",
            ) {
                ClocktowerHumanRequest.NightTarget(imp.seat, day, ClocktowerPhase.OTHER_NIGHT, ClocktowerRole.IMP, "小恶魔：选择今晚击杀目标", targets)
            }
            val target = chosen.value ?: targets.firstOrNull { it != imp.seat } ?: imp.seat
            val outcome = table.game.resolveImpKill(target, random)
            nightDeath = outcome.diedSeat
            table = table.copy(game = outcome.game)
                .appendSecret(imp.seat, "【第 $day 夜·小恶魔】你今晚选择了对 $target 号下手。", chosen.reasoning, chosen.usage)
            if (outcome.impPassSeat != null) {
                val heir = table.game.player(outcome.impPassSeat)
                val passMsg = resolveStorytellerDelivery(
                    table = table,
                    target = heir,
                    roleTitle = "新任小恶魔（原 ${heir.trueRole.zhName}）",
                    teamLabel = ClocktowerTeam.DEMON.label,
                    abilitySummary = ClocktowerRole.IMP.abilitySummary,
                    contextSummary = "原小恶魔夜间自杀，由 ${heir.seat}号「${heir.name}」继承恶魔身份",
                    suggestedInfo = "【紧急密信】原小恶魔夜间自杀，你已继承成为新的【小恶魔】！",
                )
                table = table.appendSecret(outcome.impPassSeat, passMsg)
            }
            onTranscript(table)

            // 守鸦人夜间死亡触发遗讯
            outcome.ravenkeeperTriggerSeat?.let { rkSeat ->
                val rkPlayer = table.game.player(rkSeat)
                val inspectTargets = table.game.players.filter { it.seat != rkSeat }.map { it.seat }
                val rkChoice = askSeatTarget(
                    table, rkSeat, inspectTargets, false,
                    "你在夜间倒下！发动【守鸦人】遗讯选择一名玩家查看其真实角色。",
                ) {
                    ClocktowerHumanRequest.NightTarget(rkSeat, day, ClocktowerPhase.OTHER_NIGHT, ClocktowerRole.RAVENKEEPER, "守鸦人：选择要查验的玩家", inspectTargets)
                }
                val inspected = rkChoice.value ?: inspectTargets.random(random)
                val inspectedPlayer = table.game.findPlayer(inspected)
                val suggestedRkInfo = table.game.computeNightInfo(rkSeat, targetA = inspected, random = random)
                val info = resolveStorytellerDelivery(
                    table = table,
                    target = rkPlayer,
                    roleTitle = rkPlayer.apparentRole.zhName,
                    teamLabel = rkPlayer.apparentRole.team.label,
                    abilitySummary = rkPlayer.apparentRole.abilitySummary,
                    contextSummary = "守鸦人夜间死亡并查验 ${inspected}号「${inspectedPlayer?.name ?: "${inspected}号"}」（真实角色：【${inspectedPlayer?.effectiveRole?.zhName ?: "未知"}】）",
                    suggestedInfo = suggestedRkInfo,
                )
                table = table.copy(game = table.game.appendStoryHint(rkSeat, info))
                    .appendSecret(rkSeat, info, rkChoice.reasoning, rkChoice.usage)
                onTranscript(table)
            }
        }

        if (table.game.isFinished) {
            table = table.appendStoryteller(table.game.winReason ?: table.game.winner!!.label)
            onTranscript(table)
            onUpdate(table)
            return table
        }

        // 4. 其余每夜信息角色（共情者 / 占卜师 / 管家 / 送葬者 / 间谍）
        val otherNightRoles = listOf(
            ClocktowerRole.EMPATH,
            ClocktowerRole.FORTUNE_TELLER,
            ClocktowerRole.BUTLER,
            ClocktowerRole.UNDERTAKER,
            ClocktowerRole.SPY,
        )
        for ((idx, role) in otherNightRoles.withIndex()) {
            val actor = table.game.alivePlayers.firstOrNull { it.apparentRole == role } ?: continue
            onProgress(ClocktowerProgress(day, ClocktowerPhase.OTHER_NIGHT, idx + 1, otherNightRoles.size, seat = actor.seat))
            table = executeInfoOrChoiceRole(table, actor, role)
            onTranscript(table)
        }

        val dawnGame = table.game.enterDawn(nightDeathSeat = nightDeath)
        table = table.copy(game = dawnGame).appendStoryteller(dawnGame.publicHistory.last())
        if (dawnGame.isFinished && dawnGame.winReason != null) {
            table = table.appendStoryteller(dawnGame.winReason)
        }
        onTranscript(table)
        onUpdate(table)
        return table
    }

    private suspend fun executeInfoOrChoiceRole(
        initial: ClocktowerTable,
        actor: ClocktowerPlayer,
        role: ClocktowerRole,
    ): ClocktowerTable {
        var table = initial
        val day = table.game.day
        val seat = actor.seat
        val others = table.game.players.filter { it.seat != seat }.map { it.seat }
        val aliveOthers = table.game.alivePlayers.filter { it.seat != seat }.map { it.seat }

        return when (role) {
            ClocktowerRole.FORTUNE_TELLER -> {
                val valid = table.game.players.map { it.seat }
                val pair = askPairTarget(table, seat, valid)
                val pa = table.game.findPlayer(pair.first)
                val pb = table.game.findPlayer(pair.second)
                val rhNote = table.game.redHerringSeat?.let { "；宿敌座位：${it}号" }.orEmpty()
                val suggested = table.game.computeNightInfo(seat, pair.first, pair.second, random)
                val info = resolveStorytellerDelivery(
                    table = table,
                    target = actor,
                    roleTitle = roleTitleForStoryteller(actor),
                    teamLabel = roleTeamForStoryteller(actor),
                    abilitySummary = roleAbilityForStoryteller(actor),
                    contextSummary = "占卜师查验 ${pair.first}号（${pa?.effectiveRole?.zhName ?: "?"}）与 ${pair.second}号（${pb?.effectiveRole?.zhName ?: "?"}）$rhNote",
                    suggestedInfo = suggested,
                )
                table.copy(game = table.game.appendStoryHint(seat, info))
                    .appendSecret(seat, info, pair.reasoning, pair.usage)
            }

            ClocktowerRole.BUTLER -> {
                if (aliveOthers.isEmpty()) return table
                val chosen = askSeatTarget(
                    table, seat, aliveOthers, false,
                    "第 $day 夜【管家】选择明天白天你的主人（只有在主人投赞成票时你才能投票）。",
                ) {
                    ClocktowerHumanRequest.NightTarget(seat, day, table.game.phase, ClocktowerRole.BUTLER, "管家：选择明日主人", aliveOthers)
                }
                val master = chosen.value ?: aliveOthers.random(random)
                table.copy(game = table.game.applyButlerMaster(seat, master))
                    .appendSecret(seat, "【第 $day 夜·管家】你选定 $master 号为明日主人。", chosen.reasoning, chosen.usage)
            }

            ClocktowerRole.UNDERTAKER -> {
                val exSeat = table.game.lastExecutedSeat ?: return table
                val exPlayer = table.game.findPlayer(exSeat)
                val suggested = table.game.computeNightInfo(seat, random = random)
                if (suggested.isBlank()) return table
                val info = resolveStorytellerDelivery(
                    table = table,
                    target = actor,
                    roleTitle = roleTitleForStoryteller(actor),
                    teamLabel = roleTeamForStoryteller(actor),
                    abilitySummary = roleAbilityForStoryteller(actor),
                    contextSummary = "今日处决 ${exSeat}号「${exPlayer?.name ?: "${exSeat}号"}」（真实身份：【${exPlayer?.trueRole?.zhName ?: "未知"}】）",
                    suggestedInfo = suggested,
                )
                table.copy(game = table.game.appendStoryHint(seat, info)).appendSecret(seat, info)
            }

            else -> {
                val suggested = table.game.computeNightInfo(seat, random = random)
                if (suggested.isBlank()) return table
                val info = resolveStorytellerDelivery(
                    table = table,
                    target = actor,
                    roleTitle = roleTitleForStoryteller(actor),
                    teamLabel = roleTeamForStoryteller(actor),
                    abilitySummary = roleAbilityForStoryteller(actor),
                    contextSummary = buildInfoRoleContext(table.game, actor),
                    suggestedInfo = suggested,
                )
                table.copy(game = table.game.appendStoryHint(seat, info)).appendSecret(seat, info)
            }
        }
    }

    private fun roleTitleForStoryteller(actor: ClocktowerPlayer): String =
        if (actor.trueRole == ClocktowerRole.DRUNK) {
            "${actor.apparentRole.zhName}（实际：酒鬼）"
        } else {
            actor.apparentRole.zhName
        }

    private fun roleTeamForStoryteller(actor: ClocktowerPlayer): String =
        if (actor.trueRole == ClocktowerRole.DRUNK) {
            "${actor.apparentRole.team.label}（伪装） / ${actor.trueRole.team.label}"
        } else {
            actor.apparentRole.team.label
        }

    private fun roleAbilityForStoryteller(actor: ClocktowerPlayer): String =
        if (actor.trueRole == ClocktowerRole.DRUNK) {
            "${actor.apparentRole.abilitySummary}（酒鬼全程醉酒，你可给出虚假信息误导他）"
        } else {
            actor.apparentRole.abilitySummary
        }

    private fun buildInfoRoleContext(game: ClocktowerGame, actor: ClocktowerPlayer): String =
        when (actor.apparentRole) {
            ClocktowerRole.WASHERWOMAN -> {
                val towns = game.players.filter { it.seat != actor.seat && it.effectiveRole.team == ClocktowerTeam.TOWNSFOLK }
                    .joinToString("、") { "${it.seat}号(${it.effectiveRole.zhName})" }
                "在场其他镇民：${towns.ifBlank { "无" }}"
            }
            ClocktowerRole.LIBRARIAN -> {
                val outsiders = game.players.filter { it.seat != actor.seat && it.trueRole.team == ClocktowerTeam.OUTSIDER }
                    .joinToString("、") { "${it.seat}号(${it.trueRole.zhName})" }
                "在场其他外来者：${outsiders.ifBlank { "无" }}"
            }
            ClocktowerRole.INVESTIGATOR -> {
                val minions = game.players.filter { it.seat != actor.seat && it.effectiveRole.team == ClocktowerTeam.MINION }
                    .joinToString("、") { "${it.seat}号(${it.effectiveRole.zhName})" }
                "在场爪牙：${minions.ifBlank { "无" }}"
            }
            ClocktowerRole.CHEF -> {
                val evils = game.players.filter { it.isEvil || it.trueRole == ClocktowerRole.RECLUSE }
                    .joinToString("、") { "${it.seat}号(${it.effectiveRole.zhName})" }
                "邪恶与陌客座位：$evils"
            }
            ClocktowerRole.EMPATH -> {
                val (prev, next) = game.aliveNeighborsOf(actor.seat)
                val desc = listOfNotNull(prev, next).distinctBy { it.seat }
                    .joinToString("、") { "${it.seat}号「${it.name}」(${it.effectiveRole.zhName})" }
                "存活邻座：$desc"
            }
            ClocktowerRole.SPY -> "夜间向间谍展示当前魔典状态，可直接发送或调整补充"
            else -> "说书人向 ${actor.seat}号「${actor.name}」发送夜间信息"
        }

    private suspend fun resolveStorytellerDelivery(
        table: ClocktowerTable,
        target: ClocktowerPlayer,
        roleTitle: String,
        teamLabel: String,
        abilitySummary: String,
        contextSummary: String,
        suggestedInfo: String,
    ): String {
        val ai = storytellerAi ?: return suggestedInfo
        if (!table.game.humanStoryteller) return suggestedInfo
        val statusParts = buildList {
            add(if (target.alive) "存活" else "已死亡")
            when {
                target.trueRole == ClocktowerRole.DRUNK && target.poisoned ->
                    add("酒鬼醉酒且中毒（技能失效）")
                target.trueRole == ClocktowerRole.DRUNK ->
                    add("酒鬼醉酒中（信息可误导）")
                target.poisoned ->
                    add("已中毒（技能失效，建议给出错误信息）")
                else -> add("清醒健康")
            }
            if (target.protectedTonight) add("受僧侣保护")
        }
        val req = ClocktowerHumanRequest.StorytellerInfo(
            seat = target.seat,
            day = table.game.day,
            phase = table.game.phase,
            targetName = target.name,
            roleTitle = roleTitle,
            teamLabel = teamLabel,
            abilitySummary = abilitySummary,
            statusSummary = statusParts.joinToString(" · "),
            isHealthyAndSober = table.game.isSoberAndHealthy(target.seat),
            contextSummary = contextSummary,
            suggestedInfo = suggestedInfo,
        )
        onProgress(
            ClocktowerProgress(
                day = table.game.day,
                phase = table.game.phase,
                step = 0,
                total = 0,
                seat = target.seat,
                note = "说书人向 ${target.seat}号「${target.name}」发送信息",
            ),
        )
        onHumanRequest(req)
        return try {
            val reply = ai.chat(
                messages = listOf(ChatMessage.user(suggestedInfo)),
                model = "human",
                jsonMode = false,
            )
            reply.trim().ifBlank { suggestedInfo }
        } finally {
            onHumanRequest(null)
        }
    }

    private suspend fun runWhisperPhase(
        initial: ClocktowerTable,
        onUpdate: suspend (ClocktowerTable) -> Unit,
    ): ClocktowerTable {
        var table = initial
        val day = table.game.day
        val budgetMs = effectiveWhisperBudgetMs()
        val deadlineMs = System.currentTimeMillis() + budgetMs
        val maxRounds = (whisperMaxRounds ?: 8).coerceAtLeast(1)
        // 仅记录本天明确“婉拒”自己的对象避免反复骚扰；已经私聊过的对象不禁止再次邀约
        val declinedPartners = mutableMapOf<Int, MutableSet<Int>>()
        val whisperCountToday = mutableMapOf<Int, Int>()
        val allPairsToday = mutableListOf<Pair<Int, Int>>()
        val allRoomsToday = mutableListOf<List<Int>>()
        val tableMutex = Mutex()

        // 仅允许人类点击“回广场”主动中断；计时器只作为下一轮是否继续开的软上限，绝不半途掐断进行中的密室对话
        runPhaseInterruptible(deadlineMs = null) {
            for (round in 1..maxRounds) {
                if (round > 1 && System.currentTimeMillis() >= deadlineMs) break
                val alive = table.game.alivePlayers.map { it.seat }
                val roundLabel = if (whisperMaxRounds != null && maxRounds > 1) {
                    "第 $round/$maxRounds 轮私聊 · 选择对象"
                } else {
                    "第 $round 轮自由私聊 · 选择对象"
                }
                onProgress(
                    ClocktowerProgress(
                        day = day,
                        phase = ClocktowerPhase.DAY_WHISPER,
                        step = 0,
                        total = alive.size,
                        seats = alive,
                        note = roundLabel,
                        deadlineMs = deadlineMs,
                    ),
                )

                val invites = windowedAsync(
                    items = alive,
                    window = 3,
                    nudgeEpoch = pacing.nudgeEpoch.value,
                    onTick = { done, total, pending ->
                        onProgress(
                            ClocktowerProgress(
                                day = day,
                                phase = ClocktowerPhase.DAY_WHISPER,
                                step = done,
                                total = total,
                                seats = pending,
                                note = roundLabel,
                                deadlineMs = deadlineMs,
                            ),
                        )
                    },
                ) { seat ->
                    val declined = declinedPartners[seat].orEmpty()
                    val candidates = alive.filter { it != seat && it !in declined }
                    if (candidates.isEmpty()) {
                        seat to null
                    } else {
                        val chattedBefore = whisperCountToday[seat] ?: 0
                        val roundPrompt = if (round == 1) {
                            "第 $day 天进入自由私聊阶段（限时不限次，可多轮串门）。你希望先和哪位玩家单独私聊？（可填 null 跳过）"
                        } else {
                            "第 $day 天自由私聊时间尚未结束（第 $round 轮，你今天已进密室 $chattedBefore 次；不限次数，可约新对象也可再找刚才聊过的人跟进）。若还要私聊请选座位号，无更多话可填 null 回广场。"
                        }
                        val chosen = askSeatTarget(
                            table, seat, candidates, allowPass = true,
                            actionDesc = roundPrompt,
                        ) {
                            ClocktowerHumanRequest.WhisperPick(seat, day, ClocktowerPhase.DAY_WHISPER, candidates)
                        }
                        seat to chosen.value
                    }
                }

                // 双向互选优先直接成对；单向邀请则由受邀方决定是否同意进入私聊密室
                val humanSeats = table.game.alivePlayers.filter { it.isHuman }.map { it.seat }.toSet()
                val proposals = matchWhisperProposals(
                    invites = invites,
                    blockedPartners = declinedPartners,
                    humanSeats = humanSeats,
                    maxRooms = 4,
                )

                val unilateral = proposals.filter { !it.mutual }
                val replyByProposal = if (unilateral.isEmpty()) {
                    emptyMap()
                } else {
                    val confirmTargets = unilateral.map { it.target }
                    onProgress(
                        ClocktowerProgress(
                            day = day,
                            phase = ClocktowerPhase.DAY_WHISPER,
                            step = 0,
                            total = unilateral.size,
                            seats = confirmTargets,
                            note = "确认私聊邀请",
                            deadlineMs = deadlineMs,
                        ),
                    )
                    windowedAsync(
                        items = unilateral,
                        window = 3,
                        nudgeEpoch = pacing.nudgeEpoch.value,
                        onTick = { done, total, pending ->
                            onProgress(
                                ClocktowerProgress(
                                    day = day,
                                    phase = ClocktowerPhase.DAY_WHISPER,
                                    step = done,
                                    total = total,
                                    seats = pending.map { it.target },
                                    note = "确认私聊邀请",
                                    deadlineMs = deadlineMs,
                                ),
                            )
                        },
                    ) { proposal ->
                        val inviterName = tableMutex.withLock { table.game.player(proposal.initiator).name }
                        val (accepted, reason) = askWhisperAccept(
                            table = tableMutex.withLock { table },
                            seat = proposal.target,
                            inviterSeat = proposal.initiator,
                            inviterName = inviterName,
                        )
                        proposal to (accepted to reason)
                    }.toMap()
                }

                val acceptedProposals = proposals.filter { p ->
                    p.mutual || (replyByProposal[p]?.first == true)
                }
                val declinedProposals = proposals.filter { p ->
                    !p.mutual && (replyByProposal[p]?.first != true)
                }

                if (declinedProposals.isNotEmpty()) {
                    for (p in declinedProposals) {
                        // 仅阻止发起者本天再次重复打扰已婉拒自己的玩家
                        declinedPartners.getOrPut(p.initiator) { mutableSetOf() }.add(p.target)
                    }
                    val declineSummary = declinedProposals.joinToString("、") { p ->
                        val reason = replyByProposal[p]?.second.orEmpty().trim()
                        if (reason.isNotEmpty()) {
                            "${p.target}号婉拒了${p.initiator}号（$reason）"
                        } else {
                            "${p.target}号婉拒了${p.initiator}号的私聊邀请"
                        }
                    }
                    tableMutex.withLock {
                        table = table.appendStoryteller("第 $day 天私聊应邀：$declineSummary，未进入密室。")
                        onTranscript(table)
                    }
                }

                val roundPairs = acceptedProposals.map { it.initiator to it.target }

                if (roundPairs.isEmpty()) {
                    if (declinedProposals.isEmpty()) {
                        tableMutex.withLock {
                            val msg = if (round == 1) {
                                "第 $day 天自由私聊：无人发起私聊，直接进入广场公聊。"
                            } else {
                                "第 $day 天第 $round 轮私聊：众人未再发起新私聊，提前结束私聊回广场。"
                            }
                            table = table.appendStoryteller(msg)
                            onTranscript(table)
                        }
                    }
                    break
                }

                val (expandedTable, roundRooms) = expandWhisperRoomsToMaxThree(
                    initialTable = tableMutex.withLock { table },
                    day = day,
                    round = round,
                    deadlineMs = deadlineMs,
                    alive = alive,
                    humanSeats = humanSeats,
                    invites = invites,
                    roundPairs = roundPairs,
                    declinedPartners = declinedPartners,
                    tableMutex = tableMutex,
                )
                tableMutex.withLock { table = expandedTable }

                for (room in roundRooms) {
                    room.forEach { member ->
                        whisperCountToday[member] = (whisperCountToday[member] ?: 0) + 1
                    }
                    allRoomsToday += room
                    allPairsToday += (room[0] to room[1])
                }

                tableMutex.withLock {
                    table = table.copy(
                        game = table.game.copy(
                            whisperPairsToday = allPairsToday.distinct(),
                            whisperRoomsToday = allRoomsToday.distinctBy { it.sorted() },
                        ),
                    )
                    val pairSummary = roundRooms.mapIndexed { idx, room ->
                        if (room.size >= 3) {
                            "${room.joinToString("↔") { "${it}号" }}(3人)"
                        } else {
                            val tag = if (acceptedProposals.getOrNull(idx)?.mutual == true) "(双向)" else ""
                            "${room[0]}号↔${room[1]}号$tag"
                        }
                    }.joinToString("、")
                    val roundPrefix = if (maxRounds > 1) {
                        "第 $day 天自由私聊配对（第 $round 轮）"
                    } else {
                        "第 $day 天自由私聊配对"
                    }
                    table = table.appendStoryteller("$roundPrefix：$pairSummary 各自走到一旁低声交谈。")
                    onTranscript(table)
                }

                // 各私聊小窗并发交谈（受 tableMutex 串行落盘）；结束即移出 activeRooms（冲出密室不再保留小窗）
                val activeRooms = Collections.synchronizedSet(LinkedHashSet(roundRooms))
                val doneRooms = AtomicInteger(0)

                suspend fun emitWhisperProgress(note: String, activeSeat: Int? = null, activeSeats: List<Int> = emptyList()) {
                    val snapshotRooms = synchronized(activeRooms) { activeRooms.toList() }
                    val seatsToHighlight = if (activeSeats.isNotEmpty()) {
                        activeSeats
                    } else {
                        snapshotRooms.flatten().distinct()
                    }
                    onProgress(
                        ClocktowerProgress(
                            day = day,
                            phase = ClocktowerPhase.DAY_WHISPER,
                            step = doneRooms.get(),
                            total = roundRooms.size,
                            seat = activeSeat,
                            seats = seatsToHighlight,
                            note = note,
                            deadlineMs = deadlineMs,
                            activePairs = snapshotRooms.map { it[0] to it[1] },
                            activeRooms = snapshotRooms,
                        ),
                    )
                }

                emitWhisperProgress("第 $round 轮私聊进行中")

                windowedAsync(
                    items = roundRooms,
                    window = 3,
                    nudgeEpoch = pacing.nudgeEpoch.value,
                ) { room ->
                    try {
                        val visibility = TableVisibility.Participants(room.toSet())
                        val roomTag = room.joinToString("↔") { "${it}号" }
                        var roomClosed = false
                        for (turnRound in 1..WHISPER_ROOM_MAX_ROUNDS) {
                            if (roomClosed) break
                            for (idx in room.indices) {
                                val speaker = room[idx]
                                val snapshot = tableMutex.withLock { table }
                                val others = room.filter { it != speaker }
                                val othersNames = others.joinToString("、") { seatNum ->
                                    "$seatNum 号「${snapshot.game.player(seatNum).name}」"
                                }
                                val firstOther = others.first()
                                val firstOtherName = snapshot.game.player(firstOther).name
                                val isSecondRound = turnRound >= WHISPER_ROOM_MAX_ROUNDS
                                val prompt = buildWhisperRoomPrompt(
                                    roomSize = room.size,
                                    speakerIndex = idx,
                                    turnRound = turnRound,
                                    othersNames = othersNames,
                                )
                                val roomDesc = if (room.size >= 3) {
                                    others.joinToString("、") { "${it}号" } + "（3人密室）"
                                } else {
                                    null
                                }
                                emitWhisperProgress(
                                    note = "私聊 $roomTag · 第${turnRound}/${WHISPER_ROOM_MAX_ROUNDS}轮",
                                    activeSeat = speaker,
                                    activeSeats = room,
                                )
                                val reply = askFreeText(
                                    snapshot, speaker, isWhisper = true,
                                    prompt = prompt,
                                    humanRequest = ClocktowerHumanRequest.WhisperSay(
                                        seat = speaker,
                                        day = day,
                                        phase = ClocktowerPhase.DAY_WHISPER,
                                        partnerSeat = firstOther,
                                        partnerName = firstOtherName,
                                        roomDesc = roomDesc,
                                        turnRound = turnRound,
                                        canEndRoom = isSecondRound,
                                    ),
                                )
                                if (isSecondRound && isWhisperEndSignal(reply.text)) {
                                    roomClosed = true
                                    break
                                }
                                tableMutex.withLock {
                                    table = table.append(
                                        ClocktowerMessage(
                                            day = day, phase = ClocktowerPhase.DAY_WHISPER, seat = speaker,
                                            kind = ClocktowerMsgKind.WHISPER, visibility = visibility,
                                            text = reply.text, reasoning = reply.reasoning, usage = reply.usage, createdAt = clock(),
                                        ),
                                    )
                                    onTranscript(table)
                                }
                            }
                        }
                    } finally {
                        synchronized(activeRooms) { activeRooms.remove(room) }
                        doneRooms.incrementAndGet()
                    }
                    emitWhisperProgress("第 $round 轮私聊进行中")
                    room
                }
            }
        }

        onHumanRequest(null)
        table = table.copy(
            game = table.game.copy(
                phase = ClocktowerPhase.DAY_PUBLIC,
                whisperPairsToday = allPairsToday.distinct(),
                whisperRoomsToday = allRoomsToday.distinctBy { it.sorted() },
            ),
        )
        onUpdate(table)
        return table
    }

    /**
     * 每轮确定好 2 人基础密室后，若场上仍有空闲存活玩家，允许房间内成员发起第 3 人邀约；
     * 只有当密室内两人都同意同一名第 3 人（且该玩家未拒绝加入）时，才升级为 3 人密室。
     */
    private suspend fun expandWhisperRoomsToMaxThree(
        initialTable: ClocktowerTable,
        day: Int,
        round: Int,
        deadlineMs: Long,
        alive: List<Int>,
        humanSeats: Set<Int>,
        invites: List<Pair<Int, Int?>>,
        roundPairs: List<Pair<Int, Int>>,
        declinedPartners: MutableMap<Int, MutableSet<Int>>,
        tableMutex: Mutex,
    ): Pair<ClocktowerTable, List<List<Int>>> {
        var table = initialTable
        val busySeats = roundPairs.flatMap { listOf(it.first, it.second) }.toSet()
        val idleSeats = alive.filter { it !in busySeats }
        if (idleSeats.isEmpty()) {
            return table to roundPairs.map { listOf(it.first, it.second) }
        }

        val roomCandidates = roundPairs.map { (a, b) ->
            idleSeats.filter { c ->
                c !in declinedPartners[a].orEmpty() && c !in declinedPartners[b].orEmpty()
            }
        }
        val askTasks = roundPairs.indices.flatMap { roomIdx ->
            val cands = roomCandidates[roomIdx]
            if (cands.isEmpty()) emptyList()
            else {
                val (a, b) = roundPairs[roomIdx]
                listOf(Triple(roomIdx, a, b), Triple(roomIdx, b, a))
            }
        }
        if (askTasks.isEmpty()) {
            return table to roundPairs.map { listOf(it.first, it.second) }
        }

        onProgress(
            ClocktowerProgress(
                day = day,
                phase = ClocktowerPhase.DAY_WHISPER,
                step = 0,
                total = askTasks.size,
                seats = askTasks.map { it.second },
                note = "第 $round 轮密室邀约第3人",
                deadlineMs = deadlineMs,
            ),
        )
        val picks = windowedAsync(
            items = askTasks,
            window = 3,
            nudgeEpoch = pacing.nudgeEpoch.value,
            onTick = { done, total, pending ->
                onProgress(
                    ClocktowerProgress(
                        day = day,
                        phase = ClocktowerPhase.DAY_WHISPER,
                        step = done,
                        total = total,
                        seats = pending.map { it.second },
                        note = "第 $round 轮密室邀约第3人",
                        deadlineMs = deadlineMs,
                    ),
                )
            },
        ) { (roomIdx, seat, partnerSeat) ->
            val snapshot = tableMutex.withLock { table }
            val partnerName = snapshot.game.player(partnerSeat).name
            val cands = roomCandidates[roomIdx]
            val prompt = "你和 ${partnerSeat}号「${partnerName}」已确定进入同一私聊密室。若想再拉第 3 位玩家组成最多 3 人的小聚（例如拉队友或核对人），请选择座位号；只想 2 人单独聊请填 null（需密室内两人均同意同一人，第三人才会加入）。"
            val chosen = askSeatTarget(
                snapshot, seat, cands, allowPass = true,
                actionDesc = prompt,
            ) {
                ClocktowerHumanRequest.WhisperPick(
                    seat = seat,
                    day = day,
                    phase = ClocktowerPhase.DAY_WHISPER,
                    candidates = cands,
                    titleOverride = "是否邀请第 3 位玩家加入密室？",
                    subtitleOverride = "需你与 ${partnerSeat}号 都同意同一位玩家，才会升级为 3 人密室",
                )
            }
            (roomIdx to seat) to chosen.value
        }.toMap()

        // 房间内达成 2/2 一致同意的第 3 人：双选同人直接一致；仅一人提议或两人人选不同时交由同伴确认
        val needConfirmRooms = roundPairs.indices.filter { roomIdx ->
            val (a, b) = roundPairs[roomIdx]
            val pickA = picks[roomIdx to a]
            val pickB = picks[roomIdx to b]
            pickA != pickB && (pickA != null || pickB != null)
        }
        val confirmedByRoom = mutableMapOf<Int, Int?>()
        roundPairs.indices.forEach { roomIdx ->
            val (a, b) = roundPairs[roomIdx]
            val pickA = picks[roomIdx to a]
            val pickB = picks[roomIdx to b]
            if (pickA != null && pickA == pickB) {
                confirmedByRoom[roomIdx] = pickA
            }
        }
        if (needConfirmRooms.isNotEmpty()) {
            onProgress(
                ClocktowerProgress(
                    day = day,
                    phase = ClocktowerPhase.DAY_WHISPER,
                    step = 0,
                    total = needConfirmRooms.size,
                    seats = needConfirmRooms.map { roundPairs[it].second },
                    note = "密室内确认第3人人选",
                    deadlineMs = deadlineMs,
                ),
            )
            windowedAsync(
                items = needConfirmRooms,
                window = 3,
                nudgeEpoch = pacing.nudgeEpoch.value,
            ) { roomIdx ->
                val (a, b) = roundPairs[roomIdx]
                val pickA = picks[roomIdx to a]
                val pickB = picks[roomIdx to b]
                val snapshot = tableMutex.withLock { table }
                suspend fun confirmPartnerPick(proposer: Int, responder: Int, candidate: Int): Boolean {
                    val pName = snapshot.game.player(proposer).name
                    val cName = snapshot.game.player(candidate).name
                    val (agreed, _) = askWhisperAccept(
                        table = snapshot,
                        seat = responder,
                        inviterSeat = proposer,
                        inviterName = pName,
                        actionDesc = "你的密室同伴 ${proposer}号「${pName}」提议邀请 ${candidate}号「${cName}」加入组成 3 人私聊密室，是否同意？",
                        promptOverride = "你的密室同伴 ${proposer}号「${pName}」提议邀请 ${candidate}号「${cName}」加入当前 3 人密室，是否同意？（同意则邀请 ta 加入，拒绝则保持 2 人单聊）",
                        humanTitle = "同伴提议拉入第 3 人 · ${candidate}号 ${cName}",
                        humanBody = "${proposer}号 希望邀请 ${candidate}号 加入你们的密室组成 3 人小聚，是否同意？",
                        acceptLabel = "同意邀 ta 加入",
                        declineLabel = "保持 2 人单聊",
                    )
                    return agreed
                }
                val agreedTarget = when {
                    pickA != null && confirmPartnerPick(a, b, pickA) -> pickA
                    pickB != null && confirmPartnerPick(b, a, pickB) -> pickB
                    else -> null
                }
                roomIdx to agreedTarget
            }.forEach { (roomIdx, target) ->
                if (target != null) confirmedByRoom[roomIdx] = target
            }
        }

        // 先占先得冲突消解（含人类玩家房间优先），并由第 3 人决定接受或婉拒
        val initialInviteOf = invites.associate { (from, to) -> from to to }
        val roomOrder = roundPairs.indices.sortedBy { idx ->
            val (a, b) = roundPairs[idx]
            if (a in humanSeats || b in humanSeats) 0 else 1
        }
        val claimedThird = mutableSetOf<Int>()
        val selectedByRoom = mutableMapOf<Int, Int>()
        val needThirdAccept = mutableListOf<Triple<Int, Pair<Int, Int>, Int>>()
        for (roomIdx in roomOrder) {
            val c = confirmedByRoom[roomIdx] ?: continue
            if (c in claimedThird) continue
            claimedThird += c
            val (a, b) = roundPairs[roomIdx]
            if (initialInviteOf[c] == a || initialInviteOf[c] == b) {
                selectedByRoom[roomIdx] = c
            } else {
                needThirdAccept += Triple(roomIdx, a to b, c)
            }
        }

        if (needThirdAccept.isNotEmpty()) {
            onProgress(
                ClocktowerProgress(
                    day = day,
                    phase = ClocktowerPhase.DAY_WHISPER,
                    step = 0,
                    total = needThirdAccept.size,
                    seats = needThirdAccept.map { it.third },
                    note = "第3人确认加入密室",
                    deadlineMs = deadlineMs,
                ),
            )
            val thirdReplies = windowedAsync(
                items = needThirdAccept,
                window = 3,
                nudgeEpoch = pacing.nudgeEpoch.value,
            ) { (roomIdx, pair, c) ->
                val (a, b) = pair
                val snapshot = tableMutex.withLock { table }
                val aName = snapshot.game.player(a).name
                val bName = snapshot.game.player(b).name
                val (accepted, reason) = askWhisperAccept(
                    table = snapshot,
                    seat = c,
                    inviterSeat = a,
                    inviterName = "$aName & ${b}号$bName",
                    actionDesc = "${a}号「${aName}」与 ${b}号「${bName}」在密室内一致同意邀请你加入 3 人私聊，是否同意进入？",
                    promptOverride = "${a}号「${aName}」与 ${b}号「${bName}」一致同意邀请你加入他们的 3 人私聊密室，是否同意进入？（选 false 婉拒则不加入）",
                    humanTitle = "3 人密室邀请 · ${a}号 与 ${b}号",
                    humanBody = "${a}号 与 ${b}号 一致邀请你加入他们的私聊密室（最多 3 人），是否同意加入？",
                    acceptLabel = "同意加入 3 人密室",
                    declineLabel = "婉拒加入",
                )
                Triple(roomIdx, pair, c) to (accepted to reason)
            }
            val declinedNotices = mutableListOf<String>()
            for ((info, reply) in thirdReplies) {
                val (roomIdx, pair, c) = info
                val (accepted, reason) = reply
                if (accepted) {
                    selectedByRoom[roomIdx] = c
                } else {
                    declinedPartners.getOrPut(pair.first) { mutableSetOf() }.add(c)
                    declinedPartners.getOrPut(pair.second) { mutableSetOf() }.add(c)
                    val note = reason.trim()
                    declinedNotices += if (note.isNotEmpty()) {
                        "${c}号婉拒了 ${pair.first}号、${pair.second}号 的3人密室邀请（$note）"
                    } else {
                        "${c}号婉拒了 ${pair.first}号、${pair.second}号 的3人密室邀请"
                    }
                }
            }
            if (declinedNotices.isNotEmpty()) {
                tableMutex.withLock {
                    table = table.appendStoryteller("第 $day 天3人密室邀约：${declinedNotices.joinToString("、")}，维持2人私聊。")
                    onTranscript(table)
                }
            }
        }

        val finalRooms = roundPairs.indices.map { idx ->
            val (a, b) = roundPairs[idx]
            val c = selectedByRoom[idx]
            if (c != null) listOf(a, b, c) else listOf(a, b)
        }
        return table to finalRooms
    }

    private suspend fun runPublicSpeechPhase(
        initial: ClocktowerTable,
        onUpdate: suspend (ClocktowerTable) -> Unit,
    ): ClocktowerTable {
        var table = initial
        val day = table.game.day
        val deadlineMs = System.currentTimeMillis() + effectivePublicBudgetMs()
        val spokenCounts = mutableMapOf<Int, Int>()
        val pendingMentions = ArrayDeque<Int>()
        var lastSpeaker: Int? = null
        var slayerShotTriggered = false

        suspend fun applyLiveSlayerShot(targetSeat: Int): Boolean {
            val slayer = table.game.alivePlayers.firstOrNull { it.apparentRole == ClocktowerRole.SLAYER && !it.slayerUsed }
                ?: return false
            val validTargets = table.game.alivePlayers.filter { it.seat != slayer.seat }.map { it.seat }
            if (targetSeat !in validTargets) return false
            val res = table.game.applySlayerShot(slayer.seat, targetSeat, random)
            table = table.copy(game = res.game)
                .appendStoryteller(res.game.publicHistory.last())
            if (res.scarletSuccessionSeat != null) {
                table = table.appendSecret(res.scarletSuccessionSeat, "【紧急密信】小恶魔白天被猎手射杀，你已继承成为新的【小恶魔】！")
            }
            onTranscript(table)
            if (table.game.isFinished) {
                table = table.appendStoryteller(table.game.winReason ?: table.game.winner!!.label)
                onTranscript(table)
                return true
            }
            return false
        }

        suspend fun drainLiveActions(): Boolean {
            val ctrl = controls ?: return false
            while (true) {
                val target = ctrl.pollSlayerShot() ?: break
                if (applyLiveSlayerShot(target)) return true
            }
            val humanSeat = table.game.players.firstOrNull { it.isHuman }?.seat
            if (humanSeat != null) {
                val aliveSet = table.game.players.map { it.seat }.toSet()
                for (speech in ctrl.pollPublicSpeeches()) {
                    spokenCounts[humanSeat] = (spokenCounts[humanSeat] ?: 0) + 1
                    lastSpeaker = humanSeat
                    extractMentionedSeats(speech, aliveSet, humanSeat).forEach { mentioned ->
                        pendingMentions.addLast(mentioned)
                    }
                    table = table.append(
                        ClocktowerMessage(
                            day = day, phase = ClocktowerPhase.DAY_PUBLIC, seat = humanSeat,
                            kind = ClocktowerMsgKind.SPEECH, visibility = TableVisibility.Public,
                            text = speech, createdAt = clock(),
                        ),
                    )
                    onTranscript(table)
                }
            }
            return false
        }

        // 仅允许主动“敲钟进提名”立即中止；计时器到期前先确保所有座位完成首轮基本公聊，不让慢速座位全程哑火
        runPhaseInterruptible(deadlineMs = null) {
            val phaseStartEpoch = controls?.advanceEpoch?.value
            // 1. 广场自由抢麦与点名回击循环（存活与已死亡玩家均可发言）
            val hasHuman = table.game.players.any { it.isHuman }
            while (currentCoroutineContext().isActive &&
                (controls == null || controls.advanceEpoch.value == phaseStartEpoch) &&
                !table.game.isFinished
            ) {
                if (drainLiveActions()) {
                    slayerShotTriggered = true
                    break
                }

                val hasUnspokenRound1 = table.game.players.any { !it.isHuman && (spokenCounts[it.seat] ?: 0) == 0 }
                if (!hasUnspokenRound1 && System.currentTimeMillis() >= deadlineMs) {
                    break
                }

                val totalSeats = table.game.players.size
                val nextSeat = pickNextPublicSpeaker(
                    players = table.game.players,
                    spokenCounts = spokenCounts,
                    pendingMentions = pendingMentions.toList(),
                    lastSpeaker = lastSpeaker,
                    maxSpeechesPerSeat = 2,
                    includeHumans = controls == null,
                )

                if (nextSeat != null) {
                    pendingMentions.removeAll { it == nextSeat }
                    val doneCount = spokenCounts.values.sum()
                    val isRebuttal = (spokenCounts[nextSeat] ?: 0) > 0
                    val prompt = if (isRebuttal) {
                        "第 $day 天自由公聊中刚才有玩家提到了你！请立即简洁回应（40–90字）。"
                    } else {
                        "第 $day 天广场自由公开发言轮到你！请结合当前场上信息自由发表公开发言（50–120字）。"
                    }
                    onProgress(
                        ClocktowerProgress(
                            day = day,
                            phase = ClocktowerPhase.DAY_PUBLIC,
                            step = (doneCount + 1).coerceAtMost(totalSeats * 2),
                            total = totalSeats,
                            seat = nextSeat,
                            note = if (isRebuttal) "${nextSeat}号接麦回应" else "广场自由讨论",
                            deadlineMs = deadlineMs,
                        ),
                    )
                    val reply = askFreeText(
                        table, nextSeat, isWhisper = false,
                        prompt = prompt,
                        humanRequest = ClocktowerHumanRequest.PublicSpeech(nextSeat, day, ClocktowerPhase.DAY_PUBLIC),
                    )
                    spokenCounts[nextSeat] = (spokenCounts[nextSeat] ?: 0) + 1
                    lastSpeaker = nextSeat
                    val validSeats = table.game.players.map { it.seat }.toSet()
                    extractMentionedSeats(reply.text, validSeats, nextSeat).forEach { mentioned ->
                        pendingMentions.addLast(mentioned)
                    }
                    table = table.append(
                        ClocktowerMessage(
                            day = day, phase = ClocktowerPhase.DAY_PUBLIC, seat = nextSeat,
                            kind = ClocktowerMsgKind.SPEECH, visibility = TableVisibility.Public,
                            text = reply.text, reasoning = reply.reasoning, usage = reply.usage, createdAt = clock(),
                        ),
                    )
                    onTranscript(table)
                } else if (controls != null && hasHuman) {
                    val remainingMs = deadlineMs - System.currentTimeMillis()
                    if (remainingMs <= 0L) break
                    // AI 本轮已说完且无人被点名，等待人类随时插话、开枪或点击“敲钟进提名”或倒计时结束
                    val humanSeat = table.game.players.firstOrNull { it.isHuman }?.seat
                    onProgress(
                        ClocktowerProgress(
                            day = day,
                            phase = ClocktowerPhase.DAY_PUBLIC,
                            step = spokenCounts.size,
                            total = totalSeats,
                            seat = humanSeat,
                            note = "自由讨论中 · 可随时发言或敲钟进提名",
                            deadlineMs = deadlineMs,
                        ),
                    )
                    val act = withTimeoutOrNull(remainingMs) { controls.awaitAction() } ?: break
                    when (act) {
                        is ClocktowerLiveAction.PublicSpeech -> {
                            if (humanSeat != null) {
                                val aliveSet = table.game.players.map { it.seat }.toSet()
                                spokenCounts[humanSeat] = (spokenCounts[humanSeat] ?: 0) + 1
                                lastSpeaker = humanSeat
                                extractMentionedSeats(act.text, aliveSet, humanSeat).forEach { mentioned ->
                                    pendingMentions.addLast(mentioned)
                                }
                                table = table.append(
                                    ClocktowerMessage(
                                        day = day, phase = ClocktowerPhase.DAY_PUBLIC, seat = humanSeat,
                                        kind = ClocktowerMsgKind.SPEECH, visibility = TableVisibility.Public,
                                        text = act.text, createdAt = clock(),
                                    ),
                                )
                                onTranscript(table)
                            }
                        }
                        is ClocktowerLiveAction.SlayerShot -> {
                            if (applyLiveSlayerShot(act.targetSeat)) {
                                slayerShotTriggered = true
                                break
                            }
                        }
                    }
                } else {
                    break
                }
            }

            // 2. 猎手白天开枪时机：听完本轮广场公聊指控后，若为 AI 或无实时控制通道且仍存活未使用技能，询问一次是否开枪
            val slayer = table.game.alivePlayers.firstOrNull { it.apparentRole == ClocktowerRole.SLAYER && !it.slayerUsed }
            if (!slayerShotTriggered && !table.game.isFinished && slayer != null && (controls == null || !slayer.isHuman)) {
                val targets = table.game.alivePlayers.filter { it.seat != slayer.seat }.map { it.seat }
                val shot = askSeatTarget(
                    table, slayer.seat, targets, allowPass = true,
                    actionDesc = "你是【猎手】（全局限一次）。结合今天听到的信息与广场发言，是否公开指定一名玩家开枪？若不确定可填 null 保留。",
                ) {
                    ClocktowerHumanRequest.SlayerShot(slayer.seat, day, ClocktowerPhase.DAY_PUBLIC, targets)
                }
                val chosenTarget = shot.value
                if (chosenTarget != null && applyLiveSlayerShot(chosenTarget)) {
                    slayerShotTriggered = true
                }
            }
        }

        onHumanRequest(null)
        if (table.game.isFinished) {
            onUpdate(table)
            return table
        }
        awaitSpeechCatchUp(table)
        table = table.copy(game = table.game.copy(phase = ClocktowerPhase.DAY_NOMINATION))
        onUpdate(table)
        return table
    }

    private suspend fun runNominationAndVotePhase(
        initial: ClocktowerTable,
        onUpdate: suspend (ClocktowerTable) -> Unit,
    ): ClocktowerTable {
        var table = initial
        val day = table.game.day
        val aliveSeats = table.game.alivePlayers.map { it.seat }
        var voteRounds = 0

        for ((idx, nominator) in aliveSeats.withIndex()) {
            if (table.game.isFinished || table.game.executedToday || voteRounds >= 3) break
            val nominatorIsHuman = table.game.player(nominator).isHuman
            val availableNominees = if (nominatorIsHuman) {
                table.game.players.filter { it.seat !in table.game.nomineesToday }.map { it.seat }
            } else {
                table.game.alivePlayers.filter { it.seat !in table.game.nomineesToday }.map { it.seat }
            }
            if (availableNominees.isEmpty()) continue

            onProgress(ClocktowerProgress(day, ClocktowerPhase.DAY_NOMINATION, idx + 1, aliveSeats.size, seat = nominator))
            val nomChoice = askSeatTarget(
                table, nominator, availableNominees, allowPass = true,
                actionDesc = "第 $day 天提名阶段，是否提名一名玩家上处决台？（每人每天最多提名一次；填 null 跳过）",
            ) {
                ClocktowerHumanRequest.Nomination(nominator, day, ClocktowerPhase.DAY_NOMINATION, availableNominees)
            }
            val nominee = nomChoice.value ?: continue

            val nomOutcome = table.game.beginNomination(nominator, nominee, random)
            table = table.copy(game = nomOutcome.game)
            if (nomOutcome.virginExecutedNominator != null) {
                table = table.appendStoryteller(nomOutcome.game.publicHistory.last())
                if (table.game.isFinished && table.game.winReason != null) {
                    table = table.appendStoryteller(table.game.winReason)
                }
                onTranscript(table)
                onUpdate(table)
                return if (table.game.isFinished) {
                    table
                } else {
                    table.copy(game = table.game.copy(phase = ClocktowerPhase.DUSK_EXECUTION))
                }
            }

            // 宣布提名 -> 提名陈词 & 被提名者辩护 -> 两轮并发投票（界面呈现为单轮投票）
            val reqVotes = table.game.requiredVotesToExecute
            table = table.copy(game = table.game.copy(phase = ClocktowerPhase.DAY_VOTE))
                .append(
                    ClocktowerMessage(
                        day = day, phase = ClocktowerPhase.DAY_VOTE, seat = null,
                        kind = ClocktowerMsgKind.NOMINATION, visibility = TableVisibility.Public,
                        text = "$nominator 号提名了 $nominee 号上处决台（至少需要 $reqVotes 票才能暂列处决席）。",
                        createdAt = clock(),
                    ),
                )
            onTranscript(table)

            onProgress(
                ClocktowerProgress(
                    day = day,
                    phase = ClocktowerPhase.DAY_VOTE,
                    step = 0,
                    total = aliveSeats.size,
                        seat = nominator,
                        note = "提名${nominee}号陈词",
                ),
            )
            val prosecution = askFreeText(
                table, nominator, isWhisper = false,
                prompt = "你刚刚提名了 $nominee 号上处决台，请简短陈述你的提名理由与核心疑点（25–70字）。",
                humanRequest = ClocktowerHumanRequest.PublicSpeech(
                    seat = nominator,
                    day = day,
                    phase = ClocktowerPhase.DAY_VOTE,
                    promptHint = "提名陈词：陈述你提名 ${nominee}号的理由",
                ),
            )
            table = table.append(
                ClocktowerMessage(
                    day = day, phase = ClocktowerPhase.DAY_VOTE, seat = nominator,
                    kind = ClocktowerMsgKind.SPEECH, visibility = TableVisibility.Public,
                    text = prosecution.text, reasoning = prosecution.reasoning, usage = prosecution.usage, createdAt = clock(),
                ),
            )
            onTranscript(table)

            if (nominee != nominator) {
                onProgress(
                    ClocktowerProgress(
                        day = day,
                        phase = ClocktowerPhase.DAY_VOTE,
                        step = 0,
                        total = aliveSeats.size,
                        seat = nominee,
                        note = "被${nominator}号提名辩护",
                    ),
                )
                val defense = askFreeText(
                    table, nominee, isWhisper = false,
                    prompt = "你已被 $nominator 号提名上处决台，请做简短辩护与表明立场（30–80字）。",
                    humanRequest = ClocktowerHumanRequest.PublicSpeech(
                        seat = nominee,
                        day = day,
                        phase = ClocktowerPhase.DAY_VOTE,
                        promptHint = "上台辩护：回应 ${nominator}号的提名",
                    ),
                )
                table = table.append(
                    ClocktowerMessage(
                        day = day, phase = ClocktowerPhase.DAY_VOTE, seat = nominee,
                        kind = ClocktowerMsgKind.SPEECH, visibility = TableVisibility.Public,
                        text = defense.text, reasoning = defense.reasoning, usage = defense.usage, createdAt = clock(),
                    ),
                )
                onTranscript(table)
            }

            val clockOrder = table.game.clockwiseSeatsStartingAfter(nominee)
            val eligibleVoters = clockOrder.filter { table.game.player(it).canVote }
            val preVoteTable = table
            val (wave1, wave2) = partitionVoteWaves(eligibleVoters, preVoteTable.game)
            val votesBySeat = mutableMapOf<Int, Boolean>()
            val yesVotersByArrival = mutableListOf<Int>()
            val voteMutex = Mutex()
            var completedVotes = 0

            suspend fun emitVoteProgress(pendingSeats: List<Int>, currentSeat: Int? = null) {
                val (stepSnap, yesSnap) = voteMutex.withLock { completedVotes to yesVotersByArrival.size }
                onProgress(
                    ClocktowerProgress(
                        day = day,
                        phase = ClocktowerPhase.DAY_VOTE,
                        step = stepSnap,
                        total = eligibleVoters.size,
                        seat = currentSeat,
                        seats = pendingSeats,
                        note = "投${nominee}号 ${yesSnap}/${reqVotes}票",
                    ),
                )
            }

            suspend fun recordVoteDecision(voter: Int, vote: VoteDecision) {
                val voterPlayer = preVoteTable.game.player(voter)
                val label = if (vote.yes) {
                    if (!voterPlayer.alive) "投出唯一幽灵赞成票" else "投赞成票"
                } else {
                    "弃权"
                }
                voteMutex.withLock {
                    votesBySeat[voter] = vote.yes
                    if (vote.yes) yesVotersByArrival += voter
                    completedVotes++
                    table = table.append(
                        ClocktowerMessage(
                            day = day,
                            phase = ClocktowerPhase.DAY_VOTE,
                            seat = voter,
                            kind = ClocktowerMsgKind.VOTE,
                            visibility = TableVisibility.Public,
                            text = "$label（当前累计 ${yesVotersByArrival.size}/$reqVotes 票）",
                            reasoning = vote.reasoning,
                            usage = vote.usage,
                            createdAt = clock(),
                        ),
                    )
                    onTranscript(table)
                }
            }

            suspend fun runVoteWave(
                voters: List<Int>,
                snapshot: ClocktowerTable,
                trailingPending: List<Int>,
                evalMustAbstain: suspend (seat: Int, player: ClocktowerPlayer) -> Boolean,
            ) {
                if (voters.isEmpty()) return
                val humanSeat = voters.firstOrNull { snapshot.game.player(it).isHuman }
                windowedAsync(
                    items = voters,
                    window = 4,
                    slowLane = humanSeat,
                    nudgeEpoch = pacing.nudgeEpoch.value,
                    onTick = { _, _, pending ->
                        emitVoteProgress(pendingSeats = pending + trailingPending)
                    },
                ) { voter ->
                    val voterPlayer = snapshot.game.player(voter)
                    val mustAbstain = evalMustAbstain(voter, voterPlayer)
                    val yesSnap = voteMutex.withLock { yesVotersByArrival.size }
                    val vote = askVote(
                        table = snapshot,
                        seat = voter,
                        nominator = nominator,
                        nominee = nominee,
                        yesSoFar = yesSnap,
                        requiredVotes = reqVotes,
                        isGhost = !voterPlayer.alive,
                        mustAbstain = mustAbstain,
                    )
                    recordVoteDecision(voter, vote)
                    voter
                }
            }

            emitVoteProgress(pendingSeats = eligibleVoters)

            // 后台第 1 轮并发：不依赖他人投票结果的玩家同步并发投票
            runVoteWave(
                voters = wave1,
                snapshot = preVoteTable,
                trailingPending = wave2,
            ) { voter, voterPlayer ->
                // 若管家主人本轮无投票权（如已死且耗尽幽灵票），则主人不可能投赞成，清醒管家只能弃权
                voterPlayer.trueRole == ClocktowerRole.BUTLER &&
                    preVoteTable.game.isSoberAndHealthy(voter) &&
                    voterPlayer.butlerMasterSeat != null
            }

            // 后台第 2 轮并发：受他人投票结果约束的玩家（如管家需参考主人第 1 轮是否投赞成）
            if (wave2.isNotEmpty()) {
                val postWave1Table = voteMutex.withLock { table }
                runVoteWave(
                    voters = wave2,
                    snapshot = postWave1Table,
                    trailingPending = emptyList(),
                ) { voter, voterPlayer ->
                    val masterVoteYes = voteMutex.withLock {
                        voterPlayer.butlerMasterSeat?.let { master -> votesBySeat[master] == true } == true
                    }
                    voterPlayer.trueRole == ClocktowerRole.BUTLER &&
                        postWave1Table.game.isSoberAndHealthy(voter) &&
                        voterPlayer.butlerMasterSeat != null &&
                        !masterVoteYes
                }
            }

            val yesVoters = eligibleVoters.filter { votesBySeat[it] == true }
            table = table.copy(
                game = table.game.resolveNominationVote(nominator, nominee, yesVoters)
                    .copy(phase = ClocktowerPhase.DAY_NOMINATION),
            ).let { it.appendStoryteller(it.game.publicHistory.last()) }
            onTranscript(table)
            voteRounds++
        }

        table = table.copy(game = table.game.copy(phase = ClocktowerPhase.DUSK_EXECUTION))
        onUpdate(table)
        return table
    }

    private suspend fun runDusk(
        initial: ClocktowerTable,
        onUpdate: suspend (ClocktowerTable) -> Unit,
    ): ClocktowerTable {
        val day = initial.game.day
        val duskNote = initial.game.onTheBlockSeat?.let { "黄昏钟响 · $it 号待处决" } ?: "黄昏钟响 · 处决结算"
        onProgress(ClocktowerProgress(day, ClocktowerPhase.DUSK_EXECUTION, 0, 1, note = duskNote))
        awaitSpeechCatchUp(initial)
        if (duskPauseMs > 0L) delay(duskPauseMs)

        val nextGame = initial.game.settleDuskAndAdvanceNight()
        val duskNotices = nextGame.publicHistory.drop(initial.game.publicHistory.size)

        if (nextGame.isFinished) {
            var table = initial.copy(game = nextGame)
            duskNotices.forEach { msg -> table = table.appendStoryteller(msg) }
            if (nextGame.winReason != null) {
                table = table.appendStoryteller(nextGame.winReason)
            }
            onTranscript(table)
            awaitSpeechCatchUp(table)
            onUpdate(table)
            return table
        }

        // 先在黄昏阶段停驻播报处决/平安黄昏结果，待朗读与暮色氛围落定后再入夜
        var duskTable = initial.copy(
            game = nextGame.copy(day = day, phase = ClocktowerPhase.DUSK_EXECUTION),
        )
        duskNotices.forEach { msg -> duskTable = duskTable.appendStoryteller(msg) }
        onTranscript(duskTable)
        awaitSpeechCatchUp(duskTable)
        if (duskPauseMs > 0L) delay(duskPauseMs / 2L)

        val nightTable = duskTable.copy(game = nextGame)
        onUpdate(nightTable)
        return nightTable
    }

    // ---------------------------------------------------------------------
    // 基础问答与流式守护（复用 :core:table 底座）
    // ---------------------------------------------------------------------

    private data class DecisionResult<T>(
        val value: T,
        val reasoning: String = "",
        val usage: TableTokenUsage = TableTokenUsage(),
    )

    private data class VoteDecision(
        val yes: Boolean,
        val reasoning: String = "",
        val usage: TableTokenUsage = TableTokenUsage(),
    )

    private data class PairDecision(
        val first: Int,
        val second: Int,
        val reasoning: String = "",
        val usage: TableTokenUsage = TableTokenUsage(),
    )

    private data class SpeechReply(
        val text: String,
        val reasoning: String = "",
        val usage: TableTokenUsage = TableTokenUsage(),
    )

    private suspend fun askSeatTarget(
        table: ClocktowerTable,
        seat: Int,
        targets: List<Int>,
        allowPass: Boolean,
        actionDesc: String,
        humanBuilder: () -> ClocktowerHumanRequest,
    ): DecisionResult<Int?> {
        val agent = agents.getValue(seat)
        val systemPrompt = ClocktowerPrompt.buildSystemPrompt(table.game, seat, agent.personaPrompt, customPrompt)
        val conv = ClocktowerPrompt.buildConversation(table, seat, actionDesc)
        val fallbackValue = if (allowPass) null else targets.randomOrNull(random)
        val spec = ClocktowerDecisions.seatTargetSpec(targets, actionDesc, allowPass)
        val res = askStructured(table, seat, agent, systemPrompt, conv, spec, { com.feature.clocktower.decision.ClocktowerTargetChoice(fallbackValue) }, humanBuilder)
        return DecisionResult(res.first.target, res.second, res.third)
    }

    private suspend fun askPairTarget(
        table: ClocktowerTable,
        seat: Int,
        targets: List<Int>,
    ): PairDecision {
        val agent = agents.getValue(seat)
        val desc = "发动【占卜师】技能：选择两名不同的玩家查验其中是否含恶魔。"
        val systemPrompt = ClocktowerPrompt.buildSystemPrompt(table.game, seat, agent.personaPrompt, customPrompt)
        val conv = ClocktowerPrompt.buildConversation(table, seat, desc)
        val shuffled = targets.shuffled(random)
        val fb = com.feature.clocktower.decision.ClocktowerPairChoice(shuffled[0], shuffled[1])
        val spec = ClocktowerDecisions.pairTargetSpec(targets)
        val res = askStructured(table, seat, agent, systemPrompt, conv, spec, { fb }) {
            ClocktowerHumanRequest.NightPair(seat, table.game.day, table.game.phase, ClocktowerRole.FORTUNE_TELLER, targets)
        }
        return PairDecision(res.first.first, res.first.second, res.second, res.third)
    }

    private suspend fun askVote(
        table: ClocktowerTable,
        seat: Int,
        nominator: Int,
        nominee: Int,
        yesSoFar: Int,
        requiredVotes: Int,
        isGhost: Boolean,
        mustAbstain: Boolean,
    ): VoteDecision {
        val agent = agents.getValue(seat)
        val desc = "$nominator 号提名 $nominee 号上处决台，顺时针投票轮到你。" +
            "当前已有 $yesSoFar 票赞成（至少需 $requiredVotes 票）；" +
            if (isGhost) "你已死亡，本次投赞成票将消耗全场唯一幽灵票。" else "请决定是否投赞成票。"
        val systemPrompt = ClocktowerPrompt.buildSystemPrompt(table.game, seat, agent.personaPrompt, customPrompt)
        val conv = ClocktowerPrompt.buildConversation(table, seat, desc)
        val spec = ClocktowerDecisions.voteSpec(mustAbstain)
        val fb = com.feature.clocktower.decision.ClocktowerVoteChoice(false)
        val res = askStructured(table, seat, agent, systemPrompt, conv, spec, { fb }) {
            ClocktowerHumanRequest.ClockwiseVote(
                seat = seat, day = table.game.day, phase = table.game.phase,
                nominatorSeat = nominator, nomineeSeat = nominee,
                yesSoFar = yesSoFar, requiredVotes = requiredVotes,
                isGhostVote = isGhost, mustAbstainByButler = mustAbstain,
            )
        }
        val effectiveVote = if (mustAbstain) false else res.first.vote
        return VoteDecision(effectiveVote, res.second, res.third)
    }

    private suspend fun askWhisperAccept(
        table: ClocktowerTable,
        seat: Int,
        inviterSeat: Int,
        inviterName: String,
        actionDesc: String = "$inviterSeat 号「$inviterName」邀请你单独私聊，是否同意进入私聊密室？",
        promptOverride: String? = null,
        humanTitle: String? = null,
        humanBody: String? = null,
        acceptLabel: String = "同意进入私聊",
        declineLabel: String = "婉拒私聊",
    ): Pair<Boolean, String> {
        val agent = agents.getValue(seat)
        val systemPrompt = ClocktowerPrompt.buildSystemPrompt(table.game, seat, agent.personaPrompt, customPrompt)
        val conv = ClocktowerPrompt.buildConversation(table, seat, actionDesc)
        val spec = ClocktowerDecisions.whisperReplySpec(inviterSeat, inviterName, promptOverride = promptOverride)
        val fb = com.feature.clocktower.decision.ClocktowerWhisperReplyChoice(accept = false, reason = "")
        val res = askStructured(table, seat, agent, systemPrompt, conv, spec, { fb }) {
            ClocktowerHumanRequest.WhisperInviteConfirm(
                seat = seat,
                day = table.game.day,
                phase = ClocktowerPhase.DAY_WHISPER,
                inviterSeat = inviterSeat,
                inviterName = inviterName,
                promptTitle = humanTitle,
                promptBody = humanBody,
                acceptLabel = acceptLabel,
                declineLabel = declineLabel,
            )
        }
        return res.first.accept to res.first.reason
    }

    private suspend fun <T> askStructured(
        table: ClocktowerTable,
        seat: Int,
        agent: ClocktowerSeatAgent,
        systemPrompt: String,
        messages: List<ChatMessage>,
        spec: StructuredSpec<T>,
        fallback: () -> T,
        humanBuilder: () -> ClocktowerHumanRequest,
    ): Triple<T, String, TableTokenUsage> {
        val player = table.game.player(seat)
        if (player.isHuman) {
            onHumanRequest(humanBuilder())
            try {
                val raw = agent.ai.chat(messages, agent.model, systemPrompt, false, true, false)
                val parsed = runCatching { spec.decodeOrThrow(raw) }.getOrElse { fallback() }
                return Triple(parsed, "", TableTokenUsage())
            } finally {
                onHumanRequest(null)
            }
        }

        val batchAnchor = currentCoroutineContext()[NudgeBatchAnchor]?.epoch
        val batchNudged = batchAnchor != null && pacing.nudgeEpoch.value > batchAnchor
        val thinking = pacing.thinkingAllowed(seat, agent.thinkingEnabled) && !batchNudged
        val limitMs = pacing.limitMs(TurnKind.DECISION)
        val startNudge = pacing.nudgeEpoch.value
        val started = clock()
        var holdsBubble = false
        var lastPush = 0L
        var latestReasoning = ""
        var timedOut = false
        var nudged = false

        val pushReasoning: (suspend (String) -> Unit)? = if (thinking) {
            { reasoning ->
                latestReasoning = reasoning
                if (!holdsBubble) holdsBubble = bubbleCoordinator.claim(seat)
                if (holdsBubble) {
                    val now = System.currentTimeMillis()
                    if (lastPush == 0L || now - lastPush >= streamIntervalMs) {
                        lastPush = now
                        onLive(ClocktowerLive(seat, table.game.day, table.game.phase, reasoning = reasoning, isDecision = true))
                    }
                }
            }
        } else {
            null
        }

        val initialOutcome: StructuredOutcome<T>? = try {
            runWithLimitAndNudge(
                limitMs = limitMs,
                startNudge = startNudge,
                skipNudgeWatch = batchNudged,
                onTimedOutOrNudged = { tOut, nOut ->
                    timedOut = tOut
                    nudged = nOut
                },
            ) {
                agent.ai.decide(
                    messages = messages,
                    model = agent.model,
                    spec = spec,
                    fallback = fallback,
                    systemPrompt = systemPrompt,
                    enableThinking = thinking,
                    onReasoning = pushReasoning,
                )
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            if (t.isTimeoutLike()) {
                timedOut = true
                null
            } else {
                throw t
            }
        } finally {
            bubbleCoordinator.clearAndRelease(seat, holdsBubble) { onLive(null) }
        }

        var outcome = initialOutcome ?: StructuredOutcome(
            value = fallback(),
            reasoning = latestReasoning.trim(),
            attempts = 1,
            usedFallback = true,
            timedOut = timedOut || nudged,
        )
        val needConclude = (outcome.timedOut || nudged) &&
            !batchNudged &&
            thinking &&
            latestReasoning.isNotBlank()
        if (needConclude) {
            concludeDecision(
                agent = agent,
                messages = messages,
                systemPrompt = systemPrompt,
                spec = spec,
                fallback = fallback,
                accumulatedReasoning = latestReasoning,
                timedOut = outcome.timedOut,
                nudged = nudged,
            )?.let { concluded ->
                outcome = concluded.copy(usage = outcome.usage.plus(concluded.usage))
            }
        }

        val elapsed = clock() - started
        if (outcome.timedOut || nudged) {
            pacing.recordTimeout(seat, elapsed, TurnKind.DECISION, hidden = table.game.phase.isNight)
        } else {
            pacing.record(seat, elapsed, TurnKind.DECISION, timedOut = false, hidden = table.game.phase.isNight)
        }
        return Triple(outcome.value, outcome.reasoning, TableTokenUsage.from(outcome.usage))
    }

    private suspend fun askFreeText(
        table: ClocktowerTable,
        seat: Int,
        isWhisper: Boolean,
        prompt: String,
        humanRequest: ClocktowerHumanRequest,
    ): SpeechReply {
        val agent = agents.getValue(seat)
        val player = table.game.player(seat)
        val systemPrompt = ClocktowerPrompt.buildSystemPrompt(table.game, seat, agent.personaPrompt, customPrompt)
        val messages = ClocktowerPrompt.buildConversation(table, seat, prompt)

        if (player.isHuman) {
            onHumanRequest(humanRequest)
            try {
                val reply = agent.ai.chat(messages, agent.model, systemPrompt, false, false, false)
                val clean = sanitizeClocktowerSpeech(reply, seat, player.name)
                return SpeechReply(clean.ifEmpty { "我先过一轮，继续听大家聊。" })
            } finally {
                onHumanRequest(null)
            }
        }

        val thinking = pacing.thinkingAllowed(seat, agent.thinkingEnabled)
        val content = StringBuilder()
        val reasoning = StringBuilder()
        var usage = TokenUsage.EMPTY
        val started = clock()
        var holdsBubble = false
        var lastPush = 0L
        val speechMs = pacing.limitMs(TurnKind.SPEECH)
        val startNudge = pacing.nudgeEpoch.value
        val isHidden = isWhisper || table.game.phase.isNight
        var timedOut = false
        var nudged = false
        var cutReasoningByDegeneration = false

        try {
            runWithLimitAndNudge(
                limitMs = speechMs,
                startNudge = startNudge,
                onTimedOutOrNudged = { tOut, nOut ->
                    timedOut = tOut
                    nudged = nOut
                },
            ) {
                agent.ai.chatStream(messages, agent.model, systemPrompt, thinking, false, false)
                    .takeWhile { delta ->
                        if (delta.content.isNotEmpty()) content.append(delta.content)
                        if (delta.reasoning.isNotEmpty()) reasoning.append(delta.reasoning)
                        val cut = SpeechDegeneration.cutIndex(content)
                        if (cut != null) {
                            content.setLength(cut)
                            return@takeWhile false
                        }
                        if (content.isEmpty() && SpeechDegeneration.cutReasoningIndex(reasoning) != null) {
                            cutReasoningByDegeneration = true
                            return@takeWhile false
                        }
                        true
                    }
                    .collect { delta ->
                        delta.usage?.let { usage = it }
                        if (!holdsBubble) holdsBubble = bubbleCoordinator.claim(seat)
                        if (holdsBubble) {
                            val now = System.currentTimeMillis()
                            if (lastPush == 0L || now - lastPush >= streamIntervalMs) {
                                lastPush = now
                                onLive(
                                    ClocktowerLive(
                                        seat = seat,
                                        day = table.game.day,
                                        phase = table.game.phase,
                                        text = content.toString(),
                                        reasoning = reasoning.toString(),
                                        isDecision = false,
                                        usage = usage,
                                    ),
                                )
                            }
                        }
                    }
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            if (t.isTimeoutLike()) {
                timedOut = true
            } else if (content.isEmpty()) {
                throw t
            }
        } finally {
            bubbleCoordinator.clearAndRelease(seat, holdsBubble) { onLive(null) }
        }

        val elapsed = clock() - started
        if (timedOut || nudged) {
            pacing.recordTimeout(seat, elapsed, TurnKind.SPEECH, hidden = isHidden)
        } else {
            pacing.record(seat, elapsed, TurnKind.SPEECH, timedOut = false, hidden = isHidden)
        }

        val concluded = if (
            content.isEmpty() &&
            reasoning.isNotBlank() &&
            (timedOut || nudged || cutReasoningByDegeneration)
        ) {
            concludeSpeech(agent, messages, systemPrompt, reasoning.toString())?.let { reply ->
                usage = usage.plus(reply.usage)
                reply.text
            }
        } else {
            null
        }

        val raw = when {
            content.isNotBlank() -> content.toString()
            !concluded.isNullOrBlank() -> concluded
            else -> ""
        }
        val cleaned = sanitizeClocktowerSpeech(raw, seat, player.name)
        val finalText = cleaned.ifEmpty {
            if (isWhisper) "我先留意大家的发言节奏，晚点再聊。" else "我这轮先听大家怎么盘逻辑。"
        }
        val estUsage = if (usage.total > 0) {
            TableTokenUsage.from(usage)
        } else {
            val inEst = TokenCounter.estimate(systemPrompt) + messages.sumOf { TokenCounter.estimate(it.content) }
            val outEst = TokenCounter.estimate(finalText) + TokenCounter.estimate(reasoning.toString())
            TableTokenUsage(input = inEst, output = outEst, estimated = true)
        }
        return SpeechReply(text = finalText, reasoning = reasoning.toString().trim(), usage = estUsage)
    }

    private suspend fun <T> runWithLimitAndNudge(
        limitMs: Long,
        startNudge: Long,
        skipNudgeWatch: Boolean = false,
        onTimedOutOrNudged: (timedOut: Boolean, nudged: Boolean) -> Unit,
        block: suspend () -> T,
    ): T? = coroutineScope {
        var timedOut = false
        var nudged = false
        var workerDone = false
        val worker = async {
            try {
                block()
            } finally {
                workerDone = true
            }
        }
        val watcher = if (skipNudgeWatch) {
            null
        } else {
            launch {
                pacing.nudgeEpoch.first { it > startNudge }
                if (!workerDone) {
                    nudged = true
                    worker.cancel()
                }
            }
        }
        try {
            if (limitMs > 0L) {
                val res = withTimeoutOrNull(limitMs) { worker.await() }
                if (res == null && !nudged) {
                    timedOut = true
                    worker.cancel()
                }
                res
            } else {
                worker.await()
            }
        } catch (cancelled: CancellationException) {
            if (!currentCoroutineContext().isActive) throw cancelled
            if (nudged || timedOut) null else throw cancelled
        } finally {
            watcher?.cancel()
            onTimedOutOrNudged(timedOut, nudged)
        }
    }

    private suspend fun concludeSpeech(
        agent: ClocktowerSeatAgent,
        messages: List<ChatMessage>,
        systemPrompt: String,
        accumulatedReasoning: String,
    ): ChatReply? {
        val concludeMessages = buildConcludeMessages(
            messages = messages,
            accumulatedReasoning = accumulatedReasoning,
            directive = "思考时间到此为止，不要再继续分析或纠结，请立刻直接说出你的最终发言。",
        )
        val concludeMs = pacing.overrideConcludeMs ?: CONCLUDE_TIMEOUT_MS
        return runCatching {
            withTimeoutOrNull(concludeMs) {
                agent.ai.chatWithUsage(
                    messages = concludeMessages,
                    model = agent.model,
                    systemPrompt = systemPrompt,
                    enableThinking = false,
                    jsonMode = false,
                    webSearch = false,
                )
            }
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            null
        }
    }

    private suspend fun <T> concludeDecision(
        agent: ClocktowerSeatAgent,
        messages: List<ChatMessage>,
        systemPrompt: String,
        spec: StructuredSpec<T>,
        fallback: () -> T,
        accumulatedReasoning: String,
        timedOut: Boolean,
        nudged: Boolean,
    ): StructuredOutcome<T>? {
        val concludeMessages = buildConcludeMessages(
            messages = messages,
            accumulatedReasoning = accumulatedReasoning,
            directive = "思考到此为止，不要再继续分析，请立刻直接输出符合要求的 JSON 决定。",
        )
        val concludeMs = pacing.overrideConcludeMs ?: CONCLUDE_TIMEOUT_MS
        return runCatching {
            withTimeoutOrNull(concludeMs) {
                agent.ai.decide(
                    messages = concludeMessages,
                    model = agent.model,
                    spec = spec,
                    fallback = fallback,
                    systemPrompt = systemPrompt,
                    enableThinking = false,
                    maxAttempts = 2,
                    onReasoning = null,
                    webSearch = false,
                )
            }
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            null
        }?.let { res ->
            res.copy(
                reasoning = res.reasoning.ifBlank { accumulatedReasoning },
                timedOut = timedOut || nudged || res.timedOut,
            )
        }
    }

    private fun buildConcludeMessages(
        messages: List<ChatMessage>,
        accumulatedReasoning: String,
        directive: String,
    ): List<ChatMessage> = buildList {
        addAll(messages)
        val tail = accumulatedReasoning.trim().takeLast(CONCLUDE_REASONING_CHARS)
        if (tail.isNotEmpty() && messages.lastOrNull()?.role != ChatMessage.ASSISTANT) {
            add(ChatMessage.assistant(tail))
        }
        add(ChatMessage.user(directive))
    }

    companion object {
        private const val CONCLUDE_REASONING_CHARS = 1200
        private const val CONCLUDE_TIMEOUT_MS = 18_000L
        const val WHISPER_ROOM_MAX_ROUNDS = 2
        const val WHISPER_END_TOKEN = "【结束私聊】"
    }

    private fun ClocktowerTable.appendStoryteller(text: String): ClocktowerTable = append(
        ClocktowerMessage(
            day = game.day,
            phase = game.phase,
            seat = null,
            kind = ClocktowerMsgKind.STORYTELLER,
            visibility = TableVisibility.Public,
            text = text,
            createdAt = clock(),
        ),
    )

    private fun ClocktowerTable.appendSecret(
        seat: Int,
        text: String,
        reasoning: String = "",
        usage: TableTokenUsage = TableTokenUsage(),
    ): ClocktowerTable = append(
        ClocktowerMessage(
            day = game.day,
            phase = game.phase,
            seat = seat,
            kind = ClocktowerMsgKind.NIGHT_SECRET,
            visibility = TableVisibility.Private(seat),
            text = text,
            reasoning = reasoning,
            usage = usage,
            createdAt = clock(),
        ),
    )

    private suspend fun <T> StructuredSpec<T>.decodeOrThrow(raw: String): T {
        val outcome = object : com.core.ai.entity.IAI {
            override var brandName = ""
            override var company = ""
            override var modelSet = mutableSetOf<String>()
            override suspend fun requestModel() = Unit
            override suspend fun chat(message: String, model: String) = raw
            override suspend fun chat(messages: List<ChatMessage>, model: String, systemPrompt: String?, enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean) = raw
        }.decide(emptyList(), "", this, { error("parse") }, maxAttempts = 1)
        return outcome.value
    }
}

private val LEADING_THINKING_MODE_REGEX = Regex("""(?is)^\s*<thinking_mode>.*?(?:</thinking_mode>|\n|$)""")
private val LEADING_SYSTEM_ECHO_REGEX = Regex(
    """^(?:说书人已结算你的发言[。！!]?\s*|当前局面记录如下[：:]?\s*|第\s*\d+\s*天\([^)]*\)\s*(?:\[[^\]]+\]\s*[：:]\s*)?)""",
)

/**
 * 清洗模型正文开头可能带出的控制标签、系统历史记录前缀与重复说话人前缀。
 */
internal fun sanitizeClocktowerSpeech(
    raw: String,
    seat: Int,
    name: String,
): String {
    var text = ThinkTagSplitter.strip(raw.trim())
    text = LEADING_THINKING_MODE_REGEX.replaceFirst(text, "")
    text = ThinkTagSplitter.strip(text.trimStart())
    val escapedSeat = Regex.escape(seat.toString())
    val escapedName = Regex.escape(name.trim())
    val speakerPrefixRegex = Regex(
        """^(?:\*{0,2}\s*)?(?:\[?\s*${escapedSeat}\s*号(?:\s*[·•・\s]\s*${escapedName})?(?:\s*[·•・]\s*(?:广场公聊|广场插话|私聊|提名|投票))?\s*\]?|「${escapedName}」|${escapedName})\s*(?:\*{0,2}\s*[：:]\s*\*{0,2})\s*""",
    )
    repeat(4) {
        val before = text
        text = LEADING_SYSTEM_ECHO_REGEX.replaceFirst(text.trimStart(), "")
        text = speakerPrefixRegex.replaceFirst(text.trimStart(), "")
        if (text == before) return@repeat
    }
    return text.trim().removeSurrounding("\"")
}

/**
 * 将投票席位拆分为后台两轮并发：
 * - 第一轮：所有不依赖他人本轮投票结果即可自由表态的玩家；
 * - 第二轮：受其他存活/可投票角色选择约束的玩家（例如【管家】需等主人完成投票后再判定是否可举手）。
 */
internal fun partitionVoteWaves(
    eligibleVoters: List<Int>,
    game: ClocktowerGame,
): Pair<List<Int>, List<Int>> {
    val eligibleSet = eligibleVoters.toSet()
    val wave1 = mutableListOf<Int>()
    val wave2 = mutableListOf<Int>()
    for (seat in eligibleVoters) {
        val player = game.player(seat)
        val dependsOnOtherVote = player.trueRole == ClocktowerRole.BUTLER &&
            player.butlerMasterSeat != null &&
            player.butlerMasterSeat in eligibleSet
        if (dependsOnOtherVote) wave2 += seat else wave1 += seat
    }
    return wave1 to wave2
}

private fun buildWhisperRoomPrompt(
    roomSize: Int,
    speakerIndex: Int,
    turnRound: Int,
    othersNames: String,
): String {
    if (turnRound >= ClocktowerDirector.WHISPER_ROOM_MAX_ROUNDS) {
        val roomLabel = if (roomSize >= 3) "3 人密室" else "私聊密室"
        return "${roomLabel}进入第 $turnRound/${ClocktowerDirector.WHISPER_ROOM_MAX_ROUNDS} 轮对话（每人最多两轮，聊完即关闭密室）。" +
            "请针对 $othersNames 的发言补充追问或回应（35–80字）；若无需继续，只回复「${ClocktowerDirector.WHISPER_END_TOKEN}」即可直接结束并关闭本间密室。"
    }
    return when {
        speakerIndex == 0 && roomSize >= 3 ->
            "你正在和 $othersNames 进行 3 人私密悄悄话（密室外的人听不到，但参与者可能转述；本间密室最多每人两轮，完毕后关闭）。请说一句试探或交换信息的话（35–80字）。"
        speakerIndex == 0 ->
            "你正在和 $othersNames 进行私密悄悄话（旁人听不到，但对方可能转述；本间密室最多每人两轮，完毕后关闭）。请说一句试探或交换信息的话（35–80字）。"
        roomSize >= 3 ->
            "密室内 $othersNames 刚才已发言（密室外的人听不到；本间密室最多每人两轮）。请针对上述内容简洁回应一句（35–80字）。"
        else ->
            "$othersNames 刚在私聊中对你说了上述内容（旁人听不到；本间密室最多每人两轮）。请简洁回应一句（35–80字）。"
    }
}

private val WHISPER_END_SIGNALS = setOf(
    ClocktowerDirector.WHISPER_END_TOKEN,
    "【结束】",
    "[结束私聊]",
    "[结束]",
    "结束私聊",
)

internal fun isWhisperEndSignal(raw: String): Boolean {
    val normalized = raw.trim()
        .removeSurrounding("\"")
        .trimEnd('。', '！', '!', '.', ' ')
    return normalized in WHISPER_END_SIGNALS
}
