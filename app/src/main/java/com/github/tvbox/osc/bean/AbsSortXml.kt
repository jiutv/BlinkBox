package com.github.tvbox.osc.bean

import com.thoughtworks.xstream.annotations.XStreamAlias
import java.io.Serializable

/**
 * @author pj567
 * @date :2020/12/18
 * @description:
 */
@XStreamAlias("rss")
class AbsSortXml : Serializable {
    @JvmField
    var sourceKey: String? = null

    @JvmField
    @field:XStreamAlias("class")
    var classes: MovieSort? = null

    @JvmField
    @field:XStreamAlias("list")
    var list: Movie? = null

    @JvmField
    var videoList: List<Movie.Video>? = null
}
