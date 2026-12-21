package com.github.tvbox.osc.drama

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.base.ComposeActivity
import com.github.tvbox.osc.ui.component.BlinkBackButton
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.util.LOG
import dev.openhongguo.OpenhongguoClient
import kotlinx.coroutines.runBlocking

/**
 * 短剧接口自检页（开发用，可随时删除）。
 *
 * 目的：只验证「SDK 还能不能用」这一条链路——
 * 匿名设备注册 → 搜索 → 取分集 → 取播放地址。
 * 走通之后再决定是否投入正式的短剧模块 UI。
 */
class DramaSpikeActivity : ComposeActivity() {

    private var probeText by mutableStateOf("准备中…")

    override fun init() {
        super.init()
        runProbe()
    }

    private fun runProbe() {
        probeText = "正在请求…"
        Thread {
            val sb = StringBuilder()
            try {
                val client = OpenhongguoClient.create(this)
                sb.append("客户端创建成功\n")

                val page = runBlocking { client.search(KEYWORD) }
                sb.append("搜索「").append(KEYWORD).append("」命中 ").append(page.items.size).append(" 部\n")
                val series = page.items.firstOrNull()
                if (series == null) {
                    sb.append("没有搜索结果，接口可能已变更\n")
                } else {
                    sb.append("示例短剧：").append(series.title).append(" (").append(series.id).append(")\n")

                    val episodes = runBlocking { client.listEpisodes(series.id) }
                    sb.append("分集数量：").append(episodes.items.size).append("\n")
                    var resolved = false
                    // 前 3 集 × 每集最多 3 次，失败就换匿名设备再试：
                    // 全是空 → 接口失效；换设备后能拿到 → 只是设备被风控
                    for ((epIndex, episode) in episodes.items.take(3).withIndex()) {
                        var attempt = 0
                        while (attempt < 3 && !resolved) {
                            try {
                                val result = runBlocking { client.resolvePlayback(episode.id) }
                                val streams = result.playback.streams
                                sb.append("第").append(epIndex + 1).append("集 第")
                                    .append(attempt + 1).append("次：地址 ")
                                    .append(streams.size).append(" 条\n")
                                streams.take(2).forEach { stream ->
                                    sb.append("  · ").append(stream.definition).append("  ")
                                        .append(stream.url.take(80)).append("\n")
                                }
                                if (streams.isNotEmpty()) resolved = true
                            } catch (e: Throwable) {
                                sb.append("第").append(epIndex + 1).append("集 第")
                                    .append(attempt + 1).append("次失败：")
                                    .append(e.javaClass.simpleName).append(" ").append(e.message).append("\n")
                            }
                            attempt++
                            if (!resolved && attempt < 3) {
                                try {
                                    runBlocking { client.resetDevice() }
                                    sb.append("已更换匿名设备，重试…\n")
                                } catch (e: Throwable) {
                                    sb.append("更换设备失败：").append(e.message).append("\n")
                                }
                            }
                        }
                        if (resolved) break
                    }
                    sb.append(
                        if (resolved) "\n取播放地址成功 ✅" else "\n3 集 × 3 次全部失败 ❌ 接口很可能已失效"
                    )
                }
            } catch (e: Throwable) {
                LOG.e("drama-spike: " + e.message)
                sb.append("失败：").append(e.javaClass.simpleName).append(" ").append(e.message)
            }
            val text = sb.toString()
            runOnUiThread { probeText = text }
        }.start()
    }

    @Composable
    override fun Content() {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BlinkBackButton(onClick = { finish() })
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "短剧接口自检（开发用）",
                    color = BlinkColors.TextPrimary,
                    fontSize = 16.sp
                )
            }
            Text(
                text = probeText,
                color = BlinkColors.TextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
    }

    companion object {
        private const val KEYWORD = "全球死考"
    }
}
