package com.novelfa.reader.reader

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Tap-zone layouts, incl. the "none" (disabled) layout restored
 * for PDF settings 2026-12-17: with zones off, no tap anywhere
 * turns a page — every tap is a menu tap.
 */
class TapZoneTest {

    @Test
    fun noneLayout_neverNavigates() {
        for (fx in listOf(0f, 0.1f, 0.5f, 0.9f, 1f)) {
            for (fy in listOf(0f, 0.5f, 1f)) {
                for (paged in listOf(true, false)) {
                    for (rtl in listOf(true, false)) {
                        assertEquals(
                            0,
                            comicTapAction("none", fx, fy, paged, rtl, false)
                        )
                        assertEquals(
                            0,
                            comicTapAction("none", fx, fy, paged, rtl, true)
                        )
                    }
                }
            }
        }
    }

    @Test
    fun defaultLayout_edgesNavigate_centreMenus() {
        assertEquals(-1, comicTapAction("default", 0.1f, 0.5f, true, false, false))
        assertEquals(1, comicTapAction("default", 0.9f, 0.5f, true, false, false))
        assertEquals(0, comicTapAction("default", 0.5f, 0.5f, true, false, false))
        // Invert swaps the sides.
        assertEquals(1, comicTapAction("default", 0.1f, 0.5f, true, false, true))
    }
}
