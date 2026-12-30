package com.github.tvbox.osc.ui.component

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.R
import com.github.tvbox.osc.player.DesktopLyricService
import com.github.tvbox.osc.player.music.MusicJsEngine
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.LocalMusicScanner
import com.github.tvbox.osc.util.MusicBackupStore
import com.github.tvbox.osc.util.MusicDislikeStore
import com.github.tvbox.osc.util.MusicDownloader
import com.github.tvbox.osc.util.MusicLibraryStore
import com.github.tvbox.osc.util.MusicRecommendRepository
import com.github.tvbox.osc.util.MusicSourceStore
import com.github.tvbox.osc.util.MusicStreamResolver
import com.github.tvbox.osc.util.MusicSyncClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 播放器内嵌音乐功能面板：搜索 / 歌单 / 收藏 / 本地 / 下载 / 同步 / JS 音源，
 * 全部在播放器界面内以全屏浮层展示，不再跳转旧的「我的音乐」页面。
 */
@Composable
fun MusicFeaturePanel(
    feature: String,
    currentSong: MusicLibraryStore.Song?,
    onPlaySongs: (List<MusicLibraryStore.Song>, Int, String) -> Unit,
    onSwitchFeature: (String) -> Unit,
    onClose: () -> Unit,
    onSetPlaybackSpeed: (Float) -> Unit = {}
) {
    val typography = LocalBlinkTypography.current
    BackHandler(onBack = onClose)
    val title = when (feature) {
        "search" -> "搜索"
        "playlist_own" -> "我的歌单"
        "playlist_rec" -> "推荐歌单"
        "playlist_rank" -> "排行榜"
        "fav" -> "我的列表（收藏）"
        "recent" -> "最近播放"
        "dislike" -> "不喜欢列表"
        "backup" -> "备份与恢复"
        "local" -> "本地音乐"
        "local_scan" -> "扫描本地音乐"
        "downloads" -> "下载管理"
        "playback" -> "播放设置"
        "sync" -> "多端同步"
        "sources" -> "JS 音源管理"
        else -> "音乐"
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BlinkColors.Background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BlinkDimens.PageHorizontal, vertical = BlinkDimens.Space12),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(BlinkColors.Glass)
                    .border(1.dp, BlinkColors.Stroke, CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.icon_back),
                    contentDescription = "返回",
                    tint = BlinkColors.TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title,
                color = BlinkColors.TextPrimary,
                style = typography.sub.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        when (feature) {
            "search" -> SearchFeaturePanel(onPlaySongs = onPlaySongs, onSwitchFeature = onSwitchFeature, onClose = onClose)
            // 我的歌单 / 推荐歌单 / 排行榜拆成三个独立入口，进来直接停在对应页签
            "playlist_own" -> PlaylistFeaturePanel(
                currentSong = currentSong,
                onPlaySongs = onPlaySongs,
                onClose = onClose,
                initialTab = 0
            )
            "playlist_rec" -> PlaylistFeaturePanel(
                currentSong = currentSong,
                onPlaySongs = onPlaySongs,
                onClose = onClose,
                initialTab = 1
            )
            "playlist_rank" -> PlaylistFeaturePanel(
                currentSong = currentSong,
                onPlaySongs = onPlaySongs,
                onClose = onClose,
                initialTab = 2
            )
            "fav" -> FavoritesFeaturePanel(onPlaySongs = onPlaySongs, onClose = onClose)
            "recent" -> RecentFeaturePanel(onPlaySongs = onPlaySongs, onClose = onClose)
            "dislike" -> DislikeFeaturePanel()
            "backup" -> BackupFeaturePanel()
            "local" -> LocalFeaturePanel(autoScan = false, onPlaySongs = onPlaySongs, onClose = onClose)
            "local_scan" -> LocalFeaturePanel(autoScan = true, onPlaySongs = onPlaySongs, onClose = onClose)
            "downloads" -> DownloadsFeaturePanel(onPlaySongs = onPlaySongs)
            "playback" -> PlaybackSettingsPanel(onSetSpeed = onSetPlaybackSpeed)
            "sync" -> SyncFeaturePanel()
            "sources" -> SourcesFeaturePanel()
            else -> FeatureHint("暂无内容")
        }
    }
}

// ===== 通用小部件 =====

@Composable
private fun FeatureHint(text: String) {
    val typography = LocalBlinkTypography.current
    Text(
        text = text,
        color = BlinkColors.TextTertiary,
        style = typography.caption,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BlinkDimens.PageHorizontal, vertical = 8.dp)
    )
}

@Composable
private fun FeatureActionChip(text: String, primary: Boolean = false, onClick: () -> Unit) {
    val typography = LocalBlinkTypography.current
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (primary) BlinkColors.Brand else BlinkColors.GhostFill)
            .border(1.dp, if (primary) Color.Transparent else BlinkColors.Stroke, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            text = text,
            color = if (primary) BlinkColors.OnBrand else BlinkColors.TextSecondary,
            style = typography.caption.copy(fontWeight = FontWeight.Medium)
        )
    }
}

@Composable
private fun FeatureSongRow(
    title: String,
    subtitle: String,
    onPlay: () -> Unit,
    onRemove: (() -> Unit)? = null,
    extraText: String? = null,
    onExtra: (() -> Unit)? = null
) {
    val typography = LocalBlinkTypography.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BlinkDimens.PageHorizontal, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = BlinkColors.TextPrimary,
                style = typography.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = BlinkColors.TextTertiary,
                    style = typography.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            text = "播放",
            color = BlinkColors.TextSecondary,
            style = typography.caption,
            modifier = Modifier
                .clickable(onClick = onPlay)
                .padding(8.dp)
        )
        if (extraText != null && onExtra != null) {
            Text(
                text = extraText,
                color = BlinkColors.TextSecondary,
                style = typography.caption,
                modifier = Modifier
                    .clickable(onClick = onExtra)
                    .padding(8.dp)
            )
        }
        if (onRemove != null) {
            Text(
                text = "删除",
                color = BlinkColors.Error,
                style = typography.caption,
                modifier = Modifier
                    .clickable(onClick = onRemove)
                    .padding(8.dp)
            )
        }
    }
}

// ===== 搜索 =====

/** 音质 / 站点小标签（SQ、24bit、酷狗…），照落雪搜索行的样式 */
@Composable
private fun MusicTagBadge(text: String, color: Color) {
    val typography = LocalBlinkTypography.current
    Box(
        modifier = Modifier
            .padding(start = 5.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 4.dp, vertical = 1.dp)
    ) {
        Text(
            text = text,
            color = color,
            style = typography.caption.copy(fontSize = 9.sp),
            maxLines = 1
        )
    }
}

private fun formatMusicDuration(ms: Long): String {
    if (ms <= 0L) return "--:--"
    val total = ms / 1000L
    return "%02d:%02d".format(total / 60L, total % 60L)
}

/** 搜索结果行：歌名 + 音质/站点标签 + 歌手·专辑，右侧时长（和落雪一致） */
@Composable
private fun SearchResultRow(
    track: MusicJsEngine.Track,
    resolving: Boolean,
    onPlay: () -> Unit,
    onFavorite: () -> Unit
) {
    val typography = LocalBlinkTypography.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
            .padding(horizontal = BlinkDimens.PageHorizontal, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = track.name,
                    color = BlinkColors.TextPrimary,
                    style = typography.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (track.quality.isNotBlank()) MusicTagBadge(track.quality, BlinkColors.Brand)
                MusicTagBadge(track.sourceName.ifBlank { "在线" }, BlinkColors.TextTertiary)
            }
            Text(
                text = listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · "),
                color = BlinkColors.TextTertiary,
                style = typography.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = formatMusicDuration(track.durationMs),
            color = BlinkColors.TextTertiary,
            style = typography.caption,
            modifier = Modifier.padding(start = 10.dp)
        )
        Text(
            text = if (resolving) "…" else "收藏",
            color = BlinkColors.TextSecondary,
            style = typography.caption,
            modifier = Modifier
                .clickable(enabled = !resolving, onClick = onFavorite)
                .padding(start = 10.dp, top = 6.dp, bottom = 6.dp)
        )
    }
}

@Composable
private fun SearchFeaturePanel(
    onPlaySongs: (List<MusicLibraryStore.Song>, Int, String) -> Unit,
    onSwitchFeature: (String) -> Unit,
    onClose: () -> Unit
) {
    val typography = LocalBlinkTypography.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<MusicJsEngine.Track>>(emptyList()) }
    var history by remember { mutableStateOf(MusicSourceStore.searchHistory()) }
    var page by remember { mutableStateOf(1) }
    val hasSource = MusicSourceStore.hasSource()
    // 搜索站点：空串表示「聚合」，否则只搜该站点（对齐落雪：聚合大会 + 五个站点）
    var searchSource by remember { mutableStateOf("") }
    // 正在解析播放地址的歌曲，行内提示「解析中」，避免重复点击
    var resolvingKey by remember { mutableStateOf("") }

    fun toast(text: String) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }

    /** 定位正在解析的行 */
    fun trackKey(track: MusicJsEngine.Track): String = track.station + "|" + track.name + "|" + track.artist

    /** 在线搜索结果转成播放用 Track：带上站点和站点 id，播放时直接按站点取流 */
    fun recToTrack(rec: MusicRecommendRepository.RecSong): MusicJsEngine.Track {
        val station = rec.source.ifBlank { "wy" }
        return MusicJsEngine.Track(
            id = rec.songmid.ifBlank { rec.id.toString() },
            name = rec.name,
            artist = rec.artist,
            album = rec.album,
            pic = rec.pic,
            durationMs = rec.durationMs,
            sourceName = MusicRecommendRepository.searchStationName(station),
            neteaseId = if (station == "wy") rec.id else 0L,
            station = station,
            songmid = rec.songmid.ifBlank { if (station == "wy") rec.id.toString() else "" },
            quality = rec.quality
        )
    }

    fun doSearch(keyword: String, targetPage: Int, append: Boolean) {
        val word = keyword.trim()
        if (word.isEmpty()) {
            toast("输入歌名再搜索")
            return
        }
        if (searching) return
        if (!append) {
            MusicSourceStore.addSearchHistory(word)
            history = MusicSourceStore.searchHistory()
            page = 1
        }
        val station = searchSource
        searching = true
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                val recs = if (station.isEmpty()) {
                    // 聚合：五个站点并发搜索后按站点顺序拼接
                    MusicRecommendRepository.searchAllStations(word, targetPage, 30)
                } else {
                    MusicRecommendRepository.searchStation(station, word, targetPage, 30)
                }
                recs.map { recToTrack(it) }
            }
            searching = false
            if (append) {
                val existing = results.map { trackKey(it) }.toHashSet()
                val merged = results.toMutableList()
                found.forEach { track ->
                    if (existing.add(trackKey(track))) merged.add(track)
                }
                results = merged
                page = targetPage
                if (found.isEmpty()) toast("没有更多结果")
            } else {
                results = found
                page = 1
                if (found.isEmpty()) toast("没有搜到结果，换个关键词或换个站点试试")
            }
        }
    }

    fun playTrack(track: MusicJsEngine.Track) {
        if (resolvingKey.isNotEmpty()) return
        resolvingKey = trackKey(track)
        scope.launch {
            val song = try {
                withContext(Dispatchers.IO) { MusicStreamResolver.resolveTrack(track) }
            } catch (th: Throwable) {
                null
            } finally {
                resolvingKey = ""
            }
            if (song == null) {
                toast("取播放地址失败，可换一个来源再试")
                return@launch
            }
            onPlaySongs(listOf(song), 0, track.name)
            onClose()
        }
    }

    fun favoriteTrack(track: MusicJsEngine.Track) {
        if (resolvingKey.isNotEmpty()) return
        resolvingKey = trackKey(track)
        scope.launch {
            val song = withContext(Dispatchers.IO) { MusicStreamResolver.resolveTrack(track) }
            resolvingKey = ""
            if (song == null) {
                toast("取播放地址失败，无法收藏")
                return@launch
            }
            val added = MusicLibraryStore.toggleFavorite(song)
            toast(if (added) "已收藏" else "已取消收藏")
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (!hasSource) {
            FeatureHint("还没有 JS 音源：可以先搜索内置在线曲库，播放更稳建议导入落雪音源脚本")
            Box(modifier = Modifier.padding(horizontal = BlinkDimens.PageHorizontal, vertical = 6.dp)) {
                FeatureActionChip("去导入 JS 音源", primary = true) { onSwitchFeature("sources") }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BlinkDimens.PageHorizontal, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("歌名 / 歌手", color = BlinkColors.TextTertiary, style = typography.caption) },
                textStyle = typography.sub.copy(color = BlinkColors.TextPrimary)
            )
            FeatureActionChip(if (searching) "搜索中…" else "搜索", primary = true) {
                doSearch(query, 1, false)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BlinkDimens.PageHorizontal, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "音质 ${MusicSourceStore.quality()}",
                color = BlinkColors.TextTertiary,
                style = typography.caption
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "在「播放设置」里调整",
                color = BlinkColors.TextTertiary.copy(alpha = 0.7f),
                style = typography.caption
            )
        }
        if (!searching && results.isEmpty() && history.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = BlinkDimens.PageHorizontal, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "历史", color = BlinkColors.TextTertiary, style = typography.caption)
                Spacer(modifier = Modifier.width(8.dp))
                history.take(6).forEach { word ->
                    Text(
                        text = word,
                        color = BlinkColors.TextSecondary,
                        style = typography.caption,
                        modifier = Modifier
                            .padding(end = 10.dp)
                            .clickable {
                                query = word
                                doSearch(word, 1, false)
                            }
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "清空",
                    color = BlinkColors.TextTertiary.copy(alpha = 0.7f),
                    style = typography.caption,
                    modifier = Modifier.clickable {
                        MusicSourceStore.clearSearchHistory()
                        history = emptyList()
                    }
                )
            }
        }
        // 站点筛选：聚合 + 五个站点，与落雪的搜索页一致
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            contentPadding = PaddingValues(horizontal = BlinkDimens.PageHorizontal),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "station_all") {
                FeatureActionChip("聚合", primary = searchSource.isEmpty()) {
                    searchSource = ""
                    if (query.isNotBlank()) doSearch(query, 1, false)
                }
            }
            items(MusicRecommendRepository.searchStations, key = { "station_" + it.key }) { station ->
                FeatureActionChip(station.name, primary = searchSource == station.key) {
                    searchSource = station.key
                    if (query.isNotBlank()) doSearch(query, 1, false)
                }
            }
        }
        if (searching) {
            FeatureHint("正在搜索…")
        }
        if (results.isNotEmpty()) {
            Text(
                text = "共 ${results.size} 首",
                color = BlinkColors.TextTertiary,
                style = typography.caption,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = BlinkDimens.PageHorizontal, vertical = 4.dp)
            )
        }
        LazyColumn(modifier = Modifier.weight(1f)) {
            itemsIndexed(results) { _, track ->
                SearchResultRow(
                    track = track,
                    resolving = resolvingKey == trackKey(track),
                    onPlay = { playTrack(track) },
                    onFavorite = { favoriteTrack(track) }
                )
            }
            if (results.isNotEmpty()) {
                item {
                    Text(
                        text = if (searching) "加载中…" else "加载更多",
                        color = BlinkColors.TextSecondary,
                        style = typography.caption.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !searching) { doSearch(query, page + 1, true) }
                            .padding(vertical = 12.dp),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

// ===== 歌单 =====

@Composable
private fun PlaylistFeaturePanel(
    currentSong: MusicLibraryStore.Song?,
    onPlaySongs: (List<MusicLibraryStore.Song>, Int, String) -> Unit,
    onClose: () -> Unit,
    /** 进入时停留的页签：0 我的歌单 / 1 推荐歌单 / 2 排行榜 */
    initialTab: Int = 0
) {
    val typography = LocalBlinkTypography.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 入口已按功能拆分，面板内不再显示切换页签，tab 固定为进入时的页签
    val tab = initialTab
    var refresh by remember { mutableStateOf(0) }
    val playlists = remember(refresh) { MusicLibraryStore.playlists() }
    // 推荐歌单：与落雪一致，五个站点各自一份歌单广场
    var recSource by remember { mutableStateOf("wy") }
    var recBySource by remember {
        mutableStateOf<Map<String, List<MusicRecommendRepository.RecPlaylist>>>(emptyMap())
    }
    var recLoadingSource by remember { mutableStateOf("") }
    // 排行榜：按站点取榜单，站点选中后各自加载并缓存
    var boardSource by remember { mutableStateOf("wy") }
    var boardsBySource by remember {
        mutableStateOf<Map<String, List<MusicRecommendRepository.RecPlaylist>>>(emptyMap())
    }
    var boardLoading by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var selectedOwnId by remember { mutableStateOf<String?>(null) }
    var selectedRec by remember { mutableStateOf<MusicRecommendRepository.RecPlaylist?>(null) }
    var recSongs by remember { mutableStateOf<List<MusicRecommendRepository.RecSong>>(emptyList()) }
    var recSongsLoading by remember { mutableStateOf(false) }
    var resolving by remember { mutableStateOf(false) }

    fun toast(text: String) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }

    /** 加载指定站点的推荐歌单（已加载过的不重复请求） */
    fun loadRec(source: String) {
        if (recBySource.containsKey(source) || recLoadingSource == source) return
        recLoadingSource = source
        scope.launch {
            val list = withContext(Dispatchers.IO) { MusicRecommendRepository.recommendPlaylists(source) }
            recBySource = recBySource + (source to list)
            if (recLoadingSource == source) recLoadingSource = ""
        }
    }

    /** 加载指定站点的榜单（已加载过的不重复请求） */
    fun loadBoards(source: String) {
        if (boardsBySource.containsKey(source) || boardLoading == source) return
        boardLoading = source
        scope.launch {
            val list = withContext(Dispatchers.IO) { MusicRecommendRepository.boards(source) }
            boardsBySource = boardsBySource + (source to list)
            if (boardLoading == source) boardLoading = ""
        }
    }

    LaunchedEffect(Unit) {
        if (tab == 1) loadRec(recSource)
        if (tab == 2) loadBoards(boardSource)
    }

    fun openRec(pl: MusicRecommendRepository.RecPlaylist) {
        selectedRec = pl
        recSongs = emptyList()
        recSongsLoading = true
        scope.launch {
            val songs = withContext(Dispatchers.IO) {
                try {
                    if (pl.isBoard) {
                        MusicRecommendRepository.boardSongs(pl.source, pl.id)
                    } else {
                        MusicRecommendRepository.recommendSongs(pl.source, pl.id)
                    }
                } catch (th: Throwable) {
                    emptyList()
                }
            }
            recSongs = songs
            recSongsLoading = false
            if (songs.isEmpty()) toast(if (pl.isBoard) "榜单加载失败或为空" else "歌单加载失败或为空")
        }
    }

    /** 先用歌曲自身站点（wy/kg/tx/kw/mg）取流，失败再按「歌名 + 歌手」匹配网易云版本 */
    fun resolveBoardSong(
        rec: MusicRecommendRepository.RecSong,
        source: String
    ): MusicLibraryStore.Song? {
        val station = rec.source.ifBlank { source }
        val neteaseId = if (station == "wy") rec.id else 0L
        val track = MusicJsEngine.Track(
            id = rec.songmid.ifBlank { if (neteaseId > 0L) neteaseId.toString() else rec.name },
            name = rec.name,
            artist = rec.artist,
            album = rec.album,
            pic = rec.pic,
            durationMs = rec.durationMs,
            sourceName = MusicRecommendRepository.boardSourceName(station),
            neteaseId = neteaseId,
            station = station,
            songmid = rec.songmid,
            quality = rec.quality
        )
        // resolveTrack 内部已做「标记音源 → 网易云同曲 → 外链」的兜底
        MusicStreamResolver.resolveTrack(track)?.let { return it }
        if (!MusicSourceStore.hasSource()) return null
        val matched = MusicStreamResolver.findTrackByName(rec.name, rec.artist) ?: return null
        return MusicStreamResolver.resolveTrack(matched)
    }

    /**
     * 播放榜单 / 歌单：整张列表入队（像落雪那样顺着往下播），
     * 只先解析点击的那一首，其余留空由播放器边播边解析。
     */
    fun playQueue(
        allSongs: List<MusicRecommendRepository.RecSong>,
        startIndex: Int,
        source: String,
        queueName: String
    ) {
        if (resolving) return
        val index = startIndex.coerceIn(0, (allSongs.size - 1).coerceAtLeast(0))
        val target = allSongs.getOrNull(index) ?: return
        resolving = true
        scope.launch {
            val first = try {
                withContext(Dispatchers.IO) { resolveBoardSong(target, source) }
            } catch (th: Throwable) {
                null
            } finally {
                resolving = false
            }
            // 首曲取流失败也照常整队起播：播放器会边播边解析，解析不到的自动跳过，
            // 不再像以前那样整张榜单一首都不播
            if (first == null) toast("《${target.name}》暂时取不到地址，先试队列里能播的")
            val queue = allSongs.mapIndexed { i, rec ->
                if (i == index && first != null) {
                    first.copy(artwork = rec.pic.ifBlank { first.artwork })
                } else {
                    val station = rec.source.ifBlank { source }
                    MusicStreamResolver.placeholder(
                        source = station,
                        name = rec.name,
                        artist = rec.artist,
                        artwork = rec.pic,
                        neteaseId = if (station == "wy") rec.id else 0L,
                        songmid = rec.songmid.ifBlank { if (station == "wy") rec.id.toString() else "" }
                    )
                }
            }
            onPlaySongs(queue, index, queueName.ifBlank { target.name })
            onClose()
        }
    }

    val ownSelected = selectedOwnId?.let { id -> playlists.firstOrNull { it.id == id } }
    if (selectedRec != null) {
        val pl = selectedRec!!
        // 排行榜和推荐歌单共用详情：排行榜多展示站点、更新频率与名次
        val isBoard = tab == 2
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = BlinkDimens.PageHorizontal, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isBoard) "‹ 返回榜单" else "‹ 返回歌单",
                    color = BlinkColors.TextSecondary,
                    style = typography.caption,
                    modifier = Modifier.clickable { selectedRec = null }
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = pl.name,
                    color = BlinkColors.TextPrimary,
                    style = typography.sub.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            // 榜单头部：封面 + 站点 / 更新频率 / 歌曲数 + 简介
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = BlinkDimens.PageHorizontal, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PosterImage(
                    url = pl.cover,
                    label = pl.name,
                    modifier = Modifier.size(58.dp),
                    cornerRadius = 12.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = MusicRecommendRepository.boardSourceName(pl.source) +
                            (if (isBoard) " · 排行榜" else " · 歌单"),
                        color = BlinkColors.TextTertiary,
                        style = typography.caption
                    )
                    Text(
                        text = pl.subtitle.ifBlank { "共 ${recSongs.size} 首" },
                        color = BlinkColors.TextSecondary,
                        style = typography.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (pl.description.isNotBlank()) {
                        Text(
                            text = pl.description,
                            color = BlinkColors.TextTertiary,
                            style = typography.caption,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            // 播放全部：整榜入队顺序播放；点单曲则从该首开始顺延
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = BlinkDimens.PageHorizontal, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FeatureActionChip(if (resolving) "解析中…" else "播放全部", primary = true) {
                    if (recSongs.isNotEmpty()) playQueue(recSongs, 0, pl.source, pl.name)
                }
                Text(
                    text = "${recSongs.size} 首 · 顺序播放",
                    color = BlinkColors.TextTertiary,
                    style = typography.caption
                )
            }
            if (recSongsLoading) {
                FeatureHint("正在加载歌曲…")
            } else if (recSongs.isEmpty()) {
                FeatureHint("歌单为空或加载失败")
            } else {
                LazyColumn(modifier = Modifier.weight(1f)) {
                    itemsIndexed(recSongs) { index, rec ->
                        RankSongRow(
                            rank = index + 1,
                            title = rec.name,
                            subtitle = rec.artist,
                            durationText = formatMusicDuration(rec.durationMs),
                            onPlay = { playQueue(recSongs, index, pl.source, pl.name) }
                        )
                    }
                }
            }
        }
        return
    }
    if (ownSelected != null) {
        val pl = ownSelected
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = BlinkDimens.PageHorizontal, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "‹ 返回歌单",
                    color = BlinkColors.TextSecondary,
                    style = typography.caption,
                    modifier = Modifier.clickable { selectedOwnId = null }
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "${pl.name}（${pl.songs.size}）",
                    color = BlinkColors.TextPrimary,
                    style = typography.sub.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = BlinkDimens.PageHorizontal, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FeatureActionChip("播放全部", primary = true) {
                    if (pl.songs.isEmpty()) toast("歌单里还没有歌曲") else {
                        onPlaySongs(pl.songs, 0, pl.name)
                        onClose()
                    }
                }
                if (currentSong != null) {
                    FeatureActionChip("加入当前歌曲") {
                        val added = MusicLibraryStore.addToPlaylist(pl.id, currentSong)
                        toast(if (added) "已加入歌单" else "歌单里已有这首歌")
                        refresh++
                    }
                }
            }
            if (pl.songs.isEmpty()) {
                FeatureHint("歌单里还没有歌曲，播放时点「加入当前歌曲」")
            } else {
                LazyColumn(modifier = Modifier.weight(1f)) {
                    itemsIndexed(pl.songs) { index, song ->
                        FeatureSongRow(
                            title = song.displayTitle,
                            subtitle = song.artist,
                            onPlay = {
                                onPlaySongs(pl.songs, index, pl.name)
                                onClose()
                            },
                            onRemove = {
                                MusicLibraryStore.removeFromPlaylist(pl.id, song.id)
                                refresh++
                            }
                        )
                    }
                }
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        when (tab) {
            0 -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = BlinkDimens.PageHorizontal, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "共 ${playlists.size} 个歌单",
                        color = BlinkColors.TextTertiary,
                        style = typography.caption,
                        modifier = Modifier.weight(1f)
                    )
                    FeatureActionChip("新建歌单", primary = true) { creating = !creating }
                }
                if (creating) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = BlinkDimens.PageHorizontal, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = newName,
                            onValueChange = { newName = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            placeholder = { Text("歌单名称", color = BlinkColors.TextTertiary, style = typography.caption) },
                            textStyle = typography.sub.copy(color = BlinkColors.TextPrimary)
                        )
                        FeatureActionChip("创建", primary = true) {
                            val created = MusicLibraryStore.createPlaylist(newName)
                            if (created == null) {
                                toast("歌单名为空或数量已达上限")
                            } else {
                                newName = ""
                                creating = false
                                refresh++
                                toast("已创建歌单：${created.name}")
                            }
                        }
                    }
                }
                if (playlists.isEmpty()) {
                    FeatureHint("还没有歌单，点右上角「新建歌单」创建一个")
                } else {
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(playlists, key = { it.id }) { pl ->
                            FeatureSongRow(
                                title = pl.name,
                                subtitle = "${pl.songs.size} 首歌曲",
                                onPlay = { selectedOwnId = pl.id },
                                extraText = "删除",
                                onExtra = {
                                    MusicLibraryStore.deletePlaylist(pl.id)
                                    refresh++
                                    toast("已删除歌单：${pl.name}")
                                }
                            )
                        }
                    }
                }
            }
            else -> {
                if (tab == 2) {
                    // 排行榜：对齐落雪，一个站点一组榜单，切站点即切换该站点的全部榜单
                    val sourceList = MusicRecommendRepository.boardSources
                    val boards = boardsBySource[boardSource].orEmpty()
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        contentPadding = PaddingValues(horizontal = BlinkDimens.PageHorizontal),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(sourceList, key = { it.key }) { src ->
                            FeatureActionChip(src.name, primary = boardSource == src.key) {
                                boardSource = src.key
                                loadBoards(src.key)
                            }
                        }
                    }
                    if (boardLoading == boardSource && boards.isEmpty()) {
                        FeatureHint("正在加载${MusicRecommendRepository.boardSourceName(boardSource)}榜单…")
                    } else if (boards.isEmpty()) {
                        FeatureHint("暂无榜单数据，请检查网络后重试")
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = BlinkDimens.PageHorizontal, vertical = 2.dp)
                        ) {
                            item(key = "board_source_header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(4.dp, 16.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(BlinkColors.Brand)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = MusicRecommendRepository.boardSourceName(boardSource),
                                        color = BlinkColors.TextPrimary,
                                        style = typography.sub.copy(fontWeight = FontWeight.SemiBold)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${boards.size} 个榜单",
                                        color = BlinkColors.TextTertiary,
                                        style = typography.caption
                                    )
                                }
                            }
                            items(boards, key = { "${it.source}_${it.id}" }) { pl ->
                                BoardRow(pl = pl, onClick = { openRec(pl) })
                            }
                        }
                    }
                    return@Column
                }
                // 推荐歌单：与落雪一致，五个站点各自一份歌单广场，切站点换一批
                val sourceList2 = MusicRecommendRepository.boardSources
                val list = recBySource[recSource].orEmpty()
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    contentPadding = PaddingValues(horizontal = BlinkDimens.PageHorizontal),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(sourceList2, key = { "rec_${it.key}" }) { src ->
                        FeatureActionChip(src.name, primary = recSource == src.key) {
                            recSource = src.key
                            loadRec(src.key)
                        }
                    }
                }
                if (recLoadingSource == recSource && list.isEmpty()) {
                    FeatureHint("正在加载${MusicRecommendRepository.boardSourceName(recSource)}歌单…")
                } else if (list.isEmpty()) {
                    FeatureHint("暂无数据，请检查网络后重试")
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = BlinkDimens.PageHorizontal, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(list.chunked(3)) { rowItems ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                rowItems.forEach { pl ->
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { openRec(pl) }
                                    ) {
                                        PosterImage(
                                            url = pl.cover,
                                            label = pl.name,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(1f),
                                            cornerRadius = 14.dp
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = pl.name,
                                            color = BlinkColors.TextPrimary,
                                            style = typography.caption,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (pl.subtitle.isNotBlank()) {
                                            Text(
                                                text = pl.subtitle,
                                                color = BlinkColors.TextTertiary,
                                                style = typography.caption,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                repeat(3 - rowItems.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 排行榜单行：封面 + 榜单名 + 更新频率/歌曲数 + 箭头，逐条区分各榜单 */
@Composable
private fun BoardRow(
    pl: MusicRecommendRepository.RecPlaylist,
    onClick: () -> Unit
) {
    val typography = LocalBlinkTypography.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PosterImage(
            url = pl.cover,
            label = pl.name,
            modifier = Modifier.size(52.dp),
            cornerRadius = 10.dp
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = pl.name,
                color = BlinkColors.TextPrimary,
                style = typography.caption.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = pl.subtitle.ifBlank { "榜单" },
                color = BlinkColors.TextTertiary,
                style = typography.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = "›",
            color = BlinkColors.TextTertiary,
            fontSize = 18.sp
        )
    }
}

/** 榜单 / 歌单歌曲行：前 3 名用名次高亮色，点歌名整行播放 */
@Composable
private fun RankSongRow(
    rank: Int,
    title: String,
    subtitle: String,
    onPlay: () -> Unit,
    /** 右侧时长（歌名后面显示时间，和落雪一致） */
    durationText: String = ""
) {
    val typography = LocalBlinkTypography.current
    val rankColor = when (rank) {
        1 -> Color(0xFFFF5A5F)
        2 -> Color(0xFFFF9F1C)
        3 -> Color(0xFFFFC53D)
        else -> BlinkColors.TextTertiary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
            .padding(horizontal = BlinkDimens.PageHorizontal, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (rank < 10) "0$rank" else "$rank",
            color = rankColor,
            style = typography.caption.copy(
                fontWeight = if (rank <= 3) FontWeight.Bold else FontWeight.Normal
            ),
            modifier = Modifier.width(30.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = BlinkColors.TextPrimary,
                style = typography.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = BlinkColors.TextTertiary,
                    style = typography.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (durationText.isNotBlank()) {
            Text(
                text = durationText,
                color = BlinkColors.TextTertiary,
                style = typography.caption,
                modifier = Modifier.padding(start = 10.dp)
            )
        }
    }
}

// ===== 收藏 =====
@Composable
private fun FavoritesFeaturePanel(
    onPlaySongs: (List<MusicLibraryStore.Song>, Int, String) -> Unit,
    onClose: () -> Unit
) {
    val typography = LocalBlinkTypography.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableStateOf(0) }
    val favorites = remember(refresh) { MusicLibraryStore.favorites() }
    val playable = remember(refresh) { favorites.filter { it.url.isNotBlank() } }

    fun toast(text: String) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BlinkDimens.PageHorizontal, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${favorites.size} 首收藏",
                color = BlinkColors.TextTertiary,
                style = typography.caption,
                modifier = Modifier.weight(1f)
            )
            FeatureActionChip("播放全部", primary = true) {
                if (playable.isEmpty()) toast("收藏里暂无可播放歌曲") else {
                    onPlaySongs(playable, 0, "我的收藏")
                    onClose()
                }
            }
        }
        if (favorites.isEmpty()) {
            FeatureHint("还没有收藏歌曲，播放时点右上角心形即可收藏")
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                itemsIndexed(favorites) { index, song ->
                    FeatureSongRow(
                        title = song.displayTitle,
                        subtitle = song.artist,
                        onPlay = {
                            onPlaySongs(favorites, index, "我的收藏")
                            onClose()
                        },
                        extraText = "下载",
                        onExtra = {
                            if (song.url.isBlank()) {
                                toast("缺少播放地址")
                            } else if (MusicDownloader.isDownloaded(song.id)) {
                                toast("已下载")
                            } else {
                                toast("开始下载：${song.title}")
                                MusicDownloader.download(song) { path ->
                                    scope.launch {
                                        toast(if (path.isNotEmpty()) "下载完成：${song.title}" else "下载失败")
                                    }
                                }
                            }
                        },
                        onRemove = {
                            MusicLibraryStore.removeFavorite(song.id)
                            refresh++
                            toast("已取消收藏")
                        }
                    )
                }
            }
        }
    }
}

// ===== 最近播放 =====

/** 最近播放：按播放时间倒序，最多 100 首，播放过的歌自动记录（参考落雪的已播放列表） */
@Composable
private fun RecentFeaturePanel(
    onPlaySongs: (List<MusicLibraryStore.Song>, Int, String) -> Unit,
    onClose: () -> Unit
) {
    val typography = LocalBlinkTypography.current
    val context = LocalContext.current
    var refresh by remember { mutableStateOf(0) }
    val recentSongs = remember(refresh) { MusicLibraryStore.recent() }

    fun toast(text: String) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BlinkDimens.PageHorizontal, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "最近播放 ${recentSongs.size} 首",
                color = BlinkColors.TextTertiary,
                style = typography.caption,
                modifier = Modifier.weight(1f)
            )
            FeatureActionChip("播放全部", primary = true) {
                if (recentSongs.isEmpty()) toast("还没有播放记录") else {
                    onPlaySongs(recentSongs, 0, "最近播放")
                    onClose()
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            FeatureActionChip("清空") {
                if (recentSongs.isEmpty()) {
                    toast("还没有播放记录")
                } else {
                    MusicLibraryStore.clearRecent()
                    refresh++
                    toast("已清空最近播放")
                }
            }
        }
        if (recentSongs.isEmpty()) {
            FeatureHint("播放过的歌曲会自动记录在这里，最多保留 100 首")
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                itemsIndexed(recentSongs) { index, song ->
                    FeatureSongRow(
                        title = song.displayTitle,
                        subtitle = song.artist,
                        onPlay = {
                            onPlaySongs(recentSongs, index, "最近播放")
                            onClose()
                        },
                        onRemove = {
                            MusicLibraryStore.removeRecent(song.id)
                            refresh++
                        }
                    )
                }
            }
        }
    }
}

// ===== 不喜欢列表 =====

/** 不喜欢规则管理：歌名 / 歌手 / 歌名 + 歌手，命中后播放自动跳过 */
@Composable
private fun DislikeFeaturePanel() {
    val typography = LocalBlinkTypography.current
    val context = LocalContext.current
    var refresh by remember { mutableStateOf(0) }
    val rules = remember(refresh) { MusicDislikeStore.rules() }

    fun toast(text: String) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BlinkDimens.PageHorizontal, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "共 ${rules.size} 条规则",
                color = BlinkColors.TextTertiary,
                style = typography.caption,
                modifier = Modifier.weight(1f)
            )
            FeatureActionChip("清空") {
                if (rules.isEmpty()) {
                    toast("还没有规则")
                } else {
                    MusicDislikeStore.clear()
                    refresh++
                    toast("已清空不喜欢列表")
                }
            }
        }
        FeatureHint("命中的歌曲播放时会自动跳过；在播放列表里长按歌曲，点「不喜欢」即可加入")
        if (rules.isEmpty()) {
            FeatureHint("还没有不喜欢规则")
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                itemsIndexed(rules) { _, rule ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = BlinkDimens.PageHorizontal, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = rule.text,
                            color = BlinkColors.TextPrimary,
                            style = typography.caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "删除",
                            color = BlinkColors.Error,
                            style = typography.caption,
                            modifier = Modifier
                                .clickable {
                                    MusicDislikeStore.remove(rule)
                                    refresh++
                                }
                                .padding(8.dp)
                        )
                    }
                }
            }
        }
    }
}

// ===== 备份与恢复 =====

/** 备份：收藏 / 歌单 / 最近播放 / 不喜欢列表导出为 JSON 文件，也可从备份文件导入 */
@Composable
private fun BackupFeaturePanel() {
    val typography = LocalBlinkTypography.current
    val context = LocalContext.current
    var status by remember { mutableStateOf("") }
    var refresh by remember { mutableStateOf(0) }
    val summary = remember(refresh) {
        "收藏 ${MusicLibraryStore.favorites().size} 首 · 歌单 ${MusicLibraryStore.playlists().size} 个 · " +
            "最近播放 ${MusicLibraryStore.recent().size} 首 · 不喜欢 ${MusicDislikeStore.rules().size} 条"
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        status = try {
            val text = MusicBackupStore.exportJson()
            context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
            "备份已导出"
        } catch (th: Throwable) {
            "导出失败：${th.message ?: "未知错误"}"
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        status = try {
            val text = context.contentResolver.openInputStream(uri)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            MusicBackupStore.importJson(text)
        } catch (th: Throwable) {
            "导入失败：${th.message ?: "文件格式不对"}"
        }
        refresh++
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = BlinkDimens.PageHorizontal)
    ) {
        Text(
            text = summary,
            color = BlinkColors.TextTertiary,
            style = typography.caption,
            modifier = Modifier.padding(vertical = 6.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FeatureActionChip("导出备份", primary = true) {
                val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.getDefault())
                    .format(java.util.Date())
                exportLauncher.launch("blinkbox-music-$stamp.json")
            }
            FeatureActionChip("导入备份") {
                importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            }
        }
        if (status.isNotEmpty()) FeatureHint(status)
        FeatureHint("备份内容：收藏歌曲、我的歌单、最近播放、不喜欢列表；导入时自动去重，不会覆盖已有数据")
    }
}

// ===== 本地音乐 =====

@Composable
private fun LocalFeaturePanel(
    autoScan: Boolean,
    onPlaySongs: (List<MusicLibraryStore.Song>, Int, String) -> Unit,
    onClose: () -> Unit
) {
    val typography = LocalBlinkTypography.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scanning by remember { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(0) }
    val localSongs = remember(refresh) {
        MusicLibraryStore.favorites().filter { it.sourceKey == "local" }
    }

    fun toast(text: String) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }

    fun scan() {
        if (scanning) return
        scanning = true
        scope.launch {
            val scanned = withContext(Dispatchers.IO) {
                try {
                    LocalMusicScanner.scan(context)
                } catch (th: Throwable) {
                    emptyList()
                }
            }
            scanning = false
            if (scanned.isEmpty()) {
                toast("没有扫到本地音乐")
                return@launch
            }
            val existing = MusicLibraryStore.favorites().map { it.id }.toHashSet()
            var added = 0
            scanned.forEach { song ->
                if (!existing.contains(song.id)) {
                    MusicLibraryStore.toggleFavorite(song)
                    added++
                }
            }
            refresh++
            toast(if (added > 0) "已加入 $added 首本地音乐" else "本地音乐已在列表里")
        }
    }

    LaunchedEffect(autoScan) {
        if (autoScan) scan()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BlinkDimens.PageHorizontal, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "共 ${localSongs.size} 首本地音乐",
                color = BlinkColors.TextTertiary,
                style = typography.caption,
                modifier = Modifier.weight(1f)
            )
            FeatureActionChip(if (scanning) "扫描中…" else "扫描本地音乐", primary = true) { scan() }
        }
        if (localSongs.isEmpty()) {
            FeatureHint("点右上角「扫描本地音乐」，扫出的歌曲会直接加入这里")
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                itemsIndexed(localSongs) { index, song ->
                    FeatureSongRow(
                        title = song.displayTitle,
                        subtitle = song.artist,
                        onPlay = {
                            onPlaySongs(localSongs, index, "本地音乐")
                            onClose()
                        },
                        onRemove = {
                            MusicLibraryStore.removeFavorite(song.id)
                            refresh++
                        }
                    )
                }
            }
        }
    }
}

// ===== 下载管理 =====

@Composable
private fun DownloadsFeaturePanel(
    onPlaySongs: (List<MusicLibraryStore.Song>, Int, String) -> Unit
) {
    val typography = LocalBlinkTypography.current
    val context = LocalContext.current
    var refresh by remember { mutableStateOf(0) }
    val songs = remember(refresh) { MusicDownloader.downloadedSongs() }

    fun toast(text: String) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BlinkDimens.PageHorizontal, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (songs.isEmpty()) "还没有下载的歌曲" else "已下载 ${songs.size} 首 · 离线可播",
                color = BlinkColors.TextTertiary,
                style = typography.caption,
                modifier = Modifier.weight(1f)
            )
            if (songs.isNotEmpty()) {
                FeatureActionChip("清空全部") {
                    MusicDownloader.clearAll()
                    refresh++
                    toast("已清空全部下载")
                }
            }
        }
        if (songs.isEmpty()) {
            FeatureHint("在收藏列表点歌曲右侧「下载」即可下载，下载后断网也能播")
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                itemsIndexed(songs) { index, song ->
                    FeatureSongRow(
                        title = song.displayTitle,
                        subtitle = song.artist,
                        onPlay = {
                            onPlaySongs(songs, index, "已下载")
                        },
                        onRemove = {
                            MusicDownloader.delete(song.id)
                            refresh++
                            toast("已删除下载")
                        }
                    )
                }
            }
        }
    }
}

// ===== 多端同步 =====

@Composable
private fun SyncFeaturePanel() {
    val typography = LocalBlinkTypography.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(MusicSyncClient.serverUrl()) }
    var secret by remember { mutableStateOf(MusicSyncClient.secret()) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(if (MusicSyncClient.isConfigured()) "已配置同步服务器" else "未配置同步服务器") }

    fun toast(text: String) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = BlinkDimens.PageHorizontal),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("服务器地址 http://192.168.x.x:4321", color = BlinkColors.TextTertiary, style = typography.caption) },
            textStyle = typography.sub.copy(color = BlinkColors.TextPrimary)
        )
        OutlinedTextField(
            value = secret,
            onValueChange = { secret = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("同步密钥", color = BlinkColors.TextTertiary, style = typography.caption) },
            textStyle = typography.sub.copy(color = BlinkColors.TextPrimary)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FeatureActionChip(if (busy) "同步中…" else "保存并同步", primary = true) {
                if (busy) return@FeatureActionChip
                if (url.isBlank() || secret.isBlank()) {
                    toast("请填写服务器地址和密钥")
                    return@FeatureActionChip
                }
                MusicSyncClient.configure(url, secret)
                busy = true
                status = "同步中…"
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        val pushed = MusicSyncClient.push()
                        val pulled = MusicSyncClient.pull()
                        pushed && pulled
                    }
                    busy = false
                    status = if (ok) "同步完成" else "同步失败，请检查服务器"
                    toast(status)
                }
            }
            FeatureActionChip("仅推送") {
                if (busy) return@FeatureActionChip
                if (url.isBlank() || secret.isBlank()) {
                    toast("请填写服务器地址和密钥")
                    return@FeatureActionChip
                }
                MusicSyncClient.configure(url, secret)
                busy = true
                status = "推送中…"
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { MusicSyncClient.push() }
                    busy = false
                    status = if (ok) "推送完成" else "推送失败"
                    toast(status)
                }
            }
            FeatureActionChip("仅拉取") {
                if (busy) return@FeatureActionChip
                if (url.isBlank() || secret.isBlank()) {
                    toast("请填写服务器地址和密钥")
                    return@FeatureActionChip
                }
                MusicSyncClient.configure(url, secret)
                busy = true
                status = "拉取中…"
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { MusicSyncClient.pull() }
                    busy = false
                    status = if (ok) "拉取完成" else "拉取失败"
                    toast(status)
                }
            }
        }
        FeatureHint(status)
        FeatureHint("兼容 lx-music-sync-server 协议，同步收藏与歌单，不同步下载文件")
    }
}

// ===== 播放设置 =====

/** 播放设置：音质档位、播放速度与播放行为，参考落雪设置页的「播放」分组 */
@Composable
private fun PlaybackSettingsPanel(onSetSpeed: (Float) -> Unit = {}) {
    val typography = LocalBlinkTypography.current
    var quality by remember { mutableStateOf(MusicSourceStore.quality()) }
    var autoSkip by remember { mutableStateOf(MusicSourceStore.autoSkipBadSong()) }
    var speed by remember { mutableStateOf(HawkConfig.playSpeed()) }
    var lyricSize by remember { mutableStateOf(DesktopLyricService.fontSize()) }
    var lyricAlpha by remember { mutableStateOf(DesktopLyricService.alphaPercent()) }
    var lyricLocked by remember { mutableStateOf(DesktopLyricService.isLocked()) }
    val qualityOptions = listOf("128k", "320k", "flac", "flac24bit")
    val qualityLabels = mapOf(
        "128k" to "标准 128k",
        "320k" to "较高 320k",
        "flac" to "无损 FLAC",
        "flac24bit" to "Hi-Res 24bit"
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = BlinkDimens.PageHorizontal)
    ) {
        Text(
            text = "播放音质",
            color = BlinkColors.TextSecondary,
            style = typography.sub.copy(fontWeight = FontWeight.SemiBold)
        )
        Spacer(modifier = Modifier.height(6.dp))
        qualityOptions.forEach { option ->
            val selected = quality == option
            FeatureSongRow(
                title = qualityLabels[option] ?: option,
                subtitle = if (option == "flac24bit") "脚本不支持时自动降级到 FLAC / 320k" else if (selected) "当前音质" else "",
                onPlay = {
                    quality = option
                    MusicSourceStore.setQuality(option)
                },
                extraText = if (selected) "✓" else null
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "播放行为",
            color = BlinkColors.TextSecondary,
            style = typography.sub.copy(fontWeight = FontWeight.SemiBold)
        )
        Spacer(modifier = Modifier.height(6.dp))
        FeatureSongRow(
            title = "自动跳过无法播放的歌曲",
            subtitle = if (autoSkip) "当前：开启，取流失败自动切下一首" else "当前：关闭，失败后停在当前歌曲",
            onPlay = {
                autoSkip = !autoSkip
                MusicSourceStore.setAutoSkipBadSong(autoSkip)
            },
            extraText = if (autoSkip) "开" else "关"
        )
        FeatureHint("音质取决于 JS 音源支持的档位，不支持的会自动降级；歌单 / 榜单取流同样遵循该设置")
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "播放速度",
            color = BlinkColors.TextSecondary,
            style = typography.sub.copy(fontWeight = FontWeight.SemiBold)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { option ->
                val selected = Math.abs(speed - option) < 0.01f
                val label = if (option == 1.0f) "1.0x" else "${option}x"
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) BlinkColors.Brand else BlinkColors.GhostFill)
                        .border(
                            1.dp,
                            if (selected) Color.Transparent else BlinkColors.Stroke,
                            RoundedCornerShape(12.dp)
                        )
                        .clickable {
                            speed = option
                            onSetSpeed(option)
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = label,
                        color = if (selected) BlinkColors.OnBrand else BlinkColors.TextSecondary,
                        style = typography.caption.copy(fontWeight = FontWeight.Medium)
                    )
                }
            }
        }
        FeatureHint("播放速度会记住，下一首歌 / 下次启动沿用；听书类长音频适合 1.25x ~ 1.5x")
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "桌面歌词",
            color = BlinkColors.TextSecondary,
            style = typography.sub.copy(fontWeight = FontWeight.SemiBold)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(14, 16, 18, 20).forEach { size ->
                FeatureActionChip(
                    text = when (size) {
                        14 -> "小"
                        16 -> "标准"
                        18 -> "大"
                        else -> "特大"
                    },
                    primary = lyricSize == size
                ) {
                    lyricSize = size
                    DesktopLyricService.setFontSize(size)
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(60, 85, 100).forEach { alpha ->
                FeatureActionChip(text = "透明度 $alpha%", primary = lyricAlpha == alpha) {
                    lyricAlpha = alpha
                    DesktopLyricService.setAlphaPercent(alpha)
                }
            }
            FeatureActionChip(text = if (lyricLocked) "已锁定" else "锁定位置", primary = lyricLocked) {
                lyricLocked = !lyricLocked
                DesktopLyricService.setLocked(lyricLocked)
            }
        }
        FeatureHint("桌面歌词开关在播放页右上角设置里；锁定后悬浮歌词不会被拖动，避免误碰")
    }
}

// ===== JS 音源管理 =====

@Composable
private fun SourcesFeaturePanel() {
    val typography = LocalBlinkTypography.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableStateOf(0) }
    val sources = remember(refresh) { MusicSourceStore.sources() }
    var urlInput by remember { mutableStateOf("") }
    var sourceInput by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf(false) }

    fun toast(text: String) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }

    val pickFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    var name = ""
                    context.contentResolver.query(
                        uri,
                        arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                            if (idx >= 0) name = cursor.getString(idx) ?: ""
                        }
                    }
                    val code = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                    if (code.isBlank()) null else name.substringBeforeLast(".") to code
                } catch (th: Throwable) {
                    null
                }
            }
            if (result == null) {
                toast("读取音源文件失败")
            } else {
                MusicSourceStore.addSource(result.first, result.second)
                refresh++
                toast("音源已导入，共 ${MusicSourceStore.sources().size} 个")
            }
        }
    }

    fun importFromUrl() {
        val url = urlInput.trim()
        if (!url.startsWith("http")) {
            toast("请输入 http(s) 链接")
            return
        }
        if (importing) return
        importing = true
        scope.launch {
            val code = withContext(Dispatchers.IO) {
                try {
                    val request = okhttp3.Request.Builder().url(url).get().build()
                    com.github.tvbox.osc.util.OkGoHelper.getDefaultClient()?.newCall(request)?.execute()?.use { response ->
                        if (response.isSuccessful) response.body()?.string() ?: "" else ""
                    } ?: ""
                } catch (th: Throwable) {
                    ""
                }
            }
            importing = false
            if (code.isBlank()) {
                toast("下载音源失败")
                return@launch
            }
            val name = url.substringBefore('?').substringAfterLast('/').substringBeforeLast(".")
            MusicSourceStore.addSource(name, code)
            urlInput = ""
            refresh++
            toast("音源已导入，共 ${MusicSourceStore.sources().size} 个")
        }
    }

    fun importPasted() {
        val input = sourceInput.trim()
        if (input.isEmpty()) {
            toast("请粘贴音源脚本内容")
            return
        }
        MusicSourceStore.addSource("", input)
        sourceInput = ""
        refresh++
        toast("音源已导入，共 ${MusicSourceStore.sources().size} 个")
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = BlinkDimens.PageHorizontal, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Text(
                text = "共 ${sources.size} 个音源 · 支持粘贴 / 链接 / 本地文件导入",
                color = BlinkColors.TextTertiary,
                style = typography.caption
            )
        }
        if (sources.isEmpty()) {
            item {
                Text(
                    text = "还没有音源，先导入一个落雪 JS 音源（如 sixyin / huibq / flower）",
                    color = BlinkColors.TextTertiary,
                    style = typography.caption
                )
            }
        } else {
            items(sources, key = { it.id }) { source ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = source.name,
                        color = BlinkColors.TextPrimary,
                        style = typography.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "删除",
                        color = BlinkColors.Error,
                        style = typography.caption,
                        modifier = Modifier
                            .clickable {
                                MusicSourceStore.removeSource(source.id)
                                refresh++
                                toast("已删除音源：${source.name}")
                            }
                            .padding(8.dp)
                    )
                }
            }
        }
        item {
            OutlinedTextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("音源 JS 链接 https://...", color = BlinkColors.TextTertiary, style = typography.caption) },
                textStyle = typography.sub.copy(color = BlinkColors.TextPrimary)
            )
        }
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FeatureActionChip(if (importing) "下载中…" else "从链接导入", primary = true) { importFromUrl() }
                FeatureActionChip("本地文件导入") { pickFile.launch(arrayOf("*/*")) }
            }
        }
        item {
            OutlinedTextField(
                value = sourceInput,
                onValueChange = { sourceInput = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 5,
                placeholder = { Text("或粘贴 JS 脚本内容", color = BlinkColors.TextTertiary, style = typography.caption) },
                textStyle = typography.sub.copy(color = BlinkColors.TextPrimary)
            )
        }
        item {
            FeatureActionChip("粘贴导入", primary = true) { importPasted() }
        }
    }
}
