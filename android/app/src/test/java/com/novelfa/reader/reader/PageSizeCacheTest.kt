package com.novelfa.reader.reader

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Page-size cache + prefetch window (2026-12-13): probed
 * sizes are kept per source so revisits and prefetched pages
 * lay out at real height without re-opening the entry, and
 * the viewer's window probes nearest-first, ahead-biased,
 * clamped to the book. The CBZ half runs the real source
 * over a real ZIP of PNGs under Robolectric.
 */
@RunWith(RobolectricTestRunner::class)
class PageSizeCacheTest {

    @Test
    fun cache_storesOnlyPositiveSizes() {
        val cache = PageSizeCache()
        assertNull(cache.get(0))
        cache.put(0, 800 to 1200)
        assertEquals(800 to 1200, cache.get(0))
        // A failed/degenerate probe must not pin the page.
        cache.put(1, 0 to 1200)
        cache.put(2, 800 to -1)
        assertNull(cache.get(1))
        assertNull(cache.get(2))
        assertEquals(1, cache.size)
    }

    @Test
    fun window_nearestFirst_aheadWinsEachDistance() {
        assertEquals(
            listOf(11, 9, 12, 8, 13, 7, 14, 6, 15, 16, 17, 18, 19, 20, 21, 22),
            pageSizePrefetchWindow(center = 10, pageCount = 100)
        )
    }

    @Test
    fun window_clampsToBook_andExcludesCenter() {
        assertEquals(
            listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12),
            pageSizePrefetchWindow(center = 0, pageCount = 50)
        )
        assertEquals(
            listOf(48, 47, 46, 45),
            pageSizePrefetchWindow(center = 49, pageCount = 50)
        )
        assertEquals(
            emptyList<Int>(),
            pageSizePrefetchWindow(center = 0, pageCount = 0)
        )
        assertEquals(
            emptyList<Int>(),
            pageSizePrefetchWindow(center = 0, pageCount = 1)
        )
    }

    // Minimal truecolor PNG written by hand (java.awt is not
    // on the Android unit-test classpath): signature, IHDR,
    // one IDAT of zeroed scanlines, IEND. The bounds decode
    // under test reads the IHDR; the IDAT keeps the file a
    // real, decodable PNG rather than a header stub.
    private fun pngBytes(width: Int, height: Int): ByteArray {
        fun chunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
            val crc = CRC32()
            crc.update(type.toByteArray(Charsets.US_ASCII))
            crc.update(data)
            out.write(
                byteArrayOf(
                    (data.size ushr 24).toByte(), (data.size ushr 16).toByte(),
                    (data.size ushr 8).toByte(), data.size.toByte()
                )
            )
            out.write(type.toByteArray(Charsets.US_ASCII))
            out.write(data)
            val value = crc.value
            out.write(
                byteArrayOf(
                    (value ushr 24).toByte(), (value ushr 16).toByte(),
                    (value ushr 8).toByte(), value.toByte()
                )
            )
        }
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10))
        val ihdr = ByteArrayOutputStream()
        ihdr.write(
            byteArrayOf(
                (width ushr 24).toByte(), (width ushr 16).toByte(),
                (width ushr 8).toByte(), width.toByte(),
                (height ushr 24).toByte(), (height ushr 16).toByte(),
                (height ushr 8).toByte(), height.toByte(),
                8, 2, 0, 0, 0
            )
        )
        chunk(out, "IHDR", ihdr.toByteArray())
        val raw = ByteArray(height * (1 + width * 3))
        val deflater = Deflater()
        deflater.setInput(raw)
        deflater.finish()
        val compressed = ByteArray(raw.size + 1024)
        val compressedSize = deflater.deflate(compressed)
        deflater.end()
        chunk(out, "IDAT", compressed.copyOf(compressedSize))
        chunk(out, "IEND", ByteArray(0))
        return out.toByteArray()
    }

    private fun cbzFile(pages: List<Pair<Int, Int>>): File {
        val file = File.createTempFile("pagesize", ".cbz")
        file.deleteOnExit()
        ZipOutputStream(file.outputStream()).use { zip ->
            pages.forEachIndexed { index, (width, height) ->
                zip.putNextEntry(ZipEntry("%03d.png".format(index + 1)))
                zip.write(pngBytes(width, height))
                zip.closeEntry()
            }
        }
        return file
    }

    @Test
    fun cbzSource_probesCachesAndReportsCheap() {
        val source = CbzNativeSource(
            cbzFile(listOf(800 to 1200, 900 to 300, 640 to 640)),
            null
        )
        assertEquals(3, source.pageCount)
        // Nothing probed yet: the synchronous cache read the
        // item seeds from is empty, and a plain ZIP entry is
        // a cheap (header-only) probe for the prefetch window.
        assertNull(source.cachedPageSize(0))
        assertTrue(source.pageSizeProbeCheap(0))
        assertFalse(source.pageSizeProbeCheap(3))
        assertFalse(source.pageSizeProbeCheap(-1))

        assertEquals(800 to 1200, source.nativePageSize(0))
        // After the probe the size is cached for revisits.
        assertEquals(800 to 1200, source.cachedPageSize(0))
        assertEquals(800 to 1200, source.nativePageSize(0))

        // Prefetch-window shape over the real source: probing
        // the window fills the cache for the pages ahead.
        for (page in pageSizePrefetchWindow(center = 0, pageCount = source.pageCount)) {
            if (source.cachedPageSize(page) == null && source.pageSizeProbeCheap(page)) {
                source.nativePageSize(page)
            }
        }
        assertEquals(900 to 300, source.cachedPageSize(1))
        assertEquals(640 to 640, source.cachedPageSize(2))
        source.close()
    }

    @Test
    fun cbzSource_avifAndNestedPagesAreNotCheapProbes() {
        val file = File.createTempFile("pagesize-nested", ".cbz")
        file.deleteOnExit()
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("001.avif"))
            zip.write(byteArrayOf(0, 0, 0, 24))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("ch01.zip/002.png"))
            zip.write(pngBytes(100, 100))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("003.png"))
            zip.write(pngBytes(100, 100))
            zip.closeEntry()
        }
        val source = CbzNativeSource(file, null)
        // Entry order is the source's natural order; find each
        // page by probing cheapness over all of them: exactly
        // the plain PNG may prefetch, AVIF (full-entry read)
        // and nested (materializes the inner archive) may not.
        val cheap = (0 until source.pageCount).filter { source.pageSizeProbeCheap(it) }
        assertEquals(1, cheap.size)
        source.close()
    }
}
