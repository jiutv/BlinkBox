package com.blinkbox.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.blinkbox.tv.model.Episode
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.theme.BlinkMuted
import com.blinkbox.tv.ui.theme.BlinkText
import kotlinx.coroutines.delay

@Composable
fun PlayerScreen(
    item: MediaItem,
    episodes: List<Episode>,
    initialIndex: Int,
    onBack: () -> Unit,
    onProgress: (Episode, Long, Long) -> Unit,
) {
    val context = LocalContext.current
    var index by remember(episodes) { mutableIntStateOf(initialIndex.coerceIn(0, (episodes.size - 1).coerceAtLeast(0))) }
    var error by remember { mutableStateOf<String?>(null) }
    val player = remember { ExoPlayer.Builder(context).build() }

    LaunchedEffect(index) {
        val episode = episodes.getOrNull(index) ?: return@LaunchedEffect
        error = null
        player.setMediaItem(ExoMediaItem.fromUri(episode.url))
        player.prepare()
        player.playWhenReady = true
    }

    LaunchedEffect(index) {
        while (true) {
            delay(5000)
            val episode = episodes.getOrNull(index) ?: continue
            onProgress(episode, player.currentPosition.coerceAtLeast(0), player.duration.coerceAtLeast(0))
        }
    }

    DisposableEffect(player) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onPlayerError(err: androidx.media3.common.PlaybackException) {
                error = "播放失败：${err.errorCodeName}"
            }
        }
        player.addListener(listener)
        onDispose {
            episodes.getOrNull(index)?.let { episode ->
                onProgress(episode, player.currentPosition.coerceAtLeast(0), player.duration.coerceAtLeast(0))
            }
            player.removeListener(listener)
            player.release()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = true
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    controllerAutoShow = true
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        Column(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                .padding(horizontal = 36.dp, vertical = 26.dp),
        ) {
            Text(
                text = item.name,
                color = BlinkText,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = episodes.getOrNull(index)?.name.orEmpty() + "  ·  " + item.siteName,
                color = BlinkMuted,
                fontSize = 12.sp,
            )
        }

        Text(
            text = error ?: "返回键退出播放 · 菜单键呼出进度条",
            color = if (error == null) Color(0x99FFFFFF) else Color(0xFFFF8A8A),
            fontSize = 12.sp,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 36.dp, bottom = 26.dp),
        )
    }
}
