package com.github.tvbox.osc.base

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import com.github.tvbox.osc.R
import com.github.tvbox.osc.ui.theme.ThemeBackdrop
import com.github.tvbox.osc.ui.theme.TvBoxTheme
import com.github.tvbox.osc.ui.theme.UiPrefs
import com.github.tvbox.osc.util.PosterLoader
import java.io.File

/**
 * Compose 页面基类：承载 Material3 主题与主题背景，子类只需要实现 [Content]。
 */
abstract class ComposeActivity : BaseActivity() {

    override fun getLayoutResID(): Int = R.layout.activity_compose

    /** 非播放器页面默认让背景延伸到系统栏下方 */
    protected open fun edgeToEdge(): Boolean = true

    /** 为 true 时页面内容也延伸到系统导航栏下方（页面自行用 navigationBarsPadding 保护底部控件） */
    protected open fun extendBehindNavigationBar(): Boolean = false

    override fun useTransparentSystemBars(): Boolean = edgeToEdge()

    override fun init() {
        PosterLoader.applyMemoryBudget()
        UiPrefs.shared.refresh()
        val edge = edgeToEdge()
        if (edge) {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
        }
        findViewById<ComposeView>(R.id.compose_view).setContent {
            TvBoxTheme {
                val prefs = UiPrefs.shared
                val customWallpaper = remember(prefs.bgMode) {
                    prefs.bgMode == 1 && File(filesDir, "wp").exists()
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    if (!customWallpaper) ThemeBackdrop()
                    if (edge) {
                        val safeModifier = if (extendBehindNavigationBar()) {
                            Modifier
                                .fillMaxSize()
                                .windowInsetsPadding(
                                    WindowInsets.systemBars.only(
                                        WindowInsetsSides.Horizontal + WindowInsetsSides.Top
                                    )
                                )
                        } else {
                            Modifier
                                .fillMaxSize()
                                .windowInsetsPadding(WindowInsets.systemBars)
                        }
                        Box(modifier = safeModifier) {
                            Content()
                        }
                    } else {
                        Content()
                    }
                }
            }
        }
    }

    @Composable
    protected abstract fun Content()
}
