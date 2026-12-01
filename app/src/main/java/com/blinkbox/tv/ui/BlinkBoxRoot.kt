package com.blinkbox.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.blinkbox.tv.data.AppRepository
import com.blinkbox.tv.data.BackupRepository
import com.blinkbox.tv.data.ConfigRepository
import com.blinkbox.tv.data.LiveRepository
import com.blinkbox.tv.data.PlaybackResolver
import com.blinkbox.tv.data.SearchRepository
import com.blinkbox.tv.data.SiteHealthStore
import com.blinkbox.tv.data.SpiderRepository
import com.blinkbox.tv.data.TvBoxApi
import com.blinkbox.tv.model.Episode
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.components.AmbientBackground
import com.blinkbox.tv.ui.components.BottomBar
import com.blinkbox.tv.ui.components.NavTab
import com.blinkbox.tv.ui.components.glass
import com.blinkbox.tv.ui.screens.CategoryScreen
import com.blinkbox.tv.ui.screens.DetailScreen
import com.blinkbox.tv.ui.screens.HomeScreen
import com.blinkbox.tv.ui.screens.LibraryScreen
import com.blinkbox.tv.ui.screens.LiveScreen
import com.blinkbox.tv.ui.screens.PlayerScreen
import com.blinkbox.tv.ui.screens.SearchScreen
import com.blinkbox.tv.ui.screens.SettingsScreen
import com.blinkbox.tv.ui.screens.WebSandboxScreen
import com.blinkbox.tv.ui.theme.BlinkText
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.delay

sealed interface Screen {
    data object Home : Screen
    data object Search : Screen
    data object Live : Screen
    data object Library : Screen
    data object Settings : Screen
    data class Category(val typeId: String, val title: String) : Screen
    data class Detail(val item: MediaItem) : Screen
    data class WebSandbox(val url: String) : Screen
    data class Player(
        val item: MediaItem,
        val episodes: List<Episode>,
        val index: Int,
        val startPositionMs: Long = 0L,
    ) : Screen
}

@Composable
fun BlinkBoxRoot(
    repository: AppRepository,
    api: TvBoxApi,
    searchRepository: SearchRepository,
    configRepository: ConfigRepository,
    health: SiteHealthStore,
    liveRepository: LiveRepository,
    playbackResolver: PlaybackResolver,
    backupRepository: BackupRepository,
    spiderRepository: SpiderRepository,
) {
    val vm: AppViewModel = viewModel(
        factory = AppViewModel.Factory(
            repository,
            api,
            searchRepository,
            configRepository,
            health,
            liveRepository,
            playbackResolver,
            backupRepository,
            spiderRepository,
        ),
    )
    val searchVm: SearchViewModel = viewModel(factory = SearchViewModel.Factory(searchRepository))
    val state by vm.ui.collectAsState()
    val searchState by searchVm.ui.collectAsState()
    val diagnostics by vm.diagnostics.collectAsState()
    val stack = remember { mutableStateListOf<Screen>(Screen.Home) }
    val current = stack.lastOrNull() ?: Screen.Home
    val hazeState = remember { HazeState() }

    fun push(screen: Screen) {
        stack.add(screen)
    }

    fun pop() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    fun goTab(tab: NavTab) {
        stack.clear()
        stack.add(
            when (tab) {
                NavTab.Home -> Screen.Home
                NavTab.Search -> Screen.Search
                NavTab.Live -> Screen.Live
                NavTab.Library -> Screen.Library
                NavTab.Settings -> Screen.Settings
            },
        )
    }

    BackHandler(enabled = stack.size > 1) { pop() }

    LaunchedEffect(state.message) {
        if (state.message != null) {
            delay(2600)
            vm.consumeMessage()
        }
    }

    LaunchedEffect(state.resume?.token) {
        val resume = state.resume ?: return@LaunchedEffect
        push(Screen.Player(resume.item, resume.episodes, resume.index, resume.positionMs))
        vm.consumeResume()
    }

    LaunchedEffect(current) {
        if (current is Screen.Live) vm.refreshLive()
    }

    if (current is Screen.Player) {
        PlayerScreen(
            item = current.item,
            episodes = current.episodes,
            initialIndex = current.index,
            startPositionMs = current.startPositionMs,
            onBack = { pop() },
            onSwitchSource = {
                if (current.item.siteKey != AppViewModel.WebSandboxSiteKey) {
                    pop()
                    vm.findSources()
                }
            },
            onError = { vm.recordPlayError(current.item.siteKey) },
            onResolve = { episode -> vm.resolvePlayback(current.item.siteKey, episode) },
            onProgress = { episode, position, duration ->
                vm.recordPlayback(current.item, episode.name, position, duration)
            },
        )
        return
    }

    AmbientBackground(
        wallpaper = state.settings.wallpaper,
        motion = state.settings.ambientMotion,
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .hazeSource(hazeState),
        ) {
            Box(Modifier.fillMaxSize()) {
                val isHome = current is Screen.Home
                val isSubPage = current is Screen.Category || current is Screen.Detail || current is Screen.WebSandbox
                val contentModifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = if (isHome) 0.dp else 36.dp,
                        bottom = when {
                            isHome -> 0.dp
                            isSubPage -> 24.dp
                            else -> 92.dp
                        },
                    )
                when (current) {
                    Screen.Home -> HomeScreen(
                        state = state,
                        onOpenDetail = { item ->
                            vm.openDetail(item)
                            push(Screen.Detail(item))
                        },
                        onOpenCategory = { typeId, title -> push(Screen.Category(typeId, title)) },
                        onOpenLive = { goTab(NavTab.Live) },
                        onOpenSearch = { goTab(NavTab.Search) },
                        onResume = { vm.resumeHistory(it) },
                        onSelectSite = { vm.selectSite(it) },
                        onRefresh = { vm.refreshHome() },
                        modifier = contentModifier,
                    )

                    Screen.Search -> SearchScreen(
                        state = searchState,
                        onSearch = { keyword -> searchVm.search(keyword, state.sites) },
                        onClear = { searchVm.clear() },
                        onOpenDetail = { item ->
                            vm.openDetail(item)
                            push(Screen.Detail(item))
                        },
                        modifier = contentModifier,
                    )

                    Screen.Live -> LiveScreen(
                        groups = state.liveGroups,
                        programs = state.livePrograms,
                        favorites = state.liveFavorites,
                        loading = state.liveLoading,
                        error = state.liveError,
                        onRetry = { vm.refreshLive(force = true) },
                        onToggleFavorite = { vm.toggleLiveFavorite(it) },
                        onPlay = { channel ->
                            push(
                                Screen.Player(
                                    item = MediaItem(
                                        id = "live-${channel.name}",
                                        name = channel.name,
                                        siteKey = "live",
                                        siteName = "直播",
                                        remarks = channel.group,
                                        artSeed = channel.artSeed,
                                    ),
                                    episodes = listOf(Episode(channel.name, channel.url, channel.group)),
                                    index = 0,
                                ),
                            )
                        },
                        modifier = contentModifier,
                    )

                    Screen.Library -> LibraryScreen(
                        state = state,
                        onOpenDetail = { item ->
                            vm.openDetail(item)
                            push(Screen.Detail(item))
                        },
                        onClearHistory = { vm.clearHistory() },
                        onClearFavorites = { vm.clearFavorites() },
                        modifier = contentModifier,
                    )

                    Screen.Settings -> SettingsScreen(
                        state = state,
                        onSaveConfig = { vm.saveConfigUrl(it) },
                        onRollbackConfig = { vm.rollbackConfig() },
                        onReloadConfig = { vm.loadConfig(state.settings.configUrl) },
                        onSaveWallpaper = { vm.saveWallpaper(it) },
                        onAccent = { vm.setAccent(it) },
                        onGlass = { vm.setGlassStrength(it) },
                        onMotion = { vm.setAmbientMotion(it) },
                        diagnostics = diagnostics,
                        onClearDiagnostics = { vm.clearDiagnostics() },
                        onOpenWeb = { push(Screen.WebSandbox(it)) },
                        onExportBackup = { vm.exportBackup(it) },
                        onImportBackup = { vm.importBackup(it) },
                        onSpider = { vm.setSpiderEnabled(it) },
                        onTestSpider = { vm.testCurrentSpiderSite() },
                        modifier = contentModifier,
                    )

                    is Screen.WebSandbox -> WebSandboxScreen(
                        initialUrl = current.url,
                        onBack = { pop() },
                        onPlay = { url, title ->
                            push(
                                Screen.Player(
                                    item = MediaItem(
                                        id = url,
                                        name = title.ifBlank { "网页视频" },
                                        siteKey = AppViewModel.WebSandboxSiteKey,
                                        siteName = "网页沙箱",
                                        artSeed = (url.hashCode() and 0x7fffffff) % 97,
                                    ),
                                    episodes = listOf(Episode("网页视频", url, "网页沙箱")),
                                    index = 0,
                                ),
                            )
                        },
                        modifier = contentModifier,
                    )

                    is Screen.Category -> CategoryScreen(
                        title = current.title,
                        typeId = current.typeId,
                        onOpenDetail = { item ->
                            vm.openDetail(item)
                            push(Screen.Detail(item))
                        },
                        onBack = { pop() },
                        loadPage = { typeId, page -> vm.loadCategory(typeId, page) },
                        modifier = contentModifier,
                    )

                    is Screen.Detail -> {
                        val detailItem = state.detail?.item ?: current.item
                        DetailScreen(
                            detail = state.detail,
                            loading = state.detailLoading,
                            error = state.detailError,
                            isFavorite = state.favorites.any {
                                it.siteKey == detailItem.siteKey && it.id == detailItem.id
                            },
                            sourceCandidates = state.sourceCandidates.filterNot {
                                it.siteKey == detailItem.siteKey && it.id == detailItem.id
                            },
                            sourceSearching = state.sourceSearching,
                            onFindSources = { vm.findSources() },
                            onSwitchSource = { vm.switchDetail(it) },
                            onRetry = { vm.openDetail(current.item) },
                            onToggleFavorite = { vm.toggleFavorite(detailItem) },
                            onPlay = { episodes, index ->
                                val episode = episodes.getOrNull(index)
                                val resume = state.history.firstOrNull {
                                    it.siteKey == detailItem.siteKey &&
                                        it.id == detailItem.id &&
                                        it.episodeName == episode?.name
                                }?.positionMs ?: 0L
                                push(Screen.Player(detailItem, episodes, index, resume))
                            },
                            onBack = { pop() },
                            modifier = contentModifier,
                        )
                    }

                    is Screen.Player -> Unit
                }
            }
        }

        val currentTab = when (current) {
            Screen.Home -> NavTab.Home
            Screen.Search -> NavTab.Search
            Screen.Live -> NavTab.Live
            Screen.Library -> NavTab.Library
            Screen.Settings -> NavTab.Settings
            else -> null
        }
        if (currentTab != null) {
            BottomBar(
                current = currentTab,
                hazeState = hazeState,
                strength = state.settings.glassStrength,
                modifier = Modifier.align(Alignment.BottomCenter),
                onSelect = { goTab(it) },
            )
        }

        AnimatedVisibility(
            visible = state.message != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (currentTab != null) 96.dp else 40.dp),
        ) {
            Box(
                Modifier
                    .glass(hazeState, state.settings.glassStrength, shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp))
                    .padding(horizontal = 26.dp, vertical = 14.dp),
            ) {
                androidx.compose.material3.Text(
                    text = state.message.orEmpty(),
                    color = BlinkText,
                    fontSize = 14.sp,
                )
            }
        }
    }
}
