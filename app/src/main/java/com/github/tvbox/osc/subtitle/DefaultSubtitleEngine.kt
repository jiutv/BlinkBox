package com.github.tvbox.osc.subtitle

import android.os.Handler
import android.os.Looper
import android.os.Message
import android.text.TextUtils
import android.util.Log
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.cache.CacheManager
import com.github.tvbox.osc.subtitle.model.Subtitle
import com.github.tvbox.osc.subtitle.model.Time
import com.github.tvbox.osc.util.FileUtils
import com.github.tvbox.osc.util.MD5
import com.github.tvbox.osc.util.SubtitleHelper
import java.io.File
import java.util.TreeMap
import xyz.doikki.videoplayer.player.AbstractPlayer

/**
 * @author AveryZhong.
 */
class DefaultSubtitleEngine : SubtitleEngine {

    private var mWorkHandler: Handler? = null
    private var mSubtitles: MutableList<Subtitle>? = null
    private var mUIRenderTask: UIRenderTask? = null
    private var mMediaPlayer: AbstractPlayer? = null
    private var mOnSubtitlePreparedListener: SubtitleEngine.OnSubtitlePreparedListener? = null
    private var mOnSubtitleChangeListener: SubtitleEngine.OnSubtitleChangeListener? = null
    private var mergeSameTime: Boolean = false
    private var playSubtitleCacheKey: String? = null

    override fun bindToMediaPlayer(mediaPlayer: AbstractPlayer?) {
        mMediaPlayer = mediaPlayer
    }

    override fun setSubtitlePath(path: String?) {
        initWorkThread()
        reset()
        if (TextUtils.isEmpty(path)) {
            Log.w(TAG, "loadSubtitleFromRemote: path is null.")
            return
        }

        SubtitleLoader.loadSubtitle(path, object : SubtitleLoader.Callback {
            override fun onSuccess(subtitleLoadSuccessResult: SubtitleLoadSuccessResult?) {
                if (subtitleLoadSuccessResult == null) {
                    Log.d(TAG, "onSuccess: subtitleLoadSuccessResult is null.")
                    return
                }
                val timedTextObject = subtitleLoadSuccessResult.timedTextObject
                if (timedTextObject == null) {
                    Log.d(TAG, "onSuccess: timedTextObject is null.")
                    return
                }
                val captions: TreeMap<Int, Subtitle> = timedTextObject.captions
                mSubtitles = buildSubtitles(captions)
                setSubtitleDelay(SubtitleHelper.getTimeDelay())
                notifyPrepared()

                val subtitlePath = subtitleLoadSuccessResult.subtitlePath
                if (subtitlePath != null && (subtitlePath.startsWith("http://") || subtitlePath.startsWith("https://"))) {
                    val subtitleFileCacheDir = App.getInstance().cacheDir.absolutePath + "/zimu/"
                    val cacheDir = File(subtitleFileCacheDir)
                    if (!cacheDir.exists()) {
                        cacheDir.mkdirs()
                    }
                    val subtitleFile = subtitleFileCacheDir + subtitleLoadSuccessResult.fileName
                    val cacheSubtitleFile = File(subtitleFile)
                    val writeResult = FileUtils.writeSimple(subtitleLoadSuccessResult.content!!.toByteArray(), cacheSubtitleFile)
                    if (writeResult && playSubtitleCacheKey != null) {
                        CacheManager.save(MD5.string2MD5(getPlaySubtitleCacheKey()), subtitleFile)
                    }
                } else {
                    CacheManager.save(MD5.string2MD5(getPlaySubtitleCacheKey()), path)
                }
            }

            override fun onError(exception: Exception) {
                Log.e(TAG, "onError: " + exception.message)
            }
        })
    }

    fun setMergeSameTime(mergeSameTime: Boolean) {
        this.mergeSameTime = mergeSameTime
    }

    private fun buildSubtitles(captions: TreeMap<Int, Subtitle>): MutableList<Subtitle> {
        val subtitles = ArrayList<Subtitle>()
        for (subtitle in captions.values) {
            if (mergeSameTime && subtitles.isNotEmpty()) {
                val previous = subtitles[subtitles.size - 1]
                if (previous.start!!.mseconds == subtitle.start!!.mseconds
                    && previous.end!!.mseconds == subtitle.end!!.mseconds
                ) {
                    val lines = previous.lines
                    if (lines == null) {
                        val newLines = ArrayList<Subtitle>()
                        newLines.add(previous)
                        previous.lines = newLines
                        newLines.add(subtitle)
                    } else {
                        lines.add(subtitle)
                    }
                    if (!TextUtils.isEmpty(subtitle.content)) {
                        if (!TextUtils.isEmpty(previous.content)) previous.content += "\n"
                        previous.content += subtitle.content
                    }
                    continue
                }
            }
            if (mergeSameTime) {
                subtitle.lines = ArrayList()
                subtitle.lines!!.add(subtitle)
            }
            subtitles.add(subtitle)
        }
        return subtitles
    }

    override fun setSubtitleDelay(milliseconds: Int?) {
        val delay = milliseconds ?: return
        if (delay == 0) {
            return
        }
        val thisSubtitles = mSubtitles
        if (thisSubtitles == null || thisSubtitles.isEmpty()) {
            return
        }
        mSubtitles = null
        for (subtitle in thisSubtitles) {
            val start = subtitle.start!!
            val end = subtitle.end!!
            start.mseconds += delay
            end.mseconds += delay
            if (start.mseconds <= 0) {
                start.mseconds = 0
            }
            if (end.mseconds <= 0) {
                end.mseconds = 0
            }
            subtitle.start = start
            subtitle.end = end
        }
        mSubtitles = thisSubtitles
    }

    override fun setPlaySubtitleCacheKey(cacheKey: String?) {
        playSubtitleCacheKey = cacheKey
    }

    override fun getPlaySubtitleCacheKey(): String? {
        return playSubtitleCacheKey
    }

    override fun reset() {
        stop()
        mSubtitles = null
        mUIRenderTask = null
    }

    override fun start() {
        Log.d(TAG, "start: ")
        if (mMediaPlayer == null) {
            Log.w(
                TAG,
                "MediaPlayer is not bind, You must bind MediaPlayer to " +
                    SubtitleEngine::class.java.simpleName +
                    " before start() method be called," +
                    " you can do this by call " +
                    "bindToMediaPlayer(MediaPlayer mediaPlayer) method."
            )
            return
        }
        stop()
        if (mWorkHandler != null) {
            mWorkHandler!!.sendEmptyMessageDelayed(MSG_REFRESH, REFRESH_INTERVAL.toLong())
        }
    }

    override fun pause() {
        stop()
    }

    override fun resume() {
        start()
    }

    override fun stop() {
        if (mWorkHandler != null) {
            mWorkHandler!!.removeMessages(MSG_REFRESH)
        }
    }

    override fun destroy() {
        Log.d(TAG, "destroy: ")
        stopWorkThread()
        reset()
    }

    private fun initWorkThread() {
        stopWorkThread()
        mWorkHandler = Handler(Looper.getMainLooper(), Handler.Callback { _: Message ->
            try {
                var delay = REFRESH_INTERVAL.toLong()
                val player = mMediaPlayer
                if (player != null && player.isPlaying) {
                    val position = player.currentPosition
                    val subtitle = SubtitleFinder.find(position, mSubtitles)
                    notifyRefreshUI(subtitle)
                    if (subtitle != null) {
                        delay = subtitle.end!!.mseconds - position
                    }
                }
                if (mWorkHandler != null) {
                    mWorkHandler!!.sendEmptyMessageDelayed(MSG_REFRESH, delay)
                }
            } catch (e: Exception) {
                // ignored
            }
            true
        })
    }

    private fun stopWorkThread() {
        if (mWorkHandler != null) {
            mWorkHandler!!.removeCallbacksAndMessages(null)
            mWorkHandler = null
        }
    }

    private fun notifyRefreshUI(subtitle: Subtitle?) {
        if (mUIRenderTask == null) {
            mUIRenderTask = UIRenderTask(mOnSubtitleChangeListener)
        }
        mUIRenderTask!!.execute(subtitle)
    }

    private fun notifyPrepared() {
        mOnSubtitlePreparedListener?.onSubtitlePrepared(mSubtitles)
    }

    override fun setOnSubtitlePreparedListener(listener: SubtitleEngine.OnSubtitlePreparedListener?) {
        mOnSubtitlePreparedListener = listener
    }

    override fun setOnSubtitleChangeListener(listener: SubtitleEngine.OnSubtitleChangeListener?) {
        mOnSubtitleChangeListener = listener
    }

    companion object {
        private const val TAG = "DefaultSubtitleEngine"
        private const val MSG_REFRESH = 0x888
        private const val REFRESH_INTERVAL = 100
    }
}
