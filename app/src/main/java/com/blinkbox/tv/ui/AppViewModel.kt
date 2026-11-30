package com.blinkbox.tv.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.blinkbox.tv.data.AppRepository
import com.blinkbox.tv.data.ConfigParser
import com.blinkbox.tv.data.DemoData
import com.blinkbox.tv.model.AppSettings
import com.blinkbox.tv.model.Episode
import com.blinkbox.tv.model.Favorite
import com.blinkbox.tv.model.HistoryEntry
import com.blinkbox.tv.model.HomeFeed
import com.blinkbox.tv.model.LiveChannel
import com.blinkbox.tv.model.MediaDetail
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.model.SiteConfig
import com.blinkbox.tv.model.TvBoxConfig
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface AppScreen {
    data object Home : AppScreen
    data object Search : AppScreen
    data object Live : AppScreen
    data object Library : AppScreen
    data object Settings : AppScreen
    data class Category(val siteKey: String, val typeId: String, val typeName: String) : AppScreen
    data class Detail(val siteKey: String, val itemId: String) : AppScreen
    data class Player(val request: PlayerRequest) : AppScreen
}

data class PlayerRequest(
    val siteKey: String,
    val siteName: String,
    val itemId: String,
    val title: String,
    val poster: String?,
    val artSeed: Int,
    val episodeName: String,
    val url: String,
    val startPositionMs: Long,
)

data class AppUiState(
    val loading: Boolean = true,
    val config: TvBoxConfig? = null,
    val settings: AppSettings = AppSettings(),
    val screen: AppScreen = AppScreen.Home,
    val activeSiteKey: String? = null,
    val home: HomeFeed? = null,
    val homeLoading: Boolean = false,
    val homeError: String? = null,
    val categoryItems: List<MediaItem> = emptyList(),
    val categoryLoading: Boolean = false,
    val categoryLoadingMore: Boolean = false,
    val categoryPage: Int = 1,
    val categoryHasMore: Boolean = true,
    val categoryError: String? = null,
    val detail: MediaDetail? = null,
    val detailLoading: Boolean = false,
    val detailError: String? = null,
    val selectedGroup: Int = 0,
    val searchQuery: String = "",
    val searching: Boolean = false,
    val searchPerformed: Boolean = false,
    val searchResults: List<MediaItem> = emptyList(),
    val favorites: List<Favorite> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val playResolving: String? = null,
    val toast: String? = null,
)

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = AppRepository(application)
    private val _state = MutableStateFlow(AppUiState())
    val state: StateFlow<AppUiState> = _state.asStateFlow()

    private val backStack = ArrayDeque<AppScreen>().apply { addLast(AppScreen.Home) }
    private var autoPlayAfterDetail = false

    init {
        viewModelScope.launch {
            repo.settings.collect { settings -> _state.update { it.copy(settings = settings) } }
        }
        viewModelScope.launch {
            repo.favorites.collect { favorites -> _state.update { it.copy(favorites = favorites) } }
        }
        viewModelScope.launch {
            repo.history.collect { history -> _state.update { it.copy(history = history) } }
        }
        viewModelScope.launch { bootstrap() }
    }

    private suspend fun bootstrap() {
        _state.update { it.copy(loading = true, homeError = null) }
        val settings = repo.settings.first()
        val config = withDemoFallback(loadConfig(settings.configUrl))
        _state.update { it.copy(config = config, settings = settings, loading = false) }
        val site = config.remoteSites.firstOrNull() ?: config.sites.firstOrNull() ?: DemoData.site
        loadHomeInternal(site)
    }

    private suspend fun loadConfig(url: String): TvBoxConfig {
        if (url.isBlank()) return DemoData.config()
        return runCatching {
            val (raw, parsed) = repo.api.fetchConfig(url)
            repo.cacheConfig(url, raw)
            parsed
        }.getOrElse {
            val cached = repo.cachedConfig(url)?.let { raw ->
                runCatching { ConfigParser.parse(raw, url) }.getOrNull()
            }
            if (cached != null) {
                toast("配置刷新失败，已使用本地缓存")
                cached
            } else {
                toast("配置加载失败，已切换到演示数据")
                DemoData.config()
            }
        }
    }

    private fun withDemoFallback(config: TvBoxConfig): TvBoxConfig =
        if (config.remoteSites.isEmpty()) config.copy(sites = config.sites + DemoData.site) else config

    // ---- home ----

    fun selectSite(key: String) {
        val site = _state.value.config?.sites?.firstOrNull { it.key == key } ?: return
        goHome()
        viewModelScope.launch { loadHomeInternal(site) }
    }

    fun retryHome() {
        val site = activeSite() ?: return
        viewModelScope.launch { loadHomeInternal(site) }
    }

    private suspend fun loadHomeInternal(site: SiteConfig) {
        _state.update { it.copy(homeLoading = true, homeError = null, activeSiteKey = site.key) }
        runCatching {
            if (site.isDemo) DemoData.homeFeed(site) else repo.api.home(site)
        }.onSuccess { feed ->
            _state.update { it.copy(home = feed, homeLoading = false) }
        }.onFailure { error ->
            if (!site.isDemo) {
                val fallback = DemoData.homeFeed(DemoData.site)
                _state.update {
                    it.copy(
                        home = fallback,
                        homeLoading = false,
                        homeError = null,
                        activeSiteKey = DemoData.site.key,
                    )
                }
                toast("站点加载失败，已切换到演示源")
            } else {
                _state.update {
                    it.copy(homeLoading = false, homeError = error.message ?: "加载失败")
                }
            }
        }
    }

    // ---- category ----

    fun openCategory(typeId: String, typeName: String) {
        val site = activeSite() ?: return
        navigate(AppScreen.Category(site.key, typeId, typeName))
        viewModelScope.launch { loadCategoryPage(site, typeId, 1) }
    }

    fun loadMoreCategory() {
        val screen = _state.value.screen as? AppScreen.Category ?: return
        val current = _state.value
        if (current.categoryLoading || current.categoryLoadingMore || !current.categoryHasMore) return
        val site = current.config?.sites?.firstOrNull { it.key == screen.siteKey } ?: return
        viewModelScope.launch { loadCategoryPage(site, screen.typeId, current.categoryPage + 1) }
    }

    fun retryCategory() {
        val screen = _state.value.screen as? AppScreen.Category ?: return
        val site = _state.value.config?.sites?.firstOrNull { it.key == screen.siteKey } ?: return
        viewModelScope.launch { loadCategoryPage(site, screen.typeId, 1) }
    }

    private suspend fun loadCategoryPage(site: SiteConfig, typeId: String, page: Int) {
        val reset = page == 1
        _state.update {
            it.copy(
                categoryLoading = reset,
                categoryLoadingMore = !reset,
                categoryError = null,
                categoryPage = page,
                categoryHasMore = true,
            )
        }
        runCatching { repo.api.category(site, typeId, page) }
            .onSuccess { (items, hasMore) ->
                _state.update {
                    it.copy(
                        categoryItems = if (reset) items else it.categoryItems + items,
                        categoryLoading = false,
                        categoryLoadingMore = false,
                        categoryHasMore = hasMore,
                    )
                }
            }
            .onFailure { error ->
                _state.update {
                    it.copy(
                        categoryLoading = false,
                        categoryLoadingMore = false,
                        categoryError = error.message ?: "加载失败",
                    )
                }
            }
    }

    // ---- detail ----

    fun openDetail(item: MediaItem) {
        autoPlayAfterDetail = false
        val site = _state.value.config?.sites?.firstOrNull { it.key == item.siteKey } ?: DemoData.site
        navigate(AppScreen.Detail(item.siteKey, item.id))
        viewModelScope.launch { loadDetailInternal(site, item.id) }
    }

    fun openDetailAndPlay(item: MediaItem) {
        autoPlayAfterDetail = true
        val site = _state.value.config?.sites?.firstOrNull { it.key == item.siteKey } ?: DemoData.site
        navigate(AppScreen.Detail(item.siteKey, item.id))
        viewModelScope.launch { loadDetailInternal(site, item.id) }
    }

    fun retryDetail() {
        val screen = _state.value.screen as? AppScreen.Detail ?: return
        val site = _state.value.config?.sites?.firstOrNull { it.key == screen.siteKey } ?: DemoData.site
        viewModelScope.launch { loadDetailInternal(site, screen.itemId) }
    }

    private suspend fun loadDetailInternal(site: SiteConfig, itemId: String) {
        _state.update {
            it.copy(detailLoading = true, detail = null, detailError = null, selectedGroup = 0)
        }
        runCatching { repo.api.detail(site, itemId) }
            .onSuccess { detail ->
                if (detail == null) {
                    autoPlayAfterDetail = false
                    _state.update {
                        it.copy(detailLoading = false, detailError = "未获取到影片详情")
                    }
                } else {
                    _state.update { it.copy(detail = detail, detailLoading = false) }
                    if (autoPlayAfterDetail) {
                        autoPlayAfterDetail = false
                        detail.episodes.firstOrNull()?.let(::playEpisode)
                    }
                }
            }
            .onFailure { error ->
                autoPlayAfterDetail = false
                _state.update {
                    it.copy(detailLoading = false, detailError = error.message ?: "详情加载失败")
                }
            }
    }

    fun selectGroup(index: Int) = _state.update { it.copy(selectedGroup = index) }

    fun playEpisode(episode: Episode) {
        val detail = _state.value.detail ?: return
        val item = detail.item
        val config = _state.value.config
        val site = config?.sites?.firstOrNull { it.key == item.siteKey } ?: DemoData.site
        val parses = config?.parses.orEmpty()

        viewModelScope.launch {
            _state.update { it.copy(playResolving = episode.name) }
            val resolved = if (site.isDemo) {
                episode.url
            } else {
                repo.api.resolvePlayUrl(episode.url, parses)
            }
            _state.update { it.copy(playResolving = null) }
            if (resolved.isNullOrBlank()) {
                toast("无法解析播放地址，请更换线路")
                return@launch
            }
            val resume = _state.value.history.firstOrNull {
                it.siteKey == item.siteKey && it.id == item.id && it.episodeName == episode.name
            }?.positionMs ?: 0L
            navigate(
                AppScreen.Player(
                    PlayerRequest(
                        siteKey = item.siteKey,
                        siteName = item.siteName,
                        itemId = item.id,
                        title = item.name,
                        poster = item.poster,
                        artSeed = item.artSeed,
                        episodeName = episode.name,
                        url = resolved,
                        startPositionMs = resume,
                    )
                )
            )
        }
    }

    fun playLive(channel: LiveChannel) {
        if (!channel.url.startsWith("http")) {
            toast("该直播源暂不支持直接播放")
            return
        }
        navigate(
            AppScreen.Player(
                PlayerRequest(
                    siteKey = "live",
                    siteName = channel.group.ifBlank { "直播" },
                    itemId = channel.url,
                    title = channel.name,
                    poster = channel.logo,
                    artSeed = channel.artSeed,
                    episodeName = channel.name,
                    url = channel.url,
                    startPositionMs = 0L,
                )
            )
        )
    }

    fun onPlaybackProgress(request: PlayerRequest, positionMs: Long, durationMs: Long) {
        if (request.siteKey == "live" || positionMs <= 0L) return
        viewModelScope.launch {
            repo.recordHistory(
                HistoryEntry(
                    siteKey = request.siteKey,
                    id = request.itemId,
                    name = request.title,
                    siteName = request.siteName,
                    poster = request.poster,
                    artSeed = request.artSeed,
                    episodeName = request.episodeName,
                    positionMs = positionMs,
                    durationMs = durationMs,
                )
            )
        }
    }

    // ---- favorites & history ----

    fun toggleFavorite(item: MediaItem) {
        val exists = _state.value.favorites.any { it.siteKey == item.siteKey && it.id == item.id }
        viewModelScope.launch {
            repo.toggleFavorite(item)
            toast(if (exists) "已取消收藏" else "已加入收藏")
        }
    }

    fun isFavorite(item: MediaItem): Boolean =
        _state.value.favorites.any { it.siteKey == item.siteKey && it.id == item.id }

    fun clearHistory() = viewModelScope.launch {
        repo.clearHistory()
        toast("播放记录已清空")
    }

    // ---- search ----

    fun setSearchQuery(value: String) = _state.update { it.copy(searchQuery = value) }

    fun search() {
        val query = _state.value.searchQuery.trim()
        if (query.isBlank()) {
            toast("请输入搜索关键词")
            return
        }
        navigate(AppScreen.Search)
        viewModelScope.launch {
            _state.update { it.copy(searching = true, searchPerformed = true, searchResults = emptyList()) }
            val sites = _state.value.config?.sites.orEmpty().filter { it.searchable }.take(8)
            val results = coroutineScope {
                sites.map { site ->
                    async {
                        runCatching {
                            if (site.isDemo) DemoData.search(site, query)
                            else repo.api.search(site, query)
                        }.getOrDefault(emptyList())
                    }
                }.awaitAll().flatten()
            }
            _state.update {
                it.copy(
                    searching = false,
                    searchResults = results.distinctBy { item -> item.siteKey + "#" + item.id },
                )
            }
            if (results.isEmpty()) toast("没有找到相关内容")
        }
    }

    // ---- settings ----

    fun applyConfig(url: String) {
        viewModelScope.launch {
            val trimmed = url.trim()
            repo.saveConfigUrl(trimmed)
            _state.update { it.copy(loading = true, home = null, config = null) }
            val config = withDemoFallback(loadConfig(trimmed))
            _state.update { it.copy(config = config, loading = false) }
            val site = config.remoteSites.firstOrNull() ?: config.sites.firstOrNull() ?: DemoData.site
            loadHomeInternal(site)
            toast(if (trimmed.isBlank()) "已切换到演示模式" else "配置已加载")
        }
    }

    fun setAccent(index: Int) = viewModelScope.launch { repo.setAccent(index) }

    fun setGlass(value: Float) = viewModelScope.launch { repo.setGlass(value.coerceIn(0.2f, 1f)) }

    fun setAmbient(enabled: Boolean) = viewModelScope.launch { repo.setAmbient(enabled) }

    // ---- navigation ----

    fun navigate(screen: AppScreen) {
        if (backStack.lastOrNull() == screen) return
        backStack.addLast(screen)
        _state.update { it.copy(screen = screen) }
    }

    fun back() {
        if (backStack.size > 1) backStack.removeLast()
        _state.update { it.copy(screen = backStack.last()) }
    }

    fun goHome() {
        backStack.clear()
        backStack.addLast(AppScreen.Home)
        _state.update { it.copy(screen = AppScreen.Home) }
    }

    fun openSearch() = navigate(AppScreen.Search)

    fun openLive() = navigate(AppScreen.Live)

    fun openLibrary() = navigate(AppScreen.Library)

    fun openSettings() = navigate(AppScreen.Settings)

    fun exitPlayer() = back()

    fun consumeToast() = _state.update { it.copy(toast = null) }

    private fun activeSite(): SiteConfig? {
        val current = _state.value
        return current.config?.sites?.firstOrNull { it.key == current.activeSiteKey }
            ?: current.config?.remoteSites?.firstOrNull()
            ?: current.config?.sites?.firstOrNull()
            ?: DemoData.site
    }

    private fun toast(message: String) = _state.update { it.copy(toast = message) }
}
