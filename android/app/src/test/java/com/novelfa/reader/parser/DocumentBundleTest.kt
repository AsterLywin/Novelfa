package com.novelfa.reader.parser

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Document-bundle detection/listing/extraction: the mixed
 * image+document decision, one nested level, zip-slip and
 * duplicate rejection, caps, and CRC-verified on-demand
 * extraction. Pure JVM — real ZIP bytes, no Android.
 */
class DocumentBundleTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun zipBytes(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            for ((name, bytes) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun zipFile(name: String, entries: Map<String, ByteArray>): File {
        val f = tempFolder.newFile(name)
        f.writeBytes(zipBytes(entries))
        return f
    }

    @Test
    fun twoDocuments_makeBundle_executablesAndJunkExcluded() {
        val zip = zipFile(
            "bundle.zip",
            mapOf(
                "ch10.txt" to "ten".toByteArray(),
                "ch2.epub" to "PK-epub".toByteArray(),
                "evil.exe" to byteArrayOf(1, 2, 3),
                "run.sh" to "rm".toByteArray(),
                "page.html" to "<html/>".toByteArray(),
                "__MACOSX/junk.txt" to "junk".toByteArray(),
                ".hidden.pdf" to "%PDF".toByteArray(),
                "cover.jpg" to byteArrayOf(9)
            )
        )
        val listing = DocumentBundle.list(zip, tempFolder.newFolder())
        assertTrue(listing.isBundle)
        // Natural order, documents only: no exe/sh/html/junk.
        assertEquals(
            listOf("ch2.epub", "ch10.txt"),
            listing.entries.map { it.entryName }
        )
        assertEquals(BookFormat.EPUB, listing.entries[0].format)
        assertEquals(1, listing.imageCount)
        assertTrue(listing.entries.all { it.readable && it.sizeBytes > 0 })
    }

    @Test
    fun singleDocument_isNotBundle() {
        val zip = zipFile(
            "single.zip",
            mapOf(
                "book.pdf" to "%PDF-1.4".toByteArray(),
                "cover.jpg" to byteArrayOf(1)
            )
        )
        val listing = DocumentBundle.list(zip, tempFolder.newFolder())
        assertFalse(listing.isBundle)
        assertEquals(1, listing.entries.size)
    }

    @Test
    fun imagesOnlyWithNestedDocuments_staysComic() {
        val inner = zipBytes(mapOf("credits.txt" to "hi".toByteArray()))
        val zip = zipFile(
            "comic.zip",
            mapOf(
                "001.jpg" to byteArrayOf(1),
                "002.jpg" to byteArrayOf(2),
                "ch01.zip" to inner
            )
        )
        val listing = DocumentBundle.list(zip, tempFolder.newFolder())
        assertFalse(listing.isBundle)
        assertTrue(listing.entries.isEmpty())
        assertEquals(2, listing.imageCount)
    }

    @Test
    fun nestedZip_oneLevel_documentsJoinBundle() {
        val inner = zipBytes(
            mapOf(
                "vol1.epub" to "PK".toByteArray(),
                "vol2.pdf" to "%PDF".toByteArray()
            )
        )
        val zip = zipFile(
            "pack.zip",
            mapOf(
                "intro.txt" to "intro".toByteArray(),
                "volumes.zip" to inner
            )
        )
        val listing = DocumentBundle.list(zip, tempFolder.newFolder())
        assertTrue(listing.isBundle)
        assertEquals(
            listOf("intro.txt", "volumes.zip/vol1.epub", "volumes.zip/vol2.pdf"),
            listing.entries.map { it.entryName }
        )
        assertEquals("vol1.epub", listing.entries[1].displayName)
    }

    @Test
    fun nestedZip_twoLevels_deepDocumentsNotListed() {
        val deep = zipBytes(mapOf("deep.epub" to "PK".toByteArray()))
        val inner = zipBytes(
            mapOf(
                "shallow.txt" to "s".toByteArray(),
                "deep.zip" to deep
            )
        )
        val zip = zipFile(
            "pack2.zip",
            mapOf(
                "a.txt" to "a".toByteArray(),
                "inner.zip" to inner
            )
        )
        val listing = DocumentBundle.list(zip, tempFolder.newFolder())
        assertEquals(
            listOf("a.txt", "inner.zip/shallow.txt"),
            listing.entries.map { it.entryName }
        )
    }

    @Test
    fun zipSlipAndDuplicateEntries_rejected() {
        val zip = zipFile(
            "evil.zip",
            mapOf(
                "../evil.epub" to "PK".toByteArray(),
                "dir/../../evil2.txt" to "x".toByteArray(),
                "/abs.pdf" to "%PDF".toByteArray(),
                "good.epub" to "PK".toByteArray(),
                "good2.txt" to "g".toByteArray()
            )
        )
        val listing = DocumentBundle.list(zip, tempFolder.newFolder())
        assertEquals(
            listOf("good2.txt", "good.epub"),
            listing.entries.map { it.entryName }
        )
        assertEquals(3, listing.rejectedCount)
        assertFalse(DocumentBundle.isSafeEntryName("..\\evil.epub"))
        assertFalse(DocumentBundle.isSafeEntryName("C:\\evil.epub"))
        assertTrue(DocumentBundle.isSafeEntryName("vol 1/chapter 2.epub"))
    }

    @Test
    fun emptyDocument_listedUnreadable() {
        val zip = zipFile(
            "empty.zip",
            mapOf(
                "empty.txt" to ByteArray(0),
                "real.txt" to "text".toByteArray()
            )
        )
        val listing = DocumentBundle.list(zip, tempFolder.newFolder())
        assertTrue(listing.isBundle)
        val empty = listing.entries.first { it.entryName == "empty.txt" }
        assertFalse(empty.readable)
    }

    @Test
    fun documentCap_truncatesListing() {
        val entries = (1..501).associate { "doc$it.txt" to "x".toByteArray() }
        val zip = zipFile("many.zip", entries)
        val listing = DocumentBundle.list(zip, tempFolder.newFolder())
        assertEquals(DocumentBundle.MAX_BUNDLE_DOCUMENTS, listing.entries.size)
        assertTrue(listing.truncated)
    }

    @Test
    fun extract_roundTripsAndReuses() {
        val content = "hello bundle".toByteArray()
        val zip = zipFile(
            "b.zip",
            mapOf(
                "a.txt" to content,
                "b.txt" to "other".toByteArray()
            )
        )
        val cache = tempFolder.newFolder()
        val listing = DocumentBundle.list(zip, cache)
        val entry = listing.entries.first { it.entryName == "a.txt" }
        val dest = File(tempFolder.newFolder(), "child.txt")
        val out = DocumentBundle.extract(zip, entry, dest, cache)
        assertEquals("hello bundle", out.readText())
        // Second extract reuses the intact copy.
        val again = DocumentBundle.extract(zip, entry, dest, cache)
        assertEquals(dest.absolutePath, again.absolutePath)
        assertEquals("hello bundle", again.readText())
    }

    @Test
    fun extract_nestedVirtualPath() {
        val inner = zipBytes(mapOf("vol.epub" to "PKDATA".toByteArray()))
        val zip = zipFile(
            "pack3.zip",
            mapOf(
                "a.txt" to "a".toByteArray(),
                "inner.zip" to inner
            )
        )
        val cache = tempFolder.newFolder()
        val listing = DocumentBundle.list(zip, cache)
        val entry = listing.entries.first { it.entryName == "inner.zip/vol.epub" }
        val dest = File(tempFolder.newFolder(), "vol.epub")
        assertEquals(
            "PKDATA",
            DocumentBundle.extract(zip, entry, dest, cache).readText()
        )
    }

    @Test
    fun extract_crcMismatch_throwsAndLeavesNoFile() {
        val zip = zipFile(
            "c.zip",
            mapOf(
                "a.txt" to "data".toByteArray(),
                "b.txt" to "more".toByteArray()
            )
        )
        val cache = tempFolder.newFolder()
        val entry = DocumentBundle.list(zip, cache).entries
            .first { it.entryName == "a.txt" }
            .copy(crc = 12345L)
        val dest = File(tempFolder.newFolder(), "a.txt")
        try {
            DocumentBundle.extract(zip, entry, dest, cache)
            fail("CRC mismatch must throw")
        } catch (expected: IOException) {
            // expected
        }
        assertFalse(dest.exists())
    }

    @Test
    fun extract_unreadableEntry_throws() {
        val zip = zipFile(
            "u.zip",
            mapOf(
                "empty.txt" to ByteArray(0),
                "real.txt" to "text".toByteArray()
            )
        )
        val cache = tempFolder.newFolder()
        val entry = DocumentBundle.list(zip, cache).entries
            .first { it.entryName == "empty.txt" }
        try {
            DocumentBundle.extract(
                zip, entry, File(tempFolder.newFolder(), "e.txt"), cache
            )
            fail("unreadable entry must throw")
        } catch (expected: IOException) {
            // expected
        }
    }

    @Test
    fun nestedChapterPack_imagesOutnumberDocuments_staysComic() {
        val ch1 = zipBytes(
            mapOf(
                "001.jpg" to byteArrayOf(1), "002.jpg" to byteArrayOf(2),
                "003.jpg" to byteArrayOf(3), "credits.txt" to "hi".toByteArray()
            )
        )
        val ch2 = zipBytes(
            mapOf(
                "001.jpg" to byteArrayOf(1), "002.jpg" to byteArrayOf(2),
                "credits.txt" to "hi".toByteArray()
            )
        )
        val zip = zipFile(
            "manhwa.zip",
            mapOf("ch01.zip" to ch1, "ch02.zip" to ch2)
        )
        val listing = DocumentBundle.list(zip, tempFolder.newFolder())
        assertFalse(listing.isBundle)
        assertTrue(listing.entries.isEmpty())
    }

    @Test
    fun nestedVolumePack_documentsWithCovers_isBundle() {
        val inner = zipBytes(
            mapOf(
                "vol1.epub" to "PK".toByteArray(),
                "vol2.epub" to "PK".toByteArray(),
                "cover.jpg" to byteArrayOf(1)
            )
        )
        val zip = zipFile("volumes.zip", mapOf("inner.zip" to inner))
        val listing = DocumentBundle.list(zip, tempFolder.newFolder())
        assertTrue(listing.isBundle)
        assertEquals(2, listing.entries.size)
    }
}
