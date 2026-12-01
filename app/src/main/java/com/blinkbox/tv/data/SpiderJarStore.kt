package com.blinkbox.tv.data

import android.content.Context
import com.blinkbox.tv.model.SiteConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Spider JAR 下载与缓存。JAR 只保存在应用私有目录，由 :spider 进程加载。
 */
class SpiderJarStore(
    private val context: Context,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build(),
) {

    suspend fun ensure(site: SiteConfig): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = site.jar?.trim().orEmpty()
            if (raw.isBlank()) error("站点没有配置 JAR 地址")
            if (!raw.startsWith("http", true)) {
                val local = File(raw.removePrefix("file://"))
                require(local.exists() && local.length() > 0L) { "本地 JAR 不存在" }
                return@runCatching local.absolutePath
            }

            val dir = File(context.filesDir, "spider").apply { mkdirs() }
            val target = File(dir, "spider-${raw.hashCode()}.jar")
            if (target.exists() && target.length() > 0L) {
                return@runCatching target.absolutePath
            }

            val request = Request.Builder()
                .url(raw)
                .header("User-Agent", "BlinkBox/1.0 (Android TV)")
                .build()
            Diagnostics.log("spider", "JAR 下载 ${displayUrl(raw)}")
            val temp = File(dir, target.name + ".tmp")
            client.newCall(request).execute().use { response ->
                check(response.isSuccessful) {
                    "JAR 下载失败：HTTP ${response.code}（${displayUrl(raw)}）"
                }
                val body = response.body ?: error("JAR 响应为空")
                check(body.contentLength() in -1L..MAX_BYTES) { "JAR 体积过大" }
                temp.outputStream().use { output ->
                    body.byteStream().use { input -> input.copyTo(output) }
                }
            }
            if (temp.length() <= 0L) {
                temp.delete()
                error("JAR 下载为空")
            }
            if (target.exists()) target.delete()
            check(temp.renameTo(target)) { "JAR 缓存失败" }
            target.absolutePath
        }
    }

    private companion object {
        const val MAX_BYTES = 30L * 1024 * 1024

        fun displayUrl(url: String): String = url.substringBefore('?').take(180)
    }
}
