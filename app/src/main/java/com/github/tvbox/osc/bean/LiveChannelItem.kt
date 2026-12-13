package com.github.tvbox.osc.bean;

import com.google.gson.JsonObject
import java.util.ArrayList
import java.util.HashMap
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
    var channelIndex = 0

    var channelNum = 0

    var channelName: String? = null

    private var channelLogoValue: String? = null

    var channelLogo: String
        get() = channelLogoValue ?: ""
        set(value) {
            channelLogoValue = value
        }

    private var channelEpgValue: String? = null

    var channelEpg: String
        get() = channelEpgValue ?: ""
        set(value) {
            channelEpgValue = value
        }

    private var channelUaValue: String? = null

    var channelUa: String
        get() = channelUaValue ?: ""
        set(value) {
            channelUaValue = value
        }

    private var channelClickValue: String? = null

    var channelClick: String
        get() = channelClickValue ?: ""
        set(value) {
            channelClickValue = value
        }

    private var channelFormatValue: String? = null

    var channelFormat: String
        get() = channelFormatValue ?: ""
        set(value) {
            channelFormatValue = value
        }

    private var channelOriginValue: String? = null

    var channelOrigin: String
        get() = channelOriginValue ?: ""
        set(value) {
            channelOriginValue = value
        }

    private var channelRefererValue: String? = null

    var channelReferer: String
        get() = channelRefererValue ?: ""
        set(value) {
            channelRefererValue = value
        }

    private var channelTvgIdValue: String? = null

    var channelTvgId: String
        get() = channelTvgIdValue ?: ""
        set(value) {
            channelTvgIdValue = value
        }

    private var channelTvgNameValue: String? = null

    var channelTvgName: String
        get() = channelTvgNameValue ?: ""
        set(value) {
            channelTvgNameValue = value
        }

    private var channelCatchupValue: JsonObject? = null

    var channelCatchup: JsonObject
        get() = channelCatchupValue ?: JsonObject()
        set(value) {
            channelCatchupValue = value
        }

    private var channelHeaderValue: Map<String, String>? = null

    var channelHeader: Map<String, String>
        get() = channelHeaderValue ?: HashMap()
        set(value) {
            channelHeaderValue = value
        }

    private var channelParseValue: Int? = null

    var channelParse: Int
        get() = channelParseValue ?: 0
        set(value) {
            channelParseValue = value
        }

    var channelSourceNames: ArrayList<String>? = null

    var channelUrls: ArrayList<String>? = null
        set(value) {
            field = value
            sourceNum = value!!.size
        }

    @JvmField
    var sourceIndex = 0

    @JvmField
    var sourceNum = 0

    @JvmField
    var include_back = false

    fun setinclude_back(include_back: Boolean) {
        this.include_back = include_back
    }

    fun getinclude_back(): Boolean {
        return include_back
    }

    fun hasCatchup(): Boolean {
        return channelCatchupValue != null && channelCatchupValue!!.entrySet().size > 0
    }

    val headers: Map<String, String>
        get() {
            val headers: MutableMap<String, String> = HashMap(channelHeader)
            if (channelUa.isNotEmpty()) headers["User-Agent"] = channelUa
            if (channelOrigin.isNotEmpty()) headers["Origin"] = channelOrigin
            if (channelReferer.isNotEmpty()) headers["Referer"] = channelReferer
            return headers
        }

    fun preSource() {
        sourceIndex--
        if (sourceIndex < 0) sourceIndex = sourceNum - 1
    }

    fun nextSource() {
        sourceIndex++
        if (sourceIndex == sourceNum) sourceIndex = 0
    }

    fun setSourceIndex(sourceIndex: Int) {
        this.sourceIndex = sourceIndex
    }

    fun getSourceIndex(): Int {
        return sourceIndex
    }

    val url: String
        get() = channelUrls!![sourceIndex]

    fun getSourceNum(): Int {
        return sourceNum
    }

    fun getSourceName(): String {
        return channelSourceNames!![sourceIndex]
    }

    fun isEmptyCatchup(): Boolean {
        return channelCatchupValue == null || channelCatchupValue!!.entrySet().isEmpty()
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || javaClass != other.javaClass) return false
        val that = other as LiveChannelItem
        return Objects.equals(channelName, that.channelName)
                && Objects.equals(channelUrls!![sourceIndex], that.url)
    }

    override fun hashCode(): Int {
        return Objects.hash(channelName, channelUrls!![sourceIndex])
    }
}
