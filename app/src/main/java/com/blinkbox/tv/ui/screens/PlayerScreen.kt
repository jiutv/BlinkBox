package com.blinkbox.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.blinkbox.tv.ui.PlaybackTarget
import com.blinkbox.tv.ui.theme.LocalAccent
import kotlinx.coroutines.delay

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    playback: PlaybackTarget?,
    onSelectEpisode: (Int, Int) -> Unit,
    onProgress: (String, Long, Long) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val accent = LocalAccent.current

    val vod = playback as? PlaybackTarget.Vod
    val live = playback as? PlaybackTarget.Live
    val url = vod?.episode?.url ?: live?.channel?.url
    val title = vod?.detail?.item?.name ?: live?.channel?.name ?: "播放"
    val subtitle = when {
        live != null -> "直播 · ${live.channel.group}"
        vod != null -> "${vod.group ?: ""} · ${vod.episode?.name ?: ""}"
        else -> ""
    }

    val exoPlayer = remember { ExoPlayer.Builder(context).build() }

    LaunchedEffect(url) {
        if (url.isNullOrBlank()) return@LaunchedEffect
        exoPlayer.setMediaItem(ExoMediaItem.fromUri(url))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            exoPlayer.release()
        }
    }

    LaunchedEffect(vod, url) {
        if (vod == null) return@LaunchedEffect
        while (true) {
            delay(5000)
            val duration = exoPlayer.duration
            if (duration > 0) {
                onProgress(vod.episode?.name ?: "", exoPlayer.currentPosition, duration)
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = true
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent)))
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.10f))
                    .clickable(onClick = onBack)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Icon(Icons.Rounded.ArrowBack, contentDescription = "返回", tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("返回", style = MaterialTheme.typography.labelLarge, color = Color.White)
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.6f),
                )
            }
        }

        if (vod != null && vod.detail.episodes.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
                    .padding(horizontal = 22.dp, vertical = 14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("选集", style = MaterialTheme.typography.labelLarge, color = Color.White)
                    Spacer(Modifier.width(12.dp))
                    vod.groups.forEachIndexed { index, group ->
                        Text(
                            text = group,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (index == vod.groupIndex) Color(0xFF06070C) else Color.White.copy(alpha = 0.7f),
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (index == vod.groupIndex) accent.primary else Color.White.copy(alpha = 0.08f))
                                .clickable { onSelectEpisode(index, 0) }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                LazyRow(
                    contentPadding = PaddingValues(end = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(vod.groupEpisodes) { index, episode ->
                        val selected = index == vod.episodeIndex
                        Text(
                            text = episode.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) Color(0xFF06070C) else Color.White,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) accent.primary else Color.White.copy(alpha = 0.10f))
                                .clickable { onSelectEpisode(vod.groupIndex, index) }
                                .padding(horizontal = 13.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }
    }
}
