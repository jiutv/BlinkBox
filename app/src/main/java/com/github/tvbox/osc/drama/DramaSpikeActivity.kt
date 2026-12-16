package com.github.tvbox.osc.drama

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.base.ComposeActivity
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
                    val episode = episodes.items.firstOrNull()
                    if (episode == null) {
                        sb.append("没有分集数据\n")
                    } else {
                        val result = runBlocking { client.resolvePlayback(episode.id) }
                        val streams = result.playback.streams
                        sb.append("播放地址数量：").append(streams.size).append("\n")
                        streams.take(3).forEach { stream ->
                            sb.append("· ").append(stream.definition).append("  ")
                                .append(stream.url.take(90)).append("\n")
                        }
                        if (streams.isEmpty()) sb.append("没有可用播放地址\n")
                    }
                }
                sb.append("\n链路验证通过 ✅")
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
            Text(
                text = "短剧接口自检（开发用）",
                color = BlinkColors.TextPrimary,
                fontSize = 16.sp
            )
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
