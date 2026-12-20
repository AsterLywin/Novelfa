package com.novelfa.reader.parser

import com.novelfa.reader.model.ParsedBook
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.Charset

/**
 * The book is DRM-encrypted (PalmDOC encryption field != 0: 1 = old
 * Mobipocket encryption, 2 = Kindle DRM). Novelfa never attempts to
 * decrypt; the importer can tell this apart from a corrupt file and
 * say so, exactly like the PDF password exceptions in PdfSecurity.
 */
internal class MobiDrmException(message: String) : Exception(message)

/**
 * The book uses a compression Novelfa does not decode (Huff/CDIC,
 * compression field 17480). A clear refusal instead of garbage text.
 */
internal class MobiUnsupportedCompressionException(message: String) : Exception(message)

/**
 * MOBI / AZW / AZW3 (KF8) books — pure-Kotlin PalmDB + MOBI parser.
 *
 * Shape of the format, as handled here:
 * - PalmDB container: 78-byte header (type "BOOK", creator "MOBI"),
 *   then the record table (8 bytes per record: data offset, flags,
 *   unique id). Record data runs from its offset to the next
 *   record's offset (or EOF for the last).
 * - Record 0: 16-byte PalmDOC header (compression, uncompressed text
 *   length, text record count/size, encryption), then the MOBI
 *   header (encoding, full-name offset/length, first image record,
 *   EXTH flags, extra-data flags), then the EXTH block when the
 *   EXTH flag is set (author, publisher, description, ISBN, ASIN,
 *   KF8 boundary record, cover/thumbnail offsets, updated title).
 * - Text records 1..N: uncompressed, or PalmDOC LZ77. Trailing
 *   entries declared by the extra-data flags (index entries,
 *   multibyte overlap) are stripped before decoding.
 * - KF8/AZW3: when EXTH 121 names a boundary record, the KF8 part
 *   starts there with its own PalmDOC/MOBI/EXTH header record and
 *   its own text records; the concatenated decompressed text is the
 *   KF8 "rawml" HTML. The KF8 part is preferred over the MOBI6 part
 *   of a hybrid file. Skeleton/fragment INDX reconstruction is NOT
 *   done (see limitations) — the rawml is used as-is, minus the
 *   `aid` attributes and frameset scaffolding.
 * - Images live in records from the first-image index on; the HTML
 *   references them by `recindex="NNNNN"` (MOBI6, 1-based from the
 *   first image record) or `src="kindle:embed:XXXX"` (KF8, base-32
 *   0-9A-V, likewise 1-based). Referenced images are written to
 *   `media/` under [parse]'s outDir and the tags rewritten to
 *   relative paths, like DOCX. The cover is first-image +
 *   EXTH 201 (cover offset), falling back to EXTH 202 (thumbnail).
 * - Chapters split at `<mbp:pagebreak>`; with no pagebreaks, at
 *   `<h1>`/`<h2>` headings. Titles come from the first heading of
 *   each chunk, else the caller's fallback. Long chunks are passed
 *   through [ConvertedBook.chunkSections] like every other format.
 * - Text encoding: MOBI encoding field 65001 = UTF-8, 1252 =
 *   windows-1252; other numeric code pages are honoured when the
 *   platform has the charset, else windows-1252.
 *
 * NOT SUPPORTED (stated, not silently half-done):
 * - DRM: any non-zero encryption field throws [MobiDrmException].
 *   No decryption is attempted, ever.
 * - Huff/CDIC compression (field 17480) throws
 *   [MobiUnsupportedCompressionException]. It is rare outside very
 *   old Mobipocket files; implementing it unverified against a real
 *   Huff book would risk silently garbled text, so it refuses.
 * - KF8 skeleton/fragment INDX reconstruction and the NCX/INDX
 *   table of contents: chapter structure comes from pagebreaks /
 *   headings in the rawml only. For most AZW3s the rawml already
 *   carries the full text in reading order; books whose fragments
 *   must be spliced into skeletons to read correctly may show
 *   pieces out of order.
 * - `filepos` / `kindle:pos:` internal links: link text is kept,
 *   the target is dropped (no byte-offset → chapter mapping).
 * - Embedded fonts, audio/video resources, fixed-layout (KF8
 *   replica) rendering, dictionaries' index entries: ignored.
 * - Author/publisher/etc. are parsed into [Metadata] but
 *   [ParsedBook] has no author field (same as EPUB/DOCX/FB2), so
 *   they do not reach the library row yet.
 *
 * Malformed input fails with [IllegalArgumentException] (the same
 * contract as Fb2Parser) — never an OOM or a hang: every offset and
 * length from the file is bounds-checked against the actual data,
 * and the caps below bound file size, record count, uncompressed
 * text, per-record and total media bytes, and chapter count.
 */
internal object MobiParser {

    /** Whole-file cap; MOBI/AZW3 with images is rarely over 100 MB. */
    private const val MAX_FILE_BYTES = 256L * 1024 * 1024

    /** Uncompressed text cap (header claim AND actual output). */
    private const val MAX_TEXT_BYTES = 96L * 1024 * 1024

    /** One record (an image, a text record) cap. */
    private const val MAX_RECORD_BYTES = 32L * 1024 * 1024

    /** Total bytes of media written to disk for one book. */
    private const val MAX_MEDIA_TOTAL_BYTES = 256L * 1024 * 1024

    private const val MAX_RECORDS = 100_000
    private const val MAX_CHAPTERS = 10_000
    private const val MAX_EXTH_RECORDS = 4_096

    private const val COMPRESSION_NONE = 1
    private const val COMPRESSION_PALMDOC = 2
    private const val COMPRESSION_HUFF_CDIC = 17480 // 'DH'

    /**
     * What import needs without a full parse, plus the EXTH fields
     * [ParsedBook] cannot carry yet. [chapterCount] is always null:
     * MOBI carries no trustworthy chapter count short of decoding
     * the text (the NCX index is not read), so the reader corrects
     * the row at first open, like a lazy PDF row.
     */
    internal data class Metadata(
        val title: String?,
        val author: String?,
        val publisher: String?,
        val description: String?,
        val isbn: String?,
        val asin: String?,
        val language: String?,
        /** True when an EXTH 121 KF8 boundary record is present. */
        val isKf8: Boolean,
        /** PalmDOC compression field of the part that would be read. */
        val compression: Int,
        val chapterCount: Int? = null
    )

    // ------------------------------------------------------------------
    // Public entry points
    // ------------------------------------------------------------------

    /**
     * Full parse: [bytes] is the whole .mobi/.azw/.azw3 file.
     * Chapters and `media/` images are written under [outDir];
     * [fileName] is only the title fallback.
     */
    fun parse(
        bytes: ByteArray,
        fileName: String,
        outDir: File,
        chapterFallback: (Int) -> String,
        checkCancelled: (() -> Unit)? = null
    ): ParsedBook {
        if (bytes.size > MAX_FILE_BYTES) {
            throw IllegalArgumentException("MOBI file exceeds size limit: $fileName")
        }
        val db = PalmDb(bytes, fileName)
        val part = db.readPart()
        val header = part.header
        checkEncryption(header, fileName)
        checkCompression(header, fileName)

        val rawHtml = db.readText(part, checkCancelled)
        outDir.mkdirs()
        val media = MediaWriter(db, header, outDir)
        val sections = buildSections(rawHtml, media, chapterFallback)
        if (sections.isEmpty()) {
            throw IllegalArgumentException("MOBI has no readable text: $fileName")
        }
        val cover = media.coverFile()
        val title = header.title
            ?: db.palmName?.takeIf { it.isNotBlank() }
            ?: File(fileName).nameWithoutExtension.takeIf { it.isNotBlank() }
            ?: fileName
        return ConvertedBook.write(
            outDir, title,
            ConvertedBook.chunkSections(sections).take(MAX_CHAPTERS),
            cover
        )
    }

    /** [parse] from a file, reading it whole (bounded by the cap). */
    fun parseFile(
        source: File,
        outDir: File,
        chapterFallback: (Int) -> String,
        titleFallback: String? = null,
        checkCancelled: (() -> Unit)? = null
    ): ParsedBook {
        if (source.length() > MAX_FILE_BYTES) {
            throw IllegalArgumentException("MOBI file exceeds size limit: ${source.name}")
        }
        val bytes = source.readBytes()
        return parse(
            bytes,
            titleFallback?.takeIf { it.isNotBlank() } ?: source.name,
            outDir, chapterFallback, checkCancelled
        )
    }

    /**
     * Cheap metadata from the whole file in memory: record table +
     * header record(s) only, no text decoding. DRM still throws
     * [MobiDrmException] here so import can refuse honestly instead
     * of shelving a book that will never open.
     */
    fun scanMetadata(bytes: ByteArray): Metadata {
        if (bytes.size > MAX_FILE_BYTES) {
            throw IllegalArgumentException("MOBI file exceeds size limit")
        }
        val db = PalmDb(bytes, "book.mobi")
        val part = db.readPart()
        checkEncryption(part.header, "book.mobi")
        return part.header.toMetadata(db.palmName)
    }

    /**
     * Cheap metadata straight from disk: reads the PalmDB header,
     * the record table, the header record (and the KF8 header
     * record for a hybrid) — never the whole file.
     */
    fun scanMetadata(source: File): Metadata {
        val (db, part) = readPartFromDisk(source)
        checkEncryption(part.header, source.name)
        return part.header.toMetadata(db.palmName)
    }

    /** Cover image extracted to [scratchDir], or null when none. */
    fun extractCover(bytes: ByteArray, scratchDir: File): File? {
        if (bytes.size > MAX_FILE_BYTES) return null
        val db = runCatching { PalmDb(bytes, "book.mobi") }.getOrNull() ?: return null
        val part = runCatching { db.readPart() }.getOrNull() ?: return null
        if (part.header.encryption != 0) return null
        return writeCover(part.header) { index -> db.recordOrNull(index) }
            ?.let { (name, data) ->
                scratchDir.mkdirs()
                File(scratchDir, name).apply { writeBytes(data) }
            }
    }

    /** [extractCover] reading only the needed records from disk. */
    fun extractCover(source: File, scratchDir: File): File? {
        val (_, part) = runCatching { readPartFromDisk(source) }.getOrNull()
            ?: return null
        if (part.header.encryption != 0) return null
        return writeCover(part.header) { index -> readRecordFromDisk(source, index) }
            ?.let { (name, data) ->
                scratchDir.mkdirs()
                File(scratchDir, name).apply { writeBytes(data) }
            }
    }

    /** True when [bytes] carry the PalmDB BOOK/MOBI signature. */
    fun looksLikeMobi(bytes: ByteArray): Boolean =
        bytes.size >= 68 &&
            bytes.copyOfRange(60, 64).toString(Charsets.US_ASCII) == "BOOK" &&
            bytes.copyOfRange(64, 68).toString(Charsets.US_ASCII) == "MOBI"

    // ------------------------------------------------------------------
    // Header model
    // ------------------------------------------------------------------

    /** One readable part: MOBI6 at record 0, or KF8 at its boundary. */
    private class Part(val headerRecord: Int, val header: Header)

    private class Header(
        val compression: Int,
        val textLength: Long,
        val textRecordCount: Int,
        val encryption: Int,
        val encoding: Charset,
        val mobiVersion: Int,
        val firstImageIndex: Int,
        val extraDataFlags: Int,
        val title: String?,
        val author: String?,
        val publisher: String?,
        val description: String?,
        val isbn: String?,
        val asin: String?,
        val language: String?,
        val kf8Boundary: Int,
        val coverOffset: Int?,
        val thumbnailOffset: Int?
    ) {
        fun toMetadata(palmName: String?): Metadata = Metadata(
            title = title ?: palmName?.takeIf { it.isNotBlank() },
            author = author,
            publisher = publisher,
            description = description,
            isbn = isbn,
            asin = asin,
            language = language,
            isKf8 = kf8Boundary > 0,
            compression = compression
        )
    }

    private fun checkEncryption(header: Header, fileName: String) {
        if (header.encryption != 0) {
            val kind = when (header.encryption) {
                1 -> "Mobipocket"
                2 -> "Kindle"
                else -> "unknown (type ${header.encryption})"
            }
            throw MobiDrmException(
                "MOBI book is DRM-encrypted ($kind DRM) and cannot be opened: $fileName"
            )
        }
    }

    private fun checkCompression(header: Header, fileName: String) {
        when (header.compression) {
            COMPRESSION_NONE, COMPRESSION_PALMDOC -> Unit
            COMPRESSION_HUFF_CDIC -> throw MobiUnsupportedCompressionException(
                "MOBI book uses Huff/CDIC compression, which Novelfa " +
                    "does not decode yet: $fileName"
            )
            else -> throw MobiUnsupportedCompressionException(
                "MOBI book uses unknown compression " +
                    "${header.compression}: $fileName"
            )
        }
    }

    /**
     * Parses a header record (PalmDOC + MOBI + EXTH). Every field
     * read is bounds-checked; a short record yields defaults for the
     * tail fields instead of crashing (old MOBI headers are shorter
     * than KF8 ones — header length says how much is really there).
     */
    private fun parseHeader(record: ByteArray, fileName: String): Header {
        if (record.size < 16) {
            throw IllegalArgumentException("Not a valid MOBI (short header record): $fileName")
        }
        val r = Reader(record)
        val compression = r.u16(0)
        val textLength = r.u32(4)
        val textRecordCount = r.u16(8)
        val encryption = r.u16(12)

        var encoding: Charset = charsetForCodepage(1252)
        var mobiVersion = 0
        var firstImageIndex = -1
        var extraDataFlags = 0
        var fullName: String? = null
        var language: String? = null
        var exth = emptyMap<Int, List<ByteArray>>()

        if (record.size >= 20 && r.ascii(16, 4) == "MOBI") {
            val headerLength = r.u32(20).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
            // MOBI-relative field reader: absent past the header end.
            fun field(rel: Int): Long =
                if (rel + 4 <= headerLength) r.u32(16 + rel) else 0L
            mobiVersion = field(20).toInt()
            encoding = charsetForCodepage(field(12).toInt())
            val fullNameOffset = field(68)
            val fullNameLength = field(72)
            if (fullNameOffset > 0 && fullNameLength in 1..8192 &&
                fullNameOffset + fullNameLength <= record.size
            ) {
                fullName = String(
                    record,
                    fullNameOffset.toInt(),
                    fullNameLength.toInt(),
                    encoding
                ).trim('\u0000', ' ', '\t', '\r', '\n')
                    .takeIf { it.isNotBlank() }
            }
            language = languageForLocale(field(76).toInt())
            firstImageIndex = field(92).toInt().takeIf { it > 0 } ?: -1
            val exthFlags = field(112)
            extraDataFlags = field(216).toInt()
            val exthStart = 16L + headerLength
            if (exthFlags and 0x40L != 0L && exthStart + 12 <= record.size) {
                exth = parseExth(record, exthStart.toInt())
            }
        }

        fun exthText(type: Int): String? =
            exth[type]?.mapNotNull { data ->
                String(data, encoding).trim('\u0000', ' ', '\t', '\r', '\n')
                    .takeIf { it.isNotBlank() }
            }?.takeIf { it.isNotEmpty() }?.joinToString(", ")

        fun exthInt(type: Int): Int? =
            exth[type]?.firstOrNull()?.takeIf { it.size >= 4 }?.let {
                Reader(it).u32(0).takeIf { v -> v <= Int.MAX_VALUE }?.toInt()
            }

        return Header(
            compression = compression,
            textLength = textLength,
            textRecordCount = textRecordCount,
            encryption = encryption,
            encoding = encoding,
            mobiVersion = mobiVersion,
            firstImageIndex = firstImageIndex,
            extraDataFlags = extraDataFlags,
            // EXTH 503 is the "updated title" and wins over the
            // MOBI full name when present.
            title = exthText(503) ?: fullName,
            author = exthText(100),
            publisher = exthText(101),
            description = exthText(103),
            isbn = exthText(104),
            asin = exthText(113),
            language = language,
            kf8Boundary = exthInt(121) ?: -1,
            coverOffset = exthInt(201),
            thumbnailOffset = exthInt(202)
        )
    }

    /** EXTH block: "EXTH", total length, record count, then TLVs. */
    private fun parseExth(record: ByteArray, start: Int): Map<Int, List<ByteArray>> {
        val r = Reader(record)
        if (r.ascii(start, 4) != "EXTH") return emptyMap()
        val totalLength = r.u32(start + 4)
        val count = r.u32(start + 8)
        if (count > MAX_EXTH_RECORDS) return emptyMap()
        val end = minOf(record.size.toLong(), start + totalLength).toInt()
        val out = mutableMapOf<Int, MutableList<ByteArray>>()
        var pos = start + 12
        var seen = 0L
        while (seen < count && pos + 8 <= end) {
            val type = r.u32(pos)
            val length = r.u32(pos + 4)
            if (length < 8 || pos + length > end) break
            val dataStart = pos + 8
            val dataEnd = (pos + length).toInt()
            if (type <= Int.MAX_VALUE) {
                out.getOrPut(type.toInt()) { mutableListOf() }
                    .add(record.copyOfRange(dataStart, dataEnd))
            }
            // Records are padded to a 4-byte boundary.
            pos += ((length + 3) and 3L.inv()).toInt()
            seen++
        }
        return out
    }

    private fun charsetForCodepage(codepage: Int): Charset = when (codepage) {
        65001 -> Charsets.UTF_8
        1252, 0 -> runCatching { Charset.forName("windows-1252") }
            .getOrDefault(Charsets.ISO_8859_1)
        else -> runCatching { Charset.forName("windows-$codepage") }
            .getOrElse {
                runCatching { Charset.forName("windows-1252") }
                    .getOrDefault(Charsets.ISO_8859_1)
            }
    }

    /** MOBI locale: low 10 bits are the Windows language id. */
    private fun languageForLocale(locale: Int): String? =
        when (locale and 0x3FF) {
            0x01 -> "ar"; 0x04 -> "zh"; 0x07 -> "de"; 0x09 -> "en"
            0x0A -> "es"; 0x0C -> "fr"; 0x10 -> "it"; 0x11 -> "ja"
            0x12 -> "ko"; 0x16 -> "pt"; 0x19 -> "ru"; 0x1F -> "tr"
            0x29 -> "fa"; 0x2D -> "eu"; 0x36 -> "af"; 0x3B -> "uz"
            else -> null
        }

    /** Bounds-checked big-endian reads; out-of-range reads as 0. */
    private class Reader(private val data: ByteArray) {
        fun u16(at: Int): Int =
            if (at < 0 || at + 2 > data.size) 0
            else ((data[at].toInt() and 0xFF) shl 8) or
                (data[at + 1].toInt() and 0xFF)

        fun u32(at: Int): Long =
            if (at < 0 || at + 4 > data.size) 0L
            else ((data[at].toLong() and 0xFF) shl 24) or
                ((data[at + 1].toLong() and 0xFF) shl 16) or
                ((data[at + 2].toLong() and 0xFF) shl 8) or
                (data[at + 3].toLong() and 0xFF)

        fun ascii(at: Int, length: Int): String =
            if (at < 0 || at + length > data.size) ""
            else String(data, at, length, Charsets.US_ASCII)
    }

    // ------------------------------------------------------------------
    // PalmDB container
    // ------------------------------------------------------------------

    /**
     * The PalmDB record table over the whole file in memory.
     * Offsets are validated once here: strictly increasing, inside
     * the file, past the table itself — after that, record slices
     * are safe by construction.
     */
    private class PalmDb(private val bytes: ByteArray, fileName: String) {
        val palmName: String?
        private val offsets: IntArray

        val recordCount: Int get() = offsets.size

        init {
            if (bytes.size < 78) {
                throw IllegalArgumentException("Not a valid MOBI (too small): $fileName")
            }
            val r = Reader(bytes)
            val type = r.ascii(60, 4)
            val creator = r.ascii(64, 4)
            if (type != "BOOK" || creator != "MOBI") {
                throw IllegalArgumentException(
                    "Not a valid MOBI (PalmDB type/creator $type/$creator): $fileName"
                )
            }
            palmName = String(bytes, 0, 32, Charsets.ISO_8859_1)
                .substringBefore('\u0000').trim().takeIf { it.isNotBlank() }
            val count = r.u16(76)
            if (count == 0 || count > MAX_RECORDS) {
                throw IllegalArgumentException(
                    "Not a valid MOBI (record count $count): $fileName"
                )
            }
            val tableEnd = 78L + count * 8L
            if (tableEnd > bytes.size) {
                throw IllegalArgumentException(
                    "Not a valid MOBI (record table past EOF): $fileName"
                )
            }
            offsets = IntArray(count)
            var previous = -1L
            for (i in 0 until count) {
                val offset = r.u32(78 + i * 8)
                if (offset < tableEnd || offset > bytes.size || offset <= previous) {
                    throw IllegalArgumentException(
                        "Not a valid MOBI (record $i offset $offset): $fileName"
                    )
                }
                offsets[i] = offset.toInt()
                previous = offset
            }
        }

        fun record(index: Int): ByteArray {
            val start = offsets[index]
            val end = if (index + 1 < offsets.size) offsets[index + 1] else bytes.size
            if (end - start > MAX_RECORD_BYTES) {
                throw IllegalArgumentException("MOBI record $index exceeds size limit")
            }
            return bytes.copyOfRange(start, end)
        }

        fun recordOrNull(index: Int): ByteArray? =
            if (index in offsets.indices) {
                runCatching { record(index) }.getOrNull()
            } else {
                null
            }

        /**
         * The part to read: KF8 when EXTH 121 points at a usable
         * boundary header record, else the MOBI6 part at record 0.
         * A boundary record whose data is just the "BOUNDARY"
         * marker means the KF8 header is the next record.
         */
        fun readPart(): Part {
            val mobi6 = Part(0, parseHeader(record(0), "book.mobi"))
            val boundary = mobi6.header.kf8Boundary
            if (boundary <= 0 || boundary >= recordCount) return mobi6
            var kf8Record = boundary
            val first = recordOrNull(kf8Record) ?: return mobi6
            if (first.size >= 8 &&
                String(first, 0, 8, Charsets.US_ASCII) == "BOUNDARY"
            ) {
                kf8Record += 1
                if (kf8Record >= recordCount) return mobi6
            }
            val kf8Header = runCatching {
                parseHeader(record(kf8Record), "book.mobi")
            }.getOrNull() ?: return mobi6
            // A real KF8 header names text records after itself and
            // carries a MOBI version; otherwise the boundary value
            // was junk and the MOBI6 part is the honest read.
            if (kf8Header.textRecordCount <= 0 ||
                kf8Record + kf8Header.textRecordCount >= recordCount + 1
            ) {
                return mobi6
            }
            // KF8 header inherits title/author/cover from MOBI6 EXTH
            // when its own EXTH lacks them (hybrid files split the
            // metadata between the two headers).
            val merged = Header(
                compression = kf8Header.compression,
                textLength = kf8Header.textLength,
                textRecordCount = kf8Header.textRecordCount,
                encryption = maxOf(kf8Header.encryption, mobi6.header.encryption),
                encoding = kf8Header.encoding,
                mobiVersion = kf8Header.mobiVersion,
                firstImageIndex = if (kf8Header.firstImageIndex > 0) {
                    kf8Header.firstImageIndex
                } else {
                    mobi6.header.firstImageIndex
                },
                extraDataFlags = kf8Header.extraDataFlags,
                title = kf8Header.title ?: mobi6.header.title,
                author = kf8Header.author ?: mobi6.header.author,
                publisher = kf8Header.publisher ?: mobi6.header.publisher,
                description = kf8Header.description ?: mobi6.header.description,
                isbn = kf8Header.isbn ?: mobi6.header.isbn,
                asin = kf8Header.asin ?: mobi6.header.asin,
                language = kf8Header.language ?: mobi6.header.language,
                kf8Boundary = boundary,
                coverOffset = kf8Header.coverOffset ?: mobi6.header.coverOffset,
                thumbnailOffset = kf8Header.thumbnailOffset
                    ?: mobi6.header.thumbnailOffset
            )
            return Part(kf8Record, merged)
        }

        /**
         * Decompressed, decoded book text (MOBI6 HTML or KF8 rawml).
         * Output is capped by both the header's claimed text length
         * and [MAX_TEXT_BYTES]; a claim past the cap is refused
         * before any decoding happens.
         */
        fun readText(part: Part, checkCancelled: (() -> Unit)?): String {
            val header = part.header
            if (header.textLength > MAX_TEXT_BYTES) {
                throw IllegalArgumentException("MOBI text exceeds size limit")
            }
            if (header.textRecordCount <= 0) {
                throw IllegalArgumentException("MOBI has no text records")
            }
            val firstText = part.headerRecord + 1
            val lastText = firstText + header.textRecordCount - 1
            if (lastText >= recordCount) {
                throw IllegalArgumentException(
                    "Not a valid MOBI (text records past EOF)"
                )
            }
            val out = ByteArrayOutputStream(
                minOf(header.textLength, 1L shl 20).toInt().coerceAtLeast(1024)
            )
            for (index in firstText..lastText) {
                checkCancelled?.invoke()
                if (out.size() >= MAX_TEXT_BYTES) break
                var data = record(index)
                val trailing = trailingEntrySize(data, header.extraDataFlags)
                if (trailing > 0) {
                    data = data.copyOfRange(0, maxOf(0, data.size - trailing))
                }
                val room = (MAX_TEXT_BYTES - out.size()).toInt()
                val decoded = when (header.compression) {
                    COMPRESSION_NONE -> data
                    // A real text record decompresses to the header's
                    // record size (4096); 1 MB is generous headroom
                    // and stops a crafted record expanding without
                    // bound.
                    COMPRESSION_PALMDOC -> palmdocDecompress(
                        data, minOf(room, 1024 * 1024)
                    )
                    else -> data // checkCompression already refused
                }
                out.write(decoded, 0, minOf(decoded.size, room))
            }
            var bytes = out.toByteArray()
            // Trust the header length when it is sane: padding past
            // it is not book text.
            if (header.textLength in 1 until bytes.size.toLong()) {
                bytes = bytes.copyOf(header.textLength.toInt())
            }
            return String(bytes, header.encoding)
        }
    }

    /**
     * Bytes of trailing entries at the end of a text record, per
     * the MOBI extra-data flags: bits above bit 0 each declare one
     * entry whose size is a variable-width integer stored at its
     * end (7 bits per byte, high bit marks the first byte when
     * reading backwards); bit 0 declares a multibyte-overlap entry
     * sized by the low 2 bits of the byte before it, plus one.
     * A corrupt size clamps to the whole record (empty text from
     * that record) instead of reading out of bounds.
     */
    private fun trailingEntrySize(data: ByteArray, extraDataFlags: Int): Int {
        if (extraDataFlags == 0 || data.isEmpty()) return 0
        var entries = Integer.bitCount(extraDataFlags ushr 1)
        var size = 0
        while (entries > 0) {
            val end = data.size - size
            if (end <= 0) return data.size
            var value = 0
            var shift = 0
            var pos = end - 1
            while (pos >= 0 && shift < 28) {
                val b = data[pos].toInt() and 0xFF
                value = value or ((b and 0x7F) shl shift)
                shift += 7
                pos--
                if (b and 0x80 != 0) break
            }
            if (value <= 0 || value > end) return data.size
            size += value
            entries--
        }
        if (extraDataFlags and 1 != 0) {
            val at = data.size - size - 1
            if (at < 0) return data.size
            size += (data[at].toInt() and 0x3) + 1
        }
        return minOf(size, data.size)
    }

    /**
     * PalmDOC LZ77, one record. Byte classes:
     * 0x00 literal NUL; 0x01-0x08 copy that many following bytes;
     * 0x09-0x7F literal; 0x80-0xBF two-byte length/distance pair
     * (11-bit distance back into this record's output, length
     * 3-10); 0xC0-0xFF a space plus the byte XOR 0x80.
     * A back-reference reaching before the record start is corrupt:
     * that pair is skipped and decoding continues, so one bad pair
     * cannot kill the book. Output stops at [maxOutput].
     */
    private fun palmdocDecompress(data: ByteArray, maxOutput: Int): ByteArray {
        var buffer = ByteArray(minOf(maxOutput, 8192).coerceAtLeast(64))
        var size = 0
        fun push(byte: Int) {
            if (size >= maxOutput) return
            if (size == buffer.size) {
                buffer = buffer.copyOf(minOf(maxOutput, buffer.size * 2))
            }
            buffer[size++] = byte.toByte()
        }
        var i = 0
        while (i < data.size && size < maxOutput) {
            val b = data[i].toInt() and 0xFF
            i++
            when {
                b == 0 -> push(0)
                b in 1..8 -> {
                    val n = minOf(b, data.size - i)
                    for (k in 0 until n) push(data[i + k].toInt() and 0xFF)
                    i += b
                }
                b < 0x80 -> push(b)
                b < 0xC0 -> {
                    if (i >= data.size) break
                    val next = data[i].toInt() and 0xFF
                    i++
                    val distance = (((b shl 8) or next) shr 3) and 0x7FF
                    val length = (next and 0x7) + 3
                    if (distance == 0 || distance > size) continue
                    var from = size - distance
                    // Byte-at-a-time: overlapping copies repeat the
                    // pattern, as LZ77 requires.
                    repeat(length) {
                        if (size < maxOutput) push(buffer[from].toInt() and 0xFF)
                        from++
                    }
                }
                else -> {
                    push(' '.code)
                    push(b xor 0x80)
                }
            }
        }
        return buffer.copyOf(size)
    }

    // ------------------------------------------------------------------
    // Disk-side header reads (metadata / cover without the whole file)
    // ------------------------------------------------------------------

    /** Record offsets + name from disk; header records read on demand. */
    private class DiskDb(val palmName: String?, val offsets: IntArray, val fileSize: Long)

    private fun readDiskDb(source: File): DiskDb {
        if (source.length() > MAX_FILE_BYTES) {
            throw IllegalArgumentException("MOBI file exceeds size limit: ${source.name}")
        }
        RandomAccessFile(source, "r").use { raf ->
            if (raf.length() < 78) {
                throw IllegalArgumentException("Not a valid MOBI (too small): ${source.name}")
            }
            val head = ByteArray(78)
            raf.readFully(head)
            val r = Reader(head)
            if (r.ascii(60, 4) != "BOOK" || r.ascii(64, 4) != "MOBI") {
                throw IllegalArgumentException("Not a valid MOBI: ${source.name}")
            }
            val palmName = String(head, 0, 32, Charsets.ISO_8859_1)
                .substringBefore('\u0000').trim().takeIf { it.isNotBlank() }
            val count = r.u16(76)
            if (count == 0 || count > MAX_RECORDS || 78L + count * 8L > raf.length()) {
                throw IllegalArgumentException("Not a valid MOBI (record table): ${source.name}")
            }
            val table = ByteArray(count * 8)
            raf.readFully(table)
            val tr = Reader(table)
            val offsets = IntArray(count)
            var previous = -1L
            for (i in 0 until count) {
                val offset = tr.u32(i * 8)
                if (offset < 78L + count * 8L || offset > raf.length() ||
                    offset <= previous
                ) {
                    throw IllegalArgumentException(
                        "Not a valid MOBI (record $i offset): ${source.name}"
                    )
                }
                offsets[i] = offset.toInt()
                previous = offset
            }
            return DiskDb(palmName, offsets, raf.length())
        }
    }

    private fun readRecordFromDisk(source: File, index: Int): ByteArray? {
        val db = runCatching { readDiskDb(source) }.getOrNull() ?: return null
        if (index !in db.offsets.indices) return null
        val start = db.offsets[index].toLong()
        val end = if (index + 1 < db.offsets.size) {
            db.offsets[index + 1].toLong()
        } else {
            db.fileSize
        }
        if (end - start > MAX_RECORD_BYTES || end <= start) return null
        return runCatching {
            RandomAccessFile(source, "r").use { raf ->
                raf.seek(start)
                ByteArray((end - start).toInt()).also { raf.readFully(it) }
            }
        }.getOrNull()
    }

    /**
     * The [Part] a full parse would read, resolved from disk. The
     * KF8 merge rules mirror [PalmDb.readPart]; the returned
     * [DiskDb] is only for the PalmDB name.
     */
    private fun readPartFromDisk(source: File): Pair<DiskDb, Part> {
        val db = readDiskDb(source)
        val header0 = readRecordFromDisk(source, 0)
            ?: throw IllegalArgumentException("Not a valid MOBI: ${source.name}")
        val mobi6 = Part(0, parseHeader(header0, source.name))
        val boundary = mobi6.header.kf8Boundary
        if (boundary <= 0 || boundary >= db.offsets.size) return db to mobi6
        var kf8Record = boundary
        val first = readRecordFromDisk(source, kf8Record) ?: return db to mobi6
        if (first.size >= 8 &&
            String(first, 0, 8, Charsets.US_ASCII) == "BOUNDARY"
        ) {
            kf8Record += 1
            if (kf8Record >= db.offsets.size) return db to mobi6
        }
        val kf8Bytes = readRecordFromDisk(source, kf8Record) ?: return db to mobi6
        val kf8Header = runCatching { parseHeader(kf8Bytes, source.name) }
            .getOrNull() ?: return db to mobi6
        if (kf8Header.textRecordCount <= 0 ||
            kf8Record + kf8Header.textRecordCount >= db.offsets.size + 1
        ) {
            return db to mobi6
        }
        val merged = Header(
            compression = kf8Header.compression,
            textLength = kf8Header.textLength,
            textRecordCount = kf8Header.textRecordCount,
            encryption = maxOf(kf8Header.encryption, mobi6.header.encryption),
            encoding = kf8Header.encoding,
            mobiVersion = kf8Header.mobiVersion,
            firstImageIndex = if (kf8Header.firstImageIndex > 0) {
                kf8Header.firstImageIndex
            } else {
                mobi6.header.firstImageIndex
            },
            extraDataFlags = kf8Header.extraDataFlags,
            title = kf8Header.title ?: mobi6.header.title,
            author = kf8Header.author ?: mobi6.header.author,
            publisher = kf8Header.publisher ?: mobi6.header.publisher,
            description = kf8Header.description ?: mobi6.header.description,
            isbn = kf8Header.isbn ?: mobi6.header.isbn,
            asin = kf8Header.asin ?: mobi6.header.asin,
            language = kf8Header.language ?: mobi6.header.language,
            kf8Boundary = boundary,
            coverOffset = kf8Header.coverOffset ?: mobi6.header.coverOffset,
            thumbnailOffset = kf8Header.thumbnailOffset
                ?: mobi6.header.thumbnailOffset
        )
        return db to Part(kf8Record, merged)
    }

    // ------------------------------------------------------------------
    // Images / cover
    // ------------------------------------------------------------------

    /** Image extension by magic bytes; null = not a known image. */
    private fun imageExtension(data: ByteArray): String? {
        fun startsWith(vararg bytes: Int): Boolean =
            data.size >= bytes.size &&
                bytes.indices.all { (data[it].toInt() and 0xFF) == bytes[it] }
        return when {
            startsWith(0xFF, 0xD8, 0xFF) -> "jpg"
            startsWith(0x89, 0x50, 0x4E, 0x47) -> "png"
            startsWith(0x47, 0x49, 0x46, 0x38) -> "gif" // GIF8
            startsWith(0x42, 0x4D) -> "bmp" // BM
            data.size >= 12 &&
                String(data, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                String(data, 8, 4, Charsets.US_ASCII) == "WEBP" -> "webp"
            else -> {
                val head = String(
                    data, 0, minOf(data.size, 512), Charsets.UTF_8
                ).trimStart('\uFEFF', ' ', '\t', '\r', '\n')
                if (head.startsWith("<svg") || head.startsWith("<?xml")) {
                    "svg"
                } else {
                    null
                }
            }
        }
    }

    /**
     * Cover bytes + file name for [header], reading records through
     * [recordAt]. EXTH 201 (cover offset) first, 202 (thumbnail)
     * second; both are offsets from the first image record.
     */
    private fun writeCover(
        header: Header,
        recordAt: (Int) -> ByteArray?
    ): Pair<String, ByteArray>? {
        if (header.firstImageIndex <= 0) return null
        for (offset in listOfNotNull(header.coverOffset, header.thumbnailOffset)) {
            if (offset < 0) continue
            val data = recordAt(header.firstImageIndex + offset) ?: continue
            if (data.isEmpty() || data.size > MAX_RECORD_BYTES) continue
            val ext = imageExtension(data) ?: continue
            return "cover.$ext" to data
        }
        return null
    }

    /**
     * Writes referenced image records into `media/` once each and
     * hands back the relative path the chapter HTML should use.
     * Unknown/non-image records and anything past the media caps
     * yield null (the tag is dropped, its alt text kept).
     */
    private class MediaWriter(
        private val db: PalmDb,
        private val header: Header,
        private val outDir: File
    ) {
        private val written = mutableMapOf<Int, String?>()
        private var totalBytes = 0L

        /** 1-based image number (recindex / kindle:embed) → path. */
        fun pathFor(imageNumber: Int): String? {
            if (header.firstImageIndex <= 0 || imageNumber < 1) return null
            val recordIndex = header.firstImageIndex + imageNumber - 1
            if (recordIndex >= db.recordCount) return null
            return written.getOrPut(recordIndex) { writeRecord(recordIndex) }
        }

        private fun writeRecord(recordIndex: Int): String? {
            val data = db.recordOrNull(recordIndex) ?: return null
            if (data.isEmpty() || totalBytes + data.size > MAX_MEDIA_TOTAL_BYTES) {
                return null
            }
            val ext = imageExtension(data) ?: return null
            val mediaDir = File(outDir, "media").apply { mkdirs() }
            val name = "img%05d.%s".format(java.util.Locale.US, recordIndex, ext)
            return runCatching {
                File(mediaDir, name).writeBytes(data)
                totalBytes += data.size
                "media/$name"
            }.getOrNull()
        }

        fun coverFile(): File? {
            val (name, data) = writeCover(header) { db.recordOrNull(it) }
                ?: return null
            // The cover usually is also a referenced image; keep a
            // stable cover.* copy at the top like other parsers so
            // ConvertedBook's meta sidecar can point at it.
            val mediaDir = File(outDir, "media").apply { mkdirs() }
            val file = File(mediaDir, name)
            return runCatching {
                if (!file.isFile || file.length() != data.size.toLong()) {
                    file.writeBytes(data)
                }
                file
            }.getOrNull()
        }
    }

    // ------------------------------------------------------------------
    // HTML → sections
    // ------------------------------------------------------------------

    private val pagebreakPattern = Regex(
        "<mbp:pagebreak[^>]*>", RegexOption.IGNORE_CASE
    )
    private val headingSplitPattern = Regex(
        "(?=<h[12][\\s>])", RegexOption.IGNORE_CASE
    )
    private val headingTextPattern = Regex(
        "<h[1-3][^>]*>([\\s\\S]*?)</h[1-3]\\s*>", RegexOption.IGNORE_CASE
    )
    private val titleTagPattern = Regex(
        "<title[^>]*>([\\s\\S]*?)</title\\s*>", RegexOption.IGNORE_CASE
    )
    private val tagPattern = Regex("<[^>]*>")

    /**
     * Splits the book HTML into reader sections. Pagebreaks are
     * the MOBI chapter boundary; heading split is the fallback for
     * books without them. Chunks with no visible text and no image
     * (front-matter scaffolding, empty frames) are dropped.
     */
    private fun buildSections(
        rawHtml: String,
        media: MediaWriter,
        chapterFallback: (Int) -> String
    ): List<ConvertedBook.Section> {
        val body = extractBody(rawHtml)
        val chunks = if (pagebreakPattern.containsMatchIn(body)) {
            pagebreakPattern.split(body)
        } else {
            headingSplitPattern.split(body)
        }
        val sections = mutableListOf<ConvertedBook.Section>()
        for (chunk in chunks) {
            if (sections.size >= MAX_CHAPTERS) break
            val cleaned = cleanHtml(chunk, media)
            val visibleText = plainText(cleaned)
            val hasImage = cleaned.contains("<img", ignoreCase = true)
            if (visibleText.isBlank() && !hasImage) continue
            val title = headingTextPattern.find(cleaned)?.groupValues?.get(1)
                ?.let { plainText(it) }?.takeIf { it.isNotBlank() }
                ?: titleTagPattern.find(cleaned)?.groupValues?.get(1)
                    ?.let { plainText(it) }?.takeIf { it.isNotBlank() }
                ?: chapterFallback(sections.size + 1)
            sections += ConvertedBook.Section(
                title.take(200),
                ensureParagraphs(cleaned)
            )
        }
        return sections
    }

    /** KF8 rawml / MOBI6 HTML → the `<body>` content when present. */
    private fun extractBody(html: String): String {
        var text = html
            .replace(Regex("<\\?xml[^>]*\\?>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("<!DOCTYPE[^>]*>", RegexOption.IGNORE_CASE), "")
        val bodyStart = Regex("<body[^>]*>", RegexOption.IGNORE_CASE)
            .find(text)
        if (bodyStart != null) {
            text = text.substring(bodyStart.range.last + 1)
            val bodyEnd = text.lastIndexOf("</body>", ignoreCase = true)
            if (bodyEnd >= 0) text = text.substring(0, bodyEnd)
        } else {
            // No body: drop a head block so its <title>/<style> do
            // not become the first chapter's text.
            text = text.replace(
                Regex(
                    "<head[^>]*>[\\s\\S]*?</head\\s*>",
                    RegexOption.IGNORE_CASE
                ), ""
            )
        }
        return text
    }

    private val scriptStylePattern = Regex(
        "<(script|style|iframe|object|form)[^>]*>[\\s\\S]*?</\\1\\s*>",
        RegexOption.IGNORE_CASE
    )
    private val guidePattern = Regex(
        "<guide[^>]*>[\\s\\S]*?</guide\\s*>", RegexOption.IGNORE_CASE
    )
    private val imgTagPattern = Regex(
        "<(img|image)\\b[^>]*>", RegexOption.IGNORE_CASE
    )
    private val recindexPattern = Regex(
        "recindex\\s*=\\s*[\"']?(\\d+)", RegexOption.IGNORE_CASE
    )
    private val embedPattern = Regex(
        "kindle:embed:([0-9A-Za-z]+)", RegexOption.IGNORE_CASE
    )
    private val altPattern = Regex(
        "alt\\s*=\\s*\"([^\"]*)\"|alt\\s*=\\s*'([^']*)'",
        RegexOption.IGNORE_CASE
    )
    private val anchorPattern = Regex(
        "<a\\b([^>]*)>", RegexOption.IGNORE_CASE
    )
    private val hrefPattern = Regex(
        "href\\s*=\\s*\"([^\"]*)\"|href\\s*=\\s*'([^']*)'",
        RegexOption.IGNORE_CASE
    )
    private val eventAttrPattern = Regex(
        "\\son\\w+\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)",
        RegexOption.IGNORE_CASE
    )
    private val aidAttrPattern = Regex(
        "\\said\\s*=\\s*(\"[^\"]*\"|'[^']*')", RegexOption.IGNORE_CASE
    )
    private val mbpTagPattern = Regex(
        "</?mbp:[^>]*>", RegexOption.IGNORE_CASE
    )

    /**
     * Makes one chunk reader-safe: drops script/style/guide
     * scaffolding, rewrites image references to `media/` files,
     * strips internal-link targets and event handlers / KF8 `aid`
     * attributes. Everything else (paragraphs, emphasis, tables,
     * lists, headings) passes through as the book wrote it.
     */
    private fun cleanHtml(chunk: String, media: MediaWriter): String {
        var html = chunk
            .replace(scriptStylePattern, "")
            .replace(guidePattern, "")
            .replace(
                Regex("<(link|meta|base)\\b[^>]*>", RegexOption.IGNORE_CASE), ""
            )
        html = imgTagPattern.replace(html) { match ->
            val tag = match.value
            val imageNumber = recindexPattern.find(tag)?.groupValues?.get(1)
                ?.toIntOrNull()
                ?: embedPattern.find(tag)?.groupValues?.get(1)
                    ?.let { decodeBase32(it) }
            val path = imageNumber?.let { media.pathFor(it) }
            val alt = altPattern.find(tag)?.let {
                it.groupValues[1].ifEmpty { it.groupValues[2] }
            } ?: ""
            if (path != null) {
                "<img src=\"$path\" alt=\"${ConvertedBook.escape(alt)}\"/>"
            } else {
                // Unresolvable image: keep its alt text, drop the tag.
                if (alt.isBlank()) "" else "<p>${ConvertedBook.escape(alt)}</p>"
            }
        }
        html = anchorPattern.replace(html) { match ->
            val attrs = match.groupValues[1]
            val href = hrefPattern.find(attrs)?.let {
                it.groupValues[1].ifEmpty { it.groupValues[2] }
            }
            val keep = href != null && (
                href.startsWith("http://", ignoreCase = true) ||
                    href.startsWith("https://", ignoreCase = true) ||
                    href.startsWith("mailto:", ignoreCase = true)
                )
            if (keep) {
                "<a href=\"${ConvertedBook.escape(href)}\">"
            } else {
                // filepos / kindle:pos / #fragment / javascript: —
                // the text stays, the target goes.
                "<a>"
            }
        }
        html = html
            .replace(eventAttrPattern, "")
            .replace(aidAttrPattern, "")
            .replace(mbpTagPattern, "")
        return html.trim()
    }

    /** KF8 kindle:embed ids are base-32 over 0-9 then A-V. */
    private fun decodeBase32(text: String): Int? {
        if (text.isEmpty() || text.length > 6) return null
        var value = 0
        for (c in text.uppercase()) {
            val digit = when (c) {
                in '0'..'9' -> c - '0'
                in 'A'..'V' -> c - 'A' + 10
                else -> return null
            }
            value = value * 32 + digit
        }
        return value
    }

    /**
     * Plain-text MOBI (no markup at all) becomes escaped
     * paragraphs; HTML chunks pass through untouched. A chunk
     * whose only tags are line breaks is treated as text too.
     */
    private val knownHtmlTagPattern = Regex(
        "</?(p|div|span|h[1-6]|ul|ol|li|table|tr|td|th|blockquote|" +
            "pre|a|b|i|em|strong|u|s|sub|sup|small|big|font|img|" +
            "hr|section|article|header|footer|figure|figcaption)[\\s>/]",
        RegexOption.IGNORE_CASE
    )

    private fun ensureParagraphs(html: String): String {
        val withoutBreaks = html.replace(
            Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n"
        )
        // Only known HTML tags make this markup; a stray "<para>"
        // in a plain-text book is literal text to escape, not a tag.
        if (knownHtmlTagPattern.containsMatchIn(withoutBreaks)) return html
        return withoutBreaks
            .split(Regex("\\n\\s*\\n"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("") { para ->
                "<p>" + ConvertedBook.escape(para)
                    .replace("\n", "<br/>") + "</p>"
            }
    }

    /** Visible text of an HTML fragment, entities decoded. */
    private fun plainText(html: String): String {
        val noTags = tagPattern.replace(html, " ")
        return decodeEntities(noTags)
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun decodeEntities(text: String): String {
        if (!text.contains('&')) return text
        return Regex("&(#x[0-9a-fA-F]+|#\\d+|[A-Za-z]+);").replace(text) { m ->
            val body = m.groupValues[1]
            when {
                body.startsWith("#x", ignoreCase = true) ->
                    body.substring(2).toIntOrNull(16)
                        ?.takeIf { it in 1..0x10FFFF }
                        ?.let { String(Character.toChars(it)) } ?: m.value
                body.startsWith("#") ->
                    body.substring(1).toIntOrNull()
                        ?.takeIf { it in 1..0x10FFFF }
                        ?.let { String(Character.toChars(it)) } ?: m.value
                else -> NAMED_ENTITIES[body.lowercase()] ?: m.value
            }
        }
    }

    private val NAMED_ENTITIES = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"",
        "apos" to "'", "nbsp" to " ", "mdash" to "—", "ndash" to "–",
        "hellip" to "…", "lsquo" to "‘", "rsquo" to "’",
        "ldquo" to "“", "rdquo" to "”", "copy" to "©",
        "reg" to "®", "trade" to "™", "laquo" to "«", "raquo" to "»"
    )
}
