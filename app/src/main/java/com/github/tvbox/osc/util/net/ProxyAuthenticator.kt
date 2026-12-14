package com.github.tvbox.osc.util.net

import com.github.tvbox.osc.bean.ProxyRule
import okhttp3.Authenticator
import okhttp3.Credentials
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import java.net.InetSocketAddress

class ProxyAuthenticator(private val selector: OkProxySelector?) : Authenticator {

    override fun authenticate(route: Route?, response: Response): Request? {
        if (route == null || response.request().header("Proxy-Authorization") != null) return null
        val address = route.proxy().address()
        if (address !is InetSocketAddress) return null
        val request = response.request()
        val userInfo = findUserInfo(request.url().host(), address.hostName)
        if (userInfo == null || !userInfo.contains(":")) return null
        val index = userInfo.indexOf(':')
        if (index <= 0 || index >= userInfo.length - 1) return null
        return request.newBuilder()
            .header("Proxy-Authorization", Credentials.basic(userInfo.substring(0, index), userInfo.substring(index + 1)))
            .build()
    }

    private fun findUserInfo(requestHost: String?, proxyHost: String?): String? {
        if (selector == null || requestHost == null || proxyHost == null) return null
        for (item in selector.proxy) {
            if (matchesHost(item, requestHost)) {
                val userInfo = item.getUserInfo(proxyHost)
                if (userInfo != null) return userInfo
            }
        }
        return null
    }

    private fun matchesHost(item: ProxyRule, requestHost: String): Boolean {
        for (host in item.getHosts()) {
            if (containOrMatch(requestHost, host)) return true
        }
        return false
    }

    private fun containOrMatch(text: String, rule: String?): Boolean {
        if (rule == null) return false
        return try {
            text.contains(rule) || text.matches(rule.toRegex())
        } catch (th: Throwable) {
            false
        }
    }
}
