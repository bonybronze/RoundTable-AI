package com.ui.common.live2d

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.common.UIMarkdownText
import com.ui.common.theme.UIFriendBarItemMetaColor
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGlassStroke
import com.ui.common.theme.UIGlassSurfaceStrong
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/**
 * 漫画风双气泡舞台浮层（聊天页与狼人杀皮套舞台共用）：
 * - 思考阶段/思考回顾：蓬松云朵轮廓 + 两颗斜向小思考泡，放在角色左上方；
 * - 对话输出：圆角对白框 + 一体化尖尾指向角色嘴边，放在角色右上方。
 */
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
    sideMarginDp: Dp = 8.dp,
    topMarginDp: Dp = 18.dp,
    bottomLimitRatio: Float = 0.42f,
    minWidthDp: Dp = 84.dp,
    maxWidthDp: Dp = 118.dp,
    speechMaxWidthDp: Dp = maxWidthDp,
    nightMode: Boolean = false,
    onExpandSpeech: (() -> Unit)? = null,
) {
    val density = LocalDensity.current
    val sideMarginPx = with(density) { sideMarginDp.roundToPx() }
    val topMarginPx = with(density) { topMarginDp.roundToPx() }
    val defaultThoughtWidthPx = with(density) { (maxWidthDp - 2.dp).roundToPx() }
    val defaultThoughtHeightPx = with(density) { 64.dp.roundToPx() }
    val defaultSpeechWidthPx = with(density) { (speechMaxWidthDp - 2.dp).roundToPx() }
    val defaultSpeechHeightPx = with(density) { 96.dp.roundToPx() }

    Box(modifier = Modifier.fillMaxSize()) {
        if (showThoughtItem) {
            ThoughtCloudOverlay(
                stageWidthPx = stageWidthPx,
                stageHeightPx = stageHeightPx,
                headAnchor = headAnchor,
                sideMarginPx = sideMarginPx,
                topMarginPx = topMarginPx,
                bottomLimitRatio = bottomLimitRatio,
                minWidthDp = minWidthDp,
                maxWidthDp = maxWidthDp,
                defaultWidthPx = defaultThoughtWidthPx,
                defaultHeightPx = defaultThoughtHeightPx,
                isActivelyThinking = isActivelyThinking,
                thoughtSnippet = thoughtSnippet,
                hasExpandableThought = hasExpandableThought,
                nightMode = nightMode,
                onExpandThought = onExpandThought,
                onDismissThoughtRecall = onDismissThoughtRecall,
            )
        }

        if (replyContent.isNotBlank()) {
            SpeechBalloonOverlay(
                stageWidthPx = stageWidthPx,
                stageHeightPx = stageHeightPx,
                headAnchor = headAnchor,
                sideMarginPx = sideMarginPx,
                topMarginPx = topMarginPx,
                bottomLimitRatio = bottomLimitRatio,
                minWidthDp = minWidthDp,
                maxWidthDp = speechMaxWidthDp,
                defaultWidthPx = defaultSpeechWidthPx,
                defaultHeightPx = defaultSpeechHeightPx,
                replyContent = replyContent,
                isStreamingReply = isStreamingReply,
                nightMode = nightMode,
                onClick = onExpandSpeech,
            )
        }
    }
}

@Composable
private fun ThoughtCloudOverlay(
    stageWidthPx: Int,
    stageHeightPx: Int,
    headAnchor: Live2DHeadAnchor,
    sideMarginPx: Int,
    topMarginPx: Int,
    bottomLimitRatio: Float,
    minWidthDp: Dp,
    maxWidthDp: Dp,
    defaultWidthPx: Int,
    defaultHeightPx: Int,
    isActivelyThinking: Boolean,
    thoughtSnippet: String,
    hasExpandableThought: Boolean,
    nightMode: Boolean,
    onExpandThought: () -> Unit,
    onDismissThoughtRecall: () -> Unit,
) {
    val density = LocalDensity.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    val placement = remember(
        stageWidthPx, stageHeightPx, headAnchor, size, sideMarginPx, topMarginPx, bottomLimitRatio
    ) {
        computeSideBubblePlacement(
            stageWidthPx = stageWidthPx,
            stageHeightPx = stageHeightPx,
            headAnchor = headAnchor,
            preferredSide = BubbleSide.LEFT,
            bubbleWidthPx = if (size.width > 0) size.width else defaultWidthPx,
            bubbleHeightPx = if (size.height > 0) size.height else defaultHeightPx,
            sideMarginPx = sideMarginPx,
            topMarginPx = topMarginPx,
            bottomLimitRatio = bottomLimitRatio,
        )
    }
    val offset by animateIntOffsetAsState(
        targetValue = IntOffset(placement.bubbleX, placement.bubbleY),
        animationSpec = spring(stiffness = 380f),
        label = "thought_cloud_pos",
    )
    val medR = with(density) { 4.5.dp.roundToPx() }
    val smlR = with(density) { 2.75.dp.roundToPx() }
    val fill = if (nightMode) Color(0xEB231D1A) else UIGlassSurfaceStrong
    val stroke = if (nightMode) Color(0x6BE5B869) else UIGlassStroke
    val accent = if (nightMode) Color(0xFFE5B869) else UIFriendBarTagTextBlue
    val bodyColor = if (nightMode) Color(0xFFF3ECE2) else UIFriendBarTitleColor
    val metaColor = if (nightMode) Color(0xFFB3A695) else UIFriendBarItemMetaColor

    val pulse = rememberInfiniteTransition(label = "thought_dots")
    val dotPhase by pulse.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "dot_phase",
    )

    if (placement.showGuideDots) {
        Box(
            modifier = Modifier
                .offset { IntOffset(placement.smallDotX - smlR, placement.smallDotY - smlR) }
                .size(5.5.dp)
                .clip(CircleShape)
                .background(fill)
                .border(0.8.dp, stroke, CircleShape)
        )
        Box(
            modifier = Modifier
                .offset { IntOffset(placement.mediumDotX - medR, placement.mediumDotY - medR) }
                .size(9.dp)
                .clip(CircleShape)
                .background(fill)
                .border(0.8.dp, stroke, CircleShape)
        )
    }

    Box(
        modifier = Modifier
            .offset { offset }
            .onSizeChanged { size = it }
            .widthIn(min = minWidthDp, max = maxWidthDp)
            .drawBehind {
                val path = buildThoughtCloudPath(this.size.width, this.size.height)
                drawPath(path = path, color = fill)
                drawPath(
                    path = path,
                    color = stroke,
                    style = Stroke(width = 1.1.dp.toPx(), join = StrokeJoin.Round),
                )
            }
            .then(
                if (hasExpandableThought) {
                    Modifier.clickable(onClick = onExpandThought)
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 15.dp, vertical = 12.dp)
    ) {
        if (isActivelyThinking) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "思考中",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accent,
                    )
                    Spacer(Modifier.width(3.dp))
                    repeat(3) { index ->
                        val active = ((dotPhase - index + 3f) % 3f) < 1.2f
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 1.dp)
                                .size(3.5.dp)
                                .alpha(if (active) 1f else 0.28f)
                                .clip(CircleShape)
                                .background(accent)
                        )
                    }
                }
                if (thoughtSnippet.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = thoughtSnippet,
                        fontSize = 10.5.sp,
                        lineHeight = 14.5.sp,
                        color = bodyColor.copy(alpha = 0.88f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = "思考过程",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = accent,
                )
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "收起思考气泡",
                    tint = metaColor,
                    modifier = Modifier
                        .size(13.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismissThoughtRecall),
                )
            }
        }
    }
}

@Composable
private fun SpeechBalloonOverlay(
    stageWidthPx: Int,
    stageHeightPx: Int,
    headAnchor: Live2DHeadAnchor,
    sideMarginPx: Int,
    topMarginPx: Int,
    bottomLimitRatio: Float,
    minWidthDp: Dp,
    maxWidthDp: Dp,
    defaultWidthPx: Int,
    defaultHeightPx: Int,
    replyContent: String,
    isStreamingReply: Boolean,
    nightMode: Boolean,
    onClick: (() -> Unit)? = null,
) {
    val density = LocalDensity.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    val placement = remember(
        stageWidthPx, stageHeightPx, headAnchor, size, sideMarginPx, topMarginPx, bottomLimitRatio
    ) {
        computeSideBubblePlacement(
            stageWidthPx = stageWidthPx,
            stageHeightPx = stageHeightPx,
            headAnchor = headAnchor,
            preferredSide = BubbleSide.RIGHT,
            bubbleWidthPx = if (size.width > 0) size.width else defaultWidthPx,
            bubbleHeightPx = if (size.height > 0) size.height else defaultHeightPx,
            sideMarginPx = sideMarginPx,
            topMarginPx = topMarginPx,
            bottomLimitRatio = bottomLimitRatio,
        )
    }
    val offset by animateIntOffsetAsState(
        targetValue = IntOffset(placement.bubbleX, placement.bubbleY),
        animationSpec = spring(stiffness = 380f),
        label = "speech_balloon_pos",
    )
    val maxHeightDp = with(density) { placement.maxHeightPx.toDp() }
    val scrollState = rememberScrollState()
    LaunchedEffect(replyContent.length, isStreamingReply) {
        if (isStreamingReply) {
            scrollState.scrollTo(scrollState.maxValue)
        }
    }

    val fill = if (nightMode) Color(0xEB231D1A) else UIGlassSurfaceStrong
    val stroke = if (nightMode) Color(0x6BE5B869) else UIGlassStroke
    val bodyColor = if (nightMode) Color(0xFFF3ECE2) else UIFriendBarTitleColor

    Box(
        modifier = Modifier
            .offset { offset }
            .onSizeChanged { size = it }
            .heightIn(max = maxHeightDp)
            .widthIn(min = minWidthDp, max = maxWidthDp)
            .drawBehind {
                val tailDy = (placement.tailTipY - placement.bubbleY).toFloat()
                val path = buildSpeechBalloonPath(
                    width = this.size.width,
                    height = this.size.height,
                    cornerRadius = 16.dp.toPx(),
                    tailOnLeft = placement.side == BubbleSide.RIGHT,
                    tailOut = 11.dp.toPx(),
                    tailTipY = tailDy,
                )
                drawPath(path = path, color = fill)
                drawPath(
                    path = path,
                    color = stroke,
                    style = Stroke(width = 1.dp.toPx(), join = StrokeJoin.Round),
                )
            }
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
            )
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .verticalScroll(scrollState)
    ) {
        UIMarkdownText(
            text = replyContent,
            color = bodyColor,
            baseSize = 11.8.sp,
            baseLineHeight = 16.sp,
            trailing = if (isStreamingReply) "▌" else "",
            maxLines = Int.MAX_VALUE,
            overflow = TextOverflow.Clip,
        )
    }
}

private fun buildThoughtCloudPath(width: Float, height: Float): Path {
    val path = Path()
    if (width <= 4f || height <= 4f) return path
    val lobes = 10
    val cx = width * 0.5f
    val cy = height * 0.5f
    val inset = minOf(width, height) * 0.08f
    val rx = (width * 0.5f - inset).coerceAtLeast(8f)
    val ry = (height * 0.5f - inset).coerceAtLeast(8f)

    fun sx(angle: Double): Float {
        val c = cos(angle)
        return sign(c).toFloat() * abs(c).pow(0.60).toFloat()
    }

    fun sy(angle: Double): Float {
        val s = sin(angle)
        return sign(s).toFloat() * abs(s).pow(0.60).toFloat()
    }

    fun pt(angle: Double): Pair<Float, Float> =
        (cx + rx * sx(angle)) to (cy + ry * sy(angle))

    val (sx0, sy0) = pt(0.0)
    path.moveTo(sx0, sy0)
    for (i in 0 until lobes) {
        val a0 = (2.0 * PI * i) / lobes
        val a1 = (2.0 * PI * (i + 1)) / lobes
        val aMid = (a0 + a1) * 0.5
        val (x1, y1) = pt(a1)
        val bulge = 1.16f
        val mx = cx + rx * bulge * sx(aMid)
        val my = cy + ry * bulge * sy(aMid)
        path.quadraticTo(mx, my, x1, y1)
    }
    path.close()
    return path
}

private fun buildSpeechBalloonPath(
    width: Float,
    height: Float,
    cornerRadius: Float,
    tailOnLeft: Boolean,
    tailOut: Float,
    tailTipY: Float,
): Path {
    val path = Path()
    if (width <= 4f || height <= 4f) return path
    val r = cornerRadius.coerceAtMost(minOf(width, height) * 0.28f)
    val wallHeight = (height - 2f * r).coerceAtLeast(10f)
    val tailSpan = (wallHeight * 0.26f).coerceIn(14f, 38f)
    val tailTopY = (height * 0.44f).coerceIn(r + 2f, (height - r - tailSpan - 2f).coerceAtLeast(r + 2f))
    val tailBottomY = (tailTopY + tailSpan).coerceAtMost(height - r - 2f)
    val tipY = tailTipY.coerceIn(tailTopY + tailSpan * 0.55f, tailBottomY + 6f)

    path.moveTo(r, 0f)
    path.lineTo(width - r, 0f)
    path.quadraticTo(width, 0f, width, r)
    if (!tailOnLeft) {
        path.lineTo(width, tailTopY)
        path.quadraticTo(width + tailOut * 0.35f, tailTopY + 2f, width + tailOut, tipY)
        path.quadraticTo(width + tailOut * 0.45f, tailBottomY + 4f, width, tailBottomY)
    }
    path.lineTo(width, height - r)
    path.quadraticTo(width, height, width - r, height)
    path.lineTo(r, height)
    path.quadraticTo(0f, height, 0f, height - r)
    if (tailOnLeft) {
        path.lineTo(0f, tailBottomY)
        path.quadraticTo(-tailOut * 0.45f, tailBottomY + 4f, -tailOut, tipY)
        path.quadraticTo(-tailOut * 0.35f, tailTopY + 2f, 0f, tailTopY)
    }
    path.lineTo(0f, r)
    path.quadraticTo(0f, 0f, r, 0f)
    path.close()
    return path
}
