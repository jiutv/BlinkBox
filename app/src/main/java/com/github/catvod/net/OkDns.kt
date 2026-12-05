package com.github.catvod.net

import com.blinkbox.tv.data.DohResolver
import okhttp3.Dns
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap

/**
 * FongMi catvod `com.github.catvod.net.OkDns` 的兼容实现。
 *
 * 宿主自己的解析仍走 DohResolver；这里额外维护 hosts 映射，供 JAR 通过
 * `OkHttp.dns().addAll(listOf("a.com=1.2.3.4"))` 注入。
 */
class OkDns : Dns {

    private val hosts = ConcurrentHashMap<String, String>()

    fun addAll(hosts: List<String>?) {
        hosts?.forEach { line ->
            val parts = line.split('=', limit = 2)
            if (parts.size == 2) {
                val key = parts[0].trim()
                val value = parts[1].trim()
                if (key.isNotEmpty() && value.isNotEmpty()) this.hosts[key] = value
            }
        }
    }

    fun clear() {
        hosts.clear()
    }

    override fun lookup(hostname: String): List<InetAddress> {
        val target = hosts[hostname]
            ?: hosts.entries.firstOrNull { hostname.contains(it.key) }?.value
            ?: hostname
        return DohResolver.lookup(target)
    }
}
