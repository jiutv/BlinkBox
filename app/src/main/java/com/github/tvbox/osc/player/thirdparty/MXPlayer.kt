package com.github.tvbox.osc.player.thirdparty

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Parcelable
import android.util.Log
import com.github.tvbox.osc.base.App
import java.net.URLEncoder

open class MXPlayer {

    open class MXPackageInfo internal constructor(
        val packageName: String,
        val activityName: String
    )

    private class Subtitle private constructor(val uri: Uri) {
        var name: String? = null
        var filename: String? = null

        init {
            if (uri.scheme == null) {
                throw IllegalStateException("Scheme is missed for subtitle URI $uri")
            }
        }

        constructor(uriStr: String) : this(Uri.parse(uriStr))
    }

    companion object {
        @JvmField
        val TAG = "ThirdParty.MXPlayer"

        private const val PACKAGE_NAME_PRO = "com.mxtech.videoplayer.pro"
        private const val PACKAGE_NAME_AD = "com.mxtech.videoplayer.ad"
        private const val PLAYBACK_ACTIVITY_PRO = "com.mxtech.videoplayer.ActivityScreen"
        private const val PLAYBACK_ACTIVITY_AD = "com.mxtech.videoplayer.ad.ActivityScreen"

        private val PACKAGES = arrayOf(
            MXPackageInfo(PACKAGE_NAME_PRO, PLAYBACK_ACTIVITY_PRO),
            MXPackageInfo(PACKAGE_NAME_AD, PLAYBACK_ACTIVITY_AD)
        )

        /**
         * @return null if any MX Player packages not exist.
         */
        @JvmStatic
        fun getPackageInfo(): MXPackageInfo? {
            for (pkg in PACKAGES) {
                try {
                    val info = App.getInstance().getPackageManager().getApplicationInfo(pkg.packageName, 0)
                    if (info.enabled) {
                        return pkg
                    } else {
                        Log.v(TAG, "MX Player package `${pkg.packageName}` is disabled.")
                    }
                } catch (ex: PackageManager.NameNotFoundException) {
                    Log.v(TAG, "MX Player package `${pkg.packageName}` does not exist.")
                }
            }
            return null
        }

        @JvmStatic
        fun run(
            activity: Activity,
            url: String?,
            title: String?,
            subtitle: String?,
            headers: HashMap<String, String>?
        ): Boolean {
            val packageInfo = getPackageInfo() ?: return false

            try {
                val intent = Intent(Intent.ACTION_VIEW)
                intent.setPackage(packageInfo.packageName)
                intent.setClassName(packageInfo.packageName, packageInfo.activityName)
                var targetUrl = url
                if (headers != null && headers.size > 0) {
                    targetUrl = targetUrl + "|"
                    var idx = 0
                    for (hk in headers.keys) {
                        targetUrl += hk + "=" + URLEncoder.encode(headers[hk]!!, "UTF-8")
                        if (idx < headers.keys.size - 1) {
                            targetUrl += "&"
                        }
                        idx++
                    }
                }
                intent.setData(Uri.parse(targetUrl))
                intent.putExtra("title", title)

                if (subtitle != null && subtitle.isNotEmpty()) {
                    val parcels = arrayOfNulls<Parcelable>(1)
                    parcels[0] = Uri.parse(subtitle)
                    intent.putExtra("subs", parcels)
                    intent.putExtra("subs.enable", parcels)
                }
                activity.startActivity(intent)
                return true
            } catch (ex: Exception) {
                Log.e(TAG, "Can't run MX Player(Pro)", ex)
                return false
            }
        }
    }
}
