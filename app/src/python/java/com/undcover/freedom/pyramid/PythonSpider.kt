package com.undcover.freedom.pyramid

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.chaquo.python.PyObject
import com.github.catvod.crawler.Spider
import com.google.android.exoplayer2.util.UriUtil
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.Charset
import java.util.HashMap
import java.util.Objects

open class PythonSpider(name: String, cache: String) : Spider() {
    @JvmField
    var app: PyObject? = null

    @JvmField
    var pySpider: PyObject? = null

    @JvmField
    var loadSuccess: Boolean = false

    private val cachePath: String = cache
    private val name: String = name

    constructor() : this(PythonLoader.getInstance().getCachePath())

    constructor(cache: String) : this("", cache)

    override fun init(context: Context?) {
        app!!.callAttr("init", pySpider)
    }

    override fun init(context: Context?, url: String?) {
        init(context, url, "")
    }

    fun init(context: Context?, url: String?, extend: String?) {
        val pyApp = PythonLoader.getInstance().pyApp
        app = pyApp
        val retValue = pyApp!!.callAttr("downloadPlugin", cachePath, url)
        val uri = Uri.parse(url)
        var extInfo = extend
        if (extInfo == null || extInfo.isEmpty()) extInfo = uri.getQueryParameter("extend")
        if (extInfo == null) extInfo = ""
        val path = retValue.toString()
        Log.i("PyLoader", "echo-init path: $path")
        val file = File(path)
        if (file.exists()) {
            val spider = pyApp.callAttr("loadFromDisk", path)
            pySpider = spider
            try {
                spider.put("siteKey", name)
            } catch (ignored: Exception) {
            }

            val poList: List<PyObject> = pyApp.callAttr("getDependence", spider).asList()
            for (po in poList) {
                val api = po.toString()
                Log.i("PyLoader", "echo-init api: $api")
                var depUrl = PythonLoader.getInstance().getUrlByApi(api)
                if (depUrl.isEmpty()) depUrl = resolveDependenceUrl(url, api)
                if (depUrl.isNotEmpty()) {
                    Log.i("PyLoader", "echo-init depUrl: $depUrl")
                    val tmpPath = pyApp.callAttr("downloadPlugin", cachePath, depUrl).toString()
                    if (!File(tmpPath).exists()) {
                        PyToast.showCancelableToast("${api}加载失败!")
                        return
                    } else {
                        pyApp.callAttr("registerPluginAlias", api, tmpPath)
                        PyLog.d("$api: 加载插件依赖成功！")
                    }
                }
            }
            pyApp.callAttr("init", spider, extInfo)
            loadSuccess = true
            PyLog.d("$name: 下載插件成功！")
        } else {
            PyToast.showCancelableToast("${name}下载插件失败")
        }
    }

    private fun resolveDependenceUrl(baseUrl: String?, api: String?): String {
        if (api == null || api.isEmpty()) return ""
        val dep = if (api.endsWith(".py")) api else "$api.py"
        return UriUtil.resolve(baseUrl, dep)
    }

    fun getName(): String {
        return if (name.isEmpty()) {
            val po = app!!.callAttr("getName", pySpider)
            po.toString()
        } else {
            name
        }
    }

    fun isLoadSuccess(): Boolean {
        return loadSuccess && pySpider != null
    }

    fun map2json(extend: HashMap<String, String>?): JSONObject {
        val jo = JSONObject()
        try {
            if (extend != null) {
                for (key in extend.keys) {
                    jo.put(key, extend[key])
                }
            }
        } catch (e: JSONException) {
            e.printStackTrace()
        }
        return jo
    }

    fun map2json(extend: Map<*, *>?): JSONObject {
        val jo = JSONObject()
        try {
            if (extend != null) {
                for (key in extend.keys) {
                    jo.put(key.toString(), extend[key])
                }
            }
        } catch (e: JSONException) {
            e.printStackTrace()
        }
        return jo
    }

    fun list2json(array: List<String>?): JSONArray {
        val ja = JSONArray()
        if (array != null) {
            for (str in array) {
                ja.put(str)
            }
        }
        return ja
    }

    fun paramLog(vararg obj: Any?): String {
        val sb = StringBuilder()
        sb.append("request params:[")
        for (o in obj) {
            sb.append(o).append("-")
        }
        sb.append("]")
        return sb.toString()
    }

    override fun proxyLocal(params: Map<String, String>?): Array<Any?>? {
        // Log.i("PyLoader","echo-proxyLocal:param"+params.toString());
        val proxyResult = app!!.callAttr("localProxy", pySpider, map2json(params).toString())
        if (proxyResult == null) return null
        val list: List<PyObject?>? = proxyResult.asList()
        if (list == null || list.size < 3) return null
        val base64 = list.size > 4 && list[4]!!.toInt() == 1
        val headerAvailable = list.size > 3 && list[3] != null
        val result = arrayOfNulls<Any>(4)
        result[0] = list[0]!!.toInt()
        result[1] = list[1]!!.toString()
        result[2] = getStream(list[2], base64)
        result[3] = if (headerAvailable) getHeader(list[3]) else null
        // result[3] = null;
        return result
    }

    private fun getHeader(headerObj: PyObject?): Map<String, String>? {
        if (headerObj == null) {
            return null
        }
        // 处理 headerObj
        val headerMap = HashMap<String, String>()
        val map: Map<PyObject, PyObject> = headerObj.asMap()
        for (key in map.keys) {
            headerMap[key.toString()] = Objects.requireNonNull(map[key]).toString()
        }
        return headerMap
    }

    private fun getStream(o: PyObject?, base64: Boolean): ByteArrayInputStream {
        if (o == null) return ByteArrayInputStream(ByteArray(0))
        val typeStr = o.type().toString()
        if (typeStr.contains("bytes")) return ByteArrayInputStream(o.toJava(ByteArray::class.java))
        var content = o.toString()
        if (base64 && content.contains("base64,")) {
            content = content.split("base64,")[1]
        }
        return ByteArrayInputStream(if (base64) decode(content) else content.toByteArray(Charset.defaultCharset()))
    }

    fun replaceLocalUrl(content: String): String {
        return content.replace("http://127.0.0.1:UndCover/proxy", PythonLoader.getInstance().localProxyUrl())
    }

    /**
     * 首页数据内容
     *
     * @param filter 是否开启筛选
     * @return
     */
    override fun homeContent(filter: Boolean): String {
        if (pySpider == null) return "{}"
        PyLog.nw("homeContent-$name", paramLog(filter))
        val po = app!!.callAttr("homeContent", pySpider, filter)
        val rsp = po.toString()
        PyLog.nw("homeContent-$name", rsp)
        return rsp
    }

    /**
     * 首页最近更新数据 如果上面的homeContent中不包含首页最近更新视频的数据 可以使用这个接口返回
     *
     * @return
     */
    override fun homeVideoContent(): String {
        PyLog.nw("homeVideoContent-$name", "")
        val po = app!!.callAttr("homeVideoContent", pySpider)
        val rsp = po.toString()
        PyLog.nw("homeVideoContent-$name", rsp)
        return rsp
    }

    /**
     * 分类数据
     *
     * @param tid
     * @param pg
     * @param filter
     * @param extend
     * @return
     */
    override fun categoryContent(
        tid: String?,
        pg: String?,
        filter: Boolean,
        extend: HashMap<String, String>?
    ): String {
        PyLog.nw("categoryContent-$name", paramLog(tid, pg, filter, map2json(extend).toString()))
        val po = app!!.callAttr("categoryContent", pySpider, tid, pg, filter, map2json(extend).toString())
        val rsp = po.toString()
        PyLog.nw("categoryContent-$name", rsp)
        return rsp
    }

    /**
     * 详情数据
     *
     * @param ids
     * @return
     */
    override fun detailContent(ids: List<String>?): String {
        PyLog.nw("detailContent-$name", paramLog(list2json(ids).toString()))
        val po = app!!.callAttr("detailContent", pySpider, list2json(ids).toString())
        val rsp = po.toString()
        PyLog.nw("detailContent-$name", rsp)
        return rsp
    }

    /**
     * 搜索数据内容
     *
     * @param key
     * @param quick
     * @return
     */
    override fun searchContent(key: String?, quick: Boolean): String {
        PyLog.nw("searchContent-$name", paramLog(key, quick))
        val po = app!!.callAttr("searchContent", pySpider, key, quick)
        val rsp = po.toString()
        PyLog.nw("searchContent-$name", rsp)
        return rsp
    }

    /**
     * 播放信息
     *
     * @param flag
     * @param id
     * @return
     */
    override fun playerContent(flag: String?, id: String?, vipFlags: List<String>?): String {
        PyLog.nw("playerContent-$name", paramLog(flag, id, list2json(vipFlags).toString()))
        val po = app!!.callAttr("playerContent", pySpider, flag, id, list2json(vipFlags).toString())
        val rsp = replaceLocalUrl(po.toString())
        PyLog.nw("playerContent-$name", rsp)
        return rsp
    }

    /**
     * 直播列表数据
     * @return
     */
    override fun liveContent(url: String?): String {
        PyLog.nw("liveContent-$name", "")
        val po = app!!.callAttr("liveContent", pySpider, url)
        val rsp = po.toString()
        PyLog.nw("liveContent-$name", rsp)
        return rsp
    }

    /**
     * webview解析时使用 可自定义判断当前加载的 url 是否是视频
     *
     * @param url
     * @return
     */
    override fun isVideoFormat(url: String?): Boolean {
        return false
    }

    /**
     * 是否手动检测webview中加载的url
     *
     * @return
     */
    override fun manualVideoCheck(): Boolean {
        return false
    }

    override fun destroy() {
        try {
            if (app != null && pySpider != null) app!!.callAttr("destroy", pySpider)
        } catch (ignored: Exception) {
        }
    }

    companion object {
        @JvmStatic
        fun decode(s: String?): ByteArray {
            return decode(s, Base64.DEFAULT or Base64.NO_WRAP)
        }

        @JvmStatic
        fun decode(s: String?, flags: Int): ByteArray {
            return Base64.decode(s, flags)
        }
    }
}
