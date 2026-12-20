package com.github.tvbox.osc.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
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
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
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
    /** 备用线路刚开始低于该速度（约 20KB/s）就切换，避免卡在慢速线路 */
    private const val MIN_SPEED_BYTES_PER_SEC = 20L * 1024
    private const val SLOW_CHECK_AFTER_MS = 6_000L

    /**
     * GitHub 加速前缀：直连失败时按顺序重试。
     * 用法是在原始 URL 前直接拼接，例如 https://ghfast.top/https://github.com/...
     */
    private val MIRROR_PREFIXES = listOf(
        "https://ghfast.top/",
        "https://gh-proxy.com/",
        "https://ghproxy.net/"
    )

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
     * 直连失败按镜像顺序重试；下载完成后校验，失败删除文件并通过 onDone 返回原因。
     */
    fun download(
        context: Context,
        info: Info,
        onProgress: (Int) -> Unit,
        onDone: (File?, String?) -> Unit
    ) {
        val appContext = context.applicationContext
        val dir = appContext.getExternalFilesDir("update") ?: File(appContext.filesDir, "update")
        if (!dir.exists()) dir.mkdirs()
        val fileName = "BlinkBox_${info.version}.apk"
        val urls = ArrayList<String>()
        urls.add(info.apkUrl)
        for (prefix in MIRROR_PREFIXES) urls.add(prefix + info.apkUrl)
        tryDownload(appContext, dir, fileName, urls, 0, info, onProgress, onDone)
    }

    private fun tryDownload(
        context: Context,
        dir: File,
        fileName: String,
        urls: List<String>,
        index: Int,
        info: Info,
        onProgress: (Int) -> Unit,
        onDone: (File?, String?) -> Unit
    ) {
        if (index >= urls.size) {
            onDone(null, "下载失败，请稍后重试")
            return
        }
        File(dir, fileName).delete()
        onProgress(0)
        OkGo.get<File>(urls[index])
            .tag(TAG)
            .execute(object : FileCallback(dir.absolutePath, fileName) {
                override fun downloadProgress(progress: Progress) {
                    onProgress((progress.fraction * 100).toInt().coerceIn(0, 100))
                }

                override fun onSuccess(response: Response<File>) {
                    val file = response.body()
                    if (file == null || !file.exists()) {
                        onDone(null, "下载失败，请稍后重试")
                        return
                    }
                    // 校验比较耗时（52MB 算 SHA-256），放后台线程
                    Thread {
                        val error = verify(context, file, info)
                        mainHandler.post {
                            if (error == null) {
                                onDone(file, null)
                            } else {
                                file.delete()
                                onDone(null, error)
                            }
                        }
                    }.start()
                }

                override fun onError(response: Response<File>) {
                    super.onError(response)
                    // 当前源失败：删掉半截文件，换下一个镜像
                    File(dir, fileName).delete()
                    tryDownload(context, dir, fileName, urls, index + 1, info, onProgress, onDone)
                }
            })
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
