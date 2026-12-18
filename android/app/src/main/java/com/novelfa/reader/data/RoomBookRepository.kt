package com.novelfa.reader.data

import android.content.Context
import com.novelfa.reader.domain.Book
import com.novelfa.reader.parser.DocumentBundle
import com.novelfa.reader.domain.ContentHashChange
import com.novelfa.reader.domain.contentHashChange
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * [BookRepository] over the Room DAO (+ in-place/cover helpers).
 *
 * Document bundles: a bundle row is the only Room row; its
 * inner files are VIRTUAL books synthesised here from the
 * bundle manifest ([BundleStore]) under `bnd_<bundleId>_<key>`
 * ids. [book] builds the child, [update] writes its progress
 * back to the manifest and maintains the bundle row's
 * aggregate, [resolveBookFile] extracts the one inner file on
 * demand. The existing text reader and native PDF viewer
 * therefore open inner files unchanged, and their per-book-id
 * state (bookmarks, highlights, quotes, section position) is
 * per inner file by construction. [context] is needed for the
 * manifest/extraction cache; call sites that can open books
 * pass the application context, pure library call sites may
 * omit it (child lookups then simply find nothing).
 */
class RoomBookRepository(
    private val dao: BookDao,
    context: Context? = null
) : BookRepository {

    // Captured from the Context-taking entry points below so
    // noteContentHash (which receives no Context) can also clear
    // the ReaderExtras in-section position on a content change.
    // Application context only — never an Activity.
    @Volatile
    private var appContext: Context? = context?.applicationContext

    private fun capture(context: Context) {
        if (appContext == null) appContext = context.applicationContext
    }

    override fun books(): Flow<List<Book>> =
        dao.allBooks().map { list -> list.map { it.toBook() } }

    override fun booksInCollection(name: String): Flow<List<Book>> =
        dao.byCollection(name).map { list -> list.map { it.toBook() } }

    override fun searchBooks(query: String): Flow<List<Book>> =
        dao.search(query).map { list -> list.map { it.toBook() } }

    override suspend fun book(id: String): Book? {
        parseBundleChildId(id)?.let { (bundleId, innerKey) ->
            return bundleChildBook(bundleId, innerKey)
        }
        return dao.getById(id)?.toBook()
    }

    /** Synthesises the virtual book of one bundle inner file. */
    private suspend fun bundleChildBook(bundleId: String, innerKey: String): Book? {
        val ctx = appContext ?: return null
        val parent = dao.getById(bundleId) ?: return null
        val child = BundleStore(ctx).child(bundleId, innerKey) ?: return null
        return Book(
            id = bundleChildId(bundleId, child.entry),
            title = File(child.entry.displayName).nameWithoutExtension
                .takeIf { it.isNotBlank() } ?: child.entry.displayName,
            filePath = BundleStore.extractedFile(ctx, bundleId, child).absolutePath,
            coverPath = parent.coverPath,
            totalChapters = child.totalChapters,
            lastChapterIndex = child.lastChapterIndex,
            fontFamily = child.fontFamily,
            fontSize = child.fontSize,
            lineHeight = child.lineHeight,
            sideMargin = child.sideMargin,
            paragraphSpacing = child.paragraphSpacing,
            dateAdded = parent.dateAdded,
            lastOpenedDate = child.lastOpenedDate,
            isPrivate = parent.isPrivate,
            originalFileName = child.entry.displayName,
            lastAnchor = child.lastAnchor,
            // The extracted cache copy is app-owned; the bundle
            // row owns the in-place source, never the child.
            importMode = IMPORT_MODE_COPY
        )
    }

    override suspend fun save(book: Book) {
        // A virtual child has no row to insert.
        if (parseBundleChildId(book.id) != null) return
        dao.insert(book.toEntity())
    }

    override suspend fun update(book: Book) {
        parseBundleChildId(book.id)?.let { (bundleId, innerKey) ->
            updateBundleChild(bundleId, innerKey, book)
            return
        }
        dao.update(book.toEntity())
    }

    /**
     * Writes a child's progress/settings into the bundle
     * manifest, then maintains the bundle row's aggregate:
     * bundleProgress (mean inner percent), the file counts in
     * the chapter fields, and lastOpenedDate (newest inner
     * open) so library progress, tabs and sort stay honest.
     */
    private suspend fun updateBundleChild(
        bundleId: String,
        innerKey: String,
        book: Book
    ) {
        val ctx = appContext ?: return
        val children = BundleStore(ctx).updateChild(bundleId, innerKey) { child ->
            child.copy(
                totalChapters = book.totalChapters,
                lastChapterIndex = book.lastChapterIndex,
                lastAnchor = book.lastAnchor,
                lastOpenedDate = book.lastOpenedDate,
                fontFamily = book.fontFamily,
                fontSize = book.fontSize,
                lineHeight = book.lineHeight,
                sideMargin = book.sideMargin,
                paragraphSpacing = book.paragraphSpacing
            )
        }
        if (children.isEmpty()) return
        val parent = dao.getById(bundleId) ?: return
        dao.update(
            parent.copy(
                bundleCount = children.size,
                bundleProgress = bundleAggregatePercent(children),
                totalChapters = children.size,
                lastChapterIndex = children.count { it.isCompleted },
                lastOpenedDate = children.mapNotNull { it.lastOpenedDate }
                    .maxOrNull() ?: parent.lastOpenedDate
            )
        )
    }

    override suspend fun delete(book: Book) {
        // Deleting a bundle is deleting its row (the manifest
        // and extracted copies are swept by the removal path);
        // a virtual child alone is never deletable.
        if (parseBundleChildId(book.id) != null) return
        dao.delete(book.toEntity())
    }

    override suspend fun finishedCount(): Int =
        dao.allBooks().first().count { !it.isPrivate && isCompleted(it) }

    override fun isSourceAvailable(context: Context, book: Book): Boolean {
        capture(context)
        return InPlaceSource.isSourceAvailable(context, book.toEntity())
    }

    override fun isExternalFile(book: Book): Boolean =
        InPlaceSource.isExternalFile(book.toEntity())

    override suspend fun resolveBookFile(context: Context, book: Book): File {
        capture(context)
        parseBundleChildId(book.id)?.let { (bundleId, innerKey) ->
            return resolveBundleChildFile(context, bundleId, innerKey)
        }
        return InPlaceSource.resolve(context, book.toEntity()) { hash ->
            // A hash discovered while resolving (working-copy
            // build or sidecar hit) is recorded through the
            // single F2 rule: first knowledge persists, a real
            // change persists AND resets progress, unchanged is
            // a no-op. Never the old null-only persist, which
            // left a stale hash on the row after an edit.
            noteContentHash(book.id, hash)
        }
    }

    /**
     * Resolves a bundle inner file to a real File: the bundle
     * archive resolves exactly as the bundle row would (stored
     * copy, in-place file, or working copy), then the ONE
     * chosen entry is extracted on demand into the bundle
     * cache — never the whole archive upfront. Extraction is
     * bounded and CRC-verified ([DocumentBundle.extract]); a
     * corrupt entry throws IOException into the reader's
     * existing error screen.
     */
    private suspend fun resolveBundleChildFile(
        context: Context,
        bundleId: String,
        innerKey: String
    ): File {
        val parent = dao.getById(bundleId)
            ?: throw java.io.IOException("bundle not found: $bundleId")
        val child = BundleStore(context).child(bundleId, innerKey)
            ?: throw java.io.IOException("bundle entry not found: $innerKey")
        val archive = InPlaceSource.resolve(context, parent) { hash ->
            noteContentHash(bundleId, hash)
        }
        return DocumentBundle.extract(
            archive,
            child.entry,
            BundleStore.extractedFile(context, bundleId, child),
            File(context.cacheDir, "nested-archives")
        )
    }

    override suspend fun noteContentHash(
        id: String,
        freshHash: String
    ): ContentHashChange {
        // A bundle child's hash is the extracted inner file's:
        // it must never be recorded against (or reset) the
        // bundle row. The child's identity already carries its
        // CRC, so there is nothing to note.
        if (parseBundleChildId(id) != null) return ContentHashChange.UNCHANGED
        val cur = dao.getById(id) ?: return ContentHashChange.NO_BOOK
        return when (contentHashChange(cur.contentHash, freshHash)) {
            ContentHashChange.FIRST_KNOWN -> {
                dao.update(cur.copy(contentHash = freshHash))
                ContentHashChange.FIRST_KNOWN
            }
            ContentHashChange.UNCHANGED -> ContentHashChange.UNCHANGED
            ContentHashChange.CHANGED -> {
                // New content identity: the old progress belongs
                // to the old content and must not survive onto
                // the new one (F2: new content is never mistaken
                // as completed). The ledger is untouched — keyed
                // by content hash, the old entry stays under the
                // old key and the new content starts from zero.
                dao.update(
                    cur.copy(
                        contentHash = freshHash,
                        lastChapterIndex = 0,
                        lastOpenedDate = null,
                        lastAnchor = null,
                        // Bundle aggregate belongs to the old
                        // archive revision; the bundle list
                        // re-lists and repairs it (inner
                        // identities are CRC-keyed, so unchanged
                        // files keep their progress there).
                        bundleProgress = 0
                    )
                )
                // The row reset alone was incomplete: the vertical
                // in-section position lives in ReaderExtras and
                // could drag the new content back to the old
                // chapter/fraction on first open. Clear it too
                // (bookmarks/highlights are kept, as on a manual
                // progress reset). Best-effort: no captured
                // Context yet means resolve has not run on this
                // instance, in which case there is no open reader
                // to mislead and the next resolve re-reports.
                appContext?.let { ctx ->
                    runCatching { ReaderExtrasStore(ctx).clearSectionPosition(id) }
                        .onFailure {
                            DiagLog.w(
                                "NovelfaRepo",
                                "clearSectionPosition failed for $id", it
                            )
                        }
                }
                ContentHashChange.CHANGED
            }
            ContentHashChange.NO_BOOK -> ContentHashChange.NO_BOOK
        }
    }

    override suspend fun backfillCover(context: Context, book: Book, resolvedFile: File) {
        capture(context)
        // Inner files share the bundle cover; never backfill
        // the bundle row from one child's first page.
        if (parseBundleChildId(book.id) != null) return
        CoverBackfill.backfill(context, dao, book.toEntity(), resolvedFile)
    }

    override suspend fun backfillDirectPdf(context: Context, book: Book) {
        capture(context)
        CoverBackfill.backfillDirectPdf(context, dao, book.toEntity())
    }

    override suspend fun backfillDirectCbz(context: Context, book: Book, seekable: SeekableZip) {
        capture(context)
        CoverBackfill.backfillDirectCbz(context, dao, book.toEntity(), seekable)
    }
}
