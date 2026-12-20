package com.novelfa.reader.reader

import com.novelfa.reader.theme.Themes
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * ReaderViewModel.themeForBook resolution (moved out of
 * :core:ui ThemesTest in the test-modularization step:
 * the subject lives in :feature:reader, Themes in :core:ui).
 */
class ReaderThemeResolveTest {

    @Test
    fun themeResolve_lockedCharacterPage_fallsBackToDark() {
        // rz.* key with no character theme active falls back to dark.
        val resolved = ReaderViewModel.themeForBook("rz.echidna.night", null, false)
        assertEquals(Themes.DARK, resolved)
    }

    @Test
    fun themeResolve_unlockedCharacterPage_resolves() {
        val resolved = ReaderViewModel.themeForBook("rz.subaru.night", "subaru", false)
        assertEquals("rz.subaru.night", resolved.key)
        assertEquals("#17231D", resolved.bg)
    }

    @Test
    fun themeResolve_staticKey_resolves() {
        assertEquals("#FFFFFF", ReaderViewModel.themeForBook("white", null, false).bg)
    }

    @Test
    fun themeResolve_unknownKey_fallsBackToDark() {
        assertEquals(Themes.DARK, ReaderViewModel.themeForBook("nope", null, false))
    }
}
