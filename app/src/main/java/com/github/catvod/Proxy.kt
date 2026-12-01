package com.github.catvod

/**
 * JS 源兼容占位：部分脚本会调用 getProxy()/js2Proxy()。
 *
 * BlinkBox 暂无内置本地代理服务，这里返回与 TVBox 一致的地址格式；
 * 不使用代理/直接返回播放地址的 JS 源不受影响。
 */
class Proxy {

    companion object {
        @Volatile
        private var port: Int = 9978

        @JvmStatic
        fun set(port: Int) {
            Proxy.port = port
        }

        @JvmStatic
        fun getPort(): Int = port

        @JvmStatic
        fun getUrl(local: Boolean): String = "http://127.0.0.1:$port/proxy"
    }
}
