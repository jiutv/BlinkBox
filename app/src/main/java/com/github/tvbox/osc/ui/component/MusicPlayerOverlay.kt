package com.github.tvbox.osc.ui.component

import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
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
import com.github.tvbox.osc.util.MusicLibraryStore
import com.github.tvbox.osc.util.PlayProgressStore
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import xyz.doikki.videoplayer.player.VideoView

data class MusicTrack(
    val title: String,
    val subtitle: String = "",
    val url: String = "",
    val sourceKey: String = "",
    val artwork: String = ""
)

data class MusicMeta(
    val title: String,
    val subtitle: String,
    val artwork: String?,
    val tracks: List<MusicTrack>,
    val index: Int,
    val queueName: String = ""
)

/**
 * 音乐播放页：液态玻璃风格，横屏左封面右控制、竖屏上下布局，带播放列表抽屉。
 * 仅音频流（音乐站点）播放时替换视频控制层。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MusicPlayerOverlay(
    videoViewProvider: () -> VideoView<*>?,
    metaProvider: () -> MusicMeta,
    repeatMode: Int,
    shuffle: Boolean,
    /** 播放模式选择：shuffle=true 为随机播放；否则 repeatMode 0 顺序 / 1 列表循环 / 2 单曲循环 */
    onSelectMode: (Boolean, Int) -> Unit,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSelectTrack: (Int) -> Unit,
    /** 播放收藏 / 歌单队列 */
    onPlayLibrary: (List<MusicLibraryStore.Song>, Int, String) -> Unit = { _, _, _ -> },
    /** 队列操作：下一首播放 / 从队列移除 / 清空队列（参考落雪播放列表） */
    onQueuePlayNext: (Int) -> Unit = {},
    onQueueRemove: (Int) -> Unit = {},
    onQueueClear: () -> Unit = {},
    /** 不喜欢：加入规则后自动跳过 */
    onQueueDislike: (Int) -> Unit = {},
    /** 播放速度（音乐设置面板里切换，立即生效） */
    onSetPlaybackSpeed: (Float) -> Unit = {},
    /** 桌面歌词开关 */
    desktopLyricEnabled: Boolean = false,
    onToggleDesktopLyric: () -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    // 播放器 ComposeView 可能嵌在 AndroidView 中拿不到 Compose 窗口 Insets，这里额外从窗口根视图兜底读取系统栏高度
    val hostView = LocalView.current
    val rootHostView = remember(hostView) { hostView.rootView }
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    var rootLeftPx by remember { mutableStateOf(0) }
    var rootTopPx by remember { mutableStateOf(0) }
    var rootRightPx by remember { mutableStateOf(0) }
    var rootBottomPx by remember { mutableStateOf(0) }
    LaunchedEffect(rootHostView) {
        while (isActive) {
            val root = ViewCompat.getRootWindowInsets(rootHostView)
            if (root != null) {
                val bars = root.getInsets(WindowInsetsCompat.Type.systemBars())
                // 歌单命名输入时把底部让给软键盘
                val imeBottom = root.getInsets(WindowInsetsCompat.Type.ime()).bottom
                if (bars.left != rootLeftPx) rootLeftPx = bars.left
                if (bars.top != rootTopPx) rootTopPx = bars.top
                if (bars.right != rootRightPx) rootRightPx = bars.right
                val bottom = maxOf(bars.bottom, imeBottom)
                if (bottom != rootBottomPx) rootBottomPx = bottom
            }
            delay(300L)
        }
    }
    val composeInsets = WindowInsets.systemBars.asPaddingValues()
    val insetLeft = with(density) {
        maxOf(rootLeftPx, composeInsets.calculateLeftPadding(layoutDirection).roundToPx()).toDp()
    }
    val insetTop = with(density) {
        maxOf(rootTopPx, composeInsets.calculateTopPadding().roundToPx()).toDp()
    }
    val insetRight = with(density) {
        maxOf(rootRightPx, composeInsets.calculateRightPadding(layoutDirection).roundToPx()).toDp()
    }
    val insetBottom = with(density) {
        maxOf(rootBottomPx, composeInsets.calculateBottomPadding().roundToPx()).toDp()
    }
    val latestMeta by rememberUpdatedState(metaProvider)
    var meta by remember { mutableStateOf(metaFrom(metaProvider)) }
    var position by remember { mutableStateOf(0L) }
    // 上次采样进度时的时间戳，用于在两次轮询之间补上已经流逝的时间，避免歌词高亮滞后
    var positionSampledAt by remember { mutableStateOf(0L) }
    var duration by remember { mutableStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableStateOf(0f) }
    var playlistOpen by remember { mutableStateOf(false) }
    // 右上角设置面板：搜索 / 歌单 / 收藏 / 本地 / 下载 / 同步 / JS 音源等功能入口
    var settingsOpen by remember { mutableStateOf(false) }
    // 播放器内嵌功能面板：search / playlist / fav / local / downloads / sync / sources
    var featurePanel by remember { mutableStateOf("") }
    // 抽屉页签：0 当前队列 / 1 我的歌单 / 2 收藏歌曲
    var drawerTab by remember { mutableStateOf(0) }
    val openMusicFeature: (String) -> Unit = { key ->
        settingsOpen = false
        if (key == "queue") {
            drawerTab = 0
            playlistOpen = true
        } else {
            featurePanel = key
        }
    }
    var selectedPlaylistId by remember { mutableStateOf<String?>(null) }
    var newPlaylistName by remember { mutableStateOf("") }
    var libraryVersion by remember { mutableStateOf(0) }
    // 定时关闭：0 未开启，15/30/60 分钟；sleepEndAt 为截止时间戳
    var sleepMinutes by remember { mutableStateOf(0) }
    var sleepEndAt by remember { mutableStateOf(0L) }
    var sleepLeftMs by remember { mutableStateOf(0L) }
    val sleepToastContext = LocalContext.current
    val latestTogglePlay by rememberUpdatedState(onTogglePlay)
    val latestVideoView by rememberUpdatedState(videoViewProvider)
    LaunchedEffect(sleepEndAt) {
        val end = sleepEndAt
        if (end <= 0L) {
            sleepLeftMs = 0L
            return@LaunchedEffect
        }
        while (isActive) {
            val left = end - System.currentTimeMillis()
            sleepLeftMs = left.coerceAtLeast(0L)
            if (left <= 0L) {
                sleepEndAt = 0L
                sleepMinutes = 0
                val vv = latestVideoView()
                if (vv != null && vv.isPlaying) latestTogglePlay()
                Toast.makeText(sleepToastContext, "定时关闭已生效，已暂停播放", Toast.LENGTH_SHORT).show()
                break
            }
            delay(1000L)
        }
    }
    val onSleepClick: () -> Unit = {
        // 循环切换：关闭 → 15 分钟 → 30 分钟 → 60 分钟 → 关闭
        val next = when (sleepMinutes) {
            0 -> 15
            15 -> 30
            30 -> 60
            else -> 0
        }
        sleepMinutes = next
        if (next == 0) {
            sleepEndAt = 0L
            sleepLeftMs = 0L
            Toast.makeText(sleepToastContext, "已关闭定时关闭", Toast.LENGTH_SHORT).show()
        } else {
            sleepEndAt = System.currentTimeMillis() + next * 60_000L
            Toast.makeText(sleepToastContext, "定时关闭：${next} 分钟后暂停", Toast.LENGTH_SHORT).show()
        }
    }
    val sleepLabel: String = if (sleepMinutes <= 0) {
        "定时"
    } else {
        val left = sleepLeftMs.coerceAtLeast(0L)
        val mm = left / 60000L
        val ss = (left % 60000L) / 1000L
        "%02d:%02d".format(mm, ss)
    }

    // 播放列表抽屉 / 设置面板打开时，系统返回先关闭面板而不是退出音乐页
    BackHandler(enabled = playlistOpen || settingsOpen) {
        if (settingsOpen) settingsOpen = false else playlistOpen = false
    }
    // 切歌时清空上一首的进度与拖动状态，避免新歌短暂显示旧进度
    LaunchedEffect(meta.index, meta.title) {
        dragging = false
        dragValue = 0f
        position = 0L
        positionSampledAt = 0L
        duration = 0L
    }

    LaunchedEffect(Unit) {
        while (isActive) {
            val latest = metaFrom(latestMeta)
            if (latest != meta) meta = latest
            val vv = videoViewProvider()
            if (vv != null) {
                duration = vv.duration.coerceAtLeast(0L)
                if (!dragging) {
                    position = vv.currentPosition.coerceAtLeast(0L)
                    if (vv.isPlaying) positionSampledAt = SystemClock.elapsedRealtime()
                }
                playing = vv.isPlaying
            }
            delay(200L)
        }
    }

    var lyrics by remember { mutableStateOf<List<LyricsLine>>(emptyList()) }
    var lyricsLoading by remember { mutableStateOf(true) }
    var favorite by remember { mutableStateOf(false) }
    val currentSong = currentSongOf(meta)
    val library = remember(libraryVersion, playlistOpen, drawerTab) {
        MusicLibraryStore.favorites() to MusicLibraryStore.playlists()
    }
    LaunchedEffect(meta.index, meta.title, meta.subtitle, libraryVersion) {
        favorite = MusicLibraryStore.isFavorite(currentSongOf(meta).id)
    }
    LaunchedEffect(meta.index, meta.title, meta.subtitle) {
        lyricsLoading = true
        // 等播放器给出真实时长（最多 1.5s），匹配歌词时用它排除翻唱 / 现场版
        var waited = 0L
        while (duration <= 0L && waited < 1500L) {
            delay(100L)
            waited += 100L
        }
        lyrics = LyricsRepository.fetch(meta.title, meta.subtitle, duration)
        lyricsLoading = false
    }

    val progress = if (duration > 0L) {
        (position.toFloat() / duration).coerceIn(0f, 1f)
    } else if (dragging) {
        dragValue
    } else {
        0f
    }
    // 两次 200ms 采样之间按真实流逝时间补齐，歌词高亮不会落后半拍
    val smoothPosition = if (playing && !dragging && positionSampledAt > 0L) {
        position + (SystemClock.elapsedRealtime() - positionSampledAt)
    } else {
        position
    }
    val displayed = if (dragging && duration > 0L) {
        (dragValue * duration).toLong()
    } else {
        smoothPosition
    }
    val activeLyric = lyrics.indexOfLast { it.timeMs <= displayed + 60L }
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
                .padding(start = insetLeft, top = insetTop, end = insetRight, bottom = insetBottom)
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
                            size = minOf(boxMaxHeight - 32.dp, 300.dp),
                            playing = playing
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
                            favorite = favorite,
                            sleepLabel = sleepLabel,
                            onSleepClick = onSleepClick,
                            onToggleFavorite = {
                                favorite = MusicLibraryStore.toggleFavorite(currentSong)
                                libraryVersion++
                            },
                            onBack = onBack,
                            onOpenSettings = { playlistOpen = false; settingsOpen = true }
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
                            onSeekTo = onSeek,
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
                            onSelectMode = onSelectMode,
                            onOpenPlaylist = { settingsOpen = false; playlistOpen = true }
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
                        favorite = favorite,
                        sleepLabel = sleepLabel,
                        onSleepClick = onSleepClick,
                        onToggleFavorite = {
                            favorite = MusicLibraryStore.toggleFavorite(currentSong)
                            libraryVersion++
                        },
                        onBack = onBack,
                        onOpenSettings = { playlistOpen = false; settingsOpen = true }
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    AlbumArt(
                        artwork = meta.artwork,
                        title = meta.title,
                        size = minOf(boxMaxWidth - 80.dp, boxMaxHeight * 0.30f, 280.dp),
                        playing = playing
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
                        onSeekTo = onSeek,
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
                        onSelectMode = onSelectMode,
                        onOpenPlaylist = { settingsOpen = false; playlistOpen = true }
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
                            val subtitleText = when (drawerTab) {
                                1 -> "我的歌单 ${library.second.size} 个"
                                2 -> "收藏歌曲 ${library.first.size} 首"
                                else -> {
                                    val favCount = meta.tracks.count { track ->
                                        MusicLibraryStore.isFavorite(trackSong(meta, track).id)
                                    }
                                    if (favCount > 0) {
                                        "共 ${meta.tracks.size} 首 · 收藏 $favCount 首 · 长按管理"
                                    } else {
                                        "共 ${meta.tracks.size} 首 · 长按管理"
                                    }
                                }
                            }
                            Text(
                                text = subtitleText,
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
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BlinkChip(text = "队列", selected = drawerTab == 0, onClick = {
                            drawerTab = 0
                            selectedPlaylistId = null
                        })
                        BlinkChip(text = "歌单", selected = drawerTab == 1, onClick = {
                            drawerTab = 1
                        })
                        BlinkChip(text = "收藏", selected = drawerTab == 2, onClick = {
                            drawerTab = 2
                            selectedPlaylistId = null
                        })
                        if (drawerTab == 0) {
                            Spacer(modifier = Modifier.weight(1f))
                            Text(
                                text = "清空",
                                color = BlinkColors.TextTertiary,
                                style = typography.caption,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onQueueClear() }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    when (drawerTab) {
                        1 -> PlaylistDrawer(
                            currentSong = currentSong,
                            playlists = library.second,
                            selectedPlaylistId = selectedPlaylistId,
                            newPlaylistName = newPlaylistName,
                            onNewNameChange = { newPlaylistName = it },
                            onSelectPlaylist = { selectedPlaylistId = it },
                            onLibraryChanged = { libraryVersion++ },
                            onPlay = { songs, index, name ->
                                playlistOpen = false
                                onPlayLibrary(songs, index, name)
                            }
                        )
                        2 -> FavoriteDrawer(
                            favorites = library.first,
                            onLibraryChanged = { libraryVersion++ },
                            onPlay = { songs, index ->
                                playlistOpen = false
                                onPlayLibrary(songs, index, "我的收藏")
                            }
                        )
                        else -> {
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
                                        var actionsOpen by remember(index, track.title, track.url) {
                                            mutableStateOf(false)
                                        }
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(
                                                    if (selected) accent.copy(alpha = 0.16f)
                                                    else BlinkColors.GhostFill
                                                )
                                                .combinedClickable(
                                                    onClick = {
                                                        playlistOpen = false
                                                        if (index != meta.index) onSelectTrack(index)
                                                    },
                                                    onLongClick = { actionsOpen = !actionsOpen }
                                                )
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
                                            if (MusicLibraryStore.isFavorite(trackSong(meta, track).id)) {
                                                Icon(
                                                    painter = painterResource(id = R.drawable.icon_collect),
                                                    contentDescription = "已收藏",
                                                    tint = accent,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                        if (actionsOpen) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(start = 40.dp, top = 4.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                QueueActionChip("下一首播放", accent) {
                                                    actionsOpen = false
                                                    onQueuePlayNext(index)
                                                }
                                                QueueActionChip("移出队列", accent) {
                                                    actionsOpen = false
                                                    onQueueRemove(index)
                                                }
                                                QueueActionChip("不喜欢", accent) {
                                                    actionsOpen = false
                                                    onQueueDislike(index)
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
            }
            // 右上角设置面板：把搜索 / 歌单 / 收藏 / 本地 / 下载 / 同步 / JS 音源等功能收进来
            if (settingsOpen) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BlinkColors.Scrim.copy(alpha = 0.32f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { settingsOpen = false }
                )
                val settingsShape = if (landscape) {
                    RoundedCornerShape(24.dp)
                } else {
                    RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
                }
                val settingsModifier = if (landscape) {
                    Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(320.dp)
                        .padding(14.dp)
                } else {
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .fillMaxHeight(0.68f)
                }
                Column(
                    modifier = settingsModifier
                        .shadow(16.dp, settingsShape)
                        .clip(settingsShape)
                        .background(BlinkColors.Overlay)
                        .border(1.dp, BlinkColors.Stroke, settingsShape)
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
                                text = "设置",
                                color = BlinkColors.TextPrimary,
                                style = typography.sub.copy(fontWeight = FontWeight.SemiBold)
                            )
                            Text(
                                text = "音乐功能入口",
                                color = BlinkColors.TextTertiary,
                                style = typography.caption
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(BlinkColors.GhostFill)
                                .clickable { settingsOpen = false },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "×",
                                color = BlinkColors.TextPrimary,
                                fontSize = 20.sp
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        item { SettingsRow("搜索", R.drawable.icon_search) { openMusicFeature("search") } }
                        item { SettingsRow("我的歌单", R.drawable.ic_music_playlist) { openMusicFeature("playlist_own") } }
                        item { SettingsRow("推荐歌单", R.drawable.ic_music_playlist) { openMusicFeature("playlist_rec") } }
                        item { SettingsRow("排行榜", R.drawable.ic_music_playlist) { openMusicFeature("playlist_rank") } }
                        item { SettingsRow("我的列表（收藏）", R.drawable.icon_collect) { openMusicFeature("fav") } }
                        item { SettingsRow("最近播放", R.drawable.icon_history) { openMusicFeature("recent") } }
                        item { SettingsRow("不喜欢列表", R.drawable.icon_delete) { openMusicFeature("dislike") } }
                        item { SettingsRow("备份与恢复", R.drawable.icon_clear) { openMusicFeature("backup") } }
                        item {
                            SettingsRow(
                                if (desktopLyricEnabled) "桌面歌词 · 已开启" else "桌面歌词 · 已关闭",
                                R.drawable.ic_music_note
                            ) { onToggleDesktopLyric() }
                        }
                        item { SettingsRow("继续播放", R.drawable.icon_play) { openMusicFeature("queue") } }
                        item { SettingsRow("本地音乐", R.drawable.ic_music_note) { openMusicFeature("local") } }
                        item { SettingsRow("扫描本地音乐", R.drawable.icon_search) { openMusicFeature("local_scan") } }
                        item { SettingsRow("下载管理", R.drawable.icon_collect) { openMusicFeature("downloads") } }
                        item { SettingsRow("播放设置", R.drawable.icon_setting) { openMusicFeature("playback") } }
                        item { SettingsRow("多端同步", R.drawable.icon_setting) { openMusicFeature("sync") } }
                        item { SettingsRow("JS 音源管理", R.drawable.icon_setting) { openMusicFeature("sources") } }
                    }
                }
            }
        }
        // 播放器内嵌功能面板：搜索 / 歌单 / 收藏 / 本地 / 下载 / 同步 / JS 音源
        if (featurePanel.isNotEmpty()) {
            val currentTrack = meta.tracks.getOrNull(meta.index)
            val currentSong = if (currentTrack == null) null else MusicLibraryStore.Song(
                id = MusicLibraryStore.songId(currentTrack.sourceKey, currentTrack.title, currentTrack.subtitle, currentTrack.url),
                title = currentTrack.title,
                artist = currentTrack.subtitle,
                url = currentTrack.url,
                artwork = currentTrack.artwork,
                sourceKey = currentTrack.sourceKey
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(BlinkColors.Background)
                    .padding(start = insetLeft, top = insetTop, end = insetRight, bottom = insetBottom)
            ) {
                MusicFeaturePanel(
                    feature = featurePanel,
                    currentSong = currentSong,
                    onPlaySongs = { songs, index, name -> onPlayLibrary(songs, index, name) },
                    onSwitchFeature = { featurePanel = it },
                    onSetPlaybackSpeed = onSetPlaybackSpeed,
                    onClose = { featurePanel = "" }
                )
            }
        }
    }
}

/** 队列操作小按钮：长按歌曲后出现的「下一首播放 / 移出队列」 */
@Composable
private fun QueueActionChip(label: String, accent: Color, onClick: () -> Unit) {
    val typography = LocalBlinkTypography.current
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.35f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(text = label, color = accent, style = typography.caption)
    }
}

/** 设置面板里的单行功能入口 */
@Composable
private fun SettingsRow(label: String, iconId: Int, onClick: () -> Unit) {
    val typography = LocalBlinkTypography.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(id = iconId),
            contentDescription = null,
            tint = BlinkColors.TextSecondary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            color = BlinkColors.TextPrimary,
            style = typography.sub,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "›",
            color = BlinkColors.TextTertiary,
            fontSize = 18.sp
        )
    }
}

private fun metaFrom(provider: () -> MusicMeta): MusicMeta = provider()

/** 将队列中的曲目转换为音乐库歌曲（与 PlayFragment 持久化队列时的标识保持一致） */
private fun trackSong(meta: MusicMeta, track: MusicTrack): MusicLibraryStore.Song {
    val title = track.title.ifBlank { meta.title }
    val artist = meta.queueName.ifBlank { track.subtitle.ifBlank { meta.subtitle } }
    val sourceKey = track.sourceKey
    val url = track.url
    return MusicLibraryStore.Song(
        id = MusicLibraryStore.songId(sourceKey, title, artist, url),
        title = title,
        artist = artist,
        url = url,
        artwork = track.artwork.takeIf { it.isNotBlank() } ?: meta.artwork.orEmpty(),
        sourceKey = sourceKey
    )
}

private fun currentSongOf(meta: MusicMeta): MusicLibraryStore.Song {
    val track = meta.tracks.getOrNull(meta.index)
    if (track != null) return trackSong(meta, track)
    val artist = meta.queueName.ifBlank { meta.subtitle }
    return MusicLibraryStore.Song(
        id = MusicLibraryStore.songId("", meta.title, artist, ""),
        title = meta.title,
        artist = artist,
        url = "",
        artwork = meta.artwork.orEmpty(),
        sourceKey = ""
    )
}

@Composable
private fun PlaylistDrawer(
    currentSong: MusicLibraryStore.Song,
    playlists: List<MusicLibraryStore.Playlist>,
    selectedPlaylistId: String?,
    newPlaylistName: String,
    onNewNameChange: (String) -> Unit,
    onSelectPlaylist: (String?) -> Unit,
    onLibraryChanged: () -> Unit,
    onPlay: (List<MusicLibraryStore.Song>, Int, String) -> Unit
) {
    val typography = LocalBlinkTypography.current
    if (selectedPlaylistId != null) {
        val playlist = playlists.firstOrNull { it.id == selectedPlaylistId }
        var confirmDelete by remember(selectedPlaylistId) { mutableStateOf(false) }
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "‹ 返回",
                    color = BlinkColors.TextSecondary,
                    style = typography.caption,
                    modifier = Modifier
                        .clickable { onSelectPlaylist(null) }
                        .padding(end = 10.dp)
                )
                Text(
                    text = playlist?.name ?: "歌单不存在",
                    color = BlinkColors.TextPrimary,
                    style = typography.sub.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (playlist != null) {
                    Text(
                        text = "删除",
                        color = Color(0xFFFF6B6B),
                        style = typography.caption,
                        modifier = Modifier
                            .clickable { confirmDelete = true }
                            .padding(start = 8.dp)
                    )
                }
            }
            if (playlist != null) {
                Spacer(modifier = Modifier.height(8.dp))
                val contains = playlist.songs.any { it.id == currentSong.id }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BlinkButton(
                        text = if (contains) "已在歌单" else "加入当前歌曲",
                        enabled = !contains,
                        onClick = {
                            MusicLibraryStore.addToPlaylist(playlist.id, currentSong)
                            onLibraryChanged()
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    )
                    if (playlist.songs.isNotEmpty()) {
                        BlinkButton(
                            text = "播放全部",
                            style = BlinkButtonStyle.Ghost,
                            onClick = { onPlay(playlist.songs, 0, playlist.name) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                if (playlist.songs.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "歌单还是空的\n点上方「加入当前歌曲」",
                            color = BlinkColors.TextTertiary,
                            style = typography.caption,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(playlist.songs, key = { _, song -> song.id }) { index, song ->
                            SongRow(
                                index = index,
                                title = song.displayTitle,
                                artist = song.artist,
                                playable = song.url.isNotBlank(),
                                onClick = {
                                    if (song.url.isNotBlank()) onPlay(playlist.songs, index, playlist.name)
                                },
                                onRemove = {
                                    MusicLibraryStore.removeFromPlaylist(playlist.id, song.id)
                                    onLibraryChanged()
                                }
                            )
                        }
                    }
                }
            }
        }
        if (confirmDelete && playlist != null) {
            BlinkDialog(
                title = "删除歌单",
                message = "确定删除歌单「${playlist.name}」吗？删除后不可恢复。",
                confirmText = "删除",
                onConfirm = {
                    confirmDelete = false
                    MusicLibraryStore.deletePlaylist(playlist.id)
                    onSelectPlaylist(null)
                    onLibraryChanged()
                },
                onDismiss = { confirmDelete = false }
            )
        }
        return
    }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = newPlaylistName,
                onValueChange = { if (it.length <= 24) onNewNameChange(it) },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = {
                    Text(
                        text = "新歌单名称",
                        color = BlinkColors.TextTertiary,
                        style = typography.caption
                    )
                },
                textStyle = typography.caption.copy(color = BlinkColors.TextPrimary)
            )
            BlinkButton(
                text = "创建",
                enabled = newPlaylistName.isNotBlank(),
                onClick = {
                    val created = MusicLibraryStore.createPlaylist(newPlaylistName)
                    if (created != null) {
                        onNewNameChange("")
                        onLibraryChanged()
                        onSelectPlaylist(created.id)
                    }
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        if (playlists.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "还没有歌单，先在上方创建一个吧",
                    color = BlinkColors.TextTertiary,
                    style = typography.caption
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(playlists, key = { it.id }) { playlist ->
                    val contains = playlist.songs.any { it.id == currentSong.id }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(BlinkColors.GhostFill)
                            .clickable { onSelectPlaylist(playlist.id) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_music_playlist),
                            contentDescription = null,
                            tint = BlinkColors.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = playlist.name,
                                color = BlinkColors.TextPrimary,
                                style = typography.sub.copy(fontWeight = FontWeight.Medium),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${playlist.songs.size} 首",
                                color = BlinkColors.TextTertiary,
                                style = typography.caption
                            )
                        }
                        if (contains) {
                            Text(
                                text = "已添加",
                                color = BlinkColors.Brand,
                                style = typography.caption,
                                modifier = Modifier.padding(start = 6.dp)
                            )
                        } else {
                            Text(
                                text = "添加当前",
                                color = BlinkColors.Brand,
                                style = typography.caption,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        MusicLibraryStore.addToPlaylist(playlist.id, currentSong)
                                        onLibraryChanged()
                                    }
                                    .padding(horizontal = 4.dp, vertical = 4.dp)
                            )
                        }
                        if (playlist.songs.isNotEmpty()) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "播放",
                                color = BlinkColors.TextPrimary,
                                style = typography.caption.copy(fontWeight = FontWeight.Medium),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onPlay(playlist.songs, 0, playlist.name) }
                                    .padding(horizontal = 4.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoriteDrawer(
    favorites: List<MusicLibraryStore.Song>,
    onLibraryChanged: () -> Unit,
    onPlay: (List<MusicLibraryStore.Song>, Int) -> Unit
) {
    val typography = LocalBlinkTypography.current
    if (favorites.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "还没有收藏歌曲\n播放时点右上角心形即可收藏",
                color = BlinkColors.TextTertiary,
                style = typography.caption,
                textAlign = TextAlign.Center
            )
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        itemsIndexed(favorites, key = { _, song -> song.id }) { index, song ->
            SongRow(
                index = index,
                title = song.displayTitle,
                artist = song.artist,
                playable = song.url.isNotBlank(),
                onClick = { if (song.url.isNotBlank()) onPlay(favorites, index) },
                onRemove = {
                    MusicLibraryStore.removeFavorite(song.id)
                    onLibraryChanged()
                }
            )
        }
    }
}

@Composable
private fun SongRow(
    index: Int,
    title: String,
    artist: String,
    playable: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    val typography = LocalBlinkTypography.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(BlinkColors.GhostFill)
            .clickable(enabled = playable, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "${index + 1}",
            color = BlinkColors.TextTertiary,
            style = typography.caption.copy(fontSize = 12.sp),
            modifier = Modifier.width(26.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (playable) BlinkColors.TextPrimary else BlinkColors.TextTertiary,
                style = typography.sub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (artist.isNotBlank()) {
                Text(
                    text = if (playable) artist else "$artist · 缺少播放地址",
                    color = BlinkColors.TextTertiary,
                    style = typography.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .clickable(onClick = onRemove),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "×",
                color = BlinkColors.TextSecondary,
                fontSize = 16.sp
            )
        }
    }
}

@Composable
private fun AlbumArt(artwork: String?, title: String, size: Dp, playing: Boolean = false) {
    val theme = LocalBlinkTheme.current
    val shape = RoundedCornerShape(26.dp)
    // 尺寸兜底到 1dp：布局未测量完（0 尺寸）时径向渐变半径会是 0，
    // Android 会抛 IllegalArgumentException: ending radius must be > 0 直接崩
    val discSize = size.coerceAtLeast(1.dp)
    // 唱片旋转：播放时匀速缓转（20s 一圈），暂停时停在当前角度
    val rotation = remember { Animatable(0f) }
    LaunchedEffect(playing) {
        if (playing) {
            rotation.snapTo(rotation.value)
            rotation.animateTo(
                targetValue = rotation.value + 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 20000, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                )
            )
        }
    }
    Box(
        modifier = Modifier
            .size(discSize)
            .graphicsLayer { rotationZ = rotation.value },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(discSize * 0.94f)
                .clip(CircleShape)
                .drawBehind {
                    // 注意：这里的 size 要显式用 DrawScope 的（外层同名参数是 Dp）
                    val radius = this.size.minDimension / 2f
                    if (radius <= 0f) return@drawBehind
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(theme.accent.copy(alpha = 0.34f), Color.Transparent),
                            center = center,
                            radius = radius
                        ),
                        radius = radius
                    )
                }
        )
        Box(
            modifier = Modifier
                .size(discSize)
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
                        modifier = Modifier.size(discSize * 0.32f)
                    )
                }
            } else {
                PosterImage(
                    url = artwork,
                    label = title,
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = 20.dp,
                    fitContent = false,
                    highQuality = true
                )
            }
        }
    }
}

@Composable
private fun MusicTopBar(
    title: String,
    favorite: Boolean,
    sleepLabel: String,
    onSleepClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit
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
        // 定时关闭：点击循环 关闭 → 15 → 30 → 60 分钟，开启后显示倒计时
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(BlinkColors.Glass)
                .border(1.dp, BlinkColors.Stroke, CircleShape)
                .clickable(onClick = onSleepClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = sleepLabel,
                color = if (sleepLabel == "定时") BlinkColors.TextPrimary else theme.accent,
                style = typography.caption.copy(fontWeight = FontWeight.Medium)
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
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
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(BlinkColors.Glass)
                .border(1.dp, BlinkColors.Stroke, CircleShape)
                .clickable(onClick = onOpenSettings),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_menu),
                contentDescription = "菜单",
                tint = BlinkColors.TextPrimary,
                modifier = Modifier.size(20.dp)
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
    onSelectMode: (Boolean, Int) -> Unit,
    onOpenPlaylist: () -> Unit
) {
    // 播放模式合并成一个入口：随机 / 列表循环 / 单曲循环 / 顺序播放
    var modeMenuOpen by remember { mutableStateOf(false) }
    val modeIcon = when {
        shuffle -> R.drawable.ic_music_shuffle
        repeatMode != 0 -> R.drawable.ic_music_repeat
        else -> R.drawable.ic_music_order
    }
    val modeDesc = when {
        shuffle -> "随机播放"
        repeatMode == 2 -> "单曲循环"
        repeatMode == 1 -> "列表循环"
        else -> "顺序播放"
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            MusicIconButton(
                iconRes = modeIcon,
                desc = modeDesc,
                active = shuffle || repeatMode != 0,
                onClick = { modeMenuOpen = true }
            )
            if (!shuffle && repeatMode == 2) {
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
            DropdownMenu(
                expanded = modeMenuOpen,
                onDismissRequest = { modeMenuOpen = false },
                modifier = Modifier.background(BlinkColors.Background)
            ) {
                ModeMenuItem("顺序播放", !shuffle && repeatMode == 0) {
                    modeMenuOpen = false
                    onSelectMode(false, 0)
                }
                ModeMenuItem("列表循环", !shuffle && repeatMode == 1) {
                    modeMenuOpen = false
                    onSelectMode(false, 1)
                }
                ModeMenuItem("单曲循环", !shuffle && repeatMode == 2) {
                    modeMenuOpen = false
                    onSelectMode(false, 2)
                }
                ModeMenuItem("随机播放", shuffle) {
                    modeMenuOpen = false
                    onSelectMode(true, 0)
                }
            }
        }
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
        // 右侧与左侧播放模式对称：播放列表入口
        MusicIconButton(
            iconRes = R.drawable.ic_music_queue,
            desc = "播放列表",
            onClick = onOpenPlaylist
        )
    }
}

/** 播放模式菜单项：当前模式高亮并打勾 */
@Composable
private fun ModeMenuItem(label: String, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Text(
                text = if (selected) "$label  ✓" else label,
                color = if (selected) BlinkColors.TextPrimary else BlinkColors.TextSecondary
            )
        },
        onClick = onClick
    )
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
    onSeekTo: (Long) -> Unit = {},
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
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSeekTo(line.timeMs) },
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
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
                            // 翻译 / 罗马音：主歌词下方小字，样式跟随落雪歌词页
                            if (line.translation.isNotBlank() && (selected || maxNeighbors > 1)) {
                                Text(
                                    text = line.translation,
                                    color = if (selected) accent.copy(alpha = 0.9f) else BlinkColors.TextTertiary,
                                    style = typography.caption.copy(fontSize = 11.sp),
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (line.romaji.isNotBlank() && selected) {
                                Text(
                                    text = line.romaji,
                                    color = BlinkColors.TextTertiary.copy(alpha = 0.8f),
                                    style = typography.caption.copy(fontSize = 10.sp),
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
