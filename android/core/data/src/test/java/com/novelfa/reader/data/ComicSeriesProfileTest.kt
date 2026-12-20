package com.novelfa.reader.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Koma per-series profiles: series key + JSON codec. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ComicSeriesProfileTest {

    @Test
    fun seriesKey_collectionWins() {
        assertEquals(
            "solo leveling",
            comicSeriesKey("Solo Leveling", "Whatever Ch. 12")
        )
        assertEquals(
            "solo leveling ch. 12".replace(" ch. 12", ""),
            comicSeriesKey(null, "Solo Leveling Ch. 12")
        )
    }

    @Test
    fun seriesKey_stripsChapterAndVolume() {
        val expected = "solo leveling"
        assertEquals(expected, comicSeriesKey(null, "Solo Leveling Chapter 12"))
        assertEquals(expected, comicSeriesKey(null, "Solo Leveling Vol. 2 Ch. 12"))
        assertEquals(expected, comicSeriesKey(null, "Solo_Leveling - 12"))
        assertEquals(expected, comicSeriesKey(null, "Solo Leveling #12.5"))
        assertEquals(expected, comicSeriesKey(null, "Solo Leveling فصل ۱۳"))
        assertEquals(
            comicSeriesKey(null, "Solo Leveling Ch. 1"),
            comicSeriesKey(null, "Solo Leveling Ch. 99")
        )
    }

    @Test
    fun seriesKey_keepsNumberOnlyTitle() {
        assertEquals("1984", comicSeriesKey(null, "1984"))
        assertEquals("one piece", comicSeriesKey("  ", "One Piece"))
    }

    @Test
    fun codec_roundTrip() {
        val profile = ComicSeriesProfile(
            mode = "continuous",
            directionRtl = false,
            fitMode = "height",
            pageGap = 12,
            maxContentWidth = 800,
            defaultZoom = 150,
            filterGray = true,
            filterContrast = false,
            filterInvert = true,
            dualPage = true
        )
        val decoded = decodeComicSeriesProfiles(
            encodeComicSeriesProfiles(mapOf("solo leveling" to profile))
        )
        assertEquals(profile, decoded["solo leveling"])
    }

    @Test
    fun codec_tolerantOfGarbage() {
        assertTrue(decodeComicSeriesProfiles("").isEmpty())
        assertTrue(decodeComicSeriesProfiles("not json").isEmpty())
        assertTrue(decodeComicSeriesProfiles("{}").isEmpty())
    }
}
