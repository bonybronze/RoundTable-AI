package com.core.table

/**
 * 流式输出退化 / 死循环检测工具。
 *
 * 识别单字连续刷屏、短语多轮循环以及长段思维链原地打转，并在首次重复起点处截断，
 * 既能立即打断卡死流，又能保留退化前的有效内容。
 */
object SpeechDegeneration {
    private const val SINGLE_RUN = 14
    private const val LAUGH_RUN = 24
    private const val CYCLE_MIN = 2
    private const val CYCLE_MAX = 8
    private const val CYCLE_MIN_TIMES = 10
    private const val CYCLE_MIN_CHARS = 40

    private val LAUGH_CHARS = setOf(
        '哈', '呵', '嘿', '嘻', '啊', '哦', '噢', '嗯', '呀', '啦',
        '喽', '呜', '哇', '哒', '嘛', '呢', '吧', '咦', '唉', '哎',
    )

    fun cutIndex(text: String): Int? = cutIndex(text as CharSequence)

    fun cutIndex(text: StringBuilder): Int? = cutIndex(text as CharSequence)

    private fun cutIndex(text: CharSequence): Int? {
        if (text.length < SINGLE_RUN) return null
        val single = singleRunCut(text)
        val cycle = cycleCut(text)
        return when {
            single == null -> cycle
            cycle == null -> single
            else -> minOf(single, cycle)
        }
    }

    fun cut(text: String): String {
        val index = cutIndex(text) ?: return text
        return text.substring(0, index).trimEnd()
    }

    private fun singleRunCut(text: CharSequence): Int? {
        var runStart = -1
        var runChar: Char? = null
        var runLength = 0
        for (i in text.indices) {
            val ch = text[i]
            if (ch == '\n' || ch == '\r' || ch == ' ' || ch == '\t') continue
            if (ch == runChar) {
                runLength++
            } else {
                if (runChar != null && runLength >= thresholdOf(runChar)) return runStart
                runStart = i
                runChar = ch
                runLength = 1
            }
        }
        if (runChar != null && runLength >= thresholdOf(runChar)) return runStart
        return null
    }

    private fun thresholdOf(ch: Char) = if (ch in LAUGH_CHARS) LAUGH_RUN else SINGLE_RUN

    private fun cycleCut(text: CharSequence): Int? {
        var earliest: Int? = null
        for (period in CYCLE_MIN..CYCLE_MAX) {
            if (text.length < period * CYCLE_MIN_TIMES) continue
            val unit = text.substring(text.length - period)
            if (unit.all { it.isWhitespace() || it in PUNCTUATION }) continue
            var times = 1
            var start = text.length - period
            while (start - period >= 0 && text.substring(start - period, start) == unit) {
                times++
                start -= period
            }
            if (times >= CYCLE_MIN_TIMES && text.length - start >= CYCLE_MIN_CHARS) {
                if (earliest == null || start < earliest) earliest = start
            }
        }
        return earliest
    }

    fun cutReasoningIndex(text: String): Int? = cutReasoningIndex(text as CharSequence)

    fun cutReasoningIndex(text: StringBuilder): Int? = cutReasoningIndex(text as CharSequence)

    private fun cutReasoningIndex(text: CharSequence): Int? {
        val basic = cutIndex(text)
        val longLoop = longCycleCut(text)
        return when {
            basic == null -> longLoop
            longLoop == null -> basic
            else -> minOf(basic, longLoop)
        }
    }

    private fun longCycleCut(text: CharSequence): Int? {
        val len = text.length
        if (len < LONG_CYCLE_MIN * LONG_CYCLE_SHORT_TIMES) return null
        val maxPeriod = minOf(LONG_CYCLE_MAX, len / LONG_CYCLE_TIMES)
        for (period in LONG_CYCLE_MIN..maxPeriod) {
            val needTimes = if (period < LONG_CYCLE_LONG_THRESHOLD) LONG_CYCLE_SHORT_TIMES else LONG_CYCLE_TIMES
            if (len < period * needTimes) continue
            val tailChar = text[len - 1]
            if (text[len - 1 - period] != tailChar || text[len - 1 - period * 2] != tailChar) continue
            val unitStart = len - period
            if (isAllTrivial(text, unitStart, len)) continue
            var times = 1
            var start = unitStart
            while (start - period >= 0 && regionEquals(text, start - period, unitStart, period)) {
                times++
                start -= period
            }
            if (times >= needTimes) {
                return start + period
            }
        }
        return null
    }

    private fun isAllTrivial(text: CharSequence, from: Int, to: Int): Boolean {
        for (i in from until to) {
            val ch = text[i]
            if (!ch.isWhitespace() && ch !in PUNCTUATION) return false
        }
        return true
    }

    private fun regionEquals(text: CharSequence, a: Int, b: Int, len: Int): Boolean {
        for (i in 0 until len) {
            if (text[a + i] != text[b + i]) return false
        }
        return true
    }

    private val PUNCTUATION = setOf(
        '。', '，', '、', '；', '：', '？', '！', '…', '·', '—', '-', '.', ',', ';', ':', '?', '!',
        '（', '）', '【', '】', '「', '」', '《', '》', '(', ')', '[', ']', '{', '}',
    )

    private const val LONG_CYCLE_MIN = 12
    private const val LONG_CYCLE_MAX = 200
    private const val LONG_CYCLE_LONG_THRESHOLD = 24
    private const val LONG_CYCLE_SHORT_TIMES = 4
    private const val LONG_CYCLE_TIMES = 3
}
