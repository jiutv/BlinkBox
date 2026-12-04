package com.blinkbox.tv.data

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.blinkbox.tv.model.AppSettings
import com.blinkbox.tv.model.ConfigSource
import com.blinkbox.tv.model.EpisodeProgress
import com.blinkbox.tv.model.Favorite
import com.blinkbox.tv.model.HistoryEntry
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.model.SourceBundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.util.UUID

private val Context.dataStore by preferencesDataStore(name = "blinkbox_prefs")

class AppRepository(context: Context) {

    private val context = context.applicationContext
    private val store = context.applicationContext.dataStore
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private object Keys {
        val configUrl = stringPreferencesKey("config_url")
        val configLine = stringPreferencesKey("config_line")
        val wallpaper = stringPreferencesKey("wallpaper")
        val accentIndex = intPreferencesKey("accent_index")
        val useCustomAccent = booleanPreferencesKey("use_custom_accent")
        val customPrimaryHex = stringPreferencesKey("custom_primary_hex")
        val customSecondaryHex = stringPreferencesKey("custom_secondary_hex")
        val customHarmony = stringPreferencesKey("custom_harmony")
        val glassStrength = floatPreferencesKey("glass_strength")
        val ambientMotion = intPreferencesKey("ambient_motion")
        val dohEnabled = intPreferencesKey("doh_enabled")
        val filterAds = booleanPreferencesKey("filter_ads")
        val playerKernel = stringPreferencesKey("player_kernel")
        val playerTheme = stringPreferencesKey("player_theme")
        val favorites = stringPreferencesKey("favorites")
        val history = stringPreferencesKey("history")
        val liveFavorites = stringPreferencesKey("live_favorites")
        val searchHistory = stringPreferencesKey("search_history")
        val searchSources = stringPreferencesKey("search_sources")
        val configSources = stringPreferencesKey("config_sources")
    }

    val settings: Flow<AppSettings> = store.data.map { prefs ->
        val rawSources = decode(prefs[Keys.configSources], ListSerializer(ConfigSource.serializer())) ?: emptyList()
        // 向后迁移：如果 configSources 还没有但老 configUrl 存在，把它转成第一个点播源
        val sources = when {
            rawSources.isNotEmpty() -> rawSources
            prefs[Keys.configUrl]?.isNotBlank() == true -> listOf(
                ConfigSource(
                    name = prefs[Keys.configUrl].orEmpty().substringAfterLast('/').ifBlank { "默认源" },
                    url = prefs[Keys.configUrl].orEmpty(),
                    type = "api",
                    enabled = true,
                ),
            )
            else -> emptyList()
        }
        AppSettings(
            configUrl = prefs[Keys.configUrl].orEmpty(),
            configLine = prefs[Keys.configLine].orEmpty(),
            sources = sources,
            wallpaper = prefs[Keys.wallpaper].orEmpty(),
            accentIndex = prefs[Keys.accentIndex] ?: 0,
            useCustomAccent = prefs[Keys.useCustomAccent] ?: false,
            customPrimaryHex = prefs[Keys.customPrimaryHex],
            customSecondaryHex = prefs[Keys.customSecondaryHex],
            customHarmony = prefs[Keys.customHarmony] ?: "MONO",
            glassStrength = prefs[Keys.glassStrength] ?: 0.65f,
            ambientMotion = (prefs[Keys.ambientMotion] ?: 1) == 1,
            dohEnabled = (prefs[Keys.dohEnabled] ?: 0) == 1,
            filterAds = prefs[Keys.filterAds] ?: true,
            playerKernel = prefs[Keys.playerKernel] ?: "EXO_FFMPEG",
            playerTheme = prefs[Keys.playerTheme] ?: "LIGHT",
        )
    }

    val favorites: Flow<List<Favorite>> = store.data.map { prefs ->
        decode(prefs[Keys.favorites], ListSerializer(Favorite.serializer())) ?: emptyList()
    }

    val history: Flow<List<HistoryEntry>> = store.data.map { prefs ->
        (decode(prefs[Keys.history], ListSerializer(HistoryEntry.serializer())) ?: emptyList())
            .sortedByDescending { it.updatedAt }
    }

    val liveFavorites: Flow<Set<String>> = store.data.map { prefs ->
        (decode(prefs[Keys.liveFavorites], ListSerializer(String.serializer())) ?: emptyList()).toSet()
    }

    val searchHistory: Flow<List<String>> = store.data.map { prefs ->
        decode(prefs[Keys.searchHistory], ListSerializer(String.serializer())) ?: emptyList()
    }

    /** null = 未设置过，视为全部可搜索站点；非 null = 用户显式勾选的站点 key。 */
    val searchSources: Flow<Set<String>?> = store.data.map { prefs ->
        decode(prefs[Keys.searchSources], ListSerializer(String.serializer()))?.toSet()
    }

    suspend fun setSearchSources(keys: Set<String>?) {
        store.edit { prefs ->
            if (keys == null) {
                prefs.remove(Keys.searchSources)
            } else {
                prefs[Keys.searchSources] = json.encodeToString(
                    ListSerializer(String.serializer()),
                    keys.toList(),
                )
            }
        }
    }

    suspend fun addSearchHistory(keyword: String) {
        val word = keyword.trim()
        if (word.isBlank()) return
        val next = (listOf(word) + searchHistory.first().filterNot { it == word }).take(20)
        store.edit { prefs ->
            prefs[Keys.searchHistory] = json.encodeToString(ListSerializer(String.serializer()), next)
        }
    }

    suspend fun removeSearchHistory(keyword: String) {
        val next = searchHistory.first().filterNot { it == keyword }
        store.edit { prefs ->
            prefs[Keys.searchHistory] = json.encodeToString(ListSerializer(String.serializer()), next)
        }
    }

    suspend fun clearSearchHistory() {
        store.edit { prefs -> prefs.remove(Keys.searchHistory) }
    }

    suspend fun currentSettings(): AppSettings = settings.first()

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val next = transform(currentSettings())
        store.edit { prefs ->
            prefs[Keys.configUrl] = next.configUrl
            prefs[Keys.configLine] = next.configLine
            prefs[Keys.configSources] = json.encodeToString(ListSerializer(ConfigSource.serializer()), next.sources)
            prefs[Keys.wallpaper] = next.wallpaper
            prefs[Keys.accentIndex] = next.accentIndex
            prefs[Keys.useCustomAccent] = next.useCustomAccent
            val customHex = next.customPrimaryHex
            if (customHex != null) {
                prefs[Keys.customPrimaryHex] = customHex
            } else {
                prefs.remove(Keys.customPrimaryHex)
            }
            val secondaryHex = next.customSecondaryHex
            if (secondaryHex != null) {
                prefs[Keys.customSecondaryHex] = secondaryHex
            } else {
                prefs.remove(Keys.customSecondaryHex)
            }
            prefs[Keys.customHarmony] = next.customHarmony
            prefs[Keys.glassStrength] = next.glassStrength
            prefs[Keys.ambientMotion] = if (next.ambientMotion) 1 else 0
            prefs[Keys.dohEnabled] = if (next.dohEnabled) 1 else 0
            prefs[Keys.filterAds] = next.filterAds
            prefs[Keys.playerKernel] = next.playerKernel
            prefs[Keys.playerTheme] = next.playerTheme
        }
    }

    suspend fun updateConfigSources(sources: List<ConfigSource>) {
        store.edit { prefs ->
            prefs[Keys.configSources] = json.encodeToString(ListSerializer(ConfigSource.serializer()), sources)
            // 一旦使用多源管理，就停用旧的单仓入口，避免删除全部源后又从旧地址复活
            prefs[Keys.configUrl] = ""
        }
    }

    suspend fun exportSources(uri: Uri): Int = withContext(Dispatchers.IO) {
        val sources = currentSettings().sources
        val text = json.encodeToString(SourceBundle.serializer(), SourceBundle(sources = sources))
        context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(text) }
            ?: error("无法写入文件")
        sources.size
    }

    /** 读取导入文件并与现有源合并，按 URL 去重，返回合并后的列表（已持久化）。 */
    suspend fun importSources(uri: Uri): List<ConfigSource> = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: error("无法读取文件")
        val bundle = json.decodeFromString(SourceBundle.serializer(), text)
        val existing = currentSettings().sources
        val urls = existing.map { it.url.trim() }.toMutableSet()
        var order = existing.size
        val merged = existing.toMutableList()
        bundle.sources.forEach { source ->
            val url = source.url.trim()
            if (url.isNotBlank() && urls.add(url)) {
                merged += source.copy(id = UUID.randomUUID().toString(), url = url, order = order++)
            }
        }
        updateConfigSources(merged)
        merged
    }

    suspend fun toggleFavorite(item: MediaItem): Boolean {
        val current = favorites.first().toMutableList()
        val existing = current.any { it.siteKey == item.siteKey && it.id == item.id }
        if (existing) {
            current.removeAll { it.siteKey == item.siteKey && it.id == item.id }
        } else {
            current.add(
                0,
                Favorite(
                    siteKey = item.siteKey,
                    id = item.id,
                    name = item.name,
                    siteName = item.siteName,
                    poster = item.poster,
                    remarks = item.remarks,
                    artSeed = item.artSeed,
                    addedAt = System.currentTimeMillis(),
                ),
            )
        }
        store.edit { prefs -> prefs[Keys.favorites] = json.encodeToString(ListSerializer(Favorite.serializer()), current) }
        return !existing
    }

    /** 点击即写入历史：已有记录时保持原进度，没有则先建一条 0 进度记录。 */
    suspend fun ensureHistory(item: MediaItem) {
        store.edit { prefs ->
            val all = decode(prefs[Keys.history], ListSerializer(HistoryEntry.serializer())) ?: emptyList()
            if (all.any { it.siteKey == item.siteKey && it.id == item.id }) return@edit
            val entry = HistoryEntry(
                siteKey = item.siteKey,
                id = item.id,
                name = item.name,
                siteName = item.siteName,
                poster = item.poster,
                artSeed = item.artSeed,
                updatedAt = System.currentTimeMillis(),
            )
            prefs[Keys.history] = json.encodeToString(
                ListSerializer(HistoryEntry.serializer()),
                (listOf(entry) + all).take(60),
            )
        }
    }

    suspend fun recordPlayback(
        item: MediaItem,
        episodeName: String,
        positionMs: Long,
        durationMs: Long,
    ) {
        if (positionMs < 0L) return
        val finished = durationMs > 0L && positionMs >= durationMs * 0.95
        val now = System.currentTimeMillis()
        // 读改写放在同一次 edit 里，避免「5 秒轮询」和「本集播完」同时写入时互相覆盖
        store.edit { prefs ->
            val all = decode(prefs[Keys.history], ListSerializer(HistoryEntry.serializer())) ?: emptyList()
            val existing = all.firstOrNull { it.siteKey == item.siteKey && it.id == item.id }
            val switchedEpisode = episodeName.isNotBlank() &&
                existing != null && existing.episodeName != episodeName
            // position/duration 都为 0 表示“刚点开这一集”：只把记录提到最前，不动已有进度
            val touchTarget = existing?.takeIf {
                positionMs <= 0L && durationMs <= 0L && it.episodeName == episodeName
            }
            if (touchTarget != null) {
                val next = listOf(touchTarget.copy(updatedAt = now)) +
                    all.filterNot { it.siteKey == item.siteKey && it.id == item.id }
                prefs[Keys.history] = json.encodeToString(ListSerializer(HistoryEntry.serializer()), next.take(60))
                return@edit
            }
            // AVBox 规则：刚开播的几秒不记，避免历史被 0~5 秒的记录占满；
            // 但切到新一集时要更新“看到哪一集”，即使只看了几秒，否则自动连播后会指回上一集
            val minimum = if (durationMs > 0L) minOf(30_000L, (durationMs * 0.3).toLong()) else 0L
            if (!finished && !switchedEpisode && positionMs < minimum) {
                return@edit
            }
            // 刚点开时 duration 还是 0，沿用这一集已保存的时长，避免进度显示被清零
            val savedDuration = existing?.episodePositions?.get(episodeName)?.durationMs
                ?: existing?.takeIf { it.episodeName == episodeName }?.durationMs
                ?: 0L
            val effectiveDuration = if (durationMs > 0L) durationMs else savedDuration
            val positions = existing?.episodePositions.orEmpty().toMutableMap()
            if (episodeName.isNotBlank()) {
                positions[episodeName] = EpisodeProgress(
                    positionMs = if (finished) durationMs else positionMs,
                    durationMs = effectiveDuration,
                    updatedAt = now,
                )
                // 一部剧可能有几百集，只保留最近 300 集进度
                if (positions.size > 300) {
                    val keep = positions.entries
                        .sortedByDescending { it.value.updatedAt }
                        .take(300)
                        .map { it.key }
                        .toSet()
                    positions.keys.retainAll(keep)
                }
            }
            val entry = HistoryEntry(
                siteKey = item.siteKey,
                id = item.id,
                name = item.name,
                siteName = item.siteName,
                poster = item.poster,
                artSeed = item.artSeed,
                episodeName = episodeName,
                positionMs = if (finished) durationMs else positionMs,
                durationMs = effectiveDuration,
                updatedAt = now,
                episodePositions = positions.toMap(),
            )
            val trimmed = (listOf(entry) + all.filterNot { it.siteKey == item.siteKey && it.id == item.id }).take(60)
            prefs[Keys.history] = json.encodeToString(ListSerializer(HistoryEntry.serializer()), trimmed)
        }
    }

    suspend fun clearHistory() {
        store.edit { prefs -> prefs.remove(Keys.history) }
    }

    suspend fun removeHistory(siteKey: String, id: String) {
        val current = history.first().filterNot { it.siteKey == siteKey && it.id == id }
        store.edit { prefs ->
            prefs[Keys.history] = json.encodeToString(ListSerializer(HistoryEntry.serializer()), current)
        }
    }

    suspend fun removeHistory(entries: List<HistoryEntry>) {
        if (entries.isEmpty()) return
        val keys = entries.map { it.siteKey to it.id }.toSet()
        val current = history.first().filterNot { keys.contains(it.siteKey to it.id) }
        store.edit { prefs ->
            prefs[Keys.history] = json.encodeToString(ListSerializer(HistoryEntry.serializer()), current)
        }
    }

    suspend fun removeFavorite(siteKey: String, id: String) {
        val current = favorites.first().filterNot { it.siteKey == siteKey && it.id == id }
        store.edit { prefs ->
            prefs[Keys.favorites] = json.encodeToString(ListSerializer(Favorite.serializer()), current)
        }
    }

    suspend fun removeFavorites(items: List<Favorite>) {
        if (items.isEmpty()) return
        val keys = items.map { it.siteKey to it.id }.toSet()
        val current = favorites.first().filterNot { keys.contains(it.siteKey to it.id) }
        store.edit { prefs ->
            prefs[Keys.favorites] = json.encodeToString(ListSerializer(Favorite.serializer()), current)
        }
    }

    suspend fun clearFavorites() {
        store.edit { prefs -> prefs.remove(Keys.favorites) }
    }

    suspend fun toggleLiveFavorite(key: String): Boolean {
        if (key.isBlank()) return false
        val current = liveFavorites.first().toMutableSet()
        val added = current.add(key)
        if (!added) current.remove(key)
        store.edit { prefs ->
            prefs[Keys.liveFavorites] = json.encodeToString(ListSerializer(String.serializer()), current.toList())
        }
        return added
    }

    suspend fun replaceAll(
        settings: AppSettings,
        favorites: List<Favorite>,
        history: List<HistoryEntry>,
        liveFavorites: Set<String>,
    ) {
        store.edit { prefs ->
            prefs[Keys.configUrl] = settings.configUrl
            prefs[Keys.configLine] = settings.configLine
            prefs[Keys.wallpaper] = settings.wallpaper
            prefs[Keys.accentIndex] = settings.accentIndex
            prefs[Keys.glassStrength] = settings.glassStrength
            prefs[Keys.ambientMotion] = if (settings.ambientMotion) 1 else 0
            prefs[Keys.dohEnabled] = if (settings.dohEnabled) 1 else 0
            prefs[Keys.favorites] = json.encodeToString(ListSerializer(Favorite.serializer()), favorites)
            prefs[Keys.history] = json.encodeToString(ListSerializer(HistoryEntry.serializer()), history)
            prefs[Keys.liveFavorites] = json.encodeToString(ListSerializer(String.serializer()), liveFavorites.toList())
        }
    }

    private fun <T> decode(raw: String?, serializer: kotlinx.serialization.KSerializer<T>): T? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString(serializer, raw) }.getOrNull()
    }
}
