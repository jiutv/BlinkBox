package com.blinkbox.tv.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.blinkbox.tv.data.AppRepository
import com.blinkbox.tv.data.SearchRepository
import com.blinkbox.tv.model.AggregatedHit
import com.blinkbox.tv.model.SearchEvent
import com.blinkbox.tv.model.SiteConfig
import com.blinkbox.tv.model.SourcePhase
import com.blinkbox.tv.model.SourceState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SearchViewMode {
    /** 按片名聚合，一部片一张卡，可跨源换源 */
    Aggregated,

    /** 按站点分组，一行一个源，适合挑源 */
    BySource,
}

data class SearchUiState(
    val keyword: String = "",
    val running: Boolean = false,
    val finished: Boolean = false,
    val sources: List<SourceState> = emptyList(),
    val hits: List<AggregatedHit> = emptyList(),
    val error: String? = null,
    val history: List<String> = emptyList(),
    val hot: List<String> = emptyList(),
    val suggestions: List<String> = emptyList(),
    val selectedSource: String? = null,
    val viewMode: SearchViewMode = SearchViewMode.Aggregated,
    /** null = 全部可搜索站点；非 null = 用户勾选参与搜索的站点 key。 */
    val enabledSources: Set<String>? = null,
    /** 只显示片名与关键词完全一致的结果。 */
    val exactOnly: Boolean = false,
) {
    val totalSites: Int get() = sources.size
    val finishedSites: Int get() = sources.count { it.phase == SourcePhase.Done || it.phase == SourcePhase.Failed }
    val searched: Boolean get() = keyword.isNotBlank()
}

class SearchViewModel(
    private val repository: SearchRepository,
    private val appRepository: AppRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(SearchUiState())
    val ui: StateFlow<SearchUiState> = _ui.asStateFlow()

    private var job: Job? = null
    private var suggestJob: Job? = null

    /** 搜索是否因进入详情/播放页而被暂停，返回搜索页时续搜未完成站点。 */
    private var paused = false

    /** 联想词序号：网络返回慢于下一次输入时丢弃旧结果（对齐 AVBox/jiutv 的 seq 防串）。 */
    private var suggestSeq = 0

    init {
        viewModelScope.launch {
            appRepository.searchHistory.collect { history ->
                _ui.update { it.copy(history = history) }
            }
        }
        viewModelScope.launch {
            appRepository.searchSources.collect { keys ->
                _ui.update { it.copy(enabledSources = keys) }
            }
        }
        viewModelScope.launch {
            val hot = repository.hotTitles()
            if (hot.isNotEmpty()) _ui.update { it.copy(hot = hot) }
        }
    }

    fun search(keyword: String, sites: List<SiteConfig>) {
        val target = keyword.trim()
        if (target.isBlank()) return
        job?.cancel()
        suggestJob?.cancel()
        suggestSeq++
        paused = false

        val available = availableSites(sites)
        if (available.isEmpty()) {
            _ui.update {
                it.copy(
                    keyword = target,
                    running = false,
                    finished = true,
                    hits = emptyList(),
                    suggestions = emptyList(),
                    selectedSource = null,
                    error = if (_ui.value.enabledSources?.isEmpty() == true) {
                        "没有勾选搜索源，请在搜索页下方选择要搜索的站点"
                    } else {
                        "没有可搜索的站点，请先在设置中配置接口"
                    },
                    sources = searchableSites(sites).map { site ->
                        SourceState(site.key, site.name, SourcePhase.Failed, message = "未启用")
                    },
                )
            }
            return
        }
        startSearch(target, available, keepProgress = false)
    }

    /**
     * 统一的搜索启动入口。
     * [keepProgress] = true 时保留已有结果与站点状态，只把新结果合并进来（用于「暂停后续搜」）。
     */
    private fun startSearch(
        target: String,
        sitesToSearch: List<SiteConfig>,
        keepProgress: Boolean,
    ) {
        job?.cancel()
        suggestJob?.cancel()
        suggestSeq++
        paused = false

        _ui.update {
            it.copy(
                keyword = target,
                running = true,
                finished = false,
                sources = if (keepProgress) it.sources else emptyList(),
                hits = if (keepProgress) it.hits else emptyList(),
                error = null,
                suggestions = emptyList(),
                selectedSource = null,
            )
        }
        if (!keepProgress) {
            viewModelScope.launch { appRepository.addSearchHistory(target) }
        }

        job = viewModelScope.launch {
            repository.search(sitesToSearch, target).collect { event ->
                when (event) {
                    is SearchEvent.Started -> _ui.update { state ->
                        state.copy(
                            sources = if (keepProgress) {
                                mergeSources(state.sources, event.sources)
                            } else {
                                event.sources
                            },
                        )
                    }
                    is SearchEvent.Update -> _ui.update { state ->
                        state.copy(
                            sources = if (keepProgress) {
                                mergeSources(state.sources, event.sources)
                            } else {
                                event.sources
                            },
                            hits = sortHits(
                                if (keepProgress) mergeHits(state.hits, event.hits) else event.hits,
                                target,
                            ),
                        )
                    }
                    is SearchEvent.Finished -> _ui.update { state ->
                        val allFailed = state.sources.isNotEmpty() &&
                            state.sources.all { it.phase == SourcePhase.Failed }
                        state.copy(
                            running = false,
                            finished = true,
                            error = if (allFailed && state.hits.isEmpty()) {
                                "所有站点都没有响应，请检查网络或接口"
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }
    }

    /** 打开详情/播放页时暂停搜索，把 :spider 车道让给详情请求。 */
    fun pauseSearch() {
        if (!_ui.value.running) return
        job?.cancel()
        job = null
        paused = true
    }

    /** 回到搜索页时只补搜未完成的站点，已拿到的结果不丢失。 */
    fun resumeSearch(sites: List<SiteConfig>) {
        if (!paused) return
        paused = false
        val keyword = _ui.value.keyword.trim()
        if (keyword.isBlank()) return
        val done = _ui.value.sources
            .filter { it.phase == SourcePhase.Done || it.phase == SourcePhase.Failed }
            .map { it.siteKey }
            .toSet()
        val remaining = availableSites(sites).filter { it.key !in done }
        if (remaining.isEmpty()) {
            _ui.update { it.copy(running = false, finished = true) }
            return
        }
        startSearch(keyword, remaining, keepProgress = true)
    }

    private fun searchableSites(sites: List<SiteConfig>): List<SiteConfig> = sites.filter {
        it.searchable && it.api.isNotBlank() && (it.isWebApi || it.isSpider)
    }

    private fun availableSites(sites: List<SiteConfig>): List<SiteConfig> {
        val enabled = _ui.value.enabledSources
        return searchableSites(sites).filter { enabled?.let { keys -> it.key in keys } ?: true }
    }

    private fun mergeSources(
        current: List<SourceState>,
        incoming: List<SourceState>,
    ): List<SourceState> {
        val map = LinkedHashMap<String, SourceState>()
        current.forEach { map[it.siteKey] = it }
        incoming.forEach { map[it.siteKey] = it }
        return map.values.toList()
    }

    private fun mergeHits(
        current: List<AggregatedHit>,
        incoming: List<AggregatedHit>,
    ): List<AggregatedHit> {
        val map = LinkedHashMap<String, AggregatedHit>()
        (current + incoming).forEach { hit ->
            val prev = map[hit.key]
            map[hit.key] = if (prev == null) {
                hit
            } else {
                prev.copy(hits = (prev.hits + hit.hits).distinctBy { it.siteKey to it.item.id })
            }
        }
        return map.values.toList()
    }

    /** 相关度排序：完全一致 > 互为前缀 > 包含，再按片名长度、来源数收敛。 */
    private fun sortHits(hits: List<AggregatedHit>, keyword: String): List<AggregatedHit> =
        hits.sortedWith(
            compareByDescending<AggregatedHit> { relevance(it.name, keyword) }
                .thenBy { it.name.length }
                .thenByDescending { it.sourceCount }
                .thenBy { it.name },
        )

    private fun relevance(name: String, keyword: String): Int {
        val n = normalize(name)
        val k = normalize(keyword)
        return when {
            n == k -> 100
            n.startsWith(k) || k.startsWith(n) -> 80
            n.contains(k) -> 60
            else -> 0
        }
    }

    /** 输入联想，180ms 防抖；空输入立刻清空。 */
    fun suggest(text: String) {
        suggestJob?.cancel()
        val seq = ++suggestSeq
        if (text.isBlank()) {
            _ui.update { it.copy(suggestions = emptyList()) }
            return
        }
        suggestJob = viewModelScope.launch {
            delay(SUGGEST_DEBOUNCE_MS)
            val list = repository.suggestions(text)
            if (seq != suggestSeq) return@launch
            _ui.update { it.copy(suggestions = list) }
        }
    }

    fun selectSource(key: String?) {
        _ui.update { it.copy(selectedSource = key) }
    }

    fun setViewMode(mode: SearchViewMode) {
        _ui.update { it.copy(viewMode = mode) }
    }

    fun setExactOnly(value: Boolean) {
        _ui.update { it.copy(exactOnly = value) }
    }

    fun removeHistory(word: String) {
        viewModelScope.launch { appRepository.removeSearchHistory(word) }
    }

    fun clearHistory() {
        viewModelScope.launch { appRepository.clearSearchHistory() }
    }

    /** 勾选/取消某个站点是否参与搜索；首次操作时基于全部可搜索站点计算。 */
    fun toggleSearchSource(key: String, sites: List<SiteConfig>) {
        val all = searchableKeys(sites)
        if (all.isEmpty()) return
        val current = _ui.value.enabledSources?.let { it intersect all } ?: all
        val next = if (key in current) current - key else current + key
        viewModelScope.launch { appRepository.setSearchSources(next) }
    }

    /** 恢复为「全部站点」。 */
    fun selectAllSearchSources() {
        viewModelScope.launch { appRepository.setSearchSources(null) }
    }

    private fun searchableKeys(sites: List<SiteConfig>): Set<String> = sites
        .filter { it.searchable && it.api.isNotBlank() && (it.isWebApi || it.isSpider) }
        .map { it.key }
        .toSet()

    fun clear() {
        job?.cancel()
        suggestJob?.cancel()
        suggestSeq++
        paused = false
        _ui.update {
            SearchUiState(
                history = it.history,
                hot = it.hot,
                viewMode = it.viewMode,
                enabledSources = it.enabledSources,
                exactOnly = it.exactOnly,
            )
        }
    }

    private fun normalize(raw: String): String =
        raw.lowercase().replace(PUNCTUATION, "")

    class Factory(
        private val repository: SearchRepository,
        private val appRepository: AppRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            SearchViewModel(repository, appRepository) as T
    }

    private companion object {
        const val SUGGEST_DEBOUNCE_MS = 180L
        val PUNCTUATION = Regex("[\\s\\p{Punct}·，。！？：；、“”‘’（）【】《》]+")
    }
}
