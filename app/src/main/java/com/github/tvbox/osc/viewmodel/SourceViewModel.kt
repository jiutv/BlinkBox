package com.github.tvbox.osc.viewmodel

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.Base64
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.github.catvod.net.OkHttp
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.bean.AbsJson
import com.github.tvbox.osc.bean.AbsSortJson
import com.github.tvbox.osc.bean.AbsSortXml
import com.github.tvbox.osc.bean.AbsXml
import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.bean.MovieSort
import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.data.AppDataManager
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.player.thirdparty.RemoteTVBox
import com.github.tvbox.osc.util.DefaultConfig
import com.github.tvbox.osc.util.FileUtils
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.LOG
import com.github.tvbox.osc.util.MD5
import com.github.tvbox.osc.util.SourceDiskCache
import com.github.tvbox.osc.util.thunder.Thunder
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import com.lzy.okgo.OkGo
import com.lzy.okgo.callback.AbsCallback
import com.lzy.okgo.model.Response
import com.orhanobut.hawk.Hawk
import com.thoughtworks.xstream.XStream
import com.thoughtworks.xstream.io.xml.DomDriver
import org.greenrobot.eventbus.EventBus
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.io.UnsupportedEncodingException
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.ArrayList
import java.util.HashMap
import java.util.LinkedHashMap
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * @author pj567
 * @date :2020/12/18
 * @description:
 */
class SourceViewModel : ViewModel() {

    var sortResult: MutableLiveData<AbsSortXml?> = MutableLiveData()
    var listResult: MutableLiveData<AbsXml?> = MutableLiveData()
    var searchResult: MutableLiveData<AbsXml?> = MutableLiveData()
    var quickSearchResult: MutableLiveData<AbsXml?> = MutableLiveData()
    var detailFallbackSearchResult: MutableLiveData<AbsXml?> = MutableLiveData()
    var detailResult: MutableLiveData<AbsXml?> = MutableLiveData()
    var actionResult: MutableLiveData<JSONObject?> = MutableLiveData()
    var playResult: MutableLiveData<JSONObject?> = MutableLiveData()
    var gson: Gson = Gson()
    private val mainHandler = Handler(Looper.getMainLooper())
    /** 列表请求序号：只有最后一次请求的磁盘缓存才允许上屏，避免快速切分类时串内容 */
    private val listRequestSeq = AtomicInteger()
    private val playRequestSeq = AtomicInteger()

    companion object {
        private const val PUSH_AGENT = "push_agent"
        private const val PUSH_FALLBACK = "push_fallback"
        private const val PUSH_HEADERS_MARKER = "@Headers="

        /** 列表结果来自磁盘缓存的标记，UI 据此先渲染再等待网络刷新 */
        const val LIST_CACHE_MARK = "@cache"

        @JvmField
        val spThreadPool: ExecutorService = Executors.newFixedThreadPool(4) { r ->
            Thread(r, "blink-spider").apply { isDaemon = true }
        }
        private val httpPrepareThreadPool: ExecutorService = Executors.newFixedThreadPool(4) { r ->
            Thread(r, "blink-prepare").apply { isDaemon = true }
        }
        /** 分类列表请求串行执行，避免快速切换分类时结果顺序错位 */
        private val listThreadPool: ExecutorService = Executors.newSingleThreadExecutor { r ->
            Thread(r, "blink-list").apply { isDaemon = true }
        }
        /** 详情请求串行执行，保证回退片源的返回顺序 */
        private val detailThreadPool: ExecutorService = Executors.newSingleThreadExecutor { r ->
            Thread(r, "blink-detail").apply { isDaemon = true }
        }
        /** 起播请求独立线程池，不再排队等待列表 / 详情 / 搜索 */
        private val playThreadPool: ExecutorService = Executors.newFixedThreadPool(2) { r ->
            Thread(r, "blink-play").apply { isDaemon = true }
        }
        /** Spider 调用统一超时执行池：复用线程，避免每次请求新建 SingleThreadExecutor */
        private val spCallPool: ExecutorService = Executors.newCachedThreadPool { r ->
            Thread(r, "blink-spider-call").apply { isDaemon = true }
        }
        /** 首屏磁盘缓存读写（串行），不占用网络与解析线程 */
        private val cacheIoPool: ExecutorService = Executors.newSingleThreadExecutor { r ->
            Thread(r, "blink-cache").apply { isDaemon = true }
        }

        // homeContent缓存，最多存储5个sourceKey的AbsSortXml对象
        private val sortCache = object : LinkedHashMap<String, AbsSortXml?>(5, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AbsSortXml?>?): Boolean {
                return size > 5
            }
        }

        private val extendCache = ConcurrentHashMap<String, String>()

        // ===== 详情响应短时缓存 + 首页点击预取 =====
        private const val DETAIL_CACHE_TTL_MS = 3 * 60 * 1000L
        private const val DETAIL_CACHE_MAX = 24

        private data class DetailCacheEntry(val time: Long, val raw: String)

        private val detailCacheLock = Any()
        private val detailRawCache = LinkedHashMap<String, DetailCacheEntry>()
        private val detailFutures = HashMap<String, Future<String?>>()
        private val detailFetchPool: ExecutorService = Executors.newFixedThreadPool(2) { r ->
            Thread(r, "blink-detail-fetch").apply { isDaemon = true }
        }

        private fun detailCacheKey(beanKey: String, id: String): String = "$beanKey|$id"

        private fun getCachedDetail(key: String): String? {
            synchronized(detailCacheLock) {
                val entry = detailRawCache[key] ?: return null
                if (System.currentTimeMillis() - entry.time > DETAIL_CACHE_TTL_MS) {
                    detailRawCache.remove(key)
                    return null
                }
                return entry.raw
            }
        }

        private fun putCachedDetail(key: String, raw: String?) {
            if (raw.isNullOrEmpty()) return
            synchronized(detailCacheLock) {
                detailRawCache[key] = DetailCacheEntry(System.currentTimeMillis(), raw)
                while (detailRawCache.size > DETAIL_CACHE_MAX) {
                    val oldest = detailRawCache.keys.firstOrNull() ?: break
                    detailRawCache.remove(oldest)
                }
            }
        }

        /** 详情请求去重：预取与正式请求共用同一个 Future，避免同站点重复请求 */
        private fun startSpiderDetailFetch(bean: SourceBean, id: String): Future<String?> {
            val key = detailCacheKey(bean.key, id)
            synchronized(detailCacheLock) {
                val old = detailFutures[key]
                if (old != null && !old.isDone) return old
                val holder = arrayOfNulls<Future<String?>>(1)
                val task = FutureTask<String?>(Callable<String?> {
                    var raw: String? = null
                    try {
                        val sp = ApiConfig.get().getCSP(bean)
                        val ids = ArrayList<String>()
                        ids.add(id)
                        raw = sp.detailContent(ids)
                    } catch (e: Exception) {
                        LOG.i("echo--getDetail--error: " + e.message)
                        raw = ""
                    } finally {
                        putCachedDetail(key, raw)
                        synchronized(detailCacheLock) {
                            if (detailFutures[key] === holder[0]) detailFutures.remove(key)
                        }
                    }
                    raw
                })
                holder[0] = task
                detailFutures[key] = task
                detailFetchPool.execute(task)
                return task
            }
        }

        private fun awaitSpiderDetail(future: Future<String?>, timeoutSeconds: Long): String? {
            return try {
                future.get(timeoutSeconds, TimeUnit.SECONDS)
            } catch (e: TimeoutException) {
                LOG.i("echo--getDetail--timeout")
                null
            } catch (e: InterruptedException) {
                null
            } catch (e: ExecutionException) {
                LOG.i("echo--getDetail--error: " + e.message)
                null
            } catch (th: Throwable) {
                LOG.i("echo--getDetail--error: " + (th.message ?: th.javaClass.simpleName))
                null
            }
        }

        /** 点击卡片时提前抓取 Spider 详情原始响应，进入详情页后直接命中缓存 */
        @JvmStatic
        fun prefetchDetail(sourceKey: String?, id: String?) {
            if (sourceKey.isNullOrEmpty() || id.isNullOrEmpty()) return
            if (id.startsWith("msearch:") || id.startsWith("push://")) return
            try {
                val bean = ApiConfig.get().getSource(sourceKey) ?: return
                if (bean.type != 3) return
                val key = detailCacheKey(bean.key, id)
                if (getCachedDetail(key) != null) return
                startSpiderDetailFetch(bean, id)
            } catch (_: Throwable) {
            }
        }

        /** 给 Spider 调用加统一超时，复用线程池并提供中断/取消能力 */
        private fun callWithTimeout(tag: String, timeoutSeconds: Long, call: Callable<String?>): String? {
            val future = spCallPool.submit(call)
            return try {
                future.get(timeoutSeconds, TimeUnit.SECONDS)
            } catch (e: TimeoutException) {
                LOG.i("echo--$tag--timeout")
                future.cancel(true)
                null
            } catch (e: InterruptedException) {
                LOG.i("echo--$tag--interrupted--" + (e.message ?: ""))
                future.cancel(true)
                null
            } catch (e: ExecutionException) {
                val cause = e.cause
                val name = if (cause != null) cause.javaClass.simpleName + ":" + cause.message else e.javaClass.simpleName
                LOG.i("echo--$tag--error--$name")
                null
            } catch (th: Throwable) {
                LOG.i("echo--$tag--error--" + (th.message ?: th.javaClass.simpleName))
                null
            }
        }

        private fun cacheSort(sourceKey: String, sortXml: AbsSortXml?) {
            attachSortSource(sourceKey, sortXml)
            val sourceBean: SourceBean? = ApiConfig.get().getSource(sourceKey)
            if (Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC) == 1 && !hasHomeRecVideos(sortXml)) {
                return
            }
            if (!shouldBypassSortCache(sourceKey, sourceBean) && !hasActionSort(sortXml)) {
                sortCache[sourceKey] = sortXml
                // 落盘：冷启动 / 切站点时先用本地内容渲染
                val data = sortXml
                if (data != null) {
                    cacheIoPool.execute { SourceDiskCache.saveSort(sourceKey, data) }
                }
            }
        }

        @JvmStatic
        fun clearSortCache(sourceKey: String) {
            sortCache.remove(sourceKey)
            cacheIoPool.execute { SourceDiskCache.removeSort(sourceKey) }
        }

        private val xstreamLocal = ThreadLocal<XStream>()

        /** 复用 XStream 实例（按线程隔离），避免每次解析 XML 都重新做注解扫描 */
        private fun xstream(): XStream {
            val cached = xstreamLocal.get()
            if (cached != null) return cached
            val created = XStream(DomDriver())
            created.autodetectAnnotations(true)
            created.processAnnotations(AbsXml::class.java)
            created.ignoreUnknownElements()
            xstreamLocal.set(created)
            return created
        }

        @JvmStatic
        fun clearRuntimeCache() {
            sortCache.clear()
            extendCache.clear()
            synchronized(detailCacheLock) {
                detailRawCache.clear()
                detailFutures.clear()
            }
            cacheIoPool.execute { SourceDiskCache.clear() }
        }

        private fun attachSortSource(sourceKey: String, sortXml: AbsSortXml?): AbsSortXml? {
            if (sortXml != null) {
                sortXml.sourceKey = sourceKey
            }
            return sortXml
        }

        private fun hasActionSort(sortXml: AbsSortXml?): Boolean {
            if (sortXml == null) return false
            if (hasActionVideo(sortXml.videoList)) return true
            val list = sortXml.list
            return list != null && hasActionVideo(list.videoList)
        }

        private fun hasHomeRecVideos(sortXml: AbsSortXml?): Boolean {
            if (sortXml == null) return false
            val videos = sortXml.videoList
            return videos != null && videos.isNotEmpty()
        }

        private fun hasActionVideo(videos: List<Movie.Video>?): Boolean {
            if (videos == null) return false
            for (video in videos) {
                if (video.action != null) return true
            }
            return false
        }

        private fun shouldBypassSortCache(sourceKey: String, sourceBean: SourceBean?): Boolean {
            return isFirstSource(sourceKey) && isDoubanSource(sourceBean)
        }

        private fun isFirstSource(sourceKey: String): Boolean {
            val sources = ApiConfig.get().sourceBeanList
            if (sources.isEmpty()) return false
            val first = sources[0] ?: return false
            return sourceKey == first.key
        }

        private fun isDoubanSource(sourceBean: SourceBean?): Boolean {
            if (sourceBean == null) return false
            return containsDouban(sourceBean.key) ||
                    containsDouban(sourceBean.name) ||
                    containsDouban(sourceBean.api) ||
                    containsDouban(sourceBean.ext)
        }

        private fun containsDouban(value: String?): Boolean {
            if (TextUtils.isEmpty(value)) return false
            val v = value ?: return false
            val lower = v.lowercase(Locale.getDefault())
            return lower.contains("douban") || v.contains("豆瓣")
        }

        private fun syncDoubanHistory(sourceBean: SourceBean?, categoryId: String?, page: Int) {
            if (page != 1 || "guess_you_like" != categoryId || !isDoubanSource(sourceBean)) return
            try {
                val app = App.getInstance()
                val preferences = app.getSharedPreferences(app.packageName + "_preferences", Context.MODE_PRIVATE)
                val previous = preferences.getString("historyvodname", "")
                val names = ArrayList<String>()
                // JAR 按每页一个历史片名生成推荐，第一页同步后保持分页顺序。
                for (record in AppDataManager.get().getVodRecordDao().getAll(Int.MAX_VALUE)) {
                    if (names.size >= 10) break
                    val dataJson = record.dataJson
                    if (TextUtils.isEmpty(dataJson)) continue
                    try {
                        val name = JSONObject(dataJson ?: "").optString("name", "").trim()
                        if (!TextUtils.isEmpty(name) && !names.contains(name)) names.add(name)
                    } catch (ignored: JSONException) {
                    }
                }
                // 保留 JAR 自己记录的片名，本机没有播放记录时也可继续使用。
                if (!TextUtils.isEmpty(previous)) {
                    try {
                        val history = JSONArray(previous ?: "")
                        for (i in 0 until history.length()) {
                            if (names.size >= 10) break
                            val name = history.optString(i, "").trim()
                            if (!TextUtils.isEmpty(name) && !names.contains(name)) names.add(name)
                        }
                    } catch (ignored: JSONException) {
                    }
                }
                if (names.isNotEmpty()) {
                    val history = JSONArray(names).toString()
                    if (history != previous) preferences.edit().putString("historyvodname", history).apply()
                }
                LOG.i("echo-douban-history--count=" + names.size)
            } catch (e: Exception) {
                LOG.e("echo-douban-history-error--" + e.message)
            }
        }
    }

    private fun postSortResult(sourceKey: String, sortXml: AbsSortXml?) {
        var data = sortXml
        if (data == null) {
            data = AbsSortXml()
        }
        sortResult.postValue(attachSortSource(sourceKey, data))
    }

    // homeContent
    fun getSort(sourceKey: String?) {
        if (sourceKey == null) {
            sortResult.postValue(AbsSortXml())
            return
        }
        val key = sourceKey

        // 优先检查缓存
        val sourceBean: SourceBean? = ApiConfig.get().getSource(key)
        if (sourceBean == null) {
            LOG.i("echo--getSort-source-null--" + key)
            postSortResult(key, null)
            return
        }
        val bean = sourceBean
        if (bean.name.length <= 3 && bean.name.endsWith("搜")) {
            postSortResult(key, null)
            return
        }

        if (!shouldBypassSortCache(key, bean)) {
            val cached = sortCache[key]
            if (cached != null) {
                val homeRec: Int = Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC)
                val videos = cached.videoList
                val shouldUseCache = (homeRec != 1) || (videos != null && videos.isNotEmpty())
                if (shouldUseCache) {
                    attachSortSource(key, cached)
                    postSortResult(key, cached)
                    return
                }
            }
        }

        // 内存缓存未命中：先用磁盘缓存出内容，再静默拉网络刷新
        if (shouldBypassSortCache(key, bean)) {
            requestSortNetwork(key, bean, false)
            return
        }
        cacheIoPool.execute {
            val cachedSort = SourceDiskCache.loadSort(key)
            var usable = false
            if (cachedSort != null && !cachedSort.classes?.sortList.isNullOrEmpty()) {
                val homeRec: Int = Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC)
                val videos = cachedSort.videoList
                if (homeRec != 1 || (videos != null && videos.isNotEmpty())) {
                    usable = true
                    cachedSort.fromCache = true
                    postSortResult(key, cachedSort)
                }
            }
            requestSortNetwork(key, bean, usable)
        }
    }

    /** 真正请求站点首页内容；hasCache 表示已经先给出磁盘缓存，失败时不清空已有内容；silent 用于站点预取，不上屏 */
    private fun requestSortNetwork(key: String, bean: SourceBean, hasCache: Boolean, silent: Boolean = false) {
        fun emit(data: AbsSortXml?) {
            if (!silent) postSortResult(key, data)
        }

        fun fail() {
            if (!hasCache && !silent) postSortResult(key, null)
        }

        // 已有缓存时缩短等待：站点慢就继续用缓存展示
        val sortTimeout = if (hasCache || silent) 15L else 30L

        val type = bean.type
        if (type == 3) {
            val waitResponse = Runnable {
                // 首页内容与 JAR 并行加载时，先等主 JAR 就绪，避免拿到空 Spider 直接失败
                ApiConfig.get().awaitMainJar(sortTimeout * 1000L)
                val homeJson = callWithTimeout("getSort:" + bean.key, sortTimeout, Callable<String?> {
                    val sp = ApiConfig.get().getCSP(bean)
                    sp.homeContent(true)
                })
                if (homeJson != null) {
                    val sortDataXml = sortJson(sortResult, homeJson)
                    attachSortSource(key, sortDataXml)
                    if (sortDataXml != null && Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC) == 1) {
                        val resultSortXml = sortDataXml
                        val absXml = json(null, homeJson, bean.key)
                        val videoList = absXml?.movie?.videoList
                        if (absXml != null && videoList != null && videoList.isNotEmpty()) {
                            resultSortXml.videoList = videoList
                            emit(resultSortXml)
                            cacheSort(key, resultSortXml)
                        } else {
                            getHomeRecList(bean, null, object : HomeRecCallback {
                                override fun done(videos: List<Movie.Video>?) {
                                    resultSortXml.videoList = videos
                                    emit(resultSortXml)
                                    cacheSort(key, resultSortXml)
                                }
                            })
                        }
                    } else {
                        emit(sortDataXml)
                        cacheSort(key, sortDataXml)
                    }
                } else {
                    fail()
                }
            }
            httpPrepareThreadPool.execute(waitResponse)
        } else if (type == 0 || type == 1) {
            OkGo.get<String>(bean.api)
                .tag(bean.key + "_sort")
                .execute(object : AbsCallback<String>() {
                    override fun convertResponse(response: okhttp3.Response): String {
                        val body = response.body()
                        return if (body != null) {
                            body.string()
                        } else {
                            throw IllegalStateException("网络请求错误")
                        }
                    }

                    override fun onSuccess(response: Response<String>) {
                        val body = response.body() ?: run {
                            fail()
                            return
                        }
                        // 首页分类 / 推荐解析放到后台，避免大 JSON / XML 阻塞主线程
                        spCallPool.execute {
                            val data: AbsSortXml? = if (type == 0) {
                                sortXml(sortResult, body)
                            } else {
                                sortJson(sortResult, body)
                            }
                            attachSortSource(key, data)
                            val list = data?.list
                            val videoList = list?.videoList
                            if (data != null && Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC) == 1 && videoList != null && videoList.isNotEmpty()) {
                                val resultSortXml = data
                                val ids = ArrayList<String>()
                                for (vod in videoList) {
                                    ids.add(vod.id ?: "")
                                }
                                getHomeRecList(bean, ids, object : HomeRecCallback {
                                    override fun done(videos: List<Movie.Video>?) {
                                        resultSortXml.videoList = videos
                                        emit(resultSortXml)
                                        cacheSort(key, resultSortXml)
                                    }
                                })
                            } else {
                                emit(data)
                                cacheSort(key, data)
                            }
                        }
                    }

                    override fun onError(response: Response<String>) {
                        super.onError(response)
                        fail()
                    }
                })
        } else if (type == 4) {
            httpPrepareThreadPool.execute(Runnable {
            val extend = getFixUrl(bean.ext)
            if (URLEncoder.encode(extend).length < 1000) {
                val request = OkGo.get<String>(bean.api)
                    .tag(bean.key + "_sort")
                    .params("filter", "true")
                // 当 extend 不为空且非空字符串时添加参数
                if (!extend.isEmpty()) {
                    request.params("extend", extend)
                }
                request.execute(object : AbsCallback<String>() {
                    override fun convertResponse(response: okhttp3.Response): String {
                        val body = response.body()
                        return if (body != null) {
                            body.string()
                        } else {
                            throw IllegalStateException("网络请求错误")
                        }
                    }

                    override fun onSuccess(response: Response<String>) {
                        val jsonBody = response.body()
                        if (jsonBody != null) {
                            spCallPool.execute {
                                val data = sortJson(sortResult, jsonBody)
                                attachSortSource(key, data)
                                if (data != null && Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC) == 1) {
                                    val resultSortXml = data
                                    val absXml = json(null, jsonBody, bean.key)
                                    val movie = absXml?.movie
                                    val videoList = movie?.videoList
                                    if (absXml != null && movie != null && videoList != null && videoList.isNotEmpty()) {
                                        resultSortXml.videoList = videoList
                                        emit(resultSortXml)
                                        cacheSort(key, resultSortXml)
                                    } else {
                                        getHomeRecList(bean, null, object : HomeRecCallback {
                                            override fun done(videos: List<Movie.Video>?) {
                                                resultSortXml.videoList = videos
                                                emit(resultSortXml)
                                                cacheSort(key, resultSortXml)
                                            }
                                        })
                                    }
                                } else {
                                    emit(data)
                                    cacheSort(key, data)
                                }
                            }
                        } else {
                            fail()
                        }
                    }

                    override fun onError(response: Response<String>) {
                        super.onError(response)
                        fail()
                    }
                })
            } else {
                try {
                    val params = HashMap<String, String>()
                    params["filter"] = "true"
                    if (!extend.isEmpty()) {
                        params["extend"] = extend
                    }
                    RemoteTVBox.post(bean.api, params, object : okhttp3.Callback {
                        override fun onFailure(call: okhttp3.Call, e: IOException) {
                            fail()
                        }

                        override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                            val body = response.body() ?: return
                            val jsonBody = body.string()
                            val data = sortJson(sortResult, jsonBody)
                            attachSortSource(key, data)
                            if (data != null && Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC) == 1) {
                                val resultSortXml = data
                                val absXml = json(null, jsonBody, bean.key)
                                val movie = absXml?.movie
                                val videoList = movie?.videoList
                                if (absXml != null && movie != null && videoList != null && videoList.isNotEmpty()) {
                                    resultSortXml.videoList = videoList
                                    emit(resultSortXml)
                                    cacheSort(key, resultSortXml)
                                }
                            } else {
                                emit(data)
                                cacheSort(key, data)
                            }
                        }
                    })
                } catch (ignored: Exception) {
                    fail()
                }
            }
            })
        } else {
            fail()
        }
    }

    /** 站点切换弹窗打开时预取目标站点首页内容：选中后直接命中内存缓存，立即出内容 */
    fun prefetchSort(sourceKey: String?) {
        if (sourceKey.isNullOrEmpty()) return
        val bean: SourceBean? = ApiConfig.get().getSource(sourceKey)
        if (bean == null) return
        if (bean.name.length <= 3 && bean.name.endsWith("搜")) return
        val cached = try {
            sortCache[sourceKey]
        } catch (_: Throwable) {
            null
        }
        if (cached != null) return
        requestSortNetwork(sourceKey, bean, false, true)
    }

    // categoryContent（兼容旧调用：隐式使用首页源）
    fun getList(sortData: MovieSort.SortData?, page: Int) {
        val home: SourceBean? = ApiConfig.get().getHomeSourceBean()
        getList(home?.key, sortData, page)
    }

    /** 指定 sourceKey 拉取分类列表，供跨源场景（如短剧模块）使用。 */
    fun getList(sourceKey: String?, sortData: MovieSort.SortData?, page: Int, silent: Boolean = false) {
        if (sortData == null) {
            LOG.i("echo-getList-sortData-null")
            listResult.postValue(null)
            return
        }
        val sortDataValue = sortData
        val sourceBean: SourceBean? = ApiConfig.get().getSource(sourceKey)
        if (sourceBean == null) {
            LOG.i("echo-getList-source-null--" + sourceKey)
            listResult.postValue(null)
            return
        }
        val bean = sourceBean
        val beanKey = bean.key
        val type = bean.type
        val requestId = if (silent) -1 else listRequestSeq.incrementAndGet()
        val cacheKey = if (page == 1) listCacheKey(bean, sortDataValue) else null
        val netPosted = AtomicBoolean(false)
        if (cacheKey != null && !silent) {
            // 第一页先用磁盘缓存上屏，网络结果回来再静默替换
            cacheIoPool.execute {
                val cachedBody = SourceDiskCache.loadList(cacheKey) ?: return@execute
                if (listRequestSeq.get() != requestId || netPosted.get()) return@execute
                spCallPool.execute(Runnable {
                    if (listRequestSeq.get() == requestId && !netPosted.get()) {
                        if (type == 0) {
                            xml(listResult, cachedBody, beanKey, "", true)
                        } else {
                            json(listResult, cachedBody, beanKey, "", true)
                        }
                    }
                })
            }
        }
        if (type == 3) {
            listThreadPool.execute(Runnable {
                val timeout = if (silent) 10L else bean.getPlayTimeoutSeconds().toLong()
                val jsonStr = callWithTimeout("getList:" + beanKey, timeout, Callable<String?> {
                    val sp = ApiConfig.get().getCSP(bean)
                    syncDoubanHistory(bean, sortDataValue.id, page)
                    sp.categoryContent(sortDataValue.id, page.toString(), true, sortDataValue.filterSelect)
                })
                if (jsonStr != null) {
                    netPosted.set(true)
                    cacheListBody(cacheKey, jsonStr)
                    if (!silent) json(listResult, jsonStr, beanKey)
                } else {
                    netPosted.set(true)
                    if (!silent) listResult.postValue(null)
                }
            })
        } else if (type == 0 || type == 1) {
            OkGo.get<String>(bean.api)
                .tag(bean.api)
                .params("ac", if (type == 0) "videolist" else "detail")
                .params("t", sortDataValue.id)
                .params("pg", page)
                .params(sortDataValue.filterSelect)
                .params(
                    "f",
                    if (sortDataValue.filterSelect == null || sortDataValue.filterSelect.size <= 0) "" else JSONObject(
                        @Suppress("UNCHECKED_CAST")
                        (sortDataValue.filterSelect as MutableMap<Any?, Any?>)
                    ).toString()
                )
                .execute(object : AbsCallback<String>() {

                    override fun convertResponse(response: okhttp3.Response): String {
                        val body = response.body()
                        return if (body != null) {
                            body.string()
                        } else {
                            throw IllegalStateException("网络请求错误")
                        }
                    }

                    override fun onSuccess(response: Response<String>) {
                        val body = response.body() ?: return
                        netPosted.set(true)
                        cacheListBody(cacheKey, body)
                        if (silent) return
                        // 解析放到后台线程，避免 XML / JSON 解析阻塞主线程
                        spCallPool.execute {
                            if (type == 0) {
                                xml(listResult, body, beanKey)
                            } else {
                                json(listResult, body, beanKey)
                            }
                        }
                    }

                    override fun onError(response: Response<String>) {
                        super.onError(response)
                        netPosted.set(true)
                        if (!silent) listResult.postValue(null)
                    }
                })
        } else if (type == 4) {
            httpPrepareThreadPool.execute(Runnable {
                var ext = ""
                val extend = getFixUrl(bean.ext)
                if (sortDataValue.filterSelect.isNotEmpty()) {
                    val selectExt = JSONObject(@Suppress("UNCHECKED_CAST") (sortDataValue.filterSelect as MutableMap<Any?, Any?>)).toString()
                    ext = Base64.encodeToString(selectExt.toByteArray(Charsets.UTF_8), Base64.DEFAULT or Base64.NO_WRAP)
                } else {
                    ext = Base64.encodeToString("{}".toByteArray(Charsets.UTF_8), Base64.DEFAULT or Base64.NO_WRAP)
                }

                val request = OkGo.get<String>(bean.api)
                    .tag(bean.api)
                    .params("ac", "detail")
                    .params("filter", "true")
                    .params("t", sortDataValue.id)
                    .params("pg", page)
                    .params("ext", ext)
                if (extend.isNotEmpty()) {
                    request.params("extend", extend)
                }
                request.execute(object : AbsCallback<String>() {
                    override fun convertResponse(response: okhttp3.Response): String {
                        try {
                            val body = response.body()
                            return if (body != null) {
                                body.string()
                            } else {
                                throw IllegalStateException("网络请求错误，response body 为 null")
                            }
                        } catch (e: Exception) {
                            LOG.i("echo-list: convertResponse error" + e.message)
                            throw e
                        }
                    }

                    override fun onSuccess(response: Response<String>) {
                        val jsonBody = response.body() ?: return
                        netPosted.set(true)
                        cacheListBody(cacheKey, jsonBody)
                        if (silent) return
                        spCallPool.execute { json(listResult, jsonBody, beanKey) }
                    }

                    override fun onError(response: Response<String>) {
                        super.onError(response)
                        netPosted.set(true)
                        if (!silent) listResult.postValue(null)
                    }
                })
            })
        } else {
            netPosted.set(true)
            if (!silent) listResult.postValue(null)
        }
    }

    /** 分类列表第一页的磁盘缓存键：站点 + 分类 + 筛选条件（翻页不缓存） */
    private fun listCacheKey(bean: SourceBean, sortData: MovieSort.SortData): String? {
        val tid = sortData.id
        if (TextUtils.isEmpty(tid)) return null
        if (shouldBypassSortCache(bean.key, bean)) return null
        val filter = sortData.filterSelect
        val filterSig = if (filter.isEmpty()) "" else filter.entries
            .sortedBy { it.key }
            .joinToString("&") { it.key + "=" + it.value }
        return bean.key + "|" + tid + "|" + filterSig
    }

    /** 把分类列表原始响应写入磁盘缓存，供下次进入时先上屏 */
    private fun cacheListBody(cacheKey: String?, raw: String?) {
        if (cacheKey.isNullOrEmpty() || raw.isNullOrEmpty()) return
        cacheIoPool.execute { SourceDiskCache.saveList(cacheKey, raw) }
    }

    /** 预取下一个分类的第一页写入磁盘缓存（不上屏），切到该分类时直接命中缓存 */
    fun prefetchList(sourceKey: String?, sortData: MovieSort.SortData?) {
        if (sortData == null) return
        val bean = ApiConfig.get().getSource(sourceKey) ?: return
        val cacheKey = listCacheKey(bean, sortData) ?: return
        cacheIoPool.execute {
            if (SourceDiskCache.hasFreshList(cacheKey)) return@execute
            getList(sourceKey, sortData, 1, true)
        }
    }

    /** Loads a folder/category for a specific source (used by inline search folders). */
    fun getList(sourceKey: String?, id: String?) {
        listRequestSeq.incrementAndGet()
        val sourceBean: SourceBean? = ApiConfig.get().getSource(sourceKey)
        if (sourceBean == null || TextUtils.isEmpty(id)) {
            listResult.postValue(null)
            return
        }
        val bean = sourceBean
        val folderId = id ?: ""
        val type = bean.type
        if (type == 3) {
            listThreadPool.execute(Runnable {
                val jsonStr = callWithTimeout("getList:" + bean.key, bean.getPlayTimeoutSeconds().toLong(), Callable<String?> {
                    val sp = ApiConfig.get().getCSP(bean)
                    syncDoubanHistory(bean, folderId, 1)
                    sp.categoryContent(folderId, "1", true, HashMap<String, String>())
                })
                if (jsonStr != null) {
                    json(listResult, jsonStr, bean.key)
                } else {
                    listResult.postValue(null)
                }
            })
        } else if (type == 0 || type == 1) {
            OkGo.get<String>(bean.api)
                .tag(bean.key + "_folder")
                .params("ac", if (type == 0) "videolist" else "detail")
                .params("t", folderId)
                .params("pg", 1)
                .execute(object : AbsCallback<String>() {
                    override fun convertResponse(response: okhttp3.Response): String {
                        val body = response.body()
                        if (body != null) return body.string()
                        throw IllegalStateException("网络请求错误")
                    }

                    override fun onSuccess(response: Response<String>) {
                        val body = response.body() ?: return
                        spCallPool.execute {
                            if (type == 0) xml(listResult, body, bean.key) else json(listResult, body, bean.key)
                        }
                    }

                    override fun onError(response: Response<String>) {
                        super.onError(response)
                        listResult.postValue(null)
                    }
                })
        } else if (type == 4) {
            httpPrepareThreadPool.execute(Runnable {
                val extend = getFixUrl(bean.ext)
                val request = OkGo.get<String>(bean.api)
                    .tag(bean.key + "_folder")
                    .params("ac", "detail")
                    .params("filter", "true")
                    .params("t", folderId)
                    .params("pg", 1)
                    .params("ext", Base64.encodeToString("{}".toByteArray(Charsets.UTF_8), Base64.DEFAULT or Base64.NO_WRAP))
                if (!TextUtils.isEmpty(extend)) request.params("extend", extend)
                request.execute(object : AbsCallback<String>() {
                    override fun convertResponse(response: okhttp3.Response): String {
                        val body = response.body()
                        if (body != null) return body.string()
                        throw IllegalStateException("网络请求错误")
                    }

                    override fun onSuccess(response: Response<String>) {
                        val body = response.body() ?: return
                        spCallPool.execute { json(listResult, body, bean.key) }
                    }

                    override fun onError(response: Response<String>) {
                        super.onError(response)
                        listResult.postValue(null)
                    }
                })
            })
        } else {
            listResult.postValue(null)
        }
    }

    private interface HomeRecCallback {
        fun done(videos: List<Movie.Video>?)
    }

    //    homeVideoContent
    private fun getHomeRecList(sourceBean: SourceBean, ids: ArrayList<String>?, callback: HomeRecCallback) {
        val type = sourceBean.type
        if (type == 3) {
            val waitResponse = Runnable {
                val homeJson = callWithTimeout("getHomeRec:" + sourceBean.key, 20L, Callable<String?> {
                    val sp = ApiConfig.get().getCSP(sourceBean)
                    sp.homeVideoContent()
                })
                if (homeJson != null) {
                    val absXml = json(null, homeJson, sourceBean.key)
                    val movie = absXml?.movie
                    val videoList = movie?.videoList
                    if (absXml != null && movie != null && videoList != null) {
                        callback.done(videoList)
                    } else {
                        callback.done(null)
                    }
                } else {
                    callback.done(null)
                }
            }
            spThreadPool.execute(waitResponse)
        } else if (type == 0 || type == 1) {
            OkGo.get<String>(sourceBean.api)
                .tag("detail")
                .params("ac", if (sourceBean.type == 0) "videolist" else "detail")
                .params("ids", TextUtils.join(",", ids ?: ArrayList<String>()))
                .execute(object : AbsCallback<String>() {

                    override fun convertResponse(response: okhttp3.Response): String {
                        val body = response.body()
                        return if (body != null) {
                            body.string()
                        } else {
                            throw IllegalStateException("网络请求错误")
                        }
                    }

                    override fun onSuccess(response: Response<String>) {
                        val body = response.body() ?: run {
                            callback.done(null)
                            return
                        }
                        spCallPool.execute {
                            val absXml: AbsXml? = if (sourceBean.type == 0) {
                                xml(null, body, sourceBean.key)
                            } else {
                                json(null, body, sourceBean.key)
                            }
                            val movie = absXml?.movie
                            val videoList = movie?.videoList
                            if (absXml != null && movie != null && videoList != null) {
                                callback.done(videoList)
                            } else {
                                callback.done(null)
                            }
                        }
                    }

                    override fun onError(response: Response<String>) {
                        super.onError(response)
                        callback.done(null)
                    }
                })
        } else {
            callback.done(null)
        }
    }

    // detailContent
    fun getDetail(sourceKey: String, urlid: String?) {
        getDetail(sourceKey, urlid, false)
    }

    fun getDetail(sourceKey: String, urlid: String?, fallback: Boolean) {
        var targetSourceKey = sourceKey
        var targetUrlId = urlid ?: return
        if (targetUrlId.startsWith("push://") && ApiConfig.get().getSource(PUSH_AGENT) != null) {
            var pushUrl = targetUrlId.substring(7)
            if (pushUrl.startsWith("b64:")) {
                try {
                    pushUrl = String(
                        Base64.decode(pushUrl.substring(4), Base64.DEFAULT or Base64.URL_SAFE or Base64.NO_WRAP),
                        charset("UTF-8")
                    )
                } catch (e: UnsupportedEncodingException) {
                    e.printStackTrace()
                }
            } else {
                pushUrl = URLDecoder.decode(pushUrl)
            }
            targetSourceKey = if (isCastPushUrl(pushUrl)) PUSH_FALLBACK else PUSH_AGENT
            targetUrlId = pushUrl
        } else if (PUSH_AGENT == targetSourceKey && isCastPushUrl(targetUrlId)) {
            targetSourceKey = PUSH_FALLBACK
        }
        val id = targetUrlId

        val sourceBean: SourceBean? = ApiConfig.get().getSource(targetSourceKey)
        if (isPushFallback(targetSourceKey, sourceBean)) {
            detailResult.postValue(createPushDetail(targetUrlId, targetSourceKey))
            return
        }
        val bean = sourceBean!!
        val type = bean.type
        val cacheKey = detailCacheKey(bean.key, id)
        if (type == 3) {
            // 预取或上次访问的详情原始响应命中时直接解析，省去一次网络请求
            val cached = getCachedDetail(cacheKey)
            if (cached != null) {
                spCallPool.execute { json(detailResult, cached, bean.key) }
                return
            }
            val future = startSpiderDetailFetch(bean, id)
            detailThreadPool.execute(Runnable {
                val raw = awaitSpiderDetail(future, if (fallback) 6L else 30L)
                json(detailResult, raw, bean.key)
            })
        } else if (type == 0 || type == 1 || type == 4) {
            val cached = getCachedDetail(cacheKey)
            if (cached != null) {
                spCallPool.execute {
                    if (type == 0) xml(detailResult, cached, bean.key) else json(detailResult, cached, bean.key)
                }
                return
            }
            detailThreadPool.execute(Runnable {
                val extend = if (fallback) getFixUrl(bean.ext, 6L) else getFixUrl(bean.ext)
                val request = OkGo.get<String>(bean.api)
                    .tag("detail")
                    .params("ac", if (type == 0) "videolist" else "detail")
                    .params("ids", id)
                // 当 extend 不为空且非空字符串时添加参数
                if (!extend.isEmpty()) {
                    request.params("extend", extend)
                }
                request.execute(object : AbsCallback<String>() {

                    override fun convertResponse(response: okhttp3.Response): String {
                        val body = response.body()
                        return if (body != null) {
                            body.string()
                        } else {
                            throw IllegalStateException("网络请求错误")
                        }
                    }

                    override fun onSuccess(response: Response<String>) {
                        val body = response.body() ?: return
                        putCachedDetail(cacheKey, body)
                        // 解析放到后台线程，避免阻塞详情页主线程
                        spCallPool.execute {
                            if (type == 0) {
                                xml(detailResult, body, bean.key)
                            } else {
                                LOG.i(body)
                                json(detailResult, body, bean.key)
                            }
                        }
                    }

                    override fun onError(response: Response<String>) {
                        super.onError(response)
                        json(detailResult, "", bean.key)
                    }
                })
            })
        } else {
            val data = AbsXml()
            data.sourceKey = targetSourceKey
            detailResult.postValue(data)
        }
    }

    fun action(sourceKey: String?, action: String?) {
        val sourceBean: SourceBean? = ApiConfig.get().getSource(sourceKey)
        if (sourceBean == null || action == null) {
            actionResult.postValue(null)
            return
        }
        val bean = sourceBean
        val actionCmd = action
        if (bean.type == 3) {
            spThreadPool.execute(Runnable {
                try {
                    val sp = ApiConfig.get().getCSP(bean)
                    val jsonStr = sp.action(actionCmd)
                    actionResult.postValue(if (TextUtils.isEmpty(jsonStr)) null else JSONObject(jsonStr))
                } catch (th: Throwable) {
                    th.printStackTrace()
                    actionResult.postValue(null)
                }
            })
        } else {
            actionResult.postValue(null)
        }
    }

    // searchContent
    fun getSearch(sourceKey: String, wd: String) {
        getSearch(sourceKey, wd, "")
    }

    fun getSearch(sourceKey: String, wd: String, searchToken: String) {
        getSearch(sourceKey, wd, searchToken, searchResult, "search")
    }

    fun getDetailFallbackSearch(sourceKey: String, wd: String, searchToken: String) {
        getSearch(sourceKey, wd, searchToken, detailFallbackSearchResult, "detail_fallback_search")
    }

    private fun getSearch(
        sourceKey: String,
        wd: String,
        searchToken: String,
        result: MutableLiveData<AbsXml?>,
        requestTag: String
    ) {
        val sourceBean: SourceBean? = ApiConfig.get().getSource(sourceKey)
        if (sourceBean == null) {
            postEmptySearchResult(result, sourceKey, searchToken)
            return
        }
        val bean = sourceBean
        val type = bean.type
        if (type == 3) {
            val search = callWithTimeout("getSearch:" + bean.key, bean.getPlayTimeoutSeconds().toLong(), Callable<String?> {
                val sp = ApiConfig.get().getCSP(bean)
                sp.searchContent(wd, false)
            })
            if (!TextUtils.isEmpty(search)) {
                json(result, search, bean.key, searchToken)
            } else {
                json(result, "", bean.key, searchToken)
            }
        } else if (type == 0 || type == 1) {
            val request = OkGo.get<String>(bean.api)
                .params("wd", wd)
            if (type == 1) {
                request.params("ac", "detail")
            }
            request.tag(requestTag)
                .execute(object : AbsCallback<String>() {
                    override fun convertResponse(response: okhttp3.Response): String {
                        val body = response.body()
                        return if (body != null) {
                            body.string()
                        } else {
                            throw IllegalStateException("网络请求错误")
                        }
                    }

                    override fun onSuccess(response: Response<String>) {
                        val body = response.body() ?: return
                        spCallPool.execute {
                            if (type == 0) {
                                xml(result, body, bean.key, searchToken)
                            } else {
                                json(result, body, bean.key, searchToken)
                            }
                        }
                    }

                    override fun onError(response: Response<String>) {
                        super.onError(response)
                        postEmptySearchResult(result, bean.key, searchToken)
                    }
                })
        } else if (type == 4) {
            val searchWd = wd
            httpPrepareThreadPool.execute(Runnable {
                val extend = getFixUrlDirect(bean.ext)
                var queryWd = searchWd
                try {
                    queryWd = URLEncoder.encode(queryWd, "UTF-8")
                } catch (e: UnsupportedEncodingException) {
                    e.printStackTrace()
                }

                val request = OkGo.get<String>(bean.api)
                    .tag(requestTag)
                    .params("wd", queryWd)
                    .params("ac", "detail")
                    .params("quick", "false")
                // 当 extend 不为空且非空字符串时添加参数
                if (!extend.isEmpty()) {
                    request.params("extend", extend)
                }
                request.execute(object : AbsCallback<String>() {
                    override fun convertResponse(response: okhttp3.Response): String {
                        val body = response.body()
                        return if (body != null) {
                            body.string()
                        } else {
                            LOG.i("echo-t4 search-网络请求错误")
                            throw IllegalStateException("网络请求错误")
                        }
                    }

                    override fun onSuccess(response: Response<String>) {
                        val jsonBody = response.body() ?: return
                        spCallPool.execute { json(result, jsonBody, bean.key, searchToken) }
                    }

                    override fun onError(response: Response<String>) {
                        LOG.i("echo-t4 search-onError")
                        super.onError(response)
                        postEmptySearchResult(result, bean.key, searchToken)
                    }
                })
            })
        } else {
            postEmptySearchResult(result, bean.key, searchToken)
        }
    }

    // searchContent
    fun getQuickSearch(sourceKey: String, wd: String) {
        getQuickSearch(sourceKey, wd, "")
    }

    fun getQuickSearch(sourceKey: String, wd: String, searchToken: String) {
        val sourceBean: SourceBean? = ApiConfig.get().getSource(sourceKey)
        if (sourceBean == null) {
            postEmptySearchResult(quickSearchResult, sourceKey, searchToken)
            return
        }
        val bean = sourceBean
        val type = bean.type
        if (type == 3) {
            val search = callWithTimeout("getQuickSearch:" + bean.key, bean.getPlayTimeoutSeconds().toLong(), Callable<String?> {
                val sp = ApiConfig.get().getCSP(bean)
                sp.searchContent(wd, true)
            })
            if (!TextUtils.isEmpty(search)) {
                json(quickSearchResult, search, bean.key, searchToken)
            } else {
                postEmptySearchResult(quickSearchResult, bean.key, searchToken)
            }
        } else if (type == 0 || type == 1) {
            val request = OkGo.get<String>(bean.api)
                .params("wd", wd)
            if (type == 1) {
                request.params("ac", "detail")
            }
            request.tag("quick_search")
                .execute(object : AbsCallback<String>() {
                    override fun convertResponse(response: okhttp3.Response): String {
                        val body = response.body()
                        return if (body != null) {
                            body.string()
                        } else {
                            throw IllegalStateException("网络请求错误")
                        }
                    }

                    override fun onSuccess(response: Response<String>) {
                        val body = response.body() ?: return
                        spCallPool.execute {
                            if (type == 0) {
                                xml(quickSearchResult, body, bean.key, searchToken)
                            } else {
                                json(quickSearchResult, body, bean.key, searchToken)
                            }
                        }
                    }

                    override fun onError(response: Response<String>) {
                        super.onError(response)
                        postEmptySearchResult(quickSearchResult, bean.key, searchToken)
                    }
                })
        } else if (type == 4) {
            val searchWd = wd
            httpPrepareThreadPool.execute(Runnable {
                val extend = getFixUrlDirect(bean.ext)

                val request = OkGo.get<String>(bean.api)
                    .tag("search")
                    .params("wd", searchWd)
                    .params("ac", "detail")
                    .params("quick", "true")
                // 当 extend 不为空且非空字符串时添加参数
                if (!extend.isEmpty()) {
                    request.params("extend", extend)
                }
                request.execute(object : AbsCallback<String>() {
                    override fun convertResponse(response: okhttp3.Response): String {
                        val body = response.body()
                        return if (body != null) {
                            body.string()
                        } else {
                            throw IllegalStateException("网络请求错误")
                        }
                    }

                    override fun onSuccess(response: Response<String>) {
                        val jsonBody = response.body() ?: return
                        spCallPool.execute {
                            LOG.i(jsonBody)
                            json(quickSearchResult, jsonBody, bean.key, searchToken)
                        }
                    }

                    override fun onError(response: Response<String>) {
                        super.onError(response)
                        postEmptySearchResult(quickSearchResult, bean.key, searchToken)
                    }
                })
            })
        } else {
            postEmptySearchResult(quickSearchResult, bean.key, searchToken)
        }
    }

    // playerContent
    fun getPlay(
        sourceKey: String?,
        playFlag: String?,
        progressKey: String?,
        url: String?,
        subtitleKey: String?
    ) {
        val requestSeq = playRequestSeq.incrementAndGet()
        val sourceBean: SourceBean? = ApiConfig.get().getSource(sourceKey)
        val pushFallback = isPushFallback(sourceKey, sourceBean)
        val pushUrl = if (pushFallback) parsePushUrl(url) else createPushUrl(url)
        val requestUrl = pushUrl.url
        if (pushFallback) {
            postPlayResult(requestSeq, createPushPlayResult(url, pushUrl, progressKey, subtitleKey, playFlag))
            return
        }
        val bean = sourceBean ?: run {
            // 音乐等场景可能传入非站点源 key，找不到源时直接返回，避免空指针崩溃
            LOG.i("echo--getPlay--unknown sourceKey:$sourceKey")
            return
        }
        val type = bean.type
        if (type == 3) {
            // 起播走独立线程池，避免被列表 / 详情 / 搜索请求排队阻塞
            playThreadPool.execute(Runnable {
                val jsonStr = callWithTimeout("getPlay:" + bean.key, bean.getPlayTimeoutSeconds().toLong(), Callable<String?> {
                    val sp = ApiConfig.get().getCSP(bean)
                    if (TextUtils.isEmpty(requestUrl)) return@Callable ""
                    try {
                        LOG.i("echo--getPlay--id: " + requestUrl)
                        sp.playerContent(playFlag, requestUrl, ApiConfig.get().getVipParseFlags())
                    } catch (e: Exception) {
                        LOG.i("echo--getPlay--error: " + e.message)
                        ""
                    }
                })
                LOG.i("echo--getPlay--result:" + jsonStr)
                if (!TextUtils.isEmpty(jsonStr)) {
                    try {
                        val result = normalizePlayerResult(JSONObject(jsonStr))!!
                        result.put("key", url)
                        mergePushHeaders(result, pushUrl)
                        result.put("proKey", progressKey)
                        result.put("subtKey", subtitleKey)
                        if (!result.has("flag")) result.put("flag", playFlag)
                        if (TextUtils.isEmpty(result.optString("url", "")) && shouldDirectPlay(bean, requestUrl)) {
                            postPlayResult(
                                requestSeq,
                                createDirectPlayResult(url, pushUrl, progressKey, subtitleKey, playFlag)
                            )
                        } else {
                            postPlayResult(requestSeq, result)
                        }
                    } catch (e: Exception) {
                        LOG.i("echo--getPlay--error: " + e.message)
                        postPlayResult(requestSeq, null)
                    }
                } else {
                    postPlayResult(requestSeq, null)
                }
            })
        } else if (type == 0 || type == 1) {
            val result = JSONObject()
            try {
                result.put("key", url)
                val playUrl = bean.playerUrl.trim()
                if (DefaultConfig.isVideoFormat(requestUrl) && playUrl.isEmpty()) {
                    result.put("parse", 0)
                    result.put("url", requestUrl)
                } else {
                    result.put("parse", 1)
                    result.put("url", requestUrl)
                }
                mergePushHeaders(result, pushUrl)
                result.put("proKey", progressKey)
                result.put("subtKey", subtitleKey)
                result.put("playUrl", playUrl)
                result.put("flag", playFlag)
                postPlayResult(requestSeq, result)
            } catch (th: Throwable) {
                th.printStackTrace()
                postPlayResult(requestSeq, null)
            }
        } else if (type == 4) {
            playThreadPool.execute(Runnable {
                val extend = getFixUrl(bean.ext)
                val request = OkGo.get<String>(bean.api)
                    .tag("play")
                    .params("play", requestUrl)
                    .params("flag", playFlag)
                // 当 extend 不为空且非空字符串时添加参数
                if (!extend.isEmpty()) {
                    request.params("extend", extend)
                }
                request.execute(object : AbsCallback<String>() {
                    override fun convertResponse(response: okhttp3.Response): String {
                        val body = response.body()
                        return if (body != null) {
                            body.string()
                        } else {
                            throw IllegalStateException("网络请求错误")
                        }
                    }

                    override fun onSuccess(response: Response<String>) {
                        val jsonBody = response.body()
                        LOG.i(jsonBody)
                        try {
                            val result = normalizePlayerResult(JSONObject(jsonBody))!!
                            result.put("key", url)
                            mergePushHeaders(result, pushUrl)
                            result.put("proKey", progressKey)
                            result.put("subtKey", subtitleKey)
                            if (!result.has("flag")) result.put("flag", playFlag)
                            postPlayResult(requestSeq, result)
                        } catch (th: Throwable) {
                            th.printStackTrace()
                            postPlayResult(requestSeq, null)
                        }
                    }

                    override fun onError(response: Response<String>) {
                        super.onError(response)
                        postPlayResult(requestSeq, null)
                    }
                })
            })
        } else {
            postPlayResult(requestSeq, null)
        }
    }

    fun cancelPlayRequest() {
        playRequestSeq.incrementAndGet()
    }

    private fun shouldDirectPlay(sourceBean: SourceBean?, requestUrl: String?): Boolean {
        if (sourceBean == null) return false
        if (TextUtils.isEmpty(requestUrl)) return false
        val url = requestUrl ?: return false
        return url.startsWith("http://") || url.startsWith("https://")
    }

    private fun createDirectPlayResult(
        rawUrl: String?,
        pushUrl: PushUrl,
        progressKey: String?,
        subtitleKey: String?,
        playFlag: String?
    ): JSONObject? {
        try {
            val result = JSONObject()
            result.put("key", rawUrl)
            result.put("proKey", progressKey)
            result.put("subtKey", subtitleKey)
            result.put("flag", playFlag)
            result.put("parse", 0)
            result.put("jx", 0)
            result.put("url", pushUrl.url)
            mergePushHeaders(result, pushUrl)
            LOG.i("echo--getPlay--direct:" + pushUrl.url)
            return result
        } catch (th: Throwable) {
            th.printStackTrace()
            return null
        }
    }

    private fun normalizePlayerResult(result: JSONObject?): JSONObject? {
        if (result == null) return null
        try {
            val playUrl = result.optString("playUrl", "")
            var url = result.optString("url", "")
            if (TextUtils.isEmpty(url)) return result
            if (url.startsWith("[") && url.endsWith("]")) {
                val array = JSONArray(url)
                for (i in 0 until array.length()) {
                    val item = array.get(i)
                    if (item is String) {
                        var str = item
                        if (str.startsWith("proxy://")) {
                            str = DefaultConfig.checkReplaceProxy(str)
                            array.put(i, str)
                        } else if (str.startsWith("video://")) {
                            str = str.substring(8)
                            array.put(i, str)
                        }
                    }
                }
                result.put("url", array.toString())
                result.put("parse", 0)
                return result
            }
            if (url.startsWith("video://")) {
                url = url.substring(8)
                result.put("url", url)
                result.put("parse", 1)
            } else if (url.startsWith("proxy://")) {
                url = DefaultConfig.checkReplaceProxy(url)
                result.put("url", url)
                result.put("parse", 0)
            } else if (playUrl.isEmpty() &&
                DefaultConfig.isVideoFormat(url) &&
                !result.has("parse") &&
                !result.has("jx")
            ) {
                result.put("parse", 0)
            }
        } catch (th: Throwable) {
            th.printStackTrace()
        }
        return result
    }

    private fun isPushFallback(sourceKey: String?, sourceBean: SourceBean?): Boolean {
        return PUSH_FALLBACK == sourceKey ||
                (sourceBean != null && PUSH_AGENT == sourceBean.key && sourceBean.type == -1)
    }

    private fun isCastPushUrl(url: String?): Boolean {
        if (TextUtils.isEmpty(url)) return false
        val value = url ?: return false
        return value.contains(PUSH_HEADERS_MARKER)
    }

    private fun createPushDetail(url: String, sourceKey: String): AbsXml {
        val data = AbsXml()
        data.sourceKey = sourceKey
        val movie = Movie()
        val videos = ArrayList<Movie.Video>()
        val video = Movie.Video()
        video.id = url
        video.name = url
        video.type = "推送"
        video.sourceKey = sourceKey
        val urlBean = Movie.Video.UrlBean()
        val infoList = ArrayList<Movie.Video.UrlBean.UrlInfo>()
        video.urlBean = urlBean
        urlBean.infoList = infoList
        val urlInfo = Movie.Video.UrlBean.UrlInfo()
        urlInfo.flag = "推送"
        urlInfo.urls = "播放\$" + url
        val beanList = ArrayList<Movie.Video.UrlBean.UrlInfo.InfoBean>()
        beanList.add(Movie.Video.UrlBean.UrlInfo.InfoBean("播放", url))
        urlInfo.beanList = beanList
        infoList.add(urlInfo)
        videos.add(video)
        movie.videoList = videos
        data.movie = movie
        return data
    }

    private fun createPushPlayResult(
        rawUrl: String?,
        pushUrl: PushUrl,
        progressKey: String?,
        subtitleKey: String?,
        playFlag: String?
    ): JSONObject? {
        try {
            val result = JSONObject()
            result.put("key", rawUrl)
            result.put("proKey", progressKey)
            result.put("subtKey", subtitleKey)
            result.put("flag", playFlag)
            result.put("parse", 0)
            result.put("url", pushUrl.url)
            mergePushHeaders(result, pushUrl)
            return result
        } catch (th: Throwable) {
            th.printStackTrace()
            return null
        }
    }

    private fun mergePushHeaders(result: JSONObject?, pushUrl: PushUrl?) {
        if (result == null || pushUrl == null || pushUrl.headers.isEmpty()) return
        try {
            var header = result.optJSONObject("header") ?: result.optJSONObject("headers") ?: JSONObject()
            for (key in pushUrl.headers.keys) {
                header.put(key, pushUrl.headers[key])
            }
            result.put("header", header)
        } catch (ignored: Throwable) {
        }
    }

    private fun createPushUrl(rawUrl: String?): PushUrl {
        val pushUrl = PushUrl()
        pushUrl.url = rawUrl ?: ""
        return pushUrl
    }

    private fun parsePushUrl(rawUrl: String?): PushUrl {
        val pushUrl = createPushUrl(rawUrl)
        parseMarkedHeaders(pushUrl)
        return pushUrl
    }

    private fun parseMarkedHeaders(pushUrl: PushUrl): Boolean {
        val marker = PUSH_HEADERS_MARKER
        val start = pushUrl.url.indexOf(marker)
        if (start < 0) return false
        val valueStart = start + marker.length
        val end = pushUrl.url.indexOf('@', valueStart)
        if (end < 0) return false
        try {
            val text = URLDecoder.decode(pushUrl.url.substring(valueStart, end), "UTF-8")
            val json = JSONObject(text)
            val keys = json.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = json.optString(key, "")
                if (!TextUtils.isEmpty(key)) pushUrl.headers[key] = value
            }
            pushUrl.url = pushUrl.url.substring(0, start) + pushUrl.url.substring(end + 1)
            return true
        } catch (ignored: Throwable) {
            return false
        }
    }

    private class PushUrl {
        var url = ""
        var headers = HashMap<String, String>()
    }

    private fun setPlayResultValue(result: JSONObject?) {
        playResult.setValue(result)
    }

    private fun postPlayResult(requestSeq: Int, result: JSONObject?) {
        mainHandler.post {
            if (requestSeq != playRequestSeq.get()) {
                LOG.i("echo--getPlay--ignore stale result")
                return@post
            }
            setPlayResultValue(result)
        }
    }

    private fun getFixUrl(extend: String?): String {
        return getFixUrl(extend, 20L)
    }

    private fun getFixUrl(extend: String?, timeoutSeconds: Long): String {
        if (TextUtils.isEmpty(extend)) return ""
        val ext = extend ?: return ""
        if (!ext.startsWith("http")) return ext
        val key = MD5.string2MD5(ext) ?: ext
        if (extendCache.containsKey(key)) {
            LOG.i("echo-getFixUrl Cache")
            return extendCache[key] ?: ext
        }
        return callWithTimeout("getFixUrl", timeoutSeconds, Callable<String?> {
            var result = ext
            if (ext.startsWith("http://127.0.0.1")) {
                var path = ext.replace(Regex("^http.+/file/"), FileUtils.getRootPath() + "/")
                path = path.replace(Regex("localhost/"), "/")
                result = FileUtils.readFileToString(path, "UTF-8")
                result = tryMinifyJson(result)
                extendCache.putIfAbsent(key, result)
            } else if (ext.startsWith("http")) {
                result = OkHttp.string(ext, null)
                if (result.isNotEmpty()) {
                    result = tryMinifyJson(result)
                    if (result.length > 2500) result = ext
                    extendCache.putIfAbsent(key, result)
                }
            }
            result
        }) ?: ext
    }

    private fun tryMinifyJson(raw: String): String {
        var result = raw
        return try {
            result = result.trim()
            val jsonElement = JsonParser.parseString(result)
            gson.toJson(jsonElement)
        } catch (e: Exception) {
            result
        }
    }

    private fun getSortFilter(obj: JsonObject): MovieSort.SortFilter {
        val key = obj.get("key").asString
        val name = obj.get("name").asString
        val kv = obj.getAsJsonArray("value")
        val values = LinkedHashMap<String, String>()
        for (ele: JsonElement in kv) {
            val eleObj: JsonObject = ele.getAsJsonObject()
            val valuesKey = if (eleObj.has("n")) eleObj.get("n").asString else ""
            val valuesValue = if (eleObj.has("v")) eleObj.get("v").asString else ""
            values[valuesKey] = valuesValue
        }
        val filter = MovieSort.SortFilter()
        filter.key = key
        filter.name = name
        filter.values = values
        return filter
    }

    private fun sortJson(result: MutableLiveData<AbsSortXml?>?, json: String?): AbsSortXml? {
        try {
            if (TextUtils.isEmpty(json)) {
                return AbsSortJson().toAbsSortXml()
            }
            val obj = JsonParser.parseString(json).asJsonObject
            val sortJson = gson.fromJson<AbsSortJson>(obj, object : TypeToken<AbsSortJson>() {}.type)
            val data = sortJson.toAbsSortXml()
            try {
                if (obj.has("filters")) {
                    val sortFilters = LinkedHashMap<String, ArrayList<MovieSort.SortFilter>>()
                    val filters = obj.getAsJsonObject("filters")
                    for (key in filters.keySet()) {
                        val sortFilter = ArrayList<MovieSort.SortFilter>()
                        val one = filters.get(key)
                        if (one.isJsonObject) {
                            sortFilter.add(getSortFilter(one.asJsonObject))
                        } else {
                            for (ele: JsonElement in one.asJsonArray) {
                                sortFilter.add(getSortFilter(ele.asJsonObject))
                            }
                        }
                        sortFilters[key] = sortFilter
                    }
                    val classes = data.classes
                    val sortList = classes?.sortList
                    if (sortList != null) {
                        for (sort in sortList) {
                            val sortId = sort.id
                            if (sortId != null) {
                                val matched = sortFilters[sortId]
                                if (matched != null) {
                                    sort.filters = matched
                                }
                            }
                        }
                    }
                }
            } catch (th: Throwable) {
            }
            return data
        } catch (e: Exception) {
            return null
        }
    }

    private fun sortXml(result: MutableLiveData<AbsSortXml?>?, xml: String?): AbsSortXml? {
        try {
            val xstream = XStream(DomDriver()) // 创建Xstram对象
            xstream.autodetectAnnotations(true)
            xstream.processAnnotations(AbsSortXml::class.java)
            xstream.ignoreUnknownElements()
            val rawXml = xml ?: throw IllegalArgumentException("xml is empty")
            val data = xstream.fromXML(rawXml) as AbsSortXml
            val sortList = data.classes!!.sortList!!
            for (sort in sortList) {
                if (sort.filters == null) {
                    sort.filters = ArrayList()
                }
            }
            return data
        } catch (e: Exception) {
            return null
        }
    }

    private fun absXml(data: AbsXml, sourceKey: String) {
        absXml(data, sourceKey, "")
    }

    private fun absXml(data: AbsXml, sourceKey: String, searchToken: String) {
        data.sourceKey = sourceKey
        data.searchToken = searchToken
        val movie = data.movie
        val videoList = movie?.videoList
        if (videoList != null) {
            for (video in videoList) {
                val urlBean = video.urlBean
                val infoList = urlBean?.infoList
                if (urlBean != null && infoList != null) {
                    for (urlInfo in infoList) {
                        val str: List<String> = if (urlInfo.urls.contains("#")) {
                            urlInfo.urls.split("#")
                        } else {
                            listOf(urlInfo.urls)
                        }
                        val infoBeanList = ArrayList<Movie.Video.UrlBean.UrlInfo.InfoBean>()
                        for (s in str) {
                            val ss = s.split(Regex("\\$"), 2)
                            if (ss.isNotEmpty()) {
                                if (ss.size >= 2) {
                                    infoBeanList.add(Movie.Video.UrlBean.UrlInfo.InfoBean(ss[0], ss[1]))
                                } else {
                                    infoBeanList.add(
                                        Movie.Video.UrlBean.UrlInfo.InfoBean(
                                            (infoBeanList.size + 1).toString(),
                                            ss[0]
                                        )
                                    )
                                }
                            }
                        }
                        urlInfo.beanList = infoBeanList
                    }
                }
                video.sourceKey = sourceKey
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun checkPush(data: AbsXml): AbsXml {
        val movie = data.movie
        val videoList = movie?.videoList
        if (movie != null && videoList != null && videoList.isNotEmpty()) {
            val video = videoList[0]
            val urlBean = video.urlBean
            val infoListNullable = urlBean?.infoList
            if (urlBean != null && infoListNullable != null && infoListNullable.isNotEmpty()) {
                val infoList = infoListNullable as MutableList<Movie.Video.UrlBean.UrlInfo>
                var i = 0
                while (i < infoList.size) {
                    val urlinfo = infoList[i]
                    val beanListNullable = urlinfo?.beanList
                    if (urlinfo != null && beanListNullable != null && beanListNullable.isNotEmpty()) {
                        val beanList = beanListNullable as MutableList<Movie.Video.UrlBean.UrlInfo.InfoBean>
                        for (infoBean in beanList) {
                            val beanUrl = infoBean.url ?: ""
                            if (beanUrl.startsWith("push://")) {
                                var pushUrl = beanUrl.substring(7)
                                if (pushUrl.startsWith("b64:")) {
                                    try {
                                        pushUrl = String(
                                            Base64.decode(
                                                pushUrl.substring(4),
                                                Base64.DEFAULT or Base64.URL_SAFE or Base64.NO_WRAP
                                            ),
                                            charset("UTF-8")
                                        )
                                    } catch (e: UnsupportedEncodingException) {
                                        e.printStackTrace()
                                    }
                                } else {
                                    pushUrl = URLDecoder.decode(pushUrl)
                                }

                                val resData = arrayOfNulls<AbsXml>(1)

                                val countDownLatch = CountDownLatch(1)
                                val threadPool = Executors.newSingleThreadExecutor()
                                val finalPushUrl = pushUrl
                                threadPool.execute(Runnable {
                                    val sb: SourceBean? = ApiConfig.get().getSource("push_agent")
                                    if (sb == null) {
                                        countDownLatch.countDown()
                                        return@Runnable
                                    }
                                    val sbType = sb.type
                                    val sbApi = sb.api
                                    val sbKey = sb.key
                                    if (sbType == 4) {
                                        OkGo.get<String>(sbApi)
                                            .tag("detail")
                                            .params("ac", "detail")
                                            .params("ids", finalPushUrl)
                                            .execute(object : AbsCallback<String>() {
                                                override fun convertResponse(response: okhttp3.Response): String {
                                                    val body = response.body()
                                                    return body?.string() ?: ""
                                                }

                                                override fun onSuccess(response: Response<String>) {
                                                    val res = response.body()
                                                    if (!TextUtils.isEmpty(res)) {
                                                        try {
                                                            val absJson = gson.fromJson<AbsJson>(
                                                                res,
                                                                object : TypeToken<AbsJson>() {}.type
                                                            )
                                                            val resultXml = absJson.toAbsXml()
                                                            resData[0] = resultXml
                                                            absXml(resultXml, sbKey)
                                                        } catch (e: Exception) {
                                                            e.printStackTrace()
                                                        }
                                                    }
                                                    countDownLatch.countDown()
                                                }

                                                override fun onError(response: Response<String>) {
                                                    super.onError(response)
                                                    countDownLatch.countDown()
                                                }
                                            })
                                    } else {
                                        try {
                                            val sp = ApiConfig.get().getCSP(sb)
                                            //   ApiConfig.get().setPlayJarKey(sb.getJar());
                                            val ids = ArrayList<String>()
                                            ids.add(finalPushUrl)
                                            val res = sp.detailContent(ids)
                                            if (!TextUtils.isEmpty(res)) {
                                                try {
                                                    val absJson = gson.fromJson<AbsJson>(
                                                        res,
                                                        object : TypeToken<AbsJson>() {}.type
                                                    )
                                                    val resultXml = absJson.toAbsXml()
                                                    resData[0] = resultXml
                                                    absXml(resultXml, sbKey)
                                                } catch (e: Exception) {
                                                    e.printStackTrace()
                                                }
                                            }
                                        } catch (th: Throwable) {
                                            th.printStackTrace()
                                        }
                                        countDownLatch.countDown()
                                    }
                                })
                                try {
                                    countDownLatch.await(15, TimeUnit.SECONDS)
                                    threadPool.shutdown()
                                } catch (e: InterruptedException) {
                                    e.printStackTrace()
                                }
                                val res = resData[0]
                                if (res != null) {
                                    val resVideoList = res.movie?.videoList
                                    if (resVideoList != null && resVideoList.isNotEmpty()) {
                                        val resVideo = resVideoList[0]
                                        val resUrlBean = resVideo?.urlBean
                                        val resInfoList = resUrlBean?.infoList
                                        if (resVideo != null && resUrlBean != null && resInfoList != null && resInfoList.isNotEmpty()) {
                                            if (beanList.size == 1) {
                                                infoList.removeAt(i)
                                            } else {
                                                beanList.remove(infoBean)
                                            }
                                            for (resUrlinfo in resInfoList) {
                                                val resBeanList = resUrlinfo?.beanList
                                                if (resUrlinfo != null && resBeanList != null && resBeanList.isNotEmpty()) {
                                                    infoList.add(resUrlinfo)
                                                }
                                            }
                                            video.sourceKey = "push_agent"
                                            return data
                                        }
                                    }
                                }
                                infoBean.name = "解析失败 >>> " + infoBean.name
                            }
                        }
                    }
                    i++
                }
            }
        }
        return data
    }

    fun checkThunder(data: AbsXml, index: Int) {
        var thunderParse = false
        val videoList = data.movie?.videoList
        if (videoList != null && videoList.size == 1) {
            val video = videoList[0]
            val urlBean = video.urlBean
            val infoList = urlBean?.infoList
            if (urlBean != null && infoList != null) {
                val beanRef = urlBean
                val infoListRef = infoList
                var hasThunder = false
                loop@ for (idx in infoListRef.indices) {
                    val urlInfo = infoListRef[idx]
                    val beanList = urlInfo?.beanList
                    if (beanList != null) {
                        for (infoBean in beanList) {
                            val infoUrl = infoBean?.url
                            if (infoUrl != null && Thunder.isSupportUrl(infoUrl)) {
                                hasThunder = true
                                break@loop
                            }
                        }
                    }
                }
                if (hasThunder) {
                    thunderParse = true
                    Thunder.parse(App.getInstance(), beanRef, object : Thunder.ThunderCallback {
                        override fun status(code: Int, info: String) {
                            if (code >= 0) {
                                LOG.i(info)
                            } else {
                                val firstInfo = beanRef.infoList?.getOrNull(0)
                                val firstBean = firstInfo?.beanList?.getOrNull(0)
                                if (firstBean != null) {
                                    firstBean.name = info
                                }
                                detailResult.postValue(data)
                            }
                        }

                        override fun list(urlMap: MutableMap<Int, String>?) {
                            if (urlMap != null) {
                                for (key in urlMap.keys) {
                                    val playList = urlMap[key] ?: continue
                                    val targetInfo = beanRef.infoList?.getOrNull(key) ?: continue
                                    targetInfo.urls = playList
                                    val str = playList.split("#")
                                    val infoBeanList = ArrayList<Movie.Video.UrlBean.UrlInfo.InfoBean>()
                                    for (s in str) {
                                        if (s.contains("$")) {
                                            val ss = s.split(Regex("\\$"), 2)
                                            if (ss.isNotEmpty()) {
                                                if (ss.size >= 2) {
                                                    infoBeanList.add(
                                                        Movie.Video.UrlBean.UrlInfo.InfoBean(ss[0], ss[1])
                                                    )
                                                } else {
                                                    infoBeanList.add(
                                                        Movie.Video.UrlBean.UrlInfo.InfoBean(
                                                            (infoBeanList.size + 1).toString(),
                                                            ss[0]
                                                        )
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    targetInfo.beanList = infoBeanList
                                }
                            }
                            detailResult.postValue(data)
                        }

                        override fun play(url: String) {
                        }
                    })
                }
            }
        }
        if (!thunderParse && index == 0) {
            detailResult.postValue(data)
        }
    }

    private fun xml(result: MutableLiveData<AbsXml?>?, xml: String?, sourceKey: String): AbsXml? {
        return xml(result, xml, sourceKey, "", false)
    }

    private fun xml(
        result: MutableLiveData<AbsXml?>?,
        xml: String?,
        sourceKey: String,
        searchToken: String,
        cacheMark: Boolean = false
    ): AbsXml? {
        try {
            val parser = xstream()
            var content = xml ?: throw IllegalArgumentException("xml is empty")
            if (content.contains("<year></year>")) {
                content = content.replace("<year></year>", "<year>0</year>")
            }
            if (content.contains("<state></state>")) {
                content = content.replace("<state></state>", "<state>0</state>")
            }
            var data = parser.fromXML(content) as AbsXml
            absXml(data, sourceKey, searchToken)
            if (cacheMark) data.msg = LIST_CACHE_MARK
            if (searchResult == result) {
                EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_SEARCH_RESULT, data))
            } else if (quickSearchResult == result) {
                EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_QUICK_SEARCH_RESULT, data))
            } else if (result != null) {
                if (result == detailResult) {
                    data = checkPush(data)
                    checkThunder(data, 0)
                } else {
                    postSearchResult(result, data)
                }
            }
            return data
        } catch (e: Exception) {
            if (searchResult == result || quickSearchResult == result || detailFallbackSearchResult == result) {
                postEmptySearchResult(result, sourceKey, searchToken)
            } else if (result != null) {
                if (result == detailResult) {
                    val data = AbsXml()
                    data.sourceKey = sourceKey
                    result.postValue(data)
                } else {
                    result.postValue(null)
                }
            }
            return null
        }
    }

    private fun json(result: MutableLiveData<AbsXml?>?, json: String?, sourceKey: String): AbsXml? {
        return json(result, json, sourceKey, "", false)
    }

    private fun json(
        result: MutableLiveData<AbsXml?>?,
        json: String?,
        sourceKey: String,
        searchToken: String,
        cacheMark: Boolean = false
    ): AbsXml? {
        try {
            // 测试数据
            /*
            json = "{\n" +
                    ...
            */
            val absJson = gson.fromJson<AbsJson>(json, object : TypeToken<AbsJson>() {}.type)
            var data = absJson.toAbsXml()
            absXml(data, sourceKey, searchToken)
            if (cacheMark) data.msg = LIST_CACHE_MARK
            if (searchResult == result) {
                EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_SEARCH_RESULT, data))
            } else if (quickSearchResult == result) {
                EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_QUICK_SEARCH_RESULT, data))
            } else if (result != null) {
                if (result == detailResult) {
                    data = checkPush(data)
                    checkThunder(data, 0)
                } else {
                    postSearchResult(result, data)
                }
            }
            return data
        } catch (e: Exception) {
            if (searchResult == result || quickSearchResult == result || detailFallbackSearchResult == result) {
                postEmptySearchResult(result, sourceKey, searchToken)
            } else if (result != null) {
                if (result == detailResult) {
                    val data = AbsXml()
                    data.sourceKey = sourceKey
                    result.postValue(data)
                } else {
                    result.postValue(null)
                }
            }
            return null
        }
    }

    private fun getFixUrlDirect(extend: String?): String {
        if (TextUtils.isEmpty(extend)) return ""
        val ext = extend ?: return ""
        if (!ext.startsWith("http")) return ext
        val key = MD5.string2MD5(ext) ?: ext
        if (extendCache.containsKey(key)) {
            return extendCache[key] ?: ext
        }
        var result = ext
        try {
            if (ext.startsWith("http://127.0.0.1")) {
                var path = ext.replace(Regex("^http.+/file/"), FileUtils.getRootPath() + "/")
                path = path.replace(Regex("localhost/"), "/")
                result = FileUtils.readFileToString(path, "UTF-8")
                result = tryMinifyJson(result)
                extendCache.putIfAbsent(key, result)
            } else {
                result = OkHttp.string(ext, null)
                if (!TextUtils.isEmpty(result)) {
                    result = tryMinifyJson(result)
                    if (result.length > 2500) result = ext
                    extendCache.putIfAbsent(key, result)
                }
            }
        } catch (th: Throwable) {
            th.printStackTrace()
            return ext
        }
        return result
    }

    private fun postEmptySearchResult(result: MutableLiveData<AbsXml?>?, sourceKey: String) {
        postEmptySearchResult(result, sourceKey, "")
    }

    private fun postEmptySearchResult(
        result: MutableLiveData<AbsXml?>?,
        sourceKey: String,
        searchToken: String
    ) {
        val data = AbsXml()
        data.sourceKey = sourceKey
        data.searchToken = searchToken
        if (searchResult == result) {
            EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_SEARCH_RESULT, data))
        } else if (quickSearchResult == result) {
            EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_QUICK_SEARCH_RESULT, data))
        } else if (result != null) {
            postSearchResult(result, data)
        }
    }

    private fun postSearchResult(result: MutableLiveData<AbsXml?>, data: AbsXml?) {
        if (result == detailFallbackSearchResult) {
            mainHandler.post {
                result.setValue(data)
            }
        } else {
            result.postValue(data)
        }
    }

    override fun onCleared() {
        super.onCleared()
    }
}
