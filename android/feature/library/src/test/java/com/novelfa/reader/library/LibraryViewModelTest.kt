package com.novelfa.reader.library

import android.content.Context
import com.novelfa.reader.data.BookRepository
import com.novelfa.reader.data.SeekableZip
import com.novelfa.reader.domain.Book
import com.novelfa.reader.domain.ContentHashChange
import com.novelfa.reader.domain.contentHashChange
import com.novelfa.reader.domain.isCompleted
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** In-memory fake BookRepository for library tests. */
private class FakeBookRepository(initial: List<Book>) : BookRepository {
    private val data = MutableStateFlow(initial)

    override fun books(): Flow<List<Book>> = data

    override fun booksInCollection(name: String): Flow<List<Book>> =
        data.map { list -> list.filter { it.collectionName == name } }

    override fun searchBooks(query: String): Flow<List<Book>> =
        data.map { list -> list.filter { it.title.contains(query, ignoreCase = true) } }

    override suspend fun book(id: String): Book? =
        data.value.firstOrNull { it.id == id }

    override suspend fun save(book: Book) {
        data.value = data.value + book
    }

    override suspend fun update(book: Book) {
        data.value = data.value.map { if (it.id == book.id) book else it }
    }

    override suspend fun delete(book: Book) {
        data.value = data.value - book
    }

    override suspend fun finishedCount(): Int =
        data.value.count { !it.isPrivate && isCompleted(it) }

    override fun isSourceAvailable(context: Context, book: Book): Boolean = true

    override fun isExternalFile(book: Book): Boolean = false

    override suspend fun resolveBookFile(context: Context, book: Book): File =
        File(book.filePath)

    override suspend fun noteContentHash(id: String, freshHash: String): ContentHashChange {
        val cur = data.value.firstOrNull { it.id == id } ?: return ContentHashChange.NO_BOOK
        return when (contentHashChange(cur.contentHash, freshHash)) {
            ContentHashChange.FIRST_KNOWN -> {
                update(cur.copy(contentHash = freshHash))
                ContentHashChange.FIRST_KNOWN
            }
            ContentHashChange.UNCHANGED -> ContentHashChange.UNCHANGED
            ContentHashChange.CHANGED -> {
                update(
                    cur.copy(
                        contentHash = freshHash,
                        lastChapterIndex = 0,
                        lastOpenedDate = null,
                        lastAnchor = null
                    )
                )
                ContentHashChange.CHANGED
            }
            ContentHashChange.NO_BOOK -> ContentHashChange.NO_BOOK
        }
    }

    override suspend fun backfillCover(context: Context, book: Book, resolvedFile: File) {}

    override suspend fun backfillDirectPdf(context: Context, book: Book) {}

    override suspend fun backfillDirectCbz(context: Context, book: Book, seekable: SeekableZip) {}

    fun current(): List<Book> = data.value
}

private fun book(
    id: String,
    title: String,
    filePath: String = "/books/$id.epub",
    totalChapters: Int = 10,
    lastChapterIndex: Int = 0,
    lastOpenedDate: String? = null,
    isPrivate: Boolean = false,
    isFavorite: Boolean = false,
    collectionName: String? = null
) = Book(
    id = id,
    title = title,
    filePath = filePath,
    totalChapters = totalChapters,
    lastChapterIndex = lastChapterIndex,
    dateAdded = "2026-01-01T00:00:00Z",
    lastOpenedDate = lastOpenedDate,
    isPrivate = isPrivate,
    isFavorite = isFavorite,
    collectionName = collectionName
)

class LibraryViewModelTest {

    // LibraryViewModel's init launches in viewModelScope, which runs on
    // Dispatchers.Main — uninitialised in unit tests, so merely
    // constructing the VM threw. Point Main at an unconfined test
    // dispatcher: the init launch then runs eagerly and returns at
    // once (prefs is null here), and the tested paths (filtered /
    // combine) never touch Main themselves.
    @OptIn(ExperimentalCoroutinesApi::class)
    @Before
    fun setUpMain() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @After
    fun tearDownMain() {
        Dispatchers.resetMain()
    }

    private val completed = book("c1", "Done Book", lastChapterIndex = 9, lastOpenedDate = "2026-01-05T00:00:00Z")
    private val reading = book("c2", "Reading Book", lastChapterIndex = 2, lastOpenedDate = "2026-01-02T00:00:00Z")
    private val fresh = book("c3", "New Book")
    private val secret = book("c4", "Secret Book", lastChapterIndex = 9, lastOpenedDate = "2026-01-06T00:00:00Z", isPrivate = true)

    private fun vm(books: List<Book> = listOf(completed, reading, fresh, secret)) =
        // Importer needs Android Context so it is intentionally not faked here;
        // pass a null-guard via reflection-free placeholder is impossible on JVM,
        // so tests construct with a test-only overload documented in LibraryViewModel.
        LibraryViewModel(FakeBookRepository(books), pinGate = PinGate { false })

    @Test
    fun allTab_excludesPrivate() = runBlocking {
        assertEquals(listOf("c1", "c2", "c3"), vm().filtered(Tab.ALL, "").first().map { it.id }.sorted())
    }

    @Test
    fun readingTab_returnsOnlyInProgress() = runBlocking {
        assertEquals(listOf("c2"), vm().filtered(Tab.READING, "").first().map { it.id })
    }

    @Test
    fun completedTab_returnsOnlyCompleted() = runBlocking {
        assertEquals(listOf("c1"), vm().filtered(Tab.COMPLETED, "").first().map { it.id })
    }

    @Test
    fun recentTab_returnsOpenedSortedDesc() = runBlocking {
        assertEquals(listOf("c1", "c2"), vm().filtered(Tab.RECENT, "").first().map { it.id })
    }

    @Test
    fun privateTab_returnsOnlyPrivate() = runBlocking {
        assertEquals(listOf("c4"), vm().filtered(Tab.PRIVATE, "").first().map { it.id })
    }

    @Test
    fun search_isCaseInsensitiveOnTitle() = runBlocking {
        assertEquals(listOf("c2"), vm().filtered(Tab.ALL, "reading").first().map { it.id })
        assertEquals(listOf("c1"), vm().filtered(Tab.ALL, "DONE").first().map { it.id })
    }

    @Test
    fun gridOrder_sortsFaWithNaturalNumbers() = runBlocking {
        val v = vm(
            listOf(
                book("a", "جلد 10", filePath = "/books/a.epub"),
                book("b", "جلد 2", filePath = "/books/b.epub")
            )
        )
        assertEquals(listOf("b", "a"), v.filtered(Tab.ALL, "").first().map { it.id })
    }

    @Test
    fun displayTitle_dedupShowsFileName() {
        val dup1 = book("d1", "Same Title", filePath = "/books/first.epub")
        val dup2 = book("d2", "Same Title", filePath = "/books/second.epub")
        val all = listOf(dup1, dup2)
        assertEquals("first", displayTitle(dup1, all))
        assertEquals("second", displayTitle(dup2, all))
    }

    @Test
    fun displayTitle_uniqueKeepsTitle() {
        val only = book("u1", "Unique Title", filePath = "/books/unique.epub")
        assertEquals("Unique Title", displayTitle(only, listOf(only)))
    }

    @Test
    fun displayTitle_uuidTitleFallsBackToOriginalFileName() {
        // Converted book with no internal title: the stored title is
        // the storage UUID, but the original file name is known — the
        // library must show the file name, never the UUID.
        val uuid = book(
            "u2",
            "123e4567-e89b-12d3-a456-426614174000",
            filePath = "/books/123e4567-e89b-12d3-a456-426614174000.txt"
        ).copy(originalFileName = "My Book.txt")
        assertEquals("My Book", displayTitle(uuid, listOf(uuid)))
    }

    @Test
    fun cleanFileName_stripsNovelFaTagAndUnderscores() {
        assertEquals("My Book", cleanFileName("My_Book@NovelFa"))
        // Case-insensitive tag match (upstream IgnoreCase); note the
        // capital-I "NoveIFa" in some file names is NOT this tag
        // (I != l) and is left alone, exactly like upstream.
        assertEquals("My Book", cleanFileName("My__Book@NOVELFA"))
        assertEquals("My Book@NoveIFa", cleanFileName("My_Book@NoveIFa"))
        assertEquals("My Book-Name", cleanFileName("My_Book-Name_-"))
        assertEquals("book", cleanFileName("book"))
    }

    @Test
    fun displayTitle_fileNameModeShowsCleanedFileName() {
        val b = book("f1", "Stored Inside Title")
            .copy(originalFileName = "My_Story@NovelFa.epub")
        assertEquals("My Story", displayTitle(b, listOf(b), true))
        // OFF keeps the old rule: a unique stored title stays.
        assertEquals("Stored Inside Title", displayTitle(b, listOf(b), false))
    }

    @Test
    fun displayTitle_fileNameModeFallsBackToTitleWithoutName() {
        val b = book("f2", "Stored Title", filePath = "")
        assertEquals("Stored Title", displayTitle(b, listOf(b), true))
    }

    @Test
    fun favoritesTab_returnsOnlyFavorites() = runBlocking {
        val v = vm(
            listOf(
                book("f1", "Fav One", isFavorite = true),
                book("f2", "Plain One"),
                // Private favorites stay out of the public favorites tab.
                book("f3", "Secret Fav", isFavorite = true, isPrivate = true)
            )
        )
        assertEquals(listOf("f1"), v.filtered(Tab.FAVORITES, "").first().map { it.id })
    }

    @Test
    fun sortBooks_modes() {
        val all = listOf(
            book("s1", "ب", lastChapterIndex = 1, lastOpenedDate = "2026-01-02T00:00:00Z")
                .copy(dateAdded = "2026-01-01T00:00:00Z"),
            book("s2", "الف", lastChapterIndex = 9, lastOpenedDate = "2026-01-03T00:00:00Z")
                .copy(dateAdded = "2026-01-05T00:00:00Z"),
            book("s3", "ج", lastChapterIndex = 0, lastOpenedDate = null)
                .copy(dateAdded = "2026-01-03T00:00:00Z")
        )
        // DEFAULT preserves incoming order.
        assertEquals(listOf("s1", "s2", "s3"), sortBooks(all, all, SortMode.DEFAULT).map { it.id })
        // NAME_AZ uses the Persian natural comparison.
        assertEquals(listOf("s2", "s1", "s3"), sortBooks(all, all, SortMode.NAME_AZ).map { it.id })
        // RECENT_ADDED is dateAdded-desc.
        assertEquals(listOf("s2", "s3", "s1"), sortBooks(all, all, SortMode.RECENT_ADDED).map { it.id })
        // LAST_READ is lastOpenedDate-desc (never-opened last).
        assertEquals(listOf("s2", "s1", "s3"), sortBooks(all, all, SortMode.LAST_READ).map { it.id })
        // MOST_PROGRESS: s2 done (100), s1 in progress, s3 untouched.
        assertEquals(listOf("s2", "s1", "s3"), sortBooks(all, all, SortMode.MOST_PROGRESS).map { it.id })
    }

    @Test
    fun pinnedFirst_partitionKeepsGroupOrder() {
        val all = listOf(
            book("a", "A"),
            book("b", "B").copy(pinnedAt = 200L),
            book("c", "C"),
            book("d", "D").copy(pinnedAt = 100L)
        )
        // Pinned lead in their incoming order (not pin-time order);
        // unpinned keep theirs.
        assertEquals(listOf("b", "d", "a", "c"), pinnedFirst(all).map { it.id })
        // No pins: untouched.
        assertEquals(listOf("a", "c"), pinnedFirst(listOf(all[0], all[2])).map { it.id })
    }

    @Test
    fun sortBooks_pinnedLeadEveryMode() {
        val all = listOf(
            book("s1", "ب", lastChapterIndex = 1, lastOpenedDate = "2026-01-02T00:00:00Z")
                .copy(dateAdded = "2026-01-01T00:00:00Z"),
            book("s2", "الف", lastChapterIndex = 9, lastOpenedDate = "2026-01-03T00:00:00Z")
                .copy(dateAdded = "2026-01-05T00:00:00Z"),
            book("s3", "ج", lastChapterIndex = 0, lastOpenedDate = null)
                .copy(dateAdded = "2026-01-03T00:00:00Z", pinnedAt = 123L)
        )
        for (mode in SortMode.entries) {
            assertEquals(
                "mode $mode",
                "s3",
                sortBooks(all, all, mode).first().id
            )
        }
        // Inside the unpinned group the mode order still decides.
        assertEquals(
            listOf("s3", "s2", "s1"),
            sortBooks(all, all, SortMode.NAME_AZ).map { it.id }
        )
    }

    @Test
    fun filtered_pinnedLeadSearchAndRecent() = runBlocking {
        val v = vm(
            listOf(
                book("r1", "Book One", lastOpenedDate = "2026-01-05T00:00:00Z"),
                book("r2", "Book Two", lastOpenedDate = "2026-01-01T00:00:00Z")
                    .copy(pinnedAt = 42L)
            )
        )
        assertEquals(listOf("r2", "r1"), v.filtered(Tab.ALL, "book").first().map { it.id })
        assertEquals(listOf("r2", "r1"), v.filtered(Tab.RECENT, "").first().map { it.id })
    }

    @Test
    fun togglePin_setsAndClears() = runBlocking {
        val repo = FakeBookRepository(listOf(book("p1", "Pin Me")))
        val v = LibraryViewModel(repo, pinGate = PinGate { false })
        v.togglePin(repo.book("p1")!!)
        assertEquals(true, repo.book("p1")!!.pinnedAt != null)
        v.togglePin(repo.book("p1")!!)
        assertEquals(null, repo.book("p1")!!.pinnedAt)
    }

    @Test
    fun togglePin_staleSnapshotDoubleTap_togglesFromFreshRow() = runBlocking {
        val repo = FakeBookRepository(listOf(book("p1", "Pin Me")))
        val v = LibraryViewModel(repo, pinGate = PinGate { false })
        // Both taps carry the SAME unpinned UI snapshot (double-tap
        // before the list re-emits): pin, then unpin — not pin twice.
        val snapshot = repo.book("p1")!!
        v.togglePin(snapshot)
        assertEquals(true, repo.book("p1")!!.pinnedAt != null)
        v.togglePin(snapshot)
        assertEquals(null, repo.book("p1")!!.pinnedAt)
        // A stale snapshot must not write its other fields back over
        // newer row state either.
        repo.update(repo.book("p1")!!.copy(isFavorite = true))
        v.togglePin(snapshot)
        assertEquals(true, repo.book("p1")!!.pinnedAt != null)
        assertEquals(true, repo.book("p1")!!.isFavorite)
        // Deleted in the meantime: no-op, no resurrection.
        repo.delete(repo.book("p1")!!)
        v.togglePin(snapshot)
        assertEquals(null, repo.book("p1"))
    }

    @Test
    fun pinnedFirst_noPinsOrAllPinned_returnsSameList() {
        val unpinned = listOf(book("a", "A"), book("b", "B"))
        assertEquals(true, pinnedFirst(unpinned) === unpinned)
        val allPinned = listOf(
            book("a", "A").copy(pinnedAt = 1L),
            book("b", "B").copy(pinnedAt = 2L)
        )
        assertEquals(true, pinnedFirst(allPinned) === allPinned)
        // Pin at the head / tail keeps group order.
        val mixed = listOf(
            book("a", "A"),
            book("b", "B"),
            book("c", "C").copy(pinnedAt = 3L)
        )
        assertEquals(listOf("c", "a", "b"), pinnedFirst(mixed).map { it.id })
    }
}
