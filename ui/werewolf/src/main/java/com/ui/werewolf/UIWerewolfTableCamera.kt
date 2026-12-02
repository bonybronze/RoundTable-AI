package com.ui.werewolf

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.common.UIAvatar
import com.ui.common.live2d.Live2DFraming
import com.ui.common.live2d.Live2DSpeechCue
import com.ui.common.live2d.UILive2DCanvas
import com.ui.werewolf.data.UIWerewolfLineKind
import com.ui.werewolf.data.UIWerewolfLive
import com.ui.werewolf.data.UIWerewolfSeatLive
import com.ui.werewolf.data.UIWerewolfStreaming
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin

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
 * 当前牌桌中心镜头聚光到的发言席位状态。
 */
internal data class TableSpotlight(
    val seat: UIWerewolfSeatLive,
    val text: String,
    val isActivelySpeaking: Boolean,
    val isStreaming: Boolean,
    val hiddenLineIndex: Int?,
    val hideStreamingBubble: Boolean,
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
     * 计算环形牌桌上的方位角（度），用于度量跨桌转动角度。
     */
    fun roundTableAngleDeg(seat: Int, totalSeats: Int): Float {
        val pos = seatNormalizedPosition(seat, totalSeats)
        // 把 [-1..1] × [0..1] 映射到桌面中心为原点的极角（-180..180）
        val centeredY = (pos.y - 0.5f) * 2f
        return (kotlin.math.atan2(centeredY.toDouble(), pos.x.toDouble()) * 180.0 / PI).toFloat()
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
        // 同侧上下切席时也保留轻微向桌内偏转的横向镜头滑移，保证转场质感一致
        val panX = if (abs(rawDx) > 0.25f) {
            rawDx.coerceIn(-1f, 1f)
        } else {
            val dir = if (rawDy != 0f) sign(rawDy) * toPos.x else toPos.x
            (dir * 0.36f).coerceIn(-1f, 1f)
        }
        var deltaDeg = roundTableAngleDeg(toSeat, totalSeats) - roundTableAngleDeg(fromSeat, totalSeats)
        while (deltaDeg > 180f) deltaDeg -= 360f
        while (deltaDeg < -180f) deltaDeg += 360f

        return TableCameraMotion(
            panX = panX,
            panY = rawDy.coerceIn(-1f, 1f),
            angularSweepDeg = deltaDeg,
            isCrossTable = cross,
        )
    }
}

/**
 * 解析当前牌桌应聚焦的公开发言者（严格仅从已脱敏/过闸门的流式状态、朗读席位或可见行推导，绝不泄露夜间隐私）。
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
            )
        }
    }
    return null
}

/**
 * 12 人共享圆桌与发言切换聚光束：
 * - 在左右两列座位之间勾勒柔和透视圆桌轮廓，强化“围坐一桌”空间感；
 * - 切换发言人时发射一道从上一位座位滑向当前发言人座位的聚光轨迹。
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
        Canvas(
            modifier = Modifier.fillMaxSize()
        ) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            // 1. 淡淡的 12 人围桌桌面椭圆轮廓（贴在座位左右两列内缘之间，绝不干扰正文）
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

            // 2. 聚光转场轨迹：从上家座位中心穿过圆桌弧线，追到新发言人座位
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

            // anchors 存的是 positionInRoot()，减去当前容器的 positionInRoot() 即为精确本地坐标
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
                // 贝塞尔二次曲线：绕过桌心弧度转场，比直线干切更有“圆桌转向镜头”感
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
                    style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            // 桌心向当前发言人投出的柔和聚光锥
            val conePath = Path().apply {
                val dx = toPt.x - center.x
                val dy = toPt.y - center.y
                val len = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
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
            // 聚光亮点追踪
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
 * 12 座位镜头指示带：展示当前发言人相对于圆桌其余座位的位置，并在换人时伴随水平甩镜感过渡。
 */
@Composable
internal fun SpeakerCameraRibbon(
    spotlight: TableSpotlight,
    previousSeat: Int?,
    motion: TableCameraMotion,
    seats: List<UIWerewolfSeatLive>,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density
    val slide = remember { Animatable(0f) }
    val alphaAnim = remember { Animatable(1f) }
    LaunchedEffect(spotlight.seat.seat) {
        val startDir = if (motion.panX >= 0f) 1f else -1f
        slide.snapTo(startDir)
        alphaAnim.snapTo(0.2f)
        slide.animateTo(0f, tween(380, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(spotlight.seat.seat) {
        alphaAnim.animateTo(1f, tween(300))
    }

    val pillShape = RoundedCornerShape(50)
    val bg = if (night) Color(0xCC1E1814) else Color(0xEBFFFBF4)
    val border = if (night) Color(0x52E5B869) else Color(0x38364D7C)
    val accent = if (night) Color(0xFFE5B869) else Color(0xFF0284C7)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .graphicsLayer {
                cameraDistance = 12f * density
                translationX = slide.value * 44.dp.toPx()
                rotationY = slide.value * 12f
                alpha = alphaAnim.value
            }
            .clip(pillShape)
            .background(bg)
            .border(0.8.dp, border, pillShape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        UIAvatar(
            name = spotlight.seat.name,
            avatarPath = spotlight.seat.avatarPath,
            size = 20.dp,
            shape = CircleShape,
            modifier = Modifier.border(1.dp, accent, CircleShape),
        )
        Text(
            text = buildString {
                if (previousSeat != null && previousSeat != spotlight.seat.seat) {
                    append("${previousSeat}号")
                    append(if (motion.panX >= 0f) " ▸ " else " ◂ ")
                }
                append("${spotlight.seat.seat}号 ${spotlight.seat.name}")
            },
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        // 12 席微缩圆桌定位点
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            seats.sortedBy { it.seat }.forEach { s ->
                val isCurrent = s.seat == spotlight.seat.seat
                Box(
                    modifier = Modifier
                        .size(if (isCurrent) 6.dp else 3.5.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isCurrent -> accent
                                !s.alive -> dimColor.copy(alpha = 0.22f)
                                else -> dimColor.copy(alpha = 0.48f)
                            }
                        )
                )
            }
        }
    }
}

/**
 * 有皮套 AI 发言时在牌桌中央上演的 Live2D 镜头舞台：
 * - 单实例 WebView 热切不同模型（零多实例内存开销）；
 * - 每次更换发言人执行 3D 环桌甩镜转场（旧镜沿反方向推离 → 换皮 → 新镜带透视角度推入）；
 * - 发言内容不再渲染气泡框，改为底部毛玻璃电影式极简铭牌 + 字幕条。
 */
@Composable
internal fun SkinnedSpeakerStage(
    spotlight: TableSpotlight,
    motion: TableCameraMotion,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    modifier: Modifier = Modifier,
) {
    val targetSkin = spotlight.seat.skinModelPath ?: return
    val density = LocalDensity.current.density

    var displayedSkin by remember { mutableStateOf(targetSkin) }
    var displayedSeat by remember { mutableIntStateOf(spotlight.seat.seat) }

    val camOffset = remember { Animatable(0f) }
    val camAlpha = remember { Animatable(1f) }
    val camScale = remember { Animatable(1f) }

    // 两段式围桌甩镜切换：先按反方向甩出并隐去旧人，换皮后再按来向推入新人
    LaunchedEffect(spotlight.seat.seat, targetSkin) {
        val dir = when {
            motion.panX > 0.08f -> 1f
            motion.panX < -0.08f -> -1f
            else -> if (spotlight.seat.seat % 2 == 1) -1f else 1f
        }
        val seatChanged = displayedSeat != spotlight.seat.seat || displayedSkin != targetSkin
        if (seatChanged) {
            coroutineScope {
                launch { camOffset.animateTo(-dir, tween(170, easing = FastOutSlowInEasing)) }
                launch { camAlpha.animateTo(0f, tween(150)) }
            }
            displayedSkin = targetSkin
            displayedSeat = spotlight.seat.seat
            camOffset.snapTo(dir)
            camScale.snapTo(0.88f)
            coroutineScope {
                launch { camAlpha.animateTo(1f, tween(260)) }
                launch { camOffset.animateTo(0f, tween(340, easing = FastOutSlowInEasing)) }
                launch { camScale.animateTo(1.0f, tween(320, easing = FastOutSlowInEasing)) }
            }
        }
    }

    val expressionCode = remember(spotlight.text) { Live2DSpeechCue.expressionCode(spotlight.text) }
    val actionCode = remember(spotlight.text, spotlight.isActivelySpeaking) {
        Live2DSpeechCue.actionCode(spotlight.text, spotlight.isActivelySpeaking)
    }

    val stageBorder = if (night) Color(0x40E5B869) else Color(0x2E364D7C)
    val haloColor = if (night) Color(0x38E5B869) else Color(0x387DD3FC)
    val stageShape = RoundedCornerShape(18.dp)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .graphicsLayer {
                cameraDistance = 14f * density
                translationX = camOffset.value * size.width * 0.42f
                translationY = -abs(camOffset.value) * 8.dp.toPx()
                rotationY = camOffset.value * 14f
                scaleX = camScale.value
                scaleY = camScale.value
                alpha = camAlpha.value
            }
            .clip(stageShape)
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        haloColor,
                        if (night) Color(0x5212162E) else Color(0x38EEF5FF),
                        Color.Transparent,
                    )
                )
            )
            .border(0.75.dp, stageBorder, stageShape)
    ) {
        UILive2DCanvas(
            modifier = Modifier.fillMaxSize(),
            expressionCode = expressionCode,
            speaking = spotlight.isActivelySpeaking,
            actionCode = actionCode,
            framing = Live2DFraming.HALF_BODY,
            modelPath = displayedSkin,
        )

        // 底部极简电影字幕与席位铭牌（隐藏原本方正对话气泡，改由皮套配合轻字幕呈现）
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            if (night) Color(0x9E0B0F24) else Color(0x9EF6F1E6),
                            if (night) Color(0xD80A0D1F) else Color(0xD4EFE7D8),
                        )
                    )
                )
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            if (spotlight.isActivelySpeaking) {
                                if (night) Color(0xFFE5B869) else Color(0xFF0EA5E9)
                            } else {
                                dimColor.copy(alpha = 0.55f)
                            }
                        )
                )
                Text(
                    text = "${spotlight.seat.seat}号 · ${spotlight.seat.name}",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                spotlight.seat.roleLabel?.let { role ->
                    Text(
                        text = role,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (night) Color(0xFFE5B869) else Color(0xFFC84B2A),
                    )
                }
            }
            if (spotlight.text.isNotBlank()) {
                val tailText = remember(spotlight.text) {
                    val clean = spotlight.text.replace('\n', ' ').trim()
                    if (clean.length > 56) "…" + clean.takeLast(54) else clean
                }
                Text(
                    text = tailText,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = textColor.copy(alpha = 0.90f),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
