package com.m57.hermescontrol.ui

import com.m57.hermescontrol.data.local.AuthManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Publishes one read-only fact for the browser spec: the chat font scale the theme will use.
 *
 * Why not a setter: the slider writes through `SettingsViewModel → authStore → AuthManager`.
 * A `window.__pylon.setChatFontScale()` would be a second write path the UI never takes, and
 * the spec would then prove the hook instead of the app. The spec seeds the store and reads
 * this value after a reload.
 *
 * Installed before the Compose viewport and outside the session gate, so it answers on the
 * sign-in wall too: the value comes from the same `AuthManager` the theme root collects, not
 * from a composition that is not running yet.
 */
@JsFun(
    "(scale) => { window.__pylon = window.__pylon || {}; window.__pylon.chatFontScale = scale; }",
)
private external fun publishChatFontScale(scale: Float)

private val bridgeScope = CoroutineScope(Dispatchers.Default)

fun installTestBridge() {
    // The stored value arrives asynchronously (the browser cannot block on the first read), so
    // publishing once at startup would report the default forever. Follow the flow instead: the
    // spec waits for the value rather than guessing how long boot takes.
    bridgeScope.launch {
        AuthManager.chatFontScaleFlow.collect { scale -> publishChatFontScale(scale) }
    }
}
