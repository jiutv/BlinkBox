package com.github.tvbox.osc.ui.activity

import android.content.Intent
import androidx.compose.runtime.Composable
import com.github.tvbox.osc.base.ComposeActivity

/**
 * 收藏已并入 [RecordActivity]，保留该类做入口重定向。
 */
class CollectActivity : ComposeActivity() {

    override fun init() {
        startActivity(
            Intent(this, RecordActivity::class.java)
                .putExtra(RecordActivity.EXTRA_TAB, RecordActivity.TAB_COLLECT)
        )
        finish()
    }

    @Composable
    override fun Content() {
    }
}
