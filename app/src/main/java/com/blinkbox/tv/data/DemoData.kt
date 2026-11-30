package com.blinkbox.tv.data

import com.blinkbox.tv.model.Category
import com.blinkbox.tv.model.Episode
import com.blinkbox.tv.model.FeedSection
import com.blinkbox.tv.model.HomeFeed
import com.blinkbox.tv.model.LiveChannel
import com.blinkbox.tv.model.LiveGroup
import com.blinkbox.tv.model.MediaDetail
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.model.SiteConfig
import com.blinkbox.tv.model.TvBoxConfig

/**
 * 内置演示源：无配置、无网络时也能完整走通首页 / 分类 / 详情 / 播放。
 */
object DemoData {

    val site = SiteConfig(
        key = SiteConfig.DEMO_KEY,
        name = SiteConfig.DEMO_NAME,
        type = 0,
        api = "demo://blink",
        searchable = true,
        filter = true,
        note = "内置演示源",
    )

    private val categories = listOf(
        Category("movie", "电影"),
        Category("series", "剧集"),
        Category("anime", "动漫"),
        Category("variety", "综艺"),
    )

    private val streams = listOf(
        "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
        "https://storage.googleapis.com/shaka-demo-assets/angel-one-hls/index.m3u8",
        "https://demo.unified-streaming.com/k8s/features/stable/video/tears-of-steel/tears-of-steel.ism/.m3u8",
    )

    val items: List<MediaItem> = listOf(
        MediaItem(
            id = "demo-1", name = "星际漫游", siteKey = site.key, siteName = site.name,
            remarks = "全 12 集", year = "2026", area = "中国", typeName = "电影",
            score = "9.2", artSeed = 13,
        ),
        MediaItem(
            id = "demo-2", name = "深海回声", siteKey = site.key, siteName = site.name,
            remarks = "HD 1080P", year = "2025", area = "美国", typeName = "电影",
            score = "8.7", artSeed = 41,
        ),
        MediaItem(
            id = "demo-3", name = "霓虹之城", siteKey = site.key, siteName = site.name,
            remarks = "更新至 08 集", year = "2026", area = "日本", typeName = "剧集",
            score = "9.0", artSeed = 66,
        ),
        MediaItem(
            id = "demo-4", name = "云端之上", siteKey = site.key, siteName = site.name,
            remarks = "全 24 集", year = "2024", area = "中国", typeName = "剧集",
            score = "8.4", artSeed = 22,
        ),
        MediaItem(
            id = "demo-5", name = "时间折叠", siteKey = site.key, siteName = site.name,
            remarks = "蓝光原盘", year = "2026", area = "英国", typeName = "电影",
            score = "9.4", artSeed = 79,
        ),
        MediaItem(
            id = "demo-6", name = "极光计划", siteKey = site.key, siteName = site.name,
            remarks = "全 16 集", year = "2025", area = "中国", typeName = "动漫",
            score = "8.9", artSeed = 7,
        ),
        MediaItem(
            id = "demo-7", name = "暗夜信号", siteKey = site.key, siteName = site.name,
            remarks = "更新至 04 集", year = "2026", area = "韩国", typeName = "剧集",
            score = "8.6", artSeed = 58,
        ),
        MediaItem(
            id = "demo-8", name = "夏日列车", siteKey = site.key, siteName = site.name,
            remarks = "口碑佳作", year = "2023", area = "中国", typeName = "电影",
            score = "9.1", artSeed = 34,
        ),
        MediaItem(
            id = "demo-9", name = "火星档案", siteKey = site.key, siteName = site.name,
            remarks = "全 10 集", year = "2025", area = "美国", typeName = "动漫",
            score = "8.8", artSeed = 90,
        ),
        MediaItem(
            id = "demo-10", name = "量子迷航", siteKey = site.key, siteName = site.name,
            remarks = "4K HDR", year = "2026", area = "法国", typeName = "电影",
            score = "9.3", artSeed = 46,
        ),
        MediaItem(
            id = "demo-11", name = "玻璃海岸", siteKey = site.key, siteName = site.name,
            remarks = "全 30 集", year = "2024", area = "中国", typeName = "综艺",
            score = "8.2", artSeed = 18,
        ),
        MediaItem(
            id = "demo-12", name = "午夜电台", siteKey = site.key, siteName = site.name,
            remarks = "全 6 集", year = "2025", area = "日本", typeName = "综艺",
            score = "8.5", artSeed = 71,
        ),
    )

    fun config(): TvBoxConfig = TvBoxConfig(
        sites = listOf(site),
        lives = liveGroups(),
        sourceUrl = null,
    )

    fun homeFeed(site: SiteConfig): HomeFeed = HomeFeed(
        siteKey = site.key,
        siteName = site.name,
        categories = categories,
        sections = listOf(
            FeedSection("正在热播", items.take(6)),
            FeedSection("科幻宇宙", items.filter { it.typeName == "电影" }),
            FeedSection("高分推荐", items.sortedByDescending { it.score ?: "" }.take(6)),
            FeedSection("剧集连播", items.filter { it.typeName == "剧集" }),
        ),
        banner = items.firstOrNull(),
    )

    fun category(typeId: String): List<MediaItem> {
        val name = categories.firstOrNull { it.id == typeId }?.name
        return if (name == null) items else items.filter { it.typeName == name }
    }

    fun detail(id: String): MediaDetail? {
        val item = items.firstOrNull { it.id == id } ?: return null
        val main = (1..3).map { index ->
            Episode(
                name = "第${index}集",
                url = streams[(item.artSeed + index) % streams.size],
                group = "演示线路",
            )
        }
        val backup = (1..2).map { index ->
            Episode(
                name = "片段 ${index}",
                url = streams[(item.artSeed + index + 1) % streams.size],
                group = "备用线路",
            )
        }
        return MediaDetail(
            item = item,
            content = "${item.name} 是 BlinkBox 内置的演示影片，用于验证首页、详情、选集与播放整条链路。" +
                "当前播放地址来自公开 HLS 测试流，可在设置中填写自己的 TVBox 配置源替换为真实内容。",
            director = "BlinkBox Studio",
            actors = "演示演员 A / 演示演员 B / 演示演员 C",
            playGroups = listOf("演示线路", "备用线路"),
            episodes = main + backup,
        )
    }

    fun search(site: SiteConfig, keyword: String): List<MediaItem> {
        val query = keyword.trim()
        if (query.isEmpty()) return emptyList()
        return items.filter { it.name.contains(query, ignoreCase = true) || it.typeName?.contains(query) == true }
    }

    fun liveGroups(): List<LiveGroup> = listOf(
        LiveGroup(
            name = "演示频道",
            channels = listOf(
                LiveChannel("天使一号", streams[0], group = "演示频道", artSeed = 5),
                LiveChannel("天使二号", streams[1], group = "演示频道", artSeed = 26),
                LiveChannel("钢铁之泪", streams[2], group = "演示频道", artSeed = 48),
            ),
        )
    )
}
