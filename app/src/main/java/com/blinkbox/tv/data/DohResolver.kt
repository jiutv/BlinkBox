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

    /** 主进程把设置透传给 :spider 进程时使用。 */
    fun isEnabled(): Boolean = enabled

    /** 主进程把自定义 DoH 列表透传给 :spider 进程时使用。 */
    fun configuredServers(): List<String> = servers

    fun updateServers(configured: List<String>) {
        servers = configured
            .map { it.trim() }
            .filter { it.startsWith("http://") || it.startsWith("https://") }
            .distinct()
    }

    override fun lookup(hostname: String): List<InetAddress> {
        // 与 AVBox 一致：IP 字面量（含 127.0.0.1 本地代理）直接走系统解析，不查 DoH
        if (isIpLiteral(hostname)) return Dns.SYSTEM.lookup(hostname)
        if (!enabled) return fallback.lookup(hostname)
        for (url in (servers + defaults).distinct()) {
            val resolver = build(url) ?: continue
            val result = runCatching { resolver.lookup(hostname) }.getOrNull()
            if (!result.isNullOrEmpty()) return result
        }
        return fallback.lookup(hostname)
    }

    private fun isIpLiteral(host: String): Boolean {
        if (host.contains(':')) return true
        val parts = host.split('.')
        if (parts.size != 4) return false
        return parts.all { part -> part.toIntOrNull()?.let { it in 0..255 } == true }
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
