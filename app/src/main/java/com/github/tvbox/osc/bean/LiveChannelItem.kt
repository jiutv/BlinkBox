package com.github.tvbox.osc.bean

import com.google.gson.JsonObject
import java.util.Objects

/**
 * @author pj567
 * @date :2021/1/12
 * @description:
 */
class LiveChannelItem {
    /**
     * channelIndex : 频道索引号
     * channelNum : 频道名称
     * channelSourceNames : 频道源名称
     * channelUrls : 频道源地址
     * sourceIndex : 频道源索引
     * sourceNum : 频道源总数
     */
    var channelIndex: Int = 0

    var channelNum: Int = 0

    var channelName: String? = null

    var channelLogo: String = ""

    var channelEpg: String = ""

    var channelUa: String = ""

    var channelClick: String = ""

    var channelFormat: String = ""

    var channelOrigin: String = ""

    var channelReferer: String = ""

    var channelTvgId: String = ""

    var channelTvgName: String = ""

    var channelCatchup: JsonObject? = null

    var channelHeader: Map<String, String>? = null

    var channelParse: Int = 0

    var channelSourceNames: ArrayList<String>? = null

    var channelUrls: ArrayList<String>? = null
        set(value) {
            field = value
            sourceNum = value?.size ?: 0
        }

    var sourceIndex: Int = 0

    var sourceNum: Int = 0

    var include_back: Boolean = false

    val headers: Map<String, String>
        get() {
            val headers = HashMap<String, String>()
            channelHeader?.let { headers.putAll(it) }
            if (channelUa.isNotEmpty()) headers["User-Agent"] = channelUa
            if (channelOrigin.isNotEmpty()) headers["Origin"] = channelOrigin
            if (channelReferer.isNotEmpty()) headers["Referer"] = channelReferer
            return headers
        }

    fun hasCatchup(): Boolean {
        val catchup = channelCatchup
        return catchup != null && catchup.entrySet().isNotEmpty()
    }

    fun isEmptyCatchup(): Boolean {
        val catchup = channelCatchup
        return catchup == null || catchup.entrySet().isEmpty()
    }

    fun preSource() {
        sourceIndex--
        if (sourceIndex < 0) sourceIndex = sourceNum - 1
    }

    fun nextSource() {
        sourceIndex++
        if (sourceIndex == sourceNum) sourceIndex = 0
    }

    val url: String
        get() = channelUrls?.getOrNull(sourceIndex).orEmpty()

    fun getSourceName(): String = channelSourceNames?.getOrNull(sourceIndex).orEmpty()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || javaClass != other.javaClass) return false
        val that = other as LiveChannelItem
        return channelName == that.channelName &&
            channelUrls?.getOrNull(sourceIndex) == that.channelUrls?.getOrNull(that.sourceIndex)
    }

    override fun hashCode(): Int = Objects.hash(channelName, channelUrls?.getOrNull(sourceIndex))
}
