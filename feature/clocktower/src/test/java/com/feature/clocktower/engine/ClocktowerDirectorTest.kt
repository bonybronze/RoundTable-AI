package com.feature.clocktower.engine

import com.core.ai.entity.IAI
import com.core.ai.model.ChatDelta
import com.core.ai.model.ChatMessage
import com.core.table.TableHumanSeatAI
import com.core.table.TablePacing
import com.core.table.TableTurnLimit
import com.core.table.TableVisibility
import com.feature.clocktower.game.ClocktowerGame
import com.feature.clocktower.game.ClocktowerPhase
import com.feature.clocktower.game.ClocktowerPlayer
import com.feature.clocktower.game.ClocktowerRole
import com.feature.clocktower.game.ClocktowerScript
import com.feature.clocktower.game.ClocktowerSetupRules
import com.feature.clocktower.game.ClocktowerWhisperCheckpoint
import com.feature.clocktower.game.ClocktowerWinner
import com.feature.clocktower.prompt.ClocktowerPrompt
import com.feature.clocktower.route.buildClocktowerReviewScriptRoles
import com.feature.clocktower.store.ClocktowerGameStore
import com.feature.clocktower.store.ClocktowerGameSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

class ClocktowerDirectorTest {

    /** 按结构化任务与发言自动响应的测试用假 AI。 */
    private class ScriptedClocktowerAI(
        private val seat: Int,
        private val trace: MutableList<String>,
    ) : IAI {
        override var brandName: String = "测试"
        override var company: String = "测试"
        override var modelSet: MutableSet<String> = mutableSetOf()
        override val supportsJsonMode: Boolean = true
        override suspend fun requestModel() = Unit

        @Suppress("DEPRECATION")
        override suspend fun chat(message: String, model: String): String =
            chat(listOf(ChatMessage.user(message)), model)

        override suspend fun chat(
            messages: List<ChatMessage>,
            model: String,
            systemPrompt: String?,
            enableThinking: Boolean,
            jsonMode: Boolean,
            webSearch: Boolean,
        ): String {
            val sys = systemPrompt.orEmpty()
            val user = messages.lastOrNull()?.content.orEmpty()
            if (!jsonMode && !sys.contains("【输出要求】")) {
                return if (user.contains("私聊")) {
                    "我是 $seat 号，咱们先核对一下彼此视角。"
                } else {
                    "我是 $seat 号，支持今天先投 5 号出局看看局势。"
                }
            }
            val actionPart = sys.substringAfterLast("行动说明：", "")
            val resp = when {
                sys.contains("target 可填 null") && actionPart.contains("自由私聊") -> {
                    if (seat == 1 && trace.none { it.contains("找2号私聊") }) {
                        """{"target":2,"reason":"找2号私聊"}"""
                    } else {
                        """{"target":null,"reason":"暂不私聊"}"""
                    }
                }
                sys.contains("target 可填 null") && actionPart.contains("【猎手】") ->
                    """{"target":null,"reason":"再观察一轮"}"""
                sys.contains("target 可填 null") && actionPart.contains("提名阶段") -> {
                    if (seat == 1) """{"target":5,"reason":"提名5号"}""" else """{"target":null,"reason":"弃权不提名"}"""
                }
                sys.contains("target 必须是整数") -> {
                    val nums = Regex("""只能从以下座位号中选择：([0-9, ]+)""").find(sys)?.groupValues?.get(1)
                        ?.split(",")?.mapNotNull { it.trim().toIntOrNull() }.orEmpty()
                    val picked = nums.firstOrNull { it != seat } ?: nums.firstOrNull() ?: 1
                    """{"target":$picked,"reason":"测试选择"}"""
                }
                sys.contains("是否同意进入私聊") ->
                    """{"accept":true,"reason":"同意私聊"}"""
                sys.contains("是否投出赞成处决票") -> {
                    val yes = seat != 5
                    """{"vote":$yes,"reason":"表态"}"""
                }
                else -> """{"vote":false,"reason":"默认"}"""
            }
            trace += "seat=$seat json=$jsonMode action=${sys.substringAfterLast("行动说明：", sys.takeLast(80)).take(30)} -> $resp"
            return resp
        }

        override fun chatStream(
            messages: List<ChatMessage>,
            model: String,
            systemPrompt: String?,
            enableThinking: Boolean,
            jsonMode: Boolean,
            webSearch: Boolean,
        ): Flow<ChatDelta> = flow {
            val text = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch)
            emit(ChatDelta(content = text))
        }
    }

    @Test
    fun `完整跑通首夜、白天私聊隔离、广场公聊与顺时针投票处决恶魔获胜`() = runBlocking {
        val players = listOf(
            ClocktowerRole.WASHERWOMAN,
            ClocktowerRole.EMPATH,
            ClocktowerRole.SOLDIER,
            ClocktowerRole.POISONER,
            ClocktowerRole.IMP,
        ).mapIndexed { idx, role ->
            ClocktowerPlayer(
                seat = idx + 1,
                friendId = "f${idx + 1}",
                name = "P${idx + 1}",
                trueRole = role,
                effectiveRole = role,
                apparentRole = role,
            )
        }
        val initial = ClocktowerTable(game = ClocktowerGame(players = players))
        val trace = mutableListOf<String>()
        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                friendId = p.friendId,
                model = "mock",
                thinkingEnabled = false,
                ai = ScriptedClocktowerAI(p.seat, trace),
            )
        }
        val director = ClocktowerDirector(
            agents = agents,
            random = Random(7),
            pacing = TablePacing(TableTurnLimit.FAST),
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
        )

        val finalTable = director.play(initial)
        assertTrue("首日全票处决5号小恶魔后善良阵营获胜: ${finalTable.game.publicHistory}", finalTable.game.isFinished)
        assertEquals(
            "trace=${trace.take(25)} history=${finalTable.game.publicHistory}",
            ClocktowerWinner.GOOD,
            finalTable.game.winner,
        )

        // 验证私聊配对广播与严格隔离：公开历史播报 1↔2 配对，但 WHISPER 内容仅 1、2 号可见
        assertTrue(
            "应当有自由私聊配对说书人播报",
            finalTable.transcript.any {
                it.kind == ClocktowerMsgKind.STORYTELLER && it.text.contains("自由私聊配对") && it.text.contains("1号↔2号")
            },
        )
        val whispers = finalTable.transcript.filter { it.kind == ClocktowerMsgKind.WHISPER }
        assertTrue("应当发生了 1↔2 私聊", whispers.isNotEmpty())
        assertTrue(whispers.all { it.visibility == TableVisibility.Participants(setOf(1, 2)) })
        assertTrue(finalTable.transcriptFor(1).any { it.kind == ClocktowerMsgKind.WHISPER })
        assertTrue(finalTable.transcriptFor(2).any { it.kind == ClocktowerMsgKind.WHISPER })
        assertFalse("3 号绝不能看到 1 与 2 的私聊", finalTable.transcriptFor(3).any { it.kind == ClocktowerMsgKind.WHISPER })

        val promptFor3 = ClocktowerPrompt.buildConversation(finalTable, 3, "轮到你").single().content
        assertFalse("3 号构造上下文里不能含私聊文本", promptFor3.contains("[私聊"))

        val minionNightSecrets = finalTable.transcriptFor(4).filter {
            it.phase == ClocktowerPhase.FIRST_NIGHT && it.kind == ClocktowerMsgKind.NIGHT_SECRET
        }
        assertTrue(
            "投毒者(4号)首夜应当先收到爪牙互认密信并获知小恶魔为5号",
            minionNightSecrets.any { it.text.contains("爪牙互认") && it.text.contains("5号") },
        )
        val demonNightSecrets = finalTable.transcriptFor(5).filter {
            it.phase == ClocktowerPhase.FIRST_NIGHT && it.kind == ClocktowerMsgKind.NIGHT_SECRET
        }
        assertTrue(
            "小恶魔(5号)首夜应当获知爪牙队友为4号",
            demonNightSecrets.any { it.text.contains("4号") },
        )
    }

    @Test
    fun `黄昏处决阶段在入夜前停驻并播报黄昏公告`() = runBlocking {
        val players = listOf(
            ClocktowerRole.WASHERWOMAN,
            ClocktowerRole.EMPATH,
            ClocktowerRole.SOLDIER,
            ClocktowerRole.POISONER,
            ClocktowerRole.IMP,
        ).mapIndexed { idx, role ->
            ClocktowerPlayer(
                seat = idx + 1,
                friendId = "f${idx + 1}",
                name = "P${idx + 1}",
                trueRole = role,
                effectiveRole = role,
                apparentRole = role,
            )
        }
        // 直接从第 1 天黄昏结算开始（无人在处决台 -> 平安黄昏后入第 2 夜）
        val duskStart = ClocktowerTable(
            game = ClocktowerGame(
                day = 1,
                phase = ClocktowerPhase.DUSK_EXECUTION,
                players = players,
            ),
        )
        val seenPhases = mutableListOf<ClocktowerPhase>()
        val transcriptSnapshots = mutableListOf<ClocktowerTable>()
        val trace = mutableListOf<String>()
        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                friendId = p.friendId,
                model = "mock",
                thinkingEnabled = false,
                ai = ScriptedClocktowerAI(p.seat, trace),
            )
        }
        val director = ClocktowerDirector(
            agents = agents,
            random = Random(3),
            pacing = TablePacing(TableTurnLimit.FAST),
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
            onProgress = { p -> seenPhases += p.phase },
            onTranscript = { t -> transcriptSnapshots += t },
        )

        val endTable = director.play(duskStart)
        assertTrue(endTable.game.isFinished)
        assertTrue("应当经历过黄昏处决阶段进度回调", ClocktowerPhase.DUSK_EXECUTION in seenPhases)
        val duskAnnouncementSnapshot = transcriptSnapshots.firstOrNull { snap ->
            snap.transcript.any { it.phase == ClocktowerPhase.DUSK_EXECUTION && it.text.contains("黄昏") }
        }
        assertTrue(
            "黄昏公告应当在保持 DUSK_EXECUTION 阶段时先行上屏播报",
            duskAnnouncementSnapshot != null && duskAnnouncementSnapshot.game.phase == ClocktowerPhase.DUSK_EXECUTION,
        )
    }

    @Test
    fun `自由公聊接麦调度优先让被点名玩家反驳且保证每人至少发言一次`() {
        val players = listOf(
            ClocktowerRole.WASHERWOMAN,
            ClocktowerRole.EMPATH,
            ClocktowerRole.SOLDIER,
            ClocktowerRole.POISONER,
            ClocktowerRole.IMP,
        ).mapIndexed { idx, role ->
            ClocktowerPlayer(
                seat = idx + 1,
                friendId = "f${idx + 1}",
                name = "P${idx + 1}",
                trueRole = role,
                effectiveRole = role,
                apparentRole = role,
                isHuman = idx == 0,
            )
        }

        val mentions = extractMentionedSeats("1号点名 5号 和 3 号，也说说1号自己", setOf(1, 2, 3, 4, 5), excludeSeat = 1)
        assertEquals(listOf(5, 3), mentions)

        val spoken = mutableMapOf(2 to 1)
        assertEquals(5, pickNextPublicSpeaker(players, spoken, pendingMentions = listOf(5), lastSpeaker = 2))
        assertEquals(3, pickNextPublicSpeaker(players, spoken, pendingMentions = mentions, lastSpeaker = 2))

        val allOnce = mapOf(2 to 1, 3 to 1, 4 to 1, 5 to 1)
        assertNull(pickNextPublicSpeaker(players, allOnce, pendingMentions = emptyList(), lastSpeaker = 5))
        assertEquals(4, pickNextPublicSpeaker(players, allOnce, pendingMentions = listOf(4), lastSpeaker = 5))
    }

    @Test
    fun `人类可在自由公聊随时插话并提前敲钟进提名且产生陈词辩护`() = runBlocking {
        val players = listOf(
            ClocktowerRole.WASHERWOMAN,
            ClocktowerRole.EMPATH,
            ClocktowerRole.SOLDIER,
            ClocktowerRole.POISONER,
            ClocktowerRole.IMP,
        ).mapIndexed { idx, role ->
            ClocktowerPlayer(
                seat = idx + 1,
                friendId = "f${idx + 1}",
                name = "P${idx + 1}",
                trueRole = role,
                effectiveRole = role,
                apparentRole = role,
                isHuman = idx == 0,
            )
        }
        val initial = ClocktowerTable(
            game = ClocktowerGame(
                day = 1,
                phase = ClocktowerPhase.DAY_PUBLIC,
                players = players,
            ),
        )
        val controls = ClocktowerLiveControls()
        val sentHuman = AtomicBoolean(false)
        val advanced = AtomicBoolean(false)
        val trace = mutableListOf<String>()
        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                friendId = p.friendId,
                model = "mock",
                thinkingEnabled = false,
                ai = object : IAI {
                    override var brandName: String = "测试"
                    override var company: String = "测试"
                    override var modelSet: MutableSet<String> = mutableSetOf()
                    override val supportsJsonMode: Boolean = true
                    override suspend fun requestModel() = Unit

                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String): String =
                        chat(listOf(ChatMessage.user(message)), model)

                    override suspend fun chat(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): String {
                        val sys = systemPrompt.orEmpty()
                        val user = messages.lastOrNull()?.content.orEmpty()
                        return when {
                            !jsonMode && !sys.contains("【输出要求】") ->
                                "${p.seat}号回应：我立场干净。"
                            sys.contains("是否投出赞成处决票") || user.contains("是否投赞成票") ->
                                if (p.seat != 5) """{"vote":true,"reason":"处决5号"}""" else """{"vote":false,"reason":"反对"}"""
                            user.contains("提名阶段") ->
                                if (p.seat == 2) """{"target":5,"reason":"2号提名5号"}""" else """{"target":null,"reason":"跳过"}"""
                            else -> """{"target":null,"reason":"跳过"}"""
                        }
                    }

                    override fun chatStream(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): Flow<ChatDelta> = flow {
                        emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch)))
                    }
                }.also { if (p.seat == 1) trace += "human_seat_mock_unused_for_open_floor" },
            )
        }
        val director = ClocktowerDirector(
            agents = agents,
            random = Random(11),
            pacing = TablePacing(TableTurnLimit.FAST),
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
            controls = controls,
            publicDurationMs = 15_000L,
            onProgress = { prog ->
                trace += "prog:${prog.phase}:d${prog.day}:${prog.seat}:${prog.note}"
                if (prog.phase == ClocktowerPhase.DAY_PUBLIC &&
                    prog.note?.contains("自由讨论中") == true &&
                    sentHuman.compareAndSet(false, true)
                ) {
                    controls.sendPublicSpeech("请 5号 解释一下你的夜晚行动！")
                }
            },
            onTranscript = { t ->
                val last = t.transcript.lastOrNull()
                trace += "msg:${last?.phase}:d${last?.day}:s${last?.seat}:${last?.kind}"
                val publicMsgs = t.transcript.filter { it.phase == ClocktowerPhase.DAY_PUBLIC && it.kind == ClocktowerMsgKind.SPEECH }
                val idxHuman = publicMsgs.indexOfFirst { it.seat == 1 }
                if (idxHuman >= 0 &&
                    publicMsgs.drop(idxHuman + 1).any { it.seat == 5 } &&
                    advanced.compareAndSet(false, true)
                ) {
                    trace += "advancePhase_called"
                    controls.advancePhase()
                }
            },
        )

        val finalTable = try {
            withTimeout(5_000L) {
                director.play(initial)
            }
        } catch (t: Throwable) {
            throw AssertionError("Timeout/Fail with trace=${trace.joinToString(" | ")}", t)
        }
        assertTrue(finalTable.game.isFinished)
        val dayPublicSpeeches = finalTable.transcript.filter {
            it.phase == ClocktowerPhase.DAY_PUBLIC && it.kind == ClocktowerMsgKind.SPEECH
        }
        val idxHuman = dayPublicSpeeches.indexOfFirst { it.seat == 1 }
        assertTrue("人类公聊插话应当入录", idxHuman >= 0)
        assertTrue("被人类点名的 5 号应当在之后立即反驳", dayPublicSpeeches.drop(idxHuman + 1).any { it.seat == 5 })

        val voteSpeeches = finalTable.transcript.filter {
            it.phase == ClocktowerPhase.DAY_VOTE && it.kind == ClocktowerMsgKind.SPEECH
        }
        assertTrue("提名后应当包含提名陈词与被提名者辩护", voteSpeeches.any { it.seat == 2 } && voteSpeeches.any { it.seat == 5 })
        assertTrue(
            "提名陈词进度应当标注当前被提名对象 5 号",
            trace.any { it.startsWith("prog:DAY_VOTE:d1:2:") && it.contains("5号") },
        )
    }

    @Test
    fun `复盘魔典包含版型全部22个角色并准确区分对局中与对局外身份`() {
        val players = listOf(
            ClocktowerPlayer(
                seat = 1,
                friendId = "f1",
                name = "P1",
                trueRole = ClocktowerRole.DRUNK,
                effectiveRole = ClocktowerRole.DRUNK,
                apparentRole = ClocktowerRole.WASHERWOMAN,
            ),
            ClocktowerPlayer(
                seat = 2,
                friendId = "f2",
                name = "P2",
                trueRole = ClocktowerRole.EMPATH,
                effectiveRole = ClocktowerRole.EMPATH,
                apparentRole = ClocktowerRole.EMPATH,
            ),
            ClocktowerPlayer(
                seat = 3,
                friendId = "f3",
                name = "P3",
                trueRole = ClocktowerRole.SOLDIER,
                effectiveRole = ClocktowerRole.SOLDIER,
                apparentRole = ClocktowerRole.SOLDIER,
            ),
            ClocktowerPlayer(
                seat = 4,
                friendId = "f4",
                name = "P4",
                trueRole = ClocktowerRole.POISONER,
                effectiveRole = ClocktowerRole.POISONER,
                apparentRole = ClocktowerRole.POISONER,
            ),
            ClocktowerPlayer(
                seat = 5,
                friendId = "f5",
                name = "P5",
                trueRole = ClocktowerRole.IMP,
                effectiveRole = ClocktowerRole.IMP,
                apparentRole = ClocktowerRole.IMP,
            ),
        )
        val game = ClocktowerGame(
            players = players,
            demonBluffs = listOf(ClocktowerRole.MONK, ClocktowerRole.CHEF, ClocktowerRole.INVESTIGATOR),
        )
        val reviewRoles = buildClocktowerReviewScriptRoles(game)
        assertEquals(ClocktowerSetupRules.rolesFor(game.script).size, reviewRoles.size)

        val inPlayKeys = reviewRoles.filter { it.isInPlay }.map { it.key }.toSet()
        assertEquals(setOf("DRUNK", "EMPATH", "SOLDIER", "POISONER", "IMP"), inPlayKeys)

        val drunkRole = reviewRoles.first { it.key == "DRUNK" }
        assertEquals(listOf(1), drunkRole.inGameSeats)

        val washerwoman = reviewRoles.first { it.key == "WASHERWOMAN" }
        assertFalse(washerwoman.isInPlay)
        assertTrue(washerwoman.isDrunkDisguise)

        val monk = reviewRoles.first { it.key == "MONK" }
        assertFalse(monk.isInPlay)
        assertTrue(monk.isDemonBluff)
    }

    @Test
    fun `私聊配对优先双向互选与人类发起邀请`() {
        val invites = listOf(
            1 to 5,
            2 to 4,
            3 to 5,
            4 to null,
            5 to 3,
            6 to 4,
        )
        val proposals = matchWhisperProposals(
            invites = invites,
            blockedPartners = emptyMap(),
            humanSeats = setOf(6),
            maxRooms = 4,
        )
        assertEquals(
            listOf(
                WhisperInviteProposal(initiator = 3, target = 5, mutual = true),
                WhisperInviteProposal(initiator = 6, target = 4, mutual = false),
            ),
            proposals,
        )
    }

    @Test
    fun `私聊单向邀请被婉拒时不进密室而双向互选直接进密室`() = runBlocking {
        val players = listOf(
            ClocktowerRole.WASHERWOMAN,
            ClocktowerRole.EMPATH,
            ClocktowerRole.SOLDIER,
            ClocktowerRole.POISONER,
            ClocktowerRole.IMP,
        ).mapIndexed { idx, role ->
            ClocktowerPlayer(
                seat = idx + 1,
                friendId = "f${idx + 1}",
                name = "P${idx + 1}",
                trueRole = role,
                effectiveRole = role,
                apparentRole = role,
            )
        }
        val initial = ClocktowerTable(
            game = ClocktowerGame(day = 1, phase = ClocktowerPhase.DAY_WHISPER, players = players),
        )
        val confirmAskedSeats = mutableListOf<Int>()
        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                friendId = p.friendId,
                model = "mock",
                thinkingEnabled = false,
                ai = object : IAI {
                    override var brandName: String = "测试"
                    override var company: String = "测试"
                    override var modelSet: MutableSet<String> = mutableSetOf()
                    override val supportsJsonMode: Boolean = true
                    override suspend fun requestModel() = Unit

                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String): String =
                        chat(listOf(ChatMessage.user(message)), model)

                    override suspend fun chat(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): String {
                        val sys = systemPrompt.orEmpty()
                        val actionPart = sys.substringAfterLast("行动说明：", "")
                        return when {
                            !jsonMode && !sys.contains("【输出要求】") ->
                                "${p.seat}号密室交谈：互通视角。"
                            sys.contains("是否同意进入私聊") -> {
                                confirmAskedSeats += p.seat
                                """{"accept":false,"reason":"暂不想聊"}"""
                            }
                            sys.contains("target 可填 null") && actionPart.contains("自由私聊") -> when (p.seat) {
                                1 -> """{"target":2,"reason":"邀2号"}"""
                                3 -> """{"target":4,"reason":"找4号互聊"}"""
                                4 -> """{"target":3,"reason":"也想找3号"}"""
                                else -> """{"target":null,"reason":"跳过"}"""
                            }
                            sys.contains("是否投出赞成处决票") ->
                                if (p.seat != 5) """{"vote":true,"reason":"处决"}""" else """{"vote":false,"reason":"反对"}"""
                            sys.contains("target 可填 null") && actionPart.contains("提名阶段") ->
                                if (p.seat == 1) """{"target":5,"reason":"提名5号"}""" else """{"target":null,"reason":"跳过"}"""
                            else -> """{"target":null,"reason":"跳过"}"""
                        }
                    }

                    override fun chatStream(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): Flow<ChatDelta> = flow {
                        emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch)))
                    }
                },
            )
        }
        val director = ClocktowerDirector(
            agents = agents,
            random = Random(5),
            pacing = TablePacing(TableTurnLimit.FAST),
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
            whisperMaxRounds = 1,
        )
        val endTable = director.play(initial)
        assertEquals(listOf(2), confirmAskedSeats)
        assertTrue(
            "应当播报 2 号婉拒了 1 号",
            endTable.transcript.any {
                it.kind == ClocktowerMsgKind.STORYTELLER && it.text.contains("2号婉拒了1号")
            },
        )
        assertTrue(
            "3↔4 双向互选应当直接成房",
            endTable.transcript.any {
                it.kind == ClocktowerMsgKind.STORYTELLER && it.text.contains("3号↔4号(双向)")
            },
        )
        val whispers = endTable.transcript.filter { it.kind == ClocktowerMsgKind.WHISPER }
        assertEquals(listOf(3, 3, 4, 4), whispers.mapNotNull { it.seat }.sorted())
        assertEquals(4, whispers.size)
    }

    @Test
    fun `私聊与公聊限时到来时不截断首轮发言与已建密室并写明胜负规则`() = runBlocking {
        val players = listOf(
            ClocktowerRole.WASHERWOMAN,
            ClocktowerRole.EMPATH,
            ClocktowerRole.SOLDIER,
            ClocktowerRole.POISONER,
            ClocktowerRole.IMP,
        ).mapIndexed { idx, role ->
            ClocktowerPlayer(
                seat = idx + 1,
                friendId = "f${idx + 1}",
                name = "P${idx + 1}",
                trueRole = role,
                effectiveRole = role,
                apparentRole = role,
            )
        }
        val initial = ClocktowerTable(
            game = ClocktowerGame(day = 1, phase = ClocktowerPhase.DAY_WHISPER, players = players),
        )
        val sysPrompt = ClocktowerPrompt.buildSystemPrompt(initial.game, seat = 4)
        assertTrue(sysPrompt.contains("【本局人数与阵营配置规则】"))
        assertTrue(sysPrompt.contains("3 名镇民、0 名外来者"))
        assertTrue(sysPrompt.contains("1 名爪牙、1 名恶魔"))
        assertTrue(sysPrompt.contains("【男爵】会使外来者 +2、镇民 -2"))
        assertTrue(sysPrompt.contains("【胜负与核心规则】"))
        assertTrue(sysPrompt.contains("小恶魔死亡") && sysPrompt.contains("不超过 2 人") && sysPrompt.contains("圣徒"))

        val players8 = (1..8).map { i ->
            val r = when (i) {
                1 -> ClocktowerRole.WASHERWOMAN
                2 -> ClocktowerRole.EMPATH
                3 -> ClocktowerRole.FORTUNE_TELLER
                4 -> ClocktowerRole.MONK
                5 -> ClocktowerRole.SLAYER
                6 -> ClocktowerRole.BUTLER
                7 -> ClocktowerRole.POISONER
                else -> ClocktowerRole.IMP
            }
            ClocktowerPlayer(i, "e$i", "E$i", trueRole = r, effectiveRole = r, apparentRole = r)
        }
        val prompt8 = ClocktowerPrompt.buildSystemPrompt(ClocktowerGame(players = players8), seat = 1)
        assertTrue(prompt8.contains("本局为 8 人《暗流涌动》"))
        assertTrue(prompt8.contains("5 名镇民、1 名外来者"))
        assertTrue(prompt8.contains("1 名爪牙、1 名恶魔"))
        var sawVoteAlert = false
        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                friendId = p.friendId,
                model = "mock",
                thinkingEnabled = false,
                ai = object : IAI {
                    override var brandName: String = "测试"
                    override var company: String = "测试"
                    override var modelSet: MutableSet<String> = mutableSetOf()
                    override val supportsJsonMode: Boolean = true
                    override suspend fun requestModel() = Unit

                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String): String =
                        chat(listOf(ChatMessage.user(message)), model)

                    override suspend fun chat(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): String {
                        val sys = systemPrompt.orEmpty()
                        val user = messages.lastOrNull()?.content.orEmpty()
                        val actionPart = sys.substringAfterLast("行动说明：", "")
                        // 每个回合故意延迟 320ms，使 1000ms 限时在第 1 轮途中过期
                        delay(320L)
                        return when {
                            !jsonMode && !sys.contains("【输出要求】") ->
                                "${p.seat}号按时发声。"
                            sys.contains("target 可填 null") && actionPart.contains("自由私聊") -> when (p.seat) {
                                1 -> """{"target":2,"reason":"邀2号"}"""
                                2 -> """{"target":1,"reason":"互找1号"}"""
                                else -> """{"target":null,"reason":"跳过"}"""
                            }
                            sys.contains("是否投出赞成处决票") -> {
                                if (user.contains("阵营警报")) sawVoteAlert = true
                                if (p.seat != 5) """{"vote":true,"reason":"投票"}""" else """{"vote":false,"reason":"反对"}"""
                            }
                            sys.contains("target 可填 null") && actionPart.contains("提名阶段") ->
                                if (p.seat == 1) """{"target":5,"reason":"提名5号"}""" else """{"target":null,"reason":"跳过"}"""
                            else -> """{"target":null,"reason":"跳过"}"""
                        }
                    }

                    override fun chatStream(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): Flow<ChatDelta> = flow {
                        emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch)))
                    }
                },
            )
        }
        val director = ClocktowerDirector(
            agents = agents,
            random = Random(9),
            pacing = TablePacing(TableTurnLimit.FAST),
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
            whisperDurationMs = 1_000L,
            whisperMaxRounds = 2,
            publicDurationMs = 1_000L,
        )
        val endTable = director.play(initial)
        assertTrue(endTable.game.isFinished)

        val whispers = endTable.transcript.filter { it.kind == ClocktowerMsgKind.WHISPER }
        assertEquals("即使 1s 私聊计时器已到，已开启的 1↔2 密室双方都应聊完两轮", listOf(1, 1, 2, 2), whispers.mapNotNull { it.seat }.sorted())

        val day1PublicSpeakers = endTable.transcript
            .filter { it.day == 1 && it.phase == ClocktowerPhase.DAY_PUBLIC && it.kind == ClocktowerMsgKind.SPEECH }
            .mapNotNull { it.seat }
            .toSet()
        assertEquals("即使 1s 公聊计时器已到，第1轮全员仍应发完保底首轮言", setOf(1, 2, 3, 4, 5), day1PublicSpeakers)
        assertTrue("投票时不再注入保恶魔保姆式提示", !sawVoteAlert)
    }

    @Test
    fun `私聊每间密室聊完即移出活跃密室列表不再展示已离开玩家`() = runBlocking {
        val players = listOf(
            ClocktowerRole.WASHERWOMAN,
            ClocktowerRole.EMPATH,
            ClocktowerRole.SOLDIER,
            ClocktowerRole.POISONER,
            ClocktowerRole.IMP,
        ).mapIndexed { idx, role ->
            ClocktowerPlayer(
                seat = idx + 1,
                friendId = "f${idx + 1}",
                name = "P${idx + 1}",
                trueRole = role,
                effectiveRole = role,
                apparentRole = role,
            )
        }
        val initial = ClocktowerTable(
            game = ClocktowerGame(day = 1, phase = ClocktowerPhase.DAY_WHISPER, players = players),
        )
        val observedActiveSnapshots = mutableListOf<List<Pair<Int, Int>>>()
        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                friendId = p.friendId,
                model = "mock",
                thinkingEnabled = false,
                ai = object : IAI {
                    override var brandName: String = "测试"
                    override var company: String = "测试"
                    override var modelSet: MutableSet<String> = mutableSetOf()
                    override val supportsJsonMode: Boolean = true
                    override suspend fun requestModel() = Unit

                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String): String =
                        chat(listOf(ChatMessage.user(message)), model)

                    override suspend fun chat(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): String {
                        val sys = systemPrompt.orEmpty()
                        val actionPart = sys.substringAfterLast("行动说明：", "")
                        // 让 3↔4 略慢于 1↔2，可观测到 1↔2 先离开密室
                        if (!jsonMode && !sys.contains("【输出要求】") && (p.seat == 3 || p.seat == 4)) {
                            delay(120L)
                        }
                        return when {
                            !jsonMode && !sys.contains("【输出要求】") -> "${p.seat}号密谈。"
                            sys.contains("target 可填 null") && actionPart.contains("自由私聊") -> when (p.seat) {
                                1 -> """{"target":2,"reason":"1找2"}"""
                                2 -> """{"target":1,"reason":"2找1"}"""
                                3 -> """{"target":4,"reason":"3找4"}"""
                                4 -> """{"target":3,"reason":"4找3"}"""
                                else -> """{"target":null,"reason":"跳过"}"""
                            }
                            sys.contains("是否投出赞成处决票") ->
                                if (p.seat != 5) """{"vote":true,"reason":"投票"}""" else """{"vote":false,"reason":"反对"}"""
                            sys.contains("target 可填 null") && actionPart.contains("提名阶段") ->
                                if (p.seat == 1) """{"target":5,"reason":"提名5号"}""" else """{"target":null,"reason":"跳过"}"""
                            else -> """{"target":null,"reason":"跳过"}"""
                        }
                    }

                    override fun chatStream(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): Flow<ChatDelta> = flow {
                        emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch)))
                    }
                },
            )
        }
        val director = ClocktowerDirector(
            agents = agents,
            random = Random(3),
            pacing = TablePacing(TableTurnLimit.FAST),
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
            whisperMaxRounds = 1,
            onProgress = { prog ->
                if (prog.phase == ClocktowerPhase.DAY_WHISPER) {
                    observedActiveSnapshots += prog.activePairs
                }
            },
        )
        val endTable = director.play(initial)
        assertTrue(endTable.game.isFinished)
        assertTrue("开聊时两间密室应同时存在", observedActiveSnapshots.any { it.containsAll(listOf(1 to 2, 3 to 4)) })
        assertTrue("1↔2 先离开后应只剩 3↔4", observedActiveSnapshots.any { it == listOf(3 to 4) })
        assertTrue("全员离开密室后 activePairs 应清空", observedActiveSnapshots.lastOrNull()?.isEmpty() == true)
    }

    @Test
    fun `白天私聊不限制每人仅进一次，可多轮与新老对象反复进入私聊`() = runBlocking {
        val players = listOf(
            ClocktowerRole.WASHERWOMAN,
            ClocktowerRole.EMPATH,
            ClocktowerRole.SOLDIER,
            ClocktowerRole.POISONER,
            ClocktowerRole.IMP,
        ).mapIndexed { idx, role ->
            ClocktowerPlayer(
                seat = idx + 1,
                friendId = "f${idx + 1}",
                name = "P${idx + 1}",
                trueRole = role,
                effectiveRole = role,
                apparentRole = role,
            )
        }
        val initial = ClocktowerTable(
            game = ClocktowerGame(day = 1, phase = ClocktowerPhase.DAY_WHISPER, players = players),
        )
        val pickRoundBySeat = mutableMapOf<Int, Int>()
        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                friendId = p.friendId,
                model = "mock",
                thinkingEnabled = false,
                ai = object : IAI {
                    override var brandName: String = "测试"
                    override var company: String = "测试"
                    override var modelSet: MutableSet<String> = mutableSetOf()
                    override val supportsJsonMode: Boolean = true
                    override suspend fun requestModel() = Unit

                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String): String =
                        chat(listOf(ChatMessage.user(message)), model)

                    override suspend fun chat(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): String {
                        val sys = systemPrompt.orEmpty()
                        val actionPart = sys.substringAfterLast("行动说明：", "")
                        return when {
                            !jsonMode && !sys.contains("【输出要求】") -> "${p.seat}号再聊一句。"
                            sys.contains("target 可填 null") && actionPart.contains("自由私聊") -> {
                                val r = (pickRoundBySeat[p.seat] ?: 0) + 1
                                pickRoundBySeat[p.seat] = r
                                when (r) {
                                    1, 2 -> when (p.seat) {
                                        1 -> """{"target":2,"reason":"再次核对2号"}"""
                                        2 -> """{"target":1,"reason":"再次核对1号"}"""
                                        else -> """{"target":null,"reason":"跳过"}"""
                                    }
                                    3 -> when (p.seat) {
                                        1 -> """{"target":3,"reason":"换找3号"}"""
                                        3 -> """{"target":1,"reason":"互找1号"}"""
                                        else -> """{"target":null,"reason":"跳过"}"""
                                    }
                                    else -> """{"target":null,"reason":"回广场"}"""
                                }
                            }
                            sys.contains("是否投出赞成处决票") ->
                                if (p.seat != 5) """{"vote":true,"reason":"投票"}""" else """{"vote":false,"reason":"反对"}"""
                            sys.contains("target 可填 null") && actionPart.contains("提名阶段") ->
                                if (p.seat == 1) """{"target":5,"reason":"提名5号"}""" else """{"target":null,"reason":"跳过"}"""
                            else -> """{"target":null,"reason":"跳过"}"""
                        }
                    }

                    override fun chatStream(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): Flow<ChatDelta> = flow {
                        emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch)))
                    }
                },
            )
        }
        val director = ClocktowerDirector(
            agents = agents,
            random = Random(6),
            pacing = TablePacing(TableTurnLimit.FAST),
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
            whisperDurationMs = 30_000L,
        )
        val endTable = director.play(initial)
        assertTrue(endTable.game.isFinished)

        val day1Seat1Whispers = endTable.transcript.filter {
            it.day == 1 && it.kind == ClocktowerMsgKind.WHISPER && it.seat == 1
        }
        assertEquals("1 号应当能在第 1 天进入 3 次密室（每次最多 2 轮共 6 条）", 6, day1Seat1Whispers.size)
        val seat2Whispers = endTable.transcript.filter {
            it.day == 1 && it.kind == ClocktowerMsgKind.WHISPER && it.seat == 2
        }
        assertEquals(4, seat2Whispers.size)
        val seat3Whispers = endTable.transcript.filter {
            it.day == 1 && it.kind == ClocktowerMsgKind.WHISPER && it.seat == 3
        }
        assertEquals(2, seat3Whispers.size)
    }

    @Test
    fun `sanitizeClocktowerSpeech 正确剥离控制标签与系统历史前缀并保留真实发言`() {
        assertEquals(
            "1号守鸦人，白天没信息。",
            sanitizeClocktowerSpeech(
                raw = "<thinking_mode>extended</thinking_mode>\n\n1号守鸦人，白天没信息。",
                seat = 8,
                name = "小恬",
            ),
        )
        assertEquals(
            "8号已死，幽灵票只有一枚。",
            sanitizeClocktowerSpeech(
                raw = "说书人已结算你的发言。当前局面记录如下：\n\n第2天(广场公聊) [8号 小恬]：8号已死，幽灵票只有一枚。",
                seat = 8,
                name = "小恬",
            ),
        )
        assertEquals(
            "夜之魔女的账本从不落空。",
            sanitizeClocktowerSpeech(
                raw = "<think>内心盘算一下</think>\n**10号 夜澄·广场插话：** 夜之魔女的账本从不落空。",
                seat = 10,
                name = "夜澄",
            ),
        )
    }

    @Test
    fun `自由发言超时准确记录到TablePacing并通过关思考收尾恢复真实发言`() = runBlocking {
        val players = listOf(
            ClocktowerRole.WASHERWOMAN,
            ClocktowerRole.EMPATH,
            ClocktowerRole.SOLDIER,
            ClocktowerRole.POISONER,
            ClocktowerRole.IMP,
        ).mapIndexed { idx, role ->
            ClocktowerPlayer(
                seat = idx + 1,
                friendId = "f${idx + 1}",
                name = "P${idx + 1}",
                trueRole = role,
                effectiveRole = role,
                apparentRole = role,
            )
        }
        val initial = ClocktowerTable(
            game = ClocktowerGame(
                day = 1,
                phase = ClocktowerPhase.FIRST_NIGHT,
                players = players,
                demonBluffs = listOf(ClocktowerRole.CHEF, ClocktowerRole.MONK, ClocktowerRole.MAYOR),
            ),
        )
        var concludeCalled = false
        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                friendId = p.friendId,
                model = "mock",
                thinkingEnabled = p.seat == 1,
                ai = object : IAI {
                    override var brandName = "测试"
                    override var company = "测试"
                    override var modelSet = mutableSetOf<String>()
                    override val supportsJsonMode: Boolean = true
                    override suspend fun requestModel() = Unit
                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String) =
                        chat(listOf(ChatMessage.user(message)), model)

                    override suspend fun chat(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): String {
                        val sys = systemPrompt.orEmpty()
                        val lastUser = messages.lastOrNull()?.content.orEmpty()
                        if (!jsonMode && lastUser.contains("思考时间到此为止")) {
                            concludeCalled = true
                            assertFalse("收尾请求必须关闭思考", enableThinking)
                            return "我经过推理认为 5 号最可疑，建议今天优先处决 5 号。"
                        }
                        if (!jsonMode && !sys.contains("【输出要求】")) {
                            return "我是 ${p.seat} 号，支持投 5 号。"
                        }
                        val actionPart = sys.substringAfterLast("行动说明：", "")
                        return when {
                            sys.contains("target 必须是整数") -> {
                                val nums = Regex("""只能从以下座位号中选择：([0-9, ]+)""").find(sys)?.groupValues?.get(1)
                                    ?.split(",")?.mapNotNull { it.trim().toIntOrNull() }.orEmpty()
                                """{"target":${nums.firstOrNull { it != p.seat } ?: 1},"reason":"测试"}"""
                            }
                            sys.contains("target 可填 null") && actionPart.contains("自由私聊") ->
                                """{"target":null,"reason":"直接公聊"}"""
                            sys.contains("target 可填 null") && actionPart.contains("提名阶段") ->
                                if (p.seat == 1) """{"target":5,"reason":"提名5号"}""" else """{"target":null,"reason":"弃权"}"""
                            sys.contains("是否投出赞成处决票") ->
                                if (p.seat != 5) """{"vote":true,"reason":"赞成"}""" else """{"vote":false,"reason":"反对"}"""
                            else -> """{"target":null,"reason":"跳过"}"""
                        }
                    }

                    override fun chatStream(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): Flow<ChatDelta> = flow {
                        val sys = systemPrompt.orEmpty()
                        if (p.seat == 1 && !jsonMode && !sys.contains("【输出要求】") && enableThinking) {
                            emit(ChatDelta(reasoning = "正在深度排查场上每位玩家的逻辑矛盾，怀疑5号可能是小恶魔……"))
                            delay(500L)
                            emit(ChatDelta(content = "太晚才出来的正文"))
                        } else {
                            emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch)))
                        }
                    }
                },
            )
        }
        val pacing = TablePacing(TableTurnLimit.FAST, disableAfterConsecutiveTimeouts = 1).apply {
            overrideSpeechMs = 120L
            overrideConcludeMs = 2_000L
        }
        val director = ClocktowerDirector(
            agents = agents,
            random = Random(9),
            pacing = pacing,
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
            whisperDurationMs = 5_000L,
        )
        val endTable = director.play(initial)
        assertTrue(endTable.game.isFinished)
        assertTrue("应当触发思考收尾请求", concludeCalled)
        assertTrue("自由发言超时应当记入 TablePacing", (pacing.timings.value[1]?.timeouts ?: 0) >= 1)
        assertTrue("超时达阈值后应当自动关闭 1 号思考", 1 in pacing.allThinkingOff)
        val seat1Speeches = endTable.transcript.filter { it.seat == 1 && it.kind == ClocktowerMsgKind.SPEECH }
        assertTrue(
            "收尾后的发言应当保留真实推理结论而非退化兜底句",
            seat1Speeches.any { it.text.contains("5 号最可疑") },
        )
    }

    @Test
    fun `确定2人密室后若室内两人都同意第3人则升级为3人密室并隔离旁人且支持同伴否决`() = runBlocking {
        val players = listOf(
            ClocktowerRole.WASHERWOMAN,
            ClocktowerRole.EMPATH,
            ClocktowerRole.CHEF,
            ClocktowerRole.SOLDIER,
            ClocktowerRole.POISONER,
            ClocktowerRole.IMP,
        ).mapIndexed { idx, role ->
            ClocktowerPlayer(
                seat = idx + 1,
                friendId = "f${idx + 1}",
                name = "P${idx + 1}",
                trueRole = role,
                effectiveRole = role,
                apparentRole = role,
            )
        }
        val initial = ClocktowerTable(
            game = ClocktowerGame(
                day = 1,
                phase = ClocktowerPhase.DAY_WHISPER,
                players = players,
            ),
        )
        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                friendId = p.friendId,
                model = "mock",
                thinkingEnabled = false,
                ai = object : IAI {
                    override var brandName = "测试"
                    override var company = "测试"
                    override var modelSet = mutableSetOf<String>()
                    override val supportsJsonMode = true
                    override suspend fun requestModel() = Unit
                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String) =
                        chat(listOf(ChatMessage.user(message)), model)

                    override suspend fun chat(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): String {
                        val sys = systemPrompt.orEmpty()
                        if (!jsonMode && !sys.contains("【输出要求】")) {
                            return "${p.seat}号密室发言。"
                        }
                        val actionPart = sys.substringAfterLast("行动说明：", "")
                        return when {
                            sys.contains("target 可填 null") && actionPart.contains("第 1 天进入自由私聊阶段") -> {
                                when (p.seat) {
                                    1 -> """{"target":2,"reason":"邀2"}"""
                                    2 -> """{"target":1,"reason":"邀1"}"""
                                    4 -> """{"target":5,"reason":"邀5"}"""
                                    5 -> """{"target":4,"reason":"邀4"}"""
                                    else -> """{"target":null,"reason":"暂留广场"}"""
                                }
                            }
                            sys.contains("target 可填 null") && actionPart.contains("自由私聊") ->
                                """{"target":null,"reason":"结束私聊"}"""
                            sys.contains("target 可填 null") && actionPart.contains("拉第 3 位玩家") -> {
                                when (p.seat) {
                                    1 -> """{"target":3,"reason":"拉3进房"}"""
                                    4 -> """{"target":6,"reason":"想拉6"}"""
                                    else -> """{"target":null,"reason":"不拉人"}"""
                                }
                            }
                            sys.contains("提议邀请 3号") -> """{"accept":true,"reason":"同意3加入"}"""
                            sys.contains("提议邀请 6号") -> """{"accept":false,"reason":"只聊两人"}"""
                            sys.contains("加入他们的 3 人私聊密室") -> """{"accept":true,"reason":"好我来"}"""
                            sys.contains("target 可填 null") && actionPart.contains("提名阶段") ->
                                if (p.seat == 1) """{"target":6,"reason":"提名6"}""" else """{"target":null,"reason":"弃权"}"""
                            sys.contains("是否投出赞成处决票") ->
                                if (p.seat != 6) """{"vote":true,"reason":"处决6"}""" else """{"vote":false,"reason":"自保"}"""
                            else -> """{"target":null,"reason":"跳过"}"""
                        }
                    }

                    override fun chatStream(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): Flow<ChatDelta> = flow {
                        emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch)))
                    }
                },
            )
        }
        val observedRoomsSnapshots = mutableListOf<List<List<Int>>>()
        val director = ClocktowerDirector(
            agents = agents,
            random = Random(3),
            pacing = TablePacing(TableTurnLimit.FAST),
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
            whisperDurationMs = 20_000L,
            onProgress = { prog ->
                if (prog.phase == ClocktowerPhase.DAY_WHISPER && prog.activeRooms.isNotEmpty()) {
                    observedRoomsSnapshots += prog.activeRooms
                }
            },
        )
        val endTable = director.play(initial)
        assertTrue(endTable.game.isFinished)

        val whispersD1 = endTable.transcript.filter { it.day == 1 && it.kind == ClocktowerMsgKind.WHISPER }
        val room123 = whispersD1.filter { it.visibility == TableVisibility.Participants(setOf(1, 2, 3)) }
        assertEquals("1、2、3 应当在同一 3 人密室每人各发 2 条（最多两轮）", listOf(1, 2, 3, 1, 2, 3), room123.mapNotNull { it.seat })
        assertTrue("5 号被同伴否决后 4↔5 维持 2 人密室", whispersD1.any { it.visibility == TableVisibility.Participants(setOf(4, 5)) })
        assertTrue("6 号被 5 号否决后不应加入任何密室", whispersD1.none { it.seat == 6 })
        assertTrue("进度应当广播过 [1, 2, 3] 3人密室", observedRoomsSnapshots.any { rooms -> rooms.any { it == listOf(1, 2, 3) } })
        assertFalse("4 号不应看到 1↔2↔3 密室消息", endTable.transcriptFor(4).any { it.seat in setOf(1, 2, 3) && it.kind == ClocktowerMsgKind.WHISPER })
        assertFalse("6 号不应看到 4↔5 密室消息", endTable.transcriptFor(6).any { it.kind == ClocktowerMsgKind.WHISPER })
        assertTrue("仅第 1 天单轮时 pickedInitial 可能为 false；校验存在播报", endTable.transcript.any { it.text.contains("1号↔2号↔3号(3人)") })
    }

    @Test
    fun `partitionVoteWaves 正确拆分自由投票第一轮与管家随主第二轮`() {
        val players = listOf(
            ClocktowerRole.WASHERWOMAN,
            ClocktowerRole.BUTLER,
            ClocktowerRole.SOLDIER,
            ClocktowerRole.POISONER,
            ClocktowerRole.IMP,
        ).mapIndexed { idx, role ->
            ClocktowerPlayer(
                seat = idx + 1,
                friendId = "f${idx + 1}",
                name = "P${idx + 1}",
                trueRole = role,
                effectiveRole = role,
                apparentRole = role,
                butlerMasterSeat = if (role == ClocktowerRole.BUTLER) 4 else null,
            )
        }
        val game = ClocktowerGame(day = 1, phase = ClocktowerPhase.DAY_VOTE, players = players)
        val (w1, w2) = partitionVoteWaves(listOf(1, 2, 3, 4, 5), game)
        assertEquals(listOf(1, 3, 4, 5), w1)
        assertEquals(listOf(2), w2)

        // 若主人 4 号已死且无幽灵票（不在 eligibleVoters 内），管家不依赖第一轮任何人，直接归入第一轮并强制弃权
        val deadMasterGame = game.copy(
            players = players.map {
                if (it.seat == 4) it.copy(alive = false, ghostVoteUsed = true) else it
            },
        )
        val (w1NoMaster, w2NoMaster) = partitionVoteWaves(listOf(1, 2, 3, 5), deadMasterGame)
        assertEquals(listOf(1, 2, 3, 5), w1NoMaster)
        assertTrue(w2NoMaster.isEmpty())
    }

    @Test
    fun `提名投票后台分两轮并发且界面保持单轮进度并严格执行管家随主约束`() = runBlocking {
        val players = listOf(
            ClocktowerRole.WASHERWOMAN,
            ClocktowerRole.BUTLER,
            ClocktowerRole.SOLDIER,
            ClocktowerRole.EMPATH,
            ClocktowerRole.POISONER,
            ClocktowerRole.IMP,
        ).mapIndexed { idx, role ->
            ClocktowerPlayer(
                seat = idx + 1,
                friendId = "f${idx + 1}",
                name = "P${idx + 1}",
                trueRole = role,
                effectiveRole = role,
                apparentRole = role,
                butlerMasterSeat = if (role == ClocktowerRole.BUTLER) 4 else null,
            )
        }
        val initial = ClocktowerTable(
            game = ClocktowerGame(day = 1, phase = ClocktowerPhase.DAY_NOMINATION, players = players),
        )
        val inFlight = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)
        val voteSequence = Collections.synchronizedList(mutableListOf<Int>())
        var butlerAfterMaster = false
        val voteProgresses = Collections.synchronizedList(mutableListOf<ClocktowerProgress>())

        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                friendId = p.friendId,
                model = "mock",
                thinkingEnabled = false,
                ai = object : IAI {
                    override var brandName = "测试"
                    override var company = "测试"
                    override var modelSet = mutableSetOf<String>()
                    override val supportsJsonMode = true
                    override suspend fun requestModel() = Unit
                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String) =
                        chat(listOf(ChatMessage.user(message)), model)

                    override suspend fun chat(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): String {
                        val sys = systemPrompt.orEmpty()
                        if (!jsonMode && !sys.contains("【输出要求】")) {
                            return "${p.seat}号发言。"
                        }
                        val actionPart = sys.substringAfterLast("行动说明：", "")
                        return when {
                            sys.contains("target 可填 null") && actionPart.contains("提名阶段") ->
                                if (p.seat == 1) """{"target":6,"reason":"提名6"}""" else """{"target":null,"reason":"跳过"}"""
                            sys.contains("受【管家】能力约束且主人本轮未投赞成票") -> {
                                voteSequence += p.seat
                                butlerAfterMaster = 4 in voteSequence
                                """{"vote":false,"reason":"管家随主弃权"}"""
                            }
                            sys.contains("是否投出赞成处决票") -> {
                                val nowInFlight = inFlight.incrementAndGet()
                                maxConcurrent.updateAndGet { prev -> maxOf(prev, nowInFlight) }
                                delay(40L)
                                inFlight.decrementAndGet()
                                voteSequence += p.seat
                                if (p.seat == 2) {
                                    butlerAfterMaster = 4 in voteSequence
                                    """{"vote":true,"reason":"跟主人"}"""
                                } else if (p.seat == 4 || p.seat == 6) {
                                    // 主人 4 号弃权，使管家必须随主弃权
                                    """{"vote":false,"reason":"弃权"}"""
                                } else {
                                    """{"vote":true,"reason":"投6"}"""
                                }
                            }
                            else -> """{"target":null,"reason":"跳过"}"""
                        }
                    }

                    override fun chatStream(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): Flow<ChatDelta> = flow {
                        emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch)))
                    }
                },
            )
        }
        val director = ClocktowerDirector(
            agents = agents,
            random = Random(4),
            pacing = TablePacing(TableTurnLimit.FAST),
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
            onProgress = { prog ->
                if (prog.phase == ClocktowerPhase.DAY_VOTE && prog.note?.startsWith("投") == true) {
                    voteProgresses += prog
                }
            },
        )
        val endTable = director.play(initial)
        assertTrue(endTable.game.isFinished)
        // 验证：第一轮存在真实并发 (>1)，管家(2号)一定排在主人(4号)之后才被询问，且界面进度保持单个 total=6 的统一轮次
        assertTrue("第一轮自由投票应并发执行 (maxConcurrent=${maxConcurrent.get()})", maxConcurrent.get() >= 2)
        assertTrue("管家 2 号必须在主人 4 号投完后再进入第二轮", butlerAfterMaster)
        assertEquals("第二轮管家应当排在最后询问", 2, voteSequence.last())

        val votes = endTable.transcript.filter { it.day == 1 && it.kind == ClocktowerMsgKind.VOTE }
        assertEquals(6, votes.size)
        val butlerVote = votes.first { it.seat == 2 }
        assertTrue("主人 4 号弃权后管家 2 号必须弃权", butlerVote.text.startsWith("弃权"))
        assertTrue("进度条总人数始终应为 6", voteProgresses.isNotEmpty() && voteProgresses.all { it.total == 6 })
        assertTrue("界面进度文案不应暴露第1/2轮字样", voteProgresses.none { it.note.orEmpty().contains("轮") })
    }

    @Test
    fun `dead human can still send public speech and table phase switches to DAY_VOTE during voting`() = runBlocking {
        val players = listOf(
            ClocktowerRole.WASHERWOMAN,
            ClocktowerRole.EMPATH,
            ClocktowerRole.CHEF,
            ClocktowerRole.BUTLER,
            ClocktowerRole.IMP,
        ).mapIndexed { idx, role ->
            ClocktowerPlayer(
                seat = idx + 1,
                friendId = "f_${idx + 1}",
                name = if (idx == 0) "我(已死)" else "P${idx + 1}",
                trueRole = role,
                effectiveRole = role,
                apparentRole = role,
                isHuman = idx == 0,
                alive = idx != 0,
                ghostVoteUsed = idx == 0,
            )
        }
        val initial = ClocktowerTable(
            game = ClocktowerGame(day = 1, phase = ClocktowerPhase.DAY_PUBLIC, players = players),
        )
        val controls = ClocktowerLiveControls()
        val sentSpeech = AtomicBoolean(false)
        val votePhasesSeen = Collections.synchronizedList(mutableListOf<ClocktowerPhase>())

        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                friendId = p.friendId,
                model = "mock",
                thinkingEnabled = false,
                ai = object : IAI {
                    override var brandName = "测试"
                    override var company = "测试"
                    override var modelSet = mutableSetOf<String>()
                    override val supportsJsonMode = true
                    override suspend fun requestModel() = Unit
                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String) =
                        chat(listOf(ChatMessage.user(message)), model)

                    override suspend fun chat(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): String {
                        val sys = systemPrompt.orEmpty()
                        if (!jsonMode && !sys.contains("【输出要求】")) {
                            return "${p.seat}号发言。"
                        }
                        val actionPart = sys.substringAfterLast("行动说明：", "")
                        return when {
                            sys.contains("target 可填 null") && actionPart.contains("提名阶段") ->
                                if (p.seat == 2) """{"target":5,"reason":"提名5"}""" else """{"target":null,"reason":"跳过"}"""
                            sys.contains("是否投出赞成处决票") ->
                                """{"vote":true,"reason":"处决5号"}"""
                            else -> """{"target":null,"reason":"跳过"}"""
                        }
                    }

                    override fun chatStream(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): Flow<ChatDelta> = flow {
                        emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch)))
                    }
                },
            )
        }
        val director = ClocktowerDirector(
            agents = agents,
            random = Random(7),
            pacing = TablePacing(TableTurnLimit.FAST),
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
            controls = controls,
            publicDurationMs = 10_000L,
            onProgress = { prog ->
                if (prog.phase == ClocktowerPhase.DAY_PUBLIC &&
                    prog.note?.contains("自由讨论中") == true &&
                    sentSpeech.compareAndSet(false, true)
                ) {
                    controls.sendPublicSpeech("虽然我死了，但昨晚 2 号肯定有问题！")
                    controls.advancePhase()
                }
            },
            onTranscript = { t ->
                val last = t.transcript.lastOrNull()
                if (last?.kind == ClocktowerMsgKind.VOTE || last?.kind == ClocktowerMsgKind.NOMINATION) {
                    votePhasesSeen += t.game.phase
                }
            },
        )
        val endTable = director.play(initial)
        assertTrue(endTable.game.isFinished)
        assertTrue(
            "死去的真人玩家仍应能在公聊阶段发送发言",
            endTable.transcript.any { it.seat == 1 && it.kind == ClocktowerMsgKind.SPEECH && it.text.contains("虽然我死了") },
        )
        assertTrue(
            "提名进入投票期间 table.game.phase 应切换到 DAY_VOTE",
            votePhasesSeen.isNotEmpty() && votePhasesSeen.all { it == ClocktowerPhase.DAY_VOTE },
        )
    }

    @Test
    fun `whisper room caps at 2 rounds per person supports early end token and closes cleanly`() = runBlocking {
        val players = listOf(
            ClocktowerRole.WASHERWOMAN,
            ClocktowerRole.EMPATH,
            ClocktowerRole.CHEF,
            ClocktowerRole.BUTLER,
            ClocktowerRole.IMP,
        ).mapIndexed { idx, role ->
            ClocktowerPlayer(
                seat = idx + 1,
                friendId = "f_${idx + 1}",
                name = "P${idx + 1}",
                trueRole = role,
                effectiveRole = role,
                apparentRole = role,
            )
        }
        val initial = ClocktowerTable(
            game = ClocktowerGame(day = 1, phase = ClocktowerPhase.DAY_WHISPER, players = players),
        )
        val roomEndProgresses = Collections.synchronizedList(mutableListOf<ClocktowerProgress>())

        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                friendId = p.friendId,
                model = "mock",
                thinkingEnabled = false,
                ai = object : IAI {
                    override var brandName = "测试"
                    override var company = "测试"
                    override var modelSet = mutableSetOf<String>()
                    override val supportsJsonMode = true
                    override suspend fun requestModel() = Unit
                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String) =
                        chat(listOf(ChatMessage.user(message)), model)

                    override suspend fun chat(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): String {
                        val sys = systemPrompt.orEmpty()
                        val user = messages.lastOrNull()?.content.orEmpty()
                        if (!jsonMode && !sys.contains("【输出要求】")) {
                            // 1号在第2轮主动用【结束私聊】提前结束并关闭 1↔2 密室
                            if (p.seat == 1 && user.contains("第 2/2 轮")) {
                                return ClocktowerDirector.WHISPER_END_TOKEN
                            }
                            return "${p.seat}号发言。"
                        }
                        val actionPart = sys.substringAfterLast("行动说明：", "")
                        return when {
                            sys.contains("target 可填 null") && actionPart.contains("自由私聊") -> when (p.seat) {
                                1 -> """{"target":2,"reason":"1找2"}"""
                                2 -> """{"target":1,"reason":"2找1"}"""
                                3 -> """{"target":4,"reason":"3找4"}"""
                                4 -> """{"target":3,"reason":"4找3"}"""
                                else -> """{"target":null,"reason":"跳过"}"""
                            }
                            sys.contains("是否同意进入私聊") -> """{"accept":true,"reason":"好"}"""
                            sys.contains("target 可填 null") && actionPart.contains("提名阶段") ->
                                if (p.seat == 1) """{"target":5,"reason":"提名5"}""" else """{"target":null,"reason":"跳过"}"""
                            sys.contains("是否投出赞成处决票") ->
                                if (p.seat != 5) """{"vote":true,"reason":"投5"}""" else """{"vote":false,"reason":"反对"}"""
                            else -> """{"target":null,"reason":"跳过"}"""
                        }
                    }

                    override fun chatStream(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): Flow<ChatDelta> = flow {
                        emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch)))
                    }
                },
            )
        }
        val director = ClocktowerDirector(
            agents = agents,
            random = Random(5),
            pacing = TablePacing(TableTurnLimit.FAST),
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
            whisperMaxRounds = 1,
            onProgress = { prog ->
                if (prog.phase == ClocktowerPhase.DAY_WHISPER) {
                    roomEndProgresses += prog
                }
            },
        )
        val endTable = director.play(initial)
        assertTrue(endTable.game.isFinished)

        val whispers = endTable.transcript.filter { it.day == 1 && it.kind == ClocktowerMsgKind.WHISPER }
        val room12 = whispers.filter { it.visibility == TableVisibility.Participants(setOf(1, 2)) }
        val room34 = whispers.filter { it.visibility == TableVisibility.Participants(setOf(3, 4)) }

        // 1↔2 密室：第1轮 1,2 说完后，1号第2轮回复【结束私聊】提前关闭，因此只有 [1, 2]，且不落库控制令牌
        assertEquals(listOf(1, 2), room12.mapNotNull { it.seat })
        assertTrue(room12.none { it.text.contains("结束私聊") })
        // 3↔4 密室：每人最多两轮 -> [3, 4, 3, 4] 共4条后自动关闭
        assertEquals(listOf(3, 4, 3, 4), room34.mapNotNull { it.seat })
        // 完毕后所有密室都应从活跃列表中移除关闭
        val lastWhisperProg = roomEndProgresses.last()
        assertTrue("密室全部完毕后 activeRooms 必须为空", lastWhisperProg.activeRooms.isEmpty())
    }

    @Test
    fun `扮演说书人模式在首夜展示角色技能状态并支持直接发出与修改信息`() = runBlocking {
        val players = listOf(
            ClocktowerRole.EMPATH,
            ClocktowerRole.WASHERWOMAN,
            ClocktowerRole.SOLDIER,
            ClocktowerRole.POISONER,
            ClocktowerRole.IMP,
        ).mapIndexed { idx, role ->
            ClocktowerPlayer(
                seat = idx + 1,
                friendId = "f${idx + 1}",
                name = "P${idx + 1}",
                trueRole = role,
                effectiveRole = role,
                apparentRole = role,
                isHuman = false,
            )
        }
        val initial = ClocktowerTable(
            game = ClocktowerGame(
                day = 1,
                phase = ClocktowerPhase.FIRST_NIGHT,
                players = players,
                demonBluffs = listOf(ClocktowerRole.CHEF, ClocktowerRole.SLAYER, ClocktowerRole.MAYOR),
                humanStoryteller = true,
            ),
        )
        val capturedRequests = mutableListOf<ClocktowerHumanRequest.StorytellerInfo>()
        val storytellerMockAi = object : IAI {
            override var brandName = "测试"
            override var company = "测试"
            override var modelSet = mutableSetOf<String>()
            override val supportsJsonMode = true
            override suspend fun requestModel() = Unit

            @Suppress("DEPRECATION")
            override suspend fun chat(message: String, model: String) =
                chat(listOf(ChatMessage.user(message)), model)

            override suspend fun chat(
                messages: List<ChatMessage>,
                model: String,
                systemPrompt: String?,
                enableThinking: Boolean,
                jsonMode: Boolean,
                webSearch: Boolean,
            ): String {
                val suggested = messages.last().content
                val lastReq = capturedRequests.last()
                // 对 1 号共情者修改信息，对其余角色直接按建议发出
                return if (lastReq.seat == 1) {
                    "【说书人手写密信】你身边共有 2 名邪恶邻座！"
                } else {
                    suggested
                }
            }

            override fun chatStream(
                messages: List<ChatMessage>,
                model: String,
                systemPrompt: String?,
                enableThinking: Boolean,
                jsonMode: Boolean,
                webSearch: Boolean,
            ): Flow<ChatDelta> = flow {
                emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch)))
            }
        }
        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                friendId = p.friendId,
                model = "mock",
                thinkingEnabled = false,
                ai = object : IAI {
                    override var brandName = "测试"
                    override var company = "测试"
                    override var modelSet = mutableSetOf<String>()
                    override val supportsJsonMode = true
                    override suspend fun requestModel() = Unit

                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String) =
                        chat(listOf(ChatMessage.user(message)), model)

                    override suspend fun chat(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): String {
                        val sys = systemPrompt.orEmpty()
                        if (!jsonMode && !sys.contains("【输出要求】")) {
                            return "收到夜里信息，先听大家盘一轮。"
                        }
                        val actionPart = sys.substringAfterLast("行动说明：", "")
                        return when {
                            actionPart.contains("投毒者") -> """{"target":1,"reason":"毒1号"}"""
                            sys.contains("target 可填 null") && actionPart.contains("自由私聊") -> """{"target":null,"reason":"略"}"""
                            sys.contains("是否同意进入私聊") -> """{"accept":false,"reason":"略"}"""
                            sys.contains("target 可填 null") && actionPart.contains("提名阶段") ->
                                if (p.seat == 1) """{"target":5,"reason":"提名5"}""" else """{"target":null,"reason":"跳过"}"""
                            sys.contains("是否投出赞成处决票") ->
                                if (p.seat != 5) """{"vote":true,"reason":"投5"}""" else """{"vote":false,"reason":"反对"}"""
                            else -> """{"target":null,"reason":"跳过"}"""
                        }
                    }

                    override fun chatStream(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): Flow<ChatDelta> = flow {
                        emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch)))
                    }
                },
            )
        }
        val director = ClocktowerDirector(
            agents = agents,
            random = Random(9),
            pacing = TablePacing(TableTurnLimit.FAST),
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
            whisperDurationMs = 1_000L,
            publicDurationMs = 1_000L,
            storytellerAi = storytellerMockAi,
            onHumanRequest = { req ->
                if (req is ClocktowerHumanRequest.StorytellerInfo) {
                    capturedRequests += req
                }
            },
        )
        val endTable = director.play(initial)
        assertTrue(endTable.game.isFinished)

        // 首夜至少唤醒过爪牙(4)、恶魔(5)、洗衣妇(2)、共情者(1)
        val empathReq = capturedRequests.firstOrNull { it.seat == 1 }
        assertNotNull("应当为共情者弹出说书人审核请求", empathReq)
        assertTrue(empathReq!!.abilitySummary.contains("邻居"))
        assertTrue("1号被投毒者毒害后状态应提示中毒", empathReq.statusSummary.contains("中毒"))
        assertFalse(empathReq.isHealthyAndSober)
        assertTrue(empathReq.suggestedInfo.contains("共情者"))

        val washerReq = capturedRequests.firstOrNull { it.seat == 2 }
        assertNotNull(washerReq)
        assertTrue(washerReq!!.isHealthyAndSober)
        assertTrue(washerReq.statusSummary.contains("清醒健康"))

        // 验证 1 号收到了说书人修改后的信息，而 2 号/4 号/5 号收到了原建议信息
        val empathHint = endTable.game.storyHints[1].orEmpty().joinToString("\n")
        assertTrue(empathHint.contains("【说书人手写密信】你身边共有 2 名邪恶邻座！"))
        val washerHint = endTable.game.storyHints[2].orEmpty().joinToString("\n")
        assertTrue(washerHint.contains(washerReq.suggestedInfo))
    }

    @Test
    fun `已死亡玩家可参与私聊和广场发言且可被再次提名处决但不能发起提名`() = runBlocking {
        // 第2天白天开始：1号在昨晚死亡（!alive），但仍能发起/参与私聊、发言、被存活玩家2号提名上处决台，且1号自身不能发起提名
        val players = listOf(
            ClocktowerRole.CHEF,
            ClocktowerRole.EMPATH,
            ClocktowerRole.SOLDIER,
            ClocktowerRole.POISONER,
            ClocktowerRole.IMP,
        ).mapIndexed { idx, role ->
            ClocktowerPlayer(
                seat = idx + 1,
                friendId = "f${idx + 1}",
                name = "P${idx + 1}",
                trueRole = role,
                effectiveRole = role,
                apparentRole = role,
                alive = idx != 0, // 1号已死亡
                isHuman = false,
            )
        }
        val initial = ClocktowerTable(
            game = ClocktowerGame(
                day = 2,
                phase = ClocktowerPhase.DAY_WHISPER,
                players = players,
            ),
        )
        val askedToNominate = mutableSetOf<Int>()
        val trace = mutableListOf<String>()
        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                friendId = p.friendId,
                model = "mock",
                thinkingEnabled = false,
                ai = object : IAI {
                    override var brandName = "测试"
                    override var company = "测试"
                    override var modelSet = mutableSetOf<String>()
                    override val supportsJsonMode = true
                    override suspend fun requestModel() = Unit

                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String) =
                        chat(listOf(ChatMessage.user(message)), model)

                    override suspend fun chat(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): String {
                        val sys = systemPrompt.orEmpty()
                        if (!jsonMode && !sys.contains("【输出要求】")) {
                            trace += "speech:${p.seat}"
                            return "${p.seat}号发言。"
                        }
                        val actionPart = sys.substringAfterLast("行动说明：", "")
                        return when {
                            sys.contains("target 可填 null") && actionPart.contains("自由私聊") -> when (p.seat) {
                                1 -> """{"target":2,"reason":"已死亡的1号邀2号私聊"}"""
                                2 -> """{"target":1,"reason":"2号找1号私聊"}"""
                                else -> """{"target":null,"reason":"跳过"}"""
                            }
                            sys.contains("是否同意进入私聊") -> """{"accept":true,"reason":"同意"}"""
                            sys.contains("target 可填 null") && actionPart.contains("提名阶段") -> {
                                askedToNominate += p.seat
                                when (p.seat) {
                                    // 存活2号先再次提名已死亡的1号，存活3号随后提名5号(IMP)终结对局
                                    2 -> """{"target":1,"reason":"再次提名1号验尸"}"""
                                    3 -> """{"target":5,"reason":"改投5号"}"""
                                    else -> """{"target":null,"reason":"跳过"}"""
                                }
                            }
                            sys.contains("是否投出赞成处决票") -> {
                                if (sys.contains("被提名上处决台：1 号") || messages.any { it.content.contains("1 号") }) {
                                    """{"vote":true,"reason":"投1号"}"""
                                } else {
                                    if (p.seat != 5) """{"vote":true,"reason":"投5号"}""" else """{"vote":false,"reason":"反对"}"""
                                }
                            }
                            else -> """{"target":null,"reason":"跳过"}"""
                        }
                    }

                    override fun chatStream(
                        messages: List<ChatMessage>,
                        model: String,
                        systemPrompt: String?,
                        enableThinking: Boolean,
                        jsonMode: Boolean,
                        webSearch: Boolean,
                    ): Flow<ChatDelta> = flow {
                        emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch)))
                    }
                },
            )
        }
        val director = ClocktowerDirector(
            agents = agents,
            random = Random(11),
            pacing = TablePacing(TableTurnLimit.FAST),
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
            whisperMaxRounds = 1,
        )
        val endTable = director.play(initial)
        assertTrue(endTable.game.isFinished)

        // 1) 已死亡的 1 号在第 2 天能进入私聊密室，也能在广场公聊发言
        val day2Whispers = endTable.transcript.filter { it.day == 2 && it.kind == ClocktowerMsgKind.WHISPER }
        assertTrue("已死亡的 1 号应当能进入私聊密室", day2Whispers.any { it.seat == 1 })
        val day2PublicSpeeches = endTable.transcript.filter { it.day == 2 && it.phase == ClocktowerPhase.DAY_PUBLIC && it.kind == ClocktowerMsgKind.SPEECH }
        assertTrue("已死亡的 1 号应当能在广场公聊发言", day2PublicSpeeches.any { it.seat == 1 })

        // 2) 已死亡的 1 号不能发起提名，但可以被存活的 2 号提名并进投票辩护
        assertFalse("已死亡的 1 号不能发起提名", 1 in askedToNominate)
        val nominations = endTable.transcript.filter { it.day == 2 && it.kind == ClocktowerMsgKind.NOMINATION }
        assertTrue("存活玩家应当能提名已死亡的 1 号", nominations.any { it.text.contains("2 号提名了 1 号") })
    }

    @Test
    fun `黯月初升与梦陨春宵新剧本均可通过完整夜晚与白天引擎跑通至结算`() = runBlocking {
        // 1. 《黯月初升》首夜（水手/教父/祖母/侍女）+ 白天提名处决 Pukka 完局
        val bmrPlayers = listOf(
            ClocktowerRole.GRANDMOTHER,
            ClocktowerRole.SAILOR,
            ClocktowerRole.CHAMBERMAID,
            ClocktowerRole.GODFATHER,
            ClocktowerRole.PUKKA,
        ).mapIndexed { idx, role ->
            ClocktowerPlayer(
                seat = idx + 1, friendId = "b${idx + 1}", name = "B${idx + 1}",
                trueRole = role, effectiveRole = role, apparentRole = role,
            )
        }
        val bmrInit = ClocktowerTable(
            game = ClocktowerGame(
                day = 1, phase = ClocktowerPhase.FIRST_NIGHT, players = bmrPlayers,
                script = ClocktowerScript.BAD_MOON_RISING,
            ),
        )
        fun scriptAiFor(seat: Int): IAI = object : IAI {
            override var brandName = "测试"
            override var company = "测试"
            override var modelSet = mutableSetOf<String>()
            override val supportsJsonMode = true
            override suspend fun requestModel() = Unit
            @Suppress("DEPRECATION")
            override suspend fun chat(message: String, model: String) = chat(listOf(ChatMessage.user(message)), model)
            override suspend fun chat(
                messages: List<ChatMessage>, model: String, systemPrompt: String?,
                enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
            ): String {
                val sys = systemPrompt.orEmpty()
                if (!jsonMode && !sys.contains("【输出要求】")) return "${seat}号发言。"
                if (sys.contains("\"role\"")) return """{"target":null,"role":"","reason":"跳过"}"""
                if (sys.contains("first") && sys.contains("second")) return """{"first":1,"second":2,"reason":"查"}"""
                val actionPart = sys.substringAfterLast("行动说明：", "")
                return when {
                    sys.contains("target 可填 null") && actionPart.contains("自由私聊") -> """{"target":null,"reason":"略"}"""
                    sys.contains("是否同意进入私聊") -> """{"accept":false,"reason":"略"}"""
                    sys.contains("target 可填 null") && actionPart.contains("提名阶段") ->
                        if (seat == 1) """{"target":5,"reason":"投5"}""" else """{"target":null,"reason":"略"}"""
                    sys.contains("是否投出赞成处决票") ->
                        if (seat != 5) """{"vote":true,"reason":"赞成"}""" else """{"vote":false,"reason":"反对"}"""
                    else -> """{"target":1,"reason":"选1"}"""
                }
            }
            override fun chatStream(
                messages: List<ChatMessage>, model: String, systemPrompt: String?,
                enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
            ): Flow<ChatDelta> = flow { emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch))) }
        }
        val bmrAgents = bmrPlayers.associate { it.seat to ClocktowerSeatAgent(it.friendId, "mock", false, scriptAiFor(it.seat)) }
        val bmrEnd = ClocktowerDirector(
            agents = bmrAgents, random = Random(1), pacing = TablePacing(TableTurnLimit.FAST),
            streamIntervalMs = 0L, duskPauseMs = 0L, whisperMaxRounds = 1,
        ).play(bmrInit)
        assertTrue("黯月初升局应当顺利结束", bmrEnd.game.isFinished)
        assertTrue("祖母首夜密信应生成", bmrEnd.game.storyHints[1].orEmpty().any { it.contains("祖母") })
        assertTrue("教父首夜密信应生成", bmrEnd.game.storyHints[4].orEmpty().any { it.contains("教父") })

        // 2. 《梦陨春宵》首夜（钟表匠/筑梦师/数学家/女巫/博学者/No Dashii）+ 白天处决完局
        val snvPlayers = listOf(
            ClocktowerRole.CLOCKMAKER,
            ClocktowerRole.DREAMER,
            ClocktowerRole.SAVANT,
            ClocktowerRole.WITCH,
            ClocktowerRole.NO_DASHII,
        ).mapIndexed { idx, role ->
            ClocktowerPlayer(
                seat = idx + 1, friendId = "s${idx + 1}", name = "S${idx + 1}",
                trueRole = role, effectiveRole = role, apparentRole = role,
            )
        }
        val snvInit = ClocktowerTable(
            game = ClocktowerGame(
                day = 1, phase = ClocktowerPhase.FIRST_NIGHT, players = snvPlayers,
                script = ClocktowerScript.SECTS_AND_VIOLETS,
            ).refreshPassiveAuras(),
        )
        val snvAgents = snvPlayers.associate { it.seat to ClocktowerSeatAgent(it.friendId, "mock", false, scriptAiFor(it.seat)) }
        val snvEnd = ClocktowerDirector(
            agents = snvAgents, random = Random(2), pacing = TablePacing(TableTurnLimit.FAST),
            streamIntervalMs = 0L, duskPauseMs = 0L, whisperMaxRounds = 1,
        ).play(snvInit)
        assertTrue("梦陨春宵局应当顺利结束", snvEnd.game.isFinished)
        assertTrue("钟表匠首夜密信应生成", snvEnd.game.storyHints[1].orEmpty().any { it.contains("钟表匠") })
        assertTrue("博学者白天情报应生成", snvEnd.game.storyHints[3].orEmpty().any { it.contains("博学者") })
    }

    @Test
    fun `玩家扮演说书人时可裁定造谣者_艺术家与疯狂处决规则`() = runBlocking {
        // 1. 造谣者：第2天造谣后，第2夜由人类说书人裁定属实并指定目标死亡
        val bmrPlayers = listOf(
            ClocktowerRole.GOSSIP,
            ClocktowerRole.SAILOR,
            ClocktowerRole.FOOL,
            ClocktowerRole.DEVILS_ADVOCATE,
            ClocktowerRole.PUKKA,
        ).mapIndexed { idx, role ->
            ClocktowerPlayer(idx + 1, "g${idx + 1}", "G${idx + 1}", trueRole = role, effectiveRole = role, apparentRole = role)
        }
        val bmrInit = ClocktowerTable(
            game = ClocktowerGame(
                day = 1,
                phase = ClocktowerPhase.DAY_PUBLIC,
                players = bmrPlayers,
                script = ClocktowerScript.BAD_MOON_RISING,
                humanStoryteller = true,
            ),
        )
        val seenStPicks = mutableListOf<String>()
        val stAi = object : IAI {
            override var brandName = "ST"
            override var company = "ST"
            override var modelSet = mutableSetOf<String>()
            override suspend fun requestModel() = Unit
            @Suppress("DEPRECATION")
            override suspend fun chat(message: String, model: String) = ""
            override suspend fun chat(
                messages: List<ChatMessage>, model: String, systemPrompt: String?,
                enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
            ): String {
                val prompt = messages.lastOrNull()?.content.orEmpty()
                return if (jsonMode) {
                    seenStPicks += prompt
                    // 造谣者夜间裁定选中 2 号或直接投 5 号结束
                    """{"target":null}"""
                } else {
                    prompt
                }
            }
        }
        fun aiForSeat(seat: Int): IAI = object : IAI {
            override var brandName = "AI"
            override var company = "AI"
            override var modelSet = mutableSetOf<String>()
            override val supportsJsonMode = true
            override suspend fun requestModel() = Unit
            @Suppress("DEPRECATION")
            override suspend fun chat(message: String, model: String) = ""
            override suspend fun chat(
                messages: List<ChatMessage>, model: String, systemPrompt: String?,
                enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
            ): String {
                val sys = systemPrompt.orEmpty()
                val lastUser = messages.lastOrNull()?.content.orEmpty()
                if (!jsonMode && !sys.contains("【输出要求】")) {
                    return if (lastUser.contains("造谣者")) "我造谣5号是普卡" else "${seat}号发言。"
                }
                val actionPart = sys.substringAfterLast("行动说明：", "")
                return when {
                    sys.contains("target 可填 null") && actionPart.contains("自由私聊") -> """{"target":null,"reason":"略"}"""
                    sys.contains("target 可填 null") && actionPart.contains("提名阶段") ->
                        if (seat == 1) """{"target":5,"reason":"投5"}""" else """{"target":null,"reason":"略"}"""
                    sys.contains("是否投出赞成处决票") ->
                        if (seat != 5) """{"vote":true,"reason":"处决5"}""" else """{"vote":false,"reason":"否"}"""
                    else -> """{"target":2,"reason":"选2"}"""
                }
            }
            override fun chatStream(
                messages: List<ChatMessage>, model: String, systemPrompt: String?,
                enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
            ): Flow<ChatDelta> = flow { emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch))) }
        }
        val agents = bmrPlayers.associate { it.seat to ClocktowerSeatAgent(it.friendId, "mock", false, aiForSeat(it.seat)) }
        val endBmr = ClocktowerDirector(
            agents = agents,
            random = Random(7),
            pacing = TablePacing(TableTurnLimit.FAST),
            storytellerAi = stAi,
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
            whisperMaxRounds = 1,
        ).play(bmrInit)
        assertTrue(endBmr.game.isFinished)
        assertTrue(endBmr.transcript.any { it.text.contains("造谣") && it.text.contains("我造谣5号是普卡") })

        // 2. 梦陨春宵：艺术家私下自由提问 + 畸形秀疯狂处决裁定
        val snvPlayers = listOf(
            ClocktowerRole.ARTIST,
            ClocktowerRole.SAVANT,
            ClocktowerRole.MUTANT,
            ClocktowerRole.WITCH,
            ClocktowerRole.VORTEX,
        ).mapIndexed { idx, role ->
            ClocktowerPlayer(idx + 1, "m${idx + 1}", "M${idx + 1}", trueRole = role, effectiveRole = role, apparentRole = role)
        }
        val snvInit = ClocktowerTable(
            game = ClocktowerGame(
                day = 1,
                phase = ClocktowerPhase.DAY_PUBLIC,
                players = snvPlayers,
                script = ClocktowerScript.SECTS_AND_VIOLETS,
                humanStoryteller = true,
            ),
        )
        val seenReqTitles = mutableListOf<String>()
        val snvStAi = object : IAI {
            override var brandName = "ST"
            override var company = "ST"
            override var modelSet = mutableSetOf<String>()
            override suspend fun requestModel() = Unit
            @Suppress("DEPRECATION")
            override suspend fun chat(message: String, model: String) = ""
            override suspend fun chat(
                messages: List<ChatMessage>, model: String, systemPrompt: String?,
                enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
            ): String {
                val prompt = messages.lastOrNull()?.content.orEmpty()
                return if (jsonMode) {
                    if (prompt.contains("疯狂")) """{"target":3}""" else """{"target":null}"""
                } else {
                    prompt
                }
            }
        }
        val snvAgents = snvPlayers.associate { p ->
            p.seat to ClocktowerSeatAgent(
                p.friendId, "mock", false,
                object : IAI {
                    override var brandName = "AI"
                    override var company = "AI"
                    override var modelSet = mutableSetOf<String>()
                    override val supportsJsonMode = true
                    override suspend fun requestModel() = Unit
                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String) = ""
                    override suspend fun chat(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): String {
                        val sys = systemPrompt.orEmpty()
                        val lastUser = messages.lastOrNull()?.content.orEmpty()
                        if (!jsonMode && !sys.contains("【输出要求】")) {
                            return if (lastUser.contains("艺术家")) "恶魔在1号2号或5号之中吗？" else "${p.seat}号发言。"
                        }
                        val actionPart = sys.substringAfterLast("行动说明：", "")
                        return when {
                            sys.contains("target 可填 null") && actionPart.contains("提名阶段") ->
                                if (p.seat == 1) """{"target":5,"reason":"投5"}""" else """{"target":null,"reason":"略"}"""
                            sys.contains("是否投出赞成处决票") ->
                                if (p.seat != 5) """{"vote":true,"reason":"投5"}""" else """{"vote":false,"reason":"否"}"""
                            else -> """{"target":null,"reason":"略"}"""
                        }
                    }
                    override fun chatStream(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): Flow<ChatDelta> = flow { emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch))) }
                },
            )
        }
        val endSnv = ClocktowerDirector(
            agents = snvAgents,
            random = Random(9),
            pacing = TablePacing(TableTurnLimit.FAST),
            storytellerAi = snvStAi,
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
            whisperMaxRounds = 1,
            onHumanRequest = { req ->
                if (req is ClocktowerHumanRequest.StorytellerTargetPick) seenReqTitles += req.title
            },
        ).play(snvInit)
        assertTrue(endSnv.game.isFinished)
        assertTrue("艺术家自由问题应触发密信回答", endSnv.game.storyHints[1].orEmpty().any { it.contains("恶魔在1号2号或5号之中吗") })
        assertTrue("畸形秀演员疯狂裁定应弹给说书人并执行处决", seenReqTitles.any { it.contains("疯狂规则") })
        assertFalse("3号畸形秀演员应因说书人疯狂处决死亡", endSnv.game.player(3).alive)
    }

    @Test
    fun `离开对局中断后恢复不会跳阶段也不会重复执行已完成步骤`() = runBlocking {
        val savedMap = mutableMapOf<String, ClocktowerSnapshot>()
        val store = object : ClocktowerGameStore {
            override suspend fun save(
                id: String,
                table: ClocktowerTable,
                createdAt: Long,
                customPrompt: String?,
                limitName: String,
                thinkingOff: Set<Int>,
            ) {
                savedMap[id] = ClocktowerSnapshot(table, customPrompt, limitName, thinkingOff)
            }

            override suspend fun load(id: String): ClocktowerSnapshot? = savedMap[id]
            override suspend fun summaries(): List<ClocktowerGameSummary> = emptyList()
            override suspend fun delete(id: String) { savedMap.remove(id) }
            override suspend fun deleteFinished() = Unit
        }

        val phaseSequence = mutableListOf<ClocktowerPhase>()
        val gateOnEmpath = CompletableDeferred<Unit>()
        val resumeAllowFinish = AtomicBoolean(false)

        val roster = (1..5).map { i ->
            com.feature.clocktower.game.ClocktowerSeatProfile("r$i", "R$i", isHuman = false)
        }
        val manualRoles = mapOf(
            1 to ClocktowerRole.WASHERWOMAN,
            2 to ClocktowerRole.EMPATH,
            3 to ClocktowerRole.SOLDIER,
            4 to ClocktowerRole.POISONER,
            5 to ClocktowerRole.IMP,
        )

        val controller = ClocktowerController(
            store = store,
            agentsFor = { player ->
                ClocktowerSeatAgent(
                    player.friendId,
                    "mock",
                    false,
                    object : IAI {
                        override var brandName = "AI"
                        override var company = "AI"
                        override var modelSet = mutableSetOf<String>()
                        override val supportsJsonMode = true
                        override suspend fun requestModel() = Unit
                        @Suppress("DEPRECATION")
                        override suspend fun chat(message: String, model: String) = ""
                        override suspend fun chat(
                            messages: List<ChatMessage>, model: String, systemPrompt: String?,
                            enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                        ): String {
                            val sys = systemPrompt.orEmpty()
                            if (!jsonMode && !sys.contains("【输出要求】")) return "${player.seat}号发言。"
                            val actionPart = sys.substringAfterLast("行动说明：", "")
                            return when {
                                sys.contains("target 可填 null") && actionPart.contains("自由私聊") -> """{"target":null,"reason":"略"}"""
                                sys.contains("target 可填 null") && actionPart.contains("提名阶段") ->
                                    if (player.seat == 1) """{"target":5,"reason":"投5"}""" else """{"target":null,"reason":"略"}"""
                                sys.contains("是否投出赞成处决票") ->
                                    if (player.seat != 5) """{"vote":true,"reason":"投5"}""" else """{"vote":false,"reason":"否"}"""
                                else -> """{"target":1,"reason":"选1"}"""
                            }
                        }
                        override fun chatStream(
                            messages: List<ChatMessage>, model: String, systemPrompt: String?,
                            enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                        ): Flow<ChatDelta> = flow { emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch))) }
                    },
                )
            },
            random = Random(3),
            storytellerAi = object : IAI {
                override var brandName = "ST"
                override var company = "ST"
                override var modelSet = mutableSetOf<String>()
                override suspend fun requestModel() = Unit
                @Suppress("DEPRECATION")
                override suspend fun chat(message: String, model: String) = ""
                override suspend fun chat(
                    messages: List<ChatMessage>, model: String, systemPrompt: String?,
                    enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                ): String {
                    val prompt = messages.lastOrNull()?.content.orEmpty()
                    if (prompt.contains("共情者") && !resumeAllowFinish.get()) {
                        gateOnEmpath.complete(Unit)
                        delay(60_000L)
                    }
                    return prompt
                }
            },
        )

        val job = launch {
            try {
                controller.startNew(
                    roster = roster,
                    limitName = "FAST",
                    humanStoryteller = true,
                    manualRolesBySeat = manualRoles,
                    script = ClocktowerScript.TROUBLE_BREWING,
                )
            } catch (_: CancellationException) {
            }
        }
        withTimeout(10_000L) { gateOnEmpath.await() }
        val gameId = controller.state.value.gameId!!
        // 模拟玩家在首夜进行到共情者前离开对局
        job.cancel()
        job.join()

        val savedAfterLeave = savedMap[gameId]?.table
        assertNotNull("离开对局后必须已保存检查点", savedAfterLeave)
        assertEquals("中断时应仍停留在首夜，绝不能跳阶段", ClocktowerPhase.FIRST_NIGHT, savedAfterLeave!!.game.phase)
        assertTrue("首夜已完成的爪牙/恶魔/洗衣妇密信应已保留", savedAfterLeave.game.storyHints[1].orEmpty().isNotEmpty())
        assertTrue("中断前的首夜进度标记应已保存", savedAfterLeave.game.nightProgressStep >= 4)

        // 恢复对局：应当从首夜剩余部分继续，随后按顺序进入白天私聊 -> 广场公聊 -> 提名 -> 完局
        resumeAllowFinish.set(true)
        assertTrue(controller.resume(gameId))
        val finalState = controller.state.value
        assertTrue("恢复后应顺利打完对局", finalState.finished)
        val endTable = finalState.table!!
        assertEquals("恢复继续后洗衣妇不应重复收到两遍首夜信息", 1, endTable.game.storyHints[1].orEmpty().size)
        val seenPhases = endTable.transcript.map { it.phase }.distinct()
        assertTrue("应正常经历白天私聊阶段", ClocktowerPhase.DAY_WHISPER in seenPhases)
        assertTrue("应正常经历广场公聊阶段", ClocktowerPhase.DAY_PUBLIC in seenPhases)
        assertTrue("应正常经历提名/投票阶段", ClocktowerPhase.DAY_VOTE in seenPhases)
        assertEquals(0, phaseSequence.size)
    }

    @Test
    fun `最后一天确认无人可获更多处决票时跳过剩余提名直接结算结束`() = runBlocking {
        // 5 人局已死 2 人且无幽灵票，剩 1, 2, 5 存活（最后一天）；1号提名5号获得全员3票后直接锁定结束，不再询问2号和5号是否提名
        val players = listOf(
            ClocktowerRole.CHEF,
            ClocktowerRole.EMPATH,
            ClocktowerRole.SOLDIER,
            ClocktowerRole.POISONER,
            ClocktowerRole.IMP,
        ).mapIndexed { idx, role ->
            val seat = idx + 1
            ClocktowerPlayer(
                seat = seat,
                friendId = "f$seat",
                name = "P$seat",
                trueRole = role,
                effectiveRole = role,
                apparentRole = role,
                alive = seat !in setOf(3, 4),
                ghostVoteUsed = seat in setOf(3, 4),
            )
        }
        val initial = ClocktowerTable(
            game = ClocktowerGame(
                day = 3,
                phase = ClocktowerPhase.DAY_NOMINATION,
                players = players,
            ),
        )
        val askedNominators = mutableListOf<Int>()
        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                p.friendId,
                "mock",
                false,
                object : IAI {
                    override var brandName = "AI"
                    override var company = "AI"
                    override var modelSet = mutableSetOf<String>()
                    override val supportsJsonMode = true
                    override suspend fun requestModel() = Unit
                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String) = ""
                    override suspend fun chat(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): String {
                        val sys = systemPrompt.orEmpty()
                        if (!jsonMode && !sys.contains("【输出要求】")) return "${p.seat}号发言。"
                        val actionPart = sys.substringAfterLast("行动说明：", "")
                        return when {
                            sys.contains("target 可填 null") && actionPart.contains("提名阶段") -> {
                                askedNominators += p.seat
                                if (p.seat == 1) """{"target":5,"reason":"锁定处决5"}""" else """{"target":null,"reason":"略"}"""
                            }
                            sys.contains("是否投出赞成处决票") -> """{"vote":true,"reason":"全员投"}"""
                            else -> """{"target":null,"reason":"略"}"""
                        }
                    }
                    override fun chatStream(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): Flow<ChatDelta> = flow { emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch))) }
                },
            )
        }
        val endTable = ClocktowerDirector(
            agents = agents,
            random = Random(1),
            pacing = TablePacing(TableTurnLimit.FAST),
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
        ).play(initial)

        assertTrue(endTable.game.isFinished)
        assertEquals(ClocktowerWinner.GOOD, endTable.game.winner)
        assertEquals("拿到满票后应立即锁定并跳过 2号与5号的提名询问", listOf(1), askedNominators)
        assertTrue(endTable.transcript.any { it.text.contains("无人可获得更多处决票") })
    }

    @Test
    fun `首夜与非首夜技能限制及疯子视角提示均严格生效`() = runBlocking {
        // 验证：
        // 1) 首夜仅能首夜发动的【钟表匠】【洗衣妇】不会在后续夜晚再次收到夜讯；
        // 2) 不能首夜发动的【赌徒】【麻脸巫婆】【小恶魔】首夜绝不会被唤醒，非首夜才会行动；
        // 3) 疯子在提示词中按恶魔视角接收邪恶胜利目标，且首夜不误触发小恶魔杀人。
        val players = listOf(
            ClocktowerRole.WASHERWOMAN,
            ClocktowerRole.GAMBLER,
            ClocktowerRole.MONK,
            ClocktowerRole.POISONER,
            ClocktowerRole.IMP,
            ClocktowerRole.LUNATIC,
        ).mapIndexed { idx, role ->
            val seat = idx + 1
            ClocktowerPlayer(
                seat = seat,
                friendId = "n$seat",
                name = "N$seat",
                trueRole = role,
                effectiveRole = role,
                apparentRole = if (role == ClocktowerRole.LUNATIC) ClocktowerRole.IMP else role,
            )
        }
        val game0 = ClocktowerGame(day = 1, phase = ClocktowerPhase.FIRST_NIGHT, players = players, script = ClocktowerScript.ALL_STARS)
        val lunaticPrompt = ClocktowerPrompt.buildSystemPrompt(game0, seat = 6)
        assertTrue("疯子以为自己是小恶魔，应见到邪恶阵营目标而非善良目标", lunaticPrompt.contains("你代表【邪恶阵营】作战"))
        assertFalse("疯子自身 isEvil 仍应为 false", game0.player(6).isEvil)

        val night1AskedSeats = mutableListOf<Int>()
        val night2AskedSeats = mutableListOf<Int>()
        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                p.friendId,
                "mock",
                false,
                object : IAI {
                    override var brandName = "AI"
                    override var company = "AI"
                    override var modelSet = mutableSetOf<String>()
                    override val supportsJsonMode = true
                    override suspend fun requestModel() = Unit
                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String) = ""
                    override suspend fun chat(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): String {
                        val sys = systemPrompt.orEmpty()
                        if (!jsonMode && !sys.contains("【输出要求】")) return "${p.seat}号发言。"
                        val lastUser = messages.lastOrNull()?.content.orEmpty()
                        if (lastUser.contains("第1天(首夜)") || lastUser.contains("首夜") || sys.contains("当前：第1天")) {
                            // 记录结构化夜间请求轮次
                        }
                        val actionPart = sys.substringAfterLast("行动说明：", "")
                        if (actionPart.startsWith("第 1 夜") || actionPart.startsWith("首夜")) {
                            night1AskedSeats += p.seat
                        } else if (actionPart.startsWith("第 2 夜")) {
                            night2AskedSeats += p.seat
                        }
                        return when {
                            sys.contains("\"role\"") && sys.contains("\"target\"") -> """{"target":1,"role":"洗衣妇","reason":"猜"}"""
                            sys.contains("target 可填 null") && actionPart.contains("自由私聊") -> """{"target":null,"reason":"略"}"""
                            sys.contains("target 可填 null") && actionPart.contains("提名阶段") ->
                                if (lastUser.contains("第2天") && p.seat == 1) """{"target":5,"reason":"终局"}""" else """{"target":null,"reason":"跳过"}"""
                            sys.contains("是否投出赞成处决票") ->
                                if (p.seat != 5) """{"vote":true,"reason":"赞成"}""" else """{"vote":false,"reason":"否"}"""
                            else -> """{"target":3,"reason":"选3"}"""
                        }
                    }
                    override fun chatStream(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): Flow<ChatDelta> = flow { emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch))) }
                },
            )
        }
        val endTable = ClocktowerDirector(
            agents = agents,
            random = Random(7),
            pacing = TablePacing(TableTurnLimit.FAST),
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
            whisperMaxRounds = 1,
        ).play(ClocktowerTable(game = game0))

        assertTrue(endTable.game.isFinished)
        // 赌徒(2)、僧侣(3)、小恶魔(5)、疯子假小恶魔(6) 在第1夜绝不能行动
        assertFalse("赌徒不能在首夜行动", 2 in night1AskedSeats)
        assertFalse("僧侣不能在首夜行动", 3 in night1AskedSeats)
        assertFalse("小恶魔不能在首夜行动", 5 in night1AskedSeats)
        assertFalse("假小恶魔疯子不能在首夜行动", 6 in night1AskedSeats)
        // 洗衣妇(1)仅第1夜收到1条首夜密信，第2夜不再重复收到
        assertEquals(1, endTable.transcript.count { it.seat == 1 && it.kind == ClocktowerMsgKind.NIGHT_SECRET })
        assertTrue("第2夜应轮到赌徒/僧侣/小恶魔等非首夜角色行动", night2AskedSeats.containsAll(listOf(2, 3, 5)))
    }

    @Test
    fun `提名阶段允许全员不提名跳过并支持提前结束提名直接入黄昏`() = runBlocking {
        withTimeout(15_000L) {
            val roles = listOf(
                ClocktowerRole.WASHERWOMAN,
                ClocktowerRole.EMPATH,
                ClocktowerRole.MONK,
                ClocktowerRole.POISONER,
                ClocktowerRole.IMP,
            )
            val players = roles.mapIndexed { idx, role ->
                val seat = idx + 1
                ClocktowerPlayer(
                    seat = seat,
                    friendId = "s$seat",
                    name = "P$seat",
                    trueRole = role,
                    effectiveRole = role,
                    apparentRole = role,
                    isHuman = seat == 1,
                )
            }
            val askedPrompts = mutableListOf<String>()
            val controls = ClocktowerLiveControls()
            val seat1Human = TableHumanSeatAI()
            val askedSeats = mutableListOf<Int>()

            val agents = players.associate { p ->
                val ai: IAI = if (p.seat == 1) {
                    seat1Human
                } else {
                    object : IAI {
                        override var brandName = "AI"
                        override var company = "AI"
                        override var modelSet = mutableSetOf<String>()
                        override val supportsJsonMode = true
                        override suspend fun requestModel() = Unit
                        @Suppress("DEPRECATION")
                        override suspend fun chat(message: String, model: String) = ""
                        override suspend fun chat(
                            messages: List<ChatMessage>, model: String, systemPrompt: String?,
                            enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                        ): String {
                            val sys = systemPrompt.orEmpty()
                            val actionPart = sys.substringAfterLast("行动说明：", "")
                            askedSeats += p.seat
                            askedPrompts += actionPart
                            // 2号先跳过，3号故意慢等待以验证“结束提名”立即中断并入黄昏
                            if (p.seat == 3) delay(5_000L)
                            return """{"target":null,"reason":"暂无把握"}"""
                        }
                        override fun chatStream(
                            messages: List<ChatMessage>, model: String, systemPrompt: String?,
                            enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                        ): Flow<ChatDelta> = flow { emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch))) }
                    }
                }
                p.seat to ClocktowerSeatAgent(p.friendId, "mock", false, ai)
            }

            val initial = ClocktowerTable(
                game = ClocktowerGame(day = 1, phase = ClocktowerPhase.DAY_NOMINATION, players = players),
            )
            val capturedSnapshots = mutableListOf<ClocktowerTable>()
            var humanNominationRequested = false
            val director = ClocktowerDirector(
                agents = agents,
                random = Random(3),
                pacing = TablePacing(TableTurnLimit.FAST),
                streamIntervalMs = 0L,
                duskPauseMs = 0L,
                controls = controls,
                onHumanRequest = { req ->
                    if (req is ClocktowerHumanRequest.Nomination) {
                        humanNominationRequested = true
                    }
                },
                onTranscript = { t -> capturedSnapshots += t },
            )

            val humanResponder = launch {
                while (!seat1Human.waiting) {
                    delay(10L)
                }
                seat1Human.submit("""{"target":null}""")
            }
            val stopper = launch {
                while (3 !in askedSeats) {
                    delay(15L)
                }
                delay(20L)
                controls.advancePhase()
            }
            lateinit var playRunner: kotlinx.coroutines.Job
            playRunner = launch {
                director.play(initial) { updated ->
                    capturedSnapshots += updated
                    if (updated.game.phase == ClocktowerPhase.OTHER_NIGHT) {
                        playRunner.cancel()
                    }
                }
            }
            playRunner.join()
            humanResponder.cancel()
            stopper.cancel()

            assertTrue("应轮到人类 1号 进行可选提名", humanNominationRequested)
            assertTrue("提示词应明确告知并非人人都必须提名且可无人提名", askedPrompts.any { it.contains("并非人人都必须提名") && it.contains("无人提名") })
            assertTrue("第1天应无人被提名且未进入处决", capturedSnapshots.any { it.game.publicHistory.any { h -> h.contains("今日无人被处决") } })
            assertFalse("点击结束提名后不应继续询问 4号 与 5号", 4 in askedSeats || 5 in askedSeats)
        }
    }

    @Test
    fun `自认僵怖的疯子在白天有人死亡的夜晚不会被唤醒`() = runBlocking {
        val players = listOf(
            ClocktowerPlayer(1, "f1", "P1", trueRole = ClocktowerRole.MASTERMIND),
            ClocktowerPlayer(2, "f2", "P2", trueRole = ClocktowerRole.ZOMBUUL),
            ClocktowerPlayer(3, "f3", "P3", trueRole = ClocktowerRole.PROFESSOR),
            ClocktowerPlayer(4, "f4", "P4", trueRole = ClocktowerRole.LUNATIC, apparentRole = ClocktowerRole.ZOMBUUL),
            ClocktowerPlayer(5, "f5", "P5", trueRole = ClocktowerRole.PACIFIST),
        )
        val nightWokenSeats = mutableListOf<Int>()
        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                p.friendId,
                "mock",
                false,
                object : IAI {
                    override var brandName = "AI"
                    override var company = "AI"
                    override var modelSet = mutableSetOf<String>()
                    override val supportsJsonMode = true
                    override suspend fun requestModel() = Unit
                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String) = ""
                    override suspend fun chat(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): String {
                        val sys = systemPrompt.orEmpty()
                        if (!jsonMode && !sys.contains("【输出要求】")) return "${p.seat}号发言。"
                        if (sys.contains("target")) {
                            nightWokenSeats += p.seat
                        }
                        return """{"target":null,"reason":"略"}"""
                    }
                    override fun chatStream(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): Flow<ChatDelta> = flow { emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch))) }
                },
            )
        }
        val game = ClocktowerGame(
            day = 3,
            phase = ClocktowerPhase.OTHER_NIGHT,
            players = players,
            script = ClocktowerScript.BAD_MOON_RISING,
            nobodyDiedToday = false,
        )
        val director = ClocktowerDirector(
            agents = agents,
            random = Random(1),
            pacing = TablePacing(TableTurnLimit.FAST),
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
        )
        var afterNightTable: ClocktowerTable? = null
        val job = launch {
            director.play(ClocktowerTable(game = game)) { updated ->
                if (updated.game.phase == ClocktowerPhase.DAY_WHISPER) {
                    afterNightTable = updated
                    throw CancellationException("stop after night 3")
                }
            }
        }
        try {
            job.join()
        } catch (_: Throwable) {
        }
        assertNotNull(afterNightTable)
        assertFalse("白天有人死亡时，真僵怖(2)与假僵怖疯子(4)均不应在当夜被唤醒", 2 in nightWokenSeats || 4 in nightWokenSeats)
    }

    @Test
    fun `哲学家首夜选择在场钟表匠时双方均应在首夜收到信息`() = runBlocking {
        val players = listOf(
            ClocktowerPlayer(1, "f1", "P1", trueRole = ClocktowerRole.PHILOSOPHER),
            ClocktowerPlayer(2, "f2", "P2", trueRole = ClocktowerRole.CLOCKMAKER),
            ClocktowerPlayer(3, "f3", "P3", trueRole = ClocktowerRole.SAVANT),
            ClocktowerPlayer(4, "f4", "P4", trueRole = ClocktowerRole.PIT_HAG),
            ClocktowerPlayer(5, "f5", "P5", trueRole = ClocktowerRole.VORTEX),
        )
        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                p.friendId,
                "stub",
                false,
                object : IAI {
                    override var brandName = "AI"
                    override var company = "AI"
                    override var modelSet = mutableSetOf<String>()
                    override val supportsJsonMode = true
                    override suspend fun requestModel() = Unit
                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String) = ""
                    override suspend fun chat(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): String {
                        val user = messages.lastOrNull()?.content.orEmpty()
                        val sys = systemPrompt.orEmpty()
                        return when {
                            user.contains("哲学家") && sys.contains("\"role\"") -> """{"role":"钟表匠","reason":"声明钟表匠"}"""
                            !jsonMode && !sys.contains("【输出要求】") -> "${p.seat}号发言。"
                            else -> """{"target":null,"reason":"略"}"""
                        }
                    }
                    override fun chatStream(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): Flow<ChatDelta> = flow { emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch))) }
                },
            )
        }
        val game = ClocktowerGame(
            day = 1,
            phase = ClocktowerPhase.FIRST_NIGHT,
            players = players,
            script = ClocktowerScript.SECTS_AND_VIOLETS,
        )
        val director = ClocktowerDirector(
            agents = agents,
            random = Random(1),
            pacing = TablePacing(TableTurnLimit.FAST),
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
        )
        var afterFirstNight: ClocktowerTable? = null
        val job = launch {
            director.play(ClocktowerTable(game = game)) { updated ->
                if (updated.game.phase == ClocktowerPhase.DAY_WHISPER) {
                    afterFirstNight = updated
                    throw CancellationException("stop after night 1")
                }
            }
        }
        try {
            job.join()
        } catch (_: Throwable) {
        }
        val table = requireNotNull(afterFirstNight)
        val philClockMsg = table.transcript.firstOrNull {
            it.seat == 1 && it.kind == ClocktowerMsgKind.NIGHT_SECRET &&
                it.text.contains("钟表匠") && !it.text.contains("你声明并获得了")
        }
        val origClockMsg = table.transcript.firstOrNull {
            it.seat == 2 && it.kind == ClocktowerMsgKind.NIGHT_SECRET && it.text.contains("钟表匠")
        }
        assertNotNull("哲学家首夜声明钟表匠后也应在首夜收到钟表匠信息", philClockMsg)
        assertNotNull("原钟表匠被哲学家喝醉后首夜也仍应被唤醒收到钟表匠信息", origClockMsg)
        assertTrue(table.game.player(2).drunk)
    }

    @Test
    fun `说书人裁定收到醒目的醉酒中毒与涡流全局警告及全场参考`() = runBlocking {
        val players = listOf(
            ClocktowerPlayer(1, "f1", "P1", trueRole = ClocktowerRole.SAVANT, drunk = true),
            ClocktowerPlayer(2, "f2", "P2", trueRole = ClocktowerRole.CLOCKMAKER),
            ClocktowerPlayer(3, "f3", "P3", trueRole = ClocktowerRole.GOSSIP, poisoned = true),
            ClocktowerPlayer(4, "f4", "P4", trueRole = ClocktowerRole.WITCH),
            ClocktowerPlayer(5, "f5", "P5", trueRole = ClocktowerRole.VORTEX),
        )
        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                p.friendId,
                "stub",
                false,
                object : IAI {
                    override var brandName = "AI"
                    override var company = "AI"
                    override var modelSet = mutableSetOf<String>()
                    override val supportsJsonMode = true
                    override suspend fun requestModel() = Unit
                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String) = ""
                    override suspend fun chat(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): String = if (!jsonMode && !systemPrompt.orEmpty().contains("【输出要求】")) {
                        "${p.seat}号发言。"
                    } else {
                        """{"target":null,"reason":"略"}"""
                    }
                    override fun chatStream(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): Flow<ChatDelta> = flow { emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch))) }
                },
            )
        }
        val storytellerRequests = mutableListOf<ClocktowerHumanRequest>()
        val storytellerAi = object : IAI {
            override var brandName = "Human"
            override var company = "Human"
            override var modelSet = mutableSetOf<String>()
            override val supportsJsonMode = true
            override suspend fun requestModel() = Unit
            @Suppress("DEPRECATION")
            override suspend fun chat(message: String, model: String) = ""
            override suspend fun chat(
                messages: List<ChatMessage>, model: String, systemPrompt: String?,
                enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
            ): String = if (jsonMode) """{"target":null,"reason":"跳过"}""" else messages.last().content
            override fun chatStream(
                messages: List<ChatMessage>, model: String, systemPrompt: String?,
                enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
            ): Flow<ChatDelta> = flow { emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch))) }
        }
        val game = ClocktowerGame(
            day = 2,
            phase = ClocktowerPhase.DAY_PUBLIC,
            players = players,
            script = ClocktowerScript.SECTS_AND_VIOLETS,
            humanStoryteller = true,
            gossipStatementToday = "5号是涡流",
            gossipSpeakerSeatToday = 3,
        )
        val director = ClocktowerDirector(
            agents = agents,
            random = Random(1),
            pacing = TablePacing(TableTurnLimit.FAST),
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
            storytellerAi = storytellerAi,
            onHumanRequest = { req ->
                if (req is ClocktowerHumanRequest.StorytellerInfo || req is ClocktowerHumanRequest.StorytellerTargetPick) {
                    storytellerRequests += req
                }
            },
        )
        val table0 = ClocktowerTable(game = game)
        val job = launch {
            director.play(table0) { updated ->
                if (updated.game.phase == ClocktowerPhase.DAY_NOMINATION || updated.game.day >= 3) {
                    throw CancellationException("stop after night 2 gossip")
                }
            }
        }
        // 用 OTHER_NIGHT 跑一轮即可覆盖 Gossip 裁定；同时直接测 DAY_PUBLIC 的 Savant
        try {
            job.join()
        } catch (_: Throwable) {
        }
        val savantReq = storytellerRequests.filterIsInstance<ClocktowerHumanRequest.StorytellerInfo>()
            .firstOrNull { it.seat == 1 }
        assertNotNull("人类说书人应收到博学者信息审核", savantReq)
        val alert = savantReq!!.alertBanner.orEmpty()
        assertTrue("应醒目提示醉酒状态与原因", alert.contains("醉酒") && !savantReq.isHealthyAndSober)
        assertTrue("应醒目提示涡流全局生效", alert.contains("涡流全局生效"))
        assertTrue("博学者裁定应附带全场实态供说书人判断", savantReq.contextSummary.contains("全场实态"))
    }

    private fun jsonMemoryStore(onSaved: (String, ClocktowerSnapshot) -> Unit = { _, _ -> }): Pair<MutableMap<String, String>, ClocktowerGameStore> {
        val rawMap = mutableMapOf<String, String>()
        val codec = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val store = object : ClocktowerGameStore {
            override suspend fun save(
                id: String,
                table: ClocktowerTable,
                createdAt: Long,
                customPrompt: String?,
                limitName: String,
                thinkingOff: Set<Int>,
            ) {
                val snap = ClocktowerSnapshot(table, customPrompt, limitName, thinkingOff, table.game.players.any { it.isHuman })
                rawMap[id] = codec.encodeToString(ClocktowerSnapshot.serializer(), snap)
                onSaved(id, snap)
            }

            override suspend fun load(id: String): ClocktowerSnapshot? =
                rawMap[id]?.let { codec.decodeFromString(ClocktowerSnapshot.serializer(), it) }

            override suspend fun summaries(): List<ClocktowerGameSummary> = emptyList()
            override suspend fun delete(id: String) { rawMap.remove(id) }
            override suspend fun deleteFinished() = Unit
        }
        return rawMap to store
    }

    @Test
    fun `公开聊天每次发言都实时落库且重进保留点名反驳发言顺序`() = runBlocking {
        var saveCount = 0
        val (rawMap, store) = jsonMemoryStore { _, _ -> saveCount++ }
        val spokenOrderPhase1 = mutableListOf<Int>()
        val spokenOrderPhase2 = mutableListOf<Int>()
        val seat1Done = CompletableDeferred<Unit>()
        val gateOnSeat4 = CompletableDeferred<Unit>()
        val resumedMode = AtomicBoolean(false)

        val players = listOf(
            ClocktowerPlayer(1, "f1", "1号", trueRole = ClocktowerRole.WASHERWOMAN),
            ClocktowerPlayer(2, "f2", "2号", trueRole = ClocktowerRole.EMPATH),
            ClocktowerPlayer(3, "f3", "3号", trueRole = ClocktowerRole.CHEF),
            ClocktowerPlayer(4, "f4", "4号", trueRole = ClocktowerRole.POISONER),
            ClocktowerPlayer(5, "f5", "5号", trueRole = ClocktowerRole.IMP),
        )
        val startTable = ClocktowerTable(
            game = ClocktowerGame(day = 1, phase = ClocktowerPhase.DAY_PUBLIC, players = players),
        )
        store.save("g-pub", startTable, 1L, null, "FAST", emptySet())
        saveCount = 0

        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                p.friendId, "mock", false,
                object : IAI {
                    override var brandName = "AI"
                    override var company = "AI"
                    override var modelSet = mutableSetOf<String>()
                    override val supportsJsonMode = true
                    override suspend fun requestModel() = Unit
                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String) = ""
                    override suspend fun chat(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): String {
                        val sys = systemPrompt.orEmpty()
                        if (jsonMode || sys.contains("【输出要求】")) {
                            return when {
                                sys.contains("target 可填 null") && sys.contains("提名") -> """{"target":null,"reason":"略"}"""
                                else -> """{"target":1,"reason":"略"}"""
                            }
                        }
                        if (!resumedMode.get()) {
                            spokenOrderPhase1 += p.seat
                            if (p.seat == 4) {
                                gateOnSeat4.await()
                            }
                            return if (p.seat == 1) "我是洗衣妇，点名4号回应一下！" else "${p.seat}号发言完毕。"
                        } else {
                            spokenOrderPhase2 += p.seat
                            if (p.seat == 1) return "${p.seat}号补充。"
                            return "${p.seat}号续播发言。"
                        }
                    }

                    override fun chatStream(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): Flow<ChatDelta> = flow {
                        emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch)))
                    }
                },
            )
        }

        val controller1 = ClocktowerController(
            store = store,
            agentsFor = { agents.getValue(it.seat) },
            pacing = TablePacing(TableTurnLimit.FAST),
            random = Random(7),
        )
        val job1 = launch {
            try {
                controller1.resume("g-pub")
            } catch (_: CancellationException) {
            }
        }
        // 等到 1 号说完并实时落库（4号刚好进入等待门控时，1号的发言应早已进库且 pendingMentions 含 4）
        while ((store.load("g-pub")?.table?.transcript?.count { it.seat == 1 } ?: 0) == 0) {
            delay(5)
        }
        assertTrue("1号刚说完就应实时写库，无需等到退桌", saveCount >= 1)
        val midSnap = store.load("g-pub")!!
        assertEquals(listOf(4), midSnap.table.game.publicPendingMentionsToday)

        // 模拟直接丢弃 controller1（不调用 closeTable/leaveTable，等同强杀重进）
        job1.cancel()
        job1.join()
        assertFalse("rawMap 应已持久化", rawMap["g-pub"].isNullOrBlank())

        // 用全新 controller2 从 JSON 反序列化恢复
        resumedMode.set(true)
        val controller2 = ClocktowerController(
            store = store,
            agentsFor = { agents.getValue(it.seat) },
            pacing = TablePacing(TableTurnLimit.FAST),
            random = Random(7),
        )
        val job2 = launch {
            try {
                controller2.resume("g-pub")
            } catch (_: CancellationException) {
            }
        }
        withTimeout(10_000) {
            while (controller2.state.value.table == null || controller2.state.value.table?.game?.phase == ClocktowerPhase.DAY_PUBLIC) {
                delay(10)
            }
        }
        job2.cancel()
        job2.join()

        assertEquals("恢复后首个公聊接麦者应严格按点名顺序轮到4号", 4, spokenOrderPhase2.firstOrNull())
        val finalSnap = store.load("g-pub")!!
        val seat1PublicCount = finalSnap.table.transcript.count {
            it.day == 1 && it.phase == ClocktowerPhase.DAY_PUBLIC && it.seat == 1 && it.kind == ClocktowerMsgKind.SPEECH
        }
        assertEquals("1号只应计1次首轮发言（未重复重放）", 1, seat1PublicCount)
    }

    @Test
    fun `投票阶段中途退出重进续接未完成投票而不丢失提名陈词或重复投票`() = runBlocking {
        val (_, store) = jsonMemoryStore()
        val votePromptsBeforePause = mutableListOf<Int>()
        val votePromptsAfterResume = mutableListOf<Int>()
        val defenseDoneSignal = CompletableDeferred<Unit>()
        val allowFinishVote = CompletableDeferred<Unit>()
        val resumedMode = AtomicBoolean(false)

        val players = listOf(
            ClocktowerPlayer(1, "f1", "1号", trueRole = ClocktowerRole.WASHERWOMAN),
            ClocktowerPlayer(2, "f2", "2号", trueRole = ClocktowerRole.EMPATH),
            ClocktowerPlayer(3, "f3", "3号", trueRole = ClocktowerRole.CHEF),
            ClocktowerPlayer(4, "f4", "4号", trueRole = ClocktowerRole.POISONER),
            ClocktowerPlayer(5, "f5", "5号", trueRole = ClocktowerRole.IMP),
        )
        store.save(
            "g-vote",
            ClocktowerTable(game = ClocktowerGame(day = 1, phase = ClocktowerPhase.DAY_NOMINATION, players = players)),
            1L, null, "FAST", emptySet(),
        )

        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                p.friendId, "mock", false,
                object : IAI {
                    override var brandName = "AI"
                    override var company = "AI"
                    override var modelSet = mutableSetOf<String>()
                    override val supportsJsonMode = true
                    override suspend fun requestModel() = Unit
                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String) = ""
                    override suspend fun chat(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): String {
                        val sys = systemPrompt.orEmpty()
                        if (sys.contains("是否发起提名")) {
                            return if (p.seat == 1) """{"target":5,"reason":"怀疑5"}""" else """{"target":null,"reason":"略"}"""
                        }
                        if (sys.contains("是否投出赞成处决票")) {
                            if (!resumedMode.get()) {
                                votePromptsBeforePause += p.seat
                                if (p.seat == 1) {
                                    return """{"vote":true,"reason":"投5"}"""
                                }
                                allowFinishVote.await()
                                return """{"vote":true,"reason":"投5"}"""
                            } else {
                                votePromptsAfterResume += p.seat
                                return """{"vote":true,"reason":"投5"}"""
                            }
                        }
                        return if (p.seat == 1) "我提名5号陈词完毕。" else "5号辩护完毕。"
                    }

                    override fun chatStream(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): Flow<ChatDelta> = flow {
                        emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch)))
                    }
                },
            )
        }

        val controller1 = ClocktowerController(store, { agents.getValue(it.seat) }, Random(2), pacing = TablePacing(TableTurnLimit.FAST))
        val job1 = launch {
            try { controller1.resume("g-vote") } catch (_: CancellationException) {}
        }
        // 等到 1 号投出第 1 票并实时写入数据库后立即中断
        withTimeout(10_000) {
            while (store.load("g-vote")?.table?.game?.activeVote?.votesBySeat?.containsKey(1) != true) {
                delay(5)
            }
        }
        val midSnap = store.load("g-vote")!!
        assertEquals(ClocktowerPhase.DAY_VOTE, midSnap.table.game.phase)
        assertTrue(midSnap.table.game.activeVote!!.prosecutionDone)
        assertTrue(midSnap.table.game.activeVote!!.defenseDone)

        job1.cancel()
        job1.join()

        resumedMode.set(true)
        val controller2 = ClocktowerController(store, { agents.getValue(it.seat) }, Random(2), pacing = TablePacing(TableTurnLimit.FAST))
        val job2 = launch {
            try { controller2.resume("g-vote") } catch (_: CancellationException) {}
        }
        withTimeout(10_000) {
            while ((store.load("g-vote")?.table?.game?.nominations?.size ?: 0) == 0) {
                delay(10)
            }
        }
        job2.cancel()
        job2.join()

        assertFalse("恢复后已投过票的 1 号不得被再次请求投票", 1 in votePromptsAfterResume)
        val afterSnap = store.load("g-vote")!!
        val nom = afterSnap.table.game.nominations.first()
        assertEquals("恢复后全员 5 票均应完整结算到提名记录", 5, nom.yesVoters.size)
        assertEquals("提名陈词只应保留 1 条", 1, afterSnap.table.transcript.count { it.phase == ClocktowerPhase.DAY_VOTE && it.seat == 1 && it.kind == ClocktowerMsgKind.SPEECH })
        assertEquals("被提名辩护只应保留 1 条", 1, afterSnap.table.transcript.count { it.phase == ClocktowerPhase.DAY_VOTE && it.seat == 5 && it.kind == ClocktowerMsgKind.SPEECH })
    }

    @Test
    fun `首夜多名爪牙逐位实时落库且中途退出不重复唤醒已确认爪牙`() = runBlocking {
        val (_, store) = jsonMemoryStore()
        val seenMinionSeatsPhase1 = mutableListOf<Int>()
        val seenMinionSeatsPhase2 = mutableListOf<Int>()
        val resumedMode = AtomicBoolean(false)
        val holdSecondMinion = CompletableDeferred<Unit>()

        val players = listOf(
            ClocktowerPlayer(1, "f1", "1号", trueRole = ClocktowerRole.WASHERWOMAN),
            ClocktowerPlayer(2, "f2", "2号", trueRole = ClocktowerRole.EMPATH),
            ClocktowerPlayer(3, "f3", "3号", trueRole = ClocktowerRole.CHEF),
            ClocktowerPlayer(4, "f4", "4号", trueRole = ClocktowerRole.BUTLER),
            ClocktowerPlayer(5, "f5", "5号", trueRole = ClocktowerRole.POISONER),
            ClocktowerPlayer(6, "f6", "6号", trueRole = ClocktowerRole.SPY),
            ClocktowerPlayer(7, "f7", "7号", trueRole = ClocktowerRole.IMP),
        )
        store.save(
            "g-night",
            ClocktowerTable(game = ClocktowerGame(day = 1, phase = ClocktowerPhase.FIRST_NIGHT, players = players, humanStoryteller = true)),
            1L, null, "FAST", emptySet(),
        )

        val stAi = object : IAI {
            override var brandName = "Human"
            override var company = "Human"
            override var modelSet = mutableSetOf<String>()
            override suspend fun requestModel() = Unit
            @Suppress("DEPRECATION")
            override suspend fun chat(message: String, model: String) = ""
            override suspend fun chat(
                messages: List<ChatMessage>, model: String, systemPrompt: String?,
                enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
            ): String {
                val prompt = messages.last().content
                if (prompt.contains("爪牙互认")) {
                    // 从 progress/请求先后顺序区分：第 1 次 5 号，第 2 次 6 号
                    if (!resumedMode.get()) {
                        val idx = seenMinionSeatsPhase1.size
                        val seat = if (idx == 0) 5 else 6
                        seenMinionSeatsPhase1 += seat
                        if (seat == 6) holdSecondMinion.await()
                    } else {
                        seenMinionSeatsPhase2 += 6
                    }
                }
                return prompt
            }
        }
        val dummyAgents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                p.friendId, "mock", false,
                object : IAI {
                    override var brandName = "AI"
                    override var company = "AI"
                    override var modelSet = mutableSetOf<String>()
                    override suspend fun requestModel() = Unit
                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String) = ""
                    override suspend fun chat(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): String = if (systemPrompt.orEmpty().contains("target")) """{"target":1,"reason":"ok"}""" else "ok"
                },
            )
        }

        val c1 = ClocktowerController(store, { dummyAgents.getValue(it.seat) }, Random(1), pacing = TablePacing(TableTurnLimit.FAST), storytellerAi = stAi)
        val job1 = launch { try { c1.resume("g-night") } catch (_: CancellationException) {} }
        withTimeout(10_000) {
            while ("first_minion_5" !in store.load("g-night")?.table?.game?.nightCompletedKeys.orEmpty()) {
                delay(5)
            }
            while (seenMinionSeatsPhase1.size < 2) {
                delay(5)
            }
        }
        job1.cancel()
        job1.join()

        resumedMode.set(true)
        val c2 = ClocktowerController(store, { dummyAgents.getValue(it.seat) }, Random(1), pacing = TablePacing(TableTurnLimit.FAST), storytellerAi = stAi)
        val job2 = launch { try { c2.resume("g-night") } catch (_: CancellationException) {} }
        withTimeout(10_000) {
            while (store.load("g-night")?.table?.transcript?.any {
                    it.seat == 6 && it.kind == ClocktowerMsgKind.NIGHT_SECRET && it.text.contains("爪牙互认")
                } != true
            ) {
                delay(5)
            }
        }
        job2.cancel()
        job2.join()

        assertEquals("恢复后不应再重新确认 5 号爪牙，应只继续确认 6 号爪牙", listOf(6), seenMinionSeatsPhase2)
        assertEquals(
            "5号爪牙互认密信只应有 1 条",
            1,
            store.load("g-night")!!.table.transcript.count {
                it.seat == 5 && it.kind == ClocktowerMsgKind.NIGHT_SECRET && it.text.contains("爪牙互认")
            },
        )
    }

    @Test
    fun `白天私聊密室中途退出重进续接未说完轮次而不重新发起首轮邀约`() = runBlocking {
        val (_, store) = jsonMemoryStore()
        val room1SpeakersBefore = mutableListOf<Int>()
        val room1SpeakersAfter = mutableListOf<Int>()
        val invitePromptsAfter = mutableListOf<Int>()
        val resumedMode = AtomicBoolean(false)
        val gateOnSeat2 = CompletableDeferred<Unit>()

        val players = listOf(
            ClocktowerPlayer(1, "f1", "1号", trueRole = ClocktowerRole.WASHERWOMAN),
            ClocktowerPlayer(2, "f2", "2号", trueRole = ClocktowerRole.EMPATH),
            ClocktowerPlayer(3, "f3", "3号", trueRole = ClocktowerRole.CHEF),
            ClocktowerPlayer(4, "f4", "4号", trueRole = ClocktowerRole.POISONER),
            ClocktowerPlayer(5, "f5", "5号", trueRole = ClocktowerRole.IMP),
        )
        store.save(
            "g-whisper",
            ClocktowerTable(game = ClocktowerGame(day = 1, phase = ClocktowerPhase.DAY_WHISPER, players = players)),
            1L, null, "FAST", emptySet(),
        )

        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                p.friendId, "mock", false,
                object : IAI {
                    override var brandName = "AI"
                    override var company = "AI"
                    override var modelSet = mutableSetOf<String>()
                    override val supportsJsonMode = true
                    override suspend fun requestModel() = Unit
                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String) = ""
                    override suspend fun chat(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): String {
                        val sys = systemPrompt.orEmpty()
                        val action = sys.substringAfterLast("行动说明：", "")
                        val userMsg = messages.lastOrNull()?.content.orEmpty()
                        if (jsonMode || sys.contains("【输出要求】")) {
                            return when {
                                action.contains("自由私聊") -> {
                                    val isRound1 = action.contains("进入自由私聊阶段")
                                    if (resumedMode.get() && isRound1) invitePromptsAfter += p.seat
                                    if (!isRound1) {
                                        """{"target":null,"reason":"略"}"""
                                    } else {
                                        when (p.seat) {
                                            1 -> """{"target":2,"reason":"互选2"}"""
                                            2 -> """{"target":1,"reason":"互选1"}"""
                                            else -> """{"target":null,"reason":"略"}"""
                                        }
                                    }
                                }
                                else -> """{"target":null,"reason":"略"}"""
                            }
                        }
                        if (userMsg.contains("密室")) {
                            if (!resumedMode.get()) {
                                room1SpeakersBefore += p.seat
                                if (p.seat == 2) gateOnSeat2.await()
                                return "1号第1句私聊。"
                            } else {
                                room1SpeakersAfter += p.seat
                                return "${p.seat}号续聊。"
                            }
                        }
                        return "公聊。"
                    }

                    override fun chatStream(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): Flow<ChatDelta> = flow {
                        emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch)))
                    }
                },
            )
        }

        val c1 = ClocktowerController(store, { agents.getValue(it.seat) }, Random(1), pacing = TablePacing(TableTurnLimit.FAST))
        val job1 = launch { try { c1.resume("g-whisper") } catch (_: CancellationException) {} }
        // 等 1 号完成密室第 1 句话并落库，且 2 号刚进入门控
        withTimeout(10_000) {
            while ((store.load("g-whisper")?.table?.game?.whisperCheckpoint?.roomTurnsDone?.get("1-2") ?: 0) < 1) {
                delay(5)
            }
            while (2 !in room1SpeakersBefore) {
                delay(5)
            }
        }
        job1.cancel()
        job1.join()

        val savedMid = store.load("g-whisper")!!
        assertEquals(listOf(listOf(1, 2)), savedMid.table.game.whisperCheckpoint!!.activeRooms)
        assertEquals(1, savedMid.table.game.whisperCheckpoint!!.roomTurnsDone["1-2"])

        resumedMode.set(true)
        val c2 = ClocktowerController(store, { agents.getValue(it.seat) }, Random(1), pacing = TablePacing(TableTurnLimit.FAST))
        val job2 = launch { try { c2.resume("g-whisper") } catch (_: CancellationException) {} }
        withTimeout(10_000) {
            while (store.load("g-whisper")?.table?.game?.phase == ClocktowerPhase.DAY_WHISPER) {
                delay(10)
            }
        }
        job2.cancel()
        job2.join()

        assertTrue("重进第1轮未结束密室时不应再重复发第1轮私聊邀约", invitePromptsAfter.isEmpty())
        assertEquals("应从第1轮被中断的第2位（2号）起继续说完剩余3句密室发言（2, 1, 2）", listOf(2, 1, 2), room1SpeakersAfter)
    }

    @Test
    fun `首夜并发唤醒独立信息角色且侍女与数学家严格在并发波之后结算`() = runBlocking {
        val players = listOf(
            ClocktowerPlayer(1, "f1", "1号", trueRole = ClocktowerRole.FORTUNE_TELLER),
            ClocktowerPlayer(2, "f2", "2号", trueRole = ClocktowerRole.DREAMER),
            ClocktowerPlayer(3, "f3", "3号", trueRole = ClocktowerRole.BUTLER),
            ClocktowerPlayer(4, "f4", "4号", trueRole = ClocktowerRole.SEAMSTRESS),
            ClocktowerPlayer(5, "f5", "5号", trueRole = ClocktowerRole.CHAMBERMAID),
            ClocktowerPlayer(6, "f6", "6号", trueRole = ClocktowerRole.MATHEMATICIAN),
            ClocktowerPlayer(7, "f7", "7号", trueRole = ClocktowerRole.IMP),
        )
        val parallelInFlight = AtomicInteger(0)
        val maxParallelInFlight = AtomicInteger(0)
        val finishedOrder = Collections.synchronizedList(mutableListOf<Int>())

        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                p.friendId,
                "mock",
                false,
                object : IAI {
                    override var brandName = "AI"
                    override var company = "AI"
                    override var modelSet = mutableSetOf<String>()
                    override val supportsJsonMode = true
                    override suspend fun requestModel() = Unit
                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String) = ""
                    override suspend fun chat(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): String {
                        val sys = systemPrompt.orEmpty()
                        if (p.seat in 1..4) {
                            val now = parallelInFlight.incrementAndGet()
                            while (true) {
                                val prev = maxParallelInFlight.get()
                                if (now <= prev || maxParallelInFlight.compareAndSet(prev, now)) break
                            }
                            delay(60L)
                            parallelInFlight.decrementAndGet()
                        }
                        finishedOrder += p.seat
                        return when {
                            sys.contains("first") -> """{"first":1,"second":2,"reason":"查验"}"""
                            else -> """{"target":1,"reason":"选1"}"""
                        }
                    }
                    override fun chatStream(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): Flow<ChatDelta> = flow {
                        emit(ChatDelta(content = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch)))
                    }
                },
            )
        }

        val initial = ClocktowerTable(
            game = ClocktowerGame(
                day = 1,
                phase = ClocktowerPhase.FIRST_NIGHT,
                players = players,
                script = ClocktowerScript.SECTS_AND_VIOLETS,
                nightProgressStep = 5,
            ),
        )
        var afterFirstNight: ClocktowerTable? = null
        val director = ClocktowerDirector(
            agents = agents,
            random = Random(1),
            pacing = TablePacing(TableTurnLimit.FAST),
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
        )
        val job = launch {
            director.play(initial) { updated ->
                if (afterFirstNight == null && updated.game.phase != ClocktowerPhase.FIRST_NIGHT) {
                    afterFirstNight = updated
                    throw CancellationException("stop after first night")
                }
            }
        }
        try {
            job.join()
        } catch (_: CancellationException) {
        }

        assertTrue("独立夜醒角色（占卜师/筑梦师/管家/女裁缝）应并发执行，实际最大并发=${maxParallelInFlight.get()}", maxParallelInFlight.get() >= 2)
        val chambermaidIdx = finishedOrder.indexOf(5)
        assertTrue("侍女必须被唤醒执行", chambermaidIdx >= 0)
        for (s in listOf(1, 2, 3, 4)) {
            assertTrue("侍女(5号)必须在独立并发角色 ${s}号之后唤醒", chambermaidIdx > finishedOrder.indexOf(s))
        }
        val finalGame = afterFirstNight!!.game
        assertTrue(finalGame.player(1).registeredWokeTonight)
        assertTrue(finalGame.player(2).registeredWokeTonight)
        assertTrue(finalGame.player(3).registeredWokeTonight)
        assertTrue(finalGame.player(4).registeredWokeTonight)
        assertNotNull(finalGame.player(3).butlerMasterSeat)
    }

    @Test
    fun `密室第3人双方互选不同人时并发确认且轻量决策关闭深度思考`() = runBlocking {
        val players = listOf(
            ClocktowerPlayer(1, "f1", "1号", trueRole = ClocktowerRole.WASHERWOMAN),
            ClocktowerPlayer(2, "f2", "2号", trueRole = ClocktowerRole.EMPATH),
            ClocktowerPlayer(3, "f3", "3号", trueRole = ClocktowerRole.CHEF),
            ClocktowerPlayer(4, "f4", "4号", trueRole = ClocktowerRole.SOLDIER),
            ClocktowerPlayer(5, "f5", "5号", trueRole = ClocktowerRole.IMP),
        )
        val confirmInFlight = AtomicInteger(0)
        val maxConfirmConcurrent = AtomicInteger(0)
        val whisperDecisionThinkings = Collections.synchronizedList(mutableListOf<Pair<String, Boolean>>())

        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                p.friendId,
                "mock",
                true,
                object : IAI {
                    override var brandName = "AI"
                    override var company = "AI"
                    override var modelSet = mutableSetOf<String>()
                    override val supportsJsonMode = true
                    override suspend fun requestModel() = Unit
                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String) = ""
                    override suspend fun chat(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): String {
                        val sys = systemPrompt.orEmpty()
                        val userMsg = messages.lastOrNull()?.content.orEmpty()
                        val combined = "$sys\n$userMsg"
                        return when {
                            combined.contains("进入自由私聊阶段") -> {
                                whisperDecisionThinkings += "invite" to enableThinking
                                when (p.seat) {
                                    1 -> """{"target":2,"reason":"找2"}"""
                                    2 -> """{"target":1,"reason":"找1"}"""
                                    else -> """{"target":null,"reason":"略"}"""
                                }
                            }
                            combined.contains("再拉第 3 位玩家") -> {
                                whisperDecisionThinkings += "thirdPick" to enableThinking
                                when (p.seat) {
                                    1 -> """{"target":3,"reason":"拉3"}"""
                                    2 -> """{"target":4,"reason":"拉4"}"""
                                    else -> """{"target":null,"reason":"略"}"""
                                }
                            }
                            combined.contains("提议邀请") -> {
                                whisperDecisionThinkings += "partnerConfirm" to enableThinking
                                val now = confirmInFlight.incrementAndGet()
                                while (true) {
                                    val prev = maxConfirmConcurrent.get()
                                    if (now <= prev || maxConfirmConcurrent.compareAndSet(prev, now)) break
                                }
                                delay(60L)
                                confirmInFlight.decrementAndGet()
                                """{"accept":true,"reason":"同意"}"""
                            }
                            combined.contains("一致同意邀请你加入") -> {
                                whisperDecisionThinkings += "thirdAccept" to enableThinking
                                """{"accept":true,"reason":"加入"}"""
                            }
                            else -> """{"target":null,"reason":"略"}"""
                        }
                    }
                    override fun chatStream(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): Flow<ChatDelta> = flow {
                        val text = chat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch)
                        emit(ChatDelta(content = text.ifBlank { "私聊发言。" }))
                    }
                },
            )
        }

        val initial = ClocktowerTable(game = ClocktowerGame(day = 1, phase = ClocktowerPhase.DAY_WHISPER, players = players))
        var afterWhisper: ClocktowerTable? = null
        val director = ClocktowerDirector(
            agents = agents,
            random = Random(1),
            pacing = TablePacing(TableTurnLimit.FAST),
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
            whisperMaxRounds = 1,
        )
        val job = launch {
            director.play(initial) { updated ->
                if (afterWhisper == null && updated.game.phase != ClocktowerPhase.DAY_WHISPER) {
                    afterWhisper = updated
                    throw CancellationException("stop after whisper")
                }
            }
        }
        try {
            job.join()
        } catch (_: CancellationException) {
        }

        assertTrue("同房间两人各自提议不同第3人时应并发向同伴确认，最大并发=${maxConfirmConcurrent.get()}", maxConfirmConcurrent.get() >= 2)
        val rooms = afterWhisper!!.game.whisperRoomsToday
        assertEquals(listOf(listOf(1, 2, 3)), rooms)
        assertTrue("私聊阶段所有轻量决策（邀约/第3人/确认/加入）都应自动关闭深度思考", whisperDecisionThinkings.isNotEmpty() && whisperDecisionThinkings.none { it.second })
    }

    @Test
    fun `中断恢复未完结密室时activeRooms过滤掉已满轮次的密室避免UI闪现`() = runBlocking {
        val players = listOf(
            ClocktowerPlayer(1, "f1", "1号", trueRole = ClocktowerRole.WASHERWOMAN),
            ClocktowerPlayer(2, "f2", "2号", trueRole = ClocktowerRole.EMPATH),
            ClocktowerPlayer(3, "f3", "3号", trueRole = ClocktowerRole.CHEF),
            ClocktowerPlayer(4, "f4", "4号", trueRole = ClocktowerRole.SOLDIER),
            ClocktowerPlayer(5, "f5", "5号", trueRole = ClocktowerRole.IMP),
        )
        val spokenInRoom34 = Collections.synchronizedList(mutableListOf<Int>())
        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                p.friendId,
                "mock",
                false,
                object : IAI {
                    override var brandName = "AI"
                    override var company = "AI"
                    override var modelSet = mutableSetOf<String>()
                    override val supportsJsonMode = true
                    override suspend fun requestModel() = Unit
                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String) = """{"target":null,"reason":"略"}"""
                    override suspend fun chat(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): String = """{"target":null,"reason":"略"}"""
                    override fun chatStream(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): Flow<ChatDelta> = flow {
                        spokenInRoom34 += p.seat
                        emit(ChatDelta(content = "${p.seat}号续聊。"))
                    }
                },
            )
        }
        val cp = ClocktowerWhisperCheckpoint(
            round = 1,
            activeRooms = listOf(listOf(1, 2), listOf(3, 4)),
            roomTurnsDone = mapOf("1-2" to 4, "3-4" to 0),
        )
        val initial = ClocktowerTable(
            game = ClocktowerGame(day = 1, phase = ClocktowerPhase.DAY_WHISPER, players = players, whisperCheckpoint = cp),
        )
        val emittedActiveRooms = Collections.synchronizedList(mutableListOf<List<List<Int>>>())
        val director = ClocktowerDirector(
            agents = agents,
            random = Random(1),
            pacing = TablePacing(TableTurnLimit.FAST),
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
            whisperMaxRounds = 1,
            onProgress = { prog ->
                if (prog.phase == ClocktowerPhase.DAY_WHISPER) {
                    emittedActiveRooms += prog.activeRooms
                }
            },
        )
        val job = launch {
            director.play(initial) { updated ->
                if (updated.game.phase != ClocktowerPhase.DAY_WHISPER) {
                    throw CancellationException("stop")
                }
            }
        }
        try {
            job.join()
        } catch (_: CancellationException) {
        }

        assertTrue(
            "已满轮次的 [1,2] 密室不得出现在恢复后的 activeRooms 中，实际=$emittedActiveRooms",
            emittedActiveRooms.all { snapshot -> snapshot.none { it == listOf(1, 2) } },
        )
        assertEquals("仅未完成的 [3,4] 密室按顺序说完 4 句", listOf(3, 4, 3, 4), spokenInRoom34)
    }

    @Test
    fun `askFreeText在批内触发nudgeThinking后对后续发言自动降级关闭深度思考`() = runBlocking {
        // 12人构成6组并发私聊密室（window = 5），前5组并发、第6组排队等候
        val players = (1..12).map { seat ->
            val role = if (seat == 12) ClocktowerRole.IMP else ClocktowerRole.WASHERWOMAN
            ClocktowerPlayer(seat, "f$seat", "${seat}号", trueRole = role)
        }
        val pacing = TablePacing(TableTurnLimit.STANDARD)
        val firstWaveReadyCount = AtomicInteger(0)
        val fiveWavesStarted = CompletableDeferred<Unit>()
        val releaseFirstWave = CompletableDeferred<Unit>()
        val speechThinkings = Collections.synchronizedMap(mutableMapOf<Int, Boolean>())

        val agents = players.associate { p ->
            p.seat to ClocktowerSeatAgent(
                p.friendId,
                "mock",
                true,
                object : IAI {
                    override var brandName = "AI"
                    override var company = "AI"
                    override var modelSet = mutableSetOf<String>()
                    override val supportsJsonMode = true
                    override suspend fun requestModel() = Unit
                    @Suppress("DEPRECATION")
                    override suspend fun chat(message: String, model: String) = ""
                    override suspend fun chat(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): String = """{"target":null,"reason":"略"}"""
                    override fun chatStream(
                        messages: List<ChatMessage>, model: String, systemPrompt: String?,
                        enableThinking: Boolean, jsonMode: Boolean, webSearch: Boolean,
                    ): Flow<ChatDelta> = flow {
                        speechThinkings.putIfAbsent(p.seat, enableThinking)
                        if (p.seat in setOf(1, 3, 5, 7, 9)) {
                            if (firstWaveReadyCount.incrementAndGet() >= 5) {
                                fiveWavesStarted.complete(Unit)
                            }
                            releaseFirstWave.await()
                        }
                        emit(ChatDelta(content = "${p.seat}号密室发言。"))
                    }
                },
            )
        }
        val activeRooms = listOf(
            listOf(1, 2), listOf(3, 4), listOf(5, 6), listOf(7, 8), listOf(9, 10), listOf(11, 12),
        )
        val initial = ClocktowerTable(
            game = ClocktowerGame(
                day = 1,
                phase = ClocktowerPhase.DAY_WHISPER,
                players = players,
                whisperCheckpoint = ClocktowerWhisperCheckpoint(round = 1, activeRooms = activeRooms),
            ),
        )
        val director = ClocktowerDirector(
            agents = agents,
            random = Random(1),
            pacing = pacing,
            streamIntervalMs = 0L,
            duskPauseMs = 0L,
            whisperMaxRounds = 1,
        )
        val job = launch {
            director.play(initial) { updated ->
                if (updated.game.phase != ClocktowerPhase.DAY_WHISPER) {
                    throw CancellationException("stop")
                }
            }
        }
        fiveWavesStarted.await()
        // 第1波占满 window=5 后手动催促，再释放房间；仍在排队的第6组（11/12号）入场时应因 batchNudged 关闭深度思考
        pacing.nudge()
        releaseFirstWave.complete(Unit)
        withTimeout(10_000L) {
            while (11 !in speechThinkings) {
                delay(10L)
            }
        }
        job.cancel()
        job.join()

        assertEquals("批内首批发言尚未触发催促时保持开启深度思考", true, speechThinkings[1])
        assertEquals("触发 nudge 后同批排队入场的第6组发言应自动关闭深度思考", false, speechThinkings[11])
    }
}
