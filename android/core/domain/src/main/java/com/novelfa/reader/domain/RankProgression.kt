package com.novelfa.reader.domain

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Rank progression layer on top of [XpRank]: prestige (ascension past
 * the eternity marks), achievements and daily/weekly quests.
 *
 * Pure JVM (no Android imports), like the rest of domain/: the engine
 * only derives values from XP / [ProgressionStats] / quest progress,
 * and persistence goes through the existing sync [RankPrefs] string
 * store via [ProgressionStore]. Awarding the XP these systems pay out
 * is the caller's job ([XpStore.awardBonusXp]); this file never writes
 * TotalXp itself, so the bonus-floor sync stays with the integrator.
 *
 * Reward economy: every achievement tier in [Achievements.All] sums to
 * 1,120 XP over a whole lifetime, and quests pay 27 XP/day +
 * 120 XP/week at most — deliberately modest next to the 50,000-XP
 * throne theme, which reading itself must still earn.
 */

// ---------------------------------------------------------------------
// Prestige
// ---------------------------------------------------------------------

/**
 * Ascension derived from the eternity marks of [XpRank.levelFor]:
 * [level] is the mark count itself (0 before the first mark at
 * 60,000 XP, then 1, 2, … unbounded), while [frameTier] is the coarse
 * 0..4 frame/name step the UI draws — it rises at 1 / 3 / 5 / 10 marks
 * and then stays at 4 however far the level climbs.
 * [xpToNextPrestige] is the XP still needed for the NEXT mark
 * (level + 1), not for the next frame tier.
 */
data class Prestige(
    val level: Int,
    val frameTier: Int,
    val nameFa: String,
    val nameEn: String,
    val xpToNextPrestige: Int
) {
    fun displayName(isEnglish: Boolean): String = if (isEnglish) nameEn else nameFa

    companion object {
        /** Marks at which frame tiers 1..4 begin (tier 0 = no marks). */
        val FRAME_TIER_MARKS: List<Int> = listOf(1, 3, 5, 10)

        private val TierNames: List<Pair<String, String>> = listOf(
            "هنوز صعود نکرده" to "Not Yet Ascended",
            "صعودکننده" to "Ascendant",
            "صعودکننده‌ی ستاره‌ای" to "Star Ascendant",
            "صعودکننده‌ی ابدی" to "Eternal Ascendant",
            "برتر از ابدیت" to "Beyond Eternity"
        )

        fun frameTierFor(marks: Int): Int =
            FRAME_TIER_MARKS.count { marks >= it }

        fun prestigeFor(xp: Int): Prestige {
            val cleanXp = maxOf(0, xp)
            val marks = XpRank.levelFor(cleanXp).eternityMarks
            val tier = frameTierFor(marks)
            val nextMarkXp = XpRank.CAP_XP + (marks + 1) * XpRank.MARK_STEP_XP
            val (nameFa, nameEn) = TierNames[tier]
            return Prestige(
                level = marks,
                frameTier = tier,
                nameFa = nameFa,
                nameEn = nameEn,
                xpToNextPrestige = nextMarkXp - cleanXp
            )
        }
    }
}

/** Top-level shortcut for [Prestige.prestigeFor]. */
fun prestigeFor(xp: Int): Prestige = Prestige.prestigeFor(xp)

// ---------------------------------------------------------------------
// Achievements
// ---------------------------------------------------------------------

/** Snapshot of the lifetime counters achievements are judged on. */
data class ProgressionStats(
    val finishedBooks: Int = 0,
    val streakDays: Int = 0,
    val totalReadingMinutes: Int = 0,
    val librarySize: Int = 0,
    val formatsRead: Int = 0,
    val quotes: Int = 0,
    val highlights: Int = 0
)

enum class Metric { FINISHED, STREAK, MINUTES, LIBRARY, FORMATS, QUOTES, HIGHLIGHTS }

/**
 * One achievement with ascending [tiers] (thresholds on [metric]) and
 * the XP each tier pays ([rewards], same size as [tiers]).
 * [hidden] achievements must be masked by the UI (name and description
 * alike) until unlocked — their descriptions state the secret target.
 */
data class AchievementDef(
    val id: String,
    val nameFa: String,
    val nameEn: String,
    val descFa: String,
    val descEn: String,
    val metric: Metric,
    val tiers: List<Int>,
    val rewards: List<Int>,
    val hidden: Boolean = false
) {
    init {
        require(tiers.isNotEmpty() && tiers.size == rewards.size) {
            "achievement $id: tiers/rewards size mismatch"
        }
        require(tiers.zipWithNext().all { (a, b) -> a < b }) {
            "achievement $id: tiers must ascend"
        }
    }

    fun displayName(isEnglish: Boolean): String = if (isEnglish) nameEn else nameFa
    fun displayDesc(isEnglish: Boolean): String = if (isEnglish) descEn else descFa
}

object Achievements {

    /** One newly reached tier. Persisted id is "defId:tierIndex". */
    data class Unlock(
        val def: AchievementDef,
        val tierIndex: Int,
        val threshold: Int,
        val rewardXp: Int
    ) {
        val id: String get() = "${def.id}:$tierIndex"
    }

    // Reward scale per tier index; hidden single-tier defs pay 50.
    // Lifetime total over All = 1,120 XP (see file header).
    val All: List<AchievementDef> = listOf(
        AchievementDef(
            id = "finished",
            nameFa = "پایان‌بخش", nameEn = "Finisher",
            descFa = "کتاب‌ها را تا پایان بخوان",
            descEn = "Read books through to the end",
            metric = Metric.FINISHED,
            tiers = listOf(1, 5, 10, 25, 60),
            rewards = listOf(5, 15, 40, 100, 250)
        ),
        AchievementDef(
            id = "streak",
            nameFa = "شعله‌ی پیوسته", nameEn = "Steady Flame",
            descFa = "روزهای پیاپی مطالعه کن",
            descEn = "Read on consecutive days",
            metric = Metric.STREAK,
            tiers = listOf(3, 7, 30, 100),
            rewards = listOf(5, 15, 40, 100)
        ),
        AchievementDef(
            id = "minutes",
            nameFa = "زمان‌نگه‌دار", nameEn = "Timekeeper",
            descFa = "زمان مطالعه‌ات را انباشته کن",
            descEn = "Accumulate reading time",
            metric = Metric.MINUTES,
            tiers = listOf(60, 600, 3000, 10000),
            rewards = listOf(5, 15, 40, 100)
        ),
        AchievementDef(
            id = "library",
            nameFa = "کتابخانه‌ساز", nameEn = "Library Builder",
            descFa = "کتابخانه‌ات را بزرگ کن",
            descEn = "Grow your library",
            metric = Metric.LIBRARY,
            tiers = listOf(10, 50, 200),
            rewards = listOf(5, 15, 40)
        ),
        AchievementDef(
            id = "formats",
            nameFa = "جهان‌گرد قالب‌ها", nameEn = "Format Wanderer",
            descFa = "در قالب‌های گوناگون بخوان",
            descEn = "Read across different formats",
            metric = Metric.FORMATS,
            tiers = listOf(3, 5, 7),
            rewards = listOf(5, 15, 40)
        ),
        AchievementDef(
            id = "quotes",
            nameFa = "نقل‌قول‌چین", nameEn = "Quote Gatherer",
            descFa = "نقل‌قول ذخیره کن",
            descEn = "Save quotes",
            metric = Metric.QUOTES,
            tiers = listOf(1, 10, 50),
            rewards = listOf(5, 15, 40)
        ),
        AchievementDef(
            id = "highlights",
            nameFa = "نشانه‌گذار", nameEn = "Highlighter",
            descFa = "بخش‌هایی از متن را برجسته کن",
            descEn = "Highlight passages",
            metric = Metric.HIGHLIGHTS,
            tiers = listOf(1, 25, 100),
            rewards = listOf(5, 15, 40)
        ),
        AchievementDef(
            id = "hidden_finished",
            nameFa = "اسطوره‌ی پایان‌ها", nameEn = "Legend of Endings",
            descFa = "۱۰۰ کتاب را تمام کن",
            descEn = "Finish 100 books",
            metric = Metric.FINISHED,
            tiers = listOf(100),
            rewards = listOf(50),
            hidden = true
        ),
        AchievementDef(
            id = "hidden_streak",
            nameFa = "شعله‌ی یک‌ساله", nameEn = "Year-Long Flame",
            descFa = "۳۶۵ روز پیاپی مطالعه کن",
            descEn = "Read 365 days in a row",
            metric = Metric.STREAK,
            tiers = listOf(365),
            rewards = listOf(50),
            hidden = true
        ),
        AchievementDef(
            id = "hidden_minutes",
            nameFa = "ابدی‌خوان", nameEn = "Eternal Reader",
            descFa = "۳۰۰۰۰ دقیقه مطالعه کن",
            descEn = "Read for 30,000 minutes",
            metric = Metric.MINUTES,
            tiers = listOf(30000),
            rewards = listOf(50),
            hidden = true
        )
    )

    /** Sum of every tier reward in [All] — the lifetime ceiling. */
    val totalRewardXp: Int get() = All.sumOf { it.rewards.sum() }

    fun defById(id: String): AchievementDef? = All.firstOrNull { it.id == id }

    /** The [stats] value an achievement on [metric] is judged by. */
    fun valueFor(metric: Metric, stats: ProgressionStats): Int = when (metric) {
        Metric.FINISHED -> stats.finishedBooks
        Metric.STREAK -> stats.streakDays
        Metric.MINUTES -> stats.totalReadingMinutes
        Metric.LIBRARY -> stats.librarySize
        Metric.FORMATS -> stats.formatsRead
        Metric.QUOTES -> stats.quotes
        Metric.HIGHLIGHTS -> stats.highlights
    }

    /**
     * Tiers [stats] has reached that are not in [unlocked] yet
     * (unlock ids "defId:tierIndex"), in [All] order, tiers ascending.
     * Pure: recording them (and paying the XP) is the caller's job, so
     * evaluating twice against the same [unlocked] repeats the result
     * and evaluating after recording returns nothing for those tiers.
     */
    fun evaluate(stats: ProgressionStats, unlocked: Set<String>): List<Unlock> {
        val out = mutableListOf<Unlock>()
        for (def in All) {
            val value = valueFor(def.metric, stats)
            for ((tierIndex, threshold) in def.tiers.withIndex()) {
                if (value < threshold) break
                if ("${def.id}:$tierIndex" in unlocked) continue
                out += Unlock(def, tierIndex, threshold, def.rewards[tierIndex])
            }
        }
        return out
    }

    /** Reward of a persisted unlock id, or null when it names no tier. */
    fun rewardFor(unlockId: String): Int? {
        val sep = unlockId.lastIndexOf(':')
        if (sep <= 0) return null
        val def = defById(unlockId.substring(0, sep)) ?: return null
        val tierIndex = unlockId.substring(sep + 1).toIntOrNull() ?: return null
        return def.rewards.getOrNull(tierIndex)
    }
}

/** Top-level alias so callers can write plain `Unlock`. */
typealias Unlock = Achievements.Unlock

// ---------------------------------------------------------------------
// Quests
// ---------------------------------------------------------------------

enum class QuestPeriod { DAILY, WEEKLY }

enum class QuestMetric { MINUTES, SECTIONS, QUOTES, READING_DAYS }

data class QuestDef(
    val id: String,
    val period: QuestPeriod,
    val nameFa: String,
    val nameEn: String,
    val target: Int,
    val rewardXp: Int,
    val metric: QuestMetric
) {
    fun displayName(isEnglish: Boolean): String = if (isEnglish) nameEn else nameFa
}

object Quests {

    val All: List<QuestDef> = listOf(
        QuestDef(
            id = "daily_minutes_15", period = QuestPeriod.DAILY,
            nameFa = "مطالعه‌ی روزانه", nameEn = "Daily reading",
            target = 15, rewardXp = 5, metric = QuestMetric.MINUTES
        ),
        QuestDef(
            id = "daily_minutes_45", period = QuestPeriod.DAILY,
            nameFa = "مطالعه‌ی عمیق روزانه", nameEn = "Deep daily reading",
            target = 45, rewardXp = 12, metric = QuestMetric.MINUTES
        ),
        QuestDef(
            id = "daily_sections_3", period = QuestPeriod.DAILY,
            nameFa = "بخش‌های روزانه", nameEn = "Daily sections",
            target = 3, rewardXp = 6, metric = QuestMetric.SECTIONS
        ),
        QuestDef(
            id = "daily_quote_1", period = QuestPeriod.DAILY,
            nameFa = "نقل‌قول روزانه", nameEn = "Daily quote",
            target = 1, rewardXp = 4, metric = QuestMetric.QUOTES
        ),
        QuestDef(
            id = "weekly_minutes_180", period = QuestPeriod.WEEKLY,
            nameFa = "مطالعه‌ی هفتگی", nameEn = "Weekly reading",
            target = 180, rewardXp = 40, metric = QuestMetric.MINUTES
        ),
        QuestDef(
            id = "weekly_sections_15", period = QuestPeriod.WEEKLY,
            nameFa = "بخش‌های هفتگی", nameEn = "Weekly sections",
            target = 15, rewardXp = 35, metric = QuestMetric.SECTIONS
        ),
        QuestDef(
            id = "weekly_reading_days_5", period = QuestPeriod.WEEKLY,
            nameFa = "روزهای مطالعه", nameEn = "Reading days",
            target = 5, rewardXp = 45, metric = QuestMetric.READING_DAYS
        )
    )

    fun defById(id: String): QuestDef? = All.firstOrNull { it.id == id }

    /**
     * The period a claim belongs to: the day itself for DAILY, and for
     * WEEKLY the Saturday opening the Persian week (Sat..Fri) that
     * contains [todayKey] — the same week [ReadingStats] charts.
     * A new period key is what resets a quest: yesterday's claim id
     * simply never matches today's.
     */
    fun periodKey(todayKey: String, period: QuestPeriod): String = when (period) {
        QuestPeriod.DAILY -> todayKey
        QuestPeriod.WEEKLY -> {
            val cal = Calendar.getInstance()
            cal.time = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(todayKey)!!
            // Calendar.SATURDAY=7; days since Saturday (as ReadingStats).
            val sinceSat = (cal.get(Calendar.DAY_OF_WEEK) - Calendar.SATURDAY + 7) % 7
            ReadingStats.shiftKey(todayKey, -sinceSat)
        }
    }

    /** Persisted claim id: "questId@periodKey". */
    fun claimId(def: QuestDef, todayKey: String): String =
        "${def.id}@${periodKey(todayKey, def.period)}"

    /** Persisted claim id from its parts: "questId@periodKey". */
    fun claimIdFor(questId: String, periodKey: String): String = "$questId@$periodKey"

    /** Reward of a persisted claim id, or null when it names no quest. */
    fun rewardFor(claimId: String): Int? {
        val sep = claimId.lastIndexOf('@')
        if (sep <= 0) return null
        return defById(claimId.substring(0, sep))?.rewardXp
    }

    /**
     * Earliest period a real claim can carry. Quests shipped in
     * Dec 2026; 2026-01-01 leaves almost a year of slack for clock
     * skew / pre-release builds while rejecting the forged-backup
     * trick of claiming every day back to 1970. A legitimate claim
     * can never predate the feature, so this breaks no real restore.
     */
    const val EPOCH_KEY = "2026-01-01"

    /** Max quest XP earnable in one day / one week (all quests done). */
    val dailyRewardTotal: Int
        get() = All.filter { it.period == QuestPeriod.DAILY }.sumOf { it.rewardXp }
    val weeklyRewardTotal: Int
        get() = All.filter { it.period == QuestPeriod.WEEKLY }.sumOf { it.rewardXp }

    /**
     * A claim id a real client could have produced: known quest,
     * strict yyyy-MM-dd period, not before [EPOCH_KEY], and for
     * WEEKLY quests the period is the Saturday opening its week
     * (a weekly claim dated e.g. a Wednesday was never mintable —
     * forged backups used all seven weekdays to multiply the
     * weekly reward). Future periods are plausible here; callers
     * that pay bonus additionally exclude periods after today.
     */
    fun isPlausibleClaimId(claimId: String): Boolean {
        val sep = claimId.lastIndexOf('@')
        if (sep <= 0) return false
        val def = defById(claimId.substring(0, sep)) ?: return false
        val period = claimId.substring(sep + 1)
        if (period.length != 10 || period < EPOCH_KEY) return false
        if (runCatching { ReadingStats.shiftKey(period, 0) != period }
                .getOrDefault(true)
        ) return false
        return def.period != QuestPeriod.WEEKLY ||
            periodKey(period, QuestPeriod.WEEKLY) == period
    }

    /**
     * Plausible ceiling on total quest bonus XP by [todayKey]:
     * every daily quest every day since [EPOCH_KEY] plus every
     * weekly quest every week. A legitimate history can never
     * exceed it (one claim per quest per period, none before the
     * epoch), so capping restored/recorded bonus at it bounds a
     * forged backup without touching a real restore. It grows
     * with elapsed time exactly as fast as real earnings can.
     */
    fun maxPlausibleBonusXp(todayKey: String): Int {
        if (todayKey < EPOCH_KEY) return 0
        val days = daysBetween(EPOCH_KEY, todayKey) + 1
        val weeks = days / 7 + 1
        return days * dailyRewardTotal + weeks * weeklyRewardTotal
    }

    /**
     * The subset of [claims] a restore may keep: plausible, not
     * future-dated past [todayKey], de-duplicated, earliest first,
     * trimmed so their total reward stays within
     * [maxPlausibleBonusXp]. Legitimate backups pass through whole
     * (their total is within the ceiling by construction); a
     * forged list is cut to what the elapsed time could have paid.
     */
    fun capRestoredClaims(claims: Collection<String>, todayKey: String): List<String> {
        val cap = maxPlausibleBonusXp(todayKey)
        val kept = mutableListOf<String>()
        var total = 0
        val plausible = claims.distinct()
            .filter { isPlausibleClaimId(it) && it.substringAfterLast('@') <= todayKey }
            .sortedWith(compareBy({ it.substringAfterLast('@') }, { it }))
        for (claim in plausible) {
            val reward = rewardFor(claim) ?: continue
            if (total + reward > cap) continue
            kept += claim
            total += reward
        }
        return kept
    }

    /** Whole days from [fromKey] to [toKey] (negative if reversed). */
    private fun daysBetween(fromKey: String, toKey: String): Int {
        fun millis(key: String): Long =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(key)!!.time
        // Round: DST makes some local days 23/25 hours.
        return Math.round((millis(toKey) - millis(fromKey)) / 86_400_000.0).toInt()
    }

    /**
     * Quests whose [progress] reached the target and whose claim for
     * the current period is not in [claimed] yet, in [All] order.
     * [progress] is judged as-is for both periods; callers whose daily
     * and weekly progress differ (today's minutes vs the week's) use
     * the two-map overload below.
     */
    fun evaluate(
        progress: Map<QuestMetric, Int>,
        todayKey: String,
        claimed: Set<String>
    ): List<QuestDef> = evaluate(progress, progress, todayKey, claimed)

    /** [evaluate] with separate daily and weekly progress maps. */
    fun evaluate(
        dailyProgress: Map<QuestMetric, Int>,
        weeklyProgress: Map<QuestMetric, Int>,
        todayKey: String,
        claimed: Set<String>
    ): List<QuestDef> = All.filter { def ->
        val progress = if (def.period == QuestPeriod.DAILY) dailyProgress else weeklyProgress
        (progress[def.metric] ?: 0) >= def.target &&
            claimId(def, todayKey) !in claimed
    }
}

/**
 * One gathered progression state for the UI: lifetime [stats],
 * the recorded [unlockedAchievements] / [claimedQuests] id sets,
 * and the current daily/weekly quest progress maps for the period
 * containing [todayKey]. Gathered by the integrator (RankHook);
 * the ranks dialog is a pure function of it plus total XP.
 */
data class ProgressionSnapshot(
    val stats: ProgressionStats,
    val unlockedAchievements: Set<String>,
    val claimedQuests: Set<String>,
    val dailyProgress: Map<QuestMetric, Int>,
    val weeklyProgress: Map<QuestMetric, Int>,
    val todayKey: String
) {
    /** Progress of one quest in its own period. */
    fun progressFor(def: QuestDef): Int {
        val progress =
            if (def.period == QuestPeriod.DAILY) dailyProgress else weeklyProgress
        return progress[def.metric] ?: 0
    }

    /** True when [def] is already claimed for the current period. */
    fun isClaimed(def: QuestDef): Boolean =
        Quests.claimId(def, todayKey) in claimedQuests
}

// ---------------------------------------------------------------------
// Persistence
// ---------------------------------------------------------------------

/**
 * Progression persistence on the sync [RankPrefs] store: unlocked
 * achievement ids and claimed quest ids as CSV, per-date section/quote
 * counters for quest progress, and lifetime reading minutes (the
 * [ReadingStats] history only keeps 90 days, so the MINUTES
 * achievement needs its own accumulating total).
 *
 * Every record* call is idempotent and returns the ids it NEWLY
 * recorded (empty when all were already known/unknown), atomically
 * under one lock: the caller awards exactly those ids' reward via
 * [XpStore.awardBonusXp] and builds any celebration list from the
 * same returned ids, so two concurrent refreshes can neither pay
 * twice nor both celebrate the same unlock — only the call that
 * actually recorded an id is told about it. Ids naming no known
 * def/tier/quest (or, for claims, no plausible period — see
 * [Quests.isPlausibleClaimId]) are ignored entirely (never stored),
 * so a corrupt or forged value cannot squat on a future unlock.
 */
class ProgressionStore(private val prefs: RankPrefs) {

    companion object {
        const val ACHIEVEMENTS_KEY = "ProgressionAchievements"
        const val QUESTS_KEY = "ProgressionQuests"
        const val COUNTERS_KEY = "ProgressionCounters"
        const val LIFETIME_MINUTES_KEY = "LifetimeReadingMinutes"
        const val MAX_SEEN_DATE_KEY = "ProgressionMaxSeenDate"

        /** Counter metric names accepted by [bumpCounter]/[counter]. */
        const val COUNTER_SECTIONS = "sections"
        const val COUNTER_QUOTES = "quotes"

        /** Days of counters kept, today included (weekly quests + slack). */
        const val COUNTER_KEEP_DAYS = 14

        /** One lock for every read-modify-write, like XpStore's ledger. */
        private val lock = Any()

        // Parsed-value caches keyed by the raw stored string, like
        // RankService's: snapshot/refresh paths read these sets and
        // counters several times per home visit and per filter, and
        // re-splitting the CSV each time was pure churn. The
        // raw-string key self-invalidates on any write that changes
        // the stored value; writers below also refresh the entry
        // explicitly on write. Cached sets/maps are never mutated
        // after publication (bumpCounter deep-copies before editing).
        @Volatile
        private var achievementsCache: Pair<String, Set<String>>? = null

        @Volatile
        private var questsCache: Pair<String, Set<String>>? = null

        @Volatile
        private var countersCache: Pair<String, Map<String, IntArray>>? = null
    }

    // -- clock guard ----------------------------------------------------
    //
    // The wall clock is user-controlled: rewinding it would re-open
    // yesterday's daily (and last week's weekly) quest periods for
    // a second claim. The persisted max-seen date only ever moves
    // forward, and quest evaluation / counter bumps run on
    // effectiveToday() — never before it — so a rewound clock just
    // keeps evaluating the last real period until real time catches
    // up. (Setting the clock FORWARD still mints future periods;
    // that is inherent to offline daily quests and bounded by the
    // plausible-bonus cap in recordedBonusXp.)

    /** Highest date ever seen (yyyy-MM-dd), or null if none/invalid. */
    fun maxSeenDate(): String? =
        prefs.getString(MAX_SEEN_DATE_KEY, "").takeIf { isDateKey(it) }

    /**
     * [todayKey] clamped to the monotonic max-seen date, advancing
     * (and persisting) the max when [todayKey] is genuinely later.
     * A malformed [todayKey] falls back to the max-seen date.
     */
    fun effectiveToday(todayKey: String): String = synchronized(lock) {
        val seen = maxSeenDate()
        when {
            !isDateKey(todayKey) -> seen ?: todayKey
            seen == null || todayKey > seen -> {
                prefs.setString(MAX_SEEN_DATE_KEY, todayKey)
                todayKey
            }
            else -> seen
        }
    }

    // -- achievements -------------------------------------------------

    /** Unlocked achievement tier ids ("defId:tierIndex"). */
    val unlockedAchievements: Set<String>
        get() = cachedCsv(
            prefs.getString(ACHIEVEMENTS_KEY, ""),
            { achievementsCache }, { achievementsCache = it }
        )

    /**
     * Record [ids] as unlocked; returns the ids that were not
     * already recorded (input order), empty when none were new.
     */
    fun recordUnlocks(ids: Collection<String>): List<String> = synchronized(lock) {
        val current = unlockedAchievements.toMutableSet()
        val newly = mutableListOf<String>()
        for (id in ids) {
            if (Achievements.rewardFor(id) == null) continue
            if (current.add(id)) newly += id
        }
        if (newly.isNotEmpty()) {
            val raw = current.sorted().joinToString(",")
            prefs.setString(ACHIEVEMENTS_KEY, raw)
            achievementsCache = raw to unmodifiable(current)
        }
        newly
    }

    /**
     * [recordUnlocks] for the [Unlock]s [Achievements.evaluate]
     * returns; returns the reward XP of the newly recorded tiers.
     */
    fun recordAchievementUnlocks(unlocks: List<Unlock>): Int =
        recordUnlocks(unlocks.map { it.id })
            .sumOf { Achievements.rewardFor(it) ?: 0 }

    // -- quests -------------------------------------------------------

    /** Claimed quest ids ("questId@periodKey"). */
    val claimedQuests: Set<String>
        get() = cachedCsv(
            prefs.getString(QUESTS_KEY, ""),
            { questsCache }, { questsCache = it }
        )

    /**
     * Record claim [ids]; returns the claims that were not already
     * recorded (input order). A claim must be plausible (known
     * quest, real period on/after the quest epoch, weekly periods
     * on their Saturday — [Quests.isPlausibleClaimId]).
     */
    fun recordClaims(ids: Collection<String>): List<String> = synchronized(lock) {
        val current = claimedQuests.toMutableSet()
        val newly = mutableListOf<String>()
        for (id in ids) {
            if (!Quests.isPlausibleClaimId(id)) continue
            if (current.add(id)) newly += id
        }
        if (newly.isNotEmpty()) {
            val raw = current.sorted().joinToString(",")
            prefs.setString(QUESTS_KEY, raw)
            questsCache = raw to unmodifiable(current)
        }
        newly
    }

    /**
     * Claim [def] for the period containing [todayKey] (clamped to
     * the max-seen date, so a rewound clock claims the current
     * real period, never an old one again); returns its reward XP,
     * or 0 when that period was already claimed.
     */
    fun claimQuest(def: QuestDef, todayKey: String): Int =
        recordClaims(listOf(Quests.claimId(def, effectiveToday(todayKey))))
            .sumOf { Quests.rewardFor(it) ?: 0 }

    /**
     * Bonus XP the recorded unlocks/claims are worth in total, for
     * the anti-cheat floor: every achievement tier reward plus
     * plausible quest claims whose period is not after [todayKey]
     * (a future-dated claim pays nothing until its period arrives),
     * with the quest part capped at [Quests.maxPlausibleBonusXp] so
     * a forged claim list already sitting in prefs cannot mint
     * more than the elapsed time since the quest epoch could have
     * paid. Legitimate totals are always within the cap.
     */
    fun recordedBonusXp(todayKey: String): Int {
        val achievements = unlockedAchievements
            .sumOf { Achievements.rewardFor(it) ?: 0 }
        val quests = claimedQuests.sumOf { claim ->
            val period = claim.substringAfterLast('@', "")
            if (period.isEmpty() || period > todayKey ||
                !Quests.isPlausibleClaimId(claim)
            ) 0 else Quests.rewardFor(claim) ?: 0
        }
        return achievements + minOf(quests, Quests.maxPlausibleBonusXp(todayKey))
    }

    // -- daily counters (sections / quotes) ---------------------------
    //
    // Serialized "date:sections:quotes;date:…" sorted by date, zero
    // rows omitted. Only the two counter metrics exist: minutes and
    // reading-days quest progress comes from the ReadingStats
    // history, not from here.

    /**
     * Add [by] to the [metric] counter of [todayKey] (metric is
     * [COUNTER_SECTIONS] or [COUNTER_QUOTES], singular/upper-case
     * spellings accepted; the date is clamped to the max-seen date
     * like quest evaluation, so progress after a clock rewind lands
     * in the period actually being evaluated). Returns the day's
     * new count, or 0 for an unknown metric / malformed date /
     * non-positive [by] (a no-op then).
     *
     * Prune: rows inside the [COUNTER_KEEP_DAYS] window ending at
     * the (clamped) today are kept, and so are the newest
     * [COUNTER_KEEP_DAYS] rows overall. The second clause makes a
     * future-clock jump non-destructive: bumping at a date years
     * ahead used to prune every real row as "older than the
     * window", and correcting the clock found the week's progress
     * gone. Storage stays bounded (~2 windows of rows) and weekly
     * sums only ever read Sat..today, so retained old rows are
     * inert.
     */
    fun bumpCounter(metric: String, todayKey: String, by: Int = 1): Int {
        val index = counterIndex(metric)
        if (index < 0 || by <= 0 || !isDateKey(todayKey)) return 0
        return synchronized(lock) {
            val day = effectiveToday(todayKey)
            // Deep copy: the cached map/arrays must not mutate.
            val rows = counters().entries.associateTo(mutableMapOf()) {
                it.key to it.value.copyOf()
            }
            val row = rows.getOrPut(day) { intArrayOf(0, 0) }
            row[index] += by
            val cutoff = ReadingStats.shiftKey(day, -(COUNTER_KEEP_DAYS - 1))
            val newest = rows.keys.sortedDescending()
                .take(COUNTER_KEEP_DAYS).toSet()
            rows.keys.retainAll { it >= cutoff || it in newest }
            val raw = serializeCounters(rows)
            prefs.setString(COUNTERS_KEY, raw)
            countersCache = raw to rows
            row[index]
        }
    }

    /** The [metric] count recorded on [todayKey] (0 when none). */
    fun counter(metric: String, todayKey: String): Int {
        val index = counterIndex(metric)
        if (index < 0) return 0
        return counters()[todayKey]?.get(index) ?: 0
    }

    /** [metric] summed over the inclusive date range [fromKey]..[toKey]. */
    fun counterRange(metric: String, fromKey: String, toKey: String): Int {
        val index = counterIndex(metric)
        if (index < 0) return 0
        return counters().entries
            .filter { it.key in fromKey..toKey }
            .sumOf { it.value[index] }
    }

    /**
     * [metric] summed over the current Persian week so far: Saturday
     * (the WEEKLY [Quests.periodKey]) through [todayKey] inclusive —
     * the progress a weekly sections/quotes quest is judged on.
     */
    fun weeklyCounter(metric: String, todayKey: String): Int =
        counterRange(metric, Quests.periodKey(todayKey, QuestPeriod.WEEKLY), todayKey)

    /** Parsed counters (cached by raw string; never mutate). */
    private fun counters(): Map<String, IntArray> {
        val raw = prefs.getString(COUNTERS_KEY, "")
        countersCache?.let { if (it.first == raw) return it.second }
        val parsed = parseCounters(raw)
        countersCache = raw to parsed
        return parsed
    }

    // -- lifetime reading minutes -------------------------------------

    /**
     * Lifetime reading minutes for the MINUTES achievement. The setter
     * is monotonic (a lower assignment is a no-op), so seeding it from
     * the 90-day history can never rewind an accumulated total.
     */
    var lifetimeReadingMinutes: Int
        get() = prefs.getString(LIFETIME_MINUTES_KEY, "0")
            .toIntOrNull()?.coerceAtLeast(0) ?: 0
        set(value) {
            synchronized(lock) {
                if (value > lifetimeReadingMinutes) {
                    prefs.setString(LIFETIME_MINUTES_KEY, value.toString())
                }
            }
        }

    /** Add [minutes] (ignored when non-positive); returns the new total. */
    fun addLifetimeReadingMinutes(minutes: Int): Int = synchronized(lock) {
        if (minutes > 0) {
            prefs.setString(
                LIFETIME_MINUTES_KEY,
                (lifetimeReadingMinutes + minutes).toString()
            )
        }
        lifetimeReadingMinutes
    }

    /** Raise the lifetime total to at least [floor]; returns the total. */
    fun ensureLifetimeReadingMinutesAtLeast(floor: Int): Int {
        lifetimeReadingMinutes = floor
        return lifetimeReadingMinutes
    }

    // -- parsing helpers ----------------------------------------------

    private fun unmodifiable(set: Set<String>): Set<String> =
        java.util.Collections.unmodifiableSet(set.toSet())

    private fun cachedCsv(
        raw: String,
        get: () -> Pair<String, Set<String>>?,
        put: (Pair<String, Set<String>>) -> Unit
    ): Set<String> {
        get()?.let { if (it.first == raw) return it.second }
        val parsed = unmodifiable(
            raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        )
        put(raw to parsed)
        return parsed
    }

    private fun counterIndex(metric: String): Int = when (metric.lowercase()) {
        COUNTER_SECTIONS, "section" -> 0
        COUNTER_QUOTES, "quote" -> 1
        else -> -1
    }

    private fun parseCounters(raw: String): MutableMap<String, IntArray> {
        val out = mutableMapOf<String, IntArray>()
        if (raw.isBlank()) return out
        for (entry in raw.split(';')) {
            val fields = entry.split(':')
            if (fields.size != 3 || !isDateKey(fields[0])) continue
            val sections = fields[1].toIntOrNull()?.coerceAtLeast(0) ?: continue
            val quotes = fields[2].toIntOrNull()?.coerceAtLeast(0) ?: continue
            if (sections == 0 && quotes == 0) continue
            out[fields[0]] = intArrayOf(sections, quotes)
        }
        return out
    }

    private fun serializeCounters(rows: Map<String, IntArray>): String =
        rows.entries
            .filter { it.value[0] > 0 || it.value[1] > 0 }
            .sortedBy { it.key }
            .joinToString(";") { (date, v) -> "$date:${v[0]}:${v[1]}" }

    /** Strict yyyy-MM-dd check (a rolled-over date like 2026-13-40 fails). */
    private fun isDateKey(key: String): Boolean =
        key.length == 10 &&
            runCatching { ReadingStats.shiftKey(key, 0) == key }.getOrDefault(false)
}
