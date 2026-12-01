package com.blinkbox.tv.spider.server

import com.blinkbox.tv.spider.js.AppLog
import com.blinkbox.tv.spider.js.HttpClients
import com.github.catvod.Proxy

import java.io.ByteArrayInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.LinkedHashMap
import java.util.regex.Matcher
import java.util.regex.Pattern

import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * 与 AVBox StreamProxy 对齐的直播/切片代理：
 * `/proxy?go=live` 把 m3u8 里的分片、key、嵌套 m3u8 全部改写成代理地址，
 * 从而把请求头（UA/Referer/Cookie 等）带到每一段流请求上。
 */
object StreamProxy {

    private val URI_ATTR = Pattern.compile("URI=\"([^\"]+)\"")

    @JvmStatic
    fun proxy(params: Map<String, String>): Array<Any?>? {
        try {
            val what = params["go"] ?: return null
            if (what == "live") return itv(params)
            if (what == "bom") return removeBOMFromM3U8(params)
            if (what == "ad") return null
        } catch (th: Throwable) {
            AppLog.e("Proxy", "proxy request failed", th)
        }
        return null
    }

    @JvmStatic
    fun itv(params: Map<String, String>): Array<Any?>? {
        try {
            val raw = params["url"] ?: return null
            val type = params["type"] ?: return null
            val url = URLDecoder.decode(raw, "UTF-8")
            val client = HttpClients.defaultClient
            val result = arrayOfNulls<Any>(4)
            if (type == "m3u8") {
                executeRequest(client, buildRequest(url, params)).use { response ->
                    if (!response.isSuccessful) throw IOException("M3U8 Request failed with code: ${response.code}")
                    val body = response.body ?: throw IOException("M3U8 body is null")
                    val content = body.string()
                    val finalUrl = response.request.url.toString()
                    val m3u8 = processM3u8Content(content, finalUrl, params)
                    result[0] = 200
                    result[1] = "application/vnd.apple.mpegurl"
                    result[2] = ByteArrayInputStream(m3u8.toByteArray(Charsets.UTF_8))
                }
            } else if (type == "ts" || type == "media" || type == "key") {
                val response = executeRequest(client, buildRequest(url, params))
                if (!response.isSuccessful) {
                    val code = response.code
                    response.close()
                    throw IOException("Media Request failed with code: $code")
                }
                result[0] = response.code
                result[1] = getMime(type, url, response)
                result[2] = ResponseInputStream(response)
                result[3] = responseHeaders(response)
            } else {
                throw IllegalArgumentException("Invalid type: $type")
            }
            return result
        } catch (e: Exception) {
            AppLog.e("Proxy", "itv request failed | type=" + params["type"] + " | " + e.message)
            return null
        }
    }

    @JvmStatic
    fun removeBOMFromM3U8(params: Map<String, String>): Array<Any?>? {
        try {
            val raw = params["url"] ?: return null
            val url = URLDecoder.decode(raw, "UTF-8")
            val redirectUrl = redirectedUrl(url)
            val result = arrayOfNulls<Any>(3)
            executeRequest(HttpClients.defaultClient, Request.Builder().url(redirectUrl).build()).use { response ->
                if (!response.isSuccessful) throw IOException("M3U8 Request failed with code: ${response.code}")
                var content = (response.body ?: throw IOException("M3U8 body is null")).string()
                if (content.startsWith("\ufeff")) content = content.substring(1)
                result[0] = 200
                result[1] = "application/vnd.apple.mpegurl"
                result[2] = ByteArrayInputStream(content.toByteArray(Charsets.UTF_8))
            }
            return result
        } catch (e: Exception) {
            AppLog.d("Proxy", e.message.orEmpty())
            return null
        }
    }

    private fun buildRequest(url: String, params: Map<String, String>): Request {
        val builder = Request.Builder().url(url)
        copyHeader(builder, params, "ua", "User-Agent")
        copyHeader(builder, params, "user-agent", "User-Agent")
        copyHeader(builder, params, "User-Agent", "User-Agent")
        copyHeader(builder, params, "referer", "Referer")
        copyHeader(builder, params, "Referer", "Referer")
        copyHeader(builder, params, "origin", "Origin")
        copyHeader(builder, params, "Origin", "Origin")
        copyHeader(builder, params, "cookie", "Cookie")
        copyHeader(builder, params, "Cookie", "Cookie")
        copyHeader(builder, params, "range", "Range")
        copyHeader(builder, params, "Range", "Range")
        copyHeader(builder, params, "accept", "Accept")
        copyHeader(builder, params, "Accept", "Accept")
        copyHeader(builder, params, "accept-language", "Accept-Language")
        copyHeader(builder, params, "Accept-Language", "Accept-Language")
        return builder.build()
    }

    private fun copyHeader(
        builder: Request.Builder,
        params: Map<String, String>,
        paramKey: String,
        headerKey: String,
    ) {
        val value = params[paramKey]?.takeIf { it.isNotEmpty() } ?: return
        val resolved = if (headerKey.equals("User-Agent", ignoreCase = true)) {
            com.blinkbox.tv.data.UserAgents.resolve(value) ?: value
        } else {
            value
        }
        builder.header(headerKey, resolved)
    }

    @Throws(IOException::class)
    private fun executeRequest(client: OkHttpClient, request: Request): Response {
        return client.newCall(request).execute()
    }

    private fun processM3u8Content(content: String?, m3u8Url: String, params: Map<String, String>): String {
        if (content == null) return ""
        var text = content
        if (text.startsWith("\ufeff")) text = text.substring(1)
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split("\n")
        val processed = StringBuilder()
        var nextIsVariant = false
        for (line in lines) {
            val item = line.trim { it <= ' ' }
            if (item.isEmpty()) {
                processed.append(line).append("\n")
            } else if (item.startsWith("#")) {
                processed.append(rewriteUriAttributes(m3u8Url, line, params)).append("\n")
                nextIsVariant = item.startsWith("#EXT-X-STREAM-INF")
            } else {
                val type = if (nextIsVariant || isM3u8Url(item)) "m3u8" else "media"
                processed.append(joinUrl(m3u8Url, line, type, params)).append("\n")
                nextIsVariant = false
            }
        }
        return processed.toString().replace("\\n\\n", "\n")
    }

    private fun rewriteUriAttributes(base: String, line: String, params: Map<String, String>): String {
        val matcher = URI_ATTR.matcher(line)
        val buffer = StringBuffer()
        while (matcher.find()) {
            val uri = matcher.group(1)
            val type = proxyTypeForUriAttr(line, uri)
            val replacement = "URI=\"" + joinUrl(base, uri, type, params) + "\""
            matcher.appendReplacement(buffer, Matcher.quoteReplacement(replacement))
        }
        matcher.appendTail(buffer)
        return buffer.toString()
    }

    private fun proxyTypeForUriAttr(line: String?, uri: String?): String {
        val upper = line?.uppercase().orEmpty()
        if (upper.startsWith("#EXT-X-KEY") || upper.startsWith("#EXT-X-SESSION-KEY")) return "key"
        if (isM3u8Url(uri) || upper.startsWith("#EXT-X-I-FRAME-STREAM-INF")) return "m3u8"
        return "media"
    }

    private fun isM3u8Url(url: String?): Boolean {
        if (url == null) return false
        var lower = url.lowercase()
        val query = lower.indexOf('?')
        if (query >= 0) lower = lower.substring(0, query)
        return lower.endsWith(".m3u8") || lower.endsWith(".m3u")
    }

    @JvmStatic
    fun joinUrl(base: String?, url: String?, type: String, params: Map<String, String>?): String {
        val b = base.orEmpty()
        var u = url.orEmpty()
        try {
            u = u.trim { it <= ' ' }
            if (u.startsWith("data:") || u.startsWith("blob:")) return u
            val baseUri = URI(b.trim { it <= ' ' })
            val urlUri = URI(u)
            val proxyUrl = Proxy.getUrl(true) + "?go=live&type=" + type + headerQuery(params) + "&url="
            return when {
                u.startsWith("http://") || u.startsWith("https://") ->
                    proxyUrl + URLEncoder.encode(urlUri.toString(), "UTF-8")

                u.startsWith("://") ->
                    proxyUrl + URLEncoder.encode(URI(baseUri.scheme + u).toString(), "UTF-8")

                u.startsWith("//") ->
                    proxyUrl + URLEncoder.encode(URI(baseUri.scheme + ":" + u).toString(), "UTF-8")

                else -> {
                    val resolved = baseUri.resolve(u)
                    proxyUrl + URLEncoder.encode(resolved.toString(), "UTF-8")
                }
            }
        } catch (e: Exception) {
            AppLog.e("Proxy", e)
            return fallbackUrl(u, type, params)
        }
    }

    private fun fallbackUrl(url: String, type: String, params: Map<String, String>?): String {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return url
        return try {
            Proxy.getUrl(true) + "?go=live&type=" + type + headerQuery(params) + "&url=" +
                URLEncoder.encode(url, "UTF-8")
        } catch (e: Exception) {
            AppLog.d("Proxy", e.message.orEmpty())
            url
        }
    }

    private fun headerQuery(params: Map<String, String>?): String {
        if (params == null) return ""
        val sb = StringBuilder()
        appendQueryHeader(sb, params, "User-Agent", "ua")
        appendQueryHeader(sb, params, "user-agent", "ua")
        appendQueryHeader(sb, params, "Referer", "referer")
        appendQueryHeader(sb, params, "referer", "referer")
        appendQueryHeader(sb, params, "Origin", "origin")
        appendQueryHeader(sb, params, "origin", "origin")
        appendQueryHeader(sb, params, "Cookie", "cookie")
        appendQueryHeader(sb, params, "cookie", "cookie")
        return sb.toString()
    }

    private fun appendQueryHeader(sb: StringBuilder, params: Map<String, String>, from: String, to: String) {
        if (sb.indexOf("&$to=") >= 0) return
        val value = params[from]?.takeIf { it.isNotEmpty() } ?: return
        sb.append("&").append(to).append("=").append(URLEncoder.encode(value, "UTF-8"))
    }

    private fun getMime(type: String?, url: String?, response: Response): String {
        val contentType = response.header("Content-Type")
        if (!contentType.isNullOrEmpty()) return contentType
        if (type == "key") return "application/octet-stream"
        var lower = url?.lowercase().orEmpty()
        val query = lower.indexOf('?')
        if (query >= 0) lower = lower.substring(0, query)
        if (lower.endsWith(".m4s") || lower.endsWith(".mp4") || lower.endsWith(".m4v")) return "video/mp4"
        if (lower.endsWith(".aac")) return "audio/aac"
        if (lower.endsWith(".vtt")) return "text/vtt"
        return "video/mp2t"
    }

    private fun responseHeaders(response: Response): Map<String, String> {
        val headers = LinkedHashMap<String, String>()
        copyResponseHeader(response, headers, "Content-Range")
        copyResponseHeader(response, headers, "Accept-Ranges")
        copyResponseHeader(response, headers, "Content-Length")
        copyResponseHeader(response, headers, "Cache-Control")
        return headers
    }

    private fun copyResponseHeader(response: Response, headers: MutableMap<String, String>, key: String) {
        val value = response.header(key)
        if (!value.isNullOrEmpty()) headers[key] = value
    }

    private class ResponseInputStream(response: Response) :
        FilterInputStream(requireNotNull(response.body) { "response body is null" }.byteStream()) {

        private val response: Response = response

        override fun close() {
            try {
                super.close()
            } finally {
                response.close()
            }
        }
    }

    @JvmStatic
    @Throws(IOException::class)
    fun redirectedUrl(url: String): String {
        val client = HttpClients.defaultClient.newBuilder()
            .followRedirects(false)
            .build()
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (response.isRedirect) {
                val resolved = resolveRedirectLocation(response.request.url, response.header("Location"))
                if (resolved != null) return resolved
            }
            return url
        }
    }

    @JvmStatic
    fun resolveRedirectLocation(requestUrl: HttpUrl?, location: String?): String? {
        if (requestUrl == null || location.isNullOrEmpty()) return null
        return try {
            requestUrl.resolve(location)?.toString()
        } catch (e: Exception) {
            AppLog.d("Proxy", e.message.orEmpty())
            null
        }
    }
}
