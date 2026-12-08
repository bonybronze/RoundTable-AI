package com.ui.clocktower

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ui.clocktower.data.UIClocktowerPlayerMark
import com.ui.clocktower.data.UIClocktowerSeat
import com.ui.clocktower.data.UIClocktowerTableState
import com.ui.clocktower.data.UIClocktowerTimeOfDay
import com.ui.common.pageInsetsTop
import com.ui.common.table.UITABLE_DAY_NIGHT_MS
import com.ui.common.table.UITableBackdrop
import com.ui.common.table.UITableThinkingBubble
import com.ui.common.table.UITableTimeOfDay
import com.ui.common.table.UITableTimeTransition
import com.ui.common.table.UITableTokenUsage
import com.ui.common.table.UITableTokens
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
    onOpenSettings: (() -> Unit)? = null,
    onOpenSeatSwapSettings: (() -> Unit)? = null,
    onSwapRetrySeat: ((Int) -> Unit)? = null,
    dayDraft: String = "",
    onDayDraftChange: ((String) -> Unit)? = null,
    onSubmitTarget: (Int?) -> Unit,
    onSubmitPair: (Int, Int) -> Unit,
    onSubmitVote: (Boolean) -> Unit,
    onSubmitText: (String) -> Unit,
    onSubmitWhisperReply: ((Boolean) -> Unit)? = null,
    onAdvancePhase: (() -> Unit)? = null,
    onSendOpenPublicSpeech: ((String) -> Unit)? = null,
    onFirePublicSlayerShot: ((Int) -> Unit)? = null,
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
    var preferSplitWhisper by remember(rosterKey, state.day) { mutableStateOf(true) }
    val effectiveCenterMode = resolveClocktowerCenterMode(hasAnySkin, selectedCenterMode)
    val canSplitWhisper = isClocktowerWhisperSplitActive(state)
    val whisperSplitActive = canSplitWhisper && preferSplitWhisper

    var showGrimoire by remember { mutableStateOf(false) }
    var inspectingSeat by remember { mutableStateOf<UIClocktowerSeat?>(null) }
    val manualMarks = remember(rosterKey) { mutableStateMapOf<Int, UIClocktowerPlayerMark>() }

    Box(modifier = Modifier.fillMaxSize()) {
        UITableBackdrop(dayness = dayness, duskness = duskness, darkTheme = appDark)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .pageInsetsTop()
                .imePadding(),
        ) {
            ClocktowerTopBar(
                title = "第 ${state.day} 天 · ${state.phaseLabel}",
                subtitle = state.progressLabel.ifBlank { null },
                night = night,
                textColor = textColor,
                dimColor = dimColor,
                spectating = state.spectating,
                isStoryteller = state.isStoryteller,
                autoSpeak = state.autoSpeak,
                speechReady = state.speechReady,
                showThinking = state.showThinking,
                onOpenGrimoire = if (state.seats.isNotEmpty()) ({ showGrimoire = true }) else null,
                onToggleThinking = if (!state.spectating && !state.isStoryteller && !state.finished) onToggleShowThinking else null,
                onToggleSpeak = onToggleAutoSpeak,
                onOpenSettings = onOpenSettings,
                onBack = onBack,
            )

            ClocktowerSelfBar(
                state = state,
                night = night,
                textColor = textColor,
                dimColor = dimColor,
                onNudge = if (state.running && state.humanAction == null && !state.finished) onNudgeThinking else null,
                onAdvancePhase = onAdvancePhase,
            )

            ClocktowerNoteBars(
                state = state,
                night = night,
                textColor = textColor,
            )

            if (!whisperSplitActive) {
                ClocktowerWhisperBanner(
                    state = state,
                    night = night,
                    textColor = textColor,
                    dimColor = dimColor,
                    onEnterSplitView = if (canSplitWhisper) ({ preferSplitWhisper = true }) else null,
                )
            }

            if (state.showThinking && !state.spectating && !state.isStoryteller && state.running && !state.finished) {
                ClocktowerCheatStrip(night = night)
            }

            state.retryPrompt?.let { retry ->
                ClocktowerRetryStrip(
                    retry = retry,
                    night = night,
                    onRetry = onRetryDecision,
                    onSwapSeat = onSwapRetrySeat?.let { cb -> { cb(retry.seat) } },
                )
            }

            if (!state.error.isNullOrBlank()) {
                val openSwap = onOpenSeatSwapSettings ?: onOpenSettings
                ClocktowerErrorStrip(
                    message = state.error,
                    night = night,
                    onOpenSettings = openSwap?.takeIf { !state.finished },
                )
            }

            if (whisperSplitActive) {
                ClocktowerWhisperSplitBoard(
                    state = state,
                    night = night,
                    textColor = textColor,
                    dimColor = dimColor,
                    surface = glassSurface,
                    anchors = seatAnchors,
                    manualMarks = manualMarks,
                    onSeatClick = { inspectingSeat = it },
                    onSwitchToFullTable = { preferSplitWhisper = false },
                    onAdvancePhase = onAdvancePhase,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            } else {
                ClocktowerSeatColumns(
                    state = state,
                    night = night,
                    textColor = textColor,
                    dimColor = dimColor,
                    surface = glassSurface,
                    anchors = seatAnchors,
                    manualMarks = manualMarks,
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
            }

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
                when {
                    state.humanAction != null -> {
                        val action = state.humanAction
                        ClocktowerTurnPanel(
                            action = action,
                            night = night,
                            textColor = textColor,
                            dimColor = dimColor,
                            surface = glassSurface,
                            draftText = dayDraft,
                            onDraftChange = onDayDraftChange ?: {},
                            onSubmitTarget = onSubmitTarget,
                            onSubmitPair = onSubmitPair,
                            onSubmitVote = onSubmitVote,
                            onSubmitWhisperReply = onSubmitWhisperReply ?: {},
                            onSubmitText = onSubmitText,
                        )
                    }
                    state.phaseLabel == "广场公聊" && state.running && onAdvancePhase != null -> {
                        ClocktowerFreePublicDock(
                            state = state,
                            night = night,
                            textColor = textColor,
                            dimColor = dimColor,
                            surface = glassSurface,
                            draft = dayDraft,
                            onDraftChange = onDayDraftChange,
                            onSendPublicSpeech = onSendOpenPublicSpeech ?: {},
                            onFireSlayerShot = onFirePublicSlayerShot ?: {},
                            onAdvancePhase = onAdvancePhase,
                        )
                    }
                    !state.spectating && state.selfSeat != null && state.running && onDayDraftChange != null -> {
                        ClocktowerDraftDock(
                            draft = dayDraft,
                            night = night,
                            textColor = textColor,
                            dimColor = dimColor,
                            surface = glassSurface,
                            onDraftChange = onDayDraftChange,
                        )
                    }
                }
            }
        }

        val live = state.live
        val thinkingTimerKey = live?.let { it.seat to it.content.isNotEmpty() }
        val thinkingStartedAtMs = remember(thinkingTimerKey) {
            if (thinkingTimerKey != null) System.currentTimeMillis() else 0L
        }
        val anchor = live?.let { seatAnchors[it.seat] }
        if (live != null &&
            anchor != null &&
            state.isBubbleVisibleForSeat(live.seat) &&
            live.reasoning.isNotBlank()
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

        ClocktowerKeyEventBanner(
            bubbles = state.bubbles,
            night = night,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .pageInsetsTop()
                .padding(top = 56.dp),
        )

        UITableTimeTransition(
            timeOfDay = tableTime,
            finished = state.finished,
            nightTitle = "入夜闭眼",
            duskTitle = "黄昏降临",
            dayTitle = "黎明破晓",
        )
    }

    if (showGrimoire) {
        ClocktowerGrimoireDialog(
            state = state,
            night = night,
            textColor = textColor,
            dimColor = dimColor,
            manualMarks = manualMarks,
            onInspectSeat = { seat ->
                showGrimoire = false
                inspectingSeat = seat
            },
            onDismiss = { showGrimoire = false },
        )
    }

    inspectingSeat?.let { s ->
        val liveSeat = state.seats.firstOrNull { it.seat == s.seat } ?: s
        ClocktowerSeatDossierDialog(
            seat = liveSeat,
            state = state,
            night = night,
            textColor = textColor,
            dimColor = dimColor,
            manualMark = manualMarks[liveSeat.seat],
            onSetMark = { mark ->
                if (mark == null) manualMarks.remove(liveSeat.seat)
                else manualMarks[liveSeat.seat] = mark
            },
            onDismiss = { inspectingSeat = null },
        )
    }
}
