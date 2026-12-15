package com.github.tvbox.osc.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

import java.util.ArrayList
import java.util.List

/**
 * @author pj567
 * @date :2021/1/5
 * @description:
 */
class CustomWebReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (action == intent.action && intent.extras != null) {
            val action = intent.extras?.getString("action")
            if (action == REFRESH_PARSE) {
                /*String name = intent.getExtras().getString("name");
                String url = intent.getExtras().getString("url");*/
                return
            } else if (action == REFRESH_LIVE) {
                return
            } else {
                return
            }
            /*if (callback != null) {
                for (Callback call : callback) {
                    call.onChange(action, refreshObj);
                }
            }*/
        }
    }

    interface Callback {
        fun onChange(action: String, obj: Any?)
    }

    companion object {
        @JvmField
        val action = "android.content.movie.custom.web.Action"

        @JvmField
        val REFRESH_SOURCE = "source"
        @JvmField
        val REFRESH_LIVE = "live"
        @JvmField
        val REFRESH_PARSE = "parse"

        val callback: MutableList<Callback> = ArrayList()
    }
}
