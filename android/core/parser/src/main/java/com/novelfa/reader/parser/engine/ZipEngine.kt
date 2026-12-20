package com.novelfa.reader.parser.engine

import com.novelfa.reader.model.ParsedBook
import com.novelfa.reader.parser.BookFormat
import com.novelfa.reader.parser.CbzBook
import com.novelfa.reader.parser.NestedArchive
import java.io.File

/**
 * A book candidate inside a ZIP archive: the entry's path inside
 * the archive, the format it claims, and the name shown to the user
 * when a choice is needed. The display name is book data (the file
 * name inside the archive), never a translated string.
 */
data class ArchiveCandidate(
    val entryName: String,
    val format: BookFormat,
    val displayName: String
)

/**
 * What a ZIP archive actually is. A ZIP is two different things in
 * Novelfa, and confusing them was a real bug: a ZIP of images is a
 * comic, but a ZIP carrying a book is that book. Previously routing
 * sent every `.zip` to the native comic viewer, so a ZIP containing
 * an EPUB opened as a (usually empty) comic. Now the archive is
 * classified from its central directory — entry names only, no
 * extraction — before any viewer is chosen.
 */
sealed class ZipKind {
    /** Only page images: a comic. [pageCount] is the image count. */
    data class ImageOnly(val pageCount: Int) : ZipKind()

    /** Exactly one book inside: it opens without asking. */
    internal data class SingleBook(val candidate: ArchiveCandidate) : ZipKind()

    /** Several books inside: the engine must not guess. This is
     *  ReadEra's ARCHIVE_COLLISION, surfaced as a choice dialog
     *  instead of a silent first-file open. */
    data class MultiBook(val candidates: List<ArchiveCandidate>) : ZipKind()

    /**
     * Exactly one nested RAR/CBR inside carries images: the
     * comic lives in that RAR, reached through the RAR engine
     * ([RarEngine]) after the entry is materialized. [entryName]
     * is the RAR's virtual path inside this ZIP; [pageCount] is
     * its flattened image count, nested containers included.
     * Several image-carrying nested RARs stay unreadable: they
     * would need a multi-source viewer, and silently opening
     * the first one would hide chapters.
     */
    data class SingleNestedRar(val entryName: String, val pageCount: Int) : ZipKind()

    /** Neither a book nor images: import fails, it never opens. */
    internal data object NothingReadable : ZipKind()
}

/**
 * The archive engine. It owns the ZIP-as-container question for
 * every caller: import (what row to create), routing (which viewer),
 * and open (which book inside, extracted on demand).
 *
 * Rules, in order:
 * - book candidates win over images: a ZIP with an EPUB inside is
 *   that EPUB, even if it also carries loose images;
 * - candidates are found from entry names only, skipping
 *   `__MACOSX/` junk and dot-files, at any folder depth;
 * - a single candidate opens directly; several candidates require
 *   an explicit user choice ([openCandidate]);
 * - image-only archives delegate to [CbzEngine] and never reach
 *   the HTML reader;
 * - nested archives ([NestedArchive]) are transparent: images and
 *   books hiding inside a `.zip`/`.cbz` entry count exactly like
 *   top-level ones, under virtual paths; a single nested
 *   `.rar`/`.cbr` carrying images is the same comic through the
 *   RAR engine instead ([ZipKind.SingleNestedRar]).
 */
object ZipEngine : BookEngine {
    override val format: BookFormat = BookFormat.ZIP

    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "avif")

    fun classify(source: File, nestedCacheDir: File? = null): ZipKind {
        // Tolerant listing (CbzBook.allEntryNames): one entry
        // with an unusual compression method must not fail the
        // whole classification, exactly as for CBZ imports.
        val names = CbzBook.allEntryNames(source)
            .filter { !it.endsWith('/') }
            .filter { !it.startsWith("__MACOSX/") }
            .filter { !it.substringAfterLast('/').startsWith(".") }
        val candidates = names.mapNotNull { name ->
            val format = bookFormatFor(name) ?: return@mapNotNull null
            ArchiveCandidate(name, format, name.substringAfterLast('/'))
        }.distinctBy { it.entryName }
        if (candidates.isNotEmpty()) {
            return if (candidates.size == 1) ZipKind.SingleBook(candidates[0])
            else ZipKind.MultiBook(candidates)
        }
        val images = names.count {
            it.substringAfterLast('.', "").lowercase() in imageExtensions
        }
        if (images > 0) {
            // CbzBook applies the same natural-order and junk
            // rules to the count the viewer will actually use —
            // and since imageEntryNames is nested-aware, the
            // count already includes images inside nested
            // archives when top-level images exist too.
            return ZipKind.ImageOnly(CbzBook.imageEntryNames(source).size)
        }
        // Nested archives: no direct images or books at the top
        // level, but chapters may hide inside nested containers
        // (one ZIP per chapter, all zipped again into this file).
        // The flattened list decides: images first, then books.
        val cache = nestedCacheDir ?: NestedArchive.defaultCacheDir()
        val nestedImages = runCatching {
            NestedArchive.imageEntries(source, cache)
        }.getOrNull().orEmpty()
        if (nestedImages.isNotEmpty()) {
            return ZipKind.ImageOnly(nestedImages.size)
        }
        val nestedBooks = runCatching {
            NestedArchive.bookEntries(source, cache)
        }.getOrNull().orEmpty()
        val nestedCandidates = nestedBooks.mapNotNull { name ->
            val format = bookFormatFor(name) ?: return@mapNotNull null
            ArchiveCandidate(name, format, name.substringAfterLast('/'))
        }.distinctBy { it.entryName }
        if (nestedCandidates.isNotEmpty()) {
            return if (nestedCandidates.size == 1) ZipKind.SingleBook(nestedCandidates[0])
            else ZipKind.MultiBook(nestedCandidates)
        }
        // A single nested RAR/CBR carrying images: the comic
        // lives in that RAR (possibly itself inside a nested
        // ZIP). The RAR engine counts its flattened pages; a
        // missing engine (no native lib) counts zero, so the
        // file degrades to unreadable instead of crashing.
        // Several image-carrying nested RARs stay unreadable:
        // they would need a multi-source viewer.
        val rarCandidates = runCatching {
            NestedArchive.containerEntries(source, cache)
        }.getOrNull().orEmpty()
            .filter {
                it.substringAfterLast('.', "").lowercase() in setOf("rar", "cbr")
            }
        val rarWithImages = rarCandidates.mapNotNull { entry ->
            val rarFile = runCatching {
                NestedArchive.materializeArchive(source, entry, cache)
            }.getOrNull() ?: return@mapNotNull null
            val count = RarEngine.nestedImageCount(rarFile, cache)
            if (count > 0) entry to count else null
        }
        if (rarWithImages.size == 1) {
            return ZipKind.SingleNestedRar(rarWithImages[0].first, rarWithImages[0].second)
        }
        return ZipKind.NothingReadable
    }

    /** Book format for one entry name, or null when it is not a book. */
    private fun bookFormatFor(name: String): BookFormat? =
        when (name.substringAfterLast('.', "").lowercase()) {
            "epub" -> BookFormat.EPUB
            "docx" -> BookFormat.DOCX
            "pdf" -> BookFormat.PDF
            "txt", "text" -> BookFormat.TXT
            "md", "markdown", "mdown" -> BookFormat.MARKDOWN
            "fb2" -> BookFormat.FB2
            "fbz" -> BookFormat.FBZ
            "rtf" -> BookFormat.RTF
            "mobi" -> BookFormat.MOBI
            "azw3", "azw" -> BookFormat.AZW3
            else -> null
        }

    override fun metadata(
        source: File,
        displayName: String,
        scratchDir: File,
        cancelCheck: (() -> Unit)?
    ): EngineMetadata {
        return when (val kind = classify(source)) {
            is ZipKind.ImageOnly -> CbzEngine.metadata(source, displayName, scratchDir, cancelCheck)
            is ZipKind.SingleNestedRar -> {
                // The comic lives in the nested RAR: its own
                // engine supplies the title and the first-page
                // cover, nested containers included.
                val rarFile = NestedArchive.materializeArchive(
                    source, kind.entryName, NestedArchive.defaultCacheDir()
                ) ?: throw IllegalArgumentException(
                    "Nested RAR not found in archive: $displayName"
                )
                when (CbzBook.archiveKind(rarFile)) {
                    "7Z" -> SevenZEngine.metadata(rarFile, displayName, scratchDir, cancelCheck)
                    "TAR" -> TarEngine.metadata(rarFile, displayName, scratchDir, cancelCheck)
                    else -> RarEngine.metadata(rarFile, displayName, scratchDir, cancelCheck)
                }
            }
            is ZipKind.SingleBook -> EngineMetadata(
                title = File(kind.candidate.displayName).nameWithoutExtension
                    .takeIf { it.isNotBlank() } ?: kind.candidate.displayName,
                chapterCount = null,
                coverFile = null
            )
            is ZipKind.MultiBook -> EngineMetadata(
                title = File(displayName).nameWithoutExtension
                    .takeIf { it.isNotBlank() } ?: displayName,
                chapterCount = null,
                coverFile = null
            )
            ZipKind.NothingReadable -> throw IllegalArgumentException(
                "ZIP archive has no readable book or images: $displayName"
            )
        }
    }

    override suspend fun open(
        source: File,
        outDir: File,
        chapterFallback: (Int) -> String,
        displayName: String?,
        onProgress: ((Int, Int) -> Unit)?,
        cancelCheck: (() -> Unit)?
    ): ParsedBook {
        return when (val kind = classify(source)) {
            is ZipKind.SingleBook -> openCandidate(
                source, kind.candidate, outDir, chapterFallback, displayName, onProgress, cancelCheck
            )
            is ZipKind.MultiBook -> throw IllegalStateException(
                "ZIP archive holds several books; a candidate must be chosen first"
            )
            is ZipKind.ImageOnly -> throw IllegalStateException(
                "Image-only ZIP archives open in the native image viewer"
            )
            is ZipKind.SingleNestedRar -> throw IllegalStateException(
                "ZIP archives whose comic lives in a nested RAR open in the native image viewer"
            )
            ZipKind.NothingReadable -> throw IllegalArgumentException(
                "ZIP archive has no readable book or images"
            )
        }
    }

    /**
     * Opens one chosen book from inside [source]: the entry is
     * extracted once, into the book's cache directory, and then
     * handed to that book's own engine. The archive itself is
     * never fully extracted. A virtual entry name (a book inside
     * a nested archive) resolves through the materialized chain
     * first, into the book's `nested` cache.
     */
    suspend fun openCandidate(
        source: File,
        candidate: ArchiveCandidate,
        outDir: File,
        chapterFallback: (Int) -> String,
        displayName: String?,
        onProgress: ((Int, Int) -> Unit)?,
        cancelCheck: (() -> Unit)?
    ): ParsedBook {
        val ext = candidate.entryName.substringAfterLast('.', candidate.format.extension)
        val extracted = File(outDir, "_candidate.$ext")
        val found = if (NestedArchive.isVirtualPath(candidate.entryName)) {
            val (archiveFile, innerName) = NestedArchive.resolveFile(
                source, candidate.entryName, File(outDir, "nested")
            ) ?: throw IllegalArgumentException(
                "Book entry not found in archive: ${candidate.entryName}"
            )
            ZipExtract.extractOne(archiveFile, innerName, extracted)
        } else {
            ZipExtract.extractOne(source, candidate.entryName, extracted)
        }
        if (!found) {
            throw IllegalArgumentException("Book entry not found in archive: ${candidate.entryName}")
        }
        return EngineRegistry.engineFor(candidate.format).open(
            extracted, outDir, chapterFallback,
            displayName ?: candidate.displayName, onProgress, cancelCheck
        )
    }
}
