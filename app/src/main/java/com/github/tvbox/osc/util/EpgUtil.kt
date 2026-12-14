package com.github.tvbox.osc.util

import com.github.tvbox.osc.base.App
import com.google.gson.Gson
import com.google.gson.JsonObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.HashMap

object EpgUtil {
    private var epgDoc: JsonObject? = null
    private val epgHashMap = HashMap<String, JsonObject>()

    @JvmStatic
    fun init() {
        if (epgDoc != null) return
        try {
            val br = BufferedReader(
                InputStreamReader(
                    App.getInstance().assets.open("epg_data.json"), "UTF-8"
                )
            )
            val builder = StringBuilder()
            br.useLines { lines -> lines.forEach { builder.append(it) } }
            if (builder.isNotEmpty()) {
                epgDoc = Gson().fromJson(builder.toString(), JsonObject::class.java)
                for (opt in epgDoc!!["epgs"].asJsonArray) {
                    val obj = opt as JsonObject
                    val name = obj["name"].asString.trim()
                    for (string in name.split(",")) epgHashMap[string] = obj
                }
            }
        } catch (e: Exception) { e.printStackTrace() }
    }

    @JvmStatic
    fun getEpgInfo(channelName: String): Array<String>? {
        return try {
            if (epgHashMap.containsKey(channelName)) {
                val obj = epgHashMap[channelName]!!
                arrayOf(obj["logo"].asString, obj["epgid"].asString)
            } else null
        } catch (ex: Exception) { ex.printStackTrace(); null }
    }
}
