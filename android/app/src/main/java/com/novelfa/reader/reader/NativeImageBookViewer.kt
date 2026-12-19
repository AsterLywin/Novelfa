package com.novelfa.reader.reader

import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.os.BatteryManager
import android.view.WindowManager
import android.graphics.drawable.Animatable
import android.widget.ImageView
import com.novelfa.reader.findActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.focusable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import android.view.ViewTreeObserver
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.unit.dp
import com.novelfa.reader.R
import com.novelfa.reader.data.BookRepository
import com.novelfa.reader.data.DiagLog
import com.novelfa.reader.data.InPlaceSource
import com.novelfa.reader.domain.Book
import com.novelfa.reader.domain.ReadingStatus
import com.novelfa.reader.domain.effectiveReadingStatus
import com.novelfa.reader.domain.progressPercent
import com.novelfa.reader.domain.localizedDigits
import com.novelfa.reader.domain.rememberPersianUi
import com.novelfa.reader.data.PrefsStore
import com.novelfa.reader.data.ReaderExtrasStore
import com.novelfa.reader.data.TextQuote
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import com.novelfa.reader.data.sha256OfFile
import com.novelfa.reader.theme.AppIcon
import com.novelfa.reader.theme.AppIconKind
import com.novelfa.reader.data.PrefsStoreRankPrefs
import com.novelfa.reader.domain.ProgressionStore
import com.novelfa.reader.domain.ReadingStats
import com.novelfa.reader.domain.XpContentKeyResolver
import com.novelfa.reader.domain.XpSessionTracker
import com.novelfa.reader.domain.XpStore
import android.content.Context
import android.net.Uri
import java.io.File
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The native viewer itself, for PDF and CBZ alike. Render width is
 * the screen width times the zoom factor (1x / 1.5x / 2x, fit-width
 * is 1x); changing zoom re-renders visible pages at the new width,
 * it never scales a stale bitmap up, so zoom stays sharp.
 */
/**
 * Phase 2 (F1): SHA-256 of the bytes behind a book's source Uri —
 * the direct routes' hash source, where no File exists at all.
 * `content://` is streamed once (no working copy is materialized
 * for this); `file://` is hashed as a plain file. Null on any
 * failure; hashing must never fail a credit.
 */
private fun hashFromSourceUri(context: Context, sourceUri: String?): String? {
    if (sourceUri.isNullOrBlank()) return null
    return try {
        when (InPlaceSource.sourceScheme(sourceUri)) {
            "content" -> context.contentResolver.openInputStream(Uri.parse(sourceUri))
                ?.use { input ->
                    val digest = java.security.MessageDigest.getInstance("SHA-256")
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        digest.update(buf, 0, n)
                    }
                    digest.digest().joinToString("") { "%02x".format(it) }
                }
            "file" -> Uri.parse(sourceUri).path
                ?.let { File(it) }?.takeIf { it.isFile }
                ?.let { sha256OfFile(it) }
            else -> null
        }
    } catch (e: Exception) {
        null
    }
}

/**
 * Strip-level pinch detector (2026-11-05): a pinch whose two
 * fingers land on DIFFERENT strip pages.
 *
 * Why this has to live here, above the items: each page box
 * (ZoomablePageContainer) only ever sees the pointers that land
 * inside its own bounds, so a pinch straddling a page boundary
 * reached neither box as a pinch — each box saw one finger and
 * treated it as a drag. This detector sits on the strip itself,
 * so it sees every pointer in the strip at once, whichever page
 * it landed on.
 *
 * It owns EVERY strip pinch, not only straddling ones: when
 * both fingers are on one page, the box's own pinch branch is
 * disabled (see ZoomablePageContainer), so the scale is never
 * applied twice per frame. Paged mode is untouched — it passes
 * no shared state, and its boxes keep their own pinch.
 *
 * How it stays out of the way of everything else: it reads
 * events in the Initial pass (ancestors first) and consumes a
 * move only while two pointers are down. Single-finger drags
 * are never consumed, so list scrolling, per-page panning and
 * taps behave exactly as before. While a pinch runs, the
 * consumed moves also stop the list from scrolling under the
 * pinch and stop the boxes from panning the same fingers a
 * second time. The scale math is the same as the box pinch
 * (start-referenced target on a smoothed span + focalPan
 * against the viewport). At gesture end nothing is published
 * and no page re-renders: the zoom is a layout scale + list
 * scroll, and the pages are decoded once (ComicScreen's rule,
 * 2026-11-09 — see the viewer note).
 */
/**
 * One-canvas strip zoom (2026-11-05): the strip is ONE box —
 * every page laid out at fit size x the SHARED scale, stuck
 * together with no gap and no overlap — so zoom changes the
 * LAYOUT, not a GPU transform inside each page box. The
 * detector owns every strip pinch and writes the ONE shared
 * state (scale + shared cross-axis pan). The focal math
 * therefore anchors in STRIP coordinates, not box
 * coordinates (see PageZoomState.stripScrollDelta /
 * stripCrossOffset):
 * - Main axis: the list scroll IS the pan — each frame the
 *   detector scrolls by the delta that keeps the content
 *   point under the centroid under it.
 * - Cross axis: one shared offset for all pages, around the
 *   centroid.
 * A pinch may start anywhere over content (the centroid must
 * be over an item — over empty space below the last page
 * there is no content point to anchor).
 */
private fun Modifier.stripPinchDetector(
    stripZoomState: MutableState<PageZoomState>,
    listState: LazyListState,
    horizontal: Boolean,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    fitFraction: Float
): Modifier = pointerInput(stripZoomState, listState, horizontal, viewportWidthPx, viewportHeightPx, fitFraction) {
    // awaitPointerEvent is a member of AwaitPointerEventScope,
    // not of PointerInputScope, so the loop lives inside this
    // scope (same pattern as the box loop in ZoomableImage).
    awaitPointerEventScope {
    var pinching = false
    var pinchStartScale = 1f
    var pinchStartSpan = 0f
    var pinchSmoothSpan = 0f
    // The page holding a strip point, from the list layout:
    // the visible item whose main-axis span contains it.
    // Null when the point is on no page (past the last item,
    // or the list has no layout yet) — then no pinch starts.
    fun pageAt(mainPos: Float): Int? {
        val info = listState.layoutInfo.visibleItemsInfo
        for (item in info) {
            val start = item.offset.toFloat()
            val end = start + item.size.toFloat()
            if (mainPos >= start && mainPos < end) return item.index
        }
        return null
    }
    // This item's leading edge in viewport coordinates, from
    // the list layout (negative when scrolled past).
    fun itemOffsetMain(page: Int): Float? {
        val item = listState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.index == page } ?: return null
        return item.offset.toFloat()
    }
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val pressed = event.changes.filter { it.pressed }.sortedBy { it.id.value }
        if (pressed.size >= 2) {
            val c1 = pressed[0].position
            val c2 = pressed[1].position
            val centroid = (c1 + c2) / 2f
            val distance = (c1 - c2).getDistance()
            if (!pinching) {
                // The zoom is global (one canvas), so the
                // anchor is the CENTROID, not the first
                // finger — and it must be over content.
                val mainPos = if (horizontal) centroid.x else centroid.y
                val page = pageAt(mainPos) ?: continue
                itemOffsetMain(page) ?: continue
                pinching = true
                pinchStartScale = stripZoomState.value.scale
                pinchStartSpan = distance
                pinchSmoothSpan = distance
            } else if (distance < MIN_PINCH_SPAN_PX) {
                // Fingers too close for a signal: hold the
                // scale and re-base the gesture reference at
                // the floor (see the box pinch loop), so
                // crossing it again resumes continuously.
                pinchStartScale = stripZoomState.value.scale
                pinchStartSpan = MIN_PINCH_SPAN_PX
                pinchSmoothSpan = distance
                pressed.forEach { it.consume() }
            } else {
                pinchSmoothSpan = smoothPinchSpan(pinchSmoothSpan, distance)
                val newScale = pinchTargetScale(
                    pinchStartScale, pinchStartSpan, pinchSmoothSpan
                )
                val cur = stripZoomState.value
                // Main axis: scroll so the content point under
                // the centroid stays under it. The item under
                // the centroid is re-resolved every frame (the
                // content point stays put by construction, so
                // it is the same item, but the layout moves
                // under it as the strip rescales).
                val mainPos = if (horizontal) centroid.x else centroid.y
                val page = pageAt(mainPos)
                if (page != null) {
                    // Anchor on the FIRST visible item, not the
                    // centroid item: LazyList preserves the first
                    // visible item's offset across the resize, and
                    // every item above the centroid grows too.
                    // Anchoring on the centroid item under-scrolls
                    // by that growth, so the zoom visibly pulls
                    // toward the top of the strip (user report
                    // 2026-12-15: pinching the bottom of the
                    // screen zoomed the top).
                    val off = listState.layoutInfo.visibleItemsInfo
                        .firstOrNull()?.offset?.toFloat()
                    if (off != null) {
                        val delta = stripScrollDelta(off, mainPos, cur.scale, newScale)
                        // dispatchRawDelta, not scrollBy: the loop
                        // below runs in awaitPointerEventScope, a
                        // RESTRICTED scope that may only call its
                        // own suspend members, so no suspend scroll
                        // runs here — and PointerInputScope is not
                        // a CoroutineScope, so nothing can be
                        // launched from it either. dispatchRawDelta
                        // is the synchronous scroll primitive
                        // (what scrollBy applies internally); it
                        // returns the consumed amount, so a
                        // shortfall at the list ends just lets the
                        // focal point drift a little there.
                        if (delta != 0f) listState.dispatchRawDelta(delta)
                    }
                }
                // Cross axis: one shared offset around the
                // centroid (see PageZoomState.stripCrossOffset).
                val (centroidCross, viewportCross) = if (horizontal) {
                    centroid.y to viewportHeightPx
                } else {
                    centroid.x to viewportWidthPx
                }
                val oldCross = if (horizontal) cur.offsetY else cur.offsetX
                val newCross = stripCrossOffset(
                    cur.scale, oldCross, centroidCross, viewportCross,
                    fitFraction, newScale
                )
                stripZoomState.value = if (horizontal) {
                    cur.copy(scale = newScale, offsetY = newCross)
                } else {
                    cur.copy(scale = newScale, offsetX = newCross)
                }
                pressed.forEach { it.consume() }
            }
        } else if (pinching) {
            // The pinch ended: nothing to settle — the zoom is
            // a layout scale + list scroll, and no page
            // re-renders on gesture end (ComicScreen's rule).
            pinching = false
        }
    }
    }
}

/**
 * One PDF search hit's highlight geometry: the hit's rects in
 * the page's own point space (the effect in the viewer calls
 * hitRects with the page size, so the rects come back in
 * points), plus that page size for the scale and the aspect
 * ratio. One value, so the rects and the size they were mapped
 * against can never disagree.
 */
private data class PdfHitGeom(
    val rects: List<PdfiumText.MappedRect>,
    val pageWidth: Float,
    val pageHeight: Float
)

/**
 * Yellow highlight for the current PDF search hit, drawn over
 * the rendered page bitmap. The caller must size this Canvas
 * exactly like the displayed page (same width and aspect
 * ratio, same centering) — the rects are scaled from point
 * space onto the Canvas size, so any size mismatch moves the
 * highlight off the text. The overlay takes no pointer input:
 * it is purely visual, so taps still reach the page below.
 *
 * Where it is exact, and where it is not (stated, not hidden):
 * exact at 1x zoom on landing — every next/prev jump lands
 * the page at 1x with its vertical scroll at the top, and the
 * overlay reproduces the item's own fit-width layout. It does
 * NOT track a pinch zoom/pan or a vertical scroll of a tall
 * page afterwards: those transforms live inside the page item
 * (ZoomablePageContainer / its scroll Column), which this
 * viewer-level overlay cannot see. It is therefore only drawn
 * on the plain fit-width path — no manual/auto crop, no view
 * no split half — where the displayed ratio is the
 * page ratio; on any other path the jump still lands, only the
 * yellow rect is skipped, which is honest where a drawn rect
 * would point at the wrong text.
 */
@Composable
private fun PdfSearchHighlightOverlay(
    geom: PdfHitGeom,
    modifier: Modifier = Modifier
) {
    if (geom.rects.isEmpty()) return
    Canvas(modifier) {
        val sx = size.width / geom.pageWidth
        val sy = size.height / geom.pageHeight
        for (r in geom.rects) {
            drawRect(
                // The text reader's match yellow (#FFD400),
                // translucent so the text stays readable.
                color = Color(0xFFFFD400).copy(alpha = 0.45f),
                topLeft = Offset(r.left * sx, r.top * sy),
                size = Size(
                    (r.right - r.left) * sx,
                    (r.bottom - r.top) * sy
                )
            )
        }
    }
}

/**
 * PDF search UI state in a plain holder (vc12 crash fix): the
 * viewer's giant composition read a null `by remember` delegate
 * for the search result on comic open (R8-optimized release only,
 * mapping line 3613). Delegates initialized in this constructor
 * cannot be null; only the holder itself is remembered.
 */
private class PdfSearchUiState {
    var open by mutableStateOf(false)
    var query by mutableStateOf("")
    var result by mutableStateOf(PdfSearchState(emptyList()))
    var busy by mutableStateOf(false)
    var ran by mutableStateOf(false)
}

/**
 * PDF text UI state (page-text sheet + direct selection), in
 * a plain holder for the same R8 reason as [PdfSearchUiState]:
 * delegates initialized here cannot be read null by the
 * viewer's giant composition. [anchorStart]/[anchorEnd] are
 * the long-pressed word the selection grows from;
 * [pageTextCache] is the last extracted page, so drag
 * extension never re-extracts text it already has.
 */
private class PdfTextUiState {
    var sheetPage by mutableStateOf<Int?>(null)
    var sheetText by mutableStateOf<String?>(null)
    var sheetLoading by mutableStateOf(false)
    var selection by mutableStateOf<PdfSelection?>(null)
    var selectionRects by mutableStateOf<List<PdfiumText.MappedRect>>(emptyList())
    var selectionText by mutableStateOf("")
    var quoteCard by mutableStateOf<QuoteCardData?>(null)
    var anchorStart = 0
    var anchorEnd = 0
    var pageTextCache: PdfPageText? = null
    var selectionStartedAtMs = 0L
    val dragMutex = kotlinx.coroutines.sync.Mutex()
    // Latest-only drag sequence: every drag callback takes a
    // number; a queued callback whose number is no longer the
    // latest is dropped instead of applying a stale finger
    // position after the finger already moved on.
    val dragSeq = AtomicLong(0)
    var hapticForStartMs = 0L
}

/**
 * PDF search overlay, extracted from [NativeImageBookViewer] so the
 * inset regression test can render it alone (and so the viewer body
 * stays readable). Pure UI: every state lives in the caller, this
 * only lays it out. The Column carries `.windowInsetsPadding()` on
 * [statusBarInsets] — without it the bar's top hid under the status
 * bar on edge-to-edge devices (fixed 2026-11-25) — and the field
 * Row carries the `pdfSearchBar` test tag the inset test measures;
 * both are inert at runtime. [statusBarInsets] defaults to the real
 * status bars; the test passes a fake 24dp inset instead, because
 * Robolectric's window reports 0 insets and no injected value ever
 * reaches the composition there (proven 2026-11-25).
 *
 * Behaviour (from task 4b): the bar paints above the top bar and
 * swallows its own taps like the chrome bars, so a tap on it never
 * reaches the page. The field is gated on the searcher: it only
 * ever opens when available, and the enabled flags are the second
 * gate. Prev/next clamp at the ends (no wrap); the count reads
 * "N of M" while there are hits and "No match" once a search ran
 * with none.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun PdfSearchOverlay(
    searchOpen: Boolean,
    searchQuery: String,
    onQueryChange: (String) -> Unit,
    searchResult: PdfSearchState,
    searchRan: Boolean,
    searchAvailable: Boolean,
    searchBusy: Boolean,
    chromeTapSource: MutableInteractionSource,
    onRunSearch: () -> Unit,
    onClearAndClose: () -> Unit,
    onStep: (Int) -> Unit,
    statusBarInsets: WindowInsets = WindowInsets.statusBarsIgnoringVisibility,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        AnimatedVisibility(
            visible = searchOpen,
            modifier = Modifier.fillMaxWidth()
                .clickable(interactionSource = chromeTapSource, indication = null) {},
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth()
                    // Status-bar inset (2026-11-25): this overlay
                    // is a raw Column, not a TopAppBar, and the
                    // activity is edge-to-edge — without the
                    // inset its top ~16dp hid under the status
                    // bar. IgnoringVisibility keeps the padding
                    // constant while the system bars hide/show,
                    // so the bar never jumps mid-toggle.
                    .windowInsetsPadding(statusBarInsets)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.97f))
                    .padding(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.testTag("pdfSearchBar")
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        enabled = searchAvailable,
                        placeholder = { Text(stringResource(R.string.search_hint)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { onRunSearch() }
                        )
                    )
                    IconButton(
                        onClick = { onRunSearch() },
                        enabled = searchAvailable
                    ) {
                        AppIcon(AppIconKind.Search, tint = LocalContentColor.current, size = 18.dp)
                    }
                    IconButton(onClick = { onClearAndClose() }) {
                        AppIcon(AppIconKind.Close, tint = LocalContentColor.current, size = 16.dp)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (searchResult.count > 0) {
                            stringResource(
                                R.string.search_count,
                                searchResult.index + 1, searchResult.count
                            )
                        } else if (searchRan) {
                            stringResource(R.string.search_no_match)
                        } else {
                            ""
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { onStep(-1) },
                        enabled = searchResult.index > 0
                    ) {
                        Text(stringResource(R.string.search_prev))
                    }
                    TextButton(
                        onClick = { onStep(1) },
                        enabled = searchResult.index >= 0 &&
                            searchResult.index < searchResult.count - 1
                    ) {
                        Text(stringResource(R.string.search_next))
                    }
                }
                if (searchBusy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** Sentinel initial for the comic-mode pref flow: distinguishes
 * "not loaded yet" from a legitimately unset (null) value. */
/** One conflated strip-position save (see stripSaveChannel). */
private data class StripSaveRequest(
    val leading: Int,
    val anchor: Int,
    val offsetPx: Int,
    val offsetFraction: Float
)

private const val MODE_PREF_UNSET = "\u0000mode-unset"

/**
 * Mihon tap zones: classify a tap by its screen fractions
 * into -1 (previous), 0 (menu / chrome toggle) or 1 (next).
 * Layouts: "default" thirds, "lshape" diagonal L zones with
 * a centre menu box, "edge" narrow screen edges, "rightleft"
 * halves with a narrow centre menu column so the chrome
 * stays reachable. In paged mode the zones run across the
 * width; in the strip, default/edge run down the height
 * (top = previous, bottom = next) and the other two keep
 * their shape. The reading-start side (right in RTL, left
 * in LTR) is previous; [invert] swaps previous/next.
 */
internal fun comicTapAction(
    layout: String,
    fracX: Float,
    fracY: Float,
    isPaged: Boolean,
    effectiveRtl: Boolean,
    invert: Boolean
): Int {
    // Position along the reading axis, 0 at the reading
    // start: paged RTL starts at the right edge, the strip
    // starts at the top.
    val axis = when {
        !isPaged && (layout == "default" || layout == "edge") -> fracY
        effectiveRtl -> 1f - fracX
        else -> fracX
    }
    val action = when (layout) {
        // Disabled: every tap is a menu tap (bars), never a page turn.
        "none" -> 0
        "edge" -> when {
            axis < 0.15f -> -1
            axis > 0.85f -> 1
            else -> 0
        }
        "rightleft" -> when {
            axis < 0.42f -> -1
            axis > 0.58f -> 1
            else -> 0
        }
        "lshape" -> {
            // Centre menu box; outside it, the diagonal
            // splits previous (start/top side) from next.
            val inCentre = fracX in 0.34f..0.66f && fracY in 0.34f..0.66f
            if (inCentre) {
                0
            } else {
                val diag = if (effectiveRtl) (1f - fracX) + fracY
                else fracX + fracY
                if (diag < 1f) -1 else 1
            }
        }
        else -> when {
            axis < 1f / 3f -> -1
            axis > 2f / 3f -> 1
            else -> 0
        }
    }
    return if (invert) -action else action
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun NativeImageBookViewer(
    book: Book,
    repo: BookRepository,
    onClose: () -> Unit,
    sourceFactory: (CharArray?) -> NativePageSource,
    loadingRes: Int,
    errorRes: Int,
    // True only on the PDF route: the password dialog then
    // uses the PDF strings (title + book title + Unlock),
    // otherwise the ZIP strings (Archive password + OK).
    // Default false, so the CBZ and image-ZIP routes — which
    // do not pass it — keep exactly their old dialog.
    isPdf: Boolean = false,
    // Phase 2 (F1): the file the route resolved for this book's
    // source (PdfReaderRoute's resolvedFile). Null on the direct
    // routes, where no File exists by design — the credit path
    // then falls back to the row's hash and the source Uri.
    resolvedFile: File? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val prefs = remember(context.applicationContext) {
        PrefsStore(context.applicationContext)
    }
    // Daily reading-time counter, same 30 s cadence as the text
    // reader — comic sessions count toward the daily goal too.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            if (lifecycleOwner.lifecycle.currentState
                    .isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
            ) {
                runCatching { prefs.addTodayReadSeconds(30) }
            }
        }
    }
    // Null/sentinel initials distinguish "prefs not loaded yet"
    // from a real value: restore must wait for the real mode.
    // With a "paged" initial, a strip reader whose page count
    // arrived before DataStore emitted restored into the pager,
    // marked itself restored, and then sat at strip position 0
    // when the real mode landed — position not restored at all,
    // and the tracking flow then overwrote the saved page with
    // the drifted one (phone report 2026-12-18).
    val savedModeKey by prefs.readingMode.collectAsState(initial = null)
    val comicModeKey by prefs.comicReadingMode.collectAsState(initial = MODE_PREF_UNSET)
    val modeLoaded = savedModeKey != null && comicModeKey != MODE_PREF_UNSET
    // Comic mode: the comic viewer's own key, falling back to
    // the shared key while unset (see PrefsStore). A stale
    // saved "horizontal" value (the removed strip mode) falls
    // back to paged in fromKey, so no migration is needed.
    val modeNow = ReadingMode.fromKey(
        comicModeKey?.takeIf { it != MODE_PREF_UNSET } ?: savedModeKey ?: "paged"
    )
    val isPaged = modeNow == ReadingMode.PAGED_HORIZONTAL
    // Per-book viewer extras (bookmarks, exact strip offset),
    // kept out of Room on purpose — see ReaderExtrasStore.
    val extras = remember(context.applicationContext) {
        ReaderExtrasStore(context.applicationContext)
    }

    val directionRtl by prefs.comicDirectionRtl.collectAsState(initial = true)
    val sharpenRaw by prefs.comicSharpen.collectAsState(initial = false)
    // PDF ignores comic image-processing prefs (vc23 hid the UI;
    // applying them still inverted/shrank/clipped PDF pages —
    // Aster's 86 vol.10 screenshot 2026-12-16). PDF renders
    // plain: fit-width, no crop/padding/filters/sharpen/dual.
    val sharpen = sharpenRaw && !isPdf
    val sharpenLevel by prefs.comicSharpenLevel.collectAsState(initial = 5)
    val upscaleMode by prefs.comicUpscaleMode.collectAsState(initial = "cubic")
    val filterGrayRaw by prefs.comicFilterGray.collectAsState(initial = false)
    val filterGray = filterGrayRaw && !isPdf
    val filterContrastRaw by prefs.comicFilterContrast.collectAsState(initial = false)
    val filterContrast = filterContrastRaw && !isPdf
    val filterInvertRaw by prefs.comicFilterInvert.collectAsState(initial = false)
    val filterInvert = filterInvertRaw && !isPdf
    val volumeKeysOn by prefs.comicVolumeKeys.collectAsState(initial = false)
    // Koma reader settings: keep screen on, page indicator,
    // immersive start, status overlay, orientation lock.
    val keepScreenOn by prefs.comicKeepScreenOn.collectAsState(initial = false)
    val tapHintSeen by prefs.comicTapHintSeen.collectAsState(initial = true)
    val showPageNumbers by prefs.comicShowPageNumbers.collectAsState(initial = true)
    val immersiveMode by prefs.comicImmersiveMode.collectAsState(initial = false)
    val showStatusOverlay by prefs.comicShowStatusOverlay.collectAsState(initial = true)
    val orientationLock by prefs.comicOrientationLock.collectAsState(initial = "auto")
    // Mihon reader settings (see PrefsStore): tap zones,
    // long tap, transitions, double-tap zoom, navigate pan,
    // split wide, dual invert, brightness, mode toast.
    val tapZoneLayout by prefs.comicTapZoneLayout.collectAsState(initial = "default")
    val invertTapZones by prefs.comicInvertTapZones.collectAsState(initial = false)
    val longTapAction by prefs.comicLongTapAction.collectAsState(initial = "none")
    val pageTransitions by prefs.comicPageTransitions.collectAsState(initial = true)
    val doubleTapZoom by prefs.comicDoubleTapZoom.collectAsState(initial = true)
    val doubleTapZoomSpeed by prefs.comicDoubleTapZoomSpeed.collectAsState(initial = 120)
    val zoomStartPosition by prefs.comicZoomStartPosition.collectAsState(initial = "center")
    val navigatePan by prefs.comicNavigatePan.collectAsState(initial = false)
    val splitWidePagesRaw by prefs.comicSplitWidePages.collectAsState(initial = false)
    val splitWidePages = splitWidePagesRaw && !isPdf
    val dualInvertOrder by prefs.comicDualInvertOrder.collectAsState(initial = false)
    val brightnessRaw by prefs.comicBrightness.collectAsState(initial = 0)
    val brightness = if (isPdf) 0 else brightnessRaw
    val showModeToast by prefs.comicShowModeToast.collectAsState(initial = false)
    // Koma per-series profiles: identity is the collection, else
    // the title minus chapter/volume numbering (comicSeriesKey).
    val perSeriesProfiles by prefs.comicPerSeriesProfiles
        .collectAsState(initial = true)
    val seriesProfiles by prefs.comicSeriesProfiles
        .collectAsState(initial = emptyMap())
    val seriesKey = remember(book.id, book.collectionName, book.title) {
        com.novelfa.reader.data.comicSeriesKey(book.collectionName, book.title)
    }
    val seriesProfileActive = perSeriesProfiles && seriesKey in seriesProfiles
    // Apply the series profile once per open, before the user
    // touches anything; one-shot reads avoid flow-initial races.
    var seriesProfileReady by remember(book.id) { mutableStateOf(false) }
    LaunchedEffect(book.id) {
        if (!isPdf && prefs.comicPerSeriesProfilesEnabled()) {
            prefs.comicSeriesProfile(seriesKey)?.let {
                prefs.applyComicSeriesProfile(it)
            }
        }
        seriesProfileReady = true
    }
    val bookmarks by extras.bookmarks(book.id).collectAsState(initial = emptySet())
    val manualCropRects by extras.cropRects(book.id).collectAsState(initial = emptyMap())
    // Effective book direction: drives the pager direction
    // and the dual-pair order.
    val effectiveRtl = directionRtl
    val pairDirection = if (effectiveRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    var source by remember { mutableStateOf<NativePageSource?>(null) }
    var openError by remember { mutableStateOf(false) }
    // Book password (ZIP archive or PDF document — the name
    // used to say zipPassword, but the PDF dialog writes the
    // same state now, so the name follows the use): null
    // until the user supplies one. The open effect restarts
    // when it changes, so submitting the dialog retries the
    // open with the password. Session-only by design — a
    // password is never persisted.
    var bookPassword by remember { mutableStateOf<CharArray?>(null) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var passwordWrong by remember { mutableStateOf(false) }
    var totalChaptersFixed by remember { mutableStateOf(false) }

    // Open on IO: renderer/zip construction parses the file header
    // and must never block the main thread on a big book.
    LaunchedEffect(book.id, book.filePath, bookPassword) {
        // Cancellation ownership: exiting (or a password change)
        // while the IO open/probe hops run must not discard a
        // live source unclosed — for a PDF that leaks the render
        // document + descriptor and keeps the PDFium library
        // refcount up. openedRef is set inside the IO hop, so
        // it survives withContext throwing CancellationException
        // instead of delivering the value; the catch below
        // closes it unless ownership was handed to `source`.
        var openedRef: NativePageSource? = null
        var handedOff = false
        try {
        DiagLog.i(
            "NovelfaViewer",
            "open native book pdf=$isPdf file=${book.originalFileName}"
        )
        val opened = withContext(Dispatchers.IO) {
            runCatching { sourceFactory(bookPassword) }
                .onFailure {
                    DiagLog.e("NovelfaViewer", "native open failed", it)
                }
                .getOrNull()
                .also { openedRef = it }
        }
        DiagLog.i(
            "NovelfaViewer",
            "native open result pages=${opened?.pageCount}"
        )
        if (opened == null) {
            openError = true
        } else if (opened.pageCount <= 0) {
            // Open failed with a source in hand: for a PDF
            // this is where the password case lives — a
            // wrong or missing password gives 0 pages, and
            // PdfiumNativeSource.needsPassword (trailer
            // check) separates that from a corrupt file.
            // For a CBZ, 0 pages means an empty archive, not
            // a password (encrypted entries still list, and
            // the probe below handles their password), so
            // only the PDF flag triggers the dialog here.
            val needsPw = (opened as? PdfiumNativeSource)?.needsPassword == true
            runCatching { opened.close() }
            if (needsPw) {
                passwordWrong = bookPassword != null
                showPasswordDialog = true
            } else {
                openError = true
            }
        } else {
            // Encrypted entries the password cannot open (or
            // no password yet): ask, do not show a broken book.
            // The probe runs on IO (it reads a full entry).
            // The source is closed; the viewer stays on the
            // loading state under the dialog, and dismissing
            // the dialog without a password lands on the error
            // screen (see the dialog's onDismissRequest).
            val probeOk = if (opened is CbzNativeSource) {
                withContext(Dispatchers.IO) { opened.probePassword() }
            } else if (opened is RarNativeSource) {
                withContext(Dispatchers.IO) { opened.probePassword() }
            } else {
                true
            }
            if (!probeOk) {
                runCatching { opened.close() }
                passwordWrong = bookPassword != null
                showPasswordDialog = true
            } else {
                source = opened
                handedOff = true
            }
        }
        } catch (e: CancellationException) {
            if (!handedOff) {
                withContext(NonCancellable + Dispatchers.IO) {
                    runCatching { openedRef?.close() }
                }
            }
            throw e
        }
    }
    // Declared here, BEFORE the source effect below: the source's
    // onDispose closes the live searcher first (the bridge doc
    // must die before the render document destroys the shared
    // PDFium library), so the state must already be in scope
    // there. The searcher itself is built by the LaunchedEffect
    // further down; this is only the slot.
    var pdfSearcher by remember { mutableStateOf<PdfTextSearcher?>(null) }
    // Exit-while-creating gate for the searcher below: creation
    // runs on IO, so the user can leave while the bridge
    // document is still opening. The holder makes a created
    // searcher visible to the source's onDispose before the
    // state assignment lands, and the gate (checked and
    // cleared under PdfiumLock, the same lock the searcher
    // constructor and source close take) stops a creation
    // that starts after dispose from opening a bridge
    // document into the destroyed PDFium library.
    val pdfSearcherHolder = remember { AtomicReference<PdfTextSearcher?>(null) }
    val pdfSearcherGate = remember { AtomicBoolean(true) }
    // Generation of the live source effect: the async close
    // ticket (below) only clears the gate when no newer source
    // effect has re-armed it meanwhile (password reopen).
    val pdfSearcherGen = remember { AtomicInteger(0) }

    // THE "zip file closed" FIX: `source` is a MutableState, so
    // reading it inside onDispose reads its CURRENT value, not
    // the value the effect started with. When the open effect
    // set source null -> opened, this effect restarted and its
    // old onDispose ran AFTER the state already held the new
    // source — closing the just-opened zip before a single page
    // rendered (page count still showed, because the entry list
    // is built in the constructor, before the close). Capturing
    // the instance in a local val makes dispose close exactly
    // the source this effect instance started with: the old
    // effect closes null (no-op), the live one closes the real
    // source only when the viewer actually leaves.
    DisposableEffect(source) {
        val toClose = source
        val genAtStart = pdfSearcherGen.incrementAndGet()
        // A live source re-arms searcher creation (the previous
        // source's dispose cleared the gate); on exit no new
        // effect runs, so the gate stays cleared.
        if (toClose != null) pdfSearcherGate.set(true)
        // A throw inside onDispose kills the app, so closing a
        // source that is already half-dead must never throw out.
        onDispose {
            // ORDER IS LOAD-BEARING: the PDF searcher's bridge
            // document shares libmodpdfium.so with the render
            // document but does NOT count in libjniPdfium's
            // reference count, so closing the source first
            // destroys the library (FPDF_DestroyLibrary) under
            // the still-open bridge doc and the NEXT open dies
            // natively. The bridge doc goes first, always.
            // Reading pdfSearcher here reads its CURRENT value
            // (that is what we want: whatever searcher is live
            // at dispose time), unlike toClose above, which
            // must be the source this effect started with.
            // The searcher's own effect may close it again
            // afterwards; PdfTextSearcher.close() is idempotent.
            // As a HIGH PdfiumGate ticket, registered HERE on
            // the main thread but executed on the gate worker:
            // the native close no longer blocks the main thread
            // behind a queued render/thumbnail/search (the exit
            // jank), yet its queue position is taken now, so a
            // reopen or searcher creation submitted afterwards
            // can never overtake it and open a document into a
            // library this close then destroys. It also jumps
            // queued LOW work (thumbnails, prefetch, search
            // pages), which then sees the closed source and
            // drops. Serializes with a searcher creation still
            // in flight exactly like the old monitor did: either
            // creation finished first (holder is set, its
            // bridge doc closes here, before the source) or the
            // ticket wins and the cleared gate makes the
            // pending creation skip opening entirely. The gate
            // is only cleared when no newer source effect has
            // re-armed it (password reopen) — that generation's
            // own dispose ticket will clear it in turn.
            val heldSearcher = pdfSearcherHolder.getAndSet(null)
            val liveSearcher = pdfSearcher
            if (toClose is PdfiumNativeSource ||
                heldSearcher != null || liveSearcher != null
            ) {
                PdfiumGate.submit(PdfiumPriority.HIGH) {
                    if (pdfSearcherGen.get() == genAtStart) {
                        pdfSearcherGate.set(false)
                    }
                    runCatching { heldSearcher?.close() }
                    runCatching { liveSearcher?.close() }
                    runCatching { toClose?.close() }
                }
            } else {
                // Comic source: close is a no-op store close,
                // safe and instant on this thread as before.
                runCatching { toClose?.close() }
            }
        }
    }

    // PDF text search (task 4b): the engine ([PdfTextSearcher],
    // see PdfNativeReader.kt) opens its own bridge document over
    // the resolved file, so it needs the file + the session
    // password — both already in scope here. It is built on IO
    // (opening parses the file header) and rebuilt when the
    // password arrives; the dispose effect owns closing it,
    // exactly like the page source above. CBZ and image books
    // have no text layer, so no searcher is built for them;
    // the direct routes have no File, so search stays off
    // there too. When the bridge .so is absent
    // ([PdfiumText.available] is false) the searcher reports
    // available=false and the search entry point says so
    // through the snackbar instead of pretending search works.
    // (The pdfSearcher slot itself is declared above the source
    // effect — its onDispose closes the live searcher first.)
    LaunchedEffect(isPdf, resolvedFile, bookPassword, source) {
        // Drop the old searcher first: the dispose effect below
        // closes exactly the searcher it started with, so the
        // old bridge document is freed before the new one opens.
        pdfSearcher = null
        if (!isPdf) return@LaunchedEffect
        // Wait for the render document: PdfiumCore destroys the
        // shared PDFium library when its last document closes,
        // and the bridge's InitLibrary is call_once — a bridge
        // document opened before the render document on a
        // SECOND open loads into a destroyed library and dies
        // natively (user report 2026-12-15: reopening a PDF
        // throws you out of the app). Opening the bridge only
        // while a render document is alive keeps the library
        // initialized for its whole life.
        if (source == null) return@LaunchedEffect
        val file = resolvedFile ?: return@LaunchedEffect
        if (!file.isFile) return@LaunchedEffect
        // Created on the Pdfium gate behind the gate (see the
        // holder declaration): if the viewer left while this
        // was queued on IO, the gate is cleared and no bridge
        // document opens into the destroyed library; if
        // creation wins the lock, the holder lets onDispose
        // close it before the source. Cancellation after
        // creation (effect restart) closes it here instead of
        // leaking it unassigned — the CAS keeps this from
        // double-closing one onDispose already took.
        var createdRef: PdfTextSearcher? = null
        val genAtCreate = pdfSearcherGen.get()
        try {
            val created = withContext(Dispatchers.IO) {
                PdfiumGate.run(PdfiumPriority.NORMAL) {
                    // Generation check: a creation queued for a
                    // previous source (password reopen re-armed
                    // the gate) must not open a bridge doc for
                    // the old session after the new one starts.
                    if (!pdfSearcherGate.get() ||
                        pdfSearcherGen.get() != genAtCreate
                    ) null
                    else PdfTextSearcher(file, bookPassword)
                        .also {
                            createdRef = it
                            pdfSearcherHolder.set(it)
                        }
                }
            }
            if (!isActive) {
                created?.let {
                    if (pdfSearcherHolder.compareAndSet(it, null)) {
                        withContext(NonCancellable + Dispatchers.IO) {
                            runCatching { it.close() }
                        }
                    }
                }
                return@LaunchedEffect
            }
            pdfSearcher = created
        } catch (e: CancellationException) {
            createdRef?.let {
                if (pdfSearcherHolder.compareAndSet(it, null)) {
                    withContext(NonCancellable + Dispatchers.IO) {
                        runCatching { it.close() }
                    }
                }
            }
            throw e
        }
    }
    DisposableEffect(pdfSearcher) {
        val toClose = pdfSearcher
        // Off the main thread like the source close above; the
        // HIGH ticket also lands before any replacement
        // searcher's creation (NORMAL), so the old bridge doc
        // is freed before the new one opens.
        onDispose {
            if (toClose != null) {
                PdfiumGate.submit(PdfiumPriority.HIGH) {
                    runCatching { toClose.close() }
                }
            }
        }
    }
    // False until the searcher is built AND its bridge document
    // opened: the search entry point reads this, never the
    // searcher's presence alone.
    val pdfSearchAvailable = pdfSearcher?.available == true

    // Search UI state (mirrors the text reader's search bar in
    // ReaderScreen: query field, "N of M" count, prev/next that
    // clamp at the ends). pdfUi.ran is the "a search ran"
    // signal for the "no match" text — a blank query is not a
    // no-match. pdfHitGeom is the current hit's highlight
    // geometry (see the overlay note above); the effect below
    // recomputes it whenever the current hit changes.
    val pdfUi = remember { PdfSearchUiState() }
    val pdfTextUi = remember { PdfTextUiState() }
    val clipboard = LocalClipboardManager.current
    var pdfHitGeom by remember { mutableStateOf<PdfHitGeom?>(null) }
    LaunchedEffect(pdfUi.result.current, pdfSearcher, source) {
        val hit = pdfUi.result.current
        val searcher = pdfSearcher
        val src = source
        if (hit == null || searcher == null || src == null) {
            pdfHitGeom = null
            return@LaunchedEffect
        }
        pdfHitGeom = withContext(Dispatchers.IO) {
            // The page size is the ratio the overlay lays out
            // by, and the nominal size the rects are mapped
            // against: hitRects maps points to bitmap pixels
            // linearly, so calling it with the page size itself
            // returns the rects in point space, and the overlay
            // scales them onto the displayed page.
            val size = runCatching { src.nativePageSize(hit.page) }.getOrNull()
                ?.takeIf { it.first > 0 && it.second > 0 }
                ?: return@withContext null
            val rects = runCatching {
                searcher.hitRects(hit, size.first, size.second)
            }.getOrDefault(emptyList())
            if (rects.isEmpty()) {
                null
            } else {
                PdfHitGeom(rects, size.first.toFloat(), size.second.toFloat())
            }
        }
    }

    val pageCount = source?.pageCount ?: 0
    // Chapter list, CBZ/ZIP only (PDF sources report none). The
    // control appears only when there is something to jump
    // between: two or more folders, or a single folder after
    // root-level pages (a cover before the first chapter). A flat
    // archive, or one folder holding the whole book, shows no
    // chapter control and reads exactly as before.
    val chapters = source?.chapters ?: emptyList()
    val showChapterList = chapters.size > 1 ||
        (chapters.size == 1 && chapters[0].firstPageIndex > 0)
    var showChapters by remember { mutableStateOf(false) }
    var showPageJump by remember { mutableStateOf(false) }
    val faUi = rememberPersianUi()
    val savedPage = book.lastChapterIndex
    var restoredPage by remember { mutableStateOf(false) }
    // False until the initial restore has landed AND settled
    // (strip: anchor item at real height, fraction applied).
    // While false, tracking must not save and close/dispose must
    // not overwrite: the list still shows placeholder heights /
    // position 0, and persisting that would destroy the very
    // position being restored.
    var restoreSettled by remember(book.id) { mutableStateOf(false) }
    val initialPage = 0

    // Fill in the lazy-import placeholder (totalChapters == 0) the
    // first time the real page count is known, without touching the
    // saved page index. CBZ import already set the count, so this
    // is a no-op there.
    LaunchedEffect(pageCount, totalChaptersFixed) {
        if (pageCount > 0 && !totalChaptersFixed && book.totalChapters != pageCount) {
            withContext(Dispatchers.IO) {
                runCatching {
                    repo.update(book.copy(totalChapters = pageCount))
                }
            }
            totalChaptersFixed = true
        }
    }

    // Dual page (ComicScreen's 2p view): in paged mode each
    // pager item is a PAIR, not a page. A pair is two consecutive
    // pages side by side, a single page when the book has an odd
    // page left over, or one landscape page SPLIT across the pair
    // (its halves, reading order first) — a wide page shown whole
    // in a portrait slot would shrink to illegibility, and the
    // split is what keeps it readable. Continuous mode ignores
    // dual entirely: a strip is one page wide by definition.
    // Pairs are computed on IO from bounds-only sizes (no pixel
    // decode), cached per source, and only when the switch is on
    // — a dual-off book never pays for them.
    val dualPageRaw by prefs.comicDualPage.collectAsState(initial = false)
    val dualPage = dualPageRaw && !isPdf
    val dualSoloCover by prefs.comicDualSoloCover.collectAsState(initial = true)
    var dualPairs by remember { mutableStateOf<List<DualPair>?>(null) }
    var dualPairsFor by remember { mutableStateOf<NativePageSource?>(null) }
    var dualPairsSolo by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(source, dualPage, dualSoloCover, pageCount) {
        val src = source ?: return@LaunchedEffect
        if (!dualPage || pageCount <= 0) return@LaunchedEffect
        if (dualPairsFor === src && dualPairsSolo == dualSoloCover &&
            dualPairs != null
        ) return@LaunchedEffect
        val pairs = withContext(Dispatchers.IO) {
            runCatching { buildDualPairs(src, pageCount, dualSoloCover) }.getOrNull()
        }
        if (pairs != null) {
            dualPairs = pairs
            dualPairsFor = src
            dualPairsSolo = dualSoloCover
        }
    }
    // Split wide pages (Mihon): single paged mode only —
    // dual mode already splits a wide page across its pair,
    // so the two never stack. Items are computed on IO like
    // the pairs, only while the switch is on, and rebuilt
    // when the reading direction flips (the halves swap
    // reading order with it).
    var splitItems by remember { mutableStateOf<List<SplitWideItem>?>(null) }
    var splitItemsFor by remember { mutableStateOf<NativePageSource?>(null) }
    var splitItemsRtl by remember { mutableStateOf<Boolean?>(null) }
    val useSplit = splitWidePages && !dualPage && splitItems != null
    LaunchedEffect(source, splitWidePages, dualPage, pageCount, effectiveRtl) {
        val src = source ?: return@LaunchedEffect
        if (!splitWidePages || dualPage || pageCount <= 0) return@LaunchedEffect
        if (splitItemsFor === src && splitItemsRtl == effectiveRtl &&
            splitItems != null
        ) return@LaunchedEffect
        val items = withContext(Dispatchers.IO) {
            runCatching {
                buildSplitWideItems(src, pageCount, effectiveRtl)
            }.getOrNull()
        }
        if (items != null) {
            splitItems = items
            splitItemsFor = src
            splitItemsRtl = effectiveRtl
        }
    }
    val pagerPageCount = when {
        dualPage && dualPairs != null -> dualPairs!!.size
        useSplit -> splitItems!!.size
        else -> pageCount
    }

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialPage)
    // One-canvas strip zoom (2026-11-05): ONE shared state for
    // the whole strip — scale + shared cross-axis pan. The zoom
    // changes the layout (each item is fit size x the shared
    // scale), so the pages stay stuck together with no gap and
    // no overlap by construction; the main-axis pan is the list
    // scroll. Two earlier strip models failed on the phone and
    // are gone: a shared GPU scale per box (cfa4beaf + 1a143f8c)
    // crowded every page boundary (vc7), and per-page zoom
    // (13ad461d) zoomed each page on its own (vc8) — the
    // original complaint all over again. Paged mode keeps its
    // own per-box states and is untouched.
    val stripZoomState = remember(book.id) { mutableStateOf(PageZoomState(pageId = "strip")) }
    // Koma-style live zoom percent badge: paged mode's scale
    // lives per page box, so the current page reports it up
    // through NativePageItem; strip mode reads the shared
    // stripZoomState directly in the badge.
    var pagedZoomScale by remember(book.id) { mutableFloatStateOf(1f) }
    val pagerState = rememberPagerState(
        initialPage = initialPage,
        pageCount = { pagerPageCount }
    )
    var currentPage by remember { mutableIntStateOf(initialPage) }

    // Page-size prefetch (2026-12-13, Koma's dimension
    // prefetch in Novelfa's form): probe the sizes of the
    // pages around the current one into the source's cache
    // before their items compose, so a fast fling lands on
    // placeholders already at real height instead of the
    // fixed 200dp box that jumps when the probe returns.
    // Only cheap probes run (header-only ZIP bounds, PDFium
    // page parse — see NativePageSource.pageSizeProbeCheap);
    // RAR/AVIF/nested pages extract on probe, so they stay
    // on-demand and are cached by their own item. The effect
    // restarts as currentPage moves and the window is
    // nearest-first, so a fling keeps filling the pages it
    // is about to reach; ensureActive stops the old window
    // between pages. Cached pages are skipped, so a settled
    // reader pays nothing here.
    LaunchedEffect(source, currentPage, pageCount) {
        val src = source ?: return@LaunchedEffect
        if (pageCount <= 0) return@LaunchedEffect
        val center = currentPage
        withContext(Dispatchers.IO) {
            for (page in pageSizePrefetchWindow(center, pageCount)) {
                ensureActive()
                if (src.cachedPageSize(page) != null) continue
                if (!src.pageSizeProbeCheap(page)) continue
                // LOW priority with a stale check: when the
                // reader already moved past this window, the
                // queued probe is dropped on the gate instead
                // of running ahead of the visible page.
                runCatching {
                    src.nativePageSizePrefetch(page) {
                        currentPage != center
                    }
                }
            }
        }
    }

    // Page-return bitmap park — ComicScreen's pager trick
    // (fx1's drawable map), in Novelfa's own form. Today a page
    // that leaves composition loses its bitmap: the pager's
    // beyond-viewport window is 1 and the strips dispose items
    // as soon as they leave the viewport, so going back to a
    // page re-runs the whole pipeline (zip stream + decode +
    // EXIF rotate + Sobel crop + resize + sharpen + filters).
    // ComicScreen instead parks the finished drawable of the
    // pages around the current one, keyed by page URI, and a
    // re-created page takes its parked drawable instead of
    // re-decoding. This cache is that park, for finished
    // bitmaps: an item hands its bitmap to the cache when it
    // leaves composition, and a new item for the same page and
    // the same render parameters takes it back. Animated pages
    // never park (an Animatable drawable has a playback
    // lifecycle a parked bitmap does not). The cache is
    // per-book: a new book gets a fresh cache, and the close
    // effect below frees the old book's parked bitmaps — a
    // stale bitmap from another book can never be served for
    // the same page number.
    val pageBitmapCache = remember(book.id) { NativePageBitmapCache() }
    DisposableEffect(book.id) {
        onDispose { pageBitmapCache.close() }
    }

    // XP for native books (PDF/CBZ/ZIP pages): the EPUB reader had XP
    // from the start, native books had none — a PDF novel or a manhwa
    // earned nothing. Same rules as the EPUB path, with page = unit:
    // visited-only (slider jumps never credit skipped pages),
    // >= 5 s dwell via [XpSessionTracker], once per page per book
    // (XpLedger), private books excluded, and the book bonus from
    // XpStore (last page credited + >= 90% of pages) applies unchanged.
    // Words come from the page source when it has them
    // ([NativePageSource.pageWords]: the PDFium bridge for
    // PDFs); a source without text data reports 0, which the
    // formula floors to 1 XP — the same result a typical
    // ~500-word PDF page would give, and the only honest value
    // for an image page.
    val rankPrefs = remember(prefs) { PrefsStoreRankPrefs(prefs) }
    val xpTracker = remember(book.id) { XpSessionTracker() }
    // Lazy content-key rekeying (same as the EPUB reader): the first
    // page credit hashes the stored file once and moves the ledger
    // entry from the import UUID to the file SHA-256 key. The
    // resolver object is stable across recompositions, so the
    // LaunchedEffect/close closures below never see a stale key.
    val xpResolver = remember(book.id) { XpContentKeyResolver(XpStore(rankPrefs)) }
    // Independent scope for the dispose safety net (ReaderScreen
    // parity): the composition scope is cancelled on dispose.
    val xpFlushScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.IO) }
    suspend fun xpCreditPage(page: Int) {
        if (book.isPrivate || pageCount <= 0 || page !in 0 until pageCount) return
        // The tracker already consumed this unit (enter/flush)
        // before calling here, and the first credit hashes the
        // file: exiting during that hash cancelled the credit
        // and the unit was lost until re-read. NonCancellable
        // lets the hash + credit finish; it is bounded work.
        withContext(NonCancellable) {
        runCatching {
            rankPrefs.awaitLoaded()
            val hash = if (!xpResolver.resolved) {
                withContext(Dispatchers.IO) {
                    // Phase 2 (F1): hash the file the source
                    // ACTUALLY reads — the route's resolved file
                    // first — never blindly the row's filePath,
                    // which for in-place `content://` books is a
                    // not-yet-materialized working-copy path (or
                    // a stale extension after the strong-sniff
                    // rename) and used to hash to nothing, leaving
                    // the credit on a UUID key forever. Fallbacks,
                    // in order: the row's recorded hash (already
                    // a true digest when present), the source
                    // Uri's bytes (direct routes have no File),
                    // and finally the row's path (copy books:
                    // the stored file itself).
                    if (resolvedFile != null && resolvedFile.isFile) {
                        runCatching { sha256OfFile(resolvedFile) }.getOrNull()
                    } else if (!book.contentHash.isNullOrBlank()) {
                        book.contentHash
                    } else {
                        hashFromSourceUri(context, book.sourceUri)
                            ?: runCatching { sha256OfFile(File(book.filePath)) }.getOrNull()
                    }
                }
            } else {
                null
            }
            // Phase 2 (F2): record the fresh hash through the
            // single rule (first knowledge / unchanged / real
            // change with progress reset) before resolving the
            // credit key, and pass the row's stored hash as the
            // same-content proof for the UUID→content transfer —
            // a changed content must never inherit the old
            // content's UUID entry. A note failure must not
            // lose the credit itself.
            if (hash != null) {
                runCatching { repo.noteContentHash(book.id, hash) }
            }
            val key = xpResolver.resolve(book.id, hash, book.contentHash)
            // Bridge text extraction under PdfiumLock must not
            // run on the main thread (first credit opened the
            // bridge doc there — a hang/ANR risk near exit).
            val words = withContext(Dispatchers.IO) {
                source?.pageWords(page) ?: 0
            }
            XpStore(rankPrefs).creditUnit(key, page, words, pageCount, book.isPrivate)
        }
        }
    }
    // Drive XP from currentPage, not from the pager/list tracking
    // flows: those flows re-emit on a mode switch (and can emit 0
    // first), which would credit the page the user is still on.
    // currentPage only changes when the user actually moves, so a
    // mode toggle, zoom change or restore never credits anything.
    // Dual page gets a SECOND dwell clock: both pages of a pair
    // are on screen together, so both earn their own dwell — the
    // pair's second page is not a skipped page, it was read.
    // A split page has no second page (its halves are one page),
    // and leaving dual settles the second clock through flush.
    val xpTrackerSecond = remember(book.id) { XpSessionTracker() }
    LaunchedEffect(currentPage, pageCount, dualPage, dualPairs) {
        if (pageCount <= 0) return@LaunchedEffect
        // Dual: currentPage is the pair's LAST page (progress), but
        // XP still needs a dwell clock per page — so the pair's
        // first page goes through the first tracker and the second
        // page through the second, exactly the old split, just
        // keyed off the pair instead of currentPage. Entering the
        // last page in the first tracker would leave the first
        // page of every pair uncredited.
        val xpFirst = if (dualPage && dualPairs != null) {
            dualPairs!!.getOrNull(pairIndexForPage(dualPairs!!, currentPage))?.firstPage
                ?: currentPage
        } else {
            currentPage
        }
        xpTracker.enter(xpFirst)?.let { xpCreditPage(it) }
        val second = if (dualPage && dualPairs != null) {
            val pair = dualPairs!!.getOrNull(pairIndexForPage(dualPairs!!, currentPage))
            (pair as? DualPair.Pair)?.secondPage
        } else {
            null
        }
        if (second != null) {
            xpTrackerSecond.enter(second)?.let { xpCreditPage(it) }
        } else {
            xpTrackerSecond.flush()?.let { xpCreditPage(it) }
        }
    }
    DisposableEffect(book.id) {
        onDispose {
            val tracker = xpTracker
            val trackerSecond = xpTrackerSecond
            xpFlushScope.launch {
                runCatching {
                    val flushed = tracker.flush()
                    if (flushed != null) xpCreditPage(flushed)
                    val flushedSecond = trackerSecond.flush()
                    if (flushedSecond != null) xpCreditPage(flushedSecond)
                }
            }
        }
    }
    // Page to land the newly-active state on when the mode flips.
    // Set BEFORE the preference changes (the new state's tracking
    // flow emits its own position 0 immediately on start, so the
    // restore must not read currentPage after the flip — it would
    // read 0 and lose the place).
    var pendingModeTarget by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(pageCount, isPaged, modeLoaded) {
        if (pageCount <= 0 || !modeLoaded) return@LaunchedEffect
        val hadPending = pendingModeTarget != null
        val target = pendingModeTarget?.also { pendingModeTarget = null }
            ?: if (!restoredPage) {
                restoredPage = true
                savedPage.coerceIn(0, pageCount - 1)
            } else {
                return@LaunchedEffect
            }
        if (isPaged) {
            if (target != 0) {
                currentPage = target
                // Dual: the pager moves in pairs, so the restore
                // target (a page) maps to its pair; when pairs
                // are not computed yet the correction effect
                // below lands it once they are.
                val pagerTarget = when {
                    dualPage && dualPairs != null ->
                        pairIndexForPage(dualPairs!!, target)
                    useSplit -> splitIndexForPage(splitItems!!, target)
                    else -> target
                }
                runCatching { pagerState.scrollToPage(pagerTarget) }
            }
            restoreSettled = true
        } else {
            // Exact strip offset: the strip lands where it was,
            // not at the top of the page — including mid-first-
            // page (target 0 with a stored offset), which the old
            // target!=0 guard skipped entirely. The landing item
            // is the stored strip anchor (first visible item),
            // NOT the saved progress page (leading edge); a
            // mode-switch landing uses the target itself.
            val anchor = if (hadPending) null
                else runCatching {
                    extras.stripAnchorPage(book.id).first()
                }.getOrNull()
            val landing = (anchor ?: target).coerceIn(0, pageCount - 1)
            currentPage = landing
            val legacyOffset = if (hadPending) 0 else runCatching {
                extras.scrollOffset(book.id).first()
            }.getOrDefault(0)
            val fraction = if (hadPending) null else runCatching {
                extras.scrollOffsetFraction(book.id).first()
            }.getOrNull()
            // Probe the anchor's real size BEFORE landing so its
            // placeholder is already real height (fresh Telegram
            // / PDF opens have a cold size cache; the fixed
            // 200dp placeholder made a pixel offset land higher
            // or lower than saved). Best-effort: the settle loop
            // below corrects whatever still changes.
            withContext(Dispatchers.IO) {
                runCatching { source?.nativePageSize(landing) }
                runCatching { source?.nativePageSize(landing + 1) }
            }
            runCatching {
                listState.scrollToItem(
                    landing,
                    stripRestoreOffsetPx(fraction, legacyOffset, 0)
                )
            }
            // Settle: as the anchor item's height changes
            // (placeholder -> real, decode, crop), re-apply the
            // fractional offset at the CURRENT height until the
            // height is stable. A user scroll cancels settling
            // instantly — their finger wins. Legacy pixel-only
            // saves keep their pixel offset (already applied).
            var lastSize = -1
            var stableReads = 0
            repeat(30) {
                // Between iterations our own instant corrections
                // are done, so a scroll in progress here is the
                // reader's finger/fling: settling is over and
                // must never yank them back to the saved place.
                if (listState.isScrollInProgress) {
                    restoreSettled = true
                    return@LaunchedEffect
                }
                val info = listState.layoutInfo.visibleItemsInfo
                    .firstOrNull { it.index == landing }
                if (info != null && info.size > 0) {
                    if (fraction != null &&
                        listState.firstVisibleItemIndex == landing
                    ) {
                        val desired =
                            stripRestoreOffsetPx(fraction, 0, info.size)
                        if (kotlin.math.abs(
                                listState.firstVisibleItemScrollOffset - desired
                            ) > 2
                        ) {
                            runCatching {
                                listState.scrollToItem(landing, desired)
                            }
                        }
                    }
                    if (info.size == lastSize) {
                        if (++stableReads >= 3) {
                            restoreSettled = true
                            return@LaunchedEffect
                        }
                    } else {
                        lastSize = info.size
                        stableReads = 0
                    }
                }
                delay(100L)
            }
            restoreSettled = true
        }
    }
    var lastSaveMs by remember { mutableStateOf(0L) }

    suspend fun savePage(page: Int, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastSaveMs < 500) return
        lastSaveMs = now
        if (pageCount <= 0) return
        withContext(Dispatchers.IO) {
            runCatching {
                val current = repo.book(book.id) ?: book
                repo.update(
                    current.copy(
                        lastChapterIndex = page.coerceIn(0, pageCount - 1),
                        totalChapters = pageCount,
                        lastOpenedDate = Instant.now().toString(),
                        lastAnchor = null
                    )
                )
            }
        }
    }

    // Strip position persistence, debounced + conflated: the
    // tracking flow below emits on EVERY scroll frame, and it
    // used to launch two DataStore edits (offset + anchor)
    // plus a throttled DB save per emission — writes queued
    // faster than DataStore could drain them, all for
    // positions the finger had already left. Now each frame
    // only offers its position to a conflated channel (latest
    // wins, intermediates dropped), and one saver writes it
    // once the scroll settles (400ms quiet), or after 2s of
    // continuous scrolling so a long fling still checkpoints.
    // Exactness is unchanged: closeViewer and the dispose
    // flush below write the final position directly and
    // disable this saver first, so a pending debounced write
    // can never overwrite the exact final one with a stale
    // frame. Request = (leading progress page, anchor page,
    // anchor scroll offset).
    // (leading, anchor, offsetPx, offsetFraction)
    val stripSaveChannel = remember(book.id) {
        Channel<StripSaveRequest>(Channel.CONFLATED)
    }
    val stripSaveEnabled = remember(book.id) { AtomicBoolean(true) }
    LaunchedEffect(stripSaveChannel, pageCount) {
        if (pageCount <= 0) return@LaunchedEffect
        for (first in stripSaveChannel) {
            var request = first
            val startedMs = System.currentTimeMillis()
            // Poll the conflated channel instead of a timed
            // receive: a timeout-cancelled receive can drop
            // the very frame it was waiting for.
            while (true) {
                delay(400L)
                val next = stripSaveChannel.tryReceive().getOrNull()
                    ?: break
                request = next
                if (System.currentTimeMillis() - startedMs >= 2000L) {
                    break
                }
            }
            if (!stripSaveEnabled.get()) continue
            val (leading, anchor, offset, fraction) = request
            savePage(leading, force = true)
            runCatching {
                extras.setScrollOffset(book.id, offset)
                extras.setScrollOffsetFraction(book.id, fraction)
                extras.setStripAnchorPage(book.id, anchor)
            }
        }
    }

    // Strip progress (leading edge, PageProgress.kt): the furthest
    // page on screen in the direction of travel. Starts at the
    // saved page; the tracking effect below keeps it current on
    // every scroll emission, including the skipped first one, so
    // the indicator is right from the landing, not from the first
    // page turn.
    var stripProgressPage by remember {
        mutableIntStateOf(savedPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0)))
    }

    // Visible-page tracking, throttled like the EPUB reader's
    // saveProgress (500ms): scrolling through pages must not cost
    // a DB write per page. The effect restarts on a mode switch,
    // so the pager flow replaces the list flow (and vice versa)
    // instead of both tracking at once.
    // The first emission after every restart is skipped on
    // purpose: it is the position the pager/list ALREADY sits at
    // (restore, mode switch, dual toggle), and currentPage
    // already holds it. Accepting it would, on a dual toggle,
    // save the transient pair index as a page number before the
    // correction effect below lands the pager on the right pair.
    // (The strip's leading-edge display update below is NOT
    // skipped: the landing position still has a leading edge.)
    LaunchedEffect(listState, pagerState, pageCount, isPaged, dualPage, dualPairs, useSplit, splitItems) {
        if (pageCount <= 0) return@LaunchedEffect
        var first = true
        // Strip scroll direction, for the leading edge (see
        // PageProgress.kt): reset on every restart, so a landing
        // starts direction-less and reports the first visible item
        // until the user actually scrolls.
        var prevStripIndex = -1
        var prevStripOffset = -1
        var stripDown = false
        // A pending strip write must not land after a mode
        // switch and overwrite the paged position; returning
        // to the strip re-arms the saver for fresh frames.
        stripSaveEnabled.set(!isPaged)
        if (isPaged) {
            snapshotFlow { pagerState.currentPage }.collect { pagerIdx ->
                if (first) {
                    first = false
                    // Sync the anchor to where the pager actually
                    // sits (dual/split items may have loaded after
                    // the user already paged, restarting this
                    // effect): skipping without syncing left
                    // currentPage stale while the counter/slider
                    // followed the pager. No save here — the
                    // position is already the saved one.
                    val anchor = when {
                        dualPage && dualPairs != null ->
                            dualPairs!!.getOrNull(pagerIdx)?.firstPage
                        useSplit ->
                            splitItems!!.getOrNull(pagerIdx)?.page
                        else -> pagerIdx
                    }
                    if (anchor != null && anchor in 0 until pageCount) {
                        currentPage = anchor
                    }
                    return@collect
                }
                // Dual: progress is the spread's LAST page, so the
                // last spread saves page N-1 and the book can
                // complete; the anchor page (currentPage) stays
                // the pair's first page for XP, chapters and crop.
                val page = when {
                    dualPage && dualPairs != null ->
                        dualPairs!!.getOrNull(pagerIdx)?.lastPage
                            ?: return@collect
                    useSplit ->
                        splitItems!!.getOrNull(pagerIdx)?.page
                            ?: return@collect
                    else -> pagerIdx
                }
                if (page in 0 until pageCount) {
                    currentPage = page
                    savePage(page)
                }
            }
        } else {
            // The strip also saves its exact scroll offset, so
            // a close mid-page restores mid-page (see the
            // restore effect). Persistence rides the debounced
            // conflated saver above — one write per settle,
            // never per frame; this flow only updates the UI
            // state and offers the latest position.
            snapshotFlow {
                listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
            }.collect { (page, offset) ->
                // Restore still settling (placeholder heights /
                // fraction correction): this emission is the
                // restore itself, not the reader — never let it
                // move progress or overwrite the saved position.
                if (!restoreSettled) return@collect
                // Leading edge (ComicScreen's scroll rule): the
                // last visible item while scrolling down, the
                // first visible item while scrolling up. The
                // saved progress is the leading edge, so the last
                // page counts the moment it comes on screen; the
                // restore anchor stays the first visible item
                // (saved separately below).
                val lastVisible =
                    listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index
                if (prevStripIndex >= 0) {
                    if (page > prevStripIndex ||
                        (page == prevStripIndex && offset > prevStripOffset)
                    ) {
                        stripDown = true
                    } else if (page < prevStripIndex ||
                        (page == prevStripIndex && offset < prevStripOffset)
                    ) {
                        stripDown = false
                    }
                }
                prevStripIndex = page
                prevStripOffset = offset
                val leading = stripLeadingPage(page, lastVisible, stripDown)
                    .coerceIn(0, pageCount - 1)
                stripProgressPage = leading
                if (first) {
                    first = false
                    // Anchor = first visible item, synced even on
                    // the skipped first emission (see paged twin).
                    if (page in 0 until pageCount) currentPage = page
                    return@collect
                }
                if (page in 0 until pageCount) {
                    currentPage = page
                    // Offer only: the conflated saver above
                    // writes on settle, never per frame.
                    val itemSize = listState.layoutInfo.visibleItemsInfo
                        .firstOrNull { it.index == page }?.size ?: 0
                    stripSaveChannel.trySend(
                        StripSaveRequest(
                            leading, page, offset,
                            stripOffsetFraction(offset, itemSize)
                        )
                    )
                }
            }
        }
    }

    // Fractional slider position for continuous modes
    // (ComicScreen's fractional page offset): index + the
    // fraction of the first visible page scrolled past, so the
    // slider sits between pages while a page is half-scrolled
    // instead of snapping to integers. Tracked in a flow:
    // layoutInfo is not composition-observable, but the scroll
    // offset changes every scroll frame, so the flow emits
    // continuously while scrolling and the size read is fresh.
    var stripPosition by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(listState, pageCount) {
        if (pageCount <= 0) return@LaunchedEffect
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            val first = index.coerceIn(0, pageCount - 1)
            val info = listState.layoutInfo.visibleItemsInfo
                .firstOrNull { it.index == first }
            val fraction = if (info != null && info.size > 0) {
                (offset.toFloat() / info.size).coerceIn(0f, 1f)
            } else {
                0f
            }
            stripPosition = (first + fraction)
                .coerceIn(0f, (pageCount - 1).toFloat())
        }
    }

    // Dual-toggle landing: when dual turns on, or pairs finish
    // loading, the pager index (a page index until now) must
    // become the pair holding the current page; when dual turns
    // off, the pair index must become the page again. Without
    // this the pager would sit on a meaningless index after the
    // toggle, and the tracking effect above would save it as a
    // page number. The skipped first emission above is what makes
    // this race-free in either effect order.
    LaunchedEffect(dualPage, dualPairs, isPaged, useSplit, splitItems) {
        if (!isPaged || pageCount <= 0) return@LaunchedEffect
        // Split: land on the current page's first-read half.
        // (Toggling split while sitting on a second half
        // lands back on its first half — the page is kept,
        // the half is not, like the dual landing keeping
        // the spread.)
        val target = when {
            dualPage && dualPairs != null ->
                pairIndexForPage(dualPairs!!, currentPage)
            useSplit -> splitIndexForPage(splitItems!!, currentPage)
            !dualPage && !splitWidePages -> currentPage
            else -> return@LaunchedEffect
        }
        if (pagerState.currentPage != target) {
            runCatching { pagerState.scrollToPage(target) }
        }
    }

    // Progress page (PageProgress.kt): the FURTHEST page on
    // screen, which is what the saved progress, the page
    // indicator, the paged slider and the next arrow follow.
    // In dual mode that is the spread's last page; in the strip
    // it is the leading edge in the direction of travel; in
    // single-page mode it is the page itself. currentPage keeps
    // the anchor meaning (first page of the pair / first visible
    // item) for restore, XP, chapters, bookmarks and crop.
    val progressPage = if (isPaged) {
        if (dualPage && dualPairs != null) {
            dualPairs!!.getOrNull(pairIndexForPage(dualPairs!!, currentPage))?.lastPage
                ?: currentPage
        } else {
            currentPage
        }
    } else {
        stripProgressPage
    }
    // Arrow enablement follows the same two ends: previous exists
    // when the anchor can step back (in dual mode, when the
    // current spread is not the first — the anchor of the first
    // spread is its second page, so currentPage > 0 alone would
    // leave the button enabled-but-dead there), next exists while
    // the furthest page on screen is not the last page.
    val canPrev = when {
        isPaged && dualPage && dualPairs != null ->
            pairIndexForPage(dualPairs!!, currentPage) > 0
        // Split: the second half of the first page can still
        // step back to its first half.
        isPaged && useSplit -> pagerState.currentPage > 0
        else -> currentPage > 0
    }
    val canNext = if (isPaged && useSplit) {
        pagerState.currentPage < splitItems!!.size - 1
    } else {
        progressPage < pageCount - 1
    }

    fun closeViewer() {
        // The exact final write below wins: no pending
        // debounced strip write may land after it.
        stripSaveEnabled.set(false)
        scope.launch {
            // XP flush first, like ReaderScreen: the home celebration
            // must see the final page, and the dispose safety net
            // above is only a fallback (its flush then finds nothing).
            runCatching {
                val flushed = xpTracker.flush()
                if (flushed != null) xpCreditPage(flushed)
                val flushedSecond = xpTrackerSecond.flush()
                if (flushedSecond != null) xpCreditPage(flushedSecond)
            }
            // Closed before restore settled: keep the saved
            // position untouched instead of overwriting it with
            // the placeholder/zero position on screen.
            if (restoreSettled) savePage(progressPage, force = true)
            if (!isPaged && restoreSettled) {
                val offset = listState.firstVisibleItemScrollOffset
                val itemSize = listState.layoutInfo.visibleItemsInfo
                    .firstOrNull {
                        it.index == listState.firstVisibleItemIndex
                    }?.size ?: 0
                runCatching {
                    extras.setScrollOffset(book.id, offset)
                    extras.setScrollOffsetFraction(
                        book.id, stripOffsetFraction(offset, itemSize)
                    )
                    extras.setStripAnchorPage(
                        book.id,
                        listState.firstVisibleItemIndex
                            .coerceIn(0, (pageCount - 1).coerceAtLeast(0))
                    )
                }
            }
            onClose()
        }
    }

    // System back / gesture close never passes closeViewer, and
    // the throttled tracking save can be up to 500ms stale: save
    // the final page on dispose too, on an IO scope that outlives
    // the composition (same pattern as the XP flush).
    val latestProgressPage = rememberUpdatedState(progressPage)
    val latestPageCount = rememberUpdatedState(pageCount)
    val latestIsPaged = rememberUpdatedState(isPaged)
    val latestRestoreSettled = rememberUpdatedState(restoreSettled)
    DisposableEffect(book.id) {
        onDispose {
            stripSaveEnabled.set(false)
            val page = latestProgressPage.value
            val count = latestPageCount.value
            // Strip offset/anchor were only saved from the
            // composition scope, so a system-back exit inside
            // the DataStore write window restored the right
            // page with a stale offset. Capture them here too.
            val stripOffset = if (!latestIsPaged.value &&
                latestRestoreSettled.value
            ) {
                listState.firstVisibleItemScrollOffset
            } else {
                null
            }
            val stripFraction = if (stripOffset != null) {
                val itemSize = listState.layoutInfo.visibleItemsInfo
                    .firstOrNull {
                        it.index == listState.firstVisibleItemIndex
                    }?.size ?: 0
                stripOffsetFraction(stripOffset, itemSize)
            } else {
                null
            }
            val stripAnchor = if (!latestIsPaged.value &&
                latestRestoreSettled.value
            ) {
                // The end card is item pageCount; never persist
                // it as the restore anchor page.
                listState.firstVisibleItemIndex
                    .coerceIn(0, (latestPageCount.value - 1).coerceAtLeast(0))
            } else {
                null
            }
            if (count > 0) {
                xpFlushScope.launch {
                    if (stripOffset != null && stripAnchor != null) {
                        runCatching {
                            extras.setScrollOffset(book.id, stripOffset)
                            if (stripFraction != null) {
                                extras.setScrollOffsetFraction(
                                    book.id, stripFraction
                                )
                            }
                            extras.setStripAnchorPage(book.id, stripAnchor)
                        }
                    }
                    // Before restore settled the on-screen page
                    // is not the reader's place; don't persist it.
                    if (latestRestoreSettled.value) runCatching {
                        val current = repo.book(book.id) ?: book
                        repo.update(
                            current.copy(
                                lastChapterIndex = page.coerceIn(0, count - 1),
                                totalChapters = count,
                                lastOpenedDate = Instant.now().toString(),
                                lastAnchor = null
                            )
                        )
                    }
                }
            }
        }
    }

    // Top-bar icon cycles both modes (paged -> vertical strip
    // -> paged); the sheet rows pick one directly through
    // setMode below. Both write the comic viewer's own key,
    // never the shared EPUB key.
    fun toggleMode() {
        val next = when (modeNow) {
            ReadingMode.PAGED_HORIZONTAL -> ReadingMode.CONTINUOUS_VERTICAL
            ReadingMode.CONTINUOUS_VERTICAL -> ReadingMode.PAGED_HORIZONTAL
        }
        pendingModeTarget = currentPage
        scope.launch {
            withContext(Dispatchers.IO) {
                prefs.setComicReadingMode(next.key)
            }
        }
    }

    fun setMode(mode: ReadingMode) {
        if (mode == modeNow) return
        pendingModeTarget = currentPage
        scope.launch {
            withContext(Dispatchers.IO) {
                prefs.setComicReadingMode(mode.key)
            }
        }
    }

    /** Direct jump (slider release, chapter, bookmark, overview,
     * page-number dialog): animated when [animate] is set, so the
     * jump glides instead of snapping. Restore and zoom/layout
     * corrections keep the default instant landing: an opening
     * book must not animate to its position. */
    fun jumpTo(page: Int, animate: Boolean = false) {
        scope.launch {
            val target = page.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
            if (isPaged) {
                // Dual: the pager moves in pairs, so a jump to a
                // page lands on its pair (never a half pair).
                val pagerTarget = when {
                    dualPage && dualPairs != null ->
                        pairIndexForPage(dualPairs!!, target)
                    useSplit -> splitIndexForPage(splitItems!!, target)
                    else -> target
                }
                // Page transitions off (Mihon): every turn
                // and jump lands instantly, no glide.
                runCatching {
                    if (animate && pageTransitions) {
                        pagerState.animateScrollToPage(pagerTarget)
                    } else {
                        pagerState.scrollToPage(pagerTarget)
                    }
                }
            } else {
                runCatching {
                    if (animate && pageTransitions) {
                        listState.animateScrollToItem(target)
                    } else {
                        listState.scrollToItem(target)
                    }
                }
            }
        }
    }

    /** Single-page step (prev/next buttons): animated in paged mode. */
    fun stepTo(page: Int) {
        scope.launch {
            val target = page.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
            if (isPaged) {
                val pairs = dualPairs
                if (dualPage && pairs != null) {
                    // Step by PAIR, not by page: the buttons call
                    // this with currentPage +/- 1, and stepping a
                    // single page in dual mode would land mid-pair
                    // and break the pairing. The direction comes
                    // from the requested page vs the current one.
                    if (pairs.isEmpty()) return@launch
                    val dir = if (target > currentPage) 1 else -1
                    val cur = pairIndexForPage(pairs, currentPage)
                    val next = (cur + dir).coerceIn(0, pairs.size - 1)
                    runCatching {
                        if (pageTransitions) {
                            pagerState.animateScrollToPage(next)
                        } else {
                            pagerState.scrollToPage(next)
                        }
                    }
                } else if (useSplit) {
                    // Split: step by ITEM, so next from a wide
                    // page's first half lands on its second
                    // half, not the next page. Direction from
                    // the requested page, like dual above.
                    val dir = if (target > currentPage) 1 else -1
                    val next = (pagerState.currentPage + dir)
                        .coerceIn(0, splitItems!!.size - 1)
                    runCatching {
                        if (pageTransitions) {
                            pagerState.animateScrollToPage(next)
                        } else {
                            pagerState.scrollToPage(next)
                        }
                    }
                } else {
                    runCatching {
                        if (pageTransitions) {
                            pagerState.animateScrollToPage(target)
                        } else {
                            pagerState.scrollToPage(target)
                        }
                    }
                }
            } else {
                runCatching { listState.scrollToItem(target) }
            }
        }
    }

    // PDF search actions (task 4b). searchAll walks every page,
    // so it runs on IO; the landing mirrors the text reader —
    // the first hit becomes current and the viewer jumps to its
    // page. Next/prev step through PdfSearchState (clamped at
    // the ends, no wrap) and jump to the new current hit's page;
    // a jump to the page the viewer already shows is a no-op
    // landing, so stepping between two hits on one page still
    // moves the highlight. Closing the bar clears the query,
    // the results and the highlight, like the text reader's
    // clearSearch.
    fun runPdfSearch() {
        val searcher = pdfSearcher ?: return
        val q = pdfUi.query.trim()
        if (q.isEmpty()) {
            pdfUi.result = PdfSearchState(emptyList())
            pdfUi.ran = false
            return
        }
        scope.launch {
            pdfUi.busy = true
            val hits = withContext(Dispatchers.IO) {
                runCatching { searcher.searchAll(q) }.getOrDefault(emptyList())
            }
            pdfUi.busy = false
            pdfUi.ran = true
            val landed = PdfSearchState(hits).next()
            pdfUi.result = landed
            landed.current?.let { jumpTo(it.page) }
        }
    }

    fun stepPdfSearch(dir: Int) {
        val stepped = if (dir > 0) pdfUi.result.next() else pdfUi.result.prev()
        if (stepped.index == pdfUi.result.index) return
        pdfUi.result = stepped
        stepped.current?.let { jumpTo(it.page) }
    }

    fun clearPdfSearch() {
        pdfUi.query = ""
        pdfUi.result = PdfSearchState(emptyList())
        pdfUi.ran = false
    }

    // PDF text interaction (2026-12-17, both phases — see
    // PdfTextSelection.kt). Phase 1: the page-text sheet.
    // Phase 2: direct on-page selection. Both ride the search
    // bridge ([pdfSearcher]); comics never reach here (isPdf
    // gates every entry point), and PDF already forces
    // single-page fit-width with no crop/dual/split, so the
    // selection's plain-path requirement holds by construction.
    fun clearPdfSelection() {
        // Drop any queued drag callback: it must not resurrect
        // a selection the user just cleared.
        pdfTextUi.dragSeq.incrementAndGet()
        pdfTextUi.selection = null
        pdfTextUi.selectionRects = emptyList()
        pdfTextUi.selectionText = ""
    }

    fun copyPdfText(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        clipboard.setText(AnnotatedString(t))
        scope.launch { snackbar.showSnackbar(context.getString(R.string.copied)) }
    }

    fun savePdfQuote(page: Int, start: Int, end: Int, text: String) {
        val t = text.trim()
        if (t.isEmpty() || end <= start) return
        scope.launch {
            // Daily-quote quest counter: only a genuinely new quote
            // in a non-private book counts (same privacy rule as XP
            // credits; awaitLoaded guards the counter RMW).
            val added = extras.addQuote(
                book.id,
                TextQuote(page, start, end, t, System.currentTimeMillis())
            )
            if (added && !book.isPrivate) {
                rankPrefs.awaitLoaded()
                ProgressionStore(rankPrefs).bumpCounter(
                    ProgressionStore.COUNTER_QUOTES,
                    ReadingStats.dateKey(java.util.Calendar.getInstance())
                )
            }
            snackbar.showSnackbar(context.getString(R.string.quote_saved))
        }
    }

    fun openPdfQuoteCard(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        pdfTextUi.quoteCard = QuoteCardData(
            text = t,
            bookTitle = book.title,
            badgeLabel = context.getString(R.string.quote_card_badge),
            wordmark = context.getString(R.string.quote_card_wordmark),
            coverPath = book.coverPath
        )
    }

    fun openPdfPageText() {
        val searcher = pdfSearcher
        if (searcher == null || !searcher.available) {
            scope.launch {
                snackbar.showSnackbar(
                    context.getString(R.string.pdf_text_unavailable)
                )
            }
            return
        }
        val page = currentPage
        pdfTextUi.sheetPage = page
        pdfTextUi.sheetText = null
        pdfTextUi.sheetLoading = true
        scope.launch {
            val data = withContext(Dispatchers.IO) {
                runCatching { searcher.pageTextData(page) }.getOrNull()
            }
            if (data != null) pdfTextUi.pageTextCache = data
            // The sheet may have been dismissed meanwhile; only
            // fill the one still showing this page.
            if (pdfTextUi.sheetPage == page) {
                pdfTextUi.sheetText = data?.text ?: ""
                pdfTextUi.sheetLoading = false
            }
        }
    }

    // Refresh the highlight rects for the current selection.
    // Called ONLY when the range changed (the gesture layer
    // throttles the char lookups), never per drag frame.
    suspend fun refreshPdfSelectionRects() {
        val sel = pdfTextUi.selection ?: return
        val searcher = pdfSearcher ?: return
        val rects = withContext(Dispatchers.IO) {
            runCatching {
                searcher.selectionRects(sel.page, sel.start, sel.end)
            }.getOrDefault(emptyList())
        }
        if (pdfTextUi.selection == sel) pdfTextUi.selectionRects = rects
    }

    /**
     * Long-press anchor: true when text sits under the finger
     * and the word there is now selected; false on empty area
     * or a scanned page, so the gesture falls through to the
     * long-tap action / tap zones exactly as before.
     */
    suspend fun startPdfSelection(page: Int, fracX: Float, fracY: Float): Boolean {
        pdfTextUi.dragSeq.incrementAndGet()
        val searcher = pdfSearcher ?: return false
        if (!searcher.available) return false
        val data = withContext(Dispatchers.IO) {
            val cached = pdfTextUi.pageTextCache
            if (cached != null && cached.page == page) cached
            else runCatching { searcher.pageTextData(page) }.getOrNull()
        } ?: return false
        if (data.text.isBlank()) return false
        val index = withContext(Dispatchers.IO) {
            runCatching { searcher.charIndexAtFraction(page, fracX, fracY) }
                .getOrDefault(-1)
        }
        if (index < 0 || index >= data.text.length) return false
        pdfTextUi.pageTextCache = data
        val (wordStart, wordEnd) = pdfWordRange(data.text, index)
        pdfTextUi.anchorStart = wordStart
        pdfTextUi.anchorEnd = wordEnd
        val sel = PdfSelection(page, wordStart, wordEnd)
        pdfTextUi.selection = sel
        pdfTextUi.selectionText = pdfSelectionText(data.text, sel)
        pdfTextUi.selectionStartedAtMs = System.currentTimeMillis()
        refreshPdfSelectionRects()
        return true
    }

    /** Drag extension from the anchored word (phase 2). */
    suspend fun extendPdfSelectionLocked(
        page: Int, fracX: Float, fracY: Float, seq: Long
    ) {
        val searcher = pdfSearcher ?: return
        val data = pdfTextUi.pageTextCache?.takeIf { it.page == page } ?: return
        val index = withContext(Dispatchers.IO) {
            runCatching { searcher.charIndexAtFraction(page, fracX, fracY) }
                .getOrDefault(-1)
        }
        // A newer finger position is already queued: this
        // lookup's result is stale, drop it without touching
        // the selection or re-querying highlight rects.
        if (seq != pdfTextUi.dragSeq.get()) return
        if (index < 0) return
        val sel = pdfSelectionFromAnchor(
            page, pdfTextUi.anchorStart, pdfTextUi.anchorEnd,
            index, data.text.length
        )
        if (sel == pdfTextUi.selection || sel.isEmpty) return
        pdfTextUi.selection = sel
        pdfTextUi.selectionText = pdfSelectionText(data.text, sel)
        refreshPdfSelectionRects()
    }

    /** Handle drag after the selection settled (phase 2). */
    suspend fun dragPdfSelectionEdgeLocked(
        page: Int,
        edge: PdfSelectionEdge,
        fracX: Float,
        fracY: Float,
        seq: Long
    ) {
        val searcher = pdfSearcher ?: return
        val current = pdfTextUi.selection?.takeIf { it.page == page } ?: return
        val data = pdfTextUi.pageTextCache?.takeIf { it.page == page } ?: return
        val index = withContext(Dispatchers.IO) {
            runCatching { searcher.charIndexAtFraction(page, fracX, fracY) }
                .getOrDefault(-1)
        }
        if (seq != pdfTextUi.dragSeq.get()) return
        if (index < 0) return
        val sel = pdfSelectionWithEdge(current, edge, index, data.text.length)
        if (sel == current || sel.isEmpty) return
        pdfTextUi.selection = sel
        pdfTextUi.selectionText = pdfSelectionText(data.text, sel)
        refreshPdfSelectionRects()
    }

    // Serialized, latest-only entry points: drag callbacks
    // launch freely from the gesture layer; each takes a
    // sequence number and only the newest queued callback
    // runs its native lookup — the mutex alone kept stale
    // finger positions executing one by one behind the
    // current one, each re-querying highlight rects.
    suspend fun extendPdfSelection(page: Int, fracX: Float, fracY: Float) {
        val seq = pdfTextUi.dragSeq.incrementAndGet()
        pdfTextUi.dragMutex.withLock {
            if (seq == pdfTextUi.dragSeq.get()) {
                extendPdfSelectionLocked(page, fracX, fracY, seq)
            }
        }
    }

    suspend fun dragPdfSelectionEdge(
        page: Int,
        edge: PdfSelectionEdge,
        fracX: Float,
        fracY: Float
    ) {
        val seq = pdfTextUi.dragSeq.incrementAndGet()
        pdfTextUi.dragMutex.withLock {
            if (seq == pdfTextUi.dragSeq.get()) {
                dragPdfSelectionEdgeLocked(page, edge, fracX, fracY, seq)
            }
        }
    }

    // A page turn ends the selection: it belongs to its page.
    LaunchedEffect(currentPage) {
        val sel = pdfTextUi.selection
        if (sel != null && sel.page != currentPage) clearPdfSelection()
    }

    val density = LocalDensity.current
    val screenWidthPx = with(density) {
        LocalConfiguration.current.screenWidthDp.dp.toPx().toInt()
    }
    val screenHeightPx = with(density) {
        LocalConfiguration.current.screenHeightDp.dp.toPx().toInt()
    }
    // Zoom steps: fit-width, 1.5x, 2x. Never below fit-width: a page
    // smaller than the screen is a wasted screen, not a feature.
    val zoomFactors = remember { listOf(1f, 1.5f, 2f) }
    var zoomIndex by remember { mutableIntStateOf(0) }
    // Per-book zoom (Windows parity: PdfZoom_<BookId>): restored on
    // open, saved on every step change. -1 = not loaded yet.
    val savedZoom by extras.zoomIndex(book.id).collectAsState(initial = -1)
    // Koma default zoom percent: applied on open when the
    // book has no per-book step above fit-width. The viewer
    // zooms in steps (1x/1.5x/2x, never below fit-width),
    // so the percent maps to the nearest step.
    val defaultZoomPctRaw by prefs.comicDefaultZoomPct.collectAsState(initial = 100)
    val defaultZoomPct = if (isPdf) 100 else defaultZoomPctRaw
    var defaultZoomApplied by remember(book.id) { mutableStateOf(false) }
    LaunchedEffect(savedZoom, defaultZoomPct) {
        if (savedZoom >= 0 && !defaultZoomApplied) {
            defaultZoomApplied = true
            zoomIndex = if (savedZoom > 0) {
                savedZoom
            } else {
                when {
                    defaultZoomPct >= 175 -> 2
                    defaultZoomPct >= 125 -> 1
                    else -> 0
                }
            }
        }
    }
    LaunchedEffect(zoomIndex) {
        if (savedZoom >= 0 && zoomIndex != savedZoom) {
            extras.setZoomIndex(book.id, zoomIndex)
        }
    }
    val renderWidthPx = (screenWidthPx * zoomFactors[zoomIndex]).toInt().coerceAtLeast(1)
    // After a zoom change the item heights change; land back on the
    // same page instead of wherever the new heights dropped us.
    LaunchedEffect(zoomIndex) {
        if (pageCount > 0) {
            jumpTo(currentPage)
        }
    }
    // Finger zoom (pinch / double-tap) is per page box, NOT a
    // viewer-level scale — NOT the sheet zoom steps above,
    // which are per-book render widths and already apply to
    // all pages. Each Zoomable page box owns its own
    // PageZoomState (see ZoomablePageContainer): zooming one
    // page never moves another, and in the pager the zoom
    // resets when the displayed page changes. Session-only,
    // like ComicScreen's PhotoView zoom: it is deliberately
    // NOT saved per book — a saved 2x would reopen every page
    // zoomed, which is not what a reader expects from a fresh
    // open. The viewer only passes identity keys (the book id
    // as sessionKey, the pager item as slotKey/activeSlotKey)
    // down to the items; it holds no zoom scale itself. The
    // old globalZoom state was removed by the 2026-11-03
    // zoom-engine redesign, which reversed the 32bb0313
    // shared-scale decision.

    // ComicScreen-style chrome. The old bars were always visible
    // and crowded: five text buttons up top, two more below, on a
    // phone that is mostly page. Now a tap anywhere on the page
    // hides both bars (reading goes full-screen) and the next tap
    // brings them back. Tap only: a swipe still turns or scrolls
    // the page, because the pager/list consumes the drag before
    // this detector's up-event can fire — so hiding never eats a
    // page turn. The top bar keeps only icons (chapters, mode,
    // settings); zoom and fit-width moved into the settings sheet,
    // where text buttons have room.
    var chromeVisible by remember { mutableStateOf(true) }
    // Chrome auto-hide (Aster, 2026-12-16): bars fade out after
    // 5s without interaction; a tap anywhere brings them back.
    var chromeTick by remember { mutableIntStateOf(0) }
    val haptic = LocalHapticFeedback.current
    // First-open tap hint: shown once ever, fades by itself.
    var showTapHint by remember { mutableStateOf(false) }
    LaunchedEffect(tapHintSeen) {
        if (!tapHintSeen) {
            showTapHint = true
            delay(3500)
            showTapHint = false
            prefs.setComicTapHintSeen(true)
        }
    }
    var showViewSettings by remember { mutableStateOf(false) }
    var showOverview by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }
    // Koma-style menu drawer (hamburger): sections / history /
    // library tabs. Tab index survives close/reopen in-session.
    var showDrawer by remember { mutableStateOf(false) }
    var drawerTab by remember { mutableIntStateOf(0) }
    // Koma ThumbnailDrawer strip (grid button in bottom HUD).
    var showThumbs by remember { mutableStateOf(false) }
    // History tab state survives tab switches in-session.
    var historyQuery by remember { mutableStateOf("") }
    var historyFavOnly by remember { mutableStateOf(false) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    var showCropEditor by remember { mutableStateOf(false) }
    var showCropSave by remember { mutableStateOf(false) }
    // Double-tap support: the chrome toggle waits 300ms to
    // tell a single tap from the first tap of a double-tap
    // (the same window the page containers use for their
    // double-tap zoom). The OLD rule — a second tap inside
    // the window CANCELS the pending toggle — is what made
    // tap-to-hide look dead on the phone: the 300ms wait
    // feels unresponsive, so the tester taps again, and that
    // re-tap cancelled the very toggle he was waiting for.
    // New rule: a second tap never cancels anything. Only a
    // CONFIRMED double-tap — reported by the container
    // itself, same spot within 300ms, the one that actually
    // zooms — suppresses the pending toggle (tapSuppress).
    // Cost: every chrome toggle takes 300ms (the standard
    // PhotoView trade-off).
    var pendingTapMs by remember { mutableStateOf<Long?>(null) }
    var pendingTapAction by remember { mutableIntStateOf(0) }
    var tapSuppress by remember { mutableStateOf(false) }
    // Long-tap / navigate-pan taps must not also run their
    // tap-zone action on release: reports landing before
    // this instant are dropped (the item and the zoom
    // container each suppress their own report too — this
    // is the belt to their braces).
    var tapSuppressUntilMs by remember { mutableStateOf(0L) }
    // One tap-zone action: menu toggles the chrome, next /
    // previous turn a page (paged) or scroll most of a
    // screen (strip — Mihon's webtoon tap navigation; with
    // navigate-pan on and the strip zoomed, the step is a
    // half screen, panning through the zoomed page first).
    fun executeTapAction(action: Int) {
        chromeTick++
        if (!chromeVisible) {
            // Hidden chrome: any tap only brings the bars back.
            chromeVisible = true
            return
        }
        when {
            action == 0 -> chromeVisible = !chromeVisible
            isPaged -> stepTo(currentPage + action)
            else -> {
                val fraction = if (navigatePan &&
                    stripZoomState.value.scale > 1f
                ) {
                    0.5f
                } else {
                    0.9f
                }
                val delta = action * screenHeightPx * fraction
                scope.launch {
                    runCatching {
                        if (pageTransitions) {
                            listState.animateScrollBy(delta)
                        } else {
                            listState.scrollBy(delta)
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(pendingTapMs) {
        val t = pendingTapMs ?: return@LaunchedEffect
        delay(300)
        if (pendingTapMs == t) {
            if (!tapSuppress) executeTapAction(pendingTapAction)
            tapSuppress = false
            pendingTapMs = null
        }
    }
    // Reading-mode snackbar on open (Mihon, opt-in): once
    // per book, when the source is ready. One-shot pref
    // reads, so a flow-initial default never decides it.
    var modeToastShown by remember(book.id) { mutableStateOf(false) }
    LaunchedEffect(source, book.id) {
        if (source == null || modeToastShown) return@LaunchedEffect
        modeToastShown = true
        if (prefs.comicShowModeToast.first()) {
            val mode = ReadingMode.fromKey(
                prefs.comicReadingMode.first() ?: prefs.readingMode.first()
            )
            val label = if (mode == ReadingMode.PAGED_HORIZONTAL) {
                context.getString(R.string.mode_horizontal) + " · " +
                    context.getString(
                        if (prefs.comicDirectionRtl.first()) {
                            R.string.comic_direction_rtl
                        } else {
                            R.string.comic_direction_ltr
                        }
                    )
            } else {
                context.getString(R.string.mode_vertical_continuous)
            }
            snackbar.showSnackbar(
                context.getString(R.string.comic_reading_mode_toast, label)
            )
        }
    }
    // System bars follow the chrome: hiding the app's bars also
    // hides the status bar and the navigation buttons, and showing
    // them brings the system bars back. Same recipe as the text
    // reader (ReaderScreen): the transient behavior is the
    // load-bearing half — without it the platform default shows
    // the bars again on the first touch and leaves them up, so the
    // hide would only last until the next tap. The focus listener
    // re-applies the hide when the window regains focus
    // (notification shade, recents). MainActivity already calls
    // enableEdgeToEdge, so hiding resizes nothing. A separate
    // DisposableEffect(Unit) restores the bars when the viewer
    // closes (never on a chrome toggle).
    val activity = context.findActivity()
    DisposableEffect(chromeVisible) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val decorView = window?.decorView
        val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (hasFocus && !chromeVisible) {
                controller?.hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        decorView?.viewTreeObserver?.addOnWindowFocusChangeListener(focusListener)
        if (!chromeVisible) {
            controller?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            // Toggle path only: do NOT show() here. This dispose
            // also runs on every chrome toggle, and showing the
            // bars there raced the next effect's hide (flicker +
            // an inset animation on every toggle). The restore
            // lives in the DisposableEffect(Unit) below, which
            // runs only when the viewer actually leaves.
            decorView?.viewTreeObserver?.removeOnWindowFocusChangeListener(focusListener)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            val window = activity?.window
            val controller = window?.let {
                WindowCompat.getInsetsController(it, it.decorView)
            }
            controller?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    // Koma keepScreenOn: hold FLAG_KEEP_SCREEN_ON while the
    // viewer is open and the setting is on; cleared on exit
    // or when toggled off.
    DisposableEffect(keepScreenOn, activity) {
        val window = activity?.window
        if (keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
    // Koma orientationLock: pin the activity orientation while
    // the viewer is open; restore the previous request on exit
    // or when the setting changes back to auto.
    DisposableEffect(orientationLock, activity) {
        val act = activity
        val previous = act?.requestedOrientation
        if (act != null) {
            act.requestedOrientation = when (orientationLock) {
                "portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                "landscape" -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
        onDispose {
            if (act != null && previous != null) {
                act.requestedOrientation = previous
            }
        }
    }
    // Koma immersiveMode: start with chrome (and system bars,
    // via the effect above) hidden. Applied when the pref
    // loads true and when toggled on in the sheet; toggling
    // off leaves the chrome as-is for the user to tap back.
    LaunchedEffect(immersiveMode) {
        if (immersiveMode) chromeVisible = false
    }
    val chromeOverlayOpen = showViewSettings || showOverview ||
        showBookmarks || showDrawer || showThumbs || showCropEditor ||
        confirmClearHistory || pdfTextUi.selection != null ||
        pdfTextUi.sheetPage != null
    LaunchedEffect(pdfTextUi.selection) {
        if (pdfTextUi.selection != null) {
            pendingTapMs = null
            tapSuppressUntilMs = System.currentTimeMillis() + 600
            if (pdfTextUi.hapticForStartMs != pdfTextUi.selectionStartedAtMs) {
                pdfTextUi.hapticForStartMs = pdfTextUi.selectionStartedAtMs
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
        }
    }
    LaunchedEffect(chromeVisible, chromeTick, chromeOverlayOpen) {
        if (chromeVisible && !chromeOverlayOpen) {
            delay(CHROME_AUTO_HIDE_MS)
            chromeVisible = false
        }
    }
    // Tap on a page itself toggles the chrome, ComicScreen-style:
    // tap once -> bars hide, tap again -> bars show. The 300ms
    // pending window above is what keeps a double-tap (zoom)
    // from toggling: a confirmed double-tap suppresses the
    // pending toggle — a second tap on its own never cancels
    // anything, it is simply ignored while a toggle is
    // pending (see the note above). The stale-suppress clear
    // below is defensive only: a suppress always arrives
    // with a pending toggle (same tap pair), so a fresh
    // pending toggle never carries a live suppress with it.
    // Standard tap handling (2026-11-02): this handler is
    // called by the page's own tap surfaces only — the
    // Zoomable container's single-tap report for zoomable
    // pages, and a plain clickable on the page item for all
    // other pages. No ancestor pointerInput listener, no
    // Scaffold content node, no diagnostic overlay: those
    // were the temporary layers that never fired on the
    // phone and, in the Scaffold's case, covered the page
    // area. A second report while a toggle is pending is
    // ignored, so a tap that reaches both surfaces is
    // still a single toggle.
    fun handlePageTap(fracX: Float = 0.5f, fracY: Float = 0.5f) {
        // Tap outside an active PDF selection clears it and
        // does nothing else (no chrome toggle, no page turn).
        if (pdfTextUi.selection != null) {
            clearPdfSelection()
            return
        }
        if (System.currentTimeMillis() < tapSuppressUntilMs) return
        val action = comicTapAction(
            tapZoneLayout, fracX, fracY, isPaged, effectiveRtl,
            invertTapZones
        )
        if (!doubleTapZoom) {
            // No double-tap to wait for: the zone action
            // runs at once instead of after 300ms.
            executeTapAction(action)
            return
        }
        if (pendingTapMs == null) {
            pendingTapAction = action
            pendingTapMs = System.currentTimeMillis()
            tapSuppress = false
        }
    }
    // Long-tap action (Mihon): bookmark / overview /
    // settings, or nothing (the default). The release that
    // ends the long press must not run a tap-zone action.
    fun handleLongTap() {
        // A PDF selection starting on text wins over the
        // long-tap action; on empty area the selection layer
        // answers false first and this still fires.
        if (pdfTextUi.selection != null ||
            System.currentTimeMillis() - pdfTextUi.selectionStartedAtMs < 800
        ) return
        if (longTapAction == "none") return
        tapSuppressUntilMs = System.currentTimeMillis() + 600
        pendingTapMs = null
        when (longTapAction) {
            "bookmark" -> scope.launch {
                extras.toggleBookmark(book.id, currentPage)
            }
            "overview" -> showOverview = true
            "settings" -> showViewSettings = true
        }
    }
    // Navigate pan spent this tap panning (see
    // ZoomablePageContainer): drop the pending zone action
    // and the item's duplicate report of the same tap.
    fun handleNavigatePan() {
        tapSuppress = true
        tapSuppressUntilMs = System.currentTimeMillis() + 400
    }
    // Volume-key focus: the tap surface holds focus while the
    // switch is on, so the volume keys reach it. Focus is
    // re-requested when the sheet closes (the sheet steals it
    // while open); in touch mode a tap does not move focus, so
    // the top-bar buttons never steal it.
    // Capture action: saves the CURRENT page to the gallery
    // (Pictures/Novelfa, via the existing ImageSaver — no
    // permission, no picker). What is saved is the page as
    // decoded (native pixels + EXIF rotation), NOT the
    // displayed pipeline output: crop/filters/sharpen live in
    // the item and re-running them here would duplicate the
    // pipeline and drift from it. The original page is the
    // honest thing to save.
    fun capturePage() {
        val src = source ?: return
        val page = currentPage
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    // Exact native pixels for a comic page
                    // (target 0): capture is the original page,
                    // never the slot-sampled display decode. A
                    // PDF has no native size and renders at
                    // screen width as before.
                    val bitmap = src.renderPage(
                        page, if (isPdf) screenWidthPx else 0
                    )
                    try {
                        val name = "${book.title} p${page + 1}.png"
                            .replace('/', '-')
                            .replace('\\', '-')
                        // Streamed straight to the gallery: no
                        // PNG byte-array copies beside the bitmap.
                        ImageSaver.saveBitmapToGallery(
                            context, name, bitmap
                        ).getOrThrow()
                    } finally {
                        bitmap.recycle()
                    }
                }
            }
            result.onSuccess { name ->
                snackbar.showSnackbar(
                    context.getString(R.string.comic_page_saved, name)
                )
            }.onFailure {
                snackbar.showSnackbar(context.getString(R.string.comic_save_failed))
            }
        }
    }

    val volumeFocus = remember { FocusRequester() }
    LaunchedEffect(volumeKeysOn, showViewSettings) {
        if (volumeKeysOn && !showViewSettings) {
            volumeFocus.requestFocus()
        }
    }
    val viewSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // Scrub preview, not a live move (ComicScreen's page move
    // preview, number-only: a thumbnail would decode a page per
    // scrub step). While the thumb is dragged the indicator shows
    // the page it WOULD land on and nothing else moves — no page
    // flips, no progress saves, no XP entries for skipped pages.
    // Releasing the thumb jumps there through the same jump the
    // buttons use.
    var sliderPreview by remember { mutableStateOf<Int?>(null) }
    // Subtle haptic tick on settled page change (not on open,
    // not while scrubbing the slider — that has its own tick).
    var lastHapticPage by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(progressPage) {
        val last = lastHapticPage
        lastHapticPage = progressPage
        if (last != null && last != progressPage && sliderPreview == null) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    // Page background (letterbox around narrower pages): the old
    // dark grey, black, or white — persisted like the reading
    // mode, so the choice survives reopening the book.
    val savedBgKey by prefs.comicBackground.collectAsState(initial = "dark")
    val pageBg = when (savedBgKey) {
        "black" -> Color.Black
        "white" -> Color.White
        else -> Color(0xFF1E1E1E)
    }
    val cutMarginRaw by prefs.comicCutMargin.collectAsState(initial = false)
    val cutMargin = cutMarginRaw && !isPdf
    val cropPadH by prefs.comicCropPadH.collectAsState(initial = 0)
    val cropPadV by prefs.comicCropPadV.collectAsState(initial = 0)
    val paddingEnabled by prefs.comicPaddingEnabled.collectAsState(initial = false)
    // Cut margin and page padding are opposites (see
    // PrefsStore.setComicCutMargin): if an older build left both
    // on, the crop wins once and padding is switched off, so the
    // two toggles can never show on together.
    LaunchedEffect(cutMargin, paddingEnabled) {
        if (cutMargin && paddingEnabled) {
            prefs.setComicPaddingEnabled(false)
        }
    }
    // Percent 0..40 (ComicScreen's SeekBar max 400 -> ratio
    // 0..0.4); the effective ratio is 0 when the switch is off.
    val pageMarginPct by prefs.comicPageMargin.collectAsState(initial = 0)
    // Koma pageGap / maxContentWidth (strip only).
    val pageGapDp by prefs.comicPageGap.collectAsState(initial = 0)
    val maxContentWidthDpRaw by prefs.comicMaxContentWidth.collectAsState(initial = 0)
    val maxContentWidthDp = if (isPdf) 0 else maxContentWidthDpRaw
    val paddingRatio = if (paddingEnabled && !isPdf) pageMarginPct / 100f else 0f
    // The strip's fit fraction (the padding shrink): the
    // detector's cross-axis anchor math needs the item's real
    // width, which the list layout does not report.
    val stripFitFraction = run {
        val shrink = paddingShrink(paddingRatio)
        if (maxContentWidthDp > 0 && screenWidthPx > 0) {
            val screenDp = with(density) { screenWidthPx.toDp().value }
            minOf(shrink, (maxContentWidthDp / screenDp).coerceIn(0f, 1f))
        } else {
            shrink
        }
    }
    // Page fit, direction and sharpen (ComicScreen's fitscreen /
    // page-direction / filter-sharp settings, same defaults):
    // fit-width, right-to-left, sharpen off.
    val fitModeRaw by prefs.comicFitMode.collectAsState(initial = "width")
    val fitMode = if (isPdf) "width" else fitModeRaw
    // Per-series profile save: the first settled settings tuple
    // after open is the baseline (global settings, or the just
    // applied profile) and is NOT saved — a profile is created
    // only when the user actually changes a profiled setting.
    // Debounced so flow emissions from applying a profile or a
    // settings settle into one write.
    val profileTuple = com.novelfa.reader.data.ComicSeriesProfile(
        mode = modeNow.key,
        directionRtl = directionRtl,
        fitMode = fitMode,
        pageGap = pageGapDp,
        maxContentWidth = maxContentWidthDp,
        defaultZoom = defaultZoomPct,
        filterGray = filterGray,
        filterContrast = filterContrast,
        filterInvert = filterInvert,
        dualPage = dualPage
    )
    var profileBaseline by remember(book.id) {
        mutableStateOf<com.novelfa.reader.data.ComicSeriesProfile?>(null)
    }
    LaunchedEffect(
        seriesProfileReady, perSeriesProfiles, profileTuple, seriesKey
    ) {
        if (!seriesProfileReady || isPdf) return@LaunchedEffect
        if (!perSeriesProfiles) {
            profileBaseline = null
            return@LaunchedEffect
        }
        delay(500)
        val baseline = profileBaseline
        if (baseline == null) {
            profileBaseline = profileTuple
        } else if (profileTuple != baseline) {
            profileBaseline = profileTuple
            prefs.saveComicSeriesProfile(seriesKey, profileTuple)
        }
    }
    val currentChapterIndex = chapters.indexOfLast { it.firstPageIndex <= currentPage }
    val currentChapter = chapters.getOrNull(currentChapterIndex)

    // Koma reader capabilities: strip auto-scroll, end-of-
    // section card, pull-to-next-section. Chapters here are
    // folder segments inside one archive (CbzChapter), so
    // next/prev jump to the neighbouring segment's first page
    // through the same jumpTo the chapter list uses.
    val prevChapter = chapters.getOrNull(currentChapterIndex - 1)
    val nextChapter = chapters.getOrNull(currentChapterIndex + 1)
    val autoScrollSpeed by prefs.comicAutoScrollSpeed
        .collectAsState(initial = 140)
    // Session-only playing state (Koma keeps it in the HUD,
    // not in settings); only the speed persists.
    var autoScrollPlaying by remember(book.id) { mutableStateOf(false) }
    var pullNextPx by remember(book.id) { mutableFloatStateOf(0f) }
    val pullNextThresholdPx = with(density) { 120.dp.toPx() }
    fun stripAtEnd(): Boolean {
        val info = listState.layoutInfo
        val last = info.visibleItemsInfo.lastOrNull() ?: return false
        return last.index >= info.totalItemsCount - 1 &&
            last.offset + last.size <= info.viewportEndOffset + 1
    }
    // Switching to paged stops auto-scroll for good (strip-only
    // feature; the sheet toggle and chrome button hide there).
    LaunchedEffect(isPaged) {
        if (isPaged) autoScrollPlaying = false
    }
    // Frame-based smooth auto-scroll: speed is px/s, the
    // fractional remainder carries between frames so slow
    // speeds still move evenly instead of in integer steps.
    // Paused while the settings sheet is open (the toggle
    // lives there; closing the sheet resumes), stopped at
    // the strip end, and paused by any touch on the strip
    // (stripTouchObserver below).
    LaunchedEffect(
        autoScrollPlaying, isPaged, autoScrollSpeed,
        showViewSettings, pageCount
    ) {
        if (!autoScrollPlaying || isPaged || showViewSettings ||
            pageCount <= 0
        ) return@LaunchedEffect
        var lastFrameMs = -1L
        var carryPx = 0f
        while (isActive && autoScrollPlaying) {
            withFrameMillis { frameMs ->
                if (lastFrameMs >= 0L) {
                    val dtSec = (frameMs - lastFrameMs)
                        .coerceIn(0L, 100L) / 1000f
                    carryPx += autoScrollSpeed * dtSec
                    val delta = carryPx.toInt().toFloat()
                    if (delta >= 1f) {
                        carryPx -= delta
                        val consumed = listState.dispatchRawDelta(delta)
                        if (consumed < delta && stripAtEnd()) {
                            autoScrollPlaying = false
                        }
                    }
                }
                lastFrameMs = frameMs
            }
        }
    }
    // Touch observer for the strip, Initial pass, never
    // consumes: a real drag (movement past touch slop)
    // pauses auto-scroll, and an upward pull while already
    // at the strip end accumulates toward pull-to-next-
    // section (release past the threshold jumps). Pinch
    // (two pointers) only pauses. A simple tap must NOT
    // pause: tapping toggles the chrome/fullscreen, and
    // auto-scroll dying on every tap made the two features
    // unusable together (reported 2026-12-15) — the old
    // code stopped on finger-down before knowing whether
    // the touch was a tap or a drag.
    fun Modifier.stripTouchObserver(): Modifier =
        pointerInput(listState, nextChapter?.firstPageIndex) {
            val slop = viewConfiguration.touchSlop
            awaitPointerEventScope {
                var lastY: Float? = null
                var downX = 0f
                var downY = 0f
                var pull = 0f
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val pressed = event.changes.filter { it.pressed }
                    when {
                        pressed.size == 1 -> {
                            val pos = pressed[0].position
                            val y = pos.y
                            val prevY = lastY
                            if (prevY == null) {
                                downX = pos.x
                                downY = pos.y
                            } else {
                                val dx = pos.x - downX
                                val dy = pos.y - downY
                                if (dx * dx + dy * dy > slop * slop) {
                                    autoScrollPlaying = false
                                }
                                if (nextChapter != null) {
                                    val dyUp = prevY - y
                                    pull = if (stripAtEnd()) {
                                        (pull + dyUp).coerceAtLeast(0f)
                                    } else {
                                        0f
                                    }
                                    pullNextPx = pull
                                }
                            }
                            lastY = y
                        }
                        pressed.isEmpty() -> {
                            if (pull >= pullNextThresholdPx &&
                                nextChapter != null
                            ) {
                                jumpTo(
                                    nextChapter.firstPageIndex,
                                    animate = true
                                )
                            }
                            pull = 0f
                            pullNextPx = 0f
                            lastY = null
                        }
                        else -> {
                            autoScrollPlaying = false
                            pull = 0f
                            pullNextPx = 0f
                            lastY = null
                        }
                    }
                }
            }
        }
    // End-of-section card: last strip item, and a compact
    // overlay on the last paged page. Prev/next buttons only
    // when the book actually has chapter segments.
    @Composable
    fun EndOfSectionCard() {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.comic_end_of_section),
                    style = MaterialTheme.typography.titleMedium
                )
                if (currentChapter != null) {
                    Text(
                        text = currentChapter.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (chapters.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (prevChapter != null) {
                            TextButton(onClick = {
                                jumpTo(prevChapter.firstPageIndex, animate = true)
                            }) {
                                Text(stringResource(R.string.previous_chapter))
                            }
                        }
                        if (nextChapter != null) {
                            TextButton(onClick = {
                                jumpTo(nextChapter.firstPageIndex, animate = true)
                            }) {
                                Text(stringResource(R.string.next_chapter))
                            }
                        }
                    }
                }
            }
        }
    }


    // PDF direct-selection layer for one page item, drawn
    // inside the item's zoom transform (see NativePageItem
    // pageOverlay): highlight + handles + gesture layer, all
    // in page fractions. Only the current page arms the
    // long-press; prefetched neighbours stay inert. PDF is
    // single-page fit-width with no crop/dual by construction
    // (see the isPdf gates above), which is exactly the plain
    // path this layer requires.
    @Composable
    fun PdfSelectionLayer(page: Int) {
        if (!isPdf) return
        val sel = pdfTextUi.selection
        val active = sel != null && sel.page == page
        Box(Modifier.fillMaxSize()) {
            if (active) {
                PdfSelectionHighlight(
                    rects = pdfTextUi.selectionRects,
                    modifier = Modifier.fillMaxSize()
                )
            }
            val rects = pdfTextUi.selectionRects
            PdfSelectionGestureLayer(
                enabled = page == currentPage && pdfSearchAvailable,
                selectionActive = active,
                startHandle = if (active && rects.isNotEmpty()) {
                    Offset(rects.first().left, rects.first().top)
                } else null,
                endHandle = if (active && rects.isNotEmpty()) {
                    Offset(rects.last().right, rects.last().bottom)
                } else null,
                onLongPress = { fx, fy -> startPdfSelection(page, fx, fy) },
                onDragExtend = { fx, fy -> extendPdfSelection(page, fx, fy) },
                onEdgeDrag = { edge, fx, fy ->
                    dragPdfSelectionEdge(page, edge, fx, fy)
                },
                onTapClear = { clearPdfSelection() },
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    // Chrome is an overlay, not an inset (see the comment
    // on the page Box below): a tap source shared by the
    // two bar containers, so a tap on a bar's empty area
    // is swallowed there instead of falling through to
    // the page underneath and toggling the chrome.
    val chromeTapSource = remember { MutableInteractionSource() }
    Box(modifier = Modifier.fillMaxSize()) {
        // The page area, ALWAYS full-screen. Standard
        // overlay chrome (2026-11-02): the bars below are
        // plain overlay Boxes in this same outer Box, top
        // and bottom only, so hiding them never resizes or
        // moves this Box: the page stays exactly where it
        // was, and hiding only uncovers the strip of page
        // that was under the bars. There is NO Scaffold and
        // NO layout node above this Box in the middle area,
        // so page touches reach the pager/list/Zoomable
        // below directly. Tap-to-hide lives on the page
        // content itself (Zoomable single tap, item
        // clickable), never on an ancestor listener here.
        Box(
            modifier = Modifier.fillMaxSize()
                .focusRequester(volumeFocus)
                .focusable()
                .onPreviewKeyEvent { event ->
                    // Volume-key turning (opt-in switch in the
                    // sheet, default off): volume down = next
                    // page, volume up = previous. Consuming the
                    // key stops the system volume UI — that is
                    // the point of the switch, not a side effect.
                    if (!volumeKeysOn || event.type != KeyEventType.KeyDown) {
                        false
                    } else when (event.key) {
                        Key.VolumeDown -> {
                            stepTo(currentPage + 1)
                            true
                        }
                        Key.VolumeUp -> {
                            stepTo(currentPage - 1)
                            true
                        }
                        else -> false
                    }
                }
        ) {
            when {
                openError -> {
                    Box(
                        modifier = Modifier.fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures(onTap = { offset ->
                                    handlePageTap(
                                        if (screenWidthPx > 0) {
                                            offset.x / screenWidthPx
                                        } else {
                                            0.5f
                                        },
                                        if (screenHeightPx > 0) {
                                            offset.y / screenHeightPx
                                        } else {
                                            0.5f
                                        }
                                    )
                                })
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(errorRes))
                            Spacer(Modifier.height(12.dp))
                            TextButton(onClick = onClose) {
                                Text(stringResource(R.string.close))
                            }
                        }
                    }
                }
                source == null -> {
                    Box(
                        modifier = Modifier.fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures(onTap = { offset ->
                                    handlePageTap(
                                        if (screenWidthPx > 0) {
                                            offset.x / screenWidthPx
                                        } else {
                                            0.5f
                                        },
                                        if (screenHeightPx > 0) {
                                            offset.y / screenHeightPx
                                        } else {
                                            0.5f
                                        }
                                    )
                                })
                            },
                        contentAlignment = Alignment.Center
                    ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text(stringResource(loadingRes))
                    }
                }
            }
            isPaged -> {
                val activeSource = source!!
                val pairs = dualPairs
                val useDual = dualPage && pairs != null
                HorizontalPager(
                    state = pagerState,
                    key = { pagerIdx ->
                        when {
                            useDual -> "dual-$pagerIdx"
                            useSplit -> "split-$pagerIdx"
                            else -> "page-$pagerIdx"
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                        .background(pageBg),
                    // Page direction (ComicScreen's
                    // set_img_page_direction_pager): the pager
                    // already reads right-to-left in this RTL
                    // layout, so left-to-right is the reversed
                    // layout, not a different component.
                    reverseLayout = !directionRtl,
                    // Prefetch two pages each way, not one:
                    // a paged turn used to compose its target
                    // only as the swipe started, so the target's
                    // whole decode (zip stream + pixels, or a
                    // PDFium render, serialized inside the
                    // native library) ran while the user was
                    // already dragging — the lag users report.
                    // With two, both neighbours of the current
                    // page are decoded while the user is still
                    // reading it, so an ordinary one-page turn
                    // lands on a finished bitmap. The cost is
                    // up to two more live bitmaps beside the
                    // current page; the return-visit park stays
                    // at 4, so the bitmap budget grows by that
                    // much and no more. A fast multi-page fling
                    // still decodes pages it passes — no pager
                    // setting can decode pages that were never
                    // composed — but the first turn, the common
                    // case, no longer waits on a decode.
                    beyondViewportPageCount = 2,
                    // Easier page turns (2026-12-15, user video):
                    // the default snap positional threshold is
                    // 0.5, so a slow drag had to pass HALF the
                    // screen or it snapped back — sliding felt
                    // like fighting the page. 0.25 turns the page
                    // once a quarter is dragged, like Mihon/Koma.
                    flingBehavior = PagerDefaults.flingBehavior(
                        state = pagerState,
                        snapPositionalThreshold = 0.25f
                    )
                ) { pagerIdx ->
                    // One item, one set of parameters: the only
                    // thing that varies between single and dual
                    // is which page(s) the item shows.
                    @Composable
                    fun singleItem(page: Int, halfSide: Int = 0) {
                        Box(Modifier.fillMaxSize()) {
                            NativePageItem(
                                source = activeSource,
                                page = page,
                                renderWidthPx = renderWidthPx,
                                paged = true,
                                zoomFactor = zoomFactors[zoomIndex],
                                cropMargin = cutMargin,
                                cropPadH = cropPadH,
                                cropPadV = cropPadV,
                                paddingRatio = paddingRatio,
                                pageBg = pageBg,
                                screenWidthPx = screenWidthPx,
                                screenHeightPx = screenHeightPx,
                                fitMode = fitMode,
                                sharpen = sharpen,
                                sharpenLevel = sharpenLevel,
                                upscaleMode = upscaleMode,
                                filterGray = filterGray,
                                filterContrast = filterContrast,
                                filterInvert = filterInvert,
                                manualCropRect = if (isPdf) null else manualCropRects[page],
                                halfSide = halfSide,
                                onTap = { fx, fy -> handlePageTap(fx, fy) },
                                onDoubleTap = { tapSuppress = true },
                                onLongTap = { handleLongTap() },
                                doubleTapZoomEnabled = doubleTapZoom,
                                doubleTapZoomAnimMs = doubleTapZoomSpeed,
                                zoomStartPosition = zoomStartPosition,
                                navigatePan = navigatePan,
                                effectiveRtl = effectiveRtl,
                                tapActionFor = { fx, fy ->
                                    comicTapAction(
                                        tapZoneLayout, fx, fy, isPaged,
                                        effectiveRtl, invertTapZones
                                    )
                                },
                                onNavigatePan = { handleNavigatePan() },
                                onZoomScale = { scale ->
                                    // Current page, plus its dual
                                    // partner half when spread.
                                    if (page == currentPage ||
                                        (dualPage && page == currentPage + 1)
                                    ) pagedZoomScale = scale
                                },
                                sessionKey = book.id,
                                slotKey = pagerIdx,
                                activeSlotKey = pagerState.currentPage,
                                zoomPageId = "pager-$pagerIdx-page-$page-half-$halfSide",
                                bitmapCache = pageBitmapCache,
                                pageOverlay = if (isPdf && halfSide == 0) {
                                    { p -> PdfSelectionLayer(p) }
                                } else null,
                                gesturesLocked =
                                    pdfTextUi.selection?.page == page
                            )
                            // PDF search highlight (task 4b): the
                            // overlay reproduces this item's own
                            // fit-width layout — full width x the
                            // padding shrink, the page's aspect,
                            // centered in a viewport-tall box (see
                            // the overlay note for the paths where
                            // it is skipped). It sits inside the
                            // turn box, so it tilts with the page
                            // on a turn; it takes no pointer input,
                            // so taps still reach the page.
                            val geom = pdfHitGeom
                            if (geom != null && pdfUi.result.current?.page == page &&
                                halfSide == 0 &&
                                fitMode != "height" && fitMode != "original" &&
                                fitMode != "stretch" &&
                                !cutMargin &&
                                manualCropRects[page] == null
                            ) {
                                val ratio = geom.pageWidth / geom.pageHeight
                                BoxWithConstraints(Modifier.fillMaxSize()) {
                                    val viewportHeight = maxHeight
                                    Box(
                                        modifier = Modifier.fillMaxWidth()
                                            .heightIn(min = viewportHeight),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        PdfSearchHighlightOverlay(
                                            geom = geom,
                                            modifier = Modifier
                                                .fillMaxWidth(paddingShrink(paddingRatio))
                                                .aspectRatio(ratio)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    // Page-turn transition: a plain pager slide reads
                    // flat, so each page tilts in 3D, shrinks slightly
                    // and fades as it leaves — the turn reads as a page
                    // turning, not a strip sliding. The offset is
                    // signed, so the tilt follows the swipe direction
                    // in both RTL and LTR layouts (reverseLayout
                    // already mirrors it); in dual mode the whole
                    // pair tilts as one spread.
                    // The offset is read INSIDE the graphicsLayer
                    // block (draw phase), never in composition:
                    // reading currentPageOffsetFraction here used
                    // to recompose every composed pager item (five,
                    // with the prefetch) on every scroll frame —
                    // the slide lag on the phone (2026-12-14). The
                    // turn itself is deliberately plain now: no 3D
                    // tilt (it re-rasters the whole page layer each
                    // frame on a weak GPU), just a slight shrink
                    // and fade as the page leaves.
                    val turnModifier = if (!pageTransitions) {
                        // Transitions off: a plain pager slide.
                        Modifier
                    } else Modifier.graphicsLayer {
                        val pageOffset = (pagerState.currentPage - pagerIdx) +
                            pagerState.currentPageOffsetFraction
                        val abs = kotlin.math.abs(pageOffset).coerceAtMost(1f)
                        val scale = 1f - 0.04f * abs
                        scaleX = scale
                        scaleY = scale
                        alpha = 1f - 0.25f * abs
                    }
                    if (!useDual && useSplit) {
                        val item = splitItems?.getOrNull(pagerIdx)
                        if (item != null) {
                            Box(turnModifier.fillMaxSize()) {
                                singleItem(item.page, item.halfSide)
                            }
                        }
                    } else if (!useDual) {
                        Box(turnModifier.fillMaxSize()) {
                            singleItem(pagerIdx)
                        }
                    } else {
                        val pair = pairs?.getOrNull(pagerIdx)
                        when (pair) {
                            null -> Unit
                            is DualPair.Single -> Box(turnModifier.fillMaxSize()) {
                                singleItem(pair.firstPage)
                            }
                            is DualPair.Pair -> {
                                // The pair is laid out in the
                                // BOOK direction, not the UI
                                // locale's: the provider makes the
                                // first child sit on the reading
                                // side (right for RTL books, left
                                // for LTR) even when the UI locale
                                // disagrees — the old bare Row
                                // followed the UI locale and put
                                // LTR-book pairs backwards in an
                                // RTL UI. The provider also
                                // carries the 180 mirror (see
                                // pairDirection above).
                                CompositionLocalProvider(
                                    LocalLayoutDirection provides pairDirection
                                ) {
                                    Row(turnModifier.fillMaxSize()) {
                                        // Invert dual order (Mihon):
                                        // the spread's pages swap
                                        // slots; progress and pairing
                                        // are unchanged.
                                        val firstSlot =
                                            if (dualInvertOrder) pair.secondPage
                                            else pair.firstPage
                                        val secondSlot =
                                            if (dualInvertOrder) pair.firstPage
                                            else pair.secondPage
                                        Box(Modifier.weight(1f).fillMaxHeight()) {
                                            singleItem(firstSlot)
                                        }
                                        Box(Modifier.weight(1f).fillMaxHeight()) {
                                            singleItem(secondSlot)
                                        }
                                    }
                                }
                            }
                            is DualPair.Split -> {
                                // One landscape page across the
                                // pair: the half read FIRST goes
                                // in the first slot — in RTL that
                                // is the RIGHT half (reading
                                // starts on the right), in LTR
                                // the LEFT half. Row lays the
                                // first child per direction, so
                                // (first-read half, second half)
                                // lands correctly in both.
                                // First-read half mirrors with
                                // the layout (see pairDirection):
                                // RTL reads the right half first,
                                // LTR the left half, 180 swaps it.
                                val (firstSide, secondSide) = when {
                                    dualInvertOrder && effectiveRtl -> 1 to 2
                                    dualInvertOrder -> 2 to 1
                                    effectiveRtl -> 2 to 1
                                    else -> 1 to 2
                                }
                                CompositionLocalProvider(
                                    LocalLayoutDirection provides pairDirection
                                ) {
                                    Row(turnModifier.fillMaxSize()) {
                                        Box(Modifier.weight(1f).fillMaxHeight()) {
                                            singleItem(pair.firstPage, firstSide)
                                        }
                                        Box(Modifier.weight(1f).fillMaxHeight()) {
                                            singleItem(pair.firstPage, secondSide)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                val activeSource = source!!
                // One host per strip (not per page): every
                // strip item reads the same one.
                val stripHost = StripZoomHost(
                    listState, horizontal = false,
                    screenWidthPx.toFloat(), screenHeightPx.toFloat(),
                    stripFitFraction
                )
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize()
                        .background(pageBg)
                        .stripPinchDetector(
                            stripZoomState, listState, horizontal = false,
                            screenWidthPx.toFloat(), screenHeightPx.toFloat(),
                            stripFitFraction
                        )
                        .stripTouchObserver(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    // Koma pageGap: 0 (default) = pages touch,
                    // as before; up to 64dp between pages.
                    verticalArrangement = Arrangement.spacedBy(pageGapDp.dp)
                ) {
                    items(pageCount, key = { it }) { page ->
                        Box {
                            NativePageItem(
                                source = activeSource,
                                page = page,
                                renderWidthPx = renderWidthPx,
                                paged = false,
                                zoomFactor = zoomFactors[zoomIndex],
                                cropMargin = cutMargin,
                                cropPadH = cropPadH,
                                cropPadV = cropPadV,
                                paddingRatio = paddingRatio,
                                maxStripWidthDp = maxContentWidthDp,
                                pageBg = pageBg,
                                screenWidthPx = screenWidthPx,
                                screenHeightPx = screenHeightPx,
                                fitMode = fitMode,
                                sharpen = sharpen,
                                sharpenLevel = sharpenLevel,
                                upscaleMode = upscaleMode,
                                filterGray = filterGray,
                                filterContrast = filterContrast,
                                filterInvert = filterInvert,
                                manualCropRect = if (isPdf) null else manualCropRects[page],
                                onTap = { fx, fy -> handlePageTap(fx, fy) },
                                onDoubleTap = { tapSuppress = true },
                                onLongTap = { handleLongTap() },
                                doubleTapZoomEnabled = doubleTapZoom,
                                doubleTapZoomAnimMs = doubleTapZoomSpeed,
                                zoomStartPosition = zoomStartPosition,
                                navigatePan = navigatePan,
                                effectiveRtl = effectiveRtl,
                                tapActionFor = { fx, fy ->
                                    comicTapAction(
                                        tapZoneLayout, fx, fy, isPaged,
                                        effectiveRtl, invertTapZones
                                    )
                                },
                                onNavigatePan = { handleNavigatePan() },
                                sessionKey = book.id,
                                zoomPageId = "strip-$page",
                                externalZoomState = stripZoomState,
                                stripHost = stripHost,
                                bitmapCache = pageBitmapCache,
                                pageOverlay = if (isPdf) {
                                    { p -> PdfSelectionLayer(p) }
                                } else null,
                                gesturesLocked =
                                    pdfTextUi.selection?.page == page
                            )
                            // PDF search highlight (task 4b): the
                            // strip item IS the page (required
                            // width x the page's aspect), so the
                            // overlay takes the same size and rides
                            // the list scroll with it. Same plain
                            // path gate as the paged overlay (see
                            // the overlay note); the strip's pinch
                            // scale is in the width, but a
                            // cross-axis pan is not tracked, like
                            // the paged pinch.
                            val geom = pdfHitGeom
                            if (geom != null && pdfUi.result.current?.page == page &&
                                !cutMargin &&
                                manualCropRects[page] == null
                            ) {
                                val ratio = geom.pageWidth / geom.pageHeight
                                val crossDp = with(density) {
                                    stripItemCrossPx(
                                        screenWidthPx.toFloat(),
                                        stripFitFraction,
                                        stripZoomState.value.scale
                                    ).toDp()
                                }
                                PdfSearchHighlightOverlay(
                                    geom = geom,
                                    modifier = Modifier
                                        .requiredWidth(crossDp)
                                        .aspectRatio(ratio)
                                )
                            }
                        }
                    }
                    // End-of-section card as the last strip
                    // item (index pageCount; tracking/restore
                    // already clamp page indices, so it never
                    // becomes the saved page).
                    item(key = "end-of-section") {
                        Box(
                            modifier = Modifier.fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 24.dp)
                        ) {
                            EndOfSectionCard()
                        }
                    }
                }
            }
            }
        }
        // Brightness overlay (Mihon): a plain colour wash
        // over the pages only — black below 0, white above,
        // alpha scaled from the slider. No pointer input, so
        // taps reach the page exactly as before; the chrome
        // above it stays at full brightness.
        if (brightness != 0) {
            Box(
                modifier = Modifier.fillMaxSize()
                    .background(
                        (if (brightness < 0) Color.Black else Color.White)
                            .copy(alpha = kotlin.math.abs(brightness) / 50f * 0.8f)
                    )
            )
        }
        // Standard chrome overlay (2026-11-02, no
        // Scaffold): bars are plain overlay Boxes in
        // this same outer Box, top and bottom only.
        // The middle area has NO layout node above
        // the page at all, so page touches reach the
        // pager/list/Zoomable directly. Bar taps are
        // swallowed by each bar's own clickable
        // (empty onClick, no indication), so a tap
        // on a bar never falls through to the page.
        Box(
            modifier = Modifier.fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.TopCenter
        ) {
                AnimatedVisibility(
                    visible = chromeVisible,
                    modifier = Modifier.fillMaxWidth()
                        .pointerInput(Unit) {
                            // Press only: ticking on every pointer
                            // event recomposed the viewer and
                            // relaunched the auto-hide timer per
                            // move event of a slider drag.
                            awaitPointerEventScope {
                                while (true) {
                                    val event =
                                        awaitPointerEvent(PointerEventPass.Initial)
                                    if (event.type == PointerEventType.Press) {
                                        chromeTick++
                                    }
                                }
                            }
                        }
                        .clickable(interactionSource = chromeTapSource, indication = null) {},
                    enter = slideInVertically(tween(220), initialOffsetY = { -it }) + fadeIn(tween(220)),
                    exit = slideOutVertically(tween(180), targetOffsetY = { -it }) + fadeOut(tween(180))
                ) {
                    // Koma-style single-row floating panel,
                    // Novelfa theme colors: hamburger
                    // (chapters), grouped folder/bookmarks +
                    // library/overview, title, page chip,
                    // settings sliders, overflow for the
                    // secondary actions (mode, crop, padding,
                    // PDF search, close) so nothing is lost.
                    val panelShape = RoundedCornerShape(20.dp)
                    var overflowOpen by remember { mutableStateOf(false) }
                    Row(
                        // Opaque, no shadow: a translucent panel
                        // with a 12dp shadow over the scrolling
                        // page re-blends/re-rasters every frame.
                        modifier = Modifier.fillMaxWidth()
                            .clip(panelShape)
                            .background(MaterialTheme.colorScheme.surface)
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                panelShape
                            )
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            modifier = Modifier.size(40.dp),
                            onClick = { showDrawer = true }
                        ) {
                            AppIcon(AppIconKind.List, tint = MaterialTheme.colorScheme.onSurface, size = 20.dp)
                        }
                        // Grouped buttons (Koma): folder+chevron
                        // = bookmarks list, library = overview.
                        Row(
                            modifier = Modifier.clip(RoundedCornerShape(12.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                                .clickable { showBookmarks = true }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIcon(AppIconKind.Folder, tint = MaterialTheme.colorScheme.primary, size = 18.dp)
                            AppIcon(AppIconKind.ChevronDown, tint = MaterialTheme.colorScheme.onSurfaceVariant, size = 14.dp)
                        }
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier.clip(RoundedCornerShape(12.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                                .clickable { showOverview = true }
                                .padding(horizontal = 9.dp, vertical = 8.dp)
                        ) {
                            AppIcon(AppIconKind.Reading, tint = MaterialTheme.colorScheme.onSurface, size = 18.dp)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = currentChapter?.title ?: book.title,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (showPageNumbers && pageCount > 0) {
                            Text(
                                text = "\u2066${progressPage + 1} / $pageCount\u2069".localizedDigits(faUi),
                                modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
                                    .clickable { showPageJump = true }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                        IconButton(
                            modifier = Modifier.size(40.dp),
                            onClick = { showViewSettings = true }
                        ) {
                            AppIcon(AppIconKind.Sliders, tint = MaterialTheme.colorScheme.onSurface, size = 20.dp)
                        }
                        Box {
                            IconButton(
                                modifier = Modifier.size(40.dp),
                                onClick = { overflowOpen = true }
                            ) {
                                AppIcon(AppIconKind.DotsVertical, tint = MaterialTheme.colorScheme.onSurface, size = 20.dp)
                            }
                            DropdownMenu(
                                expanded = overflowOpen,
                                onDismissRequest = { overflowOpen = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(if (isPaged) R.string.mode_horizontal else R.string.mode_vertical_continuous)) },
                                    leadingIcon = { AppIcon(if (isPaged) AppIconKind.DualPage else AppIconKind.FitPage, tint = MaterialTheme.colorScheme.onSurface, size = 18.dp) },
                                    onClick = { overflowOpen = false; toggleMode() }
                                )
                                                                if (!isPdf) {
DropdownMenuItem(
                                    text = { Text(stringResource(R.string.comic_cut_margin)) },
                                    leadingIcon = { AppIcon(AppIconKind.Crop, tint = if (cutMargin) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, size = 18.dp) },
                                    onClick = { overflowOpen = false; scope.launch { prefs.setComicCutMargin(!cutMargin) } }
                                )
                                }

                                                                if (!isPdf) {
DropdownMenuItem(
                                    text = { Text(stringResource(R.string.comic_page_margin)) },
                                    leadingIcon = { AppIcon(AppIconKind.Padding, tint = if (paddingEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, size = 18.dp) },
                                    onClick = { overflowOpen = false; scope.launch { prefs.setComicPaddingEnabled(!paddingEnabled) } }
                                )
                                }

                                if (isPdf) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.pdf_page_text)) },
                                        leadingIcon = { AppIcon(AppIconKind.Font, tint = MaterialTheme.colorScheme.onSurface, size = 18.dp) },
                                        onClick = {
                                            overflowOpen = false
                                            openPdfPageText()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.search_hint)) },
                                        leadingIcon = { AppIcon(AppIconKind.Search, tint = MaterialTheme.colorScheme.onSurface, size = 18.dp) },
                                        onClick = {
                                            overflowOpen = false
                                            if (pdfSearchAvailable) pdfUi.open = true
                                            else scope.launch { snackbar.showSnackbar(context.getString(R.string.pdf_search_unavailable)) }
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.opening_back_to_library)) },
                                    leadingIcon = { AppIcon(if (LocalLayoutDirection.current == LayoutDirection.Rtl) AppIconKind.ArrowForward else AppIconKind.ArrowBack, tint = MaterialTheme.colorScheme.onSurface, size = 18.dp) },
                                    onClick = { overflowOpen = false; closeViewer() }
                                )
                            }
                        }
                    }
                }
        }
        Box(
            modifier = Modifier.fillMaxSize()
                .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
                AnimatedVisibility(
                    visible = chromeVisible && pageCount > 0,
                    modifier = Modifier.fillMaxWidth()
                        .pointerInput(Unit) {
                            // Press only: ticking on every pointer
                            // event recomposed the viewer and
                            // relaunched the auto-hide timer per
                            // move event of a slider drag.
                            awaitPointerEventScope {
                                while (true) {
                                    val event =
                                        awaitPointerEvent(PointerEventPass.Initial)
                                    if (event.type == PointerEventType.Press) {
                                        chromeTick++
                                    }
                                }
                            }
                        }
                        .clickable(interactionSource = chromeTapSource, indication = null) {},
                    enter = slideInVertically(tween(220), initialOffsetY = { it }) + fadeIn(tween(220)),
                    exit = slideOutVertically(tween(180), targetOffsetY = { it }) + fadeOut(tween(180))
                ) {
                    // Koma-style two-row glass panel, Novelfa
                    // theme: row1 page chip + slider, row2
                    // chapter/page chevrons at the ends and
                    // rotate / thumbnails / bookmark /
                    // chapters / speed / play in the middle.
                    val panelShape = RoundedCornerShape(20.dp)
                    Column(
                        // Opaque, no shadow: a translucent panel
                        // with a 12dp shadow over the scrolling
                        // page re-blends/re-rasters every frame.
                        modifier = Modifier.fillMaxWidth()
                            .clip(panelShape)
                            .background(MaterialTheme.colorScheme.surface)
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                panelShape
                            )
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val preview = sliderPreview
                        if (preview != null) {
                            PageThumbnail(
                                source = source,
                                page = preview,
                                modifier = Modifier.width(120.dp)
                                    .heightIn(max = 160.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Fit
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (showPageNumbers) {
                                Text(
                                    text = "\u2066${(preview ?: progressPage) + 1} / $pageCount\u2069"
                                        .localizedDigits(faUi),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            MaterialTheme.colorScheme.surfaceVariant
                                                .copy(alpha = 0.85f)
                                        )
                                        .clickable { showPageJump = true }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (preview != null) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                CompositionLocalProvider(
                                    LocalLayoutDirection provides
                                        if (directionRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                                ) {
                                    Slider(
                                        value = sliderPreview?.toFloat()
                                            ?: if (isPaged) progressPage.toFloat() else stripPosition,
                                        onValueChange = { v ->
                                            val next = v.toInt().coerceIn(0, pageCount - 1)
                                            if (next != sliderPreview) {
                                                haptic.performHapticFeedback(
                                                    HapticFeedbackType.TextHandleMove
                                                )
                                            }
                                            sliderPreview = next
                                        },
                                        onValueChangeFinished = {
                                            val target = sliderPreview
                                            sliderPreview = null
                                            if (target != null) jumpTo(target, animate = true)
                                        },
                                        valueRange = 0f..(pageCount - 1).coerceAtLeast(0).toFloat(),
                                        steps = (pageCount - 2).coerceIn(0, 1000),
                                        thumb = {
                                            Box(
                                                Modifier.size(20.dp)
                                                    .background(
                                                        MaterialTheme.colorScheme.primary,
                                                        CircleShape
                                                    )
                                            )
                                        },
                                        track = { state ->
                                            val range = state.valueRange
                                            val fraction =
                                                if (range.endInclusive > range.start) {
                                                    ((state.value - range.start) /
                                                        (range.endInclusive - range.start))
                                                        .coerceIn(0f, 1f)
                                                } else {
                                                    0f
                                                }
                                            Box(
                                                Modifier.fillMaxWidth().height(6.dp)
                                                    .clip(RoundedCornerShape(50))
                                                    .background(
                                                        MaterialTheme.colorScheme.surfaceVariant
                                                    )
                                            ) {
                                                Box(
                                                    Modifier.fillMaxHeight()
                                                        .fillMaxWidth(fraction)
                                                        .align(Alignment.CenterStart)
                                                        .background(
                                                            MaterialTheme.colorScheme.primary
                                                        )
                                                )
                                            }
                                        }
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Reading-start end: prev chapter/page.
                            if (chapters.size > 1) {
                                val prevChapterDescription =
                                    stringResource(R.string.previous_chapter)
                                IconButton(
                                    modifier = Modifier.size(38.dp).semantics {
                                        contentDescription = prevChapterDescription
                                    },
                                    enabled = prevChapter != null,
                                    onClick = {
                                        prevChapter?.let {
                                            jumpTo(it.firstPageIndex, animate = true)
                                        }
                                    }
                                ) {
                                    AppIcon(
                                        if (faUi) AppIconKind.ChevronsForward else AppIconKind.ChevronsBack,
                                        tint = if (prevChapter != null) MaterialTheme.colorScheme.onSurface
                                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                                        size = 18.dp
                                    )
                                }
                            }
                            IconButton(
                                modifier = Modifier.size(38.dp),
                                enabled = canPrev,
                                onClick = { stepTo(currentPage - 1) }
                            ) {
                                AppIcon(
                                    if (faUi) AppIconKind.ChevronForward else AppIconKind.ChevronBack,
                                    tint = if (canPrev) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                                    size = 18.dp
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            IconButton(
                                modifier = Modifier.size(38.dp),
                                onClick = { showThumbs = !showThumbs }
                            ) {
                                AppIcon(
                                    AppIconKind.Images,
                                    tint = if (showThumbs) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface,
                                    size = 19.dp
                                )
                            }
                            if (pageCount > 0) {
                                val bookmarked = currentPage in bookmarks
                                val bookmarkDescription =
                                    stringResource(R.string.comic_bookmark)
                                IconButton(
                                    modifier = Modifier.size(38.dp).semantics {
                                        contentDescription = bookmarkDescription
                                    },
                                    onClick = {
                                        scope.launch {
                                            extras.toggleBookmark(book.id, currentPage)
                                        }
                                    }
                                ) {
                                    AppIcon(
                                        if (bookmarked) AppIconKind.BookmarkCheck else AppIconKind.Bookmark,
                                        tint = if (bookmarked) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurface,
                                        size = 19.dp
                                    )
                                }
                            }
                            IconButton(
                                modifier = Modifier.size(38.dp),
                                onClick = { if (showChapterList) showChapters = true else showBookmarks = true }
                            ) {
                                AppIcon(AppIconKind.Bookmarks, tint = MaterialTheme.colorScheme.onSurface, size = 19.dp)
                            }
                            // Auto-scroll speed + play/pause grouped in
                            // one stroked container: they control the
                            // same feature, so they read as one unit.
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .padding(horizontal = 2.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Auto-scroll speed: tap cycles presets.
                                Text(
                                    text = autoScrollSpeed.toString().localizedDigits(faUi),
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            val speeds = listOf(40, 60, 90, 140, 200, 300)
                                            val next = speeds.firstOrNull { it > autoScrollSpeed }
                                                ?: speeds.first()
                                            scope.launch { prefs.setComicAutoScrollSpeed(next) }
                                        }
                                        .padding(horizontal = 6.dp, vertical = 6.dp),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                                // Play/pause, highlighted while playing.
                                val autoScrollDescription = stringResource(
                                    if (autoScrollPlaying) R.string.comic_auto_scroll_pause
                                    else R.string.comic_auto_scroll_play
                                )
                                Box(
                                    modifier = Modifier.size(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (autoScrollPlaying) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                            }
                                        )
                                        .clickable(enabled = !isPaged) {
                                            autoScrollPlaying = !autoScrollPlaying
                                        }
                                        .semantics {
                                            contentDescription = autoScrollDescription
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    AppIcon(
                                        if (autoScrollPlaying) AppIconKind.Pause else AppIconKind.Play,
                                        tint = if (isPaged) {
                                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                                        } else if (autoScrollPlaying) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        size = 19.dp
                                    )
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            // Reading-end: next page/chapter.
                            IconButton(
                                modifier = Modifier.size(38.dp),
                                enabled = canNext,
                                onClick = { stepTo(currentPage + 1) }
                            ) {
                                AppIcon(
                                    if (faUi) AppIconKind.ChevronBack else AppIconKind.ChevronForward,
                                    tint = if (canNext) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                                    size = 18.dp
                                )
                            }
                            if (chapters.size > 1) {
                                val nextChapterDescription =
                                    stringResource(R.string.next_chapter)
                                IconButton(
                                    modifier = Modifier.size(38.dp).semantics {
                                        contentDescription = nextChapterDescription
                                    },
                                    enabled = nextChapter != null,
                                    onClick = {
                                        nextChapter?.let {
                                            jumpTo(it.firstPageIndex, animate = true)
                                        }
                                    }
                                ) {
                                    AppIcon(
                                        if (faUi) AppIconKind.ChevronsBack else AppIconKind.ChevronsForward,
                                        tint = if (nextChapter != null) MaterialTheme.colorScheme.onSurface
                                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                                        size = 18.dp
                                    )
                                }
                            }
                        }
                    }
                }
        }
        // End-of-section card on the last paged page (the
        // strip carries it as its last item instead). Shown
        // with the chrome so it never covers reading; a tap
        // brings both back together.
        if (isPaged && pageCount > 0 && chromeVisible &&
            progressPage >= pageCount - 1
        ) {
            Box(
                modifier = Modifier.fillMaxSize()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 96.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(modifier = Modifier.widthIn(max = 420.dp)) {
                    EndOfSectionCard()
                }
            }
        }
        // Pull-to-next-section hint: appears while an upward
        // pull at the strip end accumulates, flips to the
        // release text past the threshold.
        if (!isPaged && pullNextPx > 0f && nextChapter != null) {
            val pullFraction = (pullNextPx / pullNextThresholdPx)
                .coerceIn(0f, 1f)
            Box(
                modifier = Modifier.fillMaxSize()
                    .padding(bottom = if (chromeVisible) 96.dp else 24.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    modifier = Modifier
                        .background(
                            Color.Black.copy(alpha = 0.55f),
                            RoundedCornerShape(12.dp)
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(
                            if (pullFraction >= 1f) {
                                R.string.comic_pull_next_release
                            } else {
                                R.string.comic_pull_next_hint
                            }
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                    Box(
                        modifier = Modifier.width(160.dp).height(4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.3f))
                    ) {
                        Box(
                            modifier = Modifier.fillMaxHeight()
                                .fillMaxWidth(pullFraction)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }
            }
        }
        // PDF search bar (task 4b): extracted to PdfSearchOverlay
        // above so the inset regression test can render it alone.
        PdfSearchOverlay(
            searchOpen = pdfUi.open,
            searchQuery = pdfUi.query,
            onQueryChange = {
                pdfUi.query = it
                // The shown results belong to the old query: clear
                // them while the user edits, so the count never
                // disagrees with the field.
                if (pdfUi.result.count > 0 || pdfUi.ran) {
                    pdfUi.result = PdfSearchState(emptyList())
                    pdfUi.ran = false
                }
            },
            searchResult = pdfUi.result,
            searchRan = pdfUi.ran,
            searchAvailable = pdfSearchAvailable,
            searchBusy = pdfUi.busy,
            chromeTapSource = chromeTapSource,
            onRunSearch = { runPdfSearch() },
            onClearAndClose = { clearPdfSearch(); pdfUi.open = false },
            onStep = { stepPdfSearch(it) }
        )
        // First-open tap hint pill (once ever, auto-fades).
        AnimatedVisibility(
            visible = showTapHint,
            modifier = Modifier.align(Alignment.BottomCenter)
                .padding(bottom = 96.dp),
            enter = fadeIn(tween(300)),
            exit = fadeOut(tween(400))
        ) {
            Text(
                text = stringResource(R.string.comic_tap_hint),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(50))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
        // Koma-style live zoom percent badge, top-centre:
        // visible while pinch / double-tap zoom is moving and
        // for a beat after it settles, then fades out. The
        // scale is read through a provider lambda so pinch
        // frames recompose only the badge, never the viewer.
        ZoomPercentBadge(
            scaleProvider = {
                if (isPaged) pagedZoomScale else stripZoomState.value.scale
            },
            displayMultiplier = if (isPaged) zoomFactors[zoomIndex] else 1f,
            faUi = faUi,
            modifier = Modifier.align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                .padding(top = 76.dp)
        )
        // Koma showStatusOverlay: while immersive (chrome
        // hidden), a small time + battery readout in the top
        // corner replaces the hidden system status bar.
        if (!chromeVisible && showStatusOverlay) {
            var statusText by remember { mutableStateOf("") }
            LaunchedEffect(Unit) {
                while (true) {
                    val now = java.util.Calendar.getInstance()
                    val time = String.format(
                        java.util.Locale.US, "%02d:%02d",
                        now.get(java.util.Calendar.HOUR_OF_DAY),
                        now.get(java.util.Calendar.MINUTE)
                    )
                    val battery = context.registerReceiver(
                        null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)
                    )?.let { intent ->
                        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                        if (level >= 0 && scale > 0) level * 100 / scale else null
                    }
                    statusText = if (battery != null) {
                        "$time · ${battery.toString().localizedDigits(faUi)}" +
                            if (faUi) "٪" else "%"
                    } else {
                        time
                    }
                    delay(30_000)
                }
            }
            Box(
                modifier = Modifier.fillMaxSize()
                    .padding(top = 12.dp, end = 16.dp),
                contentAlignment = Alignment.TopEnd
            ) {
                Text(
                    text = statusText.localizedDigits(faUi),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier
                        .background(
                            Color.Black.copy(alpha = 0.45f),
                            RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter
        ) {
            SnackbarHost(
                snackbar,
                modifier = Modifier.padding(
                    bottom = if (chromeVisible) 120.dp else 16.dp
                )
            )
        }
    }

    // Koma ThumbnailDrawer: floating glass strip above the
    // bottom HUD, horizontal thumbnails, current highlighted
    // and scrolled into view, tap jumps and closes. The full
    // overview grid stays reachable from the top bar/settings.
    // PDF text interaction surfaces: floating selection menu,
    // page-text sheet, quote card. Back clears the selection
    // before it can leave the viewer.
    BackHandler(enabled = pdfTextUi.selection != null) {
        clearPdfSelection()
    }
    if (pdfTextUi.selection != null) {
        Box(
            modifier = Modifier.fillMaxSize()
                .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
                .padding(bottom = if (chromeVisible) 150.dp else 24.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            PdfSelectionMenu(
                onCopy = {
                    copyPdfText(pdfTextUi.selectionText)
                    clearPdfSelection()
                },
                onQuote = {
                    pdfTextUi.selection?.let { sel ->
                        savePdfQuote(
                            sel.page, sel.start, sel.end,
                            pdfTextUi.selectionText
                        )
                    }
                    clearPdfSelection()
                },
                onQuoteCard = {
                    openPdfQuoteCard(pdfTextUi.selectionText)
                    clearPdfSelection()
                },
                onClose = { clearPdfSelection() }
            )
        }
    }
    pdfTextUi.sheetPage?.let { sheetPage ->
        PdfPageTextSheet(
            page = sheetPage,
            text = pdfTextUi.sheetText,
            loading = pdfTextUi.sheetLoading,
            onDismiss = { pdfTextUi.sheetPage = null },
            onCopy = { copyPdfText(it) },
            onQuote = { start, end, text ->
                savePdfQuote(sheetPage, start, end, text)
            },
            onQuoteCard = { openPdfQuoteCard(it) }
        )
    }
    pdfTextUi.quoteCard?.let { cardData ->
        QuoteCardDialog(
            data = cardData,
            onDismiss = { pdfTextUi.quoteCard = null },
            onSaved = {},
            onFailed = {
                scope.launch {
                    snackbar.showSnackbar(
                        context.getString(R.string.quote_card_failed)
                    )
                }
            }
        )
    }

    BackHandler(enabled = showThumbs) { showThumbs = false }
    Box(
        modifier = Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
            .padding(
                start = 12.dp, end = 12.dp,
                bottom = if (chromeVisible) 150.dp else 16.dp
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = showThumbs && pageCount > 0,
            enter = slideInVertically(tween(220)) { it / 3 } + fadeIn(tween(220)),
            exit = slideOutVertically(tween(180)) { it / 3 } + fadeOut(tween(180))
        ) {
            val thumbShape = RoundedCornerShape(20.dp)
            Column(
                // Opaque, no shadow (see the chrome panels).
                modifier = Modifier.fillMaxWidth()
                    .clip(thumbShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                        thumbShape
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.thumbnails_title),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        modifier = Modifier.size(32.dp),
                        onClick = { showThumbs = false }
                    ) {
                        AppIcon(
                            AppIconKind.Close,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            size = 16.dp
                        )
                    }
                }
                val thumbListState = rememberLazyListState()
                LaunchedEffect(showThumbs) {
                    if (showThumbs && pageCount > 0) {
                        // Centre the current page in the strip
                        // (item ~74dp wide incl. spacing).
                        thumbListState.scrollToItem(
                            progressPage.coerceIn(0, pageCount - 1),
                            -220
                        )
                    }
                }
                LazyRow(
                    state = thumbListState,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(pageCount, key = { it }) { page ->
                        val active = page == progressPage
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (active) {
                                        MaterialTheme.colorScheme.primaryContainer
                                            .copy(alpha = 0.55f)
                                    } else {
                                        Color.Transparent
                                    }
                                )
                                .border(
                                    width = if (active) 2.dp else 1.dp,
                                    color = if (active) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                            .copy(alpha = 0.5f)
                                    },
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    showThumbs = false
                                    jumpTo(page, animate = true)
                                }
                                .padding(4.dp)
                        ) {
                            PageThumbnail(
                                source = source,
                                page = page,
                                modifier = Modifier.width(64.dp).height(96.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop
                            )
                            Text(
                                text = (page + 1).toString().localizedDigits(faUi),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = if (active) {
                                    FontWeight.Bold
                                } else {
                                    FontWeight.Normal
                                },
                                color = if (active) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    // Koma-style menu drawer (SidebarDrawer): slide-in panel
    // from the start edge with sections / history / library
    // tabs, Novelfa theme colors. History and collections are
    // reachable through the repository; opening another book
    // from inside the viewer is not (no callback), so those
    // rows return to the library. The chapter dialog below
    // stays for the bottom-bar list button.
    BackHandler(enabled = showDrawer) { showDrawer = false }
    AnimatedVisibility(
        visible = showDrawer,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(150))
    ) {
        val drawerRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        Box(
            modifier = Modifier.fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { showDrawer = false }
        ) {
            AnimatedVisibility(
                visible = showDrawer,
                // CenterStart is layout-direction aware: right
                // in RTL (same side as the hamburger), left in
                // LTR. CenterEnd here put it on the wrong side.
                modifier = Modifier.align(Alignment.CenterStart),
                enter = slideInHorizontally(tween(240)) {
                    if (drawerRtl) it else -it
                },
                exit = slideOutHorizontally(tween(200)) {
                    if (drawerRtl) it else -it
                }
            ) {
                Column(
                    modifier = Modifier.fillMaxHeight()
                        .widthIn(max = 320.dp)
                        .fillMaxWidth(0.85f)
                        .shadow(16.dp)
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                        .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                        .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    // Header: cover thumb + title + progress.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val coverBmp = remember(book.coverPath) {
                            book.coverPath?.let { path ->
                                runCatching {
                                    android.graphics.BitmapFactory.decodeFile(path)
                                }.getOrNull()
                            }
                        }
                        if (coverBmp != null) {
                            Image(
                                bitmap = coverBmp.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(width = 44.dp, height = 60.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                            Spacer(Modifier.width(12.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = book.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (pageCount > 0) {
                                Text(
                                    text = stringResource(
                                        R.string.page_indicator,
                                        progressPage + 1, pageCount
                                    ).localizedDigits(faUi),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    // Tabs: sections / history / library.
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            )
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(
                            R.string.drawer_tab_sections,
                            R.string.drawer_tab_history,
                            R.string.drawer_tab_library
                        ).forEachIndexed { i, res ->
                            val selected = drawerTab == i
                            Text(
                                text = stringResource(res),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) {
                                    FontWeight.SemiBold
                                } else {
                                    FontWeight.Normal
                                },
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.weight(1f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(
                                        if (selected) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            Color.Transparent
                                        }
                                    )
                                    .clickable { drawerTab = i }
                                    .padding(vertical = 8.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    when (drawerTab) {
                        0 -> {
                            if (chapters.isNotEmpty()) {
                                val cur = chapters.indexOfLast {
                                    it.firstPageIndex <= currentPage
                                }
                                LazyColumn(Modifier.weight(1f)) {
                                    items(chapters.size, key = { "$it-${chapters[it].firstPageIndex}" }) { i ->
                                        val chapter = chapters[i]
                                        Text(
                                            text = chapter.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (i == cur) {
                                                FontWeight.SemiBold
                                            } else {
                                                FontWeight.Normal
                                            },
                                            color = if (i == cur) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(
                                                    if (i == cur) {
                                                        MaterialTheme.colorScheme
                                                            .primaryContainer
                                                            .copy(alpha = 0.55f)
                                                    } else {
                                                        Color.Transparent
                                                    }
                                                )
                                                .clickable {
                                                    showDrawer = false
                                                    jumpTo(
                                                        chapter.firstPageIndex,
                                                        animate = true
                                                    )
                                                }
                                                .padding(
                                                    horizontal = 12.dp,
                                                    vertical = 11.dp
                                                )
                                        )
                                    }
                                }
                            } else {
                                Column(
                                    Modifier.weight(1f)
                                        .verticalScroll(rememberScrollState())
                                ) {
                                    Text(
                                        stringResource(R.string.drawer_no_sections),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant
                                    )
                                    if (bookmarks.isEmpty()) {
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            stringResource(R.string.comic_no_bookmarks),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme
                                                .onSurfaceVariant
                                        )
                                    }
                                    bookmarks.sorted().forEach { page ->
                                        TextButton(onClick = {
                                            showDrawer = false
                                            jumpTo(page, animate = true)
                                        }) {
                                            Text(
                                                stringResource(
                                                    R.string.page_indicator,
                                                    page + 1, pageCount
                                                ).localizedDigits(faUi)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        1 -> {
                            // Koma history tab: search, all/favorites
                            // filter, clear-all, rich entries.
                            val allBooks by repo.books()
                                .collectAsState(initial = emptyList())
                            val recent = remember(allBooks) {
                                allBooks
                                    .filter {
                                        !it.isPrivate &&
                                            !it.lastOpenedDate.isNullOrEmpty()
                                    }
                                    .sortedByDescending { it.lastOpenedDate }
                            }
                            val filtered = remember(
                                recent, historyQuery, historyFavOnly
                            ) {
                                recent.filter { b ->
                                    (!historyFavOnly || b.isFavorite) &&
                                        (historyQuery.isBlank() ||
                                            b.title.contains(
                                                historyQuery.trim(),
                                                ignoreCase = true
                                            ))
                                }
                            }
                            Column(Modifier.weight(1f)) {
                                OutlinedTextField(
                                    value = historyQuery,
                                    onValueChange = { historyQuery = it },
                                    placeholder = {
                                        Text(stringResource(R.string.history_search))
                                    },
                                    leadingIcon = {
                                        AppIcon(
                                            AppIconKind.Search,
                                            tint = MaterialTheme.colorScheme
                                                .onSurfaceVariant,
                                            size = 18.dp
                                        )
                                    },
                                    trailingIcon = if (historyQuery.isNotEmpty()) {
                                        {
                                            IconButton(
                                                modifier = Modifier.size(32.dp),
                                                onClick = { historyQuery = "" }
                                            ) {
                                                AppIcon(
                                                    AppIconKind.Close,
                                                    tint = MaterialTheme.colorScheme
                                                        .onSurfaceVariant,
                                                    size = 15.dp
                                                )
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                MaterialTheme.colorScheme
                                                    .surfaceVariant.copy(alpha = 0.6f)
                                            )
                                            .padding(3.dp),
                                        horizontalArrangement =
                                            Arrangement.spacedBy(3.dp)
                                    ) {
                                        listOf(
                                            false to R.string.history_all,
                                            true to R.string.history_favorites_only
                                        ).forEach { (fav, res) ->
                                            val selected = historyFavOnly == fav
                                            Text(
                                                text = stringResource(res),
                                                style = MaterialTheme.typography
                                                    .labelMedium,
                                                fontWeight = if (selected) {
                                                    FontWeight.SemiBold
                                                } else {
                                                    FontWeight.Normal
                                                },
                                                color = if (selected) {
                                                    MaterialTheme.colorScheme
                                                        .onPrimaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme
                                                        .onSurfaceVariant
                                                },
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(
                                                        if (selected) {
                                                            MaterialTheme.colorScheme
                                                                .primaryContainer
                                                        } else {
                                                            Color.Transparent
                                                        }
                                                    )
                                                    .clickable {
                                                        historyFavOnly = fav
                                                    }
                                                    .padding(
                                                        horizontal = 10.dp,
                                                        vertical = 5.dp
                                                    )
                                            )
                                        }
                                    }
                                    Spacer(Modifier.weight(1f))
                                    if (recent.isNotEmpty()) {
                                        if (confirmClearHistory) {
                                            TextButton(onClick = {
                                                confirmClearHistory = false
                                                scope.launch {
                                                    recent.forEach { b ->
                                                        repo.update(
                                                            b.copy(
                                                                lastOpenedDate = null
                                                            )
                                                        )
                                                    }
                                                }
                                            }) {
                                                Text(
                                                    stringResource(
                                                        R.string.history_confirm_clear
                                                    ),
                                                    color = MaterialTheme
                                                        .colorScheme.error
                                                )
                                            }
                                            TextButton(onClick = {
                                                confirmClearHistory = false
                                            }) {
                                                Text(stringResource(R.string.cancel))
                                            }
                                        } else {
                                            val clearDesc = stringResource(
                                                R.string.history_clear_all
                                            )
                                            IconButton(
                                                modifier = Modifier.size(34.dp)
                                                    .semantics {
                                                        contentDescription = clearDesc
                                                    },
                                                onClick = {
                                                    confirmClearHistory = true
                                                }
                                            ) {
                                                AppIcon(
                                                    AppIconKind.Trash,
                                                    tint = MaterialTheme.colorScheme
                                                        .onSurfaceVariant,
                                                    size = 17.dp
                                                )
                                            }
                                        }
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                if (filtered.isEmpty()) {
                                    Text(
                                        stringResource(
                                            when {
                                                historyQuery.isNotBlank() ->
                                                    R.string.history_no_matches
                                                historyFavOnly ->
                                                    R.string.history_no_favorites
                                                else -> R.string.drawer_no_history
                                            }
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 16.dp)
                                    )
                                } else {
                                    LazyColumn(
                                        Modifier.weight(1f),
                                        verticalArrangement =
                                            Arrangement.spacedBy(4.dp)
                                    ) {
                                        items(filtered.size, key = { filtered[it].id }) { i ->
                                            val b = filtered[i]
                                            val isCurrent = b.id == book.id
                                            Row(
                                                modifier = Modifier.fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(
                                                        if (isCurrent) {
                                                            MaterialTheme.colorScheme
                                                                .primaryContainer
                                                                .copy(alpha = 0.45f)
                                                        } else {
                                                            Color.Transparent
                                                        }
                                                    )
                                                    .clickable {
                                                        showDrawer = false
                                                        if (!isCurrent) closeViewer()
                                                    }
                                                    .padding(
                                                        horizontal = 8.dp,
                                                        vertical = 8.dp
                                                    ),
                                                verticalAlignment =
                                                    Alignment.CenterVertically
                                            ) {
                                                val coverBmp =
                                                    remember(b.coverPath) {
                                                        b.coverPath?.let { path ->
                                                            runCatching {
                                                                val opts =
                                                                    android.graphics
                                                                        .BitmapFactory
                                                                        .Options()
                                                                opts.inSampleSize = 4
                                                                android.graphics
                                                                    .BitmapFactory
                                                                    .decodeFile(path, opts)
                                                            }.getOrNull()
                                                        }
                                                    }
                                                if (coverBmp != null) {
                                                    Image(
                                                        bitmap = coverBmp
                                                            .asImageBitmap(),
                                                        contentDescription = null,
                                                        contentScale =
                                                            ContentScale.Crop,
                                                        modifier = Modifier
                                                            .size(
                                                                width = 36.dp,
                                                                height = 48.dp
                                                            )
                                                            .clip(
                                                                RoundedCornerShape(
                                                                    6.dp
                                                                )
                                                            )
                                                    )
                                                } else {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(
                                                                width = 36.dp,
                                                                height = 48.dp
                                                            )
                                                            .clip(
                                                                RoundedCornerShape(
                                                                    6.dp
                                                                )
                                                            )
                                                            .background(
                                                                MaterialTheme
                                                                    .colorScheme
                                                                    .surfaceVariant
                                                            ),
                                                        contentAlignment =
                                                            Alignment.Center
                                                    ) {
                                                        AppIcon(
                                                            AppIconKind.Reading,
                                                            tint = MaterialTheme
                                                                .colorScheme
                                                                .onSurfaceVariant,
                                                            size = 18.dp
                                                        )
                                                    }
                                                }
                                                Spacer(Modifier.width(10.dp))
                                                Column(Modifier.weight(1f)) {
                                                    Text(
                                                        text = b.title,
                                                        style = MaterialTheme
                                                            .typography.bodyMedium,
                                                        fontWeight = if (isCurrent) {
                                                            FontWeight.SemiBold
                                                        } else {
                                                            FontWeight.Normal
                                                        },
                                                        color = if (isCurrent) {
                                                            MaterialTheme
                                                                .colorScheme.primary
                                                        } else {
                                                            MaterialTheme
                                                                .colorScheme.onSurface
                                                        },
                                                        maxLines = 1,
                                                        overflow =
                                                            TextOverflow.Ellipsis
                                                    )
                                                    Row(
                                                        verticalAlignment =
                                                            Alignment.CenterVertically,
                                                        horizontalArrangement =
                                                            Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        if (b.totalChapters > 0) {
                                                            Text(
                                                                text = stringResource(
                                                                    R.string
                                                                        .page_indicator,
                                                                    b.lastChapterIndex + 1,
                                                                    b.totalChapters
                                                                ).localizedDigits(faUi),
                                                                style = MaterialTheme
                                                                    .typography
                                                                    .bodySmall,
                                                                fontFamily =
                                                                    FontFamily.Monospace,
                                                                color = MaterialTheme
                                                                    .colorScheme.primary
                                                            )
                                                        }
                                                        val openedMs = remember(
                                                            b.lastOpenedDate
                                                        ) {
                                                            runCatching {
                                                                Instant.parse(
                                                                    b.lastOpenedDate
                                                                ).toEpochMilli()
                                                            }.getOrNull()
                                                        }
                                                        if (openedMs != null) {
                                                            val diffMin =
                                                                (System.currentTimeMillis() -
                                                                    openedMs) / 60000
                                                            Text(
                                                                text = when {
                                                                    diffMin < 1 ->
                                                                        stringResource(
                                                                            R.string
                                                                                .history_just_now
                                                                        )
                                                                    diffMin < 60 ->
                                                                        stringResource(
                                                                            R.string
                                                                                .history_minutes_ago,
                                                                            diffMin.toInt()
                                                                        )
                                                                    diffMin < 1440 ->
                                                                        stringResource(
                                                                            R.string
                                                                                .history_hours_ago,
                                                                            (diffMin / 60)
                                                                                .toInt()
                                                                        )
                                                                    else ->
                                                                        stringResource(
                                                                            R.string
                                                                                .history_days_ago,
                                                                            (diffMin / 1440)
                                                                                .toInt()
                                                                        )
                                                                }.localizedDigits(faUi),
                                                                style = MaterialTheme
                                                                    .typography
                                                                    .bodySmall,
                                                                color = MaterialTheme
                                                                    .colorScheme
                                                                    .onSurfaceVariant
                                                            )
                                                        }
                                                        // Status pill.
                                                        val statusRes = when (
                                                            effectiveReadingStatus(b)
                                                        ) {
                                                            ReadingStatus.UNREAD ->
                                                                R.string.status_unread
                                                            ReadingStatus.READING ->
                                                                R.string.status_reading
                                                            ReadingStatus.COMPLETED ->
                                                                R.string.status_completed
                                                            ReadingStatus.PLAN ->
                                                                R.string.status_plan
                                                            ReadingStatus.DROPPED ->
                                                                R.string.status_dropped
                                                        }
                                                        Text(
                                                            text = stringResource(
                                                                statusRes
                                                            ),
                                                            style = MaterialTheme
                                                                .typography.labelSmall,
                                                            color = MaterialTheme
                                                                .colorScheme
                                                                .onSecondaryContainer,
                                                            modifier = Modifier
                                                                .clip(
                                                                    RoundedCornerShape(
                                                                        50
                                                                    )
                                                                )
                                                                .background(
                                                                    MaterialTheme
                                                                        .colorScheme
                                                                        .secondaryContainer
                                                                )
                                                                .padding(
                                                                    horizontal = 7.dp,
                                                                    vertical = 2.dp
                                                                ),
                                                            maxLines = 1
                                                        )
                                                    }
                                                    if (b.totalChapters > 0) {
                                                        Spacer(Modifier.height(5.dp))
                                                        LinearProgressIndicator(
                                                            progress = {
                                                                (progressPercent(b) /
                                                                    100.0).toFloat()
                                                                    .coerceIn(0f, 1f)
                                                            },
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .height(4.dp)
                                                                .clip(
                                                                    RoundedCornerShape(
                                                                        50
                                                                    )
                                                                ),
                                                            color = MaterialTheme
                                                                .colorScheme.primary,
                                                            trackColor = MaterialTheme
                                                                .colorScheme
                                                                .surfaceVariant
                                                        )
                                                    }
                                                }
                                                val favDesc = stringResource(
                                                    R.string.favorites
                                                )
                                                IconButton(
                                                    modifier = Modifier.size(34.dp)
                                                        .semantics {
                                                            contentDescription = favDesc
                                                        },
                                                    onClick = {
                                                        scope.launch {
                                                            repo.update(
                                                                b.copy(
                                                                    isFavorite =
                                                                        !b.isFavorite
                                                                )
                                                            )
                                                        }
                                                    }
                                                ) {
                                                    AppIcon(
                                                        AppIconKind.Heart,
                                                        tint = if (b.isFavorite) {
                                                            MaterialTheme
                                                                .colorScheme.primary
                                                        } else {
                                                            MaterialTheme
                                                                .colorScheme
                                                                .onSurfaceVariant
                                                                .copy(alpha = 0.55f)
                                                        },
                                                        size = 17.dp
                                                    )
                                                }
                                                val removeDesc = stringResource(
                                                    R.string.history_remove
                                                )
                                                IconButton(
                                                    modifier = Modifier.size(34.dp)
                                                        .semantics {
                                                            contentDescription =
                                                                removeDesc
                                                        },
                                                    onClick = {
                                                        scope.launch {
                                                            repo.update(
                                                                b.copy(
                                                                    lastOpenedDate =
                                                                        null
                                                                )
                                                            )
                                                        }
                                                    }
                                                ) {
                                                    AppIcon(
                                                        AppIconKind.Trash,
                                                        tint = MaterialTheme
                                                            .colorScheme
                                                            .onSurfaceVariant
                                                            .copy(alpha = 0.7f),
                                                        size = 16.dp
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        else -> {
                            val allBooks by repo.books()
                                .collectAsState(initial = emptyList())
                            val collections = remember(allBooks) {
                                allBooks.mapNotNull { it.collectionName }
                                    .filter { it.isNotBlank() }
                                    .groupingBy { it }.eachCount()
                                    .entries.sortedBy { it.key }
                            }
                            Column(
                                Modifier.weight(1f)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                TextButton(onClick = {
                                    showDrawer = false
                                    closeViewer()
                                }) {
                                    Text(
                                        stringResource(
                                            R.string.opening_back_to_library
                                        )
                                    )
                                }
                                if (collections.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        stringResource(R.string.drawer_collections),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    collections.forEach { (name, count) ->
                                        Text(
                                            text = "$name (${count.toString().localizedDigits(faUi)})",
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    showDrawer = false
                                                    closeViewer()
                                                }
                                                .padding(
                                                    horizontal = 12.dp,
                                                    vertical = 11.dp
                                                )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Chapter list: a plain dialog, not a drawer — the native
    // viewer has no drawer, and a dialog needs no new strings
    // (the existing section-list title and close labels are
    // reused). Tapping a chapter jumps to its first page through
    // the same jump the slider uses, so zoom, the slider and the
    // reading mode are untouched: the reader lands on the
    // chapter's first page in exactly the state it was in.
    if (showChapters) {
        val currentChapter = chapters.indexOfLast { it.firstPageIndex <= currentPage }
        AlertDialog(
            onDismissRequest = { showChapters = false },
            title = { Text(stringResource(R.string.chapters)) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    chapters.forEachIndexed { i, chapter ->
                        TextButton(
                            onClick = {
                                showChapters = false
                                jumpTo(chapter.firstPageIndex, animate = true)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = chapter.title,
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Start,
                                color = if (i == currentChapter) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    LocalContentColor.current
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showChapters = false }) {
                    Text(stringResource(R.string.close))
                }
            }
        )
    }

    // Direct page jump (Windows parity: cur/tot input + Enter):
    // tap the "page N of M" indicator, type the number, jump.
    // jumpTo clamps, so an out-of-range number lands on the
    // nearest page instead of erroring.
    if (showPageJump) {
        var pageText by remember { mutableStateOf((currentPage + 1).toString()) }
        AlertDialog(
            onDismissRequest = { showPageJump = false },
            title = { Text(stringResource(R.string.page_jump_title)) },
            text = {
                TextField(
                    value = pageText,
                    onValueChange = { pageText = it.filter { ch -> ch.isDigit() } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    placeholder = {
                        Text(
                            stringResource(
                                R.string.page_indicator, currentPage + 1, pageCount
                            ).localizedDigits(faUi)
                        )
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val n = pageText.toIntOrNull()
                    showPageJump = false
                    if (n != null) jumpTo(n - 1, animate = true)
                }) {
                    Text(stringResource(R.string.page_jump_go))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPageJump = false }) {
                    Text(stringResource(R.string.close))
                }
            }
        )
    }

    // Bookmarks: the per-page marks from the top-bar toggle.
    // Tapping one jumps to that page (same jump as the
    // slider); removing one is the toggle on that page. An
    // empty list states it plainly instead of showing a
    // blank dialog.
    if (showBookmarks) {
        AlertDialog(
            onDismissRequest = { showBookmarks = false },
            title = { Text(stringResource(R.string.comic_bookmarks)) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (bookmarks.isEmpty()) {
                        Text(stringResource(R.string.comic_no_bookmarks))
                    } else {
                        bookmarks.sorted().forEach { page ->
                            TextButton(
                                onClick = {
                                    showBookmarks = false
                                    jumpTo(page, animate = true)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.page_indicator, page + 1, pageCount
                                    ).localizedDigits(faUi),
                                    modifier = Modifier.fillMaxWidth(),
                                    textAlign = TextAlign.Start,
                                    color = if (page == currentPage) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        LocalContentColor.current
                                    }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBookmarks = false }) {
                    Text(stringResource(R.string.close))
                }
            }
        )
    }

    // Page overview: a thumbnail grid of the whole book, tap
    // to jump. Cells decode their own cheap thumbnails on
    // composition (like the scrub preview) and recycle them on
    // dispose, so a 500-page book never holds 500 bitmaps —
    // only the visible cells do. The current page gets a
    // primary border.
    if (showOverview && source != null) {
        val overviewSource = source!!
        AlertDialog(
            onDismissRequest = { showOverview = false },
            title = { Text(stringResource(R.string.comic_overview)) },
            text = {
                val overviewState = rememberLazyGridState()
                LaunchedEffect(showOverview) {
                    if (showOverview && pageCount > 0) {
                        overviewState.scrollToItem(
                            progressPage.coerceIn(0, pageCount - 1)
                        )
                    }
                }
                LazyVerticalGrid(
                    state = overviewState,
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(max = 420.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(pageCount, key = { it }) { page ->
                        Box(
                            modifier = Modifier.fillMaxWidth()
                                .aspectRatio(0.7f)
                                .clip(RoundedCornerShape(8.dp))
                                .border(
                                    width = if (page == progressPage) 2.dp else 0.dp,
                                    color = if (page == progressPage) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        Color.Transparent
                                    },
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .clickable {
                                    showOverview = false
                                    jumpTo(page, animate = true)
                                }
                        ) {
                            PageThumbnail(
                                source = overviewSource,
                                page = page,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showOverview = false }) {
                    Text(stringResource(R.string.close))
                }
            }
        )
    }

    // Book password dialog: shown when the open probe fails
    // (ZIP) or a PDF open fails with needsPassword (no
    // password yet, or a wrong one). Submitting restarts the
    // open with the password; cancelling lands on the error
    // screen instead of a spinner that never ends. The PDF
    // strings are the import dialog's own strings (title +
    // book title + Unlock), reused here so no new strings
    // and no hardcoded text are needed; the ZIP strings
    // stay exactly as before for archives.
    if (showPasswordDialog) {
        var passwordText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = {
                showPasswordDialog = false
                openError = true
            },
            title = {
                Text(
                    stringResource(
                        if (isPdf) R.string.pdf_password_title
                        else R.string.comic_zip_password
                    )
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isPdf) {
                        Text(
                            text = stringResource(
                                R.string.pdf_password_message, book.title
                            )
                        )
                    }
                    if (passwordWrong) {
                        Text(
                            text = stringResource(
                                if (isPdf) R.string.pdf_password_wrong
                                else R.string.comic_password_wrong
                            ),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    TextField(
                        value = passwordText,
                        onValueChange = { passwordText = it },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password
                        )
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = passwordText.isNotEmpty(),
                    onClick = {
                        bookPassword = passwordText.toCharArray()
                        showPasswordDialog = false
                    }
                ) {
                    Text(
                        stringResource(
                            if (isPdf) R.string.pdf_password_unlock
                            else R.string.ok
                        )
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showPasswordDialog = false
                    openError = true
                }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // Manual crop editor (ComicScreen's CropActivity, as a
    // full-screen dialog instead of an activity): the current
    // page, its saved rect (or the full frame), corner drags
    // to resize, inside drags to move. Apply saves the rect
    // (persisted per page, unlike ComicScreen's session-only
    // view tag); Reset clears the saved rect.
    // Crop-save: professional frame over the page(s); the old
    // one-tap full-page save lives inside it as a button.
    if (showCropSave) {
        val cropSource = source
        if (cropSource != null) {
            val spread = if (isPaged && dualPage && dualPairs != null) {
                val pair = dualPairs!!.getOrNull(
                    pairIndexForPage(dualPairs!!, currentPage)
                )
                when (pair) {
                    is DualPair.Pair -> if (effectiveRtl) {
                        listOf(pair.secondPage, pair.firstPage)
                    } else {
                        listOf(pair.firstPage, pair.secondPage)
                    }
                    else -> listOf(currentPage)
                }
            } else {
                listOf(currentPage)
            }
            CropSaveDialog(
                source = cropSource,
                pageCount = pageCount,
                startPage = currentPage,
                isPaged = isPaged,
                spreadPages = spread,
                gapDp = pageGapDp,
                background = pageBg,
                bookTitle = book.title,
                onCancel = { showCropSave = false },
                onSaveFullPage = {
                    showCropSave = false
                    capturePage()
                },
                onSaved = { name ->
                    showCropSave = false
                    scope.launch {
                        snackbar.showSnackbar(
                            context.getString(R.string.comic_page_saved, name)
                        )
                    }
                },
                onFailed = {
                    scope.launch {
                        snackbar.showSnackbar(
                            context.getString(R.string.comic_save_failed)
                        )
                    }
                }
            )
        }
    }
    if (showCropEditor) {
        val cropSource = source
        if (cropSource != null) {
            CropEditorDialog(
                source = cropSource,
                page = currentPage,
                screenWidthPx = screenWidthPx,
                initialRect = manualCropRects[currentPage],
                onApply = { rect ->
                    showCropEditor = false
                    scope.launch { extras.setCropRect(book.id, currentPage, rect) }
                },
                onReset = {
                    showCropEditor = false
                    scope.launch { extras.setCropRect(book.id, currentPage, null) }
                },
                onDismiss = { showCropEditor = false }
            )
        }
    }

    // View settings sheet (the gear in the top bar): everything
    // that used to crowd the top bar as text buttons, plus the
    // page background. It stays open while adjusting, so zoom,
    // mode and background can be tried in one visit; the close
    // button or a drag dismisses it. Nothing here touches the
    // reading position: mode keeps pendingModeTarget, zoom
    // re-lands on the same page, background only repaints the
    // letterbox.
    if (showViewSettings) {
        ModalBottomSheet(
            onDismissRequest = { showViewSettings = false },
            sheetState = viewSheetState
        ) {
            Column(
                modifier = Modifier.fillMaxWidth()
                    .heightIn(max = 720.dp)
            ) {
                // Sticky header: title + close stay put while
                // the settings scroll underneath.
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.comic_view_settings),
                        style = MaterialTheme.typography.titleMedium
                    )
                    IconButton(onClick = { showViewSettings = false }) {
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
                // Sheet helpers: consistent section headers,
                // segmented choices and slider value chips.
                @Composable
                fun sectionHeader(
                    icon: AppIconKind,
                    labelRes: Int,
                    divider: Boolean = true
                ) {
                    if (divider) {
                        HorizontalDivider(
                            modifier = Modifier.fillMaxWidth()
                                .padding(top = 20.dp, bottom = 4.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .padding(top = 12.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIcon(
                            icon,
                            tint = MaterialTheme.colorScheme.primary,
                            size = 18.dp
                        )
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                @Composable
                fun segmented(
                    options: List<Triple<String, Boolean, () -> Unit>>,
                    enabled: Boolean = true,
                    icons: List<AppIconKind?> = emptyList()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                MaterialTheme.colorScheme.surfaceVariant
                                    .copy(alpha = 0.55f)
                            )
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        options.forEachIndexed { index, (label, selected, onClick) ->
                            Box(
                                modifier = Modifier.weight(1f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(
                                        if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            Color.Transparent
                                        }
                                    )
                                    .clickable(enabled = enabled) { onClick() }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                              Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                              ) {
                                icons.getOrNull(index)?.let { kind ->
                                    AppIcon(
                                        kind,
                                        tint = when {
                                            !enabled -> LocalContentColor.current
                                                .copy(alpha = 0.38f)
                                            selected ->
                                                MaterialTheme.colorScheme.onPrimary
                                            else -> LocalContentColor.current
                                        },
                                        size = 16.dp
                                    )
                                }
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = when {
                                        !enabled -> LocalContentColor.current
                                            .copy(alpha = 0.38f)
                                        selected ->
                                            MaterialTheme.colorScheme.onPrimary
                                        else -> LocalContentColor.current
                                    },
                                    maxLines = 1
                                )
                              }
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
                                MaterialTheme.colorScheme.surfaceVariant
                                    .copy(alpha = 0.55f)
                            )
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
                @Composable
                fun dimHint(textRes: Int) {
                    Text(
                        text = stringResource(textRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                // Mihon reader settings (2026-12-15), where
                // the quick presets were: navigation first,
                // then zoom. Every control here is wired to
                // real viewer behaviour (see PrefsStore).
                @Composable
                fun mihonSwitch(
                    labelRes: Int,
                    descRes: Int,
                    checked: Boolean,
                    enabled: Boolean = true,
                    onChange: (Boolean) -> Unit
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (enabled) {
                                    LocalContentColor.current
                                } else {
                                    LocalContentColor.current.copy(alpha = 0.38f)
                                }
                            )
                            Text(
                                text = stringResource(descRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = checked,
                            enabled = enabled,
                            onCheckedChange = onChange
                        )
                    }
                }
                // --- Mihon settings, UX pass 2026-12-15 ---
                // Grouped by what the user is trying to do:
                // touch & navigation / zoom / display. Every
                // control carries a one-line plain description;
                // the tap-zone picker shows a live mini-diagram
                // sampled from comicTapAction itself, so what
                // the user sees is exactly what a tap does
                // (current mode, direction and invert applied).
                @Composable
                fun settingTitle(
                    labelRes: Int,
                    descRes: Int,
                    enabled: Boolean = true
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (enabled) {
                                LocalContentColor.current
                            } else {
                                LocalContentColor.current.copy(alpha = 0.38f)
                            }
                        )
                        Text(
                            text = stringResource(descRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                @Composable
                fun tapZoneDiagram() {
                    val prevColor = MaterialTheme.colorScheme.secondary
                        .copy(alpha = 0.45f)
                    val nextColor = MaterialTheme.colorScheme.primary
                        .copy(alpha = 0.55f)
                    val menuColor = MaterialTheme.colorScheme.surfaceVariant
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Canvas(
                            modifier = Modifier.fillMaxWidth()
                                .height(132.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(menuColor.copy(alpha = 0.5f))
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant,
                                    RoundedCornerShape(12.dp)
                                )
                        ) {
                            val cols = 36
                            val rows = 22
                            val cw = size.width / cols
                            val ch = size.height / rows
                            for (r in 0 until rows) {
                                for (c in 0 until cols) {
                                    val action = comicTapAction(
                                        tapZoneLayout,
                                        (c + 0.5f) / cols,
                                        (r + 0.5f) / rows,
                                        isPaged,
                                        effectiveRtl,
                                        invertTapZones
                                    )
                                    if (action != 0) {
                                        drawRect(
                                            color = if (action < 0) {
                                                prevColor
                                            } else {
                                                nextColor
                                            },
                                            topLeft = Offset(c * cw, r * ch),
                                            size = Size(cw + 1f, ch + 1f)
                                        )
                                    }
                                }
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(
                                prevColor to R.string.comic_tap_legend_prev,
                                nextColor to R.string.comic_tap_legend_next,
                                menuColor to R.string.comic_tap_legend_menu
                            ).forEach { (color, labelRes) ->
                                Row(
                                    horizontalArrangement =
                                        Arrangement.spacedBy(5.dp),
                                    verticalAlignment =
                                        Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier.size(12.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(color)
                                            .border(
                                                1.dp,
                                                MaterialTheme.colorScheme
                                                    .outlineVariant,
                                                RoundedCornerShape(3.dp)
                                            )
                                    )
                                    Text(
                                        text = stringResource(labelRes),
                                        style = MaterialTheme.typography
                                            .labelMedium,
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
                // Touch & navigation applies to PDF too: the tap
                // behavior below was never gated off for PDF, so
                // hiding its controls (2026-12-16 simplification)
                // left PDF taps navigating with no way to change
                // or disable them. Restored 2026-12-17.
                sectionHeader(
                    AppIconKind.Reading,
                    R.string.comic_section_touch_nav,
                    divider = false
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    settingTitle(
                        R.string.comic_tap_zones,
                        R.string.comic_tap_zones_desc
                    )
                    tapZoneDiagram()
                    segmented(
                        listOf(
                            Triple(
                                stringResource(R.string.comic_tap_zone_default),
                                tapZoneLayout == "default"
                            ) {
                                scope.launch {
                                    prefs.setComicTapZoneLayout("default")
                                }
                            },
                            Triple(
                                stringResource(R.string.comic_tap_zone_lshape),
                                tapZoneLayout == "lshape"
                            ) {
                                scope.launch {
                                    prefs.setComicTapZoneLayout("lshape")
                                }
                            },
                            Triple(
                                stringResource(R.string.comic_tap_zone_edge),
                                tapZoneLayout == "edge"
                            ) {
                                scope.launch {
                                    prefs.setComicTapZoneLayout("edge")
                                }
                            },
                            Triple(
                                stringResource(
                                    R.string.comic_tap_zone_rightleft
                                ),
                                tapZoneLayout == "rightleft"
                            ) {
                                scope.launch {
                                    prefs.setComicTapZoneLayout("rightleft")
                                }
                            },
                            Triple(
                                stringResource(R.string.comic_tap_zone_none),
                                tapZoneLayout == "none"
                            ) {
                                scope.launch {
                                    prefs.setComicTapZoneLayout("none")
                                }
                            }
                        )
                    )
                }
                mihonSwitch(
                    R.string.comic_invert_tap_zones,
                    R.string.comic_invert_tap_zones_desc,
                    invertTapZones
                ) { checked ->
                    scope.launch { prefs.setComicInvertTapZones(checked) }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    settingTitle(
                        R.string.comic_long_tap,
                        R.string.comic_long_tap_desc
                    )
                    segmented(
                        listOf(
                            Triple(
                                stringResource(R.string.comic_long_tap_none),
                                longTapAction == "none"
                            ) {
                                scope.launch {
                                    prefs.setComicLongTapAction("none")
                                }
                            },
                            Triple(
                                stringResource(
                                    R.string.comic_long_tap_bookmark
                                ),
                                longTapAction == "bookmark"
                            ) {
                                scope.launch {
                                    prefs.setComicLongTapAction("bookmark")
                                }
                            },
                            Triple(
                                stringResource(
                                    R.string.comic_long_tap_overview
                                ),
                                longTapAction == "overview"
                            ) {
                                scope.launch {
                                    prefs.setComicLongTapAction("overview")
                                }
                            },
                            Triple(
                                stringResource(
                                    R.string.comic_long_tap_settings
                                ),
                                longTapAction == "settings"
                            ) {
                                scope.launch {
                                    prefs.setComicLongTapAction("settings")
                                }
                            }
                        )
                    )
                }
                mihonSwitch(
                    R.string.comic_navigate_pan,
                    R.string.comic_navigate_pan_desc,
                    navigatePan
                ) { checked ->
                    scope.launch { prefs.setComicNavigatePan(checked) }
                }
                sectionHeader(AppIconKind.Fullscreen, R.string.comic_section_zoom)
                mihonSwitch(
                    R.string.comic_double_tap_zoom,
                    R.string.comic_double_tap_zoom_desc,
                    doubleTapZoom
                ) { checked ->
                    scope.launch { prefs.setComicDoubleTapZoom(checked) }
                }
                Column(
                    modifier = Modifier.padding(start = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(
                                R.string.comic_double_tap_speed
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (doubleTapZoom) {
                                LocalContentColor.current
                            } else {
                                LocalContentColor.current.copy(alpha = 0.38f)
                            }
                        )
                        valueChip(
                            ("$doubleTapZoomSpeed ms").localizedDigits(faUi)
                        )
                    }
                    Text(
                        text = stringResource(
                            R.string.comic_double_tap_speed_desc
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = doubleTapZoomSpeed.toFloat(),
                        onValueChange = { v ->
                            scope.launch {
                                prefs.setComicDoubleTapZoomSpeed(v.toInt())
                            }
                        },
                        valueRange = 50f..400f,
                        steps = 13,
                        enabled = doubleTapZoom,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Column(
                    modifier = Modifier.padding(start = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    settingTitle(
                        R.string.comic_zoom_start,
                        R.string.comic_zoom_start_desc,
                        enabled = doubleTapZoom
                    )
                    segmented(
                        listOf(
                            Triple(
                                stringResource(
                                    R.string.comic_zoom_start_topleft
                                ),
                                zoomStartPosition == "topleft"
                            ) {
                                scope.launch {
                                    prefs.setComicZoomStartPosition("topleft")
                                }
                            },
                            Triple(
                                stringResource(
                                    R.string.comic_zoom_start_center
                                ),
                                zoomStartPosition == "center"
                            ) {
                                scope.launch {
                                    prefs.setComicZoomStartPosition("center")
                                }
                            },
                            Triple(
                                stringResource(
                                    R.string.comic_zoom_start_topright
                                ),
                                zoomStartPosition == "topright"
                            ) {
                                scope.launch {
                                    prefs.setComicZoomStartPosition("topright")
                                }
                            }
                        ),
                        enabled = doubleTapZoom
                    )
                }
                sectionHeader(AppIconKind.Sparkle, R.string.comic_section_display)
                mihonSwitch(
                    R.string.comic_page_transitions,
                    R.string.comic_page_transitions_desc,
                    pageTransitions,
                    enabled = isPaged
                ) { checked ->
                    scope.launch { prefs.setComicPageTransitions(checked) }
                }
                if (!isPaged) dimHint(R.string.comic_hint_paged_only)
                mihonSwitch(
                    R.string.comic_show_mode_toast,
                    R.string.comic_show_mode_toast_desc,
                    showModeToast
                ) { checked ->
                    scope.launch { prefs.setComicShowModeToast(checked) }
                }
                sectionHeader(AppIconKind.Layout, R.string.comic_section_layout)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.reading_mode),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    segmented(
                        listOf(
                            Triple(
                                stringResource(R.string.mode_horizontal),
                                isPaged
                            ) { setMode(ReadingMode.PAGED_HORIZONTAL) },
                            Triple(
                                stringResource(
                                    R.string.mode_vertical_continuous
                                ),
                                !isPaged
                            ) { setMode(ReadingMode.CONTINUOUS_VERTICAL) }
                        ),
                        icons = listOf(
                            AppIconKind.DualPage,
                            AppIconKind.FitPage
                        )
                    )
                }
                                if (!isPdf) {
Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIcon(
                            AppIconKind.FitPage,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            size = 16.dp
                        )
                        Text(
                            text = stringResource(R.string.comic_fit_mode),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    segmented(
                        listOf(
                            Triple(
                                stringResource(R.string.comic_fit_width),
                                fitMode == "width"
                            ) {
                                scope.launch { prefs.setComicFitMode("width") }
                            },
                            Triple(
                                stringResource(R.string.comic_fit_height),
                                fitMode == "height"
                            ) {
                                scope.launch { prefs.setComicFitMode("height") }
                            }
                        ),
                        enabled = isPaged
                    )
                    segmented(
                        listOf(
                            Triple(
                                stringResource(R.string.comic_fit_original),
                                fitMode == "original"
                            ) {
                                scope.launch {
                                    prefs.setComicFitMode("original")
                                }
                            },
                            Triple(
                                stringResource(R.string.comic_fit_stretch),
                                fitMode == "stretch"
                            ) {
                                scope.launch {
                                    prefs.setComicFitMode("stretch")
                                }
                            }
                        ),
                        enabled = isPaged
                    )
                    if (!isPaged) dimHint(R.string.comic_hint_paged_only)
                }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.comic_direction),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    segmented(
                        listOf(
                            Triple(
                                stringResource(R.string.comic_direction_rtl),
                                directionRtl
                            ) {
                                scope.launch { prefs.setComicDirectionRtl(true) }
                            },
                            Triple(
                                stringResource(R.string.comic_direction_ltr),
                                !directionRtl
                            ) {
                                scope.launch { prefs.setComicDirectionRtl(false) }
                            }
                        ),
                        enabled = isPaged
                    )
                }
                // Dual page (ComicScreen's 2p view): two pages
                // side by side per screen in paged mode, with a
                // landscape page split across the pair. Paged
                // only, like fit/direction/zoom — in vertical
                // mode the strip is one page wide by definition,
                // so the switch is dimmed there rather than
                // pretending to do something.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppIcon(
                        AppIconKind.DualPage,
                        tint = if (isPaged) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                                .copy(alpha = 0.38f)
                        },
                        size = 20.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.comic_dual_page),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isPaged) {
                            LocalContentColor.current
                        } else {
                            LocalContentColor.current.copy(alpha = 0.38f)
                        },
                    )
                    Text(
                        text = stringResource(R.string.comic_dual_page_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    }
                    Switch(
                        checked = dualPage,
                        enabled = isPaged && !isPdf,
                        onCheckedChange = { checked ->
                            scope.launch { prefs.setComicDualPage(checked) }
                        }
                    )
                }
                // Solo cover: pairing starts from page 2, the
                // cover sits alone (print convention). Only
                // meaningful with dual page on in paged mode,
                // dimmed otherwise like the dual switch itself.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.comic_dual_solo_cover),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isPaged && dualPage) {
                            LocalContentColor.current
                        } else {
                            LocalContentColor.current.copy(alpha = 0.38f)
                        },
                    )
                    Text(
                        text = stringResource(R.string.comic_dual_solo_cover_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    }
                    Switch(
                        checked = dualSoloCover,
                        enabled = isPaged && dualPage,
                        onCheckedChange = { checked ->
                            scope.launch { prefs.setComicDualSoloCover(checked) }
                        }
                    )
                }
                // Split wide pages (Mihon): single paged
                // mode shows a wide page as two halves in
                // reading order. Dual mode already splits
                // across its pair, so this dims there.
                mihonSwitch(
                    R.string.comic_split_wide,
                    R.string.comic_split_wide_desc,
                    splitWidePages,
                    enabled = isPaged && !dualPage
                ) { checked ->
                    scope.launch { prefs.setComicSplitWidePages(checked) }
                }
                if (!isPaged || dualPage) {
                    dimHint(R.string.comic_split_wide_hint)
                }
                // Invert dual page order (Mihon): the two
                // pages of a spread swap slots.
                mihonSwitch(
                    R.string.comic_dual_invert,
                    R.string.comic_dual_invert_desc,
                    dualInvertOrder,
                    enabled = isPaged && dualPage
                ) { checked ->
                    scope.launch { prefs.setComicDualInvertOrder(checked) }
                }
                if (!isPaged || !dualPage) {
                    dimHint(R.string.comic_dual_invert_hint)
                }
                // Zoom steps: paged-original only. In vertical
                // mode pages fill the strip width and pinch
                // zooms, so the stepper is dimmed there rather
                // than pretending to do something.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.comic_zoom),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isPaged) {
                            LocalContentColor.current
                        } else {
                            LocalContentColor.current.copy(alpha = 0.38f)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        enabled = isPaged && zoomIndex > 0,
                        onClick = { zoomIndex-- }
                    ) {
                        AppIcon(
                            AppIconKind.Minus,
                            tint = LocalContentColor.current,
                            size = 18.dp
                        )
                    }
                    Text(
                        text = when (zoomFactors[zoomIndex]) {
                            1.5f -> "1.5×"
                            2f -> "2×"
                            else -> "1×"
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    IconButton(
                        enabled = isPaged && zoomIndex < zoomFactors.lastIndex,
                        onClick = { zoomIndex++ }
                    ) {
                        AppIcon(
                            AppIconKind.Plus,
                            tint = LocalContentColor.current,
                            size = 18.dp
                        )
                    }
                    IconButton(
                        enabled = isPaged && zoomIndex != 0,
                        onClick = { zoomIndex = 0 }
                    ) {
                        AppIcon(
                            AppIconKind.Fullscreen,
                            tint = LocalContentColor.current,
                            size = 18.dp
                        )
                    }
                }
                // Koma pageGap: strip spacing between pages,
                // dp 0..64. Strip only, dimmed in paged mode.
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.comic_page_gap),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (!isPaged) {
                            LocalContentColor.current
                        } else {
                            LocalContentColor.current.copy(alpha = 0.38f)
                        }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .padding(start = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Slider(
                            value = pageGapDp.toFloat(),
                            onValueChange = { v ->
                                scope.launch { prefs.setComicPageGap(v.toInt()) }
                            },
                            valueRange = 0f..64f,
                            steps = 15,
                            enabled = !isPaged,
                            modifier = Modifier.weight(1f)
                        )
                        valueChip(("$pageGapDp").localizedDigits(faUi))
                    }
                }
                // Koma maxContentWidth: strip page width cap.
                // Slider 0..1200; below 480 snaps to off (full).
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.comic_max_content_width),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (!isPaged) {
                            LocalContentColor.current
                        } else {
                            LocalContentColor.current.copy(alpha = 0.38f)
                        }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .padding(start = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Slider(
                            value = maxContentWidthDp.toFloat(),
                            onValueChange = { v ->
                                scope.launch {
                                    prefs.setComicMaxContentWidth(
                                        if (v < 480f) 0 else v.toInt()
                                    )
                                }
                            },
                            valueRange = 0f..1200f,
                            steps = 19,
                            enabled = !isPaged,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (maxContentWidthDp == 0) {
                                stringResource(R.string.comic_max_width_off)
                            } else {
                                "$maxContentWidthDp"
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                // Koma default zoom percent, applied on open
                // (nearest viewer step; see defaultZoomPct).
                                if (!isPdf) {
Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.comic_default_zoom),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .padding(start = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Slider(
                            value = defaultZoomPct.toFloat(),
                            onValueChange = { v ->
                                scope.launch {
                                    prefs.setComicDefaultZoomPct(v.toInt())
                                }
                            },
                            valueRange = 25f..300f,
                            steps = 10,
                            modifier = Modifier.weight(1f)
                        )
                        valueChip(("$defaultZoomPct%").localizedDigits(faUi))
                    }
                }
                }

                // Koma auto-scroll: toggle + speed (px/s,
                // 20..600, default 140). Strip only, dimmed in
                // paged mode. Turning it on here starts when
                // the sheet closes (the effect pauses while
                // the sheet is open); the bottom-bar play/
                // pause button is the same state.
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.comic_auto_scroll),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (!isPaged) {
                                LocalContentColor.current
                            } else {
                                LocalContentColor.current.copy(alpha = 0.38f)
                            }
                        )
                        Switch(
                            checked = autoScrollPlaying,
                            enabled = !isPaged,
                            onCheckedChange = { checked ->
                                autoScrollPlaying = checked
                            }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .padding(start = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(
                                R.string.comic_auto_scroll_speed
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (!isPaged) {
                                LocalContentColor.current
                            } else {
                                LocalContentColor.current.copy(alpha = 0.38f)
                            }
                        )
                        Slider(
                            value = autoScrollSpeed.toFloat(),
                            onValueChange = { v ->
                                scope.launch {
                                    prefs.setComicAutoScrollSpeed(v.toInt())
                                }
                            },
                            valueRange = 20f..600f,
                            steps = 57,
                            enabled = !isPaged && autoScrollPlaying,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = autoScrollSpeed.toString()
                                .localizedDigits(faUi),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                if (isPaged) dimHint(R.string.comic_hint_strip_only)
                // PDF: no comic image processing (sharpen/filters/crop/upscale).
                if (!isPdf) {
                sectionHeader(AppIconKind.Sparkle, R.string.comic_section_image)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.comic_background),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    val bgOptions = listOf(
                        Triple("dark", Color(0xFF1E1E1E), R.string.comic_bg_dark),
                        Triple("black", Color.Black, R.string.comic_bg_black),
                        Triple("white", Color.White, R.string.comic_bg_white)
                    )
                    bgOptions.forEach { (key, color, labelRes) ->
                        val selected = savedBgKey == key
                        val bgLabel = stringResource(labelRes)
                        Box(
                            modifier = Modifier.size(36.dp)
                                .clip(CircleShape)
                                .semantics { contentDescription = bgLabel }
                                .background(color)
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        LocalContentColor.current.copy(alpha = 0.4f)
                                    },
                                    shape = CircleShape
                                )
                                .clickable {
                                    scope.launch {
                                        prefs.setComicBackground(key)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                AppIcon(
                                    AppIconKind.Check,
                                    tint = if (key == "white") {
                                        Color.Black
                                    } else {
                                        Color.White
                                    },
                                    size = 16.dp
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIcon(
                            AppIconKind.Crop,
                            tint = LocalContentColor.current,
                            size = 16.dp
                        )
                        Text(
                            text = stringResource(R.string.comic_cut_margin),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Switch(
                        checked = cutMargin,
                        onCheckedChange = { checked ->
                            scope.launch { prefs.setComicCutMargin(checked) }
                        }
                    )
                }
                // Kept margins after auto-cropping (ComicScreen's
                // set_img_crop_auto_pad_h/v, 0..100): each side
                // grows by this percent of the larger margin on
                // that axis. 0 = crop exactly to the detected
                // content box, the ComicScreen default.
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIcon(
                                AppIconKind.MarginH,
                                tint = LocalContentColor.current,
                                size = 16.dp
                            )
                            Text(
                                text = stringResource(R.string.comic_crop_pad_h),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        valueChip(("$cropPadH%").localizedDigits(faUi))
                    }
                    Slider(
                        value = cropPadH.toFloat(),
                        onValueChange = { v ->
                            scope.launch { prefs.setComicCropPadH(v.toInt()) }
                        },
                        valueRange = 0f..100f,
                        steps = 19
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIcon(
                                AppIconKind.MarginV,
                                tint = LocalContentColor.current,
                                size = 16.dp
                            )
                            Text(
                                text = stringResource(R.string.comic_crop_pad_v),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        valueChip(("$cropPadV%").localizedDigits(faUi))
                    }
                    Slider(
                        value = cropPadV.toFloat(),
                        onValueChange = { v ->
                            scope.launch { prefs.setComicCropPadV(v.toInt()) }
                        },
                        valueRange = 0f..100f,
                        steps = 19
                    )
                }
                // Padding (ComicScreen's img_btn8 dialog): a
                // switch plus a ratio SeekBar, 0..40, displayed
                // as "- X%" because the image SHRINKS by that
                // much and the freed space becomes the margin.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIcon(
                            AppIconKind.Padding,
                            tint = LocalContentColor.current,
                            size = 16.dp
                        )
                        Text(
                            text = stringResource(R.string.comic_page_margin),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Switch(
                        checked = paddingEnabled,
                        onCheckedChange = { checked ->
                            scope.launch { prefs.setComicPaddingEnabled(checked) }
                        }
                    )
                }
                // The switch row above labels this slider, so
                // it carries no repeated label of its own — just
                // the slider and its value, indented as a sub-row
                // (the old header repeated "فاصله از حاشیه" and
                // made the sheet read as two identical settings).
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .padding(start = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Slider(
                        value = pageMarginPct.toFloat(),
                        onValueChange = { v ->
                            scope.launch { prefs.setComicPageMargin(v.toInt()) }
                        },
                        valueRange = 0f..40f,
                        steps = 7,
                        enabled = paddingEnabled,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (pageMarginPct == 0) {
                            "0%"
                        } else {
                            "− $pageMarginPct%"
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                // Brightness (Mihon): a colour wash over the
                // pages, -50 (dark) .. 50 (bright), 0 = off.
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIcon(
                                AppIconKind.Sun,
                                tint = LocalContentColor.current,
                                size = 16.dp
                            )
                            Text(
                                text = stringResource(R.string.comic_brightness),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            valueChip(
                                (if (brightness > 0) "+$brightness"
                                else "$brightness").localizedDigits(faUi)
                            )
                            if (brightness != 0) {
                                TextButton(onClick = {
                                    scope.launch { prefs.setComicBrightness(0) }
                                }) {
                                    Text(
                                        text = stringResource(
                                            R.string.comic_brightness_reset
                                        ),
                                        style = MaterialTheme.typography
                                            .labelMedium
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.comic_brightness_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = brightness.toFloat(),
                        onValueChange = { v ->
                            scope.launch { prefs.setComicBrightness(v.toInt()) }
                        },
                        valueRange = -50f..50f,
                        steps = 19
                    )
                }
                // Sharpen (ComicScreen's filter dialog: sharp
                // checkbox + level SeekBar). Off by default, like
                // there; the level slider is dimmed while off.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.comic_sharpen),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = stringResource(R.string.comic_sharpen_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = sharpen,
                        onCheckedChange = { checked ->
                            scope.launch { prefs.setComicSharpen(checked) }
                        }
                    )
                }
                // Same de-duplication as the margin slider: the
                // switch row above is the label, so this is just
                // the slider and its level, indented as a sub-row
                // (the old header repeated "تیز کردن تصویر" and
                // the sheet showed two identical rows).
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .padding(start = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Slider(
                        value = sharpenLevel.toFloat(),
                        onValueChange = { v ->
                            scope.launch { prefs.setComicSharpenLevel(v.toInt()) }
                        },
                        valueRange = 0f..10f,
                        steps = 9,
                        enabled = sharpen,
                        modifier = Modifier.weight(1f)
                    )
                    valueChip(("$sharpenLevel").localizedDigits(faUi))
                }
                // Colour filters (ComicScreen's filter dialog:
                // gray / contrast / invert). All default off,
                // bitmap pages only — animated pages play as-is.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.comic_filter_gray),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = stringResource(R.string.comic_filter_gray_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = filterGray,
                        onCheckedChange = { checked ->
                            scope.launch { prefs.setComicFilterGray(checked) }
                        }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.comic_filter_contrast),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = stringResource(R.string.comic_filter_contrast_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = filterContrast,
                        onCheckedChange = { checked ->
                            scope.launch { prefs.setComicFilterContrast(checked) }
                        }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.comic_filter_invert),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = stringResource(R.string.comic_filter_invert_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = filterInvert,
                        onCheckedChange = { checked ->
                            scope.launch { prefs.setComicFilterInvert(checked) }
                        }
                    )
                }
                // Upscale interpolation (ComicScreen's
                // set_img_filter_upscale_mode): Linear is the
                // cheap 2-tap, Cubic the previous default,
                // Lanczos the sharpest (and slowest). Upscale
                // only — downscale stays area-average.
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.comic_upscale_mode),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SheetChoiceRow(
                        label = stringResource(R.string.comic_upscale_linear),
                        description = stringResource(R.string.comic_upscale_linear_desc),
                        selected = upscaleMode == "linear",
                        onClick = {
                            scope.launch { prefs.setComicUpscaleMode("linear") }
                        }
                    )
                    SheetChoiceRow(
                        label = stringResource(R.string.comic_upscale_cubic),
                        description = stringResource(R.string.comic_upscale_cubic_desc),
                        selected = upscaleMode == "cubic",
                        onClick = {
                            scope.launch { prefs.setComicUpscaleMode("cubic") }
                        }
                    )
                    SheetChoiceRow(
                        label = stringResource(R.string.comic_upscale_lanczos),
                        description = stringResource(R.string.comic_upscale_lanczos_desc),
                        selected = upscaleMode == "lanczos",
                        onClick = {
                            scope.launch { prefs.setComicUpscaleMode("lanczos") }
                        }
                    )
                }
                }
                sectionHeader(AppIconKind.Sliders, R.string.comic_section_behavior)
                // Volume-key turning (default off: volume keys
                // normally adjust volume, and hijacking them is
                // a choice, not a default).
                Text(
                    text = stringResource(R.string.comic_section_behavior),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 8.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.comic_volume_keys),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = stringResource(R.string.comic_volume_keys_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = volumeKeysOn,
                        onCheckedChange = { checked ->
                            scope.launch { prefs.setComicVolumeKeys(checked) }
                        }
                    )
                }
                // Koma reader settings: keep screen on, page
                // numbers, immersive start, status overlay,
                // orientation lock.
                @Composable
                fun komaSwitch(
                    labelRes: Int,
                    descRes: Int,
                    checked: Boolean,
                    enabled: Boolean = true,
                    onChange: (Boolean) -> Unit
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (enabled) {
                                    LocalContentColor.current
                                } else {
                                    LocalContentColor.current.copy(alpha = 0.38f)
                                }
                            )
                            Text(
                                text = stringResource(descRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = checked,
                            enabled = enabled,
                            onCheckedChange = onChange
                        )
                    }
                }
                komaSwitch(R.string.comic_keep_screen_on, R.string.comic_keep_screen_on_desc, keepScreenOn) { checked ->
                    scope.launch { prefs.setComicKeepScreenOn(checked) }
                }
                komaSwitch(R.string.comic_show_page_numbers, R.string.comic_show_page_numbers_desc, showPageNumbers) { checked ->
                    scope.launch { prefs.setComicShowPageNumbers(checked) }
                }
                komaSwitch(R.string.comic_immersive_mode, R.string.comic_immersive_mode_desc, immersiveMode) { checked ->
                    scope.launch { prefs.setComicImmersiveMode(checked) }
                }
                komaSwitch(
                    R.string.comic_status_overlay,
                    R.string.comic_status_overlay_desc,
                    showStatusOverlay,
                    enabled = immersiveMode
                ) { checked ->
                    scope.launch { prefs.setComicShowStatusOverlay(checked) }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.comic_orientation_lock),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    segmented(
                        listOf(
                            Triple(
                                stringResource(R.string.comic_orientation_auto),
                                orientationLock == "auto"
                            ) {
                                scope.launch { prefs.setComicOrientationLock("auto") }
                            },
                            Triple(
                                stringResource(R.string.comic_orientation_portrait),
                                orientationLock == "portrait"
                            ) {
                                scope.launch { prefs.setComicOrientationLock("portrait") }
                            },
                            Triple(
                                stringResource(R.string.comic_orientation_landscape),
                                orientationLock == "landscape"
                            ) {
                                scope.launch { prefs.setComicOrientationLock("landscape") }
                            }
                        )
                    )
                }
                // PDF: no per-series comic profiles (2026-12-16 split).
                if (!isPdf) {
                sectionHeader(AppIconKind.Bookmark, R.string.comic_section_profile)
                // Koma per-series profiles: toggle, active-series
                // badge, and reset (deletes this series' profile;
                // current settings stay, baseline keeps it from
                // being recreated until the next change).
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(
                                R.string.comic_per_series_profiles
                            ),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = stringResource(
                                R.string.comic_per_series_profiles_desc
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = perSeriesProfiles,
                        onCheckedChange = { checked ->
                            scope.launch {
                                prefs.setComicPerSeriesProfiles(checked)
                            }
                        }
                    )
                }
                if (seriesProfileActive) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(
                                R.string.comic_series_profile_active,
                                book.collectionName?.takeIf {
                                    it.isNotBlank()
                                } ?: book.title
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            scope.launch {
                                prefs.deleteComicSeriesProfile(seriesKey)
                            }
                        }) {
                            Text(
                                stringResource(
                                    R.string.comic_series_profile_reset
                                )
                            )
                        }
                    }
                }
                }
                sectionHeader(AppIconKind.Grid, R.string.comic_section_actions)
                // Actions: one-tap jobs, not settings. Capture
                // and the dialogs close the sheet.
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SheetChoiceRow(
                        icon = AppIconKind.Capture,
                        label = stringResource(R.string.comic_capture),
                        selected = false,
                        onClick = {
                            showViewSettings = false
                            showCropSave = true
                        }
                    )
                    SheetChoiceRow(
                        icon = AppIconKind.Crop,
                        label = stringResource(R.string.comic_manual_crop),
                        selected = false,
                        onClick = {
                            showViewSettings = false
                            showCropEditor = true
                        }
                    )
                    SheetChoiceRow(
                        icon = AppIconKind.Grid,
                        label = stringResource(R.string.comic_overview),
                        selected = false,
                        onClick = {
                            showViewSettings = false
                            showOverview = true
                        }
                    )
                    SheetChoiceRow(
                        icon = AppIconKind.Bookmark,
                        label = stringResource(R.string.comic_bookmarks),
                        selected = false,
                        onClick = {
                            showViewSettings = false
                            showBookmarks = true
                        }
                    )
                }
            }
            }
        }
    }
}

/**
 * Koma-style live zoom percentage pill: shows the current
 * zoom while it is changing (pinch / double-tap animation)
 * and for ~800ms after it settles, then fades. Returning to
 * 100% shows briefly and hides the same way; a steady 100%
 * (opening the book, turning to an unzoomed page) never
 * flashes. [scaleProvider] is read inside this composable
 * only, so pinch frames recompose the pill alone.
 * [displayMultiplier] folds the sheet's zoom step into the
 * shown percent in paged mode.
 */
@Composable
private fun ZoomPercentBadge(
    scaleProvider: () -> Float,
    displayMultiplier: Float,
    faUi: Boolean,
    modifier: Modifier = Modifier
) {
    val scale = scaleProvider()
    var visible by remember { mutableStateOf(false) }
    var lastScale by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(scale) {
        val changed = kotlin.math.abs(scale - lastScale) > 0.001f
        val wasZoomed = lastScale > 1.001f
        lastScale = scale
        if (changed && (scale > 1.001f || wasZoomed)) {
            visible = true
            delay(800)
            visible = false
        }
    }
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(tween(120)),
        exit = fadeOut(tween(300))
    ) {
        val pct = kotlin.math.round(scale * displayMultiplier * 100f).toInt()
        Text(
            text = "\u2066$pct%\u2069".localizedDigits(faUi),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .background(
                    MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
                    RoundedCornerShape(50)
                )
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant,
                    RoundedCornerShape(50)
                )
                .padding(horizontal = 14.dp, vertical = 6.dp)
        )
    }
}
