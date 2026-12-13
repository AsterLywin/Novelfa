package com.novelfa.reader.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuoteCardTest {

    @Test
    fun isRtlText_persian_true() {
        assertTrue(isRtlText("بعضی زخم‌ها هرگز خوب نمی‌شوند"))
        assertTrue(isRtlText("«باید بروم.»"))
        assertTrue(isRtlText("123 سلام"))
    }

    @Test
    fun isRtlText_english_false() {
        assertFalse(isRtlText("Some wounds never heal"))
        assertFalse(isRtlText("123"))
        assertFalse(isRtlText(""))
    }

    @Test
    fun formatSpeakerLine_markers() {
        assertEquals("— مادارا", formatSpeakerLine("—", "مادارا"))
        assertEquals("✦ مادارا ✦", formatSpeakerLine("✦", " مادارا "))
        assertEquals("• مادارا •", formatSpeakerLine("•", "مادارا"))
        assertEquals("«مادارا»", formatSpeakerLine("«»", "مادارا"))
        assertEquals("مادارا", formatSpeakerLine("", "مادارا"))
        assertEquals("", formatSpeakerLine("—", "  "))
    }

    @Test
    fun footerLayout_byFilledLines() {
        // One filled line centres in the zone (no empty slot);
        // two keep the hierarchy positions; none drops the
        // ornament to the zone centre.
        assertEquals(emptyList<Float>(), quoteFooterLineOffsets(0))
        assertEquals(listOf(83f), quoteFooterLineOffsets(1))
        assertEquals(listOf(44f, 122f), quoteFooterLineOffsets(2))
        assertEquals(70f, quoteOrnamentOffsetY(0))
        assertEquals(0f, quoteOrnamentOffsetY(1))
        assertEquals(0f, quoteOrnamentOffsetY(2))
    }

    @Test
    fun styles_allFour() {
        assertEquals(4, QuoteCardStyle.entries.size)
    }
}
