package com.ui.agent.live2d

import com.ui.agent.Live2DAction

/** 从 AI 正在说的内容选择一个肢体情境，不影响回复正文。 */
object Live2DActionDetector {
    fun detect(text: String?, speaking: Boolean): Live2DAction {
        if (text.isNullOrBlank()) return if (speaking) Live2DAction.SPEAKING else Live2DAction.IDLE
        return when {
            GREETING.containsMatchIn(text) -> Live2DAction.GREETING
            CELEBRATING.containsMatchIn(text) -> Live2DAction.CELEBRATING
            COMFORTING.containsMatchIn(text) -> Live2DAction.COMFORTING
            EXPLAINING.containsMatchIn(text) -> Live2DAction.EXPLAINING
            WORKING.containsMatchIn(text) -> Live2DAction.WORKING
            speaking -> Live2DAction.SPEAKING
            else -> Live2DAction.IDLE
        }
    }

    private val GREETING = Regex("你好|嗨|早安|晚安|哈喽|早上好|晚上好|欢迎回来|好久不见|再见|拜拜")
    private val CELEBRATING = Regex("恭喜|太棒了|成功了|做到了|好耶|庆祝|值得开心|转个圈|跳舞|甩甩|摇呀摇|太好啦|撒花|💃|🥳")
    private val COMFORTING = Regex("别难过|别担心|我陪着你|抱抱|辛苦了|会好起来|没关系|乖|慢慢来|放心")
    private val EXPLAINING = Regex("首先|具体来说|原因是|步骤如下|简单来说|总结一下|举个例子")
    private val WORKING = Regex("我来查一下|我来分析|我来处理|正在检索|让我核对|我先确认")
}
