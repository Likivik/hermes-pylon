package com.m57.hermescontrol.ui.nav

/** What a back gesture means, decided by the app's own stack and nothing else. */
enum class BackIntent {
    /** Pop one screen inside the app. */
    POP,

    /** Root: consume nothing further; the browser leaves on the next gesture. */
    LEAVE,
}

/**
 * [stackSize] is `NavigationController.backStack?.size`.
 *
 * A stack of one is the root. It is not where `goBack`'s fallback branch runs: that branch exists for
 * the Android system back, which must never drop the user onto a blank screen. On the web the root is
 * a real place to leave from, so this stops before it.
 */
fun backIntent(stackSize: Int): BackIntent = if (stackSize > 1) BackIntent.POP else BackIntent.LEAVE
