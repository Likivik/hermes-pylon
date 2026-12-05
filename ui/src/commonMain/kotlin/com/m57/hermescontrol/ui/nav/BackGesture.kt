package com.m57.hermescontrol.ui.nav

/**
 * Install the platform back-gesture hook. [handler] returns true when it consumed the gesture.
 *
 * The returned function removes the hook; call it from `DisposableEffect`'s `onDispose`. Android and
 * desktop return an empty implementation: `NavDisplay` already handles their system back, and calling
 * [handler] there would pop twice.
 */
internal expect fun installBackGesture(handler: () -> Boolean): () -> Unit
