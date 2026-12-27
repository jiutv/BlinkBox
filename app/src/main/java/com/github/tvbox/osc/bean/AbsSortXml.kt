package com.github.tvbox.osc.bean

import com.thoughtworks.xstream.annotations.XStreamAlias
import java.io.Serializable
import kotlin.jvm.Transient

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

    /** 结果来自本地磁盘缓存：先渲染，网络结果回来后仍需替换（不参与序列化） */
    @JvmField
    @Transient
    var fromCache: Boolean = false
}
