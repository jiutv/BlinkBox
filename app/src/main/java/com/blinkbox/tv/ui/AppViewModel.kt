package com.blinkbox.tv.ui

import android.net.Uri
import android.util.LruCache
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.blinkbox.tv.data.AppRepository
import com.blinkbox.tv.data.BackupRepository
import com.blinkbox.tv.data.ConfigHeaders
import com.blinkbox.tv.data.ConfigRepository
import com.blinkbox.tv.data.Diagnostics
import com.blinkbox.tv.data.EpisodeMatcher
import com.blinkbox.tv.data.UserAgents
import com.blinkbox.tv.data.DohResolver
import com.blinkbox.tv.data.LiveRepository
import com.blinkbox.tv.data.PlaybackResolver
import com.blinkbox.tv.data.SearchRepository
import com.blinkbox.tv.data.SpiderRepository
import com.blinkbox.tv.data.SiteHealthStore
import com.blinkbox.tv.data.TvBoxApi
import com.blinkbox.tv.model.AppSettings
import com.blinkbox.tv.model.CategoryPage
import com.blinkbox.tv.model.ConfigSource
import com.blinkbox.tv.model.Episode
import com.blinkbox.tv.model.EpgProgram
import com.blinkbox.tv.model.Favorite
import com.blinkbox.tv.model.HistoryEntry
import com.blinkbox.tv.model.HomeFeed
import com.blinkbox.tv.model.LiveChannel
import com.blinkbox.tv.model.LiveGroup
import com.blinkbox.tv.model.MediaDetail
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.model.PlaybackSource
import com.blinkbox.tv.model.SiteConfig
import com.blinkbox.tv.model.TvBoxConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

data class ResumeTarget(
    val item: MediaItem,
    val episodes: List<Episode>,
    val index: Int,
    val positionMs: Long,
    val token: Long,
)

/** 线路全部失败后，自动换到其他站点的同名片源。 */
data class AutoSwitchTarget(
    val item: MediaItem,
    val episodeName: String?,
    val episodeIndex: Int,
    val positionMs: Long,
    val token: Long,
)

private data class UserData(
    val settings: AppSettings,
    val favorites: List<Favorite>,
    val history: List<HistoryEntry>,
    val liveFavorites: Set<String>,
)

private const val CANDIDATE_CACHE_TTL_MS = 5 * 60_000L
private const val CANDIDATE_CACHE_LIMIT = 24
private const val AUTO_SWITCH_DETAIL_TIMEOUT_MS = 6_000L
private const val AUTO_SWITCH_MAX_CANDIDATES = 4
private const val AUTO_SWITCH_OVERALL_TIMEOUT_MS = 20_000L

data class UiState(
    val settings: AppSettings = AppSettings(),
    val config: TvBoxConfig = TvBoxConfig(),
    val sites: List<SiteConfig> = emptyList(),
    val currentSiteKey: String = "",
    val home: HomeFeed = HomeFeed(siteKey = "", siteName = ""),
    val homeLoading: Boolean = false,
    val homeError: String? = null,
    val configLoading: Boolean = false,
    val configMessage: String? = null,
    val lastGoodAt: Long = 0L,
    val hasRollback: Boolean = false,
    val detail: MediaDetail? = null,
    val detailLoading: Boolean = false,
    val detailError: String? = null,
    val detailToken: Long = 0L,
    val sourceCandidates: List<MediaItem> = emptyList(),
    val sourceSearching: Boolean = false,
    val liveGroups: List<LiveGroup> = emptyList(),
    val livePrograms: Map<String, List<EpgProgram>> = emptyMap(),
    val liveFavorites: Set<String> = emptySet(),
    val liveLoading: Boolean = false,
    val liveLoaded: Boolean = false,
    val liveError: String? = null,
    val favorites: List<Favorite> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val resume: ResumeTarget? = null,
    val autoSwitch: AutoSwitchTarget? = null,
    val autoSourceExhausted: Boolean = false,
    /** 自动换源回滚到原片源后暂停，等用户手动重试或换源再恢复。 */
    val autoFailoverPaused: Boolean = false,
    val message: String? = null,
) {
    val currentSite: SiteConfig?
        get() = sites.firstOrNull { it.key == currentSiteKey } ?: sites.firstOrNull()

    companion object {
        val EMPTY_FEED = HomeFeed(siteKey = "", siteName = "")
    }
}

class AppViewModel(
    private val repository: AppRepository,
    private val api: TvBoxApi,
    private val searchRepository: SearchRepository,
    private val configRepository: ConfigRepository,
    private val health: SiteHealthStore,
    private val liveRepository: LiveRepository,
    private val playbackResolver: PlaybackResolver,
    private val backupRepository: BackupRepository,
    private val spiderRepository: SpiderRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()
    val diagnostics: StateFlow<List<String>> = Diagnostics.lines
    private var homeJob: Job? = null
    private val homeCache = mutableMapOf<String, HomeFeed>()
    private val detailCache = object : LruCache<String, MediaDetail>(12) {
        override fun sizeOf(key: String, value: MediaDetail): Int = 1
    }
    private var detailJob: Job? = null
    // 自动换源：按 siteKey|id 记录已尝试过的候选，避免在多个源之间来回跳
    private val autoSourceTried = mutableSetOf<String>()
    private var autoSwitchJob: Job? = null
    // 详情加载成功后在后台预取的跨站候选，失败时直接取用，避免现场等搜索
    private val candidateCache = mutableMapOf<String, Pair<Long, List<MediaItem>>>()
    private var candidatePrefetchJob: Job? = null
    private var candidatePrefetchKey = ""

    private val recordedPlay = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            combine(
                repository.settings,
                repository.favorites,
                repository.history,
                repository.liveFavorites,
            ) { settings, favorites, history, liveFavorites ->
                UserData(settings, favorites, history, liveFavorites)
            }.collect { data ->
                DohResolver.setEnabled(data.settings.dohEnabled)
                _ui.update {
                    it.copy(
                        settings = data.settings,
                        favorites = data.favorites,
                        history = data.history,
                        liveFavorites = data.liveFavorites,
                    )
                }
            }
        }
            viewModelScope.launch {
            val settings = repository.currentSettings()
            DohResolver.setEnabled(settings.dohEnabled)
            val status = configRepository.status()
            val stored = if (settings.sources.any { it.enabled && it.url.isNotBlank() } || settings.configUrl.isNotBlank()) configRepository.stored() else null
            val config = stored ?: TvBoxConfig()
            val sites = config.playableSites()
            _ui.update {
                it.copy(
                    settings = settings,
                    config = config,
                    sites = sites,
                    currentSiteKey = sites.firstOrNull()?.key.orEmpty(),
                    lastGoodAt = status.fetchedAt,
                    hasRollback = status.hasRollback,
                )
            }
            when {
                settings.sources.any { it.enabled && it.url.isNotBlank() } ->
                    loadSources(settings.sources, settings.configLine.takeIf { it.isNotBlank() })
                settings.configUrl.isNotBlank() -> loadConfig(settings.configUrl, settings.configLine)
                else -> refreshHome()
            }
        }
    }

    fun selectSite(key: String) {
        val state = _ui.value
        if (state.sites.none { it.key == key }) return
        // 切换站点时不要继续展示上一个站点的内容：有缓存用缓存，没有就先清空
        _ui.update {
            it.copy(
                currentSiteKey = key,
                home = homeCache[key] ?: UiState.EMPTY_FEED,
            )
        }
        refreshHome()
    }

    fun loadConfig(url: String?, preferredLine: String? = null) {
        val target = url?.trim().orEmpty()
        if (target.isBlank()) {
            viewModelScope.launch {
                _ui.update {
                    it.copy(
                        config = TvBoxConfig(),
                        sites = emptyList(),
                        currentSiteKey = "",
                        home = UiState.EMPTY_FEED,
                        homeError = "还没有配置接口",
                        liveGroups = emptyList(),
                        liveLoaded = false,
                        configLoading = false,
                        configMessage = "请填写 TVBox 配置地址后再使用",
                    )
                }
            }
            return
        }

        viewModelScope.launch {
            _ui.update { it.copy(configLoading = true, configMessage = "正在加载配置…") }
            when (val result = configRepository.load(target, preferredLine)) {
                is ConfigRepository.LoadResult.Success -> {
                    val sites = result.config.playableSites()
                    val status = configRepository.status()
                    val warning = result.config.warnings.take(2).joinToString("；")
                    val base = if (result.fromCache) {
                        "配置未变化，已使用本地缓存"
                    } else {
                        "配置加载成功 · ${sites.size} 个可用站点"
                    }
                    _ui.update {
                        it.copy(
                            config = result.config,
                            sites = sites,
                            currentSiteKey = sites.firstOrNull()?.key.orEmpty(),
                            configLoading = false,
                            configMessage = if (warning.isBlank()) base else "$base · $warning",
                            lastGoodAt = status.fetchedAt,
                            hasRollback = status.hasRollback,
                            liveLoaded = false,
                        )
                    }
                    refreshHome()
                    refreshLive(force = true)
                }

                is ConfigRepository.LoadResult.Failure -> {
                    val status = configRepository.status()
                    _ui.update {
                        it.copy(
                            configLoading = false,
                            configMessage = result.message + if (result.keptLastGood) "，已保留上一份配置" else "",
                            lastGoodAt = status.fetchedAt,
                            hasRollback = status.hasRollback,
                        )
                    }
                    // 断网冷启动：配置拉取失败时仍尝试用本地缓存的站点加载首页，
                    // 失败会给出可见的“重试”入口，而不是停在空白首页
                    refreshHome()
                }
            }
        }
    }

    /** 多源加载：从用户配置的 sources 列表加载并合并。 */
    fun loadSources(sources: List<ConfigSource>, preferredLine: String? = null) {
        // 连续开关源时只保留最后一次加载，避免旧结果后到覆盖新结果
        sourcesJob?.cancel()
        sourcesJob = viewModelScope.launch {
            _ui.update { it.copy(configLoading = true, configMessage = "正在加载 ${sources.count { it.enabled }} 个源…") }
            when (val result = configRepository.loadSources(sources, preferredLine)) {
                is ConfigRepository.LoadResult.Success -> {
                    val sites = result.config.playableSites()
                    val status = configRepository.status()
                    val warning = result.config.warnings.take(2).joinToString("；")
                    val liveCount = result.config.lives.size
                    val summary = buildString {
                        append("加载成功")
                        if (sites.isNotEmpty()) append(" · ${sites.size} 个站点")
                        if (liveCount > 0) append(" · $liveCount 个直播分组")
                        if (sites.isEmpty() && liveCount == 0) append(" · 没有可用内容")
                    }
                    _ui.update {
                        it.copy(
                            config = result.config,
                            sites = sites,
                            currentSiteKey = sites.firstOrNull()?.key.orEmpty(),
                            configLoading = false,
                            configMessage = summary + (if (warning.isBlank()) "" else " · $warning"),
                            lastGoodAt = status.fetchedAt,
                            hasRollback = status.hasRollback,
                            liveLoaded = false,
                        )
                    }
                    refreshHome()
                    refreshLive(force = true)
                }
                is ConfigRepository.LoadResult.Failure -> {
                    val status = configRepository.status()
                    _ui.update {
                        it.copy(
                            configLoading = false,
                            configMessage = result.message + if (result.keptLastGood) "，已保留上一份配置" else "",
                            lastGoodAt = status.fetchedAt,
                            hasRollback = status.hasRollback,
                        )
                    }
                    refreshHome()
                }
            }
        }
    }

    /** 保存多源列表并立即按新列表重新加载（首页 / 直播一起刷新）。 */
    fun updateConfigSources(sources: List<ConfigSource>) {
        viewModelScope.launch {
            repository.updateConfigSources(sources)
            _ui.update { it.copy(settings = it.settings.copy(sources = sources)) }
            // 必须用刚保存的列表加载，不能读 UI 里尚未更新的旧 settings
            loadSources(sources, _ui.value.settings.configLine.takeIf { it.isNotBlank() })
        }
    }

    /** 失败后按当前已保存的源重试。 */
    fun reloadSources() {
        loadSources(_ui.value.settings.sources)
    }

    fun rollbackConfig() {
        viewModelScope.launch {
            val config = configRepository.rollback()
            if (config == null) {
                _ui.update { it.copy(message = "没有可回滚的配置") }
                return@launch
            }
            val sites = config.playableSites()
            val status = configRepository.status()
            _ui.update {
                it.copy(
                    config = config,
                    sites = sites,
                    currentSiteKey = sites.firstOrNull()?.key.orEmpty(),
                    hasRollback = status.hasRollback,
                    liveLoaded = false,
                    message = "已回滚到上一份配置",
                    configMessage = "已回滚到上一份配置",
                )
            }
            refreshHome()
            refreshLive(force = true)
        }
    }

    /** 导出源列表到用户选择的文件。 */
    fun exportSources(uri: android.net.Uri) {
        viewModelScope.launch {
            val result = runCatching { repository.exportSources(uri) }
            _ui.update {
                it.copy(
                    message = result.fold(
                        onSuccess = { count -> "已导出 $count 个源" },
                        onFailure = { error -> "导出失败：${friendly(error)}" },
                    ),
                )
            }
        }
    }

    /** 从文件导入源列表，按 URL 去重后追加并立即重新加载。 */
    fun importSources(uri: android.net.Uri) {
        viewModelScope.launch {
            val result = runCatching { repository.importSources(uri) }
            result.onSuccess { sources ->
                _ui.update {
                    it.copy(
                        settings = it.settings.copy(sources = sources),
                        message = "已导入 ${sources.size} 个源",
                    )
                }
                loadSources(sources, _ui.value.settings.configLine.takeIf { it.isNotBlank() })
            }.onFailure { error ->
                _ui.update { it.copy(message = "导入失败：${friendly(error)}") }
            }
        }
    }

    fun refreshHome() {
        val state = _ui.value
        val sites = state.sites
        if (sites.isEmpty()) {
            _ui.update {
                it.copy(
                    home = UiState.EMPTY_FEED,
                    homeLoading = false,
                    homeError = "还没有可用站点，请先在设置中配置接口",
                )
            }
            return
        }
        val preferred = state.currentSite
        homeJob?.cancel()
        homeJob = viewModelScope.launch {
            // 切回看过的站点先秒开旧内容，再后台刷新
            preferred?.let { homeCache[it.key] }?.let { cached ->
                _ui.update { it.copy(home = cached, homeError = null) }
            }
            _ui.update { it.copy(homeLoading = true, homeError = null) }
            val healthMap = runCatching { health.snapshot() }.getOrDefault(emptyMap())
            val now = System.currentTimeMillis()
            val cooling = healthMap.filterValues { it.isCoolingDown(now) }.keys
            val ranked = sites.sortedByDescending { healthMap[it.key]?.score ?: 0.0 }
            val ready = ranked.filterNot { it.key in cooling }
            val ordered = (listOfNotNull(preferred?.takeIf { it.key !in cooling }) + ready + ranked)
                .distinctBy { it.key }
                .take(6)
            var lastError: Throwable? = null
            for (site in ordered) {
                val started = System.currentTimeMillis()
                val result = withTimeoutOrNull(10_000L) {
                    if (site.isSpider) spiderRepository.home(site) else api.home(site)
                }
                if (result == null) {
                    lastError = SocketTimeoutException("首页请求超时")
                    runCatching { health.recordHome(site.key, false, 10_000L) }
                    continue
                }
                if (result.isSuccess) {
                    val feed = result.getOrThrow()
                    homeCache[site.key] = feed
                    if (homeCache.size > 8) {
                        homeCache.keys.firstOrNull()?.let(homeCache::remove)
                    }
                    runCatching { health.recordHome(site.key, true, System.currentTimeMillis() - started) }
                    val switched = preferred != null && site.key != preferred.key
                    _ui.update {
                        it.copy(
                            home = feed,
                            homeLoading = false,
                            homeError = null,
                            currentSiteKey = site.key,
                            message = if (switched) {
                                "当前片源不可用，已切换到「${site.name}」"
                            } else {
                                it.message
                            },
                        )
                    }
                    return@launch
                }
                lastError = result.exceptionOrNull()
                runCatching { health.recordHome(site.key, false, System.currentTimeMillis() - started) }
            }
            _ui.update {
                it.copy(
                    homeLoading = false,
                    homeError = "${friendly(lastError)}，可在顶部切换片源",
                )
            }
        }
    }

    private var liveJob: Job? = null
    private var sourcesJob: Job? = null

    fun refreshLive(force: Boolean = false) {
        val state = _ui.value
        if (state.liveLoading) {
            if (!force) return
            // 配置切换后必须用新配置重刷：取消上一轮，避免 liveLoading 挡住新配置
            liveJob?.cancel()
        }
        if (!force && state.liveLoaded) return
        val groups = state.config.lives
        if (groups.isEmpty()) {
            _ui.update {
                it.copy(liveGroups = emptyList(), liveLoading = false, liveLoaded = true, liveError = null)
            }
            return
        }
        liveJob = viewModelScope.launch {
            _ui.update { it.copy(liveLoading = true, liveError = null) }
            liveRepository.load(groups)
                .onSuccess { bundle ->
                    _ui.update {
                        it.copy(
                            liveGroups = bundle.groups,
                            liveLoading = false,
                            liveLoaded = true,
                            liveError = if (bundle.groups.isEmpty()) "直播源没有解析到频道" else null,
                        )
                    }
                    // 节目单不阻塞频道列表：后台按频道拉取后再刷新
                    launch {
                        val programs = liveRepository.loadEpg(bundle.groups)
                        if (programs.isNotEmpty()) {
                            _ui.update { it.copy(livePrograms = programs) }
                        }
                    }
                }
                .onFailure { error ->
                    _ui.update {
                        it.copy(
                            liveLoading = false,
                            liveLoaded = true,
                            liveError = error.message ?: "直播源加载失败",
                        )
                    }
                }
        }
    }

    fun openDetail(item: MediaItem) {
        val site = currentSiteFor(item)
        if (site == null) {
            _ui.update {
                it.copy(
                    detail = null,
                    detailLoading = false,
                    detailError = "该内容所属站点已不存在，请重新搜索",
                    sourceCandidates = emptyList(),
                )
            }
            return
        }
        // 点击就进历史：先写一条记录，不必等看满 30 秒
        if (item.siteKey != LiveSourceKey && item.siteKey != WebSandboxSiteKey) {
            viewModelScope.launch { runCatching { repository.ensureHistory(item) } }
        }
        // 同一影片第二次点击直接命中缓存，不再等网络
        val cacheKey = "${site.key}:${item.id}"
        detailJob?.cancel()
        detailCache.get(cacheKey)?.let { cached ->
            _ui.update {
                it.copy(
                    detail = cached,
                    detailLoading = false,
                    detailError = null,
                    sourceCandidates = emptyList(),
                    sourceSearching = false,
                    detailToken = it.detailToken + 1,
                )
            }
            prefetchCandidates(cached.item)
            return
        }
        // 同步清掉上一个片源的详情/错误，避免换源后的播放页把旧错误当成当前片源失败
        _ui.update {
            it.copy(
                detailLoading = true,
                detail = null,
                detailError = null,
                sourceCandidates = emptyList(),
                sourceSearching = false,
            )
        }
        detailJob = viewModelScope.launch {
            val started = System.currentTimeMillis()
            // msearch: 是 TVBox 的「跨站搜索」约定：该源没有详情页（如豆瓣），由调用方跳转搜索页
            if (item.id.startsWith("msearch:", ignoreCase = true)) {
                _ui.update {
                    it.copy(
                        detailLoading = false,
                        message = "「${item.name}」请在搜索结果中选择片源",
                    )
                }
                return@launch
            }
            detailFor(site, item.id)
                .onSuccess { detail ->
                    detailCache.put(cacheKey, detail)
                    _ui.update {
                        it.copy(
                            detail = detail,
                            detailLoading = false,
                            detailToken = it.detailToken + 1,
                        )
                    }
                    runCatching { health.recordDetail(site.key, true, System.currentTimeMillis() - started) }
                    prefetchCandidates(detail.item)
                }
                .onFailure { error ->
                    _ui.update {
                        it.copy(
                            detailLoading = false,
                            detailError = friendly(error),
                            message = "打开失败：${friendly(error)}",
                        )
                    }
                    runCatching { health.recordDetail(site.key, false, System.currentTimeMillis() - started) }
                }
        }
    }

    fun switchDetail(item: MediaItem) {
        val site = currentSiteFor(item)
        if (site == null) {
            _ui.update { it.copy(message = "该内容所属站点已不存在") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(detailLoading = true, detailError = null) }
            val started = System.currentTimeMillis()
            detailFor(site, item.id)
                .onSuccess { detail ->
                    _ui.update {
                        it.copy(
                            detail = detail,
                            detailLoading = false,
                            sourceCandidates = it.sourceCandidates.filterNot { candidate ->
                                candidate.siteKey == item.siteKey && candidate.id == item.id
                            },
                        )
                    }
                    runCatching { health.recordDetail(site.key, true, System.currentTimeMillis() - started) }
                }
                .onFailure { error ->
                    _ui.update {
                        it.copy(
                            detailLoading = false,
                            message = "换源失败：${friendly(error)}",
                        )
                    }
                    runCatching { health.recordDetail(site.key, false, System.currentTimeMillis() - started) }
                }
        }
    }

    private suspend fun detailFor(site: SiteConfig, id: String): Result<MediaDetail> =
        if (site.isSpider) spiderRepository.detail(site, id) else api.detail(site, id)

    fun findSources() {
        val detail = _ui.value.detail ?: return
        if (_ui.value.sourceSearching) return
        val cached = cachedCandidates(detail.item.name)
        if (cached != null) {
            _ui.update {
                it.copy(
                    sourceSearching = false,
                    sourceCandidates = cached.filter { candidate ->
                        candidate.siteKey != detail.item.siteKey
                    },
                )
            }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(sourceSearching = true, sourceCandidates = emptyList()) }
            val candidates = candidatesFor(detail.item.name, detail.item.siteKey)
            _ui.update { it.copy(sourceSearching = false, sourceCandidates = candidates) }
        }
    }

    /**
     * 当前源的所有线路都失败后，跨站找同名片源自动接续。
     * 优先用预取缓存，候选先校验详情再切换，找不到时置 [UiState.autoSourceExhausted] 交给播放页兜底。
     */
    fun autoSwitchSource(
        current: MediaItem,
        episodeName: String?,
        episodeIndex: Int,
        positionMs: Long,
    ) {
        if (current.siteKey == LiveSourceKey || current.siteKey == WebSandboxSiteKey) return
        if (autoSwitchJob?.isActive == true) return
        autoSourceTried += candidateKey(current)
        _ui.update { it.copy(autoSourceExhausted = false) }
        autoSwitchJob = viewModelScope.launch {
            val candidates = candidatesFor(current.name, current.siteKey)
            val target = findPlayableCandidate(candidates, episodeName)
            if (target != null) {
                _ui.update {
                    it.copy(
                        autoSwitch = AutoSwitchTarget(
                            item = target,
                            episodeName = episodeName,
                            episodeIndex = episodeIndex,
                            positionMs = positionMs.coerceAtLeast(0L),
                            token = System.currentTimeMillis(),
                        ),
                    )
                }
            } else {
                _ui.update { it.copy(autoSourceExhausted = true) }
            }
        }
    }

    /** 逐个校验候选：能拿到详情且有可播放剧集才切，避免切过去再闪一次错误。 */
    private suspend fun findPlayableCandidate(
        candidates: List<MediaItem>,
        episodeName: String?,
    ): MediaItem? {
        val deadline = System.currentTimeMillis() + AUTO_SWITCH_OVERALL_TIMEOUT_MS
        var checked = 0
        var fallback: MediaItem? = null
        for (candidate in candidates) {
            if (checked >= AUTO_SWITCH_MAX_CANDIDATES || System.currentTimeMillis() > deadline) break
            if (candidate.id.startsWith("msearch:", ignoreCase = true)) continue
            if (candidateKey(candidate) in autoSourceTried) continue
            val site = _ui.value.sites.firstOrNull { it.key == candidate.siteKey } ?: continue
            autoSourceTried += candidateKey(candidate)
            checked += 1
            val detail = withTimeoutOrNull(AUTO_SWITCH_DETAIL_TIMEOUT_MS) {
                detailFor(site, candidate.id)
            }?.getOrNull() ?: continue
            if (detail.episodes.isEmpty()) continue
            detailCache.put("${site.key}:${candidate.id}", detail)
            val matched = if (episodeName.isNullOrBlank() || detail.episodes.size <= 1) {
                0
            } else {
                EpisodeMatcher.findSameEpisodeIndex(episodeName, detail.episodes.map { it.name })
            }
            // 优先选能定位到同一集的源；命名对不上的留作兜底，避免全部跳过
            if (matched >= 0) return candidate
            if (fallback == null) fallback = candidate
        }
        return fallback
    }

    private suspend fun candidatesFor(title: String, excludeKey: String): List<MediaItem> {
        val key = candidateCacheKey(title)
        if (candidatePrefetchJob?.isActive == true && candidatePrefetchKey == key) {
            withTimeoutOrNull(3_000L) { candidatePrefetchJob?.join() }
        }
        cachedCandidates(title)?.let { cached ->
            return cached.filter { it.siteKey != excludeKey }
        }
        val sites = switchableSites()
        if (sites.isEmpty()) return emptyList()
        val list = runCatching {
            searchRepository.candidates(sites, title, excludeKey = excludeKey)
        }.getOrDefault(emptyList())
        if (list.isNotEmpty()) cacheCandidates(title, list)
        return list.filter { it.siteKey != excludeKey }
    }

    private fun switchableSites(): List<SiteConfig> = _ui.value.sites.filter {
        it.searchable && it.changeable && it.api.isNotBlank() && (it.isWebApi || it.isSpider)
    }

    private fun candidateKey(item: MediaItem): String = "${item.siteKey}|${item.id}"

    private fun candidateCacheKey(title: String): String = title.trim().lowercase()

    private fun cachedCandidates(title: String): List<MediaItem>? {
        val key = candidateCacheKey(title)
        val entry = candidateCache[key] ?: return null
        if (System.currentTimeMillis() - entry.first > CANDIDATE_CACHE_TTL_MS) {
            candidateCache.remove(key)
            return null
        }
        return entry.second
    }

    private fun cacheCandidates(title: String, list: List<MediaItem>): List<MediaItem> {
        val key = candidateCacheKey(title)
        if (candidateCache.size >= CANDIDATE_CACHE_LIMIT) {
            candidateCache.keys.firstOrNull()?.let { candidateCache.remove(it) }
        }
        candidateCache[key] = System.currentTimeMillis() to list
        return list
    }

    /** 详情加载成功后在后台预取跨站候选，等真正失败时不用再等一次搜索。 */
    private fun prefetchCandidates(item: MediaItem) {
        if (item.siteKey == LiveSourceKey || item.siteKey == WebSandboxSiteKey) return
        if (!_ui.value.settings.autoSwitchSource) return
        val title = item.name.trim()
        if (title.isBlank()) return
        cachedCandidates(title)?.let { cached ->
            publishCandidateChips(item, cached)
            return
        }
        val key = candidateCacheKey(title)
        if (candidatePrefetchJob?.isActive == true && candidatePrefetchKey == key) return
        candidatePrefetchKey = key
        candidatePrefetchJob?.cancel()
        candidatePrefetchJob = viewModelScope.launch {
            val sites = switchableSites()
            if (sites.isEmpty()) return@launch
            val list = runCatching {
                searchRepository.candidates(sites, title, excludeKey = "")
            }.getOrDefault(emptyList())
            if (list.isEmpty()) return@launch
            cacheCandidates(title, list)
            publishCandidateChips(item, list)
        }
    }

    private fun publishCandidateChips(item: MediaItem, candidates: List<MediaItem>) {
        val state = _ui.value
        if (state.detail?.item?.siteKey != item.siteKey || state.detail?.item?.id != item.id) return
        if (state.sourceSearching || state.sourceCandidates.isNotEmpty()) return
        _ui.update {
            it.copy(
                sourceCandidates = candidates.filter { candidate ->
                    candidate.siteKey != item.siteKey
                },
            )
        }
    }

    fun consumeAutoSwitch() {
        _ui.update { it.copy(autoSwitch = null) }
    }

    /** 手动选源/重试时清空自动换源的尝试记录。 */
    fun resetAutoFailover() {
        autoSwitchJob?.cancel()
        autoSwitchJob = null
        autoSourceTried.clear()
        _ui.update {
            it.copy(
                autoSwitch = null,
                autoSourceExhausted = false,
                autoFailoverPaused = false,
            )
        }
    }

    /** 候选全部失败、回滚到原片源后暂停自动换源，等用户手动操作再恢复。 */
    fun pauseAutoFailover() {
        autoSwitchJob?.cancel()
        autoSwitchJob = null
        _ui.update {
            it.copy(
                autoSwitch = null,
                autoSourceExhausted = false,
                autoFailoverPaused = true,
            )
        }
    }

    fun resumeHistory(entry: HistoryEntry) {
        val item = entry.toMediaItem()
        val site = currentSiteFor(item)
        if (site == null) {
            _ui.update { it.copy(message = "该记录所属站点已不存在") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(message = "正在恢复播放…") }
            val started = System.currentTimeMillis()
            detailFor(site, item.id)
                .onSuccess { detail ->
                    if (detail.episodes.isEmpty()) {
                        _ui.update { it.copy(message = "该内容暂时没有可播放线路") }
                        return@onSuccess
                    }
                    val matched = detail.episodes.indexOfFirst { episode -> episode.name == entry.episodeName }
                    val saved = entry.episodePositions[entry.episodeName]
                    val savedPosition = saved?.positionMs ?: entry.positionMs
                    val savedDuration = saved?.durationMs ?: entry.durationMs
                    val finished = savedDuration > 0L && savedPosition >= savedDuration * 0.95
                    // 当前集看完且还有下一集时，直接从下一集开始；集名对不上则从头播
                    val index = when {
                        matched < 0 -> 0
                        finished && matched < detail.episodes.lastIndex -> matched + 1
                        else -> matched
                    }
                    val positionMs = if (matched >= 0 && !finished) savedPosition.coerceAtLeast(0L) else 0L
                    _ui.update {
                        it.copy(
                            detail = detail,
                            sourceCandidates = emptyList(),
                            message = null,
                            resume = ResumeTarget(
                                item = detail.item,
                                episodes = detail.episodes,
                                index = index,
                                positionMs = positionMs,
                                token = System.currentTimeMillis(),
                            ),
                        )
                    }
                    runCatching { health.recordDetail(site.key, true, System.currentTimeMillis() - started) }
                }
                .onFailure { error ->
                    _ui.update { it.copy(message = "继续播放失败：${friendly(error)}") }
                    runCatching { health.recordDetail(site.key, false, System.currentTimeMillis() - started) }
                }
        }
    }

    fun consumeResume() {
        _ui.update { it.copy(resume = null) }
    }

    suspend fun loadCategoryPage(
        typeId: String,
        page: Int,
        extend: Map<String, String> = emptyMap(),
    ): Result<CategoryPage> {
        val site = _ui.value.currentSite
            ?: return Result.failure(IllegalStateException("还没有可用站点"))
        val result = if (site.isSpider) {
            spiderRepository.category(site, typeId, page, extend).map { CategoryPage(it) }
        } else {
            api.category(site, typeId, page, extend)
        }
        return result.fold(
            onSuccess = { Result.success(it) },
            onFailure = { Result.failure(IllegalStateException(friendly(it))) },
        )
    }

    suspend fun resolvePlayback(siteKey: String, episode: Episode): Result<PlaybackSource> {
        if (siteKey == LiveSourceKey) {
            val group = _ui.value.liveGroups.firstOrNull { item ->
                item.channels.any { it.url == episode.url || episode.url in it.urls }
            }
            val channel = group?.channels?.firstOrNull {
                it.url == episode.url || episode.url in it.urls
            }
            val headers = LinkedHashMap<String, String>()
            group?.ua?.takeIf { it.isNotBlank() }?.let { headers["User-Agent"] = it }
            headers.putAll(group?.headers.orEmpty())
            channel?.ua?.takeIf { it.isNotBlank() }?.let { headers["User-Agent"] = it }
            headers.putAll(channel?.headers.orEmpty())
            return Result.success(
                PlaybackSource(episode.url, UserAgents.resolveHeaders(ConfigHeaders.merged(headers))),
            )
        }
        if (siteKey == WebSandboxSiteKey) {
            return Result.success(PlaybackSource(episode.url))
        }
        val site = _ui.value.sites.firstOrNull { it.key == siteKey }
        return playbackResolver.resolve(
            episode, site, _ui.value.config.parses,
            flags = _ui.value.config.flags,
            filterAds = _ui.value.settings.filterAds,
        )
    }

    fun toggleFavorite(item: MediaItem) {
        viewModelScope.launch {
            val added = repository.toggleFavorite(item)
            _ui.update { it.copy(message = if (added) "已加入收藏" else "已取消收藏") }
        }
    }

    fun toggleLiveFavorite(channel: LiveChannel) {
        val key = channel.tvgId ?: channel.tvgName ?: channel.name
        viewModelScope.launch {
            val added = repository.toggleLiveFavorite(key)
            _ui.update {
                it.copy(message = if (added) "已收藏 ${channel.name}" else "已取消收藏 ${channel.name}")
            }
        }
    }

    fun saveConfigUrl(url: String) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(configUrl = url.trim(), configLine = "") }
            loadConfig(url)
        }
    }

    /** 切换配置仓库中的线路，配置地址保持不变。 */
    fun selectConfigLine(lineUrl: String) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(configLine = lineUrl) }
            val sources = _ui.value.settings.sources
            _ui.update { it.copy(settings = it.settings.copy(configLine = lineUrl)) }
            if (sources.isNotEmpty()) {
                loadSources(sources, preferredLine = lineUrl)
            } else {
                val target = _ui.value.settings.configUrl
                if (target.isNotBlank()) loadConfig(target, lineUrl)
            }
        }
    }

    fun saveWallpaper(url: String) {
        viewModelScope.launch { repository.updateSettings { it.copy(wallpaper = url.trim()) } }
    }

    fun setAccent(index: Int) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    accentIndex = index,
                    useCustomAccent = false,  // 选预设 → 关闭自定义模式
                )
            }
        }
    }

    // ── 自定义主题色（Level 2/3） ──
    fun setCustomAccentPrimary(hex: String) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    useCustomAccent = true,
                    customPrimaryHex = hex,
                )
            }
        }
    }

    fun setCustomHarmony(harmony: String) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    useCustomAccent = true,
                    customHarmony = harmony,
                )
            }
        }
    }

    fun setGlassStrength(value: Float) {
        viewModelScope.launch { repository.updateSettings { it.copy(glassStrength = value) } }
    }

    fun setAmbientMotion(enabled: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(ambientMotion = enabled) } }
    }

    fun setDohEnabled(enabled: Boolean) {
        DohResolver.setEnabled(enabled)
        viewModelScope.launch { repository.updateSettings { it.copy(dohEnabled = enabled) } }
    }

    fun setFilterAds(enabled: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(filterAds = enabled) } }
    }

    fun setPlayerKernel(kernel: String) {
        viewModelScope.launch { repository.updateSettings { it.copy(playerKernel = kernel) } }
    }

    fun setPlayerTheme(mode: String) {
        viewModelScope.launch { repository.updateSettings { it.copy(playerTheme = mode) } }
    }

    fun setAutoSwitchSource(enabled: Boolean) {
        if (enabled) resetAutoFailover()
        viewModelScope.launch { repository.updateSettings { it.copy(autoSwitchSource = enabled) } }
    }

    /** 配置页自检：依次测试最多 3 个 Spider 站点，避免依赖当前选中的站点。 */
    fun testCurrentSpiderSite() {
        val sites = _ui.value.sites.filter { it.isSpider }.take(3)
        if (sites.isEmpty()) {
            _ui.update { it.copy(message = "当前配置没有 Spider 站点") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(message = "正在自检 ${sites.size} 个 Spider 站点…") }
            val lines = sites.map { site ->
                val result = spiderRepository.home(site)
                val text = if (result.isSuccess) {
                    val feed = result.getOrThrow()
                    "「${site.name}」${feed.sections.size} 栏目 / ${feed.sections.sumOf { it.items.size }} 节目"
                } else {
                    "「${site.name}」失败：${friendly(result.exceptionOrNull())}"
                }
                Diagnostics.log("spider", "自检：$text")
                text
            }
            _ui.update { it.copy(message = "Spider 自检：" + lines.joinToString("；")) }
        }
    }

    fun recordPlayback(item: MediaItem, episodeName: String, positionMs: Long, durationMs: Long) {
        if (item.siteKey == LiveSourceKey || item.siteKey == WebSandboxSiteKey) return
        viewModelScope.launch {
            repository.recordPlayback(item, episodeName, positionMs, durationMs)
            val key = "${item.siteKey}:${item.id}:$episodeName"
            if (durationMs > 0L && recordedPlay.add(key)) {
                runCatching { health.recordPlay(item.siteKey, true) }
            }
        }
    }

    fun recordPlayError(siteKey: String) {
        if (siteKey.isBlank() || siteKey == LiveSourceKey || siteKey == WebSandboxSiteKey) return
        viewModelScope.launch { runCatching { health.recordPlay(siteKey, false) } }
    }

    fun clearHistory() {
        viewModelScope.launch { repository.clearHistory() }
    }

    fun clearFavorites() {
        viewModelScope.launch { repository.clearFavorites() }
    }

    fun removeHistory(siteKey: String, id: String) {
        viewModelScope.launch {
            repository.removeHistory(siteKey, id)
            _ui.update { it.copy(message = "已删除 1 条观看记录") }
        }
    }

    fun removeFavorite(siteKey: String, id: String) {
        viewModelScope.launch {
            repository.removeFavorite(siteKey, id)
            _ui.update { it.copy(message = "已取消收藏") }
        }
    }

    fun removeHistory(entries: List<HistoryEntry>) {
        if (entries.isEmpty()) return
        viewModelScope.launch {
            repository.removeHistory(entries)
            _ui.update { it.copy(message = "已删除 ${entries.size} 条观看记录") }
        }
    }

    fun removeFavorites(items: List<Favorite>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            repository.removeFavorites(items)
            _ui.update { it.copy(message = "已取消 ${items.size} 个收藏") }
        }
    }

    fun consumeMessage() {
        _ui.update { it.copy(message = null) }
    }

    fun notify(text: String) {
        _ui.update { it.copy(message = text) }
    }

    fun clearDiagnostics() {
        Diagnostics.clear()
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            _ui.update { it.copy(message = "正在导出备份…") }
            backupRepository.exportTo(uri)
                .onSuccess { count ->
                    _ui.update { it.copy(message = "备份已导出，共 $count 条收藏/历史") }
                }
                .onFailure { error ->
                    _ui.update { it.copy(message = "导出失败：${error.message ?: "未知错误"}") }
                }
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            _ui.update { it.copy(message = "正在恢复备份…") }
            backupRepository.importFrom(uri)
                .onSuccess { payload ->
                    _ui.update {
                        it.copy(message = "备份已恢复，收藏 ${payload.favorites.size} 条")
                    }
                    loadConfig(payload.settings.configUrl, payload.settings.configLine)
                    refreshLive(force = true)
                }
                .onFailure { error ->
                    _ui.update { it.copy(message = "恢复失败：${error.message ?: "未知错误"}") }
                }
        }
    }

    private fun currentSiteFor(item: MediaItem): SiteConfig? =
        _ui.value.sites.firstOrNull { it.key == item.siteKey }
            ?: _ui.value.currentSite?.takeIf { item.siteKey.isBlank() }

    private fun friendly(error: Throwable?): String = when (error) {
        is UnknownHostException -> "无法解析站点域名，请检查网络"
        is SocketTimeoutException -> "站点连接超时"
        is ConnectException -> "站点连接失败"
        else -> error?.message?.takeIf { it.isNotBlank() } ?: "未知错误"
    }

    class Factory(
        private val repository: AppRepository,
        private val api: TvBoxApi,
        private val searchRepository: SearchRepository,
        private val configRepository: ConfigRepository,
        private val health: SiteHealthStore,
        private val liveRepository: LiveRepository,
        private val playbackResolver: PlaybackResolver,
        private val backupRepository: BackupRepository,
        private val spiderRepository: SpiderRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            AppViewModel(
                repository,
                api,
                searchRepository,
                configRepository,
                health,
                liveRepository,
                playbackResolver,
                backupRepository,
                spiderRepository,
            ) as T
    }

    companion object {
        const val LiveSourceKey = "live"
        const val WebSandboxSiteKey = "web_sandbox"
    }
}
