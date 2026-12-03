package com.ui.agent.live2d

import com.core.common.emotion.Emotion

/**
 * 情绪 → Live2D 表情文件的映射。
 *
 * 为什么映射放在这里而不是 [Emotion] 里：
 * `F01`…`F08` 是 Haru 这个模型的编号，换模型就全变了。
 * 语义层不该知道具体模型长什么样。
 *
 * 这些编号不是猜的 —— 是解开 `.exp3.json` 读参数推断出来的：
 * - F01 嘴角 +0.27         → 平静（只把嘴形掰正一点）
 * - F02 眉毛下压 + 张嘴     → 惊讶
 * - F03 嘴角 -2 + 皱眉      → 生气
 * - F04 眯眼 + 嘴角 -1.76   → 难过
 * - F05 EyeSmile=1 + 闭眼   → 开心（笑眼，最典型）
 * - F06 眼睛放大 2 倍       → 疑惑
 * - F07 ParamTere=1        → 害羞（ParamTere 就是日语「照れ」）
 * - F08 眉头下压 + 嘴角 -1.76 → 为难
 */
object Live2DEmotionMap {

    /** Haru 的内置表情名，和 Haru.model3.json 里的 Expressions 一一对应。 */
    private val EXPRESSION_OF: Map<Emotion, String> = mapOf(
        Emotion.NEUTRAL to "F01",
        Emotion.SURPRISED to "F02",
        Emotion.ANGRY to "F03",
        Emotion.SAD to "F04",
        Emotion.HAPPY to "F05",
        Emotion.CONFUSED to "F06",
        Emotion.SHY to "F07",
        Emotion.TROUBLED to "F08",
        Emotion.FOCUSED to "F09",
        Emotion.CURIOUS to "F10",
        Emotion.SLEEPY to "F11",
        Emotion.PROUD to "F12"
    )

    /** 模型支持的全部表情名，用于启动时自检。 */
    val SUPPORTED: Set<String> = EXPRESSION_OF.values.toSet()

    /**
     * 取情绪对应的表情名。
     *
     * 查不到时返回平静，而不是 null —— 立绘总要有一张脸，
     * 让调用方各自兜底会写散。
     */
    fun expressionOf(emotion: Emotion): String = EXPRESSION_OF[emotion] ?: "F01"
}
