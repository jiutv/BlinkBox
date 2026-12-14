package com.github.tvbox.osc.bean

import java.util.ArrayList

class LiveChannelGroup {
    var groupIndex: Int = 0
    var groupName: String? = null
    var groupPassword: String? = null
    private var liveChannelItems: ArrayList<LiveChannelItem>? = null

    fun getLiveChannels(): ArrayList<LiveChannelItem>? = liveChannelItems
    fun setLiveChannels(items: ArrayList<LiveChannelItem>?) { liveChannelItems = items }
}
