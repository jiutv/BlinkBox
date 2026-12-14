package com.github.tvbox.osc.util

import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.util.ArrayList

object AdBlocker {
    private val AD_HOSTS: MutableList<String> = ArrayList()

    @JvmStatic fun clear() = AD_HOSTS.clear()
    @JvmStatic fun isEmpty(): Boolean = AD_HOSTS.isEmpty()
    @JvmStatic fun addAdHost(host: String) = AD_HOSTS.add(host)
    @JvmStatic fun hasHost(host: String): Boolean = AD_HOSTS.contains(host)

    @JvmStatic
    fun isAd(url: String): Boolean {
        val lower = url.lowercase()
        return AD_HOSTS.any { lower.contains(it) }
    }

    @JvmStatic
    fun createEmptyResource(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream("".toByteArray()))
}
