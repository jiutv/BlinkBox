package com.blinkbox.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.blinkbox.tv.ui.screens.ConfigManagementScreen
import com.blinkbox.tv.ui.screens.HomeChannel
import com.blinkbox.tv.ui.screens.HomeScreen
import com.blinkbox.tv.ui.screens.LibraryScreen
import com.blinkbox.tv.ui.screens.LiveScreen
import com.blinkbox.tv.ui.screens.PlayerScreen
import com.blinkbox.tv.ui.screens.SearchScreen
import com.blinkbox.tv.ui.screens.SettingsScreen
import com.blinkbox.tv.ui.screens.WebSandboxScreen
import com.blinkbox.tv.ui.theme.BlinkTheme
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.delay

sealed interface Screen {
    data object Home : Screen
    data object Search : Screen
    data object Live : Screen
    data object Library : Screen
    data object Settings : Screen
    data object ConfigManagement : Screen
    data class WebSandbox(val url: String) : Screen
    data class Player(
        val item: MediaItem,
        val episodes: List<Episode>,
        val index: Int,
        val startPositionMs: Long = 0L,
        val detailForUi: com.blinkbox.tv.model.MediaDetail? = null,
        /** 换源时用于在新源里定位同一集（按集名匹配）。 */
        val preferredEpisodeName: String? = null,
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
    val searchVm: SearchViewModel = viewModel(
        factory = SearchViewModel.Factory(searchRepository, repository),
    )
    val state by vm.ui.collectAsState()
    val searchState by searchVm.ui.collectAsState()
    val diagnostics by vm.diagnostics.collectAsState()
    val stack = remember { mutableStateListOf<Screen>(Screen.Home) }
    val current = stack.lastOrNull() ?: Screen.Home
    val hazeState = remember { HazeState() }
    // 首页频道状态放在这里：进详情再返回时仍停留在原来的分类频道
    var homeChannel by remember { mutableStateOf<HomeChannel>(HomeChannel.Main) }
    // 自动换源前保存原播放页，候选全部失败时回滚，避免用户被困在坏片源里
    var autoFallbackOrigin by remember { mutableStateOf<Screen.Player?>(null) }

    fun push(screen: Screen) {
        stack.add(screen)
    }

    fun pop() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    // 返回上一层；没有上一层时才回首页
    fun back() {
        if (stack.size > 1) {
            stack.removeAt(stack.lastIndex)
        } else {
            stack[0] = Screen.Home
        }
    }

    fun goTab(tab: NavTab) {
        autoFallbackOrigin = null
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

    // 点影片立刻进播放页，详情在播放页内部异步加载；豆瓣条目直接去搜索页
    fun openPlayerFromItem(item: MediaItem, startIndex: Int = 0, startMs: Long = 0L) {
        if (item.id.startsWith("msearch:", ignoreCase = true)) {
            searchVm.search(item.name, state.sites)
            if (current !is Screen.Search) push(Screen.Search)
            return
        }
        // 进播放页前暂停后台搜索，把 :spider 车道让给详情/播放请求；返回搜索页时自动续搜
        searchVm.pauseSearch()
        // 新的播放会话：清空上一次自动换源的尝试记录
        vm.resetAutoFailover()
        autoFallbackOrigin = null
        push(
            Screen.Player(
                item = item,
                episodes = emptyList(),
                index = startIndex,
                startPositionMs = startMs,
                detailForUi = null,
            ),
        )
        vm.openDetail(item)
    }

    /**
     * 播放页内换源：替换当前播放页而不是再压一层，并保留当前集与播放进度。
     * 避免返回时又回到旧源重新起播。
     */
    fun switchPlayerSource(
        item: MediaItem,
        episodeName: String?,
        episodeIndex: Int,
        positionMs: Long,
        auto: Boolean = false,
    ) {
        // 手动选源时清空自动换源记录；自动换源则保留，避免在多源之间来回跳
        if (!auto) {
            vm.resetAutoFailover()
            autoFallbackOrigin = null
        } else {
            val origin = autoFallbackOrigin
            autoFallbackOrigin = if (origin == null) {
                (stack.lastOrNull() as? Screen.Player)
                    ?.copy(startPositionMs = positionMs.coerceAtLeast(0L))
            } else {
                origin.copy(startPositionMs = positionMs.coerceAtLeast(0L))
            }
        }
        val top = stack.lastOrNull()
        if (top is Screen.Player) {
            stack[stack.lastIndex] = Screen.Player(
                item = item,
                episodes = emptyList(),
                index = episodeIndex.coerceAtLeast(0),
                startPositionMs = positionMs.coerceAtLeast(0L),
                detailForUi = null,
                preferredEpisodeName = episodeName,
            )
        } else {
            push(
                Screen.Player(
                    item = item,
                    episodes = emptyList(),
                    index = episodeIndex.coerceAtLeast(0),
                    startPositionMs = positionMs.coerceAtLeast(0L),
                    preferredEpisodeName = episodeName,
                ),
            )
        }
        vm.openDetail(item)
    }

    // 系统返回键：首页分类先回主页；其他页面先回上一层，没有上一层再回首页
    BackHandler(enabled = current !is Screen.Home || homeChannel != HomeChannel.Main) {
        if (current is Screen.Home && homeChannel != HomeChannel.Main) {
            homeChannel = HomeChannel.Main
        } else {
            back()
        }
    }

    // 离开搜索页后（栈里已没有搜索页）清空上一次的搜索内容，再次进入是干净页面
    var lastScreen by remember { mutableStateOf<Screen?>(null) }
    LaunchedEffect(current) {
        val previous = lastScreen
        lastScreen = current
        if (previous is Screen.Search && stack.none { it is Screen.Search }) {
            searchVm.clear()
        }
    }

    LaunchedEffect(state.message) {
        if (state.message != null) {
            delay(2600)
            vm.consumeMessage()
        }
    }

    LaunchedEffect(state.resume?.token) {
        val resume = state.resume ?: return@LaunchedEffect
        push(
            Screen.Player(
                item = resume.item,
                episodes = resume.episodes,
                index = resume.index,
                startPositionMs = resume.positionMs,
                detailForUi = state.detail,
            ),
        )
        vm.consumeResume()
    }

    // 自动跨站换源：替换当前播放页，保留集名和进度
    LaunchedEffect(state.autoSwitch?.token) {
        val target = state.autoSwitch ?: return@LaunchedEffect
        vm.consumeAutoSwitch()
        // 用户已经退出播放页时不再强推新片源
        if (stack.lastOrNull() !is Screen.Player) return@LaunchedEffect
        switchPlayerSource(
            item = target.item,
            episodeName = target.episodeName,
            episodeIndex = target.episodeIndex,
            positionMs = target.positionMs,
            auto = true,
        )
    }

    // 自动换源候选全部失败：回到原播放页并暂停自动换源，等用户手动重试/换源
    LaunchedEffect(state.autoSourceExhausted) {
        if (!state.autoSourceExhausted) return@LaunchedEffect
        val origin = autoFallbackOrigin ?: return@LaunchedEffect
        autoFallbackOrigin = null
        val top = stack.lastOrNull() as? Screen.Player ?: return@LaunchedEffect
        stack[stack.lastIndex] = origin.copy(
            startPositionMs = maxOf(top.startPositionMs, origin.startPositionMs),
        )
        vm.pauseAutoFailover()
        vm.openDetail(origin.item)
    }

    // 详情加载完成后更新当前播放页（不额外 push，避免点开后还要等一层）
    LaunchedEffect(state.detailToken) {
        val detail = state.detail ?: return@LaunchedEffect
        val top = stack.lastOrNull() as? Screen.Player ?: return@LaunchedEffect
        stack[stack.lastIndex] = top.copy(
            item = detail.item,
            episodes = detail.episodes,
            detailForUi = detail,
        )
    }

    LaunchedEffect(current) {
        when (current) {
            is Screen.Live -> vm.refreshLive()
            is Screen.Search -> searchVm.resumeSearch(state.sites)
            else -> Unit
        }
    }

    if (current is Screen.Player) {
        val detailItem = current.detailForUi?.item ?: current.item
        // 按内容 key 重建播放器：换源后使用全新的 ExoPlayer，旧实例随旧组合一起释放
        key(current.item.siteKey, current.item.id) {
            PlayerScreen(
                item = current.item,
                detail = current.detailForUi ?: state.detail?.takeIf {
                    it.item.siteKey == current.item.siteKey && it.item.id == current.item.id
                },
                detailError = state.detailError,
                siteBaseUrl = state.sites.firstOrNull { it.key == current.item.siteKey }?.api,
                isFavorite = state.favorites.any {
                    it.siteKey == detailItem.siteKey && it.id == detailItem.id
                },
                sourceCandidates = state.sourceCandidates.filterNot {
                    it.siteKey == detailItem.siteKey && it.id == detailItem.id
                },
                sourceSearching = state.sourceSearching,
                initialIndex = current.index,
                startPositionMs = current.startPositionMs,
                fallbackEpisodes = current.episodes,
                preferredEpisodeName = current.preferredEpisodeName,
                resumeEntry = state.history.firstOrNull {
                    it.siteKey == detailItem.siteKey && it.id == detailItem.id
                },
                playerKernel = state.settings.playerKernel,
                themeMode = state.settings.playerTheme,
                onBack = { pop() },
                onToggleFavorite = { vm.toggleFavorite(detailItem) },
                onFindSources = { vm.findSources() },
                onRetryDetail = { vm.openDetail(current.item) },
                onSwitchSource = { candidate, episodeName, episodeIndex, positionMs ->
                    switchPlayerSource(candidate, episodeName, episodeIndex, positionMs)
                },
                onError = { vm.recordPlayError(current.item.siteKey) },
                onResolve = { episode -> vm.resolvePlayback(current.item.siteKey, episode) },
                onProgress = { episode, position, duration ->
                    vm.recordPlayback(current.item, episode.name, position, duration)
                },
                onAutoSwitchSource = { episodeName, episodeIndex, positionMs ->
                    vm.autoSwitchSource(current.item, episodeName, episodeIndex, positionMs)
                },
                autoSourceExhausted = state.autoSourceExhausted,
                autoSwitchEnabled = state.settings.autoSwitchSource && !state.autoFailoverPaused,
                onResetAutoFailover = { vm.resetAutoFailover() },
            )
        }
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
                val isSubPage = current is Screen.WebSandbox
                val contentModifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = if (isHome) 0.dp else 36.dp,
                        bottom = when {
                            isHome -> 0.dp
                            current is Screen.Search -> 24.dp
                            isSubPage -> 24.dp
                            else -> 68.dp
                        },
                    )
                when (current) {
                    Screen.Home -> HomeScreen(
                        state = state,
                        channel = homeChannel,
                        onChannelChange = { homeChannel = it },
                        loadCategoryPage = { typeId, page, extend ->
                            vm.loadCategoryPage(typeId, page, extend)
                        },
                        onOpenDetail = { item -> openPlayerFromItem(item) },
                        onOpenLive = { goTab(NavTab.Live) },
                        onOpenSearch = { goTab(NavTab.Search) },
                        onSelectSite = {
                            homeChannel = HomeChannel.Main
                            vm.selectSite(it)
                        },
                        onRefresh = { vm.refreshHome() },
                        onOpenConfig = { push(Screen.ConfigManagement) },
                        hazeState = hazeState,
                        glassStrength = state.settings.glassStrength,
                        modifier = contentModifier,
                    )

                    Screen.Search -> SearchScreen(
                        state = searchState,
                        sites = state.sites,
                        enabledSources = searchState.enabledSources,
                        onToggleSource = { key -> searchVm.toggleSearchSource(key, state.sites) },
                        onResetSources = { searchVm.selectAllSearchSources() },
                        onBack = { back() },
                        onSearch = { keyword -> searchVm.search(keyword, state.sites) },
                        onQueryChange = { searchVm.suggest(it) },
                        onSelectSource = { searchVm.selectSource(it) },
                        onViewMode = { searchVm.setViewMode(it) },
                        onExactOnly = { searchVm.setExactOnly(it) },
                        onRemoveHistory = { searchVm.removeHistory(it) },
                        onClearHistory = { searchVm.clearHistory() },
                        onOpenDetail = { item -> openPlayerFromItem(item) },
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
                            val urls = channel.urls.ifEmpty { listOf(channel.url) }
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
                                    episodes = urls.mapIndexed { index, url ->
                                        Episode(
                                            if (urls.size > 1) "线路${index + 1}" else channel.name,
                                            url,
                                            channel.group,
                                        )
                                    },
                                    index = 0,
                                ),
                            )
                        },
                        modifier = contentModifier,
                    )

                    Screen.Library -> LibraryScreen(
                        state = state,
                        onOpenDetail = { item -> openPlayerFromItem(item) },
                        onResumeHistory = { entry -> vm.resumeHistory(entry) },
                        onClearHistory = { vm.clearHistory() },
                        onClearFavorites = { vm.clearFavorites() },
                        onRemoveHistoryBatch = { entries -> vm.removeHistory(entries) },
                        onRemoveFavoritesBatch = { items -> vm.removeFavorites(items) },
                        modifier = contentModifier,
                    )

                    Screen.Settings -> SettingsScreen(
                        state = state,
                        onSaveWallpaper = { vm.saveWallpaper(it) },
                        onAccent = { vm.setAccent(it) },
                        onCustomAccentPrimary = { vm.setCustomAccentPrimary(it) },
                        onCustomHarmony = { vm.setCustomHarmony(it) },
                        onGlass = { vm.setGlassStrength(it) },
                        onMotion = { vm.setAmbientMotion(it) },
                        onDoh = { vm.setDohEnabled(it) },
                        onFilterAds = { vm.setFilterAds(it) },
                        onPlayerKernel = { vm.setPlayerKernel(it) },
                        onPlayerTheme = { vm.setPlayerTheme(it) },
                        onAutoSwitchSource = { vm.setAutoSwitchSource(it) },
                        diagnostics = diagnostics,
                        onClearDiagnostics = { vm.clearDiagnostics() },
                        onOpenWeb = { push(Screen.WebSandbox(it)) },
                        onExportBackup = { vm.exportBackup(it) },
                        onImportBackup = { vm.importBackup(it) },
                        onOpenConfigManagement = { push(Screen.ConfigManagement) },
                        modifier = contentModifier,
                    )

                    Screen.ConfigManagement -> ConfigManagementScreen(
                        sources = state.settings.sources,
                        onSave = { sources -> vm.updateConfigSources(sources) },
                        onBack = { pop() },
                        loading = state.configLoading,
                        message = state.configMessage,
                        depotLines = state.config.depotLines,
                        activeLineUrl = state.config.activeLineUrl,
                        hasRollback = state.hasRollback,
                        spiderAvailable = state.sites.any { it.isSpider },
                        onSelectLine = { vm.selectConfigLine(it) },
                        onRollback = { vm.rollbackConfig() },
                        onTestSpider = { vm.testCurrentSpiderSite() },
                        onExportSources = { vm.exportSources(it) },
                        onImportSources = { vm.importSources(it) },
                        onRetry = { vm.reloadSources() },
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

                    is Screen.Player -> Unit // PlayerScreen 在 if(current is Screen.Player) 块单独渲染
                }
            }
        }

        // 搜索页隐藏底部导航，让结果区占满
        val currentTab = when (current) {
            Screen.Home -> NavTab.Home
            Screen.Live -> NavTab.Live
            Screen.Library -> NavTab.Library
            Screen.Settings -> NavTab.Settings
            Screen.ConfigManagement -> NavTab.Settings
            else -> null
        }
        if (currentTab != null) {
            BottomBar(
                current = currentTab,
                hazeState = hazeState,
                strength = state.settings.glassStrength,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 16.dp, end = 16.dp)
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp),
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
            val accent = com.blinkbox.tv.ui.theme.LocalAccent.current
            Box(
                Modifier
                    .glass(
                        hazeState,
                        state.settings.glassStrength,
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
                        accent = accent.primary,
                        dark = BlinkTheme.colors.isDark,
                    )
                    .padding(horizontal = 26.dp, vertical = 14.dp),
            ) {
                androidx.compose.material3.Text(
                    text = state.message.orEmpty(),
                    color = BlinkTheme.colors.text,
                    fontSize = 14.sp,
                )
            }
        }
    }
}
