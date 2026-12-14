package com.github.tvbox.osc.bean

import android.net.Uri
import android.text.TextUtils
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken
import java.net.InetSocketAddress
import java.net.Proxy

class ProxyRule : Comparable<ProxyRule> {
    @SerializedName("name") var name: String? = null
    @SerializedName("hosts") var hosts: List<String>? = null
    @SerializedName("urls") var urls: List<String>? = null

    private var proxies: List<Proxy>? = null
    private var uris: List<Uri>? = null
    private var wildcard: Boolean = false

    fun init() {
        wildcard = false
        val hs = hosts
        if (hs != null) {
            for (host in hs) {
                if (host != null && host.indexOf('*') >= 0) { wildcard = true; break }
            }
        }
        uris = ArrayList()
        val us = urls
        if (us != null) {
            for (url in us) {
                if (TextUtils.isEmpty(url)) continue
                val uri = Uri.parse(url)
                if (isValid(uri)) (uris as MutableList<Uri>).add(uri)
            }
        }
        proxies = ArrayList()
        for (uri in (uris ?: emptyList())) {
            val proxy = create(uri)
            if (proxy != null) (proxies as MutableList<Proxy>).add(proxy)
        }
    }

    fun getName(): String = if (TextUtils.isEmpty(name)) "" else name!!
    fun getHosts(): List<String> = hosts ?: emptyList()
    fun getUrls(): List<String> = urls ?: emptyList()
    fun getProxies(): List<Proxy> = proxies ?: emptyList()

    fun getUserInfo(host: String?): String? {
        val u = uris ?: return null
        if (host == null) return null
        for (uri in u) {
            if (uri == null || uri.host == null) continue
            if (host.equalsIgnoreCase(uri.host)) {
                val userInfo = uri.userInfo
                if (!TextUtils.isEmpty(userInfo)) return userInfo
            }
        }
        return null
    }

    private fun isValid(uri: Uri?): Boolean =
        uri != null && uri.scheme != null && uri.host != null && uri.port > 0

    private fun create(uri: Uri): Proxy? {
        val address = InetSocketAddress.createUnresolved(uri.host, uri.port)
        if (isScheme(uri, "http")) return Proxy(Proxy.Type.HTTP, address)
        if (isScheme(uri, "socks")) return Proxy(Proxy.Type.SOCKS, address)
        return null
    }

    private fun isScheme(uri: Uri, scheme: String): Boolean =
        uri.scheme != null && uri.scheme!!.startsWith(scheme)

    override fun compareTo(other: ProxyRule): Int =
        java.lang.Boolean.compare(this.wildcard, other.wildcard)

    companion object {
        @JvmStatic
        fun arrayFrom(element: JsonElement): List<ProxyRule> {
            return try {
                val listType: java.lang.reflect.Type = object : TypeToken<List<ProxyRule>>() {}.type
                val items = Gson().fromJson<List<ProxyRule>>(element, listType)
                items ?: emptyList()
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}
