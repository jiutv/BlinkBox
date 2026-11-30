package com.blinkbox.tv.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.blinkbox.tv.model.AppSettings
import com.blinkbox.tv.model.Favorite
import com.blinkbox.tv.model.HistoryEntry
import com.blinkbox.tv.model.MediaItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

private val Context.blinkStore: DataStore<Preferences> by preferencesDataStore(name = "blinkbox_store")

class AppRepository(context: Context) {

    private val appContext = context.applicationContext
    private val store = appContext.blinkStore
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .build()

    val api = TvBoxApi(client)

    val settings: Flow<AppSettings> = store.data.map { prefs ->
        AppSettings(
            configUrl = prefs[KEY_CONFIG_URL].orEmpty(),
            wallpaper = prefs[KEY_WALLPAPER].orEmpty(),
            accentIndex = prefs[KEY_ACCENT] ?: 0,
            glassStrength = prefs[KEY_GLASS] ?: 0.65f,
            ambientMotion = prefs[KEY_AMBIENT] ?: true,
        )
    }

    val favorites: Flow<List<Favorite>> = store.data.map { decodeFavorites(it[KEY_FAVORITES]) }
    val history: Flow<List<HistoryEntry>> = store.data.map { decodeHistory(it[KEY_HISTORY]) }

    suspend fun cachedConfig(url: String): String? {
        val prefs = store.data.first()
        return if (prefs[KEY_CACHE_URL] == url) prefs[KEY_CONFIG_CACHE] else null
    }

    suspend fun cacheConfig(url: String, raw: String) = store.edit { prefs ->
        prefs[KEY_CACHE_URL] = url
        prefs[KEY_CONFIG_CACHE] = raw
    }

    suspend fun saveConfigUrl(url: String) = store.edit { it[KEY_CONFIG_URL] = url }

    suspend fun setAccent(index: Int) = store.edit { it[KEY_ACCENT] = index }

    suspend fun setGlass(value: Float) = store.edit { it[KEY_GLASS] = value }

    suspend fun setAmbient(enabled: Boolean) = store.edit { it[KEY_AMBIENT] = enabled }

    suspend fun toggleFavorite(item: MediaItem) = store.edit { prefs ->
        val list = decodeFavorites(prefs[KEY_FAVORITES]).toMutableList()
        val index = list.indexOfFirst { it.siteKey == item.siteKey && it.id == item.id }
        if (index >= 0) {
            list.removeAt(index)
        } else {
            list.add(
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
        prefs[KEY_FAVORITES] = json.encodeToString(list)
    }

    suspend fun recordHistory(entry: HistoryEntry) = store.edit { prefs ->
        val list = decodeHistory(prefs[KEY_HISTORY]).toMutableList()
        list.removeAll { it.siteKey == entry.siteKey && it.id == entry.id }
        list.add(0, entry.copy(updatedAt = System.currentTimeMillis()))
        prefs[KEY_HISTORY] = json.encodeToString(list.take(80))
    }

    suspend fun clearHistory() = store.edit { it.remove(KEY_HISTORY) }

    private fun decodeFavorites(raw: String?): List<Favorite> =
        raw?.let { runCatching { json.decodeFromString<List<Favorite>>(it) }.getOrNull() }.orEmpty()

    private fun decodeHistory(raw: String?): List<HistoryEntry> =
        raw?.let { runCatching { json.decodeFromString<List<HistoryEntry>>(it) }.getOrNull() }.orEmpty()

    private companion object {
        val KEY_CONFIG_URL = stringPreferencesKey("config_url")
        val KEY_CONFIG_CACHE = stringPreferencesKey("config_cache")
        val KEY_CACHE_URL = stringPreferencesKey("config_cache_url")
        val KEY_WALLPAPER = stringPreferencesKey("wallpaper")
        val KEY_ACCENT = intPreferencesKey("accent_index")
        val KEY_GLASS = floatPreferencesKey("glass_strength")
        val KEY_AMBIENT = booleanPreferencesKey("ambient_motion")
        val KEY_FAVORITES = stringPreferencesKey("favorites")
        val KEY_HISTORY = stringPreferencesKey("history")
    }
}
