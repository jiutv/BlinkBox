package com.blinkbox.tv.spider.js

import android.content.Context
import android.text.TextUtils
import android.util.Log
import com.blinkbox.tv.data.DohResolver
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

/** QuickJS 运行时依赖的最小兼容层（参考 AVBox 的 util/net/io 实现）。 */

object AppLog {
    fun d(vararg args: Any?) = write("D", args)
    fun i(vararg args: Any?) = write("I", args)
    fun w(vararg args: Any?) = write("W", args)
    fun e(vararg args: Any?) = write("E", args)

    private fun write(level: String, args: Array<out Any?>) {
        val message = args.joinToString(" ") { it?.toString().orEmpty() }
        if (message.isBlank()) return
        runCatching { Log.println(levelToPriority(level), "BlinkJS", message) }
    }

    private fun levelToPriority(level: String): Int = when (level) {
        "D" -> Log.DEBUG
        "W" -> Log.WARN
        "E" -> Log.ERROR
        else -> Log.INFO
    }
}

object RegexUtils {
    private val cache = ConcurrentHashMap<String, Pattern>()

    @JvmStatic
    fun getPattern(regex: String): Pattern = getPattern(regex, 0)

    @JvmStatic
    fun getPattern(regex: String, flag: Int): Pattern =
        cache.getOrPut("$flag:$regex") { Pattern.compile(regex, flag) }
}

object StringUtils {
    @JvmStatic
    fun isEmpty(text: String?): Boolean = TextUtils.isEmpty(text)

    @JvmStatic
    fun isNotEmpty(text: String?): Boolean = !TextUtils.isEmpty(text)
}

object MD5 {
    @JvmStatic
    fun encode(source: String): String = digest(source.toByteArray(), "MD5")

    @JvmStatic
    fun string2MD5(source: String?): String? =
        source?.takeIf { it.isNotEmpty() }?.let { digest(it.toByteArray(), "MD5") }

    @JvmStatic
    fun fileMd5(file: File): String {
        val md = MessageDigest.getInstance("MD5")
        file.inputStream().use { input ->
            val buffer = ByteArray(4096)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                md.update(buffer, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun digest(bytes: ByteArray, algorithm: String): String =
        MessageDigest.getInstance(algorithm).digest(bytes).joinToString("") { "%02x".format(it) }
}

object UserAgentPool {
    private val agents = listOf(
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36",
        "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1",
        "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/118.0.0.0 Mobile Safari/537.36",
        "okhttp/4.12.0",
    )

    fun random(): String = agents.random()
}

object LanguageManager {
    fun isTraditional(): Boolean = false
}

/** 轻量 KV：JS 的 local 存储，进程内有效。 */
object KV {
    private val map = ConcurrentHashMap<String, String>()

    @JvmStatic
    fun get(key: String, default: String): String = map[key] ?: default

    @JvmStatic
    fun put(key: String, value: String) {
        map[key] = value
    }

    @JvmStatic
    fun delete(key: String) {
        map.remove(key)
    }
}

object AppContextHolder {
    @Volatile
    private var app: Context? = null

    fun init(context: Context) {
        app = context.applicationContext
    }

    fun context(): Context? = app
}

object ProxyHeaderPolicy {
    private val forwardable = setOf(
        "content-range",
        "accept-ranges",
        "content-length",
        "content-encoding",
        "cache-control",
    )

    fun filter(headers: Map<String, String>): Map<String, String> {
        if (headers.isEmpty()) return emptyMap()
        return headers.filterKeys { it.lowercase() in forwardable }
    }
}

object HttpClients {
    const val DEFAULT_MILLISECONDS = 10_000L

    val defaultClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(DohResolver)
            .connectTimeout(DEFAULT_MILLISECONDS, TimeUnit.MILLISECONDS)
            .readTimeout(DEFAULT_MILLISECONDS, TimeUnit.MILLISECONDS)
            .writeTimeout(DEFAULT_MILLISECONDS, TimeUnit.MILLISECONDS)
            .build()
    }

    val noRedirectClient: OkHttpClient by lazy {
        defaultClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
}

object Http {
    fun getString(url: String, headers: Map<String, String>? = null): String {
        val builder = Request.Builder().url(url)
            .header("User-Agent", "okhttp/4.12.0")
        headers?.forEach { (key, value) -> builder.header(key, value) }
        HttpClients.defaultClient.newCall(builder.build()).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            return response.body?.string().orEmpty()
        }
    }

    fun bytes(url: String): ByteArray {
        val request = Request.Builder().url(url)
            .header("User-Agent", "okhttp/4.12.0")
            .build()
        HttpClients.defaultClient.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            return response.body?.bytes() ?: ByteArray(0)
        }
    }
}

object FileUtils {

    private val urlJoin = Regex("^http.*\\.(js|txt|json)", RegexOption.IGNORE_CASE)

    private fun cacheDir(): File =
        File(AppContextHolder.context()?.cacheDir ?: File(System.getProperty("java.io.tmpdir")), "jsmodules")

    private fun cacheFile(name: String): File = File(cacheDir(), MD5.encode(name) + ".cache")

    @JvmStatic
    fun loadModule(name: String): String? {
        return try {
            val normalized = when {
                name.contains("gbk.js") -> "gbk.js"
                name.contains("模板.js") -> "模板.js"
                name.contains("cat.js") -> "cat.js"
                else -> name
            }
            when {
                urlJoin.containsMatchIn(normalized) -> loadRemote(normalized)
                normalized.startsWith("assets://") -> readAsset(normalized.substring(9))
                isAssetFile(normalized, "js/lib") -> readAsset("js/lib/$normalized")
                normalized.startsWith("file://") -> {
                    val path = normalized.removePrefix("file://").trimStart('/')
                    File("/$path").takeIf { it.exists() }?.readText()
                }
                normalized.startsWith("clan://localhost/") -> {
                    val path = android.os.Environment.getExternalStorageDirectory().absolutePath + "/" +
                        normalized.removePrefix("clan://localhost/").trimStart('/')
                    File(path).takeIf { it.exists() }?.readText()
                }
                normalized.startsWith("clan://") -> {
                    val rest = normalized.removePrefix("clan://")
                    val slash = rest.indexOf('/')
                    if (slash > 0) {
                        Http.getString("http://${rest.substring(0, slash)}/file/${rest.substring(slash + 1)}")
                    } else {
                        null
                    }
                }
                else -> null
            }
        } catch (error: Throwable) {
            AppLog.e("FileUtils", error)
            null
        }
    }

    private fun loadRemote(url: String): String? {
        val file = cacheFile(url)
        try {
            if (file.exists() && !isWeekAgo(file)) {
                val json = JSONObject(file.readText())
                if (json.optLong("expires") > System.currentTimeMillis() / 1000) {
                    return json.optString("data")
                }
            }
        } catch (_: Throwable) {
            // 缓存损坏，重新下载
        }
        var lastError: Throwable? = null
        var data: String? = null
        for (candidate in listOf(url) + mirrorUrls(url)) {
            try {
                val text = Http.getString(candidate)
                if (looksLikeScript(text)) {
                    data = text
                    break
                }
                lastError = IllegalStateException("返回内容不是 JS：${text.take(40)}")
            } catch (error: Throwable) {
                lastError = error
            }
        }
        if (data == null) throw lastError ?: IllegalStateException("下载失败")
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(
                JSONObject().apply {
                    put("expires", System.currentTimeMillis() / 1000 + 604800)
                    put("data", data)
                }.toString(),
            )
        }
        return data
    }

    private fun looksLikeScript(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val trimmed = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        if (trimmed.isEmpty()) return false
        val lower = trimmed.lowercase()
        return !trimmed.startsWith("<") &&
            !lower.startsWith("404") &&
            !lower.startsWith("not found") &&
            !lower.startsWith("{\"code\":404")
    }

    /** GitHub 原始地址被墙时的镜像回退。 */
    private fun mirrorUrls(url: String): List<String> {
        if (!url.startsWith("http", ignoreCase = true)) return emptyList()
        val isGithub = url.contains("raw.githubusercontent.com") || url.contains("github.com")
        val isGitee = url.contains("gitee.com") || url.contains("giteeusercontent.com")
        if (!isGithub && !isGitee) return emptyList()
        return buildList {
            if (isGithub) {
                add("https://ghfast.top/$url")
                add("https://gh-proxy.com/$url")
                add("https://ghproxy.net/$url")
                if (url.contains("raw.githubusercontent.com")) {
                    add(url.replace("raw.githubusercontent.com", "raw.gitmirror.com"))
                }
            }
            if (isGitee && url.contains("raw.giteeusercontent.com")) {
                add(url.replace("raw.giteeusercontent.com", "gitee.com"))
            }
        }
    }

    private fun readAsset(name: String): String? {
        val context = AppContextHolder.context() ?: return null
        return runCatching {
            context.assets.open(name).bufferedReader().use { it.readText() }
        }.getOrNull()
    }

    private fun isAssetFile(name: String, dir: String): Boolean {
        val context = AppContextHolder.context() ?: return false
        return runCatching { context.assets.list(dir)?.contains(name) == true }.getOrDefault(false)
    }

    @JvmStatic
    fun setCacheByte(name: String, data: ByteArray) {
        // JS 字节码缓存为可选优化，当前直接使用源码编译
    }

    @JvmStatic
    fun isWeekAgo(file: File): Boolean {
        val week = 3L * 24 * 60 * 60 * 1000
        return System.currentTimeMillis() - file.lastModified() > week
    }

    @JvmStatic
    fun cachePath(): String = cacheDir().absolutePath
}
