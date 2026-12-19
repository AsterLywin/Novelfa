package com.novelfa.reader.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.novelfa.reader.domain.ProgressionStore
import com.novelfa.reader.domain.RankService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Bridge persistence for the rank latches: STEP75 (previously
 * cache-only — no DataStore key/branch, so the migration re-ran
 * every cold start) and the monotonic max-seen date, plus
 * unknown-key refusal and preload reload after cache loss.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PrefsRankBridgeTest {

    /** Drop the bridge's static shared cache (process death). */
    private fun clearBridgeSharedCache() {
        val field = PrefsStoreRankPrefs::class.java.getDeclaredField("sharedCache")
            .apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (field.get(null) as MutableMap<String, String>).clear()
    }

    @Suppress("UNCHECKED_CAST")
    private fun dataStore(context: Context): DataStore<Preferences> =
        Class.forName("com.novelfa.reader.data.PrefsStoreKt")
            .getDeclaredMethod("getDataStore", Context::class.java)
            .apply { isAccessible = true }
            .invoke(null, context) as DataStore<Preferences>

    @Test
    fun step75LatchAndMaxSeenDate_surviveRestart() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val store = PrefsStore(context)
        val bridge = PrefsStoreRankPrefs(store)
        bridge.awaitLoaded()
        assertTrue(bridge.isLoaded)

        bridge.setString(RankService.STEP75_KEY, "1")
        bridge.setString(ProgressionStore.MAX_SEEN_DATE_KEY, "2099-12-31")
        bridge.flush()
        assertEquals("1", store.getString(PrefsStore.STEP75_MIGRATED, "0"))
        assertEquals(
            "2099-12-31",
            store.getString(PrefsStore.PROGRESSION_MAX_SEEN_DATE, "")
        )

        // Process death: cache gone, isLoaded must not claim the
        // defaults are truth; awaitLoaded reloads from DataStore.
        clearBridgeSharedCache()
        val bridge2 = PrefsStoreRankPrefs(store)
        bridge2.awaitLoaded()
        assertTrue(bridge2.isLoaded)
        assertEquals("1", bridge2.getString(RankService.STEP75_KEY, "0"))
        assertEquals(
            "2099-12-31",
            bridge2.getString(ProgressionStore.MAX_SEEN_DATE_KEY, "")
        )

        // The latch is one-way and max-seen monotonic at persist
        // time: stale writes cannot re-arm / rewind them.
        bridge2.setString(RankService.STEP75_KEY, "0")
        bridge2.setString(ProgressionStore.MAX_SEEN_DATE_KEY, "2026-01-01")
        bridge2.flush()
        assertEquals("1", store.getString(PrefsStore.STEP75_MIGRATED, "0"))
        assertEquals(
            "2099-12-31",
            store.getString(PrefsStore.PROGRESSION_MAX_SEEN_DATE, "")
        )

        // Leave no latch/date behind for other tests sharing this
        // DataStore + bridge cache.
        dataStore(context).edit { p ->
            p.remove(PrefsStore.STEP75_MIGRATED)
            p.remove(PrefsStore.PROGRESSION_MAX_SEEN_DATE)
        }
        clearBridgeSharedCache()
    }

    @Test
    fun unknownKey_refusedNotCached() = runBlocking {
        val store = PrefsStore(RuntimeEnvironment.getApplication())
        val bridge = PrefsStoreRankPrefs(store)
        bridge.awaitLoaded()
        bridge.setString("NoSuchRankKey", "1")
        // Not cached: a value that reads back this session but
        // vanishes on restart is the STEP75 bug shape.
        assertEquals("fallback", bridge.getString("NoSuchRankKey", "fallback"))
        bridge.flush()
        assertFalse(bridge.getString("NoSuchRankKey", "").isNotEmpty())
    }
}
