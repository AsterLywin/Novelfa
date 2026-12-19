package com.novelfa.reader.reader

/** Shared reader-chrome auto-hide delay (Aster, 2026-12-16):
 *  every reader's top/bottom bars fade out after 5s without
 *  interaction; a tap anywhere brings them back. */
const val CHROME_AUTO_HIDE_MS = 5_000L
const val CHROME_FADE_MS = 300

fun shouldAutoHideChrome(
    chromeVisible: Boolean,
    overlayOpen: Boolean,
    elapsedMs: Long
): Boolean = chromeVisible && !overlayOpen && elapsedMs >= CHROME_AUTO_HIDE_MS
