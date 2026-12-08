package com.ui.clocktower

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.clocktower.data.UIClocktowerBubble
import com.ui.common.table.rememberStickyFeedScrollState
import kotlinx.coroutines.launch
import com.ui.clocktower.data.UIClocktowerBubbleKind
import com.ui.clocktower.data.UIClocktowerLiveBubble
import com.ui.clocktower.data.UIClocktowerTableState
import com.ui.clocktower.data.UIClocktowerWaiting
import com.ui.common.UIAvatar
import com.ui.common.UIMarkdownText
import com.ui.common.table.UITableTokens
import com.ui.common.table.tableElapsedSecondsSince
import com.ui.common.theme.UIRadiusBubble
import com.ui.common.theme.UIRadiusBubbleTail
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIShadowSoft
import kotlinx.coroutines.delay

private val SpeechBubbleShape = RoundedCornerShape(
    topStart = UIRadiusBubbleTail,
    topEnd = UIRadiusBubble,
    bottomStart = UIRadiusBubble,
    bottomEnd = UIRadiusBubble,
)

private data class ClocktowerBubbleStyle(
    val fill: Brush,
    val border: Color,
    val accent: Color,
)

internal data class ClocktowerWhisperPairPalette(
    val accent: Color,
    val bgLight: Color,
    val bgDark: Color,
)

internal val CLOCKTOWER_WHISPER_PAIR_PALETTES = listOf(
    ClocktowerWhisperPairPalette(accent = Color(0xFF2F5DA8), bgLight = Color(0xFFF0F5FF), bgDark = Color(0xFF172236)),
    ClocktowerWhisperPairPalette(accent = Color(0xFF1E7E6C), bgLight = Color(0xFFECF9F5), bgDark = Color(0xFF132622)),
    ClocktowerWhisperPairPalette(accent = Color(0xFF6C42B8), bgLight = Color(0xFFF4EFFF), bgDark = Color(0xFF201830)),
    ClocktowerWhisperPairPalette(accent = Color(0xFFB36219), bgLight = Color(0xFFFFF5EA), bgDark = Color(0xFF291E13)),
    ClocktowerWhisperPairPalette(accent = Color(0xFFB03A64), bgLight = Color(0xFFFFEFF5), bgDark = Color(0xFF29161E)),
    ClocktowerWhisperPairPalette(accent = Color(0xFF1F789B), bgLight = Color(0xFFECF8FC), bgDark = Color(0xFF13232B)),
)

internal sealed interface ClocktowerTableFeedItem {
    val id: String

    data class Single(val bubble: UIClocktowerBubble) : ClocktowerTableFeedItem {
        override val id: String get() = bubble.id
    }

    data class WhisperGroup(
        val day: Int,
        val scopeTag: String,
        val pairIndex: Int,
        val messages: List<UIClocktowerBubble>,
    ) : ClocktowerTableFeedItem {
        override val id: String get() = "twg-$day-$scopeTag-${messages.first().id}"
    }

    data class VoteGroup(
        val day: Int,
        val nomineeSeat: Int?,
        val votes: List<UIClocktowerBubble>,
    ) : ClocktowerTableFeedItem {
        override val id: String get() = "tvg-$day-${votes.first().id}"
    }
}

private val NOMINATION_TARGET_REGEX = Regex("""提名了?\s*(\d+)\s*号""")

internal fun groupClocktowerTableBubbles(
    bubbles: List<UIClocktowerBubble>,
): List<ClocktowerTableFeedItem> {
    if (bubbles.isEmpty()) return emptyList()
    val result = mutableListOf<ClocktowerTableFeedItem>()
    val pairColorIndex = mutableMapOf<Pair<Int, String>, Int>()
    var latestNomineeSeat: Int? = null
    var latestNomineeDay = -1
    var i = 0
    while (i < bubbles.size) {
        val current = bubbles[i]
        if (current.kind == UIClocktowerBubbleKind.WHISPER && current.scopeTag.isNotBlank()) {
            latestNomineeSeat = null
            val groupedByScope = linkedMapOf<String, MutableList<UIClocktowerBubble>>()
            var j = i
            while (j < bubbles.size) {
                val next = bubbles[j]
                if (next.kind == UIClocktowerBubbleKind.WHISPER &&
                    next.day == current.day &&
                    next.scopeTag.isNotBlank()
                ) {
                    groupedByScope.getOrPut(next.scopeTag) { mutableListOf() }.add(next)
                    j++
                } else {
                    break
                }
            }
            groupedByScope.forEach { (scopeTag, msgs) ->
                val idx = pairColorIndex.getOrPut(current.day to scopeTag) { pairColorIndex.size }
                result += ClocktowerTableFeedItem.WhisperGroup(
                    day = current.day,
                    scopeTag = scopeTag,
                    pairIndex = idx,
                    messages = msgs,
                )
            }
            i = j
        } else if (current.kind == UIClocktowerBubbleKind.VOTE) {
            val grouped = mutableListOf(current)
            var j = i + 1
            while (j < bubbles.size) {
                val next = bubbles[j]
                if (next.kind == UIClocktowerBubbleKind.VOTE && next.day == current.day) {
                    grouped += next
                    j++
                } else {
                    break
                }
            }
            result += ClocktowerTableFeedItem.VoteGroup(
                day = current.day,
                nomineeSeat = latestNomineeSeat.takeIf { latestNomineeDay == current.day },
                votes = grouped,
            )
            latestNomineeSeat = null
            i = j
        } else {
            if (current.kind == UIClocktowerBubbleKind.NOMINATION) {
                val parsed = NOMINATION_TARGET_REGEX.find(current.text)?.groupValues?.get(1)?.toIntOrNull()
                if (parsed != null) {
                    latestNomineeSeat = parsed
                    latestNomineeDay = current.day
                }
            } else if (current.day != latestNomineeDay) {
                latestNomineeSeat = null
            }
            result += ClocktowerTableFeedItem.Single(current)
            i++
        }
    }
    return result
}

@Composable
internal fun ClocktowerMessageList(
    state: UIClocktowerTableState,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    surface: Color,
    currentRoundOnly: Boolean = false,
    hiddenBubbleId: String? = null,
    hideStreamingBubble: Boolean = false,
    hasActiveSpotlight: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val live = state.live
    val waiting = state.waiting
    val visibleLive = live?.takeIf {
        !hideStreamingBubble &&
            state.running &&
            state.humanAction == null &&
            (it.content.isNotBlank() || waiting == null)
    }
    val visibleWaiting = if (state.running && state.humanAction == null && visibleLive == null) {
        waiting
    } else {
        null
    }
    val waitingStartedAtMs = remember(visibleWaiting?.key) {
        if (visibleWaiting != null) System.currentTimeMillis() else 0L
    }
    val roundFiltered = remember(state.bubbles, currentRoundOnly, state.day) {
        if (currentRoundOnly) state.bubbles.filter { it.day == state.day } else state.bubbles
    }
    val visibleBubbles = remember(roundFiltered, hiddenBubbleId) {
        if (hiddenBubbleId == null) roundFiltered else roundFiltered.filterNot { it.id == hiddenBubbleId }
    }
    val feedItems = remember(visibleBubbles) {
        groupClocktowerTableBubbles(visibleBubbles)
    }
    val streamBucket = (visibleLive?.content?.length ?: 0) / 60
    val visibleBubbleIds = remember(visibleBubbles) { visibleBubbles.map { it.id } }
    val extra = if (visibleLive != null || visibleWaiting != null) 1 else 0
    val lastTargetIndex = feedItems.lastIndex + extra
    val latestTargetIndex = rememberUpdatedState(lastTargetIndex)
    val stickyScroll = rememberStickyFeedScrollState(
        itemIds = visibleBubbleIds,
        lastTargetIndex = lastTargetIndex,
        liveUpdateKeys = arrayOf(
            visibleLive?.seat,
            visibleLive?.content?.isNotBlank(),
            visibleWaiting?.key,
            visibleWaiting?.done,
            streamBucket,
        ),
        filterResetKey = currentRoundOnly,
    )
    val coroutineScope = rememberCoroutineScope()

    if (feedItems.isEmpty() && visibleLive == null && visibleWaiting == null) {
        if (!hasActiveSpotlight) {
            Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    text = "钟声尚未敲响，\n等待说书人发牌与入夜",
                    modifier = Modifier.padding(horizontal = 12.dp),
                    fontSize = UITableTokens.FsName,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center,
                    color = dimColor,
                )
            }
        } else {
            Spacer(modifier = modifier.fillMaxWidth())
        }
        return
    }

    Box(modifier = modifier.fillMaxWidth()) {
        LazyColumn(
            state = stickyScroll.listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 9.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(feedItems, key = { it.id }) { item ->
                when (item) {
                    is ClocktowerTableFeedItem.WhisperGroup -> {
                        ClocktowerWhisperGroupCard(
                            group = item,
                            night = night,
                            textColor = textColor,
                            dimColor = dimColor,
                        )
                    }
                    is ClocktowerTableFeedItem.VoteGroup -> {
                        ClocktowerVoteGroupCard(
                            group = item,
                            night = night,
                            textColor = textColor,
                            dimColor = dimColor,
                        )
                    }
                    is ClocktowerTableFeedItem.Single -> {
                        ClocktowerBubbleRow(
                            bubble = item.bubble,
                            night = night,
                            textColor = textColor,
                            dimColor = dimColor,
                            surface = surface,
                        )
                    }
                }
            }
            if (visibleLive != null) {
                item(key = "__ct_live__") {
                    ClocktowerLiveSpeechRow(
                        live = visibleLive,
                        night = night,
                        textColor = textColor,
                        dimColor = dimColor,
                    )
                }
            } else if (visibleWaiting != null) {
                item(key = "__ct_waiting__") {
                    ClocktowerWaitingCard(
                        waiting = visibleWaiting,
                        startedAtMs = waitingStartedAtMs,
                        night = night,
                        textColor = textColor,
                        dimColor = dimColor,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = !stickyScroll.isPinnedToBottom,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 10.dp, bottom = 10.dp),
        ) {
            ClocktowerJumpToBottomPill(
                unreadCount = stickyScroll.unreadCount,
                night = night,
                textColor = textColor,
                onClick = {
                    coroutineScope.launch {
                        stickyScroll.jumpToBottom(visibleBubbleIds) { latestTargetIndex.value }
                    }
                },
            )
        }
    }
}

@Composable
private fun ClocktowerJumpToBottomPill(
    unreadCount: Int,
    night: Boolean,
    textColor: Color,
    onClick: () -> Unit,
) {
    val accent = if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
    val accentTextColor = if (night) Color(0xFF0A1424) else Color.White
    val fill = if (night) Color(0xF2241E1A) else Color(0xFAFFFDF9)
    val border = if (unreadCount > 0) {
        accent.copy(alpha = if (night) 0.55f else 0.42f)
    } else if (night) {
        Color(0x40F2E6D8)
    } else {
        Color(0x28241C14)
    }
    if (unreadCount > 0) {
        val pillShape = RoundedCornerShape(50)
        Row(
            modifier = Modifier
                .shadow(4.dp, pillShape, clip = false, ambientColor = UIShadowSoft, spotColor = UIShadowSoft)
                .clip(pillShape)
                .background(fill)
                .border(0.9.dp, border, pillShape)
                .clickable(onClick = onClick)
                .padding(start = 7.dp, end = 9.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(accent)
                    .padding(horizontal = 6.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (unreadCount > 99) "99+" else unreadCount.toString(),
                    fontSize = 10.5.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentTextColor,
                )
            }
            Text(
                text = "条新消息",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = textColor,
            )
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = "跳转到最新消息",
                modifier = Modifier.size(15.dp),
                tint = textColor.copy(alpha = 0.85f),
            )
        }
    } else {
        Box(
            modifier = Modifier
                .size(34.dp)
                .shadow(4.dp, CircleShape, clip = false, ambientColor = UIShadowSoft, spotColor = UIShadowSoft)
                .clip(CircleShape)
                .background(fill)
                .border(0.9.dp, border, CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = "回到底部",
                modifier = Modifier.size(18.dp),
                tint = textColor.copy(alpha = 0.88f),
            )
        }
    }
}

@Composable
private fun bubbleStyle(kind: UIClocktowerBubbleKind, night: Boolean): ClocktowerBubbleStyle {
    val accent = when (kind) {
        UIClocktowerBubbleKind.SPEECH -> if (night) Color(0xFFE0B46C) else Color(0xFF9C6D24)
        UIClocktowerBubbleKind.WHISPER -> if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
        UIClocktowerBubbleKind.SECRET -> if (night) UITableTokens.TealNight else UITableTokens.Teal
        UIClocktowerBubbleKind.NOMINATION, UIClocktowerBubbleKind.VOTE -> UITableTokens.VoteRed
        UIClocktowerBubbleKind.STORYTELLER -> UITableTokens.Gold
    }
    val fill = when (kind) {
        UIClocktowerBubbleKind.SPEECH -> Brush.verticalGradient(
            if (night) listOf(Color(0xEE221C19), Color(0xE81B1613))
            else listOf(Color(0xF7FFFDF9), Color(0xF2F7F1E5)),
        )
        UIClocktowerBubbleKind.WHISPER -> Brush.verticalGradient(
            if (night) listOf(Color(0xED1B2331), Color(0xE6151C28))
            else listOf(Color(0xF5F4F8FF), Color(0xEFEAEFF9)),
        )
        UIClocktowerBubbleKind.SECRET -> Brush.verticalGradient(
            if (night) listOf(Color(0xED162624), Color(0xE6121F1D))
            else listOf(Color(0xF5F2FBF8), Color(0xEFE6F4F0)),
        )
        UIClocktowerBubbleKind.NOMINATION, UIClocktowerBubbleKind.VOTE -> Brush.verticalGradient(
            if (night) listOf(Color(0xED2B1918), Color(0xE6221413))
            else listOf(Color(0xF5FFF6F4), Color(0xEFFCEBE7)),
        )
        UIClocktowerBubbleKind.STORYTELLER -> Brush.verticalGradient(
            if (night) listOf(Color(0x90211B18), Color(0x90211B18))
            else listOf(Color(0xD8FFF9EC), Color(0xD8FFF9EC)),
        )
    }
    val border = when (kind) {
        UIClocktowerBubbleKind.SPEECH -> if (night) Color(0x32F2E6D8) else Color(0x1E241C14)
        UIClocktowerBubbleKind.STORYTELLER -> accent.copy(alpha = if (night) 0.42f else 0.28f)
        else -> accent.copy(alpha = if (night) 0.48f else 0.30f)
    }
    return ClocktowerBubbleStyle(fill = fill, border = border, accent = accent)
}

@Composable
private fun GlassCard(
    style: ClocktowerBubbleStyle,
    modifier: Modifier = Modifier,
    shape: Shape = SpeechBubbleShape,
    elevation: Dp = 2.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                clip = false,
                ambientColor = UIShadowSoft,
                spotColor = UIShadowSoft,
            )
            .clip(shape)
            .background(style.fill)
            .border(0.8.dp, style.border, shape)
            .padding(horizontal = 11.dp, vertical = 9.dp),
        content = content,
    )
}

@Composable
private fun ClocktowerBubbleRow(
    bubble: UIClocktowerBubble,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    surface: Color,
) {
    if (bubble.kind == UIClocktowerBubbleKind.STORYTELLER ||
        bubble.kind == UIClocktowerBubbleKind.NOMINATION ||
        bubble.kind == UIClocktowerBubbleKind.VOTE
    ) {
        val pillAccent = when (bubble.kind) {
            UIClocktowerBubbleKind.NOMINATION, UIClocktowerBubbleKind.VOTE -> UITableTokens.VoteRed
            else -> UITableTokens.Gold
        }
        val pillBg = if (night) {
            if (bubble.kind == UIClocktowerBubbleKind.STORYTELLER) surface else Color(0xD92B1918)
        } else {
            if (bubble.kind == UIClocktowerBubbleKind.STORYTELLER) surface else Color(0xF2FFF5F3)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(pillBg)
                .border(0.7.dp, pillAccent.copy(alpha = if (night) 0.42f else 0.26f), RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            val tag = bubble.speakerName?.let { "${bubble.scopeTag} · $it" } ?: bubble.scopeTag.ifBlank { "说书人" }
            Text(
                text = tag,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = pillAccent,
            )
            Text(
                text = bubble.text,
                fontSize = UITableTokens.FsMeta,
                lineHeight = 16.5.sp,
                color = textColor.copy(alpha = 0.90f),
                textAlign = TextAlign.Center,
            )
        }
        return
    }

    val style = bubbleStyle(bubble.kind, night)
    val tagText = when (bubble.kind) {
        UIClocktowerBubbleKind.WHISPER -> bubble.scopeTag.ifBlank { "私聊" }
        UIClocktowerBubbleKind.SECRET -> "密信"
        else -> bubble.scopeTag.ifBlank { "发言" }
    }
    GlassCard(style = style, modifier = Modifier.fillMaxWidth()) {
        SpeechHeader(
            speaker = bubble.speakerName,
            seat = bubble.seat,
            avatarPath = bubble.speakerAvatar,
            night = night,
            accent = style.accent,
            textColor = textColor,
            tagText = tagText,
            isStreaming = false,
        )
        UIMarkdownText(
            text = bubble.text,
            modifier = Modifier.padding(top = 6.dp),
            baseSize = UITableTokens.FsSpeech,
            baseLineHeight = UITableTokens.FsSpeechLine,
            color = textColor.copy(alpha = 0.95f),
        )
        if (bubble.tokenText.isNotBlank()) {
            Text(
                text = bubble.tokenText,
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(top = 4.dp),
                fontSize = 9.5.sp,
                color = dimColor.copy(alpha = 0.72f),
            )
        }
    }
}

@Composable
private fun SpeechHeader(
    speaker: String?,
    seat: Int?,
    avatarPath: String?,
    night: Boolean,
    accent: Color,
    textColor: Color,
    tagText: String,
    isStreaming: Boolean,
) {
    val ringColor = accent.copy(alpha = if (isStreaming) 0.72f else if (night) 0.42f else 0.34f)
    val hairline = if (night) Color(0x1CF5E8D8) else Color(0x14241C14)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .border(if (isStreaming) 1.3.dp else 0.9.dp, ringColor, CircleShape)
                    .padding(1.dp),
            ) {
                UIAvatar(name = speaker ?: "?", avatarPath = avatarPath, size = 26.dp, shape = CircleShape)
            }
            Spacer(Modifier.width(7.dp))
            seat?.let {
                Text(
                    text = "${it}号",
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(accent.copy(alpha = if (night) 0.24f else 0.13f))
                        .border(0.6.dp, accent.copy(alpha = if (night) 0.45f else 0.28f), RoundedCornerShape(50))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = speaker?.substringAfter(" ", speaker) ?: "玩家",
                fontSize = UITableTokens.FsName,
                fontWeight = FontWeight.SemiBold,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = tagText,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(accent.copy(alpha = if (night) 0.20f else 0.10f))
                    .padding(horizontal = 6.dp, vertical = 1.dp),
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent,
            )
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.6.dp)
                .background(hairline),
        )
    }
}

@Composable
private fun ClocktowerLiveSpeechRow(
    live: UIClocktowerLiveBubble,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
) {
    val style = bubbleStyle(UIClocktowerBubbleKind.SPEECH, night)
    GlassCard(style = style, modifier = Modifier.fillMaxWidth(), elevation = 3.dp) {
        SpeechHeader(
            speaker = live.speakerName,
            seat = live.seat,
            avatarPath = live.speakerAvatar,
            night = night,
            accent = style.accent,
            textColor = textColor,
            tagText = if (live.isDecision) "行动中" else "发言中",
            isStreaming = true,
        )
        if (live.content.isNotBlank()) {
            UIMarkdownText(
                text = live.content,
                trailing = "▌",
                modifier = Modifier.padding(top = 6.dp),
                baseSize = UITableTokens.FsSpeech,
                baseLineHeight = UITableTokens.FsSpeechLine,
                color = textColor.copy(alpha = 0.94f),
            )
        } else {
            Row(
                modifier = Modifier.padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ClocktowerThinkingDot(color = style.accent)
                Text(
                    text = if (live.isDecision) "正在权衡决策…" else "正在组织语言…",
                    fontSize = UITableTokens.FsMeta,
                    color = dimColor,
                )
            }
        }
    }
}

@Composable
private fun ClocktowerWaitingCard(
    waiting: UIClocktowerWaiting,
    startedAtMs: Long = 0L,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
) {
    val anchorStartedAt = remember(waiting.key, startedAtMs) {
        if (startedAtMs > 0L) startedAtMs else System.currentTimeMillis()
    }
    var elapsedSeconds by remember(waiting.key, anchorStartedAt) {
        mutableIntStateOf(tableElapsedSecondsSince(anchorStartedAt))
    }
    LaunchedEffect(waiting.key, anchorStartedAt) {
        while (true) {
            elapsedSeconds = tableElapsedSecondsSince(anchorStartedAt)
            delay(500L)
        }
    }

    val stressed = !waiting.maskedNight &&
        waiting.limitSeconds > 0 &&
        elapsedSeconds * 100 >= waiting.limitSeconds * 80
    val accent = if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
    val timerColor = when {
        stressed && night -> Color(0xFFFFB4B0)
        stressed -> UITableTokens.FateRed
        else -> accent
    }
    val timerLabel = if (waiting.limitSeconds > 0 && !waiting.maskedNight) {
        "${elapsedSeconds}s / ${waiting.limitSeconds}s"
    } else {
        "${elapsedSeconds}s"
    }
    val fill = if (night) Color(0x881A2029) else Color(0xDDF4F7FC)
    val border = accent.copy(alpha = if (night) 0.45f else 0.25f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(fill)
            .border(0.75.dp, border, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (waiting.seat != null && waiting.speakerName != null && !waiting.maskedNight) {
                UIAvatar(
                    name = waiting.speakerName,
                    avatarPath = waiting.speakerAvatar,
                    size = 24.dp,
                    shape = CircleShape,
                    modifier = Modifier.alpha(0.9f),
                )
                Spacer(Modifier.width(8.dp))
            } else {
                ClocktowerThinkingDot(color = accent)
                Spacer(Modifier.width(8.dp))
            }
            val title = when {
                waiting.maskedNight -> waiting.actionLabel
                waiting.seat != null -> "${waiting.seat} 号 · ${waiting.actionLabel}"
                else -> waiting.actionLabel
            }
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                fontSize = UITableTokens.FsName,
                fontWeight = FontWeight.Medium,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = timerLabel,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = timerColor,
            )
        }
        if (!waiting.maskedNight && waiting.seat == null && (waiting.total > 1 || waiting.pendingSeats.isNotEmpty())) {
            val fraction = if (waiting.total > 0) {
                (waiting.done.toFloat() / waiting.total.toFloat()).coerceIn(0f, 1f)
            } else 0f
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (night) UITableTokens.NightControlFill else UITableTokens.DayControlFill),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(5.dp)
                            .clip(RoundedCornerShape(50))
                            .background(accent),
                    )
                }
                Text(
                    text = "${waiting.done}/${waiting.total}",
                    fontSize = 11.sp,
                    color = dimColor,
                )
            }
            if (waiting.pendingSeats.isNotEmpty()) {
                val preview = if (waiting.pendingSeats.size <= 5) {
                    waiting.pendingSeats.joinToString("、") { "${it}号" }
                } else {
                    waiting.pendingSeats.take(5).joinToString("、") { "${it}号" } + " 等 ${waiting.pendingSeats.size} 人"
                }
                Text(
                    text = "思考中：$preview",
                    fontSize = UITableTokens.FsMeta,
                    color = dimColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            val micro = when {
                waiting.maskedNight && elapsedSeconds < 8 -> "入夜闭眼，暗流正在涌动…"
                waiting.maskedNight && elapsedSeconds < 20 -> "夜色沉静，说书人正在逐位唤醒…"
                waiting.maskedNight -> "深思熟虑中，很快即将天亮…"
                elapsedSeconds < 5 -> "正在梳理场上信息…"
                elapsedSeconds < 12 -> "正在核对发言与线索…"
                elapsedSeconds < 22 -> "正在推演恶魔与酒鬼分布…"
                else -> "正在深度推演策略…"
            }
            Text(
                text = micro,
                fontSize = UITableTokens.FsMeta,
                color = dimColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClocktowerVoteGroupCard(
    group: ClocktowerTableFeedItem.VoteGroup,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
) {
    val parsed = remember(group.votes) {
        group.votes.map { it to parseClocktowerVoteEntry(it) }
    }
    val yesCount = parsed.count { it.second.isYes }
    val abstainCount = parsed.size - yesCount
    val reqVotes = parsed.firstNotNullOfOrNull { it.second.requiredVotes }
    val reachedLine = reqVotes != null && yesCount >= reqVotes
    val accent = if (reachedLine) {
        UITableTokens.VoteRed
    } else if (night) {
        Color(0xFFE5B869)
    } else {
        Color(0xFFB36219)
    }
    val cardShape = RoundedCornerShape(12.dp)
    val cardBg = if (night) Color(0xD92B1918) else Color(0xF2FFF5F3)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(cardBg)
            .border(0.7.dp, accent.copy(alpha = if (night) 0.42f else 0.28f), cardShape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val titlePrefix = group.nomineeSeat?.let { "投${it}号" } ?: "处决投票"
            val lineSuffix = if (reachedLine) {
                "（达${reqVotes}票线）"
            } else {
                reqVotes?.let { "（需${it}票）" }.orEmpty()
            }
            Text(
                text = "$titlePrefix · ${yesCount}赞/${abstainCount}弃$lineSuffix",
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clip(RoundedCornerShape(50))
                    .background(accent.copy(alpha = if (night) 0.24f else 0.12f))
                    .border(0.6.dp, accent.copy(alpha = if (night) 0.45f else 0.28f), RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "${group.votes.size}人",
                fontSize = 10.sp,
                color = dimColor,
                maxLines = 1,
            )
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            parsed.forEach { (b, summary) ->
                val seatText = b.seat?.let { "${it}号" } ?: b.speakerName?.take(4).orEmpty()
                val chipFg = when {
                    summary.isYes && summary.isGhost -> UITableTokens.PoisonPurple
                    summary.isYes -> UITableTokens.VoteRed
                    else -> dimColor
                }
                val chipBg = chipFg.copy(
                    alpha = when {
                        summary.isYes && night -> 0.24f
                        summary.isYes -> 0.13f
                        night -> 0.14f
                        else -> 0.08f
                    },
                )
                val chipBorder = chipFg.copy(
                    alpha = if (summary.isYes) {
                        if (night) 0.52f else 0.36f
                    } else {
                        if (night) 0.26f else 0.18f
                    },
                )
                val badge = when {
                    summary.isYes && summary.isGhost -> "✓幽"
                    summary.isYes -> "✓赞"
                    else -> "弃"
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(chipBg)
                        .border(0.6.dp, chipBorder, RoundedCornerShape(50))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = seatText,
                        fontSize = 11.sp,
                        fontWeight = if (summary.isYes) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (summary.isYes) textColor else dimColor,
                        maxLines = 1,
                    )
                    Text(
                        text = badge,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = chipFg,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun ClocktowerWhisperGroupCard(
    group: ClocktowerTableFeedItem.WhisperGroup,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
) {
    val palette = CLOCKTOWER_WHISPER_PAIR_PALETTES[group.pairIndex % CLOCKTOWER_WHISPER_PAIR_PALETTES.size]
    val cardShape = RoundedCornerShape(UIRadiusCard)
    val bgColor = if (night) palette.bgDark else palette.bgLight
    val borderColor = palette.accent.copy(alpha = if (night) 0.55f else 0.40f)
    val innerBg = if (night) Color(0x38000000) else Color(0xCCFFFFFF)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(2.dp, cardShape, clip = false, ambientColor = UIShadowSoft, spotColor = UIShadowSoft)
            .clip(cardShape)
            .background(bgColor)
            .border(1.1.dp, borderColor, cardShape)
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "第 ${group.day} 天 · ${group.scopeTag}",
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(palette.accent.copy(alpha = if (night) 0.28f else 0.14f))
                    .border(0.7.dp, palette.accent.copy(alpha = 0.4f), RoundedCornerShape(50))
                    .padding(horizontal = 9.dp, vertical = 3.dp),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = palette.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "私聊密室 · ${group.messages.size} 条",
                fontSize = 10.sp,
                color = palette.accent.copy(alpha = 0.85f),
            )
        }

        group.messages.forEach { bubble ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(innerBg)
                    .border(0.6.dp, palette.accent.copy(alpha = 0.22f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                SpeechHeader(
                    speaker = bubble.speakerName,
                    seat = bubble.seat,
                    avatarPath = bubble.speakerAvatar,
                    night = night,
                    accent = palette.accent,
                    textColor = textColor,
                    tagText = "密聊",
                    isStreaming = false,
                )
                UIMarkdownText(
                    text = bubble.text,
                    baseSize = UITableTokens.FsSpeech,
                    baseLineHeight = UITableTokens.FsSpeechLine,
                    color = textColor.copy(alpha = 0.95f),
                )
                if (bubble.tokenText.isNotBlank()) {
                    Text(
                        text = bubble.tokenText,
                        modifier = Modifier.align(Alignment.End),
                        fontSize = 9.5.sp,
                        color = dimColor.copy(alpha = 0.72f),
                    )
                }
            }
        }
    }
}
