package com.ui.werewolf

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.common.UIAvatar
import com.ui.common.live2d.Live2DAction
import com.ui.common.live2d.Live2DFraming
import com.ui.common.live2d.Live2DSpeechCue
import com.ui.common.live2d.UILive2DCanvas
import com.ui.werewolf.data.UIWerewolfLineKind
import com.ui.werewolf.data.UIWerewolfLive
import com.ui.werewolf.data.UIWerewolfSeatLive
import com.ui.werewolf.data.UIWerewolfStreaming
import com.ui.werewolf.data.UIWerewolfWaiting
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sign
import kotlin.math.sin

/**
 * 牌桌中区互斥展示模式：
 * - [SKIN_STAGE]：全屏显示 Live2D 围桌镜头舞台（隐藏发言消息列表与两侧栏）；
 * - [MESSAGE_LIST]：显示经典双列座位 + 完整发言消息列表（隐藏 Live2D 皮套舞台）。
 */
internal enum class TableCenterMode {
    SKIN_STAGE,
    MESSAGE_LIST,
}

/** 仅当桌上至少一位 AI 配置了皮套时允许启用「皮套舞台」，否则恒为「发言列表」且两者互斥。 */
internal fun resolveEffectiveCenterMode(
    hasAnySkin: Boolean,
    selected: TableCenterMode,
): TableCenterMode = if (hasAnySkin) selected else TableCenterMode.MESSAGE_LIST

/**
 * 12 人围桌镜头空间向量：
 * [panX] > 0 代表镜头向右甩过去（旧画面向左退出、新发言人从右进入）；
 * [panY] > 0 代表镜头沿同侧座位向下滑；
 * [isCrossTable] 表示跨过牌桌左右对切。
 */
internal data class TableCameraMotion(
    val panX: Float,
    val panY: Float,
    val angularSweepDeg: Float,
    val isCrossTable: Boolean,
)

/**
 * 当前牌桌中心镜头聚光到的席位状态（覆盖正在流式说话、TTS 朗读、停顿收尾，以及思考中状态）。
 */
internal data class TableSpotlight(
    val seat: UIWerewolfSeatLive,
    val text: String,
    val isActivelySpeaking: Boolean,
    val isStreaming: Boolean,
    val hiddenLineIndex: Int?,
    val hideStreamingBubble: Boolean,
    val isThinking: Boolean = false,
    val statusLabel: String? = null,
) {
    val hasSkin: Boolean get() = !seat.skinModelPath.isNullOrBlank()
}

internal object TableCameraMath {

    /**
     * 按 `SeatColumns` 排布计算座位在虚拟椭圆桌上的标准化坐标 `x∈[-1..1], y∈[0..1]`。
     * 左列 `1..half` 从上到下，右列 `half+1..totalSeats` 从上到下。
     */
    fun seatNormalizedPosition(seat: Int, totalSeats: Int): Offset {
        val total = totalSeats.coerceAtLeast(2)
        val half = (total + 1) / 2
        val clamped = seat.coerceIn(1, total)
        return if (clamped <= half) {
            val denom = (half - 1).coerceAtLeast(1)
            val y = (clamped - 1).toFloat() / denom.toFloat()
            Offset(-1f, y)
        } else {
            val rightCount = (total - half).coerceAtLeast(1)
            val denom = (rightCount - 1).coerceAtLeast(1)
            val y = (clamped - half - 1).toFloat() / denom.toFloat()
            Offset(1f, y)
        }
    }

    /**
     * 计算座位在 12 人圆桌俯视图上的角度（度，0° 在右侧 3 点钟方向，顺时针增加）。
     */
    fun roundTableAngleDeg(seat: Int, totalSeats: Int): Float {
        val pos = seatNormalizedPosition(seat, totalSeats)
        val centeredY = (pos.y - 0.5f) * 2f
        return (atan2(centeredY.toDouble(), pos.x.toDouble()) * 180.0 / PI).toFloat()
    }

    /** 计算两个圆桌角度之间的最短有向旋转差 `(-180..180]`，避免跨 ±180° 倒转一整圈。 */
    fun shortestAngleDelta(fromDeg: Float, toDeg: Float): Float {
        var delta = (toDeg - fromDeg) % 360f
        if (delta > 180f) delta -= 360f
        if (delta <= -180f) delta += 360f
        return delta
    }

    /**
     * 根据镜头矢量决定 3D 甩镜水平切入方向：`+1f` 表示新镜头从右侧切入（旧镜向左甩出），`-1f` 反之。
     */
    fun whipDirection(motion: TableCameraMotion, targetSeat: Int): Float = when {
        motion.panX > 0.08f -> 1f
        motion.panX < -0.08f -> -1f
        else -> if (targetSeat % 2 == 1) -1f else 1f
    }

    /**
     * 计算从 [fromSeat] 切向 [toSeat] 时的镜头平移方向与转角。
     */
    fun computeMotion(
        fromSeat: Int?,
        toSeat: Int,
        totalSeats: Int,
        anchorFrom: Offset? = null,
        anchorTo: Offset? = null,
    ): TableCameraMotion {
        if (fromSeat == null || fromSeat == toSeat) {
            val toPos = seatNormalizedPosition(toSeat, totalSeats)
            return TableCameraMotion(
                panX = toPos.x * 0.45f,
                panY = 0f,
                angularSweepDeg = 0f,
                isCrossTable = false,
            )
        }
        val fromPos = seatNormalizedPosition(fromSeat, totalSeats)
        val toPos = seatNormalizedPosition(toSeat, totalSeats)
        val rawDx = if (anchorFrom != null && anchorTo != null) {
            ((anchorTo.x - anchorFrom.x) / 300f).coerceIn(-1f, 1f)
        } else {
            toPos.x - fromPos.x
        }
        val rawDy = if (anchorFrom != null && anchorTo != null) {
            ((anchorTo.y - anchorFrom.y) / 300f).coerceIn(-1f, 1f)
        } else {
            toPos.y - fromPos.y
        }
        val cross = sign(fromPos.x) != sign(toPos.x)
        val panX = if (abs(rawDx) > 0.25f) {
            rawDx.coerceIn(-1f, 1f)
        } else {
            val dir = if (rawDy != 0f) sign(rawDy) * toPos.x else toPos.x
            (dir * 0.42f).coerceIn(-1f, 1f)
        }
        val deltaDeg = shortestAngleDelta(
            roundTableAngleDeg(fromSeat, totalSeats),
            roundTableAngleDeg(toSeat, totalSeats),
        )

        return TableCameraMotion(
            panX = panX,
            panY = rawDy.coerceIn(-1f, 1f),
            angularSweepDeg = deltaDeg,
            isCrossTable = cross,
        )
    }
}

/**
 * 解析当前牌桌应聚焦的席位状态（严格遵守夜间防剧透规则；思考期间保留皮套并切换思考状态）。
 */
internal fun resolveTableSpotlight(
    live: UIWerewolfLive,
    streaming: UIWerewolfStreaming?,
    holdSeat: Int?,
    holdLineIndex: Int?,
): TableSpotlight? {
    if (live.turn != null || live.finished || live.waiting?.maskedNight == true) return null

    // 1. 正在逐字输出的公开发言 / 狼人可见密谈
    if (streaming != null && streaming.text.isNotBlank()) {
        val seat = live.seats.firstOrNull { it.seat == streaming.seat } ?: return null
        val skinned = !seat.skinModelPath.isNullOrBlank()
        return TableSpotlight(
            seat = seat,
            text = streaming.text,
            isActivelySpeaking = true,
            isStreaming = true,
            hiddenLineIndex = null,
            hideStreamingBubble = skinned,
            isThinking = false,
        )
    }

    // 2. 正在语音朗读中（包含正常对局 TTS 与复盘演出帧）
    val activeSpeechSeat = live.speakingSeat
    if (activeSpeechSeat != null) {
        val seat = live.seats.firstOrNull { it.seat == activeSpeechSeat } ?: return null
        val activeLine = live.lines.lastOrNull { line ->
            line.seat == activeSpeechSeat &&
                (line.kind == UIWerewolfLineKind.SPEECH || line.kind == UIWerewolfLineKind.PRIVATE)
        }
        val skinned = !seat.skinModelPath.isNullOrBlank()
        return TableSpotlight(
            seat = seat,
            text = activeLine?.text.orEmpty(),
            isActivelySpeaking = true,
            isStreaming = false,
            hiddenLineIndex = if (skinned) activeLine?.index else null,
            hideStreamingBubble = false,
            isThinking = false,
        )
    }

    // 3. 静音流式刚落定后的短暂停留，让有皮套 AI 收完尾巴动作后再换镜头
    if (holdSeat != null && holdLineIndex != null) {
        val seat = live.seats.firstOrNull { it.seat == holdSeat } ?: return null
        val line = live.lines.firstOrNull { it.index == holdLineIndex } ?: return null
        if (!seat.skinModelPath.isNullOrBlank() && line.seat == holdSeat) {
            return TableSpotlight(
                seat = seat,
                text = line.text,
                isActivelySpeaking = false,
                isStreaming = false,
                hiddenLineIndex = line.index,
                hideStreamingBubble = false,
                isThinking = false,
            )
        }
    }

    // 4. 正在深度思考或准备发言（还没吐正文）：绝不隐藏皮套，转为思考表情与动作
    val thinkingStreaming = live.streaming?.takeIf { live.running && !live.speechBusy && it.text.isBlank() }
    if (thinkingStreaming != null) {
        val seat = live.seats.firstOrNull { it.seat == thinkingStreaming.seat }
        if (seat != null) {
            return TableSpotlight(
                seat = seat,
                text = "",
                isActivelySpeaking = false,
                isStreaming = true,
                hiddenLineIndex = null,
                hideStreamingBubble = false,
                isThinking = true,
                statusLabel = live.waiting?.actionLabel ?: "正在思考中…",
            )
        }
    }

    val waiting = live.waiting
    if (waiting != null && !waiting.maskedNight) {
        val waitingSeat = waiting.seat?.let { s -> live.seats.firstOrNull { it.seat == s } }
            ?: waiting.pendingSeats.firstNotNullOfOrNull { s ->
                live.seats.firstOrNull { it.seat == s && !it.skinModelPath.isNullOrBlank() }
            }
            ?: waiting.pendingSeats.firstNotNullOfOrNull { s ->
                live.seats.firstOrNull { it.seat == s }
            }
        if (waitingSeat != null) {
            return TableSpotlight(
                seat = waitingSeat,
                text = "",
                isActivelySpeaking = false,
                isStreaming = false,
                hiddenLineIndex = null,
                hideStreamingBubble = false,
                isThinking = true,
                statusLabel = waiting.actionLabel,
            )
        }
    }

    // 5. 白天/观战可见的活跃席位（仅在非屏蔽状态下）
    if (live.running && (!live.night || live.spectating)) {
        val activeSeat = live.seats.firstOrNull { it.active && !it.skinModelPath.isNullOrBlank() }
            ?: live.seats.firstOrNull { it.active }
        if (activeSeat != null) {
            return TableSpotlight(
                seat = activeSeat,
                text = "",
                isActivelySpeaking = false,
                isStreaming = false,
                hiddenLineIndex = null,
                hideStreamingBubble = false,
                isThinking = true,
                statusLabel = "正在思考中…",
            )
        }
    }
    return null
}

/**
 * 牌桌中区顶部的互斥模式切换胶囊：「皮套舞台」与「发言列表」二选一，选谁另一个即完全隐藏。
 */
@Composable
internal fun CenterModeToggle(
    mode: TableCenterMode,
    lineCount: Int,
    hasActiveSkinSpeaker: Boolean,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    onSelect: (TableCenterMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillShape = RoundedCornerShape(50)
    val trackBg = if (night) Color(0xCC151226) else Color(0xEBEEE7D8)
    val trackBorder = if (night) Color(0x52E5B869) else Color(0x3B364D7C)
    val selectedBg = if (night) Color(0xFFE5B869) else Color(0xFF0EA5E9)
    val selectedTextColor = if (night) Color(0xFF1A140D) else Color.White

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .clip(pillShape)
                .background(trackBg)
                .border(0.75.dp, trackBorder, pillShape)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModeTabChip(
                label = "皮套舞台",
                showLiveDot = hasActiveSkinSpeaker,
                selected = mode == TableCenterMode.SKIN_STAGE,
                selectedBg = selectedBg,
                selectedTextColor = selectedTextColor,
                idleTextColor = textColor.copy(alpha = 0.82f),
                dotColor = if (mode == TableCenterMode.SKIN_STAGE) selectedTextColor else selectedBg,
                onClick = { onSelect(TableCenterMode.SKIN_STAGE) },
            )
            ModeTabChip(
                label = if (lineCount > 0) "发言列表 $lineCount" else "发言列表",
                showLiveDot = false,
                selected = mode == TableCenterMode.MESSAGE_LIST,
                selectedBg = selectedBg,
                selectedTextColor = selectedTextColor,
                idleTextColor = dimColor.coerceVisibleOn(textColor),
                dotColor = selectedBg,
                onClick = { onSelect(TableCenterMode.MESSAGE_LIST) },
            )
        }
    }
}

private fun Color.coerceVisibleOn(fallback: Color): Color =
    if (alpha < 0.4f) fallback.copy(alpha = 0.78f) else this

@Composable
private fun ModeTabChip(
    label: String,
    showLiveDot: Boolean,
    selected: Boolean,
    selectedBg: Color,
    selectedTextColor: Color,
    idleTextColor: Color,
    dotColor: Color,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) selectedBg else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (showLiveDot) {
            Box(
                modifier = Modifier
                    .size(5.5.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) selectedTextColor else idleTextColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * 12 人共享圆桌与发言切换聚光束（在「发言列表」模式下沿两侧座位列扫描高亮）。
 */
@Composable
internal fun TableSpotlightOverlay(
    focusedSeat: Int?,
    previousSeat: Int?,
    seatCount: Int,
    anchors: Map<Int, Offset>,
    night: Boolean,
    modifier: Modifier = Modifier,
) {
    val beamProgress = remember { Animatable(1f) }
    LaunchedEffect(focusedSeat) {
        if (focusedSeat != null) {
            beamProgress.snapTo(0f)
            beamProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 540, easing = FastOutSlowInEasing),
            )
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "table_beam_pulse")
    val ambientPulse by pulseTransition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "ambient_pulse",
    )

    val beamAccent = if (night) Color(0xFFE5B869) else Color(0xFF38BDF8)
    val rimColor = if (night) Color(0x36E5B869) else Color(0x28364D7C)

    var rootTopLeft by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords -> rootTopLeft = coords.positionInRoot() }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val insetX = 38.dp.toPx().coerceAtMost(w * 0.16f)
            val insetY = 16.dp.toPx().coerceAtMost(h * 0.08f)
            val tableRect = Rect(insetX, insetY, w - insetX, h - insetY)
            drawOval(
                color = rimColor,
                topLeft = tableRect.topLeft,
                size = tableRect.size,
                style = Stroke(
                    width = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 7.dp.toPx())),
                ),
            )

            val targetSeat = focusedSeat ?: return@Canvas
            val toRaw = anchors[targetSeat]
            val fromRaw = previousSeat?.let { anchors[it] }

            fun fallbackPoint(seatNum: Int): Offset {
                val n = TableCameraMath.seatNormalizedPosition(seatNum, seatCount)
                return Offset(
                    x = if (n.x < 0f) 34.dp.toPx() else w - 34.dp.toPx(),
                    y = h * (0.12f + n.y * 0.76f),
                )
            }

            val toPt = toRaw?.let {
                Offset(
                    x = (it.x - rootTopLeft.x).coerceIn(20f, w - 20f),
                    y = (it.y - rootTopLeft.y).coerceIn(20f, h - 20f),
                )
            } ?: fallbackPoint(targetSeat)
            val fromPt = fromRaw?.let {
                Offset(
                    x = (it.x - rootTopLeft.x).coerceIn(20f, w - 20f),
                    y = (it.y - rootTopLeft.y).coerceIn(20f, h - 20f),
                )
            } ?: previousSeat?.let(::fallbackPoint)

            val center = Offset(w * 0.5f, h * 0.44f)
            val p = beamProgress.value
            val currentFocus = if (fromPt != null && previousSeat != targetSeat) {
                val u = 1f - p
                Offset(
                    x = u * u * fromPt.x + 2 * u * p * center.x + p * p * toPt.x,
                    y = u * u * fromPt.y + 2 * u * p * center.y + p * p * toPt.y,
                )
            } else {
                toPt
            }

            if (fromPt != null && previousSeat != targetSeat && p < 0.99f) {
                val trailPath = Path().apply {
                    moveTo(fromPt.x, fromPt.y)
                    quadraticTo(center.x, center.y, currentFocus.x, currentFocus.y)
                }
                drawPath(
                    path = trailPath,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            beamAccent.copy(alpha = (1f - p) * 0.55f),
                            beamAccent.copy(alpha = 0.85f),
                        ),
                        start = fromPt,
                        end = currentFocus,
                    ),
                    style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            val conePath = Path().apply {
                val dx = toPt.x - center.x
                val dy = toPt.y - center.y
                val len = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
                val nx = -dy / len
                val ny = dx / len
                val spread = 34.dp.toPx()
                moveTo(center.x, center.y)
                lineTo(toPt.x + nx * spread, toPt.y + ny * spread)
                lineTo(toPt.x - nx * spread, toPt.y - ny * spread)
                close()
            }
            drawPath(
                path = conePath,
                brush = Brush.radialGradient(
                    colors = listOf(
                        beamAccent.copy(alpha = 0.16f * ambientPulse * p),
                        beamAccent.copy(alpha = 0.04f * p),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = (w * 0.65f).coerceAtLeast(120f),
                ),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        beamAccent.copy(alpha = 0.52f * ambientPulse),
                        Color.Transparent,
                    ),
                    center = currentFocus,
                    radius = 40.dp.toPx(),
                ),
                radius = 40.dp.toPx(),
                center = currentFocus,
            )
        }
    }
}

/**
 * 全屏 12 人围桌 Live2D 舞台（选择「皮套舞台」时独占整块桌面：隐藏左右双列与发言消息列表）：
 * 1. 画布横跨全屏宽 × 整区高度，给足全身 Live2D 表现空间；
 * 2. 顶部悬浮「模式切换胶囊 + 12 席圆桌机位罗盘」：切人时镜头光束围绕圆桌旋转，并触发 3D 甩镜转场；
 * 3. 思考中不隐藏皮套，切换为 `THINKING` 动作 + `F06` 思考神态；空闲时展示待机呼吸动作。
 */
@Composable
internal fun RoundTableStagePane(
    spotlight: TableSpotlight?,
    previousSeat: Int?,
    motion: TableCameraMotion,
    seats: List<UIWerewolfSeatLive>,
    waiting: UIWerewolfWaiting?,
    lineCount: Int,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    onSelectMode: (TableCenterMode) -> Unit,
    onSeatClick: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val orderedSeats = remember(seats) { seats.sortedBy { it.seat } }
    val density = LocalDensity.current.density

    // 记录最近一次登台的皮套作为待机代理，确保思考或等待期间画面不断档
    var lastSkinnedSeat by remember { mutableStateOf<UIWerewolfSeatLive?>(null) }
    LaunchedEffect(spotlight?.seat?.seat, spotlight?.seat?.skinModelPath) {
        val s = spotlight?.seat
        if (s != null && !s.skinModelPath.isNullOrBlank()) {
            lastSkinnedSeat = s
        }
    }
    val standbyProxySeat = remember(orderedSeats, lastSkinnedSeat) {
        lastSkinnedSeat?.let { prev -> orderedSeats.firstOrNull { it.seat == prev.seat && !it.skinModelPath.isNullOrBlank() } }
            ?: orderedSeats.firstOrNull { it.alive && !it.skinModelPath.isNullOrBlank() }
            ?: orderedSeats.firstOrNull { !it.skinModelPath.isNullOrBlank() }
    }

    // 把当前应呈现的舞台焦点归并为「真实聚光」或「待机/思考代理」
    val effectiveSpotlight = spotlight ?: standbyProxySeat?.let { proxy ->
        TableSpotlight(
            seat = proxy,
            text = "",
            isActivelySpeaking = false,
            isStreaming = false,
            hiddenLineIndex = null,
            hideStreamingBubble = false,
            isThinking = waiting != null,
            statusLabel = waiting?.actionLabel ?: "待机观局中",
        )
    }

    var renderedSpotlight by remember { mutableStateOf(effectiveSpotlight) }
    var renderedSeat by remember { mutableStateOf(effectiveSpotlight?.seat?.seat) }
    val camOffsetX = remember { Animatable(0f) }
    val camOffsetY = remember { Animatable(0f) }
    val camScale = remember { Animatable(1f) }
    val camAlpha = remember { Animatable(1f) }
    val camSweepFlash = remember { Animatable(0f) }

    val targetSeat = effectiveSpotlight?.seat?.seat
    LaunchedEffect(targetSeat, effectiveSpotlight?.seat?.skinModelPath, effectiveSpotlight == null) {
        val changed = renderedSeat != targetSeat ||
            renderedSpotlight?.seat?.skinModelPath != effectiveSpotlight?.seat?.skinModelPath
        if (changed) {
            val dir = if (targetSeat != null) {
                TableCameraMath.whipDirection(motion, targetSeat)
            } else {
                1f
            }
            val panY = motion.panY.coerceIn(-1f, 1f)
            val pullScale = if (motion.isCrossTable) 0.78f else 0.86f
            val outMs = if (motion.isCrossTable) 190 else 150
            val inMs = if (motion.isCrossTable) 380 else 300

            coroutineScope {
                launch { camOffsetX.animateTo(-dir, tween(outMs, easing = FastOutSlowInEasing)) }
                launch { camOffsetY.animateTo(-panY * 0.45f, tween(outMs, easing = FastOutSlowInEasing)) }
                launch { camScale.animateTo(pullScale, tween(outMs, easing = FastOutSlowInEasing)) }
                launch { camAlpha.animateTo(0f, tween(outMs - 20)) }
                launch { camSweepFlash.animateTo(1f, tween(outMs)) }
            }

            renderedSpotlight = effectiveSpotlight
            renderedSeat = targetSeat

            camOffsetX.snapTo(dir)
            camOffsetY.snapTo(panY * 0.45f)
            camScale.snapTo(pullScale)
            coroutineScope {
                launch { camAlpha.animateTo(1f, tween(240)) }
                launch { camOffsetX.animateTo(0f, tween(inMs, easing = FastOutSlowInEasing)) }
                launch { camOffsetY.animateTo(0f, tween(inMs, easing = FastOutSlowInEasing)) }
                launch { camScale.animateTo(1.0f, tween(inMs, easing = FastOutSlowInEasing)) }
                launch { camSweepFlash.animateTo(0f, tween(inMs)) }
            }
        } else {
            renderedSpotlight = effectiveSpotlight
        }
    }

    val stageBgBrush = Brush.verticalGradient(
        colors = if (night) {
            listOf(Color(0x5212162E), Color(0x8A0D1022))
        } else {
            listOf(Color(0x3DF7F2E7), Color(0x70EEE5D4))
        }
    )
    val sweepColor = if (night) Color(0xFFE5B869) else Color(0xFF38BDF8)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(stageBgBrush)
    ) {
        val active = renderedSpotlight
        val stageContentModifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                cameraDistance = 16f * density
                translationX = camOffsetX.value * size.width * 0.48f
                translationY = camOffsetY.value * size.height * 0.12f - abs(camOffsetX.value) * 6.dp.toPx()
                rotationY = camOffsetX.value * 24f
                rotationZ = -camOffsetX.value * 2.5f
                scaleX = camScale.value
                scaleY = camScale.value
                alpha = camAlpha.value
            }

        when {
            active != null && active.hasSkin -> {
                SkinnedSpeakerContent(
                    spotlight = active,
                    night = night,
                    textColor = textColor,
                    dimColor = dimColor,
                    modifier = stageContentModifier,
                )
            }
            active != null -> {
                AvatarSpeakerContent(
                    spotlight = active,
                    night = night,
                    textColor = textColor,
                    dimColor = dimColor,
                    modifier = stageContentModifier,
                )
            }
        }

        // 甩镜瞬间桌面掠光
        val flashAlpha = camSweepFlash.value * 0.24f
        if (flashAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                sweepColor.copy(alpha = flashAlpha),
                                Color.Transparent,
                            )
                        )
                    )
            )
        }

        // 顶部悬浮 HUD：互斥开关 + 12 席圆桌机位罗盘
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            CenterModeToggle(
                mode = TableCenterMode.SKIN_STAGE,
                lineCount = lineCount,
                hasActiveSkinSpeaker = spotlight?.hasSkin == true,
                night = night,
                textColor = textColor,
                dimColor = dimColor,
                onSelect = onSelectMode,
            )
            RoundTableCameraDial(
                seats = orderedSeats,
                focusedSeat = effectiveSpotlight?.seat?.seat,
                previousSeat = previousSeat,
                motion = motion,
                isSpeaking = effectiveSpotlight?.isActivelySpeaking == true,
                isThinking = effectiveSpotlight?.isThinking == true,
                night = night,
                textColor = textColor,
                dimColor = dimColor,
                onSeatClick = onSeatClick,
            )
        }
    }
}

/**
 * 12 席圆桌机位罗盘：实时展示圆桌视角、可点击查看任意座位档案，并在换人时按最短圆弧把相机扇区转到新座位。
 */
@Composable
private fun RoundTableCameraDial(
    seats: List<UIWerewolfSeatLive>,
    focusedSeat: Int?,
    previousSeat: Int?,
    motion: TableCameraMotion,
    isSpeaking: Boolean,
    isThinking: Boolean,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    onSeatClick: ((Int) -> Unit)? = null,
) {
    val total = seats.size.coerceAtLeast(2)
    val initialAngle = focusedSeat?.let { TableCameraMath.roundTableAngleDeg(it, total) } ?: -90f
    var continuousTargetAngle by remember { mutableFloatStateOf(initialAngle) }
    LaunchedEffect(focusedSeat, total) {
        if (focusedSeat != null) {
            val targetDeg = TableCameraMath.roundTableAngleDeg(focusedSeat, total)
            continuousTargetAngle += TableCameraMath.shortestAngleDelta(continuousTargetAngle, targetDeg)
        }
    }
    val animatedAngle by animateFloatAsState(
        targetValue = continuousTargetAngle,
        animationSpec = tween(durationMillis = if (motion.isCrossTable) 480 else 340, easing = FastOutSlowInEasing),
        label = "camera_orbit_angle",
    )

    val accent = if (night) Color(0xFFE5B869) else Color(0xFF0EA5E9)
    val cardBg = if (night) Color(0xA815172C) else Color(0xBDFFFBF2)
    val border = if (night) Color(0x45E5B869) else Color(0x30364D7C)
    val focusSeatObj = seats.firstOrNull { it.seat == focusedSeat }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cardBg)
            .border(0.75.dp, border, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Canvas(modifier = Modifier.size(width = 62.dp, height = 42.dp)) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val rx = size.width * 0.40f
                val ry = size.height * 0.38f

                drawOval(
                    color = border.copy(alpha = 0.65f),
                    topLeft = Offset(cx - rx, cy - ry),
                    size = Size(rx * 2f, ry * 2f),
                    style = Stroke(width = 1.dp.toPx()),
                )

                if (focusedSeat != null) {
                    val arcRadius = rx.coerceAtLeast(ry) * 1.15f
                    drawArc(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accent.copy(alpha = if (isSpeaking) 0.50f else 0.28f),
                                accent.copy(alpha = 0.06f),
                                Color.Transparent,
                            ),
                            center = Offset(cx, cy),
                            radius = arcRadius,
                        ),
                        startAngle = animatedAngle - 22f,
                        sweepAngle = 44f,
                        useCenter = true,
                        topLeft = Offset(cx - arcRadius, cy - arcRadius),
                        size = Size(arcRadius * 2f, arcRadius * 2f),
                    )
                    val rad = animatedAngle * PI.toFloat() / 180f
                    val aimX = cx + cos(rad) * rx
                    val aimY = cy + sin(rad) * ry
                    drawLine(
                        color = accent.copy(alpha = 0.92f),
                        start = Offset(cx, cy),
                        end = Offset(aimX, aimY),
                        strokeWidth = 1.6.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }

                drawCircle(
                    color = accent.copy(alpha = if (focusedSeat != null) 0.9f else 0.45f),
                    radius = 2.4.dp.toPx(),
                    center = Offset(cx, cy),
                )

                seats.forEach { seat ->
                    val angleRad = TableCameraMath.roundTableAngleDeg(seat.seat, total) * PI.toFloat() / 180f
                    val px = cx + cos(angleRad) * rx
                    val py = cy + sin(angleRad) * ry
                    val isCurrent = seat.seat == focusedSeat
                    val hasSkin = !seat.skinModelPath.isNullOrBlank()
                    val dotColor = when {
                        isCurrent -> accent
                        !seat.alive -> dimColor.copy(alpha = 0.22f)
                        hasSkin -> accent.copy(alpha = 0.65f)
                        else -> dimColor.copy(alpha = 0.45f)
                    }
                    drawCircle(
                        color = dotColor,
                        radius = if (isCurrent) 3.5.dp.toPx() else if (hasSkin) 2.2.dp.toPx() else 1.7.dp.toPx(),
                        center = Offset(px, py),
                    )
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val header = when {
                    focusSeatObj != null && previousSeat != null && previousSeat != focusSeatObj.seat ->
                        "镜头转向：${previousSeat}号 → ${focusSeatObj.seat}号 ${focusSeatObj.name}"
                    focusSeatObj != null ->
                        "镜头聚焦：${focusSeatObj.seat}号 ${focusSeatObj.name}"
                    else -> "圆桌机位待命"
                }
                Text(
                    text = header,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = when {
                    focusSeatObj != null && isThinking ->
                        "思考酝酿中 · 皮套思考态${if (!focusSeatObj.skinModelPath.isNullOrBlank()) "" else "（代理）"}"
                    focusSeatObj != null && isSpeaking && !focusSeatObj.skinModelPath.isNullOrBlank() ->
                        "Live2D 发言演出中${if (motion.isCrossTable) " · 跨桌摇镜" else ""}"
                    focusSeatObj != null && !focusSeatObj.skinModelPath.isNullOrBlank() ->
                        "待机呼吸中 · 点击下方座位号可看档案"
                    focusSeatObj != null ->
                        "该席位未配皮套 · 聚焦发言"
                    else -> "等待下一位发言"
                }
                Text(
                    text = sub,
                    fontSize = 10.sp,
                    color = dimColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // 12 席微缩号牌条：全屏舞台下依然一目了然谁在场、谁有皮套、谁在发言，点击可看档案
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            seats.forEach { seat ->
                val isCurrent = seat.seat == focusedSeat
                val isSkinned = !seat.skinModelPath.isNullOrBlank()
                val chipBg = when {
                    isCurrent -> accent
                    !seat.alive -> dimColor.copy(alpha = 0.12f)
                    isSkinned -> accent.copy(alpha = 0.18f)
                    else -> textColor.copy(alpha = 0.08f)
                }
                val chipTextColor = when {
                    isCurrent -> if (night) Color(0xFF1A140D) else Color.White
                    !seat.alive -> dimColor.copy(alpha = 0.42f)
                    isSkinned -> accent
                    else -> textColor.copy(alpha = 0.78f)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(chipBg)
                        .then(
                            if (onSeatClick != null) Modifier.clickable { onSeatClick(seat.seat) } else Modifier
                        )
                        .padding(vertical = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = seat.seat.toString(),
                        fontSize = 9.5.sp,
                        fontWeight = if (isCurrent || isSkinned) FontWeight.Bold else FontWeight.Medium,
                        color = chipTextColor,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun SkinnedSpeakerContent(
    spotlight: TableSpotlight,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    modifier: Modifier = Modifier,
) {
    val skinPath = spotlight.seat.skinModelPath ?: return
    val expressionCode = remember(spotlight.text, spotlight.isThinking, spotlight.isActivelySpeaking) {
        when {
            spotlight.isThinking -> "F06"
            spotlight.text.isNotBlank() -> Live2DSpeechCue.expressionCode(spotlight.text)
            else -> "F01"
        }
    }
    val actionCode = remember(spotlight.text, spotlight.isThinking, spotlight.isActivelySpeaking) {
        when {
            spotlight.isThinking -> Live2DAction.THINKING.jsValue
            spotlight.isActivelySpeaking -> Live2DSpeechCue.actionCode(spotlight.text, speaking = true)
            else -> Live2DAction.IDLE.jsValue
        }
    }
    val accent = if (night) Color(0xFFE5B869) else Color(0xFF0EA5E9)

    Box(modifier = modifier) {
        UILive2DCanvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 64.dp),
            expressionCode = expressionCode,
            speaking = spotlight.isActivelySpeaking,
            actionCode = actionCode,
            framing = Live2DFraming.FULL,
            modelPath = skinPath,
        )

        SpeakerCaptionBar(
            seat = spotlight.seat,
            text = spotlight.text,
            isActivelySpeaking = spotlight.isActivelySpeaking,
            isThinking = spotlight.isThinking,
            statusLabel = spotlight.statusLabel,
            accent = accent,
            night = night,
            textColor = textColor,
            dimColor = dimColor,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun AvatarSpeakerContent(
    spotlight: TableSpotlight,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    modifier: Modifier = Modifier,
) {
    val accent = if (night) Color(0xFFE5B869) else Color(0xFF0EA5E9)
    Box(modifier = modifier.padding(top = 110.dp, bottom = 12.dp, start = 16.dp, end = 16.dp)) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .padding(bottom = 64.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f))
                    .border(
                        width = 2.dp,
                        color = accent.copy(alpha = if (spotlight.isActivelySpeaking) 0.9f else 0.45f),
                        shape = CircleShape,
                    )
                    .padding(7.dp),
                contentAlignment = Alignment.Center,
            ) {
                UIAvatar(
                    name = spotlight.seat.name,
                    avatarPath = spotlight.seat.avatarPath,
                    size = 88.dp,
                    shape = CircleShape,
                )
            }
            Text(
                text = "${spotlight.seat.seat}号 · ${spotlight.seat.name}",
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                color = textColor,
            )
            Text(
                text = if (spotlight.isThinking) {
                    "💭 ${spotlight.statusLabel ?: "正在思考中…"}"
                } else {
                    "未配置 Live2D 皮套"
                },
                fontSize = 11.5.sp,
                color = dimColor,
            )
        }

        SpeakerCaptionBar(
            seat = spotlight.seat,
            text = spotlight.text,
            isActivelySpeaking = spotlight.isActivelySpeaking,
            isThinking = spotlight.isThinking,
            statusLabel = spotlight.statusLabel,
            accent = accent,
            night = night,
            textColor = textColor,
            dimColor = dimColor,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun SpeakerCaptionBar(
    seat: UIWerewolfSeatLive,
    text: String,
    isActivelySpeaking: Boolean,
    isThinking: Boolean,
    statusLabel: String?,
    accent: Color,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        if (night) Color(0xBA0B0F24) else Color(0xBAF6F1E6),
                        if (night) Color(0xE80A0D1F) else Color(0xE0EFE7D8),
                    )
                )
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            isActivelySpeaking -> accent
                            isThinking -> accent.copy(alpha = 0.72f)
                            else -> dimColor.copy(alpha = 0.55f)
                        }
                    )
            )
            Text(
                text = "${seat.seat}号 · ${seat.name}",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = when {
                    isActivelySpeaking -> "发言中"
                    isThinking -> statusLabel ?: "思考中"
                    else -> statusLabel ?: "待机"
                },
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isActivelySpeaking || isThinking) accent else dimColor,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(accent.copy(alpha = if (isActivelySpeaking || isThinking) 0.16f else 0.08f))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            )
            seat.roleLabel?.let { role ->
                Text(
                    text = role,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (night) Color(0xFFE5B869) else Color(0xFFC84B2A),
                )
            }
        }
        if (text.isNotBlank()) {
            val tailText = remember(text) {
                val clean = text.replace('\n', ' ').trim()
                if (clean.length > 108) "…" + clean.takeLast(106) else clean
            }
            Text(
                text = tailText,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = textColor.copy(alpha = 0.94f),
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
