package com.github.tvbox.osc.server

interface DataReceiver {

    fun onTextReceived(text: String)

    fun onApiReceived(url: String)

    fun onLiveApiReceived(url: String)

    fun onDanmuApiReceived(url: String)

    fun onPushReceived(url: String)
}
