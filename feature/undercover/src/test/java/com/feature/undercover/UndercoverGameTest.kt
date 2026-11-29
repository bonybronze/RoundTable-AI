package com.feature.undercover

import com.feature.undercover.game.RoleConfig
import com.feature.undercover.game.SeatProfile
import com.feature.undercover.game.UndercoverGame
import com.feature.undercover.game.UndercoverPhase
import com.feature.undercover.game.UndercoverRole
import com.feature.undercover.game.UndercoverRules
import com.feature.undercover.game.UndercoverWinner
import com.feature.undercover.game.UndercoverWordBank
import com.feature.undercover.game.WordCategory
import com.feature.undercover.game.WordPair
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class UndercoverGameTest {

    private fun roster(count: Int): List<SeatProfile> =
        (1..count).map { i -> SeatProfile(id = "f-$i", name = "角色$i") }

    @Test
    fun `word bank contains balanced pairs per category and validates custom inputs`() {
        assertTrue(UndercoverWordBank.builtInPairs.size >= 80)
        assertNull(UndercoverWordBank.validateCustomPair("珍珠奶茶", "拿铁咖啡"))
        assertNotNull(UndercoverWordBank.validateCustomPair("", "拿铁"))
        assertNotNull(UndercoverWordBank.validateCustomPair("可乐", " 可乐！"))
        assertTrue(UndercoverWordBank.isWordMatch("「珍珠奶茶」", "珍珠奶茶"))
        assertFalse(UndercoverWordBank.isWordMatch("拿铁", "珍珠奶茶"))

        WordCategory.entries.forEach { cat ->
            assertTrue("分类 ${cat.name} 应有词库", UndercoverWordBank.byCategory(cat).isNotEmpty())
        }
    }

    @Test
    fun `start validates counts and deals accurate roles and words`() {
        assertNotNull(UndercoverRules.validate(3, RoleConfig(1, 0)))
        assertNull(UndercoverRules.validate(4, RoleConfig(1, 0)))
        assertNull(UndercoverRules.validate(6, RoleConfig(1, 1)))

        val game = UndercoverGame.start(
            roster = roster(6),
            wordPair = WordPair("饺子", "包子"),
            roleConfig = RoleConfig(undercoverCount = 1, whiteboardCount = 1),
            random = Random(42),
        )
        assertEquals(6, game.players.size)
        assertEquals(4, game.players.count { it.role == UndercoverRole.CIVILIAN && it.word == "饺子" })
        assertEquals(1, game.players.count { it.role == UndercoverRole.UNDERCOVER && it.word == "包子" })
        assertEquals(1, game.players.count { it.role == UndercoverRole.WHITEBOARD && it.word.isEmpty() })
        assertEquals(UndercoverPhase.DESCRIBE, game.phase)
    }

    @Test
    fun `speaking order uses randomized start and direction`() {
        val seats = listOf(1, 2, 3, 4, 5, 6)
        val firstSpeakers = (1..25).map { seed ->
            UndercoverGame.rollSpeakingOrder(seats, Random(seed)).first()
        }.toSet()
        assertTrue("多组随机种子下首位发言人应分布在多个座位，而不是永远 1 号", firstSpeakers.size > 1)
    }

    @Test
    fun `civilian wins when sole undercover is eliminated`() {
        var game = UndercoverGame.start(
            roster = roster(4),
            wordPair = WordPair("西瓜", "哈密瓜"),
            roleConfig = RoleConfig(1, 0),
            random = Random(7),
        )
        game = completeDescribePhase(game)
        assertEquals(UndercoverPhase.VOTE, game.phase)

        val ucSeat = game.players.first { it.role == UndercoverRole.UNDERCOVER }.seat
        val votes = game.aliveSeats.associateWith { voter ->
            if (voter != ucSeat) ucSeat else game.validTargetsFor(voter).first()
        }
        game = game.submitVotes(votes, Random(7))
        assertEquals(UndercoverPhase.FINISHED, game.phase)
        assertEquals(UndercoverWinner.CIVILIAN, game.winner)
    }

    @Test
    fun `undercover wins when surviving parity reaches civilian count`() {
        var game = UndercoverGame.start(
            roster = roster(4),
            wordPair = WordPair("西瓜", "哈密瓜"),
            roleConfig = RoleConfig(1, 0),
            random = Random(3),
        )
        val civSeats = game.players.filter { it.role == UndercoverRole.CIVILIAN }.map { it.seat }
        val ucSeat = game.players.first { it.role == UndercoverRole.UNDERCOVER }.seat

        // 第 1 轮投出平民1
        game = completeDescribePhase(game)
        val round1Target = civSeats[0]
        game = game.submitVotes(
            game.aliveSeats.associateWith { voter -> if (voter != round1Target) round1Target else ucSeat },
            Random(3),
        )
        assertEquals(UndercoverPhase.DESCRIBE, game.phase)

        // 第 2 轮投出平民2 -> 剩 1 平 1 卧，卧底获胜
        game = completeDescribePhase(game)
        val round2Target = civSeats[1]
        game = game.submitVotes(
            game.aliveSeats.associateWith { voter -> if (voter != round2Target) round2Target else ucSeat },
            Random(3),
        )
        assertEquals(UndercoverPhase.FINISHED, game.phase)
        assertEquals(UndercoverWinner.UNDERCOVER, game.winner)
    }

    @Test
    fun `tie vote triggers pk and whiteboard correct guess wins immediately`() {
        var game = UndercoverGame.start(
            roster = roster(5),
            wordPair = WordPair("牛奶", "豆浆"),
            roleConfig = RoleConfig(undercoverCount = 1, whiteboardCount = 1),
            random = Random(11),
        )
        val wbSeat = game.players.first { it.role == UndercoverRole.WHITEBOARD }.seat
        val ucSeat = game.players.first { it.role == UndercoverRole.UNDERCOVER }.seat
        val civSeats = game.players.filter { it.role == UndercoverRole.CIVILIAN }.map { it.seat }

        game = completeDescribePhase(game)
        // 制造平票：2 票投白板、2 票投卧底、1 票投平民
        val tieVotes = mapOf(
            wbSeat to ucSeat,
            ucSeat to wbSeat,
            civSeats[0] to wbSeat,
            civSeats[1] to ucSeat,
            civSeats[2] to civSeats[0],
        )
        game = game.submitVotes(tieVotes, Random(11))
        assertEquals(UndercoverPhase.TIE_PK_DESCRIBE, game.phase)
        assertEquals(setOf(wbSeat, ucSeat), game.pkCandidates.toSet())

        game = completeDescribePhase(game)
        assertEquals(UndercoverPhase.TIE_PK_VOTE, game.phase)

        // PK 阶段集中投白板出局 -> 触发白板爆词反杀
        val pkVotes = game.aliveSeats.associateWith { voter ->
            if (voter != wbSeat) wbSeat else ucSeat
        }
        game = game.submitVotes(pkVotes, Random(11))
        assertEquals(UndercoverPhase.WHITEBOARD_GUESS, game.phase)
        assertEquals(wbSeat, game.pendingWhiteboardSeat)

        val guessed = game.submitWhiteboardGuess("「牛奶」", Random(11))
        assertEquals(UndercoverPhase.FINISHED, guessed.phase)
        assertEquals(UndercoverWinner.WHITEBOARD, guessed.winner)
    }

    private fun completeDescribePhase(start: UndercoverGame): UndercoverGame {
        var g = start
        while (g.phase == UndercoverPhase.DESCRIBE || g.phase == UndercoverPhase.TIE_PK_DESCRIBE) {
            val speaker = g.nextSpeaker() ?: break
            g = g.recordSpeech(speaker)
        }
        return g
    }
}
