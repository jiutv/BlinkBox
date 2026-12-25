package com.github.tvbox.osc.bean

import com.thoughtworks.xstream.annotations.XStreamAlias
import com.thoughtworks.xstream.annotations.XStreamAsAttribute
import com.thoughtworks.xstream.annotations.XStreamConverter
import com.thoughtworks.xstream.annotations.XStreamImplicit
import com.thoughtworks.xstream.converters.extended.ToAttributedValueConverter
import java.io.Serializable

/**
 * @author pj567
 * @date :2020/12/18
 * @description:
 */
@XStreamAlias("list")
class Movie : Serializable {
    @JvmField
    @field:XStreamAsAttribute
    var page: Int = 0

    @JvmField
    @field:XStreamAsAttribute
    var pagecount: Int = 0 // 总页数

    @JvmField
    @field:XStreamAsAttribute
    var pagesize: Int = 0

    @JvmField
    @field:XStreamAsAttribute
    var recordcount: Int = 0 // 总条数

    @JvmField
    @field:XStreamImplicit(itemFieldName = "video")
    var videoList: List<Video>? = null

    @XStreamAlias("video")
    class Video : Serializable {
        @JvmField
        @field:XStreamAlias("last") // 时间
        var last: String? = null

        @JvmField
        @field:XStreamAlias("id") // 内容id
        var id: String? = null

        @JvmField
        @field:XStreamAlias("tid") // 父级id
        var tid: Int = 0

        @JvmField
        @field:XStreamAlias("name") // 影片名称
        var name: String? = null

        @JvmField
        @field:XStreamAlias("type") // 类型名称
        var type: String? = null

        @JvmField
        @field:XStreamAlias("pic") // 图片
        var pic: String? = null

        @JvmField
        @field:XStreamAlias("lang") // 语言
        var lang: String? = null

        @JvmField
        @field:XStreamAlias("area") // 地区
        var area: String? = null

        @JvmField
        @field:XStreamAlias("year") // 年份
        var year: Int = 0

        @JvmField
        @field:XStreamAlias("state")
        var state: String? = null

        @JvmField
        @field:XStreamAlias("note") // 描述集数或者影片信息
        var note: String = ""

        @JvmField
        @field:XStreamAlias("actor") // 演员
        var actor: String? = null

        @JvmField
        @field:XStreamAlias("director") // 导演
        var director: String? = null

        @JvmField
        @field:XStreamAlias("score") // 评分
        var score: String? = null

        @JvmField
        @field:XStreamAlias("writer") // 编剧
        var writer: String? = null

        @JvmField
        @field:XStreamAlias("pubdate") // 上映日期
        var pubdate: String? = null

        @JvmField
        @field:XStreamAlias("total") // 总集数
        var total: String? = null

        @JvmField
        @field:XStreamAlias("duration") // 时长
        var duration: String? = null

        @JvmField
        @field:XStreamAlias("category") // 分类 / 标签
        var category: String? = null

        @JvmField
        @field:XStreamAlias("dl")
        var urlBean: UrlBean? = null

        @JvmField
        @field:XStreamAlias("des")
        var des: String? = null

        @JvmField
        var sourceKey: String = ""

        @JvmField
        @field:XStreamAlias("tag")
        var tag: String? = null

        @JvmField
        @field:XStreamAlias("action")
        var action: String? = null

        @XStreamAlias("dl")
        class UrlBean : Serializable {
            @JvmField
            @field:XStreamImplicit(itemFieldName = "dd")
            var infoList: List<UrlInfo>? = null

            @XStreamAlias("dd")
            @XStreamConverter(value = ToAttributedValueConverter::class, strings = ["urls"])
            class UrlInfo : Serializable {
                @JvmField
                @field:XStreamAsAttribute
                var flag: String? = null // zuidam3u8,zuidall(MP4)

                @JvmField
                var urls: String = ""

                @JvmField
                var beanList: List<InfoBean>? = null

                class InfoBean(@JvmField var name: String?, @JvmField var url: String?) : Serializable
            }
        }
    }
}
