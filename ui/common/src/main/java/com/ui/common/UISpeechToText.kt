package com.ui.common

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * 封装系统自带 [SpeechRecognizer] 的语音转文字控制器：
 * - 运行时请求 `RECORD_AUDIO` 权限并在授权后直接开录；
 * - 开启流式中间结果（`EXTRA_PARTIAL_RESULTS`），边说边实时落字；
 * - 若系统在 `stopListening()` 或超时时只回调了中间结果而未给出最终结果，保留已有中间结果不丢字。
 */
@Stable
class SpeechToTextController internal constructor(
    private val onStartRequest: () -> Unit,
    private val onStopRequest: () -> Unit,
    private val onCancelRequest: () -> Unit,
    private val onClearErrorRequest: () -> Unit,
) {
    var listening: Boolean by mutableStateOf(false)
        internal set

    var errorMessage: String? by mutableStateOf(null)
        internal set

    fun toggle() {
        onClearErrorRequest()
        if (listening) onStopRequest() else onStartRequest()
    }

    fun stop() {
        if (listening) onStopRequest()
    }

    /** 立即作废当前会话并丢弃迟到回调（发送/清空/收起输入框时用）。 */
    fun cancel() {
        onCancelRequest()
    }

    fun clearError() {
        onClearErrorRequest()
    }
}

@Composable
fun rememberSpeechToText(
    languageTag: String = "zh-CN",
    onStartSession: () -> Unit = {},
    onTranscript: (text: String, isFinal: Boolean) -> Unit,
): SpeechToTextController {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestLanguageTag by rememberUpdatedState(languageTag)
    val latestOnStart by rememberUpdatedState(onStartSession)
    val latestOnTranscript by rememberUpdatedState(onTranscript)

    val holder = remember {
        object {
            var recognizer: SpeechRecognizer? = null
            var latestPartial: String = ""
            var sessionId: Long = 0L
        }
    }

    lateinit var controller: SpeechToTextController

    fun destroyRecognizer() {
        runCatching { holder.recognizer?.cancel() }
        runCatching { holder.recognizer?.destroy() }
        holder.recognizer = null
    }

    fun cancelRecognition() {
        holder.sessionId++
        holder.latestPartial = ""
        controller.listening = false
        destroyRecognizer()
    }

    fun startRecognition() {
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            controller.listening = false
            controller.errorMessage = "当前设备暂未启用系统语音识别服务"
            return
        }
        destroyRecognizer()
        val mySession = ++holder.sessionId
        holder.latestPartial = ""
        val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
        holder.recognizer = recognizer
        recognizer.setRecognitionListener(
            object : RecognitionListener {
                private fun isCurrentSession(): Boolean =
                    mySession == holder.sessionId && holder.recognizer === recognizer

                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() {
                    // 静默尾音检测到后系统仍在解码最终结果，等 onResults/onError 再置 false，防止中间双击销毁识别器
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    if (!isCurrentSession()) return
                    val partial = extractBestText(partialResults) ?: return
                    holder.latestPartial = partial
                    latestOnTranscript(partial, false)
                }

                override fun onResults(results: Bundle?) {
                    if (!isCurrentSession()) return
                    controller.listening = false
                    val finalText = extractBestText(results) ?: holder.latestPartial
                    holder.latestPartial = ""
                    if (finalText.isNotBlank()) {
                        latestOnTranscript(finalText, true)
                    }
                    destroyRecognizer()
                }

                override fun onError(error: Int) {
                    if (!isCurrentSession()) return
                    controller.listening = false
                    val fallback = holder.latestPartial
                    holder.latestPartial = ""
                    if (fallback.isNotBlank() &&
                        (error == SpeechRecognizer.ERROR_NO_MATCH ||
                            error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                            error == SpeechRecognizer.ERROR_CLIENT)
                    ) {
                        latestOnTranscript(fallback, true)
                    } else {
                        controller.errorMessage = speechErrorMessage(error)
                    }
                    destroyRecognizer()
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            }
        )

        val currentTag = latestLanguageTag
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, currentTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, currentTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2_500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1_800L)
        }

        latestOnStart()
        controller.errorMessage = null
        controller.listening = true
        runCatching {
            recognizer.startListening(intent)
        }.onFailure {
            controller.listening = false
            controller.errorMessage = "启动系统语音识别失败，请检查权限或语音服务"
            destroyRecognizer()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startRecognition()
        } else {
            controller.listening = false
            controller.errorMessage = "需要麦克风权限才能使用语音转文字"
        }
    }

    controller = remember {
        SpeechToTextController(
            onStartRequest = {
                val granted = ContextCompat.checkSelfPermission(
                    appContext,
                    Manifest.permission.RECORD_AUDIO,
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) {
                    startRecognition()
                } else {
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            onStopRequest = {
                controller.listening = false
                runCatching { holder.recognizer?.stopListening() }
                    .onFailure { cancelRecognition() }
            },
            onCancelRequest = { cancelRecognition() },
            onClearErrorRequest = {
                controller.errorMessage = null
            },
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                cancelRecognition()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            cancelRecognition()
        }
    }

    return controller
}

private fun extractBestText(bundle: Bundle?): String? =
    bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        ?.firstOrNull { it.isNotBlank() }
        ?.trim()

private fun speechErrorMessage(error: Int): String? = when (error) {
    SpeechRecognizer.ERROR_NO_MATCH,
    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "没听清语音，请再试一次"
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "需要麦克风权限才能使用语音转文字"
    SpeechRecognizer.ERROR_AUDIO -> "麦克风录音失败，请检查设备占用"
    SpeechRecognizer.ERROR_NETWORK,
    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "系统语音识别网络超时"
    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "语音识别正忙，请稍后再试"
    SpeechRecognizer.ERROR_CLIENT -> null
    else -> "语音识别异常（$error）"
}
