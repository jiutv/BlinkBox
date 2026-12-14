package com.github.tvbox.osc.util

import android.net.Uri
import java.util.ArrayList
import java.util.HashMap
import java.util.regex.Pattern

class VideoParseRuler {

    companion object {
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
            var rules = ArrayList<ArrayList<String>>()
            if (HOSTS_RULE[host] != null && HOSTS_RULE[host]!!.size > 0) {
                rules = HOSTS_RULE[host]!!
            }
            rules.add(rule)
            HOSTS_RULE[host] = rules
        }

        @JvmStatic
        fun getHostRules(host: String): ArrayList<ArrayList<String>>? {
            if (HOSTS_RULE.containsKey(host)) {
                return HOSTS_RULE[host]
            }
            return null
        }

        @JvmStatic
        fun addHostFilter(host: String, rule: ArrayList<String>) {
            var filters = ArrayList<ArrayList<String>>()
            if (HOSTS_FILTER[host] != null && HOSTS_FILTER[host]!!.size > 0) {
                filters = HOSTS_FILTER[host]!!
            }
            filters.add(rule)
            HOSTS_FILTER[host] = filters
        }

        @JvmStatic
        fun getHostFilters(host: String): ArrayList<ArrayList<String>>? {
            if (HOSTS_FILTER.containsKey(host)) {
                return HOSTS_FILTER[host]
            }
            return null
        }

        @JvmStatic
        fun addHostRegex(host: String, regex: ArrayList<String>) {
            if (regex == null || regex.size == 0) return
            var temp = ArrayList<String>()
            if (HOSTS_REGEX[host] != null && HOSTS_REGEX[host]!!.size > 0) temp = HOSTS_REGEX[host]!!
            temp.addAll(regex)
            HOSTS_REGEX[host] = temp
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

        private fun checkVideoForOneHostRules(host: String, url: String): Boolean {
            var isVideo = false
            val hostRules = getHostRules(host)
            if (hostRules != null && hostRules.size > 0) {
                var isVideoRuleCheck = false
                for (i in hostRules.indices) {
                    var checkIsVideo = true
                    if (hostRules[i] != null && hostRules[i]!!.size > 0) {
                        for (j in hostRules[i]!!.indices) {
                            val onePattern: Pattern = com.github.tvbox.osc.util.RegexUtils.getPattern("" + hostRules[i]!![j])
                            if (!onePattern.matcher(url).find()) {
                                checkIsVideo = false
                                break
                            }
                            LOG.i("echo-VIDEO RULE:${hostRules[i]!![j]}")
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

        private fun checkIsFilterForOneHostRules(host: String, url: String): Boolean {
            var isFilter = false
            val hostFilters = getHostFilters(host)
            if (hostFilters != null && hostFilters.size > 0) {
                var isFilterRuleCheck = false
                for (i in hostFilters.indices) {
                    var checkIsFilter = true
                    if (hostFilters[i] != null && hostFilters[i]!!.size > 0) {
                        for (j in hostFilters[i]!!.indices) {
                            val onePattern: Pattern = com.github.tvbox.osc.util.RegexUtils.getPattern("" + hostFilters[i]!![j])
                            if (!onePattern.matcher(url).find()) {
                                checkIsFilter = false
                                break
                            }
                            LOG.i("echo-FILTER RULE:${hostFilters[i]!![j]}")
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
        fun addHostScript(host: String, script: ArrayList<String>) {
            if (script == null || script.size == 0) return
            var temp = ArrayList<String>()
            if (HOSTS_SCRIPT[host] != null && HOSTS_SCRIPT[host]!!.size > 0) temp = HOSTS_SCRIPT[host]!!
            temp.addAll(script)
            HOSTS_SCRIPT[host] = temp
        }

        @JvmStatic
        fun getHostScript(url: String): String {
            for ((host, list) in HOSTS_SCRIPT) {
                if (url.contains(host)) {
                    if (list != null && list.isNotEmpty()) {
                        return list[0]
                    }
                }
            }
            return ""
        }
    }
}
