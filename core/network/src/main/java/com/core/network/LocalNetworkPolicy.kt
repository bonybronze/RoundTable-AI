package com.core.network

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI

/**
 * 本地 / 局域网网络边界策略：
 * - 允许向回环、RFC1918 私网（10/8、172.16/12、192.168/16）、链路本地（169.254/16、fe80::/10）、
 *   IPv6 ULA（fc00::/7）与 `.local` 发起明文 HTTP；
 * - 严格拦截任何公网目标的明文 HTTP，避免 API Key 随 HTTP 明文泄露出内网；
 * - 命中本地/局域网目标时绕过系统 HTTP 代理直连，防止手机开启代理/抓包工具后把内网请求转丢。
 */
internal object LocalNetworkPolicy {

    private val IPV4_REGEX = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")

    fun isLocalOrPrivateHost(rawHost: String?): Boolean {
        val host = normalizeHost(rawHost) ?: return false
        if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local")) {
            return true
        }
        if (isPrivateOrLoopbackIpLiteral(host)) return true
        return false
    }

    /**
     * 判断明文 HTTP 目标是否允许放行。
     * 先识别本地字面量；如果是非常规主机名（如内网域名 / mDNS），进一步解析并确认全部 IP 均为本地或私网地址。
     */
    fun isPermittedCleartextTarget(
        rawHost: String?,
        resolveHost: (String) -> Array<InetAddress> = { InetAddress.getAllByName(it) },
    ): Boolean {
        val host = normalizeHost(rawHost) ?: return false
        if (host == "localhost" || host.endsWith(".localhost")) return true
        if (isIpLiteral(host)) return isPrivateOrLoopbackIpLiteral(host)
        if (!host.endsWith(".local") && '.' in host) return false

        val addresses = resolveHost(host)
        if (addresses.isEmpty()) return false
        return addresses.all(::isPrivateOrLoopbackAddress)
    }

    internal fun isPrivateOrLoopbackAddress(address: InetAddress): Boolean {
        if (address.isLoopbackAddress || address.isSiteLocalAddress || address.isLinkLocalAddress) {
            return true
        }
        val bytes = address.address
        // IPv6 Unique Local Address (fc00::/7)
        if (bytes.size == 16 && (bytes[0].toInt() and 0xFE) == 0xFC) {
            return true
        }
        return false
    }

    internal fun normalizeHost(rawHost: String?): String? {
        val trimmed = rawHost?.trim()?.trimEnd('.')?.lowercase().orEmpty()
        if (trimmed.isEmpty()) return null
        val unbracketed = if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            trimmed.substring(1, trimmed.length - 1)
        } else {
            trimmed
        }
        return unbracketed.substringBefore('%').takeIf { it.isNotEmpty() }
    }

    private fun isIpLiteral(host: String): Boolean =
        IPV4_REGEX.matches(host) || host.contains(':')

    internal fun isPrivateOrLoopbackIpLiteral(host: String): Boolean {
        val ipv4Match = IPV4_REGEX.matchEntire(host)
        if (ipv4Match != null) {
            val octets = (1..4).map { ipv4Match.groupValues[it].toIntOrNull() ?: return false }
            if (octets.any { it !in 0..255 }) return false
            val (a, b, _, _) = octets
            return a == 127 ||
                a == 10 ||
                (a == 172 && b in 16..31) ||
                (a == 192 && b == 168) ||
                (a == 169 && b == 254)
        }
        if (host.contains(':')) {
            if (host == "::1" || host == "0:0:0:0:0:0:0:1") return true
            val firstGroup = host.substringBefore(':').toIntOrNull(16) ?: return false
            // fc00::/7 (ULA) 与 fe80::/10 (Link-Local)
            return (firstGroup and 0xFE00) == 0xFC00 || (firstGroup and 0xFFC0) == 0xFE80
        }
        return false
    }
}

internal class CleartextBlockedIOException(val host: String) :
    IOException("公网地址仅支持 HTTPS，禁止明文 HTTP 传输（$host）")

/**
 * OkHttp 明文守卫：放行局域网/回环 HTTP，阻断一切公网 HTTP 请求（含重定向降级）。
 */
internal class CleartextGuardInterceptor(
    private val resolveHost: (String) -> Array<InetAddress> = { InetAddress.getAllByName(it) },
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!request.isHttps) {
            val host = request.url.host
            if (!LocalNetworkPolicy.isPermittedCleartextTarget(host, resolveHost)) {
                throw CleartextBlockedIOException(host)
            }
        }
        return chain.proceed(request)
    }
}

/**
 * 本地 / 局域网请求直连代理选择器，避免手机开启全局 HTTP 代理时把内网地址转发到外网代理导致连不通。
 */
internal class LocalBypassProxySelector(
    private val fallback: ProxySelector? = ProxySelector.getDefault(),
) : ProxySelector() {
    override fun select(uri: URI?): List<Proxy> {
        val host = uri?.host
        if (LocalNetworkPolicy.isLocalOrPrivateHost(host)) {
            return listOf(Proxy.NO_PROXY)
        }
        return runCatching { fallback?.select(uri) }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?: listOf(Proxy.NO_PROXY)
    }

    override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) {
        if (!LocalNetworkPolicy.isLocalOrPrivateHost(uri?.host)) {
            fallback?.connectFailed(uri, sa, ioe)
        }
    }
}
