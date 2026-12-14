package com.github.tvbox.osc.util.net

import com.github.tvbox.osc.bean.ProxyRule
import java.io.IOException
import java.net.InetSocketAddress
import java.net.URI
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.util.ArrayList
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList

class OkProxySelector : ProxySelector() {
    private val proxy: MutableList<ProxyRule> = CopyOnWriteArrayList()
    private val system: ProxySelector? = defaultSelector

    constructor() {
        system = ProxySelector.getDefault()
    }

    @Synchronized
    fun addAll(items: List<ProxyRule>?) {
        if (items.isNullOrEmpty()) return
        for (item in items) if (item != null) item.init()
        proxy.addAll(items)
        Collections.sort(proxy)
    }

    @Synchronized fun clear() = proxy.clear()
    fun getProxy(): List<ProxyRule> = proxy

    private fun fallback(uri: URI?): List<Proxy> {
        if (system != null && uri != null) return system.select(uri)
        val result = ArrayList<Proxy>()
        result.add(Proxy.NO_PROXY)
        return result
    }

    override fun select(uri: URI): List<Proxy> {
        if (proxy.isEmpty() || uri.host == null) return fallback(uri)
        val host = uri.host!!
        if ("127.0.0.1" == host || "localhost".equals(host, ignoreCase = true)) return fallback(uri)
        for (item in proxy) {
            for (rule in item.hosts) {
                if (rule != null && containOrMatch(host, rule)) {
                    val proxies = item.proxies
                    return if (proxies.isEmpty()) fallback(uri) else proxies
                }
            }
        }
        return fallback(uri)
    }

    override fun connectFailed(uri: URI, socketAddress: SocketAddress, e: IOException) {
        system?.connectFailed(uri, socketAddress, e)
    }

    private fun containOrMatch(text: String, rule: String): Boolean = try {
        text.contains(rule) || text.matches(rule)
    } catch (th: Throwable) { false }

    companion object {
        @JvmStatic
        fun resetDefault() { /* 保留占位，如需恢复系统代理调用 ProxySelector.setDefault(null) */ }
    }
}
