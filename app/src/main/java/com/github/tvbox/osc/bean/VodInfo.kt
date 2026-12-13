package com.github.tvbox.osc.bean;

import com.github.tvbox.osc.util.RegexUtils
import java.io.Serializable
import java.util.ArrayList
import java.util.Collections
import java.util.LinkedHashMap

/**
 * @author pj567
 * @date :2020/12/22
 * @description:
 */
class VodInfo : Serializable {
    @JvmField
    var last: String? = null //时间

    //内容id
    @JvmField
    var id: String? = null

    //父级id
    @JvmField
    var tid = 0

    //影片名称 <![CDATA[老爸当家]]>
    @JvmField
    var name: String? = null

    //类型名称
    @JvmField
    var type: String? = null

    //视频分类zuidam3u8,zuidall
    @JvmField
    var dt: String? = null

    //图片
    @JvmField
    var pic: String? = null

    //语言
    @JvmField
    var lang: String? = null

    //地区
    @JvmField
    var area: String? = null

    //年份
    @JvmField
    var year = 0

    @JvmField
    var state: String? = null

    //描述集数或者影片信息<![CDATA[共40集]]>
    @JvmField
    var note: String? = null

    //演员<![CDATA[张国立,蒋欣,高鑫,曹艳艳,王维维,韩丹彤,孟秀,王新]]>
    @JvmField
    var actor: String? = null

    //导演<![CDATA[陈国星]]>
    @JvmField
    var director: String? = null

    @JvmField
    var seriesFlags: ArrayList<VodSeriesFlag>? = null

    @JvmField
    var seriesMap: LinkedHashMap<String, MutableList<VodSeries>>? = null

    @JvmField
    var des: String? = null // <![CDATA[权来]

    @JvmField
    var playFlag: String? = null

    @JvmField
    var playIndex = 0

    @JvmField
    var playNote: String = ""

    @JvmField
    var sourceKey: String? = null

    @JvmField
    var playerCfg: String = ""

    @JvmField
    var reverseSort = false

    fun setVideo(video: Movie.Video) {
        last = video.last
        id = video.id
        tid = video.tid
        name = video.name
        type = video.type
        // dt = video.dt;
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
        if (infoList != null && infoList.size > 0) {
            val tempSeriesMap = LinkedHashMap<String, MutableList<VodSeries>>()
            val flags = ArrayList<VodSeriesFlag>()
            for (urlInfo in infoList) {
                val beanList = urlInfo.beanList
                if (beanList != null && beanList.size > 0) {
                    val seriesList = ArrayList<VodSeries>()
                    for (infoBean in beanList) {
                        seriesList.add(VodSeries(infoBean.name, infoBean.url))
                    }
                    val flagName = urlInfo.flag!!
                    tempSeriesMap[flagName] = seriesList
                    flags.add(VodSeriesFlag(flagName))
                }
            }

            seriesFlags = flags
            val map = LinkedHashMap<String, MutableList<VodSeries>>()
            for (flag in flags) {
                val list = tempSeriesMap[flag.name!!]!!
                if (flags.size <= 5) {
                    if (isReverse(list)) Collections.reverse(list)
                }
                map[flag.name!!] = list
            }
            seriesMap = map
        }
    }

    private fun extractNumber(name: String?): Int {
        val matcher = RegexUtils.getPattern("\\d+").matcher(name)
        if (matcher.find()) {
            return matcher.group().toInt()
        }
        return 0
    }

    private fun isReverse(list: List<VodInfo.VodSeries>): Boolean {
        var ascCount = 0
        var descCount = 0
        // 比较最多前 6 个相邻元素对
        val limit = Math.min(list.size - 1, 6)
        for (i in 0 until limit) {
            val current = extractNumber(list[i].name)
            val next = extractNumber(list[i + 1].name)
            if (current < next) {
                ascCount++
                if (ascCount == 2) return false
            } else if (current > next) {
                descCount++
                if (descCount == 2) return true
            }
        }
        return false
    }

    fun reverse() {
        val map = seriesMap ?: return
        for (flag in map.keys) {
            Collections.reverse(map[flag]!!)
        }
    }

    class VodSeriesFlag : Serializable {

        @JvmField
        var name: String? = null

        @JvmField
        var selected = false

        constructor()

        constructor(name: String?) {
            this.name = name
        }
    }

    class VodSeries : Serializable {

        @JvmField
        var name: String? = null

        @JvmField
        var url: String? = null

        @JvmField
        var selected = false

        constructor()

        constructor(name: String?, url: String?) {
            this.name = name
            this.url = url
        }
    }
}
