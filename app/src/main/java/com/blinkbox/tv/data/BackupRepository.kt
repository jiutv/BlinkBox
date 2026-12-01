package com.blinkbox.tv.data

import android.content.Context
import android.net.Uri
import com.blinkbox.tv.model.AppSettings
import com.blinkbox.tv.model.Favorite
import com.blinkbox.tv.model.HistoryEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class BackupPayload(
    val version: Int = 1,
    val exportedAt: Long = 0L,
    val settings: AppSettings = AppSettings(),
    val favorites: List<Favorite> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val liveFavorites: List<String> = emptyList(),
)

/**
 * 备份与恢复：只导出用户数据，不包含配置正文、缓存和日志。
 */
class BackupRepository(
    private val context: Context,
    private val repository: AppRepository,
) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    suspend fun exportTo(uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = BackupPayload(
                exportedAt = System.currentTimeMillis(),
                settings = repository.currentSettings(),
                favorites = repository.favorites.first(),
                history = repository.history.first(),
                liveFavorites = repository.liveFavorites.first().toList(),
            )
            context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { writer ->
                writer.write(json.encodeToString(BackupPayload.serializer(), payload))
            } ?: error("无法写入备份文件")
            payload.favorites.size + payload.history.size
        }
    }

    suspend fun importFrom(uri: Uri): Result<BackupPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("无法读取备份文件")
            val payload = json.decodeFromString(BackupPayload.serializer(), raw)
            require(payload.version in 1..3) { "备份版本不支持：${payload.version}" }
            repository.replaceAll(
                settings = payload.settings,
                favorites = payload.favorites,
                history = payload.history,
                liveFavorites = payload.liveFavorites.toSet(),
            )
            payload
        }
    }
}
