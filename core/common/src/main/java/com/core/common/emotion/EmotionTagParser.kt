package com.core.common.emotion

/**
 * 解析并剥离模型在回复中输出的方括号表情/情绪标签（例如 `[happy]`、`[focused]`、`[F05]`）。
 *
 * 设计目标：
 * 1. 流式阶段（[isStreaming] = true）对开头尚未闭合的 `[hap` 临时缓冲，不让半截标签闪进气泡；
 * 2. 合法标签会被剥离并解析为 [Emotion]，确保最终进气泡、历史记录和 TTS 的全是干净正文；
 * 3. 与狼人杀特殊行动标签（如 `[自爆]`、`[决斗 3号]`）以及 Markdown 链接 `[文字](url)` 互不冲突。
 */
data class ParsedEmotionText(
    val emotion: Emotion?,
    val visibleText: String,
    val pendingLeadingTag: Boolean = false,
)

object EmotionTagParser {

    const val PROMPT_INSTRUCTION: String =
        "【表情控制规则】\n" +
            "每次回复正文的**最开头**，先输出唯一一个英文方括号情绪标签再紧接正文（不要解释标签，不要额外换行）：\n" +
            "可选标签：[neutral] [happy] [sad] [angry] [surprised] [confused] [shy] [troubled] [focused] [curious] [sleepy] [proud]。\n" +
            "示例：[happy] 今天终于跑通啦！"

    const val WEREWOLF_PROMPT_INSTRUCTION: String =
        "【表情标签规则】\n" +
            "发言正文最开头附带唯一一个方括号情绪标签（紧接着说发言正文；若使用[自爆]/[决斗 N号]等行动前缀则放在情绪标签之前）：\n" +
            "可选标签：[neutral]平静、[happy]开心、[sad]遗憾、[angry]质问/怒、[surprised]惊讶、[confused]疑惑、[shy]局促、[troubled]纠结、[focused]专注盘逻辑、[curious]试探/好奇、[sleepy]困倦、[proud]自信/稳重。\n" +
            "示例：[focused] 先盘一下 2 号和 4 号的对话逻辑。"

    private const val MAX_STREAMING_PREFIX_CHARS = 24

    private val CODE_MAP: Map<String, Emotion> = mapOf(
        "f01" to Emotion.NEUTRAL,
        "f02" to Emotion.SURPRISED,
        "f03" to Emotion.ANGRY,
        "f04" to Emotion.SAD,
        "f05" to Emotion.HAPPY,
        "f06" to Emotion.CONFUSED,
        "f07" to Emotion.SHY,
        "f08" to Emotion.TROUBLED,
        "f09" to Emotion.FOCUSED,
        "f10" to Emotion.CURIOUS,
        "f11" to Emotion.SLEEPY,
        "f12" to Emotion.PROUD,
    )

    private val CN_MAP: Map<String, Emotion> = mapOf(
        "平静" to Emotion.NEUTRAL,
        "正常" to Emotion.NEUTRAL,
        "开心" to Emotion.HAPPY,
        "高兴" to Emotion.HAPPY,
        "难过" to Emotion.SAD,
        "伤心" to Emotion.SAD,
        "遗憾" to Emotion.SAD,
        "生气" to Emotion.ANGRY,
        "愤怒" to Emotion.ANGRY,
        "惊讶" to Emotion.SURPRISED,
        "疑惑" to Emotion.CONFUSED,
        "害羞" to Emotion.SHY,
        "为难" to Emotion.TROUBLED,
        "纠结" to Emotion.TROUBLED,
        "专注" to Emotion.FOCUSED,
        "认真" to Emotion.FOCUSED,
        "冷静" to Emotion.FOCUSED,
        "好奇" to Emotion.CURIOUS,
        "试探" to Emotion.CURIOUS,
        "困倦" to Emotion.SLEEPY,
        "自豪" to Emotion.PROUD,
        "自信" to Emotion.PROUD,
        "骄傲" to Emotion.PROUD,
    )

    private val INLINE_TAG_REGEX = Regex(
        """[\[【]\s*(?:(?:emotion|mood|表情)\s*[:：=]\s*)?([A-Za-z0-9_\u4e00-\u9fa5]{1,14})\s*[\]】](?!\()"""
    )

    fun resolveToken(rawToken: String?): Emotion? {
        val cleaned = rawToken
            ?.trim()
            ?.removePrefix("emotion:")
            ?.removePrefix("mood:")
            ?.removePrefix("表情:")
            ?.removePrefix("表情：")
            ?.trim()
            ?.lowercase()
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        return Emotion.fromKey(cleaned) ?: CODE_MAP[cleaned] ?: CN_MAP[cleaned]
    }

    fun parse(raw: String, isStreaming: Boolean = false): ParsedEmotionText {
        if (raw.isEmpty()) return ParsedEmotionText(emotion = null, visibleText = "")

        var emotion: Emotion? = null
        var cursor = 0
        var pending = false

        // 1. 先解析开头可能存在的 1~多个方括号情绪标签
        while (cursor < raw.length) {
            var pos = cursor
            while (pos < raw.length && raw[pos].isWhitespace()) pos++
            if (pos >= raw.length) break
            val open = raw[pos]
            if (open != '[' && open != '【') break

            val expectedClose = if (open == '[') ']' else '】'
            val searchLimit = (pos + 28).coerceAtMost(raw.length)
            var closeIdx = -1
            var sawNewline = false
            for (i in (pos + 1) until searchLimit) {
                val c = raw[i]
                if (c == '\n' || c == '\r') {
                    sawNewline = true
                    break
                }
                if (c == expectedClose || c == ']' || c == '】') {
                    closeIdx = i
                    break
                }
            }

            if (closeIdx < 0) {
                val tailLen = raw.length - pos
                if (isStreaming && !sawNewline && tailLen <= MAX_STREAMING_PREFIX_CHARS &&
                    looksLikeTagPrefix(raw, pos + 1)
                ) {
                    pending = true
                }
                break
            }

            // 保护 Markdown 链接 [text](url)
            if (closeIdx + 1 < raw.length && raw[closeIdx + 1] == '(') break

            val inner = raw.substring(pos + 1, closeIdx)
            val matched = resolveToken(inner) ?: break
            emotion = matched

            var nextCursor = closeIdx + 1
            while (nextCursor < raw.length && (raw[nextCursor] == ' ' || raw[nextCursor] == '\t')) {
                nextCursor++
            }
            if (nextCursor < raw.length && raw[nextCursor] == '\r') nextCursor++
            if (nextCursor < raw.length && raw[nextCursor] == '\n') nextCursor++
            cursor = nextCursor
        }

        if (pending) {
            return ParsedEmotionText(emotion = emotion, visibleText = "", pendingLeadingTag = true)
        }

        val rest = if (cursor > 0) raw.substring(cursor) else raw
        // 2. 清理正文中偶发重复或尾随的显式情绪标签
        val stripped = stripInlineEmotionTags(rest) { found ->
            if (emotion == null) emotion = found
        }
        return ParsedEmotionText(
            emotion = emotion,
            visibleText = stripped,
            pendingLeadingTag = false,
        )
    }

    private fun looksLikeTagPrefix(text: String, start: Int): Boolean {
        for (i in start until text.length) {
            val c = text[i]
            val ok = c.isLetterOrDigit() || c == ':' || c == '：' || c == '=' ||
                c == '_' || c == ' ' || (c in '\u4e00'..'\u9fa5')
            if (!ok) return false
        }
        return true
    }

    private fun stripInlineEmotionTags(text: String, onFound: (Emotion) -> Unit): String {
        if (!text.contains('[') && !text.contains('【')) return text
        var changed = false
        val out = INLINE_TAG_REGEX.replace(text) { match ->
            val resolved = resolveToken(match.groupValues[1])
            if (resolved != null) {
                onFound(resolved)
                changed = true
                ""
            } else {
                match.value
            }
        }
        if (!changed) return text
        return out
            .replace(Regex(" {2,}"), " ")
            .trimStart(' ', '\t')
            .trimEnd()
    }
}
