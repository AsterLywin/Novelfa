package com.novelfa.reader.library

import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.novelfa.reader.data.BookRepository
import com.novelfa.reader.data.DiagLog
import com.novelfa.reader.domain.Book
import com.novelfa.reader.data.Importer
import com.novelfa.reader.data.ImportException
import com.novelfa.reader.data.PdfPasswordProvider
import com.novelfa.reader.data.PrefsStore
import com.novelfa.reader.data.SortFa
import com.novelfa.reader.domain.isCompleted
import com.novelfa.reader.domain.isInProgress
import com.novelfa.reader.data.isUuidLikeTitle
import com.novelfa.reader.domain.progressPercent
import com.novelfa.reader.settings.CollectionManager
import com.novelfa.reader.settings.ManualCollectionRegistry
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Batch-import parallelism cap (step 4): 2 in flight. SAF copies
 * and parses are IO-bound, so 2 roughly halves a multi-book batch;
 * more made flash + provider contention dominate on a phone, so
 * the cap is deliberate, not a placeholder. */
private const val BATCH_PARALLELISM = 2

/**
 * Stored books indexed by file size, for the duplicate screen: a
 * picked file only needs hashing against books of the same declared
 * size. Built once per batch instead of scanning the whole library
 * per file — the old scan was O(n·m) full-file hash reads on a bulk
 * import. Books with no stored file are left out: a missing file
 * can never be a content match.
 */
internal fun booksBySize(books: List<Book>): Map<Long, List<Book>> =
    books.mapNotNull { book ->
        val file = File(book.filePath)
        if (file.isFile) file.length() to book else null
    }.groupBy({ it.first }, { it.second })

/** Per-file outcome of one parallel batch import (step 4): async
 * bodies share nothing, so aggregation after the join needs no lock. */
private data class BatchImportOutcome(
    val index: Int,
    val uri: Uri,
    val key: String?,
    val restored: Boolean,
    val error: Exception?
)

/** Library tabs. Predicates mirror WPF Book.cs: IsCompleted / IsInProgress. */
/**
 * Library format filter (upstream 1.3.6): EPUB, PDF, Comic,
 * Markdown, TXT, DOCX. Classified by the original file name's
 * extension (the stored copy may carry a working extension).
 */
enum class FormatFilter(val extensions: Set<String>) {
    ALL(emptySet()),
    EPUB(setOf("epub")),
    PDF(setOf("pdf")),
    COMIC(setOf("cbz", "cbr", "zip", "rar", "cb7", "7z", "cbt", "tar")),
    MARKDOWN(setOf("md", "markdown")),
    TXT(setOf("txt")),
    DOCX(setOf("docx")),
    // Document-bundle ZIPs: one library item, matched by the
    // row's bundleCount — never by extension, so a bundle is
    // not a "comic" just because its container is a .zip.
    BUNDLE(emptySet())
}

fun bookMatchesFormat(book: Book, format: FormatFilter): Boolean {
    if (format == FormatFilter.ALL) return true
    if (format == FormatFilter.BUNDLE) return book.bundleCount > 0
    if (book.bundleCount > 0) return false
    val name = book.originalFileName?.takeIf { it.isNotBlank() }
        ?: book.filePath.substringAfterLast('/')
    val ext = name.substringAfterLast('.', "").lowercase()
    return ext in format.extensions
}

/** Five-state reading-status filter (Koma parity); ALL = no filter. */
enum class StatusFilter(val status: com.novelfa.reader.domain.ReadingStatus?) {
    ALL(null),
    UNREAD(com.novelfa.reader.domain.ReadingStatus.UNREAD),
    READING(com.novelfa.reader.domain.ReadingStatus.READING),
    COMPLETED(com.novelfa.reader.domain.ReadingStatus.COMPLETED),
    PLAN(com.novelfa.reader.domain.ReadingStatus.PLAN),
    DROPPED(com.novelfa.reader.domain.ReadingStatus.DROPPED)
}

enum class Tab {
    ALL,
    READING,
    COMPLETED,
    RECENT,
    FAVORITES,
    PRIVATE
}

/**
 * Library sort modes, mirroring the WPF sort dropdown (default/title,
 * recently added, last read, name A–Y, most progress). Pure function so it
 * stays unit-testable; applied in the UI layer after [applyFilter].
 */
internal enum class SortMode {
    DEFAULT,
    RECENT_ADDED,
    LAST_READ,
    NAME_AZ,
    MOST_PROGRESS
}

/**
 * Pin-to-top: pinned books lead the list, unpinned follow, and
 * each group keeps the order it arrived in — so the active sort
 * (title, recent, progress…) still decides inside both groups,
 * and pinning never reshuffles books relative to their peers.
 * Stable partition in ONE pass (the old none{} + partition{} +
 * concatenation scanned/copied three times); a list with no pins
 * — or only pins — is returned untouched. Unpinned books before
 * the first pin are not copied during the scan at all: they are
 * the input's prefix, spliced in at the end.
 */
fun pinnedFirst(list: List<Book>): List<Book> {
    var firstPin = -1
    val pinned = ArrayList<Book>()
    val restAfterPin = ArrayList<Book>()
    for (i in list.indices) {
        val book = list[i]
        if (book.pinnedAt != null) {
            if (firstPin < 0) firstPin = i
            pinned += book
        } else if (firstPin >= 0) {
            restAfterPin += book
        }
    }
    if (firstPin < 0 || pinned.size == list.size) return list
    val out = ArrayList<Book>(list.size)
    out.addAll(pinned)
    out.addAll(list.subList(0, firstPin))
    out.addAll(restAfterPin)
    return out
}

/**
 * Sort by [mode] with pinned books leading. The pin rank is the
 * PRIMARY sort key (see [sortBooksByMode]), not a partition after
 * the sort: [applyFilter] already pinned-partitioned its result,
 * so partitioning again here was a second full pass over the same
 * books on every sort change. DEFAULT keeps the filter's order,
 * so it still needs the partition itself.
 */
internal fun sortBooks(
    list: List<Book>,
    all: List<Book>,
    mode: SortMode,
    useFileName: Boolean = false
): List<Book> = if (mode == SortMode.DEFAULT) {
    pinnedFirst(list)
} else {
    sortBooksByMode(list, all, mode, useFileName)
}

/**
 * Mode sort with the pin rank (pinned = 0, unpinned = 1) as the
 * primary key, so pinned books lead without a post-sort partition.
 * Equivalent to the old sort-then-[pinnedFirst]: Kotlin's sort is
 * stable, so equal (rank, key) pairs keep input order, exactly as
 * the stable partition kept it within each group.
 */
private fun sortBooksByMode(
    list: List<Book>,
    all: List<Book>,
    mode: SortMode,
    useFileName: Boolean = false
): List<Book> = when (mode) {
    // DEFAULT preserves the filter's own order (e.g. RECENT stays
    // lastOpenedDate-desc); handled by [sortBooks], never here.
    SortMode.DEFAULT -> pinnedFirst(list)
    SortMode.NAME_AZ -> {
        // Precompute titles once: displayTitle() is O(n) per book.
        // One SortFa key per book instead of re-splitting both
        // titles on every comparison.
        val titles = displayTitleMap(all, useFileName)
        list.map {
            Triple(it, if (it.pinnedAt != null) 0 else 1, SortFa.key(titles[it.id] ?: it.title))
        }.sortedWith { a, b ->
            if (a.second != b.second) a.second - b.second
            else SortFa.compareKeys(a.third, b.third)
        }.map { it.first }
    }
    // Decorate-sort-undecorate: sortedByDescending would re-run the
    // selector on every comparison (progressPercent especially).
    SortMode.RECENT_ADDED ->
        list.map { Triple(it, if (it.pinnedAt != null) 0 else 1, it.dateAdded) }
            .sortedWith(
                compareBy<Triple<Book, Int, String>> { it.second }
                    .thenByDescending { it.third }
            ).map { it.first }
    SortMode.LAST_READ ->
        list.map { Triple(it, if (it.pinnedAt != null) 0 else 1, it.lastOpenedDate ?: "") }
            .sortedWith(
                compareBy<Triple<Book, Int, String>> { it.second }
                    .thenByDescending { it.third }
            ).map { it.first }
    SortMode.MOST_PROGRESS ->
        list.map { Triple(it, if (it.pinnedAt != null) 0 else 1, progressPercent(it)) }
            .sortedWith(
                compareBy<Triple<Book, Int, Double>> { it.second }
                    .thenByDescending { it.third }
            ).map { it.first }
}

/**
 * Display name rule ported from WPF LibraryService.AssignDisplayTitles:
 * books sharing one title (case-insensitive, trimmed) — or carrying a generic
 * title such as "unknown"/"untitled"/"کتاب ترجمه شده" — show the file name
 * (without extension) so duplicates stay distinguishable.
 */
/**
 * Port of upstream LibraryService.CleanFileName (2026-11-01): the file
 * name as the library shows it — the "@NovelFa" tag (with any preceding
 * underscores/spaces) stripped, underscores turned into spaces,
 * repeated whitespace collapsed, and trailing '-', ' ' and '.'
 * trimmed. A blank result falls back to the input name, never to an
 * empty title.
 */
// Compiled once: cleanFileName runs per book in displayTitleMap,
// and compiling both patterns per book dominated a large library's
// title-map rebuild on every tab/search change.
private val NOVELFA_TAG_REGEX = Regex("[_\\s]*@NovelFa", RegexOption.IGNORE_CASE)
private val MULTI_SPACE_REGEX = Regex("\\s{2,}")

// Bounded memo for the pure cleanFileName: the same file names are
// re-cleaned on every title-map rebuild (tab/search/sort), and the
// result never changes for a given input.
private const val CLEAN_NAME_CACHE_MAX = 1024
private val cleanNameCache =
    object : LinkedHashMap<String, String>(256, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, String>
        ): Boolean = size > CLEAN_NAME_CACHE_MAX
    }

internal fun cleanFileName(name: String): String {
    if (name.isBlank()) return name
    synchronized(cleanNameCache) { cleanNameCache[name]?.let { return it } }
    var t = NOVELFA_TAG_REGEX.replace(name, "")
    t = t.replace('_', ' ')
    t = MULTI_SPACE_REGEX.replace(t, " ")
    t = t.trim().trim('-', ' ', '.')
    val cleaned = if (t.isEmpty()) name else t
    synchronized(cleanNameCache) { cleanNameCache[name] = cleaned }
    return cleaned
}

/**
 * The book's file name for display (extension stripped), or null when
 * no usable name exists. The picker's original file name wins — it is
 * the name the user sees in their folder — and the stored file path
 * is the fallback, with UUID-like storage names rejected exactly like
 * the duplicate-title fallback below. The result is [cleanFileName]d.
 */
fun fileNameTitle(book: Book): String? {
    val original = book.originalFileName?.substringBeforeLast('.')
        ?.takeIf { it.isNotBlank() && !isUuidLikeTitle(it) }
    if (original != null) return cleanFileName(original)
    if (book.filePath.isNotEmpty()) {
        val name = File(book.filePath).nameWithoutExtension
        if (name.isNotBlank() && !isUuidLikeTitle(name)) return cleanFileName(name)
    }
    return null
}

/**
 * Precomputes display titles for a book list in O(n): the duplicate-title
 * check in [displayTitle] is O(n) per book, which becomes O(n² log n) inside
 * sort comparators. Compute once per list emission, then look up by id.
 *
 * With [useFileName] (the library file-name setting, default OFF here so
 * existing callers keep the old rule), every book with a usable file name
 * shows that cleaned name instead of its stored title, mirroring
 * upstream AssignDisplayTitles; books without one keep their title.
 */
// Last title map, keyed by list IDENTITY: the shared books flow
// hands the same list instance to applyFilter (off-main), the
// library screen and the collections screen, so the map computed
// once during filtering is reused by composition instead of being
// rebuilt on the main thread for the cards. Book lists from Room
// are immutable snapshots (a change is a new list), so identity is
// a sound key; a different instance simply recomputes.
private val titleMapCacheLock = Any()
private var titleMapCacheList: List<Book>? = null
private var titleMapCacheUseFileName: Boolean? = null
private var titleMapCacheResult: Map<String, String>? = null

internal fun displayTitleMap(all: List<Book>, useFileName: Boolean = false): Map<String, String> {
    synchronized(titleMapCacheLock) {
        if (titleMapCacheList === all &&
            titleMapCacheUseFileName == useFileName
        ) {
            titleMapCacheResult?.let { return it }
        }
    }
    val result = computeDisplayTitleMap(all, useFileName)
    synchronized(titleMapCacheLock) {
        titleMapCacheList = all
        titleMapCacheUseFileName = useFileName
        titleMapCacheResult = result
    }
    return result
}

private fun computeDisplayTitleMap(
    all: List<Book>,
    useFileName: Boolean
): Map<String, String> {
    // Count normalized titles once.
    val titleCounts = mutableMapOf<String, Int>()
    for (b in all) {
        val t = b.title.trim().lowercase()
        titleCounts[t] = (titleCounts[t] ?: 0) + 1
    }
    return all.associate { book ->
        val t = book.title.trim()
        if (useFileName) {
            val named = fileNameTitle(book)?.takeIf { it.isNotBlank() }
            if (named != null) return@associate book.id to named
        }
        val duplicate = (titleCounts[t.lowercase()] ?: 0) > 1
        // A UUID title is never a real title (see isUuidLikeTitle):
        // it must fall back to the original file name, exactly like a
        // generic title does. The fallback chain also skips UUID-like
        // names at every step, so a book whose original name is itself
        // missing can never "fall back" to its own storage UUID.
        val display = if (duplicate || isGenericTitle(t) || isUuidLikeTitle(t)) {
            val original = book.originalFileName?.substringBeforeLast('.')
                ?.takeIf { it.isNotBlank() && !isUuidLikeTitle(it) }
            if (original != null) {
                original
            } else if (book.filePath.isNotEmpty()) {
                val name = File(book.filePath).nameWithoutExtension
                if (name.isNotBlank() && !isUuidLikeTitle(name)) name else book.title
            } else {
                book.title
            }
        } else {
            book.title
        }
        book.id to display
    }
}

fun displayTitle(book: Book, all: List<Book>, useFileName: Boolean = false): String {
    // Legacy per-book path (kept for call sites without a precomputed map).
    // Prefer displayTitleMap for lists.
    return displayTitleMap(all, useFileName)[book.id] ?: book.title
}

private fun isGenericTitle(title: String): Boolean {
    if (title.isBlank()) return true
    val t = title.trim().replace("‌", " ")
    return t == "کتاب ترجمه شده" ||
        t.equals("unknown", ignoreCase = true) ||
        t.equals("untitled", ignoreCase = true)
}

/**
 * Thin ViewModel over [BookRepository] + [Importer].
 *
 * [importer] is nullable only so pure-JVM unit tests can construct this class
 * without an Android Context; production code (NavGraph) always passes a real
 * Importer and [import] delegates straight to it.
 */
class LibraryViewModel(
    val repo: BookRepository,
    private val importer: Importer? = null,
    val pinGate: PinGate = NoPinGate,
    cacheDir: File? = null,
    filesDir: File? = null,
    // Stored as a property (it was a bare constructor parameter, usable
    // only in initializers): removeBook needs it to clear the deleted
    // book's per-book reader theme.
    private val prefs: PrefsStore? = null
) : ViewModel() {
    val books: Flow<List<Book>> = repo.books()

    /**
     * The same books, shared for UI collection: one upstream Room
     * query serves the library list, the filtered tab/search flow
     * and the collections screen, and the latest list replays
     * instantly when a screen re-collects (tab/search change,
     * return from the reader) instead of re-querying and rebuilding
     * from an empty/null state. WhileSubscribed keeps the query
     * alive briefly across those re-collections. The upstream runs
     * on Default so entity->Book mapping never lands on Main.
     * Deliberately NOT distinctUntilChanged: a cover replaced in
     * place re-emits an equal list, and that emission is what
     * refreshes the card's cover signature.
     * [books] stays the unshared flow for one-shot `.first()` reads
     * that must see the current table, never a replay.
     */
    val booksShared: Flow<List<Book>> = repo.books()
        .flowOn(Dispatchers.Default)
        .shareIn(
            viewModelScope + Dispatchers.Default,
            SharingStarted.WhileSubscribed(5_000),
            replay = 1
        )

    /**
     * [booksShared] as retained UI state: null only until the very
     * first emission of the process/ViewModel. A screen that
     * re-enters composition (return from the reader, tab/search
     * rebuild) reads the last list synchronously instead of
     * flashing the not-loaded blank frame collectAsState(initial =
     * null) produced on every re-collection.
     */
    val booksUiState: StateFlow<List<Book>?> = booksShared.stateIn(
        viewModelScope + Dispatchers.Default,
        SharingStarted.WhileSubscribed(5_000),
        null
    )

    /**
     * Serializes every import entry point (external open, manual
     * batch, overwrite). Without it, two concurrent opens/imports
     * of the same file both passed the duplicate screen against
     * the same snapshot and created two rows; the position then
     * lived on whichever row happened to be picked later.
     */
    private val importMutex = Mutex()

    /** Library file-name titles (Settings switch; false when no prefs exist, e.g. unit tests). */
    val fileNameTitle: Flow<Boolean> = prefs?.fileNameTitle ?: flowOf(false)

    /**
     * All collection names incl. empty manual ones (upstream
     * GetAllCollectionNames + CollectionRegistry parity).
     */
    val collectionNames: Flow<List<String>> =
        combine(booksShared, prefs?.manualCollections ?: flowOf(emptySet())) { list, manual ->
            SortFa.sorted(
                (list.mapNotNull { it.collectionName?.takeIf { n -> n.isNotBlank() } } + manual)
                    .distinct()
            ) { it }
        }.flowOn(Dispatchers.Default)

    /** Retained-state twin of [collectionNames] (see [booksUiState]). */
    val collectionNamesUiState: StateFlow<List<String>?> =
        collectionNames.stateIn(
            viewModelScope + Dispatchers.Default,
            SharingStarted.WhileSubscribed(5_000),
            null
        )

    /** Task 8 collection/book ops (pure logic in CollectionManager). */
    val collections = CollectionManager(
        repo,
        cacheDir,
        filesDir,
        prefs?.let { p ->
            object : ManualCollectionRegistry {
                override suspend fun get() = p.getManualCollections()
                override suspend fun add(name: String) = p.addManualCollection(name)
                override suspend fun remove(name: String) = p.removeManualCollection(name)
                override suspend fun rename(old: String, new: String) = p.renameManualCollection(old, new)
            }
        }
    )

    init {
        // Resume deferred content hashes lost to process death
        // (once per process inside Importer; null hash = pending).
        importer?.backfillDeferredHashes()
        // Upstream CollectionRegistry.EnsurePresets parity: the 5
        // ready-made status collections are created once, in the
        // current UI language; a preset the user deletes never
        // comes back (the flag stays set).
        viewModelScope.launch {
            try {
                val p = prefs ?: return@launch
                val english = p.lang.first().startsWith("en")
                if (p.collectionPresetsSeeded.first()) {
                    // Presets were seeded once, in the language of
                    // that day; after a language switch they kept
                    // the old language's names. Rename any preset
                    // still carrying the other language's name
                    // (books included, via renameCollection) —
                    // unless the target name already exists, where
                    // renaming would silently merge two collections.
                    // A deleted/renamed preset is absent under its
                    // old name, so it is never resurrected.
                    val existing = collectionNames.first()
                    for ((fa, en) in CollectionManager.STATUS_PRESETS) {
                        val (old, new) = if (english) fa to en else en to fa
                        if (existing.any { it.equals(old, ignoreCase = true) } &&
                            existing.none { it.equals(new, ignoreCase = true) }
                        ) {
                            runCatching { collections.renameCollection(old, new) }
                        }
                    }
                    return@launch
                }
                val names = CollectionManager.STATUS_PRESETS.map { if (english) it.second else it.first }
                collections.ensureStatusPresets(names)
                p.setCollectionPresetsSeeded()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Best-effort startup seeding must never crash the
                // ViewModel. The seeded flag stays unset, so the
                // next launch retries; log so a persistent failure
                // is diagnosable instead of silent.
                DiagLog.w(
                    "NovelfaLibrary",
                    "collection preset seeding failed; will retry next launch",
                    e
                )
            }
        }
    }

    fun filtered(
        tab: Tab,
        query: String,
        format: FormatFilter = FormatFilter.ALL,
        status: StatusFilter = StatusFilter.ALL
    ): Flow<List<Book>> =
        // Shared upstream (no fresh Room query per tab/search) and
        // the filter + title map + sort run on Default, not on the
        // collecting (main) thread.
        combine(booksShared, fileNameTitle) { list, useFileName ->
            applyFilter(list, tab, query, useFileName, format, status)
        }.flowOn(Dispatchers.Default)

    fun byCollection(name: String): Flow<List<Book>> =
        // Derived from the shared list instead of a second Room
        // query per collection open; same rows, same order as
        // booksInCollection (both are the allBooks order filtered
        // by collection name).
        booksShared
            .map { list -> pinnedFirst(list.filter { it.collectionName == name }) }
            .flowOn(Dispatchers.Default)

    /** One failed import in a batch: file name + human-readable reason. */
    data class FailedImport(val name: String, val reason: String)

    /** Batch import result (WPF parity: added/duplicates/failed summary). */
    data class ImportSummary(
        val added: Int,
        val duplicates: Int,
        val failed: Int,
        /** URIs that were skipped as duplicates (for overwrite confirmation). */
        val duplicateUris: List<Uri> = emptyList(),
        /** Display names of the duplicates (for the confirmation dialog). */
        val duplicateNames: List<String> = emptyList(),
        /**
         * Library id of the book each duplicate matches, parallel to
         * [duplicateUris] (null for a repeat inside the batch, which
         * matches no pre-existing book). The overwrite path removes
         * THIS book: matching by name alone would miss a duplicate
         * that was renamed (same content, new name) and import a
         * second copy instead of overwriting.
         */
        val duplicateBookIds: List<String?> = emptyList(),
        /** Lowercased original file names of the newly added books. */
        val addedNames: List<String> = emptyList(),
        /** Added books whose reading progress was restored from a record. */
        val progressRestored: Int = 0,
        /** Per-file failures (batch imports only; single-file rethrows). */
        val failedDetails: List<FailedImport> = emptyList()
    )

    /**
     * Imports several books, skipping ones already in the library and
     * ones repeated inside the batch. A single-URI batch rethrows so the
     * diagnostic import-error path keeps working.
     *
     * Duplicate detection is by CONTENT, not by name alone: the name
     * (or, when the name is unknown, the declared size) only nominates
     * candidates, and a streaming SHA-256 decides. So the same book
     * under a new name is still a duplicate, and an updated book under
     * the old name is no longer blocked as a "duplicate" — the old
     * name-only rule did both of those backwards. A hash that cannot
     * be computed on either side falls back to the old name rule
     * (treat as duplicate) rather than importing a possible copy.
     */
    /**
     * Instant reading (خوندن درجا): open a file handed in from
     * outside the app (file manager, Telegram, share) straight into
     * the reader.
     *
     * ComicScreen model: the file is read where it lives — the import
     * registers it in place ([Importer.importBook] with
     * `forceInPlace`, head-only sniff, no full copy, no full hash)
     * and the reader opens it from the source URI. A copy only
     * happens as a fallback inside [Importer.importBook] (provider
     * refuses a persistable permission, encrypted PDF on file://)
     * or at first open inside the reader (working copy for formats
     * the direct probe cannot serve). Manual import is untouched:
     * it still goes through [importMultiple] with its dialog and
     * its overwrite question.
     *
     * A file already in the library opens as-is — never an overwrite
     * dialog on this path: the same name/size screen as
     * [importMultiple], hash-confirmed when a candidate exists.
     */
    sealed interface OpenExternalResult {
        data class Opened(val bookId: String) : OpenExternalResult
        // detail is the technical cause (ImportException.message),
        // shown small under the reason on the opening screen so a
        // phone test can name the exact failing step — the user
        // cannot send logcat, so the reason alone is not enough.
        data class Failed(val reason: String, val detail: String? = null) : OpenExternalResult
    }

    suspend fun openExternal(
        uri: Uri,
        passwordProvider: PdfPasswordProvider? = null
    ): OpenExternalResult = importMutex.withLock {
        openExternalLocked(uri, passwordProvider)
    }

    private suspend fun openExternalLocked(
        uri: Uri,
        passwordProvider: PdfPasswordProvider? = null
    ): OpenExternalResult = withContext(Dispatchers.IO) {
        val imp = requireNotNull(importer) { "Importer not provided" }
        // Duplicate screen (same as importMultiple, single file):
        // nominate by original name, else by declared size, and let
        // a streaming hash decide.
        val existingBooks = repo.books().first()
        val displayName = imp.displayNameOf(uri)
        val key = displayName?.lowercase()
        // Lazily hashed once, only when a candidate exists (same
        // as importMultiple's hashOf): the name screen and the
        // size screen below may both test several candidates,
        // and re-hashing the incoming file per candidate would
        // re-read the whole book each time.
        var cachedUriHash: String? = null
        var uriHashComputed = false
        suspend fun uriHash(): String? {
            if (!uriHashComputed) {
                cachedUriHash = imp.sha256OfUri(uri)
                uriHashComputed = true
            }
            return cachedUriHash
        }
        // Stored-candidate hashes, computed once per open: the
        // name screen, size screen and final hash screen below can
        // all nominate the same hashless book, and re-reading the
        // whole stored file for each screen was a full extra pass.
        val storedHashes = mutableMapOf<String, String?>()
        suspend fun storedHashOf(book: Book): String? {
            book.contentHash?.let { return it }
            if (book.id !in storedHashes) {
                val stored = File(book.filePath)
                storedHashes[book.id] = when {
                    stored.isFile -> imp.sha256OfStoredFile(stored)
                    !book.sourceUri.isNullOrBlank() ->
                        imp.sha256OfUri(Uri.parse(book.sourceUri))
                    else -> null
                }
            }
            return storedHashes[book.id]
        }
        suspend fun isSameContent(book: Book): Boolean? {
            val newHash = uriHash() ?: return null
            // A persisted content hash answers without re-reading
            // the stored book at all.
            book.contentHash?.let { return newHash == it }
            val stored = File(book.filePath)
            if (!stored.isFile) return null
            val oldHash = storedHashOf(book) ?: return null
            return newHash == oldHash
        }
        var duplicate: Book? = null
        if (key != null) {
            for (byName in existingBooks.filter { it.originalFileName?.lowercase() == key }) {
                when (isSameContent(byName)) {
                    true -> { duplicate = byName; break }
                    false -> Unit
                    // Unhashable: the name rule, as before.
                    null -> { duplicate = byName; break }
                }
            }
        }
        if (duplicate == null) {
            val size = imp.displaySizeOf(uri)
            if (size != null) {
                for (candidate in booksBySize(existingBooks)[size].orEmpty()) {
                    when (isSameContent(candidate)) {
                        true -> { duplicate = candidate; break }
                        false, null -> Unit
                    }
                }
            }
        }
        // Last duplicate screen, by content hash alone: a Telegram
        // open may carry no display name and no declared size, so
        // both screens above can miss and every re-open imported a
        // fresh copy at page 0 — the reading position was never
        // restored because it lived on the previous copy (phone
        // report 2026-12-14). Persisted hashes make this cheap:
        // hash the incoming file once, compare strings.
        if (duplicate == null) {
            val hash = uriHash()
            if (hash != null) {
                duplicate = existingBooks.firstOrNull { it.contentHash == hash }
                // In-place books may still have no persisted hash
                // (fast import defers it): hash what they point at
                // — the materialized working copy, else the source
                // Uri itself — so re-opening the same file in
                // place lands on the same row and its position.
                if (duplicate == null) {
                    for (candidate in existingBooks.filter {
                        it.contentHash.isNullOrBlank()
                    }) {
                        if (storedHashOf(candidate) == hash) {
                            duplicate = candidate
                            break
                        }
                    }
                }
            }
        }
        if (duplicate != null) {
            // Private books must not open through an external
            // intent without the PIN: the library gate is UI
            // state this route never passes. Fail closed; the
            // user opens it from the unlocked private section.
            if (duplicate.isPrivate && pinGate.hasPin()) {
                val fa = java.util.Locale.getDefault().language == "fa"
                return@withContext OpenExternalResult.Failed(
                    if (fa) "بخش خصوصی قفل است" else "The private section is locked",
                    detail = "private book opened externally"
                )
            }
            return@withContext OpenExternalResult.Opened(duplicate.id)
        }
        try {
            val newId = imp.importBook(
                uri,
                passwordProvider = passwordProvider,
                forceInPlace = true,
                // The duplicate screen already hashed this exact
                // file; the import reuses that hash instead of a
                // second full read (in-place file hash / deferred
                // background hash).
                knownContentHash = cachedUriHash
            )
            imp.applyReadingRecord(newId)
            OpenExternalResult.Opened(newId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ImportException) {
            OpenExternalResult.Failed(e.messageFa, detail = e.message)
        } catch (e: Exception) {
            OpenExternalResult.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    suspend fun importMultiple(
        uris: List<Uri>,
        overwriteDuplicates: Boolean = false,
        passwordProvider: PdfPasswordProvider? = null,
        // Series-folder import: every file registers in
        // place under the folder's tree grant, whatever the
        // in-place toggle says — copying a whole series the
        // user pointed at in place would defeat the pick.
        forceInPlace: Boolean = false,
        onStage: ((String?) -> Unit)? = null,
        // Progress for the shared import dialog: (1-based file index,
        // original file name). Fired before the duplicate checks for
        // each file, so the dialog names the file it is actually on
        // instead of the previous file or none at all.
        onFile: ((Int, String?) -> Unit)? = null
    ): ImportSummary = importMutex.withLock {
        importMultipleLocked(
            uris, overwriteDuplicates, passwordProvider,
            forceInPlace, onStage, onFile
        )
    }

    private suspend fun importMultipleLocked(
        uris: List<Uri>,
        overwriteDuplicates: Boolean = false,
        passwordProvider: PdfPasswordProvider? = null,
        forceInPlace: Boolean = false,
        onStage: ((String?) -> Unit)? = null,
        onFile: ((Int, String?) -> Unit)? = null
    ): ImportSummary = withContext(Dispatchers.IO) {
        // The whole batch runs off the main thread: the callers
        // launch from a Compose scope (Main), and the duplicate
        // screen below does blocking SAF queries
        // (displayNameOf/displaySizeOf) plus a per-file candidate
        // scan — 138 picks stalled the main thread past the ANR
        // limit. The callbacks are already IO-safe: onStage is
        // invoked from importBook (Dispatchers.IO) today, onFile
        // only sets snapshot state (safe to write from any thread),
        // and the password prompt documents the same.
        val imp = requireNotNull(importer) { "Importer not provided" }
        val existingBooks = repo.books().first()
        val knownByName = existingBooks
            .filter { !it.originalFileName.isNullOrBlank() }
            .groupBy { it.originalFileName!!.lowercase() }
        val known = knownByName.keys.toMutableSet()
        // Size index for the duplicate screen (see booksBySize):
        // without it every new file scanned every stored book and
        // re-read same-size files for hashing — O(n·m) full-file
        // reads on a bulk import, on top of the main-thread stall.
        val bySize = booksBySize(existingBooks)
        // Content hashes already accepted in this batch: in-batch
        // dedupe is by hash, not name — two different books that
        // share a file name (season1/book.cbz, season2/book.cbz)
        // both import, and the same file under two names imports
        // once. The old name rule did both backwards.
        val batchHashes = mutableSetOf<String>()
        var added = 0
        var duplicates = 0
        var failed = 0
        var restored = 0
        val duplicateUris = mutableListOf<Uri>()
        val duplicateNames = mutableListOf<String>()
        val duplicateBookIds = mutableListOf<String?>()
        val addedNames = mutableListOf<String>()
        val failedDetails = mutableListOf<FailedImport>()
        // Hashed once per URI and cached: the final hash screen
        // and in-batch dedupe need every pick's hash, and the
        // name/size screens reuse the same value.
        val uriHashes = mutableMapOf<Uri, String?>()
        // Hashless-candidate hashes, computed once per batch:
        // the final screen would otherwise re-hash every
        // deferred-hash row for every pick.
        val candidateHashes = mutableMapOf<String, String?>()
        suspend fun hashOf(uri: Uri): String? {
            if (uri !in uriHashes) uriHashes[uri] = imp.sha256OfUri(uri)
            return uriHashes[uri]
        }
        suspend fun storedHashOf(book: Book): String? {
            book.contentHash?.let { return it }
            if (book.id !in candidateHashes) {
                val stored = File(book.filePath)
                candidateHashes[book.id] = when {
                    stored.isFile -> imp.sha256OfStoredFile(stored)
                    !book.sourceUri.isNullOrBlank() ->
                        imp.sha256OfUri(Uri.parse(book.sourceUri))
                    else -> null
                }
            }
            return candidateHashes[book.id]
        }
        suspend fun isSameContent(uri: Uri, book: Book): Boolean? {
            val newHash = hashOf(uri) ?: return null
            // Step 2: a persisted content hash answers without
            // re-reading the stored book at all — the old path
            // re-hashed every same-size candidate on every
            // import. This also covers in-place `content://`
            // books with no working copy yet, which the file
            // path below could never compare (null = undecided).
            book.contentHash?.let { return newHash == it }
            val stored = File(book.filePath)
            if (!stored.isFile) return null
            // Cancellable streaming hash (not the blocking sha256OfFile):
            // duplicate detection re-reads whole stored books, and a
            // Cancel pressed during that read used to run on to the
            // end regardless, exactly like the parse paths below.
            // Cached per batch (storedHashOf): the name, size and
            // final screens share one read of each candidate.
            val oldHash = storedHashOf(book) ?: return null
            return newHash == oldHash
        }
        // Step 4, bounded parallel batch: imports run at most
        // BATCH_PARALLELISM at a time (chunked + async). SAF
        // copies and parses are IO-bound, so 2 in flight roughly
        // halves a multi-book batch. Duplicate screening stays
        // SEQUENTIAL per file (it reads shared snapshots and must
        // see every earlier file's decision), and all counters
        // are aggregated AFTER each chunk joins, so no shared
        // mutable state is ever touched from two coroutines at
        // once. A single file still takes the exact old path
        // (one chunk of one). Cancel propagates through
        // coroutineScope: a cancelled chunk cancels both
        // in-flight imports.
        coroutineScope {
            for (chunk in uris.withIndex().chunked(BATCH_PARALLELISM)) {
                // Sequential screen for the whole chunk first: a
                // repeat inside one chunk must be caught here,
                // because the two imports would otherwise both
                // pass the screen before either is aggregated.
                val chunkNames = mutableMapOf<Int, String?>()
                // (index, uri, name key, screening hash): the hash
                // rides into importBook so the import does not hash
                // the same file a second time.
                val toImport =
                    mutableListOf<Triple<Int, Uri, Pair<String?, String?>>>()
                for ((index, uri) in chunk) {
                    val displayName = imp.displayNameOf(uri)
                    onFile?.invoke(index + 1, displayName)
                    chunkNames[index] = displayName
                    val key = displayName?.lowercase()
                    var skip = false
                    // Hash once per pick: the final screen below
                    // needs it even when name/size nominate nobody
                    // (a renamed in-place book that was never
                    // opened has neither a matching name nor a
                    // stored file for the size index).
                    val incomingHash = hashOf(uri)
                    if (incomingHash != null && incomingHash in batchHashes) {
                        // Same content already accepted in this
                        // batch, whatever name it wears now.
                        duplicates++
                        if (uri !in duplicateUris) {
                            duplicateUris.add(uri)
                            duplicateNames.add(displayName.orEmpty())
                            // No pre-existing book: the first pick
                            // is the match, found by name on overwrite.
                            duplicateBookIds.add(null)
                        }
                        skip = true
                    } else if (!overwriteDuplicates) {
                        var duplicate: Book? = null
                        if (key != null && key in known) {
                            for (candidate in knownByName[key].orEmpty()) {
                                when (isSameContent(uri, candidate)) {
                                    true -> { duplicate = candidate; break }
                                    false -> Unit
                                    null -> { duplicate = candidate; break }
                                }
                            }
                        }
                        if (duplicate == null) {
                            // No name match (or name match had different content):
                            // nominate by declared size, then hash.
                            val size = imp.displaySizeOf(uri)
                            if (size != null) {
                                for (candidate in bySize[size].orEmpty()) {
                                    when (isSameContent(uri, candidate)) {
                                        true -> {
                                            duplicate = candidate
                                            break
                                        }
                                        false, null -> Unit
                                    }
                                }
                            }
                        }
                        if (duplicate == null && incomingHash != null) {
                            // Final screen by content hash alone,
                            // mirroring openExternal: persisted
                            // hashes compare as strings; hashless
                            // (deferred-hash in-place) rows are
                            // hashed via their working copy or
                            // source Uri.
                            duplicate = existingBooks.firstOrNull {
                                it.contentHash == incomingHash
                            }
                            if (duplicate == null) {
                                for (candidate in existingBooks.filter {
                                    it.contentHash.isNullOrBlank()
                                }) {
                                    if (storedHashOf(candidate) == incomingHash) {
                                        duplicate = candidate
                                        break
                                    }
                                }
                            }
                        }
                        if (duplicate != null) {
                            duplicates++
                            // EVERY skipped duplicate is recorded for
                            // the overwrite-confirmation dialog — proven
                            // same-content matches included. The old code
                            // recorded only undecided (unhashable)
                            // collisions, so re-importing a book already
                            // in the library skipped it silently and the
                            // dialog's arming condition (duplicates > 0
                            // AND duplicateUris non-empty) never fired:
                            // the dialog never appeared.
                            if (uri !in duplicateUris) {
                                duplicateUris.add(uri)
                                duplicateNames.add(
                                    displayName ?: uri.lastPathSegment ?: uri.toString()
                                )
                                duplicateBookIds.add(duplicate.id)
                            }
                            skip = true
                        }
                    }
                    if (!skip) {
                        if (incomingHash != null) batchHashes.add(incomingHash)
                        toImport.add(Triple(index, uri, key to incomingHash))
                    }
                }
                // Parallel import of the screened chunk. The
                // per-file result carries everything aggregation
                // needs, so the async bodies share nothing.
                val results = toImport.map { (index, uri, keyAndHash) ->
                    val (key, knownHash) = keyAndHash
                    async {
                        val startedMs = SystemClock.elapsedRealtime()
                        try {
                            val newId = imp.importBook(
                                uri,
                                overwrite = overwriteDuplicates,
                                passwordProvider = passwordProvider,
                                onStage = onStage,
                                forceInPlace = forceInPlace,
                                knownContentHash = knownHash
                            )
                            val rec = imp.applyReadingRecord(newId)
                            Log.d(
                                "NovelfaImport",
                                "batch file ${index + 1} ms=${SystemClock.elapsedRealtime() - startedMs}"
                            )
                            BatchImportOutcome(index, uri, key, rec, null)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // Single-file import keeps the old behavior: the caller shows
                            // the diagnostic detail from the real exception.
                            if (uris.size == 1) throw e
                            BatchImportOutcome(index, uri, key, false, e)
                        }
                    }
                }.awaitAll()
                // Sequential aggregation: the only place shared
                // counters change, so no Mutex is needed.
                for (r in results) {
                    if (r.error == null) {
                        added++
                        if (r.restored) restored++
                        if (r.key != null) {
                            known.add(r.key)
                            addedNames.add(r.key)
                        }
                    } else {
                        failed++
                        failedDetails += FailedImport(
                            chunkNames[r.index] ?: r.uri.lastPathSegment ?: r.uri.toString(),
                            (r.error as? com.novelfa.reader.data.ImportException)?.messageFa
                                ?: r.error.message ?: r.error.javaClass.simpleName
                        )
                    }
                }
            }
        }
        ImportSummary(
            added, duplicates, failed, duplicateUris, duplicateNames,
            duplicateBookIds, addedNames, restored, failedDetails
        )
    }

    /**
     * Overwrites existing books with the given URIs: imports the new
     * file FIRST, then removes the old book — only once the new file
     * is safely in. [existingIds] is parallel to [uris]
     * (see [ImportSummary.duplicateBookIds]): a non-null id removes
     * THAT book, which is the only correct match for a duplicate found
     * by content under a new name; a null id falls back to the old
     * same-name match (in-batch repeats and undecided collisions).
     * The old order removed first: a failed import then left the user
     * with nothing — the user confirmed a SWAP, not a delete.
     * Deliberately SEQUENTIAL, unlike importMultiple's step-4
     * parallelism: import-then-remove for the same name from two
     * coroutines would race (both import, both remove, or one
     * removes the other's fresh row).
     */
    suspend fun overwriteDuplicates(
        uris: List<Uri>,
        existingIds: List<String?> = emptyList(),
        passwordProvider: PdfPasswordProvider? = null,
        onStage: ((String?) -> Unit)? = null,
        onFile: ((Int, String?) -> Unit)? = null
    ): ImportSummary = importMutex.withLock {
        overwriteDuplicatesLocked(
            uris, existingIds, passwordProvider, onStage, onFile
        )
    }

    private suspend fun overwriteDuplicatesLocked(
        uris: List<Uri>,
        existingIds: List<String?> = emptyList(),
        passwordProvider: PdfPasswordProvider? = null,
        onStage: ((String?) -> Unit)? = null,
        onFile: ((Int, String?) -> Unit)? = null
    ): ImportSummary = withContext(Dispatchers.IO) {
        // Same rule as importMultiple: the whole batch runs off
        // the main thread (blocking SAF queries per file), and the
        // library is snapshotted ONCE — the old code re-loaded the
        // whole table for every overwritten file.
        val imp = requireNotNull(importer) { "Importer not provided" }
        val snapshot = repo.books().first()
        var added = 0
        var failed = 0
        var restored = 0
        val addedNames = mutableListOf<String>()
        val failedDetails = mutableListOf<FailedImport>()
        for ((index, uri) in uris.withIndex()) {
            val displayName = imp.displayNameOf(uri)
            onFile?.invoke(index + 1, displayName)
            val key = displayName?.lowercase()
            try {
                // Resolve the matched book, but do NOT remove it yet:
                // the import below can fail, and a failed overwrite
                // must leave the old book (row, file, progress)
                // alone. The user confirmed a SWAP, not a delete.
                val existingId = existingIds.getOrNull(index)
                val existing = if (existingId != null) {
                    snapshot.firstOrNull { it.id == existingId }
                } else if (key != null) {
                    snapshot.firstOrNull { it.originalFileName?.lowercase() == key }
                } else null
                // Preserve the old book's reading position across
                // the swap: capture its record BEFORE importing,
                // while the row still exists (removeBook does this
                // too, but only as part of deleting it — and the
                // new row's applyReadingRecord below restores from
                // it). A failed import leaves the captured record
                // as an orphan, which a later re-import restores
                // from — the same position either way.
                if (existing != null) {
                    imp.captureReadingRecord(existing.id)
                }
                val newId = imp.importBook(
                    uri, passwordProvider = passwordProvider, onStage = onStage
                )
                // Carry the old book's user state onto the new row
                // DIRECTLY, not only via the reading record: when
                // the replacement's hash differs, no record matches
                // and position/favorite/collection/private used to
                // be lost (a private book even came back public).
                // Re-read both rows: the snapshot may be stale.
                if (existing != null) {
                    val oldRow = repo.book(existing.id) ?: existing
                    val newRow = repo.book(newId)
                    if (newRow != null) {
                        val clampedChapter = if (newRow.totalChapters > 0) {
                            oldRow.lastChapterIndex
                                .coerceIn(0, newRow.totalChapters - 1)
                        } else {
                            oldRow.lastChapterIndex
                        }
                        repo.update(
                            newRow.copy(
                                lastChapterIndex = clampedChapter,
                                lastAnchor = oldRow.lastAnchor,
                                lastOpenedDate = oldRow.lastOpenedDate,
                                isFavorite = oldRow.isFavorite,
                                pinnedAt = oldRow.pinnedAt,
                                collectionName = oldRow.collectionName,
                                isPrivate = oldRow.isPrivate
                            )
                        )
                    }
                }
                // Only once the new file is safely in: remove the
                // old book the user agreed to replace. The checked
                // permission release inside removeBook keeps the
                // grant when the new row shares the same source Uri.
                if (existing != null) {
                    removeBook(existing)
                }
                added++
                if (key != null) addedNames.add(key)
                if (imp.applyReadingRecord(newId)) restored++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed++
                failedDetails += FailedImport(
                    displayName ?: uri.lastPathSegment ?: uri.toString(),
                    (e as? com.novelfa.reader.data.ImportException)?.messageFa
                        ?: e.message ?: e.javaClass.simpleName
                )
            }
        }
        ImportSummary(
            added, 0, failed, progressRestored = restored,
            failedDetails = failedDetails, addedNames = addedNames
        )
    }

    suspend fun toggleFavorite(book: Book) {
        repo.update(book.copy(isFavorite = !book.isFavorite))
    }

    /**
     * Pin/unpin: pinned books lead every library list. The row is
     * RE-READ first: [book] is a UI snapshot, and a double-tap (or
     * a tap on a stale row after the list re-emitted) used to toggle
     * from the same stale pinnedAt twice — pinning twice instead of
     * pin-then-unpin — and write the stale snapshot's other fields
     * back over newer state. A book deleted in the meantime is a
     * no-op, not a resurrection via update.
     */
    suspend fun togglePin(book: Book) {
        val fresh = repo.book(book.id) ?: return
        repo.update(
            fresh.copy(
                pinnedAt = if (fresh.pinnedAt == null) {
                    System.currentTimeMillis()
                } else {
                    null
                }
            )
        )
    }

    /** Set/clear (null = automatic) the explicit five-state status. */
    suspend fun setReadingStatus(book: Book, status: com.novelfa.reader.domain.ReadingStatus?) {
        repo.update(book.copy(readingStatus = status?.key ?: ""))
    }

    suspend fun setCollection(book: Book, name: String?) {
        repo.update(book.copy(collectionName = name?.takeIf { it.isNotBlank() }))
    }

    // Task 8 delegates (rename/delete collections, reset progress, remove
    // book incl. files, private toggle, collection membership).
    suspend fun renameCollection(old: String, new: String) =
        collections.renameCollection(old, new)

    suspend fun deleteCollection(name: String) = collections.deleteCollection(name)

    suspend fun createCollection(name: String) = collections.createCollection(name)

    suspend fun resetProgress(book: Book) {
        collections.resetProgress(book.id)
        // Bundle: every inner file's progress resets too.
        if (book.bundleCount > 0) importer?.clearBundleProgress(book.id)
        // The vertical in-section position is progress too: without
        // this, a reset book would reopen at its old (chapter,
        // fraction) — the section position outranks lastChapterIndex
        // on open — instead of chapter 0's top.
        importer?.clearSectionPosition(book.id)
    }

    suspend fun removeBook(book: Book) {
        // Phase 2 (DB-01): a private book's data must never
        // survive its deletion into a later backup. Purge its
        // orphan records and remember its content hashes in the
        // confidential private list BEFORE the row goes (both
        // need the row/file to compute their keys). A public
        // book keeps the old behaviour: capture its record so
        // re-importing the file later restores its place.
        if (book.isPrivate) {
            importer?.purgeReadingRecord(book.id)
            importer?.privateContentHashes(book.id)?.forEach { hash ->
                runCatching { prefs?.addPrivateContentHash(hash) }
            }
        } else {
            // Keep the reading record so re-importing this file later
            // restores its place; capture must run before the file goes.
            importer?.captureReadingRecord(book.id)
        }
        collections.removeBook(book.id)
        // The persistable permission of a `content://` in-place
        // book dies with the book (see InPlaceSource); the file
        // itself is never touched — that is CollectionManager's
        // guard, not this call.
        importer?.releaseInPlacePermission(book.sourceUri)
        // Phase 2 (DB-03): per-book reader state dies with the
        // book, public or private — extras (bookmarks, scroll,
        // highlights, zoom, crops) and the per-book reader theme
        // key, actually removed, not just blanked.
        importer?.clearBookExtras(book.id)
        runCatching { prefs?.removeReaderTheme(book.id) }
    }

    /**
     * Re-points an in-place book at a new location of the same
     * file (moved outside the app, or a lost permission). The
     * book keeps its id, progress, and reading record — only its
     * source changes, and its caches are dropped so the next
     * open re-parses from the new location.
     */
    suspend fun relinkBook(bookId: String, uri: Uri): Boolean =
        importer?.relinkBook(bookId, uri) ?: false

    /**
     * Deletes every private book (row, EPUB file, cover, chapter cache)
     * through the normal remove path. Phase 2 (DB-01): unlike a
     * public removal, a private book's reading records are PURGED
     * (not kept) and its content hashes join the confidential
     * private list, so nothing identifiable survives into a later
     * backup. Used by the forgot-PIN recovery: without the PIN the
     * protected content cannot be kept, so it is destroyed instead
     * of bypassed.
     */
    suspend fun deleteAllPrivateBooks() {
        repo.books().first().filter { it.isPrivate }.forEach { removeBook(it) }
    }

    /**
     * Phase 2 (DB-01): privatizing a book purges its orphan
     * records — a record captured while the book was public
     * must not survive into a backup after the book went
     * private. The purge runs after the flip (the row still
     * exists, so its keys can be computed).
     */
    suspend fun togglePrivate(book: Book) {
        val wasPrivate = repo.book(book.id)?.isPrivate ?: book.isPrivate
        collections.togglePrivate(book.id)
        if (!wasPrivate) importer?.purgeReadingRecord(book.id)
    }

    suspend fun removeFromCollection(book: Book) =
        collections.removeFromCollection(book.id)
}

internal fun applyFilter(
    all: List<Book>,
    tab: Tab,
    query: String,
    useFileName: Boolean = false,
    format: FormatFilter = FormatFilter.ALL,
    status: StatusFilter = StatusFilter.ALL
): List<Book> {
    var list = if (tab == Tab.PRIVATE) {
        all.filter { it.isPrivate }
    } else {
        val visible = all.filter { !it.isPrivate }
        when (tab) {
            Tab.READING -> visible.filter { isInProgress(it) }
            Tab.COMPLETED -> visible.filter { isCompleted(it) }
            Tab.FAVORITES -> visible.filter { it.isFavorite }
            Tab.RECENT -> visible
                .filter { !it.lastOpenedDate.isNullOrEmpty() }
                .sortedByDescending { it.lastOpenedDate }
            Tab.ALL, Tab.PRIVATE -> visible
        }
    }
    if (format != FormatFilter.ALL) {
        list = list.filter { bookMatchesFormat(it, format) }
    }
    status.status?.let { wanted ->
        list = list.filter {
            com.novelfa.reader.domain.effectiveReadingStatus(it) == wanted
        }
    }
    val q = query.trim()
    // RECENT with no query needs no display titles at all; building
    // the map anyway taxed every tab switch. (When it is built, the
    // identity cache in displayTitleMap lets the screen reuse it.)
    if (tab == Tab.RECENT && q.isEmpty()) return pinnedFirst(list)
    val titles = displayTitleMap(all, useFileName)
    if (q.isNotEmpty()) {
        list = list.filter {
            it.title.contains(q, ignoreCase = true) ||
                (titles[it.id] ?: it.title).contains(q, ignoreCase = true)
        }
    }
    // RECENT keeps lastOpenedDate-desc order (WPF default sort); other tabs
    // sort by the DisplayTitle rule with Persian natural comparison,
    // one prebuilt sort key per book.
    // Pinned books lead every tab/search result; the tab's own
    // order (recent-desc or title) still decides inside groups.
    return pinnedFirst(
        if (tab == Tab.RECENT) {
            list
        } else {
            SortFa.sorted(list) { titles[it.id] ?: it.title }
        }
    )
}

/**
 * Factory for entry-scoped [LibraryViewModel] instances (see NavGraph):
 * the ViewModel survives configuration changes and stays alive while
 * its destination is on the back stack, instead of being rebuilt by
 * remember. The instance is cleared with its back-stack entry, which
 * also bounds the Importer's hold on the creating Context (kept
 * deliberately: import error strings resolve in the app's locale).
 */
class LibraryViewModelFactory(
    private val repo: BookRepository,
    private val importer: Importer,
    private val pinGate: PinGate,
    private val cacheDir: File?,
    private val filesDir: File?,
    private val prefs: PrefsStore?
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(LibraryViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return LibraryViewModel(repo, importer, pinGate, cacheDir, filesDir, prefs) as T
    }
}
