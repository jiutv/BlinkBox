package com.blinkbox.tv.model

import kotlinx.serialization.Serializable

/** 标准 TVBox 配置中的站点定义，兼容 type 0/1 的 Web API 站点。 */
data class SiteConfig(
    val key: String,
    val name: String,
    val type: Int = 0,
    val api: String = "",
    val searchable: Boolean = true,
    val quickSearch: Boolean = false,
    val filter: Boolean = false,
    val ext: String? = null,
    val jar: String? = null,
    val logo: String? = null,
    val note: String? = null,
    val playerType: Int = 0,
    val categories: List<String> = emptyList(),
    val headers: Map<String, String> = emptyMap(),
    val style: String? = null,
    val hide: Boolean = false,
    val timeout: Int = 0,
    val changeable: Boolean = true,
    val danmaku: Boolean = true,
) {
    val isWebApi: Boolean get() = type == 0 || type == 1 || type == 4

    val isSpider: Boolean get() = type == 3

    /** type 3 且 api 指向 .js 脚本的 JS 源（无需 JAR）。 */
    val isJsSource: Boolean
        get() {
            if (!isSpider) return false
            val normalized = api.trim().lowercase()
            return normalized.endsWith(".js") ||
                normalized.contains(".js?") ||
                normalized.contains(".js;")
        }
}

/** 配置仓库（`urls` 聚合）中的一条线路。 */
data class ConfigLine(
    val name: String,
    val url: String,
)

/** 源列表导入/导出文件格式。 */
@Serializable
data class SourceBundle(
    val version: Int = 1,
    val sources: List<ConfigSource> = emptyList(),
)

data class ParseConfig(
    val name: String,
    val type: Int = 0,
    val url: String = "",
    val ext: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val flags: List<String> = emptyList(),
)

/** 配置级代理规则：按目标域名匹配，走 HTTP / SOCKS 代理。 */
data class ProxyRule(
    val name: String = "",
    val hosts: List<String> = emptyList(),
    val urls: List<String> = emptyList(),
)

data class TvBoxConfig(
    val spider: String? = null,
    val wallpaper: String? = null,
    val logo: String? = null,
    val notice: String? = null,
    val sites: List<SiteConfig> = emptyList(),
    val lives: List<LiveGroup> = emptyList(),
    val parses: List<ParseConfig> = emptyList(),
    val flags: List<String> = emptyList(),
    val hosts: List<String> = emptyList(),
    val ads: List<String> = emptyList(),
    val rules: List<String> = emptyList(),
    val doh: List<String> = emptyList(),
    val proxy: List<ProxyRule> = emptyList(),
    val headers: Map<String, String> = emptyMap(),
    val depotLines: List<ConfigLine> = emptyList(),
    val activeLineUrl: String? = null,
    val warnings: List<String> = emptyList(),
    val sourceUrl: String? = null,
) {
    val remoteSites: List<SiteConfig> get() = sites.filter { it.isWebApi && it.api.isNotBlank() }
    val spiderSites: List<SiteConfig> get() = sites.filter { it.isSpider && it.api.isNotBlank() }
    val unsupportedSiteCount: Int get() = sites.count { !it.isWebApi && !it.isSpider }

    /** 所有可用站点：type 0/1 Web API + type 3 Spider JAR。Spider 永远开启，无需开关。 */
    fun playableSites(): List<SiteConfig> {
        val usable = sites.filter { site ->
            !site.hide && site.api.isNotBlank() && (site.isWebApi || site.isSpider)
        }
        return usable.map { site ->
            if (site.isSpider && !site.isJsSource && site.jar.isNullOrBlank()) site.copy(jar = spider) else site
        }
    }
}

data class Category(
    val id: String,
    val name: String,
    val filters: List<FilterGroup> = emptyList(),
)

data class FilterGroup(
    val key: String,
    val name: String,
    val values: List<FilterValue>,
)

data class FilterValue(
    val name: String,
    val value: String,
)

data class CategoryPage(
    val items: List<MediaItem>,
    val filters: List<FilterGroup> = emptyList(),
    /** 接口返回的总页数，0 表示接口未提供 */
    val pageCount: Int = 0,
    /** 接口返回的总条数，0 表示接口未提供 */
    val total: Int = 0,
)

data class MediaItem(
    val id: String,
    val name: String,
    val siteKey: String,
    val siteName: String,
    val poster: String? = null,
    val remarks: String? = null,
    val year: String? = null,
    val area: String? = null,
    val typeName: String? = null,
    val score: String? = null,
    val artSeed: Int = 0,
)

data class Episode(
    val name: String,
    val url: String,
    val group: String,
    /** 该线路专属请求头（直播回看等派生地址需要沿用频道的 UA / Referer）。 */
    val headers: Map<String, String> = emptyMap(),
)

data class MediaDetail(
    val item: MediaItem,
    val content: String? = null,
    val director: String? = null,
    val actors: String? = null,
    val playGroups: List<String> = emptyList(),
    val episodes: List<Episode> = emptyList(),
)

data class FeedSection(
    val title: String,
    val items: List<MediaItem>,
)

data class HomeFeed(
    val siteKey: String,
    val siteName: String,
    val categories: List<Category> = emptyList(),
    val sections: List<FeedSection> = emptyList(),
    val banner: MediaItem? = null,
) {
    val isEmpty: Boolean get() = sections.all { it.items.isEmpty() } && banner == null
}

data class LiveChannel(
    val name: String,
    val url: String,
    val logo: String? = null,
    val group: String = "",
    val artSeed: Int = 0,
    val tvgId: String? = null,
    val tvgName: String? = null,
    val catchup: String? = null,
    /** 多线路地址（url 为第一条）。 */
    val urls: List<String> = emptyList(),
    val ua: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val playerType: Int? = null,
)

data class LiveGroup(
    val name: String,
    val channels: List<LiveChannel> = emptyList(),
    val epg: String? = null,
    val sourceUrl: String? = null,
    val ua: String? = null,
    val headers: Map<String, String> = emptyMap(),
    /** 直播 spider（JS/JAR）来源；非空时通过 :spider 进程调用 liveContent。 */
    val spiderApi: String? = null,
    val spiderExt: String? = null,
    val spiderJar: String? = null,
    /** 分组级回看配置：频道未单独配置时作为缺省。 */
    val catchup: String? = null,
)

data class EpgProgram(
    val channelId: String,
    val title: String,
    val startMs: Long,
    val endMs: Long,
) {
    fun isLive(now: Long): Boolean = now >= startMs && now < endMs

    fun progress(now: Long): Float {
        val total = (endMs - startMs).coerceAtLeast(1L)
        return ((now - startMs).toFloat() / total).coerceIn(0f, 1f)
    }
}

data class LiveBundle(
    val groups: List<LiveGroup> = emptyList(),
    val programs: Map<String, List<EpgProgram>> = emptyMap(),
)

@Serializable
data class Favorite(
    val siteKey: String,
    val id: String,
    val name: String,
    val siteName: String,
    val poster: String? = null,
    val remarks: String? = null,
    val artSeed: Int = 0,
    val addedAt: Long = 0L,
) {
    fun toMediaItem(): MediaItem = MediaItem(
        id = id,
        name = name,
        siteKey = siteKey,
        siteName = siteName,
        poster = poster,
        remarks = remarks,
        artSeed = artSeed,
    )
}

/** 单集观看进度（AVBox 按集记录，切回某集可继续播放）。 */
@Serializable
data class EpisodeProgress(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val updatedAt: Long = 0L,
) {
    val progress: Float
        get() = if (durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

    val finished: Boolean
        get() = durationMs > 0L && positionMs >= durationMs * 0.95
}

@Serializable
data class HistoryEntry(
    val siteKey: String,
    val id: String,
    val name: String,
    val siteName: String,
    val poster: String? = null,
    val artSeed: Int = 0,
    val episodeName: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val updatedAt: Long = 0L,
    /** 每集独立进度，key 为集名；旧数据为空 map。 */
    val episodePositions: Map<String, EpisodeProgress> = emptyMap(),
) {
    val progress: Float
        get() = if (durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

    val finished: Boolean
        get() = durationMs > 0L && positionMs >= durationMs * 0.95

    fun toMediaItem(): MediaItem = MediaItem(
        id = id,
        name = name,
        siteKey = siteKey,
        siteName = siteName,
        poster = poster,
        remarks = episodeName,
        artSeed = artSeed,
    )
}

/**
 * 多源配置条目（对齐 AVBox 的 source entry 模型）。
 * 用户可以增删、开关、排序、分类（点播 / 直播）。
 */
@Serializable
data class ConfigSource(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String = "",
    val url: String = "",
    /** "api" = 点播源, "live" = 直播源 */
    val type: String = "api",
    val enabled: Boolean = true,
    val order: Int = 0,
)

@Serializable
data class AppSettings(
    /** 向后兼容：首次升级后会把它迁移到 sources[0] 并清空 */
    val configUrl: String = "",
    val configLine: String = "",
    /** 多源配置列表，取代 configUrl 成为主入口 */
    val sources: List<ConfigSource> = emptyList(),
    val wallpaper: String = "",
    val accentIndex: Int = 0,
    // ── 自定义主题色（Level 2/3） ──
    val useCustomAccent: Boolean = false,
    val customPrimaryHex: String? = null,
    val customSecondaryHex: String? = null,
    val customHarmony: String = "MONO",  // MONO / ANALOGOUS / COMPLEMENT / TRIADIC
    val glassStrength: Float = 0.65f,
    val ambientMotion: Boolean = true,
    val dohEnabled: Boolean = false,
    val filterAds: Boolean = true,
    /** 播放内核：EXO_FFMPEG / EXO_DEFAULT / EXO_HARDWARE / EXO_SOFTWARE */
    val playerKernel: String = "EXO_FFMPEG",
    /** 全局主题：AUTO / LIGHT / DARK */
    val playerTheme: String = "LIGHT",
)
