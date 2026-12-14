package com.github.tvbox.osc.util.parser

import android.util.Base64
import com.github.catvod.crawler.SpiderDebug
import org.json.JSONObject
import java.util.ArrayList
import java.util.HashMap
import java.util.LinkedHashMap
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 并发解析，直到获得第一个结果
 */
class JsonParallel {

    companion object {

        private var client: OkHttpClient? = null
        private var executorService: ExecutorService? = null
        private val futures = ArrayList<Future<JSONObject?>>()

        @JvmStatic
        fun parse(jx: LinkedHashMap<String, String>?, url: String): JSONObject {
            try {
                if (jx != null && jx.size > 0) {
                    val okClient = OkHttpClient()
                    client = okClient
                    // 使用线程池并发处理任务
                    val executor = Executors.newFixedThreadPool(5)
                    executorService = executor
                    val completionService = ExecutorCompletionService<JSONObject?>(executor)
                    futures.clear()

                    // 遍历所有的解析配置
                    for (jxName in jx.keys) {
                        val parseUrl = jx[jxName]
                        futures.add(completionService.submit(object : Callable<JSONObject?> {
                            override fun call(): JSONObject? {
                                try {
                                    // 获取请求头，并从中取出实际url
                                    val reqHeaders = getReqHeader(parseUrl)
                                    val realUrl = reqHeaders["url"]
                                    reqHeaders.remove("url")
                                    val headers = Headers.of(reqHeaders)
                                    val request = Request.Builder()
                                        .url(realUrl + url)
                                        .headers(headers)
                                        .tag("ParseTag")
                                        .build()

                                    val call = okClient.newCall(request)
                                    val response = call.execute()
                                    val json = response.body()?.string() ?: return null

                                    val taskResult = Utils.jsonParse(url, json) ?: return null
                                    taskResult.put("jxFrom", jxName)
                                    return taskResult
                                } catch (th: Throwable) {
                                    // 输出日志
                                    return null
                                }
                            }
                        }))
                    }

                    var pTaskResult: JSONObject? = null
                    for (i in futures.indices) {
                        val completed = completionService.take()
                        try {
                            pTaskResult = completed.get()
                            if (pTaskResult != null) {
                                okClient.dispatcher().cancelAll()
                                for (future in futures) {
                                    try {
                                        future.cancel(true)
                                    } catch (t: Throwable) {
                                        SpiderDebug.log(t)
                                    }
                                }
                                futures.clear()
                                break
                            }
                        } catch (th: Throwable) {
                            SpiderDebug.log(th)
                        }
                    }
                    executor.shutdownNow()
                    if (pTaskResult != null)
                        return pTaskResult
                }
            } catch (th: Throwable) {
                SpiderDebug.log(th)
            }
            return JSONObject()
        }

        @JvmStatic
        fun cancelTasks() {
            client?.dispatcher()?.cancelAll()
            for (future in futures) {
                try {
                    future.cancel(true)
                } catch (t: Throwable) {
                }
            }
            futures.clear()
            executorService?.shutdownNow()
        }

        @JvmStatic
        fun getReqHeader(url: String): HashMap<String, String> {
            val reqHeaders = HashMap<String, String>()
            reqHeaders["url"] = url
            if (url.contains("cat_ext")) {
                try {
                    val start = url.indexOf("cat_ext=")
                    val end = url.indexOf("&", start)
                    var ext = url.substring(start + 8, end)
                    ext = String(Base64.decode(ext, Base64.DEFAULT or Base64.URL_SAFE or Base64.NO_WRAP))
                    val newUrl = url.substring(0, start) + url.substring(end + 1)
                    val jsonObject = JSONObject(ext)
                    if (jsonObject.has("header")) {
                        val headerJson = jsonObject.optJSONObject("header")
                        if (headerJson != null) {
                            val keys = headerJson.keys()
                            while (keys.hasNext()) {
                                val key = keys.next()
                                reqHeaders[key] = headerJson.optString(key, "")
                            }
                        }
                    }
                    reqHeaders["url"] = newUrl
                } catch (th: Throwable) {

                }
            }
            return reqHeaders
        }
    }
}
