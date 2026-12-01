package com.blinkbox.tv.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.blinkbox.tv.ui.theme.BlinkMuted
import com.blinkbox.tv.ui.theme.BlinkText
import java.io.ByteArrayInputStream

/**
 * 网页沙箱：用于无法走标准 Web API 的站点。
 * 只负责浏览网页、拦截广告域、嗅探常见视频地址，并交给应用内播放器。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebSandboxScreen(
    initialUrl: String,
    onBack: () -> Unit,
    onPlay: (url: String, title: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember { mutableStateOf(initialUrl) }
    var pageTitle by remember { mutableStateOf("网页沙箱") }
    var error by remember { mutableStateOf<String?>(null) }
    val media = remember { mutableStateListOf<String>() }

    DisposableEffect(Unit) {
        onDispose {
            webView?.stopLoading()
            webView?.destroy()
        }
    }

    Column(modifier.fillMaxSize().background(Color(0xFF0B0806))) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GhostButton(text = "返回") { onBack() }
            GhostButton(text = "后退") { webView?.takeIf { it.canGoBack() }?.goBack() }
            GhostButton(text = "刷新") { webView?.reload() }
            Text(
                text = pageTitle,
                color = BlinkText,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = currentUrl,
            color = BlinkMuted,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        )
        if (media.isNotEmpty()) {
            Text(
                text = "嗅探到 ${media.size} 个视频地址",
                color = Color(0xFFFFC857),
                fontSize = 11.sp,
                modifier = Modifier.padding(start = 20.dp, top = 8.dp),
            )
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                media.take(4).forEachIndexed { index, url ->
                    GhostButton(text = "播放 ${index + 1}") { onPlay(url, pageTitle) }
                }
            }
        }
        if (error != null) {
            Text(
                text = error.orEmpty(),
                color = Color(0xFFFF8A80),
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }
        AndroidView(
            modifier = Modifier.fillMaxWidth().weight(1f),
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.databaseEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    settings.loadsImagesAutomatically = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.setSupportMultipleWindows(false)
                    settings.javaScriptCanOpenWindowsAutomatically = false
                    settings.userAgentString = settings.userAgentString +
                        " BlinkBox/1.0"
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            currentUrl = url.orEmpty()
                            error = null
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            currentUrl = url ?: currentUrl
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            errorResponse: android.webkit.WebResourceError?,
                        ) {
                            if (request?.isForMainFrame == true) {
                                error = "网页加载失败：${errorResponse?.description ?: "网络错误"}"
                            }
                        }

                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): WebResourceResponse? {
                            val url = request?.url?.toString().orEmpty()
                            if (isMediaUrl(url)) {
                                view?.post {
                                    if (url !in media && media.size < 12) media.add(url)
                                }
                            }
                            if (request?.isForMainFrame == false && !isMediaUrl(url) &&
                                (isAdUrl(url) || com.blinkbox.tv.data.AdBlocker.isAd(url))
                            ) {
                                return emptyResponse()
                            }
                            return null
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onReceivedTitle(view: WebView?, title: String?) {
                            pageTitle = title?.takeIf { it.isNotBlank() } ?: "网页沙箱"
                        }
                    }
                    loadUrl(initialUrl)
                }
            },
            update = { view ->
                webView = view
            },
        )
    }
}

private fun isMediaUrl(url: String): Boolean {
    if (url.isBlank()) return false
    val lower = url.lowercase()
    return lower.contains(".m3u8") ||
        lower.contains(".mp4") ||
        lower.contains(".flv") ||
        lower.contains(".mkv") ||
        lower.contains(".mpd")
}

private fun isAdUrl(url: String): Boolean {
    val lower = url.lowercase()
    return lower.contains("doubleclick.net") ||
        lower.contains("googlesyndication.com") ||
        lower.contains("adservice.google.com")
}

private fun emptyResponse(): WebResourceResponse =
    WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
