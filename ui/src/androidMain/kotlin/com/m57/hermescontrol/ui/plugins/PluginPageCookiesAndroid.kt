package com.m57.hermescontrol.ui.plugins

import android.webkit.CookieManager as AndroidCookieManager

actual fun clearPluginPageCookies() {
    val manager =
        try {
            AndroidCookieManager.getInstance()
        } catch (_: RuntimeException) {
            // Local JVM unit tests use stub android.webkit classes; there is no WebView cookie store.
            return
        }
    manager.removeAllCookies(null)
    manager.flush()
}
