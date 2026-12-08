package com.ui.common

import com.ui.common.table.UITableThinkingTail
import com.ui.common.table.computeTableThinkingBubbleLayout
import com.ui.common.table.computeTailGeometry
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

    @Test
    fun `斜向尖角在极左极右与上下朝向时两侧边单调不交叉重合`() {
        val scenarios = listOf(
            // 朝下居中
            Triple(false, 200f, 200f),
            // 朝下极端左偏（超出 tailLeftX）
            Triple(false, 80f, 52f),
            // 朝下极端右偏（超出 tailRightX）
            Triple(false, 320f, 355f),
            // 朝上左偏 & 右偏
            Triple(true, 90f, 65f),
            Triple(true, 300f, 330f),
        )
        for ((placeBelow, baseX, tipX) in scenarios) {
            val g = computeTailGeometry(
                width = 408f,
                height = 216f,
                cornerRadius = 28f,
                placeBelow = placeBelow,
                tailBaseLocalX = baseX,
                tailTipLocalX = tipX,
                tailHalfWidth = 18f,
                tailReach = 26f,
            )
            for (step in 0 until 20) {
                val u = step / 20f
                val oneMinusU = 1f - u
                val xL = oneMinusU * oneMinusU * g.tailLeftX + 2f * oneMinusU * u * g.ctrlLeftX + u * u * g.tipX
                val xR = oneMinusU * oneMinusU * g.tailRightX + 2f * oneMinusU * u * g.ctrlRightX + u * u * g.tipX
                assertTrue(
                    "placeBelow=$placeBelow baseX=$baseX tipX=$tipX u=$u 时左右边不应交叉或重合: xL=$xL xR=$xR",
                    xR > xL + 0.1f,
                )
            }
        }
    }
}
