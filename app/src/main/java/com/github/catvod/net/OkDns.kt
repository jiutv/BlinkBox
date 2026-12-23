package com.github.catvod.net

import com.github.tvbox.osc.util.OkGoHelper
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import okhttp3.Dns

open class OkDns : Dns {

    private val hosts = ConcurrentHashMap<String, String>()

    open fun addAll(hosts: List<String?>?) {
        if (hosts == null) return
        for (host in hosts) {
            if (host == null) continue
            val splits = host.split("=", limit = 2)
            if (splits.size == 2) this.hosts[splits[0].trim()] = splits[1].trim()
        }
    }

    open fun clear() {
        hosts.clear()
    }

    private fun get(hostname: String): String {
        val target = hosts[hostname]
        if (target != null) return target
        for (entry in hosts.entries) {
            if (hostname.contains(entry.key)) return entry.value
        }
        return hostname
    }

    @Throws(UnknownHostException::class)
    override fun lookup(hostname: String): List<InetAddress> {
        val dns: Dns = OkGoHelper.dnsOverHttps ?: Dns.SYSTEM
        return dns.lookup(get(hostname))
    }
}
