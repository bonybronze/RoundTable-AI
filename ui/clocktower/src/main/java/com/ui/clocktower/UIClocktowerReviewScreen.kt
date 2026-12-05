package com.ui.clocktower

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.ui.clocktower.data.UIClocktowerBubbleKind
import com.ui.clocktower.data.UIClocktowerReviewState
import com.ui.clocktower.data.UIClocktowerSeat
import com.ui.clocktower.data.UIClocktowerTeam
import com.ui.common.UIAvatar
import com.ui.common.UIMarkdownText
import com.ui.common.pageInsetsBottom
import com.ui.common.pageInsetsTop
import com.ui.common.table.UITableTokens
import com.ui.common.theme.UIFieldFill
import com.ui.common.theme.UIFriendBarItemMetaColor
import com.ui.common.theme.UIFriendBarItemSubtitleColor
import com.ui.common.theme.UIFriendBarOnlineGreen
import com.ui.common.theme.UIFriendBarRed
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGlassStroke
import com.ui.common.theme.UIGradientBackground
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UISeparator
import com.ui.common.theme.UITopBar
import com.ui.common.theme.UIUnderlineTabItem
import com.ui.common.theme.UIUnderlineTabs
import com.ui.common.theme.uiCard

private val EvilBanner = listOf(Color(0xFF17100E), Color(0xFF5A1D19))
private val GoodBanner = listOf(Color(0xFF171412), Color(0xFF283E66))

@Composable
fun UIClocktowerReviewScreen(
    review: UIClocktowerReviewState,
    onBack: () -> Unit,
) {
    var reviewTab by rememberSaveable { mutableIntStateOf(0) }
    var scopeFilter by rememberSaveable { mutableIntStateOf(0) }
    var filterSeat by rememberSaveable { mutableStateOf<Int?>(null) }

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
                        Text(
                            text = "魔典底牌揭晓",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UIFriendBarTitleColor,
                            modifier = Modifier.padding(top = 4.dp),
                        )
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
                                ReviewSeatRow(seat = seat)
                            }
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

                    items(filteredBubbles, key = { it.id }) { b ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .uiCard(shape = RoundedCornerShape(UIRadiusCard), elevation = 2.dp)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "第 ${b.day} 天 · ${b.scopeTag} · ${b.speakerName ?: "说书人"}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = when (b.kind) {
                                        UIClocktowerBubbleKind.WHISPER -> UITableTokens.SelfBlue
                                        UIClocktowerBubbleKind.SECRET -> UITableTokens.Teal
                                        UIClocktowerBubbleKind.NOMINATION, UIClocktowerBubbleKind.VOTE -> UITableTokens.VoteRed
                                        UIClocktowerBubbleKind.STORYTELLER -> UITableTokens.Gold
                                        UIClocktowerBubbleKind.SPEECH -> UIFriendBarTagTextBlue
                                    },
                                )
                                if (b.tokenText.isNotBlank()) {
                                    Text(text = b.tokenText, fontSize = 10.sp, color = UIFriendBarItemMetaColor)
                                }
                            }
                            if (b.reasoning.isNotBlank()) {
                                Text(
                                    text = "思考：${b.reasoning}",
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                    color = UIFriendBarItemMetaColor,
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

                item {
                    Spacer(modifier = Modifier.height(4.dp).pageInsetsBottom())
                }
            }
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
private fun ReviewSeatRow(seat: UIClocktowerSeat) {
    val roleColor = when (seat.team) {
        UIClocktowerTeam.DEMON, UIClocktowerTeam.MINION -> UIFriendBarRed
        UIClocktowerTeam.TOWNSFOLK -> UITableTokens.SelfBlue
        UIClocktowerTeam.OUTSIDER -> UITableTokens.Gold
        UIClocktowerTeam.UNKNOWN -> UIFriendBarItemMetaColor
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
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
        color = if (selected) Color.White else UIFriendBarItemSubtitleColor,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) UIFriendBarTitleColor else UIFieldFill)
            .border(
                width = 0.7.dp,
                color = if (selected) Color.Transparent else UIGlassStroke,
                shape = RoundedCornerShape(50),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 5.dp),
    )
}
