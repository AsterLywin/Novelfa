package com.novelfa.reader.theme

import com.novelfa.reader.domain.CharacterThemes
import com.novelfa.reader.domain.ThemePalette
import com.novelfa.reader.domain.XpRank
import com.novelfa.reader.reader.ReaderViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Task 7 RED: static reader themes (MainWindow.xaml.cs:99-107) +
 * character pages (BuildCharacterPages, MainWindow.xaml.cs:112-121).
 */
class ThemesTest {

    @Test
    fun dark_hexExact() {
        val d = Themes.DARK
        assertEquals("dark", d.key)
        assertEquals("#1C1A2A", d.bg)
        assertEquals("#E4E1F0", d.text)
        assertEquals("#A78BFA", d.thumb)
        assertEquals("#1C1A29", d.track)
        assertEquals("#2A2838", d.divider)
        assertTrue(d.isDark)
    }

    @Test
    fun static_count6_withExactHex() {
        assertEquals(6, Themes.ALL.size)
        val byKey = Themes.ALL.associateBy { it.key }
        assertEquals(setOf("dark", "white", "cream", "black", "gray", "green"), byKey.keys)

        val white = byKey.getValue("white")
        assertEquals("#FFFFFF", white.bg)
        assertEquals("#000000", white.text)
        assertEquals("#C0C0C0", white.thumb)
        assertEquals("#F0F0F0", white.track)
        assertEquals("#EEEEEE", white.divider)
        assertFalse(white.isDark)

        val cream = byKey.getValue("cream")
        assertEquals("#F4ECD8", cream.bg)
        assertEquals("#3B2F1E", cream.text)
        assertEquals("#C9B48A", cream.thumb)
        assertEquals("#EADFC4", cream.track)
        assertEquals("#D9CCAA", cream.divider)
        assertFalse(cream.isDark)

        val black = byKey.getValue("black")
        assertEquals("#000000", black.bg)
        assertEquals("#C8C8C8", black.text)
        assertEquals("#555555", black.thumb)
        assertEquals("#111111", black.track)
        assertEquals("#222222", black.divider)
        assertTrue(black.isDark)

        val gray = byKey.getValue("gray")
        assertEquals("#2F3237", gray.bg)
        assertEquals("#E0E0E0", gray.text)
        assertEquals("#7A7F87", gray.thumb)
        assertEquals("#26282C", gray.track)
        assertEquals("#41454B", gray.divider)
        assertTrue(gray.isDark)

        val green = byKey.getValue("green")
        assertEquals("#DCE8D5", green.bg)
        assertEquals("#1F2D1F", green.text)
        assertEquals("#9DB594", green.thumb)
        assertEquals("#CFDDC7", green.track)
        assertEquals("#BCCFB2", green.divider)
        assertFalse(green.isDark)
    }

    @Test
    fun characterPages_size94() {
        // 47 character themes (18 pre-07f935c + 29 upstream
        // 07f935c) x night + day.
        assertEquals(94, characterPages().size)
    }

    @Test
    fun newThemes_upstream_d2850b8b() {
        val otto = CharacterThemes.find("otto")!!
        assertEquals(3, otto.requiredRank)
        assertEquals(4, otto.xpTitle)
        assertEquals("coins", otto.particle)
        assertEquals("#1B2114", otto.dark.card)
        val julius = CharacterThemes.find("julius")!!
        assertEquals(99, julius.requiredRank)
        assertEquals(7, julius.xpTitle)
        assertEquals("orbs", julius.particle)
        assertEquals("#161A40", julius.dark.card)
        val gta = CharacterThemes.find("gta")!!
        assertEquals(4, gta.requiredRank)
        assertEquals(6, gta.xpTitle)
        assertEquals("sparkles", gta.particle)
        assertEquals("#230F3D", gta.dark.card)
        assertEquals("rz.otto.night", otto.pageKeyNight)
        assertEquals("rz.gta.day", gta.pageKeyDay)
    }

    @Test
    fun categories_rezeroAndOther_inDisplayOrder() {
        // Nothing unlocked: secret-only reif/julius stay hidden,
        // the rest keep Aster's category order.
        val locked = CharacterThemes.visibleByCategory { false }
        assertEquals(
            listOf("rezero", "shadowslave", "monogatari", "other"),
            locked.map { it.first }
        )
        // Shadow Slave: secret-only throne hidden until unlocked.
        assertEquals(
            listOf("sunless", "mongrel", "nephis", "cassie", "effie", "kai"),
            locked[1].second.map { it.id }
        )
        assertEquals(
            listOf(
                "subaru", "ram", "rem", "echidna", "beatrice",
                "tsugi", "emilia", "otto",
                "shaula", "vincent", "todd", "priscilla", "aldebaran",
                "cecilus", "petra", "garfiel", "roswaal", "reid",
                "volcanica", "satella", "natsumi", "anastasia"
            ),
            locked[0].second.map { it.id }
        )
        // Monogatari (upstream 07f935c): none secret-only, all
        // visible while locked, upstream order.
        assertEquals(
            listOf(
                "nadeko", "araragi", "hitagi", "hanekawa", "yotsugi",
                "kaiki", "shinobu", "meme", "ougi", "nadeko_medusa",
                "sodachi", "mayoi", "kanbaru"
            ),
            locked[2].second.map { it.id }
        )
        assertEquals(
            listOf("gta", "aurora", "candle"),
            locked[3].second.map { it.id }
        )
        // Everything unlocked: reif and julius join Re:Zero in place.
        val all = CharacterThemes.visibleByCategory { true }
        assertEquals(
            listOf(
                "subaru", "ram", "rem", "echidna", "beatrice",
                "tsugi", "reif", "emilia", "otto", "julius",
                "shaula", "vincent", "todd", "priscilla", "aldebaran",
                "cecilus", "petra", "garfiel", "roswaal", "reid",
                "volcanica", "satella", "natsumi", "anastasia"
            ),
            all[0].second.map { it.id }
        )
        assertEquals(
            listOf(
                "sunless", "mongrel", "throne", "nephis", "cassie",
                "effie", "kai"
            ),
            all[1].second.map { it.id }
        )
        assertEquals(
            CharacterThemes.All.map { it.id }.toSet(),
            all.flatMap { it.second }.map { it.id }.toSet()
        )
    }

    @Test
    fun newThemes_upstream_07f935c() {
        // 29 new themes, none secret-only (upstream rank 0), but
        // none grandfather-eligible at 0 XP either: requiredRank
        // and xpTitle mirror the star step, never 0.
        val newIds = listOf(
            "aurora", "candle", "shaula", "vincent", "todd",
            "priscilla", "aldebaran", "cecilus", "petra", "garfiel",
            "roswaal", "reid", "volcanica", "satella", "natsumi",
            "anastasia", "nadeko", "araragi", "hitagi", "hanekawa",
            "yotsugi", "kaiki", "shinobu", "meme", "ougi",
            "nadeko_medusa", "sodachi", "mayoi", "kanbaru"
        )
        assertEquals(47, CharacterThemes.All.size)
        for (id in newIds) {
            val theme = CharacterThemes.find(id)!!
            assertFalse("$id secret-only", theme.secretOnly)
            assertTrue("$id rank 0", theme.requiredRank >= 1)
            assertTrue("$id xpTitle 0", theme.xpTitle >= 1)
            // Upstream emblems ported verbatim (07f935c emblemData).
            assertTrue("$id emblem missing", theme.emblemData.isNotBlank())
        }
        val satella = CharacterThemes.find("satella")!!
        assertEquals("unseen_shadows", satella.particle)
        assertEquals(9 to 3, satella.stepTitle to satella.stepStar)
        val shinobu = CharacterThemes.find("shinobu")!!
        assertEquals("kissshot_blood", shinobu.particle)
        assertEquals(8 to 4, shinobu.stepTitle to shinobu.stepStar)
        // General themes sit on the earliest empty steps.
        assertEquals(5, XpRank.xpForStep(
            CharacterThemes.find("candle")!!.stepTitle,
            CharacterThemes.find("candle")!!.stepStar
        ))
        assertEquals("orbs", CharacterThemes.find("aurora")!!.particle)
        assertEquals("sparkles", CharacterThemes.find("candle")!!.particle)
    }

    @Test
    fun starGate_everyThemeUniqueStep() {
        // Aster 2026-12-17: one theme per step, never two.
        val steps = CharacterThemes.All.map { it.stepTitle to it.stepStar }
        // 47 of the 60 steps carry a theme (18 + 29 upstream).
        assertEquals(47, steps.size)
        assertEquals(steps.size, steps.toSet().size)
        assertTrue(steps.all { (t, st) -> t in 0..11 && st in 1..5 })
        // Free default at step 0; secret themes late and unique.
        assertEquals(0 to 1, CharacterThemes.find("subaru")!!.let {
            it.stepTitle to it.stepStar
        })
        assertEquals(11 to 5, CharacterThemes.find("throne")!!.let {
            it.stepTitle to it.stepStar
        })
        // Thresholds strictly increase with step index.
        val byStep = CharacterThemes.All.sortedBy { it.stepIndex }
        val needs = byStep.map { XpRank.xpForStep(it.stepTitle, it.stepStar) }
        assertEquals(needs.sorted(), needs)
        assertEquals(needs.size, needs.toSet().size)
        assertEquals(0, needs.first())
        assertEquals(35_000, needs.last())
    }

    @Test
    fun pageKey_format() {
        val subaru = CharacterThemes.find("subaru")!!
        assertEquals("rz.subaru.night", subaru.pageKeyNight)
        assertEquals("rz.subaru.day", subaru.pageKeyDay)
        val echidna = CharacterThemes.find("echidna")!!
        assertEquals("rz.echidna.night", echidna.pageKeyNight)
        assertEquals("rz.echidna.day", echidna.pageKeyDay)
    }

    @Test
    fun subaru_night_exactMapping() {
        // night=(key, dark.card, dark.text, dark.accent, dark.sidebar, dark.border, isDark=true)
        val night = characterPages().first { it.key == "rz.subaru.night" }
        assertEquals("#17231D", night.bg)
        assertEquals("#E8F0EA", night.text)
        assertEquals("#FF8A3D", night.thumb)
        assertEquals("#111A16", night.track)
        assertEquals("#26382F", night.divider)
        assertTrue(night.isDark)
    }

    @Test
    fun subaru_day_hero1() {
        // day=(key, light.hero1, light.text, light.accent, light.hover, light.border, isDark=false)
        val day = characterPages().first { it.key == "rz.subaru.day" }
        assertEquals("#EAF6EE", day.bg)
        assertEquals("#14231B", day.text)
        assertEquals("#CC4A08", day.thumb)
        assertEquals("#E9F3EC", day.track)
        assertEquals("#D5E5DA", day.divider)
        assertFalse(day.isDark)
    }

    @Test
    fun accent_7_firstPurple() {
        assertEquals(7, Accent.PRESETS.size)
        assertEquals("بنفش", Accent.PRESETS[0].nameFa)
        assertEquals("#7C3AED", Accent.PRESETS[0].hex)
        assertEquals("#7C3AED", Accent.DEFAULT)
    }

    @Test
    fun themePalette_parse_throwsUnder16() {
        try {
            ThemePalette.parse("#000000 #111111")
            throw AssertionError("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun themeResolve_lockedCharacterPage_fallsBackToDark() {
        // rz.* key with no character theme active falls back to dark.
        val resolved = ReaderViewModel.themeForBook("rz.echidna.night", null, false)
        assertEquals(Themes.DARK, resolved)
    }

    @Test
    fun themeResolve_unlockedCharacterPage_resolves() {
        val resolved = ReaderViewModel.themeForBook("rz.subaru.night", "subaru", false)
        assertEquals("rz.subaru.night", resolved.key)
        assertEquals("#17231D", resolved.bg)
    }

    @Test
    fun themeResolve_staticKey_resolves() {
        assertEquals("#FFFFFF", ReaderViewModel.themeForBook("white", null, false).bg)
    }

    @Test
    fun themeResolve_unknownKey_fallsBackToDark() {
        assertEquals(Themes.DARK, ReaderViewModel.themeForBook("nope", null, false))
    }
}
