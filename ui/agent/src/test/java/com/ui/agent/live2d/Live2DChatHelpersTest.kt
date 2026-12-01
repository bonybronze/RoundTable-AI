package com.ui.agent.live2d

import com.ui.agent.Live2DHeadAnchor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Live2DChatHelpersTest {

    @Test
    fun headStackStaysStrictlyAboveCrownAndGrowsUpward() {
        val anchor = Live2DHeadAnchor(
            centerX = 0.50f,
            topY = 0.30f,
            rightX = 0.62f,
            midY = 0.38f
        )
        val gapPx = 36
        val stageHeight = 1400
        val crownTopPx = (stageHeight * anchor.topY).toInt()

        val smallPlacement = computeHeadBubbleStackPlacement(
            stageWidthPx = 1080,
            stageHeightPx = stageHeight,
            headAnchor = anchor,
            stackWidthPx = 420,
            stackHeightPx = 110,
            marginPx = 24,
            gapAboveCrownPx = gapPx
        )
        val tallerPlacement = computeHeadBubbleStackPlacement(
            stageWidthPx = 1080,
            stageHeightPx = stageHeight,
            headAnchor = anchor,
            stackWidthPx = 420,
            stackHeightPx = 260,
            marginPx = 24,
            gapAboveCrownPx = gapPx
        )

        // 底边严格在发冠之上
        assertEquals(crownTopPx - gapPx, smallPlacement.anchorBottomY)
        assertEquals(smallPlacement.anchorBottomY, tallerPlacement.anchorBottomY)
        assertTrue(smallPlacement.stackY + 110 <= crownTopPx - gapPx)
        // 内容变高时整体往上长（Y 变小），底边不动
        assertTrue(tallerPlacement.stackY < smallPlacement.stackY)
        // 引导圆点在气泡与发冠之间依次向下指
        assertTrue(smallPlacement.mediumDotY > smallPlacement.anchorBottomY)
        assertTrue(smallPlacement.smallDotY > smallPlacement.mediumDotY)
        assertTrue(smallPlacement.smallDotY < crownTopPx)
    }

    @Test
    fun headStackClampsHorizontallyAndWithinSkyHeight() {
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
            gapAboveCrownPx = 30
        )

        assertEquals(800 - 360 - 20, placement.stackX)
        assertEquals(20, placement.stackY)
        assertEquals(250 - 30 - 20, placement.maxHeightPx)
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
