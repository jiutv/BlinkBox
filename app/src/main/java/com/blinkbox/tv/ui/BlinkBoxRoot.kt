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
import com.blinkbox.tv.ui.screens.HomeChannel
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
    data class WebSandbox(val url: String) : Screen
    data class Player(
        val item: MediaItem,
        val episodes: List<Episode>,
        val index: Int,
        val startPositionMs: Long = 0L,
        val detailForUi: com.blinkbox.tv.model.MediaDetail? = null,
    ) : Screen
}

private data class PendingPlayer(val startIndex: Int, val startMs: Long)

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
    // 只保留一个待进入的播放请求：openDetail 会取消上一次请求，不会并发
    var pendingPlayer by remember { mutableStateOf<PendingPlayer?>(null) }
    // 首页频道状态放在这里：进详情再返回时仍停留在原来的分类频道
    var homeChannel by remember { mutableStateOf<HomeChannel>(HomeChannel.Main) }
    // 从首页空状态点「去配置」时，进设置页自动展开接口配置卡片
    var autoExpandConfig by remember { mutableStateOf(false) }

    fun push(screen: Screen) {
        stack.add(screen)
    }

    fun pop() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    fun goTab(tab: NavTab) {
        autoExpandConfig = false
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

    // 统一的"点影片 → 拉详情 → 进播放器"流程
    fun openPlayerFromItem(item: MediaItem, startIndex: Int = 0, startMs: Long = 0L) {
        pendingPlayer = PendingPlayer(startIndex, startMs)
        vm.openDetail(item)
    }

    // 非首页时，系统返回键直接回到首页
    BackHandler(enabled = current !is Screen.Home) {
        stack.clear()
        stack.add(Screen.Home)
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

    // 异步把 openDetail 的结果 → push PlayerScreen
    LaunchedEffect(state.detailToken) {
        val detail = state.detail ?: return@LaunchedEffect
        // msearch: 会把番剧映射到别的站点，detail.item.id 与点击时的 id 不同，因此不按 id 匹配
        val pending = pendingPlayer ?: return@LaunchedEffect
        pendingPlayer = null
        if (detail.episodes.isEmpty()) {
            vm.notify("《${detail.item.name}》暂无可用剧集")
            return@LaunchedEffect
        }
        push(
            Screen.Player(
                item = detail.item,
                episodes = detail.episodes,
                index = pending.startIndex,
                startPositionMs = pending.startMs,
                detailForUi = detail,
            ),
        )
    }

    // 详情失败时清掉等待中的点击，避免残留
    LaunchedEffect(state.detailError) {
        if (state.detailError != null) {
            pendingPlayer = null
        }
    }

    LaunchedEffect(current) {
        if (current is Screen.Live) vm.refreshLive()
    }

    if (current is Screen.Player) {
        val detailItem = state.detail?.item ?: current.item
        PlayerScreen(
            item = current.item,
            detail = current.detailForUi ?: state.detail,
            isFavorite = state.favorites.any {
                it.siteKey == detailItem.siteKey && it.id == detailItem.id
            },
            sourceCandidates = state.sourceCandidates.filterNot {
                it.siteKey == detailItem.siteKey && it.id == detailItem.id
            },
            sourceSearching = state.sourceSearching,
            initialIndex = current.index,
            startPositionMs = current.startPositionMs,
            onBack = { pop() },
            onToggleFavorite = { vm.toggleFavorite(detailItem) },
            onFindSources = { vm.findSources() },
            onSwitchSource = { candidate ->
                vm.switchDetail(candidate)
                // 重新拉 detail 后自动 push 新 PlayerScreen
                openPlayerFromItem(candidate)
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
                val isSubPage = current is Screen.WebSandbox
                val contentModifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = if (isHome) 0.dp else 36.dp,
                        bottom = when {
                            isHome -> 0.dp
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
                        onResume = { vm.resumeHistory(it) },
                        onSelectSite = {
                            homeChannel = HomeChannel.Main
                            vm.selectSite(it)
                        },
                        onRefresh = { vm.refreshHome() },
                        onOpenConfig = {
                            goTab(NavTab.Settings)
                            autoExpandConfig = true
                        },
                        hazeState = hazeState,
                        glassStrength = state.settings.glassStrength,
                        modifier = contentModifier,
                    )

                    Screen.Search -> SearchScreen(
                        state = searchState,
                        onSearch = { keyword -> searchVm.search(keyword, state.sites) },
                        onQueryChange = { searchVm.suggest(it) },
                        onSelectSource = { searchVm.selectSource(it) },
                        onViewMode = { searchVm.setViewMode(it) },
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
                        onClearHistory = { vm.clearHistory() },
                        onClearFavorites = { vm.clearFavorites() },
                        onRemoveHistory = { entry -> vm.removeHistory(entry.siteKey, entry.id) },
                        onRemoveFavorite = { favorite -> vm.removeFavorite(favorite.siteKey, favorite.id) },
                        modifier = contentModifier,
                    )

                    Screen.Settings -> SettingsScreen(
                        state = state,
                        onSaveConfig = { vm.saveConfigUrl(it) },
                        onSelectConfigLine = { vm.selectConfigLine(it) },
                        onRollbackConfig = { vm.rollbackConfig() },
                        onReloadConfig = { vm.loadConfig(state.settings.configUrl) },
                        onSaveWallpaper = { vm.saveWallpaper(it) },
                        onAccent = { vm.setAccent(it) },
                        onCustomAccentPrimary = { vm.setCustomAccentPrimary(it) },
                        onCustomHarmony = { vm.setCustomHarmony(it) },
                        onGlass = { vm.setGlassStrength(it) },
                        onMotion = { vm.setAmbientMotion(it) },
                        onDoh = { vm.setDohEnabled(it) },
                        onFilterAds = { vm.setFilterAds(it) },
                        diagnostics = diagnostics,
                        onClearDiagnostics = { vm.clearDiagnostics() },
                        onOpenWeb = { push(Screen.WebSandbox(it)) },
                        onExportBackup = { vm.exportBackup(it) },
                        onImportBackup = { vm.importBackup(it) },
                        expandConfig = autoExpandConfig,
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
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 16.dp, end = 16.dp)
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp),
                onSelect = { goTab(it) },
            )
        }

        // 点击影片后立刻给反馈；超过 350ms 才出现，避免快源闪烁
        var showOpening by remember { mutableStateOf(false) }
        LaunchedEffect(pendingPlayer, state.detailLoading) {
            if (pendingPlayer != null && state.detailLoading) {
                delay(350)
                showOpening = true
            } else {
                showOpening = false
            }
        }
        if (showOpening) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0x66000000)),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .glass(
                            hazeState,
                            state.settings.glassStrength,
                            shape = RoundedCornerShape(22.dp),
                            accent = com.blinkbox.tv.ui.theme.LocalAccent.current.primary,
                        )
                        .padding(horizontal = 22.dp, vertical = 16.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = com.blinkbox.tv.ui.theme.LocalAccent.current.primary,
                            strokeWidth = 2.dp,
                        )
                        Text(
                            text = if (state.sourceSearching) "正在查找可用片源…" else "正在打开…",
                            color = BlinkText,
                            fontSize = 14.sp,
                        )
                    }
                }
            }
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
                    )
                    .padding(horizontal = 26.dp, vertical = 14.dp),
            ) {
                androidx.compose.material3.Text(
                    text = state.message.orEmpty(),
                    color = com.blinkbox.tv.ui.theme.BlinkText,
                    fontSize = 14.sp,
                )
            }
        }
    }
}
