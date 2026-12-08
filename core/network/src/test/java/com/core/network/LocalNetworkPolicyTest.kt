package com.core.network

import okhttp3.Call
import okhttp3.Connection
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.TimeUnit

class LocalNetworkPolicyTest {

    private class FakeChain(private val req: Request) : Interceptor.Chain {
        var proceeded = false

        override fun request(): Request = req
        override fun proceed(request: Request): Response {
            proceeded = true
            return Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("{}".toResponseBody("application/json".toMediaType()))
                .build()
        }

        override fun connection(): Connection? = null
        override fun call(): Call = error("unused")
        override fun connectTimeoutMillis(): Int = 0
        override fun withConnectTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun readTimeoutMillis(): Int = 0
        override fun withReadTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun writeTimeoutMillis(): Int = 0
        override fun withWriteTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
    }

    @Test
    fun `拦截器放行本地与局域网明文 HTTP`() {
        val guard = CleartextGuardInterceptor()
        val allowed = listOf(
            "http://localhost:11434/v1/models",
            "http://127.0.0.1:8080/v1/chat/completions",
            "http://10.0.2.2:11434/v1/models",
            "http://192.168.1.25:11434/v1/models",
            "http://10.12.0.8:8000/v1/models",
            "http://172.16.4.9:3000/v1/models",
            "http://172.31.255.1:3000/v1/models",
            "http://[::1]:11434/v1/models",
        )
        allowed.forEach { url ->
            val chain = FakeChain(Request.Builder().url(url).build())
            val res = guard.intercept(chain)
            assertEquals(url, 200, res.code)
            assertTrue(url, chain.proceeded)
        }
    }

    @Test
    fun `拦截器严格阻断公网明文 HTTP 并放行公网 HTTPS`() {
        val guard = CleartextGuardInterceptor()
        val blocked = listOf(
            "http://api.example.com/v1/models",
            "http://172.15.0.1:8080/v1/models",
            "http://172.32.0.1:8080/v1/models",
            "http://8.8.8.8/v1/models",
        )
        blocked.forEach { url ->
            val chain = FakeChain(Request.Builder().url(url).build())
            assertThrows(url, CleartextBlockedIOException::class.java) {
                guard.intercept(chain)
            }
            assertFalse(url, chain.proceeded)
        }

        val httpsChain = FakeChain(Request.Builder().url("https://api.example.com/v1/models").build())
        assertEquals(200, guard.intercept(httpsChain).code)
        assertTrue(httpsChain.proceeded)
    }

    @Test
    fun `local 域名仅在解析为内网或回环地址时放行明文 HTTP`() {
        val lanGuard = CleartextGuardInterceptor(
            resolveHost = { arrayOf(InetAddress.getByAddress(byteArrayOf(192.toByte(), 168.toByte(), 1, 88))) }
        )
        val okChain = FakeChain(Request.Builder().url("http://macbook.local:11434/v1/models").build())
        assertEquals(200, lanGuard.intercept(okChain).code)

        val poisonedGuard = CleartextGuardInterceptor(
            resolveHost = { arrayOf(InetAddress.getByAddress(byteArrayOf(8, 8, 8, 8))) }
        )
        val badChain = FakeChain(Request.Builder().url("http://macbook.local:11434/v1/models").build())
        assertThrows(CleartextBlockedIOException::class.java) {
            poisonedGuard.intercept(badChain)
        }
    }

    @Test
    fun `本地或局域网地址自动绕过系统 HTTP 代理直连`() {
        val dummyProxy = Proxy(Proxy.Type.HTTP, java.net.InetSocketAddress.createUnresolved("127.0.0.1", 7890))
        val selector = LocalBypassProxySelector(
            fallback = object : ProxySelector() {
                override fun select(uri: URI?): List<Proxy> = listOf(dummyProxy)
                override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: java.io.IOException?) = Unit
            }
        )

        assertEquals(listOf(Proxy.NO_PROXY), selector.select(URI("http://192.168.1.50:11434/v1")))
        assertEquals(listOf(Proxy.NO_PROXY), selector.select(URI("http://127.0.0.1:11434/v1")))
        assertEquals(listOf(Proxy.NO_PROXY), selector.select(URI("http://macbook.local:11434/v1")))
        assertEquals(listOf(dummyProxy), selector.select(URI("https://api.openai.com/v1")))
    }
}
