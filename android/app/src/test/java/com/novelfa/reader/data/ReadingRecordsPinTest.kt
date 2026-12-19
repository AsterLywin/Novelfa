package com.novelfa.reader.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pin/unpin across reading-record merges: an unpin must not be
 * resurrected by a stale pinned orphan record — not at backup
 * export (live library authoritative), not at capture-on-remove
 * (re-import), and not when a newer unpin record is applied to a
 * pinned book. The old merge treated pin as sticky like favorite,
 * so every one of these paths brought the pin back.
 */
class ReadingRecordsPinTest {

    private val hash = "a".repeat(64)

    private fun pinned(pinnedAt: Long, stamp: Long = pinnedAt) = ReadingRecord(
        sha256 = hash, title = "Book",
        pinnedAt = pinnedAt, pinnedUpdatedAt = stamp
    )

    private fun unpinned(stamp: Long) = ReadingRecord(
        sha256 = hash, title = "Book",
        pinnedAt = 0, pinnedUpdatedAt = stamp
    )

    private fun entity(pinnedAt: Long?) = BookEntity(
        id = "b1", title = "Book", filePath = "/tmp/book.epub",
        totalChapters = 10, dateAdded = "2026-01-01T00:00:00Z",
        pinnedAt = pinnedAt
    )

    @Test
    fun merge_newerUnpinBeatsStalePinnedOrphan() {
        // Either argument order: the pin-change stamp decides.
        assertEquals(0L, ReadingRecord.merge(pinned(100), unpinned(200)).pinnedAt)
        assertEquals(0L, ReadingRecord.merge(unpinned(200), pinned(100)).pinnedAt)
        // And a newer pin beats an older unpin.
        assertEquals(300L, ReadingRecord.merge(unpinned(200), pinned(300)).pinnedAt)
    }

    @Test
    fun merge_bothPinned_keepsEarliestPinTime() {
        val merged = ReadingRecord.merge(pinned(200), pinned(100))
        assertEquals(100L, merged.pinnedAt)
        assertEquals(200L, merged.pinnedUpdatedAt)
    }

    @Test
    fun merge_legacyUnstampedUnpin_neverClearsPin() {
        // Records written before pinnedUpdatedAt: unpinned + stamp 0
        // may simply predate the pin, so the pin survives.
        assertEquals(100L, ReadingRecord.merge(pinned(100, stamp = 0), unpinned(0)).pinnedAt)
    }

    @Test
    fun merge_authoritativeLivePinStateWinsRegardlessOfStamps() {
        // Export/capture: the present book is unpinned, the orphan
        // says pinned with a NEWER stamp — live state still wins.
        val exported = ReadingRecord.mergeAll(
            listOf(pinned(500)), listOf(unpinned(200)), authoritativePin = true
        )
        assertEquals(0L, exported.single().pinnedAt)
        // Re-merging the result against the same stale orphan (next
        // export, restore into the same store) stays unpinned.
        val again = ReadingRecord.merge(exported.single(), pinned(500))
        assertEquals(0L, again.pinnedAt)

        // And a present pinned book beats a newer unpin orphan.
        val captured = ReadingRecord.merge(
            unpinned(500), pinned(100), authoritativePin = true
        )
        assertEquals(100L, captured.pinnedAt)
        assertEquals(100L, ReadingRecord.merge(captured, unpinned(500)).pinnedAt)
    }

    @Test
    fun captureThenReimport_unpinIsNotResurrected() {
        // Capture-on-remove folds the live (unpinned) record into the
        // store authoritatively over the stale pinned orphan...
        val store = ReadingRecord.mergeAll(
            listOf(pinned(100)), listOf(unpinned(200)), authoritativePin = true
        )
        // ...so applying the stored record to the re-imported book
        // does not pin it.
        val applied = applyRecordTo(entity(pinnedAt = null), store.single())
        assertNull(applied?.pinnedAt)
    }

    @Test
    fun applyRecord_newerUnpinClearsPin_olderAndLegacyDoNot() {
        // Unpin recorded after the pin: clears.
        assertNull(applyRecordTo(entity(pinnedAt = 100), unpinned(200))!!.pinnedAt)
        // Pin made after the record was stamped: survives (restoring
        // an old backup must not unpin a book pinned since).
        val kept = applyRecordTo(entity(pinnedAt = 300), unpinned(200))
        assertTrue(kept == null || kept.pinnedAt == 300L)
        // Legacy unstamped unpin: never clears.
        val legacy = applyRecordTo(entity(pinnedAt = 100), unpinned(0))
        assertTrue(legacy == null || legacy.pinnedAt == 100L)
    }

    @Test
    fun readingRecordFor_stampsLivePinState() {
        val before = System.currentTimeMillis()
        val unpinnedRecord = readingRecordFor(entity(pinnedAt = null), hash, null)
        assertEquals(0L, unpinnedRecord.pinnedAt)
        assertTrue(unpinnedRecord.pinnedUpdatedAt >= before)

        val pinnedRecord = readingRecordFor(entity(pinnedAt = 123L), hash, null)
        assertEquals(123L, pinnedRecord.pinnedAt)
        assertEquals(123L, pinnedRecord.pinnedUpdatedAt)
    }
}

/** JSON round-trip of the pin stamp (needs a real org.json). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReadingRecordsPinJsonTest {

    @Test
    fun pinnedUpdatedAt_survivesJsonRoundTrip_andLegacyDefaults() {
        val hash = "b".repeat(64)
        val record = ReadingRecord(
            sha256 = hash, title = "Book",
            pinnedAt = 0, pinnedUpdatedAt = 456L
        )
        val restored = ReadingRecord.listFromJson(
            ReadingRecord.listToJson(listOf(record))
        ).single()
        assertEquals(0L, restored.pinnedAt)
        assertEquals(456L, restored.pinnedUpdatedAt)

        // Legacy payload without the field: pinned -> stamp = pin
        // time; unpinned -> stamp unknown (0).
        val legacy = ReadingRecord.listFromJson(
            (
                """{"v":1,"books":[""" +
                    """{"sha256":"$hash","pinnedAt":111},""" +
                    """{"sha256":"${"c".repeat(64)}","pinnedAt":0}]}"""
                ).toByteArray(Charsets.UTF_8)
        )
        assertEquals(111L, legacy[0].pinnedUpdatedAt)
        assertEquals(0L, legacy[1].pinnedUpdatedAt)
    }
}
