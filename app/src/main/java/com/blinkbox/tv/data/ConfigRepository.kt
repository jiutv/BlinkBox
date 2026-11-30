package com.blinkbox.tv.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.blinkbox.tv.model.TvBoxConfig
import kotlinx.coroutines.flow.first

private val Context.configDataStore by preferencesDataStore(name = "blinkbox_config")

/**
 * 配置生命周期：请求 → 解析 → 校验 → 差异写入 → 保留上一份。
 *
 * 只有校验通过的配置才会替换当前配置；失败时上一份配置仍然可用。
 */
class ConfigRepository(
    context: Context,
    private val api: TvBoxApi,
) {

    private val store = context.applicationContext.configDataStore

    sealed interface LoadResult {
        data class Success(val config: TvBoxConfig, val fromCache: Boolean) : LoadResult
        data class Failure(val message: String, val keptLastGood: Boolean) : LoadResult
    }

    data class Status(
        val sourceUrl: String = "",
        val fetchedAt: Long = 0L,
        val hasLastGood: Boolean = false,
        val hasRollback: Boolean = false,
    )

    suspend fun stored(): TvBoxConfig? {
        val prefs = store.data.first()
        val raw = prefs[Keys.current].orEmpty()
        if (raw.isBlank()) return null
        val source = prefs[Keys.sourceUrl].orEmpty()
        return runCatching { ConfigParser.parse(raw, source.ifBlank { null }) }.getOrNull()
    }

    suspend fun status(): Status {
        val prefs = store.data.first()
        return Status(
            sourceUrl = prefs[Keys.sourceUrl].orEmpty(),
            fetchedAt = prefs[Keys.fetchedAt] ?: 0L,
            hasLastGood = !prefs[Keys.current].isNullOrBlank(),
            hasRollback = !prefs[Keys.previous].isNullOrBlank(),
        )
    }

    suspend fun load(url: String): LoadResult {
        val target = url.trim()
        if (target.isBlank()) return LoadResult.Failure("配置地址为空", keptLastGood = false)

        val prefs = store.data.first()
        val currentRaw = prefs[Keys.current].orEmpty()
        val etag = prefs[Keys.etag].takeIf { prefs[Keys.sourceUrl] == target }

        val fetched = api.fetchConfigRaw(target, etag).getOrElse { error ->
            return LoadResult.Failure(error.message ?: "网络请求失败", keptLastGood = currentRaw.isNotBlank())
        }

        if (fetched.notModified && currentRaw.isNotBlank()) {
            val config = runCatching { ConfigParser.parse(currentRaw, target) }.getOrNull()
                ?: return LoadResult.Failure("缓存配置解析失败", keptLastGood = false)
            store.edit { it[Keys.fetchedAt] = System.currentTimeMillis() }
            return LoadResult.Success(config, fromCache = true)
        }

        val raw = fetched.raw.orEmpty()
        val config = runCatching { ConfigParser.parse(raw, target) }.getOrElse { error ->
            return LoadResult.Failure(
                "配置解析失败：${error.message ?: "格式错误"}",
                keptLastGood = currentRaw.isNotBlank(),
            )
        }
        if (config.remoteSites.isEmpty() && config.lives.isEmpty()) {
            return LoadResult.Failure("配置中没有可用的点播或直播源", keptLastGood = currentRaw.isNotBlank())
        }

        store.edit { prefs ->
            if (currentRaw.isNotBlank()) prefs[Keys.previous] = currentRaw
            prefs[Keys.current] = raw
            prefs[Keys.etag] = fetched.etag.orEmpty()
            prefs[Keys.sourceUrl] = target
            prefs[Keys.fetchedAt] = System.currentTimeMillis()
        }
        return LoadResult.Success(config, fromCache = false)
    }

    suspend fun rollback(): TvBoxConfig? {
        val prefs = store.data.first()
        val previous = prefs[Keys.previous].orEmpty()
        if (previous.isBlank()) return null
        val current = prefs[Keys.current].orEmpty()
        val source = prefs[Keys.sourceUrl].orEmpty()
        val config = runCatching { ConfigParser.parse(previous, source.ifBlank { null }) }.getOrNull()
            ?: return null

        store.edit { prefs ->
            prefs[Keys.current] = previous
            if (current.isNotBlank()) prefs[Keys.previous] = current else prefs.remove(Keys.previous)
            prefs[Keys.etag] = ""
            prefs[Keys.fetchedAt] = System.currentTimeMillis()
        }
        return config
    }

    private object Keys {
        val current = stringPreferencesKey("config_current")
        val previous = stringPreferencesKey("config_previous")
        val etag = stringPreferencesKey("config_etag")
        val sourceUrl = stringPreferencesKey("config_source_url")
        val fetchedAt = longPreferencesKey("config_fetched_at")
    }
}
