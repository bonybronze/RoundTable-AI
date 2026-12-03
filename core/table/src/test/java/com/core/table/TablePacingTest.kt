package com.core.table

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TablePacingTest {

    @Test
    fun `连续超时达到阈值才自动关闭思考，中间成功一次则清零连胜计数`() {
        val pacing = TablePacing(disableAfterConsecutiveTimeouts = 2)
        assertFalse(pacing.recordTimeout(seat = 3, elapsedMs = 60_000L, kind = TurnKind.DECISION, hidden = false))
        assertTrue(pacing.thinkingAllowed(3, roleDefault = true))

        // 中途成功一次，连续计数清零
        pacing.record(seat = 3, elapsedMs = 1_200L, kind = TurnKind.DECISION, timedOut = false, hidden = false)
        assertFalse(pacing.recordTimeout(seat = 3, elapsedMs = 60_000L, kind = TurnKind.DECISION, hidden = false))
        assertTrue(pacing.thinkingAllowed(3, roleDefault = true))

        // 连续第二次超时，触发自动关闭
        assertTrue(pacing.recordTimeout(seat = 3, elapsedMs = 60_000L, kind = TurnKind.DECISION, hidden = false))
        assertFalse(pacing.thinkingAllowed(3, roleDefault = true))
        assertEquals(setOf(3), pacing.publicThinkingOff.value)
    }

    @Test
    fun `隐藏时段超时不泄露到公开思考关闭名单和白天耗时账本`() {
        val pacing = TablePacing(disableAfterConsecutiveTimeouts = 1)
        assertTrue(pacing.recordTimeout(seat = 5, elapsedMs = 45_000L, kind = TurnKind.DECISION, hidden = true))
        assertFalse(pacing.thinkingAllowed(5, roleDefault = true))
        assertEquals(emptySet<Int>(), pacing.publicThinkingOff.value)
        assertEquals(setOf(5), pacing.hiddenThinkingOff.value)
        assertEquals(setOf(5), pacing.allThinkingOff)

        val timing = pacing.timings.value.getValue(5)
        assertEquals(1, timing.turns)
        assertEquals(1, timing.timeouts)
        assertEquals(0, timing.dayTurns)
        assertEquals(0, timing.dayTimeouts)
    }
}
