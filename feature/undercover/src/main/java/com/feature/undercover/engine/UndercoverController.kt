package com.feature.undercover.engine

import com.feature.undercover.game.RoleConfig
import com.feature.undercover.game.SeatProfile
import com.feature.undercover.game.SpeechLength
import com.feature.undercover.game.TurnLimit
import com.feature.undercover.game.UndercoverGame
import com.feature.undercover.game.UndercoverPlayer
import com.feature.undercover.game.UndercoverRules
import com.feature.undercover.game.WordPair
import com.feature.undercover.store.UndercoverGameStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID
import kotlin.random.Random

data class UndercoverUiState(
    val gameId: String? = null,
    val table: UndercoverTable? = null,
    val progress: UndercoverProgress? = null,
    val live: UndercoverLive? = null,
    val humanTurn: HumanTurnRequest? = null,
    val speechLength: SpeechLength = SpeechLength.STANDARD,
    val turnLimit: TurnLimit = TurnLimit.STANDARD,
    val customPrompt: String? = null,
    val running: Boolean = false,
    val finished: Boolean = false,
    val error: String? = null,
    val failedSeat: Int? = null,
)

/**
 * 谁是卧底对局控制器：管理开局、存档、异常断点恢复与驱动循环。
 * 与 Room 解耦（依赖 [UndercoverGameStore]），纯 JVM 单测可直接验证。
 */
class UndercoverController(
    private val store: UndercoverGameStore,
    private val agentsFor: (UndercoverPlayer) -> UndercoverSeatAgent,
    private val random: Random = Random.Default,
    private val clock: () -> Long = System::currentTimeMillis,
    private val awaitSpeechCatchUp: suspend (UndercoverTable) -> Unit = {},
) {
    private val _state = MutableStateFlow(UndercoverUiState())
    val state: StateFlow<UndercoverUiState> = _state.asStateFlow()

    private var createdAt: Long = 0L

    suspend fun startNew(
        roster: List<SeatProfile>,
        wordPair: WordPair,
        roleConfig: RoleConfig = UndercoverRules.recommended(roster.size),
        speechLength: SpeechLength = SpeechLength.STANDARD,
        turnLimit: TurnLimit = TurnLimit.STANDARD,
        customPrompt: String? = null,
    ) {
        val game = UndercoverGame.start(roster, wordPair, roleConfig, random)
        val table = UndercoverTable(game = game)
        val id = UUID.randomUUID().toString()
        createdAt = clock()
        store.save(id, table, createdAt, speechLength, turnLimit, customPrompt)
        _state.value = UndercoverUiState(
            gameId = id,
            table = table,
            speechLength = speechLength,
            turnLimit = turnLimit,
            customPrompt = customPrompt,
            running = true,
            finished = false,
        )
        runLoop(id, table, speechLength, turnLimit, customPrompt)
    }

    suspend fun resume(id: String): Boolean {
        val snap = store.load(id) ?: return false
        val summary = store.summaries().firstOrNull { it.id == id }
        createdAt = summary?.createdAt ?: clock()
        _state.value = UndercoverUiState(
            gameId = id,
            table = snap.table,
            speechLength = snap.speechLength,
            turnLimit = snap.turnLimit,
            customPrompt = snap.customPrompt,
            running = !snap.table.game.isFinished,
            finished = snap.table.game.isFinished,
        )
        if (!snap.table.game.isFinished) {
            runLoop(id, snap.table, snap.speechLength, snap.turnLimit, snap.customPrompt)
        }
        return true
    }

    suspend fun retryCurrentStep() {
        val s = _state.value
        val id = s.gameId ?: return
        val table = s.table ?: return
        if (table.game.isFinished) return
        _state.update { it.copy(running = true, error = null, failedSeat = null) }
        runLoop(id, table, s.speechLength, s.turnLimit, s.customPrompt)
    }

    fun updatePacing(speechLength: SpeechLength, turnLimit: TurnLimit) {
        _state.update { it.copy(speechLength = speechLength, turnLimit = turnLimit) }
    }

    fun clearError() {
        _state.update { it.copy(error = null, failedSeat = null) }
    }

    fun closeTable() {
        _state.value = UndercoverUiState()
    }

    private suspend fun runLoop(
        id: String,
        initial: UndercoverTable,
        speechLength: SpeechLength,
        turnLimit: TurnLimit,
        customPrompt: String?,
    ) {
        val agents = initial.game.players.associate { p -> p.seat to agentsFor(p) }
        val director = UndercoverDirector(
            agents = agents,
            random = random,
            clock = clock,
            speechLength = speechLength,
            turnLimit = turnLimit,
            customPrompt = customPrompt,
            onProgress = { progress -> _state.update { it.copy(progress = progress) } },
            onTranscript = { t -> _state.update { it.copy(table = t) } },
            onLive = { live -> _state.update { it.copy(live = live) } },
            onHumanTurn = { req -> _state.update { it.copy(humanTurn = req) } },
            awaitSpeechCatchUp = awaitSpeechCatchUp,
        )

        try {
            val done = director.play(initial) { updated ->
                val cur = _state.value
                store.save(
                    id = id,
                    table = updated,
                    createdAt = createdAt,
                    speechLength = cur.speechLength,
                    turnLimit = cur.turnLimit,
                    customPrompt = cur.customPrompt,
                )
            }
            val cur = _state.value
            store.save(
                id = id,
                table = done,
                createdAt = createdAt,
                speechLength = cur.speechLength,
                turnLimit = cur.turnLimit,
                customPrompt = cur.customPrompt,
            )
            _state.update {
                it.copy(
                    table = done,
                    progress = null,
                    live = null,
                    humanTurn = null,
                    running = false,
                    finished = true,
                    error = null,
                    failedSeat = null,
                )
            }
        } catch (ce: CancellationException) {
            _state.update {
                it.copy(running = false, progress = null, live = null, humanTurn = null)
            }
            throw ce
        } catch (err: UndercoverStepFailedException) {
            _state.update {
                it.copy(
                    running = false,
                    progress = null,
                    live = null,
                    humanTurn = null,
                    error = err.message ?: "请求失败，请检查模型配置后重试",
                    failedSeat = err.seat,
                )
            }
        } catch (err: Throwable) {
            _state.update {
                it.copy(
                    running = false,
                    progress = null,
                    live = null,
                    humanTurn = null,
                    error = err.message ?: "对局推进异常中断",
                )
            }
        }
    }
}
