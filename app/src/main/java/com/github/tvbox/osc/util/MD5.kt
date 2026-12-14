package com.github.tvbox.osc.util

import android.text.TextUtils
import android.util.Base64
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.security.MessageDigest

class MD5 {
    companion object {
        private val hexDigits = charArrayOf('0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'a', 'b', 'c', 'd', 'e', 'f')

        private fun newDigest(): MessageDigest? = try { MessageDigest.getInstance("MD5") } catch (e: Exception) { Log.e("MD5", "echo-获取MD5信息摘要失败", e); null }

        @JvmStatic
        fun encode(res: String): String? = encode(res.toByteArray())

        private fun encode(bytes: ByteArray): String? {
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
            } catch (e: Exception) { return null }
        }

        @JvmStatic
        fun getFileMd5(f: File): String {
            val sb = StringBuffer()
            try {
                val md = MessageDigest.getInstance("MD5")
                val buffer = ByteArray(4096)
                val fis = FileInputStream(f)
                var len: Int
                while (fis.read(buffer).also { len = it } != -1) md.update(buffer, 0, len)
                fis.close()
                for (b in md.digest()) {
                    var d = b.toInt()
                    if (d < 0) d = b.toInt() and 0xff
                    if (d < 16) sb.append("0")
                    sb.append(Integer.toHexString(d))
                }
            } catch (e: Exception) { e.printStackTrace() }
            return sb.toString()
        }

        @JvmStatic
        fun string2MD5(inStr: String): String? {
            val digest = newDigest() ?: return null
            if (TextUtils.isEmpty(inStr)) { Log.e("MD5", "echo-参数strSource不能为空"); return null }
            val md5Bytes = digest.digest(inStr.toByteArray())
            val hexValue = StringBuilder()
            for (md5Byte in md5Bytes) {
                val `val` = md5Byte.toInt() and 0xff
                if (`val` < 16) hexValue.append("0")
                hexValue.append(Integer.toHexString(`val`))
            }
            return hexValue.toString()
        }

        @JvmStatic
        fun encrypt(strSource: String): String? {
            val digest = newDigest() ?: return null
            if (TextUtils.isEmpty(strSource)) { Log.e("MD5", "echo-参数strSource不能为空"); return null }
            return try {
                val md5Bytes = digest.digest(strSource.toByteArray(charset("utf-8")))
                val encryptBytes = Base64.encode(md5Bytes, Base64.DEFAULT)
                String(encryptBytes, charset("utf-8")).substring(0, String(encryptBytes, charset("utf-8")).length - 1)
            } catch (e: Exception) { null }
        }

        @JvmStatic
        fun encrypt4login(strSource: String, appSecert: String): String? = string2MD5(encrypt(strSource) + appSecert)
    }
}
