package com.novelfa.reader.domain

/**
 * Reader rank from finished (non-private) books, ported from
 * EpubReader/Services/RankService.cs.
 *
 * Logic is copied EXACT: rankIndexFor desc loop, maxRank default -1
 * (prefs "MaxRank"), isRankUnlocked(req) = req <= max(0, maxRank),
 * secrets CSV in prefs "SecretThemes", isUnlocked = rank || secret,
 * recordProgress monotonic (never decreases, so deleting a book
 * never relocks themes).
 *
 * Persistence goes through [RankPrefs] (a tiny sync string store) so
 * this class stays pure-JVM and unit-testable. Production wires it to
 * Task 3 PrefsStore via [PrefsStoreRankPrefs] (see PrefsStore.kt
 * additive keys MAX_RANK / SECRET_THEMES).
 */
data class RankInfo(val index: Int, val nameFa: String, val nameEn: String, val minBooks: Int) {
    /** Display name in the app's UI language (English names ported from EpubReader/Services/LocStrings.cs). */
    fun displayName(isEnglish: Boolean): String = if (isEnglish) nameEn else nameFa
}

/** Minimal sync string store backing RankService. */
interface RankPrefs {
    fun getString(key: String, default: String): String
    fun setString(key: String, value: String)

    /**
     * Persists an XP credit (ledger + total) together. The default
     * does the two plain writes (fine for in-memory
     * implementations); PrefsStoreRankPrefs overrides it with a
     * single DataStore transaction. Added when the XP cluster moved
     * to domain so XpStore never needs to know which RankPrefs
     * implementation it holds.
     */
    fun setXpState(ledgerValue: String, totalValue: String) {
        setString(XpStore.LEDGER_KEY, ledgerValue)
        setString(XpStore.TOTAL_XP_KEY, totalValue)
    }

    /**
     * Suspends until the initial preload has finished, if any. The
     * default is a no-op (in-memory implementations are loaded by
     * construction); PrefsStoreRankPrefs overrides it to await its
     * DataStore preload.
     */
    suspend fun awaitLoaded() {}

    /**
     * Whether the initial preload has finished. The star-gate
     * grandfather migration must not run (and latch its flag) on an
     * unloaded cache reading defaults — it would grandfather
     * nothing and relock earned themes. In-memory implementations
     * are loaded by construction.
     */
    val isLoaded: Boolean get() = true
}

class RankService(private val prefs: RankPrefs) {

    companion object {
        const val MAX_RANK_KEY = "MaxRank"
        const val SECRET_KEY = "SecretThemes"
        const val GRANDFATHER_KEY = "GrandfatheredThemes"
        const val STAR_GATE_KEY = "StarGateMigrated"
        const val STEP75_KEY = "Step75Migrated"

        /**
         * Theme XP thresholds under the previous 60-step
         * distribution (2026-12-18 rebalance). The 75-step table
         * raised most thresholds; anyone who had already crossed
         * the old one keeps the theme via the grandfathered set
         * (see [ensureStep75Grandfathered]) — already-unlocked
         * themes never re-lock.
         */
        val LegacyStepXp: Map<String, Int> = mapOf(
            "subaru" to 0,
            "candle" to 180,
            "aurora" to 260,
            "petra" to 300,
            "mayoi" to 390,
            "sodachi" to 480,
            "kanbaru" to 570,
            "todd" to 660,
            "aldebaran" to 750,
            "yotsugi" to 900,
            "kai" to 1050,
            "garfiel" to 1200,
            "ram" to 1350,
            "nadeko" to 1500,
            "natsumi" to 1800,
            "effie" to 2100,
            "anastasia" to 2400,
            "rem" to 3000,
            "meme" to 3400,
            "kaiki" to 3800,
            "otto" to 4200,
            "hanekawa" to 4600,
            "ougi" to 5000,
            "shaula" to 5600,
            "cecilus" to 6200,
            "cassie" to 6800,
            "vincent" to 7400,
            "beatrice" to 8000,
            "roswaal" to 8800,
            "nephis" to 9600,
            "priscilla" to 10400,
            "gta" to 11200,
            "volcanica" to 12000,
            "reid" to 13200,
            "nadeko_medusa" to 14400,
            "julius" to 15600,
            "araragi" to 16800,
            "hitagi" to 18000,
            "sunless" to 19800,
            "emilia" to 21600,
            "shinobu" to 23400,
            "echidna" to 25200,
            "satella" to 27000,
            "mongrel" to 29000,
            "tsugi" to 31000,
            "reif" to 33000,
            "throne" to 35000
        )

        val Ranks: List<RankInfo> = listOf(
            RankInfo(0, "تازه‌وارد", "Newcomer", 0),
            RankInfo(1, "کتاب‌باز", "Book Lover", 1),
            RankInfo(2, "کتاب‌خور", "Bookworm", 3),
            RankInfo(3, "کتابدار", "Librarian", 10),
            RankInfo(4, "افسانه‌ی کتابخانه", "Library Legend", 25),
            RankInfo(5, "دانای پلایادس", "Sage of Pleiades", 60),
            RankInfo(6, "هیولای پلایادس", "Monster of Pleiades", 80)
        )

        /** Desc loop, like RankService.RankIndexFor. */
        fun rankIndexForStatic(done: Int): Int {
            for (i in Ranks.size - 1 downTo 0) {
                if (done >= Ranks[i].minBooks) return i
            }
            return 0
        }

        fun parseMaxRank(raw: String?): Int = raw?.toIntOrNull() ?: -1

        // Parsed-CSV caches, keyed by the raw stored string.
        // RankService instances are built per screen/row and
        // isUnlocked/isSecretUnlocked/isGrandfathered run per
        // theme in list filters, so re-splitting the CSV on every
        // call was pure churn. The raw-string key makes the cache
        // self-invalidating: any write that changes the stored
        // value (this class, another instance, the bridge's union
        // merge) changes the key and forces a reparse; writers
        // below also refresh the entry explicitly. Sets are
        // unmodifiable so a caller cannot poison the cache.
        @Volatile
        private var grandfatherCache: Pair<String, Set<String>>? = null

        @Volatile
        private var secretCache: Pair<String, Set<String>>? = null

        private fun parseCsv(raw: String): Set<String> =
            java.util.Collections.unmodifiableSet(
                raw.split(',').map { it.trim() }
                    .filter { it.isNotEmpty() }.toSet()
            )

        internal fun cachedGrandfathered(raw: String): Set<String> {
            grandfatherCache?.let { if (it.first == raw) return it.second }
            val parsed = parseCsv(raw)
            grandfatherCache = raw to parsed
            return parsed
        }

        internal fun cachedSecrets(raw: String): Set<String> {
            secretCache?.let { if (it.first == raw) return it.second }
            val parsed = parseCsv(raw)
            secretCache = raw to parsed
            return parsed
        }
    }

    fun rankIndexFor(done: Int): Int = rankIndexForStatic(done)

    /** Highest rank ever recorded. -1 = never recorded (first run). */
    var maxRank: Int
        get() = parseMaxRank(prefs.getString(MAX_RANK_KEY, "-1"))
        set(value) {
            // Monotonic: deleting a book never relocks themes. A
            // lower assignment (restore / recompute with fewer
            // finished books than the stored peak) is a no-op
            // instead of a demotion. Both production writers
            // (BackupService.applyBackup, RankHook.recomputeXpIfNeeded)
            // write through this setter, so both are fixed here.
            if (value > maxRank) prefs.setString(MAX_RANK_KEY, value.toString())
        }

    fun isRankUnlocked(requiredRank: Int): Boolean =
        requiredRank <= maxOf(0, maxRank)

    /**
     * XP-title unlock: a theme is unlocked when the XP title reaches its
     * [CharacterTheme.xpTitle], even if the legacy finished-books maxRank
     * never did (e.g. a reader of one 3000-chapter novel: few finished
     * books, high XP title). Before migration totalXp is 0, so this
     * changes nothing for legacy users until their first XP migration runs.
     */
    fun isXpUnlocked(requiredTitle: Int): Boolean {
        val xp = runCatching { XpStore(prefs).totalXp }.getOrDefault(0)
        return XpRank.levelFor(xp).titleIndex >= requiredTitle
    }

    /**
     * Pre-star-gate unlock rule (legacy rank OR XP title OR secret).
     * Only themes that existed before the star gate
     * ([CharacterThemes.PreStarGateThemeIds]) can satisfy it: a
     * theme added afterwards was never unlockable by the old gates,
     * so its mirrored requiredRank/xpTitle must not grandfather it
     * (migration, or a backup restore re-running the capture) nor
     * show it unlocked in the pre-migration frames.
     */
    private fun wasUnlockedBeforeStarGate(theme: CharacterTheme): Boolean =
        theme.id in CharacterThemes.PreStarGateThemeIds &&
            (isRankUnlocked(theme.requiredRank) ||
                isXpUnlocked(theme.xpTitle) || isSecretUnlocked(theme.id))

    val starGateMigrated: Boolean
        get() = prefs.getString(STAR_GATE_KEY, "0") == "1"

    fun grandfatheredIds(): Set<String> =
        cachedGrandfathered(prefs.getString(GRANDFATHER_KEY, ""))

    /** Secret-unlocked theme ids (cached parse, see companion). */
    fun secretIds(): Set<String> =
        cachedSecrets(prefs.getString(SECRET_KEY, ""))

    fun isGrandfathered(themeId: String?): Boolean =
        !themeId.isNullOrEmpty() && themeId in grandfatheredIds()

    /**
     * One-time star-gate migration (2026-12-17): every theme the
     * old gates had already unlocked is persisted in the
     * grandfathered set, so the new distribution can never relock
     * it. Runs only on a loaded prefs cache; until it has run,
     * [isUnlocked] keeps answering with the old rule. Callers that
     * awaitLoaded() first (RankHook refresh/migration, backup
     * export/restore) trigger it at a point where maxRank/totalXp
     * already reflect the user's real progress.
     */
    fun ensureGrandfathered() {
        if (!prefs.isLoaded) return
        if (!starGateMigrated) grandfatherLegacyUnlocks()
        ensureStep75Grandfathered()
    }

    /**
     * One-time 75-step migration (2026-12-18): every theme whose
     * OLD 60-step threshold the user's total XP had already
     * crossed is merged into the grandfathered set, so raising
     * the thresholds to the 50,000-XP table never relocks an
     * earned theme. Secret-code and grandfathered themes are
     * untouched. Runs on a loaded prefs cache only, like the
     * star-gate migration.
     */
    fun ensureStep75Grandfathered() {
        if (!prefs.isLoaded) return
        if (prefs.getString(STEP75_KEY, "0") == "1") return
        val xp = runCatching { XpStore(prefs).totalXp }.getOrDefault(0)
        val earned = LegacyStepXp.filterValues { xp >= it }.keys
        val merged = grandfatheredIds() + earned
        val raw = merged.sorted().joinToString(",")
        prefs.setString(GRANDFATHER_KEY, raw)
        cachedGrandfathered(raw)
        prefs.setString(STEP75_KEY, "1")
    }

    /**
     * Merge every currently old-gate-unlocked theme into the
     * grandfathered set and latch the migration flag. Also used
     * after a backup restore, where the restored evidence
     * (finished records / ledger) re-earns old-gate unlocks that
     * must survive the star gate the same way.
     *
     * Deliberately does NOT merge [LegacyStepXp] earnings: the
     * old-60-step capture is the one-time step-75 migration
     * ([ensureStep75Grandfathered]) only. Merging it here made
     * every backup restore a bypass — restored XP re-grandfathered
     * themes by the superseded table long after the latch ran,
     * even themes the backup's owner never had (the grandfathered
     * set itself travels in the backup, so a legitimate restore
     * loses nothing).
     */
    fun grandfatherLegacyUnlocks() {
        val merged = grandfatheredIds() +
            CharacterThemes.All.filter { wasUnlockedBeforeStarGate(it) }
                .map { it.id }
        val raw = merged.sorted().joinToString(",")
        prefs.setString(GRANDFATHER_KEY, raw)
        cachedGrandfathered(raw)
        prefs.setString(STAR_GATE_KEY, "1")
    }

    /** Union grandfathered ids carried by a backup (valid themes only). */
    fun addGrandfathered(ids: Collection<String>) {
        val valid = ids.filter { CharacterThemes.find(it) != null }
        if (valid.isEmpty()) return
        val merged = grandfatheredIds() + valid
        val raw = merged.sorted().joinToString(",")
        prefs.setString(GRANDFATHER_KEY, raw)
        cachedGrandfathered(raw)
        prefs.setString(STAR_GATE_KEY, "1")
    }

    /** Star-step unlock: total XP reached the theme's unique step. */
    fun isStarUnlocked(theme: CharacterTheme): Boolean {
        val xp = runCatching { XpStore(prefs).totalXp }.getOrDefault(0)
        return xp >= XpRank.xpForStep(theme.stepTitle, theme.stepStar)
    }

    /**
     * Theme unlocked by its star step, its secret code, or the
     * grandfathered set. The legacy finished-books rank no longer
     * unlocks anything (it stays for stats/display); before the
     * one-time grandfather migration has run, the old rule answers
     * so nothing flickers locked on the first frames after update.
     */
    fun isUnlocked(theme: CharacterTheme?): Boolean {
        if (theme == null) return false
        if (!starGateMigrated &&
            theme.id in CharacterThemes.PreStarGateThemeIds
        ) return wasUnlockedBeforeStarGate(theme)
        return isGrandfathered(theme.id) ||
            isSecretUnlocked(theme.id) || isStarUnlocked(theme)
    }

    fun isSecretUnlocked(themeId: String?): Boolean =
        !themeId.isNullOrEmpty() && themeId in secretIds()

    fun secretUnlock(themeId: String) {
        if (themeId.isEmpty() || isSecretUnlocked(themeId)) return
        val old = prefs.getString(SECRET_KEY, "")
        val raw = if (old.isEmpty()) themeId else "$old,$themeId"
        prefs.setString(SECRET_KEY, raw)
        cachedSecrets(raw)
    }

    /**
     * Themes whose star step was crossed in (celebratedXp, totalXp]
     * and that were not already the user's via secret/grandfather —
     * the fresh unlocks an XP celebration announces, in step order.
     * Pure given the two XP values and the stored sets, so the
     * Windows port can copy it verbatim (docs/theme-unlock-system.md).
     */
    fun freshStarUnlocks(celebratedXp: Int, totalXp: Int): List<CharacterTheme> {
        // Hoist the stored sets out of the per-theme filter.
        val secrets = secretIds()
        val grandfathered = grandfatheredIds()
        return CharacterThemes.All.filter {
            val need = XpRank.xpForStep(it.stepTitle, it.stepStar)
            need > celebratedXp && need <= totalXp &&
                it.id !in secrets && it.id !in grandfathered
        }.sortedBy { it.stepIndex }
    }

    fun visibleCount(): Int = CharacterThemes.visibleCount { isUnlocked(it) }

    /** Count of themes unlocked by rank or secret (legacy helper, restored). */
    fun unlockedCount(): Int = CharacterThemes.All.count { isUnlocked(it) }

    /**
     * Record finished-book progress. maxRank only moves up, never down.
     */
    fun recordProgress(completedNonPrivate: Int) {
        val rank = rankIndexFor(completedNonPrivate)
        if (rank > maxRank) maxRank = rank
    }
}
