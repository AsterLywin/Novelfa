package com.novelfa.reader.data

import java.io.File
import java.util.Locale

/**
 * Cache inspector (2026-12-13, Koma's storage manager in
 * Novelfa's form): what the app cache holds, by kind, and a
 * one-tap clear. Everything under cacheDir is regenerable by
 * construction — covers re-extract, nested archives
 * re-materialize, in-place working copies rebuild on next
 * open — so clearing can never lose a book, progress or a
 * setting; the next open of an in-place book simply pays
 * its working-copy rebuild once. Books themselves live in
 * filesDir and are never touched here.
 */
object CacheStorage {

    /** One cache kind and its on-disk size. [key] is stable. */
    data class Category(val key: String, val bytes: Long)

    data class Report(val totalBytes: Long, val categories: List<Category>)

    const val KEY_COVERS = "covers"
    const val KEY_NESTED = "nested"
    const val KEY_IN_PLACE = "in_place"
    const val KEY_TEMP = "temp"
    const val KEY_OTHER = "other"

    // Top-level cacheDir names per kind. Anything not named
    // here falls into KEY_OTHER, so a future cache dir is
    // counted (and cleared) even before it gets its own row.
    private fun categoryOf(topLevelName: String): String = when {
        topLevelName == "covers" ||
            (topLevelName.startsWith("generated_cover_") &&
                topLevelName.endsWith(".png")) -> KEY_COVERS
        topLevelName == "nested-archives" -> KEY_NESTED
        topLevelName == "inplace" -> KEY_IN_PLACE
        topLevelName == "epub_open" || topLevelName == "epub_tmp" ||
            topLevelName == "cover_import" -> KEY_TEMP
        else -> KEY_OTHER
    }

    /** Sizes by kind, largest first; empty kinds omitted. */
    fun report(cacheDir: File): Report {
        val byKey = linkedMapOf<String, Long>()
        var total = 0L
        for (child in cacheDir.listFiles().orEmpty()) {
            val bytes = sizeOf(child)
            if (bytes <= 0L) continue
            val key = categoryOf(child.name)
            byKey[key] = (byKey[key] ?: 0L) + bytes
            total += bytes
        }
        return Report(
            totalBytes = total,
            categories = byKey.entries
                .map { Category(it.key, it.value) }
                .sortedByDescending { it.bytes }
        )
    }

    /**
     * Deletes every child of [cacheDir] (the dir itself
     * stays: Coil and the working-copy builders expect it to
     * exist) and returns the bytes actually freed, measured
     * before/after so a file another component recreated
     * mid-clear is not claimed as freed.
     */
    fun clear(cacheDir: File): Long {
        val before = report(cacheDir).totalBytes
        for (child in cacheDir.listFiles().orEmpty()) {
            deleteRecursively(child)
        }
        val after = report(cacheDir).totalBytes
        return (before - after).coerceAtLeast(0L)
    }

    /**
     * Recursive size that never follows a symlinked dir out
     * of the cache: a link counts as its own (tiny) length,
     * its target is neither measured nor, in [clear], deleted
     * through.
     */
    private fun sizeOf(file: File): Long {
        if (isSymlink(file)) return file.length()
        if (file.isFile) return file.length()
        if (!file.isDirectory) return 0L
        var sum = 0L
        for (child in file.listFiles().orEmpty()) {
            sum += sizeOf(child)
        }
        return sum
    }

    private fun deleteRecursively(file: File) {
        if (!isSymlink(file) && file.isDirectory) {
            for (child in file.listFiles().orEmpty()) {
                deleteRecursively(child)
            }
        }
        runCatching { file.delete() }
    }

    private fun isSymlink(file: File): Boolean = runCatching {
        file.canonicalFile != file.absoluteFile
    }.getOrDefault(false)

    /** "0 B", "512 KB", "12.4 MB", "1.2 GB" — one decimal past KB. */
    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unit = -1
        while (value >= 1024.0 && unit < units.lastIndex) {
            value /= 1024.0
            unit++
        }
        val text = if (value >= 100.0) {
            String.format(Locale.US, "%.0f", value)
        } else {
            String.format(Locale.US, "%.1f", value)
        }
        return "$text ${units[unit]}"
    }
}
