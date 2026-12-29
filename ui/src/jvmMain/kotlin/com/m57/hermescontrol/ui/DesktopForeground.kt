package com.m57.hermescontrol.ui

/**
 * Desktop foreground mapping for the shared WS background-idle machinery.
 *
 * Only a focused, non-minimized window counts as foreground: a minimized or
 * unfocused window lets [com.m57.hermescontrol.data.ws.HermesWsClient] enter
 * its existing idle-grace path instead of holding the socket open forever.
 * Pure and platform-free so the JVM test drives every combination.
 */
fun foregroundFor(
    isFocused: Boolean,
    isMinimized: Boolean,
): Boolean = isFocused && !isMinimized
