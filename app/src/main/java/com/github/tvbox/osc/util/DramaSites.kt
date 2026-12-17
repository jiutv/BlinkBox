package com.github.tvbox.osc.util

import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.bean.SourceBean
import com.orhanobut.hawk.Hawk
import java.util.Locale

/**
 * 短剧源判定（借鉴 webhtv 的 ShortDramaConfig）：
 * - 默认规则「短」「短剧」，按站点 key / name 包含匹配（忽略大小写）
 * - 支持手动启用站点、黑名单站点、自定义关键词规则，均存 Hawk
 */
object DramaSites {
    const val KEY_RULES = "drama_site_rules"
    const val KEY_ENABLED = "drama_site_enabled"
    const val KEY_DISABLED = "drama_site_disabled"

    val DEFAULT_RULES: List<String> = listOf("短", "短剧")

    fun rules(): List<String> {
        val raw: String = Hawk.get(KEY_RULES, "") ?: ""
        val list = split(raw)
        return if (list.isEmpty()) DEFAULT_RULES else list
    }

    fun enabledKeys(): List<String> = split(Hawk.get<String>(KEY_ENABLED, "") ?: "")

    fun disabledKeys(): List<String> = split(Hawk.get<String>(KEY_DISABLED, "") ?: "")

    fun save(rules: List<String>, enabledKeys: List<String>, disabledKeys: List<String>) {
        Hawk.put(KEY_RULES, clean(rules).joinToString(";"))
        Hawk.put(KEY_ENABLED, clean(enabledKeys).joinToString(";"))
        Hawk.put(KEY_DISABLED, clean(disabledKeys).joinToString(";"))
    }

    fun resetDefault() {
        Hawk.put(KEY_RULES, "")
        Hawk.put(KEY_ENABLED, "")
        Hawk.put(KEY_DISABLED, "")
    }

    fun isEnabled(key: String, name: String): Boolean {
        if (key.isEmpty()) return false
        if (disabledKeys().any { it.equals(key, ignoreCase = true) }) return false
        if (enabledKeys().any { it.equals(key, ignoreCase = true) }) return true
        return rules().any { rule -> matches(rule, key) || matches(rule, name) }
    }

    fun isEnabled(site: SourceBean): Boolean = isEnabled(site.key, site.name)

    /** 按规则匹配到的短剧站点 */
    fun enabledSites(): List<SourceBean> {
        val all = ApiConfig.get().sourceBeanList ?: return emptyList()
        return all.filter { isEnabled(it) }
    }

    /** 显示用：规则文本 */
    fun rulesText(): String = rules().joinToString(";")

    private fun matches(rule: String, value: String): Boolean {
        if (rule.isEmpty() || value.isEmpty()) return false
        return value.lowercase(Locale.ROOT).contains(rule.lowercase(Locale.ROOT))
    }

    private fun split(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return clean(raw.split(';', ',', '，', '；', '\n'))
    }

    private fun clean(values: List<String>): List<String> =
        values.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
}
