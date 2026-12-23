package com.novelfa.reader.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.graphics.ImageDecoder
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.graphics.pdf.PdfRenderer
import android.widget.ImageView
import java.nio.ByteBuffer
import android.os.ParcelFileDescriptor
import com.novelfa.reader.data.SeekableZip
import java.io.ByteArrayInputStream
import java.io.InputStream
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.first
import com.novelfa.reader.parser.CbzBook
import com.novelfa.reader.parser.CbzBook.CbzChapter
import com.novelfa.reader.parser.NestedArchive
import com.novelfa.reader.parser.RarEntry
import com.novelfa.reader.parser.RarNative
import com.novelfa.reader.parser.engine.RarEngine
import com.novelfa.reader.parser.engine.ComicArchiveEngine
import com.novelfa.reader.parser.engine.ComicArchiveEntry
import com.novelfa.reader.parser.engine.SevenZEngine
import com.novelfa.reader.parser.engine.TarEngine
import java.io.Closeable
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import net.lingala.zip4j.ZipFile
import kotlinx.coroutines.Dispatchers

/**
 * Native page-book reader (PDF since 2026-10-29, CBZ/ZIP manhwa
 * since 2026-10-29): the fix for the PDF report, extended to
 * image books on the same engine.
 *
 * Why this exists: the old path converted a PDF to EPUB-like XHTML
 * (hand-rolled PdfParser for text, JPEG pre-renders for scans) and
 * only then showed it in the EPUB WebView. That made first open pay
 * for the WHOLE book, lost the original page layout, and capped
 * scanned books at 1000 pages. The readers compared in the report
 * all do the opposite: a book stays in its own format, import only
 * registers it, and the viewer renders one original page at a time,
 * on demand. CBZ is the same idea with a different container: a
 * CBZ is a ZIP of page images ([CbzBook]), so a manhwa page is
 * decoded from the archive when it is scrolled to, never extracted
 * at import.
 *
 * Shared rules for both formats:
 * - No text extraction, no XHTML, no pre-rendered JPEG files. A page
 *   is rendered only when its list/pager item is composed, so
 *   opening a 500-page book costs one page, not 500.
 * - No 1000-page cap: nothing is pre-rendered or stored, so a long
 *   book is no more expensive to open than a short one. Memory is
 *   bounded by the visible window, not by the book: each page item
 *   owns its bitmap and recycles it when it leaves composition.
 * - One original page is never cut: each item is exactly one page
 *   at its own aspect ratio, fit to the screen width by default.
 *   Zoom re-renders that page at a larger width, it never reflows
 *   text. In vertical mode the strip is ComicScreen's: every page
 *   fills the strip width, one below the other, no horizontal
 *   scroll — zoom and pan live on the page itself (pinch, see
 *   ZoomablePageContainer), one independent zoom per page box.
 *   In paged mode horizontal drag is the page turn at 1x; while
 *   a page is zoomed the drag pans that page only and the pager
 *   is locked, and the zoom resets when the displayed page
 *   changes.
 * - A page that fails to render fails alone (placeholder + retry),
 *   it never kills the book.
 * - Progress reuses the existing book row: lastChapterIndex
 *   IS the page index and totalChapters IS the page
 *   count, so the library progress bar works unchanged. Lazy PDF
 *   import left totalChapters at 0; the first native open fills it
 *   in. CBZ import already knows the count from the archive listing.
 * - Modes follow the GLOBAL reading-mode preference (the same
 *   paged/continuous toggle the EPUB reader uses): paged =
 *   HorizontalPager, one original page per screen, vertical scroll
 *   inside a tall page; continuous = LazyColumn. Tapping the mode
 *   button here changes the same preference the EPUB reader reads.
 *
 * Deliberate limits, stated not hidden:
 * - No text search, selection or annotation yet for native
 *   books. Those need the text layer on top of this viewer
 *   (the FPDFText bridge exists for it); they belong there,
 *   not bolted onto the bitmap path.
 * - XP credit exists for native books (page-based, same
 *   visited + dwell + once rules as the text reader, dual
 *   pairs credited per page shown); a source without text
 *   data credits the 1 XP floor per page.
 * - CBZ chapter folders become a chapter list (see
 *   [CbzBook.chaptersForEntries]): the top bar offers it as a
 *   one-tap jump to a chapter's first page, and a flat archive
 *   (no folders) shows no chapter control at all, reading
 *   exactly as before.
 * - CBR (RAR) is not supported: it needs a RAR decoder.
 * - Password PDFs: import still stores copy-mode PDFs
 *   decrypted (so most PDFs never prompt), but a PDF that
 *   reaches this viewer still encrypted — an in-place or
 *   directly opened file — is NOT a dead end anymore: the
 *   viewer asks for its password here (see PdfiumNativeSource
 *   .needsPassword and the viewer dialog), session-only,
 *   never persisted, exactly like the ZIP password.
 */

/** One page source for the native viewer, PDF or CBZ alike. */
interface NativePageSource : Closeable {
    val pageCount: Int

    /** Chapter list for foldered books; empty for flat books and PDFs. */
    val chapters: List<CbzChapter>
        get() = emptyList()

    /**
     * Renders one page to a fresh bitmap the CALLER owns.
     * [targetWidthPx] is the display slot width (screen width x
     * zoom step): a comic page far wider than its slot is sampled
     * down toward it at decode time, while a page within 1.5x of
     * the slot stays native (the manga clarity rule). A target of
     * 0 or less means exact native pixels — capture/save paths
     * that must not lose resolution pass that; PDF sources have
     * no native size and render at the target as before.
     */
    fun renderPage(index: Int, targetWidthPx: Int): Bitmap

    /**
     * An animated drawable for one page, or null. GIF and
     * animated WebP pages have one: BitmapFactory decodes either
     * to its FIRST frame only, so an animated page needs its own
     * path — decoded with ImageDecoder into an
     * AnimatedImageDrawable that the viewer plays in an ImageView.
     * A STILL WebP returns null: ImageDecoder would hand back a
     * plain BitmapDrawable for it, and taking the drawable path
     * would silently drop crop/resize/sharpen for a still page.
     * The Animatable check is what keeps the two apart. Every
     * other format returns null and renders through [renderPage]
     * as before. Default null, so existing sources keep
     * compiling unchanged.
     */
    fun animatedDrawable(index: Int): Drawable? = null

    /**
     * Whether one page is animated (GIF/WebP). The dual-page
     * pairing needs it without decoding: a split page is two
     * halves of one still image, and an animation cannot be
     * halved that way. Default false; CBZ overrides it from the
     * entry extension, the same check [animatedDrawable] uses.
     */
    fun isAnimatedPage(index: Int): Boolean = false

    /**
     * Native pixel size of one page (width to height), without
     * decoding its pixels — a bounds-only decode. Used to lay
     * out a book's pages at one unified display width. Sources
     * that render at a caller-chosen width (PDF) return null:
     * they have no native size to unify. Default null, so
     * existing sources keep compiling unchanged.
     */
    fun nativePageSize(index: Int): Pair<Int, Int>? = null

    /**
     * The already-known size of one page, from the source's
     * page-size cache, or null when it has not been probed yet.
     * Never probes: this is the synchronous read a page item
     * makes on first composition so a prefetched (or revisited)
     * page lays out at its real height in the FIRST frame,
     * with no 200dp placeholder flash. Default null (no cache).
     */
    fun cachedPageSize(index: Int): Pair<Int, Int>? = null

    /**
     * Whether probing one page's size ahead of need is cheap
     * enough for the viewer's prefetch window. A ZIP entry's
     * bounds decode reads only the image header and a PDFium
     * size query only parses the page, so both are cheap. A
     * RAR entry, an AVIF page and a nested-container page are
     * NOT: their size probe extracts the whole entry (or
     * materializes the inner archive), so prefetching them
     * would extract pages the user may never reach and hold
     * the source lock against real renders. Those pages are
     * still probed on demand by their own item and cached
     * then. Default false: a source opts in only where the
     * probe is header-only.
     */
    fun pageSizeProbeCheap(index: Int): Boolean = false

    /**
     * A small thumbnail of one page (about [targetWidthPx]
     * wide, height capped at 1200px), for the scrub preview and
     * the page-overview grid. Cheap by construction: a sampled
     * decode, never the full pipeline (no crop/sharpen/filters)
     * — a thumbnail that decoded a page per scrub step would
     * stall the slider, and a grid of full pages would OOM.
     * Default null (no thumbnail); sources override it.
     */
    fun thumbnail(index: Int, targetWidthPx: Int): Bitmap? = null

    /**
     * Cached thumbnail acquire: the returned bitmap is owned by
     * the source's bounded thumbnail cache and must be handed
     * back through [releaseThumbnail], never recycled by the
     * caller. [isStale] is checked before any decode starts, so
     * a scrub that already moved on cancels its queued render
     * instead of decoding a page nobody is looking at. Default:
     * no cache — a plain [thumbnail] the caller releases by
     * recycling (see [releaseThumbnail]).
     */
    fun acquireThumbnail(
        index: Int,
        targetWidthPx: Int,
        isStale: () -> Boolean = { false }
    ): Bitmap? = if (isStale()) null else thumbnail(index, targetWidthPx)

    /** Hands an [acquireThumbnail] bitmap back to its owner. */
    fun releaseThumbnail(bitmap: Bitmap) {
        if (!bitmap.isRecycled) bitmap.recycle()
    }

    /**
     * Page-size prefetch with a stale check: when [isStale] is
     * true by the time the probe would run, it is skipped
     * entirely instead of queueing ahead of visible work.
     * Default probes through [nativePageSize] after the check.
     */
    fun nativePageSizePrefetch(
        index: Int,
        isStale: () -> Boolean
    ): Pair<Int, Int>? =
        if (isStale()) null else nativePageSize(index)

    /**
     * Word count of one page, for native XP credit only.
     * Default 0: a source without text data still credits the
     * 1 XP floor per page. PDFium overrides it from the
     * FPDFText bridge when the native library is present.
     */
    fun pageWords(index: Int): Int = 0
}

/**
 * Per-source cache of probed page sizes (2026-12-13, after
 * Koma's dimension prefetch). A page's native size never
 * changes while its book is open, so a successful probe is
 * kept for the source's whole life: scrolling back to a page,
 * the dual-pair builder and the scrub/overview paths then
 * read the size instead of re-opening the entry — for RAR
 * and AVIF pages that re-open extracted the whole entry
 * again on every revisit. Failures are NOT cached: a null
 * probe can be transient (a nested archive not yet
 * materialized, a locked entry), and caching it would pin
 * the page to the 200dp placeholder for the whole session.
 * Bounded by the book's page count, two ints per page.
 */
internal class PageSizeCache {
    private val sizes = ConcurrentHashMap<Int, Pair<Int, Int>>()

    fun get(index: Int): Pair<Int, Int>? = sizes[index]

    fun put(index: Int, size: Pair<Int, Int>) {
        if (size.first > 0 && size.second > 0) sizes[index] = size
    }

    val size: Int get() = sizes.size
}

/**
 * Bounded LRU cache of page thumbnails, owned by one page
 * source (scrub preview, thumbnail drawer, overview grid).
 * Thumbnails used to decode on every cell composition and
 * recycle on dispose, so scrolling the drawer/grid back and
 * forth re-decoded the same pages endlessly — for PDF each
 * re-decode also queued on the Pdfium gate ahead of the
 * visible page. Now a cell acquires the cached bitmap and
 * releases it on dispose; eviction is by entry count AND
 * total bytes, least-recently-used first.
 *
 * Ownership is reference-counted: a bitmap a cell is still
 * drawing is never recycled under it. Evicting (or closing)
 * a referenced entry only unlinks it; the pixels are freed
 * when the last release lands. All entry points are
 * synchronized — acquires happen on IO, releases on the main
 * thread.
 */
internal class ThumbnailCache(
    private val maxEntries: Int = 48,
    private val maxBytes: Long = 24L * 1024 * 1024
) {
    private class Entry(val bitmap: Bitmap) {
        var refs: Int = 0
        var unlinked: Boolean = false
        // Captured at put time: byteCount of a recycled bitmap
        // is not a reliable accounting source afterwards.
        val bytes: Long =
            if (bitmap.isRecycled) 0L else bitmap.byteCount.toLong()
    }

    // Access-ordered: eldest = least recently acquired.
    private val entries =
        LinkedHashMap<Pair<Int, Int>, Entry>(16, 0.75f, true)
    private var totalBytes: Long = 0
    private var closed: Boolean = false

    private fun bytesOf(bitmap: Bitmap): Long =
        if (bitmap.isRecycled) 0L else bitmap.byteCount.toLong()

    /** Cached bitmap for [page] at [targetWidthPx], refcounted. */
    @Synchronized
    fun acquire(page: Int, targetWidthPx: Int): Bitmap? {
        if (closed) return null
        val entry = entries[page to targetWidthPx] ?: return null
        if (entry.bitmap.isRecycled) {
            entries.remove(page to targetWidthPx)
            totalBytes -= entry.bytes
            return null
        }
        entry.refs++
        return entry.bitmap
    }

    /**
     * Puts a freshly decoded [bitmap] in the cache and returns
     * it refcounted for the caller, or returns it uncached
     * (still refcounted through a detached entry the release
     * path frees) when it alone exceeds the byte budget or the
     * cache is closed. A racing decode of the same page wins
     * the slot; the loser is recycled and the winner returned.
     */
    @Synchronized
    fun put(page: Int, targetWidthPx: Int, bitmap: Bitmap): Bitmap {
        val key = page to targetWidthPx
        val existing = entries[key]
        if (existing != null && !existing.bitmap.isRecycled) {
            if (existing.bitmap !== bitmap && !bitmap.isRecycled) {
                bitmap.recycle()
            }
            existing.refs++
            return existing.bitmap
        }
        if (existing != null) {
            entries.remove(key)
            totalBytes -= existing.bytes
        }
        val entry = Entry(bitmap)
        entry.refs = 1
        if (closed || bytesOf(bitmap) > maxBytes) {
            // Detached: release() frees it, nothing retains it.
            entry.unlinked = true
            detached[bitmap] = entry
            return bitmap
        }
        entries[key] = entry
        totalBytes += entry.bytes
        evictLocked()
        return bitmap
    }

    // Entries unlinked while still referenced (evicted or
    // closed under a live cell), freed on their last release.
    // Identity-keyed: Bitmap does not override equals.
    private val detached = HashMap<Bitmap, Entry>()

    private fun evictLocked() {
        val it = entries.entries.iterator()
        while ((entries.size > maxEntries || totalBytes > maxBytes) &&
            it.hasNext()
        ) {
            val eldest = it.next()
            // Never evict the entry just put if it is the only
            // one left; the byte check in put() already bounds it.
            if (entries.size == 1) break
            it.remove()
            totalBytes -= eldest.value.bytes
            unlinkLocked(eldest.value)
        }
    }

    private fun unlinkLocked(entry: Entry) {
        entry.unlinked = true
        if (entry.refs <= 0) {
            if (!entry.bitmap.isRecycled) entry.bitmap.recycle()
        } else {
            detached[entry.bitmap] = entry
        }
    }

    /** Releases one [acquire]/[put] reference. */
    @Synchronized
    fun release(bitmap: Bitmap) {
        val entry = entries.values.firstOrNull { it.bitmap === bitmap }
            ?: detached[bitmap]
        if (entry == null) {
            // Not ours (a default-path thumbnail): caller-owned.
            if (!bitmap.isRecycled) bitmap.recycle()
            return
        }
        entry.refs--
        if (entry.refs <= 0 && entry.unlinked) {
            detached.remove(bitmap)
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    /** Frees every unreferenced thumbnail; referenced ones free on release. */
    @Synchronized
    fun close() {
        if (closed) return
        closed = true
        val all = entries.values.toList()
        entries.clear()
        totalBytes = 0
        all.forEach { unlinkLocked(it) }
    }
}

/**
 * Power-of-two decode sample for a comic page of effective
 * (post-EXIF) size [effWidth] x [effHeight] shown in a slot
 * [targetWidthPx] wide. The manga clarity rule: a page within
 * 1.5x of its slot decodes native (sample 1) — sampling it
 * would throw away detail the GPU downscale keeps. A far
 * wider page samples down while the decoded width stays at
 * or above the slot, so the display never upscales and pinch
 * zoom still has real pixels, but a 4000px page in a 1080px
 * slot no longer decodes (and holds) all 4000px. The safety
 * ceiling (8192 x 16384) always applies, target or not;
 * target <= 0 is the exact-native capture/save path.
 */
internal fun comicDecodeSample(
    effWidth: Int,
    effHeight: Int,
    targetWidthPx: Int
): Int {
    var sample = 1
    if (targetWidthPx > 0 && effWidth.toLong() * 2 > targetWidthPx.toLong() * 3) {
        while (effWidth / (sample * 2) >= targetWidthPx) {
            sample *= 2
        }
    }
    while (effWidth / sample > 8192 || effHeight / sample > 16384) {
        sample *= 2
    }
    return sample
}

/**
 * True when [bytes] are an ANIMATED WebP, from the container
 * header alone: a VP8X chunk whose feature flags carry the
 * animation bit (0x02), or an ANIM chunk. A still WebP
 * answers false without any pixel decode, so the viewer never
 * pays an ImageDecoder decode just to learn a page does not
 * animate (the old double decode: drawable attempt discarded,
 * then BitmapFactory decoded the same page again). Anything
 * unparseable answers false — the bitmap path then decides.
 */
private fun isAnimatedWebP(bytes: ByteArray): Boolean {
    if (bytes.size < 21) return false
    fun ascii(at: Int, len: Int): String =
        String(bytes, at, len, Charsets.US_ASCII)
    if (ascii(0, 4) != "RIFF" || ascii(8, 4) != "WEBP") return false
    var at = 12
    while (at + 8 <= bytes.size) {
        val type = ascii(at, 4)
        val size = (bytes[at + 4].toInt() and 0xFF) or
            ((bytes[at + 5].toInt() and 0xFF) shl 8) or
            ((bytes[at + 6].toInt() and 0xFF) shl 16) or
            ((bytes[at + 7].toInt() and 0xFF) shl 24)
        if (size < 0) return false
        when (type) {
            "ANIM" -> return true
            "VP8X" -> {
                // First payload byte is the feature flags;
                // bit 0x02 = animation. A VP8X without it is
                // a still image with alpha/ICC/EXIF only.
                if (size >= 1 && at + 8 < bytes.size &&
                    (bytes[at + 8].toInt() and 0x02) != 0
                ) {
                    return true
                }
            }
            // Image data chunks come after any ANIM in an
            // animated file; reaching one means still.
            "VP8 ", "VP8L" -> return false
        }
        // Chunks are word-aligned: odd sizes carry a pad byte.
        at += 8 + size + (size and 1)
    }
    return false
}

/**
 * The viewer's page-size prefetch window around [center]:
 * up to [ahead] pages forward and [behind] pages back,
 * nearest first with the forward page winning each distance
 * (reading direction is where the next placeholder would
 * flash). The center itself is excluded — its own item
 * probes it on demand. Pure and clamped to the book, so it
 * is unit-testable without a source.
 */
internal fun pageSizePrefetchWindow(
    center: Int,
    pageCount: Int,
    ahead: Int = 12,
    behind: Int = 4
): List<Int> {
    if (pageCount <= 0) return emptyList()
    val window = ArrayList<Int>(ahead + behind)
    for (distance in 1..maxOf(ahead, behind)) {
        if (distance <= ahead) {
            val page = center + distance
            if (page in 0 until pageCount) window.add(page)
        }
        if (distance <= behind) {
            val page = center - distance
            if (page in 0 until pageCount) window.add(page)
        }
    }
    return window
}

internal class PdfNativeRenderer(pdfFile: File) : NativePageSource {
    private val lock = Any()
    private val pfd: ParcelFileDescriptor =
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer: PdfRenderer = PdfRenderer(pfd)

    override val pageCount: Int
        get() = renderer.pageCount

    /**
     * Renders one page to a fresh bitmap the CALLER owns (and must
     * recycle). PdfRenderer is single-threaded, so every render is
     * serialized on [lock]; callers must call from Dispatchers.IO,
     * never from the main thread. Height is capped at 8192px with
     * the width scaled down to match, so an absurdly tall page
     * cannot allocate an unbounded bitmap.
     */
    override fun renderPage(index: Int, targetWidthPx: Int): Bitmap {
        synchronized(lock) {
            if (index < 0 || index >= renderer.pageCount) {
                throw IndexOutOfBoundsException("PDF page $index out of range")
            }
            renderer.openPage(index).use { page ->
                var width = targetWidthPx.coerceAtLeast(1)
                var height = (page.height * (width.toFloat() / page.width.toFloat()))
                    .toInt().coerceAtLeast(1)
                if (height > MAX_RENDER_HEIGHT) {
                    val shrink = MAX_RENDER_HEIGHT.toFloat() / height.toFloat()
                    height = MAX_RENDER_HEIGHT
                    width = (width * shrink).toInt().coerceAtLeast(1)
                }
                val bitmap = Bitmap.createBitmap(
                    width, height, Bitmap.Config.ARGB_8888
                )
                try {
                    page.render(
                        bitmap, null, null,
                        PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                    )
                } catch (e: Exception) {
                    bitmap.recycle()
                    throw e
                }
                return bitmap
            }
        }
    }

    override fun thumbnail(index: Int, targetWidthPx: Int): Bitmap? {
        // PdfRenderer renders at the requested width, so a
        // small request IS a cheap thumbnail — no sampling
        // dance needed (unlike CBZ, which decodes pixels).
        return runCatching { renderPage(index, targetWidthPx) }.getOrNull()
    }

    override fun close() {
        synchronized(lock) {
            runCatching { renderer.close() }
            runCatching { pfd.close() }
        }
    }

    companion object {
        private const val MAX_RENDER_HEIGHT = 8192
    }
}

/**
 * CBZ/ZIP page source: decodes one archive image on demand in
 * FULL colour — no 16-bit colour quantisation, and no sampling
 * down to the screen width for a page within 1.5x of its slot
 * (the manga clarity rule; far wider pages sample toward the
 * slot, see renderPage). Pages are allowed up to 16384px tall / 8192px
 * wide before sampling down — a tall strip must stay readable,
 * not be shrunk to a thumbnail by a PDF-sized cap. Sampling is
 * a power of two (the decoder's efficient path).
 *
 * Colour: ARGB_8888 first (the image's own depth). RGB_565 is
 * only the fallback for a decoder refusing a config (WebP in
 * particular used to return null for 565) or an out-of-memory
 * on a giant page — never the happy path, because 565's
 * banding on gradients is plainly visible on manhwa art.
 *
 * Backend: zip4j (Apache-2.0, GPL-compatible), not
 * java.util.zip — the JDK reader cannot decrypt, so a
 * password-protected archive used to fail every page with a
 * corrupt-image error. zip4j reads plain archives exactly the
 * same way and additionally decrypts (traditional ZipCrypto
 * and AES) when a password is supplied. Entry NAMES still come
 * from [CbzBook.imageEntryNames]: ZIP encrypts file data, not
 * the central directory, so names list fine without a password.
 * Second backend (step 5): [SeekableZip] for in-place
 * `content://` archives — pages stream from the provider's
 * descriptor with no working copy. It serves only unencrypted
 * STORED/DEFLATED entries; anything else falls back to the
 * zip4j backend over a resolved working copy.
 */
/**
 * Entry backend for the comic viewer. zip4j is the default (it
 * decrypts password-protected archives); [SeekableZip] is the
 * in-place `content://` backend (step 5: pages stream from the
 * provider's descriptor with no working copy). Both serve the
 * same calls, so the decode pipeline below never learns which
 * one it is reading from. The file-backed store falls back to
 * [CbzBook.openEntryStream] when zip4j refuses an archive (one
 * entry with an unusual compression method makes zip4j fail the
 * whole header read), so the good pages of such an archive
 * still decode and only the one page fails.
 */
interface CbzEntryStore : Closeable {
    fun openEntry(name: String): InputStream?
    fun firstEncryptedName(): String?
}

class ZipFileStore(
    private val zipFile: File,
    password: CharArray?
) : CbzEntryStore {
    private val zip = ZipFile(zipFile).apply {
        if (password != null) setPassword(password)
    }

    override fun openEntry(name: String): InputStream? {
        // BUG FIX (imported CBZ/ZIP with chapter-per-archive
        // packing fails to render): a book whose pages are packed
        // as nested archives (e.g. "ch01.zip/ch01/001.jpg" — a
        // ZIP of per-chapter ZIPs, supported by CbzBook/NestedArchive
        // for the natural "one archive per chapter" packing some
        // scan groups use) opened fine when read directly in place
        // (SeekableEntryStore.openEntry below correctly detects
        // NestedArchive.isVirtualPath(name) and resolves through
        // NestedArchive), but the SAME file imported into the
        // library (the normal in-app import, which stores a copy
        // and reads it back through THIS store) rendered as a
        // blank/broken comic: every page name here is a virtual
        // path like "ch01.zip/ch01/001.jpg", which does not exist
        // as a literal entry in the outer archive's central
        // directory, so both the zip4j lookup above and the plain
        // CbzBook.openEntryStream fallback always returned null for
        // every single page. The importer's own CBZ validation
        // loop never caught this either (CbzBook.entryMethod()
        // also only looks up literal names, so it silently skips
        // virtual-path entries as "cannot determine method" rather
        // than failing the import), so the broken book imported
        // without any warning. Nested virtual paths must be
        // resolved the same way SeekableEntryStore already does,
        // through NestedArchive, before falling back to a literal
        // lookup for ordinary (non-nested) entries.
        if (com.novelfa.reader.parser.NestedArchive.isVirtualPath(name)) {
            return runCatching {
                com.novelfa.reader.parser.NestedArchive.openPage(
                    zipFile, name, com.novelfa.reader.parser.NestedArchive.defaultCacheDir()
                )
            }.getOrNull()
        }
        // zip4j first: it alone decrypts password-protected
        // archives. But its header read throws for the whole
        // archive when any entry uses an unusual compression
        // method — then the tolerant reader serves the good
        // pages (STORED/DEFLATED) one by one instead of failing
        // every page of the book.
        val viaZip4j = runCatching {
            val header = zip.fileHeaders.firstOrNull { it.fileName == name }
                ?: return@runCatching null
            zip.getInputStream(header)
        }.getOrNull()
        if (viaZip4j != null) return viaZip4j
        return runCatching { CbzBook.openEntryStream(zipFile, name) }.getOrNull()
    }

    override fun firstEncryptedName(): String? =
        runCatching {
            zip.fileHeaders.firstOrNull { it.isEncrypted }?.fileName
        }.getOrNull()

    override fun close() {
        // No-op on purpose: zip4j parses the central directory
        // at construction (its handle is closed after parsing)
        // and opens a fresh handle per stream, so there is no
        // persistent handle to close — unlike java.util.zip.
    }
}

internal class SeekableEntryStore(
    private val seekable: SeekableZip,
    private val cacheDir: File,
    private val sourceKey: String
) : CbzEntryStore {
    override fun openEntry(name: String): InputStream? =
        runCatching {
            if (NestedArchive.isVirtualPath(name)) {
                seekable.openNestedEntry(name, cacheDir, sourceKey)
            } else {
                seekable.openEntry(name)
            }
        }.getOrNull()

    // The caller only builds this store when the archive has no
    // encrypted entries (they need zip4j), so this is constant.
    override fun firstEncryptedName(): String? = null

    override fun close() {
        // No-op on purpose: the route owns the provider
        // descriptor (it may build several sources over one
        // descriptor), so a source must never close it out
        // from under its siblings. PdfReaderRoute closes the
        // descriptor when the viewer leaves.
    }
}

class CbzNativeSource(
    private val store: CbzEntryStore,
    private val entries: List<String>
) : NativePageSource {
    constructor(zipFile: File, password: CharArray?) : this(
        ZipFileStore(zipFile, password),
        CbzBook.imageEntryNames(zipFile)
    )

    constructor(seekable: SeekableZip, cacheDir: File, sourceKey: String) : this(
        SeekableEntryStore(seekable, cacheDir, sourceKey),
        seekable.nestedImageEntryNames(cacheDir, sourceKey)
    )

    private val lock = Any()

    // Probed page sizes, kept for the source's life (see
    // PageSizeCache): a revisit reads the size from here
    // instead of re-opening the entry — on RAR/AVIF that
    // re-open was a full entry extraction per revisit.
    private val pageSizeCache = PageSizeCache()

    // Bounded thumbnail LRU (see ThumbnailCache): drawer/grid
    // cells acquire/release instead of re-decoding per compose.
    private val thumbCache = ThumbnailCache()

    // Last entry's compressed bytes, shared between the calls
    // one page makes back to back: animated check -> render,
    // and the two halves of a split wide page (separate pager
    // items rendering the same entry). Without it each of
    // those re-opened and re-inflated the entry. One entry,
    // size-capped; bytes are immutable once read.
    private var lastEntryIndex: Int = -1
    private var lastEntryBytes: ByteArray? = null

    private fun entryBytes(index: Int): ByteArray? {
        synchronized(lock) {
            if (index == lastEntryIndex) {
                lastEntryBytes?.let { return it }
            }
            val bytes = runCatching {
                store.openEntry(entries[index])?.use {
                    readBounded(it, MAX_ENTRY_BYTES)
                }
            }.getOrNull()
            if (bytes != null && bytes.size <= MAX_CACHED_ENTRY_BYTES) {
                lastEntryIndex = index
                lastEntryBytes = bytes
            } else {
                lastEntryIndex = -1
                lastEntryBytes = null
            }
            return bytes
        }
    }

    // Last decoded LANDSCAPE page, kept so the second half of
    // a split wide page copies pixels instead of decoding the
    // same image again (the halves are separate pager items,
    // composed together by the beyond-viewport window).
    // Landscape-only and pixel-capped: portrait/strip pages
    // never pay the copy or the retention. The cached bitmap
    // is never handed out — callers get a copy they own, so
    // their recycle can never free the shared decode.
    private val decodedLock = Any()
    // In-flight decodes by (page, target): the two halves of
    // a split page compose together and render in parallel,
    // so without this both miss the decoded cache above and
    // decode the same image twice anyway. The second caller
    // waits for the first, then copies its decode; if the
    // first failed (or was portrait, hence uncached), the
    // waiter falls through to its own decode.
    private val inFlightDecodes =
        HashMap<Pair<Int, Int>, java.util.concurrent.CountDownLatch>()
    private var lastDecodedIndex: Int = -1
    private var lastDecodedTarget: Int = 0
    private var lastDecoded: Bitmap? = null

    private fun decodedCopy(index: Int, targetWidthPx: Int): Bitmap? {
        synchronized(decodedLock) {
            val cached = lastDecoded ?: return null
            if (index != lastDecodedIndex ||
                targetWidthPx != lastDecodedTarget ||
                cached.isRecycled
            ) {
                return null
            }
            return runCatching {
                cached.copy(cached.config ?: Bitmap.Config.ARGB_8888, false)
            }.getOrNull()
        }
    }

    private fun rememberDecoded(index: Int, targetWidthPx: Int, bitmap: Bitmap) {
        if (bitmap.width <= bitmap.height) return
        if (bitmap.width.toLong() * bitmap.height > MAX_SHARED_DECODE_PIXELS) {
            return
        }
        val copy = runCatching {
            bitmap.copy(bitmap.config ?: Bitmap.Config.ARGB_8888, false)
        }.getOrNull() ?: return
        synchronized(decodedLock) {
            val old = lastDecoded
            lastDecodedIndex = index
            lastDecodedTarget = targetWidthPx
            lastDecoded = copy
            if (old != null && old !== copy && !old.isRecycled) {
                old.recycle()
            }
        }
    }

    // AVIF pages (native libavif engine, see AvifDecoder): the
    // BitmapFactory path cannot decode them on any API level —
    // platform AVIF exists only from API 31 and the app's minSdk
    // is 29 — so AVIF entries take their own branch in all three
    // decode functions below, reading the entry bytes once and
    // letting the engine validate (extension alone is not proof:
    // a misnamed file must fail the page, not crash it).
    private fun isAvifEntry(name: String): Boolean =
        name.endsWith(".avif", ignoreCase = true)

    private fun avifBytes(name: String): ByteArray? =
        runCatching {
            store.openEntry(name)?.use { readBounded(it, MAX_ENTRY_BYTES) }
        }.getOrNull()

    /**
     * Validates the password by fully reading the first
     * encrypted entry: zip4j verifies an AES password only once
     * the entry is fully read (the auth code sits at the end),
     * so a partial read cannot validate it. Unencrypted
     * archives always pass. Called on IO by the viewer before
     * the source is shown, so a wrong password asks again
     * instead of failing every page.
     */
    fun probePassword(): Boolean {
        synchronized(lock) {
            val encrypted = store.firstEncryptedName() ?: return true
            // Stream-discard, never store: the auth code sits at
            // the end, so the whole entry must be read, but a
            // legit first entry can exceed the 64 MB decode cap
            // (MAX_ENTRY_BYTES) — bounding the probe by it made
            // a CORRECT password fail and loop the prompt. No
            // total byte cap here: memory stays at one buffer,
            // and the read cost is inherent to validating (the
            // pre-patch code read it all into RAM). Any cap
            // would just move the prompt-loop threshold.
            return runCatching {
                val stream = store.openEntry(encrypted)
                    ?: return@runCatching false
                stream.use { drainFully(it) }
            }.getOrDefault(false)
        }
    }

    override val pageCount: Int
        get() = entries.size

    override val chapters: List<CbzChapter> =
        CbzBook.chaptersForEntries(entries)

    override fun cachedPageSize(index: Int): Pair<Int, Int>? =
        pageSizeCache.get(index)

    override fun pageSizeProbeCheap(index: Int): Boolean {
        if (index < 0 || index >= entries.size) return false
        // Header-only probes only (see the interface doc): a
        // RAR store extracts the whole entry per probe, an
        // AVIF probe reads the whole entry bytes, and a
        // nested-container page materializes its inner
        // archive on first open. A plain ZIP entry's bounds
        // decode stops at the image header, so it prefetches.
        if (store is RarEntryStore) return false
        // A solid 7z probe decompresses its whole block; TAR
        // reads the whole entry too. Never prefetch either.
        if (store is ComicArchiveEntryStore) return false
        val name = entries[index]
        return !isAvifEntry(name) &&
            !NestedArchive.isVirtualPath(name) &&
            !NestedArchive.isContainerPath(name)
    }

    override fun nativePageSize(index: Int): Pair<Int, Int>? {
        pageSizeCache.get(index)?.let { return it }
        synchronized(lock) {
            // Re-check under the lock: a concurrent probe of
            // the same page (item + prefetch) serialized on
            // this lock, and the loser must not probe again.
            pageSizeCache.get(index)?.let { return it }
            if (index < 0 || index >= entries.size) return null
            val size = if (isAvifEntry(entries[index])) {
                val bytes = avifBytes(entries[index]) ?: return null
                AvifDecoder.decodeBounds(bytes)
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                runCatching {
                    store.openEntry(entries[index])?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, bounds)
                    }
                }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    null
                } else {
                    // Display size, not file size: a 90/270 EXIF
                    // rotation swaps width and height, and the
                    // dual-page split decision (landscape or
                    // not) must see the rotated shape, not the
                    // stored one.
                    val degrees = exifDegrees(entries[index])
                    if (degrees == 90 || degrees == 270) {
                        bounds.outHeight to bounds.outWidth
                    } else {
                        bounds.outWidth to bounds.outHeight
                    }
                }
            }
            if (size != null) pageSizeCache.put(index, size)
            return size
        }
    }

    override fun isAnimatedPage(index: Int): Boolean {
        if (index < 0 || index >= entries.size) return false
        val name = entries[index]
        return name.endsWith(".gif", ignoreCase = true) ||
            name.endsWith(".webp", ignoreCase = true)
    }

    override fun animatedDrawable(index: Int): Drawable? {
        if (index < 0 || index >= entries.size) return null
        if (!isAnimatedPage(index)) return null
        // Bytes are read under the store lock (entryBytes) and
        // decoded OUTSIDE it: holding the lock across an
        // ImageDecoder decode queued every other page's entry
        // read behind this animation.
        val bytes = entryBytes(index) ?: return null
        // Still WebP: the header check answers without decoding
        // a single pixel. The old path ImageDecoder-decoded
        // every WebP page, discarded the still result, and
        // then BitmapFactory-decoded the same page again —
        // two full decodes for the common manhwa format.
        val name = entries[index]
        if (name.endsWith(".webp", ignoreCase = true) &&
            !isAnimatedWebP(bytes)
        ) {
            return null
        }
        return runCatching {
            ImageDecoder.decodeDrawable(
                ImageDecoder.createSource(ByteBuffer.wrap(bytes))
            )
        }.getOrNull()?.takeIf { it is Animatable }
    }

    /**
     * EXIF rotation for one entry, in degrees (0/90/180/270).
     * ComicScreen honours EXIF orientation in its tile decoder;
     * without it a sideways camera photo in a CBZ shows
     * sideways. Any failure (not a JPEG, no EXIF, truncated
     * header) means upright — a bad header must never fail the
     * page. Each call needs its own stream: a consumed stream
     * cannot be read twice.
     */
    private fun exifDegrees(name: String): Int {
        return runCatching {
            store.openEntry(name)?.use { stream ->
                ExifRotation.degreesFromStream(stream)
            } ?: 0
        }.getOrDefault(0)
    }

    /**
     * Centre-crops a thumbnail bitmap to at most 2:1
     * height:width (the drawer cell is 64x96dp, overview
     * ~0.7 aspect, scrub fits) and recycles the original
     * when it actually crops. Tall strips keep their full
     * decoded width this way instead of being sampled down
     * to a height cap.
     */
    private fun cropThumbCentre(bitmap: Bitmap): Bitmap {
        val maxH = bitmap.width * 2
        if (bitmap.height <= maxH) return bitmap
        val top = (bitmap.height - maxH) / 2
        val cropped = runCatching {
            Bitmap.createBitmap(bitmap, 0, top, bitmap.width, maxH)
        }.getOrNull() ?: return bitmap
        if (cropped !== bitmap) bitmap.recycle()
        return cropped
    }

    override fun thumbnail(index: Int, targetWidthPx: Int): Bitmap? =
        decodeThumbnail(index, targetWidthPx) { false }

    override fun acquireThumbnail(
        index: Int,
        targetWidthPx: Int,
        isStale: () -> Boolean
    ): Bitmap? {
        thumbCache.acquire(index, targetWidthPx)?.let { return it }
        if (isStale()) return null
        val decoded = decodeThumbnail(index, targetWidthPx, isStale)
            ?: return null
        // Even when the scrub moved on mid-decode, the finished
        // thumbnail goes into the cache (bounded, LRU) instead
        // of being thrown away — scrolling back hits it. The
        // caller's release balances the reference put() took.
        return thumbCache.put(index, targetWidthPx, decoded)
    }

    override fun releaseThumbnail(bitmap: Bitmap) {
        thumbCache.release(bitmap)
    }

    /**
     * One thumbnail decode from the entry bytes, OUTSIDE the
     * store lock: the old version held [lock] for the whole
     * decode and re-opened the entry up to four times (bounds,
     * region, fallback, EXIF — each a fresh inflate), queueing
     * the visible page's entry read behind every drawer cell.
     * Now the bytes are read once under the lock (shared with
     * a render of the same page) and every step decodes from
     * memory in parallel. [isStale] is checked before the
     * expensive decode so a scrubbed-past cell cancels.
     */
    private fun decodeThumbnail(
        index: Int,
        targetWidthPx: Int,
        isStale: () -> Boolean
    ): Bitmap? {
        if (index < 0 || index >= entries.size) return null
        if (isStale()) return null
        val bytes = entryBytes(index) ?: return null
        if (isStale()) return null
        if (isAvifEntry(entries[index])) {
            val decoded = AvifDecoder.decode(bytes) ?: return null
            // Scale by WIDTH only, then crop the centre
            // slice (see sampled path below): scaling a
            // tall strip to a height cap shrinks its width
            // to ~50px and the drawer upscales it blurry.
            // libavif has no sampled decode, so the full
            // frame decodes first and scales down here.
            // Crop first so resizeBox never resamples a
            // full tall strip just to throw most away.
            val cropped = cropThumbCentre(decoded)
            val scale = minOf(
                1.0, targetWidthPx * 2.0 / cropped.width
            )
            if (scale >= 1.0) return cropped
            val tw = (cropped.width * scale).toInt().coerceAtLeast(1)
            val th = (cropped.height * scale).toInt().coerceAtLeast(1)
            val scaled = resizeBox(cropped, tw, th)
            if (scaled !== cropped) cropped.recycle()
            return scaled
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        if (isStale()) return null
        // Sample by WIDTH only (within 2x of target, so
        // the thumbnail stays crisp at drawer size). The
        // old height cap (1200px) was the blur bug: a
        // 900x16000 manhwa strip sampled x16 to fit the
        // cap, leaving a 56px-wide bitmap that the 64dp
        // drawer cell upscaled ~3x (reported 2026-12-15,
        // Koma sharp / Novelfa blurry). Tall pages instead
        // decode only their centre slice — the part
        // ContentScale.Crop would show anyway — via
        // BitmapRegionDecoder, so no giant bitmap ever
        // materialises; formats without region decode
        // fall back to a sampled decode + centre crop,
        // with extra sampling only past a 4000px height.
        var sample = 1
        while (bounds.outWidth / sample > targetWidthPx * 2 &&
            sample < 64
        ) {
            sample *= 2
        }
        val regionH = minOf(bounds.outHeight, bounds.outWidth * 2)
        val regionTop = (bounds.outHeight - regionH) / 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferQualityOverSpeed = true
        }
        var decoded: Bitmap? = null
        if (regionH < bounds.outHeight) {
            decoded = runCatching {
                val decoder = BitmapRegionDecoder.newInstance(
                    ByteArrayInputStream(bytes), false
                ) ?: return@runCatching null
                try {
                    decoder.decodeRegion(
                        Rect(
                            0, regionTop,
                            bounds.outWidth, regionTop + regionH
                        ),
                        opts
                    )
                } finally {
                    decoder.recycle()
                }
            }.getOrNull()
        }
        if (decoded == null) {
            if (isStale()) return null
            var fallbackSample = sample
            while (bounds.outHeight / fallbackSample > 4000 &&
                fallbackSample < 64
            ) {
                fallbackSample *= 2
            }
            val fallbackOpts = BitmapFactory.Options().apply {
                inSampleSize = fallbackSample
                inPreferQualityOverSpeed = true
            }
            val full = runCatching {
                BitmapFactory.decodeByteArray(
                    bytes, 0, bytes.size, fallbackOpts
                )
            }.getOrNull() ?: return null
            decoded = cropThumbCentre(full)
        }
        val degrees = runCatching {
            ExifRotation.degreesFromStream(ByteArrayInputStream(bytes))
        }.getOrDefault(0)
        if (degrees == 0) return decoded
        val rotated = rotateBitmap(decoded, degrees)
        if (rotated !== decoded) decoded.recycle()
        return rotated
    }

    override fun renderPage(index: Int, targetWidthPx: Int): Bitmap {
        decodedCopy(index, targetWidthPx)?.let { return it }
        val key = index to targetWidthPx
        val (latch, owner) = synchronized(decodedLock) {
            val existing = inFlightDecodes[key]
            if (existing != null) {
                existing to false
            } else {
                val created = java.util.concurrent.CountDownLatch(1)
                inFlightDecodes[key] = created
                created to true
            }
        }
        if (!owner) {
            runCatching { latch.await() }
            decodedCopy(index, targetWidthPx)?.let { return it }
            // First decode failed or was not shared: decode
            // it here, unregistered (a third caller is not a
            // real case; halves are two).
            return renderPageInternal(index, targetWidthPx)
        }
        try {
            return renderPageInternal(index, targetWidthPx)
        } finally {
            synchronized(decodedLock) { inFlightDecodes.remove(key) }
            latch.countDown()
        }
    }

    private fun renderPageInternal(index: Int, targetWidthPx: Int): Bitmap {
        // Lock scope, narrowed for paging speed: zip4j's
        // ZipFile is not thread-safe, so every stream open
        // and read stays under [lock] — but the pixel decode
        // (the slow part: JPEG decode, libaom AVIF decode)
        // must NOT be under it. With the whole render
        // serialized, a fling across pages queued every
        // page's decode behind the previous one, which is
        // the paged-mode lag: the target page waited for
        // pages being skipped. So the entry bytes are read
        // once under the lock, and everything below decodes
        // from memory, in parallel across pages on
        // Dispatchers.IO. No zip access ever runs outside the
        // lock: entryBytes is the only reader, and it holds
        // the lock for the read alone.
        if (index < 0 || index >= entries.size) {
            throw IndexOutOfBoundsException("Comic page $index out of range")
        }
        // Split wide page: the other half may already have
        // decoded this exact page at this exact target — copy
        // its pixels instead of decoding the image twice.
        decodedCopy(index, targetWidthPx)?.let { return it }
        val entryName = entries[index]
        val bytes = entryBytes(index)
            ?: throw IllegalArgumentException("Cannot open comic image: $entryName")
        if (isAvifEntry(entryName)) {
                val decoded = AvifDecoder.decode(bytes)
                    ?: throw IllegalArgumentException("Cannot decode AVIF image: ${entries[index]}")
                // libavif has no sampled decode, so the full
                // frame decodes first (the transient full-size
                // allocation is the v1 trade-off; an OOM lands
                // on the page's failure placeholder like any
                // other undecodable page) and the same
                // target/ceiling sample rule as the sampled
                // path below scales it down here — a page far
                // wider than its slot does not stay native in
                // memory just because it is AVIF.
                val avifSample = comicDecodeSample(
                    decoded.width, decoded.height, targetWidthPx
                )
                if (avifSample <= 1) {
                    rememberDecoded(index, targetWidthPx, decoded)
                    return decoded
                }
                val tw = (decoded.width / avifSample).coerceAtLeast(1)
                val th = (decoded.height / avifSample).coerceAtLeast(1)
                val scaled = resizeBox(decoded, tw, th)
                if (scaled !== decoded) decoded.recycle()
                rememberDecoded(index, targetWidthPx, scaled)
                return scaled
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw IllegalArgumentException("Not a valid image: $entryName")
            }
            // EXIF rotation, read BEFORE the sample loop: a
            // 90/270 rotation swaps the dimensions the ceiling
            // is checked against, or an ultra-wide page stored
            // sideways would sample down for the wrong axis.
            // The rotation itself is applied to the decoded
            // bitmap below, so the crop/resize/sharpen pipeline
            // downstream always sees the upright page.
            // EXIF from the same bytes, not a second stream:
            // the bytes are already in memory, and a fresh
            // stream would need the lock again.
            val exifDegrees = runCatching {
                ExifRotation.degreesFromStream(ByteArrayInputStream(bytes))
            }.getOrDefault(0)
            val effWidth =
                if (exifDegrees == 90 || exifDegrees == 270) bounds.outHeight else bounds.outWidth
            val effHeight =
                if (exifDegrees == 90 || exifDegrees == 270) bounds.outWidth else bounds.outHeight
            // Target-width sampling with the manga clarity
            // rule (see comicDecodeSample): a page within 1.5x
            // of its slot decodes NATIVE — sampling a 1600px
            // page in a 1080px slot down to 800px threw away
            // half its pixels before display, the old softness
            // bug. A page far wider than its slot (a 4000px
            // scan in that slot) samples down toward the slot
            // while staying at or above it, so decode time and
            // bitmap memory follow the display, not the file,
            // and pinch zoom still has real pixels. The safety
            // ceiling (16384 tall / 8192 wide, GPU texture and
            // heap) always applies; target <= 0 (capture/save)
            // is exact native.
            val sample = comicDecodeSample(
                effWidth, effHeight, targetWidthPx
            )
            // Full-colour decode first: RGB_565 (16-bit: 5/6/5
            // bits per channel) used to be the first try for
            // half the memory, but it visibly degrades the art
            // — colour banding on gradients and washed-out
            // pastels, exactly the "much worse than the
            // original" a device report showed on manhwa pages.
            // A JPEG/PNG that decodes fine as 565 stays 565, so
            // the old order never even reached the ARGB
            // fallback. Now ARGB_8888 (8 bits per channel, the
            // image's own colour depth) is the decode, and
            // RGB_565 is only the fallback: a null result (a
            // decoder refusing a config, WebP in particular) or
            // an out-of-memory on a giant page retries as 565
            // from the same bytes before giving up. The extra
            // memory is bounded:
            // page bitmaps are owned per visible item and
            // recycled when the item leaves composition, so
            // only the visible window's pages are alive.
            // Decodes from the bytes, not a stream: a consumed
            // stream cannot be decoded twice, so the old code
            // re-opened the zip for every attempt — and held
            // the lock while doing it. Bytes decode identically
            // and retry for free, with no zip access at all.
            fun decodeAs(config: Bitmap.Config, sampleSize: Int): Bitmap? {
                return runCatching {
                    BitmapFactory.decodeByteArray(
                        bytes, 0, bytes.size,
                        BitmapFactory.Options().apply {
                            inSampleSize = sampleSize
                            inPreferredConfig = config
                            // Quality over speed: ComicScreen's
                            // tile decoder sets this, and it is
                            // the one flag the JPEG decoder
                            // actually listens to — fancy
                            // chroma upsampling and a more
                            // accurate IDCT instead of the fast
                            // approximations. On line art and
                            // flat manhwa colour the difference
                            // is visible; the cost is decode
                            // time on the IO thread, which is
                            // where this already runs.
                            inPreferQualityOverSpeed = true
                        }
                    )
                }.getOrNull()
            }
            // Out-of-memory retry, ComicScreen's way: a decode
            // that dies on memory is retried at double the
            // sample size (a quarter of the pixels) instead of
            // failing the page outright. runCatching swallows
            // the OOM (an Error, but a caught one — the heap is
            // still usable, just full), so a null here means
            // "try smaller", not "give up". Three rounds bound
            // the work: a genuinely corrupt image fails all six
            // attempts fast and still lands on the page's
            // failure placeholder with a retry button, never a
            // dead book. A decoded bitmap is never the fallback
            // here: Novelfa's per-page failure screen (message +
            // retry) already IS the graceful fallback, and it
            // says more than a blank page would.
            var bitmap: Bitmap? = null
            var attemptSample = sample
            for (round in 0 until 3) {
                bitmap = decodeAs(Bitmap.Config.ARGB_8888, attemptSample)
                    ?: decodeAs(Bitmap.Config.RGB_565, attemptSample)
                if (bitmap != null) break
                attemptSample *= 2
            }
            val decoded = bitmap
                ?: throw IllegalArgumentException("Cannot decode comic image: $entryName")
            if (exifDegrees == 0) {
                rememberDecoded(index, targetWidthPx, decoded)
                return decoded
            }
            val rotated = rotateBitmap(decoded, exifDegrees)
            if (rotated !== decoded) decoded.recycle()
            rememberDecoded(index, targetWidthPx, rotated)
            return rotated
    }

    override fun close() {
        // The store decides: ZipFileStore is a no-op (zip4j opens
        // a fresh handle per stream), and SeekableEntryStore is
        // also a no-op on purpose — the route owns the provider
        // descriptor (it may build several sources over one
        // descriptor), so a source must never close it out from
        // under its siblings.
        runCatching { store.close() }
        thumbCache.close()
        synchronized(lock) {
            lastEntryIndex = -1
            lastEntryBytes = null
        }
        synchronized(decodedLock) {
            lastDecoded?.takeUnless { it.isRecycled }?.recycle()
            lastDecoded = null
            lastDecodedIndex = -1
        }
    }

    companion object {
        private const val MAX_ENTRY_BYTES = 64L * 1024 * 1024
        // Shared entry-bytes retention cap (see entryBytes).
        private const val MAX_CACHED_ENTRY_BYTES = 16 * 1024 * 1024
        // Shared split-half decode retention cap, in pixels
        // (6MP = 24MB ARGB worst case, one page only).
        private const val MAX_SHARED_DECODE_PIXELS = 6_000_000L

        private fun readBounded(input: java.io.InputStream, maxBytes: Long): ByteArray? {
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(32 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > maxBytes) return null
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }

        /** Reads [input] to EOF discarding bytes; true on clean EOF. */
        private fun drainFully(input: java.io.InputStream): Boolean {
            val buf = ByteArray(32 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
            }
            // total is counted, not capped: see probePassword.
            return true
        }
    }
}

/**
 * RAR entry backend for the comic viewer: one entry's bytes come
 * from the native unrar bridge ([RarEngine.readEntryBytes]),
 * served as a stream so [CbzNativeSource]'s decode pipeline
 * never learns the container is a RAR. The store holds the
 * listing the source already made, so no second native listing
 * is paid per page. No persistent handle exists to close.
 *
 * Virtual names (pages inside nested containers) resolve
 * through the materialized chain ([RarEngine.readPageBytes]);
 * direct names read straight from this RAR, as before.
 */
private class RarEntryStore(
    private val archiveFile: File,
    private val entriesByName: Map<String, RarEntry>,
    private val password: String?,
    private val cacheDir: File = NestedArchive.defaultCacheDir()
) : CbzEntryStore {
    override fun openEntry(name: String): InputStream? {
        if (NestedArchive.isContainerPath(name)) {
            val bytes = RarEngine.readPageBytes(
                archiveFile, entriesByName.values.toList(), name, cacheDir, password
            ) ?: return null
            return ByteArrayInputStream(bytes)
        }
        val entry = entriesByName[name] ?: return null
        val bytes = RarEngine.readEntryBytes(archiveFile, entry, password)
            ?: return null
        return ByteArrayInputStream(bytes)
    }

    // A RAR listing carries no per-entry encryption flag, so
    // there is no encrypted entry to name: the password case is
    // handled by [RarNativeSource.probePassword], not here.
    override fun firstEncryptedName(): String? = null

    override fun close() {
        // No-op on purpose: the bridge opens the archive per
        // call and holds no handle.
    }
}

/**
 * CBR/RAR page source: the same book shape as CBZ, through the
 * native unrar bridge. The page list, natural order, chapters,
 * EXIF rotation, AVIF branch, animated pages, thumbnails and
 * dual-page split are all [CbzNativeSource]'s — this class only
 * supplies the RAR entry store and the password probe, so a RAR
 * page decodes exactly like the same image in a CBZ.
 *
 * The password is session-only: the viewer holds the CharArray
 * for one open and this source converts it to a transient
 * String per native call, never stored — the same contract as
 * the PDF bridge. A password-protected archive imported without
 * one gets its password here, at open.
 */
class RarNativeSource(
    private val archiveFile: File,
    password: CharArray?
) : NativePageSource {
    private val passwordString: String? = password?.let { String(it) }
    private val pageNames: List<String>
    private val entriesByName: Map<String, RarEntry>
    private val delegate: CbzNativeSource

    /** True when listing failed: header-encrypted or corrupt. */
    val needsPassword: Boolean get() = pageNames.isEmpty()

    init {
        if (!RarNative.available) {
            throw IllegalStateException("RAR engine unavailable")
        }
        val listed = RarEngine.listEntries(archiveFile, passwordString)
        if (listed == null) {
            // Header-encrypted (or corrupt): 0 pages +
            // needsPassword, so the viewer asks for the password
            // instead of the error screen — the 7z shape.
            pageNames = emptyList()
            entriesByName = emptyMap()
            delegate = CbzNativeSource(
                RarEntryStore(archiveFile, entriesByName, passwordString),
                pageNames
            )
        } else {
        // Nested containers count: a RAR of chapter ZIPs reads
        // as one flat book, in the same natural order as a flat
        // archive. The pages are served through the store's
        // virtual-path resolution, so this list is the only
        // place that needs to know about nesting.
        pageNames = RarEngine.nestedImageEntryNames(
            archiveFile, listed, NestedArchive.defaultCacheDir(), passwordString
        )
        if (pageNames.isEmpty()) {
            throw IllegalArgumentException(
                "RAR archive has no readable images: ${archiveFile.name}"
            )
        }
        entriesByName = listed.associateBy { it.name }
        delegate = CbzNativeSource(
            RarEntryStore(archiveFile, entriesByName, passwordString),
            pageNames
        )
        }
    }

    /**
     * Validates the password by extracting the first readable
     * page: a wrong or missing password makes the bridge return
     * null, so a null here means "ask", not "corrupt". The
     * first TWO pages are tried — a poisoned first page must
     * not ask for a password the book does not have. Called on
     * IO by the viewer before the source is shown, exactly like
     * [CbzNativeSource.probePassword]. Virtual first pages
     * (inside nested containers) read through the chain, so a
     * nested book never asks for a password it does not have.
     */
    fun probePassword(): Boolean {
        for (name in pageNames.take(2)) {
            val bytes = RarEngine.readPageBytes(
                archiveFile, entriesByName.values.toList(), name,
                NestedArchive.defaultCacheDir(), passwordString
            )
            if (bytes != null && bytes.isNotEmpty()) return true
        }
        return false
    }

    override val pageCount: Int
        get() = delegate.pageCount

    override val chapters: List<CbzChapter>
        get() = delegate.chapters

    override fun renderPage(index: Int, targetWidthPx: Int): Bitmap =
        delegate.renderPage(index, targetWidthPx)

    override fun animatedDrawable(index: Int): Drawable? =
        delegate.animatedDrawable(index)

    override fun isAnimatedPage(index: Int): Boolean =
        delegate.isAnimatedPage(index)

    override fun nativePageSize(index: Int): Pair<Int, Int>? =
        delegate.nativePageSize(index)

    override fun cachedPageSize(index: Int): Pair<Int, Int>? =
        delegate.cachedPageSize(index)

    // The delegate answers false for every page (RAR store:
    // a probe extracts the whole entry), so RAR pages are
    // probed on demand and cached, never prefetched.
    override fun pageSizeProbeCheap(index: Int): Boolean =
        delegate.pageSizeProbeCheap(index)

    override fun thumbnail(index: Int, targetWidthPx: Int): Bitmap? =
        delegate.thumbnail(index, targetWidthPx)

    override fun acquireThumbnail(
        index: Int,
        targetWidthPx: Int,
        isStale: () -> Boolean
    ): Bitmap? = delegate.acquireThumbnail(index, targetWidthPx, isStale)

    override fun releaseThumbnail(bitmap: Bitmap) {
        delegate.releaseThumbnail(bitmap)
    }

    override fun close() {
        runCatching { delegate.close() }
    }
}


/**
 * 7z/TAR entry store: pages served from [ComicArchiveEngine]
 * reads, virtual nested paths included, exactly like
 * [RarEntryStore]. No persistent handle to close.
 */
private class ComicArchiveEntryStore(
    private val archiveFile: File,
    private val engine: ComicArchiveEngine,
    private val entries: List<ComicArchiveEntry>,
    private val password: CharArray?,
    private val cacheDir: File = NestedArchive.defaultCacheDir()
) : CbzEntryStore {
    override fun openEntry(name: String): InputStream? {
        val bytes = engine.readPageBytes(archiveFile, entries, name, cacheDir, password)
            ?: return null
        return ByteArrayInputStream(bytes)
    }

    override fun firstEncryptedName(): String? = null

    override fun close() {
        // No-op: the engine opens the archive per call.
    }
}

/**
 * CB7/7z page source through Commons Compress. A header-encrypted
 * archive cannot list without the password: the source then
 * reports [needsPassword] with 0 pages and the viewer opens the
 * password dialog instead of the error screen. Content-encrypted
 * archives list normally and [probePassword] validates by reading
 * the first pages, like RAR. Password is session-only.
 */
internal class SevenZNativeSource(
    private val archiveFile: File,
    private val password: CharArray?
) : NativePageSource {
    private val listed: List<ComicArchiveEntry>?
    private val pageNames: List<String>
    private val delegate: CbzNativeSource?

    val needsPassword: Boolean get() = listed == null

    init {
        listed = SevenZEngine.listEntries(archiveFile, password)
        if (listed == null) {
            pageNames = emptyList()
            delegate = null
        } else {
            pageNames = SevenZEngine.nestedImageEntryNames(
                archiveFile, listed, NestedArchive.defaultCacheDir(), password
            )
            if (pageNames.isEmpty()) {
                throw IllegalArgumentException(
                    "7z archive has no readable images: ${archiveFile.name}"
                )
            }
            delegate = CbzNativeSource(
                ComicArchiveEntryStore(archiveFile, SevenZEngine, listed, password),
                pageNames
            )
        }
    }

    fun probePassword(): Boolean {
        val entries = listed ?: return false
        for (name in pageNames.take(2)) {
            val bytes = SevenZEngine.readPageBytes(
                archiveFile, entries, name,
                NestedArchive.defaultCacheDir(), password
            )
            if (bytes != null && bytes.isNotEmpty()) return true
        }
        return false
    }

    override val pageCount: Int get() = delegate?.pageCount ?: 0
    override val chapters: List<CbzChapter> get() = delegate?.chapters ?: emptyList()
    override fun renderPage(index: Int, targetWidthPx: Int): Bitmap =
        delegate!!.renderPage(index, targetWidthPx)
    override fun animatedDrawable(index: Int): Drawable? =
        delegate?.animatedDrawable(index)
    override fun isAnimatedPage(index: Int): Boolean =
        delegate?.isAnimatedPage(index) ?: false
    override fun nativePageSize(index: Int): Pair<Int, Int>? =
        delegate?.nativePageSize(index)
    override fun cachedPageSize(index: Int): Pair<Int, Int>? =
        delegate?.cachedPageSize(index)
    override fun pageSizeProbeCheap(index: Int): Boolean = false
    override fun thumbnail(index: Int, targetWidthPx: Int): Bitmap? =
        delegate?.thumbnail(index, targetWidthPx)
    override fun acquireThumbnail(
        index: Int,
        targetWidthPx: Int,
        isStale: () -> Boolean
    ): Bitmap? = delegate?.acquireThumbnail(index, targetWidthPx, isStale)
    override fun releaseThumbnail(bitmap: Bitmap) {
        delegate?.releaseThumbnail(bitmap)
    }
    override fun close() {
        runCatching { delegate?.close() }
    }
}

/** CBT/TAR page source: same delegate shape, no password. */
internal class TarNativeSource(archiveFile: File) : NativePageSource {
    private val delegate: CbzNativeSource

    init {
        val listed = TarEngine.listEntries(archiveFile)
            ?: throw IllegalArgumentException(
                "Cannot list TAR archive: ${archiveFile.name}"
            )
        val pageNames = TarEngine.nestedImageEntryNames(
            archiveFile, listed, NestedArchive.defaultCacheDir()
        )
        if (pageNames.isEmpty()) {
            throw IllegalArgumentException(
                "TAR archive has no readable images: ${archiveFile.name}"
            )
        }
        delegate = CbzNativeSource(
            ComicArchiveEntryStore(archiveFile, TarEngine, listed, null),
            pageNames
        )
    }

    override val pageCount: Int get() = delegate.pageCount
    override val chapters: List<CbzChapter> get() = delegate.chapters
    override fun renderPage(index: Int, targetWidthPx: Int): Bitmap =
        delegate.renderPage(index, targetWidthPx)
    override fun animatedDrawable(index: Int): Drawable? =
        delegate.animatedDrawable(index)
    override fun isAnimatedPage(index: Int): Boolean =
        delegate.isAnimatedPage(index)
    override fun nativePageSize(index: Int): Pair<Int, Int>? =
        delegate.nativePageSize(index)
    override fun cachedPageSize(index: Int): Pair<Int, Int>? =
        delegate.cachedPageSize(index)
    override fun pageSizeProbeCheap(index: Int): Boolean = false
    override fun thumbnail(index: Int, targetWidthPx: Int): Bitmap? =
        delegate.thumbnail(index, targetWidthPx)
    override fun acquireThumbnail(
        index: Int,
        targetWidthPx: Int,
        isStale: () -> Boolean
    ): Bitmap? = delegate.acquireThumbnail(index, targetWidthPx, isStale)
    override fun releaseThumbnail(bitmap: Bitmap) {
        delegate.releaseThumbnail(bitmap)
    }
    override fun close() {
        runCatching { delegate.close() }
    }
}

/** One whole-document PDF search hit: the page and the char range on it. */
data class PdfSearchHit(val page: Int, val start: Int, val count: Int)

/** Whole-document search result cap, same as the text reader's [ReaderSearchText.MAX_SEARCH_RESULTS]. */
private const val PDF_SEARCH_MAX_HITS = 500

/** Probe offsets (page points) for char lookup, nearest first. */
internal val PDF_CHAR_PROBE_OFFSETS: List<Pair<Float, Float>> = listOf(
    0f to 0f,
    0f to 6f, 0f to -6f, 6f to 0f, -6f to 0f,
    0f to 12f, 0f to -12f, 12f to 0f, -12f to 0f,
    8f to 8f, -8f to 8f, 8f to -8f, -8f to -8f
)

/**
 * Pure next/prev navigation over an ordered hit list (document
 * order: page, then char offset). No wrapping — the ends clamp,
 * like the text reader's prev/next buttons, which disable at the
 * ends instead of cycling. Unit-testable without the native
 * library: it never touches JNI.
 */
data class PdfSearchState(
    val hits: List<PdfSearchHit>,
    val index: Int = -1
) {
    /** Hit count (0 = no search, or no match). */
    val count: Int get() = hits.size

    /** The hit the viewer highlights, or null before the first next(). */
    val current: PdfSearchHit? get() = hits.getOrNull(index)

    fun next(): PdfSearchState {
        if (hits.isEmpty() || index >= hits.size - 1) return this
        return copy(index = index + 1)
    }

    fun prev(): PdfSearchState {
        if (hits.isEmpty() || index <= 0) return this
        return copy(index = index - 1)
    }
}

/**
 * Whole-document text search over a PDF file through the FPDFText
 * bridge ([PdfiumText]) — the engine half of PDF search (task 4b).
 * It opens its own bridge document (the same second-document
 * pattern [PdfiumNativeSource.pageWords] uses), so it works from
 * the file alone and never touches the render document; the
 * viewer constructs it from the book's resolved file plus the
 * session password (both already in the viewer) and calls
 * [searchAll] on IO — it walks every page, so it must never run
 * on the main thread. [hitRects] maps a hit onto the rendered
 * bitmap for the highlight overlay.
 *
 * When the native library is absent ([PdfiumText.available] is
 * false — the .so files are committed from the PC, not by the
 * connector) or the file cannot be opened, [available] is false
 * and every search returns empty: the viewer then shows search
 * disabled, never a crash and never a fake result list.
 *
 * CBZ/image books deliberately have no searcher: their pages are
 * decoded images ([CbzNativeSource]) with no text layer anywhere
 * in [CbzBook]/[CbzEngine] — there is nothing to search, so no
 * search UI is offered for them.
 *
 * Text selection/copy (2026-12-17) IS built on this class:
 * [pageTextData] feeds the page-text sheet, [charIndexAtFraction]
 * anchors/extends the direct on-page selection and
 * [selectionRects] its highlight — see PdfTextSelection.kt for
 * the gesture layer that keeps it apart from pinch/pan/pager.
 */
internal class PdfTextSearcher(pdfFile: File, password: CharArray? = null) : Closeable {

    // Transient String for the bridge only, never stored — the
    // same contract as PdfiumNativeSource's password handling.
    private var doc: Long = PdfiumGate.run(PdfiumPriority.NORMAL) {
        runCatching {
            PdfiumText.openDocument(
                pdfFile.absolutePath,
                password?.let { String(it) }
            )
        }.getOrDefault(0L)
    }

    // Close is idempotent: the viewer closes the live searcher
    // from the source's dispose effect (the bridge doc must die
    // BEFORE the render document destroys the shared PDFium
    // library) and the searcher's own effect closes it again —
    // a second FPDF_CloseDocument on the same handle would be
    // a native double-free.
    @Volatile
    private var closed = false

    /** False when the bridge is absent, the file would not open, or this searcher is closed. */
    val available: Boolean get() = !closed && doc != 0L

    /** Page count, or 0 when unavailable. */
    val pageCount: Int
        get() = PdfiumGate.run(PdfiumPriority.NORMAL) {
            if (closed || doc == 0L) 0
            else runCatching { PdfiumText.pageCount(doc) }.getOrDefault(0)
        }

    /**
     * Every match of [query] in the whole document, in page then
     * char order, capped at [maxHits]. Case-insensitive (the
     * bridge default, same as the text reader). A page that fails
     * to read contributes nothing — one bad page must not kill
     * a whole-document search.
     */
    fun searchAll(query: String, maxHits: Int = PDF_SEARCH_MAX_HITS): List<PdfSearchHit> {
        if (closed || query.isBlank()) return emptyList()
        // One LOW gate task per page, NOT one for the whole
        // walk: a visible render (HIGH) or a close (HIGH) jumps
        // the queue between pages instead of waiting behind a
        // whole-book search. The
        // handle is only touched under the lock and re-checked
        // each page, so a close between pages just ends the
        // walk with what was found; close-order (bridge doc
        // before render doc) and idempotence are unchanged.
        val count = PdfiumGate.run(PdfiumPriority.LOW) {
            if (closed || doc == 0L) 0
            else runCatching { PdfiumText.pageCount(doc) }.getOrDefault(0)
        }
        val out = ArrayList<PdfSearchHit>()
        for (page in 0 until count) {
            if (closed || out.size >= maxHits) break
            val hits = PdfiumGate.run(PdfiumPriority.LOW) {
                if (closed || doc == 0L) emptyList()
                else runCatching {
                    PdfiumText.findAll(doc, page, query)
                }.getOrDefault(emptyList())
            }
            for (hit in hits) {
                if (out.size >= maxHits) break
                out += PdfSearchHit(page, hit.start, hit.count)
            }
        }
        return out
    }

    /**
     * Highlight rects for [hit], mapped onto a rendered bitmap of
     * [bitmapWidth] x [bitmapHeight] (y-down pixels, ready to draw
     * over the page). Empty when unavailable, when the page has no
     * size, or when the hit covers no area.
     */
    fun hitRects(
        hit: PdfSearchHit,
        bitmapWidth: Int,
        bitmapHeight: Int
    ): List<PdfiumText.MappedRect> {
        if (closed) return emptyList()
        val (size, rects) = PdfiumGate.run(PdfiumPriority.NORMAL) {
            if (closed || doc == 0L) return@run null to emptyList()
            val sz = runCatching { PdfiumText.pageSize(doc, hit.page) }.getOrNull()
                ?: return@run null to emptyList()
            val r = runCatching {
                PdfiumText.rangeRects(doc, hit.page, hit.start, hit.count)
            }.getOrDefault(emptyList())
            sz to r
        }
        val sz = size ?: return emptyList()
        return rects
            .map { r ->
                PdfiumText.mapRectToBitmap(
                    r.left, r.top, r.right, r.bottom,
                    sz.first, sz.second, bitmapWidth, bitmapHeight
                )
            }
            .filter { it.right > it.left && it.bottom > it.top }
    }

    /**
     * One page's full text + size for the page-text sheet and
     * the selection anchor. Null when unavailable or the page
     * has no size; a scanned page returns blank text (the
     * sheet's empty state), never an exception. Call on IO.
     */
    fun pageTextData(page: Int): PdfPageText? {
        if (closed) return null
        return PdfiumGate.run(PdfiumPriority.NORMAL) {
            if (closed || doc == 0L) return@run null
            val size = runCatching { PdfiumText.pageSize(doc, page) }
                .getOrNull() ?: return@run null
            val text = runCatching { PdfiumText.pageText(doc, page) }
                .getOrNull() ?: ""
            PdfPageText(page, text, size.first, size.second)
        }
    }

    /**
     * Char index under a page fraction (0..1, y-down — the
     * selection layer's space), or -1 on empty area / a page
     * with no text layer. Call on IO, throttled by the caller:
     * never per drag frame.
     */
    fun charIndexAtFraction(page: Int, fracX: Float, fracY: Float): Int {
        if (closed) return -1
        return PdfiumGate.run(PdfiumPriority.HIGH) {
            if (closed || doc == 0L) return@run -1
            val size = runCatching { PdfiumText.pageSize(doc, page) }
                .getOrNull() ?: return@run -1
            val x = fracX.coerceIn(0f, 1f) * size.first
            val y = (1f - fracY.coerceIn(0f, 1f)) * size.second
            // Native tolerance is only 2pt (~0.7mm): a finger
            // landing between words/lines found nothing and
            // long-press selection silently never started.
            // Retry a small spiral of offsets (points) so the
            // nearest word wins, like normal text selection.
            var found = -1
            for ((dx, dy) in PDF_CHAR_PROBE_OFFSETS) {
                found = runCatching {
                    PdfiumText.charIndexAtPos(
                        doc, page,
                        (x + dx).toDouble(), (y + dy).toDouble()
                    )
                }.getOrDefault(-1)
                if (found >= 0) break
            }
            found
        }
    }

    /**
     * Highlight rects for [start]..[end] as page fractions
     * (0..1, y-down), ready for the selection overlay inside
     * the page item. Empty when unavailable or the range
     * covers no area. Call on IO, only when the range changed.
     */
    fun selectionRects(
        page: Int,
        start: Int,
        end: Int
    ): List<PdfiumText.MappedRect> {
        if (closed || end <= start) return emptyList()
        val (size, rects) = PdfiumGate.run(PdfiumPriority.NORMAL) {
            if (closed || doc == 0L) return@run null to emptyList()
            val sz = runCatching { PdfiumText.pageSize(doc, page) }.getOrNull()
                ?: return@run null to emptyList()
            val r = runCatching {
                PdfiumText.rangeRects(doc, page, start, end - start)
            }.getOrDefault(emptyList())
            sz to r
        }
        val sz = size ?: return emptyList()
        return rects
            .map { pdfRectToFractions(it, sz.first, sz.second) }
            .filter { it.right > it.left && it.bottom > it.top }
    }

    override fun close() {
        PdfiumGate.run(PdfiumPriority.HIGH) {
            if (closed) return@run
            closed = true
            val handle = doc
            doc = 0L
            if (handle != 0L) {
                runCatching { PdfiumText.closeDocument(handle) }
            }
        }
    }
}

