package com.novelfa.reader.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import com.novelfa.reader.NovelfaApplication
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Full backup round-trip on the real stack (2026-12-14, pre-release
 * data-safety): a library book with reading progress + a profile
 * name are exported, the live state is then changed (name replaced,
 * progress reset — the "reinstalled app" state), and the backup is
 * inspected + applied. The profile and the book's position must
 * come back. Unit tests only covered the integrity checksum; this
 * is the path a user actually depends on after a reinstall.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = NovelfaApplication::class)
class BackupRoundTripTest {

    /**
     * Isolation (mirrors XpBackupAuditRobolectricTest): the whole
     * suite shares one DataStore, one Room DB, the rank bridge's
     * static cache and the reading-records singleton, so leftover
     * finished books / a raised finished-books floor / ledger XP
     * from earlier tests made rankAfter and the floor assertions
     * order-dependent (passed alone, failed in the full suite).
     */
    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context.applicationContext as NovelfaApplication
        val prefs = PrefsStore(context.applicationContext)
        // Drain async bridge writes first, or they can land after
        // the reset below.
        PrefsStoreRankPrefs(prefs).flush()
        clearBridgeSharedCache()
        // Remove the rank/XP/profile keys outright — the finished
        // floor and max rank are monotonic through the public API,
        // so only deleting the keys resets them. PrefsStore's
        // DataStore delegate is file-private; reach it reflectively
        // (test-only, same spirit as the bridge-cache clear).
        @Suppress("UNCHECKED_CAST")
        val dataStore = Class.forName("com.novelfa.reader.data.PrefsStoreKt")
            .getDeclaredMethod("getDataStore", Context::class.java)
            .apply { isAccessible = true }
            .invoke(null, context.applicationContext) as DataStore<Preferences>
        dataStore.edit { p ->
            p.remove(PrefsStore.MAX_RANK)
            p.remove(PrefsStore.FINISHED_BOOKS_RESTORED)
            p.remove(PrefsStore.TOTAL_XP)
            p.remove(PrefsStore.XP_LEDGER)
            p.remove(PrefsStore.XP_PENDING)
            p.remove(PrefsStore.SECRET_THEMES)
            p.remove(PrefsStore.PROFILE_NAME)
        }
        val dao = app.db.bookDao()
        dao.allBooks().first().forEach { dao.delete(it) }
        File(context.filesDir, "reading_records.json").delete()
        File(context.filesDir, "reading_records.json.tmp").delete()
        ReadingRecordStore.resetInstanceForTests()
    }

    /** Drop PrefsStoreRankPrefs' static shared cache. */
    private fun clearBridgeSharedCache() {
        val field = PrefsStoreRankPrefs::class.java.getDeclaredField("sharedCache")
            .apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (field.get(null) as MutableMap<String, String>).clear()
    }

    @Test
    fun export_wipe_apply_restoresProfileAndPosition() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context.applicationContext as NovelfaApplication
        val prefs = PrefsStore(context.applicationContext)
        val dao = app.db.bookDao()
        val service = BackupService(
            context.applicationContext, prefs, dao, PrefsStoreRankPrefs(prefs)
        )

        val bookFile = File(context.filesDir, "roundtrip-book.txt").apply {
            writeText("chapter one\n".repeat(200), Charsets.UTF_8)
        }
        dao.insert(
            BookEntity(
                id = "roundtrip-book",
                title = "Round Trip",
                filePath = bookFile.absolutePath,
                totalChapters = 10,
                lastChapterIndex = 7,
                dateAdded = "2026-12-14T00:00:00Z",
                originalFileName = "roundtrip-book.txt"
            )
        )
        prefs.setProfileName("Aster")

        val out = ByteArrayOutputStream()
        service.exportBackup(out)
        val bytes = out.toByteArray()
        assertTrue("backup is empty", bytes.isNotEmpty())

        // Simulate the fresh install: different name, progress gone.
        prefs.setProfileName("Someone Else")
        val wiped = dao.getById("roundtrip-book")!!
        dao.update(wiped.copy(lastChapterIndex = 0))

        val preview = when (val r = service.inspectBackup(ByteArrayInputStream(bytes))) {
            is InspectResult.Ok -> r.preview
            is InspectResult.Failed -> throw AssertionError("inspect failed: ${r.error}")
        }
        assertEquals("Aster", preview.profileName)
        assertTrue(
            "backup carries no reading record for the book",
            preview.records.isNotEmpty()
        )

        val applied = service.applyBackup(preview)
        assertEquals("Aster", prefs.profileName.first())
        val restored = dao.getById("roundtrip-book")!!
        assertEquals(
            "reading position not restored (applied=$applied)",
            7, restored.lastChapterIndex
        )
    }

    @Test
    fun apply_finishedRecordsWithoutBooks_keepsRankFloor() = runBlocking {
        // User report 2026-12-14: restoring on a fresh install
        // (books not re-imported yet) reset the rank to zero,
        // because only books present on the device were counted.
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context.applicationContext as NovelfaApplication
        val prefs = PrefsStore(context.applicationContext)
        val dao = app.db.bookDao()
        val service = BackupService(
            context.applicationContext, prefs, dao, PrefsStoreRankPrefs(prefs)
        )
        val records = (1..14).map { i ->
            ReadingRecord(
                sha256 = "%064x".format(i),
                title = "Book $i",
                fileName = "book$i.epub",
                chapterIndex = 9,
                totalChapters = 10,
                percent = 100.0,
                finished = true,
                updatedAt = 1_700_000_000_000L + i
            )
        }
        val preview = BackupPreview(
            createdAt = "2026-12-14T00:00:00Z",
            platform = "android",
            appVersion = "1.0.0",
            profileName = "Madara",
            maxRank = 0,
            finishedBooks = 1,
            totalXp = 578,
            xpLedger = "",
            secretThemes = emptyList(),
            avatar = null,
            fonts = emptyList(),
            records = records,
            payloadDir = File(context.cacheDir, "preview-test").apply { mkdirs() }
        )
        val applied = service.applyBackup(preview)
        assertEquals(
            "rank floor lost on restore without books (applied=$applied)",
            3, applied.rankAfter
        )
        assertEquals(14, prefs.getFinishedBooksRestored())
    }

    @Test
    fun export_wipe_apply_restoresProgression() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context.applicationContext as NovelfaApplication
        val prefs = PrefsStore(context.applicationContext)
        val dao = app.db.bookDao()
        val rankPrefs = PrefsStoreRankPrefs(prefs)
        val service = BackupService(context.applicationContext, prefs, dao, rankPrefs)

        // Seed progression state, then export.
        rankPrefs.awaitLoaded()
        val store = com.novelfa.reader.domain.ProgressionStore(rankPrefs)
        store.recordUnlocks(listOf("finished:0", "streak:1"))
        store.recordClaims(listOf("daily_minutes_15@2026-12-17"))
        store.ensureLifetimeReadingMinutesAtLeast(1234)
        rankPrefs.flush()

        val out = ByteArrayOutputStream()
        service.exportBackup(out)
        val bytes = out.toByteArray()

        // Wipe progression (fresh install): keys out of DataStore,
        // bridge cache cleared so nothing stale is read back.
        rankPrefs.flush()
        @Suppress("UNCHECKED_CAST")
        val dataStore = Class.forName("com.novelfa.reader.data.PrefsStoreKt")
            .getDeclaredMethod("getDataStore", Context::class.java)
            .apply { isAccessible = true }
            .invoke(null, context.applicationContext) as DataStore<Preferences>
        dataStore.edit { p ->
            p.remove(PrefsStore.PROGRESSION_ACHIEVEMENTS)
            p.remove(PrefsStore.PROGRESSION_QUESTS)
            p.remove(PrefsStore.LIFETIME_READING_MINUTES)
            p.remove(PrefsStore.LIFETIME_READING_SECONDS)
        }
        clearBridgeSharedCache()

        val preview = when (val r = service.inspectBackup(ByteArrayInputStream(bytes))) {
            is InspectResult.Ok -> r.preview
            is InspectResult.Failed -> throw AssertionError("inspect failed: ${r.error}")
        }
        assertEquals(
            setOf("finished:0", "streak:1"), preview.achievements.toSet()
        )
        assertEquals(listOf("daily_minutes_15@2026-12-17"), preview.claimedQuests)
        assertEquals(1234, preview.lifetimeReadingMinutes)

        service.applyBackup(preview)
        val restoredPrefs = PrefsStoreRankPrefs(prefs)
        restoredPrefs.awaitLoaded()
        val restored = com.novelfa.reader.domain.ProgressionStore(restoredPrefs)
        assertEquals(
            setOf("finished:0", "streak:1"), restored.unlockedAchievements
        )
        assertEquals(
            setOf("daily_minutes_15@2026-12-17"), restored.claimedQuests
        )
        assertEquals(1234, restored.lifetimeReadingMinutes)

        // Leave no progression behind: the suite shares one
        // DataStore + bridge cache, and a leftover bonus floor
        // would raise totals in later backup tests.
        restoredPrefs.flush()
        dataStore.edit { p ->
            p.remove(PrefsStore.PROGRESSION_ACHIEVEMENTS)
            p.remove(PrefsStore.PROGRESSION_QUESTS)
            p.remove(PrefsStore.PROGRESSION_COUNTERS)
            p.remove(PrefsStore.LIFETIME_READING_MINUTES)
            p.remove(PrefsStore.LIFETIME_READING_SECONDS)
        }
        clearBridgeSharedCache()
    }
}
