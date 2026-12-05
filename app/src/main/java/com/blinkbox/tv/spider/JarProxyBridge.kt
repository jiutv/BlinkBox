package com.blinkbox.tv.spider

import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

/**
 * JAR 内部 `com.github.catvod.spider.Proxy.proxy(Map)` 的路由表。
 *
 * 壳站（如 HxqAmns）依赖宿主把 `/proxy?do=...` 转给 JAR 自己的 Proxy：
 *   - do=ck     → 返回 "ok"，JAR 的 Proxy.getPort() 才能探测到本地端口
 *   - do=xxx    → 交给 JAR 内对应源处理（加密 m3u8/ts/key）
 * 与 AVBox / FongMi 的 JarLoader 行为保持一致。
 */
object JarProxyBridge {

    private val methods = ConcurrentHashMap<String, Method>()
    private val siteJars = ConcurrentHashMap<String, String>()

    @Volatile
    private var recentJar: String = ""

    fun register(jarKey: String, method: Method) {
        if (jarKey.isBlank()) return
        methods[jarKey] = method
    }

    fun bindSite(siteKey: String, jarKey: String) {
        if (siteKey.isBlank() || jarKey.isBlank()) return
        siteJars[siteKey] = jarKey
    }

    fun setRecent(jarKey: String) {
        if (jarKey.isNotBlank()) recentJar = jarKey
    }

    fun proxyInvoke(params: Map<String, String>?): Array<Any?>? {
        val source = params ?: return null
        val args = HashMap(source)
        val siteKey = args.remove("siteKey").orEmpty()
        val ordered = buildList {
            siteJars[siteKey]?.let(::add)
            if (recentJar.isNotBlank()) add(recentJar)
            addAll(methods.keys)
        }.distinct()
        for (key in ordered) {
            val method = methods[key] ?: continue
            val result = runCatching {
                method.invoke(null, args) as? Array<Any?>
            }.getOrNull()
            if (result != null) return result
        }
        return null
    }
}
