package com.blinkbox.tv.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.blinkbox.tv.ui.components.AmbientBackground
import com.blinkbox.tv.ui.components.AppTopBar
import com.blinkbox.tv.ui.screens.CategoryScreen
import com.blinkbox.tv.ui.screens.DetailScreen
import com.blinkbox.tv.ui.screens.HomeScreen
import com.blinkbox.tv.ui.screens.LibraryScreen
import com.blinkbox.tv.ui.screens.LiveScreen
import com.blinkbox.tv.ui.screens.PlayerScreen
import com.blinkbox.tv.ui.screens.SearchScreen
import com.blinkbox.tv.ui.screens.SettingsScreen
import com.blinkbox.tv.ui.theme.accentColor

@Composable
fun BlinkBoxRoot(state: AppUiState, vm: AppViewModel) {
    val accent = accentColor(state.settings.accentIndex)
    val context = LocalContext.current

    LaunchedEffect(state.toast) {
        val message = state.toast ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        vm.consumeToast()
    }

    val screen = state.screen
    if (screen is AppScreen.Player) {
        PlayerScreen(
            request = screen.request,
            onExit = vm::exitPlayer,
            onProgress = vm::onPlaybackProgress,
        )
        return
    }

    BackHandler(enabled = screen !is AppScreen.Home) { vm.back() }

    Box(Modifier.fillMaxSize()) {
        AmbientBackground(accent = accent, motion = state.settings.ambientMotion)
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
        ) {
            AppTopBar(
                current = screen,
                siteName = state.home?.siteName,
                accent = accent,
                showBack = screen !is AppScreen.Home,
                onBack = vm::back,
                onHome = vm::goHome,
                onSearch = vm::openSearch,
                onLive = vm::openLive,
                onLibrary = vm::openLibrary,
                onSettings = vm::openSettings,
            )
            Box(Modifier.weight(1f)) {
                when (screen) {
                    AppScreen.Home -> HomeScreen(
                        state = state,
                        accent = accent,
                        onSiteSelected = vm::selectSite,
                        onCategory = { vm.openCategory(it.id, it.name) },
                        onItem = vm::openDetail,
                        onPlay = vm::openDetailAndPlay,
                        onRetry = vm::retryHome,
                    )
                    is AppScreen.Category -> CategoryScreen(
                        state = state,
                        screen = screen,
                        accent = accent,
                        onItem = vm::openDetail,
                        onLoadMore = vm::loadMoreCategory,
                        onRetry = vm::retryCategory,
                    )
                    is AppScreen.Detail -> DetailScreen(
                        state = state,
                        accent = accent,
                        onPlay = vm::playEpisode,
                        onSelectGroup = vm::selectGroup,
                        onToggleFavorite = {
                            state.detail?.item?.let(vm::toggleFavorite)
                        },
                        onRetry = vm::retryDetail,
                    )
                    AppScreen.Search -> SearchScreen(
                        state = state,
                        accent = accent,
                        onQueryChange = vm::setSearchQuery,
                        onSearch = vm::search,
                        onItem = vm::openDetail,
                    )
                    AppScreen.Live -> LiveScreen(
                        state = state,
                        accent = accent,
                        onPlay = vm::playLive,
                    )
                    AppScreen.Library -> LibraryScreen(
                        state = state,
                        accent = accent,
                        onItem = vm::openDetail,
                        onClearHistory = vm::clearHistory,
                    )
                    AppScreen.Settings -> SettingsScreen(
                        state = state,
                        accent = accent,
                        onApplyConfig = vm::applyConfig,
                        onUseDemo = { vm.applyConfig("") },
                        onAccentChange = vm::setAccent,
                        onGlassCommit = vm::setGlass,
                        onAmbientChange = vm::setAmbient,
                    )
                    is AppScreen.Player -> Unit
                }
            }
        }
    }
}
