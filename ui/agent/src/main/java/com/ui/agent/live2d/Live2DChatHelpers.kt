package com.ui.agent.live2d

import com.ui.agent.Live2DHeadAnchor

typealias BubbleSide = com.ui.common.live2d.BubbleSide
typealias SideBubblePlacement = com.ui.common.live2d.SideBubblePlacement

fun computeSideBubblePlacement(
    stageWidthPx: Int,
    stageHeightPx: Int,
    headAnchor: Live2DHeadAnchor,
    preferredSide: BubbleSide,
    bubbleWidthPx: Int,
    bubbleHeightPx: Int,
    sideMarginPx: Int,
    topMarginPx: Int,
    bottomLimitRatio: Float = 0.56f
): SideBubblePlacement = com.ui.common.live2d.computeSideBubblePlacement(
    stageWidthPx = stageWidthPx,
    stageHeightPx = stageHeightPx,
    headAnchor = headAnchor,
    preferredSide = preferredSide,
    bubbleWidthPx = bubbleWidthPx,
    bubbleHeightPx = bubbleHeightPx,
    sideMarginPx = sideMarginPx,
    topMarginPx = topMarginPx,
    bottomLimitRatio = bottomLimitRatio,
)

fun tailThoughtSnippet(raw: String, maxChars: Int = 42): String =
    com.ui.common.live2d.tailThoughtSnippet(raw = raw, maxChars = maxChars)
