package com.ui.common.table

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * 纯状态追踪器，实现类 Telegram 的消息列表“触底自动跟随 / 上滑停留计未读”机制。
 */
class StickyFeedTrackState<ID>(
    initialLastId: ID? = null,
) {
    var isPinnedToBottom: Boolean = true
        private set

    var unreadCount: Int = 0
        private set

    private var seenLastId: ID? = initialLastId

    fun onUserScroll(
        isScrollInProgress: Boolean,
        atBottom: Boolean,
        isProgrammaticScroll: Boolean,
        currentIds: List<ID>,
    ) {
        if (isProgrammaticScroll) return
        if (atBottom) {
            isPinnedToBottom = true
            seenLastId = currentIds.lastOrNull()
            unreadCount = 0
        } else if (isScrollInProgress) {
            isPinnedToBottom = false
        }
    }

    /** 更新当前消息列表并返回是否应随最新条目贴底滚动。 */
    fun onItemsUpdated(currentIds: List<ID>): Boolean {
        if (isPinnedToBottom) {
            seenLastId = currentIds.lastOrNull()
            unreadCount = 0
            return true
        }
        val anchorIdx = seenLastId?.let { id -> currentIds.indexOfLast { it == id } } ?: -1
        unreadCount = if (anchorIdx >= 0) {
            (currentIds.size - 1 - anchorIdx).coerceAtLeast(0)
        } else {
            currentIds.size
        }
        return false
    }

    fun onJumpToBottom(currentIds: List<ID>) {
        isPinnedToBottom = true
        seenLastId = currentIds.lastOrNull()
        unreadCount = 0
    }

    fun resetBaseline(currentIds: List<ID>, stayPinned: Boolean = true) {
        seenLastId = currentIds.lastOrNull()
        unreadCount = 0
        isPinnedToBottom = stayPinned
    }
}

@Stable
class StickyFeedScrollState<ID> internal constructor(
    val listState: LazyListState,
    private val tracker: StickyFeedTrackState<ID>,
) {
    var isPinnedToBottom by mutableStateOf(tracker.isPinnedToBottom)
        private set

    var unreadCount by mutableIntStateOf(tracker.unreadCount)
        private set

    private var programmaticScrolling: Boolean = false

    private fun syncUi() {
        isPinnedToBottom = tracker.isPinnedToBottom
        unreadCount = tracker.unreadCount
    }

    internal fun onScrollState(
        isScrollInProgress: Boolean,
        atBottom: Boolean,
        currentIds: List<ID>,
    ) {
        tracker.onUserScroll(
            isScrollInProgress = isScrollInProgress,
            atBottom = atBottom,
            isProgrammaticScroll = programmaticScrolling,
            currentIds = currentIds,
        )
        syncUi()
    }

    internal fun onItemsUpdated(currentIds: List<ID>): Boolean {
        val shouldFollow = tracker.onItemsUpdated(currentIds)
        syncUi()
        return shouldFollow
    }

    internal fun resetBaseline(currentIds: List<ID>, stayPinned: Boolean = true) {
        tracker.resetBaseline(currentIds, stayPinned = stayPinned)
        syncUi()
    }

    internal suspend fun scrollInstant(targetIndex: Int) {
        if (targetIndex < 0) return
        programmaticScrolling = true
        try {
            listState.scrollToItem(targetIndex)
        } finally {
            programmaticScrolling = false
        }
    }

    suspend fun jumpToBottom(
        currentIds: List<ID>,
        targetIndexProvider: () -> Int,
    ) {
        tracker.onJumpToBottom(currentIds)
        syncUi()
        val target = targetIndexProvider()
        if (target < 0) return
        programmaticScrolling = true
        try {
            listState.animateScrollToItem(target)
            val updatedTarget = targetIndexProvider()
            if (updatedTarget > target) {
                listState.scrollToItem(updatedTarget)
            }
        } finally {
            programmaticScrolling = false
        }
    }
}

@Composable
fun <ID> rememberStickyFeedScrollState(
    itemIds: List<ID>,
    lastTargetIndex: Int,
    liveUpdateKeys: Array<Any?> = emptyArray(),
    filterResetKey: Any? = Unit,
    bottomTolerancePx: Int = 24,
): StickyFeedScrollState<ID> {
    val listState = rememberLazyListState()
    val state = remember(listState) {
        StickyFeedScrollState(
            listState = listState,
            tracker = StickyFeedTrackState(initialLastId = itemIds.lastOrNull()),
        )
    }
    val latestIds = rememberUpdatedState(itemIds)

    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()
            val contentEnd = info.viewportEndOffset - info.afterContentPadding
            val nearLastBottom = lastVisible != null &&
                lastVisible.index >= info.totalItemsCount - 1 &&
                (lastVisible.offset + lastVisible.size) <= contentEnd + bottomTolerancePx
            val atBottom = info.totalItemsCount == 0 || !listState.canScrollForward || nearLastBottom
            listState.isScrollInProgress to atBottom
        }
            .distinctUntilChanged()
            .collect { (inProgress, atBottom) ->
                state.onScrollState(
                    isScrollInProgress = inProgress,
                    atBottom = atBottom,
                    currentIds = latestIds.value,
                )
            }
    }

    LaunchedEffect(filterResetKey) {
        state.resetBaseline(latestIds.value, stayPinned = true)
    }

    LaunchedEffect(itemIds, lastTargetIndex, *liveUpdateKeys) {
        val shouldFollow = state.onItemsUpdated(itemIds)
        if (shouldFollow && lastTargetIndex >= 0) {
            state.scrollInstant(lastTargetIndex)
        }
    }

    return state
}
