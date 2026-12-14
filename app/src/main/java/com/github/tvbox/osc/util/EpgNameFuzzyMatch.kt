package com.github.tvbox.osc.util

import com.github.tvbox.osc.base.App
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.lzy.okgo.OkGo
import com.lzy.okgo.callback.AbsCallback
import com.lzy.okgo.model.Response
import com.lzy.okgo.request.GetRequest
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.util.Hashtable

object EpgNameFuzzyMatch {

    private var epgNameDoc: JsonObject? = null
    private val hsEpgName: Hashtable<String, JsonObject> = Hashtable()

    @JvmStatic
    fun init() {
        if (epgNameDoc != null) return
        val gson = Gson()
        try {
            val assetManager = App.getInstance().assets //获得assets资源管理器（assets中的文件无法直接访问，可以使用AssetManager访问）
            val inputStreamReader = InputStreamReader(assetManager.open("Roinlong_Epg.json"), "UTF-8") //使用IO流读取json文件内容
            val br = BufferedReader(inputStreamReader) //使用字符高效流
            val builder = StringBuilder()
            while (true) {
                val line = br.readLine() ?: break
                builder.append(line)
            }
            br.close()
            inputStreamReader.close()
            if (builder.isNotEmpty()) {
                val jsonObj = gson.fromJson(builder.toString(), JsonObject::class.java) // 从builder中读取了json中的数据。
                epgNameDoc = jsonObj
                hasAddData(jsonObj)
                return
            }
        } catch (e: IOException) {
            e.printStackTrace()
        }

        //上述两种途径都失败后,读取网络自定义文件中的内容
        val request: GetRequest<String> = OkGo.get("http://www.baidu.com/maotv/epg.json")
        request.headers("User-Agent", UA.random())
        request.execute(object : AbsCallback<String>() {
            override fun onSuccess(response: Response<String>) {
                try {
                    val pageStr = response.body()
                    val infoJson = gson.fromJson(pageStr, JsonObject::class.java)
                    epgNameDoc = infoJson
                    hasAddData(infoJson)
                    return
                } catch (ex: Exception) {
                }
            }

            override fun convertResponse(response: okhttp3.Response): String {
                return response.body()!!.string()
            }
        })
    }

    @JvmStatic
    fun hasAddData(epgNameDoc: JsonObject) {
        for (opt in epgNameDoc.get("epgs").asJsonArray) {
            val obj = opt as JsonObject
            val name = obj.get("name").asString.trim()
            val names = name.split(",")
            for (string in names) {
                hsEpgName[string] = obj
            }
        }
    }

    @JvmStatic
    fun getEpgNameInfo(channelName: String): JsonObject? {
        if (hsEpgName.containsKey(channelName)) {
            return hsEpgName[channelName]
        }
        return null
    }
}
