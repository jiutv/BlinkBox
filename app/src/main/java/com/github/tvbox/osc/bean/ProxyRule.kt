package com.github.tvbox.osc.bean;

import android.net.Uri
import android.text.TextUtils
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken
import java.net.InetSocketAddress
import java.util.ArrayList
import java.util.Collections

class ProxyRule : Comparable<ProxyRule> {

    @SerializedName("name")
    private var nameValue: String? = null

    @SerializedName("hosts")
    private var hostsValue: List<String>? = null

    @SerializedName("urls")
    private var urlsValue: List<String>? = null

    private var proxiesValue: List<java.net.Proxy>? = null

    private var urisValue: List<Uri>? = null

    private var wildcard = false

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
        urisValue = uriList
        val proxyList = ArrayList<java.net.Proxy>()
        for (uri in uriList) {
            val proxy = create(uri)
            if (proxy != null) proxyList.add(proxy)
        }
        proxiesValue = proxyList
    }

    fun getName(): String {
        return if (TextUtils.isEmpty(nameValue)) "" else nameValue!!
    }

    fun getHosts(): List<String> {
        return hostsValue ?: Collections.emptyList()
    }

    fun getUrls(): List<String> {
        return urlsValue ?: Collections.emptyList()
    }

    fun getProxies(): List<java.net.Proxy> {
        return proxiesValue ?: Collections.emptyList()
    }

    fun getUserInfo(host: String?): String? {
        val uriList = urisValue ?: return null
        if (host == null) return null
        for (uri in uriList) {
            if (uri == null || uri.host == null) continue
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

    private fun create(uri: Uri): java.net.Proxy? {
        val address = InetSocketAddress.createUnresolved(uri.host, uri.port)
        if (isScheme(uri, "http")) return java.net.Proxy(java.net.Proxy.Type.HTTP, address)
        if (isScheme(uri, "socks")) return java.net.Proxy(java.net.Proxy.Type.SOCKS, address)
        return null
    }

    private fun isScheme(uri: Uri, scheme: String): Boolean {
        return uri.scheme?.startsWith(scheme) == true
    }

    override fun compareTo(other: ProxyRule): Int {
        return java.lang.Boolean.compare(this.wildcard, other.wildcard)
    }

    companion object {
        @JvmStatic
        fun arrayFrom(element: JsonElement?): List<ProxyRule> {
            try {
                val listType = object : TypeToken<List<ProxyRule>>() {}.type
                val items: List<ProxyRule>? = Gson().fromJson(element, listType)
                return items ?: Collections.emptyList()
            } catch (e: Exception) {
                return Collections.emptyList()
            }
        }
    }
}
