package com.feature.undercover.vm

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
import com.core.repository.storage.AIProviderSettings
import com.core.repository.storage.FriendRepository
import com.core.repository.storage.TTSProviderSettings
import com.core.tts.CloudSpeechEngine
import com.core.tts.SpeechEngine
import com.feature.undercover.engine.UndercoverController
import com.feature.undercover.engine.UndercoverSeatAgent
import com.feature.undercover.engine.UndercoverTable
import com.feature.undercover.engine.UndercoverUiState
import com.feature.undercover.game.RoleConfig
import com.feature.undercover.game.SELF_PLAYER_ID
import com.feature.undercover.game.SeatProfile
import com.feature.undercover.game.SpeechLength
import com.feature.undercover.game.TurnLimit
import com.feature.undercover.game.UndercoverPlayer
import com.feature.undercover.game.UndercoverRules
import com.feature.undercover.game.UndercoverWordBank
import com.feature.undercover.game.WordCategory
import com.feature.undercover.game.WordPair
import com.feature.undercover.store.UndercoverGameSummary
import com.feature.undercover.store.UndercoverStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class UndercoverRecordView(
    val id: String,
    val table: UndercoverTable,
)

class UndercoverViewModel(application: Application) : AndroidViewModel(application) {

    private val store = UndercoverStore(application)
    private val friendRepository = FriendRepository(application)
    private val providerSettings = AIProviderSettings(application)
    private val ttsSettings = TTSProviderSettings(application)
    private val aiFactory = AIFactory()

    private val speechEngine: SpeechEngine = CloudSpeechEngine(application)
    private val speechPlayer = UndercoverSpeechPlayer(
        scope = viewModelScope,
        engine = speechEngine,
    )

    val autoSpeak: StateFlow<Boolean> = speechPlayer.autoSpeak
    val speechReady: StateFlow<Boolean> = speechPlayer.speechReady
    val revealedIndex: StateFlow<Int> = speechPlayer.revealedIndex
    val speakingSeat: StateFlow<Int?> = speechPlayer.speakingSeat

    private val _showThinking = MutableStateFlow(false)
    val showThinking: StateFlow<Boolean> = _showThinking.asStateFlow()

    private val _friends = MutableStateFlow<List<Friend>>(emptyList())
    val friends: StateFlow<List<Friend>> = _friends.asStateFlow()

    private val _summaries = MutableStateFlow<List<UndercoverGameSummary>>(emptyList())
    val summaries: StateFlow<List<UndercoverGameSummary>> = _summaries.asStateFlow()

    private val _apiChecks = MutableStateFlow<Map<String, ApiCheck>>(emptyMap())
    val apiChecks: StateFlow<Map<String, ApiCheck>> = _apiChecks.asStateFlow()

    private val _probing = MutableStateFlow(false)
    val probing: StateFlow<Boolean> = _probing.asStateFlow()

    private val _starting = MutableStateFlow(false)
    val starting: StateFlow<Boolean> = _starting.asStateFlow()

    private val _historyError = MutableStateFlow<String?>(null)
    val historyError: StateFlow<String?> = _historyError.asStateFlow()

    private val _setupError = MutableStateFlow<String?>(null)
    val setupError: StateFlow<String?> = _setupError.asStateFlow()

    private val _recordView = MutableStateFlow<UndercoverRecordView?>(null)
    val recordView: StateFlow<UndercoverRecordView?> = _recordView.asStateFlow()

    private val ais = mutableMapOf<String, IAI>()
    private var friendById: Map<String, Friend> = emptyMap()
    private var playJob: Job? = null

    private val controller = UndercoverController(
        store = store,
        agentsFor = ::buildSeatAgent,
        awaitSpeechCatchUp = { t -> speechPlayer.awaitCaughtUp(t.transcript.size) },
    )
    val state: StateFlow<UndercoverUiState> = controller.state

    init {
        viewModelScope.launch {
            runCatching { providerSettings.load() }
            runCatching { ttsSettings.load() }
            speechPlayer.refreshAfterCredentialsLoaded()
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

    fun refresh() {
        refreshSummaries()
    }

    private fun refreshSummaries() {
        viewModelScope.launch {
            _summaries.value = runCatching { store.summaries() }.getOrDefault(emptyList())
        }
    }

    fun probeAll(force: Boolean = true) {
        if (_probing.value || _starting.value) return
        viewModelScope.launch {
            _probing.value = true
            try {
                FriendProbeStore.probe(
                    friends = _friends.value,
                    force = force,
                    loadCredentials = { runCatching { providerSettings.load() } },
                    aiFor = ::aiFor,
                )
            } finally {
                _probing.value = false
            }
        }
    }

    fun startNewGame(
        selectedFriendIds: List<String>,
        humanPlays: Boolean,
        categoryKey: String,
        useCustomWords: Boolean,
        customCivilianWord: String,
        customUndercoverWord: String,
        undercoverCount: Int,
        includeWhiteboard: Boolean,
        speechLengthKey: String,
        turnLimitKey: String,
        customPrompt: String,
    ) {
        if (_starting.value || _probing.value) return
        _setupError.value = null
        val pickedFriends = selectedFriendIds.mapNotNull { friendById[it] }
        val roster = buildList {
            if (humanPlays) add(SeatProfile(id = SELF_PLAYER_ID, name = "我"))
            pickedFriends.forEach { f -> add(SeatProfile(id = f.id, name = f.name, avatarPath = f.avatarPath)) }
        }
        val roleConfig = RoleConfig(
            undercoverCount = undercoverCount,
            whiteboardCount = if (includeWhiteboard && roster.size >= 5) 1 else 0,
        )
        val validation = UndercoverRules.validate(roster.size, roleConfig)
        if (validation != null) {
            _setupError.value = validation
            return
        }

        val category = WordCategory.entries.firstOrNull { it.name == categoryKey } ?: WordCategory.ALL
        val wordPair = if (useCustomWords) {
            val wordErr = UndercoverWordBank.validateCustomPair(customCivilianWord, customUndercoverWord)
            if (wordErr != null) {
                _setupError.value = wordErr
                return
            }
            WordPair(
                civilian = customCivilianWord.trim(),
                undercover = customUndercoverWord.trim(),
                category = WordCategory.ALL,
            )
        } else {
            val recentSigs = _summaries.value.take(15).map {
                UndercoverWordBank.pairSignature(it.civilianWord, it.undercoverWord)
            }.toSet()
            UndercoverWordBank.pick(category = category, excludeSignatures = recentSigs)
        }

        val speechLength = SpeechLength.entries.firstOrNull { it.name == speechLengthKey } ?: SpeechLength.STANDARD
        val turnLimit = TurnLimit.entries.firstOrNull { it.name == turnLimitKey } ?: TurnLimit.STANDARD

        playJob?.cancel()
        playJob = viewModelScope.launch {
            _setupError.value = null
            _starting.value = true
            val ready = try {
                runCatching { providerSettings.load() }
                FriendProbeStore.probe(
                    friends = pickedFriends,
                    force = false,
                    loadCredentials = { runCatching { providerSettings.load() } },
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
            configureSeatVoices(pickedFriends, humanPlays)
            try {
                controller.startNew(
                    roster = roster,
                    wordPair = wordPair,
                    roleConfig = roleConfig,
                    speechLength = speechLength,
                    turnLimit = turnLimit,
                    customPrompt = customPrompt.trim().takeIf { it.isNotEmpty() },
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
            _historyError.value = null
            runCatching { providerSettings.load() }
            val snap = store.load(id)
            if (snap == null) {
                _historyError.value = "该存档无法读取"
                return@launch
            }
            val aiPlayers = snap.table.game.players.mapNotNull { p ->
                if (p.isHuman) null else friendById[p.id]
            }
            if (aiPlayers.size < snap.table.game.players.count { !it.isHuman }) {
                _historyError.value = "部分原局好友已被删除，暂无法继续这一局"
                return@launch
            }
            speechPlayer.stop(clearQueue = true)
            speechPlayer.reset(snap.table.transcript.size)
            configureSeatVoices(aiPlayers, snap.table.game.players.any { it.isHuman })
            try {
                controller.resume(id)
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                refreshSummaries()
            }
        }
    }

    fun retryStep() {
        val current = state.value
        if (current.running || current.table == null) return
        playJob?.cancel()
        playJob = viewModelScope.launch {
            try {
                controller.retryCurrentStep()
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                refreshSummaries()
            }
        }
    }

    fun openRecord(id: String) {
        viewModelScope.launch {
            val snap = store.load(id)
            if (snap == null) {
                _historyError.value = "该对局记录读取失败"
                return@launch
            }
            _recordView.value = UndercoverRecordView(id = id, table = snap.table)
        }
    }

    fun closeRecord() {
        _recordView.value = null
    }

    fun deleteGame(id: String) {
        viewModelScope.launch {
            if (state.value.gameId == id) {
                leaveTable()
            }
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
        playJob?.cancel()
        playJob = null
        speechPlayer.stop(clearQueue = true)
        controller.closeTable()
        refreshSummaries()
    }

    fun toggleAutoSpeak() {
        val size = state.value.table?.transcript?.size ?: 0
        speechPlayer.setAutoSpeak(!speechPlayer.autoSpeak.value, size)
    }

    fun toggleShowThinking() {
        _showThinking.value = !_showThinking.value
    }

    fun submitHumanSpeech(text: String) {
        val turn = state.value.humanTurn as? com.feature.undercover.engine.HumanTurnRequest.Speak ?: return
        turn.deferred.complete(text)
    }

    fun submitHumanVote(seat: Int) {
        val turn = state.value.humanTurn as? com.feature.undercover.engine.HumanTurnRequest.Vote ?: return
        turn.deferred.complete(seat)
    }

    fun submitHumanWhiteboardGuess(word: String) {
        val turn = state.value.humanTurn as? com.feature.undercover.engine.HumanTurnRequest.WhiteboardGuess ?: return
        turn.deferred.complete(word)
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

    private fun buildSeatAgent(player: UndercoverPlayer): UndercoverSeatAgent {
        if (player.isHuman) {
            return UndercoverSeatAgent(friendId = SELF_PLAYER_ID, model = "人类", thinkingEnabled = false)
        }
        val friend = friendById[player.id]
        return if (friend == null) {
            UndercoverSeatAgent(friendId = player.id, model = "", thinkingEnabled = false, ai = null)
        } else {
            val roleTag = friend.role.takeIf { it.isNotBlank() }?.let { "身份/气质：$it\n" }.orEmpty()
            UndercoverSeatAgent(
                friendId = friend.id,
                model = friend.model,
                thinkingEnabled = friend.thinkingEnabled,
                ai = aiFor(friend.brand),
                personaPrompt = (roleTag + friend.prompt.trim()).trim(),
            )
        }
    }

    private fun aiFor(brand: String): IAI? = ais[brand] ?: aiFactory.createAI(brand)?.also { ais[brand] = it }

    override fun onCleared() {
        super.onCleared()
        speechPlayer.release()
    }
}
