package com.blinkbox.tv.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.blinkbox.tv.data.SearchRepository
import com.blinkbox.tv.model.AggregatedHit
import com.blinkbox.tv.model.SearchEvent
import com.blinkbox.tv.model.SiteConfig
import com.blinkbox.tv.model.SourcePhase
import com.blinkbox.tv.model.SourceState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val keyword: String = "",
    val running: Boolean = false,
    val finished: Boolean = false,
    val sources: List<SourceState> = emptyList(),
    val hits: List<AggregatedHit> = emptyList(),
    val error: String? = null,
) {
    val totalSites: Int get() = sources.size
    val finishedSites: Int get() = sources.count { it.phase == SourcePhase.Done || it.phase == SourcePhase.Failed }
}

class SearchViewModel(
    private val repository: SearchRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(SearchUiState())
    val ui: StateFlow<SearchUiState> = _ui.asStateFlow()

    private var job: Job? = null

    fun search(keyword: String, sites: List<SiteConfig>) {
        val target = keyword.trim()
        if (target.isBlank()) return
        job?.cancel()

        val available = sites.filter {
            it.searchable && it.api.isNotBlank() && (it.isWebApi || it.isSpider)
        }
        if (available.isEmpty()) {
            _ui.value = SearchUiState(
                keyword = target,
                finished = true,
                error = "没有可搜索的站点，请先在设置中配置接口",
                sources = sites.map { SourceState(it.key, it.name, SourcePhase.Failed, message = "未启用") },
            )
            return
        }

        _ui.value = SearchUiState(keyword = target, running = true)
        job = viewModelScope.launch {
            repository.search(available, target).collect { event ->
                when (event) {
                    is SearchEvent.Started -> _ui.update { it.copy(sources = event.sources) }
                    is SearchEvent.Update -> _ui.update {
                        it.copy(
                            sources = event.sources,
                            hits = event.hits,
                        )
                    }
                    is SearchEvent.Finished -> _ui.update { state ->
                        val allFailed = state.sources.isNotEmpty() && state.sources.all { it.phase == SourcePhase.Failed }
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

    fun clear() {
        job?.cancel()
        _ui.value = SearchUiState()
    }

    class Factory(
        private val repository: SearchRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            SearchViewModel(repository) as T
    }
}
