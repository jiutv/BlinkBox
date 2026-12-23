package com.github.tvbox.osc.subtitle

import android.net.Uri
import android.text.TextUtils
import android.util.Base64
import android.util.Log
import com.github.tvbox.osc.subtitle.exception.FatalParsingException
import com.github.tvbox.osc.subtitle.format.FormatASS
import com.github.tvbox.osc.subtitle.format.FormatSRT
import com.github.tvbox.osc.subtitle.format.FormatSTL
import com.github.tvbox.osc.subtitle.format.TimedTextFileFormat
import com.github.tvbox.osc.subtitle.model.TimedTextObject
import com.github.tvbox.osc.subtitle.runtime.AppTaskExecutor
import com.github.tvbox.osc.util.FileUtils
import com.github.tvbox.osc.util.UnicodeReader
import com.lzy.okgo.OkGo
import okhttp3.Response
import org.apache.commons.io.input.ReaderInputStream
import org.mozilla.universalchardet.UniversalDetector
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.Reader
import java.net.URLDecoder
import java.nio.charset.Charset
import java.util.Locale

/**
 * @author AveryZhong.
 */
class SubtitleLoader private constructor() {

    fun loadSubtitle(path: String?): SubtitleLoadSuccessResult? {
        if (TextUtils.isEmpty(path)) {
            return null
        }
        try {
            val p = path!!
            if (p.startsWith("http://") || p.startsWith("https://")) {
                return loadFromRemote(p)
            } else if (p.startsWith("data:")) {
                return loadFromData(p)
            } else {
                return loadFromLocal(p)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }

    interface Callback {
        fun onSuccess(subtitleLoadSuccessResult: SubtitleLoadSuccessResult?)

        fun onError(exception: Exception)
    }

    companion object {
        private const val TAG = "SubtitleLoader"

        @JvmStatic
        fun loadSubtitle(path: String?, callback: Callback?) {
            if (TextUtils.isEmpty(path)) {
                return
            }
            val p = path!!
            if (p.startsWith("http://") || p.startsWith("https://")) {
                loadFromRemoteAsync(p, callback)
            } else if (p.startsWith("data:")) {
                loadFromDataAsync(p, callback)
            } else {
                loadFromLocalAsync(p, callback)
            }
        }

        private fun loadFromDataAsync(dataPath: String, callback: Callback?) {
            AppTaskExecutor.deskIO().execute {
                try {
                    val result = loadFromData(dataPath)
                    if (callback != null) {
                        AppTaskExecutor.mainThread().execute {
                            callback.onSuccess(result)
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    if (callback != null) {
                        AppTaskExecutor.mainThread().execute {
                            callback.onError(e)
                        }
                    }
                }
            }
        }

        private fun loadFromRemoteAsync(remoteSubtitlePath: String, callback: Callback?) {
            AppTaskExecutor.deskIO().execute {
                try {
                    val subtitleLoadSuccessResult = loadFromRemote(remoteSubtitlePath)
                    if (callback != null) {
                        AppTaskExecutor.mainThread().execute {
                            callback.onSuccess(subtitleLoadSuccessResult)
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    if (callback != null) {
                        AppTaskExecutor.mainThread().execute {
                            callback.onError(e)
                        }
                    }
                }
            }
        }

        private fun loadFromLocalAsync(localSubtitlePath: String, callback: Callback?) {
            AppTaskExecutor.deskIO().execute {
                try {
                    val subtitleLoadSuccessResult = loadFromLocal(localSubtitlePath)
                    if (callback != null) {
                        AppTaskExecutor.mainThread().execute {
                            callback.onSuccess(subtitleLoadSuccessResult)
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    if (callback != null) {
                        AppTaskExecutor.mainThread().execute {
                            callback.onError(e)
                        }
                    }
                }
            }
        }

        private fun loadFromData(dataPath: String): SubtitleLoadSuccessResult {
            val comma = dataPath.indexOf(',')
            if (comma < 0) throw IOException("Invalid subtitle data URI")
            val fragment = dataPath.indexOf('#', comma + 1)
            val metadata = dataPath.substring(5, comma).lowercase(Locale.getDefault())
            val encoded = dataPath.substring(comma + 1, if (fragment < 0) dataPath.length else fragment)
            val bytes: ByteArray
            if (metadata.contains(";base64")) {
                bytes = Base64.decode(encoded, Base64.DEFAULT)
            } else {
                bytes = Uri.decode(encoded).toByteArray(Charsets.UTF_8)
            }
            var fileName = if (fragment < 0) "subtitle.ass" else Uri.decode(dataPath.substring(fragment + 1))
            if (!FileUtils.hasExtension(fileName)) {
                fileName += if (metadata.contains("vtt")) ".vtt" else ".ass"
            }
            val content = String(bytes, Charsets.UTF_8)
            val result = SubtitleLoadSuccessResult()
            result.timedTextObject = loadAndParse(ByteArrayInputStream(bytes), fileName)
            result.fileName = fileName
            result.content = content
            result.subtitlePath = dataPath
            return result
        }

        private fun loadFromRemote(remoteSubtitlePath: String): SubtitleLoadSuccessResult {
            Log.d(TAG, "parseRemote: remoteSubtitlePath = $remoteSubtitlePath")
            var referer = ""
            if (remoteSubtitlePath.contains("alicloud") || remoteSubtitlePath.contains("aliyundrive")) {
                referer = "https://www.aliyundrive.com/"
            } else if (remoteSubtitlePath.contains("assrt.net")) {
                referer = "https://secure.assrt.net/"
            }
            val ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/94.0.4606.54 Safari/537.36"
            val response: Response = OkGo.get<String>(remoteSubtitlePath.split("#")[0])
                .headers("Referer", referer)
                .headers("User-Agent", ua)
                .execute()
            val bytes = response.body()?.bytes() ?: ByteArray(0)
            val detector = UniversalDetector(null)
            detector.handleData(bytes, 0, bytes.size)
            detector.dataEnd()
            var encoding: String? = detector.detectedCharset
            if (TextUtils.isEmpty(encoding)) encoding = "UTF-8"
            val content = String(bytes, Charset.forName(encoding!!))
            val is1: InputStream = ByteArrayInputStream(content.toByteArray())
            var filename = ""
            val contentDispostion = response.header("content-disposition", "") ?: ""
            val cd = contentDispostion.split(";")
            if (cd.size > 1) {
                var filenameInfo = cd[1]
                filenameInfo = filenameInfo.trim()
                if (filenameInfo.startsWith("filename=")) {
                    filename = filenameInfo.replace("filename=", "")
                    filename = filename.replace("\"", "")
                } else if (filenameInfo.startsWith("filename*=")) {
                    filename = filenameInfo.substring(filenameInfo.lastIndexOf("''") + 2)
                }
                filename = filename.trim()
                filename = URLDecoder.decode(filename)
            }
            var filePath = filename
            if (filename.isEmpty()) {
                val uri = Uri.parse(remoteSubtitlePath)
                filePath = uri.path!!
            }
            if (!filePath.contains(".") && remoteSubtitlePath.contains("#")) {
                filePath = remoteSubtitlePath.split("#")[1]
                filePath = URLDecoder.decode(filePath)
            }
            val subtitleLoadSuccessResult = SubtitleLoadSuccessResult()
            subtitleLoadSuccessResult.timedTextObject = loadAndParse(is1, filePath)
            subtitleLoadSuccessResult.fileName = filePath
            subtitleLoadSuccessResult.content = content
            subtitleLoadSuccessResult.subtitlePath = remoteSubtitlePath
            return subtitleLoadSuccessResult
        }

        private fun loadFromLocal(localSubtitlePath: String): SubtitleLoadSuccessResult? {
            Log.d(TAG, "parseLocal: localSubtitlePath = $localSubtitlePath")
            val file = File(localSubtitlePath)
            if (!file.exists()) {
                Log.d(TAG, "parseLocal: localSubtitlePath = $localSubtitlePath file not exsits")
                return null
            }
            val bytes = FileUtils.readSimple(file)!!
            val detector = UniversalDetector(null)
            detector.handleData(bytes, 0, bytes.size)
            detector.dataEnd()
            val encoding = detector.detectedCharset
            val content = String(bytes, Charset.forName(encoding!!))
            val is1: InputStream = ByteArrayInputStream(content.toByteArray())
            val filePath = file.path
            val subtitleLoadSuccessResult = SubtitleLoadSuccessResult()
            subtitleLoadSuccessResult.timedTextObject = loadAndParse(is1, filePath)
            val fileName = filePath.substring(filePath.lastIndexOf("/") + 1)
            subtitleLoadSuccessResult.fileName = fileName
            subtitleLoadSuccessResult.subtitlePath = localSubtitlePath
            return subtitleLoadSuccessResult
        }

        private fun loadAndParse(is1: InputStream, filePath: String): TimedTextObject? {
            val fileName = filePath.substring(filePath.lastIndexOf("/") + 1)
            var ext = ""
            if (fileName.lastIndexOf(".") > 0) {
                ext = fileName.substring(fileName.lastIndexOf("."))
            }
            Log.d(TAG, "parse: name = $fileName, ext = $ext")
            val reader: Reader = UnicodeReader(is1) // 处理有BOM头的utf8
            val newInputStream: InputStream = ReaderInputStream(reader, Charset.defaultCharset())
            if (".srt".equals(ext, ignoreCase = true)) {
                return FormatSRT().parseFile(fileName, newInputStream)
            } else if (".ass".equals(ext, ignoreCase = true)) {
                return FormatASS().parseFile(fileName, newInputStream)
            } else if (".stl".equals(ext, ignoreCase = true)) {
                return FormatSTL().parseFile(fileName, newInputStream)
            } else if (".ttml".equals(ext, ignoreCase = true)) {
                return FormatSTL().parseFile(fileName, newInputStream)
            }
            val arr: Array<TimedTextFileFormat> = arrayOf(FormatSRT(), FormatASS(), FormatSTL(), FormatSTL())
            for (oneFormat in arr) {
                try {
                    val obj = oneFormat.parseFile(fileName, newInputStream)
                    return obj
                } catch (e: Exception) {
                    continue
                }
            }
            return null
        }
    }
}
