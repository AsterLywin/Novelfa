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
    fun styles_allFour() {
        assertEquals(4, QuoteCardStyle.entries.size)
    }
}
