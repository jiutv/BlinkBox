package com.github.tvbox.osc.util

import com.github.tvbox.osc.base.App
import com.google.gson.Gson
import com.google.gson.JsonObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.util.HashMap

object EpgUtil {

    private var epgDoc: JsonObject? = null
    private val epgHashMap: HashMap<String, JsonObject> = HashMap()

    @JvmStatic
    @Synchronized
    fun init() {
        if (epgDoc != null) return
        try {
            val assetManager = App.getInstance().assets //获得assets资源管理器（assets中的文件无法直接访问，可以使用AssetManager访问）
            val inputStreamReader = InputStreamReader(assetManager.open("epg_data.json"), "UTF-8") //使用IO流读取json文件内容
            val br = BufferedReader(inputStreamReader) //使用字符高效流
            val builder = StringBuilder()
            while (true) {
                val line = br.readLine() ?: break
                builder.append(line)
            }
            br.close()
            inputStreamReader.close()
            if (builder.isNotEmpty()) {
                val doc = Gson().fromJson(builder.toString(), JsonObject::class.java) // 从builder中读取了json中的数据。
                epgDoc = doc
                for (opt in doc.get("epgs").asJsonArray) {
                    val obj = opt as JsonObject
                    val name = obj.get("name").asString.trim()
                    val names = name.split(",")
                    for (string in names) {
                        epgHashMap[string] = obj
                    }
                }
                return
            }
        } catch (e: IOException) {
            e.printStackTrace()
        }
    }

    @JvmStatic
    fun getEpgInfo(channelName: String): Array<String>? {
        try {
            // 首次真正需要 EPG 时才读取 assets/epg_data.json
            if (epgDoc == null) init()
            if (epgHashMap.containsKey(channelName)) {
                val obj = epgHashMap[channelName]!!
                return arrayOf(
                    obj.get("logo").asString,
                    obj.get("epgid").asString
                )
            }
        } catch (ex: Exception) {
            ex.printStackTrace()
        }
        return null
    }
}
