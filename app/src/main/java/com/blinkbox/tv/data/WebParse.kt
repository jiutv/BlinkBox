package com.blinkbox.tv.data

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout

import com.blinkbox.tv.model.PlaybackKind
import com.blinkbox.tv.model.PlaybackSource

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

import java.io.ByteArrayInputStream
import java.lang.ref.WeakReference

import kotlin.coroutines.resume

/**
 * 解析接口返回的地址还需要经过网页时抛出，交给 [WebParse] 用 WebView 嗅探真实播放地址。
 */
class WebParseRequired(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val userAgent: String? = null,
) : Exception("需要 WebView 解析")

/**
 * JAR 通过 `SpiderApi.webParse()` 返回的 `proxy://go=SuperParse&...` 地址。
 * 主进程在播放解析阶段识别它，交给 [WebParse] 的 iframe 聚合页处理。
 */
class SuperParseRequired(
    val videoUrl: String,
    val flag: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val userAgent: String? = null,
) : Exception("需要 SuperParse 网页解析")

/**
 * 与 AVBox SuperParse + SysWebClient 对齐的 WebView 嗅探解析。
 *
 * - 单个 Web 解析接口：直接加载 `解析接口 + 视频地址`
 * - 多个 Web 解析接口：生成内嵌多个 iframe 的聚合页（SuperParse 行为）
 * - 拦截 `shouldInterceptRequest`，按 VideoParseRuler 判断并回传第一个视频地址
 * - 页面加载完成后注入配置里的点击脚本
 */
object WebParse {

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"

    private const val DEFAULT_TIMEOUT_MS = 20_000L

    @Volatile
    private var activityRef: WeakReference<Activity>? = null

    fun attach(activity: Activity) {
        activityRef = WeakReference(activity)
    }

    fun detach(activity: Activity) {
        if (activityRef?.get() === activity) activityRef = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun resolve(
        videoUrl: String,
        pages: List<String>,
        headers: Map<String, String> = emptyMap(),
        userAgent: String? = null,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    ): Result<PlaybackSource> = withContext(Dispatchers.Main) {
        val activity = activityRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
            ?: return@withContext Result.failure(IllegalStateException("需要在前台页面进行 WebView 解析"))
        val targets = pages.map { it.trim() }.filter { it.isNotEmpty() }
        if (targets.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("没有可用的 Web 解析接口"))
        }
        val requestHeaders = UserAgents.resolveHeaders(headers)
        suspendCancellableCoroutine { continuation ->
            val handler = Handler(Looper.getMainLooper())
            val container = FrameLayout(activity).apply {
                alpha = 0f
                isFocusable = false
                isFocusableInTouchMode = false
            }
            val webView = WebView(activity)
            container.addView(webView, ViewGroup.LayoutParams(1, 1))
            (activity.window?.decorView as? ViewGroup)?.addView(
                container,
                ViewGroup.LayoutParams(1, 1),
            )

            var settled = false

            fun dispose() {
                runCatching { webView.stopLoading() }
                runCatching { webView.loadUrl("about:blank") }
                runCatching { container.removeAllViews() }
                runCatching { (container.parent as? ViewGroup)?.removeView(container) }
                runCatching { webView.destroy() }
                handler.removeCallbacksAndMessages(null)
            }

            fun finish(result: Result<PlaybackSource>) {
                if (settled) return
                settled = true
                dispose()
                if (continuation.isActive) continuation.resume(result)
            }

            handler.postDelayed(
                { finish(Result.failure(IllegalStateException("Web 解析超时"))) },
                timeoutMs,
            )
            continuation.invokeOnCancellation {
                activity.runOnUiThread {
                    finish(Result.failure(CancellationException("Web 解析已取消")))
                }
            }

            webView.setBackgroundColor(Color.TRANSPARENT)
            webView.isFocusable = false
            webView.isFocusableInTouchMode = false
            val settings = webView.settings
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.allowContentAccess = true
            settings.allowFileAccess = true
            settings.allowUniversalAccessFromFileURLs = true
            settings.allowFileAccessFromFileURLs = true
            settings.javaScriptCanOpenWindowsAutomatically = true
            settings.setSupportMultipleWindows(false)
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.setSupportZoom(false)
            settings.mediaPlaybackRequiresUserGesture = false
            settings.blockNetworkImage = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.defaultTextEncodingName = "utf-8"
            settings.userAgentString = UserAgents.resolve(userAgent) ?: DESKTOP_UA
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

            webView.webChromeClient = object : WebChromeClient() {
                override fun onJsAlert(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    result: android.webkit.JsResult?,
                ): Boolean = true

                override fun onJsConfirm(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    result: android.webkit.JsResult?,
                ): Boolean = true

                override fun onJsPrompt(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    defaultValue: String?,
                    result: android.webkit.JsPromptResult?,
                ): Boolean = true
            }

            webView.webViewClient = object : WebViewClient() {

                override fun onReceivedSslError(
                    view: WebView?,
                    handler: android.webkit.SslErrorHandler?,
                    error: android.net.http.SslError?,
                ) {
                    handler?.proceed()
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    val script = VideoParseRuler.hostScript(url ?: videoUrl)
                    if (script.isNotEmpty()) {
                        runCatching { view?.evaluateJavascript(script, null) }
                    }
                }

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): WebResourceResponse? {
                    val url = request?.url?.toString() ?: return null
                    if (url.endsWith("/favicon.ico")) return null
                    // 主文档始终放行：ads 规则再宽也不能把解析页本身拦掉
                    if (request != null && !request.isForMainFrame && AdBlocker.isAd(url)) {
                        return emptyResponse()
                    }
                    if (VideoParseRuler.isFilter(videoUrl, url)) return null
                    if (!VideoParseRuler.checkIsVideoForParse(videoUrl, url)) return null
                    val found = LinkedHashMap<String, String>(requestHeaders)
                    request.requestHeaders?.forEach { (key, value) ->
                        when {
                            key.equals("user-agent", true) -> found["User-Agent"] = value
                            key.equals("referer", true) -> found["Referer"] = value
                            key.equals("origin", true) -> found["Origin"] = value
                        }
                    }
                    val cookie = runCatching { CookieManager.getInstance().getCookie(url) }
                        .getOrNull()
                    if (!cookie.isNullOrBlank()) found["Cookie"] = cookie
                    handler.post {
                        finish(
                            Result.success(
                                PlaybackSource(url, found, PlaybackKind.Parsed),
                            ),
                        )
                    }
                    return emptyResponse()
                }
            }

            if (targets.size == 1) {
                runCatching { webView.loadUrl(targets.first(), requestHeaders) }
                    .onFailure { finish(Result.failure(it)) }
            } else {
                runCatching {
                    webView.loadDataWithBaseURL(
                        videoUrl,
                        buildSuperParseHtml(targets),
                        "text/html",
                        "UTF-8",
                        videoUrl,
                    )
                }.onFailure { finish(Result.failure(it)) }
            }
        }
    }

    private fun buildSuperParseHtml(pages: List<String>): String {
        val iframes = pages.joinToString(separator = "") { page ->
            val safe = page.replace("\"", "%22")
            "<iframe sandbox='allow-scripts allow-same-origin allow-forms' " +
                "frameborder='0' allowfullscreen='true' webkitallowfullscreen='true' " +
                "mozallowfullscreen='true' src=\"$safe\"></iframe>"
        }
        return "<!doctype html><html><head><meta charset='utf-8'></head><body>$iframes</body></html>"
    }

    private fun emptyResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
}
