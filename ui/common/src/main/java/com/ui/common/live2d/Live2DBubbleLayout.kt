package com.ui.common.live2d

import kotlin.math.roundToInt

enum class BubbleSide { LEFT, RIGHT }

/**
 * 漫画式侧边气泡的像素布局结果：
 * - [bubbleX], [bubbleY] 是窄气泡主体矩形的左上角；
 * - [maxHeightPx] 限制最大高度，避免向下盖到人物肩膀或越过舞台；
 * - [tailTipX]/[tailTipY] 是气泡指向人物面颊/太阳穴的终点；
 * - [mediumDotX]/[mediumDotY]、[smallDotX]/[smallDotY] 专用于思考云朵气泡连向人物太阳穴的引导圆点。
 */
data class SideBubblePlacement(
    val side: BubbleSide,
    val bubbleX: Int,
    val bubbleY: Int,
    val maxHeightPx: Int,
    val tailTipX: Int,
    val tailTipY: Int,
    val mediumDotX: Int,
    val mediumDotY: Int,
    val smallDotX: Int,
    val smallDotY: Int,
    val showGuideDots: Boolean = true,
)

/**
 * 计算漫画风格侧边气泡（思考云朵放左侧、输出对话放右侧）的定位：
 * - 优先贴靠舞台左右两侧留白区，避免遮挡人物面部；
 * - 若人物自身明显偏到某一侧，自动避让到另一侧；
 * - 顶部保留 [topMarginPx]，绝不贴紧顶栏。
 */
fun computeSideBubblePlacement(
    stageWidthPx: Int,
    stageHeightPx: Int,
    headAnchor: Live2DHeadAnchor,
    preferredSide: BubbleSide,
    bubbleWidthPx: Int,
    bubbleHeightPx: Int,
    sideMarginPx: Int,
    topMarginPx: Int,
    bottomLimitRatio: Float = 0.56f,
): SideBubblePlacement {
    val w = stageWidthPx.coerceAtLeast(1).toFloat()
    val h = stageHeightPx.coerceAtLeast(1).toFloat()
    val margin = sideMarginPx.coerceAtLeast(0).toFloat()
    val topMargin = topMarginPx.coerceAtLeast(0).toFloat()

    val headCenterX = w * headAnchor.centerX.coerceIn(0.15f, 0.85f)
    val headRightX = (w * headAnchor.rightX.coerceIn(headAnchor.centerX, 0.95f))
        .coerceAtLeast(headCenterX + 18f)
    val headLeftX = (headCenterX - (headRightX - headCenterX)).coerceAtLeast(0f)
    val crownTopY = h * headAnchor.topY.coerceIn(0f, 0.8f)
    val headMidY = h * headAnchor.midY.coerceIn(headAnchor.topY, 0.9f)

    val side = when {
        preferredSide == BubbleSide.LEFT && headLeftX < bubbleWidthPx * 0.55f -> BubbleSide.RIGHT
        preferredSide == BubbleSide.RIGHT && (w - headRightX) < bubbleWidthPx * 0.55f -> BubbleSide.LEFT
        else -> preferredSide
    }

    val maxX = (w - bubbleWidthPx - margin).coerceAtLeast(margin)
    val bubbleX = if (side == BubbleSide.LEFT) margin else maxX

    val maxBottomY = (h * bottomLimitRatio).coerceAtLeast(topMargin + 72f)
    val maxHeightPx = (maxBottomY - topMargin).roundToInt().coerceAtLeast(64)
    val effectiveH = bubbleHeightPx.coerceAtMost(maxHeightPx).toFloat()

    val idealCenterY = (crownTopY + headMidY) * 0.52f
    val maxY = (maxBottomY - effectiveH).coerceAtLeast(topMargin)
    val bubbleY = (idealCenterY - effectiveH * 0.44f).coerceIn(topMargin, maxY)

    val tailTipX = if (side == BubbleSide.LEFT) {
        (headLeftX - 4f).coerceAtLeast(bubbleX + bubbleWidthPx * 0.65f)
    } else {
        (headRightX + 4f).coerceAtMost(bubbleX + bubbleWidthPx * 0.35f)
    }
    val tailTipY = (crownTopY + (headMidY - crownTopY) * 0.56f).coerceIn(bubbleY + 14f, maxBottomY)

    val attachX = if (side == BubbleSide.LEFT) {
        bubbleX + bubbleWidthPx * 0.92f
    } else {
        bubbleX + bubbleWidthPx * 0.08f
    }
    val attachY = bubbleY + effectiveH * 0.68f
    val showGuideDots = if (side == BubbleSide.LEFT) {
        (headLeftX - (bubbleX + bubbleWidthPx)) >= 8f && tailTipX > attachX + 6f
    } else {
        (bubbleX - headRightX) >= 8f && tailTipX < attachX - 6f
    }

    val mediumDotX = attachX + (tailTipX - attachX) * 0.36f
    val mediumDotY = attachY + (tailTipY - attachY) * 0.36f
    val smallDotX = attachX + (tailTipX - attachX) * 0.72f
    val smallDotY = attachY + (tailTipY - attachY) * 0.72f

    return SideBubblePlacement(
        side = side,
        bubbleX = bubbleX.roundToInt(),
        bubbleY = bubbleY.roundToInt(),
        maxHeightPx = maxHeightPx,
        tailTipX = tailTipX.roundToInt(),
        tailTipY = tailTipY.roundToInt(),
        mediumDotX = mediumDotX.roundToInt(),
        mediumDotY = mediumDotY.roundToInt(),
        smallDotX = smallDotX.roundToInt(),
        smallDotY = smallDotY.roundToInt(),
        showGuideDots = showGuideDots,
    )
}

/**
 * 截取实时思维链尾部最新一段摘要用于思考气泡预览。
 */
fun tailThoughtSnippet(raw: String, maxChars: Int = 42): String {
    val normalized = raw
        .replace(Regex("\\s+"), " ")
        .trim()
    if (normalized.isEmpty() || maxChars <= 0) return ""
    if (normalized.length <= maxChars) return normalized
    val keep = (maxChars - 1).coerceAtLeast(1)
    return "…" + normalized.takeLast(keep).trimStart()
}
