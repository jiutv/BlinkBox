package com.github.tvbox.osc.ui.activity

import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.text.TextUtils
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import com.github.catvod.crawler.JsLoader
import com.github.tvbox.osc.R
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.base.ComposeActivity
import com.github.tvbox.osc.bean.AbsXml
import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.event.ServerEvent
import com.github.tvbox.osc.ui.component.BlinkFilterChip
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.adaptiveSpanCount
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.component.VodGridCard
import com.github.tvbox.osc.util.DetailPrefetcher
import com.github.tvbox.osc.util.HistoryHelper
import com.github.tvbox.osc.util.SearchHelper
import com.github.tvbox.osc.viewmodel.SourceViewModel
import com.lzy.okgo.OkGo
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode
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
 * 聚合搜索页（Compose）：多源并发搜索 + 源过滤 + 关键词分词。
 */
class FastSearchActivity : ComposeActivity() {

    companion object {
        private const val SEARCH_THREAD_COUNT = 6
        private val SEARCH_MAX_THREAD_COUNT =
            if (Build.VERSION.SDK_INT >= 35) 24 else if (Build.VERSION.SDK_INT >= 30) 18 else 12
        private const val SEARCH_PUMP_SECONDS = 2L
        private const val SEARCH_NEXT_BATCH_SECONDS = 3L
        private const val SEARCH_SITE_TIMEOUT_SECONDS = 15L
        private const val SEARCH_ALL_NAME = "全部"
    }

    // ===== UI 状态 =====
    private var statusFirst by mutableStateOf("准备搜索")
    private var statusSecond by mutableStateOf("结果 0")
    private var mainResults by mutableStateOf<List<Movie.Video>>(emptyList())
    private var filterResults by mutableStateOf<List<Movie.Video>>(emptyList())
    private var wordList by mutableStateOf<List<String>>(emptyList())
    private var fenciWords by mutableStateOf<List<String>>(emptyList())
    private var selectedWordName by mutableStateOf("")
    private var filterMode by mutableStateOf(false)
    private var loading by mutableStateOf(false)
    private var empty by mutableStateOf(false)
    /** 左侧站点栏是否展开，默认收起 */
    private var railExpanded by mutableStateOf(false)

    // ===== 业务字段 =====
    private var sourceViewModel: SourceViewModel? = null
    private var searchTitle = ""
    private val spNames = HashMap<String, String>()
    private var searchFilterKey = ""
    private val resultVods = HashMap<String, ArrayList<Movie.Video>>()
    private val quickSearchWord = ArrayList<String>()
    private val wordListNames = HashSet<String>()
    private var wordListVersion = 0
    private var mCheckSources: HashMap<String, String>? = null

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
    private var startedSearchCountOffset = 0
    private val searchTokenSeq = AtomicInteger(0)
    private val totalSearchCount = AtomicInteger(0)
    private val timedOutSearchCount = AtomicInteger(0)
    private var currentSearchToken = ""
    private var searchPaused = false
    private val detailFallbackSearchResults = ArrayList<Movie.Video>()
    private var folderFilterMode = false
    private val folderHistory = ArrayList<List<Movie.Video>>()
    private val folderHistoryFilter = ArrayList<Boolean>()
    private val folderHistorySiteKeys = ArrayList<String>()
    private var folderLoading = false

    override fun init() {
        EventBus.getDefault().register(this)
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
            if (filterMode) {
                filterResults = videos.toList()
            } else {
                mainResults = videos.toList()
            }
        }
        super.init()
        initData()
    }

    override fun onResume() {
        super.onResume()
        if (searchPaused) resumePausedSearches()
    }

    private fun initData() {
        initCheckedSourcesForSearch()
        val title = intent?.getStringExtra("title")
        if (!title.isNullOrEmpty()) {
            loading = true
            search(title)
        }
    }

    /** 来源站点名 */
    private fun sourceName(video: Movie.Video): String =
        ApiConfig.get().getSource(video.sourceKey)?.name ?: ""

    private fun initCheckedSourcesForSearch() {
        mCheckSources = SearchHelper.getSourcesForSearch()
    }

    private fun fenci() {
        if (quickSearchWord.isNotEmpty()) return
        quickSearchWord.addAll(SearchHelper.splitWords(searchTitle))
        val words = ArrayList(LinkedHashSet(quickSearchWord))
        fenciWords = words
    }

    private fun search(title: String) {
        cancel()
        loading = true
        empty = false
        searchTitle = title
        fenci()
        mainResults = emptyList()
        filterResults = emptyList()
        selectedWordName = SEARCH_ALL_NAME
        filterMode = false
        resultVods.clear()
        searchFilterKey = ""
        spNames.clear()
        totalSearchCount.set(0)
        timedOutSearchCount.set(0)
        updateSearchStatus()
        HistoryHelper.setSearchHistory(title)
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
            mainResults = emptyList()
            filterResults = emptyList()
            allRunCount.set(0)
            pendingSearchKeys.clear()
            waitingSearchTasks.clear()
            startedSearchKeys.clear()
            releasedSearchKeys.clear()
            startedSearchCountOffset = 0
            currentSearchToken = searchTokenSeq.incrementAndGet().toString()
            searchPaused = false
            totalSearchCount.set(0)
            timedOutSearchCount.set(0)
            detailFallbackSearchResults.clear()
            folderHistory.clear()
            folderHistoryFilter.clear()
            folderHistorySiteKeys.clear()
            updateSearchStatus()
        }
        val searchRequestList = ArrayList<SourceBean>()
        searchRequestList.addAll(ApiConfig.get().getSourceBeanList())
        val home = ApiConfig.get().getHomeSourceBean()
        searchRequestList.remove(home)
        searchRequestList.add(0, home)

        val searchTasks = ArrayList<SearchTask>()
        setWordListData(listOf(SEARCH_ALL_NAME))
        for (bean in searchRequestList) {
            if (!bean.isSearchable) continue
            if (mCheckSources != null && !mCheckSources!!.containsKey(bean.key)) continue
            searchTasks.add(SearchTask(bean.key, searchTitle, currentSearchToken))
            spNames[bean.name] = bean.key
        }
        if (searchTasks.isEmpty()) {
            loading = false
            empty = true
            statusFirst = "无搜索源"
            statusSecond = "结果 0"
            return
        }
        for (task in searchTasks) pendingSearchKeys.add(task.sourceKey)
        allRunCount.set(searchTasks.size)
        totalSearchCount.set(searchTasks.size)
        updateSearchStatus()
        searchExecutorService = createSearchExecutor()
        searchTimeoutExecutor = Executors.newSingleThreadScheduledExecutor()
        waitingSearchTasks.addAll(searchTasks)
        startNextSearchBatch(currentSearchToken)
        startSearchPump(currentSearchToken)
        updateSearchStatus()
    }

    private fun addMainSearchResults(data: List<Movie.Video>?) {
        if (data.isNullOrEmpty()) return
        loading = false
        empty = false
        // 汇总去重后按片名相关度排序：完全同名 > 前缀匹配 > 包含 > 其他，
        // 同档次按名字长度/字典序，最后按站点，保证「全部」里是跨站点混排而不是按到达站点堆叠
        val distinct = LinkedHashMap<String, Movie.Video>()
        for (video in mainResults + data) {
            val key = (video.sourceKey ?: "") + "|" + (video.id ?: "") + "|" + (video.name ?: "")
            if (!distinct.containsKey(key)) distinct[key] = video
        }
        mainResults = sortedByRelevance(distinct.values)
    }

    /** 按片名相关度排序，保证跨站点混排 */
    private fun sortedByRelevance(items: Collection<Movie.Video>): List<Movie.Video> {
        val keyword = searchTitle.trim()
        return items.sortedWith(
            compareBy<Movie.Video> { matchRank(it, keyword) }
                .thenBy { it.name?.length ?: 0 }
                .thenBy { it.name ?: "" }
                .thenBy { it.sourceKey ?: "" }
        )
    }

    /** 片名与搜索词的匹配档次，越小越相关 */
    private fun matchRank(video: Movie.Video, keyword: String): Int {
        val name = video.name ?: return 3
        if (keyword.isEmpty()) return 3
        return when {
            name.equals(keyword, ignoreCase = true) -> 0
            name.startsWith(keyword, ignoreCase = true) -> 1
            name.contains(keyword, ignoreCase = true) -> 2
            else -> 3
        }
    }

    private fun searchData(absXml: AbsXml?) {
        if (!isCurrentSearchResult(absXml)) return
        val sourceKey = absXml?.sourceKey ?: ""
        if (!markSearchFinished(sourceKey, absXml?.searchToken ?: "")) return
        releaseSearchSlotAndStartNext(sourceKey, absXml?.searchToken ?: "")
        val videos = absXml?.movie?.videoList
        if (!videos.isNullOrEmpty()) {
            val data = SearchHelper.sortSearchResults(videos, searchTitle)
            var lastSourceKey = ""
            for (video in data) {
                detailFallbackSearchResults.add(video)
                val list = resultVods.getOrPut(video.sourceKey) { ArrayList() }
                list.add(video)
                if (video.sourceKey != lastSourceKey) {
                    lastSourceKey = addWordAdapterIfNeed(video.sourceKey)
                }
            }
            addMainSearchResults(data)
            if (filterMode && !folderLoading && searchFilterKey.isNotEmpty()) {
                filterResults = sortedByRelevance(resultVods[searchFilterKey] ?: emptyList())
            }
        }
        finishSearchIfDone()
    }

    private fun addWordAdapterIfNeed(key: String): String {
        return try {
            var name = ""
            for (n in spNames.keys) {
                if (spNames[n] == key) name = n
            }
            if (name.isEmpty()) return key
            addWordListDataIfAbsent(name)
            key
        } catch (ignored: Exception) {
            key
        }
    }

    /** 各分源标签的结果条数：「全部」为总数，其余按源统计 */
    private fun sourceWordCounts(): Map<String, Int> {
        val counts = HashMap<String, Int>()
        counts[SEARCH_ALL_NAME] = mainResults.size
        for (name in wordList) {
            if (name == SEARCH_ALL_NAME) continue
            val key = spNames[name] ?: continue
            counts[name] = resultVods[key]?.size ?: 0
        }
        return counts
    }

    private fun addWordListDataIfAbsent(name: String) {
        if (TextUtils.isEmpty(name) || !wordListNames.add(name)) return
        if (wordList.contains(name)) return
        wordList = wordList + name
    }

    private fun setWordListData(data: List<String>) {
        wordListVersion++
        wordListNames.clear()
        wordListNames.addAll(data)
        wordList = data
    }

    private fun filterResult(spName: String) {
        if (TextUtils.isEmpty(spName)) return
        selectedWordName = spName
        if (spName == SEARCH_ALL_NAME) {
            filterMode = false
            return
        }
        filterMode = true
        val key = spNames[spName] ?: return
        if (searchFilterKey == key) return
        searchFilterKey = key
        filterResults = resultVods[key] ?: emptyList()
    }

    private fun openSearchVideo(video: Movie.Video, isFilter: Boolean) {
        pauseSearchTasks()
        if (video.tag == "folder") {
            folderHistory.add(ArrayList(if (isFilter) filterResults else mainResults))
            folderHistoryFilter.add(isFilter)
            folderHistorySiteKeys.add(getSelectedSearchSiteKey())
            folderFilterMode = isFilter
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
            val currentSiteKey = getSelectedSearchSiteKey()
            val folderSiteKey = folderHistorySiteKeys[folderHistorySiteKeys.size - 1]
            if (currentSiteKey != folderSiteKey) {
                folderLoading = false
                folderHistory.clear()
                folderHistoryFilter.clear()
                folderHistorySiteKeys.clear()
                super.onBackPressed()
                return
            }
            folderLoading = false
            val previous = folderHistory.removeAt(folderHistory.size - 1)
            val isFilter = folderHistoryFilter.removeAt(folderHistoryFilter.size - 1)
            folderHistorySiteKeys.removeAt(folderHistorySiteKeys.size - 1)
            filterMode = isFilter
            if (isFilter) filterResults = previous else mainResults = previous
            return
        }
        super.onBackPressed()
    }

    private fun getSelectedSearchSiteKey(): String {
        if (TextUtils.isEmpty(selectedWordName) || selectedWordName == SEARCH_ALL_NAME) return SEARCH_ALL_NAME
        val key = spNames[selectedWordName]
        return if (key.isNullOrEmpty()) selectedWordName else key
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

    private fun startSearchPump(searchToken: String) {
        val executor = searchTimeoutExecutor ?: return
        executor.scheduleWithFixedDelay({
            try {
                if (!isCurrentSearchToken(searchToken) || allRunCount.get() <= 0) return@scheduleWithFixedDelay
                if (getWaitingSearchCount() > 0) {
                    startNextSearchBatch(searchToken)
                    updateSearchStatusOnUiThread()
                }
            } catch (ignored: Throwable) {
            }
        }, SEARCH_PUMP_SECONDS, SEARCH_PUMP_SECONDS, TimeUnit.SECONDS)
    }

    private fun updateSearchStatusOnUiThread() {
        runOnUiThread { updateSearchStatus() }
    }

    private fun scheduleSearchTimeout(sourceKey: String, searchToken: String) {
        val executor = searchTimeoutExecutor ?: return
        executor.schedule({
            if (!isCurrentSearchToken(searchToken)) return@schedule
            if (markSearchFinished(sourceKey, searchToken)) {
                timedOutSearchCount.incrementAndGet()
                releaseSearchSlotAndStartNext(sourceKey, searchToken)
                runOnUiThread {
                    updateSearchStatus()
                    finishSearchIfDone()
                }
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
            updateSearchStatusOnUiThread()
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
        startedSearchCountOffset = Math.max(0, totalSearchCount.get() - allRunCount.get())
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
        startSearchPump(currentSearchToken)
        updateSearchStatus()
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
            updateSearchStatus()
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

    private fun getWaitingSearchCount(): Int {
        synchronized(waitingSearchTasks) {
            return waitingSearchTasks.size
        }
    }

    private fun finishSearchIfDone() {
        if (allRunCount.get() > 0) return
        searchPaused = false
        updateSearchStatus()
        loading = false
        if (mainResults.isEmpty() && resultVods.isEmpty()) empty = true
        cancel()
        searchTimeoutExecutor?.shutdownNow()
        searchTimeoutExecutor = null
    }

    private fun getStartedSearchCount(): Int {
        synchronized(startedSearchKeys) {
            return startedSearchCountOffset + startedSearchKeys.size
        }
    }

    private fun updateSearchStatus() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            updateSearchStatusOnUiThread()
            return
        }
        val total = totalSearchCount.get()
        val pending = allRunCount.get()
        val finished = Math.max(0, total - pending)
        val started = Math.min(total, getStartedSearchCount())
        val results = mainResults.size
        val timeouts = timedOutSearchCount.get()
        when {
            total <= 0 -> {
                statusFirst = "准备搜索"
                statusSecond = "结果 0"
            }

            searchPaused && pending > 0 -> {
                statusFirst = "已暂停 $finished/$total"
                statusSecond = "结果 $results · 待 $pending"
            }

            pending <= 0 -> {
                statusFirst = "搜索完成 $results"
                statusSecond = "源 $total/$total" + if (timeouts > 0) " · 超时 $timeouts" else ""
            }

            started >= total -> {
                statusFirst = if (finished > 0) "等慢源 $pending" else "等待返回 $pending"
                statusSecond = "结果 $results · 完成 $finished/$total"
            }

            else -> {
                statusFirst = "搜源 $started/$total"
                statusSecond = "结果 $results · 待 $pending"
            }
        }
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
                    runOnUiThread {
                        updateSearchStatus()
                        finishSearchIfDone()
                    }
                }
            }
        }
    }

    private fun cancel() {
        OkGo.getInstance().cancelTag("search")
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun server(event: ServerEvent) {
        if (event.type == ServerEvent.SERVER_SEARCH) {
            val title = event.obj as? String ?: return
            loading = true
            search(title)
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
        } else if (event.type == RefreshEvent.TYPE_QUICK_SEARCH_WORD) {
            @Suppress("UNCHECKED_CAST")
            val data = event.obj as? List<String>
            if (data != null) fenciWords = data
        }
        updateSearchStatus()
    }

    override fun onDestroy() {
        super.onDestroy()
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
        val list = if (filterMode) filterResults else mainResults
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Transparent)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = { finish() },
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
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = searchTitle,
                        color = BlinkColors.Brand,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$statusFirst · $statusSecond",
                        color = BlinkColors.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                BlinkFilterChip(
                    text = if (railExpanded) "收起站点" else "站点",
                    selected = railExpanded,
                    onClick = { railExpanded = !railExpanded }
                )
            }

            if (fenciWords.isNotEmpty()) {
                ChipsRow(values = fenciWords, selected = "") { word ->
                    search(word)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                // 左侧站点栏（可折叠，默认收起），右侧展示所选站点的影片
                if (railExpanded && wordList.isNotEmpty()) {
                    SiteRail(
                        items = wordList,
                        counts = sourceWordCounts(),
                        selected = selectedWordName,
                        onSelect = { word ->
                            if (selectedWordName != word) filterResult(word)
                        }
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    when {
                        loading && list.isEmpty() -> Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp))
                        }

                        list.isEmpty() && empty -> CenterTip("没有搜索到相关内容")
                        list.isEmpty() -> CenterTip("正在搜索...")
                        else -> LazyVerticalGrid(
                            columns = GridCells.Fixed(adaptiveSpanCount(if (railExpanded) 2 else 3)),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = if (railExpanded) 4.dp else 12.dp,
                                end = 12.dp,
                                top = 4.dp,
                                bottom = 16.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(count = list.size) { index ->
                                val video = list[index]
                                val folder = video.tag == "folder"
                                VodGridCard(
                                    pic = video.pic,
                                    title = video.name.orEmpty(),
                                    badge = if (folder) "文件夹" else video.note?.takeIf { it.isNotEmpty() },
                                    badgeAtEnd = true,
                                    overlayCaption = sourceName(video),
                                    onClick = { openSearchVideo(video, filterMode) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SiteRail(
    items: List<String>,
    counts: Map<String, Int>,
    selected: String,
    onSelect: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .width(104.dp)
            .fillMaxHeight()
            .padding(start = 8.dp, end = 4.dp),
        contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(count = items.size) { index ->
            val name = items[index]
            val active = name == selected
            val count = counts[name]
            Surface(
                onClick = { onSelect(name) },
                modifier = Modifier.fillMaxWidth(),
                shape = BlinkShapes.Capsule,
                color = if (active) BlinkColors.Brand.copy(alpha = 0.18f) else BlinkColors.GhostFill,
                border = BorderStroke(1.dp, if (active) BlinkColors.Brand.copy(alpha = 0.38f) else BlinkColors.Stroke)
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text(
                        text = name,
                        color = if (active) BlinkColors.Brand else BlinkColors.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (count != null) {
                        Text(
                            text = "$count 部",
                            color = BlinkColors.TextTertiary,
                            fontSize = 10.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChipsRow(
    values: List<String>,
    selected: String,
    counts: Map<String, Int> = emptyMap(),
    onSelect: (String) -> Unit
) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(count = values.size) { index ->
            val value = values[index]
            val active = value == selected
            val count = counts[value]
            val label = if (count != null) "$value · $count" else value
            BlinkFilterChip(
                text = label,
                selected = active,
                onClick = { onSelect(value) }
            )
        }
    }
}

@Composable
private fun CenterTip(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text = text, color = BlinkColors.TextTertiary, fontSize = 13.sp)
    }
}
