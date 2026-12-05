package com.ui.clocktower

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.clocktower.data.UIClocktowerBubble
import com.ui.clocktower.data.UIClocktowerBubbleKind
import com.ui.clocktower.data.UIClocktowerLiveBubble
import com.ui.clocktower.data.UIClocktowerSeat
import com.ui.clocktower.data.UIClocktowerTableState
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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.sign

/**
 * 钟楼牌桌中区互斥展示模式：
 * - [SKIN_STAGE]：全幅 Live2D / VRM 舞台铺在横向座位条下方，隐藏完整消息流（可按需呼出「本轮发言」浮层）；
 * - [MESSAGE_LIST]：隐藏舞台，恢复经典左右双列座位 + 中央发言列表。
 */
internal enum class ClocktowerCenterMode {
    SKIN_STAGE,
    MESSAGE_LIST,
}

internal fun resolveClocktowerCenterMode(
    hasAnySkin: Boolean,
    selected: ClocktowerCenterMode,
): ClocktowerCenterMode = if (hasAnySkin) selected else ClocktowerCenterMode.MESSAGE_LIST

internal fun countClocktowerRoundBubbles(state: UIClocktowerTableState): Int =
    state.bubbles.count { it.day == state.day }

internal fun UIClocktowerBubble.isStageSpeech(): Boolean =
    seat != null &&
        text.isNotBlank() &&
        (kind == UIClocktowerBubbleKind.SPEECH || kind == UIClocktowerBubbleKind.WHISPER)

internal data class ClocktowerStageSpeech(
    val index: Int,
    val bubble: UIClocktowerBubble,
)

internal fun nextPendingClocktowerStageSpeech(
    bubbles: List<UIClocktowerBubble>,
    consumedUpToIndex: Int,
    speechBusy: Boolean,
    maskedNight: Boolean,
    finished: Boolean,
): ClocktowerStageSpeech? {
    if (speechBusy || maskedNight || finished) return null
    for (i in (consumedUpToIndex + 1).coerceAtLeast(0)..bubbles.lastIndex) {
        val b = bubbles[i]
        if (b.isStageSpeech()) return ClocktowerStageSpeech(i, b)
    }
    return null
}

internal fun countTrailingClocktowerSpeeches(
    bubbles: List<UIClocktowerBubble>,
    currentIndex: Int,
): Int {
    var count = 0
    for (i in (currentIndex + 1).coerceAtLeast(0)..bubbles.lastIndex) {
        if (bubbles[i].isStageSpeech()) count++
    }
    return count
}

internal fun computeClocktowerHoldDurationMs(text: String, afterTts: Boolean = false): Long {
    val cleanLen = text.replace(Regex("\\s+"), "").length
    return if (afterTts) {
        (3800L + cleanLen * 20L).coerceIn(4200L, 7500L)
    } else {
        (5500L + cleanLen * 65L).coerceIn(7500L, 16000L)
    }
}

internal data class ClocktowerSpotlight(
    val seat: UIClocktowerSeat,
    val text: String,
    val isActivelySpeaking: Boolean,
    val isStreaming: Boolean,
    val hiddenBubbleId: String?,
    val hideStreamingBubble: Boolean,
    val isThinking: Boolean = false,
    val statusLabel: String? = null,
) {
    val hasSkin: Boolean get() = !seat.skinModelPath.isNullOrBlank()
}

internal data class ClocktowerStagePlaybackState(
    val queuedAfterCount: Int = 0,
    val holdProgress: Float? = null,
    val isHolding: Boolean = false,
    val isPaused: Boolean = false,
    val onTogglePause: (() -> Unit)? = null,
    val onNextSpeech: (() -> Unit)? = null,
)

private fun resolveHeldClocktowerSpotlight(
    state: UIClocktowerTableState,
    holdSeat: Int?,
    holdBubbleIndex: Int?,
): ClocktowerSpotlight? {
    if (holdSeat == null || holdBubbleIndex == null) return null
    val seat = state.seats.firstOrNull { it.seat == holdSeat } ?: return null
    val bubble = state.bubbles.getOrNull(holdBubbleIndex) ?: return null
    if (bubble.seat != holdSeat) return null
    val skinned = !seat.skinModelPath.isNullOrBlank()
    return ClocktowerSpotlight(
        seat = seat,
        text = bubble.text,
        isActivelySpeaking = false,
        isStreaming = false,
        hiddenBubbleId = if (skinned) bubble.id else null,
        hideStreamingBubble = false,
        isThinking = false,
        statusLabel = "发言阅读",
    )
}

internal fun resolveClocktowerSpotlight(
    state: UIClocktowerTableState,
    liveOverride: UIClocktowerLiveBubble? = state.live,
    holdSeat: Int? = null,
    holdBubbleIndex: Int? = null,
): ClocktowerSpotlight? {
    if (state.finished || state.waiting?.maskedNight == true) return null
    if (state.humanAction != null) return resolveHeldClocktowerSpotlight(state, holdSeat, holdBubbleIndex)

    // 1. 正在逐字输出的公聊或私聊
    if (liveOverride != null && liveOverride.content.isNotBlank()) {
        val seat = state.seats.firstOrNull { it.seat == liveOverride.seat } ?: return null
        val skinned = !seat.skinModelPath.isNullOrBlank()
        return ClocktowerSpotlight(
            seat = seat,
            text = liveOverride.content,
            isActivelySpeaking = true,
            isStreaming = true,
            hiddenBubbleId = null,
            hideStreamingBubble = skinned,
            isThinking = false,
        )
    }

    // 2. 正在语音朗读中
    val activeSpeechSeat = state.speakingSeat
    if (activeSpeechSeat != null) {
        val seat = state.seats.firstOrNull { it.seat == activeSpeechSeat } ?: return null
        val activeBubble = state.bubbles.lastOrNull { it.seat == activeSpeechSeat && it.isStageSpeech() }
        val skinned = !seat.skinModelPath.isNullOrBlank()
        return ClocktowerSpotlight(
            seat = seat,
            text = activeBubble?.text.orEmpty(),
            isActivelySpeaking = true,
            isStreaming = false,
            hiddenBubbleId = if (skinned) activeBubble?.id else null,
            hideStreamingBubble = false,
            isThinking = false,
        )
    }

    // 3. 发言落定后的阅读停留期
    resolveHeldClocktowerSpotlight(state, holdSeat, holdBubbleIndex)?.let { return it }

    // 4. 正在思考或权衡决策
    val thinkingLive = state.live?.takeIf { state.running && !state.speechBusy && it.content.isBlank() }
    if (thinkingLive != null) {
        val seat = state.seats.firstOrNull { it.seat == thinkingLive.seat }
        if (seat != null) {
            return ClocktowerSpotlight(
                seat = seat,
                text = "",
                isActivelySpeaking = false,
                isStreaming = true,
                hiddenBubbleId = null,
                hideStreamingBubble = false,
                isThinking = true,
                statusLabel = state.waiting?.actionLabel ?: if (thinkingLive.isDecision) "正在权衡决策…" else "正在思考中…",
            )
        }
    }

    val waiting = state.waiting
    if (waiting != null && !waiting.maskedNight) {
        val waitingSeat = waiting.seat?.let { s -> state.seats.firstOrNull { it.seat == s } }
            ?: waiting.pendingSeats.firstNotNullOfOrNull { s ->
                state.seats.firstOrNull { it.seat == s && !it.skinModelPath.isNullOrBlank() }
            }
            ?: waiting.pendingSeats.firstNotNullOfOrNull { s ->
                state.seats.firstOrNull { it.seat == s }
            }
        if (waitingSeat != null) {
            return ClocktowerSpotlight(
                seat = waitingSeat,
                text = "",
                isActivelySpeaking = false,
                isStreaming = false,
                hiddenBubbleId = null,
                hideStreamingBubble = false,
                isThinking = true,
                statusLabel = waiting.actionLabel,
            )
        }
    }

    // 5. 白天或观战可见的当前活跃席位
    if (state.running && (!state.isNight || state.spectating)) {
        val activeSeat = state.seats.firstOrNull { it.isSpeaking && !it.skinModelPath.isNullOrBlank() }
            ?: state.seats.firstOrNull { it.isSpeaking }
        if (activeSeat != null) {
            return ClocktowerSpotlight(
                seat = activeSeat,
                text = "",
                isActivelySpeaking = false,
                isStreaming = false,
                hiddenBubbleId = null,
                hideStreamingBubble = false,
                isThinking = true,
                statusLabel = "正在思考中…",
            )
        }
    }
    return null
}

@Composable
internal fun ClocktowerCenterControls(
    mode: ClocktowerCenterMode,
    bubbleCount: Int,
    roundBubbleCount: Int,
    showRoundSpeeches: Boolean,
    hasActiveSkinSpeaker: Boolean,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    onSelectMode: (ClocktowerCenterMode) -> Unit,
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
            ClocktowerModeTabChip(
                label = "形象模式",
                showLiveDot = hasActiveSkinSpeaker,
                selected = mode == ClocktowerCenterMode.SKIN_STAGE,
                selectedBg = selectedBg,
                selectedTextColor = selectedTextColor,
                idleTextColor = textColor.copy(alpha = 0.82f),
                dotColor = if (mode == ClocktowerCenterMode.SKIN_STAGE) selectedTextColor else selectedBg,
                onClick = { onSelectMode(ClocktowerCenterMode.SKIN_STAGE) },
            )
            ClocktowerModeTabChip(
                label = if (bubbleCount > 0) "发言列表 $bubbleCount" else "发言列表",
                showLiveDot = false,
                selected = mode == ClocktowerCenterMode.MESSAGE_LIST,
                selectedBg = selectedBg,
                selectedTextColor = selectedTextColor,
                idleTextColor = if (dimColor.alpha < 0.4f) textColor.copy(alpha = 0.78f) else dimColor,
                dotColor = selectedBg,
                onClick = { onSelectMode(ClocktowerCenterMode.MESSAGE_LIST) },
            )
        }

        if (mode == ClocktowerCenterMode.SKIN_STAGE) {
            val btnBg = if (showRoundSpeeches) {
                selectedBg.copy(alpha = if (night) 0.24f else 0.16f)
            } else {
                trackBg.copy(alpha = 0.82f)
            }
            val btnBorder = if (showRoundSpeeches) selectedBg.copy(alpha = 0.72f) else trackBorder
            val btnTextColor = if (showRoundSpeeches) selectedBg else textColor.copy(alpha = 0.86f)
            val label = buildString {
                append(if (showRoundSpeeches) "收起本轮发言" else "显示本轮发言")
                if (roundBubbleCount > 0) append(" ($roundBubbleCount)")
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

@Composable
private fun ClocktowerModeTabChip(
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
                    .background(dotColor),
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

@Composable
internal fun ClocktowerRoundSpeechOverlayCard(
    state: UIClocktowerTableState,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    surface: Color,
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
            .border(0.8.dp, border, cardShape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (night) Color(0x33E5B869) else Color(0x1A0EA5E9))
                .padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "第 ${state.day} 天 · ${state.phaseLabel} · 本轮发言",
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
        ClocktowerMessageList(
            state = state,
            night = night,
            textColor = textColor,
            dimColor = dimColor,
            surface = surface,
            currentRoundOnly = true,
            hasActiveSpotlight = false,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        )
    }
}

@Composable
internal fun ClocktowerStagePane(
    spotlight: ClocktowerSpotlight?,
    seats: List<UIClocktowerSeat>,
    live: UIClocktowerLiveBubble?,
    waitingActionLabel: String?,
    allowThinkingBubble: Boolean,
    hiddenThinkingSeats: Set<Int>,
    playback: ClocktowerStagePlaybackState,
    hideBubbles: Boolean,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    modifier: Modifier = Modifier,
) {
    val orderedSeats = remember(seats) { seats.sortedBy { it.seat } }
    val settleEasing = remember { CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f) }

    var lastSkinnedSeat by remember { mutableStateOf<UIClocktowerSeat?>(null) }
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
        ClocktowerSpotlight(
            seat = proxy,
            text = "",
            isActivelySpeaking = false,
            isStreaming = false,
            hiddenBubbleId = null,
            hideStreamingBubble = false,
            isThinking = waitingActionLabel != null,
            statusLabel = waitingActionLabel ?: "待机观局中",
        )
    }

    var lastStableSpotlight by remember { mutableStateOf(effectiveSpotlight) }
    var displaySeat by remember { mutableStateOf(effectiveSpotlight?.seat?.seat) }
    var displaySkin by remember { mutableStateOf(effectiveSpotlight?.seat?.skinModelPath) }
    var outgoingSpotlight by remember { mutableStateOf<ClocktowerSpotlight?>(null) }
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
                        ClocktowerSpotlight(
                            seat = seatObj,
                            text = "",
                            isActivelySpeaking = false,
                            isStreaming = false,
                            hiddenBubbleId = null,
                            hideStreamingBubble = false,
                        )
                    }
                }
            val prevIdx = prevSeatNum?.let { s -> orderedSeats.indexOfFirst { it.seat == s } } ?: -1
            val nextIdx = targetSeat?.let { s -> orderedSeats.indexOfFirst { it.seat == s } } ?: -1
            val dir = when {
                prevIdx >= 0 && nextIdx >= 0 && prevIdx != nextIdx -> sign((nextIdx - prevIdx).toFloat())
                targetSeat != null -> if (targetSeat % 2 == 1) -1f else 1f
                else -> 1f
            }

            coroutineScope {
                launch { camOffsetX.animateTo(-dir, tween(240, easing = FastOutSlowInEasing)) }
                launch { camScale.animateTo(0.96f, tween(240, easing = FastOutSlowInEasing)) }
                launch { camAlpha.animateTo(0f, tween(220)) }
            }

            outgoingSpotlight = null
            displaySeat = targetSeat
            displaySkin = targetSkin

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
        },
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(stageBgBrush),
    ) {
        val active = outgoingSpotlight ?: effectiveSpotlight
        val activePlayback = if (outgoingSpotlight != null) ClocktowerStagePlaybackState() else playback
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
                val seatNum = active.seat.seat
                val reasoning = if (allowThinkingBubble && seatNum !in hiddenThinkingSeats) {
                    live?.takeIf { it.seat == seatNum }?.reasoning.orEmpty()
                } else {
                    ""
                }
                ClocktowerSkinnedSpeakerContent(
                    spotlight = active,
                    streamingReasoning = reasoning,
                    playback = activePlayback,
                    hideBubbles = hideBubbles,
                    stageWidthPx = constraints.maxWidth,
                    stageHeightPx = constraints.maxHeight,
                    night = night,
                    textColor = textColor,
                    dimColor = dimColor,
                    modifier = stageContentModifier,
                )
            }
            active != null -> {
                ClocktowerAvatarSpeakerContent(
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
private fun ClocktowerSkinnedSpeakerContent(
    spotlight: ClocktowerSpotlight,
    streamingReasoning: String,
    playback: ClocktowerStagePlaybackState,
    hideBubbles: Boolean,
    stageWidthPx: Int,
    stageHeightPx: Int,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    modifier: Modifier = Modifier,
) {
    val skinPath = spotlight.seat.skinModelPath ?: return
    val expressionCode = remember(spotlight.text, spotlight.isThinking, spotlight.isActivelySpeaking) {
        when {
            spotlight.isThinking -> "F06"
            spotlight.text.isNotBlank() -> Live2DSpeechCue.expressionCode(explicitKey = null, text = spotlight.text)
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

        ClocktowerStageDialogueDock(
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
private fun ClocktowerAvatarSpeakerContent(
    spotlight: ClocktowerSpotlight,
    playback: ClocktowerStagePlaybackState,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    modifier: Modifier = Modifier,
) {
    val accent = if (night) Color(0xFFE5B869) else Color(0xFF0EA5E9)
    var speechDialogSnapshot by remember { mutableStateOf<Pair<String, String>?>(null) }

    Box(
        modifier = modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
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
                    spotlight.statusLabel ?: "正在思考中…"
                } else {
                    "未配置 Live 形象"
                },
                fontSize = 11.5.sp,
                color = dimColor,
            )
        }

        ClocktowerStageDialogueDock(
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
private fun ClocktowerStageDialogueDock(
    seat: UIClocktowerSeat,
    text: String,
    isActivelySpeaking: Boolean,
    isStreaming: Boolean,
    isThinking: Boolean,
    statusLabel: String?,
    playback: ClocktowerStagePlaybackState,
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
                    .background(accent.copy(alpha = 0.16f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(playback.holdProgress.coerceIn(0f, 1f))
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (playback.isPaused) Color(0xFFF59E0B) else accent.copy(alpha = 0.85f)),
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
                        },
                    ),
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
