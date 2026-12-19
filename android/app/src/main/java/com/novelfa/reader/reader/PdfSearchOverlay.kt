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
 * One PDF search hit's highlight geometry: the hit's rects in
 * the page's own point space (the effect in the viewer calls
 * hitRects with the page size, so the rects come back in
 * points), plus that page size for the scale and the aspect
 * ratio. One value, so the rects and the size they were mapped
 * against can never disagree.
 */
internal data class PdfHitGeom(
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
internal fun PdfSearchHighlightOverlay(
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
internal class PdfSearchUiState {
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
internal class PdfTextUiState {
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

