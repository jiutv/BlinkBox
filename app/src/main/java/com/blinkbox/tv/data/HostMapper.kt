package com.blinkbox.tv.data

import okhttp3.Dns
import java.net.InetAddress

/**
 * 配置里的 `hosts` 域名映射：`"域名=IP或域名"`。
 *
 * 通过 OkHttp 的 Dns 接口生效，不改写请求 URL，避免影响 Cookie、Referer 等。
 */
object HostMapper {

    @Volatile
    private var mapping: Map<String, String> = emptyMap()

    fun update(hosts: List<String>) {
        mapping = buildMap {
            hosts.forEach { entry ->
                val index = entry.indexOf('=')
                if (index <= 0 || index >= entry.lastIndex) return@forEach
                val host = entry.substring(0, index).trim()
                val target = entry.substring(index + 1).trim()
                if (host.isNotBlank() && target.isNotBlank()) put(host, target)
            }
        }
    }

    val dns: Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val target = mapping[hostname]?.takeIf { it.isNotBlank() }
                ?: return Dns.SYSTEM.lookup(hostname)
            return runCatching { Dns.SYSTEM.lookup(target) }
                .getOrElse { listOf(InetAddress.getByName(target)) }
        }
    }
}
