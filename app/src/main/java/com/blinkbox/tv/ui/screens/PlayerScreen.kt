package com.blinkbox.tv.ui.screens

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.util.Rational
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
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.media3.common.C
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.blinkbox.tv.model.Episode
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.model.PlaybackSource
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
    onResolve: suspend (Episode) -> Result<PlaybackSource>,
    onProgress: (Episode, Long, Long) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isLive = item.siteKey == "live"
    var index by remember(episodes) {
        mutableIntStateOf(initialIndex.coerceIn(0, (episodes.size - 1).coerceAtLeast(0)))
    }
    var error by remember { mutableStateOf<String?>(null) }
    var resolving by remember { mutableStateOf(false) }
    var retryCount by remember { mutableIntStateOf(0) }
    var errorReported by remember { mutableStateOf(false) }
    var pendingStartMs by remember { mutableStateOf(startPositionMs) }
    var speed by remember { mutableFloatStateOf(1f) }
    var subtitles by remember { mutableStateOf(true) }
    var autoNext by remember { mutableStateOf(true) }
    var audioIndex by remember { mutableIntStateOf(0) }
    var currentTracks by remember { mutableStateOf<Tracks?>(null) }
    var preloaded by remember { mutableStateOf<Pair<String, PlaybackSource>?>(null) }
    val player = remember {
        val renderers = DefaultRenderersFactory(context).setEnableDecoderFallback(true)
        ExoPlayer.Builder(context, renderers).build()
    }
    val groups = remember(episodes) { episodes.map { it.group }.distinct() }
    val audioGroups = currentTracks?.groups
        ?.filter { it.type == C.TRACK_TYPE_AUDIO && it.isSupported }
        .orEmpty()

    fun cycleAudio() {
        if (audioGroups.isEmpty()) return
        audioIndex = (audioIndex + 1) % audioGroups.size
        val group = audioGroups[audioIndex]
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
            .build()
    }

    fun applySpeed() {
        player.setPlaybackSpeed(speed)
    }

    fun startSource(source: PlaybackSource, positionMs: Long) {
        player.setMediaItem(ExoMediaItem.fromUri(source.url), positionMs.coerceAtLeast(0L))
        player.prepare()
        player.playWhenReady = true
        player.setPlaybackSpeed(speed)
    }

    fun playEpisode(episode: Episode, positionMs: Long) {
        error = null
        val cached = preloaded?.takeIf { it.first == episode.url }?.second
        if (cached != null) {
            preloaded = null
            startSource(cached, positionMs)
            return
        }
        scope.launch {
            resolving = true
            val result = onResolve(episode)
            resolving = false
            result.onSuccess { source -> startSource(source, positionMs) }
                .onFailure { failure ->
                    error = "播放地址解析失败：${failure.message ?: "未知错误"}"
                    if (!errorReported) {
                        errorReported = true
                        onError()
                    }
                }
        }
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
            val duration = player.duration
            if (!isLive && duration > 0L && player.currentPosition.toDouble() > duration * 0.7) {
                val next = episodes.getOrNull(index + 1)
                if (next != null && preloaded?.first != next.url) {
                    onResolve(next).onSuccess { source ->
                        preloaded = next.url to source
                    }
                }
            }
            onProgress(episode, player.currentPosition.coerceAtLeast(0), duration.coerceAtLeast(0))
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
                    applySpeed()
                }
                if (playbackState == Player.STATE_ENDED && autoNext && !isLive && index < episodes.lastIndex) {
                    index += 1
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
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
            text = when {
                resolving -> "正在解析播放地址…"
                error != null -> error.orEmpty()
                else -> "返回键退出播放 · 菜单键呼出进度条"
            },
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
            GhostButton(text = "${speed}x") {
                speed = when (speed) {
                    1f -> 1.25f
                    1.25f -> 1.5f
                    1.5f -> 2f
                    else -> 1f
                }
                applySpeed()
            }
            if (!isLive) {
                GhostButton(text = if (subtitles) "字幕开" else "字幕关") {
                    subtitles = !subtitles
                    player.trackSelectionParameters = player.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subtitles)
                        .build()
                }
            }
            if (audioGroups.size > 1) {
                GhostButton(text = "音轨 ${audioIndex + 1}/${audioGroups.size}") { cycleAudio() }
            }
            if (!isLive) {
                GhostButton(text = if (autoNext) "连播开" else "连播关") { autoNext = !autoNext }
            }
            GhostButton(text = "画中画") { context.findActivity()?.enterPipSafely() }
            GhostButton(text = "重试") {
                episodes.getOrNull(index)?.let { episode ->
                    playEpisode(episode, player.currentPosition.coerceAtLeast(0L))
                }
            }
            if (groups.size > 1 && !isLive) {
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
            if (!isLive) {
                GhostButton(text = "换源", onClick = onSwitchSource)
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun Activity.enterPipSafely() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    runCatching {
        enterPictureInPictureMode(
            PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build(),
        )
    }
}
