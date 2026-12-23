package com.novelfa.reader.reader

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.unit.dp

/**
 * Top safe area for reader content (2026-12-23): edge-to-edge
 * content used to stick to the very top of the screen, under
 * the selfie-camera cutout / status bar, so the first lines
 * (EPUB/documents especially) were unreadable on notch phones.
 *
 * The automatic part is the larger of the status-bar height
 * (ignoring visibility: the bars auto-hide while reading, but
 * the camera hole does not move) and the display-cutout top
 * inset. [extraDp] is the user's own additional padding from
 * the text-reader slider (0 = automatic only).
 *
 * Insets are parameters (default: the real ones) so a
 * Robolectric test can inject fakes — its window reports 0.
 */
@OptIn(ExperimentalLayoutApi::class)
fun Modifier.topSafeAreaPadding(
    extraDp: Int,
    statusInsets: WindowInsets? = null,
    cutoutInsets: WindowInsets? = null
): Modifier = composed {
    val status = statusInsets ?: WindowInsets.statusBarsIgnoringVisibility
    val cutout = cutoutInsets ?: WindowInsets.displayCutout
    this
        .windowInsetsPadding(
            status.union(cutout).only(WindowInsetsSides.Top)
        )
        .padding(top = extraDp.coerceIn(0, 64).dp)
}
