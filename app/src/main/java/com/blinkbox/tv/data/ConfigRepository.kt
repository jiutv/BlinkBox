package com.blinkbox.tv.data

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.blinkbox.tv.model.ConfigLine
import com.blinkbox.tv.model.ConfigSource
import com.blinkbox.tv.model.LiveGroup
import com.blinkbox.tv.model.ParseConfig
import com.blinkbox.tv.model.ProxyRule
import com.blinkbox.tv.model.SiteConfig
import com.blinkbox.tv.model.TvBoxConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

private val Context.configDataStore by preferencesDataStore(name = "blinkbox_config")

/** 多源加载成功后缓存每个源的原始配置，冷启动时重新合并，避免只恢复最后一个源。 */
@Serializable
private data class CachedSource(val url: String, val raw: String)

/**
 * 配置生命周期：归一化 → 请求/读取 → 解码 → 解析 → 校验 → 差异写入 → 保留上一份。
 *
 * 对齐 AVBox 的配置加载能力：
 * - `clan://` / `file://` / `content://` / 免协议头地址；
 * - `;pk;` 密钥、Base64 包裹、AES 加密配置；
 * - `urls` 聚合配置仓：按顺序尝试所有线路（支持嵌套），可记住用户选择的线路；
 * - 配置内 `hosts` 域名映射立即生效。
 *
 * 只有校验通过的配置才会替换当前配置；失败时上一份配置仍然可用。
 */
class ConfigRepository(
    private val context: Context,
    private val api: TvBoxApi,
) {

    private val store = context.applicationContext.configDataStore
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    sealed interface LoadResult {
        data class Success(
            val config: TvBoxConfig,
            val fromCache: Boolean,
            val raw: String = "",
        ) : LoadResult
        data class Failure(val message: String, val keptLastGood: Boolean) : LoadResult
    }

    data class Status(
        val sourceUrl: String = "",
        val fetchedAt: Long = 0L,
        val hasLastGood: Boolean = false,
        val hasRollback: Boolean = false,
    )

    private data class Fetched(
        val raw: String,
        val etag: String?,
        val notModified: Boolean,
    )

    private data class LoadedLine(
        val line: ConfigLine,
        val config: TvBoxConfig,
        val raw: String,
        val url: String,
        val etag: String?,
    )

    suspend fun stored(): TvBoxConfig? {
        val prefs = store.data.first()

        // 多源缓存优先：重新解析每个源的原始配置再合并，保证离线启动仍是完整结果
        val cachedRaw = prefs[Keys.sourcesCache].orEmpty()
        if (cachedRaw.isNotBlank()) {
            val entries = runCatching {
                json.decodeFromString(ListSerializer(CachedSource.serializer()), cachedRaw)
            }.getOrDefault(emptyList())
            val configs = entries.mapNotNull { entry ->
                withContext(Dispatchers.Default) {
                    runCatching { ConfigParser.parse(entry.raw, entry.url) }.getOrNull()
                }
            }
            if (configs.isNotEmpty()) {
                val merged = mergeConfigs(configs)
                applyNetwork(merged)
                return merged
            }
        }

        val raw = prefs[Keys.current].orEmpty()
        if (raw.isBlank()) return null
        val source = prefs[Keys.sourceUrl].orEmpty()
        val config = withContext(Dispatchers.Default) {
            runCatching { ConfigParser.parse(raw, source.ifBlank { null }) }.getOrNull()
        } ?: return null
        applyNetwork(config)
        return config
    }

    suspend fun status(): Status {
        val prefs = store.data.first()
        return Status(
            sourceUrl = prefs[Keys.sourceUrl].orEmpty(),
            fetchedAt = prefs[Keys.fetchedAt] ?: 0L,
            hasLastGood = !prefs[Keys.current].isNullOrBlank() ||
                !prefs[Keys.sourcesCache].isNullOrBlank(),
            hasRollback = !prefs[Keys.previous].isNullOrBlank() ||
                !prefs[Keys.sourcesPrevious].isNullOrBlank(),
        )
    }

    suspend fun load(
        url: String,
        preferredLine: String? = null,
        persist: Boolean = true,
    ): LoadResult {
        val target = url.trim()
        if (target.isBlank()) return LoadResult.Failure("配置地址为空", keptLastGood = false)

        val prefs = store.data.first()
        val currentRaw = prefs[Keys.current].orEmpty()
        val resolved = ConfigCodec.resolve(target)
        val etag = prefs[Keys.etag].takeIf { prefs[Keys.sourceUrl] == resolved.url }

        val fetched = fetch(resolved, etag).getOrElse { error ->
            return LoadResult.Failure(networkMessage(error), keptLastGood = currentRaw.isNotBlank())
        }

        if (fetched.notModified && currentRaw.isNotBlank()) {
            val config = withContext(Dispatchers.Default) {
                runCatching { ConfigParser.parse(currentRaw, prefs[Keys.sourceUrl]) }.getOrNull()
            } ?: return LoadResult.Failure("缓存配置解析失败", keptLastGood = false)
            if (persist) {
                store.edit { it[Keys.fetchedAt] = System.currentTimeMillis() }
            }
            applyNetwork(config)
            return LoadResult.Success(config, fromCache = true, raw = currentRaw)
        }

        val (raw, parsed) = withContext(Dispatchers.Default) {
            val decoded = ConfigCodec.decode(fetched.raw, resolved.key)
            decoded to runCatching { ConfigParser.parse(decoded, resolved.url) }
        }
        var config = parsed.getOrElse { error ->
            Diagnostics.log("config", "解析失败：${readable(error)}")
            return LoadResult.Failure(
                "配置解析失败：${readable(error)}",
                keptLastGood = currentRaw.isNotBlank(),
            )
        }
        var finalRaw = raw
        var finalUrl = resolved.url
        var finalEtag = fetched.etag

        if (config.depotLines.isNotEmpty()) {
            val lines = config.depotLines
            val picked = loadFromDepot(lines, preferredLine) ?: return LoadResult.Failure(
                "配置仓库的所有线路都不可用",
                keptLastGood = currentRaw.isNotBlank(),
            )
            config = picked.config.copy(
                depotLines = lines,
                activeLineUrl = picked.line.url,
                warnings = (config.warnings + picked.config.warnings + "配置仓库：已使用线路「${picked.line.name}」")
                    .distinct(),
            )
            finalRaw = picked.raw
            finalUrl = picked.url
            finalEtag = picked.etag
        }

        if (config.remoteSites.isEmpty() && config.lives.isEmpty() && config.spiderSites.isEmpty()) {
            val reason = if (config.sites.isNotEmpty()) {
                "站点类型暂不支持（当前支持 type 0/1 直连接口，type 3 Spider JAR）"
            } else {
                "没有可用的点播或直播源"
            }
            return LoadResult.Failure("配置中没有可用内容：$reason", keptLastGood = currentRaw.isNotBlank())
        }

        if (persist) {
            store.edit { prefs ->
                if (currentRaw.isNotBlank()) prefs[Keys.previous] = currentRaw
                prefs[Keys.current] = finalRaw
                prefs[Keys.etag] = finalEtag.orEmpty()
                prefs[Keys.sourceUrl] = finalUrl
                prefs[Keys.fetchedAt] = System.currentTimeMillis()
            }
        }
        applyNetwork(config)
        return LoadResult.Success(config, fromCache = false, raw = finalRaw).also {
            Diagnostics.log(
                "config",
                "加载成功 sites=${config.remoteSites.size} lives=${config.lives.size} parses=${config.parses.size}",
            )
        }
    }

    /**
     * 依次尝试配置仓库中的每条线路，优先用户指定的线路；嵌套仓库会展开后继续尝试。
     */
    private suspend fun loadFromDepot(lines: List<ConfigLine>, preferredLine: String?): LoadedLine? {
        val queue = ArrayDeque<ConfigLine>()
        preferredLine?.let { preferred ->
            lines.firstOrNull { it.url == preferred }?.let { queue.addLast(it) }
        }
        lines.forEach { queue.addLast(it) }
        val visited = mutableSetOf<String>()
        while (queue.isNotEmpty() && visited.size < MAX_DEPOT_LINES) {
            val line = queue.removeFirst()
            if (!visited.add(line.url)) continue
            val resolved = ConfigCodec.resolve(line.url)
            val fetched = fetch(resolved, null).getOrElse {
                Diagnostics.log("config", "仓库线路不可用：${line.name}（${readable(it)}）")
                continue
            }
            if (fetched.notModified) continue
            val decoded = withContext(Dispatchers.Default) {
                runCatching {
                    val raw = ConfigCodec.decode(fetched.raw, resolved.key)
                    raw to ConfigParser.parse(raw, resolved.url)
                }
            }
            if (decoded.isFailure) {
                Diagnostics.log(
                    "config",
                    "仓库线路解析失败：${line.name}（${readable(decoded.exceptionOrNull()!!)}）",
                )
                continue
            }
            val (raw, parsed) = decoded.getOrThrow()
            if (parsed.depotLines.isNotEmpty()) {
                parsed.depotLines.forEach { queue.addLast(it) }
                continue
            }
            if (parsed.remoteSites.isEmpty() && parsed.lives.isEmpty() && parsed.spiderSites.isEmpty()) {
                Diagnostics.log("config", "仓库线路没有可用内容：${line.name}")
                continue
            }
            return LoadedLine(line, parsed, raw, resolved.url, fetched.etag)
        }
        return null
    }

    private suspend fun fetch(resolved: ConfigCodec.Resolved, etag: String?): Result<Fetched> =
        withContext(Dispatchers.IO) {
            runCatching {
                when {
                    resolved.url.startsWith("content://") -> Fetched(readContent(resolved.url), null, false)
                    resolved.url.startsWith("file://") -> {
                        val path = resolved.localPath ?: Uri.decode(resolved.url.removePrefix("file://"))
                        Fetched(File(path).readText(), null, false)
                    }
                    else -> {
                        val response = api.fetchConfigRaw(resolved.url, etag).getOrThrow()
                        Fetched(response.raw.orEmpty(), response.etag, response.notModified)
                    }
                }
            }
        }

    private fun readContent(url: String): String =
        context.contentResolver.openInputStream(Uri.parse(url))?.bufferedReader()?.use { it.readText() }
            ?: error("无法读取本地配置")

    suspend fun rollback(): TvBoxConfig? {
        val prefs = store.data.first()

        // 多源回滚：恢复上一份源缓存并重新合并
        val previousSources = prefs[Keys.sourcesPrevious].orEmpty()
        if (previousSources.isNotBlank()) {
            val entries = runCatching {
                json.decodeFromString(ListSerializer(CachedSource.serializer()), previousSources)
            }.getOrDefault(emptyList())
            val configs = entries.mapNotNull { entry ->
                withContext(Dispatchers.Default) {
                    runCatching { ConfigParser.parse(entry.raw, entry.url) }.getOrNull()
                }
            }
            if (configs.isNotEmpty()) {
                store.edit { current ->
                    current[Keys.sourcesPrevious] = prefs[Keys.sourcesCache].orEmpty()
                    current[Keys.sourcesCache] = previousSources
                    current[Keys.fetchedAt] = System.currentTimeMillis()
                }
                val merged = mergeConfigs(configs)
                applyNetwork(merged)
                return merged
            }
        }

        val previous = prefs[Keys.previous].orEmpty()
        if (previous.isBlank()) return null
        val current = prefs[Keys.current].orEmpty()
        val source = prefs[Keys.sourceUrl].orEmpty()
        val config = withContext(Dispatchers.Default) {
            runCatching { ConfigParser.parse(previous, source.ifBlank { null }) }.getOrNull()
        } ?: return null

        store.edit { prefs ->
            prefs[Keys.current] = previous
            if (current.isNotBlank()) prefs[Keys.previous] = current else prefs.remove(Keys.previous)
            prefs[Keys.etag] = ""
            prefs[Keys.fetchedAt] = System.currentTimeMillis()
        }
        applyNetwork(config)
        return config
    }

    private fun applyNetwork(config: TvBoxConfig) {
        ConfigHeaders.update(config.headers)
        ProxyRules.update(config.proxy)
        HostMapper.update(config.hosts)
        DohResolver.updateServers(config.doh)
        VideoParseRuler.update(config.rules)
        M3u8.updateAds(config.ads)
        AdBlocker.update(config.ads)
    }

    private fun networkMessage(error: Throwable): String = when (error) {
        is UnknownHostException -> "无法解析配置域名，请检查网络"
        is SocketTimeoutException -> "配置请求超时"
        is ConnectException -> "配置服务器连接失败"
        else -> readable(error)
    }

    private fun readable(error: Throwable): String =
        error.message.orEmpty()
            .lineSequence()
            .firstOrNull()
            ?.trim()
            ?.take(160)
            ?.takeIf { it.isNotBlank() }
            ?: "格式错误"

    /**
     * 多源加载：按 type 分组，分别加载后合并。
     * api 源合并 sites/parses/rules/hosts/doh/ads，后到的覆盖先到的同 key；
     * live 源合并 lives 列表；
     * 返回合并后的 TvBoxConfig。任一条源失败不影响其他源继续。
     */
    suspend fun loadSources(
        sources: List<ConfigSource>,
        preferredLine: String? = null,
    ): LoadResult {
        val enabled = sources.filter { it.enabled && it.url.isNotBlank() }
        if (enabled.isEmpty()) {
            store.edit { it.remove(Keys.sourcesCache) }
            return LoadResult.Failure("没有启用的配置源", keptLastGood = true)
        }

        val configs = mutableListOf<TvBoxConfig>()
        val cached = mutableListOf<CachedSource>()
        val liveFromSources = mutableListOf<LiveGroup>()
        val warnings = mutableListOf<String>()

        for (src in enabled.sortedBy { it.order }) {
            val label = src.name.ifBlank { src.url.substringAfterLast('/').ifBlank { src.url } }
            if (src.type == "live") {
                loadLiveSource(src, label, cached, liveFromSources, warnings)
                continue
            }
            val loadOne = runCatching {
                load(src.url, preferredLine = preferredLine, persist = false)
            }.getOrNull()
            when (loadOne) {
                is LoadResult.Success -> {
                    Diagnostics.log("config", "加载源成功：$label")
                    configs.add(loadOne.config)
                    if (loadOne.raw.isNotBlank()) cached.add(CachedSource(src.url, loadOne.raw))
                }
                is LoadResult.Failure -> {
                    Diagnostics.log("config", "加载源失败：$label - ${loadOne.message}")
                    warnings.add("源「$label」加载失败")
                }
                null -> {
                    warnings.add("源「$label」加载异常")
                }
            }
        }

        if (configs.isEmpty() && liveFromSources.isEmpty()) {
            val detail = warnings.take(2).joinToString("；").ifBlank { "没有可用内容" }
            return LoadResult.Failure("所有配置源都加载失败：$detail", keptLastGood = true)
        }

        val base = mergeConfigs(configs)
        val depot = configs.firstOrNull { it.depotLines.isNotEmpty() }
        val merged = base.copy(
            lives = (base.lives + liveFromSources)
                .distinctBy { it.name to it.sourceUrl },
            depotLines = depot?.depotLines.orEmpty(),
            activeLineUrl = depot?.activeLineUrl,
            warnings = warnings,
        )
        // 合并结果整体缓存：冷启动不再只恢复最后一个源
        store.edit { prefs ->
            val previousCache = prefs[Keys.sourcesCache].orEmpty()
            val nextCache = json.encodeToString(
                ListSerializer(CachedSource.serializer()),
                cached,
            )
            if (previousCache.isNotBlank() && previousCache != nextCache) {
                prefs[Keys.sourcesPrevious] = previousCache
            }
            prefs[Keys.sourcesCache] = nextCache
            prefs[Keys.fetchedAt] = System.currentTimeMillis()
            prefs[Keys.sourceUrl] = "multi(${enabled.size})"
        }
        applyNetwork(merged)
        return LoadResult.Success(merged, fromCache = false)
    }

    /**
     * 直播源分流：M3U/TXT 直链交给 LiveRepository 按 url 拉取；
     * TVBox JSON（含 lives）则解析出 lives 合并进结果。
     * 不经过 ConfigParser，避免把频道文本当配置解析而整源失败。
     */
    private suspend fun loadLiveSource(
        src: ConfigSource,
        label: String,
        cached: MutableList<CachedSource>,
        liveGroups: MutableList<LiveGroup>,
        warnings: MutableList<String>,
    ) {
        val text = runCatching { api.fetchText(src.url).getOrThrow() }.getOrNull()
        if (text.isNullOrBlank()) {
            Diagnostics.log("config", "直播源失败：$label")
            warnings.add("直播源「$label」加载失败")
            return
        }
        val trimmed = text.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            val parsed = runCatching { ConfigParser.parse(trimmed, src.url) }.getOrNull()
            if (parsed != null && parsed.lives.isNotEmpty()) {
                liveGroups.addAll(parsed.lives)
                cached.add(CachedSource(src.url, trimmed))
            } else {
                warnings.add("直播源「$label」不是有效的 TVBox 直播配置")
            }
            return
        }
        // 纯 M3U/TXT：保留源地址，同时缓存一份最小 JSON 供冷启动恢复
        liveGroups.add(LiveGroup(name = label, sourceUrl = src.url))
        val synthetic = buildJsonObject {
            putJsonArray("lives") {
                addJsonObject {
                    put("name", label)
                    put("url", src.url)
                }
            }
        }.toString()
        cached.add(CachedSource(src.url, synthetic))
    }

    /** 合并多个 TvBoxConfig。后到的站点/直播按 key 覆盖先到的。 */
    private fun mergeConfigs(list: List<TvBoxConfig>): TvBoxConfig {
        val spider = list.firstNotNullOfOrNull { it.spider }
        val wallpaper = list.firstNotNullOfOrNull { it.wallpaper }
        val logo = list.firstNotNullOfOrNull { it.logo }
        val notice = list.firstNotNullOfOrNull { it.notice }
        val sites = linkedMapOf<String, SiteConfig>()
        val lives = linkedMapOf<String, LiveGroup>()
        val parses = linkedMapOf<String, ParseConfig>()
        val hosts = linkedSetOf<String>()
        val ads = linkedSetOf<String>()
        val rules = linkedSetOf<String>()
        val doh = linkedSetOf<String>()
        val proxy = linkedMapOf<String, ProxyRule>()
        val headers = mutableMapOf<String, String>()
        val flags = linkedSetOf<String>()
        for (c in list) {
            c.sites.forEach { sites[it.key] = it }
            c.lives.forEach { lives[it.name] = it }
            c.parses.forEach { parses[it.name] = it }
            hosts.addAll(c.hosts)
            ads.addAll(c.ads)
            rules.addAll(c.rules)
            doh.addAll(c.doh)
            c.proxy.forEach { proxy["${it.name}|${it.hosts}|${it.urls}"] = it }
            headers.putAll(c.headers)
            flags.addAll(c.flags)
        }
        return TvBoxConfig(
            spider = spider,
            wallpaper = wallpaper,
            logo = logo,
            notice = notice,
            sites = sites.values.toList(),
            lives = lives.values.toList(),
            parses = parses.values.toList(),
            flags = flags.toList(),
            hosts = hosts.toList(),
            ads = ads.toList(),
            rules = rules.toList(),
            doh = doh.toList(),
            proxy = proxy.values.toList(),
            headers = headers,
        )
    }

    private companion object {
        const val MAX_DEPOT_LINES = 24
    }

    private object Keys {
        val current = stringPreferencesKey("config_current")
        val previous = stringPreferencesKey("config_previous")
        val etag = stringPreferencesKey("config_etag")
        val sourceUrl = stringPreferencesKey("config_source_url")
        val fetchedAt = longPreferencesKey("config_fetched_at")
        val sourcesCache = stringPreferencesKey("config_sources_cache")
        val sourcesPrevious = stringPreferencesKey("config_sources_previous")
    }
}
