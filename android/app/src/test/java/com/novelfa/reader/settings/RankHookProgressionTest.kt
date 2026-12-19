package com.novelfa.reader.settings

import com.novelfa.reader.domain.ProgressionStore
import com.novelfa.reader.domain.QuestMetric
import com.novelfa.reader.domain.Quests
import com.novelfa.reader.domain.XpStore
import com.novelfa.reader.theme.InMemoryRankPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Rank progression integration (RankHook.refreshProgression):
 * stats gathering, achievement/quest recording + bonus payment,
 * idempotence, the bonus floor, and the sections counter bumped
 * by XpStore.creditUnit.
 *
 * Fixed "today" 2026-12-18 is a Friday, so the Persian week is
 * Sat 2026-12-12 .. Fri 2026-12-18.
 */
class RankHookProgressionTest {

    private val today = "2026-12-18"

    private fun repo() = FakeBookRepository(
        listOf(
            testBook(
                "done", filePath = "/books/done.epub",
                totalChapters = 10, lastChapterIndex = 9,
                lastOpenedDate = "2026-12-18T00:00:00Z"
            ),
            testBook(
                "reading", filePath = "/books/reading.pdf",
                totalChapters = 10, lastChapterIndex = 3,
                lastOpenedDate = "2026-12-17T00:00:00Z"
            ),
            testBook(
                "donePrivate", filePath = "/books/secret.cbz",
                totalChapters = 10, lastChapterIndex = 9,
                lastOpenedDate = "2026-12-18T00:00:00Z", isPrivate = true
            ),
            testBook("fresh", filePath = "/books/fresh.txt")
        )
    )

    /** One hour a day for the whole Persian week ending today. */
    private fun history(): Map<String, Int> =
        (12..18).associate { "2026-12-$it" to 3600 }

    @Test
    fun refresh_gathersStats_recordsAndPaysOnce() = runBlocking {
        val prefs = InMemoryRankPrefs()
        val store = ProgressionStore(prefs)
        repeat(3) { store.bumpCounter(ProgressionStore.COUNTER_SECTIONS, today) }
        store.bumpCounter(ProgressionStore.COUNTER_QUOTES, today)

        val result = RankHook.refreshProgression(
            repo(), prefs,
            todayKey = today, history = history(),
            quoteHighlightCounts = 1 to 1
        )

        // Stats: private book excluded everywhere; formats are the
        // distinct extensions of started books (epub + pdf; the
        // unopened txt and the private cbz do not count).
        val stats = result.snapshot.stats
        assertEquals(1, stats.finishedBooks)
        assertEquals(7, stats.streakDays)
        assertEquals(420, stats.totalReadingMinutes)
        assertEquals(3, stats.librarySize)
        assertEquals(2, stats.formatsRead)
        assertEquals(1, stats.quotes)
        assertEquals(1, stats.highlights)
        // Lifetime seeded from the history sum.
        assertEquals(420, store.lifetimeReadingMinutes)

        // Quest progress: daily from today + counters, weekly from
        // the Persian week.
        assertEquals(60, result.snapshot.dailyProgress[QuestMetric.MINUTES])
        assertEquals(3, result.snapshot.dailyProgress[QuestMetric.SECTIONS])
        assertEquals(1, result.snapshot.dailyProgress[QuestMetric.QUOTES])
        assertEquals(420, result.snapshot.weeklyProgress[QuestMetric.MINUTES])
        assertEquals(7, result.snapshot.weeklyProgress[QuestMetric.READING_DAYS])

        // Achievements: finished:0 (5) + streak:0,1 (5+15) +
        // minutes:0 (5) + quotes:0 (5) + highlights:0 (5) = 40.
        assertEquals(
            setOf("finished:0", "streak:0", "streak:1", "minutes:0", "quotes:0", "highlights:0"),
            result.newAchievements.map { it.id }.toSet()
        )
        // Quests: daily 15m (5) + 45m (12) + 3 sections (6) +
        // 1 quote (4) + weekly 180m (40) + 5 reading days (45)
        // = 112; weekly sections (3 of 15) not yet.
        assertEquals(
            setOf(
                "daily_minutes_15", "daily_minutes_45", "daily_sections_3",
                "daily_quote_1", "weekly_minutes_180", "weekly_reading_days_5"
            ),
            result.completedQuests.map { it.id }.toSet()
        )
        assertEquals(152, result.xpAwarded)
        assertTrue(result.hasNews)
        // Migration floor 100 (1 finished book) + 152 bonus.
        assertEquals(252, XpStore(prefs).totalXp)

        // Second refresh the same day: everything recorded, pays 0.
        val again = RankHook.refreshProgression(
            repo(), prefs,
            todayKey = today, history = history(),
            quoteHighlightCounts = 1 to 1
        )
        assertFalse(again.hasNews)
        assertEquals(0, again.xpAwarded)
        assertEquals(252, XpStore(prefs).totalXp)
        // Snapshot still reports the claimed/unlocked state.
        assertTrue(again.snapshot.isClaimed(Quests.defById("daily_minutes_15")!!))
        assertTrue("finished:0" in again.snapshot.unlockedAchievements)
    }

    @Test
    fun bonusFloor_recordedBonusExcludesFutureClaims() {
        val prefs = InMemoryRankPrefs()
        val store = ProgressionStore(prefs)
        store.recordUnlocks(listOf("finished:0", "bogus:9"))
        store.recordClaims(
            listOf("daily_minutes_15@$today", "daily_minutes_15@2027-01-01")
        )
        // 5 (achievement) + 5 (today's claim); the future claim and
        // the unknown achievement pay nothing into the floor.
        assertEquals(10, RankHook.recordedBonusXp(store, today))
        // The floor raises a recomputed-down total back up.
        val xp = XpStore(prefs)
        xp.ensureTotalAtLeast(xp.ledger.derivedTotal() + 10)
        assertTrue(xp.totalXp >= 10)
    }

    @Test
    fun refresh_concurrentDuplicates_onlyOneCelebrates() = runBlocking {
        // Home refreshes twice (tab + resume) concurrently: exactly
        // one run may list/pay the news; the other must be empty.
        val prefs = InMemoryRankPrefs()
        val store = ProgressionStore(prefs)
        repeat(3) { store.bumpCounter(ProgressionStore.COUNTER_SECTIONS, today) }
        store.bumpCounter(ProgressionStore.COUNTER_QUOTES, today)
        val results = listOf(
            async(Dispatchers.Default) {
                RankHook.refreshProgression(
                    repo(), prefs, todayKey = today, history = history(),
                    quoteHighlightCounts = 1 to 1
                )
            },
            async(Dispatchers.Default) {
                RankHook.refreshProgression(
                    repo(), prefs, todayKey = today, history = history(),
                    quoteHighlightCounts = 1 to 1
                )
            }
        ).awaitAll()
        assertEquals(1, results.count { it.hasNews })
        assertEquals(152, results.sumOf { it.xpAwarded })
        assertEquals(252, XpStore(prefs).totalXp)
        // No id appears in both celebrations.
        val celebrated = results.flatMap { r ->
            r.newAchievements.map { it.id } + r.completedQuests.map { it.id }
        }
        assertEquals(celebrated.size, celebrated.distinct().size)
    }

    @Test
    fun snapshot_rewoundClock_evaluatesAtMaxSeenDate() = runBlocking {
        val prefs = InMemoryRankPrefs()
        val first = RankHook.progressionSnapshot(
            repo(), prefs, todayKey = today, history = history(),
            quoteHighlightCounts = 0 to 0
        )
        assertEquals(today, first.todayKey)
        // Clock rewound a week: snapshot still evaluates at the
        // max-seen date, so claimed periods cannot re-open.
        val rewound = RankHook.progressionSnapshot(
            repo(), prefs, todayKey = "2026-12-11", history = history(),
            quoteHighlightCounts = 0 to 0
        )
        assertEquals(today, rewound.todayKey)
    }

    @Test
    fun creditUnit_bumpsSectionsCounterOncePerUnit() {
        val prefs = InMemoryRankPrefs()
        val xp = XpStore(prefs)
        val store = ProgressionStore(prefs)
        val todayKey = com.novelfa.reader.domain.ReadingStats.dateKey(
            java.util.Calendar.getInstance()
        )
        assertEquals(0, store.counter(ProgressionStore.COUNTER_SECTIONS, todayKey))
        xp.creditUnit("b", 0, 2000, 10, isPrivate = false)
        xp.creditUnit("b", 1, 2000, 10, isPrivate = false)
        // Duplicate unit and private book credit nothing, bump nothing.
        xp.creditUnit("b", 1, 2000, 10, isPrivate = false)
        xp.creditUnit("p", 0, 2000, 10, isPrivate = true)
        assertEquals(2, store.counter(ProgressionStore.COUNTER_SECTIONS, todayKey))
    }
}
