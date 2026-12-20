package com.novelfa.reader.parser.engine

import com.novelfa.reader.parser.BookFormat
import com.novelfa.reader.parser.CbzBook
import com.novelfa.reader.parser.NestedArchive
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZMethod
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * CB7/7z + CBT/TAR comic engines against REAL archives written by
 * Commons Compress (the same library that reads them): solid LZMA2,
 * AES content password, nested containers both directions, zip-slip
 * names, no-image rejection, misnamed detection, cover + count.
 */
@RunWith(RobolectricTestRunner::class)
class ComicArchiveEnginesTest {

    private val png: ByteArray = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAgAAAAIAQMAAAD+wSzIAAAABlBMVEX///+/v7+jQ3Y5AAAADklEQVQI12P4AIX8EAgALgAD/aNpbtEAAAAASUVORK5CYII="
    )

    private fun tmpDir(): File = Files.createTempDirectory("comic-archive").toFile()

    private fun writeSevenZ(
        file: File,
        entries: List<Pair<String, ByteArray>>,
        password: CharArray? = null,
        solid: Boolean = true
    ): File {
        SevenZOutputFile(file, password).use { out ->
            if (solid) {
                out.setContentCompression(SevenZMethod.LZMA2)
            } else {
                out.setContentCompression(SevenZMethod.COPY)
            }
            for ((name, bytes) in entries) {
                val entry = SevenZArchiveEntry()
                entry.name = name
                entry.size = bytes.size.toLong()
                out.putArchiveEntry(entry)
                out.write(bytes)
                out.closeArchiveEntry()
            }
        }
        return file
    }

    private fun writeTar(
        file: File,
        entries: List<Pair<String, ByteArray>>
    ): File {
        TarArchiveOutputStream(file.outputStream().buffered()).use { out ->
            out.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
            for ((name, bytes) in entries) {
                val entry = TarArchiveEntry(name)
                entry.size = bytes.size.toLong()
                out.putArchiveEntry(entry)
                out.write(bytes)
                out.closeArchiveEntry()
            }
        }
        return file
    }

    private fun writeZip(
        file: File,
        entries: List<Pair<String, ByteArray>>
    ): File {
        ZipOutputStream(file.outputStream().buffered()).use { out ->
            for ((name, bytes) in entries) {
                out.putNextEntry(ZipEntry(name))
                out.write(bytes)
                out.closeEntry()
            }
        }
        return file
    }

    @Test
    fun sevenZ_solid_listsNaturalOrder_metadataCoverAndPages() {
        val dir = tmpDir()
        val file = writeSevenZ(
            File(dir, "book.cb7"),
            listOf(
                "ch1/10.jpg" to png,
                "ch1/2.jpg" to png,
                "ch1/1.jpg" to png,
                "notes.txt" to "hi".toByteArray()
            )
        )
        assertEquals("7Z", CbzBook.archiveKind(file))
        assertEquals(BookFormat.CB7, BookFormat.detect(file))
        val entries = SevenZEngine.listEntries(file)
        assertNotNull(entries)
        assertEquals(
            listOf("ch1/1.jpg", "ch1/2.jpg", "ch1/10.jpg"),
            SevenZEngine.imageEntryNames(entries!!)
        )
        val meta = SevenZEngine.metadata(file, "book.cb7", File(dir, "scratch"))
        assertEquals(3, meta.chapterCount)
        assertNotNull(meta.coverFile)
        assertTrue(meta.coverFile!!.length() > 0)
        val page = SevenZEngine.readPageBytes(
            file, entries, "ch1/2.jpg", File(dir, "cache")
        )
        assertArrayEquals(png, page)
        assertFalse(SevenZEngine.needsPassword(file))
    }

    @Test
    fun sevenZ_passwordContent_wrongPasswordReadsNull_rightReads() {
        val dir = tmpDir()
        val file = writeSevenZ(
            File(dir, "locked.cb7"),
            listOf("001.jpg" to png, "002.jpg" to png),
            password = "secret".toCharArray()
        )
        // Content-encrypted: listing works without the password,
        // page reads do not — the viewer's probe shape.
        val entries = SevenZEngine.listEntries(file)
        assertNotNull(entries)
        assertNull(
            SevenZEngine.readPageBytes(file, entries!!, "001.jpg", File(dir, "c"))
        )
        assertNull(
            SevenZEngine.readPageBytes(
                file, entries, "001.jpg", File(dir, "c"), "wrong".toCharArray()
            )
        )
        assertArrayEquals(
            png,
            SevenZEngine.readPageBytes(
                file, entries, "001.jpg", File(dir, "c"), "secret".toCharArray()
            )
        )
    }

    @Test
    fun sevenZ_noImages_metadataThrows_andZipSlipNamesFiltered() {
        val dir = tmpDir()
        val noImages = writeSevenZ(
            File(dir, "empty.cb7"),
            listOf("readme.txt" to "x".toByteArray())
        )
        try {
            SevenZEngine.metadata(noImages, "empty.cb7", File(dir, "s"))
            fail("expected no-images failure")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("no readable images"))
        }
        val slip = writeSevenZ(
            File(dir, "slip.cb7"),
            listOf(
                "../evil.jpg" to png,
                "/abs.jpg" to png,
                "ok/001.jpg" to png
            )
        )
        val names = SevenZEngine.imageEntryNames(SevenZEngine.listEntries(slip)!!)
        assertEquals(listOf("ok/001.jpg"), names)
    }

    @Test
    fun sevenZ_nestedCbz_flattensAndReads() {
        val dir = tmpDir()
        val inner = writeZip(
            File(dir, "inner.cbz"),
            listOf("001.jpg" to png, "002.jpg" to png)
        )
        val outer = writeSevenZ(
            File(dir, "outer.cb7"),
            listOf("ch01.cbz" to inner.readBytes(), "cover.jpg" to png)
        )
        val cache = File(dir, "cache")
        val entries = SevenZEngine.listEntries(outer)!!
        val pages = SevenZEngine.nestedImageEntryNames(outer, entries, cache)
        assertEquals(
            listOf("ch01.cbz/001.jpg", "ch01.cbz/002.jpg", "cover.jpg"),
            pages
        )
        assertArrayEquals(
            png,
            SevenZEngine.readPageBytes(outer, entries, "ch01.cbz/002.jpg", cache)
        )
    }

    @Test
    fun zipContainingCb7_flattensThroughNestedArchive() {
        val dir = tmpDir()
        val inner = writeSevenZ(
            File(dir, "inner.cb7"),
            listOf("001.jpg" to png, "002.jpg" to png)
        )
        val outer = writeZip(
            File(dir, "outer.zip"),
            listOf("ch01.cb7" to inner.readBytes())
        )
        val cache = File(dir, "cache")
        val pages = NestedArchive.imageEntries(outer, cache)
        assertEquals(listOf("ch01.cb7/001.jpg", "ch01.cb7/002.jpg"), pages)
        val stream = NestedArchive.openPage(outer, "ch01.cb7/001.jpg", cache)
        assertNotNull(stream)
        assertArrayEquals(png, stream!!.use { it.readBytes() })
        // Classification sees a comic, not NothingReadable.
        assertTrue(ZipEngine.classify(outer, cache) is ZipKind.ImageOnly)
    }

    @Test
    fun tar_listsMetadataPages_longNamesAndSlipFiltered() {
        val dir = tmpDir()
        val longName = "chapter-" + "a".repeat(120) + "/001.jpg"
        val file = writeTar(
            File(dir, "book.cbt"),
            listOf(
                "002.jpg" to png,
                "001.jpg" to png,
                longName to png,
                "../evil.jpg" to png
            )
        )
        assertEquals("TAR", CbzBook.archiveKind(file))
        assertEquals(BookFormat.CBT, BookFormat.detect(file))
        val entries = TarEngine.listEntries(file)!!
        val pages = TarEngine.nestedImageEntryNames(file, entries, File(dir, "c"))
        assertEquals(3, pages.size)
        assertTrue(pages.contains(longName))
        assertFalse(pages.any { it.contains("evil") })
        val meta = TarEngine.metadata(file, "book.cbt", File(dir, "s"))
        assertEquals(3, meta.chapterCount)
        assertNotNull(meta.coverFile)
        assertArrayEquals(
            png,
            TarEngine.readPageBytes(file, entries, "001.jpg", File(dir, "c"))
        )
    }

    @Test
    fun tarContainingCb7_andSevenZContainingTar_flatten() {
        val dir = tmpDir()
        val inner7 = writeSevenZ(File(dir, "i.cb7"), listOf("001.jpg" to png))
        val outerTar = writeTar(
            File(dir, "o.cbt"), listOf("ch01.cb7" to inner7.readBytes())
        )
        val cache = File(dir, "cache")
        val tarEntries = TarEngine.listEntries(outerTar)!!
        assertEquals(
            listOf("ch01.cb7/001.jpg"),
            TarEngine.nestedImageEntryNames(outerTar, tarEntries, cache)
        )
        assertArrayEquals(
            png,
            TarEngine.readPageBytes(outerTar, tarEntries, "ch01.cb7/001.jpg", cache)
        )

        val innerTar = writeTar(File(dir, "i.cbt"), listOf("001.jpg" to png))
        val outer7 = writeSevenZ(
            File(dir, "o.cb7"), listOf("ch01.cbt" to innerTar.readBytes())
        )
        val sevenEntries = SevenZEngine.listEntries(outer7)!!
        assertEquals(
            listOf("ch01.cbt/001.jpg"),
            SevenZEngine.nestedImageEntryNames(outer7, sevenEntries, cache)
        )
        assertArrayEquals(
            png,
            SevenZEngine.readPageBytes(outer7, sevenEntries, "ch01.cbt/001.jpg", cache)
        )
    }

    @Test
    fun misnamedArchives_detectByMagic() {
        val dir = tmpDir()
        val sevenAsCbz = writeSevenZ(
            File(dir, "book.cbz"), listOf("001.jpg" to png)
        )
        assertEquals(BookFormat.CB7, BookFormat.detectStrongContent(sevenAsCbz))
        val tarAsCbz = writeTar(File(dir, "book2.cbz"), listOf("001.jpg" to png))
        assertEquals(BookFormat.CBT, BookFormat.detectStrongContent(tarAsCbz))
        val sevenNamed7z = writeSevenZ(
            File(dir, "book.7z"), listOf("001.jpg" to png)
        )
        assertEquals(BookFormat.SEVEN_Z, BookFormat.detect(sevenNamed7z))
        val tarNamedTar = writeTar(File(dir, "book.tar"), listOf("001.jpg" to png))
        assertEquals(BookFormat.TAR, BookFormat.detect(tarNamedTar))
    }

    @Test
    fun oversizedEntry_readRefusedByCap() {
        val dir = tmpDir()
        val file = writeSevenZ(
            File(dir, "cap.cb7"), listOf("001.jpg" to png), solid = false
        )
        val fake = ComicArchiveEntry(
            "001.jpg", ComicArchiveEngine.MAX_ENTRY_BYTES + 1, false
        )
        assertNull(SevenZEngine.readEntryBytes(file, fake))
        assertNull(TarEngine.readEntryBytes(file, fake))
    }

    @Test
    fun registry_servesNewFormats() {
        assertEquals(SevenZEngine, EngineRegistry.engineFor(BookFormat.CB7))
        assertEquals(SevenZEngine, EngineRegistry.engineFor(BookFormat.SEVEN_Z))
        assertEquals(TarEngine, EngineRegistry.engineFor(BookFormat.CBT))
        assertEquals(TarEngine, EngineRegistry.engineFor(BookFormat.TAR))
    }

    @Test
    fun corruptSevenZ_listNull_needsPasswordShape() {
        val dir = tmpDir()
        val file = File(dir, "bad.cb7")
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C))
        out.write(ByteArray(200) { 0x55 })
        file.writeBytes(out.toByteArray())
        assertNull(SevenZEngine.listEntries(file))
        assertTrue(SevenZEngine.needsPassword(file))
        // Import shape: lazy metadata, viewer asks password.
        val meta = SevenZEngine.metadata(file, "bad.cb7", File(dir, "s"))
        assertEquals(0, meta.chapterCount)
    }
}
