package com.github.tvbox.osc.ui.activity

import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.ui.component.BlinkActionSheet
import com.github.tvbox.osc.ui.component.BlinkButton
import com.github.tvbox.osc.ui.component.BlinkFilterChip
import com.github.tvbox.osc.ui.component.BlinkSearchBar
import com.github.tvbox.osc.ui.component.BlinkSectionCard
import com.github.tvbox.osc.ui.component.PosterImage
import com.github.tvbox.osc.ui.component.SheetAction
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.adaptiveSpanCount
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography
import androidx.lifecycle.ViewModelProvider
import com.github.catvod.crawler.JsLoader
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.R
import com.github.tvbox.osc.base.ComposeActivity
import com.github.tvbox.osc.bean.AbsXml
import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.event.ServerEvent
import com.github.tvbox.osc.ui.component.VodGridCard
import com.github.tvbox.osc.ui.component.vodKey
import com.github.tvbox.osc.ui.dialog.SearchCheckboxDialog
import com.github.tvbox.osc.util.ClipboardHelper
import com.github.tvbox.osc.util.DetailPrefetcher
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.HistoryHelper
import com.github.tvbox.osc.util.SearchHelper
import com.github.tvbox.osc.viewmodel.SourceViewModel
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.lzy.okgo.OkGo
import com.lzy.okgo.callback.AbsCallback
import com.lzy.okgo.model.Response
import com.orhanobut.hawk.Hawk
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode
import java.net.URLEncoder
import java.util.Collections
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * 搜索页（Compose）：多源并发搜索 + 热词/历史，竖屏布局。
 */
class SearchActivity : ComposeActivity() {

    companion object {
        private const val HOT_SEARCH_URL =
            "https://movie.douban.com/j/search_subjects?type=tv&tag=%E7%83%AD%E9%97%A8&sort=recommend&page_limit=20&page_start=0"
        /**
         * 片名联想：爱奇艺 suggest。
         * 豆瓣 subject_suggest 只回精确片名，输入一个字往往只有 1 条；
         * 爱奇艺会返回「嫁金钗」「嫁金钗免费观看」这类查询补全，联想才够用。
         */
        private const val SUGGEST_URL = "https://suggest.video.iqiyi.com/?if=mobile&key="
        private const val SUGGEST_TAG = "search_suggest"
        private const val SUGGEST_DELAY_MS = 250L
        private const val SUGGEST_LIMIT = 12
        private const val SUGGEST_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"
        private const val SEARCH_THREAD_COUNT = 6
        private val SEARCH_MAX_THREAD_COUNT =
            if (Build.VERSION.SDK_INT >= 35) 24 else if (Build.VERSION.SDK_INT >= 30) 18 else 12
        private const val SEARCH_NEXT_BATCH_SECONDS = 3L
        private const val SEARCH_SITE_TIMEOUT_SECONDS = 15L
        private val DEFAULT_HOT_WORDS = arrayOf(
            "家业", "主角", "低智商犯罪", "苏超", "书卷一梦",
            "美人余", "藏海传", "长安的荔枝", "庆余年", "凡人修仙传"
        )

        private var mCheckSources: HashMap<String, String>? = null
        private var hots: ArrayList<String>? = null
        private var hotWordsRequested = false

        @JvmStatic
        fun setCheckedSourcesForSearch(checkedSources: HashMap<String, String>?) {
            mCheckSources = checkedSources
        }
    }

    // ===== UI 状态 =====
    private var keyword by mutableStateOf("")
    private var words by mutableStateOf<List<String>>(emptyList())
    /** 在线联想结果（输入中展示，优先于本地匹配） */
    private var suggestWords by mutableStateOf<List<String>>(emptyList())
    private val suggestHandler by lazy { Handler(Looper.getMainLooper()) }
    private var suggestSeq = 0
    private var results by mutableStateOf<List<Movie.Video>>(emptyList())
    private var loading by mutableStateOf(false)
    private var empty by mutableStateOf(false)
    private var gridMode by mutableStateOf(false)
    /** 热门搜索（与历史分开展示） */
    private var hotChips by mutableStateOf<List<String>>(emptyList())
    /** 搜索历史 */
    private var historyChips by mutableStateOf<List<String>>(emptyList())
    /** 聚合搜索 / 精准搜索 */
    private var fastMode by mutableStateOf(Hawk.get(HawkConfig.FAST_SEARCH_MODE, true))
    /** 当前勾选的搜索源数量 */
    private var sourceCount by mutableStateOf(0)
    /** 结果分源筛选：null 表示全部 */
    private var sourceFilter by mutableStateOf<String?>(null)
    /** 剪贴板识别结果：非空时弹提示条 */
    private var clipboardCandidate by mutableStateOf<ClipboardHelper.Candidate?>(null)
    private val clipboardHandler by lazy { Handler(Looper.getMainLooper()) }

    // ===== 业务字段 =====
    private var sourceViewModel: SourceViewModel? = null
    private var searchTitle = ""
    private var searchCheckboxDialog: SearchCheckboxDialog? = null

    private var searchExecutorService: ExecutorService? = null
    private var searchTimeoutExecutor: ScheduledExecutorService? = null
    private val allRunCount = AtomicInteger(0)
    private val pendingSearchKeys: MutableSet<String> =
        Collections.synchronizedSet(HashSet<String>())
    private val waitingSearchTasks: MutableList<SearchTask> =
        Collections.synchronizedList(ArrayList<SearchTask>())
    private val startedSearchKeys: MutableSet<String> =
        Collections.synchronizedSet(HashSet<String>())
    private val releasedSearchKeys: MutableSet<String> =
        Collections.synchronizedSet(HashSet<String>())
    private val searchTokenSeq = AtomicInteger(0)
    private var currentSearchToken = ""
    private var searchPaused = false
    private val detailFallbackSearchResults = ArrayList<Movie.Video>()
    private val folderHistory = ArrayList<List<Movie.Video>>()
    private var folderLoading = false

    override fun init() {
        EventBus.getDefault().register(this)
        gridMode = Hawk.get(HawkConfig.SEARCH_VIEW, 0) != 0
        sourceViewModel = ViewModelProvider(this).get(SourceViewModel::class.java)
        sourceViewModel?.listResult?.observe(this) { data ->
            if (!folderLoading) return@observe
            folderLoading = false
            val videos = data?.movie?.videoList
            if (videos == null) {
                loading = false
                empty = true
                return@observe
            }
            loading = false
            empty = false
            results = videos.toList()
        }
        super.init()
        initData()
    }

    override fun onResume() {
        super.onResume()
        if (searchPaused) resumePausedSearches()
        refreshWordChips()
        clipboardHandler.postDelayed({ checkClipboard() }, 350L)
    }

    /** 智能剪贴板识别：搜索页前台时读取剪贴板，识别到片名或链接后给出操作提示 */
    private fun checkClipboard() {
        if (isFinishing || isDestroyed || clipboardCandidate != null) return
        val candidate = ClipboardHelper.detect(this) ?: return
        ClipboardHelper.markHandled(candidate.raw)
        clipboardCandidate = candidate
    }

    private fun buildClipboardActions(candidate: ClipboardHelper.Candidate): List<SheetAction> {
        val actions = ArrayList<SheetAction>()
        val url = candidate.url
        if (!url.isNullOrEmpty()) {
            actions.add(SheetAction(label = "打开链接", iconRes = R.drawable.icon_play) {
                openClipboardUrl(url)
            })
        }
        val word = candidate.keyword
        if (word.isNotEmpty()) {
            actions.add(SheetAction(label = "搜索「$word」", iconRes = R.drawable.icon_search) {
                keyword = word
                hiddenImm()
                clearSuggest()
                startSearch(word)
            })
        }
        return actions
    }

    private fun openClipboardUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (th: Throwable) {
            toast("未找到可打开链接的应用")
        }
    }

    private fun initData() {
        initCheckedSourcesForSearch()
        val title = intent?.getStringExtra("title")
        if (!title.isNullOrEmpty()) {
            keyword = title
            loading = true
            if (Hawk.get(HawkConfig.FAST_SEARCH_MODE, true)) {
                val bundle = Bundle()
                bundle.putString("title", title)
                jumpActivity(FastSearchActivity::class.java, bundle)
            } else {
                search(title)
            }
        }
        refreshWordChips()
        if (!hots.isNullOrEmpty()) {
            setHotWordsData(hots!!)
            return
        }
        if (hotWordsRequested) return
        hotWordsRequested = true
        loadHotWords()
    }

    private fun refreshWordChips() {
        val history: ArrayList<String> = Hawk.get(HawkConfig.SEARCH_HISTORY, ArrayList<String>())
        val merged = ArrayList<String>()
        hots?.let { merged.addAll(it) }
        history.forEach { if (!merged.contains(it)) merged.add(it) }
        if (merged.isEmpty()) merged.addAll(DEFAULT_HOT_WORDS)
        words = merged
        historyChips = history.toList()
        val hotBase: List<String> = hots ?: DEFAULT_HOT_WORDS.toList()
        // 热搜榜单固定 20 条，两列各 10 条
        hotChips = hotBase.take(20)
    }

    /** 清空搜索历史 */
    private fun clearHistory() {
        Hawk.put(HawkConfig.SEARCH_HISTORY, ArrayList<String>())
        refreshWordChips()
        toast("已清空搜索历史")
    }

    /** 删除单条搜索历史（长按标签） */
    private fun removeHistory(word: String) {
        val history: ArrayList<String> = Hawk.get(HawkConfig.SEARCH_HISTORY, ArrayList<String>())
        if (!history.remove(word)) return
        Hawk.put(HawkConfig.SEARCH_HISTORY, history)
        refreshWordChips()
    }

    /** 切换聚合 / 精准搜索 */
    private fun toggleSearchMode() {
        val next = !Hawk.get(HawkConfig.FAST_SEARCH_MODE, true)
        Hawk.put(HawkConfig.FAST_SEARCH_MODE, next)
        fastMode = next
        toast(if (next) "已切换为聚合搜索" else "已切换为精准搜索")
    }

    /** 切换结果视图：列表 / 网格 */
    private fun toggleViewMode() {
        val next = !gridMode
        gridMode = next
        Hawk.put(HawkConfig.SEARCH_VIEW, if (next) 1 else 0)
    }

    private fun loadHotWords() {
        OkGo.get<String>(HOT_SEARCH_URL)
            .headers("User-Agent", "Mozilla/5.0")
            .execute(object : AbsCallback<String>() {
                override fun convertResponse(response: okhttp3.Response): String = response.body()!!.string()

                override fun onSuccess(response: Response<String>) {
                    try {
                        val data = ArrayList<String>()
                        val text = response.body() ?: ""
                        val itemList = JsonParser.parseString(text).asJsonObject.get("subjects").asJsonArray
                        for (ele in itemList) {
                            val obj = ele as JsonObject
                            if (obj.has("title")) addHotWord(data, obj.get("title").asString)
                        }
                        if (data.isEmpty()) {
                            useDefaultHotWords()
                            return
                        }
                        cacheHotWords(data)
                    } catch (ignored: Throwable) {
                        useDefaultHotWords()
                    }
                }

                override fun onError(response: Response<String>) {
                    super.onError(response)
                    useDefaultHotWords()
                }
            })
    }

    private fun useDefaultHotWords() {
        val data = ArrayList<String>()
        for (word in DEFAULT_HOT_WORDS) data.add(word)
        cacheHotWords(data)
    }

    private fun cacheHotWords(data: ArrayList<String>) {
        hots = data
        setHotWordsData(data)
        refreshWordChips()
    }

    private fun setHotWordsData(data: ArrayList<String>) {
        val merged = ArrayList<String>(data)
        val history: ArrayList<String> = Hawk.get(HawkConfig.SEARCH_HISTORY, ArrayList<String>())
        history.forEach { if (!merged.contains(it)) merged.add(it) }
        words = merged
    }

    // ===== 豆瓣片名联想 =====

    /** 防抖后请求豆瓣 suggest，结果写入 suggestWords */
    private fun requestSuggest(input: String) {
        suggestHandler.removeCallbacksAndMessages(null)
        val query = input.trim()
        if (query.isEmpty()) {
            clearSuggest()
            return
        }
        suggestHandler.postDelayed({
            val seq = ++suggestSeq
            // 连续输入时丢弃上一次仍在进行的请求
            OkGo.getInstance().cancelTag(SUGGEST_TAG)
            val encoded = try {
                URLEncoder.encode(query, "UTF-8")
            } catch (ignored: Throwable) {
                query
            }
            OkGo.get<String>(SUGGEST_URL + encoded.replace("+", "%20"))
                .tag(SUGGEST_TAG)
                .headers("User-Agent", SUGGEST_UA)
                .execute(object : AbsCallback<String>() {
                    override fun convertResponse(response: okhttp3.Response): String =
                        response.body()?.string().orEmpty()

                    override fun onSuccess(response: Response<String>) {
                        if (seq != suggestSeq) return
                        suggestWords = parseSuggest(response.body())
                    }

                    override fun onError(response: Response<String>) {
                        super.onError(response)
                        if (seq == suggestSeq) suggestWords = emptyList()
                    }
                })
        }, SUGGEST_DELAY_MS)
    }

    private fun parseSuggest(body: String?): List<String> {
        if (body.isNullOrBlank()) return emptyList()
        return try {
            val data = JsonParser.parseString(body).asJsonObject.get("data")
                ?.takeIf { it.isJsonArray }?.asJsonArray
                ?: return emptyList()
            val list = ArrayList<String>()
            for (element in data) {
                val obj = element.asJsonObject
                val raw = jsonText(obj, "name").ifEmpty { jsonText(obj, "title") }
                val title = raw.replace(Regex("<.*?>"), "").trim()
                if (title.isNotEmpty() && !list.contains(title)) list.add(title)
                if (list.size >= SUGGEST_LIMIT) break
            }
            list
        } catch (ignored: Throwable) {
            emptyList()
        }
    }

    /** 安全读取 JSON 字符串字段 */
    private fun jsonText(obj: JsonObject, key: String): String {
        val element = obj.get(key) ?: return ""
        if (element.isJsonNull || !element.isJsonPrimitive) return ""
        return try {
            element.asString
        } catch (ignored: Throwable) {
            ""
        }
    }

    private fun clearSuggest() {
        suggestHandler.removeCallbacksAndMessages(null)
        suggestSeq++
        suggestWords = emptyList()
        OkGo.getInstance().cancelTag(SUGGEST_TAG)
    }

    private fun cleanHotWord(title: String?): String {
        if (TextUtils.isEmpty(title)) return ""
        return title!!.trim().replace(Regex("<|>|《|》|-"), "").split(" ")[0]
    }

    private fun addHotWord(data: ArrayList<String>, title: String?) {
        val word = cleanHotWord(title)
        if (word.isNotEmpty() && !data.contains(word)) data.add(word)
    }

    // ===== 搜索执行 =====

    private fun startSearch(wd: String?) {
        if (TextUtils.isEmpty(wd)) return
        sourceFilter = null
        if (Hawk.get(HawkConfig.FAST_SEARCH_MODE, true)) {
            val bundle = Bundle()
            bundle.putString("title", wd)
            jumpActivity(FastSearchActivity::class.java, bundle)
        } else {
            search(wd!!)
        }
    }

    private fun search(title: String) {
        cancel()
        loading = true
        empty = false
        keyword = title
        HistoryHelper.setSearchHistory(title)
        searchTitle = title
        results = emptyList()
        searchResult()
    }

    private fun searchResult() {
        try {
            searchExecutorService?.shutdownNow()
            searchExecutorService = null
            JsLoader.stopAll()
            searchTimeoutExecutor?.shutdownNow()
            searchTimeoutExecutor = null
        } catch (ignored: Throwable) {
        } finally {
            results = emptyList()
            allRunCount.set(0)
            pendingSearchKeys.clear()
            waitingSearchTasks.clear()
            startedSearchKeys.clear()
            releasedSearchKeys.clear()
            detailFallbackSearchResults.clear()
            folderHistory.clear()
            currentSearchToken = searchTokenSeq.incrementAndGet().toString()
            searchPaused = false
        }
        val searchRequestList = ArrayList<SourceBean>()
        searchRequestList.addAll(ApiConfig.get().getSourceBeanList())
        val home = ApiConfig.get().getHomeSourceBean()
        searchRequestList.remove(home)
        searchRequestList.add(0, home)
        val searchTasks = ArrayList<SearchTask>()
        for (bean in searchRequestList) {
            if (!bean.isSearchable) continue
            if (mCheckSources != null && !mCheckSources!!.containsKey(bean.key)) continue
            searchTasks.add(SearchTask(bean.key, searchTitle, currentSearchToken))
        }
        if (searchTasks.isEmpty()) {
            toast("没有指定搜索源")
            loading = false
            empty = true
            return
        }
        for (task in searchTasks) pendingSearchKeys.add(task.sourceKey)
        allRunCount.set(searchTasks.size)
        searchExecutorService = createSearchExecutor()
        searchTimeoutExecutor = Executors.newSingleThreadScheduledExecutor()
        waitingSearchTasks.addAll(searchTasks)
        startNextSearchBatch(currentSearchToken)
    }

    private fun addSearchResults(data: List<Movie.Video>?) {
        if (data.isNullOrEmpty()) return
        loading = false
        empty = false
        results = if (results.isEmpty()) data.toList() else results + data
    }

    private fun searchData(absXml: AbsXml?) {
        if (!isCurrentSearchResult(absXml)) return
        val sourceKey = absXml?.sourceKey ?: ""
        if (!markSearchFinished(sourceKey, absXml?.searchToken ?: "")) return
        releaseSearchSlotAndStartNext(sourceKey, absXml?.searchToken ?: "")
        val videos = absXml?.movie?.videoList
        if (!videos.isNullOrEmpty()) {
            val data = SearchHelper.sortSearchResults(videos, searchTitle)
            detailFallbackSearchResults.addAll(data)
            addSearchResults(data)
        }
        finishSearchIfDone()
    }

    private fun openSearchVideo(video: Movie.Video) {
        pauseSearchTasks()
        if (video.tag == "folder") {
            folderHistory.add(ArrayList(results))
            folderLoading = true
            loading = true
            sourceViewModel?.getList(video.sourceKey, video.id)
            return
        }
        val bundle = Bundle()
        bundle.putString("id", video.id)
        bundle.putString("sourceKey", video.sourceKey)
        bundle.putString("title", video.name)
        bundle.putString("picture", video.pic)
        putDetailFallbackCandidates(bundle, video)
        DetailPrefetcher.prefetch(video.sourceKey, video.pic)
        SourceViewModel.prefetchDetail(video.sourceKey, video.id)
        jumpActivity(DetailActivity::class.java, bundle)
    }

    private fun putDetailFallbackCandidates(bundle: Bundle, selectedVideo: Movie.Video) {
        val videoName = selectedVideo.name ?: return
        if (videoName.isEmpty()) return
        val title = videoName.trim()
        val candidates = ArrayList<Movie.Video>()
        val keys = HashSet<String>()
        for (video in detailFallbackSearchResults) {
            if (TextUtils.isEmpty(video.id) || title != (video.name ?: "").trim()) continue
            val key = (video.sourceKey ?: "") + "|" + video.id
            if (keys.add(key)) {
                candidates.add(video)
                if (candidates.size >= 20) break
            }
        }
        if (candidates.isNotEmpty()) {
            bundle.putSerializable(DetailActivity.EXTRA_DETAIL_FALLBACK_CANDIDATES, candidates)
        }
    }

    override fun onBackPressed() {
        if (folderHistory.isNotEmpty()) {
            folderLoading = false
            val previous = folderHistory.removeAt(folderHistory.size - 1)
            loading = false
            empty = false
            results = previous
            return
        }
        super.onBackPressed()
    }

    // ===== 并发调度 =====

    private fun scheduleSearchAdvance(sourceKey: String, searchToken: String) {
        val executor = searchTimeoutExecutor ?: return
        executor.schedule({
            if (!isCurrentSearchToken(searchToken)) return@schedule
            if (isSearchPending(sourceKey, searchToken) && releaseSearchSlot(sourceKey, searchToken)) {
                startNextSearchTask(searchToken)
            }
        }, SEARCH_NEXT_BATCH_SECONDS, TimeUnit.SECONDS)
    }

    private fun scheduleSearchTimeout(sourceKey: String, searchToken: String) {
        val executor = searchTimeoutExecutor ?: return
        executor.schedule({
            if (!isCurrentSearchToken(searchToken)) return@schedule
            if (markSearchFinished(sourceKey, searchToken)) {
                releaseSearchSlotAndStartNext(sourceKey, searchToken)
                runOnUiThread { finishSearchIfDone() }
            }
        }, SEARCH_SITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
    }

    private fun submitSearchTask(task: SearchTask): Boolean {
        if (!isSearchPending(task.sourceKey, task.searchToken)) return false
        val executor = searchExecutorService ?: return false
        if (executor.isShutdown) return false
        return try {
            executor.execute(task)
            scheduleSearchAdvance(task.sourceKey, task.searchToken)
            scheduleSearchTimeout(task.sourceKey, task.searchToken)
            true
        } catch (ignored: RejectedExecutionException) {
            false
        }
    }

    private fun createSearchExecutor(): ExecutorService =
        ThreadPoolExecutor(0, SEARCH_MAX_THREAD_COUNT, 30L, TimeUnit.SECONDS, SynchronousQueue())

    private fun startNextSearchBatch(searchToken: String) {
        for (i in 0 until SEARCH_THREAD_COUNT) {
            if (!startNextSearchTask(searchToken)) return
        }
    }

    private fun startNextSearchTask(searchToken: String): Boolean {
        if (!isCurrentSearchToken(searchToken)) return false
        val task = takeNextSearchTask(searchToken) ?: return false
        if (!submitSearchTask(task)) {
            startedSearchKeys.remove(task.sourceKey)
            synchronized(waitingSearchTasks) { waitingSearchTasks.add(0, task) }
            return false
        }
        return true
    }

    private fun takeNextSearchTask(searchToken: String): SearchTask? {
        synchronized(waitingSearchTasks) {
            while (waitingSearchTasks.isNotEmpty()) {
                val task = waitingSearchTasks.removeAt(0)
                if (!isSearchPending(task.sourceKey, searchToken) || !startedSearchKeys.add(task.sourceKey)) {
                    continue
                }
                return task
            }
        }
        return null
    }

    private fun resumePausedSearches() {
        if (!searchPaused) return
        searchPaused = false
        val sourceKeys = getPendingSearchKeys()
        if (sourceKeys.isEmpty()) {
            finishSearchIfDone()
            return
        }
        currentSearchToken = searchTokenSeq.incrementAndGet().toString()
        waitingSearchTasks.clear()
        startedSearchKeys.clear()
        releasedSearchKeys.clear()
        for (sourceKey in sourceKeys) {
            waitingSearchTasks.add(SearchTask(sourceKey, searchTitle, currentSearchToken))
        }
        if (searchExecutorService == null || searchExecutorService!!.isShutdown) {
            searchExecutorService = createSearchExecutor()
        }
        if (searchTimeoutExecutor == null || searchTimeoutExecutor!!.isShutdown) {
            searchTimeoutExecutor = Executors.newSingleThreadScheduledExecutor()
        }
        startNextSearchBatch(currentSearchToken)
    }

    private fun pauseSearchTasks() {
        try {
            searchExecutorService?.shutdownNow()
            searchExecutorService = null
            JsLoader.stopAll()
            searchTimeoutExecutor?.shutdownNow()
            searchTimeoutExecutor = null
            searchPaused = allRunCount.get() > 0
            if (searchPaused) {
                cancel()
                currentSearchToken = ""
            }
        } catch (ignored: Throwable) {
        }
    }

    private fun isCurrentSearchResult(absXml: AbsXml?): Boolean =
        absXml != null && isCurrentSearchToken(absXml.searchToken ?: "")

    private fun isCurrentSearchToken(searchToken: String): Boolean =
        searchToken.isNotEmpty() && searchToken == currentSearchToken

    private fun markSearchFinished(sourceKey: String, searchToken: String): Boolean {
        if (!isCurrentSearchToken(searchToken)) return false
        synchronized(pendingSearchKeys) {
            if (TextUtils.isEmpty(sourceKey)) return false
            if (!pendingSearchKeys.remove(sourceKey)) return false
            allRunCount.set(pendingSearchKeys.size)
            return true
        }
    }

    private fun releaseSearchSlot(sourceKey: String, searchToken: String): Boolean {
        if (!isCurrentSearchToken(searchToken) || TextUtils.isEmpty(sourceKey)) return false
        return releasedSearchKeys.add(sourceKey)
    }

    private fun releaseSearchSlotAndStartNext(sourceKey: String, searchToken: String) {
        if (releaseSearchSlot(sourceKey, searchToken)) {
            startNextSearchTask(searchToken)
        }
    }

    private fun isSearchPending(sourceKey: String, searchToken: String): Boolean {
        if (!isCurrentSearchToken(searchToken) || TextUtils.isEmpty(sourceKey)) return false
        synchronized(pendingSearchKeys) {
            return pendingSearchKeys.contains(sourceKey)
        }
    }

    private fun getPendingSearchKeys(): List<String> {
        synchronized(pendingSearchKeys) {
            return ArrayList(pendingSearchKeys)
        }
    }

    private fun finishSearchIfDone() {
        if (allRunCount.get() > 0) return
        searchPaused = false
        loading = false
        if (results.isEmpty()) empty = true
        cancel()
        searchTimeoutExecutor?.shutdownNow()
        searchTimeoutExecutor = null
    }

    private inner class SearchTask(
        val sourceKey: String,
        val title: String,
        val searchToken: String
    ) : Runnable {
        override fun run() {
            if (!isSearchPending(sourceKey, searchToken)) return
            try {
                sourceViewModel?.getSearch(sourceKey, title, searchToken)
            } catch (ignored: Throwable) {
                if (markSearchFinished(sourceKey, searchToken)) {
                    runOnUiThread { finishSearchIfDone() }
                }
            }
        }
    }

    private fun cancel() {
        OkGo.getInstance().cancelTag("search")
    }

    private fun initCheckedSourcesForSearch() {
        mCheckSources = SearchHelper.getSourcesForSearch()
        sourceCount = mCheckSources?.size ?: 0
    }

    private fun openSourceDialog() {
        val searchAbleSource = ApiConfig.get().getSearchSourceBeanList()
        var dialog = searchCheckboxDialog
        if (dialog == null) {
            dialog = SearchCheckboxDialog(this, searchAbleSource, mCheckSources)
            searchCheckboxDialog = dialog
        } else {
            if (searchAbleSource.size != dialog.mSourceList.size) {
                dialog.updateSourceList(searchAbleSource)
            }
        }
        dialog.setOnDismissListener(DialogInterface.OnDismissListener {
            it.dismiss()
            // 对话框 dismiss 时才回写勾选，这里同步一次数量
            sourceCount = mCheckSources?.size ?: 0
        })
        dialog.show()
    }

    private fun hiddenImm() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        imm.hideSoftInputFromWindow(window.decorView.windowToken, 0)
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun server(event: ServerEvent) {
        if (event.type == ServerEvent.SERVER_SEARCH) {
            val title = event.obj as? String ?: return
            loading = true
            if (Hawk.get(HawkConfig.FAST_SEARCH_MODE, true)) {
                val bundle = Bundle()
                bundle.putString("title", title)
                jumpActivity(FastSearchActivity::class.java, bundle)
            } else {
                search(title)
            }
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun refresh(event: RefreshEvent) {
        if (event.type == RefreshEvent.TYPE_SEARCH_RESULT) {
            try {
                searchData(event.obj as? AbsXml)
            } catch (ignored: Exception) {
                searchData(null)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        suggestHandler.removeCallbacksAndMessages(null)
        OkGo.getInstance().cancelTag(SUGGEST_TAG)
        cancel()
        try {
            searchExecutorService?.shutdownNow()
            searchExecutorService = null
            JsLoader.stopAll()
            searchTimeoutExecutor?.shutdownNow()
            searchTimeoutExecutor = null
        } catch (ignored: Throwable) {
        }
        EventBus.getDefault().unregister(this)
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    // ===== UI =====

    @Composable
    override fun Content() {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Transparent)
        ) {
            SearchTopBar(
                keyword = keyword,
                onKeywordChange = { input ->
                    keyword = input
                    // 一编辑就退出结果态/无结果态，回到建议
                    empty = false
                    if (input.isEmpty()) {
                        results = emptyList()
                        loading = false
                        clearSuggest()
                        cancel()
                        refreshWordChips()
                    } else {
                        requestSuggest(input)
                    }
                },
                onSearch = {
                    val wd = keyword.trim()
                    if (wd.isEmpty()) {
                        toast("输入内容不能为空")
                    } else {
                        keyword = wd
                        hiddenImm()
                        clearSuggest()
                        startSearch(wd)
                    }
                },
                onBack = { finish() }
            )

            val typed = keyword.trim()
            val showResults = results.isNotEmpty() && (typed.isEmpty() || typed == searchTitle)
            // 结果按来源聚合，用于分源筛选
            val sourceCounts = LinkedHashMap<String, Int>()
            results.forEach { video ->
                val key = video.sourceKey ?: return@forEach
                sourceCounts[key] = (sourceCounts[key] ?: 0) + 1
            }
            val activeFilter = sourceFilter?.takeIf { sourceCounts.containsKey(it) }
            val shownResults = if (activeFilter == null) {
                results
            } else {
                results.filter { it.sourceKey == activeFilter }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                when {
                    loading && results.isEmpty() -> CenterLoading()
                    showResults -> Column(modifier = Modifier.fillMaxSize()) {
                        ResultHeader(
                            total = results.size,
                            sourceTotal = sourceCounts.size,
                            sourceCount = sourceCount,
                            fastMode = fastMode,
                            gridMode = gridMode,
                            counts = sourceCounts,
                            filter = activeFilter,
                            onToggleView = { toggleViewMode() },
                            onSource = { openSourceDialog() },
                            onToggleMode = { toggleSearchMode() },
                            onFilter = { sourceFilter = it }
                        )
                        if (gridMode) {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(adaptiveSpanCount(3)),
                                modifier = Modifier.fillMaxSize().weight(1f),
                                contentPadding = PaddingValues(
                                    start = 12.dp,
                                    end = 12.dp,
                                    top = 4.dp,
                                    bottom = 16.dp
                                ),
                                horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8),
                                verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space12)
                            ) {
                                items(
                                    count = shownResults.size,
                                    key = { index ->
                                        // key 带上下标，防止同源重复条目导致 LazyGrid key 冲突
                                        val video = shownResults[index]
                                        vodKey(video.id, video.sourceKey, video.name, video.pic) + "#" + index
                                    },
                                    contentType = { "poster" }
                                ) { index ->
                                    val video = shownResults[index]
                                    VodGridCard(
                                        pic = video.pic,
                                        title = video.name.orEmpty(),
                                        note = sourceName(video),
                                        badge = if (video.tag == "folder") "文件夹" else null,
                                        onClick = { openSearchVideo(video) }
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize().weight(1f),
                                contentPadding = PaddingValues(
                                    start = 12.dp,
                                    end = 12.dp,
                                    top = 4.dp,
                                    bottom = 16.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
                            ) {
                                items(
                                    count = shownResults.size,
                                    key = { index ->
                                        val video = shownResults[index]
                                        vodKey(video.id, video.sourceKey, video.name, video.pic) + "#" + index
                                    },
                                    contentType = { "poster" }
                                ) { index ->
                                    val video = shownResults[index]
                                    SearchResultRow(video = video, onClick = { openSearchVideo(video) })
                                }
                            }
                        }
                    }

                    empty -> CenterText("没有搜索到相关内容")
                    else -> SearchIdle(
                        typed = typed,
                        history = historyChips,
                        hot = hotChips,
                        suggest = buildSuggest(typed),
                        onPick = { word ->
                            keyword = word
                            hiddenImm()
                            clearSuggest()
                            startSearch(word)
                        },
                        onClearHistory = { clearHistory() },
                        onRemoveHistory = { removeHistory(it) }
                    )
                }
            }
        }
        val clipboardItem = clipboardCandidate
        if (clipboardItem != null) {
            BlinkActionSheet(
                title = if (clipboardItem.isUrl) "检测到剪贴板链接" else "检测到剪贴板内容",
                actions = buildClipboardActions(clipboardItem),
                onDismiss = { clipboardCandidate = null }
            )
        }
    }

    private fun sourceName(video: Movie.Video): String {
        val site = ApiConfig.get().getSource(video.sourceKey)?.name ?: ""
        val note = video.note ?: ""
        return if (note.isEmpty()) site else "$site · $note"
    }

    /** 输入时的建议：优先豆瓣联想，其次本地热词/历史匹配 */
    private fun buildSuggest(typed: String): List<String> {
        if (typed.isEmpty()) return emptyList()
        if (suggestWords.isNotEmpty()) return suggestWords
        return words.filter { it.contains(typed, ignoreCase = true) && it != typed }.take(12)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchTopBar(
    keyword: String,
    onKeywordChange: (String) -> Unit,
    onSearch: () -> Unit,
    onBack: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 12.dp, top = 10.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = onBack,
                shape = CircleShape,
                color = BlinkColors.GhostFill,
                modifier = Modifier.size(32.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(id = R.drawable.icon_back),
                        contentDescription = "返回",
                        tint = BlinkColors.TextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            BlinkSearchBar(
                placeholder = "输入片名开始搜索",
                value = keyword,
                onValueChange = onKeywordChange,
                onSearch = onSearch,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(BlinkDimens.Space8))
            BlinkButton(
                text = "搜索",
                onClick = onSearch,
                contentPadding = PaddingValues(
                    horizontal = BlinkDimens.Space16,
                    vertical = BlinkDimens.Space8
                )
            )
        }
    }
}

/**
 * 结果头部：结果统计 + 视图切换，以及搜索源/搜索模式/分源筛选。
 * 这些操作只在有结果时才有意义，所以从搜索顶栏移到结果区。
 */
@Composable
private fun ResultHeader(
    total: Int,
    sourceTotal: Int,
    sourceCount: Int,
    fastMode: Boolean,
    gridMode: Boolean,
    counts: Map<String, Int>,
    filter: String?,
    onToggleView: () -> Unit,
    onSource: () -> Unit,
    onToggleMode: () -> Unit,
    onFilter: (String?) -> Unit
) {
    val typography = LocalBlinkTypography.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = BlinkDimens.PageHorizontal,
                    end = BlinkDimens.PageHorizontal,
                    top = BlinkDimens.Space8
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "找到 $total 个结果",
                    color = BlinkColors.TextPrimary,
                    style = typography.body.copy(fontWeight = FontWeight.SemiBold)
                )
                Text(
                    text = "$sourceTotal 个源 · " + if (fastMode) "聚合搜索" else "精准搜索",
                    color = BlinkColors.TextSecondary,
                    style = typography.caption
                )
            }
            BlinkFilterChip(
                text = if (gridMode) "网格视图" else "列表视图",
                selected = gridMode,
                onClick = onToggleView
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = BlinkDimens.PageHorizontal, vertical = BlinkDimens.Space8),
            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BlinkFilterChip(
                text = if (sourceCount > 0) "搜索源 · $sourceCount" else "搜索源",
                selected = sourceCount > 0,
                onClick = onSource
            )
            BlinkFilterChip(
                text = if (fastMode) "聚合搜索" else "精准搜索",
                selected = fastMode,
                onClick = onToggleMode
            )
            if (counts.size > 1) {
                Box(
                    modifier = Modifier
                        .width(BlinkDimens.Stroke)
                        .height(BlinkDimens.Space16)
                        .background(BlinkColors.Divider)
                )
                BlinkFilterChip(
                    text = "全部 · $total",
                    selected = filter == null,
                    onClick = { onFilter(null) }
                )
                counts.forEach { (key, count) ->
                    val name = ApiConfig.get().getSource(key)?.name ?: key
                    BlinkFilterChip(
                        text = "$name · $count",
                        selected = filter == key,
                        onClick = { onFilter(key) }
                    )
                }
            }
        }
    }
}

/** 未搜索时的内容：搜索建议 / 搜索历史 + 热搜榜单 */
@Composable
private fun SearchIdle(
    typed: String,
    history: List<String>,
    hot: List<String>,
    suggest: List<String>,
    onPick: (String) -> Unit,
    onClearHistory: () -> Unit,
    onRemoveHistory: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = BlinkDimens.Space4, bottom = BlinkDimens.Space24)
    ) {
        if (typed.isNotEmpty() && suggest.isNotEmpty()) {
            BlinkSectionCard(title = "搜索建议", iconRes = R.drawable.icon_search) {
                WordChipFlow(words = suggest, onPick = onPick)
            }
        } else {
            BlinkSectionCard(
                title = "搜索历史",
                iconRes = R.drawable.icon_history,
                trailing = { if (history.isNotEmpty()) ClearHistoryAction(onClearHistory) }
            ) {
                if (history.isEmpty()) {
                    HintLine("暂无搜索历史，搜索后自动记录")
                } else {
                    WordChipFlow(
                        words = history,
                        onPick = onPick,
                        onLongPress = onRemoveHistory
                    )
                }
            }
            BlinkSectionCard(title = "热搜榜单", iconRes = R.drawable.icon_search) {
                if (hot.isEmpty()) {
                    HintLine("暂无热搜")
                } else {
                    HotRankList(words = hot, onPick = onPick)
                }
            }
        }
    }
}

/** 清空历史：垃圾桶图标 */
@Composable
private fun ClearHistoryAction(onClick: () -> Unit) {
    Icon(
        painter = painterResource(id = R.drawable.icon_delete),
        contentDescription = "清空搜索历史",
        tint = BlinkColors.TextTertiary,
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(6.dp)
    )
}

@Composable
private fun HintLine(text: String) {
    Text(
        text = text,
        color = BlinkColors.TextTertiary,
        fontSize = 12.sp,
        modifier = Modifier.padding(top = BlinkDimens.Space12, start = 2.dp)
    )
}

/** 热搜榜单：两列编号，前三名用品牌色 */
@Composable
private fun HotRankList(words: List<String>, onPick: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = BlinkDimens.Space4)) {
        words.chunked(2).forEachIndexed { rowIdx, pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                pair.forEachIndexed { colIdx, title ->
                    val rank = rowIdx * 2 + colIdx + 1
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(BlinkShapes.Radius8)
                            .clickable { onPick(title) }
                            .padding(vertical = BlinkDimens.Space8),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = rank.toString(),
                            color = if (rank <= 3) BlinkColors.Brand else BlinkColors.TextTertiary,
                            fontSize = 13.sp,
                            fontWeight = if (rank <= 3) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.width(18.dp)
                        )
                        Text(
                            text = title,
                            color = BlinkColors.TextPrimary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = BlinkDimens.Space8)
                        )
                    }
                }
                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

/** 标签流：历史/热搜/建议通用，支持长按删除 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WordChipFlow(
    words: List<String>,
    onPick: (String) -> Unit,
    onLongPress: ((String) -> Unit)? = null
) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = BlinkDimens.Space8),
        horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
    ) {
        words.forEach { word ->
            WordChip(
                text = word,
                onClick = { onPick(word) },
                onLongClick = if (onLongPress != null) {
                    { onLongPress(word) }
                } else {
                    null
                },
                modifier = Modifier.padding(vertical = BlinkDimens.Space4)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WordChip(
    text: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = BlinkShapes.Capsule,
        color = BlinkColors.GhostFill,
        border = BorderStroke(BlinkDimens.Stroke, BlinkColors.Stroke),
        modifier = modifier
    ) {
        Text(
            text = text,
            color = BlinkColors.TextPrimary,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = BlinkDimens.Space12, vertical = BlinkDimens.Space8)
        )
    }
}

@Composable
private fun SearchResultRow(video: Movie.Video, onClick: () -> Unit) {
    val typography = LocalBlinkTypography.current
    val site = ApiConfig.get().getSource(video.sourceKey)?.name ?: ""
    val name = video.name.orEmpty()
    val meta = listOfNotNull(
        video.type?.takeIf { it.isNotEmpty() },
        video.year.takeIf { it != 0 }?.toString()
    ).joinToString(" · ")
    val note = video.note?.takeIf { it.isNotEmpty() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(BlinkShapes.Card)
            .background(BlinkColors.Card)
            .clickable(onClick = onClick)
            .padding(BlinkDimens.Space8),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PosterImage(
            url = video.pic,
            label = name,
            modifier = Modifier
                .width(64.dp)
                .height(86.dp),
            cornerRadius = 8.dp
        )
        Spacer(modifier = Modifier.width(BlinkDimens.Space12))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                color = BlinkColors.TextPrimary,
                style = typography.body.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (meta.isNotEmpty()) {
                Spacer(modifier = Modifier.height(BlinkDimens.Space2))
                Text(
                    text = meta,
                    color = BlinkColors.TextSecondary,
                    style = typography.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(BlinkDimens.Space8))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (site.isNotEmpty()) {
                    Text(
                        text = site,
                        color = BlinkColors.Brand,
                        style = typography.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                if (note != null) {
                    if (site.isNotEmpty()) Spacer(modifier = Modifier.width(BlinkDimens.Space8))
                    Text(
                        text = note,
                        color = BlinkColors.TextTertiary,
                        style = typography.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                if (video.tag == "folder") {
                    Spacer(modifier = Modifier.width(BlinkDimens.Space8))
                    Text(
                        text = "文件夹",
                        color = BlinkColors.TextTertiary,
                        style = typography.caption
                    )
                }
            }
        }
    }
}

@Composable
private fun CenterLoading() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun CenterText(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text = text, color = BlinkColors.TextTertiary, fontSize = 13.sp)
    }
}
