package com.ui.undercover

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.common.UIAvatar
import com.ui.common.pageInsetsBottom
import com.ui.common.pageInsetsTop
import com.ui.common.theme.UIActionBrush
import com.ui.common.theme.UIAtelierBrass
import com.ui.common.theme.UIFriendBarItemMetaColor
import com.ui.common.theme.UIFriendBarItemSubtitleColor
import com.ui.common.theme.UIFriendBarOnlineGreen
import com.ui.common.theme.UIFriendBarRed
import com.ui.common.theme.UIFriendBarSubtitleColor
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGradientBackground
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UITopBar
import com.ui.common.theme.uiCard
import com.ui.undercover.data.UIUndercoverReviewState
import com.ui.undercover.data.UIUndercoverRoleKind

@Composable
fun UIUndercoverReviewScreen(
    review: UIUndercoverReviewState,
    onBack: () -> Unit,
) {
    UIGradientBackground(modifier = Modifier.pageInsetsTop()) {
        Column(modifier = Modifier.fillMaxSize()) {
            UITopBar(title = "谁是卧底 · 对局复盘", onBack = onBack)

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pageInsetsBottom(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "review-hero") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(UIRadiusCard))
                            .background(UIActionBrush)
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = review.winnerLabel,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        Text(
                            text = "${review.playerCount}人局 · ${review.roundsPlayed} 轮 · ${review.categoryLabel}",
                            fontSize = 12.5.sp,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            WordRevealPill("平民词", review.civilianWord, Modifier.weight(1f))
                            WordRevealPill("卧底词", review.undercoverWord, Modifier.weight(1f))
                        }
                        if (review.tokenSummary.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = review.tokenSummary,
                                fontSize = 11.5.sp,
                                color = Color.White.copy(alpha = 0.82f),
                            )
                        }
                    }
                }

                item(key = "review-seats-title") {
                    Text(
                        text = "全员底牌揭晓",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = UIFriendBarTitleColor,
                    )
                }

                items(review.seats, key = { "seat-${it.seat}" }) { seat ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .uiCard(shape = RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        UIAvatar(name = seat.name, avatarPath = seat.avatarPath, size = 36.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${seat.seat}号 ${seat.name}" + if (seat.isHuman) " (我)" else "",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarTitleColor,
                            )
                            Text(
                                text = buildString {
                                    append("底牌：").append(seat.word?.ifBlank { "白板（无词）" } ?: "无")
                                    seat.eliminatedRound?.let { append(" · 第${it}轮出局") }
                                        ?: append(" · 存活到最后")
                                },
                                fontSize = 12.sp,
                                color = UIFriendBarItemSubtitleColor,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    when (seat.roleKind) {
                                        UIUndercoverRoleKind.UNDERCOVER -> UIFriendBarRed.copy(alpha = 0.14f)
                                        UIUndercoverRoleKind.WHITEBOARD -> UIAtelierBrass.copy(alpha = 0.16f)
                                        else -> UIFriendBarOnlineGreen.copy(alpha = 0.14f)
                                    }
                                )
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = seat.roleLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = when (seat.roleKind) {
                                    UIUndercoverRoleKind.UNDERCOVER -> UIFriendBarRed
                                    UIUndercoverRoleKind.WHITEBOARD -> UIAtelierBrass
                                    else -> UIFriendBarOnlineGreen
                                },
                            )
                        }
                    }
                }

                if (review.audits.isNotEmpty()) {
                    item(key = "review-audits-title") {
                        Text(
                            text = "每轮投票审计",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = UIFriendBarTitleColor,
                        )
                    }
                    items(review.audits.size, key = { "audit-$it" }) { idx ->
                        val audit = review.audits[idx]
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .uiCard(shape = RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (audit.isPk) "第 ${audit.round} 轮（平票 PK）" else "第 ${audit.round} 轮",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarTagTextBlue,
                            )
                            Text(text = audit.summary, fontSize = 13.5.sp, color = UIFriendBarTitleColor)
                            if (audit.talliesText.isNotBlank()) {
                                Text(text = "票数分布：${audit.talliesText}", fontSize = 12.sp, color = UIFriendBarSubtitleColor)
                            }
                        }
                    }
                }

                item(key = "review-transcript-title") {
                    Text(
                        text = "完整发言与推理实录（${review.bubbles.size} 条）",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = UIFriendBarTitleColor,
                    )
                }

                items(review.bubbles, key = { it.id }) { bubble ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .uiCard(shape = RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = if (bubble.seat != null) {
                                "第${bubble.round}轮 · ${bubble.seat}号 ${bubble.speakerName.orEmpty()}"
                            } else {
                                "第${bubble.round}轮 · 裁判"
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UIFriendBarItemMetaColor,
                        )
                        Text(text = bubble.text, fontSize = 13.5.sp, lineHeight = 19.sp, color = UIFriendBarTitleColor)
                    }
                }
            }
        }
    }
}

@Composable
private fun WordRevealPill(title: String, word: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.16f))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(text = title, fontSize = 11.sp, color = Color.White.copy(alpha = 0.8f))
        Text(text = word, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
    }
}
