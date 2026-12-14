package com.github.tvbox.osc.bean

import android.net.Uri
import android.text.TextUtils
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken
import java.lang.reflect.Type
import java.net.InetSocketAddress
import java.net.Proxy

class ProxyRule : Comparable<ProxyRule> {

    @field:SerializedName("name")
    private var name: String? = null

    @field:SerializedName("hosts")
    private var hosts: List<String>? = null

    @field:SerializedName("urls")
    private var urls: List<String>? = null

    private var proxies: List<Proxy>? = null

    private var uris: List<Uri>? = null

    private var wildcard: Boolean = false

    fun init() {
        wildcard = false
        for (host in getHosts()) {
            if (host != null && host.indexOf('*') >= 0) {
                wildcard = true
                break
            }
        }
        val uriList = ArrayList<Uri>()
        for (url in getUrls()) {
            if (TextUtils.isEmpty(url)) continue
            val uri = Uri.parse(url)
            if (isValid(uri)) uriList.add(uri)
        }
        uris = uriList
        val proxyList = ArrayList<Proxy>()
        for (uri in uriList) {
            val proxy = create(uri)
            if (proxy != null) proxyList.add(proxy)
        }
        proxies = proxyList
    }

    fun getName(): String {
        return if (TextUtils.isEmpty(name)) "" else name!!
    }

    fun getHosts(): List<String> {
        return hosts ?: emptyList()
    }

    fun getUrls(): List<String> {
        return urls ?: emptyList()
    }

    fun getProxies(): List<Proxy> {
        return proxies ?: emptyList()
    }

    fun getUserInfo(host: String?): String? {
        val uriList = uris ?: return null
        if (host == null) return null
        for (uri in uriList) {
            if (uri.host == null) continue
            if (host.equals(uri.host, ignoreCase = true)) {
                val userInfo = uri.userInfo
                if (!TextUtils.isEmpty(userInfo)) return userInfo
            }
        }
        return null
    }

    private fun isValid(uri: Uri?): Boolean {
        return uri != null && uri.scheme != null && uri.host != null && uri.port > 0
    }

    private fun create(uri: Uri): Proxy? {
        val address = InetSocketAddress.createUnresolved(uri.host, uri.port)
        if (isScheme(uri, "http")) return Proxy(Proxy.Type.HTTP, address)
        if (isScheme(uri, "socks")) return Proxy(Proxy.Type.SOCKS, address)
        return null
    }

    private fun isScheme(uri: Uri, scheme: String): Boolean {
        val uriScheme = uri.scheme
        return uriScheme != null && uriScheme.startsWith(scheme)
    }

    override fun compareTo(other: ProxyRule): Int {
        return java.lang.Boolean.compare(this.wildcard, other.wildcard)
    }

    companion object {
        @JvmStatic
        fun arrayFrom(element: JsonElement?): List<ProxyRule> {
            try {
                val listType: Type = object : TypeToken<List<ProxyRule>>() {}.type
                val items = Gson().fromJson<List<ProxyRule>>(element, listType)
                return items ?: emptyList()
            } catch (e: Exception) {
                return emptyList()
            }
        }
    }
}
