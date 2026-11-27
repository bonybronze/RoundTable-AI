package com.ui.undercover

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.common.pageInsetsBottom
import com.ui.common.pageInsetsTop
import com.ui.common.theme.UIActionBrush
import com.ui.common.theme.UIDialogButtons
import com.ui.common.theme.UIFloatingBottomBarHeight
import com.ui.common.theme.UIFriendBarCreateButtonText
import com.ui.common.theme.UIFriendBarItemMetaColor
import com.ui.common.theme.UIFriendBarItemSubtitleColor
import com.ui.common.theme.UIFriendBarOnlineGreen
import com.ui.common.theme.UIFriendBarRed
import com.ui.common.theme.UIFriendBarSubtitleColor
import com.ui.common.theme.UIFriendBarTagBgBlue
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGlassStroke
import com.ui.common.theme.UIGlassSurfaceStrong
import com.ui.common.theme.UIGradientBackground
import com.ui.common.theme.UIHomeHeaderBar
import com.ui.common.theme.UIIosDialog
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.UITopBar
import com.ui.common.theme.uiCard
import com.ui.undercover.data.UIUndercoverRecord

@Composable
fun UIUndercoverHistoryScreen(
    records: List<UIUndercoverRecord>,
    resumingId: String?,
    error: String?,
    onClearError: () -> Unit,
    onResume: (String) -> Unit,
    onOpenRecord: (String) -> Unit,
    onDelete: (String) -> Unit,
    onClearFinished: () -> Unit,
    onNewGame: () -> Unit,
    onBack: () -> Unit,
    embeddedInHome: Boolean = false,
    hideTopBar: Boolean = false,
    userAvatarPath: String? = null,
    onPickUserAvatar: () -> Unit = {},
) {
    val unfinished = remember(records) { records.filter { !it.finished } }
    val finished = remember(records) { records.filter { it.finished } }
    var pendingDelete by remember { mutableStateOf<UIUndercoverRecord?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    val content: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxSize()) {
            if (!hideTopBar) {
                if (embeddedInHome) {
                    UIHomeHeaderBar(
                        title = "谁是卧底",
                        userAvatarPath = userAvatarPath,
                        onAvatarClick = onPickUserAvatar,
                    )
                } else {
                    UITopBar(title = "谁是卧底", onBack = onBack)
                }
            }

            if (error != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(UIRadiusControl))
                        .background(UIFriendBarRed.copy(alpha = 0.12f))
                        .border(1.dp, UIFriendBarRed.copy(alpha = 0.3f), RoundedCornerShape(UIRadiusControl))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = error,
                        modifier = Modifier.weight(1f),
                        fontSize = 13.sp,
                        color = UIFriendBarRed,
                    )
                    Text(
                        text = "知道了",
                        modifier = Modifier
                            .clickable(onClick = onClearError)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = UIFriendBarRed,
                    )
                }
            }

            if (records.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(bottom = if (embeddedInHome) UIFloatingBottomBarHeight else 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                            .padding(horizontal = 22.dp, vertical = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "一词之差，真假难辨",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = UIFriendBarTitleColor,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "支持 4–12 人亲身参与或纯 AI 观战，随机起始发言位与白板爆词反杀。",
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp,
                            color = UIFriendBarSubtitleColor,
                        )
                        Spacer(Modifier.height(18.dp))
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(UIActionBrush)
                                .clickable(onClick = onNewGame)
                                .padding(horizontal = 22.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "新开谁是卧底",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 12.dp,
                        bottom = if (embeddedInHome) UIFloatingBottomBarHeight else 16.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (unfinished.isNotEmpty()) {
                        item(key = "uc-unfinished-head") {
                            SectionTitle("进行中", action = null)
                        }
                        items(unfinished, key = { it.id }) { rec ->
                            UndercoverRecordCard(
                                record = rec,
                                resuming = rec.id == resumingId,
                                onPrimary = { onResume(rec.id) },
                                onDelete = { pendingDelete = rec },
                            )
                        }
                    }

                    if (finished.isNotEmpty()) {
                        item(key = "uc-finished-head") {
                            SectionTitle(
                                title = "已结束",
                                action = "清空".takeIf { finished.size >= 3 },
                                onAction = { confirmClear = true },
                                modifier = Modifier.padding(top = if (unfinished.isEmpty()) 0.dp else 8.dp)
                            )
                        }
                        items(finished, key = { it.id }) { rec ->
                            UndercoverRecordCard(
                                record = rec,
                                resuming = false,
                                onPrimary = { onOpenRecord(rec.id) },
                                onDelete = { pendingDelete = rec },
                            )
                        }
                    }
                }
            }

            if (!embeddedInHome) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(UIGlassSurfaceStrong)
                        .border(0.5.dp, UIGlassStroke)
                        .pageInsetsBottom()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(UIActionBrush)
                            .clickable(onClick = onNewGame)
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "新开谁是卧底",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                    }
                }
            }
        }
    }

    if (hideTopBar) {
        content()
    } else {
        UIGradientBackground(modifier = Modifier.pageInsetsTop()) {
            content()
        }
    }

    pendingDelete?.let { target ->
        UIIosDialog(
            title = if (target.finished) "删除这条对局记录？" else "放弃这一局？",
            subtitle = if (target.finished) "删除后无法恢复复盘记录。" else "当前对局进度将被删除，无法继续游玩。",
            onDismiss = { pendingDelete = null },
            actions = {
                UIDialogButtons(
                    confirmText = if (target.finished) "删除" else "放弃",
                    confirmColor = UIFriendBarRed,
                    onCancel = { pendingDelete = null },
                    onConfirm = {
                        pendingDelete = null
                        onDelete(target.id)
                    }
                )
            }
        )
    }

    if (confirmClear) {
        UIIosDialog(
            title = "清空已结束对局？",
            subtitle = "将删除全部 ${finished.size} 条已结束的谁是卧底记录，进行中的对局会保留。",
            onDismiss = { confirmClear = false },
            actions = {
                UIDialogButtons(
                    confirmText = "清空",
                    confirmColor = UIFriendBarRed,
                    onCancel = { confirmClear = false },
                    onConfirm = {
                        confirmClear = false
                        onClearFinished()
                    }
                )
            }
        )
    }
}

@Composable
private fun SectionTitle(
    title: String,
    action: String?,
    onAction: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = UIFriendBarItemMetaColor,
        )
        if (action != null) {
            Text(
                text = action,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                fontSize = 12.5.sp,
                color = UIFriendBarTagTextBlue,
            )
        }
    }
}

@Composable
private fun UndercoverRecordCard(
    record: UIUndercoverRecord,
    resuming: Boolean,
    onPrimary: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .uiCard(shape = RoundedCornerShape(UIRadiusCard))
            .clickable(enabled = !resuming, onClick = onPrimary)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (record.finished) (record.winnerLabel ?: "已结束") else "第 ${record.round} 轮 · ${record.phaseLabel}",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = UIFriendBarTitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(UIFriendBarTagBgBlue)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (record.withHuman) "${record.playerCount}人 · 参战" else "${record.playerCount}人 · 观战",
                        fontSize = 11.sp,
                        color = UIFriendBarCreateButtonText,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = buildString {
                    if (!record.wordPairLabel.isNullOrBlank()) {
                        append(record.wordPairLabel).append(" · ")
                    }
                    append(record.updatedAtText)
                },
                fontSize = 12.5.sp,
                color = UIFriendBarItemSubtitleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(if (record.finished) UIGlassSurfaceStrong else UIFriendBarOnlineGreen.copy(alpha = 0.14f))
                .border(1.dp, UIGlassStroke, RoundedCornerShape(10.dp))
                .clickable(enabled = !resuming, onClick = onPrimary)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            if (resuming) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = UIFriendBarOnlineGreen,
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (record.finished) Icons.Filled.Visibility else Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = if (record.finished) UIFriendBarTitleColor else UIFriendBarOnlineGreen,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = if (record.finished) "复盘" else "继续",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (record.finished) UIFriendBarTitleColor else UIFriendBarOnlineGreen,
                    )
                }
            }
        }
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onDelete),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.DeleteOutline,
                contentDescription = "删除",
                tint = UIFriendBarItemMetaColor,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
