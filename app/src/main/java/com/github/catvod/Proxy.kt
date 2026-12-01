package com.github.catvod

import com.blinkbox.tv.spider.js.AppContextHolder

import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * JS 源代理地址：
 * 脚本里 getProxy()/js2Proxy() 会把需要带请求头、Cookie 的地址改写成
 * `http://127.0.0.1:<port>/proxy?...`，由 :spider 进程内的本地 HTTP 服务处理。
 */
class Proxy {

    companion object {

        const val DEFAULT_PORT = 9978

        private const val PORT_FILE = "spider_proxy_port"

        @Volatile
        private var port: Int = 0

        @JvmStatic
        fun set(port: Int) {
            Proxy.port = port
        }

        /**
         * :spider 进程内直接返回绑定端口；主进程通过端口文件拿到 :spider 实际使用的端口。
         */
        @JvmStatic
        fun getPort(): Int {
            val current = port
            if (current > 0) return current
            val context = AppContextHolder.context() ?: return DEFAULT_PORT
            val saved = runCatching {
                File(context.filesDir, PORT_FILE).readText().trim().toInt()
            }.getOrNull() ?: return DEFAULT_PORT
            return if (saved in 1..65535) saved else DEFAULT_PORT
        }

        @JvmStatic
        fun getUrl(local: Boolean): String =
            "http://" + (if (local) "127.0.0.1" else getIp()) + ":" + getPort() + "/proxy"

        /** TVBox 配置里的 `proxy://` 播放地址转为本地代理地址。 */
        @JvmStatic
        fun normalize(url: String): String =
            if (url.startsWith("proxy://")) getUrl(true) + "?" + url.removePrefix("proxy://") else url

        private fun getIp(): String {
            try {
                val interfaces = NetworkInterface.getNetworkInterfaces()
                while (interfaces.hasMoreElements()) {
                    val networkInterface = interfaces.nextElement()
                    val name = networkInterface.displayName
                    if (name != "eth0" && name != "wlan0") continue
                    val addresses = networkInterface.inetAddresses
                    while (addresses.hasMoreElements()) {
                        val address = addresses.nextElement()
                        if (!address.isLoopbackAddress && address is Inet4Address) {
                            return address.hostAddress ?: "127.0.0.1"
                        }
                    }
                }
            } catch (ignored: Throwable) {
            }
            return "127.0.0.1"
        }
    }
}

