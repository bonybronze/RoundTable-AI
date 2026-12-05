package com.feature.clocktower.engine

import com.core.ai.entity.IAI
import com.core.ai.model.ChatDelta
import com.core.ai.model.ChatMessage
import com.core.table.TablePacing
import com.core.table.TableTurnLimit
import com.core.table.TableVisibility
import com.feature.clocktower.game.ClocktowerGame
import com.feature.clocktower.game.ClocktowerPhase
import com.feature.clocktower.game.ClocktowerPlayer
import com.feature.clocktower.game.ClocktowerRole
import com.feature.clocktower.game.ClocktowerWinner
import com.feature.clocktower.prompt.ClocktowerPrompt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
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
                    if (seat == 1) """{"target":2,"reason":"找2号私聊"}""" else """{"target":null,"reason":"暂不私聊"}"""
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
}
