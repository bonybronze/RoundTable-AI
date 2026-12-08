package com.core.ai.entity

import com.core.ai.isConnectionResetLike
import com.core.ai.isTimeoutLike
import com.core.ai.looksLikeSearchConflict
import com.core.ai.model.ChatCompletionRequest
import com.core.ai.model.ChatCompletionResponse
import com.core.ai.model.ChatDelta
import com.core.ai.model.ChatMessage
import com.core.ai.model.ChatReply
import com.core.ai.model.ChatStreamEvent
import com.core.ai.model.ChatStreamParser
import com.core.ai.model.ResponseFormat
import com.core.ai.model.StreamOptions
import com.core.ai.model.ThinkTagSplitter
import com.core.ai.model.TokenCounter
import com.core.ai.model.TokenUsage
import com.core.ai.model.WebSearchOptions
import com.core.network.NetTimeouts
import com.core.repository.ApiConfig
import com.core.repository.WebRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.withTimeoutOrNull

/**
 * OpenAI Chat Completions 协议的公共实现：
 * 子类只需要提供 [ApiConfig]（baseUrl / chatUrl / headers）、模型列表解析，
 * 以及按需覆盖 [applyThinking] 来关闭深度思考。
 */
abstract class OpenAICompatibleAI(
    final override var brandName: String,
    final override var company: String,
    /**
     * open：聚合网关的 Key 是运行时才有的，需要在请求前现取，
     * 由子类覆盖成动态读取，不能用构造时算出的快照。
     */
    protected open val config: ApiConfig
) : IAI {

    override var modelSet: MutableSet<String> = mutableSetOf()

    /**
     * 按本次请求的模型选择实际配置。
     * 默认共用 [config]；多分组自定义中转站（[AIGateway]）会按模型所属分组路由到对应 API Key。
     */
    protected open fun configFor(model: String): ApiConfig = config

    /**
     * 把内部可能带分组前缀的模型 ID 还原为发给远端接口的真实模型名。
     */
    protected open fun resolveApiModel(model: String): String = model

    override fun hasBaseUrl(model: String): Boolean = configFor(model).baseUrl.isNotBlank()

    override suspend fun chat(
        messages: List<ChatMessage>,
        model: String,
        systemPrompt: String?,
        enableThinking: Boolean,
        jsonMode: Boolean,
        webSearch: Boolean
    ): String = rawChat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch).let { response ->
        val content = response.choices.firstOrNull()?.message?.content?.let(ThinkTagSplitter::strip)
        content?.takeIf { it.isNotBlank() }
            ?: throw emptyReplyError(model, hasChoice = response.choices.isNotEmpty())
    }

    override suspend fun chatWithUsage(
        messages: List<ChatMessage>,
        model: String,
        systemPrompt: String?,
        enableThinking: Boolean,
        jsonMode: Boolean,
        webSearch: Boolean
    ): ChatReply {
        val response = rawChat(messages, model, systemPrompt, enableThinking, jsonMode, webSearch)
        val text = response.choices.firstOrNull()?.message?.content
            ?.let(ThinkTagSplitter::strip)
            ?.takeIf { it.isNotBlank() }
            ?: throw emptyReplyError(model, hasChoice = response.choices.isNotEmpty())
        val usage = response.usage?.toUsage() ?: TokenUsage(
            input = TokenCounter.estimateInput(apiMessages(messages, systemPrompt), null),
            output = TokenCounter.estimate(text),
            estimated = true,
        )
        return ChatReply(text = text, usage = usage)
    }

    private suspend fun rawChat(
        messages: List<ChatMessage>,
        model: String,
        systemPrompt: String?,
        enableThinking: Boolean,
        jsonMode: Boolean,
        webSearch: Boolean
    ): ChatCompletionResponse {
        val request = buildRequest(
            messages, model, systemPrompt, enableThinking, jsonMode, webSearch, stream = false,
        )
        val cfg = configFor(model)
        val first = WebRepository.instance.chat<ChatCompletionResponse>(config = cfg, body = request)
        val firstError = first.exceptionOrNull()
        val response = if (firstError != null && firstError !is CancellationException && firstError.isConnectionResetLike()) {
            // 池化连接被服务端/代理半途重置：立刻清掉旧池并换新连接重发一次
            WebRepository.instance.evictIdleConnections()
            WebRepository.instance
                .chat<ChatCompletionResponse>(config = cfg, body = request)
                .getOrElse { throw it }
        } else {
            first.getOrElse { throw it }
        }
        val apiError = response.error?.message?.trim()?.takeIf { it.isNotEmpty() }
        if (apiError != null && response.choices.isEmpty()) {
            throw IllegalStateException("${modelLabelPrefix(model)}$apiError")
        }
        return response
    }

    /**
     * 流式对话，走同一套 OpenAI 兼容协议：请求体多一个 `stream: true`，
     * 响应变成一行一个 `data: {...}`。
     *
     * 正文和思维链分别累加，不混在一起——思考过程在界面上是折叠的一块，
     * 一旦拼进正文，就没有办法再把它拆出来了。
     *
     * 结束时**必须有正文**才认这一轮成功。只有 thinking 没有回答，说明模型跑到一半
     * 被截断了（或者这一家的兼容层只回思维链），这时候抛错让上层留重试入口，
     * 比把一个空气泡落库要好。
     */
    override fun chatStream(
        messages: List<ChatMessage>,
        model: String,
        systemPrompt: String?,
        enableThinking: Boolean,
        jsonMode: Boolean,
        webSearch: Boolean
    ): Flow<ChatDelta> = channelFlow {
        val request = buildRequest(
            messages, model, systemPrompt, enableThinking, jsonMode, webSearch, stream = true,
        )
            // 让服务端在最后一帧带 usage；不支持这个字段的服务会 400，
            // 下面的降级分支会改用非流式请求，那时照样能拿到用量。
            .copy(streamOptions = StreamOptions(includeUsage = true))
        val contentBuffer = StringBuilder()
        var hasContent = false
        var failedReasoning = false
        suspend fun runStreamAttempt(afterReset: Boolean): Throwable? {
            // 每条流新建拆分器，避免首次重置重试时残留上一轮的半截标签状态
            val splitter = ThinkTagSplitter()
            var attemptReasoning = false
            var insertedResetSep = !afterReset || !failedReasoning
            val err = runCatching {
                WebRepository.instance.streamChat(configFor(model), request) { line ->
                    when (val event = ChatStreamParser.parse(line)) {
                        is ChatStreamEvent.Delta -> {
                            val (text, inlineThink) = splitter.feed(event.content)
                            var reasoning = event.reasoning + inlineThink
                            if (reasoning.isNotEmpty()) {
                                attemptReasoning = true
                                if (!insertedResetSep) {
                                    reasoning = "\n$reasoning"
                                    insertedResetSep = true
                                }
                            }
                            if (text.isNotEmpty()) {
                                contentBuffer.append(text)
                                if (contentBuffer.any { !it.isWhitespace() }) hasContent = true
                            }
                            if (text.isNotEmpty() || reasoning.isNotEmpty() || event.usage != null) {
                                send(ChatDelta(content = text, reasoning = reasoning, usage = event.usage))
                            }
                        }

                        is ChatStreamEvent.Usage -> {
                            // 只有服务端真回了 usage 才推这一帧；不回的平台由上层估算。
                            send(ChatDelta(usage = event.usage))
                        }

                        // 大多数厂商发完 [DONE] 就关连接，循环会自然结束；
                        // 不发也不影响，读到 EOF 一样能收尾
                        ChatStreamEvent.Done -> Unit
                        ChatStreamEvent.Skip -> Unit
                    }
                }
            }.exceptionOrNull()
            // 流正常收尾（或断在半路）时把拆分器里攒着的残留吐出来
            if (err == null || err !is CancellationException) {
                val (tailText, tailThink) = splitter.finish()
                var finalThink = tailThink
                if (finalThink.isNotEmpty()) {
                    attemptReasoning = true
                    if (!insertedResetSep) {
                        finalThink = "\n$finalThink"
                        insertedResetSep = true
                    }
                }
                if (tailText.isNotEmpty()) {
                    contentBuffer.append(tailText)
                    if (contentBuffer.any { !it.isWhitespace() }) hasContent = true
                }
                if (tailText.isNotEmpty() || finalThink.isNotEmpty()) {
                    send(ChatDelta(content = tailText, reasoning = finalThink))
                }
            }
            if (attemptReasoning) failedReasoning = true
            return err
        }

        var failure = runStreamAttempt(afterReset = false)
        var resetRetries = 0
        while (failure != null && failure !is CancellationException &&
            !hasContent && failure.isConnectionResetLike() && resetRetries < 2
        ) {
            // 尚未吐字前连接被代理/服务端重置：清池并短暂退避后换新连接再跑一次流式
            resetRetries++
            WebRepository.instance.evictIdleConnections()
            delay(600L * resetRetries)
            failure = runStreamAttempt(afterReset = true)
        }

        if (failure is CancellationException) throw failure

        // 一个非空白正文都没收到（流中途报错、或流正常结束却只有思考/空白）：退化成一次性请求补救
        if (!hasContent) {
            val degradedByTimeout = failure?.isTimeoutLike() == true
            val retryThinking = if (degradedByTimeout) false else enableThinking
            if (degradedByTimeout || failure?.isConnectionResetLike() == true) {
                WebRepository.instance.evictIdleConnections()
            }
            suspend fun attemptFallback(useSearch: Boolean): ChatReply {
                if (!degradedByTimeout) {
                    return chatWithUsage(messages, model, systemPrompt, retryThinking, jsonMode, useSearch)
                }
                val activeFailure = failure!!
                return withTimeoutOrNull(NetTimeouts.TIMEOUT_FALLBACK_MS) {
                    chatWithUsage(messages, model, systemPrompt, retryThinking, jsonMode, useSearch)
                } ?: throw activeFailure
            }
            val reply = runCatching {
                attemptFallback(webSearch)
            }.getOrElse { error ->
                if (error is CancellationException) throw error
                if (!webSearch || !error.looksLikeSearchConflict()) throw error
                attemptFallback(useSearch = false)
            }
            send(
                ChatDelta(
                    content = reply.text,
                    usage = reply.usage,
                    timeoutDegraded = degradedByTimeout,
                )
            )
            return@channelFlow
        }

        // 已经吐了一半正文才失败：不能补发，否则会把前半句重复一遍。交给上层保留半句并给重试。
        if (failure != null) throw failure
    }

    private fun modelLabelPrefix(model: String): String {
        val label = listOf(brandName.trim(), resolveApiModel(model).trim())
            .filter { it.isNotEmpty() }
            .joinToString(" · ")
        return if (label.isNotEmpty()) "[$label] " else ""
    }

    /** 空回复报错带上厂商与模型 ID，多模型混打（狼人杀/群聊）时一眼就能定位是哪一个模型出问题。 */
    private fun emptyReplyError(model: String, hasChoice: Boolean = false): EmptyReplyException =
        EmptyReplyException("${modelLabelPrefix(model)}模型没有返回内容，请重试", hasChoice = hasChoice)

    /**
     * 一次性请求和流式请求的报文只差 `stream` 一个字段，其余构造逻辑必须一致。
     *
     * internal 而不是 private：单测要核对「每家厂商的联网字段有没有写对」——
     * 这个字段写错既可能 400，也可能静默不搜，靠肉眼核对报文没有别的办法。
     */
    internal fun buildRequest(
        messages: List<ChatMessage>,
        model: String,
        systemPrompt: String?,
        enableThinking: Boolean,
        jsonMode: Boolean,
        webSearch: Boolean,
        stream: Boolean,
    ): ChatCompletionRequest = ChatCompletionRequest(
        model = resolveApiModel(model),
        messages = apiMessages(messages, systemPrompt),
        stream = stream
    )
        .applyThinking(enableThinking)
        // 厂商不支持就当作没开，宁可让模型自由发挥，也不要一个 400 把整轮对话打断
        .applyJsonMode(jsonMode && supportsJsonMode)
        // 联网同理：不支持的厂商**一个字节都不加**，避免「以为开了其实没搜」
        .applyWebSearch(webSearch && supportsWebSearch)

    /** 请求里真正发出去的消息（含 system），估算输入 token 时也用它。 */
    private fun apiMessages(
        messages: List<ChatMessage>,
        systemPrompt: String?,
    ): List<ChatMessage> = buildList {
        if (!systemPrompt.isNullOrBlank()) {
            add(ChatMessage.system(systemPrompt))
        }
        addAll(messages)
    }

    /**
     * 默认不处理思考开关；支持关闭思考的厂商覆盖此方法。
     */
    protected open fun ChatCompletionRequest.applyThinking(
        enableThinking: Boolean
    ): ChatCompletionRequest = this

    /**
     * 加上 `response_format`。子类如果要用别的字段名（个别厂商自己搞了一套），覆盖这里。
     */
    protected open fun ChatCompletionRequest.applyJsonMode(
        jsonMode: Boolean
    ): ChatCompletionRequest =
        if (jsonMode) copy(responseFormat = ResponseFormat(ResponseFormat.JSON_OBJECT)) else this

    /**
     * 加上联网搜索开关。默认走豆包那套 `web_search_options: {}`。
     *
     * 子类用别的字段就必须覆盖这里——**参数名不能跨厂商复用**：
     * 千问只认 `enable_search`，混元只认 `enable_web_search`，
     * 智谱要用 `tools[].web_search`，而豆包文档明确说 `tools` 和
     * `web_search_options` 同时出现时搜索不生效。传错字段的后果是
     * 400 或静默不搜，两种都比「开不了」更难排查。
     */
    protected open fun ChatCompletionRequest.applyWebSearch(
        webSearch: Boolean
    ): ChatCompletionRequest =
        if (webSearch) copy(webSearchOptions = WebSearchOptions()) else this

    @Deprecated("改用 chat(messages, model, systemPrompt, enableThinking)")
    override suspend fun chat(message: String, model: String): String =
        chat(
            messages = listOf(ChatMessage.user(message)),
            model = model,
            systemPrompt = null,
            enableThinking = true,
            jsonMode = false,
            webSearch = false,
        )
}
