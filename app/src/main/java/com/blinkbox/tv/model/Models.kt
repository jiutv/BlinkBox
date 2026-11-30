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
) {
    val isDemo: Boolean get() = key == DEMO_KEY

    val isWebApi: Boolean get() = type == 0 || type == 1

    companion object {
        const val DEMO_KEY = "blink_demo"
        const val DEMO_NAME = "Blink 演示源"
    }
}

data class ParseConfig(
    val name: String,
    val type: Int = 1,
    val url: String = "",
    val ext: String? = null,
)

data class TvBoxConfig(
    val spider: String? = null,
    val wallpaper: String? = null,
    val sites: List<SiteConfig> = emptyList(),
    val lives: List<LiveGroup> = emptyList(),
    val parses: List<ParseConfig> = emptyList(),
    val flags: List<String> = emptyList(),
    val sourceUrl: String? = null,
) {
    val remoteSites: List<SiteConfig> get() = sites.filter { it.isWebApi && it.api.isNotBlank() }
    val unsupportedSiteCount: Int get() = sites.count { !it.isWebApi }
}

data class Category(
    val id: String,
    val name: String,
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
)

data class LiveGroup(
    val name: String,
    val channels: List<LiveChannel> = emptyList(),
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
) {
    val progress: Float
        get() = if (durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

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

data class AppSettings(
    val configUrl: String = "",
    val wallpaper: String = "",
    val accentIndex: Int = 0,
    val glassStrength: Float = 0.65f,
    val ambientMotion: Boolean = true,
    val demoEnabled: Boolean = true,
)
