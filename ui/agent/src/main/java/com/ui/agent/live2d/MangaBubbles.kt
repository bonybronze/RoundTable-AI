package com.ui.agent.live2d

import androidx.compose.runtime.Composable
import com.ui.agent.Live2DHeadAnchor

/** 聊天页漫画风双气泡转发自 `ui:common`，与狼人杀皮套舞台共用同一套渲染逻辑。 */
@Composable
fun MangaSideBubbles(
    stageWidthPx: Int,
    stageHeightPx: Int,
    headAnchor: Live2DHeadAnchor,
    isActivelyThinking: Boolean,
    showThoughtItem: Boolean,
    thoughtSnippet: String,
    hasExpandableThought: Boolean,
    replyContent: String,
    isStreamingReply: Boolean,
    onExpandThought: () -> Unit,
    onDismissThoughtRecall: () -> Unit,
) {
    com.ui.common.live2d.MangaSideBubbles(
        stageWidthPx = stageWidthPx,
        stageHeightPx = stageHeightPx,
        headAnchor = headAnchor,
        isActivelyThinking = isActivelyThinking,
        showThoughtItem = showThoughtItem,
        thoughtSnippet = thoughtSnippet,
        hasExpandableThought = hasExpandableThought,
        replyContent = replyContent,
        isStreamingReply = isStreamingReply,
        onExpandThought = onExpandThought,
        onDismissThoughtRecall = onDismissThoughtRecall,
    )
}
