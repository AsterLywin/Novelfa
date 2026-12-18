package com.novelfa.reader.data

import com.novelfa.reader.domain.Book
import com.novelfa.reader.domain.isCompleted
import com.novelfa.reader.domain.isInProgress
import com.novelfa.reader.domain.progressPercent
import com.novelfa.reader.library.FormatFilter
import com.novelfa.reader.library.bookMatchesFormat
import com.novelfa.reader.parser.BookFormat
import com.novelfa.reader.parser.BundleEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Bundle identity, manifest codec, per-file/aggregate
 * progress and the library-facing bundle rules (progress
 * helpers, format filter). Pure JVM.
 */
class BundleStoreTest {

    private fun entry(
        name: String = "vol1.epub",
        crc: Long = 111L,
        size: Long = 1000L
    ) = BundleEntry(
        entryName = name,
        format = BookFormat.EPUB,
        displayName = name.substringAfterLast('/'),
        sizeBytes = size,
        crc = crc
    )

    @Test
    fun innerKey_stableForSameEntry_changesWithContent() {
        assertEquals(bundleInnerKey(entry()), bundleInnerKey(entry()))
        // Same path, changed content: a new identity, so the
        // old file's position is never inherited.
        assertNotEquals(
            bundleInnerKey(entry()),
            bundleInnerKey(entry(crc = 222L))
        )
        assertNotEquals(
            bundleInnerKey(entry()),
            bundleInnerKey(entry(size = 2000L))
        )
        assertNotEquals(
            bundleInnerKey(entry()),
            bundleInnerKey(entry(name = "vol2.epub"))
        )
    }

    @Test
    fun childId_roundTrips_ordinaryIdsDoNotParse() {
        val bundleId = "123e4567-e89b-12d3-a456-426614174000"
        val childId = bundleChildId(bundleId, entry())
        val parsed = parseBundleChildId(childId)
        assertEquals(bundleId, parsed?.first)
        assertEquals(bundleInnerKey(entry()), parsed?.second)
        assertNull(parseBundleChildId(bundleId))
        assertNull(parseBundleChildId("bnd_short"))
        assertNull(parseBundleChildId(""))
    }

    @Test
    fun codec_roundTripsWeirdNamesAndProgress() {
        val children = listOf(
            BundleChildState(
                entry = entry(name = "جلد ۱|بخش.epub"),
                totalChapters = 12,
                lastChapterIndex = 5,
                lastAnchor = "3:42",
                lastOpenedDate = "2026-12-18T10:00:00Z",
                fontFamily = "Vazirmatn",
                fontSize = 20,
                lineHeight = 1.8,
                sideMargin = 24,
                paragraphSpacing = 0.5
            ),
            BundleChildState(entry = entry(name = "a/b c.pdf", crc = 7L, size = 5L))
        )
        assertEquals(children, parseBundleChildren(serializeBundleChildren(children)))
    }

    @Test
    fun codec_malformedLinesDropped() {
        assertTrue(parseBundleChildren(null).isEmpty())
        assertTrue(parseBundleChildren("").isEmpty())
        assertTrue(parseBundleChildren("v2\nwhatever").isEmpty())
        val good = serializeBundleChildren(listOf(BundleChildState(entry())))
        val withJunk = good + "\nnot|a|valid|line\n||||"
        assertEquals(1, parseBundleChildren(withJunk).size)
    }

    @Test
    fun childPercent_unopenedZero_completedHundred() {
        val unread = BundleChildState(entry(), totalChapters = 10)
        assertEquals(0, unread.percent)
        assertFalse(unread.isCompleted)
        val half = unread.copy(
            lastChapterIndex = 4,
            lastOpenedDate = "2026-12-18T10:00:00Z"
        )
        assertEquals(50, half.percent)
        val done = unread.copy(
            lastChapterIndex = 9,
            lastOpenedDate = "2026-12-18T10:00:00Z"
        )
        assertEquals(100, done.percent)
        assertTrue(done.isCompleted)
    }

    @Test
    fun aggregate_isMeanOfInnerPercents() {
        val opened = "2026-12-18T10:00:00Z"
        val children = listOf(
            BundleChildState(
                entry("a.epub"), totalChapters = 10,
                lastChapterIndex = 9, lastOpenedDate = opened
            ),
            BundleChildState(
                entry("b.epub"), totalChapters = 10,
                lastChapterIndex = 4, lastOpenedDate = opened
            ),
            BundleChildState(entry("c.epub"), totalChapters = 10)
        )
        assertEquals(50, bundleAggregatePercent(children))
        assertEquals(0, bundleAggregatePercent(emptyList()))
    }

    private fun bundleBook(progress: Int, opened: String?) = Book(
        id = "bundle1",
        title = "Pack",
        filePath = "/books/pack.zip",
        totalChapters = 3,
        lastChapterIndex = 1,
        dateAdded = "2026-12-18T09:00:00Z",
        lastOpenedDate = opened,
        originalFileName = "pack.zip",
        bundleCount = 3,
        bundleProgress = progress
    )

    @Test
    fun domainProgress_bundleUsesAggregate() {
        val opened = "2026-12-18T10:00:00Z"
        assertEquals(40.0, progressPercent(bundleBook(40, opened)), 0.001)
        assertTrue(isInProgress(bundleBook(40, opened)))
        assertFalse(isCompleted(bundleBook(40, opened)))
        assertTrue(isCompleted(bundleBook(100, opened)))
        assertEquals(0.0, progressPercent(bundleBook(40, null)), 0.001)
        assertFalse(isCompleted(bundleBook(100, null)))
    }

    @Test
    fun formatFilter_bundleIsNotComic() {
        val bundle = bundleBook(0, null)
        assertTrue(bookMatchesFormat(bundle, FormatFilter.ALL))
        assertTrue(bookMatchesFormat(bundle, FormatFilter.BUNDLE))
        assertFalse(bookMatchesFormat(bundle, FormatFilter.COMIC))
        val comic = bundle.copy(bundleCount = 0, bundleProgress = 0)
        assertTrue(bookMatchesFormat(comic, FormatFilter.COMIC))
        assertFalse(bookMatchesFormat(comic, FormatFilter.BUNDLE))
    }
}
