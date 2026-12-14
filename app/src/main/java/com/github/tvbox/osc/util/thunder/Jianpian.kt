package com.github.tvbox.osc.util.thunder

import android.net.Uri
import android.text.TextUtils
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.util.LocalIPAddress
import com.p2p.P2PClass
import java.net.URLDecoder
import java.net.URLEncoder

object Jianpian {
    @JvmStatic
    fun JPUrlDec(url: String): String {
        val p = App.getp2p() ?: return ""
        return try {
            val decode = URLDecoder.decode(url, "UTF-8")
            val split = decode.split("|")
            var replace = split[0].replace("xg://", "ftp://")
            if (replace.contains("xgplay://")) replace = split[0].replace("xgplay://", "ftp://")
            val burl = App.burl
            if (!TextUtils.isEmpty(burl)) {
                p.P2Pdoxpause(burl!!.toByteArray(charset("GBK")))
                p.P2Pdoxdel(burl.toByteArray(charset("GBK")))
            }
            App.burl = replace
            p.P2Pdoxstart(replace.toByteArray(charset("GBK")))
            p.P2Pdoxadd(replace.toByteArray(charset("GBK")))
            "http://" + LocalIPAddress.getIP(App.getInstance()) + ":" + P2PClass.port + "/" + URLEncoder.encode(Uri.parse(replace).lastPathSegment, "GBK")
        } catch (e: Exception) { e.localizedMessage ?: "" }
    }

    @JvmStatic
    fun finish() {
        val p = App.getp2p() ?: return
        val burl = App.burl
        if (!TextUtils.isEmpty(burl)) {
            try {
                p.P2Pdoxpause(burl!!.toByteArray(charset("GBK")))
                p.P2Pdoxdel(burl.toByteArray(charset("GBK")))
                App.burl = ""
            } catch (e: Exception) { e.printStackTrace() }
        }
    }

    @JvmStatic
    fun isJpUrl(url: String): Boolean = url.startsWith("tvbox-xg:") || (Thunder.isFtp(url) && url.contains("gbl.114s"))
}
