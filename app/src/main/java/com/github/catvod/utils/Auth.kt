package com.github.catvod.utils

import android.net.Uri
import android.util.Base64
import java.net.URI

/**
 * 与 FongMi `com.github.catvod.utils.Auth` 对齐的最小实现。
 *
 * JAR 既可能直接引用 `Auth.Context`，也会通过
 * `OkHttp.newCall(url, headers, auth)` 把认证上下文挂到请求上。
 */
class Auth {

    companion object {

        @JvmStatic
        fun basic(userInfo: String): String {
            val value = if (userInfo.contains(":")) userInfo else "$userInfo:"
            return "Basic " + Base64.encodeToString(
                value.toByteArray(Charsets.UTF_8),
                Base64.NO_WRAP,
            )
        }

        @JvmStatic
        fun capture(
            sourceUrl: String?,
            headers: Map<String, String>,
            responseUrl: String?,
            authorization: String?,
        ): Context? {
            val sourceText = sourceUrl ?: return null
            val responseText = responseUrl ?: return null
            val source = httpUri(sourceText) ?: return null
            val response = httpUri(responseText) ?: return null
            if (!sameOrigin(source, response)) return null
            val expected = authorization(headers)
            if (expected != null) {
                return if (expected.regionMatches(0, "Basic ", 0, 6, ignoreCase = true) && expected == authorization) {
                    Context(response, expected, null, null)
                } else {
                    null
                }
            }
            if (source.userInfo != null) {
                return captureCredentials(source, response, authorization)
            }
            val token = Uri.parse(sourceText).getQueryParameter("auth")
            return if (!token.isNullOrEmpty() &&
                token == Uri.parse(responseText).getQueryParameter("auth")
            ) {
                Context(response, null, token, null)
            } else {
                null
            }
        }

        private fun captureCredentials(
            source: URI,
            response: URI,
            authorization: String?,
        ): Context? {
            val userInfo = source.userInfo ?: return null
            if (basic(userInfo) == authorization) {
                return Context(response, authorization, null, null)
            }
            if (authorization == null || !authorization.regionMatches(0, "Digest ", 0, 7, ignoreCase = true)) {
                return null
            }
            val username = parseDigest(authorization.substring(7))["username"] ?: return null
            return if (userInfo.split(":", limit = 2)[0] == username) {
                Context(response, null, null, source.rawUserInfo)
            } else {
                null
            }
        }

        private fun authorization(headers: Map<String, String>): String? =
            authAuthorization(headers)
    }

    class Context internal constructor(
        private val origin: URI?,
        private val authorization: String?,
        private val token: String?,
        private val userInfo: String?,
    ) {

        companion object {
            @JvmField
            val NONE = Context(null, null, null, null)
        }

        fun getUrl(url: String, headers: Map<String, String>): String {
            if ((token == null && userInfo == null) || !accepts(url, headers)) return url
            val uri = Uri.parse(url)
            return if (token != null) {
                uri.buildUpon().appendQueryParameter("auth", token).build().toString()
            } else {
                uri.buildUpon().encodedAuthority(userInfo + "@" + uri.encodedAuthority)
                    .build().toString()
            }
        }

        fun getHeaders(url: String, headers: Map<String, String>): Map<String, String> =
            if (authorization != null && accepts(url, headers)) {
                mapOf(AUTH_HEADER to authorization)
            } else {
                emptyMap()
            }

        private fun accepts(url: String, headers: Map<String, String>): Boolean {
            if (origin == null || authAuthorization(headers) != null) return false
            val target = httpUri(url) ?: return false
            return target.userInfo == null &&
                sameOrigin(origin, target) &&
                Uri.parse(url).getQueryParameter("auth") == null
        }
    }
}

private const val AUTH_HEADER = "Authorization"

private val DIGEST_PATTERN = Regex("(\\w+)=(?:\"([^\"]*)\"|([^,\\s\"]+))")

private fun authAuthorization(headers: Map<String, String>): String? {
    for ((key, value) in headers) {
        if (AUTH_HEADER.equals(key, ignoreCase = true)) return value
    }
    return null
}

private fun httpUri(url: String?): URI? {
    if (url == null) return null
    return try {
        val uri = URI.create(url)
        if (uri.host == null) return null
        if ("http".equals(uri.scheme, true) || "https".equals(uri.scheme, true)) uri else null
    } catch (_: IllegalArgumentException) {
        null
    }
}

private fun port(uri: URI): Int = when {
    uri.port != -1 -> uri.port
    "https".equals(uri.scheme, true) -> 443
    else -> 80
}

private fun sameOrigin(first: URI, second: URI): Boolean =
    first.scheme.equals(second.scheme, true) &&
        first.host.equals(second.host, true) &&
        port(first) == port(second)

private fun parseDigest(header: String): Map<String, String> {
    val params = HashMap<String, String>()
    for (match in DIGEST_PATTERN.findAll(header.trim())) {
        val key = match.groupValues[1]
        val value = match.groupValues[2].takeIf { it.isNotEmpty() }
            ?: match.groupValues[3]
        if (value.isNotEmpty()) params[key] = value.trim()
    }
    return params
}
