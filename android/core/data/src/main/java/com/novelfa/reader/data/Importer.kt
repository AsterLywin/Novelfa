package com.novelfa.reader.data

import android.content.Context
import android.content.Intent
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import com.novelfa.reader.R
import com.novelfa.reader.domain.ContentHashChange
import com.novelfa.reader.domain.contentHashChange
import com.novelfa.reader.model.ParsedBook
import com.novelfa.reader.parser.BookFormat
import com.novelfa.reader.parser.CacheStamp
import com.novelfa.reader.parser.PdfParser
import com.novelfa.reader.parser.CbzBook
import com.novelfa.reader.parser.DocumentBundle
import com.novelfa.reader.parser.Fb2Parser
import com.novelfa.reader.parser.NestedArchive
import com.novelfa.reader.parser.engine.CbzEngine
import com.novelfa.reader.parser.engine.RarEngine
import com.novelfa.reader.parser.engine.SevenZEngine
import com.novelfa.reader.parser.engine.TarEngine
import com.novelfa.reader.parser.engine.MobiEngine
import com.novelfa.reader.parser.RarNative
import com.novelfa.reader.parser.engine.DocxEngine
import com.novelfa.reader.parser.engine.EpubEngine
import com.novelfa.reader.parser.engine.Fb2Engine
import com.novelfa.reader.parser.engine.RtfEngine
import com.novelfa.reader.parser.engine.TxtEngine
import com.novelfa.reader.parser.engine.ZipEngine
import com.novelfa.reader.parser.engine.ZipKind
import com.novelfa.reader.parser.PdfPasswordRequiredException
import com.novelfa.reader.parser.PdfPasswordWrongException
import com.novelfa.reader.parser.PdfUnsupportedEncryptionException
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID
import java.util.zip.ZipException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.CoroutineContext

/**
 * MIME types the in-app pickers offer. Kept here (not in the UI files)
 * so the library and collections pickers can never drift apart.
 * File managers may still hand the app anything via ACTION_VIEW; the
 * importer itself validates the format and rejects the rest.
 */
val SUPPORTED_BOOK_MIME_TYPES = arrayOf(
    "application/epub+zip",
    "application/epub",
    "text/plain",
    "text/markdown",
    "text/x-markdown",
    "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    // CBZ/ZIP image books: providers report these under several
    // types (a .cbz often arrives as application/zip), so all four
    // are listed — the importer itself still validates the format
    // and rejects anything that is not a real book archive.
    "application/zip",
    "application/x-zip-compressed",
    "application/x-cbz",
    "application/vnd.comicbook+zip",
    // CBR/RAR image books: a .cbr/.rar often arrives as
    // application/x-rar-compressed (or vnd.rar); the importer
    // itself still validates the content and rejects anything
    // that is not a real RAR archive.
    "application/x-rar",
    "application/x-rar-compressed",
    "application/vnd.rar",
    "application/vnd.comicbook-rar",
    "application/x-cbr",
    // CB7/7z and CBT/TAR image books, MOBI/AZW3 ebooks.
    "application/x-7z-compressed",
    "application/vnd.comicbook+7z",
    "application/x-cb7",
    "application/x-tar",
    "application/vnd.comicbook+tar",
    "application/x-cbt",
    "application/x-mobipocket-ebook",
    "application/vnd.amazon.ebook",
    "application/vnd.amazon.mobi8-ebook",
    // FictionBook and RTF: the common MIME types file managers
    // and providers report for .fb2/.fbz/.rtf picks.
    "application/x-fictionbook+xml",
    "application/x-fictionbook",
    "application/rtf",
    "text/rtf",
    // Generic binary: this is the entry that actually makes CBZ
    // (and CBR, FB2, FBZ) selectable in the in-app picker. Android's
    // MimeTypeMap — the table the system file picker uses to report
    // a file's type — has NO entry for cbz, cbr, fb2 or fbz
    // (verified against AOSP libcore MimeUtils: no "cbz"/"cbr"
    // anywhere in the table), so a .cbz on device storage is
    // reported as application/octet-stream and the picker greys it
    // out unless that type is in the filter. The application/x-cbz
    // and vnd.comicbook+zip entries above cannot fix that on their
    // own: no provider reports them for a plain file on disk.
    // The importer still validates content and rejects anything
    // that is not a real book, so picking a random binary only
    // yields a clean "unsupported format" error. This entry belongs
    // ONLY here (the in-app picker): it must never be added to the
    // manifest ACTION_VIEW filter, or Android would offer Novelfa
    // for every unknown binary from file managers.
    "application/octet-stream"
)

class ImportException(
    message: String,
    /** Localized user-facing message, resolved by the thrower via resources. */
    val messageFa: String,
    cause: Throwable? = null
) : Exception(message, cause)

/**
 * Password prompt the UI supplies for encrypted PDFs: the file name and
 * whether a previous attempt was wrong, returning the password or null
 * when the user cancels. Null (no UI attached) means only permission-only
 * files — empty user password — can open.
 */
typealias PdfPasswordProvider = suspend (fileName: String, retry: Boolean) -> String?

/**
 * Per-import stage timer (step 1 of the import-speed work):
 * logcat-only, no UI strings. Each stage transition logs how long
 * the previous stage took, and the import end logs the total, so
 * a slow import on a real phone names its stage instead of
 * leaving the next optimization to guesswork. Tag: NovelfaImport.
 */
private class ImportStageTimer(private val label: String) {
    private val startMs = SystemClock.elapsedRealtime()
    private var lastMs = startMs
    private var lastStage: String? = null

    fun mark(stage: String?) {
        val now = SystemClock.elapsedRealtime()
        lastStage?.let {
            Log.d("NovelfaImport", "$label stage=$it ms=${now - lastMs}")
        }
        lastStage = stage
        lastMs = now
    }

    fun finish() {
        val now = SystemClock.elapsedRealtime()
        lastStage?.let {
            Log.d("NovelfaImport", "$label stage=$it ms=${now - lastMs}")
        }
        Log.d("NovelfaImport", "$label total ms=${now - startMs}")
    }
}

/** Copy/hash buffer for SAF streams (step 2): 8KB caused a syscall
 * per chunk on providers that drip-feed; 64KB is the same size the
 * stored-file hash already used, and costs one small allocation. */
private const val COPY_BUFFER_SIZE = 64 * 1024

class Importer(
    private val context: Context,
    private val db: ReaderDb,
    /** Settings toggle (null in unit tests = fast import ON, see below). */
    private val prefs: PrefsStore? = null
) {

    private val recordStore by lazy { ReadingRecordStore.getInstance(context) }

    /**
     * Background scope for deferred generated covers (fast import only):
     * deliberately NOT a child of the import coroutine — the import dialog
     * must close as soon as the book is saved, while the cover still
     * builds and lands via the library Flow. Best-effort only: a failed
     * or interrupted cover job leaves the book coverless, never failing
     * an import that already succeeded.
     *
     * The scope itself is unbounded (Dispatchers.IO), so the deferred
     * cover jobs run on [coverDispatcher] instead: each generation
     * holds a 600x900 ARGB_8888 bitmap (~2.2 MB), and a 138-book
     * import used to launch 138 such jobs at once — up to 64 in
     * flight on IO threads, a memory spike that crashed the app.
     * Two at a time bounds the spike to ~4.4 MB and spreads the
     * Room updates; the rest queue as cheap suspended coroutines.
     */
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val coverDispatcher = Dispatchers.IO.limitedParallelism(2)

    /**
     * SHA-256 of the bytes actually copied, keyed by the new book id
     * (fast import only). Lets [applyReadingRecord] and the PDF
     * record-chapter lookup reuse the copy pass instead of re-reading
     * the whole stored file. Removed on use by [applyReadingRecord];
     * falls back to a file hash when absent (old imports, a new
     * Importer instance), so correctness never depends on this map.
     */
    private val importHashes = ConcurrentHashMap<String, String>()

    companion object {
        /** Once-per-process guard for [backfillDeferredHashes]. */
        private val backfillStarted = AtomicBoolean(false)
    }

    /** Settings toggle, read once per import (default ON when no prefs). */
    private suspend fun fastImportEnabled(): Boolean =
        prefs?.fastImportNow() ?: true

    /** In-place import toggle, read once per import (default OFF when no prefs). */
    private suspend fun inPlaceImportEnabled(): Boolean =
        prefs?.inPlaceImportNow() ?: false

    /**
     * Best-effort release of an in-place book's persistable
     * permission (see InPlaceSource) — but ONLY when no remaining
     * library row still points at the same Uri. Duplicate rows can
     * share one source (re-import before dedupe, relink onto an
     * already-imported file); releasing on delete/replace/failed
     * import used to strand the surviving row with a dead grant.
     * Callers delete/update their own row first, so any row still
     * matching here is a different book that needs the grant.
     */
    suspend fun releaseInPlacePermission(sourceUri: String?) {
        if (sourceUri.isNullOrBlank()) return
        val stillUsed = runCatching {
            db.bookDao().allBooks().first().any { it.sourceUri == sourceUri }
        }.getOrDefault(true)
        if (stillUsed) return
        // A folder-imported book's child-document Uri holds
        // no grant of its own, so this release is a no-op for
        // it — deliberately: the shared tree grant must
        // survive deleting one chapter of the series.
        InPlaceSource.releasePermission(context, sourceUri)
    }

    /**
     * True when [uri] is a document inside a folder whose
     * persistable tree grant this app already holds (the
     * series-folder import). Document ids of the external
     * storage provider are path-like ("primary:Manga/Series"
     * tree, "primary:Manga/Series/ch1.cbz" child), so
     * ancestry is a prefix test on a path boundary — a
     * sibling folder whose name merely starts with the tree
     * name ("Series2") must not match. Providers with opaque
     * ids simply never match and keep the copy fallback.
     */
    private fun hasPersistedTreeGrant(uri: Uri): Boolean {
        if (!DocumentsContract.isTreeUri(uri)) return false
        val documentId = runCatching {
            DocumentsContract.getDocumentId(uri)
        }.getOrNull() ?: return false
        return context.contentResolver.persistedUriPermissions.any { permission ->
            permission.isReadPermission && runCatching {
                DocumentsContract.getTreeDocumentId(permission.uri)
            }.getOrNull()?.let { treeId ->
                isDocumentUnderTree(documentId, treeId)
            } == true
        }
    }

    /**
     * Re-points an in-place book at a new location of the same
     * file. Returns false (and changes nothing) when the book is
     * not in-place, the new Uri cannot be read, or a `content://`
     * Uri refuses a persistable permission — the old source stays
     * in place in all of those cases, so a failed relink never
     * strands a book with a dead source. On success the old
     * working copy and chapter cache are dropped, the old
     * persistable permission is released, and the next open
     * rebuilds everything from the new location.
     */
    suspend fun relinkBook(bookId: String, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val book = db.bookDao().getById(bookId) ?: return@withContext false
        if (!book.isInPlace()) return@withContext false
        // Validate BEFORE touching the row: the new source must
        // exist, be readable, and sniff as the same format family
        // as the book. The old code accepted any Uri and cleared
        // the hash, so picking the wrong file kept the old book's
        // progress on a different book with no reset.
        if (!isReadableRelinkTarget(book, uri)) return@withContext false
        if (uri.scheme == "content") {
            val persisted = runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }.isSuccess
            if (!persisted) return@withContext false
        }
        val newPath = when (uri.scheme) {
            "file" -> uri.path ?: return@withContext false
            "content" -> {
                val ext = (displayNameOf(uri) ?: "").substringAfterLast('.', "")
                InPlaceSource.workingFile(context.cacheDir, bookId, ext).absolutePath
            }
            else -> return@withContext false
        }
        val oldSource = book.sourceUri
        db.bookDao().update(
            // A new location means a new file: the old content
            // hash must not survive the relink, or duplicate
            // detection and record restore would match the
            // previous file's content.
            book.copy(sourceUri = uri.toString(), filePath = newPath, contentHash = null)
        )
        runCatching {
            InPlaceSource.workingDir(context.cacheDir, bookId).deleteRecursively()
        }
        runCatching {
            File(context.filesDir, "epub_open" + File.separatorChar + bookId)
                .takeIf { it.isDirectory }?.deleteRecursively()
        }
        // Bundle: extracted inner copies belong to the old
        // archive revision; the manifest re-lists on next open
        // and CRC-keyed identities keep changed entries fresh.
        runCatching {
            BundleStore.extractedDir(context, bookId)
                .takeIf { it.isDirectory }?.deleteRecursively()
        }
        if (oldSource != null && oldSource != uri.toString()) {
            // Checked release: another row may share the old Uri.
            releaseInPlacePermission(oldSource)
        }
        true
    }

    /**
     * Relink target check: readable head sample whose sniffed
     * format matches the book's expected format (from its
     * original file name, else its stored path). Zip-container
     * formats (EPUB/CBZ/ZIP/DOCX/FBZ) sniff interchangeably from
     * the head alone, so they form one family; the extension of
     * the picked file must still agree with the book's when both
     * are known. A book with no known format only needs a
     * readable, sniffable file.
     */
    private fun isReadableRelinkTarget(book: BookEntity, uri: Uri): Boolean {
        val head = ByteArray(8192)
        var headLen = 0
        val readOk = runCatching {
            when (uri.scheme) {
                "file" -> {
                    val f = uri.path?.let { File(it) } ?: return@runCatching false
                    if (!f.isFile || !f.canRead()) return@runCatching false
                    f.inputStream().use { input ->
                        while (headLen < head.size) {
                            val n = input.read(head, headLen, head.size - headLen)
                            if (n < 0) break
                            headLen += n
                        }
                    }
                    true
                }
                "content" -> {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        while (headLen < head.size) {
                            val n = input.read(head, headLen, head.size - headLen)
                            if (n < 0) break
                            headLen += n
                        }
                    } ?: return@runCatching false
                    true
                }
                else -> false
            }
        }.getOrDefault(false)
        if (!readOk || headLen == 0) return false
        val pickedName = displayNameOf(uri) ?: uri.lastPathSegment ?: ""
        val sniffed = InPlaceSource.sniffFormat(head, headLen, pickedName)
            ?: return false
        val expectedName = book.originalFileName?.takeIf { it.isNotBlank() }
            ?: book.filePath.substringAfterLast('/')
        val expected = BookFormat.fromExtension(expectedName) ?: return true
        val zipFamily = setOf(
            BookFormat.EPUB, BookFormat.CBZ, BookFormat.ZIP,
            BookFormat.DOCX, BookFormat.FBZ
        )
        if (expected in zipFamily && sniffed in zipFamily) {
            // Container family matches; still require the picked
            // extension to agree when it names a known format, so
            // an EPUB cannot silently become a CBZ (or vice versa).
            val pickedFormat = BookFormat.fromExtension(pickedName)
            return pickedFormat == null || pickedFormat == expected ||
                (expected == BookFormat.ZIP && pickedFormat == BookFormat.CBZ) ||
                (expected == BookFormat.CBZ && pickedFormat == BookFormat.ZIP)
        }
        if (expected == BookFormat.CBR || expected == BookFormat.RAR) {
            return sniffed == BookFormat.CBR || sniffed == BookFormat.RAR
        }
        if (expected == BookFormat.CB7 || expected == BookFormat.SEVEN_Z) {
            return sniffed == BookFormat.CB7 || sniffed == BookFormat.SEVEN_Z
        }
        if (expected == BookFormat.CBT || expected == BookFormat.TAR) {
            return sniffed == BookFormat.CBT || sniffed == BookFormat.TAR
        }
        if (expected == BookFormat.MOBI || expected == BookFormat.AZW3) {
            return sniffed == BookFormat.MOBI || sniffed == BookFormat.AZW3
        }
        if (expected == BookFormat.TXT || expected == BookFormat.MARKDOWN) {
            return sniffed == BookFormat.TXT || sniffed == BookFormat.MARKDOWN
        }
        return sniffed == expected
    }

    /**
     * Applies a stored reading record to a freshly imported book, if one
     * matches by file hash or EPUB identifier. Returns true when the
     * book's reading state was restored. Cheap no-op when the store is
     * empty (no restore has ever brought records in).
     */
    suspend fun applyReadingRecord(bookId: String): Boolean = withContext(Dispatchers.IO) {
        if (recordStore.isEmpty()) return@withContext false
        val dao = db.bookDao()
        val book = dao.getById(bookId) ?: return@withContext false
        if (book.isPrivate) return@withContext false
        // A bundle's progress lives per inner file in the
        // manifest, which records do not carry: applying a
        // single-book record would invent an aggregate the
        // inner files never earned. Bundles start fresh on
        // re-import (documented limitation).
        if (book.bundleCount > 0) return@withContext false
        val file = File(book.filePath)
        // The import hash is consulted BEFORE the file check: a
        // `content://` in-place book has no working copy yet (it is
        // materialized on first open), so requiring the file here
        // would silently drop its saved reading record on
        // re-import. Next is the persisted content hash (step 2):
        // it answers without re-reading the stored file at all.
        // The file hash is only the last fallback; readEpubIdentifier
        // is null-safe on a missing file (it catches the ZipFile
        // failure). Remove on use: the hash is only needed for
        // the restore right after import, so the map never grows
        // past imports whose restore has not run yet (normally
        // zero or one).
        val hash = importHashes.remove(bookId)
            ?: book.contentHash
            ?: if (!file.isFile) return@withContext false else sha256OfFile(file)
        val record = recordStore.find(
            hash, readEpubIdentifier(file)
        ) ?: return@withContext false
        val updated = applyRecordTo(book, record) ?: return@withContext false
        dao.update(updated)
        true
    }

    /**
     * Saves a book's reading record into the store before the book is
     * removed, so re-importing the same file later restores its place.
     * Private books are never recorded (their titles must not leak into
     * restorable data).
     */
    suspend fun captureReadingRecord(bookId: String) = withContext(Dispatchers.IO) {
        val book = db.bookDao().getById(bookId) ?: return@withContext
        if (book.isPrivate) return@withContext
        if (book.bundleCount > 0) return@withContext
        val file = File(book.filePath)
        val record = when {
            file.isFile -> readingRecordFor(book, sha256OfFile(file), readEpubIdentifier(file))
            !book.contentHash.isNullOrBlank() -> readingRecordFor(book, book.contentHash, null)
            else -> null
        } ?: return@withContext
        // The book is still present, so its pin state is
        // authoritative: capturing an unpinned book must clear a
        // stale pinned orphan, or re-import would resurrect the pin.
        recordStore.upsert(record, authoritativePin = true)
    }

    /**
     * Phase 2 (ADR-4 / DB-01): the keys identifying one book's
     * content for privacy filtering — its recorded content hash,
     * the live file's hash when the file is readable, and its EPUB
     * identifier when one can be read. A record captured from an
     * older version of the file still matches by EPUB identifier;
     * a changed non-EPUB file leaves an unmatchable orphan, which
     * is a documented limitation (its hash is simply unknown).
     */
    private fun contentKeysFor(book: BookEntity): BookContentKeys {
        val hashes = mutableSetOf<String>()
        book.contentHash?.takeIf { it.isNotBlank() }?.let { hashes += it }
        val epubIds = mutableSetOf<String>()
        val file = File(book.filePath)
        if (file.isFile) {
            runCatching { sha256OfFile(file) }.getOrNull()?.let { hashes += it }
            runCatching { readEpubIdentifier(file) }.getOrNull()?.let { epubIds += it }
        }
        return BookContentKeys(hashes, epubIds)
    }

    /** Content keys of one book, for privacy filtering (see [contentKeysFor]). */
    private data class BookContentKeys(
        val hashes: Set<String>,
        val epubIds: Set<String>
    )

    /**
     * Phase 2 (ADR-4 / DB-01): purge every orphan record identifying
     * this book — run when a book is privatized and when a private
     * book is deleted, so no record of it can leak into a later
     * backup. The row must still exist (this runs before removal).
     * Idempotent: purging nothing is a silent no-op.
     */
    suspend fun purgeReadingRecord(bookId: String) = withContext(Dispatchers.IO) {
        val book = db.bookDao().getById(bookId) ?: return@withContext
        val keys = contentKeysFor(book)
        if (keys.hashes.isEmpty() && keys.epubIds.isEmpty()) return@withContext
        recordStore.removeMatching(keys.hashes, keys.epubIds)
    }

    /**
     * Phase 2 (ADR-4 / DB-01): the content hashes to remember in
     * the confidential private list when a private book is
     * deleted (see PrefsStore.privateContentHashesNow). The row
     * must still exist (this runs before removal).
     */
    suspend fun privateContentHashes(bookId: String): Set<String> = withContext(Dispatchers.IO) {
        val book = db.bookDao().getById(bookId) ?: return@withContext emptySet()
        contentKeysFor(book).hashes
    }

    /**
     * Phase 2 (DB-03): clear one book's reader-extras keys
     * (see ReaderExtrasStore.clearBook). A failure here must not
     * fail the book's removal, but it must not be silent either.
     */
    suspend fun clearBookExtras(bookId: String) = withContext(Dispatchers.IO) {
        runCatching { ReaderExtrasStore(context).clearBook(bookId) }
            .onFailure { DiagLog.w("NovelfaImporter", "clearBookExtras failed for $bookId", it) }
        // Document bundle: every inner file's extras (bookmarks,
        // highlights, quotes, positions — keyed by the virtual
        // child ids), the manifest, the extracted inner copies
        // and each child's converted-chapter cache die with the
        // bundle. Delete bundle = delete all, nothing orphaned.
        runCatching {
            val store = BundleStore(context)
            val children = store.state(bookId)
            if (children.isNotEmpty()) {
                val extras = ReaderExtrasStore(context)
                for (child in children) {
                    val childId = bundleChildId(bookId, child.entry)
                    extras.clearBook(childId)
                    runCatching { prefs?.removeReaderTheme(childId) }
                    runCatching {
                        File(context.filesDir, "epub_open" + File.separatorChar + childId)
                            .takeIf { it.isDirectory }?.deleteRecursively()
                    }
                }
                store.clear(bookId)
                runCatching {
                    BundleStore.extractedDir(context, bookId)
                        .takeIf { it.isDirectory }?.deleteRecursively()
                }
            }
        }.onFailure {
            DiagLog.w("NovelfaImporter", "clear bundle extras failed for $bookId", it)
        }
    }

    /**
     * Bundle progress reset: every inner file back to unread
     * (manifest progress + each child's in-section position);
     * bookmarks/highlights survive, exactly as a normal book's
     * reset. The bundle row's aggregate is reset by the caller
     * through the normal reset path.
     */
    suspend fun clearBundleProgress(bookId: String) = withContext(Dispatchers.IO) {
        runCatching {
            val store = BundleStore(context)
            val children = store.resetProgress(bookId)
            val extras = ReaderExtrasStore(context)
            for (child in children) {
                extras.clearSectionPosition(bundleChildId(bookId, child.entry))
            }
        }.onFailure {
            DiagLog.w("NovelfaImporter", "clearBundleProgress failed for $bookId", it)
        }
    }

    /** Progress reset only: clears the vertical in-section position, nothing else. */
    suspend fun clearSectionPosition(bookId: String) = withContext(Dispatchers.IO) {
        runCatching { ReaderExtrasStore(context).clearSectionPosition(bookId) }
            .onFailure { DiagLog.w("NovelfaImporter", "clearSectionPosition failed for $bookId", it) }
    }

    /**
     * Imports one book in any supported format (EPUB, TXT, PDF, Markdown,
     * DOCX, FB2/FBZ, RTF, CBZ, ZIP, CBR, RAR). Every format is imported through its own
     * rendering engine (see parser/engine): EPUB, DOCX, FB2/FBZ and
     * book-carrying ZIPs contribute metadata only at import (title, a
     * chapter count carried by the container, a single-entry cover) and
     * are fully parsed at first open; TXT/Markdown/RTF are parsed here
     * because their single-pass parse IS the reader's open cache; PDF and
     * image archives were already lazy. The ORIGINAL file is what
     * gets stored, with its real extension, so backups and re-opens keep
     * working from the source format, not from a lossy conversion.
     */
    suspend fun importBook(
        sourceUri: Uri,
        overwrite: Boolean = false,
        passwordProvider: PdfPasswordProvider? = null,
        // Instant reading (خوندن درجا): a file opened from outside
        // the app is always read where it lives, whatever the
        // in-place toggle says — ComicScreen opens the file directly
        // in its reader and only copies on failure, and this path
        // does the same (register-only for content://, no copy at
        // all for file://). Manual import keeps the toggle.
        forceInPlace: Boolean = false,
        // Stage reporter for the import dialog (null = no reporting):
        // the dialog shows which step a stuck import sits in, so a
        // "never finishes" report names the step instead of guessing.
        // Values: "copy", "decrypt", "validate", "save"; null resets.
        onStage: ((String?) -> Unit)? = null,
        // SHA-256 of the source bytes, already computed by the
        // caller's duplicate screen (LibraryViewModel hashes every
        // pick before importing it). Reusing it makes the whole
        // import a single hash pass: without it the copy digest /
        // in-place file hash / deferred background hash re-read or
        // re-digested the same bytes a second time. Null = unknown,
        // compute as before. An encrypted PDF still replaces it
        // with the decrypted bytes' hash below.
        knownContentHash: String? = null
    ): String = withContext(Dispatchers.IO) {
        // Captured once: the blocking steps below (file copy, native
        // open, hashing) have no suspension point, so without an
        // explicit check the dialog's Cancel could not interrupt them
        // at all — the job was cancelled but the work ran on.
        val ioCtx = currentCoroutineContext()
        // Stage timing (step 1): every onStage call below also marks
        // the timer, so the dialog's stage names double as the
        // measurement — no separate instrumentation path to drift.
        val timer = ImportStageTimer("import")
        val reportStage: (String?) -> Unit = { s ->
            timer.mark(s)
            onStage?.invoke(s)
        }
        // Read once per import: the toggle only affects imports started
        // after it changes; a book already importing keeps its mode.
        val fastImport = fastImportEnabled()
        reportStage(null)
        // When overwriting, find and delete the existing book with the same
        // original file name first.
        if (overwrite) {
            val displayName = displayNameOf(sourceUri)
            if (displayName != null) {
                // The caller (ViewModel) handles the DB; we just need the
                // file replaced. The old book entry is deleted by the ViewModel
                // via removeBook before calling this with overwrite=true.
            }
        }
        val id = UUID.randomUUID().toString()
        // In-place mode, read once per import like fastImport: the
        // toggle only affects imports started after it changes.
        // forceInPlace (instant reading) overrides the toggle: an
        // external open is always in place, copy only as fallback.
        val wantInPlace = forceInPlace || inPlaceImportEnabled()
        val booksDir = File(context.filesDir, "books").apply { mkdirs() }
        val tmpDest = File(booksDir, "$id.tmp")
        // Reader-open cache. Only TXT/Markdown are filled HERE at
        // import time (their parse output IS this cache, so the first
        // open reuses it via the stamp). For EPUB, DOCX and
        // book-carrying ZIPs this directory is only scratch for a
        // single-entry cover at import; the first open fills it by
        // parsing through the format's engine, and the stamp is
        // written by openParsed, not here. A failed import deletes
        // it again (see the catch blocks); the startup prune removes
        // it if the book row ever disappears.
        val openCacheDir = File(context.filesDir, "epub_open/$id")
        // Assigned inside the try (extension known only after sniffing);
        // the failure paths below delete whichever file got created.
        var dest: File? = null
        // Rollback state for failures AFTER the row/cover exist:
        // the catch blocks used to delete dest but leave the row
        // pointing at the deleted file, plus an orphan cover.
        var insertedRow: BookEntity? = null
        var savedCoverPath: String? = null
        // NonCancellable: the CancellationException path must still
        // be able to delete the row it just inserted.
        val rollbackInserted: suspend () -> Unit = {
            withContext(NonCancellable) {
                insertedRow?.let { row ->
                    runCatching { db.bookDao().delete(row) }
                        .onFailure {
                            DiagLog.w("NovelfaImporter", "rollback row delete failed for $id", it)
                        }
                }
                savedCoverPath?.let { runCatching { File(it).delete() } }
            }
        }
        // Lazy-PDF chapter count from a saved reading record, when
        // one exists for this exact content (see the PDF branch).
        var recordChapters: Int? = null
        // Native image-book page count (CBZ/ZIP): known at import
        // from the archive listing alone, so unlike lazy PDFs the
        // row carries the real count from the start.
        var imageBookPages: Int? = null
        // Fail fast on absurd picks instead of filling internal storage with
        // the unbounded SAF copy below.
        val pickedSize = queryDisplaySize(sourceUri)
        if (pickedSize != null && pickedSize > MAX_BOOK_BYTES) {
            throw ImportException(
                "Book too large: $pickedSize bytes",
                messageFa = context.getString(R.string.import_error_too_large)
            )
        }
        // In-place `content://` import: take the persistable read
        // permission FIRST, because the register-only path below
        // stores the Uri and re-opens it on every future read.
        // If the picker did not grant a persistable permission
        // (some providers don't), this is not an error — the import
        // simply falls through to the copy flow, so the book still
        // imports, just as a stored copy.
        if (wantInPlace && sourceUri.scheme == "content") {
            // A child document of a picked series folder
            // (FolderScanner) cannot take a persistable grant
            // of its own — Android only persists the TREE
            // grant — but that tree grant already covers it
            // across reboots. Recognising it is what keeps a
            // folder import in place instead of silently
            // copying every chapter.
            val persisted = runCatching {
                context.contentResolver.takePersistableUriPermission(
                    sourceUri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }.isSuccess || hasPersistedTreeGrant(sourceUri)
            if (persisted) {
                // A failed in-place import must not keep the grant:
                // the book was never registered, so the permission
                // serves nothing — and every leak is one grant
                // closer to Android's 128-grant cap, after which
                // new in-place imports silently fall back to
                // copies (or fail to take the grant at all). The
                // copy flow below cleans up after itself in its
                // own catch blocks; this early return sits outside
                // them, so the release lives here.
                try {
                    return@withContext importInPlaceContent(sourceUri, id, fastImport, ioCtx, reportStage, knownContentHash)
                } catch (e: CancellationException) {
                    releaseInPlacePermission(sourceUri.toString())
                    throw e
                } catch (e: Exception) {
                    releaseInPlacePermission(sourceUri.toString())
                    throw e
                }
            }
        }
        // In-place `file://` import: the real file is the book.
        // No copy is made at all — the branches below run against
        // it directly (metadata only; they never write to it, with
        // one guarded exception in the PDF branch). Encrypted PDFs
        // are the exception: the reader has no password dialog at
        // open time, so today they are stored decrypted — an
        // in-place import of one falls back to the copy flow.
        // The probe used to cost a full readBytes for file://
        // PDFs (and the PDF branch paid the same read again for
        // its decrypt check); since step 3 it is a trailer-only
        // seek probe (PdfParser.maybeEncryptedFile), so a plain
        // PDF pays no full read anywhere at import.
        var inPlaceFile: File? = null
        if (wantInPlace && sourceUri.scheme == "file") {
            val realFile = sourceUri.path?.let { File(it) }?.takeIf { it.isFile }
            if (realFile != null) {
                val looksPdf = BookFormat.detectStrongContent(realFile) == BookFormat.PDF
                val encrypted = if (looksPdf) PdfParser.maybeEncryptedFile(realFile) else false
                if (!encrypted) inPlaceFile = realFile
            }
        }
        // SHA-256 of the copied bytes (fast import only): computed
        // WHILE copying, so the duplicate/record/restore checks below
        // never re-read the file. OFF = null, preserving the old
        // re-read behaviour exactly.
        var copyHash: String? = null
        try {
            reportStage("copy")
            if (inPlaceFile != null) {
                // In-place file://: no copy at all. The hash (fast
                // import only) is computed from the real file, for
                // the same duplicate/record/restore checks the copy
                // pass served — one read, no write.
                copyHash = knownContentHash
                    ?: if (fastImport && inPlaceFile.length() <= MAX_BOOK_BYTES) {
                        runCatching { sha256OfFile(inPlaceFile) }.getOrNull()
                    } else null
                if (copyHash != null) importHashes[id] = copyHash
            } else {
                // A provider read can fail transiently (a pipe that
                // drops mid-stream, a slow FileProvider): one retry,
                // re-opening the stream from scratch and rewriting
                // the temp file, before the import fails. The
                // too-large ImportException is not an IOException,
                // so it is never retried; cancellation is not
                // caught at all. A partial temp file is deleted
                // between attempts so a retry never appends to it.
                for (copyAttempt in 1..2) {
                    try {
                        val copyDigest =
                            if (fastImport && knownContentHash == null) {
                                MessageDigest.getInstance("SHA-256")
                            } else null
                        context.contentResolver.openInputStream(sourceUri)?.use { input ->
                            tmpDest.outputStream().use { output ->
                                // Cap the copy even when the provider didn't report a size:
                                // copyTo with a byte budget instead of unbounded.
                                var remaining = MAX_BOOK_BYTES
                                var zeroReads = 0
                                val buf = ByteArray(COPY_BUFFER_SIZE)
                                while (true) {
                                    ioCtx.ensureActive()
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    if (n == 0) {
                                        // A provider that returns 0 forever (never
                                        // data, never EOF) used to spin this loop
                                        // eternally with no progress at all.
                                        if (++zeroReads > 10000) {
                                            throw IOException("stalled input stream: $sourceUri")
                                        }
                                        continue
                                    }
                                    zeroReads = 0
                                    remaining -= n
                                    if (remaining < 0) {
                                        throw ImportException(
                                            "Book too large: exceeds $MAX_BOOK_BYTES bytes",
                                            messageFa = context.getString(R.string.import_error_too_large)
                                        )
                                    }
                                    output.write(buf, 0, n)
                                    copyDigest?.update(buf, 0, n)
                                }
                            }
                        } ?: throw IOException("Cannot open input stream: $sourceUri")
                        // Short-copy guard: a provider stream can
                        // end early (a pipe that drops, a file
                        // still downloading) and the loop above
                        // stops cleanly at EOF with no error — the
                        // import would then register a truncated
                        // archive whose pages fail at first open.
                        // The provider's declared size is the
                        // check: when it is known, fewer copied
                        // bytes means an incomplete copy. This
                        // throws IOException so the retry above
                        // re-copies once, then the import fails
                        // loudly instead of registering a broken
                        // book. (Only the short direction is
                        // checked — a provider that under-reports
                        // its size must not fail a complete copy.)
                        if (pickedSize != null && tmpDest.length() < pickedSize) {
                            throw IOException(
                                "incomplete copy: expected $pickedSize bytes, " +
                                    "got ${tmpDest.length()}"
                            )
                        }
                        copyHash = knownContentHash
                            ?: copyDigest?.digest()?.joinToString("") { "%02x".format(it) }
                        if (copyHash != null) importHashes[id] = copyHash
                        break
                    } catch (e: IOException) {
                        tmpDest.delete()
                        if (copyAttempt == 2) throw e
                    }
                }
            }
            // Keep the original file name: when a book has no internal
            // title, the parser falls back to the file name — the UUID
            // name would show up as the book title otherwise.
            // (For file:// in-place books the real file name is
            // known directly; the SAF query returns nothing for a
            // file Uri, so the old code would have stored the UUID.)
            val displayName = inPlaceFile?.name ?: queryDisplayName(sourceUri) ?: id
            // Strong content signatures win over the extension: a
            // mislabelled file (DOCX named .pdf, EPUB named .docx)
            // must parse as what it IS, not fail as what it claims.
            // Plain-text formats have no signature, so their extension
            // still decides (see BookFormat.detectStrongContent).
            val sniffTarget = inPlaceFile ?: tmpDest
            val format = BookFormat.detectStrongContent(sniffTarget)
                ?: BookFormat.fromExtension(displayName)
                ?: BookFormat.detect(sniffTarget)
                ?: throw ImportException(
                    "Unsupported book format: $displayName",
                    messageFa = context.getString(R.string.import_error_unsupported_format)
                )
            dest = inPlaceFile ?: File(booksDir, "$id.${format.extension}")
            val destFile = dest!!
            if (inPlaceFile == null && !tmpDest.renameTo(destFile)) {
                tmpDest.copyTo(destFile, overwrite = true)
                tmpDest.delete()
            }
            openCacheDir.mkdirs()
            val chapterFallback: (Int) -> String = { n ->
                context.getString(R.string.chapter_fallback, n)
            }
            // Chapter count carried by a metadata-only engine
            // (EPUB spine count, DOCX heading estimate). Null means
            // the count is unknown until first open, as for lazy PDFs.
            var metadataChapterCount: Int? = null
            // True when a ZIP carries a book (not images): it is
            // neither a native image book nor a converted-cache book
            // at import — its first open extracts the chosen book
            // inside and parses it through that book's engine.
            var zipIsBook = false
            // Document bundle (ZIP with >= 2 documents): inner
            // count for the row + the manifest listing to store
            // once the row exists. Null/0 for every other shape.
            var bundleListing: com.novelfa.reader.parser.BundleListing? = null
            val parsed = if (format == BookFormat.EPUB) {
                // Engine metadata only: title + spine count + one
                // cover entry, straight out of the ZIP. The old path
                // unzipped the whole book and parsed every spine
                // item's title here; that was the long step for big
                // EPUBs, and the dialog sat on "copy" all through
                // it. The full parse now happens at first open,
                // where the reader already unzipped on a cache miss.
                reportStage("parse")
                val meta = try {
                    EpubEngine.metadata(destFile, displayName, openCacheDir) {
                        ioCtx.ensureActive()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    throw ImportException(
                        e.message ?: "invalid EPUB: $displayName",
                        messageFa = context.getString(R.string.import_error_bad_structure),
                        cause = e
                    )
                }
                metadataChapterCount = meta.chapterCount
                ParsedBook(title = meta.title, chapters = emptyList(), coverFile = meta.coverFile)
            } else if (format == BookFormat.PDF) {
                // LAZY import (the ReadEra/ComicScreen rule): import
                // time must not grow with the book. The old path ran
                // the full text extraction (every page) and, for
                // scanned books, rendered every page to JPEG here —
                // on a phone that is minutes for a big PDF, which is
                // exactly the "import never finishes" users report,
                // and the Cancel button could not interrupt the
                // blocking parse at all (no suspension point inside
                // it). Now import only:
                //  - decrypts when needed (fast crypto; the reader
                //    opens the stored file like any plain PDF after),
                //  - validates with a cheap native open (PdfRenderer
                //    page count — Pdfium, full spec), failing fast
                //    on files it cannot open,
                // and defers extraction + rendering to first open:
                // openParsed re-parses on a missing cache stamp, and
                // the first progress save persists the real chapter
                // count to the row. The book is in the library in
                // seconds; the first open pays the conversion cost
                // behind the reader's loading indicator instead.
                // Password-protected PDFs are stored DECRYPTED (see
                // resolvePdfDecryption): the reader then opens them
                // like any plain PDF, and the password itself is
                // never stored.
                ioCtx.ensureActive()
                reportStage("decrypt")
                // Step 3: an unencrypted PDF never pays a full read
                // here — the trailer probe answers from seeks
                // alone, and only a genuinely encrypted file goes
                // through the full read + decrypt path. In-place
                // files already passed the same probe above, so
                // they skip decryption entirely (and the guard
                // below still fails loudly if that ever changes).
                val decrypted = if (inPlaceFile != null) {
                    null
                } else if (!PdfParser.maybeEncryptedFile(destFile)) {
                    null
                } else {
                    resolvePdfDecryption(
                        destFile.readBytes(), displayName, passwordProvider
                    ) { ioCtx.ensureActive() }
                }
                if (decrypted != null) {
                    // The pre-check above guarantees this never fires
                    // for in-place files (encrypted PDFs fall back
                    // to the copy flow), but if it ever did, writing
                    // decrypted bytes over the user's own file would
                    // be silent data modification — fail loudly
                    // instead of doing it.
                    if (inPlaceFile != null) {
                        throw ImportException(
                            "Encrypted PDF cannot be read in place",
                            messageFa = context.getString(R.string.import_in_place_encrypted_pdf)
                        )
                    }
                    destFile.writeBytes(decrypted)
                    // The stored file is now the DECRYPTED bytes,
                    // so the content hash must be theirs, not the
                    // encrypted copy-pass hash. Keeping the old
                    // hash made the first open's resolve report a
                    // "changed" hash and reset the position, and
                    // record restore keyed on bytes that no longer
                    // exist anywhere.
                    copyHash = MessageDigest.getInstance("SHA-256")
                        .digest(decrypted)
                        .joinToString("") { "%02x".format(it) }
                    importHashes[id] = copyHash
                }
                ioCtx.ensureActive()
                reportStage("validate")
                pdfPageCountOrThrow(destFile, displayName)
                // First page as the cover (2026-11-05): a PDF's
                // library cover is its first page, not a generated
                // typographic cover — the old design kept generated
                // covers for copy PDFs because the engine reports
                // no embedded cover, but the cover was reported as
                // not detected. One page render is O(1): it does
                // not grow with the book, so lazy import still
                // holds. Best-effort: any failure leaves coverFile
                // null and the generated cover below applies.
                // Password PDFs are decrypted above, so the render
                // sees the plain file; file:// in-place books
                // render from the user's own file (read-only).
                val pdfCover = runCatching {
                    ioCtx.ensureActive()
                    CoverBackfill.pdfFirstPageCoverForFile(
                        context, destFile, openCacheDir
                    )
                }.getOrNull()
                // A re-imported file keeps its saved position: the
                // record is keyed by content hash, and the same
                // content parses to the same chapters, so the
                // record's chapter count IS this book's chapter
                // count — the row carries it until the first open
                // replaces it with the freshly parsed count. Without
                // a record the count stays 0 (unknown) until then.
                val hashForRecord = copyHash
                recordChapters = if (hashForRecord != null) {
                    // Reuse the copy-pass / caller-supplied hash:
                    // no second full read.
                    recordStore.find(hashForRecord, null)?.totalChapters
                        ?.takeIf { it > 0 }
                } else {
                    runCatching { sha256OfFile(destFile) }
                        .getOrNull()?.let { recordStore.find(it, null)?.totalChapters }
                        ?.takeIf { it > 0 }
                }
                ParsedBook(
                    title = File(displayName).nameWithoutExtension
                        .takeIf { it.isNotBlank() } ?: displayName,
                    chapters = emptyList(),
                    coverFile = pdfCover
                )
            } else if (format == BookFormat.CBZ) {
                // Native image book (manhwa/manga/comic): import only
                // lists the archive and extracts the first page as
                // the cover — no full extraction, no conversion, no
                // per-page work. The viewer decodes pages on demand
                // from the stored archive. A corrupt archive fails
                // here via the generic catch (localized import
                // error); an archive with no images fails cleanly
                // with the no-readable-sections message, exactly
                // like a text-less book used to.
                ioCtx.ensureActive()
                reportStage("validate")
                val meta = try {
                    CbzEngine.metadata(destFile, displayName, openCacheDir) {
                        ioCtx.ensureActive()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // A ZipException here means the archive could
                    // not be listed by ANY reader — not the platform
                    // reader, not the central-directory scan, not
                    // the local-header scan — so no page could be
                    // recovered at all. That is an incomplete
                    // download (or a file that is not an archive),
                    // not a readable book with a damaged page: say
                    // so, and say what fixes it, instead of the raw
                    // "zip END header not found".
                    val unreadable = generateSequence<Throwable>(e) { it.cause }
                        .any { it is ZipException }
                    // The file's real kind, from its first bytes:
                    // a RAR, 7z or PDF wearing a .cbz name fails
                    // every ZIP reader exactly like a truncated
                    // ZIP, but ComicScreen opens those natively —
                    // so the user must be told what the file IS,
                    // not told to re-download it.
                    val kind = CbzBook.archiveKind(destFile)
                    val messageFa = if (kind != "ZIP") {
                        context.getString(R.string.import_error_wrong_archive_type, kind)
                    } else if (unreadable) {
                        context.getString(R.string.import_error_incomplete_archive)
                    } else {
                        context.getString(R.string.import_error_bad_structure)
                    }
                    throw ImportException(
                        e.message ?: "invalid comic archive: $displayName",
                        messageFa = messageFa,
                        cause = e
                    )
                }
                imageBookPages = meta.chapterCount
                ParsedBook(title = meta.title, chapters = emptyList(), coverFile = meta.coverFile)
            } else if (format == BookFormat.CBR || format == BookFormat.RAR) {
                // Native image book (manhwa/manga/comic) in a RAR
                // container: the same shape as CBZ above — import
                // only lists the archive and extracts the first
                // page as the cover, never the whole archive. The
                // viewer decodes pages on demand through the
                // native unrar bridge. The failure shapes, in
                // order: a missing native lib (honest message,
                // never a crash — other formats are unaffected),
                // a ZIP wearing a .cbr name (rename to .cbz, not
                // a corrupt-RAR error), a file that is not a RAR
                // at all, and an archive with no images.
                ioCtx.ensureActive()
                reportStage("validate")
                if (!RarNative.available) {
                    throw ImportException(
                        "RAR engine unavailable: $displayName",
                        messageFa = context.getString(R.string.import_error_rar_unavailable)
                    )
                }
                val kind = CbzBook.archiveKind(destFile)
                if (kind == "ZIP") {
                    throw ImportException(
                        "ZIP archive named .cbr: $displayName",
                        messageFa = context.getString(R.string.import_error_cbr_is_zip)
                    )
                }
                if (kind != "RAR") {
                    throw ImportException(
                        "Not a RAR archive: $displayName",
                        messageFa = context.getString(R.string.import_error_bad_structure)
                    )
                }
                // A RAR carrying documents (epub/pdf/txt...) instead
                // of page images is a document bundle/single book,
                // exactly like a ZIP — previously it was rejected
                // as "no readable images" and would not open at all.
                val rarListing = runCatching {
                    DocumentBundle.list(
                        destFile, File(context.cacheDir, "nested-archives")
                    )
                }.getOrNull()
                if (rarListing != null && rarListing.entries.isNotEmpty() &&
                    (rarListing.isBundle || rarListing.imageCount == 0)
                ) {
                    if (rarListing.isBundle) bundleListing = rarListing
                    zipIsBook = true
                    ParsedBook(
                        title = File(displayName).nameWithoutExtension
                            .takeIf { it.isNotBlank() } ?: displayName,
                        chapters = emptyList(),
                        coverFile = null
                    )
                } else {
                val meta = try {
                    RarEngine.metadata(destFile, displayName, openCacheDir) {
                        ioCtx.ensureActive()
                    }
                } catch (e: Exception) {
                    val messageFa = if (e.message?.contains("no readable images") == true) {
                        context.getString(R.string.import_error_no_readable_sections)
                    } else {
                        context.getString(R.string.import_error_bad_structure)
                    }
                    throw ImportException(
                        e.message ?: "invalid comic archive: $displayName",
                        messageFa = messageFa,
                        cause = e
                    )
                }
                imageBookPages = meta.chapterCount
                ParsedBook(title = meta.title, chapters = emptyList(), coverFile = meta.coverFile)
                }
            } else if (format == BookFormat.CB7 || format == BookFormat.SEVEN_Z ||
                format == BookFormat.CBT || format == BookFormat.TAR
            ) {
                // Native image book in a 7z/TAR container: same
                // shape as CBZ/CBR — list + first-page cover at
                // import, pages decoded on demand. A misnamed
                // archive (ZIP/RAR wearing .cb7) gets the rename
                // message naming its real kind; a header-
                // encrypted 7z imports lazily (0 pages, no cover)
                // and the viewer asks for the password.
                ioCtx.ensureActive()
                reportStage("validate")
                val sevenZ = format == BookFormat.CB7 || format == BookFormat.SEVEN_Z
                val kind = CbzBook.archiveKind(destFile)
                if (kind != if (sevenZ) "7Z" else "TAR") {
                    throw ImportException(
                        "Not a ${if (sevenZ) "7Z" else "TAR"} archive: $displayName",
                        messageFa = if (kind != "UNKNOWN") {
                            context.getString(
                                R.string.import_error_wrong_archive_type, kind
                            )
                        } else {
                            context.getString(R.string.import_error_bad_structure)
                        }
                    )
                }
                val meta = try {
                    if (sevenZ) {
                        SevenZEngine.metadata(destFile, displayName, openCacheDir) {
                            ioCtx.ensureActive()
                        }
                    } else {
                        TarEngine.metadata(destFile, displayName, openCacheDir) {
                            ioCtx.ensureActive()
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val messageFa =
                        if (e.message?.contains("no readable images") == true) {
                            context.getString(R.string.import_error_no_readable_sections)
                        } else {
                            context.getString(R.string.import_error_bad_structure)
                        }
                    throw ImportException(
                        e.message ?: "invalid comic archive: $displayName",
                        messageFa = messageFa,
                        cause = e
                    )
                }
                imageBookPages = meta.chapterCount
                ParsedBook(title = meta.title, chapters = emptyList(), coverFile = meta.coverFile)
            } else if (format == BookFormat.MOBI || format == BookFormat.AZW3) {
                // Engine metadata only, like EPUB/DOCX: PalmDB/
                // EXTH title, author and cover; the full parse
                // happens at first open. A DRM-protected file
                // fails here with its own clear message.
                reportStage("parse")
                val meta = try {
                    MobiEngine.metadata(destFile, displayName, openCacheDir) {
                        ioCtx.ensureActive()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    throw ImportException(
                        e.message ?: "parse failed",
                        messageFa = context.getString(parseErrorMessageRes(e)),
                        cause = e
                    )
                }
                metadataChapterCount = meta.chapterCount
                ParsedBook(title = meta.title, chapters = emptyList(), coverFile = meta.coverFile)
            } else if (format == BookFormat.ZIP) {
                // Archive engine: a ZIP is classified before any
                // row is written. Image-only ZIPs are comics (same
                // as CBZ above, first page as cover). ZIPs carrying
                // a book are that book: the row is created with an
                // unknown chapter count and the first open extracts
                // the book inside through its own engine. ZIPs with
                // several books keep the archive title; the reader
                // asks which book to open instead of guessing.
                ioCtx.ensureActive()
                reportStage("validate")
                val meta = try {
                    ZipEngine.metadata(destFile, displayName, openCacheDir) {
                        ioCtx.ensureActive()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    throw ImportException(
                        e.message ?: "invalid archive: $displayName",
                        messageFa = context.getString(R.string.import_error_no_readable_sections),
                        cause = e
                    )
                }
                when (ZipEngine.classify(destFile)) {
                    is ZipKind.ImageOnly -> imageBookPages = meta.chapterCount
                    is ZipKind.SingleNestedRar -> imageBookPages = meta.chapterCount
                    else -> zipIsBook = true
                }
                // Document bundle: two or more documents import
                // as ONE bundle item (Ali ArchiveBundle), even
                // with loose images riding along; one document
                // stays the single-book open it always was, and
                // an image-only archive stays a comic. Listing
                // reads the central directory only — no document
                // is extracted at import.
                val listing = runCatching {
                    DocumentBundle.list(
                        destFile, File(context.cacheDir, "nested-archives")
                    )
                }.getOrNull()
                if (listing != null && listing.isBundle) {
                    bundleListing = listing
                    zipIsBook = true
                    imageBookPages = null
                }
                ParsedBook(
                    // A bundle is titled by its archive, never by
                    // one inner file.
                    title = if (bundleListing != null) {
                        File(displayName).nameWithoutExtension
                            .takeIf { it.isNotBlank() } ?: displayName
                    } else {
                        meta.title
                    },
                    chapters = emptyList(),
                    coverFile = if (bundleListing != null) null else meta.coverFile
                )
            } else if (format == BookFormat.DOCX) {
                // Engine metadata only: title from core.xml and a
                // section estimate from a single scan of
                // document.xml for Heading1/Heading2 styles. The old
                // path unzipped every media file and DOM-parsed the
                // whole body here; the full parse now happens at
                // first open and corrects the row then.
                reportStage("parse")
                val meta = try {
                    DocxEngine.metadata(destFile, displayName, openCacheDir) {
                        ioCtx.ensureActive()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    throw ImportException(
                        e.message ?: "parse failed",
                        messageFa = context.getString(parseErrorMessageRes(e)),
                        cause = e
                    )
                }
                metadataChapterCount = meta.chapterCount
                ParsedBook(title = meta.title, chapters = emptyList(), coverFile = meta.coverFile)
            } else if (format == BookFormat.FB2 || format == BookFormat.FBZ) {
                // Engine metadata only, like EPUB/DOCX: title, an
                // exact top-level section count and the coverpage
                // image, from a tag scan over the raw XML — no DOM
                // is built and no other binary is decoded at import.
                // The full parse happens at first open and corrects
                // the row then.
                reportStage("parse")
                val meta = try {
                    Fb2Engine.metadata(destFile, displayName, openCacheDir) {
                        ioCtx.ensureActive()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    throw ImportException(
                        e.message ?: "parse failed",
                        messageFa = context.getString(parseErrorMessageRes(e)),
                        cause = e
                    )
                }
                metadataChapterCount = meta.chapterCount
                ParsedBook(title = meta.title, chapters = emptyList(), coverFile = meta.coverFile)
            } else {
                // TXT/Markdown/RTF through their engine: a single-pass
                // text parse whose output IS the reader's open
                // cache, so parsing here is not double work.
                // Cancellation must NOT be wrapped into an import
                // error here: it used to be, so pressing Cancel
                // mid-parse showed a failure snackbar instead of
                // just stopping the import.
                reportStage("parse")
                try {
                    if (format == BookFormat.RTF) {
                        RtfEngine.open(destFile, openCacheDir, chapterFallback, displayName)
                    } else {
                        TxtEngine.open(destFile, openCacheDir, chapterFallback, displayName)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    throw ImportException(
                        e.message ?: "parse failed",
                        messageFa = context.getString(parseErrorMessageRes(e)),
                        cause = e
                    )
                }
            }
            // Lazy PDFs, native image books and metadata-only books
            // deliberately have no chapters yet (PDFs and EPUB/DOCX/
            // FB2/book-ZIPs are built on first open; image books never
            // have chapters, their pages ARE the book). Only the
            // TXT/Markdown/RTF path must have parsed chapters here.
            val isNativeBook = format == BookFormat.PDF ||
                format == BookFormat.CBZ || format == BookFormat.CBR ||
                format == BookFormat.RAR || format == BookFormat.ZIP ||
                format == BookFormat.CB7 || format == BookFormat.SEVEN_Z ||
                format == BookFormat.CBT || format == BookFormat.TAR
            val isMetadataOnly = format == BookFormat.EPUB ||
                format == BookFormat.DOCX || format == BookFormat.FB2 ||
                format == BookFormat.FBZ || format == BookFormat.MOBI ||
                format == BookFormat.AZW3 || zipIsBook
            if (!isNativeBook && !isMetadataOnly && parsed.chapters.isEmpty()) {
                throw ImportException(
                    "Book has no readable chapters",
                    messageFa = context.getString(R.string.import_error_no_readable_sections)
                )
            }
            ioCtx.ensureActive()
            reportStage("save")
            // Belt and braces on top of the titleFallback above: a
            // parser must never store the storage UUID as the book
            // title when the original file name is known. The generated
            // cover below uses the same corrected title, so it never
            // renders a UUID either.
            val bookTitle = if (isUuidLikeTitle(parsed.title)) {
                File(displayName).nameWithoutExtension.takeIf { it.isNotBlank() } ?: parsed.title
            } else {
                parsed.title
            }
            var coverPath = parsed.coverFile
                ?.takeIf { it.exists() }
                ?.let { CoverStore(context).saveCover(it, destFile.absolutePath).absolutePath }
            if (coverPath == null && !fastImport) {
                // Old behaviour (toggle OFF): coverless book
                // (plain-text formats carry no art, and some EPUBs ship
                // without a cover) gets a typographic cover BEFORE the
                // book is saved, so the import dialog waits for it. A
                // failure here must never fail the import — the book
                // simply stays coverless, exactly as before.
                // A Cancel pressed just before this step must still
                // stop the import instead of saving the book anyway.
                ioCtx.ensureActive()
                coverPath = runCatching {
                    val tmp = GeneratedCover.generate(
                        context, bookTitle, destFile.absolutePath
                    ) ?: return@runCatching null
                    try {
                        CoverStore(context).saveCover(tmp, destFile.absolutePath).absolutePath
                    } finally {
                        tmp.delete()
                    }
                }.getOrNull()
            }
            savedCoverPath = coverPath
            // Fast import: a coverless book is saved coverless NOW and
            // its generated cover is built in the background below, so
            // the import dialog never waits for it. The library Flow
            // re-emits when the row is updated, so the cover appears
            // on its own a moment later.
            val entity = BookEntity(
                    id = id,
                    title = bookTitle,
                    filePath = destFile.absolutePath,
                    coverPath = coverPath,
                    // Step 2: the copy pass already computed this
                    // hash for free — persisting it means duplicate
                    // detection and record restore never re-read
                    // this book again (see LibraryViewModel and
                    // applyReadingRecord). In-place content books
                    // fill it later (deferred hash job / first
                    // open), so null here means "not yet known".
                    contentHash = copyHash,
                    // A bundle's chapter fields count FILES:
                    // total = inner documents, last = finished
                    // inner files (maintained by the repository
                    // as children save progress).
                    totalChapters = bundleListing?.entries?.size
                        ?: imageBookPages ?: recordChapters
                        ?: metadataChapterCount ?: parsed.chapters.size,
                    bundleCount = bundleListing?.entries?.size ?: 0,
                    dateAdded = Instant.now().toString(),
                    originalFileName = displayName,
                    sourceUri = inPlaceFile?.let { sourceUri.toString() },
                    importMode = if (inPlaceFile != null) IMPORT_MODE_IN_PLACE else IMPORT_MODE_COPY
                )
            db.bookDao().insert(entity)
            insertedRow = entity
            // Bundle manifest: stored only once the row exists
            // (a rolled-back import must not orphan it).
            // Best-effort — the bundle screen re-lists the
            // archive on open and rebuilds it either way.
            bundleListing?.let { listing ->
                runCatching { BundleStore(context).saveListing(id, listing) }
                    .onFailure {
                        DiagLog.w("NovelfaImporter", "bundle manifest save failed for $id", it)
                    }
            }
            if (fastImport && coverPath == null) {
                // Deferred generated cover (see backgroundScope): the
                // book is already in the library, so this job only
                // fills its cover. It re-reads the row and writes only
                // when the book still exists and is still coverless —
                // deleting the book first, or a cover arriving by
                // another path, must never be overwritten.
                val deferredTitle = bookTitle
                val deferredPath = destFile.absolutePath
                backgroundScope.launch(coverDispatcher) {
                    runCatching {
                        val tmp = GeneratedCover.generate(
                            context, deferredTitle, deferredPath
                        ) ?: return@runCatching
                        try {
                            val saved = CoverStore(context)
                                .saveCover(tmp, deferredPath).absolutePath
                            val current = db.bookDao().getById(id)
                            if (current != null && current.coverPath == null) {
                                db.bookDao().update(current.copy(coverPath = saved))
                            }
                        } finally {
                            tmp.delete()
                        }
                    }
                }
            }
            // Only TXT/Markdown/RTF have a complete converted cache at
            // import: stamp it so the first open trusts it instead of
            // re-parsing. Every other format is lazy at import — the
            // missing stamp is exactly what makes the first open
            // parse it through its engine. (Previously EPUB and DOCX
            // were stamped here because they were fully parsed at
            // import; stamping their metadata-only cache would make
            // the first open trust an empty cache and fail.)
            if (format == BookFormat.TXT || format == BookFormat.MARKDOWN ||
                format == BookFormat.RTF
            ) {
                CacheStamp.writeStamp(openCacheDir, destFile)
            }
            timer.finish()
            id
        } catch (e: CancellationException) {
            timer.finish()
            // Never swallow coroutine cancellation: clean up and rethrow so the
            // caller's scope cancels properly instead of faking an import error.
            // The dest guard is the in-place safety rule: `dest` IS the
            // user's own file for file:// in-place imports, and a failed
            // import must never delete it. (tmpDest was never created
            // for those imports, so deleting it is a harmless no-op.)
            importHashes.remove(id)
            rollbackInserted()
            openCacheDir.deleteRecursively()
            if (inPlaceFile == null) dest?.delete()
            tmpDest.delete()
            throw e
        } catch (e: ImportException) {
            timer.finish()
            importHashes.remove(id)
            DiagLog.e("NovelfaImporter", "import failed: ${e.message}", e)
            rollbackInserted()
            openCacheDir.deleteRecursively()
            if (inPlaceFile == null) dest?.delete()
            tmpDest.delete()
            throw e
        } catch (e: Exception) {
            timer.finish()
            importHashes.remove(id)
            DiagLog.e("NovelfaImporter", "import failed: ${e.message}", e)
            rollbackInserted()
            openCacheDir.deleteRecursively()
            if (inPlaceFile == null) dest?.delete()
            tmpDest.delete()
            throw ImportException(
                e.message ?: "import failed",
                messageFa = context.getString(importErrorMessageRes(e)),
                cause = e
            )
        }
    }

    /**
     * Real cover for a register-only (content://) in-place
     * import: a PDF's first page rendered from the provider's
     * descriptor, or the first image of a CBZ / image-only ZIP
     * read through a seekable archive (tail read + one entry —
     * no full copy, no working copy yet). Best-effort: null
     * means "no real cover" and the caller falls back to the
     * generated cover. Never throws into the import: a cover
     * must never fail an import. The file is written into
     * [scratchDir]; the caller owns that dir and deletes it
     * after the cover is saved.
     */
    private fun realCoverForInPlace(
        sourceUri: Uri,
        format: BookFormat,
        scratchDir: File
    ): File? = runCatching {
        when (format) {
            BookFormat.PDF -> CoverBackfill.pdfFirstPageCoverForUri(
                context, sourceUri, scratchDir
            )
            BookFormat.FB2, BookFormat.FBZ -> {
                // The cover is base64 inside the document: read the
                // file (bounded — a cover past 64 MiB is not worth
                // a full read) and let the FB2 scan find it. RTF
                // has no cover: null here means the generated cover.
                val bytes = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    var zeroReads = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        if (n == 0) {
                            if (++zeroReads > 10_000) return@runCatching null
                            continue
                        }
                        zeroReads = 0
                        total += n
                        if (total > 64L * 1024 * 1024) return@runCatching null
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                } ?: return@runCatching null
                Fb2Parser.extractCover(bytes, scratchDir)
            }
            BookFormat.CBZ, BookFormat.ZIP -> {
                SeekableZip.openFromUri(context, sourceUri)?.use { seekable ->
                    val nestedCache = File(context.cacheDir, "nested-archives")
                    val sourceKey = sourceUri.toString()
                    if (format == BookFormat.ZIP) {
                        // A ZIP carrying a book has no cover of
                        // its own — only image-only ZIPs are
                        // comics (same rule as the route probe).
                        // The book may hide inside a nested
                        // archive too.
                        val names = seekable.entries
                            .filter { !it.isDirectory }
                            .map { it.name }
                            .filter { !it.startsWith("__MACOSX/") }
                            .filter { !it.substringAfterLast('/').startsWith(".") }
                        val hasBook = names.any {
                            it.substringAfterLast('.', "").lowercase() in
                                setOf(
                                    "epub", "docx", "pdf", "txt", "text",
                                    "md", "markdown", "mdown",
                                    "fb2", "fbz", "rtf"
                                )
                        } || seekable.hasNestedBook(nestedCache, sourceKey)
                        if (hasBook) return@runCatching null
                    }
                    val first = seekable.nestedImageEntryNames(nestedCache, sourceKey)
                        .firstOrNull()
                        ?: return@runCatching null
                    val bytes = (
                        if (NestedArchive.isVirtualPath(first)) {
                            seekable.openNestedEntry(first, nestedCache, sourceKey)
                        } else {
                            seekable.openEntry(first)
                        }
                    )?.use { it.readBytes() }
                        ?: return@runCatching null
                    if (bytes.isEmpty()) return@runCatching null
                    val ext = first.substringAfterLast('.', "jpg")
                        .takeIf { it.isNotBlank() } ?: "jpg"
                    scratchDir.mkdirs()
                    val dest = File(scratchDir, "cover.$ext")
                    dest.writeBytes(bytes)
                    dest.takeIf { it.exists() && it.length() > 0 }
                }
            }
            BookFormat.CBR, BookFormat.RAR, BookFormat.CB7, BookFormat.SEVEN_Z,
            BookFormat.CBT, BookFormat.TAR -> {
                // No File exists for a content:// source, and
                // the native bridge only opens archive paths —
                // so no cover can be extracted here. The book
                // imports with a generated cover and the
                // first-open backfill extracts the real first
                // page from the working copy instead.
                null
            }
            else -> null
        }
    }.getOrNull()

    /**
     * Register-only import for `content://` in-place books: the
     * persistable permission is already held (checked by the caller).
     * With fast import ON (the default) only the head sample is
     * read here, for [InPlaceSource.sniffFormat] — the full-file
     * hash pass that used to dominate this path is deferred to
     * the background job below (and to the first open's copy,
     * which digests for free). With fast import OFF the old
     * single streaming hash pass is preserved. Nothing is copied
     * or parsed here; the cover is the one bounded exception (one
     * page / one entry — see [realCoverForInPlace]), because the
     * library used to show only a generated cover until first
     * open. The row's
     * [BookEntity.filePath] is the transient working-copy path
     * (see [InPlaceSource.resolve]), which does not exist yet —
     * the first open materializes it, then parses through the
     * format's engine exactly like a lazy PDF. Chapter count is
     * unknown until then, except for PDFs with a saved record.
     * The generated cover is still built in the background when
     * fast import is on: [GeneratedCover] is typographic and
     * needs only the title and the path key, not the file itself.
     * Cancellation before the row is inserted releases nothing
     * (the permission is released when the book is removed, and
     * an uninserted row leaves no book to remove — the stale
     * permission is harmless and reclaimed on the next import
     * of the same Uri, which re-takes it).
     */
    private suspend fun importInPlaceContent(
        sourceUri: Uri,
        id: String,
        fastImport: Boolean,
        ioCtx: CoroutineContext,
        onStage: ((String?) -> Unit)?,
        knownContentHash: String? = null
    ): String = withContext(Dispatchers.IO) {
        val timer = ImportStageTimer("import-inplace:$id")
        val reportStage: (String?) -> Unit = { s ->
            timer.mark(s)
            onStage?.invoke(s)
        }
        reportStage("validate")
        val displayName = queryDisplayName(sourceUri) ?: id
        val head = ByteArray(8192)
        var headLen = 0
        // Step 2, deferred hash: when fast import is ON, this
        // register-only path reads ONLY the head sample — the
        // old full-file hash pass was the whole import time for
        // a big in-place book. The hash is computed later, off
        // the dialog's critical path, by the background job
        // below (one streaming pass, then the saved-record
        // restore the import-time path used to do), or for free
        // during the first open's working-copy build, which
        // digests while copying (InPlaceSource.resolve). When
        // fast import is OFF, the old synchronous full hash is
        // preserved exactly, including the size cap.
        // A caller-supplied hash (duplicate screen) is already the
        // full-file hash: persist it at insert and skip both the
        // synchronous pass (fast import OFF) and the deferred
        // background pass (fast import ON) — one hash pass total.
        var syncHash: String? = knownContentHash
        if (knownContentHash != null) importHashes[id] = knownContentHash
        if (fastImport || knownContentHash != null) {
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                var off = 0
                var zeroReads = 0
                while (off < head.size) {
                    ioCtx.ensureActive()
                    val n = input.read(head, off, head.size - off)
                    if (n < 0) break
                    if (n == 0) {
                        if (++zeroReads > 10_000) {
                            throw IOException("stalled input stream: $sourceUri")
                        }
                        continue
                    }
                    zeroReads = 0
                    off += n
                }
                headLen = off
            } ?: throw IOException("Cannot open input stream: $sourceUri")
        } else {
            var total = 0L
            var zeroReads = 0
            val digest = MessageDigest.getInstance("SHA-256")
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                val buf = ByteArray(COPY_BUFFER_SIZE)
                while (true) {
                    ioCtx.ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    if (n == 0) {
                        if (++zeroReads > 10000) {
                            throw IOException("stalled input stream: $sourceUri")
                        }
                        continue
                    }
                    zeroReads = 0
                    total += n
                    if (total > MAX_BOOK_BYTES) {
                        throw ImportException(
                            "Book too large: exceeds $MAX_BOOK_BYTES bytes",
                            messageFa = context.getString(R.string.import_error_too_large)
                        )
                    }
                    digest.update(buf, 0, n)
                    if (headLen < head.size) {
                        val take = minOf(n, head.size - headLen)
                        buf.copyInto(head, headLen, 0, take)
                        headLen += take
                    }
                }
            } ?: throw IOException("Cannot open input stream: $sourceUri")
            syncHash = digest.digest().joinToString("") { "%02x".format(it) }
            importHashes[id] = syncHash
        }
        val format = InPlaceSource.sniffFormat(head, headLen, displayName)
            ?: throw ImportException(
                "Unsupported book format: $displayName",
                messageFa = context.getString(R.string.import_error_unsupported_format)
            )
        // Only the synchronous (fast-import OFF) path knows the
        // hash at insert time, so only it can carry a saved
        // record's chapter count into the row — the deferred
        // path restores the record in the background job below,
        // once its hash exists.
        val recordChapters = if (format == BookFormat.PDF && syncHash != null) {
            recordStore.find(syncHash, null)?.totalChapters?.takeIf { it > 0 }
        } else null
        // Document bundle, register-only shape: the archive
        // tail + central directory answer the top-level
        // document count without a copy, so the library badge
        // is right from import. A bundle whose documents hide
        // only inside a nested ZIP is recognised (and the row
        // upgraded) on first open instead. Best-effort: a
        // listing failure never fails the import.
        val inPlaceBundleCount = if (format == BookFormat.ZIP) {
            runCatching {
                SeekableZip.openFromUri(context, sourceUri)?.use { seekable ->
                    val names = seekable.entries
                        .filter { !it.isDirectory }
                        .map { it.name }
                        .filter { !it.startsWith("__MACOSX/") }
                        .filter { !it.substringAfterLast('/').startsWith(".") }
                    val docs = names.count {
                        DocumentBundle.documentFormatFor(it) != null &&
                            DocumentBundle.isSafeEntryName(it)
                    }
                    val images = names.count { CbzBook.isImageEntry(it) }
                    // Same mixed rule as DocumentBundle.list:
                    // images with no document are a comic.
                    if (docs >= 2 || (docs >= 1 && images == 0)) docs else 0
                } ?: 0
            }.getOrDefault(0).takeIf { it >= 2 } ?: 0
        } else {
            0
        }
        val workingPath = InPlaceSource.workingFile(context.cacheDir, id, format.extension).absolutePath
        val bookTitle = File(displayName).nameWithoutExtension
            .takeIf { it.isNotBlank() } ?: displayName
        // Asymmetry fix (found from a device report: in-place
        // TXT/MD books had no cover at all): the copy flow builds
        // a generated cover synchronously when fast import is OFF,
        // but this register-only path only ever built one in the
        // background when fast import is ON — so with the toggle
        // OFF, a `content://` in-place book never got a cover from
        // anywhere. Mirror the copy flow: OFF builds it here, ON
        // defers it below. (GeneratedCover is typographic and
        // needs only the title and the path key, not the file
        // itself, so it works before the working copy exists.)
        var syncCoverPath: String? = null
        if (!fastImport) {
            ioCtx.ensureActive()
            syncCoverPath = runCatching {
                // Real cover first (2026-11-05): a PDF's first
                // page, or a comic's first image — the library
                // used to show only a generated cover until
                // first open. The extraction is one page / one
                // entry, so it stays cheap; a failure falls back
                // to the generated cover below, exactly as before.
                val scratch = File(context.cacheDir, "cover_import" + File.separatorChar + id)
                    .apply { mkdirs() }
                try {
                    val real = realCoverForInPlace(sourceUri, format, scratch)
                    if (real != null) {
                        return@runCatching CoverStore(context)
                            .saveCover(real, workingPath).absolutePath
                    }
                    val tmp = GeneratedCover.generate(context, bookTitle, workingPath)
                        ?: return@runCatching null
                    try {
                        CoverStore(context).saveCover(tmp, workingPath).absolutePath
                    } finally {
                        tmp.delete()
                    }
                } finally {
                    runCatching { scratch.deleteRecursively() }
                }
            }.getOrNull()
        }
        ioCtx.ensureActive()
        reportStage("save")
        try {
        db.bookDao().insert(
            BookEntity(
                id = id,
                title = bookTitle,
                filePath = workingPath,
                coverPath = syncCoverPath,
                totalChapters = if (inPlaceBundleCount > 0) {
                    inPlaceBundleCount
                } else {
                    recordChapters ?: 0
                },
                bundleCount = inPlaceBundleCount,
                dateAdded = Instant.now().toString(),
                originalFileName = displayName,
                sourceUri = sourceUri.toString(),
                importMode = IMPORT_MODE_IN_PLACE,
                // Deferred (fast import ON): null until the
                // background hash job below — or the first
                // open's working-copy build — fills it in.
                contentHash = syncHash
            )
        )
        } catch (e: Exception) {
            // No row: the synchronously saved cover would orphan.
            syncCoverPath?.let { runCatching { File(it).delete() } }
            throw e
        }
        if (fastImport) {
            // Deferred content hash (step 2): one streaming pass,
            // off the dialog's critical path. The row update
            // follows the single F2 rule (see contentHashChange):
            // first knowledge persists, a real change persists
            // AND resets progress — so a first open that already
            // digested during its working-copy build reports the
            // same hash (UNCHANGED, no clobber), and the restore
            // below mirrors applyReadingRecord, minus the
            // import-hash map — which this path never fills
            // any more.
            // Skipped when the caller already supplied the hash:
            // it was persisted at insert above.
            if (knownContentHash == null) {
                backgroundScope.launch {
                    runCatching { computeAndStoreHash(id, sourceUri) }
                }
            }
            val deferredTitle = bookTitle
            val deferredPath = workingPath
            // Same bound as the copy path's deferred cover above:
            // this job also generates a bitmap cover.
            backgroundScope.launch(coverDispatcher) {
                runCatching {
                    // Real cover first (see the sync path above):
                    // the deferred job fills the cover the import
                    // left empty, and it now tries the first page
                    // / first image before falling back to the
                    // generated cover.
                    val scratch = File(context.cacheDir, "cover_import" + File.separatorChar + id)
                        .apply { mkdirs() }
                    try {
                        val real = realCoverForInPlace(sourceUri, format, scratch)
                        val src = real
                            ?: GeneratedCover.generate(context, deferredTitle, deferredPath)
                            ?: return@runCatching
                        try {
                            val saved = CoverStore(context)
                                .saveCover(src, deferredPath).absolutePath
                            val current = db.bookDao().getById(id)
                            if (current != null && current.coverPath == null) {
                                db.bookDao().update(current.copy(coverPath = saved))
                            }
                        } finally {
                            // The generated tmp lives in cacheDir
                            // and needs its own delete; the real
                            // cover lives in scratch and goes with
                            // the scratch dir below.
                            if (real == null) src.delete()
                        }
                    } finally {
                        runCatching { scratch.deleteRecursively() }
                    }
                }
            }
        }
        timer.finish()
        id
    }

    /**
     * One streaming hash pass over an in-place source, persisted
     * under the single F2 rule (first knowledge persists, a real
     * change persists AND resets progress), then the delayed
     * record restore. Shared by the import-time deferred job and
     * the startup backfill below, so both behave identically.
     */
    private suspend fun computeAndStoreHash(bookId: String, sourceUri: Uri) {
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        var zeroReads = 0
        context.contentResolver.openInputStream(sourceUri)?.use { input ->
            val buf = ByteArray(COPY_BUFFER_SIZE)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                if (n == 0) {
                    if (++zeroReads > 10_000) return
                    continue
                }
                zeroReads = 0
                total += n
                if (total > MAX_BOOK_BYTES) return
                digest.update(buf, 0, n)
            }
        } ?: return
        val h = digest.digest().joinToString("") { "%02x".format(it) }
        val current = db.bookDao().getById(bookId) ?: return
        when (contentHashChange(current.contentHash, h)) {
            ContentHashChange.FIRST_KNOWN ->
                db.bookDao().update(current.copy(contentHash = h))
            ContentHashChange.CHANGED -> {
                db.bookDao().update(
                    current.copy(
                        contentHash = h,
                        lastChapterIndex = 0,
                        lastOpenedDate = null,
                        lastAnchor = null
                    )
                )
                // Same incomplete-reset hole as the repository:
                // the ReaderExtras in-section position must not
                // drag the new content back to the old place.
                clearSectionPosition(bookId)
            }
            ContentHashChange.UNCHANGED,
            ContentHashChange.NO_BOOK -> Unit
        }
        restoreRecordForHash(bookId, h)
    }

    /**
     * Startup backfill for deferred hashes (process-death hole):
     * the import-time background job dies with the process, and
     * nothing used to resume it — the row kept a null hash
     * forever, so duplicate detection missed it and its saved
     * reading record never applied. Once per process, every
     * hashless book that still has a reachable source (in-place
     * Uri, else its stored file) gets its hash computed and its
     * record restored, sequentially off the UI path. The null
     * hash itself is the persisted pending marker, so no schema
     * change is needed. Best-effort per book: one unreadable
     * source never blocks the rest.
     */
    fun backfillDeferredHashes() {
        if (!backfillStarted.compareAndSet(false, true)) return
        backgroundScope.launch {
            runCatching {
                val pending = db.bookDao().allBooks().first()
                    .filter { it.contentHash.isNullOrBlank() }
                for (book in pending) {
                    runCatching {
                        val uri = book.sourceUri
                            ?.takeIf { it.isNotBlank() }
                            ?.let { Uri.parse(it) }
                        when {
                            uri != null && uri.scheme == "content" ->
                                computeAndStoreHash(book.id, uri)
                            File(book.filePath).isFile -> {
                                val h = sha256OfStoredFile(File(book.filePath))
                                if (h != null) {
                                    val current = db.bookDao().getById(book.id)
                                    if (current != null &&
                                        current.contentHash.isNullOrBlank()
                                    ) {
                                        db.bookDao().update(
                                            current.copy(contentHash = h)
                                        )
                                        restoreRecordForHash(book.id, h)
                                    }
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }
    }

    /**
     * Delayed record restore for deferred-hash in-place imports:
     * the same lookup applyReadingRecord does, run once the
     * background hash job knows the content hash. applyRecordTo
     * never regresses progress (see ReadingRecords), so a user
     * who already started reading is only ever moved forward
     * to their previously recorded position, exactly as the
     * import-time restore would have.
     */
    private suspend fun restoreRecordForHash(bookId: String, hash: String) {
        if (recordStore.isEmpty()) return
        val dao = db.bookDao()
        val book = dao.getById(bookId) ?: return
        if (book.isPrivate) return
        val record = recordStore.find(hash, null) ?: return
        val updated = applyRecordTo(book, record) ?: return
        dao.update(updated)
    }

    /**
     * Fast PDF validation for lazy import: opens the stored file with
     * the platform renderer (Pdfium) and reads only its page count.
     * No text extraction, no page rendering — seconds at most. A file
     * the renderer cannot open fails here, fast, instead of after
     * minutes of parsing that was never going to succeed.
     */
    private fun pdfPageCountOrThrow(pdfFile: File, displayName: String): Int {
        try {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val count = renderer.pageCount
                    if (count <= 0) throw IOException("PDF has no pages: $displayName")
                    return count
                }
            }
        } catch (e: ImportException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw ImportException(
                e.message ?: "PDF cannot be opened: $displayName",
                messageFa = context.getString(R.string.import_error_bad_structure),
                cause = e
            )
        }
    }

    /**
     * Decrypts an encrypted PDF for storage, or returns null when the
     * file is not encrypted at all. The first attempt uses no password:
     * permission-only files open right there (level 1, no prompt). When
     * a password is required, the UI provider is asked up to three times
     * (retry flag set after a wrong password); cancelling, or three
     * wrong answers, fails the import with a localized message.
     */
    private suspend fun resolvePdfDecryption(
        data: ByteArray,
        displayName: String,
        provider: PdfPasswordProvider?,
        // Cancellation hook for the blocking decrypt rewrite (see
        // PdfParser.decryptToPlainPdf): without it, Cancel pressed
        // during an encrypted PDF's rewrite ran on regardless.
        checkCancelled: (() -> Unit)? = null
    ): ByteArray? {
        // Fast path: most PDFs are unencrypted, and the old code paid
        // for a whole PdfDoc construction (full xref scan) on every
        // import just to learn that. The trailer probe below is
        // conservative — any doubt keeps the full probe — so skipping
        // it can never skip a decryption the file actually needs.
        if (!PdfParser.maybeEncrypted(data)) return null
        try {
            return PdfParser.decryptToPlainPdf(data, null, checkCancelled)
        } catch (e: PdfUnsupportedEncryptionException) {
            throw ImportException(
                e.message ?: "unsupported encryption",
                messageFa = context.getString(R.string.import_error_pdf_unsupported_encryption),
                cause = e
            )
        } catch (e: PdfPasswordRequiredException) {
            // Fall through to the prompt loop below.
        }
        val prompt = provider ?: throw ImportException(
            "PDF password required",
            messageFa = context.getString(R.string.import_error_pdf_password_required)
        )
        var retry = false
        repeat(3) {
            val pw = prompt(displayName, retry)
                ?: throw ImportException(
                    "PDF password required",
                    messageFa = context.getString(R.string.import_error_pdf_password_required)
                )
            try {
                return PdfParser.decryptToPlainPdf(data, pw, checkCancelled)
                    ?: throw ImportException(
                        "PDF decryption failed",
                        messageFa = context.getString(R.string.import_error_damaged)
                    )
            } catch (e: PdfPasswordWrongException) {
                retry = true
            } catch (e: PdfUnsupportedEncryptionException) {
                throw ImportException(
                    e.message ?: "unsupported encryption",
                    messageFa = context.getString(R.string.import_error_pdf_unsupported_encryption),
                    cause = e
                )
            }
        }
        throw ImportException(
            "PDF password wrong",
            messageFa = context.getString(R.string.import_error_pdf_password_wrong)
        )
    }

    /**
     * User-facing message for a converted-format parse failure. Kept
     * separate from [importErrorMessageRes] (the EPUB path) so a corrupt
     * DOCX is never reported as "not a valid EPUB".
     */
    private fun parseErrorMessageRes(e: Throwable): Int {
        var t: Throwable? = e
        while (t != null) {
            when {
                t.message?.contains("DRM", ignoreCase = true) == true ->
                    return R.string.import_error_mobi_drm
                t.message?.contains("encrypted", ignoreCase = true) == true ->
                    return R.string.import_error_pdf_encrypted
                t.message?.contains("too many pages", ignoreCase = true) == true ->
                    return R.string.import_error_pdf_too_many_pages
                t is ZipException -> return R.string.import_error_damaged
                t is SecurityException -> return R.string.import_error_access_denied
                t is IOException -> return R.string.import_error_cannot_read
            }
            t = t.cause
        }
        return R.string.import_error_damaged
    }

    /**
     * Maps an import failure to a localized, user-facing message. The raw
     * technical detail is still surfaced by the caller's diagnostic snackbar;
     * this is the human-readable line. Walks the cause chain because parsers
     * often wrap the original failure.
     */
    private fun importErrorMessageRes(e: Throwable): Int {
        var t: Throwable? = e
        while (t != null) {
            when {
                t.message?.contains("DRM", ignoreCase = true) == true ->
                    return R.string.import_error_mobi_drm
                t.message?.contains("encrypted", ignoreCase = true) == true ->
                    return R.string.import_error_pdf_encrypted
                t.message?.contains("Unsupported book format", ignoreCase = true) == true ->
                    return R.string.import_error_unsupported_format
                // A full device storage fails the copy / cover write
                // with an IOException too, but "file could not be
                // read" sends the user after the wrong thing — say
                // plainly that the device is out of space.
                t.message?.contains("no space", ignoreCase = true) == true ->
                    return R.string.import_error_no_space
                // NB: ZipException extends IOException — check it first.
                t is ZipException -> return R.string.import_error_not_valid_epub
                t is SecurityException -> return R.string.import_error_access_denied
                t is IOException -> return R.string.import_error_cannot_read
                t is IllegalArgumentException &&
                    t.message?.contains("DOCTYPE", ignoreCase = true) == true ->
                    return R.string.import_error_old_format
                t is IllegalArgumentException &&
                    t.message?.contains("OPF", ignoreCase = true) == true ->
                    return R.string.import_error_bad_structure
            }
            t = t.cause
        }
        return R.string.import_error_generic
    }

    /** Original file name from the SAF picker (null when unavailable). */
    fun displayNameOf(uri: Uri): String? = queryDisplayName(uri)

    /** Declared size of the SAF pick in bytes (null when unavailable). */
    fun displaySizeOf(uri: Uri): Long? = queryDisplaySize(uri)

    /**
     * Streaming SHA-256 of a picked file (null on any failure): used
     * for content-based duplicate detection, so the same book under a
     * new name is still a duplicate and an updated book under the old
     * name is not. Never loads the file into memory.
     */
    suspend fun sha256OfUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        // Captured for the same reason as in importBook: this hash
        // re-reads the whole picked file, and its loop must notice
        // Cancel instead of running to completion regardless.
        val ioCtx = currentCoroutineContext()
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            var zeroReads = 0
            context.contentResolver.openInputStream(uri)?.use { input ->
                val buf = ByteArray(COPY_BUFFER_SIZE)
                while (true) {
                    ioCtx.ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    if (n == 0) {
                        if (++zeroReads > 10_000) return@withContext null
                        continue
                    }
                    zeroReads = 0
                    total += n
                    // Same ceiling as the import copy: an oversize
                    // pick is not a duplicate candidate worth an
                    // unbounded read.
                    if (total > MAX_BOOK_BYTES) return@withContext null
                    digest.update(buf, 0, n)
                }
            } ?: return@withContext null
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Cancellable streaming SHA-256 of a STORED book file, for
     * duplicate detection in [LibraryViewModel]. The shared
     * [sha256OfFile] helper has no cancellation point, and duplicate
     * detection re-reads whole stored books — a Cancel pressed
     * during that read used to run on to the end regardless.
     */
    suspend fun sha256OfStoredFile(file: File): String? = withContext(Dispatchers.IO) {
        val ioCtx = currentCoroutineContext()
        try {
            if (file.length() > MAX_BOOK_BYTES) return@withContext null
            val digest = MessageDigest.getInstance("SHA-256")
            var zeroReads = 0
            file.inputStream().use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    ioCtx.ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    if (n == 0) {
                        if (++zeroReads > 10_000) return@withContext null
                        continue
                    }
                    zeroReads = 0
                    digest.update(buf, 0, n)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(
            uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
        )?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null
        }
    }.getOrNull() ?: run {
        // file:// intents from a file manager carry no SAF display
        // name: fall back to the path's last segment, which IS the
        // original file name. (For content:// URIs the last segment
        // is usually a numeric document id, so it is not used here —
        // a missing name there still falls back to the UUID at the
        // call site, as before.)
        if (uri.scheme == "file") {
            uri.path?.let { File(it).name }?.takeIf { it.isNotBlank() }
        } else null
    }

    /** Declared size of the SAF pick in bytes (null when unavailable). */
    private fun queryDisplaySize(uri: Uri): Long? = runCatching {
        context.contentResolver.query(
            uri, arrayOf(OpenableColumns.SIZE), null, null, null
        )?.use { c ->
            if (c.moveToFirst()) c.getLong(0).takeIf { it >= 0 } else null
        }
    }.getOrNull()

}

/** Upper bound for the initial SAF copy, before unzip/parse get a say. */
private const val MAX_BOOK_BYTES = 500L * 1024 * 1024
