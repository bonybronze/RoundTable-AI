package com.ui.werewolf

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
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
import com.ui.common.UIMarkdownText
import com.ui.common.live2d.Live2DAction
import com.ui.common.live2d.Live2DFraming
import com.ui.common.live2d.Live2DHeadAnchor
import com.ui.common.live2d.Live2DSpeechCue
import com.ui.common.live2d.MangaSideBubbles
import com.ui.common.live2d.UILive2DCanvas
import com.ui.common.live2d.tailThoughtSnippet
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGlassStroke
import com.ui.common.theme.UIGlassSurfaceStrong
import com.ui.werewolf.data.UIWerewolfLine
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

/**
 * 牌桌中区互斥展示模式：
 * - [SKIN_STAGE]：全幅 Live2D 舞台铺在双列座位背后，同时隐藏完整长消息流（可按需呼出「本轮发言」浮层）；
 * - [MESSAGE_LIST]：隐藏 Live2D 皮套舞台，恢复中间完整历史发言消息列表。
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

/** 统计当前天数/本轮记录条数，用于皮套模式下「本轮发言」快捷开关角标。 */
internal fun countCurrentRoundLines(live: UIWerewolfLive): Int =
    live.lines.count { it.day == live.day }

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
    val emotion: String? = null,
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

internal data class StagePlaybackState(
    val queuedAfterCount: Int = 0,
    val holdProgress: Float? = null,
    val isHolding: Boolean = false,
    val isPaused: Boolean = false,
    val onTogglePause: (() -> Unit)? = null,
    val onNextSpeech: (() -> Unit)? = null,
)

internal fun UIWerewolfLine.isStageSpeech(): Boolean =
    seat != null &&
        text.isNotBlank() &&
        (kind == UIWerewolfLineKind.SPEECH || kind == UIWerewolfLineKind.PRIVATE)

internal fun nextPendingStageSpeech(
    lines: List<UIWerewolfLine>,
    consumedUpToIndex: Int,
    speechBusy: Boolean,
    isReplay: Boolean,
    maskedNight: Boolean,
    finished: Boolean,
): UIWerewolfLine? {
    if (speechBusy || isReplay || maskedNight || finished) return null
    return lines.firstOrNull { it.index > consumedUpToIndex && it.isStageSpeech() }
}

internal fun countTrailingPendingSpeeches(
    lines: List<UIWerewolfLine>,
    currentLineIndex: Int,
): Int = lines.count { it.index > currentLineIndex && it.isStageSpeech() }

/**
 * 计算发言落定后的阅读停留时长：根据字数动态延长，确保观众能从容读完再切到下一位。
 */
internal fun computeSpeechHoldDurationMs(text: String, afterTts: Boolean = false): Long {
    val cleanLen = text.replace(Regex("\\s+"), "").length
    return if (afterTts) {
        (3800L + cleanLen * 20L).coerceIn(4200L, 7500L)
    } else {
        (5500L + cleanLen * 65L).coerceIn(7500L, 16000L)
    }
}

private fun resolveHeldSeatSpotlight(
    live: UIWerewolfLive,
    holdSeat: Int?,
    holdLineIndex: Int?,
): TableSpotlight? {
    if (holdSeat == null || holdLineIndex == null) return null
    val seat = live.seats.firstOrNull { it.seat == holdSeat } ?: return null
    val line = live.lines.firstOrNull { it.index == holdLineIndex } ?: return null
    if (line.seat != holdSeat) return null
    val skinned = !seat.skinModelPath.isNullOrBlank()
    return TableSpotlight(
        seat = seat,
        text = line.text,
        isActivelySpeaking = false,
        isStreaming = false,
        hiddenLineIndex = if (skinned) line.index else null,
        hideStreamingBubble = false,
        isThinking = false,
        statusLabel = "发言阅读",
        emotion = line.emotion,
    )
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
    if (live.finished || live.waiting?.maskedNight == true) return null
    if (live.turn != null) return resolveHeldSeatSpotlight(live, holdSeat, holdLineIndex)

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
            emotion = streaming.emotion,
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
            emotion = activeLine?.emotion,
        )
    }

    // 3. 发言落定后的阅读停留期：让玩家完整看清气泡内容后再切换到下一位思考
    resolveHeldSeatSpotlight(live, holdSeat, holdLineIndex)?.let { return it }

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

    // 5. 白天/观战可见的活跃席位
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
 * 牌桌中区顶部的互斥模式控制条：
 * - 主切换：「皮套舞台 | 发言列表 N」二选一，选谁另一个即隐藏；
 * - 处于「皮套舞台」时附带「本轮发言」开关，一键在舞台上方浮层浏览本轮完整发言而不退出皮套。
 */
@Composable
internal fun TableCenterControls(
    mode: TableCenterMode,
    lineCount: Int,
    roundLineCount: Int,
    showRoundSpeeches: Boolean,
    hasActiveSkinSpeaker: Boolean,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    onSelectMode: (TableCenterMode) -> Unit,
    onToggleRoundSpeeches: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillShape = RoundedCornerShape(50)
    val trackBg = if (night) Color(0xCC151226) else Color(0xEBEEE7D8)
    val trackBorder = if (night) Color(0x52E5B869) else Color(0x3B364D7C)
    val selectedBg = if (night) Color(0xFFE5B869) else Color(0xFF0EA5E9)
    val selectedTextColor = if (night) Color(0xFF1A140D) else Color.White

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(
            modifier = Modifier
                .clip(pillShape)
                .background(trackBg)
                .border(0.75.dp, trackBorder, pillShape)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModeTabChip(
                label = "形象模式",
                showLiveDot = hasActiveSkinSpeaker,
                selected = mode == TableCenterMode.SKIN_STAGE,
                selectedBg = selectedBg,
                selectedTextColor = selectedTextColor,
                idleTextColor = textColor.copy(alpha = 0.82f),
                dotColor = if (mode == TableCenterMode.SKIN_STAGE) selectedTextColor else selectedBg,
                onClick = { onSelectMode(TableCenterMode.SKIN_STAGE) },
            )
            ModeTabChip(
                label = if (lineCount > 0) "发言列表 $lineCount" else "发言列表",
                showLiveDot = false,
                selected = mode == TableCenterMode.MESSAGE_LIST,
                selectedBg = selectedBg,
                selectedTextColor = selectedTextColor,
                idleTextColor = dimColor.coerceVisibleOn(textColor),
                dotColor = selectedBg,
                onClick = { onSelectMode(TableCenterMode.MESSAGE_LIST) },
            )
        }

        if (mode == TableCenterMode.SKIN_STAGE) {
            val btnBg = if (showRoundSpeeches) {
                selectedBg.copy(alpha = if (night) 0.24f else 0.16f)
            } else {
                trackBg.copy(alpha = 0.82f)
            }
            val btnBorder = if (showRoundSpeeches) selectedBg.copy(alpha = 0.72f) else trackBorder
            val btnTextColor = if (showRoundSpeeches) selectedBg else textColor.copy(alpha = 0.86f)
            val label = buildString {
                append(if (showRoundSpeeches) "收起本轮发言" else "显示本轮发言")
                if (roundLineCount > 0) append(" ($roundLineCount)")
            }
            Text(
                text = label,
                fontSize = 10.5.sp,
                fontWeight = if (showRoundSpeeches) FontWeight.SemiBold else FontWeight.Medium,
                color = btnTextColor,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .clip(pillShape)
                    .background(btnBg)
                    .border(0.7.dp, btnBorder, pillShape)
                    .clickable(onClick = onToggleRoundSpeeches)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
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
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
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
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) selectedTextColor else idleTextColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * 皮套模式下的「本轮发言」半透明浮层面板，直接复用 `Feed(currentRoundOnly = true)` 渲染本天发言与正在说的话。
 */
@Composable
internal fun RoundSpeechOverlayCard(
    live: UIWerewolfLive,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    surface: Color,
    resolvedStreamingOverride: UIWerewolfStreaming?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardShape = RoundedCornerShape(16.dp)
    val bg = if (night) Color(0xCC14172B) else Color(0xDDFBF7EE)
    val border = if (night) Color(0x4DE5B869) else Color(0x33364D7C)
    val accent = if (night) Color(0xFFE5B869) else Color(0xFF0EA5E9)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .clip(cardShape)
            .background(bg)
            .border(0.8.dp, border, cardShape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (night) Color(0x33E5B869) else Color(0x1A0EA5E9))
                .padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "第 ${live.day} ${if (live.night) "夜" else "天"} · 本轮发言",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = textColor,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "收起",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onClose)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        Feed(
            live = live,
            night = night,
            textColor = textColor,
            dimColor = dimColor,
            surface = surface,
            resolvedStreamingOverride = resolvedStreamingOverride,
            hiddenLineIndex = null,
            hideStreamingBubble = false,
            currentRoundOnly = true,
            hasActiveSpotlight = false,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        )
    }
}

/**
 * 12 人共享圆桌与发言切换聚光束（沿着真实左右两列座位之间投出圆桌桌面弧线与慢速扫镜聚光）。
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
    val beamEasing = remember { CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
    LaunchedEffect(focusedSeat) {
        if (focusedSeat != null) {
            beamProgress.snapTo(0f)
            beamProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 1050, easing = beamEasing),
            )
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "table_beam_pulse")
    val ambientPulse by pulseTransition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "ambient_pulse",
    )

    val beamAccent = if (night) Color(0xFFE5B869) else Color(0xFF38BDF8)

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

            val center = Offset(w * 0.5f, h * 0.46f)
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
                            beamAccent.copy(alpha = (1f - p) * 0.62f),
                            beamAccent.copy(alpha = 0.90f),
                        ),
                        start = fromPt,
                        end = currentFocus,
                    ),
                    style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round),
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
                        beamAccent.copy(alpha = 0.54f * ambientPulse),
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
 * 全屏 12 人围桌 Live2D 背景舞台（铺满整个 `SeatColumns` 底层，复用真实左右双列头像与思考气泡）：
 * 1. 画布占满 100% 屏幕宽度与牌桌高度，不受左右侧栏挤压；
 * 2. 换人时以更舒缓、有分量的 3D 圆桌甩镜推拉镜头切换（约 1.1s~1.25s）；
 * 3. 思考中不隐藏皮套，切换为 `THINKING` 动作 + `F06` 思考神态；空闲时维持 `IDLE` 待机呼吸。
 */
@Composable
internal fun RoundTableStagePane(
    spotlight: TableSpotlight?,
    motion: TableCameraMotion,
    seats: List<UIWerewolfSeatLive>,
    streaming: UIWerewolfStreaming?,
    waiting: UIWerewolfWaiting?,
    playback: StagePlaybackState = StagePlaybackState(),
    hideSkinBubbles: Boolean = false,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    modifier: Modifier = Modifier,
) {
    val orderedSeats = remember(seats) { seats.sortedBy { it.seat } }
    val settleEasing = remember { CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f) }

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

    // 只在「切换座位/换皮套」瞬间保留旧角色做舒缓叠化切换；同一座位内的思考→吐字→阅读实时透传
    var lastStableSpotlight by remember { mutableStateOf(effectiveSpotlight) }
    var displaySeat by remember { mutableStateOf(effectiveSpotlight?.seat?.seat) }
    var displaySkin by remember { mutableStateOf(effectiveSpotlight?.seat?.skinModelPath) }
    var outgoingSpotlight by remember { mutableStateOf<TableSpotlight?>(null) }
    SideEffect {
        if (outgoingSpotlight == null && effectiveSpotlight?.seat?.seat == displaySeat) {
            lastStableSpotlight = effectiveSpotlight
        }
    }
    val camOffsetX = remember { Animatable(0f) }
    val camScale = remember { Animatable(1f) }
    val camAlpha = remember { Animatable(1f) }

    val targetSeat = effectiveSpotlight?.seat?.seat
    val targetSkin = effectiveSpotlight?.seat?.skinModelPath
    LaunchedEffect(targetSeat, targetSkin) {
        val changed = displaySeat != targetSeat || displaySkin != targetSkin
        if (changed) {
            val prevSeatNum = displaySeat
            outgoingSpotlight = lastStableSpotlight
                ?.takeIf { it.seat.seat == prevSeatNum }
                ?.copy(isActivelySpeaking = false, isStreaming = false, isThinking = false)
                ?: prevSeatNum?.let { seatNum ->
                    orderedSeats.firstOrNull { it.seat == seatNum }?.let { seatObj ->
                        TableSpotlight(
                            seat = seatObj,
                            text = "",
                            isActivelySpeaking = false,
                            isStreaming = false,
                            hiddenLineIndex = null,
                            hideStreamingBubble = false,
                        )
                    }
                }
            val prevIdx = prevSeatNum?.let { s -> orderedSeats.indexOfFirst { it.seat == s } } ?: -1
            val nextIdx = targetSeat?.let { s -> orderedSeats.indexOfFirst { it.seat == s } } ?: -1
            val dir = when {
                prevIdx >= 0 && nextIdx >= 0 && prevIdx != nextIdx -> sign((nextIdx - prevIdx).toFloat())
                targetSeat != null -> TableCameraMath.whipDirection(motion, targetSeat)
                else -> 1f
            }

            // 第一拍：轻柔淡出并略微退让
            coroutineScope {
                launch { camOffsetX.animateTo(-dir, tween(240, easing = FastOutSlowInEasing)) }
                launch { camScale.animateTo(0.96f, tween(240, easing = FastOutSlowInEasing)) }
                launch { camAlpha.animateTo(0f, tween(220)) }
            }

            outgoingSpotlight = null
            displaySeat = targetSeat
            displaySkin = targetSkin

            // 第二拍：顺着座位条方向轻滑定格进入新发言人（无夸张 3D 甩镜与闪屏）
            camOffsetX.snapTo(dir)
            camScale.snapTo(0.96f)
            coroutineScope {
                launch { camAlpha.animateTo(1f, tween(420, easing = settleEasing)) }
                launch { camOffsetX.animateTo(0f, tween(520, easing = settleEasing)) }
                launch { camScale.animateTo(1.0f, tween(520, easing = settleEasing)) }
            }
        }
    }

    val stageBgBrush = Brush.verticalGradient(
        colors = if (night) {
            listOf(Color(0x4212162E), Color(0x780D1022))
        } else {
            listOf(Color(0x2EF7F2E7), Color(0x5CEEE5D4))
        }
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(stageBgBrush)
    ) {
        val active = outgoingSpotlight ?: effectiveSpotlight
        val activePlayback = if (outgoingSpotlight != null) StagePlaybackState() else playback
        val stageContentModifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationX = camOffsetX.value * size.width * 0.11f
                scaleX = camScale.value
                scaleY = camScale.value
                alpha = camAlpha.value
            }

        when {
            active != null && active.hasSkin -> {
                SkinnedSpeakerContent(
                    spotlight = active,
                    streamingReasoning = streaming?.takeIf { it.seat == active.seat.seat }?.reasoning.orEmpty(),
                    playback = activePlayback,
                    hideBubbles = hideSkinBubbles,
                    stageWidthPx = constraints.maxWidth,
                    stageHeightPx = constraints.maxHeight,
                    night = night,
                    textColor = textColor,
                    dimColor = dimColor,
                    modifier = stageContentModifier,
                )
            }
            active != null -> {
                AvatarSpeakerContent(
                    spotlight = active,
                    playback = activePlayback,
                    night = night,
                    textColor = textColor,
                    dimColor = dimColor,
                    modifier = stageContentModifier,
                )
            }
        }
    }
}

@Composable
private fun SkinnedSpeakerContent(
    spotlight: TableSpotlight,
    streamingReasoning: String,
    playback: StagePlaybackState,
    hideBubbles: Boolean,
    stageWidthPx: Int,
    stageHeightPx: Int,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    modifier: Modifier = Modifier,
) {
    val skinPath = spotlight.seat.skinModelPath ?: return
    val expressionCode = remember(spotlight.emotion, spotlight.text, spotlight.isThinking, spotlight.isActivelySpeaking) {
        when {
            spotlight.isThinking -> "F06"
            spotlight.text.isNotBlank() || !spotlight.emotion.isNullOrBlank() ->
                Live2DSpeechCue.expressionCode(explicitKey = spotlight.emotion, text = spotlight.text)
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

    var headAnchor by remember { mutableStateOf(Live2DHeadAnchor()) }
    var lastThought by remember(spotlight.seat.seat) { mutableStateOf("") }
    var recallDismissed by remember(spotlight.seat.seat) { mutableStateOf(false) }
    var showThoughtDialog by remember(spotlight.seat.seat) { mutableStateOf(false) }
    var speechDialogSnapshot by remember { mutableStateOf<Pair<String, String>?>(null) }
    LaunchedEffect(spotlight.seat.seat, streamingReasoning) {
        if (streamingReasoning.isNotBlank()) {
            lastThought = streamingReasoning
            recallDismissed = false
        }
    }
    val fullThought = when {
        streamingReasoning.isNotBlank() -> streamingReasoning
        lastThought.isNotBlank() -> lastThought
        else -> ""
    }
    val showThoughtItem = !hideBubbles &&
        (streamingReasoning.isNotBlank() || (lastThought.isNotBlank() && !recallDismissed))
    val replyContent = if (!hideBubbles) spotlight.text else ""

    Box(modifier = modifier) {
        UILive2DCanvas(
            modifier = Modifier.fillMaxSize(),
            expressionCode = expressionCode,
            speaking = spotlight.isActivelySpeaking,
            actionCode = actionCode,
            framing = Live2DFraming.HALF_BODY,
            modelPath = skinPath,
            onHeadAnchor = { headAnchor = it },
        )

        // 全宽舞台的左上角天空区充足，思考云朵与人物头部互不重叠
        AnimatedVisibility(
            visible = showThoughtItem,
            modifier = Modifier.fillMaxSize(),
            enter = fadeIn(tween(180)) + scaleIn(tween(200), initialScale = 0.88f),
            exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.92f),
        ) {
            MangaSideBubbles(
                stageWidthPx = stageWidthPx,
                stageHeightPx = stageHeightPx,
                headAnchor = headAnchor,
                isActivelyThinking = spotlight.isThinking || spotlight.text.isBlank(),
                showThoughtItem = showThoughtItem,
                thoughtSnippet = tailThoughtSnippet(fullThought, maxChars = 48),
                hasExpandableThought = fullThought.isNotBlank(),
                replyContent = "",
                isStreamingReply = false,
                onExpandThought = {
                    if (fullThought.isNotBlank()) showThoughtDialog = true
                },
                onDismissThoughtRecall = { recallDismissed = true },
                sideMarginDp = 12.dp,
                topMarginDp = 12.dp,
                bottomLimitRatio = 0.44f,
                minWidthDp = 76.dp,
                maxWidthDp = 112.dp,
                nightMode = night,
            )
        }

        // 底部视觉小说式全宽对白卡片：横屏读字舒适、绝不遮挡面部与口型，自带暂停与下一位控制
        StageDialogueDock(
            seat = spotlight.seat,
            text = replyContent,
            isActivelySpeaking = spotlight.isActivelySpeaking,
            isStreaming = spotlight.isStreaming && spotlight.isActivelySpeaking,
            isThinking = spotlight.isThinking,
            statusLabel = spotlight.statusLabel,
            playback = playback,
            accent = accent,
            night = night,
            textColor = textColor,
            dimColor = dimColor,
            onExpandSpeech = {
                if (replyContent.isNotBlank()) {
                    speechDialogSnapshot = "${spotlight.seat.seat}号 ${spotlight.seat.name} 的发言" to replyContent
                }
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }

    if (showThoughtDialog && fullThought.isNotBlank()) {
        AlertDialog(
            onDismissRequest = { showThoughtDialog = false },
            title = {
                Text(
                    text = "${spotlight.seat.seat}号 ${spotlight.seat.name} 的思考过程",
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (night) Color(0xFFF3ECE2) else UIFriendBarTitleColor,
                )
            },
            text = {
                Text(
                    text = fullThought,
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = if (night) Color(0xFFE3D8C8) else UIFriendBarTitleColor,
                )
            },
            confirmButton = {
                TextButton(onClick = { showThoughtDialog = false }) {
                    Text("关闭")
                }
            },
        )
    }

    speechDialogSnapshot?.let { (dialogTitle, dialogBody) ->
        AlertDialog(
            onDismissRequest = { speechDialogSnapshot = null },
            title = {
                Text(
                    text = dialogTitle,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (night) Color(0xFFF3ECE2) else UIFriendBarTitleColor,
                )
            },
            text = {
                Text(
                    text = dialogBody,
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    color = if (night) Color(0xFFE3D8C8) else UIFriendBarTitleColor,
                )
            },
            confirmButton = {
                TextButton(onClick = { speechDialogSnapshot = null }) {
                    Text("关闭")
                }
            },
        )
    }
}

@Composable
private fun AvatarSpeakerContent(
    spotlight: TableSpotlight,
    playback: StagePlaybackState,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    modifier: Modifier = Modifier,
) {
    val accent = if (night) Color(0xFFE5B869) else Color(0xFF0EA5E9)
    var speechDialogSnapshot by remember { mutableStateOf<Pair<String, String>?>(null) }

    Box(
        modifier = modifier.padding(
            start = 12.dp,
            end = 12.dp,
            top = 12.dp,
            bottom = 8.dp,
        )
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .padding(bottom = if (spotlight.text.isNotBlank()) 136.dp else 44.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(92.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f))
                    .border(
                        width = 2.dp,
                        color = accent.copy(alpha = if (spotlight.isActivelySpeaking) 0.9f else 0.45f),
                        shape = CircleShape,
                    )
                    .padding(6.dp),
                contentAlignment = Alignment.Center,
            ) {
                UIAvatar(
                    name = spotlight.seat.name,
                    avatarPath = spotlight.seat.avatarPath,
                    size = 78.dp,
                    shape = CircleShape,
                )
            }
            Text(
                text = "${spotlight.seat.seat}号 · ${spotlight.seat.name}",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = textColor,
            )
            Text(
                text = if (spotlight.isThinking) {
                    "💭 ${spotlight.statusLabel ?: "正在思考中…"}"
                } else {
                    "未配置 Live2D 形象"
                },
                fontSize = 11.5.sp,
                color = dimColor,
            )
        }

        StageDialogueDock(
            seat = spotlight.seat,
            text = spotlight.text,
            isActivelySpeaking = spotlight.isActivelySpeaking,
            isStreaming = spotlight.isStreaming && spotlight.isActivelySpeaking,
            isThinking = spotlight.isThinking,
            statusLabel = spotlight.statusLabel,
            playback = playback,
            accent = accent,
            night = night,
            textColor = textColor,
            dimColor = dimColor,
            onExpandSpeech = {
                if (spotlight.text.isNotBlank()) {
                    speechDialogSnapshot = "${spotlight.seat.seat}号 ${spotlight.seat.name} 的发言" to spotlight.text
                }
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        )
    }

    speechDialogSnapshot?.let { (dialogTitle, dialogBody) ->
        AlertDialog(
            onDismissRequest = { speechDialogSnapshot = null },
            title = {
                Text(
                    text = dialogTitle,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (night) Color(0xFFF3ECE2) else UIFriendBarTitleColor,
                )
            },
            text = {
                Text(
                    text = dialogBody,
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    color = if (night) Color(0xFFE3D8C8) else UIFriendBarTitleColor,
                )
            },
            confirmButton = {
                TextButton(onClick = { speechDialogSnapshot = null }) {
                    Text("关闭")
                }
            },
        )
    }
}

@Composable
private fun StageDialogueDock(
    seat: UIWerewolfSeatLive,
    text: String,
    isActivelySpeaking: Boolean,
    isStreaming: Boolean,
    isThinking: Boolean,
    statusLabel: String?,
    playback: StagePlaybackState,
    accent: Color,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    onExpandSpeech: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasSpeech = text.isNotBlank()
    val shape = RoundedCornerShape(18.dp)
    val bg = when {
        hasSpeech && night -> Color(0xDE14182B)
        hasSpeech -> Color(0xEDFBF7EE)
        night -> Color(0xB80E1226)
        else -> Color(0xD8F7F2E7)
    }
    val border = if (night) Color(0x66E5B869) else Color(0x3D364D7C)
    val scrollState = rememberScrollState()
    LaunchedEffect(text.length, isStreaming) {
        if (isStreaming) {
            scrollState.scrollTo(scrollState.maxValue)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(0.9.dp, border, shape)
            .padding(horizontal = 13.dp, vertical = if (hasSpeech) 10.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (hasSpeech && playback.isHolding && playback.holdProgress != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(accent.copy(alpha = 0.16f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(playback.holdProgress.coerceIn(0f, 1f))
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (playback.isPaused) Color(0xFFF59E0B) else accent.copy(alpha = 0.85f))
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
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
                            playback.isHolding -> accent.copy(alpha = 0.82f)
                            isThinking -> accent.copy(alpha = 0.65f)
                            else -> dimColor.copy(alpha = 0.55f)
                        }
                    )
            )
            Text(
                text = "${seat.seat}号 · ${seat.name}",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val stateText = when {
                isActivelySpeaking -> "发言中"
                playback.isHolding && playback.isPaused -> "已暂停"
                playback.isHolding -> "阅读停留"
                isThinking -> statusLabel ?: "思考中"
                else -> statusLabel ?: "待机"
            }
            Text(
                text = stateText,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isActivelySpeaking || isThinking || playback.isHolding) accent else dimColor,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(accent.copy(alpha = if (isActivelySpeaking || isThinking || playback.isHolding) 0.16f else 0.08f))
                    .padding(horizontal = 6.dp, vertical = 1.5.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(modifier = Modifier.weight(1f))

            if (playback.queuedAfterCount > 0) {
                Text(
                    text = "待读 ${playback.queuedAfterCount}",
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = dimColor,
                    maxLines = 1,
                )
            }
            if (hasSpeech && playback.isHolding && playback.onTogglePause != null) {
                Text(
                    text = if (playback.isPaused) "继续" else "暂停",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = textColor,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(accent.copy(alpha = 0.15f))
                        .clickable(onClick = playback.onTogglePause)
                        .padding(horizontal = 8.dp, vertical = 2.5.dp),
                )
            }
            if ((playback.isHolding || playback.queuedAfterCount > 0) && playback.onNextSpeech != null) {
                Text(
                    text = "下一位 ›",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(accent.copy(alpha = 0.16f))
                        .border(0.6.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(50))
                        .clickable(onClick = playback.onNextSpeech)
                        .padding(horizontal = 8.dp, vertical = 2.5.dp),
                )
            }
        }

        if (hasSpeech) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 42.dp, max = 160.dp)
                    .clickable(onClick = onExpandSpeech)
                    .verticalScroll(scrollState),
            ) {
                UIMarkdownText(
                    text = text,
                    color = if (night) Color(0xFFF3ECE2) else UIFriendBarTitleColor,
                    baseSize = 12.8.sp,
                    baseLineHeight = 18.5.sp,
                    trailing = if (isStreaming) "▌" else "",
                    maxLines = Int.MAX_VALUE,
                    overflow = TextOverflow.Clip,
                )
            }
        }
    }
}
