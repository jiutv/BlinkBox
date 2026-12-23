package com.github.tvbox.osc.player

import java.util.ArrayList

open class TrackInfo {
    open val audio: MutableList<TrackInfoBean> = ArrayList()
    open val video: MutableList<TrackInfoBean> = ArrayList()
    open val subtitle: MutableList<TrackInfoBean> = ArrayList()

    open fun getAudioSelected(track: Boolean): Int {
        return getSelected(audio, track)
    }

    open fun getSubtitleSelected(track: Boolean): Int {
        return getSelected(subtitle, track)
    }

    open fun getSelected(list: List<@JvmSuppressWildcards TrackInfoBean>, track: Boolean): Int {
        var i = 0
        for (trackInfoBean in list) {
            if (trackInfoBean.selected) return if (track) trackInfoBean.trackId else i
            i++
        }
        return 99999
    }

    open fun addAudio(audio: TrackInfoBean) {
        this.audio.add(audio)
    }

    open fun getVideoSelected(track: Boolean): Int {
        return getSelected(video, track)
    }

    open fun addVideo(video: TrackInfoBean) {
        this.video.add(video)
    }

    open fun addSubtitle(subtitle: TrackInfoBean) {
        this.subtitle.add(subtitle)
    }
}
