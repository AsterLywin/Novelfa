package com.novelfa.reader.data

import com.novelfa.reader.domain.ProgressionStore
import com.novelfa.reader.domain.RankPrefs
import com.novelfa.reader.domain.RankService
import com.novelfa.reader.domain.XpStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * Production RankPrefs backed by Task 3 PrefsStore (DataStore).
 *
 * DataStore is suspend-based but the RankPrefs API is sync (kept sync so
 * RankService stays pure-JVM and unit-testable). Instead of runBlocking on
 * the caller's thread — which blocked the UI thread on every library tab
 * switch and on every character-theme row — values are preloaded once on
 * Dispatchers.IO into an in-memory cache: reads are served from the cache
 * (never blocking) and writes update the cache immediately while persisting
 * to DataStore in the background.
 */
class PrefsStoreRankPrefs(
    private val store: PrefsStore,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) : RankPrefs {
    companion object {
        /**
         * ONE cache shared by every bridge instance in the process. The
         * app used to build a bridge per screen (library, reader,
         * settings, nav graph), each with its own cache preloaded once:
         * XP credited by the reader's bridge never reached the library
         * bridge's cache, so home XP and celebrations stayed stale until
         * a cold start, and a secret unlocked through one bridge could be
         * overwritten by another bridge's stale read-modify-write.
         * All rank writes in the app go through this cache, so it is the
         * source of truth once loaded; the preload below only fills keys
         * that are not already cached, never overwriting a newer write
         * with a stale DataStore read that raced it.
         */
        private val sharedCache = ConcurrentHashMap<String, String>()

        /**
         * Serializes every background DataStore write from every bridge
         * instance in the process. setString launches one coroutine per
         * call on Dispatchers.IO, so two rapid writes (e.g. two secret
         * unlocks in a row) could land out of order and the older value
         * would overwrite the newer one in DataStore — the second unlock
         * lost on the next restart even though the cache held it. With
         * the mutex, writes land in call order.
         */
        private val writeMutex = Mutex()

        /**
         * Tail of the write chain: each new write joins the previous
         * one before persisting, so writes land in CALL order (mutex
         * acquisition order alone is scheduling order, not call
         * order) and [flush] can await the whole chain. Guarded by
         * [chainLock]; shared across instances like the cache.
         */
        private val chainLock = Any()
        private var writeTail: kotlinx.coroutines.Job? = null

        /**
         * Every RankPrefs key the bridge knows how to preload and
         * persist, with its DataStore key and default. A setString
         * for a key outside this list is a programming error (the
         * STEP75 latch was exactly that: written to the cache,
         * silently never persisted, re-run every cold start) — it
         * is logged and refused instead of cached, so the loss is
         * visible immediately rather than after a restart.
         */
        private val preloadSpec: List<Triple<String, androidx.datastore.preferences.core.Preferences.Key<String>, String>> =
            listOf(
                Triple(RankService.MAX_RANK_KEY, PrefsStore.MAX_RANK, "-1"),
                Triple(RankService.SECRET_KEY, PrefsStore.SECRET_THEMES, ""),
                Triple(RankService.GRANDFATHER_KEY, PrefsStore.GRANDFATHERED_THEMES, ""),
                Triple(RankService.STAR_GATE_KEY, PrefsStore.STAR_GATE_MIGRATED, "0"),
                Triple(RankService.STEP75_KEY, PrefsStore.STEP75_MIGRATED, "0"),
                Triple(XpStore.TOTAL_XP_KEY, PrefsStore.TOTAL_XP, "0"),
                Triple(XpStore.LEDGER_KEY, PrefsStore.XP_LEDGER, ""),
                Triple(XpStore.PENDING_KEY, PrefsStore.XP_PENDING, ""),
                Triple(XpStore.MIGRATED_KEY, PrefsStore.XP_MIGRATED, "0"),
                Triple(XpStore.CELEBRATED_XP_KEY, PrefsStore.XP_CELEBRATED, "0"),
                Triple(XpStore.REKEYED_KEY, PrefsStore.XP_REKEYED, "0"),
                Triple(XpStore.RECOMPUTED_KEY, PrefsStore.XP_RECOMPUTED, "0"),
                Triple(
                    ProgressionStore.ACHIEVEMENTS_KEY,
                    PrefsStore.PROGRESSION_ACHIEVEMENTS, ""
                ),
                Triple(ProgressionStore.QUESTS_KEY, PrefsStore.PROGRESSION_QUESTS, ""),
                Triple(
                    ProgressionStore.COUNTERS_KEY,
                    PrefsStore.PROGRESSION_COUNTERS, ""
                ),
                Triple(
                    ProgressionStore.LIFETIME_MINUTES_KEY,
                    PrefsStore.LIFETIME_READING_MINUTES, "0"
                ),
                Triple(
                    ProgressionStore.MAX_SEEN_DATE_KEY,
                    PrefsStore.PROGRESSION_MAX_SEEN_DATE, ""
                )
            )

        private val knownKeys: Set<String> = preloadSpec.map { it.first }.toSet()

        /**
         * Shared like the cache: one successful preload loads the
         * process. Set ONLY on success — a failed preload (corrupt
         * DataStore) leaves it false so [isLoaded] stays false,
         * one-time migrations refuse to latch on default values,
         * and the next [awaitLoaded] retries the read instead of
         * treating the empty cache as truth for the whole process.
         */
        @Volatile
        private var sharedPreloadDone = false

        /** Serializes preload attempts across bridge instances. */
        private val preloadMutex = Mutex()
    }

    /** Enqueue [block] after every previously enqueued write. */
    private fun enqueueWrite(block: suspend () -> Unit) {
        synchronized(chainLock) {
            val prev = writeTail
            writeTail = scope.launch {
                prev?.join()
                block()
            }
        }
    }

    /**
     * Suspends until every rank/XP write enqueued so far has landed
     * in DataStore. Callers that report success to the user (backup
     * restore, one-time recompute) await this first, so a process
     * death right after the success dialog cannot lose the writes
     * the dialog just claimed.
     */
    suspend fun flush() {
        while (true) {
            val tail = synchronized(chainLock) { writeTail } ?: return
            tail.join()
            // A write enqueued while we waited extends the chain.
            if (synchronized(chainLock) { writeTail } === tail) return
        }
    }

    private val cache: ConcurrentHashMap<String, String> get() = sharedCache

    /**
     * True only after a preload actually succeeded AND the shared
     * cache still holds every preloaded key. The cache check keeps
     * this honest if the cache was dropped (tests simulate process
     * death by clearing it): the next [awaitLoaded] then reloads
     * instead of trusting defaults.
     */
    override val isLoaded: Boolean
        get() = sharedPreloadDone && knownKeys.all { cache.containsKey(it) }

    init {
        scope.launch { ensurePreloaded() }
    }

    /**
     * One preload attempt, serialized across instances. Success
     * latches [sharedPreloadDone]; failure logs and leaves it
     * false — [isLoaded] stays false, migrations that check it
     * (grandfather/step-75) skip instead of latching on defaults,
     * and the next [awaitLoaded] retries the read. Waiters are
     * never hung: a failed attempt simply returns.
     */
    private suspend fun ensurePreloaded() {
        if (isLoaded) return
        preloadMutex.withLock {
            if (isLoaded) return
            try {
                val fresh = preloadSpec.map { (key, prefsKey, default) ->
                    key to store.getString(prefsKey, default)
                }
                // putIfAbsent: never overwrite a newer write that
                // raced the preload with a stale DataStore read.
                for ((key, value) in fresh) cache.putIfAbsent(key, value)
                sharedPreloadDone = true
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                DiagLog.w(
                    "NovelfaRank",
                    "rank prefs preload failed; isLoaded stays false, " +
                        "migrations will retry on next awaitLoaded",
                    e
                )
            }
        }
    }

    /**
     * Suspends until the DataStore preload has succeeded (retrying
     * it here if the init attempt failed). Call this before any
     * read-modify-write (e.g. recordProgress) so a not-yet-loaded
     * cache can't clobber the stored monotonic maxRank with a
     * default. If the retry also fails this returns with
     * [isLoaded] still false; callers that latch one-time
     * migrations must check [isLoaded] (RankService does).
     */
    override suspend fun awaitLoaded() = ensurePreloaded()

    override fun getString(key: String, default: String): String =
        cache[key] ?: default

    override fun setString(key: String, value: String) {
        if (key !in knownKeys) {
            // Refuse rather than cache-only: a value that reads
            // back this session but vanishes on restart is how the
            // STEP75 latch silently re-ran every cold start.
            DiagLog.w(
                "NovelfaRank",
                "unknown rank prefs key '$key' refused (no DataStore mapping)"
            )
            return
        }
        cache[key] = value
        enqueueWrite { persistString(key, value) }
    }

    /** Serialized DataStore write (see writeMutex). */
    private suspend fun persistString(key: String, value: String) {
        writeMutex.withLock {
            when (key) {
                RankService.MAX_RANK_KEY -> {
                    // Max with the stored value: this write was
                    // read-modify-written from the cache, and a
                    // failed preload leaves the cache reading -1 —
                    // a plain overwrite could demote a stored rank.
                    val stored = store.getString(PrefsStore.MAX_RANK, "-1")
                        .toIntOrNull() ?: -1
                    val merged = maxOf(stored, value.toIntOrNull() ?: -1)
                    store.setString(PrefsStore.MAX_RANK, merged.toString())
                    cache[key] = merged.toString()
                }
                RankService.SECRET_KEY -> {
                    // Union with the stored value: secrets are
                    // append-only, and this write was
                    // read-modify-written from the cache — a failed
                    // preload leaves the cache reading "" and a plain
                    // overwrite would wipe the stored secrets.
                    val merged = unionSecretCsv(
                        store.getString(PrefsStore.SECRET_THEMES, ""), value
                    )
                    store.setString(PrefsStore.SECRET_THEMES, merged)
                    cache[key] = merged
                }
                RankService.GRANDFATHER_KEY -> {
                    // Union like secrets: grandfathered unlocks are
                    // append-only, a stale-cache write must not wipe
                    // the stored set and relock earned themes.
                    val merged = unionSecretCsv(
                        store.getString(PrefsStore.GRANDFATHERED_THEMES, ""), value
                    )
                    store.setString(PrefsStore.GRANDFATHERED_THEMES, merged)
                    cache[key] = merged
                }
                RankService.STAR_GATE_KEY ->
                    store.setString(PrefsStore.STAR_GATE_MIGRATED, value)
                RankService.STEP75_KEY -> {
                    // One-way latch: once persisted as "1" a stale
                    // cache writing "0" must not re-arm the
                    // migration.
                    val stored = store.getString(PrefsStore.STEP75_MIGRATED, "0")
                    val merged = if (stored == "1" || value == "1") "1" else value
                    store.setString(PrefsStore.STEP75_MIGRATED, merged)
                    cache[key] = merged
                }
                XpStore.TOTAL_XP_KEY -> store.setString(PrefsStore.TOTAL_XP, value)
                XpStore.LEDGER_KEY -> store.setString(PrefsStore.XP_LEDGER, value)
                XpStore.PENDING_KEY -> store.setString(PrefsStore.XP_PENDING, value)
                XpStore.MIGRATED_KEY -> store.setString(PrefsStore.XP_MIGRATED, value)
                XpStore.CELEBRATED_XP_KEY -> store.setString(PrefsStore.XP_CELEBRATED, value)
                XpStore.REKEYED_KEY -> store.setString(PrefsStore.XP_REKEYED, value)
                XpStore.RECOMPUTED_KEY -> store.setString(PrefsStore.XP_RECOMPUTED, value)
                // Achievements/quest claims are append-only sets:
                // union with the stored value like secrets, so a
                // stale-cache write can never un-unlock or un-claim
                // (which would also re-pay the bonus XP).
                ProgressionStore.ACHIEVEMENTS_KEY -> {
                    val merged = unionSecretCsv(
                        store.getString(PrefsStore.PROGRESSION_ACHIEVEMENTS, ""), value
                    )
                    store.setString(PrefsStore.PROGRESSION_ACHIEVEMENTS, merged)
                    cache[key] = merged
                }
                ProgressionStore.QUESTS_KEY -> {
                    val merged = unionSecretCsv(
                        store.getString(PrefsStore.PROGRESSION_QUESTS, ""), value
                    )
                    store.setString(PrefsStore.PROGRESSION_QUESTS, merged)
                    cache[key] = merged
                }
                ProgressionStore.COUNTERS_KEY ->
                    store.setString(PrefsStore.PROGRESSION_COUNTERS, value)
                // Lifetime minutes are monotonic: never persist a
                // lower value than the stored one.
                ProgressionStore.LIFETIME_MINUTES_KEY -> {
                    val stored = store.getString(PrefsStore.LIFETIME_READING_MINUTES, "0")
                        .toIntOrNull() ?: 0
                    val merged = maxOf(stored, value.toIntOrNull() ?: 0)
                    store.setString(PrefsStore.LIFETIME_READING_MINUTES, merged.toString())
                    cache[key] = merged.toString()
                }
                // Max-seen date is monotonic (yyyy-MM-dd sorts
                // lexically): a rewound clock's write must never
                // move the stored value backwards.
                ProgressionStore.MAX_SEEN_DATE_KEY -> {
                    val stored = store.getString(PrefsStore.PROGRESSION_MAX_SEEN_DATE, "")
                    val merged = maxOf(stored, value)
                    store.setString(PrefsStore.PROGRESSION_MAX_SEEN_DATE, merged)
                    cache[key] = merged
                }
                else -> DiagLog.w(
                    "NovelfaRank",
                    "unknown rank prefs key '$key' not persisted (no DataStore mapping)"
                )
            }
        }
    }

    /**
     * Union of two secret-theme CSVs (stored order first, then any new
     * ids in incoming order). Secrets are append-only — there is no
     * removal path — so a union can never lose an unlock.
     */
    private fun unionSecretCsv(stored: String, incoming: String): String {
        val out = ArrayList<String>()
        for (part in stored.split(',') + incoming.split(',')) {
            val id = part.trim()
            if (id.isNotEmpty() && id !in out) out += id
        }
        return out.joinToString(",")
    }

    /**
     * Persists an XP credit (ledger + total) in ONE DataStore
     * transaction. Two separate setString calls could persist only half
     * of a credit if the process died between them, leaving the ledger
     * saying "credited" while the total missed the XP — unrecoverable,
     * because the unit can never be credited again.
     */
    override fun setXpState(ledgerValue: String, totalValue: String) {
        cache[XpStore.LEDGER_KEY] = ledgerValue
        cache[XpStore.TOTAL_XP_KEY] = totalValue
        enqueueWrite {
            writeMutex.withLock {
                // Explicit Pair: the `to` infix here would otherwise resolve
                // to DataStore's Key.to(value) (a Preferences.Pair), not a
                // kotlin.Pair, and mapOf would reject it.
                store.setStrings(
                    mapOf(
                        kotlin.Pair(PrefsStore.XP_LEDGER, ledgerValue),
                        kotlin.Pair(PrefsStore.TOTAL_XP, totalValue)
                    )
                )
            }
        }
    }
}
