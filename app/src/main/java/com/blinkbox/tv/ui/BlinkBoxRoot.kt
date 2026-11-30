package com.blinkbox.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.blinkbox.tv.ui.components.AmbientBackdrop
import com.blinkbox.tv.ui.components.NavTab
import com.blinkbox.tv.ui.components.TopBar
import com.blinkbox.tv.ui.screens.CategoryScreen
import com.blinkbox.tv.ui.screens.DetailScreen
import com.blinkbox.tv.ui.screens.HomeScreen
import com.blinkbox.tv.ui.screens.LibraryScreen
import com.blinkbox.tv.ui.screens.LiveScreen
import com.blinkbox.tv.ui.screens.PlayerScreen
import com.blinkbox.tv.ui.screens.SearchScreen
import com.blinkbox.tv.ui.screens.SettingsScreen
import com.blinkbox.tv.ui.theme.BlinkBoxTheme

@Composable
fun BlinkBoxRoot(viewModel: AppViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    val route by viewModel.route.collectAsState()

    BlinkBoxTheme(
        accentIndex = state.settings.accentIndex,
        glassStrength = state.settings.glassStrength,
    ) {
        val tabs = remember {
            listOf(
                NavTab("home", "首页", Icons.Rounded.Home),
                NavTab("category", "分类", Icons.Rounded.GridView),
                NavTab("search", "搜索", Icons.Rounded.Search),
                NavTab("live", "直播", Icons.Rounded.LiveTv),
                NavTab("library", "收藏", Icons.Rounded.FavoriteBorder),
                NavTab("settings", "设置", Icons.Rounded.Settings),
            )
        }
        val currentTab = when (route) {
            Route.Home -> "home"
            Route.Category -> "category"
            Route.Search -> "search"
            Route.Live -> "live"
            Route.Library -> "library"
            Route.Settings -> "settings"
            else -> ""
        }

        BackHandler(enabled = route != Route.Home) {
            viewModel.back()
        }

        Box(Modifier.fillMaxSize()) {
            AmbientBackdrop(seed = state.settings.accentIndex)
            if (route == Route.Player) {
                PlayerScreen(
                    playback = state.playback,
                    onSelectEpisode = viewModel::selectEpisode,
                    onProgress = viewModel::recordProgress,
                    onBack = { viewModel.back() },
                )
            } else {
                Column(Modifier.fillMaxSize()) {
                    TopBar(
                        tabs = tabs,
                        current = currentTab,
                        onSelect = viewModel::selectTab,
                        statusText = when {
                            state.demoMode -> "演示模式"
                            state.site != null -> "站点 · ${state.site?.name}"
                            else -> "未连接配置源"
                        },
                    )
                    Box(Modifier.weight(1f)) {
                        when (route) {
                            Route.Home -> HomeScreen(
                                state = state,
                                onOpenDetail = viewModel::openDetail,
                                onOpenCategory = { viewModel.selectTab("category") },
                                onOpenSearch = { viewModel.selectTab("search") },
                                onOpenLive = { viewModel.selectTab("live") },
                                onOpenLibrary = { viewModel.selectTab("library") },
                            )
                            Route.Category -> CategoryScreen(
                                state = state,
                                onSelectCategory = viewModel::selectCategory,
                                onItemClick = viewModel::openDetail,
                                onLoadMore = viewModel::loadMoreCategory,
                            )
                            Route.Search -> SearchScreen(
                                state = state,
                                onSearch = viewModel::search,
                                onItemClick = viewModel::openDetail,
                            )
                            Route.Live -> LiveScreen(
                                state = state,
                                onPlay = viewModel::playLive,
                            )
                            Route.Library -> LibraryScreen(
                                state = state,
                                onItemClick = viewModel::openDetail,
                            )
                            Route.Settings -> SettingsScreen(
                                state = state,
                                onApplyConfig = viewModel::applyConfigUrl,
                                onSettingsChange = viewModel::updateSettings,
                                onClearHistory = viewModel::clearHistory,
                                onClearFavorites = viewModel::clearFavorites,
                            )
                            Route.Detail -> {
                                val detail = state.detail
                                DetailScreen(
                                    detail = detail,
                                    loading = state.loadingDetail,
                                    favorite = detail?.item?.let {
                                        state.favoriteKeys.contains("${it.siteKey}_${it.id}")
                                    } ?: false,
                                    onPlay = viewModel::playVod,
                                    onToggleFavorite = viewModel::toggleFavorite,
                                )
                            }
                            Route.Player -> Unit
                        }
                    }
                }
            }
            state.notice?.let { notice ->
                Text(
                    text = notice,
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 26.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .clickable { viewModel.dismissNotice() }
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                )
            }
        }
    }
}
