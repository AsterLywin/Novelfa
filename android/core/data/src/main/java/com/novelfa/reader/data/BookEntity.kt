package com.novelfa.reader.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlin.math.floor
import kotlin.math.min

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey val id: String,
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
     * Paged-mode text-point anchor ("li:tok", see rdrCurrentAnchor)
     * within [lastChapterIndex]; null = chapter start. Saved on
     * paged turns (throttled) and restored on reopen / same-chapter
     * reload, so the reader lands on the same sentence even after
     * repagination changes every page boundary.
     */
    val lastAnchor: String? = null,
    /**
     * In-place import (Settings «در جای خود»): the Uri the book was
     * picked from, kept so the reader can re-open the user's own
     * file instead of a copy. Null for copy-imported books (the
     * default) and for in-place books picked by path, where
     * [filePath] itself IS the external file.
     */
    val sourceUri: String? = null,
    /**
     * How the book entered the library: "COPY" (the stored file in
     * filesDir/books, the default for every existing book) or
     * "IN_PLACE" (the user's own file, read where it lives).
     * Stored as a plain string so Room needs no type converter.
     */
    val importMode: String = "COPY",
    /**
     * SHA-256 of the book's content, when known (step 2 of the
     * import-speed work). Copy imports fill it from the copy
     * pass for free; in-place `content://` imports fill it
     * later (background hash job / first open's working-copy
     * build). Null means "not yet known", never "no hash":
     * callers must fall back to hashing the file, exactly as
     * before. Its readers: duplicate detection (answers
     * without re-reading stored books) and record restore.
     */
    val contentHash: String? = null,
    /**
     * Explicit five-state reading status ("unread"|"reading"|
     * "completed"|"plan"|"dropped"); "" = automatic, derived
     * from progress (see domain effectiveReadingStatus).
     */
    val readingStatus: String = "",
    /** Document-bundle ZIP: inner document count (>= 2), else 0.
     *  See domain Book.bundleCount. */
    val bundleCount: Int = 0,
    /** Aggregate bundle progress 0..100 (mean of inner percents). */
    val bundleProgress: Int = 0,
    /** Pin-to-top epoch millis; null = not pinned (see domain Book). */
    val pinnedAt: Long? = null
)

/**
 * True when a stored title is just the internal storage UUID
 * (36-char hex-with-dashes). That happens when a converted book
 * (TXT/Markdown/DOCX/PDF) had no internal title and its parser fell
 * back to the stored file's name, which is "$uuid.<ext>" — the
 * original file name lives in [BookEntity.originalFileName], not in
 * the title. Callers must never show a UUID-like title when a real
 * file name is available.
 */
fun isUuidLikeTitle(s: String): Boolean {
    val t = s.trim().lowercase()
    if (t.length != 36) return false
    return t.matches(Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))
}

fun progressPercent(e: BookEntity): Double {
    if (e.bundleCount > 0) {
        return if (e.lastOpenedDate.isNullOrEmpty()) 0.0
        else e.bundleProgress.coerceIn(0, 100).toDouble()
    }
    if (e.totalChapters <= 0 || e.lastOpenedDate.isNullOrEmpty()) {
        return 0.0
    }
    return min(100.0, (e.lastChapterIndex + 1) * 100.0 / e.totalChapters.toDouble())
}

fun isCompleted(e: BookEntity): Boolean =
    if (e.bundleCount > 0) {
        e.bundleProgress >= 100 && !e.lastOpenedDate.isNullOrEmpty()
    } else {
        e.totalChapters > 0 && e.lastChapterIndex + 1 >= e.totalChapters && !e.lastOpenedDate.isNullOrEmpty()
    }

fun isInProgress(e: BookEntity): Boolean =
    !e.lastOpenedDate.isNullOrEmpty() && !isCompleted(e)

fun percentDisplay(e: BookEntity): Int =
    if (isCompleted(e)) 100 else min(99.0, floor(progressPercent(e))).toInt()
