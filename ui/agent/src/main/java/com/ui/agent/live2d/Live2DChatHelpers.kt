package com.ui.agent.live2d

import com.ui.agent.Live2DHeadAnchor
import kotlin.math.roundToInt

/**
 * 头部气泡栈的像素布局结果：
 * 气泡整体处于人物斜上方空白处，气泡底边在右侧/斜上空域生长，两个引导小圆点从发冠斜向连往气泡左下角。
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
 * 计算斜上方气泡栈的锚点坐标：
 * - [topMarginPx] 保证气泡距离顶栏/舞台顶部留出呼吸空间，不贴顶。
 * - [stackX] 默认落在头部右侧斜上方（当头部本身偏右时自动镜像到左侧），避免死板地压在正头顶。
 * - 两个引导小圆点沿斜线从发冠/鬓角指向气泡底侧。
 */
fun computeHeadBubbleStackPlacement(
    stageWidthPx: Int,
    stageHeightPx: Int,
    headAnchor: Live2DHeadAnchor,
    stackWidthPx: Int,
    stackHeightPx: Int,
    marginPx: Int,
    gapAboveCrownPx: Int,
    topMarginPx: Int = marginPx
): HeadBubbleStackPlacement {
    val w = stageWidthPx.coerceAtLeast(1).toFloat()
    val h = stageHeightPx.coerceAtLeast(1).toFloat()
    val margin = marginPx.coerceAtLeast(0).toFloat()
    val topMargin = topMarginPx.coerceAtLeast(marginPx.coerceAtLeast(0)).toFloat()
    val gap = gapAboveCrownPx.coerceAtLeast(0).toFloat()

    val crownCenterX = w * headAnchor.centerX.coerceIn(0f, 1f)
    val headRightX = w * headAnchor.rightX.coerceIn(0f, 1f)
    val crownTopY = h * headAnchor.topY.coerceIn(0f, 1f)
    val headMidY = h * headAnchor.midY.coerceIn(0f, 1f)

    // 头部在画幅中偏右时把气泡摆到左斜上方，其余情况默认摆到右斜上方
    val placeRight = headAnchor.centerX <= 0.65f
    val desiredStackX = if (placeRight) {
        maxOf(crownCenterX - stackWidthPx * 0.08f, headRightX - stackWidthPx * 0.24f)
    } else {
        crownCenterX - stackWidthPx * 0.92f
    }
    val maxX = (w - stackWidthPx - margin).coerceAtLeast(margin)
    val stackX = desiredStackX.coerceIn(margin, maxX)

    val minSkyHeight = 56f.coerceAtMost((h - topMargin - margin).coerceAtLeast(1f))
    // 气泡底边放在发冠偏上一点的位置（与右侧发丝/小鲸鱼饰品错开），顶部保留 topMargin
    val anchorBottomY = (crownTopY - gap * 0.28f).coerceAtLeast(topMargin + minSkyHeight)
    val maxHeightPx = (anchorBottomY - topMargin).roundToInt().coerceAtLeast(1)

    val effectiveHeight = stackHeightPx.coerceAtMost(maxHeightPx).toFloat()
    val stackY = (anchorBottomY - effectiveHeight).coerceAtLeast(topMargin)

    // 引导小圆点：从头侧发际斜向连往气泡左下底边，避开正中呆毛
    val headOriginX = if (placeRight) {
        crownCenterX + (headRightX - crownCenterX).coerceAtLeast(24f) * 0.78f
    } else {
        crownCenterX - (headRightX - crownCenterX).coerceAtLeast(24f) * 0.78f
    }
    val headOriginY = (crownTopY + (headMidY - crownTopY) * 0.06f).coerceIn(
        anchorBottomY + 8f,
        (h - margin).coerceAtLeast(anchorBottomY + 8f)
    )

    val bubbleAttachX = if (placeRight) {
        (stackX + stackWidthPx * 0.24f).coerceIn(margin, w - margin)
    } else {
        (stackX + stackWidthPx * 0.76f).coerceIn(margin, w - margin)
    }
    val bubbleAttachY = anchorBottomY

    val smallDotX = headOriginX + (bubbleAttachX - headOriginX) * 0.24f
    val smallDotY = headOriginY + (bubbleAttachY - headOriginY) * 0.24f
    val mediumDotX = headOriginX + (bubbleAttachX - headOriginX) * 0.62f
    val mediumDotY = headOriginY + (bubbleAttachY - headOriginY) * 0.62f

    return HeadBubbleStackPlacement(
        stackX = stackX.roundToInt(),
        stackY = stackY.roundToInt(),
        maxHeightPx = maxHeightPx,
        anchorBottomY = anchorBottomY.roundToInt(),
        mediumDotX = mediumDotX.roundToInt(),
        mediumDotY = mediumDotY.roundToInt(),
        smallDotX = smallDotX.roundToInt(),
        smallDotY = smallDotY.roundToInt()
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
