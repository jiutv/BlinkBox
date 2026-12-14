package com.github.tvbox.osc.bean

import com.github.tvbox.osc.util.RegexUtils
import java.io.Serializable
import java.util.ArrayList
import java.util.Collections
import java.util.LinkedHashMap
import java.util.List

class VodInfo : Serializable {
    @JvmField var last: String? = null
    @JvmField var id: String? = null
    @JvmField var tid: Int = 0
    @JvmField var name: String? = null
    @JvmField var type: String? = null
    @JvmField var dt: String? = null
    @JvmField var pic: String? = null
    @JvmField var lang: String? = null
    @JvmField var area: String? = null
    @JvmField var year: Int = 0
    @JvmField var state: String? = null
    @JvmField var note: String? = null
    @JvmField var actor: String? = null
    @JvmField var director: String? = null
    @JvmField var seriesFlags: ArrayList<VodSeriesFlag>? = null
    @JvmField var seriesMap: LinkedHashMap<String, List<VodSeries>>? = null
    @JvmField var des: String? = null
    @JvmField var playFlag: String? = null
    @JvmField var playIndex: Int = 0
    @JvmField var playNote: String = ""
    @JvmField var sourceKey: String? = null
    @JvmField var playerCfg: String = ""
    @JvmField var reverseSort: Boolean = false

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
        val urlBean = video.urlBean ?: return
        val infoList = urlBean.infoList ?: return
        if (infoList.isEmpty()) return
        val tempSeriesMap = LinkedHashMap<String, List<VodSeries>>()
        val flags = ArrayList<VodSeriesFlag>()
        for (urlInfo in infoList) {
            val beanList = urlInfo.beanList
            if (beanList.isNullOrEmpty()) continue
            val seriesList = ArrayList<VodSeries>()
            for (infoBean in beanList) {
                seriesList.add(VodSeries(infoBean.name, infoBean.url))
            }
            tempSeriesMap[urlInfo.flag] = seriesList
            flags.add(VodSeriesFlag(urlInfo.flag))
        }
        seriesFlags = flags
        val finalMap = LinkedHashMap<String, List<VodSeries>>()
        for (flag in flags) {
            val list = tempSeriesMap[flag.name] ?: continue
            if (flags.size <= 5 && isReverse(list)) Collections.reverse(list)
            finalMap[flag.name] = list
        }
        seriesMap = finalMap
    }

    private fun extractNumber(name: String): Int {
        val matcher = RegexUtils.getPattern("\\d+").matcher(name)
        return if (matcher.find()) matcher.group().toInt() else 0
    }

    private fun isReverse(list: List<VodSeries>): Boolean {
        var ascCount = 0; var descCount = 0
        val limit = kotlin.math.min(list.size - 1, 6)
        for (i in 0 until limit) {
            val current = extractNumber(list[i].name)
            val next = extractNumber(list[i + 1].name)
            when {
                current < next -> { ascCount++; if (ascCount == 2) return false }
                current > next -> { descCount++; if (descCount == 2) return true }
            }
        }
        return false
    }

    fun reverse() {
        val map = seriesMap ?: return
        for (flag in map.keys) {
            Collections.reverse(map[flag])
        }
    }

    class VodSeriesFlag : Serializable {
        @JvmField var name: String? = null
        @JvmField var selected: Boolean = false

        constructor()
        constructor(name: String?) { this.name = name }
    }

    class VodSeries : Serializable {
        @JvmField var name: String? = null
        @JvmField var url: String? = null
        @JvmField var selected: Boolean = false

        constructor()
        constructor(name: String?, url: String?) { this.name = name; this.url = url }
    }
}
