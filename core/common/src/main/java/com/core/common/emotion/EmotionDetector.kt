package com.core.common.emotion

/**
 * 从一段回复文本里推断情绪。
 *
 * 为什么用本地词表而不是让模型直接返回：
 * 1. 不用改 prompt。让模型在正文里带情绪标签，等于要求它同时服从「别输出多余东西」，
 *    而各家模型的服从度不一样，很容易把标签漏进气泡里。
 * 2. 零成本、零延迟、零失败。分类模型走一次网络，回复就要多等一个来回，
 *    还可能失败；词表是纯本地计算。
 * 3. 可测。词表的行为是确定的，能写单测锁住；模型的输出不能。
 *
 * 代价是准确率有限 —— 所以它只用来驱动表情，判断错了顶多表情不对，
 * 不会影响对话内容本身。这个代价可以接受。
 */
object EmotionDetector {

    /**
     * 一条匹配规则。
     *
     * [weight] 是这条词的情绪浓度：明确的表情词给高权重，
     * 「？」这种到处都是的弱信号给低权重，免得一句普通提问就被判成疑惑。
     */
    private class Rule(val pattern: Regex, val emotion: Emotion, val weight: Int)

    /**
     * 否定式要先于肯定式命中。
     *
     * 中文没有空格，「不开心」里同时含有「开心」，两条规则都会计分。
     * 所以否定式给更高权重，让「不开心」最终判成难过而不是开心。
     */
    private val RULES: List<Rule> = listOf(
        // ---- More specific conversational states ----
        Rule(Regex("专注|集中注意|仔细看|认真分析|全神贯注|正在研究"), Emotion.FOCUSED, 4),
        Rule(Regex("好奇|想知道|真有意思|有趣|探个究竟"), Emotion.CURIOUS, 3),
        Rule(Regex("自豪|骄傲|做得漂亮|真为你高兴"), Emotion.PROUD, 4),
        Rule(Regex("困了|困倦|打哈欠|好困|睡意|想睡觉"), Emotion.SLEEPY, 4),

        // ---- 否定式优先 ----
        Rule(Regex("不开心|不高兴|不快乐|没意思|好无聊"), Emotion.SAD, 4),
        Rule(Regex("不错|挺好|还好|还行"), Emotion.HAPPY, 2),

        // ---- 开心 ----
        Rule(Regex("哈哈|嘿嘿|嘻嘻|哈哈哈"), Emotion.HAPPY, 3),
        Rule(Regex("开心|高兴|快乐|太好了|好耶|棒|厉害|真棒|转个圈|摇呀摇|甩甩"), Emotion.HAPPY, 2),
        Rule(Regex("喜欢|爱了|想你了|抱抱|摸摸"), Emotion.HAPPY, 2),
        Rule(Regex("[😄😊🙂😆🥰😍❤️💕✨🥳💃♪]"), Emotion.HAPPY, 2),

        // ---- 难过 ----
        Rule(Regex("难过|伤心|失落|委屈|呜呜|想哭|忍住不哭"), Emotion.SAD, 4),
        Rule(Regex("对不起|抱歉|遗憾|可惜|唉"), Emotion.SAD, 2),
        Rule(Regex("[😢😭🥺💧]"), Emotion.SAD, 3),

        // ---- 生气 ----
        Rule(Regex("生气|愤怒|发怒|炸毛|气死|讨厌|烦死|别烦我"), Emotion.ANGRY, 4),
        Rule(Regex("哼|滚|过分|太坏了"), Emotion.ANGRY, 2),
        Rule(Regex("[😠😡💢]"), Emotion.ANGRY, 3),

        // ---- 惊讶 ----
        // 「哇」权重压低：它常和好消息一起出现（「哇，太好了」），
        // 权重给高了会把明确的开心抢成惊讶。
        Rule(Regex("哇"), Emotion.SURPRISED, 2),
        Rule(Regex("天啊|天哪|竟然|居然|没想到|真的假的"), Emotion.SURPRISED, 3),
        Rule(Regex("😮|😲|😯|!{2,}|！{2,}"), Emotion.SURPRISED, 2),

        // ---- 疑惑 ----
        Rule(Regex("疑惑|不懂|没听懂|什么意思|奇怪|咦|🤔"), Emotion.CONFUSED, 2),
        Rule(Regex("嗯？|诶？|\\?|？"), Emotion.CONFUSED, 1),

        // ---- 害羞 ----
        // ParamTere 是模型里专门的「照れ」参数，这一类命中后表现最明显
        Rule(Regex("害羞|脸红|别说了|不好意思|哪有"), Emotion.SHY, 4),
        Rule(Regex("才不是|才没有|讨厌啦"), Emotion.SHY, 3),
        Rule(Regex("[😳😊🙈]"), Emotion.SHY, 2),

        // ---- 为难 ----
        Rule(Regex("为难|有点难|没办法|头疼|麻烦|说不准"), Emotion.TROUBLED, 3),
        Rule(Regex("这个嘛|让我想想|不太确定"), Emotion.TROUBLED, 1),
        Rule(Regex("……|…"), Emotion.TROUBLED, 1)
    )

    /** 同一条规则在一段话里最多计几次。防止一个词重复出现就把分数拉爆。 */
    private const val MAX_HITS_PER_RULE = 2

    /**
     * 推断情绪。识别不出来时返回 [Emotion.NEUTRAL]，不返回 null ——
     * 调用方永远需要一个表情，让它们各自兜底会写散。
     */
    fun detect(text: String?): Emotion {
        if (text.isNullOrBlank()) return Emotion.NEUTRAL

        var best: Emotion = Emotion.NEUTRAL
        var bestScore = 0
        // 按情感归并计分
        val scores = LinkedHashMap<Emotion, Int>()

        for (rule in RULES) {
            val hits = rule.pattern.findAll(text).take(MAX_HITS_PER_RULE).count()
            if (hits == 0) continue
            scores[rule.emotion] = (scores[rule.emotion] ?: 0) + hits * rule.weight
        }

        for ((emotion, score) in scores) {
            // 严格大于：分数相同时保留先出现的规则，
            // 而规则表里否定式排在前面，正好保证「不开心」判成难过
            if (score > bestScore) {
                best = emotion
                bestScore = score
            }
        }
        return best
    }

    /**
     * 连续对话里是否该换个表情。
     *
     * 情绪没变就不必重播表情动画 —— 每句都重播会让形象一直在抖。
     */
    fun changed(previous: Emotion?, next: Emotion): Boolean = previous != next
}
