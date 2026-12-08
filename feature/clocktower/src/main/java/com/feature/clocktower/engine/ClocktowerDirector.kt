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
import com.feature.clocktower.decision.ClocktowerTargetAndRoleChoice
import com.feature.clocktower.game.ClocktowerActiveVoteCheckpoint
import com.feature.clocktower.game.ClocktowerGame
import com.feature.clocktower.game.ClocktowerPhase
import com.feature.clocktower.game.ClocktowerPlayer
import com.feature.clocktower.game.ClocktowerRole
import com.feature.clocktower.game.ClocktowerSetupRules
import com.feature.clocktower.game.ClocktowerTeam
import com.feature.clocktower.game.ClocktowerWhisperCheckpoint
import com.feature.clocktower.game.ClocktowerWinner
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
        val alertBanner: String? = null,
    ) : ClocktowerHumanRequest

    data class StorytellerTargetPick(
        override val seat: Int,
        override val day: Int,
        override val phase: ClocktowerPhase,
        val title: String,
        val subtitle: String,
        val allowPass: Boolean = true,
        val validTargets: List<Int>,
        val alertBanner: String? = null,
    ) : ClocktowerHumanRequest
}

class ClocktowerDirector(
    private val agents: Map<Int, ClocktowerSeatAgent>,
    private val random: Random = Random.Default,
    private val clock: () -> Long = System::currentTimeMillis,
    private val pacing: TablePacing = TablePacing(),
    private val customPrompt: String? = null,
    private val streamIntervalMs: Long = 80L,
    private val duskPauseMs: Long = 1_000L,
    private val controls: ClocktowerLiveControls? = null,
    private val storytellerAi: IAI? = null,
    private val isDuskPauseEnabled: () -> Boolean = { true },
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
                    .also { onUpdate(it) }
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
        var table = initial.copy(game = initial.game.refreshPassiveAuras())
        onProgress(ClocktowerProgress(day = 1, phase = ClocktowerPhase.FIRST_NIGHT, step = 0, total = 5, note = "首夜降临"))

        // 1. 爪牙互认环节：说书人先唤醒全部爪牙，指出谁是恶魔并互认同伴爪牙
        val minions = table.game.players.filter { it.effectiveRole.team == ClocktowerTeam.MINION }
        val demon = table.game.players.firstOrNull { it.isDemon }
        if (table.game.nightProgressStep < 1) {
            if (minions.isNotEmpty()) {
                onProgress(ClocktowerProgress(day = 1, phase = ClocktowerPhase.FIRST_NIGHT, step = 1, total = 5, note = "唤醒爪牙互认"))
                for (m in minions) {
                    val mKey = "first_minion_${m.seat}"
                    if (mKey in table.game.nightCompletedKeys) continue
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
                    table = table.copy(
                        game = table.game.appendStoryHint(m.seat, minionMsg)
                            .copy(nightCompletedKeys = table.game.nightCompletedKeys + mKey),
                    ).appendSecret(m.seat, minionMsg)
                    onTranscript(table)
                }
            }
            table = table.copy(game = table.game.copy(nightProgressStep = 1))
            onTranscript(table)
        }

        // 2. 恶魔唤醒环节：说书人告知恶魔爪牙、三个伪装，以及（若在场）疯子身份
        if (table.game.nightProgressStep < 2) {
            if (demon != null && "first_demon_${demon.seat}" !in table.game.nightCompletedKeys) {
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
                val lunatic = table.game.players.firstOrNull { it.trueRole == ClocktowerRole.LUNATIC }
                val lunaticText = if (lunatic != null) {
                    "此外，${lunatic.seat}号「${lunatic.name}」是以为自己是恶魔的【疯子】。"
                } else ""
                val suggestedDemonMsg = "【首夜·恶魔密信】$minionText$bluffText$lunaticText"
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
                    .copy(nightCompletedKeys = table.game.nightCompletedKeys + "first_demon_${demon.seat}")
                table = table.copy(game = g).appendSecret(demon.seat, demonMsg)
                onTranscript(table)
            }
            val lunatic = table.game.players.firstOrNull { it.trueRole == ClocktowerRole.LUNATIC }
            if (lunatic != null && "first_lunatic_${lunatic.seat}" !in table.game.nightCompletedKeys) {
                val fakeMinionCount = ClocktowerSetupRules.baseDistribution(table.game.players.size).minions
                val fakeMinions = table.game.players
                    .filter { it.seat != lunatic.seat }
                    .shuffled(random)
                    .take(fakeMinionCount)
                val fakeBluffs = ClocktowerSetupRules.rolesFor(table.game.script)
                    .filter { r -> !r.team.isEvil && table.game.players.none { p -> p.trueRole == r } }
                    .shuffled(random)
                    .take(3)
                val fakeMinionText = if (fakeMinions.isNotEmpty()) {
                    "你的爪牙队友是：${fakeMinions.joinToString("、") { "${it.seat}号「${it.name}」" }}。"
                } else {
                    "本局场上无爪牙同伴。"
                }
                val fakeBluffText = if (fakeBluffs.isNotEmpty()) {
                    "场外三个不在场的善良伪装角色：${fakeBluffs.joinToString("、") { it.zhName }}。"
                } else {
                    "准备迎战善良阵营。"
                }
                val suggestedLunaticMsg = "【首夜·恶魔密信】$fakeMinionText$fakeBluffText"
                val lunaticMsg = resolveStorytellerDelivery(
                    table = table,
                    target = lunatic,
                    roleTitle = "${lunatic.apparentRole.zhName}（疯子伪装）",
                    teamLabel = lunatic.apparentRole.team.label,
                    abilitySummary = lunatic.apparentRole.abilitySummary,
                    contextSummary = "首夜唤醒【疯子】${lunatic.seat}号（以为自己是${lunatic.apparentRole.zhName}）：请为其指定虚假爪牙与三个伪装身份\n${describeGrimoireOverview(table.game)}",
                    suggestedInfo = suggestedLunaticMsg,
                )
                table = table.copy(
                    game = table.game.appendStoryHint(lunatic.seat, lunaticMsg)
                        .copy(nightCompletedKeys = table.game.nightCompletedKeys + "first_lunatic_${lunatic.seat}"),
                ).appendSecret(lunatic.seat, lunaticMsg)
                onTranscript(table)
            }
            table = table.copy(game = table.game.copy(nightProgressStep = 2))
            onTranscript(table)
        }

        // 2b. 镜像双子互认
        if (table.game.nightProgressStep < 3) {
            val etSeat = table.game.evilTwinSeat
            val gtSeat = table.game.goodTwinSeat
            if (etSeat != null && gtSeat != null) {
                val et = table.game.player(etSeat)
                val gt = table.game.player(gtSeat)
                if ("first_twin_$etSeat" !in table.game.nightCompletedKeys) {
                    val etMsg = resolveStorytellerDelivery(
                        table, et, et.effectiveRole.zhName, et.effectiveRole.team.label, et.effectiveRole.abilitySummary,
                        "镜像双子互认：你的善良双子配对者是 ${gt.seat}号「${gt.name}」(${gt.trueRole.zhName})",
                        "【首夜·镜像双子】你的对立善良双子是 ${gt.seat} 号「${gt.name}」（角色为【${gt.trueRole.zhName}】），你们双方必须分清真假！",
                    )
                    table = table.copy(
                        game = table.game.appendStoryHint(etSeat, etMsg)
                            .copy(nightCompletedKeys = table.game.nightCompletedKeys + "first_twin_$etSeat"),
                    ).appendSecret(etSeat, etMsg)
                    onTranscript(table)
                }
                if ("first_twin_$gtSeat" !in table.game.nightCompletedKeys) {
                    val gtMsg = resolveStorytellerDelivery(
                        table, gt, gt.effectiveRole.zhName, gt.effectiveRole.team.label, gt.effectiveRole.abilitySummary,
                        "镜像双子互认：你的邪恶双子配对者是 ${et.seat}号「${et.name}」（镜像双子）",
                        "【首夜·镜像双子】${et.seat} 号「${et.name}」是你的邪恶双子【镜像双子】，他也自称是【${gt.trueRole.zhName}】！保护自己别被处决。",
                    )
                    table = table.copy(
                        game = table.game.appendStoryHint(gtSeat, gtMsg)
                            .copy(nightCompletedKeys = table.game.nightCompletedKeys + "first_twin_$gtSeat"),
                    ).appendSecret(gtSeat, gtMsg)
                    onTranscript(table)
                }
            }
            table = table.copy(game = table.game.copy(nightProgressStep = 3))
            onTranscript(table)
        }

        // 3. 首夜干扰/选择类行动角色（哲学家/水手/投毒者/侍臣/舞蛇人/教父/魔鬼代言人/女巫/洗脑师/普卡）
        if (table.game.nightProgressStep < 4) {
            val firstUtilityRoles = listOf(
                ClocktowerRole.PHILOSOPHER,
                ClocktowerRole.SAILOR,
                ClocktowerRole.POISONER,
                ClocktowerRole.COURTIER,
                ClocktowerRole.SNAKE_CHARMER,
                ClocktowerRole.DEVILS_ADVOCATE,
                ClocktowerRole.WITCH,
                ClocktowerRole.CERENOVUS,
            )
            val philSecondaryUtilityDone = mutableSetOf<Int>()
            for (uRole in firstUtilityRoles) {
                val actors = table.game.alivePlayers.filter { p ->
                    p.apparentRole == uRole && (
                        !p.registeredWokeTonight ||
                            (uRole != ClocktowerRole.PHILOSOPHER && p.philosopherOriginalRole != null && p.seat !in philSecondaryUtilityDone)
                        )
                }
                for (actor in actors) {
                    if (actor.philosopherOriginalRole != null && uRole != ClocktowerRole.PHILOSOPHER) {
                        philSecondaryUtilityDone += actor.seat
                    }
                    table = runNightUtilityActor(table, actor, isFirstNight = true)
                    onTranscript(table)
                }
            }
            table = table.copy(game = table.game.copy(nightProgressStep = 4))
            onTranscript(table)
        }

        // 3b. 首夜若恶魔（或疯子以为自己是）为普卡，首夜使一名目标中毒
        if (table.game.nightProgressStep < 5) {
            table.game.alivePlayers.firstOrNull {
                it.trueRole == ClocktowerRole.LUNATIC && it.apparentRole == ClocktowerRole.PUKKA && !it.registeredWokeTonight
            }?.let { lunatic ->
                val targets = table.game.alivePlayers.filter { it.seat != lunatic.seat }.map { it.seat }
                if (targets.isNotEmpty()) {
                    val chosen = askSeatTarget(table, lunatic.seat, targets, false, "首夜【普卡】选择一名玩家下毒。") {
                        ClocktowerHumanRequest.NightTarget(lunatic.seat, 1, ClocktowerPhase.FIRST_NIGHT, ClocktowerRole.PUKKA, "选择今晚下毒目标", targets)
                    }
                    val t = chosen.value ?: targets.random(random)
                    table = table.copy(game = table.game.markWokeTonight(lunatic.seat).copy(lunaticLastTargets = listOf(t)))
                        .appendSecret(lunatic.seat, "【第 1 夜·普卡】你向 $t 号下毒。", chosen.reasoning, chosen.usage)
                    demon?.let {
                        table = table.appendSecret(it.seat, "【疯子动向】第 1 夜疯子 ${lunatic.seat}号选择了对 $t 号下手。")
                    }
                    onTranscript(table)
                }
            }
            table.game.alivePlayers.firstOrNull { it.effectiveRole == ClocktowerRole.PUKKA && !it.registeredWokeTonight }?.let { pukka ->
                val targets = table.game.alivePlayers.filter { it.seat != pukka.seat }.map { it.seat }
                if (targets.isNotEmpty()) {
                    val chosen = askSeatTarget(table, pukka.seat, targets, false, "首夜【普卡】选择一名玩家下毒（对方将在明晚死亡）。") {
                        ClocktowerHumanRequest.NightTarget(pukka.seat, 1, ClocktowerPhase.FIRST_NIGHT, ClocktowerRole.PUKKA, "普卡：选择今晚下毒目标", targets)
                    }
                    val t = chosen.value ?: targets.random(random)
                    val poisonedGame = table.game.applyPoison(t, pukka.seat).copy(pukkaPoisonedSeat = t).markWokeTonight(pukka.seat)
                    table = table.copy(game = poisonedGame)
                        .appendSecret(pukka.seat, "【第 1 夜·普卡】你向 $t 号下毒。", chosen.reasoning, chosen.usage)
                    onTranscript(table)
                }
            }
            table = table.copy(game = table.game.copy(nightProgressStep = 5))
            onTranscript(table)
        }

        // 4. 按首夜唤醒顺序分发信息 & 选择目标（独立角色并发唤醒，侍女/数学家紧随其后顺序结算）
        if (table.game.nightProgressStep < 6) {
            val firstNightRoles = listOf(
                ClocktowerRole.GODFATHER,
                ClocktowerRole.WASHERWOMAN,
                ClocktowerRole.LIBRARIAN,
                ClocktowerRole.INVESTIGATOR,
                ClocktowerRole.CHEF,
                ClocktowerRole.EMPATH,
                ClocktowerRole.FORTUNE_TELLER,
                ClocktowerRole.GRANDMOTHER,
                ClocktowerRole.CLOCKMAKER,
                ClocktowerRole.DREAMER,
                ClocktowerRole.SEAMSTRESS,
                ClocktowerRole.BUTLER,
                ClocktowerRole.SPY,
                ClocktowerRole.CHAMBERMAID,
                ClocktowerRole.MATHEMATICIAN,
            )
            table = runNightInfoAndChoiceStage(
                initial = table,
                day = 1,
                phase = ClocktowerPhase.FIRST_NIGHT,
                roles = firstNightRoles,
                includeDeadRetained = false,
            )
        }

        val dawnGame = table.game.enterDawn(emptyList())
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
        val nightDeaths = table.game.pendingNightDeaths.toMutableList()
        var ravenkeeperTrigger: Int? = table.game.pendingRavenkeeperSeat
        var sageTrigger: Int? = table.game.pendingSageSeat
        onProgress(ClocktowerProgress(day, ClocktowerPhase.OTHER_NIGHT, 0, 6, note = "第 $day 夜降临"))

        fun syncNightState(step: Int = table.game.nightProgressStep) {
            table = table.copy(
                game = table.game.copy(
                    nightProgressStep = maxOf(table.game.nightProgressStep, step),
                    pendingNightDeaths = nightDeaths.distinct(),
                    pendingRavenkeeperSeat = ravenkeeperTrigger,
                    pendingSageSeat = sageTrigger,
                ),
            )
        }

        // 1. 夜晚干扰/守护/醉酒/赌命角色（哲学家/水手/投毒者/旅店老板/侍臣/赌徒/舞蛇人/僧侣/魔鬼代言人/女巫/洗脑师/麻脸巫婆）
        if (table.game.nightProgressStep < 1) {
            val otherUtilityRoles = listOf(
                ClocktowerRole.PHILOSOPHER,
                ClocktowerRole.SAILOR,
                ClocktowerRole.POISONER,
                ClocktowerRole.INNKEEPER,
                ClocktowerRole.COURTIER,
                ClocktowerRole.GAMBLER,
                ClocktowerRole.SNAKE_CHARMER,
                ClocktowerRole.MONK,
                ClocktowerRole.DEVILS_ADVOCATE,
                ClocktowerRole.WITCH,
                ClocktowerRole.CERENOVUS,
                ClocktowerRole.PIT_HAG,
            )
            val philSecondaryUtilityDone = mutableSetOf<Int>()
            for (uRole in otherUtilityRoles) {
                val actors = table.game.players.filter { p ->
                    (p.alive || p.vigormortisRetained) && p.apparentRole == uRole && (
                        !p.registeredWokeTonight ||
                            (uRole != ClocktowerRole.PHILOSOPHER && p.philosopherOriginalRole != null && p.seat !in philSecondaryUtilityDone)
                        )
                }
                for (actor in actors) {
                    if (table.game.isFinished) break
                    if (actor.philosopherOriginalRole != null && uRole != ClocktowerRole.PHILOSOPHER) {
                        philSecondaryUtilityDone += actor.seat
                    }
                    val aliveBefore = table.game.alivePlayers.map { it.seat }.toSet()
                    table = runNightUtilityActor(table, actor, isFirstNight = false)
                    val diedFromUtility = aliveBefore - table.game.alivePlayers.map { it.seat }.toSet()
                    nightDeaths += diedFromUtility
                    syncNightState()
                    onTranscript(table)
                }
            }
            syncNightState(1)
            onTranscript(table)
        }

        // 2. 驱魔人
        if (table.game.nightProgressStep < 2) {
            table.game.alivePlayers.firstOrNull { it.apparentRole == ClocktowerRole.EXORCIST && !it.registeredWokeTonight }?.let { ex ->
                val targets = table.game.alivePlayers.filter { it.seat != ex.seat && it.seat != table.game.exorcistLastTarget }.map { it.seat }
                if (targets.isNotEmpty()) {
                    val chosen = askSeatTarget(table, ex.seat, targets, false, "第 $day 夜【驱魔人】选择一名玩家（不能与昨晚相同）；若是恶魔则今晚无法行动。") {
                        ClocktowerHumanRequest.NightTarget(ex.seat, day, ClocktowerPhase.OTHER_NIGHT, ClocktowerRole.EXORCIST, "驱魔人：选择今晚驱魔目标", targets)
                    }
                    val t = chosen.value ?: targets.random(random)
                    val (g, hitDemon) = table.game.markWokeTonight(ex.seat).applyExorcist(ex.seat, t)
                    table = table.copy(game = g).appendSecret(ex.seat, "【第 $day 夜·驱魔人】你选择了 $t 号。", chosen.reasoning, chosen.usage)
                    if (hitDemon) {
                        table = table.appendSecret(t, "【第 $day 夜·警报】${ex.seat}号「${ex.name}」是【驱魔人】，今晚阻止了你的行动！")
                    }
                    onTranscript(table)
                }
            }
            syncNightState(2)
            onTranscript(table)
        }

        // 3. 疯子先醒来假装杀人并把目标提示给真恶魔
        val realDemon = table.game.players.firstOrNull { it.trulyAlive && it.isDemon }
        if (table.game.nightProgressStep < 3) {
            table.game.alivePlayers.firstOrNull { it.trueRole == ClocktowerRole.LUNATIC && !it.registeredWokeTonight }?.let { lunatic ->
                val canWakeLunatic = lunatic.apparentRole != ClocktowerRole.ZOMBUUL || table.game.nobodyDiedToday
                val rawTargets = table.game.alivePlayers.map { it.seat }
                val targets = if (lunatic.apparentRole == ClocktowerRole.IMP) {
                    rawTargets
                } else {
                    rawTargets.filter { it != lunatic.seat }.ifEmpty { rawTargets }
                }
                if (canWakeLunatic && targets.isNotEmpty()) {
                    val allowPass = lunatic.apparentRole == ClocktowerRole.PO
                    val actionDesc = if (allowPass) {
                        "第 $day 夜【珀】选择今晚杀 1 名玩家，或填 null 放弃杀人进行蓄力。"
                    } else {
                        "第 $day 夜【${lunatic.apparentRole.zhName}】选择今晚行动目标。"
                    }
                    val chosen = askSeatTarget(table, lunatic.seat, targets, allowPass, actionDesc) {
                        ClocktowerHumanRequest.NightTarget(lunatic.seat, day, ClocktowerPhase.OTHER_NIGHT, lunatic.apparentRole, "${lunatic.apparentRole.zhName}：选择今晚击杀目标", targets)
                    }
                    val t = chosen.value ?: if (allowPass) null else targets.random(random)
                    val updatedGame = table.game.markWokeTonight(lunatic.seat).copy(lunaticLastTargets = listOfNotNull(t))
                    table = if (t != null) {
                        var next = table.copy(game = updatedGame)
                            .appendSecret(lunatic.seat, "【第 $day 夜·${lunatic.apparentRole.zhName}】你今晚选择了 $t 号。", chosen.reasoning, chosen.usage)
                        realDemon?.let {
                            next = next.appendSecret(it.seat, "【疯子动向】第 $day 夜疯子 ${lunatic.seat}号选择了 $t 号。")
                        }
                        next
                    } else {
                        var next = table.copy(game = updatedGame)
                            .appendSecret(lunatic.seat, "【第 $day 夜·珀】你今晚选择了放弃击杀进行蓄力。", chosen.reasoning, chosen.usage)
                        realDemon?.let {
                            next = next.appendSecret(it.seat, "【疯子动向】第 $day 夜疯子 ${lunatic.seat}号选择了蓄力（未选目标）。")
                        }
                        next
                    }
                    onTranscript(table)
                }
            }
            syncNightState(3)
            onTranscript(table)
        }

        // 3b. 普卡上一夜下毒目标毒发死亡（在驱魔人与本夜干扰之后结算）
        if (table.game.nightProgressStep < 4) {
            val pukka = table.game.players.firstOrNull { it.trulyAlive && it.effectiveRole == ClocktowerRole.PUKKA }
            val prevPukkaPoisonSeat = table.game.pukkaPoisonedSeat
            if (prevPukkaPoisonSeat != null) {
                if (pukka != null && table.game.exorcistTargetSeat != pukka.seat && table.game.isSoberAndHealthy(pukka.seat)) {
                    val bounceOverrides = resolveMayorBounceOverrides(table, listOf(prevPukkaPoisonSeat))
                    val deferSweetheart = table.game.humanStoryteller && storytellerAi != null
                    val outcome = table.game.resolveSingleNightKill(
                        targetSeat = prevPukkaPoisonSeat,
                        killerSeat = pukka.seat,
                        byDemon = true,
                        random = random,
                        mayorBounceTargetOverride = bounceOverrides,
                        deferSweetheartDrunk = deferSweetheart,
                    )
                    table = table.copy(game = outcome.game.copy(pukkaPoisonedSeat = null))
                    table = ensureHumanSweetheartDrunk(table)
                    nightDeaths += outcome.diedSeats
                    if (ravenkeeperTrigger == null) ravenkeeperTrigger = outcome.ravenkeeperTriggerSeat
                    if (sageTrigger == null) sageTrigger = outcome.sageTriggerSeat
                } else {
                    table = table.copy(game = table.game.copy(pukkaPoisonedSeat = null))
                }
            }
            syncNightState(4)
            onTranscript(table)
        }

        // 4. 真恶魔行动（兼顾理发师换位 / 僵怖 / 普卡 / 沙巴洛斯 / 珀 / 小恶魔 / 方古 / 亡骨魔 / 诺-达鲺 / 涡流）
        if (table.game.nightProgressStep < 5) {
            if (!table.game.isFinished && realDemon != null && !realDemon.registeredWokeTonight) {
                val demonRes = runRealDemonNightAction(table, realDemon, day)
                table = demonRes.table
                nightDeaths += demonRes.diedSeats
                if (ravenkeeperTrigger == null) ravenkeeperTrigger = demonRes.ravenkeeperTrigger
                if (sageTrigger == null) sageTrigger = demonRes.sageTrigger
            }
            syncNightState(5)
            onTranscript(table)
        }

        // 5. 恶魔之后结算：刺客 / 教父额外杀人 / 教授复活 / 修补匠意外死亡 / 造谣者 / 月之子
        if (!table.game.isFinished && table.game.nightProgressStep < 6) {
            // 刺客（每局限一次，无视一切保护）
            table.game.players.firstOrNull {
                (it.alive || it.vigormortisRetained) &&
                    it.effectiveRole == ClocktowerRole.ASSASSIN &&
                    !it.abilityUsed &&
                    "other_assassin_${it.seat}" !in table.game.nightCompletedKeys
            }?.let { assassin ->
                val targets = table.game.alivePlayers.filter { it.seat != assassin.seat }.map { it.seat }
                val doneKey = "other_assassin_${assassin.seat}"
                if (targets.isNotEmpty()) {
                    val chosen = askSeatTarget(table, assassin.seat, targets, true, "第 $day 夜【刺客】（每局限一次，可跳过）是否刺杀一名玩家（无视免死保护）？") {
                        ClocktowerHumanRequest.NightTarget(assassin.seat, day, ClocktowerPhase.OTHER_NIGHT, ClocktowerRole.ASSASSIN, "刺客：选择刺杀目标（可跳过）", targets)
                    }
                    val t = chosen.value
                    if (t != null) {
                        var g = table.game.copy(
                            players = table.game.players.map { if (it.seat == assassin.seat) it.copy(abilityUsed = true) else it },
                            nightCompletedKeys = table.game.nightCompletedKeys + doneKey,
                        ).markWokeTonight(assassin.seat)
                        if (g.isSoberAndHealthy(assassin.seat)) {
                            val deferSweetheart = table.game.humanStoryteller && storytellerAi != null
                            val out = g.resolveSingleNightKill(
                                t,
                                assassin.seat,
                                byDemon = false,
                                ignoreProtection = true,
                                random = random,
                                deferSweetheartDrunk = deferSweetheart,
                            )
                            g = out.game
                            nightDeaths += out.diedSeats
                            if (ravenkeeperTrigger == null) ravenkeeperTrigger = out.ravenkeeperTriggerSeat
                        }
                        table = table.copy(game = g).appendSecret(assassin.seat, "【第 $day 夜·刺客】你对 $t 号发动刺杀。", chosen.reasoning, chosen.usage)
                        table = ensureHumanSweetheartDrunk(table)
                    } else {
                        table = table.copy(game = table.game.copy(nightCompletedKeys = table.game.nightCompletedKeys + doneKey))
                    }
                    syncNightState()
                    onTranscript(table)
                }
            }

            // 教父（若今日有外来者死亡，今晚额外杀人）
            if (!table.game.isFinished && table.game.outsiderDiedToday) {
                table.game.players.firstOrNull {
                    (it.alive || it.vigormortisRetained) &&
                        it.effectiveRole == ClocktowerRole.GODFATHER &&
                        "other_godfather_${it.seat}" !in table.game.nightCompletedKeys
                }?.let { gf ->
                    val targets = table.game.alivePlayers.filter { it.seat != gf.seat }.map { it.seat }
                    if (targets.isNotEmpty()) {
                        val chosen = askSeatTarget(table, gf.seat, targets, false, "今日已有外来者死亡！第 $day 夜【教父】可额外杀害一名玩家。") {
                            ClocktowerHumanRequest.NightTarget(gf.seat, day, ClocktowerPhase.OTHER_NIGHT, ClocktowerRole.GODFATHER, "教父：选择额外击杀目标", targets)
                        }
                        val t = chosen.value ?: targets.random(random)
                        var g = table.game.markWokeTonight(gf.seat)
                            .copy(nightCompletedKeys = table.game.nightCompletedKeys + "other_godfather_${gf.seat}")
                        if (g.isSoberAndHealthy(gf.seat)) {
                            val deferSweetheart = table.game.humanStoryteller && storytellerAi != null
                            val out = g.resolveSingleNightKill(
                                t,
                                gf.seat,
                                byDemon = false,
                                ignoreProtection = false,
                                random = random,
                                deferSweetheartDrunk = deferSweetheart,
                            )
                            g = out.game
                            nightDeaths += out.diedSeats
                            if (ravenkeeperTrigger == null) ravenkeeperTrigger = out.ravenkeeperTriggerSeat
                        }
                        table = table.copy(game = g).appendSecret(gf.seat, "【第 $day 夜·教父】你追杀了 $t 号。", chosen.reasoning, chosen.usage)
                        table = ensureHumanSweetheartDrunk(table)
                        syncNightState()
                        onTranscript(table)
                    }
                }
            }

            // 教授（每局限一次复活一名死亡镇民）
            if (!table.game.isFinished) {
                val deadSeats = table.game.players.filter { !it.alive }.map { it.seat }
                if (deadSeats.isNotEmpty()) {
                    table.game.alivePlayers.firstOrNull {
                        it.apparentRole == ClocktowerRole.PROFESSOR &&
                            !it.abilityUsed &&
                            "other_prof_${it.seat}" !in table.game.nightCompletedKeys
                    }?.let { prof ->
                        val doneKey = "other_prof_${prof.seat}"
                        val chosen = askSeatTarget(table, prof.seat, deadSeats, true, "第 $day 夜【教授】（每局限一次，可跳过）是否指定一名已死亡玩家？若是镇民则复活。") {
                            ClocktowerHumanRequest.NightTarget(prof.seat, day, ClocktowerPhase.OTHER_NIGHT, ClocktowerRole.PROFESSOR, "教授：选择要复活的玩家（可跳过）", deadSeats)
                        }
                        val t = chosen.value
                        if (t != null) {
                            val (g, revived) = table.game.markWokeTonight(prof.seat).applyProfessorRevive(prof.seat, t)
                            if (revived) nightDeaths.remove(t)
                            table = table.copy(game = g.copy(nightCompletedKeys = g.nightCompletedKeys + doneKey))
                                .appendSecret(prof.seat, "【第 $day 夜·教授】你指定了 $t 号${if (revived) "，对方是镇民并复活" else "，未产生复活"}。", chosen.reasoning, chosen.usage)
                        } else {
                            table = table.copy(game = table.game.copy(nightCompletedKeys = table.game.nightCompletedKeys + doneKey))
                        }
                        syncNightState()
                        onTranscript(table)
                    }
                }
            }

            // 修补匠意外死亡（说书人在场时由说书人裁定，否则保留 12% 夜间随机触发）
            if (!table.game.isFinished) {
                table.game.alivePlayers.firstOrNull {
                    it.effectiveRole == ClocktowerRole.TINKER &&
                        "other_tinker_${it.seat}" !in table.game.nightCompletedKeys
                }?.let { tinker ->
                    val doneKey = "other_tinker_${tinker.seat}"
                    val shouldKill = if (table.game.humanStoryteller && storytellerAi != null) {
                        val picked = resolveStorytellerSeatPick(
                            table = table,
                            title = "【修补匠】第 $day 夜裁定",
                            subtitle = "修补匠 ${tinker.seat}号「${tinker.name}」存活中。点击该玩家使其今晚意外死亡；点跳过则安全度过。",
                            validTargets = listOf(tinker.seat),
                            allowPass = true,
                            referenceSeat = tinker.seat,
                        )
                        picked == tinker.seat
                    } else {
                        random.nextFloat() < 0.12f
                    }
                    if (shouldKill) {
                        val deferSweetheart = table.game.humanStoryteller && storytellerAi != null
                        val out = table.game.resolveSingleNightKill(
                            tinker.seat,
                            byDemon = false,
                            ignoreProtection = false,
                            random = random,
                            deferSweetheartDrunk = deferSweetheart,
                        )
                        table = ensureHumanSweetheartDrunk(
                            table.copy(game = out.game.copy(nightCompletedKeys = out.game.nightCompletedKeys + doneKey)),
                        )
                        nightDeaths += out.diedSeats
                    } else {
                        table = table.copy(game = table.game.copy(nightCompletedKeys = table.game.nightCompletedKeys + doneKey))
                    }
                    syncNightState()
                    onTranscript(table)
                }
            }

            // 造谣者裁定（若造谣者今日公开造谣，由说书人判定所言属实与否并指定夜间死亡玩家）
            if (!table.game.isFinished && table.game.gossipStatementToday != null && "other_gossip" !in table.game.nightCompletedKeys) {
                val gossipStatement = table.game.gossipStatementToday!!
                val gossipSeat = table.game.gossipSpeakerSeatToday
                val gossipActor = gossipSeat?.let { table.game.findPlayer(it) }
                val gossipSober = gossipActor != null && gossipActor.effectiveRole == ClocktowerRole.GOSSIP && table.game.isSoberAndHealthy(gossipActor.seat)
                val aliveTargets = table.game.alivePlayers.map { it.seat }
                val pickedKill = if (table.game.humanStoryteller && storytellerAi != null && aliveTargets.isNotEmpty()) {
                    val dpReasons = gossipActor?.let { describeDrunkOrPoisonReasons(table.game, it) }.orEmpty()
                    val statusTag = if (gossipSober) {
                        "造谣者清醒健康（若所言属实，可指定 1 人死亡）"
                    } else {
                        "造谣者已醉酒/中毒（${dpReasons.joinToString("/").ifBlank { "醉毒" }}）：即使所言属实也不触发死亡"
                    }
                    val gossipAlert = if (!gossipSober) {
                        "☠️【能力失效警告】造谣者 ${gossipSeat ?: "?"}号 当前处于【${dpReasons.joinToString("/").ifBlank { "醉毒" }}】状态！即使造谣为真也不生效，请点跳过！"
                    } else null
                    resolveStorytellerSeatPick(
                        table = table,
                        title = "【造谣者】第 $day 夜裁定",
                        subtitle = "${gossipSeat ?: "?"}号白天公开造谣：「$gossipStatement」\n状态：$statusTag。\n${describeGrimoireOverview(table.game)}\n若所言属实请点选今晚死亡的玩家；若为假或醉毒请点跳过。",
                        validTargets = aliveTargets,
                        allowPass = true,
                        referenceSeat = gossipSeat ?: aliveTargets.first(),
                        alertBanner = gossipAlert,
                    )
                } else {
                    null
                }
                table = table.copy(
                    game = table.game.copy(
                        gossipStatementToday = null,
                        gossipSpeakerSeatToday = null,
                        nightCompletedKeys = table.game.nightCompletedKeys + "other_gossip",
                    ),
                )
                if (pickedKill != null && gossipSober) {
                    val deferSweetheart = table.game.humanStoryteller && storytellerAi != null
                    val out = table.game.resolveSingleNightKill(
                        pickedKill,
                        byDemon = false,
                        ignoreProtection = false,
                        random = random,
                        deferSweetheartDrunk = deferSweetheart,
                    )
                    table = ensureHumanSweetheartDrunk(table.copy(game = out.game))
                    nightDeaths += out.diedSeats
                    if (ravenkeeperTrigger == null) ravenkeeperTrigger = out.ravenkeeperTriggerSeat
                }
                syncNightState()
                onTranscript(table)
            }

            // 月之子（若白天死于处决/技能尚未指定，或已指定待今晚善良落死）
            if (!table.game.isFinished && "other_moonchild" !in table.game.nightCompletedKeys) {
                table = handleMoonchildDeathPickIfPending(table)
                if (!table.game.isFinished && table.game.moonchildTargetSeat != null) {
                    val deferSweetheart = table.game.humanStoryteller && storytellerAi != null
                    val out = table.game.resolveMoonchildNightKill(random, deferSweetheartDrunk = deferSweetheart)
                    table = ensureHumanSweetheartDrunk(table.copy(game = out.game))
                    nightDeaths += out.diedSeats
                    if (ravenkeeperTrigger == null) ravenkeeperTrigger = out.ravenkeeperTriggerSeat
                }
                table = table.copy(game = table.game.copy(nightCompletedKeys = table.game.nightCompletedKeys + "other_moonchild"))
                syncNightState()
                onTranscript(table)
            }
            syncNightState(6)
            onTranscript(table)
        }

        // 6. 夜间死亡遗讯触发：守鸦人 / 贤者 / 月之子 / 呆瓜
        if (!table.game.isFinished && table.game.nightProgressStep < 7) {
            if (ravenkeeperTrigger != null) {
                val rkSeat = ravenkeeperTrigger!!
                val rkPlayer = table.game.player(rkSeat)
                val inspectTargets = table.game.players.filter { it.seat != rkSeat }.map { it.seat }
                val rkChoice = askSeatTarget(table, rkSeat, inspectTargets, false, "你在夜间倒下！发动【守鸦人】遗讯选择一名玩家查看其真实角色。") {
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
                ravenkeeperTrigger = null
                table = table.copy(game = table.game.appendStoryHint(rkSeat, info))
                    .appendSecret(rkSeat, info, rkChoice.reasoning, rkChoice.usage)
                syncNightState()
                onTranscript(table)
            }

            if (!table.game.isFinished && sageTrigger != null) {
                val sSeat = sageTrigger!!
                val sPlayer = table.game.player(sSeat)
                val suggestedSage = table.game.computeNightInfo(sSeat, random = random)
                val info = resolveStorytellerDelivery(
                    table = table,
                    target = sPlayer,
                    roleTitle = roleTitleForStoryteller(sPlayer),
                    teamLabel = roleTeamForStoryteller(sPlayer),
                    abilitySummary = roleAbilityForStoryteller(sPlayer),
                    contextSummary = "贤者被恶魔在夜间击杀，给出两名含凶手恶魔的候选人",
                    suggestedInfo = suggestedSage,
                )
                sageTrigger = null
                table = table.copy(game = table.game.appendStoryHint(sSeat, info)).appendSecret(sSeat, info)
                syncNightState()
                onTranscript(table)
            }

            if (!table.game.isFinished) {
                val deadKlutz = table.game.players.firstOrNull { !it.alive && it.effectiveRole == ClocktowerRole.KLUTZ && !it.abilityUsed }
                if (deadKlutz != null) {
                    val aliveTargets = table.game.alivePlayers.map { it.seat }
                    if (aliveTargets.isNotEmpty()) {
                        val chosen = askSeatTarget(table, deadKlutz.seat, aliveTargets, false, "你已死亡！作为【呆瓜】，请选择一名存活玩家：若他是邪恶阵营，善良方立刻落败！") {
                            ClocktowerHumanRequest.NightTarget(deadKlutz.seat, day, ClocktowerPhase.OTHER_NIGHT, ClocktowerRole.KLUTZ, "呆瓜：选择一名存活玩家", aliveTargets)
                        }
                        val picked = chosen.value ?: aliveTargets.random(random)
                        val pickedPlayer = table.game.findPlayer(picked)
                        var g = table.game.copy(players = table.game.players.map { if (it.seat == deadKlutz.seat) it.copy(abilityUsed = true) else it })
                        if (g.isSoberAndHealthy(deadKlutz.seat) && pickedPlayer?.isEvil == true) {
                            g = g.copy(
                                phase = ClocktowerPhase.FINISHED,
                                winner = ClocktowerWinner.EVIL,
                                winReason = "已死亡的【呆瓜】${deadKlutz.seat}号指定了邪恶玩家 ${picked}号，邪恶阵营立即获胜！",
                            )
                        }
                        table = table.copy(game = g).appendStoryteller("${deadKlutz.seat}号「${deadKlutz.name}」触发【呆瓜】，公开选择了 $picked 号。")
                        onTranscript(table)
                    }
                }
            }
            syncNightState(7)
            onTranscript(table)
        }

        if (table.game.isFinished) {
            table = table.appendStoryteller(table.game.winReason ?: table.game.winner!!.label)
            onTranscript(table)
            onUpdate(table)
            return table
        }

        // 7. 其余每夜信息角色（独立角色并发唤醒，侍女/数学家紧随其后顺序结算）
        if (table.game.nightProgressStep < 8) {
            val otherNightRoles = listOf(
                ClocktowerRole.EMPATH,
                ClocktowerRole.FORTUNE_TELLER,
                ClocktowerRole.BUTLER,
                ClocktowerRole.UNDERTAKER,
                ClocktowerRole.DREAMER,
                ClocktowerRole.FLOWERGIRL,
                ClocktowerRole.TOWN_CRIER,
                ClocktowerRole.ORACLE,
                ClocktowerRole.SEAMSTRESS,
                ClocktowerRole.JUGGLER,
                ClocktowerRole.SPY,
                ClocktowerRole.CHAMBERMAID,
                ClocktowerRole.MATHEMATICIAN,
            ).filterNot { it == ClocktowerRole.JUGGLER && (day != 2 || table.game.jugglerCorrectCount == null) }
            table = runNightInfoAndChoiceStage(
                initial = table,
                day = day,
                phase = ClocktowerPhase.OTHER_NIGHT,
                roles = otherNightRoles,
                includeDeadRetained = true,
            )
        }

        val dawnGame = table.game.enterDawn(nightDeaths)
        table = table.copy(game = dawnGame).appendStoryteller(dawnGame.publicHistory.last())
        if (!dawnGame.isFinished) {
            table = handleMoonchildDeathPickIfPending(table)
        }
        if (dawnGame.isFinished && dawnGame.winReason != null) {
            table = table.appendStoryteller(dawnGame.winReason)
        }
        onTranscript(table)
        onUpdate(table)
        return table
    }

    private data class DemonNightOutcome(
        val table: ClocktowerTable,
        val diedSeats: List<Int>,
        val ravenkeeperTrigger: Int? = null,
        val sageTrigger: Int? = null,
    )

    private suspend fun runRealDemonNightAction(
        initial: ClocktowerTable,
        demon: ClocktowerPlayer,
        day: Int,
    ): DemonNightOutcome {
        var table = initial
        val role = demon.effectiveRole
        val targets = table.game.alivePlayers.map { it.seat }
        if (targets.isEmpty()) return DemonNightOutcome(table, emptyList())

        // 理发师死亡换角色（在恶魔行动前由恶魔选择两人互换）
        if (table.game.barberPending && table.game.players.size >= 2) {
            val allSeats = table.game.players.map { it.seat }
            val pair = askPairTarget(table, demon.seat, allSeats)
            table = table.copy(game = table.game.applyBarberSwap(pair.first, pair.second))
                .appendSecret(demon.seat, "【第 $day 夜·理发师】你交换了 ${pair.first}号与 ${pair.second}号的角色。", pair.reasoning, pair.usage)
            onTranscript(table)
        }

        val currentDemon = table.game.players.firstOrNull { it.seat == demon.seat && it.trulyAlive && it.isDemon }
            ?: return DemonNightOutcome(table, emptyList())

        if (role == ClocktowerRole.ZOMBUUL && !table.game.nobodyDiedToday) {
            return DemonNightOutcome(table, emptyList())
        }

        if (role == ClocktowerRole.PUKKA) {
            val others = targets.filter { it != currentDemon.seat }.ifEmpty { targets }
            val chosen = askSeatTarget(table, currentDemon.seat, others, false, "第 $day 夜【普卡】选择今晚要下毒的新目标（对方将在明晚死亡）。") {
                ClocktowerHumanRequest.NightTarget(currentDemon.seat, day, ClocktowerPhase.OTHER_NIGHT, ClocktowerRole.PUKKA, "普卡：选择今晚下毒目标", others)
            }
            val t = chosen.value ?: others.random(random)
            val nextGame = if (table.game.exorcistTargetSeat == currentDemon.seat || !table.game.isSoberAndHealthy(currentDemon.seat)) {
                table.game.markWokeTonight(currentDemon.seat)
            } else {
                table.game.markWokeTonight(currentDemon.seat).applyPoison(t, currentDemon.seat).copy(pukkaPoisonedSeat = t)
            }
            table = table.copy(game = nextGame).appendSecret(currentDemon.seat, "【第 $day 夜·普卡】你今晚向 $t 号下毒。", chosen.reasoning, chosen.usage)
            onTranscript(table)
            return DemonNightOutcome(table, emptyList())
        }

        if (role == ClocktowerRole.SHABBALOTH) {
            val pair = askPairTarget(table, currentDemon.seat, targets)
            val targetsList = listOf(pair.first, pair.second)
            val bounceOverrides = resolveMayorBounceOverrides(table, targetsList)
            val deferSweetheart = table.game.humanStoryteller && storytellerAi != null
            val outcome = table.game.markWokeTonight(currentDemon.seat)
                .resolveDemonNightKills(
                    targetsList,
                    random,
                    mayorBounceTargetOverride = bounceOverrides,
                    deferSweetheartDrunk = deferSweetheart,
                )
            var nextGame = outcome.game.copy(shabbalothLastKills = outcome.diedSeats)
            // 沙巴洛斯吐人：由说书人裁定是否将昨晚被杀的一名玩家吐出复活（无人说书人时保留 35% 概率）
            val regurgitateCandidates = table.game.shabbalothLastKills.filter {
                nextGame.findPlayer(it)?.alive == false
            }
            val regurgitate = if (regurgitateCandidates.isNotEmpty() && nextGame.isSoberAndHealthy(currentDemon.seat)) {
                if (table.game.humanStoryteller && storytellerAi != null) {
                    resolveStorytellerSeatPick(
                        table = table.copy(game = nextGame),
                        title = "【沙巴洛斯】第 $day 夜反刍裁定",
                        subtitle = "昨晚被沙巴洛斯杀死的玩家当前已死亡（${regurgitateCandidates.joinToString("、") { "${it}号" }}）。点选其中一人使其今晚吐出复活；点跳过则不复活。",
                        validTargets = regurgitateCandidates,
                        allowPass = true,
                        referenceSeat = currentDemon.seat,
                    )
                } else if (random.nextFloat() < 0.35f) {
                    regurgitateCandidates.first()
                } else null
            } else null
            if (regurgitate != null) {
                val regPlayer = nextGame.player(regurgitate)
                val regMsg = "昨晚已故的 ${regurgitate}号「${regPlayer.name}」竟被反刍复活，重返存活之列！"
                nextGame = nextGame.copy(
                    players = nextGame.players.map { if (it.seat == regurgitate) it.copy(alive = true) else it },
                    publicHistory = nextGame.publicHistory + regMsg,
                ).refreshPassiveAuras()
                table = table.appendStoryteller(regMsg)
            }
            table = table.copy(game = nextGame)
                .appendSecret(currentDemon.seat, "【第 $day 夜·沙巴洛斯】你今晚袭击了 ${pair.first} 号与 ${pair.second} 号。", pair.reasoning, pair.usage)
            table = ensureHumanSweetheartDrunk(table)
            onTranscript(table)
            return DemonNightOutcome(table, outcome.diedSeats, outcome.ravenkeeperTriggerSeat, outcome.sageTriggerSeat)
        }

        if (role == ClocktowerRole.PO) {
            if (table.game.poCharged) {
                val chosenTargets = if (targets.size >= 3) {
                    val p = askPairTarget(table, currentDemon.seat, targets)
                    val thirdPool = targets.filter { it != p.first && it != p.second }
                    val thirdPick = askSeatTarget(
                        table, currentDemon.seat, thirdPool, allowPass = false,
                        actionDesc = "第 $day 夜【珀·蓄力三连杀】已选 ${p.first}号与 ${p.second}号，请选择第 3 名击杀目标。",
                    ) {
                        ClocktowerHumanRequest.NightTarget(currentDemon.seat, day, ClocktowerPhase.OTHER_NIGHT, ClocktowerRole.PO, "珀：选择第 3 名击杀目标", thirdPool)
                    }
                    listOf(p.first, p.second, thirdPick.value ?: thirdPool.first())
                } else if (targets.size == 2) {
                    val p = askPairTarget(table, currentDemon.seat, targets)
                    listOf(p.first, p.second)
                } else targets
                val bounceOverrides = resolveMayorBounceOverrides(table, chosenTargets)
                val deferSweetheart = table.game.humanStoryteller && storytellerAi != null
                val outcome = table.game.markWokeTonight(currentDemon.seat)
                    .copy(poCharged = false)
                    .resolveDemonNightKills(
                        chosenTargets,
                        random,
                        mayorBounceTargetOverride = bounceOverrides,
                        deferSweetheartDrunk = deferSweetheart,
                    )
                table = table.copy(game = outcome.game)
                    .appendSecret(currentDemon.seat, "【第 $day 夜·珀（蓄力三连杀）】你今晚连杀 ${chosenTargets.joinToString("、")} 号！")
                table = ensureHumanSweetheartDrunk(table)
                onTranscript(table)
                return DemonNightOutcome(table, outcome.diedSeats, outcome.ravenkeeperTriggerSeat, outcome.sageTriggerSeat)
            } else {
                val chosen = askSeatTarget(table, currentDemon.seat, targets, true, "第 $day 夜【珀】选择今晚杀 1 名玩家，或填 null 放弃杀人进行蓄力（明晚可连杀 3 人）。") {
                    ClocktowerHumanRequest.NightTarget(currentDemon.seat, day, ClocktowerPhase.OTHER_NIGHT, ClocktowerRole.PO, "珀：选择击杀 1 人（跳过则蓄力）", targets)
                }
                val t = chosen.value
                if (t == null) {
                    table = table.copy(game = table.game.markWokeTonight(currentDemon.seat).copy(poCharged = true))
                        .appendSecret(currentDemon.seat, "【第 $day 夜·珀】你今晚选择了放弃击杀进行蓄力。", chosen.reasoning, chosen.usage)
                    onTranscript(table)
                    return DemonNightOutcome(table, emptyList())
                }
                val bounceOverrides = resolveMayorBounceOverrides(table, listOf(t))
                val deferSweetheart = table.game.humanStoryteller && storytellerAi != null
                val outcome = table.game.markWokeTonight(currentDemon.seat).resolveDemonNightKills(
                    listOf(t),
                    random,
                    mayorBounceTargetOverride = bounceOverrides,
                    deferSweetheartDrunk = deferSweetheart,
                )
                table = table.copy(game = outcome.game).appendSecret(currentDemon.seat, "【第 $day 夜·珀】你今晚袭击了 $t 号。", chosen.reasoning, chosen.usage)
                table = ensureHumanSweetheartDrunk(table)
                onTranscript(table)
                return DemonNightOutcome(table, outcome.diedSeats, outcome.ravenkeeperTriggerSeat, outcome.sageTriggerSeat)
            }
        }

        // 标准单杀恶魔：小恶魔 / 僵怖 / 方古 / 亡骨魔 / 诺-达鲺 / 涡流
        val allowSelf = role == ClocktowerRole.IMP
        val selectable = if (allowSelf) targets else targets.filter { it != currentDemon.seat }.ifEmpty { targets }
        val actionHint = if (allowSelf) {
            "第 $day 夜【小恶魔】选择今晚要杀害的玩家（若选择自己自杀，将传位给存活爪牙）。"
        } else {
            "第 $day 夜【${role.zhName}】选择今晚要杀害的玩家。"
        }
        val chosen = askSeatTarget(table, currentDemon.seat, selectable, false, actionHint) {
            ClocktowerHumanRequest.NightTarget(currentDemon.seat, day, ClocktowerPhase.OTHER_NIGHT, role, "${role.zhName}：选择今晚击杀目标", selectable)
        }
        val target = chosen.value ?: selectable.firstOrNull { it != currentDemon.seat } ?: selectable.first()
        val bounceOverrides = resolveMayorBounceOverrides(table, listOf(target))
        val deferSweetheart = table.game.humanStoryteller && storytellerAi != null
        val outcome = table.game.markWokeTonight(currentDemon.seat).resolveDemonNightKills(
            listOf(target),
            random,
            mayorBounceTargetOverride = bounceOverrides,
            deferSweetheartDrunk = deferSweetheart,
        )
        table = table.copy(game = outcome.game)
            .appendSecret(currentDemon.seat, "【第 $day 夜·${role.zhName}】你今晚选择了对 $target 号下手。", chosen.reasoning, chosen.usage)
        table = ensureHumanSweetheartDrunk(table)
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
        if (outcome.fangGuJumpSeat != null) {
            val newFg = table.game.player(outcome.fangGuJumpSeat)
            table = table.appendSecret(newFg.seat, "【紧急密信】你被【方古】选为宿主，你已成为新的邪恶【方古】！")
        }
        onTranscript(table)
        return DemonNightOutcome(table, outcome.diedSeats, outcome.ravenkeeperTriggerSeat, outcome.sageTriggerSeat)
    }

    private suspend fun runNightUtilityActor(
        initial: ClocktowerTable,
        actor: ClocktowerPlayer,
        isFirstNight: Boolean,
    ): ClocktowerTable {
        var table = initial
        val day = table.game.day
        val seat = actor.seat
        val others = table.game.alivePlayers.filter { it.seat != seat }.map { it.seat }
        val scriptPool = ClocktowerSetupRules.rolesFor(table.game.script)

        when (actor.apparentRole) {
            ClocktowerRole.POISONER -> {
                if (others.isEmpty()) return table
                val chosen = askSeatTarget(table, seat, others, false, "第 $day 夜【投毒者】选择今晚下毒目标。") {
                    ClocktowerHumanRequest.NightTarget(seat, day, table.game.phase, ClocktowerRole.POISONER, "投毒者：选择今晚下毒目标", others)
                }
                val t = chosen.value ?: others.random(random)
                table = table.copy(game = table.game.markWokeTonight(seat).applyPoison(t, seat))
                    .appendSecret(seat, "【第 $day 夜·投毒者】你向 $t 号下毒。", chosen.reasoning, chosen.usage)
            }

            ClocktowerRole.MONK -> {
                if (others.isEmpty() || isFirstNight) return table
                val chosen = askSeatTarget(table, seat, others, false, "第 $day 夜【僧侣】选择今晚保护的目标（不能选自己）。") {
                    ClocktowerHumanRequest.NightTarget(seat, day, ClocktowerPhase.OTHER_NIGHT, ClocktowerRole.MONK, "僧侣：选择今晚保护目标", others)
                }
                val t = chosen.value ?: others.random(random)
                table = table.copy(game = table.game.markWokeTonight(seat).applyMonkProtect(seat, t))
                    .appendSecret(seat, "【第 $day 夜·僧侣】你今晚守护了 $t 号。", chosen.reasoning, chosen.usage)
            }

            ClocktowerRole.SAILOR -> {
                if (others.isEmpty()) return table
                val chosen = askSeatTarget(table, seat, others, false, "第 $day 夜【水手】选择一名存活玩家同饮，你与他之中一人将醉酒至明晚。") {
                    ClocktowerHumanRequest.NightTarget(seat, day, table.game.phase, ClocktowerRole.SAILOR, "水手：选择今夜同饮目标", others)
                }
                val t = chosen.value ?: others.random(random)
                val willGoonBlock = table.game.findPlayer(t)?.let {
                    it.alive && it.effectiveRole == ClocktowerRole.GOON && table.game.isSoberAndHealthy(it.seat)
                } == true
                val explicitDrunk = if (table.game.humanStoryteller && storytellerAi != null && table.game.isSoberAndHealthy(seat) && !willGoonBlock) {
                    val targetRoleName = table.game.findPlayer(t)?.effectiveRole?.zhName ?: "未知"
                    resolveStorytellerSeatPick(
                        table = table,
                        title = "【水手】第 $day 夜醉酒裁定",
                        subtitle = "水手 $seat 号（水手）与 $t 号（$targetRoleName）共饮，请选择今晚由谁陷入醉酒至明天黄昏。",
                        validTargets = listOf(seat, t).distinct(),
                        allowPass = false,
                        referenceSeat = seat,
                    )
                } else null
                val (g, _) = table.game.markWokeTonight(seat).applySailorDrink(seat, t, random, explicitDrunkSeat = explicitDrunk)
                table = table.copy(game = g).appendSecret(seat, "【第 $day 夜·水手】你邀请 $t 号共饮。", chosen.reasoning, chosen.usage)
            }

            ClocktowerRole.INNKEEPER -> {
                if (others.size < 2 || isFirstNight) return table
                val valid = table.game.alivePlayers.map { it.seat }
                val pair = askPairTarget(table, seat, valid)
                val pairCands = listOf(pair.first, pair.second).distinct()
                val willGoonBlock = pairCands.any { target ->
                    table.game.findPlayer(target)?.let {
                        it.alive && it.effectiveRole == ClocktowerRole.GOON && table.game.isSoberAndHealthy(it.seat)
                    } == true
                }
                val explicitDrunk = if (table.game.humanStoryteller && storytellerAi != null && table.game.isSoberAndHealthy(seat) && !willGoonBlock && pairCands.isNotEmpty()) {
                    val pairRolesDesc = pairCands.joinToString(" 与 ") { cSeat ->
                        val rName = table.game.findPlayer(cSeat)?.effectiveRole?.zhName ?: "未知"
                        "${cSeat}号($rName)"
                    }
                    resolveStorytellerSeatPick(
                        table = table,
                        title = "【旅店老板】第 $day 夜醉酒裁定",
                        subtitle = "旅店老板今晚保护了 $pairRolesDesc，请选择今晚由哪一人陷入醉酒至明天黄昏。",
                        validTargets = pairCands,
                        allowPass = false,
                        referenceSeat = seat,
                    )
                } else null
                val g = table.game.markWokeTonight(seat).applyInnkeeper(seat, pair.first, pair.second, random, explicitDrunkSeat = explicitDrunk)
                table = table.copy(game = g)
                    .appendSecret(seat, "【第 $day 夜·旅店老板】你今晚接待了 ${pair.first} 号与 ${pair.second} 号。", pair.reasoning, pair.usage)
            }

            ClocktowerRole.DEVILS_ADVOCATE -> {
                val valid = table.game.alivePlayers.filter { it.seat != table.game.devilAdvocateLastTarget }.map { it.seat }
                if (valid.isEmpty()) return table
                val chosen = askSeatTarget(table, seat, valid, false, "第 $day 夜【魔鬼代言人】选择一名存活玩家（不能与昨晚相同），若明天他被处决不会死亡。") {
                    ClocktowerHumanRequest.NightTarget(seat, day, table.game.phase, ClocktowerRole.DEVILS_ADVOCATE, "魔鬼代言人：选择明日免死保护目标", valid)
                }
                val t = chosen.value ?: valid.random(random)
                table = table.copy(game = table.game.markWokeTonight(seat).applyDevilsAdvocate(seat, t))
                    .appendSecret(seat, "【第 $day 夜·魔鬼代言人】你为 $t 号辩护。", chosen.reasoning, chosen.usage)
            }

            ClocktowerRole.COURTIER -> {
                if (actor.abilityUsed) return table
                val roleNames = scriptPool.map { it.zhName }
                val res = askRoleChoice(
                    table = table,
                    seat = seat,
                    roleNames = roleNames,
                    allowPass = true,
                    actionDesc = "第 $day 夜【侍臣】（每局限一次，可填 null 跳过）指定剧本内的一个角色名，使拥有该角色的玩家连续三天三夜醉酒。",
                )
                val roleName = res.value.role?.trim().orEmpty()
                if (roleName.isEmpty()) return table
                val targetRole = scriptPool.firstOrNull { it.zhName == roleName } ?: return table
                table = table.copy(game = table.game.markWokeTonight(seat).applyCourtierDrunk(seat, targetRole))
                    .appendSecret(seat, "【第 $day 夜·侍臣】你指定并使场上【${targetRole.zhName}】连续三天醉酒。", res.reasoning, res.usage)
            }

            ClocktowerRole.GAMBLER -> {
                if (others.isEmpty() || isFirstNight) return table
                val goodAndEvilRoles = scriptPool.map { it.zhName }
                val res = askTargetAndRole(table, seat, others, goodAndEvilRoles, allowPass = false, "第 $day 夜【赌徒】选择一名其他玩家并猜测他的角色；猜错则你今晚死亡！")
                val t = res.value.target ?: others.random(random)
                val guessed = scriptPool.firstOrNull { it.zhName == res.value.role }
                val targetPlayer = table.game.findPlayer(t)
                var g = table.game.markWokeTonight(seat)
                val right = guessed != null && targetPlayer != null && targetPlayer.effectiveRole == guessed
                if (g.isSoberAndHealthy(seat) && !right) {
                    val deferSweetheart = table.game.humanStoryteller && storytellerAi != null
                    g = g.resolveSingleNightKill(
                        seat,
                        byDemon = false,
                        ignoreProtection = false,
                        random = random,
                        deferSweetheartDrunk = deferSweetheart,
                    ).game
                }
                table = ensureHumanSweetheartDrunk(
                    table.copy(game = g).appendSecret(seat, "【第 $day 夜·赌徒】你赌 $t 号是【${guessed?.zhName ?: "未知"}】。", res.reasoning, res.usage),
                )
            }

            ClocktowerRole.SNAKE_CHARMER -> {
                if (others.isEmpty()) return table
                val chosen = askSeatTarget(table, seat, others, false, "第 $day 夜【舞蛇人】选择一名存活玩家查验；若他是恶魔，你们立刻互换角色与阵营！") {
                    ClocktowerHumanRequest.NightTarget(seat, day, table.game.phase, ClocktowerRole.SNAKE_CHARMER, "舞蛇人：选择要查验的目标", others)
                }
                val t = chosen.value ?: others.random(random)
                val (g, swapped) = table.game.markWokeTonight(seat).applySnakeCharmer(seat, t)
                table = table.copy(game = g)
                if (swapped) {
                    val newDemon = g.player(seat)
                    table = table.appendSecret(seat, "【紧急变身】你命中了恶魔！现在你已是邪恶阵营【${newDemon.effectiveRole.zhName}】！")
                        .appendSecret(t, "【紧急变身】舞蛇人偷走了你的恶魔位置！你现已变为善良【舞蛇人】且当夜中毒。")
                } else {
                    table = table.appendSecret(seat, "【第 $day 夜·舞蛇人】你选择了 $t 号，无事发生。", chosen.reasoning, chosen.usage)
                }
            }

            ClocktowerRole.PHILOSOPHER -> {
                if (actor.abilityUsed) return table
                val goodRoles = scriptPool.filter { !it.team.isEvil && it != ClocktowerRole.PHILOSOPHER && it != ClocktowerRole.DRUNK }
                if (goodRoles.isEmpty()) return table
                val res = askRoleChoice(
                    table = table,
                    seat = seat,
                    roleNames = goodRoles.map { it.zhName },
                    allowPass = true,
                    actionDesc = "第 $day 夜【哲学家】（每局限一次，可填 null 跳过）声明剧本内的一个善良角色以获得其能力；若该角色本就在场，则本主醉酒。",
                )
                val chosenName = res.value.role?.trim().orEmpty()
                if (chosenName.isEmpty()) return table
                val chosenRole = goodRoles.firstOrNull { it.zhName == chosenName } ?: return table
                val g = table.game.markWokeTonight(seat).applyPhilosopher(seat, chosenRole)
                table = table.copy(game = g)
                    .appendSecret(seat, "【第 $day 夜·哲学家】你声明并获得了【${chosenRole.zhName}】的能力。", res.reasoning, res.usage)
                val startKnowingRoles = setOf(
                    ClocktowerRole.WASHERWOMAN,
                    ClocktowerRole.LIBRARIAN,
                    ClocktowerRole.INVESTIGATOR,
                    ClocktowerRole.CHEF,
                    ClocktowerRole.GRANDMOTHER,
                    ClocktowerRole.CLOCKMAKER,
                )
                if (!isFirstNight && chosenRole in startKnowingRoles) {
                    if (chosenRole == ClocktowerRole.GRANDMOTHER && table.game.grandmotherChildSeat == null) {
                        table = resolveGrandmotherChildIfNeeded(table, seat)
                    }
                    table = applyNightRoleOutcome(
                        table,
                        prepareNightRoleOutcome(table, table.game.player(seat), chosenRole),
                    )
                }
            }

            ClocktowerRole.WITCH -> {
                if (others.isEmpty() || table.game.aliveCount <= 3) return table
                val chosen = askSeatTarget(table, seat, others, false, "第 $day 夜【女巫】选择一名玩家诅咒；若他明天主动发起提名将当场死亡。") {
                    ClocktowerHumanRequest.NightTarget(seat, day, table.game.phase, ClocktowerRole.WITCH, "女巫：选择今日诅咒目标", others)
                }
                val t = chosen.value ?: others.random(random)
                table = table.copy(game = table.game.markWokeTonight(seat).applyWitchCurse(seat, t))
                    .appendSecret(seat, "【第 $day 夜·女巫】你今晚诅咒了 $t 号。", chosen.reasoning, chosen.usage)
            }

            ClocktowerRole.CERENOVUS -> {
                if (others.isEmpty()) return table
                val goodRoles = scriptPool.filter { !it.team.isEvil }.map { it.zhName }
                val res = askTargetAndRole(table, seat, others, goodRoles, allowPass = true, "第 $day 夜【洗脑师】选择一名玩家与一个善良角色，次日他必须假装自己是该角色。")
                val t = res.value.target ?: return table
                val madRole = scriptPool.firstOrNull { it.zhName == res.value.role }
                    ?: scriptPool.first { !it.team.isEvil }
                val g = table.game.markWokeTonight(seat).applyCerenovus(seat, t, madRole)
                val hint = "【洗脑师疯狂提示】你今晚被洗脑师指定假扮【${madRole.zhName}】，明天请按【${madRole.zhName}】视角发言！"
                table = table.copy(game = g.appendStoryHint(t, hint))
                    .appendSecret(seat, "【第 $day 夜·洗脑师】你令 $t 号明天必须假扮【${madRole.zhName}】。", res.reasoning, res.usage)
                    .appendSecret(t, hint)
            }

            ClocktowerRole.PIT_HAG -> {
                if (others.isEmpty() || isFirstNight) return table
                val roleNames = scriptPool.map { it.zhName }
                val allSeats = table.game.alivePlayers.map { it.seat }
                val res = askTargetAndRole(table, seat, allSeats, roleNames, allowPass = true, "第 $day 夜【麻脸巫婆】可选一名玩家将其变成剧本内指定的新角色（包含恶魔；若新造恶魔由说书人裁定当晚生死；可跳过）。")
                val t = res.value.target ?: return table
                val newRole = scriptPool.firstOrNull { it.zhName == res.value.role } ?: return table
                val oldDemonSeats = table.game.players.filter { it.trulyAlive && it.isDemon && it.seat != t }.map { it.seat }
                val (changedGame, applied) = table.game.markWokeTonight(seat).applyPitHagChange(seat, t, newRole)
                table = table.copy(game = changedGame)
                if (applied) {
                    table = table.appendSecret(seat, "【第 $day 夜·麻脸巫婆】你将 $t 号变为了【${newRole.zhName}】。", res.reasoning, res.usage)
                        .appendSecret(t, "【角色变动通知】你今晚被【麻脸巫婆】变为了【${newRole.zhName}】！")
                    if (newRole.team == ClocktowerTeam.DEMON) {
                        val aliveCands = table.game.alivePlayers.map { it.seat }
                        val arbitratedKill = if (table.game.humanStoryteller && storytellerAi != null && aliveCands.isNotEmpty()) {
                            resolveStorytellerSeatPick(
                                table = table,
                                title = "【麻脸巫婆】新恶魔诞生裁定",
                                subtitle = "$t 号已变成新恶魔【${newRole.zhName}】。按规则今晚生死由说书人裁定：点击要处死的座位，或点跳过保持平安/原状。",
                                validTargets = aliveCands,
                                allowPass = true,
                                referenceSeat = t,
                            )
                        } else {
                            oldDemonSeats.firstOrNull()
                        }
                        if (arbitratedKill != null) {
                            val deferSweetheart = table.game.humanStoryteller && storytellerAi != null
                            val out = table.game.resolveSingleNightKill(
                                arbitratedKill,
                                byDemon = false,
                                ignoreProtection = true,
                                random = random,
                                deferSweetheartDrunk = deferSweetheart,
                            )
                            table = ensureHumanSweetheartDrunk(table.copy(game = out.game))
                        }
                    }
                }
            }

            else -> Unit
        }
        return table
    }

    private suspend fun askTargetAndRole(
        table: ClocktowerTable,
        seat: Int,
        targets: List<Int>,
        roleNames: List<String>,
        allowPass: Boolean,
        actionDesc: String,
    ): DecisionResult<ClocktowerTargetAndRoleChoice> {
        val player = table.game.player(seat)
        if (player.isHuman) {
            val single = askSeatTarget(table, seat, targets, allowPass, actionDesc) {
                ClocktowerHumanRequest.NightTarget(seat, table.game.day, table.game.phase, player.apparentRole, actionDesc, targets)
            }
            return DecisionResult(
                ClocktowerTargetAndRoleChoice(single.value, roleNames.firstOrNull().orEmpty(), single.reasoning),
                single.reasoning,
                single.usage,
            )
        }
        val agent = agents.getValue(seat)
        val systemPrompt = ClocktowerPrompt.buildSystemPrompt(table.game, seat, agent.personaPrompt, customPrompt)
        val conv = ClocktowerPrompt.buildConversation(table, seat, actionDesc)
        val fallbackTarget = if (allowPass) null else targets.firstOrNull()
        val res = askStructured(
            table = table,
            seat = seat,
            agent = agent,
            systemPrompt = systemPrompt,
            messages = conv,
            spec = ClocktowerDecisions.targetAndRoleSpec(targets, roleNames, actionDesc, allowPass),
            fallback = { ClocktowerTargetAndRoleChoice(fallbackTarget, roleNames.random(random)) },
            humanBuilder = {
                ClocktowerHumanRequest.NightTarget(seat, table.game.day, table.game.phase, player.apparentRole, actionDesc, targets)
            },
        )
        return DecisionResult(res.first, res.second, res.third)
    }

    private suspend fun askRoleChoice(
        table: ClocktowerTable,
        seat: Int,
        roleNames: List<String>,
        allowPass: Boolean,
        actionDesc: String,
    ): DecisionResult<com.feature.clocktower.decision.ClocktowerRoleChoice> {
        val player = table.game.player(seat)
        if (player.isHuman) {
            return DecisionResult(com.feature.clocktower.decision.ClocktowerRoleChoice(if (allowPass) null else roleNames.firstOrNull()))
        }
        val agent = agents.getValue(seat)
        val systemPrompt = ClocktowerPrompt.buildSystemPrompt(table.game, seat, agent.personaPrompt, customPrompt)
        val conv = ClocktowerPrompt.buildConversation(table, seat, actionDesc)
        val res = askStructured(
            table = table,
            seat = seat,
            agent = agent,
            systemPrompt = systemPrompt,
            messages = conv,
            spec = ClocktowerDecisions.roleChoiceSpec(roleNames, actionDesc, allowPass),
            fallback = { com.feature.clocktower.decision.ClocktowerRoleChoice(if (allowPass) null else roleNames.randomOrNull(random)) },
            humanBuilder = {
                ClocktowerHumanRequest.NightTarget(seat, table.game.day, table.game.phase, player.apparentRole, actionDesc, table.game.players.map { it.seat })
            },
        )
        return DecisionResult(res.first, res.second, res.third)
    }

    private suspend fun askJugglerGuesses(
        table: ClocktowerTable,
        seat: Int,
        candidates: List<Int>,
        roleNames: List<String>,
    ): DecisionResult<com.feature.clocktower.decision.ClocktowerJugglerGuessesChoice> {
        val player = table.game.player(seat)
        if (player.isHuman) {
            val single = askSeatTarget(table, seat, candidates, allowPass = true, actionDesc = "首个白天【杂耍艺人】若要公开猜测玩家身份，先选择一个座位（或跳过）。") {
                ClocktowerHumanRequest.NightTarget(seat, table.game.day, table.game.phase, ClocktowerRole.JUGGLER, "杂耍艺人：选择猜测对象（可跳过）", candidates)
            }
            val guesses = single.value?.let { t ->
                val guessed = roleNames.firstOrNull().orEmpty()
                listOf(ClocktowerTargetAndRoleChoice(t, guessed))
            }.orEmpty()
            return DecisionResult(com.feature.clocktower.decision.ClocktowerJugglerGuessesChoice(guesses), single.reasoning, single.usage)
        }
        val agent = agents.getValue(seat)
        val systemPrompt = ClocktowerPrompt.buildSystemPrompt(table.game, seat, agent.personaPrompt, customPrompt)
        val conv = ClocktowerPrompt.buildConversation(table, seat, "首个白天【杂耍艺人】最多公开猜测 5 位玩家的身份。")
        val res = askStructured(
            table = table,
            seat = seat,
            agent = agent,
            systemPrompt = systemPrompt,
            messages = conv,
            spec = ClocktowerDecisions.jugglerGuessesSpec(candidates, roleNames),
            fallback = { com.feature.clocktower.decision.ClocktowerJugglerGuessesChoice() },
            humanBuilder = {
                ClocktowerHumanRequest.NightTarget(seat, table.game.day, table.game.phase, ClocktowerRole.JUGGLER, "杂耍艺人：选择猜测对象", candidates)
            },
        )
        return DecisionResult(res.first, res.second, res.third)
    }

    private data class PreparedNightRoleOutcome(
        val seat: Int,
        val info: String? = null,
        val secretText: String? = null,
        val reasoning: String = "",
        val usage: TableTokenUsage = TableTokenUsage(),
        val markAbilityUsed: Boolean = false,
        val butlerMasterSeat: Int? = null,
    )

    /**
     * 执行首夜/他夜的信息与自主选择阶段：
     * - 相互独立的角色并发执行 AI 选择与信息计算，缩短多角色依次等待延迟；
     * - 依赖当夜其他玩家醒来/失常统计的侍女、数学家固定在并发波之后顺序结算。
     */
    private suspend fun runNightInfoAndChoiceStage(
        initial: ClocktowerTable,
        day: Int,
        phase: ClocktowerPhase,
        roles: List<ClocktowerRole>,
        includeDeadRetained: Boolean,
    ): ClocktowerTable {
        var table = initial
        val tasks = roles.flatMap { role ->
            val actors = table.game.players.filter { p ->
                val eligible = if (includeDeadRetained) (p.alive || p.vigormortisRetained) else p.alive
                eligible && p.apparentRole == role && (
                    !p.registeredWokeTonight || (
                        p.philosopherOriginalRole != null &&
                            table.transcript.none { m ->
                                m.day == day && m.phase == phase &&
                                    m.seat == p.seat && m.kind == ClocktowerMsgKind.NIGHT_SECRET &&
                                    !m.text.startsWith("【第 $day 夜·哲学家】") &&
                                    m.text.contains(role.zhName)
                            }
                        )
                    )
            }
            actors.map { actor -> actor to role }
        }
        if (tasks.isEmpty()) return table

        if (phase == ClocktowerPhase.FIRST_NIGHT && table.game.grandmotherChildSeat == null) {
            tasks.firstOrNull { (_, role) -> role == ClocktowerRole.GRANDMOTHER }?.let { (gmActor, _) ->
                table = resolveGrandmotherChildIfNeeded(table, gmActor.seat)
            }
        }

        val dependentRoles = setOf(ClocktowerRole.CHAMBERMAID, ClocktowerRole.MATHEMATICIAN)
        val parallelTasks = tasks.filter { (_, role) -> role !in dependentRoles }
        val postTasks = tasks.filter { (_, role) -> role in dependentRoles }
        val totalTasks = parallelTasks.size + postTasks.size

        if (parallelTasks.isNotEmpty()) {
            val tableMutex = Mutex()
            val storytellerMutex = Mutex()
            onProgress(
                ClocktowerProgress(
                    day = day,
                    phase = phase,
                    step = 0,
                    total = totalTasks,
                    seats = parallelTasks.map { it.first.seat },
                ),
            )
            windowedAsync(
                items = parallelTasks,
                window = 5,
                slowLane = parallelTasks.firstOrNull { it.first.isHuman },
                nudgeEpoch = pacing.nudgeEpoch.value,
                onTick = { done, _, pending ->
                    onProgress(
                        ClocktowerProgress(
                            day = day,
                            phase = phase,
                            step = done,
                            total = totalTasks,
                            seats = pending.map { it.first.seat },
                        ),
                    )
                },
            ) { (actor, role) ->
                val snapshot = tableMutex.withLock { table }
                val outcome = prepareNightRoleOutcome(snapshot, actor, role, storytellerMutex)
                tableMutex.withLock {
                    table = applyNightRoleOutcome(table, outcome)
                    onTranscript(table)
                }
                actor.seat
            }
        }

        for ((offset, pair) in postTasks.withIndex()) {
            val (actor, role) = pair
            onProgress(
                ClocktowerProgress(
                    day = day,
                    phase = phase,
                    step = parallelTasks.size + offset + 1,
                    total = totalTasks,
                    seat = actor.seat,
                ),
            )
            val outcome = prepareNightRoleOutcome(table, actor, role)
            table = applyNightRoleOutcome(table, outcome)
            onTranscript(table)
        }
        return table
    }

    private suspend fun deliverNightInfoWithStorytellerLock(
        storytellerMutex: Mutex?,
        table: ClocktowerTable,
        actor: ClocktowerPlayer,
        contextSummary: String,
        suggestedInfo: String,
    ): String {
        val call: suspend () -> String = {
            resolveStorytellerDelivery(
                table = table,
                target = actor,
                roleTitle = roleTitleForStoryteller(actor),
                teamLabel = roleTeamForStoryteller(actor),
                abilitySummary = roleAbilityForStoryteller(actor),
                contextSummary = contextSummary,
                suggestedInfo = suggestedInfo,
            )
        }
        return if (storytellerMutex != null && table.game.humanStoryteller && storytellerAi != null) {
            storytellerMutex.withLock { call() }
        } else {
            call()
        }
    }

    private suspend fun prepareNightRoleOutcome(
        table: ClocktowerTable,
        actor: ClocktowerPlayer,
        role: ClocktowerRole,
        storytellerMutex: Mutex? = null,
    ): PreparedNightRoleOutcome {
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
                val suggested = table.game.computeNightInfo(seat, pair.first, pair.second, random = random)
                val info = deliverNightInfoWithStorytellerLock(
                    storytellerMutex = storytellerMutex,
                    table = table,
                    actor = actor,
                    contextSummary = "占卜师查验 ${pair.first}号（${pa?.effectiveRole?.zhName ?: "?"}）与 ${pair.second}号（${pb?.effectiveRole?.zhName ?: "?"}）$rhNote",
                    suggestedInfo = suggested,
                )
                PreparedNightRoleOutcome(seat, info = info, secretText = info, reasoning = pair.reasoning, usage = pair.usage)
            }

            ClocktowerRole.CHAMBERMAID -> {
                if (aliveOthers.size < 2) return PreparedNightRoleOutcome(seat)
                val pair = askPairTarget(table, seat, aliveOthers)
                val suggested = table.game.computeNightInfo(seat, pair.first, pair.second, random = random)
                val info = deliverNightInfoWithStorytellerLock(
                    storytellerMutex = storytellerMutex,
                    table = table,
                    actor = actor,
                    contextSummary = "侍女今晚探查 ${pair.first}号 与 ${pair.second}号 谁曾醒来",
                    suggestedInfo = suggested,
                )
                PreparedNightRoleOutcome(seat, info = info, secretText = info, reasoning = pair.reasoning, usage = pair.usage)
            }

            ClocktowerRole.DREAMER -> {
                if (others.isEmpty()) return PreparedNightRoleOutcome(seat)
                val chosen = askSeatTarget(table, seat, others, false, "第 $day 夜【筑梦师】选择一名其他玩家查看真假双身份。") {
                    ClocktowerHumanRequest.NightTarget(seat, day, table.game.phase, ClocktowerRole.DREAMER, "筑梦师：选择查验对象", others)
                }
                val t = chosen.value ?: others.random(random)
                val tp = table.game.findPlayer(t)
                val suggested = table.game.computeNightInfo(seat, targetA = t, random = random)
                val info = deliverNightInfoWithStorytellerLock(
                    storytellerMutex = storytellerMutex,
                    table = table,
                    actor = actor,
                    contextSummary = "筑梦师查验 ${t}号「${tp?.name ?: "${t}号"}」（真实角色：【${tp?.trueRole?.zhName ?: "?"}】）",
                    suggestedInfo = suggested,
                )
                PreparedNightRoleOutcome(seat, info = info, secretText = info, reasoning = chosen.reasoning, usage = chosen.usage)
            }

            ClocktowerRole.SEAMSTRESS -> {
                if (actor.abilityUsed || others.size < 2) return PreparedNightRoleOutcome(seat)
                val pair = askPairTarget(table, seat, others)
                val gUsed = table.game.copy(players = table.game.players.map { if (it.seat == seat) it.copy(abilityUsed = true) else it })
                val suggested = gUsed.computeNightInfo(seat, pair.first, pair.second, random = random)
                val info = deliverNightInfoWithStorytellerLock(
                    storytellerMutex = storytellerMutex,
                    table = table.copy(game = gUsed),
                    actor = actor,
                    contextSummary = "女裁缝查验 ${pair.first}号 与 ${pair.second}号 是否同阵营",
                    suggestedInfo = suggested,
                )
                PreparedNightRoleOutcome(
                    seat = seat,
                    info = info,
                    secretText = info,
                    reasoning = pair.reasoning,
                    usage = pair.usage,
                    markAbilityUsed = true,
                )
            }

            ClocktowerRole.BUTLER -> {
                if (aliveOthers.isEmpty()) return PreparedNightRoleOutcome(seat)
                val chosen = askSeatTarget(
                    table, seat, aliveOthers, false,
                    "第 $day 夜【管家】选择明天白天你的主人（只有在主人投赞成票时你才能投票）。",
                ) {
                    ClocktowerHumanRequest.NightTarget(seat, day, table.game.phase, ClocktowerRole.BUTLER, "管家：选择明日主人", aliveOthers)
                }
                val master = chosen.value ?: aliveOthers.random(random)
                PreparedNightRoleOutcome(
                    seat = seat,
                    secretText = "【第 $day 夜·管家】你选定 $master 号为明日主人。",
                    reasoning = chosen.reasoning,
                    usage = chosen.usage,
                    butlerMasterSeat = master,
                )
            }

            ClocktowerRole.UNDERTAKER -> {
                val exSeat = table.game.lastExecutedSeat ?: return PreparedNightRoleOutcome(seat)
                val exPlayer = table.game.findPlayer(exSeat)
                val actualExRole = exPlayer?.philosopherOriginalRole ?: exPlayer?.effectiveRole
                val suggested = table.game.computeNightInfo(seat, random = random)
                if (suggested.isBlank()) return PreparedNightRoleOutcome(seat)
                val info = deliverNightInfoWithStorytellerLock(
                    storytellerMutex = storytellerMutex,
                    table = table,
                    actor = actor,
                    contextSummary = "今日处决 ${exSeat}号「${exPlayer?.name ?: "${exSeat}号"}」（真实身份：【${actualExRole?.zhName ?: "未知"}】）",
                    suggestedInfo = suggested,
                )
                PreparedNightRoleOutcome(seat, info = info, secretText = info)
            }

            else -> {
                val suggested = table.game.computeNightInfo(seat, random = random)
                if (suggested.isBlank()) return PreparedNightRoleOutcome(seat)
                val info = deliverNightInfoWithStorytellerLock(
                    storytellerMutex = storytellerMutex,
                    table = table,
                    actor = actor,
                    contextSummary = buildInfoRoleContext(table.game, actor),
                    suggestedInfo = suggested,
                )
                PreparedNightRoleOutcome(seat, info = info, secretText = info)
            }
        }
    }

    private fun applyNightRoleOutcome(
        current: ClocktowerTable,
        outcome: PreparedNightRoleOutcome,
    ): ClocktowerTable {
        var game = current.game.markWokeTonight(outcome.seat)
        if (outcome.markAbilityUsed) {
            game = game.copy(
                players = game.players.map { if (it.seat == outcome.seat) it.copy(abilityUsed = true) else it },
            )
        }
        if (outcome.butlerMasterSeat != null) {
            game = game.applyButlerMaster(outcome.seat, outcome.butlerMasterSeat)
        }
        if (!outcome.info.isNullOrBlank()) {
            game = game.appendStoryHint(outcome.seat, outcome.info)
        }
        var next = current.copy(game = game)
        if (!outcome.secretText.isNullOrBlank()) {
            next = next.appendSecret(outcome.seat, outcome.secretText, outcome.reasoning, outcome.usage)
        }
        return next
    }

    private fun roleTitleForStoryteller(actor: ClocktowerPlayer): String = when (actor.trueRole) {
        ClocktowerRole.DRUNK -> "${actor.apparentRole.zhName}（实际：酒鬼）"
        ClocktowerRole.LUNATIC -> "${actor.apparentRole.zhName}（实际：疯子）"
        else -> actor.apparentRole.zhName
    }

    private fun roleTeamForStoryteller(actor: ClocktowerPlayer): String = when {
        actor.trueRole == ClocktowerRole.DRUNK -> "${actor.apparentRole.team.label}（伪装） / ${actor.trueRole.team.label}"
        actor.trueRole == ClocktowerRole.LUNATIC -> "${actor.apparentRole.team.label}（疯子伪装） / ${actor.trueRole.team.label}"
        else -> actor.apparentRole.team.label
    }

    private fun roleAbilityForStoryteller(actor: ClocktowerPlayer): String = when (actor.trueRole) {
        ClocktowerRole.DRUNK -> "${actor.apparentRole.abilitySummary}（酒鬼全程醉酒，你可给出虚假信息误导他）"
        ClocktowerRole.LUNATIC -> "${actor.apparentRole.abilitySummary}（疯子误以为自己是恶魔）"
        else -> actor.apparentRole.abilitySummary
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
            ClocktowerRole.GRANDMOTHER -> {
                val child = game.grandmotherChildSeat?.let { game.findPlayer(it) }
                child?.let { "指定孙子：${it.seat}号「${it.name}」(${it.trueRole.zhName})" } ?: "首夜得知孙子信息"
            }
            ClocktowerRole.CLOCKMAKER -> {
                val demons = game.players.filter { it.isDemon }.joinToString("、") { "${it.seat}号" }
                val minions = game.players.filter { it.effectiveRole.team == ClocktowerTeam.MINION }.joinToString("、") { "${it.seat}号" }
                "恶魔：$demons；爪牙：$minions"
            }
            ClocktowerRole.SAVANT ->
                "博学者白天获取两条一真一假的情报｜${describeGrimoireOverview(game)}"
            ClocktowerRole.SPY -> "夜间向间谍展示当前魔典状态，可直接发送或调整补充"
            else -> "说书人向 ${actor.seat}号「${actor.name}」发送信息"
        }

    private fun describeDrunkOrPoisonReasons(game: ClocktowerGame, player: ClocktowerPlayer): List<String> = buildList {
        if (player.trueRole == ClocktowerRole.DRUNK) {
            add("酒鬼永久醉酒")
        } else if (player.seat == game.sweetheartTriggeredSeat && player.drunk) {
            add("心上人永久醉酒")
        } else if (player.drunkTurnsRemaining > 0) {
            val fromMinstrel = game.players.any { it.effectiveRole == ClocktowerRole.MINSTREL } &&
                game.players.count { it.effectiveRole != ClocktowerRole.MINSTREL && it.drunkTurnsRemaining > 0 } >= 2
            add(if (fromMinstrel) "吟游诗人全场醉酒中(${player.drunkTurnsRemaining})" else "侍臣/持续醉酒(${player.drunkTurnsRemaining})")
        } else if (player.drunk) {
            add("水手/旅店老板/莽夫当夜醉酒")
        }
        if (player.poisoned) {
            when (player.seat) {
                game.pukkaPoisonedSeat -> add("普卡毒(明晚毒发)")
                game.poisonedSeat -> add("投毒者下毒")
                else -> add("能力中毒")
            }
        }
        if (player.poisonedUntilEnd) {
            val hasVigor = game.players.any { it.trulyAlive && it.effectiveRole == ClocktowerRole.VIGORMORTIS }
            val hasNoDashii = game.players.any { it.trulyAlive && it.effectiveRole == ClocktowerRole.NO_DASHII }
            val src = listOfNotNull(
                if (hasNoDashii) "诺-达鲺邻座" else null,
                if (hasVigor) "亡骨魔死爪邻座" else null,
            ).joinToString("/").ifBlank { "永久光环" }
            add("$src 中毒")
        }
    }

    private fun describeGlobalRuleAlerts(game: ClocktowerGame, target: ClocktowerPlayer? = null): List<String> = buildList {
        if (game.hasActiveVortox()) {
            if (target != null && target.effectiveRole.team == ClocktowerTeam.TOWNSFOLK) {
                add("🌀【涡流全局生效】场上【涡流】存活且清醒，所有镇民技能信息必须为假（请给虚假/误导情报）！")
            } else {
                add("🌀【涡流在场】场上【涡流】存活且清醒：所有镇民能力信息必为假，今日无处决直接判邪恶胜。")
            }
        }
        val minstrelDrunkCount = game.players.count { it.alive && it.drunkTurnsRemaining > 0 && it.effectiveRole != ClocktowerRole.MINSTREL }
        if (minstrelDrunkCount >= 2 && game.players.any { it.alive && it.effectiveRole == ClocktowerRole.MINSTREL }) {
            add("🍺【吟游诗人全场醉酒】昨日处决了爪牙，除吟游诗人外全场其余玩家当前醉酒中。")
        }
        if (game.hasLiveTwinStalemate()) {
            add("👥【镜像双子对峙】善良双子 ${game.goodTwinSeat}号 与邪恶双子 ${game.evilTwinSeat}号 均存活，恶魔死亡不会立即结束游戏。")
        }
        if (game.mastermindExtraDay) {
            add("⏳【主谋额外日】原恶魔已被处决，今天黄昏将直接按是否处决与被处决者阵营结算胜负。")
        }
        if (game.barberPending) {
            add("💈【理发师待换位】理发师已死，今晚恶魔可选择互换两名玩家角色。")
        }
        if (game.outsiderDiedToday && game.players.any { (it.alive || it.vigormortisRetained) && it.effectiveRole == ClocktowerRole.GODFATHER && game.isSoberAndHealthy(it.seat) }) {
            add("🎩【教父条件已满足】今日已有外来者死亡，今晚教父可额外杀人。")
        }
    }

    private fun describeGrimoireOverview(game: ClocktowerGame): String {
        val evilSeats = game.players.filter { it.isEvil }
        val aliveEvil = evilSeats.count { it.trulyAlive }
        val outsiders = game.players.filter { it.effectiveRole.team == ClocktowerTeam.OUTSIDER || it.trueRole == ClocktowerRole.DRUNK }
        val roster = game.players.sortedBy { it.seat }.joinToString("；") { p ->
            val tags = buildList {
                if (!p.alive) add(if (p.zombuulPseudoDead) "假死" else "死")
                if (p.isEvil) add("邪")
                val dp = describeDrunkOrPoisonReasons(game, p)
                if (dp.isNotEmpty()) add(dp.joinToString("/"))
                if (p.protectedTonight || p.protectedFromDemonTonight) add("护")
            }
            val tagStr = if (tags.isEmpty()) "" else "[${tags.joinToString(",")}]"
            val roleLabel = if (p.effectiveRole != p.apparentRole) {
                "${p.effectiveRole.zhName}(自认${p.apparentRole.zhName})"
            } else {
                p.effectiveRole.zhName
            }
            "${p.seat}号=${roleLabel}$tagStr"
        }
        val oNames = outsiders.joinToString("、") { "${it.seat}号(${it.trueRole.zhName})" }.ifBlank { "无" }
        return "全场实态(存活邪恶${aliveEvil}/${evilSeats.size}，外来者：$oNames)：$roster"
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
        val vortoxOnTownsfolk = table.game.hasActiveVortox() && target.effectiveRole.team == ClocktowerTeam.TOWNSFOLK
        val dpReasons = describeDrunkOrPoisonReasons(table.game, target)
        val hasPoison = target.poisoned || target.poisonedUntilEnd
        val hasDrunk = target.drunk || target.drunkTurnsRemaining > 0 || target.trueRole == ClocktowerRole.DRUNK
        val statusParts = buildList {
            add(if (target.alive) "存活" else "已死亡")
            when {
                hasPoison && hasDrunk -> add("已中毒且醉酒(${dpReasons.joinToString(" / ")}) · 技能失效")
                hasPoison -> add("已中毒(${dpReasons.joinToString(" / ")}) · 技能失效")
                hasDrunk -> add("醉酒中(${dpReasons.joinToString(" / ")}) · 技能失效")
                vortoxOnTownsfolk -> add("受【涡流】影响 · 镇民信息必为假")
                else -> add("清醒健康")
            }
            if (target.protectedTonight || target.protectedFromDemonTonight) add("受保护")
        }
        val globalAlerts = describeGlobalRuleAlerts(table.game, target)
        val alertLines = buildList {
            if (hasPoison || hasDrunk) {
                val head = if (hasPoison) "☠️【警告：目标当前中毒/醉毒】" else "🍺【警告：目标当前醉酒中】"
                add("$head 原因：${dpReasons.joinToString("、")}。能力已失效，可给出虚假或误导信息！")
            }
            addAll(globalAlerts)
        }
        val enrichedContext = buildString {
            append(contextSummary)
            if (globalAlerts.isNotEmpty() && !contextSummary.contains("涡流")) {
                append("\n全局规则提醒：${globalAlerts.joinToString("；")}")
            }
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
            isHealthyAndSober = table.game.isSoberAndHealthy(target.seat) && !vortoxOnTownsfolk,
            contextSummary = enrichedContext,
            suggestedInfo = suggestedInfo,
            alertBanner = alertLines.takeIf { it.isNotEmpty() }?.joinToString("\n"),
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

    private suspend fun resolveStorytellerSeatPick(
        table: ClocktowerTable,
        title: String,
        subtitle: String,
        validTargets: List<Int>,
        allowPass: Boolean = true,
        referenceSeat: Int = validTargets.firstOrNull() ?: 1,
        alertBanner: String? = null,
    ): Int? {
        val ai = storytellerAi ?: return null
        if (!table.game.humanStoryteller || validTargets.isEmpty()) return null
        val globalAlerts = describeGlobalRuleAlerts(table.game)
        val mergedAlert = listOfNotNull(
            alertBanner?.takeIf { it.isNotBlank() },
            globalAlerts.takeIf { it.isNotEmpty() }?.joinToString("\n"),
        ).joinToString("\n").ifBlank { null }
        val req = ClocktowerHumanRequest.StorytellerTargetPick(
            seat = referenceSeat,
            day = table.game.day,
            phase = table.game.phase,
            title = title,
            subtitle = subtitle,
            allowPass = allowPass,
            validTargets = validTargets,
            alertBanner = mergedAlert,
        )
        onProgress(
            ClocktowerProgress(
                day = table.game.day,
                phase = table.game.phase,
                step = 0,
                total = 0,
                seat = referenceSeat,
                note = title,
            ),
        )
        onHumanRequest(req)
        return try {
            val raw = ai.chat(
                messages = listOf(ChatMessage.user(subtitle)),
                model = "human",
                jsonMode = true,
            )
            val parsed = runCatching {
                ClocktowerDecisions.seatTargetSpec(validTargets, subtitle, allowPass).decodeOrThrow(raw)
            }.getOrNull()
            parsed?.target?.takeIf { it in validTargets }
        } finally {
            onHumanRequest(null)
        }
    }

    private suspend fun resolveGrandmotherChildIfNeeded(
        table: ClocktowerTable,
        grandmaSeat: Int,
    ): ClocktowerTable {
        if (table.game.grandmotherChildSeat != null) return table
        val candidates = table.game.players.filter { it.seat != grandmaSeat && !it.isEvil }.map { it.seat }
        if (candidates.isEmpty()) return table
        val child = if (table.game.humanStoryteller && storytellerAi != null) {
            resolveStorytellerSeatPick(
                table = table,
                title = "【祖母】孙子人选",
                subtitle = "请为 ${grandmaSeat} 号【祖母】指定一名善良玩家作为孙子（若恶魔击杀该玩家，祖母也会一同死亡）。",
                validTargets = candidates,
                allowPass = false,
                referenceSeat = grandmaSeat,
            ) ?: candidates.random(random)
        } else {
            candidates.random(random)
        }
        return table.copy(game = table.game.copy(grandmotherSeat = grandmaSeat, grandmotherChildSeat = child))
    }

    private suspend fun ensureHumanSweetheartDrunk(table: ClocktowerTable): ClocktowerTable {
        if (!(table.game.humanStoryteller && storytellerAi != null)) return table
        if (table.game.isFinished || table.game.sweetheartTriggeredSeat != null) return table
        val deadSweetheart = table.game.players.firstOrNull {
            !it.alive && it.effectiveRole == ClocktowerRole.SWEETHEART
        } ?: return table
        val aliveTargets = table.game.alivePlayers.map { it.seat }
        if (aliveTargets.isEmpty()) return table
        val chosen = resolveStorytellerSeatPick(
            table = table,
            title = "【心上人】永久醉酒裁定",
            subtitle = "【心上人】${deadSweetheart.seat}号「${deadSweetheart.name}」已死亡，请选择一名存活玩家从此陷入永久醉酒。",
            validTargets = aliveTargets,
            allowPass = false,
            referenceSeat = deadSweetheart.seat,
        ) ?: aliveTargets.random(random)
        return table.copy(game = table.game.applySweetheartDrunk(chosen))
    }

    private suspend fun resolveMayorBounceOverrides(
        table: ClocktowerTable,
        targets: List<Int>,
    ): Map<Int, Int?> {
        if (!(table.game.humanStoryteller && storytellerAi != null)) return emptyMap()
        val result = mutableMapOf<Int, Int?>()
        for (seat in targets.distinct()) {
            val target = table.game.findPlayer(seat) ?: continue
            if (!target.trulyAlive || target.effectiveRole != ClocktowerRole.MAYOR) continue
            if (!table.game.isSoberAndHealthy(target.seat) || target.protectedTonight || target.protectedFromDemonTonight) continue
            val bounceCandidates = table.game.alivePlayers.filter { it.seat != target.seat && !it.isDemon }.map { it.seat }
            if (bounceCandidates.isEmpty()) continue
            val picked = resolveStorytellerSeatPick(
                table = table,
                title = "【市长】夜间遇袭转移裁定",
                subtitle = "恶魔今晚袭击了市长 ${target.seat}号「${target.name}」。点选另一名存活玩家代替市长承受死亡；点跳过则由市长本人承受。",
                validTargets = bounceCandidates,
                allowPass = true,
                referenceSeat = target.seat,
            )
            result[seat] = picked
        }
        return result
    }

    private suspend fun handleMoonchildDeathPickIfPending(initial: ClocktowerTable): ClocktowerTable {
        var table = initial
        val deadMoonchild = table.game.players.firstOrNull {
            !it.alive && it.effectiveRole == ClocktowerRole.MOONCHILD && !it.abilityUsed
        } ?: return table
        val aliveTargets = table.game.alivePlayers.map { it.seat }
        if (aliveTargets.isEmpty()) return table
        val chosen = askSeatTarget(
            table = table,
            seat = deadMoonchild.seat,
            targets = aliveTargets,
            allowPass = false,
            actionDesc = "你已死亡！作为【月之子】，请公开指定一名存活玩家；若他是善良阵营，当晚他也会死亡！",
        ) {
            ClocktowerHumanRequest.NightTarget(
                seat = deadMoonchild.seat,
                day = table.game.day,
                phase = table.game.phase,
                role = ClocktowerRole.MOONCHILD,
                title = "月之子：公开指定一名存活玩家",
                validTargets = aliveTargets,
            )
        }
        val picked = chosen.value ?: aliveTargets.random(random)
        val g = table.game.applyMoonchildPick(deadMoonchild.seat, picked)
        table = table.copy(game = g).appendStoryteller(g.publicHistory.last())
        onTranscript(table)
        return table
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
        val initCp = table.game.whisperCheckpoint
        val startRound = (initCp?.round ?: 1).coerceIn(1, maxRounds + 1)
        // 仅记录本天明确“婉拒”自己的对象避免反复骚扰；已经私聊过的对象不禁止再次邀约
        val declinedPartners = mutableMapOf<Int, MutableSet<Int>>().apply {
            initCp?.declinedByInitiator?.forEach { (k, v) -> put(k, v.toMutableSet()) }
        }
        val allPairsToday = table.game.whisperPairsToday.toMutableList()
        val allRoomsToday = table.game.whisperRoomsToday.toMutableList()
        val whisperCountToday = mutableMapOf<Int, Int>().apply {
            allRoomsToday.forEach { room ->
                room.forEach { member -> put(member, (get(member) ?: 0) + 1) }
            }
        }
        val tableMutex = Mutex()
        fun snapshotDeclined(): Map<Int, Set<Int>> =
            declinedPartners.mapValues { (_, v) -> v.toSet() }

        // 仅允许人类点击“回广场”主动中断；计时器只作为下一轮是否继续开的软上限，绝不半途掐断进行中的密室对话
        runPhaseInterruptible(deadlineMs = null) {
            for (round in startRound..maxRounds) {
                if (round > startRound && System.currentTimeMillis() >= deadlineMs) break
                val whisperSeats = table.game.players.map { it.seat }
                val humanSeats = table.game.players.filter { it.isHuman }.map { it.seat }.toSet()
                val humanSeat = humanSeats.firstOrNull()
                var roundCp = table.game.whisperCheckpoint?.takeIf { it.round == round }
                    ?: ClocktowerWhisperCheckpoint(round = round, declinedByInitiator = snapshotDeclined())

                val roundRooms: List<List<Int>>
                if (roundCp.activeRooms.isNotEmpty()) {
                    roundRooms = roundCp.activeRooms
                } else {
                    val roundLabel = if (whisperMaxRounds != null && maxRounds > 1) {
                        "第 $round/$maxRounds 轮私聊 · 选择对象"
                    } else {
                        "第 $round 轮自由私聊 · 选择对象"
                    }
                    onProgress(
                        ClocktowerProgress(
                            day = day,
                            phase = ClocktowerPhase.DAY_WHISPER,
                            step = roundCp.doneInviteSeats.size.coerceAtMost(whisperSeats.size),
                            total = whisperSeats.size,
                            seats = whisperSeats.filter { it !in roundCp.doneInviteSeats },
                            note = roundLabel,
                            deadlineMs = deadlineMs,
                        ),
                    )

                    val invites = windowedAsync(
                        items = whisperSeats,
                        window = 5,
                        slowLane = humanSeat,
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
                        val cachedTarget = tableMutex.withLock {
                            if (seat in roundCp.doneInviteSeats) true to roundCp.invitesBySeat[seat] else null
                        }
                        if (cachedTarget != null) {
                            seat to cachedTarget.second
                        } else {
                            val declined = declinedPartners[seat].orEmpty()
                            val candidates = whisperSeats.filter { it != seat && it !in declined }
                            val chosenTarget = if (candidates.isEmpty()) {
                                null
                            } else {
                                val chattedBefore = whisperCountToday[seat] ?: 0
                                val roundPrompt = if (round == 1) {
                                    "第 $day 天进入自由私聊阶段（限时不限次，可多轮串门）。你希望先和哪位玩家单独私聊？（可填 null 跳过）"
                                } else {
                                    "第 $day 天自由私聊时间尚未结束（第 $round 轮，你今天已进密室 $chattedBefore 次；不限次数，可约新对象也可再找刚才聊过的人跟进）。若还要私聊请选座位号，无更多话可填 null 回广场。"
                                }
                                askSeatTarget(
                                    table, seat, candidates, allowPass = true,
                                    actionDesc = roundPrompt,
                                    allowThinking = false,
                                ) {
                                    ClocktowerHumanRequest.WhisperPick(seat, day, ClocktowerPhase.DAY_WHISPER, candidates)
                                }.value
                            }
                            tableMutex.withLock {
                                roundCp = roundCp.copy(
                                    doneInviteSeats = roundCp.doneInviteSeats + seat,
                                    invitesBySeat = roundCp.invitesBySeat + (seat to chosenTarget),
                                )
                                table = table.copy(game = table.game.copy(whisperCheckpoint = roundCp))
                                onTranscript(table)
                            }
                            seat to chosenTarget
                        }
                    }

                    // 双向互选优先直接成对；单向邀请则由受邀方决定是否同意进入私聊密室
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
                            window = 5,
                            slowLane = unilateral.firstOrNull { it.target in humanSeats },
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
                            roundCp = roundCp.copy(declinedByInitiator = snapshotDeclined())
                            table = table.copy(game = table.game.copy(whisperCheckpoint = roundCp))
                                .appendStoryteller("第 $day 天私聊应邀：$declineSummary，未进入密室。")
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

                    val (expandedTable, expandedRooms) = expandWhisperRoomsToMaxThree(
                        initialTable = tableMutex.withLock { table },
                        day = day,
                        round = round,
                        deadlineMs = deadlineMs,
                        alive = whisperSeats,
                        humanSeats = humanSeats,
                        invites = invites,
                        roundPairs = roundPairs,
                        declinedPartners = declinedPartners,
                        tableMutex = tableMutex,
                    )
                    tableMutex.withLock { table = expandedTable }
                    roundRooms = expandedRooms

                    for (room in roundRooms) {
                        room.forEach { member ->
                            whisperCountToday[member] = (whisperCountToday[member] ?: 0) + 1
                        }
                        allRoomsToday += room
                        allPairsToday += (room[0] to room[1])
                    }

                    tableMutex.withLock {
                        roundCp = ClocktowerWhisperCheckpoint(
                            round = round,
                            declinedByInitiator = snapshotDeclined(),
                            activeRooms = roundRooms,
                        )
                        table = table.copy(
                            game = table.game.copy(
                                whisperPairsToday = allPairsToday.distinct(),
                                whisperRoomsToday = allRoomsToday.distinctBy { it.sorted() },
                                whisperCheckpoint = roundCp,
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
                }

                // 各私聊小窗并发交谈（受 tableMutex 串行落盘）；仅挂载未完成密室，避免恢复时已结束小窗闪现
                val unfinishedRooms = roundRooms.filter { room ->
                    val rKey = room.sorted().joinToString("-")
                    val totalSlots = WHISPER_ROOM_MAX_ROUNDS * room.size
                    (roundCp.roomTurnsDone[rKey] ?: 0) < totalSlots
                }
                val activeRooms = Collections.synchronizedSet(LinkedHashSet(unfinishedRooms))
                val doneRooms = AtomicInteger(roundRooms.size - unfinishedRooms.size)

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
                    items = unfinishedRooms,
                    window = 5,
                    slowLane = unfinishedRooms.firstOrNull { r -> r.any { it in humanSeats } },
                    nudgeEpoch = pacing.nudgeEpoch.value,
                ) { room ->
                    try {
                        val visibility = TableVisibility.Participants(room.toSet())
                        val roomTag = room.joinToString("↔") { "${it}号" }
                        val rKey = room.sorted().joinToString("-")
                        val totalSlots = WHISPER_ROOM_MAX_ROUNDS * room.size
                        var roomClosed = false
                        for (turnRound in 1..WHISPER_ROOM_MAX_ROUNDS) {
                            if (roomClosed) break
                            for (idx in room.indices) {
                                val slot = (turnRound - 1) * room.size + idx
                                val doneSlots = tableMutex.withLock { roundCp.roomTurnsDone[rKey] ?: 0 }
                                if (slot < doneSlots) {
                                    if (doneSlots >= totalSlots) roomClosed = true
                                    continue
                                }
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
                                val closing = isSecondRound && isWhisperEndSignal(reply.text)
                                if (closing) roomClosed = true
                                tableMutex.withLock {
                                    val nextDone = if (closing) totalSlots else slot + 1
                                    roundCp = roundCp.copy(
                                        roomTurnsDone = roundCp.roomTurnsDone + (rKey to nextDone),
                                    )
                                    val updated = if (closing) {
                                        table.copy(game = table.game.copy(whisperCheckpoint = roundCp))
                                    } else {
                                        table.copy(game = table.game.copy(whisperCheckpoint = roundCp)).append(
                                            ClocktowerMessage(
                                                day = day, phase = ClocktowerPhase.DAY_WHISPER, seat = speaker,
                                                kind = ClocktowerMsgKind.WHISPER, visibility = visibility,
                                                text = reply.text, reasoning = reply.reasoning, usage = reply.usage, createdAt = clock(),
                                            ),
                                        )
                                    }
                                    table = updated
                                    onTranscript(table)
                                }
                                if (closing) break
                            }
                        }
                    } finally {
                        synchronized(activeRooms) { activeRooms.remove(room) }
                        doneRooms.incrementAndGet()
                    }
                    emitWhisperProgress("第 $round 轮私聊进行中")
                    room
                }

                tableMutex.withLock {
                    table = table.copy(
                        game = table.game.copy(
                            whisperCheckpoint = ClocktowerWhisperCheckpoint(
                                round = round + 1,
                                declinedByInitiator = snapshotDeclined(),
                            ),
                        ),
                    )
                    onTranscript(table)
                }
            }
        }

        onHumanRequest(null)
        table = table.copy(
            game = table.game.copy(
                phase = ClocktowerPhase.DAY_PUBLIC,
                whisperPairsToday = allPairsToday.distinct(),
                whisperRoomsToday = allRoomsToday.distinctBy { it.sorted() },
                whisperCheckpoint = null,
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
            window = 5,
            slowLane = askTasks.firstOrNull { it.second in humanSeats },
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
                allowThinking = false,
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
            val confirmTasks = needConfirmRooms.flatMap { roomIdx ->
                val (a, b) = roundPairs[roomIdx]
                val pickA = picks[roomIdx to a]
                val pickB = picks[roomIdx to b]
                buildList {
                    if (pickA != null) add(PartnerConfirmTask(roomIdx, proposer = a, responder = b, candidate = pickA))
                    if (pickB != null) add(PartnerConfirmTask(roomIdx, proposer = b, responder = a, candidate = pickB))
                }
            }
            onProgress(
                ClocktowerProgress(
                    day = day,
                    phase = ClocktowerPhase.DAY_WHISPER,
                    step = 0,
                    total = confirmTasks.size,
                    seats = confirmTasks.map { it.responder },
                    note = "密室内确认第3人人选",
                    deadlineMs = deadlineMs,
                ),
            )
            // 双方各自提议不同第 3 人时并发向同伴确认，按房间顺序优先采用 pickA，否则采用 pickB
            val confirmReplies = windowedAsync(
                items = confirmTasks,
                window = 5,
                slowLane = confirmTasks.firstOrNull { it.responder in humanSeats },
                nudgeEpoch = pacing.nudgeEpoch.value,
                onTick = { done, total, pending ->
                    onProgress(
                        ClocktowerProgress(
                            day = day,
                            phase = ClocktowerPhase.DAY_WHISPER,
                            step = done,
                            total = total,
                            seats = pending.map { it.responder },
                            note = "密室内确认第3人人选",
                            deadlineMs = deadlineMs,
                        ),
                    )
                },
            ) { task ->
                val snapshot = tableMutex.withLock { table }
                val pName = snapshot.game.player(task.proposer).name
                val cName = snapshot.game.player(task.candidate).name
                val (agreed, _) = askWhisperAccept(
                    table = snapshot,
                    seat = task.responder,
                    inviterSeat = task.proposer,
                    inviterName = pName,
                    actionDesc = "你的密室同伴 ${task.proposer}号「${pName}」提议邀请 ${task.candidate}号「${cName}」加入组成 3 人私聊密室，是否同意？",
                    promptOverride = "你的密室同伴 ${task.proposer}号「${pName}」提议邀请 ${task.candidate}号「${cName}」加入当前 3 人密室，是否同意？（同意则邀请 ta 加入，拒绝则保持 2 人单聊）",
                    humanTitle = "同伴提议拉入第 3 人 · ${task.candidate}号 ${cName}",
                    humanBody = "${task.proposer}号 希望邀请 ${task.candidate}号 加入你们的密室组成 3 人小聚，是否同意？",
                    acceptLabel = "同意邀 ta 加入",
                    declineLabel = "保持 2 人单聊",
                )
                (task.roomIdx to task.proposer) to agreed
            }.toMap()
            for (roomIdx in needConfirmRooms) {
                val (a, b) = roundPairs[roomIdx]
                val pickA = picks[roomIdx to a]
                val pickB = picks[roomIdx to b]
                val agreedTarget = when {
                    pickA != null && confirmReplies[roomIdx to a] == true -> pickA
                    pickB != null && confirmReplies[roomIdx to b] == true -> pickB
                    else -> null
                }
                if (agreedTarget != null) confirmedByRoom[roomIdx] = agreedTarget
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
                window = 5,
                slowLane = needThirdAccept.firstOrNull { it.third in humanSeats },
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
        val spokenCounts = mutableMapOf<Int, Int>().apply {
            table.transcript
                .filter { it.day == day && it.phase == ClocktowerPhase.DAY_PUBLIC && it.kind == ClocktowerMsgKind.SPEECH && it.seat != null }
                .forEach { msg ->
                    val s = msg.seat!!
                    put(s, (get(s) ?: 0) + 1)
                }
        }
        val pendingMentions = ArrayDeque<Int>(table.game.publicPendingMentionsToday)
        var lastSpeaker: Int? = table.transcript
            .lastOrNull { it.day == day && it.phase == ClocktowerPhase.DAY_PUBLIC && it.kind == ClocktowerMsgKind.SPEECH }
            ?.seat
        var slayerShotTriggered = "slayer" in table.game.dayPublicCompletedActions

        suspend fun applyLiveSlayerShot(targetSeat: Int): Boolean {
            val slayer = table.game.alivePlayers.firstOrNull { it.apparentRole == ClocktowerRole.SLAYER && !it.slayerUsed }
                ?: return false
            val validTargets = table.game.alivePlayers.filter { it.seat != slayer.seat }.map { it.seat }
            if (targetSeat !in validTargets) return false
            val res = table.game.applySlayerShot(slayer.seat, targetSeat, random)
            table = table.copy(
                game = res.game.copy(
                    dayPublicCompletedActions = table.game.dayPublicCompletedActions + "slayer",
                ),
            ).appendStoryteller(res.game.publicHistory.last())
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
                    table = table.copy(
                        game = table.game.copy(publicPendingMentionsToday = pendingMentions.toList()),
                    ).append(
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
            while (!table.game.dayPublicDiscussionDone &&
                currentCoroutineContext().isActive &&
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
                    pendingMentions.removeAll { it == nextSeat }
                    spokenCounts[nextSeat] = (spokenCounts[nextSeat] ?: 0) + 1
                    lastSpeaker = nextSeat
                    val validSeats = table.game.players.map { it.seat }.toSet()
                    extractMentionedSeats(reply.text, validSeats, nextSeat).forEach { mentioned ->
                        pendingMentions.addLast(mentioned)
                    }
                    table = table.copy(
                        game = table.game.copy(publicPendingMentionsToday = pendingMentions.toList()),
                    ).append(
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
                                pendingMentions.removeAll { it == humanSeat }
                                spokenCounts[humanSeat] = (spokenCounts[humanSeat] ?: 0) + 1
                                lastSpeaker = humanSeat
                                extractMentionedSeats(act.text, aliveSet, humanSeat).forEach { mentioned ->
                                    pendingMentions.addLast(mentioned)
                                }
                                table = table.copy(
                                    game = table.game.copy(publicPendingMentionsToday = pendingMentions.toList()),
                                ).append(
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

            if (!table.game.dayPublicDiscussionDone && !table.game.isFinished) {
                table = table.copy(
                    game = table.game.copy(
                        dayPublicDiscussionDone = true,
                        publicPendingMentionsToday = emptyList(),
                    ),
                )
                onTranscript(table)
            }

            // 2. 剧本白天特殊行动（博学者每日情报 / 造谣者造谣 / 杂耍艺人首日猜身份 / 艺术家一次性提问 / 猎手开枪 / 说书人疯狂处决裁定）
            table.game.alivePlayers.firstOrNull { it.apparentRole == ClocktowerRole.SAVANT }?.let { savant ->
                val alreadySentToday = table.transcript.any {
                    it.day == day && it.phase == ClocktowerPhase.DAY_PUBLIC && it.seat == savant.seat && it.kind == ClocktowerMsgKind.NIGHT_SECRET
                }
                if (!alreadySentToday) {
                    val suggested = table.game.computeNightInfo(savant.seat, random = random)
                    if (suggested.isNotBlank()) {
                        val info = resolveStorytellerDelivery(
                            table, savant, roleTitleForStoryteller(savant), roleTeamForStoryteller(savant),
                            roleAbilityForStoryteller(savant), buildInfoRoleContext(table.game, savant), suggested,
                        )
                        table = table.copy(game = table.game.appendStoryHint(savant.seat, info))
                            .appendSecret(savant.seat, info)
                        onTranscript(table)
                    }
                }
            }
            if (!table.game.isFinished && table.game.gossipSpeakerSeatToday == null && "gossip" !in table.game.dayPublicCompletedActions) {
                table.game.alivePlayers.firstOrNull { it.apparentRole == ClocktowerRole.GOSSIP }?.let { gossip ->
                    val reply = askFreeText(
                        table, gossip.seat, isWhisper = false,
                        prompt = "白天【造谣者】若要在今天公开造谣一句陈述（如：某人是恶魔/某两位玩家同阵营等，所言属实则今晚有一名玩家死亡），请直接说出你的造谣一句话（15–45字）；不造谣请只回复「跳过」。",
                        humanRequest = ClocktowerHumanRequest.PublicSpeech(
                            seat = gossip.seat,
                            day = day,
                            phase = ClocktowerPhase.DAY_PUBLIC,
                            promptHint = "造谣者：发表今天的一句造谣陈述（或填 跳过）",
                        ),
                    )
                    val stmt = reply.text.trim()
                    val nextActions = table.game.dayPublicCompletedActions + "gossip"
                    table = if (stmt.isNotBlank() && stmt != "跳过" && !stmt.startsWith("我先过") && !stmt.startsWith("我这轮先听")) {
                        table.copy(
                            game = table.game.copy(
                                gossipStatementToday = stmt,
                                gossipSpeakerSeatToday = gossip.seat,
                                dayPublicCompletedActions = nextActions,
                            ),
                        ).appendStoryteller("${gossip.seat}号发动【造谣者】公开造谣：「$stmt」")
                    } else {
                        table.copy(game = table.game.copy(dayPublicCompletedActions = nextActions))
                    }
                    onTranscript(table)
                }
            }
            if (day == 1 && !table.game.isFinished && "juggler" !in table.game.dayPublicCompletedActions) {
                table.game.alivePlayers.firstOrNull { it.apparentRole == ClocktowerRole.JUGGLER && !it.abilityUsed }?.let { juggler ->
                    val candidates = table.game.players.map { it.seat }
                    val scriptRoles = ClocktowerSetupRules.rolesFor(table.game.script)
                    val roleNames = scriptRoles.map { it.zhName }
                    val guessRes = askJugglerGuesses(table, juggler.seat, candidates, roleNames)
                    val validGuesses = guessRes.value.guesses.take(5).mapNotNull { gItem ->
                        val tSeat = gItem.target ?: return@mapNotNull null
                        val r = scriptRoles.firstOrNull { it.zhName == gItem.role } ?: return@mapNotNull null
                        tSeat to r
                    }
                    val nextActions = table.game.dayPublicCompletedActions + "juggler"
                    table = if (validGuesses.isNotEmpty()) {
                        val hit = validGuesses.count { (tSeat, r) ->
                            table.game.findPlayer(tSeat)?.effectiveRole == r
                        }
                        val guessMap = validGuesses.toMap()
                        val summary = validGuesses.joinToString("、") { (tSeat, r) -> "${tSeat}号是【${r.zhName}】" }
                        table.copy(
                            game = table.game.copy(
                                players = table.game.players.map { if (it.seat == juggler.seat) it.copy(abilityUsed = true) else it },
                                jugglerGuesses = guessMap,
                                jugglerCorrectCount = hit,
                                dayPublicCompletedActions = nextActions,
                            ),
                        ).appendStoryteller("${juggler.seat}号发动【杂耍艺人】公开猜测：$summary。")
                    } else {
                        table.copy(game = table.game.copy(dayPublicCompletedActions = nextActions))
                    }
                    onTranscript(table)
                }
            }
            if (!table.game.isFinished && "artist" !in table.game.dayPublicCompletedActions) {
                table.game.alivePlayers.firstOrNull { it.apparentRole == ClocktowerRole.ARTIST && !it.abilityUsed }?.let { artist ->
                    val qReply = askFreeText(
                        table, artist.seat, isWhisper = false,
                        prompt = "白天【艺术家】（每局限一次）若你今天要私下向说书人提出一个能用「是」或「否」回答的是非问题，请直接写出问题（15–50字）；若暂不使用请只回复「跳过」。",
                        humanRequest = ClocktowerHumanRequest.PublicSpeech(
                            seat = artist.seat,
                            day = day,
                            phase = ClocktowerPhase.DAY_PUBLIC,
                            promptHint = "艺术家：输入私下向说书人提的是非问题（或填 跳过）",
                        ),
                    )
                    val question = qReply.text.trim()
                    val nextActions = table.game.dayPublicCompletedActions + "artist"
                    table = if (question.isNotBlank() && question != "跳过" && !question.startsWith("我先过") && !question.startsWith("我这轮先听")) {
                        val g = table.game.copy(
                            players = table.game.players.map { if (it.seat == artist.seat) it.copy(abilityUsed = true) else it },
                            dayPublicCompletedActions = nextActions,
                        )
                        val vortox = g.hasActiveVortox()
                        val sober = g.isSoberAndHealthy(artist.seat) && !vortox
                        val suggested = "【第 $day 天·艺术家问答】针对你的问题「$question」，说书人回答：是。"
                        val finalMsg = resolveStorytellerDelivery(
                            table = table.copy(game = g),
                            target = artist,
                            roleTitle = roleTitleForStoryteller(artist),
                            teamLabel = roleTeamForStoryteller(artist),
                            abilitySummary = roleAbilityForStoryteller(artist),
                            contextSummary = "艺术家私下提问：「$question」（艺术家当前${if (sober) "清醒健康，请如实答「是/否」" else "已醉毒或受涡流影响，可给出误导回答"}）\n${describeGrimoireOverview(g)}",
                            suggestedInfo = suggested,
                        )
                        table.copy(game = g.appendStoryHint(artist.seat, finalMsg))
                            .appendSecret(artist.seat, finalMsg, qReply.reasoning, qReply.usage)
                    } else {
                        table.copy(game = table.game.copy(dayPublicCompletedActions = nextActions))
                    }
                    onTranscript(table)
                }
            }

            // 猎手白天开枪时机：听完本轮广场公聊指控后，若为 AI 或无实时控制通道且仍存活未使用技能，询问一次是否开枪
            val slayer = table.game.alivePlayers.firstOrNull { it.apparentRole == ClocktowerRole.SLAYER && !it.slayerUsed }
            if (!slayerShotTriggered && !table.game.isFinished && "slayer" !in table.game.dayPublicCompletedActions && slayer != null && (controls == null || !slayer.isHuman)) {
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
                } else {
                    table = table.copy(
                        game = table.game.copy(dayPublicCompletedActions = table.game.dayPublicCompletedActions + "slayer"),
                    )
                    onTranscript(table)
                }
            }

            // 疯狂裁定（畸形秀演员 / 洗脑师目标）：由人类说书人裁定今日公聊是否违背疯狂限制
            if (!table.game.isFinished && "madness" !in table.game.dayPublicCompletedActions && table.game.humanStoryteller && storytellerAi != null) {
                val mutantSeats = table.game.alivePlayers
                    .filter { it.effectiveRole == ClocktowerRole.MUTANT && table.game.isSoberAndHealthy(it.seat) }
                    .map { it.seat }
                val cereSeat = table.game.cerenovusTargetSeat
                    ?.takeIf { s -> table.game.findPlayer(s)?.alive == true }
                val madnessCandidates = (mutantSeats + listOfNotNull(cereSeat)).distinct()
                if (madnessCandidates.isNotEmpty()) {
                    val descLines = madnessCandidates.joinToString("\n") { mSeat ->
                        val mPlayer = table.game.findPlayer(mSeat)
                        val roleTag = mPlayer?.effectiveRole?.zhName ?: "未知"
                        val dp = mPlayer?.let { describeDrunkOrPoisonReasons(table.game, it) }.orEmpty()
                        val dpStr = if (dp.isEmpty()) "" else "【${dp.joinToString("/")}】"
                        val tag = if (mSeat == cereSeat && table.game.cerenovusMadRole != null) {
                            "真实身份：$roleTag$dpStr · 被【洗脑师】要求疯狂假扮【${table.game.cerenovusMadRole!!.zhName}】"
                        } else {
                            "【畸形秀演员】$dpStr（不能疯狂声称自己是外来者）"
                        }
                        val whisperSnap = table.transcript
                            .filter { it.day == day && it.phase == ClocktowerPhase.DAY_WHISPER && it.seat == mSeat && it.kind == ClocktowerMsgKind.WHISPER }
                            .joinToString(" / ") { it.text }
                        val speechSnap = table.transcript
                            .filter { it.day == day && it.phase == ClocktowerPhase.DAY_PUBLIC && it.seat == mSeat && it.kind == ClocktowerMsgKind.SPEECH }
                            .joinToString(" / ") { it.text }
                            .ifBlank { "今日公聊暂无发言" }
                        val whisperLine = if (whisperSnap.isNotBlank()) "；私聊：$whisperSnap" else ""
                        "- ${mSeat}号：$tag；公聊：$speechSnap$whisperLine"
                    }
                    val execTarget = resolveStorytellerSeatPick(
                        table = table,
                        title = "【疯狂规则】说书人处决裁定",
                        subtitle = "$descLines\n若认定某玩家违背疯狂限制，点击将其当场处决；未违背请点跳过。",
                        validTargets = madnessCandidates,
                        allowPass = true,
                        referenceSeat = madnessCandidates.first(),
                    )
                    val nextActions = table.game.dayPublicCompletedActions + "madness"
                    table = if (execTarget != null) {
                        val reasonTag = if (execTarget == cereSeat) "洗脑师" else "畸形秀演员"
                        val nextGame = table.game.applyStorytellerMadnessExecution(
                            execTarget,
                            reasonTag,
                            random,
                            deferSweetheartDrunk = true,
                        ).copy(dayPublicCompletedActions = nextActions)
                        ensureHumanSweetheartDrunk(
                            table.copy(game = nextGame).appendStoryteller(nextGame.publicHistory.last()),
                        ).let { t ->
                            if (nextGame.isFinished && nextGame.winReason != null) {
                                t.appendStoryteller(nextGame.winReason)
                            } else {
                                t
                            }
                        }
                    } else {
                        table.copy(game = table.game.copy(dayPublicCompletedActions = nextActions))
                    }
                    onTranscript(table)
                }
            }
        }

        onHumanRequest(null)
        if (table.game.isFinished || table.game.phase.isNight || table.game.day != day) {
            onUpdate(table)
            return table
        }
        awaitSpeechCatchUp(table)
        table = table.copy(
            game = table.game.copy(
                phase = ClocktowerPhase.DAY_NOMINATION,
                publicPendingMentionsToday = emptyList(),
                dayPublicDiscussionDone = false,
                dayPublicCompletedActions = emptySet(),
            ),
        )
        onUpdate(table)
        return table
    }

    private suspend fun runNominationAndVotePhase(
        initial: ClocktowerTable,
        onUpdate: suspend (ClocktowerTable) -> Unit,
    ): ClocktowerTable {
        var table = if (initial.game.phase == ClocktowerPhase.DAY_VOTE && initial.game.activeVote == null) {
            initial.copy(game = initial.game.copy(phase = ClocktowerPhase.DAY_NOMINATION))
        } else {
            initial
        }
        val day = table.game.day
        val totalAliveInitial = table.game.alivePlayers.size.coerceAtLeast(1)
        var voteRounds = table.game.nominations.count { it.day == day && !it.virginTriggered }
        val nomPhaseEpoch = controls?.advanceEpoch?.value
        var endedByControl = false

        suspend fun executeVoteFlow(
            nominator: Int,
            nominee: Int,
            resumed: ClocktowerActiveVoteCheckpoint?,
        ) {
            val reqVotes = table.game.requiredVotesToExecute
            var voteCp = resumed ?: ClocktowerActiveVoteCheckpoint(nominator = nominator, nominee = nominee)
            if (resumed == null) {
                table = table.copy(
                    game = table.game.copy(
                        phase = ClocktowerPhase.DAY_VOTE,
                        activeVote = voteCp,
                    ),
                ).append(
                    ClocktowerMessage(
                        day = day, phase = ClocktowerPhase.DAY_VOTE, seat = null,
                        kind = ClocktowerMsgKind.NOMINATION, visibility = TableVisibility.Public,
                        text = "$nominator 号提名了 $nominee 号上处决台（至少需要 $reqVotes 票才能暂列处决席）。",
                        createdAt = clock(),
                    ),
                )
                onTranscript(table)
            }

            if (!voteCp.prosecutionDone) {
                onProgress(
                    ClocktowerProgress(
                        day = day,
                        phase = ClocktowerPhase.DAY_VOTE,
                        step = 0,
                        total = totalAliveInitial,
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
                voteCp = voteCp.copy(prosecutionDone = true)
                table = table.copy(game = table.game.copy(activeVote = voteCp)).append(
                    ClocktowerMessage(
                        day = day, phase = ClocktowerPhase.DAY_VOTE, seat = nominator,
                        kind = ClocktowerMsgKind.SPEECH, visibility = TableVisibility.Public,
                        text = prosecution.text, reasoning = prosecution.reasoning, usage = prosecution.usage, createdAt = clock(),
                    ),
                )
                onTranscript(table)
            }

            if (nominee != nominator && !voteCp.defenseDone) {
                onProgress(
                    ClocktowerProgress(
                        day = day,
                        phase = ClocktowerPhase.DAY_VOTE,
                        step = 0,
                        total = totalAliveInitial,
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
                voteCp = voteCp.copy(defenseDone = true)
                table = table.copy(game = table.game.copy(activeVote = voteCp)).append(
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
            val (wave1All, wave2All) = partitionVoteWaves(eligibleVoters, preVoteTable.game)
            val votesBySeat = voteCp.votesBySeat.toMutableMap()
            val yesVotersByArrival = voteCp.yesVotersOrder.toMutableList()
            val voteMutex = Mutex()
            var completedVotes = votesBySeat.size
            val wave1 = wave1All.filter { it !in votesBySeat }
            val wave2 = wave2All.filter { it !in votesBySeat }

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
                    voteCp = voteCp.copy(
                        votesBySeat = votesBySeat.toMap(),
                        yesVotersOrder = yesVotersByArrival.toList(),
                    )
                    table = table.copy(game = table.game.copy(activeVote = voteCp)).append(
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
                    window = 6,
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

            emitVoteProgress(pendingSeats = wave1 + wave2)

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
                    .copy(phase = ClocktowerPhase.DAY_NOMINATION, activeVote = null),
            ).let { it.appendStoryteller(it.game.publicHistory.last()) }
            onTranscript(table)
            voteRounds++
            if (table.game.isExecutionOutcomeLocked()) {
                val lockSeat = table.game.onTheBlockSeat!!
                val lockVotes = table.game.onTheBlockVotes
                val maxVotes = table.game.maxPossibleVoteCount
                table = table.appendStoryteller(
                    "待处决席已锁定：${lockSeat}号当前获得 $lockVotes 票，场上最多仅剩 $maxVotes 票（无人可获得更多处决票），直接进入黄昏处决结算！",
                )
                onTranscript(table)
            }
        }

        // 若从投票中途恢复，先完成当前未结束的那轮投票，再继续后续待提名座位
        if (table.game.phase == ClocktowerPhase.DAY_VOTE && table.game.activeVote != null) {
            val active = table.game.activeVote!!
            executeVoteFlow(active.nominator, active.nominee, active)
        }

        val aliveSeats = table.game.alivePlayers.map { it.seat }
            .filter { it !in table.game.nominatorsToday }

        for ((idx, nominator) in aliveSeats.withIndex()) {
            if (table.game.isFinished || table.game.executedToday || voteRounds >= 3 || table.game.isExecutionOutcomeLocked()) break
            if (controls != null && controls.advanceEpoch.value != nomPhaseEpoch) {
                endedByControl = true
                break
            }
            // 官方规则：仅存活玩家可发起提名，但所有尚未被提名过的玩家（含已死亡玩家）均可被提名
            val availableNominees = table.game.players.filter { it.seat !in table.game.nomineesToday }.map { it.seat }
            if (availableNominees.isEmpty()) continue

            onProgress(
                ClocktowerProgress(
                    day = day,
                    phase = ClocktowerPhase.DAY_NOMINATION,
                    step = idx + 1,
                    total = aliveSeats.size,
                    seat = nominator,
                    note = "自由提名（可不提名）",
                ),
            )
            val blockHint = table.game.onTheBlockSeat?.let { bSeat ->
                "当前 ${bSeat}号暂列待处决席（${table.game.onTheBlockVotes}票），若认同此结果或无更可疑目标请直接填 null 不提名；"
            } ?: "当天也允许无人提名直接进入平安黄昏（注意若怀疑【涡流】在场则需确保有人被处决）；"
            val nomDesc = "第 $day 天提名阶段，是否发起提名？（非必选，并非人人都必须提名；没有明显怀疑对象时请直接填 null 不提名。${blockHint}仅存活玩家可提名，每人每天最多一次，存活与已死亡玩家均可被提名）"
            var nomChoice: DecisionResult<Int?>? = null
            runPhaseInterruptible(deadlineMs = null) {
                if (controls != null && controls.advanceEpoch.value != nomPhaseEpoch) return@runPhaseInterruptible
                nomChoice = askSeatTarget(
                    table, nominator, availableNominees, allowPass = true,
                    actionDesc = nomDesc,
                ) {
                    ClocktowerHumanRequest.Nomination(nominator, day, ClocktowerPhase.DAY_NOMINATION, availableNominees)
                }
            }
            if (controls != null && controls.advanceEpoch.value != nomPhaseEpoch) {
                endedByControl = true
                break
            }
            val nominee = nomChoice?.value ?: continue

            val nomOutcome = table.game.beginNomination(nominator, nominee, random)
            table = table.copy(game = nomOutcome.game)
            if (nomOutcome.witchKilledNominator != null) {
                table = table.appendStoryteller("${nomOutcome.witchKilledNominator}号触发【女巫】诅咒，在发起提名时当场死亡！")
                onTranscript(table)
                if (table.game.isFinished) {
                    table.game.winReason?.let { reason ->
                        table = table.appendStoryteller(reason)
                        onTranscript(table)
                    }
                    onUpdate(table)
                    return table
                }
            }
            if (nomOutcome.virginExecutedNominator != null) {
                table = table.appendStoryteller(nomOutcome.game.publicHistory.last())
                if (table.game.isFinished) {
                    table.game.winReason?.let { reason ->
                        table = table.appendStoryteller(reason)
                    }
                }
                if (!table.game.isFinished) {
                    table = table.copy(game = table.game.copy(phase = ClocktowerPhase.DUSK_EXECUTION))
                }
                onTranscript(table)
                onUpdate(table)
                return table
            }

            executeVoteFlow(nominator, nominee, resumed = null)
        }

        if (endedByControl) {
            table = table.appendStoryteller("今日不再继续提名，进入黄昏结算。")
            onTranscript(table)
        }

        table = table.copy(game = table.game.copy(phase = ClocktowerPhase.DUSK_EXECUTION, activeVote = null))
        onUpdate(table)
        return table
    }

    private suspend fun runDusk(
        initial: ClocktowerTable,
        onUpdate: suspend (ClocktowerTable) -> Unit,
    ): ClocktowerTable {
        val day = initial.game.day
        if (initial.game.duskSettledDay == day) {
            awaitSpeechCatchUp(initial)
            val nightTable = initial.copy(
                game = initial.game.copy(
                    day = day + 1,
                    phase = ClocktowerPhase.OTHER_NIGHT,
                    duskSettledDay = null,
                ),
            )
            onUpdate(nightTable)
            return nightTable
        }
        val duskNote = initial.game.onTheBlockSeat?.let { "黄昏钟响 · $it 号待处决" } ?: "黄昏钟响 · 处决结算"
        onProgress(ClocktowerProgress(day, ClocktowerPhase.DUSK_EXECUTION, 0, 1, note = duskNote))
        awaitSpeechCatchUp(initial)
        if (duskPauseMs > 0L && isDuskPauseEnabled()) delay(duskPauseMs)

        val blockSeat = initial.game.onTheBlockSeat
        val blockPlayer = blockSeat?.let { initial.game.findPlayer(it) }
        val pacifistActive = blockSeat != null &&
            blockPlayer != null &&
            blockPlayer.alive &&
            !blockPlayer.isEvil &&
            initial.game.devilAdvocateProtectedSeat != blockSeat &&
            blockPlayer.trueRole != ClocktowerRole.SAILOR &&
            initial.game.players.any { it.alive && it.effectiveRole == ClocktowerRole.PACIFIST && initial.game.isSoberAndHealthy(it.seat) }
        val pacifistSaveOverride = if (pacifistActive && initial.game.humanStoryteller && storytellerAi != null) {
            val savedPick = resolveStorytellerSeatPick(
                table = initial,
                title = "【和平主义者】处决免死裁定",
                subtitle = "$blockSeat 号「${blockPlayer.name}」（善良阵营）即将被处决，场上存在清醒健康的【和平主义者】。点击该玩家使其免死，点跳过则正常执行处决。",
                validTargets = listOf(blockSeat),
                allowPass = true,
                referenceSeat = blockSeat,
            )
            savedPick == blockSeat
        } else {
            null
        }

        val deferSweetheart = initial.game.humanStoryteller && storytellerAi != null
        val rawNextGame = initial.game.settleDuskAndAdvanceNight(
            random = random,
            pacifistSaveOverride = pacifistSaveOverride,
            deferSweetheartDrunk = deferSweetheart,
        )
        val settledTable = ensureHumanSweetheartDrunk(initial.copy(game = rawNextGame))
        val nextGame = settledTable.game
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

        // 先在黄昏阶段停驻播报处决/平安黄昏结果，待朗读与暮色氛围落定后再入夜；标记 duskSettledDay 防重放重复处决
        var duskTable = initial.copy(
            game = nextGame.copy(day = day, phase = ClocktowerPhase.DUSK_EXECUTION, duskSettledDay = day),
        )
        duskNotices.forEach { msg -> duskTable = duskTable.appendStoryteller(msg) }
        onTranscript(duskTable)
        awaitSpeechCatchUp(duskTable)
        if (duskPauseMs > 0L && isDuskPauseEnabled()) delay(duskPauseMs / 2L)

        val nightTable = duskTable.copy(game = nextGame.copy(duskSettledDay = null))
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

    private data class PartnerConfirmTask(
        val roomIdx: Int,
        val proposer: Int,
        val responder: Int,
        val candidate: Int,
    )

    private suspend fun askSeatTarget(
        table: ClocktowerTable,
        seat: Int,
        targets: List<Int>,
        allowPass: Boolean,
        actionDesc: String,
        allowThinking: Boolean = true,
        humanBuilder: () -> ClocktowerHumanRequest,
    ): DecisionResult<Int?> {
        val agent = agents.getValue(seat)
        val systemPrompt = ClocktowerPrompt.buildSystemPrompt(table.game, seat, agent.personaPrompt, customPrompt)
        val conv = ClocktowerPrompt.buildConversation(table, seat, actionDesc)
        val fallbackValue = if (allowPass) null else targets.randomOrNull(random)
        val spec = ClocktowerDecisions.seatTargetSpec(targets, actionDesc, allowPass)
        val res = askStructured(
            table = table,
            seat = seat,
            agent = agent,
            systemPrompt = systemPrompt,
            messages = conv,
            spec = spec,
            fallback = { com.feature.clocktower.decision.ClocktowerTargetChoice(fallbackValue) },
            allowThinking = allowThinking,
            humanBuilder = humanBuilder,
        )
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
        allowThinking: Boolean = false,
    ): Pair<Boolean, String> {
        val agent = agents.getValue(seat)
        val systemPrompt = ClocktowerPrompt.buildSystemPrompt(table.game, seat, agent.personaPrompt, customPrompt)
        val conv = ClocktowerPrompt.buildConversation(table, seat, actionDesc)
        val spec = ClocktowerDecisions.whisperReplySpec(inviterSeat, inviterName, promptOverride = promptOverride)
        val fb = com.feature.clocktower.decision.ClocktowerWhisperReplyChoice(accept = false, reason = "")
        val res = askStructured(table, seat, agent, systemPrompt, conv, spec, { fb }, allowThinking = allowThinking) {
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
        allowThinking: Boolean = true,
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
        val thinking = allowThinking && pacing.thinkingAllowed(seat, agent.thinkingEnabled) && !batchNudged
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

        val batchAnchor = currentCoroutineContext()[NudgeBatchAnchor]?.epoch
        val batchNudged = batchAnchor != null && pacing.nudgeEpoch.value > batchAnchor
        val thinking = pacing.thinkingAllowed(seat, agent.thinkingEnabled) && !batchNudged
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
                skipNudgeWatch = batchNudged,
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
