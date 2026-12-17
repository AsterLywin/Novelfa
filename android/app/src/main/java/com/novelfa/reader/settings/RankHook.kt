package com.novelfa.reader.settings

import com.novelfa.reader.data.BookRepository
import com.novelfa.reader.data.DiagLog
import com.novelfa.reader.data.PrefsStore
import com.novelfa.reader.domain.isCompleted
import com.novelfa.reader.data.sha256OfFile
import com.novelfa.reader.domain.Book
import com.novelfa.reader.domain.CelebrationTier
import com.novelfa.reader.domain.CharacterTheme
import com.novelfa.reader.domain.CharacterThemes
import com.novelfa.reader.domain.RankPrefs
import com.novelfa.reader.domain.RankService
import com.novelfa.reader.domain.XpLedger
import com.novelfa.reader.domain.XpLevel
import com.novelfa.reader.domain.XpRank
import com.novelfa.reader.domain.XpStore
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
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
        val fresh = CharacterThemes.All.filter {
            val need = XpRank.xpForStep(it.stepTitle, it.stepStar)
            need > store.celebratedXp && need <= store.totalXp &&
                !service.isSecretUnlocked(it.id) &&
                !service.isGrandfathered(it.id)
        }.sortedBy { it.stepIndex }
        return XpRankUp(
            fromLevel = fromLevel,
            toLevel = toLevel,
            tier = XpRank.celebrationTier(fromLevel, toLevel),
            newThemes = fresh,
            toXp = store.totalXp
        )
    }

    /** Mark a shown celebration as seen (see [refreshXpRank]). */
    suspend fun acknowledgeXpCelebration(rankPrefs: RankPrefs, toXp: Int) {
        rankPrefs.awaitLoaded()
        val store = XpStore(rankPrefs)
        if (toXp > store.celebratedXp) store.celebratedXp = toXp
    }
}
