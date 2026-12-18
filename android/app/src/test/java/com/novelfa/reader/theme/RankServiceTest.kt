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
        // Kai's step is title 2 star 1 = 100 XP. At 100 XP the
        // star steps at or below it are subaru (0), candle (5),
        // aurora (10), petra (15), mayoi (20), sodachi (25),
        // kanbaru (40), todd (55), aldebaran (70), yotsugi (85)
        // and kai (100) — plus the echidna secret = 12.
        prefs.setString(XpStore.TOTAL_XP_KEY, "100")
        assertTrue(s.isUnlocked(CharacterThemes.find("kai")!!))
        assertFalse(s.isUnlocked(CharacterThemes.find("ram")!!))
        assertEquals(12, s.unlockedCount())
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
        // Reif's step (title 11 star 2) = 27000 + 2000 XP.
        assertEquals(29_000, XpRank.xpForStep(11, 2))
        prefs.setString(XpStore.TOTAL_XP_KEY, "28999")
        assertFalse(s.isUnlocked(CharacterThemes.find("reif")!!))
        prefs.setString(XpStore.TOTAL_XP_KEY, "29000")
        assertTrue(s.isUnlocked(CharacterThemes.find("reif")!!))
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
