package com.github.tvbox.osc.util

import org.json.JSONObject
import java.security.spec.AlgorithmParameterSpec
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object AES {

    @JvmStatic
    fun rightPadding(key: String, replace: String, Length: Int): String {
        var strReturn = ""
        var strtemp = ""
        val curLength = key.trim().length
        if (curLength > Length) {
            strReturn = key.trim().substring(0, Length)
        } else if (curLength == Length) {
            strReturn = key.trim()
        } else {
            for (i in 0 until (Length - curLength)) {
                strtemp = strtemp + replace
            }
            strReturn = key.trim() + strtemp
        }
        return strReturn
    }

    @JvmStatic
    fun ECB(data: String, key: String): String? {
        try {
            val fixedKey = rightPadding(key, "0", 16)
            val data2 = toBytes(data)
            val keySpec = SecretKeySpec(fixedKey.toByteArray(), "AES")
            val cipher = Cipher.getInstance("AES/ECB/PKCS7Padding")
            cipher.init(Cipher.DECRYPT_MODE, keySpec)
            return String(cipher.doFinal(data2))
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }

    @JvmStatic
    fun CBC(data: String, key: String, iv: String): String? {
        try {
            val cipher = Cipher.getInstance("AES/CBC/PKCS7Padding")
            val keySpec = SecretKeySpec(key.toByteArray(), "AES")
            val paramSpec: AlgorithmParameterSpec = IvParameterSpec(iv.toByteArray())
            cipher.init(Cipher.DECRYPT_MODE, keySpec, paramSpec)
            return String(cipher.doFinal(toBytes(data)))
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }

    @JvmStatic
    fun isJson(content: String?): Boolean {
        try {
            JSONObject(content)
            return true
        } catch (e: Exception) {
            return false
        }
    }

    @JvmStatic
    fun toBytes(src: String): ByteArray {
        val l = src.length / 2
        val ret = ByteArray(l)
        for (i in 0 until l) {
            ret[i] = Integer.valueOf(src.substring(i * 2, i * 2 + 2), 16).toByte()
        }
        return ret
    }
}
