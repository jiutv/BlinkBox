package com.github.tvbox.osc.util

import android.content.res.AssetManager
import com.github.tvbox.osc.base.App
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.lzy.okgo.OkGo
import com.lzy.okgo.callback.AbsCallback
import com.lzy.okgo.model.Response
import com.lzy.okgo.request.GetRequest
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.lang.reflect.Type
import java.util.Hashtable

class EpgNameFuzzyMatch {

    companion object {
        private var epgNameDoc: JsonObject? = null
        private val hsEpgName = Hashtable<Any, Any>()

        @JvmStatic
        fun init() {
            if (epgNameDoc != null) return
            val gson = Gson()
            try {
                val assetManager: AssetManager = App.getInstance().assets
                val inputStreamReader = InputStreamReader(assetManager.open("Roinlong_Epg.json"), "UTF-8")
                val br = BufferedReader(inputStreamReader)
                var line: String?
                val builder = StringBuilder()
                while (br.readLine().also { line = it } != null) {
                    builder.append(line)
                }
                br.close()
                inputStreamReader.close()
                if (builder.toString().isNotEmpty()) {
                    val jsonObj: JsonObject = gson.fromJson(builder.toString(), Type::class.java)
                    epgNameDoc = jsonObj
                    hasAddData(epgNameDoc)
                    return
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }

            val request: GetRequest<String> = OkGo.get("http://www.baidu.com/maotv/epg.json")
            request.headers("User-Agent", UA.random())
            request.execute(object : AbsCallback<String>() {
                override fun onSuccess(response: Response<String>) {
                    val returnedData = JSONObject()
                    try {
                        val pageStr = response.body()
                        val infoJson: JsonObject = gson.fromJson(pageStr, Type::class.java)
                        epgNameDoc = infoJson
                        hasAddData(epgNameDoc)
                        return
                    } catch (ex: Exception) {
                    }
                }

                override fun onError(response: Response<String>) {
                    super.onError(response)
                }

                override fun onFinish() {
                    super.onFinish()
                }

                @Throws(Throwable::class)
                override fun convertResponse(response: okhttp3.Response): String {
                    return response.body!!.string()
                }
            })
        }

        @JvmStatic
        fun hasAddData(epgNameDoc: JsonObject?) {
            for (opt in epgNameDoc!!.get("epgs").asJsonArray) {
                val obj = opt as JsonObject
                val name = obj.get("name").asString.trim()
                val names = name.split(",".toRegex()).toTypedArray()
                for (string in names) {
                    hsEpgName[string] = obj
                }
            }
        }

        @JvmStatic
        fun getEpgNameInfo(channelName: String): JsonObject? {
            if (hsEpgName.containsKey(channelName)) {
                val obj = hsEpgName[channelName] as JsonObject
                return obj
            }
            return null
        }
    }
}
