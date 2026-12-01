package com.blinkbox.tv.data

import android.content.Context
import com.blinkbox.tv.model.JarHandle
import com.blinkbox.tv.model.JarSource
import com.blinkbox.tv.model.JarSpec
import com.blinkbox.tv.model.SiteConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * JAR 的唯一落盘入口。
 *
 * 职责：解析声明、下载、校验、原子替换、缓存元数据。
 * 不加载任何 JAR 类，也不依赖 :spider 进程。
 */
class JarStore(
    private val context: Context,
    private val client: OkHttpClient = defaultClient(),
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private val locks = ConcurrentHashMap<String, Mutex>()
    private val blockedUntil = ConcurrentHashMap<String, Long>()

    suspend fun ensure(site: SiteConfig): Result<JarHandle> = ensure(site.jar)

    suspend fun ensure(raw: String?): Result<JarHandle> = withContext(Dispatchers.IO) {
        runCatching {
            val spec = JarSourceResolver.resolve(raw).getOrThrow()
            when (spec.source) {
                JarSource.LOCAL -> local(spec)
                JarSource.ASSET -> asset(spec)
                JarSource.REMOTE -> remote(spec)
            }
        }
    }

    private fun local(spec: JarSpec): JarHandle {
        val file = File(spec.location.removePrefix("file://"))
        if (!file.isFile || file.length() <= 0L) {
            throw JarStoreError.Missing("本地 JAR 不存在：${file.name}")
        }
        return file.toHandle()
    }

    private fun asset(spec: JarSpec): JarHandle {
        val name = spec.location.substringAfter("://").trim('/')
        if (name.isBlank()) throw JarStoreError.Missing("JAR 资源名为空")
        val target = File(dir, "asset-${digest(name).take(20)}.jar")
        if (!target.isFile || target.length() <= 0L) {
            val temp = File(target.path + ".tmp")
            try {
                context.assets.open(name).use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                }
                replace(temp, target)
            } finally {
                if (temp.exists()) temp.delete()
            }
        }
        return target.toHandle()
    }

    private suspend fun remote(spec: JarSpec): JarHandle {
        val blocked = blockedUntil[spec.raw] ?: 0L
        if (clock() < blocked) {
            throw JarStoreError.Network("JAR 最近一次下载失败，请稍后重试")
        }
        return locks.getOrPut(spec.raw) { Mutex() }.withLock {
            try {
                remoteLocked(spec)
            } catch (error: Throwable) {
                if (error is JarStoreError.Http) {
                    blockedUntil[spec.raw] = clock() + NEGATIVE_TTL_MS
                }
                throw error
            }
        }
    }

    private fun remoteLocked(spec: JarSpec): JarHandle {
        val target = File(dir, "spider-${digest(spec.location).take(20)}.jar")
        var meta = readMeta(target)
        val pinned = spec.md5

        var exists = target.isFile && target.length() > 0L
        if (exists && pinned != null) {
            val sidecarMatch = meta.present && meta.size == target.length() && meta.md5.equals(pinned, true)
            if (!sidecarMatch && !md5Of(target).equals(pinned, true)) {
                Diagnostics.log("spider", "JAR 校验不一致，重新下载 ${displayUrl(spec.location)}")
                target.delete()
                File(target.path + META_SUFFIX).delete()
                meta = Meta()
                exists = false
            }
        }

        val cacheValid = exists
        if (cacheValid) {
            val fresh = pinned != null || clock() - meta.fetchedAt < TTL_MS
            if (fresh && (pinned != null || meta.present)) {
                return target.toHandle(meta)
            }
        }

        val expected = pinned ?: spec.md5Url?.let { fetchMd5Url(it) }
        return try {
            download(spec, target, if (exists) meta else Meta(), expected)
            target.toHandle(readMeta(target))
        } catch (error: Throwable) {
            if (cacheValid) {
                Diagnostics.log("spider", "JAR 刷新失败，沿用缓存：${error.message}")
                target.toHandle(meta)
            } else {
                throw error
            }
        }
    }

    private fun download(spec: JarSpec, target: File, meta: Meta, expectedMd5: String?) {
        val builder = Request.Builder()
            .url(spec.location)
            .header("User-Agent", USER_AGENT)
        val hasCache = target.isFile && target.length() > 0L
        if (hasCache && meta.present) {
            if (meta.etag.isNotBlank()) builder.header("If-None-Match", meta.etag)
            if (meta.lastModified.isNotBlank()) builder.header("If-Modified-Since", meta.lastModified)
        }

        Diagnostics.log("spider", "JAR 下载 ${displayUrl(spec.location)}")
        client.newCall(builder.build()).execute().use { response ->
            if (response.code == 304 && hasCache) {
                writeMeta(target, meta.copy(fetchedAt = clock(), size = target.length()))
                return
            }
            if (!response.isSuccessful) {
                throw JarStoreError.Http(response.code, displayUrl(spec.location))
            }
            val body = response.body ?: throw JarStoreError.Empty()
            if (body.contentLength() > MAX_BYTES) throw JarStoreError.TooLarge()

            val temp = File(dir, "${target.name}.part-${System.nanoTime()}")
            try {
                val size = body.byteStream().use { input ->
                    temp.outputStream().use { output -> input.copyLimited(output) }
                }
                if (size <= 0L) throw JarStoreError.Empty()
                if (expectedMd5 != null) {
                    val actual = md5Of(temp)
                    if (!actual.equals(expectedMd5, true)) {
                        throw JarStoreError.Checksum(
                            "JAR 校验失败（期望 ${expectedMd5.take(8)}…，实际 ${actual.take(8)}…）",
                        )
                    }
                }
                val sha = sha256Of(temp)
                replace(temp, target)
                writeMeta(
                    target,
                    Meta(
                        url = spec.location,
                        md5 = expectedMd5.orEmpty(),
                        sha256 = sha,
                        size = size,
                        fetchedAt = clock(),
                        etag = response.header("ETag").orEmpty(),
                        lastModified = response.header("Last-Modified").orEmpty(),
                        present = true,
                    ),
                )
                Diagnostics.log(
                    "spider",
                    "JAR 就绪 ${displayUrl(spec.location)} size=$size sha=${sha.take(8)}",
                )
            } finally {
                if (temp.exists()) temp.delete()
            }
        }
    }

    private fun fetchMd5Url(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw JarStoreError.Http(response.code, displayUrl(url))
            val text = response.body?.string().orEmpty()
            Regex("[0-9a-fA-F]{32}").find(text)?.value?.lowercase()
                ?: throw JarStoreError.Checksum("MD5 地址没有返回有效值：${displayUrl(url)}")
        }
    }

    private fun replace(source: File, target: File) {
        if (!source.isFile || source.length() <= 0L) throw JarStoreError.Empty()
        if (!target.exists()) {
            if (!source.renameTo(target)) throw JarStoreError.Cache("JAR 缓存写入失败")
        } else {
            val backup = File(target.path + ".old")
            backup.delete()
            if (!target.renameTo(backup)) {
                target.delete()
                if (!source.renameTo(target)) throw JarStoreError.Cache("JAR 缓存替换失败")
            } else {
                if (!source.renameTo(target)) {
                    backup.renameTo(target)
                    throw JarStoreError.Cache("JAR 缓存替换失败")
                }
                backup.delete()
            }
        }
        if (!target.isFile || target.length() <= 0L) throw JarStoreError.Cache("JAR 缓存为空")
    }

    private fun File.toHandle(meta: Meta? = null): JarHandle {
        val length = length()
        if (meta != null && meta.present && meta.size == length && meta.sha256.isNotBlank()) {
            return JarHandle(absolutePath, meta.sha256, length)
        }
        return JarHandle(absolutePath, sha256Of(this), length)
    }

    private fun readMeta(target: File): Meta {
        val file = File(target.path + META_SUFFIX)
        if (!file.isFile) return Meta()
        return runCatching {
            val props = Properties()
            file.inputStream().use { props.load(it) }
            Meta(
                url = props.getProperty("url").orEmpty(),
                md5 = props.getProperty("md5").orEmpty(),
                sha256 = props.getProperty("sha256").orEmpty(),
                size = props.getProperty("size")?.toLongOrNull() ?: 0L,
                fetchedAt = props.getProperty("fetchedAt")?.toLongOrNull() ?: 0L,
                etag = props.getProperty("etag").orEmpty(),
                lastModified = props.getProperty("lastModified").orEmpty(),
                present = true,
            )
        }.getOrDefault(Meta())
    }

    private fun writeMeta(target: File, meta: Meta) {
        val file = File(target.path + META_SUFFIX)
        val temp = File(file.path + ".tmp")
        runCatching {
            val props = Properties().apply {
                setProperty("url", meta.url)
                setProperty("md5", meta.md5)
                setProperty("sha256", meta.sha256)
                setProperty("size", meta.size.toString())
                setProperty("fetchedAt", meta.fetchedAt.toString())
                setProperty("etag", meta.etag)
                setProperty("lastModified", meta.lastModified)
            }
            temp.outputStream().use { props.store(it, null) }
            if (file.exists()) file.delete()
            if (!temp.renameTo(file)) throw JarStoreError.Cache("JAR 元数据写入失败")
        }.onFailure { Diagnostics.log("spider", "JAR 元数据写入失败：${it.message}") }
        if (temp.exists()) temp.delete()
    }

    private fun digest(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).toHex()

    private fun sha256Of(file: File): String = file.inputStream().use { it.hex("SHA-256") }

    private fun md5Of(file: File): String = file.inputStream().use { it.hex("MD5") }

    private fun InputStream.hex(algorithm: String): String {
        val digest = MessageDigest.getInstance(algorithm)
        val buffer = ByteArray(BUFFER_SIZE)
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
        return digest.digest().toHex()
    }

    private fun InputStream.copyLimited(output: OutputStream): Long {
        val buffer = ByteArray(BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            total += read
            if (total > MAX_BYTES) throw JarStoreError.TooLarge()
            output.write(buffer, 0, read)
        }
        return total
    }

    private fun ByteArray.toHex(): String = buildString(size * 2) {
        for (byte in this@toHex) {
            val value = byte.toInt() and 0xff
            append(HEX[value ushr 4])
            append(HEX[value and 0x0f])
        }
    }

    private val dir: File
        get() = File(context.filesDir, "spider").apply { mkdirs() }

    private data class Meta(
        val url: String = "",
        val md5: String = "",
        val sha256: String = "",
        val size: Long = 0L,
        val fetchedAt: Long = 0L,
        val etag: String = "",
        val lastModified: String = "",
        val present: Boolean = false,
    )

    private companion object {
        const val MAX_BYTES = 30L * 1024 * 1024
        const val BUFFER_SIZE = 64 * 1024
        const val TTL_MS = 7L * 24 * 60 * 60 * 1000
        const val NEGATIVE_TTL_MS = 5L * 60 * 1000
        const val META_SUFFIX = ".meta"
        const val USER_AGENT = "BlinkBox/1.0 (Android TV)"
        const val HEX = "0123456789abcdef"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .dns(HostMapper.dns)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .retryOnConnectionFailure(true)
            .build()

        fun displayUrl(url: String): String = url.substringBefore('?').take(180)
    }
}

/** JarStore 对外暴露的错误类型，便于上层区分“网络失败”“校验失败”“缓存失败”。 */
sealed class JarStoreError(message: String) : Exception(message) {
    class NotConfigured : JarStoreError("站点没有配置 JAR 地址")
    class Unsupported(message: String) : JarStoreError(message)
    class Missing(message: String) : JarStoreError(message)
    class Http(val code: Int, url: String) : JarStoreError("JAR 下载失败：HTTP $code（$url）")
    class Network(message: String) : JarStoreError(message)
    class TooLarge : JarStoreError("JAR 体积超过上限")
    class Empty : JarStoreError("JAR 内容为空")
    class Checksum(message: String) : JarStoreError(message)
    class Cache(message: String) : JarStoreError(message)
}
