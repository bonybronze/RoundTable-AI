package com.ui.clocktower

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.clocktower.data.UIClocktowerSeat
import com.ui.clocktower.data.UIClocktowerTableState
import com.ui.clocktower.data.UIClocktowerTeam
import com.ui.clocktower.data.UIClocktowerTimeOfDay
import com.ui.common.UIAvatar
import com.ui.common.pageInsetsTop
import com.ui.common.table.UITABLE_DAY_NIGHT_MS
import com.ui.common.table.UITableBackdrop
import com.ui.common.table.UITableThinkingBubble
import com.ui.common.table.UITableTimeOfDay
import com.ui.common.table.UITableTimeTransition
import com.ui.common.table.UITableTokenUsage
import com.ui.common.table.UITableTokens
import com.ui.common.theme.UIDialogDismissButton
import com.ui.common.theme.UIFriendBarItemSubtitleColor
import com.ui.common.theme.UIFriendBarRed
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIIosDialog
import com.ui.common.theme.UIIsDarkTheme

@Composable
fun UIClocktowerTableScreen(
    state: UIClocktowerTableState,
    onBack: () -> Unit,
    onToggleAutoSpeak: () -> Unit,
    onToggleShowThinking: () -> Unit,
    onHideThinkingBubble: ((seat: Int) -> Unit)? = null,
    onNudgeThinking: () -> Unit,
    onOpenReview: () -> Unit,
    onRetryDecision: (Boolean) -> Unit,
    onSubmitTarget: (Int?) -> Unit,
    onSubmitPair: (Int, Int) -> Unit,
    onSubmitVote: (Boolean) -> Unit,
    onSubmitText: (String) -> Unit,
) {
    val appDark = UIIsDarkTheme
    val tableTime = when {
        state.finished -> UITableTimeOfDay.DAY
        state.timeOfDay == UIClocktowerTimeOfDay.DUSK -> UITableTimeOfDay.DUSK
        state.timeOfDay == UIClocktowerTimeOfDay.NIGHT -> UITableTimeOfDay.NIGHT
        else -> UITableTimeOfDay.DAY
    }
    val isGameDusk = tableTime == UITableTimeOfDay.DUSK
    val isGameNight = tableTime == UITableTimeOfDay.NIGHT
    val night = isGameNight || isGameDusk || appDark

    val dayness by animateFloatAsState(
        targetValue = if (tableTime == UITableTimeOfDay.DAY) 1f else 0f,
        animationSpec = tween(UITABLE_DAY_NIGHT_MS),
        label = "ct_dayness",
    )
    val duskness by animateFloatAsState(
        targetValue = if (isGameDusk) 1f else 0f,
        animationSpec = tween(UITABLE_DAY_NIGHT_MS),
        label = "ct_duskness",
    )
    val textColor by animateColorAsState(
        targetValue = if (night) UITableTokens.NightText else UITableTokens.DayText,
        animationSpec = tween(UITABLE_DAY_NIGHT_MS),
        label = "ct_text",
    )
    val dimColor by animateColorAsState(
        targetValue = if (night) UITableTokens.NightDim else UITableTokens.DayDim,
        animationSpec = tween(UITABLE_DAY_NIGHT_MS),
        label = "ct_dim",
    )
    val glassSurface by animateColorAsState(
        targetValue = when {
            isGameDusk -> Color(0xEC241519)
            night -> UITableTokens.NightGlassSurface
            else -> UITableTokens.DayGlassSurface
        },
        animationSpec = tween(UITABLE_DAY_NIGHT_MS),
        label = "ct_surface",
    )

    val seatAnchors = remember { mutableStateMapOf<Int, Offset>() }
    val rosterKey = remember(state.gameId, state.seats.size, state.selfSeat) {
        state.gameId ?: (state.seats.map { it.seat } to state.selfSeat)
    }
    val hasAnySkin = remember(state.seats) { state.seats.any { !it.skinModelPath.isNullOrBlank() } }
    var selectedCenterMode by remember(rosterKey, hasAnySkin) {
        mutableStateOf(if (hasAnySkin) ClocktowerCenterMode.SKIN_STAGE else ClocktowerCenterMode.MESSAGE_LIST)
    }
    var showRoundSpeeches by remember(rosterKey) { mutableStateOf(false) }
    val effectiveCenterMode = resolveClocktowerCenterMode(hasAnySkin, selectedCenterMode)

    var showGrimoire by remember { mutableStateOf(false) }
    var inspectingSeat by remember { mutableStateOf<UIClocktowerSeat?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        UITableBackdrop(dayness = dayness, duskness = duskness, darkTheme = appDark)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .pageInsetsTop()
                .imePadding(),
        ) {
            val canOpenGrimoire = state.spectating || state.finished || state.demonBluffsText != null
            ClocktowerTopBar(
                title = "第 ${state.day} 天 · ${state.phaseLabel}",
                subtitle = state.progressLabel.ifBlank { null },
                night = night,
                textColor = textColor,
                dimColor = dimColor,
                spectating = state.spectating,
                autoSpeak = state.autoSpeak,
                speechReady = state.speechReady,
                showThinking = state.showThinking,
                onOpenGrimoire = if (canOpenGrimoire) ({ showGrimoire = true }) else null,
                onToggleThinking = if (!state.spectating && !state.finished) onToggleShowThinking else null,
                onToggleSpeak = onToggleAutoSpeak,
                onBack = onBack,
            )

            ClocktowerSelfBar(
                state = state,
                night = night,
                textColor = textColor,
                dimColor = dimColor,
                onNudge = if (state.running && state.humanAction == null && !state.finished) onNudgeThinking else null,
            )

            ClocktowerNoteBars(
                state = state,
                night = night,
                textColor = textColor,
            )

            if (state.showThinking && !state.spectating && state.running && !state.finished) {
                ClocktowerCheatStrip(night = night)
            }

            state.retryPrompt?.let { retry ->
                ClocktowerRetryStrip(
                    retry = retry,
                    night = night,
                    onRetry = onRetryDecision,
                )
            }

            if (!state.error.isNullOrBlank()) {
                ClocktowerErrorStrip(message = state.error, night = night)
            }

            ClocktowerSeatColumns(
                state = state,
                night = night,
                textColor = textColor,
                dimColor = dimColor,
                surface = glassSurface,
                anchors = seatAnchors,
                onSeatClick = { inspectingSeat = it },
                selectedCenterMode = effectiveCenterMode,
                onCenterModeChange = { mode ->
                    selectedCenterMode = mode
                    if (mode == ClocktowerCenterMode.MESSAGE_LIST) showRoundSpeeches = false
                },
                showRoundSpeeches = showRoundSpeeches,
                onToggleRoundSpeeches = { showRoundSpeeches = !showRoundSpeeches },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )

            if (state.finished) {
                ClocktowerReviewDock(
                    winnerLabel = state.winnerLabel,
                    totalTokensText = state.totalTokensText,
                    night = night,
                    surface = glassSurface,
                    textColor = textColor,
                    dimColor = dimColor,
                    onOpenReview = onOpenReview,
                )
            } else {
                state.humanAction?.let { action ->
                    ClocktowerTurnPanel(
                        action = action,
                        night = night,
                        textColor = textColor,
                        dimColor = dimColor,
                        surface = glassSurface,
                        onSubmitTarget = onSubmitTarget,
                        onSubmitPair = onSubmitPair,
                        onSubmitVote = onSubmitVote,
                        onSubmitText = onSubmitText,
                    )
                }
            }
        }

        val live = state.live
        val thinkingTimerKey = live?.let { it.seat to it.content.isNotEmpty() }
        val thinkingStartedAtMs = remember(thinkingTimerKey) {
            if (thinkingTimerKey != null) System.currentTimeMillis() else 0L
        }
        val anchor = live?.let { seatAnchors[it.seat] }
        val handledBySkinBubbles = effectiveCenterMode == ClocktowerCenterMode.SKIN_STAGE &&
            !showRoundSpeeches &&
            state.seats.firstOrNull { it.seat == live?.seat }?.skinModelPath?.isNotBlank() == true
        if (live != null &&
            anchor != null &&
            state.effectiveShowThinking &&
            live.seat !in state.hiddenThinkingSeats &&
            live.reasoning.isNotBlank() &&
            !handledBySkinBubbles
        ) {
            val tokenUsage = if (live.inputTokens > 0 || live.outputTokens > 0) {
                UITableTokenUsage(
                    input = live.inputTokens,
                    output = live.outputTokens,
                    estimated = live.estimatedTokens,
                )
            } else {
                null
            }
            val limitSec = if (live.content.isEmpty()) state.decisionSeconds else state.speechSeconds
            UITableThinkingBubble(
                reasoning = live.reasoning,
                anchor = anchor,
                night = night,
                seat = live.seat,
                speechStarted = live.content.isNotEmpty(),
                startedAtMs = thinkingStartedAtMs,
                limitSeconds = limitSec,
                onHide = onHideThinkingBubble?.let { cb -> { cb(live.seat) } },
                usage = tokenUsage,
            )
        }

        UITableTimeTransition(
            timeOfDay = tableTime,
            finished = state.finished,
            nightTitle = "入夜闭眼",
            duskTitle = "黄昏降临",
            dayTitle = "黎明破晓",
        )
    }

    if (showGrimoire) {
        UIIosDialog(
            title = "说书人魔典",
            subtitle = state.demonBluffsText,
            onDismiss = { showGrimoire = false },
            actions = {
                UIDialogDismissButton(text = "关闭", onClick = { showGrimoire = false })
            },
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.seats.forEach { s ->
                    val roleInfo = if (s.trueRoleLabel != s.apparentRoleLabel && s.trueRoleLabel.isNotBlank()) {
                        "${s.trueRoleLabel}（自认：${s.apparentRoleLabel}）"
                    } else {
                        s.trueRoleLabel.ifBlank { s.apparentRoleLabel }.ifBlank { "未知" }
                    }
                    val flags = buildList {
                        if (!s.alive) add(if (s.ghostVoteAvailable) "亡·有幽灵票" else "已出局")
                        if (s.isOnTheBlock) add("处决台")
                        if (s.poisoned) add("中毒")
                        if (s.isRedHerring) add("天敌干扰")
                    }.joinToString(" · ")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        UIAvatar(name = s.name, avatarPath = s.avatarPath, size = 28.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${s.seat}号 ${s.name}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarTitleColor,
                            )
                            Text(
                                text = if (flags.isNotEmpty()) "$roleInfo · $flags" else roleInfo,
                                fontSize = 12.sp,
                                color = when (s.team) {
                                    UIClocktowerTeam.DEMON, UIClocktowerTeam.MINION -> UIFriendBarRed
                                    UIClocktowerTeam.TOWNSFOLK -> UIFriendBarTagTextBlue
                                    else -> UIFriendBarItemSubtitleColor
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    inspectingSeat?.let { s ->
        val roleText = when {
            s.trueRoleLabel.isNotBlank() && s.trueRoleLabel != s.apparentRoleLabel ->
                "${s.trueRoleLabel}（自认：${s.apparentRoleLabel}）"
            s.trueRoleLabel.isNotBlank() -> s.trueRoleLabel
            s.apparentRoleLabel.isNotBlank() -> s.apparentRoleLabel
            else -> "身份未公开"
        }
        val subtitle = buildList {
            add(if (s.alive) "存活中" else if (s.ghostVoteAvailable) "已死亡（幽灵票可用）" else "已死亡（幽灵票已用）")
            if (s.isOnTheBlock) add("当前在处决台")
            if (s.modelLabel.isNotBlank()) add(s.modelLabel)
        }.joinToString(" · ")
        UIIosDialog(
            title = "${s.seat} 号 · ${s.name}",
            subtitle = subtitle,
            onDismiss = { inspectingSeat = null },
            actions = {
                UIDialogDismissButton(text = "知道了", onClick = { inspectingSeat = null })
            },
        ) {
            Text(
                text = "身份状态：$roleText",
                fontSize = 13.5.sp,
                color = UIFriendBarTitleColor,
            )
            val tags = buildList {
                if (s.poisoned) add("中毒状态")
                if (s.isRedHerring) add("占卜师天敌干扰项")
                if (s.isKnownEvilMate) add("邪恶阵营同伴")
            }
            if (tags.isNotEmpty()) {
                Text(
                    text = tags.joinToString(" · "),
                    fontSize = 12.sp,
                    color = UIFriendBarRed,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}
