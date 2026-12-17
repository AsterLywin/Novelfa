package com.novelfa.reader.theme

import com.novelfa.reader.domain.CharacterThemes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Emblem parse + pre-warm (2026-12-17 first-expand lag): the Shadow
 * Slave category's 7 emblems are 177 KB / ~48k tokens; they must be
 * parsed into the cache off the main thread when the picker opens,
 * not on first expand mid-animation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EmblemParserTest {

    @Test
    fun parse_moveLineCubicClose_bounds() {
        val path = parseEmblemPath("F1 M10,20 L90,20 C90,60 60,90 10,90 Z")
        assertNotNull(path)
        val b = path!!.getBounds()
        assertEquals(10f, b.left, 0.01f)
        assertEquals(20f, b.top, 0.01f)
        assertEquals(90f, b.right, 0.01f)
        assertTrue(b.bottom > 60f)
    }

    @Test
    fun parse_negativeAndCompactNumbers() {
        // Kai-style data: negative coords, no space after command.
        val path = parseEmblemPath("F0 M4,9 C-2,23 5,43 20,51 L53.5,45.25 Z")
        assertNotNull(path)
        assertFalse(path!!.isEmpty)
    }

    @Test
    fun parse_malformed_returnsNullNotCrash() {
        assertNull(parseEmblemPath(""))
        assertNull(parseEmblemPath("M10"))
        assertNull(parseEmblemPath("M10,20 C1,2 3"))
    }

    @Test
    fun prewarm_cachesEveryThemeEmblem() {
        val themes = CharacterThemes.All.filter { it.emblemData.isNotBlank() }
        assertTrue(themes.isNotEmpty())
        val t0 = System.nanoTime()
        prewarmEmblems(themes)
        val ms = (System.nanoTime() - t0) / 1_000_000
        println("prewarm ${themes.size} emblems: ${ms}ms")
        for (theme in themes) {
            assertTrue("not cached: ${theme.id}", isEmblemCached(theme.id))
            assertNotNull("empty emblem: ${theme.id}", theme.emblemPath)
        }
        // Second run is a no-op over warm cache (idempotent).
        prewarmEmblems(themes)
    }
}
