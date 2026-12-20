package com.novelfa.reader.parser.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.novelfa.reader.model.ParsedBook
import com.novelfa.reader.parser.BookFormat
import com.novelfa.reader.parser.CbzBook
import com.novelfa.reader.parser.NestedArchive
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarFile

/** One entry of a 7z/TAR comic archive, name normalized to `/`. */
data class ComicArchiveEntry(
    val name: String,
    val size: Long,
    val isDirectory: Boolean
)

/**
 * Shared comic-archive behaviour for the containers Commons Compress
 * serves (7z/CB7 and TAR/CBT): the same book shape as CBZ/CBR —
 * image entries in natural order, foldered archives split into
 * chapters, nested containers flattened under virtual paths, first
 * readable page as cover, 64 MiB per-entry read cap, 500 MB nested
 * materialization cap, entry names never trusted as filesystem paths
 * (zip-slip: absolute, drive-letter and `..` names are dropped from
 * every listing, and materialization writes only to hash-named cache
 * files). Subclasses supply only list + read-one-entry.
 */
abstract class ComicArchiveEngine : BookEngine {

    /** Archive kind label matching [CbzBook.archiveKind] ("7Z"/"TAR"). */
    abstract val kind: String

    /** Entry listing, or null when unreadable / wrong password. */
    abstract fun listEntries(
        source: File,
        password: CharArray? = null
    ): List<ComicArchiveEntry>?

    /** One entry's bytes capped at [maxBytes], or null on failure. */
    abstract fun readEntryBytes(
        source: File,
        entry: ComicArchiveEntry,
        password: CharArray? = null,
        maxBytes: Long = MAX_ENTRY_BYTES
    ): ByteArray?

    fun imageEntryNames(entries: List<ComicArchiveEntry>): List<String> =
        entries.filter { !it.isDirectory && CbzBook.isImageEntry(it.name) }
            .map { it.name }
            .sortedWith(CbzBook::compareNatural)

    fun chapters(entries: List<ComicArchiveEntry>): List<CbzBook.CbzChapter> =
        CbzBook.chaptersForEntries(imageEntryNames(entries))

    /** Materializes one nested container entry into [cacheDir]. */
    fun materializeNested(
        source: File,
        entry: ComicArchiveEntry,
        cacheDir: File,
        password: CharArray? = null
    ): File? {
        if (entry.size <= 0 || entry.size > ZipExtract.MAX_BYTES) return null
        val ext = when (entry.name.substringAfterLast('.', "").lowercase()) {
            "rar", "cbr" -> "rar"
            "7z", "cb7" -> "7z"
            "tar", "cbt" -> "tar"
            else -> "zip"
        }
        return NestedArchive.materializeFile(
            cacheDir, NestedArchive.fileSignatureKey(source, entry.name), ext
        ) { dest ->
            val bytes = readEntryBytes(source, entry, password, ZipExtract.MAX_BYTES)
                ?: return@materializeFile -1
            runCatching { dest.writeBytes(bytes); 0 }.getOrDefault(-1)
        }
    }

    /** Flattened image list, nested containers included. */
    fun nestedImageEntryNames(
        source: File,
        entries: List<ComicArchiveEntry>,
        cacheDir: File,
        password: CharArray? = null,
        depth: Int = NestedArchive.MAX_DEPTH
    ): List<String> {
        val out = imageEntryNames(entries).toMutableList()
        if (depth <= 1) return out.sortedWith(CbzBook::compareNatural)
        val containers = entries
            .filter { !it.isDirectory && NestedArchive.isContainerName(it.name) }
            .sortedWith { a, b -> CbzBook.compareNatural(a.name, b.name) }
        for (entry in containers) {
            val file = runCatching {
                materializeNested(source, entry, cacheDir, password)
            }.getOrNull() ?: continue
            val nested = nestedImagesOf(file, cacheDir, depth - 1)
            out += nested.map { "${entry.name}/$it" }
            if (out.size >= ZipExtract.MAX_ENTRIES) break
        }
        return out.sortedWith(CbzBook::compareNatural).take(ZipExtract.MAX_ENTRIES)
    }

    fun nestedImageCount(source: File, cacheDir: File): Int =
        runCatching {
            val entries = listEntries(source) ?: return 0
            nestedImageEntryNames(source, entries, cacheDir).size
        }.getOrDefault(0)

    /** One page's bytes by virtual path, or null when any level fails. */
    fun readPageBytes(
        source: File,
        entries: List<ComicArchiveEntry>,
        name: String,
        cacheDir: File,
        password: CharArray? = null
    ): ByteArray? {
        if (!NestedArchive.isContainerPath(name)) {
            val entry = entries.firstOrNull { it.name == name } ?: return null
            return readEntryBytes(source, entry, password)
        }
        val parts = name.split('/')
        val at = parts.dropLast(1).indexOfFirst { NestedArchive.isContainerName(it) }
        if (at < 0) return null
        val prefix = if (at == 0) "" else parts.take(at).joinToString("/") + "/"
        val entry = entries.firstOrNull { it.name == prefix + parts[at] } ?: return null
        val file = materializeNested(source, entry, cacheDir, password) ?: return null
        val rest = parts.drop(at + 1).joinToString("/")
        return readNestedPage(file, rest, cacheDir)
    }

    override fun metadata(
        source: File,
        displayName: String,
        scratchDir: File,
        cancelCheck: (() -> Unit)?
    ): EngineMetadata {
        if (CbzBook.archiveKind(source) != kind) throw IllegalArgumentException(
            "Not a $kind archive: $displayName"
        )
        val entries = listEntries(source)
        if (entries == null) {
            // Header-encrypted 7z cannot even list without the
            // password: import lazily (page count unknown, no
            // cover) and let the viewer ask, like a password PDF.
            // A merely corrupt archive takes the same path and
            // fails at open with the password dialog first — the
            // honest trade for not rejecting encrypted books.
            if (kind == "7Z") {
                return EngineMetadata(
                    title = File(displayName).nameWithoutExtension
                        .takeIf { it.isNotBlank() } ?: displayName,
                    chapterCount = 0,
                    coverFile = null
                )
            }
            throw IllegalArgumentException("Cannot list $kind archive: $displayName")
        }
        cancelCheck?.invoke()
        val pages = nestedImageEntryNames(
            source, entries, NestedArchive.defaultCacheDir()
        )
        if (pages.isEmpty()) throw IllegalArgumentException(
            "Comic archive has no readable images: $displayName"
        )
        val coverFile = extractFirstImage(source, entries, pages, scratchDir)
        return EngineMetadata(
            title = File(displayName).nameWithoutExtension
                .takeIf { it.isNotBlank() } ?: displayName,
            chapterCount = pages.size,
            coverFile = coverFile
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
        throw IllegalStateException(
            "$kind books open in the native image viewer, not through the HTML reader"
        )
    }

    private fun extractFirstImage(
        source: File,
        entries: List<ComicArchiveEntry>,
        pageNames: List<String>,
        scratchDir: File
    ): File? {
        val cacheDir = NestedArchive.defaultCacheDir()
        for (name in pageNames) {
            val bytes = readPageBytes(source, entries, name, cacheDir) ?: continue
            if (bytes.isEmpty()) continue
            scratchDir.mkdirs()
            if (bytes.size <= MAX_COVER_BYTES) {
                val dest = File(
                    scratchDir, "cover." + name.substringAfterLast('.', "jpg")
                )
                runCatching { dest.writeBytes(bytes) }.getOrNull() ?: continue
                return dest.takeIf { it.exists() && it.length() > 0 } ?: continue
            }
            downsampledCover(bytes, scratchDir)?.let { return it }
        }
        return null
    }

    private fun downsampledCover(bytes: ByteArray, scratchDir: File): File? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > 1200 ||
            bounds.outHeight / sample > 1200
        ) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            ?: return null
        scratchDir.mkdirs()
        val dest = File(scratchDir, "cover.jpg")
        try {
            dest.outputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            return dest.takeIf { it.exists() && it.length() > 0 }
        } finally {
            bitmap.recycle()
        }
    }

    companion object {
        const val MAX_ENTRY_BYTES = 64L * 1024 * 1024
        private const val MAX_COVER_BYTES = 5L * 1024 * 1024

        /** Normalizes `\` to `/`; null for unsafe (zip-slip) names. */
        fun safeName(raw: String): String? {
            val name = raw.replace('\\', '/').trim()
            if (name.isEmpty() || name.startsWith("/")) return null
            if (name.length >= 2 && name[1] == ':' && name[0].isLetter()) return null
            if (name.split('/').any { it == ".." }) return null
            return name
        }

        fun readCapped(input: InputStream, maxBytes: Long): ByteArray? {
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > maxBytes) return null
                out.write(buf, 0, n)
            }
            return out.toByteArray().takeIf { it.isNotEmpty() }
        }

        /** Flattened images of a materialized nested archive file. */
        fun nestedImagesOf(file: File, cacheDir: File, depth: Int): List<String> =
            when (CbzBook.archiveKind(file)) {
                "ZIP" -> runCatching {
                    NestedArchive.imageEntries(file, cacheDir, depth)
                }.getOrNull().orEmpty()
                "RAR" -> {
                    val sub = RarEngine.listEntries(file) ?: return emptyList()
                    RarEngine.nestedImageEntryNames(file, sub, cacheDir, null, depth)
                }
                "7Z" -> {
                    val sub = SevenZEngine.listEntries(file) ?: return emptyList()
                    SevenZEngine.nestedImageEntryNames(file, sub, cacheDir, null, depth)
                }
                "TAR" -> {
                    val sub = TarEngine.listEntries(file) ?: return emptyList()
                    TarEngine.nestedImageEntryNames(file, sub, cacheDir, null, depth)
                }
                else -> emptyList()
            }

        /** One page from a materialized nested archive file. */
        fun readNestedPage(file: File, rest: String, cacheDir: File): ByteArray? =
            when (CbzBook.archiveKind(file)) {
                "ZIP" -> if (NestedArchive.isContainerPath(rest)) {
                    val parts = rest.split('/')
                    val at = parts.dropLast(1)
                        .indexOfFirst { NestedArchive.isContainerName(it) }
                    if (at < 0) {
                        CbzBook.readEntryBytes(file, rest)
                    } else {
                        val prefix =
                            if (at == 0) "" else parts.take(at).joinToString("/") + "/"
                        val nested = NestedArchive.materialize(
                            file, prefix + parts[at], cacheDir
                        ) ?: return null
                        readNestedPage(
                            nested, parts.drop(at + 1).joinToString("/"), cacheDir
                        )
                    }
                } else {
                    CbzBook.readEntryBytes(file, rest)
                }
                "RAR" -> {
                    val sub = RarEngine.listEntries(file) ?: return null
                    RarEngine.readPageBytes(file, sub, rest, cacheDir)
                }
                "7Z" -> {
                    val sub = SevenZEngine.listEntries(file) ?: return null
                    SevenZEngine.readPageBytes(file, sub, rest, cacheDir)
                }
                "TAR" -> {
                    val sub = TarEngine.listEntries(file) ?: return null
                    TarEngine.readPageBytes(file, sub, rest, cacheDir)
                }
                else -> null
            }
    }
}

/**
 * 7z/CB7 comic engine (Apache Commons Compress + XZ, both
 * permissive-licensed): solid archives, LZMA/LZMA2/BCJ/Delta/Copy
 * and AES-256 content/header encryption with the session password.
 * Listing a header-encrypted archive without the password fails
 * cleanly (null), which import treats as lazy and the viewer turns
 * into the password dialog.
 */
object SevenZEngine : ComicArchiveEngine() {
    override val format: BookFormat = BookFormat.CB7
    override val kind: String = "7Z"

    override fun listEntries(
        source: File,
        password: CharArray?
    ): List<ComicArchiveEntry>? = runCatching {
        SevenZFile(source, password).use { seven ->
            seven.entries.mapNotNull { entry ->
                if (entry.isAntiItem) return@mapNotNull null
                val name = safeName(entry.name) ?: return@mapNotNull null
                ComicArchiveEntry(name, entry.size, entry.isDirectory)
            }.take(ZipExtract.MAX_ENTRIES)
        }
    }.getOrNull()

    override fun readEntryBytes(
        source: File,
        entry: ComicArchiveEntry,
        password: CharArray?,
        maxBytes: Long
    ): ByteArray? {
        if (entry.size > maxBytes) return null
        return runCatching {
            SevenZFile(source, password).use { seven ->
                val real = seven.entries.firstOrNull {
                    safeName(it.name) == entry.name && !it.isDirectory
                } ?: return@use null
                seven.getInputStream(real).use { readCapped(it, maxBytes) }
            }
        }.getOrNull()
    }

    /** True when the archive lists only with a password (or is corrupt). */
    fun needsPassword(source: File): Boolean =
        CbzBook.archiveKind(source) == "7Z" && listEntries(source) == null
}

/**
 * TAR/CBT comic engine: uncompressed tar (ustar/GNU long names/PAX
 * via Commons Compress). No password concept; a .tar.gz is not a
 * CBT and fails listing cleanly.
 */
object TarEngine : ComicArchiveEngine() {
    override val format: BookFormat = BookFormat.CBT
    override val kind: String = "TAR"

    override fun listEntries(
        source: File,
        password: CharArray?
    ): List<ComicArchiveEntry>? = runCatching {
        TarFile(source).use { tar ->
            tar.entries.mapNotNull { entry ->
                // Links/devices/fifos are never pages and never
                // materialized: only regular files and dirs list.
                if (!entry.isFile && !entry.isDirectory) return@mapNotNull null
                val name = safeName(entry.name) ?: return@mapNotNull null
                ComicArchiveEntry(name, entry.size, entry.isDirectory)
            }.take(ZipExtract.MAX_ENTRIES)
        }
    }.getOrNull()

    override fun readEntryBytes(
        source: File,
        entry: ComicArchiveEntry,
        password: CharArray?,
        maxBytes: Long
    ): ByteArray? {
        if (entry.size > maxBytes) return null
        return runCatching {
            TarFile(source).use { tar ->
                val real = tar.entries.firstOrNull {
                    safeName(it.name) == entry.name && it.isFile
                } ?: return@use null
                tar.getInputStream(real).use { readCapped(it, maxBytes) }
            }
        }.getOrNull()
    }
}

/** Stream helper for viewer stores. */
private fun comicArchiveStream(bytes: ByteArray?): InputStream? =
    bytes?.let { ByteArrayInputStream(it) }
