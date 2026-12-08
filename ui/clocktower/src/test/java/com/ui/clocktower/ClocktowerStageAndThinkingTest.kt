package com.ui.clocktower

import com.ui.clocktower.data.ClocktowerReviewRoleScope
import com.ui.clocktower.data.UIClocktowerApiState
import com.ui.clocktower.data.UIClocktowerBubble
import com.ui.clocktower.data.UIClocktowerBubbleKind
import com.ui.clocktower.data.UIClocktowerFriend
import com.ui.clocktower.data.UIClocktowerFriendSort
import com.ui.clocktower.data.UIClocktowerLiveBubble
import com.ui.clocktower.data.UIClocktowerNominationEntry
import com.ui.clocktower.data.UIClocktowerScriptRole
import com.ui.clocktower.data.UIClocktowerSeat
import com.ui.clocktower.data.UIClocktowerTableState
import com.ui.clocktower.data.UIClocktowerTeam
import com.ui.clocktower.data.UIClocktowerWaiting
import com.ui.clocktower.data.accentColor
import com.ui.clocktower.data.filterClocktowerReviewRoles
import com.ui.clocktower.data.formatClocktowerCountdown
import com.ui.clocktower.data.formatClocktowerSpent
import com.ui.clocktower.data.sortClocktowerFriends
import com.ui.common.table.UITableThinkingTail
import com.ui.common.table.UITableTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClocktowerStageAndThinkingTest {

    private fun seats(total: Int = 7, skinnedSeat: Int = 2): List<UIClocktowerSeat> =
        (1..total).map { seat ->
            UIClocktowerSeat(
                seat = seat,
                name = "${seat}号玩家",
                skinModelPath = if (seat == skinnedSeat) "deepseek_fish/deepseek_fish.model3.json" else null,
                alive = true,
                isHuman = seat == 1,
            )
        }

    private fun baseState(
        seats: List<UIClocktowerSeat> = seats(),
        bubbles: List<UIClocktowerBubble> = emptyList(),
        live: UIClocktowerLiveBubble? = null,
        waiting: UIClocktowerWaiting? = null,
        speakingSeat: Int? = null,
        finished: Boolean = false,
    ) = UIClocktowerTableState(
        gameId = "g1",
        day = 1,
        phaseLabel = "广场公聊",
        progressLabel = "广场公聊",
        seats = seats,
        bubbles = bubbles,
        live = live,
        waiting = waiting,
        humanAction = null,
        winnerLabel = null,
        winReason = null,
        onTheBlockSeat = null,
        onTheBlockVotes = 0,
        requiredVotes = 4,
        running = !finished,
        finished = finished,
        error = null,
        autoSpeak = true,
        speechReady = true,
        showThinking = true,
        speakingSeat = speakingSeat,
        totalTokensText = "0 tokens",
    )

    @Test
    fun `有皮套时支持形象模式与发言列表互斥，无皮套仅使用发言列表`() {
        assertEquals(
            ClocktowerCenterMode.SKIN_STAGE,
            resolveClocktowerCenterMode(hasAnySkin = true, selected = ClocktowerCenterMode.SKIN_STAGE),
        )
        assertEquals(
            ClocktowerCenterMode.MESSAGE_LIST,
            resolveClocktowerCenterMode(hasAnySkin = true, selected = ClocktowerCenterMode.MESSAGE_LIST),
        )
        assertEquals(
            ClocktowerCenterMode.MESSAGE_LIST,
            resolveClocktowerCenterMode(hasAnySkin = false, selected = ClocktowerCenterMode.SKIN_STAGE),
        )
    }

    @Test
    fun `有皮套AI流式发言与思考态均正确聚光到Live舞台`() {
        val thinkingLive = UIClocktowerLiveBubble(
            seat = 2,
            speakerName = "2号玩家",
            content = "",
            reasoning = "先核对共情者与厨师信息…",
        )
        val thinkingSpot = resolveClocktowerSpotlight(
            state = baseState(
                live = thinkingLive,
                waiting = UIClocktowerWaiting(
                    key = "w1",
                    seat = 2,
                    speakerName = "2号玩家",
                    actionLabel = "广场公聊",
                    done = 0,
                    total = 1,
                ),
            ),
        )
        assertNotNull(thinkingSpot)
        assertEquals(2, thinkingSpot!!.seat.seat)
        assertTrue(thinkingSpot.hasSkin)
        assertTrue(thinkingSpot.isThinking)
        assertFalse(thinkingSpot.isActivelySpeaking)

        val speakingLive = thinkingLive.copy(content = "我是洗衣妇，昨晚看到1号或3号里有一位共情者。")
        val speakingSpot = resolveClocktowerSpotlight(
            state = baseState(live = speakingLive),
        )
        assertNotNull(speakingSpot)
        assertFalse(speakingSpot!!.isThinking)
        assertTrue(speakingSpot.isActivelySpeaking)
        assertTrue(speakingSpot.hideStreamingBubble)
    }

    @Test
    fun `夜间遮罩与对局结束不触发Live舞台聚光`() {
        val masked = baseState(
            waiting = UIClocktowerWaiting(
                key = "night-1",
                seat = null,
                speakerName = null,
                actionLabel = "入夜闭眼，暗流涌动中…",
                maskedNight = true,
                done = 0,
                total = 0,
            ),
            speakingSeat = 2,
        )
        assertNull(resolveClocktowerSpotlight(masked))
        assertNull(resolveClocktowerSpotlight(baseState(finished = true, speakingSeat = 2)))
    }

    @Test
    fun `舞台阅读队列按顺序逐条停留公聊与私聊`() {
        val bubbles = listOf(
            UIClocktowerBubble("0", 1, null, null, kind = UIClocktowerBubbleKind.STORYTELLER, text = "天亮了"),
            UIClocktowerBubble("1", 1, 2, "2号", kind = UIClocktowerBubbleKind.SPEECH, text = "我是2号先报身份"),
            UIClocktowerBubble("2", 1, 3, "3号", kind = UIClocktowerBubbleKind.WHISPER, text = "我和你私下对一下信息"),
        )
        val first = nextPendingClocktowerStageSpeech(
            bubbles = bubbles,
            consumedUpToIndex = 0,
            speechBusy = false,
            maskedNight = false,
            finished = false,
        )
        assertNotNull(first)
        assertEquals(1, first!!.index)
        assertEquals(1, countTrailingClocktowerSpeeches(bubbles, first.index))
        assertTrue(computeClocktowerHoldDurationMs(first.bubble.text) >= 7500L)
    }

    @Test
    fun `共享思考气泡取尾保持在最新结尾`() {
        val text = "先看一号和二号的发言矛盾，再对比昨晚死讯，基本可以锁定邪恶位置。"
        val lines = UITableThinkingTail.lines(text)
        assertTrue(lines.isNotEmpty())
        assertTrue(text.endsWith(lines.last()))
    }

    @Test
    fun `单座思考气泡可见性可单独覆盖全局开关`() {
        val offGlobal = baseState().copy(
            showThinking = false,
            effectiveShowThinking = false,
            bubbleVisible = mapOf(2 to true, 3 to false),
        )
        assertFalse(offGlobal.isBubbleVisibleForSeat(1))
        assertTrue(offGlobal.isBubbleVisibleForSeat(2))
        assertFalse(offGlobal.isBubbleVisibleForSeat(3))

        val onGlobal = baseState().copy(
            showThinking = true,
            effectiveShowThinking = true,
            bubbleVisible = mapOf(2 to false),
        )
        assertTrue(onGlobal.isBubbleVisibleForSeat(1))
        assertFalse(onGlobal.isBubbleVisibleForSeat(2))
    }

    @Test
    fun `耗时格式化与关键公开事件解析正确`() {
        assertEquals("—", formatClocktowerSpent(0L))
        assertEquals("不到 1s", formatClocktowerSpent(200L))
        assertEquals("12s", formatClocktowerSpent(12_100L))
        assertEquals("2 分 05 秒", formatClocktowerSpent(125_000L))

        val peaceful = UIClocktowerBubble("1", 2, null, null, kind = UIClocktowerBubbleKind.STORYTELLER, text = "第2天黎明：平安夜，无人死亡。")
        assertEquals(UITableTokens.HealGreen, parseClocktowerKeyEvent(peaceful)?.second)

        val death = UIClocktowerBubble("2", 2, null, null, kind = UIClocktowerBubbleKind.STORYTELLER, text = "3号玩家倒下了。")
        assertEquals(UITableTokens.FateRed, parseClocktowerKeyEvent(death)?.second)

        val speech = UIClocktowerBubble("3", 2, 1, "1号", kind = UIClocktowerBubbleKind.SPEECH, text = "3号玩家倒下了，我要盘一下。")
        assertNull(parseClocktowerKeyEvent(speech))
    }

    @Test
    fun `私聊分房网格按配对拆分小窗并隔离旁人房间内容`() {
        val state = baseState(seats = seats(total = 9, skinnedSeat = 2)).copy(
            phaseLabel = "白天私聊",
            spectating = false,
            selfSeat = 1,
            whisperPairsToday = listOf(1 to 5, 2 to 6, 3 to 7, 4 to 8),
        )
        assertTrue(isClocktowerWhisperSplitActive(state))
        val partition = partitionClocktowerWhisperRooms(state.whisperPairsToday, state.seats)
        assertEquals(4, partition.rooms.size)
        assertEquals(2, partition.rows.size)
        assertEquals(2, partition.rows[0].size)
        assertEquals(2, partition.rows[1].size)
        assertEquals(listOf(9), partition.unpaired.map { it.seat })

        assertTrue(canSeeClocktowerWhisperRoom(state, partition.rooms[0]))
        assertFalse(canSeeClocktowerWhisperRoom(state, partition.rooms[1]))
        assertTrue(canSeeClocktowerWhisperRoom(state.copy(spectating = true), partition.rooms[1]))

        val bubbles = listOf(
            UIClocktowerBubble("w1", 1, 1, "1号", kind = UIClocktowerBubbleKind.WHISPER, scopeTag = "私聊 1↔5", text = "我是洗衣妇"),
            UIClocktowerBubble("w2", 1, 2, "2号", kind = UIClocktowerBubbleKind.WHISPER, scopeTag = "私聊 2↔6", text = "我们悄悄对一下"),
        )
        val room1Msgs = filterClocktowerRoomWhispers(bubbles, day = 1, room = partition.rooms[0])
        assertEquals(listOf("w1"), room1Msgs.map { it.id })
    }

    @Test
    fun `魔典台账统计各席位发言私聊提名投票次数并支持阵营筛选`() {
        val state = baseState().copy(
            bubbles = listOf(
                UIClocktowerBubble("s1", 1, 2, "2号", kind = UIClocktowerBubbleKind.SPEECH, text = "报个信息"),
                UIClocktowerBubble("s2", 2, 2, "2号", kind = UIClocktowerBubbleKind.SPEECH, text = "补充逻辑"),
                UIClocktowerBubble("w1", 1, 3, "3号", kind = UIClocktowerBubbleKind.WHISPER, scopeTag = "私聊 2↔3", text = "悄悄话"),
            ),
            nominations = listOf(
                UIClocktowerNominationEntry(day = 1, nominatorSeat = 2, nomineeSeat = 5, yesVoters = listOf(1, 2, 3), requiredVotes = 4),
            ),
        )
        val stats = buildClocktowerSeatLedgerStats(state)
        assertEquals(2, stats[2]?.speechCount)
        assertEquals(1, stats[2]?.nominatedCount)
        assertEquals(1, stats[2]?.yesVotesCount)
        assertEquals(1, stats[3]?.whisperCount)
        assertEquals(1, stats[5]?.wasNominatedCount)

        val roles = listOf(
            UIClocktowerScriptRole("WASHERWOMAN", "洗衣妇", "Washerwoman", UIClocktowerTeam.TOWNSFOLK, "首夜信息"),
            UIClocktowerScriptRole("IMP", "小恶魔", "Imp", UIClocktowerTeam.DEMON, "夜间击杀"),
        )
        assertEquals(2, filterClocktowerScriptRoles(roles, null).size)
        assertEquals(listOf("IMP"), filterClocktowerScriptRoles(roles, UIClocktowerTeam.DEMON).map { it.key })
    }

    @Test
    fun `复盘私聊按配对聚合成独立卡片并分配不同配色索引`() {
        val bubbles = listOf(
            UIClocktowerBubble("0", 1, null, null, kind = UIClocktowerBubbleKind.STORYTELLER, scopeTag = "白天私聊", text = "私聊配对"),
            UIClocktowerBubble("1", 1, 1, "1号", kind = UIClocktowerBubbleKind.WHISPER, scopeTag = "私聊 1↔5", text = "A1"),
            UIClocktowerBubble("2", 1, 5, "5号", kind = UIClocktowerBubbleKind.WHISPER, scopeTag = "私聊 1↔5", text = "B1"),
            UIClocktowerBubble("3", 1, 2, "2号", kind = UIClocktowerBubbleKind.WHISPER, scopeTag = "私聊 2↔6", text = "A2"),
            UIClocktowerBubble("4", 1, 6, "6号", kind = UIClocktowerBubbleKind.WHISPER, scopeTag = "私聊 2↔6", text = "B2"),
            UIClocktowerBubble("5", 1, 1, "1号", kind = UIClocktowerBubbleKind.SPEECH, scopeTag = "广场公聊", text = "回到公聊"),
        )
        val grouped = groupClocktowerReviewBubbles(bubbles)
        assertEquals(4, grouped.size)
        assertTrue(grouped[0] is ClocktowerReviewFeedItem.Single)
        val g1 = grouped[1] as ClocktowerReviewFeedItem.WhisperGroup
        val g2 = grouped[2] as ClocktowerReviewFeedItem.WhisperGroup
        assertEquals("私聊 1↔5", g1.scopeTag)
        assertEquals(2, g1.messages.size)
        assertEquals("私聊 2↔6", g2.scopeTag)
        assertEquals(2, g2.messages.size)
        assertTrue(g1.pairIndex != g2.pairIndex)
        assertTrue(grouped[3] is ClocktowerReviewFeedItem.Single)
    }

    @Test
    fun `复盘私聊即使多间密室并发交错落盘也能各自收拢成完整单卡`() {
        val bubbles = listOf(
            UIClocktowerBubble("st0", 1, null, null, kind = UIClocktowerBubbleKind.STORYTELLER, scopeTag = "白天私聊", text = "私聊配对"),
            UIClocktowerBubble("1a", 1, 1, "1号", kind = UIClocktowerBubbleKind.WHISPER, scopeTag = "私聊 1↔6", text = "1问6"),
            UIClocktowerBubble("2a", 1, 3, "3号", kind = UIClocktowerBubbleKind.WHISPER, scopeTag = "私聊 3↔12", text = "3问12"),
            UIClocktowerBubble("3a", 1, 5, "5号", kind = UIClocktowerBubbleKind.WHISPER, scopeTag = "私聊 5↔7", text = "5问7"),
            UIClocktowerBubble("1b", 1, 6, "6号", kind = UIClocktowerBubbleKind.WHISPER, scopeTag = "私聊 1↔6", text = "6答1"),
            UIClocktowerBubble("2b", 1, 12, "12号", kind = UIClocktowerBubbleKind.WHISPER, scopeTag = "私聊 3↔12", text = "12答3"),
            UIClocktowerBubble("3b", 1, 7, "7号", kind = UIClocktowerBubbleKind.WHISPER, scopeTag = "私聊 5↔7", text = "7答5"),
            UIClocktowerBubble("pub", 1, 1, "1号", kind = UIClocktowerBubbleKind.SPEECH, scopeTag = "广场公聊", text = "广场发言"),
        )
        val grouped = groupClocktowerReviewBubbles(bubbles)
        assertEquals(5, grouped.size)
        assertTrue(grouped[0] is ClocktowerReviewFeedItem.Single)
        val r1 = grouped[1] as ClocktowerReviewFeedItem.WhisperGroup
        val r2 = grouped[2] as ClocktowerReviewFeedItem.WhisperGroup
        val r3 = grouped[3] as ClocktowerReviewFeedItem.WhisperGroup
        assertEquals("私聊 1↔6", r1.scopeTag)
        assertEquals(listOf("1a", "1b"), r1.messages.map { it.id })
        assertEquals("私聊 3↔12", r2.scopeTag)
        assertEquals(listOf("2a", "2b"), r2.messages.map { it.id })
        assertEquals("私聊 5↔7", r3.scopeTag)
        assertEquals(listOf("3a", "3b"), r3.messages.map { it.id })
        assertEquals(3, setOf(r1.pairIndex, r2.pairIndex, r3.pairIndex).size)
        assertTrue(grouped[4] is ClocktowerReviewFeedItem.Single)
    }

    @Test
    fun `阶段倒计时格式化正确处理毫秒进位与零边界`() {
        assertEquals("00:00", formatClocktowerCountdown(0L))
        assertEquals("00:00", formatClocktowerCountdown(-250L))
        assertEquals("00:01", formatClocktowerCountdown(1L))
        assertEquals("01:30", formatClocktowerCountdown(90_000L))
        assertEquals("02:05", formatClocktowerCountdown(125_000L))
    }

    @Test
    fun `复盘魔典全角色筛选区分对局中与对局外并优先排序在场角色`() {
        val roles = listOf(
            UIClocktowerScriptRole(
                key = "MONK",
                name = "僧侣",
                enName = "Monk",
                team = UIClocktowerTeam.TOWNSFOLK,
                abilitySummary = "保护",
                isDemonBluff = true,
            ),
            UIClocktowerScriptRole(
                key = "EMPATH",
                name = "共情者",
                enName = "Empath",
                team = UIClocktowerTeam.TOWNSFOLK,
                abilitySummary = "查邻座",
                inGameSeats = listOf(2),
            ),
            UIClocktowerScriptRole(
                key = "IMP",
                name = "小恶魔",
                enName = "Imp",
                team = UIClocktowerTeam.DEMON,
                abilitySummary = "击杀",
                inGameSeats = listOf(5),
            ),
            UIClocktowerScriptRole(
                key = "WASHERWOMAN",
                name = "洗衣妇",
                enName = "Washerwoman",
                team = UIClocktowerTeam.TOWNSFOLK,
                abilitySummary = "首夜",
                isDrunkDisguise = true,
            ),
        )
        val allSorted = filterClocktowerReviewRoles(roles, ClocktowerReviewRoleScope.ALL)
        assertEquals(listOf("EMPATH", "IMP", "MONK", "WASHERWOMAN"), allSorted.map { it.key })

        val inPlay = filterClocktowerReviewRoles(roles, ClocktowerReviewRoleScope.IN_PLAY)
        assertEquals(listOf("EMPATH", "IMP"), inPlay.map { it.key })

        val outOfPlay = filterClocktowerReviewRoles(roles, ClocktowerReviewRoleScope.OUT_OF_PLAY)
        assertEquals(listOf("MONK", "WASHERWOMAN"), outOfPlay.map { it.key })
        assertTrue(outOfPlay.first().isDemonBluff)
        assertTrue(outOfPlay.last().isDrunkDisguise)
    }

    @Test
    fun `镇民外来者爪牙恶魔四类身份均分配彼此独立的颜色`() {
        val teams = listOf(
            UIClocktowerTeam.TOWNSFOLK,
            UIClocktowerTeam.OUTSIDER,
            UIClocktowerTeam.MINION,
            UIClocktowerTeam.DEMON,
        )
        val dayColors = teams.map { it.accentColor(night = false) }.toSet()
        val nightColors = teams.map { it.accentColor(night = true) }.toSet()
        assertEquals(4, dayColors.size)
        assertEquals(4, nightColors.size)
    }

    @Test
    fun `复盘逐日全录将连续处决投票聚合成紧凑组并正确解析赞成幽灵票与弃权`() {
        val bubbles = listOf(
            UIClocktowerBubble("0", 1, null, null, kind = UIClocktowerBubbleKind.NOMINATION, scopeTag = "处决投票", text = "1号提名5号"),
            UIClocktowerBubble("1", 1, 2, "2号", kind = UIClocktowerBubbleKind.VOTE, scopeTag = "处决投票", text = "投赞成票（当前累计 1/3 票）"),
            UIClocktowerBubble("2", 1, 3, "3号", kind = UIClocktowerBubbleKind.VOTE, scopeTag = "处决投票", text = "投出唯一幽灵赞成票（当前累计 2/3 票）"),
            UIClocktowerBubble("3", 1, 5, "5号", kind = UIClocktowerBubbleKind.VOTE, scopeTag = "处决投票", text = "弃权（当前累计 2/3 票）"),
            UIClocktowerBubble("4", 1, null, null, kind = UIClocktowerBubbleKind.STORYTELLER, scopeTag = "黄昏处决", text = "黄昏降临"),
        )
        val grouped = groupClocktowerReviewBubbles(bubbles)
        assertEquals(3, grouped.size)
        assertTrue(grouped[0] is ClocktowerReviewFeedItem.Single)
        val voteGroup = grouped[1] as ClocktowerReviewFeedItem.VoteGroup
        assertEquals(3, voteGroup.votes.size)
        assertTrue(grouped[2] is ClocktowerReviewFeedItem.Single)

        val v1 = parseClocktowerVoteEntry(voteGroup.votes[0])
        assertTrue(v1.isYes && !v1.isGhost && v1.requiredVotes == 3)
        val v2 = parseClocktowerVoteEntry(voteGroup.votes[1])
        assertTrue(v2.isYes && v2.isGhost && v2.requiredVotes == 3)
        val v3 = parseClocktowerVoteEntry(voteGroup.votes[2])
        assertFalse(v3.isYes)
    }

    @Test
    fun `玩家离开密室后分房视图即时隐藏对应密室并在全员离开后退回广场`() {
        val base = baseState(seats = seats(total = 6, skinnedSeat = -1)).copy(
            phaseLabel = "白天私聊",
            deadlineMs = System.currentTimeMillis() + 60_000L,
            whisperPairsToday = listOf(1 to 2, 3 to 4),
            activeWhisperRooms = listOf(1 to 2, 3 to 4),
        )
        assertTrue(isClocktowerWhisperSplitActive(base))
        assertEquals(listOf(1 to 2, 3 to 4), visibleClocktowerWhisperRooms(base))

        // 1↔2 结束私聊回到广场，只剩 3↔4 仍在密室
        val oneLeft = base.copy(activeWhisperRooms = listOf(3 to 4))
        assertTrue(isClocktowerWhisperSplitActive(oneLeft))
        assertEquals(listOf(3 to 4), visibleClocktowerWhisperRooms(oneLeft))

        // 3↔4 也回到广场，分房密室全部收起
        val allLeft = base.copy(activeWhisperRooms = emptyList())
        assertFalse(isClocktowerWhisperSplitActive(allLeft))
        assertTrue(visibleClocktowerWhisperRooms(allLeft).isEmpty())
    }

    @Test
    fun `对决消息流将连续投票聚合为紧凑卡片并提取被提名座位且隔离多次提名`() {
        val bubbles = listOf(
            UIClocktowerBubble("n1", 1, null, null, kind = UIClocktowerBubbleKind.NOMINATION, scopeTag = "提名投票", text = "1 号提名了 5 号上处决台（至少需要 3 票才能暂列处决席）。"),
            UIClocktowerBubble("s1", 1, 1, "1号", kind = UIClocktowerBubbleKind.SPEECH, scopeTag = "提名投票", text = "5号像恶魔"),
            UIClocktowerBubble("v1", 1, 2, "2号", kind = UIClocktowerBubbleKind.VOTE, scopeTag = "提名投票", text = "投赞成票（当前累计 1/3 票）"),
            UIClocktowerBubble("v2", 1, 3, "3号", kind = UIClocktowerBubbleKind.VOTE, scopeTag = "提名投票", text = "弃权（当前累计 1/3 票）"),
            UIClocktowerBubble("st1", 1, null, null, kind = UIClocktowerBubbleKind.STORYTELLER, scopeTag = "说书人", text = "未过半，无人登上处决台"),
            UIClocktowerBubble("n2", 1, null, null, kind = UIClocktowerBubbleKind.NOMINATION, scopeTag = "提名投票", text = "2 号提名了 4 号上处决台（至少需要 3 票才能暂列处决席）。"),
            UIClocktowerBubble("v3", 1, 5, "5号", kind = UIClocktowerBubbleKind.VOTE, scopeTag = "提名投票", text = "投出唯一幽灵赞成票（当前累计 1/3 票）"),
            UIClocktowerBubble("v4", 2, 1, "1号", kind = UIClocktowerBubbleKind.VOTE, scopeTag = "提名投票", text = "投赞成票（当前累计 1/2 票）"),
        )
        val grouped = groupClocktowerTableBubbles(bubbles)
        assertEquals(7, grouped.size)
        assertTrue(grouped[0] is ClocktowerTableFeedItem.Single)
        assertTrue(grouped[1] is ClocktowerTableFeedItem.Single)
        val g1 = grouped[2] as ClocktowerTableFeedItem.VoteGroup
        assertEquals(5, g1.nomineeSeat)
        assertEquals(2, g1.votes.size)
        assertTrue(grouped[3] is ClocktowerTableFeedItem.Single)
        assertTrue(grouped[4] is ClocktowerTableFeedItem.Single)
        val g2 = grouped[5] as ClocktowerTableFeedItem.VoteGroup
        assertEquals(4, g2.nomineeSeat)
        assertEquals(1, g2.votes.size)
        val g3 = grouped[6] as ClocktowerTableFeedItem.VoteGroup
        assertEquals(2, g3.day)
        assertNull(g3.nomineeSeat)
        assertEquals(1, g3.votes.size)
    }

    @Test
    fun `分房网格支持最多3人密室且仅参与者可见内容并正确匹配3人消息标签`() {
        val state = baseState(seats = seats(total = 6, skinnedSeat = -1)).copy(
            phaseLabel = "白天私聊",
            spectating = false,
            selfSeat = 3,
            deadlineMs = System.currentTimeMillis() + 60_000L,
            activeWhisperGroups = listOf(listOf(1, 2, 3), listOf(4, 5)),
        )
        assertTrue(isClocktowerWhisperSplitActive(state))
        val visible = visibleClocktowerWhisperGroups(state)
        assertEquals(listOf(listOf(1, 2, 3), listOf(4, 5)), visible)
        val partition = partitionClocktowerWhisperGroups(visible, state.seats)
        assertEquals(2, partition.rooms.size)
        assertEquals(listOf(1, 2, 3), partition.rooms[0].seats)
        assertEquals(listOf(4, 5), partition.rooms[1].seats)
        assertEquals(listOf(6), partition.unpaired.map { it.seat })

        assertTrue("第 3 位加入者 3 号应能看到 3 人密室", canSeeClocktowerWhisperRoom(state, partition.rooms[0]))
        assertFalse(canSeeClocktowerWhisperRoom(state, partition.rooms[1]))
        assertFalse(canSeeClocktowerWhisperRoom(state.copy(selfSeat = 6), partition.rooms[0]))
        assertTrue(canSeeClocktowerWhisperRoom(state.copy(spectating = true), partition.rooms[0]))
        assertTrue(
            "扮演说书人时应能直接看到所有密室内的实时对话",
            canSeeClocktowerWhisperRoom(state.copy(selfSeat = null, spectating = false, isStoryteller = true), partition.rooms[0]),
        )

        val bubbles = listOf(
            UIClocktowerBubble("w1", 1, 1, "1号", kind = UIClocktowerBubbleKind.WHISPER, scopeTag = "私聊 1↔2↔3", text = "我们3个核对一下"),
            UIClocktowerBubble("w2", 1, 3, "3号", kind = UIClocktowerBubbleKind.WHISPER, scopeTag = "私聊 1↔2↔3", text = "我加入了"),
            UIClocktowerBubble("w3", 1, 4, "4号", kind = UIClocktowerBubbleKind.WHISPER, scopeTag = "私聊 4↔5", text = "4和5单聊"),
        )
        assertEquals(listOf("w1", "w2"), filterClocktowerRoomWhispers(bubbles, day = 1, room = partition.rooms[0]).map { it.id })
        assertEquals(listOf("w3"), filterClocktowerRoomWhispers(bubbles, day = 1, room = partition.rooms[1]).map { it.id })
    }

    @Test
    fun `对局消息流将并发交错的私聊按密室整合为独立卡片`() {
        val bubbles = listOf(
            UIClocktowerBubble("st", 1, null, null, kind = UIClocktowerBubbleKind.STORYTELLER, scopeTag = "说书人", text = "私聊配对"),
            UIClocktowerBubble("w1a", 1, 1, "1号", kind = UIClocktowerBubbleKind.WHISPER, scopeTag = "私聊 1↔2", text = "我是洗衣妇"),
            UIClocktowerBubble("w2a", 1, 3, "3号", kind = UIClocktowerBubbleKind.WHISPER, scopeTag = "私聊 3↔4", text = "我是共情者"),
            UIClocktowerBubble("w1b", 1, 2, "2号", kind = UIClocktowerBubbleKind.WHISPER, scopeTag = "私聊 1↔2", text = "收到"),
            UIClocktowerBubble("w1c", 1, 1, "1号", kind = UIClocktowerBubbleKind.WHISPER, scopeTag = "私聊 1↔2", text = "第二轮确认"),
            UIClocktowerBubble("w2b", 1, 4, "4号", kind = UIClocktowerBubbleKind.WHISPER, scopeTag = "私聊 3↔4", text = "我信你"),
            UIClocktowerBubble("sp", 1, 1, "1号", kind = UIClocktowerBubbleKind.SPEECH, scopeTag = "广场发言", text = "回广场"),
        )
        val grouped = groupClocktowerTableBubbles(bubbles)
        assertEquals(4, grouped.size)
        assertTrue(grouped[0] is ClocktowerTableFeedItem.Single)
        val g12 = grouped[1] as ClocktowerTableFeedItem.WhisperGroup
        assertEquals("私聊 1↔2", g12.scopeTag)
        assertEquals(listOf("w1a", "w1b", "w1c"), g12.messages.map { it.id })
        val g34 = grouped[2] as ClocktowerTableFeedItem.WhisperGroup
        assertEquals("私聊 3↔4", g34.scopeTag)
        assertEquals(listOf("w2a", "w2b"), g34.messages.map { it.id })
        assertTrue(grouped[3] is ClocktowerTableFeedItem.Single)
    }

    @Test
    fun `选人排序支持按厂商_连通优先_已选优先_按模型_按名称与默认`() {
        val sample = listOf(
            UIClocktowerFriend("f1", "Bob", "医生", "OpenAI · gpt-4o", vendor = "OpenAI", checkState = UIClocktowerApiState.FAILED),
            UIClocktowerFriend("f2", "Alice", "侦探", "DeepSeek · deepseek-chat", vendor = "深度求索", checkState = UIClocktowerApiState.OK),
            UIClocktowerFriend("f3", "Charlie", "牧师", "Anthropic · claude", vendor = "Anthropic", checkState = UIClocktowerApiState.UNCHECKED),
            UIClocktowerFriend("f4", "David", "学者", "DeepSeek · deepseek-reasoner", vendor = "深度求索", checkState = UIClocktowerApiState.OK),
        )

        // 0. 按厂商（默认）：人数多的厂商组在前（深度求索 2 位），同数量按厂商名拼音（Anthropic 在 OpenAI 前）
        assertEquals(
            listOf("f2", "f4", "f3", "f1"),
            sortClocktowerFriends(sample, emptyList(), UIClocktowerFriendSort.VENDOR).map { it.id },
        )

        // 1. 连通优先：OK（Alice, David）-> UNCHECKED（Charlie）-> FAILED（Bob）
        assertEquals(
            listOf("f2", "f4", "f3", "f1"),
            sortClocktowerFriends(sample, emptyList(), UIClocktowerFriendSort.API_STATUS).map { it.id },
        )

        // 2. 已选优先：保持已选顺序（f1, f3），未选按连通优先与名称（f2, f4）
        assertEquals(
            listOf("f1", "f3", "f2", "f4"),
            sortClocktowerFriends(sample, listOf("f1", "f3"), UIClocktowerFriendSort.SELECTED_FIRST).map { it.id },
        )

        // 3. 按模型：Anthropic -> DeepSeek chat -> DeepSeek reasoner -> OpenAI
        assertEquals(
            listOf("f3", "f2", "f4", "f1"),
            sortClocktowerFriends(sample, emptyList(), UIClocktowerFriendSort.MODEL).map { it.id },
        )

        // 4. 按名称：Alice -> Bob -> Charlie -> David
        assertEquals(
            listOf("f2", "f1", "f3", "f4"),
            sortClocktowerFriends(sample, emptyList(), UIClocktowerFriendSort.NAME).map { it.id },
        )

        // 5. 默认：保留原列表顺序
        assertEquals(
            listOf("f1", "f2", "f3", "f4"),
            sortClocktowerFriends(sample, emptyList(), UIClocktowerFriendSort.DEFAULT).map { it.id },
        )
    }

    @Test
    fun `席位状态标记完整涵盖醉酒_保护_诅咒_疯狂_假死与复盘语义`() {
        val liveSeat = UIClocktowerSeat(
            seat = 1,
            name = "酒鬼妹",
            alive = true,
            isHuman = false,
            poisoned = true,
            drunk = true,
            isRedHerring = true,
            isProtected = true,
            isExecutionProtected = true,
            witchCursed = true,
            madRoleLabel = "洗衣妇",
            isEvilConverted = true,
            isGrandmotherChild = true,
            isGoodTwin = true,
            butlerMasterSeat = 4,
            usedAbilityLabel = "已开枪",
            isOnTheBlock = true,
        )
        assertEquals(
            listOf(
                "处决台",
                "中毒",
                "醉酒",
                "天敌干扰",
                "受保护",
                "处决免死",
                "女巫诅咒",
                "疯狂:洗衣妇",
                "转邪",
                "祖母孙子",
                "善良双子",
                "主人:4号",
                "已开枪",
            ),
            liveSeat.statusFlagLabels(isReview = false),
        )

        val pseudoDeadVigorSeat = UIClocktowerSeat(
            seat = 2,
            name = "僵怖哥",
            alive = false,
            isHuman = false,
            drunk = true,
            poisoned = true,
            isPseudoDead = true,
            vigormortisRetained = true,
            ghostVoteAvailable = true,
        )
        assertEquals(
            listOf("假死中", "曾中毒", "曾醉酒", "亡骨留能"),
            pseudoDeadVigorSeat.statusFlagLabels(isReview = true),
        )
    }
}
