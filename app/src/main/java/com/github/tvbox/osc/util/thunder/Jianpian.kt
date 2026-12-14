package com.github.tvbox.osc.util.thunder

import android.net.Uri
import android.text.TextUtils
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.util.LocalIPAddress
import com.p2p.P2PClass
import java.io.UnsupportedEncodingException
import java.net.URLDecoder
import java.net.URLEncoder


object Jianpian {

    @JvmStatic
    fun JPUrlDec(url: String): String {
        if (App.getp2p() != null) {
            try {
                val decode = URLDecoder.decode(url, "UTF-8")
                val split = decode.split("\\|".toRegex())
                var replace = split[0].replace("xg://", "ftp://")
                if (replace.contains("xgplay://")) {
                    replace = split[0].replace("xgplay://", "ftp://")
                }
                if (!TextUtils.isEmpty(App.burl)) {
                    App.getp2p().P2Pdoxpause(App.burl.toByteArray(charset("GBK")))
                    App.getp2p().P2Pdoxdel(App.burl.toByteArray(charset("GBK")))
                }
                App.burl = replace
                App.getp2p().P2Pdoxstart(replace.toByteArray(charset("GBK")))
                App.getp2p().P2Pdoxadd(replace.toByteArray(charset("GBK")))
                return "http://" + LocalIPAddress.getIP(App.getInstance()) + ":" + P2PClass.port + "/" + URLEncoder.encode(Uri.parse(replace).getLastPathSegment(), "GBK")
            } catch (e: Exception) {
                return e.getLocalizedMessage() ?: ""
            }
        } else {
            return ""
        }
    }

    @JvmStatic
    fun finish() {
        if (!TextUtils.isEmpty(App.burl) && App.getp2p() != null) {
            try {
                App.getp2p().P2Pdoxpause(App.burl.toByteArray(charset("GBK")))
                App.getp2p().P2Pdoxdel(App.burl.toByteArray(charset("GBK")))
                App.burl = ""
            } catch (e: UnsupportedEncodingException) {
                e.printStackTrace()
            }
        }
    }

    @JvmStatic
    fun isJpUrl(url: String): Boolean {
        return url.startsWith("tvbox-xg:") || (Thunder.isFtp(url) && url.contains("gbl.114s"))
    }
}
