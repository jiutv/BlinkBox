package com.github.catvod.crawler

import android.app.Activity
import android.content.Context
import android.net.Uri
import com.github.catvod.Proxy
import com.github.catvod.net.Net
import com.github.catvod.net.OkHttp
import com.github.catvod.utils.Dialog
import com.github.catvod.utils.Js
import com.github.catvod.utils.Local
import okhttp3.Dns
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.util.HashMap
import java.util.function.Consumer

/**
 * CatVod Spider 兼容基类。
 *
 * 这里只声明标准方法签名，不包含任何站点实现；JAR/JS 中的子类通过同名类覆盖这些方法。
 * 运行在 :spider 独立进程，主进程不直接加载 JAR。
 *
 * 字段布局与 FongMi catvod 的 Spider 对齐：net/local/js 由宿主在 init 前注入，
 * getActivity()/proxyUrl()/close() 保证新版 JAR 不出现 NoSuchMethodError。
 */
open class Spider : AutoCloseable {

    @JvmField
    var siteKey: String? = null

    @JvmField
    var net: Net? = null

    @JvmField
    var local: Local? = null

    @JvmField
    val js: Js = Js()

    private val dialogHelper = Dialog()

    @Throws(Exception::class)
    open fun dialog(options: JSONObject?): JSONObject? = dialog(options, null)

    @Throws(Exception::class)
    open fun dialog(options: JSONObject?, callback: Dialog.Callback?): JSONObject? =
        dialogHelper.show(options, callback)

    fun closeDialog() {
        dialogHelper.close()
    }

    open fun danmakuUrl(id: String?): String = danmakuUrl(siteKey, id)

    /**
     * 实时弹幕连接。默认不支持，JAR 可覆盖返回自己的 AutoCloseable。
     */
    open fun danmaku(id: String?, emit: Consumer<JSONObject>?): AutoCloseable {
        throw UnsupportedOperationException("Spider does not support live danmaku")
    }

    open fun init(context: Context?) {
        mContext = context
    }

    open fun init(context: Context?, extend: String?) {
        init(context)
    }

    open fun initApi(api: SpiderApi?) {}

    open fun homeContent(filter: Boolean): String? = ""

    open fun homeVideoContent(): String? = ""

    open fun categoryContent(
        tid: String?,
        pg: String,
        filter: Boolean,
        extend: HashMap<String, String>?,
    ): String? = ""

    open fun detailContent(ids: List<String>?): String? = ""

    open fun searchContent(key: String?, quick: Boolean): String? = ""

    open fun searchContent(key: String?, quick: Boolean, pg: String?): String? =
        searchContent(key, quick)

    open fun playerContent(
        flag: String?,
        id: String,
        vipFlags: List<String>?,
    ): String? = ""

    open fun manualVideoCheck(): Boolean = false

    open fun isVideoFormat(url: String?): Boolean = false

    open fun liveContent(url: String?): String? = ""

    open fun proxy(params: Map<String, String>?): Array<Any?>? = proxyLocal(params)

    open fun action(action: String): String? = null

    open fun proxyLocal(params: Map<String, String>?): Array<Any?>? = null

    open fun cancelByTag() {}

    open fun destroy() {}

    /** :spider 进程里没有 Activity，返回 null 仅为满足新版 JAR 的方法签名。 */
    open fun getActivity(): Activity? = null

    open fun proxyUrl(): String = proxyUrl(emptyMap())

    open fun proxyUrl(params: Map<String, String>?): String = proxyUrl(params, true)

    open fun proxyUrl(params: Map<String, String>?, localAddress: Boolean): String {
        val builder = Uri.parse(Proxy.getUrl(localAddress)).buildUpon()
        builder.appendQueryParameter("do", "jar")
        builder.appendQueryParameter("siteKey", siteKey.orEmpty())
        params?.forEach { (key, value) ->
            if (key != "do" && key != "siteKey") builder.appendQueryParameter(key, value)
        }
        return builder.build().toString()
    }

    override fun close() {
        runCatching { closeDialog() }
        runCatching { js.close() }
        runCatching { net?.close() }
    }

    companion object {

        @JvmField
        var empty: JSONObject = JSONObject()

        @JvmField
        protected var mContext: Context? = null

        @JvmStatic
        fun safeDns(): Dns = OkHttp.dns()

        @JvmStatic
        fun client(): OkHttpClient = OkHttp.client()

        @JvmStatic
        fun danmakuUrl(siteKey: String?, id: String?): String {
            if (siteKey.isNullOrEmpty() || id.isNullOrEmpty()) {
                throw IllegalArgumentException("Danmaku requires a site key and ID")
            }
            return Uri.Builder()
                .scheme("spider")
                .authority(siteKey)
                .appendPath(id)
                .build()
                .toString()
        }
    }
}
