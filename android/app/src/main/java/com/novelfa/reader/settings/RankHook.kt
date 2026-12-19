package com.novelfa.reader.settings

import com.novelfa.reader.data.BookRepository
import com.novelfa.reader.data.DiagLog
import com.novelfa.reader.data.PrefsStore
import com.novelfa.reader.data.ReaderExtrasStore
import com.novelfa.reader.domain.isCompleted
import com.novelfa.reader.data.sha256OfFile
import com.novelfa.reader.domain.Achievements
import com.novelfa.reader.domain.Book
import com.novelfa.reader.domain.CelebrationTier
import com.novelfa.reader.domain.CharacterTheme
import com.novelfa.reader.domain.CharacterThemes
import com.novelfa.reader.domain.ProgressionSnapshot
import com.novelfa.reader.domain.ProgressionStats
import com.novelfa.reader.domain.ProgressionStore
import com.novelfa.reader.domain.QuestDef
import com.novelfa.reader.domain.QuestMetric
import com.novelfa.reader.domain.QuestPeriod
import com.novelfa.reader.domain.Quests
import com.novelfa.reader.domain.RankPrefs
import com.novelfa.reader.domain.RankService
import com.novelfa.reader.domain.ReadingStats
import com.novelfa.reader.domain.Unlock
import com.novelfa.reader.domain.XpLedger
import com.novelfa.reader.domain.XpLevel
import com.novelfa.reader.domain.XpRank
import com.novelfa.reader.domain.XpStore
import java.io.File
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A rank-up that unlocked fresh character themes (WPF CheckRankUp parity). */
data class RankUp(
    val toRank: Int,
    val newThemes: List<CharacterTheme>
) {
    val best: CharacterTheme get() = newThemes.last()
}

/**
 * Rank refresh hook: counts finished non-private books (same predicate as
 * WPF LibraryWindow.CompletedCount: `!IsPrivate && IsCompleted`) and records
 * it via [RankService.recordProgress] (monotonic — deleting a book never
 * relocks themes). Called from LibraryScreen on first composition/resume.
 *
 * Returns a [RankUp] when the rank increased past a theme-unlocking rank,
 * so the UI can celebrate like the desktop client's AnnounceUnlocks.
 */
object RankHook {

    /**
     * Files at or above this size are never hashed — must match
     * Importer.MAX_BOOK_BYTES: the importer's deferred hash job
     * skips them too, so their pending XP waits for a manual
     * re-import instead of an unbounded hash pass.
     */
    private const val MAX_HASH_BYTES = 500L * 1024 * 1024

    /**
     * Serializes [refreshProgression]: the home screen refreshes
     * twice (tab + resume) and the two runs used to race — both
     * evaluated against the same pre-record snapshot and both
     * could list the same unlocks/claims in their celebration.
     * Recording itself is atomic (ProgressionStore returns only
     * the ids that call newly recorded), and this mutex makes the
     * second run evaluate against the first run's recorded state.
     */
    private val progressionMutex = Mutex()

    /**
     * In-flight guard for [refreshXpRank]: a concurrent duplicate
     * call returns null instead of a second copy of the same
     * pending celebration (the winner's dialog is already on its
     * way). Sequential calls before acknowledgement still return
     * the pending celebration, as before.
     */
    private val xpRefreshMutex = Mutex()

    /** Await the DataStore preload (a no-op for plain in-memory
     * RankPrefs — see the interface default). */
    suspend fun refreshRank(repo: BookRepository, rankPrefs: RankPrefs, floor: Int = 0): RankUp? {
        // Wait for the bridge's DataStore preload: recordProgress is
        // monotonic, so it must read the real stored maxRank, not a default.
        rankPrefs.awaitLoaded()
        // Backup floor (plan §7): a restored lifetime count keeps the
        // record alive on an empty library; max() never double-counts.
        val done = maxOf(
            repo.finishedCount(),
            floor
        )
        val service = RankService(rankPrefs)
        val newRank = service.rankIndexFor(done)
        val oldMax = service.maxRank
        if (newRank > oldMax) service.maxRank = newRank
        // Star gate (2026-12-17): the legacy finished-books rank no
        // longer unlocks themes — it is kept for stats/display. This
        // is the safe point for the one-time grandfather migration:
        // prefs are loaded and maxRank already reflects finished
        // books, so every old-gate unlock is captured before the
        // star distribution takes over. No RankUp celebration: theme
        // unlocks now celebrate through the XP star steps.
        service.ensureGrandfathered()
        return null
    }

    // ---- XP rank system (see Novelfa-XP-Rank-System.md) ----

    /** A pending XP celebration: from the last celebrated level to now. */
    data class XpRankUp(
        val fromLevel: XpLevel,
        val toLevel: XpLevel,
        val tier: CelebrationTier,
        val newThemes: List<CharacterTheme>,
        val toXp: Int
    ) {
        val bestTheme: CharacterTheme? get() = newThemes.lastOrNull()
    }

    /**
     * One-time migration from the finished-books rank to XP (spec §9).
     * Legacy units count 1 XP each; the old-rank floor (name-for-name)
     * guarantees no demotion. The result is the max of (library estimate,
     * old-rank floor, already-stored XP) — never a sum, never a decrease.
     * Migration sets celebratedXp = total, so it never triggers a spurious
     * celebration dialog; only post-migration progress celebrates.
     */
    suspend fun migrateXpIfNeeded(
        repo: BookRepository,
        rankPrefs: RankPrefs,
        floor: Int = 0
    ): Int {
        rankPrefs.awaitLoaded()
        val store = XpStore(rankPrefs)
        if (store.migrated) return store.totalXp
        val books = repo.books().first()
        val oldService = RankService(rankPrefs)
        val libraryFinished = books.count { !it.isPrivate && isCompleted(it) }
        val doneBooks = maxOf(libraryFinished, floor)
        val floorXp = maxOf(
            XpRank.oldRankToMinXp(oldService.maxRank),
            XpRank.oldRankToMinXp(oldService.rankIndexFor(doneBooks))
        )
        val ledger = store.ledger
        var estimate = 0
        for (book in books) {
            if (book.isPrivate) continue
            val finished = isCompleted(book)
            val unitsRead = if (finished) book.totalChapters else book.lastChapterIndex
            if (unitsRead <= 0) continue
            val bookXp = unitsRead
            val bonus = if (finished) XpRank.bookBonus(bookXp) else 0
            // A backup restored before this first library visit may
            // already carry this book's content-keyed entry. Writing
            // a second, UUID-keyed legacy entry for the same book
            // would double-count it in derivedTotal until a transfer
            // merged them. Count the existing entry instead and
            // leave the ledger with one entry per book.
            val contentKey = book.contentHash?.takeIf { it.isNotBlank() }
                ?.let { XpLedger.contentKeyFor(it) }
            val existingXp = contentKey?.let { ledger.bookXp(it) } ?: 0
            if (contentKey != null && existingXp > 0) {
                val existingBonus =
                    if (ledger.isBonusAwarded(contentKey)) XpRank.bookBonus(existingXp) else 0
                estimate += maxOf(bookXp + bonus, existingXp + existingBonus)
                continue
            }
            estimate += bookXp + bonus
            ledger.setLegacy(book.id, unitsRead, bookXp, bonus > 0)
        }
        val total = maxOf(estimate, floorXp, store.totalXp)
        store.ledger = ledger
        store.totalXp = total
        // Also keep the legacy maxRank honest for old backups/clients.
        if (oldService.rankIndexFor(doneBooks) > oldService.maxRank) {
            oldService.maxRank = oldService.rankIndexFor(doneBooks)
        }
        store.celebratedXp = total
        store.migrated = true
        return total
    }

    /**
     * One-time mass rekeying of the XP ledger (UUID -> file SHA-256
     * content key). Runs once, in the background, from the home
     * screen — never blocking it: hashing is IO-bound and a large
     * library can take a while, but the home UI does not wait for
     * it. Books whose file is missing are skipped here and re-keyed
     * lazily on first open (the reader resolver), so a partial run
     * still ends with the flag set. Transfers are idempotent and
     * total XP is never touched, so an interrupted run simply
     * resumes harmlessly on the next home visit — except the flag
     * is only set at the end, so an interrupted run re-runs from
     * the start (already-transferred books are no-ops).
     */
    suspend fun rekeyXpLedgerIfNeeded(repo: BookRepository, rankPrefs: RankPrefs) {
        rankPrefs.awaitLoaded()
        val store = XpStore(rankPrefs)
        if (store.rekeyed) return
        val books = withContext(Dispatchers.IO) { repo.books().first() }
        for (book in books) {
            if (book.isPrivate) continue
            val file = File(book.filePath)
            if (!file.isFile) continue
            val hash = withContext(Dispatchers.IO) {
                runCatching { sha256OfFile(file) }.getOrNull()
            } ?: continue
            // Phase 2 (ADR-3 / F2): the UUID→content transfer is
            // allowed only on same-content proof — the row's
            // stored hash is null or equals the fresh hash. A
            // stored DIFFERENT hash means the content changed
            // since the row was recorded, so the UUID entry
            // belongs to the old content and must NOT move to
            // the new content's key.
            if (book.contentHash != null && book.contentHash != hash) continue
            val contentKey = XpLedger.contentKeyFor(hash)
            if (contentKey != book.id) store.transferLedger(book.id, contentKey)
        }
        store.rekeyed = true
    }

    /**
     * One-time anti-cheat recompute (see backup-anti-cheat-design.md).
     * Runs once, on first launch after the update, in the same home-screen
     * flow as the migration (after migrateXpIfNeeded, before the UI reads
     * the level): rank and XP are re-derived from real books and the ledger
     * instead of trusting stored numbers. The flag is set LAST, so a failure
     * (or a kill mid-run) retries on the next launch instead of leaving a
     * half-recomputed state behind. Legitimate readers never lose anything:
     * the ledger still holds every credit they earned, and the migration
     * floor (from the derived rank) keeps migrated readers from demoting.
     * A forged total (e.g. a hand-made max-rank backup) drops to the true
     * value here.
     */
    suspend fun recomputeXpIfNeeded(
        repo: BookRepository,
        rankPrefs: RankPrefs,
        // Nullable with a default: unit tests have no Context to build
        // a PrefsStore with, and the only thing the recompute writes
        // through it is the finished-books count. Production callers
        // always pass the real store, so behaviour there is unchanged.
        prefs: PrefsStore? = null
    ) {
        rankPrefs.awaitLoaded()
        val store = XpStore(rankPrefs)
        if (store.recomputed) return
        val service = RankService(rankPrefs)
        val oldRank = service.maxRank
        val oldTotal = store.totalXp
        val finished = repo.books().first().count { !it.isPrivate && isCompleted(it) }
        // Evidence, not just the current shelf: books finished and
        // since deleted still count via the restored floor, and the
        // monotonic stored maxRank is itself evidence of a rank
        // once reached. Flooring only on today's finished count
        // demoted readers who had cleaned their library.
        val evidence = maxOf(finished, prefs?.getFinishedBooksRestored() ?: 0)
        val rank = maxOf(oldRank, RankService.rankIndexForStatic(evidence))
        service.maxRank = rank
        prefs?.setFinishedBooksRestored(evidence)
        val total = store.recomputeTotalFromLedger(store.migrated, rank)
        store.recomputed = true
        // The flag is only meaningful once the recomputed values
        // are durable; otherwise a kill could leave flag-set +
        // stale values, and the one-time pass would never re-run.
        (rankPrefs as? com.novelfa.reader.data.PrefsStoreRankPrefs)?.flush()
        DiagLog.w(
            "NovelfaXp",
            "one-time anti-cheat recompute: rank $oldRank -> $rank, " +
                "totalXp $oldTotal -> $total (finished=$finished)"
        )
    }

    /**
     * Pending-ledger claim (Ali 2026-11-23): a backup may have left XP
     * entries for books that were not on the device yet; when such a
     * book is imported, its entries apply and the total only ever goes
     * up. Runs on the home screen next to the rekeying — cheap when
     * nothing is pending (one prefs read, no library scan).
     */
    suspend fun claimPendingXpIfNeeded(repo: BookRepository, rankPrefs: RankPrefs) {
        val store = XpStore(rankPrefs)
        if (!store.hasPending) return
        val books = repo.books().first().filter { !it.isPrivate }
        // Plain loop (not mapNotNull): hashBookFileOnDemand is suspend and
        // cannot be called from a non-suspend transform lambda.
        val hashes = mutableSetOf<String>()
        for (book in books) {
            val hash = book.contentHash?.takeIf { it.isNotBlank() }
                ?: hashBookFileOnDemand(repo, book)
            if (hash != null) {
                hashes += hash
                // Merge any UUID-keyed entry for this same book into
                // its content key BEFORE the pending entry lands
                // there, so derivedTotal never counts the book twice
                // (once per key). Same-content proof: the hash is
                // the row's own or was just computed from its file
                // and noted on the row.
                val contentKey = XpLedger.contentKeyFor(hash)
                if (contentKey != book.id) store.transferLedger(book.id, contentKey)
            }
        }
        val gained = store.claimPending(hashes)
        if (gained > 0) {
            DiagLog.w("NovelfaXp", "claimed $gained pending XP")
        }
    }

    /**
     * On-demand content hash for a book whose row hash has not landed
     * yet (the importer's deferred background hash job, or a first
     * open that never ran). Without it, a book that arrived after a
     * restore could never claim its pending XP: the claim only ever
     * saw the books whose hash had already landed. A hash computed
     * here is also noted on the row (first knowledge persists, per
     * contentHashChange), so the next claim does not re-hash the file.
     * Same rule as the importer's deferred job: files over 500 MB are
     * never hashed, and a missing or unreadable file is skipped — its
     * pending XP waits for the hash job instead of being claimed
     * blindly (which would mint XP for a book that may not match).
     */
    private suspend fun hashBookFileOnDemand(
        repo: BookRepository,
        book: Book
    ): String? {
        val file = File(book.filePath)
        if (!file.isFile) return null
        if (file.length() > MAX_HASH_BYTES) return null
        val hash = withContext(Dispatchers.IO) {
            runCatching { sha256OfFile(file) }.getOrNull()
        } ?: return null
        runCatching { repo.noteContentHash(book.id, hash) }
        return hash
    }

    /** Current XP level (migrates first; idempotent after the first run). */
    suspend fun xpLevelNow(
        repo: BookRepository,
        rankPrefs: RankPrefs,
        floor: Int = 0,
        prefs: PrefsStore? = null
    ): XpLevel {
        migrateXpIfNeeded(repo, rankPrefs, floor)
        recomputeXpIfNeeded(repo, rankPrefs, prefs)
        // XP total is final here: safe grandfather-migration point.
        RankService(rankPrefs).ensureGrandfathered()
        return XpRank.levelFor(XpStore(rankPrefs).totalXp)
    }

    /**
     * XP celebration check for the HOME screen only. Call this from
     * LibraryScreen (on composition/resume), never from the reader: XP
     * earned mid-reading stays pending (celebratedXp is untouched) until
     * the user returns home, even if the app was closed in between.
     * Returns null when the celebrated level already matches the current
     * level. The caller must call [acknowledgeXpCelebration] when the
     * dialog is dismissed, otherwise it reappears on the next home visit.
     */
    suspend fun refreshXpRank(
        repo: BookRepository,
        rankPrefs: RankPrefs,
        floor: Int = 0,
        prefs: PrefsStore? = null
    ): XpRankUp? {
        if (!xpRefreshMutex.tryLock()) return null
        try {
            return refreshXpRankLocked(repo, rankPrefs, floor, prefs)
        } finally {
            xpRefreshMutex.unlock()
        }
    }

    private suspend fun refreshXpRankLocked(
        repo: BookRepository,
        rankPrefs: RankPrefs,
        floor: Int,
        prefs: PrefsStore?
    ): XpRankUp? {
        rankPrefs.awaitLoaded()
        migrateXpIfNeeded(repo, rankPrefs, floor)
        recomputeXpIfNeeded(repo, rankPrefs, prefs)
        val store = XpStore(rankPrefs)
        val toLevel = XpRank.levelFor(store.totalXp)
        val fromLevel = XpRank.levelFor(store.celebratedXp)
        if (toLevel.celebrationKey() == fromLevel.celebrationKey()) return null
        // Star gate: a theme is fresh when its unique step's XP
        // threshold was crossed since the last celebration (and it
        // was not already yours via secret/grandfather).
        val service = RankService(rankPrefs)
        service.ensureGrandfathered()
        val fresh = service.freshStarUnlocks(store.celebratedXp, store.totalXp)
        return XpRankUp(
            fromLevel = fromLevel,
            toLevel = toLevel,
            tier = XpRank.celebrationTier(fromLevel, toLevel),
            newThemes = fresh,
            toXp = store.totalXp
        )
    }

    // ---- Rank progression: prestige / achievements / quests ----
    // (domain/RankProgression.kt is the pure engine; this is the
    // integrator: gather stats, record + pay newly earned rewards,
    // and keep the bonus inside the anti-cheat floor.)

    /**
     * What one [refreshProgression] newly paid out, for the home
     * celebration dialog. Empty lists + 0 XP = nothing new (the
     * common case); [snapshot] is always the post-refresh state
     * for the ranks dialog, celebration or not.
     */
    data class ProgressionCelebration(
        val newAchievements: List<Unlock>,
        val completedQuests: List<QuestDef>,
        val xpAwarded: Int,
        val snapshot: ProgressionSnapshot
    ) {
        // xpAwarded > 0 is part of the check: the home screen
        // refreshes twice (tab + resume) and the two runs can
        // race — the loser may list the same ids with 0 XP paid,
        // and its empty celebration must not overwrite the
        // winner's. Every real unlock/claim pays > 0.
        val hasNews: Boolean
            get() = xpAwarded > 0 &&
                (newAchievements.isNotEmpty() || completedQuests.isNotEmpty())
    }

    /**
     * Read-only progression snapshot (no recording, no XP): the
     * settings card and the ranks dialog draw from this, so merely
     * looking at progress never claims a quest or eats a
     * celebration. Gathering:
     * - finished / library size / formats from non-private books
     *   (finished also floored by the restored-books evidence,
     *   like the legacy rank; formats = distinct extensions of
     *   started-or-finished books);
     * - streak + minutes from the reading history, with the
     *   lifetime total seeded (monotonic) from the history and
     *   the accumulated lifetime seconds, so the 90-day prune
     *   never rewinds the MINUTES achievement;
     * - quotes/highlights totals from one extras-store scan over
     *   the non-private ids, on IO;
     * - quest progress: daily minutes = today, weekly minutes =
     *   Persian-week (Sat..today) sum, sections/quotes from the
     *   per-date counters, reading-days = days read this week.
     *
     * [history] / [quoteHighlightCounts] / [todayKey] are test
     * seams: production leaves them null/derived and reads the
     * real stores.
     */
    suspend fun progressionSnapshot(
        repo: BookRepository,
        rankPrefs: RankPrefs,
        prefs: PrefsStore? = null,
        extras: ReaderExtrasStore? = null,
        floor: Int = 0,
        todayKey: String = ReadingStats.dateKey(Calendar.getInstance()),
        history: Map<String, Int>? = null,
        quoteHighlightCounts: Pair<Int, Int>? = null
    ): ProgressionSnapshot {
        rankPrefs.awaitLoaded()
        // Clock guard: quest periods are evaluated on the
        // monotonic max-seen date, never before it, so rewinding
        // the wall clock cannot re-open claimed periods. The
        // snapshot carries the effective date as its todayKey.
        val store0 = ProgressionStore(rankPrefs)
        @Suppress("NAME_SHADOWING")
        val todayKey = store0.effectiveToday(todayKey)
        val books = withContext(Dispatchers.IO) { repo.books().first() }
        val public = books.filter { !it.isPrivate }
        val finished = maxOf(public.count { isCompleted(it) }, floor)
        val formats = public
            .filter { !it.lastOpenedDate.isNullOrEmpty() }
            .mapNotNull { book ->
                val name = book.originalFileName?.takeIf { it.isNotBlank() }
                    ?: book.filePath.substringAfterLast('/')
                name.substringAfterLast('.', "")
                    .lowercase().takeIf { it.isNotEmpty() && it.length <= 8 }
            }
            .distinct().size
        val hist = history ?: prefs?.readingHistory?.first() ?: emptyMap()
        val store = store0
        // Seed lifetime minutes from every source that knows more:
        // the (90-day) history sum and the accumulated lifetime
        // seconds. Monotonic setter: seeding never rewinds, and
        // the increment side lives in PrefsStore.addTodayReadSeconds.
        val historyMinutes = hist.values.sum() / 60
        val lifetimeSecondsMinutes =
            ((prefs?.lifetimeReadingSeconds() ?: 0L) / 60L).toInt()
        val lifetime = store.ensureLifetimeReadingMinutesAtLeast(
            maxOf(historyMinutes, lifetimeSecondsMinutes)
        )
        val (quotes, highlights) = quoteHighlightCounts
            ?: extras?.let {
                withContext(Dispatchers.IO) {
                    it.quoteHighlightCounts(public.map { b -> b.id }.toSet())
                }
            }
            ?: (0 to 0)
        val weekStart = Quests.periodKey(todayKey, QuestPeriod.WEEKLY)
        val weekDays = generateSequence(weekStart) { ReadingStats.shiftKey(it, 1) }
            .takeWhile { it <= todayKey }.toList()
        val daily = mapOf(
            QuestMetric.MINUTES to ((hist[todayKey] ?: 0) / 60),
            QuestMetric.SECTIONS to
                store.counter(ProgressionStore.COUNTER_SECTIONS, todayKey),
            QuestMetric.QUOTES to
                store.counter(ProgressionStore.COUNTER_QUOTES, todayKey),
            QuestMetric.READING_DAYS to if ((hist[todayKey] ?: 0) > 0) 1 else 0
        )
        val weekly = mapOf(
            QuestMetric.MINUTES to (weekDays.sumOf { hist[it] ?: 0 } / 60),
            QuestMetric.SECTIONS to
                store.weeklyCounter(ProgressionStore.COUNTER_SECTIONS, todayKey),
            QuestMetric.QUOTES to
                store.weeklyCounter(ProgressionStore.COUNTER_QUOTES, todayKey),
            QuestMetric.READING_DAYS to weekDays.count { (hist[it] ?: 0) > 0 }
        )
        // Hoist the recorded sets once (cached parses, but the
        // snapshot must be one consistent pair regardless).
        val unlocked = store.unlockedAchievements
        val claimed = store.claimedQuests
        return ProgressionSnapshot(
            stats = ProgressionStats(
                finishedBooks = finished,
                streakDays = ReadingStats.streakDays(hist, todayKey),
                totalReadingMinutes = lifetime,
                librarySize = public.size,
                formatsRead = formats,
                quotes = quotes,
                highlights = highlights
            ),
            unlockedAchievements = unlocked,
            claimedQuests = claimed,
            dailyProgress = daily,
            weeklyProgress = weekly,
            todayKey = todayKey
        )
    }

    /**
     * The bonus XP the recorded unlocks/claims are worth in total:
     * every achievement tier reward plus every quest claim reward
     * whose period is not in the future (a future-dated claim —
     * only possible from a forged backup or a clock jump — pays
     * nothing into the floor until its period actually arrives),
     * capped at the plausible maximum for the elapsed time.
     */
    fun recordedBonusXp(store: ProgressionStore, todayKey: String): Int =
        // Domain implementation: plausible claims only, future
        // periods excluded, quest part capped at what the elapsed
        // time since the quest epoch could have paid.
        store.recordedBonusXp(todayKey)

    /**
     * Evaluate achievements + quests on the HOME screen (next to
     * [refreshXpRank], and BEFORE it, so a bonus that crosses a
     * star/title boundary celebrates in the same visit): record
     * the newly reached tiers/claims, pay exactly the newly-paid
     * XP via [XpStore.awardBonusXp], then re-apply the bonus
     * floor — total XP is raised to at least ledger-derived +
     * every recorded bonus — so a ledger recompute (one-time
     * anti-cheat pass or backup restore) can never erase earned
     * achievement/quest XP. Migration + recompute run first, for
     * the same reason: awarding before the one-time recompute
     * would let it wipe the bonus back to the ledger value.
     *
     * Idempotent and safe to call on every home visit/resume:
     * recording pays each id once, so a repeat call returns an
     * empty celebration. Returns the newly unlocked achievements
     * + completed quests for the celebration dialog (no
     * notifications, no nagging — home only, like XP itself).
     */
    suspend fun refreshProgression(
        repo: BookRepository,
        rankPrefs: RankPrefs,
        prefs: PrefsStore? = null,
        extras: ReaderExtrasStore? = null,
        floor: Int = 0,
        todayKey: String = ReadingStats.dateKey(Calendar.getInstance()),
        history: Map<String, Int>? = null,
        quoteHighlightCounts: Pair<Int, Int>? = null
    ): ProgressionCelebration = progressionMutex.withLock {
        refreshProgressionLocked(
            repo, rankPrefs, prefs, extras, floor, todayKey, history,
            quoteHighlightCounts
        )
    }

    private suspend fun refreshProgressionLocked(
        repo: BookRepository,
        rankPrefs: RankPrefs,
        prefs: PrefsStore?,
        extras: ReaderExtrasStore?,
        floor: Int,
        todayKey: String,
        history: Map<String, Int>?,
        quoteHighlightCounts: Pair<Int, Int>?
    ): ProgressionCelebration {
        rankPrefs.awaitLoaded()
        migrateXpIfNeeded(repo, rankPrefs, floor)
        recomputeXpIfNeeded(repo, rankPrefs, prefs)
        val before = progressionSnapshot(
            repo, rankPrefs, prefs, extras, floor, todayKey, history,
            quoteHighlightCounts
        )
        val store = ProgressionStore(rankPrefs)
        // Effective (max-seen-clamped) date from the snapshot:
        // claims are minted for that period, never a rewound one.
        val effectiveToday = before.todayKey
        val unlocks = Achievements.evaluate(before.stats, before.unlockedAchievements)
        val quests = Quests.evaluate(
            before.dailyProgress, before.weeklyProgress, effectiveToday,
            before.claimedQuests
        )
        // Record first; recording atomically returns only the ids
        // THIS call newly recorded. Award exactly those ids'
        // reward and build the celebration lists from the same
        // returned ids (hoisted into sets for the filters), so a
        // concurrent refresh can neither double-pay nor duplicate
        // the celebration.
        val newUnlockIds = store.recordUnlocks(unlocks.map { it.id }).toSet()
        val claimIds = quests.map { Quests.claimId(it, effectiveToday) }
        val newClaimIds = store.recordClaims(claimIds).toSet()
        val achievementXp = newUnlockIds.sumOf { Achievements.rewardFor(it) ?: 0 }
        val questXp = newClaimIds.sumOf { Quests.rewardFor(it) ?: 0 }
        val newAchievements = unlocks.filter { it.id in newUnlockIds }
        val completedQuests = quests.filterIndexed { i, _ -> claimIds[i] in newClaimIds }
        val xpStore = XpStore(rankPrefs)
        val awarded = achievementXp + questXp
        if (awarded > 0) xpStore.awardBonusXp(awarded)
        // Bonus-floor sync: after any recompute the total must
        // still cover ledger-derived XP + all recorded bonuses.
        xpStore.ensureTotalAtLeast(
            xpStore.ledger.derivedTotal() + recordedBonusXp(store, effectiveToday)
        )
        if (awarded > 0) {
            DiagLog.w(
                "NovelfaXp",
                "progression: +$awarded XP " +
                    "(${newAchievements.size} achievements, " +
                    "${completedQuests.size} quests)"
            )
        }
        val after = before.copy(
            unlockedAchievements = store.unlockedAchievements,
            claimedQuests = store.claimedQuests
        )
        return ProgressionCelebration(
            newAchievements = newAchievements,
            completedQuests = completedQuests,
            xpAwarded = awarded,
            snapshot = after
        )
    }

    /** Mark a shown celebration as seen (see [refreshXpRank]). */
    suspend fun acknowledgeXpCelebration(rankPrefs: RankPrefs, toXp: Int) {
        rankPrefs.awaitLoaded()
        val store = XpStore(rankPrefs)
        if (toXp > store.celebratedXp) store.celebratedXp = toXp
    }
}
