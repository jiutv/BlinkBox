package com.github.tvbox.osc.player

import android.content.Context
import android.text.TextUtils
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.bean.IJKCode
import com.github.tvbox.osc.server.ControlManager
import com.github.tvbox.osc.util.AudioTrackMemory
import com.github.tvbox.osc.util.FileUtils
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.LOG
import com.github.tvbox.osc.util.MD5
import com.orhanobut.hawk.Hawk
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import tv.danmaku.ijk.media.player.IMediaPlayer
import tv.danmaku.ijk.media.player.IjkMediaMeta
import tv.danmaku.ijk.media.player.IjkMediaPlayer as IjkLib
import tv.danmaku.ijk.media.player.misc.IMediaFormat
import tv.danmaku.ijk.media.player.misc.ITrackInfo
import tv.danmaku.ijk.media.player.misc.IjkTrackInfo
import xyz.doikki.videoplayer.exo.ExoMediaSourceHelper
import xyz.doikki.videoplayer.ijk.IjkPlayer

open class IjkMediaPlayer(context: Context, codec: IJKCode?) : IjkPlayer(context) {

    private var codec: IJKCode? = null

    @JvmField
    protected var currentPlayPath: String? = null

    init {
        this.codec = codec
        memory = AudioTrackMemory.getInstance(context)
    }

    override fun setOptions() {
        super.setOptions()
        val codecTmp = this.codec ?: ApiConfig.get().getCurrentIJKCode()
        val options = codecTmp.option
        if (options != null) {
            for ((key, value) in options) {
                // key 形如 "category|name"，远程/用户配置可能缺失 category 或格式异常，
                // 直接 split + toInt 会抛 NumberFormatException（如 "4|opensles"）导致播放器 start 崩溃。
                val pipeIndex = key.indexOf('|')
                val categoryStr = if (pipeIndex >= 0) key.substring(0, pipeIndex).trim() else ""
                val name = if (pipeIndex >= 0) key.substring(pipeIndex + 1).trim() else key.trim()
                val category = categoryStr.toIntOrNull()
                if (category == null || name.isEmpty()) {
                    // 非法 option 跳过，避免崩溃
                    continue
                }
                try {
                    val valLong = value.toLong()
                    mMediaPlayer.setOption(category, name, valLong)
                } catch (e: Exception) {
                    mMediaPlayer.setOption(category, name, value)
                }
            }
        }
        mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_PLAYER, "max-fps", 30L)

        // 设置视频流格式
//        mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_PLAYER, "overlay-format", IjkLib.SDL_FCC_RV32)

        //开启内置字幕
        mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_PLAYER, "subtitle", 1L)
        mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_FORMAT, "dns_cache_clear", 1L)
        mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_FORMAT, "dns_cache_timeout", -1L)
        mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_FORMAT, "safe", 0L)

        if (Hawk.get(HawkConfig.PLAYER_IS_LIVE, false)) {
            LOG.i("echo-type-直播")
            mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_PLAYER, "max_cached_duration", 300L)
            mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_FORMAT, "flush_packets", 1L)
            mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_PLAYER, "min-frames", 1L)
            mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_CODEC, "threads", "1")
        } else {
            LOG.i("echo-type-点播")
            // 降低延迟
            mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_PLAYER, "max_cached_duration", 3000L)
            mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_FORMAT, "infbuf", 0L)
            mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_CODEC, "threads", "2")
        }
//        mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_PLAYER, "sync-av-start", 1L);//强制音画同步
    }

    override fun setDataSource(path: String, headers: Map<String, String>?) {
        var dataPath = path
        try {
            when (getStreamType(dataPath)) {
                RTSP_UDP_RTP -> {
                    mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_FORMAT, "infbuf", 1L)
                    mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_FORMAT, "rtsp_transport", "tcp")
                    mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_FORMAT, "rtsp_flags", "prefer_tcp")
                    mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_FORMAT, "probesize", 512 * 1000L)
                    mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_FORMAT, "analyzeduration", 2 * 1000 * 1000L)
                }

                CACHE_VIDEO -> {
                    if (Hawk.get(HawkConfig.IJK_CACHE_PLAY, false)) {
                        val cachePath = FileUtils.getCachePath() + "/ijkcaches/"
                        val cacheFile = File(cachePath)
                        if (!cacheFile.exists()) cacheFile.mkdirs()
                        val tmpMd5 = MD5.string2MD5(dataPath)
                        val cacheFilePath = "$cachePath$tmpMd5.file"
                        val cacheMapPath = "$cachePath$tmpMd5.map"

                        mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_FORMAT, "cache_file_path", cacheFilePath)
                        mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_FORMAT, "cache_map_path", cacheMapPath)
                        mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_FORMAT, "parse_cache_map", 1L)
                        mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_FORMAT, "auto_save_map", 1L)
                        mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_FORMAT, "cache_max_capacity", 60 * 1024 * 1024L)
                        dataPath = "ijkio:cache:ffio:$dataPath"
                    }
                }

                M3U8 -> {
                    // 直播且是ijk的时候自动自动走代理解决DNS
                    if (Hawk.get(HawkConfig.PLAYER_IS_LIVE, false)) {
                        val uri = URI(dataPath)
                        val host = uri.host
                        if (ITV_TARGET_DOMAIN.equals(host, ignoreCase = true)) {
                            dataPath = ControlManager.get().getAddress(true) +
                                "proxy?go=live&type=m3u8&url=" + URLEncoder.encode(dataPath, "UTF-8")
                        }
                    }
                }

                else -> {
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        setDataSourceHeader(headers)
        mMediaPlayer.setOption(
            IjkLib.OPT_CATEGORY_FORMAT,
            "protocol_whitelist",
            "ijkio,ffio,async,cache,crypto,file,dash,http,https,ijkhttphook,ijkinject,ijklivehook,ijklongurl,ijksegment,ijktcphook,pipe,rtp,tcp,tls,udp,ijkurlhook,data"
        )
        currentPlayPath = dataPath
        super.setDataSource(dataPath, null)
    }

    private fun getStreamType(path: String?): Int {
        if (TextUtils.isEmpty(path)) {
            return OTHER
        }
        // 低成本检查 RTSP/UDP/RTP 类型
        val lowerPath = path!!.lowercase(Locale.getDefault())
        if (lowerPath.startsWith("rtsp://") || lowerPath.startsWith("udp://") || lowerPath.startsWith("rtp://")) {
            return RTSP_UDP_RTP
        }
        val cleanUrl = path.split("?")[0]
        if (cleanUrl.endsWith(".m3u8")) {
            return M3U8
        }
        if (cleanUrl.endsWith(".mp4") || cleanUrl.endsWith(".mkv") || cleanUrl.endsWith(".avi")) {
            return CACHE_VIDEO
        }
        return OTHER
    }

    private fun setDataSourceHeader(headers: Map<String, String>?) {
        val playHeaders = LinkedHashMap<String, String>()
        var userAgent: String? = null
        var hasAccept = false
        if (headers != null && headers.isNotEmpty()) {
            for ((key, value) in headers) {
                if (TextUtils.isEmpty(key) || TextUtils.isEmpty(value)) {
                    continue
                }
                if (ExoMediaSourceHelper.HEADER_FORMAT.equals(key, ignoreCase = true)) {
                    continue
                }
                if ("User-Agent".equals(key, ignoreCase = true)) {
                    userAgent = value.trim()
                } else {
                    if ("Accept".equals(key, ignoreCase = true)) {
                        hasAccept = true
                    }
                    playHeaders[key] = value.trim()
                }
            }
        }
        val ua = if (TextUtils.isEmpty(userAgent)) DEFAULT_USER_AGENT else userAgent!!
        if (!hasAccept) {
            playHeaders["Accept"] = DEFAULT_ACCEPT
        }
        if (ua.isNotEmpty()) {
            mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_FORMAT, "user_agent", ua)
        }
        if (playHeaders.isNotEmpty()) {
            val sb = StringBuilder()
            for ((key, value) in playHeaders) {
                sb.append(key)
                sb.append(": ")
                sb.append(value)
                sb.append("\r\n")
            }
            mMediaPlayer.setOption(IjkLib.OPT_CATEGORY_FORMAT, "headers", sb.toString())
        }
    }

    open fun getTrackInfo(): TrackInfo? {
        val trackInfo = mMediaPlayer.getTrackInfo() ?: return null
        val data = TrackInfo()
        val subtitleSelected = mMediaPlayer.getSelectedTrack(ITrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT)
        val audioSelected = mMediaPlayer.getSelectedTrack(ITrackInfo.MEDIA_TRACK_TYPE_AUDIO)
        val videoSelected = mMediaPlayer.getSelectedTrack(ITrackInfo.MEDIA_TRACK_TYPE_VIDEO)
        var index = 0
        for (info in trackInfo) {
            if (info.getTrackType() == ITrackInfo.MEDIA_TRACK_TYPE_VIDEO) {
                if (isAttachedPicture(info)) {
                    LOG.i("echo-ijk-skip-attached-picture:" + info.getInfoInline())
                    index++
                    continue
                }
                val v = TrackInfoBean()
                val name = processVideoName(info.getInfoInline())
                val language = getFriendlyLanguage(info.getLanguage(), info.getInfoInline())
                v.language = language
                v.name = buildDisplayName("视轨", data.video.size + 1, language, name)
                v.trackId = index
                v.index = index
                v.selected = index == videoSelected
                data.addVideo(v)
            } else if (info.getTrackType() == ITrackInfo.MEDIA_TRACK_TYPE_AUDIO) { //音轨信息
                val a = TrackInfoBean()
                val name = processAudioName(info.getInfoInline())
                a.language = info.getLanguage()
                if (name.startsWith("aac")) a.language = "中文"
                a.name = name
                val language = getFriendlyLanguage(a.language, info.getInfoInline())
                a.language = language
                a.name = buildDisplayName("音轨", data.audio.size + 1, language, name)
                a.trackId = index
                a.index = index
                a.selected = index == audioSelected
                // 如果需要，还可以检查轨道的描述或标题以获取更多信息
                data.addAudio(a)
            } else if (info.getTrackType() == ITrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT) { //内置字幕
                if (!isTextSubtitle(info.getInfoInline())) {
                    LOG.i("echo-ijk-skip-bitmap-subtitle:" + info.getInfoInline())
                    index++
                    continue
                }
                val t = TrackInfoBean()
                t.name = info.getInfoInline()
                t.language = info.getLanguage()
                val language = getFriendlyLanguage(t.language, t.name)
                t.language = language
                t.name = buildDisplayName("字幕", data.subtitle.size + 1, language, "")
                t.trackId = index
                t.index = index
                t.selected = index == subtitleSelected
                data.addSubtitle(t)
            }
            index++
        }
        return data
    }

    // 处理音轨名称格式
    private fun processAudioName(rawName: String?): String {
        if (rawName == null) return ""
        return rawName.replace("AUDIO,", "")
            .replace("N/A,", "")
            .replace(" ", "")
            .replace(Regex("^,+|,+$"), "")
            .replace(",", " / ")
    }

    private fun processVideoName(rawName: String?): String {
        if (rawName == null) return ""
        return rawName.replace("VIDEO,", "")
            .replace("N/A,", "")
            .replace(" ", "")
            .replace(Regex("^,+|,+$"), "")
            .replace(",", " / ")
    }

    private fun isAttachedPicture(info: IjkTrackInfo): Boolean {
        val format: IMediaFormat = info.getFormat() ?: return false
        val codecName = format.getString(IjkMediaMeta.IJKM_KEY_CODEC_NAME)
        return "mjpeg".equals(codecName, ignoreCase = true) &&
            format.getInteger(IjkMediaMeta.IJKM_KEY_BITRATE) <= 0 &&
            format.getInteger(IjkMediaMeta.IJKM_KEY_FPS_NUM) <= 0
    }

    private fun isTextSubtitle(rawName: String?): Boolean {
        val value = rawName?.lowercase(Locale.getDefault()) ?: ""
        return !value.contains("pgs") &&
            !value.contains("hdmv") &&
            !value.contains("dvd subtitle") &&
            !value.contains("dvd_subtitle") &&
            !value.contains("dvb subtitle") &&
            !value.contains("dvb_subtitle") &&
            !value.contains("xsub") &&
            !value.contains("vobsub") &&
            !value.contains("bitmap")
    }

    private fun getFriendlyLanguage(language: String?, rawInfo: String?): String {
        val text = ((language ?: "") + " " + (rawInfo ?: "")).lowercase(Locale.getDefault())
        if (text.contains("yue") || text.contains("cantonese") || text.contains("粤") || text.contains("广东")) {
            return "粤语"
        }
        if (text.contains("zh") || text.contains("chi") || text.contains("zho") || text.contains("chs") ||
            text.contains("cht") || text.contains("cmn") || text.contains("中") ||
            text.contains("国语") || text.contains("普通话")
        ) {
            return "国语"
        }
        if (text.contains("en") || text.contains("eng") || text.contains("english") || text.contains("英")) {
            return "英语"
        }
        if (text.contains("ja") || text.contains("jpn") || text.contains("japanese") || text.contains("日")) {
            return "日语"
        }
        if (text.contains("ko") || text.contains("kor") || text.contains("korean") || text.contains("韩")) {
            return "韩语"
        }
        if (text.contains("tha") || text.contains("thai") || text.contains("th")) {
            return "泰语"
        }
        return ""
    }

    private fun buildDisplayName(prefix: String, number: Int, language: String?, detail: String?): String {
        val builder = StringBuilder(prefix).append(number)
        if (language != null && language.isNotEmpty()) {
            builder.append(" - ").append(language)
        }
        if (detail != null && detail.isNotEmpty()) {
            builder.append(" ").append(detail)
        }
        return builder.toString()
    }

    open fun setTrack(trackIndex: Int) {
        val audioSelected = mMediaPlayer.getSelectedTrack(ITrackInfo.MEDIA_TRACK_TYPE_AUDIO)
        val subtitleSelected = mMediaPlayer.getSelectedTrack(ITrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT)
        if (trackIndex != audioSelected && trackIndex != subtitleSelected) {
            mMediaPlayer.selectTrack(trackIndex)
        }
    }

    open fun setTrack(trackIndex: Int, playKey: String?) {
        val audioSelected = mMediaPlayer.getSelectedTrack(ITrackInfo.MEDIA_TRACK_TYPE_AUDIO)
        if (trackIndex != audioSelected) {
            if (!playKey.isNullOrEmpty()) {
                memory?.save(playKey, trackIndex)
            }
            mMediaPlayer.selectTrack(trackIndex)
        }
    }

    open fun setOnTimedTextListener(listener: IMediaPlayer.OnTimedTextListener?) {
        mMediaPlayer.setOnTimedTextListener(listener)
    }

    open fun loadDefaultTrack(trackInfo: TrackInfo?, playKey: String?) {
        if (trackInfo != null && trackInfo.audio.size > 1) {
            val trackIndex = if (playKey != null) memory?.ijkLoad(playKey) else null
            if (trackIndex == null || trackIndex == -1) {
                val firsIndex = trackInfo.audio[0].index
                setTrack(firsIndex)
                return
            }
            setTrack(trackIndex)
        }
    }

    companion object {
        private var memory: AudioTrackMemory? = null
        private const val DEFAULT_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Safari/537.36"
        private const val DEFAULT_ACCEPT = "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8,application/json;q=0.9"
        private const val ITV_TARGET_DOMAIN = "gslbserv.itv.cmvideo.cn"
        private const val RTSP_UDP_RTP = 1
        private const val CACHE_VIDEO = 2
        private const val M3U8 = 3
        private const val OTHER = 0
    }
}
