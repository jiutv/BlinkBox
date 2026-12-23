package com.github.tvbox.osc.subtitle

import com.github.tvbox.osc.subtitle.model.Subtitle

/**
 * @author AveryZhong.
 */
class SubtitleFinder private constructor() {

    init {
        throw AssertionError("No instance for you")
    }

    companion object {
        @JvmStatic
        fun find(position: Long, subtitles: List<Subtitle>?): Subtitle? {
            if (subtitles == null || subtitles.isEmpty()) {
                return null
            }
            var start = 0
            var end = subtitles.size - 1
            while (start <= end) {
                val middle = (start + end) / 2
                val middleSubtitle = subtitles[middle]
                val startMs = middleSubtitle.start!!.mseconds
                val endMs = middleSubtitle.end!!.mseconds
                if (position < startMs) {
                    if (position > endMs) {
                        return middleSubtitle
                    }
                    end = middle - 1
                } else if (position > endMs) {
                    if (position < startMs) {
                        return middleSubtitle
                    }
                    start = middle + 1
                } else if (position >= startMs && position <= endMs) {
                    return middleSubtitle
                }
            }
            return null
        }
    }
}
