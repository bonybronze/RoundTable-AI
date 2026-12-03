package com.ui.common.live2d

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream

const val LIVE2D_ASSET_HOST = "appassets.androidplatform.net"
const val LIVE2D_PLAYER_URL = "https://$LIVE2D_ASSET_HOST/live2d/player.html"
const val VRM_PLAYER_URL = "https://$LIVE2D_ASSET_HOST/vrm/player.html"
private const val TAG = "Live2D"

fun isVrmModelPath(path: String?): Boolean =
    path?.trim()?.endsWith(".vrm", ignoreCase = true) == true

fun buildAvatarPlayerUrl(modelPath: String?, previewMode: Boolean = false): String {
    val base = if (isVrmModelPath(modelPath)) VRM_PLAYER_URL else LIVE2D_PLAYER_URL
    val params = buildList {
        if (!modelPath.isNullOrBlank()) add("model=${Uri.encode(modelPath)}")
        if (previewMode) add("mode=preview")
    }
    return if (params.isEmpty()) base else "$base?${params.joinToString("&")}"
}

/** Live2D 模型头部在舞台容器内的归一化锚点 `[0f..1f]`。 */
data class Live2DHeadAnchor(
    val centerX: Float = 0.50f,
    val topY: Float = 0.28f,
    val rightX: Float = 0.63f,
    val midY: Float = 0.36f
)

enum class Live2DFraming(val jsValue: String) {
    HALF_BODY("half_body"),
    FULL("full")
}

enum class Live2DAction(val jsValue: String) {
    IDLE("idle"),
    THINKING("thinking"),
    SPEAKING("speaking"),
    GREETING("greeting"),
    CELEBRATING("celebrating"),
    COMFORTING("comforting"),
    EXPLAINING("explaining"),
    WORKING("working")
}

/**
 * 共享 Live2D WebGL 渲染视图：封装资产同源拦截、口型/表情/动作 JS 桥与运行期热切皮套。
 * 放在 `ui:common` 后，聊天页与狼人杀等桌面演出可共用同一套播放器，不引入跨 feature 依赖。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun UILive2DCanvas(
    modifier: Modifier = Modifier,
    expressionCode: String = "F01",
    speaking: Boolean = false,
    actionCode: String = if (speaking) Live2DAction.SPEAKING.jsValue else Live2DAction.IDLE.jsValue,
    framing: Live2DFraming = Live2DFraming.HALF_BODY,
    modelPath: String? = null,
    onHeadAnchor: (Live2DHeadAnchor) -> Unit = {},
    onError: (String) -> Unit = {},
    onModelReady: () -> Unit = {}
) {
    val latestOnError = rememberUpdatedState(onError)
    val latestOnReady = rememberUpdatedState(onModelReady)
    val latestOnHeadAnchor = rememberUpdatedState(onHeadAnchor)
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var webView by remember { mutableStateOf<WebView?>(null) }
    var ready by remember { mutableStateOf(false) }
    var appliedModelPath by remember { mutableStateOf(modelPath) }

    val bridge = remember {
        object {
            @JavascriptInterface
            fun onReady() {
                mainHandler.post { ready = true }
            }

            @JavascriptInterface
            fun onError(message: String?) {
                mainHandler.post { latestOnError.value(message ?: "未知错误") }
            }

            @JavascriptInterface
            fun onHeadAnchor(cx: Float, ty: Float, rx: Float, my: Float) {
                if (cx.isNaN() || ty.isNaN() || rx.isNaN() || my.isNaN()) return
                mainHandler.post {
                    latestOnHeadAnchor.value(
                        Live2DHeadAnchor(
                            centerX = cx.coerceIn(0f, 1f),
                            topY = ty.coerceIn(0f, 1f),
                            rightX = rx.coerceIn(0f, 1f),
                            midY = my.coerceIn(0f, 1f)
                        )
                    )
                }
            }
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(Color.TRANSPARENT)
                setLayerType(WebView.LAYER_TYPE_HARDWARE, null)

                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    setSupportZoom(false)
                    builtInZoomControls = false
                    displayZoomControls = false
                    mediaPlaybackRequiresUserGesture = false
                }

                addJavascriptInterface(bridge, "AndroidLive2D")

                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest
                    ): Boolean = true

                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest
                    ): WebResourceResponse = interceptLive2DAsset(context, request)

                    override fun onPageFinished(view: WebView, url: String?) {
                        super.onPageFinished(view, url)
                        view.evaluateJavascript(BRIDGE_JS, null)
                    }

                    override fun onReceivedError(
                        view: WebView,
                        request: WebResourceRequest,
                        error: android.webkit.WebResourceError
                    ) {
                        if (request.isForMainFrame) {
                            latestOnError.value("页面加载失败：${error.description ?: "未知错误"}")
                        }
                    }
                }

                webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(msg: ConsoleMessage): Boolean {
                        android.util.Log.d(TAG, "${msg.message()} @${msg.sourceId()}:${msg.lineNumber()}")
                        return true
                    }
                }

                loadUrl(buildAvatarPlayerUrl(modelPath))
            }.also { webView = it }
        },
        onRelease = { view ->
            if (webView === view) webView = null
            runCatching { view.evaluateJavascript("window.__live2dDestroy && window.__live2dDestroy()", null) }
            view.destroy()
        }
    )

    LaunchedEffect(ready) {
        if (ready) latestOnReady.value()
    }

    LaunchedEffect(expressionCode, ready) {
        if (!ready) return@LaunchedEffect
        val quoted = JSONObject.quote(expressionCode)
        webView?.evaluateJavascript(
            "window.__live2dExpression && window.__live2dExpression($quoted)",
            null
        )
    }

    LaunchedEffect(framing, ready) {
        if (!ready) return@LaunchedEffect
        webView?.evaluateJavascript(
            "window.__live2dFraming && window.__live2dFraming('${framing.jsValue}')",
            null
        )
    }

    LaunchedEffect(speaking, ready) {
        if (!ready) return@LaunchedEffect
        webView?.evaluateJavascript(
            "window.__live2dSpeaking && window.__live2dSpeaking($speaking)",
            null
        )
    }

    LaunchedEffect(actionCode, ready) {
        if (!ready) return@LaunchedEffect
        val quoted = JSONObject.quote(actionCode)
        webView?.evaluateJavascript(
            "window.__live2dAction && window.__live2dAction($quoted)",
            null
        )
    }

    LaunchedEffect(modelPath, ready) {
        val next = modelPath?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        if (next == appliedModelPath) return@LaunchedEffect
        val view = webView ?: return@LaunchedEffect
        val crossEngine = isVrmModelPath(next) != isVrmModelPath(appliedModelPath)
        if (crossEngine) {
            ready = false
            appliedModelPath = next
            view.loadUrl(buildAvatarPlayerUrl(next))
            return@LaunchedEffect
        }
        if (!ready) return@LaunchedEffect
        appliedModelPath = next
        val quoted = JSONObject.quote(next)
        view.evaluateJavascript(
            "window.__live2dSetModel && window.__live2dSetModel($quoted)",
            null
        )
    }
}

private const val BRIDGE_JS = """
(function () {
  if (!window.AndroidLive2D) return;
  var wrappedReady = window.__live2dReady;
  var wrappedFail = window.__live2dFail;
  var wrappedAnchor = window.__live2dHeadAnchor;
  window.__live2dReady = function () {
    try { if (wrappedReady) wrappedReady(); } catch (e) {}
    try { window.AndroidLive2D.onReady(); } catch (e) {}
  };
  window.__live2dFail = function (m) {
    try { if (wrappedFail) wrappedFail(m); } catch (e) {}
    try { window.AndroidLive2D.onError(String(m)); } catch (e) {}
  };
  window.__live2dHeadAnchor = function (cx, ty, rx, my) {
    try { if (wrappedAnchor) wrappedAnchor(cx, ty, rx, my); } catch (e) {}
    try { window.AndroidLive2D.onHeadAnchor(cx, ty, rx, my); } catch (e) {}
  };
  if (window.__live2dLastHeadAnchor) {
    var a = window.__live2dLastHeadAnchor;
    try { window.AndroidLive2D.onHeadAnchor(a.centerX, a.topY, a.rightX, a.midY); } catch (e) {}
  }
  if (window.__live2dWasReady) {
    try { window.AndroidLive2D.onReady(); } catch (e) {}
  }
})();
"""

/** 拦截 WebView 请求：仅放行 `https://appassets.androidplatform.net/live2d/...` 本地资源，其余全部 403 阻断。 */
fun interceptLive2DAsset(
    context: Context,
    request: WebResourceRequest
): WebResourceResponse {
    val url = request.url
    if (url.scheme != "https" || url.host != LIVE2D_ASSET_HOST) {
        return blockedWebResponse()
    }
    return readLive2DAsset(context, url.path) ?: blockedWebResponse()
}

private fun blockedWebResponse(): WebResourceResponse = WebResourceResponse(
    "text/plain",
    "UTF-8",
    403,
    "Forbidden",
    emptyMap(),
    ByteArrayInputStream(ByteArray(0))
)

/** 从 `assets/live2d`、`assets/vrm` 或受限本地目录 `filesDir/vrm_models/` 读取渲染资源。 */
fun readLive2DAsset(
    context: Context,
    path: String?
): WebResourceResponse? {
    val rawPath = path.orEmpty()
    if (rawPath.startsWith("/vrm/")) {
        val relative = rawPath.removePrefix("/vrm/").trimStart('/')
        if (relative.isEmpty() || relative.contains("..")) return null
        if (relative.startsWith("local/")) {
            val sub = relative.removePrefix("local/")
            if (sub.isEmpty() || !sub.endsWith(".vrm", ignoreCase = true)) return null
            return runCatching {
                val root = File(context.applicationContext.filesDir, "vrm_models").canonicalFile
                val target = File(root, sub).canonicalFile
                if (!target.path.startsWith(root.path + File.separator) || !target.isFile) return null
                okAssetResponse(mimeOf(sub), target.inputStream())
            }.getOrNull()
        }
        return runCatching {
            okAssetResponse(mimeOf(relative), context.assets.open("vrm/$relative"))
        }.getOrNull()
    }

    val relative = rawPath.removePrefix("/live2d/").trimStart('/')
    if (relative.isEmpty() || relative.contains("..")) return null

    return runCatching {
        okAssetResponse(mimeOf(relative), context.assets.open("live2d/$relative"))
    }.getOrNull()
}

private fun okAssetResponse(mime: String, stream: InputStream): WebResourceResponse {
    val encoding = if (mime.startsWith("text/") || mime.endsWith("javascript") || mime.endsWith("json")) "UTF-8" else null
    return WebResourceResponse(
        mime,
        encoding,
        200,
        "OK",
        mapOf("Access-Control-Allow-Origin" to "*"),
        stream
    )
}

private fun mimeOf(path: String): String = when {
    path.endsWith(".html") -> "text/html"
    path.endsWith(".js") || path.endsWith(".mjs") -> "application/javascript"
    path.endsWith(".json") -> "application/json"
    path.endsWith(".png") -> "image/png"
    path.endsWith(".moc3") || path.endsWith(".vrm") || path.endsWith(".glb") -> "application/octet-stream"
    else -> "application/octet-stream"
}

/** 轻量情绪/动作推断，供跨模块演出场景（如狼人杀台面）在无 core:common 依赖时驱动 Live2D 表情。 */
object Live2DSpeechCue {
    private val KEY_TO_CODE: Map<String, String> = mapOf(
        "neutral" to "F01",
        "surprised" to "F02",
        "angry" to "F03",
        "sad" to "F04",
        "happy" to "F05",
        "confused" to "F06",
        "shy" to "F07",
        "troubled" to "F08",
        "focused" to "F09",
        "curious" to "F10",
        "sleepy" to "F11",
        "proud" to "F12",
    )

    private val HAPPY = Regex("哈哈|嘿嘿|嘻嘻|开心|高兴|太好了|好耶|棒|喜欢|转个圈|摇呀摇|甩甩|[😄😊🙂😆🥰😍✨🥳💃♪]")
    private val ANGRY = Regex("生气|愤怒|发怒|炸毛|气死|讨厌|哼|可恶|别甩锅|胡说|乱踩|血口喷人|[😠😡💢]")
    private val SAD = Regex("难过|伤心|委屈|呜呜|抱歉|遗憾|可惜|出局|唉|[😢😭🥺]")
    private val SURPRISED = Regex("天哪|天啊|竟然|居然|没想到|真的假的|卧槽|什么情况|[😮😲😯]|!{2,}|！{2,}")
    private val CONFUSED = Regex("疑惑|不懂|奇怪|什么意思|咦|为什么|怎么会|[🤔?？]")
    private val SHY = Regex("害羞|脸红|不好意思|才不是|[😳🙈]")
    private val FOCUSED = Regex("专注|冷静分析|认真盘|仔细看|逻辑链|核对一下|我来分析")
    private val CURIOUS = Regex("好奇|想知道|真有意思|有趣|试探|看看表态")
    private val SLEEPY = Regex("困了|困倦|打哈欠|睡意|好困|想睡觉")
    private val PROUD = Regex("自豪|骄傲|做得漂亮|稳了|听我的|交给我|带队")
    private val GREETING = Regex("你好|嗨|早安|晚安|哈喽|早上好|晚上好|大家好|各位好")
    private val CELEBRATING = Regex("恭喜|太棒了|成功|好耶|赢了|太好啦|转个圈|甩甩|💃|🥳")
    private val COMFORTING = Regex("别难过|别担心|放心|信任|站边|抱抱")
    private val EXPLAINING = Regex("首先|具体来说|原因是|逻辑|复盘|盘一下|验出|金水|查杀|银水|站队")
    private val WORKING = Regex("我来查一下|我来分析|我来处理|正在检索|让我核对|我先确认")

    fun expressionCode(explicitKey: String?, text: String?): String {
        val normalized = explicitKey?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (normalized != null) {
            KEY_TO_CODE[normalized]?.let { return it }
            if (Regex("^f(0[1-9]|1[0-2])$").matches(normalized)) {
                return normalized.uppercase()
            }
        }
        return expressionCode(text)
    }

    fun expressionCode(text: String?): String {
        if (text.isNullOrBlank()) return "F01"
        return when {
            FOCUSED.containsMatchIn(text) -> "F09"
            PROUD.containsMatchIn(text) -> "F12"
            CURIOUS.containsMatchIn(text) -> "F10"
            SLEEPY.containsMatchIn(text) -> "F11"
            ANGRY.containsMatchIn(text) -> "F03"
            SURPRISED.containsMatchIn(text) -> "F02"
            HAPPY.containsMatchIn(text) -> "F05"
            SAD.containsMatchIn(text) -> "F04"
            SHY.containsMatchIn(text) -> "F07"
            CONFUSED.containsMatchIn(text) -> "F06"
            else -> "F01"
        }
    }

    fun actionCode(text: String?, speaking: Boolean): String {
        if (text.isNullOrBlank()) {
            return if (speaking) Live2DAction.SPEAKING.jsValue else Live2DAction.IDLE.jsValue
        }
        return when {
            GREETING.containsMatchIn(text) -> Live2DAction.GREETING.jsValue
            CELEBRATING.containsMatchIn(text) -> Live2DAction.CELEBRATING.jsValue
            COMFORTING.containsMatchIn(text) -> Live2DAction.COMFORTING.jsValue
            EXPLAINING.containsMatchIn(text) -> Live2DAction.EXPLAINING.jsValue
            WORKING.containsMatchIn(text) -> Live2DAction.WORKING.jsValue
            speaking -> Live2DAction.SPEAKING.jsValue
            else -> Live2DAction.IDLE.jsValue
        }
    }
}
