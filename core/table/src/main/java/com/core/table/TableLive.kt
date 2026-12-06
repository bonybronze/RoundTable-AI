package com.core.table

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * 并发思考气泡占锁协调器：确保同一时刻屏幕上只有一个座位占据 live 思考框，避免界面来回闪烁。
 */
class ThinkingBubbleCoordinator {
    private var owner: Int? = null
    private val lock = Any()

    fun claim(seat: Int): Boolean = synchronized(lock) {
        if (owner == null || owner == seat) {
            owner = seat
            true
        } else {
            false
        }
    }

    fun release(seat: Int) {
        synchronized(lock) {
            if (owner == seat) owner = null
        }
    }

    fun isIdle(): Boolean = synchronized(lock) { owner == null }

    suspend fun clearAndRelease(
        seat: Int,
        holdsBubble: Boolean,
        clearLive: suspend () -> Unit,
    ) {
        if (holdsBubble) {
            withContext(NonCancellable) { clearLive() }
            release(seat)
        } else if (isIdle()) {
            withContext(NonCancellable) { clearLive() }
        }
    }
}

/** 标记当前协程所属并发批创建时的「催一下」版本号。 */
data class NudgeBatchAnchor(val epoch: Long) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<NudgeBatchAnchor>
}

/**
 * 滑动窗口 + 慢车道并发调度器：
 * 为历史耗时最长的成员分配独立慢车道，其余成员共享快车道窗口并发、完成即补位。
 */
suspend fun <T, R> windowedAsync(
    items: List<T>,
    window: Int = 3,
    slowLane: T? = null,
    nudgeEpoch: Long = 0L,
    onTick: suspend (done: Int, total: Int, pending: List<T>) -> Unit = { _, _, _ -> },
    block: suspend (T) -> R,
): List<R> {
    val pending = items.toMutableList()
    val lock = Any()
    var done = 0
    val useSlowLane = slowLane != null && items.size > window
    val fastWindow = if (useSlowLane) (window - 1).coerceAtLeast(1) else window
    val gate = Semaphore(fastWindow)
    onTick(0, items.size, pending.toList())
    val batchAnchor = NudgeBatchAnchor(nudgeEpoch)
    return coroutineScope {
        withContext(batchAnchor) {
            items.map { item ->
                async {
                    if (useSlowLane && item == slowLane) {
                        val result = block(item)
                        synchronized(lock) {
                            done++
                            pending.remove(item)
                        }
                        onTick(done, items.size, pending.toList())
                        result
                    } else {
                        gate.acquire()
                        try {
                            val result = block(item)
                            synchronized(lock) {
                                done++
                                pending.remove(item)
                            }
                            onTick(done, items.size, pending.toList())
                            result
                        } finally {
                            gate.release()
                        }
                    }
                }
            }.awaitAll()
        }
    }
}
