package com.ui.common.table

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.atan2

internal val UITABLE_MIN_BUBBLE_TOP = 104.dp
internal val UITABLE_BUBBLE_WIDTH = 196.dp
internal val UITABLE_BUBBLE_HEIGHT = 104.dp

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
    val border = if (night) Color(0x59E5B869) else Color(0x45B87A1F)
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
        val onLeft = anchor.x < screenWidthPx / 2f

        val gap = with(density) { 24.dp.toPx() }
        val minTop = with(density) { UITABLE_MIN_BUBBLE_TOP.toPx() }
        val placeBelow = (anchor.y - bubbleHeightPx - gap) < minTop

        val bubbleLeft = if (placeBelow) {
            (anchor.x - bubbleWidthPx / 2f)
        } else if (onLeft) {
            screenWidthPx * 0.09f
        } else {
            screenWidthPx * 0.91f - bubbleWidthPx
        }.coerceIn(8f, (screenWidthPx - bubbleWidthPx - 8f).coerceAtLeast(8f))

        val bubbleTop = if (placeBelow) {
            anchor.y + with(density) { 28.dp.toPx() }
        } else {
            (anchor.y - bubbleHeightPx - gap).coerceAtLeast(minTop)
        }

        val tailHalf = with(density) { 6.dp.toPx() }
        val tailBaseX = when {
            placeBelow -> anchor.x.coerceIn(
                bubbleLeft + with(density) { 18.dp.toPx() },
                (bubbleLeft + bubbleWidthPx - with(density) { 18.dp.toPx() }).coerceAtLeast(bubbleLeft + 18f),
            )
            onLeft -> bubbleLeft + with(density) { 14.dp.toPx() }
            else -> bubbleLeft + bubbleWidthPx - with(density) { 26.dp.toPx() }
        }
        val tailBaseY = if (placeBelow) {
            bubbleTop + with(density) { 2.dp.toPx() }
        } else {
            bubbleTop + bubbleHeightPx - with(density) { 2.dp.toPx() }
        }
        val tailAngle = Math.toDegrees(
            atan2(
                (anchor.y - tailBaseY).toDouble(),
                (anchor.x - tailBaseX).toDouble(),
            ),
        ).toFloat() - 90f

        Canvas(
            modifier = Modifier
                .offset {
                    val yOffset = if (placeBelow) {
                        tailBaseY
                    } else {
                        tailBaseY - with(density) { 2.dp.toPx() }
                    }
                    IntOffset(
                        (tailBaseX - tailHalf).toInt(),
                        yOffset.toInt(),
                    )
                }
                .graphicsLayer {
                    rotationZ = tailAngle
                    transformOrigin = TransformOrigin(tailHalf / size.width, 0f)
                }
                .size(12.dp, 8.dp),
        ) {
            val path = Path().apply {
                moveTo(0f, 0f)
                lineTo(size.width, 0f)
                lineTo(size.width / 2f, size.height)
                close()
            }
            drawPath(path, color = fill)
            drawPath(
                path,
                color = border,
                style = Stroke(width = 1.dp.toPx()),
            )
        }

        val bubbleShape = RoundedCornerShape(14.dp)
        Box(
            modifier = Modifier
                .offset { IntOffset(bubbleLeft.toInt(), bubbleTop.toInt()) }
                .size(UITABLE_BUBBLE_WIDTH, UITABLE_BUBBLE_HEIGHT)
                .shadow(
                    elevation = if (night) 12.dp else 10.dp,
                    shape = bubbleShape,
                    clip = false,
                    ambientColor = if (night) Color(0x66000000) else Color(0x28C84B2A),
                    spotColor = if (night) Color(0x66000000) else Color(0x28C84B2A),
                )
                .clip(bubbleShape)
                .background(fill)
                .border(1.dp, border, bubbleShape)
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
                .padding(horizontal = 10.dp, vertical = 7.dp),
        ) {
            Column {
                val accent = if (night) Color(0xFFE5B869) else Color(0xFFC84B2A)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(accent),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "思考中",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accent,
                    )
                    Spacer(Modifier.weight(1f))
                    if (usage != null && usage.total > 0) {
                        Text(
                            text = usage.shortLabel,
                            fontSize = 8.sp,
                            color = accent.copy(alpha = 0.72f),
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
                Text(
                    text = lines.joinToString("\n"),
                    modifier = Modifier.padding(top = 3.dp),
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = textColor.copy(alpha = 0.88f),
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
