package com.ui.clocktower

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.clocktower.data.UIClocktowerRecord
import com.ui.common.pageInsetsBottom
import com.ui.common.pageInsetsTop
import com.ui.common.table.UITableTokens
import com.ui.common.theme.UIActionBrush
import com.ui.common.theme.UIBlobBlue
import com.ui.common.theme.UIDialogButtons
import com.ui.common.theme.UIFriendBarItemMetaColor
import com.ui.common.theme.UIFriendBarItemSubtitleColor
import com.ui.common.theme.UIFriendBarRed
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGradientBackground
import com.ui.common.theme.UIHeroBrush
import com.ui.common.theme.UIIosDialog
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.UISeparator
import com.ui.common.theme.UITopBar
import com.ui.common.theme.UIWerewolfHeroBrush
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
    val unfinished = remember(records) { records.filter { !it.finished } }
    val finished = remember(records) { records.filter { it.finished } }
    var pendingDelete by remember { mutableStateOf<UIClocktowerRecord?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    UIGradientBackground(modifier = Modifier.pageInsetsTop()) {
        Column(modifier = Modifier.fillMaxSize()) {
            UITopBar(title = "血染钟楼", subtitle = "暗流涌动 / 黯月初升 / 梦陨春宵", onBack = onBack) {
                if (records.isNotEmpty()) {
                    Text(
                        text = "${records.size} 局",
                        modifier = Modifier.padding(end = 12.dp),
                        fontSize = 13.sp,
                        color = UIFriendBarItemSubtitleColor,
                    )
                }
            }

            if (!error.isNullOrBlank()) {
                ClocktowerNoticeStrip(
                    text = error,
                    tint = UIFriendBarRed,
                    onDismiss = onDismissError,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            if (records.isEmpty()) {
                ClocktowerEmptyState(modifier = Modifier.weight(1f))
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (unfinished.isNotEmpty()) {
                        item(key = "unfinished-hdr") {
                            ClocktowerSectionHeader(title = "进行中")
                        }
                        items(unfinished, key = { it.id }) { rec ->
                            ClocktowerResumeCard(
                                record = rec,
                                onResume = { onResume(rec.id) },
                                onDiscard = { pendingDelete = rec },
                            )
                        }
                    }

                    if (finished.isNotEmpty()) {
                        item(key = "finished-hdr") {
                            ClocktowerSectionHeader(
                                modifier = Modifier.padding(top = if (unfinished.isEmpty()) 0.dp else 8.dp),
                                title = "已结束",
                                action = "清空".takeIf { finished.size >= 2 },
                                onAction = { confirmClear = true },
                            )
                        }
                        item(key = "finished-card") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                                    .padding(vertical = 4.dp),
                            ) {
                                finished.forEachIndexed { index, rec ->
                                    if (index > 0) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp)
                                                .height(0.6.dp)
                                                .background(UISeparator),
                                        )
                                    }
                                    ClocktowerFinishedRow(
                                        record = rec,
                                        onOpen = { onOpenReview(rec.id) },
                                        onDelete = { pendingDelete = rec },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            ClocktowerNewGameBar(onClick = onNewGame)
        }
    }

    pendingDelete?.let { rec ->
        UIIosDialog(
            title = if (rec.finished) "删除这条战报？" else "放弃这一局？",
            subtitle = "第 ${rec.day} 天 · ${rec.phaseLabel}（${rec.playerCount} 人）。删除后记录无法恢复。",
            onDismiss = { pendingDelete = null },
            actions = {
                UIDialogButtons(
                    confirmText = "确认删除",
                    confirmColor = UIFriendBarRed,
                    cancelText = "留着",
                    onConfirm = {
                        onDelete(rec.id)
                        pendingDelete = null
                    },
                    onCancel = { pendingDelete = null },
                )
            },
        )
    }

    if (confirmClear) {
        UIIosDialog(
            title = "清空已结束记录？",
            subtitle = "将删除 ${finished.size} 条历史战报，进行中的对局不受影响。",
            onDismiss = { confirmClear = false },
            actions = {
                UIDialogButtons(
                    confirmText = "全部清空",
                    confirmColor = UIFriendBarRed,
                    cancelText = "取消",
                    onConfirm = {
                        onClearFinished()
                        confirmClear = false
                    },
                    onCancel = { confirmClear = false },
                )
            },
        )
    }
}

@Composable
private fun ClocktowerNoticeStrip(
    text: String,
    tint: Color,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UIRadiusControl))
            .background(tint.copy(alpha = 0.08f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            fontSize = 12.sp,
            color = tint,
        )
        Text(
            text = "知道了",
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onDismiss)
                .padding(horizontal = 8.dp, vertical = 2.dp),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = tint,
        )
    }
}

@Composable
private fun ClocktowerSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = UIFriendBarTitleColor,
        )
        if (action != null) {
            Text(
                text = action,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = UIFriendBarItemSubtitleColor,
            )
        }
    }
}

@Composable
private fun ClocktowerResumeCard(
    record: UIClocktowerRecord,
    onResume: () -> Unit,
    onDiscard: () -> Unit,
) {
    val cardShape = RoundedCornerShape(UIRadiusCard)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 16.dp,
                shape = cardShape,
                clip = false,
                ambientColor = UIBlobBlue,
                spotColor = UIBlobBlue,
            )
            .clip(cardShape)
            .background(UIWerewolfHeroBrush)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x35E5B869), Color.Transparent),
                        center = Offset(size.width * 0.90f, size.height * 0.14f),
                        radius = size.width * 0.45f,
                    ),
                    radius = size.width * 0.45f,
                    center = Offset(size.width * 0.90f, size.height * 0.14f),
                )
            }
            .border(1.dp, Color(0x4AE5B869), cardShape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text(
                        text = "进行中",
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0x2EFFFFFF))
                            .padding(horizontal = 7.dp, vertical = 1.5.dp),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                    Text(
                        text = "第 ${record.day} 天 · ${record.phaseLabel}",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val modeTag = if (record.withHuman) "含玩家参与" else "上帝观战"
                Text(
                    text = "${record.playerCount} 人局 · $modeTag · ${record.updatedAtText}",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.80f),
                )
            }
            IconButton(onClick = onDiscard, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = "放弃这一局",
                    tint = Color.White.copy(alpha = 0.82f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White)
                    .clickable(onClick = onResume)
                    .padding(horizontal = 18.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "接着打",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF171411),
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x18FFFFFF))
                    .border(0.9.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(50))
                    .clickable(onClick = onDiscard)
                    .padding(horizontal = 18.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "放弃这一局",
                    fontSize = 13.sp,
                    color = Color.White.copy(alpha = 0.92f),
                )
            }
        }
    }
}

@Composable
private fun ClocktowerFinishedRow(
    record: UIClocktowerRecord,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    val winner = record.winnerLabel ?: "已结束"
    val winnerTint = when {
        winner.contains("邪") || winner.contains("恶魔") -> UITableTokens.FateRed
        winner.contains("善") -> UITableTokens.SelfBlue
        else -> UIFriendBarItemMetaColor
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Text(
                    text = winner,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(winnerTint.copy(alpha = 0.12f))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = winnerTint,
                )
                Text(
                    text = "${record.playerCount} 人局 · 第 ${record.day} 天",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = UIFriendBarTitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val modeTag = if (record.withHuman) "含玩家" else "纯 AI 观战"
            Text(
                text = "$modeTag · ${record.updatedAtText}",
                fontSize = 12.sp,
                color = UIFriendBarItemSubtitleColor,
            )
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
            Icon(
                imageVector = Icons.Filled.DeleteOutline,
                contentDescription = "删除记录",
                tint = UIFriendBarItemMetaColor,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = "复盘",
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(UIFriendBarTagTextBlue.copy(alpha = 0.10f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = UIFriendBarTagTextBlue,
        )
    }
}

@Composable
private fun ClocktowerEmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .shadow(
                    elevation = 14.dp,
                    shape = CircleShape,
                    clip = false,
                    ambientColor = UIBlobBlue,
                    spotColor = UIBlobBlue,
                )
                .clip(CircleShape)
                .background(UIHeroBrush),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(44.dp)) {
                val center = Offset(size.width * 0.48f, size.height * 0.52f)
                val r = size.minDimension * 0.34f
                val disc = Path().apply { addOval(Rect(center, r)) }
                val bite = Path().apply {
                    addOval(Rect(Offset(center.x + r * 0.52f, center.y - r * 0.42f), r * 0.92f))
                }
                disc.op(disc, bite, PathOperation.Difference)
                drawPath(disc, Color(0xFFE5B869))
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = "还没有血染钟楼对局",
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = UIFriendBarTitleColor,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "多剧本 5–12 人 AI 推理剧场 · 私聊与魔典博弈",
            fontSize = 13.sp,
            color = UIFriendBarItemSubtitleColor,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ClocktowerNewGameBar(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .uiCard(shape = RoundedCornerShape(UIRadiusCard), elevation = 12.dp)
            .pageInsetsBottom()
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .shadow(
                    elevation = 10.dp,
                    shape = RoundedCornerShape(UIRadiusControl),
                    clip = false,
                    ambientColor = UIBlobBlue,
                    spotColor = UIBlobBlue,
                )
                .clip(RoundedCornerShape(UIRadiusControl))
                .background(UIActionBrush)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "新开一局 · 选择剧本",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
        }
    }
}
