package com.ui.agent

import android.content.Context
import android.webkit.WebResourceResponse
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.core.common.emotion.Emotion
import com.ui.agent.live2d.Live2DEmotionMap
import com.ui.common.live2d.LIVE2D_ASSET_HOST as COMMON_LIVE2D_ASSET_HOST
import com.ui.common.live2d.LIVE2D_PLAYER_URL as COMMON_LIVE2D_PLAYER_URL
import com.ui.common.live2d.Live2DAction as CommonLive2DAction
import com.ui.common.live2d.Live2DFraming as CommonLive2DFraming
import com.ui.common.live2d.Live2DHeadAnchor as CommonLive2DHeadAnchor
import com.ui.common.live2d.UILive2DCanvas
import com.ui.common.live2d.readLive2DAsset as commonReadLive2DAsset

internal const val LIVE2D_ASSET_HOST = COMMON_LIVE2D_ASSET_HOST
internal const val LIVE2D_PLAYER_URL = COMMON_LIVE2D_PLAYER_URL

typealias Live2DHeadAnchor = CommonLive2DHeadAnchor
typealias Live2DFraming = CommonLive2DFraming
typealias Live2DAction = CommonLive2DAction

/**
 * 聊天页 Live2D 播放器封装：将语义层 [Emotion] 映射为模型表情码，底层渲染复用 `ui:common` 的 [UILive2DCanvas]。
 */
@Composable
fun UILive2DView(
    modifier: Modifier = Modifier,
    emotion: Emotion = Emotion.NEUTRAL,
    speaking: Boolean = false,
    action: Live2DAction = if (speaking) Live2DAction.SPEAKING else Live2DAction.IDLE,
    framing: Live2DFraming = Live2DFraming.HALF_BODY,
    modelPath: String? = null,
    onHeadAnchor: (Live2DHeadAnchor) -> Unit = {},
    onError: (String) -> Unit = {},
    onModelReady: () -> Unit = {}
) {
    UILive2DCanvas(
        modifier = modifier,
        expressionCode = Live2DEmotionMap.expressionOf(emotion),
        speaking = speaking,
        actionCode = action.jsValue,
        framing = framing,
        modelPath = modelPath,
        onHeadAnchor = onHeadAnchor,
        onError = onError,
        onModelReady = onModelReady
    )
}

internal fun readLive2DAsset(
    context: Context,
    path: String?
): WebResourceResponse? = commonReadLive2DAsset(context, path)
