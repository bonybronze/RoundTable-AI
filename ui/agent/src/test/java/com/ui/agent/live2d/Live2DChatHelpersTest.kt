package com.ui.agent.live2d

import com.ui.agent.Live2DHeadAnchor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Live2DChatHelpersTest {

    @Test
    fun thoughtAndSpeechBubblesSitOnLeftAndRightSidesWithoutCoveringFace() {
        val anchor = Live2DHeadAnchor(
            centerX = 0.50f,
            topY = 0.08f,
            rightX = 0.60f,
            midY = 0.24f
        )
        val stageW = 1200
        val stageH = 1600
        val bubbleW = 360

        val thought = computeSideBubblePlacement(
            stageWidthPx = stageW,
            stageHeightPx = stageH,
            headAnchor = anchor,
            preferredSide = BubbleSide.LEFT,
            bubbleWidthPx = bubbleW,
            bubbleHeightPx = 160,
            sideMarginPx = 30,
            topMarginPx = 54
        )
        val speech = computeSideBubblePlacement(
            stageWidthPx = stageW,
            stageHeightPx = stageH,
            headAnchor = anchor,
            preferredSide = BubbleSide.RIGHT,
            bubbleWidthPx = bubbleW,
            bubbleHeightPx = 220,
            sideMarginPx = 30,
            topMarginPx = 54
        )

        assertEquals(BubbleSide.LEFT, thought.side)
        assertEquals(BubbleSide.RIGHT, speech.side)
        assertEquals(30, thought.bubbleX)
        assertEquals(stageW - bubbleW - 30, speech.bubbleX)
        assertTrue(thought.bubbleX + bubbleW <= stageW * anchor.centerX - 80)
        assertTrue(speech.bubbleX >= stageW * anchor.centerX + 80)
        assertTrue(thought.bubbleY >= 54)
        assertTrue(speech.bubbleY >= 54)
        assertTrue(thought.smallDotX > thought.mediumDotX)
    }

    @Test
    fun sideBubbleFlipsWhenHeadCloseToEdge() {
        val anchor = Live2DHeadAnchor(
            centerX = 0.90f,
            topY = 0.12f,
            rightX = 0.98f,
            midY = 0.28f
        )
        val placement = computeSideBubblePlacement(
            stageWidthPx = 1000,
            stageHeightPx = 1400,
            headAnchor = anchor,
            preferredSide = BubbleSide.RIGHT,
            bubbleWidthPx = 340,
            bubbleHeightPx = 180,
            sideMarginPx = 24,
            topMarginPx = 48
        )

        assertEquals(BubbleSide.LEFT, placement.side)
        assertEquals(24, placement.bubbleX)
        assertTrue(placement.bubbleY >= 48)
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

    @Test
    fun hidesThoughtGuideDotsWhenNarrowStageLeavesNoGapBeforeHead() {
        val anchor = Live2DHeadAnchor(
            centerX = 0.50f,
            topY = 0.24f,
            rightX = 0.60f,
            midY = 0.36f
        )
        val tight = computeSideBubblePlacement(
            stageWidthPx = 1264,
            stageHeightPx = 2292,
            headAnchor = anchor,
            preferredSide = BubbleSide.LEFT,
            bubbleWidthPx = 287,
            bubbleHeightPx = 180,
            sideMarginPx = 252,
            topMarginPx = 203
        )
        assertEquals(false, tight.showGuideDots)
    }
}
