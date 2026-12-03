package com.ui.werewolf

import com.ui.common.live2d.Live2DAction
import com.ui.common.live2d.Live2DSpeechCue
import com.ui.werewolf.data.UIWerewolfLine
import com.ui.werewolf.data.UIWerewolfLineKind
import com.ui.werewolf.data.UIWerewolfLive
import com.ui.werewolf.data.UIWerewolfSeatLive
import com.ui.werewolf.data.UIWerewolfStreaming
import com.ui.werewolf.data.UIWerewolfTurn
import com.ui.werewolf.data.UIWerewolfTurnKind
import com.ui.werewolf.data.UIWerewolfWaiting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 12 人围桌镜头切换向量、皮套聚焦气泡隐藏逻辑，以及发言情绪 cue 推断测试。
 */
class TableCameraTransitionTest {

    private fun seats(total: Int = 12, skinnedSeat: Int = 2): List<UIWerewolfSeatLive> =
        (1..total).map { seat ->
            UIWerewolfSeatLive(
                seat = seat,
                name = "${seat}号玩家",
                skinModelPath = if (seat == skinnedSeat) "deepseek_fish/deepseek_fish.model3.json" else null,
            )
        }

    private fun baseLive(
        seats: List<UIWerewolfSeatLive> = seats(),
        lines: List<UIWerewolfLine> = emptyList(),
        speakingSeat: Int? = null,
        finished: Boolean = false,
        turn: UIWerewolfTurn? = null,
        waiting: UIWerewolfWaiting? = null,
    ) = UIWerewolfLive(
        day = 1,
        phaseLabel = "白天讨论",
        night = false,
        running = !finished,
        finished = finished,
        winnerLabel = null,
        stageLabel = null,
        seats = seats,
        lines = lines,
        turn = turn,
        waiting = waiting,
        speakingSeat = speakingSeat,
    )

    @Test
    fun `左列切右列生成正向跨桌平移，右列切左列生成负向跨桌平移`() {
        val leftToRight = TableCameraMath.computeMotion(fromSeat = 2, toSeat = 8, totalSeats = 12)
        assertTrue("左列到右列应判定为跨桌对切", leftToRight.isCrossTable)
        assertTrue("左列切右列应向右平移 (panX > 0)", leftToRight.panX > 0.5f)

        val rightToLeft = TableCameraMath.computeMotion(fromSeat = 9, toSeat = 3, totalSeats = 12)
        assertTrue("右列到左列应判定为跨桌对切", rightToLeft.isCrossTable)
        assertTrue("右列切左列应向左平移 (panX < 0)", rightToLeft.panX < -0.5f)
    }

    @Test
    fun `同侧上下换人时不标记跨桌，并体现纵向位移`() {
        val sameColumnDown = TableCameraMath.computeMotion(fromSeat = 1, toSeat = 5, totalSeats = 12)
        assertFalse("同在左列不应标记为跨桌", sameColumnDown.isCrossTable)
        assertTrue("从 1 号切到 5 号应向下滑移 (panY > 0)", sameColumnDown.panY > 0.5f)
    }

    @Test
    fun `有皮套的AI流式发言时隐藏原对话气泡并启用皮套舞台`() {
        val live = baseLive(seats = seats(skinnedSeat = 2))
        val streaming = UIWerewolfStreaming(seat = 2, speaker = "2号玩家", text = "我觉得 5 号这轮有点冲动")

        val spotlight = resolveTableSpotlight(live, streaming, holdSeat = null, holdLineIndex = null)

        assertNotNull(spotlight)
        assertEquals(2, spotlight!!.seat.seat)
        assertTrue(spotlight.hasSkin)
        assertTrue("有皮套流式发言期间应隐藏原本流式气泡", spotlight.hideStreamingBubble)
        assertTrue(spotlight.isActivelySpeaking)
    }

    @Test
    fun `无皮套的AI流式发言时保留原本对话气泡`() {
        val live = baseLive(seats = seats(skinnedSeat = 2))
        val streaming = UIWerewolfStreaming(seat = 7, speaker = "7号玩家", text = "我听 2 号说完再表态")

        val spotlight = resolveTableSpotlight(live, streaming, holdSeat = null, holdLineIndex = null)

        assertNotNull(spotlight)
        assertEquals(7, spotlight!!.seat.seat)
        assertFalse(spotlight.hasSkin)
        assertFalse("无皮套角色应照常展示流式对话气泡", spotlight.hideStreamingBubble)
        assertNull(spotlight.hiddenLineIndex)
    }

    @Test
    fun `有皮套AI朗读已落库发言或停留期时隐藏对应记录气泡`() {
        val line = UIWerewolfLine(
            index = 3,
            kind = UIWerewolfLineKind.SPEECH,
            seat = 2,
            speaker = "2号玩家",
            text = "我是好人，先盘逻辑。",
        )
        val reading = resolveTableSpotlight(
            live = baseLive(seats = seats(skinnedSeat = 2), lines = listOf(line), speakingSeat = 2),
            streaming = null,
            holdSeat = null,
            holdLineIndex = null,
        )
        assertNotNull(reading)
        assertTrue(reading!!.isActivelySpeaking)
        assertEquals(3, reading.hiddenLineIndex)

        val holding = resolveTableSpotlight(
            live = baseLive(seats = seats(skinnedSeat = 2), lines = listOf(line), speakingSeat = null),
            streaming = null,
            holdSeat = 2,
            holdLineIndex = 3,
        )
        assertNotNull(holding)
        assertFalse(holding!!.isActivelySpeaking)
        assertEquals(3, holding.hiddenLineIndex)
    }

    @Test
    fun `有皮套的AI思考阶段不隐藏皮套，返回thinking聚光态`() {
        val thinkingStream = UIWerewolfStreaming(seat = 2, speaker = "2号玩家", text = "")
        val live = baseLive(
            seats = seats(skinnedSeat = 2),
            waiting = UIWerewolfWaiting(key = "day1-2", seat = 2, actionLabel = "正在组织语言"),
        ).copy(streaming = thinkingStream)

        val spotlight = resolveTableSpotlight(live, streaming = null, holdSeat = null, holdLineIndex = null)

        assertNotNull(spotlight)
        assertEquals(2, spotlight!!.seat.seat)
        assertTrue(spotlight.hasSkin)
        assertTrue("思考中应处于 thinking 态而不是消失", spotlight.isThinking)
        assertFalse(spotlight.isActivelySpeaking)
        assertEquals("正在组织语言", spotlight.statusLabel)

        val speakingStream = UIWerewolfStreaming(seat = 2, speaker = "2号玩家", text = "我觉得 5 号这轮明显在倒钩。")
        val speakingSpotlight = resolveTableSpotlight(
            live = live.copy(streaming = speakingStream, waiting = null),
            streaming = speakingStream,
            holdSeat = null,
            holdLineIndex = null,
        )
        assertNotNull(speakingSpotlight)
        assertFalse(speakingSpotlight!!.isThinking)
        assertTrue(speakingSpotlight.isActivelySpeaking)
        assertEquals("我觉得 5 号这轮明显在倒钩。", speakingSpotlight.text)
    }

    @Test
    fun `夜间遮罩或人类回合与终局不触发聚光舞台`() {
        val maskedLive = baseLive(
            waiting = UIWerewolfWaiting(
                key = "night-1",
                actionLabel = "天黑请闭眼",
                maskedNight = true,
            ),
            speakingSeat = 2,
        )
        assertNull(resolveTableSpotlight(maskedLive, UIWerewolfStreaming(2, "2号", "暗语"), null, null))

        val humanTurnLive = baseLive(turn = UIWerewolfTurn(kind = UIWerewolfTurnKind.SPEECH, seat = 9, title = "该你发言"))
        assertNull(resolveTableSpotlight(humanTurnLive, UIWerewolfStreaming(2, "2号", "测试"), null, null))

        val finishedLive = baseLive(finished = true, speakingSeat = 2)
        assertNull(resolveTableSpotlight(finishedLive, null, null, null))
    }

    @Test
    fun `圆桌角度最短差值绕过180度接缝不倒转，甩镜方向随左右切换翻转`() {
        assertEquals(20f, TableCameraMath.shortestAngleDelta(170f, -170f), 0.01f)
        assertEquals(-20f, TableCameraMath.shortestAngleDelta(-170f, 170f), 0.01f)

        val leftToRight = TableCameraMath.computeMotion(fromSeat = 2, toSeat = 8, totalSeats = 12)
        assertEquals(1f, TableCameraMath.whipDirection(leftToRight, targetSeat = 8), 0.01f)

        val rightToLeft = TableCameraMath.computeMotion(fromSeat = 8, toSeat = 2, totalSeats = 12)
        assertEquals(-1f, TableCameraMath.whipDirection(rightToLeft, targetSeat = 2), 0.01f)
    }

    @Test
    fun `皮套舞台与发言列表互斥，无皮套对局仅展示发言列表`() {
        assertEquals(
            TableCenterMode.SKIN_STAGE,
            resolveEffectiveCenterMode(hasAnySkin = true, selected = TableCenterMode.SKIN_STAGE),
        )
        assertEquals(
            TableCenterMode.MESSAGE_LIST,
            resolveEffectiveCenterMode(hasAnySkin = true, selected = TableCenterMode.MESSAGE_LIST),
        )
        assertEquals(
            TableCenterMode.MESSAGE_LIST,
            resolveEffectiveCenterMode(hasAnySkin = false, selected = TableCenterMode.SKIN_STAGE),
        )
    }

    @Test
    fun `本轮发言数仅统计当前天数的消息条目`() {
        val lines = listOf(
            UIWerewolfLine(index = 0, day = 1, kind = UIWerewolfLineKind.SPEECH, seat = 1, speaker = "1号", text = "昨天消息"),
            UIWerewolfLine(index = 1, day = 2, kind = UIWerewolfLineKind.DIVINE, seat = null, speaker = null, text = "第2天天亮"),
            UIWerewolfLine(index = 2, day = 2, kind = UIWerewolfLineKind.SPEECH, seat = 2, speaker = "2号", text = "今天第一句"),
        )
        val liveDay2 = baseLive(lines = lines).copy(day = 2)
        assertEquals(2, countCurrentRoundLines(liveDay2))
    }

    @Test
    fun `皮套情绪与动作推断匹配常见狼人杀话术与显式标签`() {
        assertEquals("F03", Live2DSpeechCue.expressionCode("胡说八道，别甩锅给我，真气死人了！"))
        assertEquals("F01", Live2DSpeechCue.expressionCode("我是好人，认为 5 号像狼。"))
        assertEquals("F06", Live2DSpeechCue.expressionCode("为什么昨天平安夜？"))
        assertEquals("F09", Live2DSpeechCue.expressionCode("我先冷静分析一下 2 号的逻辑链。"))
        assertEquals("F12", Live2DSpeechCue.expressionCode("这局稳了，听我的票出 4 号。"))
        assertEquals("F09", Live2DSpeechCue.expressionCode(explicitKey = "focused", text = "普通的发言"))
        assertEquals("F12", Live2DSpeechCue.expressionCode(explicitKey = "F12", text = "普通的发言"))
        assertEquals(Live2DAction.EXPLAINING.jsValue, Live2DSpeechCue.actionCode("先盘一下 3 号金水的逻辑", speaking = true))
        assertEquals(Live2DAction.GREETING.jsValue, Live2DSpeechCue.actionCode("大家好，我前置位过一下麦", speaking = true))
        assertEquals(Live2DAction.WORKING.jsValue, Live2DSpeechCue.actionCode("让我核对一下昨夜票型", speaking = true))

        val taggedStream = UIWerewolfStreaming(
            seat = 2,
            speaker = "2号玩家",
            text = "普通的发言",
            emotion = "curious",
        )
        val spot = resolveTableSpotlight(baseLive(seats = seats(skinnedSeat = 2)), taggedStream, null, null)
        assertEquals("curious", spot?.emotion)
    }

    @Test
    fun `发言阅读停留时长随字数延伸且不被下一位静默思考立即顶掉`() {
        val shortMs = computeSpeechHoldDurationMs("过麦", afterTts = false)
        val longMs = computeSpeechHoldDurationMs("我报一下警徽流，先验五号再验七号，如果昨晚平安夜说明女巫可能开了盲毒或者狼人自刀骗药。", afterTts = false)
        val ttsMs = computeSpeechHoldDurationMs("我报一下警徽流，先验五号再验七号。", afterTts = true)
        assertTrue(shortMs >= 7500L)
        assertTrue(longMs > shortMs && longMs <= 16000L)
        assertTrue(ttsMs in 4200L..7500L)

        val line = UIWerewolfLine(
            index = 4,
            kind = UIWerewolfLineKind.SPEECH,
            seat = 2,
            speaker = "2号玩家",
            text = "我是预言家，昨晚查杀五号。",
        )
        val nextThinking = UIWerewolfStreaming(seat = 3, speaker = "3号玩家", text = "")
        val heldDuringNextThinking = resolveTableSpotlight(
            live = baseLive(
                seats = seats(skinnedSeat = 2),
                lines = listOf(line),
                waiting = UIWerewolfWaiting(key = "day1-3", seat = 3, actionLabel = "正在组织语言"),
            ).copy(streaming = nextThinking),
            streaming = null,
            holdSeat = 2,
            holdLineIndex = 4,
        )
        assertNotNull(heldDuringNextThinking)
        assertEquals(2, heldDuringNextThinking!!.seat.seat)
        assertEquals("我是预言家，昨晚查杀五号。", heldDuringNextThinking.text)

        val heldBeforeHumanTurn = resolveTableSpotlight(
            live = baseLive(
                seats = seats(skinnedSeat = 2),
                lines = listOf(line),
                turn = UIWerewolfTurn(kind = UIWerewolfTurnKind.SPEECH, seat = 9, title = "该你发言"),
            ),
            streaming = null,
            holdSeat = 2,
            holdLineIndex = 4,
        )
        assertNotNull(heldBeforeHumanTurn)
        assertEquals("我是预言家，昨晚查杀五号。", heldBeforeHumanTurn!!.text)
    }

    @Test
    fun `静音模式下舞台阅读队列按顺序逐条停留并支持无皮套席位`() {
        val lines = listOf(
            UIWerewolfLine(index = 0, kind = UIWerewolfLineKind.DIVINE, seat = null, speaker = null, text = "天亮了"),
            UIWerewolfLine(index = 1, kind = UIWerewolfLineKind.SPEECH, seat = 2, speaker = "2号", text = "我是2号先发言"),
            UIWerewolfLine(index = 2, kind = UIWerewolfLineKind.SPEECH, seat = 5, speaker = "5号", text = "我是5号后发言"),
        )
        val first = nextPendingStageSpeech(
            lines = lines,
            consumedUpToIndex = -1,
            speechBusy = false,
            isReplay = false,
            maskedNight = false,
            finished = false,
        )
        assertNotNull(first)
        assertEquals(1, first!!.index)
        assertEquals(1, countTrailingPendingSpeeches(lines, first.index))

        val second = nextPendingStageSpeech(
            lines = lines,
            consumedUpToIndex = 1,
            speechBusy = false,
            isReplay = false,
            maskedNight = false,
            finished = false,
        )
        assertNotNull(second)
        assertEquals(2, second!!.index)
        assertEquals(0, countTrailingPendingSpeeches(lines, second.index))

        // 无皮套席位（5号）在队列停留期同样留在聚光舞台展示对白卡片
        val unskinnedHold = resolveTableSpotlight(
            live = baseLive(seats = seats(skinnedSeat = 2), lines = lines),
            streaming = null,
            holdSeat = 5,
            holdLineIndex = 2,
        )
        assertNotNull(unskinnedHold)
        assertEquals(5, unskinnedHold!!.seat.seat)
        assertEquals("我是5号后发言", unskinnedHold.text)
        assertNull(unskinnedHold.hiddenLineIndex)
    }
}
