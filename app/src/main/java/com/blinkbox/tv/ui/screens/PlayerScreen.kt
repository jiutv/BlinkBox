package com.blinkbox.tv.ui.screens

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.util.Rational
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.scale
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
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.blinkbox.tv.data.PlaybackHttp
import com.blinkbox.tv.model.Episode
import com.blinkbox.tv.model.MediaDetail
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.model.PlaybackSource
import com.blinkbox.tv.ui.theme.BlinkMuted
import com.blinkbox.tv.ui.theme.BlinkText
import com.blinkbox.tv.ui.theme.LocalAccent
import com.blinkbox.tv.ui.components.PosterArt
import com.blinkbox.tv.ui.components.rememberImageModel
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PlayerScreen(
    item: MediaItem,
    detail: MediaDetail?,
    detailError: String? = null,
    isFavorite: Boolean,
    sourceCandidates: List<MediaItem>,
    sourceSearching: Boolean,
    initialIndex: Int,
    startPositionMs: Long,
    /** 换源后在新源里按集名定位到同一集；为 null 时按 [initialIndex] 定位。 */
    preferredEpisodeName: String? = null,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onFindSources: () -> Unit,
    onRetryDetail: () -> Unit,
    onSwitchSource: (MediaItem, String?, Long) -> Unit,
    onError: () -> Unit,
    onResolve: suspend (Episode) -> Result<PlaybackSource>,
    onProgress: (Episode, Long, Long) -> Unit,
) {
    val episodes = detail?.episodes ?: emptyList()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isLive = item.siteKey == "live"
    // 直播没有详情页，不能沿用上一个影片留下的错误状态
    val pageError = if (isLive) null else detailError
    val resolvedStartIndex = remember(episodes) {
        if (episodes.isEmpty()) {
            initialIndex
        } else {
            preferredEpisodeName
                ?.let { name -> episodes.indexOfFirst { it.name == name } }
                ?.takeIf { it >= 0 }
                ?: initialIndex.coerceIn(0, episodes.lastIndex)
        }
    }
    var index by remember(episodes) { mutableIntStateOf(resolvedStartIndex) }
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
    // 快速连点剧集时，只让最后一次解析结果生效
    var resolveToken by remember { mutableIntStateOf(0) }

    val player = remember {
        val renderers = DefaultRenderersFactory(context).setEnableDecoderFallback(true)
        ExoPlayer.Builder(context, renderers).build()
    }
    val groups = remember(episodes) { episodes.map { it.group }.distinct() }
    var groupIndex by remember(episodes) { mutableIntStateOf(0) }
    val audioGroups = currentTracks?.groups
        ?.filter { it.type == C.TRACK_TYPE_AUDIO && it.isSupported }
        .orEmpty()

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

    fun toggleSubtitles() {
        subtitles = !subtitles
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subtitles)
            .build()
    }

    fun startSource(source: PlaybackSource, positionMs: Long) {
        val dataSource = OkHttpDataSource.Factory(PlaybackHttp.client)
            .setDefaultRequestProperties(com.blinkbox.tv.data.UserAgents.resolveHeaders(source.headers))
        val mediaSource = DefaultMediaSourceFactory(dataSource)
            .createMediaSource(ExoMediaItem.fromUri(source.url))
        player.setMediaSource(mediaSource, positionMs.coerceAtLeast(0L))
        player.prepare()
        player.playWhenReady = true
        player.setPlaybackSpeed(speed)
    }

    fun playEpisode(episode: Episode, positionMs: Long) {
        error = null
        val token = ++resolveToken
        val cached = preloaded?.takeIf { it.first == episode.url }?.second
        if (cached != null) {
            resolving = false
            preloaded = null
            startSource(cached, positionMs)
            return
        }
        resolving = true
        scope.launch {
            val result = onResolve(episode)
            // 期间用户又点了别的集，本次结果直接丢弃
            if (token != resolveToken) return@launch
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

    LaunchedEffect(index, episodes) {
        val episode = episodes.getOrNull(index) ?: return@LaunchedEffect
        retryCount = 0
        errorReported = false
        playEpisode(episode, pendingStartMs)
        pendingStartMs = 0L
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
        // ── 顶部：播放器 16:9 ──────────────────────────────────
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                // ✅ 视频区背景用 heroColor 渐变，无视频侧黑时也好看
                .background(
                    Brush.verticalGradient(
                        listOf(
                            item.artSeed.heroColor().copy(alpha = 0.18f),
                            Color(0xFF06070D),
                        ),
                    ),
                ),
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        this.player = player
                        useController = true
                        setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                        controllerAutoShow = true
                        // TV 遥控器：进入播放页先把焦点交给播放器，方向键直接控制播放/暂停与进度
                        isFocusable = true
                        isFocusableInTouchMode = true
                        post { requestFocus() }
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )

            // 详情还没回来时，先给一个加载反馈，页面本身已经打开（直播没有详情，不显示）
            if (!isLive && detail == null && pageError == null) {
                CircularProgressIndicator(
                    color = accent.primary,
                    strokeWidth = 2.dp,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(26.dp),
                )
            }

            // 左上返回 + 标题
            Row(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 12.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackIconButton(onBack)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = item.name,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }

            // 左下状态
            Text(
                text = when {
                    error != null -> error.orEmpty()
                    resolving -> "解析中…"
                    pageError != null -> "加载失败：$pageError"
                    detail == null -> if (isLive) "" else "正在加载剧集…"
                    episodes.isEmpty() -> "暂无可用剧集"
                    else -> ""
                },
                color = if (error == null && pageError == null) Color(0xBBFFFFFF) else Color(0xFFFF8A8A),
                fontSize = 11.sp,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 12.dp, bottom = 24.dp),
            )
        }

        // ── 下方：详情 + 剧集（可滚动） ──────────────────────────────────
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            // 详情行
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    Modifier
                        .width(90.dp)
                        .height(130.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = 0.06f)),
                ) {
                    if (!item.poster.isNullOrBlank()) {
                        var failed by remember { mutableStateOf(false) }
                        if (failed) {
                            PosterArt(item.artSeed, Modifier.fillMaxSize(), item.name)
                        } else {
                            AsyncImage(
                                model = rememberImageModel(item.poster),
                                contentDescription = item.name,
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                                onError = { failed = true },
                            )
                        }
                    } else {
                        PosterArt(item.artSeed, Modifier.fillMaxSize(), item.name)
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        color = BlinkText,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(4.dp))
                    val meta = buildList {
                        item.typeName?.takeIf { it.isNotBlank() }?.let { add(it) }
                        item.year?.takeIf { it.isNotBlank() }?.let { add(it) }
                        item.area?.takeIf { it.isNotBlank() }?.let { add(it) }
                        item.score?.takeIf { it.isNotBlank() }?.let { add("★ $it") }
                        item.remarks?.takeIf { it.isNotBlank() }?.let { add(it) }
                        add(item.siteName)
                    }.joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Text(text = meta, color = BlinkMuted, fontSize = 11.sp)
                        Spacer(Modifier.height(6.dp))
                    }
                    detail?.content?.takeIf { it.isNotBlank() }?.let { content ->
                        Text(
                            text = content,
                            color = BlinkMuted,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            maxLines = 2,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionChip(
                            text = if (isFavorite) "★ 已收藏" else "☆ 收藏",
                            onClick = onToggleFavorite,
                        )
                        ActionChip(
                            text = if (!isLive && sourceCandidates.isNotEmpty()) "换源(${sourceCandidates.size})" else "找源",
                            onClick = onFindSources,
                        )
                        if (pageError != null) {
                            ActionChip(text = "重试加载") { onRetryDetail() }
                        }
                    }
                }
            }

            // 换源候选
            if (sourceSearching || sourceCandidates.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = if (sourceSearching) "搜索源中…" else "可换源",
                    color = BlinkText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(sourceCandidates, key = { _, c -> "${c.siteKey}-${c.id}" }) { _, cand ->
                        var focused by remember { mutableStateOf(false) }
                        val shape = RoundedCornerShape(16.dp)
                        Box(
                            Modifier
                                .scale(if (focused) 1.05f else 1f)
                                .clip(shape)
                                .background(
                                    if (focused) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.06f),
                                )
                                .then(
                                    if (focused) {
                                        Modifier.border(1.4.dp, accent.primary.copy(alpha = 0.9f), shape)
                                    } else {
                                        Modifier
                                    },
                                )
                                .onFocusChanged { focused = it.isFocused }
                                .clickable {
                                    onSwitchSource(
                                        cand,
                                        currentEpisode?.name,
                                        player.currentPosition.coerceAtLeast(0L),
                                    )
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Column {
                                Text(text = cand.name, color = BlinkText, fontSize = 12.sp, maxLines = 1)
                                Text(text = cand.siteName, color = BlinkMuted, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }

            // ── 播放列表 ──────────────────────────────────
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = buildString {
                        append("播放列表  ·  共 ${episodes.size} 集")
                        if (groups.size > 1) append("  ·  ${groups.size} 线路")
                        if (episodes.isNotEmpty()) append("  ·  第 ${index + 1} 集")
                    },
                    color = BlinkText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(10.dp))

            // 快速控制按钮行（遥控器可左右滚动）
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item {
                    QuickCtrlBtn(text = "${speed}x") {
                        speed = when (speed) { 1f -> 1.25f; 1.25f -> 1.5f; 1.5f -> 2f; else -> 1f }
                        applySpeed()
                    }
                }
                if (!isLive) {
                    item {
                        QuickCtrlBtn(text = if (autoNext) "连播" else "连播×") { autoNext = !autoNext }
                    }
                    item {
                        QuickCtrlBtn(text = if (subtitles) "字幕·开" else "字幕·关") { toggleSubtitles() }
                    }
                    item {
                        QuickCtrlBtn(text = "上一集", enabled = index > 0) {
                            if (index > 0) index -= 1
                        }
                    }
                    item {
                        QuickCtrlBtn(text = "下一集", enabled = index < episodes.lastIndex) {
                            if (index < episodes.lastIndex) index += 1
                        }
                    }
                }
                if (audioGroups.size > 1) {
                    item { QuickCtrlBtn(text = "音轨") { cycleAudio() } }
                }
                item { QuickCtrlBtn(text = "画中画") { context.findActivity()?.enterPipSafely() } }
                item {
                    QuickCtrlBtn(text = "重试") {
                        currentEpisode?.let { playEpisode(it, player.currentPosition.coerceAtLeast(0L)) }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))

            // 线路切换
            if (groups.size > 1) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(groups) { gIdx, name ->
                        val selected = gIdx == groupIndex
                        var focused by remember { mutableStateOf(false) }
                        val shape = RoundedCornerShape(14.dp)
                        Box(
                            Modifier
                                .scale(if (focused) 1.05f else 1f)
                                .clip(shape)
                                .background(
                                    when {
                                        selected -> accent.primary.copy(alpha = 0.25f)
                                        focused -> Color.White.copy(alpha = 0.14f)
                                        else -> Color.White.copy(alpha = 0.06f)
                                    },
                                )
                                .then(
                                    if (focused) {
                                        Modifier.border(1.4.dp, accent.primary.copy(alpha = 0.9f), shape)
                                    } else {
                                        Modifier
                                    },
                                )
                                .onFocusChanged { focused = it.isFocused }
                                .clickable { jumpToGroup(gIdx) }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = name,
                                color = if (selected) accent.primary else BlinkMuted,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            // 剧集（3 列网格）
            val rows = (episodes.size + 2) / 3
            repeat(rows) { rowIdx ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    repeat(3) { colIdx ->
                        val idx = rowIdx * 3 + colIdx
                        if (idx < episodes.size) {
                            val ep = episodes[idx]
                            val selected = idx == index
                            val shape = RoundedCornerShape(12.dp)
                            var focused by remember { mutableStateOf(false) }
                            val epBg = when {
                                selected -> accent.primary.copy(alpha = 0.22f)
                                focused -> Color.White.copy(alpha = 0.14f)
                                else -> Color.White.copy(alpha = 0.05f)
                            }
                            Box(
                                Modifier
                                    .weight(1f)
                                    .scale(if (focused) 1.04f else 1f)
                                    .clip(shape)
                                    .background(epBg)
                                    .then(
                                        when {
                                            selected -> Modifier.border(
                                                1.2.dp,
                                                accent.primary.copy(alpha = 0.7f),
                                                shape,
                                            )
                                            focused -> Modifier.border(
                                                1.4.dp,
                                                accent.primary.copy(alpha = 0.9f),
                                                shape,
                                            )
                                            else -> Modifier
                                        },
                                    )
                                    .onFocusChanged { focused = it.isFocused }
                                    .clickable { index = idx }
                                    .padding(vertical = 11.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = ep.name,
                                    color = if (selected) accent.primary else BlinkText,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                )
                            }
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun BackIconButton(onBack: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier
            .size(36.dp)
            .scale(if (focused) 1.08f else 1f)
            .clip(shape)
            .background(if (focused) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.12f))
            .then(
                if (focused) Modifier.border(1.5.dp, Color.White.copy(alpha = 0.9f), shape) else Modifier,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onBack),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.ArrowBackIosNew,
            contentDescription = "返回",
            tint = Color.White,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun QuickCtrlBtn(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val accent = LocalAccent.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.94f
            focused -> 1.06f
            else -> 1f
        },
        animationSpec = tween(140), label = "qctrl",
    )
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier
            .scale(scale)
            .clip(shape)
            .background(
                when {
                    !enabled -> Color.White.copy(alpha = 0.03f)
                    pressed -> Color.White.copy(alpha = 0.18f)
                    focused -> Color.White.copy(alpha = 0.16f)
                    else -> Color.White.copy(alpha = 0.08f)
                },
            )
            .then(
                if (focused) Modifier.border(1.4.dp, accent.primary.copy(alpha = 0.9f), shape) else Modifier,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text = text,
            color = if (enabled) BlinkText else BlinkMuted.copy(alpha = 0.45f),
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun ActionChip(text: String, onClick: () -> Unit) {
    val accent = LocalAccent.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.95f
            focused -> 1.06f
            else -> 1f
        },
        animationSpec = tween(140), label = "chip",
    )
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier
            .scale(scale)
            .clip(shape)
            .background(
                when {
                    pressed -> accent.primary.copy(alpha = 0.32f)
                    focused -> accent.primary.copy(alpha = 0.28f)
                    else -> accent.primary.copy(alpha = 0.18f)
                },
            )
            .then(
                if (focused) Modifier.border(1.4.dp, accent.primary.copy(alpha = 0.9f), shape) else Modifier,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text = text,
            color = accent.primary,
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
