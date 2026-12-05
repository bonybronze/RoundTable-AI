package com.ui.werewolf

// 思考浮动框：挂在头像附近的漫画式对白框（固定尺寸 + 斜向尖角）。

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import com.ui.common.table.UITableThinkingBubble
import com.ui.common.table.UITableThinkingTail
import com.ui.common.table.UITableTokenUsage
import com.ui.werewolf.data.UITokenUsage

internal object ThinkingTail {
    fun lines(reasoning: String): List<String> = UITableThinkingTail.lines(reasoning)
}

@Composable
internal fun ThinkingBubble(
    reasoning: String,
    anchor: Offset,
    night: Boolean,
    seat: Int = 0,
    speechStarted: Boolean = false,
    startedAtMs: Long = 0L,
    limitSeconds: Int = 0,
    onHide: (() -> Unit)? = null,
    usage: UITokenUsage? = null,
) {
    UITableThinkingBubble(
        reasoning = reasoning,
        anchor = anchor,
        night = night,
        seat = seat,
        speechStarted = speechStarted,
        startedAtMs = startedAtMs,
        limitSeconds = limitSeconds,
        onHide = onHide,
        usage = usage?.let { UITableTokenUsage(input = it.input, output = it.output, estimated = it.estimated) },
    )
}
