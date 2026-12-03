package com.ui.clocktower

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.clocktower.data.UIClocktowerBubble
import com.ui.clocktower.data.UIClocktowerBubbleKind
import com.ui.clocktower.data.UIClocktowerHumanAction
import com.ui.clocktower.data.UIClocktowerSeat
import com.ui.clocktower.data.UIClocktowerTableState
import com.ui.clocktower.data.UIClocktowerTeam
import com.ui.common.UIAvatar
import com.ui.common.pageInsetsBottom
import com.ui.common.pageInsetsTop
import com.ui.common.theme.UIActionBrush
import com.ui.common.theme.UIAtelierBrass
import com.ui.common.theme.UIFieldFill
import com.ui.common.theme.UIFriendBarCreateButtonText
import com.ui.common.theme.UIFriendBarItemMetaColor
import com.ui.common.theme.UIFriendBarItemSubtitleColor
import com.ui.common.theme.UIFriendBarOnlineGreen
import com.ui.common.theme.UIFriendBarRed
import com.ui.common.theme.UIFriendBarTagBgBlue
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGlassStroke
import com.ui.common.theme.UIGradientBackground
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.UITopBar
import com.ui.common.theme.uiCard

@Composable
fun UIClocktowerTableScreen(
    state: UIClocktowerTableState,
    onBack: () -> Unit,
    onToggleAutoSpeak: () -> Unit,
    onToggleShowThinking: () -> Unit,
    onNudgeThinking: () -> Unit,
    onOpenReview: () -> Unit,
    onRetryDecision: (Boolean) -> Unit,
    onSubmitTarget: (Int?) -> Unit,
    onSubmitPair: (Int, Int) -> Unit,
    onSubmitVote: (Boolean) -> Unit,
    onSubmitText: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    var showGrimoire by remember { mutableStateOf(false) }

    LaunchedEffect(state.bubbles.size) {
        if (state.bubbles.isNotEmpty()) {
            listState.animateScrollToItem(state.bubbles.lastIndex)
        }
    }

    UIGradientBackground(modifier = Modifier.pageInsetsTop()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
        ) {
            UITopBar(
                title = "第 ${state.day} 天 · ${state.phaseLabel}",
                onBack = onBack,
                actions = {
                    if (state.demonBluffsText != null || state.finished) {
                        Icon(
                            imageVector = Icons.Filled.MenuBook,
                            contentDescription = "魔典",
                            tint = UIAtelierBrass,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable { showGrimoire = true }
                                .padding(4.dp),
                        )
                    }
                    if (state.running) {
                        Icon(
                            imageVector = Icons.Filled.Bolt,
                            contentDescription = "催一下",
                            tint = UIFriendBarTagTextBlue,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onNudgeThinking)
                                .padding(4.dp),
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.Psychology,
                        contentDescription = "显示思考",
                        tint = if (state.showThinking) UIFriendBarTagTextBlue else UIFriendBarItemMetaColor,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onToggleShowThinking)
                            .padding(4.dp),
                    )
                    Icon(
                        imageVector = if (state.autoSpeak) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                        contentDescription = "语音播报",
                        tint = if (state.autoSpeak && state.speechReady) UIFriendBarTagTextBlue else UIFriendBarItemMetaColor,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onToggleAutoSpeak)
                            .padding(4.dp),
                    )
                },
            )

            // 自身底牌条 & 处决台提示
            if (!state.selfRoleBanner.isNullOrBlank() || state.onTheBlockSeat != null || state.progressLabel.isNotBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (!state.selfRoleBanner.isNullOrBlank()) {
                        Text(
                            text = state.selfRoleBanner,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UIFriendBarTagTextBlue,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(UIFriendBarTagBgBlue)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = state.progressLabel,
                            fontSize = 11.5.sp,
                            color = UIFriendBarItemMetaColor,
                        )
                        if (state.onTheBlockSeat != null) {
                            Text(
                                text = "待处决：${state.onTheBlockSeat} 号（${state.onTheBlockVotes}/${state.requiredVotes} 票）",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarRed,
                            )
                        }
                    }
                }
            }

            // 横向座位条
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.seats, key = { it.seat }) { seat ->
                    SeatChip(seat = seat)
                }
            }

            // 传输层重发条（来自 :core:table TableRetryCoordinator）
            val retry = state.retryPrompt
            if (retry != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(UIFriendBarRed.copy(alpha = 0.12f))
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = retry.message,
                        fontSize = 12.sp,
                        color = UIFriendBarRed,
                        modifier = Modifier.weight(1f),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "放弃",
                            fontSize = 12.sp,
                            color = UIFriendBarItemMetaColor,
                            modifier = Modifier.clickable { onRetryDecision(false) },
                        )
                        Text(
                            text = "重发",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = UIFriendBarTagTextBlue,
                            modifier = Modifier.clickable { onRetryDecision(true) },
                        )
                    }
                }
            }

            if (!state.error.isNullOrBlank()) {
                Text(
                    text = state.error,
                    fontSize = 12.5.sp,
                    color = UIFriendBarRed,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                )
            }

            // 消息时间线
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.bubbles, key = { it.id }) { bubble ->
                    BubbleRow(bubble = bubble, showThinking = state.showThinking)
                }

                val live = state.live
                if (live != null) {
                    item(key = "__live__") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .uiCard(shape = RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "${live.seat} 号 ${live.speakerName} · ${if (live.isDecision) "思考中…" else "发言中…"}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarTagTextBlue,
                            )
                            if (state.showThinking && live.reasoning.isNotBlank()) {
                                Text(
                                    text = live.reasoning.takeLast(240),
                                    fontSize = 11.5.sp,
                                    color = UIFriendBarItemMetaColor,
                                )
                            }
                            if (live.content.isNotBlank()) {
                                Text(
                                    text = live.content,
                                    fontSize = 13.5.sp,
                                    color = UIFriendBarTitleColor,
                                )
                            }
                        }
                    }
                }
            }

            // 终局复盘入口 / 人类交互区
            if (state.finished) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pageInsetsBottom()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .clip(RoundedCornerShape(UIRadiusControl))
                        .background(UIActionBrush)
                        .clickable(onClick = onOpenReview)
                        .padding(vertical = 13.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${state.winnerLabel ?: "对局结束"} · 查看魔典复盘（${state.totalTokensText}）",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = UIFriendBarCreateButtonText,
                    )
                }
            } else {
                state.humanAction?.let { action ->
                    HumanActionPanel(
                        action = action,
                        onSubmitTarget = onSubmitTarget,
                        onSubmitPair = onSubmitPair,
                        onSubmitVote = onSubmitVote,
                        onSubmitText = onSubmitText,
                    )
                }
            }
        }
    }

    if (showGrimoire) {
        AlertDialog(
            onDismissRequest = { showGrimoire = false },
            title = { Text("说书人魔典（真实底牌）", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!state.demonBluffsText.isNullOrBlank()) {
                        Text(text = state.demonBluffsText, fontSize = 12.5.sp, color = UIFriendBarRed)
                    }
                    state.seats.forEach { s ->
                        val roleInfo = if (s.trueRoleLabel != s.apparentRoleLabel && s.trueRoleLabel.isNotBlank()) {
                            "${s.trueRoleLabel}（自认：${s.apparentRoleLabel}）"
                        } else {
                            s.trueRoleLabel.ifBlank { s.apparentRoleLabel }
                        }
                        val flags = buildList {
                            if (!s.alive) add(if (s.ghostVoteAvailable) "亡·有幽灵票" else "亡")
                            if (s.poisoned) add("中毒")
                            if (s.isRedHerring) add("天敌干扰")
                        }.joinToString("/")
                        Text(
                            text = "${s.seat}号 ${s.name}：$roleInfo${if (flags.isNotEmpty()) " [$flags]" else ""}",
                            fontSize = 12.5.sp,
                            color = UIFriendBarTitleColor,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showGrimoire = false }) { Text("关闭") }
            },
        )
    }
}

@Composable
private fun SeatChip(seat: UIClocktowerSeat) {
    val teamColor = when (seat.team) {
        UIClocktowerTeam.DEMON, UIClocktowerTeam.MINION -> UIFriendBarRed
        UIClocktowerTeam.TOWNSFOLK -> UIFriendBarTagTextBlue
        UIClocktowerTeam.OUTSIDER -> UIAtelierBrass
        UIClocktowerTeam.UNKNOWN -> UIFriendBarItemMetaColor
    }
    Column(
        modifier = Modifier
            .width(74.dp)
            .alpha(if (seat.alive) 1f else 0.65f)
            .uiCard(shape = RoundedCornerShape(12.dp))
            .then(
                if (seat.isSpeaking) {
                    Modifier.border(1.4.dp, UIFriendBarTagTextBlue, RoundedCornerShape(12.dp))
                } else {
                    Modifier
                },
            )
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        UIAvatar(name = seat.name, avatarPath = seat.avatarPath, size = 34.dp)
        Text(
            text = "${seat.seat}.${seat.name}",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = UIFriendBarTitleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val status = when {
            seat.trueRoleLabel.isNotBlank() -> seat.trueRoleLabel
            seat.apparentRoleLabel.isNotBlank() -> seat.apparentRoleLabel
            !seat.alive && seat.ghostVoteAvailable -> "👻有票"
            !seat.alive -> "已出局"
            else -> "存活"
        }
        Text(
            text = status,
            fontSize = 10.sp,
            color = teamColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun BubbleRow(bubble: UIClocktowerBubble, showThinking: Boolean) {
    val bgColor = when (bubble.kind) {
        UIClocktowerBubbleKind.STORYTELLER -> UIAtelierBrass.copy(alpha = 0.14f)
        UIClocktowerBubbleKind.WHISPER -> UIFriendBarTagBgBlue.copy(alpha = 0.55f)
        UIClocktowerBubbleKind.SECRET -> UIFriendBarOnlineGreen.copy(alpha = 0.12f)
        UIClocktowerBubbleKind.NOMINATION, UIClocktowerBubbleKind.VOTE -> UIFriendBarRed.copy(alpha = 0.08f)
        UIClocktowerBubbleKind.SPEECH -> Color.Transparent
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (bubble.kind == UIClocktowerBubbleKind.SPEECH) {
                    Modifier.uiCard(shape = RoundedCornerShape(12.dp))
                } else {
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(bgColor)
                },
            )
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val header = buildString {
                if (bubble.scopeTag.isNotBlank()) append(bubble.scopeTag).append(" · ")
                append(bubble.speakerName ?: "说书人")
            }
            Text(
                text = header,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = UIFriendBarItemSubtitleColor,
            )
            if (bubble.tokenText.isNotBlank()) {
                Text(
                    text = bubble.tokenText,
                    fontSize = 10.sp,
                    color = UIFriendBarItemMetaColor,
                )
            }
        }
        if (showThinking && bubble.reasoning.isNotBlank()) {
            Text(
                text = "思考：${bubble.reasoning}",
                fontSize = 11.5.sp,
                color = UIFriendBarItemMetaColor,
            )
        }
        Text(
            text = bubble.text,
            fontSize = 13.5.sp,
            color = UIFriendBarTitleColor,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HumanActionPanel(
    action: UIClocktowerHumanAction,
    onSubmitTarget: (Int?) -> Unit,
    onSubmitPair: (Int, Int) -> Unit,
    onSubmitVote: (Boolean) -> Unit,
    onSubmitText: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pageInsetsBottom()
            .uiCard(shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when (action) {
            is UIClocktowerHumanAction.PickTarget -> {
                Text(action.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = UIFriendBarTitleColor)
                if (action.subtitle.isNotBlank()) {
                    Text(action.subtitle, fontSize = 12.sp, color = UIFriendBarItemSubtitleColor)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    action.targets.forEach { t ->
                        Text(
                            text = "${t.seat}号 ${t.name}",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = UIFriendBarTagTextBlue,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(UIFriendBarTagBgBlue)
                                .clickable { onSubmitTarget(t.seat) }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                    if (action.allowPass) {
                        Text(
                            text = "跳过/不选",
                            fontSize = 12.5.sp,
                            color = UIFriendBarItemSubtitleColor,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(UIFieldFill)
                                .border(0.75.dp, UIGlassStroke, RoundedCornerShape(50))
                                .clickable { onSubmitTarget(null) }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
            }

            is UIClocktowerHumanAction.PickPair -> {
                val chosen = remember(action) { mutableStateListOf<Int>() }
                Text("${action.title}（已选 ${chosen.size}/2）", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = UIFriendBarTitleColor)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    action.targets.forEach { t ->
                        val picked = t.seat in chosen
                        Text(
                            text = "${t.seat}号 ${t.name}",
                            fontSize = 12.5.sp,
                            color = if (picked) UIFriendBarCreateButtonText else UIFriendBarTagTextBlue,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (picked) UIFriendBarTagTextBlue else UIFriendBarTagBgBlue)
                                .clickable {
                                    if (picked) chosen.remove(t.seat)
                                    else if (chosen.size < 2) chosen.add(t.seat)
                                    if (chosen.size == 2) onSubmitPair(chosen[0], chosen[1])
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
            }

            is UIClocktowerHumanAction.ClockwiseVote -> {
                Text(
                    text = "${action.nominatorSeat} 号提名 ${action.nomineeSeat} 号 · 当前 ${action.yesSoFar}/${action.requiredVotes} 票",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = UIFriendBarTitleColor,
                )
                val note = when {
                    action.mustAbstainByButler -> "受【管家】能力约束且主人未投赞成票，本轮必须弃权"
                    action.isGhostVote -> "你已死亡，投赞成将消耗本局唯一 1 枚幽灵票"
                    else -> "顺时针投票轮到你"
                }
                Text(note, fontSize = 12.sp, color = UIFriendBarItemSubtitleColor)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!action.mustAbstainByButler) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(UIRadiusControl))
                                .background(UIFriendBarRed)
                                .clickable { onSubmitVote(true) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("投赞成票", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(UIRadiusControl))
                            .background(UIFieldFill)
                            .border(0.75.dp, UIGlassStroke, RoundedCornerShape(UIRadiusControl))
                            .clickable { onSubmitVote(false) }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("弃权", fontSize = 13.5.sp, color = UIFriendBarTitleColor)
                    }
                }
            }

            is UIClocktowerHumanAction.Speak -> {
                var input by remember { mutableStateOf("") }
                Text(action.title, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = UIFriendBarTitleColor)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(UIRadiusControl))
                            .background(UIFieldFill)
                            .border(0.75.dp, UIGlassStroke, RoundedCornerShape(UIRadiusControl))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        if (input.isEmpty()) {
                            Text(action.hint, fontSize = 13.sp, color = UIFriendBarItemMetaColor)
                        }
                        BasicTextField(
                            value = input,
                            onValueChange = { input = it },
                            textStyle = TextStyle(fontSize = 13.5.sp, color = UIFriendBarTitleColor),
                            cursorBrush = SolidColor(UIFriendBarTagTextBlue),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(UIActionBrush)
                            .clickable {
                                val sent = input.trim().ifEmpty { "我先听大家盘一下信息。" }
                                input = ""
                                onSubmitText(sent)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "发送",
                            tint = UIFriendBarCreateButtonText,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
