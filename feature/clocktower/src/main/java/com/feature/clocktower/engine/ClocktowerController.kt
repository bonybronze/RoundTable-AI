package com.feature.clocktower.engine

import com.core.ai.entity.IAI
import com.core.table.TablePacing
import com.core.table.TableRetryCoordinator
import com.core.table.TableTurnLimit
import com.feature.clocktower.game.ClocktowerPhase
import com.feature.clocktower.game.ClocktowerPlayer
import com.feature.clocktower.game.ClocktowerRole
import com.feature.clocktower.game.ClocktowerScript
import com.feature.clocktower.game.ClocktowerSeatProfile
import com.feature.clocktower.game.ClocktowerSetupRules
import com.feature.clocktower.store.ClocktowerGameStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.random.Random

data class ClocktowerUiState(
    val gameId: String? = null,
    val table: ClocktowerTable? = null,
    val progress: ClocktowerProgress? = null,
    val live: ClocktowerLive? = null,
    val humanRequest: ClocktowerHumanRequest? = null,
    val customPrompt: String? = null,
    val limitName: String = "STANDARD",
    val running: Boolean = false,
    val finished: Boolean = false,
    val error: String? = null,
)

class ClocktowerController(
    private val store: ClocktowerGameStore,
    private val agentsFor: (ClocktowerPlayer) -> ClocktowerSeatAgent,
    private val random: Random = Random.Default,
    private val clock: () -> Long = System::currentTimeMillis,
    val pacing: TablePacing = TablePacing(),
    private val awaitSpeechCatchUp: suspend (ClocktowerTable) -> Unit = {},
    private val storytellerAi: IAI? = null,
    private val isDuskPauseEnabled: () -> Boolean = { true },
) {
    private val _state = MutableStateFlow(ClocktowerUiState())
    val state: StateFlow<ClocktowerUiState> = _state.asStateFlow()

    val retryCoordinator = TableRetryCoordinator()
    val liveControls = ClocktowerLiveControls()

    private val saveMutex = Mutex()
    private var lastSavedTable: ClocktowerTable? = null
    private var createdAt: Long = 0L

    fun closeTable() {
        retryCoordinator.cancelAll()
        liveControls.reset()
        lastSavedTable = null
        _state.value = ClocktowerUiState()
    }

    private suspend fun persistTable(
        id: String,
        table: ClocktowerTable,
        customPrompt: String?,
        limitName: String,
    ) {
        withContext(NonCancellable) {
            saveMutex.withLock {
                store.save(id, table, createdAt, customPrompt, limitName, pacing.allThinkingOff)
                lastSavedTable = table
            }
        }
    }

    suspend fun startNew(
        roster: List<ClocktowerSeatProfile>,
        limitName: String = "STANDARD",
        customPrompt: String? = null,
        forcedHumanRole: ClocktowerRole? = null,
        humanStoryteller: Boolean = false,
        manualRolesBySeat: Map<Int, ClocktowerRole>? = null,
        drunkApparentRole: ClocktowerRole? = null,
        lunaticApparentRole: ClocktowerRole? = null,
        redHerringSeat: Int? = null,
        goodTwinSeat: Int? = null,
        grandmotherChildSeat: Int? = null,
        script: ClocktowerScript = ClocktowerScript.TROUBLE_BREWING,
    ) {
        val dealt = if (humanStoryteller && manualRolesBySeat != null) {
            ClocktowerSetupRules.dealManual(
                roster = roster,
                rolesBySeat = manualRolesBySeat,
                drunkApparentRole = drunkApparentRole,
                lunaticApparentRole = lunaticApparentRole,
                explicitRedHerringSeat = redHerringSeat,
                explicitGoodTwinSeat = goodTwinSeat,
                explicitGrandmotherChildSeat = grandmotherChildSeat,
                random = random,
                script = script,
            )
        } else {
            ClocktowerSetupRules.deal(
                roster = roster,
                random = random,
                forcedHumanRole = forcedHumanRole,
                script = script,
                allowStorytellerRoles = humanStoryteller,
            )
        }
        val game = com.feature.clocktower.game.ClocktowerGame(
            players = dealt.players,
            demonBluffs = dealt.demonBluffs,
            redHerringSeat = dealt.redHerringSeat,
            humanStoryteller = humanStoryteller,
            script = dealt.script,
            evilTwinSeat = dealt.evilTwinSeat,
            goodTwinSeat = dealt.goodTwinSeat,
            grandmotherSeat = dealt.players.firstOrNull { it.trueRole == ClocktowerRole.GRANDMOTHER }?.seat,
            grandmotherChildSeat = dealt.grandmotherChildSeat,
        ).refreshPassiveAuras()
        val table = ClocktowerTable(game = game)
        val id = UUID.randomUUID().toString()
        createdAt = clock()
        liveControls.reset()
        pacing.reset(limitFromName(limitName))
        persistTable(id, table, customPrompt, limitName)
        _state.value = ClocktowerUiState(
            gameId = id,
            table = table,
            customPrompt = customPrompt,
            limitName = limitName,
            running = true,
            finished = false,
        )
        runLoop(id, table, customPrompt, limitName)
    }

    suspend fun resume(id: String): Boolean {
        val snap = store.load(id) ?: return false
        val summary = store.summaries().firstOrNull { it.id == id }
        createdAt = summary?.createdAt ?: clock()
        liveControls.reset()
        pacing.restore(limitFromName(snap.limitName), snap.thinkingOff)
        _state.value = ClocktowerUiState(
            gameId = id,
            table = snap.table,
            customPrompt = snap.customPrompt,
            limitName = snap.limitName,
            running = !snap.table.game.isFinished,
            finished = snap.table.game.isFinished,
        )
        if (!snap.table.game.isFinished) {
            runLoop(id, snap.table, snap.customPrompt, snap.limitName)
        }
        return true
    }

    fun setLimit(limitName: String) {
        pacing.setLimit(limitFromName(limitName))
        _state.update { it.copy(limitName = limitName) }
    }

    suspend fun updateLimitAndSave(limitName: String) {
        setLimit(limitName)
        val cur = _state.value
        val id = cur.gameId ?: return
        val t = cur.table ?: return
        persistTable(id, t, cur.customPrompt, limitName)
    }

    suspend fun setSeatThinking(seat: Int, on: Boolean) {
        pacing.setThinking(seat, on)
        val cur = _state.value
        val id = cur.gameId ?: return
        val t = cur.table ?: return
        persistTable(id, t, cur.customPrompt, cur.limitName)
    }

    suspend fun swapSeatAndResume(newTable: ClocktowerTable) {
        val cur = _state.value
        val id = cur.gameId ?: return
        if (newTable.game.isFinished) return
        liveControls.reset()
        persistTable(id, newTable, cur.customPrompt, cur.limitName)
        _state.update {
            it.copy(
                table = newTable,
                progress = null,
                live = null,
                humanRequest = null,
                running = true,
                finished = false,
                error = null,
            )
        }
        runLoop(id, newTable, cur.customPrompt, cur.limitName)
    }

    fun nudgeThinking() = pacing.nudge()

    private suspend fun runLoop(
        id: String,
        initial: ClocktowerTable,
        customPrompt: String?,
        limitName: String,
    ) {
        val agents = initial.game.players.associate { p -> p.seat to agentsFor(p) }
        var latestCheckpoint: ClocktowerTable = initial
        lastSavedTable = initial
        // Conflated channel decouples real-time snapshot writes from AI turn progression
        val saveChannel = Channel<ClocktowerTable>(Channel.CONFLATED)
        try {
            coroutineScope {
                val writerJob = launch(Dispatchers.IO) {
                    for (snapshot in saveChannel) {
                        runCatching {
                            persistTable(id, snapshot, customPrompt, limitName)
                        }
                    }
                }
                val director = ClocktowerDirector(
                    agents = agents,
                    random = random,
                    clock = clock,
                    pacing = pacing,
                    customPrompt = customPrompt,
                    controls = liveControls,
                    storytellerAi = if (initial.game.humanStoryteller) storytellerAi else null,
                    isDuskPauseEnabled = isDuskPauseEnabled,
                    onProgress = { progress ->
                        _state.update { it.copy(progress = progress) }
                    },
                    onTranscript = { t ->
                        latestCheckpoint = t
                        _state.update { it.copy(table = t) }
                        saveChannel.trySend(t)
                    },
                    onLive = { live ->
                        _state.update { it.copy(live = live) }
                    },
                    onHumanRequest = { req ->
                        _state.update { it.copy(humanRequest = req) }
                    },
                    awaitSpeechCatchUp = awaitSpeechCatchUp,
                )
                val endTable = director.play(initial) { updated ->
                    latestCheckpoint = updated
                    _state.update { it.copy(table = updated, finished = updated.game.isFinished) }
                    saveChannel.trySend(updated)
                }
                latestCheckpoint = endTable
                saveChannel.close()
                writerJob.join()
                if (lastSavedTable !== endTable) {
                    persistTable(id, endTable, customPrompt, limitName)
                }
                _state.update {
                    it.copy(
                        table = endTable,
                        progress = null,
                        live = null,
                        humanRequest = null,
                        running = false,
                        finished = true,
                    )
                }
            }
        } catch (ce: CancellationException) {
            saveChannel.close()
            withContext(NonCancellable) {
                runCatching {
                    saveMutex.withLock {
                        if (lastSavedTable !== latestCheckpoint) {
                            store.save(id, latestCheckpoint, createdAt, customPrompt, limitName, pacing.allThinkingOff)
                            lastSavedTable = latestCheckpoint
                        }
                    }
                }
            }
            _state.update { it.copy(running = false, live = null, humanRequest = null) }
            throw ce
        } catch (t: Throwable) {
            saveChannel.close()
            runCatching {
                persistTable(id, latestCheckpoint, customPrompt, limitName)
            }
            _state.update {
                it.copy(
                    running = false,
                    live = null,
                    humanRequest = null,
                    error = t.message ?: t::class.simpleName ?: "请求失败",
                )
            }
        }
    }

    companion object {
        fun limitFromName(name: String): TableTurnLimit = when (name) {
            "FAST" -> TableTurnLimit.FAST
            "RELAXED" -> TableTurnLimit.RELAXED
            "UNLIMITED" -> TableTurnLimit.UNLIMITED
            else -> TableTurnLimit.STANDARD
        }
    }
}
