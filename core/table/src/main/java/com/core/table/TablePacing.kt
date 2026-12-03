package com.core.table

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** 一步是「做决定」还是「发表对话」。两者时限与超时降级语义不同。 */
enum class TurnKind {
    DECISION,
    SPEECH,
}

/** 通用思考/发言限时配置（0 表示不设限）。 */
data class TableTurnLimit(
    val label: String,
    val decisionSeconds: Int,
    val speechSeconds: Int,
) {
    val decisionMs: Long get() = decisionSeconds * 1000L
    val speechMs: Long get() = speechSeconds * 1000L

    companion object {
        val FAST = TableTurnLimit("快速", decisionSeconds = 30, speechSeconds = 60)
        val STANDARD = TableTurnLimit("标准", decisionSeconds = 60, speechSeconds = 90)
        val RELAXED = TableTurnLimit("宽松", decisionSeconds = 120, speechSeconds = 150)
        val UNLIMITED = TableTurnLimit("不限", decisionSeconds = 0, speechSeconds = 0)
    }
}

/** 单个桌游席位的耗时与超时统计。 */
data class SeatTiming(
    val seat: Int,
    val lastMs: Long = 0L,
    val totalMs: Long = 0L,
    val turns: Int = 0,
    val timeouts: Int = 0,
    val dayLastMs: Long = 0L,
    val dayTotalMs: Long = 0L,
    val dayTurns: Int = 0,
    val dayTimeouts: Int = 0,
) {
    val averageMs: Long get() = if (turns == 0) 0L else totalMs / turns
    val dayAverageMs: Long get() = if (dayTurns == 0) 0L else dayTotalMs / dayTurns
}

/**
 * 通用牌桌节奏控制器：管理步时限制、连续超时降级关思考、隐藏时段（如夜间）统计隔离以及「催一下」广播版本号。
 */
class TablePacing(
    limit: TableTurnLimit = TableTurnLimit.STANDARD,
    thinkingOff: Set<Int> = emptySet(),
    val disableAfterConsecutiveTimeouts: Int = DEFAULT_DISABLE_AFTER_CONSECUTIVE_TIMEOUTS,
) {
    private val consecutiveTimeouts = mutableMapOf<Int, Int>()
    private val _limit = MutableStateFlow(limit)
    val limit: StateFlow<TableTurnLimit> = _limit.asStateFlow()

    private val _thinkingOff = MutableStateFlow(thinkingOff)
    val thinkingOff: StateFlow<Set<Int>> = _thinkingOff.asStateFlow()

    val allThinkingOff: Set<Int> get() = _thinkingOff.value + _hiddenThinkingOff.value

    private val _publicThinkingOff = MutableStateFlow<Set<Int>>(emptySet())
    val publicThinkingOff: StateFlow<Set<Int>> = _publicThinkingOff.asStateFlow()

    private val _hiddenThinkingOff = MutableStateFlow<Set<Int>>(thinkingOff)
    val hiddenThinkingOff: StateFlow<Set<Int>> = _hiddenThinkingOff.asStateFlow()

    private val _timings = MutableStateFlow<Map<Int, SeatTiming>>(emptyMap())
    val timings: StateFlow<Map<Int, SeatTiming>> = _timings.asStateFlow()

    private val _nudgeEpoch = MutableStateFlow(0L)
    val nudgeEpoch: StateFlow<Long> = _nudgeEpoch.asStateFlow()

    fun nudge() {
        _nudgeEpoch.update { it + 1L }
    }

    val currentLimit: TableTurnLimit get() = _limit.value

    var overrideMs: Long? = null
    var overrideThinkingMs: Long? = null
    var overrideSpeechMs: Long? = null
    var overrideConcludeMs: Long? = null
    var overrideStallMs: Long? = null

    fun limitMs(kind: TurnKind): Long = when (kind) {
        TurnKind.DECISION -> overrideThinkingMs ?: overrideMs ?: currentLimit.decisionMs
        TurnKind.SPEECH -> overrideSpeechMs ?: overrideMs ?: currentLimit.speechMs
    }

    fun streamStallMs(startedOutput: Boolean, bounded: Boolean): Long {
        overrideStallMs?.let { return it }
        return when {
            startedOutput -> DEFAULT_MID_STREAM_STALL_MS
            !bounded -> DEFAULT_INITIAL_STALL_MS
            else -> 0L
        }
    }

    fun setLimit(next: TableTurnLimit) {
        _limit.value = next
    }

    fun thinkingAllowed(seat: Int, roleDefault: Boolean): Boolean =
        roleDefault && seat !in _thinkingOff.value && seat !in _hiddenThinkingOff.value

    fun disableThinking(seat: Int, hidden: Boolean = false) {
        if (hidden) {
            _hiddenThinkingOff.update { it + seat }
        } else {
            _publicThinkingOff.update { it + seat }
        }
        _thinkingOff.update { it + seat }
    }

    private fun enableThinking(seat: Int) {
        synchronized(consecutiveTimeouts) { consecutiveTimeouts.remove(seat) }
        _publicThinkingOff.update { it - seat }
        _hiddenThinkingOff.update { it - seat }
        _thinkingOff.update { it - seat }
    }

    fun resetSeat(seat: Int) {
        synchronized(consecutiveTimeouts) { consecutiveTimeouts.remove(seat) }
        _publicThinkingOff.update { it - seat }
        _hiddenThinkingOff.update { it - seat }
        _thinkingOff.update { it - seat }
        _timings.update { it - seat }
    }

    fun recordTimeout(
        seat: Int,
        elapsedMs: Long,
        kind: TurnKind,
        hidden: Boolean = false,
    ): Boolean {
        record(seat, elapsedMs, kind, timedOut = true, hidden = hidden)
        val streak = synchronized(consecutiveTimeouts) {
            val next = (consecutiveTimeouts[seat] ?: 0) + 1
            consecutiveTimeouts[seat] = next
            next
        }
        val shouldDisable = streak >= disableAfterConsecutiveTimeouts.coerceAtLeast(1)
        if (shouldDisable) {
            disableThinking(seat, hidden = hidden)
        }
        return shouldDisable
    }

    fun setThinking(seat: Int, on: Boolean) {
        if (on) enableThinking(seat) else disableThinking(seat)
    }

    fun record(
        seat: Int,
        elapsedMs: Long,
        kind: TurnKind,
        timedOut: Boolean,
        hidden: Boolean = false,
    ) {
        if (!timedOut) {
            synchronized(consecutiveTimeouts) { consecutiveTimeouts.remove(seat) }
        }
        val spent = elapsedMs.coerceAtLeast(0L)
        _timings.update { current ->
            val before = current[seat] ?: SeatTiming(seat)
            current + (seat to before.copy(
                lastMs = spent,
                totalMs = before.totalMs + spent,
                turns = before.turns + 1,
                timeouts = before.timeouts + if (timedOut) 1 else 0,
                dayLastMs = if (hidden) before.dayLastMs else spent,
                dayTotalMs = if (hidden) before.dayTotalMs else before.dayTotalMs + spent,
                dayTurns = before.dayTurns + if (hidden) 0 else 1,
                dayTimeouts = before.dayTimeouts + if (!hidden && timedOut) 1 else 0,
            ))
        }
    }

    fun reset(limit: TableTurnLimit, thinkingOff: Set<Int> = emptySet()) {
        synchronized(consecutiveTimeouts) { consecutiveTimeouts.clear() }
        _limit.value = limit
        _publicThinkingOff.value = emptySet()
        _hiddenThinkingOff.value = thinkingOff
        _thinkingOff.value = thinkingOff
        _timings.value = emptyMap()
    }

    fun restore(limit: TableTurnLimit, thinkingOff: Set<Int>) {
        synchronized(consecutiveTimeouts) { consecutiveTimeouts.clear() }
        _limit.value = limit
        _publicThinkingOff.value = emptySet()
        _hiddenThinkingOff.value = thinkingOff
        _thinkingOff.value = thinkingOff
    }

    companion object {
        const val DEFAULT_DISABLE_AFTER_CONSECUTIVE_TIMEOUTS = 2
        const val DEFAULT_MID_STREAM_STALL_MS = 60_000L
        const val DEFAULT_INITIAL_STALL_MS = 150_000L
    }
}
