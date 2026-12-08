package com.core.table

import com.core.ai.entity.IAI
import com.core.ai.model.ChatDelta
import com.core.ai.model.ChatMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TableRetryTest {

    private class UnauthorizedException(msg: String = "API Key 无效或已过期") : Exception(msg)
    private class NotFoundException(msg: String = "模型不存在（404）") : Exception(msg)
    private class SocketTimeoutException(msg: String = "timeout") : Exception(msg)

    private fun stubAi(onCall: () -> String): IAI = object : IAI {
        override var brandName = "TestBrand"
        override var company = "TestVendor"
        override var modelSet = mutableSetOf("test-model")
        override val supportsJsonMode = true
        override suspend fun requestModel() = Unit
        @Suppress("DEPRECATION")
        override suspend fun chat(message: String, model: String) = onCall()
        override suspend fun chat(
            messages: List<ChatMessage>,
            model: String,
            systemPrompt: String?,
            enableThinking: Boolean,
            jsonMode: Boolean,
            webSearch: Boolean,
        ): String = onCall()

        override fun chatStream(
            messages: List<ChatMessage>,
            model: String,
            systemPrompt: String?,
            enableThinking: Boolean,
            jsonMode: Boolean,
            webSearch: Boolean,
        ): Flow<ChatDelta> = emptyFlow()
    }

    @Test
    fun `401和404错误会挂起等待重试或换人而超时直接抛出`() = runBlocking {
        withTimeout(5_000L) {
            val coordinator = TableRetryCoordinator()
            var callCount = 0
            val retryable = RetryableAI(
                delegate = stubAi {
                    callCount++
                    when (callCount) {
                        1 -> throw UnauthorizedException()
                        2 -> throw NotFoundException()
                        else -> "ok"
                    }
                },
                seat = 3,
                seatName = "小美",
                coordinator = coordinator,
            )

            val resolver = launch {
                while (coordinator.prompt.value == null) kotlinx.coroutines.delay(5L)
                assertEquals(3, coordinator.prompt.value?.seat)
                coordinator.resolve(RetryDecision.RETRY)

                while (coordinator.prompt.value == null || coordinator.prompt.value?.message?.contains("404") != true) {
                    kotlinx.coroutines.delay(5L)
                }
                assertEquals(3, coordinator.prompt.value?.seat)
                coordinator.resolve(RetryDecision.RETRY)
            }

            val result = retryable.chat(listOf(ChatMessage.user("hi")), "test-model", null, false, false, false)
            resolver.join()
            assertEquals("ok", result)
            assertNull(coordinator.prompt.value)

            val timeoutAi = RetryableAI(
                delegate = stubAi { throw SocketTimeoutException() },
                seat = 4,
                seatName = "超时君",
                coordinator = coordinator,
            )
            var thrown: Throwable? = null
            try {
                timeoutAi.chat(listOf(ChatMessage.user("hi")), "test-model", null, false, false, false)
            } catch (t: Throwable) {
                thrown = t
            }
            assertNotNull(thrown)
            assertNull("超时不应挂起等待手动重试条", coordinator.prompt.value)
        }
    }
}
