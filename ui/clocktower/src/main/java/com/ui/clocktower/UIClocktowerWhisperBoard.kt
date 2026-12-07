package com.ui.clocktower

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.ui.clocktower.data.formatClocktowerCountdown
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.clocktower.data.UIClocktowerBubble
import com.ui.clocktower.data.UIClocktowerBubbleKind
import com.ui.clocktower.data.UIClocktowerLiveBubble
import com.ui.clocktower.data.UIClocktowerPlayerMark
import com.ui.clocktower.data.UIClocktowerSeat
import com.ui.clocktower.data.UIClocktowerTableState
import com.ui.clocktower.data.UIClocktowerTeam
import com.ui.clocktower.data.accentColor
import com.ui.common.UIAvatar
import com.ui.common.table.UITableTokens
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.UIShadowSoft

internal data class ClocktowerWhisperRoom(
    val participants: List<UIClocktowerSeat>,
) {
    constructor(seatA: UIClocktowerSeat, seatB: UIClocktowerSeat) : this(listOf(seatA, seatB))

    val seats: List<Int> get() = participants.map { it.seat }
}

internal data class ClocktowerWhisperPartition(
    val rooms: List<ClocktowerWhisperRoom>,
    val rows: List<List<ClocktowerWhisperRoom>>,
    val unpaired: List<UIClocktowerSeat>,
)

internal fun visibleClocktowerWhisperGroups(state: UIClocktowerTableState): List<List<Int>> {
    if (state.phaseLabel != "白天私聊" || state.finished) return emptyList()
    val active = state.activeWhisperGroups.ifEmpty {
        state.activeWhisperRooms.map { listOf(it.first, it.second) }
    }
    return if (state.deadlineMs != null) {
        active
    } else {
        active.ifEmpty {
            state.whisperRoomGroupsToday.ifEmpty {
                state.whisperPairsToday.map { listOf(it.first, it.second) }
            }
        }
    }
}

internal fun visibleClocktowerWhisperRooms(state: UIClocktowerTableState): List<Pair<Int, Int>> =
    visibleClocktowerWhisperGroups(state).filter { it.size >= 2 }.map { it[0] to it[1] }

internal fun isClocktowerWhisperSplitActive(state: UIClocktowerTableState): Boolean =
    visibleClocktowerWhisperGroups(state).isNotEmpty()

internal fun partitionClocktowerWhisperRooms(
    pairs: List<Pair<Int, Int>>,
    seats: List<UIClocktowerSeat>,
): ClocktowerWhisperPartition =
    partitionClocktowerWhisperGroups(pairs.map { listOf(it.first, it.second) }, seats)

internal fun partitionClocktowerWhisperGroups(
    groups: List<List<Int>>,
    seats: List<UIClocktowerSeat>,
): ClocktowerWhisperPartition {
    val seatMap = seats.associateBy { it.seat }
    val rooms = groups.mapNotNull { group ->
        val participants = group.distinct().mapNotNull { seatMap[it] }
        if (participants.size >= 2) ClocktowerWhisperRoom(participants) else null
    }
    val pairedSeats = rooms.flatMap { it.seats }.toSet()
    val unpaired = seats.filter { it.seat !in pairedSeats }.sortedBy { it.seat }
    val columns = if (rooms.size >= 3) 2 else 1
    val rows = rooms.chunked(columns)
    return ClocktowerWhisperPartition(
        rooms = rooms,
        rows = rows,
        unpaired = unpaired,
    )
}

internal fun clocktowerWhisperScopeTag(seatA: Int, seatB: Int): String =
    clocktowerWhisperScopeTag(listOf(seatA, seatB))

internal fun clocktowerWhisperScopeTag(seats: List<Int>): String =
    "私聊 ${seats.sorted().joinToString("↔")}"

internal fun canSeeClocktowerWhisperRoom(
    state: UIClocktowerTableState,
    room: ClocktowerWhisperRoom,
): Boolean = state.spectating ||
    state.isStoryteller ||
    state.finished ||
    (state.selfSeat != null && state.selfSeat in room.seats)

internal fun filterClocktowerRoomWhispers(
    bubbles: List<UIClocktowerBubble>,
    day: Int,
    room: ClocktowerWhisperRoom,
): List<UIClocktowerBubble> {
    val scope = clocktowerWhisperScopeTag(room.seats)
    val roomSeats = room.seats.toSet()
    return bubbles.filter { b ->
        b.day == day &&
            b.kind == UIClocktowerBubbleKind.WHISPER &&
            (b.scopeTag == scope || (b.scopeTag.isBlank() && b.seat in roomSeats))
    }
}

@Composable
internal fun rememberClocktowerCountdownText(deadlineMs: Long?): String? {
    if (deadlineMs == null) return null
    var nowMs by remember(deadlineMs) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(deadlineMs) {
        while (nowMs < deadlineMs) {
            delay(500L)
            nowMs = System.currentTimeMillis()
        }
    }
    return formatClocktowerCountdown(deadlineMs - nowMs)
}

/**
 * 白天自由私聊分房小窗视图：把本轮配对的每对玩家分割成独立私聊小窗，
 * 放入双方头像、状态与可见密谈内容；旁人视角对他人房间做内容加密遮罩。
 */
@Composable
internal fun ClocktowerWhisperSplitBoard(
    state: UIClocktowerTableState,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    surface: Color,
    anchors: MutableMap<Int, Offset>,
    manualMarks: Map<Int, UIClocktowerPlayerMark>,
    onSeatClick: (UIClocktowerSeat) -> Unit,
    onSwitchToFullTable: () -> Unit,
    onAdvancePhase: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val visibleGroups = remember(
        state.phaseLabel,
        state.finished,
        state.deadlineMs,
        state.activeWhisperGroups,
        state.activeWhisperRooms,
        state.whisperRoomGroupsToday,
        state.whisperPairsToday,
    ) {
        visibleClocktowerWhisperGroups(state)
    }
    val partition = remember(visibleGroups, state.seats) {
        partitionClocktowerWhisperGroups(visibleGroups, state.seats)
    }
    val accent = if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
    val activePair = state.activeWhisperPair
    val countdown = rememberClocktowerCountdownText(state.deadlineMs)

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ClocktowerThinkingDot(color = accent)
            Text(
                text = "分房私聊 · 共 ${partition.rooms.size} 间密室",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = textColor,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (countdown != null) {
                Text(
                    text = "⏱ $countdown",
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(accent.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                )
            }
            if (state.canAdvancePhase && onAdvancePhase != null) {
                Text(
                    text = "回广场",
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(UITableTokens.VoteRed.copy(alpha = 0.14f))
                        .border(0.7.dp, UITableTokens.VoteRed.copy(alpha = 0.45f), RoundedCornerShape(50))
                        .clickable(onClick = onAdvancePhase)
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = UITableTokens.VoteRed,
                )
            }
            Text(
                text = "全桌视图",
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (night) UITableTokens.NightControlFill else UITableTokens.DayControlFill)
                    .border(
                        0.7.dp,
                        if (night) UITableTokens.NightControlBorder else UITableTokens.DayControlBorder,
                        RoundedCornerShape(50),
                    )
                    .clickable(onClick = onSwitchToFullTable)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                color = accent,
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val isMultiColumn = partition.rooms.size >= 3
            partition.rows.forEach { rowRooms ->
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowRooms.forEach { room ->
                        val roomSeatSet = room.seats.toSet()
                        val isActive = state.activeWhisperGroups.any { it.toSet() == roomSeatSet } ||
                            state.activeWhisperRooms.any { (x, y) ->
                                setOf(x, y) == roomSeatSet
                            } || (
                            activePair != null && setOf(activePair.seatA, activePair.seatB) == roomSeatSet
                            )
                        val canSee = canSeeClocktowerWhisperRoom(state, room)
                        val roomMessages = remember(state.bubbles, state.day, room, canSee) {
                            if (canSee) filterClocktowerRoomWhispers(state.bubbles, state.day, room)
                            else emptyList()
                        }
                        val roomLive = state.live?.takeIf {
                            canSee && it.seat in roomSeatSet
                        }
                        ClocktowerWhisperRoomCard(
                            room = room,
                            roomMessages = roomMessages,
                            roomLive = roomLive,
                            speakingSeat = state.speakingSeat,
                            isActive = isActive,
                            canSee = canSee,
                            compact = isMultiColumn,
                            night = night,
                            textColor = textColor,
                            dimColor = dimColor,
                            surface = surface,
                            anchors = anchors,
                            manualMarks = manualMarks,
                            onSeatClick = onSeatClick,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                    if (isMultiColumn && rowRooms.size == 1) {
                        ClocktowerUnpairedPlaceholderCard(
                            unpaired = partition.unpaired,
                            night = night,
                            textColor = textColor,
                            dimColor = dimColor,
                            surface = surface,
                            anchors = anchors,
                            onSeatClick = onSeatClick,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                }
            }
        }

        val showBottomBench = partition.unpaired.isNotEmpty() && !(partition.rooms.size == 3)
        if (showBottomBench) {
            ClocktowerUnpairedBenchStrip(
                unpaired = partition.unpaired,
                night = night,
                textColor = textColor,
                dimColor = dimColor,
                surface = surface,
                anchors = anchors,
                onSeatClick = onSeatClick,
            )
        }
    }
}

@Composable
private fun ClocktowerWhisperRoomCard(
    room: ClocktowerWhisperRoom,
    roomMessages: List<UIClocktowerBubble>,
    roomLive: UIClocktowerLiveBubble?,
    speakingSeat: Int?,
    isActive: Boolean,
    canSee: Boolean,
    compact: Boolean,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    surface: Color,
    anchors: MutableMap<Int, Offset>,
    manualMarks: Map<Int, UIClocktowerPlayerMark>,
    onSeatClick: (UIClocktowerSeat) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
    val cardShape = RoundedCornerShape(UIRadiusCard)
    val borderColor = when {
        isActive -> accent.copy(alpha = if (night) 0.85f else 0.72f)
        canSee -> accent.copy(alpha = if (night) 0.42f else 0.30f)
        night -> UITableTokens.NightStroke
        else -> UITableTokens.DayStroke
    }
    val innerBg = if (night) Color(0x55121824) else Color(0x88EDF3FC)

    Column(
        modifier = modifier
            .shadow(
                elevation = if (isActive) 8.dp else 3.dp,
                shape = cardShape,
                clip = false,
                ambientColor = UIShadowSoft,
                spotColor = UIShadowSoft,
            )
            .clip(cardShape)
            .background(surface)
            .border(if (isActive) 1.35.dp else 0.8.dp, borderColor, cardShape)
            .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = if (compact) 7.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = room.participants.joinToString(" ↔ ") { "${it.seat}号" },
                fontSize = if (compact) 10.5.sp else 12.sp,
                fontWeight = FontWeight.Bold,
                color = if (isActive || canSee) accent else textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(4.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (isActive) accent.copy(alpha = if (night) 0.25f else 0.14f)
                        else if (night) UITableTokens.NightControlFill else UITableTokens.DayControlFill,
                    )
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (isActive) {
                    ClocktowerThinkingDot(color = accent)
                }
                Text(
                    text = when {
                        isActive && canSee -> "密谈中"
                        isActive -> "角落低语"
                        canSee && roomMessages.isNotEmpty() -> "已密谈"
                        !canSee -> "保密"
                        else -> "待私聊"
                    },
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isActive) accent else dimColor,
                )
            }
        }

        val avatarCompact = compact || room.participants.size >= 3
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            room.participants.forEachIndexed { idx, seat ->
                if (idx > 0) {
                    Text(
                        text = "↔",
                        fontSize = if (avatarCompact) 11.sp else 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isActive) accent else dimColor.copy(alpha = 0.65f),
                        modifier = Modifier.padding(horizontal = if (avatarCompact) 1.dp else 2.dp),
                    )
                }
                WhisperRoomAvatar(
                    seat = seat,
                    highlighted = seat.isSpeaking || roomLive?.seat == seat.seat || speakingSeat == seat.seat,
                    compact = avatarCompact,
                    night = night,
                    textColor = textColor,
                    dimColor = dimColor,
                    manualMark = manualMarks[seat.seat],
                    onAnchor = { anchors[seat.seat] = it },
                    onClick = { onSeatClick(seat) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        val firstSeat = room.participants.firstOrNull()?.seat
        val chatScroll = rememberScrollState()
        LaunchedEffect(roomMessages.size, roomLive?.content) {
            chatScroll.animateScrollTo(chatScroll.maxValue)
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(innerBg)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = if (canSee) Alignment.TopStart else Alignment.Center,
        ) {
            if (canSee) {
                val activeLive = roomLive?.takeIf { it.content.isNotBlank() }
                if (roomMessages.isEmpty() && activeLive == null) {
                    Text(
                        text = if (roomLive != null) {
                            "${roomLive.seat}号正在斟酌措辞…"
                        } else if (isActive) {
                            "私聊已开启，等待发言…"
                        } else {
                            "准备交换信息…"
                        },
                        fontSize = if (compact) 10.5.sp else 11.5.sp,
                        color = dimColor,
                        modifier = Modifier.align(Alignment.Center),
                        textAlign = TextAlign.Center,
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(chatScroll),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        roomMessages.forEach { msg ->
                            WhisperMiniBubble(
                                speakerSeat = msg.seat,
                                text = msg.text,
                                alignLeft = msg.seat == firstSeat,
                                compact = compact,
                                night = night,
                                textColor = textColor,
                                accent = accent,
                            )
                        }
                        if (activeLive != null) {
                            WhisperMiniBubble(
                                speakerSeat = activeLive.seat,
                                text = activeLive.content,
                                alignLeft = activeLive.seat == firstSeat,
                                compact = compact,
                                night = night,
                                textColor = textColor,
                                accent = accent,
                                streaming = true,
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = if (isActive) {
                        "${room.participants.size}人正在一旁压低声音密谈…"
                    } else {
                        "仅 ${room.participants.joinToString("、") { "${it.seat}号" }} 可见"
                    },
                    fontSize = if (compact) 10.5.sp else 11.5.sp,
                    color = dimColor,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun WhisperMiniBubble(
    speakerSeat: Int?,
    text: String,
    alignLeft: Boolean,
    compact: Boolean,
    night: Boolean,
    textColor: Color,
    accent: Color,
    streaming: Boolean = false,
) {
    val bg = when {
        alignLeft && night -> Color(0xFF1F2A3E)
        alignLeft -> Color.White
        night -> Color(0xFF282220)
        else -> Color(0xFFE4ECF9)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (alignLeft) Arrangement.Start else Arrangement.End,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = if (compact) 138.dp else 240.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(bg)
                .border(0.6.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(9.dp))
                .padding(horizontal = 7.dp, vertical = 4.dp),
        ) {
            if (speakerSeat != null) {
                Text(
                    text = "${speakerSeat}号${if (streaming) "…" else ""}",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                )
            }
            Text(
                text = text,
                fontSize = if (compact) 10.5.sp else 11.5.sp,
                lineHeight = if (compact) 14.sp else 16.sp,
                color = textColor,
            )
        }
    }
}

@Composable
private fun WhisperRoomAvatar(
    seat: UIClocktowerSeat,
    highlighted: Boolean,
    compact: Boolean,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    manualMark: UIClocktowerPlayerMark?,
    onAnchor: (Offset) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
    val avatarSize = if (compact) 30.dp else 36.dp
    val boxSize = if (compact) 36.dp else 42.dp
    val ring = when {
        highlighted -> if (night) Color(0xFFE5B869) else Color(0xFFC84B2A)
        seat.isHuman -> accent
        seat.alive -> if (night) Color(0x44FFFFFF) else Color(0x28000000)
        else -> Color.Transparent
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(boxSize)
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
            UIAvatar(
                name = seat.name,
                avatarPath = seat.avatarPath,
                size = avatarSize,
                shape = CircleShape,
                modifier = Modifier
                    .alpha(if (seat.alive) 1f else 0.4f)
                    .then(
                        if (ring != Color.Transparent) {
                            Modifier.border(if (highlighted || seat.isHuman) 2.dp else 1.dp, ring, CircleShape)
                        } else {
                            Modifier
                        },
                    ),
            )
            if (manualMark != null) {
                val badgeRim = if (night) UITableTokens.NightSurface else Color.White
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(14.dp)
                        .background(
                            if (manualMark.hostile) UITableTokens.VoteRed else accent,
                            CircleShape,
                        )
                        .border(1.dp, badgeRim, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = manualMark.short,
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (!manualMark.hostile && night) Color(0xFF0A1424) else Color.White,
                    )
                }
            }
        }
        Text(
            text = "${seat.seat} ${seat.name}",
            fontSize = if (compact) 9.5.sp else 10.5.sp,
            fontWeight = if (seat.isHuman || highlighted) FontWeight.SemiBold else FontWeight.Medium,
            color = if (seat.isHuman) accent else textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val roleHint = seat.trueRoleLabel.ifBlank { seat.apparentRoleLabel }
        if (roleHint.isNotBlank()) {
            val teamColor = seat.team.accentColor(night, fallback = dimColor)
            Text(
                text = roleHint,
                fontSize = 8.5.sp,
                color = teamColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ClocktowerUnpairedPlaceholderCard(
    unpaired: List<UIClocktowerSeat>,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    surface: Color,
    anchors: MutableMap<Int, Offset>,
    onSeatClick: (UIClocktowerSeat) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardShape = RoundedCornerShape(UIRadiusCard)
    Column(
        modifier = modifier
            .clip(cardShape)
            .background(surface.copy(alpha = 0.72f))
            .border(0.8.dp, if (night) UITableTokens.NightStroke else UITableTokens.DayStroke, cardShape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "广场留守区（${unpaired.size}人）",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = dimColor,
        )
        if (unpaired.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(text = "其余席位均已配对密谈", fontSize = 11.sp, color = dimColor)
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                unpaired.forEach { seat ->
                    UnpairedSeatPill(
                        seat = seat,
                        night = night,
                        textColor = textColor,
                        dimColor = dimColor,
                        anchors = anchors,
                        onClick = { onSeatClick(seat) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ClocktowerUnpairedBenchStrip(
    unpaired: List<UIClocktowerSeat>,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    surface: Color,
    anchors: MutableMap<Int, Offset>,
    onSeatClick: (UIClocktowerSeat) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UIRadiusControl))
            .background(surface.copy(alpha = 0.8f))
            .border(0.7.dp, if (night) UITableTokens.NightStroke else UITableTokens.DayStroke, RoundedCornerShape(UIRadiusControl))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "留守广场",
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = dimColor,
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            unpaired.forEach { seat ->
                UnpairedSeatPill(
                    seat = seat,
                    night = night,
                    textColor = textColor,
                    dimColor = dimColor,
                    anchors = anchors,
                    onClick = { onSeatClick(seat) },
                )
            }
        }
    }
}

@Composable
private fun UnpairedSeatPill(
    seat: UIClocktowerSeat,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    anchors: MutableMap<Int, Offset>,
    onClick: () -> Unit,
) {
    val accent = if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (night) UITableTokens.NightControlFill else UITableTokens.DayControlFill)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier.onGloballyPositioned { coords ->
                anchors[seat.seat] = Offset(
                    coords.positionInRoot().x + coords.size.width / 2f,
                    coords.positionInRoot().y + coords.size.height / 2f,
                )
            },
        ) {
            UIAvatar(
                name = seat.name,
                avatarPath = seat.avatarPath,
                size = 20.dp,
                shape = CircleShape,
                modifier = Modifier.alpha(if (seat.alive) 1f else 0.42f),
            )
        }
        Text(
            text = "${seat.seat}号 ${seat.name}",
            fontSize = 10.5.sp,
            fontWeight = if (seat.isHuman) FontWeight.SemiBold else FontWeight.Normal,
            color = if (seat.isHuman) accent else if (seat.alive) textColor else dimColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
