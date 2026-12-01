package com.blinkbox.tv.data

import android.net.Uri
import android.os.Environment
import android.util.Base64
import kotlinx.serialization.json.Json
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 配置地址归一化与加密配置解码。
 *
 * 移植自 AVBox 的 `ConfigParser.configUrl` 与 `ApiConfig.FindResult`：
 * - 支持 `clan://host:port/path`、`clan://localhost/path`、`file://`、`content://` 与免协议头地址；
 * - 支持 `;pk;` 后缀携带 AES 密钥；
 * - 支持 `XXXXXXXX**` 前缀的 Base64 包裹、`2423` 格式的 AES-CBC 与 `;pk;` 的 AES-ECB 加密配置。
 */
object ConfigCodec {

    private const val PK_SPLIT = ";pk;"
    private const val CLAN_LOCAL = "clan://localhost/"
    private const val CLAN_PREFIX = "clan://"

    data class Resolved(
        val url: String,
        val key: String? = null,
        val localPath: String? = null,
    )

    fun resolve(raw: String): Resolved {
        var text = raw.trim()
        var key: String? = null
        val pkIndex = text.indexOf(PK_SPLIT)
        if (pkIndex >= 0) {
            key = text.substring(pkIndex + PK_SPLIT.length).trim().takeIf { it.isNotBlank() }
            text = text.substring(0, pkIndex).trim()
        }
        if (text.startsWith("content://")) {
            return Resolved(text, key)
        }
        if (text.startsWith("file://")) {
            val path = Uri.decode(text.removePrefix("file://"))
            return Resolved(text, key, path)
        }
        if (text.startsWith(CLAN_LOCAL)) {
            val path = Environment.getExternalStorageDirectory().absolutePath + "/" +
                Uri.decode(text.removePrefix(CLAN_LOCAL)).trimStart('/')
            return Resolved("file://$path", key, path)
        }
        if (text.startsWith(CLAN_PREFIX)) {
            // clan://192.168.1.2:9978/xxx -> http://192.168.1.2:9978/file/xxx
            val rest = text.removePrefix(CLAN_PREFIX)
            val slash = rest.indexOf('/')
            if (slash > 0) {
                val host = rest.substring(0, slash)
                val path = rest.substring(slash + 1).trimStart('/')
                return Resolved("http://$host/file/$path", key)
            }
            return Resolved(text, key)
        }
        if (!text.startsWith("http://") && !text.startsWith("https://")) {
            text = "http://$text"
        }
        return Resolved(text, key)
    }

    /**
     * 尝试解码加密/包裹的配置正文。无法识别时原样返回。
     */
    fun decode(raw: String, key: String?): String {
        var content = raw.trim()
        if (content.isEmpty() || isJson(content)) return raw
        try {
            val packed = Regex("[A-Za-z0-9]{8}\\*\\*").find(content)
            if (packed != null) {
                content = content.substring(packed.range.first + 10)
                content = String(Base64.decode(content, Base64.DEFAULT), Charsets.UTF_8)
            }
            content = content.trim()
            if (content.startsWith("2423")) {
                val compact = content.replace(Regex("\\s+"), "")
                val bodyStart = compact.indexOf("2324")
                if (bodyStart >= 0 && compact.length > bodyStart + 30) {
                    val data = compact.substring(bodyStart + 4, compact.length - 26)
                    val hex = String(AesCompat.toBytes(compact), Charsets.UTF_8).lowercase(Locale.ROOT)
                    val keyStart = hex.indexOf("\$#")
                    val keyEnd = hex.indexOf("#\$")
                    if (keyStart >= 0 && keyEnd > keyStart && hex.length > 13) {
                        val aesKey = AesCompat.rightPadding(hex.substring(keyStart + 2, keyEnd), "0", 16)
                        val iv = AesCompat.rightPadding(hex.substring(hex.length - 13), "0", 16)
                        AesCompat.cbc(data, aesKey, iv)?.let { return it }
                    }
                }
            } else if (!key.isNullOrBlank() && !isJson(content)) {
                AesCompat.ecb(content, key)?.let { return it }
            }
            if (isJson(content)) return content
        } catch (_: Throwable) {
            // 不是加密配置，保持原样
        }
        return raw
    }

    private fun isJson(content: String): Boolean {
        val text = content.trim()
        if (!text.startsWith("{") && !text.startsWith("[")) return false
        return runCatching { json.parseToJsonElement(text) }.isSuccess
    }

    private val json = Json { isLenient = true; ignoreUnknownKeys = true; allowTrailingComma = true }
}

/** 与 AVBox 一致的 AES 兼容实现（PKCS5 填充在 AES 下等价于 PKCS7）。 */
internal object AesCompat {

    fun rightPadding(key: String, replace: String, length: Int): String {
        val trimmed = key.trim()
        return when {
            trimmed.length > length -> trimmed.substring(0, length)
            trimmed.length == length -> trimmed
            else -> trimmed + replace.repeat(length - trimmed.length)
        }
    }

    fun ecb(data: String, key: String): String? = runCatching {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(rightPadding(key, "0", 16).toByteArray(Charsets.UTF_8), "AES"))
        String(cipher.doFinal(toBytes(data)), Charsets.UTF_8)
    }.getOrNull()

    fun cbc(data: String, key: String, iv: String): String? = runCatching {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        val keySpec = SecretKeySpec(rightPadding(key, "0", 16).toByteArray(Charsets.UTF_8), "AES")
        cipher.init(Cipher.DECRYPT_MODE, keySpec, IvParameterSpec(rightPadding(iv, "0", 16).toByteArray(Charsets.UTF_8)))
        String(cipher.doFinal(toBytes(data)), Charsets.UTF_8)
    }.getOrNull()

    fun toBytes(src: String): ByteArray {
        val hex = src.trim()
        if (hex.length < 2 || hex.length % 2 != 0) throw IllegalArgumentException("invalid hex")
        return ByteArray(hex.length / 2) { index ->
            hex.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }
}
