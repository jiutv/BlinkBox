package com.github.tvbox.osc.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.FileProvider
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.lzy.okgo.OkGo
import com.lzy.okgo.callback.StringCallback
import com.lzy.okgo.model.Response
import com.orhanobut.hawk.Hawk
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 在线更新：GitHub Release 检查 + APK 下载 + 校验 + 安装
 *
 * 版本判定优先用 Release 说明里的 VersionCode（对应 build.gradle 的 1000 + buildNumber），
 * 老版本 Release 没有该字段时回退到版本号（x.y.z）逐段比较。
 *
 * 下载后会做四道校验，全部通过才允许安装：
 * 文件大小 → SHA-256（Release asset digest） → 包名/签名与当前版本一致 → versionCode 必须提高。
 */
object AppUpdate {

    private const val API_URL = "https://api.github.com/repos/jiutv/BlinkBox/releases/latest"
    private const val TAG = "app_update"
    private const val CHECK_INTERVAL_MS = 24 * 60 * 60 * 1000L
    private const val HAWK_LAST_CHECK = "app_update_last_check"
    private const val MAX_APK_BYTES = 250L * 1024 * 1024

    /**
     * GitHub 加速前缀：用法是在原始 URL 前直接拼接。
     * 下载时会并行探测各线路速度，优先用最快的镜像，官方直连作为兜底。
     */
    private val MIRROR_PREFIXES = listOf(
        "https://ghfast.top/",
        "https://gh-proxy.com/",
        "https://ghproxy.net/",
        "https://mirror.ghproxy.com/",
        "https://ghproxy.cc/",
        "https://gh.llkk.cc/"
    )

    private val probeClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(7, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private class Outcome(val file: File?, val error: String?, val fatal: Boolean)

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    data class Info(
        val version: String,
        val versionCode: Int,
        val notes: String,
        val apkUrl: String,
        val sha256: String,
        val size: Long
    )

    sealed class Result {
        data class NewVersion(val info: Info) : Result()
        object Latest : Result()
        data class Failed(val message: String) : Result()
    }

    fun currentVersionCode(context: Context): Int = try {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).versionCode
    } catch (ignored: Throwable) {
        -1
    }

    fun currentVersionName(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    } catch (ignored: Throwable) {
        ""
    }

    /** 手动检查更新，回调在主线程；直连失败自动走加速镜像 */
    fun check(context: Context, onResult: (Result) -> Unit) {
        requestApi(context, API_URL, 0, onResult)
    }

    private fun requestApi(context: Context, url: String, index: Int, onResult: (Result) -> Unit) {
        OkGo.get<String>(url)
            .tag(TAG)
            .headers("Accept", "application/vnd.github+json")
            .execute(object : StringCallback() {
                override fun onSuccess(response: Response<String>) {
                    val info = parse(response.body().orEmpty())
                    when {
                        info == null -> onResult(Result.Failed("解析更新信息失败"))
                        isNewer(context, info) -> onResult(Result.NewVersion(info))
                        else -> onResult(Result.Latest)
                    }
                }

                override fun onError(response: Response<String>) {
                    if (index < MIRROR_PREFIXES.size) {
                        requestApi(context, MIRROR_PREFIXES[index] + API_URL, index + 1, onResult)
                    } else {
                        onResult(Result.Failed(response.exception?.message ?: "网络错误"))
                    }
                }
            })
    }

    /** 启动时静默检查：24 小时内只查一次，仅发现新版本才回调 */
    fun checkSilently(context: Context, onNewVersion: (Info) -> Unit) {
        val now = System.currentTimeMillis()
        val last = Hawk.get(HAWK_LAST_CHECK, 0L)
        if (now - last < CHECK_INTERVAL_MS) return
        Hawk.put(HAWK_LAST_CHECK, now)
        check(context) { result ->
            if (result is Result.NewVersion) onNewVersion(result.info)
        }
    }

    /**
     * 下载 APK，回调在主线程。
     * 并行探测镜像速度后选最快线路下载，线路卡顿/过慢会自动切换下一个；
     * 下载完成后校验，校验/网络失败自动换线重试，致命错误（签名/版本）直接返回。
     */
    fun download(
        context: Context,
        info: Info,
        onProgress: (Int) -> Unit,
        onDone: (File?, String?) -> Unit,
        onStatus: (String) -> Unit = {}
    ) {
        val appContext = context.applicationContext
        val dir = appContext.getExternalFilesDir("update") ?: File(appContext.filesDir, "update")
        if (!dir.exists()) dir.mkdirs()
        val fileName = "BlinkBox_${info.version}.apk"
        mainHandler.post {
            onProgress(0)
            onStatus("正在探测最快下载线路…")
        }
        Thread {
            val urls = ArrayList<String>()
            for (prefix in MIRROR_PREFIXES) urls.add(prefix + info.apkUrl)
            urls.add(info.apkUrl)
            val ordered = rankUrls(urls)
            var lastError = "下载失败，请稍后重试"
            for ((index, url) in ordered.withIndex()) {
                val label = if (url == info.apkUrl) "官方线路" else "加速线路"
                mainHandler.post {
                    if (index > 0) onProgress(0)
                    onStatus(
                        if (index == 0) "正在连接最快线路…"
                        else "当前线路较慢，切换线路（${index + 1}/${ordered.size}）…"
                    )
                }
                val outcome = downloadFrom(
                    appContext, dir, fileName, url, info,
                    index < ordered.lastIndex, onProgress, onStatus, label
                )
                if (outcome.error == null && outcome.file != null) {
                    mainHandler.post { onDone(outcome.file, null) }
                    return@Thread
                }
                val err = outcome.error ?: "下载失败，请稍后重试"
                if (outcome.fatal) {
                    mainHandler.post { onDone(null, err) }
                    return@Thread
                }
                lastError = err
                File(dir, fileName).delete()
            }
            mainHandler.post { onDone(null, lastError) }
        }.start()
    }

    /** 并行探测各线路首包速度，返回按速度排好序的线路列表（失败的排在最后兜底） */
    private fun rankUrls(urls: List<String>): List<String> {
        if (urls.size <= 1) return urls
        val pool = Executors.newFixedThreadPool(urls.size) { r ->
            Thread(r).apply { isDaemon = true }
        }
        val completion = ExecutorCompletionService<Pair<String, Long>>(pool)
        urls.forEach { url -> completion.submit(Callable { probeUrl(url) }) }
        val ranked = ArrayList<Pair<String, Long>>()
        var completed = 0
        val deadline = System.currentTimeMillis() + 9000L
        try {
            while (completed < urls.size) {
                val remain = deadline - System.currentTimeMillis()
                if (remain <= 0) break
                val future = completion.poll(remain, TimeUnit.MILLISECONDS) ?: break
                completed++
                try {
                    val result = future.get()
                    if (result.second >= 0) ranked.add(result)
                } catch (ignored: Throwable) {
                }
                if (ranked.isNotEmpty()) {
                    // 已经有一条可用线路，最多再等 1.5 秒，看有没有更快的，避免被慢线路拖住
                    val extraEnd = System.currentTimeMillis() + 1500L
                    while (completed < urls.size) {
                        val remainExtra = extraEnd - System.currentTimeMillis()
                        if (remainExtra <= 0) break
                        val more = completion.poll(remainExtra, TimeUnit.MILLISECONDS) ?: break
                        completed++
                        try {
                            val result = more.get()
                            if (result.second >= 0) ranked.add(result)
                        } catch (ignored: Throwable) {
                        }
                    }
                    break
                }
            }
        } catch (ignored: Throwable) {
        } finally {
            pool.shutdownNow()
        }
        ranked.sortBy { it.second }
        val ordered = ArrayList<String>(urls.size)
        ranked.forEach { ordered.add(it.first) }
        urls.forEach { if (!ordered.contains(it)) ordered.add(it) }
        return ordered
    }

    /**
     * 读取一段数据测量线路实际吞吐速度（扣掉握手/重定向延迟），
     * 返回 (url, 每 MB 数据传输耗时毫秒)，越小越快；失败返回 -1。
     * 之前只测 48KB 首包耗时，容易选到“首包快但持续下载很慢”的线路。
     */
    private fun probeUrl(url: String): Pair<String, Long> {
        val call = probeClient.newCall(
            Request.Builder()
                .url(url)
                .header("User-Agent", "BlinkBox-Update")
                .header("Accept", "application/octet-stream")
                .build()
        )
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) return url to -1L
                val body = response.body() ?: return url to -1L
                val input = body.byteStream()
                val buffer = ByteArray(32 * 1024)
                var got = 0
                val maxBytes = 256 * 1024
                val dataStart = SystemClock.elapsedRealtime()
                while (got < maxBytes) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    got += read
                }
                if (got < 32 * 1024) return url to -1L
                val dataMs = (SystemClock.elapsedRealtime() - dataStart).coerceAtLeast(16L)
                val msPerMb = (dataMs.toDouble() * 1024.0 * 1024.0 / got).toLong().coerceAtLeast(1L)
                return url to msPerMb
            }
        } catch (ignored: Throwable) {
            return url to -1L
        } finally {
            try {
                call.cancel()
            } catch (ignored: Throwable) {
            }
        }
    }

    /** 从单条线路下载并校验；过慢/卡住时及时中止换线 */
    private fun downloadFrom(
        context: Context,
        dir: File,
        fileName: String,
        url: String,
        info: Info,
        abortOnSlow: Boolean,
        onProgress: (Int) -> Unit,
        onStatus: (String) -> Unit,
        label: String
    ): Outcome {
        val target = File(dir, fileName)
        if (target.exists()) target.delete()
        var contentLength = 0L
        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "BlinkBox-Update")
                .header("Accept", "application/octet-stream")
                .build()
            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return Outcome(null, "HTTP ${response.code()}", false)
                }
                val body = response.body() ?: return Outcome(null, "响应为空", false)
                contentLength = body.contentLength().takeIf { it > 0L } ?: info.size
                if (contentLength > MAX_APK_BYTES) {
                    return Outcome(null, "安装包体积异常", false)
                }
                var written = 0L
                var lastPercent = -1
                var lastReportAt = 0L
                val startAt = SystemClock.elapsedRealtime()
                var windowStartAt = startAt
                var windowStartBytes = 0L
                val buffer = ByteArray(64 * 1024)
                body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            written += read
                            if (written > MAX_APK_BYTES) {
                                return Outcome(null, "安装包体积异常", false)
                            }
                            val now = SystemClock.elapsedRealtime()
                            val elapsed = (now - startAt).coerceAtLeast(1L)
                            // 前 6 秒收不到 300KB：说明线路基本不可用，直接换下一线路
                            if (abortOnSlow && elapsed >= 6000L && written < 300 * 1024L) {
                                return Outcome(null, "当前线路速度过慢", false)
                            }
                            // 下载中持续低于 20KB/s 也换线，避免几十 KB 卡半天
                            if (abortOnSlow && elapsed >= 12000L && written * 1000L / elapsed < 20 * 1024L) {
                                return Outcome(null, "当前线路速度过慢", false)
                            }
                            val percent = if (contentLength > 0L) {
                                ((written * 100L) / contentLength).toInt().coerceIn(0, 100)
                            } else {
                                0
                            }
                            // 每 2 秒统计一次实时速度：首包快但持续下载很慢（如几十 KB/s）时及早换线
                            if (now - windowStartAt >= 2000L) {
                                val windowMs = (now - windowStartAt).coerceAtLeast(1L)
                                val windowSpeed = (written - windowStartBytes) * 1000L / windowMs
                                windowStartAt = now
                                windowStartBytes = written
                                if (abortOnSlow && elapsed >= 5000L && elapsed <= 30000L &&
                                    percent < 30 && windowSpeed < 128L * 1024L) {
                                    return Outcome(null, "当前线路速度过慢", false)
                                }
                            }
                            if (percent != lastPercent || now - lastReportAt >= 500L) {
                                lastPercent = percent
                                lastReportAt = now
                                val speed = written * 1000L / elapsed
                                val speedText = formatSpeed(speed)
                                val text = if (percent > 0) {
                                    "$label · $percent% · $speedText"
                                } else {
                                    "$label · 已接收 ${written / 1024}KB · $speedText"
                                }
                                mainHandler.post {
                                    onProgress(percent)
                                    onStatus(text)
                                }
                            }
                        }
                    }
                }
                if (contentLength > 0L && written != contentLength) {
                    return Outcome(null, "下载不完整", false)
                }
            }
        } catch (e: Throwable) {
            return Outcome(null, e.message ?: "网络错误", false)
        }
        // 校验在后台线程进行（APK 约 60MB，SHA-256 需要一点时间）
        val verifyError = verify(context, target, info)
        if (verifyError == null) return Outcome(target, null, false)
        return Outcome(null, verifyError, isFatalVerifyError(verifyError))
    }

    private fun formatSpeed(bytesPerSecond: Long): String = when {
        bytesPerSecond >= 1024L * 1024L -> String.format(
            Locale.US, "%.1fMB/s", bytesPerSecond / (1024.0 * 1024.0)
        )
        bytesPerSecond >= 1024L -> String.format(
            Locale.US, "%.0fKB/s", bytesPerSecond / 1024.0
        )
        else -> "${bytesPerSecond}B/s"
    }

    /** 签名/包名/版本号错误属于致命错误，重试其他线路也没用；其余（大小/SHA/非 APK）可换线重试 */
    private fun isFatalVerifyError(message: String): Boolean {
        return message.contains("签名") ||
            message.contains("标识") ||
            message.contains("版本号") ||
            message.contains("无法读取当前版本")
    }

    /** 安装包校验，返回 null 表示通过 */
    private fun verify(context: Context, file: File, info: Info): String? {
        if (!file.exists() || file.length() <= 0L) return "安装包为空，请重试"
        if (file.length() > MAX_APK_BYTES) return "安装包体积异常"
        if (info.size > 0L && file.length() != info.size) return "安装包大小与发布信息不一致"
        if (info.sha256.isNotEmpty()) {
            val actual = sha256(file) ?: return "安装包校验失败"
            if (!actual.equals(info.sha256, ignoreCase = true)) return "安装包校验失败，请重试"
        }
        return verifyApk(context, file)
    }

    @Suppress("DEPRECATION")
    private fun verifyApk(context: Context, apk: File): String? {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val candidate = pm.getPackageArchiveInfo(apk.absolutePath, flags) ?: return "不是有效的安装包"
        if (candidate.packageName != context.packageName) return "安装包应用标识不一致"
        val installed = try {
            pm.getPackageInfo(context.packageName, flags)
        } catch (ignored: Throwable) {
            return "无法读取当前版本信息"
        }
        val incoming = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            candidate.signingInfo?.apkContentsSigners
        } else {
            candidate.signatures
        }
        val current = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            installed.signingInfo?.apkContentsSigners
        } else {
            installed.signatures
        }
        if (incoming.isNullOrEmpty() || current.isNullOrEmpty()) return "无法校验安装包签名"
        if (incoming.map { it.toCharsString() }.toSet() != current.map { it.toCharsString() }.toSet()) {
            return "安装包签名与当前版本不一致，已取消安装"
        }
        val incomingCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            candidate.longVersionCode
        } else {
            candidate.versionCode.toLong()
        }
        val currentCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            installed.longVersionCode
        } else {
            installed.versionCode.toLong()
        }
        if (incomingCode <= currentCode) return "安装包版本号没有提高"
        return null
    }

    private fun sha256(file: File): String? = try {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val length = input.read(buffer)
                if (length < 0) break
                digest.update(buffer, 0, length)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    } catch (ignored: Throwable) {
        null
    }

    /** 调起系统安装器 */
    fun install(context: Context, file: File) {
        try {
            val intent = Intent(Intent.ACTION_VIEW)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
            } else {
                Uri.fromFile(file)
            }
            intent.setDataAndType(uri, "application/vnd.android.package-archive")
            context.startActivity(intent)
        } catch (ignored: Throwable) {
        }
    }

    private fun parse(body: String): Info? = try {
        val json = JsonParser.parseString(body).asJsonObject
        // latest 接口本身不会返回 draft/prerelease，这里只是兜底
        if (json.bool("draft") || json.bool("prerelease")) {
            null
        } else {
            val tag = json.string("tag_name").trim()
            val notes = json.string("body")
            val remoteCode = Regex("(?im)^\\s*VersionCode:\\s*(\\d+)")
                .find(notes)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            var apkUrl = ""
            var sha256 = ""
            var size = 0L
            val assets = json.get("assets")
            if (assets != null && assets.isJsonArray) {
                for (element in assets.asJsonArray) {
                    val obj = element.asJsonObject
                    val name = obj.string("name")
                    if (!name.endsWith(".apk", ignoreCase = true)) continue
                    val url = obj.string("browser_download_url")
                    if (url.isEmpty()) continue
                    val universal = name.contains("universal", ignoreCase = true)
                    // 优先 universal 包，否则取第一个 apk
                    if (apkUrl.isEmpty() || universal) {
                        apkUrl = url
                        sha256 = obj.string("digest")
                            .substringAfter("sha256:", "")
                            .takeIf { it.length == 64 } ?: ""
                        size = obj.long("size")
                    }
                    if (universal) break
                }
            }
            if (apkUrl.isEmpty()) {
                null
            } else {
                Info(
                    version = tag.removePrefix("v").removePrefix("V").ifEmpty { "未知" },
                    versionCode = remoteCode,
                    notes = notes,
                    apkUrl = apkUrl,
                    sha256 = sha256,
                    size = size
                )
            }
        }
    } catch (ignored: Throwable) {
        null
    }

    private fun isNewer(context: Context, info: Info): Boolean {
        val localCode = currentVersionCode(context)
        if (info.versionCode > 0 && localCode > 0) return info.versionCode > localCode
        return compareVersion(info.version, currentVersionName(context)) > 0
    }

    private fun compareVersion(remote: String, local: String): Int {
        val a = remote.split(".").mapNotNull { it.trim().toIntOrNull() }
        val b = local.split(".").mapNotNull { it.trim().toIntOrNull() }
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x - y
        }
        return 0
    }

    private fun JsonObject.string(name: String): String {
        val element = get(name) ?: return ""
        if (element.isJsonNull) return ""
        return try {
            element.asString
        } catch (ignored: Throwable) {
            ""
        }
    }

    private fun JsonObject.long(name: String): Long {
        val element = get(name) ?: return 0L
        if (element.isJsonNull) return 0L
        return try {
            element.asLong
        } catch (ignored: Throwable) {
            0L
        }
    }

    private fun JsonObject.bool(name: String): Boolean {
        val element = get(name) ?: return false
        if (element.isJsonNull) return false
        return try {
            element.asBoolean
        } catch (ignored: Throwable) {
            false
        }
    }
}
