package com.github.tvbox.osc.ui.activity

import android.widget.Toast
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.R
import com.github.tvbox.osc.base.ComposeActivity
import com.github.tvbox.osc.ui.component.BlinkButton
import com.github.tvbox.osc.ui.component.BlinkButtonStyle
import com.github.tvbox.osc.ui.component.BlinkDialog
import com.github.tvbox.osc.ui.component.PosterImage
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography
import com.github.tvbox.osc.player.music.MusicJsEngine
import com.github.tvbox.osc.util.LocalMusicScanner
import com.github.tvbox.osc.util.MusicDownloader
import com.github.tvbox.osc.util.MusicLibraryStore
import com.github.tvbox.osc.util.MusicQueueStore
import com.github.tvbox.osc.util.MusicRecommendRepository
import com.github.tvbox.osc.util.MusicSourceStore
import com.github.tvbox.osc.util.MusicSyncClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 我的音乐：收藏歌曲、自建歌单与上次播放队列（杀进程后可继续播放）。
 */
class MusicActivity : ComposeActivity() {

    private var favorites by mutableStateOf<List<MusicLibraryStore.Song>>(emptyList())
    private var playlists by mutableStateOf<List<MusicLibraryStore.Playlist>>(emptyList())
    private var queue by mutableStateOf<MusicQueueStore.Snapshot?>(null)
    private var selectedPlaylistId by mutableStateOf<String?>(null)
    /** 顶部 Tab：fav 收藏 / playlist 歌单 / local 本地 / queue 继续播放 */
    private var topTab by mutableStateOf("fav")
    /** 0 无弹窗，1 新建歌单，2 重命名歌单，3 在线搜歌，4 音源管理，5 下载管理 */
    private var dialogMode by mutableStateOf(0)
    private var nameInput by mutableStateOf("")
    private val ioScope = CoroutineScope(Dispatchers.Main)
    private var searching by mutableStateOf(false)
    private var searchResults by mutableStateOf<List<MusicJsEngine.Track>>(emptyList())
    private var searchQuery by mutableStateOf("")
    private var searchHistory by mutableStateOf<List<String>>(emptyList())
    private var localScanning by mutableStateOf(false)
    private var sourceInput by mutableStateOf("")
    private var showImportInput by mutableStateOf(false)
    private var syncUrlInput by mutableStateOf("")
    private var syncKeyInput by mutableStateOf("")
    private var moreMenuExpanded by mutableStateOf(false)
    private var sourceUrlInput by mutableStateOf("")
    private var sourceImporting by mutableStateOf(false)
    private var downloadedSongs by mutableStateOf<List<MusicLibraryStore.Song>>(emptyList())
    private var searchPage by mutableStateOf(1)
    /** 音源列表版本号：导入/删除后自增触发弹窗刷新 */
    private var sourceVersion by mutableStateOf(0)
    // 在线推荐歌单 / 排行榜：JS 音源脚本本身不带歌单，这里用公开接口拉取，播放时再走 JS 音源取流
    private var recPlaylists by mutableStateOf<List<MusicRecommendRepository.RecPlaylist>>(emptyList())
    private var topLists by mutableStateOf<List<MusicRecommendRepository.RecPlaylist>>(emptyList())
    private var recLoading by mutableStateOf(false)
    private var recLoaded by mutableStateOf(false)
    private var recFailed by mutableStateOf(false)
    private var selectedRecId by mutableStateOf<Long?>(null)
    private var selectedRecName by mutableStateOf("")
    private var selectedRecCover by mutableStateOf("")
    private var recSongs by mutableStateOf<List<MusicRecommendRepository.RecSong>>(emptyList())
    private var recSongsLoading by mutableStateOf(false)
    /** 从播放器设置面板跳转过来时要执行的动作：scan 扫描本地 / sync 多端同步 */
    private var pendingAction by mutableStateOf("")

    /** 本地文件选择器：从设备选一个 .js 音源脚本导入 */
    private val pickSourceFile = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        ioScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    var name = ""
                    contentResolver.query(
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
                    val code = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                    if (code.isBlank()) null else name.substringBeforeLast(".") to code
                } catch (th: Throwable) {
                    null
                }
            }
            if (result == null) {
                toast("读取音源文件失败")
            } else {
                MusicSourceStore.addSource(result.first, result.second)
                sourceVersion++
                toast("音源已导入，共 ${MusicSourceStore.sources().size} 个")
            }
        }
    }

    override fun init() {
        super.init()
        load()
        // 播放器设置面板跳转参数：指定 Tab / 弹窗 / 动作
        val tab = intent?.getStringExtra("music_tab")
        if (!tab.isNullOrBlank()) topTab = tab
        val dlg = intent?.getIntExtra("music_dialog", 0) ?: 0
        if (dlg > 0) dialogMode = dlg
        val action = intent?.getStringExtra("music_action")
        if (!action.isNullOrBlank()) pendingAction = action
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        favorites = MusicLibraryStore.favorites()
        playlists = MusicLibraryStore.playlists()
        queue = MusicQueueStore.load()
        downloadedSongs = MusicDownloader.downloadedSongs()
        val selected = selectedPlaylistId
        if (selected != null && playlists.none { it.id == selected }) {
            selectedPlaylistId = null
        }
    }

    private fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    /** 导入落雪 JS 音源：用户粘贴 .js 脚本内容，追加到音源列表 */
    private fun importSource() {
        val input = sourceInput.trim()
        if (input.isEmpty()) {
            toast("请粘贴音源脚本内容")
            return
        }
        MusicSourceStore.addSource("", input)
        sourceInput = ""
        sourceVersion++
        toast("音源已导入，共 ${MusicSourceStore.sources().size} 个")
    }

    /** 从链接导入 JS 音源：下载脚本内容后追加，用链接文件名做音源名 */
    private fun importSourceFromUrl() {
        val url = sourceUrlInput.trim()
        if (!url.startsWith("http")) {
            toast("请输入 http(s) 链接")
            return
        }
        if (sourceImporting) return
        sourceImporting = true
        ioScope.launch {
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
            sourceImporting = false
            if (code.isBlank()) {
                toast("下载音源失败")
                return@launch
            }
            val name = url.substringBefore('?').substringAfterLast('/').substringBeforeLast(".")
            MusicSourceStore.addSource(name, code)
            sourceUrlInput = ""
            sourceVersion++
            toast("音源已导入，共 ${MusicSourceStore.sources().size} 个")
        }
    }

    /** 播放已下载歌曲：离线可播 */
    private fun playDownloaded(index: Int) {
        val list = downloadedSongs
        if (list.isEmpty()) {
            toast("暂无可播放的下载歌曲")
            return
        }
        MusicPlayActivity.start(
            this,
            MusicQueueStore.snapshotFor(
                vodId = "music_downloaded",
                queueName = "已下载",
                artwork = list.firstOrNull()?.artwork.orEmpty(),
                songs = list,
                startIndex = index.coerceIn(0, list.lastIndex)
            )
        )
    }

    /** 删除单首下载：删文件 + 移出列表 */
    private fun deleteDownload(song: MusicLibraryStore.Song) {
        MusicDownloader.delete(song.id)
        load()
        toast("已删除下载")
    }

    /** 清空全部下载 */
    private fun clearDownloads() {
        MusicDownloader.clearAll()
        load()
        toast("已清空下载")
    }

    private fun doSearch(keywordOverride: String = searchQuery, page: Int = 1, append: Boolean = false) {
        val keyword = keywordOverride.trim()
        if (keyword.isEmpty()) {
            toast("输入歌名再搜索")
            return
        }
        if (!MusicSourceStore.hasSource()) {
            toast("请先导入音源")
            return
        }
        if (!append) {
            MusicSourceStore.addSearchHistory(keyword)
            refreshSearchHistory()
            searchPage = 1
        }
        searching = true
        ioScope.launch {
            // 遍历所有音源搜索，结果合并并标注来源；某音源失败不影响其他
            val results = withContext(Dispatchers.IO) {
                val all = ArrayList<MusicJsEngine.Track>()
                for (source in MusicSourceStore.sources()) {
                    var engine: MusicJsEngine? = null
                    try {
                        engine = MusicJsEngine(source.code)
                        val found = engine.search(keyword, page)
                        // 导出式脚本没标来源的补上音源名；落雪脚本已标「网易云」的多源结果去重
                        all.addAll(found.map { if (it.sourceName.isBlank()) it.copy(sourceName = source.name) else it })
                    } catch (th: Throwable) {
                        // 单源失败跳过
                    } finally {
                        engine?.destroy()
                    }
                }
                all
            }
            searching = false
            if (append) {
                // 加载更多：按「来源 + id」去重后追加
                val existing = searchResults.map { it.sourceName + "|" + it.id }.toHashSet()
                val merged = searchResults.toMutableList()
                results.forEach { track ->
                    if (existing.add(track.sourceName + "|" + track.id)) merged.add(track)
                }
                searchResults = merged
                searchPage = page
                if (results.isEmpty()) toast("没有更多结果")
            } else {
                searchResults = results
                searchPage = 1
                if (results.isEmpty()) toast("没有搜到结果")
            }
        }
    }

    private fun refreshSearchHistory() {
        searchHistory = MusicSourceStore.searchHistory()
    }

    /** 多端同步弹窗：配置服务器后拉取/推送 */
    private fun openSyncDialog() {
        if (MusicSyncClient.isConfigured()) {
            // 已配置：直接拉取，顺便推送本地
            toast("同步中…")
            ioScope.launch {
                val ok = withContext(Dispatchers.IO) {
                    MusicSyncClient.push()
                    MusicSyncClient.pull()
                }
                load()
                toast(if (ok) "同步完成" else "同步失败，请检查服务器")
            }
            return
        }
        syncUrlInput = MusicSyncClient.serverUrl()
        syncKeyInput = MusicSyncClient.secret()
        // 用纵向 EditText 容器收集服务器地址 + 密钥
        val container = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(40, 20, 40, 0)
        }
        val urlField = android.widget.EditText(this).apply {
            hint = "服务器地址 http://192.168.x.x:4321"
            setText(syncUrlInput)
        }
        val keyField = android.widget.EditText(this).apply {
            hint = "同步密钥"
            setText(syncKeyInput)
        }
        container.addView(urlField)
        container.addView(keyField)
        android.app.AlertDialog.Builder(this)
            .setTitle("配置同步服务器")
            .setView(container)
            .setPositiveButton("保存并同步") { _, _ ->
                MusicSyncClient.configure(urlField.text.toString(), keyField.text.toString())
                openSyncDialog()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /** 下载歌曲到本地，离线可播 */
    private fun downloadSong(song: MusicLibraryStore.Song) {
        if (song.url.isBlank()) {
            toast("缺少播放地址")
            return
        }
        if (MusicDownloader.isDownloaded(song.id)) {
            toast("已下载")
            return
        }
        toast("开始下载：${song.title}")
        MusicDownloader.download(song) { path ->
            runOnUiThread {
                if (path.isNotEmpty()) {
                    toast("下载完成：${song.title}")
                    load()
                } else {
                    toast("下载失败")
                }
            }
        }
    }

    /** 扫描本地音乐，扫出的歌曲直接收藏，重复的（同 id）跳过 */
    private fun scanLocalMusic() {
        if (localScanning) return
        localScanning = true
        ioScope.launch {
            val scanned = withContext(Dispatchers.IO) {
                try {
                    LocalMusicScanner.scan(this@MusicActivity)
                } catch (th: Throwable) {
                    emptyList()
                }
            }
            localScanning = false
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
            load()
            toast(if (added > 0) "已加入 $added 首本地音乐" else "本地音乐已在收藏里")
        }
    }

    /**
     * 按音源回退取播放地址：优先用结果标注的音源，失败则依次尝试其他音源。
     * 拿不到返回 null。
     */
    private fun resolveSong(track: MusicJsEngine.Track): MusicLibraryStore.Song? {
        val qualities = MusicSourceStore.qualityFallback()
        val sources = MusicSourceStore.sources()
        // 优先顺序：标注的源排最前
        val ordered = sources.sortedByDescending { it.name == track.sourceName }
        for (source in ordered) {
            var engine: MusicJsEngine? = null
            try {
                engine = MusicJsEngine(source.code)
                val url = engine.songUrl(track, qualities)
                if (url.isNotEmpty()) {
                    return MusicLibraryStore.Song(
                        id = MusicLibraryStore.songId("lx", track.name, track.artist, url),
                        title = track.name,
                        artist = track.artist,
                        url = url,
                        artwork = track.pic,
                        sourceKey = "lx"
                    )
                }
            } catch (th: Throwable) {
                // 单源失败继续下一个
            } finally {
                engine?.destroy()
            }
        }
        // 兜底：JS 音源拿不到地址时，用网易云外链（128k mp3）直接播
        if (track.neteaseId > 0L) {
            val fallback = MusicRecommendRepository.outerUrl(track.neteaseId)
            if (fallback.isNotEmpty()) {
                return MusicLibraryStore.Song(
                    id = MusicLibraryStore.songId("wy", track.name, track.artist, fallback),
                    title = track.name,
                    artist = track.artist,
                    url = fallback,
                    artwork = track.pic,
                    sourceKey = "wy"
                )
            }
        }
        return null
    }

    /** 播放单曲：先取真实播放地址，再落成 Song 走现有播放链路 */
    private fun playTrack(track: MusicJsEngine.Track) {
        searching = true
        ioScope.launch {
            val song = withContext(Dispatchers.IO) { resolveSong(track) }
            searching = false
            if (song == null) {
                toast("取播放地址失败")
                return@launch
            }
            MusicPlayActivity.start(
                this@MusicActivity,
                MusicQueueStore.snapshotFor(
                    vodId = "music_lx",
                    queueName = track.name,
                    artwork = song.artwork,
                    songs = listOf(song),
                    startIndex = 0
                )
            )
        }
    }

    private fun favoriteTrack(track: MusicJsEngine.Track) {
        ioScope.launch {
            val song = withContext(Dispatchers.IO) { resolveSong(track) }
            if (song == null) {
                toast("取播放地址失败，无法收藏")
                return@launch
            }
            MusicLibraryStore.toggleFavorite(song)
            load()
            toast("已收藏")
        }
    }

    private fun playFavorites(index: Int) {
        val playable = favorites.filter { it.url.isNotBlank() }
        if (playable.isEmpty()) {
            toast("收藏里暂无可播放歌曲")
            return
        }
        val target = favorites.getOrNull(index)
        val start = playable.indexOfFirst { it.id == target?.id }.takeIf { it >= 0 } ?: 0
        val artwork = playable.firstOrNull()?.artwork.orEmpty()
        MusicPlayActivity.start(
            this,
            MusicQueueStore.snapshotFor(
                vodId = "music_favorites",
                queueName = "我的收藏",
                artwork = artwork,
                songs = playable,
                startIndex = start
            )
        )
    }

    private fun playPlaylist(playlist: MusicLibraryStore.Playlist, index: Int) {
        val playable = playlist.songs.filter { it.url.isNotBlank() }
        if (playable.isEmpty()) {
            toast("歌单里暂无可播放歌曲")
            return
        }
        val target = playlist.songs.getOrNull(index)
        val start = playable.indexOfFirst { it.id == target?.id }.takeIf { it >= 0 } ?: 0
        val artwork = playable.firstOrNull()?.artwork.orEmpty()
        MusicPlayActivity.start(
            this,
            MusicQueueStore.snapshotFor(
                vodId = "music_playlist_" + playlist.id,
                queueName = playlist.name,
                artwork = artwork,
                songs = playable,
                startIndex = start
            )
        )
    }

    /** 打开推荐歌单 / 排行榜详情：拉取歌曲列表 */
    private fun openRecPlaylist(pl: MusicRecommendRepository.RecPlaylist) {
        selectedRecId = pl.id
        selectedRecName = pl.name
        selectedRecCover = pl.cover
        recSongs = emptyList()
        recSongsLoading = true
        ioScope.launch {
            val songs = withContext(Dispatchers.IO) {
                try {
                    MusicRecommendRepository.playlistSongs(pl.id)
                } catch (th: Throwable) {
                    emptyList()
                }
            }
            recSongs = songs
            recSongsLoading = false
            if (songs.isEmpty()) toast("歌单加载失败或为空")
        }
    }

    /** 在已导入的 JS 音源里按「歌名 + 歌手」找最匹配的一首（导出式脚本兜底） */
    private fun findTrackByName(name: String, artist: String): MusicJsEngine.Track? {
        val targetName = normalizeName(name)
        val targetArtist = normalizeName(artist)
        val firstArtist = artist.split("/", "、", ",", "&", "，")
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() } ?: ""
        val queries = listOf(name, "$name $firstArtist".trim(), "$name $artist".trim())
            .filter { it.isNotBlank() }
            .distinct()
        var best: MusicJsEngine.Track? = null
        var bestScore = 0
        for (source in MusicSourceStore.sources()) {
            var engine: MusicJsEngine? = null
            try {
                engine = MusicJsEngine(source.code)
                for (q in queries) {
                    val found = engine.search(q, 1, 10)
                    for (track in found) {
                        val tName = normalizeName(track.name)
                        val tArtist = normalizeName(track.artist)
                        var score = 0
                        if (tName.isNotEmpty() && tName == targetName) {
                            score += 4
                        } else if (tName.isNotEmpty() && targetName.isNotEmpty() &&
                            (tName.contains(targetName) || targetName.contains(tName))
                        ) {
                            score += 2
                        }
                        if (targetArtist.isNotEmpty() && tArtist.isNotEmpty() &&
                            (tArtist.contains(targetArtist) || targetArtist.contains(tArtist))
                        ) {
                            score += 2
                        }
                        if (score > bestScore) {
                            bestScore = score
                            best = track.copy(sourceName = source.name)
                        }
                        if (bestScore >= 6) return best
                    }
                    if (bestScore >= 4) return best
                }
            } catch (th: Throwable) {
            } finally {
                engine?.destroy()
            }
        }
        return best
    }

    private fun normalizeName(raw: String): String {
        return raw.lowercase().replace(Regex("[\\s\\-_/()（）·.,，、'\"!！?？]"), "")
    }

    /** 播放推荐歌单里的某首歌：直接用网易云歌曲 id 走 JS 音源 wy 源取流，失败再用外链兜底 */
    private fun playRecSong(rec: MusicRecommendRepository.RecSong) {
        if (searching) return
        searching = true
        ioScope.launch {
            val song = withContext(Dispatchers.IO) {
                val track = MusicJsEngine.Track(
                    id = if (rec.id > 0L) rec.id.toString() else rec.name,
                    name = rec.name,
                    artist = rec.artist,
                    album = rec.album,
                    pic = rec.pic,
                    durationMs = rec.durationMs,
                    sourceName = "网易云",
                    neteaseId = rec.id
                )
                var resolved = resolveSong(track)
                if (resolved == null && MusicSourceStore.hasSource()) {
                    // 导出式脚本没有 wy 源时，按歌名 + 歌手搜一次再取流
                    val matched = findTrackByName(rec.name, rec.artist)
                    if (matched != null) resolved = resolveSong(matched)
                }
                resolved
            }
            searching = false
            if (song == null) {
                toast("取流失败：请更换可用的 JS 音源后重试")
                return@launch
            }
            MusicPlayActivity.start(
                this@MusicActivity,
                MusicQueueStore.snapshotFor(
                    vodId = "music_rec_" + (selectedRecId ?: 0L),
                    queueName = selectedRecName.ifBlank { rec.name },
                    artwork = rec.pic.ifEmpty { selectedRecCover },
                    songs = listOf(song),
                    startIndex = 0
                )
            )
        }
    }

    @Composable
    override fun Content() {
        val typography = LocalBlinkTypography.current
        val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
        val scope = rememberCoroutineScope()
        val selected = selectedPlaylistId?.let { id -> playlists.firstOrNull { it.id == id } }
        // 处理播放器设置面板传来的动作
        LaunchedEffect(Unit) {
            when (pendingAction) {
                "scan" -> {
                    pendingAction = ""
                    topTab = "local"
                    scanLocalMusic()
                }
                "sync" -> {
                    pendingAction = ""
                    openSyncDialog()
                }
            }
        }
        // 切到「歌单」Tab 时按需拉取在线推荐歌单与排行榜（只拉一次，失败下次切回可重试）
        LaunchedEffect(topTab) {
            if (topTab == "playlist" && !recLoaded && !recLoading) {
                recLoading = true
                recFailed = false
                val pair = withContext(Dispatchers.IO) {
                    try {
                        MusicRecommendRepository.recommendPlaylists() to MusicRecommendRepository.toplists()
                    } catch (th: Throwable) {
                        emptyList<MusicRecommendRepository.RecPlaylist>() to emptyList<MusicRecommendRepository.RecPlaylist>()
                    }
                }
                recPlaylists = pair.first
                topLists = pair.second
                recLoading = false
                recLoaded = pair.first.isNotEmpty() || pair.second.isNotEmpty()
                recFailed = !recLoaded
            }
        }
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                MusicDrawer(
                    onClose = { scope.launch { drawerState.close() } },
                    onSearch = {
                        searchResults = emptyList()
                        sourceInput = ""
                        dialogMode = 3
                    },
                    onTab = { tab -> topTab = tab },
                    onScanLocal = { scanLocalMusic() },
                    onSync = { openSyncDialog() },
                    onImportSource = { dialogMode = 4 },
                    onDownloads = { dialogMode = 5 }
                )
            }
        ) {
        Column(modifier = Modifier.fillMaxSize()) {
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
                        .clickable {
                            if (selectedRecId != null) {
                                selectedRecId = null
                            } else if (selectedPlaylistId != null) {
                                selectedPlaylistId = null
                            } else {
                                scope.launch { drawerState.open() }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.icon_back),
                        contentDescription = "菜单",
                        tint = BlinkColors.TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = selected?.name ?: selectedRecName.ifBlank { "我的音乐" },
                        color = BlinkColors.TextPrimary,
                        style = typography.sub.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    // 副标题：选中歌单/在线歌单时显示歌曲数，否则显示当前 Tab 计数
                    val sub = when {
                        selected != null -> "${selected.songs.size} 首歌曲"
                        selectedRecId != null -> if (recSongsLoading) "加载中…" else "${recSongs.size} 首歌曲"
                        topTab == "playlist" -> "${playlists.size} 个歌单"
                        topTab == "queue" -> queue?.let { "${it.playableCount} 首歌曲" } ?: "上次播放为空"
                        topTab == "local" -> "扫描设备里的音乐"
                        else -> "${favorites.size} 首收藏"
                    }
                    Text(
                        text = sub,
                        color = BlinkColors.TextTertiary,
                        style = typography.caption
                    )
                }
                Text(
                    text = if (MusicSourceStore.hasSource()) "搜歌" else "导入音源",
                    color = BlinkColors.TextSecondary,
                    style = typography.caption,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            searchResults = emptyList()
                            sourceInput = ""
                            dialogMode = 3
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
                if (selected == null && selectedRecId == null) {
                    // 右上角「更多」：本地扫描 / 多端同步，收进菜单不占列表行
                    Text(
                        text = "更多",
                        color = BlinkColors.TextSecondary,
                        style = typography.caption,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { moreMenuExpanded = true }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                    DropdownMenu(
                        expanded = moreMenuExpanded,
                        onDismissRequest = { moreMenuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(if (localScanning) "扫描中…" else "扫描本地音乐") },
                            onClick = {
                                moreMenuExpanded = false
                                scanLocalMusic()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (MusicSyncClient.isConfigured()) "多端同步（拉取）" else "多端同步（配置）") },
                            onClick = {
                                moreMenuExpanded = false
                                openSyncDialog()
                            }
                        )
                    }
                }
                if (selected != null) {
                    Text(
                        text = "重命名",
                        color = BlinkColors.TextSecondary,
                        style = typography.caption,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                nameInput = selected.name
                                dialogMode = 2
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                    Text(
                        text = "删除",
                        color = Color(0xFFFF6B6B),
                        style = typography.caption,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                MusicLibraryStore.deletePlaylist(selected.id)
                                selectedPlaylistId = null
                                load()
                                toast("已删除歌单")
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
            }
            if (selected == null && selectedRecId == null) {
                // 落雪式顶部横向 Tab：收藏 / 歌单 / 本地 / 继续播放
                val tabs = listOf(
                    "fav" to "收藏",
                    "playlist" to "歌单",
                    "local" to "本地",
                    "queue" to "继续播放"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = BlinkDimens.PageHorizontal, vertical = BlinkDimens.Space8),
                    horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
                ) {
                    tabs.forEach { (key, label) ->
                        val selectedTab = topTab == key
                        Text(
                            text = label,
                            color = if (selectedTab) BlinkColors.TextPrimary else BlinkColors.TextTertiary,
                            style = typography.sub.copy(
                                fontWeight = if (selectedTab) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selectedTab) BlinkColors.Glass else Color.Transparent)
                                .clickable { topTab = key }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            }
            if (selectedRecId != null) {
                RecPlaylistDetail(
                    name = selectedRecName,
                    cover = selectedRecCover,
                    songs = recSongs,
                    loading = recSongsLoading,
                    onPlayAt = { index ->
                        recSongs.getOrNull(index)?.let { playRecSong(it) }
                    }
                )
            } else if (selected != null) {
                PlaylistDetail(
                    playlist = selected,
                    onPlayAll = { playPlaylist(selected, 0) },
                    onPlayAt = { index -> playPlaylist(selected, index) },
                    onRemoveSong = { songId ->
                        MusicLibraryStore.removeFromPlaylist(selected.id, songId)
                        load()
                    }
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = BlinkDimens.PageHorizontal,
                        end = BlinkDimens.PageHorizontal,
                        top = BlinkDimens.Space4,
                        bottom = BlinkDimens.Space24
                    ),
                    verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
                ) {
                    // 按顶部 Tab 渲染对应内容
                    when (topTab) {
                        "queue" -> {
                            val currentQueue = queue
                            if (currentQueue == null) {
                                item("queue_empty") {
                                    HintCard("还没有播放队列，去「收藏」或「搜歌」播一首就会留在这")
                                }
                            } else {
                                item(key = "queue") {
                                    QueueCard(
                                        snapshot = currentQueue,
                                        onResume = { MusicPlayActivity.start(this@MusicActivity, currentQueue) },
                                        onClear = {
                                            MusicQueueStore.clear()
                                            load()
                                            toast("已清除播放队列")
                                        }
                                    )
                                }
                            }
                        }
                        "local" -> {
                            item("local_hint") {
                                HintCard(
                                    if (localScanning) "正在扫描设备上的音乐…"
                                    else "点右上角「更多 → 扫描本地音乐」，扫出的歌曲会直接加入收藏"
                                )
                            }
                        }
                        "playlist" -> {
                            // 在线推荐歌单 / 排行榜：JS 音源本身不带歌单，这里用公开接口展示，点进去再走 JS 音源取流播放
                            if (recLoading) {
                                item(key = "rec_loading") {
                                    HintCard("正在加载推荐歌单…")
                                }
                            } else if (recPlaylists.isNotEmpty()) {
                                item(key = "rec_header") {
                                    SectionHeader(
                                        title = "推荐歌单",
                                        count = recPlaylists.size,
                                        actionText = null,
                                        onAction = {}
                                    )
                                }
                                playlistGrid(
                                    keyPrefix = "rec_row_",
                                    playlists = recPlaylists,
                                    onOpen = { pl -> openRecPlaylist(pl) }
                                )
                            }
                            if (topLists.isNotEmpty()) {
                                item(key = "top_header") {
                                    SectionHeader(
                                        title = "排行榜",
                                        count = topLists.size,
                                        actionText = null,
                                        onAction = {}
                                    )
                                }
                                playlistGrid(
                                    keyPrefix = "top_row_",
                                    playlists = topLists,
                                    onOpen = { pl -> openRecPlaylist(pl) }
                                )
                            }
                            if (recFailed && recPlaylists.isEmpty() && topLists.isEmpty()) {
                                item(key = "rec_failed") {
                                    HintCard("推荐歌单加载失败，切换 Tab 再回来可重试")
                                }
                            }
                            item(key = "pl_header") {
                                SectionHeader(
                                    title = "我的歌单",
                                    count = playlists.size,
                                    actionText = "新建歌单",
                                    onAction = {
                                        nameInput = ""
                                        dialogMode = 1
                                    }
                                )
                            }
                            if (playlists.isEmpty()) {
                                item(key = "pl_empty") {
                                    HintCard("还没有歌单，点「新建歌单」创建；播放页「歌单」里可把当前歌曲加入")
                                }
                            } else {
                                items(playlists, key = { "pl_" + it.id }) { playlist ->
                                    PlaylistRow(
                                        playlist = playlist,
                                        onOpen = { selectedPlaylistId = playlist.id },
                                        onPlay = { playPlaylist(playlist, 0) }
                                    )
                                }
                            }
                        }
                        else -> {
                            // 默认：收藏
                            item(key = "fav_header") {
                                SectionHeader(
                                    title = "收藏歌曲",
                                    count = favorites.size,
                                    actionText = if (favorites.any { it.url.isNotBlank() }) "播放全部" else null,
                                    onAction = { playFavorites(0) }
                                )
                            }
                            if (favorites.isEmpty()) {
                                item(key = "fav_empty") {
                                    HintCard("还没有收藏歌曲，播放时点右上角心形即可收藏")
                                }
                            } else {
                                itemsIndexed(favorites, key = { _, song -> "fav_" + song.id }) { index, song ->
                                    LibrarySongRow(
                                        index = index,
                                        song = song,
                                        onClick = {
                                            if (song.url.isNotBlank()) playFavorites(index)
                                            else toast("缺少播放地址，请重新收藏")
                                        },
                                        downloaded = MusicDownloader.isDownloaded(song.id),
                                        onDownload = { downloadSong(song) },
                                        onRemove = {
                                            MusicLibraryStore.removeFavorite(song.id)
                                            load()
                                            toast("已取消收藏")
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
            // 底部常驻迷你播放条（落雪风）：有播放队列时显示，点击进播放页
            queue?.let { q ->
                val song = q.songs.getOrNull(q.index)
                if (song != null) {
                    MiniPlayerBar(
                        title = song.displayTitle,
                        artist = song.artist,
                        artwork = song.artwork,
                        onClick = { MusicPlayActivity.start(this@MusicActivity, q) }
                    )
                }
            }
        }
        }
        if (dialogMode == 3) {
            refreshSearchHistory()
            SearchSongDialog(
                searching = searching,
                hasSource = MusicSourceStore.hasSource(),
                sourceInput = sourceInput,
                onSourceInputChange = { sourceInput = it },
                onImportSource = { importSource() },
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                onSearch = { doSearch() },
                results = searchResults,
                searchHistory = searchHistory,
                onPickHistory = { word ->
                    searchQuery = word
                    doSearch(word)
                },
                onClearHistory = {
                    MusicSourceStore.clearSearchHistory()
                    refreshSearchHistory()
                },
                showImportInput = showImportInput,
                onShowImport = { showImportInput = true },
                onRemoveSource = { id ->
                    MusicSourceStore.removeSource(id)
                    toast("已删除音源")
                },
                onPlay = { track -> playTrack(track) },
                onFavorite = { track -> favoriteTrack(track) },
                onLoadMore = { doSearch(searchQuery, searchPage + 1, true) },
                onDismiss = { dialogMode = 0 }
            )
        } else if (dialogMode == 4) {
            // JS 音源管理：查看/删除已有音源，支持粘贴 / 链接 / 本地文件三种导入
            SourceManageDialog(
                sources = remember(sourceVersion) { MusicSourceStore.sources() },
                sourceInput = sourceInput,
                onSourceInputChange = { sourceInput = it },
                onPasteImport = { importSource() },
                urlInput = sourceUrlInput,
                onUrlInputChange = { sourceUrlInput = it },
                onUrlImport = { importSourceFromUrl() },
                importing = sourceImporting,
                onPickFile = { pickSourceFile.launch(arrayOf("*/*")) },
                onRemoveSource = { id ->
                    MusicSourceStore.removeSource(id)
                    sourceVersion++
                    toast("已删除音源")
                },
                onDismiss = { dialogMode = 0 }
            )
        } else if (dialogMode == 5) {
            // 下载管理：已下载歌曲列表，支持播放 / 删除 / 清空
            DownloadManageDialog(
                songs = downloadedSongs,
                onPlay = { index -> playDownloaded(index) },
                onDelete = { song -> deleteDownload(song) },
                onClearAll = { clearDownloads() },
                onDismiss = { dialogMode = 0 }
            )
        } else if (dialogMode != 0) {
            val renaming = dialogMode == 2
            BlinkDialog(
                title = if (renaming) "重命名歌单" else "新建歌单",
                message = "最多 24 个字符",
                confirmText = if (renaming) "保存" else "创建",
                onConfirm = {
                    val name = nameInput.trim()
                    if (name.isNotEmpty()) {
                        if (renaming) {
                            selected?.let { MusicLibraryStore.renamePlaylist(it.id, name) }
                        } else {
                            val created = MusicLibraryStore.createPlaylist(name)
                            if (created != null) selectedPlaylistId = created.id
                        }
                    }
                    dialogMode = 0
                    load()
                },
                onDismiss = { dialogMode = 0 },
                content = {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { if (it.length <= 24) nameInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = {
                            Text(
                                text = "歌单名称",
                                color = BlinkColors.TextTertiary,
                                style = typography.caption
                            )
                        },
                        textStyle = typography.sub.copy(color = BlinkColors.TextPrimary)
                    )
                }
            )
        }
    }
}

/** 落雪风侧边抽屉：LX logo + 导航项 */
@Composable
private fun MusicDrawer(
    onClose: () -> Unit,
    onSearch: () -> Unit,
    onTab: (String) -> Unit,
    onScanLocal: () -> Unit,
    onSync: () -> Unit,
    onImportSource: () -> Unit,
    onDownloads: () -> Unit
) {
    val typography = LocalBlinkTypography.current
    ModalDrawerSheet {
        Column(modifier = Modifier.fillMaxHeight().padding(vertical = 32.dp)) {
            // LX Music 标题
            Row(
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_music_note),
                    contentDescription = null,
                    tint = BlinkColors.Brand,
                    modifier = Modifier.size(34.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "LX Music",
                    color = BlinkColors.Brand,
                    style = typography.sub.copy(fontWeight = FontWeight.Bold)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            DrawerItem("搜索", R.drawable.icon_search, onClose = onClose, onClick = { onClose(); onSearch() })
            DrawerItem("歌单", R.drawable.ic_music_playlist, onClose = onClose, onClick = { onClose(); onTab("playlist") })
            DrawerItem("我的列表（收藏）", R.drawable.icon_collect, onClose = onClose, onClick = { onClose(); onTab("fav") })
            DrawerItem("继续播放", R.drawable.icon_play, onClose = onClose, onClick = { onClose(); onTab("queue") })
            DrawerItem("本地音乐", R.drawable.ic_music_note, onClose = onClose, onClick = { onClose(); onTab("local") })
            DrawerItem("扫描本地音乐", R.drawable.icon_search, onClose = onClose, onClick = { onClose(); onScanLocal() })
            DrawerItem("下载管理", R.drawable.icon_collect, onClose = onClose, onClick = { onClose(); onDownloads() })
            DrawerItem("多端同步", R.drawable.icon_setting, onClose = onClose, onClick = { onClose(); onSync() })
            DrawerItem("JS 音源管理", R.drawable.icon_setting, onClose = onClose, onClick = { onClose(); onImportSource() })
        }
    }
}

@Composable
private fun DrawerItem(label: String, iconId: Int, onClose: () -> Unit, onClick: () -> Unit) {
    val typography = LocalBlinkTypography.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 28.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(id = iconId),
            contentDescription = null,
            tint = BlinkColors.TextSecondary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(text = label, color = BlinkColors.TextPrimary, style = typography.sub)
    }
}

/** 落雪风底部迷你播放条 */
@Composable
private fun MiniPlayerBar(title: String, artist: String, artwork: String?, onClick: () -> Unit) {
    val typography = LocalBlinkTypography.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BlinkDimens.PageHorizontal, vertical = BlinkDimens.Space8)
            .clip(RoundedCornerShape(16.dp))
            .background(BlinkColors.Glass)
            .border(1.dp, BlinkColors.Stroke, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(BlinkColors.GhostFill),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_music_note),
                contentDescription = null,
                tint = BlinkColors.TextTertiary,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = BlinkColors.TextPrimary,
                style = typography.sub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (artist.isNotBlank()) {
                Text(
                    text = artist,
                    color = BlinkColors.TextTertiary,
                    style = typography.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Icon(
            painter = painterResource(id = R.drawable.icon_play),
            contentDescription = "播放",
            tint = BlinkColors.Brand,
            modifier = Modifier.size(28.dp)
        )
    }
}

/** JS 音源管理弹窗：查看/删除已有音源，支持粘贴、链接、本地文件三种导入方式 */
@Composable
private fun SourceManageDialog(
    sources: List<MusicSourceStore.MusicSource>,
    sourceInput: String,
    onSourceInputChange: (String) -> Unit,
    onPasteImport: () -> Unit,
    urlInput: String,
    onUrlInputChange: (String) -> Unit,
    onUrlImport: () -> Unit,
    importing: Boolean,
    onPickFile: () -> Unit,
    onRemoveSource: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val typography = LocalBlinkTypography.current
    BlinkDialog(
        title = "JS 音源管理",
        message = "共 ${sources.size} 个音源 · 支持粘贴 / 链接 / 本地文件导入",
        confirmText = "关闭",
        onConfirm = onDismiss,
        onDismiss = onDismiss,
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)) {
                if (sources.isEmpty()) {
                    Text(
                        text = "还没有音源，先导入一个落雪 JS 音源",
                        color = BlinkColors.TextTertiary,
                        style = typography.caption
                    )
                } else {
                    sources.forEach { source ->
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
                                color = Color(0xFFFF6B6B),
                                style = typography.caption,
                                modifier = Modifier
                                    .clickable { onRemoveSource(source.id) }
                                    .padding(8.dp)
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = onUrlInputChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("音源 JS 链接 https://...", color = BlinkColors.TextTertiary, style = typography.caption) },
                    textStyle = typography.sub.copy(color = BlinkColors.TextPrimary)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BlinkButton(
                        text = if (importing) "下载中…" else "从链接导入",
                        style = BlinkButtonStyle.Ghost,
                        onClick = onUrlImport,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    )
                    BlinkButton(
                        text = "本地文件导入",
                        style = BlinkButtonStyle.Ghost,
                        onClick = onPickFile,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
                OutlinedTextField(
                    value = sourceInput,
                    onValueChange = onSourceInputChange,
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 4,
                    placeholder = { Text("或粘贴 JS 脚本内容", color = BlinkColors.TextTertiary, style = typography.caption) },
                    textStyle = typography.sub.copy(color = BlinkColors.TextPrimary)
                )
                BlinkButton(
                    text = "粘贴导入",
                    style = BlinkButtonStyle.Ghost,
                    onClick = onPasteImport,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
    )
}

/** 下载管理弹窗：已下载歌曲列表，支持播放 / 删除 / 清空 */
@Composable
private fun DownloadManageDialog(
    songs: List<MusicLibraryStore.Song>,
    onPlay: (Int) -> Unit,
    onDelete: (MusicLibraryStore.Song) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val typography = LocalBlinkTypography.current
    BlinkDialog(
        title = "下载管理",
        message = if (songs.isEmpty()) "还没有下载的歌曲" else "已下载 ${songs.size} 首 · 离线可播",
        confirmText = "关闭",
        onConfirm = onDismiss,
        onDismiss = onDismiss,
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)) {
                if (songs.isEmpty()) {
                    Text(
                        text = "在收藏列表点歌曲右侧「↓」即可下载，下载后断网也能播",
                        color = BlinkColors.TextTertiary,
                        style = typography.caption
                    )
                } else {
                    Text(
                        text = "清空全部下载",
                        color = Color(0xFFFF6B6B),
                        style = typography.caption,
                        modifier = Modifier
                            .clickable { onClearAll() }
                            .padding(vertical = 4.dp)
                    )
                    songs.forEachIndexed { index, song ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = song.displayTitle,
                                    color = BlinkColors.TextPrimary,
                                    style = typography.caption,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (song.artist.isNotBlank()) {
                                    Text(
                                        text = song.artist,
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
                                    .clickable { onPlay(index) }
                                    .padding(8.dp)
                            )
                            Text(
                                text = "删除",
                                color = Color(0xFFFF6B6B),
                                style = typography.caption,
                                modifier = Modifier
                                    .clickable { onDelete(song) }
                                    .padding(8.dp)
                            )
                        }
                    }
                }
            }
        }
    )
}

@Composable
private fun SearchSongDialog(
    searching: Boolean,
    hasSource: Boolean,
    sourceInput: String,
    onSourceInputChange: (String) -> Unit,
    onImportSource: () -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    results: List<MusicJsEngine.Track>,
    searchHistory: List<String>,
    onPickHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    showImportInput: Boolean,
    onShowImport: () -> Unit,
    onRemoveSource: (String) -> Unit,
    onPlay: (MusicJsEngine.Track) -> Unit,
    onFavorite: (MusicJsEngine.Track) -> Unit,
    onLoadMore: () -> Unit,
    onDismiss: () -> Unit
) {
    val qualityOptions = listOf("128k", "320k", "flac")
    var quality by remember { mutableStateOf(MusicSourceStore.quality()) }
    val typography = LocalBlinkTypography.current
    BlinkDialog(
        title = if (hasSource) "在线搜歌" else "导入落雪音源",
        message = if (hasSource) "输入歌名 / 歌手搜索" else "粘贴音源 .js 脚本内容（如 sixyin）",
        confirmText = "搜索",
        onConfirm = onSearch,
        onDismiss = onDismiss,
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)) {
                if (!hasSource) {
                    OutlinedTextField(
                        value = sourceInput,
                        onValueChange = onSourceInputChange,
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                        maxLines = 5,
                        placeholder = { Text("粘贴 JS 脚本", color = BlinkColors.TextTertiary, style = typography.caption) },
                        textStyle = typography.sub.copy(color = BlinkColors.TextPrimary)
                    )
                    BlinkButton(
                        text = "导入音源",
                        style = BlinkButtonStyle.Ghost,
                        onClick = onImportSource
                    )
                } else {
                    // 已导入音源列表：显示数量，点「+」追加新音源，可删除单个
                    val sources = MusicSourceStore.sources()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "已导入 ${sources.size} 个音源",
                            color = BlinkColors.TextTertiary,
                            style = typography.caption
                        )
                        Spacer(modifier = Modifier.weight(1f, fill = false))
                        sources.forEach { s ->
                            Text(
                                text = "✕ ${s.name}",
                                color = BlinkColors.TextTertiary.copy(alpha = 0.7f),
                                style = typography.caption,
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .clickable { onRemoveSource(s.id) }
                            )
                        }
                        Text(
                            text = "+ 追加",
                            color = BlinkColors.TextSecondary,
                            style = typography.caption.copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.clickable { onShowImport() }
                        )
                    }
                    if (showImportInput) {
                        OutlinedTextField(
                            value = sourceInput,
                            onValueChange = onSourceInputChange,
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3,
                            maxLines = 5,
                            placeholder = { Text("粘贴新音源 JS 脚本", color = BlinkColors.TextTertiary, style = typography.caption) },
                            textStyle = typography.sub.copy(color = BlinkColors.TextPrimary)
                        )
                        BlinkButton(
                            text = "追加音源",
                            style = BlinkButtonStyle.Ghost,
                            onClick = onImportSource
                        )
                    }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("歌名 / 歌手", color = BlinkColors.TextTertiary, style = typography.caption) },
                    textStyle = typography.sub.copy(color = BlinkColors.TextPrimary)
                )
                // 音质档位切换：128k 省流量 / 320k 高品 / flac 无损，拿不到自动回退低一档
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "音质",
                        color = BlinkColors.TextTertiary,
                        style = typography.caption
                    )
                    qualityOptions.forEach { option ->
                        val selected = quality == option
                        Text(
                            text = option,
                            color = if (selected) BlinkColors.TextPrimary else BlinkColors.TextSecondary,
                            style = typography.caption.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            ),
                            modifier = Modifier
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .clickable {
                                    quality = option
                                    MusicSourceStore.setQuality(option)
                                }
                        )
                    }
                }
                if (searching) {
                    Text("搜索中…", color = BlinkColors.TextTertiary, style = typography.caption)
                }
                // 未出结果时展示搜索历史：点击直接重搜，可一键清空
                if (!searching && results.isEmpty() && searchHistory.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "历史",
                            color = BlinkColors.TextTertiary,
                            style = typography.caption
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        searchHistory.take(6).forEach { word ->
                            Text(
                                text = word,
                                color = BlinkColors.TextSecondary,
                                style = typography.caption,
                                modifier = Modifier
                                    .padding(end = 10.dp)
                                    .clickable { onPickHistory(word) }
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f, fill = false))
                        Text(
                            text = "清空",
                            color = BlinkColors.TextTertiary.copy(alpha = 0.7f),
                            style = typography.caption,
                            modifier = Modifier.clickable { onClearHistory() }
                        )
                    }
                }
                results.forEach { track ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.name,
                                color = BlinkColors.TextPrimary,
                                style = typography.caption,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                // 多音源时标注来源，方便判断换源结果
                                text = if (track.sourceName.isNotBlank()) "${track.artist} · ${track.sourceName}" else track.artist,
                                color = BlinkColors.TextTertiary,
                                style = typography.caption,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "播放",
                            color = BlinkColors.TextSecondary,
                            style = typography.caption,
                            modifier = Modifier.clickable { onPlay(track) }.padding(8.dp)
                        )
                        Text(
                            text = "收藏",
                            color = BlinkColors.TextSecondary,
                            style = typography.caption,
                            modifier = Modifier.clickable { onFavorite(track) }.padding(8.dp)
                        )
                    }
                }
                // 搜索结果分页：加载下一页（所有音源合并去重追加）
                if (results.isNotEmpty()) {
                    Text(
                        text = if (searching) "加载中…" else "加载更多",
                        color = BlinkColors.TextSecondary,
                        style = typography.caption.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !searching) { onLoadMore() }
                            .padding(vertical = 8.dp),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    )
}

@Composable
private fun QueueCard(
    snapshot: MusicQueueStore.Snapshot,
    onResume: () -> Unit,
    onClear: () -> Unit
) {
    val typography = LocalBlinkTypography.current
    val currentTitle = snapshot.songs.getOrNull(snapshot.index)?.displayTitle ?: "音乐"
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(BlinkColors.Card)
            .border(1.dp, BlinkColors.Stroke, shape)
            .padding(16.dp)
    ) {
        Text(
            text = "继续播放",
            color = BlinkColors.Brand,
            style = typography.caption.copy(fontWeight = FontWeight.SemiBold)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = snapshot.queueName,
            color = BlinkColors.TextPrimary,
            style = typography.sub.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "第 ${snapshot.index + 1} / ${snapshot.songs.size} 首 · $currentTitle",
            color = BlinkColors.TextSecondary,
            style = typography.caption,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BlinkButton(
                text = "继续播放",
                onClick = onResume,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            )
            BlinkButton(
                text = "清除",
                style = BlinkButtonStyle.Ghost,
                onClick = onClear,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    count: Int,
    actionText: String?,
    onAction: () -> Unit
) {
    val typography = LocalBlinkTypography.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = BlinkColors.TextPrimary,
            style = typography.body.copy(fontWeight = FontWeight.SemiBold)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "$count",
            color = BlinkColors.TextTertiary,
            style = typography.caption
        )
        Spacer(modifier = Modifier.weight(1f))
        if (actionText != null) {
            Text(
                text = actionText,
                color = BlinkColors.Brand,
                style = typography.caption.copy(fontWeight = FontWeight.Medium),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun HintCard(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(BlinkColors.GhostFill)
            .padding(horizontal = 14.dp, vertical = 18.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = BlinkColors.TextTertiary,
            style = LocalBlinkTypography.current.caption,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun LibrarySongRow(
    index: Int,
    song: MusicLibraryStore.Song,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    downloaded: Boolean = false,
    onDownload: () -> Unit = {}
) {
    val typography = LocalBlinkTypography.current
    val playable = song.url.isNotBlank()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(BlinkColors.GhostFill)
            .clickable(onClick = onClick)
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
                text = song.displayTitle,
                color = if (playable) BlinkColors.TextPrimary else BlinkColors.TextTertiary,
                style = typography.sub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (song.artist.isNotBlank()) {
                Text(
                    text = if (playable) song.artist else song.artist + " · 缺少播放地址",
                    color = BlinkColors.TextTertiary,
                    style = typography.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (playable) {
            // 下载状态标记：已下载显示「↓」，未下载点击触发下载
            Text(
                text = if (downloaded) "↓" else "↓",
                color = if (downloaded) BlinkColors.Brand else BlinkColors.TextTertiary,
                style = typography.caption.copy(fontSize = 14.sp),
                modifier = Modifier
                    .padding(end = 8.dp)
                    .clickable(enabled = !downloaded) { onDownload() }
            )
            Icon(
                painter = painterResource(id = R.drawable.icon_play),
                contentDescription = "播放",
                tint = BlinkColors.Brand,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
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
private fun PlaylistRow(
    playlist: MusicLibraryStore.Playlist,
    onOpen: () -> Unit,
    onPlay: () -> Unit
) {
    val typography = LocalBlinkTypography.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(BlinkColors.GhostFill)
            .clickable(onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_music_playlist),
            contentDescription = null,
            tint = BlinkColors.TextSecondary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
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
        if (playlist.songs.any { it.url.isNotBlank() }) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(BlinkColors.Brand.copy(alpha = 0.14f))
                    .clickable(onClick = onPlay),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.icon_play),
                    contentDescription = "播放",
                    tint = BlinkColors.Brand,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun PlaylistDetail(
    playlist: MusicLibraryStore.Playlist,
    onPlayAll: () -> Unit,
    onPlayAt: (Int) -> Unit,
    onRemoveSong: (String) -> Unit
) {
    val typography = LocalBlinkTypography.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = BlinkDimens.PageHorizontal,
            end = BlinkDimens.PageHorizontal,
            top = BlinkDimens.Space4,
            bottom = BlinkDimens.Space24
        ),
        verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
    ) {
        item(key = "pl_actions") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BlinkButton(
                    text = "播放全部",
                    enabled = playlist.songs.any { it.url.isNotBlank() },
                    onClick = onPlayAll,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                )
                Text(
                    text = "在播放页「歌单」中可把当前歌曲加入此歌单",
                    color = BlinkColors.TextTertiary,
                    style = typography.caption,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        if (playlist.songs.isEmpty()) {
            item(key = "empty") {
                HintCard("歌单还是空的，去播放页把喜欢的歌加进来吧")
            }
        } else {
            itemsIndexed(playlist.songs, key = { _, song -> song.id }) { index, song ->
                LibrarySongRow(
                    index = index,
                    song = song,
                    onClick = { onPlayAt(index) },
                    onRemove = { onRemoveSong(song.id) }
                )
            }
        }
    }
}

/** 推荐歌单 / 排行榜三列网格：每行 3 张封面卡 */
private fun LazyListScope.playlistGrid(
    keyPrefix: String,
    playlists: List<MusicRecommendRepository.RecPlaylist>,
    onOpen: (MusicRecommendRepository.RecPlaylist) -> Unit
) {
    items(playlists.chunked(3), key = { row -> keyPrefix + row.first().id }) { row ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
        ) {
            row.forEach { pl ->
                RecPlaylistCard(
                    playlist = pl,
                    modifier = Modifier.weight(1f),
                    onClick = { onOpen(pl) }
                )
            }
            repeat(3 - row.size) {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

/** 在线歌单封面卡：封面 + 名称 + 副标题（播放量 / 更新频率） */
@Composable
private fun RecPlaylistCard(
    playlist: MusicRecommendRepository.RecPlaylist,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val typography = LocalBlinkTypography.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        PosterImage(
            url = playlist.cover,
            label = playlist.name,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = playlist.name,
            color = BlinkColors.TextPrimary,
            style = typography.caption,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (playlist.subtitle.isNotBlank()) {
            Text(
                text = playlist.subtitle,
                color = BlinkColors.TextTertiary,
                style = typography.caption.copy(fontSize = 11.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** 在线歌单 / 排行榜详情：列出歌曲，点击后用已导入的 JS 音源匹配取流播放 */
@Composable
private fun RecPlaylistDetail(
    name: String,
    cover: String,
    songs: List<MusicRecommendRepository.RecSong>,
    loading: Boolean,
    onPlayAt: (Int) -> Unit
) {
    val typography = LocalBlinkTypography.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = BlinkDimens.PageHorizontal,
            end = BlinkDimens.PageHorizontal,
            top = BlinkDimens.Space4,
            bottom = BlinkDimens.Space24
        ),
        verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
    ) {
        item(key = "rec_info") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PosterImage(
                    url = cover,
                    label = name,
                    modifier = Modifier.size(72.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = name,
                        color = BlinkColors.TextPrimary,
                        style = typography.sub.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (loading) "加载中…" else "${songs.size} 首歌曲 · 点击歌曲用 JS 音源匹配播放",
                        color = BlinkColors.TextTertiary,
                        style = typography.caption
                    )
                }
            }
        }
        if (loading) {
            item(key = "rec_songs_loading") {
                HintCard("正在加载歌单歌曲…")
            }
        } else if (songs.isEmpty()) {
            item(key = "rec_songs_empty") {
                HintCard("歌单为空或加载失败")
            }
        } else {
            itemsIndexed(songs, key = { index, _ -> "rec_song_$index" }) { index, song ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(BlinkColors.GhostFill)
                        .clickable { onPlayAt(index) }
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
                            text = song.name,
                            color = BlinkColors.TextPrimary,
                            style = typography.sub,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (song.artist.isNotBlank()) {
                            Text(
                                text = song.artist,
                                color = BlinkColors.TextTertiary,
                                style = typography.caption,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Icon(
                        painter = painterResource(id = R.drawable.icon_play),
                        contentDescription = "播放",
                        tint = BlinkColors.Brand,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
