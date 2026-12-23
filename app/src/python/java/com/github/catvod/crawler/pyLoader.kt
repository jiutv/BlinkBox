package com.github.catvod.crawler

import com.github.catvod.crawler.python.IPyLoader
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.util.LOG
import com.undcover.freedom.pyramid.PythonLoader
import com.undcover.freedom.pyramid.PythonSpider
import java.util.concurrent.ConcurrentHashMap

open class pyLoader : IPyLoader {
    private var pythonLoader: PythonLoader? = null
    private val spiders: ConcurrentHashMap<String, Spider>
    private var lastConfig: String? = null // 记录上次的配置

    init {
        spiders = ConcurrentHashMap()
    }

    @Synchronized
    override fun clear() {
        spiders.clear()
        if (pythonLoader != null) {
            pythonLoader?.clear()
        }
        lastConfig = null
        recentPyKey = null
    }

    override fun setConfig(jsonStr: String?) {
        if (jsonStr != null && jsonStr != lastConfig) {
            LOG.i("echo-setConfig 初始化json ")
            getPythonLoader().setConfig(jsonStr)
            lastConfig = jsonStr
        }
    }

    private var recentPyKey: String? = null

    override fun setRecentPyKey(key: String?) {
        recentPyKey = key
    }

    @Synchronized
    override fun getSpider(key: String, cls: String, ext: String?): Spider {
        if (spiders.containsKey(key)) {
            LOG.i("echo-getSpider spider缓存: " + key)
            return spiders[key]!!
        }
        try {
            LOG.i("echo-getSpider url: " + cls)
            val sp: Spider? = getPythonLoader().getSpider(key, cls, ext)
            if (sp == null) return SpiderNull()
            if (sp is SpiderNull) return sp
            spiders[key] = sp
            LOG.i("echo-getSpider 加载spider: " + key)
            return sp
        } catch (th: Throwable) {
            th.printStackTrace()
        }
        return SpiderNull()
    }

    override fun proxyInvoke(params: Map<String, String>?): Array<Any?>? {
        return proxyInvoke(params, recentPyKey)
    }

    override fun proxyInvoke(params: Map<String, String>?, key: String?): Array<Any?>? {
        if (key == null || key.isEmpty()) return null
        LOG.i("echo-recentPyKey" + key)
        try {
            val spider = spiders[key]
            if (spider !is PythonSpider) return null
            return spider.proxyLocal(params)
        } catch (th: Throwable) {
            LOG.i("echo-proxyInvoke_Throwable:---" + th.message)
            th.printStackTrace()
        }
        return null
    }

    private fun getPythonLoader(): PythonLoader {
        if (pythonLoader == null) {
            pythonLoader = PythonLoader.getInstance().setApplication(App.getInstance())
        }
        return pythonLoader!!
    }
}
