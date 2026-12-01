package com.ui.agent.live2d

import com.ui.agent.Live2DHeadAnchor
import kotlin.math.roundToInt

/**
 * 头顶气泡栈的像素布局结果：
 * 气泡底边严格锚定在模型发冠上方，内容增多时整体向上生长、绝不向下遮挡人物头部。
 */
data class HeadBubbleStackPlacement(
    val stackX: Int,
    val stackY: Int,
    val maxHeightPx: Int,
    val anchorBottomY: Int,
    val mediumDotX: Int,
    val mediumDotY: Int,
    val smallDotX: Int,
    val smallDotY: Int
)

/**
 * 计算头顶气泡栈的锚点坐标：
 * - [stackX] 尽量以模型头部水平中心对齐，并留出左右边距 [marginPx]。
 * - [anchorBottomY] 严格位于 `crownTopY - gapAboveCrownPx` 之上，使整个气泡栈完全处于头顶上方空白处。
 * - 当内容变多（[stackHeightPx] 增大）时，[stackY] 自动向上推移，高度上限不超过 [maxHeightPx]。
 */
fun computeHeadBubbleStackPlacement(
    stageWidthPx: Int,
    stageHeightPx: Int,
    headAnchor: Live2DHeadAnchor,
    stackWidthPx: Int,
    stackHeightPx: Int,
    marginPx: Int,
    gapAboveCrownPx: Int
): HeadBubbleStackPlacement {
    val w = stageWidthPx.coerceAtLeast(1).toFloat()
    val h = stageHeightPx.coerceAtLeast(1).toFloat()
    val margin = marginPx.coerceAtLeast(0).toFloat()
    val gap = gapAboveCrownPx.coerceAtLeast(0).toFloat()

    val crownCenterX = w * headAnchor.centerX.coerceIn(0f, 1f)
    val crownTopY = h * headAnchor.topY.coerceIn(0f, 1f)

    val minSkyHeight = 48f.coerceAtMost((h - margin * 2f).coerceAtLeast(1f))
    val anchorBottomY = (crownTopY - gap).coerceAtLeast(margin + minSkyHeight)
    val maxHeightPx = (anchorBottomY - margin).roundToInt().coerceAtLeast(1)

    val maxX = (w - stackWidthPx - margin).coerceAtLeast(margin)
    val stackX = (crownCenterX - stackWidthPx * 0.5f).coerceIn(margin, maxX)

    val effectiveHeight = stackHeightPx.coerceAtMost(maxHeightPx).toFloat()
    val stackY = (anchorBottomY - effectiveHeight).coerceAtLeast(margin)

    val tailTopY = (anchorBottomY + gap * 0.25f).coerceAtMost(h - margin)
    val tailBotY = (anchorBottomY + gap * 0.68f).coerceAtMost(h - margin)

    return HeadBubbleStackPlacement(
        stackX = stackX.roundToInt(),
        stackY = stackY.roundToInt(),
        maxHeightPx = maxHeightPx,
        anchorBottomY = anchorBottomY.roundToInt(),
        mediumDotX = crownCenterX.roundToInt(),
        mediumDotY = tailTopY.roundToInt(),
        smallDotX = crownCenterX.roundToInt(),
        smallDotY = tailBotY.roundToInt()
    )
}

/**
 * 截取实时思维链尾部最新一段摘要用于头顶思考气泡预览。
 */
fun tailThoughtSnippet(raw: String, maxChars: Int = 56): String {
    val normalized = raw
        .replace(Regex("\\s+"), " ")
        .trim()
    if (normalized.isEmpty() || maxChars <= 0) return ""
    if (normalized.length <= maxChars) return normalized
    val keep = (maxChars - 1).coerceAtLeast(1)
    return "…" + normalized.takeLast(keep).trimStart()
}
