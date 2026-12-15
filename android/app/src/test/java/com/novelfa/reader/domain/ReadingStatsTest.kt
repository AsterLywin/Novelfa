package com.novelfa.reader.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReadingStatsTest {
    private val today = "2026-12-15"
    private val hist = mapOf(
        "2026-12-09" to 3600, // 60m
        "2026-12-13" to 1800, // 30m
        "2026-12-14" to 2700, // 45m
        "2026-12-15" to 900   // 15m
    )

    @Test fun weekTotalAndAverage() {
        assertEquals(150, ReadingStats.weekTotalMinutes(hist, today))
        assertEquals(21, ReadingStats.weekAverageMinutes(hist, today))
    }

    @Test fun lastDaysOldestFirst() {
        val week = ReadingStats.lastDaysMinutes(hist, today, 7)
        assertEquals(7, week.size)
        assertEquals("2026-12-09" to 60, week.first())
        assertEquals(today to 15, week.last())
        assertEquals(0, week[1].second)
    }

    @Test fun streakCountsBackFromToday() {
        assertEquals(3, ReadingStats.streakDays(hist, today))
        // Today not started: streak still counts through yesterday.
        assertEquals(2, ReadingStats.streakDays(hist - today, today))
        assertEquals(0, ReadingStats.streakDays(emptyMap(), today))
    }

    @Test fun bestDayAndParseSerialize() {
        assertEquals("2026-12-09" to 60, ReadingStats.bestDay(hist))
        assertNull(ReadingStats.bestDay(emptyMap()))
        assertEquals(hist, ReadingStats.parse(ReadingStats.serialize(hist)))
        assertEquals(emptyMap<String, Int>(), ReadingStats.parse("junk,2026-12-15:x"))
    }

    @Test fun addPrunesOldAndCaps() {
        val old = mapOf("2026-01-01" to 600, today to 86_000)
        val out = ReadingStats.add(old, today, 3600)
        assertEquals(setOf(today), out.keys)
        assertEquals(86_400, out[today])
    }
}
