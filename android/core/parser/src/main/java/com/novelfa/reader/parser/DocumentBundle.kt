package com.novelfa.reader.parser

import com.novelfa.reader.data.DiagLog
import com.novelfa.reader.parser.engine.ZipExtract
import java.io.File
import java.io.IOException
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * One readable document inside a document-bundle ZIP (Ali
 * upstream ArchiveBundle/ArchiveWindow parity): its path inside
 * the archive ([entryName], a virtual `inner.zip/book.epub`
 * path for a document one nested level down), the format it
 * claims, the name shown in the bundle list, its uncompressed
 * size (-1 when the tolerant listing could not read it) and
 * its CRC (-1 unknown). [readable] is false for an entry the
 * list can show but the reader cannot serve — an unsupported
 * compression method, an empty file, or one over the per-entry
 * size cap — so the bundle list renders an error row instead
 * of failing the whole bundle.
 */
data class BundleEntry(
    val entryName: String,
    val format: BookFormat,
    val displayName: String,
    val sizeBytes: Long = -1L,
    val crc: Long = -1L,
    val readable: Boolean = true
)

/**
 * The result of listing one archive as a document bundle.
 * [imageCount] counts loose page images (the mixed-archive
 * decision input), [rejectedCount] counts document entries
 * refused by the safety rules (unsafe path, duplicate name),
 * and [truncated] is true when a cap stopped the scan before
 * the archive ended — the list is then partial and says so.
 */
data class BundleListing(
    val entries: List<BundleEntry>,
    val imageCount: Int = 0,
    val rejectedCount: Int = 0,
    val truncated: Boolean = false
) {
    /** A bundle is two or more documents; one document is just that book. */
    val isBundle: Boolean get() = entries.size >= 2
}

/**
 * Document-bundle ZIPs: an archive carrying several documents
 * (EPUB/PDF/DOCX/TXT/Markdown/FB2/FBZ/RTF — every document
 * format Novelfa reads; standalone HTML is not one, so .html
 * entries are not bundle documents) imports as ONE library
 * item whose inner files list and open separately. This
 * object owns the archive side: detection/listing from the
 * central directory (no extraction) and on-demand extraction
 * of a single chosen entry. Identity, progress and UI live in
 * data/BundleStore.kt and library/BundleScreen.kt.
 *
 * Decisions, stated once here:
 * - Comic vs bundle: loose images with NO top-level document
 *   are a comic, exactly as before (a chapter-per-ZIP manhwa
 *   pack whose nested archives carry a stray .txt stays a
 *   comic). Two or more documents make a bundle even when
 *   images ride along; the images are then ignored — not
 *   listed, not extracted (mixed image+document ZIP). When
 *   the documents hide only inside nested archives, they win
 *   only when they are at least as numerous as the nested
 *   images (a volume pack with a cover per volume is a
 *   bundle; a chapter pack with hundreds of pages and a
 *   credits .txt per chapter is a comic).
 * - One document is not a bundle: it opens directly, as
 *   [com.novelfa.reader.parser.engine.ZipKind.SingleBook]
 *   always has.
 * - Nested ZIPs: ONE level. Documents inside a nested
 *   .zip/.cbz are listed under virtual paths; a document two
 *   archive levels down is not listed. The nested archive
 *   itself is materialized into the nested cache to list it
 *   (the existing [NestedArchive] machinery, same caps);
 *   documents are never extracted upfront.
 * - Executables and every other non-document entry are never
 *   listed and never extracted. Extraction writes to a
 *   caller-chosen hash-named file, never to the entry's own
 *   path, and unsafe entry names (`../`, absolute, drive,
 *   backslash traversal) are rejected at listing time anyway
 *   (zip-slip defence in depth).
 * - Caps: at most [MAX_SCANNED_ENTRIES] entries scanned per
 *   archive level, [MAX_BUNDLE_DOCUMENTS] documents listed,
 *   [MAX_NESTED_ARCHIVES] nested archives opened, and
 *   [ZipExtract.MAX_BYTES] uncompressed bytes per extracted
 *   document. Hitting a scan cap truncates the list (flagged
 *   in [BundleListing.truncated]) instead of failing import.
 */
object DocumentBundle {

    const val MAX_SCANNED_ENTRIES = 10_000
    const val MAX_BUNDLE_DOCUMENTS = 500
    const val MAX_NESTED_ARCHIVES = 50

    /** Document format for one entry name, or null when it is not a document. */
    fun documentFormatFor(name: String): BookFormat? =
        when (name.substringAfterLast('.', "").lowercase()) {
            "epub" -> BookFormat.EPUB
            "pdf" -> BookFormat.PDF
            "docx" -> BookFormat.DOCX
            "txt", "text" -> BookFormat.TXT
            "md", "markdown", "mdown" -> BookFormat.MARKDOWN
            "fb2" -> BookFormat.FB2
            "fbz" -> BookFormat.FBZ
            "rtf" -> BookFormat.RTF
            "mobi" -> BookFormat.MOBI
            "azw3", "azw" -> BookFormat.AZW3
            else -> null
        }

    /**
     * Zip-slip guard for one entry name: relative, no `..`
     * segment under either separator, no drive prefix, no NUL.
     * A name that fails is never listed, so it can never reach
     * extraction at all.
     */
    fun isSafeEntryName(name: String): Boolean {
        if (name.isBlank() || name.contains('\u0000')) return false
        if (name.startsWith("/") || name.startsWith("\\")) return false
        if (name.length >= 2 && name[1] == ':' && name[0].isLetter()) return false
        return name.split('/', '\\').none { it == ".." }
    }

    private fun isJunk(name: String): Boolean =
        name.endsWith('/') || name.startsWith("__MACOSX/") ||
            name.substringAfterLast('/').startsWith(".")

    /** Raw central-directory row: name plus what the platform reader knows. */
    private data class RawEntry(
        val name: String,
        val size: Long,
        val crc: Long,
        val method: Int
    )

    /**
     * Central-directory rows of [source]. The platform reader
     * supplies size/CRC/method; when it refuses the archive
     * (one entry with an unusual method poisons the whole
     * listing), the tolerant name scan still lists the
     * documents, with unknown size/CRC — extraction then
     * decides per entry. Throws only when no reader can list
     * the file at all (not a ZIP / truncated beyond recovery).
     */
    private fun rawEntries(source: File): List<RawEntry> {
        if (CbzBook.archiveKind(source) == "RAR") {
            // A RAR carrying documents lists through the native
            // bridge; no CRC is exposed, extraction verifies size.
            val listed = com.novelfa.reader.parser.engine.RarEngine
                .listEntries(source)
                ?: throw IOException("Cannot list RAR archive: ${source.name}")
            return listed.filter { !it.isDirectory }
                .map { RawEntry(it.name, it.unpackedSize, -1L, ZipEntry.DEFLATED) }
        }
        try {
            ZipFile(source).use { zip ->
                return zip.entries().toList().map {
                    RawEntry(it.name, it.size, it.crc, it.method)
                }
            }
        } catch (first: Exception) {
            val names = runCatching { CbzBook.allEntryNames(source) }
                .getOrElse { throw first }
            return names.map { RawEntry(it, -1L, -1L, ZipEntry.DEFLATED) }
        }
    }

    private class Scan(
        val docs: MutableList<BundleEntry> = mutableListOf(),
        var images: Int = 0,
        var rejected: Int = 0,
        var truncated: Boolean = false,
        val nestedArchives: MutableList<String> = mutableListOf()
    )

    /**
     * Scans one archive level. [prefix] is the virtual path of
     * this level ("" at the top, `inner.zip/` one level down);
     * nested archives are only collected at the top level, so
     * documents two levels down never enter the list.
     */
    private fun scanLevel(
        source: File,
        prefix: String,
        seen: MutableSet<String>,
        scan: Scan
    ) {
        val raw = rawEntries(source)
        if (raw.size > MAX_SCANNED_ENTRIES) scan.truncated = true
        for (entry in raw.take(MAX_SCANNED_ENTRIES)) {
            val name = entry.name
            if (isJunk(name)) continue
            if (prefix.isEmpty() && NestedArchive.isArchiveName(name)) {
                if (scan.nestedArchives.size < MAX_NESTED_ARCHIVES) {
                    scan.nestedArchives += name
                } else {
                    scan.truncated = true
                }
                continue
            }
            if (CbzBook.isImageEntry(name)) {
                scan.images++
                continue
            }
            val format = documentFormatFor(name) ?: continue
            val virtual = prefix + name
            if (!isSafeEntryName(name) || !seen.add(virtual)) {
                // Unsafe path, or a duplicate entry name (the
                // second copy could never be extracted by name
                // reliably — ZipFile.getEntry finds the first).
                scan.rejected++
                continue
            }
            if (scan.docs.size >= MAX_BUNDLE_DOCUMENTS) {
                scan.truncated = true
                continue
            }
            val readable = entry.size != 0L &&
                entry.size <= ZipExtract.MAX_BYTES &&
                (entry.method == ZipEntry.STORED || entry.method == ZipEntry.DEFLATED)
            scan.docs += BundleEntry(
                entryName = virtual,
                format = format,
                displayName = name.substringAfterLast('/'),
                sizeBytes = entry.size,
                crc = entry.crc,
                readable = readable
            )
        }
    }

    /**
     * Lists [source] as a document bundle. Throws when the
     * archive cannot be listed at all; a listable archive with
     * fewer than two documents simply returns
     * [BundleListing.isBundle] false and the caller keeps its
     * existing single-book/comic routing.
     */
    fun list(source: File, nestedCacheDir: File? = null): BundleListing {
        val scan = Scan()
        val seen = mutableSetOf<String>()
        scanLevel(source, "", seen, scan)
        val topDocs = scan.docs.size
        val topImages = scan.images
        // Comic wins at the top level: images and no top-level
        // document is a comic pack, even if nested archives
        // hide documents. No nested scan is paid for it.
        if (topDocs == 0 && topImages > 0) {
            return BundleListing(
                entries = emptyList(),
                imageCount = scan.images,
                rejectedCount = scan.rejected,
                truncated = scan.truncated
            )
        }
        // One nested level: documents inside nested archives
        // join the list under virtual paths. An unreadable
        // nested archive is skipped, never fatal — the rest of
        // the bundle still lists.
        val cache = nestedCacheDir ?: NestedArchive.defaultCacheDir()
        for (arc in scan.nestedArchives) {
            if (scan.docs.size >= MAX_BUNDLE_DOCUMENTS) {
                scan.truncated = true
                break
            }
            val file = runCatching {
                if (CbzBook.archiveKind(source) == "RAR") {
                    val entries = com.novelfa.reader.parser.engine.RarEngine
                        .listEntries(source) ?: return@runCatching null
                    val entry = entries.firstOrNull { it.name == arc }
                        ?: return@runCatching null
                    com.novelfa.reader.parser.engine.RarEngine
                        .materializeNested(source, entry, cache)
                } else {
                    NestedArchive.materialize(source, arc, cache)
                }
            }.getOrNull() ?: continue
            runCatching { scanLevel(file, "$arc/", seen, scan) }
                .onFailure {
                    DiagLog.w("NovelfaBundle", "nested listing failed: $arc", it)
                }
        }
        // Documents only inside nested archives, outnumbered
        // by nested page images: a chapter-per-ZIP comic pack
        // with a stray text file per chapter, not a bundle.
        if (topDocs == 0 && scan.images > scan.docs.size) {
            return BundleListing(
                entries = emptyList(),
                imageCount = scan.images,
                rejectedCount = scan.rejected,
                truncated = scan.truncated
            )
        }
        val entries = scan.docs.sortedWith { a, b ->
            CbzBook.compareNatural(a.entryName, b.entryName)
        }
        return BundleListing(
            entries = entries,
            imageCount = scan.images,
            rejectedCount = scan.rejected,
            truncated = scan.truncated
        )
    }

    /**
     * Extracts ONE bundle document to [destFile] (a
     * hash-named cache file chosen by the caller — never a
     * path derived from the entry name), bounded by
     * [ZipExtract.MAX_BYTES] and CRC-verified when the
     * listing knew the CRC. Written via a temp sibling and
     * renamed, so a killed extraction never leaves a partial
     * file the next open would trust. Throws [IOException]
     * for a missing, encrypted, unsupported-method, oversize
     * or corrupt entry — the reader's existing error screen
     * is the surface for that.
     */
    fun extract(
        source: File,
        entry: BundleEntry,
        destFile: File,
        nestedCacheDir: File? = null
    ): File {
        if (!entry.readable) {
            throw IOException("Bundle entry is not readable: ${entry.entryName}")
        }
        if (entry.sizeBytes > ZipExtract.MAX_BYTES) {
            throw IOException("Bundle entry exceeds size limit: ${entry.entryName}")
        }
        // Already extracted and intact: reuse, do not re-inflate
        // a large document on every open.
        if (destFile.isFile && entry.sizeBytes >= 0 &&
            destFile.length() == entry.sizeBytes
        ) {
            return destFile
        }
        val cacheDir = nestedCacheDir ?: NestedArchive.defaultCacheDir()
        if (CbzBook.archiveKind(source) == "RAR" &&
            !NestedArchive.isContainerPath(entry.entryName)
        ) {
            // Direct-to-disk native extraction: a document can be
            // far larger than a comic page, never held in RAM.
            val entries = com.novelfa.reader.parser.engine.RarEngine
                .listEntries(source)
                ?: throw IOException("Cannot list RAR archive: ${source.name}")
            val rarEntry = entries.firstOrNull { it.name == entry.entryName }
                ?: throw IOException("Bundle entry cannot be opened: ${entry.entryName}")
            destFile.parentFile?.mkdirs()
            val tmpFile = File(destFile.parentFile, destFile.name + ".tmp")
            val rc = RarNative.nExtractEntryToFile(
                source.absolutePath, null, rarEntry.name,
                rarEntry.headerOffset, rarEntry.isSolid, tmpFile.absolutePath
            )
            if (rc != 0 || !tmpFile.isFile || tmpFile.length() == 0L ||
                tmpFile.length() > ZipExtract.MAX_BYTES ||
                (entry.sizeBytes >= 0 && tmpFile.length() != entry.sizeBytes)
            ) {
                runCatching { tmpFile.delete() }
                throw IOException("Bundle entry is corrupt: ${entry.entryName}")
            }
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }
            return destFile
        }
        val stream = if (CbzBook.archiveKind(source) == "RAR") {
            val entries = com.novelfa.reader.parser.engine.RarEngine
                .listEntries(source)
                ?: throw IOException("Cannot list RAR archive: ${source.name}")
            com.novelfa.reader.parser.engine.RarEngine
                .openNestedEntry(source, entries, entry.entryName, cacheDir)
        } else {
            CbzBook.openEntryStream(source, entry.entryName, cacheDir)
        } ?: throw IOException("Bundle entry cannot be opened: ${entry.entryName}")
        destFile.parentFile?.mkdirs()
        val tmp = File(destFile.parentFile, destFile.name + ".tmp")
        try {
            val crc = CRC32()
            var total = 0L
            stream.use { input ->
                tmp.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > ZipExtract.MAX_BYTES) {
                            throw IOException(
                                "Bundle entry exceeds size limit: ${entry.entryName}"
                            )
                        }
                        crc.update(buf, 0, n)
                        output.write(buf, 0, n)
                    }
                }
            }
            if (total == 0L) {
                throw IOException("Bundle entry is empty: ${entry.entryName}")
            }
            if (entry.sizeBytes >= 0 && total != entry.sizeBytes) {
                throw IOException("Bundle entry is corrupt (size): ${entry.entryName}")
            }
            if (entry.crc >= 0 && crc.value != entry.crc) {
                throw IOException("Bundle entry is corrupt (CRC): ${entry.entryName}")
            }
            if (!tmp.renameTo(destFile)) {
                // Lost a race with a parallel extraction of the
                // same entry: the winner's file is the result.
                if (destFile.isFile && destFile.length() == total) return destFile
                tmp.copyTo(destFile, overwrite = true)
                tmp.delete()
            }
            return destFile
        } catch (e: Exception) {
            runCatching { tmp.delete() }
            throw e
        }
    }
}
