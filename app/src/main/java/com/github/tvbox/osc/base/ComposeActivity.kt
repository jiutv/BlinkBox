package com.github.tvbox.osc.base

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import com.github.tvbox.osc.R
import com.github.tvbox.osc.ui.theme.TvBoxTheme
import com.github.tvbox.osc.ui.theme.UiPrefs
import com.github.tvbox.osc.util.PosterLoader

/**
 * Compose 页面基类：承载 Material3 主题，子类只需要实现 [Content]。
 */
abstract class ComposeActivity : BaseActivity() {

    override fun getLayoutResID(): Int = R.layout.activity_compose

    override fun init() {
        PosterLoader.applyMemoryBudget()
        UiPrefs.shared.refresh()
        findViewById<ComposeView>(R.id.compose_view).setContent {
            TvBoxTheme {
                Content()
            }
        }
    }

    @Composable
    protected abstract fun Content()
}
