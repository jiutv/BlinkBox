package com.blinkbox.tv.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.blinkbox.tv.data.AppRepository
import com.blinkbox.tv.data.DemoData
import com.blinkbox.tv.data.TvBoxApi
import com.blinkbox.tv.model.AppSettings
import com.blinkbox.tv.model.Favorite
import com.blinkbox.tv.model.HistoryEntry
import com.blinkbox.tv.model.HomeFeed
import com.blinkbox.tv.model.LiveGroup
import com.blinkbox.tv.model.MediaDetail
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.model.SiteConfig
import com.blinkbox.tv.model.TvBoxConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class UiState(
    val settings: AppSettings = AppSettings(),
    val config: TvBoxConfig = TvBoxConfig(),
    val sites: List<SiteConfig> = listOf(DEMO_SITE),
    val currentSiteKey: String = SiteConfig.DEMO_KEY,
    val home: HomeFeed = DemoData.home(),
    val homeLoading: Boolean = false,
    val configLoading: Boolean = false,
    val detail: MediaDetail? = null,
    val detailLoading: Boolean = false,
    val favorites: List<Favorite> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val message: String? = null,
) {
    val currentSite: SiteConfig
        get() = sites.firstOrNull { it.key == currentSiteKey } ?: DEMO_SITE

    val liveGroups: List<LiveGroup>
        get() = config.lives.ifEmpty { DemoData.live() }

    companion object {
        val DEMO_SITE = SiteConfig(
            key = SiteConfig.DEMO_KEY,
            name = SiteConfig.DEMO_NAME,
            type = 0,
            api = "",
            note = "内置演示数据，开箱即用",
        )
    }
}

class AppViewModel(
    private val repository: AppRepository,
    private val api: TvBoxApi,
) : ViewModel() {

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    init {
        viewModelScope.launch {
            combine(repository.settings, repository.favorites, repository.history) { settings, favorites, history ->
                Triple(settings, favorites, history)
            }.collect { (settings, favorites, history) ->
                _ui.update { it.copy(settings = settings, favorites = favorites, history = history) }
            }
        }
        viewModelScope.launch {
            val settings = repository.currentSettings()
            if (settings.configUrl.isNotBlank()) {
                loadConfig(settings.configUrl)
            } else {
                refreshHome()
            }
        }
    }

    fun selectSite(key: String) {
        val site = _ui.value.sites.firstOrNull { it.key == key } ?: return
        _ui.update { it.copy(currentSiteKey = site.key) }
        refreshHome()
    }

    fun loadConfig(url: String?) {
        val target = url?.trim().orEmpty()
        if (target.isBlank()) {
            _ui.update {
                it.copy(
                    config = TvBoxConfig(),
                    sites = listOf(UiState.DEMO_SITE),
                    currentSiteKey = SiteConfig.DEMO_KEY,
                    configLoading = false,
                    message = "已切换回内置演示源",
                )
            }
            refreshHome()
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(configLoading = true) }
            runCatching { api.fetchConfig(target) }
                .onSuccess { config ->
                    val supported = config.remoteSites
                    _ui.update {
                        it.copy(
                            config = config,
                            sites = listOf(UiState.DEMO_SITE) + supported,
                            currentSiteKey = supported.firstOrNull()?.key ?: SiteConfig.DEMO_KEY,
                            configLoading = false,
                            message = "配置加载成功，共 ${supported.size} 个可用站点",
                        )
                    }
                    refreshHome()
                }
                .onFailure { error ->
                    _ui.update {
                        it.copy(
                            configLoading = false,
                            message = "配置加载失败：${error.message ?: "未知错误"}，已使用演示源",
                        )
                    }
                }
        }
    }

    fun refreshHome() {
        val site = _ui.value.currentSite
        viewModelScope.launch {
            _ui.update { it.copy(homeLoading = true) }
            val feed = api.home(site)
            _ui.update {
                it.copy(
                    home = feed,
                    homeLoading = false,
                    currentSiteKey = if (feed.siteKey.isBlank()) it.currentSiteKey else feed.siteKey,
                )
            }
        }
    }

    fun openDetail(item: MediaItem) {
        viewModelScope.launch {
            _ui.update { it.copy(detailLoading = true, detail = null) }
            val detail = api.detail(currentSiteFor(item), item.id)
            _ui.update { it.copy(detail = detail, detailLoading = false) }
        }
    }

    fun closeDetail() {
        _ui.update { it.copy(detail = null) }
    }

    suspend fun loadCategory(typeId: String, page: Int): List<MediaItem> =
        api.category(_ui.value.currentSite, typeId, page)

    suspend fun search(keyword: String): List<MediaItem> =
        api.search(_ui.value.currentSite, keyword)

    suspend fun loadDetail(item: MediaItem): MediaDetail = api.detail(currentSiteFor(item), item.id)

    fun toggleFavorite(item: MediaItem) {
        viewModelScope.launch {
            val added = repository.toggleFavorite(item)
            _ui.update { it.copy(message = if (added) "已加入收藏" else "已取消收藏") }
        }
    }

    fun downloadConfig(): String = _ui.value.config.sourceUrl.orEmpty()

    fun saveConfigUrl(url: String) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(configUrl = url.trim()) }
            loadConfig(url)
        }
    }

    fun saveWallpaper(url: String) {
        viewModelScope.launch { repository.updateSettings { it.copy(wallpaper = url.trim()) } }
    }

    fun setAccent(index: Int) {
        viewModelScope.launch { repository.updateSettings { it.copy(accentIndex = index) } }
    }

    fun setGlassStrength(value: Float) {
        viewModelScope.launch { repository.updateSettings { it.copy(glassStrength = value) } }
    }

    fun setAmbientMotion(enabled: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(ambientMotion = enabled) } }
    }

    fun recordPlayback(item: MediaItem, episodeName: String, positionMs: Long, durationMs: Long) {
        viewModelScope.launch {
            repository.recordPlayback(item, episodeName, positionMs, durationMs)
        }
    }

    fun clearHistory() {
        viewModelScope.launch { repository.clearHistory() }
    }

    fun clearFavorites() {
        viewModelScope.launch { repository.clearFavorites() }
    }

    fun consumeMessage() {
        _ui.update { it.copy(message = null) }
    }

    private fun currentSiteFor(item: MediaItem): SiteConfig =
        _ui.value.sites.firstOrNull { it.key == item.siteKey } ?: _ui.value.currentSite

    class Factory(
        private val repository: AppRepository,
        private val api: TvBoxApi,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            AppViewModel(repository, api) as T
    }
}
