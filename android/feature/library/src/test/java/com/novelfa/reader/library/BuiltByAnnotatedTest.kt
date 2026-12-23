package com.novelfa.reader.library

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class BuiltByAnnotatedTest {
    @Test fun onlyAsterColoredFa() {
        val a = builtByAnnotated("ساخته شده توسط Aster", Color.Green)
        assertEquals("ساخته شده توسط Aster", a.text)
        assertEquals(1, a.spanStyles.size)
        val span = a.spanStyles.single()
        assertEquals(Color.Green, span.item.color)
        assertEquals("Aster", a.text.substring(span.start, span.end))
    }
    @Test fun onlyAsterColoredEn() {
        val a = builtByAnnotated("Built by Aster", Color.Red)
        assertEquals(1, a.spanStyles.size)
        assertEquals("Aster", a.text.substring(a.spanStyles.single().start, a.spanStyles.single().end))
    }
}
