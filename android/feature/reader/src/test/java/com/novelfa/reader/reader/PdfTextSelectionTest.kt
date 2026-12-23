package com.novelfa.reader.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure selection math of PDF text interaction: word anchoring,
 * drag extension, handle edges and rect-to-fraction mapping.
 * No native library — these never touch JNI.
 */
class PdfTextSelectionTest {

    @Test
    fun wordRange_expandsToWord() {
        val text = "hello brave world"
        assertEquals(6 to 11, pdfWordRange(text, 8))
        assertEquals(0 to 5, pdfWordRange(text, 0))
        assertEquals(12 to 17, pdfWordRange(text, 16))
    }

    @Test
    fun wordRange_persianWord() {
        val text = "سلام دنیا امروز"
        val (start, end) = pdfWordRange(text, 6)
        assertEquals("دنیا", text.substring(start, end))
    }

    @Test
    fun wordRange_onSpaceSelectsSingleChar() {
        assertEquals(5 to 6, pdfWordRange("hello world", 5))
        assertEquals(0 to 0, pdfWordRange("", 0))
    }

    @Test
    fun selectionFromAnchor_growsBothWaysKeepingWord() {
        // Anchor word 6..11; drag right to char 14, left to 2.
        assertEquals(
            PdfSelection(3, 6, 15),
            pdfSelectionFromAnchor(3, 6, 11, 14, 17)
        )
        assertEquals(
            PdfSelection(3, 2, 11),
            pdfSelectionFromAnchor(3, 6, 11, 2, 17)
        )
        // Drag inside the word keeps the whole word.
        assertEquals(
            PdfSelection(3, 6, 11),
            pdfSelectionFromAnchor(3, 6, 11, 8, 17)
        )
    }

    @Test
    fun selectionWithEdge_movesOnlyThatEdge() {
        val sel = PdfSelection(0, 6, 11)
        assertEquals(
            PdfSelection(0, 2, 11),
            pdfSelectionWithEdge(sel, PdfSelectionEdge.START, 2, 17)
        )
        assertEquals(
            PdfSelection(0, 6, 15),
            pdfSelectionWithEdge(sel, PdfSelectionEdge.END, 14, 17)
        )
        // Edges never cross: the range stays non-empty.
        assertEquals(
            PdfSelection(0, 10, 11),
            pdfSelectionWithEdge(sel, PdfSelectionEdge.START, 16, 17)
        )
        assertEquals(
            PdfSelection(0, 6, 7),
            pdfSelectionWithEdge(sel, PdfSelectionEdge.END, 0, 17)
        )
    }

    @Test
    fun selectionText_clamps() {
        assertEquals(
            "brave",
            pdfSelectionText("hello brave world", PdfSelection(0, 6, 11))
        )
        assertEquals(
            "world",
            pdfSelectionText("hello brave world", PdfSelection(0, 12, 99))
        )
    }

    @Test
    fun rectToFractions_flipsYAndScales() {
        // Word near the PDFium top (y 742..772 of 842) lands
        // near the fraction top; x 100..200 of 595.
        val r = pdfRectToFractions(
            PdfiumText.MappedRect(100f, 772f, 200f, 742f),
            595f, 842f
        )
        assertEquals(100f / 595f, r.left, 0.001f)
        assertEquals(200f / 595f, r.right, 0.001f)
        assertEquals(70f / 842f, r.top, 0.001f)
        assertEquals(100f / 842f, r.bottom, 0.001f)
    }

    @Test
    fun charProbeOffsets_nearestFirstAndCoverLineGap() {
        // Long-press between words/lines must still find the
        // nearest word: probes start at the finger and reach
        // at least a line gap (12pt) in every direction.
        assertEquals(0f to 0f, PDF_CHAR_PROBE_OFFSETS.first())
        assertTrue(PDF_CHAR_PROBE_OFFSETS.any { it.second >= 12f })
        assertTrue(PDF_CHAR_PROBE_OFFSETS.any { it.second <= -12f })
        assertTrue(PDF_CHAR_PROBE_OFFSETS.any { it.first >= 12f })
        assertTrue(PDF_CHAR_PROBE_OFFSETS.any { it.first <= -12f })
    }

    @Test
    fun rectToFractions_degenerateIsEmpty() {
        val r = pdfRectToFractions(
            PdfiumText.MappedRect(0f, 0f, 0f, 0f), 0f, 0f
        )
        assertEquals(0f, r.left, 0.001f)
        assertEquals(0f, r.bottom, 0.001f)
    }
}
