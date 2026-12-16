package com.github.tvbox.osc.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.google.gson.JsonParser
import com.lzy.okgo.OkGo
import com.lzy.okgo.callback.FileCallback
import com.lzy.okgo.callback.StringCallback
import com.lzy.okgo.model.Progress
import com.lzy.okgo.model.Response
import com.orhanobut.hawk.Hawk
import java.io.File

/**
 * 在线更新：GitHub Release 检查 + APK 下载 + 安装
 *
 * 版本判定优先用 Release 说明里的 VersionCode（对应 build.gradle 的 1000 + buildNumber），
 * 老版本 Release 没有该字段时回退到版本号（x.y.z）逐段比较。
 */
object AppUpdate {

    private const val API_URL = "https://api.github.com/repos/jiutv/BlinkBox/releases/latest"
    private const val TAG = "app_update"
    private const val CHECK_INTERVAL_MS = 24 * 60 * 60 * 1000L
    private const val HAWK_LAST_CHECK = "app_update_last_check"

    /**
     * GitHub 加速前缀：直连失败时按顺序重试。
     * 用法是在原始 URL 前直接拼接，例如 https://ghfast.top/https://github.com/...
     */
    private val MIRROR_PREFIXES = listOf(
        "https://ghfast.top/",
        "https://gh-proxy.com/",
        "https://ghproxy.net/"
    )

    data class Info(
        val version: String,
        val versionCode: Int,
        val notes: String,
        val apkUrl: String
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

    /** 下载 APK，回调在主线程；直连失败按镜像顺序重试，全部失败 onDone(null) */
    fun download(context: Context, info: Info, onProgress: (Int) -> Unit, onDone: (File?) -> Unit) {
        val dir = context.getExternalFilesDir("update") ?: File(context.filesDir, "update")
        if (!dir.exists()) dir.mkdirs()
        val fileName = "BlinkBox_${info.version}.apk"
        val urls = ArrayList<String>()
        urls.add(info.apkUrl)
        for (prefix in MIRROR_PREFIXES) urls.add(prefix + info.apkUrl)
        tryDownload(dir, fileName, urls, 0, onProgress, onDone)
    }

    private fun tryDownload(
        dir: File,
        fileName: String,
        urls: List<String>,
        index: Int,
        onProgress: (Int) -> Unit,
        onDone: (File?) -> Unit
    ) {
        if (index >= urls.size) {
            onDone(null)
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
                    onDone(response.body())
                }

                override fun onError(response: Response<File>) {
                    super.onError(response)
                    // 当前源失败：删掉半截文件，换下一个镜像
                    File(dir, fileName).delete()
                    tryDownload(dir, fileName, urls, index + 1, onProgress, onDone)
                }
            })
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
        val tag = json.get("tag_name")?.asString.orEmpty().trim()
        val notes = json.get("body")?.asString.orEmpty()
        val remoteCode = Regex("(?im)^\\s*VersionCode:\\s*(\\d+)")
            .find(notes)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        var apkUrl = ""
        val assets = json.getAsJsonArray("assets")
        if (assets != null) {
            for (element in assets) {
                val obj = element.asJsonObject
                val name = obj.get("name")?.asString.orEmpty()
                if (!name.endsWith(".apk", ignoreCase = true)) continue
                val url = obj.get("browser_download_url")?.asString.orEmpty()
                if (url.isEmpty()) continue
                // 优先 universal 包，否则取第一个 apk
                if (apkUrl.isEmpty() || name.contains("universal", ignoreCase = true)) {
                    apkUrl = url
                }
                if (name.contains("universal", ignoreCase = true)) break
            }
        }
        if (apkUrl.isEmpty()) {
            null
        } else {
            Info(
                version = tag.removePrefix("v").removePrefix("V").ifEmpty { "未知" },
                versionCode = remoteCode,
                notes = notes,
                apkUrl = apkUrl
            )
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
}
