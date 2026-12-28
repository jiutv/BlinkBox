package com.github.tvbox.osc.player.music

import android.text.TextUtils
import android.util.Base64
import com.github.catvod.crawler.js.Global
import com.github.tvbox.osc.util.LOG
import com.github.tvbox.osc.util.MusicRecommendRepository
import com.github.tvbox.osc.util.OkGoHelper
import com.whl.quickjs.wrapper.ContextSetter
import com.whl.quickjs.wrapper.Function
import com.whl.quickjs.wrapper.JSCallFunction
import com.whl.quickjs.wrapper.JSObject
import com.whl.quickjs.wrapper.QuickJSContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.MediaType
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.interfaces.RSAPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.Deflater
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 落雪音乐（LX Music）JS 音源执行器。
 * 同时兼容两种脚本形态：
 * 1. 落雪官方自定义源协议：脚本读取 globalThis.lx（on/send/request/utils），初始化后 send(inited, {sources})，
 *    取流时通过 request 事件回调返回 musicUrl（sixyin / huibq / flower 等主流音源都是这种）；
 * 2. 社区导出式脚本：export default { search, songUrl, pic, lyric }。
 * 落雪脚本本身不提供搜索，这里用网易云公开搜索接口拿歌曲 id，再交给脚本的 wy 源 musicUrl 取流；
 * 全部失败时由上层用网易云外链兜底。
 */
class MusicJsEngine(private val scriptContent: String) {

    data class Track(
        val id: String,
        val name: String,
        val artist: String,
        val album: String,
        val pic: String,
        val durationMs: Long,
        val sourceName: String = "",
        /** 网易云歌曲 id，LX 模式下作为 wy 源的 songmid 取流 */
        val neteaseId: Long = 0L,
        /** 所属站点：wy / kg / tx / kw / mg（脚本支持该站点时直接用它取流） */
        val station: String = "wy",
        /** 该站点的歌曲 id（kg=hash，tx=mid，kw=rid，mg=copyrightId） */
        val songmid: String = "",
        /** 音质标签：24bit / SQ / HQ */
        val quality: String = ""
    )

    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private var ctx: QuickJSContext? = null
    private var jsObject: JSObject? = null
    private val destroyed = AtomicBoolean(false)

    /** 落雪脚本 send(inited) 传来的 JSON：{sources:{wy:{qualitys:[...]},...}} */
    @Volatile
    private var lxInitedJson: String? = null

    /** 是否检测到落雪自定义源协议（注册了 request 事件或发过 inited） */
    @Volatile
    private var lxDetected = false

    init {
        initializeJS()
    }

    private fun isLxMode(): Boolean = lxInitedJson != null || lxDetected

    /** 搜索歌曲，失败返回空列表（不抛异常，由 UI 侧提示） */
    fun search(keyword: String, page: Int = 1, limit: Int = 30): List<Track> {
        val scriptTracks = if (isLxMode()) emptyList() else searchByScript(keyword, page, limit)
        if (scriptTracks.isNotEmpty()) return scriptTracks
        // 落雪自定义源只有 musicUrl，没有搜索能力；脚本搜索也为空时统一用网易云公开搜索兜底
        return searchByNetease(keyword, page, limit)
    }

    /** 导出式脚本的 search：约定 (keyword, page, limit, type)，先四参再回退三参 */
    private fun searchByScript(keyword: String, page: Int, limit: Int): List<Track> {
        var result = call("search", keyword, page, limit, "all")
        if (result == null) result = call("search", keyword, page, limit)
        if (result == null) {
            LOG.i("echo-music-search script no search function")
            return emptyList()
        }
        val list = parseSearchResult(result.toString())
        LOG.i("echo-music-search script got " + list.size)
        return list
    }

    /** 网易云公开搜索兜底：拿到歌曲 id 后由 wy 源取流 */
    private fun searchByNetease(keyword: String, page: Int, limit: Int): List<Track> {
        val recs = MusicRecommendRepository.searchSongs(keyword, page, limit)
        LOG.i("echo-music-search netease got " + recs.size + " lx=" + isLxMode())
        return recs.map { rec ->
            Track(
                id = rec.id.toString(),
                name = rec.name,
                artist = rec.artist,
                album = rec.album,
                pic = rec.pic,
                durationMs = rec.durationMs,
                sourceName = "网易云",
                neteaseId = rec.id
            )
        }
    }

    /**
     * 获取歌曲播放地址，按音质优先级依次尝试，拿到第一个可用地址即返回。
     * 兼容落雪自定义源与导出式脚本。
     */
    fun songUrl(track: Track, qualities: List<String> = listOf("320k", "128k")): String {
        if (isLxMode()) return lxSongUrl(track, qualities)
        return songUrl(track.id, qualities)
    }

    /** 导出式脚本取流：songUrl(trackId, quality) */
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

    /** 落雪自定义源取流：优先用歌曲自身站点，脚本不支持时退回 wy（网易云 id） */
    private fun lxSongUrl(track: Track, qualities: List<String>): String {
        val inited = lxInitedJson ?: return ""
        val sources = try {
            JSONObject(inited).optJSONObject("sources")
        } catch (th: Throwable) {
            null
        } ?: return ""
        // 站点顺序：歌曲自身站点优先，wy 兜底（wy 需要网易云 id）
        val candidates = ArrayList<String>()
        if (track.station.isNotBlank()) candidates.add(track.station)
        if (!candidates.contains("wy")) candidates.add("wy")
        for (station in candidates) {
            val node = sources.optJSONObject(station) ?: continue
            val songmid = when {
                station == "wy" -> when {
                    track.neteaseId > 0L -> track.neteaseId.toString()
                    track.station == "wy" -> track.songmid.ifBlank { track.id }
                    else -> ""
                }
                track.station == station -> track.songmid.ifBlank { track.id }
                else -> ""
            }
            if (songmid.isBlank()) continue
            val sourceNode = node
            val supported = ArrayList<String>()
            val qualityArr = sourceNode.optJSONArray("qualitys")
            if (qualityArr != null) {
                for (i in 0 until qualityArr.length()) {
                    val q = qualityArr.optString(i)
                    if (q.isNotEmpty()) supported.add(q)
                }
            }
            val order = if (supported.isEmpty()) qualities else qualities.filter { it in supported }.ifEmpty { supported }
            val musicInfo = JSONObject().apply {
                put("songmid", songmid)
                put("id", songmid)
                // 酷狗取流脚本读的是 hash，这里一起带上
                if (station == "kg") put("hash", songmid)
                put("name", track.name)
                put("singer", track.artist)
                put("albumName", track.album)
                put("albumId", "0")
                put("interval", formatInterval(track.durationMs))
                put("img", track.pic)
                put("source", station)
            }
            for (quality in order) {
                val info = JSONObject().apply {
                    put("type", quality)
                    put("musicInfo", musicInfo)
                }
                val result = callGlobal("__lxInvoke", station, "musicUrl", info.toString())
                if (result != null) {
                    val url = parseSongUrl(result.toString())
                    if (url.isNotEmpty()) return url
                }
            }
        }
        return ""
    }

    private fun formatInterval(durationMs: Long): String {
        val totalSec = (durationMs / 1000L).toInt().coerceAtLeast(0)
        val m = totalSec / 60
        val s = totalSec % 60
        val mm = if (m < 10) "0$m" else "$m"
        val ss = if (s < 10) "0$s" else "$s"
        return "$mm:$ss"
    }

    /** 获取封面地址（部分导出式源需要单独请求） */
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
                val global = ctx!!.getGlobalObject()
                bind(global, Global(executor))
                bindLxBridge(ctx!!, global)
                evaluateLxShim(ctx!!)

                val content = scriptContent
                if (content.isBlank()) {
                    LOG.e("echo-music-js load empty")
                    return@Callable null
                }
                val isEsm = content.contains("export default") || Regex("(^|\\n)\\s*export\\s").containsMatchIn(content)
                if (isEsm) {
                    // 导出式脚本约定 export default { search, songUrl, pic, lyric }
                    try {
                        ctx!!.evaluateModule(content, "music_source.js")
                        ctx!!.evaluateModule(
                            "import src from './music_source.js'\n" +
                                    "globalThis.__MUSIC_SOURCE__ = (src && src.default) ? src.default : src;",
                            "music_root.js"
                        )
                        val exported = global.getProperty("__MUSIC_SOURCE__")
                        jsObject = exported as? JSObject
                        jsObject?.hold()
                    } catch (th: Throwable) {
                        LOG.e("echo-music-js module error: " + th.message)
                    }
                } else {
                    // 落雪自定义源脚本是普通脚本（IIFE），直接执行即可
                    try {
                        ctx!!.evaluate(content)
                    } catch (th: Throwable) {
                        LOG.e("echo-music-js script error: " + th.message)
                    }
                }
                // 检测是否注册了落雪 request 事件；部分脚本异步初始化后才注册，用脚本文本兜底识别
                try {
                    val hasHandler = ctx!!.evaluate("!!(globalThis.__lxHandlers && globalThis.__lxHandlers['request'])")
                    if (hasHandler == true) lxDetected = true
                } catch (ignored: Throwable) {
                }
                if (!lxDetected && (
                        content.contains("globalThis.lx") ||
                            content.contains("globalThis['lx']") ||
                            content.contains("globalThis[\"lx\"]") ||
                            content.contains("EVENT_NAMES")
                        )
                ) {
                    lxDetected = true
                }
                null
            }).get()
            // 部分落雪脚本初始化时要先请求远端配置再 send(inited)，这里等它完成
            if (lxDetected) {
                val deadline = System.currentTimeMillis() + 5000L
                while (lxInitedJson == null && System.currentTimeMillis() < deadline && !destroyed.get()) {
                    try {
                        Thread.sleep(50L)
                    } catch (ignored: InterruptedException) {
                        break
                    }
                }
            }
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

    /** 绑定落雪脚本需要的 Java 桥接函数：事件发送、HTTP 请求、buffer/crypto/zlib 工具 */
    private fun bindLxBridge(context: QuickJSContext, global: JSObject) {
        context.setProperty(global, "__lx_send", object : JSCallFunction {
            override fun call(args: Array<out Any?>?): Any? {
                val event = argStr(args, 0)
                val data = argStr(args, 1).ifBlank { "{}" }
                if (event == "inited") {
                    lxInitedJson = data
                    lxDetected = true
                }
                return null
            }
        })
        context.setProperty(global, "__lx_request", object : JSCallFunction {
            override fun call(args: Array<out Any?>?): Any? {
                lxRequest(argStr(args, 0), argStr(args, 1), argStr(args, 2))
                return null
            }
        })
        context.setProperty(global, "__lx_string_to_bytes", object : JSCallFunction {
            override fun call(args: Array<out Any?>?): Any? {
                return encodeBytesJson(stringToBytes(argStr(args, 0), argStr(args, 1)))
            }
        })
        context.setProperty(global, "__lx_bytes_to_string", object : JSCallFunction {
            override fun call(args: Array<out Any?>?): Any? {
                return bytesToString(decodeBytesJson(argStr(args, 0)), argStr(args, 1))
            }
        })
        context.setProperty(global, "__lx_md5", object : JSCallFunction {
            override fun call(args: Array<out Any?>?): Any? {
                return try {
                    val digest = MessageDigest.getInstance("MD5").digest(argStr(args, 0).toByteArray(Charsets.UTF_8))
                    digest.joinToString("") { "%02x".format(it) }
                } catch (th: Throwable) {
                    ""
                }
            }
        })
        context.setProperty(global, "__lx_aes_encrypt", object : JSCallFunction {
            override fun call(args: Array<out Any?>?): Any? {
                val ivJson = args?.getOrNull(3)?.toString()
                return aesEncrypt(argStr(args, 0), argStr(args, 1), argStr(args, 2), ivJson)
            }
        })
        context.setProperty(global, "__lx_rsa_encrypt", object : JSCallFunction {
            override fun call(args: Array<out Any?>?): Any? {
                return rsaEncrypt(argStr(args, 0), argStr(args, 1))
            }
        })
        context.setProperty(global, "__lx_random_bytes", object : JSCallFunction {
            override fun call(args: Array<out Any?>?): Any? {
                return try {
                    val size = (args?.getOrNull(0) as? Number)?.toInt() ?: 0
                    val bytes = ByteArray(size.coerceIn(0, 4096))
                    SecureRandom().nextBytes(bytes)
                    encodeBytesJson(bytes)
                } catch (th: Throwable) {
                    "[]"
                }
            }
        })
        context.setProperty(global, "__lx_inflate", object : JSCallFunction {
            override fun call(args: Array<out Any?>?): Any? {
                return zlibProcess(decodeBytesJson(argStr(args, 0)), true)
            }
        })
        context.setProperty(global, "__lx_deflate", object : JSCallFunction {
            override fun call(args: Array<out Any?>?): Any? {
                return zlibProcess(decodeBytesJson(argStr(args, 0)), false)
            }
        })
    }

    private fun argStr(args: Array<out Any?>?, index: Int): String {
        return args?.getOrNull(index)?.toString() ?: ""
    }

    /** 注入 globalThis.lx 的 JS 垫片：事件收发、Promise 回调桥、utils（buffer/crypto/zlib） */
    private fun evaluateLxShim(context: QuickJSContext) {
        val info = JSONObject().apply {
            put("name", scriptMeta("@name"))
            put("description", scriptMeta("@description"))
            put("version", scriptMeta("@version"))
            put("author", scriptMeta("@author"))
            put("homepage", scriptMeta("@homepage"))
            put("rawScript", scriptContent)
        }.toString()
        val shim = """
(function(){
  function toArr(x) {
    if (x === null || x === undefined) return [];
    if (x && x.__isBuf) {
      var a = [];
      for (var i = 0; i < x.length; i++) a.push(x[i] & 255);
      return a;
    }
    if (typeof x === 'string') return JSON.parse(__lx_string_to_bytes(x, 'utf8'));
    if (typeof ArrayBuffer !== 'undefined' && x instanceof ArrayBuffer) {
      var u = new Uint8Array(x), r = [];
      for (var i = 0; i < u.length; i++) r.push(u[i]);
      return r;
    }
    if (typeof x.length === 'number') {
      var r = [];
      for (var i = 0; i < x.length; i++) r.push(x[i] & 255);
      return r;
    }
    return [];
  }
  function fromArr(a) {
    a = a || [];
    var buf = {
      __isBuf: true,
      length: a.length,
      toString: function(enc) { return __lx_bytes_to_string(JSON.stringify(toArr(this)), enc || 'utf8'); },
      slice: function(s, e) { return fromArr(toArr(this).slice(s, e)); },
      toJSON: function() { return toArr(this); }
    };
    for (var i = 0; i < a.length; i++) buf[i] = a[i] & 255;
    return buf;
  }
  function toBytesJson(x) { return JSON.stringify(toArr(x)); }
  function toBytesJsonOrNull(x) { return (x === null || x === undefined) ? null : toBytesJson(x); }
  globalThis.__lxPending = {};
  globalThis.__lxHandlers = {};
  globalThis.__lxSeq = 0;
  globalThis.lx = {
    version: '2.0.0',
    env: 'mobile',
    currentScriptInfo: $info,
    EVENT_NAMES: { request: 'request', inited: 'inited', updateAlert: 'updateAlert' },
    on: function(ev, handler) {
      if (globalThis.__lxHandlers) globalThis.__lxHandlers[ev] = handler;
    },
    send: function(ev, data) {
      try { __lx_send(String(ev), JSON.stringify(data || {})); } catch (e) {}
    },
    request: function(url, options, callback) {
      var id = 'r' + (++globalThis.__lxSeq);
      globalThis.__lxPending[id] = callback;
      try {
        __lx_request(id, String(url), JSON.stringify(options || {}));
      } catch (e) {
        delete globalThis.__lxPending[id];
        try { if (callback) callback(String(e), null, null); } catch (e2) {}
      }
      return function() { delete globalThis.__lxPending[id]; };
    },
    utils: {
      buffer: {
        from: function(data, enc) {
          if (data && data.__isBuf) return data;
          if (typeof data === 'string') return fromArr(JSON.parse(__lx_string_to_bytes(data, enc || 'utf8')));
          if (typeof ArrayBuffer !== 'undefined' && data instanceof ArrayBuffer) return fromArr(toArr(data));
          if (data && typeof data.length === 'number') return fromArr(toArr(data));
          return fromArr([]);
        },
        bufToString: function(buf, enc) {
          return __lx_bytes_to_string(toBytesJson(buf), enc || 'utf8');
        }
      },
      crypto: {
        md5: function(str) { return __lx_md5(String(str)); },
        aesEncrypt: function(buffer, mode, key, iv) {
          return fromArr(JSON.parse(__lx_aes_encrypt(toBytesJson(buffer), String(mode || 'aes-128-cbc'), toBytesJson(key), toBytesJsonOrNull(iv))));
        },
        rsaEncrypt: function(buffer, key) {
          return fromArr(JSON.parse(__lx_rsa_encrypt(toBytesJson(buffer), String(key))));
        },
        randomBytes: function(size) {
          return fromArr(JSON.parse(__lx_random_bytes(Number(size) || 0)));
        }
      },
      zlib: {
        inflate: function(buffer) {
          return Promise.resolve(fromArr(JSON.parse(__lx_inflate(toBytesJson(buffer)))));
        },
        deflate: function(buffer) {
          return Promise.resolve(fromArr(JSON.parse(__lx_deflate(toBytesJson(buffer)))));
        }
      }
    }
  };
  globalThis.__lxInvoke = function(source, action, infoJson) {
    var h = globalThis.__lxHandlers && globalThis.__lxHandlers['request'];
    if (!h) return Promise.reject(new Error('音源未注册 request 事件'));
    var info = infoJson ? JSON.parse(infoJson) : {};
    return h({ source: source, action: action, info: info });
  };
  globalThis.__lxResolveRequest = function(id, err, respJson) {
    var cb = globalThis.__lxPending && globalThis.__lxPending[id];
    if (globalThis.__lxPending) delete globalThis.__lxPending[id];
    if (!cb) return;
    var resp = respJson ? JSON.parse(respJson) : null;
    try { cb(err || null, resp, resp ? resp.body : null); } catch (e) {}
  };
  try {
    if (typeof console !== 'undefined') {
      var names = ['group', 'groupEnd', 'groupCollapsed', 'table', 'time', 'timeEnd', 'debug'];
      for (var i = 0; i < names.length; i++) {
        if (typeof console[names[i]] !== 'function') console[names[i]] = function() {};
      }
    }
    if (typeof globalThis.btoa === 'undefined') {
      globalThis.btoa = function(s) {
        var a = [];
        for (var i = 0; i < s.length; i++) a.push(s.charCodeAt(i) & 255);
        return __lx_bytes_to_string(JSON.stringify(a), 'base64');
      };
      globalThis.atob = function(s) {
        var a = JSON.parse(__lx_string_to_bytes(String(s), 'base64'));
        var r = '';
        for (var i = 0; i < a.length; i++) r += String.fromCharCode(a[i]);
        return r;
      };
    }
  } catch (e) {}
})();
""".trimIndent()
        try {
            context.evaluate(shim)
        } catch (th: Throwable) {
            LOG.e("echo-music-js shim error: " + th.message)
        }
    }

    private fun scriptMeta(tag: String): String {
        return try {
            val regex = Regex("(?m)^\\s*\\*\\s*" + Regex.escape(tag) + "\\s+(.+)$")
            regex.find(scriptContent)?.groupValues?.getOrNull(1)?.trim() ?: ""
        } catch (th: Throwable) {
            ""
        }
    }

    // ---------------- 落雪 lx.request 实现 ----------------

    private fun lxRequest(id: String, url: String, optionsJson: String) {
        if (destroyed.get()) return
        try {
            val opt = JSONObject(optionsJson)
            val method = opt.optString("method", "GET").uppercase()
            val headers = opt.optJSONObject("headers")
            val builder = Request.Builder().url(url)
            var hasUa = false
            if (headers != null) {
                val keys = headers.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = headers.optString(k)
                    if (k.equals("User-Agent", ignoreCase = true)) hasUa = true
                    builder.header(k, v)
                }
            }
            if (!hasUa) {
                builder.header("User-Agent", "Mozilla/5.0 (Linux; Android 10; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36")
            }
            if (method == "POST" || method == "PUT") {
                val form = opt.optJSONObject("form")
                if (form != null) {
                    val fb = FormBody.Builder()
                    val keys = form.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        fb.add(k, form.optString(k))
                    }
                    if (method == "PUT") builder.put(fb.build()) else builder.post(fb.build())
                } else {
                    val bodyVal = opt.opt("body")
                    val bodyStr = when (bodyVal) {
                        null -> ""
                        is JSONObject -> bodyVal.toString()
                        else -> bodyVal.toString()
                    }
                    val ctUpper = headers?.optString("Content-Type").takeUnless { it.isNullOrBlank() }
                    val ctLower = headers?.optString("content-type").takeUnless { it.isNullOrBlank() }
                    val contentType = ctUpper ?: ctLower ?: "application/json; charset=utf-8"
                    val mediaType = try {
                        MediaType.get(contentType)
                    } catch (th: Throwable) {
                        null
                    }
                    val body = RequestBody.create(mediaType, bodyStr)
                    if (method == "PUT") builder.put(body) else builder.post(body)
                }
            } else {
                builder.get()
            }
            val request = builder.build()
            val client = OkGoHelper.getDefaultClient()
            if (client == null) {
                deliverLxRequest(id, "no http client", null)
                return
            }
            client.newCall(request).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    deliverLxRequest(id, e.message ?: "request failed", null)
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use { resp ->
                            val body = resp.body()?.string() ?: ""
                            val hdrs = JSONObject()
                            val names = resp.headers().names()
                            for (name in names) {
                                hdrs.put(name, resp.headers().get(name) ?: "")
                            }
                            val json = JSONObject()
                                .put("statusCode", resp.code())
                                .put("statusMessage", resp.message())
                                .put("headers", hdrs)
                                .put("body", body)
                            deliverLxRequest(id, null, json.toString())
                        }
                    } catch (th: Throwable) {
                        deliverLxRequest(id, th.message ?: "read body failed", null)
                    }
                }
            })
        } catch (th: Throwable) {
            deliverLxRequest(id, th.message ?: "bad request", null)
        }
    }

    private fun deliverLxRequest(id: String, err: String?, respJson: String?) {
        if (destroyed.get()) return
        try {
            executor.submit(Runnable {
                if (destroyed.get()) return@Runnable
                try {
                    val context = ctx ?: return@Runnable
                    val idArg = JSONObject.quote(id)
                    val errArg = if (err == null) "null" else JSONObject.quote(err)
                    val respArg = if (respJson == null) "null" else JSONObject.quote(respJson)
                    context.evaluate("globalThis.__lxResolveRequest($idArg, $errArg, $respArg)")
                } catch (th: Throwable) {
                    LOG.e("echo-music-js lx callback error: " + th.message)
                }
            })
        } catch (ignored: Throwable) {
        }
    }

    // ---------------- lx.utils 实现 ----------------

    private fun encodeBytesJson(bytes: ByteArray): String {
        val sb = StringBuilder("[")
        for (i in bytes.indices) {
            if (i > 0) sb.append(',')
            sb.append(bytes[i].toInt() and 0xff)
        }
        sb.append(']')
        return sb.toString()
    }

    private fun decodeBytesJson(json: String?): ByteArray {
        if (json.isNullOrBlank()) return ByteArray(0)
        return try {
            val arr = JSONArray(json)
            val out = ByteArray(arr.length())
            for (i in 0 until arr.length()) {
                out[i] = (arr.optInt(i) and 0xff).toByte()
            }
            out
        } catch (th: Throwable) {
            ByteArray(0)
        }
    }

    private fun stringToBytes(str: String, enc: String): ByteArray {
        return try {
            when (enc.lowercase()) {
                "base64" -> Base64.decode(str, Base64.DEFAULT)
                "hex" -> {
                    val out = ByteArray(str.length / 2)
                    for (i in out.indices) {
                        out[i] = str.substring(i * 2, i * 2 + 2).toInt(16).toByte()
                    }
                    out
                }
                "binary", "latin1" -> str.toByteArray(Charsets.ISO_8859_1)
                else -> str.toByteArray(Charsets.UTF_8)
            }
        } catch (th: Throwable) {
            ByteArray(0)
        }
    }

    private fun bytesToString(bytes: ByteArray, enc: String): String {
        return try {
            when (enc.lowercase()) {
                "base64" -> Base64.encodeToString(bytes, Base64.NO_WRAP)
                "hex" -> bytes.joinToString("") { "%02x".format(it) }
                "binary", "latin1" -> String(bytes, Charsets.ISO_8859_1)
                else -> String(bytes, Charsets.UTF_8)
            }
        } catch (th: Throwable) {
            ""
        }
    }

    private fun aesEncrypt(dataJson: String, mode: String, keyJson: String, ivJson: String?): String {
        return try {
            val data = decodeBytesJson(dataJson)
            val key = decodeBytesJson(keyJson)
            val iv = if (ivJson == null) null else decodeBytesJson(ivJson)
            val lower = mode.lowercase()
            val bits = Regex("aes-(\\d+)").find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 128
            val keyLen = bits / 8
            val keyBytes = key.copyOf(keyLen)
            val transformation = when {
                lower.contains("ecb") -> "AES/ECB/PKCS5Padding"
                lower.contains("ctr") -> "AES/CTR/NoPadding"
                lower.contains("cfb") -> "AES/CFB/NoPadding"
                lower.contains("ofb") -> "AES/OFB/NoPadding"
                else -> "AES/CBC/PKCS5Padding"
            }
            val cipher = Cipher.getInstance(transformation)
            val keySpec = SecretKeySpec(keyBytes, "AES")
            if (lower.contains("ecb") || iv == null || iv.isEmpty()) {
                cipher.init(Cipher.ENCRYPT_MODE, keySpec)
            } else {
                val ivBytes = if (iv.size == 16) iv else iv.copyOf(16)
                cipher.init(Cipher.ENCRYPT_MODE, keySpec, IvParameterSpec(ivBytes))
            }
            encodeBytesJson(cipher.doFinal(data))
        } catch (th: Throwable) {
            LOG.e("echo-music-js aes error: " + th.message)
            "[]"
        }
    }

    private fun rsaEncrypt(dataJson: String, keyPem: String): String {
        return try {
            val data = decodeBytesJson(dataJson)
            val cleaned = keyPem
                .replace("\r", "")
                .replace("\n", "")
                .replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "")
                .replace("-----BEGIN RSA PUBLIC KEY-----", "")
                .replace("-----END RSA PUBLIC KEY-----", "")
                .trim()
            val keyBytes = Base64.decode(cleaned, Base64.DEFAULT)
            val pubKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(keyBytes)) as RSAPublicKey
            val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
            cipher.init(Cipher.ENCRYPT_MODE, pubKey)
            val block = pubKey.modulus.bitLength() / 8 - 11
            val out = ByteArrayOutputStream()
            var offset = 0
            while (offset < data.size) {
                val len = minOf(block, data.size - offset)
                out.write(cipher.doFinal(data, offset, len))
                offset += len
            }
            encodeBytesJson(out.toByteArray())
        } catch (th: Throwable) {
            LOG.e("echo-music-js rsa error: " + th.message)
            "[]"
        }
    }

    private fun zlibProcess(data: ByteArray, inflate: Boolean): String {
        return try {
            val out = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            if (inflate) {
                val inflater = Inflater()
                inflater.setInput(data)
                while (!inflater.finished()) {
                    val n = inflater.inflate(buf)
                    if (n > 0) {
                        out.write(buf, 0, n)
                    } else if (inflater.needsInput() || inflater.needsDictionary()) {
                        break
                    }
                }
                inflater.end()
            } else {
                val deflater = Deflater()
                deflater.setInput(data)
                deflater.finish()
                while (!deflater.finished()) {
                    val n = deflater.deflate(buf)
                    if (n > 0) out.write(buf, 0, n) else break
                }
                deflater.end()
            }
            encodeBytesJson(out.toByteArray())
        } catch (th: Throwable) {
            LOG.e("echo-music-js zlib error: " + th.message)
            "[]"
        }
    }

    // ---------------- JS 函数调用 ----------------

    private fun call(func: String, vararg args: Any?): Any? {
        val obj = jsObject ?: return null
        return invokeInternal(func, args) { obj }
    }

    private fun callGlobal(func: String, vararg args: Any?): Any? {
        val context = ctx ?: return null
        return invokeInternal(func, args) { context.getGlobalObject() }
    }

    /**
     * 在 JS 线程调用函数并等待返回（若返回 Promise 则挂 then/catch 等它完成）。
     * 等待放在调用线程而不是 JS 线程，避免 lx.request / setTimeout 回调投递到同一线程时死锁。
     */
    private fun invokeInternal(func: String, args: Array<out Any?>, targetProvider: () -> JSObject?): Any? {
        if (destroyed.get()) return null
        val latch = CountDownLatch(1)
        val value = arrayOfNulls<Any>(1)
        val error = arrayOfNulls<Throwable>(1)
        try {
            executor.submit(Runnable {
                try {
                    val target = targetProvider()
                    if (target == null) {
                        latch.countDown()
                        return@Runnable
                    }
                    val fn = target.getJSFunction(func)
                    if (fn == null) {
                        latch.countDown()
                        return@Runnable
                    }
                    val result = try {
                        fn.call(*args)
                    } finally {
                        fn.release()
                    }
                    if (result is JSObject) {
                        val thenFn = result.getJSFunction("then")
                        if (thenFn != null) {
                            val success = object : JSCallFunction {
                                override fun call(a: Array<out Any?>?): Any? {
                                    value[0] = if (a != null && a.isNotEmpty()) a[0] else null
                                    latch.countDown()
                                    return null
                                }
                            }
                            val failure = object : JSCallFunction {
                                override fun call(a: Array<out Any?>?): Any? {
                                    val msg = if (a != null && a.isNotEmpty() && a[0] != null) a[0].toString() else "js error"
                                    error[0] = Exception(msg)
                                    latch.countDown()
                                    return null
                                }
                            }
                            try {
                                thenFn.call(success)
                                val catchFn = result.getJSFunction("catch")
                                if (catchFn != null) {
                                    catchFn.call(failure)
                                    catchFn.release()
                                }
                            } finally {
                                thenFn.release()
                            }
                            return@Runnable
                        }
                    }
                    value[0] = result
                    latch.countDown()
                } catch (th: Throwable) {
                    error[0] = th
                    latch.countDown()
                }
            })
            if (!latch.await(30, TimeUnit.SECONDS)) {
                LOG.e("echo-music-js call $func timeout")
                return null
            }
        } catch (th: Throwable) {
            LOG.e("echo-music-js call $func error: " + th.message)
            return null
        }
        error[0]?.let { LOG.e("echo-music-js call $func error: " + it.message) }
        return value[0]
    }

    /** 导出式脚本搜索返回结构：{ lyrics:[], list:[{name, id, albumName, artistName, picUrl, duration}], ... } */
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

    /** songUrl 返回结构：{ url: "https://...", size: 0, ... }，或直接返回 url 字符串 */
    private fun parseSongUrl(raw: String): String {
        val trimmed = raw.trim().removeSurrounding("\"")
        if (trimmed.startsWith("http")) return trimmed
        try {
            val obj = JSONObject(raw)
            val url = obj.optString("url", "").trim()
            if (url.startsWith("http")) return url
        } catch (ignored: Throwable) {
        }
        return ""
    }
}
