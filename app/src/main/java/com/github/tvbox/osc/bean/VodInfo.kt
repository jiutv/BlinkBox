package com.github.tvbox.osc.bean

import com.github.tvbox.osc.util.RegexUtils
import java.io.Serializable
import java.util.Collections

/**
 * @author pj567
 * @date :2020/12/22
 * @description:
 */
class VodInfo : Serializable {
    @JvmField
    var last: String? = null // 时间

    @JvmField
    var id: String? = null // 内容id

    @JvmField
    var tid: Int = 0 // 父级id

    @JvmField
    var name: String? = null // 影片名称

    @JvmField
    var type: String? = null // 类型名称

    @JvmField
    var dt: String? = null // 视频分类zuidam3u8,zuidall

    @JvmField
    var pic: String? = null // 图片

    @JvmField
    var lang: String? = null // 语言

    @JvmField
    var area: String? = null // 地区

    @JvmField
    var year: Int = 0 // 年份

    @JvmField
    var state: String? = null

    @JvmField
    var note: String? = null // 描述集数或者影片信息

    @JvmField
    var actor: String? = null // 演员

    @JvmField
    var director: String? = null // 导演

    @JvmField
    var seriesFlags: ArrayList<VodSeriesFlag>? = null

    @JvmField
    var seriesMap: LinkedHashMap<String, MutableList<VodSeries>>? = null

    @JvmField
    var des: String? = null

    @JvmField
    var playFlag: String = ""

    @JvmField
    var playIndex: Int = 0

    @JvmField
    var playNote: String = ""

    @JvmField
    var sourceKey: String = ""

    @JvmField
    var playerCfg: String = ""

    @JvmField
    var reverseSort: Boolean = false

    fun setVideo(video: Movie.Video) {
        last = video.last
        id = video.id
        tid = video.tid
        name = video.name
        type = video.type
        pic = video.pic
        lang = video.lang
        area = video.area
        year = video.year
        state = video.state
        note = video.note
        actor = video.actor
        director = video.director
        des = video.des
        val infoList = video.urlBean?.infoList
        if (!infoList.isNullOrEmpty()) {
            val tempSeriesMap = LinkedHashMap<String, MutableList<VodSeries>>()
            seriesFlags = ArrayList()
            for (urlInfo in infoList) {
                val beanList = urlInfo.beanList
                if (!beanList.isNullOrEmpty()) {
                    val seriesList = ArrayList<VodSeries>()
                    for (infoBean in beanList) {
                        seriesList.add(VodSeries(infoBean.name, infoBean.url))
                    }
                    tempSeriesMap[urlInfo.flag ?: ""] = seriesList
                    seriesFlags?.add(VodSeriesFlag(urlInfo.flag ?: ""))
                }
            }

            seriesMap = LinkedHashMap()
            val flags = seriesFlags
            if (flags != null) {
                for (flag in flags) {
                    val list = tempSeriesMap[flag.name] ?: continue
                    if (flags.size <= 5 && isReverse(list)) {
                        Collections.reverse(list)
                    }
                    seriesMap?.put(flag.name, list)
                }
            }
        }
    }

    private fun extractNumber(name: String?): Int {
        val matcher = RegexUtils.getPattern("\\d+").matcher(name ?: "")
        if (matcher.find()) {
            return Integer.parseInt(matcher.group())
        }
        return 0
    }

    private fun isReverse(list: List<VodSeries>): Boolean {
        var ascCount = 0
        var descCount = 0
        // 比较最多前 6 个相邻元素对
        val limit = Math.min(list.size - 1, 6)
        var i = 0
        while (i < limit) {
            val current = extractNumber(list[i].name)
            val next = extractNumber(list[i + 1].name)
            if (current < next) {
                ascCount++
                if (ascCount == 2) return false
            } else if (current > next) {
                descCount++
                if (descCount == 2) return true
            }
            i++
        }
        return false
    }

    fun reverse() {
        val flags = seriesMap?.keys ?: return
        for (flag in flags) {
            val list = seriesMap?.get(flag) ?: continue
            Collections.reverse(list)
        }
    }

    class VodSeriesFlag(name: String = "") : Serializable {
        @JvmField
        var name: String = name

        @JvmField
        var selected: Boolean = false
    }

    class VodSeries(name: String? = null, url: String? = null) : Serializable {
        @JvmField
        var name: String? = name

        @JvmField
        var url: String = url ?: ""

        @JvmField
        var selected: Boolean = false
    }
}
