package com.blinkbox.tv.data

import android.os.Environment
import com.blinkbox.tv.model.JarSource
import com.blinkbox.tv.model.JarSpec

/**
 * 把 SiteConfig.jar 解析成结构化声明。
 *
 * 覆盖 TVBox 生态常见的写法：
 * - `http(s)://...`、协议相对 `//...`
 * - `clan://host/path`（转 http）、`clan://localhost/path`（转外置存储）
 * - `assets://...`、`assets/...`、`asset://...`
 * - `file://...`、`file:/...`、绝对路径
 * - `img+http(s)://...`（正文里藏 Base64 JAR）
 */
object JarSourceResolver {

    private val MD5_PATTERN = Regex("^[0-9a-fA-F]{32}$")
    private const val CLAN_PREFIX = "clan://"

    fun resolve(raw: String?): Result<JarSpec> = runCatching {
        val text = raw?.trim().orEmpty()
        if (text.isBlank()) throw JarStoreError.NotConfigured()

        val separator = text.indexOf(';')
        val head = if (separator >= 0) text.substring(0, separator) else text
        var location = head.trim().let {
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

        var forced: JarSource? = null
        if (location.startsWith("img+", true)) {
            forced = JarSource.IMG
            location = location.substring(4).trim()
        }
        if (location.isBlank()) throw JarStoreError.Unsupported("img+ 后缺少 JAR 地址")

        val (normalized, detected) = normalize(location)
        JarSpec(
            raw = text,
            location = normalized,
            source = forced ?: detected,
            md5 = md5,
            md5Url = md5Url,
        )
    }

    private fun normalize(location: String): Pair<String, JarSource> = when {
        location.startsWith("http://", true) || location.startsWith("https://", true) ->
            location to JarSource.REMOTE

        location.startsWith(CLAN_PREFIX, true) -> clan(location)

        location.startsWith("asset://", true) || location.startsWith("assets://", true) ->
            location to JarSource.ASSET

        location.startsWith("assets/", true) ->
            "assets://${location.substringAfter('/')}" to JarSource.ASSET

        location.startsWith("file://", true) || location.startsWith("file:/", true) ->
            location to JarSource.LOCAL

        location.startsWith("/") -> location to JarSource.LOCAL

        else -> throw JarStoreError.Unsupported("不支持的 JAR 地址：${location.take(120)}")
    }

    private fun clan(url: String): Pair<String, JarSource> {
        val rest = url.substring(CLAN_PREFIX.length)
        if (rest.startsWith("localhost/", true)) {
            val path = Environment.getExternalStorageDirectory().absolutePath + "/" +
                rest.substringAfter('/').trimStart('/')
            return "file://$path" to JarSource.LOCAL
        }
        val slash = rest.indexOf('/')
        if (slash > 0) {
            val host = rest.substring(0, slash)
            val path = rest.substring(slash + 1).trimStart('/')
            return "http://$host/file/$path" to JarSource.REMOTE
        }
        throw JarStoreError.Unsupported("clan 地址缺少路径：${url.take(120)}")
    }
}
