package com.github.tvbox.osc.player.thirdparty

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import com.github.tvbox.osc.base.App
import java.net.URLEncoder

open class Kodi {

    open class KodiPackageInfo internal constructor(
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
        val TAG = "ThirdParty.Kodi"

        private const val PACKAGE_NAME = "org.xbmc.kodi"
        private const val PLAYBACK_ACTIVITY = "org.xbmc.kodi.Splash"

        private val PACKAGES = arrayOf(
            KodiPackageInfo(PACKAGE_NAME, PLAYBACK_ACTIVITY)
        )

        /**
         * @return null if any Kodi packages not exist.
         */
        @JvmStatic
        fun getPackageInfo(): KodiPackageInfo? {
            for (pkg in PACKAGES) {
                try {
                    val info = App.getInstance().getPackageManager().getApplicationInfo(pkg.packageName, 0)
                    if (info.enabled) {
                        return pkg
                    } else {
                        Log.v(TAG, "Kodi package `${pkg.packageName}` is disabled.")
                    }
                } catch (ex: PackageManager.NameNotFoundException) {
                    Log.v(TAG, "Kodi package `${pkg.packageName}` does not exist.")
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
                intent.putExtra("name", title)

                if (subtitle != null && subtitle.isNotEmpty()) {
                    intent.putExtra("subs", subtitle)
                }
                activity.startActivity(intent)
                return true
            } catch (ex: Exception) {
                Log.e(TAG, "Can't run Kodi", ex)
                return false
            }
        }
    }
}
