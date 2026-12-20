package com.novelfa.reader.library

/**
 * Book format of a picked file, derived from its display name for UI
 * purposes ONLY (the import progress dialog's per-file label). The
 * importer itself remains the authority on what a file really is: it
 * validates content, not extensions, so a mislabeled extension here
 * can never change what gets imported — at worst the dialog shows
 * the wrong label for one file, and unknown extensions show none.
 */
internal enum class ImportFileFormat {
    EPUB,
    PDF,
    TXT,
    MARKDOWN,
    WORD,
    CBZ,
    ZIP,
    CBR,
    RAR,
    FB2,
    RTF,
    CB7,
    SEVEN_Z,
    CBT,
    TAR,
    MOBI,
    AZW3,
    UNKNOWN
}

/**
 * Pure extension mapping (case-insensitive; a missing, blank or
 * unknown extension is [ImportFileFormat.UNKNOWN], never a guess).
 */
internal fun importFormatOfFileName(name: String?): ImportFileFormat {
    val ext = name?.substringAfterLast('.', "")?.trim()?.lowercase()
        ?.takeIf { it.isNotEmpty() } ?: return ImportFileFormat.UNKNOWN
    return when (ext) {
        "epub" -> ImportFileFormat.EPUB
        "pdf" -> ImportFileFormat.PDF
        "txt" -> ImportFileFormat.TXT
        "md", "markdown" -> ImportFileFormat.MARKDOWN
        "docx" -> ImportFileFormat.WORD
        "cbz" -> ImportFileFormat.CBZ
        "zip" -> ImportFileFormat.ZIP
        "cbr" -> ImportFileFormat.CBR
        "rar" -> ImportFileFormat.RAR
        "fb2", "fbz" -> ImportFileFormat.FB2
        "rtf" -> ImportFileFormat.RTF
        "cb7" -> ImportFileFormat.CB7
        "7z" -> ImportFileFormat.SEVEN_Z
        "cbt" -> ImportFileFormat.CBT
        "tar" -> ImportFileFormat.TAR
        "mobi" -> ImportFileFormat.MOBI
        "azw3", "azw" -> ImportFileFormat.AZW3
        else -> ImportFileFormat.UNKNOWN
    }
}
