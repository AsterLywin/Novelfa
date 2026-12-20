package com.novelfa.reader.reader

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Book-wide page numbers, ReadEra-style: the reader's position as
 * "page N of M" for the WHOLE book, not just the current chapter.
 *
 * ReadEra's engine lays out the whole book first and slices it into
 * pages, so its total is exact from the open. Novelfa paginates one
 * chapter at a time in the WebView, so a chapter's page count is only
 * known once that chapter has been paginated — the counts are cached
 * per chapter (see ReaderExtrasStore) and the chapters not yet
 * counted are ESTIMATED from their file size, calibrated on the
 * chapters already counted. [exact] is false while any chapter is
 * estimated; the pill shows "~" for the total then, and the estimate
 * sharpens into the exact total as the user reads.
 *
 * Pure Kotlin (no Android dependency) so the math is unit-testable;
 * the reader only reports counts and reads the cached map.
 */
internal data class BookPageNumbers(val page: Int, val total: Int, val exact: Boolean) {
    init {
        require(page >= 1) { "page must be >= 1" }
        require(total >= page) { "total must be >= page" }
    }
}

/**
 * Chapters smaller than this do not calibrate the pages-per-weight
 * ratio: a near-empty chapter (a divider, one paragraph) has almost
 * no text for its one page, so its density would drag the ratio
 * down and every estimate with it. The weight is the chapter's
 * TEXT length in characters when available (file bytes only as a
 * stopgap — markup, repeated inline CSS and image references make
 * bytes a wildly unstable proxy for how much text a chapter holds,
 * which is why the estimated total used to jump as denser chapters
 * got counted while scrolling, 2026-12-13).
 */
private const val MIN_CALIBRATION_BYTES = 800L

/**
 * Pages per byte of chapter file, calibrated on the chapters whose
 * final page count is known. Null when no known chapter is big
 * enough to calibrate on — then no book-wide total can be computed
 * yet and the caller falls back to chapter-local numbers.
 */
internal fun pagesPerByte(counts: Map<Int, Int>, chapterBytes: List<Long>): Double? {
    var pages = 0L
    var bytes = 0L
    for ((chapter, count) in counts) {
        if (chapter < 0 || count <= 0) continue
        val b = chapterBytes.getOrNull(chapter) ?: continue
        if (b < MIN_CALIBRATION_BYTES) continue
        pages += count
        bytes += b
    }
    if (bytes <= 0L || pages <= 0L) return null
    return pages.toDouble() / bytes.toDouble()
}

/**
 * Final page count for one chapter: the cached count when known,
 * else the calibrated estimate (at least 1 page — an empty chapter
 * is still one blank page, and a chapter with no file size to
 * estimate from is one page too).
 */
private fun chapterPageCount(
    counts: Map<Int, Int>,
    chapterBytes: List<Long>,
    chapter: Int,
    ratio: Double,
): Int {
    val known = counts[chapter]
    if (known != null && known > 0) return known
    val bytes = chapterBytes.getOrNull(chapter) ?: 0L
    if (bytes <= 0L) return 1
    return (bytes * ratio).roundToInt().coerceAtLeast(1)
}

/**
 * Book-wide (page, total, exact) for [currentChapterPage] (1-based)
 * inside [currentChapter]. Null when the total cannot be computed
 * yet (no calibration — see [pagesPerByte]).
 *
 * The current page is clamped into its chapter: a live page number
 * from a repagination racing a stale cached count must not push
 * the book position past the book's end.
 */
internal fun bookPageNumbers(
    counts: Map<Int, Int>,
    chapterBytes: List<Long>,
    currentChapter: Int,
    currentChapterPage: Int,
): BookPageNumbers? {
    if (chapterBytes.isEmpty()) return null
    val ratio = pagesPerByte(counts, chapterBytes) ?: return null
    val chapter = currentChapter.coerceIn(0, chapterBytes.size - 1)
    var total = 0
    var before = 0
    for (i in chapterBytes.indices) {
        val n = chapterPageCount(counts, chapterBytes, i, ratio)
        total += n
        if (i < chapter) before += n
    }
    val chapterPages = chapterPageCount(counts, chapterBytes, chapter, ratio)
    val pageInChapter = currentChapterPage.coerceIn(1, chapterPages)
    val exact = chapterBytes.indices.all { counts[it] != null && counts[it]!! > 0 }
    return BookPageNumbers(page = before + pageInChapter, total = total, exact = exact)
}

/**
 * Page inside a chapter at [fraction] of its height (the vertical
 * section fraction): the page whose top the viewport is showing.
 * Fraction 0 is page 1; fraction just under 1 is the last page.
 */
internal fun pageWithinChapter(fraction: Float, chapterPages: Int): Int {
    if (chapterPages <= 1) return 1
    val f = fraction.coerceIn(0f, 0.999f)
    return (f * chapterPages).toInt().coerceIn(0, chapterPages - 1) + 1
}

/**
 * Vertical (continuous) book-wide numbers from per-chapter content
 * HEIGHTS in CSS px, not per-chapter screen counts.
 *
 * Why heights: chapters stitch into one scrolling document with no
 * page break between them, so rounding each chapter up to whole
 * screens (the old model) inflates the total by up to one screen
 * per chapter — a 100-chapter book of 2.1-screen chapters showed
 * ~300 "pages" for 210 real screens (2026-12-13 report: the total
 * was simply wrong, and grew while scrolling as more chapters were
 * counted/stitched). Heights sum fractionally; only the final
 * total is rounded up, once.
 *
 * Heights are also viewport-height independent (they depend on
 * width and layout only), so toggling the reader chrome — which
 * resizes the WebView — cannot reset the measured map or restart
 * the background pass. [viewportHeightPx] only converts the summed
 * height into screens for display.
 *
 * Unmeasured chapters are estimated from text weight, calibrated
 * like [bookPageNumbers]; [exact] is false while any chapter is
 * estimated. Null when nothing can calibrate yet.
 */
internal fun verticalBookPageNumbers(
    heightsPx: Map<Int, Int>,
    chapterWeights: List<Long>,
    currentChapter: Int,
    fractionInChapter: Float,
    viewportHeightPx: Float,
): BookPageNumbers? {
    if (chapterWeights.isEmpty() || viewportHeightPx <= 0f) return null
    // Calibration: measured height per unit of text weight over the
    // chapters big enough to trust (front matter excluded).
    var measuredHeight = 0L
    var measuredWeight = 0L
    for ((chapter, height) in heightsPx) {
        if (chapter < 0 || height <= 0) continue
        val w = chapterWeights.getOrNull(chapter) ?: continue
        if (w < MIN_CALIBRATION_BYTES) continue
        measuredHeight += height
        measuredWeight += w
    }
    if (measuredWeight <= 0L || measuredHeight <= 0L) return null
    val heightPerWeight = measuredHeight.toDouble() / measuredWeight.toDouble()
    fun chapterHeight(i: Int): Double {
        val known = heightsPx[i]
        if (known != null && known > 0) return known.toDouble()
        val w = chapterWeights.getOrNull(i) ?: 0L
        // An unmeasured near-empty chapter still occupies some
        // height (its heading/margins); half a screen is a fairer
        // floor than zero, which would hide it from the total.
        if (w <= 0L) return viewportHeightPx * 0.5
        return (w * heightPerWeight).coerceAtLeast(viewportHeightPx * 0.25)
    }
    val chapter = currentChapter.coerceIn(0, chapterWeights.size - 1)
    var totalHeight = 0.0
    var beforeHeight = 0.0
    for (i in chapterWeights.indices) {
        val h = chapterHeight(i)
        totalHeight += h
        if (i < chapter) beforeHeight += h
    }
    val total = ceil(totalHeight / viewportHeightPx).toInt().coerceAtLeast(1)
    val posHeight = beforeHeight +
        fractionInChapter.coerceIn(0f, 0.999f) * chapterHeight(chapter)
    val page = (floor(posHeight / viewportHeightPx).toInt() + 1).coerceIn(1, total)
    val exact = chapterWeights.indices.all { (heightsPx[it] ?: 0) > 0 }
    return BookPageNumbers(page = page, total = total, exact = exact)
}

/**
 * Whether the measured chapters are a big enough sample to freeze
 * the estimate on (2026-12-14: the estimated total jumped every
 * time the background pass landed a batch, because each batch
 * recalibrated the ratio and replaced estimated chapters with
 * measured ones). The pill now freezes its estimate model once
 * the sample is decent and only switches when every chapter is
 * measured (exact) — one correction instead of a staircase.
 * Decent = at least 5 measured chapters, or measured text weight
 * at least a tenth of the book, or everything measured.
 */
internal fun calibrationSampleReady(
    counts: Map<Int, Int>,
    chapterWeights: List<Long>,
): Boolean {
    if (chapterWeights.isEmpty()) return false
    val measured = counts.filter { (i, v) -> i in chapterWeights.indices && v > 0 }
    if (measured.size >= chapterWeights.size) return true
    if (measured.size >= 5) return true
    val totalWeight = chapterWeights.sum()
    if (totalWeight <= 0L) return measured.isNotEmpty()
    val measuredWeight = measured.keys.sumOf { chapterWeights[it] }
    return measuredWeight * 10 >= totalWeight
}

/**
 * One canonical total for both reading modes (2026-12-16 report:
 * same book showed 943 pages vertical, ~1139 paged). The two
 * models measure different things — vertical sums chapter heights
 * fractionally, paged sums per-chapter page counts (each chapter
 * rounds up, page padding eats height) — and while one map is
 * complete (exact) the other may still be a calibrated estimate
 * inflated by image-heavy, text-light chapters. The user reads
 * one book, so it gets one total: an exact total from either
 * mode wins; while both are estimates the paged model is the
 * canonical one ([preferCurrentTotal] true for paged). The
 * current page is rescaled proportionally so position in the
 * book is preserved across the mode switch.
 */
internal fun canonicalPageNumbers(
    current: BookPageNumbers,
    other: BookPageNumbers?,
    preferCurrentTotal: Boolean,
): BookPageNumbers {
    if (other == null || other.total == current.total) return current
    val canonical = when {
        current.exact -> current
        other.exact -> other
        preferCurrentTotal -> current
        else -> other
    }
    if (canonical === current) return current
    val frac = if (current.total <= 1) 0.0
        else (current.page - 1).toDouble() / (current.total - 1)
    val page = (1 + (frac * (canonical.total - 1)).roundToInt())
        .coerceIn(1, canonical.total)
    return BookPageNumbers(page = page, total = canonical.total, exact = canonical.exact)
}
