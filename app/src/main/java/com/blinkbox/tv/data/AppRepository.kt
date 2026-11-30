package com.blinkbox.tv.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.blinkbox.tv.model.AppSettings
import com.blinkbox.tv.model.Favorite
import com.blinkbox.tv.model.HistoryEntry
import com.blinkbox.tv.model.TvBoxConfig
import kotlinx.coroutines.flow.first
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore(name = "blinkbox")

data class Bootstrap(
    val settings: AppSettings,
    val favorites: List<Favorite>,
    val history: List<HistoryEntry>,
)

class AppRepository(context: Context) {

    private val appContext = context.applicationContext
    private val api = TvBoxApi()
    private val json = Json { ignoreUnknownKeys = true }

    private object Keys {
        val configUrl = stringPreferencesKey("config_url")
        val wallpaper = stringPreferencesKey("wallpaper")
        val accent = intPreferencesKey("accent_index")
        val glass = floatPreferencesKey("glass_strength")
        val motion = booleanPreferencesKey("ambient_motion")
        val favorites = stringPreferencesKey("favorites")
        val history = stringPreferencesKey("history")
    }

    private val favoriteSerializer = ListSerializer(Favorite.serializer())
    private val historySerializer = ListSerializer(HistoryEntry.serializer())

    suspend fun snapshot(): Bootstrap {
        val prefs = appContext.dataStore.data.first()
        return Bootstrap(
            settings = AppSettings(
                configUrl = prefs[Keys.configUrl] ?: "",
                wallpaper = prefs[Keys.wallpaper] ?: "",
                accentIndex = prefs[Keys.accent] ?: 0,
                glassStrength = prefs[Keys.glass] ?: 0.65f,
                ambientMotion = prefs[Keys.motion] ?: true,
            ),
            favorites = decode(prefs[Keys.favorites], favoriteSerializer),
            history = decode(prefs[Keys.history], historySerializer),
        )
    }

    suspend fun saveSettings(settings: AppSettings) {
        appContext.dataStore.edit { prefs ->
            prefs[Keys.configUrl] = settings.configUrl
            prefs[Keys.wallpaper] = settings.wallpaper
            prefs[Keys.accent] = settings.accentIndex
            prefs[Keys.glass] = settings.glassStrength
            prefs[Keys.motion] = settings.ambientMotion
        }
    }

    suspend fun saveFavorites(favorites: List<Favorite>) {
        appContext.dataStore.edit { prefs ->
            prefs[Keys.favorites] = json.encodeToString(favoriteSerializer, favorites)
        }
    }

    suspend fun saveHistory(history: List<HistoryEntry>) {
        appContext.dataStore.edit { prefs ->
            prefs[Keys.history] = json.encodeToString(historySerializer, history)
        }
    }

    suspend fun loadConfig(configUrl: String): TvBoxConfig? {
        if (configUrl.isBlank()) return null
        return api.fetchConfig(configUrl)
    }

    private fun <T> decode(raw: String?, serializer: KSerializer<List<T>>): List<T> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString(serializer, raw) }.getOrDefault(emptyList())
    }
}
