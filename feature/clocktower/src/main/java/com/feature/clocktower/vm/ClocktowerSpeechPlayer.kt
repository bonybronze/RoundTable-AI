package com.feature.clocktower.vm

import com.core.tts.SpeechCandidate
import com.core.tts.SpeechEngine
import com.core.tts.SpeechFilter
import com.core.tts.SpeechQueue
import com.core.tts.SpeechTiming
import com.feature.clocktower.engine.ClocktowerMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

internal class ClocktowerSpeechPlayer(
    private val scope: CoroutineScope,
    private val engine: SpeechEngine,
    private val queue: SpeechQueue = SpeechQueue(),
    private val lineTimeoutMs: (String) -> Long = SpeechTiming::totalTimeoutMs,
    private val catchUpTimeoutMs: Long = SpeechTiming.CATCH_UP_TIMEOUT_MS,
) {
    private val _autoSpeak = MutableStateFlow(true)
    val autoSpeak: StateFlow<Boolean> = _autoSpeak.asStateFlow()

    private val _speechReady = MutableStateFlow(engine.available)
    val speechReady: StateFlow<Boolean> = _speechReady.asStateFlow()

    private val _revealedIndex = MutableStateFlow(-1)
    val revealedIndex: StateFlow<Int> = _revealedIndex.asStateFlow()

    private val _speakingSeat = MutableStateFlow<Int?>(null)
    val speakingSeat: StateFlow<Int?> = _speakingSeat.asStateFlow()

    private val _speechBusy = MutableStateFlow(false)
    val speechBusy: StateFlow<Boolean> = _speechBusy.asStateFlow()

    private var speakJob: Job? = null
    private var seatVoiceIds: Map<Int, String?> = emptyMap()
    private var seatTtsConfigIds: Map<Int, String?> = emptyMap()

    init {
        engine.onReady = { ready -> _speechReady.value = ready }
        if (engine.initialized) _speechReady.value = engine.available
    }

    fun refreshAfterCredentialsLoaded() {
        engine.retry()
        _speechReady.value = engine.available
    }

    fun configureVoices(voiceIds: Map<Int, String?>, ttsConfigIds: Map<Int, String?>) {
        seatVoiceIds = voiceIds
        seatTtsConfigIds = ttsConfigIds
    }

    fun setAutoSpeak(enabled: Boolean, currentTranscriptSize: Int) {
        _autoSpeak.value = enabled
        if (enabled) {
            skipTo(currentTranscriptSize)
            if (!engine.initialized || !engine.available) engine.retry()
        } else {
            stop(clearQueue = true)
        }
    }

    fun offer(transcript: List<ClocktowerMessage>, humanSeat: Int?) {
        if (!_autoSpeak.value) return
        val candidates = transcript.map { msg ->
            val speakable = SpeechFilter.speakable(
                isPublicSpeech = msg.isSpokenOutLoud && msg.isPublic,
                speakerSeat = msg.seat,
                selfSeat = humanSeat,
                text = msg.text,
                readEverything = false,
                isInnerThought = !msg.isSpokenOutLoud,
            )
            SpeechCandidate(
                text = msg.text,
                speakable = speakable,
                voiceId = msg.seat?.let { seatVoiceIds[it] },
                ttsConfigId = msg.seat?.let { seatTtsConfigIds[it] },
                seat = msg.seat,
            )
        }
        val added = queue.offer(candidates)
        if (added.isNotEmpty()) {
            if (added.any { it.speakable }) {
                _speechBusy.value = true
            }
            startSpeakLoop()
        }
    }

    suspend fun awaitCaughtUp(transcriptSize: Int) {
        if (!_autoSpeak.value || !_speechReady.value) return
        val target = transcriptSize - 1
        if (target <= _revealedIndex.value) return
        withTimeoutOrNull(catchUpTimeoutMs) {
            combine(_revealedIndex, _autoSpeak) { revealed, speak -> revealed >= target || !speak }
                .first { it }
        }
    }

    fun reset(fromIndex: Int) {
        queue.reset(fromIndex)
        _revealedIndex.value = fromIndex - 1
        _speakingSeat.value = null
        _speechBusy.value = false
    }

    fun skipTo(index: Int) {
        queue.skipTo(index)
        _revealedIndex.value = queue.revealedIndex
        _speechBusy.value = false
    }

    fun stop(clearQueue: Boolean) {
        speakJob?.cancel()
        speakJob = null
        if (clearQueue) queue.clear()
        _speakingSeat.value = null
        _speechBusy.value = false
        engine.stop()
    }

    fun release() {
        stop(clearQueue = true)
        engine.onReady = null
        engine.release()
    }

    private fun startSpeakLoop() {
        if (speakJob?.isActive == true) return
        speakJob = scope.launch {
            val self = coroutineContext[Job]
            try {
                while (isActive && _autoSpeak.value) {
                    val line = queue.poll() ?: break
                    _revealedIndex.value = queue.revealedIndex
                    if (!line.speakable) continue
                    _speechBusy.value = true
                    _speakingSeat.value = line.seat
                    withTimeoutOrNull(lineTimeoutMs(line.text)) {
                        suspendCancellableCoroutine<Unit> { cont ->
                            engine.speak(
                                text = line.text,
                                utteranceId = line.index.toString(),
                                onDone = { if (cont.isActive) cont.resume(Unit) },
                                voiceId = line.voiceId,
                                ttsConfigId = line.ttsConfigId,
                            )
                            cont.invokeOnCancellation { engine.stop() }
                        }
                    } ?: engine.stop()
                    if (speakJob === self) _speakingSeat.value = null
                }
            } finally {
                if (speakJob === self) {
                    speakJob = null
                    _speakingSeat.value = null
                    _speechBusy.value = false
                }
            }
        }
    }
}
