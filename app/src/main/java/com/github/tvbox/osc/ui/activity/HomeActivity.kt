package com.github.tvbox.osc.ui.activity

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.DiffUtil
import com.github.tvbox.osc.R
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.base.ComposeActivity
import com.github.tvbox.osc.bean.AbsSortXml
import com.github.tvbox.osc.bean.AbsXml
import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.bean.MovieSort
import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.cache.RoomDataManger
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.server.ControlManager
import com.github.tvbox.osc.ui.adapter.SelectDialogAdapter
import com.github.tvbox.osc.ui.component.BlinkActionSheet
import com.github.tvbox.osc.ui.component.BlinkComponent
import com.github.tvbox.osc.ui.component.SheetAction
import com.github.tvbox.osc.ui.component.AddSiteGuideCard
import com.github.tvbox.osc.ui.component.EmptyState
import com.github.tvbox.osc.ui.component.FolderFrame
import com.github.tvbox.osc.ui.component.HomeAction
import com.github.tvbox.osc.ui.component.HomeBottomNav
import com.github.tvbox.osc.ui.component.MainNav
import com.github.tvbox.osc.ui.component.HomeGridContent
import com.github.tvbox.osc.ui.component.HomeGridState
import com.github.tvbox.osc.ui.component.HomeBannerCarousel
import com.github.tvbox.osc.ui.component.HomeSkeleton
import com.github.tvbox.osc.ui.component.HomeTab
import com.github.tvbox.osc.ui.component.HomeTabRow
import com.github.tvbox.osc.ui.component.HomeTopBar
import com.github.tvbox.osc.ui.component.HomeUserContent
import com.github.tvbox.osc.util.DetailPrefetcher
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.PosterPalette
import com.github.tvbox.osc.ui.dialog.SelectDialog
import com.github.tvbox.osc.ui.dialog.TipDialog
import com.github.tvbox.osc.ui.dialog.UpdateDialog
import com.github.tvbox.osc.util.AppManager
import com.github.tvbox.osc.util.AppUpdate
import com.github.tvbox.osc.util.ClipboardHelper
import com.github.tvbox.osc.util.ConfigUpdateManager
import com.github.tvbox.osc.util.ConfigUpdateManager.PendingUpdate
import com.github.tvbox.osc.util.CrashHandler
import com.github.tvbox.osc.util.DefaultConfig
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.Preconnect
import com.github.tvbox.osc.util.ScreenUtils
import com.github.tvbox.osc.util.UA
import com.github.tvbox.osc.util.WatchLaterStore
import com.github.tvbox.osc.viewmodel.SourceViewModel
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.lzy.okgo.OkGo
import com.lzy.okgo.callback.AbsCallback
import com.lzy.okgo.model.Response
import com.orhanobut.hawk.Hawk
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode
import java.util.Calendar

/**
 * 首页（Compose）：顶部信息栏 + 分类标签 + 分类内容（推荐网格 / 我的）
 */
class HomeActivity : ComposeActivity() {

    private lateinit var sourceViewModel: SourceViewModel

    private var sourceName by mutableStateOf("")
    private var tabs by mutableStateOf<List<HomeTab>>(emptyList())
    private var selectedTab by mutableStateOf(0)
    private var loadingHome by mutableStateOf(true)
    private var loadError by mutableStateOf<String?>(null)
    private var hotVideos by mutableStateOf<List<Movie.Video>>(emptyList())
    private var hotLabel by mutableStateOf("豆瓣热播")
    private var hotDeleteMode by mutableStateOf(false)
    private var sheetTitle by mutableStateOf("")
    private var sheetActions by mutableStateOf<List<SheetAction>>(emptyList())
    /** 剪贴板识别结果：非空时弹提示条，避免同一内容重复弹出 */
    private var clipboardCandidate by mutableStateOf<ClipboardHelper.Candidate?>(null)

    private val handler = Handler(Looper.getMainLooper())
    /** 站点首屏请求兜底：超过 20s 还没结果就先给出错误态，不再让骨架屏干等 */
    private val homeLoadTimeoutMs = 20_000L
    private val homeLoadTimeoutRunnable = Runnable { onHomeLoadTimeout() }
    private val spiderWarmRunnable = Runnable { ApiConfig.get().warmSearchSpiders() }
    /** 下一个分类第一页的预取：切 tab 时直接命中磁盘缓存 */
    private val prefetchTabRunnable = Runnable { prefetchNextTab() }
    private var useCacheConfig = false
    /** 自动更新去重：同一份内容只尝试应用一次，避免反复请求和弹提示（下次启动会重新尝试） */
    private val autoUpdateAttempts = HashSet<String>()
    /** 本次启动是否已经做过「当前源」快速比对 */
    private var launchConfigChecked = false
    private var coldStart = false
    private var dataInitOk = false
    private var jarInitOk = false
    /** 主 JAR 是否正在后台加载 */
    private var jarLoading = false
    /** 首页内容是否已经开始请求，避免配置回调重复触发 */
    private var homeSortStarted = false
    private var homeSortLoading = false
    private var loadingSourceKey: String? = null
    private var skipNextUpdate = false
    private var sortRecVideos: List<Movie.Video> = emptyList()
    private var previousHomeName: String? = null
    private var previousHomeSource: SourceBean? = null
    private var exitTime = 0L
    private var menuKeyDownTime = 0L
    private var sortRecIndex = 0

    private var pendingGrid: HomeGridState? = null
    private var pendingReset = false
    private var pendingPage = 1
    /** 本次列表请求是否已经用磁盘缓存上过屏：网络失败时保留缓存内容不清空 */
    private var pendingCacheShown = false

    private var configErrorDialog: TipDialog? = null
    private var siteSwitchDialog: SelectDialog<SourceBean>? = null

    override fun init() {
        EventBus.getDefault().register(this)
        ControlManager.get().startServer()
        sourceViewModel = ViewModelProvider(this).get(SourceViewModel::class.java)
        observe()
        sourceName = getString(R.string.app_name)
        super.init()
        val cacheFromIntent = intent?.extras?.getBoolean("useCache", false) ?: false
        coldStart = !cacheFromIntent
        useCacheConfig = cacheFromIntent
        // 冷启动优先用本地缓存配置（12h 内），先出分类再加载站点内容，不再每次都在等配置请求
        if (!useCacheConfig) useCacheConfig = ApiConfig.get().hasUsableCachedConfig()
        showPendingCrashIfAny()
        checkUpdateSilently()
        initData()
    }

    override fun onResume() {
        super.onResume()
        handler.postDelayed({ checkClipboard() }, 350L)
        // 配置健康检查会并发拉取多个配置，放到首页内容出来之后再跑，避免抢带宽拖慢首页
        handler.postDelayed({ checkConfigUpdates() }, 6000L)
    }

    /** 订阅配置定时更新：到期后台检查，当前源有新版本时自动应用并刷新首页 */
    private fun checkConfigUpdates() {
        if (isFinishing || isDestroyed) return
        if (!launchConfigChecked) {
            launchConfigChecked = true
            // 每次启动先快速比对当前源：改完远端配置 / JAR，下次启动即生效，不用等订阅间隔
            ConfigUpdateManager.checkActiveOnLaunch { onActiveConfigUpdated() }
            return
        }
        ConfigUpdateManager.autoCheckIfDue { pending ->
            if (isFinishing || isDestroyed || pending.isEmpty()) return@autoCheckIfDue
            val current: String = Hawk.get(HawkConfig.API_URL, "")
            pending.firstOrNull { it.apiUrl == current }?.let { autoApplyConfigUpdate(it) }
            val others = pending.filterNot { it.apiUrl == current }
            if (others.isNotEmpty()) {
                val addedTotal = others.sumOf { it.addedCount }
                Toast.makeText(
                    this,
                    "${others.size} 个其它配置有新源（新增 $addedTotal 个），可在配置管理查看",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
        // 配置管理页可能已经检查过并写入了 pending，这里补一次当前源的自动应用
        if (ConfigUpdateManager.autoUpdateHours() > 0) {
            val current: String = Hawk.get(HawkConfig.API_URL, "")
            if (current.isNotEmpty()) {
                ConfigUpdateManager.pendingFor(current)?.let { autoApplyConfigUpdate(it) }
            }
        }
    }

    /** 启动时比对发现当前源已更新：首页前台就立即刷新，否则缓存生效到下次启动 */
    private fun onActiveConfigUpdated() {
        if (isFinishing || isDestroyed) return
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        toast("数据源已更新，正在刷新")
        handler.post { refreshHome(true) }
    }

    /** 当前源有新版本时直接应用，不再让用户去配置管理手动点“立即更新” */
    private fun autoApplyConfigUpdate(pending: PendingUpdate) {
        val key = pending.apiUrl + "|" + pending.newHash
        if (!autoUpdateAttempts.add(key)) return
        val currentVod: String = Hawk.get(HawkConfig.API_URL, "")
        val currentLive: String = Hawk.get(HawkConfig.LIVE_API_URL, "")
        val affectsVod = pending.apiUrl == currentVod
        ConfigUpdateManager.applyUpdate(pending.apiUrl) { ok, message ->
            if (isFinishing || isDestroyed) return@applyUpdate
            if (!ok) {
                toast("数据源自动更新失败：$message")
                return@applyUpdate
            }
            when {
                affectsVod && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) -> {
                    toast("数据源已自动更新，正在刷新")
                    handler.post { refreshHome(true) }
                }
                // 在播放页 / 其它页面时只写入缓存，下次进入首页或启动时生效，避免打断播放
                affectsVod -> Unit
                pending.apiUrl == currentLive -> toast("直播源已自动更新，进入直播后生效")
                else -> toast("$message（切换该配置后生效）")
            }
        }
    }

    /** 智能剪贴板识别：首页前台时读取剪贴板，识别片名或链接后给出操作提示 */
    private fun checkClipboard() {
        if (isFinishing || isDestroyed) return
        if (clipboardCandidate != null || sheetActions.isNotEmpty()) return
        val candidate = ClipboardHelper.detect(this) ?: return
        ClipboardHelper.markHandled(candidate.raw)
        clipboardCandidate = candidate
    }

    private fun buildClipboardActions(candidate: ClipboardHelper.Candidate): List<SheetAction> {
        val actions = ArrayList<SheetAction>()
        val url = candidate.url
        if (!url.isNullOrEmpty()) {
            actions.add(
                SheetAction(label = "打开链接", iconRes = R.drawable.icon_play) {
                    openClipboardUrl(url)
                }
            )
        }
        val keyword = candidate.keyword
        if (keyword.isNotEmpty()) {
            actions.add(
                SheetAction(label = "搜索「$keyword」", iconRes = R.drawable.icon_search) {
                    searchKeyword(keyword)
                }
            )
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

    private fun searchKeyword(word: String) {
        val intent = if (Hawk.get(HawkConfig.FAST_SEARCH_MODE, true)) {
            Intent(this, FastSearchActivity::class.java)
        } else {
            Intent(this, SearchActivity::class.java)
        }
        intent.putExtra("title", word)
        startActivity(intent)
    }

    /** 启动静默检查更新：24 小时内只查一次，发现新版本才弹窗 */
    private fun checkUpdateSilently() {
        AppUpdate.checkSilently(this) { info ->
            if (isFinishing || isDestroyed) return@checkSilently
            handler.postDelayed({
                if (!isFinishing && !isDestroyed) UpdateDialog(this, info).show()
            }, 2000)
        }
    }

    /** 上次崩溃如果没来得及展示（或崩溃页未能拉起），这次启动时补上 */
    private fun showPendingCrashIfAny() {
        val report = CrashHandler.consumePendingReport(this) ?: return
        handler.post {
            startActivity(
                Intent(this, CrashActivity::class.java)
                    .putExtra(CrashActivity.EXTRA_REPORT, report)
            )
        }
    }

    private fun observe() {
        sourceViewModel.sortResult.observe(this) { absXml -> onSortResult(absXml) }
        sourceViewModel.listResult.observe(this) { absXml -> onListResult(absXml) }
        sourceViewModel.actionResult.observe(this) { json ->
            val msg = json?.optString("msg").orEmpty()
            if (msg.isNotEmpty()) {
                toast(msg)
                currentGridTab()?.let { loadGrid(it, true) }
            }
        }
    }

    private fun initData() {
        if (dataInitOk) {
            // 配置已就绪：JAR 与首页内容并行准备，首屏先用缓存出内容，不再串行等 JAR 加载完
            maybeLoadJar()
            if (!homeSortStarted) {
                homeSortStarted = true
                loadHomeSort(false)
                if (coldStart && Hawk.get(HawkConfig.DEFAULT_LOAD_LIVE, false)) {
                    jumpActivity(LivePlayActivity::class.java)
                }
            }
            return
        }
        ApiConfig.get().loadConfig(useCacheConfig, object : ApiConfig.LoadConfigCallback {
            override fun notice(msg: String) {
                handler.post { toast(msg) }
            }

            override fun success() {
                dataInitOk = true
                handler.post { initData() }
            }

            override fun error(msg: String) {
                if (msg.equals("-1", ignoreCase = true)) {
                    handler.post {
                        dataInitOk = true
                        initData()
                    }
                    return
                }
                handler.post {
                    if (isActivityUnavailable()) return@post
                    if (configErrorDialog == null) {
                        configErrorDialog = TipDialog(this@HomeActivity, msg, "重试", "取消", object : TipDialog.OnListener {
                            override fun left() {
                                handler.post {
                                    dismissConfigErrorDialog()
                                    initData()
                                }
                            }

                            override fun right() {
                                dataInitOk = true
                                handler.post {
                                    dismissConfigErrorDialog()
                                    initData()
                                }
                            }

                            override fun cancel() {
                                dataInitOk = true
                                handler.post {
                                    dismissConfigErrorDialog()
                                    initData()
                                }
                            }
                        })
                    }
                    configErrorDialog?.takeIf { !it.isShowing }?.show()
                }
            }
        }, this)
    }

    /** 主 JAR 后台加载：与首页内容并行，失败只提示，不阻塞首屏 */
    private fun maybeLoadJar() {
        if (jarInitOk || jarLoading) return
        val spider: String? = ApiConfig.get().spider
        if (spider.isNullOrEmpty()) {
            jarInitOk = true
            return
        }
        jarLoading = true
        ApiConfig.get().loadJar(useCacheConfig, spider, object : ApiConfig.LoadConfigCallback {
            override fun success() {
                jarLoading = false
                jarInitOk = true
            }

            override fun notice(msg: String) {
                handler.post { toast(msg) }
            }

            override fun error(msg: String) {
                jarLoading = false
                jarInitOk = true
                handler.post { toast("$msg jar load err") }
            }
        })
    }

    private fun loadHomeSort(keepCurrentContent: Boolean) {
        val home = ApiConfig.get().homeSourceBean
        homeSortLoading = keepCurrentContent
        if (home?.name?.isNotEmpty() == true) {
            // 配置解析完就能拿到站点名，先在顶栏显示出来，不用等站点内容请求回来
            if (keepCurrentContent) previousHomeName = sourceName
            sourceName = home.name
        }
        if (home == null) {
            loadingSourceKey = null
            if (!keepCurrentContent) loadingHome = true
            sourceViewModel.getSort(null)
            return
        }
        loadingSourceKey = home.key
        if (!keepCurrentContent) loadingHome = true
        loadError = null
        // 配置解析完就先握手：站点 api / JAR 域名提前完成 DNS 与连接，首屏更快
        Preconnect.warmSource(home.api, home.jar)
        armHomeLoadWatchdog()
        sourceViewModel.getSort(loadingSourceKey)
    }

    private fun armHomeLoadWatchdog() {
        handler.removeCallbacks(homeLoadTimeoutRunnable)
        handler.postDelayed(homeLoadTimeoutRunnable, homeLoadTimeoutMs)
    }

    private fun onHomeLoadTimeout() {
        if (!homeSortLoading && loadingSourceKey == null) return
        val hadContent = tabs.isNotEmpty()
        homeSortLoading = false
        loadingSourceKey = null
        loadingHome = false
        if (hadContent) {
            // 后台刷新超时：保留当前内容，不把整页切成错误态
            toast("站点刷新超时，已保留当前内容")
        } else {
            loadError = "站点加载超时，请重试或切换站点"
        }
    }

    /** 首页内容出来后预热其它可搜索站点，首次搜索 / 换源少等一次 JAR 加载 */
    private fun scheduleSpiderWarm() {
        handler.removeCallbacks(spiderWarmRunnable)
        handler.postDelayed(spiderWarmRunnable, 2500L)
    }

    private fun onSortResult(absXml: AbsSortXml?) {
        if (skipNextUpdate) {
            skipNextUpdate = false
            return
        }
        if (!homeSortLoading && loadingSourceKey == null) return
        if (absXml?.sourceKey != null && loadingSourceKey != null && loadingSourceKey != absXml.sourceKey) return
        // 磁盘缓存结果先出内容，仍要等网络刷新替换，这里不结束加载态
        val fromCache = absXml?.fromCache == true
        handler.removeCallbacks(homeLoadTimeoutRunnable)
        if (fromCache) handler.postDelayed(homeLoadTimeoutRunnable, homeLoadTimeoutMs)
        loadingHome = false
        sortRecVideos = absXml?.videoList ?: emptyList()
        val homeKey = ApiConfig.get().homeSourceBean.key
        val classes = absXml?.classes
        // 影视类站点（或自带「推荐 / 首页」分类的站点）显示 app 的推荐（豆瓣热播）页，并保留站点全部分类；
        // 非影视站点（如音乐站点）只展示它自己的分类，不强制显示推荐。
        val rawSorts = classes?.sortList
        val siteHasRecommend = rawSorts?.any { isRecommendSort(it.name) } == true
        val isVideoSite = rawSorts.isNullOrEmpty() || rawSorts.any { isVideoSort(it.name) }
        val sortList = DefaultConfig.adjustSort(
            homeKey,
            rawSorts ?: ArrayList<MovieSort.SortData>(),
            siteHasRecommend || isVideoSite
        )
        // 推荐页按设置命名，站点已有同名分类时避让
        sortList.firstOrNull { it.id == "my0" }?.let { tab ->
            val siteNames = rawSorts?.mapNotNull { it.name }?.toSet().orEmpty()
            val preferred = when (Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC)) {
                1 -> "推荐"
                2 -> "历史"
                else -> "豆瓣热播"
            }
            tab.name = if (preferred in siteNames) {
                if ("豆瓣热播" !in siteNames) "豆瓣热播" else "精选推荐"
            } else {
                preferred
            }
        }
        updateTabs(sortList)
        val home = ApiConfig.get().homeSourceBean
        if (home?.name?.isNotEmpty() == true) sourceName = home.name
        if (!fromCache) {
            homeSortLoading = false
            loadingSourceKey = null
        }
        previousHomeName = null
        previousHomeSource = null
        scheduleSpiderWarm()
    }

    /** 站点分类里是否已经有「推荐 / 首页」这类首屏分类 */
    private fun isRecommendSort(name: String?): Boolean {
        val n = name?.trim().orEmpty()
        if (n.isEmpty()) return false
        return n == "推荐" || n == "首页" || n == "主页" || n == "最新" ||
            n.equals("home", true) || n.equals("recommend", true)
    }

    /** 分类名是否属于影视类内容，用于判断是否给该站点显示推荐页 */
    private fun isVideoSort(name: String?): Boolean {
        val n = name?.trim().orEmpty()
        if (n.isEmpty()) return false
        val lower = n.lowercase()
        val keywords = listOf(
            "电影", "剧", "综艺", "动漫", "动画", "纪录", "短剧", "影视", "视频", "筛选",
            "热播", "影院",
            "movie", "film", "tv", "drama", "anime", "cinema"
        )
        return keywords.any { lower.contains(it) }
    }

    /** 每个站点记住上次停留的分类，切回该站点时恢复 */
    private fun tabMemoryKey(): String = "home_tab_" + ApiConfig.get().homeSourceBean.key

    private fun updateTabs(sortList: List<MovieSort.SortData>) {
        val old = tabs
        val unchanged = old.size == sortList.size && old.indices.all {
            old[it].sortData.id == sortList[it].id && old[it].title == sortList[it].name.orEmpty()
        }
        if (unchanged) {
            // 缓存先出内容后的静默刷新：分类没变就复用已加载的列表，只刷新推荐 / 历史这类本地内容
            tabs.getOrNull(selectedTab)?.takeIf { it.isUser }?.let { loadHotVod() }
            return
        }
        val newTabs = sortList.map { HomeTab(it) }
        tabs = newTabs
        val saved = Hawk.get(tabMemoryKey(), 0)
        val index = when {
            sortRecIndex in 1 until newTabs.size -> sortRecIndex
            saved in newTabs.indices -> saved
            else -> 0
        }
        sortRecIndex = index
        selectedTab = index
        newTabs.getOrNull(index)?.let { loadTab(it) }
        schedulePrefetchNextTab()
    }

    /** 首页内容出来后延迟预取下一个分类，避开当前分类的请求 */
    private fun schedulePrefetchNextTab() {
        handler.removeCallbacks(prefetchTabRunnable)
        handler.postDelayed(prefetchTabRunnable, 1500L)
    }

    private fun prefetchNextTab() {
        if (isActivityUnavailable()) return
        val next = tabs.getOrNull(selectedTab + 1) ?: return
        if (next.isUser) return
        sourceViewModel.prefetchList(ApiConfig.get().homeSourceBean.key, next.sortData)
    }

    private fun loadTab(tab: HomeTab) {
        if (tab.isUser) {
            loadHotVod()
        } else {
            val state = tab.grid ?: return
            if (!state.loadedOnce) loadGrid(tab, true)
        }
    }

    private fun selectTab(index: Int) {
        if (index !in tabs.indices) return
        selectedTab = index
        sortRecIndex = index
        Hawk.put(tabMemoryKey(), index)
        val tab = tabs[index]
        if (tab.isUser) {
            loadHotVod()
        } else {
            loadGrid(tab, true)
        }
        schedulePrefetchNextTab()
    }

    private fun currentGridTab(): HomeTab? = tabs.getOrNull(selectedTab)?.takeIf { !it.isUser }

    private fun loadGrid(tab: HomeTab, reset: Boolean) {
        val state = tab.grid ?: return
        if (state.loading) return
        if (!reset && state.noMore) return
        val page = if (reset) 1 else state.page
        state.loading = true
        if (reset) {
            state.loadedOnce = false
        }
        pendingGrid = state
        pendingReset = reset
        pendingPage = page
        pendingCacheShown = false
        sourceViewModel.getList(state.sortData, page)
    }

    private fun onListResult(absXml: AbsXml?) {
        val state = pendingGrid ?: return
        // 切换站点后，上一个站点的列表响应才回来：直接丢弃，别写进新站点的列表
        val homeKey = ApiConfig.get().homeSourceBean.key
        if (absXml?.sourceKey != null && absXml.sourceKey != homeKey) return
        val reset = pendingReset
        val page = pendingPage
        val list = absXml?.movie?.videoList
        // 磁盘缓存先上屏：保留请求状态，等网络结果回来再替换，避免陈旧内容停住不更新
        if (absXml != null && absXml.msg == SourceViewModel.LIST_CACHE_MARK) {
            if (!reset || list.isNullOrEmpty() || state.loadedOnce) return
            pendingCacheShown = true
            state.videos = list
            state.maxPage = absXml.movie?.pagecount ?: 0
            DetailPrefetcher.prefetchCovers(list)
            return
        }
        val cacheShown = pendingCacheShown
        pendingCacheShown = false
        pendingGrid = null
        state.loading = false
        state.loadedOnce = true
        if (!list.isNullOrEmpty()) {
            state.videos = if (reset) list else state.videos + list
            state.page = page + 1
            state.maxPage = absXml?.movie?.pagecount ?: 0
            state.noMore = state.maxPage > 0 && state.page > state.maxPage
            // 首屏封面批量预取，滚动时不用等网络
            if (reset) DetailPrefetcher.prefetchCovers(list)
        } else {
            // 请求失败 / 空结果：已经用缓存上过屏时保留缓存内容，避免整页闪空
            if (reset && !cacheShown) state.videos = emptyList()
            state.noMore = true
            if (!reset) toast("没有更多了")
        }
    }

    private fun onVideoClick(tab: HomeTab, video: Movie.Video) {
        if (video.action != null) {
            sourceViewModel.action(video.sourceKey, video.action)
            return
        }
        val folderMode = tab.grid?.sortData?.flag?.firstOrNull().let { it == '1' || it == '2' }
        if (folderMode && (video.tag == "folder" || video.tag == "cover")) {
            openFolder(tab, video)
            return
        }
        openVideo(video)
    }

    private fun openFolder(tab: HomeTab, video: Movie.Video) {
        val state = tab.grid ?: return
        state.folderStack.add(
            FolderFrame(
                sortId = state.sortData.id,
                flag = state.sortData.flag,
                videos = state.videos,
                page = state.page,
                maxPage = state.maxPage,
                noMore = state.noMore
            )
        )
        state.sortData.flag = if (video.tag == "folder") "1" else "2"
        state.sortData.id = video.id
        state.videos = emptyList()
        state.page = 1
        state.maxPage = 1
        state.noMore = false
        loadGrid(tab, true)
    }

    private fun backFromFolder(tab: HomeTab): Boolean {
        val state = tab.grid ?: return false
        val frame = if (state.folderStack.isEmpty()) null else state.folderStack.removeAt(state.folderStack.size - 1)
        if (frame == null) return false
        state.sortData.id = frame.sortId
        state.sortData.flag = frame.flag
        state.videos = frame.videos
        state.page = frame.page
        state.maxPage = frame.maxPage
        state.noMore = frame.noMore
        state.loadedOnce = true
        return true
    }

    private fun openVideo(video: Movie.Video) {
        DetailPrefetcher.prefetch(video.sourceKey, video.pic)
        val bundle = Bundle()
        bundle.putString("id", video.id)
        bundle.putString("sourceKey", video.sourceKey)
        bundle.putString("title", video.name)
        if (video.id?.startsWith("msearch:") == true) {
            if (Hawk.get(HawkConfig.FAST_SEARCH_MODE, true)) {
                jumpActivity(FastSearchActivity::class.java, bundle)
            } else {
                jumpActivity(SearchActivity::class.java, bundle)
            }
        } else {
            bundle.putString("picture", video.pic)
            // 点击后立即预取详情原始响应，进入详情页直接命中缓存
            SourceViewModel.prefetchDetail(video.sourceKey, video.id)
            jumpActivity(DetailActivity::class.java, bundle)
        }
    }

    private fun onVideoLongClick(video: Movie.Video) {
        showVideoSheet(video)
    }

    /** 长按菜单：收藏/取消收藏、复制链接、同名搜索 */
    private fun showVideoSheet(video: Movie.Video) {
        val sourceKey = video.sourceKey
        val vodId = video.id
        val collected = !vodId.isNullOrEmpty() && RoomDataManger.isVodCollect(sourceKey, vodId)
        val inWatchLater = !vodId.isNullOrEmpty() && WatchLaterStore.contains(sourceKey, vodId)
        sheetTitle = video.name.orEmpty()
        sheetActions = listOf(
            SheetAction(
                label = if (collected) "取消收藏" else "收藏",
                iconRes = R.drawable.icon_collect,
                onClick = {
                    if (!vodId.isNullOrEmpty()) {
                        if (collected) {
                            RoomDataManger.deleteVodCollect(sourceKey, video.toVodInfo())
                        } else {
                            RoomDataManger.insertVodCollect(sourceKey, video.toVodInfo())
                        }
                    }
                }
            ),
            SheetAction(
                label = if (inWatchLater) "移出待看" else "加入待看",
                iconRes = R.drawable.icon_collect,
                onClick = {
                    if (!vodId.isNullOrEmpty()) {
                        val added = WatchLaterStore.toggle(
                            sourceKey, vodId, video.name, video.pic, video.note
                        )
                        toast(if (added) "已加入待看" else "已移出待看")
                    }
                }
            ),
            SheetAction(
                label = "复制链接",
                iconRes = R.drawable.icon_transfer,
                onClick = { copyVideoLink(video) }
            ),
            SheetAction(
                label = "同名搜索",
                iconRes = R.drawable.icon_search,
                onClick = { jumpSearch(video) }
            )
        )
    }

    private fun copyVideoLink(video: Movie.Video) {
        val link = video.id.orEmpty()
        if (link.isEmpty()) return
        try {
            val manager = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            manager.setPrimaryClip(android.content.ClipData.newPlainText(video.name ?: "BlinkBox", link))
            ClipboardHelper.markHandled(link)
            Toast.makeText(this, "已复制链接", Toast.LENGTH_SHORT).show()
        } catch (th: Throwable) {
        }
    }

    private fun Movie.Video.toVodInfo(): VodInfo {
        val vodInfo = VodInfo()
        vodInfo.id = id
        vodInfo.name = name
        vodInfo.pic = pic
        vodInfo.note = note
        vodInfo.sourceKey = sourceKey
        return vodInfo
    }

    private fun onFilterToggle(state: HomeGridState, key: String, value: String) {
        if (state.sortData.filterSelect[key] == value) {
            state.sortData.filterSelect.remove(key)
        } else {
            state.sortData.filterSelect[key] = value
        }
        state.filterCount = state.sortData.filterSelectCount()
        currentGridTab()?.let { loadGrid(it, true) }
    }

    private fun loadHotVod() {
        val rec = Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC)
        when (rec) {
            1 -> {
                if (sortRecVideos.isNotEmpty()) {
                    hotLabel = "站点推荐"
                    hotVideos = sortRecVideos
                } else {
                    hotLabel = "豆瓣热播"
                    loadDouban()
                }
            }

            2 -> {
                hotLabel = "线上历史"
                hotVideos = RoomDataManger.getAllVodRecord(20).map { vodInfoToVideo(it) }
            }

            else -> {
                hotLabel = "豆瓣热播"
                loadDouban()
            }
        }
    }

    private fun vodInfoToVideo(vodInfo: VodInfo): Movie.Video {
        val vod = Movie.Video()
        vod.id = vodInfo.id
        vod.sourceKey = vodInfo.sourceKey
        vod.name = vodInfo.name
        vod.pic = vodInfo.pic
        if (!vodInfo.playNote.isNullOrEmpty()) {
            vod.note = "上次看到" + vodInfo.playNote
        }
        return vod
    }

    private fun loadDouban() {
        val cal = Calendar.getInstance()
        val today = String.format("%d%d%d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DATE))
        val requestDay = Hawk.get("home_hot_day", "")
        if (requestDay == today) {
            val json = Hawk.get("home_hot", "")
            if (json.isNotEmpty()) {
                val hots = parseDouban(json)
                if (hots.isNotEmpty()) {
                    hotVideos = hots
                    return
                }
            }
        }
        val year = cal.get(Calendar.YEAR)
        val url = "https://movie.douban.com/j/new_search_subjects?sort=U&range=0,10&tags=&playable=1&start=0&year_range=$year,$year"
        OkGo.get<String>(url)
            .headers("User-Agent", UA.randomOne())
            .execute(object : AbsCallback<String>() {
                override fun onSuccess(response: Response<String>) {
                    val netJson = response.body()
                    Hawk.put("home_hot_day", today)
                    Hawk.put("home_hot", netJson)
                    val hots = parseDouban(netJson)
                    runOnUiThread { hotVideos = hots }
                }

                override fun convertResponse(response: okhttp3.Response): String? {
                    return response.body()?.string()
                }
            })
    }

    private fun parseDouban(json: String?): List<Movie.Video> {
        val result = ArrayList<Movie.Video>()
        try {
            val infoJson = Gson().fromJson(json, JsonObject::class.java)
            val array = infoJson.getAsJsonArray("data") ?: return result
            val limit = minOf(array.size(), 25)
            for (i in 0 until limit) {
                val obj = array.get(i).asJsonObject
                val vod = Movie.Video()
                vod.name = obj.get("title")?.asString ?: ""
                vod.note = obj.get("rate")?.asString ?: ""
                if (vod.note.isNotEmpty()) vod.note += " 分"
                vod.pic = (obj.get("cover")?.asString ?: "") +
                    "@User-Agent=" + UA.randomOne() +
                    "@Referer=https://www.douban.com/"
                result.add(vod)
            }
        } catch (ignored: Throwable) {
        }
        return result
    }

    private fun onHotClick(vod: Movie.Video) {
        if (ApiConfig.get().sourceBeanList.isEmpty()) return
        val rec = Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC)
        if (rec == 1 && vod.action != null) {
            sourceViewModel.action(vod.sourceKey, vod.action)
            return
        }
        if (rec == 2 && hotDeleteMode) {
            deleteHotRecord(vod)
            return
        }
        if (vod.id?.startsWith("msearch:") == true) {
            jumpSearch(vod)
            return
        }
        val bundle = Bundle()
        bundle.putString("id", vod.id)
        bundle.putString("sourceKey", vod.sourceKey)
        bundle.putString("title", vod.name)
        bundle.putString("picture", vod.pic)
        SourceViewModel.prefetchDetail(vod.sourceKey, vod.id)
        jumpActivity(DetailActivity::class.java, bundle)
    }

    private fun onHotLongClick(vod: Movie.Video) {
        if (ApiConfig.get().sourceBeanList.isEmpty()) return
        val rec = Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC)
        when {
            vod.id?.startsWith("msearch:") == true -> {
                val bundle = Bundle()
                bundle.putString("id", vod.id)
                bundle.putString("sourceKey", vod.sourceKey)
                bundle.putString("title", vod.name)
                bundle.putString("picture", vod.pic)
                jumpActivity(DetailActivity::class.java, bundle)
            }

            rec == 2 -> {
                hotDeleteMode = !hotDeleteMode
                HawkConfig.hotVodDelete = hotDeleteMode
            }

            else -> {
                val bundle = Bundle()
                bundle.putString("title", vod.name)
                jumpActivity(FastSearchActivity::class.java, bundle)
            }
        }
    }

    private fun deleteHotRecord(vod: Movie.Video) {
        if (vod.id.isNullOrEmpty()) return
        val vodInfo = RoomDataManger.getVodInfo(vod.sourceKey, vod.id) ?: return
        RoomDataManger.deleteVodRecord(vod.sourceKey, vodInfo)
        hotVideos = hotVideos.filterNot { it.id == vod.id && it.sourceKey == vod.sourceKey }
        toast("已删除当前记录")
    }

    private fun jumpSearch(vod: Movie.Video) {
        val intent = if (Hawk.get(HawkConfig.FAST_SEARCH_MODE, true)) {
            Intent(this, FastSearchActivity::class.java)
        } else {
            Intent(this, SearchActivity::class.java)
        }
        intent.putExtra("title", vod.name)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        startActivity(intent)
    }

    private fun userActions(): List<HomeAction> = MainNav.items(this)

    private fun onUserAction(key: String) {
        if (key == MainNav.KEY_HOME) return
        HawkConfig.hotVodDelete = false
        hotDeleteMode = false
        MainNav.navigate(this, key, MainNav.KEY_HOME)
    }

    private fun refreshHome(restart: Boolean) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { refreshHome(restart) }
            return
        }
        if (isActivityUnavailable()) return
        dismissHomeDialogs()
        if (!restart) {
            loadHomeSort(true)
            return
        }
        val intent = Intent(applicationContext, HomeActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        val bundle = Bundle()
        bundle.putBoolean("useCache", true)
        intent.putExtras(bundle)
        startActivity(intent)
    }

    private fun refreshHomeSort() {
        val home = ApiConfig.get().homeSourceBean
        if (home != null) SourceViewModel.clearSortCache(home.key)
        hotVideos = emptyList()
        tabs.forEach { it.grid?.loadedOnce = false }
        refreshHome(false)
    }

    private fun showSiteSwitch() {
        if (isActivityUnavailable()) return
        val sites = ApiConfig.get().switchSourceBeanList
        if (sites.isEmpty()) return
        // 弹窗打开时预热候选站点域名，并后台预取它们的首页内容（限量），选中即出
        val current = ApiConfig.get().homeSourceBean
        val candidates = sites.asSequence()
            .filter { it !== current }
            .take(2)
            .toList()
        Preconnect.warm(candidates.map { it.api })
        candidates.forEach { sourceViewModel.prefetchSort(it.key) }
        var select = sites.indexOf(ApiConfig.get().homeSourceBean)
        if (select < 0 || select >= sites.size) select = 0
        if (siteSwitchDialog == null) {
            siteSwitchDialog = SelectDialog<SourceBean>(this).apply {
                setTip("请选择首页数据源")
                setColumns(2)
            }
        }
        siteSwitchDialog?.setAdapter(object : SelectDialogAdapter.SelectDialogInterface<SourceBean> {
            override fun click(value: SourceBean, pos: Int) {
                dismissSiteSwitchDialog()
                switchHomeSource(value)
            }

            override fun getDisplay(value: SourceBean): String = value.name
        }, object : DiffUtil.ItemCallback<SourceBean>() {
            override fun areItemsTheSame(oldItem: SourceBean, newItem: SourceBean): Boolean = oldItem === newItem

            override fun areContentsTheSame(oldItem: SourceBean, newItem: SourceBean): Boolean = oldItem.key == newItem.key
        }, sites, select)
        siteSwitchDialog?.takeIf { !it.isShowing }?.show()
    }

    /** 切换首页站点：先清掉上一个站点的分类 / 内容，立刻显示骨架屏，再请求新站点 */
    private fun switchHomeSource(value: SourceBean) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { switchHomeSource(value) }
            return
        }
        if (isActivityUnavailable()) return
        handler.removeCallbacks(prefetchTabRunnable)
        previousHomeSource = null
        previousHomeName = null
        ApiConfig.get().setSourceBean(value)
        tabs = emptyList()
        hotVideos = emptyList()
        sortRecVideos = emptyList()
        pendingGrid = null
        selectedTab = 0
        sortRecIndex = 0
        loadingHome = true
        loadError = null
        sourceName = value.name
        loadHomeSort(false)
    }

    private fun isActivityUnavailable(): Boolean = isFinishing || isDestroyed

    private fun dismissHomeDialogs() {
        dismissConfigErrorDialog()
        dismissSiteSwitchDialog()
    }

    private fun dismissConfigErrorDialog() {
        configErrorDialog?.let {
            if (it.isShowing) it.dismiss()
            configErrorDialog = null
        }
    }

    private fun dismissSiteSwitchDialog() {
        siteSwitchDialog?.let {
            if (it.isShowing) it.dismiss()
            siteSwitchDialog = null
        }
    }

    private fun cancelHomeSortLoading() {
        handler.removeCallbacks(homeLoadTimeoutRunnable)
        homeSortLoading = false
        loadingSourceKey = null
        previousHomeSource?.let { ApiConfig.get().setSourceBean(it) }
        previousHomeName?.takeIf { it.isNotEmpty() }?.let { sourceName = it }
        previousHomeSource = null
        previousHomeName = null
        loadingHome = false
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun doExit() {
        if (System.currentTimeMillis() - exitTime < 2000) {
            AppManager.getInstance().finishAllActivity()
            unregisterEventBus()
            ControlManager.get().stopServer()
            finish()
            android.os.Process.killProcess(android.os.Process.myPid())
            System.exit(0)
        } else {
            exitTime = System.currentTimeMillis()
            toast("再按一次返回键退出应用")
        }
    }

    private fun unregisterEventBus() {
        if (eventBusRegistered) {
            EventBus.getDefault().unregister(this)
            eventBusRegistered = false
        }
    }

    private var eventBusRegistered = true

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun refresh(event: RefreshEvent) {
        when (event.type) {
            RefreshEvent.TYPE_PUSH_URL -> {
                if (ApiConfig.get().getSource("push_agent") != null) {
                    val newIntent = Intent(this, DetailActivity::class.java)
                    newIntent.putExtra("id", event.obj as String)
                    newIntent.putExtra("sourceKey", "push_agent")
                    newIntent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    startActivity(newIntent)
                }
            }

            RefreshEvent.TYPE_HOME_SOURCE_CHANGE -> refreshHome(false)
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_MENU) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                menuKeyDownTime = System.currentTimeMillis()
            } else if (event.action == KeyEvent.ACTION_UP) {
                val pressDuration = System.currentTimeMillis() - menuKeyDownTime
                if (pressDuration >= 2000) {
                    jumpActivity(SettingActivity::class.java)
                } else {
                    showSiteSwitch()
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onBackPressed() {
        if (homeSortLoading) {
            cancelHomeSortLoading()
            return
        }
        if (HawkConfig.hotVodDelete) {
            HawkConfig.hotVodDelete = false
            hotDeleteMode = false
            return
        }
        val tab = tabs.getOrNull(selectedTab)
        if (tab != null && !tab.isUser && backFromFolder(tab)) {
            return
        }
        if (selectedTab != 0) {
            selectTab(0)
            return
        }
        doExit()
    }

    override fun onDestroy() {
        dismissHomeDialogs()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
        unregisterEventBus()
        if (isFinishing) {
            ControlManager.get().stopServer()
        }
    }

    /** 首页背景和列表延伸到系统导航栏下方，呈现真正的透明导航栏 */
    override fun extendBehindNavigationBar(): Boolean = true

    @Composable
    override fun Content() {
        val blink = LocalBlinkTheme.current
        val hasApi = Hawk.get(HawkConfig.API_URL, "").isNotEmpty()
        // 推荐页（tab 0 且为推荐/历史页）有数据就显示轮播，不再受「首页布局」限制
        val showBanner = selectedTab == 0 && tabs.getOrNull(0)?.isUser == true && hotVideos.isNotEmpty()
        var heroSeed by remember { mutableStateOf<Color?>(null) }
        LaunchedEffect(showBanner) { if (!showBanner) heroSeed = null }
        val pageBg by animateColorAsState(
            targetValue = heroSeed?.let { PosterPalette.pageTint(it, BlinkColors.Background) }
                ?: BlinkColors.Background,
            animationSpec = tween(420),
            label = "home-tint"
        )
        val feedHeader: (@Composable () -> Unit)? = if (showBanner) {
            {
                Column {
                    HomeBannerCarousel(
                        videos = hotVideos.take(5),
                        onOpen = { onHotClick(it) },
                        pageBg = pageBg,
                        onAmbientChange = { heroSeed = it }
                    )
                    if (tabs.isNotEmpty()) {
                        HomeTabRow(
                            titles = tabs.map { it.title },
                            filterCounts = tabs.map { it.grid?.filterCount ?: 0 },
                            selected = selectedTab,
                            onSelect = { selectTab(it) }
                        )
                    }
                }
            }
        } else null
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (showBanner) pageBg else Color.Transparent)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (showBanner) Modifier else Modifier.statusBarsPadding())
            ) {
                if (!showBanner) {
                    HomeTopBar(
                        name = sourceName,
                        onNameClick = { showSiteSwitch() },
                        onNameLongClick = { refreshHomeSort() },
                        onSearch = { jumpActivity(SearchActivity::class.java) }
                    )
                    if (tabs.isNotEmpty()) {
                        HomeTabRow(
                            titles = tabs.map { it.title },
                            filterCounts = tabs.map { it.grid?.filterCount ?: 0 },
                            selected = selectedTab,
                            onSelect = { selectTab(it) }
                        )
                    }
                }
                // 悬浮导航占位：列表滚动到底时能露出最后一行
                val dockInset: Dp = BlinkComponent.DockHeight + BlinkDimens.Space24
                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    val tab = tabs.getOrNull(selectedTab)
                    when {
                        loadingHome && tabs.isEmpty() && loadError == null ->
                            HomeSkeleton(columns = blink.spanCount)

                        !hasApi && tabs.isEmpty() -> AddSiteGuideCard(
                            onConfig = { jumpActivity(ConfigManagerActivity::class.java) },
                            onImport = { jumpActivity(ConfigManagerActivity::class.java) },
                            modifier = Modifier.padding(BlinkDimens.PageHorizontal)
                        )

                        loadError != null -> EmptyState(
                            title = "加载失败",
                            description = loadError.orEmpty(),
                            actionText = "重试",
                            onAction = { initData() }
                        )

                        tab == null -> EmptyState(
                            title = "暂无分类",
                            description = "切换站点后重试",
                            actionText = "刷新",
                            onAction = { refreshHomeSort() }
                        )

                        tab.isUser -> HomeUserContent(
                            label = hotLabel,
                            videos = hotVideos,
                            deleteMode = hotDeleteMode,
                            gridStyle = blink.homeLayout != 2,
                            onItemClick = { onHotClick(it) },
                            onItemLongClick = { onHotLongClick(it) },
                            header = feedHeader,
                            bottomInset = dockInset
                        )

                        tab.grid != null -> HomeGridContent(
                            state = tab.grid!!,
                            onRefresh = { loadGrid(tab, true) },
                            onLoadMore = { loadGrid(tab, false) },
                            onFilterToggle = { key, value -> onFilterToggle(tab.grid!!, key, value) },
                            onItemClick = { onVideoClick(tab, it) },
                            onItemLongClick = { onVideoLongClick(it) },
                            header = feedHeader,
                            bottomInset = dockInset
                        )
                    }
                }
            }
            HomeBottomNav(
                actions = userActions(),
                onAction = { onUserAction(it) },
                selectedKey = MainNav.KEY_HOME,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
            if (showBanner) {
                HomeTopBar(
                    name = sourceName,
                    onNameClick = { showSiteSwitch() },
                    onNameLongClick = { refreshHomeSort() },
                    onSearch = { jumpActivity(SearchActivity::class.java) },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                )
            }
        }
        if (sheetActions.isNotEmpty()) {
            BlinkActionSheet(
                title = sheetTitle,
                actions = sheetActions,
                onDismiss = { sheetActions = emptyList() }
            )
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

    @Composable
    private fun LoadingTip(text: String) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp))
                Text(
                    text = text,
                    color = BlinkColors.TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
        }
    }
}
