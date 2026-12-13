package com.github.tvbox.osc.viewmodel

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.Base64
import androidx.annotation.NonNull
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.github.catvod.crawler.Spider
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
import com.github.tvbox.osc.cache.VodRecord
import com.github.tvbox.osc.data.AppDataManager
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.player.thirdparty.RemoteTVBox
import com.github.tvbox.osc.util.DefaultConfig
import com.github.tvbox.osc.util.FileUtils
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.LOG
import com.github.tvbox.osc.util.MD5
import com.github.tvbox.osc.util.thunder.Thunder
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import com.lzy.okgo.OkGo
import com.lzy.okgo.callback.AbsCallback
import com.lzy.okgo.model.Response
import com.lzy.okgo.request.GetRequest
import com.orhanobut.hawk.Hawk
import com.thoughtworks.xstream.XStream
import com.thoughtworks.xstream.io.xml.DomDriver
import org.greenrobot.eventbus.EventBus
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.UnsupportedEncodingException
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.ArrayList
import java.util.HashMap
import java.util.LinkedHashMap
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.Call

/**
 * @author pj567
 * @date :2020/12/18
 * @description:
 */
class SourceViewModel : ViewModel() {
    @JvmField
    var sortResult: MutableLiveData<AbsSortXml> = MutableLiveData()

    @JvmField
    var listResult: MutableLiveData<AbsXml> = MutableLiveData()

    @JvmField
    var searchResult: MutableLiveData<AbsXml> = MutableLiveData()

    @JvmField
    var quickSearchResult: MutableLiveData<AbsXml> = MutableLiveData()

    @JvmField
    var detailFallbackSearchResult: MutableLiveData<AbsXml> = MutableLiveData()

    @JvmField
    var detailResult: MutableLiveData<AbsXml> = MutableLiveData()

    @JvmField
    var actionResult: MutableLiveData<JSONObject> = MutableLiveData()

    @JvmField
    var playResult: MutableLiveData<JSONObject> = MutableLiveData()

    @JvmField
    var gson: Gson = Gson()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val playRequestSeq = AtomicInteger()

    private fun cacheSort(sourceKey: String, sortXmlData: AbsSortXml?) {
        attachSortSource(sourceKey, sortXmlData)
        val sourceBean = ApiConfig.get().getSource(sourceKey)
        if (Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC) == 1 && !hasHomeRecVideos(sortXmlData)) {
            return
        }
        if (!shouldBypassSortCache(sourceKey, sourceBean) && !hasActionSort(sortXmlData)) {
            sortCache[sourceKey] = sortXmlData
        }
    }

    private fun attachSortSource(sourceKey: String, sortXmlData: AbsSortXml?): AbsSortXml? {
        if (sortXmlData != null) {
            sortXmlData.sourceKey = sourceKey
        }
        return sortXmlData
    }

    private fun postSortResult(sourceKey: String, sortXmlData: AbsSortXml?) {
        var data = sortXmlData
        if (data == null) {
            data = AbsSortXml()
        }
        sortResult.postValue(attachSortSource(sourceKey, data))
    }

    private fun hasActionSort(sortXmlData: AbsSortXml?): Boolean {
        if (sortXmlData == null) return false
        if (hasActionVideo(sortXmlData.videoList)) return true
        return sortXmlData.list != null && hasActionVideo(sortXmlData.list.videoList)
    }

    private fun hasHomeRecVideos(sortXmlData: AbsSortXml?): Boolean {
        return sortXmlData != null && sortXmlData.videoList != null && !sortXmlData.videoList.isEmpty()
    }

    private fun hasActionVideo(videos: List<Movie.Video>?): Boolean {
        if (videos == null) return false
        for (video in videos) {
            if (video != null && video.action != null) return true
        }
        return false
    }

    private fun shouldBypassSortCache(sourceKey: String, sourceBean: SourceBean?): Boolean {
        return isFirstSource(sourceKey) && isDoubanSource(sourceBean)
    }

    private fun isFirstSource(sourceKey: String): Boolean {
        val sources = ApiConfig.get().getSourceBeanList()
        return sources.isNotEmpty() && sources[0] != null && sourceKey == sources[0].getKey()
    }

    private fun isDoubanSource(sourceBean: SourceBean?): Boolean {
        if (sourceBean == null) return false
        return containsDouban(sourceBean.getKey()) ||
                containsDouban(sourceBean.getName()) ||
                containsDouban(sourceBean.getApi()) ||
                containsDouban(sourceBean.getExt())
    }

    private fun containsDouban(value: String?): Boolean {
        if (TextUtils.isEmpty(value)) return false
        val lower = value!!.lowercase()
        return lower.contains("douban") || value.contains("豆瓣")
    }

    private fun syncDoubanHistory(sourceBean: SourceBean, categoryId: String, page: Int) {
        if (page != 1 || "guess_you_like" != categoryId || !isDoubanSource(sourceBean)) return
        try {
            val app = App.getInstance()
            val preferences =
                app.getSharedPreferences(app.getPackageName() + "_preferences", Context.MODE_PRIVATE)
            val previous = preferences.getString("historyvodname", "")
            val names = ArrayList<String>()
            // JAR 按每页一个历史片名生成推荐，第一页同步后保持分页顺序。
            for (record in AppDataManager.get().getVodRecordDao().getAll(Int.MAX_VALUE)) {
                if (names.size >= 10) break
                if (TextUtils.isEmpty(record.dataJson)) continue
                try {
                    val name = JSONObject(record.dataJson).optString("name", "").trim()
                    if (!TextUtils.isEmpty(name) && !names.contains(name)) names.add(name)
                } catch (ignored: org.json.JSONException) {
                }
            }
            // 保留 JAR 自己记录的片名，本机没有播放记录时也可继续使用。
            if (!TextUtils.isEmpty(previous)) {
                try {
                    val history = JSONArray(previous)
                    var i = 0
                    while (i < history.length() && names.size < 10) {
                        val name = history.optString(i, "").trim()
                        if (!TextUtils.isEmpty(name) && !names.contains(name)) names.add(name)
                        i++
                    }
                } catch (ignored: org.json.JSONException) {
                }
            }
            if (!names.isEmpty()) {
                val history = JSONArray(names).toString()
                if (history != previous) preferences.edit().putString("historyvodname", history).apply()
            }
            LOG.i("echo-douban-history--count=" + names.size)
        } catch (e: Exception) {
            LOG.e("echo-douban-history-error--" + e.message)
        }
    }

    // homeContent
    fun getSort(sourceKey: String?) {
        if (sourceKey == null) {
            sortResult.postValue(AbsSortXml())
            return
        }

        // 优先检查缓存
        val sourceBean = ApiConfig.get().getSource(sourceKey)
        if (sourceBean == null) {
            LOG.i("echo--getSort-source-null--$sourceKey")
            postSortResult(sourceKey, null)
            return
        }
        if (sourceBean.getName().length <= 3 && sourceBean.getName().endsWith("搜")) {
            postSortResult(sourceKey, null)
            return
        }

        if (!shouldBypassSortCache(sourceKey, sourceBean)) {
            val cached = sortCache[sourceKey]
            if (cached != null) {
                val homeRec = Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC)
                val shouldUseCache = homeRec != 1 || (cached.videoList != null && !cached.videoList.isEmpty())
                if (shouldUseCache) {
                    attachSortSource(sourceKey, cached)
                    postSortResult(sourceKey, cached)
                    return
                }
            }
        }

        val type = sourceBean.getType()
        if (type == 3) {
            val waitResponse = Runnable {
                val executor = Executors.newSingleThreadExecutor()
                val future = executor.submit(Callable<String> {
                    val sp = ApiConfig.get().getCSP(sourceBean)
                    sp!!.homeContent(true)
                })
                var payload: String? = null
                try {
                    payload = future.get(30, TimeUnit.SECONDS)
                } catch (e: TimeoutException) {
                    LOG.i("echo--getSort-timeout--" + sourceBean.getKey())
                    e.printStackTrace()
                    future.cancel(true)
                } catch (e: Exception) {
                    val cause = e.cause
                    LOG.i(
                        "echo--getSort-error--" + sourceBean.getKey() + "--" + e.javaClass.simpleName + "--" +
                                (if (cause != null) cause.javaClass.simpleName + ":" + cause.message else e.message)
                    )
                    e.printStackTrace()
                } finally {
                    if (payload != null) {
                        val sortData = sortJson(sortResult, payload)
                        attachSortSource(sourceKey, sortData)
                        if (sortData != null && Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC) == 1) {
                            val absXmlData = json(null, payload, sourceBean.getKey())
                            if (absXmlData != null && absXmlData.movie != null && absXmlData.movie.videoList != null && absXmlData.movie.videoList.size > 0) {
                                sortData.videoList = absXmlData.movie.videoList
                                postSortResult(sourceKey, sortData)
                                cacheSort(sourceKey, sortData)
                            } else {
                                getHomeRecList(sourceBean, null, object : HomeRecCallback {
                                    override fun done(videos: List<Movie.Video>?) {
                                        sortData.videoList = videos
                                        postSortResult(sourceKey, sortData)
                                        cacheSort(sourceKey, sortData)
                                    }
                                })
                            }
                        } else {
                            postSortResult(sourceKey, sortData)
                            cacheSort(sourceKey, sortData)
                        }
                    } else {
                        postSortResult(sourceKey, null)
                    }
                    try {
                        executor.shutdown()
                    } catch (th: Throwable) {
                        th.printStackTrace()
                    }
                }
            }
            httpPrepareThreadPool.execute(waitResponse)
        } else if (type == 0 || type == 1) {
            OkGo.get<String>(sourceBean.getApi())
                .tag(sourceBean.getKey() + "_sort")
                .execute(object : AbsCallback<String>() {
                    override fun convertResponse(response: okhttp3.Response): String {
                        if (response.body() != null) {
                            return response.body()!!.string()
                        } else {
                            throw IllegalStateException("网络请求错误")
                        }
                    }

                    override fun onSuccess(response: Response<String>) {
                        var sortData: AbsSortXml? = null
                        if (type == 0) {
                            val xmlContent = response.body()
                            sortData = sortXml(sortResult, xmlContent)
                        } else if (type == 1) {
                            val jsonContent = response.body()
                            sortData = sortJson(sortResult, jsonContent)
                        }
                        attachSortSource(sourceKey, sortData)
                        if (sortData != null && Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC) == 1 && sortData.list != null && sortData.list.videoList != null && sortData.list.videoList.size > 0) {
                            val ids = ArrayList<String>()
                            for (vod in sortData.list.videoList) {
                                ids.add(vod.id)
                            }
                            val finalSortXml = sortData
                            getHomeRecList(sourceBean, ids, object : HomeRecCallback {
                                override fun done(videos: List<Movie.Video>?) {
                                    finalSortXml.videoList = videos
                                    postSortResult(sourceKey, finalSortXml)
                                    cacheSort(sourceKey, finalSortXml)
                                }
                            })
                        } else {
                            postSortResult(sourceKey, sortData)
                            cacheSort(sourceKey, sortData)
                        }
                    }

                    override fun onError(response: Response<String>) {
                        super.onError(response)
                        postSortResult(sourceKey, null)
                    }
                })
        } else if (type == 4) {
            var extend = sourceBean.getExt()
            extend = getFixUrl(extend)
            if (URLEncoder.encode(extend).length < 1000) {
                val request: GetRequest<String> = OkGo.get<String>(sourceBean.getApi())
                    .tag(sourceBean.getKey() + "_sort")
                    .params("filter", "true")
                // 当 extend 不为空且非空字符串时添加参数
                if (extend != null && !extend.isEmpty()) {
                    request.params("extend", extend)
                }
                request.execute(object : AbsCallback<String>() {
                    override fun convertResponse(response: okhttp3.Response): String {
                        if (response.body() != null) {
                            return response.body()!!.string()
                        } else {
                            throw IllegalStateException("网络请求错误")
                        }
                    }

                    override fun onSuccess(response: Response<String>) {
                        val jsonContent = response.body()
                        if (jsonContent != null) {
                            val sortData = sortJson(sortResult, jsonContent)
                            attachSortSource(sourceKey, sortData)
                            if (sortData != null && Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC) == 1) {
                                val absXmlData = json(null, jsonContent, sourceBean.getKey())
                                if (absXmlData != null && absXmlData.movie != null && absXmlData.movie.videoList != null && absXmlData.movie.videoList.size > 0) {
                                    sortData.videoList = absXmlData.movie.videoList
                                    postSortResult(sourceKey, sortData)
                                    cacheSort(sourceKey, sortData)
                                } else {
                                    getHomeRecList(sourceBean, null, object : HomeRecCallback {
                                        override fun done(videos: List<Movie.Video>?) {
                                            sortData.videoList = videos
                                            postSortResult(sourceKey, sortData)
                                            cacheSort(sourceKey, sortData)
                                        }
                                    })
                                }
                            } else {
                                postSortResult(sourceKey, sortData)
                                cacheSort(sourceKey, sortData)
                            }
                        } else {
                            postSortResult(sourceKey, null)
                        }
                    }

                    override fun onError(response: Response<String>) {
                        super.onError(response)
                        postSortResult(sourceKey, null)
                    }
                })
            } else {
                try {
                    val params = HashMap<String, String>()
                    params.put("filter", "true")
                    if (extend != null && !extend.isEmpty()) {
                        params.put("extend", extend)
                    }
                    RemoteTVBox.post(sourceBean.getApi(), params, object : okhttp3.Callback {
                        override fun onFailure(@NonNull call: Call, e: IOException) {
                            postSortResult(sourceKey, null)
                        }

                        override fun onResponse(@NonNull call: Call, @NonNull response: okhttp3.Response) {
                            assert(response.body() != null)
                            val jsonContent = response.body()!!.string()
                            val sortData = sortJson(sortResult, jsonContent)
                            attachSortSource(sourceKey, sortData)
                            if (sortData != null && Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC) == 1) {
                                val absXmlData = json(null, jsonContent, sourceBean.getKey())
                                if (absXmlData != null && absXmlData.movie != null && absXmlData.movie.videoList != null && absXmlData.movie.videoList.size > 0) {
                                    sortData.videoList = absXmlData.movie.videoList
                                    postSortResult(sourceKey, sortData)
                                    cacheSort(sourceKey, sortData)
                                }
                            } else {
                                postSortResult(sourceKey, sortData)
                                cacheSort(sourceKey, sortData)
                            }
                        }
                    })
                } catch (ignored: Exception) {
                    postSortResult(sourceKey, null)
                }
            }
        } else {
            postSortResult(sourceKey, null)
        }
    }

    // categoryContent
    fun getList(sortData: MovieSort.SortData?, page: Int) {
        if (sortData == null) {
            LOG.i("echo-getList-sortData-null")
            listResult.postValue(null)
            return
        }
        val sort: MovieSort.SortData = sortData
        val homeSourceBean = ApiConfig.get().getHomeSourceBean()
        val type = homeSourceBean.getType()
        if (type == 3) {
            spThreadPool.execute(Runnable {
                val executor = Executors.newSingleThreadExecutor()
                val future = executor.submit(Callable<String> {
                    val sp = ApiConfig.get().getCSP(homeSourceBean)
                    syncDoubanHistory(homeSourceBean, sort.id, page)
                    sp!!.categoryContent(sort.id, page.toString(), true, sort.filterSelect)
                })
                var payload: String? = null
                try {
                    payload = future.get(homeSourceBean.getPlayTimeoutSeconds(), TimeUnit.SECONDS)
                } catch (e: TimeoutException) {
                    LOG.i("echo--getList-timeout--" + homeSourceBean.getKey())
                    e.printStackTrace()
                    future.cancel(true)
                } catch (e: Exception) {
                    val cause = e.cause
                    LOG.i(
                        "echo--getList-error--" + homeSourceBean.getKey() + "--" + e.javaClass.simpleName + "--" +
                                (if (cause != null) cause.javaClass.simpleName + ":" + cause.message else e.message)
                    )
                    e.printStackTrace()
                } finally {
                    executor.shutdown()
                    if (payload != null) {
                        json(listResult, payload, homeSourceBean.getKey())
                    } else {
                        listResult.postValue(null)
                    }
                }
            })
        } else if (type == 0 || type == 1) {
            OkGo.get<String>(homeSourceBean.getApi())
                .tag(homeSourceBean.getApi())
                .params("ac", if (type == 0) "videolist" else "detail")
                .params("t", sort.id)
                .params("pg", page)
                .params(sort.filterSelect)
                .params("f", if (sort.filterSelect == null || sort.filterSelect.size <= 0) "" else JSONObject(sort.filterSelect).toString())
                .execute(object : AbsCallback<String>() {
                    override fun convertResponse(response: okhttp3.Response): String {
                        if (response.body() != null) {
                            return response.body()!!.string()
                        } else {
                            throw IllegalStateException("网络请求错误")
                        }
                    }

                    override fun onSuccess(response: Response<String>) {
                        if (type == 0) {
                            val xmlContent = response.body()
                            xml(listResult, xmlContent, homeSourceBean.getKey())
                        } else {
                            val jsonContent = response.body()
                            json(listResult, jsonContent, homeSourceBean.getKey())
                        }
                    }

                    override fun onError(response: Response<String>) {
                        super.onError(response)
                        listResult.postValue(null)
                    }
                })
        } else if (type == 4) {
            var ext = ""
            var extend = homeSourceBean.getExt()
            extend = getFixUrl(extend)
            if (sort.filterSelect != null && sort.filterSelect.size > 0) {
                try {
                    val selectExt = JSONObject(sort.filterSelect).toString()
                    ext = Base64.encodeToString(selectExt.toByteArray(charset("UTF-8")), Base64.DEFAULT or Base64.NO_WRAP)
                } catch (e: UnsupportedEncodingException) {
                    e.printStackTrace()
                }
            } else {
                ext = Base64.encodeToString("{}".toByteArray(), Base64.DEFAULT or Base64.NO_WRAP)
            }

            val request: GetRequest<String> = OkGo.get<String>(homeSourceBean.getApi())
                .tag(homeSourceBean.getApi())
                .params("ac", "detail")
                .params("filter", "true")
                .params("t", sort.id)
                .params("pg", page)
                .params("ext", ext)
            // 当 extend 不为空且非空字符串时添加参数
            if (extend != null && !extend.isEmpty()) {
                request.params("extend", extend)
            }
            request.execute(object : AbsCallback<String>() {
                override fun convertResponse(response: okhttp3.Response): String {
                    try {
                        if (response.body() != null) {
                            return response.body()!!.string()
                        } else {
                            throw IllegalStateException("网络请求错误，response body 为 null")
                        }
                    } catch (e: Exception) {
                        LOG.i("echo-list: convertResponse error" + e.message)
                        throw e // 重新抛出异常
                    }
                }

                override fun onSuccess(response: Response<String>) {
                    val jsonContent = response.body()
                    json(listResult, jsonContent, homeSourceBean.getKey())
                }

                override fun onError(response: Response<String>) {
                    super.onError(response)
                    listResult.postValue(null)
                }
            })
        } else {
            listResult.postValue(null)
        }
    }

    /** Loads a folder/category for a specific source (used by inline search folders). */
    fun getList(sourceKey: String?, id: String) {
        val sourceBean = ApiConfig.get().getSource(sourceKey)
        if (sourceBean == null || TextUtils.isEmpty(id)) {
            listResult.postValue(null)
            return
        }
        val type = sourceBean.getType()
        if (type == 3) {
            spThreadPool.execute(Runnable {
                val executor = Executors.newSingleThreadExecutor()
                val future = executor.submit(Callable<String> {
                    val sp = ApiConfig.get().getCSP(sourceBean)
                    syncDoubanHistory(sourceBean, id, 1)
                    sp!!.categoryContent(id, "1", true, HashMap<String, String>())
                })
                var payload: String? = null
                try {
                    payload = future.get(sourceBean.getPlayTimeoutSeconds(), TimeUnit.SECONDS)
                } catch (ignored: Throwable) {
                    future.cancel(true)
                } finally {
                    executor.shutdown()
                    if (payload != null) {
                        json(listResult, payload, sourceBean.getKey())
                    } else {
                        listResult.postValue(null)
                    }
                }
            })
        } else if (type == 0 || type == 1) {
            OkGo.get<String>(sourceBean.getApi())
                .tag(sourceBean.getKey() + "_folder")
                .params("ac", if (type == 0) "videolist" else "detail")
                .params("t", id)
                .params("pg", 1)
                .execute(object : AbsCallback<String>() {
                    override fun convertResponse(response: okhttp3.Response): String {
                        if (response.body() != null) return response.body()!!.string()
                        throw IllegalStateException("网络请求错误")
                    }

                    override fun onSuccess(response: Response<String>) {
                        if (type == 0) xml(listResult, response.body(), sourceBean.getKey())
                        else json(listResult, response.body(), sourceBean.getKey())
                    }

                    override fun onError(response: Response<String>) {
                        super.onError(response)
                        listResult.postValue(null)
                    }
                })
        } else if (type == 4) {
            val extend = getFixUrl(sourceBean.getExt())
            val request: GetRequest<String> = OkGo.get<String>(sourceBean.getApi())
                .tag(sourceBean.getKey() + "_folder")
                .params("ac", "detail")
                .params("filter", "true")
                .params("t", id)
                .params("pg", 1)
                .params("ext", Base64.encodeToString("{}".toByteArray(), Base64.DEFAULT or Base64.NO_WRAP))
            if (!TextUtils.isEmpty(extend)) request.params("extend", extend)
            request.execute(object : AbsCallback<String>() {
                override fun convertResponse(response: okhttp3.Response): String {
                    if (response.body() != null) return response.body()!!.string()
                    throw IllegalStateException("网络请求错误")
                }

                override fun onSuccess(response: Response<String>) {
                    json(listResult, response.body(), sourceBean.getKey())
                }

                override fun onError(response: Response<String>) {
                    super.onError(response)
                    listResult.postValue(null)
                }
            })
        } else {
            listResult.postValue(null)
        }
    }

    interface HomeRecCallback {
        fun done(videos: List<Movie.Video>?)
    }

    //    homeVideoContent
    fun getHomeRecList(sourceBean: SourceBean, ids: ArrayList<String>?, callback: HomeRecCallback) {
        val type = sourceBean.getType()
        if (type == 3) {
            val waitResponse = Runnable {
                val executor = Executors.newSingleThreadExecutor()
                val future = executor.submit(Callable<String> {
                    val sp = ApiConfig.get().getCSP(sourceBean)
                    sp!!.homeVideoContent()
                })
                var payload: String? = null
                try {
                    payload = future.get(20, TimeUnit.SECONDS)
                } catch (e: TimeoutException) {
                    e.printStackTrace()
                    future.cancel(true)
                } catch (e: Exception) {
                    e.printStackTrace()
                } finally {
                    if (payload != null) {
                        val absXmlData = json(null, payload, sourceBean.getKey())
                        if (absXmlData != null && absXmlData.movie != null && absXmlData.movie.videoList != null) {
                            callback.done(absXmlData.movie.videoList)
                        } else {
                            callback.done(null)
                        }
                    } else {
                        callback.done(null)
                    }
                    try {
                        executor.shutdown()
                    } catch (th: Throwable) {
                        th.printStackTrace()
                    }
                }
            }
            spThreadPool.execute(waitResponse)
        } else if (type == 0 || type == 1) {
            OkGo.get<String>(sourceBean.getApi())
                .tag("detail")
                .params("ac", if (sourceBean.getType() == 0) "videolist" else "detail")
                .params("ids", TextUtils.join(",", ids))
                .execute(object : AbsCallback<String>() {
                    override fun convertResponse(response: okhttp3.Response): String {
                        if (response.body() != null) {
                            return response.body()!!.string()
                        } else {
                            throw IllegalStateException("网络请求错误")
                        }
                    }

                    override fun onSuccess(response: Response<String>) {
                        val parsed: AbsXml?
                        if (sourceBean.getType() == 0) {
                            val xmlContent = response.body()
                            parsed = xml(null, xmlContent, sourceBean.getKey())
                        } else {
                            val jsonContent = response.body()
                            parsed = json(null, jsonContent, sourceBean.getKey())
                        }
                        if (parsed != null && parsed.movie != null && parsed.movie.videoList != null) {
                            callback.done(parsed.movie.videoList)
                        } else {
                            callback.done(null)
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
        var srcKey = sourceKey
        var targetUrl = urlid
        if (targetUrl!!.startsWith("push://") && ApiConfig.get().getSource(PUSH_AGENT) != null) {
            var pushUrl: String = targetUrl.substring(7)
            if (pushUrl.startsWith("b64:")) {
                try {
                    pushUrl = String(
                        Base64.decode(pushUrl.substring(4), Base64.DEFAULT or Base64.URL_SAFE or Base64.NO_WRAP),
                        "UTF-8"
                    )
                } catch (e: UnsupportedEncodingException) {
                    e.printStackTrace()
                }
            } else {
                pushUrl = URLDecoder.decode(pushUrl)
            }
            srcKey = if (isCastPushUrl(pushUrl)) PUSH_FALLBACK else PUSH_AGENT
            targetUrl = pushUrl
        } else if (PUSH_AGENT == srcKey && isCastPushUrl(targetUrl)) {
            srcKey = PUSH_FALLBACK
        }
        val id: String = targetUrl!!

        val sourceBean = ApiConfig.get().getSource(srcKey)
        if (isPushFallback(srcKey, sourceBean)) {
            detailResult.postValue(createPushDetail(id, srcKey))
            return
        }
        val bean: SourceBean = sourceBean!!
        val type = bean.getType()
        if (type == 3) {
            spThreadPool.execute(Runnable {
                val executor = Executors.newSingleThreadExecutor()
                val future = executor.submit(Callable<String> {
                    val sp = ApiConfig.get().getCSP(bean)
                    val ids = ArrayList<String>()
                    ids.add(id)
                    try {
                        sp!!.detailContent(ids)
                    } catch (e: Exception) {
                        LOG.i("echo--getDetail--error: " + e.message)
                        ""
                    }
                })

                var payload: String? = null
                try {
                    payload = future.get(if (fallback) 6L else 30L, TimeUnit.SECONDS)
                } catch (e: TimeoutException) {
                    LOG.i("echo--getDetail--timeout")
                    future.cancel(true)
                } catch (e: Exception) {
                    LOG.i("echo--getDetail--error: " + e.message)
                } finally {
                    json(detailResult, payload, bean.getKey())
                    executor.shutdown()
                }
            })
        } else if (type == 0 || type == 1 || type == 4) {
            var extend = bean.getExt()
            extend = if (fallback) getFixUrl(extend, 6L) else getFixUrl(extend)

            val request: GetRequest<String> = OkGo.get<String>(bean.getApi())
                .tag("detail")
                .params("ac", if (type == 0) "videolist" else "detail")
                .params("ids", id)
            // 当 extend 不为空且非空字符串时添加参数
            if (extend != null && !extend.isEmpty()) {
                request.params("extend", extend)
            }
            request.execute(object : AbsCallback<String>() {
                override fun convertResponse(response: okhttp3.Response): String {
                    if (response.body() != null) {
                        return response.body()!!.string()
                    } else {
                        throw IllegalStateException("网络请求错误")
                    }
                }

                override fun onSuccess(response: Response<String>) {
                    if (type == 0) {
                        val xmlContent = response.body()
                        xml(detailResult, xmlContent, bean.getKey())
                    } else {
                        val jsonContent = response.body()
                        LOG.i(jsonContent)
                        json(detailResult, jsonContent, bean.getKey())
                    }
                }

                override fun onError(response: Response<String>) {
                    super.onError(response)
                    json(detailResult, "", bean.getKey())
                }
            })
        } else {
            val data = AbsXml()
            data.sourceKey = srcKey
            detailResult.postValue(data)
        }
    }

    fun action(sourceKey: String, action: String?) {
        val sourceBean = ApiConfig.get().getSource(sourceKey)
        if (sourceBean == null || action == null) {
            actionResult.postValue(null)
            return
        }
        if (sourceBean.getType() == 3) {
            spThreadPool.execute(Runnable {
                try {
                    val sp = ApiConfig.get().getCSP(sourceBean)
                    val jsonContent = sp!!.action(action)
                    actionResult.postValue(if (TextUtils.isEmpty(jsonContent)) null else JSONObject(jsonContent))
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
    fun getSearch(sourceKey: String?, wd: String) {
        getSearch(sourceKey, wd, "")
    }

    fun getSearch(sourceKey: String?, wd: String, searchToken: String) {
        getSearch(sourceKey, wd, searchToken, searchResult, "search")
    }

    fun getDetailFallbackSearch(sourceKey: String?, wd: String, searchToken: String) {
        getSearch(sourceKey, wd, searchToken, detailFallbackSearchResult, "detail_fallback_search")
    }

    private fun getSearch(
        sourceKey: String?,
        wd: String,
        searchToken: String,
        result: MutableLiveData<AbsXml>,
        requestTag: String
    ) {
        val sourceBean = ApiConfig.get().getSource(sourceKey)
        if (sourceBean == null) {
            postEmptySearchResult(result, sourceKey, searchToken)
            return
        }
        val type = sourceBean.getType()
        if (type == 3) {
            try {
                val sp = ApiConfig.get().getCSP(sourceBean)
                val search = sp!!.searchContent(wd, false)
                if (!TextUtils.isEmpty(search)) {
                    json(result, search, sourceBean.getKey(), searchToken)
                } else {
                    json(result, "", sourceBean.getKey(), searchToken)
                }
            } catch (th: Throwable) {
                th.printStackTrace()
                json(result, "", sourceBean.getKey(), searchToken)
            }
        } else if (type == 0 || type == 1) {
            OkGo.get<String>(sourceBean.getApi())
                .params("wd", wd)
                .params(if (type == 1) "ac" else null, if (type == 1) "detail" else null)
                .tag(requestTag)
                .execute(object : AbsCallback<String>() {
                    override fun convertResponse(response: okhttp3.Response): String {
                        if (response.body() != null) {
                            return response.body()!!.string()
                        } else {
                            throw IllegalStateException("网络请求错误")
                        }
                    }

                    override fun onSuccess(response: Response<String>) {
                        if (type == 0) {
                            val xmlContent = response.body()
                            xml(result, xmlContent, sourceBean.getKey(), searchToken)
                        } else {
                            val jsonContent = response.body()
                            json(result, jsonContent, sourceBean.getKey(), searchToken)
                        }
                    }

                    override fun onError(response: Response<String>) {
                        super.onError(response)
                        postEmptySearchResult(result, sourceBean.getKey(), searchToken)
                    }
                })
        } else if (type == 4) {
            val searchWd = wd
            httpPrepareThreadPool.execute(Runnable {
                var extend = sourceBean.getExt()
                extend = getFixUrlDirect(extend)
                var queryWd = searchWd
                try {
                    queryWd = URLEncoder.encode(queryWd, "UTF-8")
                } catch (e: UnsupportedEncodingException) {
                    e.printStackTrace()
                }

                val request: GetRequest<String> = OkGo.get<String>(sourceBean.getApi())
                    .tag(requestTag)
                    .params("wd", queryWd)
                    .params("ac", "detail")
                    .params("quick", "false")
                // 当 extend 不为空且非空字符串时添加参数
                if (extend != null && !extend.isEmpty()) {
                    request.params("extend", extend)
                }
                request.execute(object : AbsCallback<String>() {
                    override fun convertResponse(response: okhttp3.Response): String {
                        if (response.body() != null) {
                            return response.body()!!.string()
                        } else {
                            LOG.i("echo-t4 search-网络请求错误")
                            throw IllegalStateException("网络请求错误")
                        }
                    }

                    override fun onSuccess(response: Response<String>) {
                        val jsonContent = response.body()
                        json(result, jsonContent, sourceBean.getKey(), searchToken)
                    }

                    override fun onError(response: Response<String>) {
                        LOG.i("echo-t4 search-onError")
                        super.onError(response)
                        postEmptySearchResult(result, sourceBean.getKey(), searchToken)
                    }
                })
            })
        } else {
            postEmptySearchResult(result, sourceBean.getKey(), searchToken)
        }
    }

    // searchContent
    fun getQuickSearch(sourceKey: String?, wd: String) {
        getQuickSearch(sourceKey, wd, "")
    }

    fun getQuickSearch(sourceKey: String?, wd: String, searchToken: String) {
        val sourceBean = ApiConfig.get().getSource(sourceKey)
        if (sourceBean == null) {
            postEmptySearchResult(quickSearchResult, sourceKey, searchToken)
            return
        }
        val type = sourceBean.getType()
        if (type == 3) {
            try {
                val sp = ApiConfig.get().getCSP(sourceBean)
                json(quickSearchResult, sp!!.searchContent(wd, true), sourceBean.getKey(), searchToken)
            } catch (th: Throwable) {
                th.printStackTrace()
                postEmptySearchResult(quickSearchResult, sourceBean.getKey(), searchToken)
            }
        } else if (type == 0 || type == 1) {
            OkGo.get<String>(sourceBean.getApi())
                .params("wd", wd)
                .params(if (type == 1) "ac" else null, if (type == 1) "detail" else null)
                .tag("quick_search")
                .execute(object : AbsCallback<String>() {
                    override fun convertResponse(response: okhttp3.Response): String {
                        if (response.body() != null) {
                            return response.body()!!.string()
                        } else {
                            throw IllegalStateException("网络请求错误")
                        }
                    }

                    override fun onSuccess(response: Response<String>) {
                        if (type == 0) {
                            val xmlContent = response.body()
                            xml(quickSearchResult, xmlContent, sourceBean.getKey(), searchToken)
                        } else {
                            val jsonContent = response.body()
                            json(quickSearchResult, jsonContent, sourceBean.getKey(), searchToken)
                        }
                    }

                    override fun onError(response: Response<String>) {
                        super.onError(response)
                        postEmptySearchResult(quickSearchResult, sourceBean.getKey(), searchToken)
                    }
                })
        } else if (type == 4) {
            val searchWd = wd
            httpPrepareThreadPool.execute(Runnable {
                var extend = sourceBean.getExt()
                extend = getFixUrlDirect(extend)

                val request: GetRequest<String> = OkGo.get<String>(sourceBean.getApi())
                    .tag("search")
                    .params("wd", searchWd)
                    .params("ac", "detail")
                    .params("quick", "true")
                // 当 extend 不为空且非空字符串时添加参数
                if (extend != null && !extend.isEmpty()) {
                    request.params("extend", extend)
                }
                request.execute(object : AbsCallback<String>() {
                    override fun convertResponse(response: okhttp3.Response): String {
                        if (response.body() != null) {
                            return response.body()!!.string()
                        } else {
                            throw IllegalStateException("网络请求错误")
                        }
                    }

                    override fun onSuccess(response: Response<String>) {
                        val jsonContent = response.body()
                        LOG.i(jsonContent)
                        json(quickSearchResult, jsonContent, sourceBean.getKey(), searchToken)
                    }

                    override fun onError(response: Response<String>) {
                        super.onError(response)
                        postEmptySearchResult(quickSearchResult, sourceBean.getKey(), searchToken)
                    }
                })
            })
        } else {
            postEmptySearchResult(quickSearchResult, sourceBean.getKey(), searchToken)
        }
    }

    // playerContent
    fun getPlay(sourceKey: String?, playFlag: String, progressKey: String?, url: String?, subtitleKey: String?) {
        val requestSeq = playRequestSeq.incrementAndGet()
        val sourceBean = ApiConfig.get().getSource(sourceKey)
        val pushFallback = isPushFallback(sourceKey, sourceBean)
        val pushUrl = if (pushFallback) parsePushUrl(url) else createPushUrl(url)
        val requestUrl: String = pushUrl.url
        if (pushFallback) {
            postPlayResult(requestSeq, createPushPlayResult(url, pushUrl, progressKey, subtitleKey, playFlag))
            return
        }
        val bean: SourceBean = sourceBean!!
        val type = bean.getType()
        if (type == 3) {
            spThreadPool.execute(Runnable {
                val executor = Executors.newSingleThreadExecutor()
                val future = executor.submit(Callable<String> {
                    val sp = ApiConfig.get().getCSP(bean)
                    if (TextUtils.isEmpty(requestUrl)) {
                        ""
                    } else {
                        try {
                            LOG.i("echo--getPlay--id: $requestUrl")
                            sp!!.playerContent(playFlag, requestUrl, ApiConfig.get().getVipParseFlags())
                        } catch (e: Exception) {
                            LOG.i("echo--getPlay--error: " + e.message)
                            ""
                        }
                    }
                })

                try {
                    val jsonContent = future.get(bean.getPlayTimeoutSeconds(), TimeUnit.SECONDS)
                    LOG.i("echo--getPlay--result:$jsonContent")
                    // 处理返回的 JSON
                    if (!TextUtils.isEmpty(jsonContent)) {
                        val result = normalizePlayerResult(JSONObject(jsonContent))!!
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
                    } else {
                        postPlayResult(requestSeq, null)
                    }
                } catch (e: TimeoutException) {
                    // 如果超时了，处理超时逻辑
                    LOG.i("echo--getPlay--timeout")
                    future.cancel(true)
                    postPlayResult(requestSeq, null)
                } catch (e: Exception) {
                    // 捕获其他异常
                    LOG.i("echo--getPlay--error: " + e.message)
                    postPlayResult(requestSeq, null)
                } finally {
                    executor.shutdown()
                }
            })
        } else if (type == 0 || type == 1) {
            val result = JSONObject()
            try {
                result.put("key", url)
                val playUrl = bean.getPlayerUrl().trim()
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
            var extend = bean.getExt()
            extend = getFixUrl(extend)

            val request: GetRequest<String> = OkGo.get<String>(bean.getApi())
                .tag("play")
                .params("play", requestUrl)
                .params("flag", playFlag)
            // 当 extend 不为空且非空字符串时添加参数
            if (extend != null && !extend.isEmpty()) {
                request.params("extend", extend)
            }
            request.execute(object : AbsCallback<String>() {
                override fun convertResponse(response: okhttp3.Response): String {
                    if (response.body() != null) {
                        return response.body()!!.string()
                    } else {
                        throw IllegalStateException("网络请求错误")
                    }
                }

                override fun onSuccess(response: Response<String>) {
                    val jsonContent = response.body()
                    LOG.i(jsonContent)
                    try {
                        val result = normalizePlayerResult(JSONObject(jsonContent))!!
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
        } else {
            postPlayResult(requestSeq, null)
        }
    }

    fun cancelPlayRequest() {
        playRequestSeq.incrementAndGet()
    }

    private fun shouldDirectPlay(sourceBean: SourceBean?, requestUrl: String?): Boolean {
        return sourceBean != null &&
                !TextUtils.isEmpty(requestUrl) &&
                (requestUrl!!.startsWith("http://") || requestUrl.startsWith("https://"))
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
            } else if (playUrl.length == 0 &&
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
        return PUSH_FALLBACK == sourceKey || (sourceBean != null && PUSH_AGENT == sourceBean.getKey() && sourceBean.getType() == -1)
    }

    private fun isCastPushUrl(url: String?): Boolean {
        return !TextUtils.isEmpty(url) && url!!.contains(PUSH_HEADERS_MARKER)
    }

    private fun createPushDetail(url: String, sourceKey: String): AbsXml {
        val data = AbsXml()
        data.sourceKey = sourceKey
        val movie = Movie()
        movie.videoList = ArrayList()
        val video = Movie.Video()
        video.id = url
        video.name = url
        video.type = "推送"
        video.sourceKey = sourceKey
        video.urlBean = Movie.Video.UrlBean()
        video.urlBean.infoList = ArrayList()
        val urlInfo = Movie.Video.UrlBean.UrlInfo()
        urlInfo.flag = "推送"
        urlInfo.urls = "播放\$" + url
        urlInfo.beanList = ArrayList()
        urlInfo.beanList.add(Movie.Video.UrlBean.UrlInfo.InfoBean("播放", url))
        video.urlBean.infoList.add(urlInfo)
        movie.videoList.add(video)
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
            var header = result.optJSONObject("header")
            if (header == null) header = result.optJSONObject("headers")
            if (header == null) header = JSONObject()
            for (key in pushUrl.headers.keys) {
                header!!.put(key, pushUrl.headers[key])
            }
            result.put("header", header)
        } catch (ignored: Throwable) {
        }
    }

    private fun createPushUrl(rawUrl: String?): PushUrl {
        val pushUrl = PushUrl()
        pushUrl.url = if (rawUrl == null) "" else rawUrl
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
                if (!TextUtils.isEmpty(key)) pushUrl.headers.put(key, value)
            }
            pushUrl.url = pushUrl.url.substring(0, start) + pushUrl.url.substring(end + 1)
            return true
        } catch (ignored: Throwable) {
            return false
        }
    }

    private class PushUrl {
        var url = ""
        val headers = HashMap<String, String>()
    }

    private fun postPlayResult(requestSeq: Int, result: JSONObject?) {
        mainHandler.post {
            if (requestSeq != playRequestSeq.get()) {
                LOG.i("echo--getPlay--ignore stale result")
            } else {
                playResult.setValue(result)
            }
        }
    }

    private fun getFixUrl(extend: String?): String {
        return getFixUrl(extend, 20L)
    }

    private fun getFixUrl(extend: String?, timeoutSeconds: Long): String {
        if (TextUtils.isEmpty(extend)) return ""
        val url: String = extend!!
        if (!url.startsWith("http")) return url
        val key = MD5.string2MD5(url)!!
        if (extendCache.containsKey(key)) {
            LOG.i("echo-getFixUrl Cache")
            return extendCache[key]!!
        }
        val future = spThreadPool.submit(Callable<String> {
            var result: String = url
            if (url.startsWith("http://127.0.0.1")) {
                var path = url.replace(Regex("^http.+/file/"), FileUtils.getRootPath() + "/")
                path = path.replace("localhost/", "/")
                result = FileUtils.readFileToString(path, "UTF-8")
                result = tryMinifyJson(result)
                extendCache.putIfAbsent(key, result)
            } else if (url.startsWith("http")) {
                result = OkHttp.string(url, null)
                if (!result.isEmpty()) {
                    result = tryMinifyJson(result)
                    if (result.length > 2500) result = url
                    extendCache.putIfAbsent(key, result)
                }
            }
            result
        })

        try {
            return future.get(timeoutSeconds, TimeUnit.SECONDS)
        } catch (te: TimeoutException) {
            te.printStackTrace()
            future.cancel(true)
            return url
        } catch (e: Exception) {
            e.printStackTrace()
            return url
        }
    }

    private fun tryMinifyJson(raw: String): String {
        var text = raw
        try {
            text = text.trim()
            val jsonElement = JsonParser.parseString(text)
            return gson.toJson(jsonElement)
        } catch (e: Exception) {
            return text
        }
    }

    private fun getSortFilter(obj: JsonObject): MovieSort.SortFilter {
        val key = obj.get("key")!!.asString
        val name = obj.get("name")!!.asString
        val kv = obj.getAsJsonArray("value")
        val values = LinkedHashMap<String, String>()
        for (ele in kv) {
            val eleObj = ele.asJsonObject
            val valuesKey = if (eleObj.has("n")) eleObj.get("n")!!.asString else ""
            val valuesValue = if (eleObj.has("v")) eleObj.get("v")!!.asString else ""
            values[valuesKey] = valuesValue
        }
        val filter = MovieSort.SortFilter()
        filter.key = key
        filter.name = name
        filter.values = values
        return filter
    }

    private fun sortJson(result: MutableLiveData<AbsSortXml>, jsonContent: String): AbsSortXml? {
        try {
            if (TextUtils.isEmpty(jsonContent)) {
                return AbsSortJson().toAbsSortXml()
            }
            val obj = JsonParser.parseString(jsonContent).asJsonObject
            val sortJsonData: AbsSortJson = gson.fromJson(obj, object : TypeToken<AbsSortJson>() {}.type)
            val data = sortJsonData.toAbsSortXml()
            try {
                if (obj.has("filters")) {
                    val sortFilters = LinkedHashMap<String, ArrayList<MovieSort.SortFilter>>()
                    val filters = obj.getAsJsonObject("filters")
                    for (key in filters.keySet()) {
                        val sortFilter = ArrayList<MovieSort.SortFilter>()
                        val one = filters.get(key)
                        if (one!!.isJsonObject) {
                            sortFilter.add(getSortFilter(one.asJsonObject))
                        } else {
                            for (ele in one.asJsonArray) {
                                sortFilter.add(getSortFilter(ele.asJsonObject))
                            }
                        }
                        sortFilters[key] = sortFilter
                    }
                    if (data.classes != null && data.classes.sortList != null) {
                        for (sort in data.classes.sortList) {
                            if (sortFilters.containsKey(sort.id) && sortFilters[sort.id] != null) {
                                sort.filters = sortFilters[sort.id]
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

    private fun sortXml(result: MutableLiveData<AbsSortXml>, xmlContent: String): AbsSortXml? {
        try {
            val xstream = XStream(DomDriver()) //创建Xstram对象
            xstream.autodetectAnnotations(true)
            xstream.processAnnotations(AbsSortXml::class.java)
            xstream.ignoreUnknownElements()
            val data = xstream.fromXML(xmlContent) as AbsSortXml
            for (sort in data.classes.sortList) {
                if (sort.filters == null) {
                    sort.filters = ArrayList<MovieSort.SortFilter>()
                }
            }
            return data
        } catch (e: Exception) {
            return null
        }
    }

    private fun absXml(data: AbsXml, sourceKey: String?) {
        absXml(data, sourceKey, "")
    }

    private fun absXml(data: AbsXml, sourceKey: String?, searchToken: String) {
        data.sourceKey = sourceKey
        data.searchToken = searchToken
        if (data.movie != null && data.movie.videoList != null) {
            for (video in data.movie.videoList) {
                if (video.urlBean != null && video.urlBean.infoList != null) {
                    for (urlInfo in video.urlBean.infoList) {
                        val str: List<String> =
                            if (urlInfo.urls.contains("#")) urlInfo.urls.split("#") else listOf(urlInfo.urls)
                        val infoBeanList = ArrayList<Movie.Video.UrlBean.UrlInfo.InfoBean>()
                        for (s in str) {
                            val ss = s.split("$", limit = 2)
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

    private fun checkPush(data: AbsXml): AbsXml {
        if (data.movie != null && data.movie.videoList != null && data.movie.videoList.size > 0) {
            val video = data.movie.videoList.get(0)
            if (video != null && video.urlBean != null && video.urlBean.infoList != null && video.urlBean.infoList.size > 0) {
                for (i in 0 until video.urlBean.infoList.size) {
                    val urlinfo = video.urlBean.infoList.get(i)
                    if (urlinfo != null && urlinfo.beanList != null && !urlinfo.beanList.isEmpty()) {
                        for (infoBean in urlinfo.beanList) {
                            if (infoBean.url.startsWith("push://")) {
                                var pushUrl: String = infoBean.url.substring(7)
                                if (pushUrl.startsWith("b64:")) {
                                    try {
                                        pushUrl = String(
                                            Base64.decode(
                                                pushUrl.substring(4),
                                                Base64.DEFAULT or Base64.URL_SAFE or Base64.NO_WRAP
                                            ),
                                            "UTF-8"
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
                                threadPool.execute(object : Runnable {
                                    override fun run() {
                                        val sb = ApiConfig.get().getSource("push_agent")
                                        if (sb == null) {
                                            countDownLatch.countDown()
                                            return
                                        }
                                        if (sb.getType() == 4) {
                                            OkGo.get<String>(sb.getApi())
                                                .tag("detail")
                                                .params("ac", "detail")
                                                .params("ids", finalPushUrl)
                                                .execute(object : AbsCallback<String>() {
                                                    override fun convertResponse(response: okhttp3.Response): String {
                                                        if (response.body() != null) {
                                                            return response.body()!!.string()
                                                        } else {
                                                            return ""
                                                        }
                                                    }

                                                    override fun onSuccess(response: Response<String>) {
                                                        val res = response.body()
                                                        if (!TextUtils.isEmpty(res)) {
                                                            try {
                                                                val absJson: AbsJson? = gson.fromJson(
                                                                    res,
                                                                    object : TypeToken<AbsJson>() {}.type
                                                                )
                                                                resData[0] = absJson!!.toAbsXml()
                                                                absXml(resData[0]!!, sb.getKey())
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
                                                val ids = ArrayList<String>()
                                                ids.add(finalPushUrl)
                                                val res = sp!!.detailContent(ids)
                                                if (!TextUtils.isEmpty(res)) {
                                                    try {
                                                        val absJson: AbsJson? = gson.fromJson(
                                                            res,
                                                            object : TypeToken<AbsJson>() {}.type
                                                        )
                                                        resData[0] = absJson!!.toAbsXml()
                                                        absXml(resData[0]!!, sb.getKey())
                                                    } catch (e: Exception) {
                                                        e.printStackTrace()
                                                    }
                                                }
                                            } catch (th: Throwable) {
                                                th.printStackTrace()
                                            }
                                            countDownLatch.countDown()
                                        }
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
                                    if (res.movie != null && res.movie.videoList != null && res.movie.videoList.size > 0) {
                                        val resVideo = res.movie.videoList.get(0)
                                        if (resVideo != null && resVideo.urlBean != null && resVideo.urlBean.infoList != null && resVideo.urlBean.infoList.size > 0) {
                                            if (urlinfo.beanList.size == 1) {
                                                video.urlBean.infoList.remove(i)
                                            } else {
                                                urlinfo.beanList.remove(infoBean)
                                            }
                                            for (resUrlinfo in resVideo.urlBean.infoList) {
                                                if (resUrlinfo != null && resUrlinfo.beanList != null && !resUrlinfo.beanList.isEmpty()) {
                                                    video.urlBean.infoList.add(resUrlinfo)
                                                }
                                            }
                                            video.sourceKey = PUSH_AGENT
                                            return data
                                        }
                                    }
                                }
                                infoBean.name = "解析失败 >>> " + infoBean.name
                            }
                        }
                    }
                }
            }
        }
        return data
    }

    fun checkThunder(data: AbsXml, index: Int) {
        var thunderParse = false
        if (data.movie != null && data.movie.videoList != null && data.movie.videoList.size == 1) {
            val video = data.movie.videoList.get(0)
            if (video != null && video.urlBean != null && video.urlBean.infoList != null) {
                var hasThunder = false
                thunderLoop@ for (idx in 0 until video.urlBean.infoList.size) {
                    val urlInfo = video.urlBean.infoList.get(idx)
                    for (infoBean in urlInfo.beanList) {
                        if (Thunder.isSupportUrl(infoBean.url)) {
                            hasThunder = true
                            break@thunderLoop
                        }
                    }
                }
                if (hasThunder) {
                    thunderParse = true
                    Thunder.parse(App.getInstance(), video.urlBean, object : Thunder.ThunderCallback {
                        override fun status(code: Int, info: String) {
                            if (code >= 0) {
                                LOG.i(info)
                            } else {
                                video.urlBean.infoList.get(0).beanList.get(0).name = info
                                detailResult.postValue(data)
                            }
                        }

                        override fun list(urlMap: MutableMap<Int, String>?) {
                            for (key in urlMap!!.keys) {
                                val playList = urlMap[key]
                                video.urlBean.infoList.get(key).urls = playList
                                val str = playList!!.split("#")
                                val infoBeanList = ArrayList<Movie.Video.UrlBean.UrlInfo.InfoBean>()
                                for (s in str) {
                                    if (s.contains("$")) {
                                        val ss = s.split("$", limit = 2)
                                        if (ss.isNotEmpty()) {
                                            if (ss.size >= 2) {
                                                infoBeanList.add(
                                                    Movie.Video.UrlBean.UrlInfo.InfoBean(
                                                        ss[0],
                                                        ss[1]
                                                    )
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
                                video.urlBean.infoList.get(key).beanList = infoBeanList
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

    private fun xml(result: MutableLiveData<AbsXml>?, xmlContent: String?, sourceKey: String?): AbsXml? {
        return xml(result, xmlContent, sourceKey, "")
    }

    private fun xml(result: MutableLiveData<AbsXml>?, xmlContent: String?, sourceKey: String?, searchToken: String): AbsXml? {
        try {
            val xstream = XStream(DomDriver()) //创建Xstram对象
            xstream.autodetectAnnotations(true)
            xstream.processAnnotations(AbsXml::class.java)
            xstream.ignoreUnknownElements()
            var content = xmlContent
            if (content!!.contains("<year></year>")) {
                content = content.replace("<year></year>", "<year>0</year>")
            }
            if (content.contains("<state></state>")) {
                content = content.replace("<state></state>", "<state>0</state>")
            }
            val data = xstream.fromXML(content) as AbsXml
            absXml(data, sourceKey, searchToken)
            if (searchResult == result) {
                EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_SEARCH_RESULT, data))
            } else if (quickSearchResult == result) {
                EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_QUICK_SEARCH_RESULT, data))
            } else if (result != null) {
                if (result == detailResult) {
                    val pushed = checkPush(data)
                    checkThunder(pushed, 0)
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

    private fun json(result: MutableLiveData<AbsXml>?, jsonContent: String?, sourceKey: String?): AbsXml? {
        return json(result, jsonContent, sourceKey, "")
    }

    private fun json(result: MutableLiveData<AbsXml>?, jsonContent: String?, sourceKey: String?, searchToken: String): AbsXml? {
        try {
            val absJson: AbsJson = gson.fromJson(jsonContent, object : TypeToken<AbsJson>() {}.type)
            val data = absJson.toAbsXml()
            absXml(data, sourceKey, searchToken)
            if (searchResult == result) {
                EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_SEARCH_RESULT, data))
            } else if (quickSearchResult == result) {
                EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_QUICK_SEARCH_RESULT, data))
            } else if (result != null) {
                if (result == detailResult) {
                    val pushed = checkPush(data)
                    checkThunder(pushed, 0)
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
        val url: String = extend!!
        if (!url.startsWith("http")) return url
        val key = MD5.string2MD5(url)!!
        if (extendCache.containsKey(key)) {
            return extendCache[key]!!
        }
        var result: String = url
        try {
            if (url.startsWith("http://127.0.0.1")) {
                var path = url.replace(Regex("^http.+/file/"), FileUtils.getRootPath() + "/")
                path = path.replace("localhost/", "/")
                result = FileUtils.readFileToString(path, "UTF-8")
                result = tryMinifyJson(result)
                extendCache.putIfAbsent(key, result)
            } else {
                result = OkHttp.string(url, null)
                if (!TextUtils.isEmpty(result)) {
                    result = tryMinifyJson(result)
                    if (result.length > 2500) result = url
                    extendCache.putIfAbsent(key, result)
                }
            }
        } catch (th: Throwable) {
            th.printStackTrace()
            return url
        }
        return result
    }

    private fun postEmptySearchResult(result: MutableLiveData<AbsXml>?, sourceKey: String?) {
        postEmptySearchResult(result, sourceKey, "")
    }

    private fun postEmptySearchResult(result: MutableLiveData<AbsXml>?, sourceKey: String?, searchToken: String) {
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

    private fun postSearchResult(result: MutableLiveData<AbsXml>, data: AbsXml) {
        if (result === detailFallbackSearchResult) {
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

    companion object {
        private const val PUSH_AGENT = "push_agent"
        private const val PUSH_FALLBACK = "push_fallback"
        private const val PUSH_HEADERS_MARKER = "@Headers="

        @JvmField
        val spThreadPool: ExecutorService = Executors.newSingleThreadExecutor()

        private val httpPrepareThreadPool: ExecutorService = Executors.newFixedThreadPool(3)

        //homeContent缓存，最多存储5个sourceKey的AbsSortXml对象
        private val sortCache: MutableMap<String, AbsSortXml?> =
            object : LinkedHashMap<String, AbsSortXml?>(5, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AbsSortXml?>?): Boolean {
                    return size > 5
                }
            }

        @JvmStatic
        fun clearSortCache(sourceKey: String) {
            sortCache.remove(sourceKey)
        }

        @JvmStatic
        fun clearRuntimeCache() {
            sortCache.clear()
            extendCache.clear()
        }

        private val extendCache: ConcurrentHashMap<String, String> = ConcurrentHashMap()
    }
}
