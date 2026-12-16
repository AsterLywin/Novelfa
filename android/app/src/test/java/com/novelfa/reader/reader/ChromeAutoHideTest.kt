package com.novelfa.reader.reader

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChromeAutoHideTest {
    @Test fun hidesAfterFiveSeconds() {
        assertFalse(shouldAutoHideChrome(true, false, 4_999))
        assertTrue(shouldAutoHideChrome(true, false, 5_000))
    }
    @Test fun neverHidesWhileOverlayOpenOrAlreadyHidden() {
        assertFalse(shouldAutoHideChrome(true, true, 60_000))
        assertFalse(shouldAutoHideChrome(false, false, 60_000))
    }
}
