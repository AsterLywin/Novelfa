package com.novelfa.reader.data

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cache inspector (2026-12-13): sizes grouped by kind,
 * unknown dirs counted as other, clear removes children
 * but keeps the cache dir itself and reports freed bytes.
 */
class CacheStorageTest {

    private fun write(file: File, bytes: Int) {
        file.parentFile?.mkdirs()
        file.writeBytes(ByteArray(bytes))
    }

    @Test
    fun `report groups by kind and clear frees everything`() {
        val cache = Files.createTempDirectory("novelfa-cache-test").toFile()
        try {
            write(File(cache, "covers/a.jpg"), 100)
            write(File(cache, "generated_cover_x.png"), 50)
            write(File(cache, "nested-archives/deep/b.zip"), 200)
            write(File(cache, "inplace/book1/source.cbz"), 400)
            write(File(cache, "epub_tmp/book2/page.html"), 30)
            write(File(cache, "mystery.bin"), 20)

            val report = CacheStorage.report(cache)
            assertEquals(800L, report.totalBytes)
            val byKey = report.categories.associate { it.key to it.bytes }
            assertEquals(150L, byKey[CacheStorage.KEY_COVERS])
            assertEquals(200L, byKey[CacheStorage.KEY_NESTED])
            assertEquals(400L, byKey[CacheStorage.KEY_IN_PLACE])
            assertEquals(30L, byKey[CacheStorage.KEY_TEMP])
            assertEquals(20L, byKey[CacheStorage.KEY_OTHER])
            // Largest first.
            assertEquals(CacheStorage.KEY_IN_PLACE, report.categories.first().key)

            val freed = CacheStorage.clear(cache)
            assertEquals(800L, freed)
            assertTrue(cache.isDirectory)
            assertEquals(0L, CacheStorage.report(cache).totalBytes)
            assertTrue(cache.listFiles().isNullOrEmpty())
        } finally {
            cache.deleteRecursively()
        }
    }

    @Test
    fun `empty and missing cache dirs report zero`() {
        val cache = Files.createTempDirectory("novelfa-cache-empty").toFile()
        try {
            assertEquals(0L, CacheStorage.report(cache).totalBytes)
            assertEquals(0L, CacheStorage.clear(cache))
            assertEquals(0L, CacheStorage.report(File(cache, "nope")).totalBytes)
        } finally {
            cache.deleteRecursively()
        }
    }

    @Test
    fun `formatBytes scales with one decimal`() {
        assertEquals("0 B", CacheStorage.formatBytes(0))
        assertEquals("512 B", CacheStorage.formatBytes(512))
        assertEquals("1.0 KB", CacheStorage.formatBytes(1024))
        assertEquals("12.4 MB", CacheStorage.formatBytes((12.4 * 1024 * 1024).toLong()))
        assertEquals("1.2 GB", CacheStorage.formatBytes((1.2 * 1024 * 1024 * 1024).toLong()))
    }
}
