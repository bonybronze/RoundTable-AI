package com.feature.undercover

import com.feature.undercover.engine.UndercoverMessage
import com.feature.undercover.engine.UndercoverMsgKind
import com.feature.undercover.game.RoleConfig
import com.feature.undercover.game.SeatProfile
import com.feature.undercover.game.SpeechLength
import com.feature.undercover.game.UndercoverGame
import com.feature.undercover.game.UndercoverPhase
import com.feature.undercover.game.UndercoverRole
import com.feature.undercover.game.WordPair
import com.feature.undercover.prompt.UndercoverPrompt
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class UndercoverPromptTest {

    @Test
    fun `system prompt reveals only own word without spoiling camp or rival word`() {
        val roster = (1..5).map { SeatProfile("f-$it", "好友$it") }
        val game = UndercoverGame.start(
            roster = roster,
            wordPair = WordPair("苹果手机", "华为手机"),
            roleConfig = RoleConfig(undercoverCount = 1, whiteboardCount = 1),
            random = Random(99),
        )

        val civ = game.players.first { it.role == UndercoverRole.CIVILIAN }
        val civPrompt = UndercoverPrompt.systemPrompt(civ, game, "冷静严谨", SpeechLength.STANDARD)
        assertTrue(civPrompt.contains("你的词语是：「苹果手机」"))
        assertFalse("不能向平民透漏卧底词", civPrompt.contains("华为手机"))
        assertFalse("不能直接判定玩家属于平民阵营", civPrompt.contains("你是平民"))
        assertTrue("提示词应强调卧底伪装找交集而非硬区分", civPrompt.contains("共同大类"))

        val uc = game.players.first { it.role == UndercoverRole.UNDERCOVER }
        val ucPrompt = UndercoverPrompt.systemPrompt(uc, game, "", SpeechLength.BRIEF)
        assertTrue(ucPrompt.contains("你的词语是：「华为手机」"))
        assertFalse("不能向卧底透漏平民词", ucPrompt.contains("苹果手机"))
        assertFalse("不能直接判定玩家属于卧底阵营", ucPrompt.contains("你是卧底"))

        val task = UndercoverPrompt.describeTask(game.recordSpeech(game.speakingOrder.first()), game.speakingOrder[1])
        assertFalse("发言任务不能诱导卧底主动与主流做区分：$task", task.contains("做出区分"))
        assertTrue("应引导发现差异时找共同点隐藏：$task", task.contains("共同点"))

        val wb = game.players.first { it.role == UndercoverRole.WHITEBOARD }
        val wbPrompt = UndercoverPrompt.systemPrompt(wb, game, "", SpeechLength.STANDARD)
        assertTrue(wbPrompt.contains("【白板】"))
        assertFalse(wbPrompt.contains("苹果手机"))
        assertFalse(wbPrompt.contains("华为手机"))
    }

    @Test
    fun `buildHistory excludes private vote thoughts from AI context`() {
        val roster = (1..4).map { SeatProfile("f-$it", "好友$it") }
        val game = UndercoverGame.start(roster, WordPair("猫", "狗"), RoleConfig(1, 0), Random(1))
        val transcript = listOf(
            UndercoverMessage(1, UndercoverPhase.DESCRIBE, null, UndercoverMsgKind.SYSTEM, "开局啦"),
            UndercoverMessage(1, UndercoverPhase.DESCRIBE, 1, UndercoverMsgKind.SPEECH, "它有四条腿"),
            UndercoverMessage(1, UndercoverPhase.VOTE, 2, UndercoverMsgKind.VOTE_THOUGHT, "绝密心理：投给1号因为我怀疑他是卧底"),
        )
        val history = UndercoverPrompt.buildHistory(seat = 3, transcript = transcript, players = game.players)
        val joined = history.joinToString("\n") { "${it.role}:${it.content}" }
        assertTrue(joined.contains("它有四条腿"))
        assertFalse("私密投票推理绝不可进入其他 AI 上下文", joined.contains("绝密心理"))
    }
}
