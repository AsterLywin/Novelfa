package com.novelfa.reader.reader

import android.app.Activity
import android.content.Context
import android.util.Log
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import com.novelfa.reader.data.ReaderExtrasStore
import kotlin.math.roundToInt
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Exact book-wide page numbers from the first open (2026-11-23 bug
 * report: "the total page count changes every time I scroll").
 *
 * Root cause (see BookPageCount.kt / ReaderScreen.kt's
 * chapterPageCounts): a chapter's page/screen count is only known
 * once the LIVE reader actually lays it out, which only happens as
 * the user scrolls or turns pages into it. Until every chapter is
 * known, the book-wide total is ESTIMATED from a pages-per-byte
 * ratio over whatever chapters happen to be counted so far — and
 * that ratio shifts every time a newly-counted chapter turns out
 * denser or sparser than the ones counted before it (dialogue-heavy
 * vs. prose-heavy chapters paginate very differently per byte), so
 * the estimated total visibly jumps around while reading, even
 * though nothing about the book changed.
 *
 * The fix is to not estimate at all: silently paginate every
 * chapter, in a hidden WebView the user never sees, right after the
 * book opens — so by the time the estimate would have kicked in,
 * the real counts are either already there or arrive within a few
 * seconds, and the total only ever moves (if at all) while it is
 * still labelled "about".
 *
 * This measures BOTH book-wide metrics the live reader can show,
 * for the chapters it does not already have cached under the
 * current layout fingerprint:
 *  - the paged page count (ReaderWebView's PAGER_JS; see
 *    [ReaderViewModel.buildStandaloneChapterHtml] with paged=true),
 *    via `window.rdrPagerState()` / `window.rdrPageCount()`.
 *  - the vertical screens count (HtmlBuilder's self-reporting `r()`,
 *    the scroll reporter; paged=false), via `window.__rdrHeights`.
 * Both JS paths are chapter-isolated already (see HtmlBuilder.kt):
 * neither depends on the book's continuous-scroll window, so one
 * chapter's standalone document, sized to the real target viewport,
 * reports the same number a visible reader would eventually report
 * for it. No JS changes were needed for this.
 *
 * Two hidden WebViews measure in parallel (2026-12-16 speed
 * report), current mode first, chapters ordered current ->
 * spread sample -> nearest-first so the estimate freezes on a
 * representative sample within seconds. They are
 * attached to the real activity window (off-screen, translated out
 * of the visible area) rather than left unattached, because the
 * pager refuses to build below a 50x120 px stage (see
 * HtmlBuilder.kt's `Wpx < 50 || Hpx < 120` guard) and an unattached
 * WebView cannot be reliably measured/laid out to a real size on
 * every OS version. [cancel] tears it down; the caller MUST call it
 * when the reader closes or the book/layout changes, since nothing
 * else stops the pass or frees the WebView.
 */
internal class BackgroundPaginator(
    private val context: Context,
    private val vm: ReaderViewModel,
    private val bookId: String,
    private val extrasStore: ReaderExtrasStore,
    /**
     * True while the user is actively scrolling / turning pages.
     * Workers wait for idle before STARTING each chapter (a
     * chapter already measuring finishes — at most one short
     * load), so the hidden renderers never compete with the
     * gesture the user is making right now. Counts and order
     * are unchanged; the pass just resumes when idle.
     */
    private val isUserActive: () -> Boolean = { false }
) {
    companion object {
        private const val TAG = "NovelfaBgPaginate"

        /** Matches HtmlBuilder's own settle budget, plus slack for the time-sliced build loop. */
        private const val PER_CHAPTER_TIMEOUT_MS = 6_000L

        /**
         * Idle delay before the pass starts: measuring from the
         * first frame competed with the live reader's own build
         * and the user's first page turns — the repeated paged
         * lag on the Redmi 9 (phone report 2026-12-13). 700ms is
         * enough for the first page to settle; the old 3.5s was
         * most of the perceived "counting is slow" on books whose
         * chapters each measure in a few hundred ms (2026-12-16).
         * Skipped entirely when the cache is already complete.
         */
        private const val START_DELAY_MS = 700L

        /**
         * Hidden WebViews measuring in parallel. Two halves the
         * wall time on multi-core phones without the memory/CPU
         * spike of a third renderer on weak devices (Redmi 9).
         */
        private const val WORKERS = 2

        /** Chapters per DataStore batch write (see ReaderExtrasStore.setChapterPageCounts). */
        private const val WRITE_BATCH = 4

        /** How often a gated worker re-checks user activity. */
        private const val USER_IDLE_POLL_MS = 150L
    }

    private val webViews = mutableListOf<WebView>()
    private val hosts = mutableListOf<FrameLayout>()

    /** True once [cancel] has run; guards against using a torn-down WebView. */
    @Volatile private var cancelled = false

    /**
     * Runs the whole pass for the given viewport (CSS px, i.e.
     * already divided by density — the same w/h [ReaderScreen]'s
     * pageCountFingerprint() computes from the live WebView).
     * Suspends until every chapter is measured or [cancel] is
     * called; safe to launch in a coroutine tied to the reader
     * screen's own lifetime and let it run to completion or
     * cancellation in the background.
     */
    suspend fun run(viewportWCss: Int, viewportHCss: Int) {
        if (viewportWCss <= 0 || viewportHCss <= 0) return
        val pagedFp = vm.layoutSettingsKey() + "|${viewportWCss}x$viewportHCss"
        val verticalFp = pagedFp + "|verticalH"
        val pagedDone = runCatching {
            extrasStore.chapterPageCounts(bookId, pagedFp).first()
        }.getOrDefault(emptyMap()).toMutableMap()
        val verticalDone = runCatching {
            extrasStore.chapterPageCounts(bookId, verticalFp).first()
        }.getOrDefault(emptyMap()).toMutableMap()
        val total = vm.chapters.size
        if (pagedDone.size >= total && verticalDone.size >= total) return
        // Courtesy delay: let the live reader build and the user
        // start reading before this pass touches the CPU.
        delay(START_DELAY_MS)
        if (cancelled) return

        // The mode being read is measured first, the other mode
        // after: the visible pill becomes exact as early as
        // possible, and a book closed mid-pass never spent its
        // budget on a mode nobody was looking at.
        val views = (1..WORKERS).mapNotNull { createWebView(viewportWCss, viewportHCss) }
        if (views.isEmpty()) return
        val pagedFirst = vm.isPaged()
        val modes = if (pagedFirst) listOf(true, false) else listOf(false, true)
        for (paged in modes) {
            if (cancelled) return
            val fp = if (paged) pagedFp else verticalFp
            val done = if (paged) pagedDone else verticalDone
            val missing = measureOrder(done)
            if (missing.isEmpty()) continue
            val cursor = AtomicInteger(0)
            val batch = mutableMapOf<Int, Int>()
            val batchMutex = Mutex()
            suspend fun flushLocked() {
                if (batch.isEmpty()) return
                val toWrite = batch.toMap()
                batch.clear()
                runCatching { extrasStore.setChapterPageCounts(bookId, fp, toWrite) }
            }
            // Two workers pull chapters from one ordered queue.
            // Chapter HTML builds on IO in parallel; each WebView
            // only ever loads its own worker's chapter.
            coroutineScope {
                for (wv in views) {
                    launch {
                        while (!cancelled) {
                            awaitUserIdle()
                            if (cancelled) break
                            val pos = cursor.getAndIncrement()
                            if (pos >= missing.size) break
                            val i = missing[pos]
                            val count = measureOne(wv, i, paged)
                            // Breathe between chapters: two hidden
                            // renderers loading back-to-back starved
                            // the live reader's scroll/turn frames on
                            // weak phones (EPUB lag report 2026-12-17).
                            // Counts are unchanged, just paced.
                            delay(60)
                            if (count != null && count > 0) {
                                batchMutex.withLock {
                                    done[i] = count
                                    batch[i] = count
                                    // Flush early batches fast: the
                                    // estimate freezes once ~5 chapters
                                    // are measured, so the first writes
                                    // must not wait for a full batch.
                                    val threshold = if (done.size < 8) 2 else WRITE_BATCH
                                    if (batch.size >= threshold) flushLocked()
                                }
                            }
                        }
                    }
                }
            }
            batchMutex.withLock { flushLocked() }
        }
        Log.d(TAG, "background pagination pass finished for $bookId")
    }

    /** Polls (cancellably) until the user has been idle; see [isUserActive]. */
    private suspend fun awaitUserIdle() {
        while (!cancelled && isUserActive()) {
            delay(USER_IDLE_POLL_MS)
        }
    }

    /**
     * Order chapters are measured in: the chapter being read
     * first (its count anchors the pill), then a spread sample
     * across the book (quartiles + ends) so the calibration
     * sample the estimate freezes on is representative within
     * the first few measurements instead of front-matter-heavy,
     * then the rest nearest-first from the current chapter.
     */
    private fun measureOrder(done: Map<Int, Int>): List<Int> {
        val n = vm.chapters.size
        if (n == 0) return emptyList()
        val current = vm.index.coerceIn(0, n - 1)
        val priority = listOf(current, n / 4, n / 2, (3 * n) / 4, n - 1, 0)
        val seen = mutableSetOf<Int>()
        val ordered = mutableListOf<Int>()
        for (i in priority) {
            if (i in 0 until n && !done.containsKey(i) && seen.add(i)) ordered += i
        }
        val rest = (0 until n)
            .filter { !done.containsKey(it) && it !in seen }
            .sortedBy { kotlin.math.abs(it - current) }
        ordered += rest
        return ordered
    }

    /** Builds, loads and measures one chapter's standalone document; null on any failure/timeout. */
    private suspend fun measureOne(wv: WebView, chapter: Int, paged: Boolean): Int? {
        val (html, base) = withContext(Dispatchers.IO) {
            runCatching { vm.buildStandaloneChapterHtml(chapter, paged) }.getOrNull()
        } ?: return null

        return withTimeoutOrNull(PER_CHAPTER_TIMEOUT_MS) {
            suspendCancellableCoroutine<Int?> { cont ->
                wv.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        pollUntilReady(wv, chapter, paged, cont)
                    }
                }
                wv.loadDataWithBaseURL(base, html, "text/html", "utf-8", null)
            }
        }
    }

    /** Polls the JS side every 50ms until the chapter's count is final, or gives up on cancellation. */
    private fun pollUntilReady(
        wv: WebView,
        chapter: Int,
        paged: Boolean,
        cont: CancellableContinuation<Int?>,
        lastHeight: Int = -1,
        stablePolls: Int = 0
    ) {
        if (cancelled || !cont.isActive) return
        val js = if (paged) {
            // State and count in one round-trip: 'ready:<pages>'.
            "(function(){try{if(!window.rdrPagerState||window.rdrPagerState()!=='ready')return window.rdrPagerState?window.rdrPagerState():'';return 'ready:'+(window.rdrPageCount?window.rdrPageCount():0);}catch(e){return '';}})();"
        } else {
            // Flow document: report the chapter height only once
            // every image has finished loading. The first height
            // report fires before images settle, so accepting it
            // recorded too-small heights that the live reader
            // later corrected upward chapter by chapter while
            // scrolling — the total kept growing (2026-12-13).
            // The Kotlin side additionally requires the height
            // to be stable across consecutive polls (fonts).
            "(function(){try{var c=document.documentElement.clientHeight||document.body.clientHeight||0;" +
                "if(c<=0)return 'building';" +
                "var im=document.images;for(var i=0;i<im.length;i++){if(!im[i].complete)return 'building';}" +
                "if(document.fonts&&document.fonts.status!=='loaded')return 'building';" +
                "var hh=(window.__rdrHeights&&window.__rdrHeights[$chapter])||0;" +
                "return hh>0?('h'+hh):'building';" +
                "}catch(e){return 'building';}})();"
        }
        wv.evaluateJavascript(js) { raw ->
            if (cancelled || !cont.isActive) return@evaluateJavascript
            val state = raw?.trim('"')
            when {
                state != null && state.startsWith("ready:") -> {
                    val count = state.drop(6).toIntOrNull() ?: 0
                    if (cont.isActive) cont.resume(if (count > 0) count else null)
                }
                state == "torn" -> cont.resume(null)
                !paged && state != null && state.startsWith("h") -> {
                    val height = state.drop(1).toIntOrNull() ?: 0
                    // Images all complete + fonts loaded (JS side),
                    // so one repeated height 80ms later is final;
                    // the old 2x200ms wait added 400ms to every
                    // vertical chapter for no extra safety.
                    val stable = if (height == lastHeight) stablePolls + 1 else 0
                    if (height > 0 && stable >= 1) {
                        if (cont.isActive) cont.resume(height)
                    } else {
                        wv.postDelayed(
                            { pollUntilReady(wv, chapter, paged, cont, height, stable) },
                            80L
                        )
                    }
                }
                else -> {
                    // Still building (or JS not ready yet) — try again shortly.
                    wv.postDelayed({ pollUntilReady(wv, chapter, paged, cont) }, 50L)
                }
            }
        }
    }

    /**
     * Creates the hidden WebView, attached to the activity's real
     * window (off-screen) so it measures/lays out to a genuine
     * non-zero size — see the class doc for why an unattached
     * WebView is not reliable here. Returns null if the context
     * is not (or no longer) backed by a live Activity (e.g. the
     * screen was already torn down), in which case the whole pass
     * is simply skipped rather than risking a half-attached view.
     */
    private fun createWebView(wCss: Int, hCss: Int): WebView? {
        val activity = context.unwrapActivity() ?: return null
        val root = activity.window?.decorView as? ViewGroup ?: return null
        val density = context.resources.displayMetrics.density.takeIf { it > 0f } ?: 1f
        val wPx = (wCss * density).roundToInt().coerceAtLeast(50)
        val hPx = (hCss * density).roundToInt().coerceAtLeast(120)

        val frame = FrameLayout(activity).apply {
            // Off-screen, not zero-size and not View.GONE: both of
            // those would make the WebView measure to 0x0 and the
            // pager would refuse every build (Wpx<50||Hpx<120) and
            // sit retrying forever. A huge negative translation
            // keeps it fully outside the visible window while it
            // still gets a real layout pass at the target size.
            translationX = -100_000f
        }
        val wv = WebView(activity).apply {
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = false
            settings.allowFileAccess = true
            settings.allowContentAccess = true
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.defaultTextEncodingName = "utf-8"
            // No zoom, no selection UI, no link navigation needed —
            // this WebView is never shown and never touched.
            settings.setSupportZoom(false)
        }
        frame.addView(wv, FrameLayout.LayoutParams(wPx, hPx))
        // Attaching to the real decorView with exact LayoutParams is
        // enough: the window's own layout pass (triggered by addView)
        // measures/lays out both frame and wv to wPx x hPx before the
        // next frame, which is well before loadDataWithBaseURL's
        // onPageFinished can fire. No manual measure()/layout() call
        // needed (or safe to rely on) on a view already attached to
        // a live window — the next real pass would just override it.
        root.addView(frame, ViewGroup.LayoutParams(wPx, hPx))
        hosts += frame
        webViews += wv
        return wv
    }

    /** Stops the pass and frees the hidden WebViews; safe to call more than once. */
    fun cancel() {
        if (cancelled) return
        cancelled = true
        val views = webViews.toList()
        webViews.clear()
        val frames = hosts.toList()
        hosts.clear()
        for (wv in views) {
            wv.stopLoading()
            wv.webViewClient = WebViewClient()
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.destroy()
        }
        for (frame in frames) {
            (frame.parent as? ViewGroup)?.removeView(frame)
        }
    }
}

private fun Context.unwrapActivity(): Activity? {
    var ctx = this
    while (ctx is android.content.ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return ctx as? Activity
}
