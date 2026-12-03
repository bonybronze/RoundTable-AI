package com.core.table

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TableLiveAndVisibilityTest {

    @Test
    fun `思考气泡锁保证同一时刻只有一个座位占用且能正确让位`() = runBlocking {
        val coordinator = ThinkingBubbleCoordinator()
        assertTrue(coordinator.claim(1))
        assertTrue(coordinator.claim(1))
        assertFalse(coordinator.claim(2))
        assertFalse(coordinator.isIdle())

        var cleared = 0
        coordinator.clearAndRelease(seat = 2, holdsBubble = false) { cleared++ }
        assertEquals(0, cleared)
        assertFalse(coordinator.isIdle())

        coordinator.clearAndRelease(seat = 1, holdsBubble = true) { cleared++ }
        assertEquals(1, cleared)
        assertTrue(coordinator.isIdle())
        assertTrue(coordinator.claim(2))
    }

    @Test
    fun `windowedAsync 支持慢车道分流与催一下上下文锚点`() = runBlocking {
        val ticks = mutableListOf<Triple<Int, Int, List<Int>>>()
        val results = windowedAsync(
            items = listOf(1, 2, 3, 4),
            window = 2,
            slowLane = 4,
            nudgeEpoch = 7L,
            onTick = { done, total, pending -> ticks += Triple(done, total, pending) },
        ) { seat ->
            if (seat == 4) delay(20) else delay(5)
            val anchor = currentCoroutineContext()[NudgeBatchAnchor]?.epoch
            seat to anchor
        }
        assertEquals(listOf(1 to 7L, 2 to 7L, 3 to 7L, 4 to 7L), results)
        assertEquals(0, ticks.first().first)
        assertEquals(4, ticks.last().first)
        assertTrue(ticks.last().third.isEmpty())
    }

    @Test
    fun `消息可见性精确隔离公聊、私聊参与者与单人私信`() {
        assertTrue(TableVisibility.Public.visibleTo(1))
        assertTrue(TableVisibility.Public.isPublic)

        val whisper = TableVisibility.Participants(setOf(2, 5))
        assertFalse(whisper.isPublic)
        assertTrue(whisper.visibleTo(2))
        assertTrue(whisper.visibleTo(5))
        assertFalse(whisper.visibleTo(3))

        val pm = TableVisibility.Private(4)
        assertFalse(pm.isPublic)
        assertTrue(pm.visibleTo(4))
        assertFalse(pm.visibleTo(2))
    }

    @Test
    fun `TableTokenUsage 正确累加并保留估算标记`() {
        val a = TableTokenUsage(input = 100, output = 40, estimated = false)
        val b = TableTokenUsage(input = 50, output = 20, estimated = true)
        val sum = a + b
        assertEquals(150, sum.input)
        assertEquals(60, sum.output)
        assertEquals(210, sum.total)
        assertTrue(sum.estimated)
    }
}
