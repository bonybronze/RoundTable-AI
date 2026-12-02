package com.ui.agent.live2d

import com.core.common.emotion.Emotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Live2DEmotionMapTest {

    @Test
    fun `每种情绪都有对应表情`() {
        // Emotion 以后加新值而忘了补映射时，这里会失败
        for (e in Emotion.entries) {
            val expr = Live2DEmotionMap.expressionOf(e)
            assertTrue("${e.label} 没映射到表情", expr in Live2DEmotionMap.SUPPORTED)
        }
    }

    @Test
    fun `表情不重复`() {
        // 两种情绪映射到同一个表情，说明映射表抄错了
        val values = Emotion.entries.map { Live2DEmotionMap.expressionOf(it) }
        assertEquals("表情有重复：$values", Emotion.entries.size, values.toSet().size)
    }

    @Test
    fun `关键情绪映射符合表情文件的参数含义`() {
        // 这几条是解开 exp3 文件确认过的，不能随手改：
        // F05 的 EyeSmile=1 是笑眼，F07 的 ParamTere=1 是「照れ」（害羞）
        assertEquals("F05", Live2DEmotionMap.expressionOf(Emotion.HAPPY))
        assertEquals("F07", Live2DEmotionMap.expressionOf(Emotion.SHY))
        assertEquals("F03", Live2DEmotionMap.expressionOf(Emotion.ANGRY))
        assertEquals("F04", Live2DEmotionMap.expressionOf(Emotion.SAD))
        assertEquals("F02", Live2DEmotionMap.expressionOf(Emotion.SURPRISED))
        assertEquals("F06", Live2DEmotionMap.expressionOf(Emotion.CONFUSED))
        assertEquals("F08", Live2DEmotionMap.expressionOf(Emotion.TROUBLED))
        assertEquals("F01", Live2DEmotionMap.expressionOf(Emotion.NEUTRAL))
    }

    @Test
    fun `表情名都是模型里真实存在的`() {
        // F01~F08 use authored expression files; F09~F12 are procedural fish-friendly profiles.
        val valid = (1..12).map { "F%02d".format(it) }.toSet()
        assertEquals(valid, Live2DEmotionMap.SUPPORTED)
    }
}
