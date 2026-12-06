package com.ui.clocktower

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ui.clocktower.data.ClocktowerReviewRoleScope
import com.ui.clocktower.data.UIClocktowerBubble
import com.ui.clocktower.data.UIClocktowerBubbleKind
import com.ui.clocktower.data.UIClocktowerReviewState
import com.ui.clocktower.data.UIClocktowerScriptRole
import com.ui.clocktower.data.UIClocktowerSeat
import com.ui.clocktower.data.UIClocktowerTeam
import com.ui.clocktower.data.accentColor
import com.ui.clocktower.data.filterClocktowerReviewRoles
import com.ui.clocktower.data.zhLabel
import com.ui.common.UIAvatar
import com.ui.common.UIMarkdownText
import com.ui.common.pageInsetsBottom
import com.ui.common.pageInsetsTop
import com.ui.common.table.UITableTokens
import com.ui.common.theme.UIFieldFill
import com.ui.common.theme.UIFriendBarDividerColor
import com.ui.common.theme.UIFriendBarItemMetaColor
import com.ui.common.theme.UIFriendBarItemSubtitleColor
import com.ui.common.theme.UIFriendBarOnlineGreen
import com.ui.common.theme.UIFriendBarRed
import com.ui.common.theme.UIFriendBarTabSelectedBg
import com.ui.common.theme.UIFriendBarTabSelectedText
import com.ui.common.theme.UIFriendBarTabUnselectedBg
import com.ui.common.theme.UIFriendBarTabUnselectedText
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGlassSurfaceStrong
import com.ui.common.theme.UIGradientBackground
import com.ui.common.theme.UIIsDarkTheme
import com.ui.common.theme.UIIsStarryTheme
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.UISeparator
import com.ui.common.theme.UIShadowSoft
import com.ui.common.theme.UITopBar
import com.ui.common.theme.UIUnderlineTabItem
import com.ui.common.theme.UIUnderlineTabs
import com.ui.common.theme.uiCard

private val EvilBanner = listOf(Color(0xFF17100E), Color(0xFF5A1D19))
private val GoodBanner = listOf(Color(0xFF171412), Color(0xFF283E66))

internal sealed interface ClocktowerReviewFeedItem {
    val id: String

    data class Single(val bubble: UIClocktowerBubble) : ClocktowerReviewFeedItem {
        override val id: String get() = bubble.id
    }

    data class WhisperGroup(
        val day: Int,
        val scopeTag: String,
        val pairIndex: Int,
        val messages: List<UIClocktowerBubble>,
    ) : ClocktowerReviewFeedItem {
        override val id: String get() = "wg-$day-$scopeTag-${messages.first().id}"
    }

    data class VoteGroup(
        val day: Int,
        val votes: List<UIClocktowerBubble>,
    ) : ClocktowerReviewFeedItem {
        override val id: String get() = "vg-$day-${votes.first().id}"
    }
}

private val VOTE_REQ_REGEX = Regex("""/(\d+)\s*票""")

internal data class ClocktowerVoteSummary(
    val isYes: Boolean,
    val isGhost: Boolean,
    val requiredVotes: Int?,
)

internal fun parseClocktowerVoteEntry(bubble: UIClocktowerBubble): ClocktowerVoteSummary {
    val text = bubble.text
    return ClocktowerVoteSummary(
        isYes = text.contains("赞成"),
        isGhost = text.contains("幽灵"),
        requiredVotes = VOTE_REQ_REGEX.find(text)?.groupValues?.get(1)?.toIntOrNull(),
    )
}

internal fun groupClocktowerReviewBubbles(
    bubbles: List<UIClocktowerBubble>,
): List<ClocktowerReviewFeedItem> {
    if (bubbles.isEmpty()) return emptyList()
    val result = mutableListOf<ClocktowerReviewFeedItem>()
    val pairColorIndex = mutableMapOf<Pair<Int, String>, Int>()
    var i = 0
    while (i < bubbles.size) {
        val current = bubbles[i]
        if (current.kind == UIClocktowerBubbleKind.WHISPER && current.scopeTag.isNotBlank()) {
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
                result += ClocktowerReviewFeedItem.WhisperGroup(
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
            result += ClocktowerReviewFeedItem.VoteGroup(
                day = current.day,
                votes = grouped,
            )
            i = j
        } else {
            result += ClocktowerReviewFeedItem.Single(current)
            i++
        }
    }
    return result
}

@Composable
fun UIClocktowerReviewScreen(
    review: UIClocktowerReviewState,
    onBack: () -> Unit,
) {
    var reviewTab by rememberSaveable { mutableIntStateOf(0) }
    var scopeFilter by rememberSaveable { mutableIntStateOf(0) }
    var filterSeat by rememberSaveable { mutableStateOf<Int?>(null) }
    var roleScope by rememberSaveable { mutableStateOf(ClocktowerReviewRoleScope.ALL) }
    var inspectingSeat by remember { mutableStateOf<UIClocktowerSeat?>(null) }
    val seatByNum = remember(review.seats) { review.seats.associateBy { it.seat } }
    val inPlayCount = remember(review.roleAbilities) { review.roleAbilities.count { it.isInPlay } }
    val outOfPlayCount = remember(review.roleAbilities, inPlayCount) { review.roleAbilities.size - inPlayCount }
    val displayedRoles = remember(review.roleAbilities, roleScope) {
        filterClocktowerReviewRoles(review.roleAbilities, roleScope)
    }

    val filteredBubbles = remember(review.bubbles, scopeFilter, filterSeat) {
        review.bubbles.filter { b ->
            val passScope = when (scopeFilter) {
                1 -> b.kind == UIClocktowerBubbleKind.SPEECH ||
                    b.kind == UIClocktowerBubbleKind.STORYTELLER ||
                    b.kind == UIClocktowerBubbleKind.NOMINATION ||
                    b.kind == UIClocktowerBubbleKind.VOTE
                2 -> b.kind == UIClocktowerBubbleKind.WHISPER ||
                    b.kind == UIClocktowerBubbleKind.SECRET
                else -> true
            }
            val passSeat = filterSeat == null || b.seat == filterSeat
            passScope && passSeat
        }
    }
    val feedItems = remember(filteredBubbles) {
        groupClocktowerReviewBubbles(filteredBubbles)
    }

    UIGradientBackground(modifier = Modifier.pageInsetsTop()) {
        Column(modifier = Modifier.fillMaxSize()) {
            UITopBar(
                title = "复盘",
                subtitle = "暗流涌动 · 魔典与全视角对白都在这儿",
                onBack = onBack,
            )

            UIUnderlineTabs(
                tabs = listOf(
                    UIUnderlineTabItem("0", "魔典底牌"),
                    UIUnderlineTabItem("1", "逐日全录", count = review.bubbles.size),
                ),
                selectedKey = reviewTab.toString(),
                onSelect = { reviewTab = it.toIntOrNull() ?: 0 },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalSpacing = 22.dp,
            )

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (reviewTab == 0) {
                    item(key = "__banner__") {
                        ClocktowerWinnerBanner(review = review)
                    }
                    item(key = "__seats_hdr__") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "魔典底牌揭晓",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarTitleColor,
                            )
                            Text(
                                text = "点击头像看技能与全部发言",
                                fontSize = 11.sp,
                                color = UIFriendBarItemMetaColor,
                            )
                        }
                    }
                    item(key = "__seats_card__") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                                .padding(vertical = 4.dp),
                        ) {
                            review.seats.forEachIndexed { idx, seat ->
                                if (idx > 0) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp)
                                            .height(0.6.dp)
                                            .background(UISeparator),
                                    )
                                }
                                ReviewSeatRow(
                                    seat = seat,
                                    onClick = { inspectingSeat = seat },
                                )
                            }
                        }
                    }
                    if (review.roleAbilities.isNotEmpty()) {
                        item(key = "__roles_hdr__") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "魔典全部角色图鉴",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = UIFriendBarTitleColor,
                                    )
                                    Text(
                                        text = "共 ${review.roleAbilities.size} 个 · 在场 $inPlayCount / 局外 $outOfPlayCount",
                                        fontSize = 11.sp,
                                        color = UIFriendBarItemMetaColor,
                                    )
                                }
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    FilterPill(
                                        label = "全部 (${review.roleAbilities.size})",
                                        selected = roleScope == ClocktowerReviewRoleScope.ALL,
                                        onClick = { roleScope = ClocktowerReviewRoleScope.ALL },
                                    )
                                    FilterPill(
                                        label = "对局中 ($inPlayCount)",
                                        selected = roleScope == ClocktowerReviewRoleScope.IN_PLAY,
                                        onClick = { roleScope = ClocktowerReviewRoleScope.IN_PLAY },
                                    )
                                    FilterPill(
                                        label = "对局外 ($outOfPlayCount)",
                                        selected = roleScope == ClocktowerReviewRoleScope.OUT_OF_PLAY,
                                        onClick = { roleScope = ClocktowerReviewRoleScope.OUT_OF_PLAY },
                                    )
                                }
                            }
                        }
                        item(key = "__roles_card__") {
                            ClocktowerReviewRoleAbilitiesCard(
                                roles = displayedRoles,
                                showSectionHeaders = roleScope == ClocktowerReviewRoleScope.ALL,
                                inPlayCount = inPlayCount,
                                outOfPlayCount = outOfPlayCount,
                            )
                        }
                    }
                } else {
                    item(key = "__scope_filters__") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                listOf("全部", "公开发言与投票", "私聊与夜间密信").forEachIndexed { idx, label ->
                                    FilterPill(
                                        label = label,
                                        selected = scopeFilter == idx,
                                        onClick = { scopeFilter = idx },
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                FilterPill(
                                    label = "全桌",
                                    selected = filterSeat == null,
                                    onClick = { filterSeat = null },
                                )
                                review.seats.forEach { s ->
                                    FilterPill(
                                        label = "${s.seat}号",
                                        selected = filterSeat == s.seat,
                                        onClick = { filterSeat = if (filterSeat == s.seat) null else s.seat },
                                    )
                                }
                            }
                        }
                    }

                    items(feedItems, key = { it.id }) { item ->
                        when (item) {
                            is ClocktowerReviewFeedItem.WhisperGroup -> {
                                WhisperReviewGroupCard(
                                    group = item,
                                    seatByNum = seatByNum,
                                    onInspectSeat = { inspectingSeat = it },
                                )
                            }
                            is ClocktowerReviewFeedItem.VoteGroup -> {
                                VoteReviewGroupCard(
                                    group = item,
                                    seatByNum = seatByNum,
                                    onInspectSeat = { inspectingSeat = it },
                                )
                            }
                            is ClocktowerReviewFeedItem.Single -> {
                                val b = item.bubble
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .uiCard(shape = RoundedCornerShape(UIRadiusCard), elevation = 2.dp)
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    ReviewBubbleHeader(
                                        b = b,
                                        seatByNum = seatByNum,
                                        onInspectSeat = { inspectingSeat = it },
                                    )
                                    if (b.reasoning.isNotBlank()) {
                                        ClocktowerReviewThought(
                                            reasoning = b.reasoning,
                                            stateKey = b.id,
                                        )
                                    }
                                    UIMarkdownText(
                                        text = b.text,
                                        baseSize = 13.5.sp,
                                        baseLineHeight = 20.sp,
                                        color = UIFriendBarTitleColor,
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(4.dp).pageInsetsBottom())
                }
            }
        }

        inspectingSeat?.let { seat ->
            ClocktowerReviewSeatDialog(
                seat = seat,
                bubbles = review.bubbles.filter { it.seat == seat.seat },
                onDismiss = { inspectingSeat = null },
            )
        }
    }
}

@Composable
private fun ClocktowerWinnerBanner(review: UIClocktowerReviewState) {
    val bannerShape = RoundedCornerShape(UIRadiusCard)
    val glowColor = if (review.evilWon) Color(0x40FF6B6B) else Color(0x406EA8FF)
    val shadowTint = if (review.evilWon) Color(0x386E1E29) else Color(0x381D4272)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 16.dp,
                shape = bannerShape,
                clip = false,
                ambientColor = shadowTint,
                spotColor = shadowTint,
            )
            .clip(bannerShape)
            .background(Brush.linearGradient(if (review.evilWon) EvilBanner else GoodBanner))
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(glowColor, Color.Transparent),
                        center = Offset(size.width * 0.88f, size.height * 0.16f),
                        radius = size.width * 0.55f,
                    ),
                    radius = size.width * 0.55f,
                    center = Offset(size.width * 0.88f, size.height * 0.16f),
                )
            }
            .border(0.8.dp, Color(0x2EFFFFFF), bannerShape)
            .padding(horizontal = 18.dp, vertical = 18.dp),
    ) {
        Text(
            text = if (review.evilWon) "终局魔典 · 邪恶阵营" else "终局魔典 · 善良阵营",
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color(0x24FFFFFF))
                .padding(horizontal = 9.dp, vertical = 3.dp),
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.88f),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = review.winnerLabel,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.4.sp,
            color = Color.White,
        )
        if (review.winReason.isNotBlank()) {
            Text(
                text = review.winReason,
                modifier = Modifier.padding(top = 4.dp),
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = Color.White.copy(alpha = 0.86f),
            )
        }
        val footer = buildList {
            add("第 ${review.day} 天收官")
            if (review.demonBluffsText.isNotBlank()) add(review.demonBluffsText)
            add(review.totalTokensText)
        }.joinToString(" · ")
        Text(
            text = footer,
            modifier = Modifier.padding(top = 12.dp),
            fontSize = 11.sp,
            lineHeight = 16.sp,
            color = Color.White.copy(alpha = 0.65f),
        )
    }
}

@Composable
private fun ReviewSeatRow(
    seat: UIClocktowerSeat,
    onClick: () -> Unit,
) {
    val roleColor = seat.team.accentColor(fallback = UIFriendBarItemMetaColor)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        UIAvatar(name = seat.name, avatarPath = seat.avatarPath, size = 36.dp, shape = CircleShape)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "${seat.seat} 号 ${seat.name}",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = UIFriendBarTitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (seat.isHuman) {
                    Text(
                        text = "我",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = UITableTokens.SelfBlue,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(UITableTokens.SelfBlue.copy(alpha = 0.12f))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
            val detail = if (seat.trueRoleLabel != seat.apparentRoleLabel && seat.apparentRoleLabel.isNotBlank()) {
                "${seat.trueRoleLabel}（以为自己是：${seat.apparentRoleLabel}）"
            } else {
                seat.trueRoleLabel
            }
            val extra = buildList {
                if (seat.poisoned) add("曾中毒")
                if (seat.isRedHerring) add("天敌干扰")
                if (!seat.alive && seat.ghostVoteAvailable) add("余幽灵票")
                if (seat.modelLabel.isNotBlank()) add(seat.modelLabel)
            }.joinToString(" · ")
            Text(
                text = if (extra.isNotBlank()) "$detail · $extra" else detail,
                fontSize = 12.sp,
                color = roleColor,
            )
            if (seat.roleAbilityLabel.isNotBlank()) {
                Text(
                    text = seat.roleAbilityLabel,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = UIFriendBarItemSubtitleColor,
                )
            }
        }
        Spacer(Modifier.width(4.dp))
        Text(
            text = if (seat.alive) "存活" else "已亡",
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = if (seat.alive) UIFriendBarOnlineGreen else UIFriendBarItemMetaColor,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(
                    if (seat.alive) UIFriendBarOnlineGreen.copy(alpha = 0.12f)
                    else UIFriendBarItemMetaColor.copy(alpha = 0.12f),
                )
                .padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Text(
        text = label,
        fontSize = 12.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        color = if (selected) UIFriendBarTabSelectedText else UIFriendBarTabUnselectedText,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) UIFriendBarTabSelectedBg else UIFriendBarTabUnselectedBg)
            .border(
                width = 0.7.dp,
                color = if (selected) UIFriendBarTabSelectedBg else UIFriendBarDividerColor,
                shape = RoundedCornerShape(50),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 5.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClocktowerReviewRoleAbilitiesCard(
    roles: List<UIClocktowerScriptRole>,
    showSectionHeaders: Boolean,
    inPlayCount: Int,
    outOfPlayCount: Int,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .uiCard(shape = RoundedCornerShape(UIRadiusCard))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (roles.isEmpty()) {
            Text(
                text = "当前筛选下暂无角色",
                fontSize = 12.sp,
                color = UIFriendBarItemMetaColor,
            )
            return@Column
        }
        var inPlayBannerShown = false
        var outOfPlayBannerShown = false
        roles.forEachIndexed { idx, role ->
            if (showSectionHeaders && role.isInPlay && !inPlayBannerShown) {
                inPlayBannerShown = true
                ReviewRoleGroupLabel(text = "对局中角色 · $inPlayCount 个", inPlay = true)
            } else if (showSectionHeaders && !role.isInPlay && !outOfPlayBannerShown) {
                outOfPlayBannerShown = true
                if (idx > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.8.dp)
                            .background(UISeparator),
                    )
                }
                ReviewRoleGroupLabel(text = "对局外角色（未出场） · $outOfPlayCount 个", inPlay = false)
            } else if (idx > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.6.dp)
                        .background(UISeparator),
                )
            }
            val roleColor = role.team.accentColor(fallback = UIFriendBarItemMetaColor)
            val (statusLabel, statusBg, statusFg) = when {
                role.isInPlay -> Triple(
                    "对局中 · ${role.inGameSeats.joinToString("、") { "${it}号" }}",
                    UIFriendBarOnlineGreen.copy(alpha = 0.14f),
                    UIFriendBarOnlineGreen,
                )
                role.isDemonBluff && role.isDrunkDisguise -> Triple(
                    "对局外 · 恶魔伪装/酒鬼假身份",
                    UITableTokens.Gold.copy(alpha = 0.16f),
                    UITableTokens.Gold,
                )
                role.isDemonBluff -> Triple(
                    "对局外 · 恶魔伪装",
                    UITableTokens.Gold.copy(alpha = 0.16f),
                    UITableTokens.Gold,
                )
                role.isDrunkDisguise -> Triple(
                    "对局外 · 酒鬼假身份",
                    UITableTokens.Gold.copy(alpha = 0.16f),
                    UITableTokens.Gold,
                )
                else -> Triple(
                    "对局外",
                    UIFriendBarItemMetaColor.copy(alpha = 0.12f),
                    UIFriendBarItemMetaColor,
                )
            }
            Column(
                modifier = Modifier.alpha(if (role.isInPlay) 1f else 0.78f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = role.name,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = roleColor,
                    )
                    Text(
                        text = role.enName,
                        fontSize = 11.sp,
                        color = UIFriendBarItemMetaColor,
                    )
                    Text(
                        text = role.team.zhLabel(),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = roleColor,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(roleColor.copy(alpha = 0.13f))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                    Text(
                        text = statusLabel,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = statusFg,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(statusBg)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                    role.firstNightOrder?.let { order ->
                        Text(
                            text = "首夜 #$order",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UITableTokens.SelfBlue,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(UITableTokens.SelfBlue.copy(alpha = 0.12f))
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                    role.otherNightOrder?.let { order ->
                        Text(
                            text = "他夜 #$order",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UITableTokens.Teal,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(UITableTokens.Teal.copy(alpha = 0.12f))
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                }
                Text(
                    text = role.abilitySummary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = UIFriendBarItemSubtitleColor,
                )
            }
        }
    }
}

@Composable
private fun ReviewRoleGroupLabel(text: String, inPlay: Boolean) {
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        color = if (inPlay) UIFriendBarOnlineGreen else UIFriendBarItemMetaColor,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(
                if (inPlay) UIFriendBarOnlineGreen.copy(alpha = 0.10f)
                else UIFriendBarItemMetaColor.copy(alpha = 0.08f),
            )
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
private fun ClocktowerReviewSeatDialog(
    seat: UIClocktowerSeat,
    bubbles: List<UIClocktowerBubble>,
    onDismiss: () -> Unit,
) {
    val roleColor = seat.team.accentColor(fallback = UIFriendBarItemMetaColor)
    val roleTitle = if (seat.trueRoleLabel != seat.apparentRoleLabel && seat.apparentRoleLabel.isNotBlank()) {
        "${seat.trueRoleLabel}（自认：${seat.apparentRoleLabel}）"
    } else {
        seat.trueRoleLabel.ifBlank { seat.apparentRoleLabel }
    }
    val dialogBg = if (UIIsStarryTheme) Color(0xF2121638) else UIGlassSurfaceStrong
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .uiCard(
                    shape = RoundedCornerShape(UIRadiusCard),
                    color = dialogBg,
                    elevation = 16.dp,
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                UIAvatar(name = seat.name, avatarPath = seat.avatarPath, size = 42.dp, shape = CircleShape)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "${seat.seat} 号 ${seat.name}",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = UIFriendBarTitleColor,
                    )
                    Text(
                        text = buildString {
                            append(roleTitle)
                            append(if (seat.alive) " · 存活" else " · 已亡")
                            if (seat.modelLabel.isNotBlank()) append(" · ${seat.modelLabel.substringAfterLast('/')}")
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = roleColor,
                    )
                }
            }

            if (seat.roleAbilityLabel.isNotBlank()) {
                Text(
                    text = seat.roleAbilityLabel,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(UIFieldFill)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = UIFriendBarTitleColor,
                )
            }

            Text(
                text = "对局发言与行动记录（${bubbles.size} 条）",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = UIFriendBarTitleColor,
            )

            if (bubbles.isEmpty()) {
                Text(
                    text = "该玩家本局暂无发言或行动记录。",
                    fontSize = 12.sp,
                    color = UIFriendBarItemMetaColor,
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    bubbles.forEach { b ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(UIFieldFill)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = "第 ${b.day} 天 · ${b.scopeTag}",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = roleColor,
                            )
                            if (b.reasoning.isNotBlank()) {
                                ClocktowerReviewThought(
                                    reasoning = b.reasoning,
                                    stateKey = "dlg-${b.id}",
                                )
                            }
                            Text(
                                text = b.text,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = UIFriendBarTitleColor,
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(UIRadiusControl))
                    .background(UIFieldFill)
                    .clickable(onClick = onDismiss)
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "关闭", fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = UIFriendBarTitleColor)
            }
        }
    }
}

@Composable
private fun ClocktowerReviewThought(
    reasoning: String,
    stateKey: Any,
) {
    var expanded by rememberSaveable(stateKey) { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    val accent = UITableTokens.SelfBlue
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(accent.copy(alpha = 0.06f))
            .border(0.6.dp, accent.copy(alpha = 0.24f), shape)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "思考",
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(accent.copy(alpha = 0.12f))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = if (expanded) "隐藏" else "展开",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                color = if (expanded) UIFriendBarItemMetaColor else accent,
            )
        }
        if (expanded) {
            Text(
                text = reasoning,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = UIFriendBarItemSubtitleColor,
            )
        }
    }
}

private data class WhisperPairPalette(
    val accent: Color,
    val bgLight: Color,
    val bgDark: Color,
)

private val WHISPER_PAIR_PALETTES = listOf(
    WhisperPairPalette(accent = Color(0xFF2F5DA8), bgLight = Color(0xFFF0F5FF), bgDark = Color(0xFF172236)),
    WhisperPairPalette(accent = Color(0xFF1E7E6C), bgLight = Color(0xFFECF9F5), bgDark = Color(0xFF132622)),
    WhisperPairPalette(accent = Color(0xFF6C42B8), bgLight = Color(0xFFF4EFFF), bgDark = Color(0xFF201830)),
    WhisperPairPalette(accent = Color(0xFFB36219), bgLight = Color(0xFFFFF5EA), bgDark = Color(0xFF291E13)),
    WhisperPairPalette(accent = Color(0xFFB03A64), bgLight = Color(0xFFFFEFF5), bgDark = Color(0xFF29161E)),
    WhisperPairPalette(accent = Color(0xFF1F789B), bgLight = Color(0xFFECF8FC), bgDark = Color(0xFF13232B)),
)

@Composable
private fun WhisperReviewGroupCard(
    group: ClocktowerReviewFeedItem.WhisperGroup,
    seatByNum: Map<Int, UIClocktowerSeat>,
    onInspectSeat: (UIClocktowerSeat) -> Unit,
) {
    val palette = WHISPER_PAIR_PALETTES[group.pairIndex % WHISPER_PAIR_PALETTES.size]
    val dark = UIIsDarkTheme
    val cardShape = RoundedCornerShape(UIRadiusCard)
    val bgColor = if (dark) palette.bgDark else palette.bgLight
    val borderColor = palette.accent.copy(alpha = if (dark) 0.55f else 0.42f)
    val innerBg = if (dark) Color(0x38000000) else Color(0xCCFFFFFF)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(2.dp, cardShape, clip = false, UIShadowSoft, UIShadowSoft)
            .clip(cardShape)
            .background(bgColor)
            .border(1.2.dp, borderColor, cardShape)
            .padding(12.dp),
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
                    .background(palette.accent.copy(alpha = if (dark) 0.28f else 0.14f))
                    .border(0.7.dp, palette.accent.copy(alpha = 0.4f), RoundedCornerShape(50))
                    .padding(horizontal = 9.dp, vertical = 3.dp),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = palette.accent,
            )
            Text(
                text = "私聊密室 · ${group.messages.size} 条",
                fontSize = 10.5.sp,
                color = palette.accent.copy(alpha = 0.8f),
            )
        }

        group.messages.forEach { b ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(innerBg)
                    .border(0.6.dp, palette.accent.copy(alpha = 0.22f), RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                ReviewBubbleHeader(
                    b = b,
                    seatByNum = seatByNum,
                    onInspectSeat = onInspectSeat,
                    titleOverrideColor = palette.accent,
                    showScopeMeta = false,
                )
                if (b.reasoning.isNotBlank()) {
                    ClocktowerReviewThought(
                        reasoning = b.reasoning,
                        stateKey = b.id,
                    )
                }
                UIMarkdownText(
                    text = b.text,
                    baseSize = 13.sp,
                    baseLineHeight = 19.sp,
                    color = UIFriendBarTitleColor,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VoteReviewGroupCard(
    group: ClocktowerReviewFeedItem.VoteGroup,
    seatByNum: Map<Int, UIClocktowerSeat>,
    onInspectSeat: (UIClocktowerSeat) -> Unit,
) {
    val parsed = remember(group.votes) {
        group.votes.map { it to parseClocktowerVoteEntry(it) }
    }
    val yesCount = parsed.count { it.second.isYes }
    val abstainCount = parsed.size - yesCount
    val reqVotes = parsed.firstNotNullOfOrNull { it.second.requiredVotes }
    val reachedLine = reqVotes != null && yesCount >= reqVotes
    val accent = if (reachedLine) UIFriendBarRed else UITableTokens.Gold
    val reasoningVotes = parsed.filter { it.first.reasoning.isNotBlank() }
    var showThought by rememberSaveable(group.id) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .uiCard(shape = RoundedCornerShape(UIRadiusCard), elevation = 2.dp)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val lineSuffix = if (reachedLine) "（达${reqVotes}票线）" else reqVotes?.let { "（需${it}票）" }.orEmpty()
            Text(
                text = "处决投票 · $yesCount 赞成 / $abstainCount 弃权$lineSuffix",
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(accent.copy(alpha = 0.14f))
                    .border(0.7.dp, accent.copy(alpha = 0.36f), RoundedCornerShape(50))
                    .padding(horizontal = 9.dp, vertical = 3.dp),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = accent,
            )
            Text(
                text = "第 ${group.day} 天 · ${group.votes.size}人",
                fontSize = 10.5.sp,
                color = UIFriendBarItemMetaColor,
            )
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            parsed.forEach { (b, summary) ->
                val seat = b.seat?.let { seatByNum[it] }
                val seatTag = b.seat?.let { "${it}号" }.orEmpty()
                val name = seat?.name ?: b.speakerName.orEmpty().removePrefix(seatTag).trim()
                val voteFg = when {
                    summary.isGhost -> UITableTokens.PoisonPurple
                    summary.isYes -> UIFriendBarRed
                    else -> UIFriendBarItemMetaColor
                }
                val voteBg = voteFg.copy(alpha = if (summary.isYes) 0.14f else 0.08f)
                val badge = when {
                    summary.isYes && summary.isGhost -> "✓幽灵"
                    summary.isYes -> "✓赞"
                    else -> "弃"
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(voteBg)
                        .border(0.6.dp, voteFg.copy(alpha = if (summary.isYes) 0.38f else 0.22f), RoundedCornerShape(50))
                        .then(
                            if (seat != null) Modifier.clickable { onInspectSeat(seat) } else Modifier,
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "$seatTag $name".trim(),
                        fontSize = 11.sp,
                        fontWeight = if (summary.isYes) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (summary.isYes) UIFriendBarTitleColor else UIFriendBarItemSubtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = badge,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = voteFg,
                    )
                }
            }
        }

        if (reasoningVotes.isNotEmpty()) {
            val thoughtAccent = if (UIIsDarkTheme) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
            val thoughtCardBg = if (UIIsDarkTheme) Color(0x38000000) else Color(0xCCFFFFFF)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(UIFieldFill)
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showThought = !showThought },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "投票思考记录 (${reasoningVotes.size}条)",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = thoughtAccent,
                    )
                    Text(
                        text = if (showThought) "收起" else "展开",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (showThought) UIFriendBarItemMetaColor else thoughtAccent,
                    )
                }
                if (showThought) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        reasoningVotes.forEach { (b, summary) ->
                            val seat = b.seat?.let { seatByNum[it] }
                            val seatTag = b.seat?.let { "${it}号" }.orEmpty()
                            val displayName = seat?.name ?: b.speakerName.orEmpty().removePrefix(seatTag).trim()
                            val roleLabel = seat?.reviewRoleLabel()?.takeIf { it.isNotBlank() }
                            val roleAccent = seat?.team?.accentColor(fallback = thoughtAccent) ?: thoughtAccent
                            val voteFg = when {
                                summary.isGhost -> UITableTokens.PoisonPurple
                                summary.isYes -> UIFriendBarRed
                                else -> UIFriendBarItemMetaColor
                            }
                            val choiceLabel = when {
                                summary.isYes && summary.isGhost -> "✓幽灵赞成"
                                summary.isYes -> "✓赞成"
                                else -> "弃权"
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(thoughtCardBg)
                                    .border(0.6.dp, roleAccent.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
                                    .then(
                                        if (seat != null) Modifier.clickable { onInspectSeat(seat) } else Modifier,
                                    )
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (seatTag.isNotBlank()) {
                                        Text(
                                            text = seatTag,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = roleAccent,
                                        )
                                    }
                                    if (displayName.isNotBlank()) {
                                        Text(
                                            text = displayName,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = UIFriendBarTitleColor,
                                        )
                                    }
                                    if (roleLabel != null) {
                                        Text(
                                            text = roleLabel,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = roleAccent,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(roleAccent.copy(alpha = 0.12f))
                                                .padding(horizontal = 5.dp, vertical = 1.dp),
                                        )
                                    }
                                    Text(
                                        text = choiceLabel,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = voteFg,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(voteFg.copy(alpha = 0.12f))
                                            .padding(horizontal = 5.dp, vertical = 1.dp),
                                    )
                                }
                                Text(
                                    text = b.reasoning,
                                    fontSize = 11.5.sp,
                                    lineHeight = 17.sp,
                                    color = UIFriendBarItemSubtitleColor,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun UIClocktowerSeat.reviewRoleLabel(): String =
    if (trueRoleLabel != apparentRoleLabel && apparentRoleLabel.isNotBlank()) {
        "$trueRoleLabel(自认:$apparentRoleLabel)"
    } else {
        trueRoleLabel.ifBlank { apparentRoleLabel }
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewBubbleHeader(
    b: UIClocktowerBubble,
    seatByNum: Map<Int, UIClocktowerSeat>,
    onInspectSeat: (UIClocktowerSeat) -> Unit,
    titleOverrideColor: Color? = null,
    showScopeMeta: Boolean = true,
) {
    val speakerSeat = b.seat?.let { seatByNum[it] }
    val roleBadgeText = speakerSeat?.reviewRoleLabel()?.takeIf { it.isNotBlank() }
    val roleBadgeColor = speakerSeat?.team?.accentColor(fallback = UIFriendBarItemMetaColor)
        ?: UIFriendBarItemMetaColor
    val scopeColor = titleOverrideColor ?: when (b.kind) {
        UIClocktowerBubbleKind.WHISPER -> UITableTokens.SelfBlue
        UIClocktowerBubbleKind.SECRET -> UITableTokens.Teal
        UIClocktowerBubbleKind.NOMINATION, UIClocktowerBubbleKind.VOTE -> UITableTokens.VoteRed
        UIClocktowerBubbleKind.STORYTELLER -> UITableTokens.Gold
        UIClocktowerBubbleKind.SPEECH -> UIFriendBarTagTextBlue
    }

    if (b.seat == null) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "说书人",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = scopeColor,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(scopeColor.copy(alpha = 0.14f))
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            )
            if (showScopeMeta) {
                Text(
                    text = "第 ${b.day} 天 · ${b.scopeTag}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = scopeColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (b.tokenText.isNotBlank()) {
                Text(text = b.tokenText, fontSize = 10.sp, color = UIFriendBarItemMetaColor)
            }
        }
        return
    }

    val seatTag = "${b.seat}号"
    val speakerDisplayName = speakerSeat?.name
        ?: b.speakerName.orEmpty().removePrefix(seatTag).trim()
    val seatAccent = if (speakerSeat != null) roleBadgeColor else scopeColor

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (speakerSeat != null) {
            UIAvatar(
                name = speakerSeat.name,
                avatarPath = speakerSeat.avatarPath,
                size = 24.dp,
                shape = CircleShape,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .clip(CircleShape)
                    .clickable { onInspectSeat(speakerSeat) },
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = seatTag,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = seatAccent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(seatAccent.copy(alpha = 0.14f))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                    maxLines = 1,
                )
                if (speakerDisplayName.isNotEmpty()) {
                    Text(
                        text = speakerDisplayName,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = UIFriendBarTitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (roleBadgeText != null) {
                    Text(
                        text = roleBadgeText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = roleBadgeColor,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(roleBadgeColor.copy(alpha = 0.12f))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                        maxLines = 1,
                    )
                }
            }
            if (showScopeMeta || b.tokenText.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (showScopeMeta) {
                        Text(
                            text = "第 ${b.day} 天 · ${b.scopeTag}",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = scopeColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    if (b.tokenText.isNotBlank()) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = b.tokenText,
                            fontSize = 10.sp,
                            color = UIFriendBarItemMetaColor,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
