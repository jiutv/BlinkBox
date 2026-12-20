package com.github.tvbox.osc.util

import android.content.Context
import dev.openhongguo.Episode
import dev.openhongguo.EpisodeOptions
import dev.openhongguo.ErrorCode
import dev.openhongguo.OpenhongguoClient
import dev.openhongguo.OpenhongguoException
import dev.openhongguo.PlaybackResult
import dev.openhongguo.SearchOptions
import dev.openhongguo.SeriesSummary
import dev.openhongguo.ShortFilterQuery
import dev.openhongguo.ShortRankQuery
import dev.openhongguo.Stream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.util.Locale

/**
 * 内置红果短剧数据源：通过匿名 SDK 获取完整分集列表与可播放地址（含 CENC 内容密钥）。
 * 播放地址形如 hgplay:<episodeId>，由播放器在真正播放前调用 [resolvePlay] 解析。
 */
object HongguoSource {

    const val EPISODE_PREFIX = "hgplay:"
    const val VIDEO_UA =
        "com.phoenix.read/71332 (Linux; U; Android 16; zh_CN; 25053RT47C; " +
            "Build/BP2A.250605.031.A3; Cronet/TTNetVersion:04657795 2026-01-23 " +
            "QuicVersion:c67e9834 2025-09-08)"
    const val REFERER = "https://novel.snssdk.com/"

    data class ResolvedPlay(
        val url: String,
        val backupUrl: String = "",
        val keyHex: String? = null,
        val quality: String = ""
    )

    /** 红果筛选面板中的一个选项 */
    data class FilterOption(val name: String, val value: String)

    /** 红果筛选面板中的一组条件（主题 / 设定 / 背景 / 排序 / 受众 / 时间…） */
    data class FilterGroup(val key: String, val name: String, val options: List<FilterOption>)

    /** 红果列表中的一部短剧 */
    data class Drama(
        val id: String,
        val title: String,
        val cover: String,
        val episodeCount: Int,
        val category: String = ""
    )

    /** 红果筛选列表的一页 */
    data class DramaPage(
        val items: List<Drama>,
        val hasMore: Boolean,
        val cursor: String
    )

    /** 短剧榜单个榜单 */
    data class RankBoardItem(val id: String, val name: String)

    /** 短剧榜单内容分类（全部 / 真人剧 / 漫剧 / AI剧…）及其下的榜单 */
    data class RankContentItem(
        val id: String,
        val name: String,
        val boards: List<RankBoardItem>
    )

    /** 短剧榜单中的一行 */
    data class RankDrama(val rank: Int, val drama: Drama, val score: String)

    /** 短剧榜单的一页 */
    data class RankPage(
        val contents: List<RankContentItem>,
        val content: String,
        val board: String,
        val items: List<RankDrama>,
        val hasMore: Boolean,
        val cursor: String
    )

    private data class CachedPlay(val play: ResolvedPlay, val expiresAt: Long)

    private val playCache = LinkedHashMap<String, CachedPlay>(8, 0.75f, true)

    /** 串行化播放解析：避免预取下一集与用户切集同时调用 SDK / resetDevice 产生竞争 */
    private val resolveLock = Mutex()

    @Volatile
    private var client: OpenhongguoClient? = null

    @Volatile
    private var hotKeywordsCache: List<String>? = null

    /** 同步读取已缓存的播放解析结果（不发起网络请求），命中时可直接起播 */
    fun cachedPlayOrNull(episodeId: String): ResolvedPlay? = cachedPlay(episodeId)

    private fun cachedPlay(episodeId: String): ResolvedPlay? {
        synchronized(playCache) {
            val entry = playCache[episodeId] ?: return null
            if (System.currentTimeMillis() + 30_000L >= entry.expiresAt) {
                playCache.remove(episodeId)
                return null
            }
            return entry.play
        }
    }

    private fun cachePlay(episodeId: String, play: ResolvedPlay) {
        val expiresAt = System.currentTimeMillis() + 10 * 60_000L
        synchronized(playCache) {
            playCache[episodeId] = CachedPlay(play, expiresAt)
            while (playCache.size > 12) {
                val oldest = playCache.keys.firstOrNull() ?: break
                playCache.remove(oldest)
            }
        }
    }

    private suspend fun <T> withSdk(
        timeoutMs: Long,
        timeoutMessage: String,
        block: suspend () -> T
    ): T {
        return try {
            withTimeout(timeoutMs) { block() }
        } catch (e: TimeoutCancellationException) {
            throw IllegalStateException(timeoutMessage)
        } catch (e: CancellationException) {
            throw e
        } catch (e: OpenhongguoException) {
            throw IllegalStateException(friendlyMessage(e))
        } catch (e: Throwable) {
            throw IllegalStateException(e.message?.takeIf { it.isNotBlank() } ?: "红果接口请求失败，请稍后重试")
        }
    }

    /** 获取红果短剧的筛选面板；genre 为空表示全部体裁。 */
    suspend fun loadFilterPanel(context: Context, genre: String = ""): List<FilterGroup> {
        return withSdk(15_000, "加载红果分类超时，请检查网络后重试") {
            client(context).shortFilterPanel(genre).map { row ->
                FilterGroup(
                    key = row.key,
                    name = row.name,
                    options = row.options.map { FilterOption(it.name, it.value) }
                )
            }
        }
    }

    /** 按筛选条件分页加载红果短剧列表。 */
    suspend fun loadFilterPage(
        context: Context,
        selections: Map<String, String>,
        cursor: String? = null
    ): DramaPage {
        return withSdk(20_000, "加载红果短剧列表超时，请检查网络后重试") {
            val picked = LinkedHashMap<String, List<String>>()
            for ((key, value) in selections) {
                if (value.isNotBlank()) picked[key] = listOf(value)
            }
            val sdk = client(context)
            val page = sdk.shortFilter(ShortFilterQuery(if (picked.isEmpty()) null else picked, cursor))
            val items = fillMissingCovers(sdk, page.items)
            DramaPage(mapSummaries(items), page.hasMore, page.cursor)
        }
    }

    /** 红果搜索短剧，分页返回。 */
    suspend fun searchPage(context: Context, query: String, cursor: String? = null): DramaPage {
        val keyword = query.trim()
        if (keyword.isEmpty()) throw IllegalStateException("请输入要搜索的剧名")
        return try {
            withTimeout(25_000) {
                val sdk = client(context)
                val page = sdk.search(keyword, SearchOptions(cursor, null, null, null))
                val items = fillMissingCovers(sdk, page.items)
                DramaPage(mapSummaries(items), page.hasMore, page.cursor)
            }
        } catch (e: TimeoutCancellationException) {
            throw IllegalStateException("搜索红果短剧超时，请检查网络后重试")
        } catch (e: CancellationException) {
            throw e
        } catch (e: OpenhongguoException) {
            if (e.code == ErrorCode.ANONYMOUS_LIMITED) {
                DramaPage(emptyList(), false, "")
            } else {
                throw IllegalStateException(friendlyMessage(e))
            }
        } catch (e: Throwable) {
            throw IllegalStateException(e.message?.takeIf { it.isNotBlank() } ?: "搜索红果短剧失败，请稍后重试")
        }
    }

    /** 搜索页热搜词：「猜你想搜」+ 热点话题，失败时回退搜索提示词；失败返回空列表 */
    suspend fun hotSearchKeywords(context: Context): List<String> {
        hotKeywordsCache?.let { return it }
        return try {
            withTimeout(15_000) {
                val sdk = client(context)
                val out = LinkedHashSet<String>()
                try {
                    val hot = sdk.hotSearch()
                    hot.guesses.forEach { item ->
                        val title = item.title.trim()
                        if (title.isNotEmpty()) out.add(title)
                    }
                    hot.boards.forEach { board ->
                        board.topics.forEach { topic ->
                            val query = topic.query.trim().ifEmpty { topic.title.trim() }
                            if (query.isNotEmpty()) out.add(query)
                        }
                    }
                } catch (_: Throwable) {
                }
                if (out.isEmpty()) {
                    try {
                        sdk.searchCues().forEach { cue ->
                            val word = cue.trim()
                            if (word.isNotEmpty()) out.add(word)
                        }
                    } catch (_: Throwable) {
                    }
                }
                val result = out.take(20)
                if (result.isNotEmpty()) hotKeywordsCache = result
                result
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /** 搜索联想词：输入前缀时返回候选词，失败返回空列表 */
    suspend fun suggestKeywords(context: Context, prefix: String): List<String> {
        val keyword = prefix.trim()
        if (keyword.isEmpty()) return emptyList()
        return try {
            withTimeout(10_000) {
                client(context).suggest(keyword)
                    .mapNotNull { suggestion ->
                        suggestion.text.trim().ifEmpty { suggestion.keyword.trim() }
                            .takeIf { it.isNotEmpty() }
                    }
                    .distinct()
                    .take(12)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /** 短剧榜单：content/board 为空表示服务端默认的「全部 · 推荐榜」 */
    suspend fun loadRankPage(
        context: Context,
        content: String?,
        board: String?,
        cursor: String?
    ): RankPage {
        return withSdk(20_000, "加载短剧榜单超时，请检查网络后重试") {
            val sdk = client(context)
            val page = sdk.shortRank(
                ShortRankQuery(
                    content = content?.takeIf { it.isNotBlank() },
                    board = board?.takeIf { it.isNotBlank() },
                    cursor = cursor?.takeIf { it.isNotBlank() }
                )
            )
            val contents = page.contents.map { c ->
                RankContentItem(
                    id = c.id,
                    name = c.name,
                    boards = c.boards.map { b -> RankBoardItem(b.id, b.name) }
                )
            }
            val items = page.items.mapNotNull { item ->
                val sid = item.seriesId.trim()
                val title = item.title.trim()
                if (sid.isEmpty() || title.isEmpty()) return@mapNotNull null
                val rank = if (item.position > 0) item.position else item.rank
                RankDrama(
                    rank = rank,
                    drama = Drama(
                        id = sid,
                        title = title,
                        cover = item.coverUrl.trim(),
                        episodeCount = item.episodeCount,
                        category = ""
                    ),
                    score = item.score.trim()
                )
            }
            RankPage(
                contents = contents,
                content = page.content,
                board = page.board,
                items = items,
                hasMore = page.hasMore,
                cursor = page.cursor
            )
        }
    }

    /** 相关推荐：与当前短剧相似的作品列表，失败返回空列表 */
    suspend fun relatedDramas(context: Context, seriesId: String): List<Drama> {
        if (seriesId.isBlank()) return emptyList()
        return try {
            withTimeout(15_000) {
                val sdk = client(context)
                val recommend = sdk.seriesRecommend(seriesId)
                val items = fillMissingCovers(sdk, recommend.items)
                mapSummaries(items).filter { it.id != seriesId }.take(24)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /**
     * 搜索接口对部分直接返回的短剧卡片没有下发封面（SDK 解析时也没带上 series_cover），
     * 这里对缺封面且 ID 合法的条目用批量详情接口补齐封面/集数；失败则忽略，仍用文字占位图。
     */
    private suspend fun fillMissingCovers(
        sdk: OpenhongguoClient,
        items: List<SeriesSummary>
    ): List<SeriesSummary> {
        val missing = items.filter { it.coverUrl.isBlank() && isValidSeriesId(it.id) }
        if (missing.isEmpty()) return items
        val details = try {
            sdk.getSeriesBatch(missing.map { it.id })
        } catch (ignored: Throwable) {
            emptyList()
        }
        if (details.isEmpty()) return items
        val byId = details.mapNotNull { detail ->
            detail.series?.let { series -> series.id to series }
        }.toMap()
        return items.map { item ->
            val series = byId[item.id] ?: return@map item
            val cover = item.coverUrl.ifBlank { series.coverUrl.trim() }
            val count = if (item.episodeCount > 0) item.episodeCount else series.episodeCount
            if (cover == item.coverUrl && count == item.episodeCount) {
                item
            } else {
                item.copy(coverUrl = cover, episodeCount = count)
            }
        }
    }

    private fun isValidSeriesId(id: String): Boolean {
        if (id.length < 4 || id.length > 25) return false
        return id.all { it in '0'..'9' }
    }

    private fun mapSummaries(items: List<SeriesSummary>): List<Drama> {
        val out = ArrayList<Drama>()
        for (item in items) {
            val id = item.id.trim()
            if (id.isEmpty()) continue
            out.add(
                Drama(
                    id = id,
                    title = item.title.trim().ifEmpty { "未命名短剧" },
                    cover = item.coverUrl.trim(),
                    episodeCount = item.episodeCount,
                    category = item.category.trim()
                )
            )
        }
        return out
    }

    private fun client(context: Context): OpenhongguoClient {
        client?.let { return it }
        synchronized(this) {
            client?.let { return it }
            val app = context.applicationContext ?: context
            val created = OpenhongguoClient.create(app)
            client = created
            return created
        }
    }

    /** 获取一部红果短剧的完整分集列表。 */
    suspend fun listEpisodes(context: Context, seriesId: String): List<ApkDramaEpisode> {
        if (seriesId.isBlank()) throw IllegalStateException("短剧 ID 无效")
        return try {
            withTimeout(20_000) { listEpisodesInternal(context, seriesId) }
        } catch (e: TimeoutCancellationException) {
            throw IllegalStateException("获取红果剧集列表超时，请检查网络后重试")
        }
    }

    private suspend fun listEpisodesInternal(context: Context, seriesId: String): List<ApkDramaEpisode> {
        val sdk = client(context)
        val all = ArrayList<Episode>()
        var cursor: String? = null
        for (page in 0 until 20) {
            val fetched = try {
                if (cursor == null) {
                    sdk.listEpisodes(seriesId)
                } else {
                    sdk.listEpisodes(seriesId, EpisodeOptions(cursor, null))
                }
            } catch (e: OpenhongguoException) {
                if (all.isEmpty()) throw IllegalStateException(friendlyMessage(e))
                null
            }
            val result = fetched ?: break
            all.addAll(result.items)
            if (!result.hasMore || result.cursor.isEmpty()) break
            cursor = result.cursor
        }
        val episodes = ArrayList<ApkDramaEpisode>()
        val seen = HashSet<String>()
        for (raw in all) {
            val id = raw.id.trim()
            if (id.isEmpty() || !seen.add(id)) continue
            val number = if (raw.number > 0) raw.number else episodes.size + 1
            val title = raw.title.trim().ifEmpty { "第${number}集" }
            episodes.add(ApkDramaEpisode(episodes.size + 1, title, EPISODE_PREFIX + id))
        }
        if (episodes.isEmpty()) throw IllegalStateException("红果没有返回可播放的剧集")
        return episodes
    }

    /** 解析某一集的播放地址与（加密时的）CENC 内容密钥。 */
    suspend fun resolvePlay(context: Context, episodeId: String): ResolvedPlay {
        if (episodeId.isBlank()) throw IllegalStateException("剧集信息无效")
        return try {
            withTimeout(25_000) { resolvePlayInternal(context, episodeId, true) }
        } catch (e: TimeoutCancellationException) {
            throw IllegalStateException("获取红果播放地址超时，请检查网络后重试")
        }
    }

    /** 预取下一集播放地址：提前解析并写入缓存，切集时可直接起播不再等待网络 */
    suspend fun prefetchPlay(context: Context, episodeId: String) {
        if (episodeId.isBlank() || cachedPlay(episodeId) != null) return
        try {
            withTimeout(12_000) { resolvePlayInternal(context, episodeId, true) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // 预取失败不影响当前播放，切集时会按正常流程重新解析
        }
    }

    private suspend fun resolvePlayInternal(
        context: Context,
        episodeId: String,
        allowReset: Boolean
    ): ResolvedPlay {
        cachedPlay(episodeId)?.let { return it }
        return resolveLock.withLock {
            cachedPlay(episodeId)?.let { return@withLock it }
            resolvePlayLocked(context, episodeId, allowReset)
        }
    }

    private suspend fun resolvePlayLocked(
        context: Context,
        episodeId: String,
        allowReset: Boolean
    ): ResolvedPlay {
        cachedPlay(episodeId)?.let { return it }
        val sdk = client(context)
        var result: PlaybackResult? = null
        var failure: OpenhongguoException? = null
        try {
            result = sdk.resolvePlayback(episodeId)
        } catch (e: OpenhongguoException) {
            failure = e
            if (allowReset && (e.code == ErrorCode.ANONYMOUS_LIMITED || e.code == ErrorCode.DEVICE_REJECTED)) {
                // 匿名设备播放额度用尽：换一台匿名设备再试一次
                try {
                    sdk.resetDevice()
                } catch (_: Throwable) {
                }
                try {
                    result = sdk.resolvePlayback(episodeId)
                } catch (e2: OpenhongguoException) {
                    failure = e2
                }
            }
        }
        val resolved = result ?: throw IllegalStateException(friendlyMessage(failure))
        if (resolved.playback.streams.isEmpty() && allowReset) {
            try {
                sdk.resetDevice()
            } catch (_: Throwable) {
            }
            return resolvePlayLocked(context, episodeId, false)
        }
        val playback = resolved.playback
        val httpStreams = playback.streams.filter { it.url.startsWith("http") }
        val mp4Streams = httpStreams.filter { !it.hls && !it.dash && !isUnsupportedCodec(it.codec) }
        val stream = (if (mp4Streams.isNotEmpty()) mp4Streams else httpStreams)
            .maxByOrNull { streamScore(it) }
            ?: throw IllegalStateException("红果没有返回可播放的视频地址，请稍后重试")
        val encrypted = playback.protected || stream.protected || stream.encryption.isNotEmpty()
        var keyHex: String? = null
        if (encrypted) {
            val key = resolved.contentKey?.key?.trim().orEmpty()
            if (key.length != 32) {
                val reason = resolved.contentKeyError?.let { friendlyMessage(it) }
                throw IllegalStateException(reason ?: "视频已加密，但未能获取解密密钥，请稍后重试")
            }
            keyHex = key
        }
        val play = ResolvedPlay(
            url = stream.url,
            backupUrl = stream.backupUrl,
            keyHex = keyHex,
            quality = stream.definition
        )
        cachePlay(episodeId, play)
        return play
    }

    private fun isUnsupportedCodec(codec: String): Boolean {
        val lower = codec.lowercase(Locale.ROOT)
        // bytevc1 是红果的 HEVC/H.265，ExoPlayer 可以解；bytevc2 为其自研编码，无法解码
        return lower.contains("bytevc2") || lower.contains("bvc2")
    }

    private fun streamScore(stream: Stream): Int {
        val codec = stream.codec.lowercase(Locale.ROOT)
        val codecScore = when {
            codec.contains("264") || codec.contains("avc") -> 4_000_000
            codec.contains("265") || codec.contains("hevc") || codec.contains("hev1") || codec.contains("bytevc1") -> 1_000_000
            codec.isEmpty() -> 0
            else -> -100_000
        }
        val height = if (stream.height in 1..2160) stream.height else parseHeight(stream.definition)
        val capScore = if (height > 1080) -500_000 else 0
        return capScore + codecScore + height
    }

    private fun parseHeight(definition: String): Int {
        val matcher = Regex("(\\d{3,4})[pP]").find(definition) ?: return 0
        return matcher.groupValues[1].toIntOrNull() ?: 0
    }

    private fun friendlyMessage(error: OpenhongguoException?): String {
        if (error == null) return "红果接口请求失败，请稍后重试"
        return when (error.code) {
            ErrorCode.ANONYMOUS_LIMITED -> "红果限制了匿名播放次数，请稍后重试"
            ErrorCode.DEVICE_REJECTED -> "红果设备校验失败，请稍后重试"
            ErrorCode.RATE_LIMITED -> "红果接口请求过于频繁，请稍后重试"
            ErrorCode.CHALLENGE_REQUIRED -> "红果接口要求人机验证，暂时无法播放"
            ErrorCode.AUTHENTICATION_REQUIRED -> "该内容需要登录红果账号后观看"
            ErrorCode.CONTENT_UNAVAILABLE -> "该短剧或剧集已下架，暂时无法播放"
            ErrorCode.SIGNATURE_REJECTED -> "红果接口校验失败，请稍后重试"
            ErrorCode.PARAM_INVALID -> "红果接口参数异常，请稍后重试"
            ErrorCode.TRANSPORT -> "网络异常，请检查网络后重试"
            ErrorCode.SIGNER_UNAVAILABLE -> "红果签名服务不可用"
            ErrorCode.PROFILE_NOT_FOUND -> "红果匿名设备信息缺失，请重试"
            else -> error.message?.takeIf { it.isNotBlank() } ?: "红果接口请求失败，请稍后重试"
        }
    }
}
