package com.github.tvbox.osc.util

import android.net.Uri
import java.util.ArrayList
import java.util.HashMap
import java.util.regex.Pattern

object VideoParseRuler {

    private val HOSTS_RULE = HashMap<String, ArrayList<ArrayList<String>>>()
    private val HOSTS_FILTER = HashMap<String, ArrayList<ArrayList<String>>>()
    private val HOSTS_REGEX = HashMap<String, ArrayList<String>>()
    private val HOSTS_SCRIPT = HashMap<String, ArrayList<String>>()

    @JvmStatic
    fun clearRule() {
        HOSTS_RULE.clear()
        HOSTS_FILTER.clear()
        HOSTS_REGEX.clear()
        HOSTS_SCRIPT.clear()
    }

    @JvmStatic
    fun addHostRule(host: String, rule: ArrayList<String>) {
        var rules = HOSTS_RULE[host]
        if (rules == null || rules.isEmpty()) {
            rules = ArrayList()
            HOSTS_RULE[host] = rules
        }
        rules.add(rule)
    }

    @JvmStatic
    fun getHostRules(host: String?): ArrayList<ArrayList<String>>? {
        if (host != null && HOSTS_RULE.containsKey(host)) {
            return HOSTS_RULE[host]
        }
        return null
    }

    @JvmStatic
    fun addHostFilter(host: String, rule: ArrayList<String>) {
        var filters = HOSTS_FILTER[host]
        if (filters == null || filters.isEmpty()) {
            filters = ArrayList()
            HOSTS_FILTER[host] = filters
        }
        filters.add(rule)
    }

    @JvmStatic
    fun getHostFilters(host: String?): ArrayList<ArrayList<String>>? {
        if (host != null && HOSTS_FILTER.containsKey(host)) {
            return HOSTS_FILTER[host]
        }
        return null
    }

    @JvmStatic
    fun addHostRegex(host: String, regex: ArrayList<String>?) {
        if (regex == null || regex.isEmpty()) return
        var temp = HOSTS_REGEX[host]
        if (temp == null || temp.isEmpty()) {
            temp = ArrayList()
            HOSTS_REGEX[host] = temp
        }
        temp.addAll(regex)
    }

    @JvmStatic
    fun getHostsRegex(): HashMap<String, ArrayList<String>> {
        return HOSTS_REGEX
    }

    @JvmStatic
    fun checkIsVideoForParse(webUrl: String?, url: String): Boolean {
        try {
            var isVideo = DefaultConfig.isVideoFormat(url)
            if (HOSTS_RULE.isNotEmpty() && !isVideo && webUrl != null) {
                val uri = Uri.parse(webUrl)
                if (getHostRules(uri.host) != null) {
                    isVideo = checkVideoForOneHostRules(uri.host, url)
                } else {
                    isVideo = checkVideoForOneHostRules("*", url)
                }
            }
            return isVideo
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return false
    }

    private fun checkVideoForOneHostRules(host: String?, url: String): Boolean {
        var isVideo = false
        val hostRules = getHostRules(host)
        if (hostRules != null && hostRules.isNotEmpty()) {
            var isVideoRuleCheck = false
            for (i in hostRules.indices) {
                var checkIsVideo = true
                val rule = hostRules[i]
                if (rule != null && rule.isNotEmpty()) {
                    for (j in rule.indices) {
                        val onePattern: Pattern = RegexUtils.getPattern("" + rule[j])
                        if (!onePattern.matcher(url).find()) {
                            checkIsVideo = false
                            break
                        }
                        LOG.i("echo-VIDEO RULE:" + rule[j])
                    }
                } else {
                    checkIsVideo = false
                }
                if (checkIsVideo) {
                    isVideoRuleCheck = true
                    break
                }
            }
            if (isVideoRuleCheck) {
                isVideo = true
            }
        }
        return isVideo
    }

    @JvmStatic
    fun isFilter(webUrl: String?, url: String): Boolean {
        try {
            var isFilter = false
            if (HOSTS_FILTER.isNotEmpty() && webUrl != null) {
                val uri = Uri.parse(webUrl)
                if (getHostFilters(uri.host) != null) {
                    isFilter = checkIsFilterForOneHostRules(uri.host, url)
                }
            }
            return isFilter
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return false
    }

    private fun checkIsFilterForOneHostRules(host: String?, url: String): Boolean {
        var isFilter = false
        val hostFilters = getHostFilters(host)
        if (hostFilters != null && hostFilters.isNotEmpty()) {
            var isFilterRuleCheck = false
            for (i in hostFilters.indices) {
                var checkIsFilter = true
                val rule = hostFilters[i]
                if (rule != null && rule.isNotEmpty()) {
                    for (j in rule.indices) {
                        val onePattern: Pattern = RegexUtils.getPattern("" + rule[j])
                        if (!onePattern.matcher(url).find()) {
                            checkIsFilter = false
                            break
                        }
                        LOG.i("echo-FILTER RULE:" + rule[j])
                    }
                } else {
                    checkIsFilter = false
                }
                if (checkIsFilter) {
                    isFilterRuleCheck = true
                    break
                }
            }
            if (isFilterRuleCheck) {
                isFilter = true
            }
        }
        return isFilter
    }

    @JvmStatic
    fun addHostScript(host: String, script: ArrayList<String>?) {
        if (script == null || script.isEmpty()) return
        var temp = HOSTS_SCRIPT[host]
        if (temp == null || temp.isEmpty()) {
            temp = ArrayList()
            HOSTS_SCRIPT[host] = temp
        }
        temp.addAll(script)
    }

    @JvmStatic
    fun getHostScript(url: String?): String {
        if (url == null) return ""
        for ((host, value) in HOSTS_SCRIPT) {
            if (url.contains(host)) {
                val list = value
                if (list.isNotEmpty()) {
                    return list[0]
                }
            }
        }
        return ""
    }
}
