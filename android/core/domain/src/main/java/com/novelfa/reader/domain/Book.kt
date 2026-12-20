package com.novelfa.reader.domain

import kotlin.math.floor
import kotlin.math.min

/**
 * A library book as the UI layer sees it. Field-for-field identical
 * to the Room [com.novelfa.reader.data.BookEntity], but free of any
 * persistence type: screens, ViewModels and helpers depend on this,
 * never on the entity. Mapping lives in
 * [com.novelfa.reader.data.BookMapping] (data knows both sides;
 * domain must not import data).
 */
data class Book(
    val id: String,
    val title: String,
    val filePath: String,
    val coverPath: String? = null,
    val totalChapters: Int,
    val lastChapterIndex: Int = 0,
    val fontFamily: String = "",
    val fontSize: Int = 18,
    val lineHeight: Double = 0.0,
    val sideMargin: Int = 0,
    val paragraphSpacing: Double = 0.0,
    val dateAdded: String,
    val lastOpenedDate: String? = null,
    val isPrivate: Boolean = false,
    val isFavorite: Boolean = false,
    val collectionName: String? = null,
    /** Original file name from the import picker (for display disambiguation). */
    val originalFileName: String? = null,
    /**
     * Paged-mode text-point anchor ("li:tok") within [lastChapterIndex];
     * null = chapter start. Saved on paged turns (throttled) and restored
     * on reopen / same-chapter reload.
     */
    val lastAnchor: String? = null,
    /**
     * In-place import: the Uri the book was picked from, kept so the
     * reader can re-open the user's own file instead of a copy. Null
     * for copy-imported books and for in-place books picked by path,
     * where [filePath] itself IS the external file.
     */
    val sourceUri: String? = null,
    /**
     * How the book entered the library: "COPY" (the stored file in
     * filesDir/books, the default) or "IN_PLACE" (the user's own file,
     * read where it lives). Stored as a plain string so Room needs no
     * type converter.
     */
    val importMode: String = "COPY",
    /**
     * SHA-256 of the book's content, when known. Null means "not yet
     * known", never "no hash": callers must fall back to hashing the
     * file, exactly as before.
     */
    val contentHash: String? = null,
    /**
     * Explicit five-state reading status (Koma parity):
     * "unread"|"reading"|"completed"|"plan"|"dropped", or ""
     * (default) = automatic, derived from progress by
     * [effectiveReadingStatus]. An explicit value always wins
     * over the derivation, so "plan"/"dropped" survive opening
     * the book until the user changes them.
     */
    val readingStatus: String = "",
    /**
     * Document-bundle ZIP (Ali ArchiveBundle parity): number of
     * readable documents inside the archive when this row is a
     * bundle (>= 2), else 0. A bundle is ONE library item; its
     * inner files open as virtual child books (see
     * data/BundleStore.kt) and never get rows of their own, so
     * search, sort, collections and delete treat the bundle as
     * a single item by construction.
     */
    val bundleCount: Int = 0,
    /**
     * Aggregate bundle progress, 0..100: the mean of the inner
     * files' progress percents, maintained by the repository
     * whenever a child saves progress. Only meaningful when
     * [bundleCount] > 0; the chapter fields of a bundle row
     * count FILES (totalChapters = bundleCount,
     * lastChapterIndex = finished inner files), never chapters.
     */
    val bundleProgress: Int = 0,
    /**
     * Pin-to-top: epoch millis when the user pinned this book,
     * null = not pinned. Pinned books lead every library list
     * (see library pinnedFirst); within the pinned group the
     * active sort still decides, so the timestamp is state,
     * not a sort key.
     */
    val pinnedAt: Long? = null
)

/** True when the user pinned this book to the top of the library. */
private val Book.isPinned: Boolean get() = pinnedAt != null

/** True when this row is a document-bundle ZIP, not a single book. */
val Book.isBundle: Boolean get() = bundleCount > 0

/** Koma five-state reading status. */
enum class ReadingStatus(val key: String) {
    UNREAD("unread"), READING("reading"), COMPLETED("completed"),
    PLAN("plan"), DROPPED("dropped");

    companion object {
        fun fromKey(key: String): ReadingStatus? = entries.firstOrNull { it.key == key }
    }
}

/**
 * The status shown/filtered everywhere: the user's explicit
 * choice when set, else derived — finished → completed,
 * opened → reading, never opened → unread. Derivation is the
 * auto-set: opening a book makes it "reading" and finishing
 * it makes it "completed" with no writes fighting the
 * progress-save paths.
 */
fun effectiveReadingStatus(book: Book): ReadingStatus =
    ReadingStatus.fromKey(book.readingStatus) ?: when {
        isCompleted(book) -> ReadingStatus.COMPLETED
        !book.lastOpenedDate.isNullOrEmpty() -> ReadingStatus.READING
        else -> ReadingStatus.UNREAD
    }

fun progressPercent(book: Book): Double {
    if (book.isBundle) {
        return if (book.lastOpenedDate.isNullOrEmpty()) 0.0
        else book.bundleProgress.coerceIn(0, 100).toDouble()
    }
    if (book.totalChapters <= 0 || book.lastOpenedDate.isNullOrEmpty()) {
        return 0.0
    }
    return min(100.0, (book.lastChapterIndex + 1) * 100.0 / book.totalChapters.toDouble())
}

fun isCompleted(book: Book): Boolean =
    if (book.isBundle) {
        book.bundleProgress >= 100 && !book.lastOpenedDate.isNullOrEmpty()
    } else {
        book.totalChapters > 0 && book.lastChapterIndex + 1 >= book.totalChapters && !book.lastOpenedDate.isNullOrEmpty()
    }

fun isInProgress(book: Book): Boolean =
    !book.lastOpenedDate.isNullOrEmpty() && !isCompleted(book)

fun percentDisplay(book: Book): Int =
    if (isCompleted(book)) 100 else min(99.0, floor(progressPercent(book))).toInt()
