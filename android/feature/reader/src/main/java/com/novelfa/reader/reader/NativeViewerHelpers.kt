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
 * Phase 2 (F1): SHA-256 of the bytes behind a book's source Uri —
 * the direct routes' hash source, where no File exists at all.
 * `content://` is streamed once (no working copy is materialized
 * for this); `file://` is hashed as a plain file. Null on any
 * failure; hashing must never fail a credit.
 */
internal fun hashFromSourceUri(context: Context, sourceUri: String?): String? {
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
internal fun Modifier.stripPinchDetector(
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

