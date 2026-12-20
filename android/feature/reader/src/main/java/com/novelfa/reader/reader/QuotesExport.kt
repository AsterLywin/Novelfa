package com.novelfa.reader.reader

import com.novelfa.reader.data.TextQuote

/**
 * Quotes export (upstream 1.3.6): the book's saved quotes as
 * Markdown or plain text, shared out through the system sheet.
 * Pure formatting, unit-testable; [chapterTitle] resolves a
 * quote's chapter label (null = omit the label line).
 */
fun formatQuotesMarkdown(
    bookTitle: String,
    quotes: List<TextQuote>,
    chapterTitle: (Int) -> String?
): String {
    val sb = StringBuilder()
    sb.append("# ").append(bookTitle).append("\n\n")
    for (q in quotes) {
        for (line in q.text.lines()) {
            sb.append("> ").append(line).append("\n")
        }
        chapterTitle(q.chapter)?.takeIf { it.isNotBlank() }?.let {
            sb.append(">\n> — ").append(it).append("\n")
        }
        sb.append("\n")
    }
    return sb.toString().trimEnd() + "\n"
}

fun formatQuotesPlain(
    bookTitle: String,
    quotes: List<TextQuote>,
    chapterTitle: (Int) -> String?
): String {
    val sb = StringBuilder()
    sb.append(bookTitle).append("\n\n")
    for (q in quotes) {
        sb.append("«").append(q.text).append("»\n")
        chapterTitle(q.chapter)?.takeIf { it.isNotBlank() }?.let {
            sb.append("— ").append(it).append("\n")
        }
        sb.append("\n")
    }
    return sb.toString().trimEnd() + "\n"
}
