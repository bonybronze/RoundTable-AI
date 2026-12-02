package com.core.common.emotion

/**
 * 对话情绪，用来驱动虚拟形象的表现。
 *
 * 刻意只保留少数几种：表情差分做得再多，用户也分辨不出「惆怅」和「失落」的区别，
 * 反而会显得形象在乱切表情。基础八种对应模型表情文件，额外状态由播放器用参数合成。
 *
 * 注意这里只有语义，不含任何模型资源名 —— `F01` 这类编号属于具体模型，
 * 换一个模型编号就变了，映射放在渲染层。
 */
enum class Emotion(
    /** 稳定标识：写日志、传 JS、将来存库都用它。 */
    val key: String,
    /** 中文名，用于调试和测试断言的报错信息。 */
    val label: String
) {
    NEUTRAL("neutral", "平静"),
    HAPPY("happy", "开心"),
    SAD("sad", "难过"),
    ANGRY("angry", "生气"),
    SURPRISED("surprised", "惊讶"),
    CONFUSED("confused", "疑惑"),
    SHY("shy", "害羞"),
    TROUBLED("troubled", "为难"),
    FOCUSED("focused", "专注"),
    CURIOUS("curious", "好奇"),
    SLEEPY("sleepy", "困倦"),
    PROUD("proud", "自豪");

    companion object {
        /**
         * 按 [key] 反查。大小写不敏感，允许两边有空白 ——
         * 这个值可能来自模型输出或 JS 回调，脏数据是常态。
         */
        fun fromKey(key: String?): Emotion? {
            val k = key?.trim()?.lowercase() ?: return null
            if (k.isEmpty()) return null
            return entries.firstOrNull { it.key == k }
        }
    }
}
