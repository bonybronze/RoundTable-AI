package com.feature.werewolf.route

import com.feature.werewolf.engine.MessageKind
import com.feature.werewolf.engine.WerewolfMessage
import com.feature.werewolf.engine.WerewolfTable
import com.feature.werewolf.engine.WerewolfUiState
import com.feature.werewolf.game.Phase
import com.feature.werewolf.game.RosterEntry
import com.feature.werewolf.game.WerewolfConfig
import com.feature.werewolf.game.WerewolfGame
import com.feature.werewolf.game.WerewolfRole
import com.feature.werewolf.replay.ReplayTimeline
import com.feature.werewolf.vm.WerewolfReplay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 狼人杀映射层的 Live2D 皮套与当前发言人席位测试：
 * 1. 配置了皮套的好友正确带上 `skinModelPath`，未配置者保持 `null`；
 * 2. 参与局夜间私密行动的 `speakingSeat` 严格受 `actorVisible` 防剧透裁剪。
 */
class WerewolfSkinSpotlightTest {

    private fun roster(n: Int) = (1..n).map { RosterEntry(id = "p$it", name = "玩家$it") }

    private fun standard9(phase: Phase = Phase.DAY_DISCUSSION): WerewolfGame = WerewolfGame.withRoles(
        config = WerewolfConfig(composition = WerewolfConfig.Standard9),
        roster = roster(9),
        roles = listOf(
            WerewolfRole.WEREWOLF,
            WerewolfRole.WEREWOLF,
            WerewolfRole.WEREWOLF,
            WerewolfRole.SEER,
            WerewolfRole.WITCH,
            WerewolfRole.HUNTER,
            WerewolfRole.VILLAGER,
            WerewolfRole.VILLAGER,
            WerewolfRole.VILLAGER,
        ),
    ).copy(phase = phase)

    @Test
    fun `仅配置过皮套的好友携带skinModelPath`() {
        val skinPath = "deepseek_fish/deepseek_fish.model3.json"
        val live = WerewolfUiState(
            table = WerewolfTable(standard9(Phase.DAY_DISCUSSION), emptyList()),
            live = null,
            running = true,
        ).toLive(
            humanSeat = 9,
            turn = null,
            avatars = emptyMap(),
            autoSpeak = true,
            speechReady = true,
            speakingSeat = 2,
            skinPaths = mapOf("p2" to skinPath),
        )

        assertEquals(skinPath, live.seats.first { it.seat == 2 }.skinModelPath)
        assertNull(live.seats.first { it.seat == 3 }.skinModelPath)
        assertEquals(2, live.speakingSeat)
    }

    @Test
    fun `参与局夜间非己方可见行动不透传speakingSeat`() {
        // 人类是 9 号平民，1 号狼人夜聊即使传入 speakingSeat 也绝不能在 UI 亮出或切换皮套舞台
        val nightWolfChat = WerewolfMessage(
            day = 1,
            phase = Phase.NIGHT_WOLF_CHAT,
            seat = 1,
            kind = MessageKind.WOLF_CHAT,
            text = "今晚刀 4 号",
            audience = setOf(1, 2, 3),
        )
        val state = WerewolfUiState(
            table = WerewolfTable(standard9(Phase.NIGHT_WOLF_CHAT), listOf(nightWolfChat)),
            live = null,
            running = true,
        )

        val playerView = state.toLive(
            humanSeat = 9,
            turn = null,
            avatars = emptyMap(),
            autoSpeak = true,
            speechReady = true,
            revealedIndex = 0,
            speakingSeat = 1,
            skinPaths = mapOf("p1" to "deepseek_fish/deepseek_fish.model3.json"),
        )
        assertNull("好人在夜里绝不能通过 speakingSeat 得知谁在狼聊", playerView.speakingSeat)

        val spectatorView = state.toLive(
            humanSeat = null,
            turn = null,
            avatars = emptyMap(),
            autoSpeak = true,
            speechReady = true,
            revealedIndex = 0,
            speakingSeat = 1,
            skinPaths = mapOf("p1" to "deepseek_fish/deepseek_fish.model3.json"),
        )
        assertEquals("观战上帝视角应正常聚焦发言狼人席位", 1, spectatorView.speakingSeat)
    }

    @Test
    fun `复盘映射同样透传skinModelPath与当前帧发言席位`() {
        val skinPath = "deepseek_fish/deepseek_fish.model3.json"
        val game = standard9(Phase.FINISHED)
        val table = WerewolfTable(
            game = game,
            transcript = listOf(
                WerewolfMessage(1, Phase.DAY_DISCUSSION, 2, MessageKind.SPEECH, "我是好人，先听一圈。"),
            ),
        )
        val replay = WerewolfReplay(
            recordId = "rec-1",
            table = table,
            humanSeat = 9,
            godView = false,
            frames = ReplayTimeline.build(table, humanSeat = 9, godView = false),
            cursor = 0,
            playing = true,
            speakingSeat = 2,
        )

        val live = replay.toLive(
            avatars = emptyMap(),
            autoSpeak = true,
            speechReady = true,
            skinPaths = mapOf("p2" to skinPath),
        )

        assertEquals(skinPath, live.seats.first { it.seat == 2 }.skinModelPath)
        assertEquals(2, live.speakingSeat)
    }
}
