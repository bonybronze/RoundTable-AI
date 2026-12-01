package com.ui.agent

import android.annotation.SuppressLint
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
import com.core.common.emotion.Emotion
import com.ui.agent.live2d.Live2DEmotionMap
import org.json.JSONObject

/**
 * Live2D 立绘播放器。
 *
 * 为什么走 WebView 而不是官方 Native SDK：
 * 官方 Native SDK 是 C++，需要 NDK 编译，而当前构建环境没有安装 NDK / CMake；
 * Web 端方案纯 JS，用 WebGL 渲染，可以直接打进 APK，也不增加原生 ABI 负担。
 *
 * 为什么不用 file:// 直接打开页面：
 * 高版本 WebView 对 file:// 下的 fetch / XHR 限制很严，读 .moc3 和贴图会直接失败。
 * 这里把资源映射到一个 https 源（appassets.androidplatform.net），
 * 由 [shouldInterceptRequest] 自己从 assets 读，给页面一个正常的同源环境。
 * 没有用 androidx.webkit 的 WebViewAssetLoader，是为了不引入新的离线依赖。
 */
internal const val LIVE2D_ASSET_HOST = "appassets.androidplatform.net"
internal const val LIVE2D_PLAYER_URL = "https://$LIVE2D_ASSET_HOST/live2d/player.html"
private const val TAG = "Live2D"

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
    IDLE("idle"), THINKING("thinking"), SPEAKING("speaking"), GREETING("greeting"),
    CELEBRATING("celebrating"), COMFORTING("comforting"), EXPLAINING("explaining")
}

/**
 * @param emotion 当前该显示的情绪；变化时切表情。
 * @param speaking 是否正在「说话」，为 true 时驱动张嘴口型。
 * @param framing 取景模式：默认 [Live2DFraming.HALF_BODY]（半身皮套）。
 * @param modelPath 相对于 `assets/live2d/` 的 `.model3.json` 路径；为空时使用播放器内置默认模型。
 * @param onHeadAnchor 模型每次排版后上报头部在舞台内的归一化位置，便于把思考气泡钉在头顶附近。
 * @param onModelReady 模型加载完成时回调，便于外部知道何时可以下发表情。
 */
@SuppressLint("SetJavaScriptEnabled")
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
    val latestOnError = rememberUpdatedState(onError)
    val latestOnReady = rememberUpdatedState(onModelReady)
    val latestOnHeadAnchor = rememberUpdatedState(onHeadAnchor)
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    // WebView 与就绪标记放在 Composition 里，供下面的 LaunchedEffect 下达指令。
    // 模型没加载完就 evaluateJavascript 会被静默丢掉，所以要用 ready 拦住。
    var webView by remember { mutableStateOf<WebView?>(null) }
    var ready by remember { mutableStateOf(false) }
    var appliedModelPath by remember { mutableStateOf(modelPath) }

    // 桥必须捕获当前这棵 Composition 的状态，不能放文件级全局：
    // 否则同时出现两个立绘时回调会互相覆盖。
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
                // 立绘要透出页面背景，硬件层 + 透明背景两样缺一个都会出现白底
                setLayerType(WebView.LAYER_TYPE_HARDWARE, null)

                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    // 页面只跑打包进来的本地资源，不需要访问真实文件系统或网络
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
                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest
                    ): WebResourceResponse? {
                        val url = request.url
                        if (url.host != LIVE2D_ASSET_HOST) return null
                        return readLive2DAsset(context, url.path)
                    }

                    override fun onPageFinished(view: WebView, url: String?) {
                        super.onPageFinished(view, url)
                        // onPageFinished 一定晚于页面内联脚本，此时覆盖回调是安全的
                        view.evaluateJavascript(BRIDGE_JS, null)
                    }

                    override fun onReceivedError(
                        view: WebView,
                        request: WebResourceRequest,
                        error: android.webkit.WebResourceError
                    ) {
                        // 只报主文档失败；子资源失败由页面里的 catch 处理
                        if (request.isForMainFrame) {
                            latestOnError.value("页面加载失败：${error.description ?: "未知错误"}")
                        }
                    }
                }

                webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(msg: ConsoleMessage): Boolean {
                        // 让页面日志出现在 logcat，模型加载失败时能直接看原因
                        android.util.Log.d(TAG, "${msg.message()} @${msg.sourceId()}:${msg.lineNumber()}")
                        return true
                    }
                }

                val initialUrl = if (!modelPath.isNullOrBlank()) {
                    "$LIVE2D_PLAYER_URL?model=${Uri.encode(modelPath)}"
                } else {
                    LIVE2D_PLAYER_URL
                }
                loadUrl(initialUrl)
            }.also { webView = it }
        },
        onRelease = { view ->
            // 不销毁会一直占着 WebGL 上下文和渲染线程
            if (webView === view) webView = null
            view.destroy()
        }
    )

    // 就绪后通知外部；页面加载完成时 emotion 可能已经不是初始值，所以这里也补一次
    LaunchedEffect(ready) {
        if (ready) latestOnReady.value()
    }

    // 情绪变化（含刚就绪）→ 切表情。
    // 页面里对同名表情做了去重，这里不必再判断「变没变」。
    LaunchedEffect(emotion, ready) {
        if (!ready) return@LaunchedEffect
        val expression = Live2DEmotionMap.expressionOf(emotion)
        webView?.evaluateJavascript(
            "window.__live2dExpression && window.__live2dExpression('$expression')",
            null
        )
    }

    // 取景模式（半身 / 全身）
    LaunchedEffect(framing, ready) {
        if (!ready) return@LaunchedEffect
        webView?.evaluateJavascript(
            "window.__live2dFraming && window.__live2dFraming('${framing.jsValue}')",
            null
        )
    }

    // 说话状态 → 口型开合
    LaunchedEffect(speaking, ready) {
        if (!ready) return@LaunchedEffect
        webView?.evaluateJavascript(
            "window.__live2dSpeaking && window.__live2dSpeaking($speaking)",
            null
        )
    }

    LaunchedEffect(action, ready) {
        if (!ready) return@LaunchedEffect
        webView?.evaluateJavascript(
            "window.__live2dAction && window.__live2dAction('${action.jsValue}')",
            null
        )
    }

    // 运行期切换内置皮套（无需重建 WebView）
    LaunchedEffect(modelPath, ready) {
        val next = modelPath?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        if (!ready || next == appliedModelPath) return@LaunchedEffect
        appliedModelPath = next
        val quoted = JSONObject.quote(next)
        webView?.evaluateJavascript(
            "window.__live2dSetModel && window.__live2dSetModel($quoted)",
            null
        )
    }
}

/**
 * 在页面里把 __live2dReady / __live2dFail / __live2dHeadAnchor 接到原生桥。
 *
 * 页面自己也会调这些回调（用于日志/状态记录），这里覆盖成同时走原生桥。
 */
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
  // 页面在 onPageFinished 之前可能已经完成加载和排版，补报一次
  if (window.__live2dLastHeadAnchor) {
    var a = window.__live2dLastHeadAnchor;
    try { window.AndroidLive2D.onHeadAnchor(a.centerX, a.topY, a.rightX, a.midY); } catch (e) {}
  }
  if (window.__live2dWasReady) {
    try { window.AndroidLive2D.onReady(); } catch (e) {}
  }
})();
"""

/** 把 assets/live2d 下的文件按请求路径读出来。 */
internal fun readLive2DAsset(
    context: android.content.Context,
    path: String?
): WebResourceResponse? {
    val relative = path.orEmpty().removePrefix("/live2d/").trimStart('/')
    if (relative.isEmpty() || relative.contains("..")) return null

    return runCatching {
        val stream = context.assets.open("live2d/$relative")
        WebResourceResponse(mimeOf(relative), null, stream)
    }.getOrNull()
}

/**
 * MIME 要自己给。
 * 默认猜成 text/plain 时，浏览器会拒绝把 .js 当脚本执行，页面直接白屏。
 */
private fun mimeOf(path: String): String = when {
    path.endsWith(".html") -> "text/html"
    path.endsWith(".js") -> "application/javascript"
    path.endsWith(".json") -> "application/json"
    path.endsWith(".png") -> "image/png"
    path.endsWith(".moc3") -> "application/octet-stream"
    else -> "application/octet-stream"
}
