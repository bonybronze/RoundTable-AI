package com.core.common.emotion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmotionDetectorTest {

    @Test
    fun `空文本回落到平静`() {
        assertEquals(Emotion.NEUTRAL, EmotionDetector.detect(null))
        assertEquals(Emotion.NEUTRAL, EmotionDetector.detect(""))
        assertEquals(Emotion.NEUTRAL, EmotionDetector.detect("   "))
    }

    @Test
    fun `普通陈述不硬套情绪`() {
        // 没有情绪词的正常回答，不该被判成任何一种表情
        assertEquals(Emotion.NEUTRAL, EmotionDetector.detect("今天北京多云转晴，气温 12 到 20 度。"))
        assertEquals(Emotion.NEUTRAL, EmotionDetector.detect("这个函数接收两个参数并返回字符串。"))
    }

    @Test
    fun `笑眼能识别出开心`() {
        assertEquals(Emotion.HAPPY, EmotionDetector.detect("哈哈哈，太好笑了"))
        assertEquals(Emotion.HAPPY, EmotionDetector.detect("太好了，终于跑通了！"))
        assertEquals(Emotion.HAPPY, EmotionDetector.detect("喜欢你陪我聊天"))
    }

    @Test
    fun `专注好奇困倦自豪有独立表情状态`() {
        assertEquals(Emotion.FOCUSED, EmotionDetector.detect("我先认真分析一下这个问题"))
        assertEquals(Emotion.CURIOUS, EmotionDetector.detect("真有意思，我很好奇"))
        assertEquals(Emotion.SLEEPY, EmotionDetector.detect("我有点困了，想睡觉"))
        assertEquals(Emotion.PROUD, EmotionDetector.detect("这次做得漂亮，我真为你骄傲"))
    }

    @Test
    fun `否定式不会被肯定式抢走`() {
        // 「不开心」里含有「开心」，如果只按词面匹配会判成 HAPPY
        assertEquals(Emotion.SAD, EmotionDetector.detect("我今天有点不开心"))
        assertEquals(Emotion.SAD, EmotionDetector.detect("一点都不高兴"))
    }

    @Test
    fun `照れ参数对应的害羞能被识别`() {
        assertEquals(Emotion.SHY, EmotionDetector.detect("才不是呢，别说了"))
        assertEquals(Emotion.SHY, EmotionDetector.detect("哪有，我害羞了"))
    }

    @Test
    fun `生气与难过分开`() {
        assertEquals(Emotion.ANGRY, EmotionDetector.detect("哼，你太过分了"))
        assertEquals(Emotion.SAD, EmotionDetector.detect("对不起，是我搞砸了，好遗憾"))
    }

    @Test
    fun `惊讶不会盖过明确的开心`() {
        // 「哇」是惊讶，但「太好了」权重更高，整体应判成开心
        assertEquals(Emotion.HAPPY, EmotionDetector.detect("哇，太好了"))
    }

    @Test
    fun `emoji 也能驱动表情`() {
        assertEquals(Emotion.HAPPY, EmotionDetector.detect("好耶 😆"))
        assertEquals(Emotion.SAD, EmotionDetector.detect("呜呜 😭"))
    }

    @Test
    fun `重复同一个词不会把分数拉爆`() {
        // 同一条规则最多计 MAX_HITS_PER_RULE 次；
        // 这里验证它仍然稳定判成 ANGRY，而不是溢出成别的
        val many = "讨厌".repeat(50)
        assertEquals(Emotion.ANGRY, EmotionDetector.detect(many))
    }

    @Test
    fun `emotion fromKey 容错`() {
        assertEquals(Emotion.HAPPY, Emotion.fromKey("happy"))
        assertEquals(Emotion.HAPPY, Emotion.fromKey("HAPPY"))
        assertEquals(Emotion.HAPPY, Emotion.fromKey("  happy  "))
        assertNull(Emotion.fromKey("nope"))
        assertNull(Emotion.fromKey(""))
        assertNull(Emotion.fromKey(null))
    }

    @Test
    fun `每个 key 都能反查回自己`() {
        for (e in Emotion.entries) {
            assertEquals(e, Emotion.fromKey(e.key))
        }
    }

    @Test
    fun `俏皮动作和音符也能触发开心表情`() {
        assertEquals(Emotion.HAPPY, EmotionDetector.detect("♪ 甩甩鲸尾，转个圈 ♪"))
        assertEquals(Emotion.ANGRY, EmotionDetector.detect("嗷——本鲸真的炸毛啦！发怒！"))
        assertEquals(Emotion.CONFUSED, EmotionDetector.detect("咦？🤔怎么又考我啦"))
    }

    @Test
    fun `情绪没变时不重播表情`() {
        assertFalse(EmotionDetector.changed(Emotion.HAPPY, Emotion.HAPPY))
        assertTrue(EmotionDetector.changed(Emotion.HAPPY, Emotion.SAD))
        // 首次（没有上一个表情）要播
        assertTrue(EmotionDetector.changed(null, Emotion.NEUTRAL))
    }
}
