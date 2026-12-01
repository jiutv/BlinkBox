package com.blinkbox.tv.data

import com.blinkbox.tv.model.JarSource
import com.blinkbox.tv.model.JarSpec

/**
 * 把 SiteConfig.jar 解析成结构化声明，只做字符串处理，不发起网络请求。
 */
object JarSourceResolver {

    private val MD5_PATTERN = Regex("^[0-9a-fA-F]{32}$")

    fun resolve(raw: String?): Result<JarSpec> = runCatching {
        val text = raw?.trim().orEmpty()
        if (text.isBlank()) throw JarStoreError.NotConfigured()

        val separator = text.indexOf(';')
        val head = if (separator >= 0) text.substring(0, separator) else text
        val location = head.trim().let {
            if (it.startsWith("//")) "https:$it" else it
        }
        if (location.isBlank()) throw JarStoreError.NotConfigured()

        val tokens = if (separator < 0) {
            emptyList()
        } else {
            text.substring(separator + 1)
                .split(';')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
        }
        val md5 = tokens.firstOrNull { MD5_PATTERN.matches(it) }?.lowercase()
        val md5Url = tokens.firstOrNull { token ->
            token != md5 && (token.startsWith("http://", true) || token.startsWith("https://", true))
        }

        val source = when {
            location.startsWith("http://", true) || location.startsWith("https://", true) -> JarSource.REMOTE
            location.startsWith("asset://", true) || location.startsWith("assets://", true) -> JarSource.ASSET
            location.startsWith("file://", true) -> JarSource.LOCAL
            location.startsWith("/") -> JarSource.LOCAL
            else -> throw JarStoreError.Unsupported("不支持的 JAR 地址：${location.take(120)}")
        }

        JarSpec(
            raw = text,
            location = location,
            source = source,
            md5 = md5,
            md5Url = md5Url,
        )
    }
}
