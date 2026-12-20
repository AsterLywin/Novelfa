package com.novelfa.reader.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.novelfa.reader.parser.BookFormat
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Import modes, stored as [BookEntity.importMode] strings.
 * COPY is the default for every existing book; IN_PLACE is only
 * ever set by the Settings «در جای خود» switch, for imports
 * started after it is flipped.
 */
internal const val IMPORT_MODE_COPY = "COPY"
internal const val IMPORT_MODE_IN_PLACE = "IN_PLACE"

internal fun BookEntity.isInPlace(): Boolean = importMode == IMPORT_MODE_IN_PLACE

/**
 * Resolving an in-place book to a File the engines can open.
 *
 * The three shapes, and why each is what it is:
 *
 * - Copy books: [BookEntity.filePath] is the stored file. Unchanged.
 * - In-place `file://` books: [BookEntity.filePath] IS the user's
 *   real file. It is opened directly — no copy of any kind, not
 *   even a transient one. This is the only truly zero-copy shape.
 * - In-place `content://` books: Android's ZipFile needs a real
 *   File for random access to archive entries, and a SAF Uri is
 *   not one. So the first open materializes a transient working
 *   copy in cacheDir/inplace/<bookId>/, regenerated whenever the
 *   source's size or modification time changes, and deleted when
 *   the book is removed. It is cache, not a library copy: it is
 *   never in filesDir/books, never backed up, and the system may
 *   evict cacheDir at any time (the next open simply rebuilds it).
 *   TXT/MD/PDF could in principle stream from the Uri, but they
 *   go through the same working copy so every engine keeps one
 *   File-based contract — one code path, not one per format.
 *
 * The pure helpers below ([sourceScheme], [isExternalFile],
 * [workingDir], [metaText], [sniffFormat]) take no Context so
 * they are unit-testable; only [resolve] and the permission
 * helpers touch Android APIs.
 */
object InPlaceSource {

    private val resolveLocks = ConcurrentHashMap<String, Any>()

    /** Scheme of a stored source Uri, from the string alone. */
    fun sourceScheme(sourceUri: String?): String? =
        sourceUri?.substringBefore(':')?.lowercase()?.takeIf { it.isNotBlank() }

    /**
     * True only for the one shape whose [BookEntity.filePath] is a
     * file the app must NEVER delete: an in-place book picked by
     * path. Every other shape's filePath is app-owned (a stored
     * copy, or a transient working copy) and may be deleted with
     * the book. This is the guard [CollectionManager] uses.
     */
    fun isExternalFile(book: BookEntity): Boolean =
        book.isInPlace() && sourceScheme(book.sourceUri) == "file"

    fun workingDir(cacheDir: File, bookId: String): File =
        File(cacheDir, "inplace" + File.separatorChar + bookId)

    fun workingFile(cacheDir: File, bookId: String, ext: String): File =
        File(workingDir(cacheDir, bookId), "source.$ext")

    /** Fingerprint of a source revision: size + modification time. */
    fun metaText(size: Long?, lastModified: Long?): String =
        "${size ?: -1}|${lastModified ?: -1}"

    /**
     * Format sniffing from a head sample plus the picker's file
     * name, for register-only (content://) in-place imports where
     * no File exists yet to run [BookFormat.detect] on. This is
     * deliberately approximate: %PDF and PK signatures are strong,
     * zip containers are distinguished by extension (the picker's
     * claim), and plain text is claimed from a mostly-printable
     * strict-UTF-8 sample. The first open re-detects from the
     * working copy with the full [BookFormat.detect], so a
     * mislabelled zip container is corrected at open time, not
     * at import time — the import only needs a plausible format
     * to create the row.
     */
    fun sniffFormat(head: ByteArray, headLen: Int, displayName: String): BookFormat? {
        if (headLen >= 4 && head[0] == '%'.code.toByte() && head[1] == 'P'.code.toByte() &&
            head[2] == 'D'.code.toByte() && head[3] == 'F'.code.toByte()
        ) {
            return BookFormat.PDF
        }
        if (BookFormat.isSevenZMagic(head, headLen)) {
            return BookFormat.fromExtension(displayName)
                ?.takeIf { it == BookFormat.CB7 || it == BookFormat.SEVEN_Z }
                ?: BookFormat.CB7
        }
        if (headLen >= 68 && String(head, 60, 8, Charsets.ISO_8859_1) == "BOOKMOBI") {
            return BookFormat.fromExtension(displayName)
                ?.takeIf { it == BookFormat.MOBI || it == BookFormat.AZW3 }
                ?: BookFormat.MOBI
        }
        if (headLen >= 265 && String(head, 257, 5, Charsets.ISO_8859_1) == "ustar") {
            return BookFormat.fromExtension(displayName)
                ?.takeIf { it == BookFormat.CBT || it == BookFormat.TAR }
                ?: BookFormat.CBT
        }
        if (BookFormat.isRarMagic(head, headLen)) {
            return BookFormat.fromExtension(displayName)
                ?.takeIf { it == BookFormat.CBR || it == BookFormat.RAR }
                ?: BookFormat.CBR
        }
        if (headLen >= 5 && head[0] == '{'.code.toByte() && head[1] == '\\'.code.toByte() &&
            head[2] == 'r'.code.toByte() && head[3] == 't'.code.toByte() && head[4] == 'f'.code.toByte()
        ) {
            return BookFormat.RTF
        }
        if (headLen >= 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()) {
            return BookFormat.fromExtension(displayName) ?: BookFormat.ZIP
        }
        if (headLen > 0) {
            val len = BookFormat.utf8CompleteLength(head, headLen)
            val text = String(head, 0, len, Charsets.UTF_8).replace("\u0000", "")
            if (Regex("<FictionBook[\\s>]").containsMatchIn(text)) {
                return BookFormat.FB2
            }
        }
        BookFormat.fromExtension(displayName)?.let { return it }
        if (headLen > 0 && looksLikeText(head, headLen)) return BookFormat.TXT
        return null
    }

    private fun looksLikeText(head: ByteArray, headLen: Int): Boolean =
        BookFormat.isProbablyTextSample(head, headLen) ||
            BookFormat.isProbablyWindows1256Sample(head, headLen)

    /**
     * Is the source still reachable? For `file://`, the file must
     * exist. For `content://`, the persistable read permission
     * must still be held — the permission, not a stream open, is
     * checked, so listing the library never opens every book.
     * Copy books use the old rule (the stored file exists).
     */
    fun isSourceAvailable(context: Context, book: BookEntity): Boolean {
        if (!book.isInPlace()) return book.filePath.isNotBlank() && File(book.filePath).isFile
        val uriStr = book.sourceUri ?: return File(book.filePath).isFile
        return when (sourceScheme(uriStr)) {
            "file" -> {
                val path = Uri.parse(uriStr).path
                path != null && File(path).isFile
            }
            "content" -> context.contentResolver.persistedUriPermissions.any {
                it.uri.toString() == uriStr && it.isReadPermission
            }
            else -> false
        }
    }

    /**
     * Resolves [book] to a File the engines can open, materializing
     * the transient working copy for `content://` books when it is
     * missing or the source has changed. Throws IOException when
     * the source is gone — callers show the "file missing" UI
     * instead of opening the reader into an error.
     *
     * [onHash] (step 2, deferred hash): when the working copy is
     * built here, its bytes are digested WHILE copying — the hash
     * the register-only import skipped, for free — and reported
     * to the caller, which persists it on the row. On a cache
     * hit the hash is read back from the `.source-sha256`
     * sidecar written during that build, so no re-read is ever
     * needed to learn it. Callers without a row to update pass
     * nothing; the hash is best-effort, never load-bearing.
     */
    suspend fun resolve(
        context: Context,
        book: BookEntity,
        onHash: (suspend (String) -> Unit)? = null
    ): File = withContext(Dispatchers.IO) {
        if (!book.isInPlace()) return@withContext File(book.filePath)
        val uriStr = book.sourceUri ?: return@withContext File(book.filePath)
        val uri = Uri.parse(uriStr)
        when (sourceScheme(uriStr)) {
            "file" -> {
                val path = uri.path
                    ?: throw IOException("In-place source has no path: $uriStr")
                val file = File(path)
                if (!file.isFile) throw IOException("In-place source missing: $path")
                file
            }
            "content" -> {
                val lock = resolveLocks.computeIfAbsent(book.id) { Any() }
                val (resultFile, computedHash) = synchronized(lock) {
                    val dir = workingDir(context.cacheDir, book.id)
                    dir.mkdirs()
                    val (size, lastModified) = sourceInfo(context, uri)
                    val meta = File(dir, ".source-meta")
                    val wantedMeta = metaText(size, lastModified)
                    val existing = dir.listFiles()
                        ?.firstOrNull { it.isFile && it.name.startsWith("source.") }
                    // The cache is only trustworthy with a real
                    // fingerprint: when the provider reports no
                    // size and/or no mtime, metaText is "-1|-1"
                    // (or half-blind) and matches FOREVER, serving
                    // stale bytes after the source is replaced.
                    // Revalidate by rebuilding in that case — the
                    // copy digests while it goes, so a changed
                    // source is also re-hashed and progress reset
                    // through onHash. Same-size replacement is
                    // likewise only detectable via mtime.
                    val fingerprintKnown = size != null && lastModified != null
                    if (existing != null && fingerprintKnown &&
                        meta.takeIf { it.isFile }?.readText() == wantedMeta
                    ) {
                        val cachedHash = runCatching {
                            File(dir, ".source-sha256").takeIf { it.isFile }
                                ?.readText()?.takeIf { it.isNotBlank() }
                        }.getOrNull()
                        return@synchronized existing to cachedHash
                    }
                    val ext = book.filePath.substringAfterLast('.', "")
                        .takeIf { it.isNotBlank() }
                        ?: book.originalFileName?.substringAfterLast('.', "")
                            .orEmpty()
                    val working = workingFile(context.cacheDir, book.id, ext)
                    val tmp = File.createTempFile("source-", ".tmp", dir)
                    try {
                        if (size != null && size > MAX_WORKING_COPY_BYTES) {
                            throw IOException(
                                "In-place source too large: $size bytes"
                            )
                        }
                        val digest = java.security.MessageDigest.getInstance("SHA-256")
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            tmp.outputStream().use { output ->
                                val buf = ByteArray(64 * 1024)
                                var total = 0L
                                var zeroReads = 0
                                while (true) {
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    if (n == 0) {
                                        // A provider returning 0
                                        // forever must not spin.
                                        if (++zeroReads > 10_000) {
                                            throw IOException(
                                                "stalled input stream: $uriStr"
                                            )
                                        }
                                        continue
                                    }
                                    zeroReads = 0
                                    total += n
                                    // Cap even when the provider
                                    // reported no size: the working
                                    // copy must not fill the cache
                                    // with an unbounded source.
                                    if (total > MAX_WORKING_COPY_BYTES) {
                                        throw IOException(
                                            "In-place source too large: " +
                                                "exceeds $MAX_WORKING_COPY_BYTES bytes"
                                        )
                                    }
                                    output.write(buf, 0, n)
                                    digest.update(buf, 0, n)
                                }
                            }
                        } ?: throw IOException("Cannot open in-place source: $uriStr")
                        existing?.takeIf { it != working }?.delete()
                        if (working.exists()) working.delete()
                        if (!tmp.renameTo(working)) {
                            tmp.copyTo(working, overwrite = true)
                            tmp.delete()
                        }
                        // Hash sidecar FIRST, meta last: meta is the
                        // commit marker a cache hit trusts, so a
                        // crash between the two must leave meta
                        // stale (rebuild) rather than fresh meta
                        // paired with the previous content's hash.
                        // Both writes are temp+rename so a torn
                        // write never parses as a fingerprint.
                        val hash = runCatching {
                            digest.digest().joinToString("") { "%02x".format(it) }.also {
                                writeAtomically(File(dir, ".source-sha256"), it)
                            }
                        }.getOrNull()
                        writeAtomically(meta, wantedMeta)
                        val strong = BookFormat.detectStrongContent(working)
                        val finalFile = if (strong != null && strong.extension != ext) {
                            val renamed = workingFile(context.cacheDir, book.id, strong.extension)
                            if (working.renameTo(renamed)) renamed else working
                        } else {
                            working
                        }
                        finalFile to hash
                    } finally {
                        if (tmp.exists()) runCatching { tmp.delete() }
                    }
                }
                if (computedHash != null) {
                    runCatching { onHash?.invoke(computedHash) }
                }
                resultFile
            }
            else -> throw IOException("Unsupported in-place source: $uriStr")
        }
    }

    /** Best-effort release of a persistable permission on book removal. */
    fun releasePermission(context: Context, sourceUri: String?) {
        if (sourceUri.isNullOrBlank() || sourceScheme(sourceUri) != "content") return
        runCatching {
            context.contentResolver.releasePersistableUriPermission(
                Uri.parse(sourceUri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    /** Same ceiling the import copy enforces (Importer.MAX_BOOK_BYTES). */
    private const val MAX_WORKING_COPY_BYTES = 500L * 1024 * 1024

    /** Temp-file + rename in the same directory; never a torn write. */
    private fun writeAtomically(dest: File, text: String) {
        val tmp = File(dest.parentFile, dest.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(dest)) {
            dest.writeText(text)
            runCatching { tmp.delete() }
        }
    }

    private fun sourceInfo(context: Context, uri: Uri): Pair<Long?, Long?> {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED),
                null, null, null
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@runCatching null to null
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else null
                val mod = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else null
                size to mod
            } ?: (null to null)
        }.getOrDefault(null to null)
    }
}
