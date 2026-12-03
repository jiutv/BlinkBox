package com.github.catvod.crawler

import android.util.Log

import com.github.catvod.crawler.js.JsSpider
import com.blinkbox.tv.spider.js.FileUtils
import com.blinkbox.tv.spider.js.AppContextHolder
import com.blinkbox.tv.spider.js.AppLog
import com.blinkbox.tv.spider.js.MD5
import com.blinkbox.tv.spider.js.RegexUtils
import com.blinkbox.tv.spider.js.Http

import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

import dalvik.system.DexClassLoader
import com.whl.quickjs.wrapper.QuickJSContext

class JsLoader {

    @Volatile
    private var recentKey: String = ""

    /** 最近一次 JS 源加载失败原因，供 :spider 进程回传给主进程。 */
    @Volatile
    var lastError: String? = null
        private set

    private val clearGeneration: AtomicLong = AtomicLong(0)
    /** 每个 JS 源一把创建锁：不同源的首次下载/初始化可并行，不再全局串行。 */
    private val creationLocks = ConcurrentHashMap<String, Any>()
    /** 同一个 csp JAR 只 dex 加载一次。 */
    private val jarLocks = ConcurrentHashMap<String, Any>()
    private val destroyExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "js-loader-destroy") }

    fun clear() {
        clearGeneration.incrementAndGet()
        val stale = ArrayList(spiders.values)
        spiders.clear()
        classes.clear()
        recentKey = ""
        for (spider in stale) {
            try {
                spider.cancelByTag()
            } catch (ignored: Throwable) {
                AppLog.d("JsLoader", "cancel spider failed")
            }
            SpiderReaper.retire(spider)
        }
    }

    private fun loadClassLoader(jar: String, key: String): Boolean {
        var success = false
        var classInit: Class<*>? = null
        try {
            val cacheDir = File(requireNotNull(AppContextHolder.context()) { "app context not ready" }.cacheDir.absolutePath + "/catvod_jsapi")
            if (!cacheDir.exists()) cacheDir.mkdirs()
            val classLoader = DexClassLoader(jar, cacheDir.absolutePath, null, requireNotNull(AppContextHolder.context()) { "app context not ready" }.classLoader)
            var count = 0
            do {
                try {
                    try {
                        val clz = classLoader.loadClass("com.github.catvod.js.Function")
                        classInit = clz
                        clz.getDeclaredConstructor(QuickJSContext::class.java)
                        Log.i("JSLoader", "echo-load_com.github.catvod.js.Function")
                    } catch (ignored: Throwable) {
                        val clz = classLoader.loadClass("com.github.catvod.js.Method")
                        classInit = clz
                        clz.getDeclaredConstructor(QuickJSContext::class.java)
                        Log.i("JSLoader", "echo-load_com.github.catvod.js.Method")
                    }
                    if (classInit != null) {
                        Log.i("JSLoader", "echo-自定义jsapi代码加载成功!")
                        success = true
                        break
                    }
                    Thread.sleep(200)
                } catch (th: Throwable) {
                    AppLog.e("JsLoader", th)
                }
                count++
            } while (count < 5)

            if (success) {
                classes[key] = requireNotNull(classInit) { "class init is null" }
            }
        } catch (th: Throwable) {
            AppLog.e("JsLoader", th)
        }
        return success
    }

    private fun loadJarInternal(jar: String, md5: String, key: String): Class<*>? {
        classes[key]?.let {
            Log.i("JSLoader", "echo-loadJarInternal cached")
            return it
        }
        val lock = jarLocks.getOrPut(key) { Any() }
        synchronized(lock) {
            classes[key]?.let {
                Log.i("JSLoader", "echo-loadJarInternal cached")
                return it
            }
            val cache = File(requireNotNull(AppContextHolder.context()) { "app context not ready" }.filesDir.absolutePath + "/csp/" + key + ".jar")
            try {
                val parent = cache.parentFile
                if (parent != null && !parent.exists()) parent.mkdirs()
            } catch (ignored: Throwable) {
                AppLog.d("JsLoader", "create csp dir failed")
            }
            if (!md5.isEmpty()) {
                if (cache.exists() && MD5.fileMd5(cache).equals(md5, ignoreCase = true)) {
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
                val bytes = Http.bytes(jar)
                FileOutputStream(cache).use { output ->
                    output.write(bytes)
                }
                loadClassLoader(cache.absolutePath, key)
                return classes[key]
            } catch (e: Throwable) {
                AppLog.e("JsLoader", e)
            }
            return null
        }
    }

    fun getSpider(key: String?, api: String?, ext: String?, jar: String?): Spider {
        recentKey = requireNotNull(key) { "site key is null" }
        spiders[key]?.let {
            Log.i("JSLoader", "echo-getSpider cached " + key)
            return it
        }
        val generation = clearGeneration.get()
        val lock = creationLocks.getOrPut(key) { Any() }
        synchronized(lock) {
            val cached = spiders[key]
            if (cached != null) {
                Log.i("JSLoader", "echo-getSpider cached " + key)
                return cached
            }
            var classLoader: Class<*>? = null
            if (!jar.isNullOrEmpty()) {
                val urls = RegexUtils.getPattern(";md5;").split(jar)
                val jarUrl = urls[0]
                val jarKey = requireNotNull(MD5.string2MD5(jarUrl)) { "jar md5 is null" }
                val jarMd5 = if (urls.size > 1) urls[1].trim { it <= ' ' } else ""
                classLoader = loadJarInternal(jarUrl, jarMd5, jarKey)
            }
            var sp: Spider? = null
            try {
                Log.i("JSLoader", "echo-getSpider load")
                val created = JsSpider(key, requireNotNull(api) { "js api is null" }, classLoader)
                sp = created
                created.siteKey = key
                created.init(AppContextHolder.context(), ext)
                if (!created.isReady()) {
                    lastError = created.runtimeError ?: "脚本未初始化成功：$api"
                    destroyLater(created)
                    return SpiderNull()
                }
                if (generation == clearGeneration.get()) {
                    spiders[key] = created
                    lastError = null
                    return created
                }
                destroyLater(created)
                return SpiderNull()
            } catch (th: Throwable) {
                lastError = th.readableChain()
                Log.e("JSLoader", "echo-getSpider-error api=$api", th)
                AppLog.i("echo-getSpider-error " + th.message)
                sp?.let { destroyLater(it) }
            }
            return SpiderNull()
        }
    }

    private fun Throwable.readableChain(): String =
        generateSequence(this) { it.cause }
            .take(5)
            .joinToString(" <- ") { error ->
                error.javaClass.simpleName + (error.message?.let { ": $it" } ?: "")
            }
            .take(400)

    private fun destroyLater(spider: Spider) {
        destroyExecutor.execute {
            try {
                spider.cancelByTag()
                spider.destroy()
            } catch (ignored: Throwable) {
                AppLog.d("JsLoader", "destroy spider failed")
            }
        }
    }

    fun proxyInvoke(params: Map<String, String>?): Array<Any?>? {
        try {
            val requested = params?.get("siteKey")?.trim().orEmpty()
            val proxyFun = requested.takeIf { it.isNotEmpty() }?.let { spiders[it] }
                ?: spiders[recentKey]
            if (proxyFun != null) {
                return SpiderReaper.track(proxyFun) { proxyFun.proxyLocal(params) }
            }
        } catch (th: Throwable) {
            AppLog.e("JsLoader", "proxy invoke failed", th)
        }
        return null
    }

    companion object {

        private val spiders = ConcurrentHashMap<String, Spider>()
        private val classes = ConcurrentHashMap<String, Class<*>>()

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
