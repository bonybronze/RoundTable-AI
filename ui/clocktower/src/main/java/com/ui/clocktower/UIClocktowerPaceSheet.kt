package com.ui.clocktower

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.clocktower.data.UIClocktowerPace
import com.ui.clocktower.data.UIClocktowerSeatPace
import com.ui.clocktower.data.UIClocktowerSwapCandidate
import com.ui.clocktower.data.UIClocktowerTurnLimit
import com.ui.common.UIAvatar
import com.ui.common.data.getRandomColor
import com.ui.common.theme.AtelierDialogHeader
import com.ui.common.theme.UIAtelierSand
import com.ui.common.theme.UIDialogButtons
import com.ui.common.theme.UIFieldFill
import com.ui.common.theme.UIFriendBarItemMetaColor
import com.ui.common.theme.UIFriendBarItemSubtitleColor
import com.ui.common.theme.UIFriendBarOnlineGreen
import com.ui.common.theme.UIFriendBarRed
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGlassStroke
import com.ui.common.theme.UIGlassSurfaceStrong
import com.ui.common.theme.UIGradientMid
import com.ui.common.theme.UIIosDialog
import com.ui.common.theme.UIIsDarkTheme
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.UIRadiusSheet
import com.ui.common.theme.UISeparator
import com.ui.common.theme.UIUnderlineTabItem
import com.ui.common.theme.UIUnderlineTabs

/**
 * 血染钟楼对局设置面板（覆盖在牌桌上，修改即时生效）：
 * - 常规：朗读发言开关、思考气泡开关、单步思考时限四档切换；
 * - 座位：每个座位的耗时/超时账本、深度思考开关、单座思考气泡覆盖、局中热换人。
 */
@Composable
fun UIClocktowerPaceSheet(
    pace: UIClocktowerPace,
    onLimitChange: (UIClocktowerTurnLimit) -> Unit,
    onToggleThinking: (Int, Boolean) -> Unit,
    speechOn: Boolean,
    speechReady: Boolean,
    onSpeechChange: (Boolean) -> Unit,
    bubbleOn: Boolean,
    bubbleToggleEnabled: Boolean,
    onBubbleChange: (Boolean) -> Unit,
    onSeatBubbleChange: (Int, Boolean) -> Unit,
    onRequestSwapSeat: ((Int) -> Unit)? = null,
    initialTab: Int = 0,
    onDismiss: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(onClick = onDismiss),
    ) {
        val sheetShape = RoundedCornerShape(topStart = UIRadiusSheet, topEnd = UIRadiusSheet)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .clip(sheetShape)
                .background(UIGradientMid)
                .border(width = 1.dp, color = UIGlassStroke, shape = sheetShape)
                .verticalScroll(rememberScrollState())
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(bottom = 10.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(if (UIIsDarkTheme) Color(0x38F5E8D8) else Color(0x2E241C14)),
            )

            var tabIndex by rememberSaveable(initialTab) { mutableIntStateOf(initialTab) }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    AtelierDialogHeader(
                        title = "对局设置",
                        subtitle = when {
                            pace.running -> "修改即时生效"
                            !pace.finished -> "对局因异常暂停，可换人后自动继续"
                            else -> "对局已结束"
                        },
                    )
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(UIAtelierSand)
                        .border(0.8.dp, UIGlassStroke, RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "完成",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = UIFriendBarTitleColor,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            UIUnderlineTabs(
                tabs = listOf(
                    UIUnderlineTabItem("0", "常规"),
                    UIUnderlineTabItem("1", "座位", count = pace.seats.size),
                ),
                selectedKey = tabIndex.toString(),
                onSelect = { tabIndex = it.toIntOrNull() ?: 0 },
                horizontalSpacing = 22.dp,
            )
            Spacer(Modifier.height(12.dp))

            if (tabIndex == 0) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(UIGlassSurfaceStrong)
                        .border(0.7.dp, UIGlassStroke, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "朗读发言",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarTitleColor,
                            )
                            Text(
                                text = if (speechReady) "仅朗读公开广场发言与说书人公告" else "语音引擎未就绪，打开将重试",
                                fontSize = 11.5.sp,
                                color = UIFriendBarItemSubtitleColor,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Switch(
                            checked = speechOn,
                            onCheckedChange = onSpeechChange,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = UIFriendBarTagTextBlue,
                            ),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp)
                            .height(0.6.dp)
                            .background(UISeparator),
                    )

                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "思考气泡",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarTitleColor,
                            )
                            Text(
                                text = if (bubbleToggleEnabled) {
                                    "显示 AI 内心推理（长按气泡可单座隐藏）"
                                } else {
                                    "观战或已结束对局默认展示全部思考气泡"
                                },
                                fontSize = 11.5.sp,
                                color = UIFriendBarItemSubtitleColor,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Switch(
                            checked = bubbleOn,
                            onCheckedChange = onBubbleChange,
                            enabled = bubbleToggleEnabled,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = UIFriendBarOnlineGreen,
                            ),
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(UIGlassSurfaceStrong)
                        .border(0.7.dp, UIGlassStroke, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "思考时限",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UIFriendBarTitleColor,
                        )
                        Spacer(Modifier.width(8.dp))
                        if (pace.totalTimeouts > 0) {
                            Text(
                                text = "超时 ${pace.totalTimeouts} 次",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = UIFriendBarRed,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(UIFriendBarRed.copy(alpha = 0.10f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(9.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        UIClocktowerTurnLimit.entries.forEach { limit ->
                            ClocktowerLimitChip(
                                limit = limit,
                                selected = limit == pace.limit,
                                enabled = !pace.finished,
                                modifier = Modifier.weight(1f),
                                onClick = { onLimitChange(limit) },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = pace.limit.consequence,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = UIFriendBarItemSubtitleColor,
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    pace.seats.forEach { seat ->
                        ClocktowerSeatPaceRow(
                            seat = seat,
                            enabled = !pace.finished,
                            onToggle = { on -> onToggleThinking(seat.seat, on) },
                            onSeatBubble = { on -> onSeatBubbleChange(seat.seat, on) },
                            onSwap = if (!pace.finished && !seat.isHuman && onRequestSwapSeat != null) {
                                { onRequestSwapSeat(seat.seat) }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ClocktowerLimitChip(
    limit: UIClocktowerTurnLimit,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(UIRadiusControl))
            .background(if (selected) UIFriendBarTagTextBlue.copy(alpha = 0.14f) else UIFieldFill)
            .border(
                width = if (selected) 1.2.dp else 1.dp,
                color = if (selected) UIFriendBarTagTextBlue else UIGlassStroke,
                shape = RoundedCornerShape(UIRadiusControl),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = limit.label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) UIFriendBarTagTextBlue else UIFriendBarTitleColor,
        )
        Text(
            text = limit.hint,
            fontSize = 9.5.sp,
            lineHeight = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = UIFriendBarItemSubtitleColor,
        )
    }
}

@Composable
private fun ClocktowerSeatPaceRow(
    seat: UIClocktowerSeatPace,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onSeatBubble: (Boolean) -> Unit,
    onSwap: (() -> Unit)? = null,
) {
    val seatColor = getRandomColor(seat.name.ifBlank { "?" })
    val dim = if (seat.eliminated) 0.55f else 1f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(UIGlassSurfaceStrong)
            .border(0.8.dp, seatColor.copy(alpha = 0.24f * dim), RoundedCornerShape(14.dp))
            .padding(start = 10.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(width = 3.dp, height = 34.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(seatColor.copy(alpha = dim))
                .alpha(dim),
        )
        Spacer(Modifier.width(9.dp))

        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(seatColor.copy(alpha = dim))
                .alpha(dim),
            contentAlignment = Alignment.Center,
        ) {
            UIAvatar(
                name = seat.name,
                avatarPath = seat.avatarPath,
                size = 30.dp,
                shape = CircleShape,
                fallbackColor = seatColor,
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = seat.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (seat.eliminated) UIFriendBarItemSubtitleColor else UIFriendBarTitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (seat.eliminated) {
                    Spacer(Modifier.width(6.dp))
                    Text(text = "已亡", fontSize = 10.sp, color = UIFriendBarItemSubtitleColor)
                }
                if (onSwap != null) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "换人",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = UIFriendBarTagTextBlue,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(UIFriendBarTagTextBlue.copy(alpha = 0.10f))
                            .clickable(onClick = onSwap)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = buildString {
                        append(seat.seat)
                        append(" 号 · 最近 ")
                        append(seat.lastLabel ?: "—")
                        if (seat.averageLabel != null) {
                            append(" · 平均 ")
                            append(seat.averageLabel)
                        }
                    },
                    fontSize = 11.sp,
                    color = UIFriendBarItemSubtitleColor,
                    maxLines = 1,
                )
                if (seat.timeoutCount > 0) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "超时 ${seat.timeoutCount} 次",
                        fontSize = 11.sp,
                        color = UIFriendBarRed,
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (seat.thinkingAvailable) {
                ClocktowerSwitchLabelRow(
                    label = "深度思考",
                    labelColor = UIFriendBarTagTextBlue,
                    checked = seat.thinkingOn,
                    trackColor = UIFriendBarTagTextBlue,
                    enabled = enabled,
                    onCheckedChange = { on -> if (enabled) onToggle(on) },
                )
            } else {
                Text(
                    text = if (seat.isHuman) "人类玩家" else "未开思考",
                    fontSize = 10.5.sp,
                    color = UIFriendBarItemSubtitleColor,
                )
            }
            if (!seat.isHuman) {
                ClocktowerSwitchLabelRow(
                    label = "思考气泡",
                    labelColor = UIFriendBarOnlineGreen,
                    checked = seat.bubbleVisible,
                    trackColor = UIFriendBarOnlineGreen,
                    enabled = true,
                    onCheckedChange = onSeatBubble,
                )
            }
        }
    }
}

@Composable
private fun ClocktowerSwitchLabelRow(
    label: String,
    labelColor: Color,
    checked: Boolean,
    trackColor: Color,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            color = labelColor,
        )
        Spacer(Modifier.width(5.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = trackColor,
            ),
        )
    }
}

/**
 * 局中热换人弹窗：在不退出牌桌的情况下，把单个 AI 座位替换成另一位不在场上的好友。
 */
@Composable
fun UIClocktowerSwapSeatDialog(
    seat: Int,
    oldName: String,
    oldModel: String,
    candidates: List<UIClocktowerSwapCandidate>,
    onConfirm: (friendId: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var picked by remember(seat, candidates) {
        mutableStateOf(candidates.firstOrNull { it.reachable }?.id ?: candidates.firstOrNull()?.id)
    }
    UIIosDialog(
        title = "更换 $seat 号位 AI",
        subtitle = buildString {
            append("原 $oldName")
            if (oldModel.isNotBlank()) append("（$oldModel）")
            append("。换人后角色、生死、中毒与历史进度全部保留，并自动接着打。")
        },
        onDismiss = onDismiss,
        actions = {
            UIDialogButtons(
                confirmText = if (picked != null) "换人并继续" else "请选择好友",
                confirmEnabled = picked != null,
                onConfirm = { picked?.let(onConfirm) },
                onCancel = onDismiss,
            )
        },
    ) {
        if (candidates.isEmpty()) {
            Text(
                text = "当前没有不在场上的备用好友可换。可以先回好友页再建一位好友。",
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = UIFriendBarRed,
            )
        } else {
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                candidates.forEach { candidate ->
                    val selected = picked == candidate.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(UIRadiusControl))
                            .background(
                                if (selected) UIFriendBarTagTextBlue.copy(alpha = 0.12f)
                                else UIAtelierSand.copy(alpha = 0.65f),
                            )
                            .border(
                                width = 1.dp,
                                color = if (selected) UIFriendBarTagTextBlue else UIGlassStroke,
                                shape = RoundedCornerShape(UIRadiusControl),
                            )
                            .clickable { picked = candidate.id }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = candidate.name,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = UIFriendBarTitleColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = candidate.model,
                                fontSize = 11.sp,
                                color = UIFriendBarItemMetaColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (candidate.reachable) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "推荐",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarTagTextBlue,
                            )
                        }
                    }
                }
            }
        }
    }
}
