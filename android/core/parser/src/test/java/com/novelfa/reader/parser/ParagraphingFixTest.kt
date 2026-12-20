package com.novelfa.reader.parser

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026-11-26 bug round: TXT/MD paragraphing must match the Windows
 * NovelFaReader. Each test is EXPECTED TO FAIL until its fix lands.
 * Plain JVM JUnit — no Robolectric needed (no Android APIs in these paths).
 *
 *  D1 — TXT first-line title claim (Windows claims it unconditionally).
 *  D2a — MD loose lists: Windows emits bare <li>, flexmark wraps in <p>.
 *  D2b — MD blockquotes: Windows makes one <blockquote> per blank-line run.
 */
class ParagraphingFixTest {

    private fun fallback(n: Int) = "Section $n"

    private fun tempDir(prefix: String): File {
        val dir = File.createTempFile(prefix, "")
        dir.delete()
        dir.mkdirs()
        return dir
    }

    @Test
    fun txtFirstLine_claimedAsTitleLikeWindows() {
        val dir = tempDir("para-d1-")
        try {
            val text = "به نام خدا\n\nاین پاراگراف اول است\nکه در دو خط نوشته شده\n\nاین پاراگراف دوم است\n"
            val book = TextBookParser.parseText(
                text.toByteArray(Charsets.UTF_8), "book.txt", dir, ::fallback
            )
            assertEquals("به نام خدا", book.title)
            val body = book.chapters.joinToString("") { it.file.readText() }
            assertFalse(
                "first line must leave the body when it becomes the title",
                body.contains("به نام خدا")
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun mdLooseList_itemsHaveNoParagraphWrapper() {
        val dir = tempDir("para-d2a-")
        try {
            val md = "- آیتم یک\n\n- آیتم دو\n"
            val book = TextBookParser.parseMarkdown(
                md.toByteArray(Charsets.UTF_8), "list.md", dir, ::fallback
            )
            val html = book.chapters.joinToString("") { it.file.readText() }
            assertFalse(
                "loose list items must not carry <p> wrappers (Windows emits bare <li>)",
                Regex("<li>\\s*<p>").containsMatchIn(html)
            )
            assertTrue(html.contains("آیتم یک"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun mdBlockquote_splitPerBlankLineLikeWindows() {
        val dir = tempDir("para-d2b-")
        try {
            val md = "> نقل اول\n\n> نقل دوم\n"
            val book = TextBookParser.parseMarkdown(
                md.toByteArray(Charsets.UTF_8), "quote.md", dir, ::fallback
            )
            val html = book.chapters.joinToString("") { it.file.readText() }
            assertEquals(
                "each blank-line-separated quote run is its own <blockquote> on Windows",
                2, "<blockquote>".toRegex().findAll(html).count()
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun txtSingleNewlineLines_brInsideOneBlock() {
        // Windows behavior (adopted 2026-12-14, phone-confirmed):
        // one <p> per blank-line block, single-newline lines inside
        // the block separated by <br/> — no join/split heuristic.
        val dir = tempDir("para-single-")
        try {
            val text = "بخش اول\n\nاو به در نگاه کرد.\n«باید بروم.»\n" +
                "قلبش تند می‌زد و دست‌هایش می‌لرزید.\n\nبخش دوم\n\nادامه دارد."
            val book = TextBookParser.parseText(
                text.toByteArray(Charsets.UTF_8), "novel.txt", dir, ::fallback
            )
            val body = book.chapters.joinToString("") { it.file.readText() }
            assertTrue(
                "single-newline lines stay in one block joined by <br/>",
                body.contains(
                    "<p>او به در نگاه کرد.<br/>«باید بروم.»<br/>" +
                        "قلبش تند می‌زد و دست‌هایش می‌لرزید.</p>"
                )
            )
            assertTrue(
                "blank line starts a new paragraph",
                body.contains("<p>ادامه دارد.</p>")
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun txtHardWrappedLines_brInsideOneBlock() {
        // Same Windows rule: a hard-wrapped continuation is just
        // another line of the block, kept with <br/> (pre-wrap),
        // never merged into the previous line with a space.
        val dir = tempDir("para-wrap-")
        try {
            val long1 = "این یک خط بسیار طولانی از یک فایل متنی قدیمی است که در ستون هشتاد حرفی " +
                "شکسته شده و ادامه‌اش"
            val text = "عنوان\n\n$long1\nدر خط بعدی می‌آید و جمله تمام می‌شود.\n\nپاراگراف دوم اینجاست."
            val book = TextBookParser.parseText(
                text.toByteArray(Charsets.UTF_8), "wrapped.txt", dir, ::fallback
            )
            val body = book.chapters.joinToString("") { it.file.readText() }
            assertTrue(
                "hard-wrapped continuation stays in the same <p> after <br/>",
                body.contains(
                    "<p>$long1<br/>در خط بعدی می‌آید و جمله تمام می‌شود.</p>"
                )
            )
            assertTrue(body.contains("<p>پاراگراف دوم اینجاست.</p>"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun mdSingleNewline_breaksLines() {
        val dir = tempDir("para-md-single-")
        try {
            val md = "خط اول داستان.\n«دیالوگ شخصیت.»\nخط سوم داستان."
            val book = TextBookParser.parseMarkdown(
                md.toByteArray(Charsets.UTF_8), "novel.md", dir, ::fallback
            )
            val html = book.chapters.joinToString("") { it.file.readText() }
            assertTrue(
                "single newline must break the line, not merge into a space",
                html.contains("<br")
            )
        } finally {
            dir.deleteRecursively()
        }
    }
}
