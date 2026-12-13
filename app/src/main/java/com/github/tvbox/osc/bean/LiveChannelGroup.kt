package com.github.tvbox.osc.bean;

import java.util.ArrayList

class LiveChannelGroup {
    /**
     * groupIndex : 分组索引号
     * groupName : 分组名称
     * password : 分组密码
     */
    var groupIndex = 0

    var groupName: String? = null

    var groupPassword: String? = null

    var liveChannels: ArrayList<LiveChannelItem>? = null
}
