package com.ui.agent.live2d

import com.ui.agent.Live2DAction
import org.junit.Assert.assertEquals
import org.junit.Test

class Live2DActionDetectorTest {
    @Test
    fun `work language triggers focused work pose`() {
        assertEquals(Live2DAction.WORKING, Live2DActionDetector.detect("我来查一下资料", speaking = false))
        assertEquals(Live2DAction.WORKING, Live2DActionDetector.detect("让我核对一下", speaking = true))
    }

    @Test
    fun `existing conversation actions retain precedence`() {
        assertEquals(Live2DAction.GREETING, Live2DActionDetector.detect("你好，我来分析一下", speaking = true))
        assertEquals(Live2DAction.SPEAKING, Live2DActionDetector.detect("普通回复", speaking = true))
    }
}
