package com.ui.clocktower

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.clocktower.data.UIClocktowerPlayerMark
import com.ui.clocktower.data.UIClocktowerSeat
import com.ui.clocktower.data.UIClocktowerTableState
import com.ui.clocktower.data.UIClocktowerTeam
import com.ui.clocktower.data.accentColor
import com.ui.common.UIAvatar
import com.ui.common.table.UITableTokens
import kotlin.math.roundToLong

@Composable
internal fun ClocktowerSeatColumns(
    state: UIClocktowerTableState,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    surface: Color,
    anchors: MutableMap<Int, Offset>,
    manualMarks: Map<Int, UIClocktowerPlayerMark> = emptyMap(),
    onSeatClick: (UIClocktowerSeat) -> Unit,
    selectedCenterMode: ClocktowerCenterMode,
    onCenterModeChange: (ClocktowerCenterMode) -> Unit,
    showRoundSpeeches: Boolean,
    onToggleRoundSpeeches: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ordered = remember(state.seats) { state.seats.sortedBy { it.seat } }
    val activeMarks = if (!state.spectating && !state.isStoryteller && !state.finished) manualMarks else emptyMap()
    val split = (ordered.size + 1) / 2
    val left = remember(ordered) { ordered.take(split) }
    val right = remember(ordered) { ordered.drop(split) }
    val hasAnySkin = remember(ordered) { ordered.any { !it.skinModelPath.isNullOrBlank() } }
    val effectiveCenterMode = resolveClocktowerCenterMode(hasAnySkin, selectedCenterMode)
    val roundBubbleCount = remember(state.bubbles, state.day) { countClocktowerRoundBubbles(state) }

    val rosterKey = remember(ordered) { ordered.map { it.seat } }
    val maskedNight = state.waiting?.maskedNight == true
    var consumedUpToIndex by remember(rosterKey) {
        mutableIntStateOf(state.bubbles.lastIndex)
    }
    var isReadingPaused by remember(rosterKey) { mutableStateOf(false) }
    var postTtsHoldIndex by remember(rosterKey) { mutableStateOf<Int?>(null) }
    var lastSpeakingSeat by remember(rosterKey) { mutableStateOf<Int?>(null) }

    LaunchedEffect(effectiveCenterMode, maskedNight, state.finished, state.bubbles.lastIndex) {
        if (effectiveCenterMode != ClocktowerCenterMode.SKIN_STAGE || maskedNight || state.finished) {
            consumedUpToIndex = state.bubbles.lastIndex.coerceAtLeast(consumedUpToIndex)
            postTtsHoldIndex = null
            lastSpeakingSeat = null
            isReadingPaused = false
        }
    }

    val queuedSpeech = if (effectiveCenterMode == ClocktowerCenterMode.SKIN_STAGE) {
        nextPendingClocktowerStageSpeech(
            bubbles = state.bubbles,
            consumedUpToIndex = consumedUpToIndex,
            speechBusy = state.speechBusy,
            maskedNight = maskedNight,
            finished = state.finished,
        )
    } else {
        null
    }

    LaunchedEffect(effectiveCenterMode, state.speakingSeat, state.speechBusy, state.bubbles.size, maskedNight, state.finished) {
        if (effectiveCenterMode != ClocktowerCenterMode.SKIN_STAGE || maskedNight || state.finished) {
            postTtsHoldIndex = null
            lastSpeakingSeat = null
            return@LaunchedEffect
        }
        val speaking = state.speakingSeat
        if (speaking != null) {
            lastSpeakingSeat = speaking
            postTtsHoldIndex = null
            val spokenIdx = state.bubbles.indexOfLast { it.seat == speaking && it.isStageSpeech() }
            if (spokenIdx > consumedUpToIndex) {
                consumedUpToIndex = spokenIdx
            }
        } else if (lastSpeakingSeat != null) {
            val prevSeat = lastSpeakingSeat
            lastSpeakingSeat = null
            val spokenIdx = prevSeat?.let { s ->
                state.bubbles.indexOfLast { it.seat == s && it.isStageSpeech() }
            }?.takeIf { it >= 0 }
            if (spokenIdx != null) {
                postTtsHoldIndex = spokenIdx
            }
        }
    }

    val activeHoldIndex = when {
        effectiveCenterMode != ClocktowerCenterMode.SKIN_STAGE -> null
        state.speakingSeat != null || maskedNight || state.finished -> null
        queuedSpeech != null -> queuedSpeech.index
        else -> postTtsHoldIndex
    }
    val activeHoldBubble = activeHoldIndex?.let { state.bubbles.getOrNull(it) }
    val isPostTtsHold = activeHoldIndex != null && queuedSpeech == null && postTtsHoldIndex == activeHoldIndex
    val holdProgressAnim = remember(activeHoldIndex) { Animatable(1f) }

    LaunchedEffect(activeHoldIndex) {
        isReadingPaused = false
    }
    LaunchedEffect(activeHoldIndex, isPostTtsHold, isReadingPaused, showRoundSpeeches) {
        val idx = activeHoldIndex ?: return@LaunchedEffect
        val bubble = state.bubbles.getOrNull(idx) ?: return@LaunchedEffect
        if (isReadingPaused || showRoundSpeeches) {
            holdProgressAnim.stop()
            return@LaunchedEffect
        }
        val totalMs = computeClocktowerHoldDurationMs(bubble.text, afterTts = isPostTtsHold).coerceAtLeast(1000L)
        val remainingMs = (totalMs * holdProgressAnim.value.coerceIn(0f, 1f)).roundToLong().coerceAtLeast(400L)
        holdProgressAnim.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = remainingMs.toInt(), easing = LinearEasing),
        )
        if (isPostTtsHold) {
            postTtsHoldIndex = null
        } else if (idx > consumedUpToIndex) {
            consumedUpToIndex = idx
        }
    }

    val stageLiveOverride = if (activeHoldBubble != null) null else state.live
    val spotlight = resolveClocktowerSpotlight(
        state = state,
        liveOverride = stageLiveOverride,
        holdSeat = activeHoldBubble?.seat,
        holdBubbleIndex = activeHoldIndex,
    )
    val spotlightSeatNum = spotlight?.seat?.seat

    val stagePlayback = ClocktowerStagePlaybackState(
        queuedAfterCount = activeHoldIndex?.let { countTrailingClocktowerSpeeches(state.bubbles, it) } ?: 0,
        holdProgress = if (activeHoldIndex != null) holdProgressAnim.value else null,
        isHolding = activeHoldIndex != null,
        isPaused = isReadingPaused,
        onTogglePause = if (activeHoldIndex != null) ({ isReadingPaused = !isReadingPaused }) else null,
        onNextSpeech = if (activeHoldIndex != null) {
            {
                isReadingPaused = false
                if (isPostTtsHold) {
                    postTtsHoldIndex = null
                } else if (activeHoldIndex > consumedUpToIndex) {
                    consumedUpToIndex = activeHoldIndex
                }
            }
        } else null,
    )

    if (effectiveCenterMode == ClocktowerCenterMode.SKIN_STAGE) {
        Column(modifier = modifier.fillMaxWidth()) {
            if (hasAnySkin) {
                ClocktowerCenterControls(
                    mode = effectiveCenterMode,
                    bubbleCount = state.bubbles.size,
                    roundBubbleCount = roundBubbleCount,
                    showRoundSpeeches = showRoundSpeeches,
                    hasActiveSkinSpeaker = spotlight?.hasSkin == true,
                    night = night,
                    textColor = textColor,
                    dimColor = dimColor,
                    onSelectMode = onCenterModeChange,
                    onToggleRoundSpeeches = onToggleRoundSpeeches,
                )
            }

            ClocktowerSeatStrip(
                seats = ordered,
                night = night,
                textColor = textColor,
                dimColor = dimColor,
                anchors = anchors,
                focusedSeat = spotlightSeatNum,
                scrollTargetSeat = state.live?.seat ?: spotlightSeatNum,
                manualMarks = activeMarks,
                onSeatClick = onSeatClick,
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                ClocktowerStagePane(
                    spotlight = spotlight,
                    seats = ordered,
                    activeWhisperPair = state.activeWhisperPair,
                    waitingActionLabel = state.waiting?.actionLabel,
                    playback = stagePlayback,
                    hideBubbles = showRoundSpeeches,
                    night = night,
                    textColor = textColor,
                    dimColor = dimColor,
                    modifier = Modifier.fillMaxSize(),
                )

                if (showRoundSpeeches) {
                    ClocktowerRoundSpeechOverlayCard(
                        state = state,
                        night = night,
                        textColor = textColor,
                        dimColor = dimColor,
                        surface = surface,
                        onClose = onToggleRoundSpeeches,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
            }
        }
    } else {
        Row(modifier = modifier.fillMaxWidth()) {
            ClocktowerSeatColumn(
                seats = left,
                night = night,
                textColor = textColor,
                dimColor = dimColor,
                anchors = anchors,
                focusedSeat = spotlightSeatNum,
                manualMarks = activeMarks,
                onSeatClick = onSeatClick,
                modifier = Modifier
                    .width(UITableTokens.ColumnWidth)
                    .fillMaxHeight(),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                if (hasAnySkin) {
                    ClocktowerCenterControls(
                        mode = effectiveCenterMode,
                        bubbleCount = state.bubbles.size,
                        roundBubbleCount = roundBubbleCount,
                        showRoundSpeeches = showRoundSpeeches,
                        hasActiveSkinSpeaker = false,
                        night = night,
                        textColor = textColor,
                        dimColor = dimColor,
                        onSelectMode = onCenterModeChange,
                        onToggleRoundSpeeches = onToggleRoundSpeeches,
                    )
                }
                ClocktowerMessageList(
                    state = state,
                    night = night,
                    textColor = textColor,
                    dimColor = dimColor,
                    surface = surface,
                    hasActiveSpotlight = spotlight != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
            }
            ClocktowerSeatColumn(
                seats = right,
                night = night,
                textColor = textColor,
                dimColor = dimColor,
                anchors = anchors,
                focusedSeat = spotlightSeatNum,
                manualMarks = activeMarks,
                onSeatClick = onSeatClick,
                modifier = Modifier
                    .width(UITableTokens.ColumnWidth)
                    .fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun ClocktowerSeatStrip(
    seats: List<UIClocktowerSeat>,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    anchors: MutableMap<Int, Offset>,
    focusedSeat: Int?,
    scrollTargetSeat: Int?,
    manualMarks: Map<Int, UIClocktowerPlayerMark> = emptyMap(),
    onSeatClick: (UIClocktowerSeat) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (seats.isEmpty()) return
    val listState = rememberLazyListState()
    LaunchedEffect(scrollTargetSeat, seats.size) {
        if (seats.size > 6 && scrollTargetSeat != null) {
            val idx = seats.indexOfFirst { it.seat == scrollTargetSeat }
            if (idx >= 0) {
                listState.animateScrollToItem((idx - 2).coerceAtLeast(0))
            }
        }
    }

    if (seats.size <= 6) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Top,
        ) {
            seats.forEach { seat ->
                ClocktowerSeatTile(
                    seat = seat,
                    night = night,
                    textColor = textColor,
                    dimColor = dimColor,
                    focused = focusedSeat == seat.seat,
                    dimmedByCamera = focusedSeat != null && focusedSeat != seat.seat && seat.alive,
                    tileWidth = 56.dp,
                    manualMark = manualMarks[seat.seat],
                    onAnchor = { offset -> anchors[seat.seat] = offset },
                    onClick = { onSeatClick(seat) },
                )
            }
        }
    } else {
        LazyRow(
            state = listState,
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            contentPadding = PaddingValues(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Top,
        ) {
            items(seats, key = { it.seat }) { seat ->
                ClocktowerSeatTile(
                    seat = seat,
                    night = night,
                    textColor = textColor,
                    dimColor = dimColor,
                    focused = focusedSeat == seat.seat,
                    dimmedByCamera = focusedSeat != null && focusedSeat != seat.seat && seat.alive,
                    tileWidth = 58.dp,
                    manualMark = manualMarks[seat.seat],
                    onAnchor = { offset -> anchors[seat.seat] = offset },
                    onClick = { onSeatClick(seat) },
                )
            }
        }
    }
}

@Composable
private fun ClocktowerSeatColumn(
    seats: List<UIClocktowerSeat>,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    anchors: MutableMap<Int, Offset>,
    focusedSeat: Int?,
    manualMarks: Map<Int, UIClocktowerPlayerMark> = emptyMap(),
    onSeatClick: (UIClocktowerSeat) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.padding(vertical = 4.dp)) {
        val compact = seats.isNotEmpty() && maxHeight < (62.dp * seats.size)
        val colMod = if (compact) {
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        } else {
            Modifier.fillMaxSize()
        }
        Column(
            modifier = colMod,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            seats.forEach { seat ->
                Box(
                    modifier = if (compact) {
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 60.dp)
                            .padding(vertical = 2.dp)
                            .clipToBounds()
                    } else {
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clipToBounds()
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    ClocktowerSeatTile(
                        seat = seat,
                        night = night,
                        textColor = textColor,
                        dimColor = dimColor,
                        focused = focusedSeat == seat.seat,
                        dimmedByCamera = focusedSeat != null && focusedSeat != seat.seat && seat.alive,
                        manualMark = manualMarks[seat.seat],
                        onAnchor = { offset -> anchors[seat.seat] = offset },
                        onClick = { onSeatClick(seat) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ClocktowerSeatTile(
    seat: UIClocktowerSeat,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    focused: Boolean = false,
    dimmedByCamera: Boolean = false,
    tileWidth: Dp = UITableTokens.ColumnWidth,
    manualMark: UIClocktowerPlayerMark? = null,
    onAnchor: (Offset) -> Unit,
    onClick: () -> Unit,
) {
    val camScale by animateFloatAsState(
        targetValue = when {
            focused || seat.isSpeaking -> 1.07f
            dimmedByCamera -> 0.94f
            else -> 1f
        },
        animationSpec = tween(durationMillis = 320),
        label = "ct_seat_scale",
    )
    val camAlpha by animateFloatAsState(
        targetValue = if (dimmedByCamera) 0.78f else 1f,
        animationSpec = tween(durationMillis = 320),
        label = "ct_seat_alpha",
    )

    Column(
        modifier = Modifier
            .width(tileWidth)
            .graphicsLayer {
                scaleX = camScale
                scaleY = camScale
                alpha = camAlpha
            }
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .onGloballyPositioned { coords ->
                    onAnchor(
                        Offset(
                            coords.positionInRoot().x + coords.size.width / 2f,
                            coords.positionInRoot().y + coords.size.height / 2f,
                        ),
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            val activeGlow = if (night) Color(0xFFE5B869) else Color(0xFFC84B2A)
            if (seat.isSpeaking) {
                val transition = rememberInfiniteTransition(label = "ct_active")
                val scale by transition.animateFloat(
                    initialValue = 0.92f,
                    targetValue = 1.06f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 800),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "ct_pulse",
                )
                val ripple by transition.animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 1600, easing = LinearEasing),
                    ),
                    label = "ct_ripple",
                )
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .graphicsLayer {
                            val grow = 1f + 0.48f * ripple
                            scaleX = grow
                            scaleY = grow
                            alpha = (1f - ripple) * 0.85f
                        }
                        .border(1.5.dp, activeGlow, CircleShape),
                )
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .background(activeGlow.copy(alpha = if (night) 0.28f else 0.20f), CircleShape),
                )
            }

            val ring = when {
                seat.isHuman -> if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
                seat.isSpeaking -> activeGlow
                seat.whisperPartnerSeat != null -> if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
                seat.isOnTheBlock -> UITableTokens.VoteRed
                seat.alive -> if (night) Color(0x38FFFFFF) else Color(0x22FFFFFF)
                else -> Color.Transparent
            }
            val ringWidth = when {
                seat.isHuman || seat.isSpeaking || seat.whisperPartnerSeat != null || seat.isOnTheBlock -> 2.dp
                else -> 1.dp
            }
            val badgeRim = if (night) UITableTokens.NightSurface else Color.White

            UIAvatar(
                name = seat.name,
                avatarPath = seat.avatarPath,
                size = 34.dp,
                shape = CircleShape,
                modifier = Modifier
                    .alpha(if (seat.alive) 1f else 0.36f)
                    .then(
                        if (ring != Color.Transparent) Modifier.border(ringWidth, ring, CircleShape)
                        else Modifier,
                    ),
            )

            val witchPurple = Color(0xFF9E3A63)
            val madPink = Color(0xFFD14B8F)
            val drunkAmber = Color(0xFFD9822B)
            val protectTeal = if (night) UITableTokens.TealNight else UITableTokens.Teal
            val hasMad = !seat.madRoleLabel.isNullOrBlank()
            val hasAnyProtect = seat.isProtected || seat.isExecutionProtected

            val topStartUsedByPrimary = seat.isOnTheBlock || seat.isRedHerring || seat.witchCursed || hasMad
            when {
                seat.isOnTheBlock -> Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = (-3).dp, y = (-2).dp)
                        .clip(RoundedCornerShape(50))
                        .background(UITableTokens.VoteRed)
                        .border(1.2.dp, badgeRim, RoundedCornerShape(50))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                ) {
                    Text("处决", fontSize = 7.5.sp, lineHeight = 9.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
                seat.isRedHerring -> SeatCornerBadge("干", UITableTokens.Amber, badgeRim, Modifier.align(Alignment.TopStart))
                seat.witchCursed -> SeatCornerBadge("咒", witchPurple, badgeRim, Modifier.align(Alignment.TopStart))
                hasMad -> SeatCornerBadge("狂", madPink, badgeRim, Modifier.align(Alignment.TopStart))
                hasAnyProtect -> SeatCornerBadge(
                    if (seat.isExecutionProtected && !seat.isProtected) "免" else "护",
                    protectTeal,
                    badgeRim,
                    Modifier.align(Alignment.TopStart),
                    textColor = if (night) Color(0xFF0A2E26) else Color.White,
                )
            }

            val topEndUsedByDrunk = seat.drunk && (seat.alive || seat.isPseudoDead) &&
                !(!seat.alive && seat.ghostVoteAvailable) &&
                !seat.isKnownEvilMate &&
                !(seat.poisoned && (seat.alive || seat.isPseudoDead))
            when {
                !seat.alive && seat.ghostVoteAvailable -> SeatCornerBadge(
                    "票",
                    protectTeal,
                    badgeRim,
                    Modifier.align(Alignment.TopEnd),
                    textColor = if (night) Color(0xFF0A2E26) else Color.White,
                )
                seat.isKnownEvilMate -> SeatCornerBadge("邪", UITableTokens.FateRed, badgeRim, Modifier.align(Alignment.TopEnd))
                seat.poisoned && (seat.alive || seat.isPseudoDead) -> SeatCornerBadge("毒", UITableTokens.PoisonPurple, badgeRim, Modifier.align(Alignment.TopEnd))
                seat.drunk && (seat.alive || seat.isPseudoDead) -> SeatCornerBadge("醉", drunkAmber, badgeRim, Modifier.align(Alignment.TopEnd))
                manualMark != null -> SeatCornerBadge(
                    manualMark.short,
                    if (manualMark.hostile) UITableTokens.VoteRed else if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue,
                    badgeRim,
                    Modifier.align(Alignment.TopEnd),
                    textColor = if (!manualMark.hostile && night) Color(0xFF0A1424) else Color.White,
                )
            }

            when {
                seat.whisperPartnerSeat != null -> {
                    val whisperColor = if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .offset(x = (-3).dp, y = 2.dp)
                            .clip(RoundedCornerShape(50))
                            .background(whisperColor)
                            .border(1.2.dp, badgeRim, RoundedCornerShape(50))
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = "↔${seat.whisperPartnerSeat}",
                            fontSize = 7.5.sp,
                            lineHeight = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (night) Color(0xFF0A1424) else Color.White,
                        )
                    }
                }
                seat.drunk && (seat.alive || seat.isPseudoDead) && !topEndUsedByDrunk ->
                    SeatCornerBadge("醉", drunkAmber, badgeRim, Modifier.align(Alignment.BottomStart))
                seat.witchCursed && (seat.isOnTheBlock || seat.isRedHerring) ->
                    SeatCornerBadge("咒", witchPurple, badgeRim, Modifier.align(Alignment.BottomStart))
                hasMad && (seat.isOnTheBlock || seat.isRedHerring || seat.witchCursed) ->
                    SeatCornerBadge("狂", madPink, badgeRim, Modifier.align(Alignment.BottomStart))
                hasAnyProtect && topStartUsedByPrimary -> SeatCornerBadge(
                    if (seat.isExecutionProtected && !seat.isProtected) "免" else "护",
                    protectTeal,
                    badgeRim,
                    Modifier.align(Alignment.BottomStart),
                    textColor = if (night) Color(0xFF0A2E26) else Color.White,
                )
            }

            if (seat.isPseudoDead) {
                SeatCornerBadge("假", UITableTokens.PoisonPurple, badgeRim, Modifier.align(Alignment.BottomEnd))
            } else if (!seat.alive) {
                SeatCornerBadge("亡", UITableTokens.FateRed, badgeRim, Modifier.align(Alignment.BottomEnd))
            } else if (manualMark != null && (seat.isKnownEvilMate || seat.poisoned || seat.drunk)) {
                SeatCornerBadge(
                    manualMark.short,
                    if (manualMark.hostile) UITableTokens.VoteRed else if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue,
                    badgeRim,
                    Modifier.align(Alignment.BottomEnd),
                    textColor = if (!manualMark.hostile && night) Color(0xFF0A1424) else Color.White,
                )
            }
        }

        Text(
            text = "${seat.seat} ${seat.name}",
            modifier = Modifier.padding(top = 1.dp),
            fontSize = UITableTokens.FsSeatName,
            fontWeight = if (seat.isHuman || seat.isSpeaking) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = when {
                !seat.alive -> dimColor.copy(alpha = 0.58f)
                seat.isHuman -> if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
                else -> textColor
            },
        )

        val badgeText = when {
            seat.trueRoleLabel.isNotBlank() -> seat.trueRoleLabel
            seat.apparentRoleLabel.isNotBlank() -> seat.apparentRoleLabel
            !seat.alive && seat.ghostVoteAvailable -> "幽灵有票"
            !seat.alive -> "已死亡"
            else -> null
        }
        if (badgeText != null) {
            val badgeAccent = if (seat.team == UIClocktowerTeam.UNKNOWN) {
                if (!seat.alive && seat.ghostVoteAvailable) {
                    if (night) UITableTokens.TealNight else UITableTokens.Teal
                } else {
                    UITableTokens.FateRed
                }
            } else {
                seat.team.accentColor(night)
            }
            Text(
                text = badgeText,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .clip(RoundedCornerShape(50))
                    .background(badgeAccent.copy(alpha = if (night) 0.22f else 0.13f))
                    .border(0.6.dp, badgeAccent.copy(alpha = if (night) 0.40f else 0.26f), RoundedCornerShape(50))
                    .padding(horizontal = 5.5.dp, vertical = 0.5.dp),
                fontSize = UITableTokens.FsBadge,
                fontWeight = FontWeight.SemiBold,
                color = badgeAccent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        val model = shortClocktowerModelLabel(seat.modelLabel)
        if (model.isNotEmpty()) {
            Text(
                text = model,
                modifier = Modifier.padding(top = 0.5.dp),
                fontSize = UITableTokens.FsModel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (seat.alive) dimColor else dimColor.copy(alpha = 0.5f),
            )
        }
    }
}

private fun shortClocktowerModelLabel(raw: String): String {
    val t = raw.substringAfter(" · ", raw).trim()
    if (t.isEmpty() || t == "人类") return ""
    return t.substringAfterLast('/').take(14)
}

@Composable
private fun SeatCornerBadge(
    label: String,
    bgColor: Color,
    rimColor: Color,
    modifier: Modifier = Modifier,
    textColor: Color = Color.White,
) {
    Box(
        modifier = modifier
            .size(16.dp)
            .background(bgColor, CircleShape)
            .border(1.2.dp, rimColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            color = textColor,
        )
    }
}
