package com.github.tvbox.osc.ui.component

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.Keep
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.github.tvbox.osc.ui.theme.MediaColors as BlinkColors
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography
import org.json.JSONObject

/** 网页直播频道（webview:// / video:// 协议） */
data class WebLiveChannel(
    val name: String,
    val url: String
)

/** 是否为网页直播地址 */
fun isWebLiveUrl(url: String?): Boolean {
    val text = url?.trim() ?: return false
    return text.startsWith("webview://", ignoreCase = true) ||
        text.startsWith("video://", ignoreCase = true)
}

/** 去掉 webview:// 或 video:// 前缀，得到真实网页地址 */
fun webLiveRealUrl(raw: String): String {
    val text = raw.trim()
    return when {
        text.startsWith("webview://", ignoreCase = true) -> text.substring(10).trim()
        text.startsWith("video://", ignoreCase = true) -> text.substring(8).trim()
        else -> text
    }
}

/** 网页直播画面：WebView + 加载遮罩 / 失败重试，嵌入直播播放器区使用 */
@Composable
fun WebLiveStage(
    controller: WebViewLiveController,
    modifier: Modifier = Modifier,
    onTap: ((Float) -> Unit)? = null,
    onLongPress: (() -> Unit)? = null
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    controller.onTap = onTap
    controller.onLongPress = onLongPress
    // 重新进入网页直播（复用已加载的 WebView）时恢复播放
    LaunchedEffect(controller) { controller.resume() }
    Box(modifier = modifier.background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx -> controller.obtainWebView(ctx) },
            update = { view ->
                view.isFocusable = false
                view.isFocusableInTouchMode = false
            }
        )

        if (controller.showCover) {
            // 加载/切台时用不透明黑幕完全遮住底层播放器画面与控件
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(
                        color = theme.accent,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = controller.statusText,
                        color = BlinkColors.TextPrimary,
                        style = typography.caption
                    )
                }
            }
        }

        controller.errorText?.let { message ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "播放失败",
                        color = BlinkColors.TextPrimary,
                        style = typography.body.copy(fontWeight = FontWeight.Bold)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = message,
                        color = BlinkColors.TextSecondary,
                        style = typography.caption
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "重试",
                        color = theme.accent,
                        style = typography.sub.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(theme.accent.copy(alpha = 0.16f))
                            .clickable { controller.retry() }
                            .padding(horizontal = 22.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

/**
 * 网页直播状态机：
 *
 * 页内换台（默认） -> 3 秒未被页面接受 -> 整页 loadUrl
 * 页内已接受 -> 10 秒没画面 -> 整页 loadUrl
 * 整页加载 -> 20 秒没画面 / 主框架错误 -> reload 一次
 * 重试 -> 12 秒没画面 -> 错误面板
 *
 * JS 侧会在 changeTV 成功时回 onSwitchAccepted，找不到频道时回 onSwitchFailed，
 * 视频真正出画面时回 onReady(token)。所有回调都带 token，旧回调直接丢弃。
 */
@SuppressLint("SetJavaScriptEnabled")
class WebViewLiveController(
    private val context: Context,
    val channels: List<WebLiveChannel>,
    initialIndex: Int
) {
    private enum class Mode {
        IDLE,
        IN_PAGE_WAIT_ACCEPT,
        IN_PAGE_WAIT_READY,
        FULL_LOAD,
        RETRY,
        ERROR
    }

    private val main = Handler(Looper.getMainLooper())

    private var webView: WebView? = null
    private var seq = 0
    private var pageInjected = false
    private var mode = Mode.IDLE
    private var timeout: Runnable? = null
    private var retried = false
    private var pageReady = false
    private var appPaused = false
    private var lastStallReload = 0L
    private var playbackPaused = false

    private var pendingIndex: Int? = null
    private var pendingUrl: String? = null
    private var pendingName: String? = null

    private var touchDownX = 0f
    private var touchDownY = 0f
    private var touchDownTime = 0L
    private var longPressTriggered = false
    private var longPressRunnable: Runnable? = null

    /** 画面单击（参数为点击位置占画面宽度的比例 0~1） */
    var onTap: ((Float) -> Unit)? = null
    /** 画面长按（用于打开设置面板） */
    var onLongPress: (() -> Unit)? = null

    var currentIndex by mutableStateOf(
        initialIndex.coerceIn(0, channels.lastIndex.coerceAtLeast(0))
    )
        private set
    var showCover by mutableStateOf(true)
        private set
    var statusText by mutableStateOf("正在打开网页…")
        private set
    var errorText by mutableStateOf<String?>(null)
        private set

    fun isAttached(): Boolean = webView != null

    val hasError: Boolean
        get() = errorText != null

    /** 复用已创建的 WebView（切换回网页频道时免重新加载页面） */
    fun obtainWebView(ctx: Context): WebView {
        val existing = webView
        if (existing != null) {
            (existing.parent as? android.view.ViewGroup)?.removeView(existing)
            return existing
        }
        return createWebView(ctx)
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun createWebView(ctx: Context): WebView {
        val view = WebView(ctx)
        webView = view
        view.setBackgroundColor(AndroidColor.BLACK)
        view.isFocusable = false
        view.isFocusableInTouchMode = false

        with(view.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            loadsImagesAutomatically = true
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            cacheMode = WebSettings.LOAD_DEFAULT
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            setSaveFormData(false)
            userAgentString = desktopUserAgent(ctx)
        }

        CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)
        view.addJavascriptInterface(Bridge(), "TvboxWebLive")
        view.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                pageReady = false
                pageInjected = false
                if (mode == Mode.FULL_LOAD || mode == Mode.RETRY) showCover = true
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                injectScripts()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (view == null) return
                injectScripts()
                pageReady = true
                if (mode != Mode.FULL_LOAD && mode != Mode.RETRY) return

                val token = seq
                view.evaluateJavascript(
                    "window.__bbNativePaused=${if (appPaused) 1 else 0};" +
                        "window.__bbSeq=$token;",
                    null
                )

                if (pendingUrl == null) return
                view.postDelayed({
                    if (token != seq) return@postDelayed
                    // 整页加载完成后，URL 里已经带正确的 pid，直接等视频出画。
                    // 页内换台只在已经播放、且同页时才尝试，失败会回退到这里。
                    view.evaluateJavascript(
                        "window.__tvboxBoot && window.__tvboxBoot(" +
                            "$token, ${quote(pendingName ?: channels.getOrNull(currentIndex)?.name.orEmpty())})",
                        null
                    )
                }, 120)
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                errorResponse: WebResourceError?
            ) {
                if (request?.isForMainFrame != true) return
                handleLoadError(errorResponse?.description?.toString().orEmpty())
            }

            override fun onReceivedHttpError(
                view: WebView?,
                request: WebResourceRequest?,
                errorResponse: WebResourceResponse?
            ) {
                if (request?.isForMainFrame != true) return
                if ((errorResponse?.statusCode ?: 0) >= 400) {
                    handleLoadError("HTTP ${errorResponse?.statusCode}")
                }
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val uri = request?.url ?: return true
                return !isNavigable(uri)
            }

            @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return true
                return !isNavigable(uri)
            }
        }
        view.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (newProgress >= 15) injectScripts()
            }
        }

        // 拦截触摸：网页画面内单击唤出/隐藏控制条，长按打开设置，避免误触网页元素
        val slop = android.view.ViewConfiguration.get(ctx).scaledTouchSlop
        view.setOnTouchListener { touchedView, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchDownX = event.x
                    touchDownY = event.y
                    touchDownTime = SystemClock.uptimeMillis()
                    longPressTriggered = false
                    cancelLongPress()
                    onLongPress?.let { action ->
                        val runnable = Runnable {
                            longPressTriggered = true
                            action()
                        }
                        longPressRunnable = runnable
                        main.postDelayed(runnable, LONG_PRESS_MS)
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (kotlin.math.abs(event.x - touchDownX) > slop ||
                        kotlin.math.abs(event.y - touchDownY) > slop
                    ) {
                        cancelLongPress()
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    cancelLongPress()
                    if (!longPressTriggered &&
                        SystemClock.uptimeMillis() - touchDownTime < TAP_MAX_MS
                    ) {
                        val fraction = if (touchedView.width > 0) {
                            event.x / touchedView.width
                        } else 0.5f
                        onTap?.invoke(fraction)
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    cancelLongPress()
                    true
                }
                else -> true
            }
        }

        startInitial()
        return view
    }

    fun switchTo(index: Int) {
        if (channels.isEmpty()) return
        val targetIndex = index.coerceIn(0, channels.lastIndex)
        if (targetIndex == currentIndex && mode == Mode.IDLE) {
            return
        }

        val target = channels[targetIndex]
        val targetUrl = webLiveRealUrl(target.url)
        val token = ++seq

        pendingIndex = targetIndex
        pendingName = target.name
        pendingUrl = targetUrl
        cancelTimeout()
        errorText = null
        showCover = true
        statusText = "正在切换到 ${target.name}…"
        pauseOldVideo()

        if (mode == Mode.IDLE && pageReady && canInPage(targetUrl)) {
            mode = Mode.IN_PAGE_WAIT_ACCEPT
            injectScripts()
            webView?.evaluateJavascript("window.__bbSeq=$token;", null)
            webView?.evaluateJavascript(
                "window.__tvboxInPageGo && window.__tvboxInPageGo(" +
                    "${quote(targetUrl)}, ${quote(target.name)}, $token)",
                null
            )
            schedule(IN_PAGE_ACCEPT_MS, token) {
                if (token == seq && mode == Mode.IN_PAGE_WAIT_ACCEPT) {
                    loadFull(targetUrl, token, "in-page not accepted")
                }
            }
        } else {
            loadFull(targetUrl, token, "not same page")
        }
    }

    fun selectIndex(index: Int) {
        if (channels.isEmpty()) return
        val target = index.coerceIn(0, channels.lastIndex)
        if (target == currentIndex) return
        switchTo(target)
    }

    fun retry() {
        if (channels.isEmpty()) return
        val index = pendingIndex ?: currentIndex
        val url = pendingUrl ?: webLiveRealUrl(channels[index].url)
        val token = ++seq
        pendingIndex = index
        pendingUrl = url
        pendingName = pendingName ?: channels[index].name
        errorText = null
        loadFull(url, token, "manual retry")
    }

    fun pause() {
        appPaused = true
        webView?.onPause()
        webView?.evaluateJavascript(
            "window.__bbNativePaused=1; window.__tvboxPause && window.__tvboxPause()",
            null
        )
    }

    fun resume() {
        appPaused = false
        webView?.onResume()
        if (playbackPaused) {
            setPlaybackPaused(true)
            return
        }
        webView?.evaluateJavascript(
            "window.__bbNativePaused=0; window.__bbMediaPaused=0; " +
                "window.__tvboxPlay && window.__tvboxPlay()",
            null
        )
    }

    private fun cancelLongPress() {
        longPressRunnable?.let { main.removeCallbacks(it) }
        longPressRunnable = null
    }

    fun destroy() {
        cancelTimeout()
        cancelLongPress()
        webView?.let {
            it.removeJavascriptInterface("TvboxWebLive")
            it.stopLoading()
            it.loadUrl("about:blank")
            it.destroy()
        }
        webView = null
    }

    private fun startInitial() {
        if (channels.isEmpty()) return
        val index = currentIndex.coerceIn(0, channels.lastIndex)
        currentIndex = index
        pendingIndex = index
        pendingName = channels[index].name
        pendingUrl = webLiveRealUrl(channels[index].url)
        seq += 1
        loadFull(pendingUrl!!, seq, "initial")
    }

    private fun loadFull(url: String, token: Int, reason: String) {
        if (token != seq) return
        mode = Mode.FULL_LOAD
        retried = false
        pageReady = false
        cancelTimeout()
        errorText = null
        showCover = true
        statusText = if (reason == "initial") {
            "正在打开网页…"
        } else {
            "正在打开 ${pendingName ?: "网页直播"}…"
        }
        webView?.stopLoading()
        webView?.loadUrl(url)
        schedule(FULL_LOAD_MS, token) {
            if (token == seq && mode == Mode.FULL_LOAD) retryOnce(token)
        }
    }

    private fun retryOnce(token: Int) {
        if (token != seq || mode != Mode.FULL_LOAD) return
        if (retried) {
            fail(token)
            return
        }
        retried = true
        mode = Mode.RETRY
        showCover = true
        statusText = "正在重试…"

        val url = pendingUrl ?: webLiveRealUrl(channels[currentIndex].url)
        webView?.stopLoading()
        webView?.loadUrl(url)
        schedule(RETRY_MS, token) {
            if (token == seq && mode == Mode.RETRY) fail(token)
        }
    }

    private fun handleLoadError(message: String) {
        when (mode) {
            Mode.FULL_LOAD -> retryOnce(seq)
            Mode.RETRY -> fail(seq)
            Mode.IN_PAGE_WAIT_ACCEPT, Mode.IN_PAGE_WAIT_READY -> {
                val token = seq
                loadFull(pendingUrl ?: webLiveRealUrl(channels[currentIndex].url), token, message)
            }
            else -> Unit
        }
    }

    private fun handleReady(token: Int) {
        if (token != seq) return
        if ((mode == Mode.FULL_LOAD || mode == Mode.RETRY) && !pageReady) return
        cancelTimeout()
        mode = Mode.IDLE
        pageReady = true
        showCover = false
        errorText = null
        statusText = ""
        currentIndex = pendingIndex ?: currentIndex
    }

    private fun handleAccepted(token: Int) {
        if (token != seq || mode != Mode.IN_PAGE_WAIT_ACCEPT) return
        mode = Mode.IN_PAGE_WAIT_READY
        schedule(IN_PAGE_READY_MS, token) {
            if (token == seq && mode == Mode.IN_PAGE_WAIT_READY) {
                loadFull(
                    pendingUrl ?: webLiveRealUrl(channels[currentIndex].url),
                    token,
                    "in-page accepted but not ready"
                )
            }
        }
    }

    private fun handleFailed(token: Int) {
        if (token != seq) return
        if (mode != Mode.IN_PAGE_WAIT_ACCEPT && mode != Mode.IN_PAGE_WAIT_READY) return
        loadFull(
            pendingUrl ?: webLiveRealUrl(channels[currentIndex].url),
            token,
            "in-page failed"
        )
    }

    private fun handleStall() {
        if (mode != Mode.IDLE) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastStallReload < STALL_COOLDOWN_MS) return
        lastStallReload = now

        val index = currentIndex
        val url = webLiveRealUrl(channels[index].url)
        val token = ++seq
        pendingIndex = index
        pendingName = channels[index].name
        pendingUrl = url
        loadFull(url, token, "stall")
    }

    private fun fail(token: Int) {
        if (token != seq) return
        cancelTimeout()
        mode = Mode.ERROR
        pageReady = false
        showCover = false
        errorText = "网页加载失败，请检查网络或换台"
    }

    private fun schedule(delayMs: Long, token: Int, action: () -> Unit) {
        cancelTimeout()
        timeout = Runnable {
            if (token == seq) action()
        }.also { main.postDelayed(it, delayMs) }
    }

    private fun cancelTimeout() {
        timeout?.let { main.removeCallbacks(it) }
        timeout = null
    }

    private fun injectScripts() {
        // 同一页面只注入一次适配脚本，避免进度回调里反复解析大脚本拖慢加载
        if (pageInjected) {
            if (playbackPaused) {
                webView?.evaluateJavascript(
                    "window.__tvboxPause && window.__tvboxPause()",
                    null
                )
            }
            return
        }
        val url = webView?.url ?: pendingUrl ?: channels.getOrNull(currentIndex)?.url
        val script = scriptFor(url)
        if (script.isBlank()) return
        pageInjected = true
        webView?.evaluateJavascript(script, null)
        if (playbackPaused) {
            webView?.evaluateJavascript(
                "window.__tvboxPause && window.__tvboxPause()",
                null
            )
        }
    }

    private fun scriptFor(url: String?): String {
        val pageUrl = webView?.url ?: pendingUrl ?: url
            ?: channels.getOrNull(currentIndex)?.url
        val host = pageUrl?.let {
            runCatching { Uri.parse(webLiveRealUrl(it)).host }.getOrNull()
        }
        val asset = when {
            isYangshipinHost(host) -> "js/ysp_live.js"
            isJstvHost(host) -> "js/jstv_live.js"
            isMgtvHost(host) -> "js/mgtv_live.js"
            else -> "js/web_live.js"
        }
        return scriptCache.getOrPut(asset) {
            runCatching {
                context.assets.open(asset).bufferedReader().use { it.readText() }
            }.getOrDefault("")
        }
    }

    fun setPlaybackPaused(paused: Boolean) {
        playbackPaused = paused
        if (paused) {
            webView?.evaluateJavascript(
                "window.__tvboxPause && window.__tvboxPause()",
                null
            )
        } else {
            webView?.evaluateJavascript(
                "window.__tvboxPlay && window.__tvboxPlay()",
                null
            )
        }
    }

    private fun pauseOldVideo() {
        webView?.evaluateJavascript("window.__tvboxPause && window.__tvboxPause()", null)
    }

    private fun canInPage(targetUrl: String): Boolean {
        val current = webView?.url ?: return false
        val currentUri = runCatching { Uri.parse(current) }.getOrNull() ?: return false
        val targetUri = runCatching { Uri.parse(targetUrl) }.getOrNull() ?: return false
        if (!isAllowedHost(currentUri.host) || !isAllowedHost(targetUri.host)) return false
        return sameSiteHost(currentUri.host) == sameSiteHost(targetUri.host) &&
            currentUri.path == targetUri.path
    }

    private fun isNavigable(uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "http" && scheme != "https") return false
        return isAllowedHost(uri.host)
    }

    private fun isAllowedHost(host: String?): Boolean {
        val h = host?.lowercase() ?: return false
        return h == "yangshipin.cn" || h.endsWith(".yangshipin.cn") ||
            h == "cctv.com" || h.endsWith(".cctv.com") ||
            h == "cctv.cn" || h.endsWith(".cctv.cn") ||
            h == "mgtv.com" || h.endsWith(".mgtv.com") ||
            h == "hitv.com" || h.endsWith(".hitv.com") ||
            h == "nmtv.cn" || h.endsWith(".nmtv.cn") ||
            h == "ngcz.tv" || h.endsWith(".ngcz.tv") ||
            h == "hebtv.com" || h.endsWith(".hebtv.com") ||
            h == "jstv.com" || h.endsWith(".jstv.com")
    }

    private fun isJstvHost(host: String?): Boolean {
        val h = host?.lowercase() ?: return false
        return h == "jstv.com" || h.endsWith(".jstv.com")
    }

    private fun isMgtvHost(host: String?): Boolean {
        val h = host?.lowercase() ?: return false
        return h == "mgtv.com" || h.endsWith(".mgtv.com") ||
            h == "hitv.com" || h.endsWith(".hitv.com")
    }

    private fun isYangshipinHost(host: String?): Boolean {
        val h = host?.lowercase() ?: return false
        return h == "yangshipin.cn" || h.endsWith(".yangshipin.cn")
    }

    private fun sameSiteHost(host: String?): String =
        host?.lowercase()?.removePrefix("www.")?.removePrefix("m.") ?: ""

    private fun desktopUserAgent(ctx: Context): String {
        val raw = runCatching { WebSettings.getDefaultUserAgent(ctx) }.getOrDefault("")
        val version = Regex("Chrome/(\\d+)").find(raw)?.groupValues?.getOrNull(1) ?: "120"
        return "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/$version.0.0.0 Safari/537.36"
    }

    private fun quote(value: String): String = JSONObject.quote(value)

    @Keep
    private inner class Bridge {
        @JavascriptInterface
        fun onReady(token: Int) {
            main.post { handleReady(token) }
        }

        @JavascriptInterface
        fun onSwitchAccepted(token: Int) {
            main.post { handleAccepted(token) }
        }

        @JavascriptInterface
        fun onSwitchFailed(token: Int) {
            main.post { handleFailed(token) }
        }

        @JavascriptInterface
        fun onStall() {
            main.post { handleStall() }
        }
    }

    private companion object {
        // 脚本内容全局缓存，避免每次重建控制器都重新读 assets
        val scriptCache = mutableMapOf<String, String>()
        const val IN_PAGE_ACCEPT_MS = 3_000L
        const val IN_PAGE_READY_MS = 10_000L
        const val FULL_LOAD_MS = 20_000L
        const val RETRY_MS = 12_000L
        const val STALL_COOLDOWN_MS = 30_000L
        const val LONG_PRESS_MS = 800L
        const val TAP_MAX_MS = 500L
    }
}
