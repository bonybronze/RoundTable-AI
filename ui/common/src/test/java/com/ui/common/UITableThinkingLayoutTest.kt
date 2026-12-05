package com.ui.common

import com.ui.common.table.UITableThinkingTail
import com.ui.common.table.computeTableThinkingBubbleLayout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UITableThinkingLayoutTest {

    @Test
    fun `顶部座位条下方的思考气泡朝上指向座位`() {
        val layout = computeTableThinkingBubbleLayout(
            anchorX = 42f,
            anchorY = 140f,
            screenWidthPx = 1080f,
            bubbleWidthPx = 408f,
            bubbleHeightPx = 216f,
            minTopPx = 208f,
            aboveGapPx = 60f,
            belowGapPx = 72f,
            cornerRadiusPx = 28f,
            tailHalfPx = 18f,
            marginPx = 16f,
        )
        assertTrue(layout.placeBelow)
        assertTrue(layout.bubbleTop > 140f)
        assertTrue(layout.tailBaseLocalX in 40f..368f)
        assertTrue(layout.tailTipLocalX <= layout.tailBaseLocalX)
    }

    @Test
    fun `两侧列席位上方的思考气泡朝下指向左右席位`() {
        val leftLayout = computeTableThinkingBubbleLayout(
            anchorX = 68f,
            anchorY = 720f,
            screenWidthPx = 1080f,
            bubbleWidthPx = 408f,
            bubbleHeightPx = 216f,
            minTopPx = 208f,
            aboveGapPx = 60f,
            belowGapPx = 72f,
            cornerRadiusPx = 28f,
            tailHalfPx = 18f,
            marginPx = 16f,
        )
        assertFalse(leftLayout.placeBelow)
        assertTrue(leftLayout.bubbleTop + 216f < 720f)
        assertTrue(leftLayout.tailTipLocalX <= leftLayout.tailBaseLocalX)

        val rightLayout = computeTableThinkingBubbleLayout(
            anchorX = 1012f,
            anchorY = 720f,
            screenWidthPx = 1080f,
            bubbleWidthPx = 408f,
            bubbleHeightPx = 216f,
            minTopPx = 208f,
            aboveGapPx = 60f,
            belowGapPx = 72f,
            cornerRadiusPx = 28f,
            tailHalfPx = 18f,
            marginPx = 16f,
        )
        assertFalse(rightLayout.placeBelow)
        assertTrue(rightLayout.bubbleTop + 216f < 720f)
        assertTrue(rightLayout.tailTipLocalX >= rightLayout.tailBaseLocalX)
    }

    @Test
    fun `取尾算法保留最后思考内容`() {
        val lines = UITableThinkingTail.lines("第一句铺垫。\n第二句推理正在不断追加直到最后一句结论。")
        assertTrue(lines.isNotEmpty())
        assertTrue(lines.last().contains("结论"))
    }
}
