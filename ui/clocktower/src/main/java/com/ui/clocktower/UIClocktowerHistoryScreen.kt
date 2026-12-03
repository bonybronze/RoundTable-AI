package com.ui.clocktower

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.clocktower.data.UIClocktowerRecord
import com.ui.common.pageInsetsBottom
import com.ui.common.pageInsetsTop
import com.ui.common.theme.UIActionBrush
import com.ui.common.theme.UIFriendBarCreateButtonText
import com.ui.common.theme.UIFriendBarItemMetaColor
import com.ui.common.theme.UIFriendBarItemSubtitleColor
import com.ui.common.theme.UIFriendBarOnlineGreen
import com.ui.common.theme.UIFriendBarRed
import com.ui.common.theme.UIFriendBarTagBgBlue
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGradientBackground
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.UITopBar
import com.ui.common.theme.uiCard

@Composable
fun UIClocktowerHistoryScreen(
    records: List<UIClocktowerRecord>,
    error: String?,
    onBack: () -> Unit,
    onNewGame: () -> Unit,
    onResume: (String) -> Unit,
    onOpenReview: (String) -> Unit,
    onDelete: (String) -> Unit,
    onClearFinished: () -> Unit,
    onDismissError: () -> Unit,
) {
    UIGradientBackground(modifier = Modifier.pageInsetsTop()) {
        Column(modifier = Modifier.fillMaxSize()) {
            UITopBar(
                title = "血染钟楼 · 暗流涌动",
                onBack = onBack,
                actions = {
                    if (records.any { it.finished }) {
                        Text(
                            text = "清已完结",
                            fontSize = 13.sp,
                            color = UIFriendBarItemMetaColor,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onClearFinished)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                },
            )

            if (!error.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(UIFriendBarRed.copy(alpha = 0.12f))
                        .clickable(onClick = onDismissError)
                        .padding(12.dp),
                ) {
                    Text(text = error, fontSize = 13.sp, color = UIFriendBarRed)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(UIRadiusControl))
                    .background(UIActionBrush)
                    .clickable(onClick = onNewGame)
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        tint = UIFriendBarCreateButtonText,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "新开《暗流涌动》对局",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = UIFriendBarCreateButtonText,
                    )
                }
            }

            if (records.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "暂无血染钟楼存档",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UIFriendBarTitleColor,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "5–12 名 AI 好友同桌，支持自由私聊、魔典推理、贞洁者/猎手事件与顺时针幽灵票",
                            fontSize = 13.sp,
                            color = UIFriendBarItemSubtitleColor,
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .pageInsetsBottom(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(records, key = { it.id }) { rec ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                                .clickable {
                                    if (rec.finished) onOpenReview(rec.id) else onResume(rec.id)
                                }
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${rec.playerCount} 人局 · 第 ${rec.day} 天（${rec.phaseLabel}）",
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = UIFriendBarTitleColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = rec.winnerLabel ?: "进行中",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (rec.finished) UIFriendBarOnlineGreen else UIFriendBarTagTextBlue,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            if (rec.finished) UIFriendBarOnlineGreen.copy(alpha = 0.12f)
                                            else UIFriendBarTagBgBlue,
                                        )
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${if (rec.withHuman) "含玩家参与" else "纯 AI 上帝观战"} · ${rec.updatedAtText}",
                                    fontSize = 12.sp,
                                    color = UIFriendBarItemMetaColor,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icon(
                                        imageVector = if (rec.finished) Icons.Filled.Visibility else Icons.Filled.PlayArrow,
                                        contentDescription = null,
                                        tint = UIFriendBarTagTextBlue,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clickable {
                                                if (rec.finished) onOpenReview(rec.id) else onResume(rec.id)
                                            },
                                    )
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "删除",
                                        tint = UIFriendBarItemMetaColor,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clickable { onDelete(rec.id) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
