package com.m57.hermescontrol.ui.plugins

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.viewinterop.AndroidView
import com.m57.hermescontrol.BuildFlags
import com.m57.hermescontrol.data.remote.CookieHolder
import com.m57.hermescontrol.data.remote.CookieManager
import com.m57.hermescontrol.util.nowMillis
import io.ktor.http.Url
import android.webkit.CookieManager as AndroidCookieManager

actual val pluginPageHostAvailable: Boolean = true

@SuppressLint("SetJavaScriptEnabled")
@Composable
actual fun PluginPageHost(
    request: PluginPageRequest,
    onError: (PluginPageError) -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val currentOnError by rememberUpdatedState(onError)
    val currentUriHandler by rememberUpdatedState(uriHandler)
    val webView =
        remember(request.url, request.gatewayBaseUrl) {
            WebView(context).apply {
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    allowFileAccessFromFileURLs = false
                    allowUniversalAccessFromFileURLs = false
                    javaScriptCanOpenWindowsAutomatically = false
                    setSupportMultipleWindows(false)
                    builtInZoomControls = true
                    displayZoomControls = false
                }
                if (!BuildFlags.isDebug) {
                    WebView.setWebContentsDebuggingEnabled(false)
                }
                val androidCookies = AndroidCookieManager.getInstance()
                androidCookies.setAcceptCookie(true)
                androidCookies.setAcceptThirdPartyCookies(this, false)
                syncCookies(request.url)
                webViewClient =
                    object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView,
                            webRequest: WebResourceRequest,
                        ): Boolean {
                            val url = webRequest.url.toString()
                            if (PluginPageUrlPolicy.isAllowedNavigation(request.gatewayBaseUrl, url)) {
                                return false
                            }
                            if (PluginPageUrlPolicy.isExternalHttpUrl(url)) {
                                try {
                                    currentUriHandler.openUri(url)
                                } catch (_: IllegalArgumentException) {
                                    // No browser can handle this URI; keep the host on its current page.
                                }
                            }
                            return true
                        }

                        override fun onReceivedHttpError(
                            view: WebView,
                            webRequest: WebResourceRequest,
                            errorResponse: WebResourceResponse,
                        ) {
                            if (!webRequest.isForMainFrame) return
                            when (errorResponse.statusCode) {
                                404, 405 -> currentOnError(PluginPageError.NotFound)
                                401, 403 -> currentOnError(PluginPageError.Unauthorized)
                            }
                        }

                        override fun onReceivedError(
                            view: WebView,
                            webRequest: WebResourceRequest,
                            error: WebResourceError,
                        ) {
                            if (webRequest.isForMainFrame) {
                                currentOnError(PluginPageError.LoadFailed)
                            }
                        }
                    }
                webChromeClient =
                    object : WebChromeClient() {
                        override fun onConsoleMessage(message: android.webkit.ConsoleMessage): Boolean = true
                    }
                loadUrl(request.url)
            }
        }

    DisposableEffect(webView) {
        onDispose {
            webView.stopLoading()
            webView.destroy()
        }
    }

    AndroidView(
        factory = { webView },
        modifier = modifier.fillMaxSize(),
    )
}

private fun syncCookies(url: String) {
    if (!CookieManager.isInitialized()) return
    val target =
        try {
            Url(url)
        } catch (_: IllegalArgumentException) {
            return
        }
    val platform = AndroidCookieManager.getInstance()
    val now = nowMillis()
    CookieManager.cookieJar
        .loadForRequest(target)
        .filter { it.expiresAt > now }
        .forEach { cookie ->
            platform.setCookie(url, cookie.toSetCookieHeader(now))
        }
    platform.flush()
}

private fun CookieHolder.toSetCookieHeader(nowMillis: Long): String =
    buildString {
        append(name).append('=').append(value)
        if (!hostOnly && domain.isNotBlank()) {
            append("; Domain=").append(domain)
        }
        if (path.isNotBlank()) {
            append("; Path=").append(path)
        }
        if (secure) append("; Secure")
        if (httpOnly) append("; HttpOnly")
        sameSite?.takeIf { it.isNotBlank() }?.let { append("; SameSite=").append(it) }
        val maxAgeSeconds = (expiresAt - nowMillis) / 1000
        if (maxAgeSeconds > 0) append("; Max-Age=").append(maxAgeSeconds)
    }
