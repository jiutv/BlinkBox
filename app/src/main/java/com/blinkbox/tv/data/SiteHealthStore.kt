package com.blinkbox.tv.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.blinkbox.tv.model.SiteConfig
import com.blinkbox.tv.model.SiteHealth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit

private val Context.siteHealthStore by preferencesDataStore(name = "blinkbox_site_health")

/**
 * 站点健康分仓库：只记录成功率、耗时和连续失败次数。
 * 所有写入都经过 DataStore，UI 只读取快照。
 */
class SiteHealthStore(context: Context) {

    private val store = context.applicationContext.siteHealthStore
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val serializer = MapSerializer(String.serializer(), SiteHealth.serializer())
    private val dataKey = stringPreferencesKey("health_map")
    private val mutex = Mutex()

    val health: Flow<Map<String, SiteHealth>> = store.data.map { prefs -> decode(prefs[dataKey]) }

    suspend fun snapshot(): Map<String, SiteHealth> = health.first()

    fun sort(map: Map<String, SiteHealth>, sites: List<SiteConfig>): List<SiteConfig> =
        sites.sortedByDescending { map[it.key]?.score ?: 0.0 }

    suspend fun recordHome(siteKey: String, success: Boolean, costMs: Long) = mutate(siteKey) { current ->
        if (success) {
            current.copy(
                homeOk = current.homeOk + 1,
                consecutiveHomeFailures = 0,
                lastLatencyMs = if (costMs > 0L) costMs else current.lastLatencyMs,
            )
        } else {
            current.copy(
                homeFail = current.homeFail + 1,
                consecutiveHomeFailures = current.consecutiveHomeFailures + 1,
                lastFailureAt = System.currentTimeMillis(),
            )
        }
    }

    suspend fun recordSearch(siteKey: String, success: Boolean, costMs: Long) = mutate(siteKey) { current ->
        if (success) {
            current.copy(
                searchOk = current.searchOk + 1,
                lastLatencyMs = if (costMs > 0L) costMs else current.lastLatencyMs,
            )
        } else {
            current.copy(searchFail = current.searchFail + 1)
        }
    }

    suspend fun recordDetail(siteKey: String, success: Boolean, costMs: Long) = mutate(siteKey) { current ->
        if (success) {
            current.copy(
                detailOk = current.detailOk + 1,
                lastLatencyMs = if (costMs > 0L) costMs else current.lastLatencyMs,
            )
        } else {
            current.copy(detailFail = current.detailFail + 1)
        }
    }

    suspend fun recordPlay(siteKey: String, success: Boolean) = mutate(siteKey) { current ->
        if (success) {
            current.copy(playOk = current.playOk + 1, consecutivePlayFailures = 0)
        } else {
            current.copy(
                playFail = current.playFail + 1,
                consecutivePlayFailures = current.consecutivePlayFailures + 1,
                lastFailureAt = System.currentTimeMillis(),
            )
        }
    }

    private suspend fun mutate(siteKey: String, transform: (SiteHealth) -> SiteHealth) {
        if (siteKey.isBlank()) return
        mutex.withLock {
            val now = System.currentTimeMillis()
            val current = decode(store.data.first()[dataKey])
            val next = current.toMutableMap()
            val updated = transform(next[siteKey] ?: SiteHealth()).copy(updatedAt = now)
            next[siteKey] = updated
            val retained = next.filterValues { now - it.updatedAt < RETAIN_MS }
            store.edit { prefs -> prefs[dataKey] = json.encodeToString(serializer, retained) }
        }
    }

    private fun decode(raw: String?): Map<String, SiteHealth> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching { json.decodeFromString(serializer, raw) }.getOrElse { emptyMap() }
    }

    private companion object {
        val RETAIN_MS = TimeUnit.DAYS.toMillis(90)
    }
}
