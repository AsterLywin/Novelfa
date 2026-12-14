package com.novelfa.reader

import com.novelfa.reader.data.TextBookmark
import com.novelfa.reader.data.TextQuote
import com.novelfa.reader.data.parseTextBookmarks
import com.novelfa.reader.data.serializeTextBookmarks
import com.novelfa.reader.domain.PerfProfile
import com.novelfa.reader.domain.localizedDigits
import com.novelfa.reader.domain.particlesAllowed
import com.novelfa.reader.domain.perfProfileOf
import com.novelfa.reader.library.FormatFilter
import com.novelfa.reader.library.bookMatchesFormat
import com.novelfa.reader.domain.Book
import com.novelfa.reader.reader.formatQuotesMarkdown
import com.novelfa.reader.reader.formatQuotesPlain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Upstream 1.3.6 ports: digits, format filter, quotes export, sentence bookmark. */
class Upstream136PortTest {

    @Test
    fun digits_persianUiOnly() {
        assertEquals("صفحه ۱۲ از ۳۴۰", "صفحه 12 از 340".localizedDigits(true))
        assertEquals("page 12 of 340", "page 12 of 340".localizedDigits(false))
        assertEquals("EPUB3", "EPUB3".localizedDigits(true).replace("۳", "3"))
    }

    @Test
    fun formatFilter_byOriginalExtension() {
        fun book(name: String) = Book(
            id = name, title = name, filePath = "/x/$name",
            totalChapters = 1, dateAdded = "", originalFileName = name
        )
        assertTrue(bookMatchesFormat(book("a.epub"), FormatFilter.EPUB))
        assertTrue(bookMatchesFormat(book("a.CBZ"), FormatFilter.COMIC))
        assertTrue(bookMatchesFormat(book("a.md"), FormatFilter.MARKDOWN))
        assertFalse(bookMatchesFormat(book("a.pdf"), FormatFilter.EPUB))
        assertTrue(bookMatchesFormat(book("a.pdf"), FormatFilter.ALL))
    }

    @Test
    fun quotesExport_markdownAndPlain() {
        val quotes = listOf(TextQuote(0, 0, 5, "hello\nworld", 1L))
        val md = formatQuotesMarkdown("Book", quotes) { "Chapter 1" }
        assertTrue(md.startsWith("# Book"))
        assertTrue(md.contains("> hello\n> world"))
        assertTrue(md.contains("— Chapter 1"))
        val plain = formatQuotesPlain("Book", quotes) { null }
        assertTrue(plain.contains("«hello\nworld»"))
    }

    @Test
    fun perfProfile_particlesGate() {
        assertFalse(particlesAllowed(PerfProfile.TURBO, lowRamDevice = false))
        assertTrue(particlesAllowed(PerfProfile.RICH, lowRamDevice = true))
        assertFalse(particlesAllowed(PerfProfile.AUTO, lowRamDevice = true))
        assertTrue(particlesAllowed(PerfProfile.AUTO, lowRamDevice = false))
        assertEquals(PerfProfile.AUTO, perfProfileOf("junk"))
    }

    @Test
    fun bookmarkAnchor_codecRoundTripAndLegacy() {
        val withAnchor = listOf(TextBookmark(2, 0.5f, "12:34"))
        assertEquals(withAnchor, parseTextBookmarks(serializeTextBookmarks(withAnchor)))
        val legacy = parseTextBookmarks("2|0.5000")
        assertEquals(1, legacy.size)
        assertEquals(null, legacy[0].anchor)
    }
}
