package com.ui.common.table

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

internal val UITABLE_MIN_BUBBLE_TOP = 104.dp
internal val UITABLE_BUBBLE_WIDTH = 204.dp
internal val UITABLE_BUBBLE_HEIGHT = 108.dp

internal data class TableThinkingBubbleLayout(
    val bubbleLeft: Float,
    val bubbleTop: Float,
    val placeBelow: Boolean,
    val tailBaseLocalX: Float,
    val tailTipLocalX: Float,
)

internal fun computeTableThinkingBubbleLayout(
    anchorX: Float,
    anchorY: Float,
    screenWidthPx: Float,
    bubbleWidthPx: Float,
    bubbleHeightPx: Float,
    minTopPx: Float,
    aboveGapPx: Float,
    belowGapPx: Float,
    cornerRadiusPx: Float,
    tailHalfPx: Float,
    marginPx: Float,
): TableThinkingBubbleLayout {
    val onLeft = anchorX < screenWidthPx / 2f
    val placeBelow = (anchorY - bubbleHeightPx - aboveGapPx) < minTopPx
    val maxLeft = (screenWidthPx - bubbleWidthPx - marginPx).coerceAtLeast(marginPx)
    val bubbleLeft = when {
        placeBelow -> anchorX - bubbleWidthPx / 2f
        onLeft -> screenWidthPx * 0.09f
        else -> screenWidthPx * 0.91f - bubbleWidthPx
    }.coerceIn(marginPx, maxLeft)
    val bubbleTop = if (placeBelow) {
        anchorY + belowGapPx
    } else {
        (anchorY - bubbleHeightPx - aboveGapPx).coerceAtLeast(minTopPx)
    }
    val basePad = cornerRadiusPx + tailHalfPx + marginPx * 0.5f
    val minBaseX = basePad.coerceAtMost(bubbleWidthPx * 0.5f)
    val maxBaseX = (bubbleWidthPx - basePad).coerceAtLeast(minBaseX)
    val localAnchorX = anchorX - bubbleLeft
    val tailBaseLocalX = localAnchorX.coerceIn(minBaseX, maxBaseX)
    val maxSkew = tailHalfPx * 1.35f
    val tailTipLocalX = localAnchorX.coerceIn(
        (tailBaseLocalX - maxSkew).coerceAtLeast(4f),
        (tailBaseLocalX + maxSkew).coerceAtMost(bubbleWidthPx - 4f),
    )
    return TableThinkingBubbleLayout(
        bubbleLeft = bubbleLeft,
        bubbleTop = bubbleTop,
        placeBelow = placeBelow,
        tailBaseLocalX = tailBaseLocalX,
        tailTipLocalX = tailTipLocalX,
    )
}

internal data class TailGeometry(
    val cornerRadius: Float,
    val tailLeftX: Float,
    val tailRightX: Float,
    val baseY: Float,
    val tipX: Float,
    val tipY: Float,
    val ctrlLeftX: Float,
    val ctrlRightX: Float,
    val ctrlY: Float,
)

internal fun computeTailGeometry(
    width: Float,
    height: Float,
    cornerRadius: Float,
    placeBelow: Boolean,
    tailBaseLocalX: Float,
    tailTipLocalX: Float,
    tailHalfWidth: Float,
    tailReach: Float,
): TailGeometry {
    val r = cornerRadius.coerceAtMost(minOf(width, height) * 0.3f)
    val minLeft = r + 2f
    val maxRight = (width - r - 2f).coerceAtLeast(minLeft + 4f)
    val tailLeftX = (tailBaseLocalX - tailHalfWidth).coerceIn(minLeft, (maxRight - 4f).coerceAtLeast(minLeft))
    val tailRightX = (tailLeftX + tailHalfWidth * 2f).coerceAtMost(maxRight)
    val baseY = if (placeBelow) 0f else height
    val tipY = if (placeBelow) -tailReach else height + tailReach
    // 控制点按左右各自起点到尖端的同一比例插值，确保任意斜度下两边单调收敛到尖端、绝不交叉重合
    val ctrlWeightX = 0.35f
    val ctrlWeightY = 0.44f
    val ctrlLeftX = tailLeftX + (tailTipLocalX - tailLeftX) * ctrlWeightX
    val ctrlRightX = tailRightX + (tailTipLocalX - tailRightX) * ctrlWeightX
    val ctrlY = baseY + (tipY - baseY) * ctrlWeightY
    return TailGeometry(
        cornerRadius = r,
        tailLeftX = tailLeftX,
        tailRightX = tailRightX,
        baseY = baseY,
        tipX = tailTipLocalX,
        tipY = tipY,
        ctrlLeftX = ctrlLeftX,
        ctrlRightX = ctrlRightX,
        ctrlY = ctrlY,
    )
}

internal fun buildTableThinkingBalloonPath(
    width: Float,
    height: Float,
    cornerRadius: Float,
    placeBelow: Boolean,
    tailBaseLocalX: Float,
    tailTipLocalX: Float,
    tailHalfWidth: Float,
    tailReach: Float,
): Path {
    val path = Path()
    if (width <= 4f || height <= 4f) return path
    val g = computeTailGeometry(
        width = width,
        height = height,
        cornerRadius = cornerRadius,
        placeBelow = placeBelow,
        tailBaseLocalX = tailBaseLocalX,
        tailTipLocalX = tailTipLocalX,
        tailHalfWidth = tailHalfWidth,
        tailReach = tailReach,
    )
    val r = g.cornerRadius

    path.moveTo(r, 0f)
    if (placeBelow) {
        path.lineTo(g.tailLeftX, 0f)
        path.quadraticTo(g.ctrlLeftX, g.ctrlY, g.tipX, g.tipY)
        path.quadraticTo(g.ctrlRightX, g.ctrlY, g.tailRightX, 0f)
    }
    path.lineTo(width - r, 0f)
    path.quadraticTo(width, 0f, width, r)
    path.lineTo(width, height - r)
    path.quadraticTo(width, height, width - r, height)
    if (!placeBelow) {
        path.lineTo(g.tailRightX, height)
        path.quadraticTo(g.ctrlRightX, g.ctrlY, g.tipX, g.tipY)
        path.quadraticTo(g.ctrlLeftX, g.ctrlY, g.tailLeftX, height)
    }
    path.lineTo(r, height)
    path.quadraticTo(0f, height, 0f, height - r)
    path.lineTo(0f, r)
    path.quadraticTo(0f, 0f, r, 0f)
    path.close()
    return path
}

internal fun buildPointerTipAccentPath(
    width: Float,
    height: Float,
    cornerRadius: Float,
    placeBelow: Boolean,
    tailBaseLocalX: Float,
    tailTipLocalX: Float,
    tailHalfWidth: Float,
    tailReach: Float,
): Path {
    val path = Path()
    if (width <= 4f || height <= 4f) return path
    val g = computeTailGeometry(
        width = width,
        height = height,
        cornerRadius = cornerRadius,
        placeBelow = placeBelow,
        tailBaseLocalX = tailBaseLocalX,
        tailTipLocalX = tailTipLocalX,
        tailHalfWidth = tailHalfWidth,
        tailReach = tailReach,
    )
    // 用 de Casteljau 细分严格贴合外轮廓的左右二阶贝塞尔后段，消除直线三角压边造成的尖端重影
    val s = 0.58f
    val oneMinusS = 1f - s
    fun quadSplitX(baseX: Float, ctrlX: Float): Float =
        oneMinusS * oneMinusS * baseX + 2f * oneMinusS * s * ctrlX + s * s * g.tipX

    val leftSplitX = quadSplitX(g.tailLeftX, g.ctrlLeftX)
    val rightSplitX = quadSplitX(g.tailRightX, g.ctrlRightX)
    val splitY = oneMinusS * oneMinusS * g.baseY + 2f * oneMinusS * s * g.ctrlY + s * s * g.tipY
    val subCtrlLeftX = oneMinusS * g.ctrlLeftX + s * g.tipX
    val subCtrlRightX = oneMinusS * g.ctrlRightX + s * g.tipX
    val subCtrlY = oneMinusS * g.ctrlY + s * g.tipY

    path.moveTo(leftSplitX, splitY)
    path.quadraticTo(subCtrlLeftX, subCtrlY, g.tipX, g.tipY)
    path.quadraticTo(subCtrlRightX, subCtrlY, rightSplitX, splitY)
    path.close()
    return path
}

/**
 * 牌桌思考气泡使用的轻量 Token 用量展示模型。
 */
data class UITableTokenUsage(
    val input: Int = 0,
    val output: Int = 0,
    val estimated: Boolean = false,
) {
    val total: Int get() = input + output

    val shortLabel: String get() = "${if (estimated) "约 " else ""}入${compact(input)} 出${compact(output)}"

    private fun compact(value: Int): String = when {
        value < 1_000 -> value.toString()
        value < 100_000 -> "${(value / 100) / 10.0}".removeSuffix(".0") + "k"
        value < 1_000_000 -> "${value / 1_000}k"
        else -> "${(value / 100_000) / 10.0}".removeSuffix(".0") + "M"
    }
}

fun tableElapsedSecondsSince(
    startedAtMs: Long,
    nowMs: Long = System.currentTimeMillis(),
): Int = if (startedAtMs <= 0L) {
    0
} else {
    ((nowMs - startedAtMs).coerceAtLeast(0L) / 1000L).toInt()
}

/**
 * 思考气泡取尾算法：先切段再从尾部取，保证流式追加时最新想法永远停在气泡里，不会回退翻页。
 */
object UITableThinkingTail {
    private const val LINE_UNITS = 16
    private const val MAX_LINES = 4
    private const val BREAKS = "。！？；：，、.,!?;: "

    fun lines(reasoning: String): List<String> {
        val segments = ArrayList<String>()
        reasoning.replace("\r", "").lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@forEach
            var start = 0
            while (start < line.length) {
                var end = start
                var used = 0.0
                while (end < line.length && used + unitOf(line[end]) <= LINE_UNITS) {
                    used += unitOf(line[end])
                    end++
                }
                if (end == start) end = start + 1
                if (end < line.length) {
                    val cut = (end - 1 downTo start + (end - start) / 2)
                        .firstOrNull { line[it] in BREAKS }
                    if (cut != null) end = cut + 1
                }
                val piece = line.substring(start, end).trim()
                if (piece.isNotEmpty()) segments += piece
                start = end
            }
        }

        val budget = LINE_UNITS * MAX_LINES
        val picked = ArrayList<String>()
        var used = 0.0
        for (i in segments.indices.reversed()) {
            if (picked.size >= MAX_LINES) break
            val s = segments[i]
            val u = unitsOf(s) + 1
            if (picked.isNotEmpty() && used + u > budget) break
            picked += s
            used += u
        }
        return picked.asReversed()
    }

    private fun unitOf(c: Char): Double = if (c.code < 0x80) 0.5 else 1.0

    private fun unitsOf(s: CharSequence): Double {
        var u = 0.0
        for (c in s) u += unitOf(c)
        return u
    }
}

/**
 * 悬浮在牌桌座位头像旁边的漫画式思考气泡：固定尺寸 + 斜向尖角 + 实时秒表 + Token 用量。
 */
@Composable
fun UITableThinkingBubble(
    reasoning: String,
    anchor: Offset,
    night: Boolean,
    seat: Int = 0,
    speechStarted: Boolean = false,
    startedAtMs: Long = 0L,
    limitSeconds: Int = 0,
    onHide: (() -> Unit)? = null,
    usage: UITableTokenUsage? = null,
) {
    if (reasoning.isBlank()) return
    if (!anchor.x.isFinite() || !anchor.y.isFinite()) return

    val density = LocalDensity.current
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val lines = remember(reasoning) { UITableThinkingTail.lines(reasoning) }

    val fill = if (night) Color(0xFF231D1A) else Color(0xFFFFFDF9)
    val accent = if (night) Color(0xFFE5B869) else Color(0xFFC84B2A)
    val border = accent.copy(alpha = if (night) 0.84f else 0.66f)
    val textColor = if (night) Color(0xFFF3ECE2) else Color(0xFF2A241E)

    val anchorStartedAt = remember(seat, speechStarted, startedAtMs) {
        if (startedAtMs > 0L) startedAtMs else System.currentTimeMillis()
    }
    var elapsedSeconds by remember(seat, speechStarted, anchorStartedAt) {
        mutableIntStateOf(tableElapsedSecondsSince(anchorStartedAt))
    }
    LaunchedEffect(seat, speechStarted, anchorStartedAt) {
        while (true) {
            elapsedSeconds = tableElapsedSecondsSince(anchorStartedAt)
            delay(500L)
        }
    }

    val stressed = limitSeconds > 0 && elapsedSeconds * 100 >= limitSeconds * 80
    val spentColor = when {
        stressed && night -> Color(0xFFFFB4B0)
        stressed -> Color(0xFFC2302B)
        night -> Color(0xFFE5B869)
        else -> Color(0xFFC84B2A)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val bubbleWidthPx = with(density) { UITABLE_BUBBLE_WIDTH.toPx() }
        val bubbleHeightPx = with(density) { UITABLE_BUBBLE_HEIGHT.toPx() }
        val screenWidthPx = with(density) { screenWidth.toPx() }
        val cornerRadiusPx = with(density) { 14.dp.toPx() }
        val tailHalfPx = with(density) { 9.dp.toPx() }
        val tailReachPx = with(density) { 13.dp.toPx() }
        val layout = computeTableThinkingBubbleLayout(
            anchorX = anchor.x,
            anchorY = anchor.y,
            screenWidthPx = screenWidthPx,
            bubbleWidthPx = bubbleWidthPx,
            bubbleHeightPx = bubbleHeightPx,
            minTopPx = with(density) { UITABLE_MIN_BUBBLE_TOP.toPx() },
            aboveGapPx = with(density) { 30.dp.toPx() },
            belowGapPx = with(density) { 36.dp.toPx() },
            cornerRadiusPx = cornerRadiusPx,
            tailHalfPx = tailHalfPx,
            marginPx = with(density) { 8.dp.toPx() },
        )

        Box(
            modifier = Modifier
                .offset { IntOffset(layout.bubbleLeft.toInt(), layout.bubbleTop.toInt()) }
                .size(UITABLE_BUBBLE_WIDTH, UITABLE_BUBBLE_HEIGHT)
                .drawBehind {
                    val balloonPath = buildTableThinkingBalloonPath(
                        width = size.width,
                        height = size.height,
                        cornerRadius = cornerRadiusPx,
                        placeBelow = layout.placeBelow,
                        tailBaseLocalX = layout.tailBaseLocalX,
                        tailTipLocalX = layout.tailTipLocalX,
                        tailHalfWidth = tailHalfPx,
                        tailReach = tailReachPx,
                    )
                    val tipAccentPath = buildPointerTipAccentPath(
                        width = size.width,
                        height = size.height,
                        cornerRadius = cornerRadiusPx,
                        placeBelow = layout.placeBelow,
                        tailBaseLocalX = layout.tailBaseLocalX,
                        tailTipLocalX = layout.tailTipLocalX,
                        tailHalfWidth = tailHalfPx,
                        tailReach = tailReachPx,
                    )
                    val shadowColor = if (night) Color(0x52000000) else Color(0x22C84B2A)
                    translate(left = 0f, top = 3.dp.toPx()) {
                        drawPath(path = balloonPath, color = shadowColor)
                    }
                    translate(left = 0f, top = 1.5.dp.toPx()) {
                        drawPath(path = balloonPath, color = shadowColor.copy(alpha = shadowColor.alpha * 0.55f))
                    }
                    drawPath(path = balloonPath, color = fill)
                    clipPath(balloonPath) {
                        drawPath(path = tipAccentPath, color = accent.copy(alpha = if (night) 0.92f else 0.85f))
                    }
                    drawPath(
                        path = balloonPath,
                        color = border,
                        style = Stroke(width = 1.4.dp.toPx(), join = StrokeJoin.Round),
                    )
                }
                .let { m ->
                    val latestHide by rememberUpdatedState(onHide)
                    if (onHide != null) {
                        m.pointerInput(seat) {
                            detectTapGestures(onLongPress = { latestHide?.invoke() })
                        }
                    } else {
                        m
                    }
                }
                .padding(horizontal = 11.dp, vertical = 7.dp),
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.5.dp)
                            .clip(CircleShape)
                            .background(accent),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (seat > 0) "${seat}号 · 思考中" else "思考中",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                    )
                    Spacer(Modifier.weight(1f))
                    if (usage != null && usage.total > 0) {
                        Text(
                            text = usage.shortLabel,
                            fontSize = 8.sp,
                            color = accent.copy(alpha = 0.78f),
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        text = if (limitSeconds > 0) {
                            "${elapsedSeconds}s / ${limitSeconds}s"
                        } else {
                            "${elapsedSeconds}s"
                        },
                        fontSize = 9.sp,
                        fontWeight = if (stressed) FontWeight.SemiBold else FontWeight.Medium,
                        color = spentColor,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 3.dp)
                        .height(0.6.dp)
                        .background(accent.copy(alpha = if (night) 0.24f else 0.16f)),
                )
                Text(
                    text = lines.joinToString("\n"),
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = textColor.copy(alpha = 0.90f),
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
