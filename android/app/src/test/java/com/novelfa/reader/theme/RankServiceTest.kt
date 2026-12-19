package com.novelfa.reader.theme

import com.novelfa.reader.domain.CharacterTheme
import com.novelfa.reader.domain.CharacterThemes
import com.novelfa.reader.domain.RankPrefs
import com.novelfa.reader.domain.RankService
import com.novelfa.reader.domain.XpRank
import com.novelfa.reader.domain.XpStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Task 7 RED: ranks + unlock (RankService.cs) + secret-only visibility
 * (CharacterThemes.cs VisibleCount/SecretOnly).
 */
class RankServiceTest {

    private fun service(): RankService = RankService(InMemoryRankPrefs())

    @Test
    fun thresholds_descLoop() {
        val s = service()
        assertEquals(0, s.rankIndexFor(0))
        assertEquals(1, s.rankIndexFor(1))
        assertEquals(1, s.rankIndexFor(2))
        assertEquals(2, s.rankIndexFor(3))
        assertEquals(2, s.rankIndexFor(9))
        assertEquals(3, s.rankIndexFor(10))
        assertEquals(3, s.rankIndexFor(24))
        assertEquals(4, s.rankIndexFor(25))
    }

    @Test
    fun secret_roundTrip() {
        val s = service()
        assertFalse(s.isSecretUnlocked("echidna"))
        assertFalse(s.isUnlocked(CharacterThemes.find("echidna")!!))
        s.secretUnlock("echidna")
        assertTrue(s.isSecretUnlocked("echidna"))
        assertTrue(s.isUnlocked(CharacterThemes.find("echidna")!!))
    }

    @Test
    fun echidna_rankGated_notSecretOnly() {
        // In the current CharacterThemes, echidna is rank-gated
        // (legacy rank 5, XP title 9), not secret-only. Three themes
        // are secret-only (reif, julius and throne, requiredRank 99),
        // so 44 of the 47 themes are visible even when locked.
        val echidna = CharacterThemes.find("echidna")!!
        assertFalse(echidna.secretOnly)
        assertEquals(5, echidna.requiredRank)
        assertEquals(9, echidna.xpTitle)
        val s = service()
        assertEquals(44, s.visibleCount())
        assertFalse(s.isUnlocked(echidna))
        s.secretUnlock("echidna")
        assertTrue(s.isUnlocked(echidna))
    }

    @Test
    fun subaru_notSecretOnly() {
        assertFalse(CharacterThemes.find("subaru")!!.secretOnly)
    }

    @Test
    fun recordProgress_monotonic() {
        val s = service()
        s.recordProgress(25)
        assertEquals(4, s.maxRank)
        assertTrue(s.isUnlocked(CharacterThemes.find("emilia")!!))
        // Progress drops (e.g. book deleted) — unlocked ranks never relock.
        s.recordProgress(0)
        assertEquals(4, s.maxRank)
        assertTrue(s.isUnlocked(CharacterThemes.find("emilia")!!))
    }

    @Test
    fun recordProgress_updatesMaxRank() {
        val s = service()
        assertEquals(-1, s.maxRank)
        s.recordProgress(3)
        assertEquals(2, s.maxRank)
        assertTrue(s.isRankUnlocked(2))
        assertFalse(s.isRankUnlocked(3))
    }

    @Test
    fun unlockedCount_countsRankAndSecret() {
        // Star gate: grandfather migration runs on first contact
        // (subaru only); later legacy-rank progress unlocks
        // nothing — only star steps and secrets do.
        val prefs = InMemoryRankPrefs()
        val s = RankService(prefs)
        s.ensureGrandfathered()
        assertEquals(1, s.unlockedCount())
        s.recordProgress(1)
        assertEquals(1, s.unlockedCount())
        s.secretUnlock("echidna")
        assertEquals(2, s.unlockedCount())
        // 75-step table: at 1050 XP the steps at or below it are
        // subaru (0), candle (250), aurora (350), petra (400),
        // mayoi (520), sodachi (760), kanbaru (880) and todd
        // (1000) — plus the echidna secret = 9. Kai (1800) and
        // ram (2300) stay locked.
        prefs.setString(XpStore.TOTAL_XP_KEY, "1050")
        assertFalse(s.isUnlocked(CharacterThemes.find("kai")!!))
        assertFalse(s.isUnlocked(CharacterThemes.find("ram")!!))
        assertEquals(9, s.unlockedCount())
    }

    @Test
    fun starGate_grandfather_neverRelocks() {
        // Pre-update user: legacy rank 4 + 3000 XP (title 6) had
        // emilia (legacy 4), nephis/gta (title 6) etc. unlocked.
        val prefs = InMemoryRankPrefs()
        val s = RankService(prefs)
        s.recordProgress(25)
        prefs.setString(XpStore.TOTAL_XP_KEY, "3000")
        s.ensureGrandfathered()
        assertTrue(s.isGrandfathered("emilia"))
        assertTrue(s.isUnlocked(CharacterThemes.find("emilia")!!))
        // Even if XP somehow read back lower, grandfather holds.
        prefs.setString(XpStore.TOTAL_XP_KEY, "0")
        assertTrue(s.isUnlocked(CharacterThemes.find("emilia")!!))
        // Themes not earned before stay locked at 0 XP.
        assertFalse(s.isUnlocked(CharacterThemes.find("echidna")!!))
    }

    @Test
    fun starGate_legacyRankAlone_noLongerUnlocks() {
        val prefs = InMemoryRankPrefs()
        val s = RankService(prefs)
        s.ensureGrandfathered()
        s.recordProgress(80) // legacy rank 6, zero XP
        assertEquals(6, s.maxRank)
        assertFalse(s.isUnlocked(CharacterThemes.find("tsugi")!!))
        assertFalse(s.isUnlocked(CharacterThemes.find("ram")!!))
    }

    @Test
    fun starGate_secretStillWorks_andStepUnlocks() {
        val prefs = InMemoryRankPrefs()
        val s = RankService(prefs)
        s.ensureGrandfathered()
        val throne = CharacterThemes.find("throne")!!
        assertFalse(s.isUnlocked(throne))
        s.secretUnlock("throne")
        assertTrue(s.isUnlocked(throne))
        // Reif's step (title 14 star 3) = 45,000 XP.
        assertEquals(45_000, XpRank.xpForStep(14, 3))
        prefs.setString(XpStore.TOTAL_XP_KEY, "44999")
        assertFalse(s.isUnlocked(CharacterThemes.find("reif")!!))
        prefs.setString(XpStore.TOTAL_XP_KEY, "45000")
        assertTrue(s.isUnlocked(CharacterThemes.find("reif")!!))
    }

    @Test
    fun starGate_newThemes_grandfatheredOnlyByOldStep() {
        // Upstream 07f935c themes arrived AFTER the star gate: the
        // old gates never unlocked them. The 75-step migration
        // grandfathers exactly those whose OLD 60-step threshold
        // the XP had crossed (never relock), and no others —
        // mirrored rank/xpTitle alone captures nothing.
        val prefs = InMemoryRankPrefs()
        val s = RankService(prefs)
        s.recordProgress(80) // legacy rank 6
        prefs.setString(XpStore.TOTAL_XP_KEY, "8000")
        // The one-time migrations (star gate + step-75), as run on
        // first contact — grandfatherLegacyUnlocks alone no longer
        // captures old-step earnings (see restore-bypass test).
        s.ensureGrandfathered()
        // Legacy themes the old gates had opened are captured…
        assertTrue(s.isGrandfathered("emilia"))
        assertTrue(s.isGrandfathered("sunless"))
        // …new themes at/below their old threshold too (vincent
        // old 7,400 <= 8,000), but not ones above it (shinobu
        // old 23,400), however high the legacy rank is.
        val newIds = CharacterThemes.All.map { it.id } -
            CharacterThemes.PreStarGateThemeIds
        assertEquals(29, newIds.size)
        for (id in newIds) {
            val oldNeed = RankService.LegacyStepXp.getValue(id)
            assertEquals(
                "$id grandfathered", oldNeed <= 8000, s.isGrandfathered(id)
            )
        }
        assertTrue(s.isUnlocked(CharacterThemes.find("vincent")!!))
        assertFalse(s.isUnlocked(CharacterThemes.find("shinobu")!!))
        // Secret code still opens a new theme.
        s.secretUnlock("shinobu")
        assertTrue(s.isUnlocked(CharacterThemes.find("shinobu")!!))
    }

    @Test
    fun grandfatherLegacyUnlocks_afterStep75Latch_noLegacyStepBypass() {
        // Backup-restore path: the step-75 latch already ran on
        // this device, then a restore calls
        // grandfatherLegacyUnlocks with restored XP (8,000) above
        // vincent's OLD 60-step threshold (7,400). It must not
        // re-grandfather by the superseded table — the backup's
        // own grandfathered set is what travels.
        val prefs = InMemoryRankPrefs()
        val s = RankService(prefs)
        prefs.setString(RankService.STEP75_KEY, "1")
        prefs.setString(RankService.STAR_GATE_KEY, "1")
        prefs.setString(XpStore.TOTAL_XP_KEY, "8000")
        s.grandfatherLegacyUnlocks()
        assertFalse(s.isGrandfathered("vincent"))
        // ensureGrandfathered must not re-run the latched step-75
        // migration either.
        s.ensureGrandfathered()
        assertFalse(s.isGrandfathered("vincent"))
    }

    @Test
    fun step75_latch_persistsInPrefs() {
        // The latch is a plain prefs value the bridge now persists
        // (PrefsStore.STEP75_MIGRATED): after the migration it
        // reads "1" and a later XP drop/rise never re-captures.
        val prefs = InMemoryRankPrefs()
        val s = RankService(prefs)
        prefs.setString(XpStore.TOTAL_XP_KEY, "2000")
        s.ensureGrandfathered()
        assertEquals("1", prefs.getString(RankService.STEP75_KEY, "0"))
        assertTrue(s.isGrandfathered("ram")) // old 1,350 crossed
        assertFalse(s.isGrandfathered("vincent")) // old 7,400 not
        // XP later crosses vincent's old threshold: no re-capture.
        prefs.setString(XpStore.TOTAL_XP_KEY, "8000")
        s.ensureGrandfathered()
        assertFalse(s.isGrandfathered("vincent"))
    }

    @Test
    fun starGate_beforeMigration_newThemesUseStarRule() {
        // Pre-migration frames: legacy themes answer by the old
        // rule, post-star-gate themes already by step/secret —
        // a high legacy rank must not flash them unlocked.
        val s = service()
        s.recordProgress(80)
        assertFalse(s.starGateMigrated)
        assertTrue(s.isUnlocked(CharacterThemes.find("emilia")!!))
        assertFalse(s.isUnlocked(CharacterThemes.find("hitagi")!!))
        assertFalse(s.isUnlocked(CharacterThemes.find("candle")!!))
    }

    @Test
    fun starGate_freshUnlocks_crossedStepsOnly() {
        // Celebration feed: steps crossed in (celebrated, total],
        // step order, secret/grandfathered excluded. Crossing
        // 750 -> 1500 crosses sodachi (760), kanbaru (880), todd
        // (1000), aldebaran (1200), yotsugi (1400).
        val prefs = InMemoryRankPrefs()
        val s = RankService(prefs)
        s.ensureGrandfathered()
        s.secretUnlock("kanbaru")
        assertEquals(
            listOf("sodachi", "todd", "aldebaran", "yotsugi"),
            s.freshStarUnlocks(750, 1500).map { it.id }
        )
        assertTrue(s.freshStarUnlocks(1500, 1500).isEmpty())
    }

    @Test
    fun step75_earnedUnderOldTable_neverRelocks() {
        // 2,000 XP had earned kai (old 1,050) and ram (old 1,350)
        // under the 60-step table; both sit higher now (kai 1,800
        // still crossed, ram 2,300 not) — ram must stay unlocked
        // via the step-75 grandfather capture, even if XP later
        // reads back lower.
        val prefs = InMemoryRankPrefs()
        val s = RankService(prefs)
        prefs.setString(XpStore.TOTAL_XP_KEY, "2000")
        s.ensureGrandfathered()
        assertTrue(s.isGrandfathered("ram"))
        assertTrue(s.isUnlocked(CharacterThemes.find("ram")!!))
        assertTrue(s.isGrandfathered("natsumi")) // old 1,800 crossed
        prefs.setString(XpStore.TOTAL_XP_KEY, "0")
        assertTrue(s.isUnlocked(CharacterThemes.find("ram")!!))
        // Above the old threshold but below the new one stays
        // locked when never earned: shinobu old 23,400.
        assertFalse(s.isUnlocked(CharacterThemes.find("shinobu")!!))
    }

    @Test
    fun starGate_beforeMigration_oldRuleAnswers() {
        // First frames after update, before the migration point:
        // old gates answer so nothing flickers locked.
        val s = service()
        s.recordProgress(25)
        assertFalse(s.starGateMigrated)
        assertTrue(s.isUnlocked(CharacterThemes.find("emilia")!!))
    }
}
