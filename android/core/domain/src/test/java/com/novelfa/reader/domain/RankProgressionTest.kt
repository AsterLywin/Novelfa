package com.novelfa.reader.domain

import com.novelfa.reader.theme.InMemoryRankPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RankProgressionTest {

    // 2026-12-17 is a Thursday; its Persian week is Sat 12-12 .. Fri 12-18.
    private val thursday = "2026-12-17"
    private val saturday = "2026-12-12"
    private val friday = "2026-12-18"
    private val nextSaturday = "2026-12-19"

    @Before fun resetGuard() {
        XpGuard.resetForTest()
    }

    // -- prestige ------------------------------------------------------

    @Test fun prestigeTiersFollowMarks() {
        assertEquals(0, prestigeFor(0).level)
        assertEquals(0, prestigeFor(0).frameTier)
        assertEquals(60_000, prestigeFor(0).xpToNextPrestige)
        assertEquals(0, prestigeFor(-500).level)

        // At the cap there is still no mark; the first lands at 60,000.
        assertEquals(0, prestigeFor(50_000).level)
        assertEquals(10_000, prestigeFor(50_000).xpToNextPrestige)
        assertEquals(0, prestigeFor(59_999).frameTier)
        assertEquals(1, prestigeFor(59_999).xpToNextPrestige)

        assertEquals(1, prestigeFor(60_000).level)
        assertEquals(1, prestigeFor(60_000).frameTier)
        assertEquals(10_000, prestigeFor(60_000).xpToNextPrestige)
        assertEquals(1, prestigeFor(70_000).frameTier) // 2 marks
        assertEquals(2, prestigeFor(80_000).frameTier) // 3 marks
        assertEquals(2, prestigeFor(90_000).frameTier) // 4 marks
        assertEquals(3, prestigeFor(100_000).frameTier) // 5 marks
        assertEquals(3, prestigeFor(140_000).frameTier) // 9 marks
        assertEquals(4, prestigeFor(150_000).frameTier) // 10 marks

        // Level keeps counting past the top frame tier.
        val far = prestigeFor(300_000)
        assertEquals(25, far.level)
        assertEquals(4, far.frameTier)
        assertEquals(10_000, far.xpToNextPrestige)
    }

    @Test fun prestigeNamesPerTier() {
        val names = listOf(0, 60_000, 80_000, 100_000, 150_000)
            .map { prestigeFor(it) }
        assertEquals(5, names.map { it.nameFa }.toSet().size)
        assertEquals(5, names.map { it.nameEn }.toSet().size)
        assertTrue(names.all { it.nameFa.isNotBlank() && it.nameEn.isNotBlank() })
        assertEquals(names[1].nameEn, names[1].displayName(isEnglish = true))
        assertEquals(names[1].nameFa, names[1].displayName(isEnglish = false))
        // The companion and top-level entry points agree.
        assertEquals(Prestige.prestigeFor(80_000), prestigeFor(80_000))
    }

    // -- achievements --------------------------------------------------

    @Test fun achievementTiersUnlockOnce() {
        val stats = ProgressionStats(finishedBooks = 10)
        val unlocks = Achievements.evaluate(stats, emptySet())
        assertEquals(
            listOf("finished:0", "finished:1", "finished:2"),
            unlocks.map { it.id }
        )
        assertEquals(listOf(1, 5, 10), unlocks.map { it.threshold })
        assertEquals(listOf(5, 15, 40), unlocks.map { it.rewardXp })

        // Already-unlocked tiers are not offered again.
        assertEquals(
            listOf("finished:1", "finished:2"),
            Achievements.evaluate(stats, setOf("finished:0")).map { it.id }
        )
        assertTrue(
            Achievements.evaluate(
                stats, setOf("finished:0", "finished:1", "finished:2")
            ).isEmpty()
        )
        assertTrue(Achievements.evaluate(ProgressionStats(), emptySet()).isEmpty())
    }

    @Test fun achievementRecordingPaysOnce() {
        val prefs = InMemoryRankPrefs()
        val store = ProgressionStore(prefs)
        val unlocks = Achievements.evaluate(
            ProgressionStats(finishedBooks = 10), store.unlockedAchievements
        )
        assertEquals(60, store.recordAchievementUnlocks(unlocks))
        assertEquals(
            setOf("finished:0", "finished:1", "finished:2"),
            store.unlockedAchievements
        )
        // Second recording of the same ids records nothing new:
        // record* returns only the ids THAT call newly recorded,
        // which is what celebrations/bonus are built from.
        assertEquals(emptyList<String>(), store.recordUnlocks(unlocks.map { it.id }))
        assertEquals(0, store.recordAchievementUnlocks(unlocks))
        // Unknown ids are ignored, never stored.
        assertEquals(
            emptyList<String>(),
            store.recordUnlocks(listOf("nope:0", "finished:99", "junk"))
        )
        assertEquals(3, store.unlockedAchievements.size)
        // A fresh store over the same prefs sees the same state.
        assertEquals(
            store.unlockedAchievements,
            ProgressionStore(prefs).unlockedAchievements
        )
    }

    @Test fun hiddenAchievementsAndRewardCeiling() {
        val hidden = Achievements.All.filter { it.hidden }
        assertEquals(
            setOf("hidden_finished", "hidden_streak", "hidden_minutes"),
            hidden.map { it.id }.toSet()
        )
        val stats = ProgressionStats(
            finishedBooks = 100, streakDays = 365, totalReadingMinutes = 30_000
        )
        val ids = Achievements.evaluate(stats, emptySet()).map { it.id }
        assertTrue("hidden_finished:0" in ids)
        assertTrue("hidden_streak:0" in ids)
        assertTrue("hidden_minutes:0" in ids)
        // Just below each secret target nothing hidden fires.
        val below = Achievements.evaluate(
            ProgressionStats(
                finishedBooks = 99, streakDays = 364, totalReadingMinutes = 29_999
            ),
            emptySet()
        ).map { it.id }
        assertTrue(below.none { it.startsWith("hidden_") })

        assertEquals(10, Achievements.All.size)
        assertEquals(1_120, Achievements.totalRewardXp)
        assertTrue(Achievements.totalRewardXp < 1_200)
    }

    // -- quests ----------------------------------------------------------

    @Test fun questPeriodKeysResetOnSaturdayWeek() {
        assertEquals(thursday, Quests.periodKey(thursday, QuestPeriod.DAILY))
        assertEquals(saturday, Quests.periodKey(thursday, QuestPeriod.WEEKLY))
        assertEquals(saturday, Quests.periodKey(saturday, QuestPeriod.WEEKLY))
        assertEquals(saturday, Quests.periodKey(friday, QuestPeriod.WEEKLY))
        assertEquals(nextSaturday, Quests.periodKey(nextSaturday, QuestPeriod.WEEKLY))

        val weekly = Quests.defById("weekly_minutes_180")!!
        assertEquals("weekly_minutes_180@$saturday", Quests.claimId(weekly, thursday))
        assertEquals(
            "weekly_minutes_180@$nextSaturday",
            Quests.claimId(weekly, nextSaturday)
        )
    }

    @Test fun questEvaluateCompletedUnclaimed() {
        val progress = mapOf(
            QuestMetric.MINUTES to 45,
            QuestMetric.SECTIONS to 3,
            QuestMetric.QUOTES to 1,
            QuestMetric.READING_DAYS to 5
        )
        assertEquals(
            listOf(
                "daily_minutes_15", "daily_minutes_45", "daily_sections_3",
                "daily_quote_1", "weekly_reading_days_5"
            ),
            Quests.evaluate(progress, thursday, emptySet()).map { it.id }
        )
        // Claimed for the current period drops out; other periods don't block.
        assertEquals(
            listOf(
                "daily_minutes_45", "daily_sections_3",
                "daily_quote_1", "weekly_reading_days_5"
            ),
            Quests.evaluate(
                progress, thursday,
                setOf("daily_minutes_15@$thursday", "daily_minutes_45@2026-12-16")
            ).map { it.id }
        )
        assertTrue(Quests.evaluate(emptyMap(), thursday, emptySet()).isEmpty())
    }

    @Test fun questEvaluateSeparateDailyWeeklyProgress() {
        val daily = mapOf(QuestMetric.MINUTES to 15)
        val weekly = mapOf(
            QuestMetric.MINUTES to 180,
            QuestMetric.SECTIONS to 15,
            QuestMetric.READING_DAYS to 5
        )
        assertEquals(
            listOf(
                "daily_minutes_15", "weekly_minutes_180",
                "weekly_sections_15", "weekly_reading_days_5"
            ),
            Quests.evaluate(daily, weekly, thursday, emptySet()).map { it.id }
        )
    }

    @Test fun questClaimIdempotenceAndPeriodReset() {
        val store = ProgressionStore(InMemoryRankPrefs())
        val daily = Quests.defById("daily_minutes_15")!!
        val weekly = Quests.defById("weekly_minutes_180")!!

        assertEquals(5, store.claimQuest(daily, thursday))
        assertEquals(0, store.claimQuest(daily, thursday)) // same day again
        assertEquals(5, store.claimQuest(daily, friday)) // new day, new claim

        assertEquals(40, store.claimQuest(weekly, thursday))
        assertEquals(0, store.claimQuest(weekly, friday)) // same Persian week
        assertEquals(40, store.claimQuest(weekly, nextSaturday)) // new week

        assertEquals(
            setOf(
                "daily_minutes_15@$thursday", "daily_minutes_15@$friday",
                "weekly_minutes_180@$saturday", "weekly_minutes_180@$nextSaturday"
            ),
            store.claimedQuests
        )
        // Malformed / unknown claims record nothing and are not stored.
        assertEquals(
            emptyList<String>(),
            store.recordClaims(listOf("nope@$thursday", "daily_minutes_15@junk"))
        )
        assertEquals(4, store.claimedQuests.size)
    }

    // -- counters --------------------------------------------------------

    @Test fun countersBumpReadAndWeeklySum() {
        val prefs = InMemoryRankPrefs()
        val store = ProgressionStore(prefs)
        assertEquals(1, store.bumpCounter(ProgressionStore.COUNTER_SECTIONS, saturday))
        assertEquals(10, store.bumpCounter("sections", saturday, by = 9))
        assertEquals(3, store.bumpCounter("SECTIONS", thursday, by = 3))
        assertEquals(1, store.bumpCounter("quote", thursday))
        assertEquals(100, store.bumpCounter("sections", friday, by = 100))

        assertEquals(3, store.counter("sections", thursday))
        assertEquals(1, store.counter("quotes", thursday))
        assertEquals(0, store.counter("sections", "2026-12-16"))
        // Weekly sum is Saturday..today; Friday's row is not counted yet.
        assertEquals(13, store.weeklyCounter("sections", thursday))
        assertEquals(113, store.weeklyCounter("sections", friday))
        assertEquals(13, store.counterRange("sections", saturday, thursday))

        // Unknown metric / bad date / non-positive bump are no-ops.
        assertEquals(0, store.bumpCounter("minutes", thursday, by = 30))
        assertEquals(0, store.counter("minutes", thursday))
        assertEquals(0, store.bumpCounter("sections", "2026-13-40"))
        assertEquals(0, store.bumpCounter("sections", thursday, by = 0))
        assertEquals(3, store.counter("sections", thursday))

        assertEquals(
            "$saturday:10:0;$thursday:3:1;$friday:100:0",
            prefs.getString(ProgressionStore.COUNTERS_KEY, "")
        )
    }

    @Test fun countersPruneAfterFourteenDays() {
        // Prune keeps the 14-day window AND the newest 14 rows:
        // with more rows than that, the oldest outside the window
        // finally goes. (The newest-rows clause is what makes a
        // future-clock jump non-destructive — next test.)
        val store = ProgressionStore(InMemoryRankPrefs())
        // 16 consecutive days ending Thursday 2026-12-17.
        for (day in 2..17) {
            store.bumpCounter(
                "sections", "2026-12-%02d".format(day), by = day
            )
        }
        // Window is 12-04..12-17; newest 14 rows are the same set,
        // so 12-02 and 12-03 are pruned.
        assertEquals(0, store.counter("sections", "2026-12-02"))
        assertEquals(0, store.counter("sections", "2026-12-03"))
        assertEquals(4, store.counter("sections", "2026-12-04"))
        assertEquals(17, store.counter("sections", thursday))
    }

    @Test fun countersFutureClockJumpNotDestructive() {
        val store = ProgressionStore(InMemoryRankPrefs())
        store.bumpCounter("sections", saturday, by = 5)
        store.bumpCounter("sections", thursday, by = 3)
        // Clock jumps years ahead and reading continues there:
        // the real rows must survive the prune.
        store.bumpCounter("sections", "2030-01-05", by = 1)
        store.bumpCounter("sections", "2030-01-05", by = 1)
        store.bumpCounter("quotes", "2030-01-06", by = 1)
        assertEquals(5, store.counter("sections", saturday))
        assertEquals(3, store.counter("sections", thursday))
        assertEquals(2, store.counter("sections", "2030-01-05"))
    }

    @Test fun clockRewindEffectiveTodayMonotonic() {
        val prefs = InMemoryRankPrefs()
        val store = ProgressionStore(prefs)
        assertEquals(thursday, store.effectiveToday(thursday))
        assertEquals(thursday, prefs.getString(ProgressionStore.MAX_SEEN_DATE_KEY, ""))
        // Rewound clock: evaluation stays at the max-seen date.
        assertEquals(thursday, store.effectiveToday("2026-12-10"))
        assertEquals(thursday, store.maxSeenDate())
        // Genuinely later date advances the max.
        assertEquals(friday, store.effectiveToday(friday))
        assertEquals(friday, store.effectiveToday(thursday))
        // Counter bumps after a rewind land in the effective day.
        store.bumpCounter("sections", thursday, by = 2)
        assertEquals(2, store.counter("sections", friday))
        assertEquals(0, store.counter("sections", thursday))
        // A daily quest claimed for Friday cannot be re-claimed by
        // rewinding to Thursday.
        val daily = Quests.defById("daily_minutes_15")!!
        assertEquals(5, store.claimQuest(daily, friday))
        assertEquals(0, store.claimQuest(daily, thursday))
    }

    @Test fun forgedClaimsRejectedAndBonusCapped() {
        val store = ProgressionStore(InMemoryRankPrefs())
        // Weekly claim not on a Saturday (Thursday): never mintable.
        // Pre-epoch claim: quests did not exist. Unknown quest.
        assertEquals(
            emptyList<String>(),
            store.recordClaims(
                listOf(
                    "weekly_minutes_180@$thursday",
                    "daily_minutes_15@1970-01-01",
                    "daily_minutes_15@2025-12-31",
                    "nope@$thursday"
                )
            )
        )
        assertTrue(store.claimedQuests.isEmpty())
        // Saturday weekly + epoch-day daily are plausible.
        assertEquals(
            listOf("weekly_minutes_180@$saturday", "daily_minutes_15@2026-01-01"),
            store.recordClaims(
                listOf("weekly_minutes_180@$saturday", "daily_minutes_15@2026-01-01")
            )
        )
        // Cap: by 2026-01-01 at most one day + one week of quest
        // XP could have been earned, however much is recorded.
        val cap = Quests.maxPlausibleBonusXp("2026-01-01")
        assertEquals(Quests.dailyRewardTotal + Quests.weeklyRewardTotal, cap)
        assertTrue(store.recordedBonusXp("2026-01-01") <= cap)
        // capRestoredClaims trims a forged every-day list to the
        // ceiling and drops future/implausible entries; a legit
        // list passes whole.
        val forged = (1..31).map { "daily_minutes_45@2026-01-%02d".format(it) } +
            listOf("weekly_minutes_180@2026-01-01", "daily_minutes_15@2027-06-01")
        val kept = Quests.capRestoredClaims(forged, "2026-01-31")
        assertTrue(kept.none { it.endsWith("2027-06-01") })
        assertTrue(
            kept.sumOf { Quests.rewardFor(it) ?: 0 } <=
                Quests.maxPlausibleBonusXp("2026-01-31")
        )
        val legit = listOf(
            "daily_minutes_15@$thursday", "weekly_minutes_180@$saturday"
        )
        assertEquals(
            legit.sortedBy { it.substringAfterLast('@') },
            Quests.capRestoredClaims(legit, thursday)
        )
    }

    @Test fun recordReturnsOnlyNewlyRecordedIds() {
        val store = ProgressionStore(InMemoryRankPrefs())
        assertEquals(
            listOf("finished:0"),
            store.recordUnlocks(listOf("finished:0", "finished:0"))
        )
        assertEquals(
            listOf("finished:1"),
            store.recordUnlocks(listOf("finished:0", "finished:1"))
        )
        assertEquals(
            listOf("daily_minutes_15@$thursday"),
            store.recordClaims(
                listOf(
                    "daily_minutes_15@$thursday",
                    "daily_minutes_15@$thursday"
                )
            )
        )
        assertEquals(
            emptyList<String>(),
            store.recordClaims(listOf("daily_minutes_15@$thursday"))
        )
    }

    // -- lifetime minutes + XP bonus -------------------------------------

    @Test fun lifetimeReadingMinutesAccumulatesMonotonically() {
        val store = ProgressionStore(InMemoryRankPrefs())
        assertEquals(0, store.lifetimeReadingMinutes)
        assertEquals(90, store.addLifetimeReadingMinutes(90))
        assertEquals(120, store.addLifetimeReadingMinutes(30))
        assertEquals(120, store.addLifetimeReadingMinutes(-10))
        assertEquals(500, store.ensureLifetimeReadingMinutesAtLeast(500))
        assertEquals(500, store.ensureLifetimeReadingMinutesAtLeast(100))
        store.lifetimeReadingMinutes = 50 // lower assignment is a no-op
        assertEquals(500, store.lifetimeReadingMinutes)
    }

    @Test fun xpStoreBonusAwardAndFloor() {
        val xp = XpStore(InMemoryRankPrefs())
        assertEquals(0, xp.totalXp)
        assertEquals(25, xp.awardBonusXp(25))
        assertEquals(25, xp.awardBonusXp(0))
        assertEquals(25, xp.awardBonusXp(-5))
        assertEquals(25, xp.ensureTotalAtLeast(20))
        assertEquals(40, xp.ensureTotalAtLeast(40))
        assertEquals(40, xp.totalXp)
    }
}
