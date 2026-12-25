package com.github.catvod.crawler

import android.util.Log
import com.github.catvod.crawler.js.JsSpider
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.util.FileUtils
import com.github.tvbox.osc.util.LOG
import com.github.tvbox.osc.util.MD5
import com.lzy.okgo.OkGo
import com.whl.quickjs.android.QuickJSLoader
import com.whl.quickjs.wrapper.QuickJSContext
import dalvik.system.DexClassLoader
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap

open class JsLoader {

    //当前的Js爬虫key
    @Volatile
    private var recentKey = ""

    @Synchronized
    open fun clear() {
        for (spider in spiders.values) {
            spider.cancelByTag()
            spider.destroy()
        }
        spiders.clear()
        classes.clear()
        recentKey = ""
    }

    private fun loadClassLoader(jar: String, key: String): Boolean {
        var success = false
        var classInit: Class<*>? = null
        try {
            val cacheDir = File(App.getInstance().cacheDir.absolutePath + "/catvod_jsapi")
            if (!cacheDir.exists()) cacheDir.mkdirs()
            val classLoader = DexClassLoader(jar, cacheDir.absolutePath, null, App.getInstance().classLoader)
            var count = 0
            do {
                try {
                    try {
                        val clazz = classLoader.loadClass("com.github.catvod.js.Function")
                        clazz.getDeclaredConstructor(QuickJSContext::class.java)
                        classInit = clazz
                        Log.i("JSLoader", "echo-load_com.github.catvod.js.Function")
                    } catch (ignored: Throwable) {
                        val clazz = classLoader.loadClass("com.github.catvod.js.Method")
                        clazz.getDeclaredConstructor(QuickJSContext::class.java)
                        classInit = clazz
                        Log.i("JSLoader", "echo-load_com.github.catvod.js.Method")
                    }
                    if (classInit != null) {
                        Log.i("JSLoader", "echo-自定义jsapi代码加载成功!")
                        success = true
                        break
                    }
                    Thread.sleep(200)
                } catch (th: Throwable) {
                    th.printStackTrace()
                }
                count++
            } while (count < 5)

            if (success) {
                val loaded = classInit
                if (loaded != null) classes[key] = loaded
            }
        } catch (th: Throwable) {
            th.printStackTrace()
        }
        return success
    }

    private fun loadJarInternal(jar: String, md5: String, key: String): Class<*>? {
        if (classes.containsKey(key)) {
            Log.i("JSLoader", "echo-loadJarInternal cached")
            return classes[key]
        }
        val cache = File(App.getInstance().filesDir.absolutePath + "/csp/" + key + ".jar")
        if (md5.isNotEmpty()) {
            if (cache.exists() && MD5.getFileMd5(cache).equals(md5, ignoreCase = true)) {
                loadClassLoader(cache.absolutePath, key)
                return classes[key]
            }
        } else {
            if (cache.exists() && !FileUtils.isWeekAgo(cache)) {
                if (loadClassLoader(cache.absolutePath, key)) {
                    return classes[key]
                }
            }
        }
        try {
            val response = OkGo.get<File>(jar).execute()
            val body = response.body() ?: return null
            val input = body.byteStream()
            val output: OutputStream = FileOutputStream(cache)
            try {
                val buffer = ByteArray(2048)
                var length = input.read(buffer)
                while (length > 0) {
                    output.write(buffer, 0, length)
                    length = input.read(buffer)
                }
            } finally {
                try {
                    input.close()
                    output.close()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            loadClassLoader(cache.absolutePath, key)
            return classes[key]
        } catch (e: Throwable) {
            e.printStackTrace()
        }
        return null
    }

    @Synchronized
    open fun getSpider(key: String, api: String, ext: String?, jar: String?): Spider {
        recentKey = key
        val cached = spiders[key]
        if (cached != null) {
            Log.i("JSLoader", "echo-getSpider cached $key")
            return cached
        }
        var classLoader: Class<*>? = null
        if (jar != null && jar.isNotEmpty()) {
            val urls = jar.split(";md5;")
            val jarUrl = urls[0]
            val jarKey = MD5.string2MD5(jarUrl) ?: ""
            val jarMd5 = if (urls.size > 1) urls[1].trim() else ""
            classLoader = loadJarInternal(jarUrl, jarMd5, jarKey)
        }
        try {
            Log.i("JSLoader", "echo-getSpider load")
            ensureQuickJS()
            val sp = JsSpider(key, api, classLoader)
            sp.siteKey = key
            sp.init(App.getInstance(), ext)
            spiders[key] = sp
            return sp
        } catch (th: Throwable) {
            LOG.i("echo-getSpider-error " + th.message)
        }
        return SpiderNull()
    }

    open fun proxyInvoke(params: Map<String, String>?): Array<Any?>? {
        try {
            val proxyFun = spiders[recentKey]
            if (proxyFun != null) {
                return proxyFun.proxyLocal(params)
            }
        } catch (th: Throwable) {
        }
        return null
    }

    companion object {
        private val spiders = ConcurrentHashMap<String, Spider>()
        private val classes = ConcurrentHashMap<String, Class<*>>()
        private val quickjsLock = Any()

        @Volatile
        private var quickjsInited = false

        /** QuickJS 原生库只在真正用到 JS 爬虫时初始化，避免拖慢冷启动 */
        private fun ensureQuickJS() {
            if (quickjsInited) return
            synchronized(quickjsLock) {
                if (!quickjsInited) {
                    QuickJSLoader.init()
                    quickjsInited = true
                }
            }
        }

        @JvmStatic
        fun destroy() {
            for (spider in spiders.values) {
                spider.cancelByTag()
                spider.destroy()
            }
        }

        @JvmStatic
        fun stopAll() {
            for (spider in spiders.values) {
                spider.cancelByTag()
            }
        }
    }
}
