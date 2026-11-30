package com.blinkbox.tv.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.blinkbox.tv.data.AppRepository
import com.blinkbox.tv.data.DemoData
import com.blinkbox.tv.data.TvBoxApi
import com.blinkbox.tv.model.AppSettings
import com.blinkbox.tv.model.Category
import com.blinkbox.tv.model.Episode
import com.blinkbox.tv.model.Favorite
import com.blinkbox.tv.model.HistoryEntry
import com.blinkbox.tv.model.HomeFeed
import com.blinkbox.tv.model.LiveChannel
import com.blinkbox.tv.model.LiveGroup
import com.blinkbox.tv.model.MediaDetail
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.model.SiteConfig
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface Route {
    data object Home : Route
    data object Category : Route
    data object Search : Route
    data object Live : Route
    data object Library : Route
    data object Settings : Route
    data class Detail(val item: MediaItem) : Route
    data object Player : Route
}

sealed interface PlaybackTarget {
    data class Vod(
        val detail: MediaDetail,
        val groupIndex: Int = 0,
        val episodeIndex: Int = 0,
    ) : PlaybackTarget {
        val groups: List<String> get() = detail.playGroups.ifEmpty { detail.episodes.map { it.group }.distinct() }
        val group: String? get() = groups.getOrNull(groupIndex)
        val groupEpisodes: List<Episode>
            get() = detail.episodes.filter { it.group == group }.ifEmpty { detail.episodes }
        val episode: Episode? get() = groupEpisodes.getOrNull(episodeIndex)
    }

    data class Live(val channel: LiveChannel) : PlaybackTarget
}

data class AppUiState(
    val booting: Boolean = true,
    val demoMode: Boolean = true,
    val sites: List<SiteConfig> = emptyList(),
    val site: SiteConfig? = null,
    val home: HomeFeed? = null,
    val categories: List<Category> = emptyList(),
    val categoryTitle: String = "",
    val categoryItems: List<MediaItem> = emptyList(),
    val categoryPage: Int = 1,
    val categoryHasMore: Boolean = false,
    val loadingCategory: Boolean = false,
    val searchQuery: String = "",
    val searchResults: List<MediaItem> = emptyList(),
    val searching: Boolean = false,
    val searched: Boolean = false,
    val detail: MediaDetail? = null,
    val loadingDetail: Boolean = false,
    val playback: PlaybackTarget? = null,
    val liveGroups: List<LiveGroup> = emptyList(),
    val favorites: List<Favorite> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val notice: String? = null,
) {
    val favoriteKeys: Set<String> get() = favorites.map { "${it.siteKey}_${it.id}" }.toSet()
}

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = AppRepository(application)
    private val api = TvBoxApi()

    private val _state = MutableStateFlow(AppUiState())
    val state: StateFlow<AppUiState> = _state.asStateFlow()

    private val _route = MutableStateFlow<Route>(Route.Home)
    val route: StateFlow<Route> = _route.asStateFlow()

    private val backStack = ArrayDeque<Route>()
    private var contentJob: Job? = null

    init {
        viewModelScope.launch {
            val snapshot = repository.snapshot()
            _state.update {
                it.copy(
                    settings = snapshot.settings,
                    favorites = snapshot.favorites,
                    history = snapshot.history,
                )
            }
            reload(snapshot.settings.configUrl)
        }
    }

    // ---------- navigation ----------

    fun selectTab(tabId: String) {
        backStack.clear()
        when (tabId) {
            "category" -> {
                _route.value = Route.Category
                ensureCategoryLoaded()
            }
            "search" -> _route.value = Route.Search
            "live" -> _route.value = Route.Live
            "library" -> _route.value = Route.Library
            "settings" -> _route.value = Route.Settings
            else -> _route.value = Route.Home
        }
    }

    fun navigate(route: Route) {
        if (route == _route.value) return
        backStack.addLast(_route.value)
        _route.value = route
    }

    fun back(): Boolean {
        val previous = backStack.removeLastOrNull() ?: return false
        _route.value = previous
        if (previous == Route.Category) ensureCategoryLoaded()
        return true
    }

    fun dismissNotice() {
        _state.update { it.copy(notice = null) }
    }

    // ---------- content ----------

    fun reload(configUrl: String) {
        contentJob?.cancel()
        contentJob = viewModelScope.launch {
            _state.update { it.copy(booting = true) }
            val config = repository.loadConfig(configUrl)
            val usableSites = config?.sites?.filter { it.isWebApi && it.api.isNotBlank() }.orEmpty()
            if (usableSites.isEmpty()) {
                _state.update {
                    it.copy(
                        booting = false,
                        demoMode = true,
                        sites = emptyList(),
                        site = null,
                        home = DemoData.home(),
                        categories = DemoData.categories,
                        liveGroups = DemoData.liveGroups(),
                        notice = if (configUrl.isBlank()) null else "配置未解析到可用站点，已切换为演示数据",
                    )
                }
                return@launch
            }
            val site = usableSites.firstOrNull { it.searchable } ?: usableSites.first()
            val feed = api.home(site)
            _state.update {
                it.copy(
                    booting = false,
                    demoMode = false,
                    sites = usableSites,
                    site = site,
                    home = feed ?: HomeFeed(siteKey = site.key, siteName = site.name),
                    categories = feed?.categories.orEmpty(),
                    liveGroups = config?.lives.orEmpty().ifEmpty { DemoData.liveGroups() },
                    notice = if (feed == null) "站点 ${site.name} 暂无内容返回" else null,
                )
            }
            if (_state.value.categoryItems.isNotEmpty()) {
                _state.value.categories.firstOrNull()?.let { selectCategory(it) }
            }
        }
    }

    fun selectSite(site: SiteConfig) {
        viewModelScope.launch {
            _state.update { it.copy(booting = true, site = site) }
            val feed = api.home(site)
            _state.update {
                it.copy(
                    booting = false,
                    home = feed,
                    categories = feed?.categories.orEmpty(),
                    notice = if (feed == null) "站点 ${site.name} 暂无内容返回" else null,
                )
            }
        }
    }

    private fun ensureCategoryLoaded() {
        val current = _state.value
        if (current.categoryItems.isNotEmpty()) return
        val category = current.categories.firstOrNull() ?: if (current.demoMode) DemoData.categories.first() else null
        if (category != null) selectCategory(category)
    }

    fun selectCategory(category: Category) {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    categoryTitle = category.name,
                    categoryItems = emptyList(),
                    categoryPage = 1,
                    categoryHasMore = false,
                    loadingCategory = true,
                )
            }
            val current = _state.value
            val items = if (current.demoMode || current.site == null) {
                DemoData.category(category.id)
            } else {
                api.listing(current.site!!, category.id, 1)
            }
            _state.update {
                it.copy(
                    loadingCategory = false,
                    categoryItems = items,
                    categoryHasMore = !current.demoMode && items.isNotEmpty(),
                )
            }
        }
    }

    fun loadMoreCategory() {
        val current = _state.value
        if (current.loadingCategory || !current.categoryHasMore || current.demoMode) return
        val site = current.site ?: return
        val category = current.categories.firstOrNull { it.name == current.categoryTitle } ?: return
        viewModelScope.launch {
            _state.update { it.copy(loadingCategory = true) }
            val page = current.categoryPage + 1
            val more = api.listing(site, category.id, page)
            _state.update {
                it.copy(
                    loadingCategory = false,
                    categoryPage = page,
                    categoryItems = it.categoryItems + more,
                    categoryHasMore = more.isNotEmpty(),
                )
            }
        }
    }

    fun openDetail(item: MediaItem) {
        navigate(Route.Detail(item))
        viewModelScope.launch {
            _state.update { it.copy(loadingDetail = true, detail = null) }
            val current = _state.value
            val site = current.sites.firstOrNull { it.key == item.siteKey } ?: current.site
            val detail = if (current.demoMode || site == null || item.siteKey == DemoData.SITE_KEY) {
                DemoData.detail(item)
            } else {
                api.detail(site, item.id) ?: DemoData.detail(item)
            }
            _state.update { it.copy(loadingDetail = false, detail = detail) }
        }
    }

    fun search(keyword: String) {
        val query = keyword.trim()
        _state.update { it.copy(searchQuery = keyword) }
        if (query.isEmpty()) {
            _state.update { it.copy(searchResults = emptyList(), searched = false) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(searching = true, searched = true) }
            val current = _state.value
            val results = if (current.demoMode) {
                DemoData.search(query)
            } else {
                current.sites.filter { it.searchable }.take(3)
                    .flatMap { site -> api.search(site, query) }
                    .distinctBy { "${it.siteKey}_${it.id}" }
            }
            _state.update { it.copy(searching = false, searchResults = results) }
        }
    }

    // ---------- playback ----------

    fun playVod(detail: MediaDetail, groupIndex: Int = 0, episodeIndex: Int = 0) {
        if (detail.episodes.isEmpty()) {
            _state.update { it.copy(notice = "该影片没有可播放的剧集") }
            return
        }
        _state.update { it.copy(playback = PlaybackTarget.Vod(detail, groupIndex, episodeIndex)) }
        navigate(Route.Player)
    }

    fun selectEpisode(groupIndex: Int, episodeIndex: Int) {
        val current = _state.value.playback as? PlaybackTarget.Vod ?: return
        _state.update {
            it.copy(playback = current.copy(groupIndex = groupIndex, episodeIndex = episodeIndex))
        }
    }

    fun playLive(channel: LiveChannel) {
        _state.update { it.copy(playback = PlaybackTarget.Live(channel)) }
        navigate(Route.Player)
    }

    fun recordProgress(episodeName: String, positionMs: Long, durationMs: Long) {
        val vod = _state.value.playback as? PlaybackTarget.Vod ?: return
        if (durationMs <= 0L) return
        val item = vod.detail.item
        val entry = HistoryEntry(
            siteKey = item.siteKey,
            id = item.id,
            name = item.name,
            siteName = item.siteName,
            poster = item.poster,
            artSeed = item.artSeed,
            episodeName = episodeName,
            positionMs = positionMs,
            durationMs = durationMs,
            updatedAt = System.currentTimeMillis(),
        )
        val merged = (listOf(entry) + _state.value.history.filterNot {
            it.siteKey == entry.siteKey && it.id == entry.id
        }).take(40)
        _state.update { it.copy(history = merged) }
        viewModelScope.launch { repository.saveHistory(merged) }
    }

    // ---------- favorites ----------

    fun toggleFavorite(item: MediaItem) {
        val favorite = Favorite(
            siteKey = item.siteKey,
            id = item.id,
            name = item.name,
            siteName = item.siteName,
            poster = item.poster,
            remarks = item.remarks,
            artSeed = item.artSeed,
            addedAt = System.currentTimeMillis(),
        )
        val exists = _state.value.favorites.any { it.siteKey == favorite.siteKey && it.id == favorite.id }
        val updated = if (exists) {
            _state.value.favorites.filterNot { it.siteKey == favorite.siteKey && it.id == favorite.id }
        } else {
            listOf(favorite) + _state.value.favorites
        }
        _state.update { it.copy(favorites = updated) }
        viewModelScope.launch { repository.saveFavorites(updated) }
    }

    fun clearHistory() {
        _state.update { it.copy(history = emptyList()) }
        viewModelScope.launch { repository.saveHistory(emptyList()) }
    }

    fun clearFavorites() {
        _state.update { it.copy(favorites = emptyList()) }
        viewModelScope.launch { repository.saveFavorites(emptyList()) }
    }

    // ---------- settings ----------

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_state.value.settings)
        _state.update { it.copy(settings = updated) }
        viewModelScope.launch { repository.saveSettings(updated) }
    }

    fun applyConfigUrl(url: String) {
        val updated = _state.value.settings.copy(configUrl = url.trim())
        _state.update { it.copy(settings = updated) }
        viewModelScope.launch { repository.saveSettings(updated) }
        reload(updated.configUrl)
    }
}
