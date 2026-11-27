package com.feature.undercover.route

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.core.ai.probe.ApiCheckState
import com.feature.undercover.engine.HumanTurnRequest
import com.feature.undercover.engine.UndercoverMessage
import com.feature.undercover.engine.UndercoverMsgKind
import com.feature.undercover.engine.UndercoverTable
import com.feature.undercover.game.SpeechLength
import com.feature.undercover.game.TurnLimit
import com.feature.undercover.game.UndercoverPhase
import com.feature.undercover.game.UndercoverRole
import com.feature.undercover.game.UndercoverWinner
import com.feature.undercover.game.UndercoverWordBank
import com.feature.undercover.game.WordCategory
import com.feature.undercover.vm.UndercoverViewModel
import com.ui.undercover.UIUndercoverHistoryScreen
import com.ui.undercover.UIUndercoverReviewScreen
import com.ui.undercover.UIUndercoverSetupScreen
import com.ui.undercover.UIUndercoverTableScreen
import com.ui.undercover.data.UIUndercoverApiState
import com.ui.undercover.data.UIUndercoverBubble
import com.ui.undercover.data.UIUndercoverBubbleKind
import com.ui.undercover.data.UIUndercoverCategory
import com.ui.undercover.data.UIUndercoverChoiceOption
import com.ui.undercover.data.UIUndercoverFriend
import com.ui.undercover.data.UIUndercoverHumanAction
import com.ui.undercover.data.UIUndercoverLiveBubble
import com.ui.undercover.data.UIUndercoverLiveState
import com.ui.undercover.data.UIUndercoverRecord
import com.ui.undercover.data.UIUndercoverReviewState
import com.ui.undercover.data.UIUndercoverRoleKind
import com.ui.undercover.data.UIUndercoverRoundAudit
import com.ui.undercover.data.UIUndercoverSeat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class UndercoverNav { History, Setup, Table, Review }

@Composable
fun UndercoverRoute(
    onExit: () -> Unit,
    viewModel: UndercoverViewModel = viewModel(),
    embeddedInHome: Boolean = false,
    hideTopBar: Boolean = false,
    userAvatarPath: String? = null,
    onPickUserAvatar: () -> Unit = {},
    launchSetupSignal: Int = 0,
    onSubPageChange: (Boolean) -> Unit = {},
) {
    val friends by viewModel.friends.collectAsState()
    val summaries by viewModel.summaries.collectAsState()
    val apiChecks by viewModel.apiChecks.collectAsState()
    val probing by viewModel.probing.collectAsState()
    val starting by viewModel.starting.collectAsState()
    val state by viewModel.state.collectAsState()
    val historyError by viewModel.historyError.collectAsState()
    val setupError by viewModel.setupError.collectAsState()
    val recordView by viewModel.recordView.collectAsState()
    val autoSpeak by viewModel.autoSpeak.collectAsState()
    val speechReady by viewModel.speechReady.collectAsState()
    val revealedIndex by viewModel.revealedIndex.collectAsState()
    val speakingSeat by viewModel.speakingSeat.collectAsState()
    val showThinking by viewModel.showThinking.collectAsState()

    var nav by remember { mutableStateOf(UndercoverNav.History) }
    var pendingEnter by remember { mutableStateOf(false) }
    var resumingId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { viewModel.refresh() }

    LaunchedEffect(launchSetupSignal) {
        if (launchSetupSignal > 0) nav = UndercoverNav.Setup
    }

    LaunchedEffect(state.table, state.running, pendingEnter) {
        if (pendingEnter && state.table != null) {
            nav = UndercoverNav.Table
            pendingEnter = false
            resumingId = null
        }
    }

    LaunchedEffect(historyError) {
        if (historyError != null) resumingId = null
    }

    LaunchedEffect(setupError) {
        if (setupError != null) pendingEnter = false
    }

    val inHistoryRoot = nav == UndercoverNav.History && recordView == null
    LaunchedEffect(inHistoryRoot) {
        onSubPageChange(!inHistoryRoot)
    }

    BackHandler(enabled = !embeddedInHome || !inHistoryRoot) {
        when {
            recordView != null -> viewModel.closeRecord()
            nav == UndercoverNav.Review -> nav = UndercoverNav.Table
            nav == UndercoverNav.Table -> {
                viewModel.leaveTable()
                nav = UndercoverNav.History
            }
            nav == UndercoverNav.Setup -> {
                viewModel.cancelStart()
                pendingEnter = false
                nav = UndercoverNav.History
            }
            else -> onExit()
        }
    }

    val rec = recordView
    if (rec != null) {
        val review = remember(rec) { rec.table.toReviewUi(rec.id) }
        UIUndercoverReviewScreen(review = review, onBack = viewModel::closeRecord)
        return
    }

    when (nav) {
        UndercoverNav.History -> {
            val records = remember(summaries) {
                val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
                summaries.map { s ->
                    UIUndercoverRecord(
                        id = s.id,
                        updatedAtText = fmt.format(Date(s.updatedAt)),
                        finished = s.finished,
                        round = s.round,
                        phaseLabel = phaseLabel(s.phase),
                        winnerLabel = winnerLabel(s.winner),
                        playerCount = s.playerCount,
                        withHuman = s.withHuman,
                        wordPairLabel = if (s.finished) "${s.civilianWord} / ${s.undercoverWord}" else null,
                    )
                }
            }
            UIUndercoverHistoryScreen(
                records = records,
                resumingId = resumingId,
                error = historyError,
                onClearError = viewModel::clearHistoryError,
                onResume = { id ->
                    pendingEnter = true
                    resumingId = id
                    viewModel.resumeGame(id)
                },
                onOpenRecord = viewModel::openRecord,
                onDelete = viewModel::deleteGame,
                onClearFinished = viewModel::clearFinished,
                onNewGame = { nav = UndercoverNav.Setup },
                onBack = onExit,
                embeddedInHome = embeddedInHome,
                hideTopBar = hideTopBar,
                userAvatarPath = userAvatarPath,
                onPickUserAvatar = onPickUserAvatar,
            )
        }

        UndercoverNav.Setup -> {
            val uiFriends = remember(friends, apiChecks) {
                friends.map { f ->
                    val check = apiChecks[f.id]
                    UIUndercoverFriend(
                        id = f.id,
                        name = f.name,
                        role = f.role,
                        modelLabel = "${f.brand} · ${f.model}",
                        avatarPath = f.avatarPath,
                        checkState = when (check?.state) {
                            ApiCheckState.OK -> UIUndercoverApiState.OK
                            ApiCheckState.FAILED -> UIUndercoverApiState.FAILED
                            ApiCheckState.CHECKING -> UIUndercoverApiState.CHECKING
                            null -> UIUndercoverApiState.UNCHECKED
                        },
                        checkMessage = check?.message,
                    )
                }
            }
            val categories = remember {
                WordCategory.entries.map { cat ->
                    UIUndercoverCategory(cat.name, cat.label, UndercoverWordBank.byCategory(cat).size)
                }
            }
            val lengths = remember {
                SpeechLength.entries.map { UIUndercoverChoiceOption(it.name, it.label, it.hint) }
            }
            val limits = remember {
                TurnLimit.entries.map { UIUndercoverChoiceOption(it.name, it.label, "${it.seconds}秒") }
            }
            UIUndercoverSetupScreen(
                friends = uiFriends,
                categories = categories,
                speechLengthOptions = lengths,
                turnLimitOptions = limits,
                probing = probing,
                starting = starting,
                error = setupError,
                onClearError = viewModel::clearSetupError,
                onProbeAll = { viewModel.probeAll(force = true) },
                onStart = { selectedIds, humanPlays, categoryKey, useCustom, civWord, ucWord, ucCount, hasWb, lenKey, limKey, prompt ->
                    pendingEnter = true
                    viewModel.startNewGame(
                        selectedFriendIds = selectedIds,
                        humanPlays = humanPlays,
                        categoryKey = categoryKey,
                        useCustomWords = useCustom,
                        customCivilianWord = civWord,
                        customUndercoverWord = ucWord,
                        undercoverCount = ucCount,
                        includeWhiteboard = hasWb,
                        speechLengthKey = lenKey,
                        turnLimitKey = limKey,
                        customPrompt = prompt,
                    )
                },
                onBack = {
                    viewModel.cancelStart()
                    pendingEnter = false
                    nav = UndercoverNav.History
                },
            )
        }

        UndercoverNav.Table -> {
            val table = state.table
            if (table == null) {
                nav = UndercoverNav.History
                return
            }
            val humanPlayer = table.game.players.firstOrNull { it.isHuman }
            val spectating = humanPlayer == null
            val gateEnabled = autoSpeak && speechReady && !spectating
            val showThoughts = spectating || showThinking || table.game.isFinished

            val visibleTranscript = table.transcript.filterIndexed { index, msg ->
                val gated = !gateEnabled || index <= revealedIndex || table.game.isFinished
                val allowedKind = msg.kind != UndercoverMsgKind.VOTE_THOUGHT || showThoughts
                gated && allowedKind
            }

            val nameMap = table.game.players.associateBy { it.seat }
            val bubbles = visibleTranscript.mapIndexed { idx, msg ->
                msg.toUiBubble(id = "m-$idx-${msg.createdAt}", player = msg.seat?.let { nameMap[it] })
            }

            val live = state.live?.let { lv ->
                val p = nameMap[lv.seat]
                UIUndercoverLiveBubble(
                    seat = lv.seat,
                    speakerName = p?.name ?: "${lv.seat}号",
                    speakerAvatar = p?.avatarPath,
                    content = lv.content,
                    reasoning = if (spectating || showThinking) lv.reasoning else "",
                )
            }

            val humanAction = when (val req = state.humanTurn) {
                is HumanTurnRequest.Speak -> UIUndercoverHumanAction.Speak(req.seat, req.round, req.isPk)
                is HumanTurnRequest.Vote -> UIUndercoverHumanAction.Vote(
                    seat = req.seat,
                    round = req.round,
                    isPk = req.isPk,
                    candidates = req.candidates.mapNotNull { seatNo ->
                        nameMap[seatNo]?.toUiSeat(revealRole = false, speakingSeat = speakingSeat)
                    }
                )
                is HumanTurnRequest.WhiteboardGuess -> UIUndercoverHumanAction.WhiteboardGuess(req.seat, req.round)
                null -> null
            }

            val prog = state.progress
            val statusText = when {
                prog?.seat != null -> "${prog.seat}号 ${nameMap[prog.seat]?.name.orEmpty()} 正在${table.game.phase.label}（${prog.step}/${prog.total}）…"
                prog != null -> "${table.game.phase.label}中…"
                else -> "牌局进行中…"
            }

            val uiLiveState = UIUndercoverLiveState(
                gameId = state.gameId.orEmpty(),
                round = table.game.round,
                phaseLabel = table.game.phase.label,
                statusText = statusText,
                speakingOrderText = table.game.speakingOrder.joinToString(" → ") { "${it}号" },
                seats = table.game.players.map { it.toUiSeat(spectating || table.game.isFinished, speakingSeat) },
                mySeat = humanPlayer?.seat,
                myRoleKind = humanPlayer?.role?.toUiRole(),
                myWord = humanPlayer?.word,
                spectating = spectating,
                finished = table.game.isFinished,
                winnerLabel = table.game.winner?.label,
                civilianWord = if (spectating || table.game.isFinished) table.game.civilianWord else null,
                undercoverWord = if (spectating || table.game.isFinished) table.game.undercoverWord else null,
                bubbles = bubbles,
                liveBubble = live,
                humanAction = humanAction,
                autoSpeak = autoSpeak,
                speechReady = speechReady,
                showThinking = showThinking,
                speechLengthKey = state.speechLength.name,
                turnLimitKey = state.turnLimit.name,
                running = state.running,
                error = state.error,
            )

            UIUndercoverTableScreen(
                live = uiLiveState,
                onExit = {
                    viewModel.leaveTable()
                    nav = UndercoverNav.History
                },
                onToggleSpeak = viewModel::toggleAutoSpeak,
                onToggleThinking = if (spectating) null else viewModel::toggleShowThinking,
                onSubmitSpeech = viewModel::submitHumanSpeech,
                onSubmitVote = viewModel::submitHumanVote,
                onSubmitWhiteboardGuess = viewModel::submitHumanWhiteboardGuess,
                onRetry = viewModel::retryStep,
                onOpenReview = { nav = UndercoverNav.Review },
            )
        }

        UndercoverNav.Review -> {
            val table = state.table
            if (table == null) {
                nav = UndercoverNav.History
                return
            }
            val review = remember(table, state.gameId) {
                table.toReviewUi(state.gameId.orEmpty())
            }
            UIUndercoverReviewScreen(review = review, onBack = { nav = UndercoverNav.Table })
        }
    }
}

private fun phaseLabel(name: String): String =
    UndercoverPhase.entries.firstOrNull { it.name == name }?.label ?: name

private fun winnerLabel(name: String?): String? =
    name?.let { n -> UndercoverWinner.entries.firstOrNull { it.name == n }?.label }

private fun UndercoverRole.toUiRole(): UIUndercoverRoleKind = when (this) {
    UndercoverRole.CIVILIAN -> UIUndercoverRoleKind.CIVILIAN
    UndercoverRole.UNDERCOVER -> UIUndercoverRoleKind.UNDERCOVER
    UndercoverRole.WHITEBOARD -> UIUndercoverRoleKind.WHITEBOARD
}

private fun com.feature.undercover.game.UndercoverPlayer.toUiSeat(
    revealRole: Boolean,
    speakingSeat: Int?,
): UIUndercoverSeat = UIUndercoverSeat(
    seat = seat,
    name = name,
    avatarPath = avatarPath,
    alive = alive,
    isHuman = isHuman,
    isSpeaking = seat == speakingSeat,
    roleLabel = if (revealRole) role.label else "",
    roleKind = if (revealRole) role.toUiRole() else UIUndercoverRoleKind.UNKNOWN,
    word = if (revealRole) word else null,
    eliminatedRound = eliminatedRound,
)

private fun UndercoverMessage.toUiBubble(
    id: String,
    player: com.feature.undercover.game.UndercoverPlayer?,
): UIUndercoverBubble = UIUndercoverBubble(
    id = id,
    round = round,
    seat = seat,
    speakerName = player?.name,
    speakerAvatar = player?.avatarPath,
    kind = when (kind) {
        UndercoverMsgKind.SYSTEM -> UIUndercoverBubbleKind.SYSTEM
        UndercoverMsgKind.SPEECH -> UIUndercoverBubbleKind.SPEECH
        UndercoverMsgKind.PK_SPEECH -> UIUndercoverBubbleKind.PK_SPEECH
        UndercoverMsgKind.VOTE_THOUGHT -> UIUndercoverBubbleKind.THOUGHT
        UndercoverMsgKind.WHITEBOARD_GUESS -> UIUndercoverBubbleKind.WHITEBOARD_GUESS
    },
    text = text,
    reasoning = reasoning,
)

private fun UndercoverTable.toReviewUi(gameId: String): UIUndercoverReviewState {
    val seatMap = game.players.associateBy { it.seat }
    val audits = game.roundResults.map { res ->
        val talliesText = res.tallies.entries
            .sortedByDescending { it.value }
            .joinToString("，") { (seat, cnt) -> "${seat}号:${cnt}票" }
        UIUndercoverRoundAudit(
            round = res.round,
            isPk = res.isPk,
            summary = res.summary,
            talliesText = talliesText,
        )
    }
    return UIUndercoverReviewState(
        gameId = gameId,
        winnerLabel = game.winner?.label ?: "对局结束",
        civilianWord = game.civilianWord,
        undercoverWord = game.undercoverWord,
        categoryLabel = game.category.label,
        playerCount = game.players.size,
        roundsPlayed = game.round,
        tokenSummary = if (totalUsage.total > 0) "本局总计消耗 ${totalUsage.total} Tokens" else "",
        seats = game.players.map { it.toUiSeat(revealRole = true, speakingSeat = null) },
        audits = audits,
        bubbles = transcript.mapIndexed { idx, msg ->
            msg.toUiBubble("rev-$idx", msg.seat?.let { seatMap[it] })
        },
    )
}
