package com.novelfa.reader.library

import org.junit.Assert.assertEquals
import org.junit.Test

/** 1:1 avatar crop window math (portrait, landscape, clamping). */
class AvatarCropTest {

    @Test
    fun portrait_windowSlidesVertically() {
        // 1123x1401 (the reported pick): window is 1123 square,
        // 278px of vertical travel.
        assertEquals(Triple(0, 0, 1123), avatarCropWindow(1123, 1401, 0f))
        assertEquals(Triple(0, 139, 1123), avatarCropWindow(1123, 1401, 0.5f))
        assertEquals(Triple(0, 278, 1123), avatarCropWindow(1123, 1401, 1f))
    }

    @Test
    fun landscape_windowSlidesHorizontally() {
        assertEquals(Triple(0, 0, 600), avatarCropWindow(1000, 600, 0f))
        assertEquals(Triple(200, 0, 600), avatarCropWindow(1000, 600, 0.5f))
        assertEquals(Triple(400, 0, 600), avatarCropWindow(1000, 600, 1f))
    }

    @Test
    fun fraction_isClamped() {
        assertEquals(Triple(0, 0, 600), avatarCropWindow(1000, 600, -1f))
        assertEquals(Triple(400, 0, 600), avatarCropWindow(1000, 600, 2f))
    }

    @Test
    fun square_windowIsWholeImage() {
        assertEquals(Triple(0, 0, 800), avatarCropWindow(800, 800, 0.5f))
    }
}
