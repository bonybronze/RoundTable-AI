package com.core.network

import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.UnknownServiceException
import javax.net.ssl.SSLHandshakeException

class NetworkExceptionTest {

    @Test
    fun `stream was reset 被翻译为可理解的连接重置提示且保留原始 cause`() {
        val raw = IOException("stream was reset: PROTOCOL_ERROR")
        val wrapped = DomainException.NetworkException(raw)

        assertSame(raw, wrapped.cause)
        assertTrue(wrapped.message, wrapped.message.contains("流被重置"))
        assertTrue(getReadableMessage(wrapped).contains("流被重置"))
    }

    @Test
    fun `Connection reset 与 EOFException 识别为连接重置`() {
        val reset = DomainException.NetworkException(SocketException("Connection reset"))
        val eof = DomainException.NetworkException(EOFException("unexpected end of stream"))

        assertTrue(reset.message, reset.message.contains("流被重置"))
        assertTrue(eof.message, eof.message.contains("流被重置"))
    }

    @Test
    fun `超时异常仍走超时提示并保留 cause`() {
        val timeout = SocketTimeoutException("Read timed out")
        val wrapped = DomainException.NetworkException(timeout)

        assertSame(timeout, wrapped.cause)
        assertTrue(wrapped.message, wrapped.message.contains("超时"))
    }

    @Test
    fun `本地部署常见连接被拒域名解析与证书错误各自给出明确提示`() {
        val refused = DomainException.NetworkException(ConnectException("Failed to connect to /192.168.1.10:11434"))
        val dns = DomainException.NetworkException(UnknownHostException("Unable to resolve host"))
        val ssl = DomainException.NetworkException(SSLHandshakeException("Trust anchor not found"))
        val cleartext = DomainException.NetworkException(CleartextBlockedIOException("api.example.com"))
        val legacyCleartext = DomainException.NetworkException(
            UnknownServiceException("CLEARTEXT communication to 192.168.1.10 not permitted")
        )

        assertTrue(refused.message, refused.message.contains("局域网 IP"))
        assertTrue(dns.message, dns.message.contains("无法解析域名"))
        assertTrue(ssl.message, ssl.message.contains("证书校验失败"))
        assertTrue(cleartext.message, cleartext.message.contains("明文 HTTP"))
        assertTrue(legacyCleartext.message, legacyCleartext.message.contains("明文 HTTP"))
    }
}
