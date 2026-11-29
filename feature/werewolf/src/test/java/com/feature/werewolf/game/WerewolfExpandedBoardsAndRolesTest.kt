package com.feature.werewolf.game

import com.feature.werewolf.engine.WerewolfTable
import com.feature.werewolf.engine.persistence.WerewolfSnapshot
import com.feature.werewolf.game.WerewolfRole.BEAUTY_WOLF
import com.feature.werewolf.game.WerewolfRole.GARGOYLE
import com.feature.werewolf.game.WerewolfRole.GRAVEKEEPER
import com.feature.werewolf.game.WerewolfRole.GUARD
import com.feature.werewolf.game.WerewolfRole.HUNTER
import com.feature.werewolf.game.WerewolfRole.DREAM_WEAVER
import com.feature.werewolf.game.WerewolfRole.KNIGHT
import com.feature.werewolf.game.WerewolfRole.SEER
import com.feature.werewolf.game.WerewolfRole.VILLAGER
import com.feature.werewolf.game.WerewolfRole.WEREWOLF
import com.feature.werewolf.game.WerewolfRole.WEREWOLF_KING
import com.feature.werewolf.game.WerewolfRole.WHITE_WOLF_KING
import com.feature.werewolf.game.WerewolfRole.WITCH
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 扩充版型（白狼王/骑士/守墓人/石像鬼/摄梦人/狼美人）与连带结算、快照兼容性校验。
 */
class WerewolfExpandedBoardsAndRolesTest {

    private fun game(roles: List<WerewolfRole>, hasSheriff: Boolean = false): WerewolfGame =
        WerewolfGame.withRoles(
            config = if (hasSheriff) {
                WerewolfBoards.sheriffBoard(roles.groupingBy { it }.eachCount())
            } else {
                WerewolfConfig(composition = roles.groupingBy { it }.eachCount())
            },
            roster = roles.indices.map { RosterEntry(id = "p${it + 1}", name = "${it + 1}号") },
            roles = roles,
        )

    @Test
    fun `新增五张版型配置人数、警长开关、神狼数与 keyOf 反查全部正确`() {
        assertEquals(14, WerewolfBoards.all.size)
        assertEquals(WerewolfBoards.all.size, WerewolfBoards.all.map { it.key }.distinct().size)
        assertEquals(WerewolfBoards.all.size, WerewolfBoards.all.map { it.title }.distinct().size)

        listOf(
            WerewolfBoards.KNIGHT_10 to 10,
            WerewolfBoards.KNIGHT_GUARD_12 to 12,
            WerewolfBoards.WHITE_KING_KNIGHT_12 to 12,
            WerewolfBoards.GARGOYLE_GRAVE_12 to 12,
            WerewolfBoards.DREAM_CHARM_12 to 12,
        ).forEach { (key, count) ->
            val cfg = WerewolfBoards.configOf(key)
            assertEquals("$key 人数不对", count, cfg.playerCount)
            assertEquals("$key keyOf 失败", key, WerewolfBoards.keyOf(cfg))
        }
    }

    @Test
    fun `白狼王被放逐不能开枪，主动自爆带人可带走目标并立即吞徽入夜`() {
        val roles = listOf(
            WHITE_WOLF_KING, WEREWOLF, WEREWOLF, WEREWOLF,
            SEER, WITCH, GUARD, KNIGHT,
            VILLAGER, VILLAGER, VILLAGER, VILLAGER,
        )
        // 1) 被投票放逐时白狼王不能开枪
        val votePhase = game(roles, hasSheriff = false).copy(phase = Phase.DAY_VOTE, day = 1)
        val votes = votePhase.votingSeats.associateWith { 1 }
        val afterExile = votePhase.castVotes(votes)
        assertFalse(afterExile.playerAt(1).alive)
        assertEquals(DeathCause.EXILE, afterExile.playerAt(1).deathCause)
        assertNull(afterExile.pendingHunterSeat)
        assertEquals(Phase.DAY_LAST_WORDS, afterExile.phase)
        assertEquals(Phase.NIGHT_WOLF, afterExile.afterLastWordsPhase)

        // 2) 警长竞选期自爆带走 5 号（预言家）：直接吞掉警徽、发布待公布死讯、进入黑夜
        val campaign = game(roles, hasSheriff = true).copy(
            phase = Phase.DAY_SHERIFF_SPEECH,
            day = 1,
            sheriffCandidates = listOf(1, 5),
            sheriffRunners = listOf(1, 5),
            pendingDawn = PendingDawn(day = 1, deaths = emptyList()),
        )
        val exploded = campaign.whiteWolfExplode(seat = 1, targetSeat = 5)
        assertFalse(exploded.playerAt(1).alive)
        assertFalse(exploded.playerAt(5).alive)
        assertEquals(DeathCause.SELF_EXPLODE, exploded.playerAt(1).deathCause)
        assertEquals(DeathCause.WHITE_WOLF_TAKE, exploded.playerAt(5).deathCause)
        assertTrue(exploded.sheriffElectionDone)
        assertTrue(exploded.history.any { it is GameEvent.SheriffVacant })
        assertTrue(exploded.history.any { it is GameEvent.WhiteWolfExploded })
        // 入第 2 夜
        assertEquals(2, exploded.day)
        assertEquals(Phase.NIGHT_GUARD, exploded.phase)
    }

    @Test
    fun `白狼王带走猎人时猎人不能开枪`() {
        val roles = listOf(
            WHITE_WOLF_KING, WEREWOLF, WEREWOLF,
            SEER, WITCH, HUNTER,
            VILLAGER, VILLAGER, VILLAGER,
        )
        val day = game(roles).copy(phase = Phase.DAY_DISCUSSION, day = 1)
        val exploded = day.whiteWolfExplode(seat = 1, targetSeat = 6)
        assertFalse(exploded.playerAt(6).alive)
        assertEquals(DeathCause.WHITE_WOLF_TAKE, exploded.playerAt(6).deathCause)
        assertNull(exploded.pendingHunterSeat)
        assertEquals(2, exploded.day)
    }

    @Test
    fun `骑士决斗狼人直接跳过投票入夜且狼王不能开枪，决斗好人则以死谢罪并继续白天`() {
        val roles = listOf(
            WEREWOLF_KING, WEREWOLF, WEREWOLF,
            SEER, WITCH, KNIGHT,
            VILLAGER, VILLAGER, VILLAGER,
        )
        // 命中狼王（1 号）：1 号不能开枪，直接跳过投票入第 2 夜
        val day1 = game(roles).copy(phase = Phase.DAY_DISCUSSION, day = 1)
        val hit = day1.knightDuel(knightSeat = 6, targetSeat = 1)
        assertFalse(hit.playerAt(1).alive)
        assertTrue(hit.playerAt(6).alive)
        assertTrue(hit.knightUsed)
        assertEquals(DeathCause.KNIGHT_DUEL, hit.playerAt(1).deathCause)
        assertNull(hit.pendingHunterSeat)
        assertEquals(2, hit.day)

        // 命中好人（4 号）且骑士自己是警长：先无遗言交徽，随后回到白天讨论继续
        val dayWithSheriff = game(roles).copy(
            config = WerewolfConfig(composition = roles.groupingBy { it }.eachCount(), hasSheriff = true),
            phase = Phase.DAY_DISCUSSION,
            day = 1,
            sheriffSeat = 6,
            sheriffElectionDone = true,
        )
        val miss = dayWithSheriff.knightDuel(knightSeat = 6, targetSeat = 4)
        assertFalse(miss.playerAt(6).alive)
        assertTrue(miss.playerAt(4).alive)
        assertEquals(Phase.DAY_LAST_WORDS, miss.phase)
        assertTrue(miss.isSilentBadgeTransfer(6))
        val passed = miss.transferBadge(6, 4).finishLastWords()
        assertEquals(Phase.DAY_DISCUSSION, passed.phase)
        assertEquals(4, passed.sheriffSeat)
        // 骑士不能再次决斗
        assertThrows(IllegalArgumentException::class.java) {
            miss.knightDuel(6, 1)
        }
    }

    @Test
    fun `石像鬼独狼期不入狼聊且互不认识，其余狼全灭后接管夜刀`() {
        val roles = listOf(
            GARGOYLE, WEREWOLF, WEREWOLF,
            SEER, WITCH, HUNTER, GRAVEKEEPER,
            VILLAGER, VILLAGER, VILLAGER,
        )
        val g1 = game(roles)
        // 开局阶段：没有守卫/摄梦人 -> NIGHT_WOLF_CHAT；2、3 号狼上台，1 号石像鬼不进主狼群
        assertFalse(g1.gargoyleJoinedPack())
        assertEquals(listOf(2, 3), g1.nightWolfSeats())
        assertTrue(g1.visiblePackMates(1).isEmpty())
        assertEquals(listOf(3), g1.visiblePackMates(2).map { it.seat })

        // 石像鬼独狼验人获知具体身份
        val inspected = g1.copy(phase = Phase.NIGHT_GARGOYLE).gargoyleInspect(5)
        assertEquals(WITCH, inspected.gargoyleChecks.single().role)

        // 若 2、3 号小狼全部出局 -> 石像鬼接管夜刀
        val noSmallWolves = g1.copy(
            players = g1.players.map {
                if (it.seat == 2 || it.seat == 3) it.copy(alive = false, deathCause = DeathCause.EXILE, deathDay = 1)
                else it
            }
        )
        assertTrue(noSmallWolves.gargoyleJoinedPack())
        assertEquals(listOf(1), noSmallWolves.nightWolfSeats())
        assertThrows(IllegalArgumentException::class.java) {
            noSmallWolves.copy(phase = Phase.NIGHT_GARGOYLE).gargoyleInspect(5)
        }
    }

    @Test
    fun `守墓人在第2夜起自动记录前一天被放逐者的好狼阵营`() {
        val roles = listOf(
            GARGOYLE, WEREWOLF, WEREWOLF,
            SEER, WITCH, HUNTER, GRAVEKEEPER,
            VILLAGER, VILLAGER, VILLAGER,
        )
        val votePhase = game(roles).copy(phase = Phase.DAY_VOTE, day = 1)
        // 放逐 2 号（狼人），走完遗言进第 2 夜
        val votes = votePhase.votingSeats.associateWith { 2 }
        val night2 = votePhase.castVotes(votes).finishLastWords()
        assertEquals(2, night2.day)
        assertEquals(1, night2.gravekeeperChecks.size)
        val check = night2.gravekeeperChecks.single()
        assertEquals(2, check.day)
        assertEquals(2, check.exiledSeat)
        assertTrue(check.isWerewolf)
    }

    @Test
    fun `摄梦人免疫刀毒、连梦两夜致死、出局连带梦游者出局`() {
        val roles = listOf(
            BEAUTY_WOLF, WEREWOLF, WEREWOLF,
            SEER, WITCH, HUNTER, DREAM_WEAVER,
            VILLAGER, VILLAGER, VILLAGER,
        )
        // 第 1 夜：摄梦人梦 4 号（预言家）；狼刀 4 号、女巫毒 4 号 -> 全部免疫
        val dawn1 = game(roles)
            .copy(phase = Phase.NIGHT_DREAM, day = 1)
            .dreamWeaverDream(4)
            .beginWolfVote()
            .wolfVote(mapOf(1 to 4, 2 to 4, 3 to 4))
            .seerCheck(1)
            .beautyCharm(8)
            .witchAct(heal = false, poisonTarget = 4)
            .settlePendingNight()
        assertTrue("梦游免疫狼刀与毒药", dawn1.playerAt(4).alive)

        // 白天无人放逐进入第 2 夜，摄梦人再梦 4 号 -> 4 号被梦死
        val day2Vote = dawn1.copy(phase = Phase.DAY_VOTE)
        val night2 = day2Vote.castVotes(day2Vote.votingSeats.associateWith { null })
        val dawn2 = night2
            .dreamWeaverDream(4)
            .beginWolfVote()
            .wolfVote(mapOf(1 to null, 2 to null, 3 to null))
            .seerCheck(2)
            .beautyCharm(9)
            .witchAct(heal = false)
            .settlePendingNight()
        assertFalse(dawn2.playerAt(4).alive)
        assertEquals(DeathCause.DREAM_KILL, dawn2.playerAt(4).deathCause)
        assertTrue(dawn2.nights.last().dreamKilled)

        // 若第 1 夜摄梦人自己吃狼刀出局，当夜梦游者 5 号随同连死
        val linkedDawn = game(roles)
            .copy(phase = Phase.NIGHT_DREAM, day = 1)
            .dreamWeaverDream(5)
            .beginWolfVote()
            .wolfVote(mapOf(1 to 7, 2 to 7, 3 to 7)) // 刀 7 号摄梦人
            .seerCheck(1)
            .beautyCharm(8)
            .witchAct(heal = false)
            .settlePendingNight()
        assertFalse(linkedDawn.playerAt(7).alive)
        assertFalse(linkedDawn.playerAt(5).alive)
        assertEquals(DeathCause.DREAM_LINK, linkedDawn.playerAt(5).deathCause)
    }

    @Test
    fun `狼美人被放逐触发殉情连带且被毒与自爆不触发`() {
        val roles = listOf(
            BEAUTY_WOLF, WEREWOLF, WEREWOLF,
            SEER, WITCH, HUNTER, DREAM_WEAVER,
            VILLAGER, VILLAGER, VILLAGER,
        )
        // 1) 白天被放逐 -> 昨晚魅惑的 6 号（猎人）殉情出局，且不能开枪
        val dayVote = game(roles).copy(phase = Phase.DAY_VOTE, day = 1, tonightCharmedSeat = 6)
        val exiled = dayVote.castVotes(dayVote.votingSeats.associateWith { 1 })
        assertFalse(exiled.playerAt(1).alive)
        assertFalse(exiled.playerAt(6).alive)
        assertEquals(DeathCause.CHARM_LINK, exiled.playerAt(6).deathCause)
        assertNull(exiled.pendingHunterSeat)
        assertTrue(exiled.history.any { it is GameEvent.LinkedDeath && 6 in it.deadSeats })

        // 2) 自爆不触发殉情
        val discussion = game(roles).copy(phase = Phase.DAY_DISCUSSION, day = 1, tonightCharmedSeat = 6)
        val exploded = discussion.wolfExplode(1)
        assertFalse(exploded.playerAt(1).alive)
        assertTrue("狼美人自爆不应触发殉情", exploded.playerAt(6).alive)

        // 3) 被女巫毒死不触发殉情
        val dawnPoison = game(roles)
            .copy(phase = Phase.NIGHT_DREAM, day = 1)
            .dreamWeaverDream(null)
            .beginWolfVote()
            .wolfVote(mapOf(1 to 8, 2 to 8, 3 to 8))
            .seerCheck(1)
            .beautyCharm(6)
            .witchAct(heal = false, poisonTarget = 1)
            .settlePendingNight()
        assertFalse(dawnPoison.playerAt(1).alive)
        assertTrue("狼美人被毒不应触发殉情", dawnPoison.playerAt(6).alive)
    }

    @Test
    fun `存档 v27 对新字段与新事件完整往返不丢状态`() {
        val roles = listOf(
            WHITE_WOLF_KING, GARGOYLE, BEAUTY_WOLF,
            SEER, WITCH, KNIGHT, GRAVEKEEPER, DREAM_WEAVER,
            VILLAGER, VILLAGER,
        )
        val origin = game(roles).copy(
            day = 2,
            phase = Phase.DAWN_SETTLE,
            tonightDreamedSeat = 4,
            lastDreamedSeat = 5,
            tonightCharmedSeat = 9,
            lastCharmedSeat = 10,
            knightUsed = true,
            gargoyleChecks = listOf(GargoyleCheck(1, 5, WITCH)),
            gravekeeperChecks = listOf(GravekeeperCheck(2, 2, isWerewolf = true)),
            nights = listOf(
                NightRecord(
                    day = 1,
                    wolfTarget = 9,
                    dreamed = 5,
                    dreamKilled = false,
                    charmed = 10,
                    deaths = listOf(9),
                )
            ),
            history = listOf(
                GameEvent.KnightDuel(1, knightSeat = 6, targetSeat = 2, hitWolf = true),
                GameEvent.WhiteWolfExploded(1, seat = 1, targetSeat = 4),
                GameEvent.LinkedDeath(1, deadSeats = listOf(9)),
            ),
        )
        val encoded = WerewolfSnapshot.encode(WerewolfTable(origin))
        val decoded = WerewolfSnapshot.decode(encoded)
        assertNotNull(decoded)
        assertEquals(origin, decoded!!.game)
    }
}
