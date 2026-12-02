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

    init {
        viewModelScope.launch {
            appRepository.searchHistory.collect { history ->
                _ui.update { it.copy(history = history) }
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

        val available = sites.filter {
            it.searchable && it.api.isNotBlank() && (it.isWebApi || it.isSpider)
        }
        if (available.isEmpty()) {
            _ui.update {
                it.copy(
                    keyword = target,
                    running = false,
                    finished = true,
                    hits = emptyList(),
                    suggestions = emptyList(),
                    selectedSource = null,
                    error = "没有可搜索的站点，请先在设置中配置接口",
                    sources = sites.map { site ->
                        SourceState(site.key, site.name, SourcePhase.Failed, message = "未启用")
                    },
                )
            }
            return
        }

        _ui.update {
            it.copy(
                keyword = target,
                running = true,
                finished = false,
                sources = emptyList(),
                hits = emptyList(),
                error = null,
                suggestions = emptyList(),
                selectedSource = null,
            )
        }
        viewModelScope.launch { appRepository.addSearchHistory(target) }

        job = viewModelScope.launch {
            repository.search(available, target).collect { event ->
                when (event) {
                    is SearchEvent.Started -> _ui.update { it.copy(sources = event.sources) }
                    is SearchEvent.Update -> _ui.update { state ->
                        val exact = normalize(target)
                        state.copy(
                            sources = event.sources,
                            hits = event.hits.sortedWith(
                                compareByDescending<AggregatedHit> { normalize(it.name) == exact }
                                    .thenByDescending { it.sourceCount }
                                    .thenBy { it.name },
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

    /** 输入联想，180ms 防抖；空输入立刻清空。 */
    fun suggest(text: String) {
        suggestJob?.cancel()
        if (text.isBlank()) {
            _ui.update { it.copy(suggestions = emptyList()) }
            return
        }
        suggestJob = viewModelScope.launch {
            delay(SUGGEST_DEBOUNCE_MS)
            val list = repository.suggestions(text)
            _ui.update { it.copy(suggestions = list) }
        }
    }

    fun selectSource(key: String?) {
        _ui.update { it.copy(selectedSource = key) }
    }

    fun setViewMode(mode: SearchViewMode) {
        _ui.update { it.copy(viewMode = mode) }
    }

    fun removeHistory(word: String) {
        viewModelScope.launch { appRepository.removeSearchHistory(word) }
    }

    fun clearHistory() {
        viewModelScope.launch { appRepository.clearSearchHistory() }
    }

    fun clear() {
        job?.cancel()
        suggestJob?.cancel()
        _ui.update {
            SearchUiState(history = it.history, hot = it.hot, viewMode = it.viewMode)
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
