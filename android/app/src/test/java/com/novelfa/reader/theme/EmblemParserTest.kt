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
    fun parse_quadraticAndArc_bounds() {
        // Upstream 07f935c glyphs use Q (snake_coil) and A
        // (cat_paw, snail_shell); the older orb glyph is all arcs
        // and used to parse to an empty path.
        val orb = parseEmblemPath(
            "F0 M0.5,10 A9.5,9.5 0 1 1 19.5,10 " +
                "A9.5,9.5 0 1 1 0.5,10 Z"
        )
        assertNotNull(orb)
        assertFalse(orb!!.isEmpty)
        val b = orb.getBounds()
        assertEquals(0.5f, b.left, 0.05f)
        assertEquals(0.5f, b.top, 0.05f)
        assertEquals(19.5f, b.right, 0.05f)
        assertEquals(19.5f, b.bottom, 0.05f)
        val quad = parseEmblemPath("F0 M4,15 Q6,8 10,10 Q14,12 16,5 Z")
        assertNotNull(quad)
        assertFalse(quad!!.isEmpty)
    }

    @Test
    fun parse_fillRulePrefix_honored() {
        // WPF F0 = even-odd, F1 = non-zero. Ignoring F0 filled the
        // holes of upstream emblems (natsumi, meme, mayoi).
        val evenOdd = parseEmblemPath("F0 M10,10 L90,10 L90,90 L10,90 Z")
        assertEquals(
            androidx.compose.ui.graphics.PathFillType.EvenOdd,
            evenOdd!!.fillType
        )
        val nonZero = parseEmblemPath("F1 M10,10 L90,10 L90,90 L10,90 Z")
        assertEquals(
            androidx.compose.ui.graphics.PathFillType.NonZero,
            nonZero!!.fillType
        )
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
