package com.novelfa.reader.reader

import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.text.Html
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.SubscriptSpan
import android.text.style.SuperscriptSpan
import android.text.style.URLSpan
import android.text.style.UnderlineSpan
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.view.ViewTreeObserver
import com.novelfa.reader.R
import com.novelfa.reader.data.BookRepository
import com.novelfa.reader.data.FontStore
import com.novelfa.reader.data.PrefsStore
import com.novelfa.reader.data.ReaderExtrasStore
import com.novelfa.reader.domain.localizedDigits
import com.novelfa.reader.domain.readerUiModeOf
import com.novelfa.reader.domain.perfProfileOf
import com.novelfa.reader.domain.particlesAllowed
import com.novelfa.reader.domain.ReaderUiMode
import com.novelfa.reader.domain.rememberPersianUi
import com.novelfa.reader.data.TextBookmark
import com.novelfa.reader.data.TextHighlight
import com.novelfa.reader.data.TextQuote
import com.novelfa.reader.data.sha256OfFile
import com.novelfa.reader.parser.BookFormat
import com.novelfa.reader.parser.PdfImageBook
import com.novelfa.reader.parser.engine.ArchiveCandidate
import com.novelfa.reader.parser.engine.ZipEngine
import com.novelfa.reader.parser.engine.ZipKind
import com.novelfa.reader.settings.SupportDialog
import com.novelfa.reader.settings.SupportTracker
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import com.novelfa.reader.theme.AppIcon
import com.novelfa.reader.theme.AppIconKind
import com.novelfa.reader.theme.Themes
import com.novelfa.reader.theme.hexToColor
import com.novelfa.reader.theme.ThemePreviewCard
import kotlin.math.roundToInt
import com.novelfa.reader.findActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import androidx.compose.material3.rememberDrawerState
import coil.compose.AsyncImage
import com.novelfa.reader.domain.CharacterThemes
import com.novelfa.reader.theme.ParticleLayer
import com.novelfa.reader.data.PrefsStoreRankPrefs
import com.novelfa.reader.domain.XpContentKeyResolver
import com.novelfa.reader.domain.XpStore
import com.novelfa.reader.theme.characterPages

/**
 * Route `reader/{bookId}`: top bar (dir-aware chapter title + position
 * text, reading-mode picker), WebView, bottom bar (prev/next, font size +/-,
 * spacing dialog, chapter list drawer). Errors surface via snackbar with
 * R.string messages (fa "خطا در نمایش فصل:\n" equivalents, Task 4 map).
 */
/** Highlight colors offered for text highlights (light fills, so the mark text stays dark). */
private val HIGHLIGHT_COLORS = listOf("#FFE45E", "#F8BBD0", "#C8E6C9", "#BBDEFB", "#E1BEE7")

/**
 * Mutable machinery for the vertical in-section restore (see
 * SectionPosition.kt). Deliberately NOT Compose state: it is mutated
 * from WebView bridge callbacks and must not recompose the reader.
 * All generation fields are docGen values, so a new document makes
 * every stale entry fail its comparison on its own — no reset needed.
 */
private class SectionRestoreTracker {
    /** Latest position written to the store (the restore source of truth). */
    var saved: SectionPosition? = null
    /** Latest position reported by the page, before the save throttle. */
    var lastReported: SectionPosition? = null
    var lastSaveMs: Long = 0L
    /** Doc generation the initial restore ran for (-1 = none). */
    var restoredGen: Int = -1
    /** Doc generation a user scroll (scrollTop > 0) was seen in. */
    var scrolledGen: Int = -1
    /** Doc generation a restore scrollTop was captured for. */
    var appliedGen: Int = -1
    /** scrollTop the restore landed on (from the restore JS result). */
    var appliedTop: Int? = null
    /** Document height when the restore top was captured. */
    var appliedHeight: Int? = null
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ReaderScreen(
    bookId: String,
    repo: BookRepository,
    onClose: () -> Unit,
    // Task 8: optional support-reminder tracker. While a book is open, every
    // 10s of foreground reading accumulates (like the WPF DispatcherTimer);
    // at the 30min threshold the dialog shows once and the counter resets.
    support: SupportTracker? = null
) {
    val context = LocalContext.current
    val faUi = rememberPersianUi()
    val clipboard = LocalClipboardManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    // Reader page theme is stored per book (WPF parity), unlike the global
    // app theme — an Activity context here would leak on recreation.
    val prefs = remember(context) { PrefsStore(context.applicationContext) }
    // In-book text search + highlights (SEARCH_JS / SELECT_JS).
    val extrasStore = remember(context) { ReaderExtrasStore(context.applicationContext) }

    var vm by remember { mutableStateOf<ReaderViewModel?>(null) }
    // Conversion progress for the loading UI: (pages done, pages
    // total) of the PDF text parse / image preload. Null = nothing
    // to report (EPUB, cached opens). Only ever moves forward: the
    // text phase and the render phase each count from zero, and a
    // backward jump would look like the bar rewinding.
    var convertProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    // True while an in-place book's source is being prepared
    // (working-copy materialization for `content://` sources):
    // for a big file this is a long phase with otherwise zero
    // feedback — a bare spinner that cannot be told apart from
    // a stuck reader. Copy books resolve instantly, so this
    // flag is never visible for them.
    var preparingFile by remember { mutableStateOf(false) }
    // XP flush on reader exit: the close button flushes first and only
    // then navigates home (so the home celebration sees the final unit);
    // system-back/gesture exits hit the DisposableEffect safety net below
    // (independent scope, because the composition scope is cancelled on
    // dispose — a missed flush there only delays the celebration, it never
    // loses XP, because celebratedXp stays behind totalXp).
    val xpFlushScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.IO) }
    // Vertical in-section restore machinery (see SectionPosition.kt):
    // one remembered tracker (not state — bridge callbacks mutate it
    // and must not recompose the reader).
    val sectionTracker = remember { SectionRestoreTracker() }
    /**
     * Forces the latest reported in-section position to the store
     * (vertical mode only), bypassing the 500ms save throttle — a
     * close right after a fling used to lose the last fraction.
     */
    suspend fun flushSectionPosition(target: ReaderViewModel? = vm) {
        val v = target ?: return
        if (v.readingMode != ReadingMode.CONTINUOUS_VERTICAL) return
        val pos = sectionTracker.lastReported ?: return
        extrasStore.setSectionPosition(bookId, pos.chapter, pos.fraction)
    }
    fun closeReader() {
        scope.launch {
            runCatching { vm?.xpFlush() }
            // The paged anchor is throttled (500ms) on turns; a close
            // right after a turn used to lose the last page. Flush it
            // here, forced, so closing never loses the position.
            runCatching { vm?.flushPagedAnchor() }
            // Same for the vertical in-section position.
            runCatching { flushSectionPosition() }
            onClose()
        }
    }
    DisposableEffect(vm) {
        // Capture the VM this effect started with: reading the
        // state in onDispose flushed the NEW vm the moment it
        // replaced the old one, clearing the first chapter's
        // dwell clock and losing that XP for the session.
        val captured = vm
        onDispose {
            if (captured != null) xpFlushScope.launch {
                runCatching { captured.xpFlush() }
                runCatching { captured.flushPagedAnchor() }
                runCatching { flushSectionPosition(captured) }
            }
        }
    }
    var loadError by remember { mutableStateOf(false) }
    // The technical cause of a failed open (exception message):
    // the error screen used to show only the bare "خطا در باز
    // کردن کتاب:" prefix, so a book that failed to open could
    // never say WHY on the phone — and the user cannot send
    // logcat, so the reason alone is not enough (same pattern
    // as OpenExternalResult.Failed's detail).
    var loadErrorDetail by remember { mutableStateOf<String?>(null) }
    // Multi-book ZIP archives: the candidates the archive engine
    // found, and the one the user picked. Null candidates = not a
    // multi-book archive (or not checked yet); a null pick with
    // non-null candidates = the choice dialog is showing and the
    // load below is waiting for it, instead of guessing a book.
    var zipCandidates by remember { mutableStateOf<List<ArchiveCandidate>?>(null) }
    var zipCandidate by remember { mutableStateOf<ArchiveCandidate?>(null) }
    var pageHtml by remember { mutableStateOf("") }
    // Serialises chapter jumps (see gotoChapter): a second tap while a
    // chapter is still loading must not start a second load.
    val gotoChapterMutex = remember { Mutex() }
    var pendingLastPage by remember { mutableStateOf(false) }
    // Pager-recovery guard (see recoverPagerTurn): the chapter index
    // whose pager already got its one reload; reset in gotoChapter
    // whenever the chapter actually changes.
    var pagerReloadTriedIndex by remember { mutableStateOf(-1) }
    // Guard-spent message guard (same reset rule): the chapter index
    // the "pagination failed" notice was already shown for.
    var pagerFailedShownIndex by remember { mutableStateOf(-1) }
    // Last JS pager-teardown reason (via the onPagerError bridge),
    // shown in the recovery notices so a still-dead reader is
    // diagnosable instead of a mystery.
    var lastPagerError by remember { mutableStateOf<String?>(null) }
    // Paged-mode page indicator (ComicScreen "page move preview"
    // analogue for text): the current page and the chapter's page
    // count, read from the pager's own rdrCurrentPage/rdrPageCount
    // (0/0 = unknown, e.g. while a chapter is loading). Reset in
    // gotoChapter so a stale chapter's numbers never show on the new
    // chapter, and refreshed on page-finish and on every turn.
    var pagedPage by remember { mutableIntStateOf(0) }
    var pagedPageCount by remember { mutableIntStateOf(0) }
    // Vertical-mode pill numbers come only from summed chapter
    // heights (verticalBookPageNumbers); there is deliberately no
    // document-geometry state here — ceil(stitchedHeight/viewport)
    // grew with every stitch while scrolling (2026-12-13).
    // Latest vertical in-section position as Compose state (the
    // tracker itself is deliberately NOT state): drives the
    // vertical book-wide pill. Set from onSectionPos, cleared on
    // a new document.
    var verticalSection by remember { mutableStateOf<SectionPosition?>(null) }
    // True once the live document has finished loading. A turn that
    // finds rdrTurn missing WHILE the page is still loading must wait
    // (like a 'busy' turn), not recover: recovery reloads the chapter,
    // which cancels the in-flight load, and a tap during the reload
    // then sees a missing rdrTurn again — a "turn -> reload -> turn
    // -> pagination failed" loop on a chapter whose pager was never
    // actually broken. Set false by onPageStarted, true by
    // onPageFinished; only a missing rdrTurn on a LOADED document
    // means a pager-less page and earns a recovery.
    var pageLoaded by remember { mutableStateOf(false) }
    // True once the live document's pager has torn down (JS
    // teardown): the chapter stays readable as a scrolling page, but
    // its page numbers are dead — the bridge must stop feeding the
    // indicator from scroll geometry, or the pill shows a stale
    // "1/60" over a pager that no longer exists. Reset by gotoChapter
    // and by onPageStarted (a new document gets a fresh pager).
    var pagerTornDown by remember { mutableStateOf(false) }
    // Fragment to land on after a cross-chapter in-book link opens its
    // chapter; applied (and cleared) by the onPageFinished hook.
    var pendingAnchor by remember { mutableStateOf<String?>(null) }
    // Text-point anchor ("li:tok") to restore after a same-chapter
    // reload (open, mode switch, settings reload): set by
    // onPageStarted from the ViewModel's saved anchor for this
    // chapter, applied (and cleared) by onPageFinished. A chapter
    // change clears the ViewModel anchor first, so a new chapter
    // never inherits the previous chapter's anchor.
    var pendingAnchorFrag by remember { mutableStateOf<String?>(null) }
    // Paged-mode "pages are being built" state: true from onPageStarted
    // until the pager first reports a page count (or tears down).
    // While true the page pill is replaced by a "preparing" pill, so
    // a building chapter never looks like a blank, dead reader —
    // ReadEra's EventPagesReady idea, in native form.
    var pagerBuilding by remember { mutableStateOf(false) }
    var pageBase by remember { mutableStateOf<String?>(null) }
    var rev by remember { mutableIntStateOf(0) }
    var webView by remember { mutableStateOf<android.webkit.WebView?>(null) }
    // Declared here (not with the chrome below) because the
    // page-count fingerprint needs it: the canonical counting
    // viewport is the bars-visible size, so toggling fullscreen
    // must not change the fingerprint (2026-12-13).
    var fullscreenUi by rememberSaveable { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    // Smart reading prefs (upstream SmartSettings): collected here so
    // the engine, the eye-care overlay and the ETA all read the same
    // values; the settings screen writes them.
    val smartAutoScrollMode by prefs.smartAutoScrollMode.collectAsState(initial = "off")
    val smartAutoScrollInterval by prefs.smartAutoScrollInterval.collectAsState(initial = 2.0)
    val smartAutoScrollStep by prefs.smartAutoScrollStep.collectAsState(initial = 45)
    val smartAutoScrollSpeed by prefs.smartAutoScrollSpeed.collectAsState(initial = 45)
    val smartAutoScrollAutoNext by prefs.smartAutoScrollAutoNext.collectAsState(initial = true)
    val smartAutoScrollPause by prefs.smartAutoScrollPause.collectAsState(initial = true)
    val smartEyeWarmth by prefs.smartEyeWarmth.collectAsState(initial = 0)
    val smartBrightness by prefs.smartBrightness.collectAsState(initial = 100)
    val smartWpm by prefs.smartWpm.collectAsState(initial = 210)
    // Auto-scroll engine state (upstream SmartWebBridge.__smartAutoScroll):
    // running = the user started it from the mode dialog; the engine
    // stops it at the end of the book, or of a chapter with auto-next
    // off. The mode pref stays, so one tap restarts it.
    var autoScrollRunning by remember { mutableStateOf(false) }
    // Remaining minutes in the current chapter at the Smart WPM, or
    // null while unknown (chapter not counted yet).
    var etaMinutes by remember { mutableStateOf<Int?>(null) }
    // Auto-scroll runtime (plain holder, see Smart.kt): the scroll
    // reporter fires every 200 ms and must not recompose the reader.
    val autoScrollRuntime = remember { AutoScrollRuntime() }
    // Footnote popup (see handleFootnoteTap): the resolved note, or
    // null when no popup is shown. The setting itself lives on the
    // ViewModel (v.footnotePopup) and in PrefsStore.
    var footnoteNote by remember { mutableStateOf<FootnotePopup?>(null) }
    // Moon+ Reader anchored bubble (see FootnoteBubble): the tap
    // point in CSS px (= dp) the note was opened from, the reading
    // area size and the bubble's measured size (px) for anchoring,
    // and the spring scale (pop-in/out, pivoting at the tail).
    // lastFootnoteNote keeps the note visible while the scale-out
    // exit plays after footnoteNote is cleared.
    var footnoteTap by remember { mutableStateOf(Offset.Zero) }
    var footnoteAreaSize by remember { mutableStateOf(IntSize.Zero) }
    var footnoteBubbleSize by remember { mutableStateOf(IntSize.Zero) }
    var lastFootnoteNote by remember { mutableStateOf<FootnotePopup?>(null) }
    val footnoteScale = remember { Animatable(0f) }
    // ScrollTop of the last onScroll report: a scroll (top changes)
    // dismisses the bubble, but a height-only change (images
    // settling) must not — the note stays readable.
    var lastFootnoteScrollTop by remember { mutableIntStateOf(-1) }
    // When the bubble opened: scroll momentum from the opening tap
    // must not dismiss it in the same instant (vertical mode —
    // the bubble "never appeared", phone report 2026-12-13).
    var footnoteOpenedAt by remember { mutableLongStateOf(0L) }
    var lastFootnoteHref by remember { mutableStateOf("") }
    var lastFootnoteTapAt by remember { mutableLongStateOf(0L) }
    // Spring pop-in/out for the footnote bubble (Moon+ Reader's jelly
    // scale, stiffness 200 / damping 0.625, pivoting at the tail).
    // One animator only: dismissing just clears footnoteNote and
    // this animates to 0; the bubble stays composed while the scale
    // is above zero, showing lastFootnoteNote through the exit.
    LaunchedEffect(footnoteNote) {
        if (footnoteNote != null) lastFootnoteNote = footnoteNote
        footnoteScale.animateTo(
            if (footnoteNote != null) 1f else 0f,
            spring(dampingRatio = 0.625f, stiffness = 200f)
        )
    }
    // Back dismisses the footnote bubble first (Moon+ Reader: back
    // hides the popup before leaving the reader).
    BackHandler(enabled = footnoteNote != null) {
        footnoteNote = null
    }
    var supportOpen by remember { mutableStateOf(false) }
    // In-book text search + highlights (SEARCH_JS / SELECT_JS).
    val highlights by extrasStore.highlights(bookId).collectAsState(initial = emptyList())
    // Book-wide page count (phase 2, see BookPageCount.kt): the
    // cached per-chapter final totals for the current layout
    // fingerprint. The fingerprint changes with any layout input
    // (font, spacing, viewport), so the collected map is always
    // this layout's map — a stale layout's counts never show.
    // Canonical counting viewport (CSS px): the WebView size with
    // the reader chrome VISIBLE — the only size the page pill is
    // ever shown at. The Scaffold bars resize the WebView when
    // fullscreen toggles, and the old fingerprint used the live
    // size, so every toggle switched to a different (empty) count
    // map, restarted the background pass after its start delay,
    // and the pill fell back to estimates from the few chapters
    // counted since — the total jumped and grew while scrolling
    // (2026-12-13). Recording the size only while the chrome is
    // visible keeps one fingerprint per layout all session.
    var canonicalViewport by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    fun pageCountFingerprint(): String {
        val v = vm ?: return ""
        val (w, h) = canonicalViewport ?: return ""
        if (w <= 0 || h <= 0) return ""
        return v.layoutSettingsKey() + "|${w}x$h"
    }
    // Track the bars-visible size. A keyboard-open shrink is not a
    // layout change: ignore heights far below the recorded one
    // (chrome is ~112dp; a keyboard eats ~40% of the screen).
    LaunchedEffect(webView, fullscreenUi, rev) {
        if (fullscreenUi) return@LaunchedEffect
        val wv = webView ?: return@LaunchedEffect
        val density = context.resources.displayMetrics.density.takeIf { it > 0f } ?: 1f
        // The WebView may not be laid out yet on the first frame.
        repeat(20) {
            if (wv.width > 0 && wv.height > 0) {
                val w = (wv.width / density).roundToInt()
                val h = (wv.height / density).roundToInt()
                val cur = canonicalViewport
                // Set once per width: height wobble during opening
                // (bars animating in) must not change the
                // fingerprint mid-session and reset the count map.
                // A width change (rotation) is a real new layout.
                if (cur == null || w != cur.first) {
                    canonicalViewport = w to h
                }
                return@LaunchedEffect
            }
            delay(100)
        }
    }
    val pageCountFp = pageCountFingerprint()
    val chapterCounts by remember(pageCountFp) {
        extrasStore.chapterPageCounts(bookId, pageCountFp)
    }.collectAsState(initial = emptyMap())
    // Vertical-mode chapter HEIGHTS (CSS px): the same per-layout
    // map shape as chapterCounts, but keyed by a fingerprint with
    // a "|verticalH" suffix — a chapter's paged pages and its
    // vertical height are different numbers and must never share
    // one map (the old "|vertical" map held whole-screen counts;
    // a new suffix keeps those stale values out). Collected live
    // like chapterCounts, so a recorded height reaches the pill
    // without reopening the book.
    val verticalFp = pageCountFp + "|verticalH"
    val verticalChapterCounts by remember(verticalFp) {
        extrasStore.chapterPageCounts(bookId, verticalFp)
    }.collectAsState(initial = emptyMap())
    // Per-chapter calibration weight for the page-count estimate
    // (see BookPageCount.kt): plain-text length, computed once on
    // IO. File bytes are only the stopgap until that lands —
    // markup/CSS/image-reference density made byte-calibrated
    // estimates jump while scrolling (2026-12-13).
    val chapterBytes = remember(vm?.chapters) {
        vm?.chapters?.map { it.file.length() } ?: emptyList()
    }
    var chapterWeights by remember(vm) { mutableStateOf<List<Long>?>(null) }
    LaunchedEffect(vm) {
        val v = vm ?: return@LaunchedEffect
        chapterWeights = runCatching { v.chapterTextLengths() }.getOrNull()
    }
    // Null until text lengths land: showing a byte-calibrated
    // estimate first and a text-calibrated one a second later was
    // itself a visible total jump (2026-12-13). No pill / chapter-
    // local numbers until the real weights are ready.
    val estimateWeights = chapterWeights?.takeIf { it.size == chapterBytes.size }
    // Frozen estimate models (2026-12-14): while chapters are
    // still being measured, the pill computes from a snapshot
    // taken once the calibration sample is decent — otherwise
    // every background batch recalibrated the ratio and the
    // total staircased upward while scrolling. The snapshot is
    // dropped only when the live map is complete (exact), so the
    // total moves at most once: estimate -> exact.
    var frozenPagedCounts by remember(pageCountFp) {
        mutableStateOf<Map<Int, Int>?>(null)
    }
    var frozenVerticalCounts by remember(verticalFp) {
        mutableStateOf<Map<Int, Int>?>(null)
    }
    LaunchedEffect(chapterCounts, estimateWeights) {
        val w = estimateWeights ?: return@LaunchedEffect
        if (frozenPagedCounts == null &&
            calibrationSampleReady(chapterCounts, w)
        ) {
            frozenPagedCounts = chapterCounts
        }
    }
    LaunchedEffect(verticalChapterCounts, estimateWeights) {
        val w = estimateWeights ?: return@LaunchedEffect
        if (frozenVerticalCounts == null &&
            calibrationSampleReady(verticalChapterCounts, w)
        ) {
            frozenVerticalCounts = verticalChapterCounts
        }
    }
    val pagedCountsForPill = if (
        estimateWeights != null &&
        chapterCounts.size >= estimateWeights.size
    ) chapterCounts else frozenPagedCounts ?: emptyMap()
    val verticalCountsForPill = if (
        estimateWeights != null &&
        verticalChapterCounts.size >= estimateWeights.size
    ) verticalChapterCounts else frozenVerticalCounts ?: emptyMap()
    // Exact book-wide page numbers (2026-11-23: "the total page
    // count changes every time I scroll" — see BookPageCount.kt's
    // doc comment and BackgroundPaginator's). Once the real WebView
    // has a real size (pageCountFp is non-empty only then), silently
    // paginate every not-yet-measured chapter in a hidden WebView so
    // chapterCounts/verticalChapterCounts above fill in for real
    // instead of staying on the shifting byte-ratio estimate. Keyed
    // on (vm, pageCountFp): a new book, or any layout/viewport change
    // that changes the fingerprint, cancels the old pass (its counts
    // would be for the wrong layout) and starts a fresh one — cheap
    // because finished chapters are read back from the store first
    // and skipped.
    LaunchedEffect(vm, pageCountFp) {
        val v = vm ?: return@LaunchedEffect
        if (pageCountFp.isEmpty()) return@LaunchedEffect
        // Measure at the canonical (bars-visible) viewport, never
        // the live size: a pass started in fullscreen would record
        // counts for a viewport the pill never shows.
        val (wCss, hCss) = canonicalViewport ?: return@LaunchedEffect
        if (wCss <= 0 || hCss <= 0) return@LaunchedEffect
        val paginator = BackgroundPaginator(context, v, bookId, extrasStore)
        try {
            paginator.run(wCss, hCss)
        } finally {
            paginator.cancel()
        }
    }
    // Recent searches for this book (ReadEra's history list):
    // newest first, shown under the field while no results are
    // shown; tap re-runs, long-press deletes one entry.
    val searchHistory by extrasStore.searchHistory(bookId).collectAsState(initial = emptyList())
    var searchOpen by remember { mutableStateOf(false) }
    // Search-field focus: the keyboard must stay up while the user
    // refines a query — submitting a search (magnifier tap, IME
    // search key) moves focus off the field, which hides the keyboard
    // with no way back except tapping the field again. The requester
    // re-focuses the field after every submit, and on open.
    val searchFocusRequester = remember { FocusRequester() }
    var searchQuery by remember { mutableStateOf("") }
    var searchCount by remember { mutableIntStateOf(0) }
    var searchIndex by remember { mutableIntStateOf(-1) }
    var searchChap by remember { mutableIntStateOf(-1) }
    var searchBookBusy by remember { mutableStateOf(false) }
    var searchBookResults by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    var searchBookShown by remember { mutableStateOf(false) }
    var pendingSearchQuery by remember { mutableStateOf<String?>(null) }
    // Exact match to land on after a chapter jump from a results
    // row (index inside that chapter); null means the first match.
    var pendingSearchIndex by remember { mutableStateOf<Int?>(null) }
    // Chapter the pending search belongs to: onPageFinished only
    // runs it when the chapter that just loaded is this one —
    // the same chapter check the bookmark and quote landings
    // have. A pending from a failed jump is dropped, not run in
    // whatever chapter loads next.
    var pendingSearchChapter by remember { mutableIntStateOf(-1) }
    // Text-reader bookmarks (chapter + in-section fraction, see
    // TextBookmark): the toggle in the top bar marks the current
    // chapter, the list lives in the section drawer. One bookmark
    // per chapter — toggling a chapter that already has one
    // removes it.
    val textBookmarks by extrasStore.textBookmarks(bookId).collectAsState(initial = emptyList())
    var bookmarksOpen by remember { mutableStateOf(false) }
    // Saved quotes (selection menu → Quote, ReadEra model): the
    // selected text + its chapter char offsets, so the quotes
    // list can jump back to the passage. Listed from the drawer,
    // next to Bookmarks (ReadEra groups Contents / Bookmarks /
    // Quotes in one place).
    val quotes by extrasStore.quotes(bookId).collectAsState(initial = emptyList())
    var quotesOpen by remember { mutableStateOf(false) }
    var quoteCardData by remember { mutableStateOf<QuoteCardData?>(null) }
    // A quote jump waiting for its chapter to load (same pattern
    // as pendingBookmarkPos): consumed in onPageFinished.
    var pendingQuote by remember { mutableStateOf<TextQuote?>(null) }
    // Bookmark to land on after its chapter loads (set by
    // jumpToBookmark, consumed and cleared by onPageFinished);
    // a jump inside the already-loaded document never sets it.
    var pendingBookmarkPos by remember { mutableStateOf<SectionPosition?>(null) }
    var selectionActive by remember { mutableStateOf(false) }
    // The highlight the live selection overlaps (SELECT_JS):
    // its data-hl id, or "" when the selection touches none.
    // Drives the delete button in the highlight bar.
    var selectedHighlightId by remember { mutableStateOf("") }
    var tappedHighlightId by remember { mutableStateOf<String?>(null) }

    /** Snippet with the match highlighted, same yellow as the in-page current match (#FFD400). */
    fun annotatedSnippet(result: SearchResult): AnnotatedString = buildAnnotatedString {
        append(result.snippet.substring(0, result.matchStart.coerceIn(0, result.snippet.length)))
        val end = (result.matchStart + result.matchLength).coerceIn(0, result.snippet.length)
        withStyle(SpanStyle(background = Color(0xFFFFD400), color = Color.Black)) {
            append(result.snippet.substring(result.matchStart.coerceIn(0, result.snippet.length), end))
        }
        append(result.snippet.substring(end))
    }

    fun highlightsJson(list: List<TextHighlight>): String =
        "[" + list.joinToString(",") {
            "{\"ch\":${it.chapter},\"s\":${it.start},\"e\":${it.end},\"c\":\"${it.color}\"}"
        } + "]"

    /**
     * Asks the JS for the page of every in-chapter match and
     * fills it into this chapter's result rows (1-based). Rows
     * of other chapters keep no page until their chapter is
     * loaded; in vertical mode every entry is -1, so every row
     * keeps the chapter title instead.
     */
    fun querySearchPages(chap: Int) {
        val wv = webView ?: return
        wv.evaluateJavascript("window.rdrSearchPages($chap);") { raw ->
            val pages = ReaderSearchText.parsePageList(raw)
            if (pages.isEmpty()) return@evaluateJavascript
            searchBookResults = searchBookResults.map { r ->
                if (r.chapter != chap) return@map r
                val p = pages.getOrNull(r.matchIndex) ?: return@map r
                if (p >= 0) r.copy(page = p + 1) else r
            }
        }
    }

    fun runInChapterSearch(query: String, matchIndex: Int = 0, jumpToFirst: Boolean = true) {
        val v = vm ?: return
        val chap = v.index
        val wv = webView ?: return
        val q = query.trim()
        if (q.isEmpty()) {
            wv.evaluateJavascript("window.rdrSearchClear();", null)
            searchCount = 0
            searchIndex = -1
            searchChap = -1
            return
        }
        searchChap = chap
        wv.evaluateJavascript(
            "window.rdrSearchAll('${HtmlText.escapeForJs(q)}', $chap);"
        ) { result ->
            val count = result?.trim()?.trim { it == '"' }?.toIntOrNull() ?: 0
            searchCount = count
            if (count > 0) {
                // jumpToFirst=false only marks + counts (submitting
                // a search lists results, it does not move the
                // page); the exact jump happens on a row tap.
                searchIndex = if (jumpToFirst) matchIndex.coerceIn(0, count - 1) else -1
                if (jumpToFirst) {
                    wv.evaluateJavascript("window.rdrSearchGo($searchIndex, $chap);", null)
                }
                querySearchPages(chap)
            } else {
                searchIndex = -1
            }
        }
    }

    fun goToSearchMatch(i: Int) {
        val chap = searchChap
        if (chap < 0) return
        searchIndex = i
        webView?.evaluateJavascript("window.rdrSearchGo($i, $chap);", null)
    }

    fun clearSearch() {
        webView?.evaluateJavascript("window.rdrSearchClear();", null)
        searchQuery = ""
        searchCount = 0
        searchIndex = -1
        searchChap = -1
        searchBookResults = emptyList()
        searchBookShown = false
        // A jump from a results row can still be in flight (its
        // chapter loading): dropping the pending stops it landing
        // in the chapter that loads next.
        pendingSearchQuery = null
        pendingSearchIndex = null
        pendingSearchChapter = -1
    }

    var searchJob by remember { mutableStateOf<Job?>(null) }

    fun searchWholeBook() {
        val v = vm ?: return
        val q = searchQuery.trim()
        if (q.isEmpty()) return
        // Recorded on submit (like ReadEra), never on keystroke.
        scope.launch { extrasStore.addSearchHistory(bookId, q) }
        searchJob?.cancel()
        searchBookBusy = true
        searchBookShown = true
        searchJob = scope.launch {
            val results = mutableListOf<SearchResult>()
            for (i in v.chapters.indices) {
                // A cancelled (superseded) search must stop, not
                // keep walking chapters and overwrite the newer
                // search's results: runCatching would swallow
                // the CancellationException from plainText, so
                // rethrow it and check between chapters too.
                ensureActive()
                val text = try {
                    v.plainText(i)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                } ?: continue
                val occurrences = ReaderSearchText.findOccurrences(
                    text, q, ReaderSearchText.MAX_SEARCH_RESULTS - results.size
                )
                for ((j, occ) in occurrences.withIndex()) {
                    val (snippet, matchStart) = ReaderSearchText.snippetFor(text, occ.offset, occ.length)
                    results += SearchResult(i, j, snippet, matchStart, occ.length)
                    if (results.size >= ReaderSearchText.MAX_SEARCH_RESULTS) break
                }
                if (results.size >= ReaderSearchText.MAX_SEARCH_RESULTS) break
            }
            ensureActive()
            searchBookResults = results
            searchBookBusy = false
            // Mark + count + page the open chapter's hits (no jump:
            // submitting lists results, it does not move the page),
            // so its rows show page numbers right away and
            // prev/next work without a jump first.
            if (results.any { it.chapter == v.index }) {
                runInChapterSearch(q, jumpToFirst = false)
            }
        }
    }

    /**
     * The current reading position as a bookmark identity
     * (chapter + fraction): vertical mode reads the scroll
     * reporter's latest position (chapter top when nothing has
     * been reported yet); paged mode derives the fraction from
     * the current paged page — (page - 1) / pageCount, the top
     * of that page inside its chapter. Null only before the book
     * is open.
     */
    fun currentBookmarkPosition(): SectionPosition? {
        val v = vm ?: return null
        return if (v.readingMode == ReadingMode.CONTINUOUS_VERTICAL) {
            sectionTracker.lastReported ?: SectionPosition(v.index, 0f)
        } else {
            val frac = if (pagedPageCount > 0 && pagedPage in 1..pagedPageCount) {
                (pagedPage - 1).toFloat() / pagedPageCount
            } else {
                0f
            }
            SectionPosition(v.index, frac)
        }
    }

    fun toggleCurrentBookmark() {
        val pos = currentBookmarkPosition() ?: return
        val v = vm
        if (v != null && v.readingMode == ReadingMode.PAGED_HORIZONTAL) {
            // Capture the exact text point (li:tok) so the bookmark
            // lands on the same sentence after font/page changes
            // (upstream 1.3.6), not just the same fraction.
            webView?.evaluateJavascript(
                "(function(){try{return window.rdrCurrentAnchor ? window.rdrCurrentAnchor() : '';}catch(e){return '';}})();"
            ) { raw ->
                val anchor = raw?.trim()?.trim('"')?.takeIf {
                    it.matches(Regex("\\d+:\\d+"))
                }
                scope.launch {
                    extrasStore.toggleTextBookmark(
                        bookId, pos.chapter, pos.fraction, anchor
                    )
                }
            } ?: scope.launch {
                extrasStore.toggleTextBookmark(bookId, pos.chapter, pos.fraction)
            }
        } else {
            scope.launch {
                extrasStore.toggleTextBookmark(bookId, pos.chapter, pos.fraction)
            }
        }
    }

    /**
     * Asks the live pager to show the page the fraction names
     * (0-based). The fraction must be resolved against the FINAL
     * page total, so the call goes through rdrGoToBookmark:
     * while the pager is still building (pages.length partial)
     * it queues the fraction and __rdrAfterBuild turns to it
     * once the build finishes — the same deferral the pending
     * quote already uses. The old rdrPageCount math stays as a
     * fallback for documents built before the new function
     * existed (a torn-down chapter can still hold one).
     */
    fun goToBookmarkPage(fraction: Float) {
        val wv = webView ?: return
        val frac = "%.4f".format(Locale.US, fraction.coerceIn(0f, 0.999f))
        wv.evaluateJavascript(
            "(function(){try{if(window.rdrGoToBookmark){window.rdrGoToBookmark($frac);return 'ok';}" +
                "if(window.rdrPageCount&&window.rdrGoToPage)" +
                "{var c=window.rdrPageCount();if(c>0)" +
                "{window.rdrGoToPage(Math.min(c-1,Math.floor($frac*c)));return 'ok';}}" +
                "return 'no';}catch(e){return 'err';}})();",
            null
        )
    }

    fun createHighlight(color: String) {
        val wv = webView ?: return
        wv.evaluateJavascript("window.rdrHighlightSelection('$color');") { raw ->
            val id = raw?.trim()?.trim { it == '"' } ?: ""
            if (id.isEmpty()) return@evaluateJavascript
            val chap = id.substringBefore(':').toIntOrNull() ?: return@evaluateJavascript
            val range = id.substringAfter(':').split('-')
            if (range.size != 2) return@evaluateJavascript
            val s = range[0].toIntOrNull() ?: return@evaluateJavascript
            val e = range[1].toIntOrNull() ?: return@evaluateJavascript
            val hl = TextHighlight(chap, s, e, color)
            scope.launch { extrasStore.upsertHighlight(bookId, hl) }
            // The selection now belongs to the NEW mark, whose id
            // the JS reports only on the next selection change:
            // clear the bar's delete target instead of leaving a
            // stale id that would delete the wrong highlight.
            selectedHighlightId = ""
        }
    }

    fun parseHighlightId(id: String): TextHighlight? {
        val chap = id.substringBefore(':').toIntOrNull() ?: return null
        val range = id.substringAfter(':').split('-')
        if (range.size != 2) return null
        val s = range[0].toIntOrNull() ?: return null
        val e = range[1].toIntOrNull() ?: return null
        return highlights.firstOrNull { it.chapter == chap && it.start == s && it.end == e }
    }

    /**
     * Removes one highlight by its data-hl id ("chap:start-end"):
     * the stored entry (when it exists) and the DOM mark move
     * together, exactly like the tapped-highlight dialog's
     * Remove — a stale mark with no stored entry still unwraps
     * from the page. The selection is cleared afterwards, so the
     * highlight bar closes instead of offering to delete a mark
     * that no longer exists.
     */
    fun removeHighlight(id: String) {
        val h = parseHighlightId(id)
        if (h != null) {
            scope.launch { extrasStore.removeHighlight(bookId, h.chapter, h.start, h.end) }
        }
        val safeId = HtmlText.escapeForJs(id)
        webView?.evaluateJavascript(
            "try{window.rdrRemoveHighlight('$safeId');}catch(e){} " +
                "try{window.getSelection().removeAllRanges();}catch(e){}",
            null
        )
        selectedHighlightId = ""
    }

    val highlightNoneMsg = stringResource(R.string.highlight_none_selected)

    /**
     * Highlight-bar delete: ask the document which mark the live
     * selection overlaps right now (rdrSelectionHighlightId),
     * falling back to the last reported id.
     */
    fun removeSelectedHighlight() {
        val wv = webView ?: return
        wv.evaluateJavascript(
            "(function(){try{return window.rdrSelectionHighlightId" +
                "?window.rdrSelectionHighlightId():'';}catch(e){return '';}})();"
        ) { raw ->
            val id = raw?.trim()?.trim { it == '"' } ?: ""
            val target = id.ifEmpty { selectedHighlightId }
            if (target.isEmpty()) {
                scope.launch { snackbar.showSnackbar(highlightNoneMsg) }
            } else {
                removeHighlight(target)
            }
        }
    }

    /**
     * Clears the live text selection. The WebView ends its
     * floating ActionMode on its own when the selection
     * collapses, so this is also how a selection-menu action
     * dismisses the menu after it runs.
     */
    fun clearSelection() {
        webView?.evaluateJavascript(
            "try{window.getSelection().removeAllRanges();}catch(e){}",
            null
        )
    }

    val quoteSavedMsg = stringResource(R.string.quote_saved)
    val translateNoAppMsg = stringResource(R.string.translate_no_app)
    val quoteCardBadge = stringResource(R.string.quote_card_badge)
    val quoteCardWordmark = stringResource(R.string.quote_card_wordmark)
    val quoteCardSavedMsg = stringResource(R.string.quote_card_saved)
    val quoteCardFailedMsg = stringResource(R.string.quote_card_failed)

    /** Opens the quote-card preview; the speaker is typed there. */
    fun openQuoteCard(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        quoteCardData = QuoteCardData(
            text = t,
            bookTitle = vm?.bookTitle ?: "",
            badgeLabel = quoteCardBadge,
            wordmark = quoteCardWordmark,
            coverPath = vm?.bookCoverPath
        )
    }

    /**
     * Quote (ReadEra model): save the selected text with its
     * chapter char offsets, so the quotes list can jump back to
     * it. The same range quoted twice stores once. The selection
     * is cleared after saving, like ReadEra clearing it after
     * Copy.
     */
    fun saveQuote(info: HtmlText.SelectionInfo) {
        val chap = info.range.substringBefore(':').toIntOrNull() ?: return
        val range = info.range.substringAfter(':').split('-')
        if (range.size != 2) return
        val s = range[0].toIntOrNull() ?: return
        val e = range[1].toIntOrNull() ?: return
        val text = info.text.trim()
        if (text.isEmpty()) return
        if (quotes.none { it.chapter == chap && it.start == s && it.end == e }) {
            val q = TextQuote(chap, s, e, text, System.currentTimeMillis())
            scope.launch { extrasStore.addQuote(bookId, q) }
        }
        clearSelection()
        scope.launch { snackbar.showSnackbar(quoteSavedMsg) }
    }

    /**
     * Translate (ReadEra model: hand the text to the user's
     * translator): the Google Translate app first, via its
     * share target (no URL length limit); the Translate web
     * page in the browser as fallback (its URL caps the text
     * at 1500 chars); a notice when neither exists.
     */
    fun translateSelection(text: String) {
        val t = text.trim()
        if (t.isEmpty()) {
            clearSelection()
            return
        }
        val appIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, t)
            setPackage("com.google.android.apps.translate")
        }
        val launched = runCatching { context.startActivity(appIntent); true }
            .getOrDefault(false)
        if (!launched) {
            val short = t.take(1500)
            // Target language follows the app's UI language, like
            // upstream ReaderSelect.Translate (tl=fa / tl=en).
            val tl = if (java.util.Locale.getDefault().language.startsWith("en")) "en" else "fa"
            val url = "https://translate.google.com/?sl=auto&tl=" + tl + "&text=" +
                URLEncoder.encode(short, "UTF-8") + "&op=translate"
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            val webLaunched = runCatching { context.startActivity(webIntent); true }
                .getOrDefault(false)
            if (!webLaunched) {
                scope.launch { snackbar.showSnackbar(translateNoAppMsg) }
            }
        }
        clearSelection()
    }

    /**
     * Floating selection-menu action (Quote / Translate — see
     * SelectionWebView). The ActionMode is NOT finished by the
     * menu: finishing it would clear the selection before this
     * async read runs, so the action resolves the live selection
     * first (rdrSelectionRange + the selected text, one JS call)
     * and clears it only after the action ran.
     */
    fun handleSelectionAction(action: SelectionMenuAction) {
        val wv = webView ?: return
        wv.evaluateJavascript(
            "(function(){try{var r=window.rdrSelectionRange?window.rdrSelectionRange():'';" +
                "var t=window.getSelection?window.getSelection().toString():'';" +
                "return JSON.stringify({r:r,t:t});}catch(e){return '';}})();"
        ) { raw ->
            val info = HtmlText.parseSelectionInfo(raw) ?: return@evaluateJavascript
            when (action) {
                SelectionMenuAction.QUOTE -> saveQuote(info)
                SelectionMenuAction.QUOTE_CARD -> {
                    clearSelection()
                    openQuoteCard(info.text)
                }
                SelectionMenuAction.TRANSLATE -> translateSelection(info.text)
            }
        }
    }

    // Re-apply highlights + active search marks whenever the live
    // document (re)loads: chapter change, mode switch, settings
    // reload, torn-down pager, or a new chapter scrolling into the
    // vertical window. Paged docs wait for pagination
    // (pagerBuilding false); the PAGER_JS hook replays marks after
    // later rebuilds within the same document.
    LaunchedEffect(pageHtml, pageLoaded, pagerBuilding, pagerTornDown, vm?.index, highlights) {
        val wv = webView ?: return@LaunchedEffect
        if (!pageLoaded) return@LaunchedEffect
        // pagerBuilding is only ever true for paged documents (see
        // onPageStarted), so it alone gates the pagination wait.
        if (pagerBuilding) return@LaunchedEffect
        val json = highlightsJson(highlights)
        wv.evaluateJavascript("window.__rdrHL = '$json'; window.rdrApplyHighlights('$json');", null)
        val q = searchQuery.trim()
        val chap = searchChap
        if (searchOpen && q.isNotEmpty() && chap >= 0) {
            wv.evaluateJavascript("window.rdrSearchAll('${HtmlText.escapeForJs(q)}', $chap);") { result ->
                val count = result?.trim()?.trim { it == '"' }?.toIntOrNull() ?: 0
                searchCount = count
                if (count > 0) {
                    if (searchIndex >= 0) {
                        wv.evaluateJavascript(
                            "window.rdrSearchGo(${searchIndex.coerceIn(0, count - 1)}, $chap);", null
                        )
                    }
                    // Marks exist even with no current match
                    // (fresh whole-book search): the page of each
                    // hit is still reportable, so fill the rows.
                    querySearchPages(chap)
                }
            }
        }
    }
    // The footnote bubble belongs to the page it was opened on: a
    // chapter change, a page turn, or a fullscreen toggle closes it
    // (Moon+ Reader hides the popup on any of those, too).
    LaunchedEffect(vm?.index, pagedPage, fullscreenUi) {
        footnoteNote = null
    }
    // Reading layout mode (persisted globally): horizontal paging or
    // vertical-continuous. Replaces the old continuous toggle.
    val savedModeKey by prefs.readingMode.collectAsState(initial = "paged")
    // Honor the open book's effective mode (e.g. TXT opens in continuous vertical
    // even when global pref is paged); rev dependency tracks mode switches via setMode().
    val modeNow = remember(vm, rev, savedModeKey) {
        vm?.readingMode ?: ReadingMode.fromKey(savedModeKey)
    }
    // Image the user tapped (IMAGE_JS / paged native hit test): while
    // non-null the save dialog is open for it.
    var imageToSave by remember { mutableStateOf<ImageSaveTarget?>(null) }

    val chapterErr = stringResource(R.string.couldn_t_display_the_chapter)
    val openErr = stringResource(R.string.couldn_t_open_the_book)
    val themeErr = stringResource(R.string.couldn_t_apply_the_theme)
    // Font-size limit messages (hoisted: stringResource is not callable
    // from inside a coroutine). Shown when the user hits 10 or 72, so a
    // press that changes nothing is explained instead of looking broken.
    val fontMinMsg = stringResource(R.string.font_size_min, 10)
    val fontMaxMsg = stringResource(R.string.font_size_max, 72)
    val pagerReloadMsg = stringResource(R.string.pager_reload)
    val pagerFailedMsg = stringResource(R.string.pager_failed)
    val fontMissingMsg = stringResource(R.string.reader_font_missing)
    val linkTargetMsg = stringResource(R.string.link_target_not_found)
    val footnoteMissingMsg = stringResource(R.string.footnote_not_found)
    val copiedMsg = stringResource(R.string.copied)
    val highlightRemoveMsg = stringResource(R.string.highlight_remove)
    val imageSavedTemplate = stringResource(R.string.image_saved)
    val imageSaveFailedMsg = stringResource(R.string.image_save_failed)

    suspend fun showVmError(v: ReaderViewModel) {
        snackbar.showSnackbar(chapterErr + (v.lastError ?: ""))
    }

    /**
     * Applies a ViewModel append/prepend to the WebView without a full
     * reload: evaluates the chunk JS, then removes chapters dropped by the
     * window trim via [HtmlBuilder.dropJs] (scroll-compensated, no jump).
     * The drop script takes the KEEP range ([contFirst]..[contLast]) —
     * passing the dropped range instead would invert it and wipe the live
     * window from the DOM.
     */
    suspend fun applyIncrementalJs(v: ReaderViewModel, prevLast: Int, prevFirst: Int) {
        val drop = v.lastDropped
        val dropJs = if (drop != null && !drop.isEmpty()) {
            HtmlBuilder.dropJs(v.docGen, v.contFirst, v.contLast)
        } else ""
        when {
            v.lastChunkKind == "append" && v.contLast != prevLast -> {
                webView?.evaluateJavascript(
                    HtmlBuilder.appendJs(v.docGen, v.lastChunk ?: "") + dropJs, null
                )
            }
            v.lastChunkKind == "prepend" && v.contFirst != prevFirst -> {
                webView?.evaluateJavascript(
                    HtmlBuilder.prependJs(v.docGen, v.lastChunk ?: "", v.lastPrependDivider) +
                        dropJs,
                    null
                )
            }
        }
        v.clearDropped()
    }


    LaunchedEffect(bookId, zipCandidate) {
        try {
            val book = withContext(Dispatchers.IO) { repo.book(bookId) }
                ?: throw IOException("book not found")
            // Resolve the book to a File the engines can open FIRST:
            // for copy books this is the stored file (unchanged);
            // for in-place books it is the user's real file, or the
            // transient working copy for `content://` sources (see
            // InPlaceSource). Everything below — classification,
            // parse, XP hashing, PDF background fill — uses the
            // resolved file, never the raw book path, so an
            // in-place book whose working copy does not exist yet
            // still opens instead of failing on a missing file.
            preparingFile = true
            val resolvedFile = withContext(Dispatchers.IO) {
                repo.resolveBookFile(context, book)
            }
            preparingFile = false
            // Archive choice, before any parse: a ZIP holding several
            // books must not open the first one silently. The dialog
            // below sets zipCandidate, which re-runs this effect and
            // lands here with the choice made.
            if (BookFormat.detect(resolvedFile) == BookFormat.ZIP) {
                val kind = withContext(Dispatchers.IO) {
                    ZipEngine.classify(resolvedFile)
                }
                if (kind is ZipKind.MultiBook && zipCandidate == null) {
                    zipCandidates = kind.candidates
                    return@LaunchedEffect
                }
            }
            val parsed = withContext(Dispatchers.IO) {
                openParsed(
                    context, resolvedFile.absolutePath, bookId, book.originalFileName,
                    onProgress = { done, total ->
                        val prev = convertProgress?.first ?: 0
                        if (done > prev) convertProgress = done to total
                    },
                    zipCandidate = zipCandidate
                )
            }
            val store = FontStore(context)
            val files = withContext(Dispatchers.IO) {
                if (book.fontFamily.isBlank()) {
                    emptyList()
                } else {
                    store.list().filter {
                        it.nameWithoutExtension.contains(book.fontFamily, ignoreCase = true)
                    }
                }
            }
            // Bundled fallback faces (Vazirmatn): installed from assets
            // on first launch, so they are present whenever the reader
            // opens. They feed the NovelfaFallback stack entry that keeps
            // reader text off the phone's own system font.
            val fallbackFiles = withContext(Dispatchers.IO) {
                store.list().filter {
                    it.nameWithoutExtension.contains("Vazirmatn", ignoreCase = true)
                }
            }
            val savedTheme = withContext(Dispatchers.IO) { prefs.getReaderTheme(bookId) }
            val savedMode = withContext(Dispatchers.IO) { prefs.getReadingMode() }
            val savedFootnotePopup = withContext(Dispatchers.IO) {
                prefs.getFootnoteDisplay() == "popup"
            }
            val charThemeId = withContext(Dispatchers.IO) { prefs.charTheme.first() }
            val isLight = withContext(Dispatchers.IO) { prefs.theme.first() == "light" }
            // XP credit: private books never earn XP (old-rank parity).
            // The bridge preload is awaited so a credit can never clobber
            // the stored total with a not-yet-loaded default.
            // Bonus 90% exemption: units under 50 words (cover, TOC,
            // copyright, one-line pages) must not block the book bonus.
            // Counted once at open, from the chapter files themselves,
            // with the same word counter the credit path uses.
            val qualifyingUnits = withContext(Dispatchers.IO) {
                parsed.chapters.map { ch ->
                    runCatching {
                        com.novelfa.reader.domain.XpRank.wordsFromHtml(ch.file.readText())
                    }.getOrDefault(0)
                }
            }
            val qualifyingTotal = qualifyingUnits.count { it >= com.novelfa.reader.domain.XpRank.BONUS_MIN_WORDS }
            val lastQualifying = qualifyingUnits.indexOfLast { it >= com.novelfa.reader.domain.XpRank.BONUS_MIN_WORDS }
            val xpPrefs = PrefsStoreRankPrefs(prefs)
            // Lazy content-key rekeying: the first credit in this
            // session hashes the stored file once (on IO, inside the
            // withContext below) and moves the book's ledger entry
            // from its import UUID to its file SHA-256 key, so a
            // later re-import of the same file can never re-earn
            // these units. Later credits reuse the cached key and
            // never hash again. Hash failure = UUID key, old behaviour.
            val xpResolver = XpContentKeyResolver(XpStore(xpPrefs))
            val xpCallback: (suspend (Int, Int) -> Unit)? =
                if (book.isPrivate) null else { unit, words ->
                    // Tracker already consumed the unit; exiting
                    // during the first-credit hash must not lose
                    // it (same fix as the native viewer).
                    withContext(NonCancellable) {
                    runCatching {
                        xpPrefs.awaitLoaded()
                        withContext(Dispatchers.IO) {
                            val hash = if (!xpResolver.resolved) {
                                runCatching { sha256OfFile(resolvedFile) }.getOrNull()
                            } else {
                                null
                            }
                            // Phase 2 (F2): same rule as the
                            // native viewer — record the fresh
                            // hash (first knowledge / unchanged /
                            // real change with progress reset)
                            // and pass the row's stored hash as
                            // the same-content proof for the
                            // UUID→content transfer.
                            if (hash != null) {
                                runCatching { repo.noteContentHash(bookId, hash) }
                            }
                            val key = xpResolver.resolve(bookId, hash, book.contentHash)
                            XpStore(xpPrefs).creditUnit(
                                key, unit, words, parsed.chapters.size, false,
                                qualifyingTotalUnits = qualifyingTotal,
                                lastQualifyingUnit = lastQualifying
                            )
                        }
                    }
                    }
                }
            val v = ReaderViewModel(
                repo, bookId, book.copy(totalChapters = parsed.chapters.size),
                parsed.chapters,
                theme = ReaderViewModel.themeForBook(savedTheme, charThemeId, isLight),
                fontFiles = files,
                fallbackFontFiles = fallbackFiles,
                onXpUnitFinished = xpCallback
            )
            // Book direction from CONTENT, not from the UI language:
            // `isEnglish` drives the paged strip geometry (which side the
            // next page sits on) and the swipe/tap maps, and it used to
            // stay false for every book — so an English book paginated
            // right-to-left. Per-paragraph direction inside the page is
            // stamped separately by prepareChapterBody either way.
            v.isEnglish = detectBookIsLtr(parsed.chapters)
            // Windows parity for TXT (see defaultModeFor): continuous by
            // default. The stored global mode is untouched, so other books
            // open the way the user left them, and the mode popup still
            // switches a TXT book to paged for the session.
            v.readingMode = ReaderViewModel.defaultModeFor(
                ReadingMode.fromKey(savedMode),
                BookFormat.detect(resolvedFile) == BookFormat.TXT
            )
            v.footnotePopup = savedFootnotePopup
            // Seed the text-point anchor BEFORE loadChapter: its
            // forced saveProgress must preserve the saved anchor for
            // the target chapter (not clear it), and onPageStarted
            // restores it after the reload.
            v.pagedAnchor = book.lastAnchor
            v.pagedAnchorChapter = book.lastChapterIndex
            // Vertical in-section restore (see SectionPosition.kt):
            // when a saved (chapter, fraction) exists, it opens its
            // chapter — normally the same as lastChapterIndex (the two
            // are written by the same scroll flow), but the section
            // position is the fresher, more precise one — and the
            // page-finished handler scrolls to the fraction. Paged
            // mode keeps its own chapter + anchor restore untouched.
            val savedSection = if (v.readingMode == ReadingMode.CONTINUOUS_VERTICAL) {
                runCatching { extrasStore.sectionPosition(bookId).first() }.getOrNull()
            } else null
            sectionTracker.saved = savedSection
            if (parsed.chapters.isEmpty()) {
                throw IOException("No readable chapters")
            }
            val target = (savedSection?.chapter ?: book.lastChapterIndex)
                .coerceIn(0, parsed.chapters.size - 1)
            if (!v.loadChapter(target)) {
                throw IOException(v.lastError ?: "")
            }
            vm = v
            pageHtml = v.html
            pageBase = v.baseUrl
            // First-open cover backfill for `content://`
            // in-place books (see CoverBackfill): a register-only
            // import never extracted the real cover, so the row
            // still shows a generated cover or none at all. This
            // runs after the open already succeeded, on a child
            // of this effect — leaving the reader cancels it, and
            // the next open retries, because the job is idempotent.
            if (book.importMode == "IN_PLACE") {
                launch {
                    repo.backfillCover(context, book, resolvedFile)
                }
            }
            // Background fill for lazily-opened PDFs: the open phase
            // rendered only the first pages, so the rest render now,
            // in reading order, while the user reads. This launch is
            // a child of this LaunchedEffect, so leaving the reader
            // cancels it; a failure here is best-effort only and must
            // never surface as an open error after the book already
            // opened (the next open resumes the fill).
            if (BookFormat.detect(resolvedFile) == BookFormat.PDF) {
                launch {
                    try {
                        PdfImageBook.renderMissing(
                            resolvedFile,
                            File(context.filesDir, "epub_open/$bookId")
                        )
                    } catch (e: Exception) {
                        // Best-effort background fill; ignore.
                    }
                }
            }
            // The reader used to fall back to Vazirmatn silently when
            // the book's saved font file was gone (deleted from the
            // font store): the user saw a different font with no
            // explanation. Say so once, on open. A blank fontFamily
            // means "no font chosen", and the contains("") filter above
            // matches every file then, so it is never a missing font.
            if (book.fontFamily.isNotBlank() && files.isEmpty()) {
                snackbar.showSnackbar(fontMissingMsg)
            }
        } catch (e: CancellationException) {
            // Navigation away: don't show a spurious error.
            throw e
        } catch (e: Throwable) {
            // Every engine failure lands here, not in a crash:
            // an engine can fail with an Error too (an OOM while
            // extracting a pathological archive, a stack overflow
            // on a malformed file), and catching only Exception
            // let those kill the app on open. The loadError
            // screen below is the same one a corrupt book already
            // got — the user closes the book instead of losing
            // the app. Best-effort only: after an OOM the process
            // may still be unhealthy, but it no longer dies on
            // the spot.
            preparingFile = false
            loadError = true
            // Keep the cause: the snackbar and the error screen
            // below used to show only the bare prefix, so a
            // failed open never said why on the phone.
            loadErrorDetail = e.message ?: e.javaClass.simpleName
            Log.e("NovelfaReader", "failed to open book $bookId", e)
            snackbar.showSnackbar(openErr + (loadErrorDetail ?: ""))
        }
    }

    // Task 8 support reminder: 10s foreground ticks while the reader route is
    // composed (WPF additionally required active + unminimized window).
    // Ticks count only while the activity is actually resumed: the loop
    // used to keep counting while the app sat in the background, so the
    // prompt could fire well before 30 minutes of real reading.
    val readerLifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(bookId, support) {
        val tracker = support ?: return@LaunchedEffect
        while (true) {
            delay(10_000)
            if (!readerLifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                continue
            }
            // DataStore read+write every tick: keep it off the UI thread.
            val prompt = withContext(Dispatchers.IO) {
                tracker.addForegroundSeconds(10)
                if (tracker.shouldPrompt()) {
                    tracker.onPromptShown()
                    true
                } else false
            }
            if (prompt) supportOpen = true
        }
    }

    suspend fun gotoChapter(v: ReaderViewModel, i: Int) {
        // One jump at a time: the drawer stays open while a big chapter
        // builds, so a second tap (same row, or a neighbour, when the
        // first tap seems to do nothing) used to launch a second load
        // racing the first — the LAST FINISHER won, not the last tap,
        // so a TOC tap landed on the chapter before/after the one
        // tapped. A jump already in flight drops the new one; the user
        // taps again after it lands.
        if (!gotoChapterMutex.tryLock()) return
        try {
        // The chapter being left, for the success branch below:
        // the in-chapter search is cleared only once the new
        // chapter has actually loaded (a failed jump leaves the
        // reader in the old chapter, where its marks and count
        // are still live).
        val prevIndex = v.index
        // A real chapter change re-arms pager recovery; a same-chapter
        // reload (the recovery itself, a mode switch) must not, or a
        // permanently torn-down chapter would reload-loop on every tap.
        if (i != v.index) {
            pagerReloadTriedIndex = -1
            pagerFailedShownIndex = -1
            lastPagerError = null
            pagerTornDown = false
            // A new chapter has no text anchor yet: clear it before
            // the load, so onPageStarted cannot restore the previous
            // chapter's anchor into this chapter, and the saved
            // position for the new chapter starts clean.
            v.clearPagedAnchor()
            pendingAnchorFrag = null
        }
        if (v.loadChapter(i)) {
            pageHtml = v.html
            pageBase = v.baseUrl
            pagedPage = 0
            pagedPageCount = 0
            rev++
            if (prevIndex != i) {
                // The in-chapter search belongs to the chapter
                // being left: its count and current match are
                // that chapter's, so clear them now — otherwise
                // the bar keeps showing the old chapter's "N / M"
                // while the new chapter holds different marks
                // (it can even read "5 / 2": the count refreshed,
                // the index did not). The query and the whole-book
                // results stay: tapping a result row, or
                // submitting again, searches the new chapter.
                searchCount = 0
                searchIndex = -1
                searchChap = -1
            }
        } else {
            // A failed jump must not leave its pendings behind: a
            // stale pendingLastPage would fire rdrLast() on the NEXT
            // successful load and land on that chapter's last page,
            // a stale pendingAnchor would jump to a fragment of
            // a chapter it was never meant for, and a stale
            // pendingSearchQuery would run the search in whatever
            // chapter loads next instead of the one it was meant for.
            pendingLastPage = false
            pendingAnchor = null
            pendingSearchQuery = null
            pendingSearchIndex = null
            pendingSearchChapter = -1
            showVmError(v)
        }
        } finally {
            gotoChapterMutex.unlock()
        }
    }

    /**
     * Land on a quote's passage: rdrGoToQuote wraps the quote's
     * first words in a search-hit mark and turns/scrolls to it.
     * In paged mode with an unbuilt pager it queues itself for
     * __rdrAfterBuild instead (see HtmlBuilder) — the call below
     * does not need to know which case it is.
     */
    // Quotes export (upstream 1.3.6): Markdown or plain text via
    // the system share sheet.
    fun shareQuotesExport(markdown: Boolean) {
        val title = vm?.bookTitle ?: return
        val text = if (markdown) {
            formatQuotesMarkdown(title, quotes) { vm?.chapters?.getOrNull(it)?.title }
        } else {
            formatQuotesPlain(title, quotes) { vm?.chapters?.getOrNull(it)?.title }
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching {
            context.startActivity(
                Intent.createChooser(
                    intent,
                    context.getString(R.string.quotes_export)
                )
            )
        }
    }

    fun goToQuote(q: TextQuote) {
        val needle = HtmlText.escapeForJs(q.text.take(60))
        webView?.evaluateJavascript(
            "window.rdrGoToQuote(${q.chapter}, '$needle');",
            null
        )
    }

    /** Jump to a saved quote: its chapter, then the passage (see [goToQuote]). */
    fun jumpToQuote(q: TextQuote) {
        val v = vm ?: return
        quotesOpen = false
        scope.launch {
            // The dialog opens from the drawer: a jump must close
            // the drawer too, or the landing stays hidden behind it.
            drawerState.close()
            if (q.chapter == v.index) {
                goToQuote(q)
            } else {
                pendingQuote = q
                gotoChapter(v, q.chapter)
                if (v.index != q.chapter) pendingQuote = null
            }
        }
    }

    /**
     * Refreshes the paged-mode page indicator from the pager itself
     * (never from the scroll reporter: in paged mode the document does
     * not scroll, so scrollTop/scrollHeight would report a bogus 1/1).
     * Called on page-finish and after a successful turn; while the
     * pager is still building, rdrPageCount() is 0 and the indicator
     * stays hidden instead of showing a wrong number.
     */
    fun refreshPagedIndicator() {
        val wv = webView ?: return
        // Also queries the pager state and the JS teardown reason:
        // this is the bridge-independent torn detection. The
        // onPagerError bridge is the primary path, but a torn pager
        // whose bridge call never arrived used to leave native state
        // desynced (live pill, paged gestures, building flag stuck)
        // — a direct query here, run on page-finish and after every
        // turn, catches that case and applies the same torn handling.
        wv.evaluateJavascript(
            "(function(){try{var out='';" +
                "if(window.rdrPageCount&&window.rdrCurrentPage)" +
                "{var c=window.rdrPageCount();if(c>0)out=(window.rdrCurrentPage()+1)+'/'+c;}" +
                "out+='|';if(window.rdrPagerState)out+=window.rdrPagerState();" +
                "out+='|';if(window.__rdrPagerError)out+=window.__rdrPagerError;" +
                "return out;}catch(e){return '';}})();"
        ) { result ->
            val clean = result?.trim()?.trim { it == '"' } ?: ""
            val parts = clean.split("|")
            if (parts.size == 3) {
                val state = parts[1]
                if (state == "torn") {
                    // Same handling as onPagerError, without depending
                    // on the bridge: torn document, no page numbers,
                    // no building pill, reason kept for the dialog and
                    // for the failure notice.
                    pagerTornDown = true
                    pagedPage = 0
                    pagedPageCount = 0
                    pagerBuilding = false
                    if (parts[2].isNotEmpty()) lastPagerError = parts[2]
                    return@evaluateJavascript
                }
                if (state == "building") {
                    // Same final-only rule as report(): while the
                    // pager is still building, rdrPageCount is a
                    // growing partial total, not the chapter's page
                    // count — adopting it would hand the pill (and
                    // the bookmark fraction below) a climbing total.
                    // The finished build reports the true total
                    // through onPagerReport; the "preparing" pill
                    // stays until then.
                    return@evaluateJavascript
                }
                val nums = parts[0].split("/")
                if (nums.size == 2) {
                    val p = nums[0].toIntOrNull()
                    val total = nums[1].toIntOrNull()
                    if (p != null && total != null && total > 0 && p in 1..total) {
                        pagedPage = p
                        pagedPageCount = total
                        // First real page count = pager ready: the
                        // "preparing" pill gives way to the page pill.
                        pagerBuilding = false
                    }
                }
            }
        }
    }

    /**
     * Reads the current paged page's text-point anchor ("li:tok") from
     * the pager and hands it to the ViewModel for (throttled) saving.
     * Called after every successful paged turn and on page-finish, so
     * the saved anchor is never more than a few pages stale. A torn
     * or not-yet-built pager returns '' and is ignored.
     */
    fun refreshPagedAnchor() {
        val wv = webView ?: return
        val v = vm ?: return
        if (v.readingMode != ReadingMode.PAGED_HORIZONTAL) return
        wv.evaluateJavascript(
            "(function(){try{return window.rdrCurrentAnchor ? window.rdrCurrentAnchor() : '';}catch(e){return '';}})();"
        ) { result ->
            val anchor = result?.trim()?.trim { it == '"' } ?: ""
            if (anchor.matches(Regex("^\\d+:\\d+$"))) {
                val vv = vm ?: return@evaluateJavascript
                scope.launch { vv.notePagedAnchor(anchor) }
            }
        }
    }

    /**
     * Pager recovery, shared by native turns (turnPage) and JS tap
     * turns (onPagerStuck): when a turn fails because the pager never
     * became ready (torn down) or the live page was built without it,
     * the reader otherwise sits dead with no signal at all. Reloading
     * the current chapter once gives the pager a fresh document: a
     * transient failure heals, and the guard above stops a
     * content-permanent failure from looping. The user is told a
     * reload happened, so a still-dead reader after it is a reportable
     * fact instead of a mystery.
     */
    fun recoverPagerTurn() {
        val vv = vm ?: return
        if (pagerReloadTriedIndex == vv.index) {
            // The one reload already happened and the pager still
            // fails: further turns used to die silently here, leaving
            // a dead reader with no signal at all. Say so once per
            // chapter, with the JS teardown reason when known, and
            // point at the ways the chapter stays readable (teardown
            // restores it as a scrolling page, and the drawer can open
            // another chapter whose pager may work).
            Log.w("NovelfaPager", "page turn still failing after pager reload (chapter ${vv.index})")
            if (pagerFailedShownIndex != vv.index) {
                pagerFailedShownIndex = vv.index
                val suffix = lastPagerError?.let { " ($it)" } ?: ""
                scope.launch { snackbar.showSnackbar(pagerFailedMsg + suffix) }
            }
            return
        }
        pagerReloadTriedIndex = vv.index
        Log.d("NovelfaPager", "recoverPagerTurn reload chapter=${vv.index} lastError=$lastPagerError")
        scope.launch {
            val suffix = lastPagerError?.let { " ($it)" } ?: ""
            snackbar.showSnackbar(pagerReloadMsg + suffix)
            gotoChapter(vv, vv.index)
        }
    }

    /** Jumps to an in-book anchor in the currently shown chapter. */
    fun jumpToAnchor(v: ReaderViewModel, frag: String) {
        val wv = webView ?: return
        if (v.readingMode == ReadingMode.PAGED_HORIZONTAL) {
            wv.goToAnchorPaged(frag)
        } else {
            wv.scrollToAnchor(frag)
        }
    }

    /**
     * In-book link tap (from the LINK_JS interceptor via the bridge):
     * resolves the authored href to a spine chapter; a link back into
     * the current chapter file jumps in place, otherwise the target
     * chapter opens and its fragment is applied on page-finish.
     */
    /**
     * Image tap (from IMAGE_JS via the bridge, or the paged native hit
     * test): resolves the tapped <img> src to a saveable target and
     * opens the save dialog for it. A tap that resolves to nothing
     * (outside the app's files, a remote URL, a non-image) says so
     * instead of opening an empty dialog.
     */
    suspend fun handleImageTap(v: ReaderViewModel, src: String, chap: Int) {
        val folder = when {
            chap in v.chapters.indices -> v.chapters[chap].file.parentFile
            v.index in v.chapters.indices -> v.chapters[v.index].file.parentFile
            else -> null
        }
        val target = withContext(Dispatchers.IO) {
            ImageSaver.resolveImageSource(context, src, folder)
        }
        if (target == null) {
            snackbar.showSnackbar(imageSaveFailedMsg)
        } else {
            imageToSave = target
        }
    }

    suspend fun handleInBookLink(v: ReaderViewModel, href: String, chap: Int) {
        val (idx, frag) = v.resolveLink(href, chap) ?: run {
            // A tap that does nothing, with no message, reads as a
            // broken link. Say plainly that it points outside the book.
            snackbar.showSnackbar(linkTargetMsg)
            return
        }
        if (idx == v.index) {
            if (frag.isNotBlank()) jumpToAnchor(v, frag)
        } else {
            if (frag.isNotBlank()) pendingAnchor = frag
            gotoChapter(v, idx)
        }
    }

    /**
     * Footnote tap in popup mode (from LINK_JS via the bridge): the
     * note opens in a popup on this page instead of navigating.
     * When the note cannot be found anywhere, navigate exactly as
     * before — a missed note never becomes a dead tap. [tap] is the
     * tap point in CSS px (= dp): the Moon+ Reader bubble anchors
     * to it.
     */
    suspend fun handleFootnoteTap(v: ReaderViewModel, href: String, chap: Int, label: String, tap: Offset) {
        // The native hit test and LINK_JS can both report the same
        // tap (vertical mode): open once.
        val nowMs = System.currentTimeMillis()
        if (href == lastFootnoteHref && nowMs - lastFootnoteTapAt < 900) return
        lastFootnoteHref = href
        lastFootnoteTapAt = nowMs
        val note = v.footnoteFor(href, chap, label)
        if (note == null) {
            // The tap was on a marked footnote link but the note could
            // not be found: say so instead of silently navigating, or
            // the miss looks exactly like "the popup is broken". The
            // jump still runs as a fallback — the note may be visible
            // at the destination.
            snackbar.showSnackbar(footnoteMissingMsg)
            handleInBookLink(v, href, chap)
            return
        }
        footnoteTap = tap
        footnoteOpenedAt = System.currentTimeMillis()
        // Baseline for the scroll-dismiss: the next onScroll only
        // records where we are, it must not dismiss (the -1 initial
        // value made the first report look like a scroll).
        lastFootnoteScrollTop = -2
        footnoteNote = note
    }

    /**
     * A link tapped inside the footnote bubble (Moon+ Reader: links
     * in the note stay tappable). A fragment that resolves to
     * another note opens it as a nested popup at the same tap
     * point; any other in-book fragment navigates; an external
     * link opens in the browser.
     */
    fun openFootnoteLink(href: String, note: FootnotePopup, label: String) {
        val v = vm ?: return
        if (href.startsWith("#")) {
            scope.launch {
                val nested = v.footnoteFor(href, note.chapterIdx, label)
                if (nested != null) {
                    footnoteNote = nested
                } else {
                    handleInBookLink(v, href, note.chapterIdx)
                }
            }
            return
        }
        if (href.startsWith("http://") || href.startsWith("https://") ||
            href.startsWith("mailto:") || href.startsWith("tel:")
        ) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(href)))
            }
        }
    }

    /**
     * Persists a footnote-display change and rebuilds the document
     * with the new flag (a no-op when nothing changed). The rebuild
     * goes through reloadForSettings, so the reading position is
     * restored the same way any other settings change restores it.
     */
    suspend fun applyFootnoteDisplay(v: ReaderViewModel, popup: Boolean) {
        if (popup == v.footnotePopup) return
        v.footnotePopup = popup
        runCatching {
            prefs.setFootnoteDisplay(if (popup) "popup" else "navigate")
        }
        v.reloadForSettings()
        pageHtml = v.html
        rev++
    }

    /**
     * Runs the in-section restore JS for [pos] and records the landed
     * scrollTop from the JS result, so the scroll bridge can tell a
     * restore echo from a user scroll and re-apply while images/fonts
     * are still settling. A 'miss' (saved chapter not in this document)
     * records nothing, so the chapter-index restore still stands.
     * Also sets appliedHeight to null synchronously, so the next scroll
     * report captures the new height instead of re-applying twice.
     */
    fun applySectionRestore(gen: Int, pos: SectionPosition) {
        val wv = webView ?: return
        sectionTracker.appliedHeight = null
        wv.evaluateJavascript(HtmlBuilder.sectionRestoreJs(pos.chapter, pos.fraction)) { result ->
            val y = result?.trim()?.trim { it == '"' }?.toIntOrNull()
            if (y != null) {
                sectionTracker.appliedGen = gen
                sectionTracker.appliedTop = y
                sectionTracker.appliedHeight = null
            }
        }
    }
    /**
     * Jumps to a bookmark: inside the already-loaded document it
     * scrolls / turns in place (vertical: the chapter is in the
     * stitched window; paged: it is the open chapter), otherwise
     * the chapter loads and onPageFinished lands on the bookmark
     * via [pendingBookmarkPos]. A failed load leaves no pending
     * position behind — a stale one would fire on the next
     * unrelated load of that chapter.
     */
    fun jumpToBookmark(bm: TextBookmark) {
        val v = vm ?: return
        bookmarksOpen = false
        scope.launch {
            // The dialog opens from the drawer: a jump must close
            // the drawer too, or the landing stays hidden behind it.
            drawerState.close()
            val pos = SectionPosition(bm.chapter, bm.fraction)
            if (v.readingMode == ReadingMode.CONTINUOUS_VERTICAL &&
                bm.chapter in v.contFirst..v.contLast
            ) {
                // The saved position is what a height change
                // re-applies: the user IS at the bookmark now, so
                // it replaces the stale one until the next scroll
                // report overwrites it.
                sectionTracker.saved = pos
                applySectionRestore(v.docGen, pos)
                return@launch
            }
            if (v.readingMode == ReadingMode.PAGED_HORIZONTAL && bm.chapter == v.index) {
                if (bm.anchor != null) {
                    webView?.evaluateJavascript(
                        "window.rdrGoToAnchorFrag && window.rdrGoToAnchorFrag('${bm.anchor}');",
                        null
                    )
                } else {
                    goToBookmarkPage(bm.fraction)
                }
                return@launch
            }
            if (bm.anchor != null &&
                v.readingMode == ReadingMode.PAGED_HORIZONTAL
            ) {
                pendingAnchorFrag = bm.anchor
            }
            pendingBookmarkPos = pos
            gotoChapter(v, bm.chapter)
            if (v.index != bm.chapter) pendingBookmarkPos = null
        }
    }


    val bridge = remember {
        ScrollBridge(
            onScroll = { t, h, c, gen ->
            scope.launch {
                val v = vm ?: return@launch
                // Stale-page guard: a drawer jump / theme change bumps
                // docGen and reloads; the old page's 200ms interval can
                // still fire once afterwards. Without this, appendNext
                // would advance contLast while the gen-guarded chunk JS
                // gets rejected — desyncing the ViewModel window from the
                // DOM (the "can't advance after drawer select" bug).
                if (gen != v.docGen) return@launch
                // A scroll dismisses the footnote bubble (Moon+
                // Reader: any touch on the page hides the popup).
                // Only a scrollTop change counts: a height-only
                // change (images settling) must not close the note
                // the user is reading.
                if (lastFootnoteScrollTop == -2) {
                    // First report after opening: baseline only.
                } else if (t != lastFootnoteScrollTop &&
                    System.currentTimeMillis() - footnoteOpenedAt > 700
                ) {
                    footnoteNote = null
                }
                lastFootnoteScrollTop = t
                val last = v.contLast
                val first = v.contFirst
                v.onScroll(t, h, c)
                // Smart auto-scroll pause-on-interact (upstream
                // markUserInteract): a scrollTop change outside the
                // window after an engine-driven scroll is the user
                // grabbing the page — pause the engine for 2.5 s.
                // Geometry is recorded for the engine's own step and
                // bottom checks either way.
                autoScrollRuntime.apply {
                    lastTop = t
                    lastHeight = h
                    lastClient = c
                    if (smartAutoScrollPause && autoScrollRunning &&
                        prevTop >= 0 && t != prevTop &&
                        android.os.SystemClock.uptimeMillis() > programmaticUntilMs
                    ) {
                        pauseUntilMs = android.os.SystemClock.uptimeMillis() + 2500
                    }
                    prevTop = t
                }
                // NOTE: onScroll deliberately does NOT update the page
                // pill anymore. It used to derive pill numbers from
                // scroll geometry (t/c, h/c) on the assumption that
                // only the pager calls onScroll in paged mode — but a
                // torn-down pager restores a scrolling flow document
                // whose scroll reporter then feeds its scroll screens
                // (screens tall, screen at top) into the pill as if
                // they were pages. Page numbers now come only from
                // onPagerReport below, which a flow document can
                // never fire.
                applyIncrementalJs(v, last, first)
                rev++
                // Vertical in-section tracking (see SectionPosition.kt):
                // a scrollTop > 0 before any restore means the user was
                // already scrolling this document — the page-finished
                // restore must not yank them back. And while the user
                // has NOT moved away from the restore point, a height
                // change (images/fonts settling) re-applies the saved
                // fraction under the new metrics.
                // The restore disarms the moment the user moves: the
                // old <=2px tolerance treated a slow drag's first
                // reports as "has not scrolled", so every height change
                // while content settled re-applied the restore and
                // erased the drag — the first chapter felt completely
                // unscrollable until a chapter jump (by then heights
                // had settled), and the never-cleared restore point
                // could yank the page back later whenever the user
                // passed within 2px of it during a height change.
                // scrollTop is integer px and the restore lands on an
                // integer, so an untouched restore reports exactly
                // its top; any other value means the user moved (or
                // the restore was clamped) and the restore is done.
                if (v.readingMode == ReadingMode.CONTINUOUS_VERTICAL) {
                    if (t > 0) sectionTracker.scrolledGen = gen
                    val saved = sectionTracker.saved
                    if (sectionTracker.appliedGen == gen && sectionTracker.appliedTop != null) {
                        val top = sectionTracker.appliedTop!!
                        if (sectionTracker.appliedHeight == null) {
                            // First report after the restore landed:
                            // capture the height. Movement is judged
                            // from the next report, so a report that
                            // raced the restore JS cannot disarm it.
                            sectionTracker.appliedHeight = h
                        } else if (t != top) {
                            sectionTracker.appliedTop = null
                            sectionTracker.appliedHeight = null
                        } else if (h != sectionTracker.appliedHeight && saved != null) {
                            applySectionRestore(gen, saved)
                        }
                    }
                }
            }
            },
            // Pager page report (see ScrollBridge): the sole source
            // of page-pill numbers. A report also proves the pager
            // is alive, so it clears the building flag.
            onPagerReport = { page, total ->
                scope.launch {
                    if (total > 0 && page in 1..total) {
                        if (pagedPage != page || pagedPageCount != total) {
                            Log.d("NovelfaPager", "pager report page=$page/$total")
                        }
                        pagedPage = page
                        pagedPageCount = total
                        pagerBuilding = false
                        // The saved text anchor must track the LIVE page:
                        // JS tap-zone turns call rdrTurn directly and
                        // only report here — they never pass through
                        // turnPage, so without this the anchor stayed
                        // at the chapter-open page and a settings
                        // reload restored to page 1 instead of the
                        // page being read.
                        refreshPagedAnchor()
                        // Book-wide page count: every adopted report
                        // is a FINAL total now (the pager reports
                        // total 0 while building), so it is safe to
                        // record per chapter. The store keys the map
                        // by the layout fingerprint, so a count never
                        // lands in another layout's map.
                        // Record only at the canonical (chrome-
                        // visible) viewport: in fullscreen the
                        // pager lays out taller and its total is
                        // for a different page size — recording it
                        // under the canonical fingerprint would
                        // corrupt the map (2026-12-13).
                        val chapter = vm?.index
                        val fp = pageCountFingerprint()
                        if (!fullscreenUi && chapter != null && fp.isNotEmpty() &&
                            chapterCounts[chapter] != total
                        ) {
                            runCatching {
                                extrasStore.setChapterPageCount(bookId, fp, chapter, total)
                            }
                        }
                    }
                }
            },
            // Vertical chapter heights in CSS px (see
            // onChapterScreens; the bridge name is historical):
            // the vertical pill's input. Recorded into the
            // vertical-height map (fingerprint + "|verticalH") —
            // never the paged map. Heights do not depend on the
            // viewport height, so chrome toggles cannot corrupt
            // them. Only a changed height writes.
            onChapterScreens = { ci, screens, gen ->
                scope.launch {
                    val v = vm ?: return@launch
                    if (gen != v.docGen) return@launch
                    if (v.readingMode != ReadingMode.CONTINUOUS_VERTICAL) return@launch
                    if (screens <= 0) return@launch
                    val fp = pageCountFingerprint()
                    if (fp.isEmpty()) return@launch
                    val vfp = "$fp|verticalH"
                    if (verticalChapterCounts[ci] != screens) {
                        runCatching {
                            extrasStore.setChapterPageCount(bookId, vfp, ci, screens)
                        }
                    }
                }
            },
            onLinkClick = { href, chap ->
                val v = vm
                if (v != null) scope.launch { handleInBookLink(v, href, chap) }
            },
            onFootnoteClick = { href, chap, label, x, y ->
                val v = vm
                if (v != null) {
                    // Vertical mode allows pinch zoom (unlike paged
                    // mode, which locks scale=1 — see HtmlBuilder's
                    // viewport meta): x/y are e.clientX/clientY,
                    // i.e. CSS px in the PAGE's own zoomed coordinate
                    // space, straight from LINK_JS. FootnoteBubble
                    // anchors against footnoteAreaSize/the WebView's
                    // own view-relative px (1 CSS px == 1 dp only at
                    // scale 1), so a tap while pinched in/out lands
                    // the tail somewhere else entirely — worse, the
                    // zoom level is sticky across scrolls/gestures,
                    // so it looked "different every time, depending
                    // on scroll" (2026-11-23 bug report) when it was
                    // really depending on whatever zoom the page
                    // happened to be at. WebView.getScale() is the
                    // page's current zoom factor (1f when never
                    // pinched); dividing converts content CSS px back
                    // to real view px, matching what the bubble math
                    // (and the native touch listener's own cssX/cssY)
                    // assumes.
                    val scale = webView?.scale?.takeIf { it > 0f } ?: 1f
                    scope.launch { handleFootnoteTap(v, href, chap, label, Offset(x / scale, y / scale)) }
                }
            },
            onImageClick = { src, chap ->
                val v = vm
                if (v != null) scope.launch { handleImageTap(v, src, chap) }
            },
            onChapterVisible = { ci, gen ->
                scope.launch {
                    val v = vm ?: return@launch
                    // Same stale-page guard as the scroll bridge: a
                    // report from the previous document must not move
                    // the reading chapter of the new one.
                    if (gen != v.docGen) return@launch
                    v.onChapterVisible(ci)
                    rev++
                }
            },
            // In-section position (see SectionPosition.kt): vertical
            // mode only, throttled like saveProgress (500ms) so a fling
            // never costs a DataStore write per frame; the latest
            // report is always kept for the forced flush on close.
            onSectionPos = { ci, frac, gen ->
                scope.launch {
                    val v = vm ?: return@launch
                    if (gen != v.docGen) return@launch
                    if (v.readingMode != ReadingMode.CONTINUOUS_VERTICAL) return@launch
                    val pos = runCatching { SectionPosition(ci, frac) }.getOrNull() ?: return@launch
                    sectionTracker.lastReported = pos
                    verticalSection = pos
                    val now = System.currentTimeMillis()
                    if (now - sectionTracker.lastSaveMs >= 500) {
                        sectionTracker.lastSaveMs = now
                        sectionTracker.saved = pos
                        runCatching { extrasStore.setSectionPosition(bookId, ci, frac) }
                    }
                }
            },
            // Paged-mode tap turn at a chapter edge (the JS tap zones
            // call rdrTurn directly, so edges need native handling just
            // like swipe turns get in turnPage).
            onPageEdge = { dir ->
                scope.launch {
                    val v = vm ?: return@launch
                    if (dir > 0 && v.index + 1 < v.chapters.size) {
                        gotoChapter(v, v.index + 1)
                    } else if (dir < 0 && v.index > 0) {
                        pendingLastPage = true
                        gotoChapter(v, v.index - 1)
                    }
                }
            },
            // Pager stuck (JS tap turns): a torn-down or missing pager
            // needs the same native recovery as swipe turns get in
            // turnPage (one reload per chapter, guarded there).
            onPagerStuck = {
                Log.w("NovelfaPager", "onPagerStuck from JS -> recover")
                scope.launch { recoverPagerTurn() }
            },
            // JS teardown reason: logged and kept for the recovery
            // notices, so a deterministically failing chapter reports
            // WHY instead of just dying.
            onPagerError = { msg ->
                Log.w("NovelfaPager", "pager teardown: $msg")
                scope.launch {
                    lastPagerError = msg
                    // The pager is gone and the chapter is a scrolling
                    // page now: hide the pill instead of leaving the
                    // last good number on screen as a stale "1/60".
                    // (The bridge guard above stops scroll geometry
                    // from repopulating it afterwards.)
                    pagerTornDown = true
                    pagedPage = 0
                    pagedPageCount = 0
                    pagerBuilding = false
                }
            },
            // Text selection state (SELECT_JS): drives the highlight
            // bar and suspends page-turn gestures while selecting.
            onSelection = { active -> selectionActive = active },
            // The highlight the live selection overlaps: drives
            // the delete button in the highlight bar.
            onSelectionHighlight = { id -> selectedHighlightId = id },
            // Highlight-mark tap (SELECT_JS click / paged hit test):
            // opens the change/remove dialog for that highlight.
            onHighlightTap = { id -> tappedHighlightId = id }
        )
    }

    /**
     * Fallback turn for a document whose pager is gone (torn down, or
     * built without one): the document is a scrolling flow page, so a
     * turn becomes a one-viewport scroll, and a turn at the flow's top
     * or bottom becomes a chapter move instead. This is what keeps a
     * failed chapter readable instead of silently dead: without it, a
     * turn on a torn document did nothing at all once its one reload
     * was spent, and even the "scroll vertically" advice failed because
     * the native listener had eaten the WebView's ACTION_DOWN.
     * Only ever called for a pager-less document (see turnPage's
     * 'torn' and missing-rdrTurn branches): on a live paged strip the
     * scroll geometry is viewport-sized, so this edge logic would
     * wrongly jump chapters there.
     */
    fun fallbackScrollPage(v: ReaderViewModel, forward: Boolean) {
        val wv = webView ?: return
        wv.evaluateJavascript(
            "(function(){var d=document.documentElement,b=document.body;" +
                "var h=Math.max(d.scrollHeight||0,b.scrollHeight||0);" +
                "var t=Math.max(d.scrollTop||0,b.scrollTop||0);" +
                "var vh=window.innerHeight||d.clientHeight||0;" +
                "return t+'/'+h+'/'+vh;})();"
        ) { result ->
            val parts = (result?.trim()?.trim { it == '"' } ?: "").split("/")
            val t = parts.getOrNull(0)?.toDoubleOrNull() ?: 0.0
            val h = parts.getOrNull(1)?.toDoubleOrNull() ?: 0.0
            val vh = parts.getOrNull(2)?.toDoubleOrNull() ?: 0.0
            scope.launch {
                val vv = vm ?: return@launch
                if (forward && vh > 0 && t + vh >= h - 2 && vv.index + 1 < vv.chapters.size) {
                    gotoChapter(vv, vv.index + 1)
                } else if (!forward && t <= 2 && vv.index > 0) {
                    pendingLastPage = true
                    gotoChapter(vv, vv.index - 1)
                } else if (vh > 0) {
                    webView?.evaluateJavascript(
                        "window.scrollBy(0, ${if (forward) vh.toInt() else -vh.toInt()})", null
                    )
                }
            }
        }
    }

    /**
     * Horizontal page turn (paged mode). Asks the page to turn via
     * `rdrTurn`; at the chapter edges it moves to the adjacent chapter
     * instead (like a manga reader).
     *
     * A 'busy' answer (pagination still building, or mid-animation) is
     * RETRIED, not dropped: a dropped turn was exactly the "swipe does
     * nothing / the next page never arrives" symptom. Retries stop
     * after 10 attempts (~3s) and only run while this same ViewModel
     * is still live, so a chapter jump in between can't turn a page
     * in the new chapter by accident.
     */
    fun turnPage(v: ReaderViewModel, forward: Boolean, attempt: Int = 0) {
        val wv = webView ?: run {
            Log.d("NovelfaPager", "turnPage dropped webView=null forward=$forward")
            return
        }
        wv.evaluateJavascript("rdrTurn(${if (forward) 1 else -1})") { result ->
            val r = result?.trim()?.trim { it == '"' }
            // Diagnostic: one line per turn attempt (attempt>0 only on
            // busy retries, so a healthy turn logs exactly once).
            Log.d("NovelfaPager", "turnPage forward=$forward attempt=$attempt rdrTurn=$r")
            if (r == "torn") {
                // Pager tore down: retrying it is pointless (it will
                // never become ready) and was exactly the path that
                // ended in silence. Reload once if that hasn't been
                // tried; otherwise scroll the restored flow document
                // instead of doing nothing (recoverPagerTurn shows the
                // failure notice once per chapter in the spent case).
                Log.w("NovelfaPager", "turnPage rdrTurn torn forward=$forward")
                // The turn itself proves the document is torn, even
                // if the onPagerError bridge never arrived (the
                // desync that left a torn document with a live pill
                // and paged gestures): mark it torn NOW, so gestures
                // switch off for this document and the pill stops
                // accepting scroll geometry. A reload (recover) resets
                // the flag for the new document via onPageStarted.
                pagerTornDown = true
                // Same pill clearing as onPagerError: the pill UI is
                // not gated on pagerTornDown, so without this the last
                // good number (e.g. "1/11" from progressive reports)
                // stays on screen over the restored flow document.
                pagedPage = 0
                pagedPageCount = 0
                pagerBuilding = false
                val alreadyReloaded = pagerReloadTriedIndex == v.index
                recoverPagerTurn()
                if (alreadyReloaded) fallbackScrollPage(v, forward)
                return@evaluateJavascript
            }
            if (r == null) {
                // rdrTurn itself is missing. While the document is
                // still loading that is EXPECTED (its scripts have not
                // run yet): wait like a 'busy' turn instead of
                // recovering, because recovery reloads the chapter and
                // a tap during the reload would see a missing rdrTurn
                // again — the reload loop behind the "pagination
                // failed" notice on a healthy chapter. Only a missing
                // rdrTurn on a loaded document means a pager-less page
                // (a mode/desync), which no retry can ever turn.
                if (!pageLoaded && attempt < 10) {
                    Log.d("NovelfaPager", "turnPage rdrTurn missing while loading -> wait attempt=$attempt")
                    scope.launch {
                        delay(300)
                        if (vm === v) turnPage(v, forward, attempt + 1)
                    }
                } else {
                    // Same spent-reload rule as 'torn': a loaded
                    // document without rdrTurn is a flow document, so
                    // scroll it instead of going silent after reload.
                    Log.w("NovelfaPager", "turnPage rdrTurn missing -> recover")
                    // Same torn-document marking as the 'torn' branch:
                    // a loaded document without rdrTurn is a flow
                    // document, not a paged one.
                    pagerTornDown = true
                    // Same pill clearing as the torn branch: a loaded
                    // document without rdrTurn is a flow document, and
                    // its pill must not keep the previous build's number.
                    pagedPage = 0
                    pagedPageCount = 0
                    pagerBuilding = false
                    val alreadyReloaded = pagerReloadTriedIndex == v.index
                    recoverPagerTurn()
                    if (alreadyReloaded) fallbackScrollPage(v, forward)
                }
                return@evaluateJavascript
            }
            if (r == "busy") {
                if (attempt < 10) {
                    scope.launch {
                        delay(300)
                        if (vm === v) turnPage(v, forward, attempt + 1)
                    }
                } else if (attempt < 30) {
                    // Past the first window, ask the pager what it is
                    // doing before deciding: a chapter that is merely
                    // still BUILDING (slow chapter, late images) must
                    // never be reloaded — reloading restarts the build
                    // and shows a bogus failure. Keep waiting for it
                    // (the "preparing" pill is visible meanwhile); only
                    // a non-building pager earns recovery.
                    wv.evaluateJavascript(
                        "(function(){try{return window.rdrPagerState ? window.rdrPagerState() : '';}catch(e){return '';}})();"
                    ) { stateResult ->
                        val state = stateResult?.trim()?.trim { it == '"' } ?: ""
                        scope.launch {
                            delay(300)
                            if (vm === v) {
                                if (state == "building") {
                                    turnPage(v, forward, attempt + 1)
                                } else {
                                    Log.w("NovelfaPager", "turnPage rdrTurn busy exhausted state=$state -> recover")
                                    recoverPagerTurn()
                                }
                            }
                        }
                    }
                } else {
                    // Still building after ~9s: drop this turn without
                    // reloading or failing — the pager may still become
                    // ready, and the user can tap again. A reload here
                    // would only restart a slow build.
                    Log.w("NovelfaPager", "turnPage rdrTurn busy exhausted after long build -> drop")
                }
                return@evaluateJavascript
            }
            scope.launch {
                val vv = vm ?: return@launch
                if (r == "page") {
                    refreshPagedIndicator()
                    refreshPagedAnchor()
                } else if (r == "end" && forward && vv.index + 1 < vv.chapters.size) {
                    gotoChapter(vv, vv.index + 1)
                } else if (r == "start" && !forward && vv.index > 0) {
                    // Land on the previous chapter's last page; the
                    // onPageFinished hook fires rdrLast() once loaded.
                    pendingLastPage = true
                    gotoChapter(vv, vv.index - 1)
                }
            }
        }
    }

    /**
     * Chapter-level jump (bottom-bar buttons, Windows btnPrevChapter /
     * btnNextChapter parity). Backward jumps land on the last page in
     * paged mode; forward jumps start at the first page.
     */
    fun jumpChapter(v: ReaderViewModel, delta: Int) {
        val i = v.index + delta
        if (i !in v.chapters.indices) return
        scope.launch {
            if (delta < 0 && v.readingMode == ReadingMode.PAGED_HORIZONTAL) {
                pendingLastPage = true
            }
            gotoChapter(v, i)
        }
    }

    /**
     * End-of-chapter for the auto-scroll engine: the next chapter
     * when auto-next is on and one exists, else the engine stops
     * (returns false). A jump restarts the engine effect via the
     * chapter-index key, so the loop below never double-advances.
     * (Declared first: local functions are only visible after their
     * declaration, and both step functions call this one.)
     */
    fun autoScrollNextChapter(v: ReaderViewModel): Boolean {
        if (!smartAutoScrollAutoNext) return false
        if (v.index >= v.chapters.size - 1) return false
        jumpChapter(v, 1)
        return true
    }

    /**
     * Smart auto-scroll: one step (upstream `__smartAutoScroll.step`).
     * Vertical: scroll by step% of the viewport; at the bottom, move
     * on (auto-next) or stop. Paged: turn one page; on the last page,
     * move on or stop. Returns false when the engine must stop.
     */
    fun autoScrollStep(v: ReaderViewModel): Boolean {
        if (modeNow == ReadingMode.PAGED_HORIZONTAL) {
            val total = pagedPageCount
            if (total > 0 && pagedPage >= total) return autoScrollNextChapter(v)
            autoScrollRuntime.programmaticUntilMs =
                android.os.SystemClock.uptimeMillis() + 500
            turnPage(v, forward = true)
            return true
        }
        val rt = autoScrollRuntime
        if (rt.lastHeight > 0 && rt.lastTop + rt.lastClient >= rt.lastHeight - 10) {
            return autoScrollNextChapter(v)
        }
        val delta = autoScrollStepDelta(rt.lastClient, smartAutoScrollStep)
        rt.programmaticUntilMs = android.os.SystemClock.uptimeMillis() + 500
        // Animated step (compositor-driven) instead of an instant
        // jump, so step mode glides to the next position.
        webView?.evaluateJavascript(
            "window.scrollBy({top: $delta, behavior: 'smooth'});", null
        )
        return true
    }

    /**
     * Smart auto-scroll, smooth mode, one 100 ms tick (upstream
     * `__smartAutoScroll.startContinuous`): vertical scrolls at
     * speed px/s; paged turns a page every max(1 s, 60/speed).
     * Returns false when the engine must stop.
     */
    fun autoScrollSmoothTick(v: ReaderViewModel, dtSec: Double): Boolean {
        val rt = autoScrollRuntime
        if (modeNow == ReadingMode.PAGED_HORIZONTAL) {
            rt.smoothCarrySec += dtSec
            if (rt.smoothCarrySec < smoothPageIntervalSec(smartAutoScrollSpeed)) return true
            rt.smoothCarrySec = 0.0
            val total = pagedPageCount
            if (total > 0 && pagedPage >= total) return autoScrollNextChapter(v)
            rt.programmaticUntilMs = android.os.SystemClock.uptimeMillis() + 500
            turnPage(v, forward = true)
            return true
        }
        // Vertical: the in-page rAF engine does the moving (see
        // autoScrollSmoothStartJs); this tick only watches the
        // chapter bottom. The old per-100ms integer scrollBy from
        // here stepped 4-5 px ten times a second — visible jitter.
        if (rt.lastHeight > 0 && rt.lastTop + rt.lastClient >= rt.lastHeight - 10) {
            webView?.evaluateJavascript(AUTO_SCROLL_SMOOTH_STOP_JS, null)
            return autoScrollNextChapter(v)
        }
        return true
    }

    /**
     * Switches the reading layout mode (from the mode popup): persists the
     * choice, rebuilds the current chapter in the new layout, and — when
     * entering vertical-continuous — stitches the next chapter right away
     * instead of waiting for a scroll-to-bottom.
     */
    fun setMode(m: ReadingMode) {
        val v = vm ?: return
        scope.launch {
            withContext(Dispatchers.IO) { prefs.setReadingMode(m.key) }
            v.readingMode = m
            if (m == ReadingMode.CONTINUOUS_VERTICAL) {
                if (v.loadChapter(v.index)) {
                    pageHtml = v.html
                    pageBase = v.baseUrl
                    // Don't appendNext() here: the WebView hasn't finished
                    // reloading (still on the old gen), so the chunk JS would
                    // be gen-rejected while the ViewModel records the stitch —
                    // a permanent desync. The scroll handler appends the next
                    // chapter once the fresh page is live.
                    rev++
                } else {
                    showVmError(v)
                }
            } else {
                gotoChapter(v, v.index)
            }
        }
    }

    // Fullscreen reading: hide the system bars (status + navigation)
    // while on, always restore on exit. The behavior flag is the
    // load-bearing half: without BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    // the platform default shows the bars again on the first touch
    // and leaves them up, so the hide below only lasted until the
    // next tap (page turn, middle tap, anything) — the bars looked
    // like they never hid at all. With the transient behavior a
    // touch never shows them; only an edge swipe reveals them
    // briefly and they hide again on their own. The focus listener
    // re-applies the hide when the window regains focus (notification
    // shade, recents): the system clears the flags there, and nothing
    // else would re-hide them while fullscreenUi stays on.
    // MainActivity already calls enableEdgeToEdge, so the content
    // lays out under the bars and hiding them resizes nothing.
    val activity = context.findActivity()
    DisposableEffect(fullscreenUi) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val decorView = window?.decorView
        val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (hasFocus && fullscreenUi) {
                controller?.hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        decorView?.viewTreeObserver?.addOnWindowFocusChangeListener(focusListener)
        if (fullscreenUi) {
            controller?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            decorView?.viewTreeObserver?.removeOnWindowFocusChangeListener(focusListener)
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        // No edge-swipe to open (the top-bar menu button is the single open
        // path), but taps outside MUST close: ModalNavigationDrawer's scrim
        // tap-to-close is gated by gesturesEnabled, so it follows the drawer
        // state — disabled while closed, enabled while open.
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.widthIn(max = 300.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // RTL: the first child lands at the right. An X closes
                    // (the old list icon here read as "menu", not "close").
                    IconButton(onClick = { scope.launch { drawerState.close() } }) {
                        AppIcon(AppIconKind.Close, tint = LocalContentColor.current, size = 18.dp)
                    }
                    Text(
                        stringResource(R.string.chapters),
                        modifier = Modifier.padding(start = 4.dp)
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    vm?.chapters?.size?.let { count ->
                        Text(
                            text = stringResource(R.string.chapters_count, count),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                    }
                }
                // Bookmarks entry: the list lives in a dialog (same
                // shape as the native viewer's), opened from here —
                // the drawer is where section navigation lives, and
                // the top bar already carries the toggle. The count
                // shows at a glance whether there is anything to open.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { bookmarksOpen = true }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppIcon(AppIconKind.Bookmark, tint = LocalContentColor.current, size = 18.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.reader_bookmarks),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    if (textBookmarks.isNotEmpty()) {
                        Text(
                            text = textBookmarks.size.toString(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                // Quotes entry: same shape as Bookmarks (the dialog
                // lives here too, not in the top bar — the bar already
                // carries seven icons). ReadEra groups Contents /
                // Bookmarks / Quotes in one place; the drawer is
                // Novelfa's equivalent.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { quotesOpen = true }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppIcon(AppIconKind.Quote, tint = LocalContentColor.current, size = 18.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.quotes_title),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    if (quotes.isNotEmpty()) {
                        Text(
                            text = quotes.size.toString(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                val v = vm
                if (v == null) {
                    Text(
                        stringResource(R.string.no_chapter_selected),
                        modifier = Modifier.padding(16.dp)
                    )
                } else {
                    @Suppress("UNUSED_EXPRESSION")
                    rev
                    val chapterListState = rememberLazyListState()
                    // Land on the chapter being read when the drawer
                    // opens — with long books the current row can be far
                    // off-screen otherwise.
                    LaunchedEffect(drawerState.isOpen) {
                        if (drawerState.isOpen && v.chapters.isNotEmpty()) {
                            val target = v.index.coerceIn(0, v.chapters.size - 1)
                            // Only pull the list when the current
                            // chapter is actually off-screen — yanking
                            // it on every open feels like a jump when
                            // the list was being browsed by hand.
                            val visible = chapterListState.layoutInfo.visibleItemsInfo
                            if (visible.none { it.index == target }) {
                                chapterListState.scrollToItem(target)
                            }
                        }
                    }
                    LazyColumn(state = chapterListState) {
                        itemsIndexed(v.chapters, key = { _, c -> c.file.absolutePath }) { i, c ->
                            val selected = i == v.index
                            // Selection is a thin accent bar + accent
                            // title + filled number chip — deliberately
                            // NOT a full-width background pill: the old
                            // NavigationDrawerItem selected pill was a
                            // big rounded rectangle that dominated the
                            // row (2026-11-05: "not appropriate").
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clickable {
                                        // Close at once, concurrent with
                                        // the load: the drawer used to stay
                                        // open until the chapter finished
                                        // building, so a second tap during
                                        // a slow load launched a second
                                        // jump and the reader landed on
                                        // the wrong chapter (see
                                        // gotoChapter's guard).
                                        scope.launch { drawerState.close() }
                                        scope.launch { gotoChapter(v, i) }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(28.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(
                                            if (selected) MaterialTheme.colorScheme.primary
                                            else Color.Transparent
                                        )
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                // Number chip (same avatar-chip language
                                // as the character rows): bare numeric
                                // titles no longer leave the row looking
                                // empty, and titled chapters gain their
                                // number.
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (selected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.surfaceVariant
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = String.format("%d", i + 1),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = c.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    ) {
        // Windows parity: character-theme particles on the reading page
        // (ThemeParticles.cs draws over the whole window including reader).
        val particlesOn by prefs.themeParticles.collectAsState(initial = false)
        val particlesLowEnd by prefs.themeParticlesLowEnd.collectAsState(initial = false)
        val perfProfileRaw by prefs.perfProfile.collectAsState(initial = "auto")
        val readerUiModeRaw by prefs.readerUiMode.collectAsState(initial = "standard")
        val lowRamDevice = remember {
            val am = context.getSystemService(android.app.ActivityManager::class.java)
            am?.isLowRamDevice == true
        }
        // Focus/smart reader layout starts fullscreen.
        LaunchedEffect(readerUiModeRaw) {
            if (readerUiModeOf(readerUiModeRaw) != ReaderUiMode.STANDARD) {
                fullscreenUi = true
            }
        }
        val readerCharThemeId by prefs.charTheme.collectAsState(initial = "")
        val readerParticleType = remember(readerCharThemeId) {
            CharacterThemes.find(readerCharThemeId)?.particle.orEmpty()
        }
        val readerParticleTheme = remember(readerCharThemeId) {
            CharacterThemes.find(readerCharThemeId)
        }
        val readerThemeKey by prefs.theme.collectAsState(initial = "dark")
        Box(modifier = Modifier.fillMaxSize()) {
            ParticleLayer(
                type = readerParticleType,
                enabled = particlesOn &&
                    particlesAllowed(perfProfileOf(perfProfileRaw), lowRamDevice),
                theme = readerParticleTheme,
                light = readerThemeKey == "light",
                lowEnd = particlesLowEnd
            )

        // Smart auto-scroll engine (upstream SmartWebBridge
        // __smartAutoScroll): runs while the mode is on, the user
        // started it, and the page is loaded. A chapter jump restarts
        // it via the index key; the pause deadline is honored inside
        // the loop, so a user grab only delays the next step.
        LaunchedEffect(
            smartAutoScrollMode, autoScrollRunning, pageLoaded, vm?.index, modeNow,
            smartAutoScrollSpeed
        ) {
            if (smartAutoScrollMode == "off" || !autoScrollRunning || !pageLoaded) return@LaunchedEffect
            val v = vm ?: return@LaunchedEffect
            if (smartAutoScrollMode == "step") {
                while (autoScrollRunning) {
                    delay((smartAutoScrollInterval * 1000).toLong())
                    if (!autoScrollRunning) break
                    if (android.os.SystemClock.uptimeMillis() < autoScrollRuntime.pauseUntilMs) continue
                    if (!autoScrollStep(v)) {
                        autoScrollRunning = false
                        break
                    }
                }
            } else {
                // Smooth: vertical motion runs in-page on
                // requestAnimationFrame (per-frame fractional
                // scroll, no 100 ms stepping jitter); this loop
                // only starts/stops that engine around the
                // pause-on-interact deadline and watches the
                // chapter bottom. Paged mode still turns pages
                // from here on the same tick.
                var jsRunning = false
                try {
                    var lastTick = android.os.SystemClock.uptimeMillis()
                    while (autoScrollRunning) {
                        delay(100)
                        if (!autoScrollRunning) break
                        val now = android.os.SystemClock.uptimeMillis()
                        val dtSec = (now - lastTick) / 1000.0
                        lastTick = now
                        if (now < autoScrollRuntime.pauseUntilMs) {
                            if (jsRunning) {
                                webView?.evaluateJavascript(
                                    AUTO_SCROLL_SMOOTH_STOP_JS, null
                                )
                                jsRunning = false
                            }
                            continue
                        }
                        if (modeNow != ReadingMode.PAGED_HORIZONTAL && !jsRunning) {
                            webView?.evaluateJavascript(
                                autoScrollSmoothStartJs(smartAutoScrollSpeed), null
                            )
                            jsRunning = true
                        }
                        if (jsRunning) {
                            // The reporter must not read the engine's
                            // own motion as the user grabbing the page.
                            autoScrollRuntime.programmaticUntilMs = now + 500
                        }
                        if (!autoScrollSmoothTick(v, dtSec)) {
                            autoScrollRunning = false
                            break
                        }
                    }
                } finally {
                    webView?.evaluateJavascript(AUTO_SCROLL_SMOOTH_STOP_JS, null)
                }
            }
        }

        // Smart reading-time estimate (upstream __smartStats + WPM):
        // remaining minutes in the current chapter at the Smart WPM,
        // from the chapter's word count (the same count XP credits)
        // and the fraction already read — paged page ratio, or the
        // vertical section fraction. Shown in the mode dialog.
        LaunchedEffect(vm?.index, pagedPage, pagedPageCount, verticalSection, smartWpm, modeNow) {
            val v = vm ?: return@LaunchedEffect
            val frac = if (modeNow == ReadingMode.PAGED_HORIZONTAL) {
                if (pagedPageCount > 0) (pagedPage - 1).toFloat() / pagedPageCount else 0f
            } else {
                verticalSection?.takeIf { it.chapter == v.index }?.fraction ?: 0f
            }
            etaMinutes = remainingMinutes(v.chapterWordCount(v.index), frac, smartWpm)
        }

        // Smart today-read counter (upstream TodayReadSeconds): 30 s
        // chunks while the reader is open AND resumed — a backgrounded
        // reader must not count. The 30 s cadence bounds the loss on
        // close to half a minute.
        val lifecycleOwner = LocalLifecycleOwner.current
        LaunchedEffect(Unit) {
            while (true) {
                delay(30_000)
                if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    runCatching { prefs.addTodayReadSeconds(30) }
                }
            }
        }

        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            containerColor = Color.Transparent,
            topBar = {
                if (!fullscreenUi) {
                val v = vm
                @Suppress("UNUSED_EXPRESSION")
                rev
                val bookmarked = v?.index?.let { idx ->
                    textBookmarks.any { it.chapter == idx }
                } == true
                val bookmarkDescription = stringResource(
                    if (bookmarked) R.string.reader_bookmark_remove
                    else R.string.reader_bookmark_add
                )
                TopAppBar(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        .shadow(8.dp, RoundedCornerShape(20.dp))
                        .clip(RoundedCornerShape(20.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                    ),
                    title = {
                        Column {
                            Text(
                                v?.bookTitle ?: "",
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            val chap = v?.chapters?.getOrNull(v.index)?.title ?: ""
                            if (chap.isNotBlank()) Text(
                                chap,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            AppIcon(AppIconKind.List, tint = LocalContentColor.current, size = 19.dp)
                        }
                    },
                    actions = {
                        // Reading layout mode (replaces the old continuous
                        // toggle): ⇄ horizontal paging, ↕ vertical-continuous.
                        // Unified reading-settings sheet (font, theme,
                        // mode, spacing, auto-scroll).
                        IconButton(onClick = { settingsOpen = true }, enabled = vm != null) {
                            AppIcon(AppIconKind.Sliders, tint = LocalContentColor.current, size = 19.dp)
                        }
                        IconButton(onClick = { searchOpen = true }, enabled = vm != null) {
                            AppIcon(AppIconKind.Search, tint = LocalContentColor.current, size = 18.dp)
                        }
                        // Bookmark toggle for the current chapter
                        // (native viewer parity: filled when this
                        // chapter is bookmarked, outline+plus
                        // otherwise). One tap toggles; the list lives
                        // in the section drawer. The description
                        // names the action the tap will do, like the
                        // viewer's bookmark button.
                        IconButton(
                            onClick = { toggleCurrentBookmark() },
                            enabled = vm != null,
                            modifier = Modifier.semantics {
                                contentDescription = bookmarkDescription
                            }
                        ) {
                            AppIcon(
                                if (bookmarked) AppIconKind.BookmarkCheck
                                else AppIconKind.Bookmark,
                                tint = if (bookmarked) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    LocalContentColor.current
                                },
                                size = 18.dp
                            )
                        }
                        IconButton(onClick = { fullscreenUi = true }, enabled = vm != null) {
                            AppIcon(AppIconKind.Fullscreen, tint = LocalContentColor.current, size = 17.dp)
                        }
                        IconButton(onClick = { closeReader() }) {
                            AppIcon(AppIconKind.Close, tint = LocalContentColor.current, size = 16.dp)
                        }
                    }
                )
                }
            },
            bottomBar = {
                if (!fullscreenUi) {
                val v = vm
                BottomAppBar(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        .shadow(8.dp, RoundedCornerShape(20.dp))
                        .clip(RoundedCornerShape(20.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)),
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                ) {
                    Column(Modifier.fillMaxWidth()) {
                    val frac = if (v != null && v.chapters.isNotEmpty())
                        (v.index + 1).toFloat() / v.chapters.size else 0f
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LinearProgressIndicator(
                            progress = { frac },
                            modifier = Modifier.weight(1f).height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "\u2066" + "${(frac * 100).toInt()}%".localizedDigits(faUi) + "\u2069",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Spacer(Modifier.width(8.dp))
                        // Auto-scroll play/pause + speed, grouped
                        // with a stroke (comic viewer parity).
                        Row(
                            Modifier.clip(RoundedCornerShape(14.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "\u2066" + "$smartAutoScrollSpeed".localizedDigits(faUi) + "\u2069",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.clickable {
                                    val speeds = listOf(25, 45, 70, 100, 140)
                                    val next = speeds.firstOrNull { it > smartAutoScrollSpeed } ?: speeds.first()
                                    scope.launch { prefs.setSmartAutoScrollSpeed(next) }
                                }.padding(horizontal = 6.dp, vertical = 8.dp)
                            )
                            IconButton(
                                onClick = {
                                    if (smartAutoScrollMode == "off") {
                                        scope.launch { prefs.setSmartAutoScrollMode("smooth") }
                                    }
                                    autoScrollRunning = !autoScrollRunning
                                },
                                modifier = Modifier.size(40.dp)
                            ) {
                                AppIcon(
                                    if (autoScrollRunning) AppIconKind.Pause else AppIconKind.Play,
                                    tint = if (autoScrollRunning) MaterialTheme.colorScheme.primary
                                    else LocalContentColor.current,
                                    size = 18.dp
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Paged (horizontal) mode: chapter jumps happen
                        // by turning past the chapter's edges (tap zones,
                        // swipe, drag) and via the chapter drawer, so the
                        // Previous/Next section buttons are replaced by
                        // those gestures here. Vertical mode keeps them.
                        if (modeNow != ReadingMode.PAGED_HORIZONTAL) {
                        // Flexible width, never fixed: this Row used to
                        // measure both section buttons at full
                        // intrinsic width with no weight, so on a
                        // narrow screen — or with the longer English
                        // labels ("Previous section" / "Next section"
                        // vs "بخش قبلی" / "بخش بعدی") — the row
                        // overflowed past its end edge and pushed −A,
                        // the size box, +A and spacing off-screen
                        // (right edge in LTR, left edge in RTL). With
                        // weight(1f, fill = false) the buttons take
                        // only the space left after the fixed font
                        // controls (a Row measures fixed children
                        // first), and their text ellipsizes instead
                        // of pushing anything out — on wide screens
                        // they still keep natural size and even
                        // spacing.
                        TextButton(
                            modifier = Modifier.weight(1f, fill = false),
                            onClick = {
                                val vv = vm ?: return@TextButton
                                jumpChapter(vv, -1)
                            },
                            enabled = v != null && v.index > 0
                        ) {
                            Text(
                                stringResource(R.string.previous_chapter),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(
                            modifier = Modifier.weight(1f, fill = false),
                            onClick = {
                                val vv = vm ?: return@TextButton
                                jumpChapter(vv, 1)
                            },
                            enabled = v != null && v.index < v.chapters.size - 1
                        ) {
                            Text(
                                stringResource(R.string.next_chapter),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        }
                        TextButton(
                            onClick = {
                                scope.launch {
                                    val vv = vm ?: return@launch
                                    if (vv.fontSize <= 10) {
                                        snackbar.showSnackbar(fontMinMsg)
                                    } else {
                                        vv.changeFontSize(-2)
                                        pageHtml = vv.html
                                        rev++
                                    }
                                }
                            },
                            enabled = v != null
                        ) { Text("−A") }
                        // Numeric size box between −A and +A (WPF txtFontSize
                        // parity): shows the current size, tap to type one.
                        // A typed value outside 10..72 is reported (not
                        // silently snapped): the ViewModel still clamps as
                        // a safety net, but the user now knows the limit.
                        FontSizeBox(
                            fontSize = v?.fontSize ?: 18,
                            enabled = v != null,
                            onCommit = { size ->
                                scope.launch {
                                    val vv = vm ?: return@launch
                                    if (size < 10) {
                                        snackbar.showSnackbar(fontMinMsg)
                                    } else if (size > 72) {
                                        snackbar.showSnackbar(fontMaxMsg)
                                    }
                                    vv.setFontSize(size)
                                    pageHtml = vv.html
                                    rev++
                                }
                            }
                        )
                        TextButton(
                            onClick = {
                                scope.launch {
                                    val vv = vm ?: return@launch
                                    if (vv.fontSize >= 72) {
                                        snackbar.showSnackbar(fontMaxMsg)
                                    } else {
                                        vv.changeFontSize(2)
                                        pageHtml = vv.html
                                        rev++
                                    }
                                }
                            },
                            enabled = v != null
                        ) { Text("+A") }
                        TextButton(
                            onClick = { settingsOpen = true },
                            enabled = v != null
                        ) { AppIcon(AppIconKind.Spacing, tint = LocalContentColor.current, size = 19.dp) }
                    }
                    }
                }
                }
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .onSizeChanged { footnoteAreaSize = it },
                contentAlignment = Alignment.Center
            ) {
                when {
                    loadError && vm == null -> {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(openErr)
                            loadErrorDetail?.let { detail ->
                                Spacer(Modifier.height(8.dp))
                                Text(detail, style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { closeReader() }) { Text(stringResource(R.string.close)) }
                        }
                    }
                    pageHtml.isEmpty() -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        if (preparingFile) {
                            Spacer(Modifier.height(16.dp))
                            Text(stringResource(R.string.reader_preparing_file))
                        }
                        // A bare spinner cannot tell "slow" from
                        // "stuck": show the live conversion progress
                        // whenever the open path reports it.
                        convertProgress?.let { (done, total) ->
                            Spacer(Modifier.height(16.dp))
                            Text(stringResource(R.string.reader_convert_progress, done, total))
                        }
                    }
                    else -> ReaderWebView(
                        html = pageHtml,
                        baseUrl = pageBase,
                        bridge = bridge,
                        // Paged-mode image tap (native hit test): the
                        // paged document holds only the current
                        // chapter, so its index is the chapter.
                        onImageTap = { src ->
                            val v = vm
                            if (v != null) scope.launch {
                                handleImageTap(v, src, v.index)
                            }
                        },
                        selectionActive = selectionActive,
                        onFootnoteTap = { href, chap, label, x, y ->
                            val v = vm
                            if (v != null) {
                                val scale = webView?.scale?.takeIf { it > 0f } ?: 1f
                                scope.launch {
                                    handleFootnoteTap(
                                        v, href, chap, label,
                                        Offset(x / scale, y / scale)
                                    )
                                }
                            }
                        },
                        onHighlightTap = { id -> tappedHighlightId = id },
                        // Floating selection menu (Quote / Translate):
                        // resolves the live selection, then acts.
                        onSelectionAction = { action -> handleSelectionAction(action) },
                        onError = { details ->
                            scope.launch { snackbar.showSnackbar(chapterErr + details) }
                        },
                        onWebView = { webView = it },
                        // Torn-down pager => the document is a scrolling
                        // flow page: stop eating its touches (see
                        // ReaderWebView's paged comment) so it scrolls
                        // natively again. Reset by onPageStarted for the
                        // next document, which gets a fresh pager.
                        paged = modeNow == ReadingMode.PAGED_HORIZONTAL && !pagerTornDown,
                        onPageStarted = {
                            // A new document is loading: its pager does
                            // not exist yet, and any indicator numbers
                            // on screen belong to the previous document.
                            pageLoaded = false
                            pagerTornDown = false
                            pagedPage = 0
                            pagedPageCount = 0
                            verticalSection = null
                            // A new document's pager has no error yet:
                            // the previous document's teardown reason
                            // must not linger into the new document's
                            // dialog. (Failure notices read the reason
                            // before the reload, so clearing here loses
                            // nothing.)
                            lastPagerError = null
                            // Same-chapter reload (open, mode switch,
                            // settings reload): remember the saved
                            // text anchor for this chapter so
                            // onPageFinished can restore it. A chapter
                            // change clears the ViewModel anchor in
                            // gotoChapter, so this never fires for a
                            // new chapter.
                            val vv = vm
                            if (modeNow == ReadingMode.PAGED_HORIZONTAL && vv != null &&
                                vv.pagedAnchorChapter == vv.index && vv.pagedAnchor != null
                            ) {
                                pendingAnchorFrag = vv.pagedAnchor
                                pagerBuilding = true
                            } else if (modeNow == ReadingMode.PAGED_HORIZONTAL) {
                                pagerBuilding = true
                            }
                        },
                        onPageFinished = {
                            pageLoaded = true
                            // Backward chapter jump in paged mode lands on
                            // the new chapter's last page (manga-reader
                            // behavior); forward jumps start at page one.
                            if (pendingLastPage) {
                                pendingLastPage = false
                                if (modeNow == ReadingMode.PAGED_HORIZONTAL) {
                                    webView?.evaluateJavascript("rdrLast()", null)
                                }
                            }
                            // In-book link landing: jump to the linked
                            // fragment (the pager queues the jump if
                            // pagination is still running).
                            pendingAnchor?.let { frag ->
                                pendingAnchor = null
                                vm?.let { jumpToAnchor(it, frag) }
                            }
                            // Whole-book search landing: the chapter
                            // just loaded, so run the search in it now
                            // (pre-pagination marks are replayed by
                            // the PAGER_JS hook once pages are built).
                            // The chapter check drops a stale pending
                            // (a failed load, or a load that raced a
                            // newer one) instead of running the search
                            // in a different chapter — the same guard
                            // the bookmark and quote landings have.
                            pendingSearchQuery?.let { q ->
                                pendingSearchQuery = null
                                val idx = pendingSearchIndex
                                pendingSearchIndex = null
                                val chap = pendingSearchChapter
                                pendingSearchChapter = -1
                                if (vm?.index == chap) {
                                    runInChapterSearch(q, idx ?: 0)
                                }
                            }
                            // Bookmark landing (paged mode): the chapter
                            // just loaded, so turn to the page the
                            // bookmark's fraction names. The chapter
                            // check drops a stale pending (a failed
                            // load, or a load that raced a newer one)
                            // instead of turning a different chapter;
                            // in vertical mode the pending is left for
                            // the restore block below.
                            pendingBookmarkPos?.let { pos ->
                                if (modeNow == ReadingMode.PAGED_HORIZONTAL) {
                                    pendingBookmarkPos = null
                                    if (vm?.index == pos.chapter) {
                                        goToBookmarkPage(pos.fraction)
                                    }
                                }
                            }
                            // Quote landing: the chapter just loaded, so
                            // turn/scroll to the quote's passage. The
                            // chapter check drops a stale pending (a
                            // failed load, or a load that raced a newer
                            // one) instead of jumping a different
                            // chapter; rdrGoToQuote queues itself when
                            // the pager has not built yet.
                            pendingQuote?.let { q ->
                                pendingQuote = null
                                if (vm?.index == q.chapter) {
                                    goToQuote(q)
                                }
                            }
                            // Text-point restore for a same-chapter
                            // reload: hand the saved anchor to the
                            // pager. At onPageFinished the pager is
                            // usually still building (it waits for
                            // fonts/images), so rdrGoToAnchorFrag
                            // QUEUES it and paginate() applies it
                            // when its first build finishes — the
                            // call must not wait for readiness here.
                            // A torn pager ignores it (its document
                            // is a flow page, not a strip).
                            if (modeNow == ReadingMode.PAGED_HORIZONTAL && !pagerTornDown) {
                                val frag = pendingAnchorFrag
                                if (frag != null) {
                                    pendingAnchorFrag = null
                                    val safeFrag = HtmlText.escapeForJs(frag)
                                    webView?.evaluateJavascript(
                                        "window.rdrGoToAnchorFrag ? window.rdrGoToAnchorFrag('$safeFrag') : false",
                                        null
                                    )
                                }
                            }
                            // Fallback refresh: the pager's report()
                            // (via onScroll above) is the primary source,
                            // but a turn that landed via rdrLast() or an
                            // anchor jump also needs the indicator updated.
                            if (modeNow == ReadingMode.PAGED_HORIZONTAL) {
                                refreshPagedIndicator()
                                refreshPagedAnchor()
                            }
                            // Vertical in-section restore (see
                            // SectionPosition.kt): on the first finish
                            // of a fresh vertical document, scroll to
                            // the saved chapter + fraction — unless the
                            // user already scrolled this document (a
                            // load is fast, but a scroll during it owns
                            // the position). A saved chapter absent
                            // from this document ('miss') restores
                            // nothing; the chapter restore still stands.
                            // Like the paged pendingAnchor above, this
                            // assumes the finished event belongs to the
                            // latest load (loadData cancels the previous
                            // load); the worst case of a race is one
                            // chapter-top landing — today's behavior,
                            // never a wrong chapter.
                            val vv = vm
                            if (modeNow == ReadingMode.CONTINUOUS_VERTICAL && vv != null) {
                                val bmPos = pendingBookmarkPos
                                if (bmPos != null) {
                                    // Bookmark landing beats the saved
                                    // reading position: the tap is an
                                    // explicit jump, not a resume — so,
                                    // unlike the saved restore below, it
                                    // does not yield to a scroll during
                                    // the load. A stale pending (chapter
                                    // mismatch) is dropped, not applied.
                                    pendingBookmarkPos = null
                                    if (bmPos.chapter == vv.index) {
                                        sectionTracker.restoredGen = vv.docGen
                                        sectionTracker.saved = bmPos
                                        applySectionRestore(vv.docGen, bmPos)
                                    }
                                } else {
                                    // Freshest position wins: `saved` is
                                    // throttled (500ms), so after a fast
                                    // scroll + settings reload it can lag
                                    // a page behind; `lastReported` is the
                                    // latest report from the same document
                                    // (gen-guarded on arrival), `saved` is
                                    // the persisted fallback (reopen).
                                    val pos = sectionTracker.lastReported ?: sectionTracker.saved
                                    if (pos != null && sectionTracker.restoredGen != vv.docGen &&
                                        sectionTracker.scrolledGen != vv.docGen
                                    ) {
                                        sectionTracker.restoredGen = vv.docGen
                                        applySectionRestore(vv.docGen, pos)
                                    }
                                }
                            }
                        },
                        onSwipeLeft = {
                            val v = vm
                            if (v != null && v.readingMode == ReadingMode.PAGED_HORIZONTAL) {
                                // Paged mode, strip math (show() uses
                                // tx = -physLeft): LTR next pages sit to
                                // the right, so a leftward swipe (content
                                // dragged left) advances; RTL next pages
                                // sit to the left, so a leftward swipe
                                // goes back. The old mapping had this
                                // backwards for both directions (never
                                // noticed because onDown killed swipes).
                                turnPage(v, forward = v.isEnglish)
                            }
                        },
                        onSwipeRight = {
                            val v = vm
                            if (v != null && v.readingMode == ReadingMode.PAGED_HORIZONTAL) {
                                // Mirror of the above: RTL next pages sit
                                // to the left, so a rightward swipe
                                // (content dragged right) advances.
                                turnPage(v, forward = !v.isEnglish)
                            }
                        },
                        // Native tap edges (see ReaderWebView): the
                        // position-to-direction map is the JS tap-zone
                        // map, NOT the swipe map — tapping the side a
                        // page sits on turns to it. RTL: left = forward,
                        // right = back. LTR: the mirror.
                        onTapLeftEdge = {
                            val v = vm
                            if (v != null && v.readingMode == ReadingMode.PAGED_HORIZONTAL) {
                                turnPage(v, forward = !v.isEnglish)
                            }
                        },
                        onTapRightEdge = {
                            val v = vm
                            if (v != null && v.readingMode == ReadingMode.PAGED_HORIZONTAL) {
                                turnPage(v, forward = v.isEnglish)
                            }
                        },
                        // Middle tap (both modes, native-viewer parity):
                        // toggles fullscreen — the top/bottom bars and
                        // the system bars hide or come back, exactly as
                        // the top-bar fullscreen button does. The
                        // floating exit button stays as the other way
                        // out while fullscreen is on.
                        onTapMiddle = { fullscreenUi = !fullscreenUi }
                    )
                }
                // Smart eye care (upstream __smartEyeCare): a warm
                // tint + dim over the page only, under the pill and
                // the footnote bubble; touches pass through to the
                // WebView below (a plain Box consumes nothing).
                EyeCareOverlay(warmth = smartEyeWarmth, brightness = smartBrightness)
                // Paged mode: ComicScreen-style page-move preview,
                // text edition — a small "page X of Y" pill, so a turn
                // is never a blind jump and a stuck pager (frozen
                // number) is visible at a glance. Hidden while the
                // pager is still building (0/0) and in fullscreen.
                if (modeNow == ReadingMode.PAGED_HORIZONTAL && !fullscreenUi &&
                    pagedPageCount > 0 && pagedPage in 1..pagedPageCount
                ) {
                    // Book-wide numbers (ReadEra-style) when the
                    // cache can calibrate them: the current page
                    // across the whole book, not just this chapter.
                    // "~" marks an estimated total (some chapters
                    // not yet counted); without any calibration the
                    // pill falls back to the chapter-local numbers.
                    val bookNumbers = estimateWeights?.let { w ->
                        vm?.let { v -> bookPageNumbers(pagedCountsForPill, w, v.index, pagedPage) }
                    }
                    Text(
                        text = when (val n = bookNumbers) {
                            null -> stringResource(R.string.page_indicator, pagedPage, pagedPageCount).localizedDigits(faUi)
                            else -> if (n.exact) stringResource(R.string.page_indicator, n.page, n.total).localizedDigits(faUi)
                            else stringResource(R.string.page_indicator_approx, n.page, n.total).localizedDigits(faUi)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 8.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                // Paged mode, pager still building: the page pill
                // above is hidden (0/0), so show a "preparing" pill
                // in the same spot instead of a blank reader.
                if (modeNow == ReadingMode.PAGED_HORIZONTAL && !fullscreenUi &&
                    pagerBuilding && pagedPageCount == 0
                ) {
                    Text(
                        text = stringResource(R.string.pager_building),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 8.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                // Vertical mode: book-wide numbers from summed
                // chapter heights (see verticalBookPageNumbers).
                // NO document-geometry fallback: the old fallback
                // showed ceil(stitchedDocHeight / viewport), which
                // grew with every chapter stitched in while
                // scrolling — exactly the reported bug
                // (2026-12-13). Until heights can calibrate (a
                // second or so after open), no pill is better than
                // a wrong, growing one.
                val verticalBookNumbers = verticalSection?.let { sec ->
                    val viewportH = canonicalViewport?.second?.toFloat() ?: 0f
                    estimateWeights?.let { w ->
                        verticalBookPageNumbers(
                            verticalCountsForPill, w,
                            sec.chapter, sec.fraction, viewportH
                        )
                    }
                }
                if (modeNow == ReadingMode.CONTINUOUS_VERTICAL && !fullscreenUi &&
                    verticalBookNumbers != null
                ) {
                    Text(
                        text = when (val n = verticalBookNumbers) {
                            null -> ""
                            else -> if (n.exact) stringResource(R.string.page_indicator, n.page, n.total).localizedDigits(faUi)
                            else stringResource(R.string.page_indicator_approx, n.page, n.total).localizedDigits(faUi)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 8.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                // Vertical mode: the next chapter is stitched in on
                // scroll, so show a thin bar while an append/prepend is
                // in flight — the user sees "loading" instead of a dead
                // end at the bottom of the page.
                if (modeNow == ReadingMode.CONTINUOUS_VERTICAL && vm?.isAppending == true) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                    )
                }
                if (fullscreenUi) {
                    IconButton(
                        onClick = { fullscreenUi = false },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .clip(CircleShape)
                            .background(
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                            )
                    ) {
                        AppIcon(
                            AppIconKind.ExitFullscreen,
                            tint = MaterialTheme.colorScheme.onSurface,
                            size = 18.dp
                        )
                    }
                }
                // Footnote bubble, Moon+ Reader style (see
                // handleFootnoteTap and FootnoteBubble): a bubble in
                // Novelfa's UI surfaces, anchored to the tap point,
                // with a triangle tail pointing at it, popping in
                // with a spring scale pivoting at the tail. The
                // transparent layer over
                // the page dismisses it on any tap outside; a scroll,
                // back key, chapter/page change or fullscreen toggle
                // closes it too (see the onScroll clear, BackHandler
                // and the LaunchedEffect above). The layer vanishes
                // instantly on dismiss while the bubble scales out.
                if (footnoteNote != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable { footnoteNote = null }
                    )
                }
                if (footnoteNote != null || footnoteScale.value > 0.001f) {
                    val note = footnoteNote ?: lastFootnoteNote
                    if (note != null) {
                        val v = vm
                        FootnoteBubble(
                            note = note,
                            tap = footnoteTap,
                            areaSize = footnoteAreaSize,
                            bubbleSize = footnoteBubbleSize,
                            onBubbleSize = { footnoteBubbleSize = it },
                            scale = footnoteScale.value,
                            linkColor = hexToColor(
                                (Themes.findStatic(readerThemeKey) ?: Themes.DARK).link
                            ),
                            fontSizeSp = v?.fontSize ?: 18,
                            lineHeight = (v?.lineHeight ?: 1.8).toFloat(),
                            onOpen = {
                                footnoteNote = null
                                val vv = vm ?: return@FootnoteBubble
                                scope.launch {
                                    if (note.chapterIdx == vv.index) {
                                        if (note.fragment.isNotBlank()) jumpToAnchor(vv, note.fragment)
                                    } else {
                                        if (note.fragment.isNotBlank()) pendingAnchor = note.fragment
                                        gotoChapter(vv, note.chapterIdx)
                                    }
                                }
                            },
                            onNoteLink = { href, label -> openFootnoteLink(href, note, label) },
                            onCopy = {
                                clipboard.setText(AnnotatedString(note.text))
                                scope.launch { snackbar.showSnackbar(copiedMsg) }
                            }
                        )
                    }
                }
                // Whole-book search bar (top of the reading area, so it
                // works in fullscreen too once opened): query field,
                // recent searches below it while nothing is searched,
                // then one row per occurrence (snippet with the match
                // highlighted + page, or chapter title where there
                // is no page) — tap a row to jump to that exact
                // match. There is no chapter-only scope: every
                // search covers the whole book.
                if (searchOpen && vm != null && pageHtml.isNotEmpty()) {
                    // Focus the field (and raise the keyboard) when the
                    // bar opens, so the user types straight away.
                    LaunchedEffect(searchOpen) {
                        searchFocusRequester.requestFocus()
                        keyboardController?.show()
                    }
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            // Opaque, not 0.97 alpha: on a dark reader
                            // theme the book text bled through the
                            // near-white bar as unreadable ghost
                            // lines (phone video 2026-12-13).
                            .shadow(8.dp)
                            .background(MaterialTheme.colorScheme.surface)
                            // In fullscreen the Scaffold top bar is
                            // gone and this bar would slide under
                            // the status bar.
                            .then(
                                if (fullscreenUi) Modifier.statusBarsPadding()
                                else Modifier
                            )
                            .padding(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = {
                                    searchQuery = it
                                    // The shown results belong to the
                                    // old query: hide them while the
                                    // user edits, so the list never
                                    // disagrees with the field (the
                                    // history shows again instead).
                                    if (searchBookShown) searchBookShown = false
                                },
                                singleLine = true,
                                placeholder = { Text(stringResource(R.string.search_hint)) },
                                modifier = Modifier.weight(1f).focusRequester(searchFocusRequester),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        searchWholeBook()
                                        // Submitting must not close the
                                        // keyboard: the user refines the
                                        // query right after, without
                                        // tapping the field again.
                                        searchFocusRequester.requestFocus()
                                        keyboardController?.show()
                                    }
                                )
                            )
                            IconButton(onClick = {
                                searchWholeBook()
                                // The tap moves focus to the button and
                                // hides the keyboard — put it back on
                                // the field, same as the IME action.
                                searchFocusRequester.requestFocus()
                                keyboardController?.show()
                            }) {
                                AppIcon(AppIconKind.Search, tint = LocalContentColor.current, size = 18.dp)
                            }
                            IconButton(onClick = { clearSearch(); searchOpen = false }) {
                                AppIcon(AppIconKind.Close, tint = LocalContentColor.current, size = 16.dp)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (searchCount > 0) {
                                    stringResource(R.string.search_count, searchIndex + 1, searchCount)
                                } else if (searchQuery.isNotBlank() && searchChap >= 0) {
                                    stringResource(R.string.search_no_match)
                                } else {
                                    ""
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { if (searchIndex > 0) goToSearchMatch(searchIndex - 1) },
                                enabled = searchCount > 0
                            ) {
                                Text(stringResource(R.string.search_prev))
                            }
                            TextButton(
                                onClick = { if (searchIndex < searchCount - 1) goToSearchMatch(searchIndex + 1) },
                                enabled = searchCount > 0
                            ) {
                                Text(stringResource(R.string.search_next))
                            }
                        }
                        if (searchBookShown) {
                            if (searchBookBusy) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            } else if (searchBookResults.isEmpty()) {
                                Text(
                                    stringResource(R.string.search_no_match),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            } else {
                                Column(
                                    modifier = Modifier
                                        .heightIn(max = 320.dp)
                                        .verticalScroll(rememberScrollState())
                                ) {
                                    searchBookResults.forEach { result ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    val vv = vm ?: return@clickable
                                                    if (result.chapter == vv.index) {
                                                        // Already there: the marks from
                                                        // the submit are live, jump to
                                                        // this exact match.
                                                        runInChapterSearch(searchQuery, result.matchIndex)
                                                    } else {
                                                        scope.launch {
                                                            pendingSearchQuery = searchQuery
                                                            pendingSearchIndex = result.matchIndex
                                                            pendingSearchChapter = result.chapter
                                                            gotoChapter(vv, result.chapter)
                                                        }
                                                    }
                                                }
                                                .padding(horizontal = 4.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = annotatedSnippet(result),
                                                style = MaterialTheme.typography.bodyMedium,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                // Paged mode: the page inside
                                                // the chapter (1-based). No
                                                // page yet — or vertical mode,
                                                // which has no pages — shows
                                                // the chapter title instead.
                                                text = result.page?.toString()
                                                    ?: (vm?.chapters?.getOrNull(result.chapter)?.title ?: ""),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(start = 8.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            // Recent searches for this book (newest
                            // first, live-filtered by the field):
                            // tap re-runs, long-press deletes one.
                            val historyFiltered = if (searchQuery.isBlank()) {
                                searchHistory
                            } else {
                                searchHistory.filter { it.contains(searchQuery, ignoreCase = true) }
                            }
                            if (historyFiltered.isNotEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .heightIn(max = 200.dp)
                                        .verticalScroll(rememberScrollState())
                                ) {
                                    historyFiltered.forEach { past ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .combinedClickable(
                                                    onClick = {
                                                        searchQuery = past
                                                        searchWholeBook()
                                                        searchFocusRequester.requestFocus()
                                                        keyboardController?.show()
                                                    },
                                                    onLongClick = {
                                                        scope.launch {
                                                            extrasStore.removeSearchHistory(bookId, past)
                                                        }
                                                    }
                                                )
                                                .padding(horizontal = 4.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            AppIcon(
                                                AppIconKind.Clock,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                size = 16.dp
                                            )
                                            Text(
                                                text = past,
                                                style = MaterialTheme.typography.bodyMedium,
                                                modifier = Modifier.padding(start = 12.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                // Highlight bar: while text is selected, one tap on a
                // color wraps the selection in that highlight color
                // (persisted per book). The WebView's own selection
                // ActionMode still offers Copy alongside it. When
                // the selection overlaps an existing highlight, a
                // trash button deletes it — the one action the bar
                // could never do before: a long-press selects
                // instead of clicking, so the tap dialog never
                // opened for it.
                if (selectionActive && vm != null) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            // Opaque like the search bar: 0.97 alpha
                            // let dark-theme text ghost through.
                            .shadow(8.dp)
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                    // Quote-card action above the highlight colors
                    // (2026-12-13: burying it in the floating
                    // ActionMode overflow made it hard to find; the
                    // selection bar is where the hand already is).
                    // The ActionMode item stays for those who use it.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                handleSelectionAction(SelectionMenuAction.QUOTE_CARD)
                            }
                        ) {
                            AppIcon(
                                AppIconKind.Quote,
                                tint = MaterialTheme.colorScheme.primary,
                                size = 18.dp
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.selection_quote_card))
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.highlight_label),
                            style = MaterialTheme.typography.bodySmall
                        )
                        for (color in HIGHLIGHT_COLORS) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(hexToColor(color))
                                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                    .clickable { createHighlight(color) }
                            )
                        }
                        // Delete is ALWAYS in the bar (phone report
                        // 2026-12-13: re-selecting highlighted text
                        // offered no way to remove it — the button
                        // only appeared when the selectionchange
                        // report had identified the mark, which
                        // evidently does not always happen). The
                        // target is queried from the live selection
                        // at tap time; no overlap = a notice.
                        IconButton(
                            onClick = { removeSelectedHighlight() },
                            modifier = Modifier.semantics {
                                contentDescription = highlightRemoveMsg
                            }
                        ) {
                            AppIcon(
                                AppIconKind.Trash,
                                tint = MaterialTheme.colorScheme.error,
                                size = 20.dp
                            )
                        }
                    }
                    }
                }
            }
        }
    }

    // Tapped highlight: change its color or remove it (DOM mark and
    // stored list move together; a stale mark with no stored entry
    // still unwraps from the page on Remove).
    if (tappedHighlightId != null) {
        val hlId = tappedHighlightId!!
        val existing = parseHighlightId(hlId)
        AlertDialog(
            shape = RoundedCornerShape(24.dp),
            onDismissRequest = { tappedHighlightId = null },
            title = { Text(stringResource(R.string.highlight_title)) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.highlight_change_color),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        for (color in HIGHLIGHT_COLORS) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(hexToColor(color))
                                    .border(
                                        if (existing?.color == color) 3.dp else 1.dp,
                                        if (existing?.color == color) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outline,
                                        CircleShape
                                    )
                                    .clickable {
                                        val h = existing ?: return@clickable
                                        scope.launch {
                                            extrasStore.upsertHighlight(bookId, h.copy(color = color))
                                        }
                                        val safeHlId = HtmlText.escapeForJs(hlId)
                                        webView?.evaluateJavascript(
                                            "window.rdrSetHighlightColor('$safeHlId', '$color');", null
                                        )
                                        tappedHighlightId = null
                                    }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    removeHighlight(hlId)
                    tappedHighlightId = null
                }) {
                    Text(stringResource(R.string.highlight_remove))
                }
            },
            dismissButton = {
                TextButton(onClick = { tappedHighlightId = null }) {
                    Text(stringResource(R.string.close))
                }
            }
        )
    }

    // Bookmarks: the per-chapter marks from the top-bar toggle,
    // same dialog shape as the native viewer's list. Tapping a
    // row jumps to that position (jumpToBookmark closes the
    // drawer too); the trash button deletes that one bookmark.
    // The current chapter's row is accented, like the drawer.
    // An empty list states it plainly instead of showing a
    // blank dialog.
    if (bookmarksOpen) {
        AlertDialog(
            shape = RoundedCornerShape(24.dp),
            onDismissRequest = { bookmarksOpen = false },
            title = { Text(stringResource(R.string.reader_bookmarks)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (textBookmarks.isEmpty()) {
                        Text(stringResource(R.string.reader_no_bookmarks))
                    } else {
                        textBookmarks.forEach { bm ->
                            val isCurrent = bm.chapter == vm?.index
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { jumpToBookmark(bm) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = vm?.chapters?.getOrNull(bm.chapter)?.title
                                        ?.takeIf { it.isNotBlank() }
                                        ?: stringResource(
                                            R.string.chapter_fallback, bm.chapter + 1
                                        ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (isCurrent) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        LocalContentColor.current
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                val removeBookmarkDesc = stringResource(
                                    R.string.reader_bookmark_remove
                                )
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            extrasStore.removeTextBookmark(bookId, bm.chapter)
                                        }
                                    },
                                    modifier = Modifier.semantics {
                                        contentDescription = removeBookmarkDesc
                                    }
                                ) {
                                    AppIcon(
                                        AppIconKind.Trash,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        size = 18.dp
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { bookmarksOpen = false }) {
                    Text(stringResource(R.string.close))
                }
            }
        )
    }

    // Quotes list (selection menu → Quote): the saved passages
    // for this book. A row tap jumps to the passage (same
    // chapter-turn + landing the bookmarks dialog uses); the
    // trash deletes that one quote. Same dialog shape as
    // Bookmarks, opened from the same drawer row.
    if (quotesOpen) {
        AlertDialog(
            shape = RoundedCornerShape(24.dp),
            onDismissRequest = { quotesOpen = false },
            title = { Text(stringResource(R.string.quotes_title)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (quotes.isEmpty()) {
                        Text(stringResource(R.string.quotes_empty))
                    } else {
                        quotes.forEach { q ->
                            val isCurrent = q.chapter == vm?.index
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { jumpToQuote(q) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = q.text,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        color = if (isCurrent) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            LocalContentColor.current
                                        }
                                    )
                                    Text(
                                        text = vm?.chapters?.getOrNull(q.chapter)?.title
                                            ?.takeIf { it.isNotBlank() }
                                            ?: stringResource(
                                                R.string.chapter_fallback, q.chapter + 1
                                            ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                val quoteCardDesc = stringResource(
                                    R.string.quote_card_title
                                )
                                IconButton(
                                    onClick = { openQuoteCard(q.text) },
                                    modifier = Modifier.semantics {
                                        contentDescription = quoteCardDesc
                                    }
                                ) {
                                    AppIcon(
                                        AppIconKind.Quote,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        size = 18.dp
                                    )
                                }
                                val removeQuoteDesc = stringResource(
                                    R.string.quote_remove
                                )
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            extrasStore.removeQuote(bookId, q)
                                        }
                                    },
                                    modifier = Modifier.semantics {
                                        contentDescription = removeQuoteDesc
                                    }
                                ) {
                                    AppIcon(
                                        AppIconKind.Trash,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        size = 18.dp
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { quotesOpen = false }) {
                    Text(stringResource(R.string.close))
                }
            },
            dismissButton = {
                if (quotes.isNotEmpty()) {
                    Row {
                        TextButton(onClick = {
                            shareQuotesExport(markdown = true)
                        }) { Text(stringResource(R.string.quotes_export_md)) }
                        TextButton(onClick = {
                            shareQuotesExport(markdown = false)
                        }) { Text(stringResource(R.string.quotes_export_txt)) }
                    }
                }
            }
        )
    }

    quoteCardData?.let { data ->
        QuoteCardDialog(
            data = data,
            onDismiss = { quoteCardData = null },
            // No snackbar here: it renders behind the dialog
            // window as an unreadable white bar (phone report
            // 2026-12-13). The dialog shows its own in-window
            // saved/failed feedback.
            onSaved = {},
            onFailed = {}
        )
    }

    // Unified reading-settings sheet (2026-12-15, comic-sheet
    // parity): font, size, spacing, theme, mode, footnote and
    // auto-scroll in one sectioned ModalBottomSheet instead of
    // four separate dialogs. It stays open while adjusting;
    // every control applies live through the same setters the
    // dialogs used, so nothing about persistence or position
    // restore changed.
    if (settingsOpen) {
        val v = vm
        if (v != null) {
            @Suppress("UNUSED_EXPRESSION")
            rev
            val sheetState = rememberModalBottomSheetState(
                skipPartiallyExpanded = true
            )
            // Local slider values, seeded from the book when the
            // sheet opens; applied on release so a drag does not
            // rebuild the document on every tick.
            var fontSizeLocal by remember {
                mutableFloatStateOf(v.fontSize.toFloat())
            }
            var lhLocal by remember {
                mutableFloatStateOf(v.lineHeight.toFloat())
            }
            var marginLocal by remember {
                mutableFloatStateOf(v.sideMargin.toFloat())
            }
            var paraLocal by remember {
                mutableFloatStateOf(v.paragraphSpacing.toFloat())
            }
            fun applySpacingLocal() {
                scope.launch {
                    v.applySpacing(
                        lhLocal.toDouble(),
                        marginLocal.roundToInt(),
                        paraLocal.toDouble()
                    )
                    webView?.updateSpacingJs(v.spacingCss())
                    webView?.updatePagedStyleJs(v.pagedCss())
                    pageHtml = v.html
                    rev++
                }
            }
            // Font families on disk (IO, once per sheet open).
            var families by remember { mutableStateOf(emptyList<String>()) }
            LaunchedEffect(Unit) {
                families = withContext(Dispatchers.IO) {
                    FontStore(context).list()
                        .map { it.nameWithoutExtension }
                        .filter { it.isNotBlank() }
                        .distinct()
                }
            }
            val allThemes = remember { Themes.ALL + characterPages() }
            ModalBottomSheet(
                onDismissRequest = { settingsOpen = false },
                sheetState = sheetState
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(max = 720.dp)
                ) {
                    // Sticky header: title + close.
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(
                                R.string.reader_settings_title
                            ),
                            style = MaterialTheme.typography.titleMedium
                        )
                        IconButton(onClick = { settingsOpen = false }) {
                            AppIcon(
                                AppIconKind.Close,
                                tint = LocalContentColor.current,
                                size = 18.dp
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        @Composable
                        fun sectionHeader(icon: AppIconKind, labelRes: Int) {
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .padding(top = 12.dp),
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AppIcon(
                                    icon,
                                    tint = MaterialTheme.colorScheme.primary,
                                    size = 18.dp
                                )
                                Text(
                                    text = stringResource(labelRes),
                                    style =
                                        MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        @Composable
                        fun segmented(
                            options: List<Triple<String, Boolean, () -> Unit>>,
                            enabled: Boolean = true
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        MaterialTheme.colorScheme
                                            .surfaceVariant
                                            .copy(alpha = 0.55f)
                                    )
                                    .padding(3.dp),
                                horizontalArrangement =
                                    Arrangement.spacedBy(3.dp)
                            ) {
                                options.forEach { (label, selected, onClick) ->
                                    Box(
                                        modifier = Modifier.weight(1f)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(
                                                if (selected) {
                                                    MaterialTheme
                                                        .colorScheme.primary
                                                } else {
                                                    Color.Transparent
                                                }
                                            )
                                            .clickable(enabled = enabled) {
                                                onClick()
                                            }
                                            .padding(
                                                vertical = 8.dp,
                                                horizontal = 4.dp
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme
                                                .typography.labelMedium,
                                            color = when {
                                                !enabled ->
                                                    LocalContentColor.current
                                                        .copy(alpha = 0.38f)
                                                selected -> MaterialTheme
                                                    .colorScheme.onPrimary
                                                else ->
                                                    LocalContentColor.current
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        @Composable
                        fun valueChip(text: String) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        MaterialTheme.colorScheme
                                            .surfaceVariant
                                            .copy(alpha = 0.55f)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = text,
                                    style =
                                        MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                        @Composable
                        fun settingTitle(
                            labelRes: Int,
                            descRes: Int,
                            enabled: Boolean = true
                        ) {
                            Column(
                                verticalArrangement =
                                    Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = stringResource(labelRes),
                                    style =
                                        MaterialTheme.typography.bodyMedium,
                                    color = if (enabled) {
                                        LocalContentColor.current
                                    } else {
                                        LocalContentColor.current
                                            .copy(alpha = 0.38f)
                                    }
                                )
                                Text(
                                    text = stringResource(descRes),
                                    style =
                                        MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant
                                )
                            }
                        }
                        @Composable
                        fun sliderRow(
                            labelRes: Int,
                            descRes: Int,
                            valueText: String,
                            value: Float,
                            range: ClosedFloatingPointRange<Float>,
                            steps: Int,
                            enabled: Boolean = true,
                            onChange: (Float) -> Unit,
                            onFinished: () -> Unit = {}
                        ) {
                            Column(
                                verticalArrangement =
                                    Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement =
                                        Arrangement.SpaceBetween,
                                    verticalAlignment =
                                        Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        settingTitle(
                                            labelRes, descRes, enabled
                                        )
                                    }
                                    valueChip(valueText)
                                }
                                Slider(
                                    value = value,
                                    onValueChange = onChange,
                                    onValueChangeFinished = onFinished,
                                    valueRange = range,
                                    steps = steps,
                                    enabled = enabled,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        @Composable
                        fun switchRow(
                            labelRes: Int,
                            checked: Boolean,
                            enabled: Boolean = true,
                            onChange: (Boolean) -> Unit
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement =
                                    Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(labelRes),
                                    style =
                                        MaterialTheme.typography.bodyMedium,
                                    color = if (enabled) {
                                        LocalContentColor.current
                                    } else {
                                        LocalContentColor.current
                                            .copy(alpha = 0.38f)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(
                                    checked = checked,
                                    enabled = enabled,
                                    onCheckedChange = onChange
                                )
                            }
                        }

                        // ---------- Text ----------
                        sectionHeader(
                            AppIconKind.Font, R.string.reader_section_text
                        )
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            settingTitle(
                                R.string.choose_font,
                                R.string.reader_font_desc
                            )
                            if (families.isEmpty()) {
                                Text(
                                    text = stringResource(
                                        R.string.reader_no_fonts
                                    ),
                                    style =
                                        MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant
                                )
                            } else {
                                families.forEach { family ->
                                    val selected = family == v.fontFamily
                                    Row(
                                        modifier = Modifier.fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                if (selected) {
                                                    MaterialTheme.colorScheme
                                                        .primaryContainer
                                                } else {
                                                    Color.Transparent
                                                }
                                            )
                                            .clickable {
                                                scope.launch {
                                                    val store =
                                                        FontStore(context)
                                                    val files =
                                                        withContext(
                                                            Dispatchers.IO
                                                        ) {
                                                            store.list()
                                                                .filter {
                                                                    it.nameWithoutExtension
                                                                        .contains(
                                                                            family,
                                                                            ignoreCase = true
                                                                        )
                                                                }
                                                        }
                                                    if (v.changeFontFamily(
                                                            family, files
                                                        )
                                                    ) {
                                                        pageHtml = v.html
                                                        pageBase = v.baseUrl
                                                        rev++
                                                    }
                                                }
                                            }
                                            .padding(
                                                horizontal = 12.dp,
                                                vertical = 10.dp
                                            ),
                                        horizontalArrangement =
                                            Arrangement.SpaceBetween,
                                        verticalAlignment =
                                            Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = family,
                                            style = MaterialTheme
                                                .typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (selected) {
                                            AppIcon(
                                                AppIconKind.Check,
                                                tint = MaterialTheme
                                                    .colorScheme.primary,
                                                size = 18.dp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        sliderRow(
                            labelRes = R.string.font_size,
                            descRes = R.string.reader_font_size_desc,
                            valueText = "\u2066" +
                                "${fontSizeLocal.roundToInt()}"
                                    .localizedDigits(faUi) + "\u2069",
                            value = fontSizeLocal,
                            range = 10f..72f,
                            steps = 30,
                            onChange = { fontSizeLocal = it },
                            onFinished = {
                                scope.launch {
                                    v.setFontSize(
                                        fontSizeLocal.roundToInt()
                                    )
                                    pageHtml = v.html
                                    rev++
                                }
                            }
                        )
                        sliderRow(
                            labelRes = R.string.line_spacing,
                            descRes = R.string.reader_line_spacing_desc,
                            valueText = "\u2066" +
                                String.format(
                                    Locale.US, "%.1f", lhLocal
                                ).localizedDigits(faUi) + "\u2069",
                            value = lhLocal,
                            range = 1.2f..3.0f,
                            steps = 17,
                            onChange = { lhLocal = it },
                            onFinished = { applySpacingLocal() }
                        )
                        sliderRow(
                            labelRes = R.string.paragraph_spacing,
                            descRes =
                                R.string.reader_paragraph_spacing_desc,
                            valueText = "\u2066" +
                                String.format(
                                    Locale.US, "%.1f", paraLocal
                                ).localizedDigits(faUi) + "\u2069",
                            value = paraLocal,
                            range = 0f..2.5f,
                            steps = 24,
                            onChange = { paraLocal = it },
                            onFinished = { applySpacingLocal() }
                        )
                        sliderRow(
                            labelRes = R.string.side_margins,
                            descRes = R.string.reader_side_margins_desc,
                            valueText = "\u2066" +
                                "${marginLocal.roundToInt()}"
                                    .localizedDigits(faUi) + "\u2069",
                            value = marginLocal,
                            range = 0f..160f,
                            steps = 31,
                            onChange = { marginLocal = it },
                            onFinished = { applySpacingLocal() }
                        )
                        TextButton(
                            onClick = {
                                lhLocal = 1.8f
                                marginLocal = 24f
                                paraLocal = 0f
                                applySpacingLocal()
                            },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text(stringResource(R.string.reset_to_default))
                        }

                        // ---------- Display ----------
                        sectionHeader(
                            AppIconKind.Sparkle,
                            R.string.comic_section_display
                        )
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            settingTitle(
                                R.string.choose_theme,
                                R.string.reader_theme_desc
                            )
                            allThemes.chunked(2).forEach { rowThemes ->
                                Row(
                                    horizontalArrangement =
                                        Arrangement.spacedBy(10.dp)
                                ) {
                                    rowThemes.forEach { t ->
                                        Box(Modifier.weight(1f)) {
                                            ThemePreviewCard(
                                                theme = t,
                                                selected =
                                                    t.key == v.theme.key,
                                                onClick = {
                                                    scope.launch {
                                                        if (v.applyTheme(t)) {
                                                            pageHtml = v.html
                                                            pageBase =
                                                                v.baseUrl
                                                            rev++
                                                            withContext(
                                                                Dispatchers.IO
                                                            ) {
                                                                prefs
                                                                    .setReaderTheme(
                                                                        bookId,
                                                                        t.key
                                                                    )
                                                            }
                                                        } else {
                                                            snackbar
                                                                .showSnackbar(
                                                                    themeErr
                                                                )
                                                        }
                                                    }
                                                }
                                            )
                                        }
                                    }
                                    if (rowThemes.size == 1) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            settingTitle(
                                R.string.reading_mode,
                                R.string.reader_mode_desc
                            )
                            segmented(
                                listOf(
                                    Triple(
                                        stringResource(
                                            R.string.mode_horizontal
                                        ),
                                        modeNow ==
                                            ReadingMode.PAGED_HORIZONTAL
                                    ) {
                                        setMode(
                                            ReadingMode.PAGED_HORIZONTAL
                                        )
                                    },
                                    Triple(
                                        stringResource(
                                            R.string.mode_vertical_continuous
                                        ),
                                        modeNow ==
                                            ReadingMode.CONTINUOUS_VERTICAL
                                    ) {
                                        setMode(
                                            ReadingMode.CONTINUOUS_VERTICAL
                                        )
                                    }
                                )
                            )
                            Text(
                                text = stringResource(
                                    R.string.mode_direction_hint
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant
                            )
                        }
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            settingTitle(
                                R.string.footnote_display,
                                R.string.reader_footnote_desc
                            )
                            segmented(
                                listOf(
                                    Triple(
                                        stringResource(
                                            R.string
                                                .footnote_display_navigate
                                        ),
                                        !v.footnotePopup
                                    ) {
                                        scope.launch {
                                            applyFootnoteDisplay(v, false)
                                        }
                                    },
                                    Triple(
                                        stringResource(
                                            R.string.footnote_display_popup
                                        ),
                                        v.footnotePopup
                                    ) {
                                        scope.launch {
                                            applyFootnoteDisplay(v, true)
                                        }
                                    }
                                )
                            )
                        }

                        // ---------- Behavior ----------
                        sectionHeader(
                            AppIconKind.Sliders,
                            R.string.reader_section_behavior
                        )
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            settingTitle(
                                R.string.smart_autoscroll,
                                R.string.reader_autoscroll_desc
                            )
                            segmented(
                                listOf(
                                    Triple(
                                        stringResource(
                                            R.string.smart_autoscroll_off
                                        ),
                                        smartAutoScrollMode == "off"
                                    ) {
                                        scope.launch {
                                            prefs.setSmartAutoScrollMode(
                                                "off"
                                            )
                                        }
                                        autoScrollRunning = false
                                    },
                                    Triple(
                                        stringResource(
                                            R.string.smart_autoscroll_step
                                        ),
                                        smartAutoScrollMode == "step"
                                    ) {
                                        scope.launch {
                                            prefs.setSmartAutoScrollMode(
                                                "step"
                                            )
                                        }
                                        autoScrollRunning = true
                                    },
                                    Triple(
                                        stringResource(
                                            R.string.smart_autoscroll_smooth
                                        ),
                                        smartAutoScrollMode == "smooth"
                                    ) {
                                        scope.launch {
                                            prefs.setSmartAutoScrollMode(
                                                "smooth"
                                            )
                                        }
                                        autoScrollRunning = true
                                    }
                                )
                            )
                            if (autoScrollRunning) {
                                Text(
                                    text = stringResource(
                                        R.string.smart_autoscroll_running
                                    ),
                                    style =
                                        MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            etaMinutes?.let { mins ->
                                if (mins > 0) {
                                    Text(
                                        text = stringResource(
                                            R.string.smart_eta_section,
                                            mins
                                        ),
                                        style = MaterialTheme
                                            .typography.labelMedium,
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant
                                    )
                                }
                            }
                        }
                        sliderRow(
                            labelRes = R.string.smart_autoscroll_speed,
                            descRes =
                                R.string.reader_autoscroll_speed_desc,
                            valueText = "\u2066" +
                                "$smartAutoScrollSpeed"
                                    .localizedDigits(faUi) + "\u2069",
                            value = smartAutoScrollSpeed.toFloat(),
                            range = 10f..240f,
                            steps = 45,
                            enabled = smartAutoScrollMode == "smooth",
                            onChange = {
                                scope.launch {
                                    prefs.setSmartAutoScrollSpeed(
                                        it.roundToInt()
                                    )
                                }
                            }
                        )
                        sliderRow(
                            labelRes = R.string.smart_autoscroll_interval,
                            descRes =
                                R.string.reader_autoscroll_interval_desc,
                            valueText = "\u2066" +
                                String.format(
                                    Locale.US, "%.1f",
                                    smartAutoScrollInterval
                                ).localizedDigits(faUi) + "\u2069",
                            value = smartAutoScrollInterval.toFloat(),
                            range = 0.5f..30f,
                            steps = 58,
                            enabled = smartAutoScrollMode == "step",
                            onChange = {
                                scope.launch {
                                    prefs.setSmartAutoScrollInterval(
                                        it.toDouble()
                                    )
                                }
                            }
                        )
                        sliderRow(
                            labelRes =
                                R.string.smart_autoscroll_step_pct,
                            descRes =
                                R.string.reader_autoscroll_step_desc,
                            valueText = "\u2066" +
                                "$smartAutoScrollStep%"
                                    .localizedDigits(faUi) + "\u2069",
                            value = smartAutoScrollStep.toFloat(),
                            range = 10f..100f,
                            steps = 17,
                            enabled = smartAutoScrollMode == "step",
                            onChange = {
                                scope.launch {
                                    prefs.setSmartAutoScrollStep(
                                        it.roundToInt()
                                    )
                                }
                            }
                        )
                        switchRow(
                            labelRes = R.string.smart_autoscroll_autonext,
                            checked = smartAutoScrollAutoNext,
                            enabled = smartAutoScrollMode != "off"
                        ) { checked ->
                            scope.launch {
                                prefs.setSmartAutoScrollAutoNext(checked)
                            }
                        }
                        switchRow(
                            labelRes = R.string.smart_autoscroll_pause,
                            checked = smartAutoScrollPause,
                            enabled = smartAutoScrollMode != "off"
                        ) { checked ->
                            scope.launch {
                                prefs.setSmartAutoScrollPause(checked)
                            }
                        }
                    }
                }
            }
        }
    }

    if (supportOpen) {
        SupportDialog(onDismiss = { supportOpen = false })
    }

    // Archive choice for a ZIP holding several books (ReadEra's
    // ARCHIVE_COLLISION, as a choice instead of an error): the
    // candidate names are book data from inside the archive, never
    // translated text, so only the dialog title needs a string.
    // Dismissing without a choice closes the reader — there is no
    // book to show until one is chosen.
    if (zipCandidates != null && zipCandidate == null) {
        AlertDialog(
            shape = RoundedCornerShape(24.dp),
            onDismissRequest = { closeReader() },
            title = { Text(stringResource(R.string.archive_choose_book)) },
            text = {
                Column {
                    zipCandidates!!.forEach { candidate ->
                        TextButton(onClick = { zipCandidate = candidate }) {
                            Text(candidate.displayName)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { closeReader() }) {
                    Text(stringResource(R.string.close))
                }
            }
        )
    }

    // Image-save dialog: the tapped image (preview when it is a
    // file; data: images have no file to preview from) with the save
    // icon. Saving writes a copy to Pictures/Novelfa in the gallery
    // (no permission, no picker) and reports the name actually used;
    // a failure leaves the dialog open so the user can retry.
    if (imageToSave != null) {
        val target = imageToSave!!
        val saveLabel = stringResource(R.string.save)
        val cancelLabel = stringResource(R.string.cancel)
        Dialog(onDismissRequest = { imageToSave = null }) {
            Card {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    target.file?.let { file ->
                        AsyncImage(
                            model = file,
                            contentDescription = null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 280.dp),
                            contentScale = ContentScale.Fit
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    Text(
                        text = target.displayName,
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { imageToSave = null }) {
                            Text(cancelLabel)
                        }
                        TextButton(onClick = {
                            scope.launch {
                                val result = ImageSaver.saveToGallery(context, target)
                                result.onSuccess { name ->
                                    snackbar.showSnackbar(imageSavedTemplate.format(name))
                                    imageToSave = null
                                }
                                result.onFailure {
                                    snackbar.showSnackbar(imageSaveFailedMsg)
                                }
                            }
                        }) {
                            AppIcon(
                                kind = AppIconKind.Download,
                                tint = MaterialTheme.colorScheme.primary,
                                size = 18.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(saveLabel)
                        }
                    }
                }
            }
        }
    }

        } // Close particle Box
} // Close ReaderScr

/**
 * The footnote bubble, Moon+ Reader style (PopupNoteLay / pop_note.xml,
 * 10.8 decompiled 2026-11-08, studied 2026-11-09 — reimplemented here
 * in Novelfa's own code, no Moon code copied):
 *
 * - A rounded bubble in Novelfa's own UI surfaces
 *   (surfaceContainerHigh + onSurface — the same tier as dialogs and
 *   cards, following the reader theme; Moon's pale yellow was the
 *   reference, but the user asked for Novelfa's UI instead), anchored
 *   to the tap point: below the tap when the tap is in the top 38%
 *   of the reading area (50% in landscape), otherwise above it, with
 *   a 14dp gap; horizontally centered on the tap and clamped inside
 *   the area.
 * - A 12x8dp triangle tail on the top or bottom edge, pointing at
 *   the tap (clamped to stay 36dp inside the bubble's edges).
 * - A spring scale pop-in/out pivoting at the tail (stiffness 200,
 *   damping 0.625 — the caller's [scale]).
 * - Header: the note number, large and bold, and — only when the
 *   note carries a link — an OPEN button at the other end, in the
 *   reader's link color, jumping to the note in the book. Regular
 *   notes show no button at all.
 * - Body: the note HTML as clickable text (back-link, nested
 *   footnotes); long notes scroll inside the bubble. Long-press
 *   copies the note text.
 *
 * Deliberate differences from Moon: the body max height is capped
 * at 55% of the area and the bubble is clamped vertically too, so a
 * long note never runs off-screen; the exit is the same spring
 * (Moon reverses its jelly animation).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FootnoteBubble(
    note: FootnotePopup,
    tap: Offset,
    areaSize: IntSize,
    bubbleSize: IntSize,
    onBubbleSize: (IntSize) -> Unit,
    scale: Float,
    linkColor: Color,
    fontSizeSp: Int,
    lineHeight: Float,
    onOpen: () -> Unit,
    onNoteLink: (String, String) -> Unit,
    onCopy: () -> Unit
) {
    val density = LocalDensity.current
    // Novelfa's UI, not Moon's yellow: the elevated surface tier
    // (dialogs/cards) + onSurface text, following the reader theme.
    val bubbleColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val bubbleTextColor = MaterialTheme.colorScheme.onSurface
    val hasLink = remember(note.html) {
        Regex("<a\\b", RegexOption.IGNORE_CASE).containsMatchIn(note.html)
    }
    // Geometry in px (Moon's PopupNoteLay.show / onPreDraw).
    val gapPx = with(density) { 14.dp.toPx() }
    val arrowWPx = with(density) { 12.dp.toPx() }
    val minArrowPx = with(density) { 36.dp.toPx() }
    val tapPx = with(density) { Offset(tap.x.dp.toPx(), tap.y.dp.toPx()) }
    val isLandscape = areaSize.width > areaSize.height
    val below = tapPx.y < areaSize.height * (if (isLandscape) 0.50f else 0.38f)
    val leftPx = if (bubbleSize.width >= areaSize.width || areaSize.width <= 0) 0
    else (tapPx.x - bubbleSize.width / 2f).toInt().coerceIn(0, areaSize.width - bubbleSize.width)
    val topPx = if (below) (tapPx.y + gapPx).toInt()
    else (tapPx.y - gapPx - bubbleSize.height).toInt()
    val topClamped = if (areaSize.height <= 0) topPx
    else topPx.coerceIn(0, (areaSize.height - bubbleSize.height).coerceAtLeast(0))
    val arrowLeftPx = if (bubbleSize.width <= 0) minArrowPx
    else (tapPx.x - leftPx - arrowWPx / 2f).coerceIn(
        minArrowPx, (bubbleSize.width - minArrowPx).coerceAtLeast(minArrowPx)
    )
    val pivotX = if (bubbleSize.width <= 0) 0.5f
    else ((arrowLeftPx + arrowWPx / 2f) / bubbleSize.width).coerceIn(0f, 1f)
    val pivotY = if (below) 0f else 1f
    val maxBubbleW = if (areaSize.width <= 0) 340.dp
    else with(density) { (areaSize.width.toDp() - 32.dp).coerceAtLeast(120.dp) }
    val maxBodyH = if (areaSize.height <= 0) 320.dp
    else with(density) { (areaSize.height * 0.55f).toDp() }

    val annotated = remember(note.html, note.text, linkColor, fontSizeSp) {
        if (note.html.isBlank()) AnnotatedString(note.text)
        else spannedNoteText(
            Html.fromHtml(note.html, Html.FROM_HTML_MODE_COMPACT),
            linkColor, fontSizeSp.toFloat()
        )
    }

    Column(
        modifier = Modifier
            .offset { IntOffset(leftPx, topClamped) }
            .widthIn(max = maxBubbleW)
            .onSizeChanged { onBubbleSize(it) }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(pivotX, pivotY)
            }
            .combinedClickable(onClick = {}, onLongClick = onCopy)
    ) {
        if (below) FootnoteTail(arrowLeftPx, bubbleColor)
        Box(
            modifier = Modifier
                .shadow(4.dp, RoundedCornerShape(8.dp))
                .background(bubbleColor, RoundedCornerShape(8.dp))
                .padding(start = 24.dp, top = 24.dp, end = 24.dp, bottom = 24.dp)
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (note.number.isNotBlank()) note.number
                        else stringResource(R.string.footnote),
                        style = TextStyle(
                            fontSize = (fontSizeSp * 1.25f).sp,
                            fontWeight = FontWeight.Bold,
                            color = bubbleTextColor
                        )
                    )
                    Spacer(Modifier.weight(1f))
                    if (hasLink) {
                        TextButton(
                            onClick = onOpen,
                            contentPadding = PaddingValues(8.dp)
                        ) {
                            Text(
                                stringResource(R.string.footnote_open),
                                color = linkColor
                            )
                        }
                    }
                }
                ClickableText(
                    text = annotated,
                    style = TextStyle(
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp * lineHeight).sp,
                        color = bubbleTextColor
                    ),
                    onClick = { offset ->
                        annotated.getStringAnnotations("url", offset, offset)
                            .firstOrNull()?.let { ann ->
                                val label = annotated.text.substring(ann.start, ann.end)
                                onNoteLink(ann.item, label)
                            }
                    },
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .heightIn(max = maxBodyH)
                )
            }
        }
        if (!below) FootnoteTail(arrowLeftPx, bubbleColor, pointUp = false)
    }
}

/** The bubble's 12x8dp triangle tail, pointing up or down. */
@Composable
private fun FootnoteTail(arrowLeftPx: Float, color: Color, pointUp: Boolean = true) {
    val density = LocalDensity.current
    val arrowLeftDp = with(density) { arrowLeftPx.toDp() }
    Canvas(
        modifier = Modifier
            .padding(start = arrowLeftDp)
            .size(12.dp, 8.dp)
    ) {
        val path = Path().apply {
            if (pointUp) {
                moveTo(size.width / 2f, 0f)
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
            } else {
                moveTo(0f, 0f)
                lineTo(size.width, 0f)
                lineTo(size.width / 2f, size.height)
            }
            close()
        }
        drawPath(path, color)
    }
}

/**
 * Turns Android's Html.fromHtml output into a Compose
 * AnnotatedString, keeping the spans the note popup needs:
 * links (as "url" annotations), bold/italic/underline, super/
 * subscript (footnote markers), relative size (<big>), strike-
 * through, and foreground color. Anything else renders as plain
 * text — the note body is prose, not a layout.
 */
private fun spannedNoteText(spanned: Spanned, linkColor: Color, baseSizeSp: Float): AnnotatedString {
    return buildAnnotatedString {
        append(spanned.toString())
        val len = spanned.length
        for (span in spanned.getSpans(0, len, Any::class.java)) {
            val start = spanned.getSpanStart(span)
            val end = spanned.getSpanEnd(span)
            if (start < 0 || end <= start) continue
            when (span) {
                is URLSpan -> {
                    addStringAnnotation("url", span.url, start, end)
                    addStyle(
                        SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline),
                        start, end
                    )
                }
                is StyleSpan -> {
                    val bold = (span.style and Typeface.BOLD) != 0
                    val italic = (span.style and Typeface.ITALIC) != 0
                    addStyle(
                        SpanStyle(
                            fontWeight = if (bold) FontWeight.Bold else null,
                            fontStyle = if (italic) FontStyle.Italic else null
                        ),
                        start, end
                    )
                }
                is UnderlineSpan -> addStyle(
                    SpanStyle(textDecoration = TextDecoration.Underline), start, end
                )
                is StrikethroughSpan -> addStyle(
                    SpanStyle(textDecoration = TextDecoration.LineThrough), start, end
                )
                is SuperscriptSpan -> addStyle(
                    SpanStyle(baselineShift = BaselineShift.Superscript), start, end
                )
                is SubscriptSpan -> addStyle(
                    SpanStyle(baselineShift = BaselineShift.Subscript), start, end
                )
                is RelativeSizeSpan -> addStyle(
                    SpanStyle(fontSize = (span.sizeChange * baseSizeSp).sp), start, end
                )
                is ForegroundColorSpan -> addStyle(
                    SpanStyle(color = Color(span.foregroundColor)), start, end
                )
            }
        }
    }
}
