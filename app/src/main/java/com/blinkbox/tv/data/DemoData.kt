package com.blinkbox.tv.data

import com.blinkbox.tv.model.Category
import com.blinkbox.tv.model.Episode
import com.blinkbox.tv.model.FeedSection
import com.blinkbox.tv.model.HomeFeed
import com.blinkbox.tv.model.LiveChannel
import com.blinkbox.tv.model.LiveGroup
import com.blinkbox.tv.model.MediaDetail
import com.blinkbox.tv.model.MediaItem

/**
 * 内置演示数据：无需配置源也能完整浏览界面与播放器。
 */
object DemoData {

    const val SITE_KEY = "blink_demo"
    const val SITE_NAME = "Blink 演示源"

    private const val STREAM_BBB = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"
    private const val STREAM_SINTEL = "https://bitdash-a.akamaihd.net/content/sintel/hls/playlist.m3u8"
    private const val STREAM_ANGEL = "https://test-streams.mux.dev/pts_shift/master.m3u8"

    val categories = listOf(
        Category("movie", "电影"),
        Category("series", "剧集"),
        Category("variety", "综艺"),
        Category("anime", "动漫"),
        Category("doc", "纪录片"),
        Category("kids", "少儿"),
    )

    private fun item(
        id: String,
        name: String,
        type: String,
        remarks: String,
        year: String,
        area: String,
        score: String,
    ) = MediaItem(
        id = id,
        name = name,
        siteKey = SITE_KEY,
        siteName = SITE_NAME,
        poster = null,
        remarks = remarks,
        year = year,
        area = area,
        typeName = type,
        score = score,
        artSeed = (name.hashCode() and 0x7fffffff) % 97,
    )

    private val movies = listOf(
        item("d01", "星海回声", "电影", "HDR 杜比", "2026", "中国大陆", "9.2"),
        item("d02", "霓虹夜行", "电影", "蓝光原盘", "2025", "日本", "8.7"),
        item("d03", "沙丘之外", "电影", "4K", "2024", "美国", "8.9"),
        item("d04", "雾中列车", "电影", "HD", "2023", "法国", "8.1"),
        item("d05", "第七次日落", "电影", "蓝光", "2026", "英国", "7.9"),
        item("d06", "轨道之城", "电影", "4K HDR", "2025", "韩国", "8.4"),
        item("d07", "光的背面", "电影", "HD", "2022", "意大利", "8.0"),
        item("d08", "静默频率", "电影", "杜比视界", "2026", "美国", "8.6"),
        item("d09", "潮汐信笺", "电影", "HD", "2024", "中国台湾", "8.3"),
        item("d10", "银翼花园", "电影", "4K", "2025", "加拿大", "8.8"),
    )

    private val series = listOf(
        item("s01", "算法之城", "剧集", "更新至12集", "2026", "中国大陆", "8.8"),
        item("s02", "玻璃海岸", "剧集", "全24集", "2025", "韩国", "9.0"),
        item("s03", "午夜电台", "剧集", "更新至08集", "2026", "日本", "8.5"),
        item("s04", "量子迷航", "剧集", "全16集", "2024", "美国", "8.2"),
        item("s05", "山与雾之间", "剧集", "全12集", "2025", "中国大陆", "8.6"),
        item("s06", "赤道以北", "剧集", "更新至20集", "2026", "泰国", "7.8"),
        item("s07", "无声证词", "剧集", "全10集", "2025", "英国", "9.1"),
        item("s08", "写在风里", "剧集", "全32集", "2024", "中国大陆", "8.4"),
    )

    private val variety = listOf(
        item("v01", "漫游星球", "综艺", "更新至05期", "2026", "中国大陆", "8.9"),
        item("v02", "夜谈食堂", "综艺", "全12期", "2025", "中国大陆", "8.5"),
        item("v03", "野生实验室", "综艺", "更新至09期", "2026", "韩国", "8.1"),
        item("v04", "山海舞台", "综艺", "全10期", "2024", "中国大陆", "8.3"),
        item("v05", "环球慢车", "综艺", "更新至03期", "2026", "日本", "7.9"),
        item("v06", "深夜剧场", "综艺", "全08期", "2025", "美国", "8.0"),
    )

    private val anime = listOf(
        item("a01", "星际邮差", "动漫", "更新至09话", "2026", "日本", "9.0"),
        item("a02", "机械花园", "动漫", "全24话", "2025", "日本", "8.7"),
        item("a03", "云端旅人", "动漫", "更新至06话", "2026", "中国大陆", "8.4"),
        item("a04", "幻海拾遗", "动漫", "全12话", "2024", "日本", "8.2"),
        item("a05", "零号观测者", "动漫", "更新至11话", "2026", "日本", "8.8"),
        item("a06", "光年童话", "动漫", "全26话", "2025", "韩国", "8.1"),
    )

    private val docs = listOf(
        item("c01", "深空档案", "纪录片", "4K", "2026", "美国", "9.3"),
        item("c02", "海岸线", "纪录片", "HD", "2024", "英国", "8.9"),
        item("c03", "城市的呼吸", "纪录片", "4K", "2025", "中国大陆", "8.6"),
        item("c04", "极地日志", "纪录片", "HD", "2023", "挪威", "9.0"),
    )

    private val kids = listOf(
        item("k01", "小星球探险队", "少儿", "全40集", "2026", "中国大陆", "8.5"),
        item("k02", "彩虹邮局", "少儿", "全26集", "2025", "日本", "8.3"),
        item("k03", "云朵工程师", "少儿", "更新至18集", "2026", "中国大陆", "8.1"),
    )

    private val all: List<MediaItem> = movies + series + variety + anime + docs + kids

    fun home(): HomeFeed = HomeFeed(
        siteKey = SITE_KEY,
        siteName = SITE_NAME,
        categories = categories,
        sections = listOf(
            FeedSection("本周热播", (movies.take(5) + series.take(5)).sortedByDescending { it.score ?: "" }),
            FeedSection("高分电影", movies.sortedByDescending { it.score ?: "" }.take(8)),
            FeedSection("剧集精选", series),
            FeedSection("动漫新番", anime),
            FeedSection("纪录片 · 少儿", docs + kids),
        ),
        banner = movies.first(),
    )

    fun category(categoryId: String): List<MediaItem> = when (categoryId) {
        "movie" -> movies
        "series" -> series
        "variety" -> variety
        "anime" -> anime
        "doc" -> docs
        "kids" -> kids
        else -> all
    }

    fun search(keyword: String): List<MediaItem> {
        val query = keyword.trim()
        if (query.isEmpty()) return emptyList()
        return all.filter {
            it.name.contains(query, ignoreCase = true) ||
                (it.typeName?.contains(query, ignoreCase = true) == true) ||
                (it.area?.contains(query, ignoreCase = true) == true)
        }
    }

    fun detail(item: MediaItem): MediaDetail {
        val epCount = when {
            item.typeName == "电影" -> 1
            item.typeName == "剧集" -> 12
            item.typeName == "动漫" -> 9
            item.typeName == "综艺" -> 6
            else -> 4
        }
        val lineOne = (1..epCount).map { index ->
            Episode(
                name = if (item.typeName == "电影") "正片" else "第${index}集",
                url = listOf(STREAM_BBB, STREAM_SINTEL, STREAM_ANGEL)[index % 3],
                group = "高清线路",
            )
        }
        val lineTwo = lineOne.mapIndexed { index, episode ->
            episode.copy(url = listOf(STREAM_SINTEL, STREAM_ANGEL, STREAM_BBB)[index % 3], group = "备用线路")
        }
        return MediaDetail(
            item = item,
            content = "《${item.name}》是一部 ${item.year ?: ""} 年${item.area ?: ""}的${item.typeName ?: "影视"}作品，" +
                "当前为 BlinkBox 内置演示片源，可在设置中填入 TVBox 配置地址接入真实接口。",
            director = "Blink 影像工作室",
            actors = "演示演员 A / 演示演员 B / 演示演员 C",
            playGroups = listOf("高清线路", "备用线路"),
            episodes = lineOne + lineTwo,
        )
    }

    fun liveGroups(): List<LiveGroup> = listOf(
        LiveGroup(
            name = "演示频道",
            channels = listOf(
                LiveChannel("Blink 测试台", STREAM_BBB, null, "演示频道", 3),
                LiveChannel("Sintel 影院", STREAM_SINTEL, null, "演示频道", 12),
                LiveChannel("Angel 直播", STREAM_ANGEL, null, "演示频道", 21),
            ),
        ),
        LiveGroup(
            name = "深夜频道",
            channels = listOf(
                LiveChannel("午夜影像厅", STREAM_SINTEL, null, "深夜频道", 35),
                LiveChannel("片尾字幕室", STREAM_BBB, null, "深夜频道", 47),
            ),
        ),
    )
}
