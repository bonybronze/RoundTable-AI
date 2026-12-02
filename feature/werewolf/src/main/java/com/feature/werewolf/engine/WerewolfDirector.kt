package com.feature.werewolf.engine

import com.core.ai.isTimeoutLike
import com.core.ai.model.ChatMessage
import com.core.ai.model.TokenCounter
import com.core.ai.model.TokenUsage
import com.core.ai.structured.StructuredOutcome
import com.core.ai.structured.StructuredSpec
import com.core.ai.structured.decide
import com.core.common.emotion.EmotionTagParser
import com.feature.werewolf.decision.SeatChoice
import com.feature.werewolf.decision.DirectionChoice
import com.feature.werewolf.decision.ExplodeChoice
import com.feature.werewolf.decision.VoteChoice
import com.feature.werewolf.decision.WerewolfDecisions
import com.feature.werewolf.decision.WitchChoice
import com.feature.werewolf.decision.WithdrawChoice
import com.feature.werewolf.game.Ballot
import com.feature.werewolf.game.DeathCause
import com.feature.werewolf.game.Phase
import com.feature.werewolf.game.SpeechDirection
import com.feature.werewolf.game.WerewolfGame
import com.feature.werewolf.game.WerewolfPromptStyle
import com.feature.werewolf.game.WerewolfRole
import com.feature.werewolf.game.WerewolfSpeechLength
import com.feature.werewolf.prompt.ReadingTells
import com.feature.werewolf.prompt.WerewolfPrompt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

/**
 * 把 [WerewolfGame] 的规则状态和真实模型接起来。
 *
 * 这里只做调度，不做判定——谁死谁赢全部交给状态机。三条调度原则：
 *
 * 1. **发言串行，决策并发。** 白天讨论、以及夜里的狼人商议，必须一个人说完另一个人接
 *    （后一位要能接上前一位的话）；而白天投票必须是**同时收集、互相看不到对方的选择**。
 *    串行收集投票会让后面的 AI 看见前面的票型，等于公开投暗票。
 *    狼人下刀虽然也是并发，但在此之前已经有一轮公开商议，所以并发的只是最后那一下。
 * 2. **身份每轮现拼。** 每调一次模型都重新生成 system prompt，不缓存、不依赖历史长度。
 *    这是「上下文被裁掉之后 AI 忘了自己是狼」的唯一解法。
 * 3. **可见性跟着消息走。** 夜间消息自带 [WerewolfMessage.audience]，
 *    拼上下文时按座位过滤，不靠调用方记得「这里是狼人视角」。
 *
 * 调度本身不抛业务异常：模型输出跑偏由 `decide()` 重试并兜底，规则非法由校验挡住。
 * 只有传输层错误（网络、Key）会往上抛，那类问题重试没意义，也不该被伪装成「AI 乱投票」。
 */
class WerewolfDirector(
    private val agents: Map<Int, SeatAgent>,
    private val random: Random = Random.Default,
    /**
     * 每推进一步回调一次，用来给界面显示「现在在做什么、到第几个」。
     *
     * 和 `play()` 的 `onUpdate` 分工不同：`onUpdate` 是**阶段结束**时给一次快照，
     * 这里给的是**阶段内部**的步进——白天 8 个人发言要发 8 次，没有它这中间就是几十秒的静止。
     */
    private val onProgress: suspend (WerewolfProgress) -> Unit = {},
    /**
     * 阶段**内部**产出一条消息就回调一次，用来让界面边打边显示。
     *
     * 和 `play()` 的 `onUpdate` 差在粒度：`onUpdate` 一个阶段才给一次快照，
     * 白天讨论八个人就是一分多钟之后才一次性蹦出八条——中间那段时间界面是静止的，
     * 看着像卡死。这个回调只更新界面，不落档（落档仍然是每阶段一次）。
     */
    private val onTranscript: suspend (WerewolfTable) -> Unit = {},
    /**
     * 有位 AI 正在逐字开口时回调，说完了给 null 收尾。
     *
     * 两条路径会触发：
     *
     * - **发言**（[askSpeech]）：正文逐字长出来，牌桌才像有人真的在说话；
     * - **决策**（[ask]，投票/查验/用药这些）：只推**思维链**，正文是 JSON，中间态既不能解析也不能显示。
     *   只在开了深度思考的座位上推——没有思维链可推时多开一条流，只是多一处会出问题的地方。
     *
     * 并发阶段同时有好几个座位在想，这里靠 [thinkingOwner] 保证屏幕上只有一个思考框。
     *
     * 回调的是**半截内容**：调用方只能拿去显示，不能落档、不能进上下文、不能被朗读。
     */
    private val onLive: suspend (WerewolfLive?) -> Unit = {},
    /**
     * 玩家为这一局写的额外设定（全局 + 当前板子拼在一起）。
     *
     * 走构造参数而不是从哪读设置：导演层不该知道 DataStore 存在，
     * 谁在开局时读到设置、拼成一段话传进来，是外面的事。
     */
    private val customPrompt: String? = null,
    /**
     * 提示词风格。默认引导式，保持现有行为；自由式只给事实和底线，不给内置打法。
     *
     * 和 customPrompt 一样走构造参数：导演层不该知道设置存在，谁在开局时读到传进来是外面的事。
     */
    private val promptStyle: WerewolfPromptStyle = WerewolfPromptStyle.GUIDED,
    /**
     * 这一局发言的目标长度（见 [WerewolfSpeechLength]）。
     *
     * 管两处：模型说收不住时按这个数在句末裁；提示词里也告诉模型约多少字，
     * 让它自己收着写。和 promptStyle 同样走构造参数：导演层不该知道设置存在。
     */
    private val speechLength: WerewolfSpeechLength = WerewolfSpeechLength.STANDARD,
    /**
     * 两次 [onLive] 之间的最小间隔。
     *
     * 模型一秒能吐几十个片段，每片都刷一次界面纯属浪费——牌桌一次重排要重建整张记录流。
     * 80ms 是「看得出在打字」和「不要每帧都重组」之间的折中。测试里传 0 才能断言每次增量。
     */
    private val streamIntervalMs: Long = STREAM_PUSH_MS,
    /**
     * 这一局的节奏：时限档位、被关掉深度思考的座位、每座位的时间账本。
     *
     * 传一个**可变**对象而不是值：牌局中途也能改（用户打开对局设置随时调档），
     * 而导演协程是开局就起、跑到结束的，只有共享同一个实例才改得动。
     */
    private val pacing: WerewolfPacing = WerewolfPacing(),
    /**
     * 某一步超时了。
     *
     * 单独一个回调而不是只写进 [WerewolfPacing] 的账本：账本是汇总，
     * 界面还需要「刚刚这一刻谁超时了」才能提示一句——否则用户只会看到
     * 某个人突然投了个莫名其妙的票。
     */
    private val onTimedOut: suspend (TurnTimeout) -> Unit = {},
    /**
     * 可选：裁判 / GM 小模型。配置后负责把每条公开发言抽取为 [SpeechLedgerFacts] 供台账使用，
     * 消耗的 token 独立记在消息的 [WerewolfMessage.gmUsage] 上并在复盘汇总展示。
     * null 时全程走本地规则抽取，零额外网络调用。
     */
    private val gmAgent: GmAgent? = null,
) {

    // ---------------------------------------------------------------------
    // 夜晚
    // ---------------------------------------------------------------------

    /**
     * 天亮结算节点：读齐守卫守护、狼刀、女巫用药的决定，一次性结算死亡 / 胜负 /
     * 猎人开枪 / 天亮播报。行动阶段都已只写状态，这里的结算不依赖三路并发顺序。
     */
    internal suspend fun dawnSettle(table: WerewolfTable): WerewolfTable {
        val before = table.game
        val next = before.settlePendingNight()
        return table.copy(game = next).syncPublicEvents(before)
    }

    /**
     * 夜间波次 1 汇聚节点：守卫 / 摄梦人 / 狼人 / 预言家 / 石像鬼五路完全信息隔离、并发执行；
     * 若守墓人昨晚已有放逐验尸结果，入夜即落私密记录（零模型延迟）。
     * 波次 1 全部完成后推进至波次 2（狼美人魅惑 + 女巫用药并发）或天亮结算。
     */
    internal suspend fun nightPending(table: WerewolfTable): WerewolfTable {
        val ensuredTable = ensureGravekeeperNightRecord(table)
        if (ensuredTable !== table) onTranscript(ensuredTable)
        val base = ensuredTable.game
        val guardDone = nightActorDone(ensuredTable, Phase.NIGHT_GUARD)
        val dreamDone = nightActorDone(ensuredTable, Phase.NIGHT_DREAM)
        val seerDone = nightActorDone(ensuredTable, Phase.NIGHT_SEER) ||
            base.seerChecks.any { it.day == base.day }
        val gargoyleNeeded = base.alivePlayers.any { it.role == WerewolfRole.GARGOYLE } && !base.gargoyleJoinedPack()
        val gargoyleDone = nightActorDone(ensuredTable, Phase.NIGHT_GARGOYLE) ||
            base.gargoyleChecks.any { it.day == base.day }
        val wolvesDone = when (base.phase) {
            Phase.NIGHT_SEER,
            Phase.NIGHT_GARGOYLE,
            Phase.NIGHT_CHARM,
            Phase.NIGHT_WITCH,
            Phase.NIGHT_POST_WOLF,
            Phase.DAWN_SETTLE -> true
            else -> false
        }
        fun alive(role: WerewolfRole) = base.alivePlayers.any { it.role == role }

        val mergeLock = Mutex()
        var guardTable: WerewolfTable? = null
        var dreamTable: WerewolfTable? = null
        var wolfTable: WerewolfTable? = null
        var seerTable: WerewolfTable? = null
        var gargoyleTable: WerewolfTable? = null
        var wolvesFinished = wolvesDone

        fun buildMerged(final: Boolean): WerewolfTable {
            var merged = ensuredTable
            val guardGame = guardTable?.game
            val dreamGame = dreamTable?.game
            val wolfGame = wolfTable?.game
            val seerGame = seerTable?.game
            val gargoyleGame = gargoyleTable?.game
            val mergedNotes = LinkedHashMap(base.beliefNotes)
            listOfNotNull(guardGame, dreamGame, wolfGame, seerGame, gargoyleGame).forEach { part ->
                part.beliefNotes.forEach { (seat, note) ->
                    if (base.beliefNotes[seat] != note) mergedNotes[seat] = note
                }
            }
            val charmAlive = alive(WerewolfRole.BEAUTY_WOLF)
            val witchAlive = alive(WerewolfRole.WITCH)
            val nextPhase = when {
                final -> when {
                    charmAlive && witchAlive -> Phase.NIGHT_POST_WOLF
                    charmAlive -> Phase.NIGHT_CHARM
                    witchAlive -> Phase.NIGHT_WITCH
                    else -> Phase.DAWN_SETTLE
                }
                wolvesFinished -> Phase.NIGHT_SEER
                else -> wolfGame?.phase ?: base.phase
            }
            val finalGame = base.copy(
                phase = nextPhase,
                tonightGuardedSeat = guardGame?.tonightGuardedSeat ?: base.tonightGuardedSeat,
                lastGuardedSeat = base.lastGuardedSeat,
                tonightDreamedSeat = dreamGame?.tonightDreamedSeat ?: base.tonightDreamedSeat,
                lastDreamedSeat = base.lastDreamedSeat,
                wolfVotes = wolfGame?.wolfVotes ?: base.wolfVotes,
                wolfVoteRound = wolfGame?.wolfVoteRound ?: base.wolfVoteRound,
                tonightVictim = wolfGame?.tonightVictim ?: base.tonightVictim,
                ghostWolves = wolfGame?.ghostWolves ?: base.ghostWolves,
                nightHead = wolfGame?.nightHead ?: base.nightHead,
                wolfPlan = wolfGame?.wolfPlan ?: base.wolfPlan,
                wolfStyleSeed = wolfGame?.wolfStyleSeed ?: base.wolfStyleSeed,
                seerChecks = seerGame?.seerChecks ?: base.seerChecks,
                gargoyleChecks = gargoyleGame?.gargoyleChecks ?: base.gargoyleChecks,
                beliefNotes = mergedNotes,
                spokenPhaseKey = wolfGame?.spokenPhaseKey ?: base.spokenPhaseKey,
                spokenSeats = wolfGame?.spokenSeats ?: base.spokenSeats,
            )
            for (part in listOfNotNull(guardTable, dreamTable, wolfTable, seerTable, gargoyleTable)) {
                part.transcript.drop(ensuredTable.transcript.size).forEach { merged = merged.append(it) }
            }
            return merged.copy(game = finalGame)
        }

        val publishWolf: suspend (WerewolfTable) -> Unit = { wt ->
            withContext(NonCancellable) {
                mergeLock.withLock {
                    wolfTable = wt
                    wolvesFinished = wt.game.phase != Phase.NIGHT_WOLF_CHAT && wt.game.phase != Phase.NIGHT_WOLF
                    onTranscript(buildMerged(final = false))
                }
            }
        }

        coroutineScope {
            val g = if (alive(WerewolfRole.GUARD) && !guardDone) {
                async {
                    val gt = nightGuard(ensuredTable.copy(game = base.copy(phase = Phase.NIGHT_GUARD)))
                    withContext(NonCancellable) {
                        mergeLock.withLock {
                            guardTable = gt
                            onTranscript(buildMerged(final = false))
                        }
                    }
                    gt
                }
            } else null
            val d = if (alive(WerewolfRole.DREAM_WEAVER) && !dreamDone) {
                async {
                    val dt = nightDream(ensuredTable.copy(game = base.copy(phase = Phase.NIGHT_DREAM)))
                    withContext(NonCancellable) {
                        mergeLock.withLock {
                            dreamTable = dt
                            onTranscript(buildMerged(final = false))
                        }
                    }
                    dt
                }
            } else null
            val w = if (!wolvesDone) {
                async {
                    var wt = if (base.phase == Phase.NIGHT_WOLF) {
                        ensuredTable.copy(game = base.copy(phase = Phase.NIGHT_WOLF))
                    } else {
                        nightWolfChat(
                            ensuredTable.copy(game = base.copy(phase = Phase.NIGHT_WOLF_CHAT)),
                            onUpdate = publishWolf,
                        )
                    }
                    wt = nightWolf(wt, onUpdate = publishWolf)
                    publishWolf(wt)
                    wt
                }
            } else null
            val s = if (alive(WerewolfRole.SEER) && !seerDone) {
                async {
                    val st = nightSeer(ensuredTable.copy(game = base.copy(phase = Phase.NIGHT_SEER)))
                    withContext(NonCancellable) {
                        mergeLock.withLock {
                            seerTable = st
                            onTranscript(buildMerged(final = false))
                        }
                    }
                    st
                }
            } else null
            val gg = if (gargoyleNeeded && !gargoyleDone) {
                async {
                    val ggt = nightGargoyle(ensuredTable.copy(game = base.copy(phase = Phase.NIGHT_GARGOYLE)))
                    withContext(NonCancellable) {
                        mergeLock.withLock {
                            gargoyleTable = ggt
                            onTranscript(buildMerged(final = false))
                        }
                    }
                    ggt
                }
            } else null
            g?.await()
            d?.await()
            w?.await()
            s?.await()
            gg?.await()
        }

        return buildMerged(final = true)
    }

    /** 守墓人第 2 夜起自动记录前一天放逐结果（纯本地事实写入，无需请求模型）。 */
    private fun ensureGravekeeperNightRecord(table: WerewolfTable): WerewolfTable {
        val game = table.game
        val gk = game.alivePlayers.firstOrNull { it.role == WerewolfRole.GRAVEKEEPER } ?: return table
        val check = game.gravekeeperChecks.lastOrNull { it.day == game.day } ?: return table
        val alreadyRecorded = table.transcript.any {
            it.day == game.day && it.seat == gk.seat && it.kind == MessageKind.NIGHT_ACT &&
                it.text.startsWith("守墓验尸")
        }
        if (alreadyRecorded) return table
        val camp = if (check.isWerewolf) "狼人" else "好人"
        return table.append(
            WerewolfMessage(
                day = game.day,
                phase = Phase.NIGHT_PENDING,
                seat = gk.seat,
                kind = MessageKind.NIGHT_ACT,
                text = "守墓验尸：第 ${check.day - 1} 天被放逐的 ${check.exiledSeat} 号是$camp。",
                audience = setOf(gk.seat),
            )
        )
    }

    /**
     * 夜间波次 2 汇聚节点：狼人定刀完成后，狼美人魅惑与女巫用药互不依赖且信息隔离，并发执行，
     * 全部完成后推进至 [Phase.DAWN_SETTLE] 天亮结算。
     */
    internal suspend fun nightPostWolf(table: WerewolfTable): WerewolfTable {
        val base = table.game
        fun alive(role: WerewolfRole) = base.alivePlayers.any { it.role == role }
        val charmNeeded = alive(WerewolfRole.BEAUTY_WOLF)
        val witchNeeded = alive(WerewolfRole.WITCH)
        val charmDone = !charmNeeded || nightActorDone(table, Phase.NIGHT_CHARM)
        val witchDone = !witchNeeded || nightActorDone(table, Phase.NIGHT_WITCH)

        if (charmDone && witchDone) {
            return table.copy(game = base.copy(phase = Phase.DAWN_SETTLE))
        }

        val mergeLock = Mutex()
        var charmTable: WerewolfTable? = null
        var witchTable: WerewolfTable? = null

        fun buildMerged(final: Boolean): WerewolfTable {
            var merged = table
            val cg = charmTable?.game
            val wg = witchTable?.game
            val mergedNotes = LinkedHashMap(base.beliefNotes)
            listOfNotNull(cg, wg).forEach { part ->
                part.beliefNotes.forEach { (seat, note) ->
                    if (base.beliefNotes[seat] != note) mergedNotes[seat] = note
                }
            }
            val finalGame = base.copy(
                phase = if (final) Phase.DAWN_SETTLE else Phase.NIGHT_POST_WOLF,
                tonightCharmedSeat = cg?.tonightCharmedSeat ?: base.tonightCharmedSeat,
                witch = wg?.witch ?: base.witch,
                beliefNotes = mergedNotes,
            )
            for (part in listOfNotNull(charmTable, witchTable)) {
                part.transcript.drop(table.transcript.size).forEach { merged = merged.append(it) }
            }
            return merged.copy(game = finalGame)
        }

        coroutineScope {
            val c = if (!charmDone) {
                async {
                    val ct = nightCharm(table.copy(game = base.copy(phase = Phase.NIGHT_CHARM)))
                    withContext(NonCancellable) {
                        mergeLock.withLock {
                            charmTable = ct
                            onTranscript(buildMerged(final = false))
                        }
                    }
                    ct
                }
            } else null
            val wi = if (!witchDone) {
                async {
                    val wt = nightWitch(table.copy(game = base.copy(phase = Phase.NIGHT_WITCH)))
                    withContext(NonCancellable) {
                        mergeLock.withLock {
                            witchTable = wt
                            onTranscript(buildMerged(final = false))
                        }
                    }
                    wt
                }
            } else null
            c?.await()
            wi?.await()
        }

        return buildMerged(final = true)
    }

    /** 当夜该阶段是否已经有落库发言（续档据此跳过已完成的身份）。 */
    private fun nightActorDone(table: WerewolfTable, phase: Phase): Boolean =
        table.transcript.any { it.day == table.game.day && it.phase == phase }

    /**
     * 守卫守护。**先于狼人**，所以这里拿不到刀口，守卫只能盲守。
     *
     * 守了谁只有守卫自己知道——说出来的话，狼人下一夜就知道该换谁了。
     */
    suspend fun nightGuard(table: WerewolfTable): WerewolfTable {
        val game = table.game
        if (game.phase != Phase.NIGHT_GUARD) return table
        val guard = game.alivePlayers.firstOrNull { it.role == WerewolfRole.GUARD } ?: return table

        onProgress(WerewolfProgress(game.day, Phase.NIGHT_GUARD, 1, 1, seat = guard.seat))
        val outcome = askGuard(table, guard.seat)
        val target = outcome.value.target
        val next = game.guardProtect(target).withBeliefNote(guard.seat, outcome.value.note)
        return table
            .append(
                WerewolfMessage(
                    day = game.day,
                    phase = Phase.NIGHT_GUARD,
                    seat = guard.seat,
                    kind = MessageKind.NIGHT_ACT,
                    text = if (target == null) "这晚我不守人。" + outcome.value.reason
                    else "我守 $target 号。" + outcome.value.reason,
                    // 思维链跟着这条记录存：对局里靠开关决定给不给看，复盘里点开就能看
                    reasoning = combineReasoningWithNote(outcome.reasoning, outcome.value.note),
                    usage = outcome.usage,
                    audience = setOf(guard.seat),
                )
            )
            .let { it.copy(game = next).syncPublicEvents(game) }
    }

    /** 摄梦人入梦：与守卫、狼队、预言家并发运行（完全盲选，不知刀口）。 */
    suspend fun nightDream(table: WerewolfTable): WerewolfTable {
        val game = table.game
        if (game.phase != Phase.NIGHT_DREAM) return table
        val weaver = game.alivePlayers.firstOrNull { it.role == WerewolfRole.DREAM_WEAVER } ?: return table

        onProgress(WerewolfProgress(game.day, Phase.NIGHT_DREAM, 1, 1, seat = weaver.seat))
        val outcome = askDream(table, weaver.seat)
        val target = outcome.value.target
        val next = game.dreamWeaverDream(target).withBeliefNote(weaver.seat, outcome.value.note)
        return table
            .append(
                WerewolfMessage(
                    day = game.day,
                    phase = Phase.NIGHT_DREAM,
                    seat = weaver.seat,
                    kind = MessageKind.NIGHT_ACT,
                    text = if (target == null) "今晚我先不入梦。" + outcome.value.reason
                    else "今晚我梦游 $target 号。" + outcome.value.reason,
                    reasoning = combineReasoningWithNote(outcome.reasoning, outcome.value.note),
                    usage = outcome.usage,
                    audience = setOf(weaver.seat),
                )
            )
            .let { it.copy(game = next).syncPublicEvents(game) }
    }

    /** 石像鬼独狼查验（未接刀前与狼队互不可见，在波次 1 与狼队/神职并发）。 */
    suspend fun nightGargoyle(table: WerewolfTable): WerewolfTable {
        val game = table.game
        if (game.phase != Phase.NIGHT_GARGOYLE) return table
        val gargoyle = game.alivePlayers.firstOrNull { it.role == WerewolfRole.GARGOYLE } ?: return table
        if (game.gargoyleJoinedPack()) return table

        onProgress(WerewolfProgress(game.day, Phase.NIGHT_GARGOYLE, 1, 1, seat = gargoyle.seat))
        val outcome = askGargoyle(table, gargoyle.seat)
        val next = game.gargoyleInspect(outcome.value.target).withBeliefNote(gargoyle.seat, outcome.value.note)
        val check = next.gargoyleChecks.last()
        return table
            .append(
                WerewolfMessage(
                    day = game.day,
                    phase = Phase.NIGHT_GARGOYLE,
                    seat = gargoyle.seat,
                    kind = MessageKind.NIGHT_ACT,
                    text = "石像鬼查验 ${check.targetSeat} 号：${check.role.displayName}。" + outcome.value.reason,
                    reasoning = combineReasoningWithNote(outcome.reasoning, outcome.value.note),
                    usage = outcome.usage,
                    audience = setOf(gargoyle.seat),
                )
            )
            .let { it.copy(game = next).syncPublicEvents(game) }
    }

    /** 狼美人魅惑（波次 2，知晓今晚狼刀结果，与女巫并发且互相隔离）。 */
    suspend fun nightCharm(table: WerewolfTable): WerewolfTable {
        val game = table.game
        if (game.phase != Phase.NIGHT_CHARM) return table
        val bw = game.alivePlayers.firstOrNull { it.role == WerewolfRole.BEAUTY_WOLF } ?: return table
        if (game.charmTargets.isEmpty()) {
            val next = game.beautyCharm(null)
            return table.copy(game = next).syncPublicEvents(game)
        }

        onProgress(WerewolfProgress(game.day, Phase.NIGHT_CHARM, 1, 1, seat = bw.seat))
        val outcome = askCharm(table, bw.seat)
        val target = outcome.value.target
        val next = game.beautyCharm(target).withBeliefNote(bw.seat, outcome.value.note)
        return table
            .append(
                WerewolfMessage(
                    day = game.day,
                    phase = Phase.NIGHT_CHARM,
                    seat = bw.seat,
                    kind = MessageKind.NIGHT_ACT,
                    text = if (target == null) "今晚我不魅惑任何人。" + outcome.value.reason
                    else "今晚我魅惑 $target 号。" + outcome.value.reason,
                    reasoning = combineReasoningWithNote(outcome.reasoning, outcome.value.note),
                    usage = outcome.usage,
                    audience = setOf(bw.seat),
                )
            )
            .let { it.copy(game = next).syncPublicEvents(game) }
    }

    /**
     * 狼人商议。按座位顺序**串行**说，说完一句就推给界面。
     *
     * 两个决定：
     *
     * 1. **串行**。商议的意义就是「听到队友说什么再回应」。并发收集的话每只狼都是
     *    对着一片空白表态，各说各的等于没商量——这正是第一夜最容易空刀的地方。
     * 2. **单独成阶段**，不和下刀合并。合成一个请求的话，模型会一边说一边把目标定了，
     *    嘴上说「刀 3 号」、JSON 里填 5 号，而它自己也不觉得矛盾。
     */
    suspend fun nightWolfChat(
        table: WerewolfTable,
        onUpdate: suspend (WerewolfTable) -> Unit = onTranscript,
    ): WerewolfTable {
        val game = table.game
        if (game.phase != Phase.NIGHT_WOLF_CHAT) return table
        val aliveWolves = game.aliveWolves()
        val head = game.alphaWolfSeat?.takeIf { seat -> aliveWolves.any { it.seat == seat } }
            ?: game.nightHead?.takeIf { seat -> aliveWolves.any { it.seat == seat } }
            ?: aliveWolves.randomOrNull(random)?.seat
        // 第 1 夜为本局随机抽一张狼队风向卡（仅引导式头狼可见，每局自然走出不同剧本）
        val styleSeed = game.wolfStyleSeed ?: if (game.day == 1) {
            com.feature.werewolf.prompt.roles.WolfStyleCards.pick(game.config, random)
        } else {
            null
        }
        val prepared = table.copy(
            game = game.copy(
                nightHead = head ?: game.nightHead,
                wolfStyleSeed = styleSeed,
            )
        )
        val spoken = talkRound(prepared, note = null, onUpdate = onUpdate)
        return spoken.copy(game = spoken.game.beginWolfVote())
    }

    /**
     * 狼人下刀。存活狼人**并发**给出目标，再交给状态机多数决。
     *
     * 并发而不是串行：商议已经公开说过一轮了，到定刀这一步再让后一只狼看见前一只的
     * 具体选择，它就只是在抄答案，狼队等于只有一只狼在思考。
     *
     * 平票时**回到商议**再谈一轮，而不是直接空刀：谈不拢说明话没说透，
     * 那就把分歧摆出来再说一次——这一步才是第一夜空刀的正解。
     */
    suspend fun nightWolf(
        table: WerewolfTable,
        onUpdate: suspend (WerewolfTable) -> Unit = onTranscript,
    ): WerewolfTable {
        var current = table
        var rounds = 0
        while (current.game.phase == Phase.NIGHT_WOLF && rounds < WerewolfGame.MAX_WOLF_VOTE_ROUNDS) {
            val game = current.game
            // 参会名单含自爆未离场的狼：他今晚还能说、还能定刀。
            val wolves = game.nightWolves()
            if (wolves.isEmpty()) break

            val wolfSeats = wolves.map { it.seat }
            val outcomes = windowedAsync(
                wolfSeats,
                slowLane = slowestSeat(wolfSeats),
                onTick = { done, total, pending ->
                    onProgress(
                        WerewolfProgress(
                            day = game.day,
                            phase = Phase.NIGHT_WOLF,
                            step = done,
                            total = total,
                            seats = pending,
                            note = if (rounds > 0) "平票，重新定刀" else null,
                        )
                    )
                },
            ) { seat -> seat to askWolf(current, seat) }

            // 并发阶段没有确定的「当前是谁」，所以到齐之后才报一次完成
            onProgress(WerewolfProgress(game.day, Phase.NIGHT_WOLF, wolves.size, wolves.size))

            // 定刀结果落账。**一致时只落一条**：四只狼吃的是同一份上下文、同一个模型，
            // 结论相同的时候连理由都几乎一样，逐条落账再读出来就是同一句话重复四遍
            // （实测「我定 2 号。存在感低、信息量小」连说四遍，观感像复读机）。
            // 只有真分票时才逐条保留——那时「谁指了谁」才是复盘需要的，
            // 而完整票型本来就记在 game.wolfVotes 里。
            val targets = outcomes.map { it.second.value.target }.distinct()
            var next = current
            if (targets.size == 1) {
                val (firstSeat, first) = outcomes.first()
                next = next.append(
                    WerewolfMessage(
                        day = game.day,
                        phase = Phase.NIGHT_WOLF,
                        seat = firstSeat,
                        kind = MessageKind.WOLF_CHAT,
                        text = killLine("我们", first.value.target) + first.value.reason,
                        reasoning = combineReasoningWithNote(first.reasoning, first.value.note),
                        usage = first.usage,
                        audience = wolves.map { it.seat }.toSet(),
                    )
                )
            } else {
                outcomes.forEach { (seat, outcome) ->
                    next = next.append(
                        WerewolfMessage(
                            day = game.day,
                            phase = Phase.NIGHT_WOLF,
                            seat = seat,
                            kind = MessageKind.WOLF_CHAT,
                            text = killLine("我", outcome.value.target) + outcome.value.reason,
                            reasoning = combineReasoningWithNote(outcome.reasoning, outcome.value.note),
                            usage = outcome.usage,
                            audience = wolves.map { it.seat }.toSet(),
                        )
                    )
                }
            }

            val votes = outcomes.associate { (seat, outcome) -> seat to outcome.value.target }
            val afterVote = outcomes.fold(game.wolfVote(votes)) { acc, (seat, outcome) ->
                acc.withBeliefNote(seat, outcome.value.note)
            }
            current = next.copy(game = afterVote).syncPublicEvents(game)
            // 定刀结果也推一次：平票时界面要能立刻看到「谁指了谁」，
            // 否则下一轮商议的发言会显得凭空多出来一段
            onUpdate(current)

            if (current.game.phase == Phase.NIGHT_WOLF) {
                // 平票。把阶段真的退回商议，提示词里那句「现在定刀」才不会和
                // 「再商量一次」打架
                val reopened = current.copy(game = current.game.reopenWolfChat())
                val talked = talkRound(reopened, note = "平票，再商一次", onUpdate = onUpdate)
                current = talked.copy(game = talked.game.beginWolfVote())
            }
            rounds++
        }
        return current
    }

    /**
     * 一轮狼人商议：按座位顺序各说一句，说完立刻推给界面。
     *
     * 只追加消息、不碰 [WerewolfGame]——阶段推进由调用方决定。
     * 这样「第一次商议」和「平票后再商一次」能共用同一段逻辑。
     */
    private suspend fun talkRound(
        table: WerewolfTable,
        note: String?,
        onUpdate: suspend (WerewolfTable) -> Unit = onTranscript,
    ): WerewolfTable {
        val game = table.game
        // 含自爆未离场的狼：他今晚还能说一句。
        val wolves = game.nightWolves().sortedBy { it.seat }
        if (wolves.isEmpty()) return table

        // 发言顺序：**头狼先**，其余按座位。顺序在引擎里（[WerewolfGame.nightWolfSpeechOrder]），
        // 提示词里的「本轮发言顺序」用的是同一份——这里若另算一套，
        // 就会出现「模型说自己第二个说，牌桌上他排第五个」。
        val head = game.nightHead
        val ordered = game.nightWolfSpeechOrder().map { game.playerAt(it) }

        val audience = wolves.map { it.seat }.toSet()
        var current = table
        // 续档跳过本阶段已发言的狼。轮次变了 key 就变（见 currentPhaseKey），
        // 平票重谈会重新说一轮，不会误用上一轮的名单。
        ordered.filterNot { current.game.hasSpoken(it.seat) }.forEachIndexed { index, wolf ->
            onProgress(
                WerewolfProgress(
                    day = game.day,
                    phase = Phase.NIGHT_WOLF_CHAT,
                    step = ordered.indexOf(wolf) + 1,
                    total = wolves.size,
                    seat = wolf.seat,
                    note = note,
                )
            )
            val isHead = wolf.seat == head
            val text = askSpeech(
                current,
                wolf.seat,
                task = when {
                    isHead -> "你是今晚的头狼（狼队指挥），你先说。安排今晚的战术：" +
                        "刀谁、为什么；白天谁跳预言家、谁负责冲锋、谁负责划水。" +
                        "说成一条能执行的方案，别写成各说各的。"
                    note == null -> "头狼已经安排好了战术（见上文）。" +
                        "你要么照着执行并补一句理由，要么明确反对并给出你的刀口——" +
                        "别说「同意」「都行」这种空话。"
                    else -> "上一轮你们指了不同的人。说清楚这轮想刀谁，别再分票。"
                },
            )
            current = current.append(
                WerewolfMessage(
                    day = game.day,
                    phase = Phase.NIGHT_WOLF_CHAT,
                    seat = wolf.seat,
                    kind = MessageKind.WOLF_CHAT,
                    text = text.text,
                    reasoning = text.reasoning,
                    usage = text.usage,
                    audience = audience,
                    emotion = text.emotion,
                )
            )
            // 头狼的战术原文单独存一份。白天的上下文只喂公开消息，
            // 夜聊在白天是看不见的——不存这一份，昨晚的安排等于没说过，
            // 白天每只狼还是各跳各的。
            if (isHead) {
                current = current.copy(game = current.game.copy(wolfPlan = text.text))
            }
            current = current.copy(game = current.game.markSpoken(wolf.seat))
            // 说一句推一次：界面上一个一个冒出来，看得出来现在轮到谁在想
            onUpdate(current)
        }
        return current
    }

    /** 预言家查验。结果只进私有记录，播报里不会出现。 */
    suspend fun nightSeer(table: WerewolfTable): WerewolfTable {
        val game = table.game
        if (game.phase != Phase.NIGHT_SEER) return table
        val seer = game.alivePlayers.firstOrNull { it.role == WerewolfRole.SEER } ?: return table

        onProgress(WerewolfProgress(game.day, Phase.NIGHT_SEER, 1, 1, seat = seer.seat))
        val outcome = askSeer(table, seer.seat)
        val next = game.seerCheck(outcome.value.target).withBeliefNote(seer.seat, outcome.value.note)
        val check = next.seerChecks.last()
        return table
            .append(
                WerewolfMessage(
                    day = game.day,
                    phase = Phase.NIGHT_SEER,
                    seat = seer.seat,
                    kind = MessageKind.NIGHT_ACT,
                    // **必须写明结论**。AI 预言家能从提示词的 `seerChecks` 里读到结果，
                    // 人类预言家没有提示词——他只能看这条消息。原来这里只写
                    // 「查验 N 号」加一句理由，谁是狼一个字都不说，
                    // 于是人类预言家查完人什么都不知道，等于这个身份废了。
                    // 这条消息的 audience 只有预言家本人，写结论不构成泄露。
                    text = "查验 ${check.targetSeat} 号：${if (check.isWerewolf) "狼人" else "好人"}。" +
                        outcome.value.reason,
                    reasoning = combineReasoningWithNote(outcome.reasoning, outcome.value.note),
                    usage = outcome.usage,
                    audience = setOf(seer.seat),
                )
            )
            .let { it.copy(game = next).syncPublicEvents(game) }
    }

    /**
     * 女巫用药。只写决定 + 落消息，回来时 phase 是 [Phase.DAWN_SETTLE]（天亮结算节点），
     * 不是白天——天亮与结算由责任链的 dawnSettle 节点完成。
     *
     * 女巫说了什么、救没救、毒了谁，全都是秘密，所以这条消息只给女巫本人。
     */
    suspend fun nightWitch(table: WerewolfTable): WerewolfTable {
        val game = table.game
        if (game.phase != Phase.NIGHT_WITCH) return table
        val witch = game.alivePlayers.firstOrNull { it.role == WerewolfRole.WITCH } ?: return table

        // 两瓶药都空了：这一夜对女巫无事可做，刀口也不再披露（零信息口径），
        // 直接翻夜，不再问一轮「你今晚的用药决定」。
        if (!game.witch.antidoteAvailable && !game.witch.poisonAvailable) {
            val next = game.witchAct(heal = false)
            return table.copy(game = next).syncPublicEvents(game)
        }

        onProgress(WerewolfProgress(game.day, Phase.NIGHT_WITCH, 1, 1, seat = witch.seat))
        val outcome = askWitch(table, witch.seat)
        val choice = outcome.value
        val next = game.witchAct(heal = choice.heal, poisonTarget = choice.poison)
            .withBeliefNote(witch.seat, choice.note)
        return table
            .append(
                WerewolfMessage(
                    day = game.day,
                    phase = Phase.NIGHT_WITCH,
                    seat = witch.seat,
                    kind = MessageKind.NIGHT_ACT,
                    text = describeWitchChoice(choice.heal, choice.poison) + choice.reason,
                    reasoning = combineReasoningWithNote(outcome.reasoning, choice.note),
                    usage = outcome.usage,
                    audience = setOf(witch.seat),
                )
            )
            .let { it.copy(game = next).syncPublicEvents(game) }
    }

    // ---------------------------------------------------------------------
    // 白天
    // ---------------------------------------------------------------------

    /**
     * 白天讨论，按 [WerewolfGame.discussionOrder] **串行**发言。
     *
     * 必须是串行：后一位要能接上前一位的话，否则一圈下来像各说各的。
     * 每说完一条就追加到 [WerewolfTable.transcript]，下一位拼上下文时自然就能看到。
     *
     * 顺序不是「活人按座位升序」：有警长从警长下位起（警长归票位最后说），
     * 没警长从昨夜死者下位起。规则写在引擎里，这里只照着念。
     *
     * 每说完一句都要重新看一眼阶段：狼人可能在这一句里自爆，那样这一天就结束了，
     * 后面的人不该再被叫起来说话。
     */
    suspend fun discussion(table: WerewolfTable): WerewolfTable {
        var current = table
        if (current.game.phase != Phase.DAY_DISCUSSION) return current

        // 警长定序：每天讨论开始前选一次发言方向（顺/逆）。没警长的日子
        // speechDirectionPending 恒为 false，直接走老顺序。
        if (current.game.speechDirectionPending) {
            current = chooseSpeechDirection(current)
            if (current.game.phase != Phase.DAY_DISCUSSION) return current
        }

        val speakers = current.game.discussionOrder
        // 续档 & 骑士决斗交徽返回讨论：同一天白天讨论已经发过言的座位不再重复叫起来说话。
        val spokenInDiscussion = current.transcript
            .asSequence()
            .filter { it.day == current.game.day && it.phase == Phase.DAY_DISCUSSION && it.kind == MessageKind.SPEECH }
            .mapNotNull { it.seat }
            .toSet()
        val pending = speakers.filterNot { current.game.hasSpoken(it) || it in spokenInDiscussion }
        pending.forEachIndexed { index, seat ->
            if (current.game.phase != Phase.DAY_DISCUSSION) return current
            if (!current.game.playerAt(seat).alive) return@forEachIndexed
            onProgress(
                WerewolfProgress(
                    day = current.game.day,
                    phase = Phase.DAY_DISCUSSION,
                    step = speakers.indexOf(seat) + 1,
                    total = speakers.size,
                    seat = seat,
                )
            )
            val text = askSpeech(current, seat)
            // 记账必须赶在阶段可能变化之前：万一这一句里自爆了，阶段已经翻到夜里，
            // 此时再 markSpoken 会把座位记进**夜间**的发言名单（key 按天+阶段算），
            // 夜聊的 hasSpoken 过滤就会把自爆狼当成「已经说过」直接跳过——
            // 而他当夜本该还能商议、还能定刀（见 WerewolfGame.ghostWolves）。
            current = current.copy(game = current.game.markSpoken(seat))
            current = current.speakAndMaybeExplode(
                seat,
                Phase.DAY_DISCUSSION,
                text.text,
                reasoning = text.reasoning,
                usage = text.usage,
                emotion = text.emotion,
            )
            // 先把刚说完的完整发言立刻推上牌桌，再去做狼队插爆判断：
            // 否则插爆询问期间牌桌还冻在半句话光标「▌」上，体感上像整局卡死。
            onTranscript(current)
            // 刚说完的人如果自己没自爆，并发跑「插爆询问 + GM 裁判台账抽取」
            val speechIdx = current.transcript.indexOfLast {
                it.kind == MessageKind.SPEECH && it.seat == seat && it.isPublic
            }
            val stillInDiscussion = current.game.phase == Phase.DAY_DISCUSSION
            current = afterPublicSpeech(
                table = current,
                speechIdx = speechIdx,
                speaker = seat,
                speech = text.text,
                allowWatchExplode = stillInDiscussion,
                allowGm = stillInDiscussion,
            )
        }
        return current
    }

    // ---------------------------------------------------------------------
    // 警长竞选
    /**
     * 警长选今天的发言顺序（警左 / 警右 / 死左 / 死右）。每天讨论开始前走一次，
     * 选完写公开事件。
     *
     * 人类警长和 AI 警长走同一条 [ask] 通道——[HumanSeatAI] 会把请求推给界面，
     * 牌桌上弹四个按钮，选完提交，与 AI 的决策路径毫无区别。
     */
    private suspend fun chooseSpeechDirection(table: WerewolfTable): WerewolfTable {
        val game = table.game
        val sheriff = game.aliveSheriffSeat ?: return table
        onProgress(
            WerewolfProgress(
                day = game.day,
                phase = Phase.DAY_DISCUSSION,
                step = 0,
                total = game.aliveSeats.size,
                seat = sheriff,
                note = "警长定发言方向",
            )
        )
        val outcome = askSpeechDirection(table, sheriff)
        // 模型偶尔会答一个今天不可选的（平安夜答死左），按警左兜底：
        // 宁可平淡也不能让死左在没有死者的日子里排出一套怪顺序
        val direction = SpeechDirection.ofLabel(outcome.value.direction)
            ?.takeIf { !it.anchoredOnDeath || game.dawnDeadSeats.isNotEmpty() }
            ?: SpeechDirection.SHERIFF_LEFT
        // 选方向是公开事件，syncPublicEvents 会照 history 里的新事件生成播报，
        // 牌桌上所有人（和观战）都能看到「X 号选了警左」。
        val next = table.copy(game = table.game.setSpeechDirection(direction)).syncPublicEvents(game)
        onTranscript(next)
        return next
    }

    /**
     * 上警报名。全员**并发**表态，互相看不到谁报了名。
     *
     * 并发是为了不让后面的座位跟风：串行的话，第 5 个人听到前 4 个都上警了，
     * 就只会做「我也上」或「那我算了」的从众判断，而这恰恰是唯一不该从众的一步。
     * 报名结果随后一次性公开——线下本来也是举手，谁都能看见。
     *
     * 这一步**不产生任何发言**。举手就是举手，信息留到竞选发言：[signUpSheriff] 只往
     * history 里记一条名单，播报说「上警的是 3、5、7 号」就完了。此前这里给每个座位
     * append 了一条「我上警。」+ 模型给的理由，12 个人各说一句，第一阶段比竞选环节还长，
     * 真正该曝信息的警上发言反倒被淹没了。
     */
    suspend fun sheriffSignup(table: WerewolfTable): WerewolfTable {
        val game = table.game
        if (game.phase != Phase.DAY_SHERIFF_SIGNUP) return table

        // 线下标准规则「先竞选、后公布死讯」：昨夜倒牌但尚未公布死讯的玩家照常参与上警报名。
        val eligible = game.sheriffEligibleSeats
        val outcomes = windowedAsync(
            eligible,
            slowLane = slowestSeat(eligible),
            onTick = { done, total, pending ->
                onProgress(
                    WerewolfProgress(
                        day = game.day,
                        phase = Phase.DAY_SHERIFF_SIGNUP,
                        step = done,
                        total = total,
                        seats = pending,
                    )
                )
            },
        ) { seat -> seat to askSheriffSignup(table, seat) }
        onProgress(WerewolfProgress(game.day, Phase.DAY_SHERIFF_SIGNUP, eligible.size, eligible.size))

        val runners = outcomes.filter { (seat, outcome) -> outcome.value.target == seat }
            .map { it.first }
            .toSet()
        val after = game.signUpSheriff(runners)
        return table.copy(game = after).syncPublicEvents(game).also { onTranscript(it) }
    }

    /**
     * 竞选发言。候选人按座位顺序各说一段，平票 PK 时也是这里，只是人少了。
     *
     * 候选人在这一句里也可以自爆（把竞选搅乱是狼队的正当打法），
     * 所以每说完一个都要检查阶段。
     */
    suspend fun sheriffSpeech(table: WerewolfTable): WerewolfTable {
        var current = table
        if (current.game.phase != Phase.DAY_SHERIFF_SPEECH) return current
        val speakers = current.game.sheriffSpeechOrder
        val pk = current.game.sheriffRound > 1
        // 续档跳过本阶段已发过言的座位（PK 会经过投票阶段再回来，key 变了会重新说）
        val pending = speakers.filterNot { current.game.hasSpoken(it) }

        pending.forEachIndexed { index, seat ->
            if (current.game.phase != Phase.DAY_SHERIFF_SPEECH) return current
            onProgress(
                WerewolfProgress(
                    day = current.game.day,
                    phase = Phase.DAY_SHERIFF_SPEECH,
                    step = speakers.indexOf(seat) + 1,
                    total = speakers.size,
                    seat = seat,
                    note = if (pk) "平票 PK" else null,
                )
            )
            val text = askSpeech(
                current,
                seat,
                task = if (pk) {
                    "你和另一位候选人平票了，现在是 PK 发言，请按本轮任务要求回应对方并争取警下选票。"
                } else {
                    "现在轮到你竞选发言，请按本轮任务要求发言。"
                },
            )
            // 同上：先记账再发言，自爆翻夜后就不会把座位记进夜间名单。
            current = current.copy(game = current.game.markSpoken(seat))
            current = current.speakAndMaybeExplode(
                seat,
                Phase.DAY_SHERIFF_SPEECH,
                text.text,
                reasoning = text.reasoning,
                usage = text.usage,
                emotion = text.emotion,
            )
            onTranscript(current)
            val speechIdx = current.transcript.indexOfLast {
                it.kind == MessageKind.SPEECH && it.seat == seat && it.isPublic
            }
            val stillInCampaign = current.game.phase == Phase.DAY_SHERIFF_SPEECH
            current = afterPublicSpeech(
                table = current,
                speechIdx = speechIdx,
                speaker = seat,
                speech = text.text,
                allowWatchExplode = stillInCampaign,
                allowGm = stillInCampaign,
            )
        }

        // 中途自爆的话阶段已经变了，这里不能再往下推进。
        // 第一轮先进退水，PK 轮直接投票（见 [WerewolfGame.beginSheriffWithdraw]）。
        return if (current.game.phase == Phase.DAY_SHERIFF_SPEECH) {
            current.copy(game = current.game.beginSheriffWithdraw())
        } else {
            current
        }
    }

    /**
     * 退水：候选人各自决定要不要放弃竞选，**并发**收集。
     *
     * 并发是因为线下就是同时举手：串行的话后面的人能听见「谁已经退了」，
     * 于是变成从众或赌气，而这恰恰是唯一不该互相影响的一步。
     *
     * 牌桌上每人留一句「我退水。」/「我不退水。」：退水是公开动作，
     * 但真正的理由（常常是「我在给队友让位」）只在 [WerewolfMessage.reasoning] 里，
     * 不进别人的上下文，也不朗读。token 记在这条消息上，汇总时才不会漏。
     */
    suspend fun sheriffWithdraw(table: WerewolfTable): WerewolfTable {
        var current = table
        if (current.game.phase != Phase.DAY_SHERIFF_WITHDRAW) return current
        val game = current.game
        val candidates = game.sheriffCandidates.sorted()
        if (candidates.isEmpty()) {
            // 理论上不会发生：进这个阶段时至少还剩两个候选。真碰上就直接去投票。
            return current.copy(game = game.copy(phase = Phase.DAY_SHERIFF_VOTE))
        }

        onProgress(
            WerewolfProgress(
                day = game.day,
                phase = Phase.DAY_SHERIFF_WITHDRAW,
                step = 0,
                total = candidates.size,
            )
        )
        val outcomes = windowedAsync(
            candidates,
            slowLane = slowestSeat(candidates),
            onTick = { done, total, pending ->
                onProgress(
                    WerewolfProgress(
                        day = game.day,
                        phase = Phase.DAY_SHERIFF_WITHDRAW,
                        step = done,
                        total = total,
                        seats = pending,
                    )
                )
            },
        ) { seat -> seat to askSheriffWithdraw(current, seat) }
        onProgress(WerewolfProgress(game.day, Phase.DAY_SHERIFF_WITHDRAW, candidates.size, candidates.size))

        outcomes.forEach { (seat, outcome) ->
            val said = if (outcome.value.withdraw) "我退水。" else "我不退水。"
            current = current.append(
                WerewolfMessage(
                    day = game.day,
                    phase = Phase.DAY_SHERIFF_WITHDRAW,
                    seat = seat,
                    kind = MessageKind.SPEECH,
                    text = said,
                    reasoning = combineReasoningWithNote(outcome.reasoning, outcome.value.note),
                    usage = outcome.usage,
                )
            )
        }
        val withdrawn = outcomes.filter { it.second.value.withdraw }.map { it.first }.toSet()
        val afterWithdraw = outcomes.fold(game.withdrawSheriff(withdrawn)) { acc, (seat, outcome) ->
            acc.withBeliefNote(seat, outcome.value.note)
        }
        return current.copy(game = afterWithdraw)
            .syncPublicEvents(game)
            .also { onTranscript(it) }
    }

    /**
     * 警下投票选警长。**首轮只有没上警的人投**，并发收集，互相看不到。
     * 平票 PK 那轮台上的人不投、台外所有存活都能投（含退水的）。
     *
     * 平票时 [WerewolfGame.castSheriffVotes] 把阶段退回竞选发言做 PK，
     * 这个循环因此只走一圈；留着 while 是为了 PK 之后再平票时能自然收尾。
     */
    suspend fun sheriffVote(table: WerewolfTable): WerewolfTable {
        var current = table
        var rounds = 0
        while (current.game.phase == Phase.DAY_SHERIFF_VOTE && rounds < WerewolfGame.SHERIFF_MAX_ROUNDS) {
            val game = current.game
            // 首轮警下投；PK 轮台上不投、其余存活（含上过警没进 PK 的）都能投。
            val voters = game.sheriffVoteVoters
            val candidates = game.sheriffCandidates

            if (voters.isEmpty()) {
                // 全员上警：没人有资格投票。引擎会直接判「没有警长」
                val after = game.castSheriffVotes(emptyMap())
                current = current.copy(game = after).syncPublicEvents(game)
                break
            }

            onProgress(
                WerewolfProgress(
                    day = game.day,
                    phase = Phase.DAY_SHERIFF_VOTE,
                    step = 0,
                    total = voters.size,
                    note = if (game.sheriffRound > 1) "PK 后重投" else null,
                )
            )
            val outcomes = windowedAsync(
                voters,
                slowLane = slowestSeat(voters),
                onTick = { done, total, pending ->
                    onProgress(
                        WerewolfProgress(
                            day = game.day,
                            phase = Phase.DAY_SHERIFF_VOTE,
                            step = done,
                            total = total,
                            seats = pending,
                            note = if (game.sheriffRound > 1) "PK 后重投" else null,
                        )
                    )
                },
            ) { seat -> seat to askSheriffVote(current, seat, candidates) }
            onProgress(WerewolfProgress(game.day, Phase.DAY_SHERIFF_VOTE, voters.size, voters.size))

            var next = current
            outcomes.forEach { (seat, outcome) ->
                val target = outcome.value.target
                next = next.append(
                    WerewolfMessage(
                        day = game.day,
                        phase = Phase.DAY_SHERIFF_VOTE,
                        seat = seat,
                        kind = MessageKind.VOTE,
                        text = (if (target == null) "我弃票。" else "我选 $target 号当警长。") + outcome.value.reason,
                        usage = outcome.usage,
                        // 警长投票是私下的：理由只有投票人自己看得到，不进别人的上下文，
                        // 别人在牌桌上也看不到。这和 INNER_REASON_HINT 里告诉模型的
                        // 「没人听见」终于对上了（放逐投票同理，也只给本人）。
                        // 观战是上帝视角，emergedVisible 对 humanSeat==null 不过滤，照样看得见。
                        audience = setOf(seat),
                        reasoning = combineReasoningWithNote(outcome.reasoning, outcome.value.note),
                    )
                )
            }
            val votes = outcomes.associate { (seat, outcome) -> seat to outcome.value.target }
            next = next.append(ballotMessage(game, Phase.DAY_SHERIFF_VOTE, votes))
            val after = outcomes.fold(game.castSheriffVotes(votes)) { acc, (seat, outcome) ->
                acc.withBeliefNote(seat, outcome.value.note)
            }
            current = next.copy(game = after).syncPublicEvents(game)
            onTranscript(current)
            rounds++
        }
        return current
    }

    // ---------------------------------------------------------------------
    // 遗言
    // ---------------------------------------------------------------------

    /**
     * 遗言。按 [WerewolfGame.pendingLastWords] 的顺序一个个说。
     *
     * 死者说话不影响任何规则状态，但有两件事必须走这条路：
     * 1. 遗言是**公开信息**，后面投票的人要听得到；
     * 2. 警长的遗言里要交警徽——那是唯一能拿到他本人意愿的时机。
     */
    suspend fun lastWords(table: WerewolfTable): WerewolfTable {
        var current = table
        if (current.game.phase != Phase.DAY_LAST_WORDS) return current

        val pending = current.game.pendingLastWords
        pending.filterNot { current.game.hasSpoken(it) }.forEach { seat ->
            if (current.game.phase != Phase.DAY_LAST_WORDS) return current
            onProgress(
                WerewolfProgress(
                    day = current.game.day,
                    phase = Phase.DAY_LAST_WORDS,
                    step = pending.indexOf(seat) + 1,
                    total = pending.size,
                    seat = seat,
                )
            )
            if (current.game.canTransferBadge(seat)) {
                val outcome = askBadge(current, seat)
                val target = outcome.value.target
                val head = if (target == null) "我把警徽撕了。" else "我把警徽交给 $target 号。"
                // 被猎人带走、自爆、或第二夜起夜里出局的警长没有遗言：他只有「处理警徽」这一个动作，
                // 多出来的 reason 不能当成他的话念出去，否则牌桌上会冒出一具尸体的长篇大论。
                val silent = current.game.isSilentBadgeTransfer(seat)
                current = current.append(
                    WerewolfMessage(
                        day = current.game.day,
                        phase = Phase.DAY_LAST_WORDS,
                        seat = seat,
                        kind = MessageKind.SPEECH,
                        text = if (silent) head else head + outcome.value.reason,
                        reasoning = outcome.reasoning,
                        usage = outcome.usage,
                    )
                )
                val before = current.game
                current = current.copy(game = before.transferBadge(seat, target)).syncPublicEvents(before)
            } else {
                val text = askSpeech(
                    current,
                    seat,
                    task = "你已经出局了，现在说遗言。用 1-3 句交代你的判断，提醒活着的人别投错。",
                )
                current = current.append(
                    WerewolfMessage(
                        day = current.game.day,
                        phase = Phase.DAY_LAST_WORDS,
                        seat = seat,
                        kind = MessageKind.SPEECH,
                        text = text.text,
                        reasoning = text.reasoning,
                        usage = text.usage,
                        emotion = text.emotion,
                    )
                )
            }
            current = current.copy(game = current.game.markSpoken(seat))
            val lastIdx = current.transcript.lastIndex
            onTranscript(current)
            current = afterPublicSpeech(
                table = current,
                speechIdx = lastIdx,
                speaker = seat,
                speech = current.transcript.getOrNull(lastIdx)?.text.orEmpty(),
                allowWatchExplode = false,
                allowGm = gmAgent != null && (!current.game.canTransferBadge(seat) || !current.game.isSilentBadgeTransfer(seat)),
            )
        }
        val beforeFinish = current.game
        val afterFinish = beforeFinish.finishLastWords()
        return current.copy(game = afterFinish).syncPublicEvents(beforeFinish)
    }

    /**
     * 白天投票。所有有投票权的玩家**并发**投票，互相看不到。
     *
     * 用的是 [WerewolfGame.votingSeats] 而不是存活座位：翻过牌的白痴还在场上说话，
     * 但票已经和他无关了。让他投一票再被引擎拒掉，只会污染上下文。
     *
     * 平票就是当天结束：本板子没有警长，没人能主持 PK，[WerewolfConfig.maxVoteRounds]
     * 默认 1，这个 while 只走一圈。循环本身留着，是为了将来有警长的板子能直接复用。
     */
    suspend fun vote(table: WerewolfTable): WerewolfTable {
        var current = table
        var rounds = 0
        while (current.game.phase == Phase.DAY_VOTE && rounds < current.game.config.maxVoteRounds) {
            val game = current.game
            // 用本轮口径：首轮人人有票；PK 轮台上的人不投、其余存活玩家都投。
            val voters = game.exileVoters
            val candidates = game.voteCandidates ?: game.votingSeats

            if (voters.isEmpty()) {
                val afterVote = game.castVotes(emptyMap())
                current = current.copy(game = afterVote).syncPublicEvents(game)
                onTranscript(current)
                break
            }

            // 分批并发，每回一票就报一次进度，并带上「这一批还没回话的人」。
            // 十二个人同时问模型，服务端要排队、本机带宽也要分，
            // 深度思考时更会互相拖到超时——分批之后总时长反而更短。
            val outcomes = windowedAsync(
                voters,
                slowLane = slowestSeat(voters),
                onTick = { done, total, pending ->
                    onProgress(
                        WerewolfProgress(
                            day = game.day,
                            phase = Phase.DAY_VOTE,
                            step = done,
                            total = total,
                            seats = pending,
                            note = if (game.voteRound > 1) "平票，重新投票" else null,
                        )
                    )
                },
            ) { seat -> seat to askVote(current, seat, candidates) }

            onProgress(
                WerewolfProgress(game.day, Phase.DAY_VOTE, voters.size, voters.size)
            )

            var next = current
            outcomes.forEach { (seat, outcome) ->
                val target = outcome.value.target
                next = next.append(
                    WerewolfMessage(
                        day = game.day,
                        phase = Phase.DAY_VOTE,
                        seat = seat,
                        kind = MessageKind.VOTE,
                        text = voteText(target, outcome.value.reason),
                        usage = outcome.usage,
                        // 投票理由是内心活动：只有投票人自己看得到。这和
                        // INNER_REASON_HINT 里告诉模型的「没人听见」终于对上了；
                        // 谁投了谁是公开的，但那由 castVotes 后的播报（票数）负责，
                        // 不靠这条原文。观战是上帝视角，emergedVisible 对
                        // humanSeat==null 不过滤，照样看得见。
                        audience = setOf(seat),
                        reasoning = combineReasoningWithNote(outcome.reasoning, outcome.value.note),
                    )
                )
            }

            val votes = outcomes.associate { (seat, outcome) -> seat to outcome.value.target }
            // 唱票卡在结算前生成：警长权重取的是**投票那一刻**的 sheriffSeat，
            // 用 afterVote 的话，投出的警长一旦出局/移交，票就按新警长算了。
            next = next.append(ballotMessage(game, Phase.DAY_VOTE, votes))
            val afterVote = outcomes.fold(game.castVotes(votes)) { acc, (seat, outcome) ->
                acc.withBeliefNote(seat, outcome.value.note)
            }
            current = next.copy(game = afterVote).syncPublicEvents(game)
            onTranscript(current)
            rounds++
        }
        return current
    }

    /**
     * 一轮投票的公开唱票卡。
     *
     * 只在白天两种投票里调用（放逐、选警长），夜间狼人下刀绝不生成——那是私有信息。
     * 消息本身公开（audience=null，全员可见），但 [MessageKind.BALLOT] 不朗读，
     * 免得把「3→5、5→5」念成一串。理由不在卡里：那是内心活动，各自看各自的。
     */
    private fun ballotMessage(
        game: WerewolfGame,
        phase: Phase,
        votes: Map<Int, Int?>,
    ): WerewolfMessage {
        val ballots = votes.entries.sortedBy { it.key }.map { Ballot(it.key, it.value) }
        val sheriffVote = phase == Phase.DAY_SHERIFF_VOTE
        // 警长投票没有 1.5 权重（那时警长还没选出来），放逐票才有。
        val tally = mutableMapOf<Int, Double>()
        votes.forEach { (voter, target) ->
            if (target != null && !sheriffVote) {
                tally.merge(target, game.voteWeight(voter) / 2.0, Double::plus)
            } else if (target != null) {
                tally.merge(target, 1.0, Double::plus)
            }
        }
        val card = BallotCard(ballots = ballots, tally = tally.toSortedMap())
        // 摘要只给没有卡片渲染的场合（日志、旧版存档）读，界面不显示这行。
        val summary = buildString {
            append("第 ").append(game.day).append(" 天 ")
            append(if (sheriffVote) "警长投票" else "投票")
            append("：")
            append(ballots.joinToString("、") { "${it.voterSeat}→${it.targetSeat ?: "弃票"}" })
        }
        return WerewolfMessage(
            day = game.day,
            phase = phase,
            seat = null,
            kind = MessageKind.BALLOT,
            text = summary,
            ballot = card,
        )
    }

    /**
     * 开枪。**只有结果公开，理由是心里话。**
     *
     * 线下猎人是「砰」一声加一句「我带走 3 号」，不会站那儿先讲一段推理再动手——
     * 枪口对着谁本身就是全部信息，把「为什么认定他是狼」说出来，等于把剩下几只狼
     * 明天的藏身处白送出去。所以：
     *
     * - 结果走 [MessageKind.SPEECH]：全场可见，会被朗读，也进别人的上下文；
     * - 理由走 [MessageKind.NIGHT_ACT] 且 `audience` 只给自己：牌桌上不念、不进别人的
     *   上下文，只有上帝视角（观战 / 复盘）摊得开。
     *
     * 顺序是「先念头、后枪响」，和夜里查验、用药一致。
     */
    suspend fun hunterShoot(table: WerewolfTable): WerewolfTable {
        val game = table.game
        if (game.phase != Phase.HUNTER_SHOOT) return table
        val hunterSeat = game.pendingHunterSeat ?: return table

        onProgress(WerewolfProgress(game.day, Phase.HUNTER_SHOOT, 1, 1, seat = hunterSeat))
        val outcome = askHunter(table, hunterSeat)
        val target = outcome.value.target
        val next = game.hunterShoot(target)
        val reason = outcome.value.reason.trim()
        return table
            .let { before ->
                if (reason.isEmpty()) {
                    before
                } else {
                    before.append(
                        WerewolfMessage(
                            day = game.day,
                            phase = Phase.HUNTER_SHOOT,
                            seat = hunterSeat,
                            kind = MessageKind.NIGHT_ACT,
                            text = reason,
                            // 只有枪手自己看得到。观战（humanSeat==null）不过滤，
                            // 复盘要开上帝视角才摊开——和投票理由同一套口径。
                            audience = setOf(hunterSeat),
                        )
                    )
                }
            }
            .append(
                WerewolfMessage(
                    day = game.day,
                    phase = Phase.HUNTER_SHOOT,
                    seat = hunterSeat,
                    kind = MessageKind.SPEECH,
                    text = if (target == null) "我不开枪。" else "我开枪带走 $target 号。",
                    usage = outcome.usage,
                    // 思考过程和这次调用记在公开那条上：它本来就不进别人的上下文
                    // （只有复盘摊得开），而按消息汇总 token 时不会因为公开视角
                    // 看不到上面那条内心而漏掉这一次调用。
                    reasoning = outcome.reasoning,
                )
            )
            .let { it.copy(game = next).syncPublicEvents(game) }
    }

    // ---------------------------------------------------------------------
    // 整局
    // ---------------------------------------------------------------------

    /**
     * 从头跑到分出胜负。
     *
     * [onUpdate] 每完成一个阶段回调一次，UI 拿它做流式展示。注意它拿到的是快照，
     * 不要在里面改状态。
     */
    suspend fun play(
        table: WerewolfTable,
        onUpdate: suspend (WerewolfTable) -> Unit = {},
    ): WerewolfTable {
        var current = table
        var steps = 0
        while (!current.game.isFinished) {
            check(steps++ < MAX_STEPS) { "编排没有收敛，停在 ${current.game.phase}" }
            // 责任链：每个阶段是一个自治节点，play() 只查表分发，不再 when 穷举。
            // 加阶段 = 加表项，不会漏掉某处 when 导致编译不过或流程卡死。
            val handler = chain[current.game.phase]
                ?: error("责任链没有 ${current.game.phase} 节点")
            current = handler(current)
            onUpdate(current)
        }
        return current
    }

    /**
     * 阶段责任链：phase → 处理节点。
     *
     * 每个节点自己处理本阶段、自己决定下一个 phase（通过规则方法推进 game.phase），
     * play() 每轮重读 phase 再查表，形成一条自治链。DAY_DISCUSSION 的「自爆后不开投票」
     * 和 NIGHT_PENDING 的三路并发都封在各自节点里，不污染分发逻辑。
     */
    internal val chain: Map<Phase, suspend (WerewolfTable) -> WerewolfTable> by lazy {
        mapOf(
            // 夜间四个入口都路由到汇聚节点：它按 transcript 判断哪几路还没做，并发跑完。
            // 责任链之外，规则函数（nightGuard/nightWolf/...）仍可被单测直接调用，行为不变。
            Phase.NIGHT_PENDING to ::nightPending,
            Phase.NIGHT_GUARD to ::nightPending,
            Phase.NIGHT_DREAM to ::nightPending,
            Phase.NIGHT_WOLF_CHAT to ::nightPending,
            Phase.NIGHT_WOLF to ::nightPending,
            Phase.NIGHT_SEER to ::nightPending,
            Phase.NIGHT_GARGOYLE to ::nightPending,
            Phase.NIGHT_POST_WOLF to ::nightPostWolf,
            Phase.NIGHT_CHARM to ::nightPostWolf,
            Phase.NIGHT_WITCH to ::nightPostWolf,
            Phase.DAWN_SETTLE to ::dawnSettle,
            Phase.DAY_SHERIFF_SIGNUP to ::sheriffSignup,
            Phase.DAY_SHERIFF_SPEECH to ::sheriffSpeech,
            Phase.DAY_SHERIFF_WITHDRAW to ::sheriffWithdraw,
            Phase.DAY_SHERIFF_VOTE to ::sheriffVote,
            Phase.DAY_DISCUSSION to ::discussionThenVote,
            Phase.DAY_VOTE to ::vote,
            Phase.DAY_LAST_WORDS to ::lastWords,
            Phase.HUNTER_SHOOT to ::hunterShoot,
        )
    }

    /** 白天讨论节点：讨论完若没自爆就进投票；自爆已把这一天翻篇，不再开投票。 */
    private suspend fun discussionThenVote(table: WerewolfTable): WerewolfTable {
        val discussed = discussion(table)
        return if (discussed.game.phase == Phase.DAY_DISCUSSION) {
            discussed.copy(game = discussed.game.beginVote())
        } else {
            discussed
        }
    }

    // ---------------------------------------------------------------------
    // 单个请求
    // ---------------------------------------------------------------------

    private suspend fun askWolf(table: WerewolfTable, seat: Int): StructuredOutcome<VoteChoice> {
        val game = table.game
        return ask(
            table = table,
            seat = seat,
            spec = WerewolfDecisions.wolfKill(game, seat),
            fallback = { WerewolfDecisions.fallbackWolfKill(game, seat, random) },
            task = "请给出你今晚想刀的目标；也可以刀队友或自己，或者填 null 空刀。",
        )
    }

    private suspend fun askSeer(table: WerewolfTable, seat: Int): StructuredOutcome<SeatChoice> {
        val game = table.game
        return ask(
            table = table,
            seat = seat,
            spec = WerewolfDecisions.seerCheck(game, seat),
            fallback = { WerewolfDecisions.fallbackSeerCheck(game, seat, random) },
            task = "请给出你今晚要查验的人。",
        )
    }

    private suspend fun askGuard(table: WerewolfTable, seat: Int): StructuredOutcome<VoteChoice> {
        val game = table.game
        return ask(
            table = table,
            seat = seat,
            spec = WerewolfDecisions.guardProtect(game, seat),
            fallback = { WerewolfDecisions.fallbackGuard(game, random) },
            task = "请给出你今晚要守护的人，不想守就填 null。",
        )
    }

    private suspend fun askDream(table: WerewolfTable, seat: Int): StructuredOutcome<VoteChoice> {
        val game = table.game
        return ask(
            table = table,
            seat = seat,
            spec = WerewolfDecisions.dreamWeaverDream(game, seat),
            fallback = { WerewolfDecisions.fallbackDream(game, random) },
            task = "请给出你今晚要梦游的人，不想梦就填 null（连续两夜梦同一人将致死）。",
        )
    }

    private suspend fun askGargoyle(table: WerewolfTable, seat: Int): StructuredOutcome<SeatChoice> {
        val game = table.game
        return ask(
            table = table,
            seat = seat,
            spec = WerewolfDecisions.gargoyleInspect(game, seat),
            fallback = { WerewolfDecisions.fallbackGargoyleInspect(game, seat, random) },
            task = "请给出你今晚要探查具体底牌的座位号。",
        )
    }

    private suspend fun askCharm(table: WerewolfTable, seat: Int): StructuredOutcome<VoteChoice> {
        val game = table.game
        return ask(
            table = table,
            seat = seat,
            spec = WerewolfDecisions.beautyCharm(game, seat),
            fallback = { WerewolfDecisions.fallbackCharm(game, random) },
            task = "请给出你今晚要魅惑的人，不能连魅或自魅，不魅填 null。",
        )
    }

    private suspend fun askWitch(table: WerewolfTable, seat: Int): StructuredOutcome<WitchChoice> {
        val game = table.game
        return ask(
            table = table,
            seat = seat,
            spec = WerewolfDecisions.witch(game, seat),
            // 不用药永远合法，所以兜底就选它。宁可这晚白过，也不能让游戏卡死。
            fallback = { WitchChoice() },
            task = "请给出你今晚的用药决定。",
        )
    }

    private suspend fun askVote(
        table: WerewolfTable,
        seat: Int,
        candidates: List<Int>,
    ): StructuredOutcome<VoteChoice> {
        val game = table.game
        // 候选里去掉自己。实测真预言家被全场踩的时候会顺着气氛把票投给自己——
        // 记录里明明白白写着「9 号投 9 号」，一票自投等于白送好人一个轮次。
        // 线下没有这种打法，干脆从候选里拿掉，模型想投也投不了。
        // 万一过滤后为空（理论上不可能，场上至少还有另一方），退回原列表保住流程。
        val withoutSelf = candidates.filter { it != seat }
        val valid = withoutSelf.ifEmpty { candidates }
        return ask(
            table = table,
            seat = seat,
            spec = WerewolfDecisions.vote(game, valid),
            fallback = { WerewolfDecisions.fallbackVote(game, seat, valid, random) },
            task = "请给出你的投票。",
        )
    }

    private suspend fun askHunter(table: WerewolfTable, seat: Int): StructuredOutcome<VoteChoice> {
        val game = table.game
        return ask(
            table = table,
            seat = seat,
            spec = WerewolfDecisions.hunterShoot(game),
            // 不开枪永远合法
            fallback = { VoteChoice(target = null) },
            task = "请决定是否开枪，以及带走谁。",
        )
    }

    private suspend fun askSheriffSignup(table: WerewolfTable, seat: Int): StructuredOutcome<VoteChoice> {
        val game = table.game
        return ask(
            table = table,
            seat = seat,
            spec = WerewolfDecisions.sheriffSignup(game, seat),
            // 不上警永远合法，也比「兜底上一个警」安全：警上的人没有警长投票权
            fallback = { VoteChoice(target = null, reason = "我先看看局势。") },
            task = "请决定要不要上警。",
        )
    }

    private suspend fun askSheriffVote(
        table: WerewolfTable,
        seat: Int,
        candidates: List<Int>,
    ): StructuredOutcome<VoteChoice> {
        val game = table.game
        return ask(
            table = table,
            seat = seat,
            spec = WerewolfDecisions.sheriffVote(game, candidates),
            fallback = { WerewolfDecisions.fallbackVote(game, seat, candidates, random) },
            task = "请投出你的警长票。",
        )
    }

    /** 退水。兜底不退：想不清楚不该被当成让位。 */
    private suspend fun askSheriffWithdraw(
        table: WerewolfTable,
        seat: Int,
    ): StructuredOutcome<WithdrawChoice> {
        val game = table.game
        return ask(
            table = table,
            seat = seat,
            spec = WerewolfDecisions.withdraw(game, seat),
            fallback = { WithdrawChoice(withdraw = false, reason = "我还想再争一下。") },
            task = "请决定要不要退水。",
        )
    }

    private suspend fun askBadge(table: WerewolfTable, seat: Int): StructuredOutcome<VoteChoice> {
        val game = table.game
        val silent = game.isSilentBadgeTransfer(seat)
        return ask(
            table = table,
            seat = seat,
            spec = WerewolfDecisions.badgeTransfer(game, seat, free = promptStyle == WerewolfPromptStyle.FREE),
            // 兜底撕掉警徽，而不是随便找个人接手：交错的代价比没有警长大得多；reason 留空避免兜底台词露馅
            fallback = { VoteChoice(target = null, reason = "") },
            task = if (silent) {
                "按规则你本轮没有遗言，请直接决定警徽交给谁或撕掉。"
            } else {
                "请在遗言里交代警徽交给谁。"
            },
        )
    }

    /** 警长选发言顺序。兜底警左（老规则），宁可平淡也不赌。 */
    private suspend fun askSpeechDirection(
        table: WerewolfTable,
        seat: Int,
    ): StructuredOutcome<DirectionChoice> {
        val game = table.game
        return ask(
            table = table,
            seat = seat,
            spec = WerewolfDecisions.speechDirection(game, seat, free = promptStyle == WerewolfPromptStyle.FREE),
            fallback = { DirectionChoice(reason = "就按常规顺序来。") },
            task = "请决定今天白天的发言顺序。",
        )
    }

    /**
     * 自由发言走**流式** chat，不需要 JSON。狼人商议也走这条路。
     *
     * 为什么只有这里流式：[decide] 拿回来的是一段 JSON，它的价值全在解析完的那个对象上，
     * 中间态既不能显示也不能用；而发言就是最终产物本身，边生成边显示对用户才是「有人在说话」。
     *
     * [onLive] 推的是**累计**后的当前文本，不是增量：界面只做整体替换，
     * 不需要自己维护拼接状态——一旦中途重连或重试，增量拼接会出现重复的半句。
     *
     * 无论正常说完、报错还是被取消，`finally` 都会把「正在说话」收回。
     * 用 [NonCancellable] 是因为取消时调用挂起函数会立刻再抛一次，
     * 那样牌桌上会永久留着半句话和闪烁的光标。
     */
    private suspend fun askSpeech(
        table: WerewolfTable,
        seat: Int,
        task: String = "现在轮到你发言。",
    ): SpeechResult {
        val agent = agentOf(seat)
        val game = table.game
        // 与 ask 同理：把这一步所属阶段交给人类座位，页面按它出输入区（并发时 game.phase 不可靠）
        if (agent.ai is HumanSeatAI) { agent.ai.currentPhase = game.phase.name; agent.ai.currentExplodeWatch = false }
        val messages = listOf(ChatMessage.user(context(table, seat, task)))
        val system = WerewolfPrompt.systemPrompt(
            game, seat, agent.persona, customPrompt,
            limit = pacing.currentLimit, style = promptStyle, speechLength = speechLength,
            playStyle = agent.playStyle,
            // 原文只喂今天 + 昨天，跨天的「谁跳过预言家、谁话和票对不上」全靠台账。
            ledger = PublicLedger.of(table),
            // 本轮发言顺序与进度。模型看不到编排层的排队表，
            // 不给就会把还没开口的人当成已经表过态。
            roundBoard = RoundBoard.of(table.game, seat),
            webSearch = webSearchFor(agent),
            includeEmotionTag = agent.ai !is HumanSeatAI,
        )
        // 如果所在并发批（如多人投票/上警）已经被玩家「催过」一次，排队候补进来的座位直接跳过慢思考，
        // 避免点完一次催促后，下一批排队座位又各自陷入几十秒慢思考。
        val batchAnchor = currentCoroutineContext()[NudgeBatchAnchor]?.epoch
        val batchAlreadyNudged = batchAnchor != null && pacing.nudgeEpoch.value > batchAnchor
        val thinking = pacing.thinkingAllowed(seat, agent.thinkingEnabled) && !batchAlreadyNudged
        val content = StringBuilder()
        val reasoning = StringBuilder()
        // 输入用量预先算好：system prompt 很长，没必要每 80ms 重算一遍。
        val estimatedInput = TokenCounter.estimateInput(messages, system)
        var usage = TokenUsage.EMPTY
        /** 服务端没回 usage 时给个估算值，气泡上会标「约」。 */
        fun currentUsage(): TokenUsage = if (usage.total > 0) usage else TokenUsage(
            input = estimatedInput,
            output = TokenCounter.estimate(content.toString()) +
                TokenCounter.estimate(reasoning.toString()),
            estimated = true,
        )
        var lastPush = 0L
        // 与 [ask] 共用同一把思考气泡锁：波次 1 夜间并发时，狼人夜聊 [askSpeech] 会与预言家/守卫等
        // 并发决策 [ask] 同时跑；不抢锁就直接推 onLive 会导致气泡在狼人和神职之间来回跳动并互相清零。
        var holdsBubble = false
        // 底层超时降级（关思考重试）是正常返回的，外层看不到异常。
        // 靠 delta 带出来的标志记一笔，好在下面对这个座位关思考。
        var degradedByTimeout = false
        // 模型输出退化（同一字符/短串刷屏）：掐断流后留着这半句，不当成故障。
        var cutByDegeneration = false
        // 思考阶段陷入复读/原地打转：掐断流后带着已想内容关思考直接收尾。
        var cutReasoningByDegeneration = false
        // 玩家点了「催一下」：掐断当前思考，带着已想内容关思考直接收尾。
        var nudged = false
        val started = System.currentTimeMillis()
        val lastProgressAt = AtomicLong(started)
        val isHuman = agent.ai is HumanSeatAI
        val startNudge = pacing.nudgeEpoch.value

        suspend fun consume() {
            agent.ai.chatStream(
                messages = messages,
                model = agent.model,
                systemPrompt = system,
                enableThinking = thinking,
                // 搜索式的「查」主要发生在发言这一步：检索完再说出口，
                // 观感上才是「它去查了资料再发言」，而不是「它先瞎说再补证据」。
                webSearch = webSearchFor(agent),
            ).takeWhile { delta ->
                if (delta.timeoutDegraded) degradedByTimeout = true
                if (delta.content.isEmpty() && delta.reasoning.isEmpty()) return@takeWhile true
                lastProgressAt.set(System.currentTimeMillis())
                content.append(delta.content)
                reasoning.append(delta.reasoning)
                // 退化检测放在推送之前：命中就把正文截到退化起点，并掐断上游。
                // 用 takeWhile 而不是在 collect 里 return，是为了真把 SSE 流关掉，
                // 不然模型还在后台一直吐，既烧 token 也拖着这一轮不结束。
                val cut = SpeechDegeneration.cutIndex(content)
                if (cut != null) {
                    content.setLength(cut)
                    cutByDegeneration = true
                    return@takeWhile false
                }
                // 还没开始吐正文（仍在思考）：思考陷入复读/原地打转就直接掐断流，
                // 下面带着已想出的内容关思考收尾——防止不限时档位下死循环思考十几分钟。
                // 正文已经开始吐了则只截断复盘里的思考，不打断正常发言。
                if (content.isEmpty()) {
                    val reasoningCut = SpeechDegeneration.cutReasoningIndex(reasoning)
                    if (reasoningCut != null) {
                        reasoning.setLength(reasoningCut)
                        cutReasoningByDegeneration = true
                        return@takeWhile false
                    }
                } else {
                    SpeechDegeneration.cutIndex(reasoning)?.let { reasoning.setLength(it) }
                }
                true
            }.collect { delta ->
                delta.usage?.let { usage = it }
                // 空 delta 只用来带超时降级/用量标志，没内容可推，别刷界面。
                if (delta.content.isEmpty() && delta.reasoning.isEmpty()) return@collect
                if (!holdsBubble) holdsBubble = claimThinking(seat)
                if (holdsBubble) {
                    val now = System.currentTimeMillis()
                    if (lastPush == 0L || now - lastPush >= streamIntervalMs) {
                        lastPush = now
                        val parsedLive = EmotionTagParser.parse(content.toString(), isStreaming = true)
                        onLive(
                            WerewolfLive(
                                seat = seat,
                                phase = game.phase,
                                text = parsedLive.visibleText,
                                reasoning = reasoning.toString(),
                                isDecision = false,
                                usage = currentUsage(),
                                emotion = parsedLive.emotion?.key,
                            )
                        )
                    }
                }
            }
        }

        // 时限分两段，口径和界面一致：**气泡里是思考、发言列表里是发言**。
        // - 思考段：正文一个字都还没吐出来，受思考时限（决策档）管——
        //   想太久就掐，多等一分钟换来的往往不是更好的话，是更犹豫的话。
        // - 发言段：正文开始往外流。正常一段话几十秒就吐完，档位给的是宽松的安全上限，
        //   防的是「把思考写进正文」的模型让看门狗误判成已在发言、思考从此没了上限
        //   （内联 <think> 已在传输层拆成思维链，这里兜的是不带标签的）。
        // 超时不抛异常——说话说到一半被打断，把已经说出去的那半句留下就行，牌桌能继续。
        val thinkingMs = pacing.limitMs(TurnKind.DECISION)
        val speechMs = pacing.limitMs(TurnKind.SPEECH)
        val bounded = (thinkingMs > 0 || speechMs > 0) && !isHuman
        var timedOut = false
        // 真正掐下去的那一段的上限：思考段超时和发言段超时，提示里报的秒数不一样
        var timedOutLimitMs = 0L
        // 正文第一次吐字的时刻。> 0 表示已经进入发言段。
        var speechStartedAt = 0L

        try {
            if (isHuman) {
                consume()
            } else {
                // withTimeout 表达不了「跑着跑着换一个 deadline」（吐字的时刻因模型而异），
                // 同时还要监控流式有效增量静默卡死，并在「不限」档位下响应玩家的「催一下」广播。
                coroutineScope {
                    val worker = launch { consume() }
                    val nudgeWatcher = launch {
                        pacing.nudgeEpoch.first { it > startNudge }
                        nudged = true
                        worker.cancel()
                    }
                    try {
                        while (worker.isActive) {
                            if (speechStartedAt == 0L && content.isNotEmpty()) {
                                speechStartedAt = System.currentTimeMillis()
                            }
                            val now = System.currentTimeMillis()
                            val segmentMs = if (bounded) {
                                if (speechStartedAt > 0L) speechMs else thinkingMs
                            } else {
                                0L
                            }
                            val segmentRemaining = if (segmentMs > 0L) {
                                (if (speechStartedAt > 0L) speechStartedAt else started) + segmentMs - now
                            } else {
                                0L
                            }
                            val startedOutput = content.isNotEmpty() || reasoning.isNotEmpty()
                            val stallMs = pacing.streamStallMs(startedOutput = startedOutput, bounded = bounded)
                            val stallRemaining = if (stallMs > 0L) lastProgressAt.get() + stallMs - now else 0L
                            when (
                                val step = resolveWatchWait(
                                    segmentRemainingMs = segmentRemaining,
                                    segmentLimitMs = segmentMs,
                                    stallRemainingMs = stallRemaining,
                                    stallLimitMs = stallMs,
                                    pollMs = SEGMENT_POLL_MS,
                                )
                            ) {
                                is WatchWait.Timeout -> {
                                    timedOut = true
                                    timedOutLimitMs = step.limitMs
                                    worker.cancel()
                                    break
                                }
                                is WatchWait.Sleep -> {
                                    if (withTimeoutOrNull(step.ms) { worker.join() } != null) break
                                }
                                WatchWait.Infinite -> {
                                    worker.join()
                                    break
                                }
                            }
                        }
                    } finally {
                        nudgeWatcher.cancel()
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            // 和 [ask] 同一条规矩：外层还活着说明是这次时限到了；
            // 外层已经取消（退出、暂停、换局）就照常抛
            if (!currentCoroutineContext().isActive) throw cancelled
            if (!timedOut && !nudged) throw cancelled
            if (!nudged && timedOutLimitMs == 0L) {
                timedOutLimitMs = if (speechStartedAt > 0L) speechMs else thinkingMs
            }
        } catch (error: Throwable) {
            // **超时**一律不当故障处理：说了一半留半句，一个字没说就当它这一轮没说话。
            // 抛出去等于整局停在「模型响应超时」上，续档还会重放同一阶段、撞同一个超时，
            // 用户看到的是「这局再也打不下去了」。半句话不好听，但牌桌能往前走。
            //
            // 只对超时这么办：连接被重置、鉴权失败这类是「链路真的坏了」，
            // 必须让编排层把错误显示出来，别伪装成一局正常但奇怪的发言。
            if (!error.isTimeoutLike()) {
                recordFailedActor(seat, game.playerAt(seat).name, agent)
                throw error
            }
            // 流式吐了一半才超时：底层抛上来的超时同样要关思考，
            // 只是这半句还得留着（下面的 raw 分支用 content），不能当整体超时丢掉。
            degradedByTimeout = true
            //
            // 正文一个字都没吐就超时（还在思考就被掐）：按「这一轮它没说话」处理，
            // 落一句空话兜底，牌局继续往下走。
            //
            // 这一支是**不限时限**档位下唯一的超时出口：那个档位没有看门狗
            // （思考段和发言段的时限都是 0，bounded 为 false），超时只来自传输层，
            // 走的就是这里。而同一份超时在「标准」档位下由看门狗掐，走的是
            // timedOut 那条路——落一句空话、牌局继续。
            //
            // 同一份超时，两个档位两种结果（一个跳过这一句、一个整局停住），
            // 差别只在「有没有看门狗」，这是漏判，不是设计。
            if (content.isEmpty()) {
                timedOut = true
                // 传输层超时没有「档位」这一说，如实报等到的时长
                timedOutLimitMs = System.currentTimeMillis() - started
            }
        } finally {
            clearLiveAndRelease(seat, holdsBubble)
        }

        val elapsed = System.currentTimeMillis() - started
        if (timedOut || degradedByTimeout) {
            val disabled = pacing.recordTimeout(seat, elapsed, TurnKind.SPEECH, night = game.phase.isNight)
            onTimedOut(
                TurnTimeout(
                    seat = seat,
                    kind = TurnKind.SPEECH,
                    limitMs = timedOutLimitMs,
                    elapsedMs = elapsed,
                    phase = game.phase,
                    thinkingDisabled = disabled,
                )
            )
        } else {
            pacing.record(seat, elapsed, TurnKind.SPEECH, timedOut = false, night = game.phase.isNight)
        }

        // 思考被掐（玩家催了 / 思考复读 / 带着思考超时）且正文还没吐字：
        // 不直接扔掉前面的思考，带上已想内容关掉思考收尾，几秒拿到真正的发言。
        // 完全没吐过任何思考（链路真挂住 / 还没首字响应）跳过收尾，避免对着死连接再等一轮。
        val concluded = if (
            content.isEmpty() && !isHuman && reasoning.isNotBlank() &&
            (nudged || cutReasoningByDegeneration || timedOut)
        ) {
            concludeSpeech(agent, messages, system, reasoning.toString(), nudged = nudged)?.let { reply ->
                usage = usage.plus(reply.usage)
                reply.text
            }
        } else {
            null
        }

        // 流式一个片段都没收到（厂商没实现 SSE，或者返回了空流）时补一次普通请求。
        // 不补的话这句话会变成空白，后面所有人都会看到「3 号：」后面什么都没有。
        //
        // 但**超时的不补**：再打一次只会把等待翻倍，而且多半还会超时。
        // 这时给一句能接得上的话，比留个空白或者让整局报错都好。
        val raw = when {
            content.isNotEmpty() -> content.toString()
            !concluded.isNullOrBlank() -> concluded
            // 整段都是刷屏、被截成空，或收尾仍失败：直接兜底。
            timedOut || nudged || cutByDegeneration || cutReasoningByDegeneration -> SILENT_SPEECH
            // 这一补发在看门狗之外：关掉思考、并按思考时限兜住，免得在这里再死等一个传输层超时。
            else -> {
                val retry: suspend () -> String = {
                    try {
                        agent.ai.chat(
                            messages = messages,
                            model = agent.model,
                            systemPrompt = system,
                            enableThinking = false,
                            webSearch = webSearchFor(agent),
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Throwable) {
                        recordFailedActor(seat, game.playerAt(seat).name, agent)
                        throw error
                    }
                }
                if (bounded && thinkingMs > 0) withTimeoutOrNull(thinkingMs) { retry() } ?: SILENT_SPEECH
                else retry()
            }
        }
        val parsedFinal = EmotionTagParser.parse(raw, isStreaming = false)
        return SpeechResult(
            text = sanitize(parsedFinal.visibleText, seat, game.playerAt(seat).name),
            // 思考过程只留给复盘：对局里不显示，但存进 transcript，
            // 局结束后「他当时是怎么想的」是复盘最有意思的部分之一
            reasoning = reasoning.toString().trim(),
            usage = currentUsage(),
            emotion = parsedFinal.emotion?.key,
        )
    }

    /** 一句流式发言的成品。思考过程跟正文一起回来，各走各的去处。 */
    private data class SpeechResult(
        val text: String,
        val reasoning: String,
        /** 这次发言的 token 用量；服务端不回 usage 时是带「约」的估算值。 */
        val usage: TokenUsage,
        /** 解析出的表情语义键，已从正文剥离。 */
        val emotion: String? = null,
    )

    /**
     * 一次结构化决策（投票、查验、用药、狼刀……）。
     *
     * **开了深度思考的座位会边想边推给界面**：这类请求拿回来的是一段 JSON，其中间态
     * 既不能显示也不能用，但模型在写 JSON 之前的那段推理，恰恰是「他为什么这么打」。
     * 关着深度思考时仍然走一次性请求——没有思维链可显示，多开一条流只是多一处风险。
     *
     * 和 [askSpeech] 一样，不管成功、失败还是被取消，`finally` 都会把「正在思考」收回；
     * 取消时用 [NonCancellable]，否则牌桌上会永久留着一个飘在半空的思考框。
     *
     * @param thinkingOverride 只对**这一次**调用生效的深度思考开关。
     *   传 null 按座位设置走（角色属性 + 本局被超时关掉的记录）。用在那些
     *   「答案只有两三个分支、想久了也是白想」的单轮判断上——自爆判断就是如此，
     *   它连 [ask] 都不走，直接用 `decide(enableThinking = false)`。
     */
    private suspend fun <T> ask(
        table: WerewolfTable,
        seat: Int,
        spec: StructuredSpec<T>,
        fallback: () -> T,
        task: String,
        thinkingOverride: Boolean? = null,
    ): StructuredOutcome<T> {
        val agent = agentOf(seat)
        val phase = table.game.phase
        // 三路并发时 UI 的 table.phase 会被别的路刷掉；人类回合的面板必须按这一步
        // 真正所属的阶段出，所以把 phase 直接交给 HumanSeatAI 塞进 HumanTurn。
        if (agent.ai is HumanSeatAI) { agent.ai.currentPhase = phase.name; agent.ai.currentExplodeWatch = false }
        // 深度思考是「角色属性 + 本局运行状态」相与：超时被关掉的座位，
        // 这一局剩下的步骤都按关着走，直到玩家在设置面板里手动打开。
        // 单轮覆盖排在最前面：它是一次性的，不写回任何状态。
        val batchAnchor = currentCoroutineContext()[NudgeBatchAnchor]?.epoch
        val batchAlreadyNudged = batchAnchor != null && pacing.nudgeEpoch.value > batchAnchor
        val thinking = (thinkingOverride ?: pacing.thinkingAllowed(seat, agent.thinkingEnabled)) && !batchAlreadyNudged
        var lastPush = 0L
        // 抢到思考框才推：并发阶段好几个人同时在响，见 [thinkingOwner]
        var holdsBubble = false
        // 节流和发言同源：模型一秒能吐几十段，每段都刷一次界面只会让气泡抖
        val pushReasoning: (suspend (String) -> Unit)? = if (thinking) {
            { reasoning ->
                if (!holdsBubble) holdsBubble = claimThinking(seat)
                if (holdsBubble) {
                    val now = System.currentTimeMillis()
                    if (lastPush == 0L || now - lastPush >= streamIntervalMs) {
                        lastPush = now
                        onLive(
                            WerewolfLive(
                                seat = seat,
                                phase = phase,
                                reasoning = reasoning,
                                isDecision = true,
                                // 决策的 usage 要等请求收完才知道，思考中先按已生成的
                                // 思维链给个估算量级，落地后由 transcript 里的真值覆盖。
                                usage = TokenUsage(
                                    output = TokenCounter.estimate(reasoning),
                                    estimated = true,
                                ),
                            )
                        )
                    }
                }
            }
        } else {
            null
        }

        // 时限是**这一局**的节奏控制，和传输层那 8 分钟不是一回事：
        // 它管的是「想太久等于白想」，超时之后按兜底动作往下走，牌局不中断。
        // 人类座位不受限——他要想多久是他自己的事。
        val isHuman = agent.ai is HumanSeatAI
        val limitMs = pacing.limitMs(TurnKind.DECISION)
        val bounded = limitMs > 0 && !isHuman
        val startNudge = pacing.nudgeEpoch.value
        val started = System.currentTimeMillis()
        val messages = listOf(ChatMessage.user(context(table, seat, task)))
        val system = WerewolfPrompt.systemPrompt(
            table.game, seat, agent.persona, customPrompt,
            limit = pacing.currentLimit, style = promptStyle, speechLength = speechLength,
            playStyle = agent.playStyle,
            // 按阶段拆包：夜里没有发言可读，整块读人框架都不给；
            // 白天投票类决策只需要「投谁/怎么核对」的核心判据，
            // 那些「怎么从发言读身份」的细条在发言早已说完时用不上——砍掉省几千字。
            includeReading = !phase.isNight,
            readingScope = if (phase.isNight) {
                ReadingTells.Scope.ALL // 夜间 includeReading=false，scope 不影响
            } else if (phase == Phase.DAY_VOTE || phase == Phase.DAY_SHERIFF_VOTE ||
                phase == Phase.DAY_LAST_WORDS || phase == Phase.HUNTER_SHOOT
            ) {
                ReadingTells.Scope.VOTE
            } else {
                ReadingTells.Scope.ALL
            },
            webSearch = webSearchFor(agent),
            ledger = PublicLedger.of(table),
            roundBoard = RoundBoard.of(table.game, seat),
        )
        var timedOut = false
        var timedOutLimitMs = limitMs
        var nudged = false
        var reasoningDegenerated = false
        var latestReasoning = ""
        val hasStreamOutput = java.util.concurrent.atomic.AtomicBoolean(false)
        val lastProgressAt = AtomicLong(started)

        val outcome = try {
            suspend fun call(onReasoningCb: (suspend (String) -> Unit)?): StructuredOutcome<T> =
                agent.ai.decide(
                    messages = messages,
                    model = agent.model,
                    spec = spec,
                    fallback = fallback,
                    systemPrompt = system,
                    enableThinking = thinking,
                    onReasoning = onReasoningCb,
                    webSearch = webSearchFor(agent),
                    onProgress = {
                        hasStreamOutput.set(true)
                        lastProgressAt.set(System.currentTimeMillis())
                    },
                )

            if (isHuman) {
                call(pushReasoning)
            } else {
                var result: StructuredOutcome<T>? = null
                coroutineScope {
                    lateinit var worker: Job
                    val onReasoningWrapped: (suspend (String) -> Unit)? = if (thinking) {
                        { reasoning ->
                            hasStreamOutput.set(true)
                            lastProgressAt.set(System.currentTimeMillis())
                            val cut = SpeechDegeneration.cutReasoningIndex(reasoning)
                            if (cut != null) {
                                latestReasoning = reasoning.substring(0, cut).trimEnd()
                                reasoningDegenerated = true
                                worker.cancel()
                            } else {
                                latestReasoning = reasoning
                                pushReasoning?.invoke(reasoning)
                            }
                        }
                    } else {
                        null
                    }
                    worker = launch {
                        result = call(onReasoningWrapped)
                    }
                    val nudgeWatcher = launch {
                        pacing.nudgeEpoch.first { it > startNudge }
                        nudged = true
                        worker.cancel()
                    }
                    try {
                        while (worker.isActive) {
                            val now = System.currentTimeMillis()
                            val segmentMs = if (bounded) limitMs else 0L
                            val segmentRemaining = if (segmentMs > 0L) started + segmentMs - now else 0L
                            val stallMs = if (thinking) {
                                pacing.streamStallMs(
                                    startedOutput = hasStreamOutput.get() || latestReasoning.isNotEmpty(),
                                    bounded = bounded,
                                )
                            } else {
                                0L
                            }
                            val stallRemaining = if (stallMs > 0L) lastProgressAt.get() + stallMs - now else 0L
                            when (
                                val step = resolveWatchWait(
                                    segmentRemainingMs = segmentRemaining,
                                    segmentLimitMs = segmentMs,
                                    stallRemainingMs = stallRemaining,
                                    stallLimitMs = stallMs,
                                    pollMs = SEGMENT_POLL_MS,
                                )
                            ) {
                                is WatchWait.Timeout -> {
                                    timedOut = true
                                    timedOutLimitMs = step.limitMs
                                    worker.cancel()
                                    break
                                }
                                is WatchWait.Sleep -> {
                                    if (withTimeoutOrNull(step.ms) { worker.join() } != null) break
                                }
                                WatchWait.Infinite -> {
                                    worker.join()
                                    break
                                }
                            }
                        }
                    } finally {
                        nudgeWatcher.cancel()
                    }
                }
                result
            }
        } catch (cancelled: CancellationException) {
            // 这里会收到两种取消，必须分清：
            // - 内层时限/催一下/思考复读取消了 worker → 外层 context 还是活的；
            // - 用户退出 / 暂停 / 换局 → 外层已经 inactive，照常往上抛，别伪装成超时。
            if (!currentCoroutineContext().isActive) throw cancelled
            if (!timedOut && !nudged && !reasoningDegenerated) throw cancelled
            null
        } catch (error: Throwable) {
            recordFailedActor(seat, table.game.playerAt(seat).name, agent)
            throw error
        } finally {
            clearLiveAndRelease(seat, holdsBubble)
        }

        val elapsed = System.currentTimeMillis() - started
        // 两种超时都要关思考：
        // - timedOut：外层时限或流式静默看门狗掐断了请求；
        // - outcome.timedOut：decide 内部超时后降级重试/兜底，正常返回了结果。
        // 玩家主动「催一下」或思考复读不算超时，不因此永久关掉该座位思考。
        if (timedOut || outcome?.timedOut == true) {
            val disabled = pacing.recordTimeout(seat, elapsed, TurnKind.DECISION, night = phase.isNight)
            onTimedOut(
                TurnTimeout(
                    seat = seat,
                    kind = TurnKind.DECISION,
                    limitMs = timedOutLimitMs,
                    elapsedMs = elapsed,
                    phase = phase,
                    thinkingDisabled = disabled,
                )
            )
        } else {
            pacing.record(seat, elapsed, TurnKind.DECISION, timedOut = false, night = phase.isNight)
        }

        if (outcome != null) return outcome

        // 思考被掐（玩家催了 / 思考复读 / 带着思考超时）：带上已想内容关思考收尾，
        // 尽量拿到真实决定而不是直接随机兜底。完全没吐思考（链路卡死或本就关着思考）直接兜底，不拖死连接。
        if (!isHuman && latestReasoning.isNotBlank() && (nudged || reasoningDegenerated || timedOut)) {
            val concluded = concludeDecision(
                agent = agent,
                messages = messages,
                system = system,
                spec = spec,
                fallback = fallback,
                accumulatedReasoning = latestReasoning,
                timedOut = timedOut,
                nudged = nudged,
            )
            if (concluded != null) return concluded
        }

        return StructuredOutcome(
            value = fallback(),
            attempts = 0,
            usedFallback = true,
            lastError = when {
                nudged -> "已催促收尾，使用兜底"
                reasoningDegenerated -> "思考复读已截断，使用兜底"
                else -> "超出思考时限"
            },
            reasoning = latestReasoning,
            timedOut = timedOut,
        )
    }

    /**
     * 思考被掐后「说结论」（发言版）：把已想出的内容节选带回去，关掉深度思考要求立刻发言。
     * 任何非取消异常或超限都返回 null，由上层退回兜底空话，绝不拖死牌桌。
     */
    private suspend fun concludeSpeech(
        agent: SeatAgent,
        messages: List<ChatMessage>,
        system: String,
        accumulatedReasoning: String,
        nudged: Boolean = false,
    ): com.core.ai.model.ChatReply? {
        val concludeMessages = buildConcludeMessages(
            messages = messages,
            accumulatedReasoning = accumulatedReasoning,
            directive = "思考时间到此为止，不要再继续分析或纠结，请立刻直接说出你的最终发言。",
        )
        return runConcludeWithNudgeWatch(nudged = nudged) {
            agent.ai.chatWithUsage(
                messages = concludeMessages,
                model = agent.model,
                systemPrompt = system,
                enableThinking = false,
                jsonMode = false,
                webSearch = false,
            )
        }
    }

    /**
     * 思考被掐后「说结论」（决策版）：带着已想内容关思考、单次请求直接要 JSON 决定。
     */
    private suspend fun <T> concludeDecision(
        agent: SeatAgent,
        messages: List<ChatMessage>,
        system: String,
        spec: StructuredSpec<T>,
        fallback: () -> T,
        accumulatedReasoning: String,
        timedOut: Boolean,
        nudged: Boolean = false,
    ): StructuredOutcome<T>? {
        val concludeMessages = buildConcludeMessages(
            messages = messages,
            accumulatedReasoning = accumulatedReasoning,
            directive = "思考到此为止，不要再继续分析，请立刻直接输出符合要求的 JSON 决定。",
        )
        return runConcludeWithNudgeWatch(nudged = nudged) {
            agent.ai.decide(
                messages = concludeMessages,
                model = agent.model,
                spec = spec,
                fallback = fallback,
                systemPrompt = system,
                enableThinking = false,
                maxAttempts = 2,
                onReasoning = null,
                webSearch = false,
            )
        }?.let { res ->
            res.copy(
                reasoning = res.reasoning.ifBlank { accumulatedReasoning },
                timedOut = timedOut || res.timedOut,
            )
        }
    }

    /**
     * 执行收尾请求：玩家主动「催一下」进来的用更短时限，且若在收尾期间再次点击「催一下」
     * 立刻打断收尾转入兜底，杜绝连点「催一下」却还要傻等 25 秒的卡顿感。
     */
    private suspend fun <T> runConcludeWithNudgeWatch(
        nudged: Boolean,
        block: suspend () -> T,
    ): T? {
        val timeoutMs = pacing.overrideConcludeMs
            ?: if (nudged) NUDGE_CONCLUDE_TIMEOUT_MS else CONCLUDE_TIMEOUT_MS
        val startNudge = pacing.nudgeEpoch.value
        return try {
            coroutineScope {
                var abortedByRenudge = false
                val worker = async { block() }
                val watcher = launch {
                    pacing.nudgeEpoch.first { it > startNudge }
                    abortedByRenudge = true
                    worker.cancel()
                }
                try {
                    withTimeoutOrNull(timeoutMs) { worker.await() }
                } catch (cancelled: CancellationException) {
                    if (!currentCoroutineContext().isActive) throw cancelled
                    if (abortedByRenudge) null else throw cancelled
                } finally {
                    watcher.cancel()
                }
            }
        } catch (cancelled: CancellationException) {
            if (!currentCoroutineContext().isActive) throw cancelled
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun buildConcludeMessages(
        messages: List<ChatMessage>,
        accumulatedReasoning: String,
        directive: String,
    ): List<ChatMessage> = buildList {
        addAll(messages)
        val tail = accumulatedReasoning.trim().takeLast(CONCLUDE_REASONING_CHARS)
        // 保持 user → assistant → user 角色交替，避免部分严格校验对话交替的网关直接拒答
        if (tail.isNotEmpty() && messages.lastOrNull()?.role != ChatMessage.ASSISTANT) {
            add(ChatMessage.assistant(tail))
        }
        add(ChatMessage.user(directive))
    }

    // ---------------------------------------------------------------------
    // 辅助
    // ---------------------------------------------------------------------

    private fun agentOf(seat: Int): SeatAgent =
        agents[seat] ?: throw IllegalStateException("$seat 号没有配置模型，无法行动")

    /**
     * 最近一次抛出致命异常的座位与好友/模型标识（例如 `7 号 小恬（硅基流动 · zai-org/GLM-5.3-Flash）`）。
     *
     * 不在引擎里改写异常类型（保留原始 `IOException` 等供调用方和单测识别），
     * 而是把「谁出的错」记在这里，由 [WerewolfController] 拼到牌桌红条上。
     */
    @Volatile
    internal var lastFailedActor: String? = null
        private set

    private fun recordFailedActor(seat: Int, friendName: String, agent: SeatAgent) {
        val cleanModel = com.core.repository.settings.CustomGroupCodec.rawModelId(agent.model)
        val modelTag = listOf(agent.ai.brandName.trim(), cleanModel.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" · ")
        lastFailedActor = if (modelTag.isNotEmpty()) {
            "${seat} 号 $friendName（$modelTag）"
        } else {
            "${seat} 号 $friendName"
        }
    }

    /**
     * 这一步要不要真的联网检索。
     *
     * 两个条件缺一不可：玩家选了**搜索式**，并且这个座位的厂商**支持**在对话接口里搜索。
     * 第二个条件是硬的——DeepSeek、Kimi 的对话接口没有内置搜索，传上去的开关会被忽略，
     * 模型却会因为提示词里写着「你可以联网查」而把记忆当成查证结果，比不搜更糟。
     *
     * 只给发言和决策，**不给自爆判断**：那一步是几百 token 的是非题，
     * 加一次检索只换来几十秒延迟，判断标准还是它自己写死的那两条。
     */
    private fun webSearchFor(agent: SeatAgent): Boolean =
        promptStyle == WerewolfPromptStyle.SEARCH && agent.ai.supportsWebSearch

    /**
     * 拼本次请求的 user 消息：当天进程 + 交付给模型的任务。
     *
     * 只取当天的消息，因为跨天的信息已经写进 system 的公开播报了。
     * 顺序是**先把投票压成票型，再按字数裁剪**（见 [renderDay] / [recentlySaid]）——
     * 反过来先裁再压，预算就被一堆「我投 3 号。因为……」提前吃掉了，
     * 当天最早的那几句发言会在压缩之前就已经被丢掉。
     */
    private fun context(table: WerewolfTable, seat: Int, task: String): String = buildString {
        // 白天只喂公开消息。夜聊原文是「只有狼醒着时说的话」，而模型分不清
        // 「我记得」和「我能说」——把原文摆在它面前，它就会在白天复述，实测出现过
        // 「昨夜四狼一致刀 4 号」这种当众自曝。狼白天真正需要的东西（队友名单、
        // 昨晚刀了谁）在 system 的私有简报里，不依赖这段原文。
        val daytime = !table.game.phase.isNight
        val game = table.game
        // 保留昨天。只看当天的话，到第 4 天模型完全不知道前几天谁说过什么，
        // 只能从上帝播报里反推，实测出现过「6 号昨天投票给 3 号很可疑」这种幻觉——
        // 那天有人自爆，根本没有投票环节。预算由 recentlySaid 的字数上限兜住。
        val from = (game.day - 1).coerceAtLeast(1)
        val recent = table.transcriptFor(seat)
            .filter { it.day >= from }
            .filter { !daytime || it.isPublic }
        // 身份与队友放在**最前面**再重申一遍。
        // system 里已经有一份私有简报，但它排在规则、板子、打法、公共局势之后，
        // 十几段中文压下来，模型对这种「一句话事实」的注意力会被稀释——实测表现为
        // 白天盘身份时把队友当成可疑对象，甚至投票落到队友身上，等于白送一张狼。
        // 所以每次请求的正文开头都钉一条，短、硬、只在本人的请求里出现。
        appendMemoryAnchor(game, seat)
        appendBeliefNote(game, seat)
        val lines = recentlySaid(renderRecent(recent, game.day, game.phase.isNight))
        if (lines.isNotEmpty()) {
            val nowPeriod = if (game.phase.isNight) "第 ${game.day} 夜" else "第 ${game.day} 天"
            append("【近期发言与投票实录（当前：$nowPeriod · ${game.phase.displayName}）】\n")
            lines.forEach { append(it).append("\n") }
            append("\n")
        }
        appendSaidToday(recent, seat, game.day)
        // 白天看不到自己夜里想通的事，是「昼夜判断割裂」的根因：
        // 女巫夜里毒 10 号时已经推出「2 号是猎人 → 1 号假预言家 → 4 号真」，
        // 白天发言时这条结论被上面的公开过滤挡掉，她又站回 1 号。
        // 这里把**本人**夜里的判断单独捞回来喂给自己（只读 NIGHT_ACT 且 seat 本人，
        // 狼队夜聊是 WOLF_CHAT、走 wolfPlan 那条私有通道，不会混进来）。
        append(ownNightBrief(table, seat, game.day))
        append(task)
    }

    /**
     * 把**本人**上一轮写下的私密狼坑本注入本次上下文。
     *
     * 严格只读 `game.beliefNotes[seat]`——每个座位只能看见自己记的心证，
     * 绝不读取他人笔记，既能跨昼夜记住狼坑与布局、消除「说完就忘」，又不构成泄底。
     */
    private fun StringBuilder.appendBeliefNote(game: WerewolfGame, seat: Int) {
        val note = game.beliefNotes[seat]?.takeIf { it.isNotBlank() } ?: return
        append("【你的私密狼坑本（仅你可见，上轮记下的心证）】\n")
        append(note).append("\n")
        append("—— 结合本轮新发言更新你的判断：证据支持就延续布局，出现新硬证就果断修正。\n\n")
    }

    /** 把结构化决策附带的私密心证笔记并进复盘思考链，不改变对局内可见性。 */
    private fun combineReasoningWithNote(reasoning: String, note: String): String {
        val cleaned = note.replace('\n', ' ').trim().take(WerewolfGame.BELIEF_NOTE_MAX_CHARS)
        if (cleaned.isEmpty()) return reasoning
        val tag = "【私密狼坑本更新】$cleaned"
        return if (reasoning.isBlank()) tag else "$reasoning\n\n$tag"
    }

    /**
     * 把「本人昨夜的判断」拼成一段注入白天的上下文。
     *
     * 和狼队的处理方式对齐：狼队夜聊文字存在 `game.wolfPlan`，白天靠私有简报读；
     * 守卫 / 预言家 / 女巫的夜间结论只写在 [MessageKind.NIGHT_ACT] 的 text 里，
     * 而白天的 `recent` 会把所有非公开消息滤掉——所以这些结论在白天等于没想过。
     *
     * 只取 [MessageKind.NIGHT_ACT] 且 `seat` 是本人：[WerewolfTable.transcriptFor]
     * 已经按 audience 过滤，再卡一次 seat 是双保险；狼队夜聊是 [MessageKind.WOLF_CHAT]，
     * 不会被捞进来。所以这段对每个座位都只装得下他自己的判断，不构成泄底。
     *
     * 措辞上明确「别直接说出来」：夜里知道 1 号是悍跳、4 号是真预是**私有信息**，
     * 白天只能拿它修正自己的站边和票，不能当众报「我昨晚算出 4 号是真预言家」。
     */
    internal fun ownNightBrief(table: WerewolfTable, seat: Int, today: Int): String {
        val notes = table.transcriptFor(seat)
            .filter { it.kind == MessageKind.NIGHT_ACT && it.seat == seat }
            .filter { it.day >= (today - 1).coerceAtLeast(1) }
            .takeLast(2)
        if (notes.isEmpty()) return ""
        val game = table.game
        val isNight = game.phase.isNight
        val role = game.playerAt(seat).role
        val guidance = when {
            role == WerewolfRole.SEER ->
                "下面这些是你夜里的查验思考：白天报验人时直接报清查验结果和合理理由，别照念系统格式，也别推翻自己已核实的信息。"
            role == WerewolfRole.WITCH && !game.witch.antidoteAvailable && !game.witch.poisonAvailable ->
                "下面这些是你夜里的用药与判断记录：你双药已空，白天保持昼夜逻辑一致，绝不推翻自己救过的银水或亲手毒死的人；需要自证或帮好人排坑时直接公开女巫身份报清用药记录。"
            role == WerewolfRole.WITCH ->
                "下面这些是你此前夜里的判断：未决定起跳前别在白天泄露用药细节，但务必保持昼夜逻辑一致，用它修正你的站边和票；若决定跳女巫带队或自证，可公开报出银水与毒口。"
            else ->
                "下面这些是你此前夜里想的事——未决定明跳前别在白天直接说出来（尤其别泄露守人路线），但别把已经想通的结论又推翻，白天用它修正站边和票。"
        }
        return buildString {
            if (isNight) {
                append("【你前几夜的判断（请按夜次区分，勿与今夜混用）】\n")
            } else {
                append("【你夜间做过的判断】\n")
            }
            append(guidance).append("\n")
            notes.forEach { message ->
                val nightRel = when {
                    isNight && message.day == today -> "今夜"
                    (!isNight && message.day == today) || (isNight && message.day == today - 1) -> "昨夜"
                    else -> "更早"
                }
                append("· 第 ").append(message.day).append(" 夜（").append(nightRel).append("） · ")
                    .append(message.phase.displayName).append("：")
                append(message.text.replace('\n', ' ').take(NIGHT_NOTE_CHARS))
                if (message.text.length > NIGHT_NOTE_CHARS) append("…")
                append("\n")
            }
            append("\n")
        }
    }

    /**
     * 把「本人今天已经说过的话」单独列一段。
     *
     * 不列这一段，模型照样看得到自己的发言——但它混在十几个人的行里，
     * 权重和「别人说了什么」一样，模型不会把它当成「我刚说过」。
     * 实测后果是真预言家在警上发言、PK、白天讨论连说三段几乎一字不差的话，
     * 全场据此判定它是背词的悍跳狼，把它全票投了出去。
     */
    private fun StringBuilder.appendSaidToday(
        recent: List<WerewolfMessage>,
        seat: Int,
        today: Int,
    ) {
        val mine = recent.filter {
            it.day == today && it.seat == seat && it.kind.isSpokenOutLoud
        }
        if (mine.isEmpty()) return
        append("【你今天已经说过的话】\n")
        mine.forEach { message ->
            append("· ").append(message.phase.displayName).append("：")
            append(message.text.replace('\n', ' ').take(SAID_ECHO_CHARS))
            if (message.text.length > SAID_ECHO_CHARS) append("…")
            append("\n")
        }
        append("—— 上面这些不要再说一遍。这一轮必须给出新的内容：新的怀疑对象、")
        append("对别人刚说的那句话的回应，或者对自己上一票的解释。\n\n")
    }

    /**
     * 每次请求开头重申「我是谁、我的队友是谁」。
     *
     * 只给狼人。这不是给模型补规则，而是补**记性**：队友名单是一条硬事实，
     * 一旦在长上下文里被冲掉，狼队就在白天互踩、把票砸在自己人身上，
     * 而这在外人看来完全是好人的正常推理，连复盘都不好发现。
     *
     * 措辞上必须两头都说到：白天绝不能说出去，但心里绝不能不认。只写前者，
     * 模型会把「不提队友」执行成「不知道队友」。
     */
    private fun StringBuilder.appendMemoryAnchor(game: WerewolfGame, seat: Int) {
        val player = game.playerAt(seat)
        when {
            player.role.isWerewolf -> {
                val mates = game.visiblePackMates(seat)
                append("【别忘了你是谁】你是 ").append(seat).append(" 号").append(player.role.displayName).append("。")
                if (player.role == WerewolfRole.GARGOYLE && !game.gargoyleJoinedPack()) {
                    append("你是独狼石像鬼：其余狼队友尚未出局前你不进狼群、互相不知道谁是队友。")
                    if (game.gargoyleChecks.isNotEmpty()) {
                        val checked = game.gargoyleChecks.joinToString("、") {
                            "第 ${it.day} 夜 ${it.targetSeat} 号=${it.role.displayName}"
                        }
                        append("已探查底牌：").append(checked).append("。")
                    }
                    append("\n\n")
                    return
                }
                if (mates.isEmpty()) {
                    append("这一局当前没有与你同队的其他狼同伴。\n\n")
                    return
                }
                append("你的狼队友是 ")
                append(
                    mates.joinToString("、") { mate ->
                        "${mate.seat} 号「${mate.name}」" + when {
                            mate.alive -> ""
                            mate.seat in game.ghostWolves -> "（已自爆，今晚还会跟你们一起商议、定刀，定完就离场）"
                            else -> "（已出局）"
                        }
                    }
                )
                append("。\n")
                if (player.role == WerewolfRole.BEAUTY_WOLF && game.lastCharmedSeat != null) {
                    append("昨夜你魅惑了 ${game.lastCharmedSeat} 号（今晚不能连魅）。")
                }
                append("白天**一个字都不能提他们**，但你自己心里必须清楚：除非明确在演倒钩战术，")
                append("永远不要把他们写进怀疑名单，更不要把票投给他们。\n\n")
            }

            player.role == WerewolfRole.DREAM_WEAVER && game.nights.isNotEmpty() -> {
                val summary = game.nights.joinToString("、") { night ->
                    val act = night.dreamed?.let { "梦 $it 号" } ?: "未梦"
                    "第 ${night.day} 夜$act"
                }
                append("【你的底牌与梦游】你是 ").append(seat).append(" 号摄梦人。梦游记录：")
                    .append(summary).append("。")
                game.lastDreamedSeat?.let {
                    append("昨夜梦了 $it 号（今晚再梦将梦死他）。")
                }
                append("\n\n")
            }

            player.role == WerewolfRole.GRAVEKEEPER && game.gravekeeperChecks.isNotEmpty() -> {
                val checks = game.gravekeeperChecks.joinToString("、") {
                    "第 ${it.day - 1} 天放逐 ${it.exiledSeat} 号=${if (it.isWerewolf) "狼人" else "好人"}"
                }
                append("【你的底牌与守墓验尸】你是 ").append(seat).append(" 号守墓人。已知放逐结果：")
                    .append(checks).append("。\n\n")
            }

            player.role == WerewolfRole.KNIGHT -> {
                val status = if (game.knightUsed) "本局决斗已用过" else "尚未发动决斗（可在白天讨论轮到你发言时开头写【决斗 X 号】发起决斗）"
                append("【你的底牌与技能】你是 ").append(seat).append(" 号骑士（").append(status).append("）。\n\n")
            }

            player.role == WerewolfRole.SEER && game.seerChecks.isNotEmpty() -> {
                val checks = game.seerChecks.joinToString("、") {
                    "第 ${it.day} 夜 ${it.targetSeat} 号${if (it.isWerewolf) "狼人" else "好人"}"
                }
                append("【你的底牌与查验】你是 ").append(seat).append(" 号预言家。已查验：")
                    .append(checks).append("。\n\n")
            }

            player.role == WerewolfRole.WITCH -> {
                val used = game.nights.filter { it.healed || it.poisonTarget != null }
                if (used.isNotEmpty()) {
                    val summary = used.joinToString("；") { night ->
                        val parts = buildList {
                            if (night.healed) {
                                add(
                                    when {
                                        night.wolfTarget == null -> "用了解药"
                                        night.mutualProtection -> "救了 ${night.wolfTarget} 号（守救同归仍出局）"
                                        else -> "救了 ${night.wolfTarget} 号"
                                    }
                                )
                            }
                            night.poisonTarget?.let { add("毒了 $it 号") }
                        }
                        "第 ${night.day} 夜" + parts.joinToString("、")
                    }
                    val stock = "解药${if (game.witch.antidoteAvailable) "还在" else "已空"}、毒药${if (game.witch.poisonAvailable) "还在" else "已空"}"
                    append("【你的底牌与用药】你是 ").append(seat).append(" 号女巫（").append(stock)
                        .append("）。用药记录：").append(summary).append("。牢记你救过和毒过的人，别在白天搞混。\n\n")
                }
            }

            player.role == WerewolfRole.GUARD && game.nights.isNotEmpty() -> {
                val summary = game.nights.joinToString("、") { night ->
                    val act = night.guarded?.let { "守 $it 号" } ?: "空守"
                    "第 ${night.day} 夜$act"
                }
                append("【你的底牌与守护】你是 ").append(seat).append(" 号守卫。守护记录：")
                    .append(summary).append("。\n\n")
            }
        }
    }

    private data class TimedLine(
        val groupKey: String,
        val header: String,
        val text: String,
    )

    private fun phaseBucket(phase: Phase): Pair<String, String> = when (phase) {
        Phase.NIGHT_GUARD,
        Phase.NIGHT_DREAM,
        Phase.NIGHT_WOLF_CHAT,
        Phase.NIGHT_WOLF,
        Phase.NIGHT_SEER,
        Phase.NIGHT_GARGOYLE,
        Phase.NIGHT_CHARM,
        Phase.NIGHT_WITCH,
        Phase.NIGHT_PENDING,
        Phase.NIGHT_POST_WOLF,
        -> "NIGHT" to "夜间"

        Phase.DAWN_SETTLE -> "DAWN" to "天亮播报"
        Phase.DAY_SHERIFF_SIGNUP,
        Phase.DAY_SHERIFF_SPEECH,
        Phase.DAY_SHERIFF_WITHDRAW,
        Phase.DAY_SHERIFF_VOTE,
        -> "SHERIFF" to "警长竞选"

        Phase.DAY_DISCUSSION,
        Phase.DAY_VOTE,
        -> "DAY" to "白天讨论"

        Phase.DAY_LAST_WORDS,
        Phase.HUNTER_SHOOT,
        -> "AFTER" to "遗言与开枪"

        Phase.FINISHED -> "END" to "结束"
    }

    /**
     * 按「第几天/第几夜 × 阶段分组」渲染近期实录，并把分组标题绑定到每行上。
     *
     * 旧写法把标题当成普通字符串排在最前，一旦 [recentlySaid] 按字数从顶部截断，
     * 「— 第 1 天（昨天及更早） —」就会被裁掉，导致昨天残余的发言与投票孤零零挂在最前面，
     * 模型直接把昨天的事当成今天发生（时间幻觉）。现在先裁剪正文，再给每组第一条存活行补回标题。
     */
    private fun renderRecent(
        messages: List<WerewolfMessage>,
        today: Int,
        currentIsNight: Boolean,
    ): List<TimedLine> {
        if (messages.isEmpty()) return emptyList()
        val out = mutableListOf<TimedLine>()
        var idx = 0
        while (idx < messages.size) {
            val first = messages[idx]
            val msgDay = first.day
            val msgIsNight = first.phase.isNight
            val (bucketKey, bucketLabel) = phaseBucket(first.phase)
            val groupKey = "$msgDay-$msgIsNight-$bucketKey"
            val header = if (msgIsNight) {
                val rel = if (currentIsNight && msgDay == today) "今夜" else "昨夜及更早"
                "— 第 $msgDay 夜（$rel） · ${first.phase.displayName} —"
            } else {
                val rel = if (!currentIsNight && msgDay >= today) "今天" else "昨天及更早"
                "— 第 $msgDay 天（$rel） · $bucketLabel —"
            }
            val chunk = mutableListOf<WerewolfMessage>()
            while (idx < messages.size) {
                val m = messages[idx]
                val (mk, _) = phaseBucket(m.phase)
                if (m.day != msgDay || m.phase.isNight != msgIsNight || mk != bucketKey) break
                chunk += m
                idx++
            }
            renderDay(chunk).forEach { rendered ->
                out += TimedLine(groupKey = groupKey, header = header, text = rendered)
            }
        }
        return out
    }

    /**
     * 把当天的消息渲染成行，**投票压成一行票型**。
     *
     * 一条投票原文是「我投 3 号。因为他昨天说漏了。」，二三十字，12 个人就是三四百字；
     * 压成 `1→3（因为他昨天说漏了）、2→3（跟票）` 之后只剩几十字。
     * 省下来的预算全给发言——真正需要原文的只有发言，票型本身才是推理依据。
     *
     * 同一阶段连续的投票合成一行（警长投票与放逐票分开），因为它们是并发发生的，
     * 逐条列出来反而暗示了先后。
     */
    private fun renderDay(messages: List<WerewolfMessage>): List<String> {
        val lines = mutableListOf<String>()
        var index = 0
        while (index < messages.size) {
            val message = messages[index]
            // 唱票卡是画给**人**看的结果，不喂模型：票型已经由下面 VOTE 压成的那一行
            // 表达了，再塞一条上帝摘要既重复、又会让匿名投票的 AI 看到全场票型。
            if (message.kind == MessageKind.BALLOT) {
                index++
                continue
            }
            if (message.kind != MessageKind.VOTE) {
                lines += "${message.seat?.let { "$it 号" } ?: "上帝"}：${message.text}"
                index++
                continue
            }
            val phase = message.phase
            val ballots = mutableListOf<String>()
            while (index < messages.size &&
                messages[index].kind == MessageKind.VOTE &&
                messages[index].phase == phase
            ) {
                ballots += ballotOf(messages[index])
                index++
            }
            val head = if (phase == Phase.DAY_SHERIFF_VOTE) "警长投票" else "投票"
            lines += "$head：" + ballots.joinToString("、")
        }
        return lines
    }

    /**
     * 一条投票压成「3→5（理由）」。
     *
     * 投票文本由 [voteText] 与警长投票那两处生成，格式是固定的。解析不出来就退回原文前
     * 十几字——宁可这一票读起来别扭，也不能因为改了文案就让整条投票从上下文里消失。
     */
    private fun ballotOf(message: WerewolfMessage): String {
        val seat = message.seat ?: return message.text
        val match = BALLOT.find(message.text)
            ?: return "$seat→" + message.text.take(VOTE_REASON_CHARS)
        val target = match.groupValues[1].ifEmpty { match.groupValues[2] }
        val reason = match.groupValues[3].trim().take(VOTE_REASON_CHARS)
        val head = "$seat→" + target.ifEmpty { "弃票" }
        return if (reason.isEmpty()) head else "$head（$reason）"
    }

    /**
     * 当天渲染好的行里，最后能塞进一次请求的那一段。
     *
     * 按字数裁而不是按条数：一句 200 字的发言和一行票型在上下文里差了十倍，
     * 按条数算对谁都不公平。压完票之后一天的正文通常在一千字上下，
     * [WerewolfSpeechLength.contextBudget] 这条线随发言档位缩放，留给「模型今天话特别多」的情况。
     *
     * 最后 [MIN_CONTEXT_MESSAGES] 行无条件保留：宁可这一次略超预算，
     * 也不能把「刚说完的话」裁掉——模型会立刻开始自相矛盾。
     */
    private fun recentlySaid(lines: List<TimedLine>): List<String> {
        val kept = ArrayDeque<TimedLine>()
        var chars = 0
        val budget = speechLength.contextBudget
        for (line in lines.asReversed()) {
            val size = line.text.length + 1
            if (kept.size >= MIN_CONTEXT_MESSAGES && chars + size > budget) break
            kept.addFirst(line)
            chars += size
        }
        val out = mutableListOf<String>()
        var lastGroup: String? = null
        kept.forEach { item ->
            if (item.groupKey != lastGroup) {
                out += item.header
                lastGroup = item.groupKey
            }
            out += item.text
        }
        return out
    }

    /**
     * 记一条发言，并识别「自爆」。
     *
     * 自爆不走结构化决策，而是让狼在**发言开头写一个标记**。理由：自爆是一句话，
     * 不是一次选择——如果为了它再加一次 JSON 请求，每只狼每天都要多调一次模型，
     * 而绝大多数时候答案是「不爆」。用标记的话，自爆的成本是零，误判的成本也只是
     * 一句被剥掉前缀的发言。
     *
     * 标记只在「真的是能自爆的狼」时才生效：好人写了这四个字，不该让他凭空出局，
     * 也不该把这句话吃掉——那是他自己说的，就让它留在记录里。
     */
    private fun WerewolfTable.speakAndMaybeExplode(
        seat: Int,
        phase: Phase,
        raw: String,
        reasoning: String = "",
        usage: TokenUsage = TokenUsage.EMPTY,
        emotion: String? = null,
    ): WerewolfTable {
        val trimmed = raw.trimStart()
        val duelMatch = KNIGHT_DUEL_TAG.find(trimmed)
        if (duelMatch != null && phase == Phase.DAY_DISCUSSION && game.canKnightDuel(seat)) {
            val target = duelMatch.groupValues[1].toIntOrNull()
            val clean = trimmed.removeRange(duelMatch.range).trim()
                .ifEmpty { "我亮明骑士身份，决斗 ${target ?: ""} 号！" }
            if (target != null && target in game.knightDuelTargets(seat)) {
                return recordKnightDuel(seat, target, text = clean, reasoning = reasoning, usage = usage)
            }
        }
        val wwkTakeMatch = WWK_EXPLODE_TAKE_TAG.find(trimmed)
        if (wwkTakeMatch != null &&
            game.playerAt(seat).role == WerewolfRole.WHITE_WOLF_KING &&
            game.canExplode(seat)
        ) {
            val target = wwkTakeMatch.groupValues[1].toIntOrNull()
            val legalTargets = if (phase == Phase.DAY_SHERIFF_SPEECH) {
                game.sheriffEligibleSeats
            } else {
                game.aliveSeats
            }
            val validTarget = target?.takeIf { it != seat && it in legalTargets }
            val clean = trimmed.removeRange(wwkTakeMatch.range).trim()
            return if (validTarget != null) {
                recordWhiteWolfExplode(seat, validTarget, text = clean, reasoning = reasoning, usage = usage)
            } else {
                recordExplode(seat, text = clean, reasoning = reasoning, usage = usage)
            }
        }
        val marker = EXPLODE_MARKERS.firstOrNull { trimmed.startsWith(it) }
        var text = if (marker != null) trimmed.removePrefix(marker).trim() else raw
        val exploding = marker != null && game.canExplode(seat)
        if (marker != null && !exploding && text.isBlank()) {
            text = EMPTY_SPEECH_FALLBACK
        }
        if (exploding) {
            return recordExplode(seat, text = text, reasoning = reasoning, usage = usage)
        }
        return append(
            WerewolfMessage(
                day = game.day,
                phase = phase,
                seat = seat,
                kind = MessageKind.SPEECH,
                text = text,
                reasoning = reasoning,
                usage = usage,
                emotion = emotion,
            )
        )
    }

    /**
     * 公开发言上屏后的统一后处理：并发跑「狼队插爆判断」与「裁判 / GM 台账抽取」。
     *
     * 两者互相独立且均只读刚说完的话，并发跑可以做到「需要插爆询问时不额外多等 GM」；
     * 抽回的 [SpeechLedgerFacts] 与 [WerewolfMessage.gmUsage] 直接挂回同一条消息，
     * 既不影响回放/朗读进度闸门，也避免重算或重复计费。
     */
    private suspend fun afterPublicSpeech(
        table: WerewolfTable,
        speechIdx: Int,
        speaker: Int,
        speech: String,
        allowWatchExplode: Boolean,
        allowGm: Boolean,
    ): WerewolfTable {
        val gm = gmAgent?.takeIf { allowGm && speechIdx in table.transcript.indices && speech.isNotBlank() }
        if (!allowWatchExplode && gm == null) return table
        val msgPhase = table.transcript.getOrNull(speechIdx)?.phase ?: table.game.phase
        val mutex = Mutex()
        var latest = table
        coroutineScope {
            if (gm != null) {
                launch {
                    val gmOutcome = GmJudge.judgeSpeech(gm, table.game, speaker, msgPhase, speech)
                    if (gmOutcome.facts != null || gmOutcome.usage.total > 0) {
                        val snapshot = mutex.withLock {
                            latest = latest.withSpeechGm(speechIdx, gmOutcome.facts, gmOutcome.usage)
                            latest
                        }
                        onTranscript(snapshot)
                    }
                }
            }
            if (allowWatchExplode) {
                launch {
                    val afterWatch = table.watchExplode(speaker, speech)
                    if (afterWatch !== table) {
                        val snapshot = mutex.withLock {
                            val extraMessages = afterWatch.transcript.drop(table.transcript.size)
                            latest = latest.copy(
                                game = afterWatch.game,
                                transcript = latest.transcript + extraMessages,
                            )
                            latest
                        }
                        onTranscript(snapshot)
                    }
                }
            }
        }
        return latest
    }

    /**
     * 别人说完一句，看看有没有狼想当场插爆。
     *
     * 只问**被这句话点名**的活狼（见 [ExplodeWatch]）：全量询问会把一天的调用量翻倍，
     * 而绝大多数答案都是「不爆」。判断用一小段简报（[WerewolfPrompt.explodeWatchBrief]），
     * 不复用完整提示词，单次几百 token。
     *
     * 爆了就地结束这一天——不产生「发言气泡」以外的额外记录，播报由状态机的
     * [WerewolfPrompt.describe] 补上；他自己那句「我自爆。」按正常发言记，
     * 朗读、复盘、存量和普通发言一条路。
     */
    private suspend fun WerewolfTable.watchExplode(speaker: Int, speech: String): WerewolfTable {
        val now = game
        if (now.phase != Phase.DAY_DISCUSSION && now.phase != Phase.DAY_SHERIFF_SPEECH) return this
        val candidates = now.aliveWolves()
            .map { it.seat }
            .filter { it != speaker && ExplodeWatch.shouldAsk(now, it, speech) }
        if (candidates.isEmpty()) return this

        // 多只 AI 狼并发询问（每只自带 8 秒上限），最坏耗时从 N×8s 压缩到 ≤8s，
        // 避免点名狼队时牌桌卡住二三十秒；按座位升序取第一位决定自爆的狼保证结果确定性。
        val (humanCandidates, aiCandidates) = candidates.partition { agents[it]?.ai is HumanSeatAI }
        val aiHit = if (aiCandidates.isNotEmpty()) {
            coroutineScope {
                aiCandidates.map { seat ->
                    async { seat to askExplodeNow(this@watchExplode, seat, speaker, speech) }
                }.awaitAll()
            }.firstOrNull { (_, decision) -> decision.value.explode }
        } else {
            null
        }
        if (aiHit != null) {
            val (seat, decision) = aiHit
            val player = now.playerAt(seat)
            val target = decision.value.takeTarget?.takeIf {
                player.role == WerewolfRole.WHITE_WOLF_KING &&
                    it != seat &&
                    it in (if (now.phase == Phase.DAY_SHERIFF_SPEECH) now.sheriffEligibleSeats else now.aliveSeats)
            }
            return if (player.role == WerewolfRole.WHITE_WOLF_KING && target != null) {
                recordWhiteWolfExplode(
                    seat,
                    target,
                    reasoning = explodeNote(decision.value),
                    usage = decision.usage,
                )
            } else {
                recordExplode(
                    seat,
                    reasoning = explodeNote(decision.value),
                    usage = decision.usage,
                )
            }
        }
        for (seat in humanCandidates) {
            val decision = askExplodeNow(this, seat, speaker, speech)
            if (!decision.value.explode) continue
            return recordExplode(
                seat,
                reasoning = explodeNote(decision.value),
                usage = decision.usage,
            )
        }
        return this
    }

    /**
     * 把自爆这笔账压成一段可以留在复盘里的文字。
     *
     * 收益与理由是两件事：收益是「换到什么」，理由是「为什么现在」。分开写，
     * 复盘时才看得出他是算过账（收益具体）还是凭情绪（收益空、理由全是形容词）。
     */
    private fun explodeNote(choice: ExplodeChoice): String = buildList {
        choice.gain.trim().takeIf { it.isNotEmpty() }?.let { add("自爆收益：$it") }
        choice.reason.trim().takeIf { it.isNotEmpty() }?.let { add("判断：$it") }
    }.joinToString("\n")

    /**
     * 问一只狼：现在要不要爆。
     *
     * 超时按「不爆」处理，而且**必须和断线分开**：这里等的是「有没有更好的时机」，
     * 等不到就继续打，不能因为一次判断把整局卡住。所以自己加一个短时限，
     * 不走全局那套 8 分钟。
     */
    private suspend fun askExplodeNow(
        table: WerewolfTable,
        seat: Int,
        speaker: Int,
        speech: String,
    ): StructuredOutcome<ExplodeChoice> {
        val agent = agentOf(seat)
        val fallback = ExplodeChoice(explode = false, reason = "")
        // 插爆不是独立 Phase，UI 不能靠 game.phase 出面板（会被误判成发言方向 / 警徽移交）。
        // 给人类座位打专用标记，buildTurn 据此出「要不要插爆」面板，走 submitExplode 提交。
        // 人类座位不吃 8 秒看门狗——真人读完发言再点按钮，超时面板凭空消失会极挫败。
        val isHuman = agent.ai is HumanSeatAI
        if (isHuman) {
            agent.ai.currentPhase = table.game.phase.name
            agent.ai.currentExplodeWatch = true
        }
        val isWhiteWolfKing = table.game.playerAt(seat).role == WerewolfRole.WHITE_WOLF_KING
        val takeTargets = if (isWhiteWolfKing) {
            val pool = if (table.game.phase == Phase.DAY_SHERIFF_SPEECH) {
                table.game.sheriffEligibleSeats
            } else {
                table.game.aliveSeats
            }
            pool.filter { it != seat }
        } else {
            emptyList()
        }
        val runDecision: suspend () -> StructuredOutcome<ExplodeChoice> = {
            agent.ai.decide(
                messages = listOf(ChatMessage.user("他刚说完，你来得及开口。")),
                model = agent.model,
                spec = WerewolfDecisions.explodeWatch(isWhiteWolfKing, takeTargets),
                fallback = { fallback },
                systemPrompt = WerewolfPrompt.explodeWatchBrief(
                    game = table.game,
                    seat = seat,
                    speaker = speaker,
                    speech = speech,
                    roundContext = ExplodeWatch.briefContext(table, seat),
                ),
                // 这一步只判断「要不要」，不需要深度思考，也不值得为它多等几秒。
                enableThinking = false,
                maxAttempts = 1,
            )
        }
        return try {
            if (isHuman) runDecision() else withTimeout(WATCH_TIMEOUT_MS) { runDecision() }
        } catch (cancelled: CancellationException) {
            // 外层还活着＝这是我们自己的超时；外层已取消＝真的该停。
            if (!currentCoroutineContext().isActive) throw cancelled
            StructuredOutcome(fallback, attempts = 1, usedFallback = true, lastError = "自爆判断超时")
        }
    }

    /**
     * 定刀结果那句话。空刀与自刀（刀自己人）都要说出来：
     * 空刀写成「定刀 0 号」会像个 bug，自刀不提就等于让队友以为刀的是好人。
     */
    private fun killLine(who: String, target: Int?): String =
        if (target == null) "$who 今晚空刀。" else "$who 定刀 $target 号。"

    /**
     * 剥掉模型爱加的前缀。
     *
     * 「3号：」「小明：」这类前缀在 UI 里会重复显示（座位和头像已经表明是谁），
     * 不剥掉读起来很出戏。
     */
    private fun sanitize(raw: String, seat: Int, name: String): String {
        var text = raw.trim().removeSurrounding("\"")
        listOf("$seat 号：", "${seat}号：", "「$name」：", "$name：").forEach { prefix ->
            if (text.startsWith(prefix)) text = text.removePrefix(prefix).trim()
        }
        return truncateAtSentence(text, speechLength.chars)
    }

    /**
     * 按**句子边界**截断。
     *
     * 原来直接 take(200)，切出来的常常是半句话——「我认我」「这刀必」「为什么偏偏要」，
     * 牌桌上读着像卡带，朗读也会把这半句念出来。现在退到最后一个句末标点，
     * 实在切不动才硬切并加省略号。
     *
     * 「退到最后一个句末标点」也有下限：只剩三五个字的话，宁可硬切加省略号，
     * 那样至少还看得出「后面还有话」。
     */
    internal fun truncateAtSentence(text: String, limit: Int): String {
        // limit <= 0 是「不限」档：一字不裁。0 在这里不是「全裁光」。
        if (limit <= 0 || text.length <= limit) return text
        val cut = text.take(limit)
        val boundary = cut.indexOfLast { it in "。！？…" }
        return if (boundary > limit / 3) {
            cut.take(boundary + 1)
        } else {
            cut.trimEnd() + "…"
        }
    }

    private fun describeWitchChoice(heal: Boolean, poison: Int?): String = when {
        heal -> "我用解药。"
        poison != null -> "我用毒药毒 $poison 号。"
        else -> "这晚我先不用药。"
    }

    private fun voteText(target: Int?, reason: String): String {
        val head = if (target == null) "我弃票。" else "我投 $target 号。"
        return head + reason
    }

    /**
     * 此刻占着思考气泡的座位。
     *
     * 并发阶段（投票、狼刀、上警报名）有好几个座位同时在思考。都往界面上推的话，
     * 屏幕上那**唯一**一个思考框会在四张脸之间一秒跳几十次，谁也读不完一句。
     * 所以先开口的那个占着，他结束了下一个才接手——同一时刻屏幕上永远只有一段完整的思路。
     * 没抢到的照样把思维链写进自己的消息里，复盘时一行都不少。
     */
    private var thinkingOwner: Int? = null
    private val thinkingLock = Any()

    private fun claimThinking(seat: Int): Boolean = synchronized(thinkingLock) {
        if (thinkingOwner == null || thinkingOwner == seat) {
            thinkingOwner = seat
            true
        } else {
            false
        }
    }

    private fun releaseThinking(seat: Int) {
        synchronized(thinkingLock) {
            if (thinkingOwner == seat) thinkingOwner = null
        }
    }

    /** 收回桌面 live 气泡并在持有锁时让位；无人持锁（如空流回落）时也安全清空。 */
    private suspend fun clearLiveAndRelease(seat: Int, holdsBubble: Boolean) {
        if (holdsBubble) {
            withContext(NonCancellable) { onLive(null) }
            releaseThinking(seat)
        } else if (synchronized(thinkingLock) { thinkingOwner == null }) {
            withContext(NonCancellable) { onLive(null) }
        }
    }

    /**
     * 滑动窗口并发。
     *
     * 全量并发在**深度思考**模型上会互相拖死：十二个人同时思考，服务端要排队，
     * 本机带宽也要分，每个请求都慢到超时——而且十二个全超时比一个一个来还慢。
     *
     * 早期是按批上报（每批 4 个、**整批收齐**才发下一批），但批处理有队头阻塞：
     * 同一批里最慢的那个请求会拖住另外三个，快的干等慢的。改成固定窗口后，
     * 谁的请求先回来谁出队，等待中的下一个立刻补位——总时长不再取决于
     * 「最慢的一批」，而只取决于最慢的那一个。
     *
     * 窗口取 3：够并行又不至于把服务打爆。
     *
     * 三车道调度：传了 [slowLane] 时，那一个 item 独占一条「慢车道」，不跟别人抢许可，
     * 从启动就一路跑到底；其余 item 在剩下 window-1 条「快车道」里按原顺序并发、空出补位。
     * 这样历史最慢的 AI 不会被排在队尾拖尾，也不会和快 AI 抢车道——总时长≈
     * max(慢车道, 快车道并发)，而不是把所有请求塞进同一个窗口排队。
     */
    internal suspend fun <T, R> windowedAsync(
        items: List<T>,
        window: Int = 3,
        /** 历史耗时最长、要走慢车道的 item；null 表示不设慢车道。 */
        slowLane: T? = null,
        /**
         * 进度回调：(已完成数, 总数, 这一批还没回话的人)。
         *
         * 「还没回话的人」就是界面上要显示的「谁在忙」——并发阶段同时有好几个请求
         * 在飞，只报一个座位会指错，只报总数又看不出在等谁。
         */
        onTick: suspend (done: Int, total: Int, pending: List<T>) -> Unit = { _, _, _ -> },
        block: suspend (T) -> R,
    ): List<R> {
        // 「还没回话的人」= 还在排队的 + 正在飞的座位，都算在等他。
        val pending = items.toMutableList()
        val lock = Any()
        var done = 0
        // 只有 3 个以上 item 且确实指定了慢车道时才启用；否则退化为普通窗口并发
        val useSlowLane = slowLane != null && items.size > window
        val fastWindow = if (useSlowLane) (window - 1).coerceAtLeast(1) else window
        val gate = Semaphore(fastWindow)
        onTick(0, items.size, pending.toList())
        val batchAnchor = NudgeBatchAnchor(pacing.nudgeEpoch.value)
        return coroutineScope {
            withContext(batchAnchor) {
                items.map { item ->
                    async {
                        if (useSlowLane && item == slowLane) {
                            // 慢车道：不占 gate，独占运行
                            val result = block(item)
                            synchronized(lock) {
                                done++
                                pending.remove(item)
                            }
                            onTick(done, items.size, pending.toList())
                            result
                        } else {
                            // 快车道：抢许可，空出补位。acquire 在 try 外，取消时不多 release。
                            gate.acquire()
                            try {
                                val result = block(item)
                                synchronized(lock) {
                                    done++
                                    pending.remove(item)
                                }
                                onTick(done, items.size, pending.toList())
                                result
                            } finally {
                                gate.release()
                            }
                        }
                    }
                }.awaitAll()
            }
        }
    }

    /** 从座位列表里挑历史平均决策耗时最长的一个走慢车道；没有账本时返回 null（退化普通并发）。 */
    private fun slowestSeat(seats: List<Int>): Int? {
        val timings = pacing.timings.value
        val slowest = seats.maxByOrNull { timings[it]?.averageMs ?: 0L } ?: return null
        return slowest.takeIf { (timings[slowest]?.averageMs ?: 0L) > 0L }
    }

    private sealed interface WatchWait {
        data class Timeout(val limitMs: Long) : WatchWait
        data class Sleep(val ms: Long) : WatchWait
        data object Infinite : WatchWait
    }

    /**
     * 计算下一次看门狗休眠/判定动作：兼顾段总时限与「流式无新字静默」上限。
     */
    private fun resolveWatchWait(
        segmentRemainingMs: Long,
        segmentLimitMs: Long,
        stallRemainingMs: Long,
        stallLimitMs: Long,
        pollMs: Long,
    ): WatchWait {
        if (segmentLimitMs > 0L && segmentRemainingMs <= 0L) return WatchWait.Timeout(segmentLimitMs)
        if (stallLimitMs > 0L && stallRemainingMs <= 0L) return WatchWait.Timeout(stallLimitMs)
        val waits = buildList {
            if (segmentLimitMs > 0L) add(segmentRemainingMs)
            if (stallLimitMs > 0L) add(stallRemainingMs)
            if (segmentLimitMs <= 0L || stallLimitMs > 0L) add(pollMs)
        }
        val next = waits.minOrNull() ?: return WatchWait.Infinite
        return WatchWait.Sleep(next.coerceAtLeast(1L))
    }

    private companion object {

        /**
         * 看门狗里「本段不限时」时的轮询间隔。只在「一段不限、另一段有限」时走到，
         * 档位默认（思考有限、发言不限）下每圈睡这么久等收工或吐字，开销可忽略。
         */
        const val SEGMENT_POLL_MS = 500L

        /** 复述自己旧发言时，每条摘要留多少字。够认出「这是同一段」，又不占预算。 */
        const val SAID_ECHO_CHARS = 80

        /** 回看自己昨夜判断时，每条留多少字。够带上结论和依据，不至于把整段思考搬进来。 */
        const val NIGHT_NOTE_CHARS = 120

        /** 发言被清洗/拒绝后仍然为空时的占位。宁可平庸，也不要一条空气泡。 */
        const val EMPTY_SPEECH_FALLBACK = "我先听完这一轮，暂时不改判断。"

        /** 无论超没超预算都要留下的最近几行，保证「刚说完的话」一定在。 */
        const val MIN_CONTEXT_MESSAGES = 12

        /**
         * 票型里每个人理由保留的字数。
         *
         * 再长就是重复白天的发言了，而票型真正要回答的是「谁和谁投在一起」。
         */
        const val VOTE_REASON_CHARS = 15

        /**
         * 投票消息的固定格式，由 [voteText] 与警长投票两处生成。
         *
         * 三个分支对应三种文本：`我投 3 号。`、`我选 3 号当警长。`、`我弃票。`，
         * 句号之后全部是理由。
         */
        val BALLOT = Regex("""^我(?:投 (\d+) 号|选 (\d+) 号当警长|弃票)。(.*)$""", RegexOption.DOT_MATCHES_ALL)

        /** 一句发言的长度上限（标准档）。各档位见 [WerewolfSpeechLength]，这里只留注释不占常量。 */

        /**
         * 自爆标记。模型写成全角、半角方括号都认，中文括号也认——
         * 这几个写法都是它自己会写出来的，多认一种就少一次「明明爆了却没算」。
         */
        val EXPLODE_MARKERS = listOf(EXPLODE_MARKER, "[自爆]", "（自爆）", "(自爆)")

        val WWK_EXPLODE_TAKE_TAG = Regex("""^(?:【|\[|（|\()自爆(?:带走?|带|拉)\s*(\d{1,2})\s*号?(?:】|\]|）|\))""")

        val KNIGHT_DUEL_TAG = Regex("""^(?:【|\[|（|\()决斗\s*(\d{1,2})\s*号?(?:】|\]|）|\))""")

        /** 整局的调度步数上限，防止某处状态不推进导致死循环。 */
        const val MAX_STEPS = 500

        /** 流式发言的推送间隔，见 [WerewolfDirector.streamIntervalMs]。 */
        const val STREAM_PUSH_MS = 80L

        /**
         * 「要不要插爆」的判断时限。
         *
         * 比传输层那 8 分钟短两个数量级：等的是「有没有更好的时机」，
         * 不是等答案本身。超时就当不爆，牌局继续——插爆是锦上添花，不能为此卡住整局。
         */
        const val WATCH_TIMEOUT_MS = 8_000L

        /** 「催一下」或思考被掐后的收尾请求时限（关思考发一次性请求，通常几秒回来）。 */
        const val CONCLUDE_TIMEOUT_MS = 25_000L

        /** 玩家主动点「催一下」后的收尾时限：比后台超时收尾更干脆。 */
        const val NUDGE_CONCLUDE_TIMEOUT_MS = 10_000L

        /** 收尾请求带回去的已思考尾部字数：留最新推理结论，不撑爆上下文。 */
        const val CONCLUDE_REASONING_CHARS = 1_500

        /**
         * 发言超出时限、又一句话都没接上时的替身发言。
         *
         * 不让它变成空白：牌桌上「3 号：」后面什么都没有，后面的人还会对着空白接话，
         * 看起来像这局坏了。这句话是**认输**而不是撒谎，不会给狼人送信息，
         * 也不会让好人误判谁的身份。
         */
        const val SILENT_SPEECH = "……我这轮先听大家的。"
    }
}

private data class NudgeBatchAnchor(val epoch: Long) : kotlin.coroutines.AbstractCoroutineContextElement(Key) {
    companion object Key : kotlin.coroutines.CoroutineContext.Key<NudgeBatchAnchor>
}
