package com.github.tvbox.osc.base

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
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

    override fun init() {
        PosterLoader.applyMemoryBudget()
        UiPrefs.shared.refresh()
        findViewById<ComposeView>(R.id.compose_view).setContent {
            TvBoxTheme {
                val prefs = UiPrefs.shared
                val customWallpaper = remember(prefs.bgMode) {
                    prefs.bgMode == 1 && File(filesDir, "wp").exists()
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    if (!customWallpaper) ThemeBackdrop()
                    Content()
                }
            }
        }
    }

    @Composable
    protected abstract fun Content()
}
