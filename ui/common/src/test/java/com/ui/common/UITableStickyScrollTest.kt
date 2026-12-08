package com.ui.common

import com.ui.common.table.StickyFeedTrackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UITableStickyScrollTest {

    @Test
    fun `在最底部时收到新消息持续自动跟随且不累计未读数`() {
        val tracker = StickyFeedTrackState(initialLastId = "m1")
        assertTrue(tracker.isPinnedToBottom)
        assertEquals(0, tracker.unreadCount)

        assertTrue(tracker.onItemsUpdated(listOf("m1", "m2")))
        assertTrue(tracker.isPinnedToBottom)
        assertEquals(0, tracker.unreadCount)

        // 新消息刚插入时在滚动落地前处于非手势触底瞬间，不得误判为用户离开底部
        tracker.onUserScroll(
            isScrollInProgress = false,
            atBottom = false,
            isProgrammaticScroll = false,
            currentIds = listOf("m1", "m2", "m3"),
        )
        assertTrue(tracker.isPinnedToBottom)
        assertTrue(tracker.onItemsUpdated(listOf("m1", "m2", "m3")))
        assertEquals(0, tracker.unreadCount)
    }

    @Test
    fun `上滑离开底部后停留在原位并准确统计新增未读条数`() {
        val tracker = StickyFeedTrackState(initialLastId = "m2")
        tracker.onUserScroll(
            isScrollInProgress = true,
            atBottom = false,
            isProgrammaticScroll = false,
            currentIds = listOf("m1", "m2"),
        )
        assertFalse(tracker.isPinnedToBottom)

        // 用户松手停在历史消息处
        tracker.onUserScroll(
            isScrollInProgress = false,
            atBottom = false,
            isProgrammaticScroll = false,
            currentIds = listOf("m1", "m2"),
        )
        assertFalse(tracker.isPinnedToBottom)

        // 连续新增 3 条消息，应停在原地不自动滚动，并累计 3 条未读
        assertFalse(tracker.onItemsUpdated(listOf("m1", "m2", "m3")))
        assertEquals(1, tracker.unreadCount)
        assertFalse(tracker.onItemsUpdated(listOf("m1", "m2", "m3", "m4", "m5")))
        assertEquals(3, tracker.unreadCount)
    }

    @Test
    fun `手动滑回底部或点击回到底部后清零未读并恢复自动跟随`() {
        val tracker = StickyFeedTrackState(initialLastId = "m2")
        tracker.onUserScroll(true, atBottom = false, isProgrammaticScroll = false, listOf("m1", "m2"))
        tracker.onItemsUpdated(listOf("m1", "m2", "m3", "m4"))
        assertEquals(2, tracker.unreadCount)

        // 手动滑回最底部
        tracker.onUserScroll(true, atBottom = true, isProgrammaticScroll = false, listOf("m1", "m2", "m3", "m4"))
        assertTrue(tracker.isPinnedToBottom)
        assertEquals(0, tracker.unreadCount)
        assertTrue(tracker.onItemsUpdated(listOf("m1", "m2", "m3", "m4", "m5")))
        assertEquals(0, tracker.unreadCount)

        // 再次上滑 -> 累计 1 条 -> 点击跳转按钮回到最新
        tracker.onUserScroll(true, atBottom = false, isProgrammaticScroll = false, listOf("m1", "m2", "m3", "m4", "m5"))
        tracker.onItemsUpdated(listOf("m1", "m2", "m3", "m4", "m5", "m6"))
        assertEquals(1, tracker.unreadCount)

        tracker.onJumpToBottom(listOf("m1", "m2", "m3", "m4", "m5", "m6"))
        assertTrue(tracker.isPinnedToBottom)
        assertEquals(0, tracker.unreadCount)
    }

    @Test
    fun `程序化自动滚动过程中不会因中间帧未触底而错误解除贴底`() {
        val tracker = StickyFeedTrackState(initialLastId = "m1")
        tracker.onUserScroll(
            isScrollInProgress = true,
            atBottom = false,
            isProgrammaticScroll = true,
            currentIds = listOf("m1", "m2"),
        )
        assertTrue(tracker.isPinnedToBottom)
        assertEquals(0, tracker.unreadCount)
    }
}
