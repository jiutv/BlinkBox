package com.github.tvbox.osc.util

import android.os.Environment
import android.os.SystemClock
import com.github.catvod.crawler.Spider
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.util.live.TxtSubscribe
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.orhanobut.hawk.Hawk
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * 配置健康检查：拉取配置并逐项测试站点协议、直播线路，记录每次请求的 URL / 状态 / 耗时 / 字节数。
 * 检查过程完全独立于 ApiConfig 的全局状态，不会影响当前正在使用的配置。
 */
object ConfigHealthChecker {

    private const val MAX_TEXT_BYTES = 3L * 1024 * 1024
    private const val MAX_BINARY_BYTES = 12L * 1024 * 1024

    private val fullResults = ConcurrentHashMap<String, ConfigCheckResult>()

    data class RequestTrace(
        val label: String = "",
        val method: String = "GET",
        val url: String = "",
        val status: Int = 0,
        val elapsedMs: Long = 0L,
        val bytes: Long = 0L,
        val ok: Boolean = false,
        val error: String = "",
        val note: String = "",
        val stage: String = "",
        val query: String = "",
        val headers: String = "",
        val requestBody: String = "",
        val contentType: String = "",
        val responsePreview: String = ""
    )

    /** Spider 单个阶段（首页/分类/详情/搜索）的返回预览 */
    data class StageOutput(
        val label: String = "",
        val ok: Boolean = false,
        val elapsedMs: Long = 0L,
        val output: String = "",
        val error: String = ""
    )

    data class SiteCheckResult(
        val key: String = "",
        val name: String = "",
        val type: Int = 0,
        val protocol: String = "",
        val api: String = "",
        val primaryUrl: String = "",
        val ok: Boolean = false,
        val latencyMs: Long = 0L,
        val httpStatus: Int = 0,
        val bytes: Long = 0L,
        val classCount: Int = 0,
        val itemCount: Int = 0,
        val error: String = "",
        val warnings: List<String> = emptyList(),
        val trace: List<RequestTrace> = emptyList(),
        val detailLines: List<String> = emptyList(),
        val spiderOutput: String = "",
        val stageOutputs: List<StageOutput> = emptyList(),
        val sampleClassId: String = "",
        val sampleVideoId: String = ""
    )

    data class LiveCheckResult(
        val name: String = "",
        val url: String = "",
        val epg: String = "",
        val ua: String = "",
        val ok: Boolean = false,
        val latencyMs: Long = 0L,
        val status: Int = 0,
        val channelCount: Int = 0,
        val error: String = "",
        val note: String = "",
        val trace: List<RequestTrace> = emptyList()
    )

    data class ConfigCheckResult(
        val apiUrl: String = "",
        val requestUrl: String = "",
        val ok: Boolean = false,
        val sitesChecked: Boolean = false,
        val latencyMs: Long = 0L,
        val httpStatus: Int = 0,
        val bytes: Long = 0L,
        val format: String = "",
        val encrypted: Boolean = false,
        val error: String = "",
        val sitesTotal: Int = 0,
        val sitesOk: Int = 0,
        val siteWarnings: Int = 0,
        val liveGroups: Int = 0,
        val liveChannels: Int = 0,
        val parseCount: Int = 0,
        val spider: String = "",
        val checkedAt: Long = 0L,
        val summaryLines: List<String> = emptyList(),
        val configTrace: List<RequestTrace> = emptyList(),
        val sites: List<SiteCheckResult> = emptyList(),
        val liveDetails: List<LiveCheckResult> = emptyList(),
        val deep: Boolean = false
    )

    data class ConfigHealthSnapshot(
        val apiUrl: String = "",
        val ok: Boolean = false,
        val sitesChecked: Boolean = false,
        val latencyMs: Long = 0L,
        val httpStatus: Int = 0,
        val format: String = "",
        val error: String = "",
        val sitesTotal: Int = 0,
        val sitesOk: Int = 0,
        val liveGroups: Int = 0,
        val checkedAt: Long = 0L,
        val summary: String = "",
        val deep: Boolean = false,
        val sites: List<SiteHealthSnapshot> = emptyList()
    )

    data class SiteHealthSnapshot(
        val key: String = "",
        val name: String = "",
        val type: Int = 0,
        val ok: Boolean = false,
        val latencyMs: Long = 0L,
        val status: Int = 0,
        val error: String = "",
        val protocol: String = "",
        val primaryUrl: String = "",
        val api: String = ""
    )

    data class ConfigFetch(
        val apiUrl: String = "",
        val requestUrl: String = "",
        val content: String = "",
        val format: String = "",
        val encrypted: Boolean = false,
        val httpStatus: Int = 0,
        val latencyMs: Long = 0L,
        val bytes: Long = 0L,
        val error: String = "",
        val trace: List<RequestTrace> = emptyList(),
        val summaryLines: List<String> = emptyList(),
        val siteKeys: List<String> = emptyList(),
        val siteNames: List<String> = emptyList()
    )

    private data class SiteRaw(val bean: SourceBean, val raw: JsonObject)

    private data class LiveGroupRaw(
        val name: String,
        val url: String,
        val epg: String,
        val ua: String,
        val logo: String,
        val inlineChannels: Int = 0
    )

    private data class LiveParseOutcome(
        val groups: List<LiveGroupRaw> = emptyList(),
        val inlineChannels: Int = 0,
        val samples: List<String> = emptyList()
    )

    private data class ParsedConfig(
        val format: String = "",
        val error: String = "",
        val sites: List<SiteRaw> = emptyList(),
        val spider: String = "",
        val parseCount: Int = 0,
        val liveGroups: List<LiveGroupRaw> = emptyList(),
        val liveInlineChannels: Int = 0,
        val liveSampleLines: List<String> = emptyList(),
        val summaryLines: List<String> = emptyList(),
        val siteKeys: List<String> = emptyList(),
        val siteNames: List<String> = emptyList()
    )

    private data class TextHttpResult(
        val trace: RequestTrace,
        val text: String = "",
        val error: String = ""
    )

    private data class BinaryProbeResult(
        val trace: RequestTrace,
        val bytes: Long = 0L,
        val firstBytes: ByteArray = ByteArray(0),
        val md5: String = ""
    )

    // ===== 对外入口 =====

    fun lastResult(apiUrl: String): ConfigCheckResult? = fullResults[apiUrl]

    /**
     * 针对单个站点重新执行完整抓取（首页 / 分类 / 详情 / 搜索），返回带完整请求日志的检测结果。
     * 用于在体检报告详情页点「抓取完整请求日志」时按需刷新单个站点，避免全量深度体检耗时过长。
     */
    fun traceSite(
        apiUrl: String,
        siteKey: String,
        progress: ((text: String) -> Unit)? = null
    ): SiteCheckResult? {
        val fetch = fetchConfig(apiUrl)
        if (fetch.content.isEmpty()) return null
        val parsed = parseConfig(apiUrl, fetch.content)
        val target = parsed.sites.firstOrNull { it.bean.key == siteKey } ?: return null
        progress?.invoke("抓取 ${target.bean.name.ifBlank { target.bean.key }} 的首页/分类/详情/搜索请求…")
        return try {
            checkSite(target, parsed.spider, true)
        } catch (th: Throwable) {
            siteFail(target, "抓取请求日志异常: ${th.message ?: th.javaClass.simpleName}")
        }
    }

    /** 用单站点重新抓取的结果替换本次体检结果中的对应站点，并刷新摘要缓存 */
    fun updateSiteResult(apiUrl: String, site: SiteCheckResult) {
        val current = fullResults[apiUrl] ?: return
        val sites = current.sites.map { if (it.key == site.key) site else it }
        val updated = current.copy(sites = sites, sitesOk = sites.count { it.ok })
        fullResults[apiUrl] = updated
        ConfigHealthStore.save(updated)
    }

    /** 记录检查器自身异常（保证报告页仍能看到失败原因） */
    fun recordFailure(apiUrl: String, error: String): ConfigCheckResult {
        val result = ConfigCheckResult(
            apiUrl = apiUrl,
            ok = false,
            error = error,
            checkedAt = System.currentTimeMillis(),
            summaryLines = listOf("配置地址: $apiUrl", "体检异常: $error")
        )
        fullResults[apiUrl] = result
        ConfigHealthStore.save(result)
        return result
    }

    /** 仅测速配置地址本身（拉取 + 解析），不逐个测试站点 */
    fun checkReachability(apiUrl: String): ConfigCheckResult {
        val fetch = fetchConfig(apiUrl)
        val parsed = if (fetch.content.isNotEmpty()) parseConfig(apiUrl, fetch.content) else ParsedConfig()
        val summary = ArrayList<String>()
        summary.add("配置地址: $apiUrl")
        summary.add("请求地址: ${fetch.requestUrl.ifEmpty { fetch.localPathIfAny(apiUrl) }}")
        summary.add("结果: ${if (fetch.error.isEmpty() && parsed.error.isEmpty()) "成功" else "失败"}")
        summary.add("格式: ${fetch.format.ifEmpty { parsed.format }} · 大小: ${formatBytes(fetch.bytes)} · 耗时: ${fetch.latencyMs}ms · 状态: ${if (fetch.httpStatus == 0) "-" else fetch.httpStatus.toString()}")
        if (fetch.encrypted) summary.add("内容经过编码/加密，已自动解码")
        summary.addAll(parsed.summaryLines)
        val error = fetch.error.ifEmpty { parsed.error }
        val result = ConfigCheckResult(
            apiUrl = apiUrl,
            requestUrl = fetch.requestUrl,
            ok = error.isEmpty(),
            sitesChecked = false,
            latencyMs = fetch.latencyMs,
            httpStatus = fetch.httpStatus,
            bytes = fetch.bytes,
            format = fetch.format.ifEmpty { parsed.format },
            encrypted = fetch.encrypted,
            error = error,
            sitesTotal = parsed.sites.size,
            liveGroups = parsed.liveGroups.size,
            liveChannels = parsed.liveInlineChannels,
            parseCount = parsed.parseCount,
            spider = parsed.spider,
            checkedAt = System.currentTimeMillis(),
            summaryLines = summary,
            configTrace = fetch.trace
        )
        fullResults[apiUrl] = result
        ConfigHealthStore.save(result)
        return result
    }

    /** 完整体检：拉取配置 + 逐站点测试；deep=true 时额外请求搜索接口并执行 Spider 脚本 */
    fun checkConfig(
        apiUrl: String,
        deep: Boolean,
        progress: ((done: Int, total: Int, current: String) -> Unit)? = null
    ): ConfigCheckResult {
        val fetch = fetchConfig(apiUrl)
        val parsed = if (fetch.content.isNotEmpty()) parseConfig(apiUrl, fetch.content) else ParsedConfig()
        val summary = ArrayList<String>()
        summary.add("配置地址: $apiUrl")
        summary.add("请求地址: ${fetch.requestUrl.ifEmpty { localConfigPath(apiUrl) ?: apiUrl }}")
        val fetchError = fetch.error
        val fetchOk = fetchError.isEmpty() && parsed.error.isEmpty()
        summary.add("结果: ${if (fetchOk) "成功" else "失败 - ${fetchError.ifEmpty { parsed.error }}"}")
        summary.add("格式: ${fetch.format.ifEmpty { parsed.format }} · 大小: ${formatBytes(fetch.bytes)} · 耗时: ${fetch.latencyMs}ms · 状态: ${if (fetch.httpStatus == 0) "-" else fetch.httpStatus.toString()}")
        if (fetch.encrypted) summary.add("内容经过编码/加密，已自动解码")
        summary.addAll(parsed.summaryLines)
        if (!fetchOk) {
            val result = ConfigCheckResult(
                apiUrl = apiUrl,
                requestUrl = fetch.requestUrl,
                ok = false,
                sitesChecked = parsed.sites.isEmpty(),
                latencyMs = fetch.latencyMs,
                httpStatus = fetch.httpStatus,
                bytes = fetch.bytes,
                format = fetch.format.ifEmpty { parsed.format },
                encrypted = fetch.encrypted,
                error = fetchError.ifEmpty { parsed.error },
                sitesTotal = parsed.sites.size,
                parseCount = parsed.parseCount,
                spider = parsed.spider,
                checkedAt = System.currentTimeMillis(),
                summaryLines = summary,
                configTrace = fetch.trace,
                deep = deep
            )
            fullResults[apiUrl] = result
            ConfigHealthStore.save(result)
            return result
        }

        // 站点检测
        val sites = ArrayList<SiteCheckResult>()
        val totalSites = parsed.sites.size
        if (totalSites > 0) {
            progress?.invoke(0, totalSites, parsed.sites.firstOrNull()?.bean?.name.orEmpty())
            val pool = Executors.newFixedThreadPool(if (deep) 4 else 8)
            val done = AtomicInteger(0)
            val futures = ArrayList<Future<SiteCheckResult>>()
            for (siteRaw in parsed.sites) {
                futures.add(pool.submit(Callable {
                    val res = try {
                        checkSite(siteRaw, parsed.spider, deep)
                    } catch (th: Throwable) {
                        siteFail(siteRaw, "检测异常: ${th.message ?: th.javaClass.simpleName}")
                    }
                    val current = done.incrementAndGet()
                    progress?.invoke(
                        current,
                        totalSites,
                        "${siteRaw.bean.name} · ${if (res.ok) "可用" else "失败"}"
                    )
                    res
                }))
            }
            for (future in futures) {
                try {
                    sites.add(future.get())
                } catch (_: Throwable) {
                }
            }
            pool.shutdownNow()
            if (sites.size < totalSites) {
                // 理论上不会发生，兜底补齐避免数量不一致
                val missing = totalSites - sites.size
                for (i in 0 until missing) {
                    summary.add("异常: 有 $missing 个站点任务未返回结果")
                }
            }
        }

        // 直播线路检测
        val liveDetails = ArrayList<LiveCheckResult>()
        if (parsed.liveGroups.isNotEmpty()) {
            val external = parsed.liveGroups.filter {
                it.url.startsWith("http", true) || it.url.startsWith("clan://", true)
            }
            if (deep && external.isNotEmpty()) {
                val limit = external.take(8)
                progress?.invoke(0, limit.size, "直播线路检查")
                limit.forEachIndexed { index, group ->
                    val res = checkLiveGroup(group)
                    liveDetails.add(res)
                    progress?.invoke(
                        index + 1,
                        limit.size,
                        "直播线路: ${group.name} · ${if (res.ok) "可用" else "失败"}"
                    )
                }
                // 超过 8 组的其余线路不发起网络请求
                parsed.liveGroups.filter { it !in limit }.forEach { group ->
                    liveDetails.add(
                        LiveCheckResult(
                            name = group.name,
                            url = group.url,
                            epg = group.epg,
                            ua = group.ua,
                            ok = group.inlineChannels > 0 || group.url.startsWith("http", true),
                            note = "未检测（线路较多，仅检测前 8 组）"
                        )
                    )
                }
            } else {
                parsed.liveGroups.forEach { group ->
                    liveDetails.add(
                        LiveCheckResult(
                            name = group.name,
                            url = group.url,
                            epg = group.epg,
                            ua = group.ua,
                            ok = group.inlineChannels > 0 || group.url.startsWith("http", true) || group.url.startsWith("clan://", true),
                            channelCount = group.inlineChannels,
                            note = when {
                                group.inlineChannels > 0 -> "内嵌 ${group.inlineChannels} 个频道"
                                group.url.startsWith("http", true) -> "未检测（快速模式）"
                                group.url.isNotEmpty() -> "非 HTTP 地址"
                                else -> "无有效地址"
                            }
                        )
                    )
                }
            }
        }

        val sitesOk = sites.count { it.ok }
        val warningsCount = sites.count { it.ok && it.warnings.isNotEmpty() }
        val liveChannels = maxOf(parsed.liveInlineChannels, liveDetails.sumOf { it.channelCount })
        if (totalSites > 0) {
            summary.add("站点检查: $sitesOk/$totalSites 可用" + if (warningsCount > 0) " · $warningsCount 个有警告" else "")
        }
        if (liveDetails.isNotEmpty()) {
            summary.add("直播检查: ${liveDetails.count { it.ok }}/${liveDetails.size} 组可用")
            liveDetails.forEach { lr ->
                val line = StringBuilder()
                line.append("  ").append(if (lr.ok) "✓" else "✗").append(" 线路 ").append(lr.name)
                line.append(": ").append(lr.url.ifEmpty { "内嵌" })
                if (lr.ok) {
                    if (lr.channelCount > 0) line.append(" · 频道 ${lr.channelCount}")
                } else {
                    line.append(" · ").append(lr.error.ifEmpty { "失败" })
                }
                if (lr.note.isNotEmpty()) line.append(" · ").append(lr.note)
                summary.add(line.toString())
            }
        }
        if (parsed.liveSampleLines.isNotEmpty()) {
            summary.add("直播频道示例（URL）:")
            parsed.liveSampleLines.take(8).forEach { summary.add("  $it") }
        }

        val liveAllFail = deep && liveDetails.isNotEmpty() &&
            liveDetails.filter { it.url.startsWith("http", true) || it.url.startsWith("clan://", true) }
                .let { it.isNotEmpty() && it.none { r -> r.ok } }
        val ok = fetchOk && when {
            totalSites > 0 -> sitesOk > 0
            liveGroupsHaveExternal(parsed) && deep -> !liveAllFail
            parsed.liveGroups.isNotEmpty() || parsed.liveInlineChannels > 0 -> liveDetails.any { it.ok } || parsed.liveInlineChannels > 0
            else -> false
        }
        val error = when {
            !fetchOk -> fetchError.ifEmpty { parsed.error }
            totalSites > 0 && sitesOk == 0 -> "全部 $totalSites 个站点均不可用"
            liveAllFail -> "全部直播线路均不可用"
            !ok && parsed.liveGroups.isNotEmpty() && liveChannels == 0 -> "未解析到直播频道"
            else -> ""
        }
        val sitesChecked = totalSites > 0 || parsed.liveGroups.isNotEmpty() || parsed.liveInlineChannels > 0
        val result = ConfigCheckResult(
            apiUrl = apiUrl,
            requestUrl = fetch.requestUrl,
            ok = ok,
            sitesChecked = sitesChecked,
            latencyMs = fetch.latencyMs,
            httpStatus = fetch.httpStatus,
            bytes = fetch.bytes,
            format = fetch.format.ifEmpty { parsed.format },
            encrypted = fetch.encrypted,
            error = error,
            sitesTotal = totalSites,
            sitesOk = sitesOk,
            siteWarnings = warningsCount,
            liveGroups = parsed.liveGroups.size,
            liveChannels = liveChannels,
            parseCount = parsed.parseCount,
            spider = parsed.spider,
            checkedAt = System.currentTimeMillis(),
            summaryLines = summary,
            configTrace = fetch.trace,
            sites = sites,
            liveDetails = liveDetails,
            deep = deep
        )
        fullResults[apiUrl] = result
        ConfigHealthStore.save(result)
        return result
    }

    private fun liveGroupsHaveExternal(parsed: ParsedConfig): Boolean {
        return parsed.liveGroups.any { it.url.startsWith("http", true) || it.url.startsWith("clan://", true) }
    }

    // ===== 配置拉取 =====

    fun fetchConfig(apiUrl: String): ConfigFetch {
        val started = SystemClock.elapsedRealtime()
        val traces = ArrayList<RequestTrace>()
        val localFile = localConfigFile(apiUrl)
        val tempKey: String?
        val requestUrl: String
        if (localFile != null) {
            tempKey = apiUrl.substringAfter(";pk;", "").takeIf { it.isNotEmpty() }
            requestUrl = localFile.absolutePath
        } else {
            val resolved = resolveConfigRequest(apiUrl)
            requestUrl = resolved.first
            tempKey = resolved.second
        }
        var rawBody = ""
        var httpStatus = 0
        var bytes = 0L
        var fetchError = ""
        if (localFile != null) {
            val exists = localFile.exists() && localFile.canRead()
            if (exists) {
                rawBody = try {
                    localFile.readText(Charsets.UTF_8)
                } catch (th: Throwable) {
                    fetchError = "读取本地配置失败: ${th.message ?: th.javaClass.simpleName}"
                    ""
                }
            } else {
                fetchError = "本地配置文件不存在: ${localFile.absolutePath}"
            }
            httpStatus = if (exists) 200 else 0
            bytes = rawBody.toByteArray().size.toLong()
            traces.add(
                RequestTrace(
                    label = "读取本地配置",
                    method = "FILE",
                    url = localFile.absolutePath,
                    status = httpStatus,
                    elapsedMs = SystemClock.elapsedRealtime() - started,
                    bytes = bytes,
                    ok = exists && fetchError.isEmpty(),
                    error = fetchError
                )
            )
        } else {
            val res = httpGetText(requestUrl, "拉取配置", MAX_TEXT_BYTES)
            traces.add(res.trace)
            rawBody = res.text
            httpStatus = res.trace.status
            bytes = res.trace.bytes
            if (!res.trace.ok) fetchError = res.error.ifEmpty { "配置拉取失败" }
        }
        val elapsed = SystemClock.elapsedRealtime() - started
        if (fetchError.isNotEmpty()) {
            return ConfigFetch(
                apiUrl = apiUrl,
                requestUrl = requestUrl,
                httpStatus = httpStatus,
                latencyMs = elapsed,
                bytes = bytes,
                error = fetchError,
                trace = traces
            )
        }
        var content = rawBody
        var encrypted = false
        try {
            val decoded = ApiConfig.FindResult(rawBody, tempKey)
            if (decoded.isBlank()) {
                return ConfigFetch(
                    apiUrl = apiUrl,
                    requestUrl = requestUrl,
                    httpStatus = httpStatus,
                    latencyMs = elapsed,
                    bytes = bytes,
                    error = "配置解码失败（内容为空）",
                    trace = traces
                )
            }
            encrypted = rawBody.trim() != decoded.trim()
            var fixed = decoded
            if (apiUrl.startsWith("clan")) {
                try {
                    fixed = ApiConfig.get().clanContentFix(ApiConfig.get().clanToAddress(apiUrl), fixed)
                } catch (_: Throwable) {
                }
            }
            try {
                fixed = ApiConfig.get().fixContentPath(apiUrl, fixed)
            } catch (_: Throwable) {
            }
            content = fixed
        } catch (th: Throwable) {
            return ConfigFetch(
                apiUrl = apiUrl,
                requestUrl = requestUrl,
                httpStatus = httpStatus,
                latencyMs = elapsed,
                bytes = bytes,
                error = "配置解码失败: ${th.message ?: th.javaClass.simpleName}",
                trace = traces
            )
        }
        val parsed = parseConfig(apiUrl, content)
        val summary = ArrayList<String>()
        summary.add("格式: ${parsed.format}")
        if (parsed.error.isNotEmpty()) summary.add("解析问题: ${parsed.error}")
        summary.addAll(parsed.summaryLines)
        return ConfigFetch(
            apiUrl = apiUrl,
            requestUrl = if (localFile != null) localFile.absolutePath else requestUrl,
            content = content,
            format = parsed.format,
            encrypted = encrypted,
            httpStatus = httpStatus,
            latencyMs = elapsed,
            bytes = if (bytes > 0) bytes else content.toByteArray().size.toLong(),
            error = parsed.error,
            trace = traces,
            summaryLines = summary,
            siteKeys = parsed.siteKeys,
            siteNames = parsed.siteNames
        )
    }

    private fun resolveConfigRequest(apiUrl: String): Pair<String, String?> {
        var tempKey: String? = null
        val pk = ";pk;"
        val url = apiUrl.replace("file://", "clan://localhost/")
        val requestUrl = if (url.contains(pk)) {
            val parts = url.split(pk)
            tempKey = parts.getOrNull(1)
            val base = parts[0]
            when {
                base.startsWith("clan") -> ApiConfig.get().clanToAddress(base)
                base.startsWith("http") -> base
                else -> "http://$base"
            }
        } else if (url.startsWith("clan")) {
            ApiConfig.get().clanToAddress(url)
        } else if (!url.startsWith("http")) {
            "http://$url"
        } else {
            url
        }
        return requestUrl to tempKey
    }

    /** 本地 clan://localhost/ 配置直接读文件，避免依赖本地 HTTP 服务 */
    private fun localConfigFile(apiUrl: String): File? {
        val url = apiUrl.replace("file://", "clan://localhost/")
        if (!url.startsWith("clan://localhost/")) return null
        val relative = url.removePrefix("clan://localhost/").substringBefore(";pk;").trimStart('/')
        if (relative.isEmpty()) return null
        return File(Environment.getExternalStorageDirectory(), relative)
    }

    private fun localConfigPath(apiUrl: String): String? = localConfigFile(apiUrl)?.absolutePath

    private fun ConfigFetch.localPathIfAny(apiUrl: String): String = localConfigPath(apiUrl) ?: apiUrl

    // ===== 配置解析 =====

    private fun parseConfig(apiUrl: String, content: String): ParsedConfig {
        val text = content.trim()
        if (text.isEmpty()) return ParsedConfig(format = "空内容", error = "配置内容为空")
        val normalized = trimJson(text)
        if (normalized.startsWith("{")) {
            return try {
                val root = JsonParser.parseString(normalized).asJsonObject
                if (!root.has("sites") && root.has("urls") && root.get("urls").isJsonArray) {
                    return parseCollection(root)
                }
                parseVodJson(apiUrl, root)
            } catch (th: Throwable) {
                ParsedConfig(
                    format = "JSON 解析失败",
                    error = "JSON 解析失败: ${th.message ?: th.javaClass.simpleName}",
                    summaryLines = listOf("内容预览: ${text.take(160).replace("\n", " ")}")
                )
            }
        }
        return parseLiveText(apiUrl, text)
    }

    private fun parseCollection(root: JsonObject): ParsedConfig {
        val summary = ArrayList<String>()
        val urls = ArrayList<String>()
        var count = 0
        for (el in root.getAsJsonArray("urls")) {
            count++
            if (el.isJsonObject) {
                val obj = el.asJsonObject
                val name = DefaultConfig.safeJsonString(obj, "name", "")
                val url = DefaultConfig.safeJsonString(obj, "url", "")
                if (url.isNotEmpty()) urls.add(url)
                summary.add("线路 $count: ${name.ifBlank { "未命名" }} -> $url")
            } else if (el.isJsonPrimitive) {
                val v = el.asString
                if (v.isNotBlank()) urls.add(v)
                summary.add("线路 $count: $v")
            }
        }
        summary.add(0, "配置类型: 线路集合（$count 条线路）")
        return ParsedConfig(
            format = "线路集合",
            error = if (count == 0) "线路集合为空" else "",
            summaryLines = summary,
            siteKeys = urls,
            siteNames = urls
        )
    }

    private fun parseVodJson(apiUrl: String, root: JsonObject): ParsedConfig {
        val sites = ArrayList<SiteRaw>()
        val siteKeys = ArrayList<String>()
        val siteNames = ArrayList<String>()
        if (root.has("sites") && root.get("sites").isJsonArray) {
            for (el in root.getAsJsonArray("sites")) {
                if (!el.isJsonObject) continue
                val obj = el.asJsonObject
                val key = DefaultConfig.safeJsonString(obj, "key", "").trim()
                val api = DefaultConfig.safeJsonString(obj, "api", "").trim()
                if (key.isEmpty() || api.isEmpty() || !obj.has("type")) continue
                val sb = SourceBean()
                sb.key = key
                sb.name = DefaultConfig.safeJsonString(obj, "name", key).trim().ifEmpty { key }
                sb.type = DefaultConfig.safeJsonInt(obj, "type", 0)
                sb.api = api
                sb.searchable = DefaultConfig.safeJsonInt(obj, "searchable", 1)
                sb.quickSearch = DefaultConfig.safeJsonInt(obj, "quickSearch", 1)
                sb.changeable = DefaultConfig.safeJsonInt(obj, "changeable", 1)
                sb.filterable = if (key.startsWith("py_")) 1 else DefaultConfig.safeJsonInt(obj, "filterable", 1)
                sb.playerUrl = DefaultConfig.safeJsonString(obj, "playUrl", "")
                sb.ext = DefaultConfig.safeJsonString(obj, "ext", "")
                sb.jar = DefaultConfig.safeJsonString(obj, "jar", "")
                sb.playerType = DefaultConfig.safeJsonInt(obj, "playerType", -1)
                sb.categories = DefaultConfig.safeJsonStringList(obj, "categories")
                sb.timeout = DefaultConfig.safeJsonInt(obj, "timeout", 0)
                sb.clickSelector = DefaultConfig.safeJsonString(obj, "click", "")
                sb.style = DefaultConfig.safeJsonString(obj, "style", "")
                sites.add(SiteRaw(sb, obj))
                siteKeys.add(key)
                siteNames.add(sb.name)
            }
        }
        val spider = DefaultConfig.safeJsonString(root, "spider", "")
        val parseNames = ArrayList<String>()
        val parseEl = root.get("parses")
        if (parseEl != null && parseEl.isJsonArray) {
            for (el in parseEl.asJsonArray) {
                if (!el.isJsonObject) continue
                val name = DefaultConfig.safeJsonString(el.asJsonObject, "name", "")
                if (name.isNotEmpty()) parseNames.add(name)
            }
        }
        val liveOutcome = parseLives(root)
        val summary = ArrayList<String>()
        summary.add("配置字段: ${root.keySet().joinToString(", ")}")
        summary.add("站点: ${sites.size} 个")
        summary.add("解析: ${parseNames.size} 个" + if (parseNames.isNotEmpty()) "（${parseNames.take(8).joinToString("、")}${if (parseNames.size > 8) "…" else ""}）" else "")
        summary.add("Spider: ${spider.ifEmpty { "（未配置）" }}")
        if (liveOutcome.groups.isNotEmpty()) {
            summary.add("直播: ${liveOutcome.groups.size} 组 · 内嵌频道 ${liveOutcome.inlineChannels} 个")
            liveOutcome.groups.forEachIndexed { index, group ->
                val urlPart = group.url.ifEmpty { "（内嵌 ${group.inlineChannels} 个频道）" }
                summary.add("直播线路 ${index + 1}: ${group.name} -> $urlPart${if (group.epg.isNotEmpty()) "  EPG: ${group.epg}" else ""}")
            }
        } else {
            summary.add("直播: 无内置直播源")
        }
        summary.add(
            "附加配置: hosts ${arraySize(root, "hosts")} 条 · doh ${arraySize(root, "doh")} 条 · " +
                "广告 ${arraySize(root, "ads")} 条 · 嗅探规则 ${arraySize(root, "rules")} 条"
        )
        val wallpaper = DefaultConfig.safeJsonString(root, "wallpaper", "")
        val danmaku = DefaultConfig.safeJsonString(root, "danmaku", "")
        summary.add("壁纸: ${wallpaper.ifEmpty { "无" }} · 弹幕: ${danmaku.ifEmpty { "无" }}")
        val hasVod = sites.isNotEmpty()
        val hasLive = liveOutcome.groups.isNotEmpty() || liveOutcome.inlineChannels > 0
        val format = when {
            hasVod && hasLive -> "JSON 配置（点播 + 直播）"
            hasVod -> "JSON 配置"
            hasLive -> "直播 JSON"
            else -> "JSON（无站点）"
        }
        val error = when {
            hasVod || hasLive -> ""
            root.has("urls") -> ""
            else -> "配置中未找到 sites / lives"
        }
        return ParsedConfig(
            format = format,
            error = error,
            sites = sites,
            spider = spider,
            parseCount = parseNames.size,
            liveGroups = liveOutcome.groups,
            liveInlineChannels = liveOutcome.inlineChannels,
            liveSampleLines = liveOutcome.samples,
            summaryLines = summary,
            siteKeys = siteKeys,
            siteNames = siteNames
        )
    }

    private fun arraySize(root: JsonObject, key: String): Int {
        val el = root.get(key)
        return if (el != null && el.isJsonArray) el.asJsonArray.size() else 0
    }

    private fun parseLives(root: JsonObject): LiveParseOutcome {
        val groups = ArrayList<LiveGroupRaw>()
        val samples = ArrayList<String>()
        var inlineChannels = 0
        val livesEl = root.get("lives")
        if (livesEl != null) {
            if (livesEl.isJsonArray) {
                for (item in livesEl.asJsonArray) {
                    if (!item.isJsonObject) continue
                    val obj = item.asJsonObject
                    val name = DefaultConfig.safeJsonString(obj, "name", "直播线路")
                    val url = DefaultConfig.safeJsonString(obj, "url", "")
                    val epg = DefaultConfig.safeJsonString(obj, "epg", "")
                    val ua = DefaultConfig.safeJsonString(obj, "ua", "")
                    val logo = DefaultConfig.safeJsonString(obj, "logo", "")
                    var channels = 0
                    val chEl = obj.get("channels")
                    if (chEl != null && chEl.isJsonArray) {
                        channels = chEl.asJsonArray.size()
                        inlineChannels += channels
                        var taken = 0
                        for (channel in chEl.asJsonArray) {
                            if (!channel.isJsonObject || taken >= 3) continue
                            val co = channel.asJsonObject
                            val cn = DefaultConfig.safeJsonString(co, "name", "")
                            val cu = firstChannelUrl(co)
                            if (cu.isNotEmpty()) {
                                samples.add("$cn -> $cu")
                                taken++
                            }
                        }
                    }
                    groups.add(LiveGroupRaw(name, url, epg, ua, logo, channels))
                    if (url.isNotEmpty()) samples.add("$name -> $url")
                }
            } else if (livesEl.isJsonPrimitive) {
                val url = livesEl.asString
                if (url.isNotBlank()) groups.add(LiveGroupRaw("直播", url, "", "", "", 0))
            }
        }
        return LiveParseOutcome(groups, inlineChannels, samples.take(15))
    }

    private fun parseLiveText(apiUrl: String, text: String): ParsedConfig {
        val arr = try {
            TxtSubscribe.parseToJsonArray(text)
        } catch (_: Throwable) {
            JsonArray()
        }
        val isM3u = text.contains("#EXTM3U", true) || apiUrl.contains(".m3u", true)
        val looksTxt = text.contains("#genre#", true) || text.lines().any { line ->
            !line.trim().startsWith("#") && line.contains(",") && line.contains("http", true)
        }
        if (arr.size() == 0 && !isM3u && !looksTxt) {
            return ParsedConfig(
                format = "未知内容",
                error = "无法识别的配置格式（既不是 JSON 也不是直播源）",
                summaryLines = listOf("内容预览: ${text.take(160).replace("\n", " ")}")
            )
        }
        var channels = 0
        val groupNames = ArrayList<String>()
        val samples = ArrayList<String>()
        for (groupEl in arr) {
            if (!groupEl.isJsonObject) continue
            val go = groupEl.asJsonObject
            val gn = DefaultConfig.safeJsonString(go, "group", "未分组")
            val chEl = go.get("channels")
            val size = if (chEl != null && chEl.isJsonArray) chEl.asJsonArray.size() else 0
            channels += size
            groupNames.add("$gn($size)")
            if (chEl != null && chEl.isJsonArray) {
                for (ch in chEl.asJsonArray) {
                    if (samples.size >= 15 || !ch.isJsonObject) continue
                    val co = ch.asJsonObject
                    val cn = DefaultConfig.safeJsonString(co, "name", "")
                    val cu = firstChannelUrl(co)
                    if (cu.isNotEmpty()) samples.add("$cn -> $cu")
                }
            }
        }
        val format = if (isM3u) "直播 M3U" else "直播 TXT"
        val summary = ArrayList<String>()
        summary.add("配置类型: $format")
        summary.add("频道: $channels 个 · 分组: ${groupNames.size} 个")
        if (groupNames.isNotEmpty()) {
            summary.add("分组: ${groupNames.take(15).joinToString("、")}${if (groupNames.size > 15) "…" else ""}")
        }
        if (samples.isNotEmpty()) {
            summary.add("频道示例（URL）:")
            samples.take(8).forEach { summary.add("  $it") }
        }
        val error = if (channels == 0) "未解析到直播频道" else ""
        val groups = if (channels > 0) {
            listOf(LiveGroupRaw("内置直播源", "", "", "", "", channels))
        } else {
            emptyList()
        }
        return ParsedConfig(
            format = format,
            error = error,
            liveGroups = groups,
            liveInlineChannels = channels,
            liveSampleLines = samples,
            summaryLines = summary
        )
    }

    private fun firstChannelUrl(obj: JsonObject): String {
        val urls = obj.get("urls")
        if (urls != null && urls.isJsonArray) {
            for (u in urls.asJsonArray) {
                if (u.isJsonPrimitive) return u.asString
            }
        }
        return DefaultConfig.safeJsonString(obj, "url", "")
    }

    private fun trimJson(content: String): String {
        var text = content.trim()
        if (text.startsWith("\ufeff")) text = text.substring(1).trim()
        if (text.startsWith("{")) {
            val end = text.lastIndexOf('}')
            return if (end >= 0) text.substring(0, end + 1) else text
        }
        if (text.startsWith("[")) {
            val end = text.lastIndexOf(']')
            return if (end >= 0) text.substring(0, end + 1) else text
        }
        val start = text.indexOf('{')
        if (start >= 0) {
            val end = text.lastIndexOf('}')
            if (end > start) return text.substring(start, end + 1)
        }
        return text
    }

    // ===== 站点检测 =====

    private fun typeLabel(type: Int): String {
        return when (type) {
            0 -> "XML 接口"
            1 -> "JSON 接口"
            3 -> "Spider 爬虫"
            4 -> "JSON 爬虫扩展"
            else -> "未知类型"
        }
    }

    private fun checkSite(siteRaw: SiteRaw, configSpider: String, deep: Boolean): SiteCheckResult {
        val bean = siteRaw.bean
        val details = buildSiteDetailLines(siteRaw)
        return when (bean.type) {
            0, 1, 4 -> checkHttpSite(siteRaw, deep, details)
            3 -> checkSpiderSite(siteRaw, configSpider, deep, details)
            else -> siteFail(siteRaw, "不支持的站点类型 type=${bean.type}", "未知类型", emptyList(), details)
        }
    }

    private fun checkHttpSite(siteRaw: SiteRaw, deep: Boolean, details: List<String>): SiteCheckResult {
        val bean = siteRaw.bean
        val traces = ArrayList<RequestTrace>()
        val warnings = ArrayList<String>()
        if (bean.api.isBlank()) {
            return siteFail(siteRaw, "api 为空", typeLabel(bean.type), traces, details)
        }
        val protocol = if (bean.type == 0) "XML 接口" else if (bean.type == 4) "JSON 爬虫接口" else "JSON 接口"
        val homeUrl = buildHomeUrl(bean)
        val home = httpGetText(homeUrl, "站点首页", MAX_TEXT_BYTES)
        traces.add(home.trace)
        if (!home.trace.ok) {
            return siteFail(siteRaw, home.error.ifEmpty { "首页请求失败" }, protocol, traces, details).copy(
                primaryUrl = homeUrl,
                latencyMs = home.trace.elapsedMs,
                httpStatus = home.trace.status,
                bytes = home.trace.bytes
            )
        }
        val text = home.text.trim()
        var classCount = 0
        var itemCount = 0
        val parseError: String
        if (bean.type == 0) {
            val analysis = analyzeXml(text)
            classCount = analysis.first
            itemCount = analysis.second
            parseError = if (analysis.first < 0) "返回不是有效 XML（可能被拦截或协议已变更）" else ""
        } else {
            val analysis = analyzeJson(text)
            if (analysis == null) {
                parseError = "返回不是有效 JSON（可能被拦截或协议已变更）"
            } else {
                classCount = analysis.first
                itemCount = analysis.second
                parseError = ""
            }
        }
        var ok = parseError.isEmpty()
        val error = parseError
        if (ok && classCount == 0 && itemCount == 0) {
            warnings.add("返回结构正常但未解析到分类/内容（站点可能已失效或数据为空）")
        }
        if (deep && ok) {
            val searchUrl = buildSearchUrl(bean)
            if (searchUrl.isNotEmpty()) {
                val search = httpGetText(searchUrl, "搜索接口", 2L * 1024 * 1024)
                traces.add(search.trace)
                if (!search.trace.ok) {
                    warnings.add("搜索接口请求失败: ${search.error}")
                } else {
                    val st = search.text.trim()
                    val analysis = if (bean.type == 0) analyzeXml(st) else analyzeJson(st)
                    if (analysis == null || (bean.type == 0 && analysis.first < 0)) {
                        warnings.add("搜索接口返回格式异常（非预期 ${if (bean.type == 0) "XML" else "JSON"}）")
                    } else if (analysis.first == 0 && analysis.second == 0) {
                        warnings.add("搜索接口返回正常但未解析到结果（keyword=庆余年）")
                    }
                }
            }
        }
        val latency = traces.sumOf { it.elapsedMs }
        return SiteCheckResult(
            key = bean.key,
            name = bean.name,
            type = bean.type,
            protocol = protocol,
            api = bean.api,
            primaryUrl = homeUrl,
            ok = ok,
            latencyMs = latency,
            httpStatus = home.trace.status,
            bytes = home.trace.bytes,
            classCount = classCount,
            itemCount = itemCount,
            error = error,
            warnings = warnings,
            trace = traces,
            detailLines = details
        )
    }

    private fun buildHomeUrl(bean: SourceBean): String {
        var url = bean.api
        if (bean.type == 4) {
            url = appendQuery(url, "filter", "true")
            val ext = bean.ext
            if (ext.isNotEmpty() && URLEncoder.encode(ext, "UTF-8").length < 1000) {
                url = appendQuery(url, "extend", ext)
            }
        }
        return url
    }

    private fun buildSearchUrl(bean: SourceBean): String {
        var url = bean.api
        if (url.isBlank()) return ""
        when (bean.type) {
            0 -> url = appendQuery(url, "wd", "庆余年")
            1 -> {
                url = appendQuery(url, "wd", "庆余年")
                url = appendQuery(url, "ac", "detail")
            }
            4 -> {
                url = appendQuery(url, "wd", "庆余年")
                url = appendQuery(url, "ac", "detail")
                url = appendQuery(url, "quick", "false")
                val ext = bean.ext
                if (ext.isNotEmpty() && URLEncoder.encode(ext, "UTF-8").length < 1000) {
                    url = appendQuery(url, "extend", ext)
                }
            }
        }
        return url
    }

    private fun appendQuery(url: String, key: String, value: String): String {
        val encoded = try {
            URLEncoder.encode(value, "UTF-8")
        } catch (_: Throwable) {
            value
        }
        return url + (if (url.contains("?")) "&" else "?") + key + "=" + encoded
    }

    private fun checkSpiderSite(
        siteRaw: SiteRaw,
        configSpider: String,
        deep: Boolean,
        details: List<String>
    ): SiteCheckResult {
        val bean = siteRaw.bean
        val traces = ArrayList<RequestTrace>()
        val warnings = ArrayList<String>()
        val api = bean.api
        if (api.isBlank()) {
            return siteFail(siteRaw, "api 为空", "Spider", traces, details)
        }
        val isJs = api.endsWith(".js") || api.contains(".js?")
        val isPy = api.contains(".py")
        val channel = when {
            isJs -> "JS"
            isPy -> "Python"
            else -> "JAR"
        }
        val protocol = "Spider · $channel"
        val effectiveJar = bean.jar.ifEmpty { configSpider }

        if (isJs) {
            if (api.startsWith("http", true)) {
                val r = httpGetText(api, "JS 脚本", 2L * 1024 * 1024)
                traces.add(r.trace)
                if (!r.trace.ok) warnings.add("JS 脚本请求失败: ${r.error}")
            }
        } else if (isPy) {
            if (api.startsWith("http", true)) {
                val r = httpGetText(api, "Python 脚本", 2L * 1024 * 1024)
                traces.add(r.trace)
                if (!r.trace.ok) warnings.add("Python 脚本请求失败: ${r.error}")
            } else {
                warnings.add("Python Spider 由内置运行时加载，入口标识: $api")
            }
        } else {
            val jarRaw = effectiveJar.split(";md5;")[0].trim()
            val isImgJar = jarRaw.startsWith("img+")
            val jarUrl = jarRaw.removePrefix("img+").trim()
            val expectMd5 = effectiveJar.split(";md5;").getOrNull(1)?.trim().orEmpty()
            if (jarUrl.isEmpty()) {
                return siteFail(siteRaw, "未配置 JAR 且配置顶层 spider 为空", protocol, traces, details)
            }
            if (jarUrl.startsWith("http", true) || jarUrl.startsWith("clan://", true)) {
                val requestUrl = if (jarUrl.startsWith("clan://", true)) {
                    try {
                        ApiConfig.get().clanToAddress(jarUrl)
                    } catch (_: Throwable) {
                        jarUrl
                    }
                } else {
                    jarUrl
                }
                val probe = httpGetBinary(requestUrl, "JAR 下载", MAX_BINARY_BYTES)
                val trace = if (isImgJar) {
                    probe.trace.copy(note = (probe.trace.note + " · img+ 隐藏 JAR").trim())
                } else {
                    probe.trace
                }
                traces.add(trace)
                if (!trace.ok) {
                    return siteFail(siteRaw, "JAR 下载失败: ${trace.error}", protocol, traces, details)
                }
                if (!isImgJar) {
                    if (probe.firstBytes.size < 2 ||
                        probe.firstBytes[0] != 0x50.toByte() ||
                        probe.firstBytes[1] != 0x4B.toByte()
                    ) {
                        return siteFail(siteRaw, "JAR 文件格式异常（不是有效的 ZIP/JAR，可能返回了错误页面）", protocol, traces, details)
                    }
                    if (expectMd5.isNotEmpty() && trace.note.isEmpty()) {
                        if (!probe.md5.equals(expectMd5, true)) {
                            return siteFail(siteRaw, "JAR MD5 校验失败（期望 $expectMd5，实际 ${probe.md5}）", protocol, traces, details)
                        }
                    }
                }
            } else {
                warnings.add("JAR 使用本地/资源路径: $jarUrl")
                val localFile = if (jarUrl.startsWith("/")) File(jarUrl) else null
                if (localFile != null && !localFile.exists()) {
                    return siteFail(siteRaw, "本地 JAR 不存在: $jarUrl", protocol, traces, details)
                }
            }
        }

        if (!deep) {
            val ok = traces.none { !it.ok }
            // Spider 站点的真实站点地址由脚本内部请求决定，快速体检阶段不把 JAR / 脚本地址当作站点地址
            return SiteCheckResult(
                key = bean.key,
                name = bean.name,
                type = bean.type,
                protocol = protocol,
                api = api,
                primaryUrl = "",
                ok = ok,
                latencyMs = traces.sumOf { it.elapsedMs },
                httpStatus = traces.lastOrNull()?.status ?: 0,
                bytes = traces.sumOf { it.bytes },
                error = if (ok) "" else traces.firstOrNull { !it.ok }?.error.orEmpty(),
                warnings = warnings,
                trace = traces,
                detailLines = details
            )
        }

        // 深度模式：真正加载 Spider 并依次执行 首页 / 分类 / 详情 / 搜索，同时抓取脚本发出的真实站点请求与完整参数
        val probeBean = SourceBean()
        probeBean.key = bean.key
        probeBean.name = bean.name
        probeBean.type = bean.type
        probeBean.api = api
        probeBean.ext = bean.ext
        probeBean.jar = effectiveJar
        probeBean.playerUrl = bean.playerUrl
        probeBean.categories = bean.categories
        probeBean.timeout = bean.timeout
        val initMs = AtomicLong(0L)
        val homeMs = AtomicLong(0L)
        val categoryMs = AtomicLong(0L)
        val detailMs = AtomicLong(0L)
        val searchMs = AtomicLong(0L)
        val initErr = AtomicReference<String?>(null)
        val homeErr = AtomicReference<String?>(null)
        val categoryErr = AtomicReference<String?>(null)
        val detailErr = AtomicReference<String?>(null)
        val searchErr = AtomicReference<String?>(null)
        val homeOutRef = AtomicReference<String?>(null)
        val categoryOutRef = AtomicReference<String?>(null)
        val detailOutRef = AtomicReference<String?>(null)
        val searchOutRef = AtomicReference<String?>(null)
        val sampleClassRef = AtomicReference<String?>(null)
        val sampleVideoRef = AtomicReference<String?>(null)
        val recorderRef = AtomicReference<ProbeRequestRecorder.Session?>(null)
        val worker = Thread {
            val session = ProbeRequestRecorder.start()
            recorderRef.set(session)
            try {
                ProbeRequestRecorder.markPhase(session, "初始化")
                val t0 = SystemClock.elapsedRealtime()
                val sp: Spider? = ApiConfig.get().getCSP(probeBean)
                initMs.set(SystemClock.elapsedRealtime() - t0)
                if (sp == null || sp.javaClass.simpleName.equals("SpiderNull", true)) {
                    initErr.set("Spider 类未加载（JAR/脚本无效或类名错误）")
                    return@Thread
                }
                // 首页
                ProbeRequestRecorder.markPhase(session, "首页")
                val t1 = SystemClock.elapsedRealtime()
                try {
                    homeOutRef.set(sp.homeContent(true))
                } catch (th: Throwable) {
                    homeErr.set(th.message ?: th.javaClass.simpleName)
                }
                homeMs.set(SystemClock.elapsedRealtime() - t1)
                // 分类：取首页第一个分类执行 categoryContent，抓取分类页请求参数
                val classId = parseFirstClassId(homeOutRef.get())
                if (classId.isNotEmpty()) {
                    sampleClassRef.set(classId)
                    ProbeRequestRecorder.markPhase(session, "分类")
                    val t2 = SystemClock.elapsedRealtime()
                    try {
                        categoryOutRef.set(sp.categoryContent(classId, "1", true, HashMap<String, String>()))
                    } catch (th: Throwable) {
                        categoryErr.set(th.message ?: th.javaClass.simpleName)
                    }
                    categoryMs.set(SystemClock.elapsedRealtime() - t2)
                }
                // 详情：取分类/首页第一个视频执行 detailContent，抓取详情页请求参数
                val videoId = parseFirstVideoId(categoryOutRef.get())
                    .takeIf { it.isNotEmpty() }
                    ?: parseFirstVideoId(homeOutRef.get())
                if (videoId.isNotEmpty()) {
                    sampleVideoRef.set(videoId)
                    ProbeRequestRecorder.markPhase(session, "详情")
                    val t3 = SystemClock.elapsedRealtime()
                    try {
                        detailOutRef.set(sp.detailContent(listOf(videoId)))
                    } catch (th: Throwable) {
                        detailErr.set(th.message ?: th.javaClass.simpleName)
                    }
                    detailMs.set(SystemClock.elapsedRealtime() - t3)
                }
                // 搜索
                ProbeRequestRecorder.markPhase(session, "搜索")
                val t4 = SystemClock.elapsedRealtime()
                try {
                    searchOutRef.set(sp.searchContent("庆余年", false))
                } catch (th: Throwable) {
                    searchErr.set(th.message ?: th.javaClass.simpleName)
                }
                searchMs.set(SystemClock.elapsedRealtime() - t4)
            } catch (th: Throwable) {
                val msg = th.message ?: th.javaClass.simpleName
                if (initErr.get() == null && initMs.get() == 0L) {
                    initErr.set("初始化异常: $msg")
                } else if (homeErr.get() == null) {
                    homeErr.set(msg)
                } else if (categoryErr.get() == null) {
                    categoryErr.set(msg)
                } else if (detailErr.get() == null) {
                    detailErr.set(msg)
                } else if (searchErr.get() == null) {
                    searchErr.set(msg)
                }
            } finally {
                ProbeRequestRecorder.stop()
            }
        }
        worker.isDaemon = true
        worker.start()
        val spiderTimeoutMs = 35_000L
        worker.join(spiderTimeoutMs)
        val entryUrl = if (effectiveJar.isNotEmpty()) effectiveJar.split(";md5;")[0].trim() else api
        val jarBaseUrl = effectiveJar.split(";md5;")[0].trim().removePrefix("img+").trim()
        val scriptEntryUrl = if (isJs) api else ""
        val captured = recorderRef.get()?.let { ProbeRequestRecorder.snapshot(it) }.orEmpty()
            .filterNot { c ->
                (jarBaseUrl.isNotEmpty() && c.url == jarBaseUrl) ||
                    (scriptEntryUrl.isNotEmpty() && c.url == scriptEntryUrl)
            }
        captured.forEach { c ->
            traces.add(
                RequestTrace(
                    label = "站点请求",
                    method = c.method,
                    url = c.url,
                    status = c.status,
                    elapsedMs = c.elapsedMs,
                    bytes = c.bytes,
                    ok = c.ok,
                    error = c.error,
                    stage = c.phase,
                    query = c.query,
                    headers = c.requestHeaders,
                    requestBody = c.requestBody,
                    contentType = c.contentType,
                    responsePreview = c.responsePreview
                )
            )
        }
        if (captured.isEmpty()) {
            warnings.add("未捕获到 Spider 对外请求（可能使用非统一网络库或异步线程）")
        }
        if (worker.isAlive) {
            traces.add(
                RequestTrace(
                    label = "Spider 执行",
                    method = "EXEC",
                    url = entryUrl,
                    elapsedMs = spiderTimeoutMs,
                    ok = false,
                    error = "执行超时（${spiderTimeoutMs / 1000}s）",
                    note = "入口: $api"
                )
            )
            return siteFail(siteRaw, "Spider 执行超时（${spiderTimeoutMs / 1000}s）", protocol, traces, details).copy(warnings = warnings)
        }
        val initError = initErr.get()
        traces.add(
            RequestTrace(
                label = "Spider 初始化",
                method = "EXEC",
                url = entryUrl,
                elapsedMs = initMs.get(),
                ok = initError == null,
                error = initError.orEmpty(),
                note = "入口: $api"
            )
        )
        if (initError != null) {
            return siteFail(siteRaw, "Spider 初始化失败: $initError", protocol, traces, details).copy(warnings = warnings)
        }
        val homeOut = homeOutRef.get()?.trim().orEmpty()
        val homeError = homeErr.get()
        var ok = homeError == null && homeOut.isNotEmpty()
        var error = when {
            homeError != null -> "Spider 首页执行失败: $homeError"
            homeOut.isEmpty() -> "Spider 首页返回为空"
            else -> ""
        }
        var classCount = 0
        var itemCount = 0
        if (ok) {
            val analysis = analyzeJson(homeOut)
            if (analysis == null) {
                ok = false
                error = "Spider 首页返回内容无法解析（非 JSON）"
            } else {
                classCount = analysis.first
                itemCount = analysis.second
                if (classCount == 0 && itemCount == 0) {
                    ok = false
                    error = "Spider 首页返回空数据（可能站点失效或被拦截）"
                }
            }
        }
        val stageOutputs = ArrayList<StageOutput>()
        stageOutputs.add(
            StageOutput(
                label = "首页",
                ok = homeError == null && homeOut.isNotEmpty(),
                elapsedMs = homeMs.get(),
                output = homeOut.take(2000),
                error = homeError.orEmpty()
            )
        )
        traces.add(
            RequestTrace(
                label = "Spider 首页",
                method = "EXEC",
                url = entryUrl,
                elapsedMs = homeMs.get(),
                ok = homeError == null && homeOut.isNotEmpty() && ok,
                error = error,
                note = "分类 $classCount · 内容 $itemCount"
            )
        )

        val sampleClassId = sampleClassRef.get().orEmpty()
        val categoryOut = categoryOutRef.get()?.trim().orEmpty()
        val categoryError = categoryErr.get()
        if (sampleClassId.isNotEmpty()) {
            val categoryOk = categoryError == null && categoryOut.isNotEmpty()
            stageOutputs.add(
                StageOutput(
                    label = "分类",
                    ok = categoryOk,
                    elapsedMs = categoryMs.get(),
                    output = categoryOut.take(2000),
                    error = categoryError.orEmpty()
                )
            )
            traces.add(
                RequestTrace(
                    label = "Spider 分类",
                    method = "EXEC",
                    url = entryUrl,
                    elapsedMs = categoryMs.get(),
                    ok = categoryOk,
                    error = categoryError ?: if (categoryOut.isEmpty()) "返回为空" else "",
                    note = "tid=$sampleClassId · pg=1 · filter=true"
                )
            )
            if (!categoryOk) warnings.add("Spider 分类异常: ${categoryError ?: "返回为空"}")
        } else if (homeError == null && homeOut.isNotEmpty()) {
            warnings.add("首页返回中未解析到分类 ID，未抓取分类请求")
        }

        val sampleVideoId = sampleVideoRef.get().orEmpty()
        val detailOut = detailOutRef.get()?.trim().orEmpty()
        val detailError = detailErr.get()
        if (sampleVideoId.isNotEmpty()) {
            val detailOk = detailError == null && detailOut.isNotEmpty()
            stageOutputs.add(
                StageOutput(
                    label = "详情",
                    ok = detailOk,
                    elapsedMs = detailMs.get(),
                    output = detailOut.take(2000),
                    error = detailError.orEmpty()
                )
            )
            traces.add(
                RequestTrace(
                    label = "Spider 详情",
                    method = "EXEC",
                    url = entryUrl,
                    elapsedMs = detailMs.get(),
                    ok = detailOk,
                    error = detailError ?: if (detailOut.isEmpty()) "返回为空" else "",
                    note = "id=$sampleVideoId"
                )
            )
            if (!detailOk) warnings.add("Spider 详情异常: ${detailError ?: "返回为空"}")
        }

        val searchOut = searchOutRef.get()?.trim().orEmpty()
        val searchError = searchErr.get()
        val searchOk = searchError == null && searchOut.isNotEmpty()
        stageOutputs.add(
            StageOutput(
                label = "搜索",
                ok = searchOk,
                elapsedMs = searchMs.get(),
                output = searchOut.take(2000),
                error = searchError.orEmpty()
            )
        )
        traces.add(
            RequestTrace(
                label = "Spider 搜索",
                method = "EXEC",
                url = entryUrl,
                elapsedMs = searchMs.get(),
                ok = searchOk,
                error = searchError ?: if (searchOut.isEmpty()) "返回为空" else "",
                note = "keyword=庆余年"
            )
        )
        if (!searchOk) {
            warnings.add("Spider 搜索异常: ${searchError ?: "返回为空"}")
        } else {
            val sa = analyzeJson(searchOut)
            if (sa == null) {
                warnings.add("Spider 搜索返回内容无法解析（非 JSON）")
            } else if (sa.first == 0 && sa.second == 0) {
                warnings.add("Spider 搜索未返回结果（keyword=庆余年）")
            }
        }
        val siteUrl = captured.firstOrNull { it.ok && it.url.isNotEmpty() }?.url
            ?: captured.firstOrNull { it.url.isNotEmpty() }?.url
            ?: ""
        return SiteCheckResult(
            key = bean.key,
            name = bean.name,
            type = bean.type,
            protocol = protocol,
            api = api,
            primaryUrl = siteUrl,
            ok = ok,
            latencyMs = initMs.get() + homeMs.get() + categoryMs.get() + detailMs.get() + searchMs.get(),
            httpStatus = traces.lastOrNull { it.label == "站点请求" && it.status > 0 }?.status ?: 0,
            bytes = traces.sumOf { it.bytes },
            classCount = classCount,
            itemCount = itemCount,
            error = error,
            warnings = warnings,
            trace = traces,
            detailLines = details,
            spiderOutput = homeOut.take(300),
            stageOutputs = stageOutputs,
            sampleClassId = sampleClassId,
            sampleVideoId = sampleVideoId
        )
    }

    /** 从 Spider 首页 JSON 中取第一个分类 ID（type_id 或 id） */
    private fun parseFirstClassId(json: String?): String {
        if (json.isNullOrBlank()) return ""
        return try {
            val root = JsonParser.parseString(json.trim()).asJsonObject
            val classes = root.getAsJsonArray("class") ?: return ""
            for (el in classes) {
                if (!el.isJsonObject) continue
                val obj = el.asJsonObject
                val id = DefaultConfig.safeJsonString(obj, "type_id", "")
                    .ifEmpty { DefaultConfig.safeJsonString(obj, "id", "") }
                if (id.isNotBlank()) return id
            }
            ""
        } catch (_: Throwable) {
            ""
        }
    }

    /** 从 Spider 返回 JSON 中取第一个视频 ID（vod_id 或 id） */
    private fun parseFirstVideoId(json: String?): String {
        if (json.isNullOrBlank()) return ""
        return try {
            val root = JsonParser.parseString(json.trim()).asJsonObject
            val list = root.getAsJsonArray("list") ?: return ""
            for (el in list) {
                if (!el.isJsonObject) continue
                val obj = el.asJsonObject
                val id = DefaultConfig.safeJsonString(obj, "vod_id", "")
                    .ifEmpty { DefaultConfig.safeJsonString(obj, "id", "") }
                if (id.isNotBlank()) return id
            }
            ""
        } catch (_: Throwable) {
            ""
        }
    }

    private fun siteFail(
        siteRaw: SiteRaw,
        error: String,
        protocol: String = typeLabel(siteRaw.bean.type),
        trace: List<RequestTrace> = emptyList(),
        details: List<String> = buildSiteDetailLines(siteRaw)
    ): SiteCheckResult {
        val bean = siteRaw.bean
        return SiteCheckResult(
            key = bean.key,
            name = bean.name,
            type = bean.type,
            protocol = protocol,
            api = bean.api,
            primaryUrl = if (bean.type == 3) {
                trace.lastOrNull { it.label == "站点请求" }?.url ?: ""
            } else {
                trace.lastOrNull()?.url ?: bean.api
            },
            ok = false,
            latencyMs = trace.sumOf { it.elapsedMs },
            httpStatus = trace.lastOrNull()?.status ?: 0,
            bytes = trace.sumOf { it.bytes },
            error = error,
            trace = trace,
            detailLines = details
        )
    }

    private fun buildSiteDetailLines(siteRaw: SiteRaw): List<String> {
        val bean = siteRaw.bean
        val lines = ArrayList<String>()
        lines.add("key: ${bean.key}")
        lines.add("name: ${bean.name}")
        lines.add("type: ${bean.type} (${typeLabel(bean.type)})")
        lines.add("api: ${bean.api}")
        lines.add("searchable: ${bean.searchable} · quickSearch: ${bean.quickSearch} · filterable: ${bean.filterable} · changeable: ${bean.changeable}")
        lines.add("playerType: ${bean.playerType} · timeout: ${bean.timeout} · style: ${bean.style.ifEmpty { "默认" }}")
        if (bean.playerUrl.isNotEmpty()) lines.add("playUrl: ${bean.playerUrl}")
        lines.add("jar: ${bean.jar.ifEmpty { "（未配置）" }}")
        if (bean.ext.isNotEmpty()) {
            val oneLine = bean.ext.replace("\n", " ")
            lines.add("ext: ${oneLine.take(300)}${if (oneLine.length > 300) "…（共 ${bean.ext.length} 字符）" else ""}")
        } else {
            lines.add("ext: （空）")
        }
        val cats = bean.categories
        if (!cats.isNullOrEmpty()) lines.add("categories: ${cats.joinToString(", ")}")
        if (bean.clickSelector.isNotEmpty()) lines.add("click: ${bean.clickSelector}")
        lines.add("原始 JSON 字段:")
        for (key in siteRaw.raw.keySet()) {
            val el = siteRaw.raw.get(key)
            val value = if (el == null || el.isJsonNull) "null" else el.toString()
            val oneLine = value.replace("\n", " ")
            lines.add("  $key = ${oneLine.take(180)}${if (oneLine.length > 180) "…" else ""}")
        }
        return lines
    }

    // ===== 直播线路检测 =====

    private fun checkLiveGroup(group: LiveGroupRaw): LiveCheckResult {
        if (group.inlineChannels > 0 && group.url.isEmpty()) {
            return LiveCheckResult(
                name = group.name,
                url = group.url,
                epg = group.epg,
                ua = group.ua,
                ok = true,
                channelCount = group.inlineChannels,
                note = "内嵌频道"
            )
        }
        val url = normalizeLiveUrl(group.url)
        if (url.isEmpty()) {
            return LiveCheckResult(
                name = group.name,
                url = group.url,
                epg = group.epg,
                ua = group.ua,
                ok = false,
                error = "无有效直播地址"
            )
        }
        val res = httpGetText(url, "直播线路: ${group.name}", 2L * 1024 * 1024)
        val trace = res.trace
        if (!trace.ok) {
            return LiveCheckResult(
                name = group.name,
                url = url,
                epg = group.epg,
                ua = group.ua,
                ok = false,
                latencyMs = trace.elapsedMs,
                status = trace.status,
                error = trace.error,
                trace = listOf(trace)
            )
        }
        val analyzed = analyzeLiveBody(res.text)
        val channels = analyzed.first
        return LiveCheckResult(
            name = group.name,
            url = url,
            epg = group.epg,
            ua = group.ua,
            ok = channels > 0,
            latencyMs = trace.elapsedMs,
            status = trace.status,
            channelCount = channels,
            error = if (channels == 0) "未解析到频道" else "",
            note = analyzed.second,
            trace = listOf(trace)
        )
    }

    private fun normalizeLiveUrl(raw: String): String {
        val url = raw.trim()
        return when {
            url.startsWith("http://", true) || url.startsWith("https://", true) -> url
            url.startsWith("clan://", true) -> try {
                ApiConfig.get().clanToAddress(url)
            } catch (_: Throwable) {
                ""
            }
            url.startsWith("//") -> "http:$url"
            else -> ""
        }
    }

    private fun analyzeLiveBody(text: String): Pair<Int, String> {
        val t = text.trim()
        if (t.startsWith("{") || t.startsWith("[")) {
            try {
                val el = JsonParser.parseString(trimJson(t))
                if (el.isJsonObject) {
                    val obj = el.asJsonObject
                    var channels = 0
                    val groups = ArrayList<String>()
                    val lives = obj.get("lives")
                    if (lives != null && lives.isJsonArray) {
                        for (item in lives.asJsonArray) {
                            if (!item.isJsonObject) continue
                            val io = item.asJsonObject
                            val name = DefaultConfig.safeJsonString(io, "name", "")
                            val size = jsonArraySize(io, "channels")
                            channels += size
                            groups.add("$name($size)")
                        }
                    }
                    channels += jsonArraySize(obj, "channels")
                    if (channels == 0 && obj.has("data") && obj.get("data").isJsonObject) {
                        channels += jsonArraySize(obj.getAsJsonObject("data"), "channels")
                    }
                    if (channels > 0) {
                        return channels to if (groups.isNotEmpty()) "分组: ${groups.take(8).joinToString("、")}" else ""
                    }
                    // 有些直播 JSON 直接是 {"group":..,"channels":[...]}
                    val directGroup = DefaultConfig.safeJsonString(obj, "group", "")
                    if (channels > 0) return channels to directGroup
                } else if (el.isJsonArray) {
                    var count = 0
                    for (item in el.asJsonArray) {
                        if (!item.isJsonObject) continue
                        val io = item.asJsonObject
                        val ch = jsonArraySize(io, "channels")
                        if (ch > 0) {
                            count += ch
                        } else if (io.has("url") || io.has("urls")) {
                            count++
                        }
                    }
                    if (count > 0) return count to ""
                }
            } catch (_: Throwable) {
            }
        }
        val arr = try {
            TxtSubscribe.parseToJsonArray(text)
        } catch (_: Throwable) {
            JsonArray()
        }
        var channels = 0
        val groupNames = ArrayList<String>()
        for (g in arr) {
            if (!g.isJsonObject) continue
            val go = g.asJsonObject
            val gn = DefaultConfig.safeJsonString(go, "group", "未分组")
            val size = jsonArraySize(go, "channels")
            channels += size
            groupNames.add("$gn($size)")
        }
        val note = if (groupNames.isNotEmpty()) "分组: ${groupNames.take(8).joinToString("、")}" else ""
        return channels to note
    }

    private fun jsonArraySize(obj: JsonObject, key: String): Int {
        val el = obj.get(key)
        return if (el != null && el.isJsonArray) el.asJsonArray.size() else 0
    }

    // ===== 响应解析辅助 =====

    private fun analyzeJson(body: String): Pair<Int, Int>? {
        val text = trimJson(body)
        if (text.startsWith("[")) {
            return try {
                val arr = JsonParser.parseString(text)
                if (arr.isJsonArray) 0 to arr.asJsonArray.size() else null
            } catch (_: Throwable) {
                null
            }
        }
        if (!text.startsWith("{")) return null
        return try {
            val root = JsonParser.parseString(text)
            if (!root.isJsonObject) return null
            findJsonCounts(root.asJsonObject)
        } catch (_: Throwable) {
            null
        }
    }

    private fun findJsonCounts(obj: JsonObject): Pair<Int, Int> {
        var classes = 0
        var items = 0
        for (key in listOf("class", "classes", "types")) {
            val el = obj.get(key)
            if (el != null && el.isJsonArray) classes = maxOf(classes, el.asJsonArray.size())
        }
        for (key in listOf("list", "videos", "items")) {
            val el = obj.get(key)
            if (el != null && el.isJsonArray) items = maxOf(items, el.asJsonArray.size())
        }
        val data = obj.get("data")
        if (data != null && data.isJsonObject) {
            val sub = findJsonCounts(data.asJsonObject)
            classes = maxOf(classes, sub.first)
            items = maxOf(items, sub.second)
        }
        return classes to items
    }

    private fun analyzeXml(body: String): Pair<Int, Int> {
        val text = body.trim()
        if (!text.startsWith("<")) return -1 to -1
        val lower = text.lowercase(Locale.US)
        if (lower.contains("<html") || lower.contains("<!doctype html")) return -1 to -1
        val classes = Regex("<class\\b", RegexOption.IGNORE_CASE).findAll(text).count()
        val ty = Regex("<ty\\b", RegexOption.IGNORE_CASE).findAll(text).count()
        val videos = Regex("<video\\b", RegexOption.IGNORE_CASE).findAll(text).count()
        val items = Regex("<item\\b", RegexOption.IGNORE_CASE).findAll(text).count()
        val dl = Regex("<dl\\b", RegexOption.IGNORE_CASE).findAll(text).count()
        if (!lower.contains("<rss") && !lower.contains("<?xml") && !lower.contains("<xml") &&
            !lower.contains("<class") && !lower.contains("<video") && !lower.contains("<item") &&
            !lower.contains("<list") && !lower.contains("<ty")
        ) {
            return -1 to -1
        }
        return maxOf(classes, ty) to maxOf(videos, items, dl)
    }

    // ===== HTTP 请求 =====

    private fun client(): OkHttpClient {
        val base = OkGoHelper.getDefaultClient() ?: com.github.catvod.net.OkHttp.client()
        return base.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .writeTimeout(4, TimeUnit.SECONDS)
            .callTimeout(9, TimeUnit.SECONDS)
            .build()
    }

    private fun httpGetText(url: String, label: String, maxBytes: Long): TextHttpResult {
        val started = SystemClock.elapsedRealtime()
        val query = url.substringAfter('?', "")
        val reqHeaders = "User-Agent: okhttp/3.15"
        var response: Response? = null
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "okhttp/3.15")
                .build()
            response = client().newCall(request).execute()
            val code = response.code()
            val contentType = response.header("Content-Type").orEmpty()
            val body = response.body()
            if (!response.isSuccessful || body == null) {
                val err = if (!response.isSuccessful) "HTTP $code" else "响应体为空"
                TextHttpResult(
                    RequestTrace(
                        label = label,
                        url = url,
                        status = code,
                        elapsedMs = SystemClock.elapsedRealtime() - started,
                        ok = false,
                        error = err,
                        query = query,
                        headers = reqHeaders,
                        contentType = contentType
                    ),
                    "",
                    err
                )
            } else {
                val out = ByteArrayOutputStream()
                val stream = body.byteStream()
                val buffer = ByteArray(8192)
                var total = 0L
                var truncated = false
                while (true) {
                    val n = stream.read(buffer)
                    if (n == -1) break
                    total += n
                    if (out.size() + n > maxBytes) {
                        val allow = (maxBytes - out.size()).toInt()
                        if (allow > 0) out.write(buffer, 0, allow)
                        truncated = true
                        break
                    }
                    out.write(buffer, 0, n)
                }
                try {
                    stream.close()
                } catch (_: Throwable) {
                }
                val bytes = out.toByteArray()
                val size = if (truncated) total else bytes.size.toLong()
                val text = String(bytes, Charsets.UTF_8)
                TextHttpResult(
                    RequestTrace(
                        label = label,
                        url = url,
                        status = code,
                        elapsedMs = SystemClock.elapsedRealtime() - started,
                        bytes = size,
                        ok = true,
                        note = if (truncated) "响应过大，仅读取前 ${formatBytes(maxBytes)}" else "",
                        query = query,
                        headers = reqHeaders,
                        contentType = contentType,
                        responsePreview = if (label == "拉取配置") "" else text.take(4000)
                    ),
                    text,
                    ""
                )
            }
        } catch (th: Throwable) {
            val msg = th.message?.takeIf { it.isNotBlank() } ?: th.javaClass.simpleName
            TextHttpResult(
                RequestTrace(
                    label = label,
                    url = url,
                    elapsedMs = SystemClock.elapsedRealtime() - started,
                    ok = false,
                    error = msg,
                    query = query,
                    headers = reqHeaders
                ),
                "",
                msg
            )
        } finally {
            try {
                response?.close()
            } catch (_: Throwable) {
            }
        }
    }

    private fun httpGetBinary(url: String, label: String, maxBytes: Long): BinaryProbeResult {
        val started = SystemClock.elapsedRealtime()
        val query = url.substringAfter('?', "")
        val reqHeaders = "User-Agent: okhttp/3.15"
        var response: Response? = null
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "okhttp/3.15")
                .build()
            response = client().newCall(request).execute()
            val code = response.code()
            val contentType = response.header("Content-Type").orEmpty()
            val body = response.body()
            if (!response.isSuccessful || body == null) {
                val err = if (!response.isSuccessful) "HTTP $code" else "响应体为空"
                BinaryProbeResult(
                    RequestTrace(
                        label = label,
                        url = url,
                        status = code,
                        elapsedMs = SystemClock.elapsedRealtime() - started,
                        ok = false,
                        error = err,
                        query = query,
                        headers = reqHeaders,
                        contentType = contentType
                    )
                )
            } else {
                val digest = MessageDigest.getInstance("MD5")
                val first = ByteArray(4)
                var firstSize = 0
                val stream = body.byteStream()
                val buffer = ByteArray(16384)
                var total = 0L
                var truncated = false
                while (true) {
                    val n = stream.read(buffer)
                    if (n == -1) break
                    total += n
                    if (total > maxBytes) {
                        truncated = true
                        break
                    }
                    digest.update(buffer, 0, n)
                    if (firstSize < 4) {
                        val copy = minOf(n, 4 - firstSize)
                        System.arraycopy(buffer, 0, first, firstSize, copy)
                        firstSize += copy
                    }
                }
                try {
                    stream.close()
                } catch (_: Throwable) {
                }
                val md5 = digest.digest().joinToString("") { String.format(Locale.US, "%02x", it.toInt() and 0xFF) }
                BinaryProbeResult(
                    RequestTrace(
                        label = label,
                        url = url,
                        status = code,
                        elapsedMs = SystemClock.elapsedRealtime() - started,
                        bytes = total,
                        ok = true,
                        note = if (truncated) "文件较大，仅校验前 ${formatBytes(maxBytes)}" else "",
                        query = query,
                        headers = reqHeaders,
                        contentType = contentType
                    ),
                    total,
                    first.copyOf(firstSize),
                    if (truncated) "" else md5
                )
            }
        } catch (th: Throwable) {
            val msg = th.message?.takeIf { it.isNotBlank() } ?: th.javaClass.simpleName
            BinaryProbeResult(
                RequestTrace(
                    label = label,
                    url = url,
                    elapsedMs = SystemClock.elapsedRealtime() - started,
                    ok = false,
                    error = msg,
                    query = query,
                    headers = reqHeaders
                )
            )
        } finally {
            try {
                response?.close()
            } catch (_: Throwable) {
            }
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "-"
        return when {
            bytes < 1024L -> "${bytes}B"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%.1fKB", bytes / 1024.0)
            else -> String.format(Locale.US, "%.2fMB", bytes / (1024.0 * 1024.0))
        }
    }
}

/** 健康检查结果缓存：只持久化摘要，完整请求明细保留在内存中供当次查看 */
object ConfigHealthStore {

    private const val PREFIX = "config_health_v1_"
    private val gson = Gson()

    private fun key(apiUrl: String): String = PREFIX + MD5.encode(apiUrl)

    fun snapshot(apiUrl: String): ConfigHealthChecker.ConfigHealthSnapshot? {
        val raw: String = Hawk.get(key(apiUrl), "")
        if (raw.isEmpty()) return null
        return try {
            gson.fromJson(raw, ConfigHealthChecker.ConfigHealthSnapshot::class.java)
        } catch (_: Throwable) {
            null
        }
    }

    fun save(result: ConfigHealthChecker.ConfigCheckResult) {
        try {
            val snapshot = ConfigHealthChecker.ConfigHealthSnapshot(
                apiUrl = result.apiUrl,
                ok = result.ok,
                sitesChecked = result.sitesChecked,
                latencyMs = result.latencyMs,
                httpStatus = result.httpStatus,
                format = result.format,
                error = result.error,
                sitesTotal = result.sitesTotal,
                sitesOk = result.sitesOk,
                liveGroups = result.liveGroups,
                checkedAt = result.checkedAt,
                summary = buildSummaryText(result),
                deep = result.deep,
                sites = result.sites.map {
                    ConfigHealthChecker.SiteHealthSnapshot(
                        key = it.key,
                        name = it.name,
                        type = it.type,
                        ok = it.ok,
                        latencyMs = it.latencyMs,
                        status = it.httpStatus,
                        error = it.error,
                        protocol = it.protocol,
                        primaryUrl = it.primaryUrl,
                        api = it.api
                    )
                }
            )
            Hawk.put(key(result.apiUrl), gson.toJson(snapshot))
        } catch (_: Throwable) {
        }
    }

    fun clear(apiUrl: String) {
        Hawk.delete(key(apiUrl))
    }

    private fun buildSummaryText(result: ConfigHealthChecker.ConfigCheckResult): String {
        if (!result.ok && result.sitesTotal == 0) {
            return "体检失败: ${result.error.ifEmpty { "未知错误" }}"
        }
        val parts = ArrayList<String>()
        if (result.sitesTotal > 0) {
            if (result.sitesChecked && result.sites.isNotEmpty()) {
                parts.add("站点 ${result.sitesOk}/${result.sitesTotal} 可用")
            } else {
                parts.add("${result.sitesTotal} 个站点（未逐站体检）")
            }
        }
        if (result.liveGroups > 0) {
            val deepCount = result.liveDetails.count { it.url.startsWith("http", true) }
            if (result.deep && deepCount > 0) {
                parts.add("直播 ${result.liveDetails.count { it.ok }}/${result.liveDetails.size} 组可用")
            } else {
                parts.add("直播 ${result.liveGroups} 组")
            }
        }
        parts.add("${result.latencyMs}ms")
        if (!result.ok && result.error.isNotEmpty()) parts.add(result.error)
        return parts.joinToString(" · ")
    }
}
