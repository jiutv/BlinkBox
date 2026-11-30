package com.blinkbox.tv.data

import com.blinkbox.tv.model.Category
import com.blinkbox.tv.model.Episode
import com.blinkbox.tv.model.FeedSection
import com.blinkbox.tv.model.HomeFeed
import com.blinkbox.tv.model.MediaDetail
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.model.SiteConfig

/**
 * 内置演示数据：没有配置接口时也能完整体验首页、分类、搜索、详情与播放。
 */
object DemoData {

    private val samples = listOf(
        Sample("星际漂流", "电影", "4K HDR", "2025", "美国", 9.1),
        Sample("霓虹之城", "电影", "杜比视界", "2024", "日本", 8.7),
        Sample("深海回声", "电影", "蓝光原盘", "2023", "英国", 8.5),
        Sample("沙丘之外", "电影", "IMAX", "2025", "美国", 8.9),
        Sample("午夜列车", "电影", "修复版", "2022", "法国", 8.2),
        Sample("雪山来信", "电影", "HD", "2021", "中国", 7.9),
        Sample("量子回声", "剧集", "更新至 12 集", "2025", "美国", 9.3),
        Sample("长夜将至", "剧集", "全 24 集", "2024", "英国", 8.8),
        Sample("雾都档案", "剧集", "更新至 08 集", "2025", "中国", 8.4),
        Sample("南方旅店", "剧集", "全 16 集", "2023", "日本", 8.1),
        Sample("代码人生", "剧集", "全 10 集", "2024", "美国", 7.8),
        Sample("潮汐之间", "剧集", "更新至 06 集", "2025", "韩国", 8.6),
        Sample("荒野厨房", "综艺", "更新至 09 期", "2025", "中国", 8.0),
        Sample("声音的旅行", "综艺", "全 12 期", "2024", "中国", 8.3),
        Sample("极限挑战夜", "综艺", "更新至 05 期", "2025", "韩国", 7.6),
        Sample("漫游博物馆", "综艺", "全 08 期", "2023", "英国", 8.9),
        Sample("风与少年", "动漫", "更新至 15 话", "2025", "日本", 9.0),
        Sample("机械之心", "动漫", "全 12 话", "2024", "日本", 8.5),
        Sample("云端牧场", "动漫", "更新至 22 话", "2025", "中国", 8.2),
        Sample("银河邮差", "动漫", "全 26 话", "2022", "日本", 9.4),
    )

    private val videos = listOf(
        "https://storage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
        "https://storage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4",
        "https://storage.googleapis.com/gtv-videos-bucket/sample/ForBiggerBlazes.mp4",
        "https://storage.googleapis.com/gtv-videos-bucket/sample/ForBiggerEscapes.mp4",
        "https://storage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
        "https://storage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
    )

    private data class Sample(
        val name: String,
        val typeName: String,
        val remarks: String,
        val year: String,
        val area: String,
        val score: Double,
    )

    private val categories = listOf("电影", "剧集", "综艺", "动漫")

    private fun item(sample: Sample, index: Int, siteKey: String, siteName: String) = MediaItem(
        id = "demo-${index + 1}",
        name = sample.name,
        siteKey = siteKey,
        siteName = siteName,
        poster = null,
        remarks = sample.remarks,
        year = sample.year,
        area = sample.area,
        typeName = sample.typeName,
        score = sample.score.toString(),
        artSeed = index % 97,
    )

    fun home(
        siteKey: String = SiteConfig.DEMO_KEY,
        siteName: String = SiteConfig.DEMO_NAME,
    ): HomeFeed {
        val items = samples.mapIndexed { index, sample -> item(sample, index, siteKey, siteName) }
        val sections = categories.map { type ->
            FeedSection(type, items.filter { it.typeName == type })
        }
        return HomeFeed(
            siteKey = siteKey,
            siteName = siteName,
            categories = categories.map { Category(it, it) },
            sections = sections,
            banner = items.first(),
        )
    }

    fun category(typeId: String, page: Int): List<MediaItem> {
        val all = samples.mapIndexed { index, sample -> item(sample, index, SiteConfig.DEMO_KEY, SiteConfig.DEMO_NAME) }
        val filtered = all.filter { it.typeName == typeId }.ifEmpty { all }
        val start = ((page - 1) * 6).coerceIn(0, filtered.size)
        val end = (start + 6).coerceAtMost(filtered.size)
        if (start >= filtered.size) return emptyList()
        return filtered.subList(start, end)
    }

    fun search(keyword: String): List<MediaItem> {
        val all = samples.mapIndexed { index, sample -> item(sample, index, SiteConfig.DEMO_KEY, SiteConfig.DEMO_NAME) }
        if (keyword.isBlank()) return all
        return all.filter { it.name.contains(keyword, true) }
    }

    fun live(): List<com.blinkbox.tv.model.LiveGroup> = listOf(
        com.blinkbox.tv.model.LiveGroup(
            "演示频道",
            listOf(
                com.blinkbox.tv.model.LiveChannel("光影电影", "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8", group = "演示频道", artSeed = 12),
                com.blinkbox.tv.model.LiveChannel("自然纪录", "https://test-streams.mux.dev/tos_ismc/main.m3u8", group = "演示频道", artSeed = 37),
                com.blinkbox.tv.model.LiveChannel("蓝调音乐", "https://demo.unified-streaming.com/k8s/features/stable/video/tears-of-steel/tears-of-steel.ism/.m3u8", group = "演示频道", artSeed = 58),
                com.blinkbox.tv.model.LiveChannel("极客时间", "https://cph-p2p-msl.akamaized.net/hls/live/2000341/test/master.m3u8", group = "演示频道", artSeed = 83),
            ),
        ),
    )

    fun detail(id: String): MediaDetail {        val index = id.removePrefix("demo-").toIntOrNull()?.minus(1)?.coerceIn(0, samples.lastIndex) ?: 0
        val sample = samples[index]
        val base = item(sample, index, SiteConfig.DEMO_KEY, SiteConfig.DEMO_NAME)
        val groups = listOf("高清线路", "备用线路")
        val episodes = buildList {
            val count = if (sample.typeName == "电影") 1 else 12
            for (group in groups) {
                for (i in 1..count) {
                    val url = videos[(index + i) % videos.size]
                    add(Episode(if (count == 1) "正片" else "第${i}集", url, group))
                }
            }
        }
        return MediaDetail(
            item = base,
            content = "《${sample.name}》是一部 ${sample.year} 年出品的${sample.typeName}，" +
                "在本地演示源中提供 ${episodes.size} 个可播放条目。配置真实接口后会自动切换到线上数据。",
            director = "Blink Studio",
            actors = "演示演员 A / 演示演员 B / 演示演员 C",
            playGroups = groups,
            episodes = episodes,
        )
    }
}
