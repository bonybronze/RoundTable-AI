package com.feature.clocktower.route

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.core.ai.probe.ApiCheckState
import com.core.avatar.AvatarCatalog
import com.core.avatar.AvatarSkin
import com.core.table.SeatTiming
import com.core.table.TableTurnLimit
import com.core.table.TableVisibility
import com.feature.clocktower.engine.ClocktowerDirector
import com.feature.clocktower.engine.ClocktowerHumanRequest
import com.feature.clocktower.engine.ClocktowerMessage
import com.feature.clocktower.engine.ClocktowerMsgKind
import com.feature.clocktower.engine.ClocktowerTable
import com.feature.clocktower.game.ClocktowerPhase
import com.feature.clocktower.game.ClocktowerRole
import com.feature.clocktower.game.ClocktowerScript
import com.feature.clocktower.game.ClocktowerSeatProfile
import com.feature.clocktower.game.ClocktowerSetupRules
import com.feature.clocktower.game.ClocktowerTeam
import com.feature.clocktower.vm.ClocktowerViewModel
import com.ui.clocktower.UIClocktowerHistoryScreen
import com.ui.clocktower.UIClocktowerPaceSheet
import com.ui.clocktower.UIClocktowerReviewScreen
import com.ui.clocktower.UIClocktowerSetupScreen
import com.ui.clocktower.UIClocktowerSwapSeatDialog
import com.ui.clocktower.UIClocktowerTableScreen
import com.ui.clocktower.data.UIClocktowerApiState
import com.ui.clocktower.data.UIClocktowerBubble
import com.ui.clocktower.data.UIClocktowerBubbleKind
import com.ui.clocktower.data.UIClocktowerFriend
import com.ui.clocktower.data.UIClocktowerHumanAction
import com.ui.clocktower.data.UIClocktowerLiveBubble
import com.ui.clocktower.data.UIClocktowerManualCheck
import com.ui.clocktower.data.UIClocktowerManualDeal
import com.ui.clocktower.data.UIClocktowerNominationEntry
import com.ui.clocktower.data.UIClocktowerOption
import com.ui.clocktower.data.UIClocktowerPace
import com.ui.clocktower.data.UIClocktowerParticipationMode
import com.ui.clocktower.data.UIClocktowerRecord
import com.ui.clocktower.data.UIClocktowerRetryPrompt
import com.ui.clocktower.data.UIClocktowerReviewState
import com.ui.clocktower.data.UIClocktowerScriptOption
import com.ui.clocktower.data.UIClocktowerScriptRole
import com.ui.clocktower.data.UIClocktowerSeat
import com.ui.clocktower.data.UIClocktowerSeatPace
import com.ui.clocktower.data.UIClocktowerSwapCandidate
import com.ui.clocktower.data.UIClocktowerTableState
import com.ui.clocktower.data.UIClocktowerTeam
import com.ui.clocktower.data.UIClocktowerTimeOfDay
import com.ui.clocktower.data.UIClocktowerTurnLimit
import com.ui.clocktower.data.UIClocktowerWaiting
import com.ui.clocktower.data.UIClocktowerWhisperPair
import com.ui.clocktower.data.formatClocktowerSpent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ClocktowerNav { History, Setup, Table, Review }

@Composable
fun ClocktowerRoute(
    onExit: () -> Unit,
    viewModel: ClocktowerViewModel = viewModel(),
    userAvatarPath: String? = null,
    launchSetupSignal: Int = 0,
) {
    val friends by viewModel.friends.collectAsState()
    val summaries by viewModel.summaries.collectAsState()
    val apiChecks by viewModel.apiChecks.collectAsState()
    val probeProgress by viewModel.probeProgress.collectAsState()
    val probing by viewModel.probing.collectAsState()
    val starting by viewModel.starting.collectAsState()
    val state by viewModel.state.collectAsState()
    val retryPrompt by viewModel.retryPrompt.collectAsState()
    val historyError by viewModel.historyError.collectAsState()
    val setupError by viewModel.setupError.collectAsState()
    val recordView by viewModel.recordView.collectAsState()
    val autoSpeak by viewModel.autoSpeak.collectAsState()
    val speechReady by viewModel.speechReady.collectAsState()
    val speakingSeat by viewModel.speakingSeat.collectAsState()
    val speechBusy by viewModel.speechBusy.collectAsState()
    val showThinking by viewModel.showThinking.collectAsState()
    val personaOn by viewModel.personaOn.collectAsState()
    val bubbleVisible by viewModel.bubbleVisible.collectAsState()
    val seatThinking by viewModel.seatThinking.collectAsState()
    val pacingLimit by viewModel.pacingLimit.collectAsState()
    val pacingThinkingOff by viewModel.pacingThinkingOff.collectAsState()
    val pacingPublicThinkingOff by viewModel.pacingPublicThinkingOff.collectAsState()
    val pacingTimings by viewModel.pacingTimings.collectAsState()
    val dayDraft by viewModel.dayDraft.collectAsState()
    val context = LocalContext.current
    val catalogVersion by AvatarCatalog.version.collectAsState()
    val live2dSkins by produceState(initialValue = emptyList<AvatarSkin>(), context, catalogVersion) {
        value = withContext(Dispatchers.IO) { AvatarCatalog.all(context) }
    }
    val skinPaths = remember(friends, live2dSkins) {
        friends.associate { friend ->
            val explicitId = friend.live2dSkinId?.takeIf { it.isNotBlank() }
            val path = explicitId?.let { id ->
                AvatarCatalog.resolve(live2dSkins, id)?.modelPath
            }
            friend.id to path
        }
    }

    var nav by remember { mutableStateOf(ClocktowerNav.History) }
    var pendingEnter by remember { mutableStateOf(false) }
    var showPaceSheet by remember { mutableStateOf(false) }
    var paceInitialTab by remember { mutableIntStateOf(0) }
    var swappingSeat by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(Unit) { viewModel.refresh() }
    LaunchedEffect(launchSetupSignal) {
        if (launchSetupSignal > 0) nav = ClocktowerNav.Setup
    }
    LaunchedEffect(state.table, state.running, pendingEnter) {
        if (pendingEnter && state.table != null) {
            nav = ClocktowerNav.Table
            pendingEnter = false
        }
    }
    LaunchedEffect(recordView) {
        if (recordView != null) nav = ClocktowerNav.Review
    }

    val handleBack: () -> Unit = {
        when {
            swappingSeat != null -> swappingSeat = null
            showPaceSheet -> showPaceSheet = false
            nav == ClocktowerNav.Review -> {
                viewModel.closeRecord()
                nav = if (state.table != null) ClocktowerNav.Table else ClocktowerNav.History
            }
            nav == ClocktowerNav.Table -> {
                showPaceSheet = false
                swappingSeat = null
                viewModel.leaveTable()
                nav = ClocktowerNav.History
            }
            nav == ClocktowerNav.Setup -> nav = ClocktowerNav.History
            else -> onExit()
        }
    }
    BackHandler(onBack = handleBack)

    when (nav) {
        ClocktowerNav.History -> UIClocktowerHistoryScreen(
            records = summaries.map { s ->
                UIClocktowerRecord(
                    id = s.id,
                    updatedAtText = formatTime(s.updatedAt),
                    finished = s.finished,
                    day = s.day,
                    phaseLabel = s.phase,
                    winnerLabel = when (s.winner) {
                        "GOOD" -> "善良阵营胜"
                        "EVIL" -> "邪恶阵营胜"
                        else -> null
                    },
                    playerCount = s.playerCount,
                    withHuman = s.withHuman,
                )
            },
            error = historyError,
            onBack = onExit,
            onNewGame = { nav = ClocktowerNav.Setup },
            onResume = { id ->
                pendingEnter = true
                viewModel.resumeGame(id)
            },
            onOpenReview = { id -> viewModel.openRecord(id) },
            onDelete = viewModel::deleteGame,
            onClearFinished = viewModel::clearFinished,
            onDismissError = viewModel::clearHistoryError,
        )

        ClocktowerNav.Setup -> UIClocktowerSetupScreen(
            friends = friends.map { f ->
                val ck = apiChecks[f.id]
                val st = when (ck?.state) {
                    ApiCheckState.OK -> UIClocktowerApiState.OK
                    ApiCheckState.FAILED -> UIClocktowerApiState.FAILED
                    ApiCheckState.CHECKING -> UIClocktowerApiState.CHECKING
                    else -> UIClocktowerApiState.UNCHECKED
                }
                UIClocktowerFriend(
                    id = f.id,
                    name = f.name,
                    role = f.role,
                    modelLabel = "${f.brand} · ${f.model}",
                    vendor = f.company.ifBlank { f.brand }.trim(),
                    avatarPath = f.avatarPath,
                    checkState = st,
                    checkMessage = ck?.message,
                )
            },
            turnLimits = listOf(
                UIClocktowerOption("FAST", "快速 (30s/60s)", ""),
                UIClocktowerOption("STANDARD", "标准 (60s/90s)", ""),
                UIClocktowerOption("RELAXED", "宽松 (120s/150s)", ""),
                UIClocktowerOption("UNLIMITED", "不限时", ""),
            ),
            scripts = remember {
                ClocktowerScript.entries.map { sc ->
                    val requiredRoles = ClocktowerSetupRules.storytellerRequiredRolesFor(sc)
                    UIClocktowerScriptOption(
                        key = sc.name,
                        name = sc.zhName,
                        badge = sc.badge,
                        tagline = sc.tagline,
                        roleCount = ClocktowerSetupRules.rolesFor(sc).size,
                        requiresStoryteller = false,
                        storytellerRequiredRoleNames = requiredRoles.map { it.zhName },
                    )
                }
            },
            rolePreferencesForScript = { scriptKey ->
                val script = ClocktowerScript.entries.firstOrNull { it.name == scriptKey } ?: ClocktowerScript.TROUBLE_BREWING
                ClocktowerSetupRules.rolePreferencesFor(script).map { (k, label) ->
                    val role = ClocktowerRole.entries.firstOrNull { it.name == k }
                    UIClocktowerOption(
                        key = k,
                        label = label,
                        hint = role?.storytellerRequirementReason.orEmpty(),
                        requiresStoryteller = role?.requiresStoryteller == true,
                    )
                }
            },
            distributionSummaryForCount = { count ->
                val d = ClocktowerSetupRules.baseDistribution(count)
                "镇民 ${d.townsfolk} / 外来者 ${d.outsiders} / 爪牙 ${d.minions} / 恶魔 ${d.demons}"
            },
            scriptRolesForScript = { scriptKey ->
                val script = ClocktowerScript.entries.firstOrNull { it.name == scriptKey } ?: ClocktowerScript.TROUBLE_BREWING
                ClocktowerSetupRules.rolesFor(script).map { it.toUiScriptRole() }
            },
            validateManualRoles = { scriptKey, roleKeys ->
                val script = ClocktowerScript.entries.firstOrNull { it.name == scriptKey } ?: ClocktowerScript.TROUBLE_BREWING
                if (roleKeys.size !in ClocktowerSetupRules.MIN_PLAYERS..ClocktowerSetupRules.MAX_PLAYERS) {
                    UIClocktowerManualCheck(valid = true, summary = "")
                } else {
                    val roles = roleKeys.mapNotNull { k -> ClocktowerRole.entries.firstOrNull { it.name == k } }
                    if (roles.size != roleKeys.size) {
                        UIClocktowerManualCheck(valid = false, summary = "", error = "存在未知角色")
                    } else {
                        val check = ClocktowerSetupRules.validateManualDistribution(roles, script)
                        val e = check.expectedDistribution
                        val modTag = when {
                            ClocktowerRole.BARON in roles -> "（含男爵调平）"
                            ClocktowerRole.FANG_GU in roles -> "（含方古+1外来）"
                            ClocktowerRole.VIGORMORTIS in roles -> "（含亡骨魔-1外来）"
                            ClocktowerRole.GODFATHER in roles -> "（含教父±1外来）"
                            else -> ""
                        }
                        UIClocktowerManualCheck(
                            valid = check.valid,
                            summary = "目标配比$modTag：镇民 ${e.townsfolk} / 外来 ${e.outsiders} / 爪牙 ${e.minions} / 恶魔 ${e.demons}",
                            error = check.error,
                        )
                    }
                }
            },
            randomizeManualRoles = { scriptKey, friendIds, lockedRolesByFriendId ->
                val script = ClocktowerScript.entries.firstOrNull { it.name == scriptKey } ?: ClocktowerScript.TROUBLE_BREWING
                if (friendIds.size in ClocktowerSetupRules.MIN_PLAYERS..ClocktowerSetupRules.MAX_PLAYERS) {
                    val profiles = friendIds.mapIndexed { idx, fid ->
                        ClocktowerSeatProfile(friendId = fid, name = "${idx + 1}号", isHuman = false)
                    }
                    val lockedBySeat = friendIds.withIndex().mapNotNull { (idx, fid) ->
                        val roleKey = lockedRolesByFriendId[fid] ?: return@mapNotNull null
                        val role = ClocktowerRole.entries.firstOrNull { it.name == roleKey } ?: return@mapNotNull null
                        (idx + 1) to role
                    }.toMap()
                    val dealt = ClocktowerSetupRules.dealWithLocks(
                        roster = profiles,
                        lockedRolesBySeat = lockedBySeat,
                        script = script,
                        allowStorytellerRoles = true,
                    )
                    val rolesMap = dealt.players.associate { p -> p.friendId to p.trueRole.name }
                    val drunkPlayer = dealt.players.firstOrNull { it.trueRole == ClocktowerRole.DRUNK }
                    val lunaticPlayer = dealt.players.firstOrNull { it.trueRole == ClocktowerRole.LUNATIC }
                    UIClocktowerManualDeal(
                        rolesByFriendId = rolesMap,
                        drunkApparentRoleKey = drunkPlayer?.apparentRole?.name,
                        lunaticApparentRoleKey = lunaticPlayer?.apparentRole?.name,
                        redHerringSeat = dealt.redHerringSeat,
                        goodTwinSeat = dealt.goodTwinSeat,
                        grandmotherChildSeat = dealt.grandmotherChildSeat,
                    )
                } else {
                    UIClocktowerManualDeal()
                }
            },
            probing = probing,
            probeCompleted = probeProgress.completed,
            probeTotal = probeProgress.total,
            starting = starting,
            speechOn = autoSpeak,
            speechReady = speechReady,
            personaOn = personaOn,
            error = setupError,
            onBack = { nav = ClocktowerNav.History },
            onProbeAll = { viewModel.probeAll(true) },
            onCancelProbe = viewModel::cancelProbe,
            onCancelStart = viewModel::cancelStart,
            onDismissError = viewModel::clearSetupError,
            onSpeechChange = viewModel::setAutoSpeak,
            onPersonaOnChange = viewModel::setPersonaOn,
            onStart = { selectedIds, mode, scriptKey, limitKey, forcedRoleKey, customPrompt, manualDeal ->
                pendingEnter = true
                viewModel.startNewGame(
                    selectedFriendIds = selectedIds,
                    humanPlays = mode == UIClocktowerParticipationMode.PLAYER,
                    turnLimitKey = limitKey,
                    forcedRoleKey = forcedRoleKey,
                    customPrompt = customPrompt,
                    humanStoryteller = mode == UIClocktowerParticipationMode.STORYTELLER,
                    manualRolesByFriendId = manualDeal?.rolesByFriendId.orEmpty(),
                    drunkApparentRoleKey = manualDeal?.drunkApparentRoleKey,
                    lunaticApparentRoleKey = manualDeal?.lunaticApparentRoleKey,
                    redHerringSeat = manualDeal?.redHerringSeat,
                    goodTwinSeat = manualDeal?.goodTwinSeat,
                    grandmotherChildSeat = manualDeal?.grandmotherChildSeat,
                    scriptKey = scriptKey,
                )
            },
        )

        ClocktowerNav.Table -> {
            val table = state.table
            if (table == null) {
                LaunchedEffect(Unit) { nav = ClocktowerNav.History }
                return
            }
            val modelByFriendId = remember(friends) { friends.associate { it.id to it.model } }
            val uiTable = mapTableState(
                table = table,
                gameId = state.gameId,
                progress = state.progress,
                live = state.live,
                humanReq = state.humanRequest,
                retry = retryPrompt?.let { UIClocktowerRetryPrompt(it.seat, it.message, it.attempt) },
                running = state.running,
                finished = state.finished,
                error = state.error,
                autoSpeak = autoSpeak,
                speechReady = speechReady,
                showThinking = showThinking,
                bubbleVisible = bubbleVisible,
                speakingSeat = speakingSeat,
                speechBusy = speechBusy,
                decisionSeconds = pacingLimit.decisionSeconds,
                speechSeconds = pacingLimit.speechSeconds,
                userAvatarPath = userAvatarPath,
                modelByFriendId = modelByFriendId,
                skinPaths = skinPaths,
            )
            Box(modifier = Modifier.fillMaxSize()) {
                UIClocktowerTableScreen(
                    state = uiTable,
                    onBack = handleBack,
                    onToggleAutoSpeak = viewModel::toggleAutoSpeak,
                    onToggleShowThinking = viewModel::toggleShowThinking,
                    onHideThinkingBubble = { seat -> viewModel.setBubbleVisible(seat, false) },
                    onNudgeThinking = viewModel::nudgeThinking,
                    onOpenReview = {
                        val gid = state.gameId
                        if (gid != null) viewModel.openRecord(gid)
                    },
                    onRetryDecision = viewModel::resolveRetry,
                    onOpenSettings = {
                        paceInitialTab = 0
                        showPaceSheet = true
                    },
                    onOpenSeatSwapSettings = {
                        paceInitialTab = 1
                        showPaceSheet = true
                    },
                    onSwapRetrySeat = { seat -> swappingSeat = seat },
                    dayDraft = dayDraft,
                    onDayDraftChange = viewModel::updateDraft,
                    onSubmitTarget = viewModel::submitHumanTarget,
                    onSubmitPair = viewModel::submitHumanPair,
                    onSubmitVote = viewModel::submitHumanVote,
                    onSubmitWhisperReply = viewModel::submitHumanWhisperReply,
                    onSubmitText = viewModel::submitHumanText,
                    onAdvancePhase = viewModel::advancePhaseEarly,
                    onSendOpenPublicSpeech = viewModel::sendOpenPublicSpeech,
                    onFirePublicSlayerShot = viewModel::firePublicSlayerShot,
                )
                if (showPaceSheet) {
                    val pace = buildClocktowerPace(
                        table = table,
                        finished = state.finished,
                        running = state.running,
                        limit = pacingLimit,
                        thinkingOff = pacingThinkingOff,
                        publicThinkingOff = pacingPublicThinkingOff,
                        timings = pacingTimings,
                        seatThinking = seatThinking,
                        bubbleVisible = bubbleVisible,
                        showThinking = showThinking,
                        modelByFriendId = modelByFriendId,
                        userAvatarPath = userAvatarPath,
                    )
                    val observerOrEnded = uiTable.spectating || uiTable.isStoryteller || state.finished
                    UIClocktowerPaceSheet(
                        pace = pace,
                        onLimitChange = { uiLim ->
                            viewModel.setTurnLimit(uiLim.name)
                        },
                        onToggleThinking = viewModel::setSeatThinking,
                        speechOn = autoSpeak,
                        speechReady = speechReady,
                        onSpeechChange = viewModel::setAutoSpeak,
                        bubbleOn = uiTable.effectiveShowThinking,
                        bubbleToggleEnabled = !observerOrEnded,
                        onBubbleChange = viewModel::setShowThinking,
                        onSeatBubbleChange = viewModel::setBubbleVisible,
                        onRequestSwapSeat = if (!state.finished) {
                            { seat ->
                                showPaceSheet = false
                                swappingSeat = seat
                            }
                        } else null,
                        initialTab = paceInitialTab,
                        onDismiss = { showPaceSheet = false },
                    )
                }
                swappingSeat?.let { targetSeat ->
                    val oldPlayer = table.game.findPlayer(targetSeat)
                    val usedIds = table.game.players.filter { !it.isHuman }.map { it.friendId }.toSet()
                    val candidates = friends.filter { it.id !in usedIds }.map { f ->
                        UIClocktowerSwapCandidate(
                            id = f.id,
                            name = f.name,
                            model = "${f.brand} · ${f.model}",
                            reachable = apiChecks[f.id]?.state == ApiCheckState.OK,
                        )
                    }
                    UIClocktowerSwapSeatDialog(
                        seat = targetSeat,
                        oldName = oldPlayer?.name ?: "${targetSeat}号",
                        oldModel = oldPlayer?.let { modelByFriendId[it.friendId] }.orEmpty(),
                        candidates = candidates,
                        onConfirm = { newFriendId ->
                            viewModel.swapSeatInGame(targetSeat, newFriendId)
                            swappingSeat = null
                        },
                        onDismiss = { swappingSeat = null },
                    )
                }
            }
        }

        ClocktowerNav.Review -> {
            val rec = recordView
            if (rec == null) {
                LaunchedEffect(Unit) { nav = ClocktowerNav.History }
                return
            }
            val modelByFriendId = remember(friends) { friends.associate { it.id to it.model } }
            UIClocktowerReviewScreen(
                review = mapReviewState(rec.id, rec.table, userAvatarPath, modelByFriendId),
                onBack = handleBack,
            )
        }
    }
}

private fun mapTableState(
    table: ClocktowerTable,
    gameId: String?,
    progress: com.feature.clocktower.engine.ClocktowerProgress?,
    live: com.feature.clocktower.engine.ClocktowerLive?,
    humanReq: ClocktowerHumanRequest?,
    retry: UIClocktowerRetryPrompt?,
    running: Boolean,
    finished: Boolean,
    error: String?,
    autoSpeak: Boolean,
    speechReady: Boolean,
    showThinking: Boolean,
    bubbleVisible: Map<Int, Boolean>,
    speakingSeat: Int?,
    speechBusy: Boolean,
    decisionSeconds: Int,
    speechSeconds: Int,
    userAvatarPath: String?,
    modelByFriendId: Map<String, String>,
    skinPaths: Map<String, String?>,
): UIClocktowerTableState {
    val game = table.game
    val humanPlayer = game.players.firstOrNull { it.isHuman }
    val humanSeat = humanPlayer?.seat
    val observerOrEnded = humanSeat == null || finished
    val effectiveShowThinking = observerOrEnded || showThinking
    val maskNightActor = !observerOrEnded && game.phase.isNight && !showThinking
    val canRevealActor: (Int?) -> Boolean = { seat ->
        !maskNightActor || seat == humanSeat
    }

    val progressLabel = progress?.let { p ->
        val showSeat = canRevealActor(p.seat)
        val seatTag = p.seat?.takeIf { showSeat }?.let { " · $it 号" }.orEmpty()
        val noteTag = if (maskNightActor && p.seat != humanSeat) "" else p.note?.let { " · $it" }.orEmpty()
        "${p.phase.label}$seatTag$noteTag"
    }.orEmpty()

    val visibleLive = live?.takeIf { canRevealActor(it.seat) }
    val visibleSpeakingSeat = speakingSeat?.takeIf { canRevealActor(it) }
    val activeRoomSeats = if (
        game.phase == ClocktowerPhase.DAY_WHISPER &&
        progress?.phase == ClocktowerPhase.DAY_WHISPER &&
        progress.seats.size >= 2
    ) {
        progress.seats
    } else {
        emptyList()
    }
    val activePairSeats = if (activeRoomSeats.size == 2) {
        activeRoomSeats[0] to activeRoomSeats[1]
    } else {
        null
    }
    val canSeeActiveWhisper = activeRoomSeats.isEmpty() ||
        observerOrEnded ||
        humanSeat in activeRoomSeats
    val activeWhisperPair = activePairSeats?.let { (a, b) ->
        val pa = game.findPlayer(a)
        val pb = game.findPlayer(b)
        UIClocktowerWhisperPair(
            seatA = a,
            nameA = pa?.name ?: "${a}号",
            avatarA = if (pa?.isHuman == true) userAvatarPath else pa?.avatarPath,
            seatB = b,
            nameB = pb?.name ?: "${b}号",
            avatarB = if (pb?.isHuman == true) userAvatarPath else pb?.avatarPath,
            canSeeContent = canSeeActiveWhisper,
        )
    }

    val uiSeats = game.players.sortedBy { it.seat }.map { p ->
        val canSeeRole = observerOrEnded ||
            p.seat == humanSeat ||
            (humanPlayer.isEvil && p.isEvil)
        val apparent = if (canSeeRole) p.apparentRole.zhName else ""
        val trueRole = if (observerOrEnded) p.effectiveRole.zhName else apparent
        val uiTeam = if (canSeeRole) p.effectiveRole.team.toUiTeam() else UIClocktowerTeam.UNKNOWN
        val isKnownEvil = !observerOrEnded && humanPlayer?.isEvil == true && p.isEvil && p.seat != humanSeat
        val actorHighlighted = visibleSpeakingSeat == p.seat ||
            visibleLive?.seat == p.seat ||
            (progress?.seat == p.seat && canRevealActor(p.seat))
        val whisperPartner = when {
            activeRoomSeats.size < 2 || p.seat !in activeRoomSeats -> null
            humanSeat != null && p.seat == humanSeat -> activeRoomSeats.firstOrNull { it != humanSeat }
            p.seat == activeRoomSeats.first() -> activeRoomSeats[1]
            else -> activeRoomSeats.first()
        }
        p.toUiSeat(
            game = game,
            userAvatarPath = userAvatarPath,
            modelByFriendId = modelByFriendId,
            skinModelPath = if (p.isHuman) null else skinPaths[p.friendId],
            actorHighlighted = actorHighlighted,
            whisperPartner = whisperPartner,
            isKnownEvilMate = isKnownEvil,
            apparentRole = apparent,
            trueRole = trueRole,
            ability = roleAbilityForSeat(p, canSeeRole = canSeeRole, observerOrEnded = observerOrEnded),
            team = uiTeam,
            revealSecrets = observerOrEnded,
            isOnTheBlock = !game.isFinished && !game.phase.isNight && !game.executedToday && game.onTheBlockSeat == p.seat,
        )
    }

    val visibleMessages = if (observerOrEnded) table.transcript else table.transcriptFor(humanSeat!!)
    val uiBubbles = visibleMessages.mapIndexed { idx, msg -> msg.toUiBubble(idx, game, userAvatarPath) }

    val selfNotes = buildList {
        humanPlayer?.let { hp ->
            add(hp.apparentRole.abilitySummary)
            if (hp.isEvil) {
                val mates = game.players.filter { it.isEvil && it.seat != hp.seat }
                    .joinToString("、") { "${it.seat}号(${it.effectiveRole.zhName})" }
                add("队友：${mates.ifBlank { "无" }}")
                if (game.demonBluffs.isNotEmpty()) {
                    add("伪装：${game.demonBluffs.joinToString("、") { it.zhName }}")
                }
            }
            hp.butlerMasterSeat?.let { add("主人：${it}号") }
            if (!hp.alive) add(if (!hp.ghostVoteUsed) "幽灵票可用" else "幽灵票已耗尽")
        }
    }

    val selfBanner = when {
        game.humanStoryteller -> "你正在扮演【说书人】：可俯瞰全盘魔典，并在夜间审核与修改发给玩家的信息"
        else -> humanPlayer?.let { hp ->
            val role = hp.apparentRole
            val evilNotice = if (hp.isEvil) {
                val mates = game.players.filter { it.isEvil && it.seat != hp.seat }
                    .joinToString("、") { "${it.seat}号(${it.effectiveRole.zhName})" }
                val bluffStr = if (game.demonBluffs.isNotEmpty()) {
                    " ｜ 伪装：${game.demonBluffs.joinToString("、") { it.zhName }}"
                } else ""
                " ｜ 队友：${mates.ifBlank { "无" }}$bluffStr"
            } else ""
            "你的身份：【${role.zhName}】(${role.team.label}) · ${role.abilitySummary}$evilNotice"
        }
    }

    val bluffsText = if ((observerOrEnded || humanPlayer?.isEvil == true) && game.demonBluffs.isNotEmpty()) {
        "恶魔不在场伪装角色：${game.demonBluffs.joinToString("、") { it.zhName }}"
    } else null

    val dist = if (game.players.size in ClocktowerSetupRules.MIN_PLAYERS..ClocktowerSetupRules.MAX_PLAYERS) {
        val d = ClocktowerSetupRules.baseDistribution(game.players.size)
        "${game.players.size} 人标准配比：镇民 ${d.townsfolk} / 外来者 ${d.outsiders} / 爪牙 ${d.minions} / 恶魔 ${d.demons}（受角色外来者修正影响）"
    } else ""

    val scriptRoles = ClocktowerSetupRules.rolesFor(game.script).map { it.toUiScriptRole() }

    val nominationEntries = game.nominations.map { n ->
        UIClocktowerNominationEntry(
            day = n.day,
            nominatorSeat = n.nominatorSeat,
            nomineeSeat = n.nomineeSeat,
            yesVoters = n.yesVoters,
            requiredVotes = n.requiredVotes,
            putOnBlock = n.putOnBlock,
            virginTriggered = n.virginTriggered,
        )
    }

    val uiHuman = humanReq?.let { req ->
        val seatMap = uiSeats.associateBy { it.seat }
        when (req) {
            is ClocktowerHumanRequest.NightTarget -> UIClocktowerHumanAction.PickTarget(
                title = req.title,
                subtitle = req.role.abilitySummary,
                allowPass = false,
                targets = req.validTargets.mapNotNull { seatMap[it] },
            )
            is ClocktowerHumanRequest.NightPair -> UIClocktowerHumanAction.PickPair(
                title = "占卜师：选择两名查验玩家",
                targets = req.validTargets.mapNotNull { seatMap[it] },
            )
            is ClocktowerHumanRequest.WhisperPick -> UIClocktowerHumanAction.PickTarget(
                title = req.titleOverride ?: "白天私聊：挑选一位悄悄话对象",
                subtitle = req.subtitleOverride ?: "对方将看到你发出的私聊消息，其余座位完全不可见",
                allowPass = true,
                targets = req.candidates.mapNotNull { seatMap[it] },
            )
            is ClocktowerHumanRequest.WhisperSay -> UIClocktowerHumanAction.Speak(
                title = "悄悄话 · 第${req.turnRound}/${ClocktowerDirector.WHISPER_ROOM_MAX_ROUNDS}轮 → ${req.roomDesc ?: "${req.partnerSeat}号 ${req.partnerName}"}",
                hint = if (req.canEndRoom) "输入第 ${req.turnRound} 轮私聊内容，或点结束密室" else "输入私聊内容（旁人听不到）",
                endRoomLabel = if (req.canEndRoom) "结束密室" else null,
                endRoomValue = if (req.canEndRoom) ClocktowerDirector.WHISPER_END_TOKEN else null,
            )
            is ClocktowerHumanRequest.WhisperInviteConfirm -> UIClocktowerHumanAction.WhisperInviteConfirm(
                inviterSeat = req.inviterSeat,
                inviterName = req.inviterName,
                promptTitle = req.promptTitle,
                promptBody = req.promptBody,
                acceptLabel = req.acceptLabel,
                declineLabel = req.declineLabel,
            )
            is ClocktowerHumanRequest.SlayerShot -> UIClocktowerHumanAction.PickTarget(
                title = "猎手：是否发动全局唯一一次开枪？",
                subtitle = "若目标为小恶魔将直接死亡",
                allowPass = true,
                targets = req.candidates.mapNotNull { seatMap[it] },
            )
            is ClocktowerHumanRequest.PublicSpeech -> UIClocktowerHumanAction.Speak(
                title = if (req.phase == ClocktowerPhase.DAY_VOTE) "处决台陈词与辩护" else "第 ${req.day} 天广场公开发言",
                hint = req.promptHint ?: "发表你的信息、怀疑或对跳逻辑",
            )
            is ClocktowerHumanRequest.Nomination -> UIClocktowerHumanAction.PickTarget(
                title = "提名阶段（可选）：是否提名一名玩家？",
                subtitle = "不强制每人提名，没怀疑对象可直接点「不提名 / 跳过」（若对方是【贞洁者】且你是镇民会立刻触发神迹处决）",
                allowPass = true,
                passLabel = "不提名 / 跳过",
                targets = req.nominees.mapNotNull { seatMap[it] },
            )
            is ClocktowerHumanRequest.ClockwiseVote -> UIClocktowerHumanAction.ClockwiseVote(
                nominatorSeat = req.nominatorSeat,
                nomineeSeat = req.nomineeSeat,
                yesSoFar = req.yesSoFar,
                requiredVotes = req.requiredVotes,
                isGhostVote = req.isGhostVote,
                mustAbstainByButler = req.mustAbstainByButler,
            )
            is ClocktowerHumanRequest.StorytellerInfo -> {
                val targetPlayer = game.findPlayer(req.seat)
                UIClocktowerHumanAction.StorytellerInfo(
                    seat = req.seat,
                    targetName = req.targetName,
                    targetAvatarPath = targetPlayer?.avatarPath,
                    roleTitle = req.roleTitle,
                    teamLabel = req.teamLabel,
                    team = targetPlayer?.effectiveRole?.team?.toUiTeam() ?: UIClocktowerTeam.UNKNOWN,
                    abilitySummary = req.abilitySummary,
                    statusSummary = req.statusSummary,
                    isHealthyAndSober = req.isHealthyAndSober,
                    contextSummary = req.contextSummary,
                    suggestedInfo = req.suggestedInfo,
                    alertBanner = req.alertBanner,
                )
            }
            is ClocktowerHumanRequest.StorytellerTargetPick -> UIClocktowerHumanAction.PickTarget(
                title = req.title,
                subtitle = req.subtitle,
                allowPass = req.allowPass,
                targets = req.validTargets.mapNotNull { seatMap[it] },
                isStorytellerPick = true,
                alertBanner = req.alertBanner,
            )
        }
    }

    val liveBubble = visibleLive?.let { l ->
        val p = game.findPlayer(l.seat)
        val allowReasoning = bubbleVisible[l.seat] ?: effectiveShowThinking
        val maskWhisperText = game.phase == ClocktowerPhase.DAY_WHISPER &&
            activeRoomSeats.isNotEmpty() &&
            !canSeeActiveWhisper
        UIClocktowerLiveBubble(
            seat = l.seat,
            speakerName = p?.name ?: "${l.seat}号",
            speakerAvatar = if (p?.isHuman == true) userAvatarPath else p?.avatarPath,
            content = if (maskWhisperText) "" else l.text,
            reasoning = if (allowReasoning) l.reasoning else "",
            isDecision = l.isDecision,
            inputTokens = l.usage.input,
            outputTokens = l.usage.output,
            estimatedTokens = false,
        )
    }

    val waitingState = if (running && humanReq == null && progress != null) {
        if (maskNightActor && progress.seat != humanSeat) {
            UIClocktowerWaiting(
                key = "day-${game.day}-night-masked",
                seat = null,
                speakerName = null,
                speakerAvatar = null,
                actionLabel = "入夜闭眼，暗流涌动中…",
                maskedNight = true,
                done = 0,
                total = 0,
                pendingSeats = emptyList(),
                limitSeconds = decisionSeconds,
            )
        } else {
            val wp = progress.seat?.let { game.findPlayer(it) }
            val stepLimit = when {
                progress.phase == ClocktowerPhase.DAY_PUBLIC -> speechSeconds
                else -> decisionSeconds
            }
            UIClocktowerWaiting(
                key = "${progress.day}-${progress.phase}-${progress.seat}-${progress.step}-${progress.note}",
                seat = progress.seat,
                speakerName = wp?.name,
                speakerAvatar = if (wp?.isHuman == true) userAvatarPath else wp?.avatarPath,
                actionLabel = progress.note ?: progress.phase.label,
                maskedNight = false,
                done = progress.step,
                total = progress.total,
                pendingSeats = progress.seats,
                limitSeconds = stepLimit,
            )
        }
    } else null

    val timeOfDay = when {
        finished -> UIClocktowerTimeOfDay.DAY
        game.phase == ClocktowerPhase.DUSK_EXECUTION -> UIClocktowerTimeOfDay.DUSK
        game.phase.isNight -> UIClocktowerTimeOfDay.NIGHT
        else -> UIClocktowerTimeOfDay.DAY
    }

    val canAdvancePhase = running && !finished &&
        (
            game.phase == ClocktowerPhase.DAY_WHISPER ||
                game.phase == ClocktowerPhase.DAY_PUBLIC ||
                game.phase == ClocktowerPhase.DAY_NOMINATION
            )
    val canSlayerShootInPublic = running && !finished &&
        game.phase == ClocktowerPhase.DAY_PUBLIC &&
        humanPlayer != null &&
        humanPlayer.alive &&
        humanPlayer.apparentRole == ClocktowerRole.SLAYER &&
        !humanPlayer.slayerUsed
    val slayerTargets = if (canSlayerShootInPublic) {
        uiSeats.filter { it.alive && it.seat != humanSeat }
    } else {
        emptyList()
    }

    return UIClocktowerTableState(
        gameId = gameId,
        day = game.day,
        phaseLabel = game.phase.label,
        progressLabel = progressLabel,
        isNight = game.phase.isNight && !finished,
        timeOfDay = timeOfDay,
        spectating = humanSeat == null && !game.humanStoryteller,
        isStoryteller = game.humanStoryteller,
        selfSeat = humanSeat,
        selfRoleLabel = humanPlayer?.apparentRole?.zhName,
        selfTeamLabel = humanPlayer?.apparentRole?.team?.label,
        selfIsEvil = humanPlayer?.isEvil == true,
        selfNotePills = selfNotes,
        winnerLabel = game.winner?.label,
        winReason = game.winReason,
        onTheBlockSeat = if (game.isFinished || game.phase.isNight || game.executedToday) null else game.onTheBlockSeat,
        onTheBlockVotes = if (game.isFinished || game.phase.isNight || game.executedToday) 0 else game.onTheBlockVotes,
        requiredVotes = game.requiredVotesToExecute,
        activeWhisperPair = activeWhisperPair,
        whisperPairsToday = game.whisperPairsToday,
        whisperRoomGroupsToday = game.whisperRoomsToday,
        deadlineMs = progress?.deadlineMs,
        activeWhisperRooms = progress?.activePairs ?: emptyList(),
        activeWhisperGroups = progress?.activeRooms ?: emptyList(),
        canAdvancePhase = canAdvancePhase,
        canSlayerShootInPublic = canSlayerShootInPublic,
        slayerTargets = slayerTargets,
        seats = uiSeats,
        bubbles = uiBubbles,
        live = liveBubble,
        waiting = waitingState,
        humanAction = uiHuman,
        retryPrompt = retry,
        demonBluffsText = bluffsText,
        selfRoleBanner = selfBanner,
        scriptRoles = scriptRoles,
        scriptTitle = game.script.zhName,
        distributionLabel = dist,
        nominations = nominationEntries,
        publicEvents = game.publicHistory,
        running = running,
        finished = finished,
        error = error,
        autoSpeak = autoSpeak,
        speechReady = speechReady,
        showThinking = showThinking,
        effectiveShowThinking = effectiveShowThinking,
        bubbleVisible = bubbleVisible,
        speakingSeat = visibleSpeakingSeat,
        speechBusy = speechBusy,
        decisionSeconds = decisionSeconds,
        speechSeconds = speechSeconds,
        totalTokensText = "${table.totalUsage.total} tokens",
    )
}

private fun mapReviewState(
    id: String,
    table: ClocktowerTable,
    userAvatarPath: String?,
    modelByFriendId: Map<String, String> = emptyMap(),
): UIClocktowerReviewState {
    val game = table.game
    val seats = game.players.sortedBy { it.seat }.map { p ->
        p.toUiSeat(
            game = game,
            userAvatarPath = userAvatarPath,
            modelByFriendId = modelByFriendId,
            skinModelPath = null,
            actorHighlighted = false,
            whisperPartner = null,
            isKnownEvilMate = false,
            apparentRole = p.apparentRole.zhName,
            trueRole = p.effectiveRole.zhName,
            ability = roleAbilityForSeat(p, canSeeRole = true, observerOrEnded = true),
            team = p.effectiveRole.team.toUiTeam(),
            revealSecrets = true,
            isOnTheBlock = false,
        )
    }
    val tableRoles = buildClocktowerReviewScriptRoles(game)
    return UIClocktowerReviewState(
        id = id,
        scriptTitle = game.script.zhName,
        day = game.day,
        winnerLabel = game.winner?.label ?: "未完结",
        evilWon = game.winner == com.feature.clocktower.game.ClocktowerWinner.EVIL,
        winReason = game.winReason.orEmpty(),
        demonBluffsText = if (game.demonBluffs.isNotEmpty()) {
            "恶魔伪装（不在场角色）：${game.demonBluffs.joinToString("、") { it.zhName }}"
        } else "",
        totalTokensText = "${table.totalUsage.total} tokens",
        seats = seats,
        roleAbilities = tableRoles,
        bubbles = table.transcript.mapIndexed { idx, m -> m.toUiBubble(idx, game, userAvatarPath) },
    )
}

private fun ClocktowerMessage.toUiBubble(
    index: Int,
    game: com.feature.clocktower.game.ClocktowerGame,
    userAvatarPath: String?,
): UIClocktowerBubble {
    val player = seat?.let { game.findPlayer(it) }
    val kindUi = when (kind) {
        ClocktowerMsgKind.STORYTELLER -> UIClocktowerBubbleKind.STORYTELLER
        ClocktowerMsgKind.SPEECH -> UIClocktowerBubbleKind.SPEECH
        ClocktowerMsgKind.WHISPER -> UIClocktowerBubbleKind.WHISPER
        ClocktowerMsgKind.NOMINATION -> UIClocktowerBubbleKind.NOMINATION
        ClocktowerMsgKind.VOTE -> UIClocktowerBubbleKind.VOTE
        ClocktowerMsgKind.NIGHT_SECRET -> UIClocktowerBubbleKind.SECRET
    }
    val scope = when (val v = visibility) {
        is TableVisibility.Public -> phase.label
        is TableVisibility.Participants -> "私聊 ${v.seats.sorted().joinToString("↔")}"
        is TableVisibility.Private -> "秘密密信"
    }
    val tok = if (usage.total > 0) "${usage.total}t" else ""
    return UIClocktowerBubble(
        id = "$index-$createdAt-${seat ?: 0}",
        day = day,
        seat = seat,
        speakerName = player?.let { "${it.seat}号 ${it.name}" },
        speakerAvatar = if (player?.isHuman == true) userAvatarPath else player?.avatarPath,
        kind = kindUi,
        scopeTag = scope,
        text = text,
        reasoning = reasoning,
        tokenText = tok,
    )
}

private fun com.feature.clocktower.game.ClocktowerPlayer.toUiSeat(
    game: com.feature.clocktower.game.ClocktowerGame,
    userAvatarPath: String?,
    modelByFriendId: Map<String, String>,
    skinModelPath: String?,
    actorHighlighted: Boolean,
    whisperPartner: Int?,
    isKnownEvilMate: Boolean,
    apparentRole: String,
    trueRole: String,
    ability: String,
    team: UIClocktowerTeam,
    revealSecrets: Boolean,
    isOnTheBlock: Boolean,
): UIClocktowerSeat = UIClocktowerSeat(
    seat = seat,
    name = name,
    avatarPath = if (isHuman) userAvatarPath else avatarPath,
    modelLabel = if (isHuman) "" else modelByFriendId[friendId].orEmpty(),
    skinModelPath = skinModelPath,
    alive = alive,
    isHuman = isHuman,
    isSpeaking = actorHighlighted,
    whisperPartnerSeat = whisperPartner,
    ghostVoteAvailable = !alive && !ghostVoteUsed,
    poisoned = revealSecrets && (poisoned || poisonedUntilEnd || seat == game.pukkaPoisonedSeat),
    drunk = revealSecrets && (drunk || drunkTurnsRemaining > 0 || this.trueRole == ClocktowerRole.DRUNK),
    isRedHerring = revealSecrets && seat == game.redHerringSeat,
    isProtected = revealSecrets && (protectedTonight || protectedFromDemonTonight || seat == game.protectedSeat),
    isExecutionProtected = revealSecrets && seat == game.devilAdvocateProtectedSeat,
    witchCursed = revealSecrets && seat == game.witchCursedSeat,
    madRoleLabel = if (revealSecrets && seat == game.cerenovusTargetSeat) game.cerenovusMadRole?.zhName else null,
    isPseudoDead = revealSecrets && zombuulPseudoDead,
    isEvilConverted = revealSecrets && alignmentEvilOverride == true,
    isGrandmotherChild = revealSecrets && seat == game.grandmotherChildSeat,
    isGoodTwin = revealSecrets && seat == game.goodTwinSeat,
    butlerMasterSeat = if (revealSecrets && effectiveRole == ClocktowerRole.BUTLER) butlerMasterSeat else null,
    vigormortisRetained = revealSecrets && !alive && vigormortisRetained,
    usedAbilityLabel = if (revealSecrets) buildUsedAbilityLabel(this) else null,
    isOnTheBlock = isOnTheBlock,
    isKnownEvilMate = isKnownEvilMate,
    apparentRoleLabel = apparentRole,
    trueRoleLabel = trueRole,
    roleAbilityLabel = ability,
    team = team,
)

private fun buildUsedAbilityLabel(p: com.feature.clocktower.game.ClocktowerPlayer): String? = when {
    p.slayerUsed -> "已开枪"
    p.virginUsed -> "已破贞洁"
    p.foolUsed -> "已免死"
    p.abilityUsed -> "已用限次技能"
    else -> null
}

private fun roleAbilityForSeat(
    player: com.feature.clocktower.game.ClocktowerPlayer,
    canSeeRole: Boolean,
    observerOrEnded: Boolean,
): String {
    if (!canSeeRole) return ""
    return when {
        observerOrEnded && player.effectiveRole != player.apparentRole ->
            "真身【${player.effectiveRole.zhName}】：${player.effectiveRole.abilitySummary}\n" +
                "自认【${player.apparentRole.zhName}】：${player.apparentRole.abilitySummary}"
        observerOrEnded -> player.effectiveRole.abilitySummary
        else -> player.apparentRole.abilitySummary
    }
}

internal fun buildClocktowerReviewScriptRoles(
    game: com.feature.clocktower.game.ClocktowerGame,
): List<UIClocktowerScriptRole> = (ClocktowerSetupRules.rolesFor(game.script) + game.players.map { it.effectiveRole } + game.players.map { it.trueRole })
    .distinct()
    .sortedBy { r ->
        when (r.team) {
            ClocktowerTeam.TOWNSFOLK -> 0
            ClocktowerTeam.OUTSIDER -> 1
            ClocktowerTeam.MINION -> 2
            ClocktowerTeam.DEMON -> 3
        }
    }
    .map { r ->
        val seats = game.players
            .filter { it.trueRole == r || it.effectiveRole == r }
            .map { it.seat }
            .distinct()
            .sorted()
        val isDrunkDisguise = game.players.any { it.effectiveRole != r && it.apparentRole == r }
        r.toUiScriptRole(
            inGameSeats = seats,
            isDrunkDisguise = isDrunkDisguise,
            isDemonBluff = r in game.demonBluffs,
        )
    }

private fun ClocktowerRole.toUiScriptRole(
    inGameSeats: List<Int> = emptyList(),
    isDrunkDisguise: Boolean = false,
    isDemonBluff: Boolean = false,
): UIClocktowerScriptRole = UIClocktowerScriptRole(
    key = name,
    name = zhName,
    enName = enName,
    team = team.toUiTeam(),
    abilitySummary = abilitySummary,
    firstNightOrder = firstNightOrder,
    otherNightOrder = otherNightOrder,
    inGameSeats = inGameSeats,
    isDrunkDisguise = isDrunkDisguise,
    isDemonBluff = isDemonBluff,
    requiresStoryteller = requiresStoryteller,
)

private fun ClocktowerTeam.toUiTeam(): UIClocktowerTeam = when (this) {
    ClocktowerTeam.TOWNSFOLK -> UIClocktowerTeam.TOWNSFOLK
    ClocktowerTeam.OUTSIDER -> UIClocktowerTeam.OUTSIDER
    ClocktowerTeam.MINION -> UIClocktowerTeam.MINION
    ClocktowerTeam.DEMON -> UIClocktowerTeam.DEMON
}

private fun buildClocktowerPace(
    table: ClocktowerTable,
    finished: Boolean,
    running: Boolean,
    limit: TableTurnLimit,
    thinkingOff: Set<Int>,
    publicThinkingOff: Set<Int>,
    timings: Map<Int, SeatTiming>,
    seatThinking: Map<Int, Boolean>,
    bubbleVisible: Map<Int, Boolean>,
    showThinking: Boolean,
    modelByFriendId: Map<String, String>,
    userAvatarPath: String?,
): UIClocktowerPace {
    val game = table.game
    val humanSeat = game.players.firstOrNull { it.isHuman }?.seat
    val observerOrEnded = humanSeat == null || finished
    val maskHiddenTimings = !observerOrEnded && !showThinking
    val offSet = if (maskHiddenTimings) publicThinkingOff else thinkingOff
    val defaultBubble = observerOrEnded || showThinking
    var totalTimeouts = 0
    val seatPaces = game.players.sortedBy { it.seat }.map { p ->
        val t = timings[p.seat]
        val lastMs = if (maskHiddenTimings) (t?.dayLastMs ?: 0L) else (t?.lastMs ?: 0L)
        val avgMs = if (maskHiddenTimings) (t?.dayAverageMs ?: 0L) else (t?.averageMs ?: 0L)
        val turns = if (maskHiddenTimings) (t?.dayTurns ?: 0) else (t?.turns ?: 0)
        val timeouts = if (maskHiddenTimings) (t?.dayTimeouts ?: 0) else (t?.timeouts ?: 0)
        totalTimeouts += timeouts
        val off = p.seat in offSet
        UIClocktowerSeatPace(
            seat = p.seat,
            name = p.name,
            avatarPath = if (p.isHuman) userAvatarPath else p.avatarPath,
            thinkingOn = !p.isHuman && (seatThinking[p.seat] ?: true) && !off,
            thinkingAvailable = !p.isHuman && !off,
            lastLabel = lastMs.takeIf { it > 0L }?.let(::formatClocktowerSpent),
            averageLabel = avgMs.takeIf { turns > 0 && it > 0L }?.let(::formatClocktowerSpent),
            timeoutCount = timeouts,
            eliminated = !p.alive,
            bubbleVisible = bubbleVisible[p.seat] ?: defaultBubble,
            isHuman = p.isHuman,
            model = if (p.isHuman) "" else modelByFriendId[p.friendId].orEmpty(),
        )
    }
    return UIClocktowerPace(
        limit = limit.toUiLimit(),
        seats = seatPaces,
        running = running && !finished,
        finished = finished,
        totalTimeouts = totalTimeouts,
    )
}

private fun TableTurnLimit.toUiLimit(): UIClocktowerTurnLimit = when (this) {
    TableTurnLimit.FAST -> UIClocktowerTurnLimit.FAST
    TableTurnLimit.RELAXED -> UIClocktowerTurnLimit.RELAXED
    TableTurnLimit.UNLIMITED -> UIClocktowerTurnLimit.UNLIMITED
    else -> UIClocktowerTurnLimit.STANDARD
}

private fun formatTime(ts: Long): String {
    if (ts <= 0L) return ""
    return SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(ts))
}
