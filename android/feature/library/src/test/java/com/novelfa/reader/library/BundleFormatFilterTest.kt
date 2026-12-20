package com.novelfa.reader.library

import com.novelfa.reader.domain.Book
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Library format filter vs document bundles (moved out of
 * :core:data BundleStoreTest in the test-modularization step:
 * bookMatchesFormat/FormatFilter live in :feature:library).
 */
class BundleFormatFilterTest {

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
