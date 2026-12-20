package com.novelfa.reader.parser

import com.novelfa.reader.parser.engine.MobiEngine
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.random.Random

/**
 * Synthetic MOBI/AZW3 fixtures: every file below is built byte by
 * byte (PalmDB table, PalmDOC header, MOBI header, EXTH, text and
 * image records) so the parser is tested against the format, not
 * against a captured sample. The PalmDOC compressor here is
 * literal-only except where a test hand-crafts back-references.
 */
class MobiParserTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun fallback(n: Int) = "Section $n"

    // --------------------------------------------------------------
    // Fixture builder
    // --------------------------------------------------------------

    private fun u16(v: Int) = byteArrayOf((v shr 8).toByte(), v.toByte())

    private fun u32(v: Long) = byteArrayOf(
        (v shr 24).toByte(), (v shr 16).toByte(),
        (v shr 8).toByte(), v.toByte()
    )

    private fun exthRecord(type: Int, data: ByteArray): ByteArray {
        val raw = u32(type.toLong()) + u32((data.size + 8).toLong()) + data
        val pad = (4 - raw.size % 4) % 4
        return raw + ByteArray(pad)
    }

    private fun exthText(type: Int, text: String, charset: java.nio.charset.Charset) =
        exthRecord(type, text.toByteArray(charset))

    private fun exthInt(type: Int, value: Int) = exthRecord(type, u32(value.toLong()))

    private fun exthBlock(records: List<ByteArray>): ByteArray {
        if (records.isEmpty()) return ByteArray(0)
        val body = records.fold(ByteArray(0)) { acc, r -> acc + r }
        return "EXTH".toByteArray(Charsets.US_ASCII) +
            u32((12 + body.size).toLong()) + u32(records.size.toLong()) + body
    }

    /**
     * A header record: PalmDOC (16) + MOBI header (232, long enough
     * to carry the extra-data flags at MOBI+216) + EXTH + full name.
     */
    private fun headerRecord(
        compression: Int = 2,
        textLength: Int,
        textRecordCount: Int,
        encryption: Int = 0,
        encoding: Int = 65001,
        mobiVersion: Int = 6,
        firstImageIndex: Int = -1,
        extraDataFlags: Int = 0,
        fullName: String? = null,
        locale: Int = 0x409,
        exth: List<ByteArray> = emptyList()
    ): ByteArray {
        val charset = if (encoding == 65001) Charsets.UTF_8
        else java.nio.charset.Charset.forName("windows-1252")
        val exthBytes = exthBlock(exth)
        val nameBytes = fullName?.toByteArray(charset) ?: ByteArray(0)
        val mobiLength = 232
        val nameOffset = 16 + mobiLength + exthBytes.size

        val palmdoc = u16(compression) + u16(0) + u32(textLength.toLong()) +
            u16(textRecordCount) + u16(4096) + u16(encryption) + u16(0)

        val mobi = ByteArray(mobiLength)
        fun put32(rel: Int, v: Long) = u32(v).copyInto(mobi, rel)
        fun put16(rel: Int, v: Int) = u16(v).copyInto(mobi, rel)
        "MOBI".toByteArray(Charsets.US_ASCII).copyInto(mobi, 0)
        put32(4, mobiLength.toLong())
        put32(8, 2) // mobi type: book
        put32(12, encoding.toLong())
        put32(20, mobiVersion.toLong())
        put32(64, 0xFFFFFFFFL) // first non-book index
        put32(68, if (fullName != null) nameOffset.toLong() else 0)
        put32(72, nameBytes.size.toLong())
        put32(76, locale.toLong())
        put32(92, if (firstImageIndex > 0) firstImageIndex.toLong() else 0xFFFFFFFFL)
        put32(112, if (exth.isNotEmpty()) 0x40 else 0) // EXTH flags
        put32(152, 0xFFFFFFFFL) // DRM offset: none
        put16(168, 1) // first content record
        put16(170, textRecordCount) // last content record
        put32(216, extraDataFlags.toLong())
        put32(220, 0xFFFFFFFFL) // INDX record: none
        return palmdoc + mobi + exthBytes + nameBytes
    }

    private fun palmDb(name: String, records: List<ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        val nameBytes = ByteArray(32)
        name.toByteArray(Charsets.ISO_8859_1)
            .copyInto(nameBytes, 0, 0, minOf(31, name.length))
        out.write(nameBytes)
        out.write(u16(0)); out.write(u16(0)) // attributes, version
        repeat(6) { out.write(u32(0)) } // dates / ids / app+sort info
        out.write("BOOK".toByteArray(Charsets.US_ASCII))
        out.write("MOBI".toByteArray(Charsets.US_ASCII))
        out.write(u32(0)); out.write(u32(0)) // seed, next record list
        out.write(u16(records.size))
        var offset = 78 + records.size * 8 + 2
        for (record in records) {
            out.write(u32(offset.toLong()))
            out.write(0) // attributes
            out.write(byteArrayOf(0, 0, 0)) // unique id
            offset += record.size
        }
        out.write(u16(0)) // gap
        for (record in records) out.write(record)
        return out.toByteArray()
    }

    /**
     * Literal-only PalmDOC compression: plain ASCII bytes pass
     * through, everything else goes in 1-8 byte literal runs, and
     * " X" pairs (X in 0x40..0x7F) use the space-pair encoding.
     */
    private fun palmdocCompress(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < data.size) {
            val b = data[i].toInt() and 0xFF
            if (b == ' '.code && i + 1 < data.size) {
                val next = data[i + 1].toInt() and 0xFF
                if (next in 0x40..0x7F) {
                    out.write(next xor 0x80)
                    i += 2
                    continue
                }
            }
            if (b in 0x09..0x7F) {
                out.write(b)
                i++
                continue
            }
            val run = mutableListOf<Byte>()
            while (i < data.size && run.size < 8) {
                val c = data[i].toInt() and 0xFF
                if (c in 0x09..0x7F) break
                run.add(data[i])
                i++
            }
            out.write(run.size)
            run.forEach { out.write(it.toInt()) }
        }
        return out.toByteArray()
    }

    private val jpeg = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
        0, 16, 'J'.code.toByte(), 'F'.code.toByte(),
        'I'.code.toByte(), 'F'.code.toByte(), 0, 1,
        0xFF.toByte(), 0xD9.toByte()
    )

    private val png = byteArrayOf(
        0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(),
        0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4
    )

    /** A one-text-record MOBI6 book around [html]. */
    private fun mobi6Book(
        html: String,
        compression: Int = 2,
        encryption: Int = 0,
        encoding: Int = 65001,
        extraDataFlags: Int = 0,
        trailing: ByteArray = ByteArray(0),
        exth: List<ByteArray> = emptyList(),
        images: List<ByteArray> = emptyList(),
        fullName: String? = "Full Name Title",
        palmName: String = "PalmName"
    ): ByteArray {
        val charset = if (encoding == 65001) Charsets.UTF_8
        else java.nio.charset.Charset.forName("windows-1252")
        val text = html.toByteArray(charset)
        val textRecord = (if (compression == 2) palmdocCompress(text) else text) +
            trailing
        val firstImage = if (images.isEmpty()) -1 else 2
        val header = headerRecord(
            compression = compression,
            textLength = text.size,
            textRecordCount = 1,
            encryption = encryption,
            encoding = encoding,
            firstImageIndex = firstImage,
            extraDataFlags = extraDataFlags,
            fullName = fullName,
            exth = exth
        )
        return palmDb(palmName, listOf(header, textRecord) + images)
    }

    // --------------------------------------------------------------
    // MOBI6
    // --------------------------------------------------------------

    @Test
    fun mobi6_palmdoc_exth_cover_recindex_pagebreaks() {
        val html = "<html><head><title>Ignored Head</title></head><body>" +
            "<h1>Chapter One</h1><p>Hello <b>world</b>, this is MOBI.</p>" +
            "<p><img recindex=\"00001\" alt=\"cover art\"/></p>" +
            "<mbp:pagebreak/>" +
            "<h1>Chapter Two</h1><p>Second part &amp; more.</p>" +
            "</body></html>"
        val bytes = mobi6Book(
            html,
            exth = listOf(
                exthText(100, "Jane Author", Charsets.UTF_8),
                exthText(101, "Some Publisher", Charsets.UTF_8),
                exthText(503, "Updated Title", Charsets.UTF_8),
                exthInt(201, 0) // cover = first image record
            ),
            images = listOf(jpeg)
        )
        assertTrue(MobiParser.looksLikeMobi(bytes))

        val meta = MobiParser.scanMetadata(bytes)
        assertEquals("Updated Title", meta.title)
        assertEquals("Jane Author", meta.author)
        assertEquals("Some Publisher", meta.publisher)
        assertEquals("en", meta.language)
        assertFalse(meta.isKf8)
        assertEquals(2, meta.compression)
        assertNull(meta.chapterCount)

        val out = tempFolder.newFolder("out")
        val book = MobiParser.parse(bytes, "book.mobi", out, ::fallback)
        assertEquals("Updated Title", book.title)
        assertEquals(2, book.chapters.size)
        assertEquals("Chapter One", book.chapters[0].title)
        assertEquals("Chapter Two", book.chapters[1].title)
        val ch1 = book.chapters[0].file.readText()
        assertTrue(ch1.contains("Hello <b>world</b>"))
        assertTrue(ch1.contains("src=\"media/img00002.jpg\""))
        assertTrue(File(out, "media/img00002.jpg").isFile)
        assertNotNull(book.coverFile)
        assertTrue(book.coverFile!!.isFile)
        assertEquals("cover.jpg", book.coverFile!!.name)
        assertTrue(book.chapters[1].file.readText().contains("Second part &amp; more."))

        val scratch = tempFolder.newFolder("scratch")
        val cover = MobiParser.extractCover(bytes, scratch)
        assertNotNull(cover)
        assertTrue(cover!!.readBytes().contentEquals(jpeg))
    }

    @Test
    fun mobi6_uncompressed_cp1252_headingSplit_fullNameTitle() {
        val cp1252 = java.nio.charset.Charset.forName("windows-1252")
        // é and curly quotes only exist in CP1252 here, not UTF-8.
        val html = "<h2>Début</h2><p>“Café” — naïve.</p>" +
            "<h2>Suite</h2><p>Fin.</p>"
        val bytes = mobi6Book(
            html, compression = 1, encoding = 1252,
            fullName = "Titre Café"
        )
        val meta = MobiParser.scanMetadata(bytes)
        assertEquals("Titre Café", meta.title)
        assertNull(meta.author)

        val out = tempFolder.newFolder("out")
        val book = MobiParser.parse(bytes, "livre.mobi", out, ::fallback)
        assertEquals("Titre Café", book.title)
        assertEquals(2, book.chapters.size)
        assertEquals("Début", book.chapters[0].title)
        assertEquals("Suite", book.chapters[1].title)
        assertTrue(book.chapters[0].file.readText().contains("“Café”"))
        assertNull(book.coverFile)
        // The builder really wrote CP1252 bytes (0xE9 for é).
        assertTrue(bytes.any { it == 0xE9.toByte() })
        assertTrue(cp1252.name().contains("1252"))
    }

    @Test
    fun palmdoc_backreference_spacePair_literalRun() {
        // Hand-crafted record: "abc" + backref(dist 3, len 6) =
        // "abcabcabc", space-pair for " X", literal run of 3 raw
        // bytes (é in UTF-8 is 2 bytes; here raw 0xC3 0xA9 + '!').
        val record = byteArrayOf(
            'a'.code.toByte(), 'b'.code.toByte(), 'c'.code.toByte(),
            0x80.toByte(), 0x1B,
            0xD8.toByte(), // ' ' + 'X'
            'Y'.code.toByte(), 'Z'.code.toByte(),
            3, 0xC3.toByte(), 0xA9.toByte(), '!'.code.toByte()
        )
        val text = "abcabcabc XYZé!"
        val header = headerRecord(
            compression = 2,
            textLength = text.toByteArray(Charsets.UTF_8).size,
            textRecordCount = 1,
            fullName = "Backref"
        )
        val bytes = palmDb("Backref", listOf(header, record))
        val out = tempFolder.newFolder("out")
        val book = MobiParser.parse(bytes, "b.mobi", out, ::fallback)
        assertEquals(1, book.chapters.size)
        assertTrue(book.chapters[0].file.readText().contains(text))
    }

    @Test
    fun trailingEntries_areStripped() {
        val html = "<p>Clean text only.</p>"
        // extraDataFlags 0b11: one trailing entry + multibyte entry.
        // Tail = [multibyte byte 0x00][entry data 1,2][size 0x83].
        val bytes = mobi6Book(
            html,
            extraDataFlags = 0b11,
            trailing = byteArrayOf(0, 1, 2, 0x83.toByte())
        )
        val out = tempFolder.newFolder("out")
        val book = MobiParser.parse(bytes, "b.mobi", out, ::fallback)
        val text = book.chapters[0].file.readText()
        assertTrue(text.contains("Clean text only."))
        assertFalse(text.contains("\u0001"))
    }

    @Test
    fun plainText_becomesEscapedParagraphs() {
        val bytes = mobi6Book("First <para> & stuff.\n\nSecond para.")
        val out = tempFolder.newFolder("out")
        val book = MobiParser.parse(bytes, "b.mobi", out, ::fallback)
        val text = book.chapters[0].file.readText()
        assertTrue(text.contains("<p>First &lt;para&gt; &amp; stuff.</p>"))
        assertTrue(text.contains("<p>Second para.</p>"))
    }

    @Test
    fun internalLinksAndScripts_areStripped_externalKept() {
        val html = "<p><a filepos=\"0000001234\">jump</a> " +
            "<a href=\"https://example.com/x\">site</a> " +
            "<a href=\"javascript:evil()\">bad</a></p>" +
            "<script>alert(1)</script><p onclick=\"x()\">after</p>"
        val bytes = mobi6Book(html)
        val out = tempFolder.newFolder("out")
        val book = MobiParser.parse(bytes, "b.mobi", out, ::fallback)
        val text = book.chapters[0].file.readText()
        assertTrue(text.contains("<a>jump</a>"))
        assertTrue(text.contains("<a href=\"https://example.com/x\">site</a>"))
        assertTrue(text.contains("<a>bad</a>"))
        assertFalse(text.contains("alert"))
        assertFalse(text.contains("onclick"))
        assertFalse(text.contains("filepos"))
    }

    // --------------------------------------------------------------
    // DRM / compression refusal
    // --------------------------------------------------------------

    @Test
    fun drm_throwsClearException() {
        for (encryption in listOf(1, 2)) {
            val bytes = mobi6Book("<p>secret</p>", encryption = encryption)
            try {
                MobiParser.parse(
                    bytes, "locked.azw", tempFolder.newFolder("o$encryption"),
                    ::fallback
                )
                fail("encryption $encryption must throw")
            } catch (e: MobiDrmException) {
                assertTrue(e.message!!.contains("DRM"))
            }
            try {
                MobiParser.scanMetadata(bytes)
                fail("scanMetadata must throw for DRM")
            } catch (e: MobiDrmException) {
                assertTrue(e.message!!.contains("DRM"))
            }
        }
    }

    @Test
    fun huffCdic_throwsUnsupported() {
        val bytes = mobi6Book("<p>huff</p>", compression = 17480)
        try {
            MobiParser.parse(bytes, "h.mobi", tempFolder.newFolder("o"), ::fallback)
            fail("Huff/CDIC must throw")
        } catch (e: MobiUnsupportedCompressionException) {
            assertTrue(e.message!!.contains("Huff/CDIC"))
        }
    }

    // --------------------------------------------------------------
    // KF8 / AZW3 hybrid
    // --------------------------------------------------------------

    /**
     * Records: 0 MOBI6 header, 1 MOBI6 text, 2 cover image,
     * 3 KF8 header (or BOUNDARY marker + 4 KF8 header), then KF8
     * text. EXTH 121 on the MOBI6 header points at the boundary.
     */
    private fun hybridBook(withBoundaryMarker: Boolean): ByteArray {
        val mobi6Html = "<p>Old MOBI6 text that must not win.</p>"
        val kf8Html = "<html><head><title>KF8</title></head><body>" +
            "<mbp:frameset><div aid=\"1\"><h1>KF8 Chapter</h1>" +
            "<p>Rawml body سلام.</p>" +
            "<p><img src=\"kindle:embed:0001\" alt=\"pic\"/></p></div>" +
            "<mbp:pagebreak/><div aid=\"2\"><h1>KF8 Two</h1>" +
            "<p>Second rawml part.</p></div></mbp:frameset>" +
            "</body></html>"
        val boundaryRecord = 3
        val kf8HeaderRecord = if (withBoundaryMarker) 4 else 3
        val mobi6Header = headerRecord(
            compression = 2,
            textLength = mobi6Html.toByteArray(Charsets.UTF_8).size,
            textRecordCount = 1,
            firstImageIndex = 2,
            fullName = "Hybrid Title",
            exth = listOf(
                exthText(100, "Hybrid Author", Charsets.UTF_8),
                exthInt(121, boundaryRecord),
                exthInt(201, 0)
            )
        )
        val kf8Header = headerRecord(
            compression = 2,
            textLength = kf8Html.toByteArray(Charsets.UTF_8).size,
            textRecordCount = 1,
            mobiVersion = 8,
            firstImageIndex = 2,
            fullName = null
        )
        val records = mutableListOf(
            mobi6Header,
            palmdocCompress(mobi6Html.toByteArray(Charsets.UTF_8)),
            png
        )
        if (withBoundaryMarker) {
            records += "BOUNDARY".toByteArray(Charsets.US_ASCII) + ByteArray(8)
        }
        records += kf8Header
        records += palmdocCompress(kf8Html.toByteArray(Charsets.UTF_8))
        assertEquals(kf8HeaderRecord, records.size - 2)
        return palmDb("Hybrid", records)
    }

    @Test
    fun kf8Hybrid_prefersRawml_embedImage_inheritsMetadata() {
        for (marker in listOf(false, true)) {
            val bytes = hybridBook(marker)
            val meta = MobiParser.scanMetadata(bytes)
            assertTrue("marker=$marker", meta.isKf8)
            assertEquals("Hybrid Title", meta.title)
            assertEquals("Hybrid Author", meta.author)

            val out = tempFolder.newFolder("out$marker")
            val book = MobiParser.parse(bytes, "book.azw3", out, ::fallback)
            assertEquals("Hybrid Title", book.title)
            assertEquals(2, book.chapters.size)
            assertEquals("KF8 Chapter", book.chapters[0].title)
            assertEquals("KF8 Two", book.chapters[1].title)
            val ch1 = book.chapters[0].file.readText()
            assertTrue(ch1.contains("Rawml body سلام."))
            assertTrue(ch1.contains("src=\"media/img00002.png\""))
            assertFalse(ch1.contains("aid="))
            assertFalse(ch1.contains("frameset"))
            assertFalse(ch1.contains("must not win"))
            assertNotNull(book.coverFile)
            assertEquals("cover.png", book.coverFile!!.name)
        }
    }

    @Test
    fun multiRecordText_andCoverOffset() {
        // Text split across three records, a UTF-8 char split
        // across a record boundary, cover at image offset 1.
        val html = "<h1>Multi</h1><p>سلام world, split records.</p>" +
            "<img recindex=\"00002\"/>"
        val text = html.toByteArray(Charsets.UTF_8)
        val cut1 = text.size / 3
        val cut2 = 2 * text.size / 3
        val parts = listOf(
            text.copyOfRange(0, cut1),
            text.copyOfRange(cut1, cut2),
            text.copyOfRange(cut2, text.size)
        )
        val header = headerRecord(
            compression = 2,
            textLength = text.size,
            textRecordCount = 3,
            firstImageIndex = 4,
            fullName = "Multi",
            exth = listOf(exthInt(201, 1))
        )
        val bytes = palmDb(
            "Multi",
            listOf(header) + parts.map { palmdocCompress(it) } +
                listOf(png, jpeg)
        )
        val out = tempFolder.newFolder("out")
        val book = MobiParser.parse(bytes, "m.mobi", out, ::fallback)
        val ch = book.chapters[0].file.readText()
        assertTrue(ch.contains("سلام world, split records."))
        assertTrue(ch.contains("src=\"media/img00005.jpg\""))
        assertNotNull(book.coverFile)
        assertEquals("cover.jpg", book.coverFile!!.name)
        assertTrue(book.coverFile!!.readBytes().contentEquals(jpeg))
    }

    // --------------------------------------------------------------
    // Engine shape
    // --------------------------------------------------------------

    @Test
    fun engine_metadataAndOpen_fromDisk() = runBlocking {
        val bytes = mobi6Book(
            "<h1>Only</h1><p>Engine text.</p>",
            exth = listOf(exthInt(201, 0)),
            images = listOf(jpeg)
        )
        val source = tempFolder.newFile("book.mobi")
        source.writeBytes(bytes)
        val scratch = tempFolder.newFolder("scratch")
        val meta = MobiEngine.metadata(source, "book.mobi", scratch, null)
        assertEquals("Full Name Title", meta.title)
        assertNull(meta.chapterCount)
        assertNotNull(meta.coverFile)
        assertTrue(meta.coverFile!!.isFile)

        val out = tempFolder.newFolder("out")
        val book = MobiEngine.open(source, out, ::fallback, "book.mobi", null, null)
        assertEquals(1, book.chapters.size)
        assertTrue(book.chapters[0].file.readText().contains("Engine text."))
    }

    // --------------------------------------------------------------
    // Malformed / fuzz safety
    // --------------------------------------------------------------

    @Test
    fun malformed_throwsIllegalArgument() {
        val good = mobi6Book("<p>x</p>")
        val cases = mutableListOf<ByteArray>()
        cases += ByteArray(0)
        cases += ByteArray(40)
        cases += "not a mobi at all, just text........".toByteArray()
        // Wrong creator.
        cases += good.copyOf().also {
            "XXXX".toByteArray(Charsets.US_ASCII).copyInto(it, 64)
        }
        // Record count zero.
        cases += good.copyOf().also { it[76] = 0; it[77] = 0 }
        // First record offset past EOF.
        cases += good.copyOf().also {
            u32(0x7FFFFFFFL).copyInto(it, 78)
        }
        // Absurd claimed text length.
        val hugeText = palmDb(
            "Huge",
            listOf(
                headerRecord(
                    textLength = Int.MAX_VALUE,
                    textRecordCount = 1,
                    fullName = "Huge"
                ),
                palmdocCompress("<p>x</p>".toByteArray(Charsets.UTF_8))
            )
        )
        cases += hugeText
        for ((i, bytes) in cases.withIndex()) {
            try {
                MobiParser.parse(
                    bytes, "bad.mobi", tempFolder.newFolder("bad$i"), ::fallback
                )
                fail("case $i must throw")
            } catch (e: IllegalArgumentException) {
                // expected
            }
        }
    }

    @Test
    fun fuzz_mutationsAndTruncations_neverCrash() {
        val good = mobi6Book(
            "<h1>Fuzz</h1><p>Some text with an image.</p>" +
                "<img recindex=\"00001\"/><mbp:pagebreak/><p>More.</p>",
            exth = listOf(
                exthText(100, "Fuzz Author", Charsets.UTF_8),
                exthInt(201, 0),
                exthInt(121, 3)
            ),
            images = listOf(jpeg)
        )
        val random = Random(20261219)
        repeat(600) { iteration ->
            val mutated = when (iteration % 3) {
                0 -> { // random byte flips
                    val copy = good.copyOf()
                    repeat(random.nextInt(1, 24)) {
                        copy[random.nextInt(copy.size)] =
                            random.nextInt(256).toByte()
                    }
                    copy
                }
                1 -> good.copyOf(random.nextInt(good.size + 1)) // truncate
                else -> ByteArray(random.nextInt(0, 2048)) {
                    random.nextInt(256).toByte()
                }
            }
            val out = File(tempFolder.root, "fuzz$iteration")
            try {
                MobiParser.parse(mutated, "fuzz.mobi", out, ::fallback)
            } catch (e: IllegalArgumentException) {
                // expected refusal
            } catch (e: MobiDrmException) {
                // mutated encryption field
            } catch (e: MobiUnsupportedCompressionException) {
                // mutated compression field
            }
            try {
                MobiParser.scanMetadata(mutated)
            } catch (e: IllegalArgumentException) {
                // expected refusal
            } catch (e: MobiDrmException) {
                // expected refusal
            }
            // Cover extraction is best-effort: null, never a crash.
            MobiParser.extractCover(mutated, File(tempFolder.root, "fc$iteration"))
        }
    }
}
