package com.blinkbox.tv.data

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress

/**
 * DoH（DNS over HTTPS）解析。
 *
 * 与 AVBox 对齐：默认关闭；开启后优先使用配置里的 `doh` 地址，
 * 不可用时依次回退到内置公共 DoH，全部失败再回退系统 DNS。
 */
object DohResolver : Dns {

    private val defaults = listOf(
        "https://dns.alidns.com/dns-query",
        "https://doh.pub/dns-query",
    )

    @Volatile
    private var enabled: Boolean = false

    @Volatile
    private var servers: List<String> = emptyList()

    @Volatile
    private var cached: Pair<String, Dns>? = null

    private val fallback: Dns = HostMapper.dns

    fun setEnabled(value: Boolean) {
        enabled = value
    }

    fun updateServers(configured: List<String>) {
        servers = configured
            .map { it.trim() }
            .filter { it.startsWith("http://") || it.startsWith("https://") }
            .distinct()
    }

    override fun lookup(hostname: String): List<InetAddress> {
        if (!enabled) return fallback.lookup(hostname)
        for (url in (servers + defaults).distinct()) {
            val resolver = build(url) ?: continue
            val result = runCatching { resolver.lookup(hostname) }.getOrNull()
            if (!result.isNullOrEmpty()) return result
        }
        return fallback.lookup(hostname)
    }

    private fun build(url: String): Dns? {
        cached?.let { (cachedUrl, dns) -> if (cachedUrl == url) return dns }
        val httpUrl = url.toHttpUrlOrNull() ?: return null
        val dns = runCatching {
            DnsOverHttps.Builder()
                .client(OkHttpClient.Builder().build())
                .url(httpUrl)
                .includeIPv6(false)
                .build()
        }.getOrNull() ?: return null
        cached = url to dns
        return dns
    }
}
