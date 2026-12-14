package com.github.tvbox.osc.bean

import com.google.gson.JsonObject
import java.util.ArrayList
import java.util.HashMap
import java.util.Objects

class LiveChannelItem {
    var channelIndex: Int = 0
    var channelNum: Int = 0
    var channelName: String? = null
    var channelLogo: String? = null
        get() = field ?: ""
    var channelEpg: String? = null
        get() = field ?: ""
    var channelUa: String? = null
        get() = field ?: ""
    var channelClick: String? = null
        get() = field ?: ""
    var channelFormat: String? = null
        get() = field ?: ""
    var channelOrigin: String? = null
        get() = field ?: ""
    var channelReferer: String? = null
        get() = field ?: ""
    var channelTvgId: String? = null
        get() = field ?: ""
    var channelTvgName: String? = null
        get() = field ?: ""
    private var channelCatchup: JsonObject? = null
    private var channelHeader: Map<String, String>? = null
    private var channelParse: Int? = null
    var channelSourceNames: ArrayList<String>? = null
    private var channelUrls: ArrayList<String>? = null

    @JvmField var sourceIndex: Int = 0
    @JvmField var sourceNum: Int = 0
    @JvmField var include_back: Boolean = false

    fun getinclude_back(): Boolean = include_back
    fun setinclude_back(v: Boolean) { include_back = v }

    fun getChannelCatchup(): JsonObject = channelCatchup ?: JsonObject()
    fun setChannelCatchup(v: JsonObject?) { channelCatchup = v }

    fun hasCatchup(): Boolean = channelCatchup != null && channelCatchup!!.entrySet().size > 0

    fun getChannelHeader(): Map<String, String> = channelHeader ?: HashMap()
    fun setChannelHeader(v: Map<String, String>?) { channelHeader = v }

    fun getChannelParse(): Int = channelParse ?: 0
    fun setChannelParse(v: Int?) { channelParse = v }

    fun getHeaders(): Map<String, String> {
        val headers = HashMap(getChannelHeader())
        if (getChannelUa().isNotEmpty()) headers["User-Agent"] = getChannelUa()
        if (getChannelOrigin().isNotEmpty()) headers["Origin"] = getChannelOrigin()
        if (getChannelReferer().isNotEmpty()) headers["Referer"] = getChannelReferer()
        return headers
    }

    fun getChannelUrls(): ArrayList<String>? = channelUrls
    fun setChannelUrls(urls: ArrayList<String>?) {
        channelUrls = urls
        sourceNum = urls?.size ?: 0
    }

    fun preSource() {
        sourceIndex--
        if (sourceIndex < 0) sourceIndex = sourceNum - 1
    }

    fun nextSource() {
        sourceIndex++
        if (sourceIndex == sourceNum) sourceIndex = 0
    }

    fun getUrl(): String? = channelUrls?.getOrNull(sourceIndex)

    fun getSourceName(): String? = channelSourceNames?.getOrNull(sourceIndex)

    fun isEmptyCatchup(): Boolean = channelCatchup == null || channelCatchup!!.entrySet().size == 0

    override fun equals(o: Any?): Boolean {
        if (this === o) return true
        if (o !is LiveChannelItem) return false
        val that = o
        return Objects.equals(channelName, that.channelName)
            && Objects.equals(channelUrls?.getOrNull(sourceIndex), that.getUrl())
    }

    override fun hashCode(): Int = Objects.hash(channelName, channelUrls?.getOrNull(sourceIndex))
}
