package com.github.tvbox.osc.ui.activity

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.base.ComposeActivity
import com.github.tvbox.osc.bean.AbsSortXml
import com.github.tvbox.osc.bean.AbsXml
import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.bean.MovieSort
import com.github.tvbox.osc.ui.component.BlinkButton
import com.github.tvbox.osc.ui.component.BlinkButtonStyle
import com.github.tvbox.osc.ui.component.BlinkChip
import com.github.tvbox.osc.ui.component.HomeBottomNav
import com.github.tvbox.osc.ui.component.MainNav
import com.github.tvbox.osc.ui.component.PosterImage
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography
import com.github.tvbox.osc.util.ApkDramaCache
import com.github.tvbox.osc.util.ApkDramaItem
import com.github.tvbox.osc.util.ApkDramaParser
import com.github.tvbox.osc.util.ApkDramaResult
import com.github.tvbox.osc.util.ApkParseException
import com.github.tvbox.osc.util.DramaJsonSource
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.viewmodel.SourceViewModel
import com.orhanobut.hawk.Hawk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 短剧模块：
 * - 启动时并行扫描所有站点，找出有「短剧分类」的源
 * - 默认聚合展示所有短剧源的卡片（跨源去重 + 统一列表）
 * - 顶部源条：「全部」+ 各短剧源；切到某个源就只看它自己的
 * - 卡片点进 DramaPlayActivity，竖屏全屏自动连播
 */
class DramaActivity : ComposeActivity() {

    private lateinit var viewModel: SourceViewModel

    /** sourceKey → 分类列表 */
    private val sortMap = HashMap<String, List<MovieSort.SortData>>()
    /** 每个短剧源选中的分类（默认 index=0 的短剧分类） */
    private val selectedCatIndex = HashMap<String, Int>()
    /** 单源列表状态：sourceKey → 分页状态 */
    private val sourceListState = HashMap<String, SourcePageState>()

    /** 可用短剧源（按 key 去重，动态累加） */
    private var dramaSources by mutableStateOf<List<Pair<String, String>>>(emptyList())
    /** 当前选中的源 key；空代表「全部」聚合 */
    private var currentSourceKey by mutableStateOf<String?>(null)

    /** 聚合流（计算属性） */
    private var videos by mutableStateOf<List<Movie.Video>>(emptyList())
    private var loading by mutableStateOf(false)
    private var tip by mutableStateOf("")

    // ================= APK 解析状态 =================

    /** 0 = 订阅源，1 = APK 解析结果，2 = JSON 配置 */
    private var mainTab by mutableStateOf(0)
    /** 0 = 本地 APK，1 = 下载链接 */
    private var apkInputMode by mutableStateOf(0)
    private var selectedApkUri by mutableStateOf<Uri?>(null)
    private var selectedApkName by mutableStateOf("")
    private var parseUrl by mutableStateOf("")
    private var parseStatus by mutableStateOf("")
    private var parseError by mutableStateOf(false)
    private var parsing by mutableStateOf(false)
    private var apkResult by mutableStateOf<ApkDramaResult?>(null)
    private var apkCategory by mutableStateOf("全部")
    private var episodeDialogDrama by mutableStateOf<ApkDramaItem?>(null)

    // ================= JSON 配置状态 =================

    private var jsonInput by mutableStateOf("")
    private var jsonConfig by mutableStateOf<DramaJsonSource.Config?>(null)
    private var jsonResult by mutableStateOf<ApkDramaResult?>(null)
    private var jsonCategory by mutableStateOf("全部")
    private var jsonStatus by mutableStateOf("")
    private var jsonError by mutableStateOf(false)
    private var jsonLoading by mutableStateOf(false)
    private var jsonDetailLoading by mutableStateOf(false)

    override fun init() {
        viewModel = ViewModelProvider(this).get(SourceViewModel::class.java)
        viewModel.sortResult.observe(this) { onSort(it) }
        viewModel.listResult.observe(this) { onList(it) }
        apkResult = ApkDramaCache.load(this)
        jsonInput = DramaJsonSource.loadSavedConfig(this).orEmpty()
        jsonResult = DramaJsonSource.loadSavedResult(this)
        jsonConfig = if (jsonInput.isNotEmpty()) {
            try {
                DramaJsonSource.parseConfig(jsonInput)
            } catch (ignored: Throwable) {
                null
            }
        } else null
        mainTab = when {
            apkResult != null -> 1
            jsonResult != null -> 2
            else -> 0
        }
        super.init()

        val all = ApiConfig.get().sourceBeanList ?: emptyList()
        if (all.isEmpty()) {
            tip = "没有可用站点，请先在设置里添加"
            loading = false
            return
        }
        all.forEach { viewModel.getSort(it.key) }
    }

    private fun publishStatus(text: String, error: Boolean = false) {
        runOnUiThread {
            parseStatus = text
            parseError = error
        }
    }

    private fun clearApkCache() {
        ApkDramaCache.clear(this)
        apkResult = null
        apkCategory = "全部"
        try {
            File(cacheDir, "drama_apk_input.apk").delete()
        } catch (ignored: Throwable) {
        }
        parseStatus = "已清除缓存"
        parseError = false
    }

    private fun publishJsonStatus(text: String, error: Boolean = false) {
        runOnUiThread {
            jsonStatus = text
            jsonError = error
        }
    }

    private fun clearJsonCache() {
        if (jsonLoading) return
        DramaJsonSource.clear(this)
        jsonInput = ""
        jsonConfig = null
        jsonResult = null
        jsonCategory = "全部"
        jsonStatus = "已清除 JSON 缓存"
        jsonError = false
    }

    private fun startJsonLoad() {
        if (jsonLoading) return
        val raw = jsonInput.trim()
        if (raw.isEmpty()) {
            jsonStatus = "请粘贴 JSON 配置，或选择 JSON 文件"
            jsonError = true
            return
        }
        jsonLoading = true
        jsonError = false
        jsonStatus = if (raw.startsWith("{") || raw.startsWith("[")) "解析 JSON 中…" else "加载 JSON 中…"
        lifecycleScope.launch {
            try {
                val text = if (!raw.startsWith("{") && !raw.startsWith("[") &&
                    (raw.startsWith("http://", true) || raw.startsWith("https://", true))
                ) {
                    publishJsonStatus("下载 JSON 中…")
                    withContext(Dispatchers.IO) { DramaJsonSource.fetchText(raw) }
                } else raw
                if (text != raw) {
                    publishJsonStatus("解析 JSON 中…")
                    runOnUiThread { jsonInput = text }
                }
                publishJsonStatus("请求接口中…")
                val parsed = withContext(Dispatchers.IO) {
                    val p = DramaJsonSource.load(text, "全部")
                    DramaJsonSource.save(this@DramaActivity, text, p.result)
                    p
                }
                jsonConfig = parsed.config
                jsonResult = parsed.result
                jsonCategory = "全部"
                mainTab = 2
                jsonLoading = false
                jsonStatus = "加载成功：${parsed.result.source} · 共 ${parsed.result.dramas.size} 部短剧"
                jsonError = false
            } catch (e: CancellationException) {
                jsonLoading = false
                throw e
            } catch (e: Throwable) {
                jsonLoading = false
                jsonStatus = e.message ?: "加载失败，请检查 JSON 配置"
                jsonError = true
            }
        }
    }

    private fun selectJsonCategory(category: String) {
        if (category == jsonCategory) return
        jsonCategory = category
        val cfg = jsonConfig ?: return
        if (cfg.listUrl.isEmpty()) return // 数据模式：本地按分类过滤
        if (jsonLoading) return
        jsonLoading = true
        jsonError = false
        jsonStatus = "请求接口中…"
        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { DramaJsonSource.fetchList(cfg, category) }
                jsonResult = result
                val text = jsonInput
                if (text.isNotEmpty()) {
                    withContext(Dispatchers.IO) { DramaJsonSource.save(this@DramaActivity, text, result) }
                }
                jsonLoading = false
                jsonStatus = "加载成功：共 ${result.dramas.size} 部短剧"
                jsonError = false
            } catch (e: CancellationException) {
                jsonLoading = false
                throw e
            } catch (e: Throwable) {
                jsonLoading = false
                jsonStatus = e.message ?: "接口请求失败"
                jsonError = true
            }
        }
    }

    private fun onJsonDramaClick(drama: ApkDramaItem) {
        if (drama.episodes.isNotEmpty()) {
            episodeDialogDrama = drama
            return
        }
        if (jsonDetailLoading) return
        val cfg = jsonConfig ?: return
        if (cfg.detailUrl.isEmpty()) {
            jsonStatus = "该短剧没有播放地址，JSON 中也未配置 detail.url"
            jsonError = true
            return
        }
        jsonDetailLoading = true
        jsonError = false
        jsonStatus = "获取剧集中…"
        lifecycleScope.launch {
            try {
                val eps = withContext(Dispatchers.IO) { DramaJsonSource.loadEpisodes(cfg, drama) }
                val updated = drama.copy(episodes = eps)
                val cur = jsonResult
                if (cur != null) {
                    val updatedResult = cur.copy(
                        dramas = cur.dramas.map { if (it.id == updated.id) updated else it }
                    )
                    jsonResult = updatedResult
                    val text = jsonInput
                    if (text.isNotEmpty()) {
                        withContext(Dispatchers.IO) { DramaJsonSource.save(this@DramaActivity, text, updatedResult) }
                    }
                }
                episodeDialogDrama = updated
                jsonStatus = "共 ${eps.size} 集"
                jsonError = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                jsonStatus = e.message ?: "获取剧集失败"
                jsonError = true
            } finally {
                jsonDetailLoading = false
            }
        }
    }

    private fun startApkParse() {
        if (parsing) return
        val mode = apkInputMode
        if (mode == 0) {
            if (selectedApkUri == null) {
                parseStatus = "请先选择本地 APK 文件"
                parseError = true
                return
            }
        } else {
            val link = parseUrl.trim()
            if (link.isEmpty()) {
                parseStatus = "请输入 APK 下载链接"
                parseError = true
                return
            }
            if (!link.startsWith("http://", true) && !link.startsWith("https://", true)) {
                parseStatus = "链接格式不正确，请输入 http/https 链接"
                parseError = true
                return
            }
        }
        parsing = true
        parseError = false
        parseStatus = if (mode == 0) "文件校验中…" else "下载 APK 中…"
        val uri = selectedApkUri
        val localName = selectedApkName
        val link = parseUrl.trim()
        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val ctx = this@DramaActivity
                    val target = File(cacheDir, "drama_apk_input.apk")
                    if (target.exists()) target.delete()
                    val sourceLabel: String
                    if (mode == 0) {
                        if (uri == null) throw ApkParseException("请先选择本地 APK 文件")
                        publishStatus("文件校验中…")
                        copyUriToFile(uri, target)
                        sourceLabel = localName.ifEmpty { "本地 APK" }
                    } else {
                        publishStatus("下载 APK 中…")
                        ApkDramaParser.downloadApk(link, target) { msg -> publishStatus(msg) }
                        sourceLabel = link
                    }
                    val parsed = ApkDramaParser.parseOrThrow(ctx, target, sourceLabel) { msg ->
                        publishStatus(msg)
                    }
                    try {
                        target.delete()
                    } catch (ignored: Throwable) {
                    }
                    ApkDramaCache.save(ctx, parsed)
                    parsed
                }
                apkResult = result
                apkCategory = "全部"
                mainTab = 1
                parsing = false
                parseStatus = "解析成功：共 ${result.dramas.size} 部短剧"
                parseError = false
            } catch (e: CancellationException) {
                parsing = false
                throw e
            } catch (e: Throwable) {
                parsing = false
                parseStatus = e.message ?: "解析失败，请重试"
                parseError = true
            }
        }
    }

    private fun copyUriToFile(uri: Uri, target: File) {
        val resolver = contentResolver
        val descriptor = try {
            resolver.openAssetFileDescriptor(uri, "r")
        } catch (ignored: Throwable) {
            null
        }
        descriptor?.use { afd ->
            val total = afd.length
            if (total > ApkDramaParser.MAX_APK_SIZE) {
                throw ApkParseException("APK 文件过大（超过 300MB）")
            }
        }
        val input = try {
            resolver.openInputStream(uri)
        } catch (ignored: Throwable) {
            null
        } ?: throw ApkParseException("无法读取所选文件")
        target.parentFile?.mkdirs()
        try {
            input.use { stream ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = stream.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > ApkDramaParser.MAX_APK_SIZE) {
                            output.close()
                            target.delete()
                            throw ApkParseException("APK 文件过大（超过 300MB）")
                        }
                        output.write(buffer, 0, read)
                    }
                }
            }
        } catch (e: ApkParseException) {
            throw e
        } catch (e: Throwable) {
            throw ApkParseException("读取所选文件失败")
        }
        if (!target.exists() || target.length() <= 0) {
            throw ApkParseException("不是有效的 APK 文件")
        }
    }

    private fun queryDisplayName(uri: Uri): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return cursor.getString(idx) ?: ""
                }
            }
        } catch (ignored: Throwable) {
        }
        return uri.lastPathSegment.orEmpty()
    }

    private fun openApkDrama(drama: ApkDramaItem, episodeIndex: Int) {
        episodeDialogDrama = null
        val episodes = drama.episodes
        if (episodes.isEmpty()) return
        val index = episodeIndex.coerceIn(0, episodes.size - 1)
        // 过滤掉还没换成真实地址的 playid 剧集，并修正选中下标
        val usable = ArrayList<com.github.tvbox.osc.util.ApkDramaEpisode>()
        var outIndex = 0
        episodes.forEachIndexed { i, ep ->
            if (!ep.url.startsWith("playid:") && ep.url.isNotBlank()) {
                if (i == index) outIndex = usable.size
                usable.add(ep)
            }
        }
        if (usable.isEmpty()) return
        val bundle = Bundle()
        bundle.putString(DramaPlayActivity.EXTRA_APK_TITLE, drama.title)
        bundle.putString(DramaPlayActivity.EXTRA_APK_PICTURE, drama.cover)
        bundle.putString(
            DramaPlayActivity.EXTRA_APK_EPISODES,
            com.google.gson.Gson().toJson(usable)
        )
        bundle.putInt(DramaPlayActivity.EXTRA_APK_INDEX, outIndex)
        jumpActivity(DramaPlayActivity::class.java, bundle)
    }

    /** 选集：如果剧集只有 playid，先用 JSON 的 play 接口换出真实地址 */
    private fun onEpisodePick(drama: ApkDramaItem, index: Int) {
        val ep = drama.episodes.getOrNull(index) ?: return
        if (!ep.url.startsWith("playid:")) {
            openApkDrama(drama, index)
            return
        }
        val cfg = jsonConfig
        if (cfg == null || cfg.playUrl.isEmpty()) {
            jsonStatus = "该剧集只有播放 ID，JSON 中未配置 play.url"
            jsonError = true
            return
        }
        if (jsonDetailLoading) return
        jsonDetailLoading = true
        jsonError = false
        jsonStatus = "获取播放地址中…"
        val ref = ep.url.removePrefix("playid:")
        lifecycleScope.launch {
            try {
                val url = withContext(Dispatchers.IO) { DramaJsonSource.resolvePlayUrl(cfg, ref) }
                val updated = drama.copy(
                    episodes = drama.episodes.mapIndexed { i, e -> if (i == index) e.copy(url = url) else e }
                )
                val cur = jsonResult
                if (cur != null) {
                    val updatedResult = cur.copy(
                        dramas = cur.dramas.map { if (it.id == updated.id) updated else it }
                    )
                    jsonResult = updatedResult
                    val text = jsonInput
                    if (text.isNotEmpty()) {
                        withContext(Dispatchers.IO) { DramaJsonSource.save(this@DramaActivity, text, updatedResult) }
                    }
                }
                jsonStatus = ""
                jsonError = false
                jsonDetailLoading = false
                openApkDrama(updated, index)
            } catch (e: CancellationException) {
                jsonDetailLoading = false
                throw e
            } catch (e: Throwable) {
                jsonDetailLoading = false
                jsonStatus = e.message ?: "获取播放地址失败"
                jsonError = true
            }
        }
    }

    private fun isDramaCategory(name: String?): Boolean {
        val text = name ?: return false
        return text.contains("短剧") || text.contains("短劇") ||
            text.contains("微短剧") || text.contains("竖屏") ||
            text.lowercase().contains("drama")
    }

    private fun onSort(xml: AbsSortXml?) {
        val key = xml?.sourceKey ?: return
        val all = xml.classes?.sortList.orEmpty()
        sortMap[key] = all
        val drama = all.filter { isDramaCategory(it.name) }
        if (drama.isEmpty()) return // 不纳入短剧模块
        // 挑出名称短（通常是真正的短剧/微短剧分类）的那个，作为默认分类
        val best = drama.minByOrNull { it.name.orEmpty().length } ?: drama.first()
        val idx = all.indexOfFirst { it.id == best.id }
        selectedCatIndex[key] = idx.coerceAtLeast(0)

        val name = ApiConfig.get().getSource(key)?.name ?: key
        if (dramaSources.none { it.first == key }) {
            dramaSources = dramaSources + (key to name)
        }
        // 为这个源拉第一页
        sourceListState.getOrPut(key) { SourcePageState(key) }
            .also { if (!it.initialized) loadSourcePage(key, reset = true) }
        refreshAggregate()
    }

    private fun loadSourcePage(sourceKey: String, reset: Boolean) {
        val state = sourceListState[sourceKey] ?: return
        val cats = sortMap[sourceKey].orEmpty()
        val catIndex = selectedCatIndex[sourceKey] ?: 0
        if (cats.isEmpty() || catIndex !in cats.indices) return
        if (reset) {
            state.reset()
        }
        if (state.noMore || state.loading) return
        state.loading = true
        loading = true
        viewModel.getList(sourceKey, cats[catIndex], state.page)
    }

    private fun onList(xml: AbsXml?) {
        val sourceKey = xml?.sourceKey ?: return
        val state = sourceListState[sourceKey] ?: return
        state.loading = false
        loading = sourceListState.values.any { it.loading }
        val list = xml.movie?.videoList?.toList().orEmpty()
        if (list.isEmpty()) {
            state.noMore = true
        } else {
            state.videos.addAll(list)
            state.page += 1
        }
        refreshAggregate()
    }

    private fun refreshAggregate() {
        val target = currentSourceKey
        if (target.isNullOrEmpty()) {
            // 全部：聚合所有短剧源
            val merged = ArrayList<Movie.Video>()
            val seen = HashSet<String>()
            // 按源名排序稳定输出
            dramaSources.forEach { (key, _) ->
                sourceListState[key]?.videos?.forEach { v ->
                    val dedup = "${v.sourceKey ?: key}_${v.id}"
                    if (seen.add(dedup)) merged.add(v)
                }
            }
            videos = merged
            tip = if (merged.isEmpty() && dramaSources.isNotEmpty()) "短剧源正在加载或暂无内容" else ""
        } else {
            videos = sourceListState[target]?.videos?.toList().orEmpty()
        }
    }

    private fun switchSource(key: String?) {
        currentSourceKey = key
        refreshAggregate()
    }

    /** 聚合触底：让正在展示的每个源各自翻下一页 */
    private fun loadMoreVisibleSources() {
        if (loading) return
        val targets = if (currentSourceKey.isNullOrEmpty()) {
            dramaSources.map { it.first }
        } else {
            listOf(currentSourceKey!!)
        }
        var triggered = false
        targets.forEach { key ->
            val st = sourceListState[key] ?: return@forEach
            if (!st.noMore && !st.loading) {
                loadSourcePage(key, reset = false)
                triggered = true
            }
        }
        if (!triggered) {
            // 所有源都没更多，隐藏 loadMore 提示
        }
    }

    private fun openDrama(video: Movie.Video) {
        val bundle = Bundle()
        bundle.putString(DramaPlayActivity.EXTRA_VOD_ID, video.id)
        bundle.putString(
            DramaPlayActivity.EXTRA_SOURCE_KEY,
            video.sourceKey?.takeIf { it.isNotEmpty() }
                ?: currentSourceKey
                ?: sourceListState.entries.firstOrNull { it.value.videos.any { v -> v.id == video.id } }?.key
                ?: ""
        )
        bundle.putString(DramaPlayActivity.EXTRA_TITLE, video.name)
        bundle.putString(DramaPlayActivity.EXTRA_PICTURE, video.pic)
        jumpActivity(DramaPlayActivity::class.java, bundle)
    }

    @Composable
    override fun Content() {
        val theme = LocalBlinkTheme.current
        val typography = LocalBlinkTypography.current
        val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                selectedApkUri = uri
                selectedApkName = queryDisplayName(uri)
                apkInputMode = 0
                parseStatus = "已选择：${selectedApkName.ifEmpty { "本地 APK" }}"
                parseError = false
            }
        }
        val jsonPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                lifecycleScope.launch {
                    try {
                        val text = withContext(Dispatchers.IO) {
                            contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                        }
                        if (text.isBlank()) {
                            jsonStatus = "所选 JSON 文件内容为空"
                            jsonError = true
                        } else {
                            jsonInput = text
                            jsonStatus = "已选择 JSON 文件：${queryDisplayName(uri)}，点击「加载 JSON」"
                            jsonError = false
                        }
                    } catch (e: Throwable) {
                        jsonStatus = "读取 JSON 文件失败"
                        jsonError = true
                    }
                }
            }
        }
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                DramaHeader()
                if (mainTab == 2) {
                    JsonConfigCard(
                        themeAccent = theme.accent,
                        typography = typography,
                        onPickJson = { jsonPicker.launch(arrayOf("application/json", "text/*", "*/*")) },
                        onInputChange = { jsonInput = it },
                        onStart = { startJsonLoad() },
                        onClear = { clearJsonCache() }
                    )
                } else {
                    ApkParseCard(
                        themeAccent = theme.accent,
                        typography = typography,
                        onPickApk = { apkPicker.launch(arrayOf("*/*")) },
                        onUrlChange = {
                            parseUrl = it
                            if (it.isNotEmpty()) apkInputMode = 1
                        },
                        onStart = { startApkParse() },
                        onClearCache = { clearApkCache() }
                    )
                }
                MainTabs(
                    selected = mainTab,
                    subscriptionCount = videos.size,
                    apkCount = apkResult?.dramas?.size ?: 0,
                    jsonCount = jsonResult?.dramas?.size ?: 0,
                    onSelect = { mainTab = it }
                )
                Box(modifier = Modifier.fillMaxSize()) {
                    when (mainTab) {
                        0 -> SubscriptionContent(
                            sources = dramaSources,
                            currentSourceKey = currentSourceKey,
                            videos = videos,
                            loading = loading,
                            tip = tip,
                            onSelectSource = { switchSource(it) },
                            onLoadMore = { loadMoreVisibleSources() },
                            onItemClick = { openDrama(it) }
                        )
                        1 -> ApkResultContent()
                        else -> JsonResultContent()
                    }
                }
            }
            HomeBottomNav(
                actions = MainNav.items(this@DramaActivity),
                onAction = { MainNav.navigate(this@DramaActivity, it, MainNav.KEY_DRAMA) },
                selectedKey = MainNav.KEY_DRAMA,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
        episodeDialogDrama?.let { drama ->
            EpisodeDialog(
                drama = drama,
                onDismiss = { episodeDialogDrama = null },
                onSelect = { index -> onEpisodePick(drama, index) }
            )
        }
    }

    @Composable
    private fun ApkParseCard(
        themeAccent: Color,
        typography: com.github.tvbox.osc.ui.theme.BlinkTypography,
        onPickApk: () -> Unit,
        onUrlChange: (String) -> Unit,
        onStart: () -> Unit,
        onClearCache: () -> Unit
    ) {
        val shape = BlinkShapes.Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BlinkDimens.PageHorizontal, vertical = BlinkDimens.Space4)
                .clip(shape)
                .background(BlinkColors.Card)
                .border(BlinkDimens.Stroke, BlinkColors.Stroke, shape)
                .padding(BlinkDimens.Space12)
        ) {
            Text(
                text = "APK 本地解析",
                color = BlinkColors.TextPrimary,
                style = typography.sub.copy(fontWeight = FontWeight.SemiBold)
            )
            Spacer(modifier = Modifier.height(BlinkDimens.Space8))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BlinkButton(
                    text = "选择本地 APK",
                    onClick = onPickApk,
                    style = BlinkButtonStyle.Ghost,
                    enabled = !parsing,
                    contentPadding = PaddingValues(
                        horizontal = BlinkDimens.Space12,
                        vertical = BlinkDimens.Space8
                    )
                )
                Spacer(modifier = Modifier.width(BlinkDimens.Space8))
                Text(
                    text = if (selectedApkUri != null) selectedApkName.ifEmpty { "已选择 APK" } else "未选择文件",
                    color = if (selectedApkUri != null) BlinkColors.TextPrimary else BlinkColors.TextTertiary,
                    style = typography.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(BlinkDimens.Space8))
            BasicTextField(
                value = parseUrl,
                onValueChange = onUrlChange,
                singleLine = true,
                enabled = !parsing,
                textStyle = typography.caption.copy(color = BlinkColors.TextPrimary),
                cursorBrush = SolidColor(themeAccent),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { innerTextField ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(BlinkShapes.Radius8)
                            .background(BlinkColors.GhostFill)
                            .border(BlinkDimens.Stroke, BlinkColors.Stroke, BlinkShapes.Radius8)
                            .padding(horizontal = BlinkDimens.Space12, vertical = BlinkDimens.Space12),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (parseUrl.isEmpty()) {
                            Text(
                                text = "输入 APK 下载链接（http/https）",
                                color = BlinkColors.TextTertiary,
                                style = typography.caption
                            )
                        }
                        innerTextField()
                    }
                }
            )
            Spacer(modifier = Modifier.height(BlinkDimens.Space8))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
            ) {
                BlinkButton(
                    text = if (parsing) "解析中…" else "开始解析",
                    onClick = onStart,
                    enabled = !parsing,
                    contentPadding = PaddingValues(
                        horizontal = BlinkDimens.Space16,
                        vertical = BlinkDimens.Space8
                    )
                )
                BlinkButton(
                    text = "清除缓存",
                    onClick = onClearCache,
                    style = BlinkButtonStyle.Ghost,
                    enabled = !parsing,
                    contentPadding = PaddingValues(
                        horizontal = BlinkDimens.Space12,
                        vertical = BlinkDimens.Space8
                    )
                )
                Spacer(modifier = Modifier.weight(1f))
                if (parsing) {
                    CircularProgressIndicator(
                        color = themeAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(BlinkDimens.Space4))
                }
                if (apkResult != null) {
                    Text(
                        text = "已缓存 ${apkResult?.dramas?.size ?: 0} 部",
                        color = BlinkColors.TextTertiary,
                        style = typography.caption
                    )
                }
            }
            if (parseStatus.isNotEmpty()) {
                Spacer(modifier = Modifier.height(BlinkDimens.Space8))
                Text(
                    text = parseStatus,
                    color = if (parseError) BlinkColors.Error else BlinkColors.TextSecondary,
                    style = typography.caption,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    @Composable
    private fun JsonConfigCard(
        themeAccent: Color,
        typography: com.github.tvbox.osc.ui.theme.BlinkTypography,
        onPickJson: () -> Unit,
        onInputChange: (String) -> Unit,
        onStart: () -> Unit,
        onClear: () -> Unit
    ) {
        val shape = BlinkShapes.Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BlinkDimens.PageHorizontal, vertical = BlinkDimens.Space4)
                .clip(shape)
                .background(BlinkColors.Card)
                .border(BlinkDimens.Stroke, BlinkColors.Stroke, shape)
                .padding(BlinkDimens.Space12)
        ) {
            Text(
                text = "JSON 短剧配置",
                color = BlinkColors.TextPrimary,
                style = typography.sub.copy(fontWeight = FontWeight.SemiBold)
            )
            Spacer(modifier = Modifier.height(BlinkDimens.Space8))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BlinkButton(
                    text = "选择 JSON 文件",
                    onClick = onPickJson,
                    style = BlinkButtonStyle.Ghost,
                    enabled = !jsonLoading,
                    contentPadding = PaddingValues(
                        horizontal = BlinkDimens.Space12,
                        vertical = BlinkDimens.Space8
                    )
                )
                Spacer(modifier = Modifier.width(BlinkDimens.Space8))
                Text(
                    text = if (jsonConfig != null) "当前：${jsonConfig?.name.orEmpty()}" else "未加载配置",
                    color = if (jsonConfig != null) BlinkColors.TextPrimary else BlinkColors.TextTertiary,
                    style = typography.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(BlinkDimens.Space8))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(96.dp)
                    .clip(BlinkShapes.Radius8)
                    .background(BlinkColors.GhostFill)
                    .border(BlinkDimens.Stroke, BlinkColors.Stroke, BlinkShapes.Radius8)
                    .padding(horizontal = BlinkDimens.Space12, vertical = BlinkDimens.Space8),
                contentAlignment = Alignment.TopStart
            ) {
                BasicTextField(
                    value = jsonInput,
                    onValueChange = onInputChange,
                    enabled = !jsonLoading,
                    textStyle = typography.caption.copy(color = BlinkColors.TextPrimary),
                    cursorBrush = SolidColor(themeAccent),
                    modifier = Modifier.fillMaxWidth()
                )
                if (jsonInput.isEmpty()) {
                    Text(
                        text = "粘贴 JSON 配置（接口配置或 dramas 数据），也可填 JSON 链接",
                        color = BlinkColors.TextTertiary,
                        style = typography.caption
                    )
                }
            }
            Spacer(modifier = Modifier.height(BlinkDimens.Space8))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
            ) {
                BlinkButton(
                    text = if (jsonLoading) "加载中…" else "加载 JSON",
                    onClick = onStart,
                    enabled = !jsonLoading,
                    contentPadding = PaddingValues(
                        horizontal = BlinkDimens.Space16,
                        vertical = BlinkDimens.Space8
                    )
                )
                BlinkButton(
                    text = "清除 JSON",
                    onClick = onClear,
                    style = BlinkButtonStyle.Ghost,
                    enabled = !jsonLoading,
                    contentPadding = PaddingValues(
                        horizontal = BlinkDimens.Space12,
                        vertical = BlinkDimens.Space8
                    )
                )
                Spacer(modifier = Modifier.weight(1f))
                if (jsonLoading || jsonDetailLoading) {
                    CircularProgressIndicator(
                        color = themeAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(BlinkDimens.Space4))
                }
                if (jsonResult != null) {
                    Text(
                        text = "共 ${jsonResult?.dramas?.size ?: 0} 部",
                        color = BlinkColors.TextTertiary,
                        style = typography.caption
                    )
                }
            }
            if (jsonStatus.isNotEmpty()) {
                Spacer(modifier = Modifier.height(BlinkDimens.Space8))
                Text(
                    text = jsonStatus,
                    color = if (jsonError) BlinkColors.Error else BlinkColors.TextSecondary,
                    style = typography.caption,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    @Composable
    private fun MainTabs(
        selected: Int,
        subscriptionCount: Int,
        apkCount: Int,
        jsonCount: Int,
        onSelect: (Int) -> Unit
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BlinkDimens.PageHorizontal, vertical = BlinkDimens.Space4),
            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BlinkChip(
                text = if (subscriptionCount > 0) "订阅源 $subscriptionCount" else "订阅源",
                selected = selected == 0,
                onClick = { if (selected != 0) onSelect(0) }
            )
            BlinkChip(
                text = if (apkCount > 0) "APK解析结果 $apkCount" else "APK解析结果",
                selected = selected == 1,
                onClick = { if (selected != 1) onSelect(1) }
            )
            BlinkChip(
                text = if (jsonCount > 0) "JSON短剧 $jsonCount" else "JSON配置",
                selected = selected == 2,
                onClick = { if (selected != 2) onSelect(2) }
            )
        }
    }

    @Composable
    private fun SubscriptionContent(
        sources: List<Pair<String, String>>,
        currentSourceKey: String?,
        videos: List<Movie.Video>,
        loading: Boolean,
        tip: String,
        onSelectSource: (String?) -> Unit,
        onLoadMore: () -> Unit,
        onItemClick: (Movie.Video) -> Unit
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (sources.isNotEmpty()) {
                SourceBar(
                    sources = listOf(null to "全部") + sources,
                    currentKey = currentSourceKey,
                    onSelect = onSelectSource
                )
            }
            Box(modifier = Modifier.fillMaxSize()) {
                when {
                    sources.isEmpty() -> CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = BlinkColors.Brand
                    )
                    videos.isEmpty() && loading -> CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = BlinkColors.Brand
                    )
                    videos.isEmpty() -> Text(
                        text = "暂无短剧内容",
                        color = BlinkColors.TextTertiary,
                        modifier = Modifier.align(Alignment.Center)
                    )
                    else -> DramaGrid(
                        videos = videos,
                        loading = loading,
                        onLoadMore = onLoadMore,
                        onItemClick = onItemClick
                    )
                }
                if (tip.isNotEmpty()) {
                    Text(
                        text = tip,
                        color = BlinkColors.TextTertiary,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = BlinkDimens.Space4)
                    )
                }
            }
        }
    }

    @Composable
    private fun ApkResultContent() {
        val result = apkResult
        if (result == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (parsing) parseStatus.ifEmpty { "解析中…" } else "暂无 APK 解析结果\n可在上方选择 APK 或输入链接开始解析",
                    color = BlinkColors.TextTertiary,
                    style = LocalBlinkTypography.current.caption,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(horizontal = BlinkDimens.PageHorizontal)
                )
            }
            return
        }
        val categories = result.categories.ifEmpty { listOf("全部") }
        val filtered = if (apkCategory == "全部" || apkCategory.isEmpty()) {
            result.dramas
        } else {
            result.dramas.filter { it.category == apkCategory }
        }
        Column(modifier = Modifier.fillMaxSize()) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = BlinkDimens.PageHorizontal, vertical = BlinkDimens.Space2),
                horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap)
            ) {
                items(count = categories.size) { index ->
                    val cat = categories[index]
                    BlinkChip(
                        text = cat,
                        selected = cat == apkCategory,
                        onClick = { apkCategory = cat }
                    )
                }
            }
            if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "该分类暂无短剧",
                        color = BlinkColors.TextTertiary,
                        style = LocalBlinkTypography.current.caption
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = BlinkDimens.PageHorizontal,
                        end = BlinkDimens.PageHorizontal,
                        top = BlinkDimens.Space4,
                        bottom = 96.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap),
                    verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space12)
                ) {
                    itemsIndexed(filtered) { _, item ->
                        ApkDramaCard(item = item, onClick = { episodeDialogDrama = item })
                    }
                }
            }
        }
    }

    @Composable
    private fun JsonResultContent() {
        val result = jsonResult
        if (result == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (jsonLoading) jsonStatus.ifEmpty { "加载中…" } else "暂无 JSON 短剧数据\n可在上方粘贴 JSON 配置或选择 JSON 文件",
                    color = BlinkColors.TextTertiary,
                    style = LocalBlinkTypography.current.caption,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(horizontal = BlinkDimens.PageHorizontal)
                )
            }
            return
        }
        val categories = result.categories.ifEmpty { listOf("全部") }
        val dataMode = jsonConfig?.listUrl.isNullOrEmpty()
        val filtered = if (jsonCategory == "全部" || jsonCategory.isEmpty()) {
            result.dramas
        } else {
            val local = result.dramas.filter { it.category == jsonCategory }
            if (local.isEmpty() && !dataMode) result.dramas else local
        }
        Column(modifier = Modifier.fillMaxSize()) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = BlinkDimens.PageHorizontal, vertical = BlinkDimens.Space2),
                horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap)
            ) {
                items(count = categories.size) { index ->
                    val cat = categories[index]
                    BlinkChip(
                        text = cat,
                        selected = cat == jsonCategory,
                        onClick = { selectJsonCategory(cat) }
                    )
                }
            }
            if (jsonLoading) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = BlinkDimens.PageHorizontal, vertical = BlinkDimens.Space4),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        color = BlinkColors.Brand,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(BlinkDimens.Space8))
                    Text(
                        text = jsonStatus.ifEmpty { "加载中…" },
                        color = BlinkColors.TextSecondary,
                        style = LocalBlinkTypography.current.caption
                    )
                }
            }
            if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "该分类暂无短剧",
                        color = BlinkColors.TextTertiary,
                        style = LocalBlinkTypography.current.caption
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = BlinkDimens.PageHorizontal,
                        end = BlinkDimens.PageHorizontal,
                        top = BlinkDimens.Space4,
                        bottom = 96.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap),
                    verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space12)
                ) {
                    itemsIndexed(filtered, key = { idx, item -> "${item.id}_$idx" }) { _, item ->
                        ApkDramaCard(item = item, onClick = { onJsonDramaClick(item) })
                    }
                }
            }
        }
    }

    @Composable
    private fun ApkDramaCard(item: ApkDramaItem, onClick: () -> Unit) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onClick() }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 4f)
            ) {
                PosterImage(
                    url = item.cover,
                    label = item.title,
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = 12.dp
                )
                val note = item.note.takeIf { it.isNotEmpty() }
                    ?: if (item.episodes.isNotEmpty()) "共${item.episodes.size}集" else ""
                if (note.isNotEmpty()) {
                    Text(
                        text = note,
                        color = Color.White,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .background(Color(0xCC000000), RoundedCornerShape(6.dp))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
                if (item.category.isNotEmpty()) {
                    Text(
                        text = item.category,
                        color = Color.White,
                        fontSize = 9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                            .background(BlinkColors.Brand.copy(alpha = 0.85f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(BlinkDimens.Space4))
            Text(
                text = item.title,
                color = Color.White,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    @Composable
    private fun EpisodeDialog(
        drama: ApkDramaItem,
        onDismiss: () -> Unit,
        onSelect: (Int) -> Unit
    ) {
        val theme = LocalBlinkTheme.current
        val typography = LocalBlinkTypography.current
        val shape = BlinkShapes.Card
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable { onDismiss() },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth(0.9f)
                        .heightIn(max = 520.dp)
                        .clip(shape)
                        .background(BlinkColors.OverlayElevated)
                        .border(BlinkDimens.Stroke, BlinkColors.Stroke, shape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { }
                        .padding(BlinkDimens.Space16)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = drama.title,
                                color = BlinkColors.TextPrimary,
                                style = typography.body.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "共 ${drama.episodes.size} 集 · 点击选集播放",
                                color = BlinkColors.TextTertiary,
                                style = typography.caption
                            )
                        }
                        Text(
                            text = "✕",
                            color = BlinkColors.TextSecondary,
                            style = typography.sub,
                            modifier = Modifier
                                .clip(BlinkShapes.Capsule)
                                .clickable { onDismiss() }
                                .padding(horizontal = BlinkDimens.Space8, vertical = BlinkDimens.Space4)
                        )
                    }
                    Spacer(modifier = Modifier.height(BlinkDimens.Space12))
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                        horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8),
                        verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
                    ) {
                        itemsIndexed(drama.episodes) { index, ep ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(BlinkShapes.Radius8)
                                    .background(BlinkColors.GhostFill)
                                    .border(BlinkDimens.Stroke, BlinkColors.Stroke, BlinkShapes.Radius8)
                                    .clickable { onSelect(index) }
                                    .padding(horizontal = BlinkDimens.Space8, vertical = BlinkDimens.Space12),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = ep.name.ifBlank { "第${index + 1}集" },
                                    color = BlinkColors.TextPrimary,
                                    style = typography.caption,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun DramaHeader() {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = BlinkDimens.PageHorizontal,
                    end = BlinkDimens.PageHorizontal,
                    top = BlinkDimens.Space12,
                    bottom = BlinkDimens.Space4
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "短剧",
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.weight(1f))
            val cur = currentSourceKey
            val name = if (cur == null) "全部源" else ApiConfig.get().getSource(cur)?.name.orEmpty()
            val count = if (cur == null) dramaSources.size else 1
            Text(
                text = "★ $name · ${count}个源",
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    @Composable
    private fun SourceBar(
        sources: List<Pair<String?, String>>,
        currentKey: String?,
        onSelect: (String?) -> Unit
    ) {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(
                horizontal = BlinkDimens.PageHorizontal,
                vertical = BlinkDimens.Space2
            ),
            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap)
        ) {
            items(count = sources.size) { index ->
                val (key, name) = sources[index]
                BlinkChip(
                    text = name,
                    selected = key == currentKey,
                    count = 0,
                    onClick = { if (key != currentKey) onSelect(key) }
                )
            }
        }
    }

    @Composable
    private fun DramaGrid(
        videos: List<Movie.Video>,
        loading: Boolean,
        onLoadMore: () -> Unit,
        onItemClick: (Movie.Video) -> Unit
    ) {
        val gridState = rememberLazyGridState()
        LaunchedEffect(currentSourceKey) { gridState.scrollToItem(0) }
        LaunchedEffect(videos.size, loading) {
            snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
                .distinctUntilChanged()
                .collect { last ->
                    if (!loading && last >= videos.size - 4 && videos.isNotEmpty()) {
                        onLoadMore()
                    }
                }
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = BlinkDimens.PageHorizontal,
                end = BlinkDimens.PageHorizontal,
                top = BlinkDimens.Space4,
                bottom = 96.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap),
            verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space12)
        ) {
            items(count = videos.size) { index ->
                DramaCard(video = videos[index], onClick = { onItemClick(videos[index]) })
            }
        }
    }

    @Composable
    private fun DramaCard(video: Movie.Video, onClick: () -> Unit) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onClick() }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 4f)
            ) {
                PosterImage(
                    url = video.pic.orEmpty(),
                    label = video.name.orEmpty(),
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = 12.dp
                )
                val note = video.note?.takeIf { it.isNotEmpty() }
                if (!note.isNullOrEmpty()) {
                    Text(
                        text = note,
                        color = Color.White,
                        fontSize = 10.sp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .background(
                                color = Color(0xCC000000),
                                shape = RoundedCornerShape(6.dp)
                            )
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
                val srcName = sourceKeyShort(video.sourceKey)
                if (srcName.isNotEmpty()) {
                    Text(
                        text = srcName,
                        color = Color.White,
                        fontSize = 9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                            .background(
                                color = BlinkColors.Brand.copy(alpha = 0.85f),
                                shape = RoundedCornerShape(6.dp)
                            )
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(BlinkDimens.Space4))
            Text(
                text = video.name.orEmpty(),
                color = Color.White,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    private fun sourceKeyShort(key: String?): String {
        if (key.isNullOrEmpty()) return ""
        val name = ApiConfig.get().getSource(key)?.name ?: key
        // 取第一个 / 或空格前的片段，短的好看
        val slash = name.indexOf('/')
        val space = name.indexOf(' ')
        val cut = listOf(slash, space).filter { it > 0 }.minOrNull() ?: name.length
        return name.substring(0, cut).take(8)
    }

    /** 单源分页状态 */
    private class SourcePageState(val key: String) {
        var initialized = false
        var loading = false
        var noMore = false
        var page = 1
        val videos = ArrayList<Movie.Video>()
        fun reset() {
            initialized = true
            loading = false
            noMore = false
            page = 1
            videos.clear()
        }
    }
}
