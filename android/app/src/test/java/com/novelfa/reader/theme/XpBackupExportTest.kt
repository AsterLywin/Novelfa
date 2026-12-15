package com.novelfa.reader.theme

import com.novelfa.reader.domain.XpLedger
import com.novelfa.reader.domain.XpStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Backup/XP audit fixes: pending export, fail-closed filter, dedupe. */
class XpBackupExportTest {

    private fun hash(c: Char) = c.toString().repeat(64)

    @Test
    fun exportableLedger_includesPendingEntries() {
        val prefs = InMemoryRankPrefs()
        val store = XpStore(prefs)
        // Book A on device (main ledger), book B only pending.
        val main = XpLedger()
        main.markCredited(XpLedger.contentKeyFor(hash('a')), 0, 10)
        store.ledger = main
        val pending = XpLedger()
        pending.markCredited(XpLedger.contentKeyFor(hash('b')), 0, 20)
        prefs.setString(XpStore.PENDING_KEY, pending.serialize())

        val exported = XpLedger.parse(store.exportableLedgerSerialized())
        assertEquals(10, exported.bookXp(XpLedger.contentKeyFor(hash('a'))))
        assertEquals(20, exported.bookXp(XpLedger.contentKeyFor(hash('b'))))
    }

    @Test
    fun exportableLedger_allowedOnly_dropsUnanchored() {
        val prefs = InMemoryRankPrefs()
        val store = XpStore(prefs)
        val main = XpLedger()
        main.markCredited(XpLedger.contentKeyFor(hash('a')), 0, 10)
        main.markCredited(XpLedger.contentKeyFor(hash('b')), 0, 20)
        store.ledger = main

        val exported = XpLedger.parse(
            store.exportableLedgerSerialized(allowedContentHashes = setOf(hash('a')))
        )
        assertEquals(10, exported.bookXp(XpLedger.contentKeyFor(hash('a'))))
        assertEquals(0, exported.bookXp(XpLedger.contentKeyFor(hash('b'))))
    }

    @Test
    fun recompute_floorFromRank_evenWhenNotMigrated() {
        val prefs = InMemoryRankPrefs()
        val store = XpStore(prefs)
        store.totalXp = 99999
        // Rank 3 floor is 1500; derived is 0 (empty ledger).
        val total = store.recomputeTotalFromLedger(migrated = false, rankForFloor = 3)
        assertEquals(1500, total)
        assertTrue(store.totalXp >= 1500)
    }
}
