package com.github.catvod.crawler

import android.content.Context
import java.util.HashMap

/**
 * CatVod Spider 兼容基类。
 *
 * 这里只声明标准方法签名，不包含任何站点实现；JAR 中的子类通过同名类覆盖这些方法。
 * 运行在 :spider 独立进程，主进程不直接加载 JAR。
 */
open class Spider {
    open fun init(context: Context?) {}

    open fun init(context: Context?, extend: String?) {}

    open fun initApi(api: SpiderApi?) {}

    open fun homeContent(filter: Boolean): String = ""

    open fun homeVideoContent(): String = ""

    open fun categoryContent(
        tid: String?,
        pg: String?,
        filter: Boolean,
        extend: HashMap<String, String>?,
    ): String = ""

    open fun detailContent(ids: List<String>?): String = ""

    open fun searchContent(key: String?, quick: Boolean): String = ""

    open fun searchContent(key: String?, quick: Boolean, pg: String?): String =
        searchContent(key, quick)

    open fun playerContent(
        flag: String?,
        id: String?,
        vipFlags: List<String>?,
    ): String = ""

    open fun manualVideoCheck(): Boolean = false

    open fun isVideoFormat(url: String?): Boolean = false

    open fun liveContent(url: String?): String = ""

    open fun proxy(params: Map<String, String>?): Any? = null

    open fun action(action: String?): String = ""

    open fun proxyLocal(params: Map<String, String>?): Array<Any>? = null

    open fun destroy() {}
}
