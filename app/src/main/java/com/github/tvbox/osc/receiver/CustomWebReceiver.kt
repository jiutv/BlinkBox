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
        if (ACTION == intent.action && intent.extras != null) {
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
        const val ACTION = "android.content.movie.custom.web.Action"

        const val REFRESH_SOURCE = "source"
        const val REFRESH_LIVE = "live"
        const val REFRESH_PARSE = "parse"

        val callback: MutableList<Callback> = ArrayList()
    }
}
