package com.github.catvod.utils

import android.util.Base64
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * JAR 中较常见的工具方法兼容层。
 */
object Util {

    @JvmStatic
    fun md5(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    @JvmStatic
    fun base64(input: String): String =
        Base64.encodeToString(input.toByteArray(), Base64.NO_WRAP)

    @JvmStatic
    fun base64Decode(input: String): String =
        runCatching { String(Base64.decode(input, Base64.NO_WRAP)) }.getOrDefault("")

    @JvmStatic
    fun urlEncode(input: String): String = URLEncoder.encode(input, "UTF-8")

    @JvmStatic
    fun getHost(url: String): String =
        runCatching { URI(url).host }.getOrDefault("")
}
