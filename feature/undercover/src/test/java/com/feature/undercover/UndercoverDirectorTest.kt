package com.feature.undercover

import com.core.ai.entity.IAI
import com.core.ai.model.ChatDelta
import com.core.ai.model.ChatMessage
import com.feature.undercover.engine.UndercoverController
import com.feature.undercover.engine.UndercoverSeatAgent
import com.feature.undercover.engine.UndercoverTable
import com.feature.undercover.engine.persistence.UndercoverSnapshot
import com.feature.undercover.game.RoleConfig
import com.feature.undercover.game.SeatProfile
import com.feature.undercover.game.SpeechLength
import com.feature.undercover.game.TurnLimit
import com.feature.undercover.game.UndercoverRole
import com.feature.undercover.game.UndercoverWinner
import com.feature.undercover.game.WordPair
import com.feature.undercover.store.UndercoverGameStore
import com.feature.undercover.store.UndercoverGameSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class UndercoverDirectorTest {

    private class FakeMemoryStore : UndercoverGameStore {
        val saved = mutableMapOf<String, UndercoverSnapshot>()
        var saveCount = 0

        override suspend fun save(
            id: String,
            table: UndercoverTable,
            createdAt: Long,
            speechLength: SpeechLength,
            turnLimit: TurnLimit,
            customPrompt: String?,
        ) {
            saveCount++
            saved[id] = UndercoverSnapshot(
                table = table,
                speechLength = speechLength,
                turnLimit = turnLimit,
                customPrompt = customPrompt,
            )
        }

        override suspend fun load(id: String): UndercoverSnapshot? = saved[id]

        override suspend fun summaries(): List<UndercoverGameSummary> = emptyList()

        override suspend fun delete(id: String) {
            saved.remove(id)
        }

        override suspend fun deleteFinished() {
            saved.clear()
        }
    }

    private class ScriptedAI(private val targetToVote: Int) : IAI {
        override var modelSet: MutableSet<String> = mutableSetOf("mock-model")
        override var brandName: String = "Mock"
        override var company: String = "Mock"
        override suspend fun requestModel() {}
        override suspend fun chat(message: String, model: String): String = ""

        override suspend fun chat(
            messages: List<ChatMessage>,
            model: String,
            systemPrompt: String?,
            enableThinking: Boolean,
            jsonMode: Boolean,
            webSearch: Boolean,
        ): String {
            return if (jsonMode || systemPrompt?.contains("JSON") == true) {
                """{"target": $targetToVote, "reason": "发言有点可疑"}"""
            } else {
                "这是一个常见物品"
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
            emit(ChatDelta(content = "这是一个常见物品，", reasoning = "正在思考如何描述"))
            emit(ChatDelta(content = "平时生活里经常能见到。"))
        }
    }

    @Test
    fun `controller runs full match to completion and saves snapshots`() = runTest {
        val store = FakeMemoryStore()
        val roster = (1..4).map { SeatProfile("f-$it", "玩家$it") }

        var undercoverSeatKnown = -1
        val controller = UndercoverController(
            store = store,
            agentsFor = { player ->
                if (player.role == UndercoverRole.UNDERCOVER) undercoverSeatKnown = player.seat
                val voteTarget = if (player.role != UndercoverRole.UNDERCOVER && undercoverSeatKnown != -1) {
                    undercoverSeatKnown
                } else {
                    if (player.seat == 1) 2 else 1
                }
                UndercoverSeatAgent(
                    friendId = player.id,
                    model = "mock-model",
                    thinkingEnabled = true,
                    ai = object : IAI by ScriptedAI(voteTarget) {
                        override suspend fun chat(
                            messages: List<ChatMessage>,
                            model: String,
                            systemPrompt: String?,
                            enableThinking: Boolean,
                            jsonMode: Boolean,
                            webSearch: Boolean,
                        ): String {
                            // 每次动态避开自己投向卧底（模拟平民推理精准投出卧底）
                            val validUc = undercoverSeatKnown.takeIf { it > 0 && it != player.seat }
                                ?: if (player.seat == 1) 2 else 1
                            return """{"target": $validUc, "reason": "特征对不上"}"""
                        }
                    },
                )
            },
            random = Random(5),
        )

        controller.startNew(
            roster = roster,
            wordPair = WordPair("可乐", "雪碧"),
            roleConfig = RoleConfig(undercoverCount = 1, whiteboardCount = 0),
        )

        val finalState = controller.state.value
        assertTrue(finalState.finished)
        assertFalse(finalState.running)
        assertNotNull(finalState.table)
        assertEquals(UndercoverWinner.CIVILIAN, finalState.table!!.game.winner)
        assertTrue("每步发言和阶段结算都应落档", store.saveCount >= 4)
        assertTrue(finalState.table!!.transcript.any { it.text.contains("对局结束，底牌揭晓") })
    }
}
