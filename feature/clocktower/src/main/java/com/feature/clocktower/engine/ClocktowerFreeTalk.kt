package com.feature.clocktower.engine

import com.feature.clocktower.game.ClocktowerPlayer
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.selects.select

sealed interface ClocktowerLiveAction {
    data class PublicSpeech(val text: String) : ClocktowerLiveAction
    data class SlayerShot(val targetSeat: Int) : ClocktowerLiveAction
}

/**
 * 局中实时控制通道（用于自由私聊/公聊阶段的随时插话、猎手随时开枪、提前结束倒计时推进下一阶段）。
 */
class ClocktowerLiveControls {
    private val openSpeechChannel = Channel<String>(Channel.UNLIMITED)
    private val slayerShotChannel = Channel<Int>(Channel.UNLIMITED)

    private val _advanceEpoch = MutableStateFlow(0)
    val advanceEpoch: StateFlow<Int> = _advanceEpoch.asStateFlow()

    fun sendPublicSpeech(text: String) {
        val clean = text.trim()
        if (clean.isNotEmpty()) {
            openSpeechChannel.trySend(clean)
        }
    }

    fun pollPublicSpeeches(): List<String> = buildList {
        while (true) {
            val next = openSpeechChannel.tryReceive().getOrNull() ?: break
            add(next)
        }
    }

    suspend fun awaitPublicSpeech(): String = openSpeechChannel.receive()

    suspend fun awaitAction(): ClocktowerLiveAction = select {
        openSpeechChannel.onReceive { ClocktowerLiveAction.PublicSpeech(it) }
        slayerShotChannel.onReceive { ClocktowerLiveAction.SlayerShot(it) }
    }

    fun fireSlayerShot(targetSeat: Int) {
        slayerShotChannel.trySend(targetSeat)
    }

    fun pollSlayerShot(): Int? = slayerShotChannel.tryReceive().getOrNull()

    fun advancePhase() {
        _advanceEpoch.update { it + 1 }
    }

    fun reset() {
        while (openSpeechChannel.tryReceive().isSuccess) {
            // drain
        }
        while (slayerShotChannel.tryReceive().isSuccess) {
            // drain
        }
        _advanceEpoch.value = 0
    }
}

private val SEAT_MENTION_REGEX = Regex("""(\d{1,2})\s*号""")

/** 从一段发言里提取被点名的有效座位号（排除发言人自身）。 */
internal fun extractMentionedSeats(
    text: String,
    validSeats: Set<Int>,
    excludeSeat: Int,
): List<Int> {
    if (text.isBlank()) return emptyList()
    return SEAT_MENTION_REGEX.findAll(text)
        .mapNotNull { it.groupValues[1].toIntOrNull() }
        .filter { it in validSeats && it != excludeSeat }
        .distinct()
        .toList()
}

/**
 * 动态公聊接麦调度器（模拟线下自由抢麦、被点名/对跳优先反驳，而非死板 1..N 顺时针轮流）：
 * - 被刚刚发言的人点名且尚未回应的座位优先级最高（存活优先）；
 * - 当天还未发过言的座位享有保底高优先级（存活高于已出局）；
 * - 同一人连续抢麦或超次会大幅降权，避免垄断话语权。
 */
internal fun pickNextPublicSpeaker(
    players: List<ClocktowerPlayer>,
    spokenCounts: Map<Int, Int>,
    pendingMentions: List<Int>,
    lastSpeaker: Int?,
    maxSpeechesPerSeat: Int = 2,
    includeHumans: Boolean = false,
): Int? {
    val eligible = players.filter { p ->
        (includeHumans || !p.isHuman) && (spokenCounts[p.seat] ?: 0) < maxSpeechesPerSeat
    }
    if (eligible.isEmpty()) return null

    val eligibleSeats = eligible.map { it.seat }.toSet()
    val mentionedSet = pendingMentions.filter { it in eligibleSeats }.toSet()

    // 若所有人今天至少都发过一次言，且此刻无人被点名需要回应，则自然收敛进入下一阶段
    val allSpokeOnce = eligible.all { (spokenCounts[it.seat] ?: 0) >= 1 }
    if (allSpokeOnce && mentionedSet.isEmpty()) return null

    return eligible.maxByOrNull { p ->
        val spoke = spokenCounts[p.seat] ?: 0
        var score = 0
        if (p.seat in mentionedSet) score += 100
        if (spoke == 0) {
            score += if (p.alive) 65 else 35
        } else {
            score -= spoke * 40
        }
        if (p.alive) score += 15
        if (p.seat == lastSpeaker) score -= 90
        score * 100 - p.seat
    }?.seat
}
