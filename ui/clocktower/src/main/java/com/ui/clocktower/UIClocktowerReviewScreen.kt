package com.ui.clocktower

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.clocktower.data.UIClocktowerReviewState
import com.ui.clocktower.data.UIClocktowerTeam
import com.ui.common.UIAvatar
import com.ui.common.pageInsetsBottom
import com.ui.common.pageInsetsTop
import com.ui.common.theme.UIAtelierBrass
import com.ui.common.theme.UIFriendBarItemMetaColor
import com.ui.common.theme.UIFriendBarItemSubtitleColor
import com.ui.common.theme.UIFriendBarOnlineGreen
import com.ui.common.theme.UIFriendBarRed
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGradientBackground
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UITopBar
import com.ui.common.theme.uiCard

@Composable
fun UIClocktowerReviewScreen(
    review: UIClocktowerReviewState,
    onBack: () -> Unit,
) {
    UIGradientBackground(modifier = Modifier.pageInsetsTop()) {
        Column(modifier = Modifier.fillMaxSize()) {
            UITopBar(title = "暗流涌动 · 魔典复盘", onBack = onBack)

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pageInsetsBottom(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "__summary__") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "${review.winnerLabel}（共历时 ${review.day} 天）",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = UIFriendBarTitleColor,
                        )
                        if (review.winReason.isNotBlank()) {
                            Text(text = review.winReason, fontSize = 13.sp, color = UIFriendBarItemSubtitleColor)
                        }
                        if (review.demonBluffsText.isNotBlank()) {
                            Text(text = review.demonBluffsText, fontSize = 12.5.sp, color = UIFriendBarRed)
                        }
                        Text(
                            text = "整局 Token 统计：${review.totalTokensText}",
                            fontSize = 12.sp,
                            color = UIFriendBarItemMetaColor,
                        )
                    }
                }

                item(key = "__grimoire_hdr__") {
                    Text(
                        text = "完整魔典揭晓",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = UIFriendBarTitleColor,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }

                items(review.seats, key = { "seat-${it.seat}" }) { seat ->
                    val roleColor = when (seat.team) {
                        UIClocktowerTeam.DEMON, UIClocktowerTeam.MINION -> UIFriendBarRed
                        UIClocktowerTeam.TOWNSFOLK -> UIFriendBarTagTextBlue
                        UIClocktowerTeam.OUTSIDER -> UIAtelierBrass
                        UIClocktowerTeam.UNKNOWN -> UIFriendBarItemMetaColor
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .uiCard(shape = RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        UIAvatar(name = seat.name, avatarPath = seat.avatarPath, size = 34.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${seat.seat} 号 ${seat.name}",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarTitleColor,
                            )
                            val detail = if (seat.trueRoleLabel != seat.apparentRoleLabel && seat.apparentRoleLabel.isNotBlank()) {
                                "${seat.trueRoleLabel}（以为自己是：${seat.apparentRoleLabel}）"
                            } else {
                                seat.trueRoleLabel
                            }
                            Text(text = detail, fontSize = 12.sp, color = roleColor)
                        }
                        Text(
                            text = if (seat.alive) "存活" else "已死亡",
                            fontSize = 11.5.sp,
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

                item(key = "__log_hdr__") {
                    Text(
                        text = "全视角对局全记录（含私聊、夜间密信与思维链）",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = UIFriendBarTitleColor,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }

                items(review.bubbles, key = { it.id }) { b ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .uiCard(shape = RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "第 ${b.day} 天 · ${b.scopeTag} · ${b.speakerName ?: "说书人"}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UIFriendBarTagTextBlue,
                        )
                        if (b.reasoning.isNotBlank()) {
                            Text(text = "思考：${b.reasoning}", fontSize = 11.sp, color = UIFriendBarItemMetaColor)
                        }
                        Text(text = b.text, fontSize = 13.sp, color = UIFriendBarTitleColor)
                    }
                }
            }
        }
    }
}
