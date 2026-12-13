package com.novelfa.reader.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.novelfa.reader.parser.BookFormat
import com.novelfa.reader.parser.CbzBook

/**
 * Series-folder scan (2026-12-13, Koma's in-place folder
 * library in Novelfa's form): the user picks ONE folder —
 * a series folder of chapter archives, or a shelf of series
 * subfolders — and every supported book under it is found
 * recursively, in natural reading order, for the normal
 * batch import to register in place. No per-file picking,
 * and no copy: the files stay where they live (the caller
 * takes the persistable tree grant first, and
 * [Importer] recognises child documents under that grant).
 *
 * The scan itself is read-only and bounded: depth and file
 * caps keep a pick of the whole storage root from turning
 * into an unbounded walk, hidden/dot entries and macOS
 * resource-fork junk are skipped, and only names whose
 * extension is a supported book format are collected (the
 * importer still validates content per file, so a renamed
 * non-book fails its own import, not the batch).
 */
/**
 * Path-boundary ancestry for provider document ids:
 * "primary:Manga/Series/ch1.cbz" is under the
 * "primary:Manga/Series" tree, "primary:Manga/Series2/ch1.cbz"
 * is not. The tree document itself counts as under itself.
 */
internal fun isDocumentUnderTree(documentId: String, treeId: String): Boolean =
    documentId == treeId || documentId.startsWith("$treeId/")

object FolderScanner {

    data class Found(val uri: Uri, val relativePath: String)

    const val MAX_DEPTH = 8
    const val MAX_FILES = 2000

    /** A name the scan collects: supported extension, not hidden. */
    fun isSupportedBookName(name: String): Boolean {
        if (name.startsWith(".") || name.startsWith("._")) return false
        return BookFormat.fromExtension(name) != null
    }

    /** Natural reading order by relative path (ch2 before ch10). */
    fun sorted(found: List<Found>): List<Found> =
        found.sortedWith { a, b -> CbzBook.compareNatural(a.relativePath, b.relativePath) }

    /**
     * Recursive walk of [treeUri] (an OpenDocumentTree
     * result). Blocking SAF queries — call on IO. A folder
     * the provider refuses to list is skipped, never fatal:
     * one unreadable subfolder must not lose the rest of the
     * series.
     */
    fun scan(context: Context, treeUri: Uri): List<Found> {
        val found = mutableListOf<Found>()
        val rootId = runCatching {
            DocumentsContract.getTreeDocumentId(treeUri)
        }.getOrNull() ?: return emptyList()
        walk(context, treeUri, rootId, prefix = "", depth = 0, found = found)
        return sorted(found)
    }

    private fun walk(
        context: Context,
        treeUri: Uri,
        documentId: String,
        prefix: String,
        depth: Int,
        found: MutableList<Found>
    ) {
        if (depth > MAX_DEPTH || found.size >= MAX_FILES) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
            treeUri, documentId
        )
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        val cursor = runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)
        }.getOrNull() ?: return
        cursor.use {
            val idIdx = it.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = it.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = it.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            if (idIdx < 0 || nameIdx < 0 || mimeIdx < 0) return
            while (it.moveToNext()) {
                if (found.size >= MAX_FILES) return
                val childId = it.getString(idIdx) ?: continue
                val name = it.getString(nameIdx) ?: continue
                val mime = it.getString(mimeIdx)
                if (name.startsWith(".") || name == "__MACOSX") continue
                val relative = if (prefix.isEmpty()) name else "$prefix/$name"
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    walk(context, treeUri, childId, relative, depth + 1, found)
                } else if (isSupportedBookName(name)) {
                    found += Found(
                        uri = DocumentsContract.buildDocumentUriUsingTree(
                            treeUri, childId
                        ),
                        relativePath = relative
                    )
                }
            }
        }
    }
}
