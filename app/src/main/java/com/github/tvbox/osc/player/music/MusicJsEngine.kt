package com.github.tvbox.osc.player.music

import android.text.TextUtils
import com.github.catvod.crawler.js.Async
import com.github.catvod.crawler.js.Global
import com.github.tvbox.osc.util.LOG
import com.whl.quickjs.wrapper.ContextSetter
import com.whl.quickjs.wrapper.Function
import com.whl.quickjs.wrapper.JSCallFunction
import com.whl.quickjs.wrapper.JSObject
import com.whl.quickjs.wrapper.QuickJSContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 落雪音乐（LX Music）JS 音源执行器。
 * 直接执行用户导入的音源 .js 脚本（如 sixyin / huibq），用 QuickJS 跑 search / songUrl / pic / lyric，
 * 网络与加密能力复用现有爬虫桥（_http、aesX、rsaX），不依赖第三方服务器。
 */
class MusicJsEngine(private val scriptContent: String) {

    data class Track(
        val id: String,
        val name: String,
        val artist: String,
        val album: String,
        val pic: String,
        val durationMs: Long,
        val sourceName: String = ""
    )

    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private var ctx: QuickJSContext? = null
    private var jsObject: JSObject? = null
    private val destroyed = AtomicBoolean(false)

    init {
        initializeJS()
    }

    /** 搜索歌曲，失败返回空列表（不抛异常，由 UI 侧提示） */
    fun search(keyword: String, page: Int = 1, limit: Int = 30): List<Track> {
        // 落雪音源 search 约定：(keyword, page, limit, type)，先尝试四参，失败回退三参
        var result = call("search", keyword, page, limit, "all")
        if (result == null) result = call("search", keyword, page, limit)
        if (result == null) return emptyList()
        return parseSearchResult(result.toString())
    }

    /**
     * 获取歌曲播放地址，按音质优先级依次尝试，拿到第一个可用地址即返回。
     * qualities 顺序即音质从高到低（如 ["flac", "320k", "128k"]），某音质拿不到自动回退到低一档。
     */
    fun songUrl(trackId: String, qualities: List<String> = listOf("320k", "128k")): String {
        for (quality in qualities) {
            val url = requestSongUrl(trackId, quality)
            if (url.isNotEmpty()) return url
        }
        return ""
    }

    private fun requestSongUrl(trackId: String, quality: String): String {
        val result = call("songUrl", trackId, quality) ?: return ""
        return parseSongUrl(result.toString())
    }

    /** 获取封面地址（部分源需要单独请求） */
    fun pic(trackId: String): String {
        val result = call("pic", trackId) ?: return ""
        return result.toString().trim().removeSurrounding("\"")
    }

    fun destroy() {
        if (!destroyed.compareAndSet(false, true)) return
        try {
            executor.submit(Runnable {
                try {
                    jsObject = null
                    ctx?.destroy()
                } catch (th: Throwable) {
                    LOG.i("echo-music-js-destroy-error " + th.message)
                } finally {
                    executor.shutdown()
                }
            })
        } catch (th: Throwable) {
            executor.shutdownNow()
        }
    }

    private fun initializeJS() {
        try {
            executor.submit(Callable<Any?> {
                ctx = QuickJSContext.create()
                ctx!!.setConsole(object : QuickJSContext.Console {
                    override fun log(s: String?) { LOG.i("echo-music-QuJs " + s) }
                    override fun info(s: String?) { LOG.i("echo-music-QuJs " + s) }
                    override fun warn(s: String?) { LOG.i("echo-music-QuJs " + s) }
                    override fun error(s: String?) { LOG.i("echo-music-QuJs " + s) }
                })
                bind(ctx!!.getGlobalObject(), Global(executor))

                val content = scriptContent
                if (content.isBlank()) {
                    LOG.e("echo-music-js load empty")
                    return@Callable null
                }
                // 落雪音源约定 export default { init, search, songUrl, pic, lyric, ... }
                ctx!!.evaluateModule(content, "music_source.js")
                ctx!!.evaluateModule(
                    "import src from './music_source.js'\n" +
                            "globalThis.__MUSIC_SOURCE__ = (src && src.default) ? src.default : src;",
                    "music_root.js"
                )
                val exported = ctx!!.getGlobalObject().getProperty("__MUSIC_SOURCE__")
                jsObject = exported as? JSObject
                jsObject?.hold()
                null
            }).get()
        } catch (th: Throwable) {
            LOG.e("echo-music-js init error: " + th.message)
        }
    }

    /** 照 JsSpider.bind：先注入 QuickJSContext（Global 的 runtime 依赖它），再逐个绑定 @Function 方法 */
    private fun bind(target: JSObject, receiver: Any) {
        for (method in receiver.javaClass.methods) {
            if (method.isAnnotationPresent(ContextSetter::class.java)) {
                try {
                    method.invoke(receiver, ctx)
                } catch (ignored: Throwable) {
                }
            }
        }
        for (method in receiver.javaClass.methods) {
            if (!method.isAnnotationPresent(Function::class.java)) continue
            val name = method.name
            ctx!!.setProperty(target, name, object : JSCallFunction {
                override fun call(args: Array<out Any?>?): Any? {
                    return try {
                        method.invoke(receiver, *(args ?: emptyArray<Any?>()))
                    } catch (ignored: Throwable) {
                        null
                    }
                }
            })
        }
    }

    private fun call(func: String, vararg args: Any?): Any? {
        if (destroyed.get() || jsObject == null) return null
        val obj = jsObject ?: return null
        return try {
            executor.submit(Callable<Any?> { Async.run(obj, func, args).get() }).get()
        } catch (th: Throwable) {
            LOG.e("echo-music-js call $func error: " + th.message)
            null
        }
    }

    /** 落雪搜索返回结构：{ lyrics:[], list:[{name, id, albumName, artistName, picUrl, duration}], ... } */
    private fun parseSearchResult(raw: String): List<Track> {
        val list = ArrayList<Track>()
        try {
            val obj = JSONObject(raw)
            val arr: JSONArray = obj.optJSONArray("list") ?: return list
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optString("id", "")
                if (TextUtils.isEmpty(id)) continue
                list.add(
                    Track(
                        id = id,
                        name = item.optString("name", "未知歌曲"),
                        artist = item.optString("artistName", ""),
                        album = item.optString("albumName", ""),
                        pic = item.optString("picUrl", ""),
                        durationMs = (item.optDouble("duration", 0.0) * 1000).toLong()
                    )
                )
            }
        } catch (th: Throwable) {
            LOG.e("echo-music-js search parse error: " + th.message)
        }
        return list
    }

    /** songUrl 返回结构：{ url: "https://...", size: 0, ... }，取 url 字段 */
    private fun parseSongUrl(raw: String): String {
        try {
            val obj = JSONObject(raw)
            val url = obj.optString("url", "").trim()
            if (url.startsWith("http")) return url
        } catch (ignored: Throwable) {
        }
        // 有些源直接返回 url 字符串
        val trimmed = raw.trim().removeSurrounding("\"")
        return if (trimmed.startsWith("http")) trimmed else ""
    }
}
