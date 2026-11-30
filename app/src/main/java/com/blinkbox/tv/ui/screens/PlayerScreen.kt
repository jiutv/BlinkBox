package com.blinkbox.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.blinkbox.tv.model.Episode
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.theme.BlinkMuted
import com.blinkbox.tv.ui.theme.BlinkText
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PlayerScreen(
    item: MediaItem,
    episodes: List<Episode>,
    initialIndex: Int,
    startPositionMs: Long,
    onBack: () -> Unit,
    onSwitchSource: () -> Unit,
    onError: () -> Unit,
    onProgress: (Episode, Long, Long) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var index by remember(episodes) {
        mutableIntStateOf(initialIndex.coerceIn(0, (episodes.size - 1).coerceAtLeast(0)))
    }
    var error by remember { mutableStateOf<String?>(null) }
    var retryCount by remember { mutableIntStateOf(0) }
    var errorReported by remember { mutableStateOf(false) }
    var pendingStartMs by remember { mutableStateOf(startPositionMs) }
    val player = remember { ExoPlayer.Builder(context).build() }
    val groups = remember(episodes) { episodes.map { it.group }.distinct() }

    fun playEpisode(episode: Episode, positionMs: Long) {
        error = null
        player.setMediaItem(ExoMediaItem.fromUri(episode.url), positionMs.coerceAtLeast(0L))
        player.prepare()
        player.playWhenReady = true
    }

    LaunchedEffect(index) {
        val episode = episodes.getOrNull(index) ?: return@LaunchedEffect
        retryCount = 0
        errorReported = false
        playEpisode(episode, pendingStartMs)
        pendingStartMs = 0L
    }

    LaunchedEffect(index) {
        while (true) {
            delay(5000)
            val episode = episodes.getOrNull(index) ?: continue
            onProgress(episode, player.currentPosition.coerceAtLeast(0), player.duration.coerceAtLeast(0))
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(err: PlaybackException) {
                val episode = episodes.getOrNull(index)
                if (episode != null && retryCount < 1) {
                    retryCount += 1
                    error = "播放失败，正在自动重试…"
                    scope.launch {
                        delay(1200)
                        playEpisode(episode, player.currentPosition.coerceAtLeast(0L))
                    }
                } else {
                    error = "播放失败：${err.errorCodeName}"
                    if (!errorReported) {
                        errorReported = true
                        onError()
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    retryCount = 0
                }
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
                .padding(start = 36.dp, bottom = 30.dp),
        )

        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 32.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GhostButton(text = "重试") {
                episodes.getOrNull(index)?.let { episode ->
                    playEpisode(episode, player.currentPosition.coerceAtLeast(0L))
                }
            }
            if (groups.size > 1) {
                GhostButton(text = "换线路") {
                    val currentGroup = episodes.getOrNull(index)?.group
                    val currentIndex = currentGroup?.let { groups.indexOf(it) } ?: -1
                    val next = groups.getOrNull((currentIndex + 1) % groups.size)
                    if (next != null) {
                        val target = episodes.indexOfFirst { it.group == next }
                        if (target >= 0) index = target
                    }
                }
            }
            GhostButton(text = "换源", onClick = onSwitchSource)
        }
    }
}
