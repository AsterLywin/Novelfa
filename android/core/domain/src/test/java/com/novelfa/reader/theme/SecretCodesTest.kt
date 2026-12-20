package com.novelfa.reader.theme

import com.novelfa.reader.domain.CharacterThemes
import com.novelfa.reader.domain.RankService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Secret theme codes (2026-11-25): the six d2850b8b codes for the
 * three new themes were never ported — Android carried only the old
 * five — and a code for an already-unlocked theme silently died in
 * handleQuery's `!isUnlocked` guard, so only PEIDE (reif, the one
 * theme no rank/XP gate can ever pre-unlock) visibly worked. The
 * table below pins upstream parity; the matcher pins the
 * TrackSecretKeys matching rule.
 */
class SecretCodesTest {

    @Test
    fun table_matchesUpstream_d2850b8b() {
        // Verbatim from upstream MainWindow.secretThemeCodes after
        // d2850b8b, same order.
        assertEquals(
            listOf(
                "BEAKO" to "beatrice",
                "OTTO" to "otto",
                "VICE" to "gta",
                "GTA" to "gta",
                "JULIUS" to "julius",
                "JUKULIUS" to "julius",
                "JUUKULIUS" to "julius",
                "EMT" to "emilia",
                "TEA" to "echidna",
                "TSUGI" to "tsugi",
                "PEIDE" to "reif",
                "SUNNY" to "sunless",
                "MONGREL" to "mongrel",
                "THRONE" to "throne",
                "NEPHIS" to "nephis",
                "CASSIE" to "cassie",
                "EFFIE" to "effie",
                "KAI" to "kai",
                "AURORA" to "aurora",
                "CANDLE" to "candle",
                "SHAULA" to "shaula",
                "VINCENT" to "vincent",
                "TODD" to "todd",
                "PRISCILLA" to "priscilla",
                "ALDEBARAN" to "aldebaran",
                "CECILUS" to "cecilus",
                "PETRA" to "petra",
                "GARFIEL" to "garfiel",
                "ROSWAAL" to "roswaal",
                "REID" to "reid",
                "VOLCANICA" to "volcanica",
                "SATELLA" to "satella",
                "NATSUMI" to "natsumi",
                "ANASTASIA" to "anastasia",
                "NADEKO" to "nadeko",
                "ARARAGI" to "araragi",
                "HITAGI" to "hitagi",
                "HANEKAWA" to "hanekawa",
                "ONONOKI" to "yotsugi",
                "KAIKI" to "kaiki",
                "SHINOBU" to "shinobu",
                "MEME" to "meme",
                "OUGI" to "ougi",
                "MEDUSA" to "nadeko_medusa",
                "SODACHI" to "sodachi",
                "MAYOI" to "mayoi",
                "KANBARU" to "kanbaru",
                "ANA" to "anastasia",
                "NADE" to "nadeko",
                "NADE" to "nadeko_medusa"
            ),
            CharacterThemes.SecretCodes
        )
    }

    @Test
    fun everyCodeTargetExists() {
        for ((_, themeId) in CharacterThemes.SecretCodes) {
            assertTrue(
                "no theme for code target $themeId",
                CharacterThemes.find(themeId) != null
            )
        }
    }

    @Test
    fun newThemesHaveCodes() {
        val targets = CharacterThemes.SecretCodes.map { it.second }.toSet()
        assertTrue(targets.contains("otto"))
        assertTrue(targets.contains("julius"))
        assertTrue(targets.contains("gta"))
    }

    @Test
    fun codesAreUppercaseAscii_noSuffixCollisions() {
        val codes = CharacterThemes.SecretCodes.map { it.first }
        for (code in codes) {
            assertTrue(code.all { it in 'A'..'Z' })
        }
        for (a in codes) {
            for (b in codes) {
                if (a != b) assertFalse("code $a is a suffix of $b", b.endsWith(a))
            }
        }
    }

    @Test
    fun matcher_matchesKnownCodes() {
        assertEquals("beatrice", CharacterThemes.matchSecretCodes("BEAKO")?.second?.first())
        assertEquals("beatrice", CharacterThemes.matchSecretCodes("beako")?.second?.first())
        assertEquals("beatrice", CharacterThemes.matchSecretCodes("xxBEAKO")?.second?.first())
        assertEquals("emilia", CharacterThemes.matchSecretCodes("EMT")?.second?.first())
        assertEquals("echidna", CharacterThemes.matchSecretCodes("xTEA")?.second?.first())
        assertEquals("tsugi", CharacterThemes.matchSecretCodes("TSUGI")?.second?.first())
        assertEquals("reif", CharacterThemes.matchSecretCodes("PEIDE")?.second?.first())
    }

    @Test
    fun matcher_matchesNewCodes() {
        assertEquals("otto", CharacterThemes.matchSecretCodes("OTTO")?.second?.first())
        assertEquals("otto", CharacterThemes.matchSecretCodes("otto")?.second?.first())
        assertEquals("gta", CharacterThemes.matchSecretCodes("VICE")?.second?.first())
        assertEquals("gta", CharacterThemes.matchSecretCodes("GTA")?.second?.first())
        assertEquals("julius", CharacterThemes.matchSecretCodes("JULIUS")?.second?.first())
        assertEquals("julius", CharacterThemes.matchSecretCodes("JUKULIUS")?.second?.first())
        assertEquals("julius", CharacterThemes.matchSecretCodes("juukulius")?.second?.first())
    }

    @Test
    fun matcher_matchesUpstream07f935cCodes() {
        assertEquals("satella", CharacterThemes.matchSecretCodes("SATELLA")?.second?.first())
        assertEquals("shinobu", CharacterThemes.matchSecretCodes("shinobu")?.second?.first())
        assertEquals("nadeko_medusa", CharacterThemes.matchSecretCodes("MEDUSA")?.second?.first())
        assertEquals("nadeko", CharacterThemes.matchSecretCodes("NADEKO")?.second?.first())
        assertEquals("kaiki", CharacterThemes.matchSecretCodes("KAIKI")?.second?.first())
        // KAI (kai) must not shadow KAIKI, nor the reverse.
        assertEquals("kai", CharacterThemes.matchSecretCodes("KAI")?.second?.first())
        assertEquals("aurora", CharacterThemes.matchSecretCodes("AURORA")?.second?.first())
        assertEquals("candle", CharacterThemes.matchSecretCodes("CANDLE")?.second?.first())
    }

    @Test
    fun matcher_asterShortCodes_anaAndNade() {
        // ANA opens Anastasia Hoshin; the long code stays an alias.
        assertEquals("anastasia", CharacterThemes.matchSecretCodes("Ana")?.second?.first())
        assertEquals("anastasia", CharacterThemes.matchSecretCodes("ANASTASIA")?.second?.first())
        assertEquals(
            listOf("anastasia"),
            CharacterThemes.matchSecretCodes("ana")?.second
        )
        // NADE opens BOTH Nadeko themes with one code.
        assertEquals(
            listOf("nadeko", "nadeko_medusa"),
            CharacterThemes.matchSecretCodes("Nade")?.second
        )
        // Short codes match only as the WHOLE trailing run:
        // a prefix glued to the code is not the code.
        assertNull(CharacterThemes.matchSecretCodes("xxNADE"))
        assertNull(CharacterThemes.matchSecretCodes("xxANA"))
        // After a separator the run is exactly the code again.
        assertEquals("NADE", CharacterThemes.matchSecretCodes("xx NADE")?.first)
        assertEquals("ANA", CharacterThemes.matchSecretCodes("123ana")?.first)
        // Long aliases still open only their own theme.
        assertEquals(
            listOf("nadeko"),
            CharacterThemes.matchSecretCodes("NADEKO")?.second
        )
        assertEquals(
            listOf("nadeko_medusa"),
            CharacterThemes.matchSecretCodes("MEDUSA")?.second
        )
    }

    @Test
    fun matcher_shortCodes_doNotMatchOrdinaryWords() {
        // ANA/NADE are ordinary word endings: innocent searches
        // must not unlock Anastasia / the Nadeko themes.
        assertNull(CharacterThemes.matchSecretCodes("banana"))
        assertNull(CharacterThemes.matchSecretCodes("Banana"))
        assertNull(CharacterThemes.matchSecretCodes("lemonade"))
        assertNull(CharacterThemes.matchSecretCodes("grenade"))
        assertNull(CharacterThemes.matchSecretCodes("anana"))
        // The codes themselves still work, any case.
        assertEquals("ANA", CharacterThemes.matchSecretCodes("ana")?.first)
        assertEquals("NADE", CharacterThemes.matchSecretCodes("nade")?.first)
        // Long codes keep suffix matching.
        assertEquals(
            listOf("anastasia"),
            CharacterThemes.matchSecretCodes("xxANASTASIA")?.second
        )
        assertEquals(
            listOf("beatrice"),
            CharacterThemes.matchSecretCodes("xxBEAKO")?.second
        )
    }

    @Test
    fun matcher_noMatch() {
        assertNull(CharacterThemes.matchSecretCodes("hello"))
        assertNull(CharacterThemes.matchSecretCodes(""))
        // Trailing run is "time", not "TEA".
        assertNull(CharacterThemes.matchSecretCodes("tea time"))
        // Punctuation breaks the trailing letter run.
        assertNull(CharacterThemes.matchSecretCodes("BEAKO!"))
        assertNull(CharacterThemes.matchSecretCodes("123"))
    }

    @Test
    fun secretUnlock_isIdempotent_retypingCodeKeepsUnlock() {
        // The fix re-records the code even when the theme is already
        // unlocked; secretUnlock must stay a no-op the second time.
        val prefs = InMemoryRankPrefs()
        val s = RankService(prefs)
        s.secretUnlock("beatrice")
        s.secretUnlock("beatrice")
        assertTrue(s.isSecretUnlocked("beatrice"))
        assertEquals("beatrice", prefs.getString(RankService.SECRET_KEY, ""))
        assertTrue(s.isUnlocked(CharacterThemes.find("beatrice")!!))
    }

    @Test
    fun secretUnlock_recordsCodeForRankUnlockedTheme() {
        // A theme the rank gate already opened still gets its secret
        // recorded when its code is typed (handleQuery calls
        // secretUnlock unconditionally now).
        val prefs = InMemoryRankPrefs()
        val s = RankService(prefs)
        s.maxRank = 6
        assertTrue(s.isUnlocked(CharacterThemes.find("beatrice")!!))
        assertFalse(s.isSecretUnlocked("beatrice"))
        s.secretUnlock("beatrice")
        assertTrue(s.isSecretUnlocked("beatrice"))
        assertTrue(s.isUnlocked(CharacterThemes.find("beatrice")!!))
    }
}
