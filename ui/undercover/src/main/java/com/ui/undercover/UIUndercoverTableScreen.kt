package com.ui.undercover

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.ui.common.theme.UIFriendBarSubtitleColor
import com.ui.common.theme.UIFriendBarTabSelectedBg
import com.ui.common.theme.UIFriendBarTabSelectedText
import com.ui.common.theme.UIFriendBarTabUnselectedBg
import com.ui.common.theme.UIFriendBarTabUnselectedText
import com.ui.common.theme.UIFriendBarTagBgBlue
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGlassStroke
import com.ui.common.theme.UIGlassSurfaceStrong
import com.ui.common.theme.UIGradientBackground
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.UITopBar
import com.ui.common.theme.uiCard
import com.ui.undercover.data.UIUndercoverBubble
import com.ui.undercover.data.UIUndercoverBubbleKind
import com.ui.undercover.data.UIUndercoverHumanAction
import com.ui.undercover.data.UIUndercoverLiveBubble
import com.ui.undercover.data.UIUndercoverLiveState
import com.ui.undercover.data.UIUndercoverRoleKind
import com.ui.undercover.data.UIUndercoverSeat

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UIUndercoverTableScreen(
    live: UIUndercoverLiveState,
    onExit: () -> Unit,
    onToggleSpeak: () -> Unit,
    onToggleThinking: (() -> Unit)?,
    onSubmitSpeech: (String) -> Unit,
    onSubmitVote: (Int) -> Unit,
    onSubmitWhiteboardGuess: (String) -> Unit,
    onRetry: () -> Unit,
    onOpenReview: () -> Unit,
) {
    var wordRevealed by remember(live.gameId) { mutableStateOf(false) }
    var draftSpeech by remember(live.gameId, live.humanAction) { mutableStateOf("") }
    var selectedVoteSeat by remember(live.gameId, live.humanAction) { mutableStateOf<Int?>(null) }
    var draftGuess by remember(live.gameId, live.humanAction) { mutableStateOf("") }

    val listState = rememberLazyListState()
    LaunchedEffect(live.bubbles.size, live.liveBubble?.content) {
        val totalItems = live.bubbles.size + if (live.liveBubble != null) 1 else 0
        if (totalItems > 0) {
            listState.animateScrollToItem(totalItems - 1)
        }
    }

    UIGradientBackground(modifier = Modifier.pageInsetsTop()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
        ) {
            UITopBar(
                title = "第 ${live.round} 轮 · ${live.phaseLabel}",
                onBack = onExit,
                actions = {
                    if (onToggleThinking != null) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(
                                    if (live.showThinking) UIFriendBarTagBgBlue else UIGlassSurfaceStrong
                                )
                                .clickable(onClick = onToggleThinking),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Psychology,
                                contentDescription = "切换思维与投票推理",
                                tint = if (live.showThinking) UIFriendBarCreateButtonText else UIFriendBarItemMetaColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (live.autoSpeak) UIFriendBarTagBgBlue else UIGlassSurfaceStrong)
                            .clickable(onClick = onToggleSpeak),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (live.autoSpeak && live.speechReady) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                            contentDescription = "切换自动朗读",
                            tint = if (live.autoSpeak && live.speechReady) UIFriendBarCreateButtonText else UIFriendBarItemMetaColor,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    if (live.finished) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(UIActionBrush)
                                .clickable(onClick = onOpenReview)
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("复盘", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }
                }
            )

            // 底牌卡：参战点击防偷窥，观战或已结束直接亮词
            SecretCardBanner(
                live = live,
                revealed = wordRevealed,
                onToggleReveal = { wordRevealed = !wordRevealed }
            )

            // 横向座位状态条
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(live.seats, key = { it.seat }) { seat ->
                    SeatChip(
                        seat = seat,
                        highlight = seat.isSpeaking || live.liveBubble?.seat == seat.seat,
                        revealRole = live.spectating || live.finished,
                    )
                }
            }

            // 对话流
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(live.bubbles, key = { it.id }) { bubble ->
                    UndercoverBubbleItem(bubble = bubble)
                }
                live.liveBubble?.let { streaming ->
                    item(key = "live-streaming") {
                        StreamingBubbleItem(liveBubble = streaming)
                    }
                }
            }

            // 底部交互与状态控制栏
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(UIGlassSurfaceStrong)
                    .border(0.5.dp, UIGlassStroke)
                    .pageInsetsBottom()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (live.error != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(UIRadiusControl))
                            .background(UIFriendBarRed.copy(alpha = 0.12f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = live.error,
                            modifier = Modifier.weight(1f),
                            fontSize = 12.5.sp,
                            color = UIFriendBarRed,
                        )
                        Spacer(Modifier.width(8.dp))
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(UIFriendBarRed)
                                .clickable(onClick = onRetry)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("重试", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }
                }

                when (val action = live.humanAction) {
                    is UIUndercoverHumanAction.Speak -> {
                        val hint = if (action.isPk) "轮到你平票 PK 发言，请补充关键辩解…" else "轮到你描述底牌（勿提原词单字）…"
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(UIFieldFill)
                                    .border(1.dp, UIGlassStroke, RoundedCornerShape(14.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                if (draftSpeech.isEmpty()) {
                                    Text(hint, fontSize = 13.sp, color = UIFriendBarItemMetaColor)
                                }
                                BasicTextField(
                                    value = draftSpeech,
                                    onValueChange = { draftSpeech = it },
                                    textStyle = TextStyle(fontSize = 14.sp, color = UIFriendBarTitleColor),
                                    cursorBrush = SolidColor(UIFriendBarTagTextBlue),
                                    maxLines = 4,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            val canSend = draftSpeech.isNotBlank()
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .then(if (canSend) Modifier.background(UIActionBrush) else Modifier.background(UIFriendBarTabUnselectedBg))
                                    .clickable(enabled = canSend) {
                                        val msg = draftSpeech.trim()
                                        draftSpeech = ""
                                        onSubmitSpeech(msg)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "发送",
                                    tint = if (canSend) Color.White else UIFriendBarItemMetaColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    is UIUndercoverHumanAction.Vote -> {
                        Text(
                            text = if (action.isPk) "平票 PK 投票：请选择要放逐的候选人" else "放逐投票：点击选择你最怀疑的玩家",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UIFriendBarTitleColor,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            action.candidates.forEach { c ->
                                val selected = selectedVoteSeat == c.seat
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) UIFriendBarTabSelectedBg else UIFriendBarTabUnselectedBg)
                                        .clickable { selectedVoteSeat = c.seat }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = "${c.seat}号 · ${c.name}",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (selected) UIFriendBarTabSelectedText else UIFriendBarTabUnselectedText,
                                    )
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .then(
                                    if (selectedVoteSeat != null) Modifier.background(UIActionBrush)
                                    else Modifier.background(UIFriendBarTabUnselectedBg)
                                )
                                .clickable(enabled = selectedVoteSeat != null) {
                                    selectedVoteSeat?.let { s ->
                                        selectedVoteSeat = null
                                        onSubmitVote(s)
                                    }
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = selectedVoteSeat?.let { "确认投给 ${it} 号" } ?: "请先选择目标座位",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selectedVoteSeat != null) Color.White else UIFriendBarItemMetaColor,
                            )
                        }
                    }

                    is UIUndercoverHumanAction.WhiteboardGuess -> {
                        Text(
                            text = "你是【白板】，获得 1 次爆词反杀机会！猜出平民词即可逆袭胜出：",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UIAtelierBrass,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(UIFieldFill)
                                    .border(1.dp, UIAtelierBrass.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                if (draftGuess.isEmpty()) {
                                    Text("输入猜测的平民词语…", fontSize = 13.sp, color = UIFriendBarItemMetaColor)
                                }
                                BasicTextField(
                                    value = draftGuess,
                                    onValueChange = { draftGuess = it },
                                    textStyle = TextStyle(fontSize = 14.sp, color = UIFriendBarTitleColor),
                                    cursorBrush = SolidColor(UIAtelierBrass),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .then(if (draftGuess.isNotBlank()) Modifier.background(UIActionBrush) else Modifier.background(UIFriendBarTabUnselectedBg))
                                    .clickable(enabled = draftGuess.isNotBlank()) {
                                        val g = draftGuess.trim()
                                        draftGuess = ""
                                        onSubmitWhiteboardGuess(g)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = "提交反杀",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (draftGuess.isNotBlank()) Color.White else UIFriendBarItemMetaColor,
                                )
                            }
                        }
                    }

                    null -> {
                        if (live.finished) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(UIActionBrush)
                                    .clickable(onClick = onOpenReview)
                                    .padding(vertical = 11.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${live.winnerLabel ?: "对局结束"} · 查看完整复盘",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                )
                            }
                        } else if (live.running) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp,
                                    color = UIFriendBarTagTextBlue,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = live.statusText,
                                    fontSize = 13.sp,
                                    color = UIFriendBarSubtitleColor,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SecretCardBanner(
    live: UIUndercoverLiveState,
    revealed: Boolean,
    onToggleReveal: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .uiCard(shape = RoundedCornerShape(14.dp))
            .clickable(enabled = !live.spectating && !live.finished, onClick = onToggleReveal)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (live.spectating || live.finished) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (live.finished) "${live.winnerLabel ?: "对局结束"} · 底牌揭晓" else "观战上帝视角（底牌公开）",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = UIFriendBarTagTextBlue,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "平民词「${live.civilianWord.orEmpty()}」  ·  卧底词「${live.undercoverWord.orEmpty()}」",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = UIFriendBarTitleColor,
                )
            }
        } else {
            val isWhiteboard = live.myRoleKind == UIUndercoverRoleKind.WHITEBOARD
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${live.mySeat ?: ""}号 我的秘密底牌（点击切换遮掩）",
                    fontSize = 11.5.sp,
                    color = UIFriendBarItemMetaColor,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = when {
                        !revealed -> "●●●●●●（点击查看底牌）"
                        isWhiteboard -> "【白板】没有任何词语，注意听风声伪装！"
                        else -> "我的词语：「${live.myWord.orEmpty()}」"
                    },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (revealed && isWhiteboard) UIAtelierBrass else UIFriendBarTitleColor,
                )
            }
            Icon(
                imageVector = if (revealed) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                contentDescription = "显示或隐藏底牌",
                tint = UIFriendBarTagTextBlue,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun SeatChip(
    seat: UIUndercoverSeat,
    highlight: Boolean,
    revealRole: Boolean,
) {
    Column(
        modifier = Modifier
            .width(74.dp)
            .alpha(if (seat.alive) 1f else 0.45f)
            .clip(RoundedCornerShape(12.dp))
            .background(if (highlight) UIFriendBarTagBgBlue else UIGlassSurfaceStrong)
            .border(
                width = if (highlight) 1.5.dp else 1.dp,
                color = if (highlight) UIFriendBarCreateButtonText else UIGlassStroke,
                shape = RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 6.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box {
            UIAvatar(name = seat.name, avatarPath = seat.avatarPath, size = 32.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(if (seat.alive) UIFriendBarTabSelectedBg else UIFriendBarRed)
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "${seat.seat}",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (seat.alive) UIFriendBarTabSelectedText else Color.White,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (seat.isHuman) "我" else seat.name,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = UIFriendBarTitleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!seat.alive) {
            Text(
                text = seat.eliminatedRound?.let { "第${it}轮出局" } ?: "出局",
                fontSize = 10.sp,
                color = UIFriendBarRed,
                maxLines = 1,
            )
        } else if (revealRole && seat.roleLabel.isNotBlank()) {
            Text(
                text = seat.roleLabel,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = when (seat.roleKind) {
                    UIUndercoverRoleKind.UNDERCOVER -> UIFriendBarRed
                    UIUndercoverRoleKind.WHITEBOARD -> UIAtelierBrass
                    else -> UIFriendBarOnlineGreen
                },
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun UndercoverBubbleItem(bubble: UIUndercoverBubble) {
    if (bubble.kind == UIUndercoverBubbleKind.SYSTEM) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = bubble.text,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = UIFriendBarItemSubtitleColor,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(UIGlassSurfaceStrong)
                    .border(0.5.dp, UIGlassStroke, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            )
        }
        return
    }

    var expandReasoning by remember(bubble.id) { mutableStateOf(false) }
    val isThought = bubble.kind == UIUndercoverBubbleKind.THOUGHT
    val isPk = bubble.kind == UIUndercoverBubbleKind.PK_SPEECH
    val isWb = bubble.kind == UIUndercoverBubbleKind.WHITEBOARD_GUESS

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isThought) 0.78f else 1f),
        verticalAlignment = Alignment.Top
    ) {
        UIAvatar(
            name = bubble.speakerName ?: "${bubble.seat ?: ""}",
            avatarPath = bubble.speakerAvatar,
            size = 34.dp,
        )
        Spacer(Modifier.width(10.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .uiCard(shape = RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${bubble.seat ?: ""}号 ${bubble.speakerName.orEmpty()}",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = UIFriendBarTitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (isPk || isThought || isWb) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(
                                when {
                                    isWb -> UIAtelierBrass.copy(alpha = 0.18f)
                                    isThought -> UIFriendBarTabUnselectedBg
                                    else -> UIFriendBarRed.copy(alpha = 0.14f)
                                }
                            )
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = when {
                                isWb -> "爆词反杀"
                                isThought -> "投票心理"
                                else -> "PK辩解"
                            },
                            fontSize = 10.sp,
                            color = when {
                                isWb -> UIAtelierBrass
                                isThought -> UIFriendBarItemMetaColor
                                else -> UIFriendBarRed
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = bubble.text,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = UIFriendBarTitleColor,
            )
            if (bubble.reasoning.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (expandReasoning) "收起思考" else "查看思考过程",
                    fontSize = 11.5.sp,
                    color = UIFriendBarTagTextBlue,
                    modifier = Modifier.clickable { expandReasoning = !expandReasoning }
                )
                AnimatedVisibility(visible = expandReasoning) {
                    Text(
                        text = bubble.reasoning,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = UIFriendBarItemSubtitleColor,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StreamingBubbleItem(liveBubble: UIUndercoverLiveBubble) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        UIAvatar(name = liveBubble.speakerName, avatarPath = liveBubble.speakerAvatar, size = 34.dp)
        Spacer(Modifier.width(10.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .uiCard(shape = RoundedCornerShape(14.dp))
                .border(1.dp, UIFriendBarTagTextBlue.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
            Text(
                text = "${liveBubble.seat}号 ${liveBubble.speakerName} · 发言中",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = UIFriendBarTagTextBlue,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = liveBubble.content.ifBlank {
                    if (liveBubble.reasoning.isNotBlank()) "（正在思考思路…）" else "…"
                },
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = UIFriendBarTitleColor,
            )
        }
    }
}
