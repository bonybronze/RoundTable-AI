package com.feature.werewolf.engine

import com.core.ai.entity.IAI
import com.core.ai.model.ChatDelta
import com.core.ai.model.ChatMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import com.feature.werewolf.game.GameEvent
import com.feature.werewolf.game.GravekeeperCheck
import com.feature.werewolf.game.Phase
import com.feature.werewolf.game.RosterEntry
import com.feature.werewolf.game.WerewolfConfig
import com.feature.werewolf.game.WerewolfGame
import com.feature.werewolf.game.WerewolfRole
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * 验证夜间双波次并发调度与严格信息隔离：
 * - 波次 1（守卫 / 摄梦人 / 狼人 / 预言家 / 石像鬼）彼此信息隔离且真正并发；
 * - 波次 2（狼美人魅惑 / 女巫用药）须等待狼队定刀结束后并发执行，且互不可见；
 * - 守墓人第 2 夜入夜直接落私密验尸记录，零额外模型调用。
 */
class WerewolfConcurrencyWavesTest {

    private class ConcurrencyProbeAI(
        private val delayMs: Long = 80L,
        private val replyOf: (seatSystem: String, jsonMode: Boolean) -> String,
    ) : IAI {
        override suspend fun requestModel() = Unit
        override var modelSet: MutableSet<String> = mutableSetOf()
        override var brandName: String = "并发验证"
        override var company: String = "并发验证"

        val inFlight = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)
        val seenSystems = mutableListOf<String>()

        override suspend fun chat(
            messages: List<ChatMessage>,
            model: String,
            systemPrompt: String?,
            enableThinking: Boolean,
            jsonMode: Boolean,
            webSearch: Boolean,
        ): String {
            val sys = systemPrompt.orEmpty()
            synchronized(seenSystems) { seenSystems += sys }
            val current = inFlight.incrementAndGet()
            maxConcurrent.updateAndGet { maxOf(it, current) }
            delay(delayMs)
            inFlight.decrementAndGet()
            return replyOf(sys, jsonMode)
        }

        @Deprecated("测试用不到")
        override suspend fun chat(message: String, model: String): String =
            chat(listOf(ChatMessage.user(message)), model)
    }

    private fun pickFirstCandidate(system: String, jsonMode: Boolean, isWitch: Boolean = false): String {
        if (!jsonMode) return "今晚先刀 9 号平民，节奏稳妥。"
        if (isWitch) return """{"heal":false,"poison":null,"reason":"首夜先观望"}"""
        if (system.contains("\"withdraw\"")) return """{"withdraw":false,"reason":"测试"}"""
        if (system.contains("今晚要刀的人")) return """{"target":9,"reason":"刀外置位平民"}"""
        val match = Regex("""从 ([^中里]+) [中里]选""").find(system)
        val firstSeat = match?.groupValues?.getOrNull(1)
            ?.let { Regex("""(\d+)\s*号""").find(it)?.groupValues?.getOrNull(1)?.toIntOrNull() }
        return """{"target":${firstSeat ?: "null"},"reason":"按顺序执行"}"""
    }

    @Test
    fun `波次1五路并发与波次2女巫狼美人并发均严格隔离执行`() = runBlocking {
        // 构造含全部夜间行动身份的 12 人局：
        // 1 狼人、2 狼美人、3 石像鬼、4 守卫、5 摄梦人、6 预言家、7 女巫、8 守墓人、9~12 平民
        val roles = listOf(
            WerewolfRole.WEREWOLF,
            WerewolfRole.BEAUTY_WOLF,
            WerewolfRole.GARGOYLE,
            WerewolfRole.GUARD,
            WerewolfRole.DREAM_WEAVER,
            WerewolfRole.SEER,
            WerewolfRole.WITCH,
            WerewolfRole.GRAVEKEEPER,
            WerewolfRole.VILLAGER,
            WerewolfRole.VILLAGER,
            WerewolfRole.VILLAGER,
            WerewolfRole.VILLAGER,
        )
        val game = WerewolfGame.withRoles(
            config = WerewolfConfig(composition = roles.groupingBy { it }.eachCount()),
            roster = roles.indices.map { RosterEntry("p${it + 1}", "${it + 1}号") },
            roles = roles,
        )
        val sharedAi = ConcurrencyProbeAI(delayMs = 90L) { sys, json ->
            pickFirstCandidate(sys, json, isWitch = sys.contains("你的身份是女巫"))
        }
        val director = WerewolfDirector(
            agents = game.players.associate { it.seat to SeatAgent(sharedAi, "test-model") },
            streamIntervalMs = 0L,
        )

        // 运行波次 1：守卫(4)、摄梦人(5)、主狼队(1,2)、预言家(6)、石像鬼(3) -> 五路并发！
        val afterWave1 = director.nightPending(WerewolfTable(game))
        assertTrue(
            "波次 1 应多路并发运行（实测峰值=${sharedAi.maxConcurrent.get()}）",
            sharedAi.maxConcurrent.get() >= 3,
        )
        assertEquals(Phase.NIGHT_POST_WOLF, afterWave1.game.phase)
        assertEquals(1, afterWave1.game.seerChecks.size)
        assertEquals(1, afterWave1.game.gargoyleChecks.size)
        // 石像鬼(3)未接刀前提示词中绝对不可出现狼队友座位名单
        val gargoylePrompts = sharedAi.seenSystems.filter {
            it.contains("石像鬼") && it.contains("探查具体底牌")
        }
        assertTrue(gargoylePrompts.isNotEmpty())
        assertTrue(
            gargoylePrompts.none {
                it.contains("你的狼队友是") || it.contains("你的存活队友是") || it.contains("你的队友")
            },
        )

        // 运行波次 2：狼美人(2)与女巫(7) 并发，互不知晓对方选择，随后进入 DAWN_SETTLE
        sharedAi.maxConcurrent.set(0)
        val afterWave2 = director.nightPostWolf(afterWave1)
        assertEquals(
            "波次 2 中狼美人与女巫应并发执行（峰值=${sharedAi.maxConcurrent.get()}）",
            2,
            sharedAi.maxConcurrent.get(),
        )
        assertEquals(Phase.DAWN_SETTLE, afterWave2.game.phase)
        assertTrue("狼队定刀后在黎明结算前应保留 tonightVictim", afterWave2.game.tonightVictim != null)

        val dawn = director.dawnSettle(afterWave2)
        assertTrue(dawn.game.history.any { it is GameEvent.Dawn })
        assertTrue("天亮后 NightRecord 应保留当夜狼刀目标", dawn.game.nights.last().wolfTarget != null)
    }

    @Test
    fun `守墓人入夜自动落私密验尸消息且不产生模型请求`() = runBlocking {
        val roles = listOf(
            WerewolfRole.GARGOYLE,
            WerewolfRole.WEREWOLF,
            WerewolfRole.WEREWOLF,
            WerewolfRole.SEER,
            WerewolfRole.WITCH,
            WerewolfRole.HUNTER,
            WerewolfRole.GRAVEKEEPER,
            WerewolfRole.VILLAGER,
            WerewolfRole.VILLAGER,
            WerewolfRole.VILLAGER,
        )
        val night2 = WerewolfGame.withRoles(
            config = WerewolfConfig(composition = roles.groupingBy { it }.eachCount()),
            roster = roles.indices.map { RosterEntry("p${it + 1}", "${it + 1}号") },
            roles = roles,
        ).copy(
            day = 2,
            phase = Phase.NIGHT_WOLF_CHAT,
            gravekeeperChecks = listOf(GravekeeperCheck(day = 2, exiledSeat = 2, isWerewolf = true)),
        )
        val sharedAi = ConcurrencyProbeAI(delayMs = 10L) { sys, json ->
            pickFirstCandidate(sys, json, isWitch = sys.contains("你的身份是女巫"))
        }
        val director = WerewolfDirector(
            agents = night2.players.associate { it.seat to SeatAgent(sharedAi, "test-model") },
            streamIntervalMs = 0L,
        )
        val afterWave1 = director.nightPending(WerewolfTable(night2))
        val gkMsgs = afterWave1.transcript.filter {
            it.seat == 7 && it.kind == MessageKind.NIGHT_ACT && it.text.contains("守墓验尸")
        }
        assertEquals(1, gkMsgs.size)
        assertEquals(setOf(7), gkMsgs.single().audience)
        assertTrue(gkMsgs.single().text.contains("2 号是狼人"))
        assertEquals("守墓人不应有额外的 LLM 调用", 0, sharedAi.seenSystems.count { it.contains("守墓验尸") && it.contains("今晚") })
    }

    @Test
    fun `波次1夜间狼人夜聊与预言家并发流式思考时气泡不来回跳动`() = runBlocking {
        // 1 号狼人（走 askSpeech 夜聊 + ask 下刀），2 号预言家（走 ask 查验），3/4 号平民
        val roles = listOf(
            WerewolfRole.WEREWOLF,
            WerewolfRole.SEER,
            WerewolfRole.VILLAGER,
            WerewolfRole.VILLAGER,
        )
        val game = WerewolfGame.withRoles(
            config = WerewolfConfig(composition = roles.groupingBy { it }.eachCount()),
            roster = roles.indices.map { RosterEntry("p${it + 1}", "${it + 1}号") },
            roles = roles,
        )
        val streamingAi = object : IAI {
            override suspend fun requestModel() = Unit
            override var modelSet: MutableSet<String> = mutableSetOf()
            override var brandName: String = "流式并发验证"
            override var company: String = "流式并发验证"

            override suspend fun chat(
                messages: List<ChatMessage>,
                model: String,
                systemPrompt: String?,
                enableThinking: Boolean,
                jsonMode: Boolean,
                webSearch: Boolean,
            ): String = if (jsonMode) """{"target":3,"reason":"并发测试"}""" else "先刀 3 号。"

            override fun chatStream(
                messages: List<ChatMessage>,
                model: String,
                systemPrompt: String?,
                enableThinking: Boolean,
                jsonMode: Boolean,
                webSearch: Boolean,
            ): Flow<ChatDelta> = flow {
                val isWolf = systemPrompt.orEmpty().contains("你是 1 号")
                repeat(4) { step ->
                    delay(15L)
                    emit(
                        ChatDelta(
                            reasoning = if (isWolf) "狼人思考$step " else "预言家思考$step ",
                            content = when {
                                step != 3 -> ""
                                isWolf -> "今晚先刀 3 号。"
                                else -> """{"target":3,"reason":"并发测试"}"""
                            },
                        )
                    )
                }
            }

            @Deprecated("测试用不到")
            override suspend fun chat(message: String, model: String): String =
                chat(listOf(ChatMessage.user(message)), model)
        }

        val liveSteps = mutableListOf<Pair<Int, Boolean>?>()
        val liveLock = Any()
        val director = WerewolfDirector(
            agents = game.players.associate { it.seat to SeatAgent(streamingAi, "test-model", thinkingEnabled = true) },
            onLive = { live -> synchronized(liveLock) { liveSteps += live?.let { it.seat to it.isDecision } } },
            streamIntervalMs = 0L,
        )

        val afterWave1 = director.nightPending(WerewolfTable(game))
        assertEquals(Phase.DAWN_SETTLE, afterWave1.game.phase)

        // 每个 (seat, isDecision) 请求独占气泡期间必须连续，绝不能与另一并发座位交替出现 A -> B -> A
        val nonNullTransitions = liveSteps.filterNotNull().fold(mutableListOf<Pair<Int, Boolean>>()) { acc, key ->
            if (acc.lastOrNull() != key) acc += key
            acc
        }
        assertTrue("并发过程应有至少一次气泡展示", nonNullTransitions.isNotEmpty())
        assertEquals(
            "并发思考期间同一请求只能连续持有一次气泡，不能在预言家和狼人之间来回跳动（实测序列=$liveSteps）",
            nonNullTransitions.distinct().size,
            nonNullTransitions.size,
        )
        assertEquals("阶段结束时应清空 live 气泡", null, liveSteps.lastOrNull())
    }
}
