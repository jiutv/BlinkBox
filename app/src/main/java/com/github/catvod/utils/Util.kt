package com.github.catvod.utils

import android.util.Base64
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * JAR 中较常见的工具方法兼容层。
 */
object Util {

    @JvmField
    val CHROME = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    @JvmField
    val URL_SAFE: Int = Base64.DEFAULT or Base64.URL_SAFE or Base64.NO_WRAP

    @JvmStatic
    fun md5(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    @JvmStatic
    fun base64(input: String): String = base64(input.toByteArray(), Base64.DEFAULT or Base64.NO_WRAP)

    @JvmStatic
    fun base64(bytes: ByteArray): String = base64(bytes, Base64.DEFAULT or Base64.NO_WRAP)

    @JvmStatic
    fun base64(input: String, flags: Int): String = base64(input.toByteArray(), flags)

    @JvmStatic
    fun base64(bytes: ByteArray, flags: Int): String =
        Base64.encodeToString(bytes, flags)

    @JvmStatic
    fun base64Decode(input: String): String =
        runCatching { String(decode(input)) }.getOrDefault("")

    @JvmStatic
    fun decode(input: String): ByteArray = decode(input, Base64.DEFAULT or Base64.NO_WRAP)

    @JvmStatic
    fun decode(input: String, flags: Int): ByteArray =
        runCatching { Base64.decode(input, flags) }.getOrDefault(ByteArray(0))

    @JvmStatic
    fun hex2byte(input: String): ByteArray {
        val text = input.trim()
        val size = text.length / 2
        val bytes = ByteArray(size)
        for (index in 0 until size) {
            bytes[index] = text.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
        return bytes
    }

    @JvmStatic
    fun urlEncode(input: String): String = URLEncoder.encode(input, "UTF-8")

    @JvmStatic
    fun containOrMatch(text: String, regex: String): Boolean =
        runCatching { text.contains(regex) || text.matches(Regex(regex)) }.getOrDefault(false)

    @JvmStatic
    fun substring(text: String?): String = substring(text, 1)

    @JvmStatic
    fun substring(text: String?, num: Int): String {
        if (text != null && text.length > num) return text.substring(0, text.length - num)
        return text.orEmpty()
    }

    @JvmStatic
    fun getHost(url: String): String =
        runCatching { URI(url).host }.getOrDefault("")

    @JvmStatic
    fun getIp(): String = runCatching {
        val interfaces = NetworkInterface.getNetworkInterfaces()
        while (interfaces.hasMoreElements()) {
            val network = interfaces.nextElement()
            if (!network.isUp || network.isLoopback) continue
            val name = network.displayName.orEmpty()
            if (!name.startsWith("wlan") && !name.startsWith("eth")) continue
            val addresses = network.inetAddresses
            while (addresses.hasMoreElements()) {
                val address = addresses.nextElement()
                if (!address.isLoopbackAddress && address is Inet4Address) {
                    return@runCatching address.hostAddress.orEmpty()
                }
            }
        }
        ""
    }.getOrDefault("")
}
