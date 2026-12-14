package com.github.tvbox.osc.util

import org.json.JSONObject
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class AES {
    companion object {
        @JvmStatic
        fun rightPadding(key: String, replace: String, Length: Int): String {
            val curLength = key.trim().length
            return when {
                curLength > Length -> key.trim().substring(0, Length)
                curLength == Length -> key.trim()
                else -> {
                    val sb = StringBuilder()
                    for (i in 0 until Length - curLength) sb.append(replace)
                    key.trim() + sb.toString()
                }
            }
        }

        @JvmStatic
        fun ECB(data: String, key: String): String? {
            return try {
                val keyPadded = rightPadding(key, "0", 16)
                val keySpec = SecretKeySpec(keyPadded.toByteArray(), "AES")
                val cipher = Cipher.getInstance("AES/ECB/PKCS7Padding")
                cipher.init(Cipher.DECRYPT_MODE, keySpec)
                String(cipher.doFinal(toBytes(data)))
            } catch (e: Exception) { e.printStackTrace(); null }
        }

        @JvmStatic
        fun CBC(data: String, key: String, iv: String): String? {
            return try {
                val cipher = Cipher.getInstance("AES/CBC/PKCS7Padding")
                val keySpec = SecretKeySpec(key.toByteArray(), "AES")
                val paramSpec = IvParameterSpec(iv.toByteArray())
                cipher.init(Cipher.DECRYPT_MODE, keySpec, paramSpec)
                String(cipher.doFinal(toBytes(data)))
            } catch (e: Exception) { e.printStackTrace(); null }
        }

        @JvmStatic
        fun isJson(content: String): Boolean {
            return try { JSONObject(content); true } catch (e: Exception) { false }
        }

        @JvmStatic
        fun toBytes(src: String): ByteArray {
            val l = src.length / 2
            val ret = ByteArray(l)
            for (i in 0 until l) ret[i] = Integer.valueOf(src.substring(i * 2, i * 2 + 2), 16).toByte()
            return ret
        }
    }
}
