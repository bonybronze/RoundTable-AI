package com.ui.agent.live2d

import com.ui.agent.Live2DHeadAnchor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Live2DChatHelpersTest {

    @Test
    fun headStackSitsDiagonallyAboveCrownWithTopMargin() {
        val anchor = Live2DHeadAnchor(
            centerX = 0.50f,
            topY = 0.30f,
            rightX = 0.62f,
            midY = 0.38f
        )
        val gapPx = 36
        val stageWidth = 1080
        val stageHeight = 1400
        val topMarginPx = 72
        val crownTopPx = (stageHeight * anchor.topY).toInt()
        val crownCenterX = (stageWidth * anchor.centerX).toInt()

        val smallPlacement = computeHeadBubbleStackPlacement(
            stageWidthPx = stageWidth,
            stageHeightPx = stageHeight,
            headAnchor = anchor,
            stackWidthPx = 460,
            stackHeightPx = 110,
            marginPx = 24,
            gapAboveCrownPx = gapPx,
            topMarginPx = topMarginPx
        )
        val tallerPlacement = computeHeadBubbleStackPlacement(
            stageWidthPx = stageWidth,
            stageHeightPx = stageHeight,
            headAnchor = anchor,
            stackWidthPx = 460,
            stackHeightPx = 260,
            marginPx = 24,
            gapAboveCrownPx = gapPx,
            topMarginPx = topMarginPx
        )

        // 气泡重心相对头部中心明显右移到斜上方，且顶距不小于 topMarginPx
        assertTrue(smallPlacement.stackX + 230 > crownCenterX + 80)
        assertTrue(smallPlacement.stackY >= topMarginPx)
        assertTrue(tallerPlacement.stackY >= topMarginPx)
        assertEquals(smallPlacement.anchorBottomY, tallerPlacement.anchorBottomY)
        assertTrue(tallerPlacement.stackY < smallPlacement.stackY)
        // 引导圆点斜向连往气泡底边：mediumDot 比 smallDot 更靠右且更高
        assertTrue(smallPlacement.mediumDotY > smallPlacement.anchorBottomY)
        assertTrue(smallPlacement.smallDotY > smallPlacement.mediumDotY)
        assertTrue(smallPlacement.mediumDotX > smallPlacement.smallDotX)
        assertTrue(smallPlacement.smallDotY < crownTopPx + 40)
    }

    @Test
    fun headStackClampsHorizontallyAndFlipsWhenHeadNearRight() {
        val anchor = Live2DHeadAnchor(
            centerX = 0.90f,
            topY = 0.25f,
            rightX = 0.98f,
            midY = 0.34f
        )
        val placement = computeHeadBubbleStackPlacement(
            stageWidthPx = 800,
            stageHeightPx = 1000,
            headAnchor = anchor,
            stackWidthPx = 360,
            stackHeightPx = 600,
            marginPx = 20,
            gapAboveCrownPx = 30,
            topMarginPx = 60
        )

        assertTrue(placement.stackX >= 20)
        assertTrue(placement.stackX + 180 < 800 * anchor.centerX)
        assertEquals(60, placement.stackY)
        assertTrue(placement.maxHeightPx <= placement.anchorBottomY - 60)
    }

    @Test
    fun tailThoughtSnippetCollapsesWhitespaceAndKeepsLatestCharacters() {
        assertEquals("", tailThoughtSnippet("   \n\t  "))
        assertEquals("先看看问题 怎么解决", tailThoughtSnippet("先看看问题\n\n  怎么解决", maxChars = 40))

        val snippet = tailThoughtSnippet("这是一段很长很长的实时思考内容，正在逐步分析用户的意图和回答角度。", maxChars = 12)
        assertTrue(snippet.startsWith("…"))
        assertTrue(snippet.length <= 12)
        assertTrue(snippet.endsWith("角度。"))
    }
}
