package com.novelfa.reader.data

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Series-folder scan rules (2026-12-13): supported names
 * only, hidden junk skipped, natural reading order, and
 * the tree-grant ancestry test that keeps folder imports
 * in place (path boundary, never a bare prefix).
 */
@RunWith(RobolectricTestRunner::class)
class FolderScannerTest {

    @Test
    fun `supported book names only`() {
        assertTrue(FolderScanner.isSupportedBookName("ch1.cbz"))
        assertTrue(FolderScanner.isSupportedBookName("Vol 2.EPUB"))
        assertTrue(FolderScanner.isSupportedBookName("book.pdf"))
        assertFalse(FolderScanner.isSupportedBookName("cover.jpg"))
        assertFalse(FolderScanner.isSupportedBookName("notes"))
        assertFalse(FolderScanner.isSupportedBookName(".hidden.cbz"))
        assertFalse(FolderScanner.isSupportedBookName("._ch1.cbz"))
    }

    @Test
    fun `natural order by relative path`() {
        fun found(path: String) =
            FolderScanner.Found(Uri.parse("content://x/$path"), path)
        val sorted = FolderScanner.sorted(
            listOf(
                found("Series/ch10.cbz"),
                found("Series/ch2.cbz"),
                found("Series/ch1.cbz"),
                found("Other/ch1.cbz")
            )
        ).map { it.relativePath }
        assertEquals(
            listOf(
                "Other/ch1.cbz",
                "Series/ch1.cbz",
                "Series/ch2.cbz",
                "Series/ch10.cbz"
            ),
            sorted
        )
    }

    @Test
    fun `tree ancestry respects the path boundary`() {
        val tree = "primary:Manga/Series"
        assertTrue(isDocumentUnderTree("primary:Manga/Series/ch1.cbz", tree))
        assertTrue(isDocumentUnderTree("primary:Manga/Series/sub/ch1.cbz", tree))
        assertTrue(isDocumentUnderTree(tree, tree))
        // Sibling whose name merely starts with the tree name.
        assertFalse(isDocumentUnderTree("primary:Manga/Series2/ch1.cbz", tree))
        assertFalse(isDocumentUnderTree("primary:Manga/Other/ch1.cbz", tree))
        assertFalse(isDocumentUnderTree("primary:Manga", tree))
    }
}
