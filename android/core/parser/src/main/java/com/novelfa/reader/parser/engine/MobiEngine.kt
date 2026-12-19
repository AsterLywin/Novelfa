package com.novelfa.reader.parser.engine

import com.novelfa.reader.model.ParsedBook
import com.novelfa.reader.parser.BookFormat
import com.novelfa.reader.parser.MobiParser
import java.io.File

/**
 * The MOBI/AZW/AZW3 engine.
 *
 *
 * Import is metadata-only, like EPUB/DOCX/FB2: [metadata] reads
 * the PalmDB record table and the header record(s) from disk
 * ([MobiParser.scanMetadata] on the file) and extracts the cover
 * record — the text records are never decoded at import. The
 * chapter count is unknown until open (MOBI carries no trustworthy
 * count short of decoding; see [MobiParser.Metadata]), so the
 * reader corrects the row at first open, like a lazy PDF row.
 *
 * A DRM-encrypted book fails [metadata] with
 * [com.novelfa.reader.parser.MobiDrmException] instead of being
 * shelved as a book that will never open; Huff/CDIC compression
 * fails [open] with
 * [com.novelfa.reader.parser.MobiUnsupportedCompressionException].
 */
object MobiEngine : BookEngine {
    override val format: BookFormat = BookFormat.MOBI


    override fun metadata(
        source: File,
        displayName: String,
        scratchDir: File,
        cancelCheck: (() -> Unit)?
    ): EngineMetadata {
        cancelCheck?.invoke()
        val fallbackTitle = File(displayName).nameWithoutExtension
            .takeIf { it.isNotBlank() } ?: displayName
        val scan = MobiParser.scanMetadata(source)
        val cover = MobiParser.extractCover(source, scratchDir)
        return EngineMetadata(
            title = scan.title?.takeIf { it.isNotBlank() } ?: fallbackTitle,
            chapterCount = null,
            coverFile = cover
        )
    }

    override suspend fun open(
        source: File,
        outDir: File,
        chapterFallback: (Int) -> String,
        displayName: String?,
        onProgress: ((Int, Int) -> Unit)?,
        cancelCheck: (() -> Unit)?
    ): ParsedBook {
        return MobiParser.parseFile(
            source,
            outDir,
            chapterFallback,
            displayName,
            cancelCheck
        )
    }
}
