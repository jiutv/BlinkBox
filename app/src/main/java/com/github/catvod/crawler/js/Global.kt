package com.github.catvod.crawler.js

import androidx.annotation.Keep

import com.github.catvod.Proxy
import com.github.catvod.crawler.js.rsa.RSAEncrypt
import com.whl.quickjs.wrapper.ContextSetter
import com.whl.quickjs.wrapper.Function
import com.whl.quickjs.wrapper.JSArray
import com.whl.quickjs.wrapper.JSFunction
import com.whl.quickjs.wrapper.JSObject
import com.whl.quickjs.wrapper.JSUtils
import com.whl.quickjs.wrapper.QuickJSContext

import org.json.JSONObject

import java.io.IOException
import java.net.URLEncoder

import java.util.Timer
import java.util.TimerTask
import java.util.concurrent.ExecutorService

import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response

open class Global(@JvmField var executor: ExecutorService) {
    private var runtime: QuickJSContext? = null
    private val timer: Timer

    init {
        this.timer = Timer()
    }

    @Keep
    @Function
    open fun getProxy(local: Boolean): String {
        return Proxy.getUrl(local) + "?do=js"
    }

    @Keep
    @Function
    open fun js2Proxy(dynamic: Boolean?, siteType: Int?, siteKey: String?, url: String?, headers: JSObject?): String {
        val local = dynamic == null || !dynamic
        return getProxy(local) + "&from=catvod" + "&siteType=" + siteType + "&siteKey=" + siteKey + "&header=" + URLEncoder.encode(headers!!.stringify()) + "&url=" + URLEncoder.encode(url)
    }

    @Keep
    @Function
    open fun joinUrl(parent: String?, child: String?): String? {
        return HtmlParser.joinUrl(parent, child)
    }

    @Keep
    @Function
    open fun pd(html: String, rule: String, add_url: String): String {
        return HtmlParser.parseDomForUrl(html, rule, add_url)
    }

    @Keep
    @Function
    open fun pdfh(html: String, rule: String): String {
        return HtmlParser.parseDomForUrl(html, rule, "")
    }

    @Keep
    @Function
    open fun pdfa(html: String, rule: String): JSArray {
        return JSUtils<String>().toArray(runtime, HtmlParser.parseDomForArray(html, rule))
    }

    @Keep
    @Function
    open fun pdfla(html: String, p1: String, list_text: String, list_url: String, add_url: String): JSArray {
        return JSUtils<String>().toArray(runtime, HtmlParser.parseDomForList(html, p1, list_text, list_url, add_url))
    }

    @Keep
    @Function
    open fun s2t(text: String?): String? {
        if (text == null) return null
        return try {
            Trans.s2t(false, text)
        } catch (e: Exception) {
            ""
        }
    }

    @Keep
    @Function
    open fun t2s(text: String?): String? {
        if (text == null) return null
        return try {
            Trans.t2s(false, text)
        } catch (e: Exception) {
            ""
        }
    }

    @Keep
    @Function
    open fun aesX(mode: String?, encrypt: Boolean, input: String?, inBase64: Boolean, key: String?, iv: String?, outBase64: Boolean): String {
        val result = Crypto.aes(mode, encrypt, input, inBase64, key, iv, outBase64)
        //LOG.e("aesX",String.format("mode:%s\nencrypt:%s\ninBase64:%s\noutBase64:%s\nkey:%s\niv:%s\ninput:\n%s\nresult:\n%s", mode, encrypt, inBase64, outBase64, key, iv, input, result));
        return result
    }

    @Keep
    @Function
    open fun rsaX(mode: String?, pub: Boolean, encrypt: Boolean, input: String?, inBase64: Boolean, key: String?, outBase64: Boolean): String {
        val result = Crypto.rsa(pub, encrypt, input, inBase64, key, outBase64)
        //LOG.e("aesX",String.format("mode:%s\npub:%s\nencrypt:%s\ninBase64:%s\noutBase64:%s\nkey:\n%s\ninput:\n%s\nresult:\n%s", mode, pub, encrypt, inBase64, outBase64, key, input, result));
        return result
    }

    @Keep
    @Function
    open fun rsaEncrypt(data: String?, key: String?): String? {
        return rsaEncrypt(data, key, null)
    }

    /**
     * RSA 加密
     *
     * @param data    要加密的数据
     * @param key     密钥，type 为 1 则公钥，type 为 2 则私钥
     * @param options 加密的选项，包含加密配置和类型：{ config: "RSA/ECB/PKCS1Padding", type: 1, long: 1 }
     *                config 加密的配置，默认 RSA/ECB/PKCS1Padding （可选）
     *                type 加密类型，1 公钥加密 私钥解密，2 私钥加密 公钥解密（可选，默认 1）
     *                long 加密方式，1 普通，2 分段（可选，默认 1）
     *                block 分段长度，false 固定117，true 自动（可选，默认 true ）
     * @return 返回加密结果
     */
    @Keep
    @Function
    open fun rsaEncrypt(data: String?, key: String?, options: JSObject?): String? {
        var mLong = 1
        var mType = 1
        var mBlock = true
        var mConfig: String? = null
        if (options != null) {
            val op = JSUtils.toJsonObject(options)
            if (op.has("config")) {
                try {
                    mConfig = op.get("config") as String
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            if (op.has("type")) {
                try {
                    mType = (op.get("type") as Double).toInt()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            if (op.has("long")) {
                try {
                    mLong = (op.get("long") as Double).toInt()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            if (op.has("block")) {
                try {
                    mBlock = op.get("block") as Boolean
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
        return try {
            when (mType) {
                1 -> {
                    if (mConfig != null) {
                        RSAEncrypt.encryptByPublicKey(data, key, mConfig, mLong, mBlock)
                    } else {
                        RSAEncrypt.encryptByPublicKey(data, key, mLong, mBlock)
                    }
                }
                2 -> {
                    if (mConfig != null) {
                        RSAEncrypt.encryptByPrivateKey(data, key, mConfig, mLong, mBlock)
                    } else {
                        RSAEncrypt.encryptByPrivateKey(data, key, mLong, mBlock)
                    }
                }
                else -> ""
            }
        } catch (e: Exception) {
            ""
        }
    }

    @Keep
    @Function
    open fun rsaDecrypt(encryptBase64Data: String?, key: String?): String? {
        return rsaDecrypt(encryptBase64Data, key, null)
    }

    /**
     * RSA 解密
     *
     * @param encryptBase64Data 加密后的 Base64 字符串
     * @param key               密钥，type 为 1 则私钥，type 为 2 则公钥
     * @param options           解密的选项，包含解密配置和类型：{ config: "RSA/ECB/PKCS1Padding", type: 1, long: 1 }
     *                          config 解密的配置，默认 RSA/ECB/PKCS1Padding （可选）
     *                          type 解密类型，1 公钥加密 私钥解密，2 私钥加密 公钥解密（可选，默认 1）
     *                          long 解密方式，1 普通，2 分段（可选，默认 1）
     *                          block 分段长度，false 固定128，true 自动（可选，默认 true ）
     * @return 返回解密结果
     */
    @Keep
    @Function
    open fun rsaDecrypt(encryptBase64Data: String?, key: String?, options: JSObject?): String? {
        var mLong = 1
        var mType = 1
        var mBlock = true
        var mConfig: String? = null
        if (options != null) {
            val op = JSUtils.toJsonObject(options)
            if (op.has("config")) {
                try {
                    mConfig = op.get("config") as String
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            if (op.has("type")) {
                try {
                    mType = (op.get("type") as Double).toInt()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            if (op.has("long")) {
                try {
                    mLong = (op.get("long") as Double).toInt()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            if (op.has("block")) {
                try {
                    mBlock = op.get("block") as Boolean
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
        return try {
            when (mType) {
                1 -> {
                    if (mConfig != null) {
                        RSAEncrypt.decryptByPrivateKey(encryptBase64Data, key, mConfig, mLong, mBlock)
                    } else {
                        RSAEncrypt.decryptByPrivateKey(encryptBase64Data, key, mLong, mBlock)
                    }
                }
                2 -> {
                    if (mConfig != null) {
                        RSAEncrypt.decryptByPublicKey(encryptBase64Data, key, mConfig, mLong, mBlock)
                    } else {
                        RSAEncrypt.decryptByPublicKey(encryptBase64Data, key, mLong, mBlock)
                    }
                }
                else -> ""
            }
        } catch (e: Exception) {
            ""
        }
    }

    private fun req(url: String, options: JSObject): JSObject {
        return try {
            val req = Req.objectFrom(JSUtils.toJsonObject(options).toString())!!
            val res = Connect.to(url, req).execute()
            Connect.success(runtime!!, req, res)
        } catch (e: Exception) {
            Connect.error(runtime!!)
        }
    }

    @Keep
    @Function
    open fun _http(url: String, options: JSObject): JSObject? {
        val complete = options.getJSFunction("complete")
        if (complete == null) return req(url, options)
        val req = Req.objectFrom(JSUtils.toJsonObject(options).toString())!!
        Connect.to(url, req).enqueue(getCallback(complete, req))
        return null
    }

    @Keep
    @Function
    open fun setTimeout(func: JSFunction, delay: Int?) {
        func.hold()
        timer.schedule(object : TimerTask() {
            override fun run() {
                if (!executor.isShutdown) executor.submit(Runnable { func.call() })
            }
        }, delay!!.toLong())
    }

    private fun getCallback(complete: JSFunction, req: Req): Callback {
        return object : Callback {
            override fun onResponse(call: Call, response: Response) {
                executor.submit(Runnable {
                    complete.call(Connect.success(runtime!!, req, response))
                })
            }

            override fun onFailure(call: Call, e: IOException) {
                executor.submit(Runnable {
                    complete.call(Connect.error(runtime!!))
                })
            }
        }
    }

    @Keep
    // 声明用于依赖注入的 QuickJSContext
    @ContextSetter
    open fun setJSContext(runtime: QuickJSContext) {
        this.runtime = runtime
    }
}
