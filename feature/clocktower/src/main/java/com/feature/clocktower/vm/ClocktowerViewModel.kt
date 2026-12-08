package com.feature.clocktower.vm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.core.ai.entity.IAI
import com.core.ai.factory.AIFactory
import com.core.ai.model.Friend
import com.core.ai.model.toFriend
import com.core.ai.probe.ApiCheck
import com.core.ai.probe.FriendProbeStore
import com.core.ai.probe.ProbeModelKey
import com.core.ai.probe.ProbeProgress
import com.core.repository.settings.CustomGroupCodec
import com.core.repository.storage.AIProviderSettings
import com.core.repository.storage.ClocktowerSettings
import com.core.repository.storage.FriendRepository
import com.core.repository.storage.TTSProviderSettings
import com.core.table.RetryDecision
import com.core.table.RetryableAI
import com.core.table.TableHumanSeatAI
import com.core.table.TableRetryPrompt
import com.core.tts.CloudSpeechEngine
import com.core.tts.SpeechEngine
import com.feature.clocktower.engine.ClocktowerController
import com.feature.clocktower.engine.ClocktowerSeatAgent
import com.feature.clocktower.engine.ClocktowerTable
import com.feature.clocktower.engine.ClocktowerUiState
import com.feature.clocktower.game.ClocktowerPlayer
import com.feature.clocktower.game.ClocktowerRole
import com.feature.clocktower.game.ClocktowerScript
import com.feature.clocktower.game.ClocktowerSeatProfile
import com.feature.clocktower.game.ClocktowerSetupRules
import com.feature.clocktower.game.SELF_PLAYER_ID
import com.feature.clocktower.store.ClocktowerGameSummary
import com.feature.clocktower.store.ClocktowerStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ClocktowerRecordView(
    val id: String,
    val table: ClocktowerTable,
)

class ClocktowerViewModel(application: Application) : AndroidViewModel(application) {

    private val store = ClocktowerStore(application)
    private val friendRepository = FriendRepository(application)
    private val providerSettings = AIProviderSettings(application)
    private val ttsSettings = TTSProviderSettings(application)
    private val clocktowerSettings = ClocktowerSettings(application)
    private val aiFactory = AIFactory()

    private val speechEngine: SpeechEngine = CloudSpeechEngine(application)
    private val speechPlayer = ClocktowerSpeechPlayer(
        scope = viewModelScope,
        engine = speechEngine,
    )

    val autoSpeak: StateFlow<Boolean> = speechPlayer.autoSpeak
    val speechReady: StateFlow<Boolean> = speechPlayer.speechReady
    val revealedIndex: StateFlow<Int> = speechPlayer.revealedIndex
    val speakingSeat: StateFlow<Int?> = speechPlayer.speakingSeat
    val speechBusy: StateFlow<Boolean> = speechPlayer.speechBusy

    private val _showThinking = MutableStateFlow(false)
    val showThinking: StateFlow<Boolean> = _showThinking.asStateFlow()

    private val _personaOn = MutableStateFlow(true)
    val personaOn: StateFlow<Boolean> = _personaOn.asStateFlow()

    private val _bubbleVisible = MutableStateFlow<Map<Int, Boolean>>(emptyMap())
    val bubbleVisible: StateFlow<Map<Int, Boolean>> = _bubbleVisible.asStateFlow()

    private val _seatThinking = MutableStateFlow<Map<Int, Boolean>>(emptyMap())
    val seatThinking: StateFlow<Map<Int, Boolean>> = _seatThinking.asStateFlow()

    private val _dayDraft = MutableStateFlow("")
    val dayDraft: StateFlow<String> = _dayDraft.asStateFlow()

    private val _friends = MutableStateFlow<List<Friend>>(emptyList())
    val friends: StateFlow<List<Friend>> = _friends.asStateFlow()

    private val _summaries = MutableStateFlow<List<ClocktowerGameSummary>>(emptyList())
    val summaries: StateFlow<List<ClocktowerGameSummary>> = _summaries.asStateFlow()

    private val _apiChecks = MutableStateFlow<Map<String, ApiCheck>>(emptyMap())
    val apiChecks: StateFlow<Map<String, ApiCheck>> = _apiChecks.asStateFlow()

    private val _localProbing = MutableStateFlow(false)
    val probeProgress: StateFlow<ProbeProgress> = FriendProbeStore.progress
    val probing: StateFlow<Boolean> = combine(_localProbing, FriendProbeStore.progress) { local, prog ->
        local || prog.active
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _starting = MutableStateFlow(false)
    val starting: StateFlow<Boolean> = _starting.asStateFlow()

    private val _historyError = MutableStateFlow<String?>(null)
    val historyError: StateFlow<String?> = _historyError.asStateFlow()

    private val _setupError = MutableStateFlow<String?>(null)
    val setupError: StateFlow<String?> = _setupError.asStateFlow()

    private val _recordView = MutableStateFlow<ClocktowerRecordView?>(null)
    val recordView: StateFlow<ClocktowerRecordView?> = _recordView.asStateFlow()

    private var friendById: Map<String, Friend> = emptyMap()
    private var probeJob: Job? = null
    private var playJob: Job? = null
    private var leaveSaveJob: Job? = null
    private val humanSeatAi = TableHumanSeatAI()

    private val controller = ClocktowerController(
        store = store,
        agentsFor = ::buildSeatAgent,
        awaitSpeechCatchUp = { t -> speechPlayer.awaitCaughtUp(t.transcript.size) },
        storytellerAi = humanSeatAi,
        isDuskPauseEnabled = { speechPlayer.autoSpeak.value },
    )
    val state: StateFlow<ClocktowerUiState> = controller.state
    val retryPrompt: StateFlow<TableRetryPrompt?> = controller.retryCoordinator.prompt
    val pacingLimit = controller.pacing.limit
    val pacingThinkingOff = controller.pacing.thinkingOff
    val pacingPublicThinkingOff = controller.pacing.publicThinkingOff
    val pacingTimings = controller.pacing.timings

    init {
        viewModelScope.launch {
            runCatching { providerSettings.load() }
            runCatching { ttsSettings.load() }
            speechPlayer.refreshAfterCredentialsLoaded()
        }
        viewModelScope.launch {
            runCatching { clocktowerSettings.personaOn.collect { _personaOn.value = it } }
        }
        viewModelScope.launch {
            friendRepository.observe().collect { list ->
                val converted = list.map { it.toFriend() }
                _friends.value = converted
                friendById = converted.associateBy { it.id }
                _apiChecks.value = FriendProbeStore.resolveForFriends(converted)
            }
        }
        viewModelScope.launch {
            FriendProbeStore.checks.collect { _: Map<ProbeModelKey, ApiCheck> ->
                _apiChecks.value = FriendProbeStore.resolveForFriends(_friends.value)
            }
        }
        viewModelScope.launch {
            controller.state.collect { ui ->
                val t = ui.table
                if (t != null) {
                    val humanSeat = t.game.players.firstOrNull { it.isHuman }?.seat
                    speechPlayer.offer(t.transcript, humanSeat)
                }
            }
        }
        refreshSummaries()
    }

    fun refresh() = refreshSummaries()

    private fun refreshSummaries() {
        viewModelScope.launch {
            _summaries.value = runCatching { store.summaries() }.getOrDefault(emptyList())
        }
    }

    fun probeAll(force: Boolean = true) {
        if (probing.value || _starting.value) return
        probeJob = viewModelScope.launch {
            _localProbing.value = true
            try {
                FriendProbeStore.probe(
                    friends = _friends.value,
                    force = force,
                    loadCredentials = {
                        withContext(Dispatchers.IO) { runCatching { providerSettings.load() } }
                    },
                    aiFor = ::aiFor,
                )
            } finally {
                _localProbing.value = false
                probeJob = null
            }
        }
    }

    fun cancelProbe() {
        probeJob?.cancel()
        probeJob = null
    }

    fun startNewGame(
        selectedFriendIds: List<String>,
        humanPlays: Boolean,
        turnLimitKey: String,
        forcedRoleKey: String?,
        customPrompt: String,
        humanStoryteller: Boolean = false,
        manualRolesByFriendId: Map<String, String> = emptyMap(),
        drunkApparentRoleKey: String? = null,
        lunaticApparentRoleKey: String? = null,
        redHerringSeat: Int? = null,
        goodTwinSeat: Int? = null,
        grandmotherChildSeat: Int? = null,
        scriptKey: String = ClocktowerScript.TROUBLE_BREWING.name,
    ) {
        if (_starting.value || probing.value) return
        _setupError.value = null
        val script = ClocktowerScript.entries.firstOrNull { it.name == scriptKey } ?: ClocktowerScript.TROUBLE_BREWING
        val actualHumanPlays = humanPlays && !humanStoryteller
        val pickedFriends = selectedFriendIds.mapNotNull { friendById[it] }
        val roster = buildList {
            if (actualHumanPlays) add(ClocktowerSeatProfile(friendId = SELF_PLAYER_ID, name = "我", isHuman = true))
            pickedFriends.forEach { f -> add(ClocktowerSeatProfile(friendId = f.id, name = f.name, avatarPath = f.avatarPath, isHuman = false)) }
        }
        if (roster.size !in ClocktowerSetupRules.MIN_PLAYERS..ClocktowerSetupRules.MAX_PLAYERS) {
            _setupError.value = "血染钟楼需要 ${ClocktowerSetupRules.MIN_PLAYERS}–${ClocktowerSetupRules.MAX_PLAYERS} 名玩家"
            return
        }
        val manualRolesBySeat = if (humanStoryteller) {
            val mapped = pickedFriends.mapIndexedNotNull { idx, f ->
                val roleKey = manualRolesByFriendId[f.id] ?: return@mapIndexedNotNull null
                val role = ClocktowerRole.entries.firstOrNull { it.name == roleKey } ?: return@mapIndexedNotNull null
                (idx + 1) to role
            }.toMap()
            if (mapped.size != pickedFriends.size) {
                _setupError.value = "请为全部 ${pickedFriends.size} 位玩家指定有效角色"
                return
            }
            val check = ClocktowerSetupRules.validateManualDistribution(
                pickedFriends.indices.map { mapped.getValue(it + 1) },
                script = script,
            )
            if (!check.valid) {
                _setupError.value = check.error ?: "角色配比不符合《${script.zhName}》规则"
                return
            }
            mapped
        } else {
            null
        }
        val drunkApparentRole = drunkApparentRoleKey?.let { key ->
            ClocktowerRole.entries.firstOrNull { it.name == key }
        }
        val lunaticApparentRole = lunaticApparentRoleKey?.let { key ->
            ClocktowerRole.entries.firstOrNull { it.name == key }
        }
        val forcedRole = if (actualHumanPlays) {
            forcedRoleKey?.let { key -> ClocktowerRole.entries.firstOrNull { it.name == key } }
        } else {
            null
        }
        if (forcedRole?.requiresStoryteller == true && !humanStoryteller) {
            _setupError.value = "【${forcedRole.zhName}】需要说书人现场裁定，必须选择「扮演说书人」"
            return
        }

        playJob?.cancel()
        playJob = viewModelScope.launch {
            leaveSaveJob?.join()
            _starting.value = true
            val ready = try {
                FriendProbeStore.probe(
                    friends = pickedFriends,
                    force = false,
                    loadCredentials = {
                        withContext(Dispatchers.IO) { runCatching { providerSettings.load() } }
                    },
                    aiFor = ::aiFor,
                )
            } finally {
                _starting.value = false
            }
            if (!ready) {
                _setupError.value = "部分选中好友的模型未通过连通性检测，请先检查 API Key 或更换成员"
                return@launch
            }
            speechPlayer.stop(clearQueue = true)
            speechPlayer.reset(0)
            _bubbleVisible.value = emptyMap()
            _dayDraft.value = ""
            _seatThinking.value = roster.mapIndexed { idx, p ->
                (idx + 1) to (!p.isHuman && (friendById[p.friendId]?.thinkingEnabled == true))
            }.toMap()
            configureSeatVoices(pickedFriends, actualHumanPlays)
            try {
                controller.startNew(
                    roster = roster,
                    limitName = turnLimitKey,
                    customPrompt = customPrompt.trim().takeIf { it.isNotEmpty() },
                    forcedHumanRole = forcedRole,
                    humanStoryteller = humanStoryteller,
                    manualRolesBySeat = manualRolesBySeat,
                    drunkApparentRole = drunkApparentRole,
                    lunaticApparentRole = lunaticApparentRole,
                    redHerringSeat = redHerringSeat,
                    goodTwinSeat = goodTwinSeat,
                    grandmotherChildSeat = grandmotherChildSeat,
                    script = script,
                )
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                refreshSummaries()
            }
        }
    }

    fun cancelStart() {
        if (!_starting.value) return
        playJob?.cancel()
        playJob = null
        _starting.value = false
    }

    fun resumeGame(id: String) {
        playJob?.cancel()
        playJob = viewModelScope.launch {
            leaveSaveJob?.join()
            _historyError.value = null
            runCatching { providerSettings.load() }
            val snap = store.load(id)
            if (snap == null) {
                _historyError.value = "该存档无法读取"
                return@launch
            }
            val aiPlayers = snap.table.game.players.mapNotNull { p ->
                if (p.isHuman) null else friendById[p.friendId]
            }
            if (aiPlayers.size < snap.table.game.players.count { !it.isHuman }) {
                _historyError.value = "部分原局好友已被删除，暂无法继续这一局"
                return@launch
            }
            speechPlayer.stop(clearQueue = true)
            speechPlayer.reset(snap.table.transcript.size)
            _bubbleVisible.value = emptyMap()
            _dayDraft.value = ""
            _seatThinking.value = snap.table.game.players.associate { p ->
                p.seat to (!p.isHuman && (friendById[p.friendId]?.thinkingEnabled == true))
            }
            configureSeatVoicesByPlayers(snap.table.game.players)
            try {
                controller.resume(id)
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                refreshSummaries()
            }
        }
    }

    fun openRecord(id: String) {
        viewModelScope.launch {
            leaveSaveJob?.join()
            val snap = store.load(id)
            if (snap == null) {
                _historyError.value = "该对局记录读取失败"
                return@launch
            }
            _recordView.value = ClocktowerRecordView(id = id, table = snap.table)
        }
    }

    fun closeRecord() {
        _recordView.value = null
    }

    fun deleteGame(id: String) {
        viewModelScope.launch {
            leaveSaveJob?.join()
            if (state.value.gameId == id) leaveTable()
            store.delete(id)
            refreshSummaries()
        }
    }

    fun clearFinished() {
        viewModelScope.launch {
            store.deleteFinished()
            refreshSummaries()
        }
    }

    fun leaveTable() {
        val activeJob = playJob
        playJob = null
        speechPlayer.stop(clearQueue = true)
        controller.closeTable()
        if (activeJob != null) {
            leaveSaveJob = viewModelScope.launch {
                runCatching { activeJob.cancelAndJoin() }
                refreshSummaries()
            }
        } else {
            refreshSummaries()
        }
    }

    fun toggleAutoSpeak() {
        setAutoSpeak(!speechPlayer.autoSpeak.value)
    }

    fun setAutoSpeak(enabled: Boolean) {
        val size = state.value.table?.transcript?.size ?: 0
        speechPlayer.setAutoSpeak(enabled, size)
    }

    fun toggleShowThinking() {
        _showThinking.value = !_showThinking.value
    }

    fun setShowThinking(enabled: Boolean) {
        _showThinking.value = enabled
    }

    fun hideThinkingBubble(seat: Int) = setBubbleVisible(seat, false)

    fun setBubbleVisible(seat: Int, visible: Boolean) {
        _bubbleVisible.update { it + (seat to visible) }
    }

    fun setTurnLimit(limitName: String) {
        viewModelScope.launch {
            controller.updateLimitAndSave(limitName)
        }
    }

    fun setSeatThinking(seat: Int, on: Boolean) {
        viewModelScope.launch {
            controller.setSeatThinking(seat, on)
        }
    }

    fun updateDraft(text: String) {
        _dayDraft.value = text
    }

    fun swapSeatInGame(seat: Int, newFriendId: String) {
        val previous = playJob
        playJob = viewModelScope.launch {
            previous?.cancelAndJoin()
            controller.retryCoordinator.cancelAll()
            speechPlayer.stop(clearQueue = true)
            val currentTable = controller.state.value.table ?: return@launch
            if (currentTable.game.isFinished) return@launch
            val oldPlayer = currentTable.game.players.firstOrNull { it.seat == seat } ?: return@launch
            if (oldPlayer.isHuman) return@launch

            val targetFriend = friendById[newFriendId] ?: run {
                _historyError.value = "换人的好友资料找不到了，请重试"
                return@launch
            }
            if (currentTable.game.players.any { it.friendId == newFriendId }) {
                _historyError.value = "${targetFriend.name} 已经在这局里了，请换一位不在场上的好友"
                return@launch
            }

            val updatedGame = currentTable.game.swapSeatIdentity(
                seat = seat,
                friendId = targetFriend.id,
                name = targetFriend.name,
                avatarPath = targetFriend.avatarPath,
            )
            val newTable = currentTable.copy(game = updatedGame)
            controller.pacing.resetSeat(seat)
            _seatThinking.update { it + (seat to targetFriend.thinkingEnabled) }
            configureSeatVoicesByPlayers(updatedGame.players)
            speechPlayer.reset(newTable.transcript.size)
            try {
                controller.swapSeatAndResume(newTable)
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                refreshSummaries()
            }
        }
    }

    fun nudgeThinking() = controller.nudgeThinking()

    fun resolveRetry(retry: Boolean) {
        controller.retryCoordinator.resolve(if (retry) RetryDecision.RETRY else RetryDecision.GIVE_UP)
    }

    fun submitHumanTarget(target: Int?) {
        val json = if (target == null) """{"target":null}""" else """{"target":$target}"""
        humanSeatAi.submit(json)
    }

    fun submitHumanPair(first: Int, second: Int) {
        humanSeatAi.submit("""{"first":$first,"second":$second}""")
    }

    fun submitHumanVote(vote: Boolean) {
        humanSeatAi.submit("""{"vote":$vote}""")
    }

    fun submitHumanWhisperReply(accept: Boolean) {
        humanSeatAi.submit("""{"accept":$accept}""")
    }

    fun submitHumanText(text: String) {
        humanSeatAi.submit(text)
    }

    fun sendOpenPublicSpeech(text: String) {
        controller.liveControls.sendPublicSpeech(text)
    }

    fun firePublicSlayerShot(targetSeat: Int) {
        controller.liveControls.fireSlayerShot(targetSeat)
    }

    fun advancePhaseEarly() {
        controller.liveControls.advancePhase()
    }

    fun clearHistoryError() {
        _historyError.value = null
    }

    fun clearSetupError() {
        _setupError.value = null
    }

    private fun configureSeatVoices(friends: List<Friend>, humanPlays: Boolean) {
        val offset = if (humanPlays) 2 else 1
        val voiceMap = friends.mapIndexed { idx, f -> (idx + offset) to f.voiceId }.toMap()
        val cfgMap = friends.mapIndexed { idx, f -> (idx + offset) to f.ttsConfigId }.toMap()
        speechPlayer.configureVoices(voiceMap, cfgMap)
    }

    private fun configureSeatVoicesByPlayers(players: List<ClocktowerPlayer>) {
        val voiceMap = players.mapNotNull { p ->
            if (p.isHuman) null else friendById[p.friendId]?.let { p.seat to it.voiceId }
        }.toMap()
        val cfgMap = players.mapNotNull { p ->
            if (p.isHuman) null else friendById[p.friendId]?.let { p.seat to it.ttsConfigId }
        }.toMap()
        speechPlayer.configureVoices(voiceMap, cfgMap)
    }

    private fun buildSeatAgent(player: ClocktowerPlayer): ClocktowerSeatAgent {
        if (player.isHuman) {
            return ClocktowerSeatAgent(
                friendId = SELF_PLAYER_ID,
                model = "人类",
                thinkingEnabled = false,
                ai = humanSeatAi,
            )
        }
        val friend = friendById[player.friendId]
        val rawAi = friend?.let { aiFor(it.brand) } ?: error("找不到好友模型配置：${player.name}")
        val wrapped = RetryableAI(
            delegate = rawAi,
            seat = player.seat,
            seatName = player.name,
            coordinator = controller.retryCoordinator,
            modelIdFormatter = CustomGroupCodec::rawModelId,
        )
        val personaPrompt = if (_personaOn.value) {
            val roleTag = friend.role.takeIf { it.isNotBlank() }?.let { "身份/气质：$it\n" }.orEmpty()
            (roleTag + friend.prompt.trim()).trim().takeIf { it.isNotEmpty() }
        } else {
            null
        }
        return ClocktowerSeatAgent(
            friendId = friend.id,
            model = friend.model,
            thinkingEnabled = friend.thinkingEnabled,
            ai = wrapped,
            personaPrompt = personaPrompt,
        )
    }

    fun setPersonaOn(enabled: Boolean) {
        _personaOn.value = enabled
        viewModelScope.launch { runCatching { clocktowerSettings.setPersonaOn(enabled) } }
    }

    private fun aiFor(brand: String): IAI? = aiFactory.createAI(brand)

    override fun onCleared() {
        super.onCleared()
        speechPlayer.release()
    }
}
