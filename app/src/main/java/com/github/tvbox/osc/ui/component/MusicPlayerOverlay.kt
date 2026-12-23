package com.github.tvbox.osc.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.R
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography
import com.github.tvbox.osc.util.LyricsLine
import com.github.tvbox.osc.util.LyricsRepository
import com.github.tvbox.osc.util.MusicFavoriteStore
import com.github.tvbox.osc.util.PlayProgressStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import xyz.doikki.videoplayer.player.VideoView

data class MusicTrack(val title: String, val subtitle: String = "")

data class MusicMeta(
    val title: String,
    val subtitle: String,
    val artwork: String?,
    val tracks: List<MusicTrack>,
    val index: Int
)

/**
 * 音乐播放页：液态玻璃风格，横屏左封面右控制、竖屏上下布局，带播放列表抽屉。
 * 仅音频流（音乐站点）播放时替换视频控制层。
 */
@Composable
fun MusicPlayerOverlay(
    videoViewProvider: () -> VideoView<*>?,
    metaProvider: () -> MusicMeta,
    repeatMode: Int,
    shuffle: Boolean,
    onCycleRepeat: () -> Unit,
    onToggleShuffle: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSelectTrack: (Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    val latestMeta by rememberUpdatedState(metaProvider)
    var meta by remember { mutableStateOf(metaFrom(metaProvider)) }
    var position by remember { mutableStateOf(0L) }
    var duration by remember { mutableStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableStateOf(0f) }
    var playlistOpen by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (isActive) {
            val latest = metaFrom(latestMeta)
            if (latest != meta) meta = latest
            val vv = videoViewProvider()
            if (vv != null) {
                duration = vv.duration.coerceAtLeast(0L)
                if (!dragging) position = vv.currentPosition.coerceAtLeast(0L)
                playing = vv.isPlaying
            }
            delay(400L)
        }
    }

    var lyrics by remember { mutableStateOf<List<LyricsLine>>(emptyList()) }
    var lyricsLoading by remember { mutableStateOf(true) }
    var favorite by remember { mutableStateOf(false) }
    LaunchedEffect(meta.title, meta.subtitle) {
        favorite = MusicFavoriteStore.isFavorite(meta.title, meta.subtitle)
        lyricsLoading = true
        lyrics = LyricsRepository.fetch(meta.title, meta.subtitle)
        lyricsLoading = false
    }

    val progress = if (duration > 0L) {
        (position.toFloat() / duration).coerceIn(0f, 1f)
    } else if (dragging) {
        dragValue
    } else {
        0f
    }
    val displayed = if (dragging && duration > 0L) {
        (dragValue * duration).toLong()
    } else {
        position
    }
    val activeLyric = lyrics.indexOfLast { it.timeMs <= displayed + 250L }
    val accent = theme.accent
    val accentGradient = theme.accentGradient.ifEmpty { listOf(accent, BlinkColors.BrandSecondary) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        accent.copy(alpha = if (BlinkColors.isDark) 0.22f else 0.20f),
                        BlinkColors.Background,
                        BlinkColors.Background
                    )
                )
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { }
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
        ) {
            val boxMaxWidth = maxWidth
            val boxMaxHeight = maxHeight
            val landscape = boxMaxWidth > boxMaxHeight && boxMaxWidth >= 560.dp
            if (landscape) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 32.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        AlbumArt(
                            artwork = meta.artwork,
                            title = meta.title,
                            size = minOf(boxMaxHeight - 32.dp, 300.dp)
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1.05f)
                            .padding(start = 28.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        MusicTopBar(
                            title = "正在播放",
                            count = meta.tracks.size,
                            favorite = favorite,
                            onToggleFavorite = {
                                favorite = MusicFavoriteStore.toggle(meta.title, meta.subtitle)
                            },
                            onBack = onBack,
                            onOpenPlaylist = { playlistOpen = true }
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        TrackInfo(meta = meta)
                        Spacer(modifier = Modifier.height(6.dp))
                        LyricsView(
                            lyrics = lyrics,
                            activeIndex = activeLyric,
                            loading = lyricsLoading,
                            accent = accent,
                            maxNeighbors = 1,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(72.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        MusicProgress(
                            value = progress,
                            displayedMs = displayed,
                            durationMs = duration,
                            onDragValue = {
                                dragging = true
                                dragValue = it
                            },
                            onDragFinished = {
                                if (duration > 0L) {
                                    onSeek((dragValue * duration).toLong())
                                    position = (dragValue * duration).toLong()
                                }
                                dragging = false
                            }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        MusicControls(
                            playing = playing,
                            shuffle = shuffle,
                            repeatMode = repeatMode,
                            accent = accent,
                            accentGradient = accentGradient,
                            onTogglePlay = onTogglePlay,
                            onPrevious = onPrevious,
                            onNext = onNext,
                            onToggleShuffle = onToggleShuffle,
                            onCycleRepeat = onCycleRepeat
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 22.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    MusicTopBar(
                        title = "正在播放",
                        count = meta.tracks.size,
                        favorite = favorite,
                        onToggleFavorite = {
                            favorite = MusicFavoriteStore.toggle(meta.title, meta.subtitle)
                        },
                        onBack = onBack,
                        onOpenPlaylist = { playlistOpen = true }
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    AlbumArt(
                        artwork = meta.artwork,
                        title = meta.title,
                        size = minOf(boxMaxWidth - 80.dp, boxMaxHeight * 0.30f, 280.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    TrackInfo(meta = meta, centered = true)
                    Spacer(modifier = Modifier.height(4.dp))
                    LyricsView(
                        lyrics = lyrics,
                        activeIndex = activeLyric,
                        loading = lyricsLoading,
                        accent = accent,
                        maxNeighbors = 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    MusicProgress(
                        value = progress,
                        displayedMs = displayed,
                        durationMs = duration,
                        onDragValue = {
                            dragging = true
                            dragValue = it
                        },
                        onDragFinished = {
                            if (duration > 0L) {
                                onSeek((dragValue * duration).toLong())
                                position = (dragValue * duration).toLong()
                            }
                            dragging = false
                        }
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    MusicControls(
                        playing = playing,
                        shuffle = shuffle,
                        repeatMode = repeatMode,
                        accent = accent,
                        accentGradient = accentGradient,
                        onTogglePlay = onTogglePlay,
                        onPrevious = onPrevious,
                        onNext = onNext,
                        onToggleShuffle = onToggleShuffle,
                        onCycleRepeat = onCycleRepeat
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }

            // 播放列表抽屉
            if (playlistOpen) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BlinkColors.Scrim.copy(alpha = 0.32f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { playlistOpen = false }
                )
                val panelShape = if (landscape) {
                    RoundedCornerShape(24.dp)
                } else {
                    RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
                }
                val panelModifier = if (landscape) {
                    Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(320.dp)
                        .padding(14.dp)
                } else {
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .fillMaxHeight(0.62f)
                }
                Column(
                    modifier = panelModifier
                        .shadow(16.dp, panelShape)
                        .clip(panelShape)
                        .background(BlinkColors.Overlay)
                        .border(1.dp, BlinkColors.Stroke, panelShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "播放列表",
                                color = BlinkColors.TextPrimary,
                                style = typography.sub.copy(fontWeight = FontWeight.SemiBold)
                            )
                            val favCount = meta.tracks.count {
                                MusicFavoriteStore.isFavorite(it.title, it.subtitle)
                            }
                            Text(
                                text = if (favCount > 0) {
                                    "共 ${meta.tracks.size} 首 · 收藏 $favCount 首"
                                } else {
                                    "共 ${meta.tracks.size} 首"
                                },
                                color = BlinkColors.TextTertiary,
                                style = typography.caption
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(BlinkColors.GhostFill)
                                .clickable { playlistOpen = false },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "×",
                                color = BlinkColors.TextPrimary,
                                fontSize = 20.sp
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    if (meta.tracks.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "暂无歌曲",
                                color = BlinkColors.TextTertiary,
                                style = typography.caption
                            )
                        }
                    } else {
                        val listState = rememberLazyListState()
                        LaunchedEffect(meta.index) {
                            if (meta.index in meta.tracks.indices) {
                                listState.animateScrollToItem(meta.index)
                            }
                        }
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            itemsIndexed(meta.tracks) { index, track ->
                                val selected = index == meta.index
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (selected) accent.copy(alpha = 0.16f)
                                            else BlinkColors.GhostFill
                                        )
                                        .clickable {
                                            playlistOpen = false
                                            if (index != meta.index) onSelectTrack(index)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (selected) "♫" else "${index + 1}",
                                        color = if (selected) accent else BlinkColors.TextTertiary,
                                        style = typography.caption.copy(
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                        ),
                                        modifier = Modifier.width(28.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = track.title.ifBlank { "第 ${index + 1} 首" },
                                            color = if (selected) accent else BlinkColors.TextPrimary,
                                            style = typography.sub.copy(
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (track.subtitle.isNotBlank()) {
                                            Text(
                                                text = track.subtitle,
                                                color = BlinkColors.TextTertiary,
                                                style = typography.caption,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (MusicFavoriteStore.isFavorite(track.title, track.subtitle)) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.icon_collect),
                                            contentDescription = "已收藏",
                                            tint = accent,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun metaFrom(provider: () -> MusicMeta): MusicMeta = provider()

@Composable
private fun AlbumArt(artwork: String?, title: String, size: Dp) {
    val theme = LocalBlinkTheme.current
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(size * 0.94f)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(
                            theme.accent.copy(alpha = 0.34f),
                            Color.Transparent
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .size(size)
                .shadow(22.dp, shape)
                .clip(shape)
                .background(BlinkColors.Glass)
                .border(
                    width = 1.5.dp,
                    brush = Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = if (BlinkColors.isDark) 0.35f else 0.9f),
                            Color.White.copy(alpha = 0.12f)
                        )
                    ),
                    shape = shape
                )
                .padding(8.dp)
        ) {
            if (artwork.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            Brush.linearGradient(
                                theme.accentGradient.ifEmpty { listOf(theme.accent, BlinkColors.BrandSecondary) }
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_music_note),
                        contentDescription = title,
                        tint = Color.White.copy(alpha = 0.92f),
                        modifier = Modifier.size(size * 0.32f)
                    )
                }
            } else {
                PosterImage(
                    url = artwork,
                    label = title,
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = 20.dp,
                    fitContent = false
                )
            }
        }
    }
}

@Composable
private fun MusicTopBar(
    title: String,
    count: Int,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    onBack: () -> Unit,
    onOpenPlaylist: () -> Unit
) {
    val typography = LocalBlinkTypography.current
    val theme = LocalBlinkTheme.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(BlinkColors.Glass)
                .border(1.dp, BlinkColors.Stroke, CircleShape)
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.icon_back),
                contentDescription = "返回",
                tint = BlinkColors.TextPrimary,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = BlinkColors.TextPrimary,
                style = typography.sub.copy(fontWeight = FontWeight.SemiBold)
            )
            Text(
                text = "BLINKBOX MUSIC",
                color = theme.accent,
                style = typography.caption.copy(fontSize = 10.sp, letterSpacing = 1.2.sp)
            )
        }
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(BlinkColors.Glass)
                .border(1.dp, BlinkColors.Stroke, CircleShape)
                .clickable(onClick = onToggleFavorite),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.icon_collect),
                contentDescription = if (favorite) "取消收藏" else "收藏",
                tint = if (favorite) theme.accent else BlinkColors.TextPrimary,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(BlinkColors.Glass)
                .border(1.dp, BlinkColors.Stroke, CircleShape)
                .clickable(onClick = onOpenPlaylist)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_music_playlist),
                contentDescription = "播放列表",
                tint = BlinkColors.TextPrimary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (count > 0) "$count 首" else "列表",
                color = BlinkColors.TextPrimary,
                style = typography.caption.copy(fontWeight = FontWeight.Medium)
            )
        }
    }
}

@Composable
private fun TrackInfo(meta: MusicMeta, centered: Boolean = false) {
    val typography = LocalBlinkTypography.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start
    ) {
        Text(
            text = meta.title.ifBlank { "未知歌曲" },
            color = BlinkColors.TextPrimary,
            style = typography.title.copy(
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = meta.subtitle.ifBlank { "BlinkBox 音乐" },
            color = BlinkColors.TextSecondary,
            style = typography.sub,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MusicProgress(
    value: Float,
    displayedMs: Long,
    durationMs: Long,
    onDragValue: (Float) -> Unit,
    onDragFinished: () -> Unit
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    val accentGradient = theme.accentGradient.ifEmpty { listOf(theme.accent, BlinkColors.BrandSecondary) }
    Column(modifier = Modifier.fillMaxWidth()) {
        MusicProgressSlider(
            value = value,
            accentGradient = accentGradient,
            onDragValue = onDragValue,
            onDragFinished = onDragFinished,
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = PlayProgressStore.formatTime(displayedMs),
                color = BlinkColors.TextSecondary,
                style = typography.caption.copy(fontSize = 12.sp, fontFeatureSettings = "tnum")
            )
            Text(
                text = PlayProgressStore.formatTime(durationMs),
                color = BlinkColors.TextSecondary,
                style = typography.caption.copy(fontSize = 12.sp, fontFeatureSettings = "tnum")
            )
        }
    }
}

@Composable
private fun MusicProgressSlider(
    value: Float,
    accentGradient: List<Color>,
    onDragValue: (Float) -> Unit,
    onDragFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val latestDrag by rememberUpdatedState(onDragValue)
    val latestFinish by rememberUpdatedState(onDragFinished)
    val clamped = value.coerceIn(0f, 1f)
    BoxWithConstraints(
        modifier = modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val w = size.width.coerceAtLeast(1)
                fun emit(x: Float) {
                    latestDrag((x / w).coerceIn(0f, 1f))
                }
                emit(down.position.x)
                drag(down.id) { change ->
                    change.consume()
                    emit(change.position.x)
                }
                latestFinish()
            }
        },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(BlinkColors.GhostFill)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(clamped)
                .height(4.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Brush.horizontalGradient(accentGradient))
        )
        val thumbSize = 14.dp
        Box(
            modifier = Modifier
                .offset(x = (maxWidth - thumbSize) * clamped)
                .size(thumbSize)
                .clip(CircleShape)
                .background(Color.White)
                .border(1.dp, BlinkColors.Stroke, CircleShape)
        )
    }
}

@Composable
private fun MusicControls(
    playing: Boolean,
    shuffle: Boolean,
    repeatMode: Int,
    accent: Color,
    accentGradient: List<Color>,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        MusicIconButton(
            iconRes = R.drawable.ic_music_shuffle,
            desc = "随机播放",
            active = shuffle,
            onClick = onToggleShuffle
        )
        MusicIconButton(
            iconRes = R.drawable.ic_osd_prev,
            desc = "上一首",
            iconSize = 28.dp,
            buttonSize = 46.dp,
            onClick = onPrevious
        )
        Box(
            modifier = Modifier
                .size(68.dp)
                .shadow(12.dp, CircleShape)
                .clip(CircleShape)
                .background(Brush.linearGradient(accentGradient))
                .clickable(onClick = onTogglePlay),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(
                    id = if (playing) R.drawable.ic_osd_pause else R.drawable.icon_play
                ),
                contentDescription = if (playing) "暂停" else "播放",
                tint = Color.White,
                modifier = Modifier.size(30.dp)
            )
        }
        MusicIconButton(
            iconRes = R.drawable.ic_osd_next,
            desc = "下一首",
            iconSize = 28.dp,
            buttonSize = 46.dp,
            onClick = onNext
        )
        Box(contentAlignment = Alignment.TopEnd) {
            MusicIconButton(
                iconRes = R.drawable.ic_music_repeat,
                desc = "循环模式",
                active = repeatMode != 0,
                onClick = onCycleRepeat
            )
            if (repeatMode == 2) {
                Box(
                    modifier = Modifier
                        .padding(top = 2.dp, end = 2.dp)
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(accent),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "1",
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun MusicIconButton(
    iconRes: Int,
    desc: String,
    active: Boolean = false,
    buttonSize: Dp = 42.dp,
    iconSize: Dp = 22.dp,
    onClick: () -> Unit
) {
    val theme = LocalBlinkTheme.current
    Box(
        modifier = Modifier
            .size(buttonSize)
            .clip(CircleShape)
            .background(if (active) theme.accent.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = desc,
            tint = if (active) theme.accent else BlinkColors.TextSecondary,
            modifier = Modifier.size(iconSize)
        )
    }
}


@Composable
private fun LyricsView(
    lyrics: List<LyricsLine>,
    activeIndex: Int,
    loading: Boolean,
    accent: Color,
    maxNeighbors: Int,
    modifier: Modifier = Modifier
) {
    val typography = LocalBlinkTypography.current
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        when {
            loading -> Text(
                text = "歌词加载中…",
                color = BlinkColors.TextTertiary,
                style = typography.caption
            )
            lyrics.isEmpty() -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "暂无歌词",
                    color = BlinkColors.TextTertiary,
                    style = typography.caption.copy(fontSize = 13.sp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "纯音乐请欣赏",
                    color = BlinkColors.TextTertiary.copy(alpha = 0.6f),
                    style = typography.caption.copy(fontSize = 11.sp)
                )
            }
            else -> {
                val center = if (activeIndex in lyrics.indices) activeIndex else 0
                val start = (center - maxNeighbors).coerceAtLeast(0)
                val end = (center + maxNeighbors).coerceAtMost(lyrics.lastIndex)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (maxNeighbors > 1) 8.dp else 4.dp)
                ) {
                    for (index in start..end) {
                        val line = lyrics[index]
                        val selected = index == activeIndex
                        Text(
                            text = line.text.ifBlank { "♪" },
                            color = if (selected) {
                                accent
                            } else {
                                BlinkColors.TextSecondary.copy(alpha = if (activeIndex < 0) 0.8f else 0.62f)
                            },
                            style = typography.sub.copy(
                                fontSize = when {
                                    selected && maxNeighbors > 1 -> 17.sp
                                    selected -> 15.sp
                                    maxNeighbors > 1 -> 13.sp
                                    else -> 12.sp
                                },
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                lineHeight = if (selected) 24.sp else 18.sp
                            ),
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}
