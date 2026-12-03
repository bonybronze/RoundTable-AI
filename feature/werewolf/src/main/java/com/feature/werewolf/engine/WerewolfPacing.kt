package com.feature.werewolf.engine

import com.core.table.TablePacing
import com.core.table.TableTurnLimit
import com.feature.werewolf.game.Phase
import com.feature.werewolf.game.WerewolfTurnLimit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

typealias TurnKind = com.core.table.TurnKind
typealias SeatTiming = com.core.table.SeatTiming

/** 某一步超时了。给界面留一条可以显示的记录，而不是悄悄降级。 */
data class TurnTimeout(
    val seat: Int,
    val kind: TurnKind,
    val limitMs: Long,
    val elapsedMs: Long,
    val phase: Phase = Phase.FINISHED,
    val at: Long = System.currentTimeMillis(),
    val thinkingDisabled: Boolean = false,
) {
    val limitSeconds: Int get() = (limitMs / 1000L).toInt()
}

private fun WerewolfTurnLimit.toTableLimit(): TableTurnLimit =
    TableTurnLimit(label = label, decisionSeconds = decisionSeconds, speechSeconds = speechSeconds)

/**
 * 狼人杀一局的节奏控制：委托给 `:core:table` 的 [TablePacing]，保留狼人杀档位枚举类型。
 */
class WerewolfPacing(
    limit: WerewolfTurnLimit = WerewolfTurnLimit.STANDARD,
    thinkingOff: Set<Int> = emptySet(),
    val disableAfterConsecutiveTimeouts: Int = DEFAULT_DISABLE_AFTER_CONSECUTIVE_TIMEOUTS,
) {
    val core = TablePacing(
        limit = limit.toTableLimit(),
        thinkingOff = thinkingOff,
        disableAfterConsecutiveTimeouts = disableAfterConsecutiveTimeouts,
    )

    private val _limit = MutableStateFlow(limit)
    val limit: StateFlow<WerewolfTurnLimit> = _limit.asStateFlow()

    val thinkingOff: StateFlow<Set<Int>> get() = core.thinkingOff
    val allThinkingOff: Set<Int> get() = core.allThinkingOff
    val playerThinkingOff: StateFlow<Set<Int>> get() = core.publicThinkingOff
    val nightThinkingOff: StateFlow<Set<Int>> get() = core.hiddenThinkingOff
    val timings: StateFlow<Map<Int, SeatTiming>> get() = core.timings
    val nudgeEpoch: StateFlow<Long> get() = core.nudgeEpoch

    fun nudge() = core.nudge()

    val currentLimit: WerewolfTurnLimit get() = _limit.value

    internal var overrideMs: Long?
        get() = core.overrideMs
        set(value) {
            core.overrideMs = value
        }

    internal var overrideThinkingMs: Long?
        get() = core.overrideThinkingMs
        set(value) {
            core.overrideThinkingMs = value
        }

    internal var overrideSpeechMs: Long?
        get() = core.overrideSpeechMs
        set(value) {
            core.overrideSpeechMs = value
        }

    internal var overrideConcludeMs: Long?
        get() = core.overrideConcludeMs
        set(value) {
            core.overrideConcludeMs = value
        }

    internal var overrideStallMs: Long?
        get() = core.overrideStallMs
        set(value) {
            core.overrideStallMs = value
        }

    fun limitMs(kind: TurnKind): Long = core.limitMs(kind)

    fun streamStallMs(startedOutput: Boolean, bounded: Boolean): Long =
        core.streamStallMs(startedOutput, bounded)

    fun setLimit(next: WerewolfTurnLimit) {
        _limit.value = next
        core.setLimit(next.toTableLimit())
    }

    fun thinkingAllowed(seat: Int, roleDefault: Boolean): Boolean =
        core.thinkingAllowed(seat, roleDefault)

    fun disableThinking(seat: Int, night: Boolean = false) =
        core.disableThinking(seat, hidden = night)

    fun resetSeat(seat: Int) = core.resetSeat(seat)

    fun recordTimeout(
        seat: Int,
        elapsedMs: Long,
        kind: TurnKind,
        night: Boolean = false,
    ): Boolean = core.recordTimeout(seat, elapsedMs, kind, hidden = night)

    fun setThinking(seat: Int, on: Boolean) = core.setThinking(seat, on)

    fun record(seat: Int, elapsedMs: Long, kind: TurnKind, timedOut: Boolean, night: Boolean = false) =
        core.record(seat, elapsedMs, kind, timedOut, hidden = night)

    fun reset(limit: WerewolfTurnLimit, thinkingOff: Set<Int> = emptySet()) {
        _limit.value = limit
        core.reset(limit.toTableLimit(), thinkingOff)
    }

    fun restore(limit: WerewolfTurnLimit, thinkingOff: Set<Int>) {
        _limit.value = limit
        core.restore(limit.toTableLimit(), thinkingOff)
    }

    companion object {
        const val DEFAULT_DISABLE_AFTER_CONSECUTIVE_TIMEOUTS = TablePacing.DEFAULT_DISABLE_AFTER_CONSECUTIVE_TIMEOUTS
        const val DEFAULT_MID_STREAM_STALL_MS = TablePacing.DEFAULT_MID_STREAM_STALL_MS
        const val DEFAULT_INITIAL_STALL_MS = TablePacing.DEFAULT_INITIAL_STALL_MS
    }
}
