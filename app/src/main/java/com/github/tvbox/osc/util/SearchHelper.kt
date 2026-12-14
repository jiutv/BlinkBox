package com.github.tvbox.osc.util

import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.ui.activity.SearchActivity
import com.orhanobut.hawk.Hawk
import java.util.ArrayList
import java.util.Collections
import java.util.Comparator
import java.util.HashMap
import java.util.Locale
import java.util.regex.Pattern

object SearchHelper {

    private val SEASON_SUFFIX_PATTERN: Pattern = Pattern.compile(
        "^(.*?)[\\s._-]*(?:(第\\s*)?([0-9]{1,2}|[零一二三四五六七八九十百千万两]+)(\\s*季)|([0-9]{1,2}))$"
    )

    private val CHINESE_NUMBERS = arrayOf(
        "零", "一", "二", "三", "四", "五", "六", "七", "八", "九", "十",
        "十一", "十二", "十三", "十四", "十五", "十六", "十七", "十八", "十九", "二十"
    )

    @JvmStatic
    fun getSourcesForSearch(): HashMap<String, String>? {
        var mCheckSources: HashMap<String, String>?
        try {
            val api: String = Hawk.get(HawkConfig.API_URL, "")
            if (api.isEmpty()) return null
            val mCheckSourcesForApi: HashMap<String, HashMap<String, String>> =
                Hawk.get(HawkConfig.SOURCES_FOR_SEARCH, HashMap())
            mCheckSources = mCheckSourcesForApi[api]
        } catch (e: Exception) {
            return null
        }
        if (mCheckSources == null || mCheckSources.isEmpty()) {
            mCheckSources = getSources()
        }
        return mCheckSources
    }

    @JvmStatic
    fun putCheckedSources(mCheckSources: HashMap<String, String>, isAll: Boolean) {
        val api: String = Hawk.get(HawkConfig.API_URL, "")
        if (api.isEmpty()) {
            return
        }
        var mCheckSourcesForApi: HashMap<String, HashMap<String, String>>? =
            Hawk.get(HawkConfig.SOURCES_FOR_SEARCH, null)

        if (isAll) {
            if (mCheckSourcesForApi == null) return
            if (mCheckSourcesForApi.containsKey(api)) mCheckSourcesForApi.remove(api)
        } else {
            if (mCheckSourcesForApi == null) mCheckSourcesForApi = HashMap()
            mCheckSourcesForApi[api] = mCheckSources
        }
        SearchActivity.setCheckedSourcesForSearch(mCheckSources)
        Hawk.put(HawkConfig.SOURCES_FOR_SEARCH, mCheckSourcesForApi)
    }

    @JvmStatic
    fun getSources(): HashMap<String, String> {
        val mCheckSources = HashMap<String, String>()
        for (bean in ApiConfig.get().sourceBeanList) {
            if (!bean.isSearchable) {
                continue
            }
            mCheckSources[bean.key] = "1"
        }
        return mCheckSources
    }

    @JvmStatic
    fun sortSearchResults(videos: List<Movie.Video>, searchTitle: String): List<Movie.Video> {
        val results = ArrayList(videos)
        val keyword = normalizeSearchText(searchTitle)
        if (keyword.isEmpty() || results.size < 2) return results
        val scores = HashMap<Movie.Video, Int>()
        for (video in results) {
            val name = normalizeSearchText(video.name)
            val score = if (name == keyword) 3 else if (name.startsWith(keyword)) 2 else if (name.contains(keyword)) 1 else 0
            scores[video] = score
        }
        // 稳定排序仅调整当前站点内的顺序，所有结果均保留。
        Collections.sort(results, Comparator { left, right ->
            (scores[right] ?: 0) - (scores[left] ?: 0)
        })
        return results
    }

    private fun normalizeSearchText(text: String?): String {
        return text?.replace("\\s+".toRegex(), "")?.lowercase(Locale.ROOT) ?: ""
    }

    @JvmStatic
    fun splitWords(text: String?): List<String> {
        val result: MutableList<String> = ArrayList()
        if (text == null || text.trim().isEmpty()) {
            return result
        }
        result.add(text)
        val parts = text.split("\\W+".toRegex())
        if (parts.size > 1) {
            result.addAll(parts)
        }
        val matcher = SEASON_SUFFIX_PATTERN.matcher(text.trim())
        if (matcher.matches()) {
            val baseName = matcher.group(1).trim()
            if (baseName.isNotEmpty()
                && !Character.isDigit(baseName[baseName.length - 1])
                && !result.contains(baseName)
            ) {
                result.add(baseName)
            }
            val season = if (matcher.group(3) == null) matcher.group(5) else matcher.group(3)
            if (baseName.isNotEmpty() && season != null) {
                val nextSeason = nextSeason(season)
                if (nextSeason != null) {
                    val prefix = if (matcher.group(3) == null || matcher.group(2) == null) "" else matcher.group(2)
                    val suffix = if (matcher.group(3) == null || matcher.group(4) == null) "" else matcher.group(4)
                    val nextTitle = baseName + prefix + nextSeason + suffix
                    if (!result.contains(nextTitle)) {
                        result.add(nextTitle)
                    }
                }
            }
        }
        return result
    }

    private fun nextSeason(season: String): String? {
        val value = season.trim()
        try {
            return (value.toInt() + 1).toString()
        } catch (ignored: NumberFormatException) {
            if ("两" == value) {
                return "三"
            }
            for (i in 0 until CHINESE_NUMBERS.size - 1) {
                if (CHINESE_NUMBERS[i] == value) {
                    return CHINESE_NUMBERS[i + 1]
                }
            }
            return null
        }
    }
}
