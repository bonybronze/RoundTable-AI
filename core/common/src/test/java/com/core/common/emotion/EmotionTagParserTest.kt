package com.core.common.emotion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmotionTagParserTest {

    @Test
    fun `parses leading english, code, mood prefix and chinese tags cleanly`() {
        val a = EmotionTagParser.parse("[happy] 今天终于跑通了！")
        assertEquals(Emotion.HAPPY, a.emotion)
        assertEquals("今天终于跑通了！", a.visibleText)
        assertFalse(a.pendingLeadingTag)

        val b = EmotionTagParser.parse("  [mood:focused]\n先梳理一下日志。")
        assertEquals(Emotion.FOCUSED, b.emotion)
        assertEquals("先梳理一下日志。", b.visibleText)

        val c = EmotionTagParser.parse("【F12】交给我处理吧。")
        assertEquals(Emotion.PROUD, c.emotion)
        assertEquals("交给我处理吧。", c.visibleText)

        val d = EmotionTagParser.parse("[自豪] 这次真不错。")
        assertEquals(Emotion.PROUD, d.emotion)
        assertEquals("这次真不错。", d.visibleText)
    }

    @Test
    fun `buffers partial leading tag while streaming without flashing brackets`() {
        val partial = EmotionTagParser.parse("[foc", isStreaming = true)
        assertTrue(partial.pendingLeadingTag)
        assertEquals("", partial.visibleText)
        assertNull(partial.emotion)

        val completed = EmotionTagParser.parse("[focused] 正在核对", isStreaming = true)
        assertFalse(completed.pendingLeadingTag)
        assertEquals(Emotion.FOCUSED, completed.emotion)
        assertEquals("正在核对", completed.visibleText)
    }

    @Test
    fun `preserves werewolf action markers and markdown links untouched`() {
        val explode = EmotionTagParser.parse("[自爆] 今天我带走 3 号！")
        assertNull(explode.emotion)
        assertEquals("[自爆] 今天我带走 3 号！", explode.visibleText)

        val combined = EmotionTagParser.parse("[angry] [自爆带走 3号] 不忍了！")
        assertEquals(Emotion.ANGRY, combined.emotion)
        assertEquals("[自爆带走 3号] 不忍了！", combined.visibleText)

        val markdown = EmotionTagParser.parse("[happy](https://example.com) 点击看看")
        assertNull(markdown.emotion)
        assertEquals("[happy](https://example.com) 点击看看", markdown.visibleText)
    }

    @Test
    fun `strips inline or trailing emotion tags`() {
        val trailing = EmotionTagParser.parse("先按这个方案试试看。[curious]")
        assertEquals(Emotion.CURIOUS, trailing.emotion)
        assertEquals("先按这个方案试试看。", trailing.visibleText)
    }
}
