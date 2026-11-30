package com.blinkbox.tv.data

import com.blinkbox.tv.model.LiveChannel
import com.blinkbox.tv.model.LiveGroup
import com.blinkbox.tv.model.ParseConfig
import com.blinkbox.tv.model.SiteConfig
import com.blinkbox.tv.model.TvBoxConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 宽容解析标准 TVBox 配置 JSON。
 *
 * 不同作者产出的配置在字段类型上差异很大（例如 filter 可能是 bool / "true" / 1），
 * 这里全部按 JsonElement 手动读取，避免 @Serializable 严格模式导致整份配置加载失败。
 */
object ConfigParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        allowTrailingComma = true
    }

    fun parse(raw: String, sourceUrl: String? = null): TvBoxConfig {
        val root = json.parseToJsonElement(raw).jsonObject

        val sites = root.array("sites")
            ?.mapNotNull { it.asObject()?.toSite() }
            ?.filter { it.key.isNotBlank() && it.name.isNotBlank() }
            ?: emptyList()

        val lives = root.array("lives")
            ?.mapNotNull { it.asObject()?.toLiveGroup() }
            ?.filter { it.channels.isNotEmpty() }
            ?: emptyList()

        val parses = root.array("parses")
            ?.mapNotNull { it.asObject()?.toParse() }
            ?: emptyList()

        val flags = root.array("flags")
            ?.mapNotNull { (it as? JsonPrimitive)?.content }
            ?: emptyList()

        return TvBoxConfig(
            spider = root.string("spider"),
            wallpaper = root.string("wallpaper", "wallPaper", "wallpaperUrl", "wallPaperUrl"),
            sites = sites,
            lives = lives,
            parses = parses,
            flags = flags,
            sourceUrl = sourceUrl,
        )
    }

    private fun JsonObject.toSite(): SiteConfig? {
        val api = string("api") ?: return null
        val key = string("key") ?: api.hashCode().toString()
        return SiteConfig(
            key = key,
            name = string("name") ?: key,
            type = int("type") ?: 0,
            api = api,
            searchable = bool("searchable", default = true),
            quickSearch = bool("quickSearch", default = false),
            filter = bool("filter", default = false),
            ext = any("ext", "extend"),
            jar = string("jar"),
            logo = string("logo", "icon"),
            note = string("note"),
        )
    }

    private fun JsonObject.toLiveGroup(): LiveGroup? {
        val name = string("name", "group") ?: return null
        val channels = array("channels")
            ?.mapNotNull { it.asObject()?.toChannel(name) }
            ?: emptyList()
        return LiveGroup(name = name, channels = channels)
    }

    private fun JsonObject.toChannel(group: String): LiveChannel? {
        val name = string("name") ?: return null
        val urls = array("urls")?.mapNotNull { (it as? JsonPrimitive)?.content }
            ?: listOfNotNull(string("url"))
        val url = urls.firstOrNull { it.isNotBlank() } ?: return null
        return LiveChannel(
            name = name,
            url = url,
            logo = string("logo", "icon"),
            group = group,
            artSeed = (name.hashCode() and 0x7fffffff) % 97,
        )
    }

    private fun JsonObject.toParse(): ParseConfig? {
        val url = string("url") ?: return null
        return ParseConfig(
            name = string("name") ?: url,
            type = int("type") ?: 1,
            url = url,
            ext = any("ext", "extend"),
        )
    }

    // ---- tolerant primitive readers ----

    private fun JsonObject.element(vararg keys: String): JsonElement? =
        keys.firstNotNullOfOrNull { key -> this[key]?.takeIf { it !is kotlinx.serialization.json.JsonNull } }

    private fun JsonObject.string(vararg keys: String): String? {
        val value = element(*keys) as? JsonPrimitive ?: return null
        return value.content.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
    }

    private fun JsonObject.any(vararg keys: String): String? {
        val value = element(*keys) ?: return null
        return when (value) {
            is JsonPrimitive -> value.content.takeIf { it.isNotBlank() }
            else -> value.toString()
        }
    }

    private fun JsonObject.int(vararg keys: String): Int? {
        val value = element(*keys) as? JsonPrimitive ?: return null
        return value.intOrNull ?: value.content.toIntOrNull()
    }

    private fun JsonObject.bool(key: String, default: Boolean): Boolean {
        val value = element(key) as? JsonPrimitive ?: return default
        return value.booleanOrNull
            ?: when (value.content.lowercase()) {
                "1", "true", "yes" -> true
                "0", "false", "no" -> false
                else -> default
            }
    }

    private fun JsonObject.array(key: String): JsonArray? = element(key) as? JsonArray

    private fun JsonElement.asObject(): JsonObject? = this as? JsonObject

    @Suppress("unused")
    private fun JsonElement.primitive(): JsonPrimitive? = runCatching { jsonPrimitive }.getOrNull()
}
