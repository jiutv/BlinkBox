package com.github.tvbox.osc.util

import android.text.TextUtils
import android.util.Base64
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.UnsupportedEncodingException
import java.security.MessageDigest
import java.security.NoSuchAlgorithmException

/**
 *
 * 类描述：MD5值计算
 */
object MD5 {
    private val hexDigits = charArrayOf(
        '0', '1', '2', '3', '4', '5', '6', '7', '8', '9',
        'a', 'b', 'c', 'd', 'e', 'f'
    )

    private fun newDigest(): MessageDigest? {
        return try {
            MessageDigest.getInstance("MD5")
        } catch (e: NoSuchAlgorithmException) {
            Log.e("MD5", "echo-获取MD5信息摘要失败", e)
            null
        }
    }

    /**
     * MD5值计算
     *
     * @param res 源字符串
     * @return md5值
     */
    @JvmStatic
    fun encode(res: String): String {
        return encodeBytes(res.toByteArray()) ?: ""
    }

    private fun encodeBytes(bytes: ByteArray): String? {
        try {
            val digest = newDigest() ?: return null
            val md = digest.digest(bytes)
            val str = CharArray(md.size * 2)
            var k = 0
            for (byte0 in md) {
                str[k++] = hexDigits[byte0.toInt() ushr 4 and 0xf]
                str[k++] = hexDigits[byte0.toInt() and 0xf]
            }
            return String(str)
        } catch (e: Exception) {
            return null
        }
    }

    @JvmStatic
    fun getFileMd5(f: File): String {
        val sb = StringBuffer("")
        try {
            val md = MessageDigest.getInstance("MD5")
            val buffer = ByteArray(4096)
            val fis = FileInputStream(f)
            while (true) {
                val len = fis.read(buffer)
                if (len == -1) break
                md.update(buffer, 0, len)
            }
            fis.close()
            val b = md.digest()
            for (i in b.indices) {
                var d = b[i].toInt()
                if (d < 0) {
                    d = b[i].toInt() and 0xff
                }
                if (d < 16) sb.append("0")
                sb.append(Integer.toHexString(d))
            }
        } catch (e: NoSuchAlgorithmException) {
            e.printStackTrace()
        } catch (e: IOException) {
            e.printStackTrace()
        }
        return sb.toString()
    }

    /**
     * MD5加码 生成32位md5码
     */
    @JvmStatic
    fun string2MD5(inStr: String?): String? {
        val digest = newDigest() ?: return null
        if (TextUtils.isEmpty(inStr)) {
            Log.e("MD5", "echo-参数strSource不能为空")
            return null
        }
        val charArray = inStr!!.toCharArray()
        val byteArray = ByteArray(charArray.size)

        for (i in charArray.indices) byteArray[i] = charArray[i].code.toByte()
        val md5Bytes = digest.digest(byteArray)
        val hexValue = StringBuilder()
        for (md5Byte in md5Bytes) {
            val v = md5Byte.toInt() and 0xff
            if (v < 16) hexValue.append("0")
            hexValue.append(Integer.toHexString(v))
        }
        return hexValue.toString()
    }

    /**
     * 先使用MD5进行加密，再使用Base64进行编码， 若不支持此类字符集合的加密，返回null.
     *
     * @param strSource 待加密的源字符串
     * @return 加密后的字符串，不支持此类字符集合返回null
     */
    @JvmStatic
    fun encrypt(strSource: String?): String? {
        val digest = newDigest() ?: return null
        if (TextUtils.isEmpty(strSource)) {
            Log.e("MD5", "echo-参数strSource不能为空")
            return null
        }
        try {
            val md5Bytes = digest.digest(strSource!!.toByteArray(charset("utf-8")))
            val encryptBytes = Base64.encode(md5Bytes, Base64.DEFAULT)
            val strEncrypt = String(encryptBytes, charset("utf-8"))
            return strEncrypt.substring(0, strEncrypt.length - 1) // 截断Base64产生的换行符
        } catch (e: UnsupportedEncodingException) {
            Log.e("MD5", "echo-加密模块暂不支持此字符集合" + e)
        }
        return null
    }

    @JvmStatic
    fun encrypt4login(strSource: String?, appSecert: String): String? {
        val str = encrypt(strSource) + appSecert
        return string2MD5(str)
    }
}
