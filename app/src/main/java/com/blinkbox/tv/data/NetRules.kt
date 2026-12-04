package com.blinkbox.tv.data

import com.blinkbox.tv.model.ProxyRule
import okhttp3.Credentials
import okhttp3.Response
import okhttp3.Route
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI

/**
 * 配置级全局请求头：TVBox 的 `headers` 字段，作为所有接口/播放请求的默认头。
 * 站点/解析器自己的 header 优先级更高。
 */
object ConfigHeaders {

    @Volatile
    private var current: Map<String, String> = emptyMap()

    fun update(headers: Map<String, String>) {
        current = headers.filter { (name, value) ->
            name.isNotBlank() && value.isNotBlank() &&
                !name.contains('\n') && !name.contains('\r') &&
                !value.contains('\n') && !value.contains('\r')
        }
    }

    /** 全局头打底，调用方传入的头覆盖同名项。 */
    fun merged(extra: Map<String, String>): Map<String, String> = current + extra
}

/**
 * 配置级代理规则（TVBox `proxy` 字段）：按目标域名匹配 HTTP / SOCKS 代理。
 * OkHttp 通过 ProxySelector 读取实时规则，配置更新后新请求立即生效。
 */
object ProxyRules {

    private data class Compiled(
        val hosts: List<String>,
        val proxy: Proxy,
        val userInfo: String?,
    )

    @Volatile
    private var items: List<Compiled> = emptyList()

    fun update(rules: List<ProxyRule>) {
        items = rules.mapNotNull { rule ->
            val uri = rule.urls.asSequence()
                .mapNotNull { parse(it) }
                .firstOrNull() ?: return@mapNotNull null
            val hosts = rule.hosts.filter { it.isNotBlank() }
            Compiled(hosts, uri.first, uri.second)
        }
    }

    private fun parse(url: String): Pair<Proxy, String?>? {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        val host = uri.host ?: return null
        val port = if (uri.port > 0) uri.port else return null
        val scheme = uri.scheme?.lowercase().orEmpty()
        val type = when {
            scheme.startsWith("socks") -> Proxy.Type.SOCKS
            scheme.startsWith("http") -> Proxy.Type.HTTP
            else -> return null
        }
        return Proxy(type, InetSocketAddress.createUnresolved(host, port)) to uri.userInfo
    }

    fun find(host: String): Proxy? {
        for (item in items) {
            if (item.hosts.isEmpty()) return item.proxy
            for (rule in item.hosts) {
                if (matches(host, rule)) return item.proxy
            }
        }
        return null
    }

    fun credentialsFor(requestHost: String, proxyHost: String): String? {
        for (item in items) {
            val hostMatched = item.hosts.isEmpty() || item.hosts.any { matches(requestHost, it) }
            if (!hostMatched) continue
            val address = item.proxy.address() as? InetSocketAddress ?: continue
            if (!address.hostString.equals(proxyHost, ignoreCase = true)) continue
            return item.userInfo
        }
        return null
    }

    private fun matches(host: String, rule: String): Boolean = try {
        host.contains(rule) || host.matches(Regex(rule))
    } catch (_: Throwable) {
        false
    }

    val selector: ProxySelector = object : ProxySelector() {
        override fun select(uri: URI?): List<Proxy> {
            val host = uri?.host
            if (host.isNullOrBlank() ||
                host == "127.0.0.1" ||
                host.equals("localhost", ignoreCase = true)
            ) {
                return listOf(Proxy.NO_PROXY)
            }
            return listOf(find(host) ?: Proxy.NO_PROXY)
        }

        override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) = Unit
    }

    val authenticator = okhttp3.Authenticator { route: Route?, response: Response ->
        if (response.request.header("Proxy-Authorization") != null) {
            null
        } else {
            val address = route?.proxy?.address() as? InetSocketAddress
            val userInfo = address?.let {
                credentialsFor(response.request.url.host, it.hostString)
            }
            val index = userInfo?.indexOf(':') ?: -1
            if (userInfo == null || index <= 0 || index >= userInfo.length - 1) {
                null
            } else {
                response.request.newBuilder()
                    .header(
                        "Proxy-Authorization",
                        Credentials.basic(
                            userInfo.substring(0, index),
                            userInfo.substring(index + 1),
                        ),
                    )
                    .build()
            }
        }
    }
}
