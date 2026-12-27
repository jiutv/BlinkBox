package com.github.tvbox.osc.api

import android.app.Activity
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.Base64
import com.github.catvod.crawler.JarLoader
import com.github.catvod.crawler.JsLoader
import com.github.catvod.crawler.Spider
import com.github.catvod.crawler.pyLoader
import com.github.catvod.crawler.python.IPyLoader
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.bean.IJKCode
import com.github.tvbox.osc.bean.LiveChannelGroup
import com.github.tvbox.osc.bean.LiveChannelItem
import com.github.tvbox.osc.bean.LiveSettingGroup
import com.github.tvbox.osc.bean.LiveSettingItem
import com.github.tvbox.osc.bean.ParseBean
import com.github.tvbox.osc.bean.ProxyRule
import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.server.ControlManager
import com.github.tvbox.osc.util.AES
import com.github.tvbox.osc.util.AdBlocker
import com.github.tvbox.osc.util.DefaultConfig
import com.github.tvbox.osc.util.FileUtils
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.HistoryHelper
import com.github.tvbox.osc.util.LOG
import com.github.tvbox.osc.util.M3u8
import com.github.tvbox.osc.util.MD5
import com.github.tvbox.osc.util.OkGoHelper
import com.github.tvbox.osc.util.Proxy
import com.github.tvbox.osc.util.RegexUtils
import com.github.tvbox.osc.util.VideoParseRuler
import com.github.tvbox.osc.util.live.TxtSubscribe
import com.google.android.exoplayer2.util.UriUtil
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.orhanobut.hawk.Hawk
import org.json.JSONObject
import java.io.BufferedReader
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.net.URLDecoder
import java.util.ArrayList
import java.util.HashMap
import java.util.HashSet
import java.util.LinkedHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * @author pj567
 * @date :2020/12/18
 * @description:
 */
class ApiConfig private constructor() {
    private val sourceBeanMap: LinkedHashMap<String, SourceBean> = LinkedHashMap()
    private var mHomeSource: SourceBean? = null
    private var mDefaultParse: ParseBean? = null
    private val liveChannelGroupList: MutableList<LiveChannelGroup> = ArrayList()
    private val parseBeanListData: MutableList<ParseBean> = ArrayList()
    private var vipParseFlagsData: List<String> = ArrayList()
    var myHost: MutableMap<String, String>? = null
    val ijkCodes: MutableList<IJKCode> = ArrayList()
    var spider: String? = null
    private var currentPyKey = ""
    private var currentLivePyKey = ""
    private var currentPlaySourceKey = ""
    private var loadedLiveConfigUrl = ""

    @JvmField
    var wallpaper = ""

    var danmaku = ""

    private val emptyHome = SourceBean()
    private val jarLoader = JarLoader()
    private val jsLoader = JsLoader()
    private val pyLoader: IPyLoader = pyLoader()
    private val gson = Gson()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val configLoadExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val jarLoadExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    /** 主 JAR 就绪信号：首页内容与 JAR 并行加载时用来等待 */
    private val mainJarReady = CountDownLatch(1)
    /** 首页就绪后预热站点 spider，避免首次搜索 / 换源时再等 JAR 下载与初始化 */
    private val warmExecutor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "blink-spider-warm").apply { isDaemon = true }
    }
    private val warmGeneration = AtomicInteger(0)
    private val warmRunning = AtomicBoolean(false)
    private val warmedGeneration = AtomicInteger(-1)
    private val danmuSearchExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val userAgent = "okhttp/3.15"
    private var tempKey: String? = null
    private var liveSpider = ""
    private var currentLiveSpider: String? = null
    private var searchSourceBeanListData: MutableList<SourceBean> = ArrayList()
    val liveSettingGroupList: MutableList<LiveSettingGroup> = ArrayList()

    init {
        clearLoader()
        Hawk.put(HawkConfig.LIVE_GROUP_LIST, JsonArray())
        loadDefaultConfig()
    }

    @get:JvmName("getSourceBeanListCompat")
    val sourceBeanList: List<SourceBean>
        get() = ArrayList(sourceBeanMap.values)

    val switchSourceBeanList: List<SourceBean>
        get() = ArrayList(sourceBeanMap.values)

    val channelGroupList: MutableList<LiveChannelGroup>
        get() = liveChannelGroupList

    @get:JvmName("getHomeSourceBeanCompat")
    val homeSourceBean: SourceBean
        get() = mHomeSource ?: emptyHome

    val liveConnectTimeoutSeconds: Int
        get() = (HawkConfig.liveConnectTimeoutLevel() + 1) * 5

    companion object {
        private const val LOAD_JAR_MAX_RETRY = 1
        private const val WARM_MAX_SITES = 5
        private var instance: ApiConfig? = null
        private var jarCache = "true"

        @JvmStatic
        fun get(): ApiConfig {
            if (instance == null) {
                synchronized(ApiConfig::class.java) {
                    if (instance == null) {
                        instance = ApiConfig()
                    }
                }
            }
            return instance!!
        }

        @JvmStatic
        fun FindResult(json: String, configKey: String?): String {
            var result = json
            var content = json
            try {
                if (AES.isJson(content)) return content
                val pattern = RegexUtils.getPattern("[A-Za-z0-9]{8}\\*\\*")
                val matcher = pattern.matcher(content)
                if (matcher.find()) {
                    content = content.substring(content.indexOf(matcher.group()) + 10)
                    content = String(Base64.decode(content, Base64.DEFAULT))
                }
                content = content.trim()
                if (content.startsWith("2423")) {
                    content = content.replace("\\s+".toRegex(), "")
                    val data = content.substring(content.indexOf("2324") + 4, content.length - 26)
                    content = String(AES.toBytes(content)).lowercase()
                    val key = AES.rightPadding(content.substring(content.indexOf("\$#") + 2, content.indexOf("#\$")), "0", 16)
                    val iv = AES.rightPadding(content.substring(content.length - 13), "0", 16)
                    result = AES.CBC(data, key, iv) ?: ""
                } else if (configKey != null && !AES.isJson(content)) {
                    result = AES.ECB(content, configKey) ?: ""
                } else {
                    result = content
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            return result
        }

        private fun getImgJar(body: String): ByteArray {
            var content = body
            val pattern = RegexUtils.getPattern("[A-Za-z0-9]{8}\\*\\*")
            val matcher = pattern.matcher(content)
            if (matcher.find()) {
                content = content.substring(content.indexOf(matcher.group()) + 10)
                return Base64.decode(content, Base64.DEFAULT)
            }
            return "".toByteArray()
        }

        @JvmStatic
        fun getLiveGroupIndexKey(): String {
            val liveApiUrl: String = Hawk.get(HawkConfig.LIVE_API_URL, "")
            if (liveApiUrl.isEmpty()) {
                return HawkConfig.LIVE_GROUP_INDEX
            }
            return HawkConfig.LIVE_GROUP_INDEX + "_" + liveApiUrl
        }

        @JvmStatic
        fun getLiveGroupIndex(): Int {
            return Hawk.get(getLiveGroupIndexKey(), 0)
        }

        @JvmStatic
        fun setLiveGroupIndex(index: Int) {
            Hawk.put(getLiveGroupIndexKey(), index)
        }
    }

    private fun configUrl(apiUrl: String): String {
        tempKey = null
        var configUrl = ""
        val pk = ";pk;"
        val url = apiUrl.replace("file://", "clan://localhost/")
        if (url.contains(pk)) {
            val a = url.split(pk)
            tempKey = a[1]
            configUrl = if (url.startsWith("clan")) {
                clanToAddress(a[0])
            } else if (url.startsWith("http")) {
                a[0]
            } else {
                "http://" + a[0]
            }
        } else if (url.startsWith("clan")) {
            configUrl = clanToAddress(url)
        } else if (!url.startsWith("http")) {
            configUrl = "http://" + url
        } else {
            configUrl = url
        }
        return configUrl
    }

    /** 配置缓存有效期：12 小时内直接使用本地缓存，避免每次冷启动都等配置请求落地 */
    private val configCacheTtlMs = 12 * 60 * 60 * 1000L

    /** 当前配置是否有可立即使用的本地缓存（仅远端配置，本地/订阅文件仍走实时读取） */
    fun hasUsableCachedConfig(): Boolean {
        val apiUrl: String = Hawk.get(HawkConfig.API_URL, "")
        if (!apiUrl.startsWith("http")) return false
        val cache = File(App.getInstance().filesDir.absolutePath + "/" + MD5.encode(apiUrl))
        return cache.exists() && System.currentTimeMillis() - cache.lastModified() < configCacheTtlMs
    }

    fun loadConfig(useCache: Boolean, callback: LoadConfigCallback, activity: Activity?) {
        val apiUrl: String = Hawk.get(HawkConfig.API_URL, "")
        if (apiUrl.isEmpty()) {
            callback.error("-1")
            return
        }
        // 读取缓存 + 解析配置都是重活（大 JSON / 内置直播源初始化），统一放到后台线程，避免卡首页
        configLoadExecutor.execute { loadConfigInternal(apiUrl, useCache, callback) }
    }

    private fun loadConfigInternal(apiUrl: String, useCache: Boolean, callback: LoadConfigCallback) {
        val cache = File(App.getInstance().filesDir.absolutePath + "/" + MD5.encode(apiUrl))
        if (useCache && cache.exists()) {
            try {
                val json = readConfigFile(cache)
                if (switchApiCollectionIfNeeded(apiUrl, json)) {
                    loadConfigInternal(apiUrl, false, callback)
                    return
                }
                clearApiLinesIfUnmatched(apiUrl)
                parseJson(apiUrl, json)
                callback.success()
                return
            } catch (th: Throwable) {
                th.printStackTrace()
            }
        }
        val configUrl = configUrl(apiUrl)
        val configKey = tempKey
        fetchConfigAsync(apiUrl, configUrl, configKey, object : ConfigFetchCallback {
            override fun success(json: String) {
                try {
                    if (switchApiCollectionIfNeeded(apiUrl, json)) {
                        FileUtils.saveCache(cache, json)
                        loadConfigInternal(apiUrl, false, callback)
                        return
                    }
                    clearApiLinesIfUnmatched(apiUrl)
                    parseJson(apiUrl, json)
                    FileUtils.saveCache(cache, json)
                    callback.success()
                } catch (th: Throwable) {
                    th.printStackTrace()
                    callback.error("配置解析失败")
                }
            }

            override fun error(error: String) {
                if (cache.exists()) {
                    try {
                        val json = readConfigFile(cache)
                        if (switchApiCollectionIfNeeded(apiUrl, json)) {
                            loadConfigInternal(apiUrl, false, callback)
                            return
                        }
                        clearApiLinesIfUnmatched(apiUrl)
                        parseJson(apiUrl, json)
                        callback.success()
                        return
                    } catch (th: Throwable) {
                        th.printStackTrace()
                    }
                }
                callback.error("拉取配置失败\n" + error)
            }
        })
    }

    fun loadLiveConfig(useCache: Boolean, callback: LoadConfigCallback) {
        var apiUrl: String = Hawk.get(HawkConfig.LIVE_API_URL, "")
        if (apiUrl.isEmpty()) {
            apiUrl = Hawk.get(HawkConfig.API_URL, "")
        }
        if (apiUrl.isEmpty()) {
            callback.error("-1")
            return
        }
        val liveApiUrl = apiUrl
        LOG.i("echo-load live config " + liveApiUrl)
        configLoadExecutor.execute { loadLiveConfigInternal(liveApiUrl, useCache, callback) }
    }

    private fun loadLiveConfigInternal(liveApiUrl: String, useCache: Boolean, callback: LoadConfigCallback) {
        val liveApiConfigUrl = configUrl(liveApiUrl)
        val liveConfigKey = tempKey
        val live_cache = File(App.getInstance().filesDir.absolutePath + "/" + MD5.encode(liveApiUrl))
        if (useCache && live_cache.exists()) {
            try {
                parseLiveConfigContent(liveApiUrl, live_cache)
                if (hasLiveConfigResult()) {
                    loadedLiveConfigUrl = liveApiUrl
                    callback.success()
                    return
                }
            } catch (th: Throwable) {
                th.printStackTrace()
            }
        }
        fetchConfigAsync(liveApiUrl, liveApiConfigUrl, liveConfigKey, object : ConfigFetchCallback {
            override fun success(json: String) {
                try {
                    parseLiveConfigContent(liveApiUrl, json)
                    if (!hasLiveConfigResult()) {
                        callback.error("直播配置解析失败")
                        return
                    }
                    loadedLiveConfigUrl = liveApiUrl
                    FileUtils.saveCache(live_cache, json)
                    callback.success()
                } catch (th: Throwable) {
                    th.printStackTrace()
                    callback.error("直播配置解析失败")
                }
            }

            override fun error(error: String) {
                if (live_cache.exists()) {
                    try {
                        parseLiveConfigContent(liveApiUrl, live_cache)
                        if (hasLiveConfigResult()) {
                            loadedLiveConfigUrl = liveApiUrl
                            callback.success()
                            return
                        }
                    } catch (th: Throwable) {
                        th.printStackTrace()
                    }
                }
                callback.error("直播配置拉取失败")
            }
        })
    }

    private fun hasLiveConfigResult(): Boolean {
        return liveChannelGroupList.isNotEmpty()
    }

    fun shouldReloadLiveConfig(): Boolean {
        var apiUrl: String = Hawk.get(HawkConfig.LIVE_API_URL, "")
        if (apiUrl.isEmpty()) apiUrl = Hawk.get(HawkConfig.API_URL, "")
        return liveChannelGroupList.isEmpty() || apiUrl != loadedLiveConfigUrl
    }

    fun loadJar(useCache: Boolean, spider: String, callback: LoadConfigCallback) {
        // JAR 的缓存 MD5 校验 / 下载 / DexClassLoader 初始化都很重，统一放到后台线程，别卡住首页
        jarLoadExecutor.execute {
            loadJar(useCache, spider, object : LoadConfigCallback {
                override fun success() {
                    mainJarReady.countDown()
                    callback.success()
                }

                override fun notice(msg: String) {
                    callback.notice(msg)
                }

                override fun error(msg: String) {
                    mainJarReady.countDown()
                    callback.error(msg)
                }
            }, 0)
        }
    }

    /**
     * 等待主 JAR 就绪：首页内容与 JAR 并行加载时，spider 调用先等它就绪再发起，避免拿到空 Spider。
     * 未配置 JAR 时直接返回。
     */
    fun awaitMainJar(timeoutMs: Long) {
        if (spider.isNullOrEmpty()) return
        try {
            mainJarReady.await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (ignored: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    private interface JarLoadCallback {
        fun complete(success: Boolean)
    }

    private interface JarDownloadCallback {
        fun complete(file: File?, error: String?)
    }

    private interface ConfigFetchCallback {
        fun success(body: String)

        fun error(error: String)
    }

    private fun fetchConfigAsync(apiUrl: String, requestUrl: String, configKey: String?, callback: ConfigFetchCallback) {
        configLoadExecutor.execute {
            var result = ""
            var error = ""
            var response: okhttp3.Response? = null
            try {
                val request = okhttp3.Request.Builder()
                    .url(requestUrl)
                    .header("User-Agent", userAgent)
                    .build()
                val client = OkGoHelper.getDefaultClient() ?: com.github.catvod.net.OkHttp.client()
                val resp = client.newCall(request).execute()
                response = resp
                val body = resp.body()
                if (!resp.isSuccessful) {
                    error = "HTTP " + resp.code()
                } else if (body == null) {
                    error = "empty body"
                } else {
                    result = FindResult(body.string(), configKey)
                    if (apiUrl.startsWith("clan")) {
                        result = clanContentFix(clanToAddress(apiUrl), result)
                    }
                    result = fixContentPath(apiUrl, result)
                }
            } catch (th: Throwable) {
                error = th.message ?: ""
                if (TextUtils.isEmpty(error)) error = th.toString()
            } finally {
                val resp = response
                if (resp != null) closeQuietly(resp.body())
            }
            val finalResult = result
            val finalError = error
            // 回调在配置线程触发：调用方（首页 / 直播）都会自行切回主线程，解析也继续留在后台
            if (TextUtils.isEmpty(finalError)) {
                callback.success(finalResult)
            } else {
                callback.error(finalError)
            }
        }
    }

    private fun loadJarAsync(file: File?, callback: JarLoadCallback) {
        jarLoadExecutor.execute {
            var success = false
            try {
                success = file != null && file.exists() && jarLoader.load(file.absolutePath)
            } catch (th: Throwable) {
                LOG.e("echo---jar Loader threw exception: " + th.message)
            }
            val result = success
            mainHandler.post {
                callback.complete(result)
            }
        }
    }

    private fun downloadJarAsync(url: String, isJarInImg: Boolean, cache: File, callback: JarDownloadCallback) {
        jarLoadExecutor.execute {
            var result: File? = null
            var error: String? = ""
            var response: okhttp3.Response? = null
            var inputStream: InputStream? = null
            var outputStream: FileOutputStream? = null
            val temp = File(cache.absolutePath + ".tmp")
            try {
                val cacheDir = cache.parentFile
                if (cacheDir != null && !cacheDir.exists()) cacheDir.mkdirs()
                if (temp.exists()) temp.delete()
                val request = okhttp3.Request.Builder()
                    .url(url)
                    .header("User-Agent", userAgent)
                    .build()
                val client = OkGoHelper.getDefaultClient() ?: com.github.catvod.net.OkHttp.client()
                val resp = client.newCall(request).execute()
                response = resp
                val body = resp.body()
                if (!resp.isSuccessful) {
                    error = "HTTP " + resp.code()
                } else if (body == null) {
                    error = "empty body"
                } else if (isJarInImg) {
                    val respData = body.string()
                    LOG.i("echo---jar Response: " + respData)
                    val imgJar = getImgJar(respData)
                    if (imgJar.isEmpty()) {
                        error = "empty img jar"
                    } else {
                        outputStream = FileOutputStream(temp)
                        outputStream!!.write(imgJar)
                        outputStream!!.flush()
                        closeQuietly(outputStream)
                        outputStream = null
                        result = replaceCache(temp, cache)
                    }
                } else {
                    inputStream = body.byteStream()
                    outputStream = FileOutputStream(temp)
                    val buffer = ByteArray(16384)
                    while (true) {
                        val bytesRead = inputStream!!.read(buffer)
                        if (bytesRead == -1) break
                        outputStream!!.write(buffer, 0, bytesRead)
                    }
                    outputStream!!.flush()
                    closeQuietly(outputStream)
                    outputStream = null
                    result = replaceCache(temp, cache)
                }
            } catch (th: Throwable) {
                error = th.message
            } finally {
                closeQuietly(inputStream)
                closeQuietly(outputStream)
                val resp = response
                if (resp != null) closeQuietly(resp.body())
                if (result == null && temp.exists()) temp.delete()
            }
            val finalResult = result
            val finalError = error
            mainHandler.post {
                callback.complete(finalResult, finalError)
            }
        }
    }

    private fun replaceCache(temp: File, cache: File): File {
        if (cache.exists() && !cache.delete()) {
            LOG.i("echo---delete old jar cache failed:" + cache.absolutePath)
        }
        if (!temp.renameTo(cache)) {
            FileUtils.copyFile(temp, cache)
            temp.delete()
        }
        return cache
    }

    private fun closeQuietly(closeable: Closeable?) {
        try {
            closeable?.close()
        } catch (ignored: Throwable) {
        }
    }

    private fun loadJar(useCache: Boolean, spider: String, callback: LoadConfigCallback, retryCount: Int) {
        val urls = spider.split(";md5;")
        var jarUrl = urls[0]
        val md5 = if (urls.size > 1) urls[1].trim() else ""
        val cache = File(App.getInstance().filesDir.absolutePath + "/csp/" + MD5.string2MD5(jarUrl) + ".jar")

        // 配置里带 md5 时始终校验缓存：缓存优先启动也要能发现远端 jar 被替换
        val cacheValid = when {
            md5.isNotEmpty() -> cache.exists() && MD5.getFileMd5(cache).equals(md5, ignoreCase = true)
            useCache -> cache.exists()
            jarCache.toBoolean() -> cache.exists() && !FileUtils.isWeekAgo(cache)
            else -> false
        }
        if (cacheValid) {
            LOG.i("echo-load jar cache:$jarUrl")
            loadJarAsync(cache, object : JarLoadCallback {
                override fun complete(success: Boolean) {
                    if (success) {
                        callback.success()
                    } else if (retryCount < LOAD_JAR_MAX_RETRY) {
                        // 缓存损坏 / md5 不匹配时清掉缓存重新下载，而不是直接放弃
                        if (cache.exists()) cache.delete()
                        loadJar(false, spider, callback, retryCount + 1)
                    } else {
                        callback.error(if (md5.isNotEmpty()) "md5缓存失效" else "JAR加载失败")
                    }
                }
            })
            return
        }

        val isJarInImg = jarUrl.startsWith("img+")
        jarUrl = jarUrl.replace("img+", "")
        LOG.i("echo-load jar start:$jarUrl")
        val requestUrl = jarUrl
        downloadJarAsync(requestUrl, isJarInImg, cache, object : JarDownloadCallback {
            private fun retryLoad(reason: String): Boolean {
                if (retryCount >= LOAD_JAR_MAX_RETRY) return false
                if (cache.exists() && !cache.delete()) {
                    LOG.i("echo---delete bad jar cache failed:" + cache.absolutePath)
                }
                LOG.i("echo---retry load jar reason:" + reason + " url:" + requestUrl + " retry:" + (retryCount + 1))
                loadJar(false, spider, callback, retryCount + 1)
                return true
            }

            override fun complete(file: File?, error: String?) {
                if (file != null && file.exists()) {
                    loadJarAsync(file, object : JarLoadCallback {
                        override fun complete(success: Boolean) {
                            if (success) {
                                LOG.i("echo---load-jar-success")
                                callback.success()
                            } else {
                                LOG.e("echo---jar Loader returned false")
                                if (retryLoad("loader_false")) return
                                callback.error("JAR加载失败")
                            }
                        }
                    })
                    return
                }
                if (!TextUtils.isEmpty(error)) {
                    LOG.i("echo---jar Request failed: " + error)
                }
                if (cache.exists()) {
                    loadJarAsync(cache, object : JarLoadCallback {
                        override fun complete(success: Boolean) {
                            if (success) {
                                callback.success()
                            } else {
                                if (retryLoad("request_error")) return
                                callback.error("网络错误")
                            }
                        }
                    })
                    return
                }
                if (retryLoad("request_error")) return
                callback.error("网络错误")
            }
        })
    }

    private fun parseJson(apiUrl: String, f: File) {
        parseJson(apiUrl, readConfigFile(f))
    }

    private fun readConfigFile(f: File): String {
        val bReader = BufferedReader(InputStreamReader(FileInputStream(f), "UTF-8"))
        val sb = StringBuilder()
        var s: String?
        while (bReader.readLine().also { s = it } != null) {
            sb.append(s).append("\n")
        }
        bReader.close()
        return sb.toString()
    }

    private fun switchApiCollectionIfNeeded(apiUrl: String, jsonStr: String): Boolean {
        val apiLines = parseApiCollection(jsonStr)
        if (apiLines.isEmpty()) {
            return false
        }
        val firstApi = HistoryHelper.getApiLineUrl(apiLines[0])
        if (TextUtils.isEmpty(firstApi) || firstApi == apiUrl) {
            return false
        }
        Hawk.put(HawkConfig.API_LINE_LIST, apiLines)
        Hawk.put(HawkConfig.API_LINE_SOURCE, apiUrl)
        Hawk.put(HawkConfig.API_URL, firstApi)
        HistoryHelper.setApiHistory(apiUrl)
        val liveApiUrl: String = Hawk.get(HawkConfig.LIVE_API_URL, "")
        if (TextUtils.isEmpty(liveApiUrl) || liveApiUrl == apiUrl) {
            Hawk.put(HawkConfig.LIVE_API_URL, firstApi)
            HistoryHelper.setLiveApiHistory(firstApi)
        }
        return true
    }

    private fun parseApiCollection(jsonStr: String): ArrayList<String> {
        val apiLines = ArrayList<String>()
        try {
            val json = trimJsonObject(jsonStr)
            if (TextUtils.isEmpty(json)) {
                return apiLines
            }
            val infoJson: JsonObject? = gson.fromJson(json, JsonObject::class.java)
            if (infoJson == null || infoJson.has("sites") || !infoJson.has("urls") || !infoJson.get("urls").isJsonArray) {
                return apiLines
            }
            val urls = infoJson.get("urls").asJsonArray
            for (element in urls) {
                var name = ""
                var url = ""
                if (element.isJsonObject) {
                    val item = element.asJsonObject
                    name = DefaultConfig.safeJsonString(item, "name", "")
                    url = DefaultConfig.safeJsonString(item, "url", "")
                    if (TextUtils.isEmpty(url)) {
                        url = DefaultConfig.safeJsonString(item, "api", "")
                    }
                } else if (element.isJsonPrimitive) {
                    url = element.asString
                }
                if (!TextUtils.isEmpty(url)) {
                    apiLines.add(HistoryHelper.buildApiLine(name, url))
                }
            }
        } catch (ignored: Throwable) {
        }
        return apiLines
    }

    private fun trimJsonObject(content: String?): String {
        if (content == null) {
            return ""
        }
        val trimContent = content.trim()
        val start = trimContent.indexOf("{")
        val end = trimContent.lastIndexOf("}")
        if (start >= 0 && end > start) {
            return trimContent.substring(start, end + 1)
        }
        return trimContent
    }

    private fun resetConfigData() {
        warmGeneration.incrementAndGet()
        clearSpiderCache()
        currentPlaySourceKey = ""
        sourceBeanMap.clear()
        liveChannelGroupList.clear()
        parseBeanListData.clear()
        searchSourceBeanListData = ArrayList()
        Hawk.put(HawkConfig.LIVE_GROUP_LIST, JsonArray())
    }

    private fun clearApiLinesIfUnmatched(apiUrl: String) {
        val apiLines: ArrayList<String> = Hawk.get(HawkConfig.API_LINE_LIST, ArrayList<String>())
        if (apiLines.isEmpty()) {
            return
        }
        for (apiLine in apiLines) {
            if (apiUrl == HistoryHelper.getApiLineUrl(apiLine)) {
                return
            }
        }
        HistoryHelper.clearApiLineList()
    }

    private fun parseJson(apiUrl: String, jsonStr: String) {
        resetConfigData()
        val infoJson: JsonObject = gson.fromJson(jsonStr, JsonObject::class.java)
        // spider
        spider = DefaultConfig.safeJsonString(infoJson, "spider", "")
        // 站点 jar 与主 spider 是同一个文件时不再单独下发，避免同一个 JAR 被下载 / 初始化两次
        val mainJarUrl = spider?.split(";md5;")?.firstOrNull()?.trim().orEmpty()
        val mainJarMd5 = spider?.split(";md5;")?.getOrNull(1)?.trim().orEmpty()
        jarCache = DefaultConfig.safeJsonString(infoJson, "jarCache", "true")
        danmaku = DefaultConfig.safeJsonString(infoJson, "danmaku", "")
        // wallpaper
        wallpaper = DefaultConfig.safeJsonString(infoJson, "wallpaper", "")
        // 远端站点源
        var firstSite: SourceBean? = null
        for (opt in infoJson.get("sites").asJsonArray) {
            val obj = opt as JsonObject
            if (!obj.has("key") || !obj.has("type") || !obj.has("api")) {
                LOG.i("echo-skip incomplete site config: " + obj)
                continue
            }
            val sb = SourceBean()
            val siteKey = obj.get("key").asString.trim()
            sb.key = siteKey
            sb.name = if (obj.has("name")) obj.get("name").asString.trim() else siteKey
            sb.type = obj.get("type").asInt
            sb.api = obj.get("api").asString.trim()
            sb.searchable = DefaultConfig.safeJsonInt(obj, "searchable", 1)
            sb.quickSearch = DefaultConfig.safeJsonInt(obj, "quickSearch", 1)
            sb.changeable = DefaultConfig.safeJsonInt(obj, "changeable", 1)
            if (siteKey.startsWith("py_")) {
                sb.filterable = 1
            } else {
                sb.filterable = DefaultConfig.safeJsonInt(obj, "filterable", 1)
            }
            sb.playerUrl = DefaultConfig.safeJsonString(obj, "playUrl", "")
            sb.ext = DefaultConfig.safeJsonString(obj, "ext", "")
            sb.jar = DefaultConfig.safeJsonString(obj, "jar", "")
            val siteJarMd5 = sb.jar.split(";md5;").getOrNull(1)?.trim().orEmpty()
            if (sb.jar.isNotEmpty() && mainJarUrl.isNotEmpty() &&
                sb.jar.split(";md5;").firstOrNull()?.trim() == mainJarUrl &&
                (siteJarMd5.isEmpty() || siteJarMd5 == mainJarMd5)) {
                // 主 spider 已经加载过这个 JAR，站点直接用主 loader（md5 不一致说明是更新的包，不能复用）
                sb.jar = ""
            }
            sb.playerType = DefaultConfig.safeJsonInt(obj, "playerType", -1)
            sb.categories = DefaultConfig.safeJsonStringList(obj, "categories")
            sb.timeout = DefaultConfig.safeJsonInt(obj, "timeout", 0)
            sb.clickSelector = DefaultConfig.safeJsonString(obj, "click", "")
            sb.style = DefaultConfig.safeJsonString(obj, "style", "")
            if (firstSite == null) firstSite = sb
            sourceBeanMap[siteKey] = sb
        }
        if (sourceBeanMap.isNotEmpty()) {
            val home: String = Hawk.get(HawkConfig.HOME_API, "")
            val sh = getSource(home)
            if (sh == null) {
                setSourceBean(firstSite!!)
            } else {
                setSourceBean(sh)
            }
        }
        // 需要使用vip解析的flag
        vipParseFlagsData = DefaultConfig.safeJsonStringList(infoJson, "flags")
        // 解析地址
        parseBeanListData.clear()
        if (infoJson.has("parses")) {
            val parses = infoJson.get("parses").asJsonArray
            for (opt in parses) {
                val obj = opt as JsonObject
                val pb = ParseBean()
                pb.name = obj.get("name").asString.trim()
                pb.url = obj.get("url").asString.trim()
                pb.ext = if (obj.has("ext")) obj.get("ext").asJsonObject.toString() else ""
                pb.type = DefaultConfig.safeJsonInt(obj, "type", 0)
                parseBeanListData.add(pb)
            }
            if (parseBeanListData.isNotEmpty()) addSuperParse()
        }
        // 获取默认解析
        if (parseBeanListData.isNotEmpty()) {
            val defaultParse: String = Hawk.get(HawkConfig.DEFAULT_PARSE, "")
            if (!TextUtils.isEmpty(defaultParse)) {
                for (pb in parseBeanListData) {
                    if (pb.name == defaultParse) {
                        setDefaultParse(pb)
                    }
                }
            }
            if (mDefaultParse == null) {
                setDefaultParse(parseBeanListData[0])
            }
        }

        // 直播源
        val live_api_url: String = Hawk.get(HawkConfig.LIVE_API_URL, "")
        if (live_api_url.isEmpty() || apiUrl == live_api_url) {
            LOG.i("echo-load-config_live")
            initLiveSettings()
            if (infoJson.has("lives")) {
                val lives_groups = infoJson.get("lives").asJsonArray
                var live_group_index = getLiveGroupIndex()
                if (live_group_index > lives_groups.size() - 1) live_group_index = 0
                Hawk.put(HawkConfig.LIVE_GROUP_LIST, lives_groups)
                // 加载多源配置
                try {
                    val liveSettingItemList = ArrayList<LiveSettingItem>()
                    for (i in 0 until lives_groups.size()) {
                        val jsonObject = lives_groups.get(i).asJsonObject
                        val name = if (jsonObject.has("name")) jsonObject.get("name").asString else "线路" + (i + 1)
                        val liveSettingItem = LiveSettingItem()
                        liveSettingItem.itemIndex = i
                        liveSettingItem.itemName = name
                        liveSettingItemList.add(liveSettingItem)
                    }
                    liveSettingGroupList[5].liveSettingItems = liveSettingItemList
                } catch (e: Exception) {
                    // 捕获任何可能发生的异常
                    e.printStackTrace()
                }

                val livesOBJ = lives_groups.get(live_group_index).asJsonObject
                loadLiveApi(livesOBJ)
            }
        }

        val hosts = HashMap<String, String>()
        if (infoJson.has("hosts")) {
            val hostsArray = infoJson.getAsJsonArray("hosts")
            for (i in 0 until hostsArray.size()) {
                val entry = hostsArray.get(i).asString
                val parts = entry.split("=", limit = 2) // 只分割一次，防止 value 里有 =
                if (parts.size == 2) {
                    hosts[parts[0]] = parts[1]
                }
            }
        }
        myHost = hosts

        loadProxyRules(infoJson)

        // video parse rule for host
        if (infoJson.has("rules")) {
            VideoParseRuler.clearRule()
            for (oneHostRule in infoJson.getAsJsonArray("rules")) {
                val obj = oneHostRule as JsonObject
                // 嗅探过滤规则
                if (obj.has("host")) {
                    val host = obj.get("host").asString
                    if (obj.has("rule")) {
                        val ruleJsonArr = obj.getAsJsonArray("rule")
                        val rule = ArrayList<String>()
                        for (one in ruleJsonArr) {
                            val oneRule = one.asString
                            rule.add(oneRule)
                        }
                        if (rule.size > 0) {
                            VideoParseRuler.addHostRule(host, rule)
                        }
                    }
                    if (obj.has("filter")) {
                        val filterJsonArr = obj.getAsJsonArray("filter")
                        val filter = ArrayList<String>()
                        for (one in filterJsonArr) {
                            val oneFilter = one.asString
                            filter.add(oneFilter)
                        }
                        if (filter.size > 0) {
                            VideoParseRuler.addHostFilter(host, filter)
                        }
                    }
                }
                // 广告过滤规则
                if (obj.has("hosts") && obj.has("regex")) {
                    val rule = ArrayList<String>()
                    val ads = ArrayList<String>()
                    val regexArray = obj.getAsJsonArray("regex")
                    for (one in regexArray) {
                        val regex = one.asString
                        if (M3u8.isAd(regex)) ads.add(regex) else rule.add(regex)
                    }
                    val array = obj.getAsJsonArray("hosts")
                    for (one in array) {
                        val host = one.asString
                        VideoParseRuler.addHostRule(host, rule)
                        VideoParseRuler.addHostRegex(host, ads)
                    }
                }
                // 嗅探脚本规则 如 click
                if (obj.has("hosts") && obj.has("script")) {
                    val scripts = ArrayList<String>()
                    val scriptArray = obj.getAsJsonArray("script")
                    for (one in scriptArray) {
                        val script = one.asString
                        scripts.add(script)
                    }
                    val array = obj.getAsJsonArray("hosts")
                    for (one in array) {
                        val host = one.asString
                        VideoParseRuler.addHostScript(host, scripts)
                    }
                }
            }
        }

        if (infoJson.has("doh")) {
            val doh_json = infoJson.getAsJsonArray("doh").toString()
            val oldDoh: String = Hawk.get(HawkConfig.DOH_JSON, "")
            if (oldDoh != doh_json) {
                Hawk.put(HawkConfig.DOH_URL, 0)
                Hawk.put(HawkConfig.DOH_JSON, doh_json)
            }
        } else {
            Hawk.put(HawkConfig.DOH_JSON, "")
        }
        OkGoHelper.setDnsList()
        LOG.i("echo-api-config-----------load")
        // 追加的广告拦截
        if (infoJson.has("ads")) {
            for (host in infoJson.getAsJsonArray("ads")) {
                if (!AdBlocker.hasHost(host.asString)) {
                    AdBlocker.addAdHost(host.asString)
                }
            }
        }
    }

    private fun loadDefaultConfig() {
        val defaultIJKADS = "{\"ijk\":[{\"options\":[{\"name\":\"opensles\",\"category\":4,\"value\":\"0\"},{\"name\":\"framedrop\",\"category\":4,\"value\":\"1\"},{\"name\":\"soundtouch\",\"category\":4,\"value\":\"1\"},{\"name\":\"start-on-prepared\",\"category\":4,\"value\":\"1\"},{\"name\":\"http-detect-rangeupport\",\"category\":1,\"value\":\"0\"},{\"name\":\"fflags\",\"category\":1,\"value\":\"fastseek\"},{\"name\":\"skip_loop_filter\",\"category\":2,\"value\":\"48\"},{\"name\":\"reconnect\",\"category\":4,\"value\":\"1\"},{\"name\":\"enable-accurate-seek\",\"category\":4,\"value\":\"0\"},{\"name\":\"mediacodec\",\"category\":4,\"value\":\"0\"},{\"name\":\"mediacodec-all-videos\",\"category\":4,\"value\":\"0\"},{\"name\":\"mediacodec-auto-rotate\",\"category\":4,\"value\":\"0\"},{\"name\":\"mediacodec-handle-resolution-change\",\"category\":4,\"value\":\"0\"},{\"name\":\"mediacodec-hevc\",\"category\":4,\"value\":\"0\"},{\"name\":\"max-buffer-size\",\"category\":4,\"value\":\"15728640\"}],\"group\":\"软解码\"},{\"options\":[{\"name\":\"opensles\",\"category\":4,\"value\":\"0\"},{\"name\":\"framedrop\",\"category\":4,\"value\":\"1\"},{\"name\":\"soundtouch\",\"category\":4,\"value\":\"1\"},{\"name\":\"start-on-prepared\",\"category\":4,\"value\":\"1\"},{\"name\":\"http-detect-rangeupport\",\"category\":1,\"value\":\"0\"},{\"name\":\"fflags\",\"category\":1,\"value\":\"fastseek\"},{\"name\":\"skip_loop_filter\",\"category\":2,\"value\":\"48\"},{\"name\":\"reconnect\",\"category\":4,\"value\":\"1\"},{\"name\":\"enable-accurate-seek\",\"category\":4,\"value\":\"0\"},{\"name\":\"mediacodec\",\"category\":4,\"value\":\"1\"},{\"name\":\"mediacodec-all-videos\",\"category\":4,\"value\":\"1\"},{\"name\":\"mediacodec-auto-rotate\",\"category\":4,\"value\":\"1\"},{\"name\":\"mediacodec-handle-resolution-change\",\"category\":4,\"value\":\"1\"},{\"name\":\"mediacodec-hevc\",\"category\":4,\"value\":\"1\"},{\"name\":\"max-buffer-size\",\"category\":4,\"value\":\"15728640\"}],\"group\":\"硬解码\"}],\"ads\":[\"mimg.0c1q0l.cn\",\"www.googletagmanager.com\",\"www.google-analytics.com\",\"mc.usihnbcq.cn\",\"mg.g1mm3d.cn\",\"mscs.svaeuzh.cn\",\"cnzz.hhttm.top\",\"tp.vinuxhome.com\",\"cnzz.mmstat.com\",\"www.baihuillq.com\",\"s23.cnzz.com\",\"z3.cnzz.com\",\"c.cnzz.com\",\"stj.v1vo.top\",\"z12.cnzz.com\",\"img.mosflower.cn\",\"tips.gamevvip.com\",\"ehwe.yhdtns.com\",\"xdn.cqqc3.com\",\"www.jixunkyy.cn\",\"sp.chemacid.cn\",\"hm.baidu.com\",\"s9.cnzz.com\",\"z6.cnzz.com\",\"um.cavuc.com\",\"mav.mavuz.com\",\"wofwk.aoidf3.com\",\"z5.cnzz.com\",\"xc.hubeijieshikj.cn\",\"tj.tianwenhu.com\",\"xg.gars57.cn\",\"k.jinxiuzhilv.com\",\"cdn.bootcss.com\",\"ppl.xunzhuo123.com\",\"xomk.jiangjunmh.top\",\"img.xunzhuo123.com\",\"z1.cnzz.com\",\"s13.cnzz.com\",\"xg.huataisangao.cn\",\"z7.cnzz.com\",\"xg.huataisangao.cn\",\"z2.cnzz.com\",\"s96.cnzz.com\",\"q11.cnzz.com\",\"thy.dacedsfa.cn\",\"xg.whsbpw.cn\",\"s19.cnzz.com\",\"z8.cnzz.com\",\"s4.cnzz.com\",\"f5w.as12df.top\",\"ae01.alicdn.com\",\"www.92424.cn\",\"k.wudejia.com\",\"vivovip.mmszxc.top\",\"qiu.xixiqiu.com\",\"cdnjs.hnfenxun.com\",\"cms.qdwght.com\"]}"
        val defaultJson: JsonObject = gson.fromJson(defaultIJKADS, JsonObject::class.java)
        // 广告地址
        if (AdBlocker.isEmpty()) {
            // 默认广告拦截
            for (host in defaultJson.getAsJsonArray("ads")) {
                AdBlocker.addAdHost(host.asString)
            }
        }
        // IJK解码配置
        if (ijkCodes.isEmpty()) {
            var foundOldSelect = false
            var ijkCodec: String = Hawk.get(HawkConfig.IJK_CODEC, "硬解码")
            val ijkJsonArray = defaultJson.get("ijk").asJsonArray
            for (opt in ijkJsonArray) {
                val obj = opt as JsonObject
                val name = obj.get("group").asString
                val baseOpt = LinkedHashMap<String, String>()
                for (cfg in obj.get("options").asJsonArray) {
                    val cObj = cfg as JsonObject
                    val key = cObj.get("category").asString + "|" + cObj.get("name").asString
                    val v = cObj.get("value").asString
                    baseOpt[key] = v
                }
                val codec = IJKCode()
                codec.name = name
                codec.option = baseOpt
                if (name == ijkCodec || TextUtils.isEmpty(ijkCodec)) {
                    codec.selected(true)
                    ijkCodec = name
                    foundOldSelect = true
                } else {
                    codec.selected(false)
                }
                ijkCodes.add(codec)
            }
            if (!foundOldSelect && ijkCodes.isNotEmpty()) {
                ijkCodes[0].selected(true)
            }
        }
        LOG.i("echo-default-config-----------load")
    }

    private fun parseLiveConfigContent(apiUrl: String, f: File) {
        val bReader = BufferedReader(InputStreamReader(FileInputStream(f), "UTF-8"))
        val sb = StringBuilder()
        var s: String?
        while (bReader.readLine().also { s = it } != null) {
            sb.append(s).append("\n")
        }
        bReader.close()
        parseLiveConfigContent(apiUrl, sb.toString())
    }

    private fun parseLiveConfigContent(apiUrl: String, content: String) {
        val jsonContent = trimJsonObject(content)
        if (!TextUtils.isEmpty(jsonContent)) {
            try {
                val infoJson: JsonObject? = gson.fromJson(jsonContent, JsonObject::class.java)
                if (infoJson != null && infoJson.has("lives")) {
                    parseLiveJson(apiUrl, jsonContent)
                    return
                }
            } catch (ignored: Throwable) {
            }
        }
        if (isLiveJsonContent(content)) {
            parseLiveJson(apiUrl, jsonContent)
        } else {
            parseLiveText(apiUrl, content)
        }
    }

    private fun isLiveJsonContent(content: String?): Boolean {
        if (content == null) return false
        var text = content.trim()
        if (text.startsWith("\ufeff")) text = text.substring(1).trim()
        return text.startsWith("{")
    }

    private fun parseLiveText(apiUrl: String, content: String) {
        liveChannelGroupList.clear()
        liveSpider = ""
        currentLiveSpider = ""
        currentLivePyKey = ""
        initLiveSettings()
        Hawk.put(HawkConfig.LIVE_GROUP_LIST, JsonArray())
        Hawk.put(HawkConfig.EPG_URL, extractLiveTextEpg(content))
        Hawk.put(HawkConfig.LIVE_PLAY_TYPE, Hawk.get(HawkConfig.PLAY_TYPE, 2))
        Hawk.put(HawkConfig.LIVE_WEB_HEADER, null)
        val livesArray = TxtSubscribe.parseToJsonArray(content)
        loadLives(livesArray)
        LOG.i("echo-live-text-config-----------load:" + apiUrl)
    }

    private fun extractLiveTextEpg(content: String?): String {
        if (content == null) return ""
        val text = content.replace("\r\n", "\n").replace('\r', '\n')
        val lines = text.split("\n")
        for (rawLine in lines) {
            var line = rawLine.trim()
            if (line.startsWith("\ufeff")) line = line.substring(1).trim()
            if (!line.startsWith("#EXTM3U")) continue
            var epg = extractQuotedAttr(line, "x-tvg-url")
            if (epg.isEmpty()) epg = extractQuotedAttr(line, "tvg-url")
            if (epg.isEmpty()) epg = extractQuotedAttr(line, "url-tvg")
            return epg
        }
        return ""
    }

    private fun extractQuotedAttr(line: String, key: String): String {
        val token = "$key=\""
        var start = line.indexOf(token)
        if (start < 0) return ""
        start += token.length
        val end = line.indexOf("\"", start)
        if (end < 0) return ""
        return line.substring(start, end).trim()
    }

    private fun parseLiveJson(apiUrl: String, jsonStr: String) {
        liveChannelGroupList.clear()
        val infoJson: JsonObject = gson.fromJson(jsonStr, JsonObject::class.java)
        // spider
        liveSpider = DefaultConfig.safeJsonString(infoJson, "spider", "")
        // 直播源
        initLiveSettings()
        if (infoJson.has("lives")) {
            val lives_groups = infoJson.get("lives").asJsonArray

            var live_group_index = getLiveGroupIndex()
            if (live_group_index > lives_groups.size() - 1) live_group_index = 0
            Hawk.put(HawkConfig.LIVE_GROUP_LIST, lives_groups)
            // 加载多源配置
            try {
                val liveSettingItemList = ArrayList<LiveSettingItem>()
                for (i in 0 until lives_groups.size()) {
                    val jsonObject = lives_groups.get(i).asJsonObject
                    val name = if (jsonObject.has("name")) jsonObject.get("name").asString else "线路" + (i + 1)
                    val liveSettingItem = LiveSettingItem()
                    liveSettingItem.itemIndex = i
                    liveSettingItem.itemName = name
                    liveSettingItemList.add(liveSettingItem)
                }
                liveSettingGroupList[5].liveSettingItems = liveSettingItemList
            } catch (e: Exception) {
                // 捕获任何可能发生的异常
                e.printStackTrace()
            }

            val livesOBJ = lives_groups.get(live_group_index).asJsonObject
            loadLiveApi(livesOBJ)
        }

        val hosts = HashMap<String, String>()
        if (infoJson.has("hosts")) {
            val hostsArray = infoJson.getAsJsonArray("hosts")
            for (i in 0 until hostsArray.size()) {
                val entry = hostsArray.get(i).asString
                val parts = entry.split("=", limit = 2) // 只分割一次，防止 value 里有 =
                if (parts.size == 2) {
                    hosts[parts[0]] = parts[1]
                }
            }
        }
        myHost = hosts
        LOG.i("echo-api-live-config-----------load")
    }

    private fun initLiveSettings() {
        val groupNames = ArrayList(listOf("线路选择", "画面比例", "播放解码", "超时换源", "偏好设置", "多源切换", "配置切换"))
        val itemsArrayList = ArrayList<ArrayList<String>>()
        val sourceItems = ArrayList<String>()
        val scaleItems = ArrayList(listOf("默认", "16:9", "4:3", "填充", "原始", "裁剪"))
        val playerDecoderItems = ArrayList(listOf("ijk硬解", "ijk软解", "exo"))
        val timeoutItems = ArrayList(listOf("5s", "10s", "15s", "20s", "25s", "30s"))
        val personalSettingItems = ArrayList(listOf("显示时间", "显示网速", "换台反转", "跨选分类"))
        val yumItems = ArrayList<String>()
        val liveApiHistoryItems = ArrayList<String>()

        itemsArrayList.add(sourceItems)
        itemsArrayList.add(scaleItems)
        itemsArrayList.add(playerDecoderItems)
        itemsArrayList.add(timeoutItems)
        itemsArrayList.add(personalSettingItems)
        itemsArrayList.add(yumItems)
        itemsArrayList.add(liveApiHistoryItems)

        liveSettingGroupList.clear()
        for (i in groupNames.indices) {
            val liveSettingGroup = LiveSettingGroup()
            val liveSettingItemList = ArrayList<LiveSettingItem>()
            liveSettingGroup.groupIndex = i
            liveSettingGroup.groupName = groupNames[i]
            for (j in itemsArrayList[i].indices) {
                val liveSettingItem = LiveSettingItem()
                liveSettingItem.itemIndex = j
                liveSettingItem.itemName = itemsArrayList[i][j]
                liveSettingItemList.add(liveSettingItem)
            }
            liveSettingGroup.liveSettingItems = liveSettingItemList
            liveSettingGroupList.add(liveSettingGroup)
        }
        refreshLiveApiHistoryItems()
    }

    fun refreshLiveApiHistoryItems() {
        if (liveSettingGroupList.size < 7) return
        val liveSettingItemList = ArrayList<LiveSettingItem>()
        val history: ArrayList<String> = Hawk.get(HawkConfig.LIVE_API_HISTORY, ArrayList<String>())
        for (i in history.indices) {
            val liveSettingItem = LiveSettingItem()
            liveSettingItem.itemIndex = i
            liveSettingItem.itemName = history[i]
            liveSettingItemList.add(liveSettingItem)
        }
        liveSettingGroupList[6].liveSettingItems = liveSettingItemList
    }

    fun loadLives(livesArray: JsonArray) {
        liveChannelGroupList.clear()
        var groupIndex = 0
        var channelNum = 0
        for (groupElement in livesArray) {
            val liveChannelGroup = LiveChannelGroup()
            liveChannelGroup.liveChannels = ArrayList()
            liveChannelGroup.groupIndex = groupIndex++
            val groupName = (groupElement as JsonObject).get("group").asString.trim()
            val splitGroupName = groupName.split("_", limit = 2)
            liveChannelGroup.groupName = splitGroupName[0]
            if (splitGroupName.size > 1) {
                liveChannelGroup.groupPassword = splitGroupName[1]
            } else {
                liveChannelGroup.groupPassword = ""
            }
            var channelIndex = 0
            for (channelElement in (groupElement as JsonObject).get("channels").asJsonArray) {
                val obj = channelElement as JsonObject
                val liveChannelItem = LiveChannelItem()
                liveChannelItem.channelName = obj.get("name").asString.trim()
                liveChannelItem.channelLogo = DefaultConfig.safeJsonString(obj, "logo", "")
                liveChannelItem.channelEpg = DefaultConfig.safeJsonString(obj, "epg", "")
                liveChannelItem.channelUa = DefaultConfig.safeJsonString(obj, "ua", "")
                liveChannelItem.channelClick = DefaultConfig.safeJsonString(obj, "click", "")
                liveChannelItem.channelFormat = DefaultConfig.safeJsonString(obj, "format", "")
                liveChannelItem.channelOrigin = DefaultConfig.safeJsonString(obj, "origin", "")
                liveChannelItem.channelReferer = DefaultConfig.safeJsonString(obj, "referer", "")
                liveChannelItem.channelTvgId = DefaultConfig.safeJsonString(obj, "tvg-id", "")
                liveChannelItem.channelTvgName = DefaultConfig.safeJsonString(obj, "tvg-name", "")
                if (obj.has("parse")) {
                    try {
                        liveChannelItem.channelParse = obj.get("parse").asInt
                    } catch (ignored: Throwable) {
                    }
                }
                if (obj.has("catchup")) {
                    var catchupObj = JsonObject()
                    if (obj.get("catchup").isJsonObject) {
                        catchupObj = obj.getAsJsonObject("catchup")
                    } else {
                        catchupObj.addProperty("type", obj.get("catchup").asString)
                        if (obj.has("catchup-source")) catchupObj.addProperty("source", obj.get("catchup-source").asString)
                        if (obj.has("catchup-replace")) catchupObj.addProperty("replace", obj.get("catchup-replace").asString)
                    }
                    liveChannelItem.channelCatchup = catchupObj
                }
                if (obj.has("header") && obj.get("header").isJsonObject) {
                    val headerObj = obj.getAsJsonObject("header")
                    val channelHeader = HashMap<String, String>()
                    for (entry in headerObj.entrySet()) {
                        channelHeader[entry.key] = entry.value.asString
                    }
                    liveChannelItem.channelHeader = channelHeader
                }
                val urls = DefaultConfig.safeJsonStringList(obj, "urls")
                val sourceNames = ArrayList<String>()
                val sourceUrls = ArrayList<String>()
                var sourceIndex = 1
                for (url in urls) {
                    val splitText = url.split("$", limit = 2)
                    sourceUrls.add(splitText[0])
                    if (splitText.size > 1) {
                        sourceNames.add(splitText[1])
                    } else {
                        sourceNames.add("源" + sourceIndex)
                    }
                    sourceIndex++
                }
                liveChannelItem.channelSourceNames = sourceNames
                liveChannelItem.channelUrls = sourceUrls
                if (mergeLiveChannel(liveChannelGroup.liveChannels!!, liveChannelItem)) {
                    liveChannelItem.channelIndex = channelIndex++
                    liveChannelItem.channelNum = ++channelNum
                }
            }
            liveChannelGroupList.add(liveChannelGroup)
        }
    }

    private fun mergeLiveChannel(channelItems: ArrayList<LiveChannelItem>, newItem: LiveChannelItem): Boolean {
        val oldItem = findLiveChannel(channelItems, newItem.channelName)
        if (oldItem == null) {
            channelItems.add(newItem)
            return true
        }
        mergeLiveChannelUrls(oldItem, newItem)
        return false
    }

    private fun findLiveChannel(channelItems: ArrayList<LiveChannelItem>, channelName: String?): LiveChannelItem? {
        for (item in channelItems) {
            if (channelName != null && channelName == item.channelName) return item
        }
        return null
    }

    private fun mergeLiveChannelUrls(oldItem: LiveChannelItem, newItem: LiveChannelItem) {
        val oldUrls = oldItem.channelUrls ?: ArrayList<String>().also { oldItem.channelUrls = it }
        val oldSourceNames = oldItem.channelSourceNames ?: ArrayList<String>().also { oldItem.channelSourceNames = it }
        while (oldSourceNames.size < oldUrls.size) {
            oldSourceNames.add("源" + (oldSourceNames.size + 1))
        }
        val newUrls = newItem.channelUrls
        val newSourceNames = newItem.channelSourceNames
        if (newUrls == null) return
        for (i in newUrls.indices) {
            val url = newUrls[i]
            if (oldUrls.contains(url)) continue
            oldUrls.add(url)
            if (newSourceNames != null && i < newSourceNames.size) {
                oldSourceNames.add(newSourceNames[i])
            } else {
                oldSourceNames.add("源" + (oldSourceNames.size + 1))
            }
        }
        oldItem.channelUrls = oldUrls
        oldItem.channelSourceNames = oldSourceNames
    }

    fun loadLiveApi(livesOBJ: JsonObject) {
        try {
            LOG.i("echo-loadLiveApi")
            liveChannelGroupList.clear()
            currentLiveSpider = ""
            currentLivePyKey = ""
            val lives = livesOBJ.toString()
            val index = lives.indexOf("proxy://")
            var url = ""
            if (index != -1) {
                val endIndex = lives.lastIndexOf("\"")
                url = lives.substring(index, endIndex)
                url = DefaultConfig.checkReplaceProxy(url)
                val extUrl = Uri.parse(url).getQueryParameter("ext")
                if (extUrl != null && extUrl.isNotEmpty()) {
                    var extUrlFix: String
                    if (extUrl.startsWith("http") || extUrl.startsWith("clan://")) {
                        extUrlFix = extUrl
                    } else {
                        extUrlFix = String(Base64.decode(extUrl, Base64.DEFAULT or Base64.URL_SAFE or Base64.NO_WRAP), Charsets.UTF_8)
                    }
                    extUrlFix = Base64.encodeToString(extUrlFix.toByteArray(charset("UTF-8")), Base64.DEFAULT or Base64.URL_SAFE or Base64.NO_WRAP)
                    url = url.replace(extUrl, extUrlFix)
                }
            } else {
                val api = if (livesOBJ.has("api")) livesOBJ.get("api").asString.trim() else ""
                val type = if (livesOBJ.has("type")) livesOBJ.get("type").asString else (if (isLiveSpiderApi(api)) "3" else "0")
                if (type == "0" || type == "3") {
                    url = if (livesOBJ.has("url")) livesOBJ.get("url").asString else ""
                    if (url.isEmpty()) url = api
                    LOG.i("echo-liveurl$url")
                    if (!url.startsWith("http://127.0.0.1")) {
                        if (url.startsWith("http")) {
                            url = Base64.encodeToString(url.toByteArray(charset("UTF-8")), Base64.DEFAULT or Base64.URL_SAFE or Base64.NO_WRAP)
                        }
                        url = "http://127.0.0.1:9978/proxy?do=live&type=txt&ext=$url"
                    }
                    if (type == "3") {
                        val jarUrl = if (livesOBJ.has("jar")) livesOBJ.get("jar").asString.trim() else ""
                        LOG.i("echo-liveApi1$api")
                        if (api.contains(".py")) {
                            LOG.i("echo-pyLoader.getSpider")
                            var ext = ""
                            if (livesOBJ.has("ext") && (livesOBJ.get("ext").isJsonObject || livesOBJ.get("ext").isJsonArray)) {
                                ext = livesOBJ.get("ext").toString()
                            } else {
                                ext = DefaultConfig.safeJsonString(livesOBJ, "ext", "")
                            }
                            currentLivePyKey = MD5.string2MD5(api) ?: ""
                            currentLiveSpider = api
                            pyLoader.getSpider(currentLivePyKey, api, ext)
                        } else if (api.contains(".js")) {
                            LOG.i("echo-jsLoader.getSpider")
                            var ext = ""
                            if (livesOBJ.has("ext") && (livesOBJ.get("ext").isJsonObject || livesOBJ.get("ext").isJsonArray)) {
                                ext = livesOBJ.get("ext").toString()
                            } else {
                                ext = DefaultConfig.safeJsonString(livesOBJ, "ext", "")
                            }
                            currentLiveSpider = api
                            jsLoader.getSpider(MD5.string2MD5(api) ?: "", api, ext, jarUrl)
                        }
                        if (jarUrl.isNotEmpty() && !isLiveSpiderApi(api)) {
                            jarLoader.loadLiveJar(jarUrl)
                            if (TextUtils.isEmpty(currentLiveSpider)) {
                                currentLiveSpider = jarUrl
                            }
                        } else if (liveSpider.isNotEmpty() && !isLiveSpiderApi(api)) {
                            jarLoader.loadLiveJar(liveSpider)
                            if (TextUtils.isEmpty(currentLiveSpider)) {
                                currentLiveSpider = liveSpider
                            }
                        }
                    }
                } else {
                    liveChannelGroupList.clear()
                    return
                }
            }
            // 设置epg
            if (livesOBJ.has("epg")) {
                val epg = livesOBJ.get("epg").asString
                Hawk.put(HawkConfig.EPG_URL, epg)
            } else {
                Hawk.put(HawkConfig.EPG_URL, "")
            }
            // 直播播放器类型
            if (livesOBJ.has("playerType")) {
                // playerType 统一存成 Int，避免后续按 Int 读取时 ClassCastException
                val livePlayType = livesOBJ.get("playerType").asString
                try {
                    Hawk.put(HawkConfig.LIVE_PLAY_TYPE, livePlayType.trim().toInt())
                } catch (ignored: NumberFormatException) {
                    Hawk.put(HawkConfig.LIVE_PLAY_TYPE, Hawk.get(HawkConfig.PLAY_TYPE, 2))
                }
            } else {
                Hawk.put(HawkConfig.LIVE_PLAY_TYPE, Hawk.get(HawkConfig.PLAY_TYPE, 2))
            }
            // 设置UA
            if (livesOBJ.has("timeout")) {
                val timeout = Math.max(5, Math.min(30, livesOBJ.get("timeout").asInt))
                Hawk.put(HawkConfig.LIVE_CONNECT_TIMEOUT, (timeout + 4) / 5 - 1)
            }
            if (livesOBJ.has("header")) {
                val headerObj = livesOBJ.getAsJsonObject("header")
                val liveHeader = HashMap<String, String>()
                for (entry in headerObj.entrySet()) {
                    liveHeader[entry.key] = entry.value.asString
                }
                Hawk.put(HawkConfig.LIVE_WEB_HEADER, liveHeader)
            } else if (livesOBJ.has("ua")) {
                val ua = livesOBJ.get("ua").asString
                val liveHeader = HashMap<String, String>()
                liveHeader["User-Agent"] = ua
                Hawk.put(HawkConfig.LIVE_WEB_HEADER, liveHeader)
            } else {
                Hawk.put(HawkConfig.LIVE_WEB_HEADER, null)
            }
            val liveChannelGroup = LiveChannelGroup()
            liveChannelGroup.groupName = url
            liveChannelGroupList.clear()
            liveChannelGroupList.add(liveChannelGroup)
        } catch (th: Throwable) {
            th.printStackTrace()
        }
    }

    fun setLiveJar(liveJar: String) {
        if (liveJar.contains(".py")) {
            currentLivePyKey = MD5.string2MD5(liveJar) ?: ""
            pyLoader.getSpider(currentLivePyKey, liveJar, "")
            pyLoader.setRecentPyKey(currentLivePyKey)
        } else if (liveJar.contains(".js")) {
            jsLoader.getSpider(MD5.string2MD5(liveJar) ?: "", liveJar, "", "")
        } else {
            val jarUrl = if (liveJar.isNotEmpty()) liveJar else liveSpider
            jarLoader.setRecentJarKey(MD5.string2MD5(jarUrl) ?: "")
        }
        currentLiveSpider = liveJar
    }

    fun getCSP(sourceBean: SourceBean?): Spider {
        val bean = sourceBean!!
        if (bean.api.endsWith(".js") || bean.api.contains(".js?")) {
            currentPyKey = ""
            return jsLoader.getSpider(bean.key, bean.api, bean.ext, bean.jar)
        } else if (bean.api.contains(".py")) {
            currentPyKey = bean.key
            pyLoader.setRecentPyKey(currentPyKey)
            return pyLoader.getSpider(bean.key, bean.api, bean.ext)
        } else {
            currentPyKey = ""
            return jarLoader.getSpider(bean.key, bean.api, bean.ext, bean.jar)
        }
    }

    /**
     * 首页内容出来之后预热可搜索站点的 spider：把站点 JAR 的下载 / 校验 / Dex 初始化提前做掉，
     * 首次搜索和换源就不用再等。串行、限量，并在配置变更时立刻停止。
     */
    fun warmSearchSpiders() {
        val generation = warmGeneration.get()
        if (warmedGeneration.get() == generation) return
        if (!warmRunning.compareAndSet(false, true)) return
        warmedGeneration.set(generation)
        val sources = ArrayList(sourceBeanMap.values)
        val homeKey = homeSourceBean.key
        warmExecutor.execute {
            var count = 0
            try {
                val warmed = HashSet<String>()
                for (bean in sources) {
                    if (generation != warmGeneration.get() || count >= WARM_MAX_SITES) break
                    if (bean.type != 3 || !bean.isSearchable || bean.key == homeKey) continue
                    // 只预热 JAR 类站点：js/py 站点的加载器有共享的当前站点状态，交给真实调用时机处理
                    if (bean.api.contains(".js") || bean.api.contains(".py")) continue
                    if (!warmed.add(bean.jar + "|" + bean.api)) continue
                    count++
                    try {
                        getCSP(bean)
                    } catch (th: Throwable) {
                        LOG.i("echo-warm-spider-fail " + bean.key + ": " + th.message)
                    }
                }
                LOG.i("echo-warm-spider-done $count")
            } finally {
                warmRunning.set(false)
            }
        }
    }

    fun getPyCSP(url: String): Spider {
        currentLivePyKey = MD5.string2MD5(url) ?: ""
        currentLiveSpider = url
        return pyLoader.getSpider(currentLivePyKey, url, "")
    }

    fun getJsCSP(url: String): Spider {
        currentLiveSpider = url
        return jsLoader.getSpider(MD5.string2MD5(url) ?: "", url, "", "")
    }

    fun getLiveCSP(url: String): Spider {
        return if (url.contains(".js")) getJsCSP(url) else getPyCSP(url)
    }

    fun searchDanmuUi(name: String, episode: String, longClick: Boolean) {
        danmuSearchExecutor.execute {
            try {
                jarLoader.searchDanmuUi(name, episode, longClick)
            } catch (th: Throwable) {
                LOG.e("ApiConfig searchDanmuUi error: " + th.message)
                th.printStackTrace()
            }
        }
    }

    fun hasDanmuSearchUi(): Boolean {
        return jarLoader.hasDanmuSearchUi()
    }

    private fun isLiveSpiderApi(api: String): Boolean {
        return api.contains(".py") || api.contains(".js")
    }

    fun proxyLocal(param: MutableMap<String, String>): Array<Any?>? {
        val source = getCurrentProxySource(param)
        val api = source.api

        val siteKey = param["siteKey"]
        val action = param["do"]

        val isJs = "js" == action
        val isPy = "py" == action
        val isLive: Boolean = Hawk.get(HawkConfig.PLAYER_IS_LIVE, false)
        val isApiJs = api.contains(".js")
        val isApiPy = api.contains(".py")

        val canUseType3 = !TextUtils.isEmpty(siteKey)
                && source.type == 3
                && !isJs
                && !isPy
                && !isLive
                && !isApiJs
                && !isApiPy

        if (canUseType3) {
            try {
                val spider = getCSP(source)

                var result: Array<Any?>? = spider.proxy(param)
                if (result != null) return result

                result = jarLoader.proxyInvoke(param)
                if (result != null) return result

                result = proxyDirect(param)
                if (result != null) return result

                return null
            } catch (th: Throwable) {
                LOG.e("echo-proxy siteKey error: " + th.message)
                return null
            }
        }

        if (isJs) {
            return jsLoader.proxyInvoke(param)
        }

        if (isLive) {
            val liveApi = currentLiveSpider ?: ""

            if (liveApi.contains(".py")) {
                return pyLoader.proxyInvoke(param, currentLivePyKey)
            }
            if (liveApi.contains(".js")) {
                return jsLoader.proxyInvoke(param)
            }
            return jarLoader.proxyInvoke(param)
        }

        if (isPy) {
            return pyLoader.proxyInvoke(param, getCurrentPyKey())
        }

        if (isApiPy) {
            return pyLoader.proxyInvoke(param, getCurrentPyKey())
        }

        return jarLoader.proxyInvoke(param)
    }

    private fun proxyDirect(param: MutableMap<String, String>): Array<Any?>? {
        try {
            val rawUrl = param["url"] ?: return null
            if (rawUrl.isEmpty()) return null
            var url = URLDecoder.decode(rawUrl, "UTF-8")
            if (!url.startsWith("http://") && !url.startsWith("https://")) return null
            if (!DefaultConfig.isVideoFormat(url)) return null
            if (url.contains(".m3u8")) {
                param["url"] = url
                param["go"] = "live"
                param["type"] = "m3u8"
                return Proxy.itv(param)
            }
            return null
        } catch (th: Throwable) {
            LOG.e("echo-proxy direct fallback error: " + th.message)
            return null
        }
    }

    private fun getCurrentProxySource(param: MutableMap<String, String>): SourceBean {
        var siteKey = param["siteKey"]
        if (siteKey.isNullOrEmpty()) {
            val fallback = currentPlaySourceKey
            siteKey = fallback
            if (fallback.isNotEmpty()) param["siteKey"] = fallback
        }
        val sourceBean = if (siteKey.isNullOrEmpty()) null else getSource(siteKey)
        return sourceBean ?: getHomeSourceBean()
    }

    fun setCurrentPlaySourceKey(sourceKey: String?) {
        currentPlaySourceKey = sourceKey ?: ""
    }

    private fun getCurrentPyKey(): String {
        val sourceBean = getCurrentProxySource(HashMap<String, String>())
        if (sourceBean.api.contains(".py")) {
            if (sourceBean.key != currentPyKey) {
                currentPyKey = sourceBean.key
                pyLoader.getSpider(currentPyKey, sourceBean.api, sourceBean.ext)
                pyLoader.setRecentPyKey(currentPyKey)
            }
            return currentPyKey
        }
        return currentPyKey
    }

    fun jsonExt(key: String?, jxs: LinkedHashMap<String, String>, url: String?): JSONObject? {
        return jarLoader.jsonExt(key, jxs, url)
    }

    fun jsonExtMix(flag: String, key: String?, name: String?, jxs: LinkedHashMap<String, HashMap<String, String>>, url: String?): JSONObject? {
        return jarLoader.jsonExtMix(flag, key, name, jxs, url)
    }

    interface LoadConfigCallback {
        fun success()

        fun error(msg: String)

        fun notice(msg: String)
    }

    interface FastParseCallback {
        fun success(parse: Boolean, url: String, header: Map<String, String>)

        fun fail(code: Int, msg: String)
    }

    fun getSource(key: String?): SourceBean? {
        if (!sourceBeanMap.containsKey(key)) {
            if ("push_agent" == key) {
                val sourceBean = SourceBean()
                sourceBean.key = "push_agent"
                sourceBean.name = "推送"
                sourceBean.type = -1
                return sourceBean
            }
            return null
        }
        return sourceBeanMap[key]
    }

    fun setSourceBean(sourceBean: SourceBean) {
        this.mHomeSource = sourceBean
        Hawk.put(HawkConfig.HOME_API, sourceBean.key)
    }

    fun setDefaultParse(parseBean: ParseBean) {
        if (this.mDefaultParse != null) {
            this.mDefaultParse!!.isDefault = false
        }
        this.mDefaultParse = parseBean
        Hawk.put(HawkConfig.DEFAULT_PARSE, parseBean.name)
        parseBean.isDefault = true
    }

    fun getDefaultParse(): ParseBean? {
        return mDefaultParse
    }

    fun getSourceBeanList(): List<SourceBean> {
        return ArrayList(sourceBeanMap.values)
    }

    fun getSearchSourceBeanList(): List<SourceBean> {
        if (searchSourceBeanListData.isEmpty()) {
            LOG.i("echo-第一次getSearchSourceBeanList")
            searchSourceBeanListData = ArrayList()
            for (bean in sourceBeanMap.values) {
                if (bean.isSearchable) {
                    searchSourceBeanListData.add(bean)
                }
            }
        }
        return searchSourceBeanListData
    }

    fun getParseBeanList(): List<ParseBean> {
        return parseBeanListData
    }

    fun getVipParseFlags(): List<String> {
        return vipParseFlagsData
    }

    fun getHomeSourceBean(): SourceBean {
        return mHomeSource ?: emptyHome
    }

    fun getCurrentIJKCode(): IJKCode {
        val codeName: String = Hawk.get(HawkConfig.IJK_CODEC, "硬解码")
        return getIJKCodec(codeName)
    }

    fun getIJKCodec(name: String?): IJKCode {
        for (code in ijkCodes) {
            if (code.name == name) return code
        }
        return ijkCodes[0]
    }

    fun clanToAddress(lanLink: String): String {
        return if (lanLink.startsWith("clan://localhost/")) {
            lanLink.replace("clan://localhost/", ControlManager.get().getAddress(true) + "file/")
        } else {
            val link = lanLink.substring(7)
            val end = link.indexOf('/')
            "http://" + link.substring(0, end) + "/file/" + link.substring(end + 1)
        }
    }

    fun clanContentFix(lanLink: String, content: String): String {
        val fix = lanLink.substring(0, lanLink.indexOf("/file/") + 6)
        return content.replace("clan://localhost/", fix).replace("file://", fix)
    }

    fun fixContentPath(url: String, content: String): String {
        var fixedUrl = url
        var fixedContent = content
        if (fixedContent.contains("\"./") || fixedContent.contains("\"../")) {
            fixedUrl = fixedUrl.replace("file://", "clan://localhost/")
            if (!fixedUrl.startsWith("http") && !fixedUrl.startsWith("clan://")) {
                fixedUrl = "http://" + fixedUrl
            }
            if (fixedUrl.startsWith("clan://")) fixedUrl = clanToAddress(fixedUrl)
            fixedContent = fixedContent.replace("../", UriUtil.resolve(fixedUrl, "../"))
            fixedContent = fixedContent.replace("./", UriUtil.resolve(fixedUrl, "./"))
        }
        return fixedContent
    }

    private fun loadProxyRules(infoJson: JsonObject) {
        if (!infoJson.has("proxy")) {
            OkGoHelper.setProxyList(null)
            return
        }
        try {
            OkGoHelper.setProxyList(ProxyRule.arrayFrom(infoJson.get("proxy")))
        } catch (th: Throwable) {
            th.printStackTrace()
            OkGoHelper.setProxyList(null)
        }
    }

    fun clearJarLoader() {
        jarLoader.clear()
    }

    private fun addSuperParse() {
        val superPb = ParseBean()
        superPb.name = "超级解析"
        superPb.url = "SuperParse"
        superPb.ext = ""
        superPb.type = 4
        parseBeanListData.add(0, superPb)
    }

    fun clearLoader() {
        jarLoader.clear()
        pyLoader.clear()
        jsLoader.clear()
    }

    fun clearSpiderCache() {
        currentPyKey = ""
        currentLivePyKey = ""
        currentLiveSpider = ""
        clearLoader()
    }

    /** 清空配置 JSON 缓存（filesDir 下以 url 的 md5 命名的文件），下次启动强制重新拉取远端配置 */
    fun clearConfigJsonCache() {
        val files = App.getInstance().filesDir?.listFiles() ?: return
        for (file in files) {
            if (file.isFile && file.name.matches(Regex("^[0-9a-fA-F]{32}$"))) file.delete()
        }
    }
}
