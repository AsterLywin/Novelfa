package com.novelfa.reader.domain

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** Per-day reading seconds, keyed "yyyy-MM-dd" (local). Pure helpers. */
object ReadingStats {
    const val KEEP_DAYS = 90

    fun serialize(history: Map<String, Int>): String =
        history.entries.sortedBy { it.key }.joinToString(",") { "${it.key}:${it.value}" }

    fun parse(raw: String?): Map<String, Int> {
        if (raw.isNullOrBlank()) return emptyMap()
        val out = mutableMapOf<String, Int>()
        for (part in raw.split(',')) {
            val i = part.lastIndexOf(':')
            if (i <= 0) continue
            val sec = part.substring(i + 1).toIntOrNull() ?: continue
            val date = part.substring(0, i)
            if (sec > 0 && date.length == 10) out[date] = sec.coerceIn(0, 86_400)
        }
        return out
    }

    fun dateKey(cal: Calendar): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)

    /** Add [deltaSec] to [todayKey], prune older than KEEP_DAYS before it. */
    fun add(history: Map<String, Int>, todayKey: String, deltaSec: Int): Map<String, Int> {
        val cutoff = shiftKey(todayKey, -(KEEP_DAYS - 1))
        val out = history.filterKeys { it >= cutoff }.toMutableMap()
        out[todayKey] = minOf(86_400, (out[todayKey] ?: 0) + deltaSec)
        return out
    }

    fun shiftKey(key: String, days: Int): String {
        val cal = Calendar.getInstance()
        cal.time = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(key)!!
        cal.add(Calendar.DAY_OF_YEAR, days)
        return dateKey(cal)
    }

    /** Minutes for the last [n] days ending [todayKey], oldest first. */
    fun lastDaysMinutes(history: Map<String, Int>, todayKey: String, n: Int): List<Pair<String, Int>> =
        (n - 1 downTo 0).map { back ->
            val k = shiftKey(todayKey, -back)
            k to ((history[k] ?: 0) / 60)
        }

    /** Persian calendar week containing [todayKey]: Saturday first
     *  through Friday, minutes per day (future days read history,
     *  normally 0). English UI keeps the rolling last-7-days. */
    fun persianWeekMinutes(history: Map<String, Int>, todayKey: String): List<Pair<String, Int>> {
        val cal = Calendar.getInstance()
        cal.time = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(todayKey)!!
        // Calendar.SATURDAY=7; days since Saturday:
        val sinceSat = (cal.get(Calendar.DAY_OF_WEEK) - Calendar.SATURDAY + 7) % 7
        val saturday = shiftKey(todayKey, -sinceSat)
        return (0..6).map { i ->
            val k = shiftKey(saturday, i)
            k to ((history[k] ?: 0) / 60)
        }
    }

    fun weekTotalMinutes(history: Map<String, Int>, todayKey: String): Int =
        lastDaysMinutes(history, todayKey, 7).sumOf { it.second }

    fun weekAverageMinutes(history: Map<String, Int>, todayKey: String): Int =
        weekTotalMinutes(history, todayKey) / 7

    /** Consecutive days with >0 reading ending today (or yesterday if
     *  today not started yet, so the streak doesn't look broken). */
    fun streakDays(history: Map<String, Int>, todayKey: String): Int {
        var k = if ((history[todayKey] ?: 0) > 0) todayKey else shiftKey(todayKey, -1)
        var streak = 0
        while ((history[k] ?: 0) > 0) { streak++; k = shiftKey(k, -1) }
        return streak
    }

    fun bestDay(history: Map<String, Int>): Pair<String, Int>? =
        history.maxByOrNull { it.value }?.let { it.key to it.value / 60 }
}
