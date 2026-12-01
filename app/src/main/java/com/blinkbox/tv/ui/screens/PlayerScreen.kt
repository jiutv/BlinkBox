package com.blinkbox.tv.ui.screens

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.util.Rational
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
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
import com.blinkbox.tv.model.MediaDetail
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.model.PlaybackSource
import com.blinkbox.tv.ui.theme.BlinkMuted
import com.blinkbox.tv.ui.theme.BlinkText
import com.blinkbox.tv.ui.theme.LocalAccent
import com.blinkbox.tv.ui.components.PosterArt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PlayerScreen(
    item: MediaItem,
    detail: MediaDetail?,
    isFavorite: Boolean,
    sourceCandidates: List<MediaItem>,
    sourceSearching: Boolean,
    initialIndex: Int,
    startPositionMs: Long,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onFindSources: () -> Unit,
    onSwitchSource: (MediaItem) -> Unit,
    onError: () -> Unit,
    onResolve: suspend (Episode) -> Result<PlaybackSource>,
    onProgress: (Episode, Long, Long) -> Unit,
) {
    val episodes = detail?.episodes ?: emptyList()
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
    var groupIndex by remember(episodes) { mutableIntStateOf(0) }
    val audioGroups = currentTracks?.groups
        ?.filter { it.type == C.TRACK_TYPE_AUDIO && it.isSupported }
        .orEmpty()

    // 切换线路 → 跳到该线路第一集
    fun jumpToGroup(gIdx: Int) {
        groupIndex = gIdx
        val targetGroup = groups.getOrNull(gIdx) ?: return
        val target = episodes.indexOfFirst { it.group == targetGroup }
        if (target >= 0) index = target
    }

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
        // 同步 groupIndex
        val gIdx = groups.indexOfFirst { it == episode.group }
        if (gIdx >= 0) groupIndex = gIdx
    }

    LaunchedEffect(index) {
        while (true) {
            delay(5000)
            val episode = episodes.getOrNull(index) ?: continue
            val duration = player.duration
            if (!isLive && duration > 0L && player.currentPosition.toDouble() > duration * 0.7) {
                val next = episodes.getOrNull(index + 1)
                if (next != null && preloaded?.first != next.url) {
                    onResolve(next).onSuccess { source -> preloaded = next.url to source }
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

    val currentEpisode = episodes.getOrNull(index)
    val accent = LocalAccent.current

    Column(Modifier.fillMaxSize().background(Color(0xFF06070D))) {
        // ── 顶部播放器区域 ──────────────────────────────────
        Box(
            Modifier
                .fillMaxWidth()
                .height(360.dp),
        ) {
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

            // 左上返回
            Row(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 24.dp, top = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackIconButton(onBack)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(
                        text = item.name,
                        color = BlinkText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = currentEpisode?.name.orEmpty() + if (isLive) "" else "  ·  " + item.siteName,
                        color = BlinkMuted,
                        fontSize = 12.sp,
                    )
                }
            }

            // 左下状态提示
            Text(
                text = when {
                    resolving -> "正在解析播放地址…"
                    error != null -> error.orEmpty()
                    else -> ""
                },
                color = if (error == null) Color(0x99FFFFFF) else Color(0xFFFF8A8A),
                fontSize = 12.sp,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 24.dp, bottom = 18.dp),
            )

            // 右下控制按钮（玻璃态浮层）
            Row(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 24.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ControlPillText(
                    text = "${speed}x",
                    onClick = {
                        speed = when (speed) {
                            1f -> 1.25f
                            1.25f -> 1.5f
                            1.5f -> 2f
                            else -> 1f
                        }
                        applySpeed()
                    },
                )
                if (!isLive) {
                    ControlPillText(
                        text = if (subtitles) "字幕" else "字幕×",
                        onClick = {
                            subtitles = !subtitles
                            player.trackSelectionParameters = player.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subtitles)
                                .build()
                        },
                    )
                }
                if (audioGroups.size > 1) {
                    ControlPillText(
                        text = "音轨 ${audioIndex + 1}",
                        onClick = { cycleAudio() },
                    )
                }
                if (!isLive) {
                    ControlPillText(
                        text = if (autoNext) "连播" else "连播×",
                        onClick = { autoNext = !autoNext },
                    )
                }
                ControlPillText(
                    text = "画中画",
                    onClick = { context.findActivity()?.enterPipSafely() },
                )
                ControlPillText(
                    text = "重试",
                    onClick = {
                        currentEpisode?.let { playEpisode(it, player.currentPosition.coerceAtLeast(0L)) }
                    },
                )
                ControlPillText(text = "换源", onClick = onFindSources)
            }
        }

        // ── 下方：详情 + 剧集 ──────────────────────────────────
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 20.dp),
        ) {
            // 详情卡片（海报 + 信息）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.Top,
            ) {
                // 海报
                Box(
                    Modifier
                        .width(130.dp)
                        .height(190.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.06f)),
                ) {
                    PosterArt(
                        seed = item.artSeed,
                        label = item.name,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // 信息
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        color = BlinkText,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(6.dp))

                    val meta = buildList {
                        item.typeName?.takeIf { it.isNotBlank() }?.let { add(it) }
                        item.year?.takeIf { it.isNotBlank() }?.let { add(it) }
                        item.area?.takeIf { it.isNotBlank() }?.let { add(it) }
                        detail?.director?.takeIf { it.isNotBlank() }?.let { add("导演: $it") }
                        detail?.actors?.takeIf { it.isNotBlank() }?.let { add("主演: $it") }
                        add(item.siteName)
                    }.joinToString("  ·  ")
                    if (meta.isNotBlank()) {
                        Text(
                            text = meta,
                            color = BlinkMuted,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                        )
                        Spacer(Modifier.height(8.dp))
                    }

                    detail?.content?.takeIf { it.isNotBlank() }?.let { content ->
                        Text(
                            text = content,
                            color = BlinkMuted,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            maxLines = 3,
                        )
                        Spacer(Modifier.height(10.dp))
                    }

                    // 操作按钮
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ActionChip(
                            text = if (isFavorite) "★ 已收藏" else "☆ 收藏",
                            onClick = onToggleFavorite,
                        )
                        if (!isLive) {
                            ActionChip(
                                text = if (sourceCandidates.isNotEmpty()) "换源 (${sourceCandidates.size})" else "找可看源",
                                onClick = onFindSources,
                            )
                        }
                    }
                }
            }

            // 换源候选列表
            if (sourceSearching || sourceCandidates.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Text(
                    text = if (sourceSearching) "正在搜索其他源…" else "换源",
                    color = BlinkText,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(sourceCandidates, key = { _, c -> "${c.siteKey}-${c.id}" }) { _, cand ->
                        var focused by remember { mutableStateOf(false) }
                        val accent = LocalAccent.current
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (focused) accent.primary.copy(alpha = 0.2f)
                                    else Color.White.copy(alpha = 0.05f),
                                )
                                .border(
                                    1.dp,
                                    if (focused) accent.primary.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.1f),
                                    RoundedCornerShape(14.dp),
                                )
                                .onFocusChanged { focused = it.isFocused }
                                .focusable()
                                .clickable { onSwitchSource(cand) }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            Column {
                                Text(
                                    text = cand.name,
                                    color = BlinkText,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                )
                                Text(
                                    text = cand.siteName,
                                    color = BlinkMuted,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                }
            }

            // ── 播放列表 ──────────────────────────────────
            Spacer(Modifier.height(22.dp))
            Text(
                text = "播放列表  ·  共 ${episodes.size} 集${if (groups.size > 1) "  ·  ${groups.size} 条线路" else ""}",
                color = BlinkText,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(12.dp))

            // 线路切换行
            if (groups.size > 1) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(groups) { gIdx, name ->
                        var focused by remember { mutableStateOf(false) }
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(
                                    when {
                                        focused -> Color.White.copy(alpha = 0.18f)
                                        gIdx == groupIndex -> accent.primary.copy(alpha = 0.22f)
                                        else -> Color.White.copy(alpha = 0.06f)
                                    },
                                )
                                .border(
                                    1.dp,
                                    if (gIdx == groupIndex || focused) accent.primary.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.1f),
                                    RoundedCornerShape(18.dp),
                                )
                                .onFocusChanged { focused = it.isFocused }
                                .focusable()
                                .clickable { jumpToGroup(gIdx) }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = name,
                                color = if (gIdx == groupIndex || focused) accent.primary else BlinkMuted,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            // 剧集列表（横向滚动，每组独立一段）
            groups.forEach { group ->
                val groupEpisodes = episodes.filter { it.group == group }
                if (groupEpisodes.isEmpty()) return@forEach

                if (groups.size > 1) {
                    Text(
                        text = group,
                        color = BlinkMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 14.dp),
                ) {
                    itemsIndexed(groupEpisodes, key = { _, ep -> ep.url + ep.name }) { _, ep ->
                        val epIndex = episodes.indexOfFirst { it.url == ep.url && it.name == ep.name }
                        EpisodeChip(
                            name = ep.name,
                            selected = epIndex == index,
                            onClick = { index = epIndex },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BackIconButton(onBack: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    Box(
        Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (focused) accent.primary.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f))
            .border(1.dp, if (focused) accent.primary.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.14f), RoundedCornerShape(20.dp))
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(onClick = onBack),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.ArrowBackIosNew,
            contentDescription = "返回",
            tint = if (focused) accent.primary else Color.White.copy(alpha = 0.9f),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun ControlPillText(text: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    Box(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (focused) accent.primary.copy(alpha = 0.28f) else Color(0x33000000))
            .border(
                1.dp,
                if (focused) accent.primary.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.18f),
                RoundedCornerShape(16.dp),
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text = text,
            color = if (focused) accent.primary else BlinkText,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun EpisodeChip(name: String, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    Box(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    selected -> accent.primary.copy(alpha = 0.28f)
                    focused -> accent.primary.copy(alpha = 0.16f)
                    else -> Color.White.copy(alpha = 0.05f)
                },
            )
            .border(
                1.dp,
                when {
                    selected -> accent.primary.copy(alpha = 0.9f)
                    focused -> accent.primary.copy(alpha = 0.7f)
                    else -> Color.White.copy(alpha = 0.1f)
                },
                RoundedCornerShape(12.dp),
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
    ) {
        Text(
            text = name,
            color = when {
                selected -> accent.primary
                focused -> accent.primary
                else -> BlinkText
            },
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun ActionChip(text: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    Box(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (focused) accent.primary.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
            .border(
                1.dp,
                if (focused) accent.primary.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.12f),
                RoundedCornerShape(14.dp),
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text = text,
            color = if (focused) accent.primary else BlinkText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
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
