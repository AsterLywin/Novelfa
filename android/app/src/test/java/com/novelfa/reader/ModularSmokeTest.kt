package com.novelfa.reader

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.appwidget.AppWidgetManager
import androidx.test.core.app.ApplicationProvider
import com.novelfa.reader.data.BackupService
import com.novelfa.reader.data.Importer
import com.novelfa.reader.data.InspectResult
import com.novelfa.reader.data.PrefsStore
import com.novelfa.reader.data.PrefsStoreRankPrefs
import com.novelfa.reader.data.RoomBookRepository
import com.novelfa.reader.domain.Book
import com.novelfa.reader.library.LibraryViewModel
import com.novelfa.reader.library.pinnedFirst
import com.novelfa.reader.parser.BookConverter
import com.novelfa.reader.parser.BookFormat
import com.novelfa.reader.parser.CbzBook
import com.novelfa.reader.parser.DocumentBundle
import com.novelfa.reader.parser.engine.SevenZEngine
import com.novelfa.reader.parser.engine.TarEngine
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZMethod
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import com.novelfa.reader.settings.PinManager
import com.novelfa.reader.settings.PrefsStorePinPrefs
import com.novelfa.reader.widget.ContinueReadingWidget
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Deep modular smoke (2026-12-19): drives the real import stack
 * (LibraryViewModel -> Importer -> Room -> parser modules) for every
 * format that can execute on the JVM, then re-opens the stored copy
 * through the same dispatch the reader uses. CBR is asserted as a
 * graceful failure here because its engine is a native .so; the
 * phone remains the only place that path can truly open.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = NovelfaApplication::class)
class ModularSmokeTest {

    private fun viewModel(context: Context): LibraryViewModel {
        val app = context.applicationContext as NovelfaApplication
        val prefs = PrefsStore(context.applicationContext)
        return LibraryViewModel(
            RoomBookRepository(app.db.bookDao(), context.applicationContext),
            Importer(context, app.db, prefs),
            PinManager(PrefsStorePinPrefs(prefs)),
            cacheDir = context.cacheDir,
            filesDir = context.filesDir,
            prefs = prefs
        )
    }

    private fun booksNow(vm: LibraryViewModel): List<Book> = runBlocking {
        withTimeoutOrNull(15_000) { vm.repo.books().first() }
    } ?: emptyList()

    private fun zip(file: File, entries: Map<String, ByteArray>) {
        ZipOutputStream(file.outputStream()).use { zos ->
            for ((name, bytes) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
    }

    private val png1x1: ByteArray by lazy {
        android.util.Base64.decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8Xw8AAwMCAO+ip1sAAAAASUVORK5CYII=",
            android.util.Base64.DEFAULT
        )
    }

    private fun epub(file: File, token: String) {
        zip(
            file,
            mapOf(
                "mimetype" to "application/epub+zip".toByteArray(),
                "META-INF/container.xml" to """<?xml version="1.0"?>
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                    <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
                    </container>""".toByteArray(),
                "OEBPS/content.opf" to """<?xml version="1.0"?>
                    <package xmlns="http://www.idpf.org/2007/opf" unique-identifier="id" version="2.0">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:identifier id="id">smoke-$token</dc:identifier>
                    <dc:title>Smoke Epub $token</dc:title><dc:language>en</dc:language></metadata>
                    <manifest><item id="c1" href="ch1.xhtml" media-type="application/xhtml+xml"/></manifest>
                    <spine><itemref idref="c1"/></spine></package>""".toByteArray(),
                "OEBPS/ch1.xhtml" to """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>One</title></head>
                    <body><h1>One</h1><p>Smoke body $token</p></body></html>""".toByteArray()
            )
        )
    }

    private fun pdf(file: File, token: String) {
        fun stream(content: String): ByteArray {
            val bytes = content.toByteArray(Charsets.ISO_8859_1)
            return "<< /Length ${bytes.size} >>\nstream\n".toByteArray(Charsets.ISO_8859_1) +
                bytes + "\nendstream".toByteArray(Charsets.ISO_8859_1)
        }
        val objects = mapOf(
            1 to "<< /Type /Catalog /Pages 2 0 R /Outlines 8 0 R >>".toByteArray(),
            2 to "<< /Type /Pages /Kids [3 0 R 4 0 R] /Count 2 >>".toByteArray(),
            4 to ("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] " +
                "/Resources << /Font << /F1 5 0 R >> >> /Contents 7 0 R >>").toByteArray(),
            7 to stream("BT /F1 12 Tf 100 700 Td (Smoke Pdf Two $token) Tj ET"),
            3 to ("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] " +
                "/Resources << /Font << /F1 5 0 R >> >> /Contents 6 0 R >>").toByteArray(),
            5 to "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>".toByteArray(),
            6 to stream("BT /F1 12 Tf 100 700 Td (Smoke Pdf $token) Tj ET"),
            8 to "<< /Type /Outlines /First 9 0 R /Last 10 0 R /Count 2 >>".toByteArray(),
            9 to "<< /Title (Smoke Chapter) /Parent 8 0 R /Next 10 0 R /Dest [3 0 R /XYZ 0 700 0] >>".toByteArray(),
            10 to "<< /Title (Smoke Chapter Two) /Parent 8 0 R /Prev 9 0 R /Dest [4 0 R /XYZ 0 700 0] >>".toByteArray()
        )
        val out = ByteArrayOutputStream()
        out.write("%PDF-1.4\n".toByteArray(Charsets.ISO_8859_1))
        val offsets = mutableMapOf<Int, Int>()
        for ((num, body) in objects.toSortedMap()) {
            offsets[num] = out.size()
            out.write("$num 0 obj\n".toByteArray(Charsets.ISO_8859_1))
            out.write(body)
            out.write("\nendobj\n".toByteArray(Charsets.ISO_8859_1))
        }
        val xref = out.size()
        val max = objects.keys.max()
        out.write("xref\n0 ${max + 1}\n0000000000 65535 f \n".toByteArray(Charsets.ISO_8859_1))
        for (n in 1..max) {
            out.write("%010d 00000 n \n".format(java.util.Locale.US, offsets[n] ?: 0)
                .toByteArray(Charsets.ISO_8859_1))
        }
        out.write(
            "trailer\n<< /Size ${max + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n"
                .toByteArray(Charsets.ISO_8859_1)
        )
        file.writeBytes(out.toByteArray())
    }

    private fun docx(file: File, token: String) {
        val ns = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\""
        fun para(text: String, style: String? = null): String {
            val pPr = style?.let { "<w:pPr><w:pStyle w:val=\"$it\"/></w:pPr>" } ?: ""
            return "<w:p>$pPr<w:r><w:t xml:space=\"preserve\">$text</w:t></w:r></w:p>"
        }
        zip(
            file,
            mapOf(
                "[Content_Types].xml" to "<Types/>".toByteArray(),
                "word/document.xml" to (
                    "<w:document $ns><w:body>" +
                        para("Smoke Docx $token", "Heading1") +
                        para("Body $token") +
                        "</w:body></w:document>"
                    ).toByteArray(Charsets.UTF_8)
            )
        )
    }

    private fun sampleFiles(dir: File, token: String): List<File> {
        fun f(name: String) = File(dir, name)
        val epub = f("smoke-$token.epub").also { epub(it, token) }
        val pdf = f("smoke-$token.pdf").also { pdf(it, token) }
        val cbz = f("smoke-$token.cbz").also {
            zip(it, mapOf("001.png" to png1x1, "002.png" to png1x1))
        }
        val zipImages = f("smoke-images-$token.zip").also {
            zip(it, mapOf("page1.png" to png1x1, "page2.png" to png1x1))
        }
        val txt = f("smoke-$token.txt").apply {
            writeText("Smoke Txt $token\n\nBody $token with enough words to parse.\n")
        }
        val md = f("smoke-$token.md").apply {
            writeText("# Smoke Md $token\n\nBody $token.\n\n## Two\n\nMore $token.\n")
        }
        val docx = f("smoke-$token.docx").also { docx(it, token) }
        val fb2 = f("smoke-$token.fb2").apply {
            writeText(
                """<?xml version="1.0" encoding="utf-8"?>
                <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
                <description><title-info><book-title>Smoke Fb2 $token</book-title></title-info></description>
                <body><section><title><p>One</p></title><p>Body $token</p></section></body>
                </FictionBook>""".trimIndent()
            )
        }
        val rtf = f("smoke-$token.rtf").apply {
            writeText(
                "{\\rtf1\\ansi {\\info{\\title Smoke Rtf $token}} " +
                    "\\pard Smoke body $token\\par}"
            )
        }
        val bundle = f("smoke-bundle-$token.zip").also {
            zip(
                it,
                mapOf(
                    "a.txt" to "Bundle A $token\n\nBody A $token\n".toByteArray(),
                    "b.md" to "# Bundle B $token\n\nBody B $token\n".toByteArray()
                )
            )
        }
        val mobi = f("smoke-$token.mobi").also { mobi(it, token) }
        val azw3 = f("smoke-$token.azw3").also { mobi(it, token + "z") }
        val cb7 = f("smoke-$token.cb7").also { sevenZ(it) }
        val sevenZFile = f("smoke-$token.7z").also { sevenZ(it, "a") }
        val cbt = f("smoke-$token.cbt").also { tar(it) }
        val tarFile = f("smoke-$token.tar").also { tar(it, "a") }
        return listOf(
            epub, cbz, zipImages, txt, md, docx, fb2, rtf, bundle,
            cb7, sevenZFile, cbt, tarFile, mobi, azw3
        )
    }

    private fun sevenZ(file: File, suffix: String = "") {
        SevenZOutputFile(file).use { out ->
            out.setContentCompression(SevenZMethod.LZMA2)
            for (name in listOf("001$suffix.png", "002$suffix.png")) {
                val entry = SevenZArchiveEntry()
                entry.name = name
                entry.size = png1x1.size.toLong()
                out.putArchiveEntry(entry)
                out.write(png1x1)
                out.closeArchiveEntry()
            }
        }
    }

    private fun tar(file: File, suffix: String = "") {
        TarArchiveOutputStream(file.outputStream().buffered()).use { out ->
            for (name in listOf("001$suffix.png", "002$suffix.png")) {
                val entry = TarArchiveEntry(name)
                entry.size = png1x1.size.toLong()
                out.putArchiveEntry(entry)
                out.write(png1x1)
                out.closeArchiveEntry()
            }
        }
    }

    /** Minimal uncompressed MOBI6 PalmDB (BOOKMOBI) fixture. */
    private fun mobi(file: File, token: String, encryption: Int = 0) {
        fun u16(v: Int) = byteArrayOf((v shr 8).toByte(), v.toByte())
        fun u32(v: Long) = byteArrayOf(
            (v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte()
        )
        val html = "<html><body><h1>Smoke Mobi $token</h1>" +
            "<p>Body $token with enough words to parse as a chapter.</p></body></html>"
        val text = html.toByteArray(Charsets.UTF_8)
        val nameBytes = "Smoke Mobi $token".toByteArray(Charsets.UTF_8)
        val mobiLength = 232
        val nameOffset = 16 + mobiLength
        val palmdoc = u16(1) + u16(0) + u32(text.size.toLong()) +
            u16(1) + u16(4096) + u16(encryption) + u16(0)
        val mobi = ByteArray(mobiLength)
        fun put32(rel: Int, v: Long) = u32(v).copyInto(mobi, rel)
        fun put16(rel: Int, v: Int) = u16(v).copyInto(mobi, rel)
        "MOBI".toByteArray(Charsets.US_ASCII).copyInto(mobi, 0)
        put32(4, mobiLength.toLong()); put32(8, 2); put32(12, 65001)
        put32(20, 6); put32(64, 0xFFFFFFFFL)
        put32(68, nameOffset.toLong()); put32(72, nameBytes.size.toLong())
        put32(92, 0xFFFFFFFFL); put32(152, 0xFFFFFFFFL)
        put16(168, 1); put16(170, 1); put32(220, 0xFFFFFFFFL)
        val header = palmdoc + mobi + nameBytes
        val records = listOf(header, text)
        val out = ByteArrayOutputStream()
        val palmName = ByteArray(32)
        "SmokeMobi".toByteArray(Charsets.ISO_8859_1).copyInto(palmName)
        out.write(palmName)
        out.write(u16(0)); out.write(u16(0))
        repeat(6) { out.write(u32(0)) }
        out.write("BOOK".toByteArray(Charsets.US_ASCII))
        out.write("MOBI".toByteArray(Charsets.US_ASCII))
        out.write(u32(0)); out.write(u32(0))
        out.write(u16(records.size))
        var offset = 78 + records.size * 8 + 2
        for (record in records) {
            out.write(u32(offset.toLong()))
            out.write(0); out.write(byteArrayOf(0, 0, 0))
            offset += record.size
        }
        out.write(u16(0))
        for (record in records) out.write(record)
        file.writeBytes(out.toByteArray())
    }

    @Test
    fun formats_importThroughRealStack_andStoredCopiesReopen() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = viewModel(context)
        val token = UUID.randomUUID().toString().replace("-", "").take(10)
        val dir = File(context.filesDir, "modular-smoke-$token").apply { mkdirs() }
        val files = sampleFiles(dir, token)
        val importedIds = mutableListOf<String>()
        try {
            val summary = runBlocking {
                vm.importMultiple(files.map { Uri.fromFile(it) })
            }
            assertEquals(
                "import failures: ${summary.failedDetails}",
                files.size, summary.added
            )
            assertEquals(0, summary.failed)
            val books = booksNow(vm).filter {
                it.originalFileName?.contains(token) == true
            }
            assertEquals(files.size, books.size)
            importedIds += books.map { it.id }
            for (book in books) {
                // MOBI/AZW3 rows carry 0 until first open (no
                // trustworthy count without decoding, like PDF).
                if (!book.originalFileName!!.endsWith(".mobi") &&
                    !book.originalFileName!!.endsWith(".azw3")
                ) {
                    assertTrue(
                        "${book.originalFileName}: no chapters",
                        book.totalChapters > 0
                    )
                }
                assertTrue(
                    "${book.originalFileName}: stored copy missing",
                    File(book.filePath).isFile
                )
            }

            // Re-open dispatch, mirroring the reader: text formats
            // convert, image archives list pages, the bundle lists
            // its inner documents, EPUB extracts + parses spine.
            for (book in books) {
                val stored = File(book.filePath)
                val name = book.originalFileName.orEmpty()
                when {
                    name.endsWith(".cbz") || name.contains("smoke-images") -> {
                        val pages = CbzBook.imageEntryNames(stored)
                        assertEquals("$name pages", 2, pages.size)
                        assertNotNull(CbzBook.readEntryBytes(stored, pages.first()))
                    }
                    name.endsWith(".cb7") || name.endsWith(".7z") -> {
                        val entries = SevenZEngine.listEntries(stored)
                        assertNotNull("$name: cannot list", entries)
                        val pages = SevenZEngine.nestedImageEntryNames(
                            stored, entries!!, File(dir, "nested-cache")
                        )
                        assertEquals("$name pages", 2, pages.size)
                        assertNotNull(
                            SevenZEngine.readPageBytes(
                                stored, entries, pages.first(),
                                File(dir, "nested-cache")
                            )
                        )
                    }
                    name.endsWith(".cbt") || name.endsWith(".tar") -> {
                        val entries = TarEngine.listEntries(stored)
                        assertNotNull("$name: cannot list", entries)
                        val pages = TarEngine.nestedImageEntryNames(
                            stored, entries!!, File(dir, "nested-cache")
                        )
                        assertEquals("$name pages", 2, pages.size)
                        assertNotNull(
                            TarEngine.readPageBytes(
                                stored, entries, pages.first(),
                                File(dir, "nested-cache")
                            )
                        )
                    }
                    name.contains("smoke-bundle") -> {
                        val listing = DocumentBundle.list(stored)
                        assertTrue("$name is not a bundle", listing.isBundle)
                        assertEquals(2, listing.entries.size)
                    }
                    name.endsWith(".epub") -> {
                        val extract = File(dir, "epub-open").apply { mkdirs() }
                        java.util.zip.ZipFile(stored).use { zf ->
                            val entries = zf.entries()
                            while (entries.hasMoreElements()) {
                                val e = entries.nextElement()
                                val dest = File(extract, e.name)
                                dest.parentFile?.mkdirs()
                                if (!e.isDirectory) {
                                    zf.getInputStream(e).use { input ->
                                        dest.outputStream().use { input.copyTo(it) }
                                    }
                                }
                            }
                        }
                        val parsed = com.novelfa.reader.parser.EpubParser.parse(
                            extract, name, { "Section $it" }
                        )
                        assertTrue(parsed.chapters.isNotEmpty())
                        assertTrue(
                            parsed.chapters.first().file.readText().contains(token)
                        )
                    }
                    else -> {
                        val out = File(dir, "open-${book.id}").apply { mkdirs() }
                        val parsed = runBlocking {
                            BookConverter.parse(stored, out, { "Section $it" }, name)
                        }
                        assertTrue("$name: no parsed chapters", parsed.chapters.isNotEmpty())
                        assertTrue(
                            "$name: token lost in conversion",
                            parsed.chapters.joinToString { it.file.readText() }
                                .contains(token)
                        )
                    }
                }
            }

            // Pin + search primitives over the imported rows.
            val target = books.first { it.originalFileName!!.endsWith(".txt") }
            runBlocking { vm.togglePin(target) }
            val afterPin = booksNow(vm).filter { it.id in importedIds }
            val pinned = afterPin.first { it.id == target.id }
            assertNotNull("pin did not persist", pinned.pinnedAt)
            assertEquals(
                "pinned book must lead the list",
                target.id, pinnedFirst(afterPin).first().id
            )
            assertTrue(
                "search token must match imported titles/names",
                afterPin.all {
                    it.title.contains(token) ||
                        it.originalFileName?.contains(token) == true
                }
            )
            runBlocking { vm.togglePin(pinned) }
            assertEquals(
                null,
                booksNow(vm).first { it.id == target.id }.pinnedAt
            )
        } finally {
            runBlocking {
                booksNow(vm).filter { it.id in importedIds }
                    .forEach { runCatching { vm.removeBook(it) } }
            }
            dir.deleteRecursively()
        }
    }

    @Test
    fun pdf_parsesOnJvm_importValidationIsNative() {
        // Import validates PDFs with android PdfRenderer (native
        // Pdfium): under Robolectric that open cannot succeed, so
        // the JVM proves the parse/conversion path and that import
        // fails CLEANLY (ImportException), never a crash. Real PDF
        // import/open stays a phone check.
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = viewModel(context)
        val token = UUID.randomUUID().toString().replace("-", "").take(10)
        val dir = File(context.filesDir, "modular-smoke-pdf-$token").apply { mkdirs() }
        try {
            val file = File(dir, "smoke-$token.pdf").also { pdf(it, token) }
            assertEquals(BookFormat.PDF, BookFormat.detectStrongContent(file))
            val out = File(dir, "open").apply { mkdirs() }
            val parsed = runBlocking {
                BookConverter.parse(file, out, { "Section $it" }, file.name)
            }
            assertTrue(parsed.chapters.isNotEmpty())
            assertTrue(
                parsed.chapters.joinToString { it.file.readText() }.contains(token)
            )
            try {
                val summary = runBlocking {
                    vm.importMultiple(listOf(Uri.fromFile(file)))
                }
                // A runtime with a working PdfRenderer imports it.
                assertEquals(1, summary.added)
                runBlocking {
                    booksNow(vm)
                        .filter { it.originalFileName?.contains(token) == true }
                        .forEach { runCatching { vm.removeBook(it) } }
                }
            } catch (e: com.novelfa.reader.data.ImportException) {
                // Expected under Robolectric: native validation.
                assertNotNull(e.messageFa)
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun cbr_withoutNativeEngine_failsGracefullyNotCrash() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = viewModel(context)
        val token = UUID.randomUUID().toString().replace("-", "").take(10)
        val dir = File(context.filesDir, "modular-smoke-cbr-$token").apply { mkdirs() }
        try {
            val cbr = File(dir, "smoke-$token.cbr").apply {
                // RAR5 magic + padding: detection must claim CBR,
                // import must fail cleanly (no native engine on JVM).
                writeBytes(
                    byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x01, 0x00) +
                        ByteArray(64)
                )
            }
            assertEquals(BookFormat.CBR, BookFormat.detect(cbr))
            // Single-file import rethrows by design (caller shows
            // the diagnostic); it must be the clean ImportException.
            try {
                runBlocking { vm.importMultiple(listOf(Uri.fromFile(cbr))) }
                throw AssertionError("expected ImportException")
            } catch (e: com.novelfa.reader.data.ImportException) {
                assertTrue(e.message!!.contains("RAR engine unavailable"))
            }
            assertFalse(
                booksNow(vm).any { it.originalFileName?.contains(token) == true }
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun mobiDrm_failsImportCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = viewModel(context)
        val token = UUID.randomUUID().toString().replace("-", "").take(10)
        val dir = File(context.filesDir, "modular-smoke-drm-$token").apply { mkdirs() }
        try {
            val drm = File(dir, "smoke-drm-$token.mobi").also {
                mobi(it, token, encryption = 1)
            }
            assertEquals(BookFormat.MOBI, BookFormat.detectStrongContent(drm))
            try {
                runBlocking { vm.importMultiple(listOf(Uri.fromFile(drm))) }
                throw AssertionError("expected ImportException")
            } catch (e: com.novelfa.reader.data.ImportException) {
                assertTrue(
                    "DRM failure must say so: ${e.message} / ${e.messageFa}",
                    e.messageFa.contains("DRM", ignoreCase = true)
                )
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun backupRoundTrip_andWidgetProviderWiring() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context.applicationContext as NovelfaApplication
        val prefs = PrefsStore(context.applicationContext)
        val dao = app.db.bookDao()
        val token = UUID.randomUUID().toString().replace("-", "").take(10)
        val bookId = "modular-smoke-$token"
        val bookFile = File(context.filesDir, "$bookId.txt").apply {
            writeText("Smoke backup $token\n".repeat(50))
        }
        runBlocking {
            dao.insert(
                com.novelfa.reader.data.BookEntity(
                    id = bookId,
                    title = "Smoke Backup $token",
                    filePath = bookFile.absolutePath,
                    totalChapters = 4,
                    lastChapterIndex = 3,
                    dateAdded = "2026-12-19T00:00:00Z",
                    originalFileName = "$bookId.txt"
                )
            )
            try {
                val service = BackupService(
                    context.applicationContext, prefs, dao,
                    PrefsStoreRankPrefs(prefs)
                )
                val out = ByteArrayOutputStream()
                service.exportBackup(out)
                assertTrue(out.size() > 0)
                val entity = dao.getById(bookId)!!
                dao.update(entity.copy(lastChapterIndex = 0))
                val preview = when (
                    val r = service.inspectBackup(
                        ByteArrayInputStream(out.toByteArray())
                    )
                ) {
                    is InspectResult.Ok -> r.preview
                    is InspectResult.Failed ->
                        throw AssertionError("inspect failed: ${r.error}")
                }
                service.applyBackup(preview)
                assertEquals(3, dao.getById(bookId)!!.lastChapterIndex)
            } finally {
                dao.getById(bookId)?.let { dao.delete(it) }
                bookFile.delete()
            }
        }

        // Widget: manifest receiver + provider class + update
        // broadcast wiring resolve against the modular tree.
        val component = ComponentName(context, ContinueReadingWidget::class.java)
        val info = context.packageManager.getReceiverInfo(
            component, PackageManager.GET_META_DATA
        )
        assertTrue(info.exported)
        assertNotNull(
            info.metaData?.getInt("android.appwidget.provider")
                ?.takeIf { it != 0 }
        )
        val intent = Intent(context, ContinueReadingWidget::class.java)
            .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf())
        // Must not throw with no placed widgets / empty DB state.
        ContinueReadingWidget().onReceive(context, intent)
        ContinueReadingWidget.requestUpdate(context)
    }
}
